package com.miweight.ui

import androidx.lifecycle.SavedStateHandle
import com.miweight.data.*
import java.time.*
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class GoalRecheckTest {
    private val now = Instant.parse("2026-06-01T23:59:55Z")
    private val day = LocalDate.of(2026, 6, 1)
    private val goal = Goal(now.toEpochMilli(), 8000, 7500)
    private val sample = MeasurementMapper.toManualEntity(
        ManualMeasurement.parse("80", day.atTime(8, 0), now, ZoneOffset.UTC), UserProfile(), now.toEpochMilli()
    ).copy(id = 1)
    private fun form() = GoalForm(SavedStateHandle()).apply {
        bind(null, listOf(sample), now, ZoneOffset.UTC)
        editTarget("75")
    }

    @Test
    fun retryButtonAvailableAfterFailure() {
        val f = form()
        assertNotNull(f.beginSave())
        f.fail("保存失败，请重试")
        assertTrue(f.state().canSave)
    }

    @Test
    fun newGoalCannotUseYesterdayForDeadlineCheck() {
        val f = form()
        f.editDeadline(day.plusDays(1).toEpochDay())
        val proposed = f.beginSave()!!
        val ex = assertThrows(IllegalArgumentException::class.java) {
            resolveGoalWrite(null, proposed, sample, now.plusSeconds(10), ZoneOffset.UTC, sample.confirmedReading())
        }
        assertEquals(GOAL_DATE, ex.message)
    }

    @Test
    fun progressDoesNotAnnounceCompletionTooSoon() {
        val p = goal.progress(7501, day)
        assertFalse(p.reached)
        assertTrue(p.percent!! < 100)
    }

    private fun read(g: Goal): Archive {
        val out = ByteArrayOutputStream()
        ArchiveCodec.write(Archive(UserProfile(), listOf(sample), g), out)
        return ArchiveCodec.read(out.toByteArray().inputStream(), now)
    }

    @Test
    fun impossibleDeadlineRejected() {
        assertThrows(IllegalArgumentException::class.java) { read(goal.copy(deadlineEpochDay = Long.MAX_VALUE)) }
    }

    @Test
    fun deadlineBeforeCreationRejected() {
        assertThrows(IllegalArgumentException::class.java) { read(goal.copy(deadlineEpochDay = day.minusDays(5).toEpochDay())) }
    }

    @Test
    fun futureStartRejected() {
        assertThrows(IllegalArgumentException::class.java) { read(goal.copy(startAt = now.plusSeconds(3600).toEpochMilli())) }
    }

    @Test
    fun endClearsDraft() {
        val f = GoalForm(SavedStateHandle())
        f.bind(goal, listOf(sample), now, ZoneOffset.UTC)
        f.bind(null, listOf(sample), now, ZoneOffset.UTC)
        assertTrue(f.state().draft.targetText.isEmpty())
    }

    @Test
    fun requireReviewAfterProcessRecreation() {
        val handle = SavedStateHandle()
        val f = GoalForm(handle)
        f.bind(null, listOf(sample), now, ZoneOffset.UTC)
        f.editTarget("75")
        val second = sample.copy(id = 2, weightKg = 79.0, measuredAt = now.toEpochMilli())
        val reopened = GoalForm(handle)
        reopened.bind(null, listOf(sample, second), now, ZoneOffset.UTC)
        assertTrue(reopened.state().needsReview)
    }

    @Test
    fun validExpiredGoalRoundtrip() {
        val g = goal.copy(startAt = now.minusSeconds(86400 * 10).toEpochMilli(), deadlineEpochDay = day.minusDays(2).toEpochDay())
        assertEquals(g, read(g).goal)
    }

    @Test
    fun invalidStoredGoalSafe() {
        val g = goal.copy(deadlineEpochDay = Long.MAX_VALUE)
        assertNotNull(g.progress(7800, day).deadlineHint)
    }

    @Test
    fun goalMustNotPushAtLimitArchiveOverCap() {
        val rows = List(1024) { sample.copy(id = it + 1L, dedupKey = "k$it", rawHex = "a".repeat(32000)) }
        val base = Archive(UserProfile(), rows)
        val pad = MAX_BYTES - ArchiveCodec.uncompressedSize(base).toInt()
        val full = base.copy(rows = rows.mapIndexed { i, r ->
            val extra = pad / 1024 + if (i < pad % 1024) 1 else 0
            r.copy(rawHex = r.rawHex + "a".repeat(extra))
        })
        assertEquals(MAX_BYTES.toLong(), ArchiveCodec.uncompressedSize(full))
        assertThrows(ArchiveFull::class.java) { ArchiveUsage(full).afterGoal(null, goal) }
    }

    @Test
    fun pickerCanOpenForAcceptedDeadline() {
        val invalid = goal.copy(deadlineEpochDay = LocalDate.MAX.toEpochDay())
        assertThrows(IllegalArgumentException::class.java) { read(invalid) }
        assertNull(epochDayOrNull(invalid.deadlineEpochDay))
        val f = GoalForm(SavedStateHandle())
        f.bind(invalid, listOf(sample), now, ZoneOffset.UTC)
        assertFalse(f.state().canSave)
        f.editDeadline(null)
        assertNotNull(f.beginSave())
    }

    @Test
    fun pickerBoundsAreInclusive() {
        for (date in listOf(LocalDate.of(1900, 1, 1), LocalDate.of(2100, 12, 31))) {
            assertEquals(date, epochDayOrNull(date.toEpochDay()))
            assertNull(epochDayOrNull(date.toEpochDay() + if (date.year == 1900) -1 else 1))
        }
    }

    @Test
    fun unchangedDeadlineCanBeKeptAfterTravel() {
        val g = goal.copy(deadlineEpochDay = day.plusDays(1).toEpochDay())
        val f = GoalForm(SavedStateHandle())
        f.bind(g, listOf(sample), now, ZoneId.of("Asia/Shanghai"))
        f.editTarget("74")
        assertEquals(g.copy(targetCentiKg = 7400), f.beginSave())
    }

    private fun changeZone(check: (ByteArray, Goal) -> Unit) {
        val prior = java.util.TimeZone.getDefault()
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"))
            val g = goal.copy(deadlineEpochDay = day.plusDays(1).toEpochDay())
            val out = ByteArrayOutputStream()
            ArchiveCodec.write(Archive(UserProfile(), listOf(sample), g), out)
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Shanghai"))
            check(out.toByteArray(), g)
        } finally { java.util.TimeZone.setDefault(prior) }
    }

    @Test
    fun backupSurvivesZoneChange() = changeZone { bytes, g ->
        assertEquals(g, ArchiveCodec.read(bytes.inputStream(), now.plusSeconds(86400)).goal)
    }

    @Test
    fun rollbackSurvivesZoneChange() = changeZone { bytes, g ->
        val file = java.io.File.createTempFile("goal", ".gz")
        try {
            file.writeBytes(bytes)
            assertEquals(g, ArchiveCodec.readLocal(file).goal)
        } finally { file.delete() }
    }

    @Test
    fun existingGoalNeedsReviewWhenFirstReadingArrives() {
        val f = GoalForm(SavedStateHandle())
        f.bind(goal, emptyList(), now, ZoneOffset.UTC)
        f.editTarget("74")
        f.bind(goal, listOf(sample), now, ZoneOffset.UTC)
        assertTrue(f.state().needsReview)
        assertNull(f.beginSave())
        f.acknowledgeLatest()
        assertEquals(7400, f.beginSave()!!.targetCentiKg)
    }

    @Test
    fun changedGoalMustNotBeSilentlyOverwritten() {
        val f = GoalForm(SavedStateHandle())
        f.bind(goal, listOf(sample), now, ZoneOffset.UTC)
        f.editTarget("74")
        val changed = goal.copy(targetCentiKg = 7300)
        f.bind(changed, listOf(sample), now, ZoneOffset.UTC)
        assertTrue(f.state().goalChanged)
        assertNull(f.beginSave())
        assertEquals(goal, f.baseline())
        assertThrows(IllegalArgumentException::class.java) {
            resolveGoalWrite(changed, goal.copy(targetCentiKg = 7400), sample, now,
                ZoneOffset.UTC, f.confirmedReading(), f.baseline())
        }
    }

    @Test
    fun conflictSurvivesRecreationUntilReloaded() {
        val handle = SavedStateHandle()
        val f = GoalForm(handle)
        f.bind(goal, listOf(sample), now, ZoneOffset.UTC)
        f.editDeadline(day.plusDays(3).toEpochDay())
        val reopened = GoalForm(handle)
        val changed = goal.copy(targetCentiKg = 7300)
        reopened.bind(changed, listOf(sample), now, ZoneOffset.UTC)
        reopened.editTarget("74")
        reopened.acknowledgeLatest()
        assertNull(reopened.beginSave())
        assertEquals("74", reopened.state().draft.targetText)
        reopened.cancelEdit()
        assertFalse(reopened.state().goalChanged)
        assertEquals("73.00", reopened.state().draft.targetText)
        assertEquals(changed, reopened.beginSave())
    }

    @Test
    fun exportSurvivesZoneChange() = changeZone { _, g ->
        ArchiveCodec.write(Archive(UserProfile(), listOf(sample), g), ByteArrayOutputStream())
    }

    @Test
    fun journalRemainsValid() {
        val dir = java.nio.file.Files.createTempDirectory("journal").toFile()
        val prior = java.util.TimeZone.getDefault()
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"))
            val journal = RestoreJournal(dir)
            journal.publish(Archive(UserProfile(), listOf(sample), goal.copy(deadlineEpochDay = day.plusDays(1).toEpochDay())), false)
            assertTrue(journal.inspect().backupValid)
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Shanghai"))
            val status = journal.inspect()
            assertTrue(status.reason, status.backupValid)
        } finally {
            java.util.TimeZone.setDefault(prior)
            dir.deleteRecursively()
        }
    }

    @Test
    fun changeBeforeFirstKeystrokeRequiresReload() {
        val f = GoalForm(SavedStateHandle())
        f.bind(goal, listOf(sample), now, ZoneOffset.UTC)
        f.startEdit()
        f.bind(goal.copy(targetCentiKg = 7300), listOf(sample), now, ZoneOffset.UTC)
        f.editTarget("74")
        assertTrue(f.state().goalChanged)
        assertNull(f.beginSave())
    }
}
