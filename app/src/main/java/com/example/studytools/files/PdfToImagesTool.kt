package com.example.studytools.files

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.studytools.files.FileStorage
import com.example.ui.theme.AlexandriaFontFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt
import com.hawas.study.dofaati.data.CloudErrorMessages
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

enum class PdfToImagesRangeMode(
    val titleAr: String,
    val subtitleAr: String
) {
    ALL_PAGES(
        titleAr = "كل الصفحات",
        subtitleAr = "تحويل جميع صفحات الملف المختار بالكامل"
    ),
    CUSTOM_RANGE(
        titleAr = "من صفحة إلى صفحة",
        subtitleAr = "تحديد صفحة البداية وصفحة النهاية للتحويل"
    )
}

enum class PdfToImagesFormatOption(
    val labelAr: String,
    val subtitleAr: String,
    val extension: String,
    val mimeType: String,
    val compressFormat: Bitmap.CompressFormat,
    val quality: Int
) {
    JPEG(
        labelAr = "JPEG",
        subtitleAr = "حجم أصغر ومثالي للمشاركة السريعة",
        extension = ".jpg",
        mimeType = "image/jpeg",
        compressFormat = Bitmap.CompressFormat.JPEG,
        quality = 92
    ),
    PNG(
        labelAr = "PNG",
        subtitleAr = "دقة بدون فقدان ووضوح حاد للنصوص",
        extension = ".png",
        mimeType = "image/png",
        compressFormat = Bitmap.CompressFormat.PNG,
        quality = 100
    )
}

enum class PdfToImagesDpiOption(
    val dpi: Int,
    val labelAr: String,
    val subtitleAr: String
) {
    DPI_72(
        dpi = 72,
        labelAr = "72 DPI",
        subtitleAr = "حجم خفيف وسرعة عالية"
    ),
    DPI_150(
        dpi = 150,
        labelAr = "150 DPI",
        subtitleAr = "توازن ممتاز بين الوضوح والحجم"
    ),
    DPI_200(
        dpi = 200,
        labelAr = "200 DPI",
        subtitleAr = "جودة عالية للتفاصيل الدقيقة"
    )
}

private data class PdfToImagesInspectionResult(
    val pageCount: Int,
    val exactSizeBytes: Long,
    val firstPagePreview: Bitmap?
)

internal data class SavedRenderedImageItem(
    val pageNumber: Int,
    val fileName: String,
    val displayPath: String,
    val openUri: Uri,
    val mimeType: String,
    val sizeBytes: Long,
    val thumbnail: Bitmap?
)

internal data class PdfToImagesConversionOutcome(
    val savedImages: List<SavedRenderedImageItem>,
    val folderDisplayPath: String,
    val formatOption: PdfToImagesFormatOption,
    val dpiOption: PdfToImagesDpiOption
)

private class PdfInspectionException(message: String, cause: Throwable? = null) : IOException(message, cause)

