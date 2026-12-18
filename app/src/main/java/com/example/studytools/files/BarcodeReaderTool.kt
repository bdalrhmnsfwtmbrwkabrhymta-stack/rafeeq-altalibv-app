package com.example.studytools.files

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Patterns
import android.util.Size
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.ui.theme.AlexandriaFontFamily
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Result
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.EnumMap
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

enum class BarcodeScanSource(val labelAr: String) {
    CAMERA("من الكاميرا"),
    IMAGE("من صورة")
}

data class BarcodeReadEntry(
    val id: String = UUID.randomUUID().toString(),
    val formatNameAr: String,
    val rawFormatName: String,
    val content: String,
    val timestampText: String,
    val source: BarcodeScanSource
)

/**
 * In-memory session store for the last 10 barcode reads so that history persists
 * while navigating across screens inside the app without unnecessary disk I/O.
 */
internal object BarcodeReaderSessionHistory {
    private const val MAX_HISTORY_ITEMS = 10
    val entries = mutableStateListOf<BarcodeReadEntry>()
    var activeResult: BarcodeReadEntry? by mutableStateOf(null)

    fun recordRead(
        format: BarcodeFormat,
        content: String,
        source: BarcodeScanSource
    ): BarcodeReadEntry {
        val timeText = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val entry = BarcodeReadEntry(
            formatNameAr = formatBarcodeTypeAr(format),
            rawFormatName = format.name,
            content = content,
            timestampText = timeText,
            source = source
        )
        activeResult = entry
        // Avoid duplicating identical consecutive entry at index 0
        val existingIndex = entries.indexOfFirst {
            it.content == entry.content && it.rawFormatName == entry.rawFormatName
        }
        if (existingIndex >= 0) {
            entries.removeAt(existingIndex)
        }
        entries.add(0, entry)
        while (entries.size > MAX_HISTORY_ITEMS) {
            entries.removeAt(entries.lastIndex)
        }
        return entry
    }

    fun clearHistory() {
        entries.clear()
    }
}

internal fun formatBarcodeTypeAr(format: BarcodeFormat): String {
    return when (format) {
        BarcodeFormat.QR_CODE -> "QR Code"
        BarcodeFormat.CODE_128 -> "Code 128"
        BarcodeFormat.EAN_13 -> "EAN-13"
        BarcodeFormat.CODE_39 -> "Code 39"
        BarcodeFormat.EAN_8 -> "EAN-8"
        BarcodeFormat.UPC_A -> "UPC-A"
        BarcodeFormat.UPC_E -> "UPC-E"
        BarcodeFormat.CODE_93 -> "Code 93"
        BarcodeFormat.CODABAR -> "Codabar"
        BarcodeFormat.ITF -> "ITF"
        BarcodeFormat.PDF_417 -> "PDF-417"
        BarcodeFormat.DATA_MATRIX -> "Data Matrix"
        BarcodeFormat.AZTEC -> "Aztec"
        else -> format.name.replace('_', ' ')
    }
}

internal fun extractValidOpenableUrl(text: String): Uri? {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed.contains('\n') || trimmed.contains(' ')) return null
    val lower = trimmed.lowercase(Locale.US)
    if (lower.startsWith("http://") || lower.startsWith("https://")) {
        return runCatching {
            val uri = Uri.parse(trimmed)
            if (!uri.host.isNullOrBlank()) uri else null
        }.getOrNull()
    }
    if (Patterns.WEB_URL.matcher(trimmed).matches()) {
        return runCatching {
            val normalized = "https://$trimmed"
            val uri = Uri.parse(normalized)
            if (!uri.host.isNullOrBlank()) uri else null
        }.getOrNull()
    }
    return null
}

internal fun triggerScanSuccessFeedback(context: Context) {
    // 1. Subtle vibration
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator?.vibrate(
                VibrationEffect.createOneShot(65L, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        } else {
            @Suppress("DEPRECATION")
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(
                    VibrationEffect.createOneShot(65L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(65L)
            }
        }
    }
    // 2. Short subtle beep tone
    runCatching {
        val toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 55)
        toneGen.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
    }
}

