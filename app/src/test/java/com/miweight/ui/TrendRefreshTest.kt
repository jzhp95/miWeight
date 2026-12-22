package com.miweight.ui

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class TrendRefreshTest {
    @Test fun focusTracksDateAndPartWhenDataChanges() {
        val date = LocalDate.of(2026, 1, 2)
        val rows = listOf(Reading(date, DayPart.Morning, 61.0), Reading(date, DayPart.Evening, 62.0))
        val refreshed = listOf(rows[0].copy(date = date.minusDays(1))) + rows + rows[0].copy(date = date.plusDays(1))
        assertEquals(2, refreshed.focusIndex(date.toEpochDay(), DayPart.Evening))
        assertEquals(3, refreshed.focusIndex(null, null))
        assertEquals(0, rows.take(1).focusIndex(date.toEpochDay(), DayPart.Evening))
    }
}
