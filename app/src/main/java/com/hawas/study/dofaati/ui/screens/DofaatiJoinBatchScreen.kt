package com.hawas.study.dofaati.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Size
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.example.studytools.files.createConfiguredMultiFormatReader
import com.example.studytools.files.decodeBarcodeFromYPlane
import com.example.ui.theme.ReadexProFontFamily
import com.hawas.study.dofaati.DofaatiViewModel
import com.hawas.study.dofaati.JoinByCodeResult
import com.hawas.study.dofaati.ui.theme.DofaatiColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * شاشة «ادخل دفعتك»: ٨ خانات للكود، لصق من الحافظة، ومسح الكود بالكاميرا.
 * الكود نفسه بيتعمل QR وباركود في شاشة الدفعة، وهنا بنقراه من الكاميرا أو من صورة.
 */
@Composable
fun DofaatiJoinBatchScreen(
    viewModel: DofaatiViewModel,
    onBack: () -> Unit,
    onJoined: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    val digits = code.filter { it.isDigit() }.take(8)

    // الكود بيتراجع على السيرفر، فالزر بيقفل لحد ما الرد يرجع.
    fun submit() {
        if (digits.length < 8) {
            message = "الكود ٨ أرقام. اكتبه كامل أو امسحه بالكاميرا."
            isError = true
            return
        }
        if (checking) return
        checking = true
        message = null
        scope.launch {
            val result = viewModel.joinBatchByCode(digits)
            checking = false
            when (result) {
                JoinByCodeResult.JOINED -> {
                    message = "تم الدخول على الدفعة."
                    isError = false
                    onJoined()
                }
                JoinByCodeResult.REQUEST_SENT -> {
                    message = "طلبك وصل للمشرف. استنى موافقته قبل ما تشوف المحتوى."
                    isError = false
                }
                JoinByCodeResult.ALREADY_IN_BATCH -> {
                    message = "أنت داخل الدفعة بالفعل."
                    isError = false
                    onJoined()
                }
                JoinByCodeResult.CODE_NOT_FOUND -> {
                    message = "مفيش دفعة بالكود ده. اتأكد من الأرقام أو جرّب تمسحه بالكاميرا."
                    isError = true
                }
                JoinByCodeResult.INVALID_CODE -> {
                    message = "الكود ٨ أرقام. اكتبه كامل أو امسحه بالكاميرا."
                    isError = true
                }
                JoinByCodeResult.NOT_SIGNED_IN -> {
                    message = "دخول الدفعة بالكود محتاج تسجيل دخول بحساب Google. سجّل دخولك وبعدين جرّب تاني."
                    isError = true
                }
                JoinByCodeResult.SERVER_ERROR -> {
                    message = "مش قادر أوصل للسيرفر دلوقتي. اتأكد من النت وجرّب تاني."
                    isError = true
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DofaatiColors.Background)
            .testTag("dofaati_join_screen")
    ) {
        // 1) الهيدر المتدرّج
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                .background(DofaatiColors.HeroGradient)
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 22.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Text(
                        text = "ادخل دفعتك",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        color = Color.White
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "اكتب كود الدفعة",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = Color.White
                        )
                        Text(
                            text = "خده من زميلك أو المشرف",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            tint = Color(0xFFFDE68A),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
        }

        // 2) كارت الكود
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color.White,
            shadowElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "كود الدفعة",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = DofaatiColors.NavyInk
                    )
                    Text(
                        text = "٨ أرقام",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = DofaatiColors.SlateMuted
                    )
                }

                Box {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        repeat(8) { index ->
                            val digit = digits.getOrNull(index)?.toString().orEmpty()
                            val focused = index == digits.length.coerceAtMost(7)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(58.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (digit.isNotEmpty()) DofaatiColors.RoyalBlueSoft else Color(0xFFF8FAFC))
                                    .then(
                                        if (focused) Modifier.background(Color(0xFFEFF6FF)) else Modifier
                                    )
                                    .testTag("join_code_box_${index + 1}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = digit,
                                    fontFamily = ReadexProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                    color = DofaatiColors.NavyInk
                                )
                            }
                        }
                    }
                    BasicTextField(
                        value = digits,
                        onValueChange = { raw ->
                            code = raw.filter { it.isDigit() }.take(8)
                            message = null
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.Transparent),
                        modifier = Modifier
                            .matchParentSize()
                            .focusRequester(focusRequester)
                            .testTag("join_code_field")
                    )
                }

                Surface(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        val clip = clipboard?.primaryClip
                        val text = if (clip != null && clip.itemCount > 0) {
                            clip.getItemAt(0).coerceToText(context).toString()
                        } else ""
                        val pasted = text.filter { it.isDigit() }.take(8)
                        if (pasted.isEmpty()) {
                            message = "مفيش أرقام في الحافظة."
                            isError = true
                        } else {
                            code = pasted
                            message = null
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF0F1F3D),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("join_paste_code")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "الصق الكود",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color.White
                        )
                    }
                }

                Surface(
                    onClick = { showScanner = true },
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    border = BorderStroke(1.5.dp, DofaatiColors.RoyalBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("join_scan_camera")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoCamera,
                            contentDescription = null,
                            tint = DofaatiColors.RoyalBlue,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "امسح الكود بالكاميرا",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = DofaatiColors.RoyalBlue
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = DofaatiColors.SlateMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "الكود ٨ أرقام، خده من زميلك أو من المشرف.",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = DofaatiColors.SlateMuted
                    )
                }

                val info = message
                if (info != null) {
                    Text(
                        text = info,
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.5.sp,
                        color = if (isError) DofaatiColors.RedAlert else DofaatiColors.EmeraldGreen,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("join_code_message")
                    )
                }

                Surface(
                    onClick = { submit() },
                    enabled = !checking,
                    shape = RoundedCornerShape(16.dp),
                    color = if (digits.length == 8 && !checking) DofaatiColors.RoyalBlue else Color(0xFF94A3B8),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("join_code_submit")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 15.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "ادخل الدفعة",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }

    if (showScanner) {
        CodeScanDialog(
            onDismiss = { showScanner = false },
            onCode = { scanned ->
                val scannedDigits = scanned.filter { it.isDigit() }.take(8)
                if (scannedDigits.length == 8) {
                    code = scannedDigits
                    showScanner = false
                    message = null
                    submit()
                }
            }
        )
    }
}

