package com.miweight.ui

import com.miweight.data.MeasurementEntity
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

internal enum class ReportPeriod { Week, Month }

internal data class ReportWindow(
    val period: ReportPeriod,
    val start: LocalDate,
    val end: LocalDate,
    val through: LocalDate,
)

internal const val COMPARE_EMPTY = "对照期数据不足"
internal const val COMPARE_FEW = "有效天数不足 3 天"
internal const val UNTIL_TODAY = "截至今天"
internal const val REPORT_DATE_INVALID = "报告日期无效，返回后重选"

internal data class PeriodReport(
    val metric: Metric,
    val window: ReportWindow,
    val comparison: ReportWindow,
    val validDays: Int,
    val validCount: Int,
    val dayAverage: Double?,
    val high: Double?,
    val low: Double?,
    val previousValidDays: Int,
    val previousValidCount: Int,
    val previousDayAverage: Double?,
    val delta: Double?,
    val comparisonNote: String?,
    val basis: String,
)

internal fun periodBounds(period: ReportPeriod, day: LocalDate): Pair<LocalDate, LocalDate> = when (period) {
    ReportPeriod.Week -> {
        val start = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        start to start.plusDays(6)
    }
    ReportPeriod.Month -> {
        val start = day.withDayOfMonth(1)
        start to start.plusMonths(1).minusDays(1)
    }
}

internal fun defaultWindow(period: ReportPeriod, today: LocalDate): ReportWindow {
    val bounds = runCatching { periodBounds(period, today) }.getOrNull()
        ?: return ReportWindow(period, today, today, today)
    val (start, end) = bounds
    if (today >= end) return ReportWindow(period, start, end, end)
    val anchor = runCatching { start.minusDays(1) }.getOrNull()
        ?: return ReportWindow(period, start, end, minOf(end, today))
    val chosen = runCatching { periodBounds(period, anchor) }.getOrNull() ?: (start to end)
    return ReportWindow(period, chosen.first, chosen.second, chosen.second)
}

internal fun periodLabel(window: ReportWindow): String? = if (window.through < window.end) UNTIL_TODAY else null

internal fun pageWindow(window: ReportWindow, pages: Int, today: LocalDate): ReportWindow? {
    if (pages == 0) return window
    var current = window
    val step = if (pages > 0) 1 else -1
    repeat(abs(pages)) {
        current = shiftWindow(current, step, today) ?: return null
    }
    return current
}

private fun shiftWindow(window: ReportWindow, step: Int, today: LocalDate): ReportWindow? {
    val anchor = runCatching {
        if (step > 0) window.end.plusDays(1) else window.start.minusDays(1)
    }.getOrNull() ?: return null
    val (start, end) = runCatching { periodBounds(window.period, anchor) }.getOrNull() ?: return null
    if (start.isAfter(today)) return null
    return ReportWindow(window.period, start, end, minOf(end, today))
}

internal fun canCompare(window: ReportWindow): Boolean {
    val anchor = runCatching { window.start.minusDays(1) }.getOrNull() ?: return false
    return runCatching { periodBounds(window.period, anchor) }.isSuccess
}

internal fun comparisonWindow(window: ReportWindow): ReportWindow {
    val anchor = runCatching { window.start.minusDays(1) }.getOrNull()
        ?: return ReportWindow(window.period, window.start, window.start, window.start)
    val (start, end) = runCatching { periodBounds(window.period, anchor) }.getOrElse {
        return ReportWindow(window.period, window.start, window.start, window.start)
    }
    if (window.through >= window.end) return ReportWindow(window.period, start, end, end)
    val elapsed = ChronoUnit.DAYS.between(window.start, window.through) + 1
    val candidate = runCatching { start.plusDays(elapsed - 1) }.getOrNull() ?: end
    return ReportWindow(window.period, start, end, minOf(candidate, end))
}

internal fun buildReport(
    rows: List<MeasurementEntity>,
    range: ReportWindow,
    metric: Metric,
    part: DayPart?,
    now: Instant,
    zone: ZoneId,
): PeriodReport {
    val comparison = comparisonWindow(range).takeIf { canCompare(range) }
    val current = dailyStats(rows, metric, part, range.start, range.through, now, zone)
    val previous = if (comparison == null) {
        DailySeries(emptyList(), 0, null, null)
    } else {
        dailyStats(rows, metric, part, comparison.start, comparison.through, now, zone)
    }
    return reportFrom(metric, range, comparison, current, previous)
}

