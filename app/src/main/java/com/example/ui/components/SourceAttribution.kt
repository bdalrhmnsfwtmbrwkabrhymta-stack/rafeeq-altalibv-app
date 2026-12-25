package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * إسناد المصادر اللي جوه التطبيق.
 *
 * جوجل بتطلب إن أي محتوى من طرف تالت يبقى مصدره وترخيصه واضح للمستخدم، مش مدفون في ملف.
 * الكومبوزابلز دي بتتعرض كدايالوج من أي شاشة بسطر واحد:
 *
 *   var showMushafSource by remember { mutableStateOf(false) }
 *   if (showMushafSource) MushafAttributionDialog { showMushafSource = false }
 *
 * والنصوص هنا مطابقة لـ`NOTICE.md` و`assets/licenses/third_party.json`.
 */
data class AttributionItem(
    val label: String,
    val value: String,
    val url: String = ""
)

@Composable
fun AttributionDialog(
    title: String,
    items: List<AttributionItem>,
    footnote: String = "",
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("تمام") }
        },
        title = {
            Text(text = title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                items.forEach { item ->
                    Text(
                        text = item.label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = item.value,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (item.url.isNotBlank()) {
                        Text(
                            text = item.url,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(item.url))
                                        )
                                    }
                                }
                                .padding(vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
                if (footnote.isNotBlank()) {
                    Text(
                        text = footnote,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        }
    )
}

/** إسناد نص المصحف — تحطه شاشة المصحف وشاشة الفهرس. */
@Composable
fun MushafAttributionDialog(onDismiss: () -> Unit) {
    AttributionDialog(
        title = "مصدر نص المصحف وترخيصه",
        items = listOf(
            AttributionItem(
                label = "النص",
                value = "نص القرآن الكريم (الرسم العثماني) من مشروع تنزيل — Tanzil Project، الإصدار 1.1 (فبراير 2021)."
            ),
            AttributionItem(
                label = "الترخيص",
                value = "Creative Commons Attribution 3.0 (CC BY 3.0): يسمح بالاستخدام والنسخ والتوزيع مع ذكر المصدر، والنص لم يُعدّل."
            ),
            AttributionItem(
                label = "المصدر",
                value = "tanzil.net — حقوق النشر (C) 2007-2021 Tanzil Project",
                url = "https://tanzil.net"
            )
        ),
        footnote = "باقي التراخيص والمصادر في شاشة «التراخيص مفتوحة المصدر».",
        onDismiss = onDismiss
    )
}

/** إسناد التلاوات — تحطه شاشة الاستماع/التلاوات. */
@Composable
fun RecitationAttributionDialog(onDismiss: () -> Unit) {
    AttributionDialog(
        title = "مصدر التلاوات",
        items = listOf(
            AttributionItem(
                label = "التلاوات",
                value = "بث من AlQuran Cloud و EveryAyah — أصوات الشيخ مشاري راشد العفاسي والشيخ محمد صديق المنشاوي."
            ),
            AttributionItem(
                label = "الشروط",
                value = "الخدمة مجانية بدون مفتاح، والتلاوات متاحة للاستخدام الشخصي والتعليمي مع ذكر القارئ."
            ),
            AttributionItem(
                label = "المصدر",
                value = "alquran.cloud — Islamic Network",
                url = "https://alquran.cloud/terms-and-conditions"
            )
        ),
        footnote = "التلاوات ملك قرّائها، وحقوق النشر محفوظة لهم.",
        onDismiss = onDismiss
    )
}

/** إسناد المواقيت والقبلة — تحطه شاشة الصلاة. */
@Composable
fun PrayerTimesAttributionDialog(onDismiss: () -> Unit) {
    AttributionDialog(
        title = "مصدر مواقيت الصلاة",
        items = listOf(
            AttributionItem(
                label = "الحساب",
                value = "المواقيت تُحسب على الجهاز بمكتبة Adhan (ترخيص MIT)، وبعض الحالات تُطلب من واجهة AlAdhan."
            ),
            AttributionItem(
                label = "الشروط",
                value = "خدمة Islamic Network مجانية بدون مفتاح، مع الإسناد واحترام حدود الطلبات."
            ),
            AttributionItem(
                label = "المصدر",
                value = "aladhan.com",
                url = "https://aladhan.com/prayer-times-api"
            ),
            AttributionItem(
                label = "ملاحظة",
                value = "المواقيت إرشادية، وبتفرق دقايق عن تقويم مسجدك حسب طريقة الحساب."
            )
        ),
        onDismiss = onDismiss
    )
}
