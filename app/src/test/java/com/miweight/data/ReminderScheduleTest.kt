package com.miweight.data

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class ReminderScheduleTest {
    private val zone = ZoneId.of("America/New_York")
    private fun next(day: DayOfWeek, time: String, now: String) =
        nextOccurrence(ReminderSchedule(setOf(day), LocalTime.parse(time)), Instant.parse(now), zone)

    @Test fun strictlyFuture() {
        assertEquals(Instant.parse("2026-01-09T13:00:00Z"), next(DayOfWeek.FRIDAY, "08:00", "2026-01-02T13:00:00Z"))
        assertEquals(Instant.parse("2026-01-02T13:00:00Z"), next(DayOfWeek.FRIDAY, "08:00", "2026-01-02T12:59:59Z"))
    }

    @Test fun invalidInputs() {
        assertThrows(IllegalArgumentException::class.java) { ReminderSchedule(emptySet(), LocalTime.NOON) }
        assertThrows(IllegalArgumentException::class.java) {
            ReminderSchedule(setOf(DayOfWeek.MONDAY), LocalTime.of(7, 0, 1))
        }
    }

    @Test fun gapUsesFirstValidMinute() {
        assertEquals(Instant.parse("2026-03-08T07:00:00Z"), next(DayOfWeek.SUNDAY, "02:30", "2026-03-08T05:00:00Z"))
    }

    @Test fun overlapUsesOnlyEarlierOffset() {
        assertEquals(Instant.parse("2026-11-01T05:30:00Z"), next(DayOfWeek.SUNDAY, "01:30", "2026-11-01T04:00:00Z"))
        assertEquals(Instant.parse("2026-11-08T06:30:00Z"), next(DayOfWeek.SUNDAY, "01:30", "2026-11-01T05:31:00Z"))
    }
}
