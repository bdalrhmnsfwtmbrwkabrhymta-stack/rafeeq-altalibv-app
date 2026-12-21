package com.app.games.curriculum


/**
 * نطاق الوحدة المشتق من كتاب الوزارة: مفردات + قواعد/مفاهيم + حقائق + أهداف.
 * هذا هو المصدر الوحيد لتوليد الأسئلة، وأي سؤال لا يستند إلى عنصر منه يُرفض.
 */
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
    /** جمل نص الوحدة مفهرسة: العنصر رقم i هو المرجع text:i. */
    val sentences: List<String> = emptyList(),
    /** حرف سلسلة الوحدات في الكتاب: u=وحدة، r=موضوع، b=باب، f=فصل... */
    val series: String = "",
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
        if (sentences.isNotEmpty()) sentences.indices.forEach { add("text:$it") }
        else if (textExcerpt.isNotBlank()) add("text:0")
    }

    /** نص المرجع نفسه (الجملة اللي السؤال مبني عليها). */
    fun evidenceFor(ref: String): String = when {
        ref.startsWith("text:") -> {
            val i = ref.removePrefix("text:").toIntOrNull() ?: -1
            when {
                i in sentences.indices -> sentences[i]
                i == 0 && sentences.isEmpty() -> textExcerpt.take(300)
                else -> ""
            }
        }
        ref.startsWith("voc:") -> vocabulary.getOrNull(ref.removePrefix("voc:").toIntOrNull() ?: -1)
            ?.let { it.evidence.ifBlank { it.term } }.orEmpty()
        ref.startsWith("rule:") -> rules.getOrNull(ref.removePrefix("rule:").toIntOrNull() ?: -1)
            ?.let { it.evidence.ifBlank { it.body } }.orEmpty()
        ref.startsWith("fact:") -> facts.getOrNull(ref.removePrefix("fact:").toIntOrNull() ?: -1).orEmpty()
        ref.startsWith("obj:") -> objectives.getOrNull(ref.removePrefix("obj:").toIntOrNull() ?: -1).orEmpty()
        else -> ""
    }

    /** فاضي = مفيش عناصر تتولّد منها أسئلة. النص لوحده مش كفاية (الفحص بيمنع facts=0). */
    fun isEmpty(): Boolean =
        vocabulary.isEmpty() && rules.isEmpty() && facts.isEmpty() && objectives.isEmpty()
}

data class VocabItem(
    val term: String = "",
    val meaning: String = "",
    /** مرجع العنصر في نص الوحدة (text:i أو voc:i). */
    val ref: String = "",
    /** الجملة اللي المفردة ظهرت فيها. */
    val evidence: String = ""
)

data class RuleItem(
    val title: String = "",
    val body: String = "",
    val ref: String = "",
    val evidence: String = ""
)
