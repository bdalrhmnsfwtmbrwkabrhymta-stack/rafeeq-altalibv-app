package com.hawas.study.dofaati.ui.screens

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Biotech
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import android.graphics.Bitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.AutoSizeText
import com.example.ui.theme.ReadexProFontFamily
import com.hawas.study.dofaati.DofaatiViewModel
import com.hawas.study.dofaati.JoinByCodeResult
import com.hawas.study.dofaati.models.DofaatiBatch
import com.hawas.study.dofaati.models.DofaatiRoute
import com.hawas.study.dofaati.models.DofaatiScheduleEvent
import com.hawas.study.dofaati.models.DofaatiSubject
import com.hawas.study.dofaati.ui.theme.DofaatiAdaptiveScreenContainer
import com.hawas.study.dofaati.ui.theme.DofaatiAmiriTitleText
import com.hawas.study.dofaati.ui.theme.DofaatiCard
import com.hawas.study.dofaati.ui.theme.DofaatiColors
import com.hawas.study.dofaati.ui.theme.DofaatiLtrText
import kotlinx.coroutines.delay

@Composable
fun DofaatiNavigation(
    onNavigateBackToApp: () -> Unit,
    onFullScreenChanged: (Boolean) -> Unit = {},
    initialPushBatchId: String? = null,
    initialPushMessageId: String? = null,
    onPushBatchConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val viewModel: DofaatiViewModel = viewModel(
        factory = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(
            context.applicationContext as Application
        )
    )
    val backStack by viewModel.backStack.collectAsStateWithLifecycle()
    val currentRoute = backStack.lastOrNull() ?: DofaatiRoute.HUB
    val statusBanner by viewModel.statusBannerMessage.collectAsStateWithLifecycle()

    LaunchedEffect(initialPushBatchId, initialPushMessageId) {
        if (!initialPushBatchId.isNullOrBlank()) {
            viewModel.openBatchChatFromPush(initialPushBatchId, initialPushMessageId)
            onPushBatchConsumed()
        }
    }

    LaunchedEffect(currentRoute) {
        onFullScreenChanged(currentRoute.isFullScreen)
    }
    DisposableEffect(Unit) {
        onDispose { onFullScreenChanged(false) }
    }

    BackHandler(enabled = backStack.size > 1) {
        viewModel.navigateBack()
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(modifier = Modifier.fillMaxSize().background(DofaatiColors.Background)) {
            when (currentRoute) {
                DofaatiRoute.HUB -> DofaatiHubScreen(
                    viewModel = viewModel,
                    onNavigateBackToApp = onNavigateBackToApp
                )
                DofaatiRoute.CREATE_BATCH -> CreateBatchScreen(viewModel = viewModel)
                DofaatiRoute.CHAT_AND_ADMIN -> BatchChatAndAdminContainerScreen(viewModel = viewModel)
                DofaatiRoute.SUBJECT_DETAILS -> SubjectResourcesScreen(viewModel = viewModel)
                DofaatiRoute.AUDIO_TRANSCRIPT -> AudioTranscriptSummaryScreen(viewModel = viewModel)
                DofaatiRoute.LECTURES -> LecturesSectionScreen(
                    onBack = { viewModel.navigateBack() }
                )
                DofaatiRoute.MIND_MAP_FLASHCARDS -> MindMapAndFlashcardsScreen(viewModel = viewModel)
                DofaatiRoute.BULK_AI_GENERATOR -> BulkAiQuestionGeneratorScreen(viewModel = viewModel)
                DofaatiRoute.QUESTION_BANK -> ComprehensiveQuestionBankScreen(viewModel = viewModel)
                DofaatiRoute.ADMIN_EXAM_CREATOR -> BatchAdminExamCreatorScreen(viewModel = viewModel)
                DofaatiRoute.LIVE_CHALLENGE -> LiveQuizChallengeScreen(viewModel = viewModel)
                DofaatiRoute.LEADERBOARD_RESULTS -> QuizLeaderboardResultsScreen(viewModel = viewModel)
                DofaatiRoute.SCHEDULE_COUNTDOWN -> BatchScheduleCountdownScreen(viewModel = viewModel)
            }

            if (statusBanner != null) {
                LaunchedEffect(statusBanner) {
                    kotlinx.coroutines.delay(3200)
                    viewModel.clearStatusBanner()
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 12.dp, start = 16.dp, end = 16.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { viewModel.clearStatusBanner() },
                    shape = RoundedCornerShape(20.dp),
                    color = DofaatiColors.NavyInk,
                    shadowElevation = 6.dp
                ) {
                    Text(
                        text = statusBanner ?: "",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.5.sp,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

private enum class HubBottomTab(val label: String) {
    SUBJECTS("المواد"),
    SCHEDULE("المواعيد"),
    UPDATES("المستجدات"),
    EXAMS("امتحانات")
}

/** بتعرض الكود «1234 5678» من غير ما تغيّر النص اللي الحالة شايفاه. */
private val BatchCodeVisual = androidx.compose.ui.text.input.VisualTransformation { text ->
    val digits = text.text
    if (digits.length <= 4) {
        androidx.compose.ui.text.input.TransformedText(text, androidx.compose.ui.text.input.OffsetMapping.Identity)
    } else {
        val shown = digits.substring(0, 4) + " " + digits.substring(4)
        val mapping = object : androidx.compose.ui.text.input.OffsetMapping {
            override fun originalToTransformed(offset: Int) = if (offset <= 4) offset else offset + 1
            override fun transformedToOriginal(offset: Int) = if (offset <= 4) offset else offset - 1
        }
        androidx.compose.ui.text.input.TransformedText(
            androidx.compose.ui.text.AnnotatedString(shown),
            mapping
        )
    }
}

@Composable
fun DofaatiHubScreen(
    viewModel: DofaatiViewModel,
    onNavigateBackToApp: () -> Unit
) {
    val batches by viewModel.batches.collectAsStateWithLifecycle()
    val activeBatchId by viewModel.activeBatchId.collectAsStateWithLifecycle()
    val isBatchOwner by viewModel.isBatchOwner.collectAsStateWithLifecycle()
    val activeBatch = remember(batches, activeBatchId) {
        batches.firstOrNull { it.id == activeBatchId } ?: batches.firstOrNull()
    }
    val questionBank by viewModel.questionBankItems.collectAsStateWithLifecycle()
    val scheduleEvents by viewModel.scheduleEvents.collectAsStateWithLifecycle()
    val joinRequests by viewModel.joinRequests.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf(HubBottomTab.SUBJECTS) }
    var showJoinCodeDialog by remember { mutableStateOf(false) }
    var showDeleteBatchDialog by remember { mutableStateOf(false) }
    var hubQuery by remember { mutableStateOf("") }
    var showAddSubjectDialog by remember { mutableStateOf(false) }
    var showJoinRequests by remember { mutableStateOf(false) }
    var showMembersAdmin by remember { mutableStateOf(false) }

    if (showDeleteBatchDialog && activeBatch != null) {
        val doomed = activeBatch
        AlertDialog(
            onDismissRequest = { showDeleteBatchDialog = false },
            containerColor = Color.White,
            title = {
                Text(
                    "حذف «${doomed.name}»؟",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "هتتمسح الدفعة وأعضاؤها وطلباتها وكود الدخول من السيرفر ومن جهازك. " +
                        "الخطوة دي مفيش رجوع فيها.",
                    fontFamily = ReadexProFontFamily
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteBatchDialog = false
                        viewModel.deleteBatch(doomed.id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB91C1C)),
                    modifier = Modifier.testTag("confirm_delete_batch")
                ) {
                    Text("احذف", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteBatchDialog = false }) {
                    Text("إلغاء", fontFamily = ReadexProFontFamily)
                }
            }
        )
    }

    if (showJoinCodeDialog) {
        DofaatiJoinBatchScreen(
            viewModel = viewModel,
            onBack = { showJoinCodeDialog = false },
            onJoined = { showJoinCodeDialog = false }
        )
        return
    }

    if (showMembersAdmin) {
        val membersAdmin by viewModel.membersAdmin.collectAsStateWithLifecycle()
        val uploadAdminOnly by viewModel.uploadAdminOnly.collectAsStateWithLifecycle()
        LaunchedEffect(activeBatch?.id, showMembersAdmin) {
            viewModel.loadMembersAdmin(activeBatch?.id)
        }
        DofaatiMembersAdminScreen(
            batchTitle = activeBatch?.name.orEmpty(),
            members = membersAdmin,
            uploadAdminOnly = uploadAdminOnly,
            onBack = { showMembersAdmin = false },
            onBan = { row -> viewModel.banMember(activeBatch?.id, row.uid, row.name) },
            onUnban = { row -> viewModel.unbanMember(activeBatch?.id, row.uid) },
            onRemove = { row -> viewModel.banMember(activeBatch?.id, row.uid, row.name) },
            onUploadAdminOnlyChange = { adminOnly -> viewModel.setUploadAdminOnly(activeBatch?.id, adminOnly) }
        )
        return
    }

    if (showJoinRequests) {
        DofaatiJoinRequestsScreen(
            viewModel = viewModel,
            batchId = activeBatch?.id.orEmpty(),
            batchTitle = activeBatch?.name.orEmpty(),
            onBack = { showJoinRequests = false }
        )
        return
    }

    // خانة البحث: ما نبدّلش الشاشة من أول حرف (ده كان بيدمّر مربع الكتابة والحروف
    // بتوصل بترتيب غلط). بنستنى ٤٠٠ms من غير كتابة، وبعدها نعرض شاشة النتائج.
    var showSearchResults by remember { mutableStateOf(false) }
    LaunchedEffect(hubQuery) {
        if (hubQuery.isBlank()) {
            showSearchResults = false
        } else {
            delay(400)
            showSearchResults = true
        }
    }

    if (showSearchResults && hubQuery.isNotBlank()) {
        DofaatiBatchSearchScreen(
            viewModel = viewModel,
            query = hubQuery,
            onQueryChange = { hubQuery = it },
            onBack = { hubQuery = "" },
            onOpenBatch = { batchId ->
                viewModel.selectBatch(batchId)
                hubQuery = ""
            }
        )
        return
    }

    // استرجاع الدفعات المؤكدة (عضو أو مالك) من السحابة عند الدخول للشاشة.
    LaunchedEffect(viewModel.cloudSignedIn) {
        if (viewModel.cloudSignedIn) {
            viewModel.startCloudWatchers()
            viewModel.refreshMyBatchesFromCloud()
        }
    }

    val cloudPendingRequests by viewModel.pendingCloudRequests.collectAsStateWithLifecycle()
    val cloudMembers by viewModel.cloudMembers.collectAsStateWithLifecycle()
    LaunchedEffect(activeBatch?.id, viewModel.cloudSignedIn) {
        viewModel.refreshBatchOwnership(activeBatch?.id)
        viewModel.watchPendingRequests(activeBatch?.id)
        viewModel.watchBatchImage(activeBatch?.id)
        viewModel.watchCloudMembers(activeBatch?.id)
    }
    val restoreError by viewModel.restoreError.collectAsStateWithLifecycle()
    val pendingRequestList by viewModel.pendingRequestList.collectAsStateWithLifecycle()
    val batchImage by viewModel.batchImage.collectAsStateWithLifecycle()
    val liveMembersCount = remember(cloudMembers, activeBatch) {
        when {
            cloudMembers.isNotEmpty() -> cloudMembers.size
            activeBatch != null -> activeBatch.studentsCount.coerceAtLeast(1)
            else -> 0
        }
    }

    // العدد من السيرفر أولًا (ده اللي بيشوفه المشرف فورًا)، والنسخة المحلية احتياطي.
    val activeJoinRequestsCount = remember(joinRequests, activeBatch, cloudPendingRequests) {
        if (activeBatch == null) {
            0
        } else {
            maxOf(cloudPendingRequests, joinRequests.count { it.batchId == activeBatch.id })
        }
    }

    DofaatiAdaptiveScreenContainer(
        useSafeDrawing = false,
        landscapeLeftWeight = 0.44f,
        portraitContent = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DofaatiColors.Background)
                    .statusBarsPadding()
                    .testTag("dofaati_hub_root"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    DofaatiHubTopHeader(
                        query = hubQuery,
                        onQueryChange = { hubQuery = it },
                        onNavigateBackToApp = onNavigateBackToApp
                    )
                }
                if (pendingRequestList.isNotEmpty()) {
                    item {
                        PendingJoinRequestsNoticeCard(
                            requests = pendingRequestList,
                            onApprove = { uid, reqBatchId -> viewModel.decideCloudRequest(uid, approve = true, requestBatchId = reqBatchId) },
                            onReject = { uid, reqBatchId -> viewModel.decideCloudRequest(uid, approve = false, requestBatchId = reqBatchId) }
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            text = "دفعاتك",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = DofaatiColors.NavyInk
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFE2E8F0)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = batches.size.toString(),
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = DofaatiColors.SlateBody
                            )
                        }
                    }
                }
                item {
                    if (activeBatch != null) {
                        BatchDashboardCard(
                            batch = activeBatch,
                            imageBase64 = batchImage,
                            allBatches = batches,
                            liveMembersCount = liveMembersCount,
                            onOpenChat = { viewModel.navigateTo(DofaatiRoute.CHAT_AND_ADMIN) },
                            onSwitchBatch = { nextId -> viewModel.selectBatch(nextId) },
                            onDelete = { showDeleteBatchDialog = true },
                            onLeave = { viewModel.leaveBatch(activeBatch.id) }
                        )
                    } else {
                        EmptyBatchWelcomeCard(
                            onCreateBatch = { viewModel.navigateTo(DofaatiRoute.CREATE_BATCH) },
                            onEnterCode = { showJoinCodeDialog = true },
                            onOpenLectures = { viewModel.navigateTo(DofaatiRoute.LECTURES) }
                        )
                    }
                }
                item {
                    QuickBatchActionsRow(
                        onCreateBatch = { viewModel.navigateTo(DofaatiRoute.CREATE_BATCH) },
                        onEnterCode = { showJoinCodeDialog = true }
                    )
                }
                item {
                    DofaatiCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.navigateTo(DofaatiRoute.LECTURES) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("hub_lectures_entry"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(shape = RoundedCornerShape(12.dp), color = DofaatiColors.RoyalBlue.copy(alpha = 0.12f)) {
                                Box(modifier = Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.GraphicEq,
                                        contentDescription = null,
                                        tint = DofaatiColors.RoyalBlue,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "محاضراتي",
                                    fontFamily = ReadexProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = DofaatiColors.NavyInk
                                )
                                Text(
                                    "سجّل المحاضرة، حوّلها نص، وذاكر منها بأدوات جاهزة",
                                    fontFamily = ReadexProFontFamily,
                                    fontSize = 11.5.sp,
                                    color = DofaatiColors.SlateMuted
                                )
                            }
                        }
                    }
                }
                if (restoreError != null) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFFFEF3C7),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("restore_error")
                        ) {
                            Text(
                                text = restoreError.orEmpty(),
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.5.sp,
                                color = Color(0xFF92400E),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
                if (isBatchOwner) {
                    item {
                        HubBatchAdminSquareCard(
                            pendingRequestsCount = activeJoinRequestsCount,
                            onOpenMembersAdmin = { showMembersAdmin = true },
                            onOpenAdminRequests = { showJoinRequests = true }
                        )
                    }
                }
                item {
                    HubSegmentedTabBar(
                        selectedTab = selectedTab,
                        subjectCount = activeBatch?.subjects?.size ?: 0,
                        onSelectTab = { selectedTab = it }
                    )
                }
                when (selectedTab) {
                    HubBottomTab.SUBJECTS -> {
                        if (activeBatch == null) {
                            item {
                                HubEmptySectionCard(
                                    title = "لا توجد مواد بعد",
                                    subtitle = "أنشئ دفعتك الأولى أو انضم بكود لتظهر موادك وملفاتك هنا."
                                )
                            }
                        } else if (activeBatch.subjects.isEmpty()) {
                            item {
                                HubEmptySectionCard(
                                    title = "لم تتم إضافة مواد لهذه الدفعة",
                                    subtitle = "أضف مادة الآن لبدء رفع الريكوردات والملفات."
                                )
                            }
                            item {
                                AddSubjectButton(onClick = { showAddSubjectDialog = true })
                            }
                        } else {
                            items(activeBatch.subjects, key = { it.id }) { subject ->
                                SubjectListRowCard(
                                    subject = subject,
                                    onClick = { viewModel.selectSubject(subject.id) },
                                    onDelete = { viewModel.deleteSubject(subject.id) }
                                )
                            }
                            item {
                                AddSubjectButton(onClick = { showAddSubjectDialog = true })
                            }
                        }
                    }
                    HubBottomTab.SCHEDULE -> {
                        item {
                            HubSchedulePreviewCard(
                                events = scheduleEvents,
                                onOpenFullSchedule = { viewModel.navigateTo(DofaatiRoute.SCHEDULE_COUNTDOWN) }
                            )
                        }
                    }
                    HubBottomTab.UPDATES -> {
                        item {
                            HubUpdatesAndAdminCard(
                                batch = activeBatch,
                                pendingRequestsCount = activeJoinRequestsCount,
                                onOpenAdminRequests = { showJoinRequests = true },
                                onOpenMembersAdmin = { showMembersAdmin = true },
                                onOpenChat = { viewModel.navigateTo(DofaatiRoute.CHAT_AND_ADMIN) },
                                showAdminCards = false
                            )
                        }
                    }
                    HubBottomTab.EXAMS -> {
                        item {
                            HubExamsSuiteCard(
                                totalBankCount = questionBank.size,
                                onOpenBulkGenerator = { viewModel.navigateTo(DofaatiRoute.BULK_AI_GENERATOR) },
                                onOpenQuestionBank = { viewModel.navigateTo(DofaatiRoute.QUESTION_BANK) },
                                onOpenAdminExamCreator = { viewModel.navigateTo(DofaatiRoute.ADMIN_EXAM_CREATOR) },
                                onStartLiveChallenge = { viewModel.startQuizFromQuestionBank() },
                                onOpenLeaderboard = { viewModel.navigateTo(DofaatiRoute.LEADERBOARD_RESULTS) },
                                onOpenMindMaps = { viewModel.navigateTo(DofaatiRoute.MIND_MAP_FLASHCARDS) }
                            )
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
                item { DofaatiHubTopHeader(onNavigateBackToApp = onNavigateBackToApp) }
                if (pendingRequestList.isNotEmpty()) {
                    item {
                        PendingJoinRequestsNoticeCard(
                            requests = pendingRequestList,
                            onApprove = { uid, reqBatchId -> viewModel.decideCloudRequest(uid, approve = true, requestBatchId = reqBatchId) },
                            onReject = { uid, reqBatchId -> viewModel.decideCloudRequest(uid, approve = false, requestBatchId = reqBatchId) }
                        )
                    }
                }
                item {
                    QuickBatchActionsRow(
                        onCreateBatch = { viewModel.navigateTo(DofaatiRoute.CREATE_BATCH) },
                        onEnterCode = { showJoinCodeDialog = true }
                    )
                }
                item {
                    if (activeBatch != null) {
                        BatchDashboardCard(
                            batch = activeBatch,
                            imageBase64 = batchImage,
                            allBatches = batches,
                            liveMembersCount = liveMembersCount,
                            onOpenChat = { viewModel.navigateTo(DofaatiRoute.CHAT_AND_ADMIN) },
                            onSwitchBatch = { viewModel.selectBatch(it) },
                            onDelete = { showDeleteBatchDialog = true },
                            onLeave = { viewModel.leaveBatch(activeBatch.id) }
                        )
                    } else {
                        EmptyBatchWelcomeCard(
                            onCreateBatch = { viewModel.navigateTo(DofaatiRoute.CREATE_BATCH) },
                            onEnterCode = { showJoinCodeDialog = true }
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
                if (isBatchOwner) {
                    item {
                        HubBatchAdminSquareCard(
                            pendingRequestsCount = activeJoinRequestsCount,
                            onOpenMembersAdmin = { showMembersAdmin = true },
                            onOpenAdminRequests = { showJoinRequests = true }
                        )
                    }
                }
                item {
                    HubSegmentedTabBar(
                        selectedTab = selectedTab,
                        subjectCount = activeBatch?.subjects?.size ?: 0,
                        onSelectTab = { selectedTab = it }
                    )
                }
                when (selectedTab) {
                    HubBottomTab.SUBJECTS -> {
                        if (activeBatch == null) {
                            item {
                                HubEmptySectionCard(
                                    title = "لا توجد مواد بعد",
                                    subtitle = "أنشئ دفعتك الأولى أو انضم بكود لتظهر موادك وملفاتك هنا."
                                )
                            }
                        } else if (activeBatch.subjects.isEmpty()) {
                            item {
                                HubEmptySectionCard(
                                    title = "لم تتم إضافة مواد لهذه الدفعة",
                                    subtitle = "أضف مادة الآن لبدء رفع الريكوردات والملفات."
                                )
                            }
                            item {
                                AddSubjectButton(onClick = { showAddSubjectDialog = true })
                            }
                        } else {
                            items(activeBatch.subjects, key = { it.id }) { subject ->
                                SubjectListRowCard(
                                    subject = subject,
                                    onClick = { viewModel.selectSubject(subject.id) },
                                    onDelete = { viewModel.deleteSubject(subject.id) }
                                )
                            }
                            item {
                                AddSubjectButton(onClick = { showAddSubjectDialog = true })
                            }
                        }
                    }
                    HubBottomTab.SCHEDULE -> {
                        item {
                            HubSchedulePreviewCard(
                                events = scheduleEvents,
                                onOpenFullSchedule = { viewModel.navigateTo(DofaatiRoute.SCHEDULE_COUNTDOWN) }
                            )
                        }
                    }
                    HubBottomTab.UPDATES -> {
                        item {
                            HubUpdatesAndAdminCard(
                                batch = activeBatch,
                                pendingRequestsCount = activeJoinRequestsCount,
                                onOpenAdminRequests = { showJoinRequests = true },
                                onOpenMembersAdmin = { showMembersAdmin = true },
                                onOpenChat = { viewModel.navigateTo(DofaatiRoute.CHAT_AND_ADMIN) },
                                showAdminCards = false
                            )
                        }
                    }
                    HubBottomTab.EXAMS -> {
                        item {
                            HubExamsSuiteCard(
                                totalBankCount = questionBank.size,
                                onOpenBulkGenerator = { viewModel.navigateTo(DofaatiRoute.BULK_AI_GENERATOR) },
                                onOpenQuestionBank = { viewModel.navigateTo(DofaatiRoute.QUESTION_BANK) },
                                onOpenAdminExamCreator = { viewModel.navigateTo(DofaatiRoute.ADMIN_EXAM_CREATOR) },
                                onStartLiveChallenge = { viewModel.startQuizFromQuestionBank() },
                                onOpenLeaderboard = { viewModel.navigateTo(DofaatiRoute.LEADERBOARD_RESULTS) },
                                onOpenMindMaps = { viewModel.navigateTo(DofaatiRoute.MIND_MAP_FLASHCARDS) }
                            )
                        }
                    }
                }
            }
        }
    )

    if (showAddSubjectDialog) {
        AddSubjectDialog(
            onAdd = { name ->
                viewModel.addSubjectToActiveBatch(name)
                showAddSubjectDialog = false
            },
            onDismiss = { showAddSubjectDialog = false }
        )
    }
}

@Composable
private fun DofaatiHubTopHeader(
    query: String = "",
    onQueryChange: (String) -> Unit = {},
    onNavigateBackToApp: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(DofaatiColors.HeroGradient)
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 18.dp)
            .testTag("dofaati_hub_header")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFD62828)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "شرح دفعاتي",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                IconButton(
                    onClick = onNavigateBackToApp,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("dofaati_hub_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "رجوع",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                DofaatiAmiriTitleText(
                    text = "دفعاتي",
                    color = Color.White,
                    fontSize = 30.sp,
                    modifier = Modifier.testTag("dofaati_hub_title")
                )
            }
            Text(
                text = "جروب دفعتك: شات وتسجيلات وملفات كل مادة",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.88f),
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.14f))
                    .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = ReadexProFontFamily,
                        fontSize = 13.sp,
                        color = Color.White
                    ),
                    decorationBox = { innerTextField ->
                        if (query.isEmpty()) {
                            Text(
                                text = "دور على دفعتك باسمها...",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 13.sp,
                                color = Color.White.copy(alpha = 0.75f)
                            )
                        }
                        innerTextField()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("dofaati_hub_search")
                )
            }
        }
    }
}

