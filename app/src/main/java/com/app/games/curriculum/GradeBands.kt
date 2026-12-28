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
    /**
     * الابتدائي (١-٦): سؤال قصير جدًا واختيارين تلاتة، وأغلب الأسئلة تذكّر مباشر.
     * قبل كده كان الابتدائي بياخد باند الثانوي (٢٢ كلمة و٤ اختيارات) — صعب على طفل ٦ سنين.
     */
    PRIMARY(
        maxPromptWords = 8,
        maxOptionWords = 3,
        recallShare = 0.80,
        understandShare = 0.15,
        applyShare = 0.05,
        allowTranslationHint = true
    ),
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
        /**
         * الصف → باند الصعوبة. تلات باندات: ابتدائي / إعدادي / ثانوي.
         *
         * كان فيه فرع تاني للـsubject بيرجّع نفس القيمة في الحالتين (كود ميت)،
         * واتشال: الإنجليزي/الفرنساوي في الإعدادي أصلاً بياخدوا باند PREP.
         */
        fun forGrade(gradeId: String): GradeBand = when {
            // أكواد الصفوف الحقيقية: prim1..prim6 / prep1..3 / sec1..3
            // (شوف GamesHubViewModel.curriculumGradeIdFor) — "prim" بيغطي الاتنين.
            gradeId.lowercase().startsWith("prim") -> PRIMARY
            gradeId.lowercase().startsWith("prep") -> PREP
            else -> SEC
        }
    }
}
