package com.example.ui.screens.rooms

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ReadexProFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import com.hawas.study.dofaati.data.CloudErrorMessages

private val GoldAccent = Color(0xFFD9A441)
private val PanelBg = Color(0xFF141A2B)
private val PanelBorder = Color(0xFF2A3450)
private val PanelText = Color(0xFFEDEFF7)
private val PanelMuted = Color(0xFF9EB0D6)
private val RedClose = Color(0xFFE53935)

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
    myCharacter: StudyCharacter,
    onExit: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var room by remember { mutableStateOf<StudyRoom?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showReactions by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf("NONE") }   // NONE | TOOLS | PAGE
    var focusChoice by remember { mutableStateOf(25) }
    var myMicOn by remember { mutableStateOf(true) }
    var lastEventId by remember { mutableStateOf(0L) }
    var flyingReaction by remember { mutableStateOf<String?>(null) }
    var questionText by remember { mutableStateOf("") }

    fun applyRoom(updated: StudyRoom) {
        room = updated
        val newest = updated.events.maxOfOrNull { it.id } ?: 0L
        if (newest > lastEventId) lastEventId = newest
        updated.events.lastOrNull { it.kind == "reaction" }?.let { flyingReaction = it.payload }
        myMicOn = updated.members.firstOrNull { it.uid == myUid }?.mic ?: myMicOn
    }

    LaunchedEffect(roomCode) {
        while (true) {
            repository.room(roomCode, lastEventId)
                .onSuccess { applyRoom(it); error = null }
                .onFailure { error = CloudErrorMessages.forThrowableOr(it, "مش قادر أوصل بالقعدة.") }
            delay(3000)
        }
    }

    fun sendAction(action: String, body: JSONObject = JSONObject()) {
        scope.launch {
            repository.action(roomCode, action, body)
                .onSuccess { applyRoom(it); error = null }
                .onFailure { error = CloudErrorMessages.forThrowableOr(it, "الإجراء مامشيش.") }
        }
    }

    val current = room
    val memberCount = current?.members?.size ?: 1
    val focusLeft = current?.focusSecondsLeft ?: 0
    val micLocked = current?.micLocked == true || focusLeft > 0

    val hasBackdropImage = rememberRooftopHasImage()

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
                val tableLine = maxHeight * if (hasBackdropImage) 0.745f else 0.72f
                val visibleH = maxHeight * 0.315f
                val fullH = visibleH / 0.715f
                val fullW = fullH * (900f / 1650f)
                val now = System.currentTimeMillis()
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
                    Box(
                        modifier = Modifier
                            .offset(x = cx - fullW / 2f, y = tableLine - visibleH)
                            .size(fullW, visibleH)
                            .clipToBounds()
                            .testTag("character_slot_$index")
                    ) {
                        Crossfade(
                            targetState = pose,
                            animationSpec = tween(durationMillis = 200),
                            label = "character_pose"
                        ) { activePose ->
                            val bitmap = rememberPoseBitmap(character.assetKey, activePose)
                            if (bitmap != null) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    Image(
                                        bitmap = bitmap,
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .align(Alignment.TopCenter)
                                            .requiredSize(fullW, fullH)
                                    )
                                }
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

        // رياكشن طاير فوق الشخصية
        flyingReaction?.let { emoji ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 150.dp)
            ) {
                Text(emoji, fontSize = 34.sp)
            }
        }

        // ---------------- فوق: كبسولة الدعوة + أدوات يمين
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .background(Color(0xCC0B1020), RoundedCornerShape(20.dp))
                    .border(1.dp, PanelBorder, RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("capsule_invite"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Face,
                    contentDescription = null,
                    tint = GoldAccent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    "ادعي صحابك · ${current?.code ?: roomCode}",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = PanelText
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                "لي",
                fontFamily = ReadexProFontFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = PanelText,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
            Row(
                modifier = Modifier
                    .background(Color(0xCC0B1020), RoundedCornerShape(16.dp))
                    .border(1.dp, PanelBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    // عدد الكراسي الحقيقي من السيرفر؛ لو السيرفر مابعتش عدد، بنعرض
                    // عدد الموجودين بس بدل ما نخترع «من ٥».
                    if ((current?.seats ?: 0) > 0) "$memberCount من ${current?.seats}" else "$memberCount",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = PanelText
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .background(GoldAccent, RoundedCornerShape(12.dp))
                        .clickable { sendAction("focus", JSONObject().put("minutes", focusChoice)) }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("btn_start_focus"),
                ) {
                    Text(
                        if (focusLeft > 0) formatFocus(focusLeft) else "ابدأ تركيز",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1B1B1B)
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(Color(0xCC0B1020), CircleShape)
                    .border(1.dp, PanelBorder, CircleShape)
                    .clickable { onExit() }
                    .testTag("btn_room_exit"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.CallEnd, contentDescription = "خروج", tint = RedClose, modifier = Modifier.size(18.dp))
            }
        }

        // ---------------- تحت: الأدوات + الرياكشن + الشريط
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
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
                                    flyingReaction = emoji
                                }
                                .testTag("reaction_$emoji"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(emoji, fontSize = 18.sp)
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
                    sendAction("mic", JSONObject().put("on", next))
                }
                BottomBarItem(label = "ارفع إيدك", tint = Color(0xFF64B5F6), tag = "bar_hand") {
                    sendAction("hand", JSONObject().put("up", true))
                }
                BottomBarItem(label = "عندي سؤال", tint = Color(0xFFBA68C8), tag = "bar_question") {
                    panel = "PAGE"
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

private fun formatFocus(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return "%02d:%02d".format(m, s)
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
                if (panel == "TOOLS") "أدوات القعدة" else "صفحة المذاكرة",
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
                "ضيف صفحة عشان تبدأ تحدي: جماعي، الكشاف، الجرس",
                fontFamily = ReadexProFontFamily,
                fontSize = 11.sp,
                color = PanelMuted
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelChip("صفحة المذاكرة", Icons.Default.Send, "chip_study_page") { onClose() }
                PanelChip("كاميرا", Icons.Default.PhotoCamera, "chip_camera") { onClose() }
                PanelChip("من الصور", Icons.Default.PhotoCamera, "chip_gallery") { onClose() }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                "تحدي ⚡",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = GoldAccent
            )
            Text(
                "ضيف صفحة الأول عشان تبدأ تحدي: جماعي، الكشاف، الجرس",
                fontFamily = ReadexProFontFamily,
                fontSize = 11.sp,
                color = PanelMuted
            )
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
                            "$minutes",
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    androidx.compose.material3.OutlinedTextField(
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
