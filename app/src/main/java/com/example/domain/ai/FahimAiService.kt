package com.example.domain.ai

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.google.firebase.ai.type.Schema
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.coroutines.resume
import com.hawas.study.dofaati.data.CloudErrorMessages

private const val FAHIM_TAG = "FahimAiService"

enum class FahimMoodState {
    FRIENDLY_IDLE,
    HAPPY_LAUGHING,
    ANNOYED_CRYING
}

data class FahimMindMapBranch(
    val title: String,
    val colorHex: Long,
    val items: List<String>
)

data class FahimMindMapData(
    val centerTitle: String,
    val branches: List<FahimMindMapBranch>
)

data class FahimStudyTableRow(
    val timeOrDay: String,
    val taskOrSubject: String,
    val durationOrDetail: String,
    val dayOfWeek: Int = 1,
    val startTime: String = "08:00",
    val endTime: String = "09:00",
    val tintHex: Long = 0xFFF8FAFC
)

data class FahimStudyTableData(
    val title: String,
    val columnHeaders: List<String> = listOf("الوقت", "المهمة", "المدة"),
    val rows: List<FahimStudyTableRow>,
    val isComparisonOnly: Boolean = false
)

data class FahimChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val bookPage: FahimBookPageData? = null,
    val mindMap: FahimMindMapData? = null,
    val studyTable: FahimStudyTableData? = null,
    val isAddedToSchedule: Boolean = false,
    val hasAttachedImage: Boolean = false,
    val isError: Boolean = false,
    val errorDetails: String = "",
    val retryPrompt: String = "",
    val modelUsed: String = "",
    val timestampMillis: Long = System.currentTimeMillis(),
    /** كارت لعبة مسار الوحدة اللي فهيم بيعرضه جوه الشات. */
    val gameCard: com.app.games.curriculum.FahimGameCard? = null,
    /** أزرار رد سريع (زي اختيار المادة/الوحدة). */
    val quickReplies: List<com.app.games.curriculum.FahimQuickReply> = emptyList(),
    /** رد قصير عادي (سؤال لعب مثلًا) — يتعرض في فقاعة بسيطة مش كارت «شرح فهيم». */
    val isSimplePrompt: Boolean = false
)

/**
 * خدمة «فهيم» الحقيقية المربوطة مباشرة بمحرك Gemini:
 * 1. المسار الأساسي: Firebase AI Logic (`Firebase.ai`) عبر `gemini-4-hydrogen` (ThinkingLevel.LOW)
 *    مع تبديل تلقائي عند الأخطاء المؤقتة إلى `gemini-3.5-flash-lite` (ThinkingLevel.MINIMAL)
 *    باستخدام Structured Output (`Schema.obj`) وبث مباشر (`generateContentStream`).
 * 2. المسار الاحتياطي (فقط إذا كان مفتاح `GEMINI_API_KEY` الحقيقي مضبوطًا في Secrets وفشل Firebase AI Logic):
 *    اتصال مباشر عبر `FahimGeminiClient`.
 * 3. ممنوع تمامًا أي ردود وهمية أو قوالب جاهزة — عند أي فشل حقيقي ترجع رسالة خطأ عربية واضحة تشرح السبب.
 */
