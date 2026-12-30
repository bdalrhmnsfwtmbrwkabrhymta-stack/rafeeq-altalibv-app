package com.example.ui.screens.rooms

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ReadexProFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import com.hawas.study.dofaati.data.CloudErrorMessages
import com.example.data.prayer.arabicDigits

private val GoldAccent = Color(0xFFD9A441)
private val PanelBg = Color(0xFF141A2B)
private val PanelBorder = Color(0xFF2A3450)
private val PanelText = Color(0xFFEDEFF7)
private val PanelMuted = Color(0xFF9EB0D6)
private val RedClose = Color(0xFFE53935)

/** رسالة في شات القعدة — بتيجي من أحداث السيرفر (kind = question/chat). */
private data class RoomChatMessage(val id: Long, val name: String, val text: String, val mine: Boolean)

private val ReactionEmojis = listOf("❤️", "😂", "👏", "💪", "🔥")

// ملاحظة للـCI: أي دفعة على كود التطبيق بتشغّل بيلد + محاكي (بدون نشر).
/**
 * شاشة القعدة — مشهد السطوح + الأدوات + المؤقت + الرياكشن + الشريط السفلي.
 *
 * بتقرأ حالة القعدة من السيرفر كل ٣ ثواني بـ`since_id`، فالأعضاء والصفحات
 * والرياكشن بيوصلوا لكل اللي في القعدة. لو السيرفر مش متاح بتفضل مفتوحة
 * وبتقول الرسالة (مش بتقفل).
 */
