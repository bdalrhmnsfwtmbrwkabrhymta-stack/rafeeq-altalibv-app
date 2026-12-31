package com.example.studytools.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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
import com.example.studytools.files.FileStorage
import com.example.ui.theme.AlexandriaFontFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import com.hawas.study.dofaati.data.CloudErrorMessages

private data class LoadedBgRemovalSource(
    val displayName: String,
    val sizeBytes: Long,
    val originalWidthPx: Int,
    val originalHeightPx: Int,
    val workingPreviewBitmap: Bitmap,
    val suitabilityWarningAr: String?
)

private data class FloodFillBgRemovalResult(
    val resultBitmap: Bitmap,
    val removedFraction: Float,
    val warningMessageAr: String?
)

internal data class SavedBgRemovalOutcome(
    val savedFile: SavedMergedPdfOutcome,
    val resultPreviewBitmap: Bitmap,
    val removedPercent: Int
)

private class BgRemovalToolException(message: String, cause: Throwable? = null) : IOException(message, cause)

@Composable
internal fun BackgroundRemovalToolScreen(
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

    // User Controls:
    // 1. Color sensitivity slider (0..100, conservative default 16 to preserve subject)
    // 2. Feather edges toggle (default true)
    // 3. Remove small specks / isolated islands toggle (default true)
    var colorSensitivity by rememberSaveable(tool.id) { mutableFloatStateOf(16f) }
    var featherEdges by rememberSaveable(tool.id) { mutableStateOf(true) }
    var removeSmallSpecks by rememberSaveable(tool.id) { mutableStateOf(true) }

    // Undo toggle: when true, restores and displays the untouched original image
    var isUndoneToOriginal by rememberSaveable(tool.id) { mutableStateOf(false) }

    var originalPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var processedPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var removedPercentPreview by remember { mutableIntStateOf(0) }

    var isLoadingSource by remember { mutableStateOf(false) }
    var isProcessingPreview by remember { mutableStateOf(false) }
    var isSavingHighRes by remember { mutableStateOf(false) }
    var progressFraction by remember { mutableFloatStateOf(0f) }
    var progressStageText by remember { mutableStateOf("") }

    var previewJob by remember { mutableStateOf<Job?>(null) }
    var saveJob by remember { mutableStateOf<Job?>(null) }

    var suitabilityWarning by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var savedOutcome by remember { mutableStateOf<SavedBgRemovalOutcome?>(null) }

    fun loadSelectedImage(uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        selectedUri = uri
        errorMessage = null
        savedOutcome = null
        suitabilityWarning = null
        isUndoneToOriginal = false

        // Synchronously decode fast thumbnail & initial preview so thumbnail row and action button update immediately
        val quickMeta = resolveUriMetadata(context, uri)
        val quickDecoded = decodeImageThumbnailAlways(context, uri, maxDimensionPx = 480)
        selectedFileName = quickMeta.first
        selectedFileSize = quickMeta.second
        originalWidthPx = quickDecoded.second.first
        originalHeightPx = quickDecoded.second.second
        originalPreviewBitmap = quickDecoded.first
        processedPreviewBitmap = quickDecoded.first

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
            isLoadingSource = true
            val res = withContext(Dispatchers.IO) {
                loadBgRemovalSourceImage(context, uri)
            }
            isLoadingSource = false
            res.onSuccess { loaded ->
                selectedFileName = loaded.displayName
                selectedFileSize = loaded.sizeBytes
                originalWidthPx = loaded.originalWidthPx
                originalHeightPx = loaded.originalHeightPx
                originalPreviewBitmap = loaded.workingPreviewBitmap
                suitabilityWarning = loaded.suitabilityWarningAr
                selectedImages.clear()
                selectedImages.add(
                    SelectedImageForPdfItem(
                        uri = uri,
                        displayName = loaded.displayName,
                        sizeBytes = loaded.sizeBytes,
                        thumbnail = loaded.workingPreviewBitmap,
                        widthPx = loaded.originalWidthPx,
                        heightPx = loaded.originalHeightPx
                    )
                )
            }
        }
    }

    // Restore from FileToolsSelectionStore / rememberSaveable on entry
    LaunchedEffect(tool.id, savedUriString) {
        val currentSaved = savedUriString ?: FileToolsSelectionStore.getUriStrings(tool.id).firstOrNull()
        if (!currentSaved.isNullOrBlank() && (originalPreviewBitmap == null || selectedImages.isEmpty()) && !isLoadingSource) {
            val parsed = runCatching { Uri.parse(currentSaved) }.getOrNull()
            if (parsed != null) {
                loadSelectedImage(parsed)
            }
        }
    }

    // Live background removal on Dispatchers.Default whenever source or controls change
    LaunchedEffect(
        originalPreviewBitmap,
        colorSensitivity.roundToInt(),
        featherEdges,
        removeSmallSpecks,
        isUndoneToOriginal
    ) {
        val srcBmp = originalPreviewBitmap ?: return@LaunchedEffect
        if (srcBmp.isRecycled) return@LaunchedEffect

        if (isUndoneToOriginal) {
            previewJob?.cancel()
            isProcessingPreview = false
            processedPreviewBitmap = srcBmp
            removedPercentPreview = 0
            return@LaunchedEffect
        }

        // Small debounce for smooth slider dragging
        delay(90)
        previewJob?.cancel()

        val sensitivityInt = colorSensitivity.roundToInt().coerceIn(0, 100)
        val useFeather = featherEdges
        val useRemoveSpecks = removeSmallSpecks

        val job = launch {
            isProcessingPreview = true
            progressFraction = 0.08f
            progressStageText = "جاري تحليل حواف الصورة والتعبئة الفيضية..."
            errorMessage = null

            val result = withContext(Dispatchers.Default) {
                runFloodFillBackgroundRemoval(
                    source = srcBmp,
                    sensitivity = sensitivityInt,
                    featherEdges = useFeather,
                    removeSmallSpecks = useRemoveSpecks,
                    onProgress = { prog, stage ->
                        progressFraction = prog
                        progressStageText = stage
                    }
                )
            }

            isProcessingPreview = false
            result.onSuccess { outcome ->
                processedPreviewBitmap = outcome.resultBitmap
                removedPercentPreview = (outcome.removedFraction * 100f).roundToInt().coerceIn(0, 100)
                suitabilityWarning = outcome.warningMessageAr
            }.onFailure { err ->
                if (err !is CancellationException) {
                    errorMessage = CloudErrorMessages.forLocalFile(err, "حصل خطأ في إزالة الخلفية")
                }
            }
        }
        previewJob = job
    }

    val launchImagePicker = rememberMultipleImagesPickerWithFallback(maxItems = 10) { uris ->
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
        loadSelectedImage(firstUri)
    }

    val isBusy = isLoadingSource || isProcessingPreview || isSavingHighRes
    val isExecuteEnabled = (selectedUri != null || selectedImages.isNotEmpty()) &&
        originalPreviewBitmap != null &&
        !isSavingHighRes &&
        !isUndoneToOriginal &&
        colorSensitivity.roundToInt() > 0
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    LaunchedEffect(isSavingHighRes, savedOutcome, errorMessage) {
        if (isSavingHighRes || savedOutcome != null || errorMessage != null) {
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
                        onClick = { launchImagePicker() },
                        enabled = !isSavingHighRes && !isLoadingSource,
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
                            text = if (selectedUri == null) tool.pickButtonLabelAr else "تغيير الصورة المختارة",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }

                    Button(
                        onClick = {
                            val uri = selectedUri ?: selectedImages.firstOrNull()?.uri ?: return@Button
                            if (isSavingHighRes) return@Button
                            val sensitivityInt = colorSensitivity.roundToInt().coerceIn(0, 100)
                            if (sensitivityInt <= 0) {
                                errorMessage = "لم يتم العثور على خلفية قابلة للإزالة لأن حساسية اللون مضبوطة على 0."
                                return@Button
                            }

                            val useFeather = featherEdges
                            val useSpecks = removeSmallSpecks

                            saveJob = coroutineScope.launch {
                                isSavingHighRes = true
                                progressFraction = 0.05f
                                progressStageText = "جاري تجهيز الصورة عالية الدقة..."
                                errorMessage = null
                                savedOutcome = null

                                val result = withContext(Dispatchers.Default) {
                                    executeAndSaveBackgroundRemovalToResala(
                                        context = context,
                                        sourceUri = uri,
                                        sensitivity = sensitivityInt,
                                        featherEdges = useFeather,
                                        removeSmallSpecks = useSpecks,
                                        onProgress = { prog, stage ->
                                            coroutineScope.launch(Dispatchers.Main) {
                                                progressFraction = prog
                                                progressStageText = stage
                                            }
                                        }
                                    )
                                }

                                isSavingHighRes = false
                                saveJob = null

                                result.onSuccess { outcome ->
                                    savedOutcome = outcome
                                    Toast.makeText(
                                        context,
                                        "تم الحفظ في ${outcome.savedFile.displayPath}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }.onFailure { err ->
                                    if (err !is CancellationException) {
                                        android.util.Log.e("BackgroundRemovalTool", "Save failed", err)
                                        errorMessage = CloudErrorMessages.forLocalFile(err, "فشل حفظ الصورة الشفافة في مجلد رسالة.")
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
                        if (isSavingHighRes) {
                            CircularProgressIndicator(
                                color = palette.primaryBlue,
                                strokeWidth = 2.4.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = "إزالة الخلفية وحفظ PNG شفاف",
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
                        previewJob?.cancel()
                        saveJob?.cancel()
                        isProcessingPreview = false
                        isSavingHighRes = false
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
                    savedOutcome?.let { outcome ->
                        item(key = "remove_bg_success_card_item") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = palette.cardSurface,
                                border = BorderStroke(1.5.dp, Color(0xFF16A34A).copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("remove_bg_success_card")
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
                                                text = "تم حفظ الصورة بخلفية شفافة (PNG) بنجاح",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.5.sp,
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = outcome.savedFile.fileName,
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
                                        CheckerboardTransparencyPreviewBox(
                                            bitmap = outcome.resultPreviewBitmap,
                                            borderSubtle = palette.borderSubtle,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(190.dp)
                                        )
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
                                                text = "حجم الملف: ${FileStorage.formatBytes(outcome.savedFile.sizeBytes)} • نسبة التفريغ: ${outcome.removedPercent}%",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.5.sp,
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = "المسار: ${outcome.savedFile.displayPath}",
                                                fontFamily = AlexandriaFontFamily,
                                                fontSize = 11.5.sp,
                                                color = palette.textSecondary
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                openSavedImageUri(
                                                    context = context,
                                                    uri = outcome.savedFile.openUri,
                                                    mimeType = "image/png"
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
                                                .testTag("remove_bg_open_file_btn")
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
                                                .testTag("remove_bg_open_folder_btn")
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
                        item(key = "remove_bg_error_card_item") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFFFEF2F2),
                                border = BorderStroke(1.dp, Color(0xFFFECACA)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("remove_bg_error_card")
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

                    // Prominent Pre-Save Warning Banner right near the top when excessive area would be cleared or no uniform background is detected
                    suitabilityWarning?.let { warningText ->
                        item(key = "remove_bg_top_warning_card_item") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFFFFFBEB),
                                border = BorderStroke(1.2.dp, Color(0xFFF59E0B)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("remove_bg_warning_card")
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.WarningAmber,
                                        contentDescription = "تنبيه قبل الحفظ",
                                        tint = Color(0xFFD97706),
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = warningText,
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.5.sp,
                                        lineHeight = 19.sp,
                                        color = Color(0xFF92400E)
                                    )
                                }
                            }
                        }
                    }

                    // Real Progress Card at top with Working Cancel Button
                    if (isProcessingPreview || isSavingHighRes) {
                        item(key = "remove_bg_progress_card_item") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = palette.cardSurface,
                                border = BorderStroke(1.dp, palette.primaryBlue.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("remove_bg_progress_card")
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
                                                text = progressStageText.ifBlank { "جاري إزالة الخلفية محليًا..." },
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
                                            previewJob?.cancel()
                                            saveJob?.cancel()
                                            previewJob = null
                                            saveJob = null
                                            isProcessingPreview = false
                                            isSavingHighRes = false
                                            Toast.makeText(
                                                context,
                                                "تم إلغاء معالجة إزالة الخلفية",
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
                                            .testTag("remove_bg_cancel_btn")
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
                                        shape = RoundedCornerShape(12.dp),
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
                                            val thumbBmp = selectedImages.firstOrNull()?.thumbnail ?: originalPreviewBitmap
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
                                                        contentDescription = selectedFileName.ifBlank { "صورة مختارة" },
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
                                                    text = selectedFileName.ifBlank { "صورة مختارة" },
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.5.sp,
                                                    color = palette.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(modifier = Modifier.height(3.dp))
                                                val metaLine = when {
                                                    isLoadingSource -> "جاري تحميل الصورة وفحص الحواف..."
                                                    originalWidthPx > 0 -> "${FileStorage.formatBytes(selectedFileSize)} • الأبعاد: ${originalWidthPx}×${originalHeightPx} بكسل"
                                                    else -> FileStorage.formatBytes(selectedFileSize)
                                                }
                                                Text(
                                                    text = metaLine,
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Medium,
                                                    fontSize = 12.sp,
                                                    color = palette.primaryBlue
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    previewJob?.cancel()
                                                    FileToolsSelectionStore.clear(tool.id)
                                                    selectedImages.clear()
                                                    savedUriString = null
                                                    selectedUri = null
                                                    selectedFileName = ""
                                                    selectedFileSize = 0L
                                                    originalWidthPx = 0
                                                    originalHeightPx = 0
                                                    originalPreviewBitmap = null
                                                    processedPreviewBitmap = null
                                                    suitabilityWarning = null
                                                    errorMessage = null
                                                    savedOutcome = null
                                                },
                                                enabled = !isSavingHighRes,
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .testTag("remove_bg_clear_file_btn")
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

                    // 3) Live Checkerboard Preview Card with "تراجع" (Undo to Original) Button
                    val displayBmp = if (isUndoneToOriginal) originalPreviewBitmap else (processedPreviewBitmap ?: originalPreviewBitmap)
                    if (displayBmp != null && !displayBmp.isRecycled) {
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
                                                text = "معاينة النتيجة فوق شبكة الشفافية",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.5.sp,
                                                color = palette.textPrimary
                                            )
                                            val statusSubtitle = if (isUndoneToOriginal) {
                                                "تم التراجع: تُعرض الآن الصورة الأصلية بدون إزالة الخلفية"
                                            } else {
                                                "تم تفريغ $removedPercentPreview% من مساحة الخلفية المحيطة"
                                            }
                                            Text(
                                                text = statusSubtitle,
                                                fontFamily = AlexandriaFontFamily,
                                                fontSize = 11.5.sp,
                                                color = if (isUndoneToOriginal) palette.textSecondary else palette.primaryBlue
                                            )
                                        }

                                        // Undo / Re-apply button ("تراجع" يعيد الصورة الأصلية)
                                        OutlinedButton(
                                            onClick = {
                                                isUndoneToOriginal = !isUndoneToOriginal
                                                savedOutcome = null
                                            },
                                            enabled = !isSavingHighRes,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                if (isUndoneToOriginal) palette.primaryBlue else palette.borderSubtle
                                            ),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = if (isUndoneToOriginal) palette.primaryBlue else palette.textPrimary
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .heightIn(min = 38.dp)
                                                .testTag("remove_bg_undo_btn")
                                        ) {
                                            Icon(
                                                imageVector = if (isUndoneToOriginal) {
                                                    Icons.Default.AutoFixHigh
                                                } else {
                                                    Icons.AutoMirrored.Filled.Undo
                                                },
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (isUndoneToOriginal) "تطبيق التفريغ" else "تراجع",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }

                                    // Checkerboard canvas + transparent bitmap overlay
                                    CheckerboardTransparencyPreviewBox(
                                        bitmap = displayBmp,
                                        borderSubtle = palette.borderSubtle,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(250.dp)
                                            .testTag("remove_bg_checkerboard_preview")
                                    )
                                }
                            }
                        }
                    }

                    // 4) User Controls Card: Color Sensitivity (0..100), Edge Feathering, Remove Small Specks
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
                                    text = "إعدادات إزالة الخلفية (تعبئة فيضية محلية)",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = palette.textPrimary
                                )

                                // A) Color Sensitivity Slider (0..100)
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "حساسية اللون (تفاوت التعبئة الفيضية)",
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
                                                text = "\u2066${colorSensitivity.roundToInt()} / 100\u2069",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = palette.primaryBlue,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }

                                    Slider(
                                        value = colorSensitivity,
                                        onValueChange = {
                                            colorSensitivity = it
                                            if (isUndoneToOriginal) isUndoneToOriginal = false
                                            savedOutcome = null
                                        },
                                        valueRange = 0f..100f,
                                        enabled = !isSavingHighRes,
                                        colors = SliderDefaults.colors(
                                            thumbColor = palette.primaryBlue,
                                            activeTrackColor = palette.primaryBlue,
                                            inactiveTrackColor = palette.chipSurface
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("remove_bg_sensitivity_slider")
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "0 (دقيق جدًا)",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 11.sp,
                                            color = palette.textSecondary
                                        )
                                        Text(
                                            text = "50 (متوازن)",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 11.sp,
                                            color = palette.textSecondary
                                        )
                                        Text(
                                            text = "100 (تفاوت واسع)",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 11.sp,
                                            color = palette.textSecondary
                                        )
                                    }
                                }

                                HorizontalDivider(color = palette.borderSubtle)

                                // B) Feather Edges Toggle ("تنقية الحواف")
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = palette.chipSurface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (featherEdges) palette.primaryBlue.copy(alpha = 0.45f) else palette.borderSubtle
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(enabled = !isSavingHighRes) {
                                            featherEdges = !featherEdges
                                            if (isUndoneToOriginal) isUndoneToOriginal = false
                                            savedOutcome = null
                                        }
                                        .testTag("remove_bg_feather_toggle")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "تنقية الحواف (Feather)",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.5.sp,
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = "تنعيم بسيط لحواف العنصر المفرّغ لمنع التعرّج الحاد",
                                                fontFamily = AlexandriaFontFamily,
                                                fontSize = 11.5.sp,
                                                color = palette.textSecondary
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Switch(
                                            checked = featherEdges,
                                            onCheckedChange = {
                                                featherEdges = it
                                                if (isUndoneToOriginal) isUndoneToOriginal = false
                                                savedOutcome = null
                                            },
                                            enabled = !isSavingHighRes,
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = Color.White,
                                                checkedTrackColor = palette.primaryBlue
                                            )
                                        )
                                    }
                                }

                                // C) Remove Small Specks Toggle ("إزالة البقع الصغيرة")
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = palette.chipSurface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (removeSmallSpecks) palette.primaryBlue.copy(alpha = 0.45f) else palette.borderSubtle
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(enabled = !isSavingHighRes) {
                                            removeSmallSpecks = !removeSmallSpecks
                                            if (isUndoneToOriginal) isUndoneToOriginal = false
                                            savedOutcome = null
                                        }
                                        .testTag("remove_bg_specks_toggle")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "إزالة البقع الصغيرة",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.5.sp,
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = "تنظيف الجزر والبقع المعزولة المتبقية في الخلفية الشفافة",
                                                fontFamily = AlexandriaFontFamily,
                                                fontSize = 11.5.sp,
                                                color = palette.textSecondary
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Switch(
                                            checked = removeSmallSpecks,
                                            onCheckedChange = {
                                                removeSmallSpecks = it
                                                if (isUndoneToOriginal) isUndoneToOriginal = false
                                                savedOutcome = null
                                            },
                                            enabled = !isSavingHighRes,
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = Color.White,
                                                checkedTrackColor = palette.primaryBlue
                                            )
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

