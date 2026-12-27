package com.hawas.study.dofaati.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * حالة «السيرفر مش متاح» — نص واضح وزر إعادة محاولة.
 *
 * قبل كده فشل الشبكة كان بيطلع توست بيختفي أو شاشة فاضية، والمراجع في جوجل
 * بلاي يفتح الدفعات ويلاقي التطبيق مكسور لو اللابتوب نايم. الحالة دي بتقول
 * للمستخدم إن المشكلة في السيرفر مش في التطبيق، وبتديه طريق يجرّب تاني.
 */
@Composable
fun ServerUnavailableCard(
    message: String? = null,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFFFEF3C7), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("server_unavailable_card"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "السيرفر مش متاح دلوقتي",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF92400E)
        )
        Text(
            text = message?.takeIf { it.isNotBlank() }
                ?: "الدفعات والشات محتاجين اتصال بالسيرفر. اتأكد من النت وجرّب تاني.",
            fontSize = 12.5.sp,
            color = Color(0xFF92400E)
        )
        if (onRetry != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onRetry, modifier = Modifier.testTag("server_unavailable_retry")) {
                    Text("جرّب تاني", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF92400E))
                }
            }
        }
    }
}
