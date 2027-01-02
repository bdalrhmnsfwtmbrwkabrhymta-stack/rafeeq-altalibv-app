package com.example.ui.screens.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.videos.VideoLibrary
import kotlinx.coroutines.launch
import com.hawas.study.dofaati.data.CloudErrorMessages
import com.example.data.prayer.arabicDigits

/**
 * تبويب «الفيديوهات» في لوحة الأدمن: قايمة فيديوهات المادة على السيرفر،
 * وإضافة/حذف من غير أي نسخة جديدة من التطبيق.
 *
 * القراية والكتابة بجلسة الأدمن (`s1.`) — ولو مفيش جلسة، بتوكن Firebase
 * للحساب اللي uid بتاعه في `admin_uids`.
 */
@Composable
fun AdminVideosTab(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var videos by remember { mutableStateOf<List<VideoLibrary.ServerVideo>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isWorking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    var title by remember { mutableStateOf("") }
    var videoId by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf("") }

    fun reload() {
        scope.launch {
            isLoading = true
            error = null
            videos = runCatching {
                VideoLibrary.forModule(context.applicationContext, VideoLibrary.MODULE_COMPUTER)
            }.getOrDefault(emptyList())
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    Column(modifier = modifier.fillMaxWidth()) {
        error?.let { message ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth().padding(12.dp)
            ) {
                Text(message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(12.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    "إضافة فيديو لقسم الحاسوب",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("عنوان الفيديو") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        .testTag("input_admin_video_title")
                )
                OutlinedTextField(
                    value = videoId,
                    onValueChange = { videoId = it },
                    label = { Text("معرّف يوتيوب (مثال dQw4w9WgXcQ)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        .testTag("input_admin_video_id")
                )
                OutlinedTextField(
                    value = channel,
                    onValueChange = { channel = it },
                    label = { Text("اسم القناة (اختياري)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        .testTag("input_admin_video_channel")
                )
                Button(
                    enabled = !isWorking && title.isNotBlank() && videoId.isNotBlank(),
                    onClick = {
                        scope.launch {
                            isWorking = true
                            error = null
                            VideoLibrary.addVideo(
                                context = context.applicationContext,
                                module = VideoLibrary.MODULE_COMPUTER,
                                title = title,
                                videoId = videoId,
                                channel = channel,
                                position = videos.size
                            ).onSuccess {
                                title = ""
                                videoId = ""
                                channel = ""
                            }.onFailure {
                                error = CloudErrorMessages.forThrowableOr(it, "تعذر إضافة الفيديو.")
                            }
                            isWorking = false
                            reload()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                        .testTag("btn_admin_add_video")
                ) {
                    Text("إضافة")
                }
            }
        }

        if (isLoading) {
            Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(26.dp))
            }
            return@Column
        }

        Text(
            "الفيديوهات (${arabicDigits(videos.size)})",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 6.dp)
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().testTag("admin_videos_list"),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(videos, key = { it.id }) { video ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                video.title.ifBlank { video.videoId },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                buildString {
                                    if (video.channel.isNotBlank()) append(video.channel).append(" · ")
                                    append(video.videoId.ifBlank { video.url })
                                    if (video.lessonId.isNotBlank()) append(" · ").append(video.lessonId)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            enabled = !isWorking,
                            onClick = {
                                scope.launch {
                                    isWorking = true
                                    VideoLibrary.deleteVideo(context.applicationContext, video.id)
                                        .onFailure { error = CloudErrorMessages.forThrowableOr(it, "تعذر الحذف.") }
                                    isWorking = false
                                    reload()
                                }
                            },
                            modifier = Modifier.testTag("btn_admin_delete_video_${video.id}")
                        ) {
                            Text("حذف", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
