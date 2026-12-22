package com.hawas.study.dofaati.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.ReadexProFontFamily
import com.hawas.study.dofaati.DofaatiViewModel
import com.hawas.study.dofaati.data.CloudJoinRequest
import com.hawas.study.dofaati.ui.theme.DofaatiColors
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * طلبات الانضمام للدفعة عند المشرف. الحالة بتتقرا من السيرفر، والقبول أو الرفض
 * بيكتب الحالة على السيرفر — يعني الطالب على جهاز تاني بيشوف نفس القرار.
 */
@Composable
fun DofaatiJoinRequestsScreen(
    viewModel: DofaatiViewModel,
    batchId: String,
    batchTitle: String,
    onBack: () -> Unit
) {
    val cloud = viewModel.cloud
    val signedIn = cloud.isSignedIn
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }

    val requestsFlow = remember(batchId, signedIn) {
        if (signedIn && batchId.isNotBlank()) cloud.observeJoinRequests(batchId) else flowOf(emptyList())
    }
    val requests by requestsFlow.collectAsStateWithLifecycle(initialValue = emptyList<CloudJoinRequest>())

    val pending = requests.filter { it.isPending }
    val decided = requests.filter { !it.isPending }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DofaatiColors.Background)
            .testTag("dofaati_join_requests_screen")
    ) {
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
                        text = "طلبات الانضمام",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        color = Color.White
                    )
                }
                Text(
                    text = batchTitle.ifBlank { "دفعتك" },
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }

        message?.let { text ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFFEFF6FF),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 12.dp)
            ) {
                Text(
                    text = text,
                    fontFamily = ReadexProFontFamily,
                    fontSize = 13.sp,
                    color = DofaatiColors.RoyalBlue,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }
        }

        when {
            !signedIn -> Hint("طلبات الدفعات المشتركة محتاجة تسجيل دخول بحساب Google.")
            batchId.isBlank() -> Hint("اختار دفعة الأول.")
            pending.isEmpty() && decided.isEmpty() -> Hint("مفيش طلبات انضمام لسه.")
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("join_requests_list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (pending.isNotEmpty()) {
                        item {
                            SectionLabel("مستني قرارك (${pending.size})")
                        }
                        items(pending, key = { it.userId }) { request ->
                            RequestRow(
                                request = request,
                                onApprove = {
                                    scope.launch {
                                        val res = cloud.decideRequest(
                                            batchId = batchId,
                                            requesterUid = request.userId,
                                            approve = true,
                                            requesterName = request.displayName
                                        )
                                        message = if (res.isSuccess) {
                                            "اتقبل «${request.displayName}» في الدفعة."
                                        } else {
                                            res.exceptionOrNull()?.message ?: "مش قادر أنفّذ القرار دلوقتي."
                                        }
                                    }
                                },
                                onReject = {
                                    scope.launch {
                                        val res = cloud.decideRequest(batchId, request.userId, approve = false)
                                        message = if (res.isSuccess) {
                                            "اترفض طلب «${request.displayName}»."
                                        } else {
                                            res.exceptionOrNull()?.message ?: "مش قادر أنفّذ القرار دلوقتي."
                                        }
                                    }
                                }
                            )
                        }
                    }
                    if (decided.isNotEmpty()) {
                        item {
                            SectionLabel("قرارات اتاخدت (${decided.size})")
                        }
                        items(decided, key = { it.userId }) { request ->
                            RequestRow(request = request, onApprove = null, onReject = null)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontFamily = ReadexProFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        color = DofaatiColors.SlateMuted,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@Composable
private fun Hint(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = ReadexProFontFamily,
            fontSize = 13.sp,
            color = DofaatiColors.SlateMuted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun RequestRow(
    request: CloudJoinRequest,
    onApprove: (() -> Unit)?,
    onReject: (() -> Unit)?
) {
    val tint = when (request.status) {
        "APPROVED" -> Color(0xFF15803D)
        "REJECTED" -> Color(0xFFB42318)
        else -> Color(0xFFB45309)
    }
    val label = when (request.status) {
        "APPROVED" -> "اتقبل"
        "REJECTED" -> "اترفض"
        else -> "مستني قرارك"
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        shadowElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("join_request_${request.userId}")
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = request.displayName,
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = DofaatiColors.NavyInk,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = label,
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = tint
                )
            }
            if (request.note.isNotBlank()) {
                Text(
                    text = request.note,
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = DofaatiColors.SlateMuted,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (onApprove != null && onReject != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onReject) {
                        Text("رفض", fontFamily = ReadexProFontFamily, color = Color(0xFFB42318), fontSize = 13.sp)
                    }
                    TextButton(onClick = onApprove) {
                        Text("قبول", fontFamily = ReadexProFontFamily, color = Color(0xFF15803D), fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
