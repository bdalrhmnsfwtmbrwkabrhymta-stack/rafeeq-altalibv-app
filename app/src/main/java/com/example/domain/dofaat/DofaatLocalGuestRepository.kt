package com.example.domain.dofaat

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.security.SecureRandom
import java.util.UUID

/**
 * In-memory local repository used ONLY in Debug Guest Mode (BuildConfig.DEBUG).
 * Never accesses FirebaseAuth or Firestore; all groups, invite codes, and text/voice messages
 * remain strictly local in memory for safe offline testing.
 */
class DofaatLocalGuestRepository private constructor() : DofaatRepository {

    companion object {
        const val GUEST_UID = "debug_guest_local_uid"
        const val GUEST_DISPLAY_NAME = "ضيف"
        private const val INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

        val instance: DofaatLocalGuestRepository by lazy { DofaatLocalGuestRepository() }
    }

    private val random = SecureRandom()

    private val groupsState = MutableStateFlow<List<DofaatGroup>>(emptyList())

    private val messagesState = MutableStateFlow<Map<String, List<DofaatMessage>>>(emptyMap())
    private val reportedKeys = mutableSetOf<String>()

    override fun observeMyGroups(uid: String): Flow<List<DofaatGroup>> {
        return groupsState.map { allGroups ->
            allGroups
                .filter { uid in it.memberUids }
                .sortedByDescending { maxOf(it.lastMessageAtMillis, it.createdAtMillis) }
        }
    }

    override fun observeGroupMessages(groupId: String): Flow<List<DofaatMessage>> {
        return messagesState.map { all ->
            all[groupId].orEmpty().sortedBy { it.createdAtMillis }
        }
    }

