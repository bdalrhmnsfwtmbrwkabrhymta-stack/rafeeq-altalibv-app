package com.app.games.curriculum

import android.content.Context
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

/**
 * يقرأ خريطة المنهج ونطاقات الوحدات من assets. لا أسئلة هنا — محتوى منهج فقط.
 */
class CurriculumRepository(private val context: Context) {

    /**
     * نسخة المتجر من غير منهج الوزارة: الحارس هنا مش بس في الحزمة، عشان لو
     * ملف منهج اتسرّب للحزمة بالغلط ميتقريش أصلاً.
     */
    private val storeBuild: Boolean = com.example.BuildConfig.STORE_BUILD

    private val moshi: Moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val mapAdapter = moshi.adapter(CurriculumMap::class.java)
    private val scopeAdapter = moshi.adapter(UnitScope::class.java)

    @Volatile private var cachedMap: CurriculumMap? = null
    private val scopeCache = mutableMapOf<String, UnitScope>()

    fun map(): CurriculumMap = cachedMap ?: synchronized(this) {
        cachedMap ?: loadMap().also { cachedMap = it }
    }

    private fun loadMap(): CurriculumMap = if (storeBuild) CurriculumMap() else runCatching {
        context.assets.open("curriculum/map.json").bufferedReader().use { it.readText() }
            .let { mapAdapter.fromJson(it) }
    }.getOrNull() ?: CurriculumMap()

    fun grades(): List<GradeNode> = map().grades

    fun grade(gradeId: String): GradeNode? = grades().firstOrNull { it.id == gradeId }

    fun subjects(gradeId: String): List<SubjectNode> = grade(gradeId)?.subjects.orEmpty()

    fun units(gradeId: String, subjectId: String, term: Int? = null): List<UnitRef> {
        val grade = grade(gradeId) ?: return emptyList()
        val subject = grade.subjects.firstOrNull { it.id == subjectId } ?: return emptyList()
        val books = subject.books.filter { term == null || it.term == term }
        return books.flatMap { book ->
            book.units.mapNotNull { unit ->
                if (unit.title.isBlank()) return@mapNotNull null
                UnitRef(
                    unitId = unit.id.ifBlank { unitId(gradeId, subjectId, book.term, unit.n) },
                    gradeId = gradeId,
                    gradeTitle = grade.title,
                    subjectId = subjectId,
                    subjectTitle = subject.title,
                    term = book.term,
                    number = unit.n,
                    title = unit.title,
                    bookUrl = book.url,
                    unitsSource = book.unitsSource
                )
            }
        }
    }

    fun unitById(unitId: String): UnitRef? =
        grades().asSequence().flatMap { g ->
            g.subjects.asSequence().flatMap { s ->
                s.books.asSequence().flatMap { b ->
                    b.units.asSequence().map { u ->
                        UnitRef(
                            unitId = u.id.ifBlank { unitId(g.id, s.id, b.term, u.n) },
                            gradeId = g.id, gradeTitle = g.title, subjectId = s.id, subjectTitle = s.title,
                            term = b.term, number = u.n, title = u.title, bookUrl = b.url,
                            unitsSource = b.unitsSource
                        )
                    }
                }
            }
        }.firstOrNull { it.unitId == unitId }

    fun scope(unitId: String): UnitScope {
        if (storeBuild) return UnitScope(unitId = unitId, title = "")
        scopeCache[unitId]?.let { return it }
        val loaded = runCatching {
            context.assets.open("curriculum/units/$unitId.json").bufferedReader().use { it.readText() }
                .let { scopeAdapter.fromJson(it) }
        }.getOrNull()
        val result = loaded ?: UnitScope(
            unitId = unitId,
            title = unitById(unitId)?.title.orEmpty()
        )
        scopeCache[unitId] = result
        return result
    }

    fun hasScope(unitId: String): Boolean = !scope(unitId).isEmpty()

    companion object {
        fun unitId(gradeId: String, subjectId: String, term: Int, n: Int): String =
            "${gradeId}_${subjectId.lowercase()}_t${term}_u$n"
    }
}
