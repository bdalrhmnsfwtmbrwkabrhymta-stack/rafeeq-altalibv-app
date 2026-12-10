package com.example.ui.screens.english

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * نص إنجليزي بيتنطق:
 * - دوس على أي كلمة تنطقها لوحدها.
 * - لو الصوت شغال، الكلمة اللي بتتنطق بتتظلل (من onRangeStart في محرك الصوت).
 * ده مش تشغيل تلقائي: الصوت بيطلع لما المستخدم يدوس على كلمة أو على زر السماع.
 */
@Composable
fun EnglishSpokenText(
    text: String,
    speak: (String) -> Unit,
    spokenRange: IntRange? = null,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 18.sp,
    fontWeight: FontWeight = FontWeight.SemiBold,
    color: Color = Color(0xFF1E1B4B),
    highlightColor: Color = Color(0xFF7C5CFC),
    textAlign: TextAlign = TextAlign.Start,
    lineHeight: TextUnit = TextUnit.Unspecified
) {
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    val words = remember(text) { wordRanges(text) }
    val annotated = remember(text, spokenRange) {
        buildAnnotatedString {
            append(text)
            val r = spokenRange
            if (r != null && r.first >= 0 && r.last < text.length && r.first <= r.last) {
                addStyle(
                    SpanStyle(
                        color = highlightColor,
                        background = highlightColor.copy(alpha = 0.16f),
                        fontWeight = FontWeight.ExtraBold
                    ),
                    r.first,
                    r.last + 1
                )
            }
        }
    }
    Text(
        text = annotated,
        modifier = modifier.pointerInput(text, words) {
            detectTapGestures { position ->
                val l = layout ?: return@detectTapGestures
                val offset = l.getOffsetForPosition(position)
                val word = words.firstOrNull { offset >= it.first && offset <= it.last }
                if (word != null) speak(text.substring(word.first, word.last + 1))
            }
        },
        fontSize = fontSize,
        fontWeight = fontWeight,
        color = color,
        textAlign = textAlign,
        lineHeight = lineHeight,
        onTextLayout = { layout = it }
    )
}

/** حدود كل كلمة في النص (بداية ونهاية الحروف). */
private fun wordRanges(text: String): List<IntRange> {
    val ranges = mutableListOf<IntRange>()
    var start = -1
    text.forEachIndexed { i, c ->
        if (c.isWhitespace()) {
            if (start >= 0) {
                ranges.add(start until i)
                start = -1
            }
        } else if (start < 0) {
            start = i
        }
    }
    if (start >= 0) ranges.add(start until text.length)
    return ranges
}

/** بيفتح إعدادات النطق في أندرويد عشان المستخدم ينزّل صوت إنجليزي. */
fun openAndroidTtsSettings(context: Context) {
    val candidates = listOf(
        Intent("com.android.settings.TTS_SETTINGS"),
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    )
    for (intent in candidates) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching { context.startActivity(intent) }.isSuccess
        if (ok) return
    }
}

/**
 * بيظهر لما الجهاز مفيهوش صوت إنجليزي: بيقول المطلوب في سطر، وفيه زرار بيفتح الإعدادات.
 */
@Composable
fun MissingVoiceNotice(
    message: String,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFFFFF7ED),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = message,
                fontSize = 12.sp,
                color = Color(0xFF9A3412),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Surface(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFFEA580C)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "إعدادات الصوت",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                }
            }
        }
    }
}