@Composable
private fun EmptyBatchWelcomeCard(
    onCreateBatch: () -> Unit,
    onEnterCode: () -> Unit,
    onOpenLectures: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("empty_batch_welcome_card"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(shape = RoundedCornerShape(999.dp), color = Color.White, shadowElevation = 2.dp) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "يلا نذاكر",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = DofaatiColors.NavyInk
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Default.MenuBook,
                        contentDescription = null,
                        tint = Color(0xFF16A34A),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.White,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .clickable { onOpenLectures() }
                    .testTag("empty_state_lectures_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "تسجيل",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = DofaatiColors.NavyInk
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .offset(x = 58.dp)
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF3AAFB9)),
                contentAlignment = Alignment.Center
            ) {
                Text("م", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Color.White)
            }
            Box(
                modifier = Modifier
                    .offset(x = (-58).dp)
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFD6477F)),
                contentAlignment = Alignment.Center
            ) {
                Text("س", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Color.White)
            }
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2F6FE0)),
                contentAlignment = Alignment.Center
            ) {
                Text("د", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp, color = Color.White)
            }
        }

        Text(
            text = "لسه مش في أي دفعة",
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            color = DofaatiColors.NavyInk,
            textAlign = TextAlign.Center
        )
        Text(
            text = "اعمل دفعة لسكشنك وابعت الكود لزمايلك، أو ادخل بكود من حد عملها",
            fontFamily = ReadexProFontFamily,
            fontSize = 13.sp,
            color = DofaatiColors.SlateMuted,
            textAlign = TextAlign.Center
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = RoundedCornerShape(999.dp), color = Color.White, border = BorderStroke(1.dp, DofaatiColors.BorderSoft)) {
                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, tint = DofaatiColors.RoyalBlue, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("شات", fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = DofaatiColors.NavyInk)
                }
            }
            Surface(shape = RoundedCornerShape(999.dp), color = Color.White, border = BorderStroke(1.dp, DofaatiColors.BorderSoft)) {
                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Mic, contentDescription = null, tint = DofaatiColors.RoyalBlue, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("تسجيلات", fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = DofaatiColors.NavyInk)
                }
            }
            Surface(shape = RoundedCornerShape(999.dp), color = Color.White, border = BorderStroke(1.dp, DofaatiColors.BorderSoft)) {
                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Description, contentDescription = null, tint = DofaatiColors.RoyalBlue, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("ملفات", fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = DofaatiColors.NavyInk)
                }
            }
            Surface(shape = RoundedCornerShape(999.dp), color = Color.White, border = BorderStroke(1.dp, DofaatiColors.BorderSoft)) {
                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Quiz, contentDescription = null, tint = DofaatiColors.RoyalBlue, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("امتحانات", fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = DofaatiColors.NavyInk)
                }
            }
        }
    }
}

