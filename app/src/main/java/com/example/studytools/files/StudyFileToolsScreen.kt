package com.example.studytools.files

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.download.engine.StorageHelper
import com.example.pdfstudio.PdfStudioHubScreen
import com.example.ui.MainViewModel
import com.example.ui.theme.AlexandriaFontFamily
import com.example.ui.theme.BackgroundLight
import com.example.ui.theme.RafiqDarkBackground
import com.example.ui.theme.RafiqDarkOnSurface
import com.example.ui.theme.RafiqDarkOnSurfaceVariant
import com.example.ui.theme.RafiqDarkOutline
import com.example.ui.theme.RafiqDarkSurface
import com.example.ui.theme.RafiqDarkSurfaceVariant
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.ToolsOrangeContainer
import com.example.ui.theme.ToolsOrangeDark
import com.example.ui.theme.ToolsOrangeLight
import com.example.ui.theme.ToolsOrangePrimary
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID

enum class FileToolSection(
    val titleAr: String,
    val dotColor: Color
) {
    PDF(
        titleAr = "PDF",
        dotColor = Color(0xFF0C64EA)
    ),
    CONVERT_MERGE(
        titleAr = "تحويل ودمج",
        dotColor = Color(0xFF2563EB)
    ),
    IMAGES(
        titleAr = "صور",
        dotColor = Color(0xFF0284C7)
    ),
    BARCODE(
        titleAr = "باركود",
        dotColor = Color(0xFF4F46E5)
    )
}

enum class FilePickMode {
    MULTIPLE_PDF,
    SINGLE_PDF,
    MULTIPLE_IMAGES,
    SINGLE_IMAGE,
    MIXED_FILES
}

