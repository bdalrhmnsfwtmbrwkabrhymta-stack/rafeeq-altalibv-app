package com.example.domain.publicchat

import android.content.Context
import com.example.domain.server.ServerStorageClient
import com.example.domain.server.storageClientFor
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * «أفكار متعلم» على سيرفر اللابتوب — غرفة واحدة اسمها `publicChat` (نفس اسم الكوليكشن القديم).
 *
 * مفيش أي Firestore هنا: القراية من `GET /msgs`، والإرسال/الرياكشن/التعديل/الحذف/الإبلاغ
 * من مسارات `/msg` و`/react` و`/report`. الهوية من توكن الحساب (Bearer) — السيرفر بيعرف
 * مين بيكتب من التوكن، مش من أي حقل في الريكوست.
 */
class PublicChatServerRepository(context: Context) : PublicChatRepository {

    private val appContext = context.applicationContext
    private var cachedClient: ServerPublicChatClient? = null

    /** العميل من إعدادات الجهاز (baseUrl + token) — بيتبني مرة واحدة وبيفضل محفوظ. */
    private suspend fun client(): ServerPublicChatClient {
        cachedClient?.let { return it }
        val storage = storageClientFor(appContext)
            ?: throw IllegalStateException("سيرفر متعلم مش متظبط في الإعدادات")
        return ServerPublicChatClient(storage).also { cachedClient = it }
    }

    private suspend fun withClient(block: suspend (ServerPublicChatClient) -> Result<Unit>): Result<Unit> =
        try {
            block(client())
        } catch (t: Throwable) {
            Result.failure(t)
        }

    override fun observeLatestMessages(): Flow<List<PublicChatMessage>> = flow {
        var lastSignature: List<String>? = null
        while (true) {
            val result = runCatching { client().messages() }.getOrNull()
            val rows = result?.getOrNull()
            if (rows == null) {
                // مفيش اتصال بالسيرفر: نستنى ونحاول تاني بدل ما نفضّي الشاشة
                delay(RETRY_MS)
                continue
            }
            val messages = rows.mapNotNull { parseMessage(it) }
            val signature = messages.map { message ->
                buildString {
                    append(message.id).append('|').append(message.text).append('|')
                    message.reactions?.forEach { (emoji, uids) -> append(emoji).append(uids.size) }
                }
            }
            if (signature != lastSignature) {
                lastSignature = signature
                emit(messages)
            }
            delay(POLL_MS)
        }
    }

    override suspend fun sendMessage(
        senderName: String,
        senderPhotoUrl: String?,
        text: String,
        replyTo: PublicChatMessage?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val clean = text.trim()
        if (clean.isEmpty()) return@withContext Result.failure(IllegalArgumentException("اكتب حاجة الأول"))
        if (clean.length > PUBLIC_CHAT_MAX_CHARS) {
            return@withContext Result.failure(
                IllegalArgumentException("الرسالة أطول من $PUBLIC_CHAT_MAX_CHARS حرف")
            )
        }
        withClient {
            it.send(senderName.trim().take(80).ifBlank { "طالب متعلم" }, clean, replyTo?.id?.toLongOrNull())
        }
    }

    override suspend fun toggleReaction(messageId: String, emoji: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val id = messageId.toLongOrNull()
                ?: return@withContext Result.failure(IllegalStateException("رسالة غير معروفة"))
            withClient { it.react(id, emoji) }
        }

    override suspend fun editMessage(messageId: String, newText: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val id = messageId.toLongOrNull()
                ?: return@withContext Result.failure(IllegalStateException("رسالة غير معروفة"))
            val clean = newText.trim()
            if (clean.isEmpty()) return@withContext Result.failure(IllegalArgumentException("اكتب حاجة الأول"))
            withClient { it.edit(id, clean) }
        }

    override suspend fun deleteMessage(messageId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val id = messageId.toLongOrNull()
                ?: return@withContext Result.failure(IllegalStateException("رسالة غير معروفة"))
            withClient { it.delete(id) }
        }

    override suspend fun reportMessage(message: PublicChatMessage, reason: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val id = message.id.toLongOrNull()
                ?: return@withContext Result.failure(IllegalStateException("رسالة غير معروفة"))
            withClient { it.report(id, reason.trim().take(200)) }
        }

