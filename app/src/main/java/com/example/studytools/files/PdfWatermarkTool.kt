package com.example.studytools.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.studytools.files.FileStorage
import com.example.ui.theme.AlexandriaFontFamily
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import com.hawas.study.dofaati.data.CloudErrorMessages
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

enum class WatermarkPositionOption(
    val labelAr: String,
    val horizontalFraction: Float,
    val verticalFromTopFraction: Float
) {
    CENTER(
        labelAr = "وسط",
        horizontalFraction = 0.5f,
        verticalFromTopFraction = 0.5f
    ),
    TOP_CENTER(
        labelAr = "أعلى الوسط",
        horizontalFraction = 0.5f,
        verticalFromTopFraction = 0.14f
    ),
    BOTTOM_CENTER(
        labelAr = "أسفل الوسط",
        horizontalFraction = 0.5f,
        verticalFromTopFraction = 0.86f
    ),
    TOP_RIGHT(
        labelAr = "أعلى اليمين",
        horizontalFraction = 0.82f,
        verticalFromTopFraction = 0.14f
    ),
    BOTTOM_LEFT(
        labelAr = "أسفل اليسار",
        horizontalFraction = 0.18f,
        verticalFromTopFraction = 0.86f
    )
}

enum class WatermarkColorChoice(
    val labelAr: String,
    val rgbInt: Int,
    val composeColor: Color
) {
    APP_BLUE(
        labelAr = "أزرق التطبيق",
        rgbInt = 0x0C64EA,
        composeColor = Color(0xFF0C64EA)
    ),
    GRAY(
        labelAr = "رمادي",
        rgbInt = 0x667085,
        composeColor = Color(0xFF667085)
    ),
    BLACK(
        labelAr = "أسود",
        rgbInt = 0x101828,
        composeColor = Color(0xFF101828)
    ),
    RED(
        labelAr = "أحمر",
        rgbInt = 0xDC2626,
        composeColor = Color(0xFFDC2626)
    ),
    GREEN(
        labelAr = "أخضر",
        rgbInt = 0x16A34A,
        composeColor = Color(0xFF16A34A)
    )
}

private data class WatermarkPdfInspection(
    val pageCount: Int,
    val exactSizeBytes: Long,
    val firstPageBitmap: Bitmap?,
    val firstPageWidthPt: Float,
    val firstPageHeightPt: Float
)

private data class AnchorCenter(
    val centerX: Float,
    val centerY: Float
)

