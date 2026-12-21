package com.miweight.ui

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class StreakTest {
    private val today = LocalDate.of(2026, 1, 2)
    @Test fun uniqueDaysAcrossYears() {
        val days = listOf(today, today, today.minusDays(1), today.minusDays(2), today.plusDays(1))
        assertEquals(Streak(2, 3, 3), streak(days, today))
        assertEquals(Streak(1, 3, 3), streak(days, today, YearMonth.of(2025, 12)))
    }

    @Test fun yesterdayAndGaps() {
        val old = (3L..6L).map(today::minusDays)
        assertEquals(Streak(0, 0, 4), streak(old, today))
        assertEquals(Streak(1, 1, 4), streak(old + today.minusDays(1), today))
        assertEquals(Streak(1, 1, 4), streak(old + today, today))
        assertEquals(Streak(0, 0, 0), streak(emptyList(), today))
    }
}