/**
 * Renders a classic transparency checkerboard pattern behind the given ARGB_8888 Bitmap.
 */
@Composable
private fun CheckerboardTransparencyPreviewBox(
    bitmap: Bitmap,
    borderSubtle: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.White,
        border = BorderStroke(1.dp, borderSubtle),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                val cellSize = 14.dp.toPx().coerceAtLeast(8f)
                val cols = ceil(size.width / cellSize).toInt()
                val rows = ceil(size.height / cellSize).toInt()
                val lightCell = Color(0xFFFFFFFF)
                val darkCell = Color(0xFFE4E7EC)

                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val isDark = (r + c) % 2 == 1
                        drawRect(
                            color = if (isDark) darkCell else lightCell,
                            topLeft = Offset(c * cellSize, r * cellSize),
                            size = Size(cellSize, cellSize)
                        )
                    }
                }
            }

            if (!bitmap.isRecycled) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "معاينة الصورة المفرغة",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                )
            }
        }
    }
}

private fun loadBgRemovalSourceImage(
    context: Context,
    uri: Uri
): Result<LoadedBgRemovalSource> {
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
            decodeBgRemovalBitmapWithExif(
                context = context,
                uri = uri,
                maxDimensionPx = 920
            )
        }.getOrNull() ?: decodeImageThumbnailAlways(
            context = context,
            uri = uri,
            maxDimensionPx = 920
        )

        val (previewBmp, origDims) = decodedPair
        val origW = origDims.first
        val origH = origDims.second
        val megapixels = (origW.toLong() * origH.toLong()) / 1_000_000f

        // Check if image is very large or has an overly complex/non-uniform border
        val borderComplexity = evaluateBorderColorVariance(previewBmp)
        val suitabilityWarning = when {
            megapixels > 12f || max(origW, origH) > 4000 ->
                "تنبيه: الصورة المختارة كبيرة جدًا (${origW}×${origH} بكسل)، سيتم تحسين أبعادها تلقائيًا لضمان سرعة المعالجة دون استهلاك مفرط للذاكرة."
            borderComplexity > 68f ->
                "تنبيه: حواف الصورة تحتوي على ألوان متعددة ومتباينة، قد تحتاج إلى ضبط شريط «حساسية اللون» بدقة."
            else -> null
        }

        Result.success(
            LoadedBgRemovalSource(
                displayName = displayName,
                sizeBytes = exactSize,
                originalWidthPx = origW,
                originalHeightPx = origH,
                workingPreviewBitmap = previewBmp,
                suitabilityWarningAr = suitabilityWarning
            )
        )
    } catch (t: Throwable) {
        Result.failure(
            BgRemovalToolException("الصورة المختارة غير مقروءة أو تالفة. يرجى اختيار صورة أخرى.", t)
        )
    }
}

