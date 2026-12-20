package com.miweight.ui

import com.miweight.data.MeasurementEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class PeriodReportTest {
    private val shanghai = ZoneId.of("Asia/Shanghai")
    private val now = Instant.parse("2026-01-12T04:00:00Z")

    @Test
    fun weekContainingNewYearStartsOnThePreviousMonday() {
        val bounds = periodBounds(ReportPeriod.Week, LocalDate.of(2026, 1, 1))
        assertEquals(LocalDate.of(2025, 12, 29), bounds.first)
        assertEquals(LocalDate.of(2026, 1, 4), bounds.second)
    }

    @Test
    fun defaultWindowIsTheLatestCompletePeriod() {
        val thursday = LocalDate.of(2026, 1, 1)
        val openWeek = defaultWindow(ReportPeriod.Week, thursday)
        assertEquals(LocalDate.of(2025, 12, 22), openWeek.start)
        assertEquals(LocalDate.of(2025, 12, 28), openWeek.through)
        assertNull(periodLabel(openWeek))

        val sunday = LocalDate.of(2026, 1, 4)
        val closedWeek = defaultWindow(ReportPeriod.Week, sunday)
        assertEquals(LocalDate.of(2025, 12, 29), closedWeek.start)
        assertEquals(LocalDate.of(2026, 1, 4), closedWeek.through)

        val midMarch = LocalDate.of(2024, 3, 15)
        val previousMonth = defaultWindow(ReportPeriod.Month, midMarch)
        assertEquals(LocalDate.of(2024, 2, 1), previousMonth.start)
        assertEquals(LocalDate.of(2024, 2, 29), previousMonth.through)

        val monthEnd = defaultWindow(ReportPeriod.Month, LocalDate.of(2024, 3, 31))
        assertEquals(LocalDate.of(2024, 3, 1), monthEnd.start)
        assertEquals(LocalDate.of(2024, 3, 31), monthEnd.through)
    }

    @Test
    fun pagingCanOpenTheUnfinishedPeriodAndStopsBeforeTheFuture() {
        val today = LocalDate.of(2026, 1, 7)
        val complete = defaultWindow(ReportPeriod.Week, today)
        val current = pageWindow(complete, 1, today)
        assertEquals(LocalDate.of(2026, 1, 5), current!!.start)
        assertEquals(LocalDate.of(2026, 1, 11), current.end)
        assertEquals(LocalDate.of(2026, 1, 7), current.through)
        assertEquals(UNTIL_TODAY, periodLabel(current))
        assertNull(pageWindow(current, 1, today))
        assertEquals(complete, pageWindow(current, -1, today))
    }

    @Test
    fun completeMonthUsesTheWholePreviousMonth() {
        val march = ReportWindow(
            ReportPeriod.Month,
            LocalDate.of(2024, 3, 1),
            LocalDate.of(2024, 3, 31),
            LocalDate.of(2024, 3, 31),
        )
        val february = comparisonWindow(march)!!
        assertEquals(LocalDate.of(2024, 2, 1), february.start)
        assertEquals(LocalDate.of(2024, 2, 29), february.through)

        val leapFebruary = ReportWindow(
            ReportPeriod.Month,
            LocalDate.of(2024, 2, 1),
            LocalDate.of(2024, 2, 29),
            LocalDate.of(2024, 2, 29),
        )
        val january = comparisonWindow(leapFebruary)!!
        assertEquals(LocalDate.of(2024, 1, 1), january.start)
        assertEquals(LocalDate.of(2024, 1, 31), january.through)
        assertEquals(LocalDate.of(2024, 1, 31), january.end)

        val plainFebruary = ReportWindow(
            ReportPeriod.Month,
            LocalDate.of(2025, 2, 1),
            LocalDate.of(2025, 2, 28),
            LocalDate.of(2025, 2, 28),
        )
        assertEquals(LocalDate.of(2025, 1, 31), comparisonWindow(plainFebruary)!!.through)
        val april = ReportWindow(
            ReportPeriod.Month,
            LocalDate.of(2024, 4, 1),
            LocalDate.of(2024, 4, 30),
            LocalDate.of(2024, 4, 30),
        )
        assertEquals(LocalDate.of(2024, 3, 31), comparisonWindow(april)!!.through)

        val rows = listOf(1, 2, 31).map { weigh(it.toLong(), LocalDate.of(2024, 1, it), 70.0) } +
            (1..3).map { weigh(40L + it, LocalDate.of(2024, 2, it), 71.0) }
        val report = buildReport(rows, leapFebruary, Metric.Weight, null, now, shanghai)
        assertEquals(3, report.previousValidCount)
        assertEquals(3, report.validCount)
        assertEquals(1.0, report.delta!!, 0.0001)
        assertEquals("+1.00 kg", deltaText(Metric.Weight, report.delta))

        val mid = march.copy(through = LocalDate.of(2024, 3, 15))
        assertEquals(LocalDate.of(2024, 2, 15), comparisonWindow(mid)!!.through)
        assertEquals(UNTIL_TODAY, periodLabel(mid))
        val openMarch = pageWindow(leapFebruary, 1, LocalDate.of(2024, 3, 10))!!
        assertEquals(LocalDate.of(2024, 3, 10), openMarch.through)
        assertEquals(LocalDate.of(2024, 2, 10), comparisonWindow(openMarch)!!.through)
    }

    @Test
    fun fatDeltaUsesPercentagePointsAndEmptyComparisonSaysSo() {
        val current = ReportWindow(
            ReportPeriod.Week,
            LocalDate.of(2026, 1, 5),
            LocalDate.of(2026, 1, 11),
            LocalDate.of(2026, 1, 11),
        )
        val rows = listOf(
            weigh(1, LocalDate.of(2025, 12, 29), 70.0, 20.0),
            weigh(2, LocalDate.of(2025, 12, 30), 70.0, 20.0),
            weigh(3, LocalDate.of(2025, 12, 31), 70.0, 20.0),
            weigh(4, LocalDate.of(2026, 1, 5), 70.0, 21.0),
            weigh(5, LocalDate.of(2026, 1, 6), 70.0, 21.0),
            weigh(6, LocalDate.of(2026, 1, 7), 70.0, 21.0),
        )
        val report = buildReport(rows, current, Metric.Fat, null, now, shanghai)
        assertEquals(3, report.validDays)
        assertEquals(3, report.validCount)
        assertEquals(21.0, report.dayAverage!!, 0.0)
        assertEquals(21.0, report.high!!, 0.0)
        assertEquals(21.0, report.low!!, 0.0)
        assertEquals(3, report.previousValidDays)
        assertEquals(1.0, report.delta!!, 0.0)
        assertEquals("+1.0 个百分点", deltaText(Metric.Fat, report.delta))
        assertEquals("+1.0 个百分点", deltaText(Metric.Water, 1.0))
        assertNull(report.comparisonNote)
        assertEquals(DAY_BASIS, report.basis)

        val noPrior = buildReport(rows.takeLast(3), current, Metric.Fat, null, now, shanghai)
        assertEquals(3, noPrior.validDays)
        assertEquals(0, noPrior.previousValidDays)
        assertNull(noPrior.delta)
        assertEquals(COMPARE_EMPTY, noPrior.comparisonNote)
    }

    @Test
    fun fewerThanThreeDaysHidesDeltaButKeepsCounts() {
        val current = ReportWindow(
            ReportPeriod.Week,
            LocalDate.of(2026, 1, 5),
            LocalDate.of(2026, 1, 11),
            LocalDate.of(2026, 1, 11),
        )
        val rows = listOf(
            weigh(1, LocalDate.of(2025, 12, 29), 70.0, 20.0),
            weigh(2, LocalDate.of(2025, 12, 30), 70.0, 20.0),
            weigh(3, LocalDate.of(2026, 1, 5), 70.0, 21.0),
            weigh(4, LocalDate.of(2026, 1, 6), 70.0, 21.0),
        )
        val shortCurrent = buildReport(rows, current, Metric.Fat, null, now, shanghai)
        assertEquals(2, shortCurrent.validDays)
        assertEquals(2, shortCurrent.previousValidDays)
        assertNull(shortCurrent.delta)
        assertEquals(COMPARE_FEW, shortCurrent.comparisonNote)
        assertEquals("有效天数不足 3 天", comparisonLine(shortCurrent))
        assertEquals("本期 2 天、2 条；对照期 2 天、2 条", periodSampleLine(shortCurrent))

        val shortPrevious = buildReport(rows.drop(1), current, Metric.Weight, null, now, shanghai)
        assertEquals(2, shortPrevious.validDays)
        assertEquals(1, shortPrevious.previousValidDays)
        assertEquals(2, shortPrevious.validCount)
        assertEquals(1, shortPrevious.previousValidCount)
        assertNull(shortPrevious.delta)
        assertEquals(COMPARE_FEW, shortPrevious.comparisonNote)
        assertEquals("本期 2 天、2 条；对照期 1 天、1 条", periodSampleLine(shortPrevious))
    }

    @Test
    fun weightDeltaStaysInKilogramsAndStopsAtThrough() {
        val today = LocalDate.of(2026, 1, 7)
        val window = ReportWindow(ReportPeriod.Week, LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 11), today)
        val rows = listOf(
            weigh(1, LocalDate.of(2025, 12, 29), 70.0),
            weigh(2, LocalDate.of(2025, 12, 30), 70.0),
            weigh(3, LocalDate.of(2025, 12, 31), 70.0),
            weigh(4, LocalDate.of(2026, 1, 5), 71.0),
            weigh(5, LocalDate.of(2026, 1, 6), 71.0),
            weigh(6, LocalDate.of(2026, 1, 7), 71.0),
            weigh(7, LocalDate.of(2026, 1, 8), 90.0),
        )
        val report = buildReport(rows, window, Metric.Weight, null, now, shanghai)
        assertEquals(3, report.validDays)
        assertEquals(3, report.validCount)
        assertEquals("+1.00 kg", deltaText(Metric.Weight, report.delta))
        assertEquals(false, deltaText(Metric.Weight, report.delta).contains("上升"))
    }

    @Test
    fun savedCursorOverridesTheRouteAndRejectsGarbage() {
        val today = LocalDate.of(2026, 1, 7)
        val savedStart = LocalDate.of(2026, 1, 5).toEpochDay()
        val routeStart = LocalDate.of(2025, 12, 29).toEpochDay()
        val saved = resolveReportWindow("Week", savedStart, "Week", routeStart, today)
        assertEquals(LocalDate.of(2026, 1, 5), saved!!.start)
        assertEquals(today, saved.through)
        assertNull(resolveReportWindow("Year", savedStart, null, null, today))
        assertNull(resolveReportWindow("Week", LocalDate.of(2026, 1, 6).toEpochDay(), null, null, today))
        assertNull(resolveReportWindow("Week", LocalDate.of(2026, 1, 12).toEpochDay(), null, null, today))
        assertNull(resolveReportWindow("Month", LocalDate.of(2026, 1, 2).toEpochDay(), null, null, today))
        val month = resolveReportWindow(null, null, "Month", LocalDate.of(2026, 1, 1).toEpochDay(), today)
        assertEquals(LocalDate.of(2026, 1, 1), month!!.start)
        assertEquals(today, month.through)
    }

    @Test
    fun signedDayComparisonKeepsHundredths() {
        val current = ReportWindow(
            ReportPeriod.Week,
            LocalDate.of(2026, 1, 5),
            LocalDate.of(2026, 1, 11),
            LocalDate.of(2026, 1, 11),
        )
        val rows = listOf(
            weigh(1, LocalDate.of(2025, 12, 29), 70.10),
            weigh(2, LocalDate.of(2025, 12, 30), 70.10),
            weigh(3, LocalDate.of(2025, 12, 31), 70.10),
            weigh(4, LocalDate.of(2026, 1, 5), 70.07),
            weigh(5, LocalDate.of(2026, 1, 6), 70.07),
            weigh(6, LocalDate.of(2026, 1, 7), 70.07),
        )
        val down = buildReport(rows, current, Metric.Weight, null, now, shanghai)
        assertEquals("-0.03 kg", deltaText(Metric.Weight, down.delta))
        val up = buildReport(
            rows.map { row -> row.copy(weightKg = if (row.weightKg == 70.10) 70.07 else 70.10) },
            current, Metric.Weight, null, now, shanghai,
        )
        assertEquals("+0.03 kg", deltaText(Metric.Weight, up.delta))
        val bundled = aggregateReports(rows, current, null, now, shanghai).reports.getValue(Metric.Weight)
        assertTrue(down.sameTotals(bundled))
    }

    @Test
    fun calendarEdgeRejectsTheRouteAndDoesNotThrow() {
        val today = LocalDate.of(2024, 2, 1)
        assertNull(resolveReportWindow(null, null, "Month", LocalDate.MIN.toEpochDay(), today))
        assertNull(resolveReportWindow(null, null, "Week", LocalDate.MAX.toEpochDay(), today))
        assertEquals(REPORT_DATE_INVALID, "报告日期无效，返回后重选")
        val earliest = ReportWindow(
            ReportPeriod.Month,
            LocalDate.MIN,
            LocalDate.MIN.plusMonths(1).minusDays(1),
            LocalDate.MIN,
        )
        assertNull(pageWindow(earliest, -1, today))
        buildReport(emptyList(), earliest, Metric.Weight, null, now, shanghai)
        defaultWindow(ReportPeriod.Month, LocalDate.MIN)
        val lastMonth = ReportWindow(ReportPeriod.Month, LocalDate.MAX.withDayOfMonth(1), LocalDate.MAX, LocalDate.MAX)
        assertNull(pageWindow(lastMonth, 1, LocalDate.MAX))
    }

    private fun PeriodReport.sameTotals(other: PeriodReport): Boolean =
        validDays == other.validDays && validCount == other.validCount &&
            previousValidDays == other.previousValidDays && previousValidCount == other.previousValidCount &&
            delta == other.delta && comparison == other.comparison

    private fun weigh(id: Long, date: LocalDate, kg: Double, fat: Double? = null) = MeasurementEntity(
        id = id,
        dedupKey = "report|$id",
        recordedAt = date.atTime(8, 0).atZone(shanghai).toInstant().toEpochMilli(),
        measuredAt = date.atTime(8, 0).atZone(shanghai).toInstant().toEpochMilli(),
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
    )
}
