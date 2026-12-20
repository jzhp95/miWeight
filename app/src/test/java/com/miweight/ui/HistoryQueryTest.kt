package com.miweight.ui

import com.miweight.data.ManualMeasurement
import com.miweight.data.MeasurementEntity
import com.miweight.data.RecordOrigin
import com.miweight.data.RecordTag
import com.miweight.data.RecordTags
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryQueryTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun literalKeywordAndInclusiveDatesKeepOrder() {
        assertEquals(250L, HISTORY_QUERY_DEBOUNCE_MS)
        val special = row("2026-01-02T23:59:59", 1, note = "100%_it's")
        val plain = row("2026-01-02T08:00:00", 2, note = "100")
        val quote = row("2026-01-03T23:59:59", 4, note = "it's")
        val before = row("2026-01-01T23:59:59", 3, note = "100%_it's")
        val after = row("2026-01-04T00:00:00", 5, note = "100%_it's")
        val rows = listOf(after, before, plain, special, quote)
        val ranged = rows.filterHistory(HistoryQuery(LocalDate.of(2026, 1, 2), LocalDate.of(2026, 1, 3)), zone)
        assertEquals(listOf(4L, 1L, 2L), ranged.map { it.id })
        assertEquals(listOf(1L, 3L, 5L), rows.filterHistory(HistoryQuery(keyword = "%"), zone).map { it.id }.sorted())
        assertEquals(listOf(1L, 3L, 5L), rows.filterHistory(HistoryQuery(keyword = "_"), zone).map { it.id }.sorted())
        assertEquals(listOf(1L, 3L, 4L, 5L), rows.filterHistory(HistoryQuery(keyword = "'"), zone).map { it.id }.sorted())
        assertTrue(rows.filterHistory(HistoryQuery(keyword = "%"), zone).none { it.id == 2L })
        val hello = row("2026-01-02T09:00:00", 8, note = "Hello")
        assertEquals(listOf(8L), listOf(hello).filterHistory(HistoryQuery(keyword = " hello "), zone).map { it.id })
        val named = row("2026-01-02T09:00:00", 9, note = null).copy(deviceName = "Hello")
        assertTrue(listOf(named).filterHistory(HistoryQuery(keyword = "hello"), zone).isEmpty())
        val sameTime = listOf(row("2026-01-02T10:00:00", 1), row("2026-01-02T10:00:00", 9))
        assertEquals(listOf(9L, 1L), sameTime.filterHistory(HistoryQuery(), zone).map { it.id })
    }

    @Test
    fun reversedRangeIsNotAppliedAndTrashStaysOut() {
        val kept = row("2026-01-02T10:00:00", 2, note = "保留")
        val removed = kept.copy(id = 3, deletedAt = 1_700_000_000_000, dedupKey = "trash")
        val gate = HistoryResults()
        val token = gate.begin(HistoryQuery())!!
        assertTrue(gate.publish(token, listOf(removed, kept).filterHistory(HistoryQuery(), zone)))
        assertEquals(listOf(2L), gate.rows.map { it.id })
        assertNull(gate.begin(HistoryQuery(from = LocalDate.of(2026, 2, 1), to = LocalDate.of(2026, 1, 1))))
        assertEquals(HistoryQuery(), gate.query)
        assertEquals(listOf(2L), gate.rows.map { it.id })
        val stale = gate.begin(HistoryQuery(keyword = "旧"))!!
        val newer = gate.begin(HistoryQuery(keyword = "新"))!!
        assertFalse(gate.publish(stale, listOf(kept.copy(note = "旧"))))
        assertEquals(listOf(2L), gate.rows.map { it.id })
        val fresh = row("2026-01-03T10:00:00", 7, note = "新")
        assertTrue(gate.publish(newer, listOf(fresh)))
        assertEquals(listOf(7L), gate.rows.map { it.id })
        assertEquals("2 条", exportCountLine(2))
    }

    @Test
    fun filtersIntersectAndResetRestoresActiveRows() {
        val match = row(
            "2026-01-02T08:30:00",
            4,
            note = "晨间",
            mask = RecordTags.mask(RecordTag.Fasting, RecordTag.AfterExercise),
            fat = 20.0,
            source = ManualMeasurement.SOURCE,
            deviceName = "",
        )
        val evening = match.copy(id = 5, measuredAt = at("2026-01-02T20:00:00"), dedupKey = "evening")
        val csv = match.copy(id = 6, deviceName = "CSV 导入", dedupKey = "csv")
        val missingTag = match.copy(id = 7, tagsMask = RecordTags.mask(RecordTag.Fasting), dedupKey = "tag")
        val noFat = match.copy(id = 8, bodyFat = null, dedupKey = "fat")
        val otherDay = match.copy(id = 9, measuredAt = at("2026-01-05T08:00:00"), dedupKey = "day")
        val deleted = match.copy(id = 10, deletedAt = 5L, dedupKey = "gone")
        val rows = listOf(deleted, otherDay, noFat, missingTag, csv, evening, match)
        val query = HistoryQuery(
            from = LocalDate.of(2026, 1, 2),
            to = LocalDate.of(2026, 1, 2),
            part = DayPart.Morning,
            origin = RecordOrigin.Manual,
            requiredMask = RecordTags.mask(RecordTag.Fasting, RecordTag.AfterExercise),
            keyword = "晨",
            hasFat = true,
        )
        assertEquals(listOf(4L), rows.filterHistory(query, zone).map { it.id })
        assertEquals(listOf(9L, 5L, 8L, 7L, 6L, 4L), rows.filterHistory(HistoryQuery(), zone).map { it.id })
        assertEquals(listOf(8L), rows.filterHistory(query.copy(hasFat = false), zone).map { it.id })
        assertEquals(listOf(8L), rows.filterHistory(HistoryQuery(hasFat = false, origin = RecordOrigin.Manual, part = DayPart.Morning), zone).map { it.id })
    }

    private fun at(local: String) =
        LocalDateTime.parse(local).atZone(zone).toInstant().toEpochMilli()

    private fun row(
        local: String,
        id: Long,
        note: String? = null,
        mask: Int = 0,
        fat: Double? = null,
        source: String = "实时称重",
        deviceName: String = "体脂秤",
    ) = MeasurementEntity(
        id = id,
        dedupKey = "row|$id",
        recordedAt = at(local),
        measuredAt = at(local),
        scaleTimeValid = false,
        deviceAddress = "",
        deviceName = deviceName,
        source = source,
        rssi = null,
        weightKg = 70.0,
        weightNative = 70.0,
        weightRaw = 0,
        unit = "KG",
        impedance = null,
        stabilized = false,
        control0 = 0,
        control1 = 0,
        rawHex = "",
        note = note,
        bodyFat = fat,
        tagsMask = mask,
    )
}
