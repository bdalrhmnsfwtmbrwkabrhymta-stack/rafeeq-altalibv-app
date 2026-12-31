package com.example.ui.screens.publicchat

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.domain.publicchat.FeedRepository
import com.example.ui.theme.ReadexProFontFamily
import kotlinx.coroutines.launch
import java.io.File
import com.hawas.study.dofaati.data.CloudErrorMessages
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * شاشة المنشور الجديد — نفس فكرة شاشة «إنشاء منشور» في فيسبوك:
 * اسم الكاتب فوق، مربع كتابة كبير، إضافة صورة، وزرار نشر.
 */
@Composable
fun NewPostScreen(
    authorName: String,
    authorPhotoUrl: String?,
    repository: FeedRepository,
    onClose: () -> Unit,
    onPosted: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var text by remember { mutableStateOf("") }
    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var imageBytes by remember { mutableStateOf<ByteArray?>(null) }
    var imageMime by remember { mutableStateOf("image/jpeg") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    val maxChars = 5000

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        imageUri = uri
        error = null
        scope.launch {
            runCatching {
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("مش قادر أقرا الصورة")
                imageMime = mime
                imageBytes = bytes
            }.onFailure { error = CloudErrorMessages.forLocalFile(it, "تعذر تحميل الصورة.") }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraFile
        if (success && file != null && file.exists()) {
            imageUri = Uri.fromFile(file)
            error = null
            scope.launch {
                runCatching {
                    imageMime = "image/jpeg"
                    imageBytes = file.readBytes()
                }.onFailure { error = CloudErrorMessages.forLocalFile(it, "تعذر تحميل الصورة.") }
            }
        }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val file = File(context.cacheDir, "afkar_post_${System.currentTimeMillis()}.jpg")
            pendingCameraFile = file
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            cameraLauncher.launch(uri)
        } else {
            Toast.makeText(context, "يلزم إذن الكاميرا لتصوير صفحة", Toast.LENGTH_SHORT).show()
        }
    }
    val askCameraPermLauncher = com.example.ui.components.permissionWithDisclosure(cameraPermLauncher, android.Manifest.permission.CAMERA)

    fun startCamera() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            val file = File(context.cacheDir, "afkar_post_${System.currentTimeMillis()}.jpg")
            pendingCameraFile = file
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            cameraLauncher.launch(uri)
        } else {
            askCameraPermLauncher()
        }
    }

    val canPublish = !busy && (text.isNotBlank() || imageBytes != null)

    fun publish() {
        if (!canPublish) return
        scope.launch {
            busy = true
            error = null
            try {
                var imagePath = ""
                val bytes = imageBytes
                if (bytes != null) {
                    val uploaded = repository.uploadImage(bytes, imageMime)
                        .getOrElse { throw IllegalStateException(CloudErrorMessages.forThrowableOr(it, "تعذر رفع الصورة.")) }
                    imagePath = uploaded
                }
                repository.createPost(
                    text = text,
                    authorName = authorName,
                    imagePath = imagePath
                ).getOrElse {
                    throw IllegalStateException(
                        CloudErrorMessages.forThrowableOr(
                            it,
                            "مش قادر أنشر دلوقتي — جرّب تدخل بحساب Google."
                        )
                    )
                }
                onPosted()
            } catch (t: Throwable) {
                error = CloudErrorMessages.forThrowableOr(t, "حصلت مشكلة، جرب تاني.")
            } finally {
                busy = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "إغلاق",
                tint = Color(0xFF111111),
                modifier = Modifier
                    .size(26.dp)
                    .clickable { onClose() }
                    .testTag("btn_newpost_close")
            )
            Text(
                "منشور جديد",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = Color(0xFF111111),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
            )
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            } else {
                TextButton(onClick = { publish() }, enabled = canPublish) {
                    Text(
                        "نشر",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = if (canPublish) Color.White else Color(0xFFBDBDBD),
                        modifier = Modifier
                            .background(
                                if (canPublish) Color(0xFF5E35B1) else Color(0xFFEDEDED),
                                RoundedCornerShape(16.dp)
                            )
                            .padding(horizontal = 18.dp, vertical = 6.dp)
                            .testTag("btn_newpost_publish")
                    )
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFEDEDED)))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF2E8D5)),
                contentAlignment = Alignment.Center
            ) {
                if (!authorPhotoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = authorPhotoUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = authorName.trim().firstOrNull()?.toString() ?: "؟",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = Color(0xFF7A5C2E)
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    authorName.ifBlank { "طالب متعلم" },
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color(0xFF111111)
                )
                // شيب رمادي زي المرجع: أيقونة كرة أرضية + «كل طلاب ذاكري»
                Surface(
                    color = Color(0xFFF0F0F0),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.padding(top = 3.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = null,
                            tint = Color(0xFF5A5A5A),
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            "كل طلاب ذاكري",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 11.sp,
                            color = Color(0xFF5A5A5A)
                        )
                    }
                }
            }
        }

        // زرين الصور والكاميرا جنب بعض (زي المرجع)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.White,
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFDDDDDD)),
                modifier = Modifier
                    .clickable { picker.launch("image/*") }.semantics { contentDescription = "اختيار صورة" }
                    .testTag("btn_newpost_gallery_top")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = null,
                        tint = Color(0xFF2E7D32),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("صور", fontFamily = ReadexProFontFamily, fontSize = 14.sp, color = Color(0xFF333333))
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.White,
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFDDDDDD)),
                modifier = Modifier
                    .clickable { startCamera() }.semantics { contentDescription = "فتح الكاميرا" }
                    .testTag("btn_newpost_camera_top")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoCamera,
                        contentDescription = null,
                        tint = Color(0xFF1565C0),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("كاميرا", fontFamily = ReadexProFontFamily, fontSize = 14.sp, color = Color(0xFF333333))
                }
            }
        }

        TextField(
            value = text,
            onValueChange = { if (it.length <= maxChars) text = it },
            placeholder = {
                Text(
                    "بتفكر في إيه؟ اسأل سؤال أو شارك حاجة فادتك في المذاكرة...",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 16.sp,
                    color = Color(0xFF9E9E9E)
                )
            },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            ),
            textStyle = androidx.compose.ui.text.TextStyle(
                fontFamily = ReadexProFontFamily,
                fontSize = 16.sp,
                color = Color(0xFF111111)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .testTag("input_newpost_text")
        )

        imageUri?.let { uri ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
                    .clip(RoundedCornerShape(14.dp))
            ) {
                Image(
                    painter = coil.compose.rememberAsyncImagePainter(uri),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(220.dp)
                )
                Surface(
                    color = Color(0xAA000000),
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(30.dp)
                        .clickable {
                            imageUri = null
                            imageBytes = null
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "شيل الصورة",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        error?.let { message ->
            Surface(color = Color(0xFFFFEBEE), modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = message,
                    fontFamily = ReadexProFontFamily,
                    fontSize = 13.sp,
                    color = Color(0xFFB71C1C),
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // بانر المراجعة فوق الكيبورد
        Surface(
            color = Color(0xFFFBF3E4),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = Color(0xFF8D6E63),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "المنشور يظهر للكل بعد مراجعة سريعة من الإدارة.",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 13.sp,
                    color = Color(0xFF6D4C41),
                    modifier = Modifier.testTag("txt_newpost_review_banner")
                )
            }
        }
        // عدّاد الحروف تحت شمال + زرين «صور» و«كاميرا» تحت يمين
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .clickable { picker.launch("image/*") }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("btn_newpost_gallery"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Image,
                    contentDescription = "صور",
                    tint = Color(0xFF2E7D32),
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Row(
                modifier = Modifier
                    .clickable { startCamera() }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("btn_newpost_camera"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.PhotoCamera,
                    contentDescription = "كاميرا",
                    tint = Color(0xFF1565C0),
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "${text.length}/$maxChars",
                fontFamily = ReadexProFontFamily,
                fontSize = 13.sp,
                color = Color(0xFF6B6B6B),
                modifier = Modifier.testTag("txt_newpost_counter")
            )
        }

    }
}
