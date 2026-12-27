package com.example.domain.videos

import android.content.Context
import com.example.domain.computer.ComputerCurriculum
import com.example.domain.computer.ComputerVideo
import com.example.domain.server.ServerStorageClient
import com.hawas.study.dofaati.data.BatchBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * مكتبة الفيديوهات: السيرفر هو المصدر، والجهاز كاش.
 *
 * الفيديوهات اللي كانت مكتوبة في الكود بتترفع مرة واحدة للسيرفر
 * (`POST /videos/import` — idempotent)، وبعد كده القراية من `GET /videos`
 * مع كاش محلي، ولو مفيش نت بنعرض الكاش، ولو مفيش كاش خالص بنرجع للمكتوب
 * في الكود — يعني مفيش فيديو بيختفي.
 *
 * الفلاج مقفول = مفيش أي نداء سيرفر، والمكتوب في الكود زي ما هو.
 */
object VideoLibrary {

    const val MODULE_COMPUTER = "computer"
    const val MODULE_ENGLISH = "english"

    private const val PREFS = "video_library_cache"
    private const val KEY_PREFIX = "cache_"

    data class ServerVideo(
        val id: Long,
        val module: String,
        val title: String,
        val videoId: String,
        val url: String,
        val channel: String,
        val lessonId: String,
        val position: Int
    ) {
        fun toComputerVideo(): ComputerVideo =
            ComputerVideo(title = title, channel = channel, videoId = videoId)
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---------------------------------------------------------------- القراءة

    /** كل فيديوهات مادة: من السيرفر لو الفلاج مفتوح، وإلا الكاش، وإلا المكتوب في الكود. */
    suspend fun forModule(context: Context, module: String): List<ServerVideo> =
        withContext(Dispatchers.IO) {
            if (BatchBackend.isServer) {
                val remote = fetch(context, module)
                if (remote.isNotEmpty()) return@withContext remote
            }
            cached(context, module)
        }

    /**
     * نتيجة محاولة جلب فيديو الدرس من السيرفر.
     *
     * قبل كده كانت الدالة بترجع ComputerVideo? — وnull معناها «مفيش فيديو» أو
     * «السيرفر واقع» في نفس الوقت، فالشاشة مكانتش تقدر تقول للمستخدم أي واحدة.
     */
    sealed class LessonVideoResult {
        data class Found(val video: ComputerVideo) : LessonVideoResult()
        /** السيرفر رجّع رد سليم بس مفيش فيديو للدرس ده. */
        object None : LessonVideoResult()
        /** السيرفر مش متاح (شبكة/خطأ) — الفيديو اللي بيتعرض مدمج. */
        object Unavailable : LessonVideoResult()
    }

    /** فيديو درس معيّن: اللي على السيرفر بيكسب، ولو مفيش نرجع اللي في الكود. */
    suspend fun videoForLesson(
        context: Context,
        module: String,
        lessonId: String,
        fallback: ComputerVideo?
    ): ComputerVideo? {
        val rows = forModule(context, module)
        val match = rows.firstOrNull { it.lessonId == lessonId && it.videoId.isNotBlank() }
        return match?.toComputerVideo() ?: fallback
    }

    /** نفس اللي فوق، بس بيفرّق بين «مفيش فيديو» و«السيرفر مش متاح». */
    suspend fun lessonVideoState(
        context: Context,
        module: String,
        lessonId: String
    ): LessonVideoResult = withContext(Dispatchers.IO) {
        if (!BatchBackend.isServer) return@withContext LessonVideoResult.None
        val remote = runCatching { fetch(context, module) }.getOrElse {
            return@withContext LessonVideoResult.Unavailable
        }
        val match = remote.firstOrNull { it.lessonId == lessonId && it.videoId.isNotBlank() }
        if (match != null) LessonVideoResult.Found(match.toComputerVideo())
        else if (remote.isEmpty()) LessonVideoResult.Unavailable
        else LessonVideoResult.None
    }

    private suspend fun fetch(context: Context, module: String): List<ServerVideo> =
        withContext(Dispatchers.IO) {
            val client = storage(context) ?: return@withContext emptyList()
            val response = client.getJson(
                "/videos",
                query = mapOf("module" to module),
                bearerOnly = true
            ).getOrNull() ?: return@withContext emptyList()
            val arr = response.optJSONArray("videos") ?: JSONArray()
            val rows = (0 until arr.length()).mapNotNull { index ->
                arr.optJSONObject(index)?.let { parse(it) }
            }
            if (rows.isNotEmpty()) saveCache(context, module, arr)
            rows
        }

    private fun parse(json: JSONObject) = ServerVideo(
        id = json.optLong("id"),
        module = json.optString("module"),
        title = json.optString("title"),
        videoId = json.optString("video_id"),
        url = json.optString("url"),
        channel = json.optString("channel"),
        lessonId = json.optString("lesson_id"),
        position = json.optInt("position")
    )

    private fun cached(context: Context, module: String): List<ServerVideo> {
        val raw = prefs(context).getString(KEY_PREFIX + module, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { index ->
                arr.optJSONObject(index)?.let { parse(it) }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveCache(context: Context, module: String, arr: JSONArray) {
        prefs(context).edit().putString(KEY_PREFIX + module, arr.toString()).apply()
    }

    // ---------------------------------------------------------------- الميجريشن

    /**
     * يرفع الفيديوهات المكتوبة في الكود للسيرفر — مرة واحدة فعليًا لأن الـimport
     * idempotent، وبيتنادى في كل تشغيل عشان لو اتضاف درس جديد في نسخة جديدة يوصل.
     */
    suspend fun syncBuiltIn(context: Context): Result<Int> = withContext(Dispatchers.IO) {
        if (!BatchBackend.isServer) return@withContext Result.success(0)
        val client = storage(context)
            ?: return@withContext Result.failure(IllegalStateException("السيرفر مش متظبط"))
        val items = JSONArray()
        builtInComputerVideos().forEach { (lessonId, video) ->
            items.put(
                JSONObject()
                    .put("module", MODULE_COMPUTER)
                    .put("lesson_id", lessonId)
                    .put("title", video.title)
                    .put("channel", video.channel)
                    .put("video_id", video.videoId)
                    .put("position", items.length())
            )
        }
        if (items.length() == 0) return@withContext Result.success(0)
        val body = JSONObject().put("videos", items)
        client.postJson("/videos/import", body, bearerOnly = true).fold(
            onSuccess = { Result.success(items.length()) },
            onFailure = { Result.failure(it) }
        )
    }

    /** كل فيديو في المنهج المكتوب: (lessonId, video). */
    private fun builtInComputerVideos(): List<Pair<String, ComputerVideo>> =
        ComputerCurriculum.UNITS
            .flatMap { unit -> unit.lessons }
            .mapNotNull { lesson -> lesson.video?.let { lesson.id to it } }

    // ---------------------------------------------------------------- الأدمن

    suspend fun addVideo(
        context: Context,
        module: String,
        title: String,
        videoId: String,
        channel: String = "",
        lessonId: String = "",
        position: Int = 0
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val client = storage(context)
            ?: return@withContext Result.failure(IllegalStateException("السيرفر مش متظبط"))
        val body = JSONObject()
            .put("module", module)
            .put("title", title.trim())
            .put("video_id", videoId.trim())
            .put("channel", channel.trim())
            .put("lesson_id", lessonId.trim())
            .put("position", position)
        client.postJson("/videos", body, bearerOnly = true).map { }.mapError()
    }

    suspend fun deleteVideo(context: Context, id: Long): Result<Unit> =
        withContext(Dispatchers.IO) {
            val client = storage(context)
                ?: return@withContext Result.failure(IllegalStateException("السيرفر مش متظبط"))
            client.deleteJson("/videos/$id", bearerOnly = true).map { }.mapError()
        }

    private fun <T> Result<T>.mapError(): Result<Unit> =
        if (isSuccess) Result.success(Unit)
        else Result.failure(exceptionOrNull() ?: IllegalStateException("فشل الطلب"))

    private suspend fun storage(context: Context): ServerStorageClient? = runCatching {
        val settings = com.example.data.preferences.UserPreferencesRepository(context.applicationContext)
            .userSettingsFlow
            .first()
        val base = com.example.domain.server.ServerEndpoint.resolve(
            context.applicationContext,
            settings.serverBaseUrl.ifBlank { com.example.BuildConfig.SERVER_BASE_URL }
        )
        if (base.isBlank()) return@runCatching null
        ServerStorageClient(
            baseUrl = base,
            token = settings.serverToken,
            // جلسة الأدمن (رقم + رقم سري) الأول، وبعدها توكن Firebase لو مفيش جلسة
            firebaseIdTokenProvider = {
                com.example.domain.admin.AdminServerAuth(context.applicationContext).storedToken()
                    ?: runCatching {
                        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                            ?.getIdToken(false)?.await()?.token
                    }.getOrNull()
            }
        )
    }.getOrNull()
}
