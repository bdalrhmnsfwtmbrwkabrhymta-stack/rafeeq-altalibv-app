package com.example.domain.publicchat

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

const val PUBLIC_CHAT_COLLECTION = "publicChat"
const val REPORTS_COLLECTION = "reports"
const val PUBLIC_CHAT_MAX_CHARS = 1000
const val PUBLIC_CHAT_LIMIT = 100L

val PUBLIC_CHAT_REPORT_REASONS: List<String> =
    com.example.domain.admin.MODERATION_REPORT_REASONS

@Keep
@IgnoreExtraProperties
data class PublicChatMessage(
    @DocumentId val id: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val senderPhotoUrl: String? = null,
    val text: String = "",
    val createdAt: Timestamp? = null,
    val createdAtMillis: Long = 0L
)
