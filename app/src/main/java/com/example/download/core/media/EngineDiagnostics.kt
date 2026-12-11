package com.example.download.core.media

import android.content.Context
import android.os.Build
import com.example.download.core.updater.BundledExtractorInstaller
import com.example.download.core.resolver.AndroidYtDlpGateway
import java.io.File

/**
 * سطور قصيرة عن محرك التحميل، بتتعرض في نفس كارت التحميل اللي فشل.
 *
 * السبب: إحنا خمّنّا تلات مرات وإحنا مش شايفين جهازه. السطور دي بتتحط تحت رسالة
 * الفشل نفسها، فيقدر ياخد سكرين شوت واحد يقول فيه الحقيقة بدل لوج.
 */
object EngineDiagnostics {

    fun summary(context: Context): String {
        val appCtx = context.applicationContext
        val lines = mutableListOf<String>()
        val libDir = runCatching { appCtx.applicationInfo?.nativeLibraryDir }.getOrNull()
        val qjs = libDir?.let { File(it, "libqjs.so") }
        lines += "مجلد المكتبات: ${libDir ?: "غير متاح"}"
        lines += "QuickJS موجود: ${qjs?.exists() == true} • قابل للتنفيذ: ${qjs?.canExecute() == true}"
        lines += "تشغيل QuickJS: ${runCatching { MediaMergeEngine.quickJsProbeResult(appCtx) }.getOrDefault("خطأ")}"
        val bundled = runCatching { BundledExtractorInstaller.bundledVersion(appCtx) }.getOrDefault("")
        lines += "نسخة المحرك المدمجة: ${bundled.ifBlank { "غير معروفة" }}"
        val lastFailure = runCatching { AndroidYtDlpGateway.getLastFailureDetail(appCtx) }.getOrDefault("")
        if (lastFailure.isNotBlank()) lines += "آخر فشل في التحديث: $lastFailure"
        lines += "ABI: ${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"} • أندرويد: ${Build.VERSION.RELEASE}"
        return lines.joinToString("\n")
    }
}
