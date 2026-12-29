package com.hawas.study.dofaati.ui.screens

import android.Manifest
import android.app.Application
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
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.MutableStateFlow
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.domain.call.CallState
import com.example.domain.call.CallViewModel
import com.example.ui.theme.ReadexProFontFamily
import com.hawas.study.dofaati.DofaatiViewModel
import com.hawas.study.dofaati.data.CloudMember
import com.hawas.study.dofaati.models.DofaatiChatMessage
import com.hawas.study.dofaati.ui.theme.DofaatiAdaptiveScreenContainer
import com.hawas.study.dofaati.ui.theme.DofaatiAudioWaveform
import com.hawas.study.dofaati.ui.theme.DofaatiCard
import com.hawas.study.dofaati.ui.theme.DofaatiColors
import com.hawas.study.dofaati.ui.theme.DofaatiLtrText
import com.hawas.study.dofaati.ui.theme.DofaatiRoyalBlueHeader
import com.hawas.study.dofaati.ui.theme.formatDurationLtr

@Composable
fun BatchChatAndAdminContainerScreen(viewModel: DofaatiViewModel) {
    var selectedSubPane by remember { mutableIntStateOf(0) } // 0 = Chat, 1 = Admin Requests
    val batches by viewModel.batches.collectAsStateWithLifecycle()
    val activeBatchId by viewModel.activeBatchId.collectAsStateWithLifecycle()
    val activeBatch = remember(batches, activeBatchId) {
        batches.firstOrNull { it.id == activeBatchId } ?: batches.firstOrNull()
    }
    // كارت «طلبات الانضمام» في صفحة الدفعة بيفتح التاب ده على طول.
    val wantAdminPane by viewModel.openAdminPane.collectAsStateWithLifecycle()
    LaunchedEffect(wantAdminPane) {
        if (wantAdminPane) {
            selectedSubPane = 1
            viewModel.consumeAdminPane()
        }
    }

    DofaatiAdaptiveScreenContainer(
        useSafeDrawing = false,
        landscapeLeftWeight = 0.55f,
        portraitContent = {
            Column(modifier = Modifier.fillMaxSize()) {
                if (selectedSubPane == 0) {
                    BatchChatScreen(
                        viewModel = viewModel,
                        onSwitchToAdmin = { selectedSubPane = 1 }
                    )
                } else {
                    DofaatiJoinRequestsScreen(
                        viewModel = viewModel,
                        batchId = activeBatch?.id.orEmpty(),
                        batchTitle = activeBatch?.name.orEmpty(),
                        onBack = { selectedSubPane = 0 }
                    )
                }
            }
        },
        landscapeLeftPane = {
            BatchChatScreen(
                viewModel = viewModel,
                onSwitchToAdmin = { selectedSubPane = 1 }
            )
        },
        landscapeRightPane = {
            DofaatiJoinRequestsScreen(
                viewModel = viewModel,
                batchId = activeBatch?.id.orEmpty(),
                batchTitle = activeBatch?.name.orEmpty(),
                onBack = { selectedSubPane = 0 }
            )
        }
    )
}