@Composable
internal fun BarcodeReaderToolScreen(
    tool: FileToolItem,
    palette: FileToolsPalette,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    BackHandler(onBack = onNavigateBack)

    val deviceHasCamera = remember(context) {
        runCatching {
            val pm = context.packageManager
            pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) ||
                pm.hasSystemFeature(PackageManager.FEATURE_CAMERA) ||
                pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)
        }.getOrDefault(false)
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionRequestedAtLeastOnce by rememberSaveable(tool.id) {
        mutableStateOf(false)
    }
    var isCameraPaused by rememberSaveable(tool.id) {
        mutableStateOf(false)
    }
    var isLifecycleResumed by remember {
        mutableStateOf(true)
    }
    var cameraErrorText by rememberSaveable(tool.id) {
        mutableStateOf<String?>(null)
    }
    var imageScanErrorText by rememberSaveable(tool.id) {
        mutableStateOf<String?>(null)
    }
    var isDecodingImage by remember {
        mutableStateOf(false)
    }

    var savedImageUriStrings by rememberSaveable(tool.id) {
        mutableStateOf(FileToolsSelectionStore.getUriStrings(tool.id))
    }
    var selectedImageName by rememberSaveable(tool.id) {
        mutableStateOf<String?>(null)
    }
    var lastDecodedUriString by rememberSaveable(tool.id) {
        mutableStateOf<String?>(null)
    }

    val currentResult = BarcodeReaderSessionHistory.activeResult
    val recentEntries = BarcodeReaderSessionHistory.entries

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        permissionRequestedAtLeastOnce = true
        hasCameraPermission = isGranted
        if (isGranted) {
            cameraErrorText = null
            isCameraPaused = false
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isLifecycleResumed = true
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                    hasCameraPermission = granted
                    if (granted) {
                        cameraErrorText = null
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isLifecycleResumed = false
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // المسح هو الغرض من الشاشة: نطلب إذن الكاميرا أول ما تُفتح بدل ما نستنى ضغطة.
    LaunchedEffect(deviceHasCamera, hasCameraPermission) {
        if (deviceHasCamera && !hasCameraPermission && !permissionRequestedAtLeastOnce) {
            permissionRequestedAtLeastOnce = true
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun decodeImageFromUri(uri: Uri, triggeredByUserPick: Boolean) {
        coroutineScope.launch {
            isDecodingImage = true
            imageScanErrorText = null
            val meta = withContext(Dispatchers.IO) {
                runCatching { resolveUriMetadata(context, uri) }.getOrNull()
            }
            selectedImageName = meta?.first ?: "صورة مختارة"

            val decodeOutcome = withContext(Dispatchers.IO) {
                decodeBarcodeFromImageUri(context, uri)
            }
            isDecodingImage = false

            decodeOutcome.result.onSuccess { zxingResult ->
                val text = zxingResult.text?.trim().orEmpty()
                if (text.isEmpty()) {
                    imageScanErrorText = "لم يتم العثور على أي باركود أو رمز QR واضح في الصورة المختارة."
                } else {
                    imageScanErrorText = null
                    BarcodeReaderSessionHistory.recordRead(
                        format = zxingResult.barcodeFormat,
                        content = text,
                        source = BarcodeScanSource.IMAGE
                    )
                    isCameraPaused = true
                    if (triggeredByUserPick) {
                        triggerScanSuccessFeedback(context)
                    }
                }
            }.onFailure { err ->
                imageScanErrorText = err.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "لم يتم العثور على أي باركود في الصورة المختارة."
            }
        }
    }

    LaunchedEffect(savedImageUriStrings) {
        val currentStore = FileToolsSelectionStore.getUriStrings(tool.id)
        if (currentStore != savedImageUriStrings && currentStore.isNotEmpty()) {
            savedImageUriStrings = currentStore
        }
        val firstUriStr = savedImageUriStrings.firstOrNull()
        if (firstUriStr != null && firstUriStr != lastDecodedUriString) {
            lastDecodedUriString = firstUriStr
            decodeImageFromUri(Uri.parse(firstUriStr), triggeredByUserPick = true)
        }
    }

    val launchImagePicker = rememberSingleImagePickerWithFallback { pickedUri ->
        val updated = FileToolsSelectionStore.replaceSingleUri(context, tool.id, pickedUri)
        savedImageUriStrings = updated
        lastDecodedUriString = pickedUri.toString()
        decodeImageFromUri(pickedUri, triggeredByUserPick = true)
    }

    val isScanningActive = hasCameraPermission && !isCameraPaused && isLifecycleResumed

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.screenBackground)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("barcode_reader_screen"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1) العنوان: نفس كارت الماسح الضوئي الغامق والعنوان الذهبي الكبير
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF141E30),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("barcode_reader_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Color.White
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "المسح الضوئي",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp,
                            color = Color(0xFFF5B041),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "QR • Code 128 • EAN-13 • Code 39",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "${recentEntries.size} قراءة",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // 2) زرارين: تصوير / اختيار صور
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        if (!hasCameraPermission) {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        } else {
                            isCameraPaused = false
                            cameraErrorText = null
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF2C6CD4),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("barcode_reader_capture_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoCamera,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "تصوير",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
                OutlinedButton(
                    onClick = { launchImagePicker() },
                    enabled = !isDecodingImage,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.5.dp, Color(0xFFCBD5E1)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF1851A5)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("barcode_reader_pick_image_button")
                ) {
                    if (isDecodingImage) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF1851A5)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "اختيار صور",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }

            // 3) الكاميرا المباشرة أو بطاقة طلب الإذن
            if (hasCameraPermission) {
                CameraXBarcodeScannerBox(
                    isScanningActive = isScanningActive,
                    isPausedByUser = isCameraPaused,
                    palette = palette,
                    onTogglePauseResume = {
                        isCameraPaused = !isCameraPaused
                        if (!isCameraPaused) {
                            cameraErrorText = null
                        }
                    },
                    onCameraError = { errMessage ->
                        cameraErrorText = errMessage
                    },
                    onBarcodeDetected = { zxingResult ->
                        val text = zxingResult.text?.trim().orEmpty()
                        if (text.isNotEmpty() && !isCameraPaused) {
                            isCameraPaused = true
                            imageScanErrorText = null
                            BarcodeReaderSessionHistory.recordRead(
                                format = zxingResult.barcodeFormat,
                                content = text,
                                source = BarcodeScanSource.CAMERA
                            )
                            triggerScanSuccessFeedback(context)
                        }
                    }
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF0B1220),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(330.dp)
                        .testTag("barcode_reader_permission_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "الكاميرا محتاجة إذن",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color.White
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "افتح الإذن وابدأ المسح، أو اقرا الباركود من صورة.",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.75f),
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                if (permissionRequestedAtLeastOnce) {
                                    openAppPermissionSettings(context)
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF2C6CD4),
                                contentColor = Color.White
                            )
                        ) {
                            Text(
                                text = "السماح بالكاميرا",
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            if (cameraErrorText != null) {
                Text(
                    text = cameraErrorText.orEmpty(),
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 12.sp,
                    color = Color(0xFFB91C1C),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (imageScanErrorText != null) {
                Text(
                    text = imageScanErrorText.orEmpty(),
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 12.sp,
                    color = Color(0xFFB91C1C),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 4) نتيجة القراءة
            if (currentResult != null) {
                BarcodeScanResultCard(
                    entry = currentResult,
                    onCopy = { textToCopy -> copyTextToClipboard(context, textToCopy) },
                    onOpenUrl = { urlUri -> openBarcodeLinkSafely(context, urlUri) }
                )
            }
        }
    }
}

@Composable
private fun BarcodeScanResultCard(
    entry: BarcodeReadEntry,
    onCopy: (String) -> Unit,
    onOpenUrl: (Uri) -> Unit
) {
    val isLink = remember(entry.content) {
        runCatching { Patterns.WEB_URL.matcher(entry.content).matches() }.getOrDefault(false)
    }
    Surface(
        shape = RoundedCornerShape(23.dp),
        color = Color.White,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("barcode_reader_result_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text(
                text = "نتيجة القراءة",
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color(0xFF0F172A)
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFF1F5F9),
                modifier = Modifier.fillMaxWidth()
            ) {
                SelectionContainer {
                    Text(
                        text = entry.content,
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 13.sp,
                        color = Color(0xFF0F172A),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(11.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onCopy(entry.content) },
                    shape = RoundedCornerShape(13.dp),
                    border = BorderStroke(1.5.dp, Color(0xFFCBD5E1)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF1851A5)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .testTag("barcode_reader_copy_button")
                ) {
                    Text(
                        text = "نسخ",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                OutlinedButton(
                    onClick = { onOpenUrl(Uri.parse(entry.content)) },
                    enabled = isLink,
                    shape = RoundedCornerShape(13.dp),
                    border = BorderStroke(1.5.dp, Color(0xFFCBD5E1)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF1851A5)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .testTag("barcode_reader_open_link_button")
                ) {
                    Text(
                        text = "فتح الرابط",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}
@Composable
private fun BarcodeResultCard(
    entry: BarcodeReadEntry,
    palette: FileToolsPalette,
    onCopy: (String) -> Unit,
    onOpenUrl: (Uri) -> Unit,
    onNewScan: () -> Unit
) {
    val openableUri = remember(entry.content) {
        extractValidOpenableUrl(entry.content)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.cardSurface,
        border = BorderStroke(1.5.dp, palette.primaryBlue),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("barcode_reader_result_card")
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFECFDF3)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF027A48),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "نتيجة قراءة الباركود",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "${entry.source.labelAr} • ${entry.timestampText}",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 11.sp,
                            color = palette.textSecondary
                        )
                    }
                }

                // Barcode format badge
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = palette.primaryBlue.copy(alpha = 0.10f)
                ) {
                    Text(
                        text = entry.formatNameAr,
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = palette.primaryBlue,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            // Full selectable content container
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.chipSurface,
                border = BorderStroke(1.dp, palette.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                SelectionContainer {
                    Text(
                        text = entry.content,
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = palette.textPrimary,
                        lineHeight = 22.sp,
                        style = LocalTextStyle.current.copy(
                            textDirection = TextDirection.ContentOrRtl
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                            .testTag("barcode_reader_result_content")
                    )
                }
            }

            // Action Buttons: Copy, Open Link (if valid URL), New Read
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onCopy(entry.content) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primaryBlue,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("barcode_reader_copy_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "نسخ",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }

                if (openableUri != null) {
                    Button(
                        onClick = { onOpenUrl(openableUri) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF027A48),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("barcode_reader_open_url_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "فتح الرابط",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onNewScan,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.primaryBlue.copy(alpha = 0.45f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = palette.primaryBlue
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("barcode_reader_new_scan_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "قراءة جديدة",
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun ImageScanFeedbackCard(
    previewBitmap: Bitmap?,
    imageName: String?,
    errorText: String?,
    palette: FileToolsPalette,
    onPickAnotherImage: () -> Unit,
    onDismissError: () -> Unit
) {
    val isError = errorText != null
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isError) Color(0xFFFEF3F2) else palette.cardSurface,
        border = BorderStroke(
            1.dp,
            if (isError) Color(0xFFFECDCA) else palette.borderSubtle
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (previewBitmap != null) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = imageName ?: "صورة الباركود",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.chipSurface)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFFEE4E2)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = Color(0xFFB42318),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (!imageName.isNullOrBlank()) {
                        Text(
                            text = imageName,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = if (isError) Color(0xFF912018) else palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = errorText ?: "تم فحص الصورة المختارة بنجاح.",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        color = if (isError) Color(0xFFB42318) else palette.textSecondary,
                        lineHeight = 18.sp
                    )
                }

                IconButton(
                    onClick = onDismissError,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "إغلاق",
                        tint = if (isError) Color(0xFFB42318) else palette.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (isError) {
                OutlinedButton(
                    onClick = onPickAnotherImage,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFFFDA29B)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color(0xFFB42318)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AddPhotoAlternate,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "اختيار صورة أخرى",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraScannerSectionCard(
    deviceHasCamera: Boolean,
    hasCameraPermission: Boolean,
    permissionRequestedAtLeastOnce: Boolean,
    isCameraActive: Boolean,
    isCameraPausedByUser: Boolean,
    cameraErrorText: String?,
    palette: FileToolsPalette,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onPickImageFallback: () -> Unit,
    onTogglePauseResume: () -> Unit,
    onCameraError: (String?) -> Unit,
    onBarcodeDetected: (Result) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.cardSurface,
        border = BorderStroke(1.dp, palette.borderSubtle),
        modifier = Modifier.fillMaxWidth()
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoCamera,
                        contentDescription = null,
                        tint = palette.primaryBlue,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "المسح المباشر بالكاميرا",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = palette.textPrimary
                    )
                }

                if (deviceHasCamera && hasCameraPermission && cameraErrorText == null) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isCameraPausedByUser) palette.chipSurface else Color(0xFFECFDF3)
                    ) {
                        Text(
                            text = if (isCameraPausedByUser) "متوقف مؤقتًا" else "الكاميرا نشطة",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = if (isCameraPausedByUser) palette.textSecondary else Color(0xFF027A48),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            when {
                // Case 1: Device has no camera hardware at all
                !deviceHasCamera -> {
                    CameraUnavailableNoticeBox(
                        titleAr = "لا تتوفر كاميرا على هذا الجهاز",
                        descriptionAr = "لم يتم اكتشاف كاميرا متاحة على جهازك. يمكنك قراءة جميع أنواع الباركود ورموز QR مباشرة عبر اختيار صورة من المعرض.",
                        palette = palette,
                        onPickImageFallback = onPickImageFallback
                    )
                }

                // Case 2: Camera permission not granted yet (pre-request explanation OR denied state)
                !hasCameraPermission -> {
                    CameraPermissionExplanationCard(
                        wasDenied = permissionRequestedAtLeastOnce,
                        palette = palette,
                        onRequestPermission = onRequestPermission,
                        onOpenAppSettings = onOpenAppSettings,
                        onPickImageFallback = onPickImageFallback
                    )
                }

                // Case 3: Camera permission granted — show live CameraX Preview + ImageAnalysis
                else -> {
                    if (cameraErrorText != null) {
                        CameraUnavailableNoticeBox(
                            titleAr = "الكاميرا مشغولة أو غير متاحة حاليًا",
                            descriptionAr = cameraErrorText,
                            palette = palette,
                            onPickImageFallback = onPickImageFallback,
                            onRetryCamera = {
                                onCameraError(null)
                            }
                        )
                    } else {
                        CameraXBarcodeScannerBox(
                            isScanningActive = isCameraActive,
                            isPausedByUser = isCameraPausedByUser,
                            palette = palette,
                            onTogglePauseResume = onTogglePauseResume,
                            onCameraError = onCameraError,
                            onBarcodeDetected = onBarcodeDetected
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraPermissionExplanationCard(
    wasDenied: Boolean,
    palette: FileToolsPalette,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onPickImageFallback: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.chipSurface,
        border = BorderStroke(1.dp, palette.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(
                        if (wasDenied) Color(0xFFFEF3F2) else palette.primaryBlue.copy(alpha = 0.12f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (wasDenied) Icons.Default.NoPhotography else Icons.Default.CameraAlt,
                    contentDescription = null,
                    tint = if (wasDenied) Color(0xFFB42318) else palette.primaryBlue,
                    modifier = Modifier.size(26.dp)
                )
            }

            Text(
                text = if (wasDenied) {
                    "تم رفض إذن الكاميرا"
                } else {
                    "إذن الكاميرا مطلوب للمسح المباشر"
                },
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = palette.textPrimary,
                textAlign = TextAlign.Center
            )

            Text(
                text = if (wasDenied) {
                    "لا يمكن تشغيل المعاينة المباشرة بدون إذن الكاميرا. يمكنك إعادة طلب الإذن، أو تفعيله من إعدادات التطبيق، أو استخدام «قراءة من صورة» أعلاه بدون كاميرا."
                } else {
                    "يستخدم التطبيق الكاميرا محليًا على جهازك فقط لقراءة رموز الباركود وQR فور توجيه العدسة نحوها، دون حفظ أو إرسال أي صور."
                },
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )

            Button(
                onClick = onRequestPermission,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primaryBlue,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("barcode_reader_request_permission_button")
            ) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (wasDenied) "إعادة طلب إذن الكاميرا" else "السماح بإذن الكاميرا",
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }

            if (wasDenied) {
                OutlinedButton(
                    onClick = onOpenAppSettings,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.primaryBlue.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = palette.primaryBlue
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .testTag("barcode_reader_open_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "الانتقال إلى إعدادات التطبيق",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }

            TextButton(
                onClick = onPickImageFallback,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.ImageSearch,
                    contentDescription = null,
                    tint = palette.primaryBlue,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "أو قراءة الباركود من صورة محفوظة",
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = palette.primaryBlue
                )
            }
        }
    }
}

@Composable
private fun CameraUnavailableNoticeBox(
    titleAr: String,
    descriptionAr: String,
    palette: FileToolsPalette,
    onPickImageFallback: () -> Unit,
    onRetryCamera: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFFFEF3F2),
        border = BorderStroke(1.dp, Color(0xFFFECDCA)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.VideocamOff,
                contentDescription = null,
                tint = Color(0xFFB42318),
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = titleAr,
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = Color(0xFF912018),
                textAlign = TextAlign.Center
            )
            Text(
                text = descriptionAr,
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                color = Color(0xFFB42318),
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPickImageFallback,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primaryBlue,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ImageSearch,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "قراءة من صورة",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }

                if (onRetryCamera != null) {
                    OutlinedButton(
                        onClick = onRetryCamera,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFFFDA29B)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color(0xFFB42318)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "إعادة المحاولة",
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

@Composable
private fun CameraXBarcodeScannerBox(
    isScanningActive: Boolean,
    isPausedByUser: Boolean,
    palette: FileToolsPalette,
    onTogglePauseResume: () -> Unit,
    onCameraError: (String?) -> Unit,
    onBarcodeDetected: (Result) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val currentOnBarcodeDetected by rememberUpdatedState(onBarcodeDetected)
    val currentOnCameraError by rememberUpdatedState(onCameraError)
    val currentIsScanningActive by rememberUpdatedState(isScanningActive)

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var isTorchEnabled by rememberSaveable { mutableStateOf(false) }

    val analysisExecutor = remember {
        Executors.newSingleThreadExecutor()
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { analysisExecutor.shutdown() }
        }
    }

    val previewView = remember(context) {
        PreviewView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    DisposableEffect(lifecycleOwner, previewView, isScanningActive) {
        val cameraProviderFuture = runCatching {
            ProcessCameraProvider.getInstance(context)
        }.getOrNull()

        if (cameraProviderFuture == null) {
            currentOnCameraError(
                "تعذّر تهيئة خدمة الكاميرا على هذا الجهاز. يمكنك استخدام زر «قراءة من صورة» أعلاه."
            )
            return@DisposableEffect onDispose {}
        }

        val listener = Runnable {
            try {
                val cameraProvider = cameraProviderFuture.get()
                cameraProvider.unbindAll()

                if (!currentIsScanningActive) {
                    boundCamera = null
                    return@Runnable
                }

                val selector = when {
                    runCatching {
                        cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                    }.getOrDefault(false) -> CameraSelector.DEFAULT_BACK_CAMERA

                    runCatching {
                        cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                    }.getOrDefault(false) -> CameraSelector.DEFAULT_FRONT_CAMERA

                    else -> {
                        currentOnCameraError(
                            "لا توجد عدسة كاميرا متاحة حاليًا. استخدم «قراءة من صورة» لقراءة الباركود من المعرض."
                        )
                        return@Runnable
                    }
                }

                val preview = Preview.Builder()
                    .build()
                    .also { it.setSurfaceProvider(previewView.surfaceProvider) }

                val isProcessingFrame = AtomicBoolean(false)
                val reader = createConfiguredMultiFormatReader()

                @Suppress("DEPRECATION")
                val imageAnalysis = ImageAnalysis.Builder()
                    .setTargetResolution(Size(1280, 720))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    if (!currentIsScanningActive || !isProcessingFrame.compareAndSet(false, true)) {
                        imageProxy.close()
                        return@setAnalyzer
                    }
                    try {
                        val decoded = decodeBarcodeFromImageProxy(imageProxy, reader)
                        if (decoded != null && !decoded.text.isNullOrBlank()) {
                            previewView.post {
                                if (currentIsScanningActive) {
                                    currentOnBarcodeDetected(decoded)
                                }
                            }
                        }
                    } catch (_: Throwable) {
                        // Ignore per-frame decode errors safely
                    } finally {
                        imageProxy.close()
                        isProcessingFrame.set(false)
                    }
                }

                val camera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    imageAnalysis
                )
                boundCamera = camera
                val flashSupported = runCatching { camera.cameraInfo.hasFlashUnit() }.getOrDefault(false)
                hasFlashUnit = flashSupported
                if (flashSupported && isTorchEnabled) {
                    runCatching { camera.cameraControl.enableTorch(true) }
                } else {
                    isTorchEnabled = false
                }
            } catch (_: Throwable) {
                currentOnCameraError(
                    "الكاميرا مشغولة أو غير متاحة حاليًا. يمكنك استخدام زر «قراءة من صورة» لقراءة الباركود من المعرض."
                )
            }
        }

        cameraProviderFuture.addListener(
            listener,
            ContextCompat.getMainExecutor(context)
        )

        onDispose {
            runCatching {
                boundCamera?.cameraControl?.enableTorch(false)
                boundCamera = null
                cameraProviderFuture.get()?.unbindAll()
            }
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(330.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF0F172A))
                .testTag("barcode_reader_camera_preview_box"),
            contentAlignment = Alignment.Center
        ) {
            if (isScanningActive) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Paused overlay inside camera viewport
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PauseCircleOutline,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "تم إيقاف المعاينة مؤقتًا",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "اضغط «استئناف الكاميرا» أو «قراءة جديدة» لمتابعة المسح المباشر",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.75f),
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Square Guidance Frame Overlay
            Canvas(
                modifier = Modifier.fillMaxSize()
            ) {
                val boxSide = (size.minDimension * 0.66f).coerceIn(140.dp.toPx(), 230.dp.toPx())
                val left = (size.width - boxSide) / 2f
                val top = (size.height - boxSide) / 2f
                val right = left + boxSide
                val bottom = top + boxSide
                val cornerLen = 26.dp.toPx()
                val strokeW = 3.5.dp.toPx()
                val cornerRadius = 12.dp.toPx()

                // Subtle rounded target border
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.35f),
                    topLeft = Offset(left, top),
                    size = androidx.compose.ui.geometry.Size(boxSide, boxSide),
                    cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                    style = Stroke(width = 1.5.dp.toPx())
                )

                val bracketColor = if (isScanningActive) Color(0xFFF5B041) else Color.White.copy(alpha = 0.55f)
                val cornersPath = Path().apply {
                    // Top-left corner
                    moveTo(left, top + cornerLen)
                    lineTo(left, top)
                    lineTo(left + cornerLen, top)

                    // Top-right corner
                    moveTo(right - cornerLen, top)
                    lineTo(right, top)
                    lineTo(right, top + cornerLen)

                    // Bottom-right corner
                    moveTo(right, bottom - cornerLen)
                    lineTo(right, bottom)
                    lineTo(right - cornerLen, bottom)

                    // Bottom-left corner
                    moveTo(left + cornerLen, bottom)
                    lineTo(left, bottom)
                    lineTo(left, bottom - cornerLen)
                }

                drawPath(
                    path = cornersPath,
                    color = bracketColor,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )

                // Center horizontal guide line when active
                if (isScanningActive) {
                    val midY = (top + bottom) / 2f
                    drawLine(
                        color = Color(0xFFF5B041).copy(alpha = 0.70f),
                        start = Offset(left + 14.dp.toPx(), midY),
                        end = Offset(right - 14.dp.toPx(), midY),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // Bottom hint banner inside preview
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.Black.copy(alpha = 0.60f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
            ) {
                Text(
                    text = if (isScanningActive) {
                        "وجّه الكاميرا نحو الباركود أو رمز QR"
                    } else {
                        "المعاينة متوقفة"
                    },
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }

        // Camera Control Row: Pause/Resume + Flashlight (when supported)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onTogglePauseResume,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.borderSubtle),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = palette.textPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 46.dp)
                    .testTag("barcode_reader_pause_resume_button")
            ) {
                Icon(
                    imageVector = if (isPausedByUser) Icons.Default.PlayArrow else Icons.Default.Pause,
                    contentDescription = null,
                    tint = palette.primaryBlue,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isPausedByUser) "استئناف الكاميرا" else "إيقاف المعاينة مؤقتًا",
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }

            if (hasFlashUnit) {
                OutlinedButton(
                    onClick = {
                        val camera = boundCamera ?: return@OutlinedButton
                        val nextState = !isTorchEnabled
                        runCatching {
                            camera.cameraControl.enableTorch(nextState)
                            isTorchEnabled = nextState
                        }
                    },
                    enabled = isScanningActive,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isTorchEnabled) palette.primaryBlue else palette.borderSubtle
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isTorchEnabled) {
                            palette.primaryBlue.copy(alpha = 0.10f)
                        } else {
                            Color.Transparent
                        },
                        contentColor = if (isTorchEnabled) palette.primaryBlue else palette.textPrimary
                    ),
                    modifier = Modifier
                        .heightIn(min = 46.dp)
                        .testTag("barcode_reader_flashlight_button")
                ) {
                    Icon(
                        imageVector = if (isTorchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                        contentDescription = "المصباح",
                        tint = if (isTorchEnabled) palette.primaryBlue else palette.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isTorchEnabled) "إيقاف المصباح" else "المصباح",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun BarcodeRecentHistoryCard(
    entries: List<BarcodeReadEntry>,
    activeEntryId: String?,
    palette: FileToolsPalette,
    onSelectEntry: (BarcodeReadEntry) -> Unit,
    onCopyEntry: (BarcodeReadEntry) -> Unit,
    onClearHistory: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.cardSurface,
        border = BorderStroke(1.dp, palette.borderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("barcode_reader_history_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = palette.primaryBlue,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "سجل آخر القراءات (${entries.size}/10)",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = palette.textPrimary
                    )
                }

                if (entries.isNotEmpty()) {
                    TextButton(
                        onClick = onClearHistory,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "مسح السجل",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = palette.textSecondary
                        )
                    }
                }
            }

            if (entries.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.chipSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "لا توجد قراءات مسجلة في هذه الجلسة بعد. عند قراءة أي باركود من الكاميرا أو من صورة سيظهر هنا.",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    entries.forEach { item ->
                        val isSelected = item.id == activeEntryId
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) {
                                palette.primaryBlue.copy(alpha = 0.08f)
                            } else {
                                palette.chipSurface
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) palette.primaryBlue else palette.borderSubtle
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectEntry(item) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = palette.primaryBlue.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = item.formatNameAr,
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = palette.primaryBlue,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = item.content,
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = LocalTextStyle.current.copy(
                                            textDirection = TextDirection.ContentOrRtl
                                        )
                                    )
                                    Text(
                                        text = "${item.source.labelAr} • ${item.timestampText}",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 11.sp,
                                        color = palette.textSecondary
                                    )
                                }

                                IconButton(
                                    onClick = { onCopyEntry(item) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "نسخ",
                                        tint = palette.primaryBlue,
                                        modifier = Modifier.size(17.dp)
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

private fun copyTextToClipboard(context: Context, text: String) {
    runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("محتوى الباركود", text))
        Toast.makeText(context, "تم نسخ محتوى الباركود", Toast.LENGTH_SHORT).show()
    }
}

private fun openBarcodeLinkSafely(context: Context, uri: Uri) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Throwable) {
        Toast.makeText(
            context,
            "تعذّر فتح الرابط على الجهاز",
            Toast.LENGTH_SHORT
        ).show()
    }
}

private fun openAppPermissionSettings(context: Context) {
    try {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Throwable) {
        Toast.makeText(
            context,
            "تعذّر فتح إعدادات التطبيق",
            Toast.LENGTH_SHORT
        ).show()
    }
}

/**
 * Configures ZXing MultiFormatReader to decode QR Code, Code 128, EAN-13, Code 39,
 * and all other standard 1D/2D barcode formats supported by ZXing.
 */
internal fun createConfiguredMultiFormatReader(): MultiFormatReader {
    val hints = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
        put(DecodeHintType.TRY_HARDER, true)
        put(DecodeHintType.CHARACTER_SET, "UTF-8")
        put(
            DecodeHintType.POSSIBLE_FORMATS,
            listOf(
                BarcodeFormat.QR_CODE,
                BarcodeFormat.CODE_128,
                BarcodeFormat.EAN_13,
                BarcodeFormat.CODE_39,
                BarcodeFormat.EAN_8,
                BarcodeFormat.UPC_A,
                BarcodeFormat.UPC_E,
                BarcodeFormat.CODE_93,
                BarcodeFormat.CODABAR,
                BarcodeFormat.ITF,
                BarcodeFormat.PDF_417,
                BarcodeFormat.DATA_MATRIX,
                BarcodeFormat.AZTEC
            )
        )
    }
    return MultiFormatReader().apply {
        setHints(hints)
    }
}

/**
 * Decodes a barcode from a CameraX YUV_420_888 ImageProxy.
 * Handles rowStride padding, portrait 90° rotation, and inverted contrast.
 */
internal fun decodeBarcodeFromImageProxy(
    imageProxy: ImageProxy,
    reader: MultiFormatReader
): Result? {
    val plane = imageProxy.planes.firstOrNull() ?: return null
    val width = imageProxy.width
    val height = imageProxy.height
    if (width <= 0 || height <= 0) return null

    val buffer = plane.buffer
    buffer.rewind()
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride

    val yBytes = ByteArray(width * height)
    if (pixelStride == 1 && rowStride == width) {
        if (buffer.remaining() < yBytes.size) return null
        buffer.get(yBytes, 0, yBytes.size)
    } else {
        val rowData = ByteArray(rowStride)
        var destOffset = 0
        for (row in 0 until height) {
            val bytesToRead = if (row == height - 1) {
                minOf(rowStride, buffer.remaining())
            } else {
                rowStride
            }
            if (buffer.remaining() < bytesToRead) break
            buffer.get(rowData, 0, bytesToRead)
            if (pixelStride == 1) {
                System.arraycopy(rowData, 0, yBytes, destOffset, width)
                destOffset += width
            } else {
                for (col in 0 until width) {
                    val srcIdx = col * pixelStride
                    yBytes[destOffset++] = if (srcIdx < bytesToRead) rowData[srcIdx] else 0
                }
            }
        }
    }

    return decodeBarcodeFromYPlane(yBytes, width, height, reader)
}

/**
 * يفك الباركود من طبقة الإضاءة Y لإطار الكاميرا كما هو، ثم بعد تدويره ٩٠ درجة،
 * لأن حساس الكاميرا يسلّم إطارات أفقية في الوضع الرأسي وأكواد 1D محتاجة الاتجاه الصحيح.
 */
internal fun decodeBarcodeFromYPlane(
    yBytes: ByteArray,
    width: Int,
    height: Int,
    reader: MultiFormatReader
): Result? {
    if (width <= 0 || height <= 0 || yBytes.size < width * height) return null

    // 1. Try direct orientation
    val directSource = PlanarYUVLuminanceSource(
        yBytes,
        width,
        height,
        0,
        0,
        width,
        height,
        false
    )
    decodeLuminanceSourceWithFallbacks(directSource, reader)?.let { return it }

    // 2. Try 90-degree rotated orientation (critical for 1D linear barcodes like EAN-13 / Code 128 in portrait)
    val rotatedBytes = ByteArray(width * height)
    for (y in 0 until height) {
        val rowOffset = y * width
        for (x in 0 until width) {
            rotatedBytes[x * height + (height - y - 1)] = yBytes[rowOffset + x]
        }
    }
    val rotatedSource = PlanarYUVLuminanceSource(
        rotatedBytes,
        height,
        width,
        0,
        0,
        height,
        width,
        false
    )
    return decodeLuminanceSourceWithFallbacks(rotatedSource, reader)
}

internal data class ImageBarcodeDecodeOutcome(
    val previewBitmap: Bitmap?,
    val result: kotlin.Result<Result>
)

/**
 * Decodes a barcode from an image Uri selected via the document picker or photo picker.
 * Respects EXIF orientation, strips optional bottom caption areas (such as QR PNGs exported by
 * منشئ الباركود), normalizes dark module contrast, and tries multiple scales/rotations/binarizers.
 */
internal fun decodeBarcodeFromImageUri(
    context: Context,
    uri: Uri
): ImageBarcodeDecodeOutcome {
    val rawBitmap: Bitmap? = runCatching {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        if (rawBytes != null && rawBytes.isNotEmpty()) {
            val boundsOpts = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
            val rawW = boundsOpts.outWidth
            val rawH = boundsOpts.outHeight
            if (rawW > 0 && rawH > 0) {
                val maxDecodeDim = 1600
                var sampleSize = 1
                while ((rawW / sampleSize) > maxDecodeDim * 2 || (rawH / sampleSize) > maxDecodeDim * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            } else {
                null
            }
        } else {
            null
        }
    }.getOrNull() ?: runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, opts)
        }
    }.getOrNull()

    if (rawBitmap == null || rawBitmap.width <= 0 || rawBitmap.height <= 0) {
        return ImageBarcodeDecodeOutcome(
            previewBitmap = null,
            result = kotlin.Result.failure(
                IllegalArgumentException("لم نتمكن من قراءة الباركود: تعذّر فتح الصورة المختارة.")
            )
        )
    }

    val swBitmap = if (rawBitmap.config != Bitmap.Config.ARGB_8888) {
        runCatching { rawBitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrDefault(rawBitmap)
    } else {
        rawBitmap
    }

    // Apply EXIF rotation using existing helper from ImagesToPdfTool.kt
    val exifMatrix = readExifOrientationMatrix(context, uri)
    val orientedBitmap = if (!exifMatrix.isIdentity) {
        runCatching {
            Bitmap.createBitmap(
                swBitmap,
                0,
                0,
                swBitmap.width,
                swBitmap.height,
                exifMatrix,
                true
            )
        }.getOrDefault(swBitmap)
    } else {
        swBitmap
    }

    // Create a compact thumbnail for UI feedback card
    val previewThumbnail = runCatching {
        val maxThumb = 240
        val scale = minOf(
            1f,
            maxThumb.toFloat() / maxOf(orientedBitmap.width, orientedBitmap.height).toFloat()
        )
        val thumbW = (orientedBitmap.width * scale).toInt().coerceAtLeast(1)
        val thumbH = (orientedBitmap.height * scale).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(orientedBitmap, thumbW, thumbH, true)
    }.getOrDefault(orientedBitmap)

    val reader = createConfiguredMultiFormatReader()
    val pureReader = MultiFormatReader().apply {
        setHints(
            EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
                put(
                    DecodeHintType.POSSIBLE_FORMATS,
                    listOf(
                        BarcodeFormat.QR_CODE,
                        BarcodeFormat.CODE_128,
                        BarcodeFormat.EAN_13,
                        BarcodeFormat.EAN_8,
                        BarcodeFormat.UPC_A,
                        BarcodeFormat.UPC_E,
                        BarcodeFormat.CODE_39,
                        BarcodeFormat.CODE_93,
                        BarcodeFormat.ITF,
                        BarcodeFormat.CODABAR,
                        BarcodeFormat.DATA_MATRIX,
                        BarcodeFormat.PDF_417,
                        BarcodeFormat.AZTEC
                    )
                )
                put(DecodeHintType.TRY_HARDER, true)
                put(DecodeHintType.PURE_BARCODE, true)
                put(DecodeHintType.CHARACTER_SET, "UTF-8")
            }
        )
    }

    // Build candidate bitmaps to test:
    // 1) Original oriented bitmap
    // 2) Top-square and top-88% crops (excludes bottom caption drawn by منشئ الباركود)
    // 3) Downscaled versions (600px, 360px, 240px) so large QR modules fit inside 8x8 HybridBinarizer blocks
    // 4) White-padded version (ensures quiet zone around tight barcodes)
    // 5) Center 75% crop
    val candidates = mutableListOf<Bitmap>()
    candidates.add(orientedBitmap)

    val ow = orientedBitmap.width
    val oh = orientedBitmap.height
    if (oh > ow && ow >= 80) {
        // Portrait image (like QR code with text caption below it): add top square and top 88% crop
        runCatching {
            Bitmap.createBitmap(orientedBitmap, 0, 0, ow, ow)
        }.getOrNull()?.let { candidates.add(it) }

        val top88H = (oh * 0.88f).toInt().coerceIn(60, oh)
        if (top88H < oh) {
            runCatching {
                Bitmap.createBitmap(orientedBitmap, 0, 0, ow, top88H)
            }.getOrNull()?.let { candidates.add(it) }
        }
    } else if (ow >= 80 && oh >= 80) {
        // Landscape or square image with caption at bottom: add top 85% crop
        val top85H = (oh * 0.85f).toInt().coerceIn(60, oh)
        if (top85H < oh) {
            runCatching {
                Bitmap.createBitmap(orientedBitmap, 0, 0, ow, top85H)
            }.getOrNull()?.let { candidates.add(it) }
        }
    }

    // Add downscaled versions (480px and 280px) of primary candidates
    val baseSnapshot = candidates.toList()
    for (baseBmp in baseSnapshot) {
        for (targetMax in intArrayOf(640, 380, 240)) {
            val maxSide = maxOf(baseBmp.width, baseBmp.height)
            if (maxSide > targetMax * 1.15f) {
                val scale = targetMax.toFloat() / maxSide.toFloat()
                val sw = (baseBmp.width * scale).toInt().coerceAtLeast(32)
                val sh = (baseBmp.height * scale).toInt().coerceAtLeast(32)
                runCatching {
                    Bitmap.createScaledBitmap(baseBmp, sw, sh, true)
                }.getOrNull()?.let { candidates.add(it) }
            }
        }
    }

    // Add white-padded version of the top-most candidate
    for (baseBmp in baseSnapshot.take(2)) {
        runCatching {
            val pad = (minOf(baseBmp.width, baseBmp.height) * 0.10f).toInt().coerceIn(16, 64)
            val padded = Bitmap.createBitmap(
                baseBmp.width + pad * 2,
                baseBmp.height + pad * 2,
                Bitmap.Config.ARGB_8888
            )
            val canvas = android.graphics.Canvas(padded)
            canvas.drawColor(android.graphics.Color.WHITE)
            canvas.drawBitmap(baseBmp, pad.toFloat(), pad.toFloat(), null)
            padded
        }.getOrNull()?.let { candidates.add(it) }
    }

    // Add center 75% crop for camera photos with background clutter
    if (ow >= 120 && oh >= 120) {
        val cropW = (ow * 0.75f).toInt().coerceAtLeast(60)
        val cropH = (oh * 0.75f).toInt().coerceAtLeast(60)
        val startX = (ow - cropW) / 2
        val startY = (oh - cropH) / 2
        runCatching {
            Bitmap.createBitmap(orientedBitmap, startX, startY, cropW, cropH)
        }.getOrNull()?.let { candidates.add(it) }
    }

    for (candidate in candidates) {
        decodeBarcodeFromBitmapAllAngles(candidate, reader, pureReader)?.let { decoded ->
            return ImageBarcodeDecodeOutcome(
                previewBitmap = previewThumbnail,
                result = kotlin.Result.success(decoded)
            )
        }
    }

    return ImageBarcodeDecodeOutcome(
        previewBitmap = previewThumbnail,
        result = kotlin.Result.failure(
            IllegalStateException("لم نتمكن من قراءة الباركود من الصورة المختارة. جرّب صورة أوضح أو أقرب للرمز.")
        )
    )
}

private fun decodeBarcodeFromBitmapAllAngles(
    bitmap: Bitmap,
    reader: MultiFormatReader,
    pureReader: MultiFormatReader? = null
): Result? {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return null

    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

    // Normalize near-dark pixels (like #101828 generated by منشئ الباركود) and composite transparent
    // pixels over white so ZXing's HybridBinarizer always sees crisp 0x000000 black on 0xFFFFFF white.
    val crispPixels = IntArray(w * h)
    for (i in pixels.indices) {
        val c = pixels[i]
        val a = (c ushr 24) and 0xFF
        val rRaw = (c ushr 16) and 0xFF
        val gRaw = (c ushr 8) and 0xFF
        val bRaw = c and 0xFF
        val r = if (a >= 250) rRaw else ((rRaw * a + 255 * (255 - a)) / 255)
        val g = if (a >= 250) gRaw else ((gRaw * a + 255 * (255 - a)) / 255)
        val b = if (a >= 250) bRaw else ((bRaw * a + 255 * (255 - a)) / 255)
        val lum = (r * 306 + g * 601 + b * 117) shr 10
        crispPixels[i] = when {
            lum <= 90 -> 0xFF000000.toInt()
            lum >= 200 -> 0xFFFFFFFF.toInt()
            else -> (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    // 1. Normal orientation (crisp normalized first, then raw)
    val crispSource = RGBLuminanceSource(w, h, crispPixels)
    decodeLuminanceSourceWithFallbacks(crispSource, reader, pureReader)?.let { return it }

    val normalSource = RGBLuminanceSource(w, h, pixels)
    decodeLuminanceSourceWithFallbacks(normalSource, reader, pureReader)?.let { return it }

    // 2. Rotated 90° clockwise (for vertical 1D barcodes in photos)
    val rotated90 = IntArray(w * h)
    for (y in 0 until h) {
        val rowOffset = y * w
        for (x in 0 until w) {
            rotated90[x * h + (h - y - 1)] = crispPixels[rowOffset + x]
        }
    }
    val rotated90Source = RGBLuminanceSource(h, w, rotated90)
    decodeLuminanceSourceWithFallbacks(rotated90Source, reader, pureReader)?.let { return it }

    // 3. Rotated 180° (for upside-down 1D barcodes)
    val rotated180 = IntArray(w * h)
    val total = w * h
    for (i in 0 until total) {
        rotated180[total - 1 - i] = crispPixels[i]
    }
    val rotated180Source = RGBLuminanceSource(w, h, rotated180)
    return decodeLuminanceSourceWithFallbacks(rotated180Source, reader, pureReader)
}

private fun decodeLuminanceSourceWithFallbacks(
    source: com.google.zxing.LuminanceSource,
    reader: MultiFormatReader,
    pureReader: MultiFormatReader? = null
): Result? {
    // 1. Standard HybridBinarizer
    runCatching {
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
    }.onSuccess { return it }
    reader.reset()

    // 2. GlobalHistogramBinarizer (often better for synthetic barcodes and unevenly lit 1D barcodes)
    runCatching {
        reader.decodeWithState(BinaryBitmap(GlobalHistogramBinarizer(source)))
    }.onSuccess { return it }
    reader.reset()

    // 3. Pure barcode reader (ideal for clean generated PNGs from منشئ الباركود)
    if (pureReader != null) {
        runCatching {
            pureReader.decodeWithState(BinaryBitmap(GlobalHistogramBinarizer(source)))
        }.onSuccess { return it }
        pureReader.reset()

        runCatching {
            pureReader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
        }.onSuccess { return it }
        pureReader.reset()
    }

    // 4. Inverted source (white barcode on dark background)
    runCatching {
        val inverted = source.invert()
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(inverted)))
    }.onSuccess { return it }
    reader.reset()

    return null
}