@Composable
private fun HubEmptySectionCard(title: String, subtitle: String) {
    DofaatiCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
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
private fun AddSubjectButton(onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.5.dp, DofaatiColors.RoyalBlue),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("btn_add_subject")
    ) {
        Icon(Icons.Default.Add, contentDescription = null, tint = DofaatiColors.RoyalBlue)
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "إضافة مادة جديدة",
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            color = DofaatiColors.RoyalBlue
        )
    }
}

@Composable
private fun AddSubjectDialog(
    onAdd: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = {
            Text("إضافة مادة جديدة", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold)
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text("اكتب اسم المادة (مثل: رياضيات)", fontFamily = ReadexProFontFamily) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("new_subject_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onAdd(name) },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = DofaatiColors.RoyalBlue)
            ) {
                Text("إضافة", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء", fontFamily = ReadexProFontFamily)
            }
        }
    )
}

@Composable
private fun QuickBatchActionsRow(
    onCreateBatch: () -> Unit,
    onEnterCode: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            onClick = onEnterCode,
            shape = RoundedCornerShape(22.dp),
            color = Color.White,
            border = BorderStroke(1.dp, DofaatiColors.BorderSoft),
            shadowElevation = 1.dp,
            modifier = Modifier
                .weight(1f)
                .testTag("btn_join_with_code")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 128.dp)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = null,
                        tint = DofaatiColors.SlateMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(DofaatiColors.RoyalBlueSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            tint = DofaatiColors.RoyalBlue,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Text(
                    text = "ادخل بكود",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = DofaatiColors.NavyInk,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "من زميلك أو المشرف",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 11.sp,
                    color = DofaatiColors.SlateMuted,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Surface(
            onClick = onCreateBatch,
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF0F1F3D),
            modifier = Modifier
                .weight(1f)
                .testTag("btn_create_batch")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 128.dp)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(18.dp)
                    )
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PersonAdd,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Text(
                    text = "اعمل دفعة",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color.White,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "وأنت المشرف، وابعت الكود لزمايلك",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.8f),
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun BatchDashboardCard(
    batch: DofaatiBatch,
    allBatches: List<DofaatiBatch>,
    imageBase64: String = "",
    liveMembersCount: Int = batch.studentsCount,
    onOpenChat: () -> Unit,
    onSwitchBatch: (String) -> Unit,
    onDelete: () -> Unit = {},
    onLeave: () -> Unit = {}
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_batch_card"),
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Color(0xFFE9EDF4)),
        shadowElevation = 3.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val batchBitmap = remember(imageBase64) {
                        runCatching {
                            if (imageBase64.isBlank()) null else {
                                val bytes = android.util.Base64.decode(imageBase64, android.util.Base64.DEFAULT)
                                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            }
                        }.getOrNull()
                    }
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFFA289E5), Color(0xFF8A64DB)))),
                        contentAlignment = Alignment.Center
                    ) {
                        if (batchBitmap != null) {
                            Image(
                                bitmap = batchBitmap.asImageBitmap(),
                                contentDescription = "صورة الدفعة",
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .testTag("batch_image_avatar")
                            )
                        } else {
                            Text(
                                text = "🎁",
                                fontSize = 26.sp
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        AutoSizeText(
                            text = batch.name,
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            maxFontSize = 17.sp,
                            minFontSize = 13.sp,
                            color = Color(0xFF1F262C)
                        )
                        Text(
                            text = "$liveMembersCount عضو · ${batch.subjects.size} مادة",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.5.sp,
                            color = DofaatiColors.SlateMuted
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFF3F5FB)
                        ) {
                            DofaatiLtrText(
                                text = batch.code,
                                fontSize = 12.sp,
                                color = DofaatiColors.NavyInk,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFF8FAFD)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                BatchJoinQr(
                                    code = batch.code,
                                    modifier = Modifier.padding(4.dp)
                                )
                                BatchJoinBarcode(
                                    code = batch.code,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                if (batch.subjects.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val dotColors = listOf(
                            Color(0xFF2A45D2), Color(0xFF37726E), Color(0xFFB84820), Color(0xFF6C4BC4)
                        )
                        batch.subjects.take(6).forEachIndexed { index, subject ->
                            Surface(shape = RoundedCornerShape(50), color = Color(0xFFF3F5FB)) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(dotColors[index % dotColors.size])
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = subject.name,
                                        fontFamily = ReadexProFontFamily,
                                        fontSize = 11.sp,
                                        color = DofaatiColors.SlateBody
                                    )
                                }
                            }
                        }
                    }
                }

                if (allBatches.size > 1) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        allBatches.take(3).forEach { b ->
                            val active = b.id == batch.id
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSwitchBatch(b.id) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (active) DofaatiColors.RoyalBlue else Color(0xFFF3F5FB)
                            ) {
                                Text(
                                    text = if (allBatches.count { it.name == b.name } > 1) {
                                        "${b.name} • ${b.code.takeLast(4)}"
                                    } else {
                                        b.name
                                    },
                                    fontFamily = ReadexProFontFamily,
                                    fontSize = 11.sp,
                                    color = if (active) Color.White else DofaatiColors.NavyInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .clickable { onOpenChat() }
                    .testTag("btn_batch_chat"),
                color = DofaatiColors.RoyalBlue
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Chat,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "شات الدفعة",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        color = Color.White
                    )
                }
            }

            if (batch.isAdmin) {
                // حذف الدفعة من مكان المشرف مايتوقعه: على كارت الدفعة نفسها.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onDelete() }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("btn_delete_batch"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "حذف الدفعة",
                        tint = Color(0xFFB91C1C),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "حذف الدفعة",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = Color(0xFFB91C1C)
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onLeave() }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("btn_leave_batch"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Logout,
                        contentDescription = "مغادرة الدفعة",
                        tint = Color(0xFFB91C1C),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "مغادرة الدفعة",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = Color(0xFFB91C1C)
                    )
                }
            }
        }
    }
}

