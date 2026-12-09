package com.example.ui.screens.publicchat

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.domain.publicchat.PUBLIC_CHAT_MAX_CHARS
import com.example.domain.publicchat.PUBLIC_CHAT_REPORT_REASONS
import com.example.domain.publicchat.PublicChatFirestoreRepository
import com.example.domain.publicchat.PublicChatLocalGuestRepository
import com.example.domain.publicchat.PublicChatMessage
import com.example.domain.publicchat.PublicChatRepository
import com.example.ui.MainViewModel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun AfkarMutallimScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val firebaseUser by viewModel.firebaseUser.collectAsState()
    val userSettings by viewModel.userSettings.collectAsState()
    val isGuestMode by viewModel.isGuestMode.collectAsState()
    val isDebugGuest = com.example.BuildConfig.DEBUG && isGuestMode

    val repository: PublicChatRepository = remember(context.applicationContext, isDebugGuest) {
        if (isDebugGuest) {
            PublicChatLocalGuestRepository.instance
        } else {
            PublicChatFirestoreRepository(context.applicationContext)
        }
    }

    val currentUid = if (isDebugGuest) {
        PublicChatLocalGuestRepository.GUEST_UID
    } else {
        firebaseUser?.uid?.takeIf { it.isNotBlank() }
    }

    val currentUserName = remember(isDebugGuest, userSettings.userName, firebaseUser?.displayName) {
        if (isDebugGuest) {
            userSettings.userName.takeIf { it.isNotBlank() && it != "الطالب المثالي" }
                ?: PublicChatLocalGuestRepository.GUEST_DISPLAY_NAME
        } else {
            userSettings.userName.takeIf { it.isNotBlank() && it != "الطالب المثالي" }
                ?: firebaseUser?.displayName?.takeIf { it.isNotBlank() }
                ?: "طالب مُتعلِّم"
        }
    }

    val currentUserPhotoUrl = remember(isDebugGuest, firebaseUser?.photoUrl) {
        if (isDebugGuest) null else firebaseUser?.photoUrl?.toString()?.takeIf { it.isNotBlank() }
    }

    var messages by remember { mutableStateOf<List<PublicChatMessage>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var textInput by rememberSaveable { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }

    // Moderation report dialog state
    var reportingMessage by remember { mutableStateOf<PublicChatMessage?>(null) }
    var isSubmittingReport by remember { mutableStateOf(false) }

    // Author-only edit & delete dialogs
    var editingMessage by remember { mutableStateOf<PublicChatMessage?>(null) }
    var isMutatingMessage by remember { mutableStateOf(false) }
    var deletingMessage by remember { mutableStateOf<PublicChatMessage?>(null) }

    BackHandler(onBack = onNavigateBack)

    // Real-time stream of latest 100 messages (Firestore when signed in; local in-memory in debug guest mode)
    LaunchedEffect(currentUid, repository) {
        if (currentUid.isNullOrBlank()) {
            messages = emptyList()
            isLoading = false
            errorMessage = "يرجى تسجيل الدخول للمشاركة في «أفكار متعلم»."
            return@LaunchedEffect
        }
        isLoading = true
        errorMessage = null
        repository.observeLatestMessages()
            .catch { err ->
                isLoading = false
                errorMessage = err.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "تعذر تحميل رسائل «أفكار متعلم» حالياً."
            }
            .collect { latest ->
                messages = latest
                isLoading = false
                errorMessage = null
            }
    }

    // Auto-scroll smoothly to newest message
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    // Report Reason Dialog
    reportingMessage?.let { targetMsg ->
        ReportPublicMessageDialog(
            message = targetMsg,
            isSubmitting = isSubmittingReport,
            onDismiss = {
                if (!isSubmittingReport) reportingMessage = null
            },
            onConfirmReport = { selectedReason ->
                scope.launch {
                    isSubmittingReport = true
                    val res = repository.reportMessage(targetMsg, selectedReason)
                    isSubmittingReport = false
                    res.onSuccess {
                        reportingMessage = null
                        val feedback = if (isDebugGuest) {
                            "تم تسجيل البلاغ محلياً في وضع الضيف ($selectedReason)"
                        } else {
                            "تم إرسال البلاغ بنجاح ($selectedReason). شكراً لمساهمتك في أمان المجتمع."
                        }
                        Toast.makeText(context, feedback, Toast.LENGTH_LONG).show()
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

    // Author Edit Dialog
    editingMessage?.let { targetMsg ->
        EditPublicMessageDialog(
            initialText = targetMsg.text,
            isSaving = isMutatingMessage,
            onDismiss = {
                if (!isMutatingMessage) editingMessage = null
            },
            onSave = { updatedText ->
                scope.launch {
                    isMutatingMessage = true
                    val res = repository.editMessage(targetMsg.id, updatedText)
                    isMutatingMessage = false
                    res.onSuccess {
                        editingMessage = null
                        Toast.makeText(context, "تم تعديل الرسالة بنجاح", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.localizedMessage ?: "تعذر تعديل الرسالة.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    // Author Delete Dialog
    deletingMessage?.let { targetMsg ->
        AlertDialog(
            onDismissRequest = {
                if (!isMutatingMessage) deletingMessage = null
            },
            title = {
                Text(
                    text = "حذف الرسالة",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Text(
                    text = "هل أنت متأكد من حذف هذه الرسالة من «أفكار متعلم»؟",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    enabled = !isMutatingMessage,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    onClick = {
                        scope.launch {
                            isMutatingMessage = true
                            val res = repository.deleteMessage(targetMsg.id)
                            isMutatingMessage = false
                            res.onSuccess {
                                deletingMessage = null
                                Toast.makeText(context, "تم حذف الرسالة", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    err.localizedMessage ?: "تعذر حذف الرسالة.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    modifier = Modifier.testTag("btn_confirm_delete_public_msg")
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isMutatingMessage,
                    onClick = { deletingMessage = null }
                ) {
                    Text("إلغاء")
                }
            }
        )
    }

    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.background)
                .statusBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
            ) {
                // Header
                Surface(
                    color = colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onNavigateBack,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("btn_afkar_back_home")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "العودة للرئيسية",
                                    tint = colorScheme.onSurface
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(colorScheme.primary, colorScheme.tertiary)
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Forum,
                                    contentDescription = null,
                                    tint = colorScheme.onPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "أفكار متعلم",
                                    style = typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isDebugGuest) {
                                        "وضع الضيف المحلي • محفوظ على جهازك فقط"
                                    } else {
                                        "شات عام للأفكار والنصائح • نص فقط"
                                    },
                                    style = typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colorScheme.primaryContainer,
                                modifier = Modifier.padding(start = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.TextFields,
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "${messages.size}",
                                        style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }

                        // Compact Text-Only Policy Strip
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colorScheme.primaryContainer.copy(alpha = 0.35f))
                                .padding(horizontal = 16.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lightbulb,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "مساحة حوار نصية فقط لمشاركة أفكار المذاكرة (حتى 1000 حرف، بدون صور أو صوت).",
                                style = typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }

                // Error Banner (if any)
                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        color = colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }

                // Messages Feed
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when {
                        isLoading -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = colorScheme.primary)
                            }
                        }

                        messages.isEmpty() -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = colorScheme.primaryContainer,
                                    modifier = Modifier.size(72.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Lightbulb,
                                            contentDescription = null,
                                            tint = colorScheme.primary,
                                            modifier = Modifier.size(34.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = "لسه مفيش أفكار — اكتب أول فكرة",
                                    style = typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colorScheme.onBackground,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "شارك طريقة مذاكرة، نصيحة تنظيم وقت، أو فكرة مفيدة مع زملائك في مجتمع متعلم.",
                                    style = typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        else -> {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("list_afkar_public_messages")
                            ) {
                                items(messages, key = { it.id }) { msg ->
                                    val isMine = !currentUid.isNullOrBlank() && msg.senderUid == currentUid
                                    PublicChatMessageCard(
                                        message = msg,
                                        isMine = isMine,
                                        onReportClick = { reportingMessage = msg },
                                        onEditClick = { editingMessage = msg },
                                        onDeleteClick = { deletingMessage = msg }
                                    )
                                }
                            }
                        }
                    }
                }

                // Text-Only Composer Bar (Strictly NO Image/Audio Buttons)
                Surface(
                    color = colorScheme.surface,
                    tonalElevation = 4.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = textInput,
                                onValueChange = { incomingText ->
                                    if (incomingText.length <= PUBLIC_CHAT_MAX_CHARS) {
                                        textInput = incomingText
                                    } else {
                                        textInput = incomingText.take(PUBLIC_CHAT_MAX_CHARS)
                                    }
                                },
                                placeholder = {
                                    Text(
                                        text = "اكتب فكرتك أو نصيحتك (نص فقط)...",
                                        style = typography.bodyMedium,
                                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                                    )
                                },
                                maxLines = 4,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences
                                ),
                                shape = RoundedCornerShape(22.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colorScheme.primary,
                                    unfocusedBorderColor = colorScheme.outlineVariant,
                                    focusedContainerColor = colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    unfocusedContainerColor = colorScheme.surfaceVariant.copy(alpha = 0.25f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("input_afkar_public_message")
                            )

                            val canSend = !isSending && textInput.trim().isNotEmpty() && !currentUid.isNullOrBlank()
                            Surface(
                                shape = CircleShape,
                                color = if (canSend) colorScheme.primary else colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = canSend) {
                                        val draft = textInput.trim()
                                        if (draft.isEmpty()) return@clickable
                                        scope.launch {
                                            isSending = true
                                            val res = repository.sendMessage(
                                                senderName = currentUserName,
                                                senderPhotoUrl = currentUserPhotoUrl,
                                                text = draft
                                            )
                                            isSending = false
                                            res.onSuccess {
                                                textInput = ""
                                            }.onFailure { err ->
                                                Toast.makeText(
                                                    context,
                                                    err.localizedMessage ?: "تعذر إرسال الرسالة.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    }
                                    .testTag("btn_send_afkar_public_message")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isSending) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            color = colorScheme.onPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Send,
                                            contentDescription = "إرسال الرسالة",
                                            tint = if (canSend) colorScheme.onPrimary else colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Character Counter Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, start = 8.dp, end = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "الحد الأقصى 1000 حرف • نص فقط",
                                style = typography.labelSmall,
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                            )
                            Text(
                                text = "${textInput.length} / $PUBLIC_CHAT_MAX_CHARS",
                                style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (textInput.length >= 900) {
                                    colorScheme.error
                                } else {
                                    colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PublicChatMessageCard(
    message: PublicChatMessage,
    isMine: Boolean,
    onReportClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    val cardBg = if (isMine) {
        colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        colorScheme.surface
    }
    val borderColor = if (isMine) {
        colorScheme.primary.copy(alpha = 0.35f)
    } else {
        colorScheme.outlineVariant.copy(alpha = 0.65f)
    }

    val timeLabel = remember(message.createdAtMillis) {
        formatPublicChatTimestamp(message.createdAtMillis)
    }
    val senderInitial = remember(message.senderName) {
        message.senderName.trim().firstOrNull()?.toString() ?: "م"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cardBg,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = if (isMine) 0.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("card_public_msg_${message.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            // Sender Header Row (Avatar + Name + Time)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Sender Avatar (Optional Photo URL via Coil or Initials Badge)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            if (isMine) colorScheme.primary else colorScheme.secondaryContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (!message.senderPhotoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = message.senderPhotoUrl,
                            contentDescription = "صورة ${message.senderName}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                        )
                    } else {
                        Text(
                            text = senderInitial,
                            style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = if (isMine) colorScheme.onPrimary else colorScheme.onSecondaryContainer
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = message.senderName.ifBlank { "طالب مُتعلِّم" },
                            style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isMine) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = colorScheme.primary.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "أنت",
                                    style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = timeLabel,
                        style = typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(9.dp))

            // Message Text Body
            Text(
                text = message.text,
                style = typography.bodyMedium.copy(lineHeight = 23.sp),
                color = colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f))

            // Action Row: Always includes 'إبلاغ' button on every message, plus Author-Only Edit & Delete
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Report Button on EVERY message (minimum 48dp touch target)
                TextButton(
                    onClick = onReportClick,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("btn_report_public_msg_${message.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Flag,
                        contentDescription = "إبلاغ عن الرسالة",
                        tint = colorScheme.error.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "إبلاغ",
                        style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colorScheme.error.copy(alpha = 0.85f)
                    )
                }

                if (isMine) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        TextButton(
                            onClick = onEditClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("btn_edit_public_msg_${message.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "تعديل الرسالة",
                                tint = colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "تعديل",
                                style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colorScheme.primary
                            )
                        }

                        TextButton(
                            onClick = onDeleteClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("btn_delete_public_msg_${message.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "حذف الرسالة",
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "حذف",
                                style = typography.labelMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportPublicMessageDialog(
    message: PublicChatMessage,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onConfirmReport: (String) -> Unit
) {
    var selectedReason by remember(message.id) { mutableStateOf(PUBLIC_CHAT_REPORT_REASONS.first()) }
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
                            text = message.text,
                            style = typography.bodySmall,
                            color = colorScheme.onSurface,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PUBLIC_CHAT_REPORT_REASONS.forEach { reason ->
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
                                    .testTag("option_report_reason_$reason")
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
                    modifier = Modifier.testTag("btn_submit_public_report")
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = colorScheme.onError,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("إرسال البلاغ")
                }
            },
            dismissButton = {
                OutlinedButton(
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
private fun EditPublicMessageDialog(
    initialText: String,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var draft by remember(initialText) { mutableStateOf(initialText) }
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(
                    text = "تعديل الرسالة",
                    style = typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { incoming ->
                            draft = incoming.take(PUBLIC_CHAT_MAX_CHARS)
                        },
                        maxLines = 5,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_edit_public_message")
                    )
                    Text(
                        text = "${draft.length} / $PUBLIC_CHAT_MAX_CHARS",
                        style = typography.labelSmall,
                        color = if (draft.length >= 900) colorScheme.error else colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.End)
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isSaving && draft.trim().isNotEmpty(),
                    onClick = { onSave(draft.trim()) },
                    modifier = Modifier.testTag("btn_save_edit_public_message")
                ) {
                    Text("حفظ")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isSaving,
                    onClick = onDismiss
                ) {
                    Text("إلغاء")
                }
            }
        )
    }
}

private fun formatPublicChatTimestamp(millis: Long): String {
    if (millis <= 0L) return "الآن"
    val calNow = Calendar.getInstance()
    val calMsg = Calendar.getInstance().apply { timeInMillis = millis }
    val timeFmt = SimpleDateFormat("hh:mm a", Locale("ar"))
    val timePart = timeFmt.format(Date(millis))
    return if (
        calNow.get(Calendar.YEAR) == calMsg.get(Calendar.YEAR) &&
        calNow.get(Calendar.DAY_OF_YEAR) == calMsg.get(Calendar.DAY_OF_YEAR)
    ) {
        timePart
    } else {
        val dateFmt = SimpleDateFormat("dd MMM", Locale("ar"))
        "${dateFmt.format(Date(millis))} • $timePart"
    }
}