enum class FileToolItem(
    val id: String,
    val section: FileToolSection,
    val titleAr: String,
    val subtitleAr: String,
    val descriptionAr: String,
    val pickButtonLabelAr: String,
    val actionButtonLabelAr: String,
    val icon: ImageVector,
    val pickMode: FilePickMode,
    val isBeta: Boolean = false
) {
    // 1) PDF
    MERGE_PDF(
        id = "merge_pdf",
        section = FileToolSection.PDF,
        titleAr = "دمج عدة ملفات PDF",
        subtitleAr = "جمع أكثر من ملف PDF في ملف واحد مرتب",
        descriptionAr = "اختر ملفين PDF أو أكثر من جهازك، رتّبهم كما تريد، ثم ادمجهم في ملف واحد يُحفظ في مجلد رسالة.",
        pickButtonLabelAr = "اختيار ملفات PDF",
        actionButtonLabelAr = "دمج الملفات وحفظ PDF",
        icon = Icons.Default.LibraryAdd,
        pickMode = FilePickMode.MULTIPLE_PDF
    ),
    SPLIT_PDF(
        id = "split_pdf",
        section = FileToolSection.PDF,
        titleAr = "تقسيم PDF",
        subtitleAr = "تقسيم ملف PDF كبير إلى أجزاء منفصلة",
        descriptionAr = "اختر ملف PDF من جهازك لتقسيم صفحاته إلى ملفات منفصلة بسهولة.",
        pickButtonLabelAr = "اختيار ملف PDF",
        actionButtonLabelAr = "تقسيم الملف",
        icon = Icons.Default.ContentCut,
        pickMode = FilePickMode.SINGLE_PDF
    ),
    EXTRACT_PAGES_PDF(
        id = "extract_pages_pdf",
        section = FileToolSection.PDF,
        titleAr = "استخراج صفحات معينة",
        subtitleAr = "حفظ صفحات محددة من ملف PDF في ملف مستقل",
        descriptionAr = "اختر ملف PDF لتحديد واستخراج الصفحات المطلوبة في ملف PDF جديد.",
        pickButtonLabelAr = "اختيار ملف PDF",
        actionButtonLabelAr = "استخراج الصفحات",
        icon = Icons.Default.FindInPage,
        pickMode = FilePickMode.SINGLE_PDF
    ),
    COMPRESS_PDF(
        id = "compress_pdf",
        section = FileToolSection.PDF,
        titleAr = "ضغط PDF",
        subtitleAr = "تقليل حجم ملف PDF مع الحفاظ على وضوح القراءة",
        descriptionAr = "اختر ملف PDF لتقليل حجمه وتسهيل مشاركته وحفظه على جهازك.",
        pickButtonLabelAr = "اختيار ملف PDF",
        actionButtonLabelAr = "ضغط الملف",
        icon = Icons.Default.Compress,
        pickMode = FilePickMode.SINGLE_PDF
    ),
    WATERMARK_PDF(
        id = "watermark_pdf",
        section = FileToolSection.PDF,
        titleAr = "إضافة علامة مائية",
        subtitleAr = "وضع نص أو شعار كعلامة مائية على صفحات PDF",
        descriptionAr = "اختر ملف PDF لإضافة علامة مائية مخصصة على جميع صفحاته.",
        pickButtonLabelAr = "اختيار ملف PDF",
        actionButtonLabelAr = "إضافة العلامة المائية",
        icon = Icons.Default.BrandingWatermark,
        pickMode = FilePickMode.SINGLE_PDF
    ),

    // 2) تحويل ودمج
    IMAGES_TO_PDF(
        id = "images_to_pdf",
        section = FileToolSection.CONVERT_MERGE,
        titleAr = "تحويل الصور إلى PDF",
        subtitleAr = "تجميع صور الملازم والدفاتر في ملف PDF واحد",
        descriptionAr = "اختر صورة أو أكثر من جهازك لتحويلها إلى ملف PDF منسق.",
        pickButtonLabelAr = "اختيار الصور",
        actionButtonLabelAr = "تحويل إلى PDF",
        icon = Icons.Default.Collections,
        pickMode = FilePickMode.MULTIPLE_IMAGES
    ),
    PDF_TO_IMAGES(
        id = "pdf_to_images",
        section = FileToolSection.CONVERT_MERGE,
        titleAr = "تحويل PDF إلى صور",
        subtitleAr = "حفظ صفحات ملف PDF كصور عالية الجودة",
        descriptionAr = "اختر ملف PDF لتحويل صفحاته إلى صور منفصلة بجودة واضحة.",
        pickButtonLabelAr = "اختيار ملف PDF",
        actionButtonLabelAr = "تحويل إلى صور",
        icon = Icons.Default.BurstMode,
        pickMode = FilePickMode.SINGLE_PDF
    ),
    MERGE_IMAGES_AND_PDF(
        id = "merge_images_and_pdf",
        section = FileToolSection.CONVERT_MERGE,
        titleAr = "دمج صور وPDF في ملف واحد",
        subtitleAr = "دمج الصور وملفات PDF معاً في مستند واحد",
        descriptionAr = "اختر ملفات PDF وصوراً من جهازك لدمجها معاً في ملف PDF موحد.",
        pickButtonLabelAr = "اختيار صور وملفات PDF",
        actionButtonLabelAr = "دمج في ملف واحد",
        icon = Icons.Default.MergeType,
        pickMode = FilePickMode.MIXED_FILES
    ),

    // 3) صور
    BOARD_ENHANCE(
        id = "board_enhance",
        section = FileToolSection.IMAGES,
        titleAr = "تحويل صورة السبورة لملف واضح",
        subtitleAr = "توضيح وتحسين تباين صور السبورة والمستندات",
        descriptionAr = "اختر صورة السبورة أو الورقة لتحسين الإضاءة والتباين وجعل الكتابة واضحة.",
        pickButtonLabelAr = "اختيار صورة السبورة",
        actionButtonLabelAr = "تحسين وحفظ الصورة",
        icon = Icons.Default.AutoFixHigh,
        pickMode = FilePickMode.SINGLE_IMAGE
    ),
    REMOVE_BG(
        id = "remove_bg",
        section = FileToolSection.IMAGES,
        titleAr = "إزالة الخلفية",
        subtitleAr = "تفريغ خلفية الصور والعناصر بدقة",
        descriptionAr = "اختر صورة من جهازك لإزالة خلفيتها وحفظها بخلفية شفافة.",
        pickButtonLabelAr = "اختيار صورة",
        actionButtonLabelAr = "إزالة الخلفية",
        icon = Icons.Default.ContentPasteOff,
        pickMode = FilePickMode.SINGLE_IMAGE,
        isBeta = true
    ),

    // 4) باركود
    BARCODE_READER(
        id = "barcode_reader",
        section = FileToolSection.BARCODE,
        titleAr = "قارئ الباركود",
        subtitleAr = "قراءة رموز QR والباركود من الصور",
        descriptionAr = "اختر صورة تحتوي على رمز QR أو باركود لاستخراج محتواها.",
        pickButtonLabelAr = "اختيار صورة الباركود",
        actionButtonLabelAr = "قراءة الباركود",
        icon = Icons.Default.QrCodeScanner,
        pickMode = FilePickMode.SINGLE_IMAGE
    ),
    BARCODE_GENERATOR(
        id = "barcode_generator",
        section = FileToolSection.BARCODE,
        titleAr = "منشئ الباركود",
        subtitleAr = "إنشاء رمز QR أو باركود للروابط والنصوص والملفات",
        descriptionAr = "اختر ملفاً أو محتوى لإنشاء رمز باركود أو QR جاهز للمشاركة.",
        pickButtonLabelAr = "اختيار ملف",
        actionButtonLabelAr = "إنشاء الباركود",
        icon = Icons.Default.QrCode2,
        pickMode = FilePickMode.MIXED_FILES
    )
}

data class SelectedFileEntry(
    val key: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long
)

