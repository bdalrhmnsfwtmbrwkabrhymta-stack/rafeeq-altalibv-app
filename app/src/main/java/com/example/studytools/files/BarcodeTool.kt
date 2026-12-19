package com.example.studytools.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.studytools.files.FileStorage
import com.example.ui.theme.AlexandriaFontFamily
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.EnumMap
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class BarcodeFormatOption(
    val titleAr: String,
    val subtitleAr: String,
    val hintAr: String,
    val zxingFormat: BarcodeFormat,
    val is2D: Boolean
) {
    QR_CODE(
        titleAr = "QR Code",
        subtitleAr = "للروابط والنصوص العربية والإنجليزية والأرقام",
        hintAr = "اكتب رابطًا أو نصًا عربيًا أو إنجليزيًا أو رقمًا...",
        zxingFormat = BarcodeFormat.QR_CODE,
        is2D = true
    ),
    CODE_128(
        titleAr = "Code 128",
        subtitleAr = "باركود خطي للأحرف الإنجليزية والأرقام والرموز القياسية",
        hintAr = "مثال: RESALA-2026-01",
        zxingFormat = BarcodeFormat.CODE_128,
        is2D = false
    ),
    EAN_13(
        titleAr = "EAN-13",
        subtitleAr = "باركود المنتجات التجاري (12 أو 13 رقمًا فقط)",
        hintAr = "مثال: 622123456789 (12 أو 13 رقمًا)",
        zxingFormat = BarcodeFormat.EAN_13,
        is2D = false
    ),
    CODE_39(
        titleAr = "Code 39",
        subtitleAr = "حروف إنجليزية كبيرة (A-Z) وأرقام (0-9) فقط",
        hintAr = "مثال: BOOK-105",
        zxingFormat = BarcodeFormat.CODE_39,
        is2D = false
    )
}

enum class BarcodeSizeOption(
    val titleAr: String,
    val subtitleAr: String,
    val qrDimensionPx: Int,
    val linearWidthPx: Int,
    val linearHeightPx: Int
) {
    SMALL(
        titleAr = "صغير",
        subtitleAr = "512 بكسل (مناسب للملصقات الصغيرة)",
        qrDimensionPx = 512,
        linearWidthPx = 680,
        linearHeightPx = 280
    ),
    MEDIUM(
        titleAr = "متوسط",
        subtitleAr = "800 بكسل (واضح ومتوازن — افتراضي)",
        qrDimensionPx = 800,
        linearWidthPx = 980,
        linearHeightPx = 380
    ),
    LARGE(
        titleAr = "كبير",
        subtitleAr = "1200 بكسل (دقة عالية للطباعة)",
        qrDimensionPx = 1200,
        linearWidthPx = 1400,
        linearHeightPx = 520
    )
}

enum class QrErrorCorrectionChoice(
    val code: String,
    val titleAr: String,
    val subtitleAr: String,
    val zxingLevel: ErrorCorrectionLevel
) {
    L(
        code = "L",
        titleAr = "منخفض (L)",
        subtitleAr = "استعادة 7%",
        zxingLevel = ErrorCorrectionLevel.L
    ),
    M(
        code = "M",
        titleAr = "متوسط (M)",
        subtitleAr = "استعادة 15%",
        zxingLevel = ErrorCorrectionLevel.M
    ),
    Q(
        code = "Q",
        titleAr = "عالي (Q)",
        subtitleAr = "استعادة 25%",
        zxingLevel = ErrorCorrectionLevel.Q
    ),
    H(
        code = "H",
        titleAr = "أقصى حماية (H)",
        subtitleAr = "استعادة 30%",
        zxingLevel = ErrorCorrectionLevel.H
    )
}