@Composable
fun BatchChatScreen(
    viewModel: DofaatiViewModel,
    onSwitchToAdmin: () -> Unit = {}
) {
    val context = LocalContext.current
    val batches by viewModel.batches.collectAsStateWithLifecycle()
    val activeBatchId by viewModel.activeBatchId.collectAsStateWithLifecycle()
    // لما الدفعة المفتوحة تتشال من السيرفر، الـViewModel بيصفّر activeBatchId.
    // الـfallback القديم (`?: batches.firstOrNull()`) كان بيفتح **أول دفعة في
    // القايمة** بدل ما يقفل الشاشة — فالمستخدم يفضل «جوّه الدفعة» وهي اتشالت
    // (FAIL في رن #7). دلوقتي: activeBatchId فاضي = أول دفعة (أول فتح)،
    // وactiveBatchId مش فاضي ودفعته مش موجودة = الشاشة تقفل (batch = null).
    val batch = remember(batches, activeBatchId) {
        val active = activeBatchId.orEmpty()
        if (active.isBlank()) batches.firstOrNull()
        else batches.firstOrNull { it.id == active }
    }
    val allMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val messages = remember(allMessages, batch) {
        if (batch == null) emptyList() else allMessages.filter { it.batchId == batch.id }
    }
    val replyingTo by viewModel.replyingToMessage.collectAsStateWithLifecycle()
    val playingAudioId by viewModel.playingAudioId.collectAsStateWithLifecycle()
    var muteRevision by remember { mutableIntStateOf(0) }
    val progressFraction by viewModel.audioProgressFraction.collectAsStateWithLifecycle()
    val isRecording by viewModel.isRecordingVoice.collectAsStateWithLifecycle()
    // عدد الطلبات من السيرفر. قبل كده كان بيتقرا من قاعدة الجهاز
    // (localStore.observeJoinRequests)، واللي بيغذيها من السيرفر مكانش بيتنادى
    // من أي مكان — فالتاب فضل «الطلبات (٠)» والطلب الحقيقي مختفي.
    val pendingCount by viewModel.pendingCloudRequests.collectAsStateWithLifecycle()

    var inputMessage by remember { mutableStateOf("") }
    var showEditNoticeDialog by remember { mutableStateOf(false) }
    // تاب واحد بس: شات الدفعة المشترك. الشات المحلي اتشال خلاص.
    val isCloudCohortMode = true

    val cloudMembers by viewModel.cloudMembers.collectAsStateWithLifecycle()
    val callViewModel: CallViewModel = viewModel(
        factory = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(
            context.applicationContext as Application
        )
    )
    val callUiState by callViewModel.uiState.collectAsStateWithLifecycle()
    var showCallMemberPicker by remember { mutableStateOf(false) }
    var pendingCallTarget by remember { mutableStateOf<CloudMember?>(null) }
    var pendingAcceptIncoming by remember { mutableStateOf(false) }

    // القعدة الجماعية (٣–٦ أفراد) — mesh عبر مكالمات الغرف في السيرفر.
    var roomCallController by remember { mutableStateOf<com.example.domain.call.RoomCallController?>(null) }
    val roomCallFlow = remember { MutableStateFlow(com.example.domain.call.RoomCallController.State()) }
    val roomCallState by roomCallFlow.collectAsStateWithLifecycle()
    var pendingRoomStart by remember { mutableStateOf(false) }
    var pendingJoinCall by remember { mutableStateOf<Pair<String, String>?>(null) }
    val groupRing by com.example.domain.call.GroupCallBus.ring.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        val uid = viewModel.cloud.currentUid.orEmpty()
        if (uid.isBlank()) return@LaunchedEffect
        val client = runCatching {
            com.example.domain.call.RoomCallController.signalingClient(context)
        }.getOrNull() ?: return@LaunchedEffect
        val controller = com.example.domain.call.RoomCallController(
            appContext = context.applicationContext,
            signaling = client,
            myUid = uid,
            myName = ""
        )
        roomCallController = controller
        controller.state.collect { roomCallFlow.value = it }
    }

    LaunchedEffect(batch?.id) {
        viewModel.watchCloudMembers(batch?.id)
        viewModel.watchPendingRequests(batch?.id)
    }
    LaunchedEffect(cloudMembers) {
        callViewModel.setPeerNameLookup { uid ->
            cloudMembers.firstOrNull { it.uid == uid }?.displayName
        }
    }
    DisposableEffect(Unit) {
        callViewModel.startIncomingWatcher()
        onDispose { callViewModel.stopIncomingWatcher() }
    }

    // القعدة الجماعية لسه تحت التجربة: أي عطل (class ناقص، مكتبة native، أي
    // استثناء) بيظهر كرسالة، وممنوع يسقّط التطبيق.
    fun startRoomCallSafely(batchId: String) {
        try {
            val controller = roomCallController
            if (controller == null) {
                android.widget.Toast.makeText(context, "القعدة الجماعية لسه تحت التجربة", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                controller.start(batchId)
            }
        } catch (t: Throwable) {
            android.util.Log.e("RoomCall", "startRoomCall فشل", t)
            android.widget.Toast.makeText(context, "القعدة الجماعية لسه تحت التجربة", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    fun joinRoomCallSafely(callId: String, roomId: String) {
        try {
            val controller = roomCallController
            if (controller == null) {
                android.widget.Toast.makeText(context, "القعدة الجماعية لسه تحت التجربة", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                controller.join(callId, roomId)
            }
        } catch (t: Throwable) {
            android.util.Log.e("RoomCall", "joinRoomCall فشل", t)
            android.widget.Toast.makeText(context, "القعدة الجماعية لسه تحت التجربة", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    val callAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (pendingJoinCall != null) {
                val (cid, rid) = pendingJoinCall!!
                pendingJoinCall = null
                joinRoomCallSafely(cid, rid.ifBlank { batch?.id.orEmpty() })
            } else if (pendingRoomStart) {
                pendingRoomStart = false
                batch?.let { b -> startRoomCallSafely(b.id) }
            } else if (pendingAcceptIncoming) {
                pendingAcceptIncoming = false
                callViewModel.acceptIncomingCall()
            } else {
                val target = pendingCallTarget
                pendingCallTarget = null
                val b = batch
                if (target != null && b != null) {
                    callViewModel.startCall(
                        room = b.id,
                        peerUid = target.uid,
                        peerName = target.displayName
                    )
                }
            }
        } else {
            pendingCallTarget = null
            pendingAcceptIncoming = false
            pendingRoomStart = false
            pendingJoinCall = null
            viewModel.showMessage("صلاحية الميكروفون مطلوبة للمكالمة الصوتية")
        }
    }
    val askCallAudioPermissionLauncher = com.example.ui.components.permissionWithDisclosure(callAudioPermissionLauncher, android.Manifest.permission.RECORD_AUDIO)

    fun startCallWithPermission(target: CloudMember) {
        val b = batch ?: return
        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            callViewModel.startCall(room = b.id, peerUid = target.uid, peerName = target.displayName)
        } else {
            pendingCallTarget = target
            askCallAudioPermissionLauncher()
        }
    }

    fun joinRoomCallWithPermission(callId: String, roomId: String) {
        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            joinRoomCallSafely(callId, roomId.ifBlank { batch?.id.orEmpty() })
        } else {
            pendingJoinCall = callId to roomId
            askCallAudioPermissionLauncher()
        }
    }

    fun startRoomCallWithPermission() {
        val b = batch ?: return
        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            startRoomCallSafely(b.id)
        } else {
            pendingRoomStart = true
            askCallAudioPermissionLauncher()
        }
    }

    fun acceptCallWithPermission() {
        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            callViewModel.acceptIncomingCall()
        } else {
            pendingAcceptIncoming = true
            askCallAudioPermissionLauncher()
        }
    }

    // item zero: the incoming-call notification's accept action lands here
    LaunchedEffect(Unit) {
        // singleTop: النية بتتحدّث على الـActivity من غير ما الكومبوزابل يتعمل من جديد،
        // فبنراجعها باستمرار طول ما الشاشة مفتوحة بدل ما نقراها مرة واحدة.
        while (true) {
            val activity = context as? android.app.Activity
            val intent = activity?.intent
            if (intent != null &&
                intent.getBooleanExtra(
                    com.example.notifications.IncomingCallService.EXTRA_CALL_ACCEPT,
                    false
                )
            ) {
                intent.removeExtra(com.example.notifications.IncomingCallService.EXTRA_CALL_ACCEPT)
                acceptCallWithPermission()
                // the banner and the ringtone stop as soon as it is answered in the app
                com.example.notifications.IncomingCallService.cancelRinging(context)
            }
            kotlinx.coroutines.delay(300)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.toggleVoiceRecording(hasMicPermission = granted)
    }
    val askMicPermissionLauncher = com.example.ui.components.permissionWithDisclosure(micPermissionLauncher, android.Manifest.permission.RECORD_AUDIO)

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DofaatiColors.Background)
            .navigationBarsPadding()
            .testTag("batch_chat_screen")
    ) {
        DofaatiRoyalBlueHeader(
            title = "شات الدفعة",
            onNavigateBack = { viewModel.navigateBack() },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (batch != null) {
                        val muted = remember(batch.id, muteRevision) {
                            com.example.notifications.BatchMute.isMuted(context, batch.id)
                        }
                        IconButton(
                            onClick = {
                                com.example.notifications.BatchMute
                                    .setMuted(context, batch.id, !muted)
                                muteRevision++
                            },
                            modifier = Modifier.testTag("btn_toggle_batch_mute")
                        ) {
                            Icon(
                                imageVector = if (muted) Icons.Default.NotificationsOff
                                else Icons.Default.Notifications,
                                contentDescription = if (muted) "إلغاء كتم الدفعة" else "كتم إشعارات الدفعة",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (batch != null) {
                        // القعدة الجماعية: زر مستقل جانب زر المكالمة ١:١ — الزر
                        // القديم بيفتح اختيار عضو واحد، والده كان بيخلّي «القعدة
                        // الجماعية» مفيش ليها أي مدخل في الواجهة خالص.
                        IconButton(
                            onClick = { startRoomCallWithPermission() },
                            modifier = Modifier.testTag("btn_start_batch_room_call")
                        ) {
                            Icon(
                                imageVector = androidx.compose.material.icons.Icons.Default.Group,
                                contentDescription = "قعدة جماعية",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { showCallMemberPicker = true },
                            modifier = Modifier.testTag("btn_start_batch_call")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = "مكالمة صوتية",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (batch?.isAdmin == true) {
                        TextButton(
                            onClick = onSwitchToAdmin,
                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                            modifier = Modifier.testTag("btn_switch_to_admin_panel")
                        ) {
                            Icon(Icons.Default.ManageAccounts, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "الطلبات ($pendingCount)",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            },
            testTag = "batch_chat_header"
        )

        if (batch == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                DofaatiCard {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "لا توجد دفعة محددة",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = DofaatiColors.NavyInk
                        )
                        Text(
                            text = "انت مش عضو في دفعة لسه — أنشئ دفعة أو اطلب الانضمام من البحث أو بكود الدفعة.",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 13.sp,
                            color = DofaatiColors.SlateMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            return@Column
        }

        if (isCloudCohortMode) {
            DofaatiCloudCohortChatPanel(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                cohortId = batch.id
            )
            return@Column
        }

        if (batch.pinnedNotice.isNotBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .clickable { showEditNoticeDialog = true }
                    .testTag("chat_pinned_orange_banner"),
                shape = RoundedCornerShape(24.dp),
                color = DofaatiColors.PinnedOrange,
                shadowElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Campaign, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = batch.pinnedNotice,
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = Color.White
                        )
                    }
                    Icon(Icons.Default.Edit, contentDescription = "تعديل التنبيه", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        } else {
            TextButton(
                onClick = { showEditNoticeDialog = true },
                modifier = Modifier
                    .padding(horizontal = 14.dp, vertical = 2.dp)
                    .align(Alignment.End)
            ) {
                Icon(Icons.Default.Campaign, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("تثبيت تنبيه للدفعة", fontFamily = ReadexProFontFamily, fontSize = 12.sp)
            }
        }

        if (messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "لا توجد رسائل بعد — ابدأ المحادثة أو أرسل تسجيلًا صوتيًا حقيقيًا لزملائك.",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 13.5.sp,
                    color = DofaatiColors.SlateMuted,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    ChatMessageBubble(
                        message = msg,
                        isPlaying = playingAudioId == msg.id,
                        progressFraction = if (playingAudioId == msg.id) progressFraction else 0f,
                        onPlayToggle = { viewModel.toggleAudioPlayback(msg.id, msg.audioUri) },
                        onReply = { viewModel.setReplyMessage(msg) },
                        onReact = { emoji -> viewModel.toggleMessageReaction(msg.id, emoji) }
                    )
                }
            }
        }

        if (replyingTo != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                color = DofaatiColors.RoyalBlueSoft
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "رد على ${replyingTo!!.senderName}: ${replyingTo!!.text}",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = DofaatiColors.RoyalBlueDark,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.setReplyMessage(null) }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "إلغاء الرد", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color.White,
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputMessage,
                    onValueChange = { inputMessage = it },
                    placeholder = {
                        Text(
                            text = if (isRecording) "جاري تسجيل رسالة صوتية..." else "اكتب رسالة للدفعة...",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 13.sp
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input")
                )

                FilledIconButton(
                    onClick = {
                        val hasPerm = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPerm) {
                            viewModel.toggleVoiceRecording(hasMicPermission = true)
                        } else {
                            askMicPermissionLauncher()
                        }
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isRecording) DofaatiColors.RedAlert else DofaatiColors.RoyalBlueSoft,
                        contentColor = if (isRecording) Color.White else DofaatiColors.RoyalBlue
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("chat_mic_button")
                ) {
                    Icon(
                        imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = if (isRecording) "إيقاف وإرسال التسجيل" else "تسجيل صوتي"
                    )
                }

                FilledIconButton(
                    onClick = {
                        viewModel.sendTextChatMessage(inputMessage)
                        inputMessage = ""
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = DofaatiColors.RoyalBlue),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("chat_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "إرسال", tint = Color.White)
                }
            }
        }
    }

    if (showEditNoticeDialog && batch != null) {
        var noticeInput by remember(batch.pinnedNotice) { mutableStateOf(batch.pinnedNotice) }
        AlertDialog(
            onDismissRequest = { showEditNoticeDialog = false },
            containerColor = Color.White,
            title = { Text("التنبيه المثبت للدفعة", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = noticeInput,
                    onValueChange = { noticeInput = it },
                    placeholder = { Text("اتركه فارغًا لإزالة التنبيه...", fontFamily = ReadexProFontFamily) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updatePinnedNotice(noticeInput)
                        showEditNoticeDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DofaatiColors.RoyalBlue)
                ) {
                    Text("حفظ", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditNoticeDialog = false }) {
                    Text("إلغاء", fontFamily = ReadexProFontFamily)
                }
            }
        )
    }

    if (showCallMemberPicker && batch != null) {
        CallMemberPickerSheet(
            members = cloudMembers,
            currentUid = viewModel.cloud.currentUid,
            onSelectMember = { member ->
                showCallMemberPicker = false
                startCallWithPermission(member)
            },
            onDismiss = { showCallMemberPicker = false }
        )
    }

    // «مكالمة جماعية جاية» من Push — بتظهر في الشات بتاع نفس الدفعة.
    val incomingRing = groupRing
    if (incomingRing != null && !roomCallState.active &&
        (batch == null || incomingRing.batchId.isBlank() || incomingRing.batchId == batch?.id)
    ) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { com.example.domain.call.GroupCallBus.clear() },
            title = {
                Text(
                    text = "مكالمة جماعية",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "من " + incomingRing.fromName.ifBlank { "عضو في الدفعة" } +
                        if (incomingRing.members > 0) " · ${incomingRing.members} مشاركين" else "",
                    fontFamily = ReadexProFontFamily
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cid = incomingRing.callId
                        val rid = incomingRing.room
                        com.example.domain.call.GroupCallBus.clear()
                        joinRoomCallWithPermission(cid, rid)
                    },
                    modifier = Modifier.testTag("group_call_join")
                ) { Text("انضم", fontFamily = ReadexProFontFamily) }
            },
            dismissButton = {
                TextButton(
                    onClick = { com.example.domain.call.GroupCallBus.clear() },
                    modifier = Modifier.testTag("group_call_dismiss")
                ) { Text("تجاهل", fontFamily = ReadexProFontFamily) }
            }
        )
    }

    if (roomCallState.active || roomCallState.status == "ended") {
        BatchRoomCallOverlay(
            state = roomCallState,
            onToggleMute = { roomCallController?.toggleMute() },
            onToggleSpeaker = { roomCallController?.toggleSpeaker() },
            onHangup = { roomCallController?.leave() }
        )
    }

    when (callUiState.state) {
        CallState.RINGING_IN -> {
            IncomingCallOverlay(
                uiState = callUiState,
                onAccept = { acceptCallWithPermission() },
                onReject = { callViewModel.rejectIncomingCall() }
            )
        }
        CallState.RINGING_OUT, CallState.IN_CALL, CallState.ENDED -> {
            ActiveCallOverlay(
                uiState = callUiState,
                onToggleMute = { callViewModel.toggleMute() },
                onToggleSpeaker = { callViewModel.toggleSpeaker() },
                onHangup = { callViewModel.hangup() },
                onRetryConnect = { callViewModel.retryConnect() }
            )
        }
        CallState.IDLE -> Unit
    }
    }
}

@Composable
private fun ChatMessageBubble(
    message: DofaatiChatMessage,
    isPlaying: Boolean,
    progressFraction: Float,
    onPlayToggle: () -> Unit,
    onReply: () -> Unit,
    onReact: (String) -> Unit
) {
    val bubbleBg = if (message.isMe) DofaatiColors.RoyalBlueSoft else Color.White
    val borderCol = if (message.isMe) DofaatiColors.RoyalBlueTint else DofaatiColors.Border

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = bubbleBg,
        border = BorderStroke(1.dp, borderCol)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(if (message.isAdmin) DofaatiColors.RoyalBlue else DofaatiColors.NavyInk),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(message.senderInitial, fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = message.senderName,
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = DofaatiColors.NavyInk
                    )
                    if (message.isAdmin) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(shape = RoundedCornerShape(6.dp), color = DofaatiColors.RoyalBlueSoft) {
                            Text(
                                text = "مشرف",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                color = DofaatiColors.RoyalBlue,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(message.timestamp, fontFamily = ReadexProFontFamily, fontSize = 11.sp, color = DofaatiColors.SlateMuted)
            }

            if (!message.replyToPreview.isNullOrBlank()) {
                Surface(shape = RoundedCornerShape(8.dp), color = DofaatiColors.Background) {
                    Text(
                        text = "↩ ${message.replyToPreview}",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 11.5.sp,
                        color = DofaatiColors.SlateMuted,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (message.isAudio) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledIconButton(
                        onClick = onPlayToggle,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = DofaatiColors.RoyalBlue),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "تشغيل الرسالة الصوتية",
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        DofaatiAudioWaveform(
                            peaks = message.waveformPeaks,
                            progressFraction = progressFraction
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(message.text, fontFamily = ReadexProFontFamily, fontSize = 11.5.sp, color = DofaatiColors.SlateBody)
                            DofaatiLtrText(
                                text = formatDurationLtr(message.audioDurationSec),
                                fontSize = 11.5.sp,
                                color = DofaatiColors.SlateMuted
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = message.text,
                    fontFamily = ReadexProFontFamily,
                    fontSize = 14.sp,
                    color = DofaatiColors.NavyInk,
                    lineHeight = 20.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("👍", "❤️", "🔥").forEach { emoji ->
                        val count = message.reactions[emoji] ?: 0
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onReact(emoji) },
                            shape = RoundedCornerShape(10.dp),
                            color = DofaatiColors.Background
                        ) {
                            Text(
                                text = if (count > 0) "$emoji $count" else emoji,
                                fontSize = 11.5.sp,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                TextButton(onClick = onReply, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("رد", fontFamily = ReadexProFontFamily, fontSize = 12.sp)
                }
            }
        }
    }
}
