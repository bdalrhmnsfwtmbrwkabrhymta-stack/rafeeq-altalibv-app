package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.prayer.arabicDigits
import com.example.ui.theme.ReadexProFontFamily
import kotlinx.coroutines.delay
import java.util.Locale

private val PlayerBg = Color(0xFF0B1020)
private val PlayerGold = Color(0xFFD9A441)
private val PlayerBlue = Color(0xFF1A6FE3)

private const val SEEK_STEP_MS = 10_000L
private val PlaybackSpeeds = listOf(0.5f, 1f, 1.5f, 2f)

/**
 * هل الملف ده فيديو؟ بيتحدد من الامتداد ومن الـmime لو موجود.
 *
 * كل مكان في التطبيق بيفتح فيديو بيروح للمشغل الموحّد ده بدل ما يفتحه في تطبيق
 * تاني بـIntent.
 */
fun isVideoSource(nameOrUrl: String?, mimeType: String? = null): Boolean {
    val mime = mimeType?.lowercase().orEmpty()
    if (mime.startsWith("video/")) return true
    val clean = nameOrUrl?.substringBefore('?')?.substringBefore('#').orEmpty()
    val ext = clean.substringAfterLast('.', "").lowercase()
    return ext in setOf("mp4", "mkv", "webm", "mov", "3gp", "m4v", "avi")
}

/**
 * مشغل الفيديو الموحّد: تشغيل/إيقاف، شريط تحريك بالوقت الحالي والكلي، ±١٠ ثواني،
 * سرعة (٠.٥× / ١× / ١.٥× / ٢×)، زرار لآخر الفيديو، وملء الشاشة.
 *
 * بيشتغل على أي مصدر Media3 يقدر يقراه: رابط https من سيرفر التطبيق، أو
 * content:// من الـFileProvider بعد تنزيل الملف.
 */
