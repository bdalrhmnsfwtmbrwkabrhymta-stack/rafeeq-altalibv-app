package com.example.domain.firebase

import android.content.Context
import com.example.data.preferences.UserPreferencesRepository
import com.hawas.study.dofaati.data.BatchBackend
import com.example.domain.server.ServerChatClient
import com.example.domain.server.ServerStorageClient
import com.example.domain.server.BatchGoneBus
import com.example.domain.server.PollBackoff
import com.example.domain.server.ServerSessionStore
import com.example.domain.server.isBatchForbidden
import com.example.domain.server.isSessionRejected
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Real-time Firebase Firestore repository for "دفعتي" (Dofaati Cohort Chat).
 * Uses the provisioned named Firestore database (R.string.firestore_database_id),
 * enforces Google Sign-In auth gating, server timestamps, query-to-rule parity,
 * emoji reactions, and free-tier-friendly compressed image/file attachments.
 */
class DofaatiCohortFirestoreRepository(
    private val dbProvider: () -> FirebaseFirestore?,
    private val authProvider: () -> FirebaseAuth? = {
        try {
            Firebase.auth
        } catch (_: Throwable) {
            null
        }
    },
    /** عميل شات الدفعة على السيرفر (§13). null = المفتاح على Firestore. */
    private val serverClientProvider: (suspend () -> ServerChatClient?)? = null
) {
    constructor(context: Context) : this(
        dbProvider = {
            try {
                resolveFirestoreDatabase(context.applicationContext)
            } catch (_: Throwable) {
                null
            }
        },
        authProvider = {
            try {
                val appCtx = context.applicationContext
                if (com.google.firebase.FirebaseApp.getApps(appCtx).isNotEmpty()) Firebase.auth else null
            } catch (_: Throwable) {
                null
            }
        },
        serverClientProvider = { serverChatClientOrNull(context.applicationContext) }
    )

    constructor(db: FirebaseFirestore) : this(dbProvider = { db })

    private val firestore: FirebaseFirestore?
        get() = dbProvider()

    private val auth: FirebaseAuth?
        get() = authProvider()

    @Volatile
    private var cachedServerClient: ServerChatClient? = null

    /**
     * آخر إشارات «بيكتب…» اللي وصلت في الـpoll. الشات بيراقبها، والسيرفر
     * بيمسح الإشارة بعد ٥ ثواني، فكل إشارة معاها وقت انتهائها.
     */
    private val _typingSignals = kotlinx.coroutines.flow.MutableStateFlow<List<ServerChatClient.TypingSignal>>(emptyList())
    val typingSignals: kotlinx.coroutines.flow.StateFlow<List<ServerChatClient.TypingSignal>> =
        _typingSignals.asStateFlow()

    /** عميل الشات على السيرفر — null لو المفتاح على Firestore أو الإعدادات ناقصة. */
    private suspend fun serverClient(): ServerChatClient? {
        cachedServerClient?.let { return it }
        val client = runCatching { serverClientProvider?.invoke() }.getOrNull()
        if (client != null) cachedServerClient = client
        return client
    }

    private fun requireUid(): String {
        return auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("سجّل الدخول بحساب Google أولًا للمشاركة في شات دفعتك.")
    }

    fun sanitizeCohortId(raw: String): String {
        return raw.trim()
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .take(90)
    }

    /**
     * Creates a new cohort room document FIRST, then registers the creator's supervisor membership,
     * without reading cohorts/{id} before it exists (which would fail with PERMISSION_DENIED).
     */
    suspend fun ensureCohortRoomAndJoin(
        rawCohortId: String,
        title: String,
        educationalStage: String,
        gradeYear: String,
        displayName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("الخدمة مش متاحة دلوقتي. جرّب تاني.")
        )
        val cohortId = sanitizeCohortId(rawCohortId).ifBlank { fs.collection("cohorts").document().id }
        var activePath = "cohorts/$cohortId"
        try {
            val uid = requireUid()
            val roomRef = fs.collection("cohorts").document(cohortId)
            val alreadyMember = runCatching {
                roomRef.collection("members").document(uid).get().await().exists()
            }.getOrDefault(false)
            val cleanName = displayName.trim().take(80).ifBlank {
                auth?.currentUser?.displayName?.take(80) ?: "مشرف الدفعة"
            }
            val cleanGrade = gradeYear.trim().take(80).ifBlank { "الصف الثالث الثانوي" }
            if (!alreadyMember) {
                val roomExists = runCatching { roomRef.get().await().exists() }.getOrDefault(false)
                if (!roomExists) {
                    val roomPayload = mapOf(
                        "cohortId" to cohortId,
                        "title" to title.trim().take(100).ifBlank { "دفعة $cleanGrade" },
                        "educationalStage" to FirestorePersistenceRepository.normalizeStage(educationalStage),
                        "gradeYear" to cleanGrade,
                        "creatorUid" to uid,
                        "pinnedNotice" to "",
                        "visibility" to "PUBLIC_COHORT",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    roomRef.set(roomPayload).await()
                }
                val memberRef = roomRef.collection("members").document(uid)
                activePath = memberRef.path
                memberRef.set(
                    mapOf(
                        "userId" to uid,
                        "cohortId" to cohortId,
                        "displayName" to cleanName,
                        "gradeYear" to cleanGrade,
                        "role" to if (!roomExists) "SUPERVISOR" else "STUDENT",
                        "joinedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(cohortId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, activePath)
            Result.failure(e)
        }
    }

    /**
     * حالة العضوية الحقيقية على السيرفر: MEMBER / APPROVED / PENDING / REJECTED / NOT_MEMBER / NO_ROOM.
     * تفحص members/{uid} و requests/{uid} و batch_index/{id} أولًا لأن قراءة cohorts/{id}
     * مرفوضة لغير الأعضاء المعتمدين قبل كتابة مستند العضوية.
     */
    suspend fun cohortJoinState(rawCohortId: String): String = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext "NO_ROOM"
        val cohortId = sanitizeCohortId(rawCohortId)
        if (cohortId.isBlank()) return@withContext "NO_ROOM"
        try {
            val uid = requireUid()
            val roomRef = fs.collection("cohorts").document(cohortId)
            val isMember = runCatching {
                roomRef.collection("members").document(uid).get().await().exists()
            }.getOrDefault(false)
            if (isMember) return@withContext "MEMBER"

            val reqStatus = runCatching {
                roomRef.collection("requests").document(uid).get().await().getString("status")
            }.getOrNull()
            when (reqStatus) {
                "APPROVED" -> return@withContext "APPROVED"
                "PENDING" -> return@withContext "PENDING"
                "REJECTED" -> return@withContext "REJECTED"
            }

            val indexSnap = runCatching {
                fs.collection("batch_index").document(cohortId).get().await()
            }.getOrNull()
            val roomSnap = runCatching { roomRef.get().await() }.getOrNull()
            if ((indexSnap == null || !indexSnap.exists()) && (roomSnap == null || !roomSnap.exists())) {
                return@withContext "NO_ROOM"
            }
            "NOT_MEMBER"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "NOT_MEMBER"
        }
    }

    /**
     * إنشاء عضويتي بعد موافقة المشرف بس مع retry، بدون إنشاء غرفة جديدة.
     */
    suspend fun ensureMembershipOnly(
        rawCohortId: String,
        displayName: String,
        gradeYear: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("الخدمة مش متاحة دلوقتي. جرّب تاني.")
        )
        val cohortId = sanitizeCohortId(rawCohortId)
        if (cohortId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("معرّف الدفعة غير صالح."))
        }
        val path = "cohorts/$cohortId/members"
        var lastError: Exception? = null
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val cleanName = displayName.trim().take(80).ifBlank {
            auth?.currentUser?.displayName?.take(80) ?: "طالب"
        }
        val cleanGrade = gradeYear.trim().take(80).ifBlank { "الصف الثالث الثانوي" }
        val memberRef = fs.collection("cohorts").document(cohortId)
            .collection("members").document(uid)
        for (attempt in 1..3) {
            try {
                val exists = runCatching { memberRef.get().await().exists() }.getOrDefault(false)
                if (!exists) {
                    memberRef.set(
                        mapOf(
                            "userId" to uid,
                            "cohortId" to cohortId,
                            "displayName" to cleanName,
                            "gradeYear" to cleanGrade,
                            "role" to "STUDENT",
                            "joinedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                return@withContext Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                android.util.Log.w(
                    "Dofaati",
                    "ensureMembershipOnly retry cohort=$cohortId attempt=$attempt/3 err=${e.message}"
                )
                if (attempt < 3) kotlinx.coroutines.delay(250L * attempt)
            }
        }
        val err = lastError ?: IllegalStateException("تعذّر تسجيل العضوية")
        android.util.Log.e("Dofaati", "ensureMembershipOnly failed cohort=$cohortId: ${err.message}", err)
        handleFirestoreError(err, OperationType.WRITE, path)
        Result.failure(err)
    }

    /**
     * تصليح للمشرف اللي اتعملت دفعته قبل كده من غير مستند عضوية:
     * لو أنا صاحب الدفعة ومفيش عضوية ليا، بتتعمل هنا (القواعد بتسمح للمالك).
     */
    suspend fun ensureSupervisorMembershipIfCreator(rawCohortId: String): Boolean =
        withContext(Dispatchers.IO) {
            val fs = firestore ?: return@withContext false
            val cohortId = sanitizeCohortId(rawCohortId)
            if (cohortId.isBlank()) return@withContext false
            try {
                val uid = requireUid()
                val roomRef = fs.collection("cohorts").document(cohortId)
                val room = runCatching { roomRef.get().await() }.getOrNull() ?: return@withContext false
                if (!room.exists()) return@withContext false
                if (room.getString("creatorUid") != uid) return@withContext false
                val memberRef = roomRef.collection("members").document(uid)
                if (runCatching { memberRef.get().await().exists() }.getOrDefault(false)) return@withContext true
                memberRef.set(
                    mapOf(
                        "userId" to uid,
                        "cohortId" to cohortId,
                        "displayName" to (auth?.currentUser?.displayName?.take(80)?.ifBlank { null } ?: "مشرف الدفعة"),
                        "gradeYear" to (room.getString("gradeYear")?.take(80)?.ifBlank { null } ?: "الصف الثالث الثانوي"),
                        "role" to "SUPERVISOR",
                        "joinedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
        }

    /**
     * دفعات المستخدم فقط (التي يملكها أو هو عضو فعلي فيها) — لا يوجد سرد عام لكل الدفعات.
     */
    fun observeCohortRooms(): Flow<List<CloudCohortRoom>> = flow {
        val fs = firestore ?: throw IllegalStateException("الخدمة مش متاحة دلوقتي. جرّب تاني.")
        val uid = requireUid()
        val ownedIds = runCatching {
            fs.collection("batch_index")
                .whereEqualTo("creatorUid", uid)
                .limit(50)
                .get().await()
                .documents
                .map { it.id }
        }.getOrElse { emptyList() }
        val memberIds = runCatching {
            fs.collectionGroup("members")
                .whereEqualTo("userId", uid)
                .get().await()
                .documents
                .mapNotNull { doc ->
                    doc.getString("cohortId")?.takeIf { it.isNotBlank() }
                        ?: doc.reference.parent.parent?.id
                }
        }.getOrElse { emptyList() }
        val myIds = (ownedIds + memberIds).distinct()
        val rooms = myIds.mapNotNull { id ->
            val snap = runCatching { fs.collection("batch_index").document(id).get().await() }.getOrNull()
                ?: runCatching { fs.collection("cohorts").document(id).get().await() }.getOrNull()
            if (snap == null || !snap.exists()) null else {
                val data = snap.data.orEmpty()
                val title = (data["title"] as? String).orEmpty()
                if (title.isBlank()) null else {
                    CloudCohortRoom(
                        id = snap.id,
                        cohortId = (data["cohortId"] as? String)?.takeIf { it.isNotBlank() } ?: snap.id,
                        title = title,
                        educationalStage = (data["educationalStage"] as? String) ?: "HIGH_SCHOOL",
                        gradeYear = (data["gradeYear"] as? String) ?: "",
                        creatorUid = (data["creatorUid"] as? String).orEmpty(),
                        imageBase64 = (data["imageBase64"] as? String).orEmpty()
                    )
                }
            }
        }
        emit(rooms)
    }

    /**
     * Real-time messages stream for a cohort room (query filter aligned 1:1 with allow list rule).
     */
    fun observeCohortMessages(rawCohortId: String): Flow<List<CloudCohortMessage>> = flow {
        val server = serverClient()
        if (server != null) {
            emitAll(sharedServerMessages(server, sanitizeCohortId(rawCohortId)))
            return@flow
        }
        emitAll(firestoreCohortMessages(rawCohortId))
    }

    private val messageFeeds =
        java.util.concurrent.ConcurrentHashMap<String, SharedFlow<List<CloudCohortMessage>>>()
    private val messageFeedScopes =
        java.util.concurrent.ConcurrentHashMap<String, CoroutineScope>()

    /**
     * بث واحد لكل دفعة، مهما كان عدد الشاشات اللي بتسمع.
     *
     * المشكلة اللي ده بيحلها: الشات مفتوح + `DofaatiViewModel` الاتنين بيجمعوا
     * نفس الـflow، فكل واحد بيعمل long-poll لوحده على نفس الدفعة. لوج السيرفر
     * (٢٩ ديسمبر) كان بيوري كل طلب مكرر **مرتين في نفس المللي ثانية** — يعني
     * بولرين شغالين. هنا بقى فيه بولر واحد والاتنين بيسمعوا عليه.
     */
    @Synchronized
    private fun sharedServerMessages(
        server: ServerChatClient,
        cohortId: String
    ): SharedFlow<List<CloudCohortMessage>> {
        messageFeeds[cohortId]?.let { return it }
        val scope = messageFeedScopes.getOrPut(cohortId) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO)
        }
        val feed = serverCohortMessages(server, cohortId)
            .shareIn(scope, replay = 1, started = SharingStarted.WhileSubscribed(5_000))
        messageFeeds[cohortId] = feed
        return feed
    }

    /**
     * شات الدفعة من السيرفر: صفحة أولى، وبعدها long-poll واحد (BATCH-API.md §13).
     * الرسالة اللي بتتغيّر (رياكشن أو مسح) بتيجي في نفس الرد، فبنستبدلها في مكانها.
     */
    private fun serverCohortMessages(
        server: ServerChatClient,
        rawCohortId: String
    ): Flow<List<CloudCohortMessage>> = flow {
        val cohortId = sanitizeCohortId(rawCohortId)
        _typingSignals.value = emptyList()
        val first = server.page(cohortId, limit = 50)
        val firstFailure = first.exceptionOrNull()
        if (firstFailure != null) {
            if (firstFailure.isBatchForbidden()) throw firstFailure
            if (firstFailure.isSessionRejected()) { BatchGoneBus.emit(cohortId); throw firstFailure }
            emit(emptyList())
            return@flow
        }
        val byId = LinkedHashMap<String, CloudCohortMessage>()
        first.getOrNull()?.messages?.forEach { byId[it.id] = it }
        emit(byId.values.toList())
        var sinceId = first.getOrNull()?.lastId ?: 0L
        var sinceUpdated = first.getOrNull()?.lastUpdated ?: 0L
        val backoff = PollBackoff()
        while (true) {
            if (!ServerSessionStore.isVerified(cohortId)) { delay(10_000); continue }
            val result = server.poll(cohortId, sinceId, sinceUpdated)
            val failure = result.exceptionOrNull()
            if (failure != null) {
                if (failure.isBatchForbidden()) throw failure
                // ٤٠١: العميل جرّب يعيد بناء الجلسة مرة واحدة. لسه مرفوضة؟ نوقف
                // البث بدل إعادة كل ٣ ثواني (ده اللي كان بيخنق السيرفر).
                if (failure.isSessionRejected()) { BatchGoneBus.emit(cohortId); throw failure }
                delay(backoff.next())
                continue
            }
            backoff.reset()
            val page = result.getOrNull() ?: continue
            // الـlong-poll بيصحى على إشارة كتابة حتى لو مفيش رسالة جديدة
            // (`count=0` مع `typing` موجود) — فبنحدّث الإشارات قبل أي شرط.
            _typingSignals.value = page.typing
            if (page.messages.isNotEmpty()) {
                page.messages.forEach { byId[it.id] = it }
                emit(byId.values.toList())
            }
            sinceId = page.lastId
            sinceUpdated = page.lastUpdated
        }
    }

    /** إرسال إشارة كتابة/تسجيل. فشلها مش مهم — مش هنوقف الشات عشانها. */
    suspend fun sendTyping(rawCohortId: String, state: String) {
        val server = serverClient() ?: return
        runCatching { server.typing(sanitizeCohortId(rawCohortId), state) }
    }

    /** تعليم آخر رسالة مقروءة. بيرجع عدد غير المقروء، أو null لو مفيش سيرفر. */
    suspend fun markMessageRead(rawCohortId: String, messageId: String): Int? {
        val server = serverClient() ?: return null
        return runCatching { server.markRead(sanitizeCohortId(rawCohortId), messageId).getOrNull() }.getOrNull()
    }

    /** تعليم الدفعة كلها مقروءة (بيتنادى مرة عند فتح الشات). بيرجع الباقي غير المقروء. */
    suspend fun markAllRead(rawCohortId: String): Int? {
        val server = serverClient() ?: return null
        return runCatching { server.readAll(sanitizeCohortId(rawCohortId)).getOrNull() }.getOrNull()
    }

    private fun firestoreCohortMessages(rawCohortId: String): Flow<List<CloudCohortMessage>> = flow {
        val fs = firestore ?: throw IllegalStateException("الخدمة مش متاحة دلوقتي. جرّب تاني.")
        val uid = requireUid()
        val cohortId = sanitizeCohortId(rawCohortId)
        val path = "cohorts/$cohortId/messages"
        emitAll(
            fs.collection("cohorts")
                .document(cohortId)
                .collection("messages")
                .whereEqualTo("cohortId", cohortId)
                .limit(100)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudCohortMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth?.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    /**
     * Real-time member count stream for a cohort room.
     */
    fun observeCohortMemberCount(rawCohortId: String): Flow<Int> = flow {
        val fs = firestore ?: throw IllegalStateException("الخدمة مش متاحة دلوقتي. جرّب تاني.")
        val uid = requireUid()
        val cohortId = sanitizeCohortId(rawCohortId)
        val path = "cohorts/$cohortId/members"
        emitAll(
            fs.collection("cohorts")
                .document(cohortId)
                .collection("members")
                .whereEqualTo("cohortId", cohortId)
                .limit(200)
                .snapshots()
                .map { it.size() }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth?.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    /**
     * Send a message (with optional reply target & quote, image, audio, or file/link metadata).
     */
    suspend fun sendMessage(
        rawCohortId: String,
        senderName: String,
        text: String,
        replyToId: String? = null,
        replyToPreview: String? = null,
        attachmentType: String = "NONE",
        attachmentName: String? = null,
        attachmentPreviewBase64: String? = null,
        attachmentUrl: String? = null,
        audioDurationSec: Int = 0
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("الخدمة مش متاحة دلوقتي. جرّب تاني.")
        )
        val cohortId = sanitizeCohortId(rawCohortId)
        val cleanText = text.trim().take(5000)
        val validType = when (attachmentType.uppercase()) {
            "IMAGE", "FILE", "LINK", "AUDIO" -> attachmentType.uppercase()
            else -> "NONE"
        }
        if (cleanText.isEmpty() && validType == "NONE") {
            return@withContext Result.failure(IllegalArgumentException("الرسالة فارغة."))
        }
        serverClient()?.let { server ->
            // المسار بس، من غير الـquery: downloadUrl بيضيف ?token=... فكان
            // المسار اللي بيوصل للسيرفر هو «batches/…/x.jpg?token=…» — مش
            // موجود، فالسيرفر بيرفض الرسالة كلها (ومعاها النص).
            val attachmentPath = attachmentUrl
                ?.substringAfter("/f/", missingDelimiterValue = "")
                ?.substringBefore('?')
                ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                ?.takeIf { it.startsWith("batches/") }
            return@withContext server.send(
                batchId = cohortId,
                text = cleanText,
                clientId = java.util.UUID.randomUUID().toString(),
                replyToId = replyToId,
                attachmentType = validType,
                attachmentPath = attachmentPath,
                attachmentName = attachmentName,
                audioDurationSec = audioDurationSec
            )
        }
        var docPath = "cohorts/$cohortId/messages"
        try {
            val uid = requireUid()
            val cleanSender = senderName.trim().take(80).ifBlank {
                auth?.currentUser?.displayName?.take(80) ?: "طالب"
            }
            val initial = cleanSender.firstOrNull()?.toString() ?: "ط"
            val docRef = fs.collection("cohorts").document(cohortId)
                .collection("messages").document()
            docPath = docRef.path

            val cleanReplyToId = replyToId?.trim()?.take(128)?.ifBlank { null }
            val payload = mutableMapOf<String, Any?>(
                "cohortId" to cohortId,
                "senderUid" to uid,
                "senderName" to cleanSender,
                "senderInitial" to initial,
                "text" to cleanText,
                "replyToId" to cleanReplyToId,
                "replyToPreview" to replyToPreview?.trim()?.take(200)?.ifBlank { null },
                "attachmentType" to validType,
                "attachmentName" to attachmentName?.trim()?.take(140)?.ifBlank { null },
                "attachmentPreviewBase64" to attachmentPreviewBase64
                    ?.take(if (validType == "AUDIO") 700_000 else 175_000)
                    ?.ifBlank { null },
                "audioDurationSec" to audioDurationSec.takeIf { validType == "AUDIO" && it > 0 },
                "attachmentUrl" to attachmentUrl?.trim()?.take(500)?.ifBlank { null },
                "reactions" to emptyMap<String, Long>(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            try {
                @Suppress("UNCHECKED_CAST")
                docRef.set(payload as Map<String, Any>).await()
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED && cleanReplyToId != null) {
                    val fallbackPayload = payload.toMutableMap().apply { remove("replyToId") }
                    @Suppress("UNCHECKED_CAST")
                    docRef.set(fallbackPayload as Map<String, Any>).await()
                } else {
                    throw e
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    /**
     * قبول طلب انضمام على السيرفر: يحدّث حالة الطلب إلى APPROVED ويكتب العضوية
     * في cohorts/{cohortId}/members/{requestUid} فورًا مع إعادة المحاولة.
     */
    suspend fun approveJoinRequest(
        cohortId: String,
        requestUid: String,
        requesterName: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("الخدمة مش متاحة دلوقتي. جرّب تاني.")
        )
        val safeCohortId = sanitizeCohortId(cohortId)
        val safeRequestUid = requestUid.trim()
        if (safeCohortId.isBlank() || safeRequestUid.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("بيانات طلب الانضمام غير مكتملة."))
        }
        val path = "cohorts/$safeCohortId/requests/$safeRequestUid"
        try {
            val uid = requireUid()
            val cohortRef = fs.collection("cohorts").document(safeCohortId)
            val requestRef = cohortRef.collection("requests").document(safeRequestUid)
            val reqSnap = runCatching { requestRef.get().await() }.getOrNull()
            val resolvedName = requesterName.trim()
                .ifBlank { reqSnap?.getString("displayName")?.trim().orEmpty() }
                .ifBlank { "طالب" }
                .take(80)
            val resolvedGrade = reqSnap?.getString("gradeYear")?.trim()
                ?.takeIf { it.isNotBlank() }?.take(80)
                ?: "الصف الثالث الثانوي"

            if (reqSnap?.exists() == true) {
                requestRef.update(
                    mapOf(
                        "status" to "APPROVED",
                        "decidedBy" to uid,
                        "decidedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val memberRef = cohortRef.collection("members").document(safeRequestUid)
            var memberError: Exception? = null
            var memberWritten = false
            for (attempt in 1..3) {
                try {
                    memberRef.set(
                        mapOf(
                            "userId" to safeRequestUid,
                            "cohortId" to safeCohortId,
                            "displayName" to resolvedName,
                            "gradeYear" to resolvedGrade,
                            "role" to "STUDENT",
                            "joinedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    memberWritten = true
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    memberError = e
                    android.util.Log.w(
                        "Dofaati",
                        "approveJoinRequest member write retry cohort=$safeCohortId uid=$safeRequestUid attempt=$attempt/3 err=${e.message}"
                    )
                    if (attempt < 3) kotlinx.coroutines.delay(250L * attempt)
                }
            }
            if (!memberWritten) {
                val err = memberError ?: IllegalStateException("تعذّر تسجيل عضوية الطالب على السيرفر")
                handleFirestoreError(err, OperationType.WRITE, memberRef.path)
                return@withContext Result.failure(err)
            }
            runCatching {
                fs.collection("batch_index").document(safeCohortId)
                    .update("studentsCount", FieldValue.increment(1)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Increment/toggle an emoji reaction on a cohort message (allowed for all cohort members).
     */
    suspend fun reactToMessage(
        rawCohortId: String,
        messageId: String,
        emoji: String,
        currentReactions: Map<String, Long>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.failure(IllegalStateException("الخدمة مش متاحة دلوقتي. جرّب تاني."))
        val cohortId = sanitizeCohortId(rawCohortId)
        val path = "cohorts/$cohortId/messages/$messageId"
        serverClient()?.let { server ->
            if (messageId.isBlank()) return@withContext Result.failure(IllegalArgumentException("رسالة غير معروفة"))
            return@withContext server.react(cohortId, messageId, emoji)
        }
        try {
            requireUid()
            require(messageId.isNotBlank())
            val next = currentReactions.toMutableMap()
            if (next.size < 10 || next.containsKey(emoji)) {
                next[emoji] = (next[emoji] ?: 0L) + 1L
            }
            fs.collection("cohorts").document(cohortId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "reactions" to next,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteOwnMessage(rawCohortId: String, messageId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val cohortId = sanitizeCohortId(rawCohortId)
            serverClient()?.let { server ->
                return@withContext server.delete(cohortId, messageId)
            }
            val fs = firestore ?: return@withContext Result.failure(IllegalStateException("الخدمة مش متاحة دلوقتي. جرّب تاني."))
            val path = "cohorts/$cohortId/messages/$messageId"
            try {
                requireUid()
                fs.collection("cohorts").document(cohortId)
                    .collection("messages").document(messageId)
                    .delete().await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.DELETE, path)
                Result.failure(e)
            }
        }

    /**
     * حذف رسالة: صاحب الرسالة أو مشرف الدفعة. القواعد هي اللي بتفرض ده على السيرفر،
     * والواجهة بتخفي الزرار لغير المسموح لهم.
     */
    suspend fun deleteMessage(rawCohortId: String, messageId: String): Result<Unit> =
        deleteOwnMessage(rawCohortId, messageId)

    suspend fun updatePinnedNotice(rawCohortId: String, notice: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val cohortId = sanitizeCohortId(rawCohortId)
            serverClient()?.let { server ->
                return@withContext server.patchPinnedNotice(cohortId, notice.trim().take(300))
            }
            val fs = firestore ?: return@withContext Result.failure(IllegalStateException("الخدمة مش متاحة دلوقتي. جرّب تاني."))
            val path = "cohorts/$cohortId"
            try {
                requireUid()
                fs.collection("cohorts").document(cohortId)
                    .update(
                        mapOf(
                            "pinnedNotice" to notice.trim().take(300),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, path)
                Result.failure(e)
            }
        }

    companion object {
        /**
         * Compresses a user-selected image URI into a lightweight Base64 JPEG thumbnail (<= 115KB)
         * so it stays well within Firebase Firestore's free-tier quota and 1MB doc limit.
         */
        suspend fun compressImageUriForFirestore(context: Context, uri: Uri): String? =
            withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@runCatching null
                    val original = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching null
                    val maxDim = 540
                    val scale = minOf(
                        1f,
                        maxDim.toFloat() / maxOf(original.width, original.height).coerceAtLeast(1).toFloat()
                    )
                    val resized = if (scale < 1f) {
                        Bitmap.createScaledBitmap(
                            original,
                            (original.width * scale).toInt().coerceAtLeast(1),
                            (original.height * scale).toInt().coerceAtLeast(1),
                            true
                        )
                    } else original

                    var quality = 68
                    var encoded: String
                    do {
                        val out = ByteArrayOutputStream()
                        resized.compress(Bitmap.CompressFormat.JPEG, quality, out)
                        encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                        quality -= 12
                    } while (encoded.length > 155_000 && quality >= 20)

                    if (resized !== original) resized.recycle()
                    original.recycle()
                    if (encoded.length <= 170_000) encoded else null
                }.getOrNull()
            }
    }
}

/**
 * يبني عميل شات الدفعة من إعدادات الجهاز، أو null لو المفتاح على Firestore.
 * بره الـconstructor عن قصد: أي inline lambda جوّه تفويض الـconstructor بتحاول تلمس `this`.
 */
private suspend fun serverChatClientOrNull(appContext: Context): ServerChatClient? {
    if (!BatchBackend.isServer) return null
    return runCatching {
        val settings = UserPreferencesRepository(appContext).userSettingsFlow.first()
        // الإعداد عن بعد بيغلب اللي في البناء، فالعنوان يتغير من غير تحديث التطبيق.
        val baseUrl = com.example.domain.server.ServerEndpoint.resolve(appContext, settings.serverBaseUrl)
        if (baseUrl.isBlank()) {
            null
        } else {
            ServerChatClient(
                ServerStorageClient(
                    baseUrl = baseUrl,
                    token = settings.serverToken,
                    firebaseIdTokenProvider = {
                        runCatching {
                            FirebaseAuth.getInstance().currentUser
                                ?.getIdToken(false)
                                ?.await()
                                ?.token
                        }.getOrNull()
                    }
                )
            )
        }
    }.getOrNull()
}