@Composable
fun StudyRoomScreen(
    repository: RoomRepository,
    roomCode: String,
    myUid: String,
    myName: String,
    myCharacter: StudyCharacter,
    onExit: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val appContext = LocalContext.current
    // ---- مكالمة القاعة (mesh، صوت فقط) ----
    // كل حاجة ملفوفة بـrunCatching: أي عطل في الصوت (class ناقص، مكتبة native
    // مش موجودة، شبكة) بيظهر كرسالة صغيرة — والقاعة نفسها تفضل شغالة.
    var roomCall by remember { mutableStateOf<com.example.domain.call.RoomCallController?>(null) }
    var callNotice by remember { mutableStateOf<String?>(null) }
    // signalingClient دالة suspend، فلازم تتنادى من LaunchedEffect مش من
    // DisposableEffect — ده كان خطأ بناء في أول نسخة.
    // مفتاح الـeffect فيه `myUid` كمان: `myUid` جاي من `firebaseUser?.uid`
    // اللي ممكن يكون لسه فاضي أول ما الشاشة تتركب. بالكود القديم كان الـeffect
    // بيرجع بصمت، وما بيتنادىش تاني لما الـuid يوصل — فالكنترولر ما بيتعملش
    // خالص. ده يفسر إن لوج رن #20 مالوش ولا سطر RoomCall.
    LaunchedEffect(roomCode, myUid) {
        if (myUid.isBlank()) {
            android.util.Log.w("RoomCall", "الكنترولر ما اتعملش — myUid فاضي (roomCode=$roomCode)")
            return@LaunchedEffect
        }
        val controller = runCatching {
            com.example.domain.call.RoomCallController(
                appContext = appContext.applicationContext,
                signaling = com.example.domain.call.RoomCallController.signalingClient(appContext),
                myUid = myUid,
                myName = myName,
                path = "/call/sr"
            )
        }.getOrNull()
        roomCall = controller
        android.util.Log.i("RoomCall", "الكنترولر اتعمل roomCode=$roomCode myUid=$myUid ok=${controller != null}")
        if (controller == null) {
            callNotice = "الصوت مش متاح على الجهاز ده — القاعة شغالة عادي"
        } else {
            runCatching { controller.start(roomCode) }
                .onFailure {
                    android.util.Log.e("RoomCall", "controller.start وقع", it)
                    callNotice = "الصوت مش متاح دلوقتي — القاعة شغالة عادي"
                }
        }
    }
    DisposableEffect(roomCode) {
        onDispose {
            runCatching { roomCall?.leave() }
            runCatching { roomCall?.dispose() }
            roomCall = null
        }
    }
    LaunchedEffect(callNotice) {
        callNotice?.let {
            runCatching {
                android.widget.Toast.makeText(appContext, it, android.widget.Toast.LENGTH_SHORT).show()
            }
            callNotice = null
        }
    }
    var room by remember { mutableStateOf<StudyRoom?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showReactions by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf("NONE") }   // NONE | TOOLS | PAGE
    var focusChoice by remember { mutableStateOf(25) }
    // شيت «ركزوا كام دقيقة؟» اللي بيفتح من شريحة «ابدأ تركيز».
    var focusSheetOpen by remember { mutableStateOf(false) }
    var myMicOn by remember { mutableStateOf(true) }
    var lastEventId by remember { mutableStateOf(0L) }
    // رياكشنات طايرة: كل واحدة بمفتاح فريد (id الحدث) عشان نفس الإيموجي
    // يتحرك كل مرة، ولو جه اتنين في نفس الـpoll الاتنين يطلعوا.
    var flyingReactions by remember { mutableStateOf(listOf<Pair<Long, String>>()) }
    var questionText by remember { mutableStateOf("") }
    // شات القعدة: مفتوح/مقفول + عدد غير المقروء + المسودة + لستة الرسايل.
    var chatOpen by remember { mutableStateOf(false) }
    var chatUnread by remember { mutableStateOf(0) }
    var chatDraft by remember { mutableStateOf("") }
    val chatMessages = remember { mutableStateListOf<RoomChatMessage>() }
    val chatListState = rememberLazyListState()
    // باني التحدي (لصاحب القعدة): سؤال + اختيارات + تحديد الصح
    var quizQuestion by remember { mutableStateOf("") }
    var quizOptions by remember { mutableStateOf(listOf("", "", "", "")) }
    var quizCorrect by remember { mutableStateOf(0) }
    val quizDraft = remember { mutableStateListOf<JSONObject>() }

    fun applyRoom(updated: StudyRoom) {
        room = updated
        val newest = updated.events.maxOfOrNull { it.id } ?: 0L
        // كل رياكشن جديد من آخر since — مش آخر واحد بس. المفتاح = id الحدث،
        // فتكرار نفس الإيموجي بيتحرك كل مرة، واتنين في نفس الـpoll بيطلعوا سوا.
        // رسايل الشات: kind = question (الزر القديم) أو chat — بنجمعهم محليًا
        // لأن رد السيرفر بيرجّع الأحداث الجديدة بس بعد أول تحميل.
        val freshChat = updated.events.filter {
            it.id > lastEventId && (it.kind == "question" || it.kind == "chat")
        }
        if (freshChat.isNotEmpty()) {
            freshChat.forEach { ev ->
                val txt = runCatching { JSONObject(ev.payload).optString("text") }.getOrDefault("").trim()
                if (txt.isNotEmpty() && chatMessages.none { it.id == ev.id }) {
                    val nm = updated.members.firstOrNull { it.uid == ev.uid }?.name?.takeIf { it.isNotBlank() }
                        ?: "عضو"
                    chatMessages.add(RoomChatMessage(ev.id, nm, txt, ev.uid == myUid))
                }
            }
            if (!chatOpen) chatUnread += freshChat.size
        }
        val freshReactions = updated.events.filter { it.id > lastEventId && it.kind == "reaction" }
        if (freshReactions.isNotEmpty()) {
            flyingReactions = (flyingReactions + freshReactions.map { it.id to it.payload }).takeLast(12)
        }
        if (newest > lastEventId) lastEventId = newest
        myMicOn = updated.members.firstOrNull { it.uid == myUid }?.mic ?: myMicOn
    }

    // وضع التشخيص (debug بس): قعدة محلية بالكامل بدل الـpoll على السيرفر.
    val debugLocal = ((com.example.BuildConfig.DEBUG || com.example.BuildConfig.SCREENSHOT_MODE) && !com.example.BuildConfig.STORE_BUILD) &&
        roomCode == DEBUG_LOCAL_ROOM_CODE

    LaunchedEffect(roomCode) {
        if (debugLocal) {
            applyRoom(debugLocalRoom(myUid, myName, myCharacter))
            return@LaunchedEffect
        }
        while (true) {
            repository.room(roomCode, lastEventId)
                .onSuccess { applyRoom(it); error = null }
                .onFailure { error = CloudErrorMessages.forThrowableOr(it, "مش قادر أوصل بالقعدة.") }
            delay(3000)
        }
    }

    fun sendAction(action: String, body: JSONObject = JSONObject()) {
        if (debugLocal) {
            // القعدة التشخيصية محلية بالكامل: بننفّذ التركيز هنا عشان اللقطة
            // تورّي المؤقت شغّال والمايكات مقفولة من غير سيرفر.
            if (action == "focus") {
                val minutes = body.optInt("minutes", focusChoice).coerceAtLeast(1)
                room = room?.copy(
                    focusMinutes = minutes,
                    focusSecondsLeft = minutes * 60,
                    micLocked = true
                )
            }
            return
        }
        scope.launch {
            repository.action(roomCode, action, body)
                .onSuccess { applyRoom(it); error = null }
                .onFailure {
                    // السيرفر بيرجّع جملة عربي مفهومة (زي «صاحب القعدة بس اللي
                    // يقفلها») — بنعرضها في الصندوق الأحمر وكمان Toast عشان
                    // الزرار ما يبانش «مش شغال» من غير سبب.
                    val message = CloudErrorMessages.forThrowableOr(it, "الإجراء مامشيش.")
                    error = message
                    runCatching {
                        android.widget.Toast.makeText(appContext, message, android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
        }
    }

    val current = room
    // الإيد المرفوعة بتيجي من القعدة نفسها (السيرفر بيبعت hand مع كل عضو)
    val myHandUp = current?.members?.firstOrNull { it.uid == myUid }?.hand == true

    // المؤقت: قيمة السيرفر هي المرجع، وبنعدّ محليًا كل ثانية عشان العرض يبقى
    // سلس ومايتجمّدش لو الـpoll اتأخر أو السيرفر وقع.
    var focusTicking by remember { mutableStateOf(0) }
    LaunchedEffect(current?.focusSecondsLeft) {
        focusTicking = current?.focusSecondsLeft ?: 0
        while (focusTicking > 0) {
            delay(1000)
            focusTicking -= 1
        }
    }
    val focusLeft = focusTicking
    val micLocked = current?.micLocked == true || focusLeft > 0

    // لما وقت التركيز يخلص بننزّل الإيد لوحده — الميكات بتتقفل وساعتها الإيد
    // المرفوعة مالهاش معنى. بنشتغل على الحرف (من >0 لـ0) مش على القيمة.
    var prevFocusLeft by remember { mutableStateOf(0) }
    LaunchedEffect(focusLeft) {
        if (prevFocusLeft > 0 && focusLeft == 0 && myHandUp) {
            sendAction("hand", JSONObject().put("up", false))
        }
        prevFocusLeft = focusLeft
    }


    val hasBackdropImage = rememberRooftopHasImage()

    // الشات بينزل لآخر رسالة لوحده لما تيجي جديدة أو لما يتفتح
    LaunchedEffect(chatMessages.size, chatOpen) {
        if (chatOpen && chatMessages.isNotEmpty()) {
            chatListState.animateScrollToItem(chatMessages.size - 1)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        RooftopSceneBackground()

        // الشخصيات: لكل شخصية ٤ وضعيات (sit/hand/tea/wave) في الـassets، والوضعية
        // بتتغيّر مع الحالة: رفع إيد → hand، دخل جديد (أقل من ٣ ثواني) → wave،
        // غير كده → sit. التبديل بـCrossfade ٢٠٠ms عشان ميبقاش فيه نطة.
        // لو مفيش ولا صورة موجودة، بنرجع للرسم بالكود (fallback).
        val characterImage = rememberRoomCharacterBitmap()
        val memberList = current?.members.orEmpty().ifEmpty {
            listOf(StudyRoomMember(myUid, "", myCharacter.toJson(), true, false))
        }
        if (characterImage != null) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val n = memberList.size.coerceAtLeast(1)
                // الشخصية قاعدة على الأرضية الخشبية اللي فيها الطبلية، مش على السور:
                // رجلين الكرسي بترتكز على خط الأرض (تحت السور بكتير)، والظل تحتها
                // بيثبّتها. المقاس ~٤٧٪ من ارتفاع الشاشة، والصورة كاملة من غير قص
                // (القص القديم كان بيقطع الرجلين والجزمة فكانت بتبان طايرة).
                // خط الأرض محسوب من صورة المشهد نفسها مش رقم ثابت:
                //   • أرضية الشرفة في الصورة بتبدأ عند 0.574 من ارتفاعها (مقيسة
                //     بالبكسل: أقوى حافة أفقية في نص الصورة).
                //   • الشخصية واقفة جوّه الشرفة، فقاعدة رجليها عند 0.780 من
                //     ارتفاع الصورة.
                //   • بنحوّل النسبة دي لإحداثي الشاشة بنفس رياضيات ContentScale.Crop
                //     (نسبة واحدة بتحافظ على النسبة في كل مقاسات الشاشات).
                // الرقم الثابت القديم (0.750) كان صح على مقاس واحد بس، وعلى
                // غيره الشخصية بتطلع طايرة أو مدفونة.
                val feetLine = if (!hasBackdropImage) {
                    maxHeight * 0.72f
                } else {
                    val imgW = 1080f
                    val imgH = 1920f
                    val cropScale = maxOf(maxWidth.value / imgW, maxHeight.value / imgH)
                    val drawnH = imgH * cropScale
                    val offsetY = (maxHeight.value - drawnH) / 2f
                    (offsetY + drawnH * 0.780f).dp
                }
                val visibleH = maxHeight * 0.47f
                val fullH = visibleH / 0.775f
                val fullW = fullH * (900f / 1650f)
                // الصورة فيها هوامش شفافة: الشخصية بتبدأ عند ١٨.٧٪ وتنتهي عند ٩٦.٣٪
                val imageTop = feetLine - fullH * 0.963f
                val now = System.currentTimeMillis()
                // (٥) عدّاد التركيز الدائري على الحيطة، فوق رؤوس الشخصيات ومش
                // داخل فيها. بيصغر مع الشاشات الصغيرة لأنه نسبة من العرض.
                if (focusLeft > 0) {
                    val ringDp = minOf(maxWidth * 0.26f, 118.dp)
                    RoomFocusRing(
                        secondsLeft = focusLeft,
                        totalSeconds = (current?.focusMinutes ?: 0) * 60,
                        modifier = Modifier
                            .offset(
                                x = maxWidth / 2 - ringDp / 2,
                                y = (imageTop - ringDp - 6.dp).coerceAtLeast(100.dp)
                            )
                            .size(ringDp)
                            .testTag("room_focus_ring")
                    )
                }
                memberList.forEachIndexed { index, member ->
                    val isMe = member.uid == myUid
                    val character = if (isMe) myCharacter else StudyCharacter.fromJson(member.character)
                    val pose = when {
                        member.hand -> POSE_HAND
                        // اللي فاتح «أدوات القعدة» بيبقى مشغول بأدواته → وضعية الشاي
                        isMe && panel != "NONE" -> POSE_TEA
                        member.joinedAt > 0L && now - member.joinedAt < 3_000L -> POSE_WAVE
                        else -> POSE_SIT
                    }
                    val cx = maxWidth * ((index + 1f) / (n + 1f))
                    // ظل تلامس ناعم تحت الكرسي — من غيره الشخصية بتبان طايرة.
                    val shadowW = fullW * 0.90f
                    val shadowH = fullH * 0.060f
                    Box(
                        modifier = Modifier
                            .offset(x = cx - shadowW / 2f, y = feetLine - shadowH / 2f)
                            .size(shadowW, shadowH)
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawOval(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.42f),
                                        Color.Black.copy(alpha = 0.16f),
                                        Color.Transparent
                                    ),
                                    center = Offset(size.width / 2f, size.height / 2f),
                                    radius = size.width / 2f
                                )
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .offset(x = cx - fullW / 2f, y = imageTop)
                            .size(fullW, fullH)
                            .testTag("character_slot_$index")
                    ) {
                        Crossfade(
                            targetState = pose,
                            animationSpec = tween(durationMillis = 200),
                            label = "character_pose"
                        ) { activePose ->
                            val bitmap = rememberPoseBitmap(character.assetKey, activePose)
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap,
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        } else Canvas(modifier = Modifier.fillMaxSize()) {
            val members = current?.members.orEmpty().ifEmpty {
                listOf(StudyRoomMember(myUid, "", myCharacter.toJson(), true, false))
            }
            val count = members.size.coerceAtLeast(1)
            members.forEachIndexed { index, member ->
                val slotWidth = size.width / (count + 1)
                val cx = slotWidth * (index + 1)
                val isMe = member.uid == myUid
                drawCharacterFigure(
                    character = if (isMe) myCharacter else StudyCharacter.fromJson(member.character),
                    centerX = cx,
                    // الصورة الأصلية فيها الطربيزة في النص، فالشخصية بتقعد فوقها
                    // (نص الكادر). لو رجعنا للرسم بالكود، القاعدة بتبقى أوطى شوية.
                    baseY = size.height * if (hasBackdropImage) 0.745f else 0.70f,
                    scale = size.width * if (hasBackdropImage) 0.00130f else 0.00115f,
                    micOn = if (isMe) myMicOn else member.mic
                )
            }
        }

        // رياكشنات طايرة فوق الشخصية: كل واحدة بتطلع لفوق وتختفي في ~1.1 ثانية،
        // ومفتاحها id الحدث فالتكرار بيشتغل.
        if (flyingReactions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 140.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                flyingReactions.forEach { item ->
                    key(item.first) {
                        var started by remember { mutableStateOf(false) }
                        val rise by animateFloatAsState(
                            targetValue = if (started) 1f else 0f,
                            animationSpec = tween(1100),
                            label = "reactionRise"
                        )
                        LaunchedEffect(item.first) {
                            started = true
                            delay(1150)
                            flyingReactions = flyingReactions.filterNot { it.first == item.first }
                        }
                        Text(
                            item.second,
                            fontSize = 34.sp,
                            modifier = Modifier
                                .offset(y = (-40f * rise).dp)
                                .alpha(1f - rise * 0.55f)
                        )
                    }
                }
            }
        }

        // ---------------- فوق: الشريط العلوي + شرايح الحالة
        Column(modifier = Modifier.fillMaxWidth()) {
            RoomTopBar(
                displayName = roomDisplayName(
                    myName.ifBlank {
                        current?.members?.firstOrNull { it.uid == myUid }?.name.orEmpty()
                    }
                ),
                code = current?.code ?: roomCode,
                onExit = onExit,
                isOwner = current?.isOwner == true
            )
            RoomStatusChips(
                focusSecondsLeft = focusLeft,
                // آخر صفحة اتضافت هي اللي بتتعرض في القعدة، فالشريحة بتقول
                // «آخر صفحة من إجمالي الصفحات» — ومفيش رقم مخترع لو مفيش صفحات.
                pagesLabel = roomPagesLabel(
                    (current?.pages?.size ?: 0) - 1,
                    current?.pages?.size ?: 0
                ),
                onStartFocus = { if (current?.isOwner == true) focusSheetOpen = true },
                canStartFocus = current?.isOwner == true,
                // المالك شايف البادج جنب اسمه فوق؛ الباقي بيعرف مين صاحب القعدة من هنا.
                ownerLabel = if (current?.isOwner == true) null else current?.let { r ->
                    val owner = r.members.firstOrNull { it.uid == r.ownerUid }?.name.orEmpty()
                    if (owner.isNotBlank()) "صاحب القعدة: $owner" else "صاحب القعدة"
                }
            )
        }

        // ---------------- تحت: الأدوات + الرياكشن + الشريط
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .fillMaxWidth()
        ) {
            error?.let {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .background(Color(0xCC3A1624), RoundedCornerShape(10.dp))
                        .padding(10.dp)
                ) {
                    Text(it, fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = Color(0xFFFCA5A5))
                }
            }

            // تحدي القعدة: كارت فوق شريط الرياكشن، جوه العمود السفلي عشان ما يغطّيش
            // شريط الغرفة اللي فوق. بيتحدّث مع الـpoll كل ٣ ثواني.
            current?.quiz?.let { qz ->
                RoomQuizCard(
                    quiz = qz,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    nameOf = { uid ->
                        current?.members?.firstOrNull { it.uid == uid }?.name?.takeIf { it.isNotBlank() }
                            ?: "طالب"
                    },
                    onAnswer = { choice -> sendAction("quiz_answer", JSONObject().put("choice", choice)) },
                    onReveal = { sendAction("quiz_reveal", JSONObject()) },
                    onNext = { sendAction("quiz_next", JSONObject()) }
                )
            }

            // ---- شات القعدة ----
            // مقفول: شريط رفيع (آخر رسالة + عدد الجديد). مفتوح: بانل ~٤٠٪.
            // لما الكيبورد يفتح، imePadding على العمود كله بترفع البانل فوقه.
            if (chatOpen) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .background(PanelBg, RoundedCornerShape(18.dp))
                        .border(1.dp, PanelBorder, RoundedCornerShape(18.dp))
                        .padding(10.dp)
                        .testTag("room_chat_panel")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "شات القعدة",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = GoldAccent,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .background(Color(0xFF2A3450), CircleShape)
                                .clickable { chatOpen = false; chatUnread = 0 }
                                .testTag("room_chat_close"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("✕", fontSize = 12.sp, color = PanelText)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyColumn(
                        state = chatListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                    ) {
                        items(chatMessages) { msg ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                horizontalArrangement = if (msg.mine) Arrangement.End else Arrangement.Start
                            ) {
                                Column(
                                    modifier = Modifier
                                        .background(
                                            if (msg.mine) Color(0xFF1E3A8A) else Color(0xFF1B2338),
                                            RoundedCornerShape(12.dp)
                                        )
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        msg.text,
                                        fontFamily = ReadexProFontFamily,
                                        fontSize = 13.sp,
                                        color = PanelText
                                    )
                                    Text(
                                        msg.name,
                                        fontFamily = ReadexProFontFamily,
                                        fontSize = 10.sp,
                                        color = PanelMuted
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.OutlinedTextField(
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                focusedTextColor = PanelText,
                                unfocusedTextColor = PanelText,
                                focusedContainerColor = Color(0xFF1B2338),
                                unfocusedContainerColor = Color(0xFF1B2338),
                                cursorColor = GoldAccent,
                                focusedBorderColor = GoldAccent,
                                unfocusedBorderColor = PanelMuted
                            ),
                            value = chatDraft,
                            onValueChange = { chatDraft = it },
                            placeholder = {
                                Text("اكتب رسالة…", fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = PanelMuted)
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).testTag("room_chat_input")
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .background(GoldAccent, RoundedCornerShape(14.dp))
                                .clickable {
                                    val txt = chatDraft.trim()
                                    if (txt.isNotEmpty()) {
                                        sendAction("question", JSONObject().put("text", txt))
                                        chatDraft = ""
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("room_chat_send"),
                        ) {
                            Text("إرسال", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF1B1B1B))
                        }
                    }
                }
            } else {
                val last = chatMessages.lastOrNull()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .background(PanelBg, RoundedCornerShape(16.dp))
                        .border(1.dp, PanelBorder, RoundedCornerShape(16.dp))
                        .clickable { chatOpen = true; chatUnread = 0 }
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                        .testTag("room_chat_bar"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        last?.let { "${it.name}: ${it.text}" } ?: "الشات — ابدأ الكلام مع اللي في القعدة",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = if (last != null) PanelText else PanelMuted,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    if (chatUnread > 0) {
                        Box(
                            modifier = Modifier
                                .background(GoldAccent, CircleShape)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text("${arabicDigits(chatUnread)}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1B1B1B))
                        }
                    }
                }
            }

            // شريط الرياكشن ظاهر افتراضيًا فوق الشريط السفلي (زي المرجع)؛
            // X بيقفله للمستخدم اللي مش عايزه.
            if (showReactions) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .background(Color(0xE60B1020), RoundedCornerShape(20.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .background(Color(0xFF2A3450), CircleShape)
                            .clickable { showReactions = false }
                            .testTag("btn_reactions_close"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("✕", fontSize = 14.sp, color = PanelText)
                    }
                    ReactionEmojis.forEach { emoji ->
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .background(Color(0xFF1B2338), CircleShape)
                                .clickable {
                                    sendAction("reaction", JSONObject().put("emoji", emoji))
                                }
                                .testTag("reaction_$emoji"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(emoji, fontSize = 18.sp)
                        }
                    }
                }
            }

            if (focusSheetOpen) {
                // اختيار مدة التركيز (١٠ / ٢٥ / ٤٠) — من الشريحة نفسها زي المرجع.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .background(Color(0xF00B1020), RoundedCornerShape(18.dp))
                        .padding(14.dp)
                        .testTag("focus_sheet")
                ) {
                    Column {
                        Text(
                            "ركزوا كام دقيقة؟ (المايكات بتتقفل)",
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = PanelText
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(10, 25, 40).forEach { minutes ->
                                val selected = focusChoice == minutes
                                Box(
                                    modifier = Modifier
                                        .background(
                                            if (selected) GoldAccent else Color(0xFF1B2338),
                                            RoundedCornerShape(12.dp)
                                        )
                                        .clickable { focusChoice = minutes }
                                        .padding(horizontal = 18.dp, vertical = 8.dp)
                                        .testTag("focus_sheet_$minutes"),
                                ) {
                                    Text(
                                        arabicDigits(minutes),
                                        fontFamily = ReadexProFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = if (selected) Color(0xFF1B1B1B) else PanelText
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .background(GoldAccent, RoundedCornerShape(12.dp))
                                    .clickable {
                                        sendAction("focus", JSONObject().put("minutes", focusChoice))
                                        focusSheetOpen = false
                                    }
                                    .padding(horizontal = 20.dp, vertical = 9.dp)
                                    .testTag("focus_start"),
                            ) {
                                Text(
                                    "ابدأ التركيز",
                                    fontFamily = ReadexProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = Color(0xFF1B1B1B)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .background(Color(0xFF1B2338), RoundedCornerShape(12.dp))
                                    .clickable { focusSheetOpen = false }
                                    .padding(horizontal = 16.dp, vertical = 9.dp)
                                    .testTag("focus_cancel"),
                            ) {
                                Text(
                                    "إلغاء",
                                    fontFamily = ReadexProFontFamily,
                                    fontSize = 13.sp,
                                    color = PanelText
                                )
                            }
                        }
                    }
                }
            }

            if (panel != "NONE") {
                RoomPanel(
                    panel = panel,
                    room = current,
                    focusChoice = focusChoice,
                    onFocusChoice = { focusChoice = it },
                    questionText = questionText,
                    onQuestion = { questionText = it },
                    onAction = { action, body -> sendAction(action, body) },
                    onPanel = { panel = it },
                    quizQuestion = quizQuestion,
                    onQuizQuestion = { quizQuestion = it },
                    quizOptions = quizOptions,
                    onQuizOptions = { quizOptions = it },
                    quizCorrect = quizCorrect,
                    onQuizCorrect = { quizCorrect = it },
                    quizDraft = quizDraft,
                    onClose = { panel = "NONE" }
                )
            }

            // الشريط السفلي
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xF00B1020))
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                BottomBarItem(
                    label = "المايك",
                    tint = if (micLocked) Color(0xFF7A8194) else GoldAccent,
                    enabled = !micLocked,
                    tag = "bar_mic"
                ) {
                    val next = !myMicOn
                    myMicOn = next
                    // العلامة للسيرفر (عشان الباقي يشوف حالتك) + كتم المايك
                    // الحقيقي في محرك الصوت. الاتنين مع بعض.
                    sendAction("mic", JSONObject().put("on", next))
                    runCatching { roomCall?.toggleMute() }
                        .onFailure { callNotice = "مش قادر أتحكم في المايك دلوقتي" }
                }
                BottomBarItem(
                    label = "ارفع إيدك",
                    tint = if (myHandUp) GoldAccent else Color(0xFF64B5F6),
                    tag = "bar_hand"
                ) {
                    // toggle حقيقي: رفع → تنزيل. قبل كده كان بيبعت up=true دايمًا.
                    sendAction("hand", JSONObject().put("up", !myHandUp))
                }
                BottomBarItem(label = "عندي سؤال", tint = Color(0xFFBA68C8), tag = "bar_question") {
                    panel = "QUESTION"
                }
                BottomBarItem(label = "ضيف صفحة", tint = Color(0xFF4DB6AC), tag = "bar_page") {
                    panel = "PAGE"
                }
                BottomBarItem(label = "المزيد", tint = PanelMuted, tag = "bar_more") {
                    panel = "TOOLS"
                }
            }
        }
    }
}

@Composable
private fun BottomBarItem(
    label: String,
    tint: Color,
    tag: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 2.dp)
            .testTag(tag)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(tint.copy(alpha = if (enabled) 0.22f else 0.10f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = when (tag) {
                    "bar_mic" -> if (enabled) Icons.Default.Mic else Icons.Default.MicOff
                    "bar_hand" -> Icons.Default.PanTool
                    "bar_question" -> Icons.Default.QuestionMark
                    "bar_page" -> Icons.Default.PhotoCamera
                    "bar_more" -> Icons.Default.MoreHoriz
                    else -> Icons.Outlined.Face
                },
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            label,
            fontFamily = ReadexProFontFamily,
            fontSize = 9.sp,
            color = PanelMuted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun RoomPanel(
    panel: String,
    room: StudyRoom?,
    focusChoice: Int,
    onFocusChoice: (Int) -> Unit,
    questionText: String,
    onQuestion: (String) -> Unit,
    onAction: (String, JSONObject) -> Unit,
    onPanel: (String) -> Unit,
    quizQuestion: String,
    onQuizQuestion: (String) -> Unit,
    quizOptions: List<String>,
    onQuizOptions: (List<String>) -> Unit,
    quizCorrect: Int,
    onQuizCorrect: (Int) -> Unit,
    quizDraft: MutableList<JSONObject>,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .background(PanelBg, RoundedCornerShape(20.dp))
            .border(1.dp, PanelBorder, RoundedCornerShape(20.dp))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (panel) {
                    "TOOLS" -> "أدوات القعدة"
                    "QUESTION" -> "عندي سؤال"
                    "QUIZ" -> "تحدي القعدة"
                    else -> "صفحة المذاكرة"
                },
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = PanelText,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .background(Color(0xFF2A3450), CircleShape)
                    .clickable { onClose() }
                    .testTag("btn_panel_close"),
                contentAlignment = Alignment.Center
            ) {
                Text("✕", fontSize = 13.sp, color = PanelText)
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        if (panel == "PAGE") {
            Text(
                "اللي تضيفه هيظهر عند صحابك كله",
                fontFamily = ReadexProFontFamily,
                fontSize = 12.sp,
                color = PanelMuted
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "ابعت الكود لصحابك — يكتبوه في «ادخل بكود»",
                fontFamily = ReadexProFontFamily,
                fontSize = 12.sp,
                color = PanelMuted
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                "ضيف صفحة المذاكرة — صورها لدفترك أو اختارها من الصور",
                fontFamily = ReadexProFontFamily,
                fontSize = 13.sp,
                color = PanelText
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelChip("كاميرا", Icons.Default.PhotoCamera, "chip_page_camera") { onClose() }
                PanelChip("من الصور", Icons.Default.PhotoCamera, "chip_page_gallery") { onClose() }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                "ضيف صفحة المذاكرة اللي عايز تراجعوها مع بعض",
                fontFamily = ReadexProFontFamily,
                fontSize = 11.sp,
                color = PanelMuted
            )
        } else if (panel == "TOOLS") {
            if (room?.isOwner == true) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GoldAccent, RoundedCornerShape(14.dp))
                        .clickable { onPanel("QUIZ") }
                        .padding(vertical = 11.dp)
                        .testTag("btn_start_quiz"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "تحدي ⚡ — اسأل صحابك",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = Color(0xFF1B1B1B)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelChip("صفحة المذاكرة", Icons.Default.Send, "chip_study_page") { onClose() }
                PanelChip("كاميرا", Icons.Default.PhotoCamera, "chip_camera") { onClose() }
                PanelChip("من الصور", Icons.Default.PhotoCamera, "chip_gallery") { onClose() }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                "ركزوا كام دقيقة؟ (المايكات بتتقفل)",
                fontFamily = ReadexProFontFamily,
                fontSize = 12.sp,
                color = PanelText
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 25, 40).forEach { minutes ->
                    val selected = focusChoice == minutes
                    Box(
                        modifier = Modifier
                            .background(
                                if (selected) GoldAccent else Color(0xFF1B2338),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { onFocusChoice(minutes) }
                            .padding(horizontal = 18.dp, vertical = 8.dp)
                            .testTag("focus_$minutes"),
                    ) {
                        Text(
                            arabicDigits(minutes),
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = if (selected) Color(0xFF1B1B1B) else PanelText
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            if (room?.isOwner == true) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(RedClose, RoundedCornerShape(14.dp))
                        .clickable { onAction("close", JSONObject()) }
                        .padding(vertical = 12.dp)
                        .testTag("btn_close_room"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "اقفل القعدة للكل",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = Color.White
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        } else if (panel == "QUIZ") {
            QuizBuilder(
                question = quizQuestion,
                onQuestion = onQuizQuestion,
                options = quizOptions,
                onOptions = onQuizOptions,
                correct = quizCorrect,
                onCorrect = onQuizCorrect,
                draft = quizDraft,
                onStart = { seconds ->
                    if (quizDraft.isNotEmpty()) {
                        onAction("quiz_start", JSONObject()
                            .put("questions", JSONArray(quizDraft.toList()))
                            .put("seconds", seconds))
                        quizDraft.clear()
                    }
                }
            )
        } else {
            Text(
                "اكتب سؤالك وهيوصل لكل اللي في القعدة",
                fontFamily = ReadexProFontFamily,
                fontSize = 12.sp,
                color = PanelMuted
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    androidx.compose.material3.OutlinedTextField(
                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PanelText,
                            unfocusedTextColor = PanelText,
                            focusedContainerColor = PanelBg,
                            unfocusedContainerColor = PanelBg,
                            cursorColor = GoldAccent,
                            focusedBorderColor = GoldAccent,
                            unfocusedBorderColor = PanelMuted
                        ),
                        value = questionText,
                        onValueChange = onQuestion,
                        placeholder = {
                            Text("اكتب سؤالك", fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = PanelMuted)
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("input_room_question")
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .background(GoldAccent, RoundedCornerShape(14.dp))
                        .clickable {
                            if (questionText.isNotBlank()) {
                                onAction("question", JSONObject().put("text", questionText))
                                onQuestion("")
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("btn_send_question"),
                ) {
                    Text("إرسال", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF1B1B1B))
                }
            }
        }
    }
}

@Composable
private fun PanelChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .background(Color(0xFF1B2338), RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = PanelText)
    }
}

/** كارت التحدي اللي بيظهر فوق الشريط السفلي لكل اللي في القعدة. */
@Composable
private fun RoomQuizCard(
    quiz: StudyRoomQuiz,
    nameOf: (String) -> String,
    modifier: Modifier = Modifier,
    onAnswer: (Int) -> Unit,
    onReveal: () -> Unit,
    onNext: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xF00B1020), RoundedCornerShape(20.dp))
            .border(1.dp, GoldAccent, RoundedCornerShape(20.dp))
            .padding(14.dp)
            .testTag("room_quiz_card")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "تحدي · سؤال ${arabicDigits(quiz.idx + 1)} من ${arabicDigits(quiz.total)}",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = GoldAccent,
                modifier = Modifier.weight(1f)
            )
            Text(
                "${arabicDigits(quiz.secondsLeft)}ث",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = if (quiz.secondsLeft <= 5) Color(0xFFF87171) else PanelText
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            quiz.question,
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = PanelText
        )
        Spacer(modifier = Modifier.height(10.dp))
        quiz.options.forEachIndexed { index, option ->
            val isAnswer = quiz.revealed && quiz.answer == index
            val isMine = quiz.myChoice == index
            val bg = when {
                isAnswer -> Color(0xFF14532D)
                quiz.revealed && isMine -> Color(0xFF7F1D1D)
                isMine -> Color(0xFF1E3A8A)
                else -> Color(0xFF1B2338)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .background(bg, RoundedCornerShape(12.dp))
                    .clickable(enabled = !quiz.revealed && quiz.myChoice == null && quiz.secondsLeft > 0) {
                        onAnswer(index)
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("quiz_option_$index")
            ) {
                Text(
                    option,
                    fontFamily = ReadexProFontFamily,
                    fontSize = 13.5.sp,
                    color = PanelText
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            if (quiz.myChoice != null) "جاوبت — مستنيين الباقي (${arabicDigits(quiz.answered.size)})"
            else "اللي جاوبوا: ${arabicDigits(quiz.answered.size)}",
            fontFamily = ReadexProFontFamily,
            fontSize = 11.sp,
            color = PanelMuted
        )
        if (quiz.revealed && quiz.scores.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                quiz.scores.entries.sortedByDescending { it.value }.take(5)
                    .joinToString(" · ") { "${nameOf(it.key)} ${arabicDigits(it.value)}" },
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = GoldAccent
            )
        }
        if (quiz.isOwner) {
            Spacer(modifier = Modifier.height(10.dp))
            if (!quiz.revealed) {
                Box(
                    modifier = Modifier
                        .background(GoldAccent, RoundedCornerShape(12.dp))
                        .clickable { onReveal() }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                        .testTag("quiz_reveal_btn")
                ) {
                    Text(
                        "اكشف الإجابة",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = Color(0xFF1B1B1B)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .background(Color(0xFF1B2338), RoundedCornerShape(12.dp))
                        .clickable { onNext() }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                        .testTag("quiz_next_btn")
                ) {
                    Text(
                        if (quiz.idx + 1 >= quiz.total) "خلّص التحدي" else "السؤال اللي بعده",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = PanelText
                    )
                }
            }
        }
    }
}

/** باني التحدي لصاحب القعدة: سؤال + اختيارات + تحديد الصح، وبعدين ابدأ. */
@Composable
private fun QuizBuilder(
    question: String,
    onQuestion: (String) -> Unit,
    options: List<String>,
    onOptions: (List<String>) -> Unit,
    correct: Int,
    onCorrect: (Int) -> Unit,
    draft: MutableList<JSONObject>,
    onStart: (Int) -> Unit
) {
    var msg by remember { mutableStateOf<String?>(null) }
    Text(
        "اكتب سؤال واختار الإجابة الصح. جاهز عندك: ${arabicDigits(draft.size)} سؤال",
        fontFamily = ReadexProFontFamily,
        fontSize = 12.sp,
        color = PanelMuted
    )
    Spacer(modifier = Modifier.height(8.dp))
    androidx.compose.material3.OutlinedTextField(
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedTextColor = PanelText,
            unfocusedTextColor = PanelText,
            focusedContainerColor = PanelBg,
            unfocusedContainerColor = PanelBg,
            cursorColor = GoldAccent,
            focusedBorderColor = GoldAccent,
            unfocusedBorderColor = PanelMuted
        ),
        value = question,
        onValueChange = onQuestion,
        placeholder = {
            Text("السؤال", fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = PanelMuted)
        },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("quiz_input_q")
    )
    Spacer(modifier = Modifier.height(8.dp))
    options.forEachIndexed { index, option ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .background(
                        if (correct == index) GoldAccent else Color(0xFF2A3450),
                        CircleShape
                    )
                    .clickable { onCorrect(index) }
                    .testTag("quiz_correct_$index"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (correct == index) "✓" else "",
                    fontSize = 12.sp,
                    color = Color(0xFF1B1B1B)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            androidx.compose.material3.OutlinedTextField(
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedTextColor = PanelText,
                    unfocusedTextColor = PanelText,
                    focusedContainerColor = PanelBg,
                    unfocusedContainerColor = PanelBg,
                    cursorColor = GoldAccent,
                    focusedBorderColor = GoldAccent,
                    unfocusedBorderColor = PanelMuted
                ),
                value = option,
                onValueChange = { value ->
                    onOptions(options.toMutableList().also { it[index] = value })
                },
                placeholder = {
                    Text(
                        "اختيار ${arabicDigits(index + 1)}",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = PanelMuted
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("quiz_input_$index")
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
    msg?.let { text ->
        Text(
            text,
            fontFamily = ReadexProFontFamily,
            fontSize = 11.sp,
            color = Color(0xFFFCA5A5)
        )
        Spacer(modifier = Modifier.height(6.dp))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .background(Color(0xFF1B2338), RoundedCornerShape(12.dp))
                .clickable {
                    val trimmed = options.map { it.trim() }
                    if (question.trim().isEmpty()) {
                        msg = "اكتب السؤال الأول"
                    } else {
                        val kept = mutableListOf<String>()
                        var newCorrect = -1
                        trimmed.forEachIndexed { index, value ->
                            if (value.isNotEmpty()) {
                                if (index == correct) newCorrect = kept.size
                                kept.add(value)
                            }
                        }
                        if (kept.size < 2) {
                            msg = "محتاج اختيارين على الأقل"
                        } else {
                            if (newCorrect < 0) newCorrect = 0
                            draft.add(
                                JSONObject()
                                    .put("q", question.trim())
                                    .put("options", JSONArray(kept))
                                    .put("answer", newCorrect)
                            )
                            onQuestion("")
                            onOptions(listOf("", "", "", ""))
                            onCorrect(0)
                            msg = null
                        }
                    }
                }
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("quiz_add_btn")
        ) {
            Text(
                "أضف السؤال",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp,
                color = PanelText
            )
        }
        Box(
            modifier = Modifier
                .background(
                    if (draft.isEmpty()) Color(0xFF2A3450) else GoldAccent,
                    RoundedCornerShape(12.dp)
                )
                .clickable(enabled = draft.isNotEmpty()) { onStart(20) }
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("quiz_start_btn")
        ) {
            Text(
                "ابدأ التحدي",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp,
                color = if (draft.isEmpty()) PanelMuted else Color(0xFF1B1B1B)
            )
        }
    }
}
