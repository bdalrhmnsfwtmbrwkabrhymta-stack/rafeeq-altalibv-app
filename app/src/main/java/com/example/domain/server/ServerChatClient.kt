package com.example.domain.server

import com.example.domain.firebase.CloudCohortMessage
import com.google.firebase.Timestamp
import org.json.JSONArray
import org.json.JSONObject

/**
 * شات الدفعة على سيرفر اللابتوب — المرحلة ٤ من storage/BATCH-API.md (§13).
 *
 * كل المسارات هنا Bearer بس، زي الدفعات. الرسالة بترجع بنفس أسماء حقول
 * `CloudCohortMessage`، فالشاشة ما بتتغيّرش:
 * - `attachmentUrl` رابط موقّع بينتهي — ما يتحفظش في الموديل كنسخة دائمة.
 * - المسح ناعم: الرسالة تفضل بـ`deleted:true` ونص فاضي.
 * - الرياكشنز بيرجعها السيرفر كاملة بعد التغيير؛ التطبيق مايحسبش عدد بنفسه.
 * - `id` نص لرقم متزايد، فالترتيب بالـid = ترتيب زمني.
 */
class ServerChatClient(private val storage: ServerStorageClient) {

    /** صفحة رسايل + كورسورين: آخر id وآخر updated (ms). */
    data class Page(
        val messages: List<CloudCohortMessage>,
        val lastId: Long,
        val lastUpdated: Long,
        val hasMore: Boolean
    )

    /** أول تحميل أو تحميل أقدم: `beforeId` بيجيب اللي قبله. */
    suspend fun page(
        batchId: String,
        limit: Int = 50,
        beforeId: Long? = null
    ): Result<Page> {
        val query = buildMap {
            put("limit", limit.toString())
            if (beforeId != null && beforeId > 0) put("before_id", beforeId.toString())
        }
        return storage.getJson("/batch/$batchId/messages", query = query, bearerOnly = true)
            .mapCatching { it.toPage() }
    }

    /**
     * long-poll: بيرجع أول ما يحصل جديد أو تتغيّر رسالة (رياكشن أو مسح).
     * `since_updated` بيغطي التغييرات على رسايل قديمة، فنداء واحد يكفي.
     */
    suspend fun poll(
        batchId: String,
        sinceId: Long,
        sinceUpdated: Long,
        waitSec: Int = 20
    ): Result<Page> {
        val query = mapOf(
            "since_id" to sinceId.toString(),
            "since_updated" to sinceUpdated.toString(),
            "wait" to waitSec.toString()
        )
        return storage.getJson(
            "/batch/$batchId/messages/poll",
            query = query,
            longPollSec = waitSec,
            bearerOnly = true
        ).mapCatching { it.toPage() }
    }

    /** إرسال رسالة. `clientId` ثابت لكل رسالة عشان إعادة المحاولة ما تعملش نسخة تانية. */
    suspend fun send(
        batchId: String,
        text: String,
        clientId: String,
        replyToId: String? = null,
        attachmentType: String = "NONE",
        attachmentPath: String? = null,
        attachmentName: String? = null,
        audioDurationSec: Int = 0
    ): Result<Unit> {
        val body = JSONObject()
            .put("text", text)
            .put("client_id", clientId)
            .put("attachmentType", attachmentType)
            .put("audioDurationSec", audioDurationSec)
        if (!replyToId.isNullOrBlank()) body.put("replyToId", replyToId)
        if (!attachmentPath.isNullOrBlank()) body.put("attachmentPath", attachmentPath)
        if (!attachmentName.isNullOrBlank()) body.put("attachmentName", attachmentName)
        return storage.postJson("/batch/$batchId/messages", body, bearerOnly = true).toUnit()
    }

    /** رياكشن واحد لكل عضو؛ نفس الإيموجي تاني = إزالة. السيرفر بيرجّع الخريطة كاملة. */
    suspend fun react(batchId: String, messageId: String, emoji: String): Result<Unit> =
        storage.postJson(
            "/batch/$batchId/messages/$messageId/react",
            JSONObject().put("emoji", emoji),
            bearerOnly = true
        ).toUnit()

    /**
     * الإشعار المثبّت حقل في الدفعة مش في الشات، بس الشات هو الشاشة اللي بتكتبه (§19 PATCH).
     * المشرف بس، و`rev` قديم = 409.
     */
    suspend fun patchPinnedNotice(batchId: String, notice: String): Result<Unit> =
        storage.patchJson(
            "/batch/$batchId",
            JSONObject().put("pinnedNotice", notice),
            bearerOnly = true
        ).toUnit()

    /** مسح ناعم — صاحب الرسالة أو مشرف. */
    suspend fun delete(batchId: String, messageId: String): Result<Unit> =
        storage.deleteJson("/batch/$batchId/messages/$messageId", bearerOnly = true).toUnit()
}

private fun JSONObject.toPage(): ServerChatClient.Page {
    val arr = optJSONArray("messages") ?: JSONArray()
    val list = (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.toCloudMessage() }
    return ServerChatClient.Page(
        messages = list,
        lastId = optLong("last_id"),
        lastUpdated = optLong("last_updated"),
        hasMore = optBoolean("has_more", false)
    )
}

/** ردّ السيرفر -> `CloudCohortMessage` اللي الشاشة بتقراه، بنفس أسماء الحقول. */
private fun JSONObject.toCloudMessage(): CloudCohortMessage {
    val created = optLong("createdAt", 0L)
    val updated = optLong("updatedAt", created)
    return CloudCohortMessage(
        id = optString("id"),
        cohortId = optString("cohortId"),
        senderUid = optString("senderUid"),
        senderName = optString("senderName"),
        senderInitial = optString("senderInitial").ifBlank { "ط" },
        text = optString("text"),
        replyToId = optString("replyToId").takeIf { it.isNotBlank() && it != "null" },
        replyToPreview = optString("replyToPreview").takeIf { it.isNotBlank() && it != "null" },
        attachmentType = optString("attachmentType", "NONE"),
        attachmentName = optString("attachmentName").takeIf { it.isNotBlank() && it != "null" },
        attachmentPreviewBase64 = null,
        attachmentUrl = optString("attachmentUrl").takeIf { it.isNotBlank() && it != "null" },
        audioDurationSec = optInt("audioDurationSec"),
        reactions = optJSONObject("reactions").toReactionMap(),
        deleted = optBoolean("deleted", false),
        canDelete = optBoolean("canDelete", false),
        createdAt = if (created > 0) created.toTimestamp() else null,
        updatedAt = if (updated > 0) updated.toTimestamp() else null
    )
}

private fun JSONObject?.toReactionMap(): Map<String, Long> {
    if (this == null) return emptyMap()
    return keys().asSequence().associateWith { key -> optLong(key) }
}

private fun Long.toTimestamp(): Timestamp =
    Timestamp(this / 1000L, ((this % 1000L) * 1_000_000L).toInt())

/** زي deleteJson بس بيرجّع وحدة — الكتابة نجحت أو فشلت. */
private fun <T> Result<T>.toUnit(): Result<Unit> =
    if (isSuccess) {
        Result.success(Unit)
    } else {
        Result.failure(exceptionOrNull() ?: IllegalStateException("فشل الطلب"))
    }
