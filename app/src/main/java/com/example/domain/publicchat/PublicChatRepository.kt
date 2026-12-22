package com.example.domain.publicchat

import kotlinx.coroutines.flow.Flow

/**
 * Common abstraction for 'أفكار متعلم' text-only public chat.
 * - Signed-in users: PublicChatFirestoreRepository (Firestore publicChat + reports)
 * - Debug-only guest mode: PublicChatLocalGuestRepository (in-memory only, zero Firestore access)
 */
interface PublicChatRepository {
    fun observeLatestMessages(): Flow<List<PublicChatMessage>>

    suspend fun sendMessage(
        senderName: String,
        senderPhotoUrl: String?,
        text: String,
        replyTo: PublicChatMessage? = null
    ): Result<Unit>

    /** يضيف/يشيل رياكشن (إيموجي) من الرسالة باسم المستخدم الحالي. */
    suspend fun toggleReaction(messageId: String, emoji: String): Result<Unit>

    suspend fun editMessage(
        messageId: String,
        newText: String
    ): Result<Unit>

    suspend fun deleteMessage(messageId: String): Result<Unit>

    suspend fun reportMessage(
        message: PublicChatMessage,
        reason: String
    ): Result<Unit>
}
