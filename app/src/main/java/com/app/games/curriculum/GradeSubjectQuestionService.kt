package com.app.games.curriculum

import android.content.Context
import android.util.Log
import com.app.games.HighSchoolCurriculumBank
import com.app.games.HighSchoolGrade
import com.app.games.HighSchoolSubject
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.UUID

/**
 * توليد أسئلة لأي (صف × مادة) — مش بس الصفوف اللي عندها محتوى مكتوب.
 *
 * الفكرة: البنك المكتوب بيغطي صفوف قليلة، وده اللي كان بيخلي ١٠ صفوف من ١٢
 * تشوف «مفيش محتوى». الخدمة دي بتولّد كيس جديد لكل جولة من (الصف + المادة +
 * الموضوع)، وبتخزّن الأسئلة على الجهاز مع منع التكرار:
 *  - بصمة (hash) لنص السؤال: السؤال اللي اتولّد قبل كده ما يرجعش تاني لنفس الصف+المادة.
 *  - آخر ٢٠٠ سؤال متسجلين لكل صف+مادة، وبيتبعتوا للموديل كـ«متكررش دول».
 * والبنك يبقى بديل معلن بس، ومصدر الأسئلة بيترجع مع الكيس عشان يظهر للاعب.
 */
class GradeSubjectQuestionService(
    context: Context,
    private val llm: LlmClient = FirebaseLlmClient
) {

    enum class Source { GENERATED, CACHED, BANK, EMPTY }

    data class Deck(
        val items: List<PackItem>,
        val source: Source,
        val message: String = ""
    ) {
        val isPlayable: Boolean get() = items.size >= 3
    }

    private val prefs = context.applicationContext
        .getSharedPreferences("grade_subject_questions", Context.MODE_PRIVATE)
    private val moshi: Moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val adapter = moshi.adapter(GeneratedPackDto::class.java)

    private fun key(grade: HighSchoolGrade, subject: HighSchoolSubject) = "${grade.name}_${subject.name}"

    /** بصمات الأسئلة اللي اتولّدت قبل كده لنفس الصف+المادة. */
    private fun seenPrompts(grade: HighSchoolGrade, subject: HighSchoolSubject): MutableList<String> {
        val raw = prefs.getString("${key(grade, subject)}_seen", null) ?: return mutableListOf()
        return raw.split("\u0001").filter { it.isNotBlank() }.toMutableList()
    }

    private fun saveSeen(grade: HighSchoolGrade, subject: HighSchoolSubject, prompts: List<String>) {
        val merged = (seenPrompts(grade, subject) + prompts)
            .distinct()
            .takeLast(MAX_SEEN_PROMPTS)
        prefs.edit().putString("${key(grade, subject)}_seen", merged.joinToString("\u0001")).apply()
    }

    private fun cacheDeck(grade: HighSchoolGrade, subject: HighSchoolSubject): List<PackItem> {
        val raw = prefs.getString("${key(grade, subject)}_deck", null) ?: return emptyList()
        return runCatching {
            adapter.fromJson(raw)?.questions.orEmpty().mapIndexed { index, dto ->
                PackItem(
                    id = "${key(grade, subject)}-$index",
                    prompt = dto.prompt.trim(),
                    options = dto.options.map { it.trim() },
                    correctIndex = dto.correctIndex,
                    explanation = dto.explanation.trim(),
                    skill = dto.skill.ifBlank { "recall" },
                    difficulty = dto.difficulty.ifBlank { "recall" },
                    sourceRef = dto.sourceRef.trim(),
                    boss = dto.isBoss,
                    createdAt = 0L
                )
            }
        }.getOrElse { emptyList() }
    }

    private fun saveDeck(grade: HighSchoolGrade, subject: HighSchoolSubject, items: List<PackItem>) {
        val dto = GeneratedPackDto(
            questions = items.map {
                GeneratedQuestionDto(
                    prompt = it.prompt,
                    options = it.options,
                    correctIndex = it.correctIndex,
                    explanation = it.explanation,
                    skill = it.skill,
                    difficulty = it.difficulty,
                    sourceRef = it.sourceRef,
                    isBoss = it.boss
                )
            }
        )
        prefs.edit().putString("${key(grade, subject)}_deck", adapter.toJson(dto)).apply()
    }

    /**
     * كيس للجولة: بيجرّب التوليد الأول (مصدر أساسي)، ولو فشل بيرجع الكيس المخزّن،
     * ولو مفيش، بيرجع أسئلة البنك (لو موجودة) برسالة صريحة إنها من البنك.
     */
    suspend fun deckFor(
        grade: HighSchoolGrade,
        subject: HighSchoolSubject,
        topic: String,
        count: Int = 12,
        allowGeneration: Boolean = true
    ): Deck {
        val seen = seenPrompts(grade, subject)
        if (allowGeneration) {
            val generated = generate(grade, subject, topic, count, seen)
            if (generated.size >= 3) {
                saveSeen(grade, subject, generated.map { it.prompt })
                saveDeck(grade, subject, generated)
                return Deck(generated, Source.GENERATED)
            }
        }
        val cached = cacheDeck(grade, subject).filter { it.prompt !in seen }
        if (cached.size >= 3) {
            return Deck(cached.take(count), Source.CACHED, "الأسئلة دي من كيس محفوظ لنفس الصف والمادة.")
        }
        val bank = HighSchoolCurriculumBank.getOfflineQuestions(grade, subject, topic)
        if (bank.size >= 3) {
            val items = bank.map { q ->
                PackItem(
                    id = q.id,
                    prompt = q.prompt,
                    options = q.options,
                    correctIndex = q.correctIndex,
                    explanation = q.explanation,
                    skill = "recall",
                    difficulty = "recall",
                    sourceRef = "",
                    boss = q.isBossQuestion,
                    createdAt = 0L
                )
            }
            return Deck(
                items.take(count),
                Source.BANK,
                "الأسئلة دي من البنك الجاهز — التوليد بالذكاء الاصطناعي مش متاح دلوقتي."
            )
        }
        return Deck(
            emptyList(),
            Source.EMPTY,
            "مفيش أسئلة متاحة للصف ده في المادة دي دلوقتي، والتوليد فشل. جرّب تاني بعد شوية."
        )
    }

    private suspend fun generate(
        grade: HighSchoolGrade,
        subject: HighSchoolSubject,
        topic: String,
        count: Int,
        seen: List<String>
    ): List<PackItem> {
        val avoid = seen.takeLast(40).joinToString("\n") { "- $it" }
        val prompt = buildString {
            appendLine("ولّد $count سؤال اختيار من متعدد لمنهج مصر، الصف: ${grade.titleAr}، المادة: ${subject.titleAr}.")
            if (topic.isNotBlank()) appendLine("الموضوع/الوحدة: $topic.")
            appendLine("القواعد: كل سؤال ٣ اختيارات بالضبط، واحد بس صح، لغة عربية فصحى بسيطة مناسبة للصف، مفيش أسئلة مكررة، ومفيش سؤال عن حاجة برة المنهج.")
            if (avoid.isNotBlank()) {
                appendLine("متكررش أي سؤال من دول:")
                appendLine(avoid)
            }
            appendLine("ارجع JSON بالشكل: {\"questions\":[{\"prompt\":\"...\",\"options\":[\"أ\",\"ب\",\"ج\"],\"correctIndex\":0,\"explanation\":\"...\",\"skill\":\"recall\",\"difficulty\":\"recall\"}]}")
        }
        val raw = runCatching {
            llm.complete(
                prompt,
                "أنت مولّد أسئلة مدرسية مصرية دقيق. ترجع JSON صالح فقط بدون أي شرح خارجي.",
                0.7f
            )
        }.getOrElse { return emptyList() }
        val body = raw.getOrElse {
            Log.w(TAG, "generation failed: ${it.message}")
            return emptyList()
        }
        val parsed = runCatching {
            val cleaned = QuestionPackGenerator.extractJson(body) ?: return@runCatching emptyList()
            adapter.fromJson(cleaned)?.questions.orEmpty()
        }.getOrElse { emptyList() }

        return parsed.mapNotNull { dto ->
            val prompt = dto.prompt.trim()
            val options = dto.options.map { it.trim() }.filter { it.isNotBlank() }
            if (prompt.isBlank() || options.size < 3) return@mapNotNull null
            if (options.distinct().size < 3) return@mapNotNull null
            if (prompt in seen) return@mapNotNull null
            val correct = dto.correctIndex.coerceIn(0, 2)
            PackItem(
                id = "gs-${grade.name}-${subject.name}-${UUID.randomUUID().toString().take(6)}",
                prompt = prompt,
                options = options.take(3),
                correctIndex = correct,
                explanation = dto.explanation.trim(),
                skill = dto.skill.ifBlank { "recall" },
                difficulty = dto.difficulty.ifBlank { "recall" },
                sourceRef = dto.sourceRef.trim(),
                boss = dto.isBoss,
                createdAt = System.currentTimeMillis()
            )
        }
    }

    companion object {
        private const val TAG = "GradeSubjectQuestions"
        private const val MAX_SEEN_PROMPTS = 200
    }
}
