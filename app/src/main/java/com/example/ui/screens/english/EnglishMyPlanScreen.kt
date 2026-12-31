package com.example.ui.screens.english

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.english.EnglishA1Curriculum
import com.example.domain.english.EnglishProgressRepository
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * Screen matching Screenshot 2: "خطتي وجلسة النهارده"
 */
@Composable
fun EnglishMyPlanScreen(
    onNavigateBack: () -> Unit,
    onOpenReviewDue: () -> Unit,
    onOpenLesson: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val repository = remember(context) { EnglishProgressRepository(context) }
    var completedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedMinutes by remember { mutableIntStateOf(10) }

    LaunchedEffect(Unit) {
        completedIds = repository.loadProfile()?.completedLessonIds?.toSet() ?: emptySet()
    }

    val minuteOptions = listOf(10, 15, 20, 30, 45)

    // الأرقام دي محسوبة من الدروس اللي لسه مخلصهاش ومن دقايق الدروس نفسها
    val allLessons = EnglishA1Curriculum.UNITS.flatMap { it.lessons }
    val remainingLessons = allLessons.filter { it.id !in completedIds }
    val conceptsRemaining = remainingLessons.size
    val minutesTotal = remainingLessons.sumOf { it.minutes }
    val daysCalculated = (minutesTotal / selectedMinutes).coerceAtLeast(1)
    val weeksCalculated = (daysCalculated / 7).coerceAtLeast(1)
    val nextLesson = remainingLessons.firstOrNull()

    val purpleGradient = Brush.verticalGradient(
        colors = listOf(Color(0xFFF9F7FF), Color(0xFFF3EEFF), Color(0xFFFFFFFF))
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(purpleGradient)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Top Navigation Bar matching Screenshot 2
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(40.dp)) // balance
            Text(
                text = "خطتي وجلسة النهارده",
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                color = Color(0xFF1E1B4B)
            )
            IconButton(onClick = onNavigateBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "رجوع",
                    tint = Color(0xFF1E1B4B)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Card 1: "جلسة النهارده" matching Screenshot 2
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.2.dp, Color(0xFFDDD6FE).copy(alpha = 0.8f))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Header row with "جلسة النهارده" and purple pill
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFEDE9FE)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Schedule,
                                        contentDescription = null,
                                        tint = Color(0xFF7C5CFC),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "$selectedMinutes دقيقة",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF7C5CFC)
                                    )
                                }
                            }

                            Text(
                                text = "جلسة النهارده",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFF1E1B4B)
                            )
                        }

                        // Inner interactive card for "راجع اللي استحق"
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenReviewDue() },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB).copy(alpha = 0.85f)),
                            border = BorderStroke(1.dp, Color(0xFFFDE68A).copy(alpha = 0.6f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "$selectedMinutes د",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF475569)
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "مراجعة مستحقة",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFD97706)
                                        )
                                        Text(
                                            text = "راجع اللي استحق",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Black,
                                            color = Color(0xFF1E1B4B)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = Color(0xFF10B981),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }

                        // زر حقيقي: بيفتح الدرس اللي بعده في مسار A1
                        if (nextLesson != null) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFFEDE9FE),
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .clickable { onOpenLesson(nextLesson.id) }.semantics { contentDescription = "افتح الدرس" }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = Color(0xFF7C5CFC),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "افتح الدرس اللي بعده",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF7C5CFC)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Card 2: "خطتي" matching Screenshot 2
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.2.dp, Color(0xFFFED7AA).copy(alpha = 0.8f))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "خطتي",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFF1E1B4B),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.End
                        )

                        // 1. Minutes Selector
                        Text(
                            text = "دقايق في اليوم",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1E1B4B),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.End
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            minuteOptions.forEach { minutes ->
                                val isSelected = selectedMinutes == minutes
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp)
                                        .clickable { selectedMinutes = minutes },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) Color(0xFF00BFA5) else Color.White,
                                    border = BorderStroke(
                                        width = if (isSelected) 0.dp else 1.2.dp,
                                        color = if (isSelected) Color.Transparent else Color(0xFF1E293B)
                                    )
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "$minutes",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) Color.White else Color(0xFF1E1B4B)
                                            )
                                            if (isSelected) {
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        // 3. Dynamic Calculation Text matching Screenshot 2
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "باقي $conceptsRemaining درس في A1 ≈ $minutesTotal دقيقة من محتوى الدروس = حوالي $daysCalculated يوم ($weeksCalculated أسبوع) بمعدل $selectedMinutes دقيقة في اليوم.",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF1E1B4B),
                                lineHeight = 20.sp,
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "الحساب من دقايق الدروس اللي لسه مخلصهاش، وبيتحدث مع تقدمك.",
                                fontSize = 11.5.sp,
                                color = Color(0xFF64748B),
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}
