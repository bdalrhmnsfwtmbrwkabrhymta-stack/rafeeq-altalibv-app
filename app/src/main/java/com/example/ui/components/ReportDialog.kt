package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.admin.MODERATION_REPORT_REASONS
import com.example.domain.admin.ModerationHelper
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import com.hawas.study.dofaati.data.CloudErrorMessages

/**
 * دايلوج الإبلاغ: أسباب جاهزة من `MODERATION_REPORT_REASONS`، وبيستخدم
 * `ModerationHelper.submitReport` اللي بيطابق قواعد Firestore (منع التكرار).
 */
@Composable
fun ReportDialog(
    chatId: String,
    chatName: String,
    messageCollection: String,
    messageId: String,
    messageText: String,
    reportedUid: String,
    reportedName: String,
    reporterUid: String,
    reporterName: String,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf(MODERATION_REPORT_REASONS.first()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        modifier = Modifier.testTag("dlg_report"),
        title = { Text(if (done) "تم الإبلاغ" else "إبلاغ عن المحتوى") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (done) {
                    Text(message ?: "وصلنا بلاغك وهيراجعه فريق الإدارة.")
                } else {
                    Text("اختار سبب الإبلاغ:")
                    MODERATION_REPORT_REASONS.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(selected = reason == option, onClick = { reason = option }),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = reason == option, onClick = { reason = option })
                            Text(option)
                        }
                    }
                    message?.let { Text(it) }
                }
            }
        },
        confirmButton = {
            if (done) {
                TextButton(onClick = onDismiss) { Text("تم") }
            } else {
                TextButton(
                    enabled = !busy,
                    modifier = Modifier.testTag("btn_report_send"),
                    onClick = {
                        busy = true
                        scope.launch {
                            ModerationHelper.submitReport(
                                db = FirebaseFirestore.getInstance(),
                                chatId = chatId,
                                chatName = chatName,
                                messageCollection = messageCollection,
                                messageId = messageId,
                                messageText = messageText,
                                reportedUid = reportedUid,
                                reportedName = reportedName,
                                reporterUid = reporterUid,
                                reporterName = reporterName,
                                reason = reason
                            ).onSuccess {
                                done = true
                                message = "وصلنا بلاغك وهيراجعه فريق الإدارة."
                            }.onFailure { err ->
                                message = CloudErrorMessages.forThrowableOr(err, "تعذر إرسال البلاغ.")
                            }
                            busy = false
                        }
                    }
                ) { Text(if (busy) "جاري الإرسال..." else "أرسل البلاغ") }
            }
        },
        dismissButton = {
            if (!done) TextButton(onClick = onDismiss, enabled = !busy) { Text("إلغاء") }
        }
    )
}
