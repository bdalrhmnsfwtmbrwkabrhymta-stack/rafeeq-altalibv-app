package com.example.domain.pomodoro

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * إفصاح إمكانية الوصول (شرط سياسة Google Play): المستخدم لازم يشوف بالظبط
 * الخدمة بتقرا إيه وبيعمل إيه قبل ما نفتح إعدادات النظام — بموافقة صريحة.
 */
@Composable
fun AccessibilityDisclosureDialog(
    onAgree: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("dlg_accessibility_disclosure"),
        title = { Text("إذن إمكانية الوصول") },
        text = {
            Text(
                "عشان نقفل التطبيقات المشتتة أثناء جلسة المذاكرة، متعلم محتاج إذن إمكانية الوصول.\n" +
                    "الخدمة بتقرا اسم التطبيق المفتوح على شاشتك بس، وبتقفل التطبيقات اللي إنت اخترتها.\n" +
                    "مفيش أي محتوى شاشة بيتخزن أو بيتبعت. تقدر تقفلها في أي وقت من إعدادات الجهاز."
            )
        },
        confirmButton = {
            TextButton(
                onClick = onAgree,
                modifier = Modifier.testTag("btn_accessibility_agree")
            ) { Text("أوافق وأفتح الإعدادات") }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("btn_accessibility_not_now")
            ) { Text("مش دلوقتي") }
        }
    )
}
