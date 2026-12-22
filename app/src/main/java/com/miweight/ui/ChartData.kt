package com.miweight.ui

import java.time.LocalDate

internal fun Metric.spoken(value: Double?, change: Boolean = false): String {
    if (value == null || !value.isFinite()) return "${title}暂无"
    val number = value.roundedPlain(decimals)
    if (!change) return title + if (unit == "%") "百分之$number" else "${number}公斤"
    if (number.toDouble() == 0.0) return "${title}持平"
    return title + (if (number.startsWith("-")) "下降" else "上升") +
        number.removePrefix("-") + if (unit == "%") "个百分点" else "公斤"
}

// Input is chronological. Preserve both endpoints and both extrema of each pixel column.
private inline fun sampleIndices(size: Int, column: (Int) -> Int, value: (Int) -> Double): List<Int> {
    val result = ArrayList<Int>()
    var first = 0
    while (first < size) {
        val x = column(first)
        var low = first
        var high = first
        var next = first + 1
        while (next < size && column(next) == x) {
            if (value(next) < value(low)) low = next
            if (value(next) > value(high)) high = next
            next++
        }
        result.add(first)
        val a = minOf(low, high)
        val b = maxOf(low, high)
        if (a > first && a < next - 1) result.add(a)
        if (b > a && b < next - 1) result.add(b)
        if (next - 1 != first) result.add(next - 1)
        first = next
    }
    return result
}

internal fun fraction(date: LocalDate, start: LocalDate, end: LocalDate): Float =
    if (end == start) .5f else (date.toEpochDay() - start.toEpochDay()).toFloat() / (end.toEpochDay() - start.toEpochDay())

internal fun Trend.sampledReadings(width: Int): List<Reading> {
    val pixels = width.coerceAtLeast(1)
    return DayPart.entries.flatMap { part ->
        val line = points.filter { it.part == part }
        sampleIndices(line.size, { ((.02f + .96f * fraction(line[it].date, start, end)) * pixels).toInt() },
            { line[it].value }).map { line[it] }
    }
}

internal fun dailyPlot(points: List<DailyPoint>, width: Int, smooth: Boolean): List<DailyPoint> {
    if (points.isEmpty()) return emptyList()
    val line = if (smooth) points.filter { it.smooth != null } else points
    val pixels = width.coerceAtLeast(1)
    val selected = sampleIndices(line.size, {
        (fraction(line[it].date, points.first().date, points.last().date) * pixels).toInt().coerceAtMost(pixels - 1)
    }, { if (smooth) line[it].smooth!! else line[it].average })
    return selected.mapIndexed { i, index ->
        val previous = selected.getOrNull(i - 1)
        val continuous = previous != null &&
            line[index].date.toEpochDay() - line[previous].date.toEpochDay() == (index - previous).toLong()
        line[index].copy(joined = continuous)
    }
}

// Chart rows are chronological with at most two slots per date.
internal fun List<Reading>.focusIndex(day: Long?, part: DayPart?): Int {
    if (day == null || part == null) return lastIndex
    val found = binarySearch { it.date.toEpochDay().compareTo(day) }
    if (found < 0) return lastIndex
    return (maxOf(0, found - 1)..minOf(lastIndex, found + 1)).firstOrNull {
        this[it].date.toEpochDay() == day && this[it].part == part
    } ?: found
}