private fun decodeBgRemovalBitmapWithExif(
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
    val minRaw = min(rawW, rawH)
    val origW = if (oriented.height >= oriented.width) minRaw else maxRaw
    val origH = if (oriented.height >= oriented.width) maxRaw else minRaw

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
    } else if (!oriented.isMutable || oriented.config != Bitmap.Config.ARGB_8888) {
        val copy = oriented.copy(Bitmap.Config.ARGB_8888, true)
        if (copy !== oriented) oriented.recycle()
        copy
    } else {
        oriented
    }

    return finalBmp to (origW to origH)
}

private fun evaluateBorderColorVariance(bitmap: Bitmap): Float {
    val w = bitmap.width
    val h = bitmap.height
    if (w < 4 || h < 4) return 0f

    var sumR = 0L
    var sumG = 0L
    var sumB = 0L
    var sumSqR = 0L
    var sumSqG = 0L
    var sumSqB = 0L
    var count = 0

    fun sample(px: Int) {
        val r = (px shr 16) and 0xFF
        val g = (px shr 8) and 0xFF
        val b = px and 0xFF
        sumR += r
        sumG += g
        sumB += b
        sumSqR += r * r
        sumSqG += g * g
        sumSqB += b * b
        count++
    }

    for (x in 0 until w step 2) {
        sample(bitmap.getPixel(x, 0))
        sample(bitmap.getPixel(x, h - 1))
    }
    for (y in 1 until h - 1 step 2) {
        sample(bitmap.getPixel(0, y))
        sample(bitmap.getPixel(w - 1, y))
    }

    if (count <= 1) return 0f
    val meanR = sumR.toFloat() / count
    val meanG = sumG.toFloat() / count
    val meanB = sumB.toFloat() / count

    val varR = (sumSqR.toFloat() / count - meanR * meanR).coerceAtLeast(0f)
    val varG = (sumSqG.toFloat() / count - meanG * meanG).coerceAtLeast(0f)
    val varB = (sumSqB.toFloat() / count - meanB * meanB).coerceAtLeast(0f)

    return sqrt(((varR + varG + varB) / 3f).toDouble()).toFloat()
}

