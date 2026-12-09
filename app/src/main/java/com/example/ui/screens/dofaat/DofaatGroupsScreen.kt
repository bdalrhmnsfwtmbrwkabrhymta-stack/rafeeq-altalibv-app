package com.example.ui.screens.dofaat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.dofaat.DofaatCatalog
import com.example.domain.dofaat.DofaatFirestoreRepository
import com.example.domain.dofaat.DofaatGroup
import com.example.domain.dofaat.DofaatLocalGuestRepository
import com.example.domain.dofaat.DofaatRepository
import com.example.ui.MainViewModel
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@Composable
fun DofaatHostScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit,
    onFullScreenChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val firebaseUser by viewModel.firebaseUser.collectAsState()
    val userSettings by viewModel.userSettings.collectAsState()
    val isGuestMode by viewModel.isGuestMode.collectAsState()
    val isDebugGuest = com.example.BuildConfig.DEBUG && isGuestMode

    val repository: DofaatRepository = remember(context.applicationContext, isDebugGuest) {
        if (isDebugGuest) {
            DofaatLocalGuestRepository.instance
        } else {
            DofaatFirestoreRepository(context.applicationContext)
        }
    }

    val currentUid = if (isDebugGuest) {
        DofaatLocalGuestRepository.GUEST_UID
    } else {
        firebaseUser?.uid?.takeIf { it.isNotBlank() }
    }
    val currentUserName = remember(isDebugGuest, userSettings.userName, firebaseUser?.displayName) {
        if (isDebugGuest) {
            userSettings.userName.takeIf { it.isNotBlank() && it != "الطالب المثالي" }
                ?: DofaatLocalGuestRepository.GUEST_DISPLAY_NAME
        } else {
            userSettings.userName.takeIf { it.isNotBlank() && it != "الطالب المثالي" }
                ?: firebaseUser?.displayName?.takeIf { it.isNotBlank() }
                ?: "طالب مُتعلِّم"
        }
    }

    var groups by remember { mutableStateOf<List<DofaatGroup>>(emptyList()) }
    var isLoadingGroups by remember { mutableStateOf(true) }
    var groupsError by remember { mutableStateOf<String?>(null) }
    var activeGroupId by rememberSaveable { mutableStateOf<String?>(null) }

    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var showJoinDialog by rememberSaveable { mutableStateOf(false) }
    var isMutating by remember { mutableStateOf(false) }
    var dialogError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activeGroupId) {
        onFullScreenChanged(activeGroupId != null)
    }
    DisposableEffect(Unit) {
        onDispose { onFullScreenChanged(false) }
    }

    // Real-time listener (Firestore in normal mode; local in-memory demo data in debug guest mode)
    LaunchedEffect(currentUid, repository) {
        if (currentUid.isNullOrBlank()) {
            groups = emptyList()
            isLoadingGroups = false
            groupsError = "يرجى تسجيل الدخول لعرض جروباتك في قسم دفعات."
            return@LaunchedEffect
        }
        isLoadingGroups = true
        groupsError = null
        repository.observeMyGroups(currentUid)
            .catch { err ->
                isLoadingGroups = false
                groupsError = err.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "تعذر تحميل جروباتك من Firebase حالياً."
            }
            .collect { latest ->
                groups = latest
                isLoadingGroups = false
                groupsError = null
            }
    }

    val selectedGroup = remember(activeGroupId, groups) {
        activeGroupId?.let { id -> groups.firstOrNull { it.id == id } }
    }

    if (selectedGroup != null && currentUid != null) {
        DofaatGroupChatScreen(
            group = selectedGroup,
            currentUid = currentUid,
            currentUserName = currentUserName,
            repository = repository,
            onBack = { activeGroupId = null },
            onGroupLeft = { activeGroupId = null }
        )
        return
    }

    BackHandler(onBack = onNavigateBack)

    if (showCreateDialog) {
        CreateDofaatGroupDialog(
            isLoading = isMutating,
            errorMessage = dialogError,
            onDismiss = {
                if (!isMutating) {
                    dialogError = null
                    showCreateDialog = false
                }
            },
            onCreate = { name, description, emoji, colorHex ->
                scope.launch {
                    isMutating = true
                    dialogError = null
                    val res = repository.createGroup(
                        name = name,
                        description = description,
                        emoji = emoji,
                        accentColorHex = colorHex,
                        creatorName = currentUserName
                    )
                    isMutating = false
                    res.onSuccess { created ->
                        showCreateDialog = false
                        dialogError = null
                        copyInviteCodeToClipboard(context, created.inviteCode)
                        Toast.makeText(
                            context,
                            "تم إنشاء الجروب بنجاح! كود الدعوة (${created.inviteCode}) تم نسخه",
                            Toast.LENGTH_LONG
                        ).show()
                        activeGroupId = created.id
                    }.onFailure { err ->
                        dialogError = err.localizedMessage ?: "تعذر إنشاء الجروب حالياً."
                    }
                }
            }
        )
    }

    if (showJoinDialog) {
        JoinDofaatGroupDialog(
            isLoading = isMutating,
            errorMessage = dialogError,
            onDismiss = {
                if (!isMutating) {
                    dialogError = null
                    showJoinDialog = false
                }
            },
            onJoin = { inviteCode ->
                scope.launch {
                    isMutating = true
                    dialogError = null
                    val res = repository.joinGroupByInviteCode(
                        rawInviteCode = inviteCode,
                        memberName = currentUserName
                    )
                    isMutating = false
                    res.onSuccess { joined ->
                        showJoinDialog = false
                        dialogError = null
                        Toast.makeText(context, "تم انضمامك إلى «${joined.name}» بنجاح", Toast.LENGTH_SHORT).show()
                        activeGroupId = joined.id
                    }.onFailure { err ->
                        dialogError = err.localizedMessage ?: "كود الدعوة غير صحيح أو تعذر الانضمام."
                    }
                }
            }
        )
    }

    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.background)
                .statusBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_dofaat_back_home")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "العودة للرئيسية",
                            tint = colorScheme.onBackground
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "دفعات",
                            style = typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = colorScheme.onBackground
                        )
                        Text(
                            text = if (isDebugGuest) {
                                "وضع الضيف المحلي • محفوظ على جهازك فقط"
                            } else {
                                "الجروبات بتاعتي • شات نصي وصوتي"
                            },
                            style = typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colorScheme.primaryContainer,
                        modifier = Modifier.padding(start = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Groups,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "${groups.size}",
                                style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                // Quick Actions: Create Group & Join by Code
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            dialogError = null
                            showCreateDialog = true
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.primary,
                            contentColor = colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .testTag("btn_dofaat_create_group")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "إنشاء جروب",
                            style = typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            dialogError = null
                            showJoinDialog = true
                        },
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.2.dp, colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .testTag("btn_dofaat_join_group")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "انضمام بكود",
                            style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Error Banner if any
                AnimatedVisibility(visible = !groupsError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = "تنبيه",
                                tint = colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = groupsError.orEmpty(),
                                style = typography.bodySmall,
                                color = colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                Text(
                    text = "الجروبات بتاعتي",
                    style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                )

                // Groups List or Loading / Empty State
                when {
                    isLoadingGroups -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(color = colorScheme.primary)
                                Text(
                                    text = "جاري تحميل جروباتك...",
                                    style = typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    groups.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = colorScheme.surface,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = colorScheme.primaryContainer,
                                        modifier = Modifier.size(72.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.GroupAdd,
                                                contentDescription = "لا توجد جروبات",
                                                tint = colorScheme.primary,
                                                modifier = Modifier.size(34.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        text = "لسه مفيش جروبات — اعمل جروب أو انضم بكود",
                                        style = typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "أنشئ جروب لدفعتك وشارك كود الدعوة مع زملائك، أو أدخل كود دعوة للانضمام.",
                                        style = typography.bodySmall.copy(lineHeight = 20.sp),
                                        color = colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 4.dp,
                                bottom = 110.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(groups, key = { it.id }) { group ->
                                DofaatGroupCard(
                                    group = group,
                                    isAdmin = group.isAdmin(currentUid),
                                    onOpenChat = { activeGroupId = group.id },
                                    onCopyInviteCode = {
                                        copyInviteCodeToClipboard(context, group.inviteCode)
                                        Toast.makeText(
                                            context,
                                            "تم نسخ كود الدعوة: ${group.inviteCode}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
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
private fun DofaatGroupCard(
    group: DofaatGroup,
    isAdmin: Boolean,
    onOpenChat: () -> Unit,
    onCopyInviteCode: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val accent = remember(group.accentColorHex, colorScheme.primary) {
        parseHexColor(group.accentColorHex, colorScheme.primary)
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenChat)
            .testTag("card_dofaat_group_${group.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Emoji + Group Accent Squircle
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = accent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.30f)),
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(text = group.emoji, fontSize = 26.sp)
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = group.name,
                        style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isAdmin) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = accent.copy(alpha = 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = "أدمن",
                                    tint = accent,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "أدمن",
                                    style = typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    ),
                                    color = accent
                                )
                            }
                        }
                    }
                }

                val subtitle = group.lastMessagePreview.ifBlank {
                    group.description.ifBlank { "اضغط للدخول إلى شات الجروب" }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "${group.memberCount} عضو",
                            style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colorScheme.primaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onCopyInviteCode)
                            .testTag("btn_copy_code_${group.inviteCode}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "نسخ كود الدعوة",
                                tint = colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "كود: ${group.inviteCode}",
                                style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateDofaatGroupDialog(
    isLoading: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onCreate: (name: String, description: String, emoji: String, colorHex: String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var selectedEmoji by rememberSaveable { mutableStateOf(DofaatCatalog.emojis.first()) }
    var selectedColorHex by rememberSaveable { mutableStateOf(DofaatCatalog.colorOptions.first().hex) }

    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AlertDialog(
            onDismissRequest = onDismiss,
            shape = RoundedCornerShape(24.dp),
            containerColor = colorScheme.surface,
            title = {
                Text(
                    text = "إنشاء جروب جديد",
                    style = typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.onSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 80) name = it },
                        label = { Text("اسم الجروب *") },
                        placeholder = { Text("أدخل اسم الجروب") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_dofaat_group_name")
                    )

                    OutlinedTextField(
                        value = description,
                        onValueChange = { if (it.length <= 240) description = it },
                        label = { Text("وصف قصير (اختياري)") },
                        placeholder = { Text("مراجعة، ملخصات، وحل أسئلة مع بعض") },
                        maxLines = 2,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_dofaat_group_desc")
                    )

                    Text(
                        text = "إيموجي الجروب",
                        style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DofaatCatalog.emojis.forEach { emoji ->
                            val isSelected = emoji == selectedEmoji
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                                border = if (isSelected) BorderStroke(1.5.dp, colorScheme.primary) else null,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedEmoji = emoji }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(text = emoji, fontSize = 20.sp)
                                }
                            }
                        }
                    }

                    Text(
                        text = "لون الجروب",
                        style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DofaatCatalog.colorOptions.forEach { option ->
                            val color = parseHexColor(option.hex, colorScheme.primary)
                            val isSelected = option.hex == selectedColorHex
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(2.5.dp, colorScheme.onSurface, CircleShape)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .clickable { selectedColorHex = option.hex },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = option.labelAr,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (!errorMessage.isNullOrBlank()) {
                        Text(
                            text = errorMessage,
                            style = typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onCreate(name, description, selectedEmoji, selectedColorHex) },
                    enabled = !isLoading && name.trim().length >= 2,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_confirm_create_dofaat_group")
                ) {
                    Text(if (isLoading) "جاري الإنشاء..." else "إنشاء الجروب", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isLoading,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
private fun JoinDofaatGroupDialog(
    isLoading: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onJoin: (String) -> Unit
) {
    var codeInput by rememberSaveable { mutableStateOf("") }
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AlertDialog(
            onDismissRequest = onDismiss,
            shape = RoundedCornerShape(24.dp),
            containerColor = colorScheme.surface,
            title = {
                Text(
                    text = "انضمام بكود الدعوة",
                    style = typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.onSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "أدخل كود الدعوة المكوّن من 6 حروف أو أرقام للانضمام فوراً إلى الجروب.",
                        style = typography.bodySmall.copy(lineHeight = 20.sp),
                        color = colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { raw ->
                            val filtered = raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(6)
                            codeInput = filtered
                        },
                        label = { Text("كود الدعوة (6 حروف)") },
                        placeholder = { Text("أدخل كود الدعوة المكون من 6 أحرف") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_dofaat_invite_code")
                    )
                    if (!errorMessage.isNullOrBlank()) {
                        Text(
                            text = errorMessage,
                            style = typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onJoin(codeInput) },
                    enabled = !isLoading && codeInput.length == 6,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_confirm_join_dofaat_group")
                ) {
                    Text(if (isLoading) "جاري الانضمام..." else "انضمام الآن", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isLoading,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("إلغاء")
                }
            }
        )
    }
}

internal fun copyInviteCodeToClipboard(context: Context, code: String) {
    runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Dofaat Invite Code", code))
    }
}
