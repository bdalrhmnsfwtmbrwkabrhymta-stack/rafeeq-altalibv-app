package com.app.games.curriculum

/** أنواع مراحل مسار الوحدة الستة. */
enum class StageKind(
    val index: Int,
    val titleAr: String,
    val focusSkill: String,
    val questionCount: Int,
    val boss: Boolean = false
) {
    VOCAB(1, "تمهيد ومفردات", "vocab", 6),
    GRAMMAR(2, "قواعد ومفاهيم", "grammar", 7),
    READING(3, "قراءة واستنتاج", "reading", 7),
    TIMED_MIX(4, "تحدي الوقت", "mixed", 8),
    REVIEW(5, "مراجعة الغلط", "review", 6),
    BOSS(6, "الزعيم", "boss", 5, boss = true);

    val gates: Int get() = if (boss) questionCount else questionCount

    companion object {
        fun forIndex(i: Int): StageKind = entries.firstOrNull { it.index == i } ?: VOCAB
        const val STAGES_PER_UNIT = 6
    }
}
