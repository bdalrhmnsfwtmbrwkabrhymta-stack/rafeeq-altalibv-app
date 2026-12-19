package com.hawas.study.dofaati.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.ReadexProFontFamily
import com.hawas.study.dofaati.DofaatiViewModel
import com.hawas.study.dofaati.models.DofaatiAudioLesson
import com.hawas.study.dofaati.ui.theme.DofaatiAdaptiveScreenContainer
import com.hawas.study.dofaati.ui.theme.DofaatiAudioWaveform
import com.hawas.study.dofaati.ui.theme.DofaatiCard
import com.hawas.study.dofaati.ui.theme.DofaatiColors
import com.hawas.study.dofaati.ui.theme.DofaatiLtrText
import com.hawas.study.dofaati.ui.theme.DofaatiRoyalBlueHeader
import com.hawas.study.dofaati.ui.theme.formatDurationLtr
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.media.MediaRecorder
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.BufferedOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.Upload
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
fun AudioTranscriptSummaryScreen(viewModel: DofaatiViewModel) {
    val lessons by viewModel.audioLessons.collectAsStateWithLifecycle()
    val activeLessonId by viewModel.activeLessonId.collectAsStateWithLifecycle()
    val playingAudioId by viewModel.playingAudioId.collectAsStateWithLifecycle()
    val audioProgress by viewModel.audioProgressFraction.collectAsStateWithLifecycle()
    val isTranscribing by viewModel.isTranscribingAudio.collectAsStateWithLifecycle()
    val isConverting by viewModel.isConvertingTranscript.collectAsStateWithLifecycle()

    val lesson = remember(lessons, activeLessonId) {
        lessons.firstOrNull { it.id == activeLessonId } ?: lessons.firstOrNull()
    }

    if (lesson == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(DofaatiColors.Background)
                .testTag("audio_transcript_root")
        ) {
            DofaatiRoyalBlueHeader(
                title = "تفريغ الريكورد والملخص الذكي",
                subtitle = "لا يوجد تسجيل صوتي محدد",
                onNavigateBack = { viewModel.navigateBack() },
                testTag = "audio_transcript_header"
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
                            text = "سجّل أو ارفع مقطعًا صوتيًا من صفحة المادة أولًا لتفريغه وتلخيصه.",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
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

    var editableTranscript by remember(lesson.id, lesson.transcriptText) {
        mutableStateOf(lesson.transcriptText)
    }
    var selectedQuestionCount by remember { mutableIntStateOf(20) }

    val triggerConvertToQuiz: () -> Unit = {
        viewModel.convertCurrentTranscriptToQuestions(questionCount = selectedQuestionCount) { generated ->
            viewModel.launchQuizFromQuestions(
                title = "تحدي ${lesson.title} (${generated.size} سؤال)",
                questions = generated
            )
        }
    }

    DofaatiAdaptiveScreenContainer(
        useSafeDrawing = false,
        landscapeLeftWeight = 0.48f,
        portraitContent = {
            Scaffold(
                containerColor = DofaatiColors.Background,
                topBar = {
                    DofaatiRoyalBlueHeader(
                        title = "تفريغ الريكورد والملخص الذكي",
                        subtitle = lesson.title,
                        onNavigateBack = { viewModel.navigateBack() },
                        testTag = "audio_transcript_header"
                    )
                },
                bottomBar = {
                    Surface(
                        color = Color.White,
                        shadowElevation = 8.dp,
                        border = BorderStroke(1.dp, DofaatiColors.BorderSoft)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuestionCountChipRow(
                                selectedCount = selectedQuestionCount,
                                onSelect = { selectedQuestionCount = it }
                            )
                            ConvertTranscriptToQuestionsButton(
                                selectedCount = selectedQuestionCount,
                                isConverting = isConverting,
                                onClick = triggerConvertToQuiz
                            )
                        }
                    }
                }
            ) { innerPadding ->
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .testTag("audio_transcript_root"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        SyncedTranscriptAudioCard(
                            lesson = lesson,
                            editableTranscript = editableTranscript,
                            onTranscriptChange = { editableTranscript = it },
                            isPlaying = playingAudioId == lesson.id,
                            progress = if (playingAudioId == lesson.id) audioProgress else 0f,
                            isTranscribing = isTranscribing,
                            onTogglePlay = { viewModel.toggleAudioPlayback(lesson.id, lesson.audioUri) },
                            onSaveNotes = {
                                viewModel.updateLessonTranscriptManual(
                                    lessonId = lesson.id,
                                    transcriptText = editableTranscript,
                                    laws = lesson.extractedLaws,
                                    examPoints = lesson.importantExamPoints
                                )
                            },
                            onAiTranscribe = {
                                viewModel.transcribeLessonWithAi(lesson.id, editableTranscript)
                            }
                        )
                    }
                    item {
                        ExtractedLawsCard(laws = lesson.extractedLaws)
                    }
                    item {
                        ImportantExamPointsCard(points = lesson.importantExamPoints)
                    }
                }
            }
        },
        landscapeLeftPane = {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DofaatiRoyalBlueHeader(
                    title = "تفريغ الريكورد والملخص الذكي",
                    subtitle = lesson.title,
                    onNavigateBack = { viewModel.navigateBack() },
                    testTag = "audio_transcript_header_land"
                )
                Box(modifier = Modifier.weight(1f)) {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 8.dp)
                    ) {
                        item {
                            SyncedTranscriptAudioCard(
                                lesson = lesson,
                                editableTranscript = editableTranscript,
                                onTranscriptChange = { editableTranscript = it },
                                isPlaying = playingAudioId == lesson.id,
                                progress = if (playingAudioId == lesson.id) audioProgress else 0f,
                                isTranscribing = isTranscribing,
                                onTogglePlay = { viewModel.toggleAudioPlayback(lesson.id, lesson.audioUri) },
                                onSaveNotes = {
                                    viewModel.updateLessonTranscriptManual(
                                        lessonId = lesson.id,
                                        transcriptText = editableTranscript,
                                        laws = lesson.extractedLaws,
                                        examPoints = lesson.importantExamPoints
                                    )
                                },
                                onAiTranscribe = {
                                    viewModel.transcribeLessonWithAi(lesson.id, editableTranscript)
                                }
                            )
                        }
                    }
                }
                QuestionCountChipRow(
                    selectedCount = selectedQuestionCount,
                    onSelect = { selectedQuestionCount = it }
                )
                ConvertTranscriptToQuestionsButton(
                    selectedCount = selectedQuestionCount,
                    isConverting = isConverting,
                    onClick = triggerConvertToQuiz
                )
            }
        },
        landscapeRightPane = {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                item { ExtractedLawsCard(laws = lesson.extractedLaws) }
                item { ImportantExamPointsCard(points = lesson.importantExamPoints) }
            }
        }
    )
}

