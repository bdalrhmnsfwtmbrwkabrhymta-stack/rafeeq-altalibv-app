package com.example.ui.screens.privacy

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*

private data class PolicySection(val title: String, val body: String)

private val POLICY_SECTIONS = listOf(
    PolicySection(
        "إيه اللي بنحفظه",
        "اسمك وبيانات حسابك (بريد أو رقم تليجرام/واتساب لو ربطتهم)، وخطتك الدراسية ونتائجك، والملفات اللي ترفعها عشان فهيم يشرحها."
    ),
    PolicySection(
        "فين بنحفظه",
        "بياناتك بتتحفظ في حسابك على الخدمة السحابية (قاعدة بيانات Google) ومرتبطة بحسابك، مش على سيرفر خاص بينا."
    ),
    PolicySection(
        "مين يشوفه",
        "إنت لوحدك. رسايل «دفعات» و«أفكار متعلم» بيشوفها أعضاء الدفعة أو المجتمع اللي كتبت فيها بس."
    ),
    PolicySection(
        "الذكاء الاصطناعي",
        "لما تسأل فهيم، نص سؤالك بيتبعت لموديل Gemini عشان يجاوب. مش بنستخدم أسئلتك للإعلانات، ومش بنبيع بياناتك."
    ),
    PolicySection(
        "حذف بياناتك",
        "تقدر تطلب حذف حسابك وبياناتك من شاشة الحساب أو من «مشكلة أو اقتراح»، وبنحذفها خلال أيام قليلة."
    ),
    PolicySection(
        "الأذونات",
        "أذونات الميكروفون والكاميرا والإشعارات بتتطلب بس لما تستخدم الميزة اللي محتاجاها، وتقدر تقفلها من إعدادات الجهاز."
    )
)

@Composable
fun PrivacyPolicyScreen(onNavigateBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(PastelBlue, Color.White)))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "سياسة الخصوصية",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable { onNavigateBack() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowForward,
                    contentDescription = "رجوع",
                    tint = TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            POLICY_SECTIONS.forEach { section ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = section.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldPrimary
                    )
                    Text(
                        text = section.body,
                        fontSize = 13.sp,
                        color = TextSecondary,
                        lineHeight = 21.sp
                    )
                }
            }

            Text(
                text = "آخر تحديث: ديسمبر 2026",
                fontSize = 11.sp,
                color = TextMuted,
                modifier = Modifier.padding(bottom = 20.dp)
            )
        }
    }
}
