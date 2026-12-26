package com.example.data.audio

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * كتالوج أصوات الأذان من سيرفر المالك.
 *
 * الكتالوج هو مصدر الحقيقة الوحيد للأسماء والمدد والجودات والتراخيص: بنعرض منه
 * الأرقام زي ما هي (٥٦٩٥٧٨٢ بايت و١٩٢ kbps مش تقديرات)، وبنعرض رخصة كل صوت
 * ومؤلفه. الصوت نفسه بيتنزّل مرة واحدة ويفضل على الجهاز، ولو النت قطع التطبيق
 * بيرجع للأذان المدمج بدل ما يفشل.
 */
data class AdhanCatalogEntry(
    val id: String,
    val title: String,
    val place: String,
    val durationSeconds: Double,
    val license: String,
    val licenseUrl: String,
    val source: String,
    val sourceUrl: String,
    val author: String,
    val fileName: String,
    val bytes: Long,
    val bitrateKbps: Int,
    val sampleRateHz: Int,
    val channels: Int,
    /** رابط الملف على GitHub Releases (من الكتالوج)، وممكن يكون فاضي في نسخة قديمة. */
    val url: String = "",
    /** رابط السيرفر القديم كبديل. */
    val urlFallback: String = "",
    /** كوديك الملف الأصلي (wav/flac/ogg…) — لو مش mp3 يبقى الملف اتغيّر ولازم يتقال. */
    val sourceCodec: String = ""
) {
    val durationLabel: String
        get() {
            val total = durationSeconds.toInt()
            val minutes = total / 60
            val seconds = total % 60
            return "$minutes:${seconds.toString().padStart(2, '0')}"
        }

    // في السياق العربي (RTL) الرقم والوحدة بيتقلبوا فبيطلع «MB 0.7» بدل «7.0 MB».
    // بنحط علامة LRM قبل الرقم عشان الوحدة تفضل على شماله زي ما المستخدم متوقع.
    val sizeLabel: String
        get() = String.format("\u200E%.1f MB", bytes / (1024.0 * 1024.0))

    val qualityLabel: String get() = "$bitrateKbps kbps • ${sampleRateHz / 1000} kHz"
}

object AdhanCatalogRepository {

    private const val TAG = "AdhanCatalog"
    const val BASE_URL = "https://2009.tail8bfb3b.ts.net/media/adhan"

    // الكتالوج بقى على GitHub (raw) عشان المكتبة متبقاش مربوطة بسيرفر جهاز واحد.
    // السيرفر القديم فاضل كبديل لو GitHub وقع أو اتظبط.
    const val CATALOG_URL_GITHUB =
        "https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/main/docs/media/adhan/catalog.json"
    const val CATALOG_URL_FALLBACK = "$BASE_URL/catalog.json"
    val CATALOG_URLS = listOf(CATALOG_URL_GITHUB, CATALOG_URL_FALLBACK)
    const val CATALOG_URL = CATALOG_URL_GITHUB

    private const val CACHE_DIR = "adhan_catalog"
    private const val CACHED_CATALOG = "catalog.json"

    @Volatile
    private var memoryCache: List<AdhanCatalogEntry>? = null

    /** يقرأ الكتالوج من الشبكة، ولو فشل بيرجع آخر نسخة محفوظة على الجهاز. */
    suspend fun load(context: Context, forceRefresh: Boolean = false): Result<List<AdhanCatalogEntry>> =
        withContext(Dispatchers.IO) {
            if (!forceRefresh) {
                memoryCache?.let { return@withContext Result.success(it) }
            }
            val cachedFile = File(cacheDir(context), CACHED_CATALOG)
            try {
                var body = ""
                var lastError: Exception? = null
                for (url in CATALOG_URLS) {
                    val attempt = runCatching { httpGet(url) }
                    if (attempt.isSuccess) {
                        body = attempt.getOrThrow()
                        break
                    }
                    lastError = attempt.exceptionOrNull() as? Exception
                    Log.w(TAG, "catalog fetch failed from $url: ${lastError?.message}")
                }
                if (body.isBlank()) error(lastError?.message ?: "catalog unreachable")
                val entries = parse(body)
                if (entries.isEmpty()) error("empty catalog")
                runCatching { cachedFile.writeText(body) }
                memoryCache = entries
                Result.success(entries)
            } catch (e: Exception) {
                Log.w(TAG, "catalog fetch failed: ${e.message}")
                val fallback = runCatching {
                    if (cachedFile.exists()) parse(cachedFile.readText()) else emptyList()
                }.getOrDefault(emptyList())
                if (fallback.isNotEmpty()) {
                    memoryCache = fallback
                    Result.success(fallback)
                } else {
                    Result.failure(e)
                }
            }
        }