@Composable
private fun HubSegmentedTabBar(
    selectedTab: HubBottomTab,
    subjectCount: Int,
    onSelectTab: (HubBottomTab) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dofaati_hub_tab_bar"),
        shape = RoundedCornerShape(16.dp),
        color = DofaatiColors.RoyalBlue,
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            HubBottomTab.entries.forEach { tab ->
                val active = tab == selectedTab
                val label = if (tab == HubBottomTab.SUBJECTS) "المواد $subjectCount" else tab.label
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectTab(tab) }
                        .testTag("hub_tab_${tab.name.lowercase()}"),
                    shape = RoundedCornerShape(12.dp),
                    color = if (active) Color.White else Color.Transparent
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AutoSizeText(
                            text = label,
                            fontFamily = ReadexProFontFamily,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxFontSize = 12.5.sp,
                            minFontSize = 9.5.sp,
                            color = if (active) DofaatiColors.RoyalBlue else Color.White,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubjectListRowCard(
    subject: DofaatiSubject,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val icon = when {
        subject.name.contains("فيزيا") -> Icons.Default.Bolt
        subject.name.contains("كيميا") -> Icons.Default.Science
        subject.name.contains("أحياء") -> Icons.Default.Biotech
        else -> Icons.Default.MenuBook
    }
    DofaatiCard(
        modifier = Modifier.testTag("subject_card_${subject.id}"),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(DofaatiColors.RoyalBlueSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = subject.name,
                    tint = DofaatiColors.RoyalBlue,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = subject.name,
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = DofaatiColors.NavyInk
                )
                Text(
                    text = "${subject.recordingsCount} ريكورد · ${subject.filesCount} ملف",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp,
                    color = DofaatiColors.SlateMuted
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "حذف ${subject.name}",
                    tint = DofaatiColors.SlateMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = DofaatiColors.RoyalBlueTint
            ) {
                Text(
                    text = "فتح",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = DofaatiColors.RoyalBlueDark,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun HubSchedulePreviewCard(
    events: List<DofaatiScheduleEvent>,
    onOpenFullSchedule: () -> Unit
) {
    val upcomingSummary = remember(events) {
        if (events.isEmpty()) {
            "لا توجد مواعيد أو امتحانات مجدولة بعد. أضف موعدك يدويًا أو صوّر الجدول."
        } else {
            events.take(3).joinToString(" • ") { "${it.title} (${it.dayAndTime})" }
        }
    }
    DofaatiCard(onClick = onOpenFullSchedule) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = DofaatiColors.RoyalBlue)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "جدول المواعيد والامتحانات القادمة",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    color = DofaatiColors.NavyInk
                )
            }
            Text(
                text = upcomingSummary,
                fontFamily = ReadexProFontFamily,
                fontSize = 13.sp,
                color = DofaatiColors.SlateBody
            )
            Button(
                onClick = onOpenFullSchedule,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DofaatiColors.RoyalBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("btn_open_schedule_screen")
            ) {
                Text(
                    text = "فتح الجدول وإضافة المواعيد",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun HubUpdatesAndAdminCard(
    batch: DofaatiBatch?,
    pendingRequestsCount: Int,
    onOpenAdminRequests: () -> Unit,
    onOpenMembersAdmin: () -> Unit,
    onOpenChat: () -> Unit,
    showAdminCards: Boolean = true
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (batch == null) {
            HubEmptySectionCard(
                title = "لا توجد مستجدات",
                subtitle = "أنشئ دفعة أولًا لإرسال الإعلانات المثبتة وإدارة طلبات الانضمام."
            )
            return@Column
        }

        if (batch.pinnedNotice.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = DofaatiColors.PinnedOrange
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Campaign, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = batch.pinnedNotice,
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = Color.White
                    )
                }
            }
        }

        if (!showAdminCards) return@Column
        DofaatiCard(onClick = onOpenMembersAdmin) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.ManageAccounts,
                    contentDescription = null,
                    tint = DofaatiColors.RoyalBlue
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "إدارة الأعضاء - الحظر والصلاحيات",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1F2937),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        DofaatiCard(onClick = onOpenAdminRequests) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.ManageAccounts, contentDescription = null, tint = DofaatiColors.RoyalBlue, modifier = Modifier.size(28.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("إدارة الدفعة - طلبات الانضمام", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = DofaatiColors.NavyInk)
                        if (pendingRequestsCount > 0) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color(0xFFDC2626),
                                modifier = Modifier.testTag("pending_requests_badge")
                            ) {
                                Text(
                                    text = if (pendingRequestsCount > 9) "+9" else "$pendingRequestsCount",
                                    fontFamily = ReadexProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text("إدارة الأعضاء ومشاركة كود الدفعة ${batch.code}", fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = DofaatiColors.SlateMuted)
                }
            }
        }

        Button(
            onClick = onOpenChat,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = DofaatiColors.RoyalBlue),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Text("الدخول إلى شات الدفعة الصوتي", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun HubExamsSuiteCard(
    totalBankCount: Int,
    onOpenBulkGenerator: () -> Unit,
    onOpenQuestionBank: () -> Unit,
    onOpenAdminExamCreator: () -> Unit,
    onStartLiveChallenge: () -> Unit,
    onOpenLeaderboard: () -> Unit,
    onOpenMindMaps: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ExamActionSuiteRow(
            title = "مولد الأسئلة بالذكاء الاصطناعي",
            subtitle = "توليد أسئلة مخصصة متدرجة من نص منهجك مباشرة",
            icon = Icons.Default.AutoAwesome,
            accent = DofaatiColors.RoyalBlue,
            testTag = "btn_open_bulk_ai_generator",
            onClick = onOpenBulkGenerator
        )
        ExamActionSuiteRow(
            title = "بنك الأسئلة ($totalBankCount سؤال)",
            subtitle = "إضافة أسئلة يدويًا أو استيرادها من PDF مع التفسير",
            icon = Icons.Default.Storage,
            accent = DofaatiColors.RoyalBlueDark,
            testTag = "btn_open_question_bank",
            onClick = onOpenQuestionBank
        )
        ExamActionSuiteRow(
            title = "منشئ الامتحانات باللصق السريع",
            subtitle = "لصق ونشر امتحان مباشر للدفعة مع مراجعة الإجابات",
            icon = Icons.Default.ContentPaste,
            accent = DofaatiColors.AmberGold,
            testTag = "btn_open_admin_paste_creator",
            onClick = onOpenAdminExamCreator
        )
        ExamActionSuiteRow(
            title = "التحدي التفاعلي المباشر",
            subtitle = if (totalBankCount > 0) "اختبر نفسك في $totalBankCount سؤال من بنكك بمؤقت السرعة" else "أضف أسئلة في البنك أو المنشئ لبدء التحدي",
            icon = Icons.Default.Quiz,
            accent = DofaatiColors.EmeraldGreen,
            testTag = "btn_start_live_challenge",
            onClick = onStartLiveChallenge
        )
        ExamActionSuiteRow(
            title = "الخرائط الذهنية وبطاقات الاستذكار",
            subtitle = "خرائط مفاهيم وبطاقات قلب ثلاثية الأبعاد للمراجعة",
            icon = Icons.Default.AccountTree,
            accent = DofaatiColors.PurpleNode,
            testTag = "btn_open_mindmaps_from_hub",
            onClick = onOpenMindMaps
        )
        ExamActionSuiteRow(
            title = "نتائج الاختبارات ولوحة الشرف",
            subtitle = "سجل درجاتك الحقيقية ومراجعة الإجابات والتفسير",
            icon = Icons.Default.EmojiEvents,
            accent = DofaatiColors.PinnedOrange,
            testTag = "btn_open_leaderboard_results",
            onClick = onOpenLeaderboard
        )
    }
}

@Composable
private fun ExamActionSuiteRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    DofaatiCard(
        modifier = Modifier.testTag(testTag),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = DofaatiColors.NavyInk)
                Text(subtitle, fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = DofaatiColors.SlateMuted)
            }
        }
    }
}