@Composable
private fun QuestionCountChipRow(
    selectedCount: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(10, 20, 50).forEach { count ->
            val active = selectedCount == count
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelect(count) },
                shape = RoundedCornerShape(10.dp),
                color = if (active) DofaatiColors.RoyalBlueSoft else DofaatiColors.Background,
                border = BorderStroke(1.dp, if (active) DofaatiColors.RoyalBlue else DofaatiColors.BorderSoft)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "$count سؤال",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (active) DofaatiColors.RoyalBlueDark else DofaatiColors.SlateMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncedTranscriptAudioCard(
    lesson: DofaatiAudioLesson,
    editableTranscript: String,
    onTranscriptChange: (String) -> Unit,
    isPlaying: Boolean,
    progress: Float,
    isTranscribing: Boolean,
    onTogglePlay: () -> Unit,
    onSaveNotes: () -> Unit,
    onAiTranscribe: () -> Unit
) {
    DofaatiCard(
        borderColor = DofaatiColors.RoyalBlueTint,
        borderWidth = 1.5.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onTogglePlay,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(DofaatiColors.RoyalBlue)
                            .testTag("btn_transcript_play_audio")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "إيقاف مؤقت" else "تشغيل الدرس",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column {
                        Text(
                            text = lesson.title,
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = DofaatiColors.NavyInk
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = DofaatiColors.RoyalBlue,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "تفريغ نصي وملاحظات الدرس",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 12.sp,
                                color = DofaatiColors.SlateMuted
                            )
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DofaatiColors.RoyalBlueSoft
                ) {
                    DofaatiLtrText(
                        text = formatDurationLtr(lesson.durationSec),
                        fontSize = 12.5.sp,
                        color = DofaatiColors.RoyalBlueDark,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            DofaatiAudioWaveform(
                peaks = lesson.waveformPeaks,
                progressFraction = progress,
                activeColor = DofaatiColors.RoyalBlue,
                inactiveColor = DofaatiColors.RoyalBlueTint
            )

            HorizontalDivider(color = DofaatiColors.BorderSoft)

            Text(
                text = "نص التفريغ أو الملاحظات:",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                color = DofaatiColors.RoyalBlueDark
            )

            OutlinedTextField(
                value = editableTranscript,
                onValueChange = onTranscriptChange,
                placeholder = {
                    Text(
                        text = "اضغط «تفريغ وتلخيص بالذكاء الاصطناعي» لقراءة الصوت مباشرة أو اكتب ملخص المحاضرة هنا...",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.5.sp
                    )
                },
                minLines = 4,
                maxLines = 8,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("transcript_full_text")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onAiTranscribe,
                    enabled = !isTranscribing,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DofaatiColors.RoyalBlue),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp)
                        .testTag("btn_ai_transcribe_audio")
                ) {
                    if (isTranscribing) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("جاري التفريغ...", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    } else {
                        Icon(Icons.Default.Psychology, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تفريغ وتلخيص AI", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    }
                }
                OutlinedButton(
                    onClick = onSaveNotes,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 46.dp)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("حفظ", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
            }
        }
    }
}

@Composable
private fun ExtractedLawsCard(laws: List<String>) {
    DofaatiCard(modifier = Modifier.testTag("card_extracted_laws")) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(DofaatiColors.RoyalBlueSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Balance,
                        contentDescription = null,
                        tint = DofaatiColors.RoyalBlue,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "أهم القوانين والمفاهيم المستخرجة",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    color = DofaatiColors.NavyInk
                )
            }

            if (laws.isEmpty()) {
                Text(
                    text = "ستظهر القوانين والمصطلحات الأساسية هنا فور تشغيل التفريغ الذكي.",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.5.sp,
                    color = DofaatiColors.SlateMuted
                )
            } else {
                laws.forEachIndexed { idx, law ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = DofaatiColors.RoyalBlueSoft,
                        border = BorderStroke(1.dp, DofaatiColors.RoyalBlueTint)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(DofaatiColors.RoyalBlue),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    fontFamily = ReadexProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp,
                                    color = Color.White
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = law,
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = DofaatiColors.NavyInk
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportantExamPointsCard(points: List<String>) {
    DofaatiCard(modifier = Modifier.testTag("card_important_exam_points")) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(DofaatiColors.EmeraldGreen.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.FactCheck,
                        contentDescription = null,
                        tint = DofaatiColors.EmeraldGreen,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "نقاط الامتحانات الهامة",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    color = DofaatiColors.NavyInk
                )
            }

            if (points.isEmpty()) {
                Text(
                    text = "لم تُستخرج نقاط امتحانية بعد.",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.5.sp,
                    color = DofaatiColors.SlateMuted
                )
            } else {
                points.forEach { pt ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = DofaatiColors.EmeraldGreen.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, DofaatiColors.EmeraldGreen.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "★",
                                fontSize = 14.sp,
                                color = DofaatiColors.AmberGold
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = pt,
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                color = DofaatiColors.NavyInk
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConvertTranscriptToQuestionsButton(
    selectedCount: Int,
    isConverting: Boolean,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = !isConverting,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = DofaatiColors.RoyalBlue),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("btn_convert_transcript_to_50")
    ) {
        if (isConverting) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "جاري توليد $selectedCount سؤالًا حقيقيًا...",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        } else {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "تحويل التفريغ إلى $selectedCount سؤال تفاعلي >",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp
            )
        }
    }
}

// ===== قسم المحاضرات + عارض المرفقات (نفس الحزمة) =====
/**
 * محاضرة محفوظة على الجهاز: الصوت (اختياري) + النص المفرغ + العنوان والمادة.
 * مفيش قاعدة بيانات جديدة — ملفات JSON جوه مجلد التطبيق، عشان ما نلمسش قاعدة البيانات المحلية.
 */
data class Lecture(
    val id: String,
    val title: String,
    val subject: String,
    val mode: String,
    val transcript: String,
    val createdAtMillis: Long,
    val audioPath: String = ""
)

object LectureStore {
    private fun dir(context: Context): File {
        val d = File(context.filesDir, "lectures")
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun list(context: Context): List<Lecture> = runCatching {
        dir(context).listFiles()
            ?.filter { it.name.endsWith(".json") }
            ?.mapNotNull { readFile(it) }
            ?.sortedByDescending { it.createdAtMillis }
            ?: emptyList()
    }.getOrDefault(emptyList())

    fun get(context: Context, id: String): Lecture? = runCatching {
        val f = File(dir(context), "$id.json")
        if (f.exists()) readFile(f) else null
    }.getOrNull()

    fun save(context: Context, lecture: Lecture) {
        runCatching {
            val obj = JSONObject().apply {
                put("id", lecture.id)
                put("title", lecture.title)
                put("subject", lecture.subject)
                put("mode", lecture.mode)
                put("transcript", lecture.transcript)
                put("createdAtMillis", lecture.createdAtMillis)
                put("audioPath", lecture.audioPath)
            }
            File(dir(context), "${lecture.id}.json").writeText(obj.toString())
        }
    }

    fun delete(context: Context, id: String) {
        runCatching { File(dir(context), "$id.json").delete() }
    }

    fun audioFile(context: Context, id: String): File = File(dir(context), "$id.m4a")

    private fun readFile(f: File): Lecture? = runCatching {
        val obj = JSONObject(f.readText())
        Lecture(
            id = obj.optString("id"),
            title = obj.optString("title"),
            subject = obj.optString("subject"),
            mode = obj.optString("mode", "أدق"),
            transcript = obj.optString("transcript"),
            createdAtMillis = obj.optLong("createdAtMillis"),
            audioPath = obj.optString("audioPath")
        )
    }.getOrNull()
}

/**
 * محرك المحاضرات: تفريغ صوتي حقيقي (بيتبعت الصوت للموديل فعلًا) + أدوات النص.
 * كل دالة بترجع Result، ومفيش أي نتيجة ملفقة: لو الموديل مش متاح بترجع فشل واضح.
 */
class LectureAi(private val context: Context) {

    private val modelName = "gemini-3.8-flash"

    private fun model(json: Boolean = false) = Firebase.ai(backend = GenerativeBackend.googleAI())
        .generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.2f
                if (json) responseMimeType = "application/json"
            }
        )

    private fun isReady(): Boolean = FirebaseApp.getApps(context).isNotEmpty()

    private fun notReady(): IllegalStateException =
        IllegalStateException("محرك الذكاء الاصطناعي مش متاح دلوقتي. جرّب تاني بعد شوية.")

    /** تفريغ حقيقي: بيقرا بايتات الصوت/الفيديو وبيبعتهم للموديل مع التعليمات. */
    suspend fun transcribe(
        bytes: ByteArray,
        mimeType: String,
        mode: String,
        title: String,
        subject: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!isReady()) return@withContext Result.failure(notReady())
        if (bytes.isEmpty()) return@withContext Result.failure(IllegalArgumentException("التسجيل فاضي."))
        if (bytes.size > 18 * 1024 * 1024) {
            return@withContext Result.failure(
                IllegalArgumentException("الملف أكبر من ١٨ ميجا. اختار ملف أصغر أو سجّل جزء منه.")
            )
        }
        runCatching {
            val accuracy = when (mode) {
                "أسرع" -> "تفريغ سريع: ركّز على الكلام الأساسي وسيب التكرار."
                "أونلاين" -> "تفريغ كامل مع تنظيم المواضيع والعناوين."
                else -> "تفريغ دقيق جدًا: اكتب كل كلمة مهمة، ونظّم بعناوين ونقط، وحدد المصطلحات."
            }
            val prompt = buildString {
                append("فرّغ هذا التسجيل الصوتي لمحاضرة «$title» في مادة $subject.\n")
                append("$accuracy\n")
                append("اكتب النص العربي المنظم (مش ترجمة، ومش تعليق على الصوت).\n")
                append("لو الصوت مش واضح في جزء، اكتب [غير واضح] بدل ما تخترع كلام.\n")
                append("ممنوع تأليف أي محتوى مش مسموع في التسجيل.")
            }
            val res = model().generateContent(
                content {
                    inlineData(bytes, mimeType)
                    text(prompt)
                }
            )
            val out = res.text?.trim().orEmpty()
            if (out.isBlank()) throw IllegalStateException("الموديل مارجّعش نص. جرّب تاني.")
            out
        }
    }

    /** أداة نصية على المحاضرة: ملخص/أسئلة/المهم/أجزاء/كروت/امتحان/سؤال. */
    suspend fun tool(task: String, transcript: String, extra: String = ""): Result<String> =
        withContext(Dispatchers.IO) {
            if (!isReady()) return@withContext Result.failure(notReady())
            if (transcript.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("المحاضرة لسه مش مفرغة."))
            }
            runCatching {
                val instruction = when (task) {
                    "ملخص" -> "لخّص المحاضرة في نقاط مرتبة بعناوين، من غير أي كلام من بره النص."
                    "أسئلة" -> "اعمل أسئلة وإجاباتها من كلام المحاضرة نفسه، واذكر الإجابة بعد كل سؤال."
                    "المهم" -> "استخرج اللي الدكتور قال عليه إنه مهم أو هيجي في الامتحان، واذكره بنقط."
                    "أجزاء" -> "قسّم المحاضرة لأجزاء/موضوعات، وكل جزء بملخص صغير في سطرين."
                    "كروت" -> "اعمل كروت مراجعة: كل كارت سؤال في سطر وجوابه في السطر اللي بعده."
                    "امتحان" -> "اعمل امتحان قصير (١٠ أسئلة اختيار من متعدد) مع الإجابات الصحيحة في الآخر."
                    "اسأل" -> "جاوب على السؤال ده من كلام المحاضرة بس: $extra"
                    else -> "نظّم محتوى المحاضرة."
                }
                val prompt = "$instruction\n\nنص المحاضرة:\n${transcript.take(12000)}"
                val res = model().generateContent(prompt)
                val out = res.text?.trim().orEmpty()
                if (out.isBlank()) throw IllegalStateException("مفيش نتيجة. جرّب تاني.")
                out
            }
        }

    /** مقارنة محاضرتين. */
    suspend fun compare(first: String, second: String): Result<String> = withContext(Dispatchers.IO) {
        if (!isReady()) return@withContext Result.failure(notReady())
        if (first.isBlank() || second.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("محتاج محاضرتين مفرغتين على الأقل."))
        }
        runCatching {
            val prompt = buildString {
                append("قارن بين المحاضرتين، ورتّب النتيجة كده:\n")
                append("1) أوجه الشبه\n2) أوجه الاختلاف\n3) استنتاجات\n4) مصطلحات مشتركة\n5) توصيات للمذاكرة\n")
                append("كله من النصين بس، وممنوع تأليف حاجة مش موجودة.\n\n")
                append("المحاضرة الأولى:\n${first.take(8000)}\n\n")
                append("المحاضرة الثانية:\n${second.take(8000)}")
            }
            val res = model().generateContent(prompt)
            val out = res.text?.trim().orEmpty()
            if (out.isBlank()) throw IllegalStateException("مفيش نتيجة. جرّب تاني.")
            out
        }
    }
}

