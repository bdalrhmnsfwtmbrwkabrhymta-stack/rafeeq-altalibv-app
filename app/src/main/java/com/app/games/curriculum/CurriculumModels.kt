package com.app.games.curriculum

import com.squareup.moshi.Json

/**
 * خريطة المنهج: صف ← مواد الصف ← كتب المادة ← الترم ← الوحدات.
 * تُبنى من كتب وزارة التربية والتعليم (tools/build_curriculum.py) وتُشحن في assets/curriculum/map.json.
 * لا تُكتب يدويًا، ولا تحتوي أي أسئلة — الأسئلة تُولَّد من نطاق الوحدة وقت اللعب.
 */
data class CurriculumMap(
    @Json(name = "schemaVersion") val schemaVersion: Int = 1,
    val grades: List<GradeNode> = emptyList()
)

data class GradeNode(
    val id: String,
    val title: String,
    val subjects: List<SubjectNode> = emptyList()
)

data class SubjectNode(
    val id: String,
    val title: String,
    val books: List<BookNode> = emptyList()
) {
    val mainBook: BookNode? get() = books.firstOrNull { it.role == "MAIN" } ?: books.firstOrNull()
}

data class BookNode(
    val term: Int = 1,
    val title: String = "",
    val role: String = "MAIN",
    val url: String = "",
    val units: List<UnitNode> = emptyList(),
    val unitsSource: String = "pending"
)

data class UnitNode(
    val n: Int = 0,
    val title: String = "",
    val id: String = ""
)

data class UnitRef(
    val unitId: String,
    val gradeId: String,
    val gradeTitle: String,
    val subjectId: String,
    val subjectTitle: String,
    val term: Int,
    val number: Int,
    val title: String,
    val bookUrl: String,
    val unitsSource: String
)
