package com.example.ui.screens.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.ai.FahimBookPageData
import com.example.domain.ai.FahimBookPageParser
import com.example.domain.ai.FahimChalkboardStep
import com.example.domain.ai.FahimChatMessage
import com.example.ui.components.AiFormattedContent
import com.example.ui.theme.AlexandriaFontFamily

// Mutallim Vivid Chalkboard Palette — distinct readable color for every academic block
private val BoardCardBg = Color(0xFFFFFFFF)
private val BoardBorder = Color(0xFFE2E8F0)
private val BoardInk = Color(0xFF0F172A)
private val BoardMuted = Color(0xFF475569)
private val BoardBlue = Color(0xFF1A6FE3)

// 1. Rule / Formula Color (Royal Indigo)
private val RuleContainer = Color(0xFFEEF2FF)
private val RuleBorder = Color(0xFFC7D2FE)
private val RuleAccent = Color(0xFF4338CA)

// 2. Numbered Steps Color (Vivid Teal / Cyan)
private val StepsContainer = Color(0xFFF0FDFA)
private val StepsBorder = Color(0xFF99F6E4)
private val StepsAccent = Color(0xFF0F766E)
private val StepBadgeBg = Color(0xFF0D9488)

// 3. Final Result Color (Emerald Green)
private val ResultContainer = Color(0xFFECFDF5)
private val ResultBorder = Color(0xFF6EE7B7)
private val ResultAccent = Color(0xFF047857)

// 4. Common Mistake Color (Warm Coral / Crimson)
private val MistakeContainer = Color(0xFFFEF2F2)
private val MistakeBorder = Color(0xFFFECACA)
private val MistakeAccent = Color(0xFFDC2626)

// 5. Assumption & Key Terms Accents
private val AssumptionContainer = Color(0xFFF5F3FF)
private val AssumptionBorder = Color(0xFFDDD6FE)
private val AssumptionAccent = Color(0xFF6D28D9)

private val KeyTermContainer = Color(0xFFEFF6FF)
private val KeyTermBorder = Color(0xFFBFDBFE)
private val KeyTermAccent = Color(0xFF1D4ED8)

