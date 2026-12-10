package com.example.ui.screens.courses

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.computer.ComputerCurriculum
import com.example.ui.theme.AlexandriaFontFamily
import com.example.ui.theme.BackgroundLight
import com.example.ui.theme.VibrantEmerald
import com.example.ui.theme.VibrantRoyalBlue

/**
 * قسم «دورات»: مكان واحد بيفتح قائمة الكورسات الموجودة فعلًا.
 * الكورس الجديد بيتضاف هنا كسطر واحد، ومفيش سطر بيوعد بكورس مش موجود.
 */
private data class CourseEntry(
    val id: String,
    val titleAr: String,
    val subtitleAr: String,
    val route: String,
    val icon: ImageVector,
    val accent: Color
)

@Composable
fun CoursesHubScreen(
    onNavigateBack: () -> Unit = {},
    onOpenCourse: (String) -> Unit = {}
) {
    val courses = listOf(
        CourseEntry(
            id = "english",
            titleAr = "الإنجليزي",
            subtitleAr = "المستوى، النطق، القواعد، القاموس والتقدم",
            route = "english_learning",
            icon = Icons.Default.School,
            accent = VibrantRoyalBlue
        ),
        CourseEntry(
            id = "computer",
            titleAr = "الكمبيوتر",
            subtitleAr = "${ComputerCurriculum.totalUnits()} وحدة و${ComputerCurriculum.totalLessons()} درس من الصفر",
            route = "computer_learning",
            icon = Icons.Default.Computer,
            accent = VibrantEmerald
        )
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundLight)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("courses_back")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "رجوع",
                    tint = Color(0xFF0F172A)
                )
            }
            Text(
                text = "دورات",
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = Color(0xFF0F172A)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "كل الكورسات في مكان واحد. اختار الكورس اللي عايزه.",
                fontFamily = AlexandriaFontFamily,
                fontSize = 13.sp,
                color = Color(0xFF475569),
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )

            courses.forEach { course ->
                Surface(
                    onClick = { onOpenCourse(course.route) },
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("course_card_${course.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .background(course.accent.copy(alpha = 0.14f), RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = course.icon,
                                contentDescription = null,
                                tint = course.accent,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = course.titleAr,
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = Color(0xFF0F172A)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = course.subtitleAr,
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.sp,
                                color = Color(0xFF64748B)
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "فتح ${course.titleAr}",
                            tint = Color(0xFF94A3B8)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "الكورسات الجديدة بتتضاف هنا لما تخلص.",
                fontFamily = AlexandriaFontFamily,
                fontSize = 11.sp,
                color = Color(0xFF94A3B8),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
