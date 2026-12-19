package com.miweight.data

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalTest {
    private val today = LocalDate.of(2026, 6, 1)
    private val loss = Goal(startAt = 1_700_000_000_000, startCentiKg = 8000, targetCentiKg = 7500, deadlineEpochDay = null)
    private val gain = Goal(startAt = 1_700_000_000_000, startCentiKg = 6000, targetCentiKg = 6500, deadlineEpochDay = null)

    @Test
    fun lossFrom80To75At78IsFortyPercentAndThreeKg() {
        val progress = loss.progress(7800, today)
        assertEquals(40, progress.percent)
        assertEquals(BigDecimal("0.40"), progress.fraction)
        assertEquals(BigDecimal("3.00"), progress.remainingKg)
        assertFalse(progress.reached)
        assertEquals("距目标 3.00 kg", progress.label)
        assertEquals("进度 40%", progress.barDescription)
    }

    @Test
    fun gainFrom60To65At66IsComplete() {
        val progress = gain.progress(6600, today)
        assertEquals(100, progress.percent)
        assertEquals(BigDecimal("1.00"), progress.fraction)
        assertEquals(BigDecimal("0.00"), progress.remainingKg)
        assertTrue(progress.reached)
        assertEquals(GOAL_REACHED, progress.label)
        assertEquals(0, progress.remainingKg!!.signum())
    }

    @Test
    fun movingAwayFromLossTargetClampsToZeroAndKeepsFullGap() {
        val progress = loss.progress(8100, today)
        assertEquals(0, progress.percent)
        assertEquals(BigDecimal("0.00"), progress.fraction)
        assertEquals(BigDecimal("6.00"), progress.remainingKg)
        assertFalse(progress.reached)
        assertEquals("距目标 6.00 kg", progress.label)
    }

    @Test
    fun fallingBackBelowGainTargetShowsTheGapAgain() {
        val progress = gain.progress(6400, today)
        assertEquals(80, progress.percent)
        assertEquals(BigDecimal("1.00"), progress.remainingKg)
        assertFalse(progress.reached)
        assertEquals("距目标 1.00 kg", progress.label)
        assertNull(progress.deadlineHint)
    }

    @Test
    fun deadlineOnTheSetDayIsNotExpired() {
        val goal = loss.copy(deadlineEpochDay = today.toEpochDay())
        val progress = goal.progress(7800, today)
        assertFalse(progress.expired)
        assertNull(progress.deadlineHint)
    }

    @Test
    fun pastDeadlineOnlyAsksToAdjustTheDate() {
        val goal = loss.copy(deadlineEpochDay = today.toEpochDay())
        val progress = goal.progress(7800, today.plusDays(1))
        assertTrue(progress.expired)
        assertFalse(progress.reached)
        assertEquals(GOAL_ADJUST_DATE, progress.deadlineHint)
        assertFalse(progress.deadlineHint!!.contains("每天"))
        assertEquals("距目标 3.00 kg", progress.label)
        val reached = goal.progress(7500, today.plusDays(1))
        assertTrue(reached.reached)
        assertNull(reached.deadlineHint)
    }

    @Test
    fun deletingEveryReadingKeepsTheStartAndClearsProgress() {
        val progress = loss.progress(null, today)
        assertNull(progress.percent)
        assertNull(progress.fraction)
        assertNull(progress.remainingKg)
        assertFalse(progress.reached)
        assertEquals(GOAL_NO_CURRENT, progress.label)
        assertEquals(GOAL_NO_CURRENT, progress.barDescription)
        assertEquals(8000, loss.startCentiKg)
        assertEquals(7500, loss.targetCentiKg)
    }

    @Test
    fun nearTargetKeepsAGapAndDoesNotShowFullProgress() {
        val progress = loss.progress(7501, today)
        assertFalse(progress.reached)
        assertTrue(progress.percent!! < 100)
        assertEquals(BigDecimal("0.01"), progress.remainingKg)
        assertEquals("距目标 0.01 kg", progress.label)
        assertEquals("进度 ${progress.percent}%", progress.barDescription)
        assertFalse(progress.barDescription.contains("100"))
    }

    @Test
    fun unreadableDeadlineDoesNotCrashProgress() {
        val progress = loss.copy(deadlineEpochDay = Long.MAX_VALUE).progress(7800, today)
        assertEquals(40, progress.percent)
        assertFalse(progress.reached)
        assertEquals(GOAL_DATE_INVALID, progress.deadlineHint)
        assertEquals("距目标 3.00 kg", progress.label)
    }

    @Test
    fun percentUsesHalfUpAtTheThirdOfACentiSpan() {
        val goal = Goal(startAt = 0, startCentiKg = 6000, targetCentiKg = 6003, deadlineEpochDay = null)
        val progress = goal.progress(6002, today)
        assertEquals(67, progress.percent)
        assertEquals(BigDecimal("0.67"), progress.fraction)
        assertEquals(BigDecimal("0.01"), progress.remainingKg)
    }

    @Test
    fun targetAcceptsCommaAndTwoDecimalsInsideTheRange() {
        assertEquals(7550, parseGoalTarget("75,5", 8000))
        assertEquals(7550, parseGoalTarget("75,50", 8000))
        assertEquals(100, parseGoalTarget("1", 8000))
        assertEquals(100, parseGoalTarget("1.00", 8000))
        assertEquals(25000, parseGoalTarget("250", 8000))
        assertEquals(25000, parseGoalTarget("250.00", 8000))
    }

    @Test
    fun targetRejectsExtraPrecisionRangeAndTheStartWeight() {
        val precision = assertThrows(IllegalArgumentException::class.java) { parseGoalTarget("75.001", 8000) }
        assertTrue(precision.message!!.contains("两位"))
        val low = assertThrows(IllegalArgumentException::class.java) { parseGoalTarget("0.99", 8000) }
        assertTrue(low.message!!.contains("1.00"))
        val high = assertThrows(IllegalArgumentException::class.java) { parseGoalTarget("250.01", 8000) }
        assertTrue(high.message!!.contains("250.00"))
        val same = assertThrows(IllegalArgumentException::class.java) { parseGoalTarget("80", 8000) }
        assertTrue(same.message!!.contains("起点"))
        val sameComma = assertThrows(IllegalArgumentException::class.java) { parseGoalTarget("80,00", 8000) }
        assertTrue(sameComma.message!!.contains("起点"))
    }

    @Test
    fun deadlineIsOptionalOrStrictlyAfterTheCreationDay() {
        validateGoalDate(null, today)
        validateGoalDate(today.plusDays(1), today)
        val same = assertThrows(IllegalArgumentException::class.java) { validateGoalDate(today, today) }
        assertTrue(same.message!!.contains("晚于"))
        assertThrows(IllegalArgumentException::class.java) { validateGoalDate(today.minusDays(1), today) }
    }
}
