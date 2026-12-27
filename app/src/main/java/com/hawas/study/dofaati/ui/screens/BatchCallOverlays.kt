package com.hawas.study.dofaati.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.call.CallState
import com.example.domain.call.CallUiState
import com.example.ui.theme.ReadexProFontFamily
import com.hawas.study.dofaati.data.CloudMember
import com.hawas.study.dofaati.ui.theme.DofaatiColors
import androidx.compose.material3.TextButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallMemberPickerSheet(
    members: List<CloudMember>,
    currentUid: String?,
    onSelectMember: (CloudMember) -> Unit,
    onDismiss: () -> Unit
) {
    val callableMembers = members.filter { it.uid.isNotBlank() && it.uid != currentUid }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("call_member_picker_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "مكالمة صوتية مع عضو في الدفعة",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = DofaatiColors.NavyInk
            )

            if (callableMembers.isEmpty()) {
                Text(
                    text = "مفيش أعضاء تانيين في الدفعة دلوقتي.",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 13.5.sp,
                    color = DofaatiColors.SlateMuted,
                    modifier = Modifier.padding(vertical = 18.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(callableMembers, key = { it.uid }) { member ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFFF6F8FC),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectMember(member) }
                                .testTag("call_member_${member.uid}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(DofaatiColors.RoyalBlueSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Person,
                                        contentDescription = null,
                                        tint = DofaatiColors.RoyalBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = member.displayName.ifBlank { "عضو" },
                                        fontFamily = ReadexProFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.5.sp,
                                        color = DofaatiColors.NavyInk
                                    )
                                    Text(
                                        text = if (member.isSupervisor) "مشرف" else "عضو",
                                        fontFamily = ReadexProFontFamily,
                                        fontSize = 11.5.sp,
                                        color = DofaatiColors.SlateMuted
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(DofaatiColors.EmeraldGreen.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Call,
                                        contentDescription = "اتصال",
                                        tint = DofaatiColors.EmeraldGreen,
                                        modifier = Modifier.size(20.dp)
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

@Composable
fun IncomingCallOverlay(
    uiState: CallUiState,
    onAccept: () -> Unit,
    onReject: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF0F172A))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp)
            .testTag("incoming_call_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .clip(CircleShape)
                        .background(DofaatiColors.EmeraldGreen.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Call,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(44.dp)
                    )
                }
                Text(
                    text = uiState.peerName.ifBlank { "عضو في الدفعة" },
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = uiState.statusMessage ?: "مكالمة صوتية واردة...",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 15.sp,
                    color = Color.White.copy(alpha = 0.78f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = onReject,
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFDC2626))
                            .testTag("btn_reject_call")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CallEnd,
                            contentDescription = "رفض",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("رفض", fontFamily = ReadexProFontFamily, color = Color.White, fontSize = 14.sp)
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = onAccept,
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF16A34A))
                            .testTag("btn_accept_call")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Call,
                            contentDescription = "قبول",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("قبول", fontFamily = ReadexProFontFamily, color = Color.White, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
fun ActiveCallOverlay(
    uiState: CallUiState,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onHangup: () -> Unit,
    onRetryConnect: (() -> Unit)? = null
) {
    val minutes = uiState.elapsedSec / 60
    val seconds = uiState.elapsedSec % 60
    val timerText = "%02d:%02d".format(minutes, seconds)
    // «متصل» بس لما يبقى فيه صوت فعلاً — قبل كده بنقول الحقيقة: جاري التوصيل،
    // أو مش قادر أوصل مع زر محاولة تانية.
    val connecting = uiState.state == CallState.IN_CALL && uiState.statusMessage != "متصل"
    val subtitle = when (uiState.state) {
        CallState.IN_CALL -> if (connecting) (uiState.statusMessage ?: "جاري التوصيل...") else timerText
        CallState.RINGING_OUT -> uiState.statusMessage ?: "جاري الاتصال..."
        CallState.ENDED -> uiState.statusMessage ?: "انتهت المكالمة"
        else -> ""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0B1F3A), Color(0xFF172554), Color(0xFF0F172A))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp)
            .testTag("active_call_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(46.dp)
                    )
                }
                Text(
                    text = uiState.peerName.ifBlank { "عضو في الدفعة" },
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = subtitle,
                    fontFamily = ReadexProFontFamily,
                    fontSize = 16.sp,
                    color = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.testTag("active_call_status")
                )
                if (onRetryConnect != null &&
                    (uiState.statusMessage ?: "").startsWith("مش قادر")
                ) {
                    TextButton(
                        onClick = onRetryConnect,
                        modifier = Modifier.testTag("active_call_retry")
                    ) {
                        Text(
                            text = "جرّب تاني",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFDE68A)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = onToggleMute,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(
                                if (uiState.isMuted) Color.White else Color.White.copy(alpha = 0.18f)
                            )
                            .testTag("btn_call_mute")
                    ) {
                        Icon(
                            imageVector = if (uiState.isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                            contentDescription = "كتم الميكروفون",
                            tint = if (uiState.isMuted) Color(0xFF0F172A) else Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (uiState.isMuted) "مكتوم" else "كتم",
                        fontFamily = ReadexProFontFamily,
                        color = Color.White,
                        fontSize = 12.5.sp
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = onHangup,
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFDC2626))
                            .testTag("btn_call_hangup")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CallEnd,
                            contentDescription = "إنهاء المكالمة",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("إنهاء", fontFamily = ReadexProFontFamily, color = Color.White, fontSize = 12.5.sp)
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = onToggleSpeaker,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(
                                if (uiState.isSpeakerOn) Color.White else Color.White.copy(alpha = 0.18f)
                            )
                            .testTag("btn_call_speaker")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "مكبر الصوت",
                            tint = if (uiState.isSpeakerOn) Color(0xFF0F172A) else Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "سماعة",
                        fontFamily = ReadexProFontFamily,
                        color = Color.White,
                        fontSize = 12.5.sp
                    )
                }
            }
        }
    }
}
