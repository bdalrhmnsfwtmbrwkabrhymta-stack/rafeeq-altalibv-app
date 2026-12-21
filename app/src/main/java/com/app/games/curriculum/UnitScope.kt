package com.app.games.curriculum

import com.squareup.moshi.JsonClass

/**
 * نطاق الوحدة المشتق من كتاب الوزارة: مفردات + قواعد/مفاهيم + حقائق + أهداف.
 * هذا هو المصدر الوحيد لتوليد الأسئلة، وأي سؤال لا يستند إلى عنصر منه يُرفض.
 */
@JsonClass(generateAdapter = true)
data class UnitScope(
    val unitId: String,
    val gradeId: String = "",
    val subjectId: String = "",
    val term: Int = 1,
    val title: String = "",
    val objectives: List<String> = emptyList(),
    val vocabulary: List<VocabItem> = emptyList(),
    val rules: List<RuleItem> = emptyList(),
    val facts: List<String> = emptyList(),
    /** مقتطف من نص الوحدة نفسه (للمواد اللي ملهاش جدول مفردات/قواعد، زي العربي والعلوم). */
    val textExcerpt: String = "",
    val sourceBook: String = "",
    val sourceYear: String = "",
    /** ok / garbled — نص الكتاب لو طلع طلاسم ترميز مش بنولّد منه. */
    val textQuality: String = "ok",
    val reviewNeeded: Boolean = false
) {
    /** مراجع صالحة يستخدمها السؤال في حقل sourceRef. */
    fun refs(): Set<String> = buildSet {
        objectives.forEachIndexed { i, _ -> add("obj:$i") }
        vocabulary.forEachIndexed { i, _ -> add("voc:$i") }
        rules.forEachIndexed { i, _ -> add("rule:$i") }
        facts.forEachIndexed { i, _ -> add("fact:$i") }
        if (textExcerpt.isNotBlank()) add("text:0")
    }

    fun isEmpty(): Boolean =
        vocabulary.isEmpty() && rules.isEmpty() && facts.isEmpty() &&
            objectives.isEmpty() && textExcerpt.isBlank()
}

@JsonClass(generateAdapter = true)
data class VocabItem(val term: String = "", val meaning: String = "")

@JsonClass(generateAdapter = true)
data class RuleItem(val title: String = "", val body: String = "")
