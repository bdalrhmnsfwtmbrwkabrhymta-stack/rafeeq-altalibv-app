package com.example.ui.screens.onboarding

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Construction
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * جولة أول تشغيل: ٧ بطاقات بتعرّف المستخدم بمميزات التطبيق قبل ما يبدأ.
 *
 * الصور بتتقرا من `assets/tour/` بأسماء ثابتة. **لو الصورة مش موجودة، البطاقة
 * بتتعرض بتصميم بديل أنيق (أيقونة + عنوان + سطر)** — مش كراش ولا فراغ. كده
 * الصور الحقيقية تتحدّث في أي وقت من غير لمس كود.
 */
private data class TourCard(
    val asset: String,
    val title: String,
    val line: String,
    val icon: ImageVector,
    val tint: Color
)

private val TourCards = listOf(
    TourCard(
        asset = "fahim.png",
        title = "فهيم — مساعدك الدراسي",
        line = "اسأله أي سؤال أو صوّر مسألة، وهيشرحها لك خطوة بخطوة على السبورة.",
        icon = Icons.Default.AutoAwesome,
        tint = Color(0xFF1A6FE3)
    ),
    TourCard(
        asset = "exams.png",
        title = "الامتحانات",
        line = "امتحان كامل من ملف PDF أو من موضوع تحدده — بنفس شكل ورقة المدرسة.",
        icon = Icons.Default.Quiz,
        tint = Color(0xFFE11D48)
    ),
    TourCard(
        asset = "home.png",
        title = "يومك كله في شاشة واحدة",
        line = "خطتك، مؤقّت المذاكرة، ومواعيد الأذان — من غير ما تدوّر.",
        icon = Icons.Default.Home,
        tint = Color(0xFF2563EB)
    ),
    TourCard(
        asset = "library.png",
        title = "مكتبتك",
        line = "ملخصات وملفات وكتب مرتبة على موادك.",
        icon = Icons.Default.MenuBook,
        tint = Color(0xFF7C3AED)
    ),
    TourCard(
        asset = "planner.png",
        title = "خطتك الأسبوعية",
        line = "الميدتيرم والفاينال وخطة ليلة الامتحان ومهام اليوم — كله في مكان واحد.",
        icon = Icons.Default.CalendarMonth,
        tint = Color(0xFF334155)
    ),
    TourCard(
        asset = "rooms.png",
        title = "قاعة التحديات",
        line = "ذاكر مع صحابك في قعدة واحدة، واللي يجاوب أسرع يكسب.",
        icon = Icons.Default.Groups,
        tint = Color(0xFF0E9488)
    ),
    TourCard(
        asset = "dofaati.png",
        title = "دفعاتي",
        line = "حصص وواجبات ومتابعة مع مدرّسك في مكان واحد.",
        icon = Icons.Default.School,
        tint = Color(0xFFEA580C)
    ),
    TourCard(
        asset = "tools.png",
        title = "أدوات الملفات",
        line = "دمج وتقسيم وضغط PDF، وتحويل الصور لملفات — كلها على جهازك.",
        icon = Icons.Default.Construction,
        tint = Color(0xFF0891B2)
    ),
    TourCard(
        asset = "quran.png",
        title = "المصحف والأذكار",
        line = "قراءة وتلاوة وأذان — بيشتغل من غير إنترنت.",
        icon = Icons.Default.AutoStories,
        tint = Color(0xFF15803D)
    ),
    TourCard(
        asset = "games.png",
        title = "الألعاب التعليمية",
        line = "تحديات وأسئلة على منهجك — مذاكرة بشكل لعبة.",
        icon = Icons.Default.SportsEsports,
        tint = Color(0xFFB91C1C)
    )
)

@Composable
fun AppTourScreen(onFinish: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { TourCards.size })
    val scope = rememberCoroutineScope()
    val isLast = pagerState.currentPage == TourCards.lastIndex

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC))
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag("app_tour"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(
                onClick = onFinish,
                modifier = Modifier.testTag("app_tour_skip")
            ) {
                Text("تخطي", color = Color(0xFF64748B), fontWeight = FontWeight.SemiBold)
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            TourPage(TourCards[page], page)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Row في RTL بيرصّ من اليمين تلقائيًا: الفهرس ٠ = أقصى اليمين.
            // فمفيش عكس هنا — العكس هو اللي بيخلي المؤشر غلط.
            TourCards.indices.forEach { index ->
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .size(if (index == pagerState.currentPage) 9.dp else 7.dp)
                        .background(
                            if (index == pagerState.currentPage) Color(0xFF2563EB) else Color(0xFFCBD5E1),
                            CircleShape
                        )
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(
                    Color(0xFF2563EB),
                    RoundedCornerShape(28.dp)
                )
                .testTag("app_tour_next")
                .padding(vertical = 0.dp),
            contentAlignment = Alignment.Center
        ) {
            TextButton(
                onClick = {
                    if (isLast) {
                        onFinish()
                    } else {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) {
                Text(
                    text = if (isLast) "يلا نبدأ" else "التالي",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun TourPage(card: TourCard, index: Int) {
    val context = LocalContext.current
    // الصورة الحقيقية لو موجودة في assets/tour — وإلا null ونستخدم التصميم البديل.
    val bitmap: ImageBitmap? = remember(card.asset) {
        runCatching {
            context.assets.open("tour/${card.asset}").use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        }.getOrNull()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // ارتفاع ثابت: الصورة/البديل ما ياخدش الشاشة كلها ويزق العنوان برّه.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 200.dp, max = 260.dp)
                .background(Color.White, RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = card.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 244.dp)
                        .padding(8.dp)
                        .testTag("app_tour_image_$index")
                )
            } else {
                // تصميم بديل: أيقونة كبيرة في دايرة ملوّنة — مش فراغ ومش كراش.
                Box(
                    modifier = Modifier
                        .size(132.dp)
                        .background(card.tint.copy(alpha = 0.12f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = card.icon,
                        contentDescription = null,
                        tint = card.tint,
                        modifier = Modifier.size(64.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = card.title,
            color = Color(0xFF0F172A),
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = card.line,
            color = Color(0xFF475569),
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
        )
    }
}