data class SavedMergedPdfOutcome(
    val fileName: String,
    val displayPath: String,
    val openUri: Uri,
    val sizeBytes: Long
)

internal data class FileToolsPalette(
    val screenBackground: Color,
    val cardSurface: Color,
    val primaryBlue: Color,
    val primaryBlueDark: Color,
    val chipSurface: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val borderSubtle: Color,
    val disabledBg: Color,
    val disabledText: Color
)

@Composable
private fun rememberFileToolsPalette(): FileToolsPalette {
    val isDark = MaterialTheme.colorScheme.background.let {
        (it.red * 0.299f + it.green * 0.587f + it.blue * 0.114f) < 0.45f
    }
    return remember(isDark) {
        if (isDark) {
            FileToolsPalette(
                screenBackground = RafiqDarkBackground,
                cardSurface = RafiqDarkSurface,
                primaryBlue = ToolsOrangeLight,
                primaryBlueDark = ToolsOrangePrimary,
                chipSurface = RafiqDarkSurfaceVariant,
                textPrimary = RafiqDarkOnSurface,
                textSecondary = RafiqDarkOnSurfaceVariant,
                borderSubtle = RafiqDarkOutline,
                disabledBg = RafiqDarkSurfaceVariant,
                disabledText = RafiqDarkOnSurfaceVariant
            )
        } else {
            FileToolsPalette(
                screenBackground = BackgroundLight,
                cardSurface = SurfaceWhite,
                primaryBlue = ToolsOrangePrimary,
                primaryBlueDark = ToolsOrangeDark,
                chipSurface = ToolsOrangeContainer,
                textPrimary = TextPrimary,
                textSecondary = TextMuted,
                borderSubtle = SurfaceBorder,
                disabledBg = SurfaceBorder,
                disabledText = Color(0xFF94A3B8)
            )
        }
    }
}

@Composable
fun StudyFileToolsScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val palette = rememberFileToolsPalette()
    var inAppPdfUri by rememberSaveable { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        InAppPdfOpener.open = { uri -> inAppPdfUri = uri.toString() }
        onDispose { InAppPdfOpener.open = null }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching {
                PDFBoxResourceLoader.init(context.applicationContext)
            }
        }
    }

    val viewerUri = inAppPdfUri
    if (viewerUri != null) {
        PdfStudioHubScreen(
            viewModel = viewModel,
            initialPdfUri = viewerUri,
            initialPdfTitle = Uri.parse(viewerUri).lastPathSegment?.substringAfterLast('/') ?: "ملف PDF",
            onNavigateBack = { inAppPdfUri = null },
            onClearIncomingPdf = { inAppPdfUri = null }
        )
        return
    }

    var activeToolId by rememberSaveable { mutableStateOf<String?>(null) }
    val activeTool = remember(activeToolId) {
        FileToolItem.entries.firstOrNull { it.id == activeToolId }
    }

    BackHandler {
        if (activeToolId != null) {
            activeToolId = null
        } else {
            onNavigateBack()
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AnimatedContent(
            targetState = activeTool,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "fileToolsNavigation"
        ) { selectedTool ->
            if (selectedTool == null) {
                FileToolsHubContent(
                    palette = palette,
                    onSelectTool = { activeToolId = it.id },
                    onNavigateBack = onNavigateBack
                )
            } else {
                val realToolScreen = resolveImplementedFileToolScreen(selectedTool)
                if (realToolScreen != null) {
                    realToolScreen(palette) { activeToolId = null }
                } else {
                    UnifiedFileToolTemplateScreen(
                        tool = selectedTool,
                        palette = palette,
                        onNavigateBack = { activeToolId = null }
                    )
                }
            }
        }
    }
}

