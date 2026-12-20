package com.example.shantaty

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * الحفظ التلقائي في «الشنطة بتاعتي».
 *
 * كل حاجة المستخدم بيعملها جوه التطبيق بتمر من هنا: التسجيلات بتروح قسم الريكوردات،
 * الملفات اللي فهيم بيعملها والملازم بتروح PDF، السبورات بتروح سبورة، والكود والملاحظات
 * بيتحفظوا كملفات. كل حاجة بتتحفظ بالترتيب من الأحدث للأقدم تحت «اللي عملته في التطبيق».
 */
object BagAutoCapture {

    private fun stamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    private fun safeName(raw: String): String =
        raw.trim().ifBlank { "ملف" }
            .replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .replace(Regex("\\s+"), " ")
            .take(60)

    /** حفظ ملف موجود بالفعل (تسجيل صوتي، صورة سبورة، PDF جاهز). */
    fun captureFile(
        context: Context,
        title: String,
        file: File,
        type: BagPocketType,
        summary: String = ""
    ): BagItem? = runCatching {
        ShantatyRepository.addAppGeneratedFile(context, title, file, type, summary)
    }.getOrNull()

    /** حفظ نص كملف (كود، ملاحظة، شرح فهيم). */
    fun captureText(
        context: Context,
        title: String,
        content: String,
        extension: String = "txt",
        type: BagPocketType = BagPocketType.CUSTOM,
        summary: String = ""
    ): BagItem? {
        if (content.isBlank()) return null
        return runCatching {
            val dir = ShantatyRepository.getFilesDir(context)
            val file = File(dir, "${safeName(title)}_${stamp()}.$extension")
            FileOutputStream(file).use { it.write(content.toByteArray(Charsets.UTF_8)) }
            ShantatyRepository.addAppGeneratedFile(context, title, file, type, summary)
        }.getOrNull()
    }

    /** حفظ ملف جاي من منتقي الملفات أو من أداة تانية (Uri). */
    fun captureUri(
        context: Context,
        uri: Uri,
        title: String,
        type: BagPocketType,
        summary: String = ""
    ): BagItem? {
        return runCatching {
            val dir = ShantatyRepository.getFilesDir(context)
            val target = File(dir, "${safeName(title)}_${stamp()}")
            val input = context.contentResolver.openInputStream(uri) ?: return@runCatching null
            input.use { source ->
                FileOutputStream(target).use { output -> source.copyTo(output) }
            }
            ShantatyRepository.addAppGeneratedFile(context, title, target, type, summary)
        }.getOrNull()
    }
}
