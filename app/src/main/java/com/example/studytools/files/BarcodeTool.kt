package com.example.studytools.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import com.example.download.engine.StorageHelper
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

    // Persisted user inputs & options via rememberSaveable
    var inputText by rememberSaveable(tool.id) { mutableStateOf("") }

    var formatOptionName by rememberSaveable(tool.id) {
        mutableStateOf(BarcodeFormatOption.QR_CODE.name)
    }
    val formatOption = remember(formatOptionName) {
        runCatching { BarcodeFormatOption.valueOf(formatOptionName) }
            .getOrDefault(BarcodeFormatOption.QR_CODE)
    }

    var sizeOptionName by rememberSaveable(tool.id) {
        mutableStateOf(BarcodeSizeOption.MEDIUM.name)
    }
    val sizeOption = remember(sizeOptionName) {
        runCatching { BarcodeSizeOption.valueOf(sizeOptionName) }
            .getOrDefault(BarcodeSizeOption.MEDIUM)
    }

    var quietMarginUnits by rememberSaveable(tool.id) { mutableFloatStateOf(2f) }

    var qrEccName by rememberSaveable(tool.id) {
        mutableStateOf(QrErrorCorrectionChoice.M.name)
    }
    val qrEccChoice = remember(qrEccName) {
        runCatching { QrErrorCorrectionChoice.valueOf(qrEccName) }
            .getOrDefault(QrErrorCorrectionChoice.M)
    }

    var showTextBelowBarcode by rememberSaveable(tool.id) { mutableStateOf(true) }

    var saveModeName by rememberSaveable(tool.id) {
        mutableStateOf(BarcodeOutputSaveMode.PNG_IMAGE.name)
    }
    val saveMode = remember(saveModeName) {
        runCatching { BarcodeOutputSaveMode.valueOf(saveModeName) }
            .getOrDefault(BarcodeOutputSaveMode.PNG_IMAGE)
    }

    // Immediate validation result
    val validation = remember(inputText, formatOption) {
        validateBarcodeInputForFormat(inputText, formatOption)
    }

    // Live barcode preview bitmap generated on Dispatchers.Default
    var livePreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var liveGenerationError by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var saveErrorMessage by remember { mutableStateOf<String?>(null) }
    var savedOutcome by remember { mutableStateOf<SavedBarcodeOutcome?>(null) }

    LaunchedEffect(
        validation.isValid,
        validation.normalizedPayload,
        formatOption,
        sizeOption,
        quietMarginUnits.roundToInt(),
        qrEccChoice,
        showTextBelowBarcode
    ) {
        if (!validation.isValid || validation.normalizedPayload.isEmpty()) {
            livePreviewBitmap = null
            liveGenerationError = null
            return@LaunchedEffect
        }

        val payload = validation.normalizedPayload
        val chosenFormat = formatOption
        val chosenSize = sizeOption
        val marginInt = quietMarginUnits.roundToInt().coerceIn(1, 6)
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

    val isExecuteEnabled = validation.isValid &&
        livePreviewBitmap != null &&
        !isSaving

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    LaunchedEffect(isSaving, savedOutcome, saveErrorMessage) {
        if (isSaving || savedOutcome != null || saveErrorMessage != null) {
            runCatching { listState.animateScrollToItem(0) }
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(
            containerColor = palette.screenBackground,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.screenBackground)
                        .navigationBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            if (!validation.isValid) {
                                saveErrorMessage = validation.errorMessageAr
                                    ?: "النص المدخل غير صالح للصيغة المختارة."
                                return@Button
                            }
                            val bmpToSave = livePreviewBitmap
                            if (bmpToSave == null || bmpToSave.isRecycled || isSaving) return@Button

                            val chosenMode = saveMode
                            coroutineScope.launch {
                                isSaving = true
                                saveErrorMessage = null
                                savedOutcome = null

                                val result = withContext(Dispatchers.IO) {
                                    saveGeneratedBarcodeToResala(
                                        context = context,
                                        barcodeBitmap = bmpToSave,
                                        saveMode = chosenMode
                                    )
                                }

                                isSaving = false
                                result.onSuccess { outcome ->
                                    savedOutcome = outcome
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
                        },
                        enabled = isExecuteEnabled,
                        shape = RoundedCornerShape(28.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primaryBlue,
                            contentColor = Color.White,
                            disabledContainerColor = palette.disabledBg,
                            disabledContentColor = palette.disabledText
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("filetool_execute_action_button")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                color = palette.primaryBlue,
                                strokeWidth = 2.4.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Default.SaveAlt,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        val buttonText = when (saveMode) {
                            BarcodeOutputSaveMode.PNG_IMAGE -> "حفظ الباركود كصورة PNG"
                            BarcodeOutputSaveMode.PDF_A4 -> "حفظ الباركود كملف PDF (A4)"
                            BarcodeOutputSaveMode.BOTH -> "حفظ الباركود (PNG + PDF A4)"
                        }
                        Text(
                            text = buttonText,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FileToolScreenTopBar(
                    titleAr = tool.titleAr,
                    palette = palette,
                    onNavigateBack = onNavigateBack
                )

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    savedOutcome?.let { outcome ->
                        item(key = "barcode_success_card") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = palette.cardSurface,
                                border = BorderStroke(1.5.dp, Color(0xFF16A34A).copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("barcode_success_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF16A34A).copy(alpha = 0.14f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = Color(0xFF16A34A),
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "تم إنشاء وحفظ الباركود بنجاح",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.5.sp,
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = outcome.primaryFile.fileName,
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.sp,
                                                color = palette.primaryBlue,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    if (!outcome.barcodeBitmap.isRecycled) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = Color.White,
                                            border = BorderStroke(1.dp, palette.borderSubtle),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(170.dp)
                                        ) {
                                            Image(
                                                bitmap = outcome.barcodeBitmap.asImageBitmap(),
                                                contentDescription = "معاينة الباركود المحفوظ",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(12.dp)
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = palette.chipSurface,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = "حجم الملف: ${StorageHelper.formatBytes(outcome.totalSavedBytes)}",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.5.sp,
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = "المسار: ${outcome.primaryFile.displayPath}",
                                                fontFamily = AlexandriaFontFamily,
                                                fontSize = 11.5.sp,
                                                color = palette.textSecondary
                                            )
                                            outcome.secondaryFile?.let { second ->
                                                Text(
                                                    text = "نسخة إضافية: ${second.displayPath}",
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontSize = 11.5.sp,
                                                    color = palette.textSecondary
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                if (outcome.primaryIsPdf) {
                                                    openPdfUri(context, outcome.primaryFile.openUri)
                                                } else {
                                                    openSavedImageUri(
                                                        context = context,
                                                        uri = outcome.primaryFile.openUri,
                                                        mimeType = "image/png"
                                                    )
                                                }
                                            },
                                            shape = RoundedCornerShape(16.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = palette.primaryBlue,
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("barcode_open_file_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.OpenInNew,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "فتح الملف",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.5.sp
                                            )
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                openResalaDownloadsFolder(
                                                    context = context,
                                                    firstFileUri = outcome.primaryFile.openUri
                                                )
                                            },
                                            shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.2.dp, palette.primaryBlue),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = palette.primaryBlue
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("barcode_open_folder_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.FolderOpen,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "فتح المجلد",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.5.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    saveErrorMessage?.let { err ->
                        item(key = "barcode_error_card") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFFFEF2F2),
                                border = BorderStroke(1.dp, Color(0xFFFECACA)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("barcode_error_card")
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = Color(0xFFDC2626),
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = err,
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.5.sp,
                                        lineHeight = 19.sp,
                                        color = Color(0xFF991B1B)
                                    )
                                }
                            }
                        }
                    }

                    // 1) Hero Card + Text/URL Input Field with Live Validation
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(84.dp)
                                        .clip(CircleShape)
                                        .background(palette.primaryBlue.copy(alpha = 0.10f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = tool.icon,
                                        contentDescription = tool.titleAr,
                                        tint = palette.primaryBlue,
                                        modifier = Modifier.size(38.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                Text(
                                    text = tool.descriptionAr,
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 13.5.sp,
                                    lineHeight = 21.sp,
                                    color = palette.textSecondary,
                                    textAlign = TextAlign.Center
                                )

                                Spacer(modifier = Modifier.height(16.dp))

                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "النص أو الرابط أو الرقم",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = palette.textPrimary
                                        )
                                        if (inputText.isNotEmpty()) {
                                            TextButton(
                                                onClick = {
                                                    inputText = ""
                                                    savedOutcome = null
                                                    saveErrorMessage = null
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                modifier = Modifier.heightIn(min = 28.dp)
                                            ) {
                                                Text(
                                                    text = "مسح النص",
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.5.sp,
                                                    color = Color(0xFFDC2626)
                                                )
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = inputText,
                                        onValueChange = {
                                            inputText = it
                                            savedOutcome = null
                                            saveErrorMessage = null
                                        },
                                        enabled = !isSaving,
                                        placeholder = {
                                            Text(
                                                text = formatOption.hintAr,
                                                fontFamily = AlexandriaFontFamily,
                                                fontSize = 13.sp,
                                                color = palette.textSecondary
                                            )
                                        },
                                        textStyle = TextStyle(
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            color = palette.textPrimary
                                        ),
                                        maxLines = 4,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = if (validation.isValid) palette.primaryBlue else Color(0xFFDC2626),
                                            unfocusedBorderColor = if (inputText.isNotEmpty() && !validation.isValid) {
                                                Color(0xFFDC2626)
                                            } else {
                                                palette.borderSubtle
                                            },
                                            focusedContainerColor = palette.chipSurface,
                                            unfocusedContainerColor = palette.chipSurface
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("barcode_text_input")
                                    )

                                    // Live validation message
                                    val validationError = validation.errorMessageAr
                                    if (validationError != null) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(top = 2.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Info,
                                                contentDescription = null,
                                                tint = if (inputText.isBlank()) palette.textSecondary else Color(0xFFDC2626),
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = validationError,
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 12.sp,
                                                lineHeight = 18.sp,
                                                color = if (inputText.isBlank()) palette.textSecondary else Color(0xFFDC2626)
                                            )
                                        }
                                    } else if (validation.helperNoteAr != null) {
                                        Text(
                                            text = validation.helperNoteAr,
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.5.sp,
                                            color = palette.primaryBlue
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 2) Live Preview Card on Pure White Background (or clear Arabic message when invalid)
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "معاينة الباركود الحيّة",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.5.sp,
                                        color = palette.textPrimary
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = palette.primaryBlue.copy(alpha = 0.12f)
                                    ) {
                                        Text(
                                            text = formatOption.titleAr,
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.5.sp,
                                            color = palette.primaryBlue,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, palette.borderSubtle),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 210.dp)
                                        .testTag("barcode_live_preview_box")
                                ) {
                                    val previewBmp = livePreviewBitmap
                                    if (validation.isValid && previewBmp != null && !previewBmp.isRecycled) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Image(
                                                bitmap = previewBmp.asImageBitmap(),
                                                contentDescription = "معاينة الباركود",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 160.dp, max = 260.dp)
                                            )
                                        }
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(24.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = if (inputText.isBlank()) {
                                                    Icons.Default.QrCode2
                                                } else {
                                                    Icons.Default.ErrorOutline
                                                },
                                                contentDescription = null,
                                                tint = if (inputText.isBlank()) {
                                                    palette.primaryBlue.copy(alpha = 0.55f)
                                                } else {
                                                    Color(0xFFDC2626)
                                                },
                                                modifier = Modifier.size(44.dp)
                                            )
                                            Spacer(modifier = Modifier.height(10.dp))
                                            val placeholderMessage = liveGenerationError
                                                ?: validation.errorMessageAr
                                                ?: "اكتب نصًا أو رابطًا في الحقل أعلاه لتظهر معاينة الباركود فورًا"
                                            Text(
                                                text = placeholderMessage,
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                lineHeight = 20.sp,
                                                color = if (inputText.isBlank()) {
                                                    Color(0xFF667085)
                                                } else {
                                                    Color(0xFFDC2626)
                                                },
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3) Barcode Format Selection Card (QR Code, Code 128, EAN-13, Code 39)
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "صيغة الباركود",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = palette.textPrimary
                                )

                                BarcodeFormatOption.entries.forEach { option ->
                                    val isSelected = formatOption == option
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isSelected) {
                                            palette.primaryBlue.copy(alpha = 0.09f)
                                        } else {
                                            palette.chipSurface
                                        },
                                        border = BorderStroke(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) palette.primaryBlue else palette.borderSubtle
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable(enabled = !isSaving) {
                                                formatOptionName = option.name
                                                savedOutcome = null
                                                saveErrorMessage = null
                                            }
                                            .testTag("barcode_format_${option.name.lowercase()}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = null,
                                                colors = RadioButtonDefaults.colors(
                                                    selectedColor = palette.primaryBlue,
                                                    unselectedColor = palette.textSecondary
                                                ),
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = option.titleAr,
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.5.sp,
                                                    color = if (isSelected) palette.primaryBlue else palette.textPrimary
                                                )
                                                Text(
                                                    text = option.subtitleAr,
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontSize = 11.5.sp,
                                                    lineHeight = 16.sp,
                                                    color = palette.textSecondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 4) Customization Options Card: Image Size, White Margin, QR Error Correction, Text Below, Output Mode
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Text(
                                    text = "خيارات الحجم والهامش والتخصيص",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = palette.textPrimary
                                )

                                // A) Image Size (صغير / متوسط / كبير)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "حجم الصورة",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = palette.textPrimary
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        BarcodeSizeOption.entries.forEach { option ->
                                            val isSelected = sizeOption == option
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = if (isSelected) {
                                                    palette.primaryBlue.copy(alpha = 0.09f)
                                                } else {
                                                    palette.chipSurface
                                                },
                                                border = BorderStroke(
                                                    width = if (isSelected) 1.5.dp else 1.dp,
                                                    color = if (isSelected) palette.primaryBlue else palette.borderSubtle
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable(enabled = !isSaving) {
                                                        sizeOptionName = option.name
                                                        savedOutcome = null
                                                    }
                                                    .testTag("barcode_size_${option.name.lowercase()}")
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Text(
                                                        text = option.titleAr,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = if (isSelected) palette.primaryBlue else palette.textPrimary
                                                    )
                                                    val dimsLabel = if (formatOption.is2D) {
                                                        "${option.qrDimensionPx}×${option.qrDimensionPx}"
                                                    } else {
                                                        "${option.linearWidthPx}×${option.linearHeightPx}"
                                                    }
                                                    Text(
                                                        text = dimsLabel,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontSize = 11.sp,
                                                        color = palette.textSecondary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(color = palette.borderSubtle)

                                // B) White Margin Around Barcode (Quiet Zone Slider 1..6)
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "الهامش الأبيض حول الباركود",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.5.sp,
                                            color = palette.textPrimary
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = palette.primaryBlue.copy(alpha = 0.12f)
                                        ) {
                                            Text(
                                                text = "${quietMarginUnits.roundToInt()} وحدات",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = palette.primaryBlue,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }

                                    Slider(
                                        value = quietMarginUnits,
                                        onValueChange = {
                                            quietMarginUnits = it
                                            savedOutcome = null
                                        },
                                        valueRange = 1f..6f,
                                        steps = 4,
                                        enabled = !isSaving,
                                        colors = SliderDefaults.colors(
                                            thumbColor = palette.primaryBlue,
                                            activeTrackColor = palette.primaryBlue,
                                            inactiveTrackColor = palette.chipSurface
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("barcode_margin_slider")
                                    )
                                }

                                // C) QR Error Correction Level (L / M / Q / H) when QR Code is selected
                                if (formatOption == BarcodeFormatOption.QR_CODE) {
                                    HorizontalDivider(color = palette.borderSubtle)

                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "مستوى تصحيح الأخطاء للـ QR",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.5.sp,
                                            color = palette.textPrimary
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            QrErrorCorrectionChoice.entries.forEach { ecc ->
                                                val isSelected = qrEccChoice == ecc
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = if (isSelected) {
                                                        palette.primaryBlue.copy(alpha = 0.09f)
                                                    } else {
                                                        palette.chipSurface
                                                    },
                                                    border = BorderStroke(
                                                        width = if (isSelected) 1.5.dp else 1.dp,
                                                        color = if (isSelected) palette.primaryBlue else palette.borderSubtle
                                                    ),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable(enabled = !isSaving) {
                                                            qrEccName = ecc.name
                                                            savedOutcome = null
                                                        }
                                                        .testTag("barcode_qr_ecc_${ecc.code.lowercase()}")
                                                ) {
                                                    Column(
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        Text(
                                                            text = ecc.code,
                                                            fontFamily = AlexandriaFontFamily,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 14.sp,
                                                            color = if (isSelected) palette.primaryBlue else palette.textPrimary
                                                        )
                                                        Text(
                                                            text = ecc.subtitleAr,
                                                            fontFamily = AlexandriaFontFamily,
                                                            fontSize = 10.sp,
                                                            color = palette.textSecondary,
                                                            textAlign = TextAlign.Center
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(color = palette.borderSubtle)

                                // D) Show Text Below Barcode Toggle
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = palette.chipSurface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (showTextBelowBarcode) palette.primaryBlue.copy(alpha = 0.45f) else palette.borderSubtle
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(enabled = !isSaving) {
                                            showTextBelowBarcode = !showTextBelowBarcode
                                            savedOutcome = null
                                        }
                                        .testTag("barcode_show_text_toggle")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "كتابة النص تحت الباركود",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.5.sp,
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = "إظهار المحتوى أو الرقم بخط صغير واضح أسفل رمز الباركود",
                                                fontFamily = AlexandriaFontFamily,
                                                fontSize = 11.5.sp,
                                                color = palette.textSecondary
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Switch(
                                            checked = showTextBelowBarcode,
                                            onCheckedChange = {
                                                showTextBelowBarcode = it
                                                savedOutcome = null
                                            },
                                            enabled = !isSaving,
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = Color.White,
                                                checkedTrackColor = palette.primaryBlue
                                            )
                                        )
                                    }
                                }

                                HorizontalDivider(color = palette.borderSubtle)

                                // E) Output Save Mode: PNG (default) / PDF A4 / Both
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "صيغة الحفظ في مجلد رسالة",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = palette.textPrimary
                                    )

                                    BarcodeOutputSaveMode.entries.forEach { mode ->
                                        val isSelected = saveMode == mode
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (isSelected) {
                                                palette.primaryBlue.copy(alpha = 0.09f)
                                            } else {
                                                palette.chipSurface
                                            },
                                            border = BorderStroke(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) palette.primaryBlue else palette.borderSubtle
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable(enabled = !isSaving) {
                                                    saveModeName = mode.name
                                                    savedOutcome = null
                                                }
                                                .testTag("barcode_save_mode_${mode.name.lowercase()}")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                RadioButton(
                                                    selected = isSelected,
                                                    onClick = null,
                                                    colors = RadioButtonDefaults.colors(
                                                        selectedColor = palette.primaryBlue,
                                                        unselectedColor = palette.textSecondary
                                                    ),
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = mode.titleAr,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = if (isSelected) palette.primaryBlue else palette.textPrimary
                                                    )
                                                    Text(
                                                        text = mode.subtitleAr,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontSize = 11.5.sp,
                                                        color = palette.textSecondary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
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
                            errorMessageAr = "خانة التحقق الأخيرة في EAN-13 غير صحيحة: الرقم الـ 13 يجب أن يكون $expectedCheck بدلاً من $actualCheck."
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
                folderDisplayPath = "Download/${StorageHelper.APP_FOLDER_NAME}",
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