/**
 * 100% On-device border-seeded Flood Fill background removal:
 * 1. Seeds BFS flood fill from the perimeter pixels of the image, propagating across connected
 *    pixels whose perceptual RGB color distance from their seed border color and immediate neighbor
 *    is within the tolerance derived from `sensitivity` (0..100).
 * 2. Optionally removes small isolated foreground specks (`removeSmallSpecks`) surrounded by
 *    removed background using connected-component labeling.
 * 3. Optionally applies edge feathering (`featherEdges`) along the alpha boundary for smooth anti-aliased edges.
 */
private suspend fun runFloodFillBackgroundRemoval(
    source: Bitmap,
    sensitivity: Int,
    featherEdges: Boolean,
    removeSmallSpecks: Boolean,
    onProgress: (Float, String) -> Unit
): Result<FloodFillBgRemovalResult> {
    val w = source.width
    val h = source.height
    val totalPixels = w * h
    if (w < 2 || h < 2) {
        return Result.failure(BgRemovalToolException("أبعاد الصورة صغيرة جدًا ولا تصلح للمعالجة."))
    }

    if (sensitivity <= 0) {
        val copy = source.copy(Bitmap.Config.ARGB_8888, true)
        return Result.success(
            FloodFillBgRemovalResult(
                resultBitmap = copy,
                removedFraction = 0f,
                warningMessageAr = null
            )
        )
    }

    coroutineContext.ensureActive()
    onProgress(0.15f, "جاري قراءة ألوان حواف الصورة...")

    val pixels = IntArray(totalPixels)
    source.getPixels(pixels, 0, w, 0, 0, w, h)

    // Convert 1..100 sensitivity into conservative squared RGB color distance thresholds
    // so that default settings (sensitivity ~16) preserve the main subject and only remove
    // uniform/near-uniform background connected to the image edges.
    val normS = (sensitivity.coerceIn(1, 100) / 100f)
    val anchorChannelTol = 5f + (normS * normS * 42f) + (normS * 16f)
    val anchorDistSqMax = (anchorChannelTol * anchorChannelTol * 3.0f).roundToInt().coerceAtLeast(48)

    val stepChannelTol = 3f + (normS * 16f)
    val stepDistSqMax = (stepChannelTol * stepChannelTol * 3.0f).roundToInt().coerceAtLeast(24)

    // Sample the 4 outer edges to find the dominant/median border background color
    // and measure border color uniformity (RMS deviation from median).
    val borderSamples = mutableListOf<Int>()
    val stepSample = max(1, min(w, h) / 40)
    for (x in 0 until w step stepSample) {
        borderSamples.add(pixels[x])
        borderSamples.add(pixels[(h - 1) * w + x])
    }
    for (y in 0 until h step stepSample) {
        borderSamples.add(pixels[y * w])
        borderSamples.add(pixels[y * w + (w - 1)])
    }

    val sortedR = borderSamples.map { (it shr 16) and 0xFF }.sorted()
    val sortedG = borderSamples.map { (it shr 8) and 0xFF }.sorted()
    val sortedB = borderSamples.map { it and 0xFF }.sorted()
    val midIdx = (borderSamples.size / 2).coerceAtLeast(0)
    val medianBorderColor = if (borderSamples.isNotEmpty()) {
        (0xFF shl 24) or (sortedR[midIdx] shl 16) or (sortedG[midIdx] shl 8) or sortedB[midIdx]
    } else {
        pixels[0]
    }

    var borderDistSqSum = 0.0
    var matchingBorderSampleCount = 0
    val borderSeedToleranceSq = (anchorDistSqMax * 1.15f).roundToInt().coerceAtLeast(64)
    for (sample in borderSamples) {
        val dSq = colorDistanceSq(sample, medianBorderColor)
        borderDistSqSum += dSq.toDouble()
        if (dSq <= borderSeedToleranceSq) {
            matchingBorderSampleCount++
        }
    }
    val borderRmsDist = kotlin.math.sqrt(borderDistSqSum / borderSamples.size.coerceAtLeast(1).toDouble())
    val uniformBorderRatio = matchingBorderSampleCount.toFloat() / borderSamples.size.coerceAtLeast(1).toFloat()
    val hasUniformBackgroundBorder = uniformBorderRatio >= 0.45f && borderRmsDist <= 68.0

    val isBackground = BooleanArray(totalPixels)
    val queue = IntArray(totalPixels)

    fun runBfsPass(effectiveAnchorSq: Int, effectiveStepSq: Int, effectiveSeedTolSq: Int): Int {
        java.util.Arrays.fill(isBackground, false)
        var qHead = 0
        var qTail = 0

        fun trySeedBorderPixel(idx: Int) {
            if (isBackground[idx]) return
            val pxColor = pixels[idx]
            if (colorDistanceSq(pxColor, medianBorderColor) <= effectiveSeedTolSq) {
                isBackground[idx] = true
                queue[qTail++] = idx
            }
        }

        // Seed top & bottom edges that match the dominant border color
        for (x in 0 until w) {
            trySeedBorderPixel(x)
            trySeedBorderPixel((h - 1) * w + x)
        }
        // Seed left & right edges that match the dominant border color
        for (y in 1 until h - 1) {
            trySeedBorderPixel(y * w)
            trySeedBorderPixel(y * w + (w - 1))
        }

        // Central subject protection zone (inner 60% of width and height):
        // tighten tolerance inside the subject zone so flood fill stops at low-contrast subject edges.
        val innerMinX = (w * 0.20f).toInt()
        val innerMaxX = (w * 0.80f).toInt()
        val innerMinY = (h * 0.20f).toInt()
        val innerMaxY = (h * 0.80f).toInt()
        val innerAnchorSq = (effectiveAnchorSq * 0.58f).roundToInt().coerceAtLeast(36)
        val innerStepSq = (effectiveStepSq * 0.62f).roundToInt().coerceAtLeast(18)

        while (qHead < qTail) {
            val currIdx = queue[qHead++]
            val cx = currIdx % w
            val cy = currIdx / w
            val currColor = pixels[currIdx]

            fun tryVisitNeighbor(nIdx: Int, nx: Int, ny: Int) {
                if (isBackground[nIdx]) return
                val nColor = pixels[nIdx]
                val inCenterBox = nx in innerMinX..innerMaxX && ny in innerMinY..innerMaxY
                val maxAnchor = if (inCenterBox) innerAnchorSq else effectiveAnchorSq
                val maxStep = if (inCenterBox) innerStepSq else effectiveStepSq
                if (colorDistanceSq(nColor, medianBorderColor) <= maxAnchor &&
                    colorDistanceSq(nColor, currColor) <= maxStep
                ) {
                    isBackground[nIdx] = true
                    queue[qTail++] = nIdx
                }
            }

            if (cx > 0) tryVisitNeighbor(currIdx - 1, cx - 1, cy)
            if (cx < w - 1) tryVisitNeighbor(currIdx + 1, cx + 1, cy)
            if (cy > 0) tryVisitNeighbor(currIdx - w, cx, cy - 1)
            if (cy < h - 1) tryVisitNeighbor(currIdx + w, cx, cy + 1)
        }

        return qTail
    }

    coroutineContext.ensureActive()
    onProgress(0.42f, "جاري تنفيذ التعبئة الفيضية (Flood Fill) من الحواف...")

    var removedByBfs = runBfsPass(
        effectiveAnchorSq = anchorDistSqMax,
        effectiveStepSq = stepDistSqMax,
        effectiveSeedTolSq = borderSeedToleranceSq
    )
    var initialFraction = removedByBfs.toFloat() / totalPixels.coerceAtLeast(1).toFloat()
    var autoClampedExcessiveClear = false

    // If the flood fill would wipe >= 82% of the image (e.g., an ordinary low-contrast photo or high sensitivity),
    // automatically step down the threshold to preserve the subject instead of wiping the whole image blank.
    if (initialFraction >= 0.82f) {
        autoClampedExcessiveClear = true
        val tighterAnchor = (anchorDistSqMax * 0.35f).roundToInt().coerceAtLeast(36)
        val tighterStep = (stepDistSqMax * 0.45f).roundToInt().coerceAtLeast(18)
        val tighterSeed = (borderSeedToleranceSq * 0.40f).roundToInt().coerceAtLeast(36)
        removedByBfs = runBfsPass(
            effectiveAnchorSq = tighterAnchor,
            effectiveStepSq = tighterStep,
            effectiveSeedTolSq = tighterSeed
        )
        initialFraction = removedByBfs.toFloat() / totalPixels.coerceAtLeast(1).toFloat()

        // If even the tighter pass clears >= 85% (meaning the entire image is a single flat color),
        // protect the central subject region so the preview never turns 100% blank.
        if (initialFraction >= 0.85f) {
            val keepMinX = (w * 0.22f).toInt()
            val keepMaxX = (w * 0.78f).toInt()
            val keepMinY = (h * 0.22f).toInt()
            val keepMaxY = (h * 0.78f).toInt()
            for (y in keepMinY..keepMaxY) {
                val rowOff = y * w
                for (x in keepMinX..keepMaxX) {
                    isBackground[rowOff + x] = false
                }
            }
        }
    }

    // Optional: Remove small isolated foreground specks / islands surrounded by background
    if (removeSmallSpecks) {
        coroutineContext.ensureActive()
        onProgress(0.68f, "جاري إزالة البقع والجزر المعزولة الصغيرة...")
        removeIsolatedForegroundIslands(
            isBackground = isBackground,
            w = w,
            h = h,
            queueBuffer = queue
        )
    }

    // Build initial alpha channel (0 for background, 255 for foreground)
    val alphaChannel = IntArray(totalPixels)
    var bgCount = 0
    for (i in 0 until totalPixels) {
        if (isBackground[i]) {
            alphaChannel[i] = 0
            bgCount++
        } else {
            val origAlpha = (pixels[i] ushr 24) and 0xFF
            alphaChannel[i] = origAlpha
        }
    }

    // Optional: Feather edges along the foreground/background boundary
    val finalAlpha = if (featherEdges) {
        coroutineContext.ensureActive()
        onProgress(0.84f, "جاري تنقية وتنعيم الحواف (Feather)...")
        featherBoundaryAlpha(alphaChannel, w, h)
    } else {
        alphaChannel
    }

    val outPixels = IntArray(totalPixels)
    for (i in 0 until totalPixels) {
        val a = finalAlpha[i].coerceIn(0, 255)
        if (a == 0) {
            outPixels[i] = 0x00000000
        } else {
            val rgb = pixels[i] and 0x00FFFFFF
            outPixels[i] = (a shl 24) or rgb
        }
    }

    val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    outBmp.setPixels(outPixels, 0, w, 0, 0, w, h)

    val removedFraction = bgCount.toFloat() / totalPixels.coerceAtLeast(1).toFloat()
    val warningAr = when {
        autoClampedExcessiveClear || removedFraction >= 0.72f ->
            "تحذير قبل الحفظ: سيتم مسح مساحة كبيرة من الصورة (${(removedFraction * 100).roundToInt()}%) لأن ألوان العنصر قريبة من الخلفية. تم تقييد المسح لحماية العنصر الأساسي؛ يُنصح بتقليل شريط «حساسية اللون»."
        !hasUniformBackgroundBorder && removedFraction < 0.15f ->
            "تنبيه قبل الحفظ: لم يتم رصد خلفية موحّدة على حواف هذه الصورة (صورة فوتوغرافية متعددة الألوان). هذه الأداة تعمل بأفضل شكل مع الصور ذات الخلفية الموحّدة أو الورق."
        removedFraction < 0.015f ->
            "تنبيه قبل الحفظ: لم يتم اكتشاف خلفية موحّدة قابلة للإزالة بالحساسية الحالية؛ جرّب رفع شريط «حساسية اللون» قليلًا."
        else -> null
    }

    onProgress(1f, "اكتملت المعاينة")
    return Result.success(
        FloodFillBgRemovalResult(
            resultBitmap = outBmp,
            removedFraction = removedFraction,
            warningMessageAr = warningAr
        )
    )
}

