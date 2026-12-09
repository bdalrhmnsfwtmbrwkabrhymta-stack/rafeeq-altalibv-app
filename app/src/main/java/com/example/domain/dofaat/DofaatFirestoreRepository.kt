package com.example.domain.dofaat

import android.content.Context
import android.util.Log
import com.example.domain.admin.BANNED_SEND_MESSAGE
import com.example.domain.admin.ModerationHelper
import com.example.domain.firebase.OperationType
import com.example.domain.firebase.handleFirestoreError
import com.example.domain.firebase.resolveFirestoreDatabase
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import java.util.UUID

private const val DOFAAT_TAG = "DofaatRepo"
private const val INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

class DofaatFirestoreRepository(
    private val dbProvider: () -> FirebaseFirestore?,
    private val authProvider: () -> FirebaseAuth? = {
        try {
            Firebase.auth
        } catch (_: Throwable) {
            null
        }
    }
) : DofaatRepository {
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
                if (FirebaseApp.getApps(appCtx).isNotEmpty()) Firebase.auth else null
            } catch (_: Throwable) {
                null
            }
        }
    )

    private val firestore: FirebaseFirestore?
        get() = dbProvider()

    private val auth: FirebaseAuth?
        get() = authProvider()

    private val secureRandom = SecureRandom()

    fun currentUidOrNull(): String? = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }

    private fun requireUid(): String {
        return currentUidOrNull()
            ?: throw IllegalStateException("يرجى تسجيل الدخول أولاً لاستخدام قسم دفعات.")
    }

    /**
     * Real-time stream of all Dofaat groups where the authenticated user is a member.
     * Strictly scoped via array-contains on memberUids to match Firestore security rules.
     */
    override fun observeMyGroups(uid: String): Flow<List<DofaatGroup>> {
        val fs = firestore ?: return flowOf(emptyList())
        if (uid.isBlank() || currentUidOrNull() != uid) return flowOf(emptyList())
        return fs.collection("groups")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snapshot ->
                snapshot.documents
                    .mapNotNull { parseGroup(it) }
                    .sortedByDescending { maxOf(it.lastMessageAtMillis, it.createdAtMillis) }
            }
            .catch { cause ->
                val unwrapped = unwrapFirestoreException(cause)
                if (unwrapped is CancellationException) throw unwrapped
                handleFirestoreError(unwrapped, OperationType.LIST, "groups")
                throw unwrapped
            }
    }

    /**
     * Real-time stream of messages inside a specific Dofaat group (members only).
     */
    override fun observeGroupMessages(groupId: String): Flow<List<DofaatMessage>> {
        val fs = firestore ?: return flowOf(emptyList())
        val uid = currentUidOrNull() ?: return flowOf(emptyList())
        if (uid.isBlank() || groupId.isBlank()) return flowOf(emptyList())

        val path = "groups/$groupId/messages"
        return fs.collection("groups")
            .document(groupId)
            .collection("messages")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .limitToLast(200)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { parseMessage(it) }
            }
            .catch { cause ->
                val unwrapped = unwrapFirestoreException(cause)
                if (unwrapped is CancellationException) throw unwrapped
                handleFirestoreError(unwrapped, OperationType.LIST, path)
                throw unwrapped
            }
    }

    /**
     * Creates a new Dofaat group with a unique 6-character invite code and sets the creator as admin.
     */
    override suspend fun createGroup(
        name: String,
        description: String,
        emoji: String,
        accentColorHex: String,
        creatorName: String
    ): Result<DofaatGroup> = withContext(Dispatchers.IO) {
        val fs = firestore
            ?: return@withContext Result.failure(IllegalStateException("خدمة Firestore غير مهيأة حالياً."))
        var targetPath = "groups"
        try {
            val uid = requireUid()
            if (ModerationHelper.isUserBanned(fs, uid)) {
                return@withContext Result.failure(IllegalStateException(BANNED_SEND_MESSAGE))
            }
            val cleanName = name.trim().take(80)
            if (cleanName.length < 2) {
                return@withContext Result.failure(IllegalArgumentException("يرجى إدخال اسم للجروب (حرفان على الأقل)."))
            }
            val cleanDescription = description.trim().take(240)
            val cleanEmoji = emoji.trim().take(16).ifBlank { "📚" }
            val cleanColor = accentColorHex.trim().take(16).ifBlank { "#1A6FE3" }
            val cleanCreatorName = creatorName.trim().take(80).ifBlank {
                auth?.currentUser?.displayName?.trim()?.take(80)?.ifBlank { "طالب مُتعلِّم" } ?: "طالب مُتعلِّم"
            }

            // Pick a fresh 6-char invite code that is not taken yet
            var inviteCode = generateInviteCode()
            repeat(5) {
                val existingInvite = fs.collection("group_invites").document(inviteCode).get().await()
                if (!existingInvite.exists()) return@repeat
                inviteCode = generateInviteCode()
            }

            val groupId = "grp_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            targetPath = "groups/$groupId"

            val groupRef = fs.collection("groups").document(groupId)
            val inviteRef = fs.collection("group_invites").document(inviteCode)

            val memberEntry = mapOf(
                "name" to cleanCreatorName,
                "joinedAt" to FieldValue.serverTimestamp()
            )
            val groupPayload = mutableMapOf<String, Any?>(
                "name" to cleanName,
                "description" to cleanDescription.ifBlank { null },
                "emoji" to cleanEmoji,
                "accentColorHex" to cleanColor,
                "ownerUid" to uid,
                "inviteCode" to inviteCode,
                "members" to mapOf(uid to memberEntry),
                "memberUids" to listOf(uid),
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val invitePayload = mapOf(
                "inviteCode" to inviteCode,
                "groupId" to groupId,
                "ownerUid" to uid,
                "createdAt" to FieldValue.serverTimestamp()
            )

            val batch = fs.batch()
            @Suppress("UNCHECKED_CAST")
            batch.set(groupRef, groupPayload as Map<String, Any>)
            batch.set(inviteRef, invitePayload)
            batch.commit().await()

            val nowMs = System.currentTimeMillis()
            Result.success(
                DofaatGroup(
                    id = groupId,
                    name = cleanName,
                    description = cleanDescription,
                    emoji = cleanEmoji,
                    accentColorHex = cleanColor,
                    ownerUid = uid,
                    inviteCode = inviteCode,
                    members = mapOf(uid to DofaatMember(uid = uid, name = cleanCreatorName, joinedAtMillis = nowMs)),
                    memberUids = listOf(uid),
                    createdAtMillis = nowMs
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, targetPath)
            Result.failure(IllegalStateException(translateFirestoreMessage(e, "تعذر إنشاء الجروب. حاول مرة أخرى.")))
        }
    }

    /**
     * Joins an existing Dofaat group using its exact 6-character invite code.
     */
    override suspend fun joinGroupByInviteCode(
        rawInviteCode: String,
        memberName: String
    ): Result<DofaatGroup> = withContext(Dispatchers.IO) {
        val fs = firestore
            ?: return@withContext Result.failure(IllegalStateException("خدمة Firestore غير مهيأة حالياً."))
        val normalizedCode = rawInviteCode.trim().uppercase()
        if (!Regex("^[A-Z0-9]{6}$").matches(normalizedCode)) {
            return@withContext Result.failure(
                IllegalArgumentException("كود الدعوة يجب أن يكون 6 حروف أو أرقام باللغة الإنجليزية.")
            )
        }
        var targetPath = "group_invites/$normalizedCode"
        try {
            val uid = requireUid()
            if (ModerationHelper.isUserBanned(fs, uid)) {
                return@withContext Result.failure(IllegalStateException(BANNED_SEND_MESSAGE))
            }
            val cleanMemberName = memberName.trim().take(80).ifBlank {
                auth?.currentUser?.displayName?.trim()?.take(80)?.ifBlank { "طالب مُتعلِّم" } ?: "طالب مُتعلِّم"
            }

            val inviteSnap = fs.collection("group_invites").document(normalizedCode).get().await()
            if (!inviteSnap.exists()) {
                return@withContext Result.failure(
                    IllegalArgumentException("كود الدعوة غير صحيح أو الجروب غير موجود.")
                )
            }
            val groupId = inviteSnap.getString("groupId").orEmpty()
            if (groupId.isBlank()) {
                return@withContext Result.failure(IllegalStateException("بيانات كود الدعوة غير صالحة."))
            }

            targetPath = "groups/$groupId"
            val groupRef = fs.collection("groups").document(groupId)

            // Check if already a member first (readable if member; fails with PERMISSION_DENIED if not yet a member)
            val alreadyMemberSnap = runCatching { groupRef.get().await() }.getOrNull()
            if (alreadyMemberSnap != null && alreadyMemberSnap.exists()) {
                val parsed = parseGroup(alreadyMemberSnap)
                if (parsed != null && uid in parsed.memberUids) {
                    return@withContext Result.success(parsed)
                }
            }

            // Perform self-join update proving knowledge of inviteCode to Firestore rules
            groupRef.update(
                mapOf(
                    "members.$uid" to mapOf(
                        "name" to cleanMemberName,
                        "joinedAt" to FieldValue.serverTimestamp()
                    ),
                    "memberUids" to FieldValue.arrayUnion(uid),
                    "lastJoinInviteCode" to normalizedCode
                )
            ).await()

            val joinedSnap = groupRef.get().await()
            val joinedGroup = parseGroup(joinedSnap)
                ?: return@withContext Result.failure(IllegalStateException("تم الانضمام، لكن تعذر تحميل بيانات الجروب."))
            Result.success(joinedGroup)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, targetPath)
            Result.failure(IllegalStateException(translateFirestoreMessage(e, "تعذر الانضمام للجروب. تأكد من صحة الكود.")))
        }
    }

    /**
     * Sends a text message inside a Dofaat group (members only, anti-spoofing enforced).
     */
    override suspend fun sendTextMessage(
        groupId: String,
        senderName: String,
        text: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore
            ?: return@withContext Result.failure(IllegalStateException("خدمة Firestore غير مهيأة حالياً."))
        val cleanText = text.trim()
        if (cleanText.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("اكتب رسالة قبل الإرسال."))
        }
        if (cleanText.length > DOFAAT_MAX_TEXT_CHARS) {
            return@withContext Result.failure(
                IllegalArgumentException("الرسالة طويلة جداً (الحد الأقصى $DOFAAT_MAX_TEXT_CHARS حرف).")
            )
        }
        if (cleanText.toByteArray(Charsets.UTF_8).size > DOFAAT_MAX_MESSAGE_BYTES) {
            return@withContext Result.failure(
                IllegalArgumentException("حجم الرسالة تجاوز الحد الأقصى المسموح (800 كيلوبايت).")
            )
        }

        val path = "groups/$groupId/messages"
        try {
            val uid = requireUid()
            if (ModerationHelper.isUserBanned(fs, uid)) {
                return@withContext Result.failure(IllegalStateException(BANNED_SEND_MESSAGE))
            }
            val cleanSender = senderName.trim().take(80).ifBlank {
                auth?.currentUser?.displayName?.trim()?.take(80)?.ifBlank { "طالب مُتعلِّم" } ?: "طالب مُتعلِّم"
            }
            val msgId = "msg_${UUID.randomUUID().toString().replace("-", "").take(16)}"

            val payload = mapOf<String, Any>(
                "senderUid" to uid,
                "senderName" to cleanSender,
                "type" to "text",
                "text" to cleanText,
                "createdAt" to FieldValue.serverTimestamp()
            )

            fs.collection("groups")
                .document(groupId)
                .collection("messages")
                .document(msgId)
                .set(payload)
                .await()

            runCatching {
                fs.collection("groups").document(groupId).update(
                    mapOf(
                        "lastMessagePreview" to cleanText.take(140),
                        "lastMessageAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            val uid = currentUidOrNull()
            if (e is FirebaseFirestoreException &&
                e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                uid != null &&
                ModerationHelper.isUserBanned(fs, uid)
            ) {
                return@withContext Result.failure(IllegalStateException(BANNED_SEND_MESSAGE))
            }
            Result.failure(IllegalStateException(translateFirestoreMessage(e, "تعذر إرسال الرسالة النصية.")))
        }
    }

    /**
     * Sends a compressed AAC Base64 voice message stored directly in Firestore (no paid Storage).
     * Rejects any message exceeding 800 KB or 60 seconds with a clear Arabic error.
     */
    override suspend fun sendVoiceMessage(
        groupId: String,
        senderName: String,
        audioBase64: String,
        durationMs: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore
            ?: return@withContext Result.failure(IllegalStateException("خدمة Firestore غير مهيأة حالياً."))
        if (audioBase64.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("التسجيل الصوتي فارغ، حاول التسجيل مرة أخرى."))
        }
        val payloadBytes = audioBase64.toByteArray(Charsets.UTF_8).size
        if (payloadBytes > DOFAAT_MAX_MESSAGE_BYTES) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    "حجم الرسالة الصوتية (${payloadBytes / 1024} كيلوبايت) تجاوز الحد الأقصى المسموح (800 كيلوبايت). يرجى تسجيل رسالة أقصر."
                )
            )
        }
        val safeDurationMs = durationMs.coerceIn(100L, DOFAAT_MAX_VOICE_DURATION_MS + 2000L)
        if (durationMs > DOFAAT_MAX_VOICE_DURATION_MS + 2000L) {
            return@withContext Result.failure(
                IllegalArgumentException("الحد الأقصى للرسالة الصوتية هو 60 ثانية فقط.")
            )
        }

        val path = "groups/$groupId/messages"
        try {
            val uid = requireUid()
            if (ModerationHelper.isUserBanned(fs, uid)) {
                return@withContext Result.failure(IllegalStateException(BANNED_SEND_MESSAGE))
            }
            val cleanSender = senderName.trim().take(80).ifBlank {
                auth?.currentUser?.displayName?.trim()?.take(80)?.ifBlank { "طالب مُتعلِّم" } ?: "طالب مُتعلِّم"
            }
            val msgId = "msg_${UUID.randomUUID().toString().replace("-", "").take(16)}"

            val payload = mapOf<String, Any>(
                "senderUid" to uid,
                "senderName" to cleanSender,
                "type" to "voice",
                "audioBase64" to audioBase64,
                "durationMs" to safeDurationMs,
                "createdAt" to FieldValue.serverTimestamp()
            )

            fs.collection("groups")
                .document(groupId)
                .collection("messages")
                .document(msgId)
                .set(payload)
                .await()

            val seconds = (safeDurationMs / 1000L).coerceAtLeast(1L)
            val preview = "🎤 رسالة صوتية (${formatDurationShort(seconds)})"
            runCatching {
                fs.collection("groups").document(groupId).update(
                    mapOf(
                        "lastMessagePreview" to preview,
                        "lastMessageAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            val uid = currentUidOrNull()
            if (e is FirebaseFirestoreException &&
                e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                uid != null &&
                ModerationHelper.isUserBanned(fs, uid)
            ) {
                return@withContext Result.failure(IllegalStateException(BANNED_SEND_MESSAGE))
            }
            Result.failure(IllegalStateException(translateFirestoreMessage(e, "تعذر إرسال الرسالة الصوتية.")))
        }
    }

    override suspend fun deleteMessage(groupId: String, messageId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore
            ?: return@withContext Result.failure(IllegalStateException("خدمة Firestore غير مهيأة حالياً."))
        val path = "groups/$groupId/messages/$messageId"
        try {
            requireUid()
            fs.collection("groups")
                .document(groupId)
                .collection("messages")
                .document(messageId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(IllegalStateException(translateFirestoreMessage(e, "تعذر حذف الرسالة.")))
        }
    }

    override suspend fun reportMessage(
        groupId: String,
        groupName: String,
        message: DofaatMessage,
        reporterName: String,
        reason: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore
            ?: return@withContext Result.failure(IllegalStateException("خدمة Firestore غير مهيأة حالياً."))
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val cleanText = if (message.isVoice && message.text.isBlank()) {
            "🎤 رسالة صوتية (${(message.durationMs / 1000L).coerceAtLeast(1L)} ثانية)"
        } else {
            message.text
        }
        ModerationHelper.submitReport(
            db = fs,
            chatId = groupId,
            chatName = groupName,
            messageCollection = "groups",
            messageId = message.id,
            messageText = cleanText,
            reportedUid = message.senderUid,
            reportedName = message.senderName,
            reporterUid = uid,
            reporterName = reporterName,
            reason = reason
        )
    }

    override suspend fun leaveGroup(groupId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore
            ?: return@withContext Result.failure(IllegalStateException("خدمة Firestore غير مهيأة حالياً."))
        val path = "groups/$groupId"
        try {
            val uid = requireUid()
            fs.collection("groups").document(groupId).update(
                mapOf(
                    "members.$uid" to FieldValue.delete(),
                    "memberUids" to FieldValue.arrayRemove(uid)
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(IllegalStateException(translateFirestoreMessage(e, "تعذر مغادرة الجروب.")))
        }
    }

    private fun generateInviteCode(): String {
        val sb = StringBuilder(6)
        repeat(6) {
            sb.append(INVITE_ALPHABET[secureRandom.nextInt(INVITE_ALPHABET.length)])
        }
        return sb.toString()
    }

    private fun parseGroup(doc: DocumentSnapshot): DofaatGroup? {
        if (!doc.exists()) return null
        val data = doc.data ?: return null
        val name = (data["name"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        val description = (data["description"] as? String).orEmpty()
        val emoji = (data["emoji"] as? String)?.takeIf { it.isNotBlank() } ?: "📚"
        val accentColorHex = (data["accentColorHex"] as? String)?.takeIf { it.isNotBlank() } ?: "#1A6FE3"
        val ownerUid = (data["ownerUid"] as? String).orEmpty()
        val inviteCode = (data["inviteCode"] as? String).orEmpty()
        val memberUids = (data["memberUids"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()

        val rawMembers = data["members"] as? Map<*, *>
        val parsedMembers = buildMap {
            rawMembers?.forEach { (k, v) ->
                val memberUid = k as? String ?: return@forEach
                val entryMap = v as? Map<*, *>
                val memberName = (entryMap?.get("name") as? String)?.ifBlank { "عضو" } ?: "عضو"
                val joinedTs = entryMap?.get("joinedAt") as? Timestamp
                put(
                    memberUid,
                    DofaatMember(
                        uid = memberUid,
                        name = memberName,
                        joinedAtMillis = joinedTs?.toDate()?.time ?: 0L
                    )
                )
            }
        }

        val createdTs = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        val lastMsgTs = doc.getTimestamp("lastMessageAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

        return DofaatGroup(
            id = doc.id,
            name = name,
            description = description,
            emoji = emoji,
            accentColorHex = accentColorHex,
            ownerUid = ownerUid,
            inviteCode = inviteCode,
            members = parsedMembers,
            memberUids = memberUids,
            lastMessagePreview = (data["lastMessagePreview"] as? String).orEmpty(),
            lastMessageAtMillis = lastMsgTs?.toDate()?.time ?: 0L,
            createdAtMillis = createdTs?.toDate()?.time ?: 0L
        )
    }

    private fun parseMessage(doc: DocumentSnapshot): DofaatMessage? {
        if (!doc.exists()) return null
        val data = doc.data ?: return null
        // Immediately hide messages soft-deleted by moderation
        if ((data["isDeleted"] as? Boolean) == true) return null
        val senderUid = (data["senderUid"] as? String).orEmpty()
        val senderName = (data["senderName"] as? String)?.ifBlank { "طالب" } ?: "طالب"
        val type = (data["type"] as? String)?.lowercase() ?: "text"
        val text = (data["text"] as? String).orEmpty()
        val audioBase64 = (data["audioBase64"] as? String).orEmpty()
        val durationMs = (data["durationMs"] as? Number)?.toLong() ?: 0L
        val createdTs = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

        return DofaatMessage(
            id = doc.id,
            senderUid = senderUid,
            senderName = senderName,
            type = type,
            text = text,
            audioBase64 = audioBase64,
            durationMs = durationMs,
            createdAt = createdTs,
            createdAtMillis = createdTs?.toDate()?.time ?: System.currentTimeMillis()
        )
    }

    private fun unwrapFirestoreException(throwable: Throwable): Throwable {
        var current: Throwable? = throwable
        while (current != null) {
            if (current is FirebaseFirestoreException) return current
            current = current.cause
        }
        return throwable
    }

    private fun translateFirestoreMessage(err: Exception, fallback: String): String {
        val code = (err as? FirebaseFirestoreException)?.code
        Log.e(DOFAAT_TAG, "Firestore error ($code): ${err.message}", err)
        return when (code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "ليس لديك صلاحية تنفيذ هذا الإجراء. تأكد من تسجيل الدخول والانضمام للجروب."
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "تعذر الاتصال بخادم Firebase. تحقق من اتصال الإنترنت وحاول مرة أخرى."
            FirebaseFirestoreException.Code.INVALID_ARGUMENT ->
                "حجم البيانات أو صيغة الرسالة غير صالحة (تأكد ألا تتجاوز 800 كيلوبايت)."
            else -> err.localizedMessage?.takeIf { it.isNotBlank() } ?: fallback
        }
    }

    private fun formatDurationShort(totalSeconds: Long): String {
        val mins = totalSeconds / 60
        val secs = totalSeconds % 60
        return "%d:%02d".format(mins, secs)
    }
}
