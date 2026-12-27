package com.hawas.study.dofaati.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Biotech
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hawas.study.dofaati.DofaatiViewModel
import com.hawas.study.dofaati.models.DofaatiBatch
import com.hawas.study.dofaati.models.DofaatiRoute
import com.hawas.study.dofaati.ui.theme.DofaatiColors
import com.example.ui.screens.formatArabicDigits
import com.example.ui.theme.ReadexProFontFamily

/**
 * صفحة الدفعة (المرحلة ١): الهيدر + كارت الشات + التابات الأربعة.
 *
 * كانت التابات والهيدر مركّبين جوه الهب، فما كانش فيه «صفحة دفعة» أصلًا. الشاشة دي
 * بتقرا نفس الحالة من الـViewModel، والهب بقى كارت واحد بيفتحها.
 */
@Composable
fun DofaatiBatchScreen(viewModel: DofaatiViewModel) {
    val batches by viewModel.batches.collectAsStateWithLifecycle()
    val activeBatchId by viewModel.activeBatchId.collectAsStateWithLifecycle()
    val activity by viewModel.batchActivity.collectAsStateWithLifecycle()
    val chatPreview by viewModel.batchChatPreview.collectAsStateWithLifecycle()
    val questionBank by viewModel.questionBankItems.collectAsStateWithLifecycle()
    val scheduleEvents by viewModel.scheduleEvents.collectAsStateWithLifecycle()
    val joinRequests by viewModel.joinRequests.collectAsStateWithLifecycle()
    val isBatchOwner by viewModel.isBatchOwner.collectAsStateWithLifecycle()
    val batchImage by viewModel.batchImage.collectAsStateWithLifecycle()
    val restoreError by viewModel.restoreError.collectAsStateWithLifecycle()
    val cloudMembers by viewModel.cloudMembers.collectAsStateWithLifecycle()
    val pendingRequestsCount by viewModel.pendingCloudRequests.collectAsStateWithLifecycle()

    val batch: DofaatiBatch? = remember(batches, activeBatchId) {
        batches.firstOrNull { it.id == activeBatchId } ?: batches.firstOrNull()
    }
    var selectedTab by remember { mutableStateOf(HubBottomTab.SUBJECTS) }
    var showAddSubjectDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showAdminMenu by remember { mutableStateOf(false) }

    // الملكية كانت بتتحسب في شاشة «دفعاتي» بس، فاللي بيفتح شاشة الدفعة مباشرة
    // (أو بعد إعادة تشغيل) كان بيشوف «مغادرة الدفعة» بدل «حذف الدفعة» حتى وهو
    // صاحبها. بنسأل السيرفر عن creatorUid كل ما الشاشة تفتح.
    LaunchedEffect(batch?.id) {
        batch?.id?.let { viewModel.refreshBatchOwnership(it) }
        // طلبات الانضمام كانت بتتقرا من قاعدة الجهاز، واللي بيغذيها من السيرفر
        // (watchPendingRequests) مكانش بيتنادى من أي مكان — فالعداد فضل (٠)
        // والمشرف مكانش شايف طلب الطالب خالص. بنشغّله مع فتح الدفعة.
        viewModel.watchPendingRequests(batch?.id)
        viewModel.watchCloudMembers(batch?.id)
    }

    if (batch == null) {
        // «مفيش دفعة مفتوحة» كانت بتظهر كمان لما السيرفر يكون نايم، فالمستخدم
        // يفتكر إن دفعاته اختفت. لو فيه خطأ تحميل بنقول الحقيقة + زر محاولة.
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (restoreError != null) {
                ServerUnavailableCard(
                    message = restoreError.orEmpty(),
                    onRetry = { viewModel.restoreBatchesFromCloudOnce() },
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            } else {
                Text(
                    text = "مفيش دفعة مفتوحة. ارجع لدفعاتي واختار دفعة.",
                    fontFamily = ReadexProFontFamily,
                    color = DofaatiColors.SlateBody
                )
            }
        }
        return
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = Color.White,
            title = { Text("حذف الدفعة", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "هتتشال «${batch.name}» من جهازك ومن السيرفر. الخطوة دي مش بترجع.",
                    fontFamily = ReadexProFontFamily
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    viewModel.deleteBatch(batch.id)
                }) { Text("احذف", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, color = Color(0xFFB91C1C)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("إلغاء", fontFamily = ReadexProFontFamily)
                }
            }
        )
    }

    // عدد الطلاب من قايمة الأعضاء بتاعة السيرفر (دور STUDENT بس).
    // قبل كده كان بيجي من studentsCount اللي بيعدّ المشرف نفسه كطالب،
    // والطلب المعلّق مكانش ليه أي ذكر في الهيدر.
    val studentsCount = remember(cloudMembers, batch.id) {
        if (cloudMembers.isEmpty()) batch.studentsCount else cloudMembers.count { it.role == "STUDENT" }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("batch_page"),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            BatchPageHeader(
                batch = batch,
                imageBase64 = batchImage,
                memberCount = studentsCount,
                pendingCount = pendingRequestsCount,
                isOwner = isBatchOwner,
                onBack = { viewModel.navigateBack() },
                onOpenAdminMenu = { showAdminMenu = true }
            )
        }
        item {
            BatchChatPreviewCard(
                memberCount = studentsCount,
                preview = chatPreview,
                onOpenChat = { viewModel.navigateTo(DofaatiRoute.CHAT_AND_ADMIN) }
            )
        }
        if (isBatchOwner && pendingRequestsCount > 0) {
            item {
                BatchPendingRequestsCard(
                    pendingCount = pendingRequestsCount,
                    onOpen = {
                        viewModel.requestAdminPane()
                        viewModel.navigateTo(DofaatiRoute.CHAT_AND_ADMIN)
                    }
                )
            }
        }
        item {
            HubSegmentedTabBar(
                selectedTab = selectedTab,
                subjectCount = batch.subjects.size,
                onSelectTab = { selectedTab = it }
            )
        }
        when (selectedTab) {
            HubBottomTab.SUBJECTS -> {
                if (batch.subjects.isEmpty()) {
                    item {
                        HubEmptySectionCard(
                            title = "لم تتم إضافة مواد لهذه الدفعة",
                            subtitle = "إضافة المواد من «إدارة الدفعة» فوق، وبعدها تقدر ترفع ريكوردات وملفات."
                        )
                    }
                } else {
                    items(batch.subjects, key = { it.id }) { subject ->
                        SubjectListRowCard(
                            subject = subject,
                            onClick = { viewModel.selectSubject(subject.id) },
                            onDelete = { viewModel.deleteSubject(subject.id) }
                        )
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
                        batch = batch,
                        pendingRequestsCount = joinRequests.count { it.batchId == batch.id },
                        onOpenAdminRequests = { viewModel.navigateTo(DofaatiRoute.CHAT_AND_ADMIN) },
                        onOpenMembersAdmin = { viewModel.navigateTo(DofaatiRoute.CHAT_AND_ADMIN) },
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

    if (showAddSubjectDialog) {
        AddSubjectDialog(
            onAdd = { name ->
                showAddSubjectDialog = false
                if (name.isNotBlank()) viewModel.addSubjectToActiveBatch(name.trim())
            },
            onDismiss = { showAddSubjectDialog = false }
        )
    }

    if (showAdminMenu) {
        AlertDialog(
            onDismissRequest = { showAdminMenu = false },
            containerColor = Color.White,
            title = { Text("إدارة الدفعة", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BatchMenuRow("الأعضاء والطلبات") {
                        showAdminMenu = false
                        viewModel.navigateTo(DofaatiRoute.CHAT_AND_ADMIN)
                    }
                    BatchMenuRow("إضافة مادة") {
                        showAdminMenu = false
                        showAddSubjectDialog = true
                    }
                    BatchMenuRow("المواعيد") {
                        showAdminMenu = false
                        viewModel.navigateTo(DofaatiRoute.SCHEDULE_COUNTDOWN)
                    }
                    if (isBatchOwner) {
                        BatchMenuRow("حذف الدفعة", danger = true) {
                            showAdminMenu = false
                            showDeleteDialog = true
                        }
                    } else {
                        BatchMenuRow("مغادرة الدفعة", danger = true) {
                            showAdminMenu = false
                            viewModel.leaveBatch(batch.id)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAdminMenu = false }) {
                    Text("قفل", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun BatchMenuRow(label: String, danger: Boolean = false, onClick: () -> Unit) {
    Text(
        text = label,
        fontFamily = ReadexProFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        color = if (danger) Color(0xFFB91C1C) else DofaatiColors.NavyInk,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
    )
}

/** هيدر الدفعة: الاسم، عدد الطلاب، أيقونات المواد، اسم المشرف. */
@Composable
private fun BatchPageHeader(
    batch: DofaatiBatch,
    imageBase64: String,
    memberCount: Int,
    pendingCount: Int = 0,
    isOwner: Boolean,
    onBack: () -> Unit,
    onOpenAdminMenu: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF1D4E89), Color(0xFF2C6BA8)))
            )
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HeaderCircleButton(testTag = "batch_page_back", onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "رجوع",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    HeaderCircleButton(testTag = "batch_page_menu", onClick = onOpenAdminMenu) {
                        Text(
                            text = "•••",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontFamily = ReadexProFontFamily
                        )
                    }
                }
                BatchLogo(imageBase64 = imageBase64)
                Spacer(modifier = Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = batch.name,
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (memberCount > 0 || pendingCount > 0) {
                        // «١ طالب» كانت بتظهر للمشرف لوحده (هو نفسه محسوب طالب)،
                        // والطلب المعلّق مكانش باين. دلوقتي الاتنين منفصلين.
                        Text(
                            text = buildString {
                                append("${formatArabicDigits(memberCount)} طالب")
                                if (pendingCount > 0) {
                                    append(" · ${formatArabicDigits(pendingCount)} طلب")
                                }
                            },
                            fontFamily = ReadexProFontFamily,
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.testTag("batch_members_counter")
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    batch.subjects.take(3).forEach { subject ->
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.18f),
                            modifier = Modifier.size(26.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = subject.name.take(1),
                                    fontFamily = ReadexProFontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
                if (batch.adminName.isNotBlank()) {
                    Text(
                        text = "المشرف: " + batch.adminName,
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                }
            }
        }
    }
}

/** شعار الدفعة في الهيدر — نفس الصورة اللي على الكارت، ومفيش بديل مخترع لو مفيش صورة. */
@Composable
private fun BatchLogo(imageBase64: String) {
    val bitmap = remember(imageBase64) {
        runCatching {
            if (imageBase64.isBlank()) null else {
                val bytes = android.util.Base64.decode(imageBase64, android.util.Base64.DEFAULT)
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }.getOrNull()
    }
    if (bitmap == null) return
    androidx.compose.foundation.Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = "شعار الدفعة",
        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .testTag("batch_page_logo")
    )
}

@Composable
private fun HeaderCircleButton(testTag: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.16f),
        modifier = Modifier
            .size(38.dp)
            .testTag(testTag),
        onClick = onClick
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

/** كارت شات الدفعة بآخر رسالتين — نفس اللي في الموك أب. */
@Composable
private fun BatchChatPreviewCard(
    memberCount: Int,
    preview: List<Pair<String, String>>,
    onOpenChat: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clickable(onClick = onOpenChat)
            .testTag("batch_chat_card"),
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Color(0xFFE9EDF4)),
        shadowElevation = 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = null,
                    tint = DofaatiColors.SlateMuted,
                    modifier = Modifier.size(18.dp)
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "شات الدفعة",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = DofaatiColors.NavyInk
                    )
                    if (memberCount > 0) {
                        Text(
                            text = "$memberCount عضو",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 11.5.sp,
                            color = DofaatiColors.SlateMuted
                        )
                    }
                }
                Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFFEDE9FE)) {
                    Box(modifier = Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Chat,
                            contentDescription = null,
                            tint = Color(0xFF6D28D9),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
            if (preview.isEmpty()) {
                Text(
                    text = "لسه مفيش رسايل. افتح الشات وابدأ.",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = DofaatiColors.SlateMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                )
            } else {
                preview.forEach { (who, body) ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFFF1F5F9),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(shape = CircleShape, color = Color(0xFFDCFCE7)) {
                                Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = who.take(1),
                                        fontFamily = ReadexProFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = Color(0xFF15803D)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "$who: $body",
                                fontFamily = ReadexProFontFamily,
                                fontSize = 12.5.sp,
                                color = DofaatiColors.NavyInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}


/** رمز ولون المادة — من مجموعة أيقونات التطبيق، وكل مادة بلونها زي المرجع. */
internal data class SubjectVisual(
    val icon: androidx.compose.ui.graphics.vector.ImageVector?,
    val color: Color,
    val background: Color
)

internal fun subjectVisual(name: String): SubjectVisual {
    val n = name.trim()
    return when {
        n.contains("أحياء") || n.contains("احياء") ->
            SubjectVisual(Icons.Default.Biotech, Color(0xFF2563EB), Color(0xFFDBEAFE))
        n.contains("كيميا") ->
            SubjectVisual(Icons.Default.Science, Color(0xFFBE185D), Color(0xFFFCE7F3))
        n.contains("فيزيا") ->
            SubjectVisual(Icons.Default.Bolt, Color(0xFF0284C7), Color(0xFFE0F2FE))
        n.contains("جيولوج") ->
            SubjectVisual(Icons.Default.MenuBook, Color(0xFFB45309), Color(0xFFFEF3C7))
        n.contains("تربية وطنية") || n.contains("وطنية") ->
            SubjectVisual(Icons.Default.MenuBook, Color(0xFFB91C1C), Color(0xFFFEE2E2))
        n.contains("فرنس") ->
            SubjectVisual(null, Color(0xFF6D28D9), Color(0xFFEDE9FE))
        n.contains("عربي") || n.contains("انجليز") || n.contains("إنجليز") ->
            SubjectVisual(null, Color(0xFF15803D), Color(0xFFDCFCE7))
        else ->
            SubjectVisual(Icons.Default.MenuBook, DofaatiColors.RoyalBlue, DofaatiColors.RoyalBlueSoft)
    }
}

/** سطر آخر نشاط لكارت الدفعة في الهب — بيظهر بس لو عندنا وقت حقيقي من السيرفر. */
internal fun lastActivityLabel(atMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
    if (atMillis <= 0L) return ""
    val diff = (nowMillis - atMillis).coerceAtLeast(0L)
    val minutes = diff / 60_000L
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 2 -> "آخر نشاط دلوقتي"
        minutes < 60 -> "آخر نشاط من $minutes دقيقة"
        hours < 24 -> "آخر نشاط من $hours ساعة"
        days == 1L -> "آخر نشاط من يوم"
        days < 30 -> "آخر نشاط من $days يوم"
        else -> "آخر نشاط من $days يوم"
    }
}

/**
 * مدخل «طلبات الانضمام» جوه صفحة الدفعة نفسها.
 *
 * الطلبات كانت مدفونة جوه شاشة الشات كتان تاني، فالمشرف مكانش بيلاقيها،
 * والطالب يفضل معلّق. البطاقة دي بتظهر للمشرف بس لما يبقى فيه طلب معلّق.
 */
@Composable
private fun BatchPendingRequestsCard(pendingCount: Int, onOpen: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        border = BorderStroke(1.dp, DofaatiColors.BorderSoft),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .testTag("batch_requests_card")
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFEEF4FF)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PersonAdd,
                        contentDescription = null,
                        tint = DofaatiColors.RoyalBlue,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = "طلبات الانضمام",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = DofaatiColors.NavyInk
                    )
                    Text(
                        text = "${formatArabicDigits(pendingCount)} طلب مستني موافقتك",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = DofaatiColors.SlateMuted,
                        modifier = Modifier.testTag("batch_requests_badge")
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "افتح الطلبات",
                tint = DofaatiColors.SlateMuted,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
