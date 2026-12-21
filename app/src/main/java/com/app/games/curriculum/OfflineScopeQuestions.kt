package com.app.games.curriculum

/**
 * أسئلة حتمية من نطاق الوحدة نفسه، من غير أي AI ولا شبكة.
 * بتستخدم كخطة بديلة لما التوليد يفشل (أوفلاين أو من غير مفتاح) عشان الطالب يلعب فورًا،
 * وكل سؤال مبني على عنصر حقيقي من الوحدة ومرجعه في sourceRef.
 */
object OfflineScopeQuestions {

    fun build(scope: UnitScope, kind: StageKind, count: Int): List<PackItem> {
        val items = mutableListOf<PackItem>()
        items += vocabularyQuestions(scope)
        items += factQuestions(scope)
        items += ruleQuestions(scope)
        if (items.isEmpty()) return emptyList()
        val ordered = if (kind.boss) items.sortedByDescending { it.difficulty }.toMutableList() else items
        return ordered.take(count.coerceAtLeast(3))
    }

    private fun vocabularyQuestions(scope: UnitScope): List<PackItem> {
        val vocab = scope.vocabulary.filter { it.term.isNotBlank() && it.meaning.isNotBlank() }
        if (vocab.size < 3) return emptyList()
        return vocab.mapIndexedNotNull { index, item ->
            val distractors = vocab.filter { it.term != item.term }
                .map { it.meaning }
                .distinct()
                .filter { it != item.meaning }
                .sorted()
                .take(2)
            if (distractors.size < 2) return@mapIndexedNotNull null
            val options = (distractors + item.meaning).sorted()
            PackItem(
                id = "off-voc-$index",
                prompt = "إيه معنى «${item.term}»؟",
                options = options,
                correctIndex = options.indexOf(item.meaning),
                explanation = "${item.term} = ${item.meaning}",
                skill = "vocab",
                difficulty = "recall",
                sourceRef = "voc:$index"
            )
        }
    }

    private fun factQuestions(scope: UnitScope): List<PackItem> {
        val facts = scope.facts.filter { it.isNotBlank() }
        if (facts.size < 3) return emptyList()
        return facts.mapIndexed { index, fact ->
            val distractors = facts.filter { it != fact }.sorted().take(2)
            val options = (distractors + fact).sorted()
            PackItem(
                id = "off-fact-$index",
                prompt = "أنهي جملة صحيحة من الوحدة؟",
                options = options,
                correctIndex = options.indexOf(fact),
                explanation = fact,
                skill = "reading",
                difficulty = "understand",
                sourceRef = "fact:$index"
            )
        }
    }

    private fun ruleQuestions(scope: UnitScope): List<PackItem> {
        val rules = scope.rules.filter { it.title.isNotBlank() && it.body.isNotBlank() }
        if (rules.size < 3) return emptyList()
        return rules.mapIndexed { index, rule ->
            val distractors = rules.filter { it.title != rule.title }.map { it.body }.sorted().take(2)
            val options = (distractors + rule.body).sorted()
            PackItem(
                id = "off-rule-$index",
                prompt = "إيه القاعدة اللي بتقول: ${rule.title}؟",
                options = options,
                correctIndex = options.indexOf(rule.body),
                explanation = "${rule.title}: ${rule.body}",
                skill = "grammar",
                difficulty = "apply",
                sourceRef = "rule:$index"
            )
        }
    }
}
