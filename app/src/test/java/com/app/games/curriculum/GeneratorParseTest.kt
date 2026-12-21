package com.app.games.curriculum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneratorParseTest {

    @Test
    fun `extracts json from fenced block`() {
        val raw = "```json\n{\"questions\":[]}\n```"
        assertEquals("{\"questions\":[]}", QuestionPackGenerator.extractJson(raw))
    }

    @Test
    fun `parses generated questions`() {
        val raw = """
            {"questions":[
              {"prompt":"Choose the meaning of go online","options":["يتصل بالإنترنت","يسجل الخروج","يغلق الجهاز"],
               "correctIndex":0,"explanation":"go online = يتصل","skill":"vocab","difficulty":"recall","sourceRef":"voc:0","isBoss":false}
            ]}
        """.trimIndent()
        val items = QuestionPackGenerator().parse(raw)
        assertEquals(1, items.size)
        assertEquals(3, items.first().options.size)
        assertEquals("voc:0", items.first().sourceRef)
    }

    @Test
    fun `returns empty on garbage`() {
        assertTrue(QuestionPackGenerator().parse("not json").isEmpty())
    }
}
