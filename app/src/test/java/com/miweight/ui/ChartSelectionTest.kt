package com.miweight.ui

import com.miweight.data.MeasurementEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ChartSelectionTest {
    private val shanghai = ZoneId.of("Asia/Shanghai")
    private val now = Instant.parse("2026-02-10T04:00:00Z")

    @Test
    fun emptySingleAndFlatSeriesStayReadable() {
        assertTrue(chartPlot(emptyList()).points.isEmpty())
        val only = chartPlot(listOf(DailyPoint(LocalDate.of(2026, 1, 5), 72.0, 1, null)))
        assertEquals(0.5f, only.points.single().x, 0.001f)
        assertEquals(0.5f, only.points.single().y, 0.001f)
        val flat = chartPlot(
            listOf(
                DailyPoint(LocalDate.of(2026, 1, 5), 70.0, 1, null),
                DailyPoint(LocalDate.of(2026, 1, 6), 70.0, 2, null),
                DailyPoint(LocalDate.of(2026, 1, 7), 70.0, 1, null),
            ),
        )
        assertEquals(69.0, flat.low, 0.0)
        assertEquals(71.0, flat.high, 0.0)
        assertTrue(flat.points.all { kotlin.math.abs(it.y - 0.5f) < 0.001f })
    }

    @Test
    fun monthBoundaryConnectsAdjacentDaysAndBreaksALargerGap() {
        val jan31 = DailyPoint(LocalDate.of(2026, 1, 31), 70.0, 1, 70.0)
        val feb1 = DailyPoint(LocalDate.of(2026, 2, 1), 71.0, 1, 70.5)
        val feb2 = DailyPoint(LocalDate.of(2026, 2, 2), 72.0, 1, 71.0)
        assertEquals(1, dailySegments(listOf(jan31, feb1)).size)
        assertEquals(listOf(1, 1), dailySegments(listOf(jan31, feb2)).map { it.size })
        assertEquals(1, smoothSegments(listOf(jan31, feb1)).size)
        assertEquals(2, smoothSegments(listOf(jan31, feb2)).size)
    }

    @Test
    fun downsampleKeepsEndsExtremaAndTimeOrder() {
        val start = LocalDate.of(2020, 1, 1)
        val points = List(50_000) { index ->
            val value = when (index) {
                0 -> 50.0
                12_345 -> 10.0
                40_000 -> 90.0
                49_999 -> 55.0
                else -> 40.0 + (index % 17)
            }
            DailyPoint(start.plusDays(index.toLong()), value, 1, null)
        }
        val sampled = downsample(points, 120)
        assertEquals(points.first().date, sampled.first().date)
        assertEquals(points.last().date, sampled.last().date)
        assertTrue(sampled.any { it.average == 10.0 })
        assertTrue(sampled.any { it.average == 90.0 })
        assertTrue(sampled.size <= 120 * 2 + 2)
        assertTrue(sampled.size < 1_000)
        assertTrue(sampled.zipWithNext().all { it.first.date < it.second.date })
        assertEquals(points.take(3), downsample(points.take(3), 120))
    }

    @Test
    fun hitTestingUsesEveryRecordThatEnteredTheDay() {
        val start = LocalDate.of(2026, 1, 1)
        val rows = (0 until 5).map { index ->
            weigh(index.toLong() + 1, start.plusDays(index.toLong()), 8, 70.0 + if (index == 4) 5.0 else index.toDouble())
        } + listOf(
            weigh(6, start.plusDays(2), 20, 73.0),
            weigh(7, start.plusDays(2), 9, 1.0, deleted = true),
        )
        val series = dailyStats(rows, Metric.Weight, null, start, start.plusDays(4), now, shanghai)
        val drawn = downsample(series.points, 1)
        assertTrue(drawn.size < series.points.size)
        val omitted = series.points.first { point -> drawn.none { it.date == point.date } }.date
        val hidden = start.plusDays(2)
        val hits = participating(rows, hidden, Metric.Weight, null, now, shanghai)
        assertTrue(participating(rows, omitted, Metric.Weight, null, now, shanghai).isNotEmpty())
        assertEquals(listOf(3L, 6L), hits.map { it.id })
        assertEquals(listOf(72.0, 73.0), hits.map { it.weightKg })
        assertFalse(hits.any { it.deletedAt != null })
    }

    @Test
    fun restoringADeletedRowChangesTheReportCount() {
        val window = ReportWindow(
            ReportPeriod.Week,
            LocalDate.of(2026, 1, 5),
            LocalDate.of(2026, 1, 11),
            LocalDate.of(2026, 1, 7),
        )
        val kept = listOf(
            weigh(1, LocalDate.of(2026, 1, 5), 8, 70.0),
            weigh(2, LocalDate.of(2026, 1, 6), 8, 71.0),
            weigh(3, LocalDate.of(2026, 1, 7), 8, 73.0),
        )
        val deleted = weigh(4, LocalDate.of(2026, 1, 5), 20, 74.0, deleted = true)
        val hidden = buildReport(kept + deleted, window, Metric.Weight, null, now, shanghai)
        val restored = buildReport(kept + deleted.copy(deletedAt = null), window, Metric.Weight, null, now, shanghai)
        assertEquals(3, hidden.validCount)
        assertEquals(4, restored.validCount)
        assertEquals("72.00", restored.dayAverage!!.roundedPlain(2))
    }

    @Test
    fun missingFatDoesNotReuseTheWeightValue() {
        val day = LocalDate.of(2026, 1, 5)
        val rows = listOf(weigh(1, day, 8, 72.0))
        val weight = dailyStats(rows, Metric.Weight, null, day, day, now, shanghai)
        val fat = dailyStats(rows, Metric.Fat, null, day, day, now, shanghai)
        assertEquals("72.00", weight.dayAverage!!.roundedPlain(2))
        assertTrue(fat.points.isEmpty())
        val caption = missingMetricCaption(Metric.Fat)
        assertEquals("没有体脂记录", caption)
        assertFalse(caption.contains("72"))
        assertFalse(caption.contains("0.0"))
    }

    @Test
    fun lastWeekCountsDistinctWeightDaysAndHidesWhenEmpty() {
        val today = LocalDate.of(2026, 1, 7)
        val rows = listOf(
            weigh(1, LocalDate.of(2025, 12, 29), 8, 70.0),
            weigh(2, LocalDate.of(2025, 12, 29), 20, 71.0),
            weigh(3, LocalDate.of(2025, 12, 30), 8, 72.0),
            weigh(4, LocalDate.of(2026, 1, 4), 8, 73.0),
            weigh(5, LocalDate.of(2026, 1, 5), 8, 80.0),
            weigh(6, LocalDate.of(2025, 12, 31), 8, 1.0, deleted = true),
        )
        assertEquals("上周 3 天有记录", lastWeekLine(rows, today, now, shanghai))
        assertNull(lastWeekLine(emptyList(), today, now, shanghai))
        assertEquals(LEGEND_DAILY, "日均（当天全部记录）")
        assertEquals(LEGEND_SMOOTH, "7日均线（至少3个有效日）")
    }

    @Test
    fun continuousEqualDaysStayOneStrokeAfterDownsample() {
        val start = LocalDate.of(2020, 1, 1)
        val all = List(5_000) { DailyPoint(start.plusDays(it.toLong()), 70.0, 1, 70.0) }
        val drawn = dailySegments(all).flatMap { downsample(it, 500) }
        assertEquals(1, dailySegments(drawn).size)
        assertTrue(drawn.size < all.size)
        assertEquals(all.first().date, drawn.first().date)
        assertEquals(all.last().date, drawn.last().date)
        assertTrue(dailySegments(emptyList()).isEmpty())
        val only = DailyPoint(start, 70.0, 1, null)
        assertEquals(listOf(only), downsample(listOf(only), 10))
        assertEquals(1, dailySegments(listOf(only)).size)
    }

    @Test
    fun realGapStaysBrokenAfterDownsample() {
        val jan31 = DailyPoint(LocalDate.of(2026, 1, 31), 70.0, 1, 70.0)
        val feb2 = DailyPoint(LocalDate.of(2026, 2, 2), 72.0, 1, 71.0)
        val drawn = dailySegments(listOf(jan31, feb2)).flatMap { downsample(it, 10) }
        assertEquals(listOf(1, 1), dailySegments(drawn).map { it.size })
    }

    @Test
    fun smoothPeakSurvivesColumnReduction() {
        val start = LocalDate.of(2024, 2, 1)
        val rows = List(500) { index ->
            weigh(index + 1L, start.plusDays(index.toLong()), 8, if (index == 0) 89.0 else 70.0)
        }
        val points = dailyStats(
            rows, Metric.Weight, null, start, start.plusDays(499),
            Instant.parse("2026-01-01T00:00:00Z"), shanghai,
        ).points
        val peak = points.mapNotNull { it.smooth }.max()
        assertTrue(downsample(points, 10).any { it.smooth == peak })
    }

    private fun weigh(
        id: Long,
        date: LocalDate,
        hour: Int,
        kg: Double,
        deleted: Boolean = false,
    ) = MeasurementEntity(
        id = id,
        dedupKey = "chart|$id",
        recordedAt = date.atTime(hour, 0).atZone(shanghai).toInstant().toEpochMilli(),
        measuredAt = date.atTime(hour, 0).atZone(shanghai).toInstant().toEpochMilli(),
        scaleTimeValid = false,
        deviceAddress = "",
        deviceName = "",
        source = "手动补录",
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
        deletedAt = if (deleted) 1L else null,
    )
}
