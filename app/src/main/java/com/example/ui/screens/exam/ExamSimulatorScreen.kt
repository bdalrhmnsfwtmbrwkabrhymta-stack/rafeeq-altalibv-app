package com.example.ui.screens.exam

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.MainViewModel
import com.example.ui.theme.AlexandriaFontFamily
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.hawas.study.dofaati.data.CloudErrorMessages

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamSimulatorScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val userSettings by viewModel.userSettings.collectAsStateWithLifecycle()

    val engine = remember { ExamSimulatorEngine() }

    // Initial stage mirrors user's profile stage if stored, otherwise Secondary
    val initialStage = remember(userSettings.educationalStage) {
        ExamEducationStage.fromStoredStage(userSettings.educationalStage)
    }

    var phase by remember { mutableStateOf(ExamSimulatorPhase.SETUP) }
    var sourceMode by remember { mutableStateOf(ExamSourceMode.PDF_SOURCE) }
    var selectedStage by remember { mutableStateOf(initialStage) }
    var selectedGrade by remember { mutableStateOf(initialStage.gradesAr.last()) }
    var selectedSubject by remember { mutableStateOf("") }
    var customSubjectInput by remember { mutableStateOf("") }
    var topicsInput by remember { mutableStateOf("") }

    var selectedQuestionTypes by remember {
        mutableStateOf(
            setOf(
                ExamQuestionType.MCQ,
                ExamQuestionType.TRUE_FALSE,
                ExamQuestionType.SHORT_ANSWER,
                ExamQuestionType.ESSAY_PROBLEM
            )
        )
    }
    var paperLength by remember { mutableStateOf(ExamPaperLength.STANDARD) }

    // PDF attachment state
    var pdfAttachment by remember { mutableStateOf<ExamPdfAttachment?>(null) }
    var isReadingPdf by remember { mutableStateOf(false) }

    // Error & active generation job
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var generationJob by remember { mutableStateOf<Job?>(null) }

    // Generated paper + interactive paper state (clean, empty until user creates an exam)
    var currentPaper by remember { mutableStateOf<GeneratedExamPaper?>(null) }
    var activePaperTab by remember { mutableStateOf(ExamPaperTab.EXAM_SHEET) }
    var selectedMcqAnswers by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var selectedTfAnswers by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var writtenAnswers by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    val effectiveSubject = customSubjectInput.trim().ifBlank { selectedSubject.trim() }

    // Zero-permission Android Storage Access Framework PDF picker
    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            errorMessage = null
            isReadingPdf = true
            scope.launch {
                val readResult = ExamPdfReader.readPdf(context, uri)
                isReadingPdf = false
                readResult.onSuccess { attachment ->
                    pdfAttachment = attachment
                }.onFailure { err ->
                    pdfAttachment = null
                    errorMessage = CloudErrorMessages.forThrowableOr(err, "تعذر قراءة ملف الـ PDF المختار.")
                }
            }
        }
    }

    fun startExamGeneration() {
        errorMessage = null
        if (effectiveSubject.isBlank()) {
            errorMessage = "اختر المادة الدراسية أو اكتب اسمها أولًا."
            return
        }
        if (sourceMode == ExamSourceMode.PDF_SOURCE && pdfAttachment == null) {
            errorMessage = "ارفع ملف PDF للمادة أو الفصل أولًا لبناء الامتحان منه."
            return
        }
        if (sourceMode == ExamSourceMode.TOPICS_INPUT && topicsInput.trim().isBlank()) {
            errorMessage = "اكتب المواضيع أو الدروس التي تريد الامتحان فيها."
            return
        }

        val orderedTypes = ExamQuestionType.entries.filter { it in selectedQuestionTypes }
            .ifEmpty { ExamQuestionType.entries.toList() }

        generationJob?.cancel()
        phase = ExamSimulatorPhase.GENERATING
        generationJob = scope.launch {
            val result = engine.generateExamPaper(
                sourceMode = sourceMode,
                stage = selectedStage,
                gradeLabel = selectedGrade,
                subject = effectiveSubject,
                topicsInput = topicsInput,
                pdfAttachment = pdfAttachment,
                selectedQuestionTypes = orderedTypes,
                paperLength = paperLength
            )
            result.fold(
                onSuccess = { paper ->
                    currentPaper = paper
                    activePaperTab = ExamPaperTab.EXAM_SHEET
                    selectedMcqAnswers = emptyMap()
                    selectedTfAnswers = emptyMap()
                    writtenAnswers = emptyMap()
                    phase = ExamSimulatorPhase.PAPER
                },
                onFailure = { err ->
                    errorMessage = CloudErrorMessages.forThrowableOr(
                        err,
                        "تعذر إنشاء ورقة الامتحان الآن. تأكد من الاتصال بالإنترنت وحاول مرة أخرى."
                    )
                    phase = ExamSimulatorPhase.SETUP
                }
            )
        }
    }

    BackHandler {
        when (phase) {
            ExamSimulatorPhase.SETUP -> onNavigateBack()
            ExamSimulatorPhase.GENERATING -> {
                generationJob?.cancel()
                phase = ExamSimulatorPhase.SETUP
            }
            ExamSimulatorPhase.PAPER -> {
                if (activePaperTab == ExamPaperTab.MARK_SCHEME) {
                    activePaperTab = ExamPaperTab.EXAM_SHEET
                } else {
                    phase = ExamSimulatorPhase.SETUP
                }
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Column {
                        Text(
                            text = "الاختبار",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = when (phase) {
                                ExamSimulatorPhase.SETUP -> "صانع أوراق الامتحانات الحقيقية"
                                ExamSimulatorPhase.GENERATING -> "جارٍ إعداد الورقة ونموذج الإجابة..."
                                ExamSimulatorPhase.PAPER -> currentPaper?.let {
                                    "${it.subject} • ${it.gradeLabel}"
                                } ?: "ورقة الامتحان"
                            },
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            when (phase) {
                                ExamSimulatorPhase.SETUP -> onNavigateBack()
                                ExamSimulatorPhase.GENERATING -> {
                                    generationJob?.cancel()
                                    phase = ExamSimulatorPhase.SETUP
                                }
                                ExamSimulatorPhase.PAPER -> phase = ExamSimulatorPhase.SETUP
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("exam_sim_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                },
                actions = {
                    if (phase == ExamSimulatorPhase.PAPER) {
                        TextButton(
                            onClick = { phase = ExamSimulatorPhase.SETUP },
                            modifier = Modifier.testTag("exam_top_new_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "امتحان جديد",
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    } else if (phase == ExamSimulatorPhase.SETUP && currentPaper != null) {
                        TextButton(
                            onClick = { phase = ExamSimulatorPhase.PAPER },
                            modifier = Modifier.testTag("exam_reopen_last_paper_btn")
                        ) {
                            Text(
                                text = "الورقة الحالية",
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when (phase) {
                ExamSimulatorPhase.SETUP -> ExamBuilderSetupView(
                    sourceMode = sourceMode,
                    onSelectSourceMode = {
                        sourceMode = it
                        errorMessage = null
                    },
                    selectedStage = selectedStage,
                    onSelectStage = { newStage ->
                        selectedStage = newStage
                        selectedGrade = newStage.gradesAr.last()
                        if (selectedSubject !in newStage.subjectsAr) {
                            selectedSubject = ""
                        }
                    },
                    selectedGrade = selectedGrade,
                    onSelectGrade = { selectedGrade = it },
                    selectedSubject = selectedSubject,
                    onSelectSubject = {
                        selectedSubject = it
                        customSubjectInput = ""
                    },
                    customSubjectInput = customSubjectInput,
                    onCustomSubjectChange = {
                        customSubjectInput = it
                        if (it.isNotBlank()) selectedSubject = ""
                    },
                    topicsInput = topicsInput,
                    onTopicsInputChange = { topicsInput = it },
                    pdfAttachment = pdfAttachment,
                    isReadingPdf = isReadingPdf,
                    onPickPdf = {
                        pdfPickerLauncher.launch(arrayOf("application/pdf"))
                    },
                    onRemovePdf = { pdfAttachment = null },
                    selectedQuestionTypes = selectedQuestionTypes,
                    onToggleQuestionType = { qType ->
                        selectedQuestionTypes = if (qType in selectedQuestionTypes && selectedQuestionTypes.size > 1) {
                            selectedQuestionTypes - qType
                        } else {
                            selectedQuestionTypes + qType
                        }
                    },
                    paperLength = paperLength,
                    onSelectPaperLength = { paperLength = it },
                    errorMessage = errorMessage,
                    canGenerate = !isReadingPdf &&
                        effectiveSubject.isNotBlank() &&
                        ((sourceMode == ExamSourceMode.PDF_SOURCE && pdfAttachment != null) ||
                            (sourceMode == ExamSourceMode.TOPICS_INPUT && topicsInput.isNotBlank())),
                    onGenerateExam = { startExamGeneration() }
                )

                ExamSimulatorPhase.GENERATING -> ExamGeneratingStateView(
                    subject = effectiveSubject,
                    gradeLabel = selectedGrade,
                    sourceMode = sourceMode,
                    pdfFileName = pdfAttachment?.fileName,
                    onCancel = {
                        generationJob?.cancel()
                        phase = ExamSimulatorPhase.SETUP
                    }
                )

                ExamSimulatorPhase.PAPER -> currentPaper?.let { paper ->
                    ExamPaperHostView(
                        paper = paper,
                        activeTab = activePaperTab,
                        onSelectTab = { activePaperTab = it },
                        selectedMcqAnswers = selectedMcqAnswers,
                        onSelectMcqAnswer = { id, idx -> selectedMcqAnswers = selectedMcqAnswers + (id to idx) },
                        selectedTfAnswers = selectedTfAnswers,
                        onSelectTfAnswer = { id, value -> selectedTfAnswers = selectedTfAnswers + (id to value) },
                        writtenAnswers = writtenAnswers,
                        onWrittenAnswerChange = { id, txt -> writtenAnswers = writtenAnswers + (id to txt) },
                        onCreateNewExam = { phase = ExamSimulatorPhase.SETUP }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExamBuilderSetupView(
    sourceMode: ExamSourceMode,
    onSelectSourceMode: (ExamSourceMode) -> Unit,
    selectedStage: ExamEducationStage,
    onSelectStage: (ExamEducationStage) -> Unit,
    selectedGrade: String,
    onSelectGrade: (String) -> Unit,
    selectedSubject: String,
    onSelectSubject: (String) -> Unit,
    customSubjectInput: String,
    onCustomSubjectChange: (String) -> Unit,
    topicsInput: String,
    onTopicsInputChange: (String) -> Unit,
    pdfAttachment: ExamPdfAttachment?,
    isReadingPdf: Boolean,
    onPickPdf: () -> Unit,
    onRemovePdf: () -> Unit,
    selectedQuestionTypes: Set<ExamQuestionType>,
    onToggleQuestionType: (ExamQuestionType) -> Unit,
    paperLength: ExamPaperLength,
    onSelectPaperLength: (ExamPaperLength) -> Unit,
    errorMessage: String?,
    canGenerate: Boolean,
    onGenerateExam: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Clean Empty State Hero (Zero sample exams or pre-filled data)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Assignment,
                        contentDescription = "ورقة امتحان",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "لسه مفيش ورقة امتحان",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "ارفع ملف PDF لدرس أو فصل أو اكتب المواضيع، وهيطلعلك امتحان حقيقي متقسّم بالنوع مع نموذج إجابة ومخطط درجات.",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Explicit Arabic Error Banner with Retry button
        if (!errorMessage.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("exam_error_banner")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = "خطأ",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = errorMessage,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.5.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (canGenerate) {
                        OutlinedButton(
                            onClick = onGenerateExam,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "إعادة المحاولة",
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }

        // 1. Source Mode Selector: PDF vs Topics
        SectionLabel(number = "1", title = "مصدر الامتحان")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ExamSourceMode.entries.forEach { mode ->
                val isSelected = sourceMode == mode
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.4.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .clickable { onSelectSourceMode(mode) }
                        .testTag("exam_source_mode_${mode.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (mode == ExamSourceMode.PDF_SOURCE) Icons.Default.PictureAsPdf else Icons.Default.EditNote,
                            contentDescription = mode.labelAr,
                            tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = mode.labelAr,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        Text(
            text = sourceMode.subtitleAr,
            fontFamily = AlexandriaFontFamily,
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Source Mode Content
        if (sourceMode == ExamSourceMode.PDF_SOURCE) {
            PdfSourcePickerCard(
                attachment = pdfAttachment,
                isReading = isReadingPdf,
                onPickPdf = onPickPdf,
                onRemovePdf = onRemovePdf
            )
        } else {
            OutlinedTextField(
                value = topicsInput,
                onValueChange = onTopicsInputChange,
                label = { Text("المواضيع أو الدروس المطلوبة", fontFamily = AlexandriaFontFamily, fontSize = 13.sp) },
                placeholder = {
                    Text(
                        text = "اكتب اسم الوحدة أو الدروس بالتحديد...",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 12.5.sp
                    )
                },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("exam_topics_input")
            )
        }

        // 2. Education Stage & Grade Selector
        SectionLabel(number = "2", title = "المرحلة والصف الدراسي")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExamEducationStage.entries.forEach { stage ->
                val isSelected = selectedStage == stage
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.4.dp,
                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable { onSelectStage(stage) }
                        .testTag("exam_stage_${stage.id}")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                        Text(
                            text = stage.labelAr,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            selectedStage.gradesAr.forEach { grade ->
                FilterChip(
                    selected = selectedGrade == grade,
                    onClick = { onSelectGrade(grade) },
                    label = {
                        Text(
                            text = grade,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = if (selectedGrade == grade) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.sp
                        )
                    },
                    modifier = Modifier.heightIn(min = 42.dp)
                )
            }
        }

        // 3. Subject Picker + Custom Subject Field
        SectionLabel(number = "3", title = "المادة الدراسية")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            selectedStage.subjectsAr.forEach { subj ->
                val isPicked = selectedSubject == subj && customSubjectInput.isBlank()
                FilterChip(
                    selected = isPicked,
                    onClick = { onSelectSubject(subj) },
                    label = {
                        Text(
                            text = subj,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.5.sp
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .testTag("exam_subject_$subj")
                )
            }
        }

        OutlinedTextField(
            value = customSubjectInput,
            onValueChange = onCustomSubjectChange,
            singleLine = true,
            label = { Text("أو اكتب اسم مادة أخرى", fontFamily = AlexandriaFontFamily, fontSize = 12.5.sp) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("exam_custom_subject_input")
        )

        // 4. Question Types & Paper Size
        SectionLabel(number = "4", title = "أنواع الأسئلة وحجم الورقة")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExamQuestionType.entries.forEach { qType ->
                val active = qType in selectedQuestionTypes
                FilterChip(
                    selected = active,
                    onClick = { onToggleQuestionType(qType) },
                    leadingIcon = if (active) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = {
                        Text(
                            text = qType.labelAr,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.sp
                        )
                    },
                    modifier = Modifier.heightIn(min = 42.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExamPaperLength.entries.forEach { length ->
                val isSelected = paperLength == length
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.2.dp,
                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable { onSelectPaperLength(length) }
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = length.labelAr,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${length.durationHintMinutes} دقيقة",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Primary CTA
        Button(
            onClick = onGenerateExam,
            enabled = canGenerate,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .testTag("start_ai_exam_btn")
        ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "إنشاء ورقة الامتحان ونموذج الإجابة",
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp
            )
        }

        Spacer(modifier = Modifier.height(28.dp))
    }
}

@Composable
private fun PdfSourcePickerCard(
    attachment: ExamPdfAttachment?,
    isReading: Boolean,
    onPickPdf: () -> Unit,
    onRemovePdf: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.4.dp,
            color = if (attachment != null) Color(0xFF047857) else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        when {
            isReading -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.6.dp)
                    Text(
                        text = "جارٍ قراءة ملف الـ PDF واستخراج محتواه محليًا...",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            attachment == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPickPdf() }
                        .padding(horizontal = 16.dp, vertical = 20.dp)
                        .testTag("exam_pick_pdf_btn"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.UploadFile,
                            contentDescription = "رفع ملف PDF",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Text(
                        text = "اضغط لاختيار ملف PDF (درس، فصل، أو امتحان سابق)",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "يستخرج التطبيق النص محليًا على جهازك، وإذا كان الملف مصوّرًا يقرؤه عبر Gemini مباشرة — بدون أي معلومة من خارج الملف.",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 11.5.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            else -> {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFECFDF5)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Description,
                                contentDescription = "ملف PDF",
                                tint = Color(0xFF047857),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = attachment.fileName,
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = attachment.extractionSummaryAr,
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 11.5.sp,
                                color = Color(0xFF047857)
                            )
                        }
                        IconButton(
                            onClick = onRemovePdf,
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("exam_remove_pdf_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "إزالة الملف",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onPickPdf,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 42.dp)
                    ) {
                        Text(
                            text = "تغيير ملف الـ PDF",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(number: String, title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onPrimary
            )
        }
        Text(
            text = title,
            fontFamily = AlexandriaFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 14.5.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ExamGeneratingStateView(
    subject: String,
    gradeLabel: String,
    sourceMode: ExamSourceMode,
    pdfFileName: String?,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(modifier = Modifier.size(56.dp), strokeWidth = 4.5.dp)
        Spacer(modifier = Modifier.height(22.dp))
        Text(
            text = "جارٍ صياغة ورقة امتحان $subject...",
            fontFamily = AlexandriaFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (sourceMode == ExamSourceMode.PDF_SOURCE && !pdfFileName.isNullOrBlank()) {
                "$gradeLabel • الالتزام الكامل بمحتوى ملف: $pdfFileName وإعداد نموذج الإجابة ومخطط الدرجات."
            } else {
                "$gradeLabel • تقسيم الأسئلة بالنوع وضبط الدرجات ونموذج الإجابة بدقة."
            },
            fontFamily = AlexandriaFontFamily,
            fontSize = 12.5.sp,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(22.dp))
        OutlinedButton(
            onClick = onCancel,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.heightIn(min = 44.dp)
        ) {
            Text(
                text = "إلغاء",
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp
            )
        }
    }
}