private fun resolveImplementedFileToolScreen(
    tool: FileToolItem
): (@Composable (FileToolsPalette, () -> Unit) -> Unit)? = when (tool) {
    FileToolItem.MERGE_PDF -> { palette, onBack ->
        MergePdfToolScreen(
            tool = tool,
            palette = palette,
            onNavigateBack = onBack
        )
    }
    FileToolItem.SPLIT_PDF -> { palette, onBack ->
        SplitPdfToolScreen(
            tool = tool,
            palette = palette,
            onNavigateBack = onBack
        )
    }
    FileToolItem.EXTRACT_PAGES_PDF -> { palette, onBack ->
        ExtractPagesPdfToolScreen(
            tool = tool,
            palette = palette,
            onNavigateBack = onBack
        )
    }
    FileToolItem.COMPRESS_PDF -> { palette, onBack ->
        CompressPdfToolScreen(
            tool = tool,
            palette = palette,
            onNavigateBack = onBack
        )
    }
    FileToolItem.WATERMARK_PDF -> { palette, onBack ->
        WatermarkPdfToolScreen(
            tool = tool,
            palette = palette,
            onNavigateBack = onBack
        )
    }
    FileToolItem.IMAGES_TO_PDF -> { palette, onBack ->
        ImagesToPdfToolScreen(
            tool = tool,
            palette = palette,
            onNavigateBack = onBack
        )
    }
    FileToolItem.PDF_TO_IMAGES -> { palette, onBack ->
        PdfToImagesToolScreen(
            tool = tool,
            palette = palette,
            onNavigateBack = onBack
        )
    }
    FileToolItem.MERGE_IMAGES_AND_PDF -> { palette, onBack ->
        MergeFilesToolScreen(
            tool = tool,
            palette = palette,
            onNavigateBack = onBack
        )
    }
    FileToolItem.BOARD_ENHANCE -> { palette, onBack ->
        WhiteboardToolScreen(
            tool = tool,
            palette = palette,
            onNavigateBack = onBack
        )
    }
    FileToolItem.REMOVE_BG -> { palette, onBack ->
        BackgroundRemovalToolScreen(
            tool = tool,
            palette = palette,
            onNavigateBack = onBack
        )
    }
    FileToolItem.BARCODE_READER -> { palette, onBack ->
        BarcodeReaderToolScreen(
            tool = tool,
            palette = palette,
            onNavigateBack = onBack
        )
    }
    FileToolItem.BARCODE_GENERATOR -> { palette, onBack ->
        BarcodeToolScreen(
            tool = tool,
            palette = palette,
            onNavigateBack = onBack
        )
    }
    else -> null
}

private fun FileToolItem.hasImplementedScreen(): Boolean =
    resolveImplementedFileToolScreen(this) != null

@Composable
private fun FileToolsHubContent(
    palette: FileToolsPalette,
    onSelectTool: (FileToolItem) -> Unit,
    onNavigateBack: () -> Unit
) {
    val groupedTools = remember {
        FileToolSection.entries.map { section ->
            section to FileToolItem.entries.filter { it.section == section }
        }
    }

    Scaffold(
        containerColor = palette.screenBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("filetools_hub_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header: عنوان "أدوات الملفات" وسطر صغير تحته، وزرار رجوع، وأيقونة مجلد
            item(key = "hub_header") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.cardSurface,
                    shadowElevation = 1.dp,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.chipSurface)
                                .testTag("filetools_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "رجوع",
                                tint = palette.textPrimary
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "أدوات الملفات",
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 19.sp,
                                color = palette.textPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "إدارة ومعالجة ملفات PDF والصور والباركود بسهولة",
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Normal,
                                fontSize = 12.sp,
                                color = palette.textSecondary
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.primaryBlue.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Folder,
                                contentDescription = "أيقونة مجلد",
                                tint = palette.primaryBlue,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }

            groupedTools.forEach { (section, tools) ->
                item(key = "section_${section.name}") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 2.dp, start = 4.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(section.dotColor)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = section.titleAr,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = palette.textSecondary
                        )
                    }
                }

                items(
                    items = tools,
                    key = { it.id }
                ) { tool ->
                    FileToolHubRowCard(
                        tool = tool,
                        palette = palette,
                        onClick = { onSelectTool(tool) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FileToolHubRowCard(
    tool: FileToolItem,
    palette: FileToolsPalette,
    onClick: () -> Unit
) {
    val sectionColor = tool.section.dotColor
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = palette.cardSurface,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, palette.borderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 68.dp)
            .testTag("filetool_row_${tool.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // مربع أيقونة 40dp بزاوية 12dp بلون القسم
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(sectionColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = tool.titleAr,
                    tint = sectionColor,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // عنوان عريض 15، وسطر فرعي رمادي 12
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tool.titleAr,
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tool.subtitleAr,
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (tool.isBeta) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = palette.chipSurface,
                    modifier = Modifier.testTag("filetool_badge_beta_${tool.id}")
                ) {
                    Text(
                        text = "تجريبي",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))
            }

            if (!tool.hasImplementedScreen()) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = palette.chipSurface,
                    modifier = Modifier.testTag("filetool_badge_wip_${tool.id}")
                ) {
                    Text(
                        text = "قيد الإنشاء",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))
            }

            // سهم على الشمال (RTL)
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "فتح ${tool.titleAr}",
                tint = palette.textSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
internal fun FileToolScreenTopBar(
    titleAr: String,
    palette: FileToolsPalette,
    onNavigateBack: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = titleAr,
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 56.dp)
            )

            IconButton(
                onClick = onNavigateBack,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(48.dp)
                    .testTag("filetool_screen_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "رجوع",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        HorizontalDivider(
            thickness = 1.dp,
            color = palette.borderSubtle
        )
    }
}