@Composable
private fun JoinByCodeDialog(
    previewLookup: (String) -> Pair<String, String>?,
    onRequestJoin: (String) -> JoinByCodeResult,
    onDismiss: () -> Unit
) {
    var codeInput by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    val cleanDigits = codeInput.filter { it.isDigit() }.take(8)
    val matchedBatch = remember(cleanDigits) {
        if (cleanDigits.length == 8) previewLookup(cleanDigits) else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Groups, contentDescription = null, tint = DofaatiColors.RoyalBlue)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "ادخل بكود الدفعة",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = DofaatiColors.NavyInk
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "أدخل الكود المكون من 8 أرقام الذي شاركه مشرف الدفعة:",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 13.sp,
                    color = DofaatiColors.SlateBody
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        // القيمة في الحالة أرقام بس، والمسافة بتتضاف للعرض بـ
                        // visualTransformation. قبل كده كنا بنحط المسافة جوه القيمة
                        // نفسها، فالموضع اللي بيكتب عنده كومبوز كان بيتلخبط بعد
                        // الرقم الرابع والأرقام كانت بتطلع متبدّلة (12599422 بتظهر
                        // 1259 9224) فالدفعة الموجودة تتحسب «غير مسجلة».
                        value = cleanDigits,
                        visualTransformation = BatchCodeVisual,
                        onValueChange = { next -> codeInput = next.filter { it.isDigit() }.take(8) },
                        placeholder = { Text("1234 5678", fontFamily = ReadexProFontFamily) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("join_code_input")
                    )
                }

                if (cleanDigits.length == 8) {
                    if (matchedBatch != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = DofaatiColors.RoyalBlueSoft,
                            border = BorderStroke(1.dp, DofaatiColors.RoyalBlueTint)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("معاينة الدفعة:", fontFamily = ReadexProFontFamily, fontSize = 11.5.sp, color = DofaatiColors.RoyalBlue)
                                Text(matchedBatch.first, fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = DofaatiColors.NavyInk)
                                Text("المشرف: ${matchedBatch.second}", fontFamily = ReadexProFontFamily, fontSize = 12.5.sp, color = DofaatiColors.SlateBody)
                            }
                        }
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = DofaatiColors.RedAlert.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, DofaatiColors.RedAlert.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = "لا توجد دفعة مسجلة بهذا الكود.",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 12.5.sp,
                                color = DofaatiColors.RedAlert,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
                notice?.let { message ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = DofaatiColors.RoyalBlueSoft,
                        border = BorderStroke(1.dp, DofaatiColors.RoyalBlueTint)
                    ) {
                        Text(
                            text = message,
                            fontFamily = ReadexProFontFamily,
                            fontSize = 12.5.sp,
                            color = DofaatiColors.NavyInk,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (onRequestJoin(cleanDigits)) {
                        JoinByCodeResult.ALREADY_IN_BATCH -> {
                            notice = "الكود ده بتاع دفعتك، وانت عضو فيها بالفعل."
                        }
                        else -> onDismiss()
                    }
                },
                enabled = cleanDigits.length == 8 && matchedBatch != null,
                colors = ButtonDefaults.buttonColors(containerColor = DofaatiColors.RoyalBlue),
                modifier = Modifier.testTag("btn_confirm_join_request")
            ) {
                Text("اطلب الانضمام", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء", fontFamily = ReadexProFontFamily)
            }
        }
    )
}

