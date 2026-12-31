package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel
import kotlinx.coroutines.launch
import java.util.Locale

private const val VOICE_SAMPLE_TEXT = "المذاكرة الذكية بتوفر وقتك، خطوة كل يوم بتفرق."
private const val SPEED_MIN = 0.5f
private const val SPEED_MAX = 2.0f

/**
 * شاشة «الصوت» — صوت الشرح، سرعة القراءة، نغمة الإنجاز، صوت التشجيع والدور.
 * كل حاجة فيها بتشتغل فعليًا على محرك النطق المثبّت على الجهاز، مش أسماء بس.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSoundScreen(
    viewModel: MainViewModel,
    onBackClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val speakerScope = androidx.compose.runtime.rememberCoroutineScope()
    val userSettings by viewModel.userSettings.collectAsState()
    val isEnglish = userSettings.appLanguage == "en"

    var engineReady by remember { mutableStateOf(false) }
    var arabicVoices by remember { mutableStateOf<List<Voice>>(emptyList()) }
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }

    DisposableEffect(Unit) {
        val engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engineReady = true
            }
        }
        tts = engine
        onDispose {
            runCatching { engine.stop() }
            runCatching { engine.shutdown() }
            tts = null
        }
    }

    androidx.compose.runtime.LaunchedEffect(engineReady) {
        if (engineReady) {
            arabicVoices = runCatching {
                (tts?.voices ?: emptySet<Voice>())
                    .filter { it.locale.language.equals("ar", ignoreCase = true) }
                    .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.name })
            }.getOrDefault(emptyList())
        }
    }

    // صوت السيرفر الأول، ولو مش متاح صوت الجهاز — من غير أي رسالة خطأ.
    fun speak(text: String, voiceName: String, rate: Float) {
        // اسم فاضي = المستخدم اختار «صوت النظام الافتراضي» → صوت الجهاز بس، من غير السيرفر.
        val option = voiceName.ifBlank { com.example.domain.ai.AppSpeaker.DEVICE_ONLY }
        speakerScope.launch {
            com.example.domain.ai.AppSpeaker.speak(context, text, option, rate)
        }
    }

    fun playCompletionTone() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            tone.startTone(ToneGenerator.TONE_PROP_ACK, 260)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tone.release() }, 700)
        }
    }

    val selectedVoiceName = userSettings.explanationVoiceName
    val currentLang = remember(userSettings.voiceLanguage) {
        com.example.domain.ai.AppVoiceLanguage.fromCodeOrName(userSettings.voiceLanguage)
    }
    var speedValue by remember(userSettings.readingSpeed) {
        mutableFloatStateOf(userSettings.readingSpeed.coerceIn(SPEED_MIN, SPEED_MAX))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = {
                Text(
                    text = if (isEnglish) "Sound" else "الصوت",
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            navigationIcon = {
                IconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = if (isEnglish) "Back" else "رجوع"
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
                navigationIconContentColor = MaterialTheme.colorScheme.onBackground
            )
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ===== ١) صوت الشرح =====
            item {
                SoundSectionCard(
                    icon = Icons.Default.RecordVoiceOver,
                    title = if (isEnglish) "Explanation voice" else "صوت الشرح",
                    subtitle = if (isEnglish) {
                        "For video, audio summary, whiteboard and Fahim"
                    } else {
                        "للفيديو والملخص الصوتي والسبورة وفهيم"
                    }
                ) {
                    if (arabicVoices.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    RoundedCornerShape(16.dp)
                                )
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isEnglish) "No Arabic voice installed" else "مفيش صوت عربي مثبّت",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (isEnglish) {
                                        "Install an Arabic voice from the device's text-to-speech settings, then come back."
                                    } else {
                                        "ثبّت صوت عربي من إعدادات النطق في الجهاز، وارجع للشاشة دي تختاره."
                                    },
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(onClick = {
                                val intent = Intent("com.android.settings.TTS_SETTINGS")
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { context.startActivity(intent) }
                            }) {
                                Text(if (isEnglish) "Open" else "افتح")
                            }
                        }
                    }
                    // صوت السيرفر هو الأساسي، وجنبه صوت النظام الافتراضي وأصوات الجهاز.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        VoiceCard(
                            modifier = Modifier.weight(1f),
                            title = if (isEnglish) "Server voice" else "الصوت الأساسي",
                            hint = if (isEnglish) "Studio voice · best quality" else "صوت استوديو · أعلى جودة",
                            selected = selectedVoiceName == com.example.domain.ai.ServerSpeech.SERVER_VOICE_ID,
                            onClick = {
                                viewModel.setExplanationVoiceName(com.example.domain.ai.ServerSpeech.SERVER_VOICE_ID)
                                speak(
                                    VOICE_SAMPLE_TEXT,
                                    com.example.domain.ai.ServerSpeech.SERVER_VOICE_ID,
                                    userSettings.readingSpeed
                                )
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    // الأصوات العربية المتاحة (لو موجودة) + «صوت النظام الافتراضي» دايمًا.
                    if (arabicVoices.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val shownVoices = arabicVoices.take(2)
                            val shownLabels = distinctVoiceLabels(shownVoices)
                            shownVoices.forEachIndexed { vIndex, voice ->
                                VoiceCard(
                                    modifier = Modifier.weight(1f),
                                    title = shownLabels.getOrElse(vIndex) { voiceLabel(voice) },
                                    hint = voiceHint(voice),
                                    selected = voice.name == selectedVoiceName,
                                    onClick = {
                                        viewModel.setExplanationVoiceName(voice.name)
                                        speak(VOICE_SAMPLE_TEXT, voice.name, userSettings.readingSpeed)
                                    }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        VoiceCard(
                            modifier = Modifier.weight(1f),
                            title = if (isEnglish) "System default" else "صوت النظام الافتراضي",
                            hint = if (isEnglish) {
                                "Works on any device"
                            } else {
                                "شغال على أي جهاز"
                            },
                            // الاختيار الافتراضي لما مفيش صوت عربي متاح.
                            selected = selectedVoiceName.isBlank(),
                            onClick = {
                                viewModel.setExplanationVoiceName("")
                                speak(VOICE_SAMPLE_TEXT, "", userSettings.readingSpeed)
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (isEnglish) {
                            "Tap a voice to hear it immediately"
                        } else {
                            "دوس على الصوت تسمعه على طول"
                        },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!engineReady) {
                        Text(
                            text = if (isEnglish) "Starting the speech engine…" else "بجهّز محرك النطق…",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    // سطر واحد بس: لغة نطق فهيم — بدل قسم كامل في الإعدادات
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isEnglish) "Fahim speaks" else "لغة نطق فهيم",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PersonaChip(
                                modifier = Modifier.width(88.dp),
                                label = if (isEnglish) "Arabic" else "عربي",
                                selected = currentLang == com.example.domain.ai.AppVoiceLanguage.ARABIC_EG,
                                onClick = {
                                    viewModel.updateVoiceLanguage(
                                        com.example.domain.ai.AppVoiceLanguage.ARABIC_EG
                                    )
                                }
                            )
                            PersonaChip(
                                modifier = Modifier.width(88.dp),
                                label = if (isEnglish) "English" else "إنجليزي",
                                selected = currentLang == com.example.domain.ai.AppVoiceLanguage.ENGLISH,
                                onClick = {
                                    viewModel.updateVoiceLanguage(
                                        com.example.domain.ai.AppVoiceLanguage.ENGLISH
                                    )
                                }
                            )
                        }
                    }
                }
            }

            // ===== ٢) سرعة القراءة الصوتية =====
            item {
                SoundSectionCard(
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    title = if (isEnglish) "Reading speed" else "سرعة القراءة الصوتية",
                    subtitle = if (isEnglish) "Speed of the listen button" else "سرعة صوت زر «اسمع»"
                ) {
                    Column {
                        Slider(
                            value = speedValue,
                            onValueChange = { speedValue = it },
                            onValueChangeFinished = { viewModel.setReadingSpeed(speedValue) },
                            valueRange = SPEED_MIN..SPEED_MAX,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                            )
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isEnglish) "Slower" else "أبطأ",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = {
                                viewModel.setReadingSpeed(speedValue)
                                speak(VOICE_SAMPLE_TEXT, selectedVoiceName, speedValue)
                            }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isEnglish) "Try" else "جرّب")
                            }
                            Text(
                                text = if (isEnglish) "Faster" else "أسرع",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = String.format(Locale.US, "×%.1f", speedValue),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // ===== ٣) نغمة بعد الإنجاز =====
            item {
                SoundSectionCard(
                    icon = Icons.Default.NotificationsActive,
                    title = if (isEnglish) "Completion tone" else "نغمة بعد الإنجاز",
                    subtitle = if (isEnglish) {
                        "Plays when you finish a focus session or hit a high grade"
                    } else {
                        "لما تخلص تركيز أو تجيب درجة عالية"
                    },
                    trailing = {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Switch(
                            checked = userSettings.completionToneEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setCompletionToneEnabled(enabled)
                                if (enabled) playCompletionTone()
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                        Text(
                            text = when {
                                userSettings.completionToneEnabled && isEnglish -> "On"
                                userSettings.completionToneEnabled -> "شغالة"
                                isEnglish -> "Off"
                                else -> "مقفولة"
                            },
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // ===== ٤) صوت التشجيع =====
            item {
                SoundSectionCard(
                    icon = Icons.Default.Person,
                    title = if (isEnglish) "Encouragement voice" else "صوت التشجيع",
                    subtitle = if (isEnglish) {
                        "An enthusiastic line with the answer and the result"
                    } else {
                        "جملة حماسية مع الإجابة والنتيجة"
                    },
                    trailing = {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Switch(
                                checked = userSettings.encouragementVoiceEnabled,
                                onCheckedChange = { viewModel.setEncouragementVoiceEnabled(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                    checkedTrackColor = MaterialTheme.colorScheme.primary
                                )
                            )
                            Text(
                                text = when {
                                    userSettings.encouragementVoiceEnabled && isEnglish -> "On"
                                    userSettings.encouragementVoiceEnabled -> "شغال"
                                    isEnglish -> "Off"
                                    else -> "مقفول"
                                },
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PersonaChip(
                                modifier = Modifier.weight(1f),
                                label = if (isEnglish) "The guide" else "الميسر",
                                selected = userSettings.encouragementPersona == "MURSHID",
                                onClick = { viewModel.setEncouragementPersona("MURSHID") }
                            )
                            PersonaChip(
                                modifier = Modifier.weight(1f),
                                label = if (isEnglish) "The coach" else "الكوتش",
                                selected = userSettings.encouragementPersona == "COACH",
                                onClick = { viewModel.setEncouragementPersona("COACH") }
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PersonaChip(
                                modifier = Modifier.weight(1f),
                                label = if (isEnglish) "I'm a student" else "أنا طالب",
                                selected = userSettings.encouragementRole == "STUDENT_MALE",
                                onClick = { viewModel.setEncouragementRole("STUDENT_MALE") }
                            )
                            PersonaChip(
                                modifier = Modifier.weight(1f),
                                label = if (isEnglish) "I'm a student (f)" else "أنا طالبة",
                                selected = userSettings.encouragementRole == "STUDENT_FEMALE",
                                onClick = { viewModel.setEncouragementRole("STUDENT_FEMALE") }
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = encouragementLine(
                                    userSettings.encouragementPersona,
                                    userSettings.encouragementRole
                                ),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(onClick = {
                                if (userSettings.encouragementVoiceEnabled) {
                                    speak(
                                        encouragementLine(
                                            userSettings.encouragementPersona,
                                            userSettings.encouragementRole
                                        ),
                                        selectedVoiceName,
                                        speedValue
                                    )
                                }
                            }) {
                                Text(if (isEnglish) "Try" else "جرّب")
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(18.dp)) }
        }
    }
}

/** جملة التشجيع الفعلية — بتتغير بالشخصية وبالدور، وبتتقال بنفس محرك النطق. */
fun encouragementLine(persona: String, role: String): String {
    val female = role == "STUDENT_FEMALE"
    return when (persona) {
        "COACH" -> if (female) {
            "شدّي حيلك يا بطلة، النتيجة دي مش صدفة — كمّلي!"
        } else {
            "شدّ حيلك يا بطل، النتيجة دي مش صدفة — كمّل!"
        }
        else -> if (female) {
            "أحسنتِ، خطوة كمان وتوصلي لهدفك."
        } else {
            "أحسنت، خطوة كمان وتوصل لهدفك."
        }
    }
}