@Composable
internal fun FileToolActionPair(
    palette: FileToolsPalette,
    primaryLabel: String,
    primaryIcon: ImageVector,
    onPrimary: () -> Unit,
    secondaryLabel: String,
    secondaryIcon: ImageVector,
    onSecondary: () -> Unit,
    primaryTestTag: String? = null,
    secondaryTestTag: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = onPrimary,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.primaryBlue,
                contentColor = Color.White
            ),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .then(if (primaryTestTag != null) Modifier.testTag(primaryTestTag) else Modifier)
        ) {
            Icon(
                imageVector = primaryIcon,
                contentDescription = null,
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = primaryLabel,
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        OutlinedButton(
            onClick = onSecondary,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.2.dp, palette.primaryBlue),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = palette.primaryBlue
            ),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .then(if (secondaryTestTag != null) Modifier.testTag(secondaryTestTag) else Modifier)
        ) {
            Icon(
                imageVector = secondaryIcon,
                contentDescription = null,
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = secondaryLabel,
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun FileToolEmptyState(
    palette: FileToolsPalette,
    icon: ImageVector,
    hintAr: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(104.dp)
                .clip(CircleShape)
                .background(palette.primaryBlue.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.primaryBlue,
                modifier = Modifier.size(44.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = hintAr,
            fontFamily = AlexandriaFontFamily,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp)
        )
    }
}

@Composable
private fun MergePdfToolScreen(
    tool: FileToolItem,
    palette: FileToolsPalette,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var savedUriStrings by rememberSaveable(tool.id) {
        mutableStateOf(FileToolsSelectionStore.getUriStrings(tool.id))
    }
    val selectedFiles = remember { mutableStateListOf<SelectedFileEntry>() }
    var isMerging by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var savedOutcome by remember { mutableStateOf<SavedMergedPdfOutcome?>(null) }

    fun syncPersistedMergeUris() {
        val currentList = selectedFiles.map { it.uri.toString() }
        savedUriStrings = currentList
        FileToolsSelectionStore.setUriStrings(tool.id, currentList)
    }

    LaunchedEffect(tool.id) {
        val initialUris = savedUriStrings.ifEmpty { FileToolsSelectionStore.getUriStrings(tool.id) }
        if (initialUris.isNotEmpty() && selectedFiles.isEmpty()) {
            initialUris.forEach { uriStr ->
                runCatching { Uri.parse(uriStr) }.getOrNull()?.let { uri ->
                    val meta = resolveUriMetadata(context, uri)
                    selectedFiles.add(
                        SelectedFileEntry(
                            uri = uri,
                            displayName = meta.first,
                            sizeBytes = meta.second
                        )
                    )
                }
            }
            syncPersistedMergeUris()
        }
    }

    val pickMultiplePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            errorMessage = null
            savedOutcome = null
            FileToolsSelectionStore.appendUris(context, tool.id, uris)
            uris.forEach { uri ->
                val meta = resolveUriMetadata(context, uri)
                selectedFiles.add(
                    SelectedFileEntry(
                        uri = uri,
                        displayName = meta.first,
                        sizeBytes = meta.second
                    )
                )
            }
            syncPersistedMergeUris()
        }
    }

    val isActionReady = selectedFiles.isNotEmpty() && !isMerging
    val listState = rememberLazyListState()

    LaunchedEffect(isMerging, savedOutcome, errorMessage) {
        if (isMerging || savedOutcome != null || errorMessage != null) {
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
                        pickMultiplePdfLauncher.launch(arrayOf("application/pdf"))
                    },
                    enabled = !isMerging,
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
                        text = if (selectedFiles.isEmpty()) tool.pickButtonLabelAr else "إضافة ملفات PDF أخرى",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                Button(
                    onClick = {
                        if (selectedFiles.isEmpty() || isMerging) return@Button
                        val urisToMerge = selectedFiles.map { it.uri }
                        coroutineScope.launch {
                            isMerging = true
                            errorMessage = null
                            savedOutcome = null
                            val result = withContext(Dispatchers.IO) {
                                mergeAndSavePdfToResalaDownloads(context, urisToMerge)
                            }
                            isMerging = false
                            result.onSuccess { outcome ->
                                savedOutcome = outcome
                                Toast.makeText(
                                    context,
                                    "تم الحفظ في ${outcome.displayPath}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                android.util.Log.e("MergePdfTool", "Merge PDF failed", err)
                                errorMessage = err.localizedMessage
                                    ?: "تعذر دمج ملفات PDF. تأكد من أن الملفات صالحة وغير محمية بكلمة مرور."
                            }
                        }
                    },
                    enabled = isActionReady,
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
                    item(key = "merge_success") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.primaryBlue.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("merge_pdf_success_card")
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
                                            text = "تم دمج الملفات وحفظها بنجاح",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp,
                                            color = palette.textPrimary
                                        )
                                        Text(
                                            text = "${outcome.displayPath} (${StorageHelper.formatBytes(outcome.sizeBytes)})",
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
                                            .testTag("merge_pdf_open_result_button")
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
                                            .testTag("merge_pdf_open_folder_button")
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
                    item(key = "merge_error") {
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

                if (isMerging) {
                    item(key = "merging_progress") {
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
                                    text = "جاري دمج الملفات وحفظ الناتج في Download/${StorageHelper.APP_FOLDER_NAME}...",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = palette.textPrimary
                                )
                            }
                        }
                    }
                }

                item(key = "hero_card") {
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
                            // دايرة كبيرة فاتحة 96dp فيها أيقونة الأداة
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

                if (selectedFiles.isNotEmpty()) {
                    item(key = "selected_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "الملفات المختارة (${selectedFiles.size})",
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = palette.textPrimary
                            )
                            TextButton(
                                onClick = {
                                    selectedFiles.clear()
                                    savedUriStrings = emptyList()
                                    FileToolsSelectionStore.clear(tool.id)
                                    savedOutcome = null
                                    errorMessage = null
                                },
                                enabled = !isMerging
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
                        items = selectedFiles,
                        key = { _, item -> item.key }
                    ) { index, item ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.cardSurface,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("merge_pdf_item_$index")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Order number badge
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.primaryBlue.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = palette.primaryBlue
                                    )
                                }

                                Spacer(modifier = Modifier.width(10.dp))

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
                                    if (item.sizeBytes > 0L) {
                                        Text(
                                            text = StorageHelper.formatBytes(item.sizeBytes),
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Normal,
                                            fontSize = 11.5.sp,
                                            color = palette.textSecondary
                                        )
                                    }
                                }

                                // Move Up
                                IconButton(
                                    onClick = {
                                        if (index > 0) {
                                            val moved = selectedFiles.removeAt(index)
                                            selectedFiles.add(index - 1, moved)
                                            syncPersistedMergeUris()
                                        }
                                    },
                                    enabled = index > 0 && !isMerging,
                                    modifier = Modifier.size(38.dp)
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
                                        if (index < selectedFiles.lastIndex) {
                                            val moved = selectedFiles.removeAt(index)
                                            selectedFiles.add(index + 1, moved)
                                            syncPersistedMergeUris()
                                        }
                                    },
                                    enabled = index < selectedFiles.lastIndex && !isMerging,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = "تحريك لأسفل",
                                        tint = if (index < selectedFiles.lastIndex) palette.textPrimary else palette.disabledText
                                    )
                                }

                                // Remove
                                IconButton(
                                    onClick = {
                                        selectedFiles.removeAt(index)
                                        syncPersistedMergeUris()
                                    },
                                    enabled = !isMerging,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "حذف الملف",
                                        tint = Color(0xFFDC2626)
                                    )
                                }
                            }
                        }
                    }

                    if (selectedFiles.size == 1) {
                        item(key = "min_two_hint") {
                            Text(
                                text = "أضف ملف PDF آخر على الأقل لتفعيل الدمج.",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UnifiedFileToolTemplateScreen(
    tool: FileToolItem,
    palette: FileToolsPalette,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    var savedUriStrings by rememberSaveable(tool.id) {
        mutableStateOf(FileToolsSelectionStore.getUriStrings(tool.id))
    }
    val selectedFiles = remember(tool.id) { mutableStateListOf<SelectedFileEntry>() }

    fun populateSelectedEntriesFromUris(uris: List<Uri>) {
        selectedFiles.clear()
        uris.forEach { uri ->
            val meta = resolveUriMetadata(context, uri)
            selectedFiles.add(
                SelectedFileEntry(
                    uri = uri,
                    displayName = meta.first,
                    sizeBytes = meta.second
                )
            )
        }
    }

    LaunchedEffect(tool.id) {
        val initialUris = savedUriStrings.ifEmpty { FileToolsSelectionStore.getUriStrings(tool.id) }
        if (initialUris.isNotEmpty() && selectedFiles.isEmpty()) {
            val parsed = initialUris.mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
            populateSelectedEntriesFromUris(parsed)
        }
    }

    val singleDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            savedUriStrings = FileToolsSelectionStore.replaceSingleUri(context, tool.id, uri)
            populateSelectedEntriesFromUris(listOf(uri))
        }
    }

    val multipleDocumentsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            savedUriStrings = FileToolsSelectionStore.replaceUris(context, tool.id, uris)
            populateSelectedEntriesFromUris(uris)
        }
    }

    val launchSingleImagePicker = rememberSingleImagePickerWithFallback { uri ->
        savedUriStrings = FileToolsSelectionStore.replaceSingleUri(context, tool.id, uri)
        populateSelectedEntriesFromUris(listOf(uri))
    }

    val launchMultipleImagesPicker = rememberMultipleImagesPickerWithFallback(maxItems = 25) { uris ->
        if (uris.isNotEmpty()) {
            savedUriStrings = FileToolsSelectionStore.replaceUris(context, tool.id, uris)
            populateSelectedEntriesFromUris(uris)
        }
    }

    val launchFilePicker: () -> Unit = {
        when (tool.pickMode) {
            FilePickMode.SINGLE_PDF -> singleDocumentLauncher.launch(arrayOf("application/pdf"))
            FilePickMode.MULTIPLE_PDF -> multipleDocumentsLauncher.launch(arrayOf("application/pdf"))
            FilePickMode.SINGLE_IMAGE -> launchSingleImagePicker()
            FilePickMode.MULTIPLE_IMAGES -> launchMultipleImagesPicker()
            FilePickMode.MIXED_FILES -> multipleDocumentsLauncher.launch(
                arrayOf("application/pdf", "image/*")
            )
        }
    }

    Scaffold(
        containerColor = palette.screenBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            Surface(
                color = palette.screenBackground,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = launchFilePicker,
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
                            text = tool.pickButtonLabelAr,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }

                    Button(
                        onClick = {},
                        enabled = false,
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
                        Text(
                            text = tool.actionButtonLabelAr,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }

                    Text(
                        text = "هذه الأداة قيد الإنشاء، وسيكون متاحًا قريبًا",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("filetool_under_construction_caption")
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FileToolScreenTopBar(
                titleAr = tool.titleAr,
                palette = palette,
                onNavigateBack = onNavigateBack
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = palette.cardSurface,
                    shadowElevation = 1.dp,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // دايرة كبيرة فاتحة 96dp فيها أيقونة الأداة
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

                        Spacer(modifier = Modifier.height(16.dp))

                        // تحتها سطر توضيحي
                        Text(
                            text = tool.descriptionAr,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                            color = palette.textSecondary,
                            textAlign = TextAlign.Center
                        )

                        if (selectedFiles.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = palette.chipSurface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "تم اختيار (${selectedFiles.size}):",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                        color = palette.textPrimary
                                    )
                                    selectedFiles.forEach { fileEntry ->
                                        Text(
                                            text = "• ${fileEntry.displayName}",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 12.sp,
                                            color = palette.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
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

internal fun resolveUriMetadata(context: Context, uri: Uri): Pair<String, Long> {
    var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "document.pdf"
    var sizeBytes = 0L
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0) {
                    cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let {
                        displayName = it
                    }
                }
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    sizeBytes = cursor.getLong(sizeIdx)
                }
            }
        }
    }
    return displayName to sizeBytes
}

private fun mergeAndSavePdfToResalaDownloads(
    context: Context,
    uris: List<Uri>
): Result<SavedMergedPdfOutcome> {
    if (uris.isEmpty()) {
        return Result.failure(IllegalArgumentException("اختر ملف PDF واحداً على الأقل للدمج."))
    }

    val tempDir = File(context.cacheDir, "pdf_tools_temp").apply { mkdirs() }
    val tempOutFile = File(tempDir, "merged_temp_${System.currentTimeMillis()}.pdf")
    val openedStreams = mutableListOf<java.io.InputStream>()

    return try {
        runCatching { PDFBoxResourceLoader.init(context.applicationContext) }

        val merger = PDFMergerUtility()
        merger.destinationFileName = tempOutFile.absolutePath

        for (uri in uris) {
            val stream = context.contentResolver.openInputStream(uri)
                ?: throw IOException("تعذر فتح أحد الملفات المختارة للقراءة.")
            openedStreams.add(stream)
            merger.addSource(stream)
        }

        merger.mergeDocuments(MemoryUsageSetting.setupMainMemoryOnly())
        openedStreams.forEach { runCatching { it.close() } }
        openedStreams.clear()

        if (!tempOutFile.exists() || tempOutFile.length() <= 0L) {
            return Result.failure(IOException("فشل إنشاء ملف PDF المدمج."))
        }

        val desiredFileName = buildResalaToolFileName("دمج", ".pdf")
        val savedOutcome = savePdfFileToResalaFolder(
            context = context,
            sourceFile = tempOutFile,
            desiredFileName = desiredFileName
        )
        runCatching { tempOutFile.delete() }
        savedOutcome
    } catch (t: Throwable) {
        openedStreams.forEach { runCatching { it.close() } }
        runCatching { tempOutFile.delete() }
        Result.failure(t)
    }
}

private val reservedResalaFileNamesLock = Any()
private val reservedResalaFileNames = mutableSetOf<String>()

/**
 * Builds the standardized flat filename: `رسالة-<الأداة>_yyyy-MM-dd_HH-mm.ext`
 * using ASCII digits and 24-hour local time, with no source image dimensions.
 */
internal fun buildResalaToolFileName(toolSlugAr: String, extensionWithDot: String): String {
    val timestamp = java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm", java.util.Locale.US)
        .format(java.util.Date())
    val cleanSlug = toolSlugAr.trim().trim('-', '_')
    val cleanExt = if (extensionWithDot.startsWith(".")) extensionWithDot else ".$extensionWithDot"
    return "رسالة-${cleanSlug}_$timestamp$cleanExt"
}

/**
 * Prevents RTL BiDi Rule W2 from reversing `yyyy-MM-dd_HH-mm` into `mm-HH_dd-MM-yyyy`
 * when rendered after Arabic letters inside Compose RTL Text or Toast.
 */
internal fun formatFileNameForBidiDisplay(text: String): String {
    return text.replace(Regex("_(?=\\d{4}-\\d{2}-\\d{2})"), "_\u200E")
}

internal fun resalaFileExistsInMediaStoreOrDisk(context: Context, fileName: String): Boolean {
    @Suppress("DEPRECATION")
    val publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    val diskFile = File(File(publicDownloads, StorageHelper.APP_FOLDER_NAME), fileName)
    if (diskFile.exists()) return true

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val existsInMediaStore = runCatching {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                arrayOf(fileName),
                null
            )?.use { cursor -> cursor.moveToFirst() } ?: false
        }.getOrDefault(false)
        if (existsInMediaStore) return true
    }
    return false
}

