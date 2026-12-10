package com.example.domain.computer

/**
 * قسم تعلم الحاسوب: 10 وحدات / 47 درس، مبني على ترتيب المستخدم المرجعي.
 *
 * كل درس فيه: شرح، مثال، فكرة في سطر، جدول مقارنة عند الحاجة، تحذير،
 * جرب بنفسك، الخلاصة، وثلاثة أسئلة تغطي كل جزء في الدرس.
 * المعرفات ثابتة لأن تقدم الطالب بيتسجل عليها في Firestore.
 */
data class ComputerVideo(val title: String, val channel: String, val videoId: String)

data class ComputerExample(val title: String, val lines: List<String>)

data class ComputerTable(val headers: List<String>, val rows: List<List<String>>)

data class ComputerQuestion(
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int,
    val feedback: String
)

data class ComputerSource(val title: String, val url: String, val readOn: String)

data class ComputerLesson(
    val id: String,
    val title: String,
    val minutes: Int,
    val video: ComputerVideo?,
    val searchQuery: String?,
    val explanation: List<String>,
    val example: ComputerExample,
    val idea: String,
    val table: ComputerTable?,
    val caution: String?,
    val tryIt: List<String>,
    val summary: List<String>,
    val questions: List<ComputerQuestion>,
    val sources: List<ComputerSource> = emptyList()
)

data class ComputerUnit(
    val id: String,
    val order: Int,
    val title: String,
    val lessons: List<ComputerLesson>
)

object ComputerCurriculum {

    val UNITS: List<ComputerUnit> = listOf(
        ComputerUnit01Data.unit,
        ComputerUnit02Data.unit,
        ComputerUnit03Data.unit,
        ComputerUnit04Data.unit,
        ComputerUnit05Data.unit,
        ComputerUnit06Data.unit,
        ComputerUnit07Data.unit,
        ComputerUnit08Data.unit,
        ComputerUnit09Data.unit,
        ComputerUnit10Data.unit
    )

    val COURSE_TITLE: String = "أساسيات الكمبيوتر"

    fun allLessons(): List<ComputerLesson> = UNITS.flatMap { it.lessons }

    fun unitById(id: String): ComputerUnit? = UNITS.firstOrNull { it.id == id }

    fun lessonById(id: String): ComputerLesson? = allLessons().firstOrNull { it.id == id }

    fun unitOf(lessonId: String): ComputerUnit? = UNITS.firstOrNull { u -> u.lessons.any { it.id == lessonId } }

    fun totalUnits(): Int = UNITS.size

    fun totalLessons(): Int = UNITS.sumOf { it.lessons.size }

    fun totalMinutes(): Int = allLessons().sumOf { it.minutes }

    /** أول درس لسه مخلصوش، أو أول درس في الكورس لو مفيش تقدم. */
    fun nextLesson(completedIds: Set<String>): ComputerLesson =
        allLessons().firstOrNull { it.id !in completedIds } ?: allLessons().first()

    fun completedIn(unitId: String, completedIds: Set<String>): Int =
        unitById(unitId)?.lessons?.count { it.id in completedIds } ?: 0
}
