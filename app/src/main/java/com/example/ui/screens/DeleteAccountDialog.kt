package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.account.AccountDeletionRepository
import kotlinx.coroutines.launch

/**
 * تأكيد حذف الحساب: المستخدم بيكتب كلمة «حذف» بنفسه، وبعدها بنعلّم الطلب على السيرفر،
 * بنمسح البيانات المحلية، وبنخرج. مفيش حذف حقيقي بيحصل من العميل.
 */
@Composable
fun DeleteAccountDialog(
    uid: String,
    onDismiss: () -> Unit,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (done) "اتطلب حذف الحساب" else "حذف الحساب") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (done) {
                    Text("اتطلب حذف حسابك واتمسحت بياناتك من الجهاز، وخرجت من الحساب. الحذف الكامل بيتم على السيرفر خلال ٣٠ يوم.")
                } else {
                    Text("هيتشال حسابك وبياناتك: الدفعات، منشوراتك، ملفاتك وتسجيلاتك. الحذف نهائي ومش ممكن الرجوع فيه.")
                    Text("اكتب كلمة «حذف» للتأكيد:")
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { typed = it; error = null },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_delete_account_confirm")
                    )
                    error?.let { Text(it) }
                }
            }
        },
        confirmButton = {
            if (done) {
                TextButton(onClick = { onDismiss(); onSignedOut() }) { Text("تم") }
            } else {
                TextButton(
                    enabled = typed.trim() == "حذف" && !busy,
                    modifier = Modifier.testTag("btn_delete_account_confirm"),
                    onClick = {
                        busy = true
                        scope.launch {
                            val res = AccountDeletionRepository.requestDeletion(uid)
                            res.onSuccess {
                                AccountDeletionRepository.deleteLocalData(context)
                                AccountDeletionRepository.signOut()
                                done = true
                            }.onFailure { error = it.localizedMessage ?: "تعذر تنفيذ الطلب" }
                            busy = false
                        }
                    }
                ) { Text(if (busy) "جاري التنفيذ..." else "احذف حسابي") }
            }
        },
        dismissButton = {
            if (!done) TextButton(onClick = onDismiss, enabled = !busy) { Text("إلغاء") }
        }
    )
}
