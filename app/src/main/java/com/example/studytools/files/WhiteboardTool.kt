package com.example.studytools.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.download.engine.StorageHelper
import com.example.ui.theme.AlexandriaFontFamily
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class WhiteboardEnhanceLevel(
    val titleAr: String,
    val subtitleAr: String
) {
    LIGHT(
        titleAr = "خفيف",
        subtitleAr = "تبييض هادئ للخلفية مع الحفاظ على ألوان الأقلام"
    ),
    MEDIUM(
        titleAr = "متوسط",
        subtitleAr = "تبييض كامل للخلفية وإبراز الكتابة بوضوح ممتاز"
    ),
    STRONG(
        titleAr = "قوي",
        subtitleAr = "أبيض وأسود عالي التباين مثالي للطباعة والنصوص الدقيقة"
    )
}

enum class WhiteboardOutputMode(
    val titleAr: String,
    val subtitleAr: String
) {
    PDF_A4(
        titleAr = "ملف PDF (A4)",
        subtitleAr = "حفظ السبورة في صفحة PDF قياسية جاهزة للطباعة"
    ),
    PNG_IMAGE(
        titleAr = "صورة PNG",
        subtitleAr = "حفظ النتيجة كصورة عالية الوضوح بدون فقدان"
    ),
    BOTH(
        titleAr = "كلاهما (PDF + PNG)",
        subtitleAr = "حفظ نسخة PDF للطباعة ونسخة PNG للمشاركة"
    )
}

enum class WhiteboardPreviewTab(val labelAr: String) {
    AFTER("بعد التحسين"),
    BEFORE("قبل التحسين"),
    SIDE_BY_SIDE("مقارنة قبل وبعد")
}

internal data class NormalizedQuad(
    val tlX: Float,
    val tlY: Float,
    val trX: Float,
    val trY: Float,
    val brX: Float,
    val brY: Float,
    val blX: Float,
    val blY: Float
) {
    fun toFloatArray(): FloatArray = floatArrayOf(tlX, tlY, trX, trY, brX, brY, blX, blY)

    companion object {
        fun fullFrameInset(inset: Float = 0.04f): NormalizedQuad {
            val lo = inset.coerceIn(0f, 0.25f)
            val hi = (1f - lo).coerceIn(0.75f, 1f)
            return NormalizedQuad(
                tlX = lo, tlY = lo,
                trX = hi, trY = lo,
                brX = hi, brY = hi,
                blX = lo, blY = hi
            )
        }
    }
}

private data class WhiteboardDetectionResult(
    val quad: NormalizedQuad,
    val detectedAutomatically: Boolean,
    val qualityWarningAr: String?
)

private data class WhiteboardLoadedImage(
    val displayName: String,
    val sizeBytes: Long,
    val originalWidthPx: Int,
    val originalHeightPx: Int,
    val previewSourceBitmap: Bitmap,
    val detection: WhiteboardDetectionResult
)

internal data class WhiteboardSavedOutcome(
    val primaryFile: SavedMergedPdfOutcome,
    val primaryIsPdf: Boolean,
    val secondaryFile: SavedMergedPdfOutcome?,
    val totalSavedBytes: Long,
    val folderDisplayPath: String,
    val resultPreviewBitmap: Bitmap
)

