package com.example.studytools.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.download.engine.StorageHelper
import com.example.ui.theme.AlexandriaFontFamily
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

enum class PdfCompressLevel(
    val titleAr: String,
    val effectDescriptionAr: String,
    val jpegQuality: Float,
    val maxDimensionPx: Int,
    val minSideToReencodePx: Int
) {
    LOW(
        titleAr = "منخفض",
        effectDescriptionAr = "جودة صور عالية (78%) • تقليل حجم تقريبي 15% – 30%",
        jpegQuality = 0.78f,
        maxDimensionPx = 1800,
        minSideToReencodePx = 600
    ),
    MEDIUM(
        titleAr = "متوسط",
        effectDescriptionAr = "جودة صور متوازنة (55%) • تقليل حجم تقريبي 35% – 55%",
        jpegQuality = 0.55f,
        maxDimensionPx = 1300,
        minSideToReencodePx = 220
    ),
    HIGH(
        titleAr = "عالي",
        effectDescriptionAr = "جودة صور اقتصادية (35%) • تقليل حجم تقريبي 55% – 75%",
        jpegQuality = 0.35f,
        maxDimensionPx = 920,
        minSideToReencodePx = 140
    )
}

sealed interface PdfCompressOutcome {
    data class Saved(
        val savedFile: SavedMergedPdfOutcome,
        val originalSizeBytes: Long,
        val compressedSizeBytes: Long,
        val savedPercent: Double
    ) : PdfCompressOutcome

    data class NoSavings(
        val originalSizeBytes: Long,
        val attemptedSizeBytes: Long
    ) : PdfCompressOutcome
}

private data class PdfInspectionInfo(
    val pageCount: Int,
    val exactSizeBytes: Long
)

