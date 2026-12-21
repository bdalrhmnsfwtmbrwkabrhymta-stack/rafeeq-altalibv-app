package com.app.games.curriculum

import com.squareup.moshi.JsonClass

/** كارت اللعبة اللي فهيم بيعرضه في الشات لما الطالب يقول «عايز ألعب النهاردة». */
@JsonClass(generateAdapter = true)
data class FahimGameCard(
    val unitId: String = "",
    val subjectTitle: String = "",
    val unitTitle: String = "",
    val gradeTitle: String = "",
    val stages: Int = StageKind.STAGES_PER_UNIT,
    val gates: Int = 8,
    val hearts: Int = 3,
    val nextStageIndex: Int = 1,
    val nextStageTitle: String = "",
    val reasonAr: String = ""
) {
    val headline: String
        get() = if (unitTitle.isBlank()) "لعبة مسار • $subjectTitle" else "لعبة مسار • $subjectTitle — $unitTitle"

    val subtitle: String
        get() = "$stages مراحل • $gates بوابة للمرحلة • $hearts قلوب"
}