private inline fun colorDistanceSq(c1: Int, c2: Int): Int {
    val dr = ((c1 shr 16) and 0xFF) - ((c2 shr 16) and 0xFF)
    val dg = ((c1 shr 8) and 0xFF) - ((c2 shr 8) and 0xFF)
    val db = (c1 and 0xFF) - (c2 and 0xFF)
    return dr * dr + dg * dg + db * db
}

/**
 * Connected-component filter that removes tiny isolated foreground islands (specks)
 * smaller than 0.35% of the image area while preserving the main subject(s).
 */
private fun removeIsolatedForegroundIslands(
    isBackground: BooleanArray,
    w: Int,
    h: Int,
    queueBuffer: IntArray
) {
    val total = w * h
    val visitedFg = BooleanArray(total)
    val maxSpeckArea = (total * 0.0035f).roundToInt().coerceIn(12, 1800)

    for (startIdx in 0 until total) {
        if (isBackground[startIdx] || visitedFg[startIdx]) continue

        var qHead = 0
        var qTail = 0
        visitedFg[startIdx] = true
        queueBuffer[qTail++] = startIdx

        while (qHead < qTail) {
            val curr = queueBuffer[qHead++]
            val cx = curr % w
            val cy = curr / w

            if (cx > 0) {
                val n = curr - 1
                if (!isBackground[n] && !visitedFg[n]) {
                    visitedFg[n] = true
                    queueBuffer[qTail++] = n
                }
            }
            if (cx < w - 1) {
                val n = curr + 1
                if (!isBackground[n] && !visitedFg[n]) {
                    visitedFg[n] = true
                    queueBuffer[qTail++] = n
                }
            }
            if (cy > 0) {
                val n = curr - w
                if (!isBackground[n] && !visitedFg[n]) {
                    visitedFg[n] = true
                    queueBuffer[qTail++] = n
                }
            }
            if (cy < h - 1) {
                val n = curr + w
                if (!isBackground[n] && !visitedFg[n]) {
                    visitedFg[n] = true
                    queueBuffer[qTail++] = n
                }
            }
        }

        // If this connected foreground component is a tiny isolated speck, mark it as background
        if (qTail <= maxSpeckArea) {
            for (i in 0 until qTail) {
                isBackground[queueBuffer[i]] = true
            }
        }
    }
}

