package com.example.domain.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * وضع الطلب في شاشة فهيم:
 * - ASK_QUESTION: اسأل سؤال — إجابة عربية دقيقة ومنظمة كالسبورة.
 * - EXPLAIN_STEP_BY_STEP: اشرح سؤال — شرح تفصيلي خطوة بخطوة بعمق أكاديمي واضح.
 */
enum class FahimRequestMode(
    val labelAr: String,
    val placeholderAr: String,
    val promptDirective: String
) {
    ASK_QUESTION(
        labelAr = "اسأل سؤال",
        placeholderAr = "اكتب سؤالك في أي مادة دراسية...",
        promptDirective = "أجب عن سؤال الطالب بدقة علمية مباشرة وواضحة ومحددة دون كلام عام، مع إظهار المادة والقاعدة والخطوات المرقمة والنتيجة النهائية والغلطة الشائعة."
    ),
    EXPLAIN_STEP_BY_STEP(
        labelAr = "اشرح سؤال",
        placeholderAr = "اكتب السؤال أو المفهوم الذي تريد شرحه خطوة بخطوة...",
        promptDirective = "اشرح السؤال أو المفهوم خطوة بخطوة كأنك مدرس متمكن يكتب على السبورة أمام الطالب: قسّم الحل لخطوات مرقمة دقيقة ومتسلسلة، ووضّح لماذا نستخدم كل خطوة، مع ذكر المادة والقاعدة والمصطلحات المهمة والنتيجة النهائية والغلطة الشائعة."
    )
}

/**
 * أساليب الشرح القابلة للاختيار من شريط فهيم العلوي.
 */
enum class FahimExplanationStyle(
    val labelAr: String,
    val descriptionAr: String,
    val promptDirective: String
) {
    SIMPLE_BOOK(
        labelAr = "سبورة مبسطة",
        descriptionAr = "شرح منظم بالألوان: المادة، القاعدة، خطوات مرقمة، النتيجة النهائية، والغلطة الشائعة",
        promptDirective = "اشرح بأسلوب معلم متمكن على السبورة بلغة عربية سهلة وواضحة ودقيقة علمياً دون حشو."
    ),
    DEEP_ACADEMIC(
        labelAr = "عميق وأكاديمي",
        descriptionAr = "تحليل علمي دقيق بالفصحى مع تعليل الخطوات واشتقاق القوانين",
        promptDirective = "اشرح باللغة العربية الفصحى العلمية الدقيقة بأسلوب أكاديمي عميق يغطي السبب العلمي والبرهان وتطبيقات الامتحان."
    ),
    EXAM_CONCISE(
        labelAr = "مختصر للامتحان",
        descriptionAr = "خطوات مركزة، القانون مباشرة، النتيجة النهائية، وفخ الامتحان",
        promptDirective = "قدّم شرحاً مركزاً ودقيقاً للامتحان: القانون مباشرة، خطوات الحل الأساسية المرقمة، النتيجة النهائية، وأهم غلطة شائعة في الامتحان."
    ),
    EGYPTIAN_FRIEND(
        labelAr = "مدرس خصوصي مصري",
        descriptionAr = "شرح قريب وواضح باللهجة المصرية مع دقة علمية كاملة",
        promptDirective = "اشرح باللهجة المصرية الودودة الواضحة مع الحفاظ الكامل على الدقة العلمية والمصطلحات الأكاديمية الصحيحة."
    );

    companion object {
        fun fromName(raw: String?): FahimExplanationStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SIMPLE_BOOK
    }
}

/**
 * خطوة مرقمة واحدة على سبورة فهيم.
 */
data class FahimChalkboardStep(
    val stepNumber: Int,
    val title: String,
    val explanation: String,
    val equationOrHighlight: String = ""
)

/**
 * بيانات عرض «سبورة فهيم» الأكاديمية المنظمة بالألوان:
 * - subject: المادة الدراسية
 * - title: عنوان واضح للدرس أو السؤال
 * - assumption: الافتراض المصرّح به إذا كان السؤال غامضاً أو ناقص المعطيات
 * - simply: فكرة الحل/المفهوم بوضوح
 * - formula + formulaNote: القاعدة أو القانون المستخدم وشرح رموزه
 * - keyTerms: المصطلحات المهمة البارزة
 * - steps: الخطوات المرقمة المتسلسلة
 * - finalResult: النتيجة النهائية القاطعة
 * - commonMistake: الغلطة الشائعة وكيف تتجنبها
 * - solvedExample / summary / checkQuestion: عناصر داعمة
 */
