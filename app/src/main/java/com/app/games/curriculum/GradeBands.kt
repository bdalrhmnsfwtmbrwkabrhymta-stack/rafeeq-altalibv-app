package com.app.games.curriculum

/** قواعد الصف: طول السؤال والاختيار، ومزيج مستويات التفكير، والسماح بدعم الترجمة. */
enum class GradeBand(
    val maxPromptWords: Int,
    val maxOptionWords: Int,
    val recallShare: Double,
    val understandShare: Double,
    val applyShare: Double,
    val allowTranslationHint: Boolean
) {
    PREP(
        maxPromptWords = 12,
        maxOptionWords = 3,
        recallShare = 0.60,
        understandShare = 0.30,
        applyShare = 0.10,
        allowTranslationHint = true
    ),
    SEC(
        maxPromptWords = 22,
        maxOptionWords = 4,
        recallShare = 0.30,
        understandShare = 0.40,
        applyShare = 0.30,
        allowTranslationHint = false
    );

    companion object {
        fun forGrade(gradeId: String): GradeBand =
            if (gradeId.startsWith("prep")) PREP else SEC

        fun forGrade(gradeId: String, subjectId: String): GradeBand {
            val base = forGrade(gradeId)
            // الإنجليزي/الفرنساوي في الإعدادي: سؤال قصير بدعم ترجمة، حتى لو كان الصف إعداديًا.
            return if (subjectId == "ENGLISH" || subjectId == "FRENCH") {
                if (base == PREP) PREP else SEC
            } else base
        }
    }
}
