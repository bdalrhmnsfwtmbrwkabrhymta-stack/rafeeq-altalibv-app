import json, glob, os

OUT = "/downloads/rafeeq/app/src/main/java/com/example/domain/computer"

def s(v):
    if v is None: return "null"
    return '"' + v.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$") + '"'

def sl(items):
    return "listOf(" + ", ".join(s(i) for i in items) + ")"

def lesson(l):
    v = l.get("video")
    video = "null" if not v else ("ComputerVideo(%s, %s, %s)" % (s(v["title"]), s(v["channel"]), s(v["videoId"])))
    search = s(l.get("search")) if l.get("search") else "null"
    table = "null"
    if l.get("table"):
        t = l["table"]
        rows = ", ".join("listOf(" + ", ".join(s(c) for c in r) + ")" for r in t["rows"])
        table = "ComputerTable(%s, listOf(%s))" % (sl(t["headers"]), rows)
    caution = s(l.get("caution")) if l.get("caution") else "null"
    qs = []
    for q in l["questions"]:
        qs.append("ComputerQuestion(%s, %s, %d, %s)" % (s(q["prompt"]), sl(q["options"]), q["correct"], s(q["feedback"])))
    sources = "emptyList()"
    if l.get("sources"):
        sources = "listOf(" + ", ".join("ComputerSource(%s, %s, %s)" % (s(x["title"]), s(x["url"]), s(x["read"])) for x in l["sources"]) + ")"
    return """        ComputerLesson(
            id = %s,
            title = %s,
            minutes = %d,
            video = %s,
            searchQuery = %s,
            explanation = %s,
            example = ComputerExample(%s, %s),
            idea = %s,
            table = %s,
            caution = %s,
            tryIt = %s,
            summary = %s,
            questions = listOf(
                %s
            ),
            sources = %s
        )""" % (
        s(l["id"]), s(l["title"]), l["minutes"], video, search,
        "listOf(\n                " + ",\n                ".join(s(p) for p in l["explanation"]) + "\n            )",
        s(l["example"]["title"]),
        "listOf(" + ", ".join(s(x) for x in l["example"]["lines"]) + ")",
        s(l["idea"]), table, caution, sl(l["tryIt"]), sl(l["summary"]),
        ",\n                ".join(qs), sources
    )

files = sorted(glob.glob("/downloads/rafeeq/content/unit*.json"))
files = [f for f in files if not f.endswith(("unit10a.json", "unit10b.json"))]
units = [json.load(open(f)) for f in files]
units.sort(key=lambda u: int(u["id"].split("-")[1]))

total = 0
for idx, u in enumerate(units, start=1):
    total += len(u["lessons"])
    body = ",\n".join(lesson(l) for l in u["lessons"])
    kt = """package com.example.domain.computer

/** %s — محتوى مكتوب بالكامل، مستخرج من ملفات المحتوى في المستودع. */
internal object ComputerUnit%02dData {
    val unit: ComputerUnit = ComputerUnit(
        id = %s,
        order = %d,
        title = %s,
        lessons = listOf(
%s
        )
    )
}
""" % (u["title"], idx, s(u["id"]), idx, s(u["title"]), body)
    open(os.path.join(OUT, "ComputerUnit%02d.kt" % idx), "w").write(kt)

refs = ",\n        ".join("ComputerUnit%02dData.unit" % i for i in range(1, len(units)+1))
curriculum = '''package com.example.domain.computer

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
        %s
    )

    val COURSE_TITLE: String = "أساسيات الكمبيوتر"

    fun allLessons(): List<ComputerLesson> = UNITS.flatMap { it.lessons }

    fun unitById(id: String): ComputerUnit? = UNITS.firstOrNull { it.id == id }

    fun lessonById(id: String): ComputerLesson? = allLessons().firstOrNull { it.id == id }

    fun unitOf(lessonId: String): ComputerUnit? = UNITS.firstOrNull { u -> u.lessons.any { it.id == lessonId } }

    fun totalLessons(): Int = UNITS.sumOf { it.lessons.size }

    fun totalMinutes(): Int = allLessons().sumOf { it.minutes }

    /** أول درس لسه مخلصوش، أو أول درس في الكورس لو مفيش تقدم. */
    fun nextLesson(completedIds: Set<String>): ComputerLesson =
        allLessons().firstOrNull { it.id !in completedIds } ?: allLessons().first()

    fun completedIn(unitId: String, completedIds: Set<String>): Int =
        unitById(unitId)?.lessons?.count { it.id in completedIds } ?: 0
}
''' % refs
open(os.path.join(OUT, "ComputerCurriculum.kt"), "w").write(curriculum)
print("units", len(units), "lessons", total)