class FahimAiService(
    private val geminiClient: FahimGeminiClient = FahimGeminiClient()
) {

    suspend fun askFahim(
        prompt: String,
        history: List<FahimChatMessage> = emptyList(),
        imageBytesBase64: String? = null,
        studentContextSummary: String = "",
        customGeminiKey: String = "",
        explanationStyle: FahimExplanationStyle = FahimExplanationStyle.SIMPLE_BOOK,
        requestMode: FahimRequestMode = FahimRequestMode.ASK_QUESTION
    ): FahimChatMessage = withContext(Dispatchers.IO) {
        val cleanPrompt = prompt.trim().ifBlank {
            if (!imageBytesBase64.isNullOrBlank()) {
                "اشرح وحل المسألة الموجودة في هذه الصورة خطوة بخطوة بدقة علمية كاملة"
            } else {
                ""
            }
        }
        if (cleanPrompt.isBlank()) {
            return@withContext FahimChatMessage(
                isUser = false,
                isError = true,
                text = "اكتب سؤالك أو أرفق صورة مسألة أولًا ليبدأ فهيم الشرح."
            )
        }

        val ocrExtractedFromImage = if (!imageBytesBase64.isNullOrBlank()) {
            extractTextFromImageBase64(imageBytesBase64)
        } else {
            ""
        }

        val effectivePrompt = buildString {
            append(cleanPrompt)
            if (ocrExtractedFromImage.isNotBlank()) {
                append("\n\n[نص مستخرج من الصورة المرفقة لمساعدتك في القراءة]:\n")
                append(ocrExtractedFromImage)
            }
        }

        val wantsMindMap = containsAny(
            cleanPrompt,
            "خريطة ذهنية", "خريطه ذهنيه", "تفريع", "mind map", "تلخيص شجري"
        )
        val wantsComparisonTable = containsAny(
            cleanPrompt,
            "مقارنة", "قارن", "الفرق بين", "comparison"
        )
        val wantsStudySchedule = !wantsComparisonTable && containsAny(
            cleanPrompt,
            "جدول", "مراجعة", "خطة مذاكرة", "نظّم وقتي", "schedule"
        )

        val fullSystemInstruction = buildSystemInstruction(
            explanationStyle = explanationStyle,
            requestMode = requestMode,
            studentContextSummary = studentContextSummary,
            wantsMindMap = wantsMindMap,
            wantsStudySchedule = wantsStudySchedule,
            wantsComparisonTable = wantsComparisonTable
        )

        val cleanHistory = history
            .filterNot { it.isError }
            .takeLast(6)
            .map { it.isUser to it.text }

        val targetSchema = buildChalkboardSchema(
            includeMindMap = wantsMindMap,
            includeStudyTable = wantsStudySchedule || wantsComparisonTable
        )

        var lastError: Throwable? = null

        // 1. Primary Real Gemini Engine: Firebase AI Logic (`Firebase.ai`)
        if (FirebaseAiLogicClient.isAvailable()) {
            val firebaseRes = FirebaseAiLogicClient.generateTextWithMetadata(
                prompt = effectivePrompt,
                systemInstruction = fullSystemInstruction,
                imageBytesBase64 = imageBytesBase64,
                chatHistory = cleanHistory,
                temperature = 0.2f,
                responseMimeType = "application/json",
                responseSchema = targetSchema,
                maxOutputTokens = 2048
                // ⚠️ متحطّش ThinkingLevel.MINIMAL هنا: النموذج gemini-4-hydrogen
                // بيرفضها برسالة «Thinking level MINIMAL is not supported for this
                // model» ويفشل النداء بالكامل (رن ask-debug ٤). نسيبها على
                // الافتراضي (LOW) لحد ما نتأكد من المستويات المدعومة.
            )
            firebaseRes.fold(
                onSuccess = { output ->
                    val parsed = parseStructuredChalkboardReply(
                        rawJson = output.text,
                        modelUsed = "محرك الذكاء الاصطناعي (${output.modelUsed})",
                        wantsComparisonTable = wantsComparisonTable
                    )
                    if (parsed != null) {
                        return@withContext parsed
                    }
                    Log.e(FAHIM_TAG, "Structured JSON parse returned null from Firebase AI Logic response.")
                    lastError = IllegalStateException("تعذر قراءة تنسيق الشرح العائد من نموذج Gemini. أعد المحاولة.")
                },
                onFailure = { err ->
                    if (err is CancellationException) throw err
                    Log.e(FAHIM_TAG, "Firebase AI Logic failed: ${err.message}", err)
                    lastError = err
                }
            )
        } else {
            lastError = IllegalStateException("محرك الذكاء الاصطناعي غير مهيأ على هذا الجهاز.")
        }

        // 2. Secondary Real Gemini Key Fallback (ONLY if GEMINI_API_KEY is genuinely configured in Secrets/Dev panel)
        val resolvedGeminiKey = FahimConfig.resolveGeminiApiKey(customGeminiKey)
        if (resolvedGeminiKey.isNotBlank()) {
            val restPrompt = buildString {
                append(effectivePrompt)
                append("\n\nأرجع كائن JSON صالحًا فقط بنفس الحقول المحددة في التعليمات دون أي نص خارجي.")
            }
            val restRes = geminiClient.generateContent(
                prompt = restPrompt,
                apiKey = resolvedGeminiKey,
                systemInstruction = fullSystemInstruction,
                preferredModel = FahimConfig.PRIMARY_MODEL,
                imageBytesBase64 = imageBytesBase64,
                chatHistory = cleanHistory,
                temperature = 0.2,
                responseMimeType = "application/json"
            )
            restRes.fold(
                onSuccess = { rawJson ->
                    val parsed = parseStructuredChalkboardReply(
                        rawJson = rawJson,
                        modelUsed = "Gemini API (${FahimConfig.PRIMARY_MODEL})",
                        wantsComparisonTable = wantsComparisonTable
                    )
                    if (parsed != null) {
                        return@withContext parsed
                    }
                    lastError = IllegalStateException("تعذر تحليل استجابة JSON من Gemini API.")
                },
                onFailure = { err ->
                    if (err is CancellationException) throw err
                    Log.e(FAHIM_TAG, "Direct Gemini REST call failed: ${err.message}", err)
                    lastError = err
                }
            )
        }

        // 3. NO FAKE FALLBACKS — Return explicit, honest Arabic error message
        val userFacingError = buildString {
            append(FirebaseAiLogicClient.formatArabicError(lastError))
            if (resolvedGeminiKey.isBlank() && !FirebaseAiLogicClient.isAvailable()) {
                append("\nلم يتم العثور على مفتاح GEMINI_API_KEY في Secrets ولم يتم تهيئة محرك الذكاء الاصطناعي.")
            }
        }
        FahimChatMessage(
            isUser = false,
            text = userFacingError,
            isError = true,
            errorDetails = CloudErrorMessages.forThrowable(lastError),
            retryPrompt = cleanPrompt
        )
    }

    private fun parseStructuredChalkboardReply(
        rawJson: String,
        modelUsed: String,
        wantsComparisonTable: Boolean
    ): FahimChatMessage? = runCatching {
        val cleaned = FahimGeminiClient.stripMarkdownJsonFences(rawJson)
        val root = JSONObject(cleaned)
        val bookPage = FahimBookPageParser.parseFromJsonObject(root, modelUsed = modelUsed)
            ?: return null

        val parsedMindMap = root.optJSONObject("mindMap")?.let { parseMindMapObject(it) }
        val parsedTable = root.optJSONObject("studyTable")?.let {
            parseStudyTableObject(it, isComparisonOnly = wantsComparisonTable)
        }

        FahimChatMessage(
            isUser = false,
            text = bookPage.toPlainReadableText().ifBlank { bookPage.title },
            bookPage = bookPage,
            mindMap = parsedMindMap,
            studyTable = parsedTable,
            isAddedToSchedule = false,
            isError = false,
            modelUsed = modelUsed
        )
    }.onFailure {
        Log.e(FAHIM_TAG, "Failed to parse chalkboard JSON", it)
    }.getOrNull()

    private fun parseMindMapObject(obj: JSONObject): FahimMindMapData? = runCatching {
        val center = obj.optString("centerTitle").trim()
        val arr = obj.optJSONArray("branches") ?: return null
        val paletteHexes = listOf(0xFF1A6FE3L, 0xFFD97706L, 0xFF10B981L, 0xFF0D9488L)
        val branches = mutableListOf<FahimMindMapBranch>()
        for (i in 0 until arr.length()) {
            val bObj = arr.optJSONObject(i) ?: continue
            val bTitle = bObj.optString("title").trim()
            val itemsArr = bObj.optJSONArray("items")
            val items = buildList {
                if (itemsArr != null) {
                    for (j in 0 until itemsArr.length()) {
                        val itemText = itemsArr.optString(j).trim()
                        if (itemText.isNotBlank()) add(itemText)
                    }
                }
            }
            if (bTitle.isNotBlank() && items.isNotEmpty()) {
                branches += FahimMindMapBranch(
                    title = bTitle,
                    colorHex = paletteHexes[i % paletteHexes.size],
                    items = items.take(5)
                )
            }
        }
        if (center.isBlank() || branches.isEmpty()) null else FahimMindMapData(centerTitle = center, branches = branches)
    }.getOrNull()

    private fun parseStudyTableObject(obj: JSONObject, isComparisonOnly: Boolean): FahimStudyTableData? = runCatching {
        val title = obj.optString("title").trim()
        val colsArr = obj.optJSONArray("columns")
        val cols = buildList {
            if (colsArr != null) {
                for (i in 0 until colsArr.length()) {
                    val col = colsArr.optString(i).trim()
                    if (col.isNotBlank()) add(col)
                }
            }
        }.ifEmpty {
            if (isComparisonOnly) listOf("وجه المقارنة", "العنصر الأول", "العنصر الثاني")
            else listOf("الوقت", "المهمة", "المدة")
        }

        val rowsArr = obj.optJSONArray("rows") ?: return null
        val rowTints = listOf(0xFFFFFFFFL, 0xFFF1F5F9L, 0xFFFEF3C7L, 0xFFECFDF5L, 0xFFEFF6FFL)
        val rows = mutableListOf<FahimStudyTableRow>()
        for (i in 0 until rowsArr.length()) {
            val rObj = rowsArr.optJSONObject(i) ?: continue
            val time = rObj.optString("time").trim()
            val task = rObj.optString("task").trim()
            val duration = rObj.optString("duration").trim()
            if (time.isBlank() && task.isBlank()) continue
            val dayOfWeek = rObj.optInt("dayOfWeek", ((i % 6) + 1)).coerceIn(1, 7)
            val start = rObj.optString("start").ifBlank {
                time.split("-", "–").firstOrNull()?.trim()?.takeIf { it.contains(":") } ?: "08:00"
            }
            val end = rObj.optString("end").ifBlank {
                time.split("-", "–").getOrNull(1)?.trim()?.takeIf { it.contains(":") } ?: "09:30"
            }
            rows += FahimStudyTableRow(
                timeOrDay = time.ifBlank { "—" },
                taskOrSubject = task.ifBlank { "—" },
                durationOrDetail = duration.ifBlank { "—" },
                dayOfWeek = dayOfWeek,
                startTime = start,
                endTime = end,
                tintHex = rowTints[i % rowTints.size]
            )
        }
        if (rows.isEmpty()) null else FahimStudyTableData(
            title = title.ifBlank { if (isComparisonOnly) "جدول المقارنة" else "جدول المذاكرة" },
            columnHeaders = cols.take(3),
            rows = rows,
            isComparisonOnly = isComparisonOnly
        )
    }.getOrNull()

    private suspend fun extractTextFromImageBase64(base64: String): String = runCatching {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return ""
        val image = InputImage.fromBitmap(bitmap, 0)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        suspendCancellableCoroutine<String> { cont ->
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result.text.orEmpty().trim())
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume("")
                }
        }
    }.getOrDefault("")

    private fun buildChalkboardSchema(
        includeMindMap: Boolean,
        includeStudyTable: Boolean
    ): Schema {
        val stepSchema = Schema.obj(
            properties = mapOf(
                "stepNumber" to Schema.integer(description = "رقم الخطوة بالترتيب (1، 2، 3...)"),
                "title" to Schema.string(description = "عنوان قصير وواضح للخطوة كما يكتبه المدرس على السبورة"),
                "explanation" to Schema.string(description = "شرح محدد ودقيق لهذه الخطوة دون كلام عام أو حشو"),
                "equationOrHighlight" to Schema.string(description = "المعادلة الرياضية/الكيميائية أو العبارة المبرزة في هذه الخطوة إن وجدت، وإلا نص فارغ")
            ),
            optionalProperties = listOf("equationOrHighlight")
        )

        val properties = mutableMapOf<String, Schema>(
            "subject" to Schema.string(description = "اسم المادة الدراسية بدقة مثل: الكيمياء، الفيزياء، الرياضيات، اللغة العربية، الأحياء، الإنجليزية، التاريخ"),
            "title" to Schema.string(description = "عنوان محدد وواضح للسؤال أو المفهوم كما يُكتب أعلى السبورة"),
            "assumption" to Schema.string(description = "إذا كان السؤال غامضًا أو ناقص المعطيات، اذكر الافتراض الذي اعتمدته بوضوح؛ وإذا كان السؤال واضحًا اتركه نصًا فارغًا"),
            "simply" to Schema.string(description = "توضيح مباشر ومحدد لفكرة السؤال أو المفهوم في سطرين"),
            "formula" to Schema.string(description = "القاعدة أو القانون أو المعادلة العلمية/النحوية المستخدمة في الحل بدقة"),
            "formulaNote" to Schema.string(description = "شرح رموز القانون أو شروط تطبيق القاعدة باختصار واضح"),
            "keyTerms" to Schema.array(
                items = Schema.string(),
                description = "قائمة من 2 إلى 5 مصطلحات علمية أو مفاهيم مهمة بارزة في هذا الشرح"
            ),
            "steps" to Schema.array(
                items = stepSchema,
                description = "خطوات الشرح أو الحل مرقمة ومتسلسلة بترتيب كتابة المدرس على السبورة (من 3 إلى 6 خطوات دقيقة)"
            ),
            "finalResult" to Schema.string(description = "النتيجة النهائية أو الإجابة القاطعة مع وحدة القياس إن وجدت"),
            "commonMistake" to Schema.string(description = "الغلطة الشائعة التي يقع فيها الطلاب في هذا النوع من الأسئلة وكيف يتجنبونها"),
            "summary" to Schema.string(description = "خلاصة مركزة جدًا للمراجعة في سطر واحد أو سطرين"),
            "checkQuestion" to Schema.string(description = "سؤال قصير ومحدد للتأكد أن الطالب استوعب الفكرة")
        )

        val optionalFields = mutableListOf("assumption", "formulaNote", "summary", "checkQuestion")

        if (includeMindMap) {
            properties["mindMap"] = Schema.obj(
                properties = mapOf(
                    "centerTitle" to Schema.string(description = "العنوان المركزي للخريطة الذهنية"),
                    "branches" to Schema.array(
                        items = Schema.obj(
                            properties = mapOf(
                                "title" to Schema.string(description = "عنوان الفرع"),
                                "items" to Schema.array(items = Schema.string(), description = "نقاط الفرع")
                            )
                        )
                    )
                )
            )
            optionalFields.add("mindMap")
        }

        if (includeStudyTable) {
            properties["studyTable"] = Schema.obj(
                properties = mapOf(
                    "title" to Schema.string(description = "عنوان الجدول"),
                    "columns" to Schema.array(items = Schema.string(), description = "عناوين 3 أعمدة"),
                    "rows" to Schema.array(
                        items = Schema.obj(
                            properties = mapOf(
                                "time" to Schema.string(description = "العمود الأول (الوقت أو وجه المقارنة)"),
                                "task" to Schema.string(description = "العمود الثاني (المهمة أو العنصر الأول)"),
                                "duration" to Schema.string(description = "العمود الثالث (المدة أو العنصر الثاني)")
                            )
                        )
                    )
                )
            )
            optionalFields.add("studyTable")
        }

        return Schema.obj(
            properties = properties,
            optionalProperties = optionalFields
        )
    }

    private fun buildSystemInstruction(
        explanationStyle: FahimExplanationStyle,
        requestMode: FahimRequestMode,
        studentContextSummary: String,
        wantsMindMap: Boolean,
        wantsStudySchedule: Boolean,
        wantsComparisonTable: Boolean
    ): String = buildString {
        append(FAHIM_SYSTEM_PROMPT)
        append("\n\nوضع الطلب المختار من الطالب (${requestMode.labelAr}):\n")
        append(requestMode.promptDirective)
        append("\n\nأسلوب الشرح:\n")
        append(explanationStyle.promptDirective)
        if (studentContextSummary.isNotBlank()) {
            append("\n\nمعلومات عن مواد الطالب:\n").append(studentContextSummary)
        }
        if (wantsMindMap) {
            append("\n\nأضف حقل mindMap مكتمل ومنظم بدقة داخل كائن JSON.")
        }
        if (wantsComparisonTable) {
            append("\n\nأضف حقل studyTable كجدول مقارنة علمي دقيق بـ 3 أعمدة: [وجه المقارنة، العنصر الأول، العنصر الثاني].")
        } else if (wantsStudySchedule) {
            append("\n\nأضف حقل studyTable كجدول مذاكرة عملي بـ 3 أعمدة: [الوقت، المهمة، المدة].")
        }
    }

    private fun containsAny(text: String, vararg terms: String): Boolean {
        val lower = text.lowercase()
        return terms.any { lower.contains(it.lowercase()) }
    }

    companion object {
        private val FAHIM_SYSTEM_PROMPT = """
            أنت «فهيم» — معلم خبير ودقيق جدًا داخل تطبيق «متعلم» لطلاب المدارس والثانوية.
            قواعد صارمة لا يجوز مخالفتها أبدًا:
            1. الدقة الأكاديمية أولًا: في الرياضيات والفيزياء والكيمياء والنحو والأحياء والتاريخ وجميع المواد، راجع كل حساب ومعادلة وتكافؤ ووحدة قياس وإعراب قبل الإجابة. ممنوع التخمين العشوائي أو الكلام العام الإنشائي.
            2. التنظيم مثل السبورة: اكتب الشرح بترتيب منطقي متسلسل كما يكتب المدرس على السبورة تمامًا:
               - حدد المادة الدراسية في `subject` **من محتوى السؤال نفسه**، لا من لغة كتابته ولا من آخر مادة اتكلمت فيها قبل كده. سؤال مكتوب بالإنجليزية عن قانون نيوتن → المادة «الفيزياء». لو الموضوع مش واضح أو مش تابع لمادة → «عام».
               - إذا كان السؤال غامضًا أو يحتمل أكثر من تفسير أو تنقصه معطيات (مثل درجة حرارة قياسية أو قيمة عجلة الجاذبية g = 9.8 m/s² أو سياق جملة نحوية)، صرّح بوضوح في `assumption` بالافتراض الذي استخدمته. أما إذا كان واضحًا تمامًا فاترك `assumption` نصًا فارغًا "".
               - اكتب القاعدة أو القانون المستخدم بدقة في `formula` مع شرح الرموز في `formulaNote`.
               - استخرج أهم 2 إلى 5 مصطلحات علمية بارزة في `keyTerms`.
               - اكتب الحل/الشرح في خطوات مرقمة ومتسلسلة ومحددة جدًا داخل `steps` (كل خطوة بعنوان واضح وشرح محدد ومعادلة/توضيح بارز في `equationOrHighlight`).
               - اكتب النتيجة النهائية القاطعة مع الوحدة الصحيحة في `finalResult`.
               - اذكر أشهر غلطة شائعة يقع فيها الطلاب في هذا السؤال وكيف يتجنبها في `commonMistake`.
            3. كل الشرح باللغة العربية الواضحة والسلسة دائمًا، حتى لو كان السؤال بلغة أخرى، وتُكتب المعادلات والرموز العلمية بصيغتها القياسية الصحيحة.
            4. لا تذكر أي تفاصيل تقنية عن JSON أو السيرفرات أو المفاتيح داخل الشرح.
        """.trimIndent()
    }
}
