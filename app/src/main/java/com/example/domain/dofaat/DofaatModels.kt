package com.example.domain.dofaat

import androidx.annotation.Keep
import com.google.firebase.Timestamp

const val DOFAAT_MAX_VOICE_DURATION_MS = 60_000L
const val DOFAAT_MAX_MESSAGE_BYTES = 800 * 1024 // 800 KB (819,200 bytes)
const val DOFAAT_MAX_TEXT_CHARS = 4000

@Keep
data class DofaatMember(
    val uid: String = "",
    val name: String = "",
    val joinedAtMillis: Long = 0L
)

@Keep
data class DofaatGroup(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val emoji: String = "📚",
    val accentColorHex: String = "#1A6FE3",
    val ownerUid: String = "",
    val inviteCode: String = "",
    val members: Map<String, DofaatMember> = emptyMap(),
    val memberUids: List<String> = emptyList(),
    val lastMessagePreview: String = "",
    val lastMessageAtMillis: Long = 0L,
    val createdAtMillis: Long = 0L
) {
    val memberCount: Int
        get() = maxOf(members.size, memberUids.size)

    fun isAdmin(uid: String?): Boolean = !uid.isNullOrBlank() && ownerUid == uid
}

@Keep
data class DofaatMessage(
    val id: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val type: String = "text", // "text" or "voice"
    val text: String = "",
    val audioBase64: String = "",
    val durationMs: Long = 0L,
    val createdAt: Timestamp? = null,
    val createdAtMillis: Long = 0L
) {
    val isVoice: Boolean
        get() = type.equals("voice", ignoreCase = true)
}

data class VoiceRecordingResult(
    val audioBase64: String,
    val durationMs: Long,
    val encodedBytes: Int
)

data class VoicePlaybackUiState(
    val playingMessageId: String? = null,
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val errorMessage: String? = null
)

data class DofaatGroupColorOption(
    val hex: String,
    val labelAr: String
)

object DofaatCatalog {
    val emojis = listOf("📚", "🎓", "⚡", "🧪", "📐", "💻", "🌙", "🏆", "🎯", "🔥")

    val colorOptions = listOf(
        DofaatGroupColorOption("#1A6FE3", "أزرق ملكي"),
        DofaatGroupColorOption("#10B981", "زمردي"),
        DofaatGroupColorOption("#6C5CE7", "بنفسجي"),
        DofaatGroupColorOption("#F59E0B", "كهرماني"),
        DofaatGroupColorOption("#EF4444", "مرجاني"),
        DofaatGroupColorOption("#0EA5E9", "سماوي")
    )
}
