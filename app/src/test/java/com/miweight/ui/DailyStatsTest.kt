package com.miweight.ui

import com.miweight.data.MeasurementEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class DailyStatsTest {
    private val shanghai = ZoneId.of("Asia/Shanghai")
    private val now = Instant.parse("2026-01-08T04:00:00Z")
    private val jan5 = LocalDate.of(2026, 1, 5)
    private val jan6 = LocalDate.of(2026, 1, 6)
    private val jan7 = LocalDate.of(2026, 1, 7)

    @Test
    fun sameDayAveragesAndSmoothAppearsOnTheThirdDay() {
        val rows = listOf(
            weigh(1, jan5, 8, 0, 70.0, fat = 20.0),
            weigh(2, jan5, 20, 0, 74.0),
            weigh(3, jan6, 8, 0, 71.0, fat = 21.0),
            weigh(4, jan7, 8, 0, 73.0, fat = 22.0),
        )
        val series = dailyStats(rows, Metric.Weight, null, jan5, jan7, now, shanghai)
        assertEquals(listOf(72.0, 71.0, 73.0), series.points.map { it.average })
        assertEquals(listOf(null, null, 72.0), series.points.map { it.smooth })
        assertEquals(listOf(2, 1, 1), series.points.map { it.count })
        assertEquals(4, series.recordCount)
        assertEquals(72.0, series.recordAverage!!, 0.0)
        assertEquals(72.0, series.dayAverage!!, 0.0)
    }

    @Test
    fun morningAndEveningSplitAtNoon() {
        val morning = weigh(1, jan5, 11, 59, 70.0)
        val evening = weigh(2, jan5, 12, 0, 74.0)
        assertEquals(DayPart.Morning, morning.measuredAt.dayPart(shanghai))
        assertEquals(DayPart.Evening, evening.measuredAt.dayPart(shanghai))
        val rows = listOf(morning, evening, weigh(3, jan6, 8, 0, 71.0), weigh(4, jan7, 8, 0, 73.0))
        val am = dailyStats(rows, Metric.Weight, DayPart.Morning, jan5, jan7, now, shanghai)
        val pm = dailyStats(rows, Metric.Weight, DayPart.Evening, jan5, jan7, now, shanghai)
        assertEquals(listOf(70.0, 71.0, 73.0), am.points.map { it.average })
        assertEquals(listOf(74.0), pm.points.map { it.average })
    }

    @Test
    fun daylightSavingStillGroupsByLocalDate() {
        val newYork = ZoneId.of("America/New_York")
        val day = LocalDate.of(2026, 3, 8)
        val before = day.atTime(1, 30).atZone(newYork).toInstant()
        val after = day.atTime(3, 30).atZone(newYork).toInstant()
        assertTrue(after.toEpochMilli() - before.toEpochMilli() != 86_400_000L)
        val clock = after.plusSeconds(60)
        val series = dailyStats(
            listOf(weighAt(1, before, 70.0), weighAt(2, after, 74.0)),
            Metric.Weight, null, day, day, clock, newYork,
        )
        assertEquals(listOf(day), series.points.map { it.date })
        assertEquals(72.0, series.points.single().average, 0.0)
        assertEquals(2, series.recordCount)
    }

    @Test
    fun softDeleteFutureAndNonFiniteStayOut() {
        val clock = jan7.atTime(8, 30).atZone(shanghai).toInstant()
        val rows = listOf(
            weigh(1, jan5, 8, 0, 70.0),
            weigh(2, jan5, 20, 0, 74.0, deleted = true),
            weigh(3, jan6, 8, 0, 71.0),
            weigh(4, jan7, 8, 0, 73.0),
            weigh(5, jan7, 8, 15, Double.NaN),
            weigh(6, jan7, 9, 0, 99.0),
            weigh(7, jan7, 8, 10, Double.POSITIVE_INFINITY),
        )
        val series = dailyStats(rows, Metric.Weight, null, jan5, jan7, clock, shanghai)
        assertEquals(3, series.recordCount)
        assertEquals("71.33", series.dayAverage!!.roundedPlain(2))
        assertEquals(listOf(70.0, 71.0, 73.0), series.points.map { it.average })
    }

    @Test
    fun recordMeanAndDayMeanStayDistinct() {
        val rows = listOf(
            weigh(1, jan5, 8, 0, 70.0),
            weigh(2, jan5, 8, 30, 76.0),
            weigh(3, jan5, 20, 0, 74.0),
            weigh(4, jan6, 8, 0, 71.0),
            weigh(5, jan7, 8, 0, 73.0),
        )
        val series = dailyStats(rows, Metric.Weight, null, jan5, jan7, now, shanghai)
        assertEquals("72.80", series.recordAverage!!.roundedPlain(2))
        assertEquals("72.44", series.dayAverage!!.roundedPlain(2))
        assertEquals("按记录", RECORD_BASIS)
        assertEquals("按天", DAY_BASIS)
    }

    @Test
    fun warmupFeedsSmoothWithoutEnteringTheRangeAverages() {
        val series = dailyStats(
            listOf(
                weigh(1, jan5, 8, 0, 70.0),
                weigh(2, jan5, 20, 0, 74.0),
                weigh(3, jan6, 8, 0, 71.0),
                weigh(4, jan7, 8, 0, 73.0),
            ),
            Metric.Weight, null, jan7, jan7, now, shanghai,
        )
        assertEquals(1, series.points.size)
        assertEquals(73.0, series.points.single().average, 0.0)
        assertEquals(72.0, series.points.single().smooth!!, 0.0)
        assertEquals(1, series.recordCount)
        assertEquals(73.0, series.recordAverage!!, 0.0)
        assertEquals(73.0, series.dayAverage!!, 0.0)
    }

    @Test
    fun gapsStayEmptyAndBreakTheLine() {
        val jan8 = LocalDate.of(2026, 1, 8)
        val later = Instant.parse("2026-01-09T00:00:00Z")
        val series = dailyStats(
            listOf(weigh(1, jan5, 8, 0, 70.0), weigh(2, jan6, 8, 0, 71.0), weigh(3, jan8, 8, 0, 73.0)),
            Metric.Weight, null, jan5, jan8, later, shanghai,
        )
        assertEquals(listOf(jan5, jan6, jan8), series.points.map { it.date })
        assertEquals(listOf(2, 1), dailySegments(series.points).map { it.size })
    }

    @Test
    fun halfUpDayMeanKeepsTheHundredth() {
        val rows = listOf(weigh(1, jan5, 8, 0, 70.07), weigh(2, jan5, 9, 0, 70.08))
        val series = dailyStats(rows, Metric.Weight, null, jan5, jan5, now, shanghai)
        assertEquals("70.08", series.points.single().average.roundedPlain(2))
        assertEquals("70.08", series.dayAverage!!.roundedPlain(2))
        assertEquals("70.08", series.recordAverage!!.roundedPlain(2))
        val across = dailyStats(
            listOf(weigh(1, jan5, 8, 0, 70.01), weigh(2, jan6, 8, 0, 70.02), weigh(3, jan7, 8, 0, 70.03)),
            Metric.Weight, null, jan5, jan7, now, shanghai,
        )
        assertEquals("70.02", across.dayAverage!!.roundedPlain(2))
    }

    @Test
    fun outputRoundingDropsNegativeZero() {
        assertEquals("0.00", (-0.0).roundedPlain(2))
        assertEquals("71.33", (214.0 / 3.0).roundedPlain(2))
        assertEquals("+1.0", 1.0.signedPlain(1))
    }

    @Test
    fun groupingUsesMeasuredAtInTheGivenZone() {
        val utc = ZoneId.of("UTC")
        val at = jan6.atTime(0, 30).atZone(shanghai).toInstant()
        val row = weighAt(1, at, 70.0).copy(recordedAt = jan7.atStartOfDay(shanghai).toInstant().toEpochMilli())
        assertEquals(jan6, row.measuredAt.localDay(shanghai))
        assertEquals(jan5, row.measuredAt.localDay(utc))
        val byMeasure = dailyStats(listOf(row), Metric.Weight, null, jan6, jan6, now, shanghai)
        val byUtc = dailyStats(listOf(row), Metric.Weight, null, jan5, jan5, now, utc)
        val byRecorded = dailyStats(listOf(row), Metric.Weight, null, jan7, jan7, now, shanghai)
        assertEquals(listOf(jan6), byMeasure.points.map { it.date })
        assertEquals(listOf(jan5), byUtc.points.map { it.date })
        assertTrue(byRecorded.points.isEmpty())
    }

    private fun weigh(
        id: Long,
        date: LocalDate,
        hour: Int,
        minute: Int,
        kg: Double,
        fat: Double? = null,
        deleted: Boolean = false,
    ): MeasurementEntity {
        val at = date.atTime(hour, minute).atZone(shanghai).toInstant()
        return weighAt(id, at, kg, fat, deleted)
    }

    private fun weighAt(
        id: Long,
        at: Instant,
        kg: Double,
        fat: Double? = null,
        deleted: Boolean = false,
    ) = MeasurementEntity(
        id = id,
        dedupKey = "daily|$id",
        recordedAt = at.toEpochMilli(),
        measuredAt = at.toEpochMilli(),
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
        bodyFat = fat,
        deletedAt = if (deleted) 1L else null,
    )
}