@Composable
internal fun WhiteboardToolScreen(
    tool: FileToolItem,
    palette: FileToolsPalette,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var savedUriString by rememberSaveable(tool.id) {
        mutableStateOf(FileToolsSelectionStore.getUriStrings(tool.id).firstOrNull())
    }
    val selectedImages = remember(tool.id) { mutableStateListOf<SelectedImageForPdfItem>() }
    var selectedUri by remember(tool.id) {
        mutableStateOf(savedUriString?.let { runCatching { Uri.parse(it) }.getOrNull() })
    }
    var selectedFileName by rememberSaveable(tool.id) { mutableStateOf("") }
    var selectedFileSize by rememberSaveable(tool.id) { mutableLongStateOf(0L) }
    var originalWidthPx by rememberSaveable(tool.id) { mutableIntStateOf(0) }
    var originalHeightPx by rememberSaveable(tool.id) { mutableIntStateOf(0) }

    // 4 Corner coordinates in normalized [0..1] space persisted across configuration changes
    var tlX by rememberSaveable(tool.id) { mutableFloatStateOf(0.05f) }
    var tlY by rememberSaveable(tool.id) { mutableFloatStateOf(0.05f) }
    var trX by rememberSaveable(tool.id) { mutableFloatStateOf(0.95f) }
    var trY by rememberSaveable(tool.id) { mutableFloatStateOf(0.05f) }
    var brX by rememberSaveable(tool.id) { mutableFloatStateOf(0.95f) }
    var brY by rememberSaveable(tool.id) { mutableFloatStateOf(0.95f) }
    var blX by rememberSaveable(tool.id) { mutableFloatStateOf(0.05f) }
    var blY by rememberSaveable(tool.id) { mutableFloatStateOf(0.95f) }
    var hasInitializedQuadForUri by rememberSaveable(tool.id) { mutableStateOf<String?>(null) }

    val currentQuad = remember(tlX, tlY, trX, trY, brX, brY, blX, blY) {
        NormalizedQuad(tlX, tlY, trX, trY, brX, brY, blX, blY)
    }

    fun applyQuad(quad: NormalizedQuad) {
        tlX = quad.tlX.coerceIn(0.01f, 0.99f)
        tlY = quad.tlY.coerceIn(0.01f, 0.99f)
        trX = quad.trX.coerceIn(0.01f, 0.99f)
        trY = quad.trY.coerceIn(0.01f, 0.99f)
        brX = quad.brX.coerceIn(0.01f, 0.99f)
        brY = quad.brY.coerceIn(0.01f, 0.99f)
        blX = quad.blX.coerceIn(0.01f, 0.99f)
        blY = quad.blY.coerceIn(0.01f, 0.99f)
    }

    // Enhancement Level (Default: MEDIUM) & Output Mode (Default: PDF_A4)
    var enhanceLevelName by rememberSaveable(tool.id) {
        mutableStateOf(WhiteboardEnhanceLevel.MEDIUM.name)
    }
    val enhanceLevel = remember(enhanceLevelName) {
        runCatching { WhiteboardEnhanceLevel.valueOf(enhanceLevelName) }
            .getOrDefault(WhiteboardEnhanceLevel.MEDIUM)
    }

    var outputModeName by rememberSaveable(tool.id) {
        mutableStateOf(WhiteboardOutputMode.PDF_A4.name)
    }
    val outputMode = remember(outputModeName) {
        runCatching { WhiteboardOutputMode.valueOf(outputModeName) }
            .getOrDefault(WhiteboardOutputMode.PDF_A4)
    }

    var previewTabName by rememberSaveable(tool.id) {
        mutableStateOf(WhiteboardPreviewTab.SIDE_BY_SIDE.name)
    }
    val previewTab = remember(previewTabName) {
        runCatching { WhiteboardPreviewTab.valueOf(previewTabName) }
            .getOrDefault(WhiteboardPreviewTab.SIDE_BY_SIDE)
    }

    // Loaded bitmaps & live preview state
    var sourcePreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var warpedBeforeBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var enhancedAfterBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoadingImage by remember { mutableStateOf(false) }
    var isUpdatingLivePreview by remember { mutableStateOf(false) }

    var qualityWarningMessage by remember { mutableStateOf<String?>(null) }
    var boardDetectionNotice by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var savedOutcome by remember { mutableStateOf<WhiteboardSavedOutcome?>(null) }

    // Execution & Progress state
    var isProcessingSave by remember { mutableStateOf(false) }
    var progressFraction by remember { mutableFloatStateOf(0f) }
    var progressStageText by remember { mutableStateOf("") }
    var processingJob by remember { mutableStateOf<Job?>(null) }

    fun loadWhiteboardSource(uri: Uri, runAutoDetectQuad: Boolean) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        selectedUri = uri
        errorMessage = null
        savedOutcome = null
        boardDetectionNotice = null
        qualityWarningMessage = null

        // Synchronously decode fast thumbnail & initial preview so thumbnail row and action button update immediately
        val quickMeta = resolveUriMetadata(context, uri)
        val quickDecoded = decodeImageThumbnailAlways(context, uri, maxDimensionPx = 480)
        selectedFileName = quickMeta.first
        selectedFileSize = quickMeta.second
        originalWidthPx = quickDecoded.second.first
        originalHeightPx = quickDecoded.second.second
        sourcePreviewBitmap = quickDecoded.first

        selectedImages.clear()
        selectedImages.add(
            SelectedImageForPdfItem(
                uri = uri,
                displayName = quickMeta.first,
                sizeBytes = quickMeta.second,
                thumbnail = quickDecoded.first,
                widthPx = quickDecoded.second.first,
                heightPx = quickDecoded.second.second
            )
        )

        coroutineScope.launch {
            isLoadingImage = true
            val loadedRes = withContext(Dispatchers.IO) {
                loadAndDetectWhiteboardImage(context, uri)
            }
            isLoadingImage = false
            loadedRes.onSuccess { loaded ->
                selectedFileName = loaded.displayName
                selectedFileSize = loaded.sizeBytes
                originalWidthPx = loaded.originalWidthPx
                originalHeightPx = loaded.originalHeightPx
                sourcePreviewBitmap = loaded.previewSourceBitmap
                qualityWarningMessage = loaded.detection.qualityWarningAr

                selectedImages.clear()
                selectedImages.add(
                    SelectedImageForPdfItem(
                        uri = uri,
                        displayName = loaded.displayName,
                        sizeBytes = loaded.sizeBytes,
                        thumbnail = loaded.previewSourceBitmap,
                        widthPx = loaded.originalWidthPx,
                        heightPx = loaded.originalHeightPx
                    )
                )

                if (runAutoDetectQuad || hasInitializedQuadForUri != uri.toString()) {
                    applyQuad(loaded.detection.quad)
                    hasInitializedQuadForUri = uri.toString()
                    boardDetectionNotice = if (loaded.detection.detectedAutomatically) {
                        "تم اكتشاف حدود السبورة/الورقة تلقائيًا. يمكنك تعديل الزوايا الأربع بالسحب."
                    } else {
                        "لم يتم العثور على حدود سبورة منفصلة بوضوح؛ تم تحديد إطار افتراضي ويمكنك سحب الزوايا الأربع يدويًا."
                    }
                }
            }
        }
    }

    // Restore from saved URI on initial composition
    LaunchedEffect(tool.id, savedUriString) {
        val currentSaved = savedUriString ?: FileToolsSelectionStore.getUriStrings(tool.id).firstOrNull()
        if (!currentSaved.isNullOrBlank() && (sourcePreviewBitmap == null || selectedImages.isEmpty()) && !isLoadingImage) {
            val parsed = runCatching { Uri.parse(currentSaved) }.getOrNull()
            if (parsed != null) {
                loadWhiteboardSource(parsed, runAutoDetectQuad = hasInitializedQuadForUri != currentSaved)
            }
        }
    }

    // Live before/after perspective + enhancement preview whenever corners or enhanceLevel change
    LaunchedEffect(sourcePreviewBitmap, currentQuad, enhanceLevel) {
        val src = sourcePreviewBitmap ?: return@LaunchedEffect
        if (src.isRecycled) return@LaunchedEffect
        isUpdatingLivePreview = true
        val pair = withContext(Dispatchers.Default) {
            runCatching {
                val warped = warpPerspectiveQuad(src, currentQuad, maxTargetSidePx = 720)
                val enhanced = enhanceWhiteboardBitmap(warped, enhanceLevel)
                warped to enhanced
            }.getOrNull()
        }
        isUpdatingLivePreview = false
        if (pair != null) {
            warpedBeforeBitmap = pair.first
            enhancedAfterBitmap = pair.second
        }
    }

    // Primary picker: ACTION_OPEN_DOCUMENT (OpenMultipleDocuments) with image/*, PickMultipleVisualMedia fallback
    val launchPhotoPicker = rememberMultipleImagesPickerWithFallback(maxItems = 10) { uris ->
        val firstUri = uris.firstOrNull() ?: return@rememberMultipleImagesPickerWithFallback
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        savedUriString = FileToolsSelectionStore.replaceSingleUri(context, tool.id, firstUri).firstOrNull()
        hasInitializedQuadForUri = null
        loadWhiteboardSource(firstUri, runAutoDetectQuad = true)
    }

    val isExecuteEnabled = (selectedUri != null || selectedImages.isNotEmpty()) &&
        sourcePreviewBitmap != null &&
        !isProcessingSave
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    LaunchedEffect(isProcessingSave, savedOutcome, errorMessage) {
        if (isProcessingSave || savedOutcome != null || errorMessage != null) {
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
                        onClick = { launchPhotoPicker() },
                        enabled = !isProcessingSave && !isLoadingImage,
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
                            imageVector = Icons.Default.AddPhotoAlternate,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (selectedUri == null) tool.pickButtonLabelAr else "تغيير صورة السبورة المختارة",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }

                    Button(
                        onClick = {
                            val uri = selectedUri ?: selectedImages.firstOrNull()?.uri ?: return@Button
                            if (isProcessingSave) return@Button
                            val quadSnapshot = currentQuad
                            val levelSnapshot = enhanceLevel
                            val outputSnapshot = outputMode
                            val baseName = sanitizePdfBaseName(
                                selectedFileName.substringBeforeLast('.').ifBlank { "سبورة" }
                            )

                            processingJob = coroutineScope.launch {
                                isProcessingSave = true
                                progressFraction = 0.06f
                                progressStageText = "جاري قراءة الصورة بالدقة الكاملة..."
                                errorMessage = null
                                savedOutcome = null

                                val result = withContext(Dispatchers.IO) {
                                    processAndSaveWhiteboardToResala(
                                        context = context,
                                        sourceUri = uri,
                                        baseFileName = baseName,
                                        quad = quadSnapshot,
                                        enhanceLevel = levelSnapshot,
                                        outputMode = outputSnapshot,
                                        onProgress = { prog, stage ->
                                            coroutineScope.launch(Dispatchers.Main) {
                                                progressFraction = prog
                                                progressStageText = stage
                                            }
                                        }
                                    )
                                }

                                isProcessingSave = false
                                processingJob = null

                                result.onSuccess { outcome ->
                                    savedOutcome = outcome
                                    Toast.makeText(
                                        context,
                                        "تم الحفظ في ${outcome.primaryFile.displayPath}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }.onFailure { err ->
                                    if (err !is CancellationException) {
                                        android.util.Log.e("WhiteboardTool", "Save failed", err)
                                        errorMessage = err.localizedMessage?.takeIf { it.isNotBlank() }
                                            ?: "فشل حفظ الملف في مجلد رسالة."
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
                        if (isProcessingSave) {
                            CircularProgressIndicator(
                                color = palette.primaryBlue,
                                strokeWidth = 2.4.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        val actionLabel = when (outputMode) {
                            WhiteboardOutputMode.PDF_A4 -> "تحسين وحفظ كملف PDF (A4)"
                            WhiteboardOutputMode.PNG_IMAGE -> "تحسين وحفظ كصورة PNG"
                            WhiteboardOutputMode.BOTH -> "تحسين وحفظ (PDF + PNG)"
                        }
                        Text(
                            text = actionLabel,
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
                        if (isProcessingSave) {
                            processingJob?.cancel()
                            isProcessingSave = false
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
                    // Success Card at top so it is always immediately visible in viewport
                    savedOutcome?.let { outcome ->
                        item(key = "whiteboard_success_card_item") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = palette.cardSurface,
                                border = BorderStroke(1.5.dp, Color(0xFF16A34A).copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("whiteboard_success_card")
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
                                                text = "تم تحسين وحفظ السبورة بنجاح",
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

                                    if (!outcome.resultPreviewBitmap.isRecycled) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = Color.White,
                                            border = BorderStroke(1.dp, palette.borderSubtle),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(190.dp)
                                        ) {
                                            Image(
                                                bitmap = outcome.resultPreviewBitmap.asImageBitmap(),
                                                contentDescription = "معاينة النتيجة النهائية",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(8.dp)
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
                                                .testTag("whiteboard_open_file_btn")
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
                                                .testTag("whiteboard_open_folder_btn")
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

                    // Error Banner at top
                    errorMessage?.let { err ->
                        item(key = "whiteboard_error_card_item") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFFFEF2F2),
                                border = BorderStroke(1.dp, Color(0xFFFECACA)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("whiteboard_error_card")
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

                    // Real Progress Bar Card at top with Cancel Button
                    if (isProcessingSave) {
                        item(key = "whiteboard_progress_card_item") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = palette.cardSurface,
                                border = BorderStroke(1.dp, palette.primaryBlue.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("whiteboard_progress_card")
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
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            CircularProgressIndicator(
                                                color = palette.primaryBlue,
                                                strokeWidth = 2.8.dp,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = progressStageText.ifBlank { "جاري معالجة وتحسين صورة السبورة..." },
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = palette.textPrimary
                                            )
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
                                            processingJob?.cancel()
                                            processingJob = null
                                            isProcessingSave = false
                                            Toast.makeText(
                                                context,
                                                "تم إلغاء معالجة صورة السبورة",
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
                                            .testTag("whiteboard_cancel_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Cancel,
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "إلغاء المعالجة",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 1) Hero Card & Selected Photo Metadata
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

                                if (selectedUri != null || selectedImages.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = palette.chipSurface,
                                        border = BorderStroke(1.dp, palette.borderSubtle),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            val thumbBmp = selectedImages.firstOrNull()?.thumbnail ?: sourcePreviewBitmap
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(palette.primaryBlue.copy(alpha = 0.12f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (thumbBmp != null && !thumbBmp.isRecycled) {
                                                    Image(
                                                        bitmap = thumbBmp.asImageBitmap(),
                                                        contentDescription = selectedFileName.ifBlank { "صورة السبورة" },
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Default.Image,
                                                        contentDescription = null,
                                                        tint = palette.primaryBlue,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = selectedFileName.ifBlank { "صورة السبورة" },
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.5.sp,
                                                    color = palette.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(modifier = Modifier.height(3.dp))
                                                val metaText = when {
                                                    isLoadingImage -> "جاري قراءة الصورة واكتشاف حدود السبورة تلقائيًا..."
                                                    originalWidthPx > 0 -> "${StorageHelper.formatBytes(selectedFileSize)} • الأبعاد: ${originalWidthPx}×${originalHeightPx} بكسل"
                                                    else -> StorageHelper.formatBytes(selectedFileSize)
                                                }
                                                Text(
                                                    text = metaText,
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Medium,
                                                    fontSize = 12.sp,
                                                    color = palette.primaryBlue
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    FileToolsSelectionStore.clear(tool.id)
                                                    selectedImages.clear()
                                                    savedUriString = null
                                                    selectedUri = null
                                                    selectedFileName = ""
                                                    selectedFileSize = 0L
                                                    originalWidthPx = 0
                                                    originalHeightPx = 0
                                                    sourcePreviewBitmap = null
                                                    warpedBeforeBitmap = null
                                                    enhancedAfterBitmap = null
                                                    qualityWarningMessage = null
                                                    boardDetectionNotice = null
                                                    errorMessage = null
                                                    savedOutcome = null
                                                },
                                                enabled = !isProcessingSave,
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .testTag("whiteboard_clear_image_btn")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "إزالة الصورة",
                                                    tint = palette.textSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2) Warning Banner if Image is Very Small or Blurry / Low-Contrast
                    qualityWarningMessage?.let { warningText ->
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFFFFFBEB),
                                border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("whiteboard_quality_warning_card")
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        tint = Color(0xFFD97706),
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = warningText,
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.5.sp,
                                        lineHeight = 19.sp,
                                        color = Color(0xFF92400E)
                                    )
                                }
                            }
                        }
                    }

                    // 3) Interactive 4-Corner Perspective Editor Card
                    val srcBmp = sourcePreviewBitmap
                    if (srcBmp != null && !srcBmp.isRecycled) {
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
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "١. تحديد زوايا السبورة وتصحيح المنظور",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.5.sp,
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = "اسحب النقاط الأربع الزرقاء على أطراف السبورة أو الورقة لتصحيح الميلان",
                                                fontFamily = AlexandriaFontFamily,
                                                fontSize = 11.5.sp,
                                                color = palette.textSecondary
                                            )
                                        }
                                    }

                                    boardDetectionNotice?.let { notice ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = palette.primaryBlue.copy(alpha = 0.08f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.CropFree,
                                                    contentDescription = null,
                                                    tint = palette.primaryBlue,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = notice,
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontSize = 11.5.sp,
                                                    lineHeight = 17.sp,
                                                    color = palette.primaryBlue
                                                )
                                            }
                                        }
                                    }

                                    // Interactive 4-corner canvas over the source photo
                                    WhiteboardCornerCropEditor(
                                        bitmap = srcBmp,
                                        quad = currentQuad,
                                        primaryBlue = palette.primaryBlue,
                                        borderSubtle = palette.borderSubtle,
                                        enabled = !isProcessingSave,
                                        onCornerDragged = { cornerIndex, newNormX, newNormY ->
                                            val clampedX = newNormX.coerceIn(0.01f, 0.99f)
                                            val clampedY = newNormY.coerceIn(0.01f, 0.99f)
                                            when (cornerIndex) {
                                                0 -> {
                                                    tlX = clampedX
                                                    tlY = clampedY
                                                }
                                                1 -> {
                                                    trX = clampedX
                                                    trY = clampedY
                                                }
                                                2 -> {
                                                    brX = clampedX
                                                    brY = clampedY
                                                }
                                                3 -> {
                                                    blX = clampedX
                                                    blY = clampedY
                                                }
                                            }
                                            savedOutcome = null
                                        }
                                    )

                                    // Quick buttons: Auto-detect & Full-image frame
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                coroutineScope.launch {
                                                    val detected = withContext(Dispatchers.Default) {
                                                        detectWhiteboardQuadOnBitmap(srcBmp)
                                                    }
                                                    applyQuad(detected.quad)
                                                    savedOutcome = null
                                                    boardDetectionNotice = if (detected.detectedAutomatically) {
                                                        "تم إعادة اكتشاف حدود السبورة تلقائيًا بنجاح."
                                                    } else {
                                                        "لم يتم العثور على إطار سبورة منفصل بوضوح؛ تم ضبط الزوايا على الإطار الافتراضي."
                                                    }
                                                }
                                            },
                                            enabled = !isProcessingSave,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, palette.primaryBlue),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = palette.primaryBlue
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 42.dp)
                                                .testTag("whiteboard_auto_detect_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.AutoFixHigh,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "اكتشاف تلقائي",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                applyQuad(NormalizedQuad.fullFrameInset(0.02f))
                                                savedOutcome = null
                                                boardDetectionNotice = "تم تحديد إطار كامل الصورة."
                                            },
                                            enabled = !isProcessingSave,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, palette.borderSubtle),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = palette.textPrimary
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 42.dp)
                                                .testTag("whiteboard_reset_quad_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CropOriginal,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "كامل الصورة",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 4) Live Before / After Comparison Preview Card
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
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "٢. معاينة قبل وبعد التحسين",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp,
                                            color = palette.textPrimary
                                        )
                                        if (isUpdatingLivePreview) {
                                            CircularProgressIndicator(
                                                color = palette.primaryBlue,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    // Preview mode tabs: مقارنة قبل وبعد / بعد التحسين / قبل التحسين
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        WhiteboardPreviewTab.entries.forEach { tab ->
                                            val isSelected = previewTab == tab
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (isSelected) palette.primaryBlue else palette.chipSurface,
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (isSelected) palette.primaryBlue else palette.borderSubtle
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable { previewTabName = tab.name }
                                                    .testTag("whiteboard_preview_tab_${tab.name.lowercase()}")
                                            ) {
                                                Text(
                                                    text = tab.labelAr,
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.5.sp,
                                                    color = if (isSelected) Color.White else palette.textPrimary,
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                                                )
                                            }
                                        }
                                    }

                                    val beforeBmp = warpedBeforeBitmap
                                    val afterBmp = enhancedAfterBitmap

                                    when (previewTab) {
                                        WhiteboardPreviewTab.SIDE_BY_SIDE -> {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                // Before column
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Surface(
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = palette.chipSurface,
                                                        border = BorderStroke(1.dp, palette.borderSubtle),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(175.dp)
                                                    ) {
                                                        if (beforeBmp != null && !beforeBmp.isRecycled) {
                                                            Image(
                                                                bitmap = beforeBmp.asImageBitmap(),
                                                                contentDescription = "قبل التحسين",
                                                                contentScale = ContentScale.Fit,
                                                                modifier = Modifier
                                                                    .fillMaxSize()
                                                                    .padding(6.dp)
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = "قبل التحسين (بعد استواء المنظور)",
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 11.sp,
                                                        color = palette.textSecondary,
                                                        textAlign = TextAlign.Center
                                                    )
                                                }

                                                // After column
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Surface(
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = Color.White,
                                                        border = BorderStroke(1.5.dp, palette.primaryBlue.copy(alpha = 0.45f)),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(175.dp)
                                                    ) {
                                                        if (afterBmp != null && !afterBmp.isRecycled) {
                                                            Image(
                                                                bitmap = afterBmp.asImageBitmap(),
                                                                contentDescription = "بعد التحسين",
                                                                contentScale = ContentScale.Fit,
                                                                modifier = Modifier
                                                                    .fillMaxSize()
                                                                    .padding(6.dp)
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = "بعد التحسين (${enhanceLevel.titleAr})",
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 11.sp,
                                                        color = palette.primaryBlue,
                                                        textAlign = TextAlign.Center
                                                    )
                                                }
                                            }
                                        }

                                        WhiteboardPreviewTab.AFTER -> {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = Color.White,
                                                border = BorderStroke(1.5.dp, palette.primaryBlue.copy(alpha = 0.45f)),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(230.dp)
                                            ) {
                                                if (afterBmp != null && !afterBmp.isRecycled) {
                                                    Image(
                                                        bitmap = afterBmp.asImageBitmap(),
                                                        contentDescription = "معاينة بعد التحسين",
                                                        contentScale = ContentScale.Fit,
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .padding(8.dp)
                                                    )
                                                }
                                            }
                                        }

                                        WhiteboardPreviewTab.BEFORE -> {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = palette.chipSurface,
                                                border = BorderStroke(1.dp, palette.borderSubtle),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(230.dp)
                                            ) {
                                                if (beforeBmp != null && !beforeBmp.isRecycled) {
                                                    Image(
                                                        bitmap = beforeBmp.asImageBitmap(),
                                                        contentDescription = "معاينة قبل التحسين",
                                                        contentScale = ContentScale.Fit,
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .padding(8.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 5) Enhancement Level & Output Format Options Card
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
                                    text = "٣. مستوى تبييض الخلفية وخيارات الحفظ",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    color = palette.textPrimary
                                )

                                // Enhancement Level: خفيف / متوسط / قوي
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "مستوى تحسين وتوضيح الكتابة",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = palette.textPrimary
                                    )

                                    WhiteboardEnhanceLevel.entries.forEach { level ->
                                        val isSelected = enhanceLevel == level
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
                                                .clickable(enabled = !isProcessingSave) {
                                                    enhanceLevelName = level.name
                                                    savedOutcome = null
                                                }
                                                .testTag("whiteboard_level_${level.name.lowercase()}")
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
                                                        text = level.titleAr,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = if (isSelected) palette.primaryBlue else palette.textPrimary
                                                    )
                                                    Text(
                                                        text = level.subtitleAr,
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

                                HorizontalDivider(color = palette.borderSubtle)

                                // Output format: PDF (A4) / PNG / Both (Default: PDF)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "صيغة الحفظ في مجلد رسالة",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = palette.textPrimary
                                    )

                                    WhiteboardOutputMode.entries.forEach { mode ->
                                        val isSelected = outputMode == mode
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
                                                .clickable(enabled = !isProcessingSave) {
                                                    outputModeName = mode.name
                                                    savedOutcome = null
                                                }
                                                .testTag("whiteboard_output_${mode.name.lowercase()}")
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
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Text(
                                                            text = mode.titleAr,
                                                            fontFamily = AlexandriaFontFamily,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 13.sp,
                                                            color = if (isSelected) palette.primaryBlue else palette.textPrimary
                                                        )
                                                        if (mode == WhiteboardOutputMode.PDF_A4) {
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
                                                        text = mode.subtitleAr,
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
                    }
                }
            }
        }
    }
}

/**
 * Interactive 4-corner perspective selection canvas over the source image.
 * Allows dragging each of the 4 corner handles independently.
 */
@Composable
private fun WhiteboardCornerCropEditor(
    bitmap: Bitmap,
    quad: NormalizedQuad,
    primaryBlue: Color,
    borderSubtle: Color,
    enabled: Boolean,
    onCornerDragged: (cornerIndex: Int, normX: Float, normY: Float) -> Unit
) {
    val imgAspect = remember(bitmap.width, bitmap.height) {
        (bitmap.width.toFloat().coerceAtLeast(1f) / bitmap.height.toFloat().coerceAtLeast(1f))
            .coerceIn(0.45f, 2.2f)
    }

    val currentQuadState = rememberUpdatedState(quad)
    val currentCallbackState = rememberUpdatedState(onCornerDragged)
    var activeCornerIndex by remember { mutableIntStateOf(-1) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF101828),
        border = BorderStroke(1.dp, borderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 210.dp, max = 330.dp)
            .testTag("whiteboard_corner_editor")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            // Force LTR inside the coordinate canvas so (0,0) is always top-left of the bitmap
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(
                    modifier = Modifier
                        .aspectRatio(imgAspect)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "صورة السبورة الأصلية",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )

                    ComposeCanvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(enabled) {
                                if (!enabled) return@pointerInput
                                detectDragGestures(
                                    onDragStart = { startOffset ->
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        val q = currentQuadState.value
                                        val pts = listOf(
                                            Offset(q.tlX * w, q.tlY * h),
                                            Offset(q.trX * w, q.trY * h),
                                            Offset(q.brX * w, q.brY * h),
                                            Offset(q.blX * w, q.blY * h)
                                        )
                                        var bestIdx = 0
                                        var bestDist = Float.MAX_VALUE
                                        pts.forEachIndexed { idx, pt ->
                                            val d = hypot(startOffset.x - pt.x, startOffset.y - pt.y)
                                            if (d < bestDist) {
                                                bestDist = d
                                                bestIdx = idx
                                            }
                                        }
                                        activeCornerIndex = bestIdx
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val idx = activeCornerIndex
                                        if (idx in 0..3) {
                                            val w = size.width.toFloat().coerceAtLeast(1f)
                                            val h = size.height.toFloat().coerceAtLeast(1f)
                                            val nx = (change.position.x / w).coerceIn(0.01f, 0.99f)
                                            val ny = (change.position.y / h).coerceIn(0.01f, 0.99f)
                                            currentCallbackState.value(idx, nx, ny)
                                        }
                                    },
                                    onDragEnd = { activeCornerIndex = -1 },
                                    onDragCancel = { activeCornerIndex = -1 }
                                )
                            }
                    ) {
                        val w = size.width
                        val h = size.height
                        val p0 = Offset(quad.tlX * w, quad.tlY * h)
                        val p1 = Offset(quad.trX * w, quad.trY * h)
                        val p2 = Offset(quad.brX * w, quad.brY * h)
                        val p3 = Offset(quad.blX * w, quad.blY * h)

                        val quadPath = Path().apply {
                            moveTo(p0.x, p0.y)
                            lineTo(p1.x, p1.y)
                            lineTo(p2.x, p2.y)
                            lineTo(p3.x, p3.y)
                            close()
                        }

                        // Subtle blue highlight inside the detected board quad
                        drawPath(
                            path = quadPath,
                            color = primaryBlue.copy(alpha = 0.14f)
                        )

                        // Crisp white outer halo + primary blue quad border
                        drawPath(
                            path = quadPath,
                            color = Color.White.copy(alpha = 0.85f),
                            style = Stroke(width = 4.5.dp.toPx())
                        )
                        drawPath(
                            path = quadPath,
                            color = primaryBlue,
                            style = Stroke(width = 2.5.dp.toPx())
                        )

                        // Draw the 4 draggable corner handles
                        val corners = listOf(p0, p1, p2, p3)
                        corners.forEachIndexed { idx, pt ->
                            val isActive = activeCornerIndex == idx
                            val outerRadius = if (isActive) 15.dp.toPx() else 12.dp.toPx()
                            val innerRadius = if (isActive) 7.dp.toPx() else 5.5.dp.toPx()

                            drawCircle(
                                color = Color.White,
                                radius = outerRadius + 2.dp.toPx(),
                                center = pt
                            )
                            drawCircle(
                                color = primaryBlue,
                                radius = outerRadius,
                                center = pt
                            )
                            drawCircle(
                                color = Color.White,
                                radius = innerRadius,
                                center = pt
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun loadAndDetectWhiteboardImage(
    context: Context,
    uri: Uri
): Result<WhiteboardLoadedImage> {
    return try {
        val (displayName, metaSize) = resolveUriMetadata(context, uri)
        val exactSize = if (metaSize > 0L) {
            metaSize
        } else {
            runCatching {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    afd.length.takeIf { it > 0L } ?: 0L
                } ?: 0L
            }.getOrDefault(0L)
        }

        val decodedPair = runCatching {
            decodeWhiteboardBitmapWithExif(
                context = context,
                uri = uri,
                maxDimensionPx = 1080
            )
        }.getOrNull() ?: decodeImageThumbnailAlways(
            context = context,
            uri = uri,
            maxDimensionPx = 1080
        )

        val (previewBmp, origDims) = decodedPair
        val origW = origDims.first
        val origH = origDims.second

        val detection = detectWhiteboardQuadOnBitmap(
            bitmap = previewBmp,
            originalWidthPx = origW,
            originalHeightPx = origH
        )

        Result.success(
            WhiteboardLoadedImage(
                displayName = displayName,
                sizeBytes = exactSize,
                originalWidthPx = origW,
                originalHeightPx = origH,
                previewSourceBitmap = previewBmp,
                detection = detection
            )
        )
    } catch (t: Throwable) {
        Result.failure(
            IOException("الصورة المختارة غير مقروءة أو تالفة. يرجى اختيار صورة أخرى.", t)
        )
    }
}

private fun decodeWhiteboardBitmapWithExif(
    context: Context,
    uri: Uri,
    maxDimensionPx: Int
): Pair<Bitmap, Pair<Int, Int>>? {
    val boundsOpts = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
    }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, boundsOpts)
    } ?: return null

    val rawW = boundsOpts.outWidth
    val rawH = boundsOpts.outHeight
    if (rawW <= 0 || rawH <= 0) return null

    var sampleSize = 1
    while ((rawW / sampleSize) > maxDimensionPx * 2 || (rawH / sampleSize) > maxDimensionPx * 2) {
        sampleSize *= 2
    }

    val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, decodeOpts)
    } ?: return null

    val exifMatrix = readExifOrientationMatrix(context, uri)
    val oriented = if (!exifMatrix.isIdentity) {
        val transformed = Bitmap.createBitmap(
            decoded,
            0,
            0,
            decoded.width,
            decoded.height,
            exifMatrix,
            true
        )
        if (transformed !== decoded) {
            decoded.recycle()
        }
        transformed
    } else {
        decoded
    }

    val maxRaw = max(rawW, rawH)
    val orientedIsPortrait = oriented.height >= oriented.width
    val origW = if (orientedIsPortrait) min(rawW, rawH) else maxRaw
    val origH = if (orientedIsPortrait) maxRaw else min(rawW, rawH)

    val maxSide = max(oriented.width, oriented.height)
    val finalBmp = if (maxSide > maxDimensionPx) {
        val ratio = maxDimensionPx.toFloat() / maxSide.toFloat()
        val targetW = (oriented.width * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (oriented.height * ratio).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(oriented, targetW, targetH, true)
        if (scaled !== oriented) {
            oriented.recycle()
        }
        scaled
    } else {
        oriented
    }

    return finalBmp to (origW to origH)
}

/**
 * Automatic on-device whiteboard/paper boundary detector:
 * Analyzes luminance, contrast against outer walls, and Sobel edge gradients to locate the
 * largest bright quadrilateral (or salient board boundary), and also evaluates image resolution
 * and sharpness to emit a helpful Arabic warning if the image is too small or blurry.
 */
private fun detectWhiteboardQuadOnBitmap(
    bitmap: Bitmap,
    originalWidthPx: Int = bitmap.width,
    originalHeightPx: Int = bitmap.height
): WhiteboardDetectionResult {
    val maxAnalysisSide = 220
    val scale = min(1f, maxAnalysisSide.toFloat() / max(bitmap.width, bitmap.height).toFloat())
    val w = (bitmap.width * scale).roundToInt().coerceAtLeast(24)
    val h = (bitmap.height * scale).roundToInt().coerceAtLeast(24)

    val smallBmp = if (w != bitmap.width || h != bitmap.height) {
        Bitmap.createScaledBitmap(bitmap, w, h, true)
    } else {
        bitmap
    }

    val pixels = IntArray(w * h)
    smallBmp.getPixels(pixels, 0, w, 0, 0, w, h)
    if (smallBmp !== bitmap) {
        smallBmp.recycle()
    }

    val lum = IntArray(w * h)
    var sumLum = 0L
    var sumLumSq = 0L

    for (i in pixels.indices) {
        val c = pixels[i]
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        val l = (r * 77 + g * 150 + b * 29) shr 8
        lum[i] = l
        sumLum += l
        sumLumSq += (l * l)
    }

    val totalCount = (w * h).coerceAtLeast(1)
    val meanLum = (sumLum / totalCount).toInt()
    val variance = ((sumLumSq / totalCount) - (meanLum.toLong() * meanLum.toLong())).coerceAtLeast(0L)
    val stdDev = sqrt(variance.toDouble()).toFloat()

    // Compute Sobel gradient magnitude for sharpness & boundary detection
    val grad = IntArray(w * h)
    var sumGrad = 0L
    for (y in 1 until h - 1) {
        val rowOffset = y * w
        for (x in 1 until w - 1) {
            val gx = -lum[(y - 1) * w + (x - 1)] + lum[(y - 1) * w + (x + 1)] -
                2 * lum[rowOffset + (x - 1)] + 2 * lum[rowOffset + (x + 1)] -
                lum[(y + 1) * w + (x - 1)] + lum[(y + 1) * w + (x + 1)]
            val gy = -lum[(y - 1) * w + (x - 1)] - 2 * lum[(y - 1) * w + x] - lum[(y - 1) * w + (x + 1)] +
                lum[(y + 1) * w + (x - 1)] + 2 * lum[(y + 1) * w + x] + lum[(y + 1) * w + (x + 1)]
            val mag = (abs(gx) + abs(gy)).coerceAtMost(1020)
            grad[rowOffset + x] = mag
            sumGrad += mag
        }
    }
    val avgGrad = sumGrad.toFloat() / totalCount.toFloat()

    // Check quality warnings (very small dimensions or blurry/low contrast)
    val qualityWarning = when {
        originalWidthPx < 500 || originalHeightPx < 500 ->
            "تحذير: الصورة المختارة صغيرة جدًا (${originalWidthPx}×${originalHeightPx} بكسل)، قد تظهر الكتابة أقل حدة بعد التكبير."
        stdDev < 12f || avgGrad < 14f ->
            "تحذير: تباين الصورة أو وضوح التركيز منخفض، يُنصح باختيار مستوى تحسين «قوي» لإبراز الكتابة."
        else -> null
    }

    // Estimate outer border luminance to see if a bright board is surrounded by a darker wall
    var borderSum = 0L
    var borderCount = 0
    val borderBand = max(2, min(w, h) / 14)
    for (y in 0 until h) {
        for (x in 0 until w) {
            if (x < borderBand || x >= w - borderBand || y < borderBand || y >= h - borderBand) {
                borderSum += lum[y * w + x]
                borderCount++
            }
        }
    }
    val borderMean = if (borderCount > 0) (borderSum / borderCount).toInt() else meanLum

    // Build foreground mask for the bright board region
    val threshold = max(borderMean + 14, meanLum - (stdDev * 0.15f).roundToInt()).coerceIn(85, 225)
    val mask = BooleanArray(w * h)
    var fgCount = 0

    for (y in 1 until h - 1) {
        for (x in 1 until w - 1) {
            val idx = y * w + x
            if (lum[idx] >= threshold) {
                mask[idx] = true
                fgCount++
            }
        }
    }

    val fgFraction = fgCount.toFloat() / totalCount.toFloat()
    if (fgFraction < 0.12f || fgFraction > 0.94f) {
        // Fallback to edge-projection bounding quad
        val edgeQuad = detectQuadFromEdgeProjections(grad, w, h, avgGrad)
        return if (edgeQuad != null) {
            WhiteboardDetectionResult(
                quad = edgeQuad,
                detectedAutomatically = true,
                qualityWarningAr = qualityWarning
            )
        } else {
            WhiteboardDetectionResult(
                quad = NormalizedQuad.fullFrameInset(0.04f),
                detectedAutomatically = false,
                qualityWarningAr = qualityWarning
            )
        }
    }

    // Find the 4 extreme corners of the bright board mask using directional projections:
    // Top-Left minimizes (x + y), Top-Right maximizes (x - y),
    // Bottom-Right maximizes (x + y), Bottom-Left minimizes (x - y)
    val rowCounts = IntArray(h)
    val colCounts = IntArray(w)
    for (y in 0 until h) {
        for (x in 0 until w) {
            if (mask[y * w + x]) {
                rowCounts[y]++
                colCounts[x]++
            }
        }
    }

    val minRowDensity = (w * 0.18f).roundToInt()
    val minColDensity = (h * 0.18f).roundToInt()

    val minY = (0 until h).firstOrNull { rowCounts[it] >= minRowDensity } ?: 0
    val maxY = (h - 1 downTo 0).firstOrNull { rowCounts[it] >= minRowDensity } ?: (h - 1)
    val minX = (0 until w).firstOrNull { colCounts[it] >= minColDensity } ?: 0
    val maxX = (w - 1 downTo 0).firstOrNull { colCounts[it] >= minColDensity } ?: (w - 1)

    if (maxX - minX < w * 0.25f || maxY - minY < h * 0.25f) {
        return WhiteboardDetectionResult(
            quad = NormalizedQuad.fullFrameInset(0.04f),
            detectedAutomatically = false,
            qualityWarningAr = qualityWarning
        )
    }

    var tlBestScore = Int.MAX_VALUE
    var trBestScore = Int.MIN_VALUE
    var brBestScore = Int.MIN_VALUE
    var blBestScore = Int.MAX_VALUE

    var tlPt = minX to minY
    var trPt = maxX to minY
    var brPt = maxX to maxY
    var blPt = minX to maxY

    for (y in minY..maxY) {
        for (x in minX..maxX) {
            if (!mask[y * w + x]) continue
            // Require local 3x3 neighborhood density so isolated bright specks are ignored
            var neighbors = 0
            for (dy in -1..1) {
                for (dx in -1..1) {
                    val nx = (x + dx).coerceIn(0, w - 1)
                    val ny = (y + dy).coerceIn(0, h - 1)
                    if (mask[ny * w + nx]) neighbors++
                }
            }
            if (neighbors < 6) continue

            val sumXY = x + y
            val diffXY = x - y
            if (sumXY < tlBestScore) {
                tlBestScore = sumXY
                tlPt = x to y
            }
            if (diffXY > trBestScore) {
                trBestScore = diffXY
                trPt = x to y
            }
            if (sumXY > brBestScore) {
                brBestScore = sumXY
                brPt = x to y
            }
            if (diffXY < blBestScore) {
                blBestScore = diffXY
                blPt = x to y
            }
        }
    }

    val quad = NormalizedQuad(
        tlX = (tlPt.first.toFloat() / w.toFloat()).coerceIn(0.02f, 0.48f),
        tlY = (tlPt.second.toFloat() / h.toFloat()).coerceIn(0.02f, 0.48f),
        trX = (trPt.first.toFloat() / w.toFloat()).coerceIn(0.52f, 0.98f),
        trY = (trPt.second.toFloat() / h.toFloat()).coerceIn(0.02f, 0.48f),
        brX = (brPt.first.toFloat() / w.toFloat()).coerceIn(0.52f, 0.98f),
        brY = (brPt.second.toFloat() / h.toFloat()).coerceIn(0.52f, 0.98f),
        blX = (blPt.first.toFloat() / w.toFloat()).coerceIn(0.02f, 0.48f),
        blY = (blPt.second.toFloat() / h.toFloat()).coerceIn(0.52f, 0.98f)
    )

    return WhiteboardDetectionResult(
        quad = quad,
        detectedAutomatically = true,
        qualityWarningAr = qualityWarning
    )
}

private fun detectQuadFromEdgeProjections(
    grad: IntArray,
    w: Int,
    h: Int,
    avgGrad: Float
): NormalizedQuad? {
    val edgeThreshold = (avgGrad * 1.45f).roundToInt().coerceAtLeast(35)
    val rowEdges = IntArray(h)
    val colEdges = IntArray(w)
    for (y in 2 until h - 2) {
        for (x in 2 until w - 2) {
            if (grad[y * w + x] >= edgeThreshold) {
                rowEdges[y]++
                colEdges[x]++
            }
        }
    }

    val topY = (2 until h / 3).maxByOrNull { rowEdges[it] } ?: return null
    val bottomY = (h - 3 downTo (h * 2) / 3).maxByOrNull { rowEdges[it] } ?: return null
    val leftX = (2 until w / 3).maxByOrNull { colEdges[it] } ?: return null
    val rightX = (w - 3 downTo (w * 2) / 3).maxByOrNull { colEdges[it] } ?: return null

    if (rowEdges[topY] < w / 12 && colEdges[leftX] < h / 12) return null

    return NormalizedQuad(
        tlX = (leftX.toFloat() / w.toFloat()).coerceIn(0.02f, 0.45f),
        tlY = (topY.toFloat() / h.toFloat()).coerceIn(0.02f, 0.45f),
        trX = (rightX.toFloat() / w.toFloat()).coerceIn(0.55f, 0.98f),
        trY = (topY.toFloat() / h.toFloat()).coerceIn(0.02f, 0.45f),
        brX = (rightX.toFloat() / w.toFloat()).coerceIn(0.55f, 0.98f),
        brY = (bottomY.toFloat() / h.toFloat()).coerceIn(0.55f, 0.98f),
        blX = (leftX.toFloat() / w.toFloat()).coerceIn(0.02f, 0.45f),
        blY = (bottomY.toFloat() / h.toFloat()).coerceIn(0.55f, 0.98f)
    )
}

/**
 * Applies true 4-corner perspective rectification (homography warp) from the user's 4 corners
 * onto a rectangular destination Bitmap.
 */
internal fun warpPerspectiveQuad(
    source: Bitmap,
    quad: NormalizedQuad,
    maxTargetSidePx: Int
): Bitmap {
    val srcW = source.width.toFloat().coerceAtLeast(1f)
    val srcH = source.height.toFloat().coerceAtLeast(1f)

    val tlX = quad.tlX * srcW
    val tlY = quad.tlY * srcH
    val trX = quad.trX * srcW
    val trY = quad.trY * srcH
    val brX = quad.brX * srcW
    val brY = quad.brY * srcH
    val blX = quad.blX * srcW
    val blY = quad.blY * srcH

    val topLen = hypot(trX - tlX, trY - tlY)
    val bottomLen = hypot(brX - blX, brY - blY)
    val leftLen = hypot(blX - tlX, blY - tlY)
    val rightLen = hypot(brX - trX, brY - trY)

    val rawOutW = max(topLen, bottomLen).coerceAtLeast(64f)
    val rawOutH = max(leftLen, rightLen).coerceAtLeast(64f)

    val maxSide = max(rawOutW, rawOutH)
    val scale = if (maxSide > maxTargetSidePx) {
        maxTargetSidePx.toFloat() / maxSide
    } else {
        1f
    }

    val dstW = (rawOutW * scale).roundToInt().coerceAtLeast(64)
    val dstH = (rawOutH * scale).roundToInt().coerceAtLeast(64)

    val srcPts = floatArrayOf(
        tlX, tlY,
        trX, trY,
        brX, brY,
        blX, blY
    )
    val dstPts = floatArrayOf(
        0f, 0f,
        dstW.toFloat(), 0f,
        dstW.toFloat(), dstH.toFloat(),
        0f, dstH.toFloat()
    )

    val outBmp = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
    val matrix = Matrix()
    val polyOk = matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)

    if (polyOk) {
        val canvas = Canvas(outBmp)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return outBmp
    }

    // Fallback bilinear quad resampling if setPolyToPoly returns false on degenerate quads
    val srcPixels = IntArray(source.width * source.height)
    source.getPixels(srcPixels, 0, source.width, 0, 0, source.width, source.height)
    val dstPixels = IntArray(dstW * dstH)
    val sw = source.width
    val sh = source.height

    for (y in 0 until dstH) {
        val v = y.toFloat() / (dstH - 1).coerceAtLeast(1).toFloat()
        for (x in 0 until dstW) {
            val u = x.toFloat() / (dstW - 1).coerceAtLeast(1).toFloat()
            val topX = tlX + u * (trX - tlX)
            val topY = tlY + u * (trY - tlY)
            val botX = blX + u * (brX - blX)
            val botY = blY + u * (brY - blY)
            val sx = (topX + v * (botX - topX)).roundToInt().coerceIn(0, sw - 1)
            val sy = (topY + v * (botY - topY)).roundToInt().coerceIn(0, sh - 1)
            dstPixels[y * dstW + x] = srcPixels[sy * sw + sx]
        }
    }
    outBmp.setPixels(dstPixels, 0, dstW, 0, 0, dstW, dstH)
    return outBmp
}

/**
 * Local on-device whiteboard enhancer:
 * Uses integral-image (summed-area table) local background illumination normalization
 * to remove uneven lighting, shadows, and camera flash glare, whitens the background
 * completely, and sharpens / boosts writing contrast across 3 selectable levels:
 * - LIGHT: Soft background whitening while preserving colored marker ink.
 * - MEDIUM: Pure white background with strong, crisp dark/colored writing.
 * - STRONG: High-contrast adaptive black-and-white binarization ideal for printing.
 */
internal fun enhanceWhiteboardBitmap(
    source: Bitmap,
    level: WhiteboardEnhanceLevel
): Bitmap {
    val w = source.width
    val h = source.height
    val total = w * h
    if (w <= 0 || h <= 0) return source

    val pixels = IntArray(total)
    source.getPixels(pixels, 0, w, 0, 0, w, h)

    val lum = IntArray(total)
    var lumSum = 0L
    for (i in 0 until total) {
        val c = pixels[i]
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        val l = (r * 77 + g * 150 + b * 29) shr 8
        lum[i] = l
        lumSum += l
    }

    val globalMean = (lumSum / total.coerceAtLeast(1)).toInt()
    // Auto-invert dark blackboards/greenboards with bright chalk so the output always has a white background
    val isDarkBoard = globalMean < 105
    if (isDarkBoard) {
        for (i in 0 until total) {
            lum[i] = 255 - lum[i]
            val c = pixels[i]
            val r = 255 - ((c shr 16) and 0xFF)
            val g = 255 - ((c shr 8) and 0xFF)
            val b = 255 - (c and 0xFF)
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    // Build Integral Image (Summed-Area Table) of luminance for O(1) local background estimation
    val stride = w + 1
    val integral = LongArray((w + 1) * (h + 1))
    for (y in 0 until h) {
        var rowRunningSum = 0L
        val srcRow = y * w
        val intPrevRow = y * stride
        val intCurrRow = (y + 1) * stride
        for (x in 0 until w) {
            rowRunningSum += lum[srcRow + x]
            integral[intCurrRow + x + 1] = integral[intPrevRow + x + 1] + rowRunningSum
        }
    }

    val radius = (min(w, h) / 18).coerceIn(10, 48)
    val outPixels = IntArray(total)

    for (y in 0 until h) {
        val y0 = (y - radius).coerceAtLeast(0)
        val y1 = (y + radius).coerceAtMost(h - 1) + 1
        val rowOffset = y * w

        for (x in 0 until xEnd(w)) {
            val x0 = (x - radius).coerceAtLeast(0)
            val x1 = (x + radius).coerceAtMost(w - 1) + 1
            val area = ((y1 - y0) * (x1 - x0)).coerceAtLeast(1)

            val localSum = integral[y1 * stride + x1] -
                integral[y0 * stride + x1] -
                integral[y1 * stride + x0] +
                integral[y0 * stride + x0]

            val localBg = (localSum / area).toInt().coerceAtLeast(32)
            val idx = rowOffset + x
            val pixelLum = lum[idx]
            // Relative brightness against local background (255 = pure background, < 220 = ink stroke)
            val normLum = ((pixelLum * 255) / localBg).coerceIn(0, 255)

            val c = pixels[idx]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF

            when (level) {
                WhiteboardEnhanceLevel.LIGHT -> {
                    // Gently whiten background above 228 while preserving marker colors on strokes
                    if (normLum >= 232) {
                        outPixels[idx] = 0xFFFFFFFF.toInt()
                    } else {
                        val scale = (255f / localBg.toFloat()) * 1.04f
                        val contrastFactor = if (normLum < 205) 0.82f else 1.0f
                        val nr = (r * scale * contrastFactor).roundToInt().coerceIn(0, 255)
                        val ng = (g * scale * contrastFactor).roundToInt().coerceIn(0, 255)
                        val nb = (b * scale * contrastFactor).roundToInt().coerceIn(0, 255)
                        outPixels[idx] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
                    }
                }

                WhiteboardEnhanceLevel.MEDIUM -> {
                    // Pure white background & crisp dark/colored strokes
                    if (normLum >= 220) {
                        outPixels[idx] = 0xFFFFFFFF.toInt()
                    } else {
                        // S-curve darkening for ink strokes
                        val strokeStrength = ((220 - normLum).toFloat() / 130f).coerceIn(0f, 1f)
                        val darken = (1f - (strokeStrength * 0.72f)).coerceIn(0.10f, 0.95f)
                        val baseScale = 255f / localBg.toFloat()
                        val nr = (r * baseScale * darken).roundToInt().coerceIn(0, 240)
                        val ng = (g * baseScale * darken).roundToInt().coerceIn(0, 240)
                        val nb = (b * baseScale * darken).roundToInt().coerceIn(0, 240)
                        outPixels[idx] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
                    }
                }

                WhiteboardEnhanceLevel.STRONG -> {
                    // High-contrast adaptive B&W with smooth anti-aliased stroke edges
                    val gray = when {
                        normLum >= 216 -> 255
                        normLum <= 165 -> 16
                        else -> {
                            val t = (normLum - 165).toFloat() / (216f - 165f)
                            (16f + t * 239f).roundToInt().coerceIn(16, 255)
                        }
                    }
                    outPixels[idx] = (0xFF shl 24) or (gray shl 16) or (gray shl 8) or gray
                }
            }
        }
    }

    val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    outBmp.setPixels(outPixels, 0, w, 0, 0, w, h)
    return outBmp
}

private inline fun xEnd(w: Int): Int = w

private suspend fun processAndSaveWhiteboardToResala(
    context: Context,
    sourceUri: Uri,
    baseFileName: String,
    quad: NormalizedQuad,
    enhanceLevel: WhiteboardEnhanceLevel,
    outputMode: WhiteboardOutputMode,
    onProgress: (Float, String) -> Unit
): Result<WhiteboardSavedOutcome> {
    val tempDir = File(context.cacheDir, "pdf_tools_temp").apply { mkdirs() }
    val tempPdfFile = File(tempDir, "whiteboard_out_${System.currentTimeMillis()}.pdf")
    val tempPngFile = File(tempDir, "whiteboard_out_${System.currentTimeMillis()}.png")

    return try {
        val usableBytes = tempDir.usableSpace
        if (usableBytes in 1L..(15L * 1024L * 1024L)) {
            return Result.failure(IOException("مساحة التخزين غير كافية لحفظ صورة السبورة."))
        }

        coroutineContext.ensureActive()
        onProgress(0.14f, "جاري فك ترميز الصورة بالدقة الكاملة...")

        val decodedPair = runCatching {
            decodeWhiteboardBitmapWithExif(
                context = context,
                uri = sourceUri,
                maxDimensionPx = 2200
            )
        }.getOrNull() ?: decodeImageThumbnailAlways(
            context = context,
            uri = sourceUri,
            maxDimensionPx = 2200
        )

        val highResSource = decodedPair.first
        var warpedHighRes: Bitmap? = null
        var enhancedHighRes: Bitmap? = null

        try {
            coroutineContext.ensureActive()
            onProgress(0.38f, "جاري تصحيح منظور السبورة واستواء الزوايا الأربع...")
            warpedHighRes = warpPerspectiveQuad(
                source = highResSource,
                quad = quad,
                maxTargetSidePx = 2100
            )
            if (warpedHighRes !== highResSource) {
                highResSource.recycle()
            }

            coroutineContext.ensureActive()
            onProgress(0.64f, "جاري تبييض الخلفية وتوضيح الكتابة (${enhanceLevel.titleAr})...")
            enhancedHighRes = enhanceWhiteboardBitmap(warpedHighRes, enhanceLevel)
            if (enhancedHighRes !== warpedHighRes) {
                warpedHighRes.recycle()
            }

            coroutineContext.ensureActive()
            onProgress(0.84f, "جاري حفظ النتيجة في مجلد رسالة...")

            val timestamp = SimpleDateFormat("yyyy-MM-dd-HH-mm", Locale.US).format(Date())
            var savedPdfOutcome: SavedMergedPdfOutcome? = null
            var savedPngOutcome: SavedMergedPdfOutcome? = null

            if (outputMode == WhiteboardOutputMode.PDF_A4 || outputMode == WhiteboardOutputMode.BOTH) {
                runCatching { PDFBoxResourceLoader.init(context.applicationContext) }
                PDDocument().use { doc ->
                    val imgW = enhancedHighRes.width.toFloat().coerceAtLeast(1f)
                    val imgH = enhancedHighRes.height.toFloat().coerceAtLeast(1f)
                    val isLandscapeBoard = imgW > imgH * 1.08f

                    val a4W = if (isLandscapeBoard) PDRectangle.A4.height else PDRectangle.A4.width
                    val a4H = if (isLandscapeBoard) PDRectangle.A4.width else PDRectangle.A4.height
                    val marginPt = 24f

                    val availW = (a4W - 2f * marginPt).coerceAtLeast(36f)
                    val availH = (a4H - 2f * marginPt).coerceAtLeast(36f)
                    val scale = min(availW / imgW, availH / imgH)
                    val drawW = imgW * scale
                    val drawH = imgH * scale
                    val drawX = marginPt + (availW - drawW) / 2f
                    val drawY = marginPt + (availH - drawH) / 2f

                    val page = PDPage(PDRectangle(a4W, a4H))
                    doc.addPage(page)

                    val pdImage = JPEGFactory.createFromImage(doc, enhancedHighRes, 0.92f)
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
                    return Result.failure(IOException("فشل إنشاء ملف PDF للسبورة."))
                }

                val desiredPdfName = buildResalaToolFileName("سبورة", ".pdf")
                savedPdfOutcome = savePdfFileToResalaFolder(
                    context = context,
                    sourceFile = tempPdfFile,
                    desiredFileName = desiredPdfName
                ).getOrElse { throw it }
            }

            coroutineContext.ensureActive()

            if (outputMode == WhiteboardOutputMode.PNG_IMAGE || outputMode == WhiteboardOutputMode.BOTH) {
                FileOutputStream(tempPngFile).use { fos ->
                    val ok = enhancedHighRes.compress(Bitmap.CompressFormat.PNG, 100, fos)
                    fos.flush()
                    if (!ok) {
                        throw IOException("فشل حفظ صورة PNG للسبورة.")
                    }
                }

                val desiredPngName = buildResalaToolFileName("سبورة", ".png")
                savedPngOutcome = saveImageFileToResalaFolder(
                    context = context,
                    sourceFile = tempPngFile,
                    desiredFileName = desiredPngName,
                    mimeType = "image/png",
                    defaultExtension = ".png"
                ).getOrElse { throw it }
            }

            // Build a lightweight preview bitmap for the success card
            val maxPreviewSide = 720f
            val pScale = min(1f, maxPreviewSide / max(enhancedHighRes.width, enhancedHighRes.height).toFloat())
            val pW = (enhancedHighRes.width * pScale).roundToInt().coerceAtLeast(1)
            val pH = (enhancedHighRes.height * pScale).roundToInt().coerceAtLeast(1)
            val previewCopy = Bitmap.createScaledBitmap(enhancedHighRes, pW, pH, true)

            val primaryOutcome = savedPdfOutcome ?: savedPngOutcome
                ?: return Result.failure(IOException("فشل حفظ الملف في مجلد رسالة."))
            val secondaryOutcome = if (savedPdfOutcome != null) savedPngOutcome else null
            val totalSavedBytes = (savedPdfOutcome?.sizeBytes ?: 0L) + (savedPngOutcome?.sizeBytes ?: 0L)

            onProgress(1f, "تم الحفظ بنجاح")
            Result.success(
                WhiteboardSavedOutcome(
                    primaryFile = primaryOutcome,
                    primaryIsPdf = savedPdfOutcome != null,
                    secondaryFile = secondaryOutcome,
                    totalSavedBytes = totalSavedBytes,
                    folderDisplayPath = "Download/${StorageHelper.APP_FOLDER_NAME}",
                    resultPreviewBitmap = previewCopy
                )
            )
        } finally {
            if (!highResSource.isRecycled) highResSource.recycle()
            if (warpedHighRes != null && !warpedHighRes.isRecycled) warpedHighRes.recycle()
            if (enhancedHighRes != null && !enhancedHighRes.isRecycled) enhancedHighRes.recycle()
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (oom: OutOfMemoryError) {
        Result.failure(
            IOException("نفدت الذاكرة أثناء معالجة الصورة. يرجى المحاولة بصورة أصغر حجمًا.", oom)
        )
    } catch (t: Throwable) {
        val msg = t.message.orEmpty()
        val arabicMsg = when {
            msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true) ||
                msg.contains("مساحة") ->
                "مساحة التخزين غير كافية لحفظ الملف في مجلد رسالة."
            msg.contains("قراءة") || msg.contains("تالفة") ->
                msg
            else ->
                "فشل حفظ الملف في مجلد رسالة. تأكد من سلامة الصورة وتوفر مساحة كافية."
        }
        Result.failure(IOException(arabicMsg, t))
    } finally {
        runCatching { tempPdfFile.delete() }
        runCatching { tempPngFile.delete() }
    }
}
