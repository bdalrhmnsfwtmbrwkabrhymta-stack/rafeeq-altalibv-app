package com.hawas.study.dofaati.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.ui.graphics.vector.ImageVector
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
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.media.MediaRecorder
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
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
import android.provider.MediaStore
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
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Star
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.ui.text.style.TextOverflow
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
    val audioPath: String = "",
    val marksMillis: List<Long> = emptyList()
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
                put("marksMillis", org.json.JSONArray(lecture.marksMillis))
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
            audioPath = obj.optString("audioPath"),
            marksMillis = runCatching {
                val arr = obj.optJSONArray("marksMillis") ?: org.json.JSONArray()
                (0 until arr.length()).map { arr.optLong(it) }
            }.getOrDefault(emptyList())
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
        subject: String,
        language: String = "عربي"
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
                append("لغة المحاضرة: $language — اكتب التفريغ بنفس اللغة دي.\n")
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
    data class RecordSetup(val title: String, val subject: String, val mode: String, val language: String) : LectureNav
    data class Record(
        val title: String,
        val subject: String,
        val mode: String,
        val language: String,
        val place: String
    ) : LectureNav
    data class Saved(val lectureId: String) : LectureNav
    data class Transcribing(val lectureId: String) : LectureNav
    data class Detail(val lectureId: String, val tool: LectureTool?) : LectureNav
    data object Compare : LectureNav
    data object Noise : LectureNav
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
            onFileTool = { nav = LectureNav.FileTool(it) },
            onNoise = { nav = LectureNav.Noise }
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
            onRecord = { title, subject, mode, language ->
                nav = LectureNav.RecordSetup(title, subject, mode, language)
            },
            onSaved = { lecture ->
                refresh()
                nav = LectureNav.Detail(lecture.id, current.tool)
            }
        )

        is LectureNav.RecordSetup -> LectureRecordSetupScreen(
            title = current.title,
            subject = current.subject,
            mode = current.mode,
            language = current.language,
            onBack = { nav = LectureNav.Branch(null) },
            onStart = { place, chosenLanguage ->
                nav = LectureNav.Record(current.title, current.subject, current.mode, chosenLanguage, place)
            }
        )

        is LectureNav.Record -> LectureRecordScreen(
            title = current.title,
            subject = current.subject,
            mode = current.mode,
            language = current.language,
            place = current.place,
            onBack = { nav = LectureNav.Branch(null) },
            onSaved = { lecture ->
                refresh()
                nav = LectureNav.Transcribing(lecture.id)
            }
        )

        is LectureNav.Transcribing -> LectureTranscribingScreen(
            lectureId = current.lectureId,
            onBack = { refresh(); nav = LectureNav.Saved(current.lectureId) },
            onFinished = { updated ->
                refresh()
                nav = LectureNav.Saved(updated.id)
            }
        )

        is LectureNav.Saved -> {
            val lecture = lectures.firstOrNull { it.id == current.lectureId }
            if (lecture == null) {
                LaunchedEffect(Unit) { nav = LectureNav.Home }
            } else {
                LectureSavedScreen(
                    lecture = lecture,
                    onBack = { refresh(); nav = LectureNav.Detail(lecture.id, null) },
                    onOpenLibrary = { refresh(); nav = LectureNav.Home },
                    onUpdated = { updated ->
                        refresh()
                        nav = LectureNav.Detail(updated.id, null)
                    }
                )
            }
        }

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

        is LectureNav.Noise -> NoiseIsolationScreen(
            lectures = lectures,
            onBack = { nav = LectureNav.Home }
        )

    }
}

