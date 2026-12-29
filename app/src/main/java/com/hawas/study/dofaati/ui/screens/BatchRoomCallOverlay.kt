package com.hawas.study.dofaati.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.call.RoomCallController
import com.example.ui.theme.ReadexProFontFamily

/**
 * شاشة القعدة الجماعية: عدد المشاركين، ومين متصل، وكتم/سماعة/خروج.
 *
 * مقصودة بسيطة: الشغل الحقيقي في `RoomCallController` (mesh)، والواجهة هنا
 * بتعرض حالته بس — عشان لو الصوت اتظبط على جهازين، الواجهة مش هتحتاج تتغيّر.
 */
@Composable
fun BatchRoomCallOverlay(
    state: RoomCallController.State,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onHangup: () -> Unit
) {
    if (!state.active && state.status != "ended") return
    val connected = state.participants.count { it.connected }
    val total = state.participants.size
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("batch_room_call_overlay"),
        color = Color(0xFF0B1220).copy(alpha = 0.97f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "قعدة جماعية",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = Color.White
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = when (state.status) {
                    "ringing" -> "بنجرّس على الأعضاء…"
                    "connected", "active" -> "متصل"
                    "ended" -> "انتهت القعدة"
                    "failed" -> state.error ?: "مش قادر أبدأ القعدة"
                    else -> "بيتجهّز…"
                },
                fontFamily = ReadexProFontFamily,
                fontSize = 13.sp,
                color = Color(0xFFB9C4D6)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "متصل $connected من $total",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color(0xFF7FE0A6),
                modifier = Modifier.testTag("room_call_count")
            )
            Spacer(Modifier.height(18.dp))
            state.participants.forEach { p ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(
                                if (p.connected) Color(0xFF34C759) else Color(0xFF6B7280),
                                CircleShape
                            )
                    )
                    Spacer(Modifier.height(0.dp))
                    Text(
                        text = "  " + (p.name.ifBlank { p.uid.take(6) }),
                        fontFamily = ReadexProFontFamily,
                        fontSize = 14.sp,
                        color = Color.White
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                IconButton(
                    onClick = onToggleMute,
                    modifier = Modifier
                        .size(56.dp)
                        .background(if (state.muted) Color(0xFFB3261E) else Color(0xFF1F2A3A), CircleShape)
                        .testTag("room_call_mute")
                ) {
                    Icon(
                        imageVector = if (state.muted) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = if (state.muted) "إلغاء الكتم" else "كتم",
                        tint = Color.White
                    )
                }
                IconButton(
                    onClick = onToggleSpeaker,
                    modifier = Modifier
                        .size(56.dp)
                        .background(if (state.speaker) Color(0xFF2563EB) else Color(0xFF1F2A3A), CircleShape)
                        .testTag("room_call_speaker")
                ) {
                    Icon(Icons.Default.VolumeUp, contentDescription = "السماعة", tint = Color.White)
                }
                IconButton(
                    onClick = onHangup,
                    modifier = Modifier
                        .size(56.dp)
                        .background(Color(0xFFB3261E), RoundedCornerShape(28.dp))
                        .testTag("room_call_hangup")
                ) {
                    Icon(Icons.Default.CallEnd, contentDescription = "خروج", tint = Color.White)
                }
            }
        }
    }
}
