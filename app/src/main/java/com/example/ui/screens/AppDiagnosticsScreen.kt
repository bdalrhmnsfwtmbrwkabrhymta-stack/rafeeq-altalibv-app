package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.voice.EnglishBundledVoice
import com.example.ui.screens.english.bestPronunciationMatch
import com.example.ui.screens.english.rememberEnglishSpeech
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.ai
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/**
 * شاشة فحص واحدة: زرار واحد، وكل سطر بيقول حالة حاجة في التطبيق بالرقم اللي اتقاس
 * على الجهاز نفسه — مش من الكود. الغرض إن صورة منها تقول لنا التطبيق واقف فين.
 */
private enum class CheckState { WAITING, RUNNING, OK, WARN, FAIL }

private data class CheckLine(
    val title: String,
    val state: CheckState = CheckState.WAITING,
    val detail: String = "لسه ما اتفحصش"
)

private val OkGreen = Color(0xFF15803D)
private val WarnAmber = Color(0xFF9A3412)
private val FailRed = Color(0xFFB91C1C)
private val IdleGrey = Color(0xFF64748B)
private val BrandPurple = Color(0xFF7C5CFC)

private fun CheckState.color(): Color = when (this) {
    CheckState.OK -> OkGreen
    CheckState.WARN -> WarnAmber
    CheckState.FAIL -> FailRed
    CheckState.RUNNING -> BrandPurple
    CheckState.WAITING -> IdleGrey
}

