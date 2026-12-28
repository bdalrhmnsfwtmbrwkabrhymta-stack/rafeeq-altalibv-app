package com.example.ui.screens.exam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import com.hawas.study.dofaati.data.CloudErrorMessages

/**
 * قارئ ملفات PDF محلي مجاني يعمل بالكامل على الجهاز (بدون صلاحيات تخزين واسعة عبر SAF):
 * 1) يستخرج النص صفحة بصفحة باستخدام PDFBox-Android (الأسرع والأدق والأقل استهلاكًا للحصة المجانية).
 * 2) إذا كان الملف مصوّرًا (سكان) أو لم يحتوِ على نص قابل للاستخراج، يجهز بايتات PDF لإرسالها مباشرة عبر
 *    Firebase AI Logic (`inlineData("application/pdf")`) حتى 15 م.ب، أو يحوّل الصفحات الأولى إلى صور
 *    عبر Android `PdfRenderer` للملفات الأكبر حجمًا.
 */
object ExamPdfReader {

    private const val TAG = "ExamPdfReader"
    private const val MAX_FILE_SIZE_BYTES = 24L * 1024L * 1024L
    private const val MAX_INLINE_PDF_BYTES = 14L * 1024L * 1024L
    private const val MAX_TEXT_PAGES = 45
    private const val MAX_EXTRACTED_CHARS = 36_000
    private const val MIN_MEANINGFUL_CHARS = 80
    private const val MAX_RENDERED_PAGES = 6

    suspend fun readPdf(context: Context, uri: Uri): Result<ExamPdfAttachment> = withContext(Dispatchers.IO) {
        try {
            val fileName = queryDisplayName(context, uri) ?: "source_material.pdf"
            val rawBytes = readUriBytes(context, uri)
                ?: return@withContext Result.failure(
                    IllegalStateException("تعذر فتح ملف الـ PDF المختار. تأكد من وجود الملف وحاول مرة أخرى.")
                )

            if (rawBytes.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("ملف الـ PDF المختار فارغ ولا يحتوي على بيانات.")
                )
            }

            if (rawBytes.size.toLong() > MAX_FILE_SIZE_BYTES) {
                return@withContext Result.failure(
                    IllegalStateException("حجم ملف الـ PDF كبير جدًا (الحد الأقصى 24 ميجابايت). اختر ملفًا أصغر أو فصلًا محددًا.")
                )
            }

            PDFBoxResourceLoader.init(context.applicationContext)

            var pageCount = 0
            val extractedBuilder = StringBuilder()

            try {
                PDDocument.load(ByteArrayInputStream(rawBytes)).use { doc ->
                    if (doc.isEncrypted) {
                        return@withContext Result.failure(
                            IllegalStateException("ملف الـ PDF محمي بكلمة مرور ولا يمكن قراءته. ارفع نسخة غير مشفرة.")
                        )
                    }
                    pageCount = doc.numberOfPages
                    if (pageCount <= 0) {
                        return@withContext Result.failure(
                            IllegalStateException("ملف الـ PDF لا يحتوي على أي صفحات مقروءة.")
                        )
                    }

                    val stripper = PDFTextStripper().apply {
                        sortByPosition = true
                    }
                    val pagesToRead = pageCount.coerceAtMost(MAX_TEXT_PAGES)
                    for (page in 1..pagesToRead) {
                        stripper.startPage = page
                        stripper.endPage = page
                        val pageText = runCatching { stripper.getText(doc) }.getOrDefault("")
                            .replace(Regex("[\\t\\u00A0]+"), " ")
                            .replace(Regex(" {2,}"), " ")
                            .replace(Regex("\\n{3,}"), "\n\n")
                            .trim()

                        if (pageText.isNotEmpty()) {
                            extractedBuilder.append("--- صفحة ").append(page).append(" ---\n")
                            extractedBuilder.append(pageText).append("\n\n")
                        }
                        if (extractedBuilder.length >= MAX_EXTRACTED_CHARS) {
                            break
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "PDFBox failed to parse PDF", e)
                return@withContext Result.failure(
                    IllegalStateException("الملف المختار تالف أو مش ملف PDF صالح.")
                )
            }

            val finalExtractedText = extractedBuilder.toString().trim().take(MAX_EXTRACTED_CHARS)
            val meaningfulCharsCount = countMeaningfulLanguageChars(finalExtractedText)

            if (meaningfulCharsCount >= MIN_MEANINGFUL_CHARS) {
                return@withContext Result.success(
                    ExamPdfAttachment(
                        uri = uri,
                        fileName = fileName,
                        pageCount = pageCount,
                        fileSizeBytes = rawBytes.size.toLong(),
                        extractedText = finalExtractedText,
                        extractionMode = PdfExtractionMode.ON_DEVICE_TEXT
                    )
                )
            }

            // Scanned or image-only PDF: use inline PDF bytes if <= 14 MB, else render key pages
            if (rawBytes.size.toLong() <= MAX_INLINE_PDF_BYTES) {
                return@withContext Result.success(
                    ExamPdfAttachment(
                        uri = uri,
                        fileName = fileName,
                        pageCount = pageCount,
                        fileSizeBytes = rawBytes.size.toLong(),
                        extractedText = finalExtractedText,
                        extractionMode = PdfExtractionMode.INLINE_PDF_MULTIMODAL,
                        inlinePdfBytes = rawBytes
                    )
                )
            }

            val renderedBitmaps = renderPdfPagesAsBitmaps(context, uri, MAX_RENDERED_PAGES)
            if (renderedBitmaps.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("ملف الـ PDF مصوّر وكبير الحجم وتعذر تحويل صفحاته للقراءة. جرّب رفع ملف أصغر أو نسخة نصية.")
                )
            }

            Result.success(
                ExamPdfAttachment(
                    uri = uri,
                    fileName = fileName,
                    pageCount = pageCount,
                    fileSizeBytes = rawBytes.size.toLong(),
                    extractedText = finalExtractedText,
                    extractionMode = PdfExtractionMode.RENDERED_PAGE_IMAGES,
                    renderedPageBitmaps = renderedBitmaps
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected PDF read error", e)
            Result.failure(
                IllegalStateException(CloudErrorMessages.forLocalFile(e, "تعذر قراءة ملف الـ PDF. جرّب ملف تاني."))
            )
        }
    }

    private fun countMeaningfulLanguageChars(text: String): Int {
        var count = 0
        for (ch in text) {
            if (ch in '\u0600'..'\u06FF' || ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9') {
                count++
            }
        }
        return count
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()
    }

    private fun readUriBytes(context: Context, uri: Uri): ByteArray? {
        return context.contentResolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > MAX_FILE_SIZE_BYTES + 1024L) {
                    throw IllegalStateException("حجم ملف الـ PDF يتجاوز الحد الأقصى المسموح (24 ميجابايت).")
                }
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
    }

    private fun renderPdfPagesAsBitmaps(
        context: Context,
        uri: Uri,
        maxPages: Int
    ): List<Bitmap> {
        val result = mutableListOf<Bitmap>()
        runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = renderer.pageCount.coerceAtMost(maxPages)
                    for (i in 0 until count) {
                        renderer.openPage(i).use { page ->
                            val scale = (1100f / maxOf(page.width, page.height).coerceAtLeast(1)).coerceAtMost(1.6f)
                            val w = (page.width * scale).toInt().coerceAtLeast(320)
                            val h = (page.height * scale).toInt().coerceAtLeast(320)
                            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            val canvas = Canvas(bitmap)
                            canvas.drawColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            result.add(bitmap)
                        }
                    }
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "PdfRenderer failed", e)
        }
        return result
    }
}
