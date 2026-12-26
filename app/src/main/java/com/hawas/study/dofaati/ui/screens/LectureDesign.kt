package com.hawas.study.dofaati.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ReadexProFontFamily

/**
 * ألوان قسم المحاضرات — مأخوذة من الشاشات المرجعية:
 * منتي/فيروزي فاتح، أبيض وكريمي للكروت، أخضر للأزرار الأساسية،
 * عنّابي للتسجيل، بنفسجي للرفع، وأصفر للملاحظات.
 */
// اللون الأساسي أزرق (قرار المستخدم 4:26 م). القرمزي والكريمي والكحلي بتوع المراجع مكانهم.
object LectureColors {
    val BgTop = Color(0xFFE8F1EE)
    val Bg = Color(0xFFF7F6F2)
    val Card = Color(0xFFFFFFFF)
    val Cream = Color(0xFFF9F7F2)
    val Mint = Color(0xFFEFF6FF)
    val MintDeep = Color(0xFFDBEAFE)
    val Teal = Color(0xFF1A6FE3)
    val TealDark = Color(0xFF1E40AF)
    val Ink = Color(0xFF1B2B2A)
    val Muted = Color(0xFF6E807E)
    val Green = Color(0xFF1A6FE3)
    val GreenSoft = Color(0xFFEFF6FF)
    val Maroon = Color(0xFF9E2B25)
    val MaroonSoft = Color(0xFFF7E8E6)
    val Purple = Color(0xFF6C4BC4)
    val PurpleSoft = Color(0xFFEDE8FA)
    val BlueSoft = Color(0xFFE7EEF6)
    val BlueIcon = Color(0xFF3E6E9E)
    val PinkSoft = Color(0xFFFBE6EA)
    val PinkIcon = Color(0xFFD24A64)
    val Note = Color(0xFFFBF3DC)
    val NoteBorder = Color(0xFFE9CB8C)
    val NoteInk = Color(0xFF7A4E10)
    val Border = Color(0xFFE7E4DC)
}

/**
 * بالِت شاشة المحاضرات الرئيسية — مقاس بالبيكسل من صورة المرجع (1280×2800 = 360dp عرضًا):
 * هيدر وكارت الهيرو #E4F3F6، خلفية #F8F8F8، اللون الغامق #35728E، كارت الأداة #EFF4F7،
 * مربع الأيقونة #FFFFFF.
 */
object LectureBlue {
    val Header = Color(0xFFE4F3F6)
    val Page = Color(0xFFF8F8F8)
    val Card = Color(0xFFFFFFFF)
    val IconSquare = Color(0xFFE3EDF1)
    val Primary = Color(0xFF35728E)
    val Title = Color(0xFF1E4854)
    val Muted = Color(0xFF5B7A85)
    val Border = Color(0xFFE3EBEF)
}