/**
 * Applies a subtle 3x3 feathering filter strictly along foreground boundary pixels adjacent
 * to transparent background pixels so edges appear smooth and anti-aliased.
 */
private fun featherBoundaryAlpha(
    alpha: IntArray,
    w: Int,
    h: Int
): IntArray {
    val out = alpha.copyOf()
    for (y in 1 until h - 1) {
        val row = y * w
        for (x in 1 until w - 1) {
            val idx = row + x
            val centerA = alpha[idx]
            if (centerA == 0) continue

            // Check if this foreground pixel touches any transparent background neighbor
            val touchesBg = alpha[idx - 1] == 0 ||
                alpha[idx + 1] == 0 ||
                alpha[idx - w] == 0 ||
                alpha[idx + w] == 0 ||
                alpha[idx - w - 1] == 0 ||
                alpha[idx - w + 1] == 0 ||
                alpha[idx + w - 1] == 0 ||
                alpha[idx + w + 1] == 0

            if (touchesBg) {
                val sum3x3 = alpha[idx - w - 1] + (alpha[idx - w] * 2) + alpha[idx - w + 1] +
                    (alpha[idx - 1] * 2) + (centerA * 4) + (alpha[idx + 1] * 2) +
                    alpha[idx + w - 1] + (alpha[idx + w] * 2) + alpha[idx + w + 1]
                out[idx] = (sum3x3 / 16).coerceIn(0, 255)
            }
        }
    }
    return out
}