/**
 * كود الدفعة كـ QR. المشرف بيعرضه، والتاني بيصوّره بكاميرا التليفون التاني
 * فيروح للدفعة على طول بدل ما يكتب 8 أرقام. المحتوى رابط بيفتح على الانضمام
 * بالكود نفسه، فحتى لو اتقرا بأي ماسح بيبان الكود واضح.
 */
@Composable
private fun BatchJoinQr(code: String, modifier: Modifier = Modifier) {
    val payload = remember(code) { "metalm://dofaati/join?code=" + code.replace(" ", "") }
    val bitmap = remember(payload) {
        runCatching {
            val size = 512
            val matrix = MultiFormatWriter().encode(payload, BarcodeFormat.QR_CODE, size, size)
            val pixels = IntArray(size * size)
            for (y in 0 until size) {
                for (x in 0 until size) {
                    pixels[y * size + x] = if (matrix[x, y]) 0xFF0B1324.toInt() else 0xFFFFFFFF.toInt()
                }
            }
            Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "QR كود الدفعة $code",
            modifier = modifier.size(96.dp)
        )
    }
}

/**
 * نفس كود الدفعة كباركود Code 128 تحت الـ QR، عشان أي ماسح ضوئي عادي يقراه.
 */
@Composable
private fun BatchJoinBarcode(code: String, modifier: Modifier = Modifier) {
    val payload = remember(code) { code.replace(" ", "") }
    val bitmap = remember(payload) {
        runCatching {
            val width = 600
            val height = 200
            val matrix = MultiFormatWriter().encode(payload, BarcodeFormat.CODE_128, width, height)
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    pixels[y * width + x] = if (matrix[x, y]) 0xFF0B1324.toInt() else 0xFFFFFFFF.toInt()
                }
            }
            Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "باركود كود الدفعة " + code,
            modifier = modifier
                .width(120.dp)
                .height(40.dp)
        )
    }
}

