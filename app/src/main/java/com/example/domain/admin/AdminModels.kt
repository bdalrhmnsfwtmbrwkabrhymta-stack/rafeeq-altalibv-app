package com.example.domain.admin

import androidx.annotation.Keep

const val ADMIN_DENIED_MESSAGE = "هذا الحساب لا يملك صلاحية الإدارة"
const val BANNED_SEND_MESSAGE = "تم حظر حسابك من الإرسال"
const val DUPLICATE_REPORT_MESSAGE = "تم الإبلاغ عن هذه الرسالة مسبقًا"

val MODERATION_REPORT_REASONS: List<String> = listOf(
    "إساءة",
    "محتوى غير مناسب",
    "رسائل مزعجة"
)

enum class AdminChatKind(val collectionName: String, val labelAr: String) {
    DOFAAT_GROUP("groups", "دفعات"),
    PUBLIC_CHAT("publicChat", "أفكار متعلم"),
    GENERAL_CHAT("chats", "محادثة"),
    COHORT("cohorts", "غرف الدفعات")
}

enum class ReportStatus(val raw: String, val labelAr: String) {
    OPEN("open", "مفتوح"),
    DISMISSED("dismissed", "تم التجاهل"),
    RESOLVED("resolved", "تمت المعالجة");

    companion object {
        fun fromRaw(value: String?): ReportStatus =
            entries.firstOrNull { it.raw.equals(value, ignoreCase = true) } ?: OPEN
    }
}

@Keep
data class AdminSession(
    val uid: String,
    val email: String,
    val role: String = "admin"
)

@Keep
data class AdminDashboardStats(
    val usersCount: Int = 0,
    val chatsCount: Int = 0,
    val openReportsCount: Int = 0
)

@Keep
data class AdminChatSummary(
    val id: String,
    val name: String,
    val subtitle: String = "",
    val emoji: String = "💬",
    val kind: AdminChatKind,
    val memberCount: Int = 0,
    val messageCount: Int = 0,
    val lastMessagePreview: String = "",
    val lastActivityMillis: Long = 0L
)

@Keep
data class AdminChatMessage(
    val id: String,
    val chatId: String,
    val chatKind: AdminChatKind,
    val senderUid: String,
    val senderName: String,
    val text: String,
    val isVoice: Boolean = false,
    val durationMs: Long = 0L,
    val isDeleted: Boolean = false,
    val deletedBy: String? = null,
    val createdAtMillis: Long = 0L
)

@Keep
data class AdminReportItem(
    val id: String,
    val messageId: String,
    val chatId: String,
    val chatName: String,
    val messageCollection: String,
    val messageText: String,
    val reportedUid: String,
    val reportedName: String,
    val reporterUid: String,
    val reporterName: String,
    val reason: String,
    val status: ReportStatus,
    val reviewedBy: String? = null,
    val createdAtMillis: Long = 0L
)

@Keep
data class AdminBanEntry(
    val uid: String,
    val displayName: String = "",
    val reason: String = "",
    val bannedBy: String = "",
    val bannedAtMillis: Long = 0L
)

@Keep
data class AdminUserSummary(
    val uid: String,
    val displayName: String,
    val email: String = "",
    val phoneNumber: String = "",
    val isBanned: Boolean = false
)

/**
 * Deterministic report document ID matching firestore.rules duplicate-prevention invariant:
 * reportId == chatId + '_' + messageId + '_' + reporterUid
 */
fun buildDeterministicReportId(chatId: String, messageId: String, reporterUid: String): String {
    return "${chatId.trim()}_${messageId.trim()}_${reporterUid.trim()}"
}
