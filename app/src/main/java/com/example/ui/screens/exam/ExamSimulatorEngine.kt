package com.example.ui.screens.exam

import android.util.Base64
import android.util.Log
import com.example.domain.ai.FahimConfig
import com.example.domain.ai.FahimGeminiClient
import com.example.domain.ai.FirebaseAiLogicClient
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.google.firebase.ai.type.GenerativeBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

/**
 * محرك إنشاء أوراق الامتحانات الحقيقية لـ «متعلم»:
 * - يستخدم نفس مسار فهيم: Firebase AI Logic SDK (`Firebase.ai`) + App Check مع:
 *   1) النموذج الأساسي: `gemini-4-hydrogen` (`ThinkingLevel.LOW`، مهلة 25 ثانية، بث `generateContentStream()`).
 *   2) التبديل التلقائي عند الأعطال المؤقتة فقط (Timeout / 429 / 503 / 504): `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`، مهلة 35 ثانية).
 *   3) مسار احتياطي ثانوي فقط إذا تعذّر Firebase AI Logic وتوفّر `GEMINI_API_KEY` في Secrets عبر `FahimGeminiClient`.
 * - يلتزم بمخطط JSON صارم (`Schema.obj`) لإنتاج ورقة امتحان حقيقية مقسّمة بالنوع مع نموذج إجابة ومخطط درجات (Mark Scheme).
 * - ممنوع أي ردود وهمية أو امتحانات جاهزة عند الفشل؛ يرفع الخطأ الحقيقي مترجمًا بوضوح بالعربية.
 */
class ExamSimulatorEngine {

