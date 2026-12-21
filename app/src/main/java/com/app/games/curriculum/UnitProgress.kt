package com.app.games.curriculum

import com.squareup.moshi.JsonClass

/** تقدم الطالب في وحدة: نجوم كل مرحلة + إتقان كل مهارة + أفضل نتيجة. */
@JsonClass(generateAdapter = true)
data class UnitProgress(
    val unitId: String,
    val stars: Map<String, Int> = emptyMap(),        // "1".."6" -> 0..3
    val mastery: Map<String, Float> = emptyMap(),    // "vocab"/"grammar"/"reading" -> 0..1
    val bestScore: Int = 0,
    val plays: Int = 0,
    val updatedAt: Long = 0L
) {
    fun starsFor(stageIndex: Int): Int = stars[stageIndex.toString()] ?: 0

    fun isUnlocked(stageIndex: Int): Boolean =
        stageIndex <= 1 || starsFor(stageIndex - 1) > 0

    fun unitStars(): Int = stars.values.sum()

    fun maxStars(): Int = StageKind.STAGES_PER_UNIT * 3

    /** نسبة إتقان الوحدة: متوسط نجوم المراحل + متوسط إتقان المهارات. */
    fun masteryPercent(): Int {
        if (stars.isEmpty() && mastery.isEmpty()) return 0
        val starPart = unitStars().toFloat() / maxStars()
        val skillPart = if (mastery.isEmpty()) 0f else mastery.values.average().toFloat()
        return ((starPart * 0.5f + skillPart * 0.5f) * 100).toInt().coerceIn(0, 100)
    }

    companion object {
        /** ٣ نجوم: بدون غلط، ٢: غلطة واحدة، ١: أكمل المرحلة، ٠: ما خلصهاش. */
        fun starsForRun(victory: Boolean, wrongAnswers: Int): Int = when {
            !victory -> 0
            wrongAnswers <= 0 -> 3
            wrongAnswers == 1 -> 2
            else -> 1
        }

        fun applyRun(
            current: UnitProgress,
            stageIndex: Int,
            victory: Boolean,
            correct: Int,
            wrong: Int,
            score: Int,
            skills: Map<String, Boolean>,
            now: Long = System.currentTimeMillis()
        ): UnitProgress {
            val earned = starsForRun(victory, wrong)
            val prevStars = current.starsFor(stageIndex)
            val newStars = maxOf(prevStars, earned)
            val updatedStars = current.stars + (stageIndex.toString() to newStars)

            val mastery = current.mastery.toMutableMap()
            skills.forEach { (skill, ok) ->
                val old = mastery[skill] ?: 0.5f
                // متوسط متحرك: الإجابة الجديدة بتأثر ٣٠٪
                mastery[skill] = (old * 0.7f + (if (ok) 1f else 0f) * 0.3f).coerceIn(0f, 1f)
            }
            if (skills.isEmpty()) {
                val total = (correct + wrong).coerceAtLeast(1)
                val accuracy = correct.toFloat() / total
                val key = "mixed"
                val old = mastery[key] ?: 0.5f
                mastery[key] = (old * 0.7f + accuracy * 0.3f).coerceIn(0f, 1f)
            }

            return current.copy(
                stars = updatedStars,
                mastery = mastery,
                bestScore = maxOf(current.bestScore, score),
                plays = current.plays + 1,
                updatedAt = now
            )
        }
    }
}