/** يقرا بايتات ملف (content:// أو مسار) ويرجّع البايتات ونوعها. */
fun readMediaBytes(context: Context, uriString: String): Pair<ByteArray, String>? = runCatching {
    val uri = Uri.parse(uriString)
    val bytes = when {
        uriString.startsWith("content://") ->
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        else -> File(uriString).takeIf { it.exists() }?.readBytes()
    } ?: return null
    val lower = uriString.lowercase()
    val mime = when {
        lower.endsWith(".mp3") -> "audio/mp3"
        lower.endsWith(".wav") -> "audio/wav"
        lower.endsWith(".m4a") || lower.endsWith(".aac") -> "audio/mp4"
        lower.endsWith(".ogg") || lower.endsWith(".opus") -> "audio/ogg"
        lower.endsWith(".mp4") -> "video/mp4"
        lower.endsWith(".3gp") -> "video/3gpp"
        else -> context.contentResolver.getType(uri) ?: "audio/mp4"
    }
    bytes to mime
}.getOrNull()

/** أدوات المحاضرة — كل واحدة بتشتغل على النص المفرّغ فعلًا. */
enum class LectureTool(val label: String, val hint: String) {
    PDF("المحاضرة PDF", "نص المحاضرة مرتب بعناوين ونقط، وتتحفظ PDF"),
    QUESTIONS("أسئلة من المحاضرة", "أسئلة بإجاباتها من كلام الدكتور"),
    IMPORTANT("المهم في المحاضرة", "اللي الدكتور قال عليه مهم وهييجي في الامتحان"),
    PARTS("أجزاء المحاضرة", "كل موضوع بقى جزء وملخص صغير"),
    SUMMARY("لخص المحاضرة", "ملخص مرتب تراجع منه بسرعة"),
    CARDS("كروت من المحاضرة", "سؤال وجواب تقلبه وتحفظ منه"),
    EXAM("امتحان من المحاضرة", "امتحن نفسك وحدد درجتك"),
    ASK("اسأل المحاضرة", "اسأل عن أي حتة والإجابة من كلام المحاضر"),
    COMPARE("قارن بين محاضرتين", "الشبه والفرق بين محاضرتين")
}

private sealed interface LectureNav {
    data object Home : LectureNav
    data class Tool(val tool: LectureTool) : LectureNav
    data class Branch(val tool: LectureTool?) : LectureNav
    data class Record(val title: String, val subject: String, val mode: String) : LectureNav
    data class Detail(val lectureId: String, val tool: LectureTool?) : LectureNav
    data object Compare : LectureNav
    data class FileTool(val tool: LectureFileTool) : LectureNav
}

@Composable
fun LecturesSectionScreen(onBack: () -> Unit) {
    var nav by remember { mutableStateOf<LectureNav>(LectureNav.Home) }
    val context = LocalContext.current
    var lectures by remember { mutableStateOf(LectureStore.list(context)) }

    fun refresh() {
        lectures = LectureStore.list(context)
    }

    when (val current = nav) {
        is LectureNav.Home -> LecturesHomeScreen(
            onBack = onBack,
            onTool = { nav = LectureNav.Tool(it) },
            onRecord = { nav = LectureNav.Branch(null) },
            onFileTool = { nav = LectureNav.FileTool(it) }
        )

        is LectureNav.Tool -> LecturePickScreen(
            tool = current.tool,
            lectures = lectures,
            onBack = { nav = LectureNav.Home },
            onNewBranch = { nav = LectureNav.Branch(current.tool) },
            onPick = { nav = LectureNav.Detail(it.id, current.tool) }
        )

        is LectureNav.Branch -> LectureBranchScreen(
            tool = current.tool,
            onBack = { nav = LectureNav.Home },
            onRecord = { title, subject, mode -> nav = LectureNav.Record(title, subject, mode) },
            onSaved = { lecture ->
                refresh()
                nav = LectureNav.Detail(lecture.id, current.tool)
            }
        )

        is LectureNav.Record -> LectureRecordScreen(
            title = current.title,
            subject = current.subject,
            mode = current.mode,
            onBack = { nav = LectureNav.Branch(null) },
            onSaved = { lecture ->
                refresh()
                nav = LectureNav.Detail(lecture.id, null)
            }
        )

        is LectureNav.Detail -> {
            val lecture = lectures.firstOrNull { it.id == current.lectureId }
            if (lecture == null) {
                LaunchedEffect(Unit) { nav = LectureNav.Home }
            } else {
                LectureDetailScreen(
                    lecture = lecture,
                    initialTool = current.tool,
                    onBack = { nav = LectureNav.Home },
                    onCompare = { nav = LectureNav.Compare }
                )
            }
        }

        is LectureNav.Compare -> LectureCompareScreen(
            lectures = lectures,
            onBack = { nav = LectureNav.Home }
        )
        is LectureNav.FileTool -> LectureFileToolScreen(
            tool = current.tool,
            onBack = { nav = LectureNav.Home }
        )

    }
}