data class FahimBookPageData(
    val title: String,
    val simply: String,
    val formula: String = "",
    val formulaNote: String = "",
    val solvedExample: String = "",
    val commonMistake: String = "",
    val summary: String = "",
    val checkQuestion: String = "",
    val subject: String = "",
    val assumption: String = "",
    val keyTerms: List<String> = emptyList(),
    val steps: List<FahimChalkboardStep> = emptyList(),
    val finalResult: String = "",
    val modelUsed: String = ""
) {
    fun toPlainReadableText(): String = buildString {
        if (subject.isNotBlank()) append("المادة: $subject\n")
        if (title.isNotBlank()) append("$title\n\n")
        if (assumption.isNotBlank()) append("الافتراض الموضّح:\n$assumption\n\n")
        if (simply.isNotBlank()) append("الفكرة الأساسية:\n$simply\n\n")
        if (formula.isNotBlank()) {
            append("القاعدة / القانون المستخدم:\n$formula\n")
            if (formulaNote.isNotBlank()) append("$formulaNote\n")
            append("\n")
        }
        if (keyTerms.isNotEmpty()) {
            append("مصطلحات مهمة: ${keyTerms.joinToString(" • ")}\n\n")
        }
        if (steps.isNotEmpty()) {
            append("الخطوات:\n")
            steps.forEach { step ->
                append("${step.stepNumber}. ${step.title}: ${step.explanation}\n")
                if (step.equationOrHighlight.isNotBlank()) {
                    append("   ← ${step.equationOrHighlight}\n")
                }
            }
            append("\n")
        }
        if (finalResult.isNotBlank()) append("النتيجة النهائية:\n$finalResult\n\n")
        if (solvedExample.isNotBlank()) append("مثال تطبيقي:\n$solvedExample\n\n")
        if (commonMistake.isNotBlank()) append("الغلطة الشائعة:\n$commonMistake\n\n")
        if (summary.isNotBlank()) append("الخلاصة:\n$summary\n\n")
        if (checkQuestion.isNotBlank()) append("تأكد من فهمك:\n$checkQuestion")
    }.trim()
}

data class SavedMalzamaNote(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val bookPage: FahimBookPageData? = null,
    val savedAtMillis: Long = System.currentTimeMillis()
)

