package com.example.studytools.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.studytools.files.FileStorage
import com.example.ui.theme.AlexandriaFontFamily
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import com.hawas.study.dofaati.data.CloudErrorMessages

enum class MixedMergeItemKind(val badgeAr: String) {
    IMAGE("صورة"),
    PDF("PDF")
}

enum class MixedMergePageSizeOption(
    val titleAr: String,
    val subtitleAr: String
) {
    A4(
        titleAr = "مقاس A4",
        subtitleAr = "وضع الصور في صفحة A4 قياسية مع توسيطها"
    ),
    ORIGINAL_IMAGE(
        titleAr = "حجم كل صورة كما هي",
        subtitleAr = "كل صورة تأخذ أبعادها الأصلية دون تغيير"
    )
}

enum class MixedMergeOrientationOption(
    val titleAr: String,
    val subtitleAr: String
) {
    PORTRAIT(
        titleAr = "عمودي",
        subtitleAr = "طولي قياسي للوثائق والملازم"
    ),
    LANDSCAPE(
        titleAr = "أفقي",
        subtitleAr = "عرضي مناسب للسبورات والشرائح"
    )
}

enum class MixedMergeMarginOption(
    val titleAr: String,
    val subtitleAr: String,
    val marginPt: Float
) {
    NONE(
        titleAr = "بدون هوامش",
        subtitleAr = "ملء مساحة الصفحة بالكامل (0 سم)",
        marginPt = 0f
    ),
    SMALL(
        titleAr = "هوامش صغيرة",
        subtitleAr = "إطار أنيق حول الصورة (1 سم)",
        marginPt = 28.35f
    )
}

enum class MixedMergeImageQualityOption(
    val titleAr: String,
    val subtitleAr: String,
    val jpegQuality: Float,
    val maxDimensionPx: Int
) {
    LOW(
        titleAr = "منخفضة",
        subtitleAr = "حجم ملف صغير وسرعة مشاركة",
        jpegQuality = 0.62f,
        maxDimensionPx = 1400
    ),
    MEDIUM(
        titleAr = "متوسطة",
        subtitleAr = "توازن مثالي بين الوضوح والحجم",
        jpegQuality = 0.82f,
        maxDimensionPx = 1900
    ),
    HIGH(
        titleAr = "عالية",
        subtitleAr = "أقصى وضوح للنصوص والتفاصيل",
        jpegQuality = 0.94f,
        maxDimensionPx = 2400
    )
}

internal data class MixedMergeInputItem(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val displayName: String,
    val kind: MixedMergeItemKind,
    val sizeBytes: Long,
    val pdfPageCount: Int = 1,
    val imageWidthPx: Int = 0,
    val imageHeightPx: Int = 0,
    val thumbnail: Bitmap? = null
)

internal data class MixedMergeOutcome(
    val savedFile: SavedMergedPdfOutcome,
    val totalPageCount: Int,
    val mergedItemsCount: Int
)

private class MixedMergeException(message: String, cause: Throwable? = null) : IOException(message, cause)

