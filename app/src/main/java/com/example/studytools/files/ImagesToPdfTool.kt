package com.example.studytools.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.layout.ContentScale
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
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ImagePdfPageSizeMode(
    val titleAr: String,
    val subtitleAr: String
) {
    A4(
        titleAr = "مقاس A4",
        subtitleAr = "صفحات قياسية A4 والصورة في المنتصف داخل الهوامش"
    ),
    ORIGINAL_IMAGE(
        titleAr = "مقاس الصورة الأصلي",
        subtitleAr = "كل صفحة بنفس أبعاد الصورة المختارة"
    )
}

enum class ImagePdfMarginPreset(
    val labelAr: String,
    val marginCm: Float
) {
    NONE(
        labelAr = "بدون (0 سم)",
        marginCm = 0f
    ),
    SMALL(
        labelAr = "صغير (1 سم)",
        marginCm = 1.0f
    ),
    MEDIUM(
        labelAr = "متوسط (2 سم)",
        marginCm = 2.0f
    ),
    LARGE(
        labelAr = "كبير (3 سم)",
        marginCm = 3.0f
    );

    // 1 cm = 28.346457 PDF points (72 pt / 2.54 cm)
    val marginPoints: Float
        get() = marginCm * 28.346457f
}

internal data class SelectedImageForPdfItem(
    val key: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val thumbnail: Bitmap?,
    val widthPx: Int,
    val heightPx: Int
)

internal data class ImagesToPdfOutcome(
    val savedFile: SavedMergedPdfOutcome,
    val pageCount: Int
)