/**
 * إشعار واضح أعلى «دفعاتي»: مين طلب ينضم، وزر موافقة وزر رفض.
 * الحالة والقرار كله على السيرفر، فالكارت بيختفي لوحده بعد القرار.
 */
@Composable
private fun PendingJoinRequestsNoticeCard(
    requests: List<com.hawas.study.dofaati.data.CloudJoinRequest>,
    onApprove: (String, String) -> Unit,
    onReject: (String, String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFFFFF7ED),
        border = BorderStroke(1.dp, Color(0xFFFDBA74)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pending_join_requests_notice")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.PersonAdd,
                    contentDescription = null,
                    tint = Color(0xFFC2410C),
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (requests.size == 1) "فيه طلب انضمام جديد لدفعتك" else "فيه ${requests.size} طلبات انضمام لدفعتك",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = Color(0xFF7C2D12)
                )
            }
            requests.take(5).forEach { req ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = req.displayName.ifBlank { "طالب" },
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                        color = Color(0xFF431407),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Button(
                        onClick = { onApprove(req.userId, req.batchId) },
                        modifier = Modifier
                            .height(38.dp)
                            .testTag("approve_request_${req.userId}"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF15803D))
                    ) {
                        Text("موافقة", fontFamily = ReadexProFontFamily, fontSize = 12.5.sp, color = Color.White)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { onReject(req.userId, req.batchId) },
                        modifier = Modifier
                            .height(38.dp)
                            .testTag("reject_request_${req.userId}"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFFB91C1C))
                    ) {
                        Text("رفض", fontFamily = ReadexProFontFamily, fontSize = 12.5.sp, color = Color(0xFFB91C1C))
                    }
                }
            }
            if (requests.size > 5) {
                Text(
                    text = "وفيه ${requests.size - 5} طلبات تانية — افتح شاشة الطلبات.",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = Color(0xFF7C2D12)
                )
            }
        }
    }
}

@Composable
private fun HubBatchAdminSquareCard(
    pendingRequestsCount: Int,
    onOpenMembersAdmin: () -> Unit,
    onOpenAdminRequests: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ManageAccounts, contentDescription = null, tint = DofaatiColors.RoyalBlue)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "إدارة الدفعة",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 16.sp,
                    color = DofaatiColors.NavyInk
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HubAdminSquareTile(
                    modifier = Modifier.weight(1f),
                    title = "الأعضاء",
                    subtitle = "حظر وصلاحيات",
                    onClick = onOpenMembersAdmin
                )
                HubAdminSquareTile(
                    modifier = Modifier.weight(1f),
                    title = "الطلبات",
                    subtitle = if (pendingRequestsCount > 0) "$pendingRequestsCount منتظر" else "طلبات الانضمام",
                    onClick = onOpenAdminRequests
                )
            }
        }
    }
}

@Composable
private fun HubAdminSquareTile(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    DofaatiCard(onClick = onClick, modifier = modifier) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = DofaatiColors.NavyInk
            )
            Text(
                text = subtitle,
                fontFamily = ReadexProFontFamily,
                fontSize = 11.sp,
                color = DofaatiColors.RoyalBlue
            )
        }
    }
}