@Composable
internal fun MergeFilesToolScreen(
    tool: FileToolItem,
    palette: FileToolsPalette,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var savedUriStrings by rememberSaveable(tool.id) {
        mutableStateOf(FileToolsSelectionStore.getUriStrings(tool.id))
    }
    val selectedItems = remember(tool.id) { mutableStateListOf<MixedMergeInputItem>() }
    var isLoadingItems by remember { mutableStateOf(false) }

    // Merge options (Defaults: A4, PORTRAIT, SMALL margins, MEDIUM quality)
    var pageSizeModeName by rememberSaveable(tool.id) {
        mutableStateOf(MixedMergePageSizeOption.A4.name)
    }
    val pageSizeMode = remember(pageSizeModeName) {
        runCatching { MixedMergePageSizeOption.valueOf(pageSizeModeName) }
            .getOrDefault(MixedMergePageSizeOption.A4)
    }

    var orientationModeName by rememberSaveable(tool.id) {
        mutableStateOf(MixedMergeOrientationOption.PORTRAIT.name)
    }
    val orientationMode = remember(orientationModeName) {
        runCatching { MixedMergeOrientationOption.valueOf(orientationModeName) }
            .getOrDefault(MixedMergeOrientationOption.PORTRAIT)
    }

    var marginOptionName by rememberSaveable(tool.id) {
        mutableStateOf(MixedMergeMarginOption.SMALL.name)
    }
    val marginOption = remember(marginOptionName) {
        runCatching { MixedMergeMarginOption.valueOf(marginOptionName) }
            .getOrDefault(MixedMergeMarginOption.SMALL)
    }

    var qualityOptionName by rememberSaveable(tool.id) {
        mutableStateOf(MixedMergeImageQualityOption.MEDIUM.name)
    }
    val qualityOption = remember(qualityOptionName) {
        runCatching { MixedMergeImageQualityOption.valueOf(qualityOptionName) }
            .getOrDefault(MixedMergeImageQualityOption.MEDIUM)
    }

    // Execution & Progress state
    var isMerging by remember { mutableStateOf(false) }
    var currentFileIndex by remember { mutableIntStateOf(0) }
    var totalFilesToMerge by remember { mutableIntStateOf(0) }
    var currentFileNameInProgress by remember { mutableStateOf("") }
    var progressFraction by remember { mutableFloatStateOf(0f) }
    var mergeJob by remember { mutableStateOf<Job?>(null) }

    var errorMessage by remember { mutableStateOf<String?>(null) }
    var mergeOutcome by remember { mutableStateOf<MixedMergeOutcome?>(null) }

    fun syncSelectedItemsToStore() {
        val currentUris = selectedItems.map { it.uri.toString() }
        savedUriStrings = currentUris
        FileToolsSelectionStore.setUriStrings(tool.id, currentUris)
    }

    fun appendAndInspectUris(uris: List<Uri>, persistToStore: Boolean) {
        if (uris.isEmpty()) return
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        if (persistToStore) {
            savedUriStrings = FileToolsSelectionStore.appendUris(context, tool.id, uris)
        }
        errorMessage = null
        mergeOutcome = null

        val loadedItems = mutableListOf<MixedMergeInputItem>()
        var firstError: String? = null

        for (uri in uris) {
            val res = inspectMixedFileUri(context, uri)
            res.onSuccess { item ->
                loadedItems.add(item)
            }.onFailure { err ->
                if (firstError == null) {
                    firstError = CloudErrorMessages.forLocalFile(err, "حصل خطأ في دمج الملفات")
                }
            }
        }

        if (loadedItems.isNotEmpty()) {
            selectedItems.addAll(loadedItems)
            syncSelectedItemsToStore()
        } else if (persistToStore) {
            syncSelectedItemsToStore()
        }

        if (firstError != null) {
            errorMessage = firstError
        }
    }

    LaunchedEffect(tool.id, savedUriStrings) {
        val initialUris = savedUriStrings.ifEmpty { FileToolsSelectionStore.getUriStrings(tool.id) }
        if (initialUris.isNotEmpty() && selectedItems.isEmpty() && !isLoadingItems) {
            val parsed = initialUris.mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
            if (parsed.isNotEmpty()) {
                appendAndInspectUris(parsed, persistToStore = false)
            }
        }
    }

    val launchPrimaryImagesPicker = rememberMultipleImagesPickerWithFallback(maxItems = 50) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            appendAndInspectUris(uris, persistToStore = true)
        }
    }

    val totalResultingPages = remember(selectedItems.size, selectedItems.toList()) {
        selectedItems.sumOf { item ->
            when (item.kind) {
                MixedMergeItemKind.IMAGE -> 1
                MixedMergeItemKind.PDF -> item.pdfPageCount.coerceAtLeast(1)
            }
        }
    }

    val imagesCount = remember(selectedItems.size, selectedItems.toList()) {
        selectedItems.count { it.kind == MixedMergeItemKind.IMAGE }
    }
    val pdfsCount = remember(selectedItems.size, selectedItems.toList()) {
        selectedItems.count { it.kind == MixedMergeItemKind.PDF }
    }

    val isExecuteEnabled = selectedItems.isNotEmpty() && !isMerging
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    LaunchedEffect(isMerging, mergeOutcome, errorMessage) {
        if (isMerging || mergeOutcome != null || errorMessage != null) {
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
                            launchPrimaryImagesPicker()
                        },
                        enabled = !isMerging && !isLoadingItems,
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
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (selectedItems.isEmpty()) tool.pickButtonLabelAr else "إضافة المزيد من الصور أو ملفات PDF",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }

                    Button(
                        onClick = {
                            if (selectedItems.isEmpty()) {
                                errorMessage = "القائمة فارغة. يرجى اختيار صور أو ملفات PDF أولًا."
                                return@Button
                            }
                            if (isMerging) return@Button

                            val orderedList = selectedItems.toList()
                            val chosenPageSize = pageSizeMode
                            val chosenOrientation = orientationMode
                            val chosenMargin = marginOption
                            val chosenQuality = qualityOption

                            mergeJob = coroutineScope.launch {
                                isMerging = true
                                errorMessage = null
                                mergeOutcome = null
                                totalFilesToMerge = orderedList.size
                                currentFileIndex = 1
                                currentFileNameInProgress = orderedList.firstOrNull()?.displayName.orEmpty()
                                progressFraction = 0.03f

                                val result = withContext(Dispatchers.IO) {
                                    mergeMixedFilesWithPdfBoxToResala(
                                        context = context,
                                        items = orderedList,
                                        pageSizeOption = chosenPageSize,
                                        orientationOption = chosenOrientation,
                                        marginOption = chosenMargin,
                                        qualityOption = chosenQuality,
                                        onFileProgress = { fileIdx, totalFiles, fileName ->
                                            coroutineScope.launch(Dispatchers.Main) {
                                                currentFileIndex = fileIdx
                                                totalFilesToMerge = totalFiles
                                                currentFileNameInProgress = fileName
                                                progressFraction = fileIdx.toFloat() / max(1, totalFiles).toFloat()
                                            }
                                        }
                                    )
                                }

                                isMerging = false
                                mergeJob = null

                                result.onSuccess { outcome ->
                                    mergeOutcome = outcome
                                    Toast.makeText(
                                        context,
                                        "تم الحفظ في ${outcome.savedFile.displayPath}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }.onFailure { err ->
                                    if (err !is CancellationException) {
                                        android.util.Log.e("MergeFilesTool", "Merge failed", err)
                                        errorMessage = CloudErrorMessages.forLocalFile(err, "حدث خطأ أثناء دمج الصور وملفات PDF.")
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
                        if (isMerging) {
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
                        if (isMerging) {
                            mergeJob?.cancel()
                            isMerging = false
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
                    mergeOutcome?.let { outcome ->
                        item(key = "merge_files_success_card_item") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = palette.cardSurface,
                                border = BorderStroke(1.5.dp, Color(0xFF16A34A).copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("merge_files_success_card")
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
                                                text = "تم دمج الصور وملفات PDF بنجاح",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.5.sp,
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = outcome.savedFile.fileName,
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.5.sp,
                                                color = palette.primaryBlue,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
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
                                                text = "عدد الصفحات: ${outcome.totalPageCount} صفحة • الحجم: ${FileStorage.formatBytes(outcome.savedFile.sizeBytes)}",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.5.sp,
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = "المسار: ${outcome.savedFile.displayPath}",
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
                                            onClick = {
                                                openPdfUri(context, outcome.savedFile.openUri)
                                            },
                                            shape = RoundedCornerShape(16.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = palette.primaryBlue,
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("merge_files_open_pdf_btn")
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
                                                .testTag("merge_files_open_folder_btn")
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

                    // Error Message Banner at top
                    errorMessage?.let { err ->
                        item(key = "merge_files_error_card_item") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFFFEF2F2),
                                border = BorderStroke(1.dp, Color(0xFFFECACA)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("merge_files_error_card")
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

                    // Real Progress Bar at top
                    if (isMerging) {
                        item(key = "merge_files_progress_card_item") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = palette.cardSurface,
                                border = BorderStroke(1.dp, palette.primaryBlue.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("merge_files_progress_card")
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
                                            Column {
                                                Text(
                                                    text = if (totalFilesToMerge > 0) {
                                                        "جاري دمج الملف $currentFileIndex من $totalFilesToMerge"
                                                    } else {
                                                        "جاري تجهيز الملفات للدمج..."
                                                    },
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.5.sp,
                                                    color = palette.textPrimary
                                                )
                                                if (currentFileNameInProgress.isNotBlank()) {
                                                    Text(
                                                        text = currentFileNameInProgress,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontSize = 11.5.sp,
                                                        color = palette.textSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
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
                                            mergeJob?.cancel()
                                            mergeJob = null
                                            isMerging = false
                                            Toast.makeText(
                                                context,
                                                "تم إلغاء عملية دمج الملفات",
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
                                            .testTag("merge_files_cancel_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Cancel,
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "إلغاء الدمج",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 1) Hero Card + Summary Badge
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

                                Spacer(modifier = Modifier.height(12.dp))

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = palette.chipSurface,
                                    border = BorderStroke(1.dp, palette.borderSubtle)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.MergeType,
                                            contentDescription = null,
                                            tint = palette.primaryBlue,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        val summaryText = when {
                                            isLoadingItems -> "جاري قراءة الملفات وتجهيز المعاينة..."
                                            selectedItems.isEmpty() -> "لم يتم اختيار أي ملفات بعد (يدعم JPG وPNG وWebP وPDF)"
                                            else -> "تم اختيار ${selectedItems.size} عنصر ($imagesCount صورة • $pdfsCount ملف PDF) • إجمالي $totalResultingPages صفحة"
                                        }
                                        Text(
                                            text = summaryText,
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = if (selectedItems.isNotEmpty() || isLoadingItems) {
                                                palette.primaryBlue
                                            } else {
                                                palette.textSecondary
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 2) Selected Mixed Files List with Thumbnail, Type Badge, Size, Page Count & Reordering
                    if (selectedItems.isNotEmpty()) {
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
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text(
                                                text = "قائمة الملفات المختارة (${selectedItems.size})",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.5.sp,
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = "رتّب العناصر بالأزرار ليتم دمجها بنفس الترتيب في الملف النهائي",
                                                fontFamily = AlexandriaFontFamily,
                                                fontSize = 11.5.sp,
                                                color = palette.textSecondary
                                            )
                                        }

                                        TextButton(
                                            onClick = {
                                                selectedItems.clear()
                                                FileToolsSelectionStore.clear(tool.id)
                                                savedUriStrings = emptyList()
                                                mergeOutcome = null
                                                errorMessage = null
                                            },
                                            enabled = !isMerging,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.testTag("merge_files_clear_all_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteSweep,
                                                contentDescription = null,
                                                tint = Color(0xFFDC2626),
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "مسح الكل",
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = Color(0xFFDC2626)
                                            )
                                        }
                                    }

                                    selectedItems.forEachIndexed { index, item ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = palette.chipSurface,
                                            border = BorderStroke(1.dp, palette.borderSubtle),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("merge_files_item_$index")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                // Order badge
                                                Box(
                                                    modifier = Modifier
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .background(palette.primaryBlue.copy(alpha = 0.14f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = "${index + 1}",
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.sp,
                                                        color = palette.primaryBlue
                                                    )
                                                }

                                                Spacer(modifier = Modifier.width(10.dp))

                                                // Real thumbnail
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = Color.White,
                                                    border = BorderStroke(1.dp, palette.borderSubtle),
                                                    modifier = Modifier.size(width = 54.dp, height = 68.dp)
                                                ) {
                                                    val thumb = item.thumbnail
                                                    if (thumb != null && !thumb.isRecycled) {
                                                        Image(
                                                            bitmap = thumb.asImageBitmap(),
                                                            contentDescription = item.displayName,
                                                            contentScale = if (item.kind == MixedMergeItemKind.IMAGE) {
                                                                ContentScale.Crop
                                                            } else {
                                                                ContentScale.Fit
                                                            },
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    } else {
                                                        Box(
                                                            modifier = Modifier.fillMaxSize(),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Icon(
                                                                imageVector = if (item.kind == MixedMergeItemKind.PDF) {
                                                                    Icons.Default.PictureAsPdf
                                                                } else {
                                                                    Icons.Default.Image
                                                                },
                                                                contentDescription = null,
                                                                tint = palette.primaryBlue,
                                                                modifier = Modifier.size(24.dp)
                                                            )
                                                        }
                                                    }
                                                }

                                                Spacer(modifier = Modifier.width(10.dp))

                                                // Name, Type chip, Size, Page count
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = item.displayName,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = palette.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )

                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        val badgeBg = if (item.kind == MixedMergeItemKind.PDF) {
                                                            palette.primaryBlue.copy(alpha = 0.14f)
                                                        } else {
                                                            Color(0xFF0284C7).copy(alpha = 0.14f)
                                                        }
                                                        val badgeFg = if (item.kind == MixedMergeItemKind.PDF) {
                                                            palette.primaryBlue
                                                        } else {
                                                            Color(0xFF0284C7)
                                                        }
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = badgeBg
                                                        ) {
                                                            Text(
                                                                text = item.kind.badgeAr,
                                                                fontFamily = AlexandriaFontFamily,
                                                                fontWeight = FontWeight.Bold,
                                                                fontSize = 10.5.sp,
                                                                color = badgeFg,
                                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                            )
                                                        }

                                                        val detailsText = if (item.kind == MixedMergeItemKind.PDF) {
                                                            "${FileStorage.formatBytes(item.sizeBytes)} • ${item.pdfPageCount} صفحة"
                                                        } else {
                                                            val dims = if (item.imageWidthPx > 0 && item.imageHeightPx > 0) {
                                                                " • ${item.imageWidthPx}×${item.imageHeightPx}"
                                                            } else {
                                                                ""
                                                            }
                                                            "${FileStorage.formatBytes(item.sizeBytes)}$dims"
                                                        }

                                                        Text(
                                                            text = detailsText,
                                                            fontFamily = AlexandriaFontFamily,
                                                            fontSize = 11.5.sp,
                                                            color = palette.textSecondary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }

                                                // Move Up, Move Down, Delete buttons
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    IconButton(
                                                        onClick = {
                                                            if (index > 0) {
                                                                val moved = selectedItems.removeAt(index)
                                                                selectedItems.add(index - 1, moved)
                                                                syncSelectedItemsToStore()
                                                                mergeOutcome = null
                                                            }
                                                        },
                                                        enabled = !isMerging && index > 0,
                                                        modifier = Modifier
                                                            .size(34.dp)
                                                            .testTag("merge_files_move_up_$index")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.KeyboardArrowUp,
                                                            contentDescription = "تحريك لأعلى",
                                                            tint = if (index > 0) palette.primaryBlue else palette.disabledText,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }

                                                    IconButton(
                                                        onClick = {
                                                            if (index < selectedItems.lastIndex) {
                                                                val moved = selectedItems.removeAt(index)
                                                                selectedItems.add(index + 1, moved)
                                                                syncSelectedItemsToStore()
                                                                mergeOutcome = null
                                                            }
                                                        },
                                                        enabled = !isMerging && index < selectedItems.lastIndex,
                                                        modifier = Modifier
                                                            .size(34.dp)
                                                            .testTag("merge_files_move_down_$index")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.KeyboardArrowDown,
                                                            contentDescription = "تحريك لأسفل",
                                                            tint = if (index < selectedItems.lastIndex) palette.primaryBlue else palette.disabledText,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }

                                                    IconButton(
                                                        onClick = {
                                                            selectedItems.removeAt(index)
                                                            syncSelectedItemsToStore()
                                                            mergeOutcome = null
                                                        },
                                                        enabled = !isMerging,
                                                        modifier = Modifier
                                                            .size(34.dp)
                                                            .testTag("merge_files_delete_$index")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Close,
                                                            contentDescription = "حذف العنصر",
                                                            tint = Color(0xFFDC2626),
                                                            modifier = Modifier.size(18.dp)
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

                    // 3) Merge Options Card: Page Size, Orientation, Margins, Image Quality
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
                                    text = "خيارات الدمج وتنسيق صفحات الصور",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = palette.textPrimary
                                )

                                // A) Page Size (A4 or Original Image Size)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "حجم الصفحة للصور",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = palette.textPrimary
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        MixedMergePageSizeOption.entries.forEach { option ->
                                            val isSelected = pageSizeMode == option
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
                                                    .clickable(enabled = !isMerging) {
                                                        pageSizeModeName = option.name
                                                        mergeOutcome = null
                                                    }
                                                    .testTag("merge_files_size_${option.name.lowercase()}")
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Text(
                                                        text = option.titleAr,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.5.sp,
                                                        color = if (isSelected) palette.primaryBlue else palette.textPrimary
                                                    )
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

                                // B) Page Orientation (Portrait / Landscape)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "اتجاه الصفحة",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = palette.textPrimary
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        MixedMergeOrientationOption.entries.forEach { option ->
                                            val isSelected = orientationMode == option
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
                                                    .clickable(enabled = !isMerging) {
                                                        orientationModeName = option.name
                                                        mergeOutcome = null
                                                    }
                                                    .testTag("merge_files_orientation_${option.name.lowercase()}")
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Text(
                                                        text = option.titleAr,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.5.sp,
                                                        color = if (isSelected) palette.primaryBlue else palette.textPrimary
                                                    )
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

                                // C) Margins (None or Small)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "الهوامش",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = palette.textPrimary
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        MixedMergeMarginOption.entries.forEach { option ->
                                            val isSelected = marginOption == option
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
                                                    .clickable(enabled = !isMerging) {
                                                        marginOptionName = option.name
                                                        mergeOutcome = null
                                                    }
                                                    .testTag("merge_files_margin_${option.name.lowercase()}")
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Text(
                                                        text = option.titleAr,
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.5.sp,
                                                        color = if (isSelected) palette.primaryBlue else palette.textPrimary
                                                    )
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

                                // D) Image Compression Quality (Low / Medium / High)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "جودة ضغط الصور",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = palette.textPrimary
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        MixedMergeImageQualityOption.entries.forEach { option ->
                                            val isSelected = qualityOption == option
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
                                                    .clickable(enabled = !isMerging) {
                                                        qualityOptionName = option.name
                                                        mergeOutcome = null
                                                    }
                                                    .testTag("merge_files_quality_${option.name.lowercase()}")
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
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

private fun detectMixedItemKind(context: Context, uri: Uri, displayName: String): MixedMergeItemKind {
    val mime = runCatching { context.contentResolver.getType(uri).orEmpty() }.getOrDefault("")
    if (mime.equals("application/pdf", ignoreCase = true) || displayName.endsWith(".pdf", ignoreCase = true)) {
        return MixedMergeItemKind.PDF
    }
    if (mime.startsWith("image/", ignoreCase = true) ||
        displayName.endsWith(".jpg", ignoreCase = true) ||
        displayName.endsWith(".jpeg", ignoreCase = true) ||
        displayName.endsWith(".png", ignoreCase = true) ||
        displayName.endsWith(".webp", ignoreCase = true)
    ) {
        return MixedMergeItemKind.IMAGE
    }
    // Inspect first bytes if MIME is generic
    val isPdfSignature = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val buf = ByteArray(16)
            val read = stream.read(buf)
            read >= 4 && String(buf, 0, read, Charsets.ISO_8859_1).contains("%PDF-")
        } ?: false
    }.getOrDefault(false)

    return if (isPdfSignature) MixedMergeItemKind.PDF else MixedMergeItemKind.IMAGE
}

private fun inspectMixedFileUri(
    context: Context,
    uri: Uri
): Result<MixedMergeInputItem> {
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

    val kind = detectMixedItemKind(context, uri, displayName)

    return when (kind) {
        MixedMergeItemKind.PDF -> inspectPdfItemForMixedMerge(context, uri, displayName, exactSize)
        MixedMergeItemKind.IMAGE -> inspectImageItemForMixedMerge(context, uri, displayName, exactSize)
    }
}

private fun inspectPdfItemForMixedMerge(
    context: Context,
    uri: Uri,
    displayName: String,
    fallbackSizeBytes: Long
): Result<MixedMergeInputItem> {
    val tempDir = File(context.cacheDir, "pdf_tools_temp").apply { mkdirs() }
    val tempFile = File(tempDir, "mixed_inspect_${System.currentTimeMillis()}_${UUID.randomUUID()}.pdf")

    return try {
        val copied = copyStreamToFile(context, uri, tempFile)
        if (copied <= 0L) {
            return Result.failure(MixedMergeException("ملف PDF المختار ($displayName) فارغ أو تالف."))
        }

        val hasPdfHeader = runCatching {
            FileInputStream(tempFile).use { fis ->
                val header = ByteArray(512)
                val read = fis.read(header)
                read >= 4 && String(header, 0, read, Charsets.ISO_8859_1).contains("%PDF-")
            }
        }.getOrDefault(false)

        if (!hasPdfHeader) {
            return Result.failure(MixedMergeException("الملف ($displayName) تالف أو ليس ملف PDF صالحًا."))
        }

        ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) {
                    return Result.failure(MixedMergeException("ملف PDF ($displayName) لا يحتوي على صفحات صالحة."))
                }
                val thumbBmp = renderer.openPage(0).use { page ->
                    val wPt = page.width.coerceAtLeast(1)
                    val hPt = page.height.coerceAtLeast(1)
                    val maxSide = 240f
                    val scale = (maxSide / max(wPt, hPt).toFloat()).coerceIn(0.4f, 1.8f)
                    val bmpW = (wPt * scale).roundToInt().coerceAtLeast(1)
                    val bmpH = (hPt * scale).roundToInt().coerceAtLeast(1)

                    val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    canvas.drawColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }

                Result.success(
                    MixedMergeInputItem(
                        uri = uri,
                        displayName = displayName,
                        kind = MixedMergeItemKind.PDF,
                        sizeBytes = if (fallbackSizeBytes > 0L) fallbackSizeBytes else copied,
                        pdfPageCount = count,
                        thumbnail = thumbBmp
                    )
                )
            }
        }
    } catch (sec: SecurityException) {
        Result.failure(
            MixedMergeException(
                "ملف PDF ($displayName) محمي بكلمة سر. يرجى فك حمايته أولًا قبل الدمج.",
                sec
            )
        )
    } catch (t: Throwable) {
        val msg = t.message.orEmpty()
        val arabicError = if (msg.contains("password", ignoreCase = true) || msg.contains("encrypted", ignoreCase = true)) {
            "ملف PDF ($displayName) محمي بكلمة سر. يرجى فك حمايته أولًا قبل الدمج."
        } else {
            "ملف PDF ($displayName) تالف أو غير قابل للقراءة."
        }
        Result.failure(MixedMergeException(arabicError, t))
    } finally {
        runCatching { tempFile.delete() }
    }
}

private fun inspectImageItemForMixedMerge(
    context: Context,
    uri: Uri,
    displayName: String,
    sizeBytes: Long
): Result<MixedMergeInputItem> {
    val decoded = runCatching {
        decodeMixedImageWithExif(
            context = context,
            uri = uri,
            maxDimensionPx = 240
        )
    }.getOrNull() ?: decodeImageThumbnailAlways(
        context = context,
        uri = uri,
        maxDimensionPx = 240
    )

    val (thumbBmp, dims) = decoded
    return Result.success(
        MixedMergeInputItem(
            uri = uri,
            displayName = displayName,
            kind = MixedMergeItemKind.IMAGE,
            sizeBytes = sizeBytes,
            pdfPageCount = 1,
            imageWidthPx = dims.first,
            imageHeightPx = dims.second,
            thumbnail = thumbBmp
        )
    )
}

private fun decodeMixedImageWithExif(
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

    val maxSide = max(oriented.width, oriented.height)
    val finalBitmap = if (maxSide > maxDimensionPx) {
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

    return finalBitmap to (oriented.width to oriented.height)
}

private fun copyStreamToFile(context: Context, uri: Uri, destination: File): Long {
    val input = context.contentResolver.openInputStream(uri)
        ?: throw IOException("تعذر فتح الملف المختار للقراءة.")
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

private suspend fun mergeMixedFilesWithPdfBoxToResala(
    context: Context,
    items: List<MixedMergeInputItem>,
    pageSizeOption: MixedMergePageSizeOption,
    orientationOption: MixedMergeOrientationOption,
    marginOption: MixedMergeMarginOption,
    qualityOption: MixedMergeImageQualityOption,
    onFileProgress: (fileIndex: Int, totalFiles: Int, fileName: String) -> Unit
): Result<MixedMergeOutcome> {
    if (items.isEmpty()) {
        return Result.failure(MixedMergeException("القائمة فارغة. يرجى اختيار صور أو ملفات PDF أولًا."))
    }

    val tempDir = File(context.cacheDir, "pdf_tools_temp").apply { mkdirs() }
    val tempOutFile = File(tempDir, "mixed_merge_out_${System.currentTimeMillis()}.pdf")
    val tempSourceFiles = mutableListOf<File>()
    val openedSourceDocs = mutableListOf<PDDocument>()

    return try {
        val usableBytes = tempDir.usableSpace
        if (usableBytes in 1L..(15L * 1024L * 1024L)) {
            return Result.failure(MixedMergeException("مساحة التخزين غير كافية لإتمام دمج وحفظ الملف."))
        }

        runCatching { PDFBoxResourceLoader.init(context.applicationContext) }

        val totalFiles = items.size
        val marginPt = marginOption.marginPt
        var totalMergedPages: Int

        PDDocument().use { outDoc ->
            for ((index, item) in items.withIndex()) {
                coroutineContext.ensureActive()
                onFileProgress(index + 1, totalFiles, item.displayName)

                when (item.kind) {
                    MixedMergeItemKind.IMAGE -> {
                        val decodedPair = runCatching {
                            decodeMixedImageWithExif(
                                context = context,
                                uri = item.uri,
                                maxDimensionPx = qualityOption.maxDimensionPx
                            )
                        }.getOrNull() ?: decodeImageThumbnailAlways(
                            context = context,
                            uri = item.uri,
                            maxDimensionPx = qualityOption.maxDimensionPx
                        )

                        val orientedBitmap = decodedPair.first
                        val rgbBitmap = Bitmap.createBitmap(
                            orientedBitmap.width,
                            orientedBitmap.height,
                            Bitmap.Config.ARGB_8888
                        )

                        try {
                            val canvas = Canvas(rgbBitmap)
                            canvas.drawColor(android.graphics.Color.WHITE)
                            canvas.drawBitmap(orientedBitmap, 0f, 0f, null)
                            orientedBitmap.recycle()

                            val imgW = rgbBitmap.width.toFloat().coerceAtLeast(1f)
                            val imgH = rgbBitmap.height.toFloat().coerceAtLeast(1f)

                            val pageRect: PDRectangle
                            val drawX: Float
                            val drawY: Float
                            val drawW: Float
                            val drawH: Float

                            when (pageSizeOption) {
                                MixedMergePageSizeOption.A4 -> {
                                    val baseW = PDRectangle.A4.width   // 595.28 pt
                                    val baseH = PDRectangle.A4.height  // 841.89 pt
                                    val pageW = if (orientationOption == MixedMergeOrientationOption.PORTRAIT) baseW else baseH
                                    val pageH = if (orientationOption == MixedMergeOrientationOption.PORTRAIT) baseH else baseW
                                    pageRect = PDRectangle(pageW, pageH)

                                    val effectiveMargin = min(marginPt, min(pageW, pageH) * 0.35f)
                                    val availW = (pageW - 2f * effectiveMargin).coerceAtLeast(36f)
                                    val availH = (pageH - 2f * effectiveMargin).coerceAtLeast(36f)

                                    val scale = min(availW / imgW, availH / imgH)
                                    drawW = imgW * scale
                                    drawH = imgH * scale
                                    drawX = effectiveMargin + (availW - drawW) / 2f
                                    drawY = effectiveMargin + (availH - drawH) / 2f
                                }

                                MixedMergePageSizeOption.ORIGINAL_IMAGE -> {
                                    val maxSidePt = 842f
                                    val baseScale = maxSidePt / max(imgW, imgH)
                                    val rawContentW = (imgW * baseScale).coerceAtLeast(36f)
                                    val rawContentH = (imgH * baseScale).coerceAtLeast(36f)

                                    val pageW: Float
                                    val pageH: Float
                                    if (orientationOption == MixedMergeOrientationOption.LANDSCAPE && rawContentH > rawContentW) {
                                        pageW = rawContentH + (2f * marginPt)
                                        pageH = rawContentW + (2f * marginPt)
                                    } else if (orientationOption == MixedMergeOrientationOption.PORTRAIT && rawContentW > rawContentH) {
                                        pageW = rawContentW + (2f * marginPt)
                                        pageH = rawContentH + (2f * marginPt)
                                    } else {
                                        pageW = rawContentW + (2f * marginPt)
                                        pageH = rawContentH + (2f * marginPt)
                                    }

                                    pageRect = PDRectangle(pageW, pageH)
                                    val availW = (pageW - 2f * marginPt).coerceAtLeast(36f)
                                    val availH = (pageH - 2f * marginPt).coerceAtLeast(36f)
                                    val scale = min(availW / imgW, availH / imgH)
                                    drawW = imgW * scale
                                    drawH = imgH * scale
                                    drawX = marginPt + (availW - drawW) / 2f
                                    drawY = marginPt + (availH - drawH) / 2f
                                }
                            }

                            val page = PDPage(pageRect)
                            outDoc.addPage(page)

                            val pdImage = JPEGFactory.createFromImage(
                                outDoc,
                                rgbBitmap,
                                qualityOption.jpegQuality
                            )
                            PDPageContentStream(
                                outDoc,
                                page,
                                PDPageContentStream.AppendMode.OVERWRITE,
                                true,
                                true
                            ).use { contentStream ->
                                contentStream.drawImage(pdImage, drawX, drawY, drawW, drawH)
                            }
                        } finally {
                            if (!rgbBitmap.isRecycled) {
                                rgbBitmap.recycle()
                            }
                        }
                    }

                    MixedMergeItemKind.PDF -> {
                        val tempSrcPdf = File(
                            tempDir,
                            "mixed_src_${index}_${System.currentTimeMillis()}.pdf"
                        )
                        tempSourceFiles.add(tempSrcPdf)

                        val copied = copyStreamToFile(context, item.uri, tempSrcPdf)
                        if (copied <= 0L) {
                            throw MixedMergeException("ملف PDF (${item.displayName}) تالف أو فارغ.")
                        }

                        val srcDoc = try {
                            PDDocument.load(tempSrcPdf)
                        } catch (pwdEx: InvalidPasswordException) {
                            throw MixedMergeException(
                                "ملف PDF (${item.displayName}) محمي بكلمة سر. يرجى إزالة كلمة السر أولًا.",
                                pwdEx
                            )
                        } catch (e: Throwable) {
                            val m = e.message.orEmpty()
                            if (m.contains("password", ignoreCase = true) || m.contains("encrypted", ignoreCase = true)) {
                                throw MixedMergeException(
                                    "ملف PDF (${item.displayName}) محمي بكلمة سر. يرجى إزالة كلمة السر أولًا.",
                                    e
                                )
                            }
                            throw MixedMergeException("ملف PDF (${item.displayName}) تالف أو غير صالح.", e)
                        }

                        openedSourceDocs.add(srcDoc)

                        if (srcDoc.isEncrypted) {
                            throw MixedMergeException(
                                "ملف PDF (${item.displayName}) محمي بكلمة سر. يرجى إزالة كلمة السر أولًا."
                            )
                        }

                        val count = srcDoc.numberOfPages
                        if (count <= 0) {
                            throw MixedMergeException("ملف PDF (${item.displayName}) لا يحتوي على أي صفحات.")
                        }

                        for (pIdx in 0 until count) {
                            coroutineContext.ensureActive()
                            outDoc.importPage(srcDoc.getPage(pIdx))
                        }
                    }
                }
            }

            coroutineContext.ensureActive()
            totalMergedPages = outDoc.numberOfPages
            if (totalMergedPages <= 0) {
                throw MixedMergeException("لم ينتج عن الدمج أي صفحات صالحة.")
            }

            outDoc.save(tempOutFile)
        }

        if (!tempOutFile.exists() || tempOutFile.length() <= 0L) {
            return Result.failure(MixedMergeException("تعذر إنشاء ملف PDF المدمج."))
        }

        val desiredFileName = buildResalaToolFileName("دمج", ".pdf")

        val savedOutcome = savePdfFileToResalaFolder(
            context = context,
            sourceFile = tempOutFile,
            desiredFileName = desiredFileName
        ).getOrElse { throw it }

        Result.success(
            MixedMergeOutcome(
                savedFile = savedOutcome,
                totalPageCount = totalMergedPages,
                mergedItemsCount = totalFiles
            )
        )
    } catch (ce: CancellationException) {
        throw ce
    } catch (oom: OutOfMemoryError) {
        Result.failure(
            MixedMergeException(
                "نفدت الذاكرة أثناء دمج الصور. يرجى اختيار جودة ضغط متوسطة أو منخفضة.",
                oom
            )
        )
    } catch (t: Throwable) {
        val msg = t.message.orEmpty()
        val cleanArabicMsg = when {
            t is MixedMergeException && msg.isNotBlank() -> msg
            msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true) ||
                msg.contains("مساحة التخزين") ->
                "مساحة التخزين غير كافية لإتمام حفظ الملف المدمج."
            msg.contains("password", ignoreCase = true) || msg.contains("encrypted", ignoreCase = true) ||
                msg.contains("كلمة سر") ->
                "أحد ملفات PDF المختارة محمي بكلمة سر. يرجى فك حمايته أولًا."
            else ->
                msg.ifBlank { "حدث خطأ أثناء دمج الصور وملفات PDF. تأكد من سلامة جميع الملفات المختارة." }
        }
        Result.failure(MixedMergeException(cleanArabicMsg, t))
    } finally {
        openedSourceDocs.forEach { doc -> runCatching { doc.close() } }
        tempSourceFiles.forEach { f -> runCatching { f.delete() } }
        runCatching { tempOutFile.delete() }
    }
}