internal data class ReportBundle(
    val window: ReportWindow,
    val reports: Map<Metric, PeriodReport>,
    val series: Map<Metric, DailySeries>,
    val rows: List<MeasurementEntity>,
    val now: Instant,
    val zone: ZoneId,
)

internal fun aggregateReports(
    rows: List<MeasurementEntity>,
    range: ReportWindow,
    part: DayPart?,
    now: Instant,
    zone: ZoneId,
): ReportBundle {
    val comparison = comparisonWindow(range).takeIf { canCompare(range) }
    val from = comparison?.start ?: range.start
    val to = maxOf(range.through, comparison?.through ?: range.through)
    val warmup = runCatching { minOf(from, range.start).minusDays(6) }.getOrDefault(LocalDate.MIN)
    val grouped = groupDays(rows, Metric.entries, part, warmup, to, now, zone)
    val series = Metric.entries.associateWith { seriesFrom(grouped.getValue(it), range.start, range.through) }
    val reports = Metric.entries.associateWith { metric ->
        val previous = if (comparison == null) {
            DailySeries(emptyList(), 0, null, null)
        } else {
            seriesFrom(grouped.getValue(metric), comparison.start, comparison.through)
        }
        reportFrom(metric, range, comparison, series.getValue(metric), previous)
    }
    return ReportBundle(range, reports, series, rows, now, zone)
}

private fun reportFrom(
    metric: Metric,
    range: ReportWindow,
    comparison: ReportWindow?,
    current: DailySeries,
    previous: DailySeries,
): PeriodReport {
    val currentMean = current.dayAverage
    val previousMean = previous.dayAverage
    val delta = if (
        comparison != null && current.points.size >= 3 && previous.points.size >= 3 &&
        currentMean != null && previousMean != null
    ) {
        BigDecimal(currentMean.toString()).subtract(BigDecimal(previousMean.toString())).toStatDouble()
    } else {
        null
    }
    return PeriodReport(
        metric = metric,
        window = range,
        comparison = comparison ?: range,
        validDays = current.points.size,
        validCount = current.recordCount,
        dayAverage = currentMean,
        high = current.points.maxOfOrNull { it.average },
        low = current.points.minOfOrNull { it.average },
        previousValidDays = previous.points.size,
        previousValidCount = previous.recordCount,
        previousDayAverage = previousMean,
        delta = delta,
        comparisonNote = when {
            comparison == null -> REPORT_DATE_INVALID
            previous.points.isEmpty() -> COMPARE_EMPTY
            current.points.size < 3 || previous.points.size < 3 -> COMPARE_FEW
            else -> null
        },
        basis = DAY_BASIS,
    )
}

internal fun periodSampleLine(report: PeriodReport): String =
    "本期 ${report.validDays} 天、${report.validCount} 条；对照期 ${report.previousValidDays} 天、${report.previousValidCount} 条"

internal fun comparisonLine(report: PeriodReport): String = when {
    report.delta != null -> "较对照期 ${deltaText(report.metric, report.delta)}"
    report.comparisonNote != null -> report.comparisonNote
    else -> "环比 —"
}

internal fun millisUntilNextLocalDay(now: Instant, zone: ZoneId): Long {
    val nextDate = runCatching { now.atZone(zone).toLocalDate().plusDays(1) }.getOrNull() ?: return 86_400_000L
    val wait = Duration.between(now, nextDate.atStartOfDay(zone).toInstant())
    return wait.toMillis().coerceAtLeast(1L)
}

internal fun previousWeekStart(today: LocalDate): LocalDate =
    today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusDays(7)

internal fun lastWeekLine(
    rows: List<MeasurementEntity>,
    today: LocalDate,
    now: Instant,
    zone: ZoneId,
): String? {
    val start = previousWeekStart(today)
    val days = dailyStats(rows, Metric.Weight, null, start, start.plusDays(6), now, zone).points.size
    return if (days == 0) null else "上周 $days 天有记录"
}

internal fun deltaText(metric: Metric, delta: Double?): String {
    if (delta == null) return "—"
    val unit = if (metric == Metric.Fat || metric == Metric.Water) "个百分点" else metric.unit
    return "${delta.signedPlain(metric.decimals)} $unit"
}
