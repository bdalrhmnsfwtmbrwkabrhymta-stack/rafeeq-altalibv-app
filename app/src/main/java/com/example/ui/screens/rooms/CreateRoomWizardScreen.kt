package com.example.ui.screens.rooms

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ReadexProFontFamily
import kotlinx.coroutines.launch
import com.hawas.study.dofaati.data.CloudErrorMessages

private val PurpleDark = Color(0xFF4A2F86)
private val PurpleMain = Color(0xFF5E35B1)
private val GoldAccent = Color(0xFFD9A441)
private val MutedText = Color(0xFF6B6B6B)

private val WizardSteps = listOf("القعدة", "الصحاب", "شخصيتك", "الكود")
// تبويبات الشخصية: «أنا» (كروت ولد/بنت) + «الساعة» + «النظارة».
// البشرة/الشعر/اللبس اتشالوا لأنهم محتاجين أصول مرسومة (طبقات منفصلة) ومش
// متاحين في الـassets — واختيار مش بيغيّر حاجة أسوأ من غيابه.
private val CharacterTabs = listOf("أنا", "الساعة", "النظارة")

/**
 * F-021: مسودة القعدة بتتحفظ على الجهاز.
 *
 * الشخصية اللي اختارها المستخدم كانت بتضيع لو إنشاء القعدة فشل (السيرفر مش
 * متاح مثلًا)، فيرجع يختار من الأول. دلوقتي الاختيار بيتحفظ محليًا ويرجع زي
 * ما هو لما يعيد المحاولة.
 */
private const val ROOMS_DRAFT_PREFS = "rooms_wizard_draft"

private fun loadDraftCharacter(context: Context): StudyCharacter = runCatching {
    val prefs = context.getSharedPreferences(ROOMS_DRAFT_PREFS, Context.MODE_PRIVATE)
    val raw = prefs.getString("character", null)
    if (raw.isNullOrBlank()) StudyCharacter() else StudyCharacter.fromJson(raw)
}.getOrDefault(StudyCharacter())

/**
 * رسالة فشل إنشاء القعدة.
 *
 * القاعة كلها على سيرفر متعلم — مش على الجهاز. لما السيرفر يكون مش متاح،
 * الرسالة العامة «اتأكد من النت» مضلّلة: نت المستخدم سليم والسيرفر هو اللي
 * مش موجود. فبنقولها بالنص عشان ما يفضلش يدوّر في جهازه.
 */
private fun roomErrorMessage(t: Throwable?): String {
    val mapped = CloudErrorMessages.forThrowableOr(t, "مش قادر أعمل القعدة دلوقتي.")
    return if (mapped == CloudErrorMessages.OFFLINE) {
        "القاعة محتاجة سيرفر متعلم يكون متاح، والسيرفر مش متاح دلوقتي. جرّب تاني بعد شوية."
    } else {
        mapped
    }
}

private fun saveDraftCharacter(context: Context, character: StudyCharacter) {
    runCatching {
        context.getSharedPreferences(ROOMS_DRAFT_PREFS, Context.MODE_PRIVATE)
            .edit().putString("character", character.toJson()).apply()
    }
}

/**
 * معالج «اعمل قعدة» — ٤ خطوات: القعدة، الصحاب، شخصيتك، الكود.
 *
 * الخطوة الأخيرة بتنشئ القعدة فعليًا على السيرفر (`POST /rooms`) وبتاخد كود ٦ أرقام.
 * لو السيرفر مش متاح، الشاشة بتفضل مفتوحة وبتقول الرسالة — مش بتقفل.
 */
