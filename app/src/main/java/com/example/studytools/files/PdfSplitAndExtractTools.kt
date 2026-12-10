package com.example.studytools.files

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.download.engine.StorageHelper
import com.example.ui.theme.AlexandriaFontFamily
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

enum class PdfSplitMode(val labelAr: String) {
    CUSTOM_RANGES("نطاقات مخصصة"),
    EVERY_PAGE("كل صفحة في ملف"),
    EQUAL_PARTS("عدد أجزاء متساوية")
}

data class PageRangeChip(
    val id: String,
    val startPage: Int,
    val endPage: Int
) {
    val pageCount: Int get() = (endPage - startPage + 1).coerceAtLeast(1)
    val label: String get() = if (startPage == endPage) "ص $startPage" else "$startPage-$endPage"
}

data class SplitPartPlan(
    val partIndex: Int,
    val pages: List<Int>
) {
    val pageCount: Int get() = pages.size
    val pagesDescriptionAr: String
        get() = if (pages.isEmpty()) {
            ""
        } else if (pages.size == 1) {
            "صفحة ${pages.first()} (١ صفحة)"
        } else if (pages.last() - pages.first() + 1 == pages.size) {
            "صفحات ${pages.first()}-${pages.last()} (${pages.size} صفحة)"
        } else {
            "صفحات ${pages.joinToString(",")} (${pages.size} صفحة)"
        }
}

data class SavedPdfBatchOutcome(
    val savedFiles: List<SavedMergedPdfOutcome>,
    val folderDisplayPath: String
)

enum class ExtractOutputMode(val labelAr: String) {
    SINGLE_FILE("ملف واحد فيه الصفحات دي"),
    FILE_PER_PAGE("صفحة لكل ملف")
}

