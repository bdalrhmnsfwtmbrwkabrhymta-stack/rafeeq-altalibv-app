package com.example.domain.prayer

import android.content.Context
import java.io.File

/**
 * أي ملف صوت يتشغّل لما يجي وقت الأذان.
 *
 * الترتيب: الصوت اللي المستخدم اختاره ونزّله من الكتالوج المرخّص، وإلا الملف
 * المدمج (CC0 · مكة ٢٠١١). الهدف إن الاختيار في الشاشة يبان في الأذان الفعلي،
 * وإن الأذان ما يقفش أبدًا لو الملف مش موجود أو اتشال.
 */
object AdhanPlaybackResolver {

    // نفس حد AdhanCatalogDownloadManager: الملف الناقص مش صوت صالح.
    private const val MIN_BYTES = 10L * 1024

    /** الملف المنزّل للصوت المختار، أو null لو مش موجود/ناقص. */
    fun catalogFile(context: Context, storedVoice: String): File? {
        if (storedVoice.isBlank()) return null
        val id = AdhanVoiceMigration.resolve(storedVoice)
        val file = runCatching { AdhanCatalogDownloadManager(context).fileFor(id) }.getOrNull() ?: return null
        return file.takeIf { it.exists() && it.length() > MIN_BYTES }
    }
}
