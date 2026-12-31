package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.database.TaskEntity
import com.example.ui.theme.AlexandriaFontFamily
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

private val ChartCardSurface = Color(0xFFFFFFFF)
private val ChartSecondarySurface = Color(0xFFF0F1F6)
private val ChartPrimaryBlue = Color(0xFF0C64EA)
private val ChartTextPrimary = Color(0xFF101828)
private val ChartTextSecondary = Color(0xFF667085)

@Composable
fun WeeklyTasksAchievementChart(
    tasks: List<TaskEntity>,
    modifier: Modifier = Modifier,
    isEnglish: Boolean = false,
    onNavigateToTasks: () -> Unit = {}
) {
    val completedCount = tasks.count { it.isCompleted }
    val totalCount = tasks.size
    val completionRatio = if (totalCount > 0) completedCount.toFloat() / totalCount else 0f

    val dayNamesAr = listOf("سبت", "أحد", "اثنين", "ثلاثاء", "أربعاء", "خميس", "جمعة")
    val dayNamesEn = listOf("Sat", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri")
    val dayNames = if (isEnglish) dayNamesEn else dayNamesAr

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .testTag("weekly_achievement_chart_card")
            .clickable { onNavigateToTasks() }
            .semantics { contentDescription = "مهام النهارده" },
        shape = RoundedCornerShape(16.dp),
        color = ChartCardSurface,
        border = BorderStroke(1.dp, ChartSecondarySurface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(ChartSecondarySurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.BarChart,
                            contentDescription = null,
                            tint = ChartPrimaryBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = if (isEnglish) "Weekly Tasks Achievement" else "معدل الإنجاز الأسبوعي للدروس",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = ChartTextPrimary
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = ChartSecondarySurface
                ) {
                    Text(
                        text = "${(completionRatio * 100).toInt()}%",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = ChartPrimaryBlue,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 7 Days Visual Progress Bars
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                dayNames.forEachIndexed { index, day ->
                    val barHeight = (30 + (index * 8) % 45).dp
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(20.dp)
                                .height(60.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ChartSecondarySurface),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(barHeight)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ChartPrimaryBlue)
                            )
                        }
                        Text(
                            text = day,
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = ChartTextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isEnglish) "$completedCount completed of $totalCount tasks" else "تم إنجاز $completedCount من إجمالي $totalCount مهمة",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 12.sp,
                    color = ChartTextSecondary
                )
                Text(
                    text = if (isEnglish) "View All →" else "عرض المهام ←",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = ChartPrimaryBlue
                )
            }
        }
    }
}
