package com.app.games.curriculum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionVerifierTest {

    private fun item(id: String, correctIndex: Int = 0) = PackItem(
        id = id, prompt = "سؤال $id", options = listOf("أ", "ب", "ج"),
        correctIndex = correctIndex, explanation = "شرح", sourceRef = "fact:0"
    )

    @Test
    fun `keeps only items where verifier agrees`() {
        val items = listOf(item("a"), item("b"))
        val verdicts = listOf(
            VerifyResultDto("a", 0, listOf("good", "bad", "bad"), "صح"),
            VerifyResultDto("b", 1, listOf("good", "bad", "bad"), "الإجابة ب")
        )
        val (kept, rejected) = QuestionVerifier().keep(items, verdicts)
        assertEquals(1, kept.size)
        assertEquals("a", kept.first().id)
        assertEquals(listOf("b"), rejected)
    }

    @Test
    fun `rejects when a distractor is marked good`() {
        val items = listOf(item("a"))
        val verdicts = listOf(VerifyResultDto("a", 0, listOf("good", "good", "bad"), "غامض"))
        val (kept, _) = QuestionVerifier().keep(items, verdicts)
        assertTrue(kept.isEmpty())
    }

    @Test
    fun `rejects when verifier says question is ambiguous`() {
        val items = listOf(item("a"))
        val verdicts = listOf(VerifyResultDto("a", -1, listOf("weak", "weak", "weak"), "غامض"))
        val (kept, _) = QuestionVerifier().keep(items, verdicts)
        assertTrue(kept.isEmpty())
    }
}
