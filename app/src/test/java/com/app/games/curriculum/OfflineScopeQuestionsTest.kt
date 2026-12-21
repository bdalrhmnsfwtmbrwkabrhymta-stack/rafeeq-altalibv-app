package com.app.games.curriculum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineScopeQuestionsTest {

    private val scope = UnitScope(
        unitId = "prep1_english_t1_u1",
        gradeId = "prep1",
        subjectId = "ENGLISH",
        title = "Unit 1",
        vocabulary = listOf(
            VocabItem("book", "كتاب"),
            VocabItem("pen", "قلم"),
            VocabItem("bag", "شنطة"),
            VocabItem("desk", "مكتب")
        ),
        facts = listOf("The book is on the desk.", "The pen is blue.", "The bag is big."),
        rules = listOf(
            RuleItem("a/an", "نستخدم a قبل الحرف الساكن"),
            RuleItem("Plural", "نضيف s للجمع"),
            RuleItem("This/These", "This للمفرد وThese للجمع")
        )
    )

    @Test
    fun `builds at least three grounded items`() {
        val items = OfflineScopeQuestions.build(scope, StageKind.VOCAB, 6)
        assertTrue(items.size >= 3)
        items.forEach { item ->
            assertEquals(3, item.options.size)
            assertTrue(item.correctIndex in 0..2)
            assertTrue(item.sourceRef.startsWith("voc:") || item.sourceRef.startsWith("fact:") || item.sourceRef.startsWith("rule:"))
            assertTrue(item.options[item.correctIndex].isNotBlank())
        }
    }

    @Test
    fun `respects requested count`() {
        assertEquals(3, OfflineScopeQuestions.build(scope, StageKind.VOCAB, 3).size)
    }

    @Test
    fun `empty scope yields nothing`() {
        assertTrue(OfflineScopeQuestions.build(UnitScope(unitId = "x"), StageKind.VOCAB, 6).isEmpty())
    }
}
