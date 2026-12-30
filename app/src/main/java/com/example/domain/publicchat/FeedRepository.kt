package com.example.domain.publicchat

import android.content.Context
import com.example.domain.server.ServerStorageClient
import com.example.domain.server.storageClientFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * «أفكار متعلم» — الفيد على سيرفر اللابتوب: بوستات، لايكات، تعليقات.
 *
 * كل حاجة على السيرفر، مفيش أي بيانات محلية ولا افتراضية. البوست الجديد
 * بيتحفظ بحالة PENDING وبيظهر للكل بعد موافقة الإدارة (`/posts/<id>/approve`).
 */
data class FeedPost(
    val id: Long,
    val uid: String,
    val authorName: String,
    val text: String,
    val imageUrl: String,
    val status: String,
    val createdAt: Long,
    val likes: Int,
    val liked: Boolean,
    val comments: Int
) {
    val pending: Boolean get() = status == "PENDING"
}

data class FeedComment(
    val id: Long,
    val uid: String,
    val authorName: String,
    val text: String,
    val createdAt: Long,
    /** تعليق محلي لسه السيرفر ما أكّدوش — بيظهر لصاحبه فورًا. */
    val pending: Boolean = false
)

class FeedRepository(private val context: Context) {

    private suspend fun client(): ServerStorageClient? = storageClientFor(context.applicationContext)

    suspend fun posts(limit: Int = 20): Result<List<FeedPost>> = withContext(Dispatchers.IO) {
        val storage = client()
            ?: return@withContext Result.failure(IllegalStateException("سيرفر متعلم مش متظبط في الإعدادات"))
        storage.getJson("/posts", query = mapOf("limit" to limit.toString()), bearerOnly = false)
            .mapCatching { json ->
                val arr = json.optJSONArray("posts") ?: JSONArray()
                (0 until arr.length()).mapNotNull { index ->
                    arr.optJSONObject(index)?.let { parsePost(it) }
                }
            }
    }

    suspend fun createPost(
        text: String,
        authorName: String,
        imagePath: String = ""
    ): Result<FeedPost> = withContext(Dispatchers.IO) {
        val storage = client()
            ?: return@withContext Result.failure(IllegalStateException("سيرفر متعلم مش متظبط في الإعدادات"))
        val body = JSONObject()
            .put("text", text.trim())
            .put("author_name", authorName.trim())
            .put("image_path", imagePath.trim())
        storage.postJson("/posts", body, bearerOnly = false).mapCatching { json ->
            parsePost(json.getJSONObject("post"))
        }
    }

    suspend fun toggleLike(postId: Long): Result<Pair<Boolean, Int>> = withContext(Dispatchers.IO) {
        val storage = client()
            ?: return@withContext Result.failure(IllegalStateException("سيرفر متعلم مش متظبط في الإعدادات"))
        storage.postJson("/posts/$postId/like", JSONObject(), bearerOnly = false)
            .mapCatching { json -> json.optBoolean("liked") to json.optInt("likes") }
    }

    suspend fun comments(postId: Long): Result<List<FeedComment>> = withContext(Dispatchers.IO) {
        val storage = client()
            ?: return@withContext Result.failure(IllegalStateException("سيرفر متعلم مش متظبط في الإعدادات"))
        storage.getJson("/posts/$postId/comments", bearerOnly = false).mapCatching { json ->
            val arr = json.optJSONArray("comments") ?: JSONArray()
            (0 until arr.length()).mapNotNull { index ->
                arr.optJSONObject(index)?.let { parseComment(it) }
            }
        }
    }

    suspend fun addComment(
        postId: Long,
        text: String,
        authorName: String
    ): Result<FeedComment> = withContext(Dispatchers.IO) {
        val storage = client()
            ?: return@withContext Result.failure(IllegalStateException("سيرفر متعلم مش متظبط في الإعدادات"))
        val body = JSONObject().put("text", text.trim()).put("author_name", authorName.trim())
        storage.postJson("/posts/$postId/comments", body, bearerOnly = false).mapCatching { json ->
            parseComment(json.getJSONObject("comment"))
        }
    }

    /** رفع صورة البوست على نفس مسار الملفات، وبيرجّع المسار اللي يتحفظ في البوست. */
    suspend fun uploadImage(bytes: ByteArray, contentType: String): Result<String> =
        withContext(Dispatchers.IO) {
            val storage = client()
                ?: return@withContext Result.failure(IllegalStateException("سيرفر متعلم مش متظبط في الإعدادات"))
            runCatching {
                storage.upload(bytes, contentType, "posts/${System.currentTimeMillis()}")
            }
        }

    private fun parsePost(json: JSONObject) = FeedPost(
        id = json.optLong("id"),
        uid = json.optString("uid"),
        authorName = json.optString("author_name"),
        text = json.optString("text"),
        imageUrl = json.optString("image_url"),
        status = json.optString("status"),
        createdAt = json.optLong("created_at"),
        likes = json.optInt("likes"),
        liked = json.optBoolean("liked"),
        comments = json.optInt("comments")
    )

    private fun parseComment(json: JSONObject) = FeedComment(
        id = json.optLong("id"),
        uid = json.optString("uid"),
        authorName = json.optString("author_name"),
        text = json.optString("text"),
        createdAt = json.optLong("created_at")
    )
}