@Composable
internal fun ImagesToPdfToolScreen(
    tool: FileToolItem,
    palette: FileToolsPalette,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var savedUriStrings by rememberSaveable(tool.id) {
        mutableStateOf(FileToolsSelectionStore.getUriStrings(tool.id))
    }
    val selectedImages = remember { mutableStateListOf<SelectedImageForPdfItem>() }
    var isLoadingThumbnails by remember { mutableStateOf(false) }

    var pageSizeMode by rememberSaveable { mutableStateOf(ImagePdfPageSizeMode.A4) }
    var marginPreset by rememberSaveable { mutableStateOf(ImagePdfMarginPreset.SMALL) }

    var isConverting by remember { mutableStateOf(false) }
    var convertProgress by remember { mutableFloatStateOf(0f) }
    var convertStageText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var conversionOutcome by remember { mutableStateOf<ImagesToPdfOutcome?>(null) }

    fun syncPersistedUrisFromSelectedList() {
        val currentList = selectedImages.map { it.uri.toString() }
        savedUriStrings = currentList
        FileToolsSelectionStore.setUriStrings(tool.id, currentList)
    }

    // Restore persisted URIs if composable was recreated or resumed
    LaunchedEffect(tool.id, savedUriStrings) {
        val initialUris = savedUriStrings.ifEmpty { FileToolsSelectionStore.getUriStrings(tool.id) }
        if (initialUris.isNotEmpty() && selectedImages.isEmpty()) {
            val loadedItems = initialUris.mapNotNull { uriStr ->
                runCatching { Uri.parse(uriStr) }.getOrNull()?.let { uri ->
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    loadImageEntryWithExifThumbnail(context, uri)
                }
            }
            if (loadedItems.isNotEmpty()) {
                selectedImages.addAll(loadedItems)
                syncPersistedUrisFromSelectedList()
            }
        }
    }

    val launchMultipleImagePicker = rememberMultipleImagesPickerWithFallback(
        maxItems = 50
    ) { uris ->
        if (uris.isNotEmpty()) {
            errorMessage = null
            conversionOutcome = null
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            val loadedItems = uris.map { uri ->
                loadImageEntryWithExifThumbnail(context, uri)
            }
            selectedImages.addAll(loadedItems)
            syncPersistedUrisFromSelectedList()
        }
    }

    val isExecuteEnabled = selectedImages.isNotEmpty() && !isConverting
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    LaunchedEffect(isConverting, conversionOutcome, errorMessage) {
        if (isConverting || conversionOutcome != null || errorMessage != null) {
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
                    onClick = {
                        launchMultipleImagePicker()
                    },
                    enabled = !isConverting && !isLoadingThumbnails,
                    shape = RoundedCornerShape(28.dp),
                    border = BorderStroke(1.5.dp, palette.primaryBlue),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = palette.primaryBlue
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("filetool_pick_files_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.AddPhotoAlternate,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (selectedImages.isEmpty()) tool.pickButtonLabelAr else "إضافة صور أخرى من المعرض",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                Button(
                    onClick = {
                        if (selectedImages.isEmpty() || isConverting) return@Button
                        val orderedItems = selectedImages.toList()
                        val selectedSizeMode = pageSizeMode
                        val selectedMargin = marginPreset

                        coroutineScope.launch {
                            isConverting = true
                            convertProgress = 0.05f
                            convertStageText = "جاري تجهيز الصور..."
                            errorMessage = null
                            conversionOutcome = null

                            val result = withContext(Dispatchers.IO) {
                                convertImagesToPdfWithPdfBox(
                                    context = context,
                                    items = orderedItems,
                                    pageSizeMode = selectedSizeMode,
                                    marginPreset = selectedMargin,
                                    onProgress = { prog, stage ->
                                        coroutineScope.launch(Dispatchers.Main) {
                                            convertProgress = prog
                                            convertStageText = stage
                                        }
                                    }
                                )
                            }

                            isConverting = false
                            result.onSuccess { outcome ->
                                conversionOutcome = outcome
                                Toast.makeText(
                                    context,
                                    "تم الحفظ في ${outcome.savedFile.displayPath}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                android.util.Log.e("ImagesToPdfTool", "Conversion failed", err)
                                errorMessage = err.localizedMessage?.takeIf { it.isNotBlank() }
                                    ?: "حدث خطأ أثناء تحويل الصور إلى ملف PDF."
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
                        .height(56.dp)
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
                // Success Card at top so it is always immediately visible in viewport
                conversionOutcome?.let { outcome ->
                    item(key = "images_to_pdf_success_card") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.primaryBlue.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("images_to_pdf_success_card")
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
                                            contentDescription = "نجاح التحويل",
                                            tint = Color(0xFF16A34A),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "تم تحويل الصور إلى ملف PDF بنجاح (${outcome.pageCount} صفحة)",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp,
                                            color = palette.textPrimary
                                        )
                                        Text(
                                            text = "${outcome.savedFile.displayPath} (${StorageHelper.formatBytes(outcome.savedFile.sizeBytes)})",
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
                                        onClick = { openPdfUri(context, outcome.savedFile.openUri) },
                                        shape = RoundedCornerShape(16.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = palette.primaryBlue,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("images_to_pdf_open_file_button")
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
                                            .height(48.dp)
                                            .testTag("images_to_pdf_open_folder_button")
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
                    item(key = "images_to_pdf_error") {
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

                // Background conversion progress card at top
                if (isConverting) {
                    item(key = "images_to_pdf_progress") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("images_to_pdf_progress_card")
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
                                        text = convertStageText.ifBlank { "جاري تحويل الصور إلى PDF..." },
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = palette.textPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${(convertProgress * 100).roundToInt()}%",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = palette.primaryBlue
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { convertProgress.coerceIn(0f, 1f) },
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
                item(key = "images_to_pdf_hero") {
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

                // 3. Page Size & Margins Settings Card
                item(key = "images_to_pdf_settings_card") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = palette.cardSurface,
                        shadowElevation = 1.dp,
                        border = BorderStroke(1.dp, palette.borderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("images_to_pdf_settings_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "مقاس الصفحة",
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                                color = palette.textPrimary
                            )

                            ImagePdfPageSizeMode.entries.forEach { mode ->
                                val isSelected = pageSizeMode == mode
                                Surface(
                                    onClick = {
                                        if (!isConverting) {
                                            pageSizeMode = mode
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) palette.primaryBlue.copy(alpha = 0.08f) else palette.chipSurface,
                                    border = BorderStroke(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) palette.primaryBlue else palette.borderSubtle
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("images_pdf_pagesize_${mode.name.lowercase()}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = {
                                                if (!isConverting) {
                                                    pageSizeMode = mode
                                                }
                                            },
                                            colors = RadioButtonDefaults.colors(
                                                selectedColor = palette.primaryBlue
                                            )
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = mode.titleAr,
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.5.sp,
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

                            HorizontalDivider(color = palette.borderSubtle)

                            Text(
                                text = "الهوامش (بالسنتيمتر)",
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = palette.textPrimary
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ImagePdfMarginPreset.entries.forEach { preset ->
                                    val isSelected = marginPreset == preset
                                    Surface(
                                        onClick = {
                                            if (!isConverting) {
                                                marginPreset = preset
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
                                            .testTag("images_pdf_margin_${preset.name.lowercase()}")
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = preset.labelAr,
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                fontSize = 12.5.sp,
                                                color = if (isSelected) Color.White else palette.textPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (isLoadingThumbnails) {
                    item(key = "loading_thumbnails") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    color = palette.primaryBlue,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "جاري قراءة الصور وضبط الاتجاه...",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = palette.textPrimary
                                )
                            }
                        }
                    }
                }

                // 1 & 2. Selected Images Real Thumbnails List + Reorder Controls
                if (selectedImages.isEmpty() && !isLoadingThumbnails) {
                    item(key = "no_images_hint") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("images_to_pdf_empty_hint")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = palette.primaryBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "لم يتم اختيار أي صور بعد. اختر صورة أو أكثر من المعرض لتفعيل زر التحويل إلى PDF.",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.5.sp,
                                    lineHeight = 19.sp,
                                    color = palette.textSecondary
                                )
                            }
                        }
                    }
                } else if (selectedImages.isNotEmpty()) {
                    item(key = "selected_images_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "الصور المختارة (${selectedImages.size} صورة)",
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = palette.textPrimary,
                                modifier = Modifier.testTag("images_to_pdf_count_header")
                            )

                            TextButton(
                                onClick = {
                                    selectedImages.clear()
                                    savedUriStrings = emptyList()
                                    FileToolsSelectionStore.clear(tool.id)
                                    conversionOutcome = null
                                    errorMessage = null
                                },
                                enabled = !isConverting
                            ) {
                                Text(
                                    text = "مسح الكل",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = palette.primaryBlue
                                )
                            }
                        }
                    }

                    itemsIndexed(
                        items = selectedImages,
                        key = { _, item -> item.key }
                    ) { index, item ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("images_to_pdf_item_$index")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Page order number badge
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(palette.primaryBlue.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                        color = palette.primaryBlue
                                    )
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                // Real EXIF-corrected Thumbnail
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.chipSurface)
                                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (item.thumbnail != null) {
                                        Image(
                                            bitmap = item.thumbnail.asImageBitmap(),
                                            contentDescription = item.displayName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Image,
                                            contentDescription = null,
                                            tint = palette.textSecondary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                // Image name, dimensions, and size
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.displayName,
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val dimPart = if (item.widthPx > 0 && item.heightPx > 0) {
                                        "${item.widthPx}×${item.heightPx}"
                                    } else {
                                        ""
                                    }
                                    val sizePart = if (item.sizeBytes > 0L) {
                                        StorageHelper.formatBytes(item.sizeBytes)
                                    } else {
                                        ""
                                    }
                                    val metaLine = listOf("صفحة ${index + 1}", dimPart, sizePart)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" • ")
                                    Text(
                                        text = metaLine,
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 11.5.sp,
                                        color = palette.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                // Move Up
                                IconButton(
                                    onClick = {
                                        if (index > 0) {
                                            val moved = selectedImages.removeAt(index)
                                            selectedImages.add(index - 1, moved)
                                            syncPersistedUrisFromSelectedList()
                                            conversionOutcome = null
                                        }
                                    },
                                    enabled = index > 0 && !isConverting,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("images_to_pdf_move_up_$index")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowUp,
                                        contentDescription = "تحريك لأعلى",
                                        tint = if (index > 0) palette.textPrimary else palette.disabledText
                                    )
                                }

                                // Move Down
                                IconButton(
                                    onClick = {
                                        if (index < selectedImages.lastIndex) {
                                            val moved = selectedImages.removeAt(index)
                                            selectedImages.add(index + 1, moved)
                                            syncPersistedUrisFromSelectedList()
                                            conversionOutcome = null
                                        }
                                    },
                                    enabled = index < selectedImages.lastIndex && !isConverting,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("images_to_pdf_move_down_$index")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = "تحريك لأسفل",
                                        tint = if (index < selectedImages.lastIndex) palette.textPrimary else palette.disabledText
                                    )
                                }

                                // Delete item
                                IconButton(
                                    onClick = {
                                        selectedImages.removeAt(index)
                                        syncPersistedUrisFromSelectedList()
                                        conversionOutcome = null
                                    },
                                    enabled = !isConverting,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("images_to_pdf_remove_$index")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "حذف الصورة",
                                        tint = Color(0xFFDC2626)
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

/**
 * Reads EXIF orientation using android.media.ExifInterface and builds the corresponding
 * rotation / reflection Matrix so mobile camera photos are always oriented upright.
 */
internal fun readExifOrientationMatrix(context: Context, uri: Uri): Matrix {
    val matrix = Matrix()
    val orientation = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val exif = ExifInterface(stream)
            exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.preScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.preScale(-1f, 1f)
        }
    }
    return matrix
}

private fun decodeBitmapWithExif(
    context: Context,
    uri: Uri,
    maxDimensionPx: Int
): Pair<Bitmap, Pair<Int, Int>>? {
    // 1. Read bounds first
    val boundsOpts = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
    }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, boundsOpts)
    } ?: return null

    val rawW = boundsOpts.outWidth
    val rawH = boundsOpts.outHeight
    if (rawW <= 0 || rawH <= 0) return null

    // 2. Calculate inSampleSize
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

    // 3. Apply EXIF rotation / flip via android.media.ExifInterface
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

    // Determine true oriented original pixel dimensions
    val isSwappedAxes = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val o = ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            o == ExifInterface.ORIENTATION_ROTATE_90 ||
                o == ExifInterface.ORIENTATION_ROTATE_270 ||
                o == ExifInterface.ORIENTATION_TRANSPOSE ||
                o == ExifInterface.ORIENTATION_TRANSVERSE
        } ?: false
    }.getOrDefault(false)

    val trueW = if (isSwappedAxes) rawH else rawW
    val trueH = if (isSwappedAxes) rawW else rawH

    // 4. Downscale smoothly if still larger than maxDimensionPx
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

    return finalBitmap to (trueW to trueH)
}

private fun loadImageEntryWithExifThumbnail(
    context: Context,
    uri: Uri
): SelectedImageForPdfItem {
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
        decodeBitmapWithExif(
            context = context,
            uri = uri,
            maxDimensionPx = 240
        )
    }.getOrNull() ?: decodeImageThumbnailAlways(
        context = context,
        uri = uri,
        maxDimensionPx = 240
    )

    val (thumbBmp, trueDims) = decodedPair
    return SelectedImageForPdfItem(
        uri = uri,
        displayName = displayName,
        sizeBytes = exactSize,
        thumbnail = thumbBmp,
        widthPx = trueDims.first,
        heightPx = trueDims.second
    )
}

private fun convertImagesToPdfWithPdfBox(
    context: Context,
    items: List<SelectedImageForPdfItem>,
    pageSizeMode: ImagePdfPageSizeMode,
    marginPreset: ImagePdfMarginPreset,
    onProgress: (Float, String) -> Unit
): Result<ImagesToPdfOutcome> {
    if (items.isEmpty()) {
        return Result.failure(IllegalArgumentException("يرجى اختيار صورة واحدة على الأقل للتحويل."))
    }

    val tempDir = File(context.cacheDir, "pdf_tools_temp").apply { mkdirs() }
    val tempOutFile = File(tempDir, "images_to_pdf_${System.currentTimeMillis()}.pdf")

    return try {
        runCatching { PDFBoxResourceLoader.init(context.applicationContext) }

        val totalImages = items.size
        val marginPt = marginPreset.marginPoints

        PDDocument().use { doc ->
            for ((index, item) in items.withIndex()) {
                val fraction = (index + 1).toFloat() / max(1, totalImages).toFloat()
                onProgress(
                    0.06f + (fraction * 0.84f),
                    "جاري تحويل الصورة ${index + 1} من $totalImages..."
                )

                val decodedPair = runCatching {
                    decodeBitmapWithExif(
                        context = context,
                        uri = item.uri,
                        maxDimensionPx = 2200
                    )
                }.getOrNull() ?: decodeImageThumbnailAlways(
                    context = context,
                    uri = item.uri,
                    maxDimensionPx = 2200
                )

                val orientedBitmap = decodedPair.first

                // Draw onto opaque white RGB bitmap so transparent PNGs render cleanly in JPEGFactory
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

                    when (pageSizeMode) {
                        ImagePdfPageSizeMode.A4 -> {
                            val a4W = PDRectangle.A4.width   // 595.27563 pt
                            val a4H = PDRectangle.A4.height  // 841.8898 pt
                            pageRect = PDRectangle(a4W, a4H)

                            val effectiveMargin = min(marginPt, min(a4W, a4H) * 0.35f)
                            val availW = (a4W - 2f * effectiveMargin).coerceAtLeast(36f)
                            val availH = (a4H - 2f * effectiveMargin).coerceAtLeast(36f)

                            // Preserve aspect ratio without stretching and center inside margins
                            val scale = min(availW / imgW, availH / imgH)
                            drawW = imgW * scale
                            drawH = imgH * scale
                            drawX = effectiveMargin + (availW - drawW) / 2f
                            drawY = effectiveMargin + (availH - drawH) / 2f
                        }

                        ImagePdfPageSizeMode.ORIGINAL_IMAGE -> {
                            // Scale pixel dimensions so longest side is 842pt for crisp standard viewing
                            val maxSidePt = 842f
                            val baseScale = maxSidePt / max(imgW, imgH)
                            val contentW = (imgW * baseScale).coerceAtLeast(36f)
                            val contentH = (imgH * baseScale).coerceAtLeast(36f)

                            val totalW = contentW + (2f * marginPt)
                            val totalH = contentH + (2f * marginPt)
                            pageRect = PDRectangle(totalW, totalH)

                            drawW = contentW
                            drawH = contentH
                            drawX = marginPt
                            drawY = marginPt
                        }
                    }

                    val page = PDPage(pageRect)
                    doc.addPage(page)

                    val pdImage = JPEGFactory.createFromImage(doc, rgbBitmap, 0.90f)
                    PDPageContentStream(
                        doc,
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

            onProgress(0.94f, "جاري حفظ ملف PDF في مجلد رسالة...")
            doc.save(tempOutFile)
        }

        if (!tempOutFile.exists() || tempOutFile.length() <= 0L) {
            return Result.failure(IOException("تعذر إنشاء ملف PDF من الصور المختارة."))
        }

        val desiredFileName = buildResalaToolFileName("تحويل-صور", ".pdf")

        val savedOutcome = savePdfFileToResalaFolder(
            context = context,
            sourceFile = tempOutFile,
            desiredFileName = desiredFileName
        ).getOrElse { throw it }

        onProgress(1f, "اكتمل التحويل بنجاح")
        Result.success(
            ImagesToPdfOutcome(
                savedFile = savedOutcome,
                pageCount = totalImages
            )
        )
    } catch (t: Throwable) {
        Result.failure(
            IOException(
                t.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "حدث خطأ أثناء تحويل الصور إلى ملف PDF. تأكد من صلاحية الصور المختارة.",
                t
            )
        )
    } finally {
        runCatching { tempOutFile.delete() }
    }
}
