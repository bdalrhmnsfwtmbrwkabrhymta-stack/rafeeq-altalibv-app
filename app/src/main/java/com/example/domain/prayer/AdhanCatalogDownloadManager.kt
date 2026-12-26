package com.example.domain.prayer

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * تنزيل أصوات الأذان المرخّصة مع تقدّم وإلغاء وحفظ دائم.
 *
 * الملفات بتتخزن في filesDir/adhan_voices/<id>.mp3 — بتفضل بعد إغلاق التطبيق
 * وبتشتغل من غير إنترنت.
 */
class AdhanCatalogDownloadManager(private val context: Context) {

    companion object {
        private const val TAG = "AdhanDownload"
        private const val DIR_NAME = "adhan_voices"
        private const val TIMEOUT_MS = 20_000
        private const val MIN_VALID_BYTES = 10L * 1024
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = HashMap<String, Job>()

    private val _progress = MutableStateFlow<Map<String, Int>>(emptyMap())
    /** تقدّم التنزيل لكل id: من 0 لـ100. */
    val progress: StateFlow<Map<String, Int>> = _progress.asStateFlow()

    fun voiceDir(): File {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun fileFor(id: String): File = File(voiceDir(), "$id.mp3")

    fun isDownloaded(id: String): Boolean {
        val f = fileFor(id)
        return f.exists() && f.length() > MIN_VALID_BYTES
    }

    fun isDownloading(id: String): Boolean = jobs[id]?.isActive == true

    fun download(item: AdhanCatalogItem, onFinished: (Boolean) -> Unit = {}) {
        if (isDownloading(item.id) || isDownloaded(item.id)) {
            onFinished(isDownloaded(item.id))
            return
        }
        jobs[item.id] = scope.launch {
            val self = coroutineContext[Job]
            val ok = try {
                val temp = File(voiceDir(), "${item.id}.part")
                val fetched = fetchToFile(item.primaryUrl, temp, item.id, self) ||
                    (item.fallbackUrl?.let { fetchToFile(it, temp, item.id, self) } ?: false)

                if (!fetched || temp.length() <= MIN_VALID_BYTES) {
                    temp.delete()
                    false
                } else if (item.sizeBytes > 0 && temp.length() != item.sizeBytes) {
                    // الملف وصل ناقص — منسيبوش في المكتبة
                    Log.w(TAG, "size mismatch for ${item.id}: ${temp.length()} != ${item.sizeBytes}")
                    temp.delete()
                    false
                } else {
                    val target = fileFor(item.id)
                    if (target.exists()) target.delete()
                    temp.renameTo(target)
                }
            } catch (e: Exception) {
                Log.e(TAG, "download failed for ${item.id}", e)
                false
            } finally {
                _progress.value = _progress.value - item.id
                jobs.remove(item.id)
            }
            onFinished(ok)
        }
    }

    private fun fetchToFile(url: String, target: File, id: String, job: Job?): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "audio/mpeg,*/*")
                connect()
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                Log.w(TAG, "HTTP ${conn.responseCode} for $url")
                return false
            }
            val total = conn.contentLength.toLong()
            conn.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(8 * 1024)
                    var written = 0L
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        if (job?.isActive == false) {
                            target.delete()
                            return false
                        }
                        output.write(buffer, 0, read)
                        written += read
                        if (total > 0) {
                            val pct = (written * 100 / total).toInt().coerceIn(0, 100)
                            _progress.value = _progress.value + (id to pct)
                        }
                    }
                    output.flush()
                }
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "fetch failed for $url: ${e.message}")
            false
        } finally {
            conn?.disconnect()
        }
    }

    fun cancel(id: String) {
        jobs[id]?.cancel()
        jobs.remove(id)
        File(voiceDir(), "$id.part").delete()
        _progress.value = _progress.value - id
    }

    fun delete(id: String): Boolean = try {
        cancel(id)
        val f = fileFor(id)
        !f.exists() || f.delete()
    } catch (e: Exception) {
        false
    }

    fun release() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
    }
}
