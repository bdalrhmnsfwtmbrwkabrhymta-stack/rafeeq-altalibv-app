package com.example.ui.screens.admin

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.admin.ADMIN_DENIED_MESSAGE
import com.example.domain.admin.AdminBanEntry
import com.example.domain.admin.AdminChatSummary
import com.example.domain.admin.AdminDashboardStats
import com.example.domain.admin.AdminReportItem
import com.example.domain.admin.AdminRepository
import com.example.domain.admin.AdminSession
import com.example.domain.admin.AdminUserSummary
import com.example.domain.admin.ReportStatus
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Verified Admin Dashboard.
 * Displays 100% real Firestore data only:
 * - Real stats (users, chats, open reports) starting at 0 when empty
 * - All chats (Dofaat groups + Afkar Mutallim public chat + general chats) with search & message count
 * - Real-time Reports Inbox with Dismiss / Delete Message / Ban Sender actions
 * - Ban / Unban management over `bans/{uid}` and real `users`
 */
@Composable
fun AdminDashboardScreen(
    session: AdminSession,
    onSignOut: () -> Unit,
    onSessionRevoked: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember(context.applicationContext) {
        AdminRepository(context.applicationContext)
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var inspectingChat by remember { mutableStateOf<AdminChatSummary?>(null) }

    // Real Data State (never seeded with fake items)
    var stats by remember { mutableStateOf(AdminDashboardStats(0, 0, 0)) }
    var chats by remember { mutableStateOf<List<AdminChatSummary>>(emptyList()) }
    var reports by remember { mutableStateOf<List<AdminReportItem>>(emptyList()) }
    var bans by remember { mutableStateOf<List<AdminBanEntry>>(emptyList()) }
    var registeredUsers by remember { mutableStateOf<List<AdminUserSummary>>(emptyList()) }

    var isLoadingOverview by remember { mutableStateOf(true) }
    var dashboardError by remember { mutableStateOf<String?>(null) }
    var chatSearchQuery by remember { mutableStateOf("") }
    var userSearchQuery by remember { mutableStateOf("") }
    var showOnlyOpenReports by remember { mutableStateOf(true) }
    var isMutating by remember { mutableStateOf(false) }

    // Ban Reason Dialog Target
    var banDialogTarget by remember { mutableStateOf<Pair<String, String>?>(null) } // uid to displayName
    var banReasonInput by remember { mutableStateOf("") }

    fun handleAdminError(message: String?) {
        // كل مسارات اللوحة (١١ موضع) بتعدّي من هنا: نص الاستثناء الخام
        // وعنوان السيرفر مش بيوصلوا للواجهة.
        val clean = if (message == ADMIN_DENIED_MESSAGE) {
            ADMIN_DENIED_MESSAGE
        } else {
            val sanitized = com.hawas.study.dofaati.data.CloudErrorMessages.forThrowable(
                RuntimeException(message.orEmpty())
            )
            sanitized.takeIf { it.isNotBlank() && it != com.hawas.study.dofaati.data.CloudErrorMessages.UNKNOWN }
                ?: "تعذر تنفيذ العملية حاليًا."
        }
        dashboardError = clean
        if (clean == ADMIN_DENIED_MESSAGE) {
            onSessionRevoked()
        }
    }

    fun refreshAllData() {
        scope.launch {
            isLoadingOverview = true
            dashboardError = null
            try {
                repository.fetchDashboardStats()
                    .onSuccess { stats = it }
                    .onFailure { handleAdminError(it.localizedMessage) }
                repository.fetchAllChats()
                    .onSuccess { chats = it }
                    .onFailure { handleAdminError(it.localizedMessage) }
                repository.fetchRegisteredUsersWithBanState()
                    .onSuccess { registeredUsers = it }
                    .onFailure { handleAdminError(it.localizedMessage) }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                handleAdminError(t.localizedMessage ?: "تعذر تحميل بيانات اللوحة.")
            } finally {
                isLoadingOverview = false
            }
        }
    }

    LaunchedEffect(session.uid) {
        refreshAllData()
    }

    // Real-time Reports listener
    LaunchedEffect(session.uid, repository) {
        repository.observeReports()
            .catch { err -> handleAdminError(err.localizedMessage) }
            .collect { latest ->
                reports = latest
                stats = stats.copy(openReportsCount = latest.count { it.status == ReportStatus.OPEN })
            }
    }

    // Real-time Bans listener
    LaunchedEffect(session.uid, repository) {
        repository.observeBannedUsers()
            .catch { err -> handleAdminError(err.localizedMessage) }
            .collect { latest ->
                bans = latest
                val bannedSet = latest.map { it.uid }.toSet()
                registeredUsers = registeredUsers.map { user ->
                    user.copy(isBanned = user.uid in bannedSet)
                }
            }
    }

    // If inspecting a specific chat, render full-screen Chat Inspector
    inspectingChat?.let { targetChat ->
        AdminChatInspectorScreen(
            chat = targetChat,
            adminUid = session.uid,
            repository = repository,
            onBack = {
                inspectingChat = null
                refreshAllData()
            }
        )
        return
    }

    BackHandler(onBack = onSignOut)

    // Ban confirmation dialog
    banDialogTarget?.let { (targetUid, targetName) ->
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            AlertDialog(
                onDismissRequest = {
                    if (!isMutating) {
                        banDialogTarget = null
                        banReasonInput = ""
                    }
                },
                title = {
                    Text(
                        text = "حظر مستخدم من الإرسال",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "سيتم منع «$targetName» من إرسال الرسائل في جميع المحادثات فورًا عبر قواعد الأمان.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = banReasonInput,
                            onValueChange = { if (it.length <= 240) banReasonInput = it },
                            label = { Text("سبب الحظر (اختياري)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        enabled = !isMutating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        onClick = {
                            scope.launch {
                                isMutating = true
                                val res = repository.banUser(
                                    targetUid = targetUid,
                                    displayName = targetName,
                                    reason = banReasonInput.ifBlank { "مخالفة سياسة الاستخدام" },
                                    adminUid = session.uid
                                )
                                isMutating = false
                                res.onSuccess {
                                    banDialogTarget = null
                                    banReasonInput = ""
                                    Toast.makeText(context, "تم حظر المستخدم بنجاح", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    handleAdminError(err.localizedMessage)
                                }
                            }
                        },
                        modifier = Modifier.testTag("btn_confirm_admin_ban")
                    ) {
                        Text("تأكيد الحظر")
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !isMutating,
                        onClick = {
                            banDialogTarget = null
                            banReasonInput = ""
                        }
                    ) {
                        Text("إلغاء")
                    }
                }
            )
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 820.dp)
            ) {
                // Header
                Surface(
                    color = colorScheme.surface,
                    shadowElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(colorScheme.primary, colorScheme.tertiary)
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = "لوحة الإدارة",
                                    tint = colorScheme.onPrimary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "لوحة إدارة متعلم",
                                    style = typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = session.email.ifBlank { session.uid.take(14) },
                                    style = typography.labelSmall,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            IconButton(
                                onClick = { refreshAllData() },
                                enabled = !isLoadingOverview,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("btn_admin_refresh")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "تحديث البيانات",
                                    tint = colorScheme.primary
                                )
                            }

                            IconButton(
                                onClick = onSignOut,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("btn_admin_sign_out")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                    contentDescription = "تسجيل خروج الإدارة",
                                    tint = colorScheme.error
                                )
                            }
                        }

                        // Real Statistics Row (starts at 0 when empty)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AdminStatCard(
                                label = "المستخدمون",
                                count = stats.usersCount,
                                icon = Icons.Default.Group,
                                accent = colorScheme.primary,
                                modifier = Modifier.weight(1f).testTag("stat_admin_users")
                            )
                            AdminStatCard(
                                label = "المحادثات",
                                count = stats.chatsCount,
                                icon = Icons.Default.Forum,
                                accent = colorScheme.tertiary,
                                modifier = Modifier.weight(1f).testTag("stat_admin_chats")
                            )
                            AdminStatCard(
                                label = "بلاغات مفتوحة",
                                count = stats.openReportsCount,
                                icon = Icons.Default.Flag,
                                accent = colorScheme.error,
                                modifier = Modifier.weight(1f).testTag("stat_admin_open_reports")
                            )
                        }

                        // 3 Main Admin Tabs
                        TabRow(
                            selectedTabIndex = selectedTab,
                            containerColor = colorScheme.surface
                        ) {
                            Tab(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                text = {
                                    Text(
                                        "المحادثات (${chats.size})",
                                        fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag("tab_admin_chats")
                            )
                            Tab(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                text = {
                                    Text(
                                        "البلاغات (${stats.openReportsCount})",
                                        fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag("tab_admin_reports")
                            )
                            Tab(
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2 },
                                text = {
                                    Text(
                                        "الحظر (${bans.size})",
                                        fontWeight = if (selectedTab == 2) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag("tab_admin_bans")
                            )
                            Tab(
                                selected = selectedTab == 3,
                                onClick = { selectedTab = 3 },
                                text = {
                                    Text(
                                        "الدفعات",
                                        fontWeight = if (selectedTab == 3) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag("tab_admin_batches")
                            )
                            Tab(
                                selected = selectedTab == 4,
                                onClick = { selectedTab = 4 },
                                text = {
                                    Text(
                                        "الفيديوهات",
                                        fontWeight = if (selectedTab == 4) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag("tab_admin_videos")
                            )
                        }
                    }
                }

                // Error Banner
                AnimatedVisibility(visible = !dashboardError.isNullOrBlank()) {
                    Surface(
                        color = colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = "خطأ",
                                tint = colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = dashboardError.orEmpty(),
                                style = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { dashboardError = null },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "إغلاق",
                                    tint = colorScheme.onErrorContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                // Main Tab Content
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when (selectedTab) {
                        4 -> AdminVideosTab()

                        3 -> AdminBatchMembersTab(
                            serverBaseUrl = com.example.BuildConfig.SERVER_BASE_URL
                        )

                        0 -> AdminChatsTabContent(
                            chats = chats,
                            isLoading = isLoadingOverview,
                            searchQuery = chatSearchQuery,
                            onSearchChange = { chatSearchQuery = it },
                            onOpenChat = { inspectingChat = it }
                        )

                        1 -> AdminReportsTabContent(
                            reports = reports,
                            showOnlyOpen = showOnlyOpenReports,
                            isMutating = isMutating,
                            onToggleFilter = { showOnlyOpenReports = it },
                            onDismissReport = { report ->
                                scope.launch {
                                    isMutating = true
                                    val res = repository.dismissReport(report.id, session.uid)
                                    isMutating = false
                                    res.onSuccess {
                                        Toast.makeText(context, "تم تجاهل البلاغ", Toast.LENGTH_SHORT).show()
                                    }.onFailure { handleAdminError(it.localizedMessage) }
                                }
                            },
                            onDeleteReportedMessage = { report ->
                                scope.launch {
                                    isMutating = true
                                    val res = repository.resolveReportByDeletingMessage(report, session.uid)
                                    isMutating = false
                                    res.onSuccess {
                                        Toast.makeText(context, "تم حذف الرسالة وإغلاق البلاغ", Toast.LENGTH_SHORT).show()
                                    }.onFailure { handleAdminError(it.localizedMessage) }
                                }
                            },
                            onBanReportedSender = { report ->
                                scope.launch {
                                    isMutating = true
                                    val res = repository.resolveReportByBanningSender(report, session.uid)
                                    isMutating = false
                                    res.onSuccess {
                                        Toast.makeText(context, "تم حظر المرسل وإغلاق البلاغ", Toast.LENGTH_SHORT).show()
                                    }.onFailure { handleAdminError(it.localizedMessage) }
                                }
                            }
                        )

                        else -> AdminBansAndUsersTabContent(
                            bans = bans,
                            users = registeredUsers,
                            searchQuery = userSearchQuery,
                            isMutating = isMutating,
                            adminUid = session.uid,
                            onSearchChange = { userSearchQuery = it },
                            onRequestBan = { uid, name ->
                                banReasonInput = ""
                                banDialogTarget = uid to name
                            },
                            onUnban = { uid ->
                                scope.launch {
                                    isMutating = true
                                    val res = repository.unbanUser(uid)
                                    isMutating = false
                                    res.onSuccess {
                                        Toast.makeText(context, "تم فك الحظر عن المستخدم", Toast.LENGTH_SHORT).show()
                                    }.onFailure { handleAdminError(it.localizedMessage) }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminStatCard(
    label: String,
    count: Int,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.22f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "$count",
                style = typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = colorScheme.onSurface
            )
            Text(
                text = label,
                style = typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AdminChatsTabContent(
    chats: List<AdminChatSummary>,
    isLoading: Boolean,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onOpenChat: (AdminChatSummary) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val filtered = remember(chats, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) chats
        else chats.filter {
            it.name.contains(q, ignoreCase = true) || it.subtitle.contains(q, ignoreCase = true)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("ابحث باسم المحادثة أو الجروب...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colorScheme.surface,
                unfocusedContainerColor = colorScheme.surface
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("input_admin_search_chats")
        )

        when {
            isLoading && chats.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colorScheme.primary)
                }
            }

            filtered.isEmpty() -> {
                AdminEmptyPlaceholder(
                    icon = Icons.Default.Forum,
                    title = if (chats.isEmpty()) "لا توجد محادثات بعد" else "لا توجد نتائج مطابقة للبحث",
                    subtitle = if (chats.isEmpty()) {
                        "ستظهر هنا جميع جروبات «دفعات» ومحادثة «أفكار متعلم» تلقائيًا بمجرد إنشائها."
                    } else {
                        "جرّب البحث بكلمة أخرى."
                    }
                )
            }

            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { "${it.kind.name}_${it.id}" }) { chat ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colorScheme.surface,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            shadowElevation = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onOpenChat(chat) }
                                .testTag("admin_chat_row_${chat.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colorScheme.primaryContainer,
                                    modifier = Modifier.size(46.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(text = chat.emoji, fontSize = 22.sp)
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = chat.name,
                                        style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (chat.subtitle.isNotBlank()) {
                                        Text(
                                            text = chat.subtitle,
                                            style = typography.labelSmall,
                                            color = colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (chat.lastMessagePreview.isNotBlank()) {
                                        Text(
                                            text = chat.lastMessagePreview,
                                            style = typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colorScheme.primary.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = "${chat.messageCount} رسالة",
                                        style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.primary,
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
private fun AdminReportsTabContent(
    reports: List<AdminReportItem>,
    showOnlyOpen: Boolean,
    isMutating: Boolean,
    onToggleFilter: (Boolean) -> Unit,
    onDismissReport: (AdminReportItem) -> Unit,
    onDeleteReportedMessage: (AdminReportItem) -> Unit,
    onBanReportedSender: (AdminReportItem) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val visibleReports = remember(reports, showOnlyOpen) {
        if (showOnlyOpen) reports.filter { it.status == ReportStatus.OPEN } else reports
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = showOnlyOpen,
                onClick = { onToggleFilter(true) },
                label = { Text("البلاغات المفتوحة (${reports.count { it.status == ReportStatus.OPEN }})") }
            )
            FilterChip(
                selected = !showOnlyOpen,
                onClick = { onToggleFilter(false) },
                label = { Text("كل البلاغات (${reports.size})") }
            )
        }

        if (visibleReports.isEmpty()) {
            AdminEmptyPlaceholder(
                icon = Icons.Default.CheckCircle,
                title = if (showOnlyOpen) "لا توجد بلاغات مفتوحة حاليًا" else "لا توجد بلاغات مسجلة بعد",
                subtitle = "عند قيام أي مستخدم بالإبلاغ عن رسالة في «دفعات» أو «أفكار متعلم»، ستظهر هنا فورًا للمراجعة."
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(visibleReports, key = { it.id }) { report ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (report.status == ReportStatus.OPEN) colorScheme.error.copy(alpha = 0.35f)
                            else colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_report_card_${report.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = colorScheme.errorContainer
                                ) {
                                    Text(
                                        text = report.reason,
                                        style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = when (report.status) {
                                        ReportStatus.OPEN -> colorScheme.primaryContainer
                                        ReportStatus.RESOLVED -> Color(0xFF10B981).copy(alpha = 0.16f)
                                        ReportStatus.DISMISSED -> colorScheme.surfaceVariant
                                    }
                                ) {
                                    Text(
                                        text = report.status.labelAr,
                                        style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Text(
                                text = "المحادثة: ${report.chatName} • المرسِل: ${report.reportedName}",
                                style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = "المبلِّغ: ${report.reporterName} • ${formatAdminDateTime(report.createdAtMillis)}",
                                style = typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = report.messageText,
                                    style = typography.bodySmall,
                                    color = colorScheme.onSurface,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }

                            if (report.status == ReportStatus.OPEN) {
                                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        enabled = !isMutating,
                                        onClick = { onDismissReport(report) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("btn_dismiss_report_${report.id}")
                                    ) {
                                        Text("تجاهل البلاغ", style = typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                                    }

                                    Button(
                                        enabled = !isMutating,
                                        onClick = { onDeleteReportedMessage(report) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colorScheme.primary,
                                            contentColor = colorScheme.onPrimary
                                        ),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("btn_delete_reported_msg_${report.id}")
                                    ) {
                                        Text("حذف الرسالة", style = typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                                    }

                                    Button(
                                        enabled = !isMutating,
                                        onClick = { onBanReportedSender(report) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colorScheme.error,
                                            contentColor = colorScheme.onError
                                        ),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("btn_ban_reported_sender_${report.id}")
                                    ) {
                                        Text("حظر المرسل", style = typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                                    }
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
private fun AdminBansAndUsersTabContent(
    bans: List<AdminBanEntry>,
    users: List<AdminUserSummary>,
    searchQuery: String,
    isMutating: Boolean,
    adminUid: String,
    onSearchChange: (String) -> Unit,
    onRequestBan: (uid: String, displayName: String) -> Unit,
    onUnban: (uid: String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val filteredUsers = remember(users, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) users
        else users.filter {
            it.displayName.contains(q, ignoreCase = true) ||
                it.email.contains(q, ignoreCase = true) ||
                it.uid.contains(q, ignoreCase = true)
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text(
                text = "المستخدمون المحظورون من الإرسال (${bans.size})",
                style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = colorScheme.onSurface
            )
        }

        if (bans.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colorScheme.surface,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "لا يوجد أي مستخدم محظور حاليًا.",
                        style = typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(bans, key = { "ban_${it.uid}" }) { entry ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colorScheme.errorContainer.copy(alpha = 0.3f),
                    border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Block,
                            contentDescription = null,
                            tint = colorScheme.error,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.displayName.ifBlank { entry.uid.take(14) },
                                style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = entry.reason.ifBlank { "محظور من الإرسال" },
                                style = typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "UID: ${entry.uid.take(16)} • ${formatAdminDateTime(entry.bannedAtMillis)}",
                                style = typography.labelSmall,
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                        OutlinedButton(
                            enabled = !isMutating,
                            onClick = { onUnban(entry.uid) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("btn_unban_${entry.uid}")
                        ) {
                            Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("فك الحظر", style = typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "المستخدمون المسجلون (${users.size})",
                style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("ابحث بالاسم أو البريد...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (filteredUsers.isEmpty()) {
            item {
                Text(
                    text = if (users.isEmpty()) "لا يوجد مستخدمون مسجلون بعد." else "لا توجد نتائج مطابقة.",
                    style = typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    textAlign = TextAlign.Center
                )
            }
        } else {
            items(filteredUsers, key = { "usr_${it.uid}" }) { user ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colorScheme.surface,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = user.displayName,
                                style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = colorScheme.onSurface
                            )
                            if (user.email.isNotBlank()) {
                                Text(
                                    text = user.email,
                                    style = typography.labelSmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (user.uid != adminUid) {
                            if (user.isBanned) {
                                OutlinedButton(
                                    enabled = !isMutating,
                                    onClick = { onUnban(user.uid) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("فك الحظر", style = typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                                }
                            } else {
                                Button(
                                    enabled = !isMutating,
                                    onClick = { onRequestBan(user.uid, user.displayName) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colorScheme.errorContainer,
                                        contentColor = colorScheme.onErrorContainer
                                    ),
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("حظر", style = typography.labelSmall.copy(fontWeight = FontWeight.Bold))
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
internal fun AdminEmptyPlaceholder(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = colorScheme.primaryContainer,
            modifier = Modifier.size(68.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = title,
            style = typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = typography.bodySmall,
            color = colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

internal fun formatAdminDateTime(millis: Long): String {
    if (millis <= 0L) return "—"
    return SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(millis))
}
