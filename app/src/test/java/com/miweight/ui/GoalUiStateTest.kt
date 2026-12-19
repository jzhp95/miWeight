package com.miweight.ui

import androidx.lifecycle.SavedStateHandle
import com.miweight.data.GOAL_EMPTY_HISTORY
import com.miweight.data.Goal
import com.miweight.data.MeasurementEntity
import com.miweight.data.ManualMeasurement
import com.miweight.data.firstCurrent
import com.miweight.data.reviewActionLabel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import com.miweight.data.toCentiKg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalUiStateTest {
    private val now = Instant.parse("2026-06-01T00:00:00Z")
    private val zone = ZoneOffset.UTC
    private val manual = reading(id = 1, at = 1_700_000_000_000, kg = 80.0)

    @Test
    fun noHistoryCannotCreate() {
        val form = GoalForm(SavedStateHandle())
        form.bind(null, emptyList(), now, zone)
        val state = form.state()
        assertEquals(GOAL_EMPTY_HISTORY, state.fieldError)
        assertNull(state.latest)
        assertNull(state.original)
        assertFalse(state.canSave)
        assertNull(form.beginSave())
    }

    @Test
    fun threeDecimalsPromptPrecision() {
        val form = open()
        form.editTarget("75.001")
        val state = form.state()
        assertTrue(state.fieldError!!.contains("两位"))
        assertFalse(state.canSave)
        assertNull(form.beginSave())
    }

    @Test
    fun manualEntryThenCreatesFromTheLatestReading() {
        val form = GoalForm(SavedStateHandle())
        form.bind(null, emptyList(), now, zone)
        assertFalse(form.state().canSave)
        form.bind(null, listOf(manual), now, zone)
        form.editTarget("75")
        val state = form.state()
        assertEquals(manual.id, state.latest?.id)
        assertNull(state.fieldError)
        assertTrue(state.canSave)
        val saved = form.beginSave()
        assertEquals(now.toEpochMilli(), saved!!.startAt)
        assertEquals(8000, saved.startCentiKg)
        assertEquals(7500, saved.targetCentiKg)
        assertEquals(1, saved.id)
    }

    @Test
    fun failedSaveKeepsTheDraftAndRetrySucceedsOnce() {
        val form = open()
        val deadline = LocalDate.of(2026, 6, 4).toEpochDay()
        form.editTarget("75,5")
        form.editDeadline(deadline)
        val started = form.beginSave()
        assertEquals(7550, started!!.targetCentiKg)
        assertEquals(GoalSaveState.Saving, form.state().saveState)
        assertNull(form.beginSave())
        form.fail("保存失败，请重试")
        assertEquals("75,5", form.state().draft.targetText)
        assertEquals(deadline, form.state().draft.deadlineEpochDay)
        assertEquals(GoalSaveState.Failed, form.state().saveState)
        assertTrue(form.state().operationError!!.contains("保存失败"))
        assertNull(form.state().fieldError)
        assertTrue(form.state().canSave)
        val retry = form.beginSave()
        assertEquals(7550, retry!!.targetCentiKg)
        form.succeed()
        assertEquals(GoalSaveState.Saved, form.state().saveState)
        assertTrue(form.consumeSaved())
        assertFalse(form.consumeSaved())
    }

    @Test
    fun anOlderBackfillDoesNotChangeTheCurrentReading() {
        val newest = reading(id = 2, at = 1_750_000_000_000, kg = 78.0)
        val older = reading(id = 3, at = 1_700_000_000_000, kg = 90.0)
        val form = GoalForm(SavedStateHandle())
        form.bind(null, listOf(older, newest), now, zone)
        assertEquals(2L, form.state().latest?.id)
        val backfill = reading(id = 4, at = 1_720_000_000_000, kg = 60.0)
        val future = reading(id = 5, at = now.toEpochMilli() + 60_000, kg = 50.0)
        val deleted = newest.copy(id = 6, measuredAt = 1_760_000_000_000, weightKg = 40.0, weightNative = 40.0, deletedAt = now.toEpochMilli())
        form.bind(null, listOf(older, newest, backfill, future, deleted), now, zone)
        assertEquals(2L, form.state().latest?.id)
        assertEquals(78.0, form.state().latest?.weightKg ?: 0.0, 0.0)
    }

    @Test
    fun rotationRestoresUnsavedInput() {
        val handle = SavedStateHandle()
        val deadline = LocalDate.of(2026, 7, 1).toEpochDay()
        val first = open(handle)
        first.editTarget("75,50")
        first.editDeadline(deadline)
        val rotated = GoalForm(handle)
        rotated.bind(null, listOf(manual), now, zone)
        assertEquals("75,50", rotated.state().draft.targetText)
        assertEquals(deadline, rotated.state().draft.deadlineEpochDay)
        assertEquals(7550, rotated.beginSave()!!.targetCentiKg)
    }

    @Test
    fun weighingWhileEditingKeepsTheDraftAndAsksForReview() {
        val form = open()
        form.editTarget("75")
        val heavier = reading(id = 8, at = 1_750_000_000_000, kg = 81.0)
        form.bind(null, listOf(manual, heavier), now, zone)
        assertEquals("75", form.state().draft.targetText)
        assertTrue(form.state().needsReview)
        assertFalse(form.state().canSave)
        assertNull(form.beginSave())
        form.acknowledgeLatest()
        assertFalse(form.state().needsReview)
        val saved = form.beginSave()
        assertEquals(8100, saved!!.startCentiKg)
        assertEquals(7500, saved.targetCentiKg)
    }

    @Test
    fun editingKeepsTheOriginalStartWhenTheLatestReadingChanges() {
        val existing = Goal(startAt = 1_700_000_000_000, startCentiKg = 8000, targetCentiKg = 7500)
        val handle = SavedStateHandle()
        val form = GoalForm(handle)
        form.bind(existing, listOf(manual), now, zone)
        assertEquals("75.00", form.state().draft.targetText)
        assertEquals("进度 0%", form.state().progress?.barDescription)
        form.editTarget("74")
        val cleared = GoalForm(handle)
        cleared.bind(existing, listOf(manual), now, zone)
        assertEquals("74", cleared.state().draft.targetText)
        val heavier = reading(id = 8, at = 1_750_000_000_000, kg = 81.0)
        cleared.bind(existing, listOf(manual, heavier), now, zone)
        assertEquals("74", cleared.state().draft.targetText)
        assertTrue(cleared.state().needsReview)
        cleared.acknowledgeLatest()
        val saved = cleared.beginSave()
        assertEquals(existing.startAt, saved!!.startAt)
        assertEquals(8000, saved.startCentiKg)
        assertEquals(7400, saved.targetCentiKg)
        val wrongWay = open()
        wrongWay.bind(existing, listOf(manual), now, zone)
        wrongWay.editTarget("85")
        assertNull(wrongWay.beginSave())
        assertTrue(wrongWay.state().operationError!!.contains("结束"))
        assertEquals(existing, wrongWay.end(confirmed = false))
        assertNull(wrongWay.end(confirmed = true))
    }

    @Test
    fun deletingReadingsKeepsTheGoalAndClearsProgress() {
        val existing = Goal(startAt = 1_700_000_000_000, startCentiKg = 8000, targetCentiKg = 7500)
        val form = GoalForm(SavedStateHandle())
        form.bind(existing, emptyList(), now, zone)
        assertEquals(existing, form.state().original)
        assertNull(form.state().latest)
        assertEquals("暂无记录", form.state().progress?.label)
        assertEquals("暂无记录", form.state().progress?.barDescription)
    }

    @Test
    fun failureLeavesTheSaveButtonEnabledAndEndFailureStaysVisible() {
        val form = open()
        form.editTarget("75")
        assertNotNull(form.beginSave())
        form.fail("保存失败，请重试")
        assertTrue(form.state().canSave)
        assertNotNull(form.beginSave())
        val existing = Goal(startAt = 1_700_000_000_000, startCentiKg = 8000, targetCentiKg = 7500)
        val detail = GoalForm(SavedStateHandle())
        detail.bind(existing, listOf(manual), now, zone)
        detail.fail("结束失败，请重试")
        assertTrue(detail.state().operationError!!.contains("结束失败"))
        assertEquals(existing, detail.state().original)
        assertFalse(detail.state().needsReview)
    }

    @Test
    fun recreatedFormRequiresReviewWhenTheLatestReadingChanged() {
        val handle = SavedStateHandle()
        val first = open(handle)
        first.editTarget("75")
        val second = reading(id = 2, at = now.toEpochMilli(), kg = 79.0)
        val reopened = GoalForm(handle)
        reopened.bind(null, listOf(manual, second), now, zone)
        assertEquals("75", reopened.state().draft.targetText)
        assertTrue(reopened.state().needsReview)
        assertFalse(reopened.state().canSave)
        assertEquals("核对最新体重 79.00 kg", reviewActionLabel(reopened.state().latest?.weightKg?.toCentiKg()))
        reopened.acknowledgeLatest()
        assertFalse(reopened.state().needsReview)
        assertEquals(7900, reopened.beginSave()!!.startCentiKg)
    }

    @Test
    fun endingClearsTheDraftAndCancelRestoresTheOriginal() {
        val existing = Goal(startAt = 1_700_000_000_000, startCentiKg = 8000, targetCentiKg = 7500, deadlineEpochDay = LocalDate.of(2026, 7, 1).toEpochDay())
        val form = GoalForm(SavedStateHandle())
        form.bind(existing, listOf(manual), now, zone)
        form.editTarget("74")
        form.editDeadline(LocalDate.of(2026, 8, 1).toEpochDay())
        form.cancelEdit()
        assertEquals("75.00", form.state().draft.targetText)
        assertEquals(existing.deadlineEpochDay, form.state().draft.deadlineEpochDay)
        form.editTarget("74")
        form.bind(null, listOf(manual), now, zone)
        assertTrue(form.state().draft.targetText.isEmpty())
        assertNull(form.state().draft.deadlineEpochDay)
    }

    @Test
    fun saveClockMovesTheCreationDayAndAFirstReadingDoesNotNeedReview() {
        val opened = Instant.parse("2026-06-01T23:59:55Z")
        val form = GoalForm(SavedStateHandle())
        form.bind(null, emptyList(), opened, zone)
        form.bind(null, listOf(manual), opened, zone)
        form.editTarget("75")
        form.editDeadline(LocalDate.of(2026, 6, 2).toEpochDay())
        assertTrue(form.state().canSave)
        form.advanceClock(opened.plusSeconds(10), zone)
        assertFalse(form.state().canSave)
        assertTrue(form.state().fieldError!!.contains("晚于"))
        assertNull(form.beginSave())
    }

    @Test
    fun sameWeightWithAnotherIdOrADeletionRequiresReview() {
        val form = open()
        form.editTarget("75")
        val sameWeight = manual.copy(id = 9, dedupKey = "other-9")
        form.bind(null, listOf(sameWeight), now, zone)
        assertTrue(form.state().needsReview)
        form.acknowledgeLatest()
        assertFalse(form.state().needsReview)
        form.bind(null, emptyList(), now, zone)
        assertTrue(form.state().needsReview)
        form.acknowledgeLatest()
        val arrived = reading(id = 10, at = now.toEpochMilli() - 1_000, kg = 77.0)
        form.bind(null, listOf(arrived), now, zone)
        assertTrue(form.state().needsReview)
    }

    @Test
    fun sortedHistoryStopsAtTheFirstNonFutureRow() {
        val future = reading(id = 3, at = now.toEpochMilli() + 5_000, kg = 90.0)
        val deleted = reading(id = 4, at = now.toEpochMilli() - 500, kg = 10.0).copy(deletedAt = 1L)
        val newest = reading(id = 2, at = now.toEpochMilli() - 1_000, kg = 79.0)
        val older = reading(id = 1, at = now.toEpochMilli() - 9_000, kg = 80.0)
        assertEquals(2L, firstCurrent(listOf(future, deleted, newest, older), now.toEpochMilli())?.id)
    }

    private fun open(handle: SavedStateHandle = SavedStateHandle()) = GoalForm(handle).also {
        it.bind(null, listOf(manual), now, zone)
    }
}

private fun reading(id: Long, at: Long, kg: Double) = MeasurementEntity(
    id = id,
    dedupKey = "manual|$at|$id",
    recordedAt = at,
    measuredAt = at,
    scaleTimeValid = false,
    deviceAddress = "",
    deviceName = "",
    source = ManualMeasurement.SOURCE,
    rssi = null,
    weightKg = kg,
    weightNative = kg,
    weightRaw = 0,
    unit = "KG",
    impedance = null,
    stabilized = false,
    control0 = 0,
    control1 = 0,
    rawHex = "",
)
