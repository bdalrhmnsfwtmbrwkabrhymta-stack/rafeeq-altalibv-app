package com.app.games.curriculum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeterministicQcTest {

    private fun item(
        prompt: String = "ما الكمية التي يقيسها الأميتر؟",
        options: List<String> = listOf("شدة التيار", "فرق الجهد", "المقاومة"),
        correctIndex: Int = 0,
        explanation: String = "الأميتر يقيس شدة التيار الكهربي.",
        sourceRef: String = "fact:0"
    ) = PackItem(
        id = "q1", prompt = prompt, options = options, correctIndex = correctIndex,
        explanation = explanation, skill = "grammar", difficulty = "recall", sourceRef = sourceRef
    )

    private val refs = setOf("fact:0", "voc:0", "rule:0")

    @Test
    fun `valid item passes`() {
        val verdict = DeterministicQc.check(item(), GradeBand.SEC, refs, subjectId = "PHYSICS")
        assertTrue(verdict.reasons.toString(), verdict.accepted)
    }

    @Test
    fun `rejects wrong option count`() {
        val verdict = DeterministicQc.check(item(options = listOf("أ", "ب")), GradeBand.SEC, refs)
        assertFalse(verdict.accepted)
    }

    @Test
    fun `rejects duplicate options`() {
        val verdict = DeterministicQc.check(
            item(options = listOf("شدة التيار", "شدة التيار", "المقاومة")), GradeBand.SEC, refs
        )
        assertFalse(verdict.accepted)
    }

    @Test
    fun `rejects banned phrase`() {
        val verdict = DeterministicQc.check(
            item(options = listOf("كل ما سبق", "فرق الجهد", "المقاومة")), GradeBand.SEC, refs
        )
        assertFalse(verdict.accepted)
    }

    @Test
    fun `rejects unknown source ref`() {
        val verdict = DeterministicQc.check(item(sourceRef = "fact:99"), GradeBand.SEC, refs)
        assertFalse(verdict.accepted)
    }

    @Test
    fun `rejects prompt longer than prep band`() {
        val longPrompt = (1..20).joinToString(" ") { "كلمة" } + "؟"
        val verdict = DeterministicQc.check(item(prompt = longPrompt), GradeBand.PREP, refs)
        assertFalse(verdict.accepted)
    }

    @Test
    fun `rejects answer length giveaway`() {
        val verdict = DeterministicQc.check(
            item(
                options = listOf("شدة التيار الكهربي المار في الموصل", "فرق الجهد", "المقاومة"),
                correctIndex = 0
            ),
            GradeBand.SEC, refs
        )
        assertFalse(verdict.accepted)
    }

    @Test
    fun `filterBatch removes duplicates within batch`() {
        val a = item()
        val b = item().copy(id = "q2")
        val (accepted, rejected) = DeterministicQc.filterBatch(listOf(a, b), GradeBand.SEC, refs)
        assertEquals(1, accepted.size)
        assertTrue(rejected.containsKey("q2"))
    }

    @Test
    fun `normalize strips diacritics and punctuation`() {
        assertEquals(
            DeterministicQc.normalize("ما الكميةُ التي يقيسها؟"),
            DeterministicQc.normalize("ما الكمية التي يقيسها")
        )
    }
}
