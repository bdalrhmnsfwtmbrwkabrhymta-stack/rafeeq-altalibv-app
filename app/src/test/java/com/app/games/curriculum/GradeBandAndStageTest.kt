package com.app.games.curriculum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GradeBandAndStageTest {

    @Test
    fun `prep grades map to prep band`() {
        assertEquals(GradeBand.PREP, GradeBands.forGrade("prep1"))
        assertEquals(GradeBand.PREP, GradeBands.forGrade("prep3"))
    }

    @Test
    fun `secondary grades map to sec band`() {
        assertEquals(GradeBand.SEC, GradeBands.forGrade("sec2"))
    }

    @Test
    fun `prep band is stricter on length`() {
        assertTrue(GradeBand.PREP.maxPromptWords < GradeBand.SEC.maxPromptWords)
        assertTrue(GradeBand.PREP.maxOptionWords <= GradeBand.SEC.maxOptionWords)
    }

    @Test
    fun `six stages per unit and last is boss`() {
        assertEquals(6, StageKind.STAGES_PER_UNIT)
        assertTrue(StageKind.forIndex(6).boss)
        assertFalse(StageKind.forIndex(3).boss)
    }

    @Test
    fun `boss stage has five gates`() {
        assertEquals(5, StageKind.BOSS.questionCount)
    }
}
