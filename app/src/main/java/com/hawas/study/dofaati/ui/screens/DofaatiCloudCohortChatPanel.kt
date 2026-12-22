package com.hawas.study.dofaati.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.preferences.UserSettings
import com.example.domain.firebase.CloudCohortMessage
import com.example.domain.firebase.CloudCohortRoom
import com.example.domain.firebase.DofaatiCohortFirestoreRepository
import com.example.domain.firebase.FirebaseAuthRepository
import com.hawas.study.dofaati.ui.theme.DofaatiColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

private val QUICK_REACTION_EMOJIS = listOf("❤️", "👍", "🔥", "😂", "🤲", "👏")

@Composable
fun DofaatiCloudCohortChatPanel(
    modifier: Modifier = Modifier,
    cohortId: String = ""
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authRepo = remember(context) { FirebaseAuthRepository(context.applicationContext) }
    val cohortRepo = remember(context) { DofaatiCohortFirestoreRepository(context.applicationContext) }
    val prefsRepo = remember(context) { UserPreferencesRepository(context.applicationContext) }

    val userSettings by prefsRepo.userSettingsFlow.collectAsStateWithLifecycle(initialValue = UserSettings())
    val currentUser by remember(authRepo) { authRepo.safeAuthStateFlow() }
        .collectAsState(initial = authRepo.currentFirebaseUserOrNull())
    var isSigningIn by remember { mutableStateOf(false) }

    val activeUid = currentUser?.uid
    if (activeUid.isNullOrBlank()) {
        // Strict Google Sign-In Gate (never anonymous auth)
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0xFF4F46E5).copy(alpha = 0.14f),
                modifier = Modifier.size(84.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Forum,
                        contentDescription = "شات دفعتي",
                        tint = Color(0xFF4F46E5),
                        modifier = Modifier.size(42.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "شات دفعتي المباشر 💬",
                fontWeight = FontWeight.Black,
                fontSize = 20.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "سجّل الدخول بحساب Google للانضمام الفوري إلى غرفة ${userSettings.studentGradeYear}، وتبادل الملخصات والصور والأسئلة مع زملائك في الوقت الحقيقي!",
                fontSize = 13.sp,
                color = Color(0xFF64748B),
                textAlign = TextAlign.Center,
                lineHeight = 20.sp
            )
            Spacer(modifier = Modifier.height(22.dp))
            Button(
                onClick = {
                    isSigningIn = true
                    scope.launch {
                        val res = authRepo.signInWithGoogle(context)
                        isSigningIn = false
                        res.onFailure { err ->
                            val msg = if (err is androidx.credentials.exceptions.GetCredentialCancellationException) {
                                "تم إلغاء تسجيل الدخول"
                            } else {
                                com.hawas.study.dofaati.data.CloudErrorMessages.fromRaw(err.message, false)
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                enabled = !isSigningIn,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4F46E5)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("dofaati_cloud_google_signin_btn")
            ) {
                if (isSigningIn) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.AccountCircle, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("تسجيل الدخول بـ Google للدخول للغرفة", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
        return
    }

    // Keyed by signed-in uid so switching accounts disposes old Firestore listeners cleanly
    key(activeUid) {
        SignedInCloudCohortChatContent(
            uid = activeUid,
            displayName = userSettings.userName.ifBlank { currentUser?.displayName ?: "طالب" },
            userSettings = userSettings,
            cohortRepo = cohortRepo,
            modifier = modifier,
            batchCohortId = cohortId
        )
    }
}

/**
 * Renders the authenticated live cohort chat room, including the room switcher and live member
 * count header, the real-time Firestore message list, and the text/voice/file message composer.
 */
@Composable
private fun SignedInCloudCohortChatContent(
    uid: String,
    displayName: String,
    userSettings: UserSettings,
    cohortRepo: DofaatiCohortFirestoreRepository,
    modifier: Modifier = Modifier,
    batchCohortId: String = ""
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val localStore = remember(context) {
        com.hawas.study.dofaati.data.DofaatiLocalStore(
            com.hawas.study.dofaati.data.DofaatiDatabase.getInstance(context.applicationContext).dofaatiDao()
        )
    }

    // الدفعة اللي اتفتح شاتها هي المصدر الأول. الإعداد العام بيبقى احتياطي بس،
    // عشان مايتفتحش شات دفعة تانية غير اللي الطالب دخلها.
    val defaultCohortId = remember(batchCohortId, userSettings.cohortId) {
        val fromBatch = cohortRepo.sanitizeCohortId(batchCohortId)
        if (fromBatch.isNotBlank()) fromBatch else cohortRepo.sanitizeCohortId(userSettings.cohortId)
    }
    var activeCohortId by remember(defaultCohortId) { mutableStateOf(defaultCohortId) }
    var activeRoomTitle by remember(userSettings.studentGradeYear, userSettings.highSchoolBranch) {
        mutableStateOf("دفعة ${userSettings.studentGradeYear} (${userSettings.highSchoolBranch})")
    }

    var rooms by remember { mutableStateOf<List<CloudCohortRoom>>(emptyList()) }
    var roomsError by remember { mutableStateOf<String?>(null) }
    var messages by remember { mutableStateOf<List<CloudCohortMessage>>(emptyList()) }
    var memberCount by remember { mutableIntStateOf(1) }
    var isJoiningRoom by remember { mutableStateOf(true) }
    var isConfirmedMember by remember { mutableStateOf(false) }
    var membershipRetry by remember { mutableIntStateOf(0) }
    var streamError by remember { mutableStateOf<String?>(null) }

    // Composer state
    var messageInput by remember { mutableStateOf("") }
    var replyPreview by remember { mutableStateOf<String?>(null) }
    var pendingImageBase64 by remember { mutableStateOf<String?>(null) }
    var pendingFileTitle by remember { mutableStateOf<String?>(null) }
    var pendingFileUrl by remember { mutableStateOf<String?>(null) }
    var pendingFileBase64 by remember { mutableStateOf<String?>(null) }
    var viewerBytes by remember { mutableStateOf<ByteArray?>(null) }
    var viewerName by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }

    var isRecordingVoice by remember { mutableStateOf(false) }
    var voiceRecorder by remember { mutableStateOf<android.media.MediaRecorder?>(null) }
    var voiceStartedAt by remember { mutableStateOf(0L) }
    var playingVoiceId by remember { mutableStateOf<String?>(null) }
    var voicePlayer by remember { mutableStateOf<android.media.MediaPlayer?>(null) }

    fun stopVoicePlayer() {
        runCatching { voicePlayer?.release() }
        voicePlayer = null
        playingVoiceId = null
    }

    fun playVoice(message: CloudCohortMessage) {
        val b64 = message.attachmentPreviewBase64 ?: return
        if (playingVoiceId == message.id) {
            stopVoicePlayer()
            return
        }
        runCatching {
            val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
            val cacheDir: java.io.File = context.cacheDir
            val f = java.io.File(cacheDir, "voice_" + message.id.ifBlank { System.currentTimeMillis().toString() } + ".m4a")
            f.writeBytes(bytes)
            stopVoicePlayer()
            voicePlayer = android.media.MediaPlayer().apply {
                setDataSource(f.absolutePath)
                prepare()
                start()
                setOnCompletionListener { stopVoicePlayer() }
            }
            playingVoiceId = message.id
        }.onFailure {
            Toast.makeText(context, "مش قادر أشغّل التسجيل ده", Toast.LENGTH_SHORT).show()
        }
    }

    fun startVoiceRecording() {
        if (isRecordingVoice) return
        val cacheDir: java.io.File = context.cacheDir
        val out = java.io.File(cacheDir, "voice_record_" + System.currentTimeMillis() + ".m4a")
        val ok = runCatching {
            val rec = if (android.os.Build.VERSION.SDK_INT >= 31) {
                android.media.MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                android.media.MediaRecorder()
            }
            rec.setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
            rec.setAudioChannels(1)
            rec.setAudioSamplingRate(16_000)
            rec.setAudioEncodingBitRate(24_000)
            rec.setOutputFile(out.absolutePath)
            rec.prepare()
            rec.start()
            voiceRecorder = rec
            voiceStartedAt = System.currentTimeMillis()
            true
        }.getOrDefault(false)
        if (ok) {
            isRecordingVoice = true
        } else {
            Toast.makeText(context, "مش قادر أبدأ التسجيل. اتأكد من إذن المايك.", Toast.LENGTH_LONG).show()
        }
    }

    fun stopVoiceRecordingAndSend() {
        val rec = voiceRecorder ?: return
        val seconds = ((System.currentTimeMillis() - voiceStartedAt) / 1000L).toInt().coerceIn(1, 600)
        val cacheDir: java.io.File = context.cacheDir
        var file: java.io.File? = null
        try {
            rec.stop()
        } catch (ignored: RuntimeException) {
        }
        try {
            rec.release()
        } catch (ignored: RuntimeException) {
        }
        val recorded: Array<java.io.File>? = cacheDir.listFiles()
        if (recorded != null) {
            for (candidate in recorded) {
                if (!candidate.name.startsWith("voice_record_")) continue
                val current = file
                if (current == null || candidate.lastModified() > current.lastModified()) {
                    file = candidate
                }
            }
        }
        voiceRecorder = null
        isRecordingVoice = false
        if (file == null || !file.exists() || file.length() == 0L) {
            Toast.makeText(context, "التسجيل فاضي، جرّب تاني", Toast.LENGTH_SHORT).show()
            return
        }
        if (file.length() > 520_000L) {
            Toast.makeText(context, "التسجيل طويل أوي. جرّب تسجيل أقصر من دقيقتين.", Toast.LENGTH_LONG).show()
            file.delete()
            return
        }
        val b64 = android.util.Base64.encodeToString(file.readBytes(), android.util.Base64.NO_WRAP)
        file.delete()
        scope.launch {
            val res = cohortRepo.sendMessage(
                rawCohortId = activeCohortId,
                senderName = displayName,
                text = "",
                attachmentType = "AUDIO",
                attachmentName = "تسجيل صوتي",
                attachmentPreviewBase64 = b64,
                audioDurationSec = seconds
            )
            res.onFailure { err ->
                Toast.makeText(context, com.hawas.study.dofaati.data.CloudErrorMessages.fromRaw(err.message, true), Toast.LENGTH_SHORT).show()
            }
        }
    }

    // إرسال ملف من التليفون: بنقراه ونبعته مرفق جوه الرسالة (مفيش تخزين خارجي).
    val filePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val read = runCatching {
                    var name: String? = null
                    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (c.moveToFirst() && idx >= 0) name = c.getString(idx)
                    }
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    name to bytes
                }.getOrNull()
                val bytes = read?.second
                when {
                    bytes == null || bytes.isEmpty() -> Toast.makeText(context, "مش قادر أقرا الملف ده", Toast.LENGTH_SHORT).show()
                    bytes.size > 500_000 -> Toast.makeText(context, "الملف كبير أوي — اختار ملف أصغر من ٥٠٠ كيلو", Toast.LENGTH_LONG).show()
                    else -> {
                        pendingFileBase64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                        pendingFileTitle = read?.first?.take(140) ?: "ملف"
                        Toast.makeText(context, "الملف جاهز — دوس إرسال", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    var showCreateRoomDialog by remember { mutableStateOf(false) }
    var showAttachLinkDialog by remember { mutableStateOf(false) }
    var reactionMenuForId by remember { mutableStateOf<String?>(null) }

    // Zero-permission Android Photo Picker with ACTION_OPEN_DOCUMENT fallback
    val launchImagePicker = com.example.studytools.files.rememberSingleImagePickerWithFallback { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val encoded = DofaatiCohortFirestoreRepository.compressImageUriForFirestore(context, uri)
                if (encoded != null) {
                    pendingImageBase64 = encoded
                    Toast.makeText(context, "تم تجهيز الصورة للإرسال 📸", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "تعذر ضغط الصورة، اختر صورة أخرى", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // 1. العضوية على السيرفر هي البوابة: مفيش قراءة ولا كتابة قبلها، ومفيش إنشاء غرفة من هنا.
    LaunchedEffect(activeCohortId, uid, membershipRetry) {
        isJoiningRoom = true
        streamError = null
        val grade = userSettings.studentGradeYear.ifBlank { "الصف الثالث الثانوي" }
        when (cohortRepo.cohortJoinState(activeCohortId)) {
            "MEMBER" -> {
                isJoiningRoom = false
                isConfirmedMember = true
            }
            "APPROVED" -> {
                val joined = cohortRepo.ensureMembershipOnly(
                    rawCohortId = activeCohortId,
                    displayName = displayName,
                    gradeYear = grade
                )
                isJoiningRoom = false
                isConfirmedMember = joined.isSuccess
                joined.onFailure { err ->
                    streamError = com.hawas.study.dofaati.data.CloudErrorMessages.fromRaw(err.message, true)
                }
            }
            "PENDING" -> {
                isJoiningRoom = false
                streamError = "طلبك في الدفعة دي لسه مستني موافقة المشرف. أول ما يوافق هتدخل الشات لوحده."
                // إعادة فحص خفيفة كل ١٠ ثواني طول ما الطلب مستني، عشان الدخول يحصل لوحده.
                kotlinx.coroutines.delay(10_000)
                membershipRetry++
            }
            "REJECTED" -> {
                isJoiningRoom = false
                streamError = "طلب انضمامك للدفعة دي اترفض. كلّم المشرف لو ده غلط."
            }
            "NO_ROOM" -> {
                isJoiningRoom = false
                streamError = "الدفعة دي مش موجودة على السيرفر. راجع الكود مع المشرف."
            }
            else -> {
                // لو أنا صاحب الدفعة وعندي عضوية ناقصة، بتتصلّح هنا.
                val repaired = cohortRepo.ensureSupervisorMembershipIfCreator(activeCohortId)
                isJoiningRoom = false
                isConfirmedMember = repaired
                if (!repaired) {
                    // التحقق ممكن يكون فشل (صلاحيات/شبكة) مش بالضرورة «مش عضو».
                    streamError = "مش قادر أتأكد من عضويتك في الدفعة دلوقتي. " +
                        "لو انت مش عضو، اطلب الانضمام بكود الدفعة؛ ولو انت عضو، اسحب لتحديث."
                }
            }
        }
    }

    // 2. Observe available public rooms
    LaunchedEffect(uid) {
        cohortRepo.observeCohortRooms()
            .catch { e ->
                if (e is CancellationException) throw e
                // مفيش بلع للأخطاء: لو قائمة الدفعات فشلت، السبب يظهر للمستخدم.
                roomsError = "مش قادر أجيب قائمة الدفعات: " +
                    (e.message?.take(120) ?: "خطأ غير معروف")
            }
            .collect { list ->
                rooms = list
                roomsError = null
            }
    }

    // 3. Observe live messages & member count once joined
    LaunchedEffect(activeCohortId, isJoiningRoom, isConfirmedMember) {
        if (!isJoiningRoom && isConfirmedMember) {
            launch {
                cohortRepo.observeCohortMessages(activeCohortId)
                    .catch { e ->
                        if (e is CancellationException) throw e
                        streamError = com.hawas.study.dofaati.data.CloudErrorMessages.fromRaw(e.message, true)
                    }
                    .collect { list ->
                        messages = list
                        streamError = null
                    }
            }
            launch {
                cohortRepo.observeCohortMemberCount(activeCohortId)
                    .catch { e -> if (e is CancellationException) throw e }
                    .collect { count ->
                        memberCount = count.coerceAtLeast(1)
                        if (activeCohortId.isNotBlank()) {
                            runCatching { localStore.updateBatchStudentsCount(activeCohortId, count) }
                        }
                    }
            }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    viewerBytes?.let { bytes ->
        CloudAttachmentViewerDialog(
            bytes = bytes,
            fileName = viewerName,
            onClose = { viewerBytes = null }
        )
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Room Switcher & Live Member Count Strip
        Surface(
            color = Color(0xFF0F172A),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val roomImage = rooms.firstOrNull { it.cohortId == activeCohortId }?.imageBase64.orEmpty()
                    val roomBitmap = remember(roomImage) {
                        runCatching {
                            if (roomImage.isBlank()) null else {
                                val bytes = android.util.Base64.decode(roomImage, android.util.Base64.DEFAULT)
                                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            }
                        }.getOrNull()
                    }
                    if (roomBitmap != null) {
                        Image(
                            bitmap = roomBitmap.asImageBitmap(),
                            contentDescription = "صورة الدفعة",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .testTag("chat_batch_image")
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = rooms.firstOrNull { it.cohortId == activeCohortId }?.title ?: activeRoomTitle,
                            color = Color.White,
                            fontWeight = FontWeight.Black,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "🟢 $memberCount طالب في الدفعة • تحديث فوري",
                            color = Color(0xFF86EFAC),
                            fontSize = 11.sp
                        )
                    }
                    FilledTonalButton(
                        onClick = { showCreateRoomDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .height(38.dp)
                            .testTag("create_cloud_cohort_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "غرفة جديدة", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("غرفة جديدة", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                roomsError?.let { msg ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                if (rooms.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rooms.forEach { room ->
                            val isSelected = room.cohortId == activeCohortId
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (isSelected) Color(0xFF4F46E5) else Color(0xFF1E293B),
                                border = BorderStroke(1.dp, if (isSelected) Color.White else Color.Transparent),
                                modifier = Modifier.clickable {
                                    activeCohortId = room.cohortId
                                    activeRoomTitle = room.title
                                }
                            ) {
                                Text(
                                    text = room.title,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!streamError.isNullOrBlank()) {
            Surface(color = Color(0xFFFEE2E2), modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "⚠️ $streamError",
                    color = Color(0xFF991B1B),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        // Messages List
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(DofaatiColors.Background)
        ) {
            if (isJoiningRoom) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (messages.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("👋 أهلًا بك في شات دفعتك السحابي!", fontWeight = FontWeight.Black, fontSize = 16.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "ابدأ بأول رسالة، أو شارك صورة ملخص أو رابط امتحان مع زملاء صفك.",
                        color = Color(0xFF64748B),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(messages, key = { it.id.ifBlank { "${it.senderUid}_${it.createdAt}" } }) { msg ->
                        val isMe = msg.senderUid == uid
                        val roomCreator = rooms.firstOrNull { it.cohortId == activeCohortId }?.creatorUid
                        val iAmSupervisor = !roomCreator.isNullOrBlank() && roomCreator == uid
                        CloudChatMessageBubble(
                            message = msg,
                            isMe = isMe,
                            isPlayingAudio = playingVoiceId == msg.id,
                            onPlayAudio = { playVoice(msg) },
                            showReactionPicker = reactionMenuForId == msg.id,
                            onToggleReactionPicker = {
                                reactionMenuForId = if (reactionMenuForId == msg.id) null else msg.id
                            },
                            onReact = { emoji ->
                                reactionMenuForId = null
                                scope.launch {
                                    cohortRepo.reactToMessage(activeCohortId, msg.id, emoji, msg.reactions)
                                }
                            },
                            onReply = {
                                replyPreview = "${msg.senderName}: ${msg.text.ifBlank { msg.attachmentName ?: "مرفق" }}".take(120)
                            },
                            canDelete = isMe || iAmSupervisor,
                            onDelete = {
                                scope.launch {
                                    val res = cohortRepo.deleteMessage(activeCohortId, msg.id)
                                    res.onFailure { err ->
                                        Toast.makeText(
                                            context,
                                            com.hawas.study.dofaati.data.CloudErrorMessages.fromRaw(err.message, true),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            onOpenFile = {
                                val b64 = msg.attachmentPreviewBase64
                                if (b64.isNullOrBlank() && msg.attachmentUrl.isNullOrBlank()) {
                                    Toast.makeText(context, "الملف مش موجود", Toast.LENGTH_SHORT).show()
                                } else if (!b64.isNullOrBlank()) {
                                    val bytes = runCatching {
                                        android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                                    }.getOrNull()
                                    if (bytes == null) {
                                        Toast.makeText(context, "مش قادر أقرا الملف ده", Toast.LENGTH_SHORT).show()
                                    } else {
                                        viewerBytes = bytes
                                        viewerName = msg.attachmentName ?: "ملف"
                                    }
                                } else {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(msg.attachmentUrl))
                                        )
                                    }.onFailure {
                                        Toast.makeText(context, "الرابط غير صالح", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onOpenLink = { url ->
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }.onFailure {
                                    Toast.makeText(context, "الرابط غير صالح", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
            }
        }

        // Reply or Attachment Preview Strip
        if (replyPreview != null || pendingImageBase64 != null || pendingFileUrl != null) {
            Surface(
                color = Color(0xFFE0E7FF),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = buildString {
                            replyPreview?.let { append("↩️ رد على: $it ") }
                            if (pendingImageBase64 != null) append("📸 صورة جاهزة ")
                            pendingFileTitle?.let { append("📎 $it") }
                        },
                        fontSize = 11.sp,
                        color = Color(0xFF1E1B4B),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            replyPreview = null
                            pendingImageBase64 = null
                            pendingFileTitle = null
                            pendingFileUrl = null
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "إلغاء", tint = Color(0xFF1E1B4B), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Bottom Composer Bar
        Surface(
            color = Color.White,
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = { if (isRecordingVoice) stopVoiceRecordingAndSend() else startVoiceRecording() },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("cloud_chat_record_btn")
                ) {
                    Icon(
                        imageVector = if (isRecordingVoice) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = if (isRecordingVoice) "إيقاف وإرسال التسجيل" else "تسجيل صوتي",
                        tint = if (isRecordingVoice) Color(0xFFDC2626) else Color(0xFF4F46E5)
                    )
                }
                IconButton(
                    onClick = {
                        launchImagePicker()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("cloud_chat_attach_photo_btn")
                ) {
                    Icon(Icons.Default.Photo, contentDescription = "إرفاق صورة", tint = Color(0xFF4F46E5))
                }
                IconButton(
                    onClick = { runCatching { filePicker.launch("*/*") } },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("cloud_chat_attach_file_btn")
                ) {
                    Icon(Icons.Default.AttachFile, contentDescription = "إرفاق ملف", tint = Color(0xFF4F46E5))
                }
                IconButton(
                    onClick = { showAttachLinkDialog = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("cloud_chat_attach_link_btn")
                ) {
                    Icon(Icons.Default.AttachFile, contentDescription = "إرفاق ملف أو رابط", tint = Color(0xFF4F46E5))
                }

                OutlinedTextField(
                    value = messageInput,
                    onValueChange = { messageInput = it },
                    placeholder = { Text("اكتب رسالة لدفعتك...", fontSize = 13.sp) },
                    maxLines = 3,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("cloud_chat_message_input")
                )

                FilledIconButton(
                    onClick = {
                        if (isSending) return@FilledIconButton
                        val textToSend = messageInput.trim()
                        val attType = when {
                            pendingImageBase64 != null -> "IMAGE"
                            pendingFileBase64 != null -> "FILE"
                            pendingFileUrl != null -> "LINK"
                            else -> "NONE"
                        }
                        if (textToSend.isBlank() && attType == "NONE") return@FilledIconButton
                        isSending = true
                        val replySnapshot = replyPreview
                        val imgSnapshot = pendingImageBase64
                        val fileTitleSnapshot = pendingFileTitle
                        val fileUrlSnapshot = pendingFileUrl
                        val fileB64Snapshot = pendingFileBase64
                        messageInput = ""
                        replyPreview = null
                        pendingImageBase64 = null
                        pendingFileBase64 = null
                        pendingFileTitle = null
                        pendingFileUrl = null
                        scope.launch {
                            val res = cohortRepo.sendMessage(
                                rawCohortId = activeCohortId,
                                senderName = displayName,
                                text = textToSend,
                                replyToPreview = replySnapshot,
                                attachmentType = attType,
                                attachmentName = fileTitleSnapshot,
                                attachmentPreviewBase64 = imgSnapshot ?: fileB64Snapshot,
                                attachmentUrl = fileUrlSnapshot
                            )
                            isSending = false
                            res.onFailure { err ->
                                Toast.makeText(context, com.hawas.study.dofaati.data.CloudErrorMessages.fromRaw(err.message, true), Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    enabled = !isSending,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFF4F46E5)),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("cloud_chat_send_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "إرسال", tint = Color.White)
                }
            }
        }
    }

    // Create Custom Cohort Room Dialog
    if (showCreateRoomDialog) {
        var newRoomTitle by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateRoomDialog = false },
            title = { Text("إنشاء غرفة دفعة جديدة 🎓", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newRoomTitle,
                    onValueChange = { newRoomTitle = it },
                    label = { Text("اسم الغرفة (مثال: دفعة 3 ثانوي علمي علوم - فيزياء)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val title = newRoomTitle.trim()
                        if (title.length >= 3) {
                            val slug = "room_${System.currentTimeMillis().toString().takeLast(6)}"
                            activeRoomTitle = title
                            activeCohortId = slug
                            showCreateRoomDialog = false
                        }
                    }
                ) { Text("إنشاء والدخول") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateRoomDialog = false }) { Text("إلغاء") }
            }
        )
    }

    // Attach File / Study Link Dialog
    if (showAttachLinkDialog) {
        var titleInput by remember { mutableStateOf("") }
        var urlInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAttachLinkDialog = false },
            title = { Text("مشاركة ملف PDF أو رابط ملخص 📎", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("عنوان الملف أو الملخص") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("الرابط (https://...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val url = urlInput.trim()
                        if (url.startsWith("http://") || url.startsWith("https://")) {
                            pendingFileTitle = titleInput.trim().ifBlank { "ملف دراسي مشترك" }
                            pendingFileUrl = url
                            showAttachLinkDialog = false
                        } else {
                            Toast.makeText(context, "أدخل رابطًا يبدأ بـ https://", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) { Text("إرفاق") }
            },
            dismissButton = {
                TextButton(onClick = { showAttachLinkDialog = false }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun CloudChatMessageBubble(
    message: CloudCohortMessage,
    isMe: Boolean,
    isPlayingAudio: Boolean = false,
    onPlayAudio: () -> Unit = {},
    showReactionPicker: Boolean,
    onToggleReactionPicker: () -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onDelete: () -> Unit,
    onOpenLink: (String) -> Unit,
    canDelete: Boolean = false,
    onOpenFile: () -> Unit = {}
) {
    val timeText = remember(message.createdAt) {
        val date = message.createdAt?.toDate()
        if (date != null) SimpleDateFormat("hh:mm a", Locale("ar")).format(date) else "الآن"
    }
    val decodedBitmap = remember(message.attachmentPreviewBase64) {
        message.attachmentPreviewBase64?.let { b64 ->
            runCatching {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isMe) 18.dp else 4.dp,
                bottomEnd = if (isMe) 4.dp else 18.dp
            ),
            color = if (isMe) Color(0xFF4F46E5) else Color.White,
            shadowElevation = 2.dp,
            border = if (isMe) null else BorderStroke(1.dp, Color(0xFFE2E8F0)),
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clickable { onToggleReactionPicker() }
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (isMe) Color.White.copy(alpha = 0.2f) else Color(0xFF4F46E5).copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = message.senderInitial.ifBlank { "ط" },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = if (isMe) Color.White else Color(0xFF4F46E5)
                        )
                    }
                    Text(
                        text = if (isMe) "أنت" else message.senderName,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isMe) Color(0xFFE0E7FF) else Color(0xFF4F46E5),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = timeText,
                        fontSize = 10.sp,
                        color = if (isMe) Color.White.copy(alpha = 0.7f) else Color(0xFF94A3B8)
                    )
                }

                if (!message.replyToPreview.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isMe) Color.White.copy(alpha = 0.14f) else Color(0xFFF1F5F9),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "↩️ ${message.replyToPreview}",
                            fontSize = 11.sp,
                            color = if (isMe) Color(0xFFE0E7FF) else Color(0xFF475569),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }

                if (decodedBitmap != null) {
                    Image(
                        bitmap = decodedBitmap.asImageBitmap(),
                        contentDescription = "صورة مرفقة",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 210.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenFile() }
                    )
                }

                if (!message.attachmentUrl.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isMe) Color.White.copy(alpha = 0.18f) else Color(0xFFE0E7FF),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenLink(message.attachmentUrl) }
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.AttachFile,
                                contentDescription = "فتح المرفق",
                                tint = if (isMe) Color.White else Color(0xFF4F46E5),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = message.attachmentName ?: "افتح الملف / الرابط المشترك",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isMe) Color.White else Color(0xFF1E1B4B),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (message.attachmentType == "FILE" && !message.attachmentName.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isMe) Color.White.copy(alpha = 0.18f) else Color(0xFFE0E7FF),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenFile() }
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.AttachFile,
                                contentDescription = "فتح الملف",
                                tint = if (isMe) Color.White else Color(0xFF4F46E5),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = message.attachmentName ?: "ملف",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isMe) Color.White else Color(0xFF1E1B4B),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (message.attachmentType == "AUDIO") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isMe) Color.White.copy(alpha = 0.18f) else Color(0xFFEEF2FF))
                            .clickable { onPlayAudio() }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("cloud_chat_audio")
                    ) {
                        Icon(
                            imageVector = if (isPlayingAudio) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = if (isPlayingAudio) "إيقاف التسجيل" else "تشغيل التسجيل",
                            tint = if (isMe) Color.White else Color(0xFF4F46E5),
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "تسجيل صوتي · ${message.audioDurationSec.coerceAtLeast(1)} ث",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isMe) Color.White else Color(0xFF4F46E5)
                        )
                    }
                }
                if (message.text.isNotBlank()) {
                    Text(
                        text = message.text,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = if (isMe) Color.White else Color(0xFF0F172A)
                    )
                }

                // Reactions row
                if (message.reactions.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        message.reactions.forEach { (emoji, count) ->
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (isMe) Color.White.copy(alpha = 0.22f) else Color(0xFFF1F5F9),
                                modifier = Modifier.clickable { onReact(emoji) }
                            ) {
                                Text(
                                    text = "$emoji $count",
                                    fontSize = 11.sp,
                                    color = if (isMe) Color.White else Color(0xFF0F172A),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick reaction & reply/delete action bar on tap
        if (showReactionPicker) {
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0xFF0F172A),
                shadowElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QUICK_REACTION_EMOJIS.forEach { emoji ->
                        Text(
                            text = emoji,
                            fontSize = 18.sp,
                            modifier = Modifier
                                .clickable { onReact(emoji) }
                                .padding(horizontal = 3.dp)
                        )
                    }
                    IconButton(onClick = onReply, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = "رد", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    if (canDelete) {
                        IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "حذف", tint = Color(0xFFFCA5A5), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