@Composable
fun CreateRoomWizardScreen(
    repository: RoomRepository,
    userName: String,
    onClose: () -> Unit,
    onRoomReady: (StudyRoom, StudyCharacter) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current

    var step by remember { mutableStateOf(0) }
    var roomName by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var seats by remember { mutableStateOf(0) }
    var character by remember { mutableStateOf(loadDraftCharacter(context)) }
    var characterTab by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var createdRoom by remember { mutableStateOf<StudyRoom?>(null) }

    // الاختيار بيتحفظ أول ما يتغيّر — مش بس لما القعدة تنجح.
    androidx.compose.runtime.LaunchedEffect(character) { saveDraftCharacter(context, character) }

    fun createRoomNow() {
        if (busy) return
        scope.launch {
            busy = true
            error = null
            try {
                repository.createRoom(
                    title = roomName,
                    name = userName,
                    character = character.toJson(),
                    subject = subject,
                    seats = seats
                ).onSuccess { room ->
                    createdRoom = room
                    step = 3
                }.onFailure { err ->
                    error = roomErrorMessage(err)
                }
            } catch (t: Throwable) {
                error = roomErrorMessage(t)
            } finally {
                busy = false
            }
        }
    }

    // الزرار السفلي كان بيتقطع تحت شريط النظام. الحشو ده بيخلي الشاشة (والزرار
    // اللي في آخرها) فوق شريط التنقل، وفوق الكيبورد لما يفتح.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF7F7FA))
            .navigationBarsPadding()
            .imePadding()
    ) {
        RoomHeader(
            title = "اعمل قعدة",
            subtitle = if (step < 3) "خطوة ${step + 1} من ٤" else null,
            onBack = { if (step == 0) onClose() else step -= 1 }
        )
        WizardProgress(currentStep = step, steps = WizardSteps)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            when (step) {
                0 -> StepRoomDetails(
                    roomName = roomName,
                    subject = subject,
                    onName = { roomName = it; error = null },
                    onSubject = { subject = it; error = null }
                )

                1 -> StepSeats(seats = seats, onSeats = { seats = it; error = null })

                2 -> StepCharacter(
                    character = character,
                    tab = characterTab,
                    onTab = { characterTab = it },
                    onChange = { character = it }
                )

                else -> StepCode(
                    room = createdRoom,
                    userName = userName,
                    seats = seats
                )
            }

            // F-021: كان ممكن يتعرض مستطيل أحمر فاضي لو النص رجع فاضي — والرسالة
            // الفاضية أسوأ من أي رسالة، لأن المستخدم مش هيفهم حاجة. النص دلوقتي
            // مضمون: لو رجع فاضي بنكتب رسالة واضحة بنفسنا.
            error?.takeIf { it.isNotBlank() }?.let { rawMessage ->
                val message = rawMessage.ifBlank { "حصلت مشكلة ومقدرناش نعرف سببها. جرّب تاني." }
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFFFEBEE), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        message,
                        fontFamily = ReadexProFontFamily,
                        fontSize = 13.sp,
                        color = Color(0xFFB71C1C)
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        when (step) {
            0 -> RoomPrimaryButton(
                text = "التالي",
                enabled = roomName.isNotBlank() && !busy,
                onClick = { step = 1 }
            )

            1 -> RoomPrimaryButton(
                text = "التالي",
                enabled = seats > 0 && !busy,
                onClick = { step = 2 }
            )

            2 -> RoomPrimaryButton(
                text = if (busy) "بنجهّز القعدة..." else "احفظ شخصيتي",
                enabled = !busy,
                onClick = { createRoomNow() }
            )

            else -> {
                val room = createdRoom
                if (room != null) {
                    RoomPrimaryButton(
                        text = "ادخل القعدة",
                        enabled = true,
                        onClick = { onRoomReady(room, character) }
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun StepRoomDetails(
    roomName: String,
    subject: String,
    onName: (String) -> Unit,
    onSubject: (String) -> Unit
) {
    Column {
        Text(
            "سمّي القعدة واكتب المادة",
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = Color(0xFF111111)
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = roomName,
            onValueChange = onName,
            label = { Text("اسم القعدة", fontFamily = ReadexProFontFamily) },
            placeholder = {
                Text("مثال: قعدة مراجعة المحاضرة التانية", fontFamily = ReadexProFontFamily, fontSize = 13.sp)
            },
            supportingText = {
                Text(
                    "مثال: قعدة مراجعة المحاضرة التانية",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = Color(0xFF8A8A8A)
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("input_room_name")
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = subject,
            onValueChange = onSubject,
            label = { Text("المادة", fontFamily = ReadexProFontFamily) },
            placeholder = { Text("مثال: أحياء", fontFamily = ReadexProFontFamily, fontSize = 13.sp) },
            supportingText = {
                Text(
                    "مثال: أحياء",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = Color(0xFF8A8A8A)
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("input_room_subject")
        )
    }
}

@Composable
private fun StepSeats(seats: Int, onSeats: (Int) -> Unit) {
    // زي المرجع بالحرف: كروت في صف واحد، كل كرت أيقونة كرسي فوق والرقم/«أنت» تحتها،
    // الكرت المختار إطاره بنفسجي غامق وخلفيته أغمق، وكرت «٠» رمادي مقفول في آخر الصف
    // (أقصى الشمال في ترتيب RTL)، وتحتها نص كبير «X كراسي».
    // ٦ كروت: «أنت» / ٢ / ٣ / ٤ / ٥ + «٠» مقفول — المرجعين عند المستخدم
    // كانوا متضاربين (واحد فيهم ٥ والتاني فيه ٠)، فاتفقنا على الاتنين مع بعض.
    val options = listOf(1, 2, 3, 4, 5, 0)
    Column {
        Text(
            "كام واحد في القعدة؟",
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = Color(0xFF111111)
        )
        Text(
            "اختار عدد الكراسي على السطوح (إنت منهم)",
            fontFamily = ReadexProFontFamily,
            fontSize = 13.sp,
            color = MutedText
        )
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            // عرض ثابت للكرت + تمرير أفقي: ٦ كروت مش بيتصغّروا عشان يدخلوا.
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { count ->
                val selected = seats == count
                val locked = count == 0
                val border = when {
                    locked -> Color(0xFFE0E0E0)
                    selected -> PurpleDark
                    else -> Color(0xFFC9BEE6)
                }
                val fill = when {
                    locked -> Color(0xFFF2F2F2)
                    selected -> Color(0xFFE1D8F6)
                    else -> Color(0xFFEFEAF9)
                }
                val ink = when {
                    locked -> Color(0xFF9E9E9E)
                    selected -> PurpleDark
                    else -> Color(0xFF5E35B1)
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .background(fill, RoundedCornerShape(16.dp))
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = border,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable(enabled = !locked) { onSeats(count) }
                        .padding(vertical = 12.dp)
                        .testTag("seat_$count"),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.Weekend,
                        contentDescription = null,
                        tint = ink,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        if (count == 1) "أنت" else "$count",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = ink
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            seatsLabel(seats),
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            color = PurpleMain,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** عربي سليم: «كرسي واحد» / «كرسيين» / «X كراسي» — مش «١ كراسي». */
private fun seatsLabel(seats: Int): String = when (seats) {
    0 -> "مفيش كراسي"
    1 -> "كرسي واحد"
    2 -> "كرسيين"
    else -> "$seats كراسي"
}

@Composable
private fun StepCharacter(
    character: StudyCharacter,
    tab: Int,
    onTab: (Int) -> Unit,
    onChange: (StudyCharacter) -> Unit
) {
    Column {
        Text(
            "اختار شخصيتك",
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = Color(0xFF111111)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            CharacterPreview(
                character = character,
                modifier = Modifier
                    .weight(1f)
                    .height(230.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF0B1020), RoundedCornerShape(18.dp))
                    .testTag("character_preview")
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                listOf("😊", "✋", "⭐", "✨", "📖").forEachIndexed { index, emoji ->
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(
                                if (index == 0) GoldAccent else Color.White,
                                CircleShape
                            )
                            .clickable { onTab(0) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(emoji, fontSize = 16.sp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CharacterTabs.forEachIndexed { index, label ->
                val selected = tab == index
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            if (selected) GoldAccent else Color.White,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onTab(index) }
                        .padding(vertical = 8.dp)
                        .testTag("tab_character_$index"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontFamily = ReadexProFontFamily,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) Color.White else Color(0xFF333333)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        when (tab) {
            // «أنا»: ولد (qaada_a_sit) وبنت (qaada_g_sit) — الاتنين أصول مرسومة
            // بنفس الأسلوب، وكارت الوش بيوريهم على طول.
            0 -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CharacterStyles.forEach { (key, label) ->
                    SelectableCard(
                        selected = character.style == key,
                        onClick = { onChange(character.copy(style = key)) },
                        modifier = Modifier.weight(1f).height(120.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            CharacterFace(
                                character = character.copy(style = key),
                                modifier = Modifier
                                    .height(70.dp)
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Text(label, fontFamily = ReadexProFontFamily, fontSize = 13.sp, color = Color(0xFF333333))
                        }
                    }
                }
            }

            1 -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(true to "بساعة", false to "من غير").forEach { (value, label) ->
                    SelectableCard(
                        selected = character.watch == value,
                        onClick = { onChange(character.copy(watch = value)) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(label, fontFamily = ReadexProFontFamily, fontSize = 13.sp, color = Color(0xFF333333))
                    }
                }
            }

            else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "مدورة", 1 to "نظارة", 2 to "من غير").forEach { (value, label) ->
                    SelectableCard(
                        selected = character.glasses == value,
                        onClick = { onChange(character.copy(glasses = value)) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(label, fontFamily = ReadexProFontFamily, fontSize = 13.sp, color = Color(0xFF333333))
                    }
                }
            }
        }
    }
}

@Composable
private fun StepCode(room: StudyRoom?, userName: String, seats: Int) {
    val context = LocalContext.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(
            "القعدة جاهزة! ده الكود",
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = Color(0xFF111111)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (room?.code ?: "").forEach { digit ->
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .background(Color.White, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "$digit",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        color = Color(0xFF111111)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            userName.ifBlank { "أنت" },
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = Color(0xFF333333)
        )
        Text(
            if (seats > 0) "$seats كراسي" else "",
            fontFamily = ReadexProFontFamily,
            fontSize = 13.sp,
            color = MutedText
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .background(PurpleMain, RoundedCornerShape(14.dp))
                    .clickable {
                        val code = room?.code.orEmpty()
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("room", code))
                    }
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .testTag("btn_copy_code")
            ) {
                Text("انسخ الكود", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
            }
            Box(
                modifier = Modifier
                    .background(Color(0xFFF1F1F1), RoundedCornerShape(14.dp))
                    .clickable {
                        val code = room?.code.orEmpty()
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "تعالى نذاكر مع بعض في قاعة التحديات — الكود: $code")
                        }
                        context.startActivity(Intent.createChooser(intent, "ابعت الكود"))
                    }
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .testTag("btn_share_code")
            ) {
                Text("ابعت لصحابك", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF333333))
            }
        }
    }
}