@Composable
private fun LecturesHomeScreen(
    onBack: () -> Unit,
    onTool: (LectureTool) -> Unit,
    onRecord: () -> Unit,
    onFileTool: (LectureFileTool) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DofaatiColors.Background)
            .testTag("lectures_home")
    ) {
        DofaatiRoyalBlueHeader(title = "محاضراتي", onNavigateBack = onBack, testTag = "lectures_header")
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = DofaatiColors.RoyalBlue,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onRecord() }
                        .testTag("lecture_transcribe_hero")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = Color.White, modifier = Modifier.size(34.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("تفريغ المحاضرة", color = Color.White, fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text("التسجيل يبقى كلام مكتوب تذاكر منه", color = Color.White.copy(alpha = 0.9f), fontFamily = ReadexProFontFamily, fontSize = 12.sp)
                        }
                    }
                }
            }
            item { SectionTitle("١", "اشتغل على محاضراتك") }
            items(LectureTool.entries.filter { it != LectureTool.COMPARE }) { tool ->
                LectureToolCard(tool = tool, onClick = { onTool(tool) })
            }
            item {
                LectureToolCard(
                    tool = LectureTool.COMPARE,
                    onClick = { onTool(LectureTool.COMPARE) }
                )
            }
            item { SectionTitle("٢", "التسجيلات") }
            item { LectureToolCard(tool = null, title = "تسجيل المحاضرة", hint = "سجّل المحاضرة بجودة عالية", onClick = onRecord, testTag = "lecture_record_card") }
            item { SectionTitle("٣", "أدوات الملفات") }
            item {
                LectureToolCard(
                    tool = null,
                    title = "ضغط التسجيل",
                    hint = "نفس المحاضرة بحجم أصغر (إعادة ترميز حقيقية)",
                    testTag = "lecture_compress_card",
                    onClick = { onFileTool(LectureFileTool.COMPRESS) }
                )
            }
            item {
                LectureToolCard(
                    tool = null,
                    title = "تحويل الصيغة",
                    hint = "من m4a لـwav يشتغل على أي مشغل",
                    testTag = "lecture_convert_card",
                    onClick = { onFileTool(LectureFileTool.CONVERT) }
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(number: String, title: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End
    ) {
        Text(title, fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = DofaatiColors.NavyInk)
        Spacer(modifier = Modifier.width(8.dp))
        Surface(shape = CircleShape, color = DofaatiColors.RoyalBlue) {
            Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                Text(number, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun LectureToolCard(
    tool: LectureTool?,
    onClick: () -> Unit,
    title: String = tool?.label.orEmpty(),
    hint: String = tool?.hint.orEmpty(),
    testTag: String = "lecture_tool_${tool?.name ?: title}"
) {
    DofaatiCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick() }
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(shape = RoundedCornerShape(12.dp), color = DofaatiColors.RoyalBlue.copy(alpha = 0.10f)) {
                Box(modifier = Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                    Icon(iconFor(tool), contentDescription = null, tint = DofaatiColors.RoyalBlue, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = DofaatiColors.NavyInk)
                Text(hint, fontFamily = ReadexProFontFamily, fontSize = 11.5.sp, color = DofaatiColors.SlateMuted)
            }
        }
    }
}

private fun iconFor(tool: LectureTool?) = when (tool) {
    LectureTool.PDF -> Icons.Default.Description
    LectureTool.QUESTIONS -> Icons.Default.Quiz
    LectureTool.IMPORTANT -> Icons.Default.School
    LectureTool.PARTS -> Icons.Default.Summarize
    LectureTool.SUMMARY -> Icons.Default.Summarize
    LectureTool.CARDS -> Icons.Default.Style
    LectureTool.EXAM -> Icons.Default.Quiz
    LectureTool.ASK -> Icons.Default.Search
    LectureTool.COMPARE -> Icons.Default.Compare
    null -> Icons.Default.RecordVoiceOver
}

@Composable
private fun LecturePickScreen(
    tool: LectureTool,
    lectures: List<Lecture>,
    onBack: () -> Unit,
    onNewBranch: () -> Unit,
    onPick: (Lecture) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DofaatiColors.Background)
            .testTag("lecture_pick_${tool.name}")
    ) {
        DofaatiRoyalBlueHeader(title = "اختار المحاضرة", onNavigateBack = onBack, testTag = "lecture_pick_header")
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(shape = RoundedCornerShape(18.dp), color = DofaatiColors.RoyalBlue.copy(alpha = 0.10f)) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(iconFor(tool), contentDescription = null, tint = DofaatiColors.RoyalBlue, modifier = Modifier.size(30.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(tool.label, fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = DofaatiColors.NavyInk)
                        Text(tool.hint, fontFamily = ReadexProFontFamily, fontSize = 11.5.sp, color = DofaatiColors.SlateMuted)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onNewBranch, modifier = Modifier.weight(1f).testTag("lecture_new_branch")) {
                    Text("فرع تسجيل جديد", fontFamily = ReadexProFontFamily, fontSize = 12.5.sp)
                }
                OutlinedButton(onClick = onNewBranch, modifier = Modifier.weight(1f).testTag("lecture_record_shortcut")) {
                    Text("سجل محاضرة", fontFamily = ReadexProFontFamily, fontSize = 12.5.sp)
                }
            }
            if (lectures.isEmpty()) {
                Surface(shape = RoundedCornerShape(18.dp), color = DofaatiColors.RoyalBlue.copy(alpha = 0.08f), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("لسه مفيش محاضرات", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = DofaatiColors.NavyInk)
                        Text("سجل محاضرة أو ارفع تسجيل، وهتلاقيها هنا على طول.", fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = DofaatiColors.SlateMuted)
                    }
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(lectures) { lecture ->
                        DofaatiCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPick(lecture) }
                                    .padding(14.dp)
                            ) {
                                Text(lecture.title, fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = DofaatiColors.NavyInk)
                                Text(
                                    text = "${lecture.subject} · ${lecture.mode} · ${lecture.transcript.length} حرف",
                                    fontFamily = ReadexProFontFamily,
                                    fontSize = 11.sp,
                                    color = DofaatiColors.SlateMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LectureBranchScreen(
    tool: LectureTool?,
    onBack: () -> Unit,
    onRecord: (String, String, String) -> Unit,
    onSaved: (Lecture) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember {
        mutableStateOf("محاضرة " + SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date()))
    }
    var subject by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("أدق") }
    var busy by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var youtubeLink by remember { mutableStateOf("") }
    var showYoutube by remember { mutableStateOf(false) }

    fun startTranscription(uriString: String) {
        if (busy) return
        busy = true
        errorText = null
        scope.launch {
            val read = withContext(Dispatchers.IO) { readMediaBytes(context, uriString) }
            if (read == null) {
                busy = false
                errorText = "مش قادر أقرا الملف ده."
                return@launch
            }
            val res = LectureAi(context).transcribe(
                bytes = read.first,
                mimeType = read.second,
                mode = mode,
                title = title.ifBlank { "محاضرة" },
                subject = subject.ifBlank { "عام" }
            )
            busy = false
            res.onSuccess { transcript ->
                val id = "lec_" + System.currentTimeMillis()
                val lecture = Lecture(
                    id = id,
                    title = title.ifBlank { "محاضرة" },
                    subject = subject.ifBlank { "عام" },
                    mode = mode,
                    transcript = transcript,
                    createdAtMillis = System.currentTimeMillis()
                )
                LectureStore.save(context, lecture)
                onSaved(lecture)
            }.onFailure { err ->
                errorText = err.message ?: "التفريغ فشل. جرّب تاني."
            }
        }
    }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) startTranscription(uri.toString())
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) startTranscription(uri.toString())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DofaatiColors.Background)
            .testTag("lecture_branch")
    ) {
        DofaatiRoyalBlueHeader(title = "فرع المحاضرة", onNavigateBack = onBack, testTag = "lecture_branch_header")
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                DofaatiCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("كلام الدكتور ← نص تذاكر منه", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = DofaatiColors.NavyInk)
                        OutlinedTextField(
                            value = title, onValueChange = { title = it },
                            label = { Text("اسم المحاضرة", fontFamily = ReadexProFontFamily) },
                            modifier = Modifier.fillMaxWidth().testTag("lecture_title_input"),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = subject, onValueChange = { subject = it },
                            label = { Text("المادة", fontFamily = ReadexProFontFamily) },
                            modifier = Modifier.fillMaxWidth().testTag("lecture_subject_input"),
                            singleLine = true
                        )
                    }
                }
            }
            item {
                DofaatiCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("طريقة التفريغ", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = DofaatiColors.NavyInk)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("أدق", "أسرع", "أونلاين").forEach { option ->
                                FilterChip(
                                    selected = mode == option,
                                    onClick = { mode = option },
                                    label = { Text(option, fontFamily = ReadexProFontFamily, fontSize = 12.sp) },
                                    modifier = Modifier.testTag("lecture_mode_$option")
                                )
                            }
                        }
                        Text(
                            text = when (mode) {
                                "أسرع" -> "تفريغ أسرع ومركّز على الكلام الأساسي."
                                "أونلاين" -> "تفريغ كامل منظم بعناوين."
                                else -> "تفريغ دقيق — بياخد وقت أطول شوية."
                            },
                            fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = DofaatiColors.SlateMuted
                        )
                    }
                }
            }
            item {
                DofaatiCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onRecord(title, subject, mode) }
                            .padding(14.dp)
                            .testTag("lecture_start_record"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null, tint = Color(0xFFB91C1C))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("سجل المحاضرة دلوقتي", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = DofaatiColors.NavyInk)
                            Text("بيتسجل وتتفّرغ بعد ما تخلص", fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = DofaatiColors.SlateMuted)
                        }
                    }
                }
            }
            item {
                DofaatiCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { if (!busy) audioPicker.launch("audio/*") }
                            .padding(14.dp)
                            .testTag("lecture_upload_audio"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null, tint = DofaatiColors.RoyalBlue)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("ارفع تسجيل المحاضرة", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = DofaatiColors.NavyInk)
                            Text("تسجيل الموبايل، فوس، أو أي ملف صوت", fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = DofaatiColors.SlateMuted)
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { showYoutube = true },
                        modifier = Modifier.weight(1f).testTag("lecture_youtube")
                    ) { Text("يوتيوب", fontFamily = ReadexProFontFamily, fontSize = 12.5.sp) }
                    OutlinedButton(
                        onClick = { if (!busy) videoPicker.launch("video/*") },
                        modifier = Modifier.weight(1f).testTag("lecture_pick_video")
                    ) { Text("فيديو", fontFamily = ReadexProFontFamily, fontSize = 12.5.sp) }
                }
            }
            if (busy) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("بيتفّرغ دلوقتي…", fontFamily = ReadexProFontFamily, fontSize = 12.5.sp, color = DofaatiColors.RoyalBlue)
                    }
                }
            }
            errorText?.let { message ->
                item {
                    Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFFFEE2E2), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            message,
                            fontFamily = ReadexProFontFamily,
                            fontSize = 12.5.sp,
                            color = Color(0xFF991B1B),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }

    if (showYoutube) {
        AlertDialog(
            onDismissRequest = { showYoutube = false },
            title = { Text("لينك يوتيوب", fontFamily = ReadexProFontFamily) },
            text = {
                Column {
                    OutlinedTextField(
                        value = youtubeLink,
                        onValueChange = { youtubeLink = it },
                        label = { Text("https://youtube.com/...", fontFamily = ReadexProFontFamily) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        "تحميل الفيديو من يوتيوب جوه التطبيق مش مدعوم على الجهاز دلوقتي. نزّل الفيديو أو الصوت من يوتيوب وارفعه هنا، وهيتفرغ عادي.",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = DofaatiColors.SlateMuted
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showYoutube = false; audioPicker.launch("audio/*") }) {
                    Text("ارفع الملف بدلًا منه", fontFamily = ReadexProFontFamily)
                }
            },
            dismissButton = {
                TextButton(onClick = { showYoutube = false }) { Text("إلغاء", fontFamily = ReadexProFontFamily) }
            }
        )
    }
}