    companion object {
        private const val TAG = "ExamSimulatorEngine"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private const val MAX_OUTPUT_TOKENS = 8192

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )
    }

    private val examPaperSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "examTitle" to Schema.string("عنوان ورقة الامتحان الرسمي بالعربية"),
                "durationMinutes" to Schema.integer("الزمن المسموح للامتحان بالدقائق (مثلًا 25 أو 45 أو 60)"),
                "generalInstructions" to Schema.string("تعليمات عامة قصيرة في أعلى ورقة الامتحان"),
                "sections" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "type" to Schema.enumeration(
                                values = listOf("MCQ", "TRUE_FALSE", "SHORT_ANSWER", "ESSAY_PROBLEM"),
                                description = "نوع أسئلة القسم"
                            ),
                            "sectionTitle" to Schema.string("عنوان القسم مثل: السؤال الأول: اختر الإجابة الصحيحة"),
                            "instructions" to Schema.string("تعليمة مختصرة لهذا القسم"),
                            "questions" to Schema.array(
                                items = Schema.obj(
                                    properties = mapOf(
                                        "questionText" to Schema.string("نص السؤال بدقة علمية ولغوية كاملة"),
                                        "marks" to Schema.integer("درجة السؤال (عدد صحيح موجب)"),
                                        "options" to Schema.array(
                                            items = Schema.string("اختيار واحد"),
                                            description = "4 اختيارات بالضبط عند نوع MCQ، ومصفوفة فارغة في باقي الأنواع"
                                        ),
                                        "correctOptionIndex" to Schema.integer(
                                            description = "فهرس الإجابة الصحيحة من 0 إلى 3 لأسئلة MCQ فقط",
                                            nullable = true
                                        ),
                                        "correctBoolean" to Schema.boolean(
                                            description = "true للصح و false للخطأ لأسئلة TRUE_FALSE فقط",
                                            nullable = true
                                        ),
                                        "modelAnswer" to Schema.string("الإجابة النموذجية الكاملة والدقيقة (مع التصويب عند صح وخطأ، والحل خطوة بخطوة عند المسائل)"),
                                        "markScheme" to Schema.array(
                                            items = Schema.obj(
                                                properties = mapOf(
                                                    "criterion" to Schema.string("معيار منح الدرجة في نموذج التصحيح"),
                                                    "marks" to Schema.integer("الدرجة المخصصة لهذا المعيار")
                                                )
                                            ),
                                            description = "توزيع الدرجات التفصيلي للسؤال بحيث يساوي مجموعها درجة السؤال"
                                        ),
                                        "sourceReference" to Schema.string("رقم الصفحة أو الفكرة المستند إليها من ملف PDF أو المنهج")
                                    ),
                                    optionalProperties = listOf("options", "correctOptionIndex", "correctBoolean", "sourceReference")
                                )
                            )
                        ),
                        optionalProperties = listOf("instructions")
                    )
                )
            )
        )
    }

    private fun buildModel(
        modelName: String,
        systemInstruction: String,
        temperature: Float
    ): GenerativeModel {
        val thinkingLevel = if (modelName == FirebaseAiLogicClient.FALLBACK_MODEL) {
            ThinkingLevel.MINIMAL
        } else {
            ThinkingLevel.LOW
        }
        return Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                this.temperature = temperature
                this.maxOutputTokens = MAX_OUTPUT_TOKENS
                this.responseMimeType = "application/json"
                this.responseSchema = examPaperSchema
                this.thinkingConfig = thinkingConfig {
                    this.thinkingLevel = thinkingLevel
                }
            },
            systemInstruction = content { text(systemInstruction) }
        )
    }

    private fun isTransientFailure(e: Throwable): Boolean {
        if (e is TimeoutCancellationException || e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    suspend fun generateExamPaper(
        sourceMode: ExamSourceMode,
        stage: ExamEducationStage,
        gradeLabel: String,
        subject: String,
        topicsInput: String,
        pdfAttachment: ExamPdfAttachment?,
        selectedQuestionTypes: List<ExamQuestionType>,
        paperLength: ExamPaperLength
    ): Result<GeneratedExamPaper> = withContext(Dispatchers.IO) {
        val cleanSubject = subject.trim()
        val cleanTopics = topicsInput.trim()
        val activeTypes = selectedQuestionTypes.ifEmpty { ExamQuestionType.entries.toList() }

        if (cleanSubject.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("يرجى اختيار المادة الدراسية أولًا."))
        }
        if (sourceMode == ExamSourceMode.PDF_SOURCE && pdfAttachment == null) {
            return@withContext Result.failure(IllegalArgumentException("يرجى رفع ملف PDF أولًا لبناء الامتحان منه."))
        }
        if (sourceMode == ExamSourceMode.TOPICS_INPUT && cleanTopics.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("يرجى كتابة المواضيع أو الدروس التي تريد الامتحان فيها."))
        }

        val systemInstruction = buildSystemInstruction(sourceMode, stage)
        val promptText = buildUserPrompt(
            sourceMode = sourceMode,
            stage = stage,
            gradeLabel = gradeLabel,
            subject = cleanSubject,
            topicsInput = cleanTopics,
            pdfAttachment = pdfAttachment,
            selectedQuestionTypes = activeTypes,
            paperLength = paperLength
        )
        val temperature = if (sourceMode == ExamSourceMode.PDF_SOURCE) 0.15f else 0.22f

        val inputContent: Content = content {
            if (sourceMode == ExamSourceMode.PDF_SOURCE && pdfAttachment != null) {
                when (pdfAttachment.extractionMode) {
                    PdfExtractionMode.ON_DEVICE_TEXT -> Unit
                    PdfExtractionMode.INLINE_PDF_MULTIMODAL -> {
                        pdfAttachment.inlinePdfBytes?.let { bytes ->
                            inlineData(bytes, "application/pdf")
                        }
                    }
                    PdfExtractionMode.RENDERED_PAGE_IMAGES -> {
                        pdfAttachment.renderedPageBitmaps.take(6).forEach { bmp ->
                            image(bmp)
                        }
                    }
                }
            }
            text(promptText)
        }

        var rawJson: String? = null
        var modelUsed = FirebaseAiLogicClient.PRIMARY_MODEL
        var primaryFailure: Throwable? = null

        // 1) Primary path: Firebase AI Logic (gemini-4-hydrogen -> transient failover to gemini-3.5-flash-lite)
        if (FirebaseAiLogicClient.isAvailable()) {
            val firebaseAttempt = runFirebaseStreamingWithFailover(
                systemInstruction = systemInstruction,
                inputContent = inputContent,
                temperature = temperature
            )
            firebaseAttempt.onSuccess { (json, model) ->
                rawJson = json
                modelUsed = model
            }.onFailure { err ->
                primaryFailure = err
                Log.w(TAG, "Firebase AI Logic exam generation failed: ${err.message}")
            }
        } else {
            primaryFailure = IllegalStateException("لم يتم تهيئة محرك الذكاء الاصطناعي على هذا الجهاز.")
        }

        // 2) Secondary fallback ONLY if Firebase AI Logic failed AND a real GEMINI_API_KEY is configured in Secrets
        if (rawJson.isNullOrBlank()) {
            val configuredKey = FahimConfig.resolveGeminiApiKey()
            val hasDirectKey = configuredKey.isNotBlank() && configuredKey != "MY_GEMINI_API_KEY"
            if (hasDirectKey) {
                val inlineBase64 = if (sourceMode == ExamSourceMode.PDF_SOURCE &&
                    pdfAttachment?.extractionMode == PdfExtractionMode.INLINE_PDF_MULTIMODAL &&
                    pdfAttachment.inlinePdfBytes != null
                ) {
                    Base64.encodeToString(pdfAttachment.inlinePdfBytes, Base64.NO_WRAP)
                } else {
                    null
                }
                val directResult = FahimGeminiClient().generateContent(
                    prompt = promptText,
                    apiKey = configuredKey,
                    systemInstruction = systemInstruction,
                    preferredModel = FirebaseAiLogicClient.PRIMARY_MODEL,
                    imageBytesBase64 = inlineBase64,
                    imageMimeType = "application/pdf",
                    temperature = temperature.toDouble(),
                    responseMimeType = "application/json"
                )
                directResult.onSuccess { text ->
                    rawJson = text
                    modelUsed = "${FirebaseAiLogicClient.PRIMARY_MODEL} (API)"
                }.onFailure { directErr ->
                    primaryFailure = directErr
                }
            }
        }

        val jsonText = rawJson?.trim().orEmpty()
        if (jsonText.isBlank()) {
            val friendly = FirebaseAiLogicClient.formatArabicError(primaryFailure)
            return@withContext Result.failure(IllegalStateException(friendly))
        }

        try {
            val paper = parseExamPaperJson(
                rawJson = jsonText,
                subject = cleanSubject,
                stage = stage,
                gradeLabel = gradeLabel.ifBlank { stage.fullNameAr },
                sourceMode = sourceMode,
                sourceLabel = if (sourceMode == ExamSourceMode.PDF_SOURCE) {
                    pdfAttachment?.fileName.orEmpty()
                } else {
                    cleanTopics
                },
                fallbackDurationMinutes = paperLength.durationHintMinutes,
                modelUsed = modelUsed
            )

            if (paper.sections.isEmpty() || paper.totalQuestions == 0) {
                return@withContext Result.failure(
                    IllegalStateException("لم يتمكن النموذج من استخراج أسئلة صالحة من المادة المقدمة. تأكد من وضوح النص أو المواضيع وأعد المحاولة.")
                )
            }
            Result.success(paper)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse exam JSON", e)
            Result.failure(
                IllegalStateException("وصلت استجابة غير مكتملة من النموذج وتعذر تنسيق ورقة الامتحان. أعد المحاولة الآن.")
            )
        }
    }

    private suspend fun runFirebaseStreamingWithFailover(
        systemInstruction: String,
        inputContent: Content,
        temperature: Float
    ): Result<Pair<String, String>> {
        suspend fun streamFrom(modelName: String, timeoutMs: Long): String {
            val model = buildModel(modelName, systemInstruction, temperature)
            return withTimeout(timeoutMs) {
                val buffer = StringBuilder()
                model.generateContentStream(inputContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) buffer.append(delta)
                }
                buffer.toString().trim()
            }
        }

        try {
            val primaryText = streamFrom(FirebaseAiLogicClient.PRIMARY_MODEL, PRIMARY_TIMEOUT_MS)
            if (primaryText.isNotBlank()) {
                return Result.success(primaryText to FirebaseAiLogicClient.PRIMARY_MODEL)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to ${FirebaseAiLogicClient.FALLBACK_MODEL}", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) {
                return Result.failure(e)
            }
            Log.w(TAG, "Primary model transient error (${e.message}); failing over to ${FirebaseAiLogicClient.FALLBACK_MODEL}")
        }

        return try {
            val fallbackText = streamFrom(FirebaseAiLogicClient.FALLBACK_MODEL, FALLBACK_TIMEOUT_MS)
            if (fallbackText.isNotBlank()) {
                Result.success(fallbackText to FirebaseAiLogicClient.FALLBACK_MODEL)
            } else {
                Result.failure(IllegalStateException("أعاد النموذج الاحتياطي استجابة فارغة."))
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildSystemInstruction(
        sourceMode: ExamSourceMode,
        stage: ExamEducationStage
    ): String = buildString {
        appendLine("أنت معلم خبير ومصحّح امتحانات رسمية عربي. مهمتك إعداد ورقة امتحان حقيقية منظّمة بدقة علمية 100% مع نموذج إجابة ومخطط توزيع درجات (Mark Scheme) كامل.")
        appendLine("قواعد الدقة الإلزامية:")
        appendLine("1) الدقة العلمية أهم من الكمية: تحقّق من كل سؤال وكل رقم وكل إجابة نموذجية قبل إخراجها. ممنوع أي معلومة مخترعة أو خيار غامض أو إجابتين صحيحتين في الاختيار من متعدد.")
        appendLine("2) ${stage.pedagogyGuidanceAr}")
        if (sourceMode == ExamSourceMode.PDF_SOURCE) {
            appendLine("3) قاعدة الأمانة المطلقة للمادة المصدرية (PDF): ابنِ جميع الأسئلة والإجابات حصريًا من محتوى ملف الـ PDF المرفق فقط. ممنوع منعًا باتًا إضافة أي معلومة أو قانون أو حقيقة أو مثال من خارج الملف المرفق. إذا كان الملف قصيرًا، قلّل عدد الأسئلة لتبقى كلها من داخل النص بنسبة 100%، واذكر في sourceReference رقم الصفحة أو الفقرة من الملف.")
        } else {
            appendLine("3) التزم التزامًا تامًا بالمادة والمواضيع المحددة وبالمنهج المناسب للمرحلة والصف الدراسي.")
        }
        appendLine("4) قسّم ورقة الامتحان إلى أقسام واضحة حسب نوع السؤال، مع تحديد درجة منطقية لكل سؤال (مثلًا: 1 أو 2 لأسئلة الاختيار والصح والخطأ، 2 أو 3 للإجابة القصيرة، 3 إلى 5 للمقالي والمسائل)، واجعل مجموع درجات معايير markScheme لكل سؤال يساوي بالضبط درجة السؤال marks.")
        appendLine("5) في أسئلة MCQ: اكتب 4 اختيارات متميزة بالضبط دون ترقيم يدوي داخل الاختيار، وحدّد correctOptionIndex من 0 إلى 3 بدقة تامة.")
        appendLine("6) في أسئلة TRUE_FALSE: اضبط correctBoolean بدقة، واذكر التصويب الواضح في modelAnswer إذا كانت العبارة خطأ.")
        appendLine("7) أعد النتيجة كـ JSON خام مطابق تمامًا للـ Schema المطلوب فقط.")
    }

    private fun buildUserPrompt(
        sourceMode: ExamSourceMode,
        stage: ExamEducationStage,
        gradeLabel: String,
        subject: String,
        topicsInput: String,
        pdfAttachment: ExamPdfAttachment?,
        selectedQuestionTypes: List<ExamQuestionType>,
        paperLength: ExamPaperLength
    ): String = buildString {
        appendLine("صمّم ورقة امتحان رسمية كاملة بالبيانات التالية:")
        appendLine("- المرحلة الدراسية: ${stage.fullNameAr}")
        appendLine("- الصف: ${gradeLabel.ifBlank { stage.fullNameAr }}")
        appendLine("- المادة: $subject")
        appendLine("- حجم الورقة والزمن المقترح: ${paperLength.promptGuidanceAr} (الزمن المقترح: ${paperLength.durationHintMinutes} دقيقة)")
        appendLine("- أقسام الأسئلة المطلوبة بالترتيب: ${selectedQuestionTypes.joinToString("، ") { "${it.labelAr} (${it.schemaCode})" }}")
        appendLine()

        if (sourceMode == ExamSourceMode.PDF_SOURCE && pdfAttachment != null) {
            appendLine("المصدر الحصري للامتحان: ملف PDF باسم «${pdfAttachment.fileName}» (${pdfAttachment.pageCount} صفحة).")
            appendLine("تنبيه صارم: لا تخرج عن محتوى هذا الملف أبدًا في أي سؤال أو إجابة.")
            if (pdfAttachment.extractionMode == PdfExtractionMode.ON_DEVICE_TEXT) {
                appendLine()
                appendLine("=== بداية نص المادة المصدرية المستخرج من ملف الـ PDF ===")
                appendLine(pdfAttachment.extractedText)
                appendLine("=== نهاية نص المادة المصدرية ===")
            } else {
                appendLine("الملف المرفق مصوّر ومضمّن مع هذا الطلب مباشرة؛ اقرأه بدقة وضع الأسئلة حصريًا من محتواه المقروء.")
            }
        } else {
            appendLine("المواضيع / الدروس المطلوب الامتحان فيها:")
            appendLine(topicsInput)
        }
    }

    private fun parseExamPaperJson(
        rawJson: String,
        subject: String,
        stage: ExamEducationStage,
        gradeLabel: String,
        sourceMode: ExamSourceMode,
        sourceLabel: String,
        fallbackDurationMinutes: Int,
        modelUsed: String
    ): GeneratedExamPaper {
        val cleaned = rawJson
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val jsonStart = cleaned.indexOf('{')
        val jsonEnd = cleaned.lastIndexOf('}')
        val payload = if (jsonStart >= 0 && jsonEnd > jsonStart) {
            cleaned.substring(jsonStart, jsonEnd + 1)
        } else {
            cleaned
        }

        val root = JSONObject(payload)
        val examTitle = root.optString("examTitle").trim()
            .ifBlank { "امتحان مادة $subject — $gradeLabel" }
        val durationMinutes = root.optInt("durationMinutes", fallbackDurationMinutes)
            .coerceIn(10, 180)
        val generalInstructions = root.optString("generalInstructions").trim()
            .ifBlank { "أجب عن جميع الأسئلة الآتية بدقة ووضوح، والتزم بالزمن المحدد." }

        val sectionsArr = root.optJSONArray("sections")
        val sections = mutableListOf<ExamPaperSection>()
        val ordinalArabic = listOf("الأول", "الثاني", "الثالث", "الرابع", "الخامس", "السادس")

        if (sectionsArr != null) {
            for (sIdx in 0 until sectionsArr.length()) {
                val sObj = sectionsArr.optJSONObject(sIdx) ?: continue
                val type = ExamQuestionType.fromCode(sObj.optString("type"))
                val qArr = sObj.optJSONArray("questions") ?: continue
                val parsedQuestions = mutableListOf<ExamQuestionItem>()

                for (qIdx in 0 until qArr.length()) {
                    val qObj = qArr.optJSONObject(qIdx) ?: continue
                    val qText = qObj.optString("questionText").trim()
                    if (qText.isBlank()) continue

                    val marks = qObj.optInt("marks", defaultMarksFor(type)).coerceIn(1, 20)
                    val options = mutableListOf<String>()
                    val optArr = qObj.optJSONArray("options")
                    if (optArr != null) {
                        for (oIdx in 0 until optArr.length()) {
                            val opt = optArr.optString(oIdx).trim()
                            if (opt.isNotBlank()) options.add(opt)
                        }
                    }

                    // Enforce valid MCQ options
                    if (type == ExamQuestionType.MCQ && options.size < 2) continue

                    val correctOptIdx = if (type == ExamQuestionType.MCQ) {
                        qObj.optInt("correctOptionIndex", 0).coerceIn(0, options.lastIndex)
                    } else null

                    val correctBool = if (type == ExamQuestionType.TRUE_FALSE) {
                        if (qObj.has("correctBoolean") && !qObj.isNull("correctBoolean")) {
                            qObj.optBoolean("correctBoolean", true)
                        } else {
                            val ansStr = qObj.optString("modelAnswer")
                            !("خطأ" in ansStr || "غلط" in ansStr || "false" in ansStr.lowercase())
                        }
                    } else null

                    val modelAnswer = qObj.optString("modelAnswer").trim().ifBlank {
                        when (type) {
                            ExamQuestionType.MCQ -> options.getOrNull(correctOptIdx ?: 0).orEmpty()
                            ExamQuestionType.TRUE_FALSE -> if (correctBool == true) "العبارة صحيحة (✓)" else "العبارة خطأ (✗)"
                            else -> "راجع معايير التصحيح أدناه."
                        }
                    }

                    val markScheme = mutableListOf<MarkSchemeCriterion>()
                    val msArr = qObj.optJSONArray("markScheme")
                    if (msArr != null) {
                        for (mIdx in 0 until msArr.length()) {
                            val mObj = msArr.optJSONObject(mIdx) ?: continue
                            val crit = mObj.optString("criterion").trim()
                            val mVal = mObj.optInt("marks", 1).coerceAtLeast(1)
                            if (crit.isNotBlank()) {
                                markScheme.add(MarkSchemeCriterion(crit, mVal))
                            }
                        }
                    }
                    if (markScheme.isEmpty()) {
                        markScheme.add(MarkSchemeCriterion("الإجابة الصحيحة الكاملة", marks))
                    }

                    // Keep question marks mathematically aligned if mark scheme criteria are granular
                    val reconciledMarks = if (markScheme.size > 1 && markScheme.sumOf { it.marks } != marks) {
                        markScheme.sumOf { it.marks }
                    } else {
                        marks
                    }

                    val qNumber = parsedQuestions.size + 1
                    parsedQuestions.add(
                        ExamQuestionItem(
                            id = "s${sections.size + 1}_q$qNumber",
                            numberInSection = qNumber,
                            type = type,
                            questionText = qText,
                            marks = reconciledMarks,
                            options = if (type == ExamQuestionType.MCQ) options else emptyList(),
                            correctOptionIndex = correctOptIdx,
                            correctBoolean = correctBool,
                            modelAnswer = modelAnswer,
                            markScheme = markScheme,
                            sourceReference = qObj.optString("sourceReference").trim()
                        )
                    )
                }

                if (parsedQuestions.isNotEmpty()) {
                    val secNum = sections.size + 1
                    val ordinal = ordinalArabic.getOrElse(secNum - 1) { "$secNum" }
                    val title = sObj.optString("sectionTitle").trim()
                        .ifBlank { "السؤال $ordinal: ${type.defaultSectionHeaderAr}" }
                    val instructions = sObj.optString("instructions").trim()
                    sections.add(
                        ExamPaperSection(
                            sectionNumber = secNum,
                            type = type,
                            sectionTitle = title,
                            instructions = instructions,
                            questions = parsedQuestions
                        )
                    )
                }
            }
        }

        return GeneratedExamPaper(
            examTitle = examTitle,
            subject = subject,
            stage = stage,
            gradeLabel = gradeLabel,
            durationMinutes = durationMinutes,
            generalInstructions = generalInstructions,
            sourceMode = sourceMode,
            sourceLabel = sourceLabel,
            sections = sections,
            modelUsed = modelUsed
        )
    }

    private fun defaultMarksFor(type: ExamQuestionType): Int = when (type) {
        ExamQuestionType.MCQ -> 1
        ExamQuestionType.TRUE_FALSE -> 1
        ExamQuestionType.SHORT_ANSWER -> 2
        ExamQuestionType.ESSAY_PROBLEM -> 4
    }
}
