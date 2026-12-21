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

    /**
     * حفظ صورة الشاشة الحالية كملف في الشنطة — للسبورات اللي بترسم على الكانفس
     * (مفيش ملف جاهز نسحبه، فبنلتقط اللي على الشاشة). لازم تتنادى من الـmain thread.
     *
     * بنستخدم PixelCopy الأول (ده اللي بياخد اللي مرسوم فعلًا على الشاشة)، ولو مش
     * متاح أو فشل بنرجع لرسم الـdecorView على كانفس. النتيجة بترجع في onResult.
     */
    fun captureScreen(
        context: Context,
        title: String,
        type: BagPocketType = BagPocketType.BOARD,
        summary: String = "",
        onResult: ((BagItem?) -> Unit)? = null
    ) {
        val activity = context.findActivity()
        if (activity == null) {
            onResult?.invoke(null)
            return
        }
        val view = activity.window.decorView
        if (view.width <= 0 || view.height <= 0) {
            onResult?.invoke(null)
            return
        }
        val bitmap = runCatching {
            android.graphics.Bitmap.createBitmap(
                view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888
            )
        }.getOrNull()
        if (bitmap == null) {
            onResult?.invoke(null)
            return
        }
        val finish: (android.graphics.Bitmap) -> Unit = { bmp ->
            val item = runCatching {
                val dir = ShantatyRepository.getFilesDir(context)
                val file = File(dir, "${safeName(title)}_${stamp()}.png")
                FileOutputStream(file).use {
                    bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
                ShantatyRepository.addAppGeneratedFile(context, title, file, type, summary)
            }.getOrNull()
            if (!bmp.isRecycled) bmp.recycle()
            onResult?.invoke(item)
        }
        val drawFallback: () -> Unit = {
            runCatching { view.draw(android.graphics.Canvas(bitmap)) }
            finish(bitmap)
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val requested = runCatching {
                android.view.PixelCopy.request(
                    activity.window,
                    bitmap,
                    { result ->
                        if (result == android.view.PixelCopy.SUCCESS) finish(bitmap) else drawFallback()
                    },
                    android.os.Handler(android.os.Looper.getMainLooper())
                )
            }.isSuccess
            if (!requested) drawFallback()
        } else {
            drawFallback()
        }
    }

    private fun Context.findActivity(): android.app.Activity? {
        var current: android.content.Context? = this
        while (current is android.content.ContextWrapper) {
            if (current is android.app.Activity) return current
            current = current.baseContext
        }
        return null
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
