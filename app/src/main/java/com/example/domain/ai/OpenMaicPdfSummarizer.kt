package com.example.domain.ai

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val WHITEBOARD_TAG = "OpenMaicPdfSummarizer"

/**
 * حالة سبورة فهيم الذكية — تبدأ دائمًا بحالة [Empty] نظيفة بدون أي بيانات وهمية مسبقة.
 */
sealed class WhiteboardState {
    data object Empty : WhiteboardState()
    data class Loading(val statusMessage: String = "فهيم يجهز الشرح على السبورة عبر Gemini...") : WhiteboardState()
    data class Active(val session: OpenMaicBoardSession) : WhiteboardState()
    data class Error(val message: String, val retryPrompt: String = "") : WhiteboardState()
}

/**
 * أنواع العناصر الرسومية المتوافقة مع محرك Excalidraw المنظم على كراسة المربعات.
 */
enum class ExcalidrawElementType {
    LINE,
    ARROW,
    RECT,
    CIRCLE,
    RESISTOR,
    BATTERY,
    TRIANGLE,
    LABEL,
    NODE;

    companion object {
        fun fromName(raw: String): ExcalidrawElementType =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: LINE
    }
}

/**
 * عنصر رسم متجهي بإحداثيات معيارية (0f..1f) لتكيّف مثالي مع جميع أحجام الشاشات.
 */
data class ExcalidrawElementData(
    val type: ExcalidrawElementType,
    val x1: Float = 0.1f,
    val y1: Float = 0.5f,
    val x2: Float = 0.9f,
    val y2: Float = 0.5f,
    val x3: Float = 0.5f,
    val y3: Float = 0.2f,
    val radius: Float = 0.12f,
    val colorHex: Long = 0xFF1E1B18L,
    val label: String = "",
    val strokeWidthDp: Float = 2.4f
)

/**
 * جدول منظم للمقارنات أو القوانين أو النتائج يُعرض بنظام موحد داخل السبورة.
 */
data class StructuredTableData(
    val title: String,
    val headers: List<String>,
    val rows: List<List<String>>
)

/**
 * محرك سبورة فهيم الحقيقية المربوطة مباشرة بنموذج Gemini:
 * - يستخرج نصوص صفحات PDF عبر Android PdfRenderer + PDFBox + ML Kit OCR.
 * - يستخدم Firebase AI Logic (`gemini-4-hydrogen` مع تبديل تلقائي إلى `gemini-3.5-flash-lite`) كمحرك أساسي،
 *   ومفتاح `GEMINI_API_KEY` (إن وُجد في Secrets) كمسار احتياطي حقيقي فقط.
 * - لا يعيد أبدًا شروحات وهمية أو قوالب جاهزة عند الفشل؛ يرفع خطأ عربي واضح للمستخدم.
 */
