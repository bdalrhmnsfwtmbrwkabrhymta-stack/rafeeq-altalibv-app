package com.hawas.study.dofaati.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.ReadexProFontFamily
import com.hawas.study.dofaati.DofaatiViewModel
import com.hawas.study.dofaati.models.DofaatiAudioLesson
import com.hawas.study.dofaati.models.DofaatiRoute
import com.hawas.study.dofaati.models.DofaatiStudyFile
import com.hawas.study.dofaati.ui.theme.DofaatiAdaptiveScreenContainer
import com.hawas.study.dofaati.ui.theme.DofaatiAudioWaveform
import com.hawas.study.dofaati.ui.theme.DofaatiCard
import com.hawas.study.dofaati.ui.theme.DofaatiColors
import com.hawas.study.dofaati.ui.theme.DofaatiLtrText
import com.hawas.study.dofaati.ui.theme.DofaatiRoyalBlueHeader
import com.hawas.study.dofaati.ui.theme.formatDurationLtr

@Composable
fun SubjectResourcesScreen(viewModel: DofaatiViewModel) {
    val context = LocalContext.current
    val batches by viewModel.batches.collectAsStateWithLifecycle()
    val activeBatchId by viewModel.activeBatchId.collectAsStateWithLifecycle()
    val selectedSubjectId by viewModel.selectedSubjectId.collectAsStateWithLifecycle()
    val allLessons by viewModel.audioLessons.collectAsStateWithLifecycle()
    val allFiles by viewModel.studyFiles.collectAsStateWithLifecycle()
    val playingAudioId by viewModel.playingAudioId.collectAsStateWithLifecycle()
    val progressFraction by viewModel.audioProgressFraction.collectAsStateWithLifecycle()
    val isRecordingLesson by viewModel.isRecordingLesson.collectAsStateWithLifecycle()

    val batch = remember(batches, activeBatchId) {
        batches.firstOrNull { it.id == activeBatchId } ?: batches.firstOrNull()
    }
    val subject = remember(batch, selectedSubjectId) {
        batch?.subjects?.firstOrNull { it.id == selectedSubjectId } ?: batch?.subjects?.firstOrNull()
    }

    if (batch == null || subject == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(DofaatiColors.Background)
                .testTag("subject_resources_screen")
        ) {
            DofaatiRoyalBlueHeader(
                title = subject.name,
                subtitle = listOf(batch.gradeYear, batch.adminName)
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                onNavigateBack = { viewModel.navigateBack() },
                testTag = "subject_resources_header"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                DofaatiCard {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "اختر مادة دراسية من الدفعة أولًا",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = DofaatiColors.NavyInk,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = { viewModel.navigateBack() },
                            colors = ButtonDefaults.buttonColors(containerColor = DofaatiColors.RoyalBlue)
                        ) {
                            Text("رجوع", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        return
    }

    val subjectLessons = remember(allLessons, subject.id) {
        allLessons.filter { it.subjectId == subject.id }
    }
    val subjectFiles = remember(allFiles, subject.id) {
        allFiles.filter { it.subjectId == subject.id }
    }

    val subjectMeta = remember { SubjectContentMetaStore(context) }
    LaunchedEffect(subjectLessons, subjectFiles) {
        subjectLessons.forEach { subjectMeta.ensureCreated(it.id) }
        subjectFiles.forEach { subjectMeta.ensureCreated(it.id) }
    }
    var activeResourceTab by remember { mutableIntStateOf(0) }
    var selectedFileForAiSheet by remember { mutableStateOf<DofaatiStudyFile?>(null) }
    var expandedCategories by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.toggleLessonVoiceRecording(granted, subject.id)
    }

    val onToggleLessonRecord: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.toggleLessonVoiceRecording(true, subject.id)
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importAudioLessonFromUri(uri, subject.id)
        }
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importStudyPdfFromUri(uri, subject.id)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DofaatiColors.Background)
            .testTag("subject_resources_screen")
    ) {
        DofaatiRoyalBlueHeader(
            title = subject.name,
            subtitle = listOf(batch.gradeYear, batch.adminName)
                .filter { it.isNotBlank() }
                .joinToString(" · "),
            onNavigateBack = { viewModel.navigateBack() },
            testTag = "subject_resources_header"
        )

        DofaatiAdaptiveScreenContainer(
            modifier = Modifier.weight(1f),
            useSafeDrawing = false,
            landscapeLeftWeight = 0.50f,
            portraitContent = {
                Column(modifier = Modifier.fillMaxSize()) {
                    SegmentedResourcesToggle(
                        selectedIndex = activeResourceTab,
                        recordingsCount = subjectLessons.size,
                        filesCount = subjectFiles.size,
                        onSelect = { activeResourceTab = it }
                    )

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (activeResourceTab == 0) {
                            if (subjectLessons.isEmpty()) {
                                item {
                                    EmptyResourceStateCard(
                                        title = "لا توجد تسجيلات صوتية لهذه المادة بعد",
                                        subtitle = "اضغط على «تسجيل صوتي» أو «رفع صوت» لإضافة محاضرة والبدء بتفريغها بالذكاء الاصطناعي."
                                    )
                                }
                            } else {
                                val metaMap = remember(subjectLessons) {
                                    subjectMeta.metaForAll(subjectLessons.map { it.id })
                                }
                                val weeks = remember(subjectLessons, metaMap) {
                                    groupLessonsByWeek(subjectLessons, metaMap)
                                }
                                weeks.forEach { week ->
                                    item(key = "week_${week.label}") {
                                        Text(
                                            text = week.label,
                                            fontFamily = ReadexProFontFamily,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 12.sp,
                                            color = DofaatiColors.SlateMuted,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 6.dp)
                                        )
                                    }
                                    items(week.lessons, key = { it.id }) { lesson ->
                                        RecordingRow(
                                            lesson = lesson,
                                            meta = metaMap[lesson.id],
                                            isPlaying = playingAudioId == lesson.id,
                                            progressFraction = if (playingAudioId == lesson.id) progressFraction else 0f,
                                            onTogglePlay = { viewModel.toggleAudioPlayback(lesson.id, lesson.audioUri) },
                                            onOpenAiTranscript = { viewModel.openAudioTranscript(lesson.id) },
                                            onDelete = { viewModel.deleteAudioLesson(lesson.id) }
                                        )
                                    }
                                }
                            }
                        } else {
                            if (subjectFiles.isEmpty()) {
                                item {
                                    EmptyResourceStateCard(
                                        title = "لا توجد ملازم أو ملفات PDF لهذه المادة بعد",
                                        subtitle = "اضغط على «رفع PDF» لإضافة ملزمة وتحليل محتواها لإنشاء اختبارات وخرائط ذهنية."
                                    )
                                }
                            } else {
                                val fileMeta = remember(subjectFiles) {
                                    subjectMeta.metaForAll(subjectFiles.map { it.id })
                                }
                                val byCategory = remember(subjectFiles, fileMeta) {
                                    SubjectContentMetaStore.CATEGORIES.map { cat ->
                                        cat to subjectFiles.filter {
                                            SubjectContentMetaStore.normalizeCategory(
                                                fileMeta[it.id]?.category ?: SubjectContentMetaStore.CATEGORY_OTHER
                                            ) == cat
                                        }
                                    }.filter { it.second.isNotEmpty() }
                                }
                                byCategory.forEach { (category, files) ->
                                    val expanded = expandedCategories[category] ?: true
                                    item(key = "cat_$category") {
                                        FileCategoryHeader(
                                            category = category,
                                            count = files.size,
                                            expanded = expanded,
                                            onToggle = {
                                                expandedCategories = expandedCategories +
                                                    (category to !expanded)
                                            }
                                        )
                                    }
                                    if (expanded) {
                                        items(files.chunked(2), key = { row -> row.joinToString("|") { it.id } }) { row ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                row.forEach { file ->
                                                    FileGridCard(
                                                        file = file,
                                                        meta = fileMeta[file.id],
                                                        modifier = Modifier.weight(1f),
                                                        onOpenAiSheet = { selectedFileForAiSheet = file },
                                                        onDelete = { viewModel.deleteStudyFile(file.id) }
                                                    )
                                                }
                                                if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            landscapeLeftPane = {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    if (subjectLessons.isEmpty()) {
                        item {
                            EmptyResourceStateCard(
                                title = "لا توجد تسجيلات صوتية",
                                subtitle = "استخدم أزرار الأعلى لتسجيل أو رفع ملف صوتي."
                            )
                        }
                    } else {
                        items(subjectLessons, key = { it.id }) { lesson ->
                            AudioLessonPlayerCard(
                                lesson = lesson,
                                isPlaying = playingAudioId == lesson.id,
                                progressFraction = if (playingAudioId == lesson.id) progressFraction else 0f,
                                onTogglePlay = { viewModel.toggleAudioPlayback(lesson.id, lesson.audioUri) },
                                onOpenAiTranscript = { viewModel.openAudioTranscript(lesson.id) },
                                onDelete = { viewModel.deleteAudioLesson(lesson.id) }
                            )
                        }
                    }
                }
            },
            landscapeRightPane = {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    if (subjectFiles.isEmpty()) {
                        item {
                            EmptyResourceStateCard(
                                title = "لا توجد ملفات PDF",
                                subtitle = "ارفع ملزمة أو ملفًا نصيًا لاستخراج الأسئلة والبطاقات."
                            )
                        }
                    } else {
                        items(subjectFiles, key = { it.id }) { file ->
                            StudyFileRowCard(
                                file = file,
                                onOpenAiSheet = { selectedFileForAiSheet = file },
                                onDelete = { viewModel.deleteStudyFile(file.id) }
                            )
                        }
                    }
                }
            }
        )

        SubjectBottomActionBar(
            tabIndex = activeResourceTab,
            isRecording = isRecordingLesson,
            onToggleRecord = onToggleLessonRecord,
            onUploadAudio = { audioPickerLauncher.launch(arrayOf("audio/*")) },
            onUploadPdf = { pdfPickerLauncher.launch(arrayOf("application/pdf", "text/plain")) }
        )
    }

    selectedFileForAiSheet?.let { file ->
        AiStudyActionsBottomSheet(
            fileTitle = file.title,
            onDismiss = { selectedFileForAiSheet = null },
            onInteractiveQuiz = {
                selectedFileForAiSheet = null
                viewModel.navigateTo(DofaatiRoute.BULK_AI_GENERATOR)
            },
            onQuestionBankAndFlashcards = {
                val contextText = file.extractedText.ifBlank { file.title }
                selectedFileForAiSheet = null
                viewModel.generateMindMapAndCardsWithAi(contextText, file.title)
                viewModel.navigateTo(DofaatiRoute.MIND_MAP_FLASHCARDS)
            },
            onMindMap = {
                val contextText = file.extractedText.ifBlank { file.title }
                selectedFileForAiSheet = null
                viewModel.generateMindMapAndCardsWithAi(contextText, file.title)
                viewModel.navigateTo(DofaatiRoute.MIND_MAP_FLASHCARDS)
            }
        )
    }
}

@Composable
private fun SubjectResourceActionsBar(
    isRecording: Boolean,
    onToggleRecord: () -> Unit,
    onUploadAudio: () -> Unit,
    onUploadPdf: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = onToggleRecord,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRecording) DofaatiColors.RedAlert else DofaatiColors.RoyalBlue
            ),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("btn_record_audio_lesson")
        ) {
            Icon(
                imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (isRecording) "إيقاف الحفظ" else "تسجيل صوتي",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }

        OutlinedButton(
            onClick = onUploadAudio,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.2.dp, DofaatiColors.RoyalBlue),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("btn_upload_audio_lesson")
        ) {
            Icon(Icons.Default.AudioFile, contentDescription = null, tint = DofaatiColors.RoyalBlue, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "رفع صوت",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = DofaatiColors.RoyalBlue
            )
        }

        OutlinedButton(
            onClick = onUploadPdf,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.2.dp, DofaatiColors.RedAlert.copy(alpha = 0.7f)),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("btn_upload_pdf_file")
        ) {
            Icon(Icons.Default.UploadFile, contentDescription = null, tint = DofaatiColors.RedAlert, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "رفع PDF",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = DofaatiColors.RedAlert
            )
        }
    }
}

