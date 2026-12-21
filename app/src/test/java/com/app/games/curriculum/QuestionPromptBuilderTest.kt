package com.app.games.curriculum

import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionPromptBuilderTest {

    private val unit = UnitRef(
        unitId = "prep1_english_t1_u1",
        gradeId = "prep1", gradeTitle = "الصف الأول الإعدادي",
        subjectId = "ENGLISH", subjectTitle = "اللغة الإنجليزية",
        term = 1, number = 1, title = "Life in a Digital World",
        bookUrl = "", unitsSource = "moe-toc"
    )

    private val scope = UnitScope(
        unitId = unit.unitId,
        title = unit.title,
        vocabulary = listOf(VocabItem("go online", "يتصل بالإنترنت"), VocabItem("log in", "يسجل الدخول")),
        rules = listOf(RuleItem("Present simple", "نستخدمه للعادات والحقائق")),
        facts = listOf("Unit 1 talks about life with technology")
    )

    @Test
    fun `prompt carries unit scope and limits`() {
        val prompt = QuestionPromptBuilder.build(unit, scope, StageKind.VOCAB, GradeBand.PREP, 8, listOf("سؤال قديم"))
        assertTrue(prompt.contains("Life in a Digital World"))
        assertTrue(prompt.contains("voc:0"))
        assertTrue(prompt.contains("8"))
        assertTrue(prompt.contains("سؤال قديم"))
        assertTrue(prompt.contains("sourceRef"))
    }

    @Test
    fun `english unit asks for foreign language questions`() {
        val prompt = QuestionPromptBuilder.build(unit, scope, StageKind.GRAMMAR, GradeBand.PREP, 6)
        assertTrue(prompt.contains("بالإنجليزية"))
    }

    @Test
    fun `verification prompt hides the answer key`() {
        val item = PackItem(
            id = "x1", prompt = "Choose the meaning of go online",
            options = listOf("يتصل بالإنترنت", "يسجل الخروج", "يغلق الجهاز"),
            correctIndex = 0, explanation = "go online = يتصل بالإنترنت", sourceRef = "voc:0"
        )
        val prompt = QuestionPromptBuilder.verificationPrompt(listOf(item), scope, GradeBand.PREP)
        assertTrue(prompt.contains("مفتاح الإجابة مخفي"))
        assertTrue(prompt.contains("x1"))
        assertTrue(!prompt.contains("correctIndex"))
    }
}