@Composable
private fun LecturesHomeScreen(
    onBack: () -> Unit,
    onTool: (LectureTool) -> Unit,
    onRecord: () -> Unit,
    onFileTool: (LectureFileTool) -> Unit,
    onNoise: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }

    val tools = listOf(
        LectureHomeItem("المحاضرة PDF", "اتكتبت مرتبة بعناوين ونقط وتعريفات واتحفظت", Icons.Default.Description, LectureBlue.IconSquare, LectureBlue.Primary, "lecture_tool_PDF") { onTool(LectureTool.PDF) },
        LectureHomeItem("أسئلة من المحاضرة", "أسئلة بإجاباتها من كلام الدكتور", Icons.Default.Quiz, LectureBlue.IconSquare, LectureBlue.Primary, "lecture_tool_QUESTIONS") { onTool(LectureTool.QUESTIONS) },
        LectureHomeItem("المهم في المحاضرة", "اللي الدكتور قال عليه مهم وهييجي في الامتحان", Icons.Default.Campaign, LectureBlue.IconSquare, LectureBlue.Primary, "lecture_tool_IMPORTANT") { onTool(LectureTool.IMPORTANT) },
        LectureHomeItem("أجزاء المحاضرة", "كل موضوع بوقته واسمعه من الدكتور", Icons.Default.FormatListBulleted, LectureBlue.IconSquare, LectureBlue.Primary, "lecture_tool_PARTS") { onTool(LectureTool.PARTS) },
        LectureHomeItem("لخص المحاضرة", "ملخص مرتب تراجع منه بسرعة", Icons.Default.Summarize, LectureBlue.IconSquare, LectureBlue.Primary, "lecture_tool_SUMMARY") { onTool(LectureTool.SUMMARY) },
        LectureHomeItem("كروت من المحاضرة", "سؤال وجواب وتقليب وتحمّل منها", Icons.Default.Style, LectureBlue.IconSquare, LectureBlue.Primary, "lecture_tool_CARDS") { onTool(LectureTool.CARDS) },
        LectureHomeItem("امتحان من المحاضرة", "امتحان قصير من كلام الدكتور", Icons.Default.Quiz, LectureBlue.IconSquare, LectureBlue.Primary, "lecture_tool_EXAM") { onTool(LectureTool.EXAM) },
        LectureHomeItem("اسأل المحاضرة", "اسأل عن أي حاجة في المحاضرة", Icons.Default.QuestionAnswer, LectureBlue.IconSquare, LectureBlue.Primary, "lecture_tool_ASK") { onTool(LectureTool.ASK) },
        LectureHomeItem("عزل الضوضاء", "نظّف التسجيل من الدوشة قبل ما تفرّغه", Icons.Default.GraphicEq, LectureColors.PurpleSoft, LectureColors.Purple, "lecture_tool_NOISE") { onNoise() },
        LectureHomeItem("قارن بين محاضرتين", "شوف المشترك والمختلف بين محاضرتين", Icons.Default.Compare, LectureColors.PurpleSoft, LectureColors.Purple, "lecture_tool_COMPARE") { onTool(LectureTool.COMPARE) },
        LectureHomeItem("ضغط المحاضرات", "نفس المحاضرة بحجم أصغر بكتير", Icons.Default.Compress, LectureBlue.IconSquare, LectureBlue.Primary, "lecture_compress_card") { onFileTool(LectureFileTool.COMPRESS) },
        LectureHomeItem("حول لـ Opus", "نفس صيغة ريكوردات الواتس", Icons.Default.SwapHoriz, LectureBlue.IconSquare, LectureBlue.Primary, "lecture_convert_card") { onFileTool(LectureFileTool.CONVERT) },
        LectureHomeItem("تسجيل المحاضرة", "سجّل المحاضرة بجودة عالية", Icons.Default.Mic, LectureColors.MaroonSoft, LectureColors.Maroon, "lecture_record_card") { onRecord() }
    )
    val visible = if (query.isBlank()) tools else tools.filter { it.title.contains(query, ignoreCase = true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LectureBlue.Page)
            .testTag("lectures_home")
    ) {
        LectureHeader(
            title = "المحاضرات",
            subtitle = "سجل المحاضرة وفرغها واسمعلها تاني",
            onNavigateBack = onBack,
            onSearch = { searchOpen = !searchOpen },
            onMic = onRecord,
            testTag = "lectures_header"
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (searchOpen) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                        border = androidx.compose.foundation.BorderStroke(1.dp, LectureColors.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        androidx.compose.foundation.text.BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(
                                fontFamily = ReadexProFontFamily,
                                fontSize = 14.sp,
                                color = LectureColors.Ink,
                                textAlign = TextAlign.End
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp)
                                .testTag("lectures_search_field"),
                            decorationBox = { inner ->
                                if (query.isBlank()) {
                                    Text(
                                        "دوّر على أداة",
                                        fontFamily = ReadexProFontFamily,
                                        fontSize = 14.sp,
                                        color = LectureColors.Muted,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                inner()
                            }
                        )
                    }
                }
            }
            item {
                LectureCardBox(containerColor = LectureBlue.Header, onClick = onRecord, testTag = "lecture_transcribe_hero") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LectureIconSquare(Icons.Default.GraphicEq, LectureBlue.Primary, Color.White, size = 62.dp, iconSize = 30.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text(
                                "تفريغ المحاضرة",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                color = LectureBlue.Title,
                                textAlign = TextAlign.End
                            )
                            Text(
                                "التسجيل يبقى كلام مكتوب",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 12.sp,
                                color = LectureBlue.Primary,
                                textAlign = TextAlign.End
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Surface(shape = CircleShape, color = LectureBlue.Primary, modifier = Modifier.size(52.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.ArrowBack, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                        }
                    }
                }
            }
            item {
                LectureSectionHeader(
                    number = "١",
                    title = "اشتغل على محاضرتك",
                    subtitle = "اختار المحاضرة واعمل منها اللي محتاجه"
                )
            }
            items(visible.size) { index ->
                val item = visible[index]
                LectureRowCard(
                    title = item.title,
                    subtitle = item.subtitle,
                    icon = item.icon,
                    iconBg = item.iconBg,
                    iconTint = item.iconTint,
                    onClick = item.onClick,
                    testTag = item.testTag
                )
            }
            if (visible.isEmpty()) {
                item {
                    Text(
                        "مفيش أداة بالاسم ده",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 13.sp,
                        color = LectureColors.Muted,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

private data class LectureHomeItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val iconBg: Color,
    val iconTint: Color,
    val testTag: String,
    val onClick: () -> Unit
)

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
            .background(LectureColors.Bg)
            .testTag("lecture_pick_${tool.name}")
    ) {
        LectureHeader(
            title = tool.label,
            subtitle = tool.hint,
            onNavigateBack = onBack,
            testTag = "lecture_pick_header"
        )
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp)) {
            LecturePrimaryButton(
                text = "فرع تسجيل جديد",
                onClick = onNewBranch,
                testTag = "lecture_new_branch",
                color = LectureColors.Teal,
                icon = Icons.Default.Mic
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (lectures.isEmpty()) {
                item {
                    LectureCardBox {
                        Column(modifier = Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "لسه مفيش محاضرات",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = LectureColors.Ink
                            )
                            Text(
                                "سجل محاضرة أو ارفع تسجيل، وهتلاقيها هنا على طول.",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 12.sp,
                                color = LectureColors.Muted,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(lectures) { lecture ->
                    LectureRowCard(
                        title = lecture.title,
                        subtitle = "${lecture.subject} · ${lecture.mode} · ${lecture.transcript.length} حرف",
                        icon = Icons.Default.RecordVoiceOver,
                        iconBg = LectureColors.BlueSoft,
                        iconTint = LectureColors.BlueIcon,
                        onClick = { onPick(lecture) },
                        testTag = "lecture_pick_item_${lecture.id}"
                    )
                }
            }
        }
    }
}

@Composable
fun LectureBranchScreen(
    tool: LectureTool?,
    onBack: () -> Unit,
    onRecord: (String, String, String, String) -> Unit,
    onSaved: (Lecture) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember {
        mutableStateOf("محاضرة " + SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date()))
    }
    var subject by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("أدق") }
    var language by remember { mutableStateOf("عربي") }
    var busy by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var youtubeLink by remember { mutableStateOf("") }
    var showYoutube by remember { mutableStateOf(false) }
    var readyPercent by remember { mutableIntStateOf(0) }
    var readyNote by remember { mutableStateOf("") }
    var showEnv by remember { mutableStateOf(false) }

    fun micGranted(): Boolean = androidx.core.content.ContextCompat.checkSelfPermission(
        context, android.Manifest.permission.RECORD_AUDIO
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    fun computeReadiness() {
        val checks = listOf(
            micGranted(),
            FirebaseApp.getApps(context).isNotEmpty(),
            runCatching { context.filesDir.canWrite() }.getOrDefault(false)
        )
        val done = checks.count { it }
        readyPercent = (done * 100) / checks.size
        readyNote = when {
            readyPercent == 100 -> "جاهز — التفريغ شغال على الجهاز ده"
            !checks[0] -> "ناقص إذن المايك"
            !checks[1] -> "ناقص الاتصال بمحرك التفريغ"
            else -> "ناقص مساحة على الجهاز"
        }
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        computeReadiness()
    }

    LaunchedEffect(Unit) { computeReadiness() }

    if (showEnv) {
        LectureEnvSheet(
            percent = readyPercent,
            micOk = micGranted(),
            engineOk = FirebaseApp.getApps(context).isNotEmpty(),
            spaceOk = runCatching { context.filesDir.canWrite() }.getOrDefault(false),
            onMic = { micPermission.launch(android.Manifest.permission.RECORD_AUDIO) },
            onClose = { showEnv = false }
        )
    }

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
                subject = subject.ifBlank { "عام" },
                language = language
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
                errorText = friendlyTranscribeError(err.message)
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
            .background(LectureColors.Bg)
            .testTag("lecture_branch")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFFFDFBF6))
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag("lecture_branch_header"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "رجوع",
                tint = Color(0xFF1F262C),
                modifier = Modifier
                    .size(26.dp)
                    .clickable { onBack() }
                    .testTag("lecture_branch_back")
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                "فرع المحاضرة",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = Color(0xFF1F262C)
            )
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFE5443B)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = "شرح", tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(Icons.Default.AccessTime, contentDescription = null, tint = LectureColors.TealDark, modifier = Modifier.size(20.dp))
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFFE7EDF9),
                    modifier = Modifier.fillMaxWidth().testTag("lecture_branch_hero")
                ) {
                  Box {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .offset(x = (-44).dp, y = 54.dp)
                            .size(160.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFD3E0F7))
                    )
                    Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.End) {
                        // رسمة المرجع: موجة صوت + أسطر + سهم
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                listOf(14, 26, 34, 22, 30, 16, 24).forEach { h ->
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 1.dp)
                                            .width(3.dp)
                                            .height(h.dp)
                                            .background(Color(0xFF3B5B9E), RoundedCornerShape(2.dp))
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Icon(Icons.Filled.ArrowBack, contentDescription = null, tint = Color(0xFF3B5B9E), modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.weight(1f))
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                listOf(150, 110, 170, 90).forEach { w ->
                                    Box(
                                        modifier = Modifier
                                            .width(w.dp)
                                            .height(7.dp)
                                            .background(Color(0xFF3B5B9E).copy(alpha = 0.75f), RoundedCornerShape(4.dp))
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            "كلام الدكتور — نص تذاكر منه",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = Color(0xFF1F3358),
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "منسق ومتقسم فقرات، وتطلع منه ملخص وأسئلة",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 12.sp,
                            color = Color(0xFF5B6B95),
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                  }
                }
            }
            item {
                LectureCardBox {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = subject, onValueChange = { subject = it },
                            label = { Text("المادة — مثال: أحياء", fontFamily = ReadexProFontFamily) },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.MenuBook,
                                    contentDescription = null,
                                    tint = LectureColors.Muted,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            modifier = Modifier.fillMaxWidth().testTag("lecture_subject_input"),
                            singleLine = true
                        )
                    }
                }
            }
            item {
                LectureCardBox {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = null,
                                tint = LectureColors.Muted,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                "طريقة التفريغ",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = LectureColors.Ink,
                                textAlign = TextAlign.End
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("أدق", "أسرع", "أونلاين").forEach { option ->
                                LecturePill(
                                    text = option,
                                    selected = mode == option,
                                    onClick = { mode = option },
                                    testTag = "lecture_mode_$option",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Text(
                            text = when (mode) {
                                "أسرع" -> "بيخلص بسرعة ويركّز على الكلام الأساسي."
                                "أونلاين" -> "تفريغ كامل منظم بعناوين."
                                else -> "بياخد وقت أطول شوية والنتيجة أدق"
                            },
                            fontFamily = ReadexProFontFamily, fontSize = 11.5.sp, color = LectureColors.Muted,
                            textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            item {
                LectureCardBox(testTag = "lecture_ready_card") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(shape = CircleShape, color = LectureColors.GreenSoft, modifier = Modifier.size(40.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Bolt, contentDescription = null, tint = LectureColors.Green, modifier = Modifier.size(20.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text(
                                "كمل إعداد التفريغ",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = LectureColors.Ink,
                                textAlign = TextAlign.End
                            )
                            Text(
                                "الإعداد وصل $readyPercent٪ — $readyNote",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 11.5.sp,
                                color = LectureColors.Muted,
                                textAlign = TextAlign.End
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = LectureColors.Green,
                            modifier = Modifier
                                .clickable {
                                    if (!micGranted()) {
                                        micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
                                    } else {
                                        computeReadiness()
                                    }
                                }
                                .testTag("lecture_ready_button")
                        ) {
                            Text(
                                "كمل",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 11.dp)
                            )
                        }
                    }
                }
            }
            item {
                LectureCardBox(onClick = { showEnv = true }, testTag = "lecture_english_env") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(LectureColors.GreenSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = null, tint = LectureColors.Green, modifier = Modifier.size(22.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text(
                                "قم بإعداد بيئة تفريغ الإنجليزي",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = LectureColors.Ink,
                                textAlign = TextAlign.End
                            )
                            Text(
                                "إعداد مرة واحدة: إذن المايك + محرك التفريغ + المساحة",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 11.5.sp,
                                color = LectureColors.Muted,
                                textAlign = TextAlign.End
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Surface(shape = RoundedCornerShape(14.dp), color = LectureColors.Green) {
                            Text(
                                "إعداد",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }
            item {
                LectureCardBox(onClick = { onRecord(title, subject, mode, language) }, testTag = "lecture_start_record") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(shape = CircleShape, color = Color(0xFFB12D44), modifier = Modifier.size(56.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text(
                                "سجل المحاضرة دلوقتي",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = LectureColors.Ink,
                                textAlign = TextAlign.End
                            )
                            Text(
                                "جودة عالية، بيقرّب صوت الدكتور، وبيتكتب الكلام وهو بيتقال",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 11.5.sp,
                                color = LectureColors.Muted,
                                textAlign = TextAlign.End
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(Icons.Default.ChevronLeft, contentDescription = null, tint = Color(0xFF9AA6A4), modifier = Modifier.size(20.dp))
                    }
                }
            }
            item {
                LectureCardBox(
                    onClick = { if (!busy) audioPicker.launch("audio/*") },
                    testTag = "lecture_upload_audio"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(shape = RoundedCornerShape(18.dp), color = LectureColors.Purple, modifier = Modifier.size(56.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Upload, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text(
                                "ارفع تسجيل المحاضرة",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = LectureColors.Ink,
                                textAlign = TextAlign.End
                            )
                            Text(
                                "تسجيل الموبايل، فيوس واتساب، أو أي ملف صوت",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 11.5.sp,
                                color = LectureColors.Muted,
                                textAlign = TextAlign.End
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(Icons.Default.ChevronLeft, contentDescription = null, tint = Color(0xFF9AA6A4), modifier = Modifier.size(20.dp))
                    }
                }
            }
            item {
                Text(
                    "— أو —",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 13.sp,
                    color = LectureColors.Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LectureCardBox(
                        modifier = Modifier.weight(1f),
                        onClick = { showYoutube = true },
                        testTag = "lecture_youtube"
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            LectureIconSquare(Icons.Default.PlayArrow, LectureColors.PinkSoft, LectureColors.PinkIcon, size = 48.dp)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("يوتيوب", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = LectureColors.Ink)
                            Text("رابط", fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = LectureColors.Muted)
                        }
                    }
                    LectureCardBox(
                        modifier = Modifier.weight(1f),
                        onClick = { if (!busy) videoPicker.launch("video/*") },
                        testTag = "lecture_pick_video"
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            LectureIconSquare(Icons.Default.PlayArrow, LectureColors.BlueSoft, LectureColors.BlueIcon, size = 48.dp)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("فيديو", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = LectureColors.Ink)
                            Text("أي فيديو على موبايلك", fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = LectureColors.Muted)
                        }
                    }
                }
            }
            if (busy) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = LectureColors.Teal)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("بيتفّرغ دلوقتي…", fontFamily = ReadexProFontFamily, fontSize = 12.5.sp, color = LectureColors.Teal)
                    }
                }
            }
            errorText?.let { message ->
                item {
                    Surface(shape = RoundedCornerShape(18.dp), color = Color(0xFFFDECEC), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            message,
                            fontFamily = ReadexProFontFamily,
                            fontSize = 12.5.sp,
                            color = Color(0xFF991B1B),
                            textAlign = TextAlign.End,
                            modifier = Modifier.padding(14.dp).fillMaxWidth()
                        )
                    }
                }
            }
            item {
                LectureNoteCard(
                    "عشان التفريغ يطلع مظبوط لازم الصوت يكون واضح: سجّل قريب من الدكتور وبعيد عن الدوشة، ويفضّل بمسجل الموبايل نفسه. التسجيل البعيد أو اللي حواليه دوشة ممكن يطلع فيه كلام مش مظبوط."
                )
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
                        "تحميل الفيديو من يوتيوب جوه التطبيق مش مدعوم. نزّل الصوت من يوتيوب وارفعه هنا، وهيتفرغ عادي.",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = LectureColors.Muted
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
private fun LectureCompactHeader(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
    testTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFFFDFBF6))
            .statusBarsPadding()
            .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 14.dp)
            .testTag(testTag)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "رجوع",
                tint = Color(0xFF1F262C),
                modifier = Modifier
                    .size(26.dp)
                    .clickable { onBack() }
                    .testTag("${testTag}_back")
            )
        }
        if (subtitle != null) {
            Text(
                subtitle,
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.5.sp,
                color = LectureColors.Muted,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text(
            title,
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 30.sp,
            color = Color(0xFF1F262C),
            textAlign = TextAlign.End,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun lectureClock(ms: Int): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}

@Composable
private fun LectureSavedStatCard(
    emoji: String,
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(emoji, fontSize = 12.sp)
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    value,
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = LectureColors.Ink
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                label,
                fontFamily = ReadexProFontFamily,
                fontSize = 10.5.sp,
                color = LectureColors.Muted,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun LectureSavedSegment(text: String, selected: Boolean, onClick: () -> Unit, testTag: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) Color(0xFFB12D44) else Color(0xFFFDECEC),
        modifier = modifier.clickable { onClick() }.testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 11.dp)) {
            Text(
                text,
                fontFamily = ReadexProFontFamily,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 13.sp,
                color = if (selected) Color.White else Color(0xFFA93123),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun LectureSavedScreen(
    lecture: Lecture,
    onBack: () -> Unit,
    onOpenLibrary: () -> Unit,
    onUpdated: (Lecture) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audioFile = remember(lecture.id) {
        listOf(lecture.audioPath, LectureStore.audioFile(context, lecture.id).absolutePath)
            .firstOrNull { it.isNotBlank() && File(it).exists() }
            ?.let { File(it) }
    }
    var cleanFile by remember { mutableStateOf<File?>(null) }
    var cleaning by remember { mutableStateOf(false) }
    var useClean by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var positionMs by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableIntStateOf(0) }
    var transcribing by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var transcript by remember { mutableStateOf(lecture.transcript) }
    var exportedUri by remember { mutableStateOf<Uri?>(null) }
    var volume by remember { mutableFloatStateOf(1f) }
    var muted by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1f) }

    val source = if (useClean && cleanFile != null) cleanFile else audioFile
    val player = remember { MediaPlayer() }

    LaunchedEffect(source) {
        playing = false
        positionMs = 0
        durationMs = 0
        val f = source ?: return@LaunchedEffect
        runCatching {
            player.reset()
            player.setDataSource(f.absolutePath)
            player.prepare()
            durationMs = player.duration
        }
    }
    LaunchedEffect(playing) {
        while (playing) {
            positionMs = runCatching { player.currentPosition }.getOrDefault(0)
            delay(200)
        }
    }
    DisposableEffect(Unit) {
        onDispose { runCatching { player.release() } }
    }

    fun togglePlay() {
        if (source == null) return
        if (playing) {
            runCatching { player.pause() }
            playing = false
        } else {
            runCatching {
                if (durationMs > 0 && positionMs >= durationMs - 300) player.seekTo(0)
                player.start()
            }.onSuccess { playing = true }
        }
    }

    fun exportToLibrary(): Uri? {
        val f = source ?: return null
        return runCatching {
            val mime = if (f.extension.equals("wav", true)) "audio/wav" else "audio/mp4"
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "mutaalim_" + lecture.id + "_" + f.name)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/mutaalim")
                }
            }
            val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    f.inputStream().use { input -> input.copyTo(out) }
                }
            }
            uri
        }.getOrNull()
    }

    fun saveToDevice() {
        scope.launch {
            val uri = withContext(Dispatchers.IO) { exportToLibrary() }
            if (uri == null) {
                errorText = "مش قادر أحفظ التسجيل في مكتبة الموبايل."
            } else {
                exportedUri = uri
                Toast.makeText(context, "التسجيل اتحفظ في مكتبة الموبايل", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun shareRecording() {
        scope.launch {
            val uri = exportedUri ?: withContext(Dispatchers.IO) { exportToLibrary() }
            if (uri == null) {
                errorText = "مفيش ملف صوت محفوظ للمحاضرة دي، فمش قادر أشاركه."
                return@launch
            }
            exportedUri = uri
            runCatching {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "audio/*"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(
                    Intent.createChooser(send, "شارك التسجيل").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    fun cleanNow() {
        if (cleaning) return
        val f = audioFile
        if (f == null) {
            errorText = "مفيش تسجيل محفوظ للمحاضرة دي."
            return
        }
        cleaning = true
        errorText = null
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                LectureAudioTools.cleanNoise(f, File(context.filesDir, "lectures"), 1, false)
            }
            cleaning = false
            if (res == null) {
                errorText = "تنقية الصوت ماحصلتش. جرّب تاني."
            } else {
                cleanFile = res.file
                useClean = true
            }
        }
    }

    fun transcribeNow() {
        if (transcribing) return
        val f = source
        if (f == null) {
            errorText = "مفيش تسجيل محفوظ للمحاضرة دي."
            return
        }
        transcribing = true
        errorText = null
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { runCatching { f.readBytes() }.getOrDefault(ByteArray(0)) }
            val mime = if (f.extension.equals("wav", true)) "audio/wav" else "audio/mp4"
            val res = if (bytes.isEmpty()) {
                Result.failure<String>(IllegalStateException("ملف التسجيل فاضي"))
            } else {
                LectureAi(context).transcribe(
                    bytes = bytes,
                    mimeType = mime,
                    mode = lecture.mode,
                    title = lecture.title,
                    subject = lecture.subject,
                    language = "عربي"
                )
            }
            transcribing = false
            res.onSuccess { text ->
                transcript = text
                val updated = lecture.copy(transcript = text)
                LectureStore.save(context, updated)
                onUpdated(updated)
            }.onFailure { err ->
                errorText = friendlyTranscribeError(err.message)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LectureColors.Bg)
            .testTag("lecture_saved")
    ) {
        LectureCompactHeader(
            title = "سجل المحاضرة",
            subtitle = "جودة عالية، وبيكمل والشاشة مقفولة",
            onBack = onBack,
            testTag = "lecture_saved_header"
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.size(84.dp).clip(CircleShape).background(LectureColors.GreenSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF2F6B4F), modifier = Modifier.size(40.dp))
            }
            Text(
                "المحاضرة اتحفظت 🎉",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = Color(0xFF1F262C),
                textAlign = TextAlign.Center
            )
            Text(
                lecture.title,
                fontFamily = ReadexProFontFamily,
                fontSize = 12.5.sp,
                color = LectureColors.Muted,
                textAlign = TextAlign.Center
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LectureSavedStatCard("⭐", "${lecture.marksMillis.size}", "علامة مهمة", Modifier.weight(1f))
                LectureSavedStatCard("⏱", lectureClock(durationMs), "المدة", Modifier.weight(1f))
                LectureSavedStatCard(
                    "💾",
                    if (source == null) "—" else String.format(Locale.US, "%.1f ميجا", source.length() / 1048576.0),
                    "الحجم",
                    Modifier.weight(1f)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LectureSavedSegment(
                    text = "الأصلي",
                    selected = !useClean,
                    onClick = { useClean = false },
                    testTag = "lecture_saved_original",
                    modifier = Modifier.weight(1f)
                )
                LectureSavedSegment(
                    text = if (cleaning) "بننضف الصوت…" else "صوت نقي ✨",
                    selected = useClean,
                    onClick = { if (cleanFile == null) cleanNow() else useClean = true },
                    testTag = "lecture_saved_clean",
                    modifier = Modifier.weight(1f)
                )
            }
            Surface(shape = RoundedCornerShape(22.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "🎧 اسمع المحاضرة",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = LectureColors.Ink,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Slider(
                        value = positionMs.toFloat().coerceIn(0f, durationMs.coerceAtLeast(1).toFloat()),
                        onValueChange = { value ->
                            positionMs = value.toInt()
                            runCatching { player.seekTo(value.toInt()) }
                        },
                        valueRange = 0f..durationMs.coerceAtLeast(1).toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFFA93123),
                            activeTrackColor = Color(0xFFA93123),
                            inactiveTrackColor = Color(0xFFF0D5D2)
                        ),
                        modifier = Modifier.testTag("lecture_saved_seek")
                    )
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            lectureClock(positionMs),
                            fontFamily = ReadexProFontFamily,
                            fontSize = 11.sp,
                            color = LectureColors.Muted
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            lectureClock(durationMs),
                            fontFamily = ReadexProFontFamily,
                            fontSize = 11.sp,
                            color = LectureColors.Muted
                        )
                    }
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFFA93123),
                            modifier = Modifier
                                .size(74.dp)
                                .clickable { togglePlay() }
                                .testTag("lecture_saved_play")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (playing) "إيقاف" else "تشغيل",
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                            contentDescription = if (muted) "شغّل الصوت" else "اكتم",
                            tint = Color(0xFFA93123),
                            modifier = Modifier
                                .size(22.dp)
                                .clickable {
                                    muted = !muted
                                    runCatching { player.setVolume(if (muted) 0f else volume, if (muted) 0f else volume) }
                                }
                                .testTag("lecture_saved_mute")
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Slider(
                            value = if (muted) 0f else volume,
                            onValueChange = { v ->
                                volume = v
                                muted = v <= 0.01f
                                runCatching { player.setVolume(v, v) }
                            },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = Color(0xFFA93123),
                                activeTrackColor = Color(0xFFA93123),
                                inactiveTrackColor = Color(0xFFF0D5D2)
                            ),
                            modifier = Modifier.weight(1f).testTag("lecture_saved_volume")
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color(0xFFF3F5FB),
                            modifier = Modifier
                                .clickable {
                                    speed = when (speed) {
                                        1f -> 1.25f
                                        1.25f -> 1.5f
                                        1.5f -> 2f
                                        else -> 1f
                                    }
                                    runCatching {
                                        player.playbackParams = player.playbackParams.setSpeed(speed)
                                    }
                                }
                                .testTag("lecture_saved_speed")
                        ) {
                            Text(
                                if (speed == 1f) "×١" else "×" + String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.'),
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = LectureColors.Ink,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                    if (source == null) {
                        Text(
                            "مفيش ملف صوت محفوظ للمحاضرة دي.",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 11.5.sp,
                            color = LectureColors.Muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            if (lecture.marksMillis.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFFFFF7E0), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "⭐ الحاجات المهمة — دوس تروحلها",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = Color(0xFF7A4E10),
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            lecture.marksMillis.forEach { mark ->
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, Color(0xFFE9CB8C)),
                                    modifier = Modifier.clickable {
                                        positionMs = mark.toInt()
                                        runCatching { player.seekTo(mark.toInt()) }
                                    }
                                ) {
                                    Text(
                                        lectureClock(mark.toInt()) + " ⭐",
                                        fontFamily = ReadexProFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = Color(0xFF7A4E10),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (transcript.isBlank()) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF6C4BC4),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { transcribeNow() }
                        .testTag("lecture_saved_transcribe")
                ) {
                    Text(
                        if (transcribing) "بيفرّغ…" else "✨ فرغها دلوقتي",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 15.dp)
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF6C4BC4),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onUpdated(lecture.copy(transcript = transcript)) }
                        .testTag("lecture_saved_open_text")
                ) {
                    Text(
                        "📄 افتح النص",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 15.dp)
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White,
                    border = BorderStroke(1.dp, LectureColors.Border),
                    modifier = Modifier.weight(1f).clickable { saveToDevice() }.testTag("lecture_saved_export")
                ) {
                    Text(
                        "📤 احفظ على موبايلك",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = LectureColors.Ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 13.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White,
                    border = BorderStroke(1.dp, LectureColors.Border),
                    modifier = Modifier.weight(1f).clickable { onOpenLibrary() }.testTag("lecture_saved_library")
                ) {
                    Text(
                        "📁 افتح شطتي",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = LectureColors.Ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 13.dp)
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.White,
                border = BorderStroke(1.dp, LectureColors.Border),
                modifier = Modifier.fillMaxWidth().clickable { shareRecording() }.testTag("lecture_saved_share")
            ) {
                Text(
                    "🔗 شارك التسجيل",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = LectureColors.Ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 13.dp)
                )
            }
            errorText?.let { message ->
                Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFFFDECEC), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        message,
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = Color(0xFF991B1B),
                        textAlign = TextAlign.End,
                        modifier = Modifier.padding(14.dp).fillMaxWidth()
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Transparent,
                border = BorderStroke(1.dp, Color(0xFFD9D3C7)),
                modifier = Modifier.clickable { onBack() }.testTag("lecture_saved_done")
            ) {
                Text(
                    "خلص",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = LectureColors.Muted,
                    modifier = Modifier.padding(horizontal = 34.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
fun LectureRecordSetupScreen(
    title: String,
    subject: String,
    mode: String,
    language: String,
    onBack: () -> Unit,
    onStart: (String, String) -> Unit
) {
    val context = LocalContext.current
    var chosenLanguage by remember { mutableStateOf(language) }
    var place by remember { mutableStateOf("مدرج أو قاعة") }
    var dictate by remember { mutableStateOf(false) }
    var micBlocked by remember { mutableStateOf(false) }
    var pendingStart by remember { mutableStateOf(false) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            micBlocked = false
            if (pendingStart) {
                pendingStart = false
                onStart(place, chosenLanguage)
            }
        } else {
            pendingStart = false
            micBlocked = true
        }
    }

    fun begin() {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) {
            onStart(place, chosenLanguage)
        } else {
            pendingStart = true
            micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LectureColors.Bg)
            .testTag("lecture_record_setup")
    ) {
        LectureCompactHeader(
            title = "سجل المحاضرة",
            subtitle = "جودة عالية، وبيكمل والشاشة مقفولة",
            onBack = onBack,
            testTag = "lecture_setup_header"
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFFFCF3CC), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = RoundedCornerShape(50), color = Color(0xFFEA9F44)) {
                        Text(
                            "رقي",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Text(
                            "إنت في الخطة المجانية",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = Color(0xFF7A4E10),
                            textAlign = TextAlign.End
                        )
                        Text(
                            "رقي لخطة مدفوعة عشان تسجل محاضراتك وتتكتب وهي بتتنقل",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 11.5.sp,
                            color = Color(0xFF7A4E10),
                            textAlign = TextAlign.End
                        )
                    }
                }
            }
            Surface(shape = RoundedCornerShape(22.dp), color = Color(0xFFB12D44), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.2f), modifier = Modifier.size(58.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Text(
                            "سجل محاضراتك كاملة",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = Color.White,
                            textAlign = TextAlign.End
                        )
                        Text("🔒 بيكمل والشاشة مقفولة", fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = Color.White.copy(alpha = 0.95f), textAlign = TextAlign.End)
                        Text("🎙 بيقرّب صوت الدكتور لو بعيد", fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = Color.White.copy(alpha = 0.95f), textAlign = TextAlign.End)
                        Text("💾 بيتحفظ في شغانك ومكتبتك", fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = Color.White.copy(alpha = 0.95f), textAlign = TextAlign.End)
                    }
                }
            }
            Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, tint = LectureColors.Muted, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text("اسم المحاضرة", fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = LectureColors.Muted, textAlign = TextAlign.End)
                        Text(title, fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = LectureColors.Ink, textAlign = TextAlign.End)
                    }
                }
            }
            Text(
                "مكان التسجيل",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = LectureColors.Ink,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LecturePlaceCard(
                    label = "سكني أو معمل",
                    hint = "المعيد قريب منك",
                    emoji = "🧑‍🏫",
                    selected = place == "سكني أو معمل",
                    onClick = { place = "سكني أو معمل" },
                    modifier = Modifier.weight(1f)
                )
                LecturePlaceCard(
                    label = "مدرج أو قاعة",
                    hint = "الدكتور بعيد — بيقرّب صوته",
                    emoji = "🏛",
                    selected = place == "مدرج أو قاعة",
                    onClick = { place = "مدرج أو قاعة" },
                    modifier = Modifier.weight(1f)
                )
            }
            Surface(shape = RoundedCornerShape(14.dp), color = LectureColors.GreenSoft, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null, tint = LectureColors.Green, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        "مايك الموبايل — حطه ناحية الدكتور",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = LectureColors.Green,
                        textAlign = TextAlign.End
                    )
                }
            }
            LectureCardBox(testTag = "lecture_setup_language") {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "لغة المحاضرة",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = LectureColors.Ink,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("عربي" to 1f, "إنجليزي" to 1f, "عربي+إنجليزي" to 1.6f).forEach { pair ->
                            LecturePill(
                                text = pair.first,
                                selected = chosenLanguage == pair.first,
                                onClick = { chosenLanguage = pair.first },
                                testTag = "lecture_setup_lang_${pair.first}",
                                modifier = Modifier.weight(pair.second)
                            )
                        }
                    }
                }
            }
            LectureCardBox(testTag = "lecture_setup_dictate") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = dictate,
                        onCheckedChange = { dictate = it },
                        modifier = Modifier.testTag("lecture_setup_dictate_switch")
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Text(
                            "اكتب الكلام وهو بيتقال",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = LectureColors.Ink,
                            textAlign = TextAlign.End
                        )
                        Text(
                            "على موبايلك من غير نت — يظهر كل حوالي ١٠ ثانية. مقفول افتراضيًا لأنه بيستهلك من حصة Gemini اليومية (٢٠ طلب فري تير).",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 11.sp,
                            color = LectureColors.Muted,
                            textAlign = TextAlign.End
                        )
                    }
                }
            }
            LectureCardBox {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "عشان أحسن صوت",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = LectureColors.Ink,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth()
                    )
                    listOf(
                        "اقعد قريب من الدكتور على قد ما تقدر، وسيب الموبايل على الترابيزة.",
                        "ما تحطش الموبايل في جيبك أو تحت كشك — المايك لازم يبقى مكشوف.",
                        "تقدر تقفل الشاشة وتكمل — إشعار التسجيل هيفضل فوق.",
                        "دوس النجمة لما الدكتور يقول «ده مهم» وهتلاقيها في الكلام المكتوب."
                    ).forEach { line ->
                        Text(
                            "• $line",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 11.5.sp,
                            color = LectureColors.Muted,
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            if (micBlocked) {
                Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFFFDECEC), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "إذن المايك مقفول، فمش هقدر أسجل. افتح إعدادات التطبيق واسمح بالميكروفون وبعدها دوس «ابدأ التسجيل» تاني.",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = Color(0xFF991B1B),
                        textAlign = TextAlign.End,
                        modifier = Modifier.padding(14.dp).fillMaxWidth()
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0xFFA93123),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { begin() }
                    .testTag("lecture_setup_start")
            ) {
                Text(
                    "ابدأ التسجيل",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun LecturePlaceCard(
    label: String,
    hint: String,
    emoji: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) Color(0xFFFDECEC) else Color.White,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) Color(0xFFA93123) else LectureColors.Border),
        modifier = modifier.clickable { onClick() }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                if (selected) {
                    Box(
                        modifier = Modifier.size(20.dp).clip(CircleShape).background(Color(0xFFA93123)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                    }
                }
            }
            Text(emoji, fontSize = 22.sp)
            Spacer(modifier = Modifier.height(6.dp))
            Text(label, fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = LectureColors.Ink, textAlign = TextAlign.Center)
            Text(hint, fontFamily = ReadexProFontFamily, fontSize = 10.5.sp, color = LectureColors.Muted, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun LectureRecordScreen(
    title: String,
    subject: String,
    mode: String,
    language: String = "عربي",
    place: String = "مدرج أو قاعة",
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
    var paused by remember { mutableStateOf(false) }
    val amplitudes = remember { mutableStateListOf<Float>() }
    val marks = remember { mutableStateListOf<Int>() }

    LaunchedEffect(isRecording, paused) {
        while (isRecording && !paused) {
            delay(1000)
            seconds += 1
        }
    }

    // موجة حقيقية من المايك: بنقرا أقصى سعة كل ١٠٠ مللي ونرسمها
    LaunchedEffect(isRecording, paused) {
        while (isRecording && !paused) {
            val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
            amplitudes.add((amp / 32767f).coerceIn(0f, 1f))
            if (amplitudes.size > 40) amplitudes.removeAt(0)
            delay(100)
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
            // التسجيل بيتحفظ على الجهاز الأول وبعدها التفريغ يبدأ في الخلفية.
            val id = "lec_" + System.currentTimeMillis()
            val target = LectureStore.audioFile(context, id)
            withContext(Dispatchers.IO) {
                runCatching { recorded.copyTo(target, overwrite = true) }
            }
            runCatching { recorded.delete() }
            busy = false
            if (!target.exists() || target.length() == 0L) {
                errorText = "التسجيل اتحفظ غلط. جرّب تاني."
                return@launch
            }
            val lecture = Lecture(
                id = id,
                title = title.ifBlank { "محاضرة" },
                subject = subject.ifBlank { "عام" },
                mode = mode,
                transcript = "",
                createdAtMillis = System.currentTimeMillis(),
                audioPath = target.absolutePath,
                marksMillis = marks.map { it.toLong() * 1000L }
            )
            LectureStore.save(context, lecture)
            LectureJobs.start(context, lecture, target)
            onSaved(lecture)
        }
    }

    var pendingStart by remember { mutableStateOf(false) }
    var micBlocked by remember { mutableStateOf(false) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            micBlocked = false
            pendingStart = true
        } else {
            micBlocked = true
        }
    }

    fun startRecording() {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
            return
        }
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
        if (!ok) errorText = "مش قادر أبدأ التسجيل. اتأكد من إذن المايك من إعدادات التطبيق."
    }

    LaunchedEffect(pendingStart) {
        if (pendingStart) {
            pendingStart = false
            startRecording()
        }
    }

    // جاي من شاشة الإعداد: الإذن اتأكد هناك والتسجيل يبدأ على طول
    LaunchedEffect(Unit) {
        if (!isRecording && !busy) startRecording()
    }

    fun togglePause() {
        val rec = recorder ?: return
        if (paused) {
            runCatching { rec.resume() }
            paused = false
        } else {
            runCatching { rec.pause() }
            paused = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LectureColors.Bg)
            .testTag("lecture_record")
    ) {
        LectureHeader(
            title = "سجل المحاضرة",
            subtitle = "جودة عالية، وبيكمل والشاشة مقفولة",
            onNavigateBack = onBack,
            testTag = "lecture_record_header",
            warm = true
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // كارت التسجيل العنّابي (زي المرجع)
            Surface(shape = RoundedCornerShape(22.dp), color = Color(0xFFB12D44), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(8.dp).background(Color(0xFFFFE4E6), CircleShape))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("بنسجل", color = Color.White, fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Surface(shape = RoundedCornerShape(12.dp), color = Color.White.copy(alpha = 0.18f)) {
                            Text(
                                "شغال مقفول 🔒",
                                color = Color.White,
                                fontFamily = ReadexProFontFamily,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(shape = RoundedCornerShape(12.dp), color = Color.White.copy(alpha = 0.18f)) {
                            Text(
                                place,
                                color = Color.White,
                                fontFamily = ReadexProFontFamily,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60),
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 44.sp,
                        color = Color.White,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        repeat(40) { index ->
                            val level = amplitudes.getOrNull(index) ?: 0f
                            val h = (6 + level * 44).dp
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(h)
                                    .background(Color.White.copy(alpha = if (level > 0.02f) 0.95f else 0.35f), RoundedCornerShape(2.dp))
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "🎙 بنقرب صوت الدكتور +10 ديسيبل",
                        color = Color.White.copy(alpha = 0.92f),
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
            }

            // صندوق الكلام
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color.White,
                modifier = Modifier.fillMaxWidth().weight(1f)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    Text(
                        "✍️ الكلام اللي اتقال",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = DofaatiColors.NavyInk,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.End
                    )
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (busy) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("بيتفّرغ دلوقتي…", fontFamily = ReadexProFontFamily, fontSize = 12.5.sp, color = DofaatiColors.SlateMuted)
                            } else if (errorText != null) {
                                Text(
                                    errorText ?: "",
                                    fontFamily = ReadexProFontFamily,
                                    fontSize = 12.5.sp,
                                    color = Color(0xFF991B1B),
                                    textAlign = TextAlign.Center
                                )
                            } else {
                                Text(
                                    "🎙 الكلام هيتكتب بعد ما تخلص — التسجيل شغال",
                                    fontFamily = ReadexProFontFamily,
                                    fontSize = 13.sp,
                                    color = DofaatiColors.SlateMuted,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }

            if (micBlocked) {
                Surface(shape = RoundedCornerShape(18.dp), color = Color(0xFFFDECEC), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), horizontalAlignment = Alignment.End) {
                        Text(
                            "إذن المايك مقفول، فمش قادر أسجل. افتح إعدادات التطبيق واسمح بالميكروفون.",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 12.5.sp,
                            color = Color(0xFF991B1B),
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color(0xFF991B1B),
                            modifier = Modifier.clickable {
                                runCatching {
                                    context.startActivity(
                                        android.content.Intent(
                                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            android.net.Uri.parse("package:" + context.packageName)
                                        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        ) {
                            Text(
                                "افتح الإعدادات",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // الشريط السفلي: مهم / ستوب / إيقاف (زي المرجع: إيقاف شمال، ستوب في النص، مهم يمين)
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable(enabled = isRecording) { marks.add(seconds) }
                        .testTag("lecture_record_mark")
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White,
                        shadowElevation = 1.dp,
                        modifier = Modifier.size(54.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "مهم",
                                tint = Color(0xFFF59E0B),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        if (marks.isEmpty()) "مهم" else "مهم (${marks.size})",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 11.sp,
                        color = DofaatiColors.SlateMuted
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable(enabled = !busy) { if (isRecording) stopAndTranscribe() else startRecording() }
                        .testTag("lecture_record_toggle")
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFFA93123),
                        shadowElevation = 6.dp,
                        modifier = Modifier.size(86.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isRecording) {
                                Box(modifier = Modifier.size(24.dp).background(Color.White, RoundedCornerShape(5.dp)))
                            } else {
                                Icon(Icons.Default.Mic, contentDescription = "ابدأ التسجيل", tint = Color.White, modifier = Modifier.size(34.dp))
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        if (isRecording) "ستوب" else "ابدأ التسجيل",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = DofaatiColors.SlateMuted
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable(enabled = isRecording && !busy) { togglePause() }
                        .testTag("lecture_record_pause")
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White,
                        shadowElevation = 1.dp,
                        modifier = Modifier.size(54.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (paused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                contentDescription = if (paused) "كمل" else "إيقاف مؤقت",
                                tint = DofaatiColors.NavyInk,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(if (paused) "كمل" else "إيقاف", fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = DofaatiColors.SlateMuted)
                }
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
        LectureHeader(title = lecture.title, onNavigateBack = onBack, testTag = "lecture_detail_header")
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
        LectureHeader(title = "قارن بين محاضرتين", onNavigateBack = onBack, testTag = "lecture_compare_header")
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
@Composable
private fun LectureWaveRow(values: FloatArray, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (values.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(color.copy(alpha = 0.3f)))
        } else {
            values.forEach { value ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height((6 + value * 44).dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(color)
                )
            }
        }
    }
}

@Composable
private fun NoiseIsolationScreen(
    lectures: List<Lecture>,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var strength by remember { mutableIntStateOf(1) }
    var fast by remember { mutableStateOf(false) }
    var pickedFile by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<LectureAudioTools.CleanResult?>(null) }
    var playingLabel by remember { mutableStateOf<String?>(null) }
    var player by remember { mutableStateOf<android.media.MediaPlayer?>(null) }

    fun stopPlayer() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        playingLabel = null
    }

    fun play(file: File, label: String) {
        if (playingLabel == label) {
            stopPlayer()
            return
        }
        stopPlayer()
        runCatching {
            val mp = android.media.MediaPlayer()
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener { stopPlayer() }
            mp.prepare()
            mp.start()
            player = mp
            playingLabel = label
        }.onFailure { errorText = "مش قادر أشغّل الملف ده." }
    }

    DisposableEffect(Unit) { onDispose { stopPlayer() } }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val copied = withContext(Dispatchers.IO) {
                    runCatching {
                        val target = File(context.cacheDir, "noise_in_" + System.currentTimeMillis() + ".m4a")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            target.outputStream().use { output -> input.copyTo(output) }
                        }
                        if (target.exists() && target.length() > 0) target else null
                    }.getOrNull()
                }
                if (copied == null) {
                    errorText = "مش قادر أقرا الملف ده."
                } else {
                    pickedFile = copied
                    result = null
                }
            }
        }
    }

    fun runCleaning() {
        val input = pickedFile ?: return
        busy = true
        progress = 0
        errorText = null
        result = null
        scope.launch {
            val out = withContext(Dispatchers.IO) {
                val dir = File(context.filesDir, "lectures/clean")
                LectureAudioTools.cleanNoise(input, dir, strength, fast) { pct ->
                    progress = pct
                }
            }
            busy = false
            if (out == null) {
                errorText = "التنقية مافيهاش نتيجة. الملف يمكن مش صوت مدعوم."
            } else {
                result = out
                progress = 100
            }
        }
    }

    val withAudio = lectures.filter { it.audioPath.isNotBlank() && File(it.audioPath).exists() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LectureColors.Bg)
            .testTag("lecture_noise")
    ) {
        LectureHeader(
            title = "عزل الضوضاء",
            subtitle = "نظّف التسجيل من الدوشة قبل ما تفرّغه",
            onNavigateBack = onBack,
            testTag = "lecture_noise_header",
            warm = true
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                LectureCardBox {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "اختار تسجيل المحاضرة",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = LectureColors.Ink,
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (withAudio.isEmpty()) {
                            Text(
                                "مفيش تسجيلات محفوظة على الجهاز لسه. سجّل محاضرة أو اختار ملف من موبايلك.",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 12.sp,
                                color = LectureColors.Muted,
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        withAudio.take(6).forEach { lecture ->
                            val file = File(lecture.audioPath)
                            val selected = pickedFile?.absolutePath == file.absolutePath
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) LectureColors.GreenSoft else LectureColors.Cream,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (selected) LectureColors.Green else LectureColors.Border
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        pickedFile = file
                                        result = null
                                    }
                                    .testTag("noise_pick_${lecture.id}")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    LectureIconSquare(Icons.Default.GraphicEq, LectureColors.BlueSoft, LectureColors.BlueIcon, size = 38.dp, iconSize = 18.dp)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                                        Text(
                                            lecture.title,
                                            fontFamily = ReadexProFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = LectureColors.Ink,
                                            textAlign = TextAlign.End
                                        )
                                        Text(
                                            "${file.length() / 1024} ك.ب",
                                            fontFamily = ReadexProFontFamily,
                                            fontSize = 11.sp,
                                            color = LectureColors.Muted,
                                            textAlign = TextAlign.End
                                        )
                                    }
                                }
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = LectureColors.PurpleSoft,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { filePicker.launch("audio/*") }
                                .testTag("noise_pick_file")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LectureIconSquare(Icons.Default.Upload, LectureColors.Purple, Color.White, size = 38.dp, iconSize = 18.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    "اختار ملف صوت من الموبايل",
                                    fontFamily = ReadexProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = LectureColors.Purple,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        pickedFile?.let { file ->
                            Text(
                                "المختار: ${file.name} — ${file.length() / 1024} ك.ب",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 11.5.sp,
                                color = LectureColors.Teal,
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
            item {
                LectureCardBox {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "قوة التنظيف",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = LectureColors.Ink,
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("خفيف" to 0, "متوازن" to 1, "قوي" to 2).forEach { (label, value) ->
                                LecturePill(
                                    text = label,
                                    selected = strength == value,
                                    onClick = { strength = value },
                                    testTag = "noise_strength_$label",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Text(
                            text = when (strength) {
                                0 -> "بيشيل الدوشة الخفيفة ويسيب الصوت طبيعي."
                                2 -> "بيشيل أكبر قدر من الدوشة، وممكن يبان الصوت أهدى."
                                else -> "توازن بين شيل الدوشة ووضوح الكلام."
                            },
                            fontFamily = ReadexProFontFamily,
                            fontSize = 11.5.sp,
                            color = LectureColors.Muted,
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            item {
                LectureCardBox {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text(
                                "أشغّلها بسرعة",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = LectureColors.Ink,
                                textAlign = TextAlign.End
                            )
                            Text(
                                "تمريرة واحدة بدل اتنين — أسرع، وبينظف أقل شوية",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 11.sp,
                                color = LectureColors.Muted,
                                textAlign = TextAlign.End
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Switch(
                            checked = fast,
                            onCheckedChange = { fast = it },
                            modifier = Modifier.testTag("noise_fast_toggle"),
                            colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFFE08A2E))
                        )
                    }
                }
            }
            if (busy) {
                item {
                    LectureCardBox {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "التنظيف شغال $progress٪",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = LectureColors.Ink,
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth()
                            )
                            LinearProgressIndicator(
                                progress = { progress / 100f },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                                color = LectureColors.Teal,
                                trackColor = LectureColors.MintDeep
                            )
                            Text(
                                "بيتنظف على الجهاز، من غير نت",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 11.5.sp,
                                color = LectureColors.Muted,
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
            result?.let { clean ->
                item {
                    LectureCardBox(testTag = "noise_result") {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "الصوت النظيف",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                color = LectureColors.Ink,
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                "المدة: ${formatDurationLtr((clean.durationMs / 1000L).toInt())} · الحجم: ${clean.beforeBytes / 1024} ك.ب ← ${clean.afterBytes / 1024} ك.ب",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 12.sp,
                                color = LectureColors.Muted,
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                "اتشال الضوضاء من ${clean.quietedPercent}٪ من التسجيل",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 12.sp,
                                color = LectureColors.Teal,
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text("قبل", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = LectureColors.Muted, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
                            LectureWaveRow(clean.beforeWave, Color(0xFFB9C6C3))
                            Text("بعد", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = LectureColors.Teal, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
                            LectureWaveRow(clean.afterWave, LectureColors.Teal)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = LectureColors.Cream,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, LectureColors.Border),
                                    modifier = Modifier.weight(1f).clickable {
                                        pickedFile?.let { play(it, "before") }
                                    }.testTag("noise_play_before")
                                ) {
                                    Text(
                                        if (playingLabel == "before") "وقّف" else "اسمع قبل",
                                        fontFamily = ReadexProFontFamily,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = LectureColors.Ink,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = LectureColors.GreenSoft,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, LectureColors.Green),
                                    modifier = Modifier.weight(1f).clickable {
                                        play(clean.file, "after")
                                    }.testTag("noise_play_after")
                                ) {
                                    Text(
                                        if (playingLabel == "after") "وقّف" else "اسمع بعد",
                                        fontFamily = ReadexProFontFamily,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = LectureColors.Green,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    LecturePrimaryButton(
                        text = "حفظ ومشاركة",
                        onClick = {
                            runCatching {
                                val uri = androidx.core.content.FileProvider.getUriForFile(
                                    context,
                                    context.packageName + ".fileprovider",
                                    clean.file
                                )
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "audio/wav"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(share, "مشاركة الملف النظيف"))
                            }.onFailure { errorText = "مش قادر أشارك الملف." }
                        },
                        testTag = "noise_share",
                        icon = Icons.Default.Save
                    )
                }
            }
            if (!busy && result == null) {
                item {
                    LecturePrimaryButton(
                        text = "نظّف الملف",
                        onClick = { if (pickedFile != null) runCleaning() },
                        enabled = pickedFile != null,
                        testTag = "noise_clean_button"
                    )
                }
            }
            errorText?.let { message ->
                item {
                    Surface(shape = RoundedCornerShape(18.dp), color = Color(0xFFFDECEC), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            message,
                            fontFamily = ReadexProFontFamily,
                            fontSize = 12.5.sp,
                            color = Color(0xFF991B1B),
                            textAlign = TextAlign.End,
                            modifier = Modifier.padding(14.dp).fillMaxWidth()
                        )
                    }
                }
            }
            item {
                LectureNoteCard(
                    "التنقية بتشتغل على الجهاز: بتشيل الدوشة الثابتة والترددات الواطية، وبتحافظ على الكلام. لو التسجيل فيه دوشة عالية جدًا، ارفع القوة لـ«قوي»."
                )
            }
        }
    }
}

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

    data class CleanResult(
        val file: File,
        val beforeBytes: Long,
        val afterBytes: Long,
        val durationMs: Long,
        val beforeWave: FloatArray,
        val afterWave: FloatArray,
        val quietedPercent: Int
    )

    private fun buckets(values: List<Float>, count: Int = 56): FloatArray {
        if (values.isEmpty()) return FloatArray(0)
        val out = FloatArray(count)
        val per = values.size.toFloat() / count
        for (i in 0 until count) {
            val from = (i * per).toInt().coerceIn(0, values.size - 1)
            val to = (((i + 1) * per).toInt()).coerceIn(from + 1, values.size)
            var sum = 0f
            for (j in from until to) sum += values[j]
            out[i] = sum / (to - from)
        }
        val max = out.maxOrNull() ?: 0f
        if (max > 0f) for (i in out.indices) out[i] = (out[i] / max).coerceIn(0f, 1f)
        return out
    }

    /**
     * تنقية صوت حقيقية على الجهاز:
     * فك ترميز → قياس مستوى كل إطار → تقدير أرضية الدوشة (الشريحة ٢٠٪) →
     * بوابة ضوضاء بمستوى القوة المختار + قطع الترددات الواطية (٨٠ هرتز) + تسوية الذروة → WAV.
     * المرور السريع بيعمل تمريرة واحدة بس بدل اتنين.
     */
    fun cleanNoise(
        input: File,
        outDir: File,
        strength: Int,
        fast: Boolean,
        onProgress: (Int) -> Unit = {}
    ): CleanResult? = runCatching {
        if (!outDir.exists()) outDir.mkdirs()
        val out = File(outDir, input.nameWithoutExtension + "_نظيف.wav")
        runCatching { out.delete() }
        val minGain = when (strength) { 0 -> 0.5f; 2 -> 0.12f; else -> 0.25f }
        val factor = when (strength) { 0 -> 1.5f; 2 -> 3.0f; else -> 2.1f }
        val frameSize = 1024

        var sampleRate = 44_100
        var channels = 1
        var peakBefore = 0f
        val pass1 = ArrayList<Float>(8192)

        if (!fast) {
            var sum = 0.0
            var n = 0
            decode(input) { chunk, format ->
                sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                val pcm = pcm16(chunk, format)
                var i = 0
                while (i + 1 < pcm.size) {
                    val v = (((pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)).toShort()).toInt()
                    val abs = if (v < 0) -v else v
                    if (abs > peakBefore) peakBefore = abs.toFloat()
                    sum += v.toDouble() * v
                    n++
                    i += 2
                    if (n == frameSize) {
                        pass1.add((kotlin.math.sqrt(sum / frameSize) / 32768.0).toFloat())
                        sum = 0.0
                        n = 0
                    }
                }
            } ?: throw IllegalStateException("مش قادر أقرا الصوت ده.")
            if (n > 0) pass1.add((kotlin.math.sqrt(sum / n) / 32768.0).toFloat())
            onProgress(45)
        } else {
            onProgress(10)
        }

        val floor = if (pass1.isNotEmpty()) {
            val sorted = pass1.sorted()
            sorted[((sorted.size - 1) * 0.2).toInt().coerceIn(0, sorted.size - 1)]
        } else 0.0f
        val makeup = if (peakBefore > 0f) (0.92f / (peakBefore / 32768f)).coerceIn(1f, 4f) else 1f
        val hpCoef = kotlin.math.exp(-2.0 * Math.PI * 80.0 / sampleRate).toFloat()

        val stream = java.io.BufferedOutputStream(out.outputStream())
        stream.write(ByteArray(44))
        var dataBytes = 0L
        val pre = ArrayList<Float>(8192)
        val post = ArrayList<Float>(8192)
        val frame = ShortArray(frameSize)
        var frameFill = 0
        var smoothGain = 1f
        var quieted = 0
        var frames = 0
        var prevX = 0f
        var prevY = 0f
        var fastFloor = if (fast) -1f else floor
        var fastSum = 0.0
        var fastFrames = 0

        fun flushFrame(count: Int) {
            if (count <= 0) return
            var sum = 0.0
            for (k in 0 until count) {
                val v = frame[k].toInt()
                sum += v.toDouble() * v
            }
            val rms = (kotlin.math.sqrt(sum / count) / 32768.0).toFloat()
            pre.add(rms)
            if (fast && fastFloor <= 0f) {
                fastSum += rms
                fastFrames++
                if (fastFrames >= 60) fastFloor = (fastSum / fastFrames).toFloat()
            }
            val floorNow = if (fastFloor > 0f) fastFloor else 0.008f
            val threshold = (floorNow * factor).coerceAtLeast(0.0015f)
            val target = if (rms < threshold) minGain else 1f
            val gain: Float
            if (fast) {
                gain = target
            } else {
                smoothGain = smoothGain * 0.6f + target * 0.4f
                gain = smoothGain
            }
            if (gain < 0.9f) quieted++
            frames++
            post.add(rms * gain)
            val bytes = ByteArray(count * 2)
            var j = 0
            for (k in 0 until count) {
                val x = frame[k].toInt() / 32768f
                val y = hpCoef * (prevY + x - prevX)
                prevX = x
                prevY = y
                val scaled = (y * gain * makeup * 32767f).toInt().coerceIn(-32768, 32767)
                bytes[j++] = (scaled and 0xFF).toByte()
                bytes[j++] = ((scaled shr 8) and 0xFF).toByte()
            }
            stream.write(bytes)
            dataBytes += bytes.size
        }

        decode(input) { chunk, format ->
            sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val pcm = pcm16(chunk, format)
            var i = 0
            while (i + 1 < pcm.size) {
                frame[frameFill++] = (((pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)).toShort())
                i += 2
                if (frameFill == frameSize) {
                    flushFrame(frameSize)
                    frameFill = 0
                }
            }
        } ?: throw IllegalStateException("مش قادر أقرا الصوت ده.")
        flushFrame(frameFill)
        stream.flush()
        stream.close()

        val raf = java.io.RandomAccessFile(out, "rw")
        raf.seek(0)
        raf.write(wavHeader(dataBytes, sampleRate, channels, 16))
        raf.close()
        if (!out.exists() || out.length() < 512L) throw IllegalStateException("التنقية مارجّعتش ملف سليم.")
        onProgress(100)
        val totalFrames = frames.coerceAtLeast(1)
        val beforeList = if (pass1.isNotEmpty()) pass1 else pre
        CleanResult(
            file = out,
            beforeBytes = input.length(),
            afterBytes = out.length(),
            durationMs = (pre.size.toLong() * frameSize * 1000L) / sampleRate.coerceAtLeast(1),
            beforeWave = buckets(beforeList),
            afterWave = buckets(post),
            quietedPercent = (quieted * 100) / totalFrames
        )
    }.getOrNull()

    /** تحويل حقيقي لـOpus: ترميز Opus على الجهاز + تغليف Ogg (أندرويد ١٠+) أو WebM. */
    fun toOpus(input: File, outDir: File, bitrate: Int = 32_000): Output? = runCatching {
        if (!outDir.exists()) outDir.mkdirs()
        val useOgg = android.os.Build.VERSION.SDK_INT >= 29
        val out = File(outDir, input.nameWithoutExtension + if (useOgg) ".opus" else ".webm")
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
            val encFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, sampleRate, channels).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 65536)
            }
            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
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
                        val fmt = if (useOgg) MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG
                        else MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
                        val mux = MediaMuxer(out.absolutePath, fmt)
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

        val enc = encoder ?: throw IllegalStateException("الجهاز مش بيدعم ترميز Opus.")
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
        if (!out.exists() || out.length() < 512L) throw IllegalStateException("التحويل مارجّعش ملف سليم.")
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
    COMPRESS("ضغط المحاضرات", "نفس المحاضرة بحجم أصغر بكتير"),
    CONVERT("حول لـ Opus", "نفس صيغة ريكوردات الواتس — ملف صغير وواضح")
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

    val mimeTypes = if (tool == LectureFileTool.CONVERT) arrayOf("audio/*", "video/*") else arrayOf("audio/*", "video/*")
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
                        LectureFileTool.CONVERT -> LectureAudioTools.toOpus(input, dir)
                    }
                }.getOrNull()
            }
            busy = false
            if (done == null) {
                result = if (tool == LectureFileTool.CONVERT) {
                    "مش قادر أحوّل الملف ده لـOpus على الجهاز. اتأكد إنه ملف صوت سليم (m4a/aac/wav/mp3)، وإن ترميز Opus متاح على الجهاز ده."
                } else {
                    "مش قادر أضغط الملف ده. اتأكد إنه ملف صوت أو فيديو سليم."
                }
            } else {
                output = done.file
                val percent = if (done.inputBytes > 0) (100 - (done.outputBytes * 100 / done.inputBytes)) else 0
                result = "تم: " + done.file.name + "\nقبل: " + (done.inputBytes / 1024) + " ك.ب · بعد: " + (done.outputBytes / 1024) + " ك.ب (−" + percent + "٪)"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .testTag("lecture_file_tool")
    ) {
        LectureHeader(
            title = tool.title,
            onNavigateBack = onBack,
            testTag = "lecture_file_tool_header",
            warm = true
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (tool == LectureFileTool.CONVERT) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(230.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFFE8F3EC))
                    ) {
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Surface(shape = RoundedCornerShape(18.dp), color = LectureColors.Green) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("Opus", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Color.White)
                                    Icon(Icons.Default.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = LectureColors.Green, modifier = Modifier.size(26.dp))
                            Surface(shape = RoundedCornerShape(18.dp), color = Color.White) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("MP3", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = LectureColors.Ink)
                                    Text("ملف", fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = LectureColors.Muted)
                                }
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    text = if (tool == LectureFileTool.CONVERT) "حول محاضرتك لـ Opus" else "اضغط محاضرتك",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    color = LectureColors.Ink,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                Text(
                    text = if (tool == LectureFileTool.CONVERT) {
                        "نفس صيغة ريكوردات الواتس — ابعت أي صوت أو فيديو من أي صيغة، ونحوله لك ملف صغير جدًا في الحجم وواضح في الصوت، تبعته لصحابك على الواتس براحتك."
                    } else {
                        "مساحة التليفون مليانة؟ ابعت أي ملف صوت أو فيديو — مهما كان حجمه، بنصغره لك مع الحفاظ على الجودة."
                    },
                    fontFamily = ReadexProFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = LectureColors.Muted,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (tool == LectureFileTool.CONVERT) {
                item {
                    LectureRowCard(
                        title = "حجم أصغر بكتير",
                        subtitle = "تسجيل ساعة ممكن ينزل لأقل من ١٥ ميجا",
                        icon = Icons.Default.Compress,
                        iconBg = Color(0xFFF6E7D2),
                        iconTint = Color(0xFFB4761F),
                        onClick = {},
                        testTag = "opus_info_size",
                        containerColor = Color.White
                    )
                }
                item {
                    LectureRowCard(
                        title = "كلام واضح",
                        subtitle = "الصيغة دي معمولة أصلًا للصوت البشري",
                        icon = Icons.Default.RecordVoiceOver,
                        iconBg = LectureColors.BlueSoft,
                        iconTint = LectureColors.BlueIcon,
                        onClick = {},
                        testTag = "opus_info_clear",
                        containerColor = Color.White
                    )
                }
                item {
                    LectureRowCard(
                        title = "تتبعت في أي مكان",
                        subtitle = "واتس وتيليجرام وأي تطبيق — زي الريكورد العادي",
                        icon = Icons.Default.Upload,
                        iconBg = Color(0xFFFBEFE2),
                        iconTint = Color(0xFFC2762A),
                        onClick = {},
                        testTag = "opus_info_share",
                        containerColor = Color.White
                    )
                }
            } else {
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LectureCardBox(modifier = Modifier.weight(1f), containerColor = Color(0xFFEDE9FE)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.Mic, contentDescription = null, tint = Color(0xFF6D5BD0), modifier = Modifier.size(30.dp))
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("تسجيل صوتي", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = LectureColors.Ink)
                                Text("MP3 / WAV / M4A", fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = LectureColors.Muted, textAlign = TextAlign.Center)
                                Text("الكلام يفضل واضح", fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = LectureColors.Muted, textAlign = TextAlign.Center)
                            }
                        }
                        LectureCardBox(modifier = Modifier.weight(1f), containerColor = Color(0xFFDBEAFE)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color(0xFF2563A8), modifier = Modifier.size(30.dp))
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("فيديو المحاضرة", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = LectureColors.Ink)
                                Text("MP4 / MKV / MOV", fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = LectureColors.Muted, textAlign = TextAlign.Center)
                                Text("بنصغره جامد", fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = LectureColors.Muted, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
            item {
                LecturePrimaryButton(
                    text = if (busy) "بشتغل…" else if (tool == LectureFileTool.CONVERT) "اختار صوت أو فيديو" else "اختار الملف",
                    onClick = { picker.launch(mimeTypes) },
                    enabled = !busy,
                    testTag = "lecture_file_tool_pick",
                    color = if (tool == LectureFileTool.CONVERT) LectureColors.Green else Color(0xFF1E5FBF),
                    icon = Icons.Default.Upload
                )
            }
            result?.let { text ->
                item {
                    Surface(shape = RoundedCornerShape(18.dp), color = LectureColors.GreenSoft, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text,
                            fontFamily = ReadexProFontFamily,
                            fontSize = 13.sp,
                            color = LectureColors.Ink,
                            textAlign = TextAlign.End,
                            modifier = Modifier.padding(14.dp).fillMaxWidth()
                        )
                    }
                }
            }
            output?.let { file ->
                item {
                    LecturePrimaryButton(
                        text = "افتح الملف",
                        onClick = { openFileExternally(context, file) },
                        testTag = "lecture_file_tool_open",
                        color = LectureColors.Teal
                    )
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


/**
 * رسالة التفريغ للمستخدم: من غير أي اسم مزوّد أو رابط أو نص إنجليزي خام.
 * التسجيل محفوظ على الجهاز دايمًا، فالرسالة بتطمّن وتقول يعمل إيه.
 */
private fun friendlyTranscribeError(raw: String?): String {
    val text = raw.orEmpty()
    val lower = text.lowercase()
    return when {
        lower.contains("quota") || lower.contains("rate limit") || lower.contains("exceeded") ||
            lower.contains("429") ->
            "حصة التفريغ اليومية خلصت. التسجيل محفوظ على جهازك — تقدر تفرغه تاني بعد شوية أو بكرة."
        lower.contains("permission") || lower.contains("unauthorized") || lower.contains("api key") ||
            lower.contains("403") ->
            "محرك التفريغ مش متاح دلوقتي. التسجيل محفوظ، جرّب تفرغه تاني بعد شوية."
        lower.contains("network") || lower.contains("timeout") || lower.contains("unable to resolve") ||
            lower.contains("connect") ->
            "النت فصل. التسجيل محفوظ على جهازك — جرّب تفرغه لما النت يرجع."
        text.isBlank() || text.any { it in 'a'..'z' || it in 'A'..'Z' } || text.contains("http") ->
            "التفريغ ماحصلش دلوقتي. التسجيل محفوظ على جهازك وتقدر تفرغه تاني من المحاضرة."
        else -> text
    }
}

object LectureJobs {
    data class State(
        val lectureId: String,
        val title: String,
        val fileName: String,
        val startedAt: Long = System.currentTimeMillis(),
        val running: Boolean = true,
        val error: String? = null,
        val transcript: String = ""
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state
    private var job: Job? = null

    fun start(context: Context, lecture: Lecture, file: File) {
        cancel()
        _state.value = State(lecture.id, lecture.title, file.name)
        job = scope.launch {
            val bytes = runCatching { file.readBytes() }.getOrDefault(ByteArray(0))
            if (bytes.isEmpty()) {
                _state.value = _state.value?.copy(running = false, error = "ملف التسجيل فاضي.")
                return@launch
            }
            val mime = if (file.extension.equals("wav", true)) "audio/wav" else "audio/mp4"
            LectureAi(context).transcribe(
                bytes = bytes,
                mimeType = mime,
                mode = lecture.mode,
                title = lecture.title,
                subject = lecture.subject,
                language = "عربي"
            ).onSuccess { text ->
                LectureStore.save(context, lecture.copy(transcript = text))
                _state.value = _state.value?.copy(running = false, transcript = text)
            }.onFailure { err ->
                _state.value = _state.value?.copy(
                    running = false,
                    error = friendlyTranscribeError(err.message)
                )
            }
        }
    }

    fun cancel() {
        runCatching { job?.cancel() }
        job = null
        val current = _state.value
        if (current != null && current.running) {
            _state.value = current.copy(
                running = false,
                error = "التفريغ اتوقف. التسجيل محفوظ وتقدر تفرغه بعدين من المحاضرة."
            )
        }
    }
}

@Composable
fun LectureTranscribingScreen(
    lectureId: String,
    onBack: () -> Unit,
    onFinished: (Lecture) -> Unit
) {
    val context = LocalContext.current
    val lecture = remember(lectureId) { LectureStore.get(context, lectureId) }
    val jobState by LectureJobs.state.collectAsStateWithLifecycle()
    var elapsed by remember { mutableIntStateOf(0) }

    val active = jobState?.takeIf { it.lectureId == lectureId }
    val running = active?.running ?: false

    LaunchedEffect(running) {
        while (running) {
            delay(1000)
            elapsed += 1
        }
    }

    LaunchedEffect(active?.running, active?.transcript) {
        val done = active != null && !active.running && active.transcript.isNotBlank()
        if (done && lecture != null) {
            onFinished(lecture.copy(transcript = active.transcript))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LectureColors.Bg)
            .testTag("lecture_transcribing")
    ) {
        LectureCompactHeader(
            title = "فرع المحاضرة",
            subtitle = null,
            onBack = onBack,
            testTag = "lecture_transcribing_header"
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(shape = RoundedCornerShape(22.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "الجزء ١ من ١",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = LectureColors.Ink
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            lecture?.title?.takeIf { it.isNotBlank() } ?: active?.fileName ?: "",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 11.sp,
                            color = LectureColors.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 190.dp)
                        )
                    }
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(50)),
                        color = Color(0xFF3C5EA6),
                        trackColor = Color(0xFFE3E7F1)
                    )
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            lectureClock(elapsed * 1000),
                            fontFamily = ReadexProFontFamily,
                            fontSize = 11.sp,
                            color = LectureColors.Muted
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            if (running) "بيتفّرغ دلوقتي…" else "اتوقف",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 11.5.sp,
                            color = if (running) Color(0xFF3C5EA6) else LectureColors.Muted
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(shape = RoundedCornerShape(50), color = Color(0xFFE7EDF9)) {
                    Text(
                        "تكتب الكلام",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = Color(0xFF3C5EA6),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
            Text(
                "الجزء ١ من ١ — جاري التفريغ… المدة على حسب طول المحاضرة",
                fontFamily = ReadexProFontFamily,
                fontSize = 12.5.sp,
                color = LectureColors.Ink,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "التفريغ بيكمل لو خرجت من الشاشة. الصوت محفوظ على جهازك مهما حصل، فلو التفريغ فشل تقدر تفرغه تاني من المحاضرة.",
                fontFamily = ReadexProFontFamily,
                fontSize = 11.5.sp,
                color = LectureColors.Muted,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
            active?.error?.let { message ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFFDECEC),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        message,
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = Color(0xFF991B1B),
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .padding(14.dp)
                            .fillMaxWidth()
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White,
                    border = BorderStroke(1.dp, Color(0xFFE0B4B0)),
                    modifier = Modifier
                        .clickable { LectureJobs.cancel() }
                        .testTag("lecture_transcribing_stop")
                ) {
                    Text(
                        "إيقاف",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = Color(0xFFA93123),
                        modifier = Modifier.padding(horizontal = 34.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LectureEnvSheet(
    percent: Int,
    micOk: Boolean,
    engineOk: Boolean,
    spaceOk: Boolean,
    onMic: () -> Unit,
    onClose: () -> Unit
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
                    .clickable { onClose() }
            )
            Surface(
                shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                color = Color.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lecture_env_sheet")
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(LectureColors.GreenSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Bolt, contentDescription = null, tint = LectureColors.Green, modifier = Modifier.size(30.dp))
                    }
                    Text(
                        "قم بإعداد بيئة التفريغ",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = LectureColors.Ink,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        "التفريغ في النسخة دي بيشتغل بالإنترنت وبيستهلك من حصة المحرك اليومية، فبنشوف الأول كل حاجة جاهزة قبل ما تسجل.",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = LectureColors.Muted,
                        textAlign = TextAlign.Center
                    )
                    LinearProgressIndicator(
                        progress = { percent / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(50)),
                        color = LectureColors.Green,
                        trackColor = Color(0xFFE3E7F1)
                    )
                    Text(
                        "جاري إعداد بيئة التفريغ… $percent٪",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = LectureColors.Muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    listOf(
                        Triple("إذن المايك", micOk, "الميكروفون"),
                        Triple("محرك التفريغ متصل", engineOk, "المحرك"),
                        Triple("مساحة على الجهاز", spaceOk, "المساحة")
                    ).forEach { (label, ok, _) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text(
                                label,
                                fontFamily = ReadexProFontFamily,
                                fontSize = 13.sp,
                                color = LectureColors.Ink
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(if (ok) LectureColors.Green else Color(0xFFF0E4E2)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (ok) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    tint = if (ok) Color.White else Color(0xFFA93123),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                    if (!micOk) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = LectureColors.Green,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onMic() }
                                .testTag("lecture_env_mic")
                        ) {
                            Text(
                                "فعّل المايك",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 12.dp).fillMaxWidth()
                            )
                        }
                    }
                    Text(
                        "تمام",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = LectureColors.Muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onClose() }
                            .padding(vertical = 8.dp)
                            .testTag("lecture_env_close")
                    )
                }
            }
        }
    }
}