/**
 * كاميرا حقيقية تقرأ QR والباركود وتستخرج أول ٨ أرقام من الكود.
 */
@Composable
private fun CodeScanDialog(onDismiss: () -> Unit, onCode: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }
    val askPermissionLauncher = com.example.ui.components.permissionWithDisclosure(permissionLauncher, android.Manifest.permission.CAMERA)

    LaunchedEffect(Unit) {
        if (!hasPermission) askPermissionLauncher()
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = Color.Black) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp)
            ) {
                if (hasPermission) {
                    CameraPreviewBox(onCode = onCode)
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "الكاميرا محتاجة إذن",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = Color.White
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "من الإعدادات افتح إذن الكاميرا",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                }
                Text(
                    text = "وجّه الكاميرا نحو كود الدفعة",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                )
                Text(
                    text = "إلغاء",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .clickable { onDismiss() }
                )
            }
        }
    }
}

@Composable
private fun CameraPreviewBox(onCode: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnCode by rememberUpdatedState(onCode)
    val handled = remember { AtomicBoolean(false) }
    val executor = remember { Executors.newSingleThreadExecutor() }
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

    DisposableEffect(lifecycleOwner, previewView) {
        val providerFuture = runCatching { ProcessCameraProvider.getInstance(context) }.getOrNull()
        if (providerFuture == null) {
            return@DisposableEffect onDispose {}
        }
        val listener = Runnable {
            runCatching {
                val provider = providerFuture.get()
                provider.unbindAll()
                val selector = when {
                    provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                    else -> CameraSelector.DEFAULT_FRONT_CAMERA
                }
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val reader = createConfiguredMultiFormatReader()
                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(Size(1280, 720))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor) { image: ImageProxy ->
                    try {
                        if (handled.get()) {
                            image.close()
                            return@setAnalyzer
                        }
                        val decoded = decodeBarcodeFromYPlane(
                            yBytes = yPlaneOf(image),
                            width = image.width,
                            height = image.height,
                            reader = reader
                        )
                        val text = decoded?.text?.trim().orEmpty()
                        if (text.isNotEmpty() && handled.compareAndSet(false, true)) {
                            previewView.post { currentOnCode(text) }
                        }
                    } catch (_: Throwable) {
                    } finally {
                        image.close()
                    }
                }
                provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
            }
        }
        providerFuture.addListener(listener, ContextCompat.getMainExecutor(context))
        onDispose {
            runCatching { providerFuture.get()?.unbindAll() }
            runCatching { executor.shutdown() }
        }
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}

/** يستخرج طبقة الإضاءة Y من إطار الكاميرا. */
private fun yPlaneOf(image: ImageProxy): ByteArray {
    val plane = image.planes.first()
    val buffer = plane.buffer
    buffer.rewind()
    val width = image.width
    val height = image.height
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val out = ByteArray(width * height)
    if (pixelStride == 1 && rowStride == width) {
        buffer.get(out, 0, minOf(out.size, buffer.remaining()))
        return out
    }
    val row = ByteArray(rowStride)
    var offset = 0
    for (y in 0 until height) {
        val toRead = minOf(rowStride, buffer.remaining())
        if (toRead <= 0) break
        buffer.get(row, 0, toRead)
        if (pixelStride == 1) {
            System.arraycopy(row, 0, out, offset, minOf(width, toRead))
            offset += width
        } else {
            for (x in 0 until width) {
                val src = x * pixelStride
                out[offset++] = if (src < toRead) row[src] else 0
            }
        }
    }
    return out
}
