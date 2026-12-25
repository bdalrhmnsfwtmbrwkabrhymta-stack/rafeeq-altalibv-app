package com.example.ui.components

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight

/**
 * إفصاح قبل طلب إذن حسّاس (كاميرا/ميكروفون).
 *
 * سياسة جوجل بتطلب إن التطبيق يشرح للمستخدم قبل ما يطلب الإذن نفسه، مرة واحدة على الأقل.
 * الدالة دي بترجّع لامبدا بنستخدمها بدل `launcher.launch(permission)`:
 * أول مرة بتفتح الدايالوج، وبعد ما المستخدم يوافق بتنادي الـlauncher الأصلي.
 *
 * الاستخدام:
 *   val askCamera = permissionWithDisclosure(cameraLauncher, Manifest.permission.CAMERA)
 *   ... askCamera() بدل cameraLauncher.launch(Manifest.permission.CAMERA)
 */
@Composable
fun permissionWithDisclosure(
    launcher: ActivityResultLauncher<String>,
    permission: String,
    title: String = if (permission == android.Manifest.permission.RECORD_AUDIO) "إذن الميكروفون" else "إذن الكاميرا",
    body: String = defaultDisclosureBody(permission),
    confirmLabel: String = "متابعة",
    dismissLabel: String = "مش دلوقتي"
): () -> Unit {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    var show by remember { mutableStateOf(false) }
    var seen by remember { mutableStateOf(prefs.getBoolean(permission, false)) }

    if (show) {
        AlertDialog(
            onDismissRequest = { show = false },
            title = { Text(text = title, fontWeight = FontWeight.Bold) },
            text = { Text(text = body) },
            confirmButton = {
                TextButton(onClick = {
                    prefs.edit().putBoolean(permission, true).apply()
                    seen = true
                    show = false
                    launcher.launch(permission)
                }) { Text(confirmLabel) }
            },
            dismissButton = {
                TextButton(onClick = { show = false }) { Text(dismissLabel) }
            }
        )
    }

    return {
        if (seen) {
            launcher.launch(permission)
        } else {
            show = true
        }
    }
}

private const val PREFS_NAME = "permission_disclosures"

private fun defaultDisclosureBody(permission: String): String = when (permission) {
    android.Manifest.permission.RECORD_AUDIO ->
        "الميكروفون بيشتغل بس لما تدوس زرار التسجيل بنفسك: رسالة صوتية، تسجيل محاضرة، أو كلام مع فهيم. " +
            "التسجيل بيتحوّل لنص أو بيتبعت للدفعة اللي تختارها، وبيتوقف أول ما توقف التسجيل."
    else ->
        "الكاميرا بتشتغل بس لما تختار تصوّر بنفسك: صفحة كتاب، ورقة تحوّلها لنص، أو باركود. " +
            "الصورة بتفضل في جهازك أو بتتحوّل لنص، ومفيش تصوير من غير ما تدوس."
}

/** نسخة للاستخدام جوه composable لما مفيش launcher جاهز. */
@Composable
fun permissionWithDisclosure(
    permission: String,
    onResult: (Boolean) -> Unit,
    title: String = if (permission == android.Manifest.permission.RECORD_AUDIO) "إذن الميكروفون" else "إذن الكاميرا",
    body: String = defaultDisclosureBody(permission)
): () -> Unit {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> onResult(granted) }
    return permissionWithDisclosure(
        launcher = launcher,
        permission = permission,
        title = title,
        body = body
    )
}