@Composable
private fun EmptyResourceStateCard(
    title: String,
    subtitle: String
) {
    DofaatiCard(
        borderColor = DofaatiColors.RoyalBlueTint,
        borderWidth = 1.2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp,
                color = DofaatiColors.NavyInk,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                fontFamily = ReadexProFontFamily,
                fontSize = 12.5.sp,
                color = DofaatiColors.SlateMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SegmentedResourcesToggle(
    selectedIndex: Int,
    recordingsCount: Int,
    filesCount: Int,
    onSelect: (Int) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(24.dp),
        color = DofaatiColors.RoyalBlueTint
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
        ) {
            listOf("الريكوردات ($recordingsCount)", "الملفات ($filesCount)").forEachIndexed { idx, label ->
                val active = selectedIndex == idx
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onSelect(idx) }
                        .testTag("subject_resource_toggle_$idx"),
                    shape = RoundedCornerShape(20.dp),
                    color = if (active) DofaatiColors.RoyalBlue else Color.Transparent
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = if (active) Color.White else DofaatiColors.RoyalBlueDark
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioLessonPlayerCard(
    lesson: DofaatiAudioLesson,
    isPlaying: Boolean,
    progressFraction: Float,
    onTogglePlay: () -> Unit,
    onOpenAiTranscript: () -> Unit,
    onDelete: () -> Unit
) {
    DofaatiCard(modifier = Modifier.testTag("audio_lesson_card_${lesson.id}")) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = lesson.title,
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    color = DofaatiColors.NavyInk,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "حذف التسجيل", tint = DofaatiColors.RedAlert)
                }
                OutlinedButton(
                    onClick = onOpenAiTranscript,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.5.dp, DofaatiColors.RoyalBlue),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = DofaatiColors.RoyalBlue),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("btn_transcribe_ai_${lesson.id}")
                ) {
                    Icon(Icons.Default.Psychology, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "فرّغه AI",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FilledIconButton(
                    onClick = onTogglePlay,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = DofaatiColors.RoyalBlue),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_play_lesson_${lesson.id}")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "إيقاف مؤقت" else "تشغيل",
                        tint = Color.White
                    )
                }
                DofaatiAudioWaveform(
                    peaks = lesson.waveformPeaks,
                    progressFraction = progressFraction,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (lesson.transcriptText.isNotBlank()) "تم التفريغ" else "جاهز للتفريغ",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 11.5.sp,
                    color = if (lesson.transcriptText.isNotBlank()) DofaatiColors.EmeraldGreen else DofaatiColors.SlateMuted
                )
                DofaatiLtrText(
                    text = "${formatDurationLtr((lesson.durationSec * progressFraction).toInt())} / ${formatDurationLtr(lesson.durationSec)}",
                    fontSize = 12.sp,
                    color = DofaatiColors.SlateMuted
                )
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "مستوى الصوت", tint = DofaatiColors.RoyalBlue, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun StudyFileRowCard(
    file: DofaatiStudyFile,
    onOpenAiSheet: () -> Unit,
    onDelete: () -> Unit
) {
    DofaatiCard(
        modifier = Modifier.testTag("study_file_card_${file.id}"),
        onClick = onOpenAiSheet
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFFEE2E2)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = "PDF", tint = DofaatiColors.RedAlert, modifier = Modifier.size(26.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.title,
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = DofaatiColors.NavyInk
                )
                Text(
                    text = "${file.pageCount} صفحة · ${file.fileSizeLabel}",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = DofaatiColors.SlateMuted
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(42.dp)) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "حذف الملف", tint = DofaatiColors.RedAlert)
            }
            FilledTonalIconButton(
                onClick = onOpenAiSheet,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = DofaatiColors.RoyalBlueSoft,
                    contentColor = DofaatiColors.RoyalBlue
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("btn_open_ai_sheet_${file.id}")
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = "إجراءات الذكاء الاصطناعي")
            }
        }
    }
}