    /** الملف المحلي للصوت، أو null لو مش متنزّل. */
    fun localFile(context: Context, entry: AdhanCatalogEntry): File =
        File(File(cacheDir(context), "audio"), entry.fileName)

    fun isDownloaded(context: Context, entry: AdhanCatalogEntry): Boolean =
        localFile(context, entry).let { it.exists() && it.length() > 0 }

    /** ينزّل الصوت (يدعم الاستكمال لو الملف ناقص) ويرجّع الملف المحلي. */
    suspend fun download(context: Context, entry: AdhanCatalogEntry): Result<File> =
        withContext(Dispatchers.IO) {
            val target = localFile(context, entry)
            target.parentFile?.mkdirs()
            val partial = File(target.parentFile, entry.fileName + ".part")
            try {
                val existing = if (partial.exists()) partial.length() else 0L
                val audioUrl = entry.url.ifBlank { "$BASE_URL/${entry.fileName}" }
                val connection = (URL(audioUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    if (existing > 0L) setRequestProperty("Range", "bytes=$existing-")
                }
                connection.connect()
                val code = connection.responseCode
                if (code !in 200..299) {
                    connection.disconnect()
                    error("HTTP $code")
                }
                val append = existing > 0L && code == HttpURLConnection.HTTP_PARTIAL
                if (!append) partial.delete()
                connection.inputStream.use { input ->
                    java.io.FileOutputStream(partial, append).use { out -> input.copyTo(out) }
                }
                connection.disconnect()
                if (target.exists()) target.delete()
                if (!partial.renameTo(target)) error("rename failed")
                Result.success(target)
            } catch (e: Exception) {
                Log.w(TAG, "download failed for ${entry.id}: ${e.message}")
                Result.failure(e)
            }
        }

    fun deleteDownload(context: Context, entry: AdhanCatalogEntry): Boolean =
        localFile(context, entry).delete()

    private fun cacheDir(context: Context): File = File(context.filesDir, CACHE_DIR).apply { mkdirs() }

    private fun httpGet(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Accept", "application/json")
        }
        return try {
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    fun parse(json: String): List<AdhanCatalogEntry> {
        val array = JSONArray(json)
        val result = ArrayList<AdhanCatalogEntry>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val mp3 = item.optJSONObject("mp3_192") ?: continue
            val file = mp3.optString("file")
            if (file.isBlank()) continue
            result.add(
                AdhanCatalogEntry(
                    id = item.optString("id"),
                    title = item.optString("title"),
                    place = item.optString("place"),
                    durationSeconds = item.optDouble("duration_s", 0.0),
                    license = item.optString("license"),
                    licenseUrl = item.optString("license_url"),
                    source = item.optString("source"),
                    sourceUrl = item.optString("source_url"),
                    author = item.optString("author"),
                    fileName = file,
                    bytes = mp3.optLong("bytes", 0L),
                    bitrateKbps = mp3.optInt("bitrate_kbps", 0),
                    sampleRateHz = mp3.optInt("sample_rate_hz", 0),
                    channels = mp3.optInt("channels", 0),
                    url = item.optString("url"),
                    urlFallback = item.optString("url_fallback"),
                    sourceCodec = item.optJSONObject("source_audio")?.optString("codec").orEmpty()
                )
            )
        }
        return result
    }
}
