package com.example.domain.prayer

import android.content.Context
import android.util.Log
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * عنصر واحد من كتالوج الأذان المرخّص.
 *
 * كل الحقول جاية من catalog.json اللي على GitHub — مفيش أي حاجة مكتوبة بالكود.
 * الجودة المعروضة هي معدل البت الحقيقي للملف، مش تسمية تسويقية.
 */
data class AdhanCatalogItem(
    val id: String,
    val title: String,
    val place: String,
    val durationSec: Int,
    val license: String,
    val licenseUrl: String,
    val source: String,
    val sourceUrl: String,
    val author: String,
    val primaryUrl: String,
    val fallbackUrl: String?,
    val fileName: String,
    val sizeBytes: Long,
    val bitrateKbps: Int,
    val sampleRateHz: Int,
    val channels: Int,
    val sha256: String
) {
    /** وصف الجودة الحقيقي من معدل البت — من غير أي مبالغة. */
    val qualityLabel: String
        get() = when {
            bitrateKbps >= 256 -> "عالية جدًا · $bitrateKbps kbps"
            bitrateKbps >= 160 -> "عالية · $bitrateKbps kbps"
            bitrateKbps >= 96 -> "متوسطة · $bitrateKbps kbps"
            else -> "قياسية · $bitrateKbps kbps"
        }

    val durationLabel: String
        get() = "%d:%02d".format(durationSec / 60, durationSec % 60)

    /** نص الإسناد اللي بيتعرض تحت الصوت وبيتنسخ في شاشة التراخيص. */
    val attribution: String
        get() = "$title — $author — $source ($license)"

    val sizeLabel: String
        get() = if (sizeBytes >= 1024 * 1024) {
            "%.1f ميجا".format(sizeBytes / 1024.0 / 1024.0)
        } else {
            "%d كيلوبايت".format(sizeBytes / 1024)
        }

    val isEgyptian: Boolean
        get() = place.contains("مصر")
}

/**
 * بيقرا كتالوج الأذان من GitHub (المصدر الأساسي) ويرجع للسيرفر لو GitHub فشل،
 * ولو الاتنين فشلوا بيرجع لآخر نسخة محفوظة على الجهاز.
 */
object AdhanCatalogRepository {

    private const val TAG = "AdhanCatalog"

    /** الكتالوج المنشور على raw GitHub — مستقل عن لابتوب المستخدم. */
    private const val CATALOG_URL =
        "https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/main/docs/media/adhan/catalog.json"

    /** السيرفر المحلي كخط تاني. */
    private const val FALLBACK_CATALOG_URL =
        "https://2009.tail8bfb3b.ts.net/media/adhan/catalog.json"

    private const val CACHE_FILE = "adhan_catalog_cache.json"
    private const val ASSET_CATALOG = "adhan_catalog.json"
    /** لو الكتالوج جه من السيرفر ناقص حقلي url/url_fallback، بنبني الرابط من اسم الملف. */
    private const val RELEASE_MEDIA_BASE =
        "https://github.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/releases/download/adhan-library-v1"
    private const val SERVER_MEDIA_BASE = "https://2009.tail8bfb3b.ts.net/media/adhan"
    private const val TIMEOUT_MS = 5_000

    @Volatile
    private var cached: List<AdhanCatalogItem>? = null

    /**
     * بيرجّع اللي على الجهاز فورًا (الذاكرة وبعدها الملف المحفوظ) من غير أي شبكة.
     *
     * ده اللي بيتنادى أول ما الشاشة تفتح: المستخدم يشوف أصواته المحفوظة في
     * نفس اللحظة، والتحديث من الشبكة يجري في الخلفية. قبل كده كان الكود
     * بيجرّب الشبكة الأول (١٢ ثانية × ٢) وبعدين يبص على الكاش — فالشاشة كانت
     * تقعد على اللودر لحد نص دقيقة على نت ضعيف.
     */
    suspend fun loadFast(context: Context): List<AdhanCatalogItem> {
        cached?.let { return it }
        val started = System.currentTimeMillis()
        val disk = readDisk(context)
        if (disk.isNotEmpty()) cached = disk
        Log.i(TAG, "catalog fast: ${disk.size} items in ${System.currentTimeMillis() - started}ms")
        return disk
    }

    /** تحديث من الشبكة بس. بيرجّع null لو الشبكة فشلت (يعني نسيب اللي على الشاشة). */
    suspend fun refresh(context: Context): List<AdhanCatalogItem>? {
        val started = System.currentTimeMillis()
        val raw = fetchText(CATALOG_URL) ?: fetchText(FALLBACK_CATALOG_URL)
        val fresh = raw?.let { parse(it) }
        if (!fresh.isNullOrEmpty()) {
            cached = fresh
            if (raw.isNotBlank()) {
                runCatching { File(context.filesDir, CACHE_FILE).writeText(raw) }
            }
            Log.i(TAG, "catalog refresh: ${fresh.size} items in ${System.currentTimeMillis() - started}ms")
            return fresh
        }
        Log.w(TAG, "catalog refresh failed after ${System.currentTimeMillis() - started}ms")
        return null
    }

