package com.example.ui.screens.dofaat

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.domain.admin.MODERATION_REPORT_REASONS
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.domain.dofaat.DOFAAT_MAX_VOICE_DURATION_MS
import com.example.domain.dofaat.DofaatGroup
import com.example.domain.dofaat.DofaatMessage
import com.example.domain.dofaat.DofaatRepository
import com.example.domain.dofaat.DofaatVoiceAudioManager
import com.example.domain.dofaat.VoicePlaybackUiState
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DofaatGroupChatScreen(
    group: DofaatGroup,
    currentUid: String,
    currentUserName: String,
    repository: DofaatRepository,
    onBack: () -> Unit,
    onGroupLeft: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val voiceManager = remember(context.applicationContext) {
        DofaatVoiceAudioManager(context.applicationContext, scope)
    }
    val playbackState by voiceManager.playbackState.collectAsState()

    var messages by remember { mutableStateOf<List<DofaatMessage>>(emptyList()) }
    var isLoadingMessages by remember { mutableStateOf(true) }
    var chatError by remember { mutableStateOf<String?>(null) }

    var textInput by rememberSaveable(group.id) { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }

    // Voice Recording States
    var isRecording by remember { mutableStateOf(false) }
    var recordingElapsedMs by remember { mutableLongStateOf(0L) }
    var showGroupInfoDialog by remember { mutableStateOf(false) }
    var reportingMessage by remember { mutableStateOf<DofaatMessage?>(null) }
    var isSubmittingReport by remember { mutableStateOf(false) }

    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val groupAccent = remember(group.accentColorHex, colorScheme.primary) {
        parseHexColor(group.accentColorHex, colorScheme.primary)
    }

    BackHandler(onBack = onBack)

    DisposableEffect(group.id) {
        onDispose {
            voiceManager.releaseAll()
        }
    }

    // Real-time messages listener
    LaunchedEffect(group.id, repository) {
        isLoadingMessages = true
        chatError = null
        repository.observeGroupMessages(group.id)
            .catch { err ->
                isLoadingMessages = false
                chatError = err.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "تعذر تحميل رسائل الجروب حالياً."
            }
            .collect { latest ->
                messages = latest
                isLoadingMessages = false
            }
    }

    // Auto-scroll to newest message
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    // Surface audio playback error if any
    LaunchedEffect(playbackState.errorMessage) {
        playbackState.errorMessage?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    fun stopAndSendVoiceRecording() {
        if (!isRecording) return
        isRecording = false
        scope.launch {
            isSending = true
            chatError = null
            val encodeRes = voiceManager.stopRecordingAndEncode()
            encodeRes.onSuccess { recording ->
                val sendRes = repository.sendVoiceMessage(
                    groupId = group.id,
                    senderName = currentUserName,
                    audioBase64 = recording.audioBase64,
                    durationMs = recording.durationMs
                )
                sendRes.onFailure { err ->
                    chatError = err.localizedMessage ?: "تعذر إرسال الرسالة الصوتية."
                }
            }.onFailure { err ->
                chatError = err.localizedMessage ?: "تعذر حفظ التسجيل الصوتي."
            }
            recordingElapsedMs = 0L
            isSending = false
        }
    }

    fun startVoiceRecordingNow() {
        chatError = null
        val startRes = voiceManager.startRecording(
            onMaxDurationReached = {
                scope.launch { stopAndSendVoiceRecording() }
            }
        )
        startRes.onSuccess {
            recordingElapsedMs = 0L
            isRecording = true
        }.onFailure { err ->
            chatError = err.localizedMessage ?: "تعذر بدء التسجيل الصوتي."
        }
    }

    // Live 60-second recording timer
    LaunchedEffect(isRecording) {
        if (isRecording) {
            val startAt = System.currentTimeMillis()
            while (isRecording) {
                val elapsed = System.currentTimeMillis() - startAt
                recordingElapsedMs = elapsed.coerceAtMost(DOFAAT_MAX_VOICE_DURATION_MS)
                if (elapsed >= DOFAAT_MAX_VOICE_DURATION_MS) {
                    stopAndSendVoiceRecording()
                    break
                }
                delay(200L)
            }
        }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceRecordingNow()
        } else {
            chatError = "يرجى السماح بصلاحية الميكروفون لتسجيل وإرسال الرسائل الصوتية."
        }
    }

    if (showGroupInfoDialog) {
        DofaatGroupInfoDialog(
            group = group,
            currentUid = currentUid,
            groupAccent = groupAccent,
            onDismiss = { showGroupInfoDialog = false },
            onCopyCode = {
                copyInviteCodeToClipboard(context, group.inviteCode)
                Toast.makeText(context, "تم نسخ كود الدعوة: ${group.inviteCode}", Toast.LENGTH_SHORT).show()
            },
            onLeaveGroup = {
                scope.launch {
                    val res = repository.leaveGroup(group.id)
                    res.onSuccess {
                        showGroupInfoDialog = false
                        Toast.makeText(context, "تمت مغادرة الجروب", Toast.LENGTH_SHORT).show()
                        onGroupLeft()
                    }.onFailure { err ->
                        Toast.makeText(context, err.localizedMessage ?: "تعذر المغادرة", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    reportingMessage?.let { targetMsg ->
        DofaatReportMessageDialog(
            message = targetMsg,
            isSubmitting = isSubmittingReport,
            onDismiss = { if (!isSubmittingReport) reportingMessage = null },
            onConfirmReport = { selectedReason ->
                scope.launch {
                    isSubmittingReport = true
                    val res = repository.reportMessage(
                        groupId = group.id,
                        groupName = group.name,
                        message = targetMsg,
                        reporterName = currentUserName,
                        reason = selectedReason
                    )
                    isSubmittingReport = false
                    res.onSuccess {
                        reportingMessage = null
                        Toast.makeText(
                            context,
                            "تم إرسال البلاغ بنجاح ($selectedReason)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.localizedMessage ?: "تعذر إرسال البلاغ حالياً.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Top Chat Header
            Surface(
                color = colorScheme.surface,
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            voiceManager.releaseAll()
                            onBack()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_chat_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع للجروبات",
                            tint = colorScheme.onSurface
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = groupAccent.copy(alpha = 0.14f),
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(text = group.emoji, fontSize = 20.sp)
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { showGroupInfoDialog = true }
                    ) {
                        Text(
                            text = group.name,
                            style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${group.memberCount} عضو • كود: ${group.inviteCode}",
                            style = typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }

                    IconButton(
                        onClick = {
                            copyInviteCodeToClipboard(context, group.inviteCode)
                            Toast.makeText(
                                context,
                                "تم نسخ كود الدعوة: ${group.inviteCode}",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_chat_copy_code")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "نسخ كود الدعوة",
                            tint = colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = { showGroupInfoDialog = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_chat_group_info")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "تفاصيل الجروب والأعضاء",
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Inline Error Banner (e.g., > 800 KB or mic permission)
            AnimatedVisibility(visible = !chatError.isNullOrBlank()) {
                Surface(
                    color = colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = "خطأ",
                            tint = colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = chatError.orEmpty(),
                            style = typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { chatError = null },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "إغلاق التنبيه",
                                tint = colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Messages Stream
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when {
                    isLoadingMessages -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = colorScheme.primary)
                        }
                    }

                    messages.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(text = group.emoji, fontSize = 36.sp)
                                Text(
                                    text = "لسه مفيش رسايل — ابدأ أول رسالة",
                                    style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "أرسل رسالة نصية أو صوتية، أو شارك كود الدعوة (${group.inviteCode}) مع زملائك.",
                                    style = typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    else -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(messages, key = { it.id }) { msg ->
                                val isMine = msg.senderUid == currentUid
                                val canDelete = isMine || group.isAdmin(currentUid)
                                DofaatMessageBubble(
                                    message = msg,
                                    isMine = isMine,
                                    isSenderAdmin = group.isAdmin(msg.senderUid),
                                    canDelete = canDelete,
                                    playbackState = playbackState,
                                    onToggleVoicePlay = {
                                        voiceManager.togglePlayback(
                                            messageId = msg.id,
                                            audioBase64 = msg.audioBase64,
                                            fallbackDurationMs = msg.durationMs
                                        )
                                    },
                                    onDeleteMessage = {
                                        scope.launch {
                                            val res = repository.deleteMessage(group.id, msg.id)
                                            res.onFailure { err ->
                                                chatError = err.localizedMessage ?: "تعذر حذف الرسالة."
                                            }
                                        }
                                    },
                                    onReportMessage = { reportingMessage = msg }
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Composer Bar (Text Input + Send + Voice Mic / Active Recording Timer)
            Surface(
                color = colorScheme.surface,
                shadowElevation = 6.dp,
                border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isRecording) {
                    // Active Voice Recording Bar (Timer + Cancel + Stop & Send)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Cancel Recording Button
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.errorContainer,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    isRecording = false
                                    recordingElapsedMs = 0L
                                    voiceManager.cancelRecording()
                                    Toast.makeText(context, "تم إلغاء التسجيل الصوتي", Toast.LENGTH_SHORT).show()
                                }
                                .testTag("btn_dofaat_cancel_voice")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "إلغاء التسجيل",
                                    tint = colorScheme.onErrorContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        // Recording Indicator + Live Timer (max 60s)
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = colorScheme.errorContainer.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(colorScheme.error)
                                    )
                                    Text(
                                        text = "جاري التسجيل...",
                                        style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.error
                                    )
                                }
                                Text(
                                    text = "${formatTimerMs(recordingElapsedMs)} / 01:00",
                                    style = typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                                    color = colorScheme.onSurface
                                )
                            }
                        }

                        // Stop & Send Voice Button
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.primary,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { stopAndSendVoiceRecording() }
                                .testTag("btn_dofaat_stop_voice")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Stop,
                                    contentDescription = "إيقاف وإرسال الصوت",
                                    tint = colorScheme.onPrimary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                } else {
                    // Normal Text + Send + Mic Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Mic Button (Tap to Start Recording)
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.primaryContainer,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(enabled = !isSending) {
                                    val hasMic = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasMic) {
                                        startVoiceRecordingNow()
                                    } else {
                                        recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                                .testTag("btn_dofaat_mic")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Mic,
                                    contentDescription = "تسجيل رسالة صوتية",
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        // Capsule Message Input
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (textInput.isEmpty()) {
                                    Text(
                                        text = "اكتب رسالة للدفعة...",
                                        style = typography.bodyMedium,
                                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                                    )
                                }
                                BasicTextField(
                                    value = textInput,
                                    onValueChange = {
                                        if (it.length <= 4000) {
                                            chatError = null
                                            textInput = it
                                        }
                                    },
                                    maxLines = 4,
                                    textStyle = typography.bodyMedium.copy(color = colorScheme.onSurface),
                                    cursorBrush = SolidColor(colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("input_dofaat_message")
                                )
                            }
                        }

                        // Send Text Button
                        Surface(
                            shape = CircleShape,
                            color = if (textInput.isNotBlank() && !isSending) {
                                colorScheme.primary
                            } else {
                                colorScheme.surfaceVariant
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(enabled = textInput.isNotBlank() && !isSending) {
                                    val draft = textInput
                                    textInput = ""
                                    scope.launch {
                                        isSending = true
                                        chatError = null
                                        val res = repository.sendTextMessage(
                                            groupId = group.id,
                                            senderName = currentUserName,
                                            text = draft
                                        )
                                        isSending = false
                                        res.onFailure { err ->
                                            textInput = draft
                                            chatError = err.localizedMessage ?: "تعذر إرسال الرسالة."
                                        }
                                    }
                                }
                                .testTag("btn_dofaat_send")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isSending) {
                                    CircularProgressIndicator(
                                        color = colorScheme.primary,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "إرسال الرسالة",
                                        tint = if (textInput.isNotBlank()) {
                                            colorScheme.onPrimary
                                        } else {
                                            colorScheme.onSurfaceVariant
                                        },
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
private fun DofaatMessageBubble(
    message: DofaatMessage,
    isMine: Boolean,
    isSenderAdmin: Boolean,
    canDelete: Boolean,
    playbackState: VoicePlaybackUiState,
    onToggleVoicePlay: () -> Unit,
    onDeleteMessage: () -> Unit,
    onReportMessage: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    val bubbleBg = if (isMine) colorScheme.primary else colorScheme.surface
    val bubbleText = if (isMine) colorScheme.onPrimary else colorScheme.onSurface
    val bubbleMeta = if (isMine) colorScheme.onPrimary.copy(alpha = 0.78f) else colorScheme.onSurfaceVariant
    val bubbleShape = if (isMine) {
        RoundedCornerShape(topStart = 20.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
    } else {
        RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.Start else Arrangement.End
    ) {
        Surface(
            shape = bubbleShape,
            color = bubbleBg,
            border = if (isMine) null else BorderStroke(1.dp, colorScheme.outlineVariant),
            shadowElevation = 1.dp,
            modifier = Modifier
                .widthIn(min = 140.dp, max = 310.dp)
                .testTag("msg_bubble_${message.id}")
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                // Sender Name + Admin Tag + Optional Delete Icon
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Text(
                            text = if (isMine) "أنت" else message.senderName,
                            style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (isMine) bubbleMeta else colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isSenderAdmin) {
                            Text(
                                text = "• أدمن",
                                style = typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                color = bubbleMeta
                            )
                        }
                    }

                    if (canDelete) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "حذف الرسالة",
                            tint = bubbleMeta.copy(alpha = 0.85f),
                            modifier = Modifier
                                .size(16.dp)
                                .clickable(onClick = onDeleteMessage)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (message.isVoice) {
                    val isThisPlaying = playbackState.playingMessageId == message.id && playbackState.isPlaying
                    val totalMs = if (isThisPlaying && playbackState.totalDurationMs > 0L) {
                        playbackState.totalDurationMs
                    } else {
                        message.durationMs.coerceAtLeast(1000L)
                    }
                    val currentMs = if (isThisPlaying) playbackState.currentPositionMs else 0L
                    val progress = (currentMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isMine) Color.White.copy(alpha = 0.22f) else colorScheme.primaryContainer,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onToggleVoicePlay)
                                .testTag("btn_play_voice_${message.id}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isThisPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isThisPlaying) "إيقاف الصوت" else "تشغيل الصوت",
                                    tint = if (isMine) Color.White else colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.GraphicEq,
                                    contentDescription = null,
                                    tint = bubbleMeta,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "رسالة صوتية",
                                    style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = bubbleText
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { progress },
                                color = if (isMine) Color.White else colorScheme.primary,
                                trackColor = if (isMine) Color.White.copy(alpha = 0.28f) else colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (isThisPlaying) {
                                    "${formatTimerMs(currentMs)} / ${formatTimerMs(totalMs)}"
                                } else {
                                    formatTimerMs(totalMs)
                                },
                                style = typography.labelSmall.copy(fontSize = 10.sp),
                                color = bubbleMeta
                            )
                        }
                    }
                } else {
                    Text(
                        text = message.text,
                        style = typography.bodyMedium.copy(lineHeight = 21.sp),
                        color = bubbleText
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onReportMessage)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .testTag("btn_report_dofaat_msg_${message.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Flag,
                            contentDescription = "إبلاغ عن الرسالة",
                            tint = bubbleMeta.copy(alpha = 0.85f),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "إبلاغ",
                            style = typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                            color = bubbleMeta.copy(alpha = 0.9f)
                        )
                    }

                    Text(
                        text = formatMessageClock(message.createdAtMillis),
                        style = typography.labelSmall.copy(fontSize = 10.sp),
                        color = bubbleMeta
                    )
                }
            }
        }
    }
}

@Composable
private fun DofaatReportMessageDialog(
    message: DofaatMessage,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onConfirmReport: (String) -> Unit
) {
    var selectedReason by remember(message.id) { mutableStateOf(MODERATION_REPORT_REASONS.first()) }
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Flag,
                        contentDescription = null,
                        tint = colorScheme.error
                    )
                    Text(
                        text = "إبلاغ عن رسالة",
                        style = typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "اختر سبب البلاغ ليتم مراجعته:",
                        style = typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (message.isVoice && message.text.isBlank()) "🎤 رسالة صوتية" else message.text,
                            style = typography.bodySmall,
                            color = colorScheme.onSurface,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        MODERATION_REPORT_REASONS.forEach { reason ->
                            val isSelected = selectedReason == reason
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) {
                                    colorScheme.errorContainer.copy(alpha = 0.55f)
                                } else {
                                    colorScheme.surfaceVariant.copy(alpha = 0.3f)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) colorScheme.error else colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(enabled = !isSubmitting) { selectedReason = reason }
                                    .testTag("option_dofaat_report_reason_$reason")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = { if (!isSubmitting) selectedReason = reason }
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = reason,
                                        style = typography.bodyMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isSubmitting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.error,
                        contentColor = colorScheme.onError
                    ),
                    onClick = { onConfirmReport(selectedReason) },
                    modifier = Modifier.testTag("btn_confirm_dofaat_report")
                ) {
                    Text(if (isSubmitting) "جاري الإرسال..." else "إرسال البلاغ")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isSubmitting,
                    onClick = onDismiss
                ) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
private fun DofaatGroupInfoDialog(
    group: DofaatGroup,
    currentUid: String,
    groupAccent: Color,
    onDismiss: () -> Unit,
    onCopyCode: () -> Unit,
    onLeaveGroup: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AlertDialog(
            onDismissRequest = onDismiss,
            shape = RoundedCornerShape(24.dp),
            containerColor = colorScheme.surface,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = groupAccent.copy(alpha = 0.14f),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(text = group.emoji, fontSize = 22.sp)
                        }
                    }
                    Column {
                        Text(
                            text = group.name,
                            style = typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "${group.memberCount} عضو",
                            style = typography.labelSmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (group.description.isNotBlank()) {
                        Text(
                            text = group.description,
                            style = typography.bodySmall.copy(lineHeight = 20.sp),
                            color = colorScheme.onSurfaceVariant
                        )
                    }

                    // Invite Code Box
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onCopyCode)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "كود الدعوة للانضمام",
                                    style = typography.labelSmall,
                                    color = colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = group.inviteCode,
                                    style = typography.titleMedium.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 2.sp
                                    ),
                                    color = colorScheme.primary
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "نسخ كود الدعوة",
                                tint = colorScheme.primary
                            )
                        }
                    }

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    Text(
                        text = "الأعضاء (${group.members.size})",
                        style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        group.members.values.take(15).forEach { member ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = member.name,
                                    style = typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = colorScheme.onSurface
                                )
                                if (group.isAdmin(member.uid)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Shield,
                                            contentDescription = "أدمن",
                                            tint = groupAccent,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "أدمن",
                                            style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = groupAccent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("إغلاق", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                if (!group.isAdmin(currentUid)) {
                    TextButton(
                        onClick = onLeaveGroup,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_leave_dofaat_group")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = null,
                            tint = colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("مغادرة الجروب", color = colorScheme.error)
                    }
                }
            }
        )
    }
}

private fun formatTimerMs(millis: Long): String {
    val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
    val mins = totalSeconds / 60L
    val secs = totalSeconds % 60L
    return "%02d:%02d".format(mins, secs)
}

private fun formatMessageClock(timestampMillis: Long): String {
    if (timestampMillis <= 0L) return ""
    return runCatching {
        val formatter = SimpleDateFormat("hh:mm a", Locale("ar"))
        formatter.format(Date(timestampMillis))
    }.getOrDefault("")
}