@Composable
fun LectureRecordScreen(
    title: String,
    subject: String,
    mode: String,
    onBack: () -> Unit,
    onSaved: (Lecture) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isRecording) {
        while (isRecording) {
            delay(1000)
            seconds += 1
        }
    }

    fun stopAndTranscribe() {
        val rec = recorder ?: return
        runCatching { rec.stop() }
        runCatching { rec.release() }
        recorder = null
        isRecording = false
        // الملف اللي سجله MediaRecorder محفوظ في نفس المسار اللي إحنا حددناه وقت البدء
        val recorded = File(context.cacheDir, "lecture_rec.m4a")
        if (!recorded.exists() || recorded.length() == 0L) {
            errorText = "التسجيل فاضي. جرّب تاني."
            return
        }
        busy = true
        errorText = null
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { recorded.readBytes() }
            val res = LectureAi(context).transcribe(bytes, "audio/mp4", mode, title.ifBlank { "محاضرة" }, subject.ifBlank { "عام" })
            busy = false
            res.onSuccess { transcript ->
                val id = "lec_" + System.currentTimeMillis()
                val target = LectureStore.audioFile(context, id)
                runCatching { recorded.copyTo(target, overwrite = true) }
                val lecture = Lecture(
                    id = id,
                    title = title.ifBlank { "محاضرة" },
                    subject = subject.ifBlank { "عام" },
                    mode = mode,
                    transcript = transcript,
                    createdAtMillis = System.currentTimeMillis(),
                    audioPath = target.absolutePath
                )
                LectureStore.save(context, lecture)
                runCatching { recorded.delete() }
                onSaved(lecture)
            }.onFailure { err ->
                errorText = err.message ?: "التفريغ فشل. جرّب تاني."
            }
        }
    }

    fun startRecording() {
        val out = File(context.cacheDir, "lecture_rec.m4a")
        runCatching { out.delete() }
        val ok = runCatching {
            val rec = if (android.os.Build.VERSION.SDK_INT >= 31) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            rec.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioChannels(1)
            rec.setAudioSamplingRate(44_100)
            rec.setAudioEncodingBitRate(64_000)
            rec.setOutputFile(out.absolutePath)
            rec.prepare()
            rec.start()
            recorder = rec
            seconds = 0
            isRecording = true
            // VOICE_RECOGNITION بيخلّي نظام أندرويد نفسه يشتغل على كتم الضوضاء وإلغاء الصدى،
            // وده الطريق المتاح مع MediaRecorder (مفيش audio session id نوصله منه).
            true
        }.getOrDefault(false)
        if (!ok) errorText = "مش قادر أبدأ التسجيل. اتأكد من إذن المايك."
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DofaatiColors.Background)
            .testTag("lecture_record")
    ) {
        DofaatiRoyalBlueHeader(title = "سجل المحاضرة", onNavigateBack = onBack, testTag = "lecture_record_header")
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFF9F1239), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("سجل محاضرتك كاملة", color = Color.White, fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        "بيكمل والشاشة مقفولة · بيتحفظ في جهازك · تنقية صوت وقت التسجيل",
                        color = Color.White.copy(alpha = 0.9f),
                        fontFamily = ReadexProFontFamily,
                        fontSize = 11.5.sp
                    )
                }
            }
            Text(title, fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = DofaatiColors.NavyInk)
            Text(
                text = "المادة: ${subject.ifBlank { "عام" }} · التفريغ: $mode",
                fontFamily = ReadexProFontFamily,
                fontSize = 12.sp,
                color = DofaatiColors.SlateMuted
            )
            Text(
                text = String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60),
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 40.sp,
                color = if (isRecording) Color(0xFFB91C1C) else DofaatiColors.NavyInk
            )
            if (busy) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("بيتفّرغ دلوقتي…", fontFamily = ReadexProFontFamily, fontSize = 12.5.sp)
                }
            }
            errorText?.let {
                Text(it, fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = Color(0xFF991B1B))
            }
            Button(
                onClick = { if (isRecording) stopAndTranscribe() else startRecording() },
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("lecture_record_toggle"),
                colors = ButtonDefaults.buttonColors(containerColor = if (isRecording) Color(0xFF7F1D1D) else Color(0xFFB91C1C))
            ) {
                Icon(if (isRecording) Icons.Default.Stop else Icons.Default.Mic, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (isRecording) "قفّل وسيبه يتفرغ" else "ابدأ التسجيل",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun LectureDetailScreen(
    lecture: Lecture,
    initialTool: LectureTool?,
    onBack: () -> Unit,
    onCompare: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTool by remember { mutableStateOf<LectureTool?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var askText by remember { mutableStateOf("") }

    var pdfPreview by remember { mutableStateOf<File?>(null) }

    fun runTool(tool: LectureTool, extra: String = "") {
        if (busy) return
        if (tool == LectureTool.PDF) {
            val saved = exportLecturePdf(context, lecture)
            if (saved != null) {
                // بنفتح الملف جوه التطبيق فورًا بدل ما نقوله «اتحفظ في مسار»
                pdfPreview = saved
            } else {
                Toast.makeText(context, "مش قادر أعمل PDF", Toast.LENGTH_LONG).show()
            }
            return
        }
        if (tool == LectureTool.COMPARE) {
            onCompare()
            return
        }
        selectedTool = tool
        busy = true
        errorText = null
        result = null
        scope.launch {
            val task = when (tool) {
                LectureTool.QUESTIONS -> "أسئلة"
                LectureTool.IMPORTANT -> "المهم"
                LectureTool.PARTS -> "أجزاء"
                LectureTool.SUMMARY -> "ملخص"
                LectureTool.CARDS -> "كروت"
                LectureTool.EXAM -> "امتحان"
                LectureTool.ASK -> "اسأل"
                else -> "ملخص"
            }
            val res = LectureAi(context).tool(task, lecture.transcript, extra)
            busy = false
            res.onSuccess { result = it }.onFailure { errorText = it.message ?: "حصلت مشكلة. جرّب تاني." }
        }
    }

    LaunchedEffect(initialTool) {
        if (initialTool != null && initialTool != LectureTool.PDF && initialTool != LectureTool.COMPARE) {
            runTool(initialTool)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DofaatiColors.Background)
            .testTag("lecture_detail")
    ) {
        pdfPreview?.let { file ->
            CloudAttachmentViewerDialog(
                bytes = runCatching { file.readBytes() }.getOrDefault(ByteArray(0)),
                fileName = file.name,
                onClose = { pdfPreview = null }
            )
        }
        DofaatiRoyalBlueHeader(title = lecture.title, onNavigateBack = onBack, testTag = "lecture_detail_header")
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                DofaatiCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "${lecture.subject} · ${lecture.mode} · ${lecture.transcript.length} حرف",
                            fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = DofaatiColors.SlateMuted
                        )
                        Text(
                            lecture.transcript.take(600) + if (lecture.transcript.length > 600) "…" else "",
                            fontFamily = ReadexProFontFamily, fontSize = 13.sp, color = DofaatiColors.NavyInk,
                            lineHeight = 20.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("محاضرة", lecture.transcript))
                                    Toast.makeText(context, "اتنسخ النص", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.testTag("lecture_copy_transcript")
                            ) { Text("نسخ النص", fontFamily = ReadexProFontFamily, fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = { runTool(LectureTool.PDF) },
                                modifier = Modifier.testTag("lecture_export_pdf")
                            ) { Text("حفظ PDF", fontFamily = ReadexProFontFamily, fontSize = 12.sp) }
                        }
                    }
                }
            }
            item {
                Text("أدوات المحاضرة", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = DofaatiColors.NavyInk)
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LectureTool.entries.forEach { tool ->
                        FilterChip(
                            selected = selectedTool == tool,
                            onClick = { runTool(tool) },
                            label = { Text(tool.label, fontFamily = ReadexProFontFamily, fontSize = 11.5.sp) },
                            modifier = Modifier.testTag("lecture_tool_chip_${tool.name}")
                        )
                    }
                }
            }
            if (selectedTool == LectureTool.ASK) {
                item {
                    DofaatiCard {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = askText,
                                onValueChange = { askText = it },
                                label = { Text("اكتب سؤالك من المحاضرة", fontFamily = ReadexProFontFamily) },
                                modifier = Modifier.fillMaxWidth().testTag("lecture_ask_input")
                            )
                            Button(
                                onClick = { if (askText.isNotBlank()) runTool(LectureTool.ASK, askText) },
                                modifier = Modifier.testTag("lecture_ask_send")
                            ) { Text("اسأل", fontFamily = ReadexProFontFamily) }
                        }
                    }
                }
            }
            if (busy) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("بيفكر…", fontFamily = ReadexProFontFamily, fontSize = 12.5.sp)
                    }
                }
            }
            errorText?.let { message ->
                item {
                    Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFFFEE2E2), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            message, fontFamily = ReadexProFontFamily, fontSize = 12.5.sp, color = Color(0xFF991B1B),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
            result?.let { text ->
                item {
                    DofaatiCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                selectedTool?.label ?: "النتيجة",
                                fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                                color = DofaatiColors.NavyInk
                            )
                            Text(text, fontFamily = ReadexProFontFamily, fontSize = 13.sp, lineHeight = 21.sp, color = DofaatiColors.NavyInk)
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("نتيجة", text))
                                    Toast.makeText(context, "اتنسخ", Toast.LENGTH_SHORT).show()
                                }
                            ) { Text("نسخ", fontFamily = ReadexProFontFamily, fontSize = 12.sp) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LectureCompareScreen(lectures: List<Lecture>, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var first by remember { mutableStateOf<Lecture?>(null) }
    var second by remember { mutableStateOf<Lecture?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DofaatiColors.Background)
            .testTag("lecture_compare")
    ) {
        DofaatiRoyalBlueHeader(title = "قارن بين محاضرتين", onNavigateBack = onBack, testTag = "lecture_compare_header")
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (lectures.size < 2) {
                Surface(shape = RoundedCornerShape(18.dp), color = DofaatiColors.RoyalBlue.copy(alpha = 0.08f), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("محتاجين محاضرتين على الأقل", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = DofaatiColors.NavyInk)
                        Text(
                            "المقارنة بتشتغل على المحاضرات اللي اتفّرت نصها. سجل محاضرة كمان وارجع.",
                            fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = DofaatiColors.SlateMuted
                        )
                    }
                }
                return@Column
            }
            Text("المحاضرة الأولى", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            LectureChoiceList(lectures = lectures.filter { it.id != second?.id }, selected = first) { first = it }
            Text("المحاضرة التانية", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            LectureChoiceList(lectures = lectures.filter { it.id != first?.id }, selected = second) { second = it }
            Button(
                onClick = {
                    val a = first ?: return@Button
                    val b = second ?: return@Button
                    busy = true
                    errorText = null
                    result = null
                    scope.launch {
                        val res = LectureAi(context).compare(a.transcript, b.transcript)
                        busy = false
                        res.onSuccess { result = it }.onFailure { errorText = it.message ?: "المقارنة فشلت." }
                    }
                },
                enabled = !busy && first != null && second != null,
                modifier = Modifier.fillMaxWidth().testTag("lecture_compare_run")
            ) { Text("قارن دلوقتي", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold) }
            if (busy) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("بيقارن…", fontFamily = ReadexProFontFamily, fontSize = 12.5.sp)
                }
            }
            errorText?.let { Text(it, fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = Color(0xFF991B1B)) }
            result?.let { text ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    DofaatiCard {
                        Text(
                            text, fontFamily = ReadexProFontFamily, fontSize = 13.sp, lineHeight = 21.sp,
                            color = DofaatiColors.NavyInk, modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LectureChoiceList(lectures: List<Lecture>, selected: Lecture?, onSelect: (Lecture) -> Unit) {
    LazyColumn(modifier = Modifier.heightIn(max = 170.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(lectures) { lecture ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected?.id == lecture.id) DofaatiColors.RoyalBlue.copy(alpha = 0.18f) else Color.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(lecture) }
            ) {
                Text(
                    text = "${lecture.title} · ${lecture.subject}",
                    fontFamily = ReadexProFontFamily, fontSize = 12.5.sp, color = DofaatiColors.NavyInk,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}

/** تصدير المحاضرة PDF حقيقي (PdfDocument) في مجلد التطبيق. */
/**
 * ضغط وتحويل الصوت بشكل حقيقي: بنفك ترميز الملف بـMediaCodec، وبعدها إما
 * نكتب WAV خام، أو نعيد ترميزه AAC بجودة أقل ونحفظه في m4a.
 * مفيش أي تغيير امتداد ولا تلاعب بالاسم — البايتات نفسها بتتغير.
 */
object LectureAudioTools {

    data class Output(val file: File, val inputBytes: Long, val outputBytes: Long)

    private fun audioTrack(extractor: MediaExtractor): Pair<Int, MediaFormat>? {
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) return i to format
        }
        return null
    }

    /** يفك الترميز ويبعت الـPCM (١٦ بت) للـcallback مع مواصفات الصوت. */
    private fun decode(input: File, onPcm: (ByteArray, MediaFormat) -> Unit): MediaFormat? {
        var extractor: MediaExtractor? = null
        var decoder: MediaCodec? = null
        val format = runCatching {
            val ex = MediaExtractor()
            extractor = ex
            ex.setDataSource(input.absolutePath)
            val track = audioTrack(ex) ?: throw IllegalStateException("مفيش مسار صوت في الملف ده.")
            ex.selectTrack(track.first)
            val inFormat = track.second
            val mime = inFormat.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalStateException("نوع الصوت مش معروف.")
            val dec = MediaCodec.createDecoderByType(mime)
            decoder = dec
            dec.configure(inFormat, null, null, 0)
            dec.start()
            var pcmFormat: MediaFormat? = null
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = dec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buffer = dec.getInputBuffer(inIndex)!!
                        val size = ex.readSampleData(buffer, 0)
                        if (size < 0) {
                            dec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            dec.queueInputBuffer(inIndex, 0, size, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val outIndex = dec.dequeueOutputBuffer(info, 10_000)
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    pcmFormat = dec.outputFormat
                } else if (outIndex >= 0) {
                    val buffer = dec.getOutputBuffer(outIndex)!!
                    if (info.size > 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        val chunk = ByteArray(info.size)
                        buffer.get(chunk)
                        onPcm(chunk, pcmFormat ?: inFormat)
                    }
                    dec.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
            pcmFormat ?: inFormat
        }.getOrNull()
        runCatching { decoder?.stop() }
        runCatching { decoder?.release() }
        runCatching { extractor?.release() }
        return format
    }

    /** يحوّل أي ترميز PCM (float أو 8 بت) لـ١٦ بت little-endian عشان الـWAV والترميز. */
    private fun pcm16(chunk: ByteArray, format: MediaFormat): ByteArray {
        val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else {
            AudioFormat.ENCODING_PCM_16BIT
        }
        if (encoding != AudioFormat.ENCODING_PCM_FLOAT) return chunk
        val floats = ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        val out = ByteArray(floats.remaining() * 2)
        var i = 0
        while (floats.hasRemaining()) {
            val sample = (floats.get().coerceIn(-1f, 1f) * 32767f).toInt()
            out[i++] = (sample and 0xFF).toByte()
            out[i++] = ((sample shr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun wavHeader(dataBytes: Long, sampleRate: Int, channels: Int, bits: Int): ByteArray {
        val byteRate = sampleRate * channels * bits / 8
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt((36 + dataBytes).toInt())
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1)
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort((channels * bits / 8).toShort())
        header.putShort(bits.toShort())
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataBytes.toInt())
        return header.array()
    }

    /** تحويل حقيقي: M4A/AAC → WAV (PCM ١٦ بت). */
    fun toWav(input: File, outDir: File): Output? = runCatching {
        if (!outDir.exists()) outDir.mkdirs()
        val out = File(outDir, input.nameWithoutExtension + ".wav")
        runCatching { out.delete() }
        var dataBytes = 0L
        var sampleRate = 44_100
        var channels = 1
        val stream = java.io.BufferedOutputStream(out.outputStream())
        stream.write(ByteArray(44))
        decode(input) { chunk, format ->
            sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val pcm = pcm16(chunk, format)
            stream.write(pcm)
            dataBytes += pcm.size
        } ?: throw IllegalStateException("مش قادر أقرا الصوت ده.")
        stream.flush()
        stream.close()
        val raf = java.io.RandomAccessFile(out, "rw")
        raf.seek(0)
        raf.write(wavHeader(dataBytes, sampleRate, channels, 16))
        raf.close()
        Output(out, input.length(), out.length())
    }.getOrNull()

    /** ضغط حقيقي: إعادة ترميز AAC بمعدل بتات أقل (افتراضي ٣٢ ك.ب/ث). */
    fun compress(input: File, outDir: File, bitrate: Int = 32_000): Output? = runCatching {
        if (!outDir.exists()) outDir.mkdirs()
        val out = File(outDir, input.nameWithoutExtension + "_مضغوط.m4a")
        runCatching { out.delete() }
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var trackIndex = -1
        var presentationUs = 0L
        val info = MediaCodec.BufferInfo()

        fun startEncoder(format: MediaFormat) {
            if (encoder != null) return
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val encFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 65536)
            }
            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            enc.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()
            encoder = enc
        }

        fun drain(waitMs: Long): Boolean {
            val enc = encoder ?: return false
            while (true) {
                val index = enc.dequeueOutputBuffer(info, waitMs)
                if (index == MediaCodec.INFO_TRY_AGAIN_LATER) return false
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (muxer == null) {
                        val mux = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                        trackIndex = mux.addTrack(enc.outputFormat)
                        mux.start()
                        muxer = mux
                    }
                    continue
                }
                if (index < 0) continue
                val buffer = enc.getOutputBuffer(index)!!
                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                if (info.size > 0 && muxer != null && trackIndex >= 0) {
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    muxer!!.writeSampleData(trackIndex, buffer, info)
                }
                val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                enc.releaseOutputBuffer(index, false)
                if (eos) return true
            }
        }

        decode(input) { chunk, format ->
            startEncoder(format)
            val enc = encoder ?: return@decode
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val pcm = pcm16(chunk, format)
            var offset = 0
            while (offset < pcm.size) {
                val inIndex = enc.dequeueInputBuffer(10_000)
                if (inIndex < 0) {
                    drain(0)
                    continue
                }
                val buffer = enc.getInputBuffer(inIndex)!!
                buffer.clear()
                val size = minOf(buffer.remaining(), pcm.size - offset)
                buffer.put(pcm, offset, size)
                enc.queueInputBuffer(inIndex, 0, size, presentationUs, 0)
                presentationUs += (size / (2L * channels)) * 1_000_000L / sampleRate
                offset += size
                drain(0)
            }
        } ?: throw IllegalStateException("مش قادر أقرا الصوت ده.")

        val enc = encoder ?: throw IllegalStateException("الترميز ماابتداش.")
        val endIndex = enc.dequeueInputBuffer(20_000)
        if (endIndex >= 0) {
            enc.queueInputBuffer(endIndex, 0, 0, presentationUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        }
        var guard = 0
        while (guard < 500 && !drain(20_000)) guard++
        runCatching { enc.stop() }
        runCatching { enc.release() }
        runCatching { muxer?.stop() }
        runCatching { muxer?.release() }
        if (!out.exists() || out.length() < 512L) throw IllegalStateException("الضغط مارجّعش ملف سليم.")
        Output(out, input.length(), out.length())
    }.getOrNull()
}

private enum class LectureFileTool(val title: String, val hint: String) {
    COMPRESS("ضغط التسجيل", "إعادة ترميز AAC بجودة أقل — الملف بيصغر فعلًا"),
    CONVERT("تحويل الصيغة", "من m4a/aac لـwav (PCM) يشتغل على أي مشغل")
}

private fun mimeForFile(file: File): String = when (file.extension.lowercase()) {
    "wav" -> "audio/wav"
    "m4a" -> "audio/mp4"
    "pdf" -> "application/pdf"
    else -> "*/*"
}

private fun openFileExternally(context: Context, file: File): Boolean = runCatching {
    val uri: Uri = androidx.core.content.FileProvider.getUriForFile(
        context, context.packageName + ".fileprovider", file
    )
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeForFile(file))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "افتح الملف بـ"))
    true
}.getOrDefault(false)

@Composable
private fun LectureFileToolScreen(tool: LectureFileTool, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var output by remember { mutableStateOf<File?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        result = null
        output = null
        scope.launch {
            val done = withContext(Dispatchers.IO) {
                runCatching {
                    val input = File(context.cacheDir, "lecture_tool_${System.currentTimeMillis()}.in")
                    context.contentResolver.openInputStream(uri)?.use { ins ->
                        input.outputStream().use { outs -> ins.copyTo(outs) }
                    } ?: throw IllegalStateException("مش قادر أقرا الملف المختار.")
                    val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "mutaalim/lectures")
                    when (tool) {
                        LectureFileTool.COMPRESS -> LectureAudioTools.compress(input, dir)
                        LectureFileTool.CONVERT -> LectureAudioTools.toWav(input, dir)
                    }
                }.getOrNull()
            }
            busy = false
            if (done == null) {
                result = "مش قادر أعملها على الملف ده. اتأكد إنه ملف صوت سليم (m4a أو aac أو wav)."
            } else {
                output = done.file
                result = "تم: " + done.file.name + "\nقبل: " + (done.inputBytes / 1024) + " ك.ب · بعد: " + (done.outputBytes / 1024) + " ك.ب"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DofaatiColors.Background)
            .testTag("lecture_file_tool")
    ) {
        DofaatiRoyalBlueHeader(title = tool.title, onNavigateBack = onBack, testTag = "lecture_file_tool_header")
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(tool.hint, fontFamily = ReadexProFontFamily, fontSize = 13.sp, color = DofaatiColors.SlateMuted)
            Button(
                onClick = { picker.launch(arrayOf("audio/*")) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag("lecture_file_tool_pick")
            ) {
                Text(if (busy) "بشتغل…" else "اختار ملف صوت", fontFamily = ReadexProFontFamily)
            }
            result?.let {
                Text(it, fontFamily = ReadexProFontFamily, fontSize = 13.sp, color = DofaatiColors.NavyInk)
            }
            output?.let { file ->
                OutlinedButton(
                    onClick = { openFileExternally(context, file) },
                    modifier = Modifier.fillMaxWidth().testTag("lecture_file_tool_open")
                ) {
                    Text("افتح الملف", fontFamily = ReadexProFontFamily)
                }
            }
        }
    }
}

fun exportLecturePdf(context: Context, lecture: Lecture): File? = runCatching {
    val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "mutaalim/lectures")
    if (!dir.exists()) dir.mkdirs()
    val out = File(dir, "${lecture.title.replace('/', '_').take(40)}.pdf")
    val doc = PdfDocument()
    val paint = Paint().apply { textSize = 12f; isAntiAlias = true }
    val titlePaint = Paint().apply { textSize = 16f; isFakeBoldText = true; isAntiAlias = true }
    val pageWidth = 595
    val pageHeight = 842
    val margin = 36f
    val lines = buildList {
        add(lecture.title)
        add(lecture.subject + " · " + lecture.mode)
        add("")
        lecture.transcript.split("\n").forEach { raw ->
            var rest = raw
            while (rest.length > 55) {
                add(rest.take(55))
                rest = rest.drop(55)
            }
            add(rest)
        }
    }
    var pageNumber = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
    var canvas = page.canvas
    var y = margin + 10f
    lines.forEachIndexed { index, line ->
        if (y > pageHeight - margin) {
            doc.finishPage(page)
            pageNumber += 1
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            canvas = page.canvas
            y = margin + 10f
        }
        canvas.drawText(line, margin, y, if (index == 0) titlePaint else paint)
        y += if (index == 0) 24f else 18f
    }
    doc.finishPage(page)
    File(out.absolutePath).outputStream().use { doc.writeTo(it) }
    doc.close()
    out
}.getOrNull()

/**
 * عارض مرفقات جوه التطبيق:
 * - صورة: تكبير وسحب بصباعين + حفظ في مجلد التطبيق.
 * - PDF: بيتصفح صفحة صفحة بقارئ النظام المدمج (PdfRenderer) + حفظ.
 * - أي نوع تاني: بيتفتح بأبلكيشن النظام، ولو مفيش، رسالة واضحة.
 */
@Composable
fun CloudAttachmentViewerDialog(
    bytes: ByteArray,
    fileName: String,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lower = fileName.lowercase()
    val isPdf = lower.endsWith(".pdf")
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("attachment_viewer"),
            color = Color(0xFF0B1220)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("attachment_viewer_close")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White)
                    }
                    Text(
                        text = fileName,
                        color = Color.White,
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val saved = saveToAppFolder(context, fileName, bytes)
                            Toast.makeText(
                                context,
                                if (saved != null) "اتحفظ في: ${saved.absolutePath}" else "مش قادر أحفظ الملف",
                                Toast.LENGTH_LONG
                            ).show()
                        },
                        modifier = Modifier.testTag("attachment_viewer_save")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = "حفظ", tint = Color.White)
                    }
                }
                when {
                    isPdf -> PdfPagesViewer(bytes = bytes, modifier = Modifier.weight(1f))
                    isImageName(lower) -> ZoomableImageViewer(bytes = bytes, modifier = Modifier.weight(1f))
                    else -> OpenExternallyFallback(
                        bytes = bytes,
                        fileName = fileName,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

private fun isImageName(lowerName: String): Boolean =
    lowerName.endsWith(".png") || lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") ||
        lowerName.endsWith(".webp") || lowerName.endsWith(".gif") || lowerName.endsWith(".bmp")

private fun saveToAppFolder(context: Context, fileName: String, bytes: ByteArray): File? = runCatching {
    val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "mutaalim")
    if (!dir.exists()) dir.mkdirs()
    val safe = fileName.replace('/', '_').take(80).ifBlank { "file" }
    val out = File(dir, safe)
    out.writeBytes(bytes)
    out
}.getOrNull()

@Composable
private fun ZoomableImageViewer(bytes: ByteArray, modifier: Modifier = Modifier) {
    val bitmap = remember(bytes) {
        runCatching { android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
    }
    if (bitmap == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                "الصورة مش قابلة للعرض",
                color = Color.White,
                fontFamily = ReadexProFontFamily
            )
        }
        return
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("image_viewer"),
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "صورة مرفقة",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offsetX,
                    translationY = offsetY
                )
                .pointerInputLikeGestures { zoom, panX, panY ->
                    scale = (scale * zoom).coerceIn(1f, 6f)
                    if (scale > 1f) {
                        offsetX += panX
                        offsetY += panY
                    } else {
                        offsetX = 0f
                        offsetY = 0f
                    }
                }
        )
        Text(
            text = "كبّر بصباعين · اسحب للتنقل",
            color = Color.White.copy(alpha = 0.7f),
            fontFamily = ReadexProFontFamily,
            fontSize = 11.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
        )
    }
}