private fun CheckState.mark(): String = when (this) {
    CheckState.OK -> "✅"
    CheckState.WARN -> "⚠️"
    CheckState.FAIL -> "❌"
    CheckState.RUNNING -> "⏳"
    CheckState.WAITING -> "•"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDiagnosticsScreen(onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val checks = remember {
        mutableStateListOf(
            CheckLine("فايربيز متظبط"),
            CheckLine("توكن App Check"),
            CheckLine("Firestore: كتابة وقراءة"),
            CheckLine("محرك الذكاء الاصطناعي"),
            CheckLine("صوت الكلمة من داخل التطبيق"),
            CheckLine("مقاطع الصوت الشايلها التطبيق")
        )
    }
    var running by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf("") }

    var heardList by remember { mutableStateOf<List<String>>(emptyList()) }
    var heardBest by remember { mutableStateOf("") }
    var heardScore by remember { mutableStateOf(-1) }
    val speech = rememberEnglishSpeech(
        onResult = { },
        onHypotheses = { all ->
            heardList = all
            val (best, score) = bestPronunciationMatch("van", all)
            heardBest = best
            heardScore = score
        }
    )

    fun update(index: Int, state: CheckState, detail: String) {
        checks[index] = checks[index].copy(state = state, detail = detail)
    }

    fun runAll() {
        if (running) return
        running = true
        summary = ""
        for (i in checks.indices) {
            checks[i] = checks[i].copy(state = CheckState.RUNNING, detail = "بيفحص…")
        }
        scope.launch {
            // 1) فايربيز
            update(0, CheckState.RUNNING, "بيفحص…")
            val apps = runCatching { FirebaseApp.getApps(context) }.getOrDefault(emptyList())
            if (apps.isEmpty()) {
                update(0, CheckState.FAIL, "مفيش FirebaseApp — الإعداد مش متحمّل في التطبيق ده")
            } else {
                val project = runCatching { apps.first().options.projectId }.getOrNull().orEmpty()
                update(0, CheckState.OK, "المشروع: $project")
            }

            // 2) توكن App Check — ده اللي بيفشل لما ٤٠٣ بتيجي
            update(1, CheckState.RUNNING, "بيفحص…")
            val tokenStart = System.currentTimeMillis()
            runCatching {
                withTimeout(20_000) {
                    FirebaseAppCheck.getInstance().getAppCheckToken(false).await()
                }
            }.fold(
                onSuccess = { result ->
                    val ms = System.currentTimeMillis() - tokenStart
                    update(1, CheckState.OK, "توكن طوله ${result.token.length} حرف، اتبنى في $ms مللي")
                },
                onFailure = { error ->
                    val ms = System.currentTimeMillis() - tokenStart
                    update(
                        1,
                        CheckState.FAIL,
                        "فشل بعد $ms مللي: ${error.javaClass.simpleName}: ${error.message.orEmpty()}"
                    )
                }
            )

            // 3) Firestore
            update(2, CheckState.RUNNING, "بيفحص…")
            val fsStart = System.currentTimeMillis()
            val docId = "diag-${System.currentTimeMillis()}"
            runCatching {
                withTimeout(20_000) {
                    val db = FirebaseFirestore.getInstance()
                    db.collection("diagnostics").document(docId)
                        .set(mapOf("at" to System.currentTimeMillis(), "kind" to "app-check"))
                        .await()
                    db.collection("diagnostics").document(docId).get().await()
                }
            }.fold(
                onSuccess = { snapshot ->
                    val ms = System.currentTimeMillis() - fsStart
                    update(2, CheckState.OK, "اتكتب واتقرأ في $ms مللي (${snapshot.exists()})")
                },
                onFailure = { error ->
                    val ms = System.currentTimeMillis() - fsStart
                    update(
                        2,
                        CheckState.FAIL,
                        "فشل بعد $ms مللي: ${error.javaClass.simpleName}: ${error.message.orEmpty()}"
                    )
                }
            )

            // 4) محرك الذكاء — نفس المسار اللي بيرجع ٤٠٣
            update(3, CheckState.RUNNING, "بيفحص…")
            val aiStart = System.currentTimeMillis()
            runCatching {
                withTimeout(30_000) {
                    val model = Firebase.ai(backend = GenerativeBackend.googleAI())
                        .generativeModel(modelName = "gemini-4-hydrogen")
                    model.generateContent("اكتب كلمة: تمام")
                }
            }.fold(
                onSuccess = { response ->
                    val ms = System.currentTimeMillis() - aiStart
                    val answer = response.text.orEmpty().trim().take(30)
                    update(3, CheckState.OK, "رد في $ms مللي: «$answer»")
                },
                onFailure = { error ->
                    val ms = System.currentTimeMillis() - aiStart
                    update(
                        3,
                        CheckState.FAIL,
                        "فشل بعد $ms مللي: ${error.javaClass.simpleName}: ${error.message.orEmpty()}"
                    )
                }
            )

            // 5) صوت الكلمة: من ملف جوه التطبيق ولا محتاج نت
            update(4, CheckState.RUNNING, "بيفحص…")
            val assetName = EnglishBundledVoice.assetNameFor("van")
            val hasAsset = runCatching {
                context.assets.open(assetName).use { true }
            }.getOrDefault(false)
            if (!hasAsset) {
                update(4, CheckState.FAIL, "مفيش ملف للكلمة «van» — الصوت هيروح لصوت الجهاز أو الشبكة")
            } else {
                val audioStart = System.currentTimeMillis()
                val played = runCatching { EnglishBundledVoice.play(context, "van") }.getOrDefault(false)
                val ms = System.currentTimeMillis() - audioStart
                if (played) {
                    update(4, CheckState.OK, "اتشغل من ملف داخلي في $ms مللي")
                } else {
                    update(4, CheckState.FAIL, "الملف موجود بس المشغّل رفضه بعد $ms مللي")
                }
            }

            // 6) عدد المقاطع
            update(5, CheckState.RUNNING, "بيفحص…")
            val clipCount = runCatching { context.assets.list("english")?.size ?: 0 }.getOrDefault(0)
            update(
                5,
                if (clipCount > 0) CheckState.OK else CheckState.FAIL,
                "$clipCount مقطع صوت إنجليزي جوه التطبيق"
            )

            val failed = checks.count { it.state == CheckState.FAIL }
            val warned = checks.count { it.state == CheckState.WARN }
            summary = when {
                failed == 0 && warned == 0 -> "كل الفحوص نجحت (${checks.size})"
                else -> "نجح ${checks.size - failed - warned}، تحذير $warned، فشل $failed"
            }
            running = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("فحص التطبيق", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "زرار واحد بيفحص كل حاجة على الجهاز نفسه. لو حاجة واقفة، السطر بتاعها بيقول الرسالة والرقم بالظبط.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = { runAll() },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandPurple),
                shape = RoundedCornerShape(12.dp),
                enabled = !running
            ) {
                Icon(
                    if (running) Icons.Default.Refresh else Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (running) "بيفحص…" else "افحص التطبيق الآن", fontWeight = FontWeight.Bold)
            }

            if (summary.isNotBlank()) {
                Text(summary, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            }

            checks.forEachIndexed { index, line ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(line.state.color(), CircleShape)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "${line.state.mark()} ${line.title}",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = line.detail,
                                fontSize = 12.sp,
                                color = line.state.color(),
                                lineHeight = 17.sp
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "اختبار النطق: قول «van»",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "بيفتح المايك ويقارن كل اللي سمعه بالكلمة. ده اللي بيقيس دقة التعرف على الجهاز.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = {
                    heardList = emptyList()
                    heardBest = ""
                    heardScore = -1
                    if (speech.isListening) speech.stop() else speech.start(listOf("van", "fan"))
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (speech.isListening) "بيسمع… دوس للإيقاف" else "اتكلم: van", fontWeight = FontWeight.Bold)
            }
            if (!speech.serviceAvailable) {
                Text(
                    "الجهاز مش بيدعم التعرف على الكلام، فمش هنقدر نقيس الدقة هنا.",
                    fontSize = 12.sp,
                    color = WarnAmber,
                    textAlign = TextAlign.Start
                )
            }
            speech.errorMessage?.let { message ->
                Text(message, fontSize = 12.sp, color = WarnAmber)
            }
            if (heardList.isNotEmpty()) {
                Text(
                    text = "سمع: ${heardList.joinToString(" | ")}",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (heardScore >= 70) {
                        "أحسن فرض: «$heardBest» — تطابق $heardScore٪"
                    } else {
                        "أحسن فرض: «$heardBest» — تطابق $heardScore٪ (أقل من ٧٠)"
                    },
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (heardScore >= 70) OkGreen else FailRed
                )
            }
        }
    }
}
