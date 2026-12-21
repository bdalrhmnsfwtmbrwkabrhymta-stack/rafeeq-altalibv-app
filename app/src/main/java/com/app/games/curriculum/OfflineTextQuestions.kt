package com.app.games.curriculum

/**
 * أسئلة فهم من نص الوحدة نفسه (textExcerpt) — بدون أي تخمين:
 * كل سؤال مبني على جملة حقيقية من النص ومرجعه "text:0".
 */
object OfflineTextQuestions {

    fun build(scope: UnitScope, kind: StageKind, count: Int): List<PackItem> {
        val sentences = splitSentences(scope.textExcerpt)
        if (sentences.size < 4) return emptyList()
        val items = mutableListOf<PackItem>()
        items += comprehensionQuestions(sentences)
        items += blankQuestions(sentences)
        return items.take(count)
    }

    private fun comprehensionQuestions(sentences: List<String>): List<PackItem> =
        sentences.take(6).mapIndexed { index, sentence ->
            val others = sentences.filter { it != sentence }.sorted()
            val options = (others.take(2) + sentence).sorted()
            PackItem(
                id = "txt-q-$index",
                prompt = "أنهي جملة موجودة فعلًا في نص الوحدة؟",
                options = options,
                correctIndex = options.indexOf(sentence),
                explanation = sentence,
                skill = "reading",
                difficulty = "understand",
                sourceRef = "text:0"
            )
        }

    private fun blankQuestions(sentences: List<String>): List<PackItem> {
        val words = sentences.flatMap { it.split(" ") }
            .map { it.trim { ch -> !ch.isLetter() } }
            .filter { it.length >= 5 }
            .distinct()
        if (words.size < 3) return emptyList()
        return sentences.take(4).mapIndexedNotNull { index, sentence ->
            val target = sentence.split(" ")
                .map { it.trim { ch -> !ch.isLetter() } }
                .firstOrNull { it.length >= 5 }
                ?: return@mapIndexedNotNull null
            val distractors = words.filter { it != target }.sorted().take(2)
            if (distractors.size < 2) return@mapIndexedNotNull null
            val options = (distractors + target).sorted()
            PackItem(
                id = "txt-b-$index",
                prompt = "كمّل الجملة من نص الوحدة: " +
                    sentence.replaceFirst(target, "_____").take(120),
                options = options,
                correctIndex = options.indexOf(target),
                explanation = sentence,
                skill = "vocab",
                difficulty = "recall",
                sourceRef = "text:0"
            )
        }
    }

    private fun splitSentences(text: String): List<String> =
        text.replace("\n", " ")
            .split(Regex("(?<=[.!?])\\s+"))
            .map { it.trim() }
            .filter { it.length in 40..170 && it.count { ch -> ch.isLetter() } > 20 }
            .distinct()
            .take(12)
}