    private fun readDisk(context: Context): List<AdhanCatalogItem> = runCatching {
        val f = File(context.filesDir, CACHE_FILE)
        if (f.exists()) {
            val cachedItems = parse(f.readText()).orEmpty()
            if (cachedItems.isNotEmpty()) return@runCatching cachedItems
        }
        // أول تشغيل: الكتالوج مدمج في التطبيق، فالشاشة بتفتح على الـ18 صوت
        // فورًا من غير ما تستنى الشبكة. التحديث بيجي بعدين في الخلفية.
        val bundled = context.assets.open(ASSET_CATALOG).bufferedReader().use { it.readText() }
        parse(bundled).orEmpty()
    }.getOrElse { emptyList() }

    suspend fun load(context: Context, forceRefresh: Boolean = false): List<AdhanCatalogItem> {
        if (!forceRefresh) {
            val fast = loadFast(context)
            if (fast.isNotEmpty()) return fast
        }

        val raw = fetchText(CATALOG_URL) ?: fetchText(FALLBACK_CATALOG_URL)
        val fresh = raw?.let { parse(it) }

        if (!fresh.isNullOrEmpty()) {
            cached = fresh
            if (raw.isNotBlank()) {
                runCatching { File(context.filesDir, CACHE_FILE).writeText(raw) }
            }
            return fresh
        }

        val disk = runCatching {
            val f = File(context.filesDir, CACHE_FILE)
            if (f.exists()) parse(f.readText()) else null
        }.getOrNull()

        if (!disk.isNullOrEmpty()) {
            Log.w(TAG, "catalog: using disk cache (${disk.size} items)")
            cached = disk
            return disk
        }

        Log.e(TAG, "catalog unavailable from GitHub, server and cache")
        return emptyList()
    }

    fun cachedOrEmpty(): List<AdhanCatalogItem> = cached ?: emptyList()

    private fun fetchText(url: String): String? = try {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = TIMEOUT_MS
        conn.readTimeout = TIMEOUT_MS
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("Accept", "application/json")
        conn.connect()
        if (conn.responseCode == HttpURLConnection.HTTP_OK) {
            conn.inputStream.bufferedReader().use { it.readText() }
        } else {
            Log.w(TAG, "HTTP ${conn.responseCode} for $url")
            null
        }
    } catch (e: Exception) {
        Log.w(TAG, "fetch failed for $url: ${e.message}")
        null
    }

    private fun parse(json: String): List<AdhanCatalogItem>? = try {
        val arr = JSONArray(json)
        val items = ArrayList<AdhanCatalogItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val mp3 = o.optJSONObject("mp3_192")
            val fileName = mp3?.optString("file").orEmpty()
            // الكتالوج اللي على السيرفر ناقصه url و url_fallback في الـ18 عنصر.
            // قبل كده كنا بنرمي العنصر كله ويرجع صفر صوت بدل 18 — دلوقتي بنبني
            // الرابط من اسم الملف، والعنصر بيفضل موجود.
            val primary = o.optString("url", "").ifBlank {
                if (fileName.isNotBlank()) "$RELEASE_MEDIA_BASE/$fileName" else ""
            }
            if (primary.isBlank()) continue
            val fallback = o.optString("url_fallback").takeIf { it.isNotBlank() }
                ?: if (fileName.isNotBlank()) "$SERVER_MEDIA_BASE/$fileName" else null
            items.add(
                AdhanCatalogItem(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    place = o.optString("place"),
                    durationSec = o.optDouble("duration_s", 0.0).toInt(),
                    license = o.optString("license"),
                    licenseUrl = o.optString("license_url"),
                    source = o.optString("source"),
                    sourceUrl = o.optString("source_url"),
                    author = o.optString("author"),
                    primaryUrl = primary,
                    fallbackUrl = fallback,
                    fileName = fileName,
                    sizeBytes = mp3?.optLong("bytes", 0L) ?: 0L,
                    bitrateKbps = mp3?.optInt("bitrate_kbps", 0) ?: 0,
                    sampleRateHz = mp3?.optInt("sample_rate_hz", 0) ?: 0,
                    channels = mp3?.optInt("channels", 2) ?: 2,
                    sha256 = mp3?.optString("sha256").orEmpty()
                )
            )
        }
        items
    } catch (e: Exception) {
        Log.e(TAG, "catalog parse failed: ${e.message}")
        null
    }
}