/** أسبوع ميلادي يبدأ السبت — تجميع الريكوردات زي المرجع. */
internal data class LessonWeek(
    val label: String,
    val startMillis: Long,
    val lessons: List<DofaatiAudioLesson>
)

/**
 * بيجمّع الريكوردات بالأسبوع، الأحدث فوق. التاريخ بييجي من الطبقة الوصفية
 * (SubjectContentMetaStore دلوقتي، وحقل created_at من السيرفر بكرة).
 */
internal fun groupLessonsByWeek(
    lessons: List<DofaatiAudioLesson>,
    meta: Map<String, SubjectContentMetaStore.Meta>
): List<LessonWeek> {
    if (lessons.isEmpty()) return emptyList()
    val fmt = java.text.SimpleDateFormat("d MMMM", java.util.Locale("ar"))
    val cal = java.util.Calendar.getInstance()

    fun weekStartOf(millis: Long): Long {
        cal.timeInMillis = millis
        cal.firstDayOfWeek = java.util.Calendar.SATURDAY
        cal.set(java.util.Calendar.DAY_OF_WEEK, java.util.Calendar.SATURDAY)
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    val dated = lessons.mapNotNull { lesson ->
        val ts = meta[lesson.id]?.createdAt ?: 0L
        if (ts > 0L) lesson to ts else null
    }.sortedByDescending { it.second }
    val undated = lessons.filter { (meta[it.id]?.createdAt ?: 0L) <= 0L }

    val groups = LinkedHashMap<Long, MutableList<DofaatiAudioLesson>>()
    dated.forEach { (lesson, ts) ->
        groups.getOrPut(weekStartOf(ts)) { mutableListOf() }.add(lesson)
    }
    val orderedStarts = groups.keys.sorted()
    val weeks = groups.entries.sortedByDescending { it.key }.map { (start, items) ->
        LessonWeek(
            label = "الأسبوع ${orderedStarts.indexOf(start) + 1} · من ${fmt.format(java.util.Date(start))} لـ ${fmt.format(java.util.Date(start + 6L * 24 * 60 * 60 * 1000))}",
            startMillis = start,
            lessons = items
        )
    }
    return if (undated.isEmpty()) weeks
    else weeks + LessonWeek(label = "من غير تاريخ", startMillis = 0L, lessons = undated)
}

/** صف ريكورد زي المرجع: أيقونة، عنوان، سطر واحد، شارة «جديد» وشيب «فرعه». */
@Composable
private fun RecordingRow(
    lesson: DofaatiAudioLesson,
    meta: SubjectContentMetaStore.Meta?,
    isPlaying: Boolean,
    progressFraction: Float,
    onTogglePlay: () -> Unit,
    onOpenAiTranscript: () -> Unit,
    onDelete: () -> Unit
) {
    val dateLabel = remember(meta?.createdAt) {
        val ts = meta?.createdAt ?: 0L
        if (ts <= 0L) "" else java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale("ar"))
            .format(java.util.Date(ts))
    }
    val minutes = lesson.durationSec / 60
    val metaParts = buildList {
        if (dateLabel.isNotBlank()) add(dateLabel)
        if (minutes > 0) add("$minutes د")
        val plays = meta?.playCount ?: 0
        if (plays > 0) add("سمعته $plays مرة")
    }
    DofaatiCard(modifier = Modifier.testTag("recording_row_${lesson.id}")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFE0F2FE),
                modifier = Modifier
                    .size(46.dp)
                    .clickable(onClick = onTogglePlay)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.Headphones,
                        contentDescription = if (isPlaying) "إيقاف" else "تشغيل",
                        tint = Color(0xFF0369A1),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = lesson.title,
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    color = DofaatiColors.NavyInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" · "),
                        fontFamily = ReadexProFontFamily,
                        fontSize = 11.5.sp,
                        color = DofaatiColors.SlateMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if ((meta?.createdAt ?: 0L) > (meta?.lastSeenAt ?: 0L)) {
                    Surface(shape = RoundedCornerShape(50), color = Color(0xFFFEF3C7)) {
                        Text(
                            text = "جديد",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = Color(0xFF92400E),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                if (lesson.transcriptText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xFFEDE9FE),
                        modifier = Modifier.clickable(onClick = onOpenAiTranscript)
                    ) {
                        Text(
                            text = "فرعه",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = Color(0xFF6D28D9),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
        if (isPlaying && progressFraction > 0f) {
            androidx.compose.material3.LinearProgressIndicator(
                progress = progressFraction.coerceIn(0f, 1f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp),
                color = DofaatiColors.RoyalBlue
            )
        }
    }
}

/** هيدر تصنيف الملفات: عنوان قابل للطي زي المرجع. */
@Composable
private fun FileCategoryHeader(
    category: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 6.dp)
            .testTag("file_category_$category"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = if (expanded) "⌄" else "›",
            fontFamily = ReadexProFontFamily,
            fontSize = 16.sp,
            color = DofaatiColors.SlateMuted
        )
        Text(
            text = "$category $count",
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 13.5.sp,
            color = DofaatiColors.NavyInk
        )
    }
}

