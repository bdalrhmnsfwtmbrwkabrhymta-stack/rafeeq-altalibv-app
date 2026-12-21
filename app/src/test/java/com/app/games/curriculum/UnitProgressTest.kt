package com.app.games.curriculum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitProgressTest {

    @Test
    fun `three stars for a clean run`() {
        assertEquals(3, UnitProgress.starsForRun(victory = true, wrongAnswers = 0))
        assertEquals(2, UnitProgress.starsForRun(victory = true, wrongAnswers = 1))
        assertEquals(1, UnitProgress.starsForRun(victory = true, wrongAnswers = 4))
        assertEquals(0, UnitProgress.starsForRun(victory = false, wrongAnswers = 0))
    }

    @Test
    fun `only first stage unlocked at start`() {
        val p = UnitProgress("u1")
        assertTrue(p.isUnlocked(1))
        assertFalse(p.isUnlocked(2))
    }

    @Test
    fun `completing a stage unlocks the next`() {
        val p = UnitProgress.applyRun(UnitProgress("u1"), 1, victory = true, correct = 6, wrong = 0, score = 900)
        assertEquals(3, p.starsFor(1))
        assertTrue(p.isUnlocked(2))
        assertFalse(p.isUnlocked(3))
    }

    @Test
    fun `replaying worse does not remove stars`() {
        val first = UnitProgress.applyRun(UnitProgress("u1"), 1, true, 6, 0, 900)
        val second = UnitProgress.applyRun(first, 1, true, 3, 3, 200)
        assertEquals(3, second.starsFor(1))
    }

    @Test
    fun `mastery moves toward recent accuracy`() {
        val p = UnitProgress.applyRun(
            UnitProgress("u1"), 2, true, 5, 1, 500,
            skills = mapOf("vocab" to true, "grammar" to false)
        )
        assertTrue((p.mastery["vocab"] ?: 0f) > 0.5f)
        assertTrue((p.mastery["grammar"] ?: 1f) < 0.5f)
    }

    @Test
    fun `mastery percent stays within bounds`() {
        var p = UnitProgress("u1")
        (1..6).forEach { stage ->
            p = UnitProgress.applyRun(p, stage, true, 8, 0, 1000)
        }
        assertEquals(6 * 3, p.unitStars())
        assertTrue(p.masteryPercent() in 0..100)
        assertTrue(p.masteryPercent() > 50)
    }
}
