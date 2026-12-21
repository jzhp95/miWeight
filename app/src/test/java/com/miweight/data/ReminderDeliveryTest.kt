package com.miweight.data

import java.time.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ReminderDeliveryTest {
    private val due = Instant.parse("2026-01-02T08:00:00Z")
    private val plan = ReminderSchedule(setOf(DayOfWeek.FRIDAY), LocalTime.of(8, 0))
    private var state = ReminderState(plan, 12, null)
    private val jobs = mutableListOf<Instant>()
    private var notifications = 0

    private fun receive(token: Long = 12, now: Instant = due, recorded: Boolean? = false, allowed: Boolean = true) {
        runBlocking {
            deliverReminder(state, token, due, now, ZoneOffset.UTC,
                schedule = { jobs.add(it) }, recorded = { recorded },
                mark = { state = state.copy(handled = it) },
                notify = { if (!allowed) throw SecurityException() else notifications++ })
        }
    }

    @Test fun onceAndRescheduled() {
        receive(now = due.plusSeconds(60))
        receive()
        assertEquals(1, notifications)
        assertEquals(due.plus(Duration.ofDays(7)), jobs.last())
    }

    @Test fun yesterdayEarlyOrStaleNeverDeliver() {
        receive(token = 11)
        receive(now = due.minusSeconds(1))
        receive(now = due.plus(Duration.ofDays(1)))
        assertEquals(0, notifications)
        assertNull(state.handled)
    }

    @Test fun recordedThenDeletedDoesNotReplay() {
        receive(recorded = true)
        receive(recorded = false)
        assertEquals(0, notifications)
        assertTrue(jobs.isNotEmpty())
    }

    @Test fun permissionOrStorageUnavailableAndDeletion() {
        receive(recorded = null)
        assertEquals(0, notifications)
        state = state.copy(handled = null)
        receive(allowed = false)
        assertEquals(0, notifications)
        assertTrue(jobs.isNotEmpty())
        jobs.clear()
        state = state.replace(null)
        assertEquals(13L, state.generation)
        receive()
        receive(token = 13)
        assertTrue(jobs.isEmpty())
        assertEquals(0, notifications)
    }

    @Test fun replacementRejectsPreviousAlarmEvenIfTimeMatches() {
        state = state.replace(plan)
        receive()
        assertEquals(0, notifications)
        receive(token = state.generation)
        assertEquals(1, notifications)
    }

    @Test fun localTimeOrWeekdayMismatchCannotPost() {
        state = state.copy(plan = plan.copy(time = LocalTime.of(7, 0)))
        receive()
        state = state.copy(plan = plan.copy(days = setOf(DayOfWeek.SATURDAY)))
        receive()
        assertEquals(0, notifications)
        assertNull(state.handled)
        assertEquals(Instant.parse("2026-01-03T08:00:00Z"), jobs.last())
    }

    @Test fun failureToMarkDoesNotPostButKeepsNextAlarm() {
        assertThrows(java.io.IOException::class.java) {
            runBlocking {
                deliverReminder(state, 12, due, due, ZoneOffset.UTC,
                    schedule = { jobs.add(it) }, recorded = { false },
                    mark = { throw java.io.IOException() }, notify = { notifications++ })
            }
        }
        assertEquals(0, notifications)
        assertEquals(due.plus(Duration.ofDays(7)), jobs.single())
    }
}