/** كارت ملف في شبكة عمودين: صورة أول صفحة (لو اتقدرت)، عدد الصفحات، وزرار الـAI. */
@Composable
private fun FileGridCard(
    file: DofaatiStudyFile,
    meta: SubjectContentMetaStore.Meta?,
    modifier: Modifier = Modifier,
    onOpenAiSheet: () -> Unit,
    onDelete: () -> Unit
) {
    val thumbnail by producePdfThumbnail(file.fileUri)
    Column(modifier = modifier.testTag("file_card_${file.id}")) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFFFEF2F2),
            border = BorderStroke(1.dp, Color(0xFFFDE2E2)),
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail!!.asImageBitmap(),
                        contentDescription = file.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.PictureAsPdf,
                            contentDescription = null,
                            tint = Color(0xFFDC2626),
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }
                if (file.pageCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = "${file.pageCount} صفحة",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF7C3AED),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(30.dp)
                        .clickable(onClick = onOpenAiSheet)
                        .testTag("file_ai_${file.id}")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "إجراءات بالذكاء الاصطناعي",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                if ((meta?.playCount ?: 0) > 0) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .size(24.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = null,
                                tint = DofaatiColors.RoyalBlue,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }
        }
        Text(
            text = file.title,
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 12.5.sp,
            color = DofaatiColors.NavyInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp)
        )
        val metaLine = buildList {
            if (file.pageCount > 0) add("${file.pageCount} صفحة")
            if (file.fileSizeLabel.isNotBlank()) add(file.fileSizeLabel)
        }.joinToString(" · ")
        if (metaLine.isNotBlank()) {
            Text(
                text = metaLine,
                fontFamily = ReadexProFontFamily,
                fontSize = 11.sp,
                color = DofaatiColors.SlateMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** أول صفحة من الـPDF كصورة مصغّرة. لو الملف مش متاح أو مش PDF بترجع null (من غير صورة مخترعة). */
@Composable
private fun producePdfThumbnail(uriString: String): androidx.compose.runtime.State<android.graphics.Bitmap?> =
    androidx.compose.runtime.produceState<android.graphics.Bitmap?>(initialValue = null, uriString) {
        if (uriString.isBlank()) return@produceState
        value = withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val path = when {
                    uriString.startsWith("file://") -> uriString.removePrefix("file://")
                    uriString.startsWith("/") -> uriString
                    else -> return@runCatching null
                }
                val file = java.io.File(path)
                if (!file.exists()) return@runCatching null
                val pfd = android.os.ParcelFileDescriptor.open(
                    file,
                    android.os.ParcelFileDescriptor.MODE_READ_ONLY
                )
                val renderer = android.graphics.pdf.PdfRenderer(pfd)
                val page = renderer.openPage(0)
                val width = (page.width / 2).coerceAtLeast(1)
                val height = (page.height / 2).coerceAtLeast(1)
                val bitmap = android.graphics.Bitmap.createBitmap(
                    width,
                    height,
                    android.graphics.Bitmap.Config.ARGB_8888
                )
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()
                renderer.close()
                pfd.close()
                bitmap
            }.getOrNull()
        }
    }

/** الزرار الثابت أسفل الشاشة: «ارفع ريكورد» أو «ارفع ملف» حسب التاب. */
@Composable
private fun SubjectBottomActionBar(
    tabIndex: Int,
    isRecording: Boolean,
    onToggleRecord: () -> Unit,
    onUploadAudio: () -> Unit,
    onUploadPdf: () -> Unit
) {
    Surface(
        color = DofaatiColors.Background,
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (tabIndex == 0) {
                Button(
                    onClick = onToggleRecord,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRecording) Color(0xFFDC2626) else Color(0xFF15803D)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("btn_subject_record")
                ) {
                    Icon(
                        imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isRecording) "وقّف التسجيل" else "ارفع ريكورد",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
                OutlinedButton(
                    onClick = onUploadAudio,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.height(50.dp)
                ) {
                    Text("صوت", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onUploadPdf,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF15803D)),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("btn_subject_upload_file")
                ) {
                    Icon(
                        imageVector = Icons.Default.UploadFile,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "ارفع ملف",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }
}
