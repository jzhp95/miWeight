package com.miweight.ui

import com.miweight.data.MeasurementEntity
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal const val RECORD_BASIS = "按记录"
internal const val DAY_BASIS = "按天"
internal const val LEGEND_DAILY = "日均（当天全部记录）"
internal const val LEGEND_SMOOTH = "7日均线（至少3个有效日）"

internal data class DailyPoint(
    val date: LocalDate,
    val average: Double,
    val count: Int,
    val smooth: Double?,
    // Set on points kept after a continuous segment is thinned, so the stroke is not
    // split again just because the dropped days leave a calendar gap.
    val joined: Boolean = false,
)

private const val STAT_SCALE = 8

internal fun Double.toStatDecimal(): BigDecimal = BigDecimal(toString())

internal fun BigDecimal.toStatDouble(): Double = stripTrailingZeros().toPlainString().toDouble()

internal fun BigDecimal.statMean(count: Int): BigDecimal =
    divide(BigDecimal(count), STAT_SCALE, RoundingMode.HALF_UP)

private fun List<BigDecimal>.statMean(): BigDecimal =
    fold(BigDecimal.ZERO, BigDecimal::add).statMean(size)

internal data class DailySeries(
    val points: List<DailyPoint>,
    val recordCount: Int,
    val recordAverage: Double?,
    val dayAverage: Double?,
)

// Days before `from` warm the 7-day mean and never become output points or range averages.
internal fun dailyStats(
    rows: List<MeasurementEntity>,
    metric: Metric,
    part: DayPart?,
    from: LocalDate,
    to: LocalDate,
    now: Instant,
    zone: ZoneId,
): DailySeries {
    val warmup = runCatching { from.minusDays(6) }.getOrDefault(LocalDate.MIN)
    val grouped = groupDays(rows, listOf(metric), part, warmup, to, now, zone)
    return seriesFrom(grouped.getValue(metric), from, to)
}

internal fun groupDays(
    rows: List<MeasurementEntity>,
    metrics: List<Metric>,
    part: DayPart?,
    warmup: LocalDate,
    to: LocalDate,
    now: Instant,
    zone: ZoneId,
): Map<Metric, Map<LocalDate, List<BigDecimal>>> {
    val buckets = metrics.associateWith { HashMap<LocalDate, ArrayList<BigDecimal>>() }
    val nowMillis = now.toEpochMilli()
    for (row in rows) {
        if (row.deletedAt != null || row.measuredAt > nowMillis) continue
        if (part != null && row.measuredAt.dayPart(zone) != part) continue
        val date = row.measuredAt.localDay(zone)
        if (date.isBefore(warmup) || date.isAfter(to)) continue
        for (metric in metrics) {
            val value = metric.read(row)?.takeIf { it.isFinite() } ?: continue
            buckets.getValue(metric).getOrPut(date) { ArrayList() }.add(value.toStatDecimal())
        }
    }
    return buckets
}

internal fun seriesFrom(
    byDay: Map<LocalDate, List<BigDecimal>>,
    from: LocalDate,
    to: LocalDate,
): DailySeries {
    val means = HashMap<LocalDate, BigDecimal>(byDay.size)
    val counts = HashMap<LocalDate, Int>(byDay.size)
    var recordCount = 0
    var recordSum = BigDecimal.ZERO
    for ((date, values) in byDay) {
        if (values.isEmpty()) continue
        means[date] = values.statMean()
        counts[date] = values.size
        if (!date.isBefore(from) && !date.isAfter(to)) {
            recordCount += values.size
            recordSum = values.fold(recordSum, BigDecimal::add)
        }
    }
    var daySum = BigDecimal.ZERO
    val points = means.keys.asSequence()
        .filter { !it.isBefore(from) && !it.isAfter(to) }
        .sorted()
        .map { date ->
            var total = BigDecimal.ZERO
            var days = 0
            for (offset in 0L..6L) {
                val day = runCatching { date.minusDays(offset) }.getOrNull() ?: continue
                val mean = means[day] ?: continue
                total = total.add(mean)
                days += 1
            }
            val average = means.getValue(date)
            daySum = daySum.add(average)
            DailyPoint(
                date,
                average.toStatDouble(),
                counts.getValue(date),
                if (days >= 3) total.statMean(days).toStatDouble() else null,
            )
        }
        .toList()
    return DailySeries(
        points = points,
        recordCount = recordCount,
        recordAverage = if (recordCount == 0) null else recordSum.statMean(recordCount).toStatDouble(),
        dayAverage = if (points.isEmpty()) null else daySum.statMean(points.size).toStatDouble(),
    )
}