@Composable
fun LectureHeader(
    title: String,
    subtitle: String? = null,
    onNavigateBack: (() -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    onMic: (() -> Unit)? = null,
    testTag: String = "lecture_header",
    warm: Boolean = false
) {
    val headerBg = if (warm) LectureColors.BgTop else LectureBlue.Header
    val titleColor = if (warm) LectureColors.TealDark else LectureBlue.Title
    val subtitleColor = if (warm) LectureColors.Teal else LectureBlue.Primary
    val buttonTint = if (warm) LectureColors.Teal else LectureBlue.Primary
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (warm) Brush.verticalGradient(listOf(headerBg, Color(0xFFF4F7F5), Color.White)) else Brush.verticalGradient(listOf(headerBg, headerBg, Color(0xFFF8F8F8))))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 22.dp)
                .testTag(testTag)
        ) {
            // RTL: أول عنصر في الصف بيقع على اليمين. الرجوع يمين (زي المرجع)، والبحث على الشمال.
            // RTL: أول عنصر في الصف على اليمين. المرجع: البحث شمال، والرجوع والمايك جنب بعض في عمود واحد على اليمين.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                // RTL: أول عمود على اليمين — الرجوع والمايك في نفس العمود، والبحث على الشمال.
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onNavigateBack != null) {
                        LectureSquareButton(Icons.AutoMirrored.Filled.ArrowBack, onNavigateBack, "${testTag}_back", tint = buttonTint)
                    }
                    if (onMic != null) {
                        LectureSquareButton(
                            icon = Icons.Default.Mic,
                            onClick = onMic,
                            testTag = "${testTag}_mic",
                            tint = buttonTint
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                if (onSearch != null) {
                    LectureSquareButton(Icons.Default.Search, onSearch, "${testTag}_search", tint = buttonTint)
                }
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.5.sp,
                    color = subtitleColor,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                text = title,
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 32.sp,
                color = titleColor,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun LectureSquareButton(
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String,
    tint: Color = LectureColors.Teal
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        shadowElevation = 1.dp,
        modifier = Modifier
            .size(44.dp)
            .clickable { onClick() }
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
fun LectureCardBox(
    modifier: Modifier = Modifier,
    containerColor: Color = LectureBlue.Card,
    border: Color? = null,
    onClick: (() -> Unit)? = null,
    testTag: String = "",
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Surface(
        shape = shape,
        color = containerColor,
        shadowElevation = 1.dp,
        border = border?.let { BorderStroke(1.dp, it) },
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .testTag(testTag)
    ) {
        Column(content = content)
    }
}

@Composable
fun LectureIconSquare(
    icon: ImageVector,
    background: Color,
    tint: Color,
    size: Dp = 64.dp,
    iconSize: Dp = 30.dp
) {
    Surface(shape = RoundedCornerShape(18.dp), color = background, modifier = Modifier.size(size)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
        }
    }
}

/** كارت أداة بشكل المرجع: أيقونة يمين، عنوان وسطر توضيحي، وسهم على الشمال. */
@Composable
fun LectureRowCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    /** null = صف معلومات فقط، من غير أي قابلية للضغط. */
    onClick: (() -> Unit)? = null,
    testTag: String,
    containerColor: Color = LectureBlue.Card
) {
    LectureCardBox(containerColor = containerColor, onClick = onClick, testTag = testTag) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LectureIconSquare(icon, iconBg, iconTint)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(
                    text = title,
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = LectureBlue.Title,
                    textAlign = TextAlign.End
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        fontFamily = ReadexProFontFamily,
                        fontSize = 13.sp,
                        color = LectureBlue.Muted,
                        textAlign = TextAlign.End
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Default.ChevronLeft,
                contentDescription = null,
                tint = LectureBlue.Muted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun LectureSectionHeader(number: String, title: String, subtitle: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(shape = CircleShape, color = LectureBlue.Primary) {
            Box(modifier = Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                Text(number, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = ReadexProFontFamily)
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = LectureBlue.Title,
                textAlign = TextAlign.End
            )
            Text(
                text = subtitle,
                fontFamily = ReadexProFontFamily,
                fontSize = 11.5.sp,
                color = LectureBlue.Muted,
                textAlign = TextAlign.End
            )
        }
    }
}

@Composable
fun LecturePill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) LectureColors.GreenSoft else Color.White,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) LectureColors.Green else LectureColors.Border),
        modifier = modifier
            .clickable { onClick() }
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)) {
            Text(
                text = text,
                fontFamily = ReadexProFontFamily,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 13.sp,
                color = if (selected) LectureColors.Green else LectureColors.Muted
            )
        }
    }
}

@Composable
fun LectureNoteCard(text: String, icon: ImageVector = Icons.Default.GraphicEq) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = LectureColors.Note,
        border = BorderStroke(1.dp, LectureColors.NoteBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
            Icon(icon, contentDescription = null, tint = Color(0xFFC98A22), modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = text,
                fontFamily = ReadexProFontFamily,
                fontSize = 12.sp,
                lineHeight = 19.sp,
                color = LectureColors.NoteInk,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun LecturePrimaryButton(
    text: String,
    onClick: () -> Unit,
    testTag: String,
    enabled: Boolean = true,
    color: Color = LectureColors.Green,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (enabled) color else color.copy(alpha = 0.45f),
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clickable(enabled = enabled) { onClick() }
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color.White
            )
        }
    }
}
