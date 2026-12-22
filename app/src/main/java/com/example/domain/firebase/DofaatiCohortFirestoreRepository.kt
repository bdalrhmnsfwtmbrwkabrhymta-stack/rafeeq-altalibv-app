package com.example.domain.firebase

import android.content.Context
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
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
    }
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
        }
    )

    constructor(db: FirebaseFirestore) : this(dbProvider = { db })

    private val firestore: FirebaseFirestore?
        get() = dbProvider()

    private val auth: FirebaseAuth?
        get() = authProvider()

    private fun requireUid(): String {
        return auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("سجّل الدخول بحساب Google أولًا للمشاركة في شات دفعتك.")
    }

    fun sanitizeCohortId(raw: String): String {
        return raw.trim()
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .take(90)
            .ifBlank { "eg_high_school_3" }
    }

    /**
     * Ensures the cohort room exists and registers the signed-in student as a member
     * so Firestore security rules authorize posting messages & emoji reactions.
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
        val cohortId = sanitizeCohortId(rawCohortId)
        var activePath = "cohorts/$cohortId"
        try {
            val uid = requireUid()
            val roomRef = fs.collection("cohorts").document(cohortId)
            val roomSnap = roomRef.get().await()
            // Only the person who creates the room is a supervisor. Everyone who joins by code is a student.
            val isCreator = !roomSnap.exists()
            if (isCreator) {
                val roomPayload = mapOf(
                    "cohortId" to cohortId,
                    "title" to title.trim().take(100).ifBlank { "دفعة $gradeYear" },
                    "educationalStage" to FirestorePersistenceRepository.normalizeStage(educationalStage),
                    "gradeYear" to gradeYear.trim().take(80).ifBlank { "الصف الثالث الثانوي" },
                    "creatorUid" to uid,
                    "pinnedNotice" to "أهلًا بكم في شات دفعة $gradeYear — شاركوا الأسئلة والملخصات باحترام.",
                    "visibility" to "PUBLIC_COHORT",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                roomRef.set(roomPayload).await()
            }

            val memberRef = roomRef.collection("members").document(uid)
            activePath = memberRef.path
            val memberSnap = memberRef.get().await()
            val cleanName = displayName.trim().take(80).ifBlank {
                auth?.currentUser?.displayName?.take(80) ?: "طالب متفوق"
            }
            val cleanGrade = gradeYear.trim().take(80).ifBlank { "الصف الثالث الثانوي" }
            if (memberSnap.exists()) {
                memberRef.update(
                    mapOf(
                        "displayName" to cleanName,
                        "gradeYear" to cleanGrade
                    )
                ).await()
            } else {
                memberRef.set(
                    mapOf(
                        "userId" to uid,
                        "cohortId" to cohortId,
                        "displayName" to cleanName,
                        "gradeYear" to cleanGrade,
                        "role" to if (isCreator) "SUPERVISOR" else "STUDENT",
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
     * حالة العضوية الحقيقية على السيرفر: MEMBER / APPROVED / PENDING / REJECTED / NONE / NO_ROOM.
     * بتُستخدم قبل ما الشات يفتح: مفيش قراءة ولا كتابة قبل ما العضوية تبقى موجودة.
     */
    suspend fun cohortJoinState(rawCohortId: String): String = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext "NO_ROOM"
        val cohortId = sanitizeCohortId(rawCohortId)
        if (cohortId.isBlank()) return@withContext "NO_ROOM"
        try {
            val uid = requireUid()
            val roomRef = fs.collection("cohorts").document(cohortId)
            if (!roomRef.get().await().exists()) return@withContext "NO_ROOM"
            if (roomRef.collection("members").document(uid).get().await().exists()) {
                return@withContext "MEMBER"
            }
            when (roomRef.collection("requests").document(uid).get().await().getString("status")) {
                "APPROVED" -> "APPROVED"
                "PENDING" -> "PENDING"
                "REJECTED" -> "REJECTED"
                else -> "NONE"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "NONE"
        }
    }

    /**
     * إنشاء عضويتي بعد موافقة المشرف بس. مش بتنشئ غرفة ومش بتغيّر بيانات الدفعة،
     * عشان مايبقاش فيه أي مسار بيعمل دفعة جديدة من غير قصد.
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
        val path = "cohorts/$cohortId/members"
        try {
            val uid = requireUid()
            val cleanName = displayName.trim().take(80).ifBlank {
                auth?.currentUser?.displayName?.take(80) ?: "طالب"
            }
            val cleanGrade = gradeYear.trim().take(80).ifBlank { "الصف الثالث الثانوي" }
            fs.collection("cohorts").document(cohortId)
                .collection("members").document(uid)
                .set(
                    mapOf(
                        "userId" to uid,
                        "cohortId" to cohortId,
                        "displayName" to cleanName,
                        "gradeYear" to cleanGrade,
                        "role" to "STUDENT",
                        "joinedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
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
                val room = roomRef.get().await()
                if (!room.exists()) return@withContext false
                if (room.getString("creatorUid") != uid) return@withContext false
                val memberRef = roomRef.collection("members").document(uid)
                if (memberRef.get().await().exists()) return@withContext true
                memberRef.set(
                    mapOf(
                        "userId" to uid,
                        "cohortId" to cohortId,
                        "displayName" to (auth?.currentUser?.displayName?.take(80) ?: "مشرف الدفعة"),
                        "gradeYear" to (room.getString("gradeYear")?.take(80) ?: "الصف الثالث الثانوي"),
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
     * Real-time list of available public cohort rooms (aligned with visibility == PUBLIC_COHORT rule).
     */
    fun observeCohortRooms(): Flow<List<CloudCohortRoom>> = flow {
        val fs = firestore ?: throw IllegalStateException("الخدمة مش متاحة دلوقتي. جرّب تاني.")
        val uid = requireUid()
        // القواعد بتمنع سرد cohorts لأي مستخدم (خصوصية). القائمة بتيجي من فهرس
        // البحث batch_index اللي فيه بيانات تعريف بس (اسم + صف + عدد الطلاب).
        val path = "batch_index"
        emitAll(
            fs.collection("batch_index")
                .limit(40)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.map { doc ->
                        val data = doc.data.orEmpty()
                        CloudCohortRoom(
                            id = doc.id,
                            cohortId = (data["cohortId"] as? String)?.takeIf { it.isNotBlank() } ?: doc.id,
                            title = (data["title"] as? String).orEmpty(),
                            educationalStage = (data["educationalStage"] as? String) ?: "HIGH_SCHOOL",
                            gradeYear = (data["gradeYear"] as? String) ?: "",
                            creatorUid = (data["creatorUid"] as? String).orEmpty()
                        )
                    }.filter { it.title.isNotBlank() }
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
     * Real-time messages stream for a cohort room (query filter aligned 1:1 with allow list rule).
     */
    fun observeCohortMessages(rawCohortId: String): Flow<List<CloudCohortMessage>> = flow {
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
     * Send a message (with optional reply quote, compressed image thumbnail, or file/link metadata).
     */
    suspend fun sendMessage(
        rawCohortId: String,
        senderName: String,
        text: String,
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

            val payload = mutableMapOf<String, Any?>(
                "cohortId" to cohortId,
                "senderUid" to uid,
                "senderName" to cleanSender,
                "senderInitial" to initial,
                "text" to cleanText,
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

            @Suppress("UNCHECKED_CAST")
            docRef.set(payload as Map<String, Any>).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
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
            val fs = firestore ?: return@withContext Result.failure(IllegalStateException("الخدمة مش متاحة دلوقتي. جرّب تاني."))
            val cohortId = sanitizeCohortId(rawCohortId)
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
            val fs = firestore ?: return@withContext Result.failure(IllegalStateException("الخدمة مش متاحة دلوقتي. جرّب تاني."))
            val cohortId = sanitizeCohortId(rawCohortId)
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

