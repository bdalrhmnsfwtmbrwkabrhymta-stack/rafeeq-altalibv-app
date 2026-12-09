package com.example.ui.screens.exam

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AlexandriaFontFamily

private val ExamPrimaryNavy = Color(0xFF1E3A8A)
private val ExamRoyalIndigo = Color(0xFF3730A3)
private val ExamTealAccent = Color(0xFF0F766E)
private val ExamEmerald = Color(0xFF047857)
private val ExamEmeraldSoft = Color(0xFFECFDF5)
private val ExamAmber = Color(0xFFB45309)
private val ExamAmberSoft = Color(0xFFFFFBEB)
private val ExamCrimson = Color(0xFFDC2626)
private val ExamCrimsonSoft = Color(0xFFFEF2F2)
private val ExamIndigoSoft = Color(0xFFEEF2FF)

private val ArabicOptionLetters = listOf("أ", "ب", "ج", "د")

@Composable
internal fun ExamPaperHostView(
    paper: GeneratedExamPaper,
    activeTab: ExamPaperTab,
    onSelectTab: (ExamPaperTab) -> Unit,
    selectedMcqAnswers: Map<String, Int>,
    onSelectMcqAnswer: (String, Int) -> Unit,
    selectedTfAnswers: Map<String, Boolean>,
    onSelectTfAnswer: (String, Boolean) -> Unit,
    writtenAnswers: Map<String, String>,
    onWrittenAnswerChange: (String, String) -> Unit,
    onCreateNewExam: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Segmented Toggle: Exam Sheet vs Separate Answer Key & Mark Scheme
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ExamPaperTab.entries.forEach { tab ->
                    val isSelected = activeTab == tab
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .clickable { onSelectTab(tab) }
                            .testTag("exam_paper_tab_${tab.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (tab == ExamPaperTab.EXAM_SHEET) Icons.Default.Description else Icons.Default.FactCheck,
                                contentDescription = tab.labelAr,
                                tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tab.labelAr,
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.5.sp,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        when (activeTab) {
            ExamPaperTab.EXAM_SHEET -> ExamSheetScrollContent(
                paper = paper,
                selectedMcqAnswers = selectedMcqAnswers,
                onSelectMcqAnswer = onSelectMcqAnswer,
                selectedTfAnswers = selectedTfAnswers,
                onSelectTfAnswer = onSelectTfAnswer,
                writtenAnswers = writtenAnswers,
                onWrittenAnswerChange = onWrittenAnswerChange,
                onOpenMarkScheme = { onSelectTab(ExamPaperTab.MARK_SCHEME) },
                onCreateNewExam = onCreateNewExam
            )

            ExamPaperTab.MARK_SCHEME -> ExamMarkSchemeScrollContent(
                paper = paper,
                selectedMcqAnswers = selectedMcqAnswers,
                selectedTfAnswers = selectedTfAnswers,
                writtenAnswers = writtenAnswers,
                onBackToSheet = { onSelectTab(ExamPaperTab.EXAM_SHEET) },
                onCreateNewExam = onCreateNewExam
            )
        }
    }
}

@Composable
private fun ExamSheetScrollContent(
    paper: GeneratedExamPaper,
    selectedMcqAnswers: Map<String, Int>,
    onSelectMcqAnswer: (String, Int) -> Unit,
    selectedTfAnswers: Map<String, Boolean>,
    onSelectTfAnswer: (String, Boolean) -> Unit,
    writtenAnswers: Map<String, String>,
    onWrittenAnswerChange: (String, String) -> Unit,
    onOpenMarkScheme: () -> Unit,
    onCreateNewExam: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("exam_paper_sheet_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Official Exam Paper Header
        item {
            OfficialExamPaperHeaderCard(paper = paper)
        }

        // 2. Question Sections grouped by Type
        paper.sections.forEach { section ->
            item(key = "section_header_${section.sectionNumber}") {
                ExamSectionHeaderBanner(section = section)
            }
            section.questions.forEach { question ->
                item(key = "sheet_${question.id}") {
                    ExamSheetQuestionCard(
                        question = question,
                        selectedMcqIndex = selectedMcqAnswers[question.id],
                        onSelectMcqIndex = { idx -> onSelectMcqAnswer(question.id, idx) },
                        selectedTfValue = selectedTfAnswers[question.id],
                        onSelectTfValue = { v -> onSelectTfAnswer(question.id, v) },
                        writtenAnswer = writtenAnswers[question.id].orEmpty(),
                        onWrittenAnswerChange = { txt -> onWrittenAnswerChange(question.id, txt) }
                    )
                }
            }
        }

        // 3. Official Total Marks Footer
        item {
            OfficialExamPaperFooterCard(
                paper = paper,
                onOpenMarkScheme = onOpenMarkScheme,
                onCreateNewExam = onCreateNewExam
            )
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun OfficialExamPaperHeaderCard(paper: GeneratedExamPaper) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top Academic Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            listOf(ExamPrimaryNavy, ExamRoyalIndigo)
                        )
                    )
                    .padding(horizontal = 18.dp, vertical = 16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "ورقة امتحان رسمية",
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = paper.stage.labelAr,
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = paper.examTitle,
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        lineHeight = 26.sp,
                        color = Color.White
                    )

                    val sourceBadgeText = if (paper.sourceMode == ExamSourceMode.PDF_SOURCE) {
                        "مصدر الامتحان الحصري (PDF): ${paper.sourceLabel}"
                    } else {
                        "المواضيع: ${paper.sourceLabel}"
                    }
                    Text(
                        text = sourceBadgeText,
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 11.5.sp,
                        lineHeight = 18.sp,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                }
            }

            // 2x2 Official Metadata Grid (Subject | Stage/Grade | Duration | Total Marks)
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HeaderMetaCell(
                        icon = Icons.Default.MenuBook,
                        label = "المادة",
                        value = paper.subject,
                        tint = ExamRoyalIndigo,
                        modifier = Modifier.weight(1f)
                    )
                    HeaderMetaCell(
                        icon = Icons.Default.School,
                        label = "المرحلة / الصف",
                        value = paper.gradeLabel,
                        tint = ExamTealAccent,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HeaderMetaCell(
                        icon = Icons.Default.Schedule,
                        label = "الزمن المسموح",
                        value = "${paper.durationMinutes} دقيقة",
                        tint = ExamAmber,
                        modifier = Modifier.weight(1f)
                    )
                    HeaderMetaCell(
                        icon = Icons.Default.Star,
                        label = "الدرجة الكلية",
                        value = formatArabicMarks(paper.totalMarks),
                        tint = ExamEmerald,
                        modifier = Modifier.weight(1f)
                    )
                }

                // General instructions strip
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "تعليمات: ${paper.generalInstructions}",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderMetaCell(
    icon: ImageVector,
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = tint.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.22f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Column {
                Text(
                    text = label,
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun ExamSectionHeaderBanner(section: ExamPaperSection) {
    val accentColor = sectionAccentColor(section.type)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = accentColor.copy(alpha = 0.10f),
        border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = section.sectionTitle,
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    color = accentColor,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accentColor
                ) {
                    Text(
                        text = formatArabicMarks(section.totalMarks),
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            if (section.instructions.isNotBlank()) {
                Text(
                    text = section.instructions,
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ExamSheetQuestionCard(
    question: ExamQuestionItem,
    selectedMcqIndex: Int?,
    onSelectMcqIndex: (Int) -> Unit,
    selectedTfValue: Boolean?,
    onSelectTfValue: (Boolean) -> Unit,
    writtenAnswer: String,
    onWrittenAnswerChange: (String) -> Unit
) {
    val accent = sectionAccentColor(question.type)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Question number + type + mark badge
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
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${question.numberInSection}",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = accent
                        )
                    }
                    Text(
                        text = question.type.labelAr,
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ExamIndigoSoft
                ) {
                    Text(
                        text = "(${formatArabicMarks(question.marks)})",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = ExamRoyalIndigo,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // Question stem
            Text(
                text = question.questionText,
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp,
                lineHeight = 23.sp,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Interactive answer surface per question type
            when (question.type) {
                ExamQuestionType.MCQ -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        question.options.forEachIndexed { idx, optText ->
                            val isChosen = selectedMcqIndex == idx
                            val letter = ArabicOptionLetters.getOrElse(idx) { "${idx + 1}" }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isChosen) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                border = BorderStroke(
                                    width = if (isChosen) 1.5.dp else 1.dp,
                                    color = if (isChosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable { onSelectMcqIndex(idx) }
                                    .testTag("mcq_${question.id}_opt_$idx")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isChosen) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.surface
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = letter,
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = if (isChosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Text(
                                        text = optText,
                                        fontFamily = AlexandriaFontFamily,
                                        fontSize = 13.5.sp,
                                        lineHeight = 20.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                ExamQuestionType.TRUE_FALSE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val isTrueSelected = selectedTfValue == true
                        val isFalseSelected = selectedTfValue == false
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isTrueSelected) ExamEmeraldSoft else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.4.dp, if (isTrueSelected) ExamEmerald else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable { onSelectTfValue(true) }
                                .testTag("tf_${question.id}_true")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "صح (✓)",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = if (isTrueSelected) ExamEmerald else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isFalseSelected) ExamCrimsonSoft else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.4.dp, if (isFalseSelected) ExamCrimson else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable { onSelectTfValue(false) }
                                .testTag("tf_${question.id}_false")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "خطأ (✗)",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = if (isFalseSelected) ExamCrimson else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                ExamQuestionType.SHORT_ANSWER, ExamQuestionType.ESSAY_PROBLEM -> {
                    OutlinedTextField(
                        value = writtenAnswer,
                        onValueChange = onWrittenAnswerChange,
                        placeholder = {
                            Text(
                                text = if (question.type == ExamQuestionType.SHORT_ANSWER) {
                                    "مساحة إجابتك القصيرة (اختياري للمراجعة مع نموذج الإجابة)..."
                                } else {
                                    "اكتب خطوات الحل أو الإجابة المقالية هنا (اختياري للمراجعة)..."
                                },
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.5.sp
                            )
                        },
                        minLines = if (question.type == ExamQuestionType.SHORT_ANSWER) 2 else 4,
                        maxLines = 8,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun OfficialExamPaperFooterCard(
    paper: GeneratedExamPaper,
    onOpenMarkScheme: () -> Unit,
    onCreateNewExam: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.4.dp, ExamEmerald.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "توزيع درجات ورقة الامتحان",
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp,
                color = MaterialTheme.colorScheme.onSurface
            )

            paper.sections.forEach { section ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "• ${section.type.labelAr} (${section.questions.size} أسئلة)",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatArabicMarks(section.totalMarks),
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "المجموع الكلي للامتحان",
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = ExamEmerald
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ExamEmerald
                ) {
                    Text(
                        text = formatArabicMarks(paper.totalMarks),
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            Text(
                text = "انتهت الأسئلة — مع أطيب التمنيات بالتوفيق.",
                fontFamily = AlexandriaFontFamily,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            )

            Button(
                onClick = onOpenMarkScheme,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("open_mark_scheme_btn")
            ) {
                Icon(Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "عرض نموذج الإجابة ومخطط الدرجات",
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp
                )
            }

            OutlinedButton(
                onClick = onCreateNewExam,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("new_exam_from_footer_btn")
            ) {
                Text(
                    text = "إنشاء امتحان جديد",
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun ExamMarkSchemeScrollContent(
    paper: GeneratedExamPaper,
    selectedMcqAnswers: Map<String, Int>,
    selectedTfAnswers: Map<String, Boolean>,
    writtenAnswers: Map<String, String>,
    onBackToSheet: () -> Unit,
    onCreateNewExam: () -> Unit
) {
    // Calculate objective score if student answered any MCQ / True-False questions
    val objectiveScore = remember(paper, selectedMcqAnswers, selectedTfAnswers) {
        var earnedMarks = 0
        var totalObjectiveMarks = 0
        var answeredCount = 0
        paper.sections.forEach { sec ->
            sec.questions.forEach { q ->
                when (q.type) {
                    ExamQuestionType.MCQ -> {
                        totalObjectiveMarks += q.marks
                        val chosen = selectedMcqAnswers[q.id]
                        if (chosen != null) {
                            answeredCount++
                            if (chosen == q.correctOptionIndex) earnedMarks += q.marks
                        }
                    }
                    ExamQuestionType.TRUE_FALSE -> {
                        totalObjectiveMarks += q.marks
                        val chosen = selectedTfAnswers[q.id]
                        if (chosen != null) {
                            answeredCount++
                            if (chosen == q.correctBoolean) earnedMarks += q.marks
                        }
                    }
                    else -> Unit
                }
            }
        }
        Triple(answeredCount, earnedMarks, totalObjectiveMarks)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("exam_mark_scheme_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header banner for Answer Key & Mark Scheme
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ExamEmeraldSoft,
                border = BorderStroke(1.3.dp, ExamEmerald.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FactCheck,
                            contentDescription = "نموذج الإجابة",
                            tint = ExamEmerald,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "نموذج الإجابة ومخطط توزيع الدرجات",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                            color = ExamEmerald
                        )
                    }
                    Text(
                        text = "${paper.examTitle} • المجموع الكلي: ${formatArabicMarks(paper.totalMarks)}",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 12.5.sp,
                        color = Color(0xFF065F46)
                    )

                    val (answeredObj, earnedObjMarks, totalObjMarks) = objectiveScore
                    if (answeredObj > 0 && totalObjMarks > 0) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, ExamEmerald.copy(alpha = 0.3f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        ) {
                            Text(
                                text = "نتيجة أسئلتك الموضوعية (اختيار من متعدد + صح وخطأ): $earnedObjMarks من $totalObjMarks درجة",
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                color = ExamEmerald,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }
        }

        // Section-by-section Mark Scheme Cards
        paper.sections.forEach { section ->
            item(key = "ms_section_${section.sectionNumber}") {
                ExamSectionHeaderBanner(section = section)
            }

            section.questions.forEach { q ->
                item(key = "ms_${q.id}") {
                    MarkSchemeQuestionCard(
                        question = q,
                        studentMcqIndex = selectedMcqAnswers[q.id],
                        studentTfValue = selectedTfAnswers[q.id],
                        studentWrittenAnswer = writtenAnswers[q.id].orEmpty()
                    )
                }
            }
        }

        // Bottom actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onBackToSheet,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text("العودة لورقة الأسئلة", fontFamily = AlexandriaFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                }
                Button(
                    onClick = onCreateNewExam,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text("امتحان جديد", fontFamily = AlexandriaFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MarkSchemeQuestionCard(
    question: ExamQuestionItem,
    studentMcqIndex: Int?,
    studentTfValue: Boolean?,
    studentWrittenAnswer: String
) {
    val objectiveStatus: Boolean? = when (question.type) {
        ExamQuestionType.MCQ -> studentMcqIndex?.let { it == question.correctOptionIndex }
        ExamQuestionType.TRUE_FALSE -> studentTfValue?.let { it == question.correctBoolean }
        else -> null
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.2.dp,
            color = when (objectiveStatus) {
                true -> ExamEmerald.copy(alpha = 0.55f)
                false -> ExamCrimson.copy(alpha = 0.55f)
                null -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "سؤال ${question.numberInSection} • ${question.type.labelAr}",
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = sectionAccentColor(question.type)
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ExamEmeraldSoft
                ) {
                    Text(
                        text = formatArabicMarks(question.marks),
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = ExamEmerald,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = question.questionText,
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.5.sp,
                lineHeight = 21.sp,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Student's own answer comparison (if answered)
            when (question.type) {
                ExamQuestionType.MCQ -> if (studentMcqIndex != null) {
                    val chosenLetter = ArabicOptionLetters.getOrElse(studentMcqIndex) { "" }
                    val chosenText = question.options.getOrNull(studentMcqIndex).orEmpty()
                    StudentAnswerComparisonBadge(
                        isCorrect = objectiveStatus == true,
                        text = "إجابتك: ($chosenLetter) $chosenText"
                    )
                }
                ExamQuestionType.TRUE_FALSE -> if (studentTfValue != null) {
                    StudentAnswerComparisonBadge(
                        isCorrect = objectiveStatus == true,
                        text = "إجابتك: ${if (studentTfValue) "صح (✓)" else "خطأ (✗)"}"
                    )
                }
                else -> if (studentWrittenAnswer.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "إجابتك المكتوبة: $studentWrittenAnswer",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            // Model Answer Box
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ExamEmeraldSoft,
                border = BorderStroke(1.dp, ExamEmerald.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "الإجابة النموذجية",
                            tint = ExamEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "الإجابة النموذجية",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = ExamEmerald
                        )
                    }
                    val formattedModelAnswer = when (question.type) {
                        ExamQuestionType.MCQ -> {
                            val idx = question.correctOptionIndex ?: 0
                            val letter = ArabicOptionLetters.getOrElse(idx) { "" }
                            val opt = question.options.getOrNull(idx).orEmpty()
                            val extra = question.modelAnswer.takeIf { it.isNotBlank() && it != opt }
                            if (extra != null) "($letter) $opt\n$extra" else "($letter) $opt"
                        }
                        ExamQuestionType.TRUE_FALSE -> {
                            val tfLabel = if (question.correctBoolean == true) "صح (✓)" else "خطأ (✗)"
                            if (question.modelAnswer.isNotBlank()) "$tfLabel — ${question.modelAnswer}" else tfLabel
                        }
                        else -> question.modelAnswer
                    }
                    Text(
                        text = formattedModelAnswer,
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        lineHeight = 21.sp,
                        color = Color(0xFF064E3B)
                    )
                }
            }

            // Mark Scheme Rubric Box
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ExamIndigoSoft.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, ExamRoyalIndigo.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Assignment,
                            contentDescription = "مخطط الدرجات",
                            tint = ExamRoyalIndigo,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "مخطط توزيع الدرجات (Mark Scheme)",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = ExamRoyalIndigo
                        )
                    }
                    question.markScheme.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "• ${item.criterionText}",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = Color(0xFF1E1B4B),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = formatArabicMarks(item.marks),
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                color = ExamRoyalIndigo
                            )
                        }
                    }
                }
            }

            if (question.sourceReference.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ExamAmberSoft,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "المرجع: ${question.sourceReference}",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 11.5.sp,
                        color = ExamAmber,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StudentAnswerComparisonBadge(
    isCorrect: Boolean,
    text: String
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isCorrect) ExamEmeraldSoft else ExamCrimsonSoft,
        border = BorderStroke(1.dp, if (isCorrect) ExamEmerald.copy(alpha = 0.4f) else ExamCrimson.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = if (isCorrect) "✓ $text (إجابة صحيحة)" else "✗ $text",
            fontFamily = AlexandriaFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = if (isCorrect) ExamEmerald else ExamCrimson,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        )
    }
}

private fun sectionAccentColor(type: ExamQuestionType): Color = when (type) {
    ExamQuestionType.MCQ -> ExamRoyalIndigo
    ExamQuestionType.TRUE_FALSE -> ExamTealAccent
    ExamQuestionType.SHORT_ANSWER -> ExamAmber
    ExamQuestionType.ESSAY_PROBLEM -> ExamPrimaryNavy
}
