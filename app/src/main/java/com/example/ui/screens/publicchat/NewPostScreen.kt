package com.example.ui.screens.publicchat

import android.net.Uri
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
import coil.compose.AsyncImage
import com.example.domain.publicchat.FeedRepository
import com.example.ui.theme.ReadexProFontFamily
import kotlinx.coroutines.launch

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
            }.onFailure { error = it.localizedMessage ?: "تعذر تحميل الصورة." }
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
                        .getOrElse { throw IllegalStateException(it.localizedMessage ?: "تعذر رفع الصورة") }
                    imagePath = uploaded
                }
                repository.createPost(
                    text = text,
                    authorName = authorName,
                    imagePath = imagePath
                ).getOrElse { throw IllegalStateException(it.localizedMessage ?: "تعذر نشر المنشور") }
                onPosted()
            } catch (t: Throwable) {
                error = t.localizedMessage ?: "حصلت مشكلة، جرب تاني."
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
                    Text("👤", fontSize = 20.sp)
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
                Text(
                    "هيتنشر في أفكار متعلم",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = Color(0xFF6B6B6B)
                )
            }
        }

        TextField(
            value = text,
            onValueChange = { text = it },
            placeholder = {
                Text(
                    if (authorName.isNotBlank()) "بتفكر في إيه يا $authorName؟" else "بتفكر في إيه؟",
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

        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFEDEDED)))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { picker.launch("image/*") }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Image,
                contentDescription = null,
                tint = Color(0xFF2E7D32),
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                "إضافة صورة",
                fontFamily = ReadexProFontFamily,
                fontSize = 15.sp,
                color = Color(0xFF333333)
            )
        }
    }
}