/**
 * بطاقة رد «فهيم» بأسلوب السبورة المنظمة بالألوان الواضحة وخط Alexandria:
 * - في حالة الخطأ: بطاقة خطأ عربية صريحة تشرح السبب مع زر «إعادة المحاولة» (دون أي ردود مزيفة).
 * - في حالة النجاح: شارة المادة + العنوان + الافتراض (إن وُجد) + مصطلحات مهمة + القاعدة/القانون (بنفسجي-نيلي)
 *   + الخطوات المرقمة (تركوازي) + النتيجة النهائية (أخضر زمردي) + الغلطة الشائعة (أحمر مرجاني) + زر «عرض على السبورة».
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FahimBookPageReplyCard(
    message: FahimChatMessage,
    tutorName: String,
    isSpeaking: Boolean,
    onCopy: (String) -> Unit,
    onSpeakToggle: () -> Unit,
    onExportPdf: () -> Unit,
    onExportWord: () -> Unit,
    onQuizMe: (String) -> Unit,
    onSummarize: (String) -> Unit,
    onMindMap: (String) -> Unit,
    onSaveToMalzama: (FahimChatMessage) -> Unit,
    onExplainOnWhiteboard: (String) -> Unit,
    onOpenBookPageOnWhiteboard: (FahimBookPageData) -> Unit = { onExplainOnWhiteboard(it.title) },
    onAnswerCheckQuestion: (String) -> Unit,
    onRetry: (String) -> Unit = {}
) {
    if (message.isError) {
        FahimErrorReplyCard(
            message = message,
            onRetry = onRetry
        )
        return
    }

    val bookPage = remember(message.id, message.bookPage, message.text) {
        message.bookPage ?: FahimBookPageParser.buildFromPlainMarkdown(message.text, "")
    }
    var isBoardMode by remember(message.id) { mutableStateOf(true) }
    var showActionMenu by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = BoardCardBg,
        border = BorderStroke(1.2.dp, BoardBorder),
        shadowElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("fahim_book_reply_card_${message.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Header Row: Tutor Identity + [🖍️ السبورة | نص] Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFFEFF6FF),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Psychology,
                                contentDescription = null,
                                tint = BoardBlue,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = tutorName,
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = BoardBlue
                        )
                        if (bookPage.subject.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = KeyTermContainer,
                                border = BorderStroke(1.dp, KeyTermBorder),
                                modifier = Modifier.padding(top = 2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.School,
                                        contentDescription = null,
                                        tint = KeyTermAccent,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "المادة: ${bookPage.subject}",
                                        fontFamily = AlexandriaFontFamily,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = KeyTermAccent
                                    )
                                }
                            }
                        }
                    }
                }

                // Segmented View Toggle: [ السبورة | نص ]
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xFFF1F5F9),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier.testTag("book_plain_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = { isBoardMode = true },
                            shape = RoundedCornerShape(50),
                            color = if (isBoardMode) Color.White else Color.Transparent,
                            shadowElevation = if (isBoardMode) 1.dp else 0.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoStories,
                                    contentDescription = "عرض السبورة",
                                    tint = if (isBoardMode) BoardBlue else BoardMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "السبورة",
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isBoardMode) BoardInk else BoardMuted
                                )
                            }
                        }

                        Surface(
                            onClick = { isBoardMode = false },
                            shape = RoundedCornerShape(50),
                            color = if (!isBoardMode) Color.White else Color.Transparent,
                            shadowElevation = if (!isBoardMode) 1.dp else 0.dp
                        ) {
                            Text(
                                text = "نص",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (!isBoardMode) BoardInk else BoardMuted,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // 2. Content Body: Chalkboard Mode vs Plain Mode
            if (isBoardMode) {
                // Big Crisp Board Title
                if (bookPage.title.isNotBlank()) {
                    Text(
                        text = bookPage.title,
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = BoardInk,
                        lineHeight = 28.sp
                    )
                }

                // Explicit Assumption Banner (only when the question had ambiguity/missing givens)
                if (bookPage.assumption.isNotBlank()) {
                    ChalkboardSectionBox(
                        title = "الافتراض الموضّح",
                        icon = Icons.Default.Info,
                        containerColor = AssumptionContainer,
                        borderColor = AssumptionBorder,
                        accentColor = AssumptionAccent,
                        bodyText = bookPage.assumption
                    )
                }

                // Highlighted Key Terms Chips
                if (bookPage.keyTerms.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tag,
                                contentDescription = null,
                                tint = KeyTermAccent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "مصطلحات مهمة",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = KeyTermAccent
                            )
                        }
                        // الشرايح بتلف على سطرين بدل ما تخرج بره الشاشة (طلب المالك،
                        // 2027-01-01): التمرير الأفقي كان بيقصّ أول شريحة من الشمال.
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            bookPage.keyTerms.forEach { term ->
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = KeyTermContainer,
                                    border = BorderStroke(1.dp, KeyTermBorder)
                                ) {
                                    Text(
                                        text = term,
                                        fontFamily = AlexandriaFontFamily,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = KeyTermAccent,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Concise Core Concept Intro (if present)
                if (bookPage.simply.isNotBlank()) {
                    ChalkboardSectionBox(
                        title = "الفكرة الأساسية",
                        icon = Icons.Default.Lightbulb,
                        containerColor = Color(0xFFF8FAFC),
                        borderColor = Color(0xFFCBD5E1),
                        accentColor = BoardBlue,
                        bodyText = bookPage.simply
                    )
                }

                // 1. RULE / FORMULA BLOCK (Distinct Indigo Color)
                if (bookPage.formula.isNotBlank()) {
                    ChalkboardFormulaBox(
                        formula = bookPage.formula,
                        formulaNote = bookPage.formulaNote
                    )
                }

                // 2. NUMBERED STEPS BLOCK (Distinct Teal Color — Sequential Teacher Writing Order)
                if (bookPage.steps.isNotEmpty()) {
                    ChalkboardStepsListBox(steps = bookPage.steps)
                }

                // 3. FINAL RESULT BLOCK (Distinct Emerald Green Color)
                if (bookPage.finalResult.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ResultContainer,
                        border = BorderStroke(1.5.dp, ResultBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("fahim_final_result_box")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = ResultAccent,
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = "النتيجة النهائية",
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ResultAccent
                                )
                            }
                            Text(
                                text = bookPage.finalResult,
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF064E3B),
                                lineHeight = 24.sp
                            )
                        }
                    }
                }

                // Optional Solved Example (if legacy/extra)
                if (bookPage.solvedExample.isNotBlank()) {
                    ChalkboardSectionBox(
                        title = "مثال تطبيقي",
                        icon = Icons.Default.CheckCircle,
                        containerColor = ResultContainer,
                        borderColor = ResultBorder,
                        accentColor = ResultAccent,
                        bodyText = bookPage.solvedExample
                    )
                }

                // 4. COMMON MISTAKE BLOCK (Distinct Coral / Crimson Color)
                if (bookPage.commonMistake.isNotBlank()) {
                    ChalkboardSectionBox(
                        title = "الغلطة الشائعة — انتبه!",
                        icon = Icons.Default.WarningAmber,
                        containerColor = MistakeContainer,
                        borderColor = MistakeBorder,
                        accentColor = MistakeAccent,
                        bodyText = bookPage.commonMistake
                    )
                }

                // Summary Box (Soft Sky Blue)
                if (bookPage.summary.isNotBlank()) {
                    ChalkboardSectionBox(
                        title = "الخلاصة",
                        icon = Icons.Default.PushPin,
                        containerColor = Color(0xFFEFF6FF),
                        borderColor = Color(0xFFBFDBFE),
                        accentColor = BoardBlue,
                        bodyText = bookPage.summary
                    )
                }

                // Interactive Check Question
                if (bookPage.checkQuestion.isNotBlank()) {
                    Surface(
                        onClick = { onAnswerCheckQuestion("إجابتي على سؤال (${bookPage.checkQuestion}): ") },
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFFFFBEB),
                        border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "تأكد أنك فهمت (اضغط للإجابة)",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFB45309)
                            )
                            Text(
                                text = bookPage.checkQuestion,
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = BoardInk,
                                lineHeight = 22.sp
                            )
                        }
                    }
                }
            } else {
                // Plain Mode: Clean Continuous Formatted Text
                AiFormattedContent(
                    text = message.text,
                    isUser = false,
                    onCopyMathBlock = onCopy,
                    bodyFontSize = 15.sp,
                    bodyLineHeight = 25.sp,
                    bodyColor = BoardInk,
                    headerColor = BoardBlue
                )
            }

            HorizontalDivider(thickness = 0.8.dp, color = Color(0xFFF1F5F9))

            // 3. Bottom Action Strip: Listen + Open on Sequential Whiteboard + 3-Dot Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onSpeakToggle,
                        shape = RoundedCornerShape(50),
                        color = if (isSpeaking) MistakeContainer else Color(0xFFF8FAFC),
                        border = BorderStroke(1.dp, if (isSpeaking) MistakeBorder else BoardBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isSpeaking) Icons.Default.Stop else Icons.Default.VolumeUp,
                                contentDescription = "استماع",
                                tint = if (isSpeaking) MistakeAccent else BoardBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isSpeaking) "إيقاف" else "استماع",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSpeaking) MistakeAccent else BoardInk
                            )
                        }
                    }

                    Surface(
                        onClick = { onOpenBookPageOnWhiteboard(bookPage) },
                        shape = RoundedCornerShape(50),
                        color = Color(0xFFEFF6FF),
                        border = BorderStroke(1.dp, Color(0xFFBFDBFE)),
                        modifier = Modifier.testTag("open_reply_on_whiteboard_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Brush,
                                contentDescription = "عرض على السبورة",
                                tint = BoardBlue,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "عرض على السبورة",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = BoardBlue
                            )
                        }
                    }
                }

                Box {
                    IconButton(
                        onClick = { showActionMenu = true },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("reply_three_dots_menu")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "خيارات الرد",
                            tint = BoardMuted
                        )
                    }

                    DropdownMenu(
                        expanded = showActionMenu,
                        onDismissRequest = { showActionMenu = false },
                        containerColor = Color.White
                    ) {
                        DropdownMenuItem(
                            text = { Text("نسخ", fontFamily = AlexandriaFontFamily) },
                            leadingIcon = { Icon(Icons.Default.ContentCopy, null, tint = BoardInk, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                showActionMenu = false
                                onCopy(bookPage.toPlainReadableText().ifBlank { message.text })
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("تصدير PDF", fontFamily = AlexandriaFontFamily) },
                            leadingIcon = { Icon(Icons.Default.PictureAsPdf, null, tint = MistakeAccent, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                showActionMenu = false
                                onExportPdf()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("تصدير Word", fontFamily = AlexandriaFontFamily) },
                            leadingIcon = { Icon(Icons.Default.Description, null, tint = BoardBlue, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                showActionMenu = false
                                onExportWord()
                            }
                        )
                        HorizontalDivider(thickness = 0.7.dp, color = Color(0xFFF1F5F9))
                        DropdownMenuItem(
                            text = { Text("اختبرني", fontFamily = AlexandriaFontFamily) },
                            leadingIcon = { Icon(Icons.Default.Quiz, null, tint = Color(0xFFD97706), modifier = Modifier.size(18.dp)) },
                            onClick = {
                                showActionMenu = false
                                onQuizMe("اختبرني بـ 3 أسئلة دقيقة مع الإجابات على درس: ${bookPage.title}")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("لخّص", fontFamily = AlexandriaFontFamily) },
                            leadingIcon = { Icon(Icons.Default.Compress, null, tint = StepBadgeBg, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                showActionMenu = false
                                onSummarize("لخّص لي درس (${bookPage.title}) في أهم النقاط والقوانين للامتحان")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("خريطة ذهنية", fontFamily = AlexandriaFontFamily) },
                            leadingIcon = { Icon(Icons.Default.AccountTree, null, tint = AssumptionAccent, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                showActionMenu = false
                                onMindMap("ارسم لي خريطة ذهنية منظمة لدرس: ${bookPage.title}")
                            }
                        )
                        HorizontalDivider(thickness = 0.7.dp, color = Color(0xFFF1F5F9))
                        DropdownMenuItem(
                            text = { Text("أضف لملزمتي", fontFamily = AlexandriaFontFamily, fontWeight = FontWeight.Bold) },
                            leadingIcon = { Icon(Icons.Default.BookmarkAdd, null, tint = ResultAccent, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                showActionMenu = false
                                onSaveToMalzama(message)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FahimErrorReplyCard(
    message: FahimChatMessage,
    onRetry: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MistakeContainer,
        border = BorderStroke(1.3.dp, MistakeBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("fahim_error_reply_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = "خطأ في الاتصال",
                    tint = MistakeAccent,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "تعذر الحصول على إجابة من فهيم",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MistakeAccent
                )
            }
            Text(
                text = message.text,
                fontFamily = AlexandriaFontFamily,
                fontSize = 14.sp,
                color = BoardInk,
                lineHeight = 22.sp
            )
            if (message.retryPrompt.isNotBlank()) {
                Button(
                    onClick = { onRetry(message.retryPrompt) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MistakeAccent),
                    modifier = Modifier.testTag("fahim_retry_error_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "إعادة المحاولة",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
internal fun ChalkboardFormulaBox(
    formula: String,
    formulaNote: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = RuleContainer,
        border = BorderStroke(1.4.dp, RuleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("fahim_rule_formula_box")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Functions,
                    contentDescription = null,
                    tint = RuleAccent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "القاعدة / القانون المستخدم",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = RuleAccent
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.White,
                border = BorderStroke(1.dp, RuleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                val hasLatinMath = remember(formula) {
                    formula.any { it in 'A'..'Z' || it in 'a'..'z' } && formula.none { it in '\u0600'..'\u06FF' }
                }
                val dir = if (hasLatinMath) LayoutDirection.Ltr else LocalLayoutDirection.current
                CompositionLocalProvider(LocalLayoutDirection provides dir) {
                    Text(
                        text = formula,
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = RuleAccent,
                        textAlign = TextAlign.Center,
                        lineHeight = 26.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }

            if (formulaNote.isNotBlank()) {
                Text(
                    text = formulaNote,
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 13.sp,
                    color = Color(0xFF312E81),
                    lineHeight = 20.sp
                )
            }
        }
    }
}

@Composable
internal fun ChalkboardStepsListBox(
    steps: List<FahimChalkboardStep>,
    visibleCount: Int = steps.size
) {
    val shownSteps = steps.take(visibleCount.coerceIn(0, steps.size))
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StepsContainer,
        border = BorderStroke(1.3.dp, StepsBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("fahim_steps_box")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.FormatListNumbered,
                    contentDescription = null,
                    tint = StepsAccent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "خطوات الشرح على السبورة",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = StepsAccent
                )
            }

            shownSteps.forEachIndexed { idx, step ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, StepsBorder.copy(alpha = 0.8f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(StepBadgeBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${step.stepNumber}",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (step.title.isNotBlank()) {
                                Text(
                                    text = step.title,
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = StepsAccent,
                                    lineHeight = 21.sp
                                )
                            }
                            if (step.explanation.isNotBlank()) {
                                Text(
                                    text = step.explanation,
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 13.5.sp,
                                    color = BoardInk,
                                    lineHeight = 22.sp
                                )
                            }
                            if (step.equationOrHighlight.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFFF0F9FF),
                                    border = BorderStroke(1.dp, Color(0xFFBAE6FD)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 3.dp)
                                ) {
                                    Text(
                                        text = step.equationOrHighlight,
                                        fontFamily = AlexandriaFontFamily,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF0369A1),
                                        lineHeight = 21.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChalkboardSectionBox(
    title: String,
    icon: ImageVector,
    containerColor: Color,
    borderColor: Color,
    accentColor: Color,
    bodyText: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.2.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = title,
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
            }
            Text(
                text = bodyText,
                fontFamily = AlexandriaFontFamily,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Normal,
                color = BoardInk,
                lineHeight = 23.sp
            )
        }
    }
}
