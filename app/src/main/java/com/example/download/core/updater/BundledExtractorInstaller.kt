package com.example.download.core.updater

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/**
 * محرك الاستخلاص (yt-dlp) بيسافر جوه الـAPK نفسه.
 *
 * قبل كده كان المحرك بيوصل للجهاز عن طريق التحديث بس، فأول ما التحديث يفشل
 * (شبكة، سيرفر، أو أي سبب) يبقى مفيش محرك خالص والتحميل ميت. دلوقتي النسخة
 * اللي في الـAPK هي الأساس، والتحديث بيحدّثها بعد كده لما يقدر.
 */
object BundledExtractorInstaller {

    private const val ASSET_BIN = "ytdlp/yt-dlp"
    private const val ASSET_VERSION = "ytdlp/version.txt"
    private const val PREFS = "hawas_bundled_extractor"
    private const val KEY_VERSION = "installed_version"

    fun bundledVersion(context: Context): String = runCatching {
        context.applicationContext.assets.open(ASSET_VERSION)
            .bufferedReader().use { it.readText().trim() }
    }.getOrDefault("")

    fun targetFile(context: Context): File =
        File(File(context.applicationContext.noBackupFilesDir, "youtubedl-android"), "yt-dlp/yt-dlp")

    /**
     * ينسخ المحرك من الـAPK لو الملف ناقص أو النسخة اللي على الجهاز أقدم.
     *
     * [force] يتخطى فحص «النسخة نفسها موجودة» ويعيد النسخ فوق الملف الحالي. بنستخدمه
     * لما تهيئة المحرك تفشل والملف شكله سليم: الملف ساعتها بيكون تلف في منتصف كتابة
     * سابقة (تحديث ذاتي انقطع، أو عملية اتقتلت)، وإعادة النسخ من الـAPK هي الإصلاح.
     */
    fun ensureInstalled(context: Context, force: Boolean = false): Boolean {
        val appCtx = context.applicationContext
        val version = bundledVersion(appCtx)
        if (version.isBlank()) return false
        val target = targetFile(appCtx)
        val prefs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val installed = prefs.getString(KEY_VERSION, null)
        if (!force && installed == version && AndroidEngineRuntimeInspector.validateStagedYtDlpArtifact(target)) {
            return true
        }
        return runCatching {
            val parent = target.parentFile ?: return@runCatching false
            parent.mkdirs()
            val tmp = File(parent, "yt-dlp.bundled.tmp")
            appCtx.assets.open(ASSET_BIN).use { input ->
                FileOutputStream(tmp).use { out ->
                    input.copyTo(out, 64 * 1024)
                    out.fd.sync()
                }
            }
            if (!AndroidEngineRuntimeInspector.validateStagedYtDlpArtifact(tmp)) {
                tmp.delete()
                return@runCatching false
            }
            if (target.exists() && !target.delete()) {
                tmp.delete()
                return@runCatching false
            }
            val moved = tmp.renameTo(target)
            if (!moved) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            target.setReadable(true, true)
            target.setExecutable(true, true)
            prefs.edit().putString(KEY_VERSION, version).apply()
            true
        }.getOrDefault(false)
    }
}