enum class BarcodeOutputSaveMode(
    val titleAr: String,
    val subtitleAr: String
) {
    PNG_IMAGE(
        titleAr = "صورة PNG بيضاء ناصعة",
        subtitleAr = "حفظ الباركود كصورة PNG عالية الحدة"
    ),
    PDF_A4(
        titleAr = "ملف PDF (مقاس A4)",
        subtitleAr = "حفظ الباركود في صفحة A4 جاهزة للطباعة المباشرة"
    ),
    BOTH(
        titleAr = "كلاهما (PNG + PDF A4)",
        subtitleAr = "حفظ نسخة صورة PNG ونسخة PDF للطباعة"
    )
}

internal data class BarcodeValidationResult(
    val isValid: Boolean,
    val normalizedPayload: String,
    val errorMessageAr: String?,
    val helperNoteAr: String? = null
)

internal data class SavedBarcodeOutcome(
    val primaryFile: SavedMergedPdfOutcome,
    val primaryIsPdf: Boolean,
    val secondaryFile: SavedMergedPdfOutcome?,
    val totalSavedBytes: Long,
    val folderDisplayPath: String,
    val barcodeBitmap: Bitmap
)

@Composable
internal fun BarcodeToolScreen(
    tool: FileToolItem,
    palette: FileToolsPalette,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val alexandriaTypeface = remember(context) {
        runCatching {
            ResourcesCompat.getFont(context, R.font.alexandria_semibold)
        }.getOrNull() ?: Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    var inputText by rememberSaveable(tool.id) { mutableStateOf("") }
    var formatOptionName by rememberSaveable(tool.id) {
        mutableStateOf(BarcodeFormatOption.CODE_128.name)
    }
    val formatOption = remember(formatOptionName) {
        runCatching { BarcodeFormatOption.valueOf(formatOptionName) }
            .getOrDefault(BarcodeFormatOption.CODE_128)
    }

    // إعدادات ثابتة مناسبة لكل الاستخدامات المعتادة: حجم متوسط، هامش قياسي، تصحيح أخطاء M.
    val sizeOption = BarcodeSizeOption.MEDIUM
    val quietMarginUnits = 2
    val qrEccChoice = QrErrorCorrectionChoice.M
    val showTextBelowBarcode = true

    val validation = remember(inputText, formatOption) {
        validateBarcodeInputForFormat(inputText, formatOption)
    }

    var livePreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var liveGenerationError by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var saveErrorMessage by remember { mutableStateOf<String?>(null) }
    var savedPathText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(validation.isValid, validation.normalizedPayload, formatOption) {
        if (!validation.isValid || validation.normalizedPayload.isEmpty()) {
            livePreviewBitmap = null
            liveGenerationError = null
            return@LaunchedEffect
        }

        val payload = validation.normalizedPayload
        val chosenFormat = formatOption
        val chosenSize = sizeOption
        val marginInt = quietMarginUnits.coerceIn(1, 6)
        val chosenEcc = qrEccChoice
        val drawCaption = showTextBelowBarcode

        val generatedRes = withContext(Dispatchers.Default) {
            generateZxingBarcodeBitmap(
                payload = payload,
                formatOption = chosenFormat,
                sizeOption = chosenSize,
                quietMarginUnits = marginInt,
                qrEccChoice = chosenEcc,
                showCaptionBelow = drawCaption,
                typeface = alexandriaTypeface
            )
        }

        generatedRes.onSuccess { bmp ->
            livePreviewBitmap = bmp
            liveGenerationError = null
        }.onFailure { err ->
            livePreviewBitmap = null
            liveGenerationError = err.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "تعذر توليد الباركود للنص المدخل."
        }
    }

    val isExecuteEnabled = validation.isValid && livePreviewBitmap != null && !isSaving

    fun saveBarcode(mode: BarcodeOutputSaveMode) {
        if (!validation.isValid) {
            saveErrorMessage = validation.errorMessageAr ?: "النص المدخل غير صالح للصيغة المختارة."
            return
        }
        val bmpToSave = livePreviewBitmap
        if (bmpToSave == null || bmpToSave.isRecycled || isSaving) return

        coroutineScope.launch {
            isSaving = true
            saveErrorMessage = null
            savedPathText = null

            val result = withContext(Dispatchers.IO) {
                saveGeneratedBarcodeToResala(
                    context = context,
                    barcodeBitmap = bmpToSave,
                    saveMode = mode
                )
            }

            isSaving = false
            result.onSuccess { outcome ->
                savedPathText = outcome.primaryFile.displayPath
                Toast.makeText(
                    context,
                    "تم الحفظ في ${outcome.primaryFile.displayPath}",
                    Toast.LENGTH_SHORT
                ).show()
            }.onFailure { err ->
                android.util.Log.e("BarcodeTool", "Barcode save failed", err)
                saveErrorMessage = err.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "فشل حفظ ملف الباركود في مجلد رسالة."
            }
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.screenBackground)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("barcode_creator_screen"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1) نفس كارت الماسح الضوئي الغامق والعنوان الذهبي الكبير
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF141E30),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("barcode_creator_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Color.White
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "منشئ الباركود",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp,
                            color = Color(0xFFF5B041),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "اعمل باركود أو QR واحفظه أو صدّره PDF",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = formatOption.titleAr,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // 2) المحتوى
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                border = BorderStroke(1.5.dp, Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = {
                        inputText = it
                        saveErrorMessage = null
                        savedPathText = null
                    },
                    placeholder = {
                        Text(
                            text = "المحتوى",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 13.sp,
                            color = Color(0xFF94A3B8)
                        )
                    },
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 14.sp,
                        color = Color(0xFF0F172A),
                        textAlign = TextAlign.Start
                    ),
                    singleLine = false,
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("barcode_creator_content_field")
                )
            }

            // 3) Code128 / QR
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 46.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.White)
                    .border(1.5.dp, Color(0xFF141E30), RoundedCornerShape(99.dp)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(BarcodeFormatOption.CODE_128, BarcodeFormatOption.QR_CODE).forEach { option ->
                    val selected = formatOption == option
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(if (selected) Color(0xFF9E2B25) else Color.White)
                            .clickable {
                                formatOptionName = option.name
                                saveErrorMessage = null
                                savedPathText = null
                            }
                            .testTag("barcode_creator_format_${option.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (option == BarcodeFormatOption.CODE_128) "Code128" else "QR",
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (selected) Color.White else Color(0xFF334155)
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else if (option == BarcodeFormatOption.QR_CODE) {
                                Icon(
                                    imageVector = Icons.Default.QrCode,
                                    contentDescription = null,
                                    tint = Color(0xFF334155),
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.ViewWeek,
                                    contentDescription = null,
                                    tint = Color(0xFF334155),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 4) معاينة الباركود
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .testTag("barcode_creator_preview_box")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val preview = livePreviewBitmap
                    if (preview != null && !preview.isRecycled) {
                        Image(
                            bitmap = preview.asImageBitmap(),
                            contentDescription = "معاينة الباركود",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = "أدخل محتوى لعرض الباركود",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 12.sp,
                            color = Color(0xFF94A3B8),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            val errorText = saveErrorMessage
                ?: liveGenerationError
                ?: validation.errorMessageAr?.takeIf { inputText.isNotBlank() }
            if (errorText != null) {
                Text(
                    text = errorText,
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 12.sp,
                    color = Color(0xFFB91C1C),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            val savedText = savedPathText
            if (savedText != null) {
                Text(
                    text = "تم الحفظ في $savedText",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 12.sp,
                    color = Color(0xFF105B43),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 5) حفظ / تصدير
            OutlinedButton(
                onClick = { saveBarcode(BarcodeOutputSaveMode.PNG_IMAGE) },
                enabled = isExecuteEnabled,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.5.dp, Color(0xFFCBD5E1)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Color.White,
                    contentColor = Color(0xFF1851A5)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("barcode_creator_save_png_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color(0xFF1851A5)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "حفظ في المعرض",
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
            Button(
                onClick = { saveBarcode(BarcodeOutputSaveMode.PDF_A4) },
                enabled = isExecuteEnabled,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF2C6CD4),
                    contentColor = Color.White,
                    disabledContainerColor = palette.disabledBg,
                    disabledContentColor = palette.disabledText
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("barcode_creator_export_pdf_button")
            ) {
                Icon(
                    imageVector = Icons.Default.PictureAsPdf,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "تصدير كملف PDF",
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

private fun normalizeEasternDigits(raw: String): String {
    val sb = StringBuilder(raw.length)
    for (ch in raw) {
        when (ch) {
            in '٠'..'٩' -> sb.append((ch - '٠' + '0'.code).toChar())
            in '۰'..'۹' -> sb.append((ch - '۰' + '0'.code).toChar())
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}

internal fun computeEan13CheckDigit(first12Digits: String): Int {
    var sum = 0
    for (i in 0 until 12) {
        val digit = first12Digits[i] - '0'
        sum += if (i % 2 == 0) digit else digit * 3
    }
    return (10 - (sum % 10)) % 10
}

/**
 * Validates the user's input text immediately against the selected barcode format and returns
 * a clear Arabic error message if invalid.
 */
internal fun validateBarcodeInputForFormat(
    rawInput: String,
    formatOption: BarcodeFormatOption
): BarcodeValidationResult {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) {
        return BarcodeValidationResult(
            isValid = false,
            normalizedPayload = "",
            errorMessageAr = "الحقل فارغ. يرجى كتابة رابط أو نص أو رقم لتوليد الباركود."
        )
    }

    return when (formatOption) {
        BarcodeFormatOption.QR_CODE -> {
            if (trimmed.length > 1800) {
                BarcodeValidationResult(
                    isValid = false,
                    normalizedPayload = "",
                    errorMessageAr = "النص طويل جدًا لرمز QR (الحد الأقصى 1800 حرف)."
                )
            } else {
                BarcodeValidationResult(
                    isValid = true,
                    normalizedPayload = trimmed,
                    errorMessageAr = null
                )
            }
        }

        BarcodeFormatOption.CODE_128 -> {
            val normalized = normalizeEasternDigits(trimmed)
            val hasNonAscii = normalized.any { it.code !in 32..126 }
            when {
                hasNonAscii -> BarcodeValidationResult(
                    isValid = false,
                    normalizedPayload = "",
                    errorMessageAr = "صيغة Code 128 تقبل الأحرف الإنجليزية والأرقام والرموز القياسية فقط (ASCII) ولا تدعم الحروف العربية. للنصوص العربية اختر QR Code."
                )
                normalized.length > 80 -> BarcodeValidationResult(
                    isValid = false,
                    normalizedPayload = "",
                    errorMessageAr = "صيغة Code 128 تقبل حتى 80 حرفًا كحد أقصى لضمان وضوح القراءة."
                )
                else -> BarcodeValidationResult(
                    isValid = true,
                    normalizedPayload = normalized,
                    errorMessageAr = null
                )
            }
        }

        BarcodeFormatOption.EAN_13 -> {
            val clean = normalizeEasternDigits(trimmed).replace(" ", "").replace("-", "")
            if (!clean.all { it in '0'..'9' }) {
                return BarcodeValidationResult(
                    isValid = false,
                    normalizedPayload = "",
                    errorMessageAr = "صيغة EAN-13 تقبل أرقامًا فقط (0-9) بدون أحرف أو رموز."
                )
            }
            when (clean.length) {
                12 -> {
                    val checkDigit = computeEan13CheckDigit(clean)
                    val full13 = "$clean$checkDigit"
                    BarcodeValidationResult(
                        isValid = true,
                        normalizedPayload = full13,
                        errorMessageAr = null,
                        helperNoteAr = "تم حساب خانة التحقق تلقائيًا ($checkDigit) ليصبح الرقم الكامل: $full13"
                    )
                }
                13 -> {
                    val first12 = clean.substring(0, 12)
                    val expectedCheck = computeEan13CheckDigit(first12)
                    val actualCheck = clean[12] - '0'
                    if (actualCheck != expectedCheck) {
                        BarcodeValidationResult(
                            isValid = false,
                            normalizedPayload = "",
                            errorMessageAr = "خانة التحقق الأخيرة في EAN-13 غير صحيحة: الرقم الـ 13 يجب أن يكون $expectedCheck بدلًا من $actualCheck."
                        )
                    } else {
                        BarcodeValidationResult(
                            isValid = true,
                            normalizedPayload = clean,
                            errorMessageAr = null,
                            helperNoteAr = "رقم EAN-13 صالح ومطابق لخانة التحقق ($expectedCheck)"
                        )
                    }
                }
                else -> BarcodeValidationResult(
                    isValid = false,
                    normalizedPayload = "",
                    errorMessageAr = "صيغة EAN-13 تتطلب إدخال 12 رقمًا أو 13 رقمًا بالضبط (المدخل حاليًا ${clean.length} رقم)."
                )
            }
        }

        BarcodeFormatOption.CODE_39 -> {
            val normalized = normalizeEasternDigits(trimmed)
            val hasLowercase = normalized.any { it in 'a'..'z' }
            if (hasLowercase) {
                return BarcodeValidationResult(
                    isValid = false,
                    normalizedPayload = "",
                    errorMessageAr = "صيغة Code 39 لا تقبل الحروف الإنجليزية الصغيرة (a-z). يرجى استخدام الحروف الكبيرة (A-Z) أو الأرقام."
                )
            }
            val allowedCode39Chars = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ-. $/+%"
            val invalidChar = normalized.firstOrNull { it !in allowedCode39Chars }
            when {
                invalidChar != null -> BarcodeValidationResult(
                    isValid = false,
                    normalizedPayload = "",
                    errorMessageAr = "صيغة Code 39 لا تدعم الحرف أو الرمز «$invalidChar». المسموح فقط: (A-Z) و(0-9) والرموز (- . $ / + % والمسافة)."
                )
                normalized.length > 60 -> BarcodeValidationResult(
                    isValid = false,
                    normalizedPayload = "",
                    errorMessageAr = "صيغة Code 39 تقبل حتى 60 حرفًا كحد أقصى."
                )
                else -> BarcodeValidationResult(
                    isValid = true,
                    normalizedPayload = normalized,
                    errorMessageAr = null
                )
            }
        }
    }
}

/**
 * Generates a pure-white (#FFFFFF) Bitmap with crisp black barcode modules using com.google.zxing,
 * applying the requested quiet-zone margin, QR error correction level, and optional caption text underneath.
 */
private fun generateZxingBarcodeBitmap(
    payload: String,
    formatOption: BarcodeFormatOption,
    sizeOption: BarcodeSizeOption,
    quietMarginUnits: Int,
    qrEccChoice: QrErrorCorrectionChoice,
    showCaptionBelow: Boolean,
    typeface: Typeface
): Result<Bitmap> {
    return try {
        val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java).apply {
            put(EncodeHintType.CHARACTER_SET, "UTF-8")
            put(EncodeHintType.MARGIN, 0)
            if (formatOption == BarcodeFormatOption.QR_CODE) {
                put(EncodeHintType.ERROR_CORRECTION, qrEccChoice.zxingLevel)
            }
        }

        val targetCodeW = if (formatOption.is2D) sizeOption.qrDimensionPx else sizeOption.linearWidthPx
        val targetCodeH = if (formatOption.is2D) sizeOption.qrDimensionPx else sizeOption.linearHeightPx

        val bitMatrix = MultiFormatWriter().encode(
            payload,
            formatOption.zxingFormat,
            targetCodeW,
            targetCodeH,
            hints
        )

        val matrixW = bitMatrix.width.coerceAtLeast(1)
        val matrixH = bitMatrix.height.coerceAtLeast(1)

        // Quiet zone white margin in pixels around the rendered matrix
        val baseMarginPx = (min(targetCodeW, targetCodeH) * 0.032f * quietMarginUnits)
            .roundToInt()
            .coerceIn(16, 160)

        val captionText = payload.take(70)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.typeface = typeface
            this.color = android.graphics.Color.rgb(16, 24, 40) // #101828
            this.textAlign = Paint.Align.CENTER
            this.textSize = (min(targetCodeW, targetCodeH) * 0.052f).coerceIn(20f, 44f)
        }

        val fm = textPaint.fontMetrics
        val textHeightPx = if (showCaptionBelow && captionText.isNotBlank()) {
            ((fm.descent - fm.ascent) + 18f).roundToInt()
        } else {
            0
        }

        val finalWidth = matrixW + (baseMarginPx * 2)
        val finalHeight = matrixH + (baseMarginPx * 2) + textHeightPx

        val bitmap = Bitmap.createBitmap(finalWidth, finalHeight, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(finalWidth * finalHeight) { 0xFFFFFFFF.toInt() }
        val blackPixel = 0xFF000000.toInt()

        for (y in 0 until matrixH) {
            val outRowOffset = (y + baseMarginPx) * finalWidth
            for (x in 0 until matrixW) {
                if (bitMatrix.get(x, y)) {
                    pixels[outRowOffset + (x + baseMarginPx)] = blackPixel
                }
            }
        }

        bitmap.setPixels(pixels, 0, finalWidth, 0, 0, finalWidth, finalHeight)

        if (showCaptionBelow && captionText.isNotBlank()) {
            val canvas = Canvas(bitmap)
            val maxTextWidth = (finalWidth - baseMarginPx * 2).toFloat().coerceAtLeast(60f)
            var displayStr = captionText
            while (displayStr.length > 4 && textPaint.measureText(displayStr) > maxTextWidth) {
                displayStr = displayStr.dropLast(2) + "…"
            }
            val textBaselineY = baseMarginPx + matrixH + (baseMarginPx * 0.45f) - fm.ascent
            canvas.drawText(displayStr, finalWidth / 2f, textBaselineY, textPaint)
        }

        Result.success(bitmap)
    } catch (t: Throwable) {
        Result.failure(
            IOException("فشل توليد الباركود للنص المدخل. تأكد من توافق النص مع الصيغة المختارة.", t)
        )
    }
}

private fun saveGeneratedBarcodeToResala(
    context: Context,
    barcodeBitmap: Bitmap,
    saveMode: BarcodeOutputSaveMode
): Result<SavedBarcodeOutcome> {
    val tempDir = File(context.cacheDir, "pdf_tools_temp").apply { mkdirs() }
    val tempPngFile = File(tempDir, "barcode_out_${System.currentTimeMillis()}.png")
    val tempPdfFile = File(tempDir, "barcode_out_${System.currentTimeMillis()}.pdf")

    return try {
        val usableBytes = tempDir.usableSpace
        if (usableBytes in 1L..(10L * 1024L * 1024L)) {
            return Result.failure(IOException("مساحة التخزين غير كافية لحفظ ملف الباركود."))
        }

        val timestamp = SimpleDateFormat("yyyy-MM-dd-HH-mm", Locale.US).format(Date())
        var savedPngOutcome: SavedMergedPdfOutcome? = null
        var savedPdfOutcome: SavedMergedPdfOutcome? = null

        if (saveMode == BarcodeOutputSaveMode.PNG_IMAGE || saveMode == BarcodeOutputSaveMode.BOTH) {
            FileOutputStream(tempPngFile).use { fos ->
                val ok = barcodeBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                fos.flush()
                if (!ok) {
                    throw IOException("فشل حفظ صورة الباركود بصيغة PNG.")
                }
            }

            if (!tempPngFile.exists() || tempPngFile.length() <= 0L) {
                return Result.failure(IOException("فشل إنشاء ملف صورة الباركود."))
            }

            val desiredPngName = buildResalaToolFileName("باركود", ".png")
            savedPngOutcome = saveImageFileToResalaFolder(
                context = context,
                sourceFile = tempPngFile,
                desiredFileName = desiredPngName,
                mimeType = "image/png",
                defaultExtension = ".png"
            ).getOrElse { throw it }
        }

        if (saveMode == BarcodeOutputSaveMode.PDF_A4 || saveMode == BarcodeOutputSaveMode.BOTH) {
            runCatching { PDFBoxResourceLoader.init(context.applicationContext) }
            PDDocument().use { doc ->
                val a4W = PDRectangle.A4.width
                val a4H = PDRectangle.A4.height
                val page = PDPage(PDRectangle(a4W, a4H))
                doc.addPage(page)

                val bmpW = barcodeBitmap.width.toFloat().coerceAtLeast(1f)
                val bmpH = barcodeBitmap.height.toFloat().coerceAtLeast(1f)
                val maxBoxW = a4W * 0.72f
                val maxBoxH = a4H * 0.55f
                val scale = min(maxBoxW / bmpW, maxBoxH / bmpH)
                val drawW = bmpW * scale
                val drawH = bmpH * scale
                val drawX = (a4W - drawW) / 2f
                val drawY = (a4H - drawH) / 2f

                val pdImage = LosslessFactory.createFromImage(doc, barcodeBitmap)
                PDPageContentStream(
                    doc,
                    page,
                    PDPageContentStream.AppendMode.OVERWRITE,
                    true,
                    true
                ).use { contentStream ->
                    contentStream.drawImage(pdImage, drawX, drawY, drawW, drawH)
                }
                doc.save(tempPdfFile)
            }

            if (!tempPdfFile.exists() || tempPdfFile.length() <= 0L) {
                return Result.failure(IOException("فشل إنشاء ملف PDF للباركود."))
            }

            val desiredPdfName = buildResalaToolFileName("باركود", ".pdf")
            savedPdfOutcome = savePdfFileToResalaFolder(
                context = context,
                sourceFile = tempPdfFile,
                desiredFileName = desiredPdfName
            ).getOrElse { throw it }
        }

        val primaryOutcome = savedPngOutcome ?: savedPdfOutcome
            ?: return Result.failure(IOException("فشل حفظ ملف الباركود في مجلد رسالة."))
        val primaryIsPdf = savedPngOutcome == null && savedPdfOutcome != null
        val secondaryOutcome = if (savedPngOutcome != null) savedPdfOutcome else null
        val totalSavedBytes = (savedPngOutcome?.sizeBytes ?: 0L) + (savedPdfOutcome?.sizeBytes ?: 0L)

        val previewCopy = barcodeBitmap.copy(Bitmap.Config.ARGB_8888, false)
        Result.success(
            SavedBarcodeOutcome(
                primaryFile = primaryOutcome,
                primaryIsPdf = primaryIsPdf,
                secondaryFile = secondaryOutcome,
                totalSavedBytes = totalSavedBytes,
                folderDisplayPath = "Download/${FileStorage.APP_FOLDER_NAME}",
                barcodeBitmap = previewCopy
            )
        )
    } catch (t: Throwable) {
        val msg = t.message.orEmpty()
        val arabicMsg = when {
            msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true) ||
                msg.contains("مساحة") ->
                "مساحة التخزين غير كافية لحفظ ملف الباركود."
            else ->
                "فشل حفظ الباركود في مجلد رسالة. تأكد من توفر مساحة تخزين كافية."
        }
        Result.failure(IOException(arabicMsg, t))
    } finally {
        runCatching { tempPngFile.delete() }
        runCatching { tempPdfFile.delete() }
    }
}