@Composable
internal fun PdfToImagesToolScreen(
    tool: FileToolItem,
    palette: FileToolsPalette,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var savedUriString by rememberSaveable(tool.id) {
        mutableStateOf(FileToolsSelectionStore.getUriStrings(tool.id).firstOrNull())
    }
    var selectedUri by remember(tool.id) {
        mutableStateOf(
            savedUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
        )
    }
    var selectedFileName by rememberSaveable(tool.id) { mutableStateOf("") }
    var selectedFileSize by rememberSaveable(tool.id) { mutableLongStateOf(0L) }
    var totalPages by rememberSaveable(tool.id) { mutableIntStateOf(0) }
    var firstPagePreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isInspectingFile by remember { mutableStateOf(false) }

    // Pre-conversion options (Default: ALL_PAGES, JPEG, 150 DPI)
    var rangeModeName by rememberSaveable(tool.id) {
        mutableStateOf(PdfToImagesRangeMode.ALL_PAGES.name)
    }
    val rangeMode = remember(rangeModeName) {
        runCatching { PdfToImagesRangeMode.valueOf(rangeModeName) }
            .getOrDefault(PdfToImagesRangeMode.ALL_PAGES)
    }

    var fromPageInput by rememberSaveable(tool.id) { mutableStateOf("1") }
    var toPageInput by rememberSaveable(tool.id) { mutableStateOf("1") }

    var formatOptionName by rememberSaveable(tool.id) {
        mutableStateOf(PdfToImagesFormatOption.JPEG.name)
    }
    val formatOption = remember(formatOptionName) {
        runCatching { PdfToImagesFormatOption.valueOf(formatOptionName) }
            .getOrDefault(PdfToImagesFormatOption.JPEG)
    }

    var dpiOptionName by rememberSaveable(tool.id) {
        mutableStateOf(PdfToImagesDpiOption.DPI_150.name)
    }
    val dpiOption = remember(dpiOptionName) {
        runCatching { PdfToImagesDpiOption.valueOf(dpiOptionName) }
            .getOrDefault(PdfToImagesDpiOption.DPI_150)
    }

    // Execution & Progress state
    var isConverting by remember { mutableStateOf(false) }
    var currentConvertingPage by remember { mutableIntStateOf(0) }
    var totalPagesToConvert by remember { mutableIntStateOf(0) }
    var progressFraction by remember { mutableFloatStateOf(0f) }
    var conversionJob by remember { mutableStateOf<Job?>(null) }

    var errorMessage by remember { mutableStateOf<String?>(null) }
    var conversionOutcome by remember { mutableStateOf<PdfToImagesConversionOutcome?>(null) }

    fun loadAndInspectPdf(uri: Uri, resetRangeBounds: Boolean) {
        selectedUri = uri
        val (name, rawSize) = resolveUriMetadata(context, uri)
        selectedFileName = name
        selectedFileSize = rawSize
        errorMessage = null
        conversionOutcome = null
        isInspectingFile = true

        coroutineScope.launch {
            val inspectionResult = withContext(Dispatchers.IO) {
                inspectPdfForImageConversion(context, uri, rawSize)
            }
            isInspectingFile = false
            inspectionResult.onSuccess { inspection ->
                totalPages = inspection.pageCount
                if (inspection.exactSizeBytes > 0L) {
                    selectedFileSize = inspection.exactSizeBytes
                }
                firstPagePreviewBitmap = inspection.firstPagePreview
                if (resetRangeBounds || toPageInput.isBlank()) {
                    fromPageInput = "1"
                    toPageInput = inspection.pageCount.coerceAtLeast(1).toString()
                } else {
                    val parsedTo = normalizeArabicDigitsToWestern(toPageInput).toIntOrNull()
                    if (parsedTo == null || parsedTo > inspection.pageCount || parsedTo < 1) {
                        toPageInput = inspection.pageCount.coerceAtLeast(1).toString()
                    }
                }
            }.onFailure { err ->
                totalPages = 0
                firstPagePreviewBitmap = null
                errorMessage = CloudErrorMessages.forLocalFile(err, "الملف المختار تالف أو ليس ملف PDF صالحًا.")
            }
        }
    }

    LaunchedEffect(tool.id, savedUriString) {
        val currentSaved = savedUriString ?: FileToolsSelectionStore.getUriStrings(tool.id).firstOrNull()
        if (!currentSaved.isNullOrBlank() && (selectedUri == null || (totalPages == 0 && !isInspectingFile && errorMessage == null))) {
            val parsed = runCatching { Uri.parse(currentSaved) }.getOrNull()
            if (parsed != null) {
                loadAndInspectPdf(parsed, resetRangeBounds = false)
            }
        }
    }

    val pickPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            savedUriString = FileToolsSelectionStore.replaceSingleUri(context, tool.id, uri).firstOrNull()
            loadAndInspectPdf(uri, resetRangeBounds = true)
        }
    }

    // Live validation for page range
    val rangeValidation: Pair<IntRange?, String?> = remember(
        selectedUri,
        totalPages,
        rangeMode,
        fromPageInput,
        toPageInput
    ) {
        if (selectedUri == null || totalPages <= 0) {
            null to null
        } else {
            when (rangeMode) {
                PdfToImagesRangeMode.ALL_PAGES -> (1..totalPages) to null
                PdfToImagesRangeMode.CUSTOM_RANGE -> validateCustomPageRange(
                    rawFrom = fromPageInput,
                    rawTo = toPageInput,
                    totalPages = totalPages
                )
            }
        }
    }

    val validPageRange = rangeValidation.first
    val rangeValidationError = rangeValidation.second

    val isExecuteEnabled = selectedUri != null &&
        totalPages > 0 &&
        !isInspectingFile &&
        !isConverting &&
        validPageRange != null &&
        rangeValidationError == null
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    LaunchedEffect(isConverting, conversionOutcome, errorMessage) {
        if (isConverting || conversionOutcome != null || errorMessage != null) {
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
                    OutlinedButton(
                        onClick = {
                            pickPdfLauncher.launch(arrayOf("application/pdf"))
                        },
                        enabled = !isConverting && !isInspectingFile,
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
                            val range = validPageRange ?: return@Button
                            if (isConverting) return@Button

                            val baseName = sanitizePdfBaseName(selectedFileName)
                            val chosenFormat = formatOption
                            val chosenDpi = dpiOption

                            conversionJob = coroutineScope.launch {
                                isConverting = true
                                errorMessage = null
                                conversionOutcome = null
                                val count = range.last - range.first + 1
                                totalPagesToConvert = count
                                currentConvertingPage = 1
                                progressFraction = 0.02f

                                val result = withContext(Dispatchers.IO) {
                                    convertPdfPagesToImagesInResala(
                                        context = context,
                                        sourceUri = sourceUri,
                                        baseFileName = baseName,
                                        pageRange = range,
                                        formatOption = chosenFormat,
                                        dpiOption = chosenDpi,
                                        onPageProgress = { currentIdx, totalCount ->
                                            coroutineScope.launch(Dispatchers.Main) {
                                                currentConvertingPage = currentIdx
                                                totalPagesToConvert = totalCount
                                                progressFraction = currentIdx.toFloat() / max(1, totalCount).toFloat()
                                            }
                                        }
                                    )
                                }

                                isConverting = false
                                conversionJob = null

                                result.onSuccess { outcome ->
                                    conversionOutcome = outcome
                                    Toast.makeText(
                                        context,
                                        "تم حفظ ${outcome.savedImages.size} صورة في ${outcome.folderDisplayPath}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }.onFailure { err ->
                                    if (err !is CancellationException) {
                                        android.util.Log.e("PdfToImagesTool", "Conversion failed", err)
                                        errorMessage = CloudErrorMessages.forLocalFile(err, "فشل تصيير صفحات ملف PDF إلى صور.")
                                    }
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
                        if (isConverting) {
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
                    onNavigateBack = {
                        if (isConverting) {
                            conversionJob?.cancel()
                            isConverting = false
                        }
                        onNavigateBack()
                    }
                )

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    // Success Outcome Card at top so it is always immediately visible in viewport
                    conversionOutcome?.let { outcome ->
                        item(key = "pdf_to_images_success_card_item") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = palette.cardSurface,
                                border = BorderStroke(1.5.dp, Color(0xFF16A34A).copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pdf_to_images_success_card")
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
                                                text = "تم حفظ ${outcome.savedImages.size} صورة بنجاح",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.5.sp,
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = outcome.savedImages.firstOrNull()?.fileName ?: "Download/${FileStorage.APP_FOLDER_NAME}",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.sp,
                                                color = palette.primaryBlue
                                            )
                                            Text(
                                                text = "المسار: ${outcome.folderDisplayPath}",
                                                fontFamily = AlexandriaFontFamily,
                                                fontSize = 12.sp,
                                                color = palette.textSecondary
                                            )
                                            Text(
                                                text = "الصيغة والدقة: ${outcome.formatOption.labelAr} • ${outcome.dpiOption.labelAr}",
                                                fontFamily = AlexandriaFontFamily,
                                                fontSize = 11.5.sp,
                                                color = palette.textSecondary
                                            )
                                        }
                                    }

                                    if (outcome.savedImages.isNotEmpty()) {
                                        Text(
                                            text = "معاينة الصور المحفوظة (${outcome.savedImages.size}):",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.5.sp,
                                            color = palette.textPrimary
                                        )

                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            items(
                                                items = outcome.savedImages,
                                                key = { it.fileName }
                                            ) { savedImg ->
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = palette.chipSurface,
                                                    border = BorderStroke(1.dp, palette.borderSubtle),
                                                    modifier = Modifier
                                                        .width(114.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .semantics { contentDescription = "فتح الصورة" }
                                                        .clickable {
                                                            openSavedImageUri(
                                                                context = context,
                                                                uri = savedImg.openUri,
                                                                mimeType = savedImg.mimeType
                                                            )
                                                        }
                                                ) {
                                                    Column(
                                                        modifier = Modifier.padding(8.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = Color.White,
                                                            border = BorderStroke(1.dp, palette.borderSubtle),
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .height(126.dp)
                                                        ) {
                                                            val thumbBmp = savedImg.thumbnail
                                                            if (thumbBmp != null && !thumbBmp.isRecycled) {
                                                                Image(
                                                                    bitmap = thumbBmp.asImageBitmap(),
                                                                    contentDescription = savedImg.fileName,
                                                                    contentScale = ContentScale.Fit,
                                                                    modifier = Modifier.fillMaxSize()
                                                                )
                                                            } else {
                                                                Box(
                                                                    modifier = Modifier.fillMaxSize(),
                                                                    contentAlignment = Alignment.Center
                                                                ) {
                                                                    Icon(
                                                                        imageVector = Icons.Default.Image,
                                                                        contentDescription = null,
                                                                        tint = palette.primaryBlue
                                                                    )
                                                                }
                                                            }
                                                        }

                                                        Text(
                                                            text = "صفحة ${savedImg.pageNumber}",
                                                            fontFamily = AlexandriaFontFamily,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 11.5.sp,
                                                            color = palette.textPrimary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = FileStorage.formatBytes(savedImg.sizeBytes),
                                                            fontFamily = AlexandriaFontFamily,
                                                            fontSize = 10.5.sp,
                                                            color = palette.textSecondary
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        outcome.savedImages.firstOrNull()?.let { firstImage ->
                                            Button(
                                                onClick = {
                                                    openSavedImageUri(
                                                        context = context,
                                                        uri = firstImage.openUri,
                                                        mimeType = firstImage.mimeType
                                                    )
                                                },
                                                shape = RoundedCornerShape(16.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = palette.primaryBlue,
                                                    contentColor = Color.White
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("pdf_to_images_open_first_btn")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Image,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "فتح الصورة الأولى",
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp
                                                )
                                            }
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                openResalaDownloadsFolder(
                                                    context = context,
                                                    firstFileUri = outcome.savedImages.firstOrNull()?.openUri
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
                                                .testTag("pdf_to_images_open_folder_btn")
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
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Error Message Banner at top
                    errorMessage?.let { err ->
                        item(key = "pdf_to_images_error_card_item") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFFFEF2F2),
                                border = BorderStroke(1.dp, Color(0xFFFECACA)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pdf_to_images_error_card")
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

                    // Real Progress Card at top
                    if (isConverting) {
                        item(key = "pdf_to_images_progress_card_item") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = palette.cardSurface,
                                border = BorderStroke(1.dp, palette.primaryBlue.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pdf_to_images_progress_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            CircularProgressIndicator(
                                                color = palette.primaryBlue,
                                                strokeWidth = 2.8.dp,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = if (totalPagesToConvert > 0) {
                                                        "جاري تحويل الصفحة $currentConvertingPage من $totalPagesToConvert"
                                                    } else {
                                                        "جاري تجهيز صفحات PDF للتحويل..."
                                                    },
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.5.sp,
                                                    color = palette.textPrimary
                                                )
                                                Text(
                                                    text = "التصيير بصيغة ${formatOption.labelAr} • دقة ${dpiOption.labelAr}",
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontSize = 11.5.sp,
                                                    color = palette.textSecondary
                                                )
                                            }
                                        }

                                        Text(
                                            text = "${(progressFraction * 100).roundToInt()}%",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = palette.primaryBlue
                                        )
                                    }

                                    LinearProgressIndicator(
                                        progress = { progressFraction.coerceIn(0f, 1f) },
                                        color = palette.primaryBlue,
                                        trackColor = palette.chipSurface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )

                                    OutlinedButton(
                                        onClick = {
                                            conversionJob?.cancel()
                                            conversionJob = null
                                            isConverting = false
                                            Toast.makeText(
                                                context,
                                                "تم إلغاء عملية تحويل PDF إلى صور",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color(0xFFDC2626)),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = Color(0xFFDC2626)
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 42.dp)
                                            .testTag("pdf_to_images_cancel_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Cancel,
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "إلغاء التحويل",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 1) Hero Card + Selected File Metadata + First Page Thumbnail Preview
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

                                if (selectedUri != null) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = palette.chipSurface,
                                        border = BorderStroke(1.dp, palette.borderSubtle),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(42.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(palette.primaryBlue.copy(alpha = 0.12f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.PictureAsPdf,
                                                        contentDescription = null,
                                                        tint = palette.primaryBlue,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = selectedFileName,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.5.sp,
                                                        color = palette.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Spacer(modifier = Modifier.height(3.dp))
                                                    val metaLine = when {
                                                        isInspectingFile -> "جاري فحص الملف وتجهيز معاينة الصفحة الأولى..."
                                                        totalPages > 0 -> "الحجم الحالي: ${FileStorage.formatBytes(selectedFileSize)} • عدد الصفحات: $totalPages صفحة"
                                                        else -> "تعذر قراءة صفحات هذا الملف"
                                                    }
                                                    Text(
                                                        text = metaLine,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontWeight = FontWeight.Medium,
                                                        fontSize = 12.sp,
                                                        color = if (totalPages > 0 || isInspectingFile) {
                                                            palette.primaryBlue
                                                        } else {
                                                            Color(0xFFDC2626)
                                                        }
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        FileToolsSelectionStore.clear(tool.id)
                                                        savedUriString = null
                                                        selectedUri = null
                                                        selectedFileName = ""
                                                        selectedFileSize = 0L
                                                        totalPages = 0
                                                        firstPagePreviewBitmap = null
                                                        errorMessage = null
                                                        conversionOutcome = null
                                                    },
                                                    enabled = !isConverting,
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .testTag("pdf_to_images_clear_file_btn")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = "إزالة الملف",
                                                        tint = palette.textSecondary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }

                                            // First page thumbnail preview inside the selected file card
                                            val previewBmp = firstPagePreviewBitmap
                                            if (previewBmp != null && !previewBmp.isRecycled && totalPages > 0) {
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = palette.cardSurface,
                                                    border = BorderStroke(1.dp, palette.borderSubtle),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(10.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = Color.White,
                                                            border = BorderStroke(1.dp, palette.borderSubtle),
                                                            modifier = Modifier.size(width = 66.dp, height = 90.dp)
                                                        ) {
                                                            Image(
                                                                bitmap = previewBmp.asImageBitmap(),
                                                                contentDescription = "معاينة الصفحة الأولى",
                                                                contentScale = ContentScale.Fit,
                                                                modifier = Modifier.fillMaxSize()
                                                            )
                                                        }
                                                        Spacer(modifier = Modifier.width(12.dp))
                                                        Column(
                                                            modifier = Modifier.weight(1f),
                                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            Text(
                                                                text = "معاينة مصغّرة للصفحة الأولى",
                                                                fontFamily = AlexandriaFontFamily,
                                                                fontWeight = FontWeight.Bold,
                                                                fontSize = 12.5.sp,
                                                                color = palette.textPrimary
                                                            )
                                                            Text(
                                                                text = "الملف جاهز للتحويل عبر محرك PdfRenderer بدقة عالية.",
                                                                fontFamily = AlexandriaFontFamily,
                                                                fontSize = 11.5.sp,
                                                                lineHeight = 17.sp,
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

                    // 2) Options Card: Page Range, Format (JPEG / PNG), Resolution (72 / 150 / 200 DPI)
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
                                    text = "إعدادات التحويل إلى صور",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = palette.textPrimary
                                )

                                // A) Page Range Selection
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "نطاق الصفحات",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = palette.textPrimary
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        PdfToImagesRangeMode.entries.forEach { mode ->
                                            val isSelected = rangeMode == mode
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
                                                    .clickable(enabled = !isConverting) {
                                                        rangeModeName = mode.name
                                                        conversionOutcome = null
                                                    }
                                                    .testTag("pdf_to_images_range_${mode.name.lowercase()}")
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        RadioButton(
                                                            selected = isSelected,
                                                            onClick = null,
                                                            colors = RadioButtonDefaults.colors(
                                                                selectedColor = palette.primaryBlue,
                                                                unselectedColor = palette.textSecondary
                                                            ),
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Text(
                                                            text = mode.titleAr,
                                                            fontFamily = AlexandriaFontFamily,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 12.5.sp,
                                                            color = if (isSelected) palette.primaryBlue else palette.textPrimary
                                                        )
                                                    }
                                                    Text(
                                                        text = mode.subtitleAr,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontSize = 11.sp,
                                                        lineHeight = 16.sp,
                                                        color = palette.textSecondary
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (rangeMode == PdfToImagesRangeMode.CUSTOM_RANGE) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = fromPageInput,
                                                onValueChange = {
                                                    fromPageInput = it
                                                    conversionOutcome = null
                                                },
                                                enabled = !isConverting,
                                                singleLine = true,
                                                label = {
                                                    Text(
                                                        text = "من صفحة",
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontSize = 12.sp
                                                    )
                                                },
                                                textStyle = TextStyle(
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp,
                                                    color = palette.textPrimary
                                                ),
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                shape = RoundedCornerShape(12.dp),
                                                colors = OutlinedTextFieldDefaults.colors(
                                                    focusedBorderColor = palette.primaryBlue,
                                                    unfocusedBorderColor = palette.borderSubtle,
                                                    focusedContainerColor = palette.chipSurface,
                                                    unfocusedContainerColor = palette.chipSurface
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("pdf_to_images_from_page_input")
                                            )

                                            OutlinedTextField(
                                                value = toPageInput,
                                                onValueChange = {
                                                    toPageInput = it
                                                    conversionOutcome = null
                                                },
                                                enabled = !isConverting,
                                                singleLine = true,
                                                label = {
                                                    Text(
                                                        text = if (totalPages > 0) "إلى صفحة (حتى $totalPages)" else "إلى صفحة",
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontSize = 12.sp
                                                    )
                                                },
                                                textStyle = TextStyle(
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp,
                                                    color = palette.textPrimary
                                                ),
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                shape = RoundedCornerShape(12.dp),
                                                colors = OutlinedTextFieldDefaults.colors(
                                                    focusedBorderColor = palette.primaryBlue,
                                                    unfocusedBorderColor = palette.borderSubtle,
                                                    focusedContainerColor = palette.chipSurface,
                                                    unfocusedContainerColor = palette.chipSurface
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("pdf_to_images_to_page_input")
                                            )
                                        }

                                        if (rangeValidationError != null) {
                                            Text(
                                                text = rangeValidationError,
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 12.sp,
                                                color = Color(0xFFDC2626),
                                                modifier = Modifier.padding(top = 2.dp)
                                            )
                                        }
                                    }

                                    if (validPageRange != null && totalPages > 0) {
                                        val countToConvert = validPageRange.last - validPageRange.first + 1
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = palette.primaryBlue.copy(alpha = 0.08f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "سيتم استخراج $countToConvert صورة (من صفحة ${validPageRange.first} إلى صفحة ${validPageRange.last})",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.sp,
                                                color = palette.primaryBlue,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(color = palette.borderSubtle)

                                // B) Image Format Selection (JPEG or PNG)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "صيغة الصورة",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = palette.textPrimary
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        PdfToImagesFormatOption.entries.forEach { option ->
                                            val isSelected = formatOption == option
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
                                                    .clickable(enabled = !isConverting) {
                                                        formatOptionName = option.name
                                                        conversionOutcome = null
                                                    }
                                                    .testTag("pdf_to_images_format_${option.name.lowercase()}")
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            text = option.labelAr,
                                                            fontFamily = AlexandriaFontFamily,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 13.5.sp,
                                                            color = if (isSelected) palette.primaryBlue else palette.textPrimary
                                                        )
                                                        if (option == PdfToImagesFormatOption.JPEG) {
                                                            Surface(
                                                                shape = RoundedCornerShape(50),
                                                                color = palette.primaryBlue.copy(alpha = 0.14f)
                                                            ) {
                                                                Text(
                                                                    text = "افتراضي",
                                                                    fontFamily = AlexandriaFontFamily,
                                                                    fontWeight = FontWeight.Bold,
                                                                    fontSize = 10.sp,
                                                                    color = palette.primaryBlue,
                                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                    Text(
                                                        text = option.subtitleAr,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontSize = 11.sp,
                                                        lineHeight = 16.sp,
                                                        color = palette.textSecondary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(color = palette.borderSubtle)

                                // C) DPI / Resolution Selection (72, 150, 200 DPI)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "الدقة (DPI)",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = palette.textPrimary
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        PdfToImagesDpiOption.entries.forEach { option ->
                                            val isSelected = dpiOption == option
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
                                                    .clickable(enabled = !isConverting) {
                                                        dpiOptionName = option.name
                                                        conversionOutcome = null
                                                    }
                                                    .testTag("pdf_to_images_dpi_${option.dpi}")
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Text(
                                                        text = option.labelAr,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = if (isSelected) palette.primaryBlue else palette.textPrimary
                                                    )
                                                    Text(
                                                        text = option.subtitleAr,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontSize = 10.5.sp,
                                                        lineHeight = 14.sp,
                                                        color = palette.textSecondary,
                                                        textAlign = TextAlign.Center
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

private fun normalizeArabicDigitsToWestern(raw: String): String {
    val sb = StringBuilder(raw.length)
    for (ch in raw) {
        when (ch) {
            in '٠'..'٩' -> sb.append((ch - '٠' + '0'.code).toChar())
            in '۰'..'۹' -> sb.append((ch - '۰' + '0'.code).toChar())
            else -> sb.append(ch)
        }
    }
    return sb.toString().trim()
}

private fun validateCustomPageRange(
    rawFrom: String,
    rawTo: String,
    totalPages: Int
): Pair<IntRange?, String?> {
    if (totalPages <= 0) {
        return null to "يرجى اختيار ملف PDF صالح أولًا."
    }
    val cleanFrom = normalizeArabicDigitsToWestern(rawFrom)
    val cleanTo = normalizeArabicDigitsToWestern(rawTo)
    if (cleanFrom.isEmpty() || cleanTo.isEmpty()) {
        return null to "يرجى إدخال رقم صفحة البداية ورقم صفحة النهاية."
    }
    val startPage = cleanFrom.toIntOrNull()
    val endPage = cleanTo.toIntOrNull()
    if (startPage == null || endPage == null) {
        return null to "نطاق صفحات غير صالح. يرجى إدخال أرقام صحيحة فقط."
    }
    if (startPage < 1 || endPage < 1 || startPage > totalPages || endPage > totalPages) {
        return null to "نطاق صفحات غير صالح. يجب أن تكون الأرقام بين 1 و $totalPages."
    }
    if (startPage > endPage) {
        return null to "نطاق صفحات غير صالح: رقم صفحة البداية ($startPage) أكبر من صفحة النهاية ($endPage)."
    }
    return (startPage..endPage) to null
}

private fun inspectPdfForImageConversion(
    context: Context,
    uri: Uri,
    fallbackSizeBytes: Long
): Result<PdfToImagesInspectionResult> {
    val tempDir = File(context.cacheDir, "pdf_tools_temp").apply { mkdirs() }
    val tempFile = File(tempDir, "pdf_to_img_inspect_${System.currentTimeMillis()}.pdf")

    return try {
        val copiedBytes = copyUriToTempPdfFile(context, uri, tempFile)
        if (copiedBytes <= 0L) {
            return Result.failure(PdfInspectionException("الملف المختار فارغ أو تالف وليس ملف PDF صالحًا."))
        }

        // Verify PDF header signature ("%PDF-")
        val hasPdfHeader = runCatching {
            FileInputStream(tempFile).use { fis ->
                val header = ByteArray(1024)
                val read = fis.read(header)
                if (read >= 4) {
                    val text = String(header, 0, read, Charsets.ISO_8859_1)
                    text.contains("%PDF-")
                } else {
                    false
                }
            }
        }.getOrDefault(false)

        if (!hasPdfHeader) {
            return Result.failure(PdfInspectionException("الملف المختار تالف أو ليس ملف PDF صالحًا."))
        }

        val exactSize = if (fallbackSizeBytes > 0L) fallbackSizeBytes else copiedBytes

        ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) {
                    return Result.failure(PdfInspectionException("لا يحتوي ملف PDF المختار على أي صفحات صالحة."))
                }
                val firstPageBitmap = renderer.openPage(0).use { page ->
                    val wPt = page.width.coerceAtLeast(1)
                    val hPt = page.height.coerceAtLeast(1)
                    val maxThumbSide = 420f
                    val scale = (maxThumbSide / max(wPt, hPt).toFloat()).coerceIn(0.5f, 2.0f)
                    val bmpW = (wPt * scale).roundToInt().coerceAtLeast(1)
                    val bmpH = (hPt * scale).roundToInt().coerceAtLeast(1)

                    val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    canvas.drawColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }

                Result.success(
                    PdfToImagesInspectionResult(
                        pageCount = count,
                        exactSizeBytes = exactSize,
                        firstPagePreview = firstPageBitmap
                    )
                )
            }
        }
    } catch (sec: SecurityException) {
        Result.failure(
            PdfInspectionException(
                "هذا الملف محمي بكلمة سر. يرجى إزالة كلمة السر أولًا قبل تحويله إلى صور.",
                sec
            )
        )
    } catch (oom: OutOfMemoryError) {
        Result.failure(
            PdfInspectionException(
                "فشل تصيير معاينة الملف بسبب حجم الصفحة الكبير جدًا.",
                oom
            )
        )
    } catch (t: Throwable) {
        val msg = t.message.orEmpty()
        val arabicMsg = when {
            msg.contains("password", ignoreCase = true) || msg.contains("encrypted", ignoreCase = true) ->
                "هذا الملف محمي بكلمة سر. يرجى إزالة كلمة السر أولًا قبل تحويله إلى صور."
            msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true) ->
                "مساحة التخزين غير كافية لقراءة الملف."
            else ->
                "الملف المختار تالف أو ليس ملف PDF صالحًا."
        }
        Result.failure(PdfInspectionException(arabicMsg, t))
    } finally {
        runCatching { tempFile.delete() }
    }
}

private fun copyUriToTempPdfFile(context: Context, uri: Uri, destination: File): Long {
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

private suspend fun convertPdfPagesToImagesInResala(
    context: Context,
    sourceUri: Uri,
    baseFileName: String,
    pageRange: IntRange,
    formatOption: PdfToImagesFormatOption,
    dpiOption: PdfToImagesDpiOption,
    onPageProgress: (current: Int, total: Int) -> Unit
): Result<PdfToImagesConversionOutcome> {
    val tempDir = File(context.cacheDir, "pdf_tools_temp").apply { mkdirs() }
    val tempPdfFile = File(tempDir, "pdf_to_img_src_${System.currentTimeMillis()}.pdf")
    val savedItems = mutableListOf<SavedRenderedImageItem>()

    return try {
        // Check available storage space before starting
        val usableBytes = tempDir.usableSpace
        if (usableBytes in 1L..(15L * 1024L * 1024L)) {
            return Result.failure(IOException("مساحة التخزين غير كافية لإتمام تحويل وحفظ الصور."))
        }

        val copiedBytes = copyUriToTempPdfFile(context, sourceUri, tempPdfFile)
        if (copiedBytes <= 0L) {
            return Result.failure(IOException("الملف المختار تالف أو ليس ملف PDF صالحًا."))
        }

        ParcelFileDescriptor.open(tempPdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val docPageCount = renderer.pageCount
                if (docPageCount <= 0) {
                    return Result.failure(IOException("لا يحتوي ملف PDF على أي صفحات صالحة."))
                }
                if (pageRange.first < 1 || pageRange.last > docPageCount || pageRange.first > pageRange.last) {
                    return Result.failure(
                        IllegalArgumentException("نطاق الصفحات غير صالح. يجب أن يكون بين 1 و $docPageCount.")
                    )
                }

                val pagesList = pageRange.toList()
                val totalToConvert = pagesList.size
                val dpiScale = dpiOption.dpi.toFloat() / 72f

                for ((index, pageNumber1Based) in pagesList.withIndex()) {
                    coroutineContext.ensureActive()
                    onPageProgress(index + 1, totalToConvert)

                    val pageIndex0Based = pageNumber1Based - 1
                    val tempImgFile = File(
                        tempDir,
                        "rendered_page_${pageNumber1Based}_${System.currentTimeMillis()}${formatOption.extension}"
                    )

                    try {
                        var pageThumbnail: Bitmap? = null
                        renderer.openPage(pageIndex0Based).use { page ->
                            val rawW = (page.width.coerceAtLeast(1) * dpiScale).roundToInt().coerceAtLeast(1)
                            val rawH = (page.height.coerceAtLeast(1) * dpiScale).roundToInt().coerceAtLeast(1)

                            // Protect against extreme page dimensions while honoring 72/150/200 DPI
                            val maxSafeSidePx = 3600
                            val maxRawSide = max(rawW, rawH)
                            val clampRatio = if (maxRawSide > maxSafeSidePx) {
                                maxSafeSidePx.toFloat() / maxRawSide.toFloat()
                            } else {
                                1f
                            }
                            val targetW = (rawW * clampRatio).roundToInt().coerceAtLeast(1)
                            val targetH = (rawH * clampRatio).roundToInt().coerceAtLeast(1)

                            val renderedBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            try {
                                val canvas = Canvas(renderedBitmap)
                                canvas.drawColor(android.graphics.Color.WHITE)
                                page.render(
                                    renderedBitmap,
                                    null,
                                    null,
                                    PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                                )

                                coroutineContext.ensureActive()

                                FileOutputStream(tempImgFile).use { fos ->
                                    val compressedOk = renderedBitmap.compress(
                                        formatOption.compressFormat,
                                        formatOption.quality,
                                        fos
                                    )
                                    fos.flush()
                                    if (!compressedOk) {
                                        throw IOException("فشل تصيير وحفظ الصفحة رقم $pageNumber1Based.")
                                    }
                                }

                                // Create a lightweight thumbnail for the success card preview strip
                                val thumbMaxSide = 260f
                                val thumbScale = (thumbMaxSide / max(targetW, targetH).toFloat()).coerceAtMost(1f)
                                val thumbW = (targetW * thumbScale).roundToInt().coerceAtLeast(1)
                                val thumbH = (targetH * thumbScale).roundToInt().coerceAtLeast(1)
                                pageThumbnail = Bitmap.createScaledBitmap(renderedBitmap, thumbW, thumbH, true)
                            } finally {
                                if (pageThumbnail !== renderedBitmap) {
                                    renderedBitmap.recycle()
                                }
                            }
                        }

                        coroutineContext.ensureActive()

                        val desiredImageName = buildResalaToolFileName("صور-PDF", formatOption.extension)

                        val savedOutcome = saveImageFileToResalaFolder(
                            context = context,
                            sourceFile = tempImgFile,
                            desiredFileName = desiredImageName,
                            mimeType = formatOption.mimeType,
                            defaultExtension = formatOption.extension
                        ).getOrElse { throw it }

                        savedItems.add(
                            SavedRenderedImageItem(
                                pageNumber = pageNumber1Based,
                                fileName = savedOutcome.fileName,
                                displayPath = savedOutcome.displayPath,
                                openUri = savedOutcome.openUri,
                                mimeType = formatOption.mimeType,
                                sizeBytes = savedOutcome.sizeBytes,
                                thumbnail = pageThumbnail
                            )
                        )
                    } finally {
                        runCatching { tempImgFile.delete() }
                    }
                }
            }
        }

        Result.success(
            PdfToImagesConversionOutcome(
                savedImages = savedItems,
                folderDisplayPath = "Download/${FileStorage.APP_FOLDER_NAME}",
                formatOption = formatOption,
                dpiOption = dpiOption
            )
        )
    } catch (ce: CancellationException) {
        throw ce
    } catch (sec: SecurityException) {
        Result.failure(
            IOException("ملف PDF محمي بكلمة سر. يرجى إزالة كلمة السر أولًا قبل تحويله إلى صور.", sec)
        )
    } catch (oom: OutOfMemoryError) {
        Result.failure(
            IOException("فشل التصيير بسبب استهلاك الذاكرة. يرجى اختيار دقة أقل مثل 72 أو 150 DPI.", oom)
        )
    } catch (t: Throwable) {
        val msg = t.message.orEmpty()
        val cleanArabicError = when {
            msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true) ||
                msg.contains("مساحة التخزين") ->
                "مساحة التخزين غير كافية لإتمام حفظ الصور في مجلد رسالة."
            msg.contains("password", ignoreCase = true) || msg.contains("encrypted", ignoreCase = true) ||
                msg.contains("كلمة سر") ->
                "ملف PDF محمي بكلمة سر. يرجى إزالة كلمة السر أولًا."
            msg.contains("نطاق") ->
                msg
            msg.contains("تالف") || msg.contains("صالح") ->
                msg
            else ->
                "فشل تصيير صفحات الملف إلى صور. تأكد من سلامة ملف PDF وتوفر مساحة كافية."
        }
        Result.failure(IOException(cleanArabicError, t))
    } finally {
        runCatching { tempPdfFile.delete() }
    }
}

/**
 * Saves a rendered image file directly inside `Download/رسالة` using the exact same folder
 * and MediaStore mechanism as `savePdfFileToResalaFolder`, while preserving the image MIME type
 * (`image/jpeg` or `image/png`) and file extension (`.jpg` or `.png`).
 */
internal fun saveImageFileToResalaFolder(
    context: Context,
    sourceFile: File,
    desiredFileName: String,
    mimeType: String,
    defaultExtension: String
): Result<SavedMergedPdfOutcome> {
    val result = saveImageFileToResalaFolderRaw(context, sourceFile, desiredFileName, mimeType, defaultExtension)
    if (result.isSuccess) {
        runCatching {
            com.example.shantaty.BagAutoCapture.captureFile(
                context = context,
                title = desiredFileName.substringBeforeLast('.').ifBlank { "صورة" },
                file = sourceFile,
                type = com.example.shantaty.BagPocketType.BOARD,
                summary = "صورة طالعة من أدوات الملفات"
            )
        }
    }
    return result
}

internal fun saveImageFileToResalaFolderRaw(
    context: Context,
    sourceFile: File,
    desiredFileName: String,
    mimeType: String,
    defaultExtension: String
): Result<SavedMergedPdfOutcome> {
    val relativeFolder = "${Environment.DIRECTORY_DOWNLOADS}/${FileStorage.APP_FOLDER_NAME}"
    val fileSize = sourceFile.length()
    val flatDesired = desiredFileName
        .replace("\u200E", "")
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .trim()
    val dotIndex = flatDesired.lastIndexOf('.')
    val baseName = if (dotIndex > 0) flatDesired.substring(0, dotIndex) else flatDesired
    val ext = if (dotIndex > 0) flatDesired.substring(dotIndex) else defaultExtension
    val initialUniqueName = resolveUniqueResalaFileName(context, flatDesired, ext)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        var attempt = 0
        var finalName = initialUniqueName
        var insertedUri: Uri? = null

        while (attempt < 50 && insertedUri == null) {
            if (attempt > 0) {
                finalName = "$baseName-${attempt + 1}$ext"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeFolder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            try {
                insertedUri = resolver.insert(collection, values)
            } catch (_: Throwable) {
                attempt++
            }
            if (insertedUri == null) attempt++
        }

        val targetUri = insertedUri
            ?: return Result.failure(IOException("تعذر حفظ الصورة في مجلد Download/${FileStorage.APP_FOLDER_NAME}"))

        return try {
            resolver.openOutputStream(targetUri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                    out.flush()
                }
            } ?: return Result.failure(IOException("تعذر كتابة ملف الصورة في التنزيلات"))

            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(targetUri, publishValues, null, null)

            val uiFileName = formatFileNameForBidiDisplay(finalName)
            val displayPath = "Download/${FileStorage.APP_FOLDER_NAME}/$uiFileName"
            Result.success(
                SavedMergedPdfOutcome(
                    fileName = uiFileName,
                    displayPath = displayPath,
                    openUri = targetUri,
                    sizeBytes = fileSize
                )
            )
        } catch (t: Throwable) {
            runCatching { resolver.delete(targetUri, null, null) }
            Result.failure(t)
        }
    }

    @Suppress("DEPRECATION")
    return try {
        val publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val resalaDir = File(publicDownloads, FileStorage.APP_FOLDER_NAME)
        val targetDir = if (resalaDir.exists() || resalaDir.mkdirs()) {
            resalaDir
        } else {
            val fallbackBase = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
            File(fallbackBase, FileStorage.APP_FOLDER_NAME).apply { mkdirs() }
        }

        var destFile = File(targetDir, initialUniqueName)
        var suffixNumber = 2
        while (destFile.exists() && suffixNumber < 500) {
            destFile = File(targetDir, "$baseName-$suffixNumber$ext")
            suffixNumber++
        }

        FileInputStream(sourceFile).use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
                output.flush()
            }
        }

        runCatching {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(destFile.absolutePath),
                arrayOf(mimeType),
                null
            )
        }

        val providerUri = runCatching {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                destFile
            )
        }.getOrElse { Uri.fromFile(destFile) }

        val uiFileName = formatFileNameForBidiDisplay(destFile.name)
        Result.success(
            SavedMergedPdfOutcome(
                fileName = uiFileName,
                displayPath = "Download/${FileStorage.APP_FOLDER_NAME}/$uiFileName",
                openUri = providerUri,
                sizeBytes = destFile.length()
            )
        )
    } catch (t: Throwable) {
        Result.failure(t)
    }
}

internal fun openSavedImageUri(
    context: Context,
    uri: Uri,
    mimeType: String = "image/*"
) {
    try {
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(viewIntent, "فتح الصورة"))
    } catch (_: Throwable) {
        Toast.makeText(
            context,
            "لا يوجد تطبيق لعرض الصور على الجهاز",
            Toast.LENGTH_SHORT
        ).show()
    }
}
