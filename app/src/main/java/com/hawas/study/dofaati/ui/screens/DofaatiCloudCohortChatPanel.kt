package com.hawas.study.dofaati.ui.screens

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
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
import com.example.ui.components.ReportDialog
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.ui.components.StudyVideoPlayerOverlay
import com.example.ui.components.isVideoSource
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.preferences.UserSettings
import com.example.domain.firebase.CloudCohortMessage
import com.example.domain.firebase.CloudCohortRoom
import com.example.domain.firebase.DofaatiCohortFirestoreRepository
import com.example.domain.firebase.FirebaseAuthRepository
import com.example.domain.server.ServerStorageClient
import com.google.firebase.auth.FirebaseAuth
import com.hawas.study.dofaati.ui.theme.DofaatiColors
import com.example.ui.theme.ReadexProFontFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

private val QUICK_REACTION_EMOJIS = listOf("❤️", "👍", "🔥", "😂", "🤲", "👏")

private data class PickedUriMeta(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val extension: String,
    val sizeBytes: Long
)

private fun inspectPickedUri(
    context: Context,
    uri: Uri,
    fallbackMime: String,
    fallbackExt: String
): PickedUriMeta {
    val resolver = context.contentResolver
    var name: String? = null
    var size = -1L
    runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
    }
    if (size <= 0L) {
        size = runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }.getOrDefault(-1L)
    }
    val resolvedMime = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: fallbackMime
    val extFromName = name?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.length in 1..8 }
    val extFromMime = MimeTypeMap.getSingleton().getExtensionFromMimeType(resolvedMime)?.lowercase()
    val ext = (extFromName ?: extFromMime ?: fallbackExt).replace(Regex("[^a-z0-9]"), "").ifBlank { fallbackExt }
    val finalName = name?.takeIf { it.isNotBlank() } ?: "attachment_${System.currentTimeMillis()}.$ext"
    return PickedUriMeta(
        uri = uri,
        displayName = finalName.take(140),
        mimeType = resolvedMime,
        extension = ext,
        sizeBytes = size
    )
}

private fun formatVoiceClock(totalSec: Int): String {
    val safe = totalSec.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

private fun formatBytesReadable(bytes: Long): String {
    if (bytes <= 0L) return ""
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    }
}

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
    // صلاحية الإرسال تُقرأ من وثيقة الدفعة (uploadPermission)، لا من قيمة محلية
    val cloudBatchesRepo = remember(context) {
        com.hawas.study.dofaati.data.DofaatiBatchesCloudRepository(context.applicationContext)
    }
    var uploadAdminOnly by remember(cohortId) { mutableStateOf(false) }
    LaunchedEffect(cohortId, activeUid) {
        if (cohortId.isBlank() || activeUid.isNullOrBlank()) {
            uploadAdminOnly = false
            return@LaunchedEffect
        }
        val mode = runCatching { cloudBatchesRepo.getCohortUploadPermission(cohortId) }
            .getOrNull()?.getOrNull()
        val role = runCatching { cloudBatchesRepo.getMyRoleOnce(cohortId) }.getOrNull()
        uploadAdminOnly =
            mode == com.hawas.study.dofaati.data.CohortUploadPermission.ADMIN_ONLY &&
                role == "STUDENT"
    }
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
            uploadAdminOnly = uploadAdminOnly,
            uid = activeUid,
            displayName = userSettings.userName.ifBlank { currentUser?.displayName ?: "طالب" },
            userSettings = userSettings,
            cohortRepo = cohortRepo,
            modifier = modifier,
            batchCohortId = cohortId
        )
    }
}

