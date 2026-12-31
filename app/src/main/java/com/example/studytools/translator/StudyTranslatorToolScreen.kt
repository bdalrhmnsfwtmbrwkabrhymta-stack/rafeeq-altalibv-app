package com.example.studytools.translator

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.ai.FirebaseStudyChatRepository
import com.example.domain.dictionary.DictionaryAssetLoader
import com.example.domain.dictionary.OfflineDictionaryBundle
import com.example.ui.theme.DisplayArabicFontFamily
import com.example.domain.translate.OnlineTranslator
import com.example.ui.theme.HeaderBrandAmiriFontFamily
import kotlinx.coroutines.launch
import java.util.Locale

private data class TranslatorOutput(
    val primaryTranslation: String,
    val sourceBadge: String,
    val wordMatches: List<Pair<String, String>> = emptyList()
)

@Composable
fun StudyTranslatorToolScreen(
    onNavigateBack: () -> Unit
) {
    BackHandler { onNavigateBack() }

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()

    var bundle by remember { mutableStateOf<OfflineDictionaryBundle?>(null) }
    var sourceLang by remember { mutableStateOf(OnlineTranslator.AUTO) }
    var targetLang by remember { mutableStateOf(OnlineTranslator.LANGUAGES.first()) }
    var inputText by remember { mutableStateOf("") }
    var output by remember { mutableStateOf<TranslatorOutput?>(null) }
    var isTranslatingAi by remember { mutableStateOf(false) }

    val audioEngine = remember(context) {
        com.example.domain.ai.FahimAudioEngine.getShared(context)
    }

    DisposableEffect(Unit) {
        onDispose {
            audioEngine.stop()
        }
    }

    LaunchedEffect(Unit) {
        bundle = DictionaryAssetLoader.loadBundle(context)
    }

    fun executeTranslate(@Suppress("UNUSED_PARAMETER") tryAiForSentences: Boolean = true) {
        val text = inputText.trim()
        if (text.isBlank()) {
            Toast.makeText(context, "أدخل كلمة أو جملة للترجمة", Toast.LENGTH_SHORT).show()
            return
        }
        coroutineScope.launch {
            isTranslatingAi = true
            val online = OnlineTranslator.translate(
                text = text,
                sourceCode = sourceLang.code,
                targetCode = targetLang.code
            )
            if (online.isSuccess) {
                val res = online.getOrThrow()
                val fromLabel = if (sourceLang.code == OnlineTranslator.AUTO.code) {
                    "كشف تلقائي: ${OnlineTranslator.labelOf(res.detectedSourceCode)}"
                } else {
                    OnlineTranslator.labelOf(sourceLang.code)
                }
                output = TranslatorOutput(
                    primaryTranslation = res.translatedText,
                    sourceBadge = "$fromLabel ← ${OnlineTranslator.labelOf(targetLang.code)}"
                )
            } else {
                val offline = bundle?.let { b ->
                    runCatching { translateOfflineFirst(b, text, targetLang.code == "ar") }.getOrNull()
                }
                if (offline != null) {
                    output = offline.copy(
                        sourceBadge = "تعذر الاتصال بالإنترنت · قاموس محلي"
                    )
                } else {
                    Toast.makeText(
                        context,
                        "تعذرت الترجمة: تأكد من اتصال الإنترنت ثم حاول مرة أخرى",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            isTranslatingAi = false
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                inputText = spoken
                executeTranslate()
            }
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF141E30),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("translator_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Color.White)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "المُتَرْجِمُ الدِّرَاسِيُّ",
                                fontFamily = HeaderBrandAmiriFontFamily,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF5B041)
                            )
                            Text(
                                text = "إنجليزي ⇄ عربي بمصطلحات المنهج والأكاديميا",
                                fontFamily = DisplayArabicFontFamily,
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                        Spacer(modifier = Modifier.size(48.dp))
                    }
                }

                // Source / Target language pickers (any language, online)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LanguagePickerField(
                        label = "من لغة",
                        selected = sourceLang,
                        options = listOf(OnlineTranslator.AUTO) + OnlineTranslator.LANGUAGES,
                        accent = MaterialTheme.colorScheme.primary,
                        onSelect = { sourceLang = it; output = null },
                        modifier = Modifier.weight(1f)
                    )

                    IconButton(
                        onClick = {
                            if (sourceLang.code == OnlineTranslator.AUTO.code) {
                                sourceLang = targetLang
                                targetLang = OnlineTranslator.LANGUAGES.first()
                            } else {
                                val previousSource = sourceLang
                                sourceLang = targetLang
                                targetLang = previousSource
                            }
                            output = null
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("translator_swap_button")
                    ) {
                        Icon(
                            Icons.Default.SwapHoriz,
                            contentDescription = "تبديل اللغة",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    LanguagePickerField(
                        label = "إلى لغة",
                        selected = targetLang,
                        options = OnlineTranslator.LANGUAGES,
                        accent = Color(0xFF059669),
                        onSelect = { targetLang = it; output = null },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Input Card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            label = {
                                Text(
                                    if (sourceLang.code == OnlineTranslator.AUTO.code)
                                        "اكتب أو الصق النص بأي لغة..."
                                    else
                                        "اكتب النص بـ${OnlineTranslator.labelOf(sourceLang.code)}..."
                                )
                            },
                            minLines = 3,
                            maxLines = 6,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("translator_input_field")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    try {
                                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                            putExtra(
                                                RecognizerIntent.EXTRA_LANGUAGE,
                                                if (sourceLang.code == OnlineTranslator.AUTO.code || sourceLang.code == "ar") "ar-EG" else sourceLang.code
                                            )
                                        }
                                        voiceLauncher.launch(intent)
                                    } catch (_: Throwable) {
                                        Toast.makeText(context, "الإملاء الصوتي غير مدعوم على هذا الجهاز", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Default.Mic, contentDescription = "إدخال صوتي")
                            }

                            if (inputText.isNotBlank()) {
                                IconButton(
                                    onClick = { inputText = ""; output = null },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Default.Clear, contentDescription = "مسح")
                                }
                            }

                            Spacer(modifier = Modifier.weight(1f))

                            Button(
                                onClick = { executeTranslate(tryAiForSentences = true) },
                                enabled = !isTranslatingAi && inputText.isNotBlank(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("translator_submit_button")
                            ) {
                                if (isTranslatingAi) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                                    Spacer(modifier = Modifier.width(8.dp))
                                } else {
                                    Icon(Icons.Default.Translate, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text("ترجمة الآن", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Quick curriculum phrase chips
                // صف منزلق: Row عادي كان بيزنق الشريحة التالتة لعرض صفر
                // فكلمة «knowledge» كانت بتترسم حرف في كل سطر
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(listOf("sustainable development", "artificial intelligence", "knowledge")) { chip ->
                        AssistChip(
                            onClick = {
                                sourceLang = OnlineTranslator.LANGUAGES.firstOrNull { it.code == "en" } ?: sourceLang
                                targetLang = OnlineTranslator.LANGUAGES.first()
                                inputText = chip
                                executeTranslate()
                            },
                            label = { Text(chip, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }

                // Result Card
                output?.let { res ->
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.5.dp, Color(0xFF059669).copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("translator_result_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFF059669).copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = res.sourceBadge,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF059669),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Row {
                                    val spokenTarget = res.primaryTranslation
                                    IconButton(
                                        onClick = {
                                            audioEngine.speakSingleText(spokenTarget)
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "نطق بالإنجليزية")
                                    }
                                    IconButton(
                                        onClick = {
                                            clipboardManager.setText(AnnotatedString(res.primaryTranslation))
                                            Toast.makeText(context, "تم نسخ الترجمة", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = "نسخ")
                                    }
                                }
                            }

                            Text(
                                text = res.primaryTranslation,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            if (res.wordMatches.isNotEmpty()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Text(
                                    text = "تطابقات ومعانٍ ذات صلة من القاموس:",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                res.wordMatches.take(8).forEach { (term, gloss) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = term,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = gloss,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1.2f)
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
}

private fun translateOfflineFirst(
    bundle: OfflineDictionaryBundle,
    rawQuery: String,
    enToAr: Boolean
): TranslatorOutput {
    val q = rawQuery.trim()
    val matches = mutableListOf<Pair<String, String>>()
    val seen = HashSet<String>()

    fun record(term: String, meaning: String) {
        val key = term.lowercase().trim()
        if (seen.add(key)) {
            matches.add(term to meaning)
        }
    }

    if (enToAr) {
        val qLower = q.lowercase()
        // 1. Exact phrase match in Translation Terms, Curriculum Words, Common Words, Prepositions, Collocations
        bundle.translationTerms.firstOrNull { it.en.equals(qLower, ignoreCase = true) }?.let {
            return TranslatorOutput(
                primaryTranslation = it.ar,
                sourceBadge = "مصطلح ترجمة فوري (${it.topic})",
                wordMatches = listOf(it.en to it.ar)
            )
        }
        bundle.curriculumWords.firstOrNull { it.en.equals(qLower, ignoreCase = true) }?.let {
            val extra = bundle.collocations.filter { c -> c.phrase.contains(qLower, true) }.map { c -> c.phrase to c.ar }
            return TranslatorOutput(
                primaryTranslation = it.ar,
                sourceBadge = "القاموس الشامل (${it.pos})",
                wordMatches = listOf(it.en to it.ar) + extra
            )
        }
        bundle.commonWords.firstOrNull { it.en.equals(qLower, ignoreCase = true) }?.let {
            return TranslatorOutput(
                primaryTranslation = it.ar,
                sourceBadge = "المفردات الشائعة (${it.topic})",
                wordMatches = listOf(it.en to it.ar)
            )
        }

        // 2. Word-by-word gloss + partial phrase lookup
        val words = qLower.split(Regex("[^a-zA-Z-]+")).filter { it.isNotBlank() }
        val wordLookup = buildMap {
            bundle.curriculumWords.forEach { put(it.en.lowercase(), it.ar.substringBefore("/").trim()) }
            bundle.commonWords.forEach { putIfAbsent(it.en.lowercase(), it.ar.substringBefore("/").trim()) }
            bundle.irregularVerbs.forEach {
                val base = it.ar.substringBefore("/").trim()
                putIfAbsent(it.present.lowercase(), base)
                putIfAbsent(it.past.lowercase(), base)
                putIfAbsent(it.pp.lowercase(), base)
            }
        }
        val glossPieces = mutableListOf<String>()
        words.forEach { w ->
            val found = wordLookup[w]
                ?: wordLookup[w.removeSuffix("s")]
                ?: wordLookup[w.removeSuffix("ed")]
                ?: wordLookup[w.removeSuffix("ing")]
            if (found != null) {
                glossPieces.add("$w ($found)")
                record(w, found)
            }
        }

        bundle.translationTerms.filter { it.en.contains(qLower, true) }.take(5).forEach { record(it.en, it.ar) }
        bundle.curriculumWords.filter { it.en.contains(qLower, true) }.take(5).forEach { record(it.en, it.ar) }

        val combined = if (glossPieces.isNotEmpty()) {
            glossPieces.joinToString(" • ")
        } else if (matches.isNotEmpty()) {
            matches.first().second
        } else {
            "لم يطابق هذا التعبير كلمة مفردة في القاموس المحلي — عند الاتصال بالإنترنت يتم استخدام المترجم الذكي تلقائيًا."
        }
        return TranslatorOutput(
            primaryTranslation = combined,
            sourceBadge = "المترجم الفوري بدون إنترنت",
            wordMatches = matches
        )
    } else {
        // Arabic -> English lookup
        bundle.translationTerms.filter { it.ar.contains(q, true) }.forEach { record(it.ar, it.en) }
        bundle.curriculumWords.filter { it.ar.contains(q, true) }.take(8).forEach { record(it.ar, it.en) }
        bundle.commonWords.filter { it.ar.contains(q, true) }.take(8).forEach { record(it.ar, it.en) }

        val primary = matches.firstOrNull()?.second
            ?: "اكتب الكلمة الأساسية أو اتصل بالإنترنت للترجمة السياقية الكاملة."
        return TranslatorOutput(
            primaryTranslation = primary,
            sourceBadge = "بحث عربي - إنجليزي محلي",
            wordMatches = matches
        )
    }
}

@Composable
private fun LanguagePickerField(
    label: String,
    selected: OnlineTranslator.Language,
    options: List<OnlineTranslator.Language>,
    accent: Color,
    onSelect: (OnlineTranslator.Language) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true }
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                    text = label,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = selected.labelAr,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = null,
                        tint = accent
                    )
                }
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { language ->
                DropdownMenuItem(
                    text = { Text(language.labelAr, fontSize = 14.sp) },
                    onClick = {
                        onSelect(language)
                        expanded = false
                    }
                )
            }
        }
    }
}