internal data class PlotPoint(val date: LocalDate, val x: Float, val y: Float)

internal data class ChartPlot(val points: List<PlotPoint>, val low: Double, val high: Double)

internal fun chartPlot(points: List<DailyPoint>): ChartPlot {
    if (points.isEmpty()) return ChartPlot(emptyList(), 0.0, 0.0)
    val min = points.minOf { it.average }
    val max = points.maxOf { it.average }
    val flat = min == max
    val low = if (flat) min - 1.0 else min
    val high = if (flat) max + 1.0 else max
    val span = ChronoUnit.DAYS.between(points.first().date, points.last().date).toDouble()
    val height = high - low
    return ChartPlot(
        points.map { point ->
            val x = if (span == 0.0) 0.5f else (ChronoUnit.DAYS.between(points.first().date, point.date) / span).toFloat()
            PlotPoint(point.date, x, ((point.average - low) / height).toFloat())
        },
        low,
        high,
    )
}

internal fun smoothSegments(points: List<DailyPoint>): List<List<DailyPoint>> =
    dailySegments(points.filter { it.smooth != null })

internal fun downsample(points: List<DailyPoint>, columns: Int): List<DailyPoint> {
    if (points.size <= columns.coerceAtLeast(0) || points.size <= 2) return points
    val selected = HashSet<Int>()
    selected.add(0)
    selected.add(points.lastIndex)
    val bucketCount = columns.coerceAtLeast(1)
    for (bucket in 0 until bucketCount) {
        val from = bucket * points.size / bucketCount
        val to = (bucket + 1) * points.size / bucketCount
        if (from >= to) continue
        var minIndex = from
        var maxIndex = from
        var smoothMin = -1
        var smoothMax = -1
        for (index in from until to) {
            if (points[index].average < points[minIndex].average) minIndex = index
            if (points[index].average > points[maxIndex].average) maxIndex = index
            val smooth = points[index].smooth ?: continue
            if (smoothMin < 0 || smooth < points[smoothMin].smooth!!) smoothMin = index
            if (smoothMax < 0 || smooth > points[smoothMax].smooth!!) smoothMax = index
        }
        selected.add(minIndex)
        selected.add(maxIndex)
        if (smoothMin >= 0) selected.add(smoothMin)
        if (smoothMax >= 0) selected.add(smoothMax)
    }
    return selected.sorted().mapIndexed { ordinal, index ->
        if (ordinal == 0) points[index].copy(joined = false) else points[index].copy(joined = true)
    }
}

internal fun participating(
    rows: List<MeasurementEntity>,
    date: LocalDate,
    metric: Metric,
    part: DayPart?,
    now: Instant,
    zone: ZoneId,
): List<MeasurementEntity> {
    val nowMillis = now.toEpochMilli()
    return rows.filter { row ->
        row.deletedAt == null && row.measuredAt <= nowMillis &&
            metric.read(row)?.isFinite() == true &&
            (part == null || row.measuredAt.dayPart(zone) == part) &&
            row.measuredAt.localDay(zone) == date
    }.sortedBy { it.measuredAt }
}

internal fun missingMetricCaption(metric: Metric) = "没有${metric.title}记录"

internal fun dailySegments(points: List<DailyPoint>): List<List<DailyPoint>> {
    if (points.isEmpty()) return emptyList()
    val segments = ArrayList<List<DailyPoint>>()
    val current = ArrayList<DailyPoint>()
    for (point in points) {
        val previous = current.lastOrNull()
        if (previous != null && !point.joined && ChronoUnit.DAYS.between(previous.date, point.date) > 1) {
            segments.add(current.toList())
            current.clear()
        }
        current.add(point)
    }
    segments.add(current.toList())
    return segments
}