    private fun parseMessage(json: JSONObject): PublicChatMessage? {
        if (json.optBoolean("deleted", false)) return null
        val kind = json.optString("kind")
        if (kind.isNotBlank() && kind != "text") return null
        val id = json.optLong("id", 0L)
        if (id <= 0L) return null
        val millis = json.optLong("created_at", 0L)
        val reactions = json.optJSONArray("reactions")?.let { arr -> reactionsOf(arr) }
        return PublicChatMessage(
            id = id.toString(),
            senderUid = json.optString("sender"),
            senderName = json.optString("sender_name").ifBlank { "طالب متعلم" },
            senderPhotoUrl = null,
            text = json.optString("body"),
            createdAt = Timestamp(millis / 1000L, ((millis % 1000L) * 1_000_000L).toInt()),
            createdAtMillis = millis,
            replyToId = json.optLong("reply_to", 0L).takeIf { it > 0L }?.toString(),
            replyToName = null,
            replyToText = json.optString("reply_preview").takeIf { it.isNotBlank() },
            reactions = reactions?.takeIf { it.isNotEmpty() }
        )
    }

    private fun reactionsOf(arr: JSONArray): Map<String, List<String>> {
        val map = LinkedHashMap<String, List<String>>()
        for (index in 0 until arr.length()) {
            val item = arr.optJSONObject(index) ?: continue
            val emoji = item.optString("emoji")
            val senders = item.optJSONArray("senders") ?: continue
            val uids = (0 until senders.length()).mapNotNull { i ->
                senders.optString(i).takeIf { it.isNotBlank() }
            }
            if (emoji.isNotBlank() && uids.isNotEmpty()) map[emoji] = uids
        }
        return map
    }

    private companion object {
        const val POLL_MS = 3_000L
        const val RETRY_MS = 5_000L
    }
}

/**
 * عميل الغرفة على سيرفر اللابتوب: ست مسارات بس، كلها Bearer.
 * الأرقام بتاعة الرسايل أرقام (SQLite) — الشاشة بتشوفها كنص.
 */
class ServerPublicChatClient(private val storage: ServerStorageClient) {

    suspend fun messages(limit: Int = PUBLIC_CHAT_LIMIT.toInt()): Result<List<JSONObject>> =
        storage.getJson(
            "/msgs",
            query = mapOf(
                "room" to ROOM,
                "limit" to limit.toString(),
                // من غير before_id السيرفر بيرجّع أقدم صفحة (id > since_id تصاعدي)،
                // وإحنا عايزين آخر رسايل الغرفة — فبنقوله هات اللي قبل آخر رقم ممكن.
                "before_id" to LATEST_CURSOR
            ),
            bearerOnly = true
        ).mapCatching { json ->
            val arr = json.optJSONArray("messages") ?: JSONArray()
            (0 until arr.length()).mapNotNull { index -> arr.optJSONObject(index) }
        }

    suspend fun send(senderName: String, text: String, replyToId: Long?): Result<Unit> {
        val body = JSONObject()
            .put("room", ROOM)
            .put("sender_name", senderName)
            .put("kind", "text")
            .put("body", text)
            .put("client_id", UUID.randomUUID().toString())
        if (replyToId != null && replyToId > 0L) body.put("reply_to", replyToId)
        return storage.postJson("/msg", body, bearerOnly = true).toUnit()
    }

    suspend fun react(messageId: Long, emoji: String): Result<Unit> =
        storage.postJson(
            "/react",
            JSONObject().put("message_id", messageId).put("emoji", emoji),
            bearerOnly = true
        ).toUnit()

    suspend fun edit(messageId: Long, text: String): Result<Unit> =
        storage.patchJson("/msg/$messageId", JSONObject().put("body", text), bearerOnly = true).toUnit()

    suspend fun delete(messageId: Long): Result<Unit> =
        storage.deleteJson("/msg/$messageId", bearerOnly = true).toUnit()

    suspend fun report(messageId: Long, reason: String): Result<Unit> =
        storage.postJson(
            "/report",
            JSONObject().put("room", ROOM).put("message_id", messageId).put("reason", reason),
            bearerOnly = true
        ).toUnit()

    private fun <T> Result<T>.toUnit(): Result<Unit> =
        if (isSuccess) Result.success(Unit)
        else Result.failure(exceptionOrNull() ?: IllegalStateException("فشل الطلب"))

    companion object {
        const val ROOM = "publicChat"
        // رقم أكبر من أي message id ممكن — معناها «هات آخر صفحة».
        const val LATEST_CURSOR = "2000000000"
    }
}