@Composable
internal fun SplitPdfToolScreen(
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

    var splitMode by rememberSaveable { mutableStateOf(PdfSplitMode.CUSTOM_RANGES) }
    var customRangeInput by rememberSaveable { mutableStateOf("1") }
    val customRanges = remember { mutableStateListOf<PageRangeChip>() }
    var equalPartsInput by rememberSaveable { mutableStateOf("2") }

    var isExecuting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var batchOutcome by remember { mutableStateOf<SavedPdfBatchOutcome?>(null) }

    fun loadSelectedSplitPdfUri(uri: Uri, resetRanges: Boolean) {
        val (name, size) = resolveUriMetadata(context, uri)
        selectedUri = uri
        selectedFileName = name
        selectedFileSize = size
        if (resetRanges) {
            customRanges.clear()
            customRangeInput = "1"
        } else if (customRangeInput.isBlank() && customRanges.isEmpty()) {
            customRangeInput = "1"
        }
        errorMessage = null
        batchOutcome = null
        coroutineScope.launch {
            isReadingPdf = true
            val pages = withContext(Dispatchers.IO) { readPdfPageCount(context, uri) }
            isReadingPdf = false
            if (pages > 0) {
                totalPages = pages
            } else {
                totalPages = 0
                errorMessage = "تعذر قراءة صفحات ملف PDF. تأكد أن الملف صالح وغير محمي بكلمة مرور."
            }
        }
    }

    LaunchedEffect(tool.id) {
        val initialUriStr = savedUriString ?: FileToolsSelectionStore.getUriStrings(tool.id).firstOrNull()
        if (!initialUriStr.isNullOrBlank() && selectedUri == null) {
            runCatching { Uri.parse(initialUriStr) }.getOrNull()?.let { restoredUri ->
                loadSelectedSplitPdfUri(restoredUri, resetRanges = false)
            }
        }
    }

    val pickPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            savedUriString = FileToolsSelectionStore.replaceSingleUri(context, tool.id, uri).firstOrNull()
            loadSelectedSplitPdfUri(uri, resetRanges = true)
        }
    }

    // Immediate validation for custom range input field
    val rangeInputValidation: Pair<PageRangeChip?, String?> = remember(customRangeInput, totalPages) {
        validateSingleRangeInput(customRangeInput, totalPages)
    }

    // Immediate validation for equal parts input
    val equalPartsValidation: Pair<Int?, String?> = remember(equalPartsInput, totalPages) {
        validateEqualPartsInput(equalPartsInput, totalPages)
    }

    // Compute planned parts & validation error for current mode
    val plannedSplit: Pair<List<SplitPartPlan>, String?> = remember(
        selectedUri,
        totalPages,
        splitMode,
        customRanges.toList(),
        customRangeInput,
        rangeInputValidation,
        equalPartsValidation
    ) {
        if (selectedUri == null || totalPages <= 0) {
            emptyList<SplitPartPlan>() to null
        } else {
            when (splitMode) {
                PdfSplitMode.CUSTOM_RANGES -> {
                    val pendingError = if (customRangeInput.isNotBlank()) rangeInputValidation.second else null
                    if (pendingError != null) {
                        emptyList<SplitPartPlan>() to pendingError
                    } else {
                        val effectiveRanges = if (customRanges.isNotEmpty()) {
                            customRanges.toList()
                        } else if (rangeInputValidation.first != null) {
                            listOf(rangeInputValidation.first!!)
                        } else {
                            emptyList()
                        }
                        val outBounds = effectiveRanges.firstOrNull {
                            it.startPage < 1 || it.endPage > totalPages || it.startPage > it.endPage
                        }
                        if (outBounds != null) {
                            emptyList<SplitPartPlan>() to "النطاق ${outBounds.label} خارج حدود صفحات الملف (1-$totalPages)."
                        } else {
                            val plans = effectiveRanges.mapIndexed { idx, chip ->
                                SplitPartPlan(
                                    partIndex = idx + 1,
                                    pages = (chip.startPage..chip.endPage).toList()
                                )
                            }
                            plans to null
                        }
                    }
                }

                PdfSplitMode.EVERY_PAGE -> {
                    val plans = (1..totalPages).map { pageNum ->
                        SplitPartPlan(partIndex = pageNum, pages = listOf(pageNum))
                    }
                    plans to null
                }

                PdfSplitMode.EQUAL_PARTS -> {
                    val (partCount, err) = equalPartsValidation
                    if (err != null || partCount == null) {
                        emptyList<SplitPartPlan>() to err
                    } else {
                        val baseSize = totalPages / partCount
                        val remainder = totalPages % partCount
                        val plans = mutableListOf<SplitPartPlan>()
                        var cursor = 1
                        for (i in 1..partCount) {
                            val count = baseSize + if (i <= remainder) 1 else 0
                            val end = (cursor + count - 1).coerceAtMost(totalPages)
                            plans.add(
                                SplitPartPlan(
                                    partIndex = i,
                                    pages = (cursor..end).toList()
                                )
                            )
                            cursor = end + 1
                        }
                        plans to null
                    }
                }
            }
        }
    }

    val splitPlans = plannedSplit.first
    val activeValidationError = plannedSplit.second
    val isExecuteEnabled = selectedUri != null &&
        totalPages > 0 &&
        !isReadingPdf &&
        !isExecuting &&
        activeValidationError == null &&
        splitPlans.isNotEmpty()

    val listState = rememberLazyListState()

    LaunchedEffect(isExecuting, batchOutcome, errorMessage) {
        if (isExecuting || batchOutcome != null || errorMessage != null) {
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
                    enabled = !isExecuting,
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
                        val currentPlans = splitPlans
                        if (currentPlans.isEmpty() || isExecuting) return@Button
                        val baseName = sanitizePdfBaseName(selectedFileName)
                        coroutineScope.launch {
                            isExecuting = true
                            errorMessage = null
                            batchOutcome = null
                            val result = withContext(Dispatchers.IO) {
                                executeSplitPdfPlansToResala(
                                    context = context,
                                    sourceUri = sourceUri,
                                    baseFileName = baseName,
                                    plans = currentPlans
                                )
                            }
                            isExecuting = false
                            result.onSuccess { outcome ->
                                batchOutcome = outcome
                                Toast.makeText(
                                    context,
                                    "تم حفظ ${outcome.savedFiles.size} ملف في ${outcome.folderDisplayPath}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                android.util.Log.e("SplitPdfTool", "Split PDF failed", err)
                                errorMessage = err.localizedMessage
                                    ?: "حدث خطأ أثناء تقسيم ملف PDF."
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
                    if (isExecuting) {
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
                batchOutcome?.let { outcome ->
                    item(key = "split_success_card") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.primaryBlue.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("split_pdf_success_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF16A34A).copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "نجاح",
                                            tint = Color(0xFF16A34A),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "تم تقسيم الملف وإنتاج ${outcome.savedFiles.size} ملف بنجاح",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp,
                                            color = palette.textPrimary
                                        )
                                        Text(
                                            text = "المسار: ${outcome.folderDisplayPath}",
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
                                            openResalaDownloadsFolder(
                                                context = context,
                                                firstFileUri = outcome.savedFiles.firstOrNull()?.openUri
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
                                            .testTag("split_pdf_open_folder_button")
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

                                    outcome.savedFiles.firstOrNull()?.let { firstFile ->
                                        OutlinedButton(
                                            onClick = { openPdfUri(context, firstFile.openUri) },
                                            shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.2.dp, palette.primaryBlue),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = palette.primaryBlue
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("split_pdf_open_first_file_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.OpenInNew,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "فتح الجزء ١",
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
                }

                errorMessage?.let { err ->
                    item(key = "split_runtime_error") {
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

                if (isExecuting) {
                    item(key = "split_loading") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    color = palette.primaryBlue,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "جاري تقسيم الملف وحفظ الأجزاء في Download/${StorageHelper.APP_FOLDER_NAME}...",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = palette.textPrimary
                                )
                            }
                        }
                    }
                }

                // Hero template header
                item(key = "split_hero") {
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

                // Selected File Info card (page count & file size)
                if (selectedUri != null) {
                    item(key = "selected_file_card") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("split_pdf_selected_file_card")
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
                                        "حجم غير معروف"
                                    }
                                    val pagesLabel = if (isReadingPdf) {
                                        "جاري قراءة عدد الصفحات..."
                                    } else {
                                        "$totalPages صفحة"
                                    }
                                    Text(
                                        text = "عدد الصفحات: $pagesLabel • الحجم: $sizeLabel",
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

                // Split modes tabs & configuration
                if (selectedUri != null && totalPages > 0) {
                    item(key = "split_modes_card") {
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
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "وضع التقسيم",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    color = palette.textPrimary
                                )

                                // Mode tabs
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    PdfSplitMode.entries.forEach { mode ->
                                        val selected = splitMode == mode
                                        Surface(
                                            onClick = { splitMode = mode },
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (selected) palette.primaryBlue else palette.chipSurface,
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 42.dp)
                                                .testTag("split_mode_tab_${mode.name.lowercase()}")
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = mode.labelAr,
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                    fontSize = 12.5.sp,
                                                    color = if (selected) Color.White else palette.textPrimary
                                                )
                                            }
                                        }
                                    }
                                }

                                when (splitMode) {
                                    PdfSplitMode.CUSTOM_RANGES -> {
                                        Text(
                                            text = "اكتب النطاق (مثل 1-3 أو رقم صفحة) ثم اضغط «إضافة». كل نطاق يُحفظ في ملف مستقل.",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 12.sp,
                                            color = palette.textSecondary
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = customRangeInput,
                                                onValueChange = { customRangeInput = it },
                                                placeholder = {
                                                    Text(
                                                        text = "مثال: 1-${minOf(3, totalPages)}",
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontSize = 13.sp,
                                                        color = palette.textSecondary
                                                    )
                                                },
                                                singleLine = true,
                                                isError = customRangeInput.isNotBlank() && rangeInputValidation.second != null,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("split_custom_range_input")
                                            )

                                            Button(
                                                onClick = {
                                                    val validChip = rangeInputValidation.first
                                                    if (validChip != null) {
                                                        customRanges.add(validChip)
                                                        customRangeInput = ""
                                                    }
                                                },
                                                enabled = customRangeInput.isNotBlank() && rangeInputValidation.first != null && !isExecuting,
                                                shape = RoundedCornerShape(12.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = palette.primaryBlue,
                                                    contentColor = Color.White,
                                                    disabledContainerColor = palette.disabledBg,
                                                    disabledContentColor = palette.disabledText
                                                ),
                                                modifier = Modifier
                                                    .heightIn(min = 52.dp)
                                                    .testTag("split_add_range_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Add,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "إضافة",
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp
                                                )
                                            }
                                        }

                                        if (customRangeInput.isNotBlank() && rangeInputValidation.second != null) {
                                            Text(
                                                text = rangeInputValidation.second!!,
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.sp,
                                                color = Color(0xFFDC2626),
                                                modifier = Modifier.testTag("split_range_validation_error")
                                            )
                                        }

                                        if (customRanges.isNotEmpty()) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                customRanges.forEachIndexed { idx, chip ->
                                                    Surface(
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = palette.chipSurface,
                                                        border = BorderStroke(1.dp, palette.primaryBlue.copy(alpha = 0.25f)),
                                                        modifier = Modifier.testTag("split_range_chip_$idx")
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                text = "جزء ${idx + 1}: ${chip.label} (${chip.pageCount} ص)",
                                                                fontFamily = AlexandriaFontFamily,
                                                                fontWeight = FontWeight.SemiBold,
                                                                fontSize = 12.sp,
                                                                color = palette.textPrimary
                                                            )
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                            IconButton(
                                                                onClick = { customRanges.removeAt(idx) },
                                                                enabled = !isExecuting,
                                                                modifier = Modifier.size(28.dp)
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Default.Close,
                                                                    contentDescription = "حذف النطاق",
                                                                    tint = Color(0xFFDC2626),
                                                                    modifier = Modifier.size(16.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    PdfSplitMode.EVERY_PAGE -> {
                                        Text(
                                            text = "سيتم فصل كل صفحة من صفحات الملف ($totalPages صفحة) في ملف PDF منفصل.",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 13.sp,
                                            color = palette.textSecondary
                                        )
                                    }

                                    PdfSplitMode.EQUAL_PARTS -> {
                                        Text(
                                            text = "أدخل عدد الأجزاء المطلوب تقسيم الملف إليها بالتساوي (من 2 إلى $totalPages):",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 12.5.sp,
                                            color = palette.textSecondary
                                        )

                                        OutlinedTextField(
                                            value = equalPartsInput,
                                            onValueChange = { equalPartsInput = it },
                                            label = {
                                                Text(
                                                    text = "عدد الأجزاء",
                                                    fontFamily = AlexandriaFontFamily
                                                )
                                            },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            isError = equalPartsValidation.second != null,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("split_equal_parts_input")
                                        )

                                        if (equalPartsValidation.second != null) {
                                            Text(
                                                text = equalPartsValidation.second!!,
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.sp,
                                                color = Color(0xFFDC2626),
                                                modifier = Modifier.testTag("split_equal_parts_error")
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Pre-execution Summary Card
                    if (splitPlans.isNotEmpty() && activeValidationError == null) {
                        item(key = "split_summary_card") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = palette.cardSurface,
                                shadowElevation = 1.dp,
                                border = BorderStroke(1.dp, palette.primaryBlue.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("split_pre_execution_summary")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.Info,
                                            contentDescription = null,
                                            tint = palette.primaryBlue,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "ملخص التقسيم قبل التنفيذ: سيتم إنتاج ${splitPlans.size} ملف PDF",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = palette.textPrimary
                                        )
                                    }

                                    val baseClean = sanitizePdfBaseName(selectedFileName)
                                    val previewPlans = splitPlans.take(8)
                                    previewPlans.forEach { plan ->
                                        Text(
                                            text = "• $baseClean-جزء-${plan.partIndex}.pdf — ${plan.pagesDescriptionAr}",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 12.sp,
                                            color = palette.textSecondary
                                        )
                                    }
                                    if (splitPlans.size > previewPlans.size) {
                                        Text(
                                            text = "• ... و ${splitPlans.size - previewPlans.size} ملفات أخرى (بإجمالي ${splitPlans.sumOf { it.pageCount }} صفحة)",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 12.sp,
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

@Composable
internal fun ExtractPagesPdfToolScreen(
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

    var pagesExpressionInput by rememberSaveable { mutableStateOf("1") }
    var outputMode by rememberSaveable { mutableStateOf(ExtractOutputMode.SINGLE_FILE) }

    var isExecuting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var batchOutcome by remember { mutableStateOf<SavedPdfBatchOutcome?>(null) }

    fun loadSelectedExtractPdfUri(uri: Uri, resetInput: Boolean) {
        val (name, size) = resolveUriMetadata(context, uri)
        selectedUri = uri
        selectedFileName = name
        selectedFileSize = size
        if (resetInput || pagesExpressionInput.isBlank()) {
            pagesExpressionInput = "1"
        }
        errorMessage = null
        batchOutcome = null
        coroutineScope.launch {
            isReadingPdf = true
            val count = withContext(Dispatchers.IO) { readPdfPageCount(context, uri) }
            isReadingPdf = false
            if (count > 0) {
                totalPages = count
            } else {
                totalPages = 0
                errorMessage = "تعذر قراءة صفحات ملف PDF. تأكد أن الملف صالح وغير محمي بكلمة مرور."
            }
        }
    }

    LaunchedEffect(tool.id) {
        val initialUriStr = savedUriString ?: FileToolsSelectionStore.getUriStrings(tool.id).firstOrNull()
        if (!initialUriStr.isNullOrBlank() && selectedUri == null) {
            runCatching { Uri.parse(initialUriStr) }.getOrNull()?.let { restoredUri ->
                loadSelectedExtractPdfUri(restoredUri, resetInput = false)
            }
        }
    }

    val pickPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            savedUriString = FileToolsSelectionStore.replaceSingleUri(context, tool.id, uri).firstOrNull()
            loadSelectedExtractPdfUri(uri, resetInput = true)
        }
    }

    // Immediate validation of page numbers expression like "1,3,5-7"
    val expressionValidation: Pair<List<Int>, String?> = remember(pagesExpressionInput, totalPages) {
        parseAndValidatePageSelectionExpression(pagesExpressionInput, totalPages)
    }

    val extractedPages = expressionValidation.first
    val validationError = expressionValidation.second
    val isExecuteEnabled = selectedUri != null &&
        totalPages > 0 &&
        !isReadingPdf &&
        !isExecuting &&
        validationError == null &&
        extractedPages.isNotEmpty()

    val listState = rememberLazyListState()

    LaunchedEffect(isExecuting, batchOutcome, errorMessage) {
        if (isExecuting || batchOutcome != null || errorMessage != null) {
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
                    enabled = !isExecuting,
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
                        val pages = extractedPages
                        if (pages.isEmpty() || isExecuting) return@Button
                        val baseName = sanitizePdfBaseName(selectedFileName)
                        val selectedOutputMode = outputMode
                        coroutineScope.launch {
                            isExecuting = true
                            errorMessage = null
                            batchOutcome = null
                            val result = withContext(Dispatchers.IO) {
                                executeExtractPagesToResala(
                                    context = context,
                                    sourceUri = sourceUri,
                                    baseFileName = baseName,
                                    pages = pages,
                                    outputMode = selectedOutputMode
                                )
                            }
                            isExecuting = false
                            result.onSuccess { outcome ->
                                batchOutcome = outcome
                                Toast.makeText(
                                    context,
                                    "تم الحفظ في ${outcome.folderDisplayPath}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                android.util.Log.e("ExtractPagesPdfTool", "Extract pages failed", err)
                                errorMessage = err.localizedMessage
                                    ?: "حدث خطأ أثناء استخراج الصفحات من ملف PDF."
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
                    if (isExecuting) {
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
                batchOutcome?.let { outcome ->
                    item(key = "extract_success_card") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.primaryBlue.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("extract_pdf_success_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF16A34A).copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "نجاح",
                                            tint = Color(0xFF16A34A),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        val titleMsg = if (outcome.savedFiles.size == 1) {
                                            "تم استخراج الصفحات وحفظ الملف بنجاح"
                                        } else {
                                            "تم استخراج الصفحات في ${outcome.savedFiles.size} ملفات بنجاح"
                                        }
                                        Text(
                                            text = titleMsg,
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp,
                                            color = palette.textPrimary
                                        )
                                        val subMsg = if (outcome.savedFiles.size == 1) {
                                            val f = outcome.savedFiles.first()
                                            "${f.displayPath} (${StorageHelper.formatBytes(f.sizeBytes)})"
                                        } else {
                                            "المسار: ${outcome.folderDisplayPath}"
                                        }
                                        Text(
                                            text = subMsg,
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
                                    outcome.savedFiles.firstOrNull()?.let { firstFile ->
                                        Button(
                                            onClick = { openPdfUri(context, firstFile.openUri) },
                                            shape = RoundedCornerShape(16.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = palette.primaryBlue,
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("extract_pdf_open_file_button")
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
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            openResalaDownloadsFolder(
                                                context = context,
                                                firstFileUri = outcome.savedFiles.firstOrNull()?.openUri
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
                                            .testTag("extract_pdf_open_folder_button")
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
                    item(key = "extract_runtime_error") {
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

                if (isExecuting) {
                    item(key = "extract_loading") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    color = palette.primaryBlue,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "جاري استخراج الصفحات وحفظها في Download/${StorageHelper.APP_FOLDER_NAME}...",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = palette.textPrimary
                                )
                            }
                        }
                    }
                }

                // Hero template header
                item(key = "extract_hero") {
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

                // Selected File Info card (page count)
                if (selectedUri != null) {
                    item(key = "extract_selected_file_card") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("extract_pdf_selected_file_card")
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
                                    val pagesLabel = if (isReadingPdf) {
                                        "جاري قراءة عدد الصفحات..."
                                    } else {
                                        "$totalPages صفحة"
                                    }
                                    val sizeSuffix = if (selectedFileSize > 0L) {
                                        " • ${StorageHelper.formatBytes(selectedFileSize)}"
                                    } else {
                                        ""
                                    }
                                    Text(
                                        text = "عدد الصفحات: $pagesLabel$sizeSuffix",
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

                // Pages input & Output mode options
                if (selectedUri != null && totalPages > 0) {
                    item(key = "extract_config_card") {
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
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "أرقام الصفحات المطلوب استخراجها",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    color = palette.textPrimary
                                )

                                OutlinedTextField(
                                    value = pagesExpressionInput,
                                    onValueChange = { pagesExpressionInput = it },
                                    placeholder = {
                                        Text(
                                            text = "مثال: 1,3,5-7",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 13.sp,
                                            color = palette.textSecondary
                                        )
                                    },
                                    singleLine = true,
                                    isError = pagesExpressionInput.isNotBlank() && validationError != null,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("extract_pages_input")
                                )

                                if (pagesExpressionInput.isNotBlank() && validationError != null) {
                                    Text(
                                        text = validationError,
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = Color(0xFFDC2626),
                                        modifier = Modifier.testTag("extract_pages_validation_error")
                                    )
                                } else if (extractedPages.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = palette.chipSurface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("extract_pages_preview_line")
                                    ) {
                                        Text(
                                            text = "الصفحات التي سيتم استخراجها (${extractedPages.size} صفحة): ${extractedPages.joinToString("، ")}",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.5.sp,
                                            color = palette.primaryBlue,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                        )
                                    }
                                } else {
                                    Text(
                                        text = "اكتب أرقام الصفحات مفصولة بفاصلة (,) أو نطاقات بشرطة (-) ضمن حدود 1 إلى $totalPages.",
                                        fontFamily = AlexandriaFontFamily,
                                        fontSize = 12.sp,
                                        color = palette.textSecondary
                                    )
                                }

                                HorizontalDivider(color = palette.borderSubtle)

                                Text(
                                    text = "طريقة حفظ الصفحات المستخرجة",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = palette.textPrimary
                                )

                                ExtractOutputMode.entries.forEach { mode ->
                                    val selected = outputMode == mode
                                    Surface(
                                        onClick = { outputMode = mode },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) palette.primaryBlue.copy(alpha = 0.10f) else palette.chipSurface,
                                        border = BorderStroke(
                                            width = 1.dp,
                                            color = if (selected) palette.primaryBlue else palette.borderSubtle
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("extract_output_mode_${mode.name.lowercase()}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = selected,
                                                onClick = { outputMode = mode },
                                                colors = RadioButtonDefaults.colors(
                                                    selectedColor = palette.primaryBlue
                                                )
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = mode.labelAr,
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                fontSize = 13.sp,
                                                color = palette.textPrimary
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

private fun normalizeDigitsAndSeparators(raw: String): String {
    val sb = StringBuilder(raw.length)
    for (ch in raw) {
        when (ch) {
            in '٠'..'٩' -> sb.append((ch - '٠' + '0'.code).toChar())
            in '۰'..'۹' -> sb.append((ch - '۰' + '0'.code).toChar())
            '،', '؛', ';' -> sb.append(',')
            '–', '—', '−' -> sb.append('-')
            else -> sb.append(ch)
        }
    }
    return sb.toString().trim()
}

internal fun validateSingleRangeInput(
    rawInput: String,
    totalPages: Int
): Pair<PageRangeChip?, String?> {
    val clean = normalizeDigitsAndSeparators(rawInput).replace(" ", "")
    if (clean.isEmpty()) return null to null
    if (totalPages <= 0) return null to "يرجى اختيار ملف PDF صالح أولًا."

    val parts = clean.split('-')
    if (parts.size > 2 || parts.any { it.isEmpty() || !it.all(Char::isDigit) }) {
        return null to "صيغة النطاق غير صحيحة. اكتب نطاقًا مثل 1-3 أو رقم صفحة."
    }

    val start = parts[0].toIntOrNull()
        ?: return null to "رقم الصفحة غير صالح."
    val end = if (parts.size == 2) {
        parts[1].toIntOrNull() ?: return null to "رقم نهاية النطاق غير صالح."
    } else {
        start
    }

    if (start < 1 || end < 1) {
        return null to "أرقام الصفحات يجب أن تبدأ من 1."
    }
    if (start > end) {
        return null to "النطاق مقلوب ($start-$end): يجب أن تكون صفحة البداية أصغر من أو تساوي النهاية."
    }
    if (start > totalPages || end > totalPages) {
        return null to "النطاق خارج عدد صفحات الملف (الحد الأقصى $totalPages صفحة)."
    }

    return PageRangeChip(
        id = "${start}_${end}_${System.nanoTime()}",
        startPage = start,
        endPage = end
    ) to null
}

internal fun validateEqualPartsInput(
    rawInput: String,
    totalPages: Int
): Pair<Int?, String?> {
    val clean = normalizeDigitsAndSeparators(rawInput).replace(" ", "")
    if (clean.isEmpty()) return null to "أدخل عدد الأجزاء المطلوب."
    if (!clean.all(Char::isDigit)) return null to "أدخل رقمًا صحيحًا لعدد الأجزاء."
    val count = clean.toIntOrNull() ?: return null to "رقم غير صالح."
    if (count < 2) return null to "عدد الأجزاء يجب أن يكون 2 على الأقل."
    if (totalPages > 0 && count > totalPages) {
        return null to "عدد الأجزاء ($count) أكبر من إجمالي صفحات الملف ($totalPages صفحة)."
    }
    return count to null
}

internal fun parseAndValidatePageSelectionExpression(
    rawInput: String,
    totalPages: Int
): Pair<List<Int>, String?> {
    val clean = normalizeDigitsAndSeparators(rawInput).replace(" ", "")
    if (clean.isEmpty()) return emptyList<Int>() to null
    if (totalPages <= 0) return emptyList<Int>() to "يرجى اختيار ملف PDF صالح أولًا."

    if (clean.startsWith(",") || clean.endsWith(",") || clean.contains(",,")) {
        return emptyList<Int>() to "صيغة غير صحيحة: تأكد من كتابة أرقام الصفحات بين الفواصل بشكل سليم (مثل 1,3,5-7)."
    }

    val tokens = clean.split(',')
    val resultPages = linkedSetOf<Int>()

    for (token in tokens) {
        if (token.isEmpty()) {
            return emptyList<Int>() to "صيغة غير صحيحة في قائمة الصفحات."
        }
        if (token.contains('-')) {
            val bounds = token.split('-')
            if (bounds.size != 2 || bounds[0].isEmpty() || bounds[1].isEmpty() ||
                !bounds[0].all(Char::isDigit) || !bounds[1].all(Char::isDigit)
            ) {
                return emptyList<Int>() to "صيغة النطاق «$token» غير صحيحة. استخدم الصيغة مثل 5-7."
            }
            val start = bounds[0].toIntOrNull()
                ?: return emptyList<Int>() to "رقم غير صالح في النطاق «$token»."
            val end = bounds[1].toIntOrNull()
                ?: return emptyList<Int>() to "رقم غير صالح في النطاق «$token»."

            if (start < 1 || end < 1) {
                return emptyList<Int>() to "أرقام الصفحات يجب أن تبدأ من 1."
            }
            if (start > end) {
                return emptyList<Int>() to "النطاق «$token» مقلوب: يجب أن تكون البداية أصغر من أو تساوي النهاية."
            }
            if (start > totalPages || end > totalPages) {
                return emptyList<Int>() to "النطاق «$token» يتجاوز عدد صفحات الملف ($totalPages صفحة)."
            }
            for (p in start..end) {
                resultPages.add(p)
            }
        } else {
            if (!token.all(Char::isDigit)) {
                return emptyList<Int>() to "القيمة «$token» غير صالحة. استخدم أرقامًا مثل 1,3,5-7."
            }
            val page = token.toIntOrNull()
                ?: return emptyList<Int>() to "رقم الصفحة «$token» غير صالح."
            if (page < 1) {
                return emptyList<Int>() to "رقم الصفحة يجب أن يكون 1 أو أكبر."
            }
            if (page > totalPages) {
                return emptyList<Int>() to "الصفحة رقم $page أكبر من إجمالي صفحات الملف ($totalPages صفحة)."
            }
            resultPages.add(page)
        }
    }

    return resultPages.toList() to null
}

internal fun sanitizePdfBaseName(rawName: String): String {
    val withoutExt = if (rawName.endsWith(".pdf", ignoreCase = true)) {
        rawName.dropLast(4)
    } else {
        rawName
    }
    return withoutExt
        .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
        .replace(Regex("\\s+"), " ")
        .trim()
        .ifBlank { "ملف" }
        .take(60)
}

internal fun readPdfPageCount(context: Context, uri: Uri): Int {
    return try {
        runCatching { PDFBoxResourceLoader.init(context.applicationContext) }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            PDDocument.load(stream).use { doc ->
                doc.numberOfPages
            }
        } ?: 0
    } catch (_: Throwable) {
        0
    }
}

private fun executeSplitPdfPlansToResala(
    context: Context,
    sourceUri: Uri,
    baseFileName: String,
    plans: List<SplitPartPlan>
): Result<SavedPdfBatchOutcome> {
    if (plans.isEmpty()) {
        return Result.failure(IllegalArgumentException("لا توجد أجزاء محددة للتقسيم."))
    }

    val tempDir = File(context.cacheDir, "pdf_tools_temp").apply { mkdirs() }
    val savedFiles = mutableListOf<SavedMergedPdfOutcome>()

    return try {
        runCatching { PDFBoxResourceLoader.init(context.applicationContext) }

        val inputStream = context.contentResolver.openInputStream(sourceUri)
            ?: return Result.failure(IOException("تعذر فتح ملف PDF المختار للقراءة."))

        inputStream.use { stream ->
            PDDocument.load(stream).use { srcDoc ->
                val maxPages = srcDoc.numberOfPages
                for (plan in plans) {
                    val tempPartFile = File(
                        tempDir,
                        "split_part_${plan.partIndex}_${System.currentTimeMillis()}.pdf"
                    )
                    try {
                        PDDocument().use { dstDoc ->
                            for (pageNumber in plan.pages) {
                                if (pageNumber in 1..maxPages) {
                                    dstDoc.addPage(srcDoc.getPage(pageNumber - 1))
                                }
                            }
                            dstDoc.save(tempPartFile)
                        }
                        val desiredName = buildResalaToolFileName("تقسيم", ".pdf")
                        val saveRes = savePdfFileToResalaFolder(
                            context = context,
                            sourceFile = tempPartFile,
                            desiredFileName = desiredName
                        )
                        val saved = saveRes.getOrElse { throw it }
                        savedFiles.add(saved)
                    } finally {
                        runCatching { tempPartFile.delete() }
                    }
                }
            }
        }

        Result.success(
            SavedPdfBatchOutcome(
                savedFiles = savedFiles,
                folderDisplayPath = "Download/${StorageHelper.APP_FOLDER_NAME}"
            )
        )
    } catch (t: Throwable) {
        Result.failure(t)
    }
}

private fun executeExtractPagesToResala(
    context: Context,
    sourceUri: Uri,
    baseFileName: String,
    pages: List<Int>,
    outputMode: ExtractOutputMode
): Result<SavedPdfBatchOutcome> {
    if (pages.isEmpty()) {
        return Result.failure(IllegalArgumentException("لم يتم تحديد أي صفحات للاستخراج."))
    }

    val tempDir = File(context.cacheDir, "pdf_tools_temp").apply { mkdirs() }
    val savedFiles = mutableListOf<SavedMergedPdfOutcome>()

    return try {
        runCatching { PDFBoxResourceLoader.init(context.applicationContext) }

        val inputStream = context.contentResolver.openInputStream(sourceUri)
            ?: return Result.failure(IOException("تعذر فتح ملف PDF المختار للقراءة."))

        inputStream.use { stream ->
            PDDocument.load(stream).use { srcDoc ->
                val maxPages = srcDoc.numberOfPages
                when (outputMode) {
                    ExtractOutputMode.SINGLE_FILE -> {
                        val tempOutFile = File(
                            tempDir,
                            "extract_single_${System.currentTimeMillis()}.pdf"
                        )
                        try {
                            PDDocument().use { dstDoc ->
                                for (pageNum in pages) {
                                    if (pageNum in 1..maxPages) {
                                        dstDoc.addPage(srcDoc.getPage(pageNum - 1))
                                    }
                                }
                                dstDoc.save(tempOutFile)
                            }
                            val desiredName = buildResalaToolFileName("استخراج", ".pdf")
                            val saved = savePdfFileToResalaFolder(
                                context = context,
                                sourceFile = tempOutFile,
                                desiredFileName = desiredName
                            ).getOrElse { throw it }
                            savedFiles.add(saved)
                        } finally {
                            runCatching { tempOutFile.delete() }
                        }
                    }

                    ExtractOutputMode.FILE_PER_PAGE -> {
                        for (pageNum in pages) {
                            if (pageNum !in 1..maxPages) continue
                            val tempOutFile = File(
                                tempDir,
                                "extract_p${pageNum}_${System.currentTimeMillis()}.pdf"
                            )
                            try {
                                PDDocument().use { dstDoc ->
                                    dstDoc.addPage(srcDoc.getPage(pageNum - 1))
                                    dstDoc.save(tempOutFile)
                                }
                                val desiredName = buildResalaToolFileName("استخراج", ".pdf")
                                val saved = savePdfFileToResalaFolder(
                                    context = context,
                                    sourceFile = tempOutFile,
                                    desiredFileName = desiredName
                                ).getOrElse { throw it }
                                savedFiles.add(saved)
                            } finally {
                                runCatching { tempOutFile.delete() }
                            }
                        }
                    }
                }
            }
        }

        Result.success(
            SavedPdfBatchOutcome(
                savedFiles = savedFiles,
                folderDisplayPath = "Download/${StorageHelper.APP_FOLDER_NAME}"
            )
        )
    } catch (t: Throwable) {
        Result.failure(t)
    }
}

internal fun openResalaDownloadsFolder(
    context: Context,
    firstFileUri: Uri?
) {
    try {
        val downloadsIntent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(downloadsIntent)
    } catch (_: Throwable) {
        if (firstFileUri != null) {
            openPdfUri(context, firstFileUri)
        } else {
            Toast.makeText(
                context,
                "تم الحفظ في Download/${StorageHelper.APP_FOLDER_NAME}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}