@Composable
private fun SignedInCloudCohortChatContent(
    uid: String,
    displayName: String,
    userSettings: UserSettings,
    cohortRepo: DofaatiCohortFirestoreRepository,
    modifier: Modifier = Modifier,
    batchCohortId: String = "",
    uploadAdminOnly: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var reportTarget by remember { mutableStateOf<CloudCohortMessage?>(null) }
    val localStore = remember(context, uid) {
        com.hawas.study.dofaati.data.DofaatiLocalStore(context.applicationContext)
    }

    val isServerStorageActive = userSettings.serverStorageEnabled && userSettings.serverBaseUrl.isNotBlank()
    var cachedFirebaseIdToken by remember(uid) { mutableStateOf<String?>(null) }
    LaunchedEffect(uid) {
        cachedFirebaseIdToken = runCatching {
            FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
        }.getOrNull()
    }
    // نسخة المتجر مابتستخدمش التوكن القديم خالص — نفس قاعدة storageClientFor
    // بالحرف (if (storeBuild && …) updateServerToken("")). مسار شات الدفعة كان
    // بيبني العميل بإيده هنا، فالشرط ده مكانش بيتطبق عليه: التوكن القديم كان
    // بيتحط في روابط المرفقات (تسريب لكل عضو في الدفعة) وبيتجرّب قبل توكن
    // Firebase في الرفع (وده اللي جاب 401 أول مرة).
    val legacyServerToken = if (com.example.BuildConfig.STORE_BUILD) "" else userSettings.serverToken
    val storageClient = remember(userSettings.serverBaseUrl, legacyServerToken, uid) {
        ServerStorageClient(
            baseUrl = userSettings.serverBaseUrl,
            token = legacyServerToken,
            firebaseIdTokenProvider = {
                runCatching {
                    FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
                }.getOrNull().also { latest ->
                    if (!latest.isNullOrBlank()) cachedFirebaseIdToken = latest
                }
            }
        )
    }

    // الدفعة المفتوحة فقط — لا يوجد أي فتح تلقائي لغرفة عامة افتراضية.
    val defaultCohortId = remember(batchCohortId) {
        cohortRepo.sanitizeCohortId(batchCohortId)
    }
    var activeCohortId by remember(defaultCohortId) { mutableStateOf(defaultCohortId) }
    var activeRoomTitle by remember { mutableStateOf("شات الدفعة") }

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
    var replyToMessageId by remember { mutableStateOf<String?>(null) }
    var replyPreview by remember { mutableStateOf<String?>(null) }
    var pendingImageBase64 by remember { mutableStateOf<String?>(null) }
    var pendingFileTitle by remember { mutableStateOf<String?>(null) }
    var pendingFileUrl by remember { mutableStateOf<String?>(null) }
    var pendingFileBase64 by remember { mutableStateOf<String?>(null) }
    var pendingRawAttachment by remember { mutableStateOf<PickedUriMeta?>(null) }
    var pendingRawAttachmentType by remember { mutableStateOf<String?>(null) } // "IMAGE" or "FILE"
    var imageEditSource by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var imageEditOriginal by remember { mutableStateOf<PickedUriMeta?>(null) }
    val editSourceBitmap = imageEditSource
    if (editSourceBitmap != null) {
        DofaatiImageEditSheet(
            source = editSourceBitmap,
            onCancel = { imageEditSource = null },
            onConfirm = { edited, keepOriginal ->
                imageEditSource = null
                val originalMeta = imageEditOriginal
                scope.launch {
                    val editedMeta = withContext(Dispatchers.IO) {
                        runCatching {
                            val dir = File(context.cacheDir, "edited_images").apply { mkdirs() }
                            val file = File(dir, "edited_" + System.currentTimeMillis() + ".png")
                            java.io.FileOutputStream(file).use { out ->
                                edited.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                            }
                            inspectPickedUri(context, Uri.fromFile(file), "image/png", "png")
                        }.getOrNull()
                    }
                    if (editedMeta == null) {
                        Toast.makeText(context, "تعذر تجهيز الصورة المعدّلة", Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    if (isServerStorageActive) {
                        if (keepOriginal && originalMeta != null) {
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    storageClient.uploadUri(
                                        context = context,
                                        uri = originalMeta.uri,
                                        contentType = originalMeta.mimeType,
                                        pathHint = ServerStorageClient.suggestPath(activeCohortId, "orig", originalMeta.extension)
                                    ) { _, _ -> }
                                }
                            }
                        }
                        pendingImageBase64 = null
                        pendingFileBase64 = null
                        pendingFileUrl = null
                        pendingRawAttachment = editedMeta
                        pendingRawAttachmentType = "IMAGE"
                        pendingFileTitle = editedMeta.displayName
                    } else {
                        pendingImageBase64 = DofaatiCohortFirestoreRepository
                            .compressImageUriForFirestore(context, editedMeta.uri)
                        pendingRawAttachment = null
                        pendingRawAttachmentType = null
                        pendingFileTitle = editedMeta.displayName
                    }
                    Toast.makeText(context, "الصورة المعدّلة جاهزة للإرسال ✨", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
    var uploadProgressFraction by remember { mutableFloatStateOf(0f) }
    var isUploadingToServer by remember { mutableStateOf(false) }

    var viewerBytes by remember { mutableStateOf<ByteArray?>(null) }
    var viewerName by remember { mutableStateOf("") }
    var fullScreenImageUrl by remember { mutableStateOf<String?>(null) }
    // مشغل الفيديو الموحّد: (المصدر، الاسم). بيشتغل للفيديوهات المرفوعة في الشات
    // بدل ما تفتح في تطبيق تاني بـIntent خارجي.
    var studyVideo by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var isDownloadingAttachmentId by remember { mutableStateOf<String?>(null) }
    var isSending by remember { mutableStateOf(false) }
    // فشل الإرسال بيبان كسطر ثابت فوق مربع الكتابة مع زر «جرّب تاني»،
    // مش توست بيختفي والمستخدم يفتكر إن الرسالة اتبعتت.
    var sendErrorText by remember { mutableStateOf<String?>(null) }
    var failedSendText by remember { mutableStateOf<String?>(null) }

    // Voice recording & playback state
    var isRecordingVoice by remember { mutableStateOf(false) }
    // إشارات «بيكتب…»: بتيجي في نفس رد الـpoll، والسيرفر بيمسحها بعد ٥ ثواني،
    // فبنخزّن وقت وصولها ونسقط اللي انتهى.
    var typingSignals by remember { mutableStateOf<List<com.example.domain.server.ServerChatClient.TypingSignal>>(emptyList()) }
    var typingReceivedAt by remember { mutableLongStateOf(0L) }
    var typingTick by remember { mutableIntStateOf(0) }
    var lastTypingSentAt by remember { mutableLongStateOf(0L) }
    var lastReadMessageId by remember { mutableStateOf("") }
    var voiceRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var activeVoiceOutputFile by remember { mutableStateOf<File?>(null) }
    var voiceStartedAt by remember { mutableLongStateOf(0L) }
    var recordingElapsedSec by remember { mutableIntStateOf(0) }
    var liveVoiceAmplitudes by remember { mutableStateOf<List<Float>>(List(18) { 0.2f }) }
    var recordedVoicePreviewFile by remember { mutableStateOf<File?>(null) }
    var recordedVoicePreviewSec by remember { mutableIntStateOf(0) }

    var playingVoiceId by remember { mutableStateOf<String?>(null) }
    var isVoicePaused by remember { mutableStateOf(false) }
    var loadingVoiceId by remember { mutableStateOf<String?>(null) }
    var voicePlaybackProgress by remember { mutableFloatStateOf(0f) }
    var voicePlaybackPositionSec by remember { mutableIntStateOf(0) }
    var voicePlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    fun stopVoicePlayer() {
        runCatching { voicePlayer?.stop() }
        runCatching { voicePlayer?.release() }
        voicePlayer = null
        playingVoiceId = null
        isVoicePaused = false
        voicePlaybackProgress = 0f
        voicePlaybackPositionSec = 0
    }

    fun releaseRecorderSilently() {
        val rec = voiceRecorder
        voiceRecorder = null
        isRecordingVoice = false
        if (rec != null) {
            runCatching { rec.stop() }
            runCatching { rec.release() }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            releaseRecorderSilently()
            stopVoicePlayer()
            runCatching { activeVoiceOutputFile?.delete() }
            runCatching { recordedVoicePreviewFile?.delete() }
        }
    }

    // Live timer & amplitude meter during voice recording
    // إشارة «بيسجل رسالة صوتية» بتنتهي بعد ٥ ثواني، فبنعيدها كل ٣ ثواني
    // طول التسجيل، وبنقفلها لما التسجيل يخلص.
    var wasRecordingVoice by remember { mutableStateOf(false) }
    LaunchedEffect(isRecordingVoice, activeCohortId) {
        if (!isRecordingVoice) {
            // بنبعت «وقفت» بس لو كنا فعلاً بنسجل — مش مع كل فتح للشات.
            if (wasRecordingVoice && activeCohortId.isNotBlank()) {
                runCatching { cohortRepo.sendTyping(activeCohortId, "stopped") }
            }
            wasRecordingVoice = false
            return@LaunchedEffect
        }
        wasRecordingVoice = true
        while (isActive && isRecordingVoice) {
            runCatching { cohortRepo.sendTyping(activeCohortId, "recording") }
            kotlinx.coroutines.delay(3_000)
        }
    }

    LaunchedEffect(isRecordingVoice) {
        if (!isRecordingVoice) return@LaunchedEffect
        while (isActive && isRecordingVoice) {
            val elapsed = ((System.currentTimeMillis() - voiceStartedAt) / 1000L).toInt().coerceAtLeast(0)
            recordingElapsedSec = elapsed
            val amp = runCatching { (voiceRecorder?.maxAmplitude ?: 0) / 20_000f }
                .getOrDefault(0.18f)
                .coerceIn(0.12f, 1f)
            liveVoiceAmplitudes = (liveVoiceAmplitudes.drop(1) + amp)
            if (elapsed >= 600) {
                // Max 10 min per firestore.rules audioDurationSec <= 600
                break
            }
            delay(120L)
        }
    }

    // Live playback progress updater
    LaunchedEffect(playingVoiceId, isVoicePaused) {
        val currentId = playingVoiceId ?: return@LaunchedEffect
        while (isActive && playingVoiceId == currentId && !isVoicePaused) {
            val mp = voicePlayer ?: break
            val pos = runCatching { mp.currentPosition }.getOrDefault(0).coerceAtLeast(0)
            val dur = runCatching { mp.duration }.getOrDefault(0).coerceAtLeast(1)
            voicePlaybackProgress = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            voicePlaybackPositionSec = (pos / 1000).coerceAtLeast(0)
            delay(100L)
        }
    }

    fun playLocalAudioFile(audioId: String, file: File) {
        if (playingVoiceId == audioId) {
            val mp = voicePlayer
            if (mp != null) {
                if (isVoicePaused) {
                    runCatching { mp.start() }
                    isVoicePaused = false
                } else if (runCatching { mp.isPlaying }.getOrDefault(false)) {
                    runCatching { mp.pause() }
                    isVoicePaused = true
                } else {
                    stopVoicePlayer()
                }
                return
            }
        }
        runCatching {
            stopVoicePlayer()
            voicePlayer = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                start()
                setOnCompletionListener { stopVoicePlayer() }
            }
            playingVoiceId = audioId
            isVoicePaused = false
            voicePlaybackProgress = 0f
            voicePlaybackPositionSec = 0
        }.onFailure {
            stopVoicePlayer()
            Toast.makeText(context, "مش قادر أشغّل التسجيل ده", Toast.LENGTH_SHORT).show()
        }
    }

    fun playVoice(message: CloudCohortMessage) {
        val msgId = message.id.ifBlank { "voice_${message.createdAt?.seconds ?: System.currentTimeMillis()}" }
        if (playingVoiceId == msgId && voicePlayer != null) {
            playLocalAudioFile(msgId, File(""))
            return
        }
        val url = message.attachmentUrl?.takeIf { it.isNotBlank() }
        if (url != null) {
            val safeKey = msgId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            val cached = File(context.cacheDir, "voice_url_$safeKey.m4a")
            if (cached.exists() && cached.length() > 0L) {
                playLocalAudioFile(msgId, cached)
                return
            }
            if (loadingVoiceId == msgId) return
            loadingVoiceId = msgId
            scope.launch {
                val downloaded = runCatching {
                    storageClient.downloadUrlToFile(url, cached)
                    cached
                }
                loadingVoiceId = null
                downloaded.onSuccess { file ->
                    android.util.Log.i("VoiceMsg", "downloaded voice bytes=${file.length()} for msg=$msgId")
                    playLocalAudioFile(msgId, file)
                }.onFailure { err ->
                    android.util.Log.w("VoiceMsg", "voice download failed: ${err.message}")
                    runCatching { cached.delete() }
                    Toast.makeText(
                        context,
                        err.message ?: "تعذّر تحميل الرسالة الصوتية",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            return
        }

        val b64 = message.attachmentPreviewBase64
        if (b64.isNullOrBlank()) {
            Toast.makeText(context, "ملف الصوت مش متاح", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            val safeKey = msgId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            val f = File(context.cacheDir, "voice_b64_$safeKey.m4a")
            if (!f.exists() || f.length() == 0L) {
                f.writeBytes(bytes)
            }
            playLocalAudioFile(msgId, f)
        }.onFailure {
            Toast.makeText(context, "مش قادر أشغّل التسجيل ده", Toast.LENGTH_SHORT).show()
        }
    }

    fun startVoiceRecordingInternal() {
        if (isRecordingVoice || isSending) return
        stopVoicePlayer()
        runCatching { recordedVoicePreviewFile?.delete() }
        recordedVoicePreviewFile = null
        recordedVoicePreviewSec = 0

        val out = File(context.cacheDir, "voice_record_${System.currentTimeMillis()}.m4a")
        val ok = runCatching {
            val rec = if (Build.VERSION.SDK_INT >= 31) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioChannels(1)
            if (isServerStorageActive) {
                rec.setAudioSamplingRate(44_100)
                rec.setAudioEncodingBitRate(64_000)
            } else {
                rec.setAudioSamplingRate(16_000)
                rec.setAudioEncodingBitRate(24_000)
            }
            rec.setOutputFile(out.absolutePath)
            rec.prepare()
            rec.start()
            voiceRecorder = rec
            activeVoiceOutputFile = out
            voiceStartedAt = System.currentTimeMillis()
            recordingElapsedSec = 0
            liveVoiceAmplitudes = List(18) { 0.2f }
            true
        }.getOrDefault(false)
        if (ok) {
            isRecordingVoice = true
            android.util.Log.i("VoiceMsg", "recording started -> ${out.absolutePath}")
            scope.launch { cohortRepo.sendTyping(activeCohortId, "recording") }
        } else {
            runCatching { out.delete() }
            Toast.makeText(context, "مش قادر أبدأ التسجيل. اتأكد من إذن المايك.", Toast.LENGTH_LONG).show()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceRecordingInternal()
        } else {
            Toast.makeText(context, "التسجيل الصوتي بيحتاج إذن الميكروفون", Toast.LENGTH_SHORT).show()
        }
    }

    // إفصاح صريح قبل أول طلب إذن ميكروفون — جوجل بلاي بترفض التطبيقات اللي بتطلب
    // الميكروفون من غير ما تقول للمستخدم ليه.
    var showMicDisclosure by remember { mutableStateOf(false) }

    fun requestAndStartVoiceRecording() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startVoiceRecordingInternal()
        } else {
            showMicDisclosure = true
        }
    }

    fun cancelVoiceRecordingOrPreview() {
        if (playingVoiceId == "voice_preview_local") {
            stopVoicePlayer()
        }
        releaseRecorderSilently()
        runCatching { activeVoiceOutputFile?.delete() }
        activeVoiceOutputFile = null
        runCatching { recordedVoicePreviewFile?.delete() }
        recordedVoicePreviewFile = null
        recordedVoicePreviewSec = 0
        recordingElapsedSec = 0
    }

    fun stopVoiceRecordingToPreview(): Pair<File, Int>? {
        val rec = voiceRecorder ?: return null
        val seconds = ((System.currentTimeMillis() - voiceStartedAt) / 1000L).toInt().coerceIn(1, 600)
        val file = activeVoiceOutputFile
        voiceRecorder = null
        activeVoiceOutputFile = null
        isRecordingVoice = false
        runCatching { rec.stop() }
        runCatching { rec.release() }
        if (file == null || !file.exists() || file.length() == 0L) {
            runCatching { file?.delete() }
            Toast.makeText(context, "التسجيل فاضي، جرّب تاني", Toast.LENGTH_SHORT).show()
            return null
        }
        recordedVoicePreviewFile = file
        recordedVoicePreviewSec = seconds
        android.util.Log.i("VoiceMsg", "recording stopped bytes=${file.length()} sec=$seconds")
        return file to seconds
    }

    fun uploadAndSendVoiceFile(file: File, durationSec: Int) {
        android.util.Log.i("VoiceMsg", "send attempt bytes=${file.length()} sec=$durationSec " +
            "serverActive=$isServerStorageActive sending=$isSending")
        if (isSending) return
        if (playingVoiceId == "voice_preview_local") {
            stopVoicePlayer()
        }
        val replyIdSnapshot = replyToMessageId
        val replySnapshot = replyPreview
        replyToMessageId = null
        replyPreview = null
        recordedVoicePreviewFile = null
        recordedVoicePreviewSec = 0
        isSending = true
        isUploadingToServer = isServerStorageActive
        uploadProgressFraction = 0f

        scope.launch {
            try {
                if (isServerStorageActive) {
                    if (file.length() > ServerStorageClient.MAX_BYTES) {
                        Toast.makeText(context, "التسجيل أكبر من ٥٠٠ ميجا", Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    val pathHint = ServerStorageClient.suggestPath(activeCohortId, "voice", "m4a")
                    val uploadedPath = storageClient.uploadFile(
                        file = file,
                        contentType = "audio/mp4",
                        pathHint = pathHint
                    ) { sent, total ->
                        uploadProgressFraction = (sent.toFloat() / total.coerceAtLeast(1L)).coerceIn(0f, 1f)
                    }
                    val downloadUrl = storageClient.downloadUrl(uploadedPath)
                    android.util.Log.i("VoiceMsg", "uploaded path=$uploadedPath url=$downloadUrl")
                    val res = cohortRepo.sendMessage(
                        rawCohortId = activeCohortId,
                        senderName = displayName,
                        text = "",
                        replyToId = replyIdSnapshot,
                        replyToPreview = replySnapshot,
                        attachmentType = "AUDIO",
                        attachmentName = "تسجيل صوتي",
                        attachmentPreviewBase64 = null,
                        attachmentUrl = downloadUrl,
                        audioDurationSec = durationSec.coerceIn(1, 600)
                    )
                    res.onFailure { err ->
                        android.util.Log.e("VoiceMsg", "server branch send failed: ${err.javaClass.simpleName}: ${err.message}")
                        Toast.makeText(
                            context,
                            com.hawas.study.dofaati.data.CloudErrorMessages.fromRaw(err.message, true),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    if (file.length() > 520_000L) {
                        Toast.makeText(
                            context,
                            "التسجيل طويل أوي وميزة السيرفر مقفولة. فعّل سيرفر الملفات أو سجّل مقطع أقصر.",
                            Toast.LENGTH_LONG
                        ).show()
                        return@launch
                    }
                    val b64 = withContext(Dispatchers.IO) {
                        Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
                    }
                    android.util.Log.i("VoiceMsg", "base64 branch bytes=${b64.length}")
                    val res = cohortRepo.sendMessage(
                        rawCohortId = activeCohortId,
                        senderName = displayName,
                        text = "",
                        replyToId = replyIdSnapshot,
                        replyToPreview = replySnapshot,
                        attachmentType = "AUDIO",
                        attachmentName = "تسجيل صوتي",
                        attachmentPreviewBase64 = b64,
                        audioDurationSec = durationSec.coerceIn(1, 600)
                    )
                    res.onFailure { err ->
                        android.util.Log.e("VoiceMsg", "base64 branch send failed: ${err.javaClass.simpleName}: ${err.message}")
                        Toast.makeText(
                            context,
                            com.hawas.study.dofaati.data.CloudErrorMessages.fromRaw(err.message, true),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("VoiceMsg", "voice send threw ${e.javaClass.simpleName}: ${e.message}", e)
                // رسالة مفهومة للمستخدم بدل نص الخطأ الخام، ومفيش أي ادعاء نجاح:
                // الرسالة مش بتتبعت خالص لو الرفع فشل.
                val friendly = if (e is com.example.domain.server.ServerStorageException) {
                    "مش قادر أرفع التسجيل، جرّب تاني"
                } else {
                    "تعذّر رفع الرسالة الصوتية للسيرفر، جرّب تاني"
                }
                Toast.makeText(context, friendly, Toast.LENGTH_LONG).show()
            } finally {
                runCatching { file.delete() }
                isUploadingToServer = false
                uploadProgressFraction = 0f
                isSending = false
            }
        }
    }

    fun stopVoiceRecordingAndSend() {
        val captured = stopVoiceRecordingToPreview() ?: return
        uploadAndSendVoiceFile(captured.first, captured.second)
    }

    // إرسال ملف من التليفون: بأصله كاملًا على ServerStorageClient لحد ٥٠٠ ميجا بدون تحميله في الرام.
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val meta = withContext(Dispatchers.IO) {
                    inspectPickedUri(context, uri, fallbackMime = "application/octet-stream", fallbackExt = "bin")
                }
                if (isServerStorageActive) {
                    when {
                        meta.sizeBytes == 0L -> {
                            Toast.makeText(context, "الملف فاضي", Toast.LENGTH_SHORT).show()
                        }
                        meta.sizeBytes > ServerStorageClient.MAX_BYTES -> {
                            Toast.makeText(
                                context,
                                "الملف أكبر من ٥٠٠ ميجا — الحد الأقصى ٥٠٠ ميجا",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        else -> {
                            pendingImageBase64 = null
                            pendingFileBase64 = null
                            pendingFileUrl = null
                            pendingRawAttachment = meta
                            pendingRawAttachmentType = "FILE"
                            pendingFileTitle = meta.displayName
                            Toast.makeText(context, "الملف جاهز بأصله — دوس إرسال 📎", Toast.LENGTH_SHORT).show()
                        }
                    }
                } else {
                    val bytes = withContext(Dispatchers.IO) {
                        runCatching {
                            if (meta.sizeBytes > 500_000L) null
                            else context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        }.getOrNull()
                    }
                    when {
                        meta.sizeBytes > 500_000L || (bytes != null && bytes.size > 500_000) -> {
                            Toast.makeText(
                                context,
                                "ميزة سيرفر الملفات مقفولة — الحد بدون السيرفر ٥٠٠ كيلو",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        bytes == null || bytes.isEmpty() -> {
                            Toast.makeText(context, "مش قادر أقرا الملف ده", Toast.LENGTH_SHORT).show()
                        }
                        else -> {
                            pendingRawAttachment = null
                            pendingRawAttachmentType = null
                            pendingFileBase64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                            pendingFileTitle = meta.displayName
                            Toast.makeText(context, "الملف جاهز — دوس إرسال", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    var showCreateRoomDialog by remember { mutableStateOf(false) }
    var showAttachLinkDialog by remember { mutableStateOf(false) }
    var reactionMenuForId by remember { mutableStateOf<String?>(null) }

    // اختيار الصورة: ممنوع أي ضغط لما سيرفر التخزين مفعّل — بنرفع الأصل زي ما هو لحد ٥٠٠ ميجا.
    val launchImagePicker = com.example.studytools.files.rememberSingleImagePickerWithFallback { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                if (isServerStorageActive) {
                    val meta = withContext(Dispatchers.IO) {
                        inspectPickedUri(context, uri, fallbackMime = "image/jpeg", fallbackExt = "jpg")
                    }
                    when {
                        meta.sizeBytes == 0L -> {
                            Toast.makeText(context, "الصورة فاضية", Toast.LENGTH_SHORT).show()
                        }
                        meta.sizeBytes > ServerStorageClient.MAX_BYTES -> {
                            Toast.makeText(context, "حجم الصورة أكبر من ٥٠٠ ميجا", Toast.LENGTH_LONG).show()
                        }
                        else -> {
                            pendingImageBase64 = null
                            pendingFileBase64 = null
                            pendingFileUrl = null
                            val editBitmap = withContext(Dispatchers.IO) {
                                fun decodeSample(sample: Int): android.graphics.Bitmap? = runCatching {
                                    context.contentResolver.openInputStream(meta.uri)?.use { stream ->
                                        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                                        android.graphics.BitmapFactory.decodeStream(stream, null, opts)
                                    }
                                }.getOrNull()
                                decodeSample(1) ?: decodeSample(2) ?: decodeSample(4)
                            }
                            if (editBitmap != null) {
                                imageEditOriginal = meta
                                imageEditSource = editBitmap
                            } else {
                                pendingRawAttachment = meta
                                pendingRawAttachmentType = "IMAGE"
                                pendingFileTitle = meta.displayName
                                Toast.makeText(context, "الصورة كبيرة على المحرر — هتتبعت زي ما هي 📸", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                } else {
                    val encoded = DofaatiCohortFirestoreRepository.compressImageUriForFirestore(context, uri)
                    if (encoded != null) {
                        pendingRawAttachment = null
                        pendingRawAttachmentType = null
                        pendingImageBase64 = encoded
                        Toast.makeText(context, "تم تجهيز الصورة للإرسال 📸", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "تعذر تجهيز الصورة، اختر صورة أخرى", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    fun openRemoteOrLocalAttachment(msg: CloudCohortMessage) {
        val b64 = msg.attachmentPreviewBase64
        val url = msg.attachmentUrl
        if (!b64.isNullOrBlank()) {
            val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
            if (bytes != null) {
                viewerBytes = bytes
                viewerName = msg.attachmentName ?: "ملف"
                return
            }
        }
        if (url.isNullOrBlank()) {
            Toast.makeText(context, "الملف مش موجود", Toast.LENGTH_SHORT).show()
            return
        }
        if (msg.attachmentType == "IMAGE") {
            fullScreenImageUrl = url
            return
        }
        if (msg.attachmentType == "VIDEO" || isVideoSource(msg.attachmentName ?: url)) {
            studyVideo = url to (msg.attachmentName ?: "فيديو")
            return
        }
        val isOurServer = userSettings.serverBaseUrl.isNotBlank() &&
            url.startsWith(userSettings.serverBaseUrl.trim().trimEnd('/'))
        if (!isOurServer) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }.onFailure {
                Toast.makeText(context, "الرابط غير صالح", Toast.LENGTH_SHORT).show()
            }
            return
        }
        if (isDownloadingAttachmentId == msg.id) return
        isDownloadingAttachmentId = msg.id
        scope.launch {
            val rawName = (msg.attachmentName ?: "attachment").replace(Regex("[\\\\/:*?\"<>|]"), "_")
            val targetDir = File(context.cacheDir, "shared_chat_files").apply { mkdirs() }
            val targetFile = File(targetDir, "${msg.id.take(12)}_$rawName")
            val downloaded = runCatching {
                if (!targetFile.exists() || targetFile.length() == 0L) {
                    storageClient.downloadUrlToFile(url, targetFile)
                }
                targetFile
            }
            isDownloadingAttachmentId = null
            downloaded.onSuccess { file ->
                val ext = file.extension.lowercase()
                if (isVideoSource(file.name, MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext))) {
                    studyVideo = url to (msg.attachmentName ?: file.name)
                    return@onSuccess
                }
                val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
                val opened = runCatching {
                    val contentUri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file
                    )
                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(contentUri, mime)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(viewIntent, msg.attachmentName ?: "فتح الملف"))
                }
                if (opened.isFailure) {
                    if (file.length() <= 15L * 1024 * 1024) {
                        viewerBytes = runCatching { file.readBytes() }.getOrNull()
                        viewerName = msg.attachmentName ?: file.name
                    } else {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }.onFailure {
                            Toast.makeText(context, "مفيش تطبيق على جهازك بيفتح النوع ده من الملفات", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }.onFailure { err ->
                runCatching { targetFile.delete() }
                Toast.makeText(context, err.message ?: "تعذّر تنزيل الملف", Toast.LENGTH_LONG).show()
            }
        }
    }

    // 1. العضوية على السيرفر هي البوابة: مفيش قراءة ولا كتابة قبلها، ومفيش إنشاء غرفة من هنا.
    LaunchedEffect(activeCohortId, uid, membershipRetry) {
        isJoiningRoom = true
        streamError = null
        val grade = userSettings.studentGradeYear.ifBlank { "الصف الثالث الثانوي" }
        // Firestore مش فيه الدفعة في نسخة المتجر (backend=server)، فبناخد
        // الحالة من السيرفر نفسه قبل ما نقول «الدفعة مش موجودة».
        val firestoreState = cohortRepo.cohortJoinState(activeCohortId)
        val joinState = if (firestoreState == "NO_ROOM") {
            com.hawas.study.dofaati.data.serverCohortJoinState(context, activeCohortId) ?: firestoreState
        } else {
            firestoreState
        }
        when (joinState) {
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
                val repaired = cohortRepo.ensureSupervisorMembershipIfCreator(activeCohortId)
                isJoiningRoom = false
                isConfirmedMember = repaired
                if (!repaired) {
                    streamError = "مش قادر أتأكد من عضويتك في الدفعة دلوقتي. " +
                        "لو انت مش عضو، اطلب الانضمام بكود الدفعة؛ ولو انت عضو، اسحب لتحديث."
                }
            }
        }
    }

    // 2. Observe available rooms for current user
    LaunchedEffect(uid) {
        cohortRepo.observeCohortRooms()
            .catch { e ->
                if (e is CancellationException) throw e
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
                cohortRepo.typingSignals.collect { list ->
                    typingSignals = list
                    typingReceivedAt = android.os.SystemClock.elapsedRealtime()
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

    // فتح الشات = قراية: read-all مرة واحدة لكل دفعة (مش نداء لكل رسالة).
    LaunchedEffect(activeCohortId, isConfirmedMember) {
        if (!isConfirmedMember || activeCohortId.isBlank()) return@LaunchedEffect
        val left = runCatching { cohortRepo.markAllRead(activeCohortId) }.getOrNull()
        android.util.Log.i("ChatRead", "read-all $activeCohortId unread=$left")
        if (left != null && left >= 0) {
            com.hawas.study.dofaati.data.DofaatiUnread.setOne(activeCohortId, left)
        }
    }

    // عدّاد ثانية: الإشارة بتنتهي لوحدها على السيرفر بعد ٥ ثواني، فلو الشاشة
    // مستنية رسالة جديدة (long-poll واقف) لازم نمسحها من عندنا كمان.
    LaunchedEffect(activeCohortId) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            typingTick++
        }
    }

    // علامة مقروء: أول ما آخر رسالة من غيري تظهر على الشاشة، بنعلّمها مقروءة.
    // (السيرفر بيرجّع عدد غير المقروء مش «مين قرأ»، فالعلامة اللي بتظهر للطرف
    // التاني هي إن عدّاده بينزل لصفر.)
    LaunchedEffect(activeCohortId, messages.size, isConfirmedMember) {
        if (!isConfirmedMember || activeCohortId.isBlank()) return@LaunchedEffect
        val myUid = com.example.domain.firebase.FirebaseSessionManager.currentUidOrAuthUid().orEmpty()
        val lastIncoming = messages.lastOrNull { it.senderUid.isNotBlank() && it.senderUid != myUid && !it.deleted }
        val mid = lastIncoming?.id?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (mid == lastReadMessageId) return@LaunchedEffect
        lastReadMessageId = mid
        val left = runCatching { cohortRepo.markMessageRead(activeCohortId, mid) }.getOrNull()
        android.util.Log.i("ChatRead", "marked $mid read, unread=$left")
        // الرقم اللي رجع من السيرفر هو الحقيقة — بنحدّث بيه عدّاد الـbadge
        if (left != null && left >= 0) {
            com.hawas.study.dofaati.data.DofaatiUnread.setOne(activeCohortId, left)
        }
    }

    viewerBytes?.let { bytes ->
        CloudAttachmentViewerDialog(
            bytes = bytes,
            fileName = viewerName,
            onClose = { viewerBytes = null }
        )
    }

    studyVideo?.let { (videoSource, videoTitle) ->
        StudyVideoPlayerOverlay(
            source = videoSource,
            title = videoTitle,
            onClose = { studyVideo = null }
        )
    }

    fullScreenImageUrl?.let { imgUrl ->
        Dialog(onDismissRequest = { fullScreenImageUrl = null }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF0F172A),
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight()
            ) {
                Box(modifier = Modifier.padding(10.dp)) {
                    val req = remember(imgUrl, legacyServerToken, cachedFirebaseIdToken) {
                        ImageRequest.Builder(context)
                            .data(imgUrl)
                            .crossfade(true)
                            .apply {
                                val base = userSettings.serverBaseUrl.trim().trimEnd('/')
                                if (base.isNotBlank() && imgUrl.startsWith(base)) {
                                    if (legacyServerToken.isNotBlank() && !imgUrl.contains("token=")) {
                                        addHeader("X-Token", legacyServerToken)
                                    } else if (legacyServerToken.isBlank() && !cachedFirebaseIdToken.isNullOrBlank()) {
                                        addHeader("Authorization", "Bearer $cachedFirebaseIdToken")
                                    }
                                }
                            }
                            .build()
                    }
                    AsyncImage(
                        model = req,
                        contentDescription = "معاينة الصورة بالأصل",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 220.dp, max = 560.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    IconButton(
                        onClick = { fullScreenImageUrl = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White)
                    }
                }
            }
        }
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
                                val bytes = Base64.decode(roomImage, Base64.DEFAULT)
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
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
                        shape = RoundedCornerShape(10.dp),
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
                        text = "ابدأ بأول رسالة، أو شارك تسجيل صوتي أو صورة بجودتها الأصلية أو ملف لحد ٥٠٠ ميجا.",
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
                        val msgAudioKey = msg.id.ifBlank { "voice_${msg.createdAt?.seconds ?: 0L}" }
                        val isThisAudioActive = playingVoiceId == msgAudioKey
                        CloudChatMessageBubble(
                            message = msg,
                            isMe = isMe,
                            serverBaseUrl = userSettings.serverBaseUrl,
                            serverToken = legacyServerToken,
                            firebaseIdToken = cachedFirebaseIdToken,
                            isPlayingAudio = isThisAudioActive && !isVoicePaused,
                            isAudioLoading = loadingVoiceId == msgAudioKey,
                            audioProgress = if (isThisAudioActive) voicePlaybackProgress else 0f,
                            audioElapsedSec = if (isThisAudioActive) voicePlaybackPositionSec else 0,
                            isDownloadingFile = isDownloadingAttachmentId == msg.id,
                            onPlayAudio = { playVoice(msg) },
                            onReport = { reportTarget = msg },
                            showReactionPicker = reactionMenuForId == msg.id,
                            onToggleReactionPicker = {
                                reactionMenuForId = if (reactionMenuForId == msg.id) null else msg.id
                            },
                            // «تنزيل» = حفظ حقيقي على الجهاز (استوديو/تنزيلات) عبر MediaStore،
                            // مش مجرد فتح الملف. الفتح لسه موجود بالضغط على الرسالة نفسها.
                            onDownload = if (msg.attachmentUrl.isNullOrBlank()) null else ({
                                val saveUrl = msg.attachmentUrl.orEmpty()
                                scope.launch {
                                    try {
                                        val rawName = (msg.attachmentName ?: "attachment")
                                            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                                        val dir = File(context.cacheDir, "saved_chat_files").apply { mkdirs() }
                                        val target = File(dir, "${msg.id.take(12)}_$rawName")
                                        if (!target.exists() || target.length() == 0L) {
                                            storageClient.downloadUrlToFile(saveUrl, target)
                                        }
                                        val mime = MimeTypeMap.getSingleton()
                                            .getMimeTypeFromExtension(target.extension.lowercase().orEmpty())
                                            ?: "application/octet-stream"
                                        val ok = withContext(Dispatchers.IO) {
                                            saveAttachmentToMediaStore(context, target, rawName, mime)
                                        }
                                        val where = if (mime.startsWith("image/") || mime.startsWith("video/")) "الاستوديو ✅" else "التنزيلات ✅"
                                        Toast.makeText(
                                            context,
                                            if (ok) "اتحفظ في $where" else "مقدرتش أحفظ الملف",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "مقدرتش أنزّل الملف — جرّب تاني", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }),
                            onShare = if (msg.attachmentUrl.isNullOrBlank()) null else ({
                                val shareUrl = msg.attachmentUrl.orEmpty()
                                scope.launch {
                                    val rawName = (msg.attachmentName ?: "attachment").replace(Regex("[\\\\/:*?\"<>|]"), "_")
                                    val dir = File(context.cacheDir, "shared_chat_files").apply { mkdirs() }
                                    val target = File(dir, "${msg.id.take(12)}_$rawName")
                                    val file = runCatching {
                                        if (!target.exists() || target.length() == 0L) {
                                            storageClient.downloadUrlToFile(shareUrl, target)
                                        }
                                        target
                                    }.getOrNull()
                                    val mime = MimeTypeMap.getSingleton()
                                        .getMimeTypeFromExtension(file?.extension?.lowercase().orEmpty()) ?: "*/*"
                                    val intent = if (file != null && file.length() > 0L) {
                                        runCatching {
                                            val uri = FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                file
                                            )
                                            Intent(Intent.ACTION_SEND).apply {
                                                type = mime
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                        }.getOrElse {
                                            Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, shareUrl)
                                            }
                                        }
                                    } else {
                                        Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, shareUrl)
                                        }
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(intent, "مشاركة الملف"))
                                    }
                                }
                            }),
                            onReact = { emoji ->
                                reactionMenuForId = null
                                scope.launch {
                                    cohortRepo.reactToMessage(activeCohortId, msg.id, emoji, msg.reactions)
                                }
                            },
                            onReply = {
                                reactionMenuForId = null
                                val snippet = when {
                                    msg.text.isNotBlank() -> msg.text
                                    msg.attachmentType == "AUDIO" -> "🎤 رسالة صوتية (${formatVoiceClock(msg.audioDurationSec)})"
                                    msg.attachmentType == "IMAGE" -> "📸 صورة"
                                    !msg.attachmentName.isNullOrBlank() -> "📎 ${msg.attachmentName}"
                                    else -> "مرفق"
                                }
                                replyToMessageId = msg.id.takeIf { it.isNotBlank() }
                                replyPreview = "${msg.senderName}: $snippet".take(120)
                            },
                            canDelete = isMe || iAmSupervisor,
                            onDelete = {
                                reactionMenuForId = null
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
                            onOpenFile = { openRemoteOrLocalAttachment(msg) },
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

        // Upload progress indicator bar
        if (isUploadingToServer) {
            Surface(
                color = Color(0xFFEEF2FF),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    val pct = (uploadProgressFraction * 100).toInt().coerceIn(0, 100)
                    Text(
                        text = "جاري رفع المرفق بأصله إلى السيرفر... $pct%",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF3730A3)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    if (uploadProgressFraction > 0f) {
                        LinearProgressIndicator(
                            progress = { uploadProgressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = Color(0xFF4F46E5)
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = Color(0xFF4F46E5)
                        )
                    }
                }
            }
        }

        // Reply or Attachment Preview Strip
        if (
            replyPreview != null ||
            pendingImageBase64 != null ||
            pendingFileBase64 != null ||
            pendingFileUrl != null ||
            pendingRawAttachment != null
        ) {
            Surface(
                color = Color(0xFFE0E7FF),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (pendingRawAttachment != null && pendingRawAttachmentType == "IMAGE") {
                        AsyncImage(
                            model = pendingRawAttachment?.uri,
                            contentDescription = "معاينة الصورة",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }
                    Text(
                        text = buildString {
                            replyPreview?.let { append("↩️ رد على: $it ") }
                            if (pendingImageBase64 != null || pendingRawAttachmentType == "IMAGE") {
                                val sizeTxt = pendingRawAttachment?.sizeBytes?.let { formatBytesReadable(it) }.orEmpty()
                                append(if (sizeTxt.isNotBlank()) "📸 صورة أصلية ($sizeTxt) " else "📸 صورة جاهزة ")
                            }
                            if (pendingRawAttachmentType == "FILE" || pendingFileBase64 != null || pendingFileUrl != null) {
                                val sizeTxt = pendingRawAttachment?.sizeBytes?.let { formatBytesReadable(it) }.orEmpty()
                                val title = pendingFileTitle ?: "ملف"
                                append(if (sizeTxt.isNotBlank()) "📎 $title ($sizeTxt)" else "📎 $title")
                            }
                        },
                        fontSize = 11.5.sp,
                        color = Color(0xFF1E1B4B),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            replyToMessageId = null
                            replyPreview = null
                            pendingImageBase64 = null
                            pendingFileBase64 = null
                            pendingFileTitle = null
                            pendingFileUrl = null
                            pendingRawAttachment = null
                            pendingRawAttachmentType = null
                        },
                        enabled = !isSending && !uploadAdminOnly,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "إلغاء", tint = Color(0xFF1E1B4B), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Bottom Composer Bar (WhatsApp-style voice recording/preview bar OR text/attachment composer)
        Surface(
            color = Color.White,
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
        ) {
            sendErrorText?.let { err ->
                ServerUnavailableCard(
                    message = err,
                    onRetry = {
                        // بنرجّع النص اللي فشل للمربع عشان المستخدم يبعته تاني.
                        messageInput = failedSendText.orEmpty()
                        sendErrorText = null
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
            if (isRecordingVoice || recordedVoicePreviewFile != null) {
                val previewFile = recordedVoicePreviewFile
                val isPreviewPlaying = playingVoiceId == "voice_preview_local" && !isVoicePaused
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("cloud_chat_voice_bar"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Cancel / Trash button
                    IconButton(
                        onClick = { cancelVoiceRecordingOrPreview() },
                        enabled = !isSending && !uploadAdminOnly,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFEE2E2))
                            .testTag("cloud_chat_voice_cancel_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "إلغاء التسجيل",
                            tint = Color(0xFFDC2626)
                        )
                    }

                    if (isRecordingVoice) {
                        // Live recording timer & waveform
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color(0xFFFEF2F2))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFDC2626))
                            )
                            Text(
                                text = formatVoiceClock(recordingElapsedSec),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color(0xFF991B1B),
                                modifier = Modifier.testTag("cloud_chat_voice_timer")
                            )
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(22.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                liveVoiceAmplitudes.forEach { amp ->
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .fillMaxHeight(amp.coerceIn(0.18f, 1f))
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(Color(0xFFDC2626))
                                    )
                                }
                            }
                        }

                        // Stop to preview button
                        IconButton(
                            onClick = { stopVoiceRecordingToPreview() },
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFF1F5F9))
                                .testTag("cloud_chat_voice_stop_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = "إيقاف للمعاينة",
                                tint = Color(0xFF0F172A)
                            )
                        }

                        // Direct WhatsApp-style Send button
                        FilledIconButton(
                            onClick = { stopVoiceRecordingAndSend() },
                            enabled = !isSending && !uploadAdminOnly,
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFF16A34A)),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("cloud_chat_record_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "إرسال التسجيل", tint = Color.White)
                        }
                    } else if (previewFile != null) {
                        // Recorded voice preview bar before sending
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color(0xFFEEF2FF))
                                .clickable { playLocalAudioFile("voice_preview_local", previewFile) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isPreviewPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPreviewPlaying) "إيقاف مؤقت" else "استماع للتسجيل",
                                tint = Color(0xFF4F46E5),
                                modifier = Modifier.size(24.dp)
                            )
                            VoiceWaveformBars(
                                seedKey = previewFile.name,
                                progress = if (playingVoiceId == "voice_preview_local") voicePlaybackProgress else 0f,
                                activeColor = Color(0xFF4F46E5),
                                inactiveColor = Color(0xFFA5B4FC),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(22.dp)
                            )
                            Text(
                                text = formatVoiceClock(
                                    if (playingVoiceId == "voice_preview_local") voicePlaybackPositionSec else recordedVoicePreviewSec
                                ),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                color = Color(0xFF312E81)
                            )
                        }

                        FilledIconButton(
                            onClick = { uploadAndSendVoiceFile(previewFile, recordedVoicePreviewSec) },
                            enabled = !isSending && !uploadAdminOnly,
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFF16A34A)),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("cloud_chat_voice_send_btn")
                        ) {
                            if (isSending) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "إرسال التسجيل الصوتي", tint = Color.White)
                            }
                        }
                    }
                }
            } else {
                if (uploadAdminOnly) {
                    // سطر صغير واضح بدل ما نقفل الكتابة أو نغيّر نص المربع:
                    // الرفع والتسجيل للمشرف، والرسائل النصية لكل الأعضاء.
                    Text(
                        text = "الرفع والتسجيل للمشرف فقط · الرسائل النصية متاحة لك",
                        fontSize = 11.sp,
                        color = Color(0xFF64748B),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, top = 4.dp)
                            .testTag("cloud_chat_upload_hint")
                    )
                }
                // «بيكتب…» / «بيبعت رسالة صوتية» — سطر واحد رفيع فوق مربع الكتابة
                run {
                    val now = android.os.SystemClock.elapsedRealtime()
                    val myUid = com.example.domain.firebase.FirebaseSessionManager.currentUidOrAuthUid().orEmpty()
                    val fresh = typingSignals.filter { sig ->
                        sig.uid.isNotBlank() && sig.uid != myUid &&
                            now - typingReceivedAt < (sig.expiresInSec * 1000).toLong().coerceAtLeast(1500L)
                    }
                    // typingTick في المفتاح عشان السطر يتحدّث كل ثانية لوحده
                    if (fresh.isNotEmpty() || typingTick >= 0) {
                        val recording = fresh.any { it.state == "recording" }
                        val names = fresh.map { it.name.ifBlank { "عضو" } }.distinct()
                        val line = when {
                            fresh.isEmpty() -> ""
                            recording && names.size == 1 -> names.first() + " بيسجل رسالة صوتية…"
                            recording -> names.size.toString() + " بيسجلوا رسائل صوتية…"
                            names.size == 1 -> names.first() + " بيكتب…"
                            else -> names.size.toString() + " بيكتبوا…"
                        }
                        if (line.isNotBlank()) {
                            Text(
                                text = line,
                                fontSize = 11.sp,
                                color = Color(0xFF4F46E5),
                                fontFamily = ReadexProFontFamily,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, bottom = 2.dp)
                                    .testTag("cloud_chat_typing_indicator")
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = { requestAndStartVoiceRecording() },
                        enabled = !isSending && !uploadAdminOnly,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFEEF2FF))
                            .testTag("cloud_chat_record_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "تسجيل صوتي",
                            tint = Color(0xFF4F46E5)
                        )
                    }
                    IconButton(
                        onClick = { launchImagePicker() },
                        enabled = !isSending && !uploadAdminOnly,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("cloud_chat_attach_photo_btn")
                    ) {
                        Icon(Icons.Default.Photo, contentDescription = "إرفاق صورة", tint = Color(0xFF4F46E5))
                    }
                    IconButton(
                        onClick = { runCatching { filePicker.launch("*/*") } },
                        enabled = !isSending && !uploadAdminOnly,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("cloud_chat_attach_file_btn")
                    ) {
                        Icon(Icons.Default.AttachFile, contentDescription = "إرفاق ملف", tint = Color(0xFF4F46E5))
                    }
                    IconButton(
                        onClick = { showAttachLinkDialog = true },
                        enabled = !isSending && !uploadAdminOnly,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("cloud_chat_attach_link_btn")
                    ) {
                        Icon(Icons.Default.Link, contentDescription = "إرفاق رابط", tint = Color(0xFF4F46E5))
                    }

                    OutlinedTextField(
                        value = messageInput,
                        onValueChange = { newText ->
                            messageInput = newText
                            val now = android.os.SystemClock.elapsedRealtime()
                            if (newText.isBlank()) {
                                if (lastTypingSentAt != 0L) {
                                    lastTypingSentAt = 0L
                                    scope.launch { cohortRepo.sendTyping(activeCohortId, "stopped") }
                                }
                            } else if (now - lastTypingSentAt > 3_000L) {
                                // الإشارة بتنتهي بعد ٥ ثواني، فبنبعت كل ٣
                                lastTypingSentAt = now
                                scope.launch { cohortRepo.sendTyping(activeCohortId, "typing") }
                            }
                        },
                        // إعداد «الرفع للمشرف فقط» بيمنع الرفع والتسجيل بس.
                        // كان بيقفل مربع الكتابة والزرار، فطلبة أي دفعة بالإعداد
                        // الافتراضي ما كانوش يقدروا يكتبوا ولا كلمة.
                        enabled = true,
                        placeholder = {
                            Text("اكتب رسالة لدفعتك...", fontSize = 13.sp)
                        },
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
                            val rawMeta = pendingRawAttachment
                            val rawType = pendingRawAttachmentType
                            val attType = when {
                                rawMeta != null && rawType != null -> rawType
                                pendingImageBase64 != null -> "IMAGE"
                                pendingFileBase64 != null -> "FILE"
                                pendingFileUrl != null -> "LINK"
                                else -> "NONE"
                            }
                            // ممنوع زرار شكله شغال ويرجع بصمت: لو فيه مرفق
                            // والرفع مقفول، بنقول للمستخدم.
                            if (textToSend.isBlank() && attType == "NONE") {
                                Toast.makeText(context, "اكتب رسالة الأول", Toast.LENGTH_SHORT).show()
                                return@FilledIconButton
                            }
                            if (attType != "NONE" && uploadAdminOnly && textToSend.isBlank()) {
                                Toast.makeText(context, "رفع الملفات للمشرف فقط — اكتب رسالة نصية عادي", Toast.LENGTH_LONG).show()
                                return@FilledIconButton
                            }

                            isSending = true
                            android.util.Log.i("DofaatiCloud", "send tapped len=${textToSend.length} att=$attType adminOnly=$uploadAdminOnly")
                            val replyIdSnapshot = replyToMessageId
                            val replySnapshot = replyPreview
                            val imgSnapshot = pendingImageBase64
                            val fileTitleSnapshot = pendingFileTitle
                            val fileUrlSnapshot = pendingFileUrl
                            val fileB64Snapshot = pendingFileBase64

                            messageInput = ""
                            if (lastTypingSentAt != 0L) {
                                lastTypingSentAt = 0L
                                scope.launch { cohortRepo.sendTyping(activeCohortId, "stopped") }
                            }
                            replyToMessageId = null
                            replyPreview = null
                            pendingImageBase64 = null
                            pendingFileBase64 = null
                            pendingFileTitle = null
                            pendingFileUrl = null
                            pendingRawAttachment = null
                            pendingRawAttachmentType = null

                            scope.launch {
                                try {
                                    var finalAttachmentUrl = fileUrlSnapshot
                                    if (rawMeta != null && rawType != null) {
                                        isUploadingToServer = true
                                        uploadProgressFraction = 0f
                                        val kind = if (rawType == "IMAGE") "img" else "files"
                                        val pathHint = ServerStorageClient.suggestPath(
                                            cohortId = activeCohortId,
                                            kind = kind,
                                            extension = rawMeta.extension
                                        )
                                        val uploadedPath = storageClient.uploadUri(
                                            context = context,
                                            uri = rawMeta.uri,
                                            contentType = rawMeta.mimeType,
                                            pathHint = pathHint
                                        ) { sent, total ->
                                            uploadProgressFraction =
                                                (sent.toFloat() / total.coerceAtLeast(1L)).coerceIn(0f, 1f)
                                        }
                                        finalAttachmentUrl = storageClient.downloadUrl(uploadedPath)
                                    }

                                    val res = cohortRepo.sendMessage(
                                        rawCohortId = activeCohortId,
                                        senderName = displayName,
                                        text = textToSend,
                                        replyToId = replyIdSnapshot,
                                        replyToPreview = replySnapshot,
                                        attachmentType = attType,
                                        attachmentName = fileTitleSnapshot ?: rawMeta?.displayName,
                                        attachmentPreviewBase64 = if (rawMeta != null) null else (imgSnapshot ?: fileB64Snapshot),
                                        attachmentUrl = finalAttachmentUrl
                                    )
                                    // لوج صريح: التوست بيختفي، واللوج بيفضل. من غيره
                                    // مش عارفين ليه الرسالة مش بتوصل.
                                    res.onSuccess {
                                        android.util.Log.i("DofaatiCloud", "sendMessage ok len=${textToSend.length} att=$attType")
                                        sendErrorText = null
                                        failedSendText = null
                                    }
                                    res.onFailure { err ->
                                        android.util.Log.w("DofaatiCloud", "sendMessage failed: ${err.javaClass.simpleName}: ${err.message}")
                                        // الرسالة بترجع للمربع ورسالة الخطأ تفضل ظاهرة.
                                        if (textToSend.isNotBlank()) {
                                            failedSendText = textToSend
                                            if (messageInput.isBlank()) messageInput = textToSend
                                        }
                                        sendErrorText = com.hawas.study.dofaati.data.CloudErrorMessages
                                            .fromRaw(err.message, true)
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    android.util.Log.w("DofaatiCloud", "send threw: ${e.javaClass.simpleName}: ${e.message}")
                                    // المرفق ما اترفعش → الرسالة ما اتبعتتش خالص.
                                    // الخطأ يفضل ظاهر فوق مربع الكتابة مع «جرّب تاني»
                                    // بدل توست بيختفي والمستخدم يفتكره اتبعت.
                                    if (textToSend.isNotBlank()) {
                                        failedSendText = textToSend
                                        if (messageInput.isBlank()) messageInput = textToSend
                                    }
                                    sendErrorText = com.hawas.study.dofaati.data.CloudErrorMessages
                                        .forLocalFile(e, "الملف ما اترفعش — جرّب تاني")
                                } finally {
                                    isUploadingToServer = false
                                    uploadProgressFraction = 0f
                                    isSending = false
                                }
                            }
                        },
                        // زرار الإرسال للنص **دايمًا شغال** لأي عضو. كان مربوط
                        // بـ`uploadAdminOnly` فطلبة الدفعات الافتراضية (الرفع
                        // للمشرف) كانوا بيكتبوا الرسالة والزرار مقفول — يعني
                        // الشات النصي مقفول عليهم فعليًا. الرفع والتسجيل بس هما
                        // اللي بيتقفلوا (والباقي بيتفلتر في الـonClick).
                        enabled = !isSending,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFF4F46E5)),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("cloud_chat_send_btn")
                    ) {
                        if (isSending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "إرسال", tint = Color.White)
                        }
                    }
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

    // Attach Study Link Dialog
    if (showAttachLinkDialog) {
        var titleInput by remember { mutableStateOf("") }
        var urlInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAttachLinkDialog = false },
            title = { Text("مشاركة رابط دراسي 🔗", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("عنوان الرابط أو الملخص") },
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
                            pendingRawAttachment = null
                            pendingRawAttachmentType = null
                            pendingImageBase64 = null
                            pendingFileBase64 = null
                            pendingFileTitle = titleInput.trim().ifBlank { "رابط دراسي مشترك" }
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

    if (showMicDisclosure) {
        AlertDialog(
            onDismissRequest = { showMicDisclosure = false },
            title = { Text("قبل ما نسجّل صوتك") },
            text = {
                Text(
                    "متعلم بيستخدم الميكروفون في حاجة واحدة بس: إنك تسجّل رسالة صوتية تبعتها لدفعتك.\n\n" +
                        "التسجيل بيبدأ لما تدوس زرار الميكروفون وبيقف لما تخلص. الملف بيتحفظ في مساحة التطبيق " +
                        "وبيتشاف من أعضاء دفعتك بس. مفيش أي تسجيل بيحصل في الخلفية، ومفيش صوت بيتبعت لأي جهة تانية."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showMicDisclosure = false
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                ) { Text("موافق، اطلب الإذن") }
            },
            dismissButton = {
                TextButton(onClick = { showMicDisclosure = false }) { Text("مش دلوقتي") }
            }
        )
    }

    reportTarget?.let { target ->
        ReportDialog(
            chatId = target.cohortId.ifBlank { batchCohortId.ifBlank { "cohort" } },
            chatName = "دفعة",
            messageCollection = "chats",
            messageId = target.id,
            messageText = target.text.ifBlank { "رسالة" }.take(1000),
            reportedUid = target.senderUid,
            reportedName = target.senderName,
            reporterUid = uid,
            reporterName = displayName.ifBlank { "طالب" },
            onDismiss = { reportTarget = null }
        )
    }

}

@Composable
private fun VoiceWaveformBars(
    seedKey: String,
    progress: Float,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier,
    barCount: Int = 22
) {
    val heights = remember(seedKey, barCount) {
        val baseHash = abs(seedKey.hashCode().takeIf { it != Int.MIN_VALUE } ?: 1337)
        List(barCount) { idx ->
            val v = ((baseHash + idx * 37) % 100) / 100f
            (0.26f + (v * 0.74f)).coerceIn(0.26f, 1f)
        }
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.5.dp)
    ) {
        heights.forEachIndexed { idx, fraction ->
            val threshold = (idx + 1).toFloat() / barCount.toFloat()
            val filled = progress > 0f && progress >= threshold - (0.5f / barCount)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(fraction)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (filled) activeColor else inactiveColor)
            )
        }
    }
}

@Composable
private fun CloudChatMessageBubble(
    message: CloudCohortMessage,
    isMe: Boolean,
    serverBaseUrl: String = "",
    serverToken: String = "",
    firebaseIdToken: String? = null,
    isPlayingAudio: Boolean = false,
    isAudioLoading: Boolean = false,
    audioProgress: Float = 0f,
    audioElapsedSec: Int = 0,
    isDownloadingFile: Boolean = false,
    onPlayAudio: () -> Unit = {},
    showReactionPicker: Boolean,
    onToggleReactionPicker: () -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onDownload: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onDelete: () -> Unit,
    onOpenLink: (String) -> Unit,
    canDelete: Boolean = false,
    onOpenFile: () -> Unit = {},
    onReport: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val timeText = remember(message.createdAt) {
        val date = message.createdAt?.toDate()
        if (date != null) SimpleDateFormat("h:mm a", Locale("ar")).format(date) else "الآن"
    }
    val decodedBitmap = remember(message.attachmentPreviewBase64, message.attachmentType) {
        if (message.attachmentType == "AUDIO" || message.attachmentType == "FILE") {
            null
        } else {
            message.attachmentPreviewBase64?.let { b64 ->
                runCatching {
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
            }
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
                            color = if (isMe) Color.White else Color(0xFF475569),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }

                // 1. IMAGE attachment (uncompressed server URL via Coil OR legacy Base64 fallback)
                if (message.attachmentType == "IMAGE" && !message.attachmentUrl.isNullOrBlank()) {
                    val imgReq = remember(message.attachmentUrl, serverToken, firebaseIdToken) {
                        ImageRequest.Builder(context)
                            .data(message.attachmentUrl)
                            .crossfade(true)
                            .apply {
                                val base = serverBaseUrl.trim().trimEnd('/')
                                if (base.isNotBlank() && message.attachmentUrl.startsWith(base)) {
                                    if (serverToken.isNotBlank() && !message.attachmentUrl.contains("token=")) {
                                        addHeader("X-Token", serverToken)
                                    } else if (serverToken.isBlank() && !firebaseIdToken.isNullOrBlank()) {
                                        addHeader("Authorization", "Bearer $firebaseIdToken")
                                    }
                                }
                            }
                            .build()
                    }
                    AsyncImage(
                        model = imgReq,
                        contentDescription = message.attachmentName ?: "صورة مرفقة",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp, max = 240.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenFile() }
                    )
                } else if (decodedBitmap != null) {
                    Image(
                        bitmap = decodedBitmap.asImageBitmap(),
                        contentDescription = "صورة مرفقة",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenFile() }
                    )
                }

                // 2. FILE attachment (up to 500MB on ServerStorageClient or legacy Base64)
                if (message.attachmentType == "FILE") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isMe) Color.White.copy(alpha = 0.18f) else Color(0xFFE0E7FF),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenFile() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isDownloadingFile) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = if (isMe) Color.White else Color(0xFF4F46E5),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.InsertDriveFile,
                                    contentDescription = "فتح الملف",
                                    tint = if (isMe) Color.White else Color(0xFF4F46E5),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = message.attachmentName ?: "ملف مشترك",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isMe) Color.White else Color(0xFF1E1B4B),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isDownloadingFile) "جاري التنزيل..." else "اضغط للفتح أو التنزيل",
                                    fontSize = 10.5.sp,
                                    color = if (isMe) Color.White.copy(alpha = 0.8f) else Color(0xFF4338CA)
                                )
                            }
                        }
                    }
                }

                // 3. LINK attachment (external URLs)
                if (
                    !message.attachmentUrl.isNullOrBlank() &&
                    message.attachmentType != "IMAGE" &&
                    message.attachmentType != "FILE" &&
                    message.attachmentType != "AUDIO"
                ) {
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
                                Icons.Default.Link,
                                contentDescription = "فتح الرابط",
                                tint = if (isMe) Color.White else Color(0xFF4F46E5),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = message.attachmentName ?: "افتح الرابط المشترك",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isMe) Color.White else Color(0xFF1E1B4B),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // 4. WhatsApp-style AUDIO voice message player
                if (message.attachmentType == "AUDIO") {
                    val totalSec = message.audioDurationSec.coerceAtLeast(1)
                    val shownSec = if (isPlayingAudio || audioProgress > 0f) audioElapsedSec else totalSec
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isMe) Color.White.copy(alpha = 0.18f) else Color(0xFFEEF2FF))
                            .clickable { onPlayAudio() }.semantics { contentDescription = "تشغيل الرسالة الصوتية" }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("cloud_chat_audio")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (isMe) Color.White else Color(0xFF4F46E5)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isAudioLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = if (isMe) Color(0xFF4F46E5) else Color.White,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = if (isPlayingAudio) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlayingAudio) "إيقاف مؤقت" else "تشغيل التسجيل",
                                    tint = if (isMe) Color(0xFF4F46E5) else Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        VoiceWaveformBars(
                            seedKey = message.id.ifBlank { "${message.senderUid}_${message.audioDurationSec}" },
                            progress = audioProgress,
                            activeColor = if (isMe) Color.White else Color(0xFF4F46E5),
                            inactiveColor = if (isMe) Color.White.copy(alpha = 0.42f) else Color(0xFFA5B4FC),
                            modifier = Modifier
                                .weight(1f)
                                .height(22.dp)
                        )
                        Text(
                            text = formatVoiceClock(shownSec),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isMe) Color.White else Color(0xFF312E81)
                        )
                    }
                }

                if (message.deleted) {
                    Text(
                        text = "الرسالة اتشالت",
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isMe) Color.White.copy(alpha = 0.8f) else Color(0xFF64748B)
                    )
                } else if (message.text.isNotBlank()) {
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
                    if (onDownload != null) {
                        Text(
                            text = "⬇️",
                            fontSize = 16.sp,
                            modifier = Modifier.clickable { onDownload() }.padding(horizontal = 3.dp)
                        )
                    }
                    if (onShare != null) {
                        Text(
                            text = "↗️",
                            fontSize = 16.sp,
                            modifier = Modifier.clickable { onShare() }.padding(horizontal = 3.dp)
                        )
                    }
                    IconButton(onClick = onReply, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = "رد", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    if (onReport != null) {
                        IconButton(onClick = onReport, modifier = Modifier.size(32.dp).testTag("btn_report_message")) {
                            Icon(Icons.Default.Flag, contentDescription = "إبلاغ", tint = Color(0xFFFDE68A), modifier = Modifier.size(18.dp))
                        }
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


/**
 * حفظ مرفق الشات على الجهاز: الصور/الفيديو في الاستوديو، وأي حاجة تانية في
 * التنزيلات — عبر MediaStore مش مسار مخفي جوه التطبيق. بيرجّع true لو اتحفظ.
 */
private fun saveAttachmentToMediaStore(
    context: Context,
    source: java.io.File,
    displayName: String,
    mime: String
): Boolean {
    return try {
        val resolver = context.contentResolver
        val isImage = mime.startsWith("image/")
        val isVideo = mime.startsWith("video/")
        val collection = when {
            isImage -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            isVideo -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
            else -> MediaStore.Files.getContentUri("external")
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rel = when {
                    isImage -> Environment.DIRECTORY_PICTURES
                    isVideo -> Environment.DIRECTORY_MOVIES
                    else -> Environment.DIRECTORY_DOWNLOADS
                }
                put(MediaStore.MediaColumns.RELATIVE_PATH, rel + "/Mutaalim")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(collection, values) ?: return false
        resolver.openOutputStream(uri)?.use { out ->
            source.inputStream().use { input -> input.copyTo(out) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        true
    } catch (t: Throwable) {
        android.util.Log.w("DofaatiCloud", "save attachment failed: ${t.javaClass.simpleName}: ${t.message}")
        false
    }
}