private fun Modifier.pointerInputLikeGestures(onGesture: (zoom: Float, panX: Float, panY: Float) -> Unit): Modifier =
    this.then(
        Modifier.pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ ->
                onGesture(zoom, pan.x, pan.y)
            }
        }
    )

@Composable
private fun PdfPagesViewer(bytes: ByteArray, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var pageCount by remember { mutableIntStateOf(0) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val pages = remember(bytes) { mutableStateListOf<Bitmap>() }

    LaunchedEffect(bytes) {
        withContext(Dispatchers.IO) {
            runCatching {
                val tmp = File(context.cacheDir, "viewer_${System.currentTimeMillis()}.pdf")
                tmp.writeBytes(bytes)
                val pfd: ParcelFileDescriptor = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                pageCount = renderer.pageCount
                val limit = minOf(renderer.pageCount, 40)
                for (i in 0 until limit) {
                    val page = renderer.openPage(i)
                    val w = page.width.coerceAtLeast(1)
                    val h = page.height.coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    pages.add(bmp)
                }
                renderer.close()
                pfd.close()
            }.onFailure { e ->
                errorText = e.message ?: "مش قادر أفتح الملف ده"
            }
        }
    }

    when {
        errorText != null -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(errorText!!, color = Color.White, fontFamily = ReadexProFontFamily)
        }
        pages.isEmpty() -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White)
        }
        else -> LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .testTag("pdf_viewer"),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(pages) { index, bmp ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(shape = RoundedCornerShape(10.dp), color = Color.White) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "صفحة ${index + 1}",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text(
                        text = "صفحة ${index + 1} من $pageCount",
                        color = Color.White.copy(alpha = 0.75f),
                        fontFamily = ReadexProFontFamily,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun OpenExternallyFallback(bytes: ByteArray, fileName: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "النوع ده مش بيتعرض جوه التطبيق",
            color = Color.White,
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp
        )
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = {
                val file = saveToAppFolder(context, fileName, bytes)
                if (file == null) {
                    message = "مش قادر أجهّز الملف"
                    return@Button
                }
                val opened = runCatching {
                    val uri: Uri = androidx.core.content.FileProvider.getUriForFile(
                        context, context.packageName + ".fileprovider", file
                    )
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "*/*")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "افتح الملف بـ"))
                    true
                }.getOrDefault(false)
                if (!opened) message = "مفيش أبلكيشن على الجهاز بيفتح النوع ده"
            },
            modifier = Modifier.testTag("attachment_open_external")
        ) {
            Text("افتح بأبلكيشن النظام", fontFamily = ReadexProFontFamily)
        }
        message?.let {
            Spacer(modifier = Modifier.height(10.dp))
            Text(it, color = Color(0xFFFCA5A5), fontFamily = ReadexProFontFamily, fontSize = 12.sp)
        }
    }
}
