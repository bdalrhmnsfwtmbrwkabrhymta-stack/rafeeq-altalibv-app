package com.app.games.curriculum

import com.app.games.HighSchoolCurriculumBank
import com.app.games.HighSchoolGrade
import com.app.games.HighSchoolSubject

import kotlinx.coroutines.withTimeoutOrNull

/**
 * تنسيق كامل: كيس مخزّن ← لو ناقص يولّد ← يتحقق ← فحص حتمي ← يخزّن ← يرجّع أسئلة المرحلة.
 * كل مسار فشل بيرجّع رسالة عربية واضحة وبديل (المخزون القديم أو وضع الاختبار العادي).
 */
class UnitQuestionService(
    private val repository: CurriculumRepository,
    private val store: QuestionPackStore,
    private val generator: QuestionPackGenerator = QuestionPackGenerator(),
    private val verifier: QuestionVerifier = QuestionVerifier()
) {

    enum class Source { CACHED, GENERATED, SHORT_CACHE, EMPTY, OFFLINE }

    data class DeckResult(
        val items: List<PackItem>,
        val source: Source,
        val message: String = "",
        val rejected: Map<String, List<String>> = emptyMap()
    ) {
        val isPlayable: Boolean get() = items.size >= 3
    }

    suspend fun deckFor(unit: UnitRef, kind: StageKind, allowGeneration: Boolean = true): DeckResult {
        val scope = repository.scope(unit.unitId)
        if (scope.textQuality == "garbled") {
            return DeckResult(
                items = emptyList(),
                source = Source.EMPTY,
                message = "نص الوحدة مش مقروء آليًا في النسخة الحالية. العب وضع الاختبار العادي أو جرّب وحدة تانية."
            )
        }
        if (scope.isEmpty()) {
            return DeckResult(
                items = emptyList(),
                source = Source.EMPTY,
                message = "محتوى الوحدة لسه بيتجهز. جرّب وحدة تانية أو استخدم وضع الاختبار العادي."
            )
        }
        val band = GradeBand.forGrade(unit.gradeId, unit.subjectId)
        val used = store.usedPrompts(unit.unitId)
        val need = kind.questionCount

        val cached = unused(store.load(unit.unitId, kind.index), used)
        if (cached.size >= need) {
            return DeckResult(cached.take(need), Source.CACHED)
        }
        if (!allowGeneration) {
            return DeckResult(
                cached.take(need),
                if (cached.size >= 3) Source.SHORT_CACHE else Source.EMPTY,
                if (cached.size >= 3) "الأسئلة المخزنة أقل من المطلوب. هنكملها أول ما النت يرجع." else "مفيش أسئلة مخزنة للوحدة دي على الجهاز."
            )
        }

        // سقف زمني للتوليد: لو النت بطيء أو مفيش مفتاح، بنكمّل بأسئلة نطاق الوحدة بدل ما الشاشة تفضل مستنية
        val rawResult: Result<List<PackItem>> = withTimeoutOrNull(GENERATION_TIMEOUT_MS) {
            generator.generate(
                unit = unit,
                scope = scope,
                kind = kind,
                band = band,
                count = need + 2,
                avoidPrompts = (used + cached.map { DeterministicQc.normalize(it.prompt) }).toList()
            )
        } ?: Result.failure<List<PackItem>>(
            IllegalStateException("توليد الأسئلة أخد أكتر من ${GENERATION_TIMEOUT_MS / 1000} ثانية")
        ).also {
            android.util.Log.w("GamesQuestions", "generation timeout after ${GENERATION_TIMEOUT_MS}ms — بنكمّل بأسئلة نطاق الوحدة")
        }
        val generated = rawResult.getOrElse { error ->
            // مفيش شبكة/مفتاح؟ نبني أسئلة حتمية من نطاق الوحدة نفسه عشان الطالب يلعب فورًا.
            val offline = OfflineScopeQuestions.build(scope, kind, need)
            if (offline.size >= 3) {
                store.append(unit.unitId, kind.index, offline)
                return DeckResult(
                    items = offline.take(need),
                    source = Source.OFFLINE,
                    message = "أسئلة من نطاق الوحدة (من غير AI)."
                )
            }
            return DeckResult(
                cached.take(need),
                if (cached.size >= 3) Source.SHORT_CACHE else Source.EMPTY,
                "تعذّر توليد أسئلة جديدة: ${error.message ?: "خطأ غير معروف"}"
            )
        }

        val verified = withTimeoutOrNull(VERIFY_TIMEOUT_MS) {
            verifier.verify(generated, scope, band)
        }?.getOrElse { emptyList() } ?: generated.also {
            android.util.Log.w("GamesQuestions", "verification timeout after ${VERIFY_TIMEOUT_MS}ms — بنكمّل بالأسئلة من غير تدقيق تاني")
        }
        val (accepted, rejected) = DeterministicQc.filterBatch(
            items = verified,
            band = band,
            scopeRefs = scope.refs(),
            seenPrompts = used,
            subjectId = unit.subjectId
        )
        if (accepted.isNotEmpty()) {
            store.append(unit.unitId, kind.index, accepted)
        }
        val merged = unused(store.load(unit.unitId, kind.index), used)
        val source = when {
            merged.size >= need && accepted.isNotEmpty() -> Source.GENERATED
            merged.size >= 3 -> Source.SHORT_CACHE
            else -> Source.EMPTY
        }
        return DeckResult(
            items = merged.take(need),
            source = source,
            message = when (source) {
                Source.GENERATED -> ""
                Source.SHORT_CACHE -> "الأسئلة اللي عدّت الفحص أقل من المطلوب، هنكملها في الجولة الجاية."
                else -> "الأسئلة اللي اتولّدت ما عدّتش الفحص. جرّب تاني أو العب وضع الاختبار العادي."
            },
            rejected = rejected
        )
    }

    /**
     * كيس أوفلاين مباشر — بيتنفّذ متزامن وبدون أي شبكة.
     * الترتيب: نطاق الوحدة ← نص الوحدة (لو كامل) ← بنك المادة لنفس الصف.
     * الهدف ٨–١٠ أسئلة فريدة، والتكرار آخر حل وبعد خلط.
     */
    fun offlineDeck(unit: UnitRef, kind: StageKind): DeckResult {
        val scope = runCatching { repository.scope(unit.unitId) }.getOrNull()
        val target = maxOf(kind.questionCount + 2, 10)
        val fromScope = if (scope != null) OfflineScopeQuestions.build(scope, kind, target) else emptyList()
        val fromText = if (scope != null && scope.textExcerpt.isNotBlank()) {
            val raw = OfflineTextQuestions.build(scope, kind, target)
            val band = GradeBand.forGrade(unit.gradeId, unit.subjectId)
            DeterministicQc.filterBatch(
                items = raw,
                band = band,
                scopeRefs = scope.refs(),
                seenPrompts = emptySet(),
                subjectId = unit.subjectId
            ).first
        } else {
            emptyList()
        }
        val fromBank = bankItemsFor(unit, kind, target)

        val merged = (fromScope + fromText + fromBank)
            .distinctBy { DeterministicQc.normalize(it.prompt) }

        val sources = buildList {
            if (fromScope.isNotEmpty()) add("نطاق الوحدة")
            if (fromText.isNotEmpty()) add("نص الوحدة")
            if (fromBank.isNotEmpty()) add("بنك المادة")
        }
        val note = when {
            sources.isEmpty() -> ""
            sources.size == 1 && sources.first() == "بنك المادة" -> "أسئلة من بنك ${unit.subjectTitle.ifBlank { "المادة" }} (بدون إنترنت)"
            sources.size == 1 && sources.first() == "نطاق الوحدة" -> "أسئلة من نطاق الوحدة (بدون إنترنت)"
            else -> "أسئلة من نطاق الوحدة وبنك المادة"
        }

        if (merged.size >= 3) {
            val items = if (merged.size >= target) {
                merged.shuffled().take(target)
            } else {
                // تكرار آخر حل: بعد خلط الترتيب عشان ميجيش سؤال ورا نفسه
                val padded = merged.toMutableList()
                while (padded.size < target) padded += merged.shuffled()
                padded.shuffled().take(target)
            }
            return DeckResult(items = items, source = Source.OFFLINE, message = note)
        }
        return DeckResult(
            items = emptyList(),
            source = Source.EMPTY,
            message = "محتوى الوحدة لسه بيتجهز — جرّب وحدة تانية."
        )
    }

    /** أسئلة من بنك المادة المدمج لنفس الصف (بدون أي شبكة). */
    private fun bankItemsFor(unit: UnitRef, kind: StageKind, target: Int = 10): List<PackItem> {
        val grade = highSchoolGradeOf(unit.gradeId) ?: return emptyList()
        val subject = HighSchoolSubject.entries.firstOrNull { it.name.equals(unit.subjectId, ignoreCase = true) }
            ?: return emptyList()
        if (!HighSchoolCurriculumBank.hasVerifiedContent(grade, subject)) return emptyList()
        val questions = HighSchoolCurriculumBank.getOfflineQuestions(grade, subject, unit.unitId)
        android.util.Log.i(
            "GamesQuestions",
            "bank unit=${unit.unitId} subject=${subject.name} grade=${grade.name} questions=${questions.size}"
        )
        if (questions.size < 3) return emptyList()
        return questions.take(target).mapIndexed { index, q ->
            PackItem(
                id = "bank-${unit.unitId}-${kind.index}-$index",
                prompt = q.prompt,
                options = q.options,
                correctIndex = q.correctIndex,
                explanation = q.explanation,
                skill = kind.focusSkill,
                difficulty = if (kind.boss) "apply" else "recall",
                sourceRef = q.sourceLabel
            )
        }
    }

    private fun highSchoolGradeOf(gradeId: String): HighSchoolGrade? = when (gradeId) {
        "prep1" -> HighSchoolGrade.PREP_1
        "prep2" -> HighSchoolGrade.PREP_2
        "prep3" -> HighSchoolGrade.PREP_3
        "sec1" -> HighSchoolGrade.GRADE_1
        "sec2" -> HighSchoolGrade.GRADE_2
        "sec3" -> HighSchoolGrade.GRADE_3
        else -> null
    }

    fun markPlayed(unit: UnitRef, items: List<PackItem>) {
        store.markUsed(unit.unitId, items.map { it.prompt })
    }

    private fun unused(pack: UnitPack, used: Set<String>): List<PackItem> =
        pack.items.filter { DeterministicQc.normalize(it.prompt) !in used }

    companion object {
        /** أقصى وقت نقعد فيه مستنيين الـAI قبل ما نرجع لأسئلة نطاق الوحدة. */
        const val GENERATION_TIMEOUT_MS = 12_000L

        /** أقصى وقت للتدقيق التاني بالـAI. */
        const val VERIFY_TIMEOUT_MS = 8_000L
    }
}