data class SavedFahimConversation(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val preview: String,
    val messages: List<Pair<Boolean, String>>,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

object FahimBookPageParser {

    fun parseFromJsonBlock(rawJson: String, modelUsed: String = ""): FahimBookPageData? = runCatching {
        val cleaned = FahimGeminiClient.stripMarkdownJsonFences(rawJson)
        val obj = JSONObject(cleaned)
        parseFromJsonObject(obj, modelUsed)
    }.getOrNull()

    fun parseFromJsonObject(obj: JSONObject, modelUsed: String = ""): FahimBookPageData? {
        val subject = obj.optString("subject").trim()
        val title = obj.optString("title").trim()
        val assumption = obj.optString("assumption").trim()
        val simply = obj.optString("simply").trim()
        val formula = obj.optString("formula").trim()
        val formulaNote = obj.optString("formulaNote").trim()
        val solvedExample = obj.optString("solvedExample").trim()
        val commonMistake = obj.optString("commonMistake").trim()
        val summary = obj.optString("summary").trim()
        val checkQuestion = obj.optString("checkQuestion").trim()
        val finalResult = obj.optString("finalResult").trim()

        val keyTermsArr = obj.optJSONArray("keyTerms")
        val keyTerms = buildList {
            if (keyTermsArr != null) {
                for (i in 0 until keyTermsArr.length()) {
                    val term = keyTermsArr.optString(i).trim()
                    if (term.isNotBlank()) add(term)
                }
            }
        }

        val stepsArr = obj.optJSONArray("steps")
        val steps = buildList {
            if (stepsArr != null) {
                for (i in 0 until stepsArr.length()) {
                    val item = stepsArr.opt(i)
                    when (item) {
                        is JSONObject -> {
                            val stepTitle = item.optString("title").trim()
                            val stepExp = item.optString("explanation").trim()
                            val eq = item.optString("equationOrHighlight").trim()
                            val num = item.optInt("stepNumber", i + 1).coerceAtLeast(1)
                            if (stepTitle.isNotBlank() || stepExp.isNotBlank()) {
                                add(
                                    FahimChalkboardStep(
                                        stepNumber = num,
                                        title = stepTitle.ifBlank { "الخطوة $num" },
                                        explanation = stepExp,
                                        equationOrHighlight = eq
                                    )
                                )
                            }
                        }
                        is String -> {
                            val text = item.trim()
                            if (text.isNotBlank()) {
                                add(
                                    FahimChalkboardStep(
                                        stepNumber = i + 1,
                                        title = "الخطوة ${i + 1}",
                                        explanation = text
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        if (title.isBlank() && simply.isBlank() && steps.isEmpty() && finalResult.isBlank() && summary.isBlank()) {
            return null
        }

        return FahimBookPageData(
            title = title.ifBlank { "شرح فهيم" },
            simply = simply,
            formula = formula,
            formulaNote = formulaNote,
            solvedExample = solvedExample,
            commonMistake = commonMistake,
            summary = summary,
            checkQuestion = checkQuestion,
            subject = subject,
            assumption = assumption,
            keyTerms = keyTerms.take(6),
            steps = steps,
            finalResult = finalResult,
            modelUsed = modelUsed.ifBlank { obj.optString("modelUsed").trim() }
        )
    }

    /**
     * يحوّل أي رد نصي إلى بنية «سبورة» منظمة عند استعادة المحادثات القديمة فقط.
     */
    fun buildFromPlainMarkdown(rawText: String, fallbackPrompt: String): FahimBookPageData {
        val cleaned = rawText
            .replace(Regex("""\[BOOK_PAGE_JSON].*?\[/BOOK_PAGE_JSON]""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""```.*?```""", RegexOption.DOT_MATCHES_ALL), "")
            .trim()

        val lines = cleaned.lines().map { it.trim() }.filter { it.isNotBlank() }
        val firstHeading = lines.firstOrNull { it.startsWith("#") || it.startsWith("**") }
            ?.replace(Regex("""^[#*\s•\-]+"""), "")
            ?.replace("**", "")
            ?.trim()
            ?.take(64)

        val title = firstHeading?.takeIf { it.length >= 3 }
            ?: fallbackPrompt
                .replace(Regex("""^(اشرحلي|اشرح لي|اشرح|ما هو|ما هي|إيه|ايه|كيف)\s+"""), "")
                .trim()
                .take(48)
                .ifBlank { "شرح فهيم" }

        val formulaLine = lines.firstOrNull { line ->
            val stripped = line.replace("**", "").replace("`", "").replace("$", "").trim()
            stripped.length in 5..54 && (stripped.contains("=") || stripped.contains("←")) && !stripped.startsWith("http")
        }?.replace("**", "")?.replace("`", "")?.replace("$", "")?.trim().orEmpty()

        val simplyBuf = StringBuilder()
        val exampleBuf = StringBuilder()
        val mistakeBuf = StringBuilder()
        val summaryBuf = StringBuilder()
        val parsedSteps = mutableListOf<FahimChalkboardStep>()
        var checkQ = ""
        var finalResult = ""

        var currentSection = "simply"
        val numberedStepRegex = Regex("""^([0-9٠-٩]+)[.)\-:]\s*(.+)$""")

        for (rawLine in lines) {
            val plain = rawLine
                .replace(Regex("""^[#>\-•\s]+"""), "")
                .replace("**", "")
                .trim()
            if (plain.isBlank() || plain == title) continue

            val stepMatch = numberedStepRegex.find(plain)
            if (stepMatch != null && currentSection in setOf("simply", "steps")) {
                currentSection = "steps"
                val content = stepMatch.groupValues[2].trim()
                val stepTitle = if (content.contains(":")) content.substringBefore(":").trim() else "الخطوة ${parsedSteps.size + 1}"
                val stepBody = if (content.contains(":")) content.substringAfter(":").trim() else content
                parsedSteps += FahimChalkboardStep(
                    stepNumber = parsedSteps.size + 1,
                    title = stepTitle,
                    explanation = stepBody
                )
                continue
            }

            val lower = plain.lowercase()
            when {
                lower.contains("النتيجة النهائية") || lower.startsWith("النتيجة") || lower.startsWith("الإجابة النهائية") -> {
                    currentSection = "result"
                    val after = plain.substringAfter(":", "").trim()
                    if (after.isNotBlank()) finalResult = after
                }
                lower.contains("مثال محلول") || lower.startsWith("مثال") || lower.startsWith("تطبيق عملي") -> {
                    currentSection = "example"
                    val after = plain.substringAfter(":", "").trim()
                    if (after.isNotBlank()) exampleBuf.appendLine(after)
                }
                lower.contains("خطأ شائع") || lower.contains("غلطة شائعة") || lower.contains("انتبه") || lower.contains("تحذير") -> {
                    currentSection = "mistake"
                    val after = plain.substringAfter(":", "").trim()
                    if (after.isNotBlank()) mistakeBuf.appendLine(after)
                }
                lower.contains("الخلاصة") || lower.contains("ملخص") || lower.contains("باختصار") -> {
                    currentSection = "summary"
                    val after = plain.substringAfter(":", "").trim()
                    if (after.isNotBlank()) summaryBuf.appendLine(after)
                }
                lower.contains("اختبر نفسك") || lower.contains("سؤال سريع") || lower.contains("تأكد أنك فهمت") || (plain.endsWith("؟") && lines.indexOf(rawLine) >= lines.lastIndex - 1) -> {
                    val after = if (plain.contains(":")) plain.substringAfter(":").trim() else plain
                    if (after.isNotBlank()) checkQ = after
                }
                else -> {
                    if (formulaLine.isNotBlank() && plain == formulaLine) continue
                    when (currentSection) {
                        "result" -> finalResult = if (finalResult.isBlank()) plain else "$finalResult\n$plain"
                        "example" -> exampleBuf.appendLine(plain)
                        "mistake" -> mistakeBuf.appendLine(plain)
                        "summary" -> summaryBuf.appendLine(plain)
                        else -> simplyBuf.appendLine(plain)
                    }
                }
            }
        }

        val simplyText = simplyBuf.toString().trim().ifBlank { if (parsedSteps.isEmpty()) cleaned else "" }
        val summaryText = summaryBuf.toString().trim()

        return FahimBookPageData(
            title = title,
            simply = simplyText,
            formula = formulaLine,
            formulaNote = "",
            solvedExample = exampleBuf.toString().trim(),
            commonMistake = mistakeBuf.toString().trim(),
            summary = if (summaryText == simplyText) "" else summaryText,
            checkQuestion = checkQ,
            steps = parsedSteps,
            finalResult = finalResult
        )
    }
}

/**
 * مخزن محلي خفيف لتفضيلات «فهيم» وملزمتي وسجل المحادثات.
 */
object FahimLocalNotebookStore {
    private const val PREFS_NAME = "fahim_notebook_prefs"
    private const val KEY_CUSTOM_NAME = "custom_tutor_name"
    private const val KEY_STYLE = "explanation_style"
    private const val KEY_MALZAMA = "saved_malzama_json"
    private const val KEY_HISTORY = "saved_conversations_json"

    fun getCustomTutorName(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_CUSTOM_NAME, "فهيم")?.trim().orEmpty().ifBlank { "فهيم" }
    }

    fun saveCustomTutorName(context: Context, name: String) {
        val clean = name.trim().ifBlank { "فهيم" }.take(24)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_CUSTOM_NAME, clean).apply()
    }

    fun getExplanationStyle(context: Context): FahimExplanationStyle {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STYLE, FahimExplanationStyle.SIMPLE_BOOK.name)
        return FahimExplanationStyle.fromName(raw)
    }

    fun saveExplanationStyle(context: Context, style: FahimExplanationStyle) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_STYLE, style.name).apply()
    }

    fun loadMalzamaNotes(context: Context): List<SavedMalzamaNote> = runCatching {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MALZAMA, "[]").orEmpty()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val bpObj = obj.optJSONObject("bookPage")
                val bp = bpObj?.let { FahimBookPageParser.parseFromJsonObject(it) }
                add(
                    SavedMalzamaNote(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        title = obj.optString("title", "ملاحظة دراسية"),
                        content = obj.optString("content", ""),
                        bookPage = bp,
                        savedAtMillis = obj.optLong("savedAtMillis", System.currentTimeMillis())
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    fun addMalzamaNote(context: Context, note: SavedMalzamaNote): List<SavedMalzamaNote> {
        val updated = (listOf(note) + loadMalzamaNotes(context)).take(40)
        persistMalzama(context, updated)
        return updated
    }

    fun deleteMalzamaNote(context: Context, id: String): List<SavedMalzamaNote> {
        val updated = loadMalzamaNotes(context).filterNot { it.id == id }
        persistMalzama(context, updated)
        return updated
    }

    private fun persistMalzama(context: Context, notes: List<SavedMalzamaNote>) {
        val arr = JSONArray()
        notes.forEach { n ->
            arr.put(JSONObject().apply {
                put("id", n.id)
                put("title", n.title)
                put("content", n.content)
                put("savedAtMillis", n.savedAtMillis)
                n.bookPage?.let { bp ->
                    put("bookPage", JSONObject().apply {
                        put("subject", bp.subject)
                        put("title", bp.title)
                        put("assumption", bp.assumption)
                        put("simply", bp.simply)
                        put("formula", bp.formula)
                        put("formulaNote", bp.formulaNote)
                        put("solvedExample", bp.solvedExample)
                        put("commonMistake", bp.commonMistake)
                        put("summary", bp.summary)
                        put("checkQuestion", bp.checkQuestion)
                        put("finalResult", bp.finalResult)
                        put("modelUsed", bp.modelUsed)
                        put("keyTerms", JSONArray(bp.keyTerms))
                        put("steps", JSONArray().apply {
                            bp.steps.forEach { st ->
                                put(JSONObject().apply {
                                    put("stepNumber", st.stepNumber)
                                    put("title", st.title)
                                    put("explanation", st.explanation)
                                    put("equationOrHighlight", st.equationOrHighlight)
                                })
                            }
                        })
                    })
                }
            })
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_MALZAMA, arr.toString()).apply()
    }

    fun loadConversations(context: Context): List<SavedFahimConversation> = runCatching {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_HISTORY, "[]").orEmpty()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val msgsArr = obj.optJSONArray("messages") ?: JSONArray()
                val msgs = buildList {
                    for (j in 0 until msgsArr.length()) {
                        val m = msgsArr.optJSONObject(j) ?: continue
                        add(m.optBoolean("isUser", false) to m.optString("text", ""))
                    }
                }
                add(
                    SavedFahimConversation(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        title = obj.optString("title", "محادثة سابقة"),
                        preview = obj.optString("preview", ""),
                        messages = msgs,
                        updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis())
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    fun saveConversationSnapshot(context: Context, messages: List<FahimChatMessage>): List<SavedFahimConversation> {
        val validMessages = messages.filterNot { it.isError }
        if (validMessages.isEmpty()) return loadConversations(context)
        val firstUser = validMessages.firstOrNull { it.isUser }?.text?.take(46).orEmpty().ifBlank { "محادثة مع فهيم" }
        val lastReply = validMessages.lastOrNull { !it.isUser }?.text?.take(72).orEmpty()
        val snapshot = SavedFahimConversation(
            title = firstUser,
            preview = lastReply,
            messages = validMessages.map { it.isUser to it.text }
        )
        val existing = loadConversations(context).filterNot { it.title == firstUser }
        val updated = (listOf(snapshot) + existing).take(20)
        val arr = JSONArray()
        updated.forEach { conv ->
            arr.put(JSONObject().apply {
                put("id", conv.id)
                put("title", conv.title)
                put("preview", conv.preview)
                put("updatedAtMillis", conv.updatedAtMillis)
                put("messages", JSONArray().apply {
                    conv.messages.forEach { (isUser, txt) ->
                        put(JSONObject().apply {
                            put("isUser", isUser)
                            put("text", txt)
                        })
                    }
                })
            })
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_HISTORY, arr.toString()).apply()
        return updated
    }
}