@Composable
fun StudyVideoPlayerOverlay(
    source: String,
    title: String? = null,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findHostActivity() }
    val player = remember(source) { ExoPlayer.Builder(context).build() }

    var isPlaying by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var speedMenuOpen by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    LaunchedEffect(player, source) {
        runCatching {
            player.setMediaItem(MediaItem.fromUri(Uri.parse(source)))
            player.prepare()
            player.playWhenReady = true
        }
    }

    LaunchedEffect(player) {
        while (true) {
            positionMs = player.currentPosition.coerceAtLeast(0L)
            val d = player.duration
            durationMs = if (d > 0L) d else 0L
            isPlaying = player.isPlaying
            delay(250)
        }
    }

    // ملء الشاشة: لف الشاشة أفقي وإخفاء الأشرطة، وترجيع كل حاجة عند الخروج.
    DisposableEffect(isFullscreen) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (isFullscreen) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(modifier = Modifier.fillMaxSize().background(PlayerBg)) {

            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        this.player = player
                    }
                },
                update = { it.player = player },
                modifier = Modifier
                    .fillMaxSize()
                    .clickable {
                        if (player.isPlaying) player.pause() else player.play()
                    }
            )

            // شريط علوي: رجوع + اسم الفيديو
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "رجوع",
                    tint = Color.White,
                    modifier = Modifier
                        .size(40.dp)
                        .clickable { onClose() }
                        .padding(8.dp)
                )
                Text(
                    text = title?.takeIf { it.isNotBlank() } ?: "فيديو",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color.White,
                    maxLines = 1,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp)
                )
            }

            // أدوات التحكم تحت
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlayerCircleButton(
                            icon = Icons.Filled.FastRewind,
                            label = "١٠",
                            description = "تأخير ١٠ ثواني",
                            tag = "video_seek_back"
                        ) { player.seekTo((player.currentPosition - SEEK_STEP_MS).coerceAtLeast(0L)) }

                        Spacer(modifier = Modifier.size(10.dp))

                        PlayerCircleButton(
                            icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            label = null,
                            description = if (isPlaying) "إيقاف مؤقت" else "تشغيل",
                            tag = "video_play_pause",
                            big = true
                        ) { if (player.isPlaying) player.pause() else player.play() }

                        Spacer(modifier = Modifier.size(10.dp))

                        PlayerCircleButton(
                            icon = Icons.Filled.FastForward,
                            label = "١٠",
                            description = "تقديم ١٠ ثواني",
                            tag = "video_seek_forward"
                        ) {
                            val target = player.currentPosition + SEEK_STEP_MS
                            val end = if (durationMs > 0L) durationMs else target
                            player.seekTo(target.coerceAtMost(end))
                        }

                        Spacer(modifier = Modifier.size(10.dp))

                        PlayerCircleButton(
                            icon = Icons.Filled.SkipNext,
                            label = "الآخر",
                            description = "آخر الفيديو",
                            tag = "video_to_end"
                        ) {
                            if (durationMs > 0L) {
                                player.seekTo((durationMs - 250L).coerceAtLeast(0L))
                            }
                        }
                    }

                    Text(
                        text = if (isFullscreen) "تصغير" else "ملء الشاشة",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = PlayerGold,
                        modifier = Modifier
                            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                            .testTag("video_fullscreen")
                            .clickable { isFullscreen = !isFullscreen }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Slider(
                    value = if (durationMs > 0L) {
                        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f,
                    onValueChange = { fraction ->
                        if (durationMs > 0L) {
                            player.seekTo((fraction * durationMs).toLong())
                        }
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = PlayerGold,
                        activeTrackColor = PlayerGold,
                        inactiveTrackColor = Color.White.copy(alpha = 0.30f)
                    )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // ترتيب RTL: السرعة على الطرف، بعده المدة الكلية، والوقت الحالي على الشمال.
                    Text(
                        text = arabicDigits(String.format(Locale.US, "%.1f", speed)) + "×",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = PlayerGold,
                        modifier = Modifier
                            .background(Color.White.copy(alpha = 0.10f), RoundedCornerShape(8.dp))
                            .testTag("video_speed_chip")
                            .clickable { speedMenuOpen = !speedMenuOpen }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = formatPlayerClock(durationMs),
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                    Spacer(modifier = Modifier.size(14.dp))
                    Text(
                        text = formatPlayerClock(positionMs),
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = Color.White
                    )
                }

                if (speedMenuOpen) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PlaybackSpeeds.forEach { option ->
                            val selected = kotlin.math.abs(option - speed) < 0.01f
                            Text(
                                text = arabicDigits(String.format(Locale.US, "%.1f", option)) + "×",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) Color(0xFF1B1B1B) else Color.White,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .background(
                                        if (selected) PlayerGold else Color.White.copy(alpha = 0.10f),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        speed = option
                                        player.setPlaybackSpeed(option)
                                        speedMenuOpen = false
                                    }
                                    .padding(vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // لو الفيديو لسه بيتحمّل، علامة بسيطة في النص
            if (!isPlaying && positionMs == 0L && durationMs == 0L) {
                Text(
                    text = "بنجهّز الفيديو...",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
    }
}

@Composable
private fun PlayerCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String?,
    description: String,
    tag: String,
    big: Boolean = false,
    onClick: () -> Unit
) {
    val size = if (big) 58.dp else 44.dp
    Box(
        modifier = Modifier
            .size(size)
            .background(
                if (big) PlayerBlue else Color.White.copy(alpha = 0.10f),
                CircleShape
            )
            .testTag(tag)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = Color.White,
                modifier = Modifier.size(if (big) 28.dp else 20.dp)
            )
            if (label != null) {
                Text(
                    text = label,
                    fontFamily = ReadexProFontFamily,
                    fontSize = 9.sp,
                    color = Color.White.copy(alpha = 0.9f)
                )
            }
        }
    }
}

private fun formatPlayerClock(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    // م:ثث بzeros على الشمال — ٠٠:٠٦ مش ٠:٦
    return arabicDigits(String.format(Locale.US, "%02d:%02d", minutes, seconds))
}

private fun Context.findHostActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
