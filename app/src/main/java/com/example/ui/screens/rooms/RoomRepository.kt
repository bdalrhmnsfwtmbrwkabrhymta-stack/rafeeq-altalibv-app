package com.example.ui.screens.rooms

import android.content.Context
import com.example.domain.server.ServerStorageClient
import com.example.domain.server.storageClientFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * قاعة التحديات — عميل الـAPI اللي على سيرفر اللابتوب.
 *
 * المسارات (كلها محتاجة توكن المستخدم):
 *   POST /rooms            {title, name, character}  → كود ٦ أرقام
 *   POST /rooms/join       {code, name, character}
 *   GET  /rooms/<code>?since_id=
 *   POST /rooms/<code>/{reaction|hand|mic|question|page|focus|close|leave}
 */
data class StudyRoomMember(
    val uid: String,
    val name: String,
    val character: String,
    val mic: Boolean,
    val hand: Boolean,
    val joinedAt: Long = 0L
)

data class StudyRoomPage(
    val id: Long,
    val uid: String,
    val imagePath: String,
    val imageUrl: String
)

data class StudyRoomEvent(
    val id: Long,
    val uid: String,
    val kind: String,
    val payload: String,
    val createdAt: Long
)

data class StudyRoom(
    val code: String,
    val status: String,
    val title: String,
    val subject: String = "",
    val seats: Int = 0,
    val ownerUid: String,
    val isOwner: Boolean,
    val focusMinutes: Int,
    val focusSecondsLeft: Int,
    val micLocked: Boolean,
    val members: List<StudyRoomMember>,
    val pages: List<StudyRoomPage>,
    val events: List<StudyRoomEvent>
) {
    val closed: Boolean get() = status != "OPEN"
}

class RoomRepository(private val context: Context) {

    private suspend fun client(): ServerStorageClient? = storageClientFor(context.applicationContext)

    suspend fun createRoom(
        title: String,
        name: String,
        character: String,
        subject: String = "",
        seats: Int = 0
    ): Result<StudyRoom> =
        withContext(Dispatchers.IO) {
            val storage = client()
                ?: return@withContext Result.failure(IllegalStateException("سيرفر متعلم مش متظبط في الإعدادات"))
            val body = JSONObject()
                .put("title", title.trim())
                .put("subject", subject.trim())
                .put("seats", seats)
                .put("name", name.trim())
                .put("character", character)
            storage.postJson("/rooms", body, bearerOnly = true)
                .mapCatching { parseRoom(it.getJSONObject("room")) }
        }

    suspend fun joinRoom(code: String, name: String, character: String): Result<StudyRoom> =
        withContext(Dispatchers.IO) {
            val storage = client()
                ?: return@withContext Result.failure(IllegalStateException("سيرفر متعلم مش متظبط في الإعدادات"))
            val body = JSONObject()
                .put("code", code.trim())
                .put("name", name.trim())
                .put("character", character)
            storage.postJson("/rooms/join", body, bearerOnly = true)
                .mapCatching { parseRoom(it.getJSONObject("room")) }
        }

    suspend fun room(code: String, sinceId: Long = 0L): Result<StudyRoom> =
        withContext(Dispatchers.IO) {
            val storage = client()
                ?: return@withContext Result.failure(IllegalStateException("سيرفر متعلم مش متظبط في الإعدادات"))
            storage.getJson(
                "/rooms/$code",
                query = mapOf("since_id" to sinceId.toString()),
                bearerOnly = true
            ).mapCatching { parseRoom(it.getJSONObject("room")) }
        }

    suspend fun action(
        code: String,
        action: String,
        body: JSONObject = JSONObject()
    ): Result<StudyRoom> = withContext(Dispatchers.IO) {
        val storage = client()
            ?: return@withContext Result.failure(IllegalStateException("سيرفر متعلم مش متظبط في الإعدادات"))
        storage.postJson("/rooms/$code/$action", body, bearerOnly = true)
            .mapCatching { parseRoom(it.getJSONObject("room")) }
    }

    suspend fun uploadPage(bytes: ByteArray, contentType: String): Result<String> =
        withContext(Dispatchers.IO) {
            val storage = client()
                ?: return@withContext Result.failure(IllegalStateException("سيرفر متعلم مش متظبط في الإعدادات"))
            runCatching {
                storage.upload(bytes, contentType, "room-pages/${System.currentTimeMillis()}")
            }
        }

    private fun parseRoom(json: JSONObject): StudyRoom {
        val membersArr = json.optJSONArray("members") ?: JSONArray()
        val pagesArr = json.optJSONArray("pages") ?: JSONArray()
        val eventsArr = json.optJSONArray("events") ?: JSONArray()
        return StudyRoom(
            code = json.optString("code"),
            status = json.optString("status", "OPEN"),
            title = json.optString("title"),
            subject = json.optString("subject"),
            seats = json.optInt("seats"),
            ownerUid = json.optString("owner_uid"),
            isOwner = json.optBoolean("is_owner"),
            focusMinutes = json.optInt("focus_minutes"),
            focusSecondsLeft = json.optInt("focus_seconds_left"),
            micLocked = json.optBoolean("mic_locked"),
            members = (0 until membersArr.length()).mapNotNull { i ->
                membersArr.optJSONObject(i)?.let {
                    StudyRoomMember(
                        uid = it.optString("uid"),
                        name = it.optString("name"),
                        character = it.optString("character"),
                        mic = it.optBoolean("mic"),
                        hand = it.optBoolean("hand"),
                        joinedAt = it.optLong("joined_at")
                    )
                }
            },
            pages = (0 until pagesArr.length()).mapNotNull { i ->
                pagesArr.optJSONObject(i)?.let {
                    StudyRoomPage(
                        id = it.optLong("id"),
                        uid = it.optString("uid"),
                        imagePath = it.optString("image_path"),
                        imageUrl = it.optString("image_url")
                    )
                }
            },
            events = (0 until eventsArr.length()).mapNotNull { i ->
                eventsArr.optJSONObject(i)?.let {
                    StudyRoomEvent(
                        id = it.optLong("id"),
                        uid = it.optString("uid"),
                        kind = it.optString("kind"),
                        payload = it.optString("payload"),
                        createdAt = it.optLong("created_at")
                    )
                }
            }
        )
    }
}
