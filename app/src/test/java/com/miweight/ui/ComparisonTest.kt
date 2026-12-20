package com.miweight.ui

import com.miweight.data.MeasurementEntity
import com.miweight.data.RecordTags
import com.miweight.data.RecordTag
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComparisonTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val note = "SENTINEL_NOTE_9f3a"
    private val address = "AA:BB:SENTINEL:ADDR"
    private val name = "SENTINEL_NAME"

    @Test
    fun eitherOrderUsesTimeThenIdAndFatDeltaIsOnePoint() {
        val earlier = row(1, "2026-01-02T08:00:00", 70.0, fat = 20.0, impedance = 500)
        val later = row(2, "2026-01-09T08:00:00", 71.0, fat = 19.0, impedance = 480)
        val forward = compareRecords(earlier, later)
        val reverse = compareRecords(later, earlier)
        assertEquals(forward.lines, reverse.lines)
        assertEquals(1L, reverse.earlier.id)
        assertEquals(2L, reverse.later.id)
        val fat = forward.lines.first { it.label == "体脂" }
        assertEquals("20.0", fat.earlier)
        assertEquals("19.0", fat.later)
        assertEquals("−1.0 个百分点", fat.delta)
        val weight = forward.lines.first { it.label == "体重" }
        assertEquals("70.00", weight.earlier)
        assertEquals("71.00", weight.later)
        assertEquals("+1.00 kg", weight.delta)
        assertEquals(
            listOf("体重", "BMI", "体脂", "水分", "肌肉", "脂肪量", "去脂体重", "基础代谢"),
            forward.lines.map { it.label },
        )
        val sameTime = compareRecords(
            row(9, "2026-01-02T08:00:00", 70.0, fat = 19.0),
            row(1, "2026-01-02T08:00:00", 70.0, fat = 20.0),
        )
        assertEquals(1L, sameTime.earlier.id)
        assertEquals("−1.0 个百分点", sameTime.lines.first { it.label == "体脂" }.delta)
    }

    @Test
    fun missingImpedanceStaysBlankAndShareMatchesPreview() {
        val earlier = row(1, "2026-01-02T08:00:00", 70.0, fat = 20.0, impedance = 500)
        val later = row(2, "2026-01-03T08:00:00", 71.0, fat = null, impedance = null)
        assertNull(later.bodyFat)
        val comparison = compareRecords(earlier, later)
        val fat = comparison.lines.first { it.label == "体脂" }
        assertEquals("20.0", fat.earlier)
        assertEquals("—", fat.later)
        assertEquals("—", fat.delta)
        assertNull(comparison.later.bodyFat)
        val preview = comparisonText(comparison, zone)
        val share = comparisonShare(comparison, zone)
        assertEquals(preview, share.text)
        assertEquals("2026-01-02 至 2026-01-03", preview.lineSequence().drop(1).first())
        assertTrue(preview.contains("各 1 条"))
        assertTrue(preview.contains("−") || preview.contains("—"))
        assertFalse(preview.contains(note))
        assertFalse(preview.contains(address))
        assertFalse(preview.contains(name))
        assertFalse(preview.contains("经期"))
        assertFalse(preview.contains("DEAD"))
        val window = ReportWindow(ReportPeriod.Week, LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 11), LocalDate.of(2026, 1, 11))
        val weight = PeriodReport(
            Metric.Weight, window, window.copy(start = LocalDate.of(2025, 12, 29), end = LocalDate.of(2026, 1, 4), through = LocalDate.of(2026, 1, 4)),
            validDays = 4, validCount = 5, dayAverage = 70.0, high = 71.0, low = 69.0,
            previousValidDays = 3, previousValidCount = 3, previousDayAverage = 69.0, delta = 1.0,
            comparisonNote = null, basis = DAY_BASIS,
        )
        val reportText = reportShareText(window, weight)
        assertEquals(reportText, reportShareText(window, weight))
        assertTrue(reportText.contains("2026-01-05 至 2026-01-11"))
        assertTrue(reportText.contains(periodSampleLine(weight)))
        assertTrue(reportText.contains("kg"))
        assertTrue(reportText.contains("+1.00"))
        assertFalse(reportText.contains(note))
        assertFalse(reportText.contains(address))
        assertFalse(reportText.contains("经期"))
    }

    @Test
    fun selectionCancelsSameIdAndDoesNotReplaceAThird() {
        assertEquals(ComparePick(listOf(4L), null), toggleCompare(emptyList(), 4L))
        assertEquals(ComparePick(emptyList(), null), toggleCompare(listOf(4L), 4L))
        val two = toggleCompare(toggleCompare(emptyList(), 4L).ids, 8L)
        assertEquals(listOf(4L, 8L), two.ids)
        val blocked = toggleCompare(two.ids, 9L)
        assertEquals(listOf(4L, 8L), blocked.ids)
        assertEquals("请先取消一条", blocked.message)
        assertEquals(listOf(8L), retainCompare(listOf(4L, 8L), setOf(8L)))
    }

    private fun row(
        id: Long,
        local: String,
        weight: Double,
        fat: Double? = null,
        impedance: Int? = null,
    ) = MeasurementEntity(
        id = id,
        dedupKey = "cmp|$id",
        recordedAt = millis(local),
        measuredAt = millis(local),
        scaleTimeValid = true,
        deviceAddress = address,
        deviceName = name,
        source = "实时称重",
        rssi = null,
        weightKg = weight,
        weightNative = weight,
        weightRaw = (weight * 200).toInt(),
        unit = "KG",
        impedance = impedance,
        stabilized = true,
        control0 = 0,
        control1 = 0,
        rawHex = "DEAD",
        bodyFat = fat,
        note = note,
        tagsMask = RecordTags.mask(RecordTag.Menstrual),
    )

    private fun millis(local: String) =
        java.time.LocalDateTime.parse(local).atZone(zone).toInstant().toEpochMilli()
}
