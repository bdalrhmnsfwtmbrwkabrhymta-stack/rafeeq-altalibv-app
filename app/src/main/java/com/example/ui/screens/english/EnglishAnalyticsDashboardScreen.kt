package com.example.ui.screens.english

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.english.EnglishA1Curriculum
import com.example.domain.english.EnglishLevelCategory
import com.example.domain.english.EnglishProfile
import com.example.domain.english.EnglishProgressRepository
import com.example.data.prayer.arabicDigits

/**
 * لوحة المتابعة: كل رقم هنا مقروء من تقدم الطالب المحفوظ على السيرفر أو من
 * خريطة القواعد المحفوظة على الجهاز. مفيش رسم بياني مزوّق ولا شارة بتتفتح لوحدها.
 */

private val Ink = Color(0xFF1E1B4B)
private val Muted = Color(0xFF64748B)
private val Accent = Color(0xFF7C5CFC)
private val AccentSoft = Color(0xFFEDE9FE)
private val Good = Color(0xFF0F7A54)

private const val GRAMMAR_PREFS = "english_grammar_progress"
private const val GRAMMAR_KEY = "mastered_topics"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnglishAnalyticsDashboardScreen(
    userLevelCode: Int,
    onNavigateBack: () -> Unit,
    onStartPlacementTest: () -> Unit,
    onOpenLesson: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val repository = remember(context) { EnglishProgressRepository(context) }
    var profile by remember { mutableStateOf<EnglishProfile?>(null) }
    var masteredGrammar by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        profile = repository.loadProfile()
        masteredGrammar = context
            .getSharedPreferences(GRAMMAR_PREFS, Context.MODE_PRIVATE)
            .getStringSet(GRAMMAR_KEY, emptySet())
            ?.size ?: 0
        loading = false
    }

    val purpleGradient = Brush.verticalGradient(
        colors = listOf(Color(0xFFF9F7FF), Color(0xFFF4F0FF), Color(0xFFFFFFFF))
    )

    val levelCode = profile?.levelCode ?: userLevelCode
    val level = EnglishLevelCategory.values().firstOrNull { it.code == levelCode }
    val completedIds = profile?.completedLessonIds?.toSet() ?: emptySet()
    val nextLesson = EnglishA1Curriculum.UNITS
        .flatMap { it.lessons }
        .firstOrNull { it.id !in completedIds }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "لوحة المتابعة",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Black,
                            color = Ink,
                            modifier = Modifier.padding(end = 40.dp)
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Ink
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFFF9F7FF))
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(purpleGradient)
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "مستواك",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Accent
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (loading) "بجيب بياناتك..." else (level?.nameAr ?: "لسه محددتش مستواك"),
                            fontSize = 19.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.Black,
                            color = Ink
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = when {
                                loading -> ""
                                profile == null -> "اعمل اختبار تحديد المستوى عشان نعرف نبدأ منين."
                                else -> "نتيجة الاختبار ${profile?.overallPercentage ?: 0}٪ • ${profile?.totalCorrect ?: 0} صح من ${profile?.totalQuestions ?: 0} سؤال"
                            },
                            fontSize = 13.5.sp,
                            lineHeight = 24.sp,
                            color = Muted
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Accent)
                                .clickable { onStartPlacementTest() }
                                .padding(horizontal = 22.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = if (profile == null) "ابدأ اختبار تحديد المستوى" else "أعد اختبار تحديد المستوى",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    text = "أرقامك",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Black,
                    color = Ink,
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(
                        title = "دروس خلصتها",
                        value = "${profile?.lessonsCompleted ?: 0}",
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        title = "تمارين اتجاوبت",
                        value = "${profile?.exercisesDone ?: 0}",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(
                        title = "إجابات صح",
                        value = "${profile?.correctAnswers ?: 0}",
                        valueColor = Good,
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        title = "أخطاء لسه بتتذاكر",
                        value = "${profile?.mistakesOpen ?: 0}",
                        valueColor = Color(0xFFB91C1C),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(
                        title = "جمل مستحقة للمراجعة",
                        value = "${profile?.reviewDue ?: 0}",
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        title = "قواعد متقنة",
                        value = "$masteredGrammar من ${arabicDigits(englishGrammarTopics.size)}",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (nextLesson != null) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenLesson(nextLesson.id) },
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, Accent)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Accent
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "الدرس اللي بعده",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Accent
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = nextLesson.title,
                                fontSize = 17.sp,
                                lineHeight = 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = Ink
                            )
                            Text(
                                text = "${nextLesson.minutes} دقايق • ${arabicDigits(nextLesson.slides.size)} خطوات",
                                fontSize = 13.sp,
                                lineHeight = 22.sp,
                                color = Muted
                            )
                        }
                    }
                }
            } else {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Good
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "خلصت كل دروس A1 المتاحة. راجع من مسار التعلم.",
                                fontSize = 14.sp,
                                lineHeight = 24.sp,
                                color = Ink
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    text = "المستويات من A2 وطالع لسه مش موجودة في التطبيق. لما تخلص A1 هنقولك أول ما تفتح.",
                    fontSize = 12.5.sp,
                    lineHeight = 22.sp,
                    color = Muted,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun StatCard(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Ink
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = value,
                fontSize = 22.sp,
                fontWeight = FontWeight.Black,
                color = valueColor
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                fontSize = 12.5.sp,
                lineHeight = 20.sp,
                color = Muted
            )
        }
    }
}
