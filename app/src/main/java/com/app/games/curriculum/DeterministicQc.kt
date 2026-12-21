package com.app.games.curriculum

import java.text.Normalizer

/**
 * فحص حتمي (بدون ذكاء اصطناعي) لأي سؤال قبل عرضه:
 * 3 اختيارات مختلفة، إجابة واحدة، طول مناسب للصف، مفيش تكرار، مفيش صيغ ممنوعة،
 * والإجابة الصح مش أطول اختيار بشكل يفضحها.
 */
object DeterministicQc {

    val BANNED_PHRASES = listOf(
        "كل ما سبق", "جميع ما سبق", "لا شيء مما سبق", "كل مما يلي", "لا أعرف",
        "كما ذكرنا", "في الفيديو", "حسب ما ورد", "http://", "https://"
    )

    data class Verdict(val accepted: Boolean, val reasons: List<String>)

    fun normalize(text: String): String {
        val lowered = text.lowercase().trim()
        val stripped = Normalizer.normalize(lowered, Normalizer.Form.NFKD)
            .replace(Regex("[\\p{Mn}\\u0640]"), "")
        return stripped.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    }

    fun wordCount(text: String): Int =
        text.trim().split(Regex("\\s+")).count { it.isNotBlank() }

    fun check(
        item: PackItem,
        band: GradeBand,
        scopeRefs: Set<String>,
        seenPrompts: Set<String> = emptySet(),
        subjectId: String = "",
        evidenceFor: (String) -> String = { "" }
    ): Verdict {
        val reasons = mutableListOf<String>()

        if (item.options.size != 3) reasons += "options=${item.options.size} (لازم 3)"
        if (item.options.any { it.isBlank() }) reasons += "اختيار فاضي"
        if (item.options.map { normalize(it) }.toSet().size != item.options.size) reasons += "اختيارات مكررة"
        if (item.correctIndex !in 0..2) reasons += "correctIndex خارج المدى"
        if (item.prompt.isBlank()) reasons += "سؤال فاضي"
        if (item.explanation.isBlank()) reasons += "مفيش تفسير"

        val promptWords = wordCount(item.prompt)
        if (promptWords > band.maxPromptWords) reasons += "طول السؤال $promptWords > ${band.maxPromptWords}"
        if (item.options.any { wordCount(it) > band.maxOptionWords }) {
            reasons += "اختيار أطول من ${band.maxOptionWords} كلمة"
        }

        val haystack = (item.prompt + " " + item.options.joinToString(" ")).lowercase()
        BANNED_PHRASES.firstOrNull { it in haystack }?.let { reasons += "صيغة ممنوعة: $it" }

        if (seenPrompts.contains(normalize(item.prompt))) reasons += "سؤال مكرر في نفس الجولة"

        if (item.sourceRef.isBlank()) reasons += "مفيش sourceRef"
        else if (scopeRefs.isNotEmpty() && item.sourceRef !in scopeRefs) reasons += "sourceRef مش من نطاق الوحدة"
        else if (evidenceFor(item.sourceRef).isBlank()) reasons += "المرجع مش ليه نص في الوحدة"

        // سؤال مفردات: الكلمة الصح لازم تكون موجودة في الجملة اللي المرجع بيشاور عليها
        val evidence = if (item.sourceRef.isBlank()) "" else evidenceFor(item.sourceRef)
        if (item.skill == "vocab" && evidence.isNotBlank()) {
            val answer = item.options.getOrNull(item.correctIndex) ?: ""
            if (answer.isNotBlank() && !normalize(evidence).contains(normalize(answer))) {
                reasons += "إجابة المفردات مش في نص الوحدة"
            }
        }

        val correct = item.options.getOrNull(item.correctIndex) ?: ""
        val others = item.options.filterIndexed { i, _ -> i != item.correctIndex }
        val longestOther = others.maxOfOrNull { it.length } ?: 0
        if (correct.length > longestOther * 2 && correct.length - longestOther > 14) {
            reasons += "الإجابة الصح أطول بفارق يفضحها"
        }

        val isNumeric = Regex("[0-9٠-٩]").containsMatchIn(item.prompt)
        if (isNumeric && subjectId in setOf("MATH", "PHYSICS", "CHEMISTRY") &&
            !normalize(item.explanation).contains(normalize(correct))
        ) {
            reasons += "سؤال رقمي والتفسير مش فيه الإجابة"
        }

        return Verdict(reasons.isEmpty(), reasons)
    }

    /** يفلتر دفعة كاملة ويشيل التكرار في نفس الدفعة. */
    fun filterBatch(
        items: List<PackItem>,
        band: GradeBand,
        scopeRefs: Set<String>,
        seenPrompts: Set<String> = emptySet(),
        subjectId: String = "",
        evidenceFor: (String) -> String = { "" }
    ): Pair<List<PackItem>, Map<String, List<String>>> {
        val accepted = mutableListOf<PackItem>()
        val rejected = mutableMapOf<String, List<String>>()
        val local = seenPrompts.toMutableSet()
        items.forEach { item ->
            val verdict = check(item, band, scopeRefs, local, subjectId, evidenceFor)
            if (verdict.accepted) {
                accepted += item
                local += normalize(item.prompt)
            } else {
                rejected[item.id] = verdict.reasons
            }
        }
        return accepted to rejected
    }
}