internal fun resolveUniqueResalaFileName(
    context: Context,
    desiredFileName: String,
    defaultExtension: String
): String {
    val flatName = desiredFileName
        .replace("\u200E", "")
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .trim()
    val dotIndex = flatName.lastIndexOf('.')
    val baseName = if (dotIndex > 0) flatName.substring(0, dotIndex) else flatName
    val ext = if (dotIndex > 0) flatName.substring(dotIndex) else defaultExtension

    synchronized(reservedResalaFileNamesLock) {
        var suffixNumber = 1
        while (suffixNumber < 500) {
            val candidate = if (suffixNumber == 1) {
                "$baseName$ext"
            } else {
                "$baseName-$suffixNumber$ext"
            }
            if (!reservedResalaFileNames.contains(candidate) &&
                !resalaFileExistsInMediaStoreOrDisk(context, candidate)
            ) {
                reservedResalaFileNames.add(candidate)
                return candidate
            }
            suffixNumber++
        }
        val fallback = "$baseName-${System.currentTimeMillis() % 10000}$ext"
        reservedResalaFileNames.add(fallback)
        return fallback
    }
}

internal fun savePdfFileToResalaFolder(
    context: Context,
    sourceFile: File,
    desiredFileName: String
): Result<SavedMergedPdfOutcome> {
    val mimeType = "application/pdf"
    val relativeFolder = "${Environment.DIRECTORY_DOWNLOADS}/${StorageHelper.APP_FOLDER_NAME}"
    val fileSize = sourceFile.length()
    val flatDesired = desiredFileName
        .replace("\u200E", "")
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .trim()
    val dotIndex = flatDesired.lastIndexOf('.')
    val baseName = if (dotIndex > 0) flatDesired.substring(0, dotIndex) else flatDesired
    val ext = if (dotIndex > 0) flatDesired.substring(dotIndex) else ".pdf"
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
            ?: return Result.failure(IOException("تعذر إنشاء ملف PDF في مجلد Download/${StorageHelper.APP_FOLDER_NAME}"))

        return try {
            resolver.openOutputStream(targetUri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                    out.flush()
                }
            } ?: return Result.failure(IOException("تعذر كتابة ملف PDF في التنزيلات"))

            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(targetUri, publishValues, null, null)

            val uiFileName = formatFileNameForBidiDisplay(finalName)
            val displayPath = "Download/${StorageHelper.APP_FOLDER_NAME}/$uiFileName"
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
        val resalaDir = File(publicDownloads, StorageHelper.APP_FOLDER_NAME)
        val targetDir = if (resalaDir.exists() || resalaDir.mkdirs()) {
            resalaDir
        } else {
            val fallbackBase = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
            File(fallbackBase, StorageHelper.APP_FOLDER_NAME).apply { mkdirs() }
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
                displayPath = "Download/${StorageHelper.APP_FOLDER_NAME}/$uiFileName",
                openUri = providerUri,
                sizeBytes = destFile.length()
            )
        )
    } catch (t: Throwable) {
        Result.failure(t)
    }
}

/**
 * جسر داخلي: أزرار «فتح الملف» في أدوات الملفات تفتح ملف الـ PDF داخل التطبيق نفسه
 * (قارئ/محرر PDF المدمج) بدلاً من الاعتماد على تطبيق خارجي قد لا يكون مثبتاً على الجهاز.
 */
internal object InAppPdfOpener {
    var open: ((Uri) -> Unit)? = null
}

internal fun openPdfUri(context: Context, uri: Uri) {
    val inAppOpener = InAppPdfOpener.open
    if (inAppOpener != null) {
        inAppOpener(uri)
        return
    }
    try {
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(viewIntent, "فتح ملف PDF"))
    } catch (_: Throwable) {
        Toast.makeText(
            context,
            "لا يوجد تطبيق لفتح ملفات PDF على الجهاز",
            Toast.LENGTH_SHORT
        ).show()
    }
}