private suspend fun executeAndSaveBackgroundRemovalToResala(
    context: Context,
    sourceUri: Uri,
    sensitivity: Int,
    featherEdges: Boolean,
    removeSmallSpecks: Boolean,
    onProgress: (Float, String) -> Unit
): Result<SavedBgRemovalOutcome> {
    val tempDir = File(context.cacheDir, "pdf_tools_temp").apply { mkdirs() }
    val tempPngFile = File(tempDir, "bg_removed_${System.currentTimeMillis()}.png")

    return try {
        val usableBytes = tempDir.usableSpace
        if (usableBytes in 1L..(15L * 1024L * 1024L)) {
            return Result.failure(BgRemovalToolException("مساحة التخزين غير كافية لحفظ الصورة الشفافة."))
        }

        coroutineContext.ensureActive()
        onProgress(0.10f, "جاري فك ترميز الصورة بالدقة الكاملة...")

        val decodedPair = withContext(Dispatchers.IO) {
            runCatching {
                decodeBgRemovalBitmapWithExif(
                    context = context,
                    uri = sourceUri,
                    maxDimensionPx = 2000
                )
            }.getOrNull() ?: decodeImageThumbnailAlways(
                context = context,
                uri = sourceUri,
                maxDimensionPx = 2000
            )
        }

        val highResSource = decodedPair.first
        try {
            val removalRes = runFloodFillBackgroundRemoval(
                source = highResSource,
                sensitivity = sensitivity,
                featherEdges = featherEdges,
                removeSmallSpecks = removeSmallSpecks,
                onProgress = { prog, stage ->
                    onProgress(0.12f + prog * 0.72f, stage)
                }
            ).getOrElse { throw it }

            val removedPercent = (removalRes.removedFraction * 100f).roundToInt().coerceIn(0, 100)

            // Verify actual opaque foreground pixels so we NEVER save a blank or near-blank PNG behind a success card
            val outW = removalRes.resultBitmap.width
            val outH = removalRes.resultBitmap.height
            val outTotal = (outW * outH).coerceAtLeast(1)
            val checkPixels = IntArray(outTotal)
            removalRes.resultBitmap.getPixels(checkPixels, 0, outW, 0, 0, outW, outH)
            var opaqueForegroundCount = 0
            for (px in checkPixels) {
                if (((px ushr 24) and 0xFF) >= 32) {
                    opaqueForegroundCount++
                }
            }
            val foregroundFraction = opaqueForegroundCount.toFloat() / outTotal.toFloat()

            if (removalRes.removedFraction >= 0.88f || foregroundFraction < 0.08f) {
                removalRes.resultBitmap.recycle()
                return Result.failure(
                    BgRemovalToolException(
                        "تم إيقاف الحفظ لمنع حفظ صورة فارغة: الإعدادات الحالية تمسح العنصر الأساسي (${removedPercent}% من الصورة). يرجى تقليل «حساسية اللون» للحفاظ على العنصر."
                    )
                )
            }

            if (removalRes.removedFraction < 0.003f) {
                removalRes.resultBitmap.recycle()
                return Result.failure(
                    BgRemovalToolException(
                        "لم يتم اكتشاف خلفية موحّدة قابلة للإزالة في هذه الصورة بالحساسية الحالية. جرّب زيادة شريط «حساسية اللون» قليلًا أو اختر صورة ذات خلفية موحّدة."
                    )
                )
            }

            coroutineContext.ensureActive()
            onProgress(0.90f, "جاري حفظ صورة PNG شفافة في مجلد رسالة...")

            val savedOutcome = withContext(Dispatchers.IO) {
                FileOutputStream(tempPngFile).use { fos ->
                    val ok = removalRes.resultBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                    fos.flush()
                    if (!ok) {
                        throw BgRemovalToolException("فشل ترميز وحفظ صورة PNG الشفافة.")
                    }
                }

                if (!tempPngFile.exists() || tempPngFile.length() <= 0L) {
                    throw BgRemovalToolException("فشل حفظ الصورة في مجلد رسالة.")
                }

                val desiredFileName = buildResalaToolFileName("بدون-خلفية", ".png")

                saveImageFileToResalaFolder(
                    context = context,
                    sourceFile = tempPngFile,
                    desiredFileName = desiredFileName,
                    mimeType = "image/png",
                    defaultExtension = ".png"
                ).getOrElse { throw it }
            }

            // Create a lightweight preview bitmap for the success card
            val maxThumbSide = 720f
            val scale = min(
                1f,
                maxThumbSide / max(removalRes.resultBitmap.width, removalRes.resultBitmap.height).toFloat()
            )
            val pW = (removalRes.resultBitmap.width * scale).roundToInt().coerceAtLeast(1)
            val pH = (removalRes.resultBitmap.height * scale).roundToInt().coerceAtLeast(1)
            val previewBmp = Bitmap.createScaledBitmap(removalRes.resultBitmap, pW, pH, true)
            if (previewBmp !== removalRes.resultBitmap) {
                removalRes.resultBitmap.recycle()
            }

            onProgress(1f, "تم الحفظ بنجاح")
            Result.success(
                SavedBgRemovalOutcome(
                    savedFile = savedOutcome,
                    resultPreviewBitmap = previewBmp,
                    removedPercent = removedPercent
                )
            )
        } finally {
            if (!highResSource.isRecycled) {
                highResSource.recycle()
            }
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (oom: OutOfMemoryError) {
        Result.failure(
            BgRemovalToolException("نفدت الذاكرة أثناء معالجة الصورة. يرجى تجربة صورة بأبعاد أصغر.", oom)
        )
    } catch (t: Throwable) {
        val msg = t.message.orEmpty()
        val arabicMsg = when {
            t is BgRemovalToolException && msg.isNotBlank() -> msg
            msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true) ||
                msg.contains("مساحة") ->
                "مساحة التخزين غير كافية لحفظ الصورة الشفافة في مجلد رسالة."
            else ->
                "فشل حفظ الصورة في مجلد رسالة. تأكد من سلامة الصورة وتوفر مساحة تخزين كافية."
        }
        Result.failure(BgRemovalToolException(arabicMsg, t))
    } finally {
        runCatching { tempPngFile.delete() }
    }
}
