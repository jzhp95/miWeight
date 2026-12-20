package com.miweight.ui

import com.miweight.data.ManualMeasurement
import com.miweight.data.MeasurementMapper
import com.miweight.data.UserProfile
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class JournalDataTest {
    private val today = LocalDate.of(2024, 3, 1)
    private val zone = ZoneId.systemDefault()

    private fun row(daysAgo: Long, hour: Int, kg: Double) =
        ManualMeasurement.parse(
            kg.toString(), today.minusDays(daysAgo).atTime(hour, 0),
            today.plusDays(3).atStartOfDay(zone).toInstant(), zone,
        ).let { MeasurementMapper.toManualEntity(it, UserProfile(), it.measuredAtMillis).copy(id = it.measuredAtMillis) }

    @Test
    fun sevenDaysIncludesTodayAndOnlySixPreviousDays() {
        val result = listOf(row(-1, 10, 90.0), row(0, 0, 65.0), row(6, 0, 67.0), row(7, 23, 74.0))
            .trend(Metric.Weight, Period.Week, today)
        assertEquals(listOf(67.0, 65.0), result.points.map { it.value })
        assertEquals(-2.0, result.change!!, 0.0)
        assertEquals(66.0, result.average!!, 0.0)
    }

    @Test
    fun sameSlotUsesNewestPointButSummaryIncludesEveryWeighing() {
        val rows = listOf(row(0, 12, 70.0), row(0, 11, 68.0), row(0, 8, 66.0))
        val result = rows.trend(Metric.Weight, Period.All, today)
        assertEquals(today, result.start)
        assertEquals(listOf(68.0, 70.0), result.points.map { it.value })
        assertEquals(66.0, result.low!!, 0.0)
        assertEquals(70.0, result.high!!, 0.0)
        assertEquals(68.0, result.average!!, 0.0)
        val morning = rows.trend(Metric.Weight, Period.Month, today, DayPart.Morning)
        assertEquals(67.0, morning.average!!, 0.0)
        assertEquals(2.0, morning.change!!, 0.0)
        assertNull(rows.trend(Metric.Weight, Period.Month, today, DayPart.Evening).change)
    }

    @Test
    fun missingCompositionIsNeverZeroOrAnInventedChange() {
        val rows = listOf(row(0, 12, 70.0), row(1, 8, 68.0).copy(bodyFat = 22.0))
        val result = rows.trend(Metric.Fat, Period.Year, today)
        assertEquals(22.0, result.average!!, 0.0)
        assertNull(result.change)
        assertTrue(rows.trend(Metric.Water, Period.Quarter, today).points.isEmpty())
        assertNull(rows.trend(Metric.Muscle, Period.Week, today).average)
        assertNull(emptyList<com.miweight.data.MeasurementEntity>().trend(Metric.Weight, Period.All, today).change)
    }

    @Test
    fun calendarBoundariesUseLocalDaysAcrossLeapDay() {
        assertEquals(LocalDate.of(2024, 2, 1), Period.Month.start(today, today))
        assertEquals(LocalDate.of(2023, 12, 3), Period.Quarter.start(today, today))
        assertEquals(LocalDate.of(2023, 3, 2), Period.Year.start(today, today))
        assertEquals(LocalDate.of(2024, 2, 29), row(1, 23, 72.0).measuredAt.localDay())
    }

    @Test
    fun sameDayFutureReadingStaysOutOfBothViews() {
        val zone = ZoneId.of("Asia/Shanghai")
        val today = LocalDate.of(2024, 3, 10)
        val clock = Instant.parse("2024-03-10T12:00:00Z")
        val morning = row(0, 8, 70.0).copy(
            measuredAt = today.atTime(8, 0).atZone(zone).toInstant().toEpochMilli(),
            weightKg = 70.0,
        )
        val later = morning.copy(id = morning.id + 1, dedupKey = "future", measuredAt = clock.toEpochMilli() + 1_000, weightKg = 90.0)
        val rows = listOf(later, morning)
        val trend = rows.trend(Metric.Weight, Period.Week, today, now = clock, zone = zone)
        assertEquals(70.0, trend.average!!, 0.0)
        assertEquals(listOf(70.0), trend.points.map { it.value })
        assertNull(trend.change)
        val daily = dailyStats(rows, Metric.Weight, null, today.minusDays(6), today, clock, zone)
        assertEquals(70.0, daily.dayAverage!!, 0.0)
        val justSaved = morning.copy(id = 3, dedupKey = "just", measuredAt = clock.toEpochMilli() + 1_000, weightKg = 71.0)
        assertNull(listOf(justSaved).trend(Metric.Weight, Period.Week, today, now = clock, zone = zone).average)
        val wall = clock.plusMillis(2_000)
        assertEquals(wall, readingTime(wall, zone).toInstant())
        assertEquals(71.0, listOf(justSaved).trend(Metric.Weight, Period.Week, today, now = readingTime(wall, zone).toInstant(), zone = zone).average!!, 0.0)
        assertEquals(71.0, dailyStats(listOf(justSaved), Metric.Weight, null, today, today, readingTime(wall, zone).toInstant(), zone).dayAverage!!, 0.0)
    }
}
