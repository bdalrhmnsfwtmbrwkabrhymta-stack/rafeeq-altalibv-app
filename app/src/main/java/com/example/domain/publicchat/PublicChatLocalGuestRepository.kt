package com.example.domain.publicchat

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.util.UUID

/**
 * Debug-only in-memory local repository for 'أفكار متعلم' when using Guest Mode (تخطي للتجربة).
 * Never accesses FirebaseAuth or Firestore; all messages and reports remain strictly in memory.
 */
class PublicChatLocalGuestRepository private constructor() : PublicChatRepository {

    companion object {
        const val GUEST_UID = "debug_guest_local_uid"
        const val GUEST_DISPLAY_NAME = "ضيف"

        val instance: PublicChatLocalGuestRepository by lazy { PublicChatLocalGuestRepository() }
    }

    data class LocalDemoReport(
        val id: String,
        val messageId: String,
        val messageCollection: String,
        val messageText: String,
        val reportedUid: String,
        val reporterUid: String,
        val reason: String,
        val createdAtMillis: Long
    )

    private val messagesFlow = MutableStateFlow<List<PublicChatMessage>>(emptyList())
    private val localReports = MutableStateFlow<List<LocalDemoReport>>(emptyList())

    override fun observeLatestMessages(): Flow<List<PublicChatMessage>> {
        return messagesFlow.map { list ->
            list.sortedBy { it.createdAtMillis }.takeLast(PUBLIC_CHAT_LIMIT.toInt())
        }
    }

    override suspend fun sendMessage(
        senderName: String,
        senderPhotoUrl: String?,
        text: String,
        replyTo: PublicChatMessage?
    ): Result<Unit> {
        val cleanText = text.trim()
        if (cleanText.isBlank()) {
            return Result.failure(IllegalArgumentException("اكتب فكرتك أو رسالتك قبل الإرسال."))
        }
        if (cleanText.length > PUBLIC_CHAT_MAX_CHARS) {
            return Result.failure(
                IllegalArgumentException("الرسالة طويلة جدًا (الحد الأقصى $PUBLIC_CHAT_MAX_CHARS حرف).")
            )
        }
        val cleanSender = senderName.trim().take(80).ifBlank { GUEST_DISPLAY_NAME }
        val newMsg = PublicChatMessage(
            id = "demo_pub_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            senderUid = GUEST_UID,
            senderName = cleanSender,
            senderPhotoUrl = senderPhotoUrl?.trim()?.takeIf { it.isNotBlank() },
            text = cleanText,
            createdAtMillis = System.currentTimeMillis(),
            replyToId = replyTo?.id,
            replyToName = replyTo?.senderName,
            replyToText = replyTo?.text?.take(140)
        )
        messagesFlow.update { current -> (current + newMsg).takeLast(PUBLIC_CHAT_LIMIT.toInt()) }
        return Result.success(Unit)
    }

    override suspend fun toggleReaction(messageId: String, emoji: String): Result<Unit> {
        val clean = emoji.trim()
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("إيموجي غير صالح."))
        messagesFlow.update { current ->
            current.map { msg ->
                if (msg.id != messageId) return@map msg
                val reactions = (msg.reactions ?: emptyMap()).toMutableMap()
                val mine = reactions[clean].orEmpty()
                if (GUEST_UID in mine) {
                    val left = mine.filterNot { it == GUEST_UID }
                    if (left.isEmpty()) reactions.remove(clean) else reactions[clean] = left
                } else {
                    reactions[clean] = mine + GUEST_UID
                }
                msg.copy(reactions = reactions.takeIf { it.isNotEmpty() })
            }
        }
        return Result.success(Unit)
    }

    override suspend fun editMessage(messageId: String, newText: String): Result<Unit> {
        val cleanText = newText.trim()
        if (cleanText.isBlank()) {
            return Result.failure(IllegalArgumentException("لا يمكن حفظ رسالة فارغة."))
        }
        if (cleanText.length > PUBLIC_CHAT_MAX_CHARS) {
            return Result.failure(
                IllegalArgumentException("الرسالة طويلة جدًا (الحد الأقصى $PUBLIC_CHAT_MAX_CHARS حرف).")
            )
        }
        val existing = messagesFlow.value.firstOrNull { it.id == messageId }
            ?: return Result.failure(IllegalArgumentException("الرسالة غير موجودة."))
        if (existing.senderUid != GUEST_UID) {
            return Result.failure(IllegalStateException("يمكنك تعديل رسائلك فقط."))
        }
        messagesFlow.update { current ->
            current.map { msg -> if (msg.id == messageId) msg.copy(text = cleanText) else msg }
        }
        return Result.success(Unit)
    }

    override suspend fun deleteMessage(messageId: String): Result<Unit> {
        val existing = messagesFlow.value.firstOrNull { it.id == messageId }
            ?: return Result.failure(IllegalArgumentException("الرسالة غير موجودة."))
        if (existing.senderUid != GUEST_UID) {
            return Result.failure(IllegalStateException("يمكنك حذف رسائلك فقط."))
        }
        messagesFlow.update { current -> current.filterNot { it.id == messageId } }
        return Result.success(Unit)
    }

    override suspend fun reportMessage(message: PublicChatMessage, reason: String): Result<Unit> {
        val cleanReason = reason.trim()
        if (cleanReason !in PUBLIC_CHAT_REPORT_REASONS) {
            return Result.failure(IllegalArgumentException("يرجى اختيار سبب صحيح للإبلاغ."))
        }
        val alreadyReported = localReports.value.any {
            it.messageId == message.id && it.reporterUid == GUEST_UID
        }
        if (alreadyReported) {
            return Result.failure(IllegalStateException(com.example.domain.admin.DUPLICATE_REPORT_MESSAGE))
        }
        val report = LocalDemoReport(
            id = "demo_rep_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            messageId = message.id,
            messageCollection = PUBLIC_CHAT_COLLECTION,
            messageText = message.text.take(PUBLIC_CHAT_MAX_CHARS),
            reportedUid = message.senderUid,
            reporterUid = GUEST_UID,
            reason = cleanReason,
            createdAtMillis = System.currentTimeMillis()
        )
        localReports.update { it + report }
        return Result.success(Unit)
    }
}
