package com.example.ui.screens.admin

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.admin.AdminChatKind
import com.example.domain.admin.AdminChatMessage
import com.example.domain.admin.AdminChatSummary
import com.example.domain.admin.AdminRepository
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import com.hawas.study.dofaati.data.CloudErrorMessages
import com.example.data.prayer.arabicDigits

/**
 * Full-screen Admin Chat Inspector allowing verified admins to read messages in any chat
 * and soft-delete any message (`isDeleted = true, deletedBy, deletedAt`) or ban its sender.
 */
@Composable
fun AdminChatInspectorScreen(
    chat: AdminChatSummary,
    adminUid: String,
    repository: AdminRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var messages by remember { mutableStateOf<List<AdminChatMessage>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isMutating by remember { mutableStateOf(false) }
    var composerText by remember { mutableStateOf("") }
    var isSendingMessage by remember { mutableStateOf(false) }

    var pendingDeleteMsg by remember { mutableStateOf<AdminChatMessage?>(null) }
    var pendingBanMsg by remember { mutableStateOf<AdminChatMessage?>(null) }

    BackHandler(onBack = onBack)

    LaunchedEffect(chat.id, chat.kind, repository) {
        isLoading = true
        errorMessage = null
        repository.observeChatMessages(chat.id, chat.kind)
            .catch { err ->
                isLoading = false
                errorMessage = CloudErrorMessages.forThrowableOr(err, "تعذر تحميل رسائل المحادثة.")
            }
            .collect { latest ->
                messages = latest
                isLoading = false
            }
    }

    // Soft-Delete Confirmation Dialog
    pendingDeleteMsg?.let { target ->
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            AlertDialog(
                onDismissRequest = { if (!isMutating) pendingDeleteMsg = null },
                title = { Text("حذف الرسالة", fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        text = "سيتم إخفاء هذه الرسالة فورًا من شاشة جميع المستخدمين مع حفظ سجل الحذف الإداري.",
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                confirmButton = {
                    Button(
                        enabled = !isMutating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        onClick = {
                            scope.launch {
                                isMutating = true
                                val res = repository.softDeleteMessage(
                                    chatId = chat.id,
                                    kind = chat.kind,
                                    messageId = target.id,
                                    adminUid = adminUid
                                )
                                isMutating = false
                                res.onSuccess {
                                    pendingDeleteMsg = null
                                    Toast.makeText(context, "تم حذف الرسالة وإخفاؤها فورًا", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    errorMessage = CloudErrorMessages.forThrowableOr(err, "تعذر حذف الرسالة.")
                                }
                            }
                        },
                        modifier = Modifier.testTag("btn_confirm_admin_soft_delete")
                    ) {
                        Text("تأكيد الحذف")
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !isMutating,
                        onClick = { pendingDeleteMsg = null }
                    ) {
                        Text("إلغاء")
                    }
                }
            )
        }
    }

    // Quick Ban Sender Confirmation Dialog
    pendingBanMsg?.let { target ->
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            AlertDialog(
                onDismissRequest = { if (!isMutating) pendingBanMsg = null },
                title = { Text("حظر المرسل من الإرسال", fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        text = "هل تريد حظر «${target.senderName}» من الإرسال في جميع محادثات التطبيق؟",
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                confirmButton = {
                    Button(
                        enabled = !isMutating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        onClick = {
                            scope.launch {
                                isMutating = true
                                val res = repository.banUser(
                                    targetUid = target.senderUid,
                                    displayName = target.senderName,
                                    reason = "مخالفة في محادثة ${chat.name}",
                                    adminUid = adminUid
                                )
                                isMutating = false
                                res.onSuccess {
                                    pendingBanMsg = null
                                    Toast.makeText(context, "تم حظر المرسل بنجاح", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    errorMessage = CloudErrorMessages.forThrowableOr(err, "تعذر حظر المرسل.")
                                }
                            }
                        }
                    ) {
                        Text("حظر المرسل")
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !isMutating,
                        onClick = { pendingBanMsg = null }
                    ) {
                        Text("إلغاء")
                    }
                }
            )
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 820.dp)
            ) {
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
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_admin_inspector_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "رجوع لقائمة المحادثات",
                                tint = colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = chat.emoji, fontSize = 22.sp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = chat.name,
                                style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${chat.kind.labelAr} • ${arabicDigits(messages.count { !it.isDeleted })} رسالة نشطة",
                                style = typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        color = colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = typography.bodySmall,
                            color = colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        isLoading -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = colorScheme.primary)
                            }
                        }

                        messages.isEmpty() -> {
                            AdminEmptyPlaceholder(
                                icon = Icons.Default.Forum,
                                title = "لا توجد رسائل في هذه المحادثة بعد",
                                subtitle = "لم يتم إرسال أي رسائل هنا حتى الآن."
                            )
                        }

                        else -> {
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(messages, key = { it.id }) { msg ->
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = if (msg.isDeleted) {
                                            colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                        } else {
                                            colorScheme.surface
                                        },
                                        border = BorderStroke(
                                            1.dp,
                                            if (msg.isDeleted) colorScheme.outlineVariant.copy(alpha = 0.4f)
                                            else colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("admin_msg_${msg.id}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = msg.senderName,
                                                    style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                    color = colorScheme.primary
                                                )
                                                Text(
                                                    text = formatAdminDateTime(msg.createdAtMillis),
                                                    style = typography.labelSmall,
                                                    color = colorScheme.onSurfaceVariant
                                                )
                                            }

                                            if (msg.isDeleted) {
                                                Text(
                                                    text = "تم حذف هذه الرسالة إداريًا (مخفية عن المستخدمين)",
                                                    style = typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                                                    color = colorScheme.error
                                                )
                                                Text(
                                                    text = "النص الأصلي: ${msg.text}",
                                                    style = typography.labelSmall,
                                                    color = colorScheme.onSurfaceVariant
                                                )
                                            } else {
                                                Text(
                                                    text = msg.text,
                                                    style = typography.bodyMedium,
                                                    color = colorScheme.onSurface
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f))
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.End,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    if (msg.senderUid.isNotBlank() && msg.senderUid != adminUid) {
                                                        TextButton(
                                                            enabled = !isMutating,
                                                            onClick = { pendingBanMsg = msg },
                                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Block,
                                                                contentDescription = null,
                                                                tint = colorScheme.error,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                            Text(
                                                                "حظر المرسل",
                                                                color = colorScheme.error,
                                                                style = typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                                            )
                                                        }
                                                    }

                                                    TextButton(
                                                        enabled = !isMutating,
                                                        onClick = { pendingDeleteMsg = msg },
                                                        modifier = Modifier
                                                            .defaultMinSize(minHeight = 48.dp)
                                                            .testTag("btn_admin_soft_delete_${msg.id}")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.DeleteOutline,
                                                            contentDescription = null,
                                                            tint = colorScheme.error,
                                                            modifier = Modifier.size(17.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(
                                                            "حذف الرسالة",
                                                            color = colorScheme.error,
                                                            style = typography.labelSmall.copy(fontWeight = FontWeight.Bold)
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
                if (chat.kind == AdminChatKind.PUBLIC_CHAT) {
                    Surface(
                        color = colorScheme.surface,
                        shadowElevation = 6.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = composerText,
                                onValueChange = { composerText = it.take(1000) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_public_chat_input"),
                                placeholder = {
                                    Text(
                                        text = "اكتب رسالة كمشرف في أفكار متعلم…",
                                        style = typography.bodySmall
                                    )
                                },
                                maxLines = 4,
                                shape = RoundedCornerShape(14.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    val body = composerText.trim()
                                    if (body.isEmpty() || isSendingMessage) return@Button
                                    scope.launch {
                                        isSendingMessage = true
                                        repository.postPublicChatMessage(body, "المشرف")
                                            .onSuccess {
                                                composerText = ""
                                                Toast.makeText(context, "تم نشر الرسالة", Toast.LENGTH_SHORT).show()
                                            }
                                            .onFailure { err ->
                                                errorMessage = CloudErrorMessages.forThrowableOr(err, "تعذر إرسال الرسالة.")
                                            }
                                        isSendingMessage = false
                                    }
                                },
                                enabled = composerText.isNotBlank() && !isSendingMessage,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("admin_public_chat_send")
                            ) {
                                Text(if (isSendingMessage) "…" else "إرسال")
                            }
                        }
                    }
                }
                }
            }
        }
    }
}