@Composable
internal fun CompressPdfToolScreen(
    tool: FileToolItem,
    palette: FileToolsPalette,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var savedUriString by rememberSaveable(tool.id) {
        mutableStateOf(FileToolsSelectionStore.getUriStrings(tool.id).firstOrNull())
    }
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var selectedFileName by remember { mutableStateOf("") }
    var selectedFileSize by remember { mutableLongStateOf(0L) }
    var totalPages by remember { mutableIntStateOf(0) }
    var isReadingPdf by remember { mutableStateOf(false) }

    var selectedLevel by rememberSaveable { mutableStateOf(PdfCompressLevel.MEDIUM) }
    var isCompressing by remember { mutableStateOf(false) }
    var compressProgress by remember { mutableFloatStateOf(0f) }
    var compressStageText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var compressOutcome by remember { mutableStateOf<PdfCompressOutcome?>(null) }

    fun loadSelectedCompressPdfUri(uri: Uri) {
        val (name, metaSize) = resolveUriMetadata(context, uri)
        selectedUri = uri
        selectedFileName = name
        selectedFileSize = metaSize
        totalPages = 0
        errorMessage = null
        compressOutcome = null
        coroutineScope.launch {
            isReadingPdf = true
            val info = withContext(Dispatchers.IO) { inspectPdfUri(context, uri, metaSize) }
            isReadingPdf = false
            if (info != null && info.pageCount > 0) {
                totalPages = info.pageCount
                if (info.exactSizeBytes > 0L) {
                    selectedFileSize = info.exactSizeBytes
                }
            } else {
                totalPages = 0
                errorMessage = "تعذر قراءة ملف PDF المختار. تأكد أنه صالح وغير محمي بكلمة مرور."
            }
        }
    }

    LaunchedEffect(tool.id) {
        val initialUriStr = savedUriString ?: FileToolsSelectionStore.getUriStrings(tool.id).firstOrNull()
        if (!initialUriStr.isNullOrBlank() && selectedUri == null) {
            runCatching { Uri.parse(initialUriStr) }.getOrNull()?.let { restoredUri ->
                loadSelectedCompressPdfUri(restoredUri)
            }
        }
    }

    val pickPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            savedUriString = FileToolsSelectionStore.replaceSingleUri(context, tool.id, uri).firstOrNull()
            loadSelectedCompressPdfUri(uri)
        }
    }

    val isExecuteEnabled = selectedUri != null &&
        totalPages > 0 &&
        !isReadingPdf &&
        !isCompressing

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    LaunchedEffect(isCompressing, compressOutcome, errorMessage) {
        if (isCompressing || compressOutcome != null || errorMessage != null) {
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
                    enabled = !isCompressing,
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
                        if (isCompressing || totalPages <= 0) return@Button
                        val baseName = sanitizePdfBaseName(selectedFileName)
                        val level = selectedLevel
                        coroutineScope.launch {
                            isCompressing = true
                            compressProgress = 0.05f
                            compressStageText = "جاري تجهيز الملف..."
                            errorMessage = null
                            compressOutcome = null

                            val result = withContext(Dispatchers.IO) {
                                compressPdfWithPdfBox(
                                    context = context,
                                    sourceUri = sourceUri,
                                    baseFileName = baseName,
                                    level = level,
                                    onProgress = { progress, stage ->
                                        coroutineScope.launch(Dispatchers.Main) {
                                            compressProgress = progress
                                            compressStageText = stage
                                        }
                                    }
                                )
                            }

                            isCompressing = false
                            result.onSuccess { outcome ->
                                compressOutcome = outcome
                                when (outcome) {
                                    is PdfCompressOutcome.Saved -> {
                                        Toast.makeText(
                                            context,
                                            "تم الحفظ في ${outcome.savedFile.displayPath}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    is PdfCompressOutcome.NoSavings -> {
                                        Toast.makeText(
                                            context,
                                            "الملف مضغوط بالفعل ولا يحتاج إلى ضغط إضافي",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }.onFailure { err ->
                                android.util.Log.e("PdfCompressTool", "Compression failed", err)
                                errorMessage = err.localizedMessage
                                    ?: "تعذر ضغط ملف PDF. تأكد من أن الملف غير مشفر وصالح للقراءة."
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
                    if (isCompressing) {
                        CircularProgressIndicator(
                            color = palette.primaryBlue,
                            strokeWidth = 2.4.dp,
                            modifier = Modifier.size(20.dp)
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
                // Result Card at top so it is always immediately visible in viewport
                compressOutcome?.let { outcome ->
                    item(key = "compress_result_card") {
                        when (outcome) {
                            is PdfCompressOutcome.Saved -> {
                                val savedBytes = (outcome.originalSizeBytes - outcome.compressedSizeBytes)
                                    .coerceAtLeast(0L)
                                val percentFormatted = String.format(Locale.US, "%.1f", outcome.savedPercent)

                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = palette.cardSurface,
                                    shadowElevation = 1.dp,
                                    border = BorderStroke(1.dp, palette.primaryBlue.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("compress_pdf_success_card")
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
                                                    contentDescription = "نجاح الضغط",
                                                    tint = Color(0xFF16A34A),
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "تم ضغط الملف وحفظه بنجاح",
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.5.sp,
                                                    color = palette.textPrimary
                                                )
                                                Text(
                                                    text = outcome.savedFile.displayPath,
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontSize = 12.sp,
                                                    color = palette.textSecondary
                                                )
                                            }
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = palette.chipSurface,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                CompressStatColumn(
                                                    label = "قبل الضغط",
                                                    value = StorageHelper.formatBytes(outcome.originalSizeBytes),
                                                    valueColor = palette.textPrimary,
                                                    labelColor = palette.textSecondary,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                CompressStatColumn(
                                                    label = "بعد الضغط",
                                                    value = StorageHelper.formatBytes(outcome.compressedSizeBytes),
                                                    valueColor = palette.primaryBlue,
                                                    labelColor = palette.textSecondary,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                CompressStatColumn(
                                                    label = "تم توفير",
                                                    value = "$percentFormatted%",
                                                    valueColor = Color(0xFF16A34A),
                                                    labelColor = palette.textSecondary,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }

                                        Text(
                                            text = "المساحة المُوفَّرة: ${StorageHelper.formatBytes(savedBytes)}",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 12.sp,
                                            color = palette.textSecondary
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = { openPdfUri(context, outcome.savedFile.openUri) },
                                                shape = RoundedCornerShape(16.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = palette.primaryBlue,
                                                    contentColor = Color.White
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("compress_pdf_open_result_button")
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
                                                        firstFileUri = outcome.savedFile.openUri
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
                                                    .testTag("compress_pdf_open_folder_button")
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

                            is PdfCompressOutcome.NoSavings -> {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = palette.cardSurface,
                                    shadowElevation = 1.dp,
                                    border = BorderStroke(1.2.dp, palette.primaryBlue.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("compress_pdf_no_savings_card")
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(palette.primaryBlue.copy(alpha = 0.12f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Info,
                                                    contentDescription = "الملف مضغوط بالفعل",
                                                    tint = palette.primaryBlue,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = "الملف مضغوط بالفعل",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = palette.textPrimary
                                            )
                                        }

                                        Text(
                                            text = "هذا الملف مضغوط بأقصى درجة ممكنة (${StorageHelper.formatBytes(outcome.originalSizeBytes)}) ولا يمكن تقليل حجمه بشكل ملحوظ دون التأثير على سلامة المحتوى.",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 12.5.sp,
                                            lineHeight = 20.sp,
                                            color = palette.textSecondary
                                        )

                                        if (selectedLevel != PdfCompressLevel.HIGH) {
                                            Text(
                                                text = "يمكنك تجربة مستوى «ضغط عالي» إذا كان الملف يحتوي على صور كبيرة.",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 12.sp,
                                                color = palette.primaryBlue
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Runtime error banner at top
                errorMessage?.let { err ->
                    item(key = "compress_error") {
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

                // Background compression progress indicator at top
                if (isCompressing) {
                    item(key = "compress_progress_card") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.cardSurface,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("compress_pdf_progress_card")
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
                                        text = compressStageText.ifBlank { "جاري ضغط ملف PDF..." },
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = palette.textPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${(compressProgress * 100).roundToInt()}%",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = palette.primaryBlue
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { compressProgress.coerceIn(0f, 1f) },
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
                item(key = "compress_hero") {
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

                // Selected File Info Card (size & page count)
                if (selectedUri != null) {
                    item(key = "compress_selected_file") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("compress_pdf_selected_file_card")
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
                                        StorageHelper.formatBytes(selectedFileSize)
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

                // Compression level selection card
                if (selectedUri != null && totalPages > 0) {
                    item(key = "compress_level_selector") {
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
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "مستوى الضغط",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    color = palette.textPrimary
                                )

                                PdfCompressLevel.entries.forEach { level ->
                                    val isSelected = selectedLevel == level
                                    Surface(
                                        onClick = {
                                            if (!isCompressing) {
                                                selectedLevel = level
                                                compressOutcome = null
                                                errorMessage = null
                                            }
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isSelected) {
                                            palette.primaryBlue.copy(alpha = 0.08f)
                                        } else {
                                            palette.chipSurface
                                        },
                                        border = BorderStroke(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) palette.primaryBlue else palette.borderSubtle
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("compress_level_${level.name.lowercase()}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = {
                                                    if (!isCompressing) {
                                                        selectedLevel = level
                                                        compressOutcome = null
                                                        errorMessage = null
                                                    }
                                                },
                                                colors = RadioButtonDefaults.colors(
                                                    selectedColor = palette.primaryBlue
                                                )
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = level.titleAr,
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp,
                                                    color = if (isSelected) palette.primaryBlue else palette.textPrimary
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = level.effectDescriptionAr,
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Normal,
                                                    fontSize = 12.sp,
                                                    lineHeight = 18.sp,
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

@Composable
private fun CompressStatColumn(
    label: String,
    value: String,
    valueColor: Color,
    labelColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            fontFamily = AlexandriaFontFamily,
            fontSize = 11.5.sp,
            color = labelColor
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            fontFamily = AlexandriaFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 13.5.sp,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun inspectPdfUri(
    context: Context,
    uri: Uri,
    fallbackSizeBytes: Long
): PdfInspectionInfo? {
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
        val tempFile = File(context.cacheDir, "inspect_${System.currentTimeMillis()}.pdf")
        try {
            val copiedBytes = copyUriToTempFile(context, uri, tempFile)
            if (copiedBytes > 0L) {
                exactSize = copiedBytes
            }
            val pageCount = PDDocument.load(tempFile).use { doc -> doc.numberOfPages }
            PdfInspectionInfo(pageCount = pageCount, exactSizeBytes = exactSize)
        } finally {
            runCatching { tempFile.delete() }
        }
    } catch (_: Throwable) {
        null
    }
}

private fun copyUriToTempFile(context: Context, uri: Uri, destination: File): Long {
    val input = context.contentResolver.openInputStream(uri)
        ?: throw IOException("تعذر فتح ملف PDF للقراءة.")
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

private fun compressPdfWithPdfBox(
    context: Context,
    sourceUri: Uri,
    baseFileName: String,
    level: PdfCompressLevel,
    onProgress: (Float, String) -> Unit
): Result<PdfCompressOutcome> {
    val tempDir = File(context.cacheDir, "pdf_tools_temp").apply { mkdirs() }
    val tempInputFile = File(tempDir, "compress_in_${System.currentTimeMillis()}.pdf")
    val tempOutputFile = File(tempDir, "compress_out_${System.currentTimeMillis()}.pdf")

    return try {
        runCatching { PDFBoxResourceLoader.init(context.applicationContext) }

        onProgress(0.08f, "جاري نسخ الملف للمعالجة...")
        val originalSizeBytes = copyUriToTempFile(context, sourceUri, tempInputFile)
        if (originalSizeBytes <= 0L) {
            return Result.failure(IOException("ملف PDF فارغ أو غير قابل للقراءة."))
        }

        PDDocument.load(tempInputFile).use { doc ->
            val totalPages = doc.numberOfPages
            if (totalPages <= 0) {
                return Result.failure(IOException("لا يحتوي ملف PDF على أي صفحات."))
            }

            // 1. تنظيف الميتاداتا والبيانات الزائدة على مستوى المستند
            onProgress(0.14f, "جاري تنظيف الميتاداتا...")
            stripDocumentMetadata(doc)

            val processedCosObjects = HashSet<COSBase>()

            // 2. معالجة كل صفحة: إزالة الموارد غير المستخدمة + إعادة ترميز الصور
            for (pageIndex in 0 until totalPages) {
                val page = doc.pages.get(pageIndex)

                // إزالة مصغرات الصفحة والبيانات الخاصة بالتطبيقات غير الضرورية
                page.cosObject.removeItem(COSName.THUMB)
                page.cosObject.removeItem(COSName.PIECE_INFO)

                val resources = page.resources
                if (resources != null) {
                    // إزالة الموارد غير المستخدمة في محتوى الصفحة
                    pruneUnusedXObjectsOnPage(page, resources)

                    // إعادة ترميز الصور بجودة أقل حسب المستوى
                    reencodeImagesInResources(
                        doc = doc,
                        resources = resources,
                        level = level,
                        processedCosObjects = processedCosObjects,
                        depth = 0
                    )
                }

                val pageFraction = (pageIndex + 1).toFloat() / max(1, totalPages).toFloat()
                onProgress(
                    0.15f + (pageFraction * 0.72f),
                    "جاري ضغط الصفحة ${pageIndex + 1} من $totalPages..."
                )
            }

            // 3. حفظ كامل غير تزايدي لجمع القمامة من الكائنات غير المشار إليها داخل PDF
            onProgress(0.90f, "جاري حفظ الملف المضغوط...")
            doc.save(tempOutputFile)
        }

        val compressedSizeBytes = tempOutputFile.length()
        onProgress(0.96f, "جاري مقارنة الحجم...")

        val bytesSaved = originalSizeBytes - compressedSizeBytes
        val savedPercent = if (originalSizeBytes > 0L && compressedSizeBytes > 0L) {
            (bytesSaved.toDouble() * 100.0) / originalSizeBytes.toDouble()
        } else {
            0.0
        }

        // If size reduction is negligible (< 1% or < 512 bytes), report that the file is already compressed
        if (compressedSizeBytes <= 0L || bytesSaved < 512L || savedPercent < 1.0) {
            onProgress(1f, "الملف مضغوط بالفعل")
            return Result.success(
                PdfCompressOutcome.NoSavings(
                    originalSizeBytes = originalSizeBytes,
                    attemptedSizeBytes = if (compressedSizeBytes > 0L) compressedSizeBytes else originalSizeBytes
                )
            )
        }

        val desiredFileName = buildResalaToolFileName("ضغط", ".pdf")
        val savedOutcome = savePdfFileToResalaFolder(
            context = context,
            sourceFile = tempOutputFile,
            desiredFileName = desiredFileName
        ).getOrElse { throw it }

        onProgress(1f, "اكتمل الضغط")
        Result.success(
            PdfCompressOutcome.Saved(
                savedFile = savedOutcome,
                originalSizeBytes = originalSizeBytes,
                compressedSizeBytes = compressedSizeBytes,
                savedPercent = savedPercent
            )
        )
    } catch (t: Throwable) {
        Result.failure(t)
    } finally {
        runCatching { tempInputFile.delete() }
        runCatching { tempOutputFile.delete() }
    }
}

private fun stripDocumentMetadata(doc: PDDocument) {
    runCatching {
        doc.documentCatalog.metadata = null
        doc.documentCatalog.cosObject.removeItem(COSName.METADATA)
        doc.documentCatalog.cosObject.removeItem(COSName.PIECE_INFO)
    }
    runCatching {
        val emptyInfo = PDDocumentInformation()
        doc.documentInformation = emptyInfo
    }
}

private fun pruneUnusedXObjectsOnPage(
    page: com.tom_roush.pdfbox.pdmodel.PDPage,
    resources: PDResources
) {
    try {
        val xObjectDict = resources.cosObject.getCOSDictionary(COSName.XOBJECT) ?: return
        val xObjectNames = resources.xObjectNames?.toList().orEmpty()
        if (xObjectNames.isEmpty()) return

        // اجمع النص الخام لمجرى محتوى الصفحة لمعرفة أسماء الموارد المشار إليها فعلياً
        val contentBuilder = StringBuilder()
        var readSucceeded = false
        val streams = page.contentStreams
        while (streams.hasNext()) {
            val cs = streams.next()
            cs.createInputStream().use { ins ->
                val bytes = ins.readBytes()
                contentBuilder.append(String(bytes, Charsets.ISO_8859_1)).append('\n')
                readSucceeded = true
            }
        }
        if (!readSucceeded || contentBuilder.isEmpty()) return

        // لا نحذف الموارد التي قد تُستخدم داخل أي Form XObject متداخل أو Annotation
        for (name in xObjectNames) {
            val xObj = runCatching { resources.getXObject(name) }.getOrNull()
            if (xObj is PDFormXObject) {
                runCatching {
                    xObj.contents.use { ins ->
                        contentBuilder.append(String(ins.readBytes(), Charsets.ISO_8859_1)).append('\n')
                    }
                }
            }
        }

        val combinedContent = contentBuilder.toString()
        val referencedNames = HashSet<String>()
        val nameRegex = Regex("/([A-Za-z0-9_\\-.+]+)")
        nameRegex.findAll(combinedContent).forEach { match ->
            referencedNames.add(match.groupValues[1])
        }

        if (referencedNames.isEmpty()) return

        val toRemove = xObjectNames.filter { cosName ->
            cosName.name !in referencedNames
        }
        for (unusedName in toRemove) {
            xObjectDict.removeItem(unusedName)
        }
    } catch (_: Throwable) {
        // الحفاظ على الصفحة سليمة في حال تعذر فحص المحتوى
    }
}

private fun reencodeImagesInResources(
    doc: PDDocument,
    resources: PDResources,
    level: PdfCompressLevel,
    processedCosObjects: MutableSet<COSBase>,
    depth: Int
) {
    if (depth > 4) return
    val xNames = resources.xObjectNames?.toList().orEmpty()
    for (name in xNames) {
        val xObj = runCatching { resources.getXObject(name) }.getOrNull() ?: continue
        val cosObj = xObj.cosObject

        if (xObj is PDFormXObject) {
            val nestedResources = xObj.resources
            if (nestedResources != null && processedCosObjects.add(cosObj)) {
                reencodeImagesInResources(
                    doc = doc,
                    resources = nestedResources,
                    level = level,
                    processedCosObjects = processedCosObjects,
                    depth = depth + 1
                )
            }
            continue
        }

        if (xObj is PDImageXObject && !xObj.isStencil && xObj.softMask == null) {
            if (!processedCosObjects.add(cosObj)) continue
            try {
                val originalImageStreamLen = xObj.cosObject.length
                val srcBmp = xObj.image ?: continue
                try {
                    val maxSide = max(srcBmp.width, srcBmp.height)
                    val shouldProcess = maxSide >= level.minSideToReencodePx ||
                        originalImageStreamLen > 45_000L
                    if (!shouldProcess) continue

                    val scale = if (maxSide > level.maxDimensionPx) {
                        level.maxDimensionPx.toFloat() / maxSide.toFloat()
                    } else {
                        1f
                    }
                    val targetW = max(1, (srcBmp.width * scale).roundToInt())
                    val targetH = max(1, (srcBmp.height * scale).roundToInt())

                    val scaled = if (scale < 0.99f) {
                        Bitmap.createScaledBitmap(srcBmp, targetW, targetH, true)
                    } else {
                        srcBmp
                    }

                    val flatRgb = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.RGB_565)
                    try {
                        val canvas = Canvas(flatRgb)
                        canvas.drawColor(AndroidColor.WHITE)
                        canvas.drawBitmap(scaled, 0f, 0f, null)

                        val jpegObj = JPEGFactory.createFromImage(doc, flatRgb, level.jpegQuality)
                        val newStreamLen = jpegObj.cosObject.length

                        // استبدل الصورة فقط إذا كانت النسخة المعاد ترميزها أصغر فعلياً
                        if (newStreamLen in 1 until originalImageStreamLen || originalImageStreamLen <= 0L) {
                            resources.put(name, jpegObj)
                            processedCosObjects.add(jpegObj.cosObject)
                        }
                    } finally {
                        flatRgb.recycle()
                        if (scaled !== srcBmp) scaled.recycle()
                    }
                } finally {
                    srcBmp.recycle()
                }
            } catch (_: OutOfMemoryError) {
                System.gc()
            } catch (_: Throwable) {
            }
        }
    }
}