@Composable
internal fun WatermarkPdfToolScreen(
    tool: FileToolItem,
    palette: FileToolsPalette,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val watermarkTypeface = remember(context) {
        runCatching {
            ResourcesCompat.getFont(context, R.font.alexandria_bold)
        }.getOrNull() ?: Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    var savedUriString by rememberSaveable(tool.id) {
        mutableStateOf(FileToolsSelectionStore.getUriStrings(tool.id).firstOrNull())
    }
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var selectedFileName by remember { mutableStateOf("") }
    var selectedFileSize by remember { mutableLongStateOf(0L) }
    var totalPages by remember { mutableIntStateOf(0) }
    var isReadingPdf by remember { mutableStateOf(false) }

    var firstPageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var firstPageWidthPt by remember { mutableFloatStateOf(595f) }
    var firstPageHeightPt by remember { mutableFloatStateOf(842f) }

    var watermarkText by rememberSaveable { mutableStateOf("رسالة") }
    var fontSizePt by rememberSaveable { mutableFloatStateOf(36f) }
    var opacityPercent by rememberSaveable { mutableFloatStateOf(35f) }
    var rotationDegrees by rememberSaveable { mutableFloatStateOf(45f) }
    var selectedPosition by rememberSaveable { mutableStateOf(WatermarkPositionOption.CENTER) }
    var selectedColor by rememberSaveable { mutableStateOf(WatermarkColorChoice.APP_BLUE) }

    var isApplying by remember { mutableStateOf(false) }
    var applyProgress by remember { mutableFloatStateOf(0f) }
    var applyStageText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var savedOutcome by remember { mutableStateOf<SavedMergedPdfOutcome?>(null) }

    fun loadSelectedWatermarkPdfUri(uri: Uri) {
        val (name, metaSize) = resolveUriMetadata(context, uri)
        selectedUri = uri
        selectedFileName = name
        selectedFileSize = metaSize
        totalPages = 0
        firstPageBitmap = null
        errorMessage = null
        savedOutcome = null
        coroutineScope.launch {
            isReadingPdf = true
            val info = withContext(Dispatchers.IO) {
                inspectPdfAndRenderFirstPage(context, uri, metaSize)
            }
            isReadingPdf = false
            if (info != null && info.pageCount > 0) {
                totalPages = info.pageCount
                if (info.exactSizeBytes > 0L) {
                    selectedFileSize = info.exactSizeBytes
                }
                firstPageBitmap = info.firstPageBitmap
                firstPageWidthPt = info.firstPageWidthPt
                firstPageHeightPt = info.firstPageHeightPt
            } else {
                totalPages = 0
                firstPageBitmap = null
                errorMessage = "تعذر قراءة ملف PDF المختار. تأكد أنه صالح وغير محمي بكلمة مرور."
            }
        }
    }

    LaunchedEffect(tool.id) {
        val initialUriStr = savedUriString ?: FileToolsSelectionStore.getUriStrings(tool.id).firstOrNull()
        if (!initialUriStr.isNullOrBlank() && selectedUri == null) {
            runCatching { Uri.parse(initialUriStr) }.getOrNull()?.let { restoredUri ->
                loadSelectedWatermarkPdfUri(restoredUri)
            }
        }
    }

    val pickPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            savedUriString = FileToolsSelectionStore.replaceSingleUri(context, tool.id, uri).firstOrNull()
            loadSelectedWatermarkPdfUri(uri)
        }
    }

    val trimmedWatermark = watermarkText.trim()
    val isExecuteEnabled = selectedUri != null &&
        totalPages > 0 &&
        !isReadingPdf &&
        !isApplying &&
        trimmedWatermark.isNotEmpty()

    val listState = rememberLazyListState()

    LaunchedEffect(isApplying, savedOutcome, errorMessage) {
        if (isApplying || savedOutcome != null || errorMessage != null) {
            runCatching { listState.animateScrollToItem(0) }
        }
    }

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
                OutlinedButton(
                    onClick = { pickPdfLauncher.launch(arrayOf("application/pdf")) },
                    enabled = !isApplying,
                    shape = RoundedCornerShape(28.dp),
                    border = BorderStroke(1.5.dp, palette.primaryBlue),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = palette.primaryBlue
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .testTag("filetool_pick_files_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.UploadFile,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (selectedUri == null) tool.pickButtonLabelAr else "تغيير ملف PDF المختار",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                Button(
                    onClick = {
                        val sourceUri = selectedUri ?: return@Button
                        if (isApplying || totalPages <= 0 || trimmedWatermark.isEmpty()) return@Button
                        val baseName = sanitizePdfBaseName(selectedFileName)
                        val textToApply = trimmedWatermark
                        val sizePt = fontSizePt
                        val opacity = opacityPercent
                        val angle = rotationDegrees
                        val position = selectedPosition
                        val colorChoice = selectedColor

                        coroutineScope.launch {
                            isApplying = true
                            applyProgress = 0.05f
                            applyStageText = "جاري تجهيز العلامة المائية..."
                            errorMessage = null
                            savedOutcome = null

                            val result = withContext(Dispatchers.IO) {
                                applyWatermarkWithPdfBoxToResala(
                                    context = context,
                                    sourceUri = sourceUri,
                                    baseFileName = baseName,
                                    watermarkText = textToApply,
                                    fontSizePt = sizePt,
                                    opacityPercent = opacity,
                                    rotationDegrees = angle,
                                    position = position,
                                    colorChoice = colorChoice,
                                    typeface = watermarkTypeface,
                                    onProgress = { prog, stage ->
                                        coroutineScope.launch(Dispatchers.Main) {
                                            applyProgress = prog
                                            applyStageText = stage
                                        }
                                    }
                                )
                            }

                            isApplying = false
                            result.onSuccess { outcome ->
                                savedOutcome = outcome
                                Toast.makeText(
                                    context,
                                    "تم الحفظ في ${outcome.displayPath}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                android.util.Log.e("PdfWatermarkTool", "Watermark apply failed", err)
                                errorMessage = CloudErrorMessages.forLocalFile(err, "تعذر إضافة العلامة المائية للملف. تأكد أن الملف صالح وغير محمي بكلمة مرور.")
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
                    if (isApplying) {
                        CircularProgressIndicator(
                            color = palette.primaryBlue,
                            strokeWidth = 2.2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = tool.actionButtonLabelAr,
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
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                savedOutcome?.let { outcome ->
                    item(key = "watermark_success_card") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.primaryBlue.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("watermark_pdf_success_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF16A34A).copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "نجاح إضافة العلامة المائية",
                                            tint = Color(0xFF16A34A),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "تمت إضافة العلامة المائية وحفظ الملف بنجاح",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp,
                                            color = palette.textPrimary
                                        )
                                        Text(
                                            text = "${outcome.displayPath} (${FileStorage.formatBytes(outcome.sizeBytes)})",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 12.sp,
                                            color = palette.textSecondary
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { openPdfUri(context, outcome.openUri) },
                                        shape = RoundedCornerShape(16.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = palette.primaryBlue,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("watermark_pdf_open_result_button")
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
                                                firstFileUri = outcome.openUri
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
                                            .testTag("watermark_pdf_open_folder_button")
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

                errorMessage?.let { err ->
                    item(key = "watermark_error") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFFFEF2F2),
                            border = BorderStroke(1.dp, Color(0xFFFECACA)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = err,
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = Color(0xFFB91C1C),
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }

                if (isApplying) {
                    item(key = "watermark_progress_card") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("watermark_pdf_progress_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = applyStageText.ifBlank { "جاري إضافة العلامة المائية..." },
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = palette.textPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${(applyProgress * 100).roundToInt()}%",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = palette.primaryBlue
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { applyProgress.coerceIn(0f, 1f) },
                                    color = palette.primaryBlue,
                                    trackColor = palette.chipSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            }
                        }
                    }
                }

                // Hero template header
                item(key = "watermark_hero") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = palette.cardSurface,
                        shadowElevation = 1.dp,
                        border = BorderStroke(1.dp, palette.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(96.dp)
                                    .clip(CircleShape)
                                    .background(palette.primaryBlue.copy(alpha = 0.10f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = tool.icon,
                                    contentDescription = tool.titleAr,
                                    tint = palette.primaryBlue,
                                    modifier = Modifier.size(42.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            Text(
                                text = tool.descriptionAr,
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Normal,
                                fontSize = 13.5.sp,
                                lineHeight = 21.sp,
                                color = palette.textSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                // 1. Selected File Info Card (name, size, page count)
                if (selectedUri != null) {
                    item(key = "watermark_selected_file") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("watermark_pdf_selected_file_card")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.primaryBlue.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PictureAsPdf,
                                        contentDescription = null,
                                        tint = palette.primaryBlue,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = selectedFileName,
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    val sizeLabel = if (selectedFileSize > 0L) {
                                        FileStorage.formatBytes(selectedFileSize)
                                    } else {
                                        "جاري الحساب..."
                                    }
                                    val pagesLabel = if (isReadingPdf) {
                                        "جاري قراءة الصفحات..."
                                    } else {
                                        "$totalPages صفحة"
                                    }
                                    Text(
                                        text = "الحجم الحالي: $sizeLabel • عدد الصفحات: $pagesLabel",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.sp,
                                        color = palette.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                // 2 & 3. Watermark Text & Controls Card
                if (selectedUri != null && totalPages > 0) {
                    item(key = "watermark_controls_card") {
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
                                // Watermark Text Input
                                Text(
                                    text = "نص العلامة المائية",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    color = palette.textPrimary
                                )

                                OutlinedTextField(
                                    value = watermarkText,
                                    onValueChange = {
                                        watermarkText = it
                                        savedOutcome = null
                                        errorMessage = null
                                    },
                                    enabled = !isApplying,
                                    placeholder = {
                                        Text(
                                            text = "اكتب نص العلامة المائية هنا (عربي أو إنجليزي)...",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 13.sp,
                                            color = palette.textSecondary
                                        )
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = palette.primaryBlue,
                                        unfocusedBorderColor = palette.borderSubtle,
                                        focusedTextColor = palette.textPrimary,
                                        unfocusedTextColor = palette.textPrimary,
                                        cursorColor = palette.primaryBlue
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("watermark_text_input")
                                )

                                HorizontalDivider(color = palette.borderSubtle)

                                // Slider 1: Font size (12 to 72)
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "حجم الخط",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.5.sp,
                                            color = palette.textPrimary
                                        )
                                        Text(
                                            text = "${fontSizePt.roundToInt()}",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = palette.primaryBlue
                                        )
                                    }
                                    Slider(
                                        value = fontSizePt,
                                        onValueChange = { fontSizePt = it },
                                        valueRange = 12f..72f,
                                        enabled = !isApplying,
                                        colors = SliderDefaults.colors(
                                            thumbColor = palette.primaryBlue,
                                            activeTrackColor = palette.primaryBlue,
                                            inactiveTrackColor = palette.chipSurface
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("watermark_fontsize_slider")
                                    )
                                }

                                // Slider 2: Opacity (10% to 100%)
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "الشفافية",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.5.sp,
                                            color = palette.textPrimary
                                        )
                                        Text(
                                            text = "${opacityPercent.roundToInt()}%",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = palette.primaryBlue
                                        )
                                    }
                                    Slider(
                                        value = opacityPercent,
                                        onValueChange = { opacityPercent = it },
                                        valueRange = 10f..100f,
                                        enabled = !isApplying,
                                        colors = SliderDefaults.colors(
                                            thumbColor = palette.primaryBlue,
                                            activeTrackColor = palette.primaryBlue,
                                            inactiveTrackColor = palette.chipSurface
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("watermark_opacity_slider")
                                    )
                                }

                                // Slider 3: Rotation angle (0 to 90 degrees)
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "زاوية الدوران",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.5.sp,
                                            color = palette.textPrimary
                                        )
                                        Text(
                                            text = "${rotationDegrees.roundToInt()}°",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = palette.primaryBlue
                                        )
                                    }
                                    Slider(
                                        value = rotationDegrees,
                                        onValueChange = { rotationDegrees = it },
                                        valueRange = 0f..90f,
                                        enabled = !isApplying,
                                        colors = SliderDefaults.colors(
                                            thumbColor = palette.primaryBlue,
                                            activeTrackColor = palette.primaryBlue,
                                            inactiveTrackColor = palette.chipSurface
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("watermark_rotation_slider")
                                    )
                                }

                                HorizontalDivider(color = palette.borderSubtle)

                                // Position selection: وسط / أعلى الوسط / أسفل الوسط / أعلى اليمين / أسفل اليسار
                                Text(
                                    text = "الموضع",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                    color = palette.textPrimary
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    WatermarkPositionOption.entries.forEach { pos ->
                                        val isSelected = selectedPosition == pos
                                        Surface(
                                            onClick = {
                                                if (!isApplying) {
                                                    selectedPosition = pos
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isSelected) palette.primaryBlue else palette.chipSurface,
                                            border = BorderStroke(
                                                width = 1.dp,
                                                color = if (isSelected) palette.primaryBlue else palette.borderSubtle
                                            ),
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 42.dp)
                                                .testTag("watermark_pos_${pos.name.lowercase()}")
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = pos.labelAr,
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    fontSize = 12.5.sp,
                                                    color = if (isSelected) Color.White else palette.textPrimary
                                                )
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(color = palette.borderSubtle)

                                // Color circles: أزرق التطبيق، رمادي، أسود، أحمر، أخضر
                                Text(
                                    text = "اللون (${selectedColor.labelAr})",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                    color = palette.textPrimary
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    WatermarkColorChoice.entries.forEach { choice ->
                                        val isSelected = selectedColor == choice
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(choice.composeColor)
                                                .border(
                                                    width = if (isSelected) 3.dp else 1.dp,
                                                    color = if (isSelected) palette.textPrimary else palette.borderSubtle,
                                                    shape = CircleShape
                                                )
                                                .clickable(enabled = !isApplying) {
                                                    selectedColor = choice
                                                }
                                                .semantics { contentDescription = "اختيار اللون" }
                                                .testTag("watermark_color_${choice.name.lowercase()}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = choice.labelAr,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 4. Real Live Preview of First Page via PdfRenderer
                    item(key = "watermark_live_preview_card") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("watermark_live_preview_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "معاينة الصفحة الأولى",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.5.sp,
                                        color = palette.textPrimary
                                    )
                                    Text(
                                        text = selectedPosition.labelAr,
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.sp,
                                        color = palette.textSecondary
                                    )
                                }

                                if (trimmedWatermark.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(140.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(palette.chipSurface),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "اكتب نص العلامة المائية",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 13.5.sp,
                                            color = palette.textSecondary,
                                            modifier = Modifier.testTag("watermark_empty_text_prompt")
                                        )
                                    }
                                } else {
                                    val pageBmp = firstPageBitmap
                                    if (pageBmp != null) {
                                        val pageAspect = (firstPageWidthPt / max(1f, firstPageHeightPt))
                                            .coerceIn(0.45f, 2.2f)

                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(pageAspect)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color.White)
                                                .border(1.dp, palette.borderSubtle, RoundedCornerShape(12.dp))
                                                .testTag("watermark_first_page_preview_box"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Image(
                                                bitmap = pageBmp.asImageBitmap(),
                                                contentDescription = "معاينة الصفحة الأولى من الملف",
                                                contentScale = ContentScale.FillBounds,
                                                modifier = Modifier.fillMaxSize()
                                            )

                                            ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                                                val scalePtToPx = size.width / max(1f, firstPageWidthPt)
                                                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                                    typeface = watermarkTypeface
                                                    textSize = fontSizePt * scalePtToPx
                                                    textAlign = Paint.Align.CENTER
                                                    val alphaInt = ((opacityPercent / 100f) * 255f)
                                                        .roundToInt()
                                                        .coerceIn(25, 255)
                                                    val rgb = selectedColor.rgbInt and 0xFFFFFF
                                                    color = (alphaInt shl 24) or rgb
                                                }

                                                val fm = paint.fontMetrics
                                                val textWidthPx = max(1f, paint.measureText(trimmedWatermark))
                                                val textHeightPx = max(1f, fm.descent - fm.ascent)
                                                val rad = Math.toRadians(rotationDegrees.toDouble())
                                                val cosA = abs(cos(rad)).toFloat()
                                                val sinA = abs(sin(rad)).toFloat()

                                                val rotatedHalfW = (textWidthPx * cosA + textHeightPx * sinA) / 2f
                                                val rotatedHalfH = (textWidthPx * sinA + textHeightPx * cosA) / 2f
                                                val marginPx = 16f * scalePtToPx

                                                val anchor = computeWatermarkCenterInTopDown(
                                                    containerWidth = size.width,
                                                    containerHeight = size.height,
                                                    halfStampW = rotatedHalfW,
                                                    halfStampH = rotatedHalfH,
                                                    margin = marginPx,
                                                    position = selectedPosition
                                                )

                                                val baselineOffset = -((fm.ascent + fm.descent) / 2f)
                                                drawContext.canvas.nativeCanvas.apply {
                                                    save()
                                                    translate(anchor.centerX, anchor.centerY)
                                                    // Rotate counter-clockwise by rotationDegrees to match PDF coordinate rotation
                                                    rotate(-rotationDegrees)
                                                    drawText(trimmedWatermark, 0f, baselineOffset, paint)
                                                    restore()
                                                }
                                            }
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(140.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(palette.chipSurface),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                color = palette.primaryBlue,
                                                strokeWidth = 2.5.dp,
                                                modifier = Modifier.size(26.dp)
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

private fun computeWatermarkCenterInTopDown(
    containerWidth: Float,
    containerHeight: Float,
    halfStampW: Float,
    halfStampH: Float,
    margin: Float,
    position: WatermarkPositionOption
): AnchorCenter {
    val rawCenterX = containerWidth * position.horizontalFraction
    val rawCenterY = containerHeight * position.verticalFromTopFraction

    val minX = minOf(containerWidth / 2f, halfStampW + margin)
    val maxX = maxOf(containerWidth / 2f, containerWidth - halfStampW - margin)
    val minY = minOf(containerHeight / 2f, halfStampH + margin)
    val maxY = maxOf(containerHeight / 2f, containerHeight - halfStampH - margin)

    return AnchorCenter(
        centerX = rawCenterX.coerceIn(minX, maxX),
        centerY = rawCenterY.coerceIn(minY, maxY)
    )
}

private fun inspectPdfAndRenderFirstPage(
    context: Context,
    uri: Uri,
    fallbackSizeBytes: Long
): WatermarkPdfInspection? {
    return try {
        runCatching { PDFBoxResourceLoader.init(context.applicationContext) }
        var exactSize = fallbackSizeBytes
        if (exactSize <= 0L) {
            exactSize = runCatching {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    afd.length.takeIf { it > 0L } ?: 0L
                } ?: 0L
            }.getOrDefault(0L)
        }

        val tempFile = File(context.cacheDir, "wm_inspect_${System.currentTimeMillis()}.pdf")
        try {
            val copiedBytes = copyUriToTempWatermarkFile(context, uri, tempFile)
            if (copiedBytes > 0L) {
                exactSize = copiedBytes
            }

            var pageCount: Int
            var pageWidthPt = 595f
            var pageHeightPt = 842f

            PDDocument.load(tempFile).use { doc ->
                pageCount = doc.numberOfPages
                if (pageCount > 0) {
                    val firstPage = doc.getPage(0)
                    val box = firstPage.cropBox ?: firstPage.mediaBox
                    val rotation = ((firstPage.rotation % 360) + 360) % 360
                    if (box != null) {
                        if (rotation == 90 || rotation == 270) {
                            pageWidthPt = box.height
                            pageHeightPt = box.width
                        } else {
                            pageWidthPt = box.width
                            pageHeightPt = box.height
                        }
                    }
                }
            }

            var renderedFirstPage: Bitmap? = null
            if (pageCount > 0) {
                ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount > 0) {
                            renderer.openPage(0).use { page ->
                                val wPt = page.width.coerceAtLeast(1)
                                val hPt = page.height.coerceAtLeast(1)
                                pageWidthPt = wPt.toFloat()
                                pageHeightPt = hPt.toFloat()

                                val maxPreviewSidePx = 1100f
                                val scale = (maxPreviewSidePx / max(wPt, hPt).toFloat())
                                    .coerceIn(1f, 2.5f)
                                val bmpW = (wPt * scale).roundToInt().coerceAtLeast(1)
                                val bmpH = (hPt * scale).roundToInt().coerceAtLeast(1)

                                val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                                val canvas = Canvas(bmp)
                                canvas.drawColor(android.graphics.Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                renderedFirstPage = bmp
                            }
                        }
                    }
                }
            }

            WatermarkPdfInspection(
                pageCount = pageCount,
                exactSizeBytes = exactSize,
                firstPageBitmap = renderedFirstPage,
                firstPageWidthPt = pageWidthPt,
                firstPageHeightPt = pageHeightPt
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    } catch (_: Throwable) {
        null
    }
}

private fun copyUriToTempWatermarkFile(context: Context, uri: Uri, destination: File): Long {
    val input = context.contentResolver.openInputStream(uri)
        ?: throw IOException("تعذر فتح ملف PDF المختار للقراءة.")
    var total = 0L
    input.use { stream ->
        FileOutputStream(destination).use { out ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                out.write(buffer, 0, read)
                total += read
            }
            out.flush()
        }
    }
    return total
}

private data class WatermarkStampBitmapResult(
    val bitmap: Bitmap,
    val widthPt: Float,
    val heightPt: Float
)

/**
 * Renders the Arabic/English watermark text onto an ARGB_8888 Bitmap using android.graphics.Paint
 * (full Arabic shaping, ligatures, diacritics, and RTL support) with the exact requested opacity
 * and rotation angle baked in so LosslessFactory preserves the transparency channel in PDFBox.
 */
private fun buildRotatedWatermarkStampBitmap(
    text: String,
    fontSizePt: Float,
    opacityPercent: Float,
    rotationDegrees: Float,
    colorChoice: WatermarkColorChoice,
    typeface: Typeface
): WatermarkStampBitmapResult {
    // High-DPI scale factor (2.5x points) so the watermark is crisp when zoomed in PDF viewers
    val densityScale = 2.5f
    val alphaInt = ((opacityPercent / 100f) * 255f).roundToInt().coerceIn(25, 255)
    val rgb = colorChoice.rgbInt and 0xFFFFFF
    val argbColor = (alphaInt shl 24) or rgb

    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        this.typeface = typeface
        this.textSize = fontSizePt * densityScale
        this.textAlign = Paint.Align.CENTER
        this.color = argbColor
    }

    val fm = paint.fontMetrics
    val rawTextWidthPx = max(1f, paint.measureText(text))
    val rawTextHeightPx = max(1f, fm.descent - fm.ascent)

    val textBounds = Rect()
    paint.getTextBounds(text, 0, text.length, textBounds)
    val unrotatedW = max(rawTextWidthPx, textBounds.width().toFloat()) + (16f * densityScale)
    val unrotatedH = max(rawTextHeightPx, textBounds.height().toFloat()) + (12f * densityScale)

    val rad = Math.toRadians(rotationDegrees.toDouble())
    val cosA = abs(cos(rad)).toFloat()
    val sinA = abs(sin(rad)).toFloat()

    val rotatedWidthPx = ceil(unrotatedW * cosA + unrotatedH * sinA).toInt().coerceAtLeast(4)
    val rotatedHeightPx = ceil(unrotatedW * sinA + unrotatedH * cosA).toInt().coerceAtLeast(4)

    val bitmap = Bitmap.createBitmap(rotatedWidthPx, rotatedHeightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val baselineOffset = -((fm.ascent + fm.descent) / 2f)

    canvas.save()
    canvas.translate(rotatedWidthPx / 2f, rotatedHeightPx / 2f)
    canvas.rotate(-rotationDegrees)
    canvas.drawText(text, 0f, baselineOffset, paint)
    canvas.restore()

    return WatermarkStampBitmapResult(
        bitmap = bitmap,
        widthPt = rotatedWidthPx / densityScale,
        heightPt = rotatedHeightPx / densityScale
    )
}

private fun applyWatermarkWithPdfBoxToResala(
    context: Context,
    sourceUri: Uri,
    baseFileName: String,
    watermarkText: String,
    fontSizePt: Float,
    opacityPercent: Float,
    rotationDegrees: Float,
    position: WatermarkPositionOption,
    colorChoice: WatermarkColorChoice,
    typeface: Typeface,
    onProgress: (Float, String) -> Unit
): Result<SavedMergedPdfOutcome> {
    val tempDir = File(context.cacheDir, "pdf_tools_temp").apply { mkdirs() }
    val tempInputFile = File(tempDir, "watermark_in_${System.currentTimeMillis()}.pdf")
    val tempOutputFile = File(tempDir, "watermark_out_${System.currentTimeMillis()}.pdf")

    return try {
        runCatching { PDFBoxResourceLoader.init(context.applicationContext) }

        onProgress(0.08f, "جاري نسخ الملف للمعالجة...")
        val copiedBytes = copyUriToTempWatermarkFile(context, sourceUri, tempInputFile)
        if (copiedBytes <= 0L) {
            return Result.failure(IOException("ملف PDF المختار فارغ أو غير قابل للقراءة."))
        }

        onProgress(0.16f, "جاري إنشاء صورة العلامة المائية...")
        val stamp = buildRotatedWatermarkStampBitmap(
            text = watermarkText,
            fontSizePt = fontSizePt,
            opacityPercent = opacityPercent,
            rotationDegrees = rotationDegrees,
            colorChoice = colorChoice,
            typeface = typeface
        )

        try {
            PDDocument.load(tempInputFile).use { doc ->
                val totalPages = doc.numberOfPages
                if (totalPages <= 0) {
                    return Result.failure(IOException("لا يحتوي ملف PDF على أي صفحات."))
                }

                // Convert ARGB_8888 Bitmap (with baked alpha & rotation) once via LosslessFactory
                val pdWatermarkImage = LosslessFactory.createFromImage(doc, stamp.bitmap)

                for (pageIndex in 0 until totalPages) {
                    val page = doc.getPage(pageIndex)
                    val box = page.cropBox ?: page.mediaBox
                    val boxLowerLeftX = box?.lowerLeftX ?: 0f
                    val boxLowerLeftY = box?.lowerLeftY ?: 0f
                    val pageW = (box?.width ?: 595f).coerceAtLeast(1f)
                    val pageH = (box?.height ?: 842f).coerceAtLeast(1f)

                    // Scale stamp proportionally if page width differs from standard 595pt
                    val pageScale = (pageW / 595f).coerceIn(0.4f, 3.0f)
                    val drawWidthPt = (stamp.widthPt * pageScale).coerceAtMost(pageW * 0.94f)
                    val scaleRatio = drawWidthPt / max(1f, stamp.widthPt)
                    val drawHeightPt = stamp.heightPt * scaleRatio

                    val halfW = drawWidthPt / 2f
                    val halfH = drawHeightPt / 2f
                    val marginPt = 16f * pageScale

                    // Compute center in top-down coordinates to match preview, then convert to PDF bottom-up Y
                    val topDownCenter = computeWatermarkCenterInTopDown(
                        containerWidth = pageW,
                        containerHeight = pageH,
                        halfStampW = halfW,
                        halfStampH = halfH,
                        margin = marginPt,
                        position = position
                    )

                    val pdfX = boxLowerLeftX + (topDownCenter.centerX - halfW)
                    val pdfCenterYFromBottom = pageH - topDownCenter.centerY
                    val pdfY = boxLowerLeftY + (pdfCenterYFromBottom - halfH)

                    PDPageContentStream(
                        doc,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    ).use { contentStream ->
                        contentStream.drawImage(
                            pdWatermarkImage,
                            pdfX,
                            pdfY,
                            drawWidthPt,
                            drawHeightPt
                        )
                    }

                    val fraction = (pageIndex + 1).toFloat() / max(1, totalPages).toFloat()
                    onProgress(
                        0.20f + (fraction * 0.68f),
                        "جاري تطبيق العلامة المائية على الصفحة ${pageIndex + 1} من $totalPages..."
                    )
                }

                onProgress(0.92f, "جاري حفظ الملف في مجلد رسالة...")
                doc.save(tempOutputFile)
            }
        } finally {
            stamp.bitmap.recycle()
        }

        if (!tempOutputFile.exists() || tempOutputFile.length() <= 0L) {
            return Result.failure(IOException("تعذر إنشاء ملف PDF بعد إضافة العلامة المائية."))
        }

        val desiredFileName = buildResalaToolFileName("علامة-مائية", ".pdf")
        val savedOutcome = savePdfFileToResalaFolder(
            context = context,
            sourceFile = tempOutputFile,
            desiredFileName = desiredFileName
        ).getOrElse { throw it }

        onProgress(1f, "اكتملت العملية بنجاح")
        Result.success(savedOutcome)
    } catch (t: Throwable) {
        Result.failure(
            IOException(
                "حدث خطأ أثناء معالجة ملف PDF. تأكد من أن الملف سليم وغير محمي بكلمة مرور.",
                t
            )
        )
    } finally {
        runCatching { tempInputFile.delete() }
        runCatching { tempOutputFile.delete() }
    }
}