class OpenMaicPdfSummarizer(
    private val geminiClient: FahimGeminiClient = FahimGeminiClient(),
    private val pdfBoardEngine: OpenMaicPdfBoardEngine = OpenMaicPdfBoardEngine(geminiClient)
) {

    suspend fun inspectPdfPage(
        context: Context,
        uri: Uri,
        pageIndex: Int = 0
    ): OpenMaicPdfDocument? = pdfBoardEngine.inspectAndLoadPdfPage(context, uri, pageIndex)

    suspend fun summarizeAndBuildSessionResult(
        topicOrQuestion: String,
        dialect: FahimDialect,
        pdfDoc: OpenMaicPdfDocument? = null,
        customGeminiKey: String = "",
        preferMindMap: Boolean = false,
        isFullExplanation: Boolean = true
    ): Result<OpenMaicBoardSession> = withContext(Dispatchers.IO) {
        val cleanPrompt = topicOrQuestion.trim().ifBlank {
            if (pdfDoc != null) "لخّص واشرح صفحة ${pdfDoc.currentPageIndex + 1} من ${pdfDoc.displayName}"
            else ""
        }
        if (cleanPrompt.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("اكتب السؤال أو الموضوع المطلوب شرحه على السبورة أولًا.")
            )
        }

        val apiKey = FahimConfig.resolveGeminiApiKey(customGeminiKey)
        val systemInstruction = buildWhiteboardGeminiSystemPrompt(dialect, isFullExplanation)
        val userPrompt = buildWhiteboardUserPrompt(cleanPrompt, pdfDoc, preferMindMap)
        val pageImageBase64 = if (pdfDoc?.currentPagePreviewBitmap != null && pdfDoc.extractedPageText.length < 100) {
            pdfBoardEngine.encodeBitmapForVision(pdfDoc.currentPagePreviewBitmap)
        } else {
            null
        }

        fun finalizeSession(rawJson: String, modelLabel: String): OpenMaicBoardSession? {
            val base = pdfBoardEngine.parseOpenMaicSessionJson(rawJson, cleanPrompt, dialect, pdfDoc)
                ?: return null
            val chalkboard = runCatching {
                val root = JSONObject(FahimGeminiClient.stripMarkdownJsonFences(rawJson))
                parseChalkboardFromWhiteboardRoot(root, base, modelLabel)
            }.getOrNull()
            val scenes = base.animatedScenes.ifEmpty {
                WhiteboardSceneScriptBuilder.buildScenesFromSession(
                    topicTitle = base.topicTitle,
                    lesson = base.lesson,
                    mindMap = base.mindMap,
                    agentSummary = base.agentSummaryText,
                    isFullExplanation = isFullExplanation
                )
            }
            return base.copy(
                animatedScenes = if (isFullExplanation) scenes else scenes.take(4),
                chalkboardData = chalkboard
            )
        }

        var lastError: Throwable? = null

        // 1. Primary Real Gemini Engine: Firebase AI Logic (`Firebase.ai`)
        if (FirebaseAiLogicClient.isAvailable()) {
            val aiRes = FirebaseAiLogicClient.generateTextWithMetadata(
                prompt = userPrompt,
                systemInstruction = systemInstruction,
                imageBytesBase64 = pageImageBase64,
                temperature = 0.22f,
                responseMimeType = "application/json",
                maxOutputTokens = 4096
            )
            aiRes.fold(
                onSuccess = { output ->
                    val parsed = finalizeSession(output.text, "محرك الذكاء الاصطناعي (${output.modelUsed})")
                    if (parsed != null) {
                        return@withContext Result.success(parsed)
                    }
                    Log.e(WHITEBOARD_TAG, "Whiteboard JSON parsing failed for Firebase AI Logic output.")
                    lastError = IllegalStateException("تعذر قراءة بنية السبورة العائدة من نموذج Gemini. أعد المحاولة.")
                },
                onFailure = { err ->
                    if (err is CancellationException) throw err
                    Log.e(WHITEBOARD_TAG, "Firebase AI Logic whiteboard failed: ${err.message}", err)
                    lastError = err
                }
            )
        } else {
            lastError = IllegalStateException("محرك الذكاء الاصطناعي غير مهيأ على هذا الجهاز.")
        }

        // 2. Secondary Real Gemini API Key Fallback (only if configured in Secrets / Dev Panel)
        if (apiKey.isNotBlank()) {
            val restRes = geminiClient.generateContent(
                prompt = userPrompt,
                apiKey = apiKey,
                systemInstruction = systemInstruction,
                preferredModel = FahimConfig.PRIMARY_MODEL,
                imageBytesBase64 = pageImageBase64,
                temperature = 0.22,
                responseMimeType = "application/json"
            )
            restRes.fold(
                onSuccess = { raw ->
                    val parsed = finalizeSession(raw, "Gemini API (${FahimConfig.PRIMARY_MODEL})")
                    if (parsed != null) {
                        return@withContext Result.success(parsed)
                    }
                    lastError = IllegalStateException("تعذر قراءة استجابة السبورة من Gemini API.")
                },
                onFailure = { err ->
                    if (err is CancellationException) throw err
                    Log.e(WHITEBOARD_TAG, "Direct Gemini REST whiteboard failed: ${err.message}", err)
                    lastError = err
                }
            )
        }

        // 3. ZERO FAKE FALLBACKS — Return explicit Arabic error
        Result.failure(
            IllegalStateException(FirebaseAiLogicClient.formatArabicError(lastError))
        )
    }

    /**
     * يحوّل رد فهيم المنظم (`FahimBookPageData`) مباشرةً إلى جلسة سبورة تفاعلية خطوة بخطوة
     * دون إعادة إرسال الطلب للنموذج.
     */
    fun buildSessionFromChalkboard(bookPage: FahimBookPageData): OpenMaicBoardSession {
        val boardSteps = if (bookPage.steps.isNotEmpty()) {
            bookPage.steps.mapIndexed { idx, step ->
                WhiteboardStep(
                    index = idx,
                    rightGivenText = step.title,
                    leftOperationText = step.equationOrHighlight,
                    centerFormulaText = step.explanation,
                    speechLine = "${step.title}. ${step.explanation}",
                    isFinalResult = idx == bookPage.steps.lastIndex,
                    arabicTitle = "${step.stepNumber}. ${step.title} — ${step.explanation}",
                    ltrFormula = step.equationOrHighlight
                )
            }
        } else {
            listOf(
                WhiteboardStep(
                    index = 0,
                    rightGivenText = bookPage.title,
                    centerFormulaText = bookPage.simply,
                    speechLine = bookPage.simply.ifBlank { bookPage.title },
                    isFinalResult = true,
                    arabicTitle = bookPage.simply.ifBlank { bookPage.title },
                    ltrFormula = bookPage.formula
                )
            )
        }

        val lesson = FahimWhiteboardLesson(
            title = bookPage.title.ifBlank { "شرح على السبورة" },
            sceneType = WhiteboardGeometryScene.ELECTRIC_CIRCUIT,
            steps = boardSteps,
            finalSummaryText = bookPage.finalResult.ifBlank { bookPage.summary.ifBlank { bookPage.title } }
        )

        val mindMapBranches = buildList {
            if (bookPage.formula.isNotBlank()) {
                add(FahimMindMapBranch("القاعدة / القانون", 0xFF4F46E5L, listOf(bookPage.formula)))
            }
            if (bookPage.keyTerms.isNotEmpty()) {
                add(FahimMindMapBranch("مصطلحات مهمة", 0xFF0D9488L, bookPage.keyTerms.take(4)))
            }
            if (bookPage.finalResult.isNotBlank()) {
                add(FahimMindMapBranch("النتيجة النهائية", 0xFF059669L, listOf(bookPage.finalResult)))
            }
            if (bookPage.commonMistake.isNotBlank()) {
                add(FahimMindMapBranch("الغلطة الشائعة", 0xFFDC2626L, listOf(bookPage.commonMistake)))
            }
        }.ifEmpty {
            listOf(FahimMindMapBranch("نقاط الشرح", 0xFF1A6FE3L, boardSteps.map { it.displayArabicTitle() }.take(4)))
        }

        val mindMap = FahimMindMapData(
            centerTitle = bookPage.title.take(36),
            branches = mindMapBranches
        )

        val studyTable = FahimStudyTableData(
            title = "خطوات المراجعة: ${bookPage.title.take(30)}",
            columnHeaders = listOf("الخطوة", "المحتوى", "التركيز"),
            rows = boardSteps.mapIndexed { idx, st ->
                FahimStudyTableRow(
                    timeOrDay = "خطوة ${idx + 1}",
                    taskOrSubject = st.displayArabicTitle().take(60),
                    durationOrDetail = st.displayLtrFormula().ifBlank { "تطبيق" },
                    dayOfWeek = 1,
                    tintHex = if (idx % 2 == 0) 0xFFFFFFFFL else 0xFFF8FAFC
                )
            },
            isComparisonOnly = true
        )

        val scenes = WhiteboardSceneScriptBuilder.buildScenesFromSession(
            topicTitle = bookPage.title,
            lesson = lesson,
            mindMap = mindMap,
            agentSummary = bookPage.summary.ifBlank { bookPage.simply },
            isFullExplanation = true
        )

        return OpenMaicBoardSession(
            topicTitle = bookPage.title,
            lesson = lesson,
            mindMap = mindMap,
            studyTable = studyTable,
            agentSummaryText = bookPage.summary.ifBlank { bookPage.simply },
            animatedScenes = scenes,
            chalkboardData = bookPage
        )
    }

    private fun parseChalkboardFromWhiteboardRoot(
        root: JSONObject,
        session: OpenMaicBoardSession,
        modelLabel: String
    ): FahimBookPageData {
        val chalkboardSteps = mutableListOf<FahimChalkboardStep>()
        val rawCbSteps = root.optJSONArray("chalkboardSteps")
        if (rawCbSteps != null) {
            for (i in 0 until rawCbSteps.length()) {
                val obj = rawCbSteps.optJSONObject(i) ?: continue
                val t = obj.optString("title").trim()
                val e = obj.optString("explanation").trim()
                val eq = obj.optString("equationOrHighlight").trim()
                if (t.isNotBlank() || e.isNotBlank()) {
                    chalkboardSteps += FahimChalkboardStep(
                        stepNumber = obj.optInt("stepNumber", i + 1).coerceAtLeast(1),
                        title = t.ifBlank { "الخطوة ${i + 1}" },
                        explanation = e,
                        equationOrHighlight = eq
                    )
                }
            }
        }
        val finalSteps = chalkboardSteps.ifEmpty {
            session.lesson.steps.mapIndexed { idx, st ->
                FahimChalkboardStep(
                    stepNumber = idx + 1,
                    title = st.displayArabicTitle(),
                    explanation = st.speechLine.ifBlank { st.centerFormulaText },
                    equationOrHighlight = st.displayLtrFormula()
                )
            }
        }
        val keyTermsArr = root.optJSONArray("keyTerms")
        val keyTerms = buildList {
            if (keyTermsArr != null) {
                for (i in 0 until keyTermsArr.length()) {
                    val term = keyTermsArr.optString(i).trim()
                    if (term.isNotBlank()) add(term)
                }
            }
        }
        return FahimBookPageData(
            subject = root.optString("subject").trim(),
            title = root.optString("topicTitle").trim().ifBlank { session.topicTitle },
            assumption = root.optString("assumption").trim(),
            simply = root.optString("simply").trim().ifBlank { session.agentSummaryText },
            formula = root.optString("formula").trim(),
            formulaNote = root.optString("formulaNote").trim(),
            keyTerms = keyTerms.take(6),
            steps = finalSteps,
            finalResult = root.optString("finalResult").trim().ifBlank { session.lesson.finalSummaryText },
            commonMistake = root.optString("commonMistake").trim(),
            summary = root.optString("agentSummaryText").trim().ifBlank { session.agentSummaryText },
            modelUsed = modelLabel
        )
    }

    private fun buildWhiteboardGeminiSystemPrompt(
        dialect: FahimDialect,
        isFullExplanation: Boolean = true
    ): String {
        val dialectRule = when (dialect) {
            FahimDialect.EGYPTIAN -> "اللهجة المصرية الواضحة والدقيقة علميًا مثل مدرس خصوصي متمكن"
            FahimDialect.FUSHA -> "اللغة العربية الفصحى العلمية الواضحة والدقيقة"
        }
        val sceneCountRule = if (isFullExplanation) {
            "أنشئ 5 إلى 6 مشاهد متكاملة في \"animatedScenes\""
        } else {
            "أنشئ 3 إلى 4 مشاهد مركزة في \"animatedScenes\""
        }

        return """
            أنت «فهيم» — محرك السبورة التفاعلية العلمية داخل تطبيق «متعلم».
            الدقة الأكاديمية إلزامية 100% في كل مادة (الكيمياء، الفيزياء، الرياضيات، اللغة العربية، الأحياء، التاريخ...). ممنوع الكلام العام أو الإجابات الغامضة.
            اكتب الشرح بـ $dialectRule كأن مدرسًا يكتب على السبورة خطوة بخطوة:
            - حدد المادة الدراسية في "subject".
            - إذا كان السؤال غامضًا أو ناقص المعطيات، وضّح الافتراض في "assumption"، وإلا اتركه فارغًا "".
            - اكتب القاعدة أو القانون المستخدم في "formula" مع شرح الرموز في "formulaNote".
            - أضف أهم المصطلحات في "keyTerms" (2 إلى 5 مصطلحات).
            - اكتب الخطوات المرقمة المتسلسلة في "chalkboardSteps" وأيضًا في "steps" (فصل الشرح العربي في arabicTitle عن المعادلة في ltrFormula).
            - اكتب النتيجة النهائية القاطعة في "finalResult" و "finalSummaryText".
            - اكتب أشهر غلطة شائعة في "commonMistake".
            - $sceneCountRule وأضف عناصر رسم متجهي في "excalidrawElements" (5 إلى 8 عناصر بإحداثيات 0.08..0.92).
            أرجع كائن JSON صالحًا فقط بدون أي نص خارجي بالصيغة:
            {
              "subject": "اسم المادة الدراسية",
              "topicTitle": "عنوان دقيق لسؤال الطالب",
              "assumption": "الافتراض الموضح إن وجد غموض وإلا نص فارغ",
              "simply": "توضيح مباشر لفكرة السؤال في سطرين",
              "formula": "القانون أو القاعدة المستخدمة",
              "formulaNote": "شرح رموز القانون أو شروط القاعدة",
              "keyTerms": ["مصطلح 1", "مصطلح 2", "مصطلح 3"],
              "finalResult": "النتيجة النهائية القاطعة مع الوحدة",
              "commonMistake": "الغلطة الشائعة التي يقع فيها الطلاب وكيف تتجنبها",
              "sceneType": "ELECTRIC_CIRCUIT | SHADED_CIRCLES_RECT | RIGHT_TRIANGLE_PYTHAGORAS | CIRCLE_PROPERTIES | COORDINATE_GRAPH | PHYSICS_FORCE_MOTION | OPTICS_LENS",
              "finalSummaryText": "النتيجة النهائية الدقيقة",
              "agentSummaryText": "خلاصة مركزة للدرس",
              "chalkboardSteps": [
                {"stepNumber":1,"title":"عنوان الخطوة 1","explanation":"شرح دقيق للخطوة","equationOrHighlight":"معادلة أو إبراز"}
              ],
              "steps": [
                {"arabicTitle":"1. شرح الخطوة الأولى بوضوح","ltrFormula":"اختياري للمعادلة","speechLine":"الشرح المنطوق","isFinalResult":false}
              ],
              "animatedScenes": [
                {"layout":"INTRO_HERO","headerTitle":"عنوان الدرس","subtitle":"فكرة السؤال","primaryIcon":"LIGHTBULB","speechLine":"مقدمة","accentHex":"#2563EB"},
                {"layout":"CONCEPT_DEFINITION","headerTitle":"القاعدة المستخدمة","conceptBoxText":"القانون","highlightBody":"شرح القاعدة","primaryIcon":"FORMULA","speechLine":"شرح القاعدة","accentHex":"#4F46E5"},
                {"layout":"KEY_FACT_CALLOUT","headerTitle":"النتيجة النهائية","keyFactValue":"الناتج","keyFactCaption":"التحقق","primaryIcon":"CHECK","speechLine":"النتيجة","accentHex":"#059669"},
                {"layout":"SUMMARY_CHECKLIST","headerTitle":"الخلاصة والغلطة الشائعة","summaryBullets":["نقطة 1","نقطة 2"],"speechLine":"الخلاصة","accentHex":"#0D9488"}
              ],
              "excalidrawElements": [
                {"type":"NODE","x1":0.50,"y1":0.20,"radius":0.16,"colorHex":"#1A6FE3","label":"الفكرة الرئيسية"}
              ],
              "mindMap": {
                "centerTitle": "عنوان الموضوع",
                "branches": [
                  {"title":"القاعدة","items":["نقطة 1","نقطة 2"]},
                  {"title":"التطبيق","items":["نقطة 1","نقطة 2"]}
                ]
              },
              "studyTable": {
                "title": "خطة مراجعة الدرس",
                "columns": ["الوقت", "المهمة", "المدة"],
                "rows": [{"time":"16:00 - 16:45","task":"مراجعة القاعدة وحل 3 تدريبات","duration":"45 دقيقة","dayOfWeek":1,"start":"16:00","end":"16:45"}]
              }
            }
        """.trimIndent()
    }

    private fun buildWhiteboardUserPrompt(
        prompt: String,
        pdfDoc: OpenMaicPdfDocument?,
        preferMindMap: Boolean
    ): String = buildString {
        append("سؤال الطالب / المطلوب شرحه على السبورة خطوة بخطوة: ").append(prompt)
        if (preferMindMap) {
            append("\nركز أيضًا على إنتاج خريطة ذهنية غنية ومنظمة.")
        }
        if (pdfDoc != null) {
            append("\nالمصدر PDF: ").append(pdfDoc.displayName)
                .append(" — صفحة ").append(pdfDoc.currentPageIndex + 1)
                .append(" من ").append(pdfDoc.pageCount)
            if (pdfDoc.extractedPageText.isNotBlank()) {
                append("\n\nنص الصفحة المستخرج:\n").append(pdfDoc.extractedPageText.take(3000))
            }
        }
    }

    companion object {
        fun parseExcalidrawElements(arr: JSONArray?): List<ExcalidrawElementData> {
            if (arr == null) return emptyList()
            val list = mutableListOf<ExcalidrawElementData>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val type = ExcalidrawElementType.fromName(obj.optString("type"))
                val color = parseHexColor(obj.optString("colorHex"))
                list += ExcalidrawElementData(
                    type = type,
                    x1 = obj.optDouble("x1", 0.15).toFloat().coerceIn(0.02f, 0.98f),
                    y1 = obj.optDouble("y1", 0.5).toFloat().coerceIn(0.02f, 0.98f),
                    x2 = obj.optDouble("x2", 0.85).toFloat().coerceIn(0.02f, 0.98f),
                    y2 = obj.optDouble("y2", 0.5).toFloat().coerceIn(0.02f, 0.98f),
                    x3 = obj.optDouble("x3", 0.5).toFloat().coerceIn(0.02f, 0.98f),
                    y3 = obj.optDouble("y3", 0.2).toFloat().coerceIn(0.02f, 0.98f),
                    radius = obj.optDouble("radius", 0.14).toFloat().coerceIn(0.03f, 0.45f),
                    colorHex = color,
                    label = obj.optString("label").trim(),
                    strokeWidthDp = obj.optDouble("strokeWidthDp", 2.4).toFloat().coerceIn(1.2f, 5f)
                )
            }
            return list
        }

        fun parseStructuredTable(obj: JSONObject?, fallbackTitle: String): StructuredTableData? {
            if (obj == null) return null
            val title = obj.optString("title").ifBlank { fallbackTitle }
            val headersArr = obj.optJSONArray("headers") ?: obj.optJSONArray("columns") ?: return null
            val headers = buildList {
                for (i in 0 until headersArr.length()) {
                    val h = headersArr.optString(i).trim()
                    if (h.isNotBlank()) add(h)
                }
            }
            if (headers.isEmpty()) return null
            val rowsArr = obj.optJSONArray("rows") ?: return null
            val rows = mutableListOf<List<String>>()
            for (i in 0 until rowsArr.length()) {
                val rArr = rowsArr.optJSONArray(i) ?: continue
                val cells = buildList {
                    for (j in 0 until headers.size) {
                        add(rArr.optString(j).trim().ifBlank { "—" })
                    }
                }
                if (cells.any { it != "—" }) rows += cells
            }
            return if (rows.isEmpty()) null else StructuredTableData(title = title, headers = headers, rows = rows)
        }

        private fun parseHexColor(raw: String): Long {
            val clean = raw.trim().removePrefix("#").removePrefix("0x").removePrefix("0X")
            val parsed = clean.toLongOrNull(16) ?: return 0xFF1E1B18L
            return if (clean.length <= 6) (0xFF000000L or parsed) else parsed
        }
    }
}