@Composable
private fun SoundSectionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            RoundedCornerShape(12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                trailing?.invoke()
            }
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun VoiceCard(
    modifier: Modifier = Modifier,
    title: String,
    hint: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier
            .background(
                color = if (selected) accent.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(16.dp)
            )
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(
                    if (selected) accent else MaterialTheme.colorScheme.surfaceVariant,
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (selected) Icons.Default.Check else Icons.Default.Person,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = title,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Text(
            text = hint,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PersonaChip(
    modifier: Modifier = Modifier,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .background(
                color = if (selected) accent else Color.Transparent,
                shape = RoundedCornerShape(14.dp)
            )
            .border(
                width = 1.dp,
                color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = label,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/** اسم ودود للصوت بدل اسم المحرك الخام. */
private fun voiceLabel(voice: Voice): String {
    val country = when (voice.locale.country.uppercase(Locale.US)) {
        "EG" -> "مصر"
        "SA" -> "السعودية"
        "AE" -> "الإمارات"
        "JO" -> "الأردن"
        "MA" -> "المغرب"
        "DZ" -> "الجزائر"
        "TN" -> "تونس"
        "IQ" -> "العراق"
        "KW" -> "الكويت"
        "QA" -> "قطر"
        "LB" -> "لبنان"
        else -> "عربي"
    }
    // لو الجهاز مش قال البلد، «عربي — عربي» اسم رخم ومكرر — نكتب «صوت عربي»
    return if (country == "عربي") "صوت عربي" else "عربي — $country"
}

/** علامة الفرق الحقيقي بين صوتين (رجل/امرأة) لو الاسم بيقولها. */
private fun voiceGenderHint(voice: Voice): String? {
    val n = voice.name.lowercase(Locale.US)
    return when {
        n.contains("female") || n.contains("woman") || n.contains("_f0") || n.contains("-f-") -> "صوت امرأة"
        n.contains("male") || n.contains("_m0") || n.contains("-m-") -> "صوت رجل"
        else -> null
    }
}

/** عناوين مضمونة الاختلاف — ممنوع خيارين بنفس الاسم في نفس الشاشة. */
private fun distinctVoiceLabels(voices: List<Voice>): List<String> {
    val base = voices.map { voice ->
        val gender = voiceGenderHint(voice)
        if (gender != null) "${voiceLabel(voice)} · $gender" else voiceLabel(voice)
    }
    val seen = mutableMapOf<String, Int>()
    return base.map { label ->
        val count = (seen[label] ?: 0) + 1
        seen[label] = count
        if (count == 1 && base.count { it == label } == 1) label
        else "$label · صوت ${com.example.data.prayer.arabicDigits(count)}"
    }
}

private fun voiceHint(voice: Voice): String {
    val quality = when {
        voice.quality >= Voice.QUALITY_HIGH -> "جودة عالية"
        voice.quality >= Voice.QUALITY_NORMAL -> "جودة عادية"
        else -> "جودة منخفضة"
    }
    return if (voice.isNetworkConnectionRequired) "$quality · أونلاين" else "$quality · على الجهاز"
}
