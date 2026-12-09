package com.example.domain.dofaat

import kotlinx.coroutines.flow.Flow

/**
 * Common contract for Dofaat group chat storage:
 * - Production / signed-in users: DofaatFirestoreRepository
 * - Debug-only guest mode: DofaatLocalGuestRepository (strictly in-memory, zero Firestore writes)
 */
interface DofaatRepository {
    fun observeMyGroups(uid: String): Flow<List<DofaatGroup>>

    fun observeGroupMessages(groupId: String): Flow<List<DofaatMessage>>

    suspend fun createGroup(
        name: String,
        description: String,
        emoji: String,
        accentColorHex: String,
        creatorName: String
    ): Result<DofaatGroup>

    suspend fun joinGroupByInviteCode(
        rawInviteCode: String,
        memberName: String
    ): Result<DofaatGroup>

    suspend fun sendTextMessage(
        groupId: String,
        senderName: String,
        text: String
    ): Result<Unit>

    suspend fun sendVoiceMessage(
        groupId: String,
        senderName: String,
        audioBase64: String,
        durationMs: Long
    ): Result<Unit>

    suspend fun deleteMessage(groupId: String, messageId: String): Result<Unit>

    suspend fun reportMessage(
        groupId: String,
        groupName: String,
        message: DofaatMessage,
        reporterName: String,
        reason: String
    ): Result<Unit>

    suspend fun leaveGroup(groupId: String): Result<Unit>
}