    override suspend fun createGroup(
        name: String,
        description: String,
        emoji: String,
        accentColorHex: String,
        creatorName: String
    ): Result<DofaatGroup> {
        val cleanName = name.trim()
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("يرجى كتابة اسم الجروب (حرفان على الأقل)."))
        }
        val now = System.currentTimeMillis()
        val inviteCode = generateUniqueCode()
        val cleanCreator = creatorName.trim().ifBlank { GUEST_DISPLAY_NAME }
        val newGroup = DofaatGroup(
            id = "guest_grp_${UUID.randomUUID().toString().take(8)}",
            name = cleanName.take(80),
            description = description.trim().take(240),
            emoji = emoji.trim().ifBlank { "📚" },
            accentColorHex = accentColorHex.trim().ifBlank { "#1A6FE3" },
            ownerUid = GUEST_UID,
            inviteCode = inviteCode,
            members = mapOf(GUEST_UID to DofaatMember(GUEST_UID, cleanCreator, now)),
            memberUids = listOf(GUEST_UID),
            lastMessagePreview = "تم إنشاء الجروب (وضع التجربة المحلي)",
            lastMessageAtMillis = now,
            createdAtMillis = now
        )
        groupsState.update { listOf(newGroup) + it }
        messagesState.update { it + (newGroup.id to emptyList()) }
        return Result.success(newGroup)
    }

    override suspend fun joinGroupByInviteCode(
        rawInviteCode: String,
        memberName: String
    ): Result<DofaatGroup> {
        val code = rawInviteCode.trim().uppercase()
        if (!Regex("^[A-Z0-9]{6}$").matches(code)) {
            return Result.failure(IllegalArgumentException("كود الدعوة يجب أن يتكون من 6 أحرف أو أرقام إنجليزية."))
        }
        val target = groupsState.value.firstOrNull { it.inviteCode.equals(code, ignoreCase = true) }
            ?: return Result.failure(
                IllegalArgumentException("كود الدعوة غير موجود محلياً. أنشئ جروباً أولاً أو أدخل كود دعوة صحيح.")
            )
        if (GUEST_UID in target.memberUids) {
            return Result.success(target)
        }
        val now = System.currentTimeMillis()
        val cleanName = memberName.trim().ifBlank { GUEST_DISPLAY_NAME }
        val updated = target.copy(
            members = target.members + (GUEST_UID to DofaatMember(GUEST_UID, cleanName, now)),
            memberUids = target.memberUids + GUEST_UID
        )
        groupsState.update { list -> list.map { if (it.id == updated.id) updated else it } }
        return Result.success(updated)
    }

    override suspend fun sendTextMessage(
        groupId: String,
        senderName: String,
        text: String
    ): Result<Unit> {
        val cleanText = text.trim()
        if (cleanText.isBlank()) {
            return Result.failure(IllegalArgumentException("لا يمكن إرسال رسالة فارغة."))
        }
        if (cleanText.length > DOFAAT_MAX_TEXT_CHARS) {
            return Result.failure(IllegalArgumentException("الرسالة طويلة جداً (الحد الأقصى $DOFAAT_MAX_TEXT_CHARS حرف)."))
        }
        val now = System.currentTimeMillis()
        val msg = DofaatMessage(
            id = "guest_msg_${UUID.randomUUID().toString().take(8)}",
            senderUid = GUEST_UID,
            senderName = senderName.trim().ifBlank { GUEST_DISPLAY_NAME },
            type = "text",
            text = cleanText,
            createdAtMillis = now
        )
        messagesState.update { all ->
            val current = all[groupId].orEmpty()
            all + (groupId to (current + msg))
        }
        groupsState.update { list ->
            list.map { grp ->
                if (grp.id == groupId) {
                    grp.copy(lastMessagePreview = cleanText.take(120), lastMessageAtMillis = now)
                } else grp
            }
        }
        return Result.success(Unit)
    }

    override suspend fun sendVoiceMessage(
        groupId: String,
        senderName: String,
        audioBase64: String,
        durationMs: Long
    ): Result<Unit> {
        val cleanBase64 = audioBase64.trim()
        if (cleanBase64.isBlank()) {
            return Result.failure(IllegalArgumentException("تعذر قراءة التسجيل الصوتي."))
        }
        if (cleanBase64.toByteArray(Charsets.UTF_8).size > DOFAAT_MAX_MESSAGE_BYTES) {
            return Result.failure(
                IllegalArgumentException("حجم الرسالة الصوتية تجاوز الحد الأقصى المسموح (800 كيلوبايت).")
            )
        }
        if (durationMs > DOFAAT_MAX_VOICE_DURATION_MS + 2000L) {
            return Result.failure(IllegalArgumentException("مدة التسجيل الصوتي تجاوزت الحد الأقصى (60 ثانية)."))
        }
        val now = System.currentTimeMillis()
        val safeDuration = durationMs.coerceIn(100L, DOFAAT_MAX_VOICE_DURATION_MS)
        val msg = DofaatMessage(
            id = "guest_voice_${UUID.randomUUID().toString().take(8)}",
            senderUid = GUEST_UID,
            senderName = senderName.trim().ifBlank { GUEST_DISPLAY_NAME },
            type = "voice",
            audioBase64 = cleanBase64,
            durationMs = safeDuration,
            createdAtMillis = now
        )
        messagesState.update { all ->
            val current = all[groupId].orEmpty()
            all + (groupId to (current + msg))
        }
        groupsState.update { list ->
            list.map { grp ->
                if (grp.id == groupId) {
                    grp.copy(lastMessagePreview = "🎤 رسالة صوتية", lastMessageAtMillis = now)
                } else grp
            }
        }
        return Result.success(Unit)
    }

    override suspend fun deleteMessage(groupId: String, messageId: String): Result<Unit> {
        messagesState.update { all ->
            val current = all[groupId].orEmpty()
            all + (groupId to current.filterNot { it.id == messageId })
        }
        return Result.success(Unit)
    }

    override suspend fun reportMessage(
        groupId: String,
        groupName: String,
        message: DofaatMessage,
        reporterName: String,
        reason: String
    ): Result<Unit> {
        val cleanReason = reason.trim()
        if (cleanReason !in com.example.domain.admin.MODERATION_REPORT_REASONS) {
            return Result.failure(IllegalArgumentException("يرجى اختيار سبب صحيح للإبلاغ."))
        }
        val key = "${groupId}_${message.id}_$GUEST_UID"
        if (!reportedKeys.add(key)) {
            return Result.failure(IllegalStateException(com.example.domain.admin.DUPLICATE_REPORT_MESSAGE))
        }
        return Result.success(Unit)
    }

    override suspend fun leaveGroup(groupId: String): Result<Unit> {
        val target = groupsState.value.firstOrNull { it.id == groupId }
            ?: return Result.failure(IllegalStateException("الجروب غير موجود."))
        if (target.ownerUid == GUEST_UID) {
            return Result.failure(IllegalStateException("أنت أدمن هذا الجروب ولا يمكنك مغادرته."))
        }
        groupsState.update { list ->
            list.map { grp ->
                if (grp.id == groupId) {
                    grp.copy(
                        members = grp.members - GUEST_UID,
                        memberUids = grp.memberUids.filterNot { it == GUEST_UID }
                    )
                } else grp
            }
        }
        return Result.success(Unit)
    }

    private fun generateUniqueCode(): String {
        val existingCodes = groupsState.value.map { it.inviteCode }.toSet()
        repeat(10) {
            val candidate = buildString(6) {
                repeat(6) { append(INVITE_ALPHABET[random.nextInt(INVITE_ALPHABET.length)]) }
            }
            if (candidate !in existingCodes) return candidate
        }
        return "TST${(100..999).random()}"
    }
}
