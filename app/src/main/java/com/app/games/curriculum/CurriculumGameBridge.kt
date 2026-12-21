package com.app.games.curriculum

import com.app.games.GameQuestion
import com.app.games.HighSchoolGrade

/** يحوّل أسئلة الوحدة المولَّدة إلى GameQuestion اللي محرك الجري بيفهمها. */
object CurriculumGameBridge {

    fun gradeOf(gradeId: String): HighSchoolGrade = when (gradeId) {
        "prep1" -> HighSchoolGrade.PREP_1
        "prep2" -> HighSchoolGrade.PREP_2
        "prep3" -> HighSchoolGrade.PREP_3
        "sec1" -> HighSchoolGrade.GRADE_1
        "sec2" -> HighSchoolGrade.GRADE_2
        else -> HighSchoolGrade.GRADE_3
    }

    fun toGameQuestions(items: List<PackItem>, unit: UnitRef, kind: StageKind): List<GameQuestion> =
        items.map { item ->
            GameQuestion(
                id = item.id,
                prompt = item.prompt,
                options = item.options.take(3),
                correctIndex = item.correctIndex.coerceIn(0, 2),
                explanation = item.explanation,
                isBossQuestion = item.boss || kind.boss,
                sourceLabel = "${unit.subjectTitle} • ${unit.title}",
                grade = gradeOf(unit.gradeId)
            )
        }

    fun stageCount(unit: UnitRef): Int = StageKind.STAGES_PER_UNIT
}
