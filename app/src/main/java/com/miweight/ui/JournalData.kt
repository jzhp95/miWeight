package com.miweight.ui

import com.miweight.data.MeasurementEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal enum class Metric(val title: String, val unit: String, val decimals: Int) {
    Weight("体重", "kg", 2), Fat("体脂", "%", 1), Muscle("肌肉", "kg", 2), Water("水分", "%", 1);

    fun read(row: MeasurementEntity): Double? = when (this) {
        Weight -> row.weightKg
        Fat -> row.bodyFat
        Muscle -> row.muscleKg
        Water -> row.water
    }
}

internal enum class Period(val title: String) {
    Week("7天"), Month("30天"), Quarter("90天"), Year("1年"), All("全部");

    fun start(today: LocalDate, earliest: LocalDate): LocalDate = when (this) {
        Week -> today.minusDays(6)
        Month -> today.minusDays(29)
        Quarter -> today.minusDays(89)
        Year -> today.minusYears(1).plusDays(1)
        All -> earliest.coerceAtMost(today)
    }
}

internal fun Long.localDay(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()

internal data class Reading(val date: LocalDate, val part: DayPart, val value: Double)

internal data class Trend(
    val start: LocalDate,
    val end: LocalDate,
    val points: List<Reading>,
    val low: Double?,
    val high: Double?,
    val average: Double?,
    val change: Double?,
)

// The DAO returns newest first. Each point is the last reading for that half-day.
// Summary statistics always include every valid measurement in the requested window.
internal fun List<MeasurementEntity>.trend(
    metric: Metric,
    period: Period,
    today: LocalDate,
    part: DayPart? = null,
): Trend {
    val start = period.start(today, lastOrNull()?.measuredAt?.localDay() ?: today)
    val values = asSequence().map { it to it.measuredAt.localDay() }
        .takeWhile { it.second >= start }
        .mapNotNull { (row, date) ->
            val value = metric.read(row)?.takeIf { it.isFinite() } ?: return@mapNotNull null
            val slot = row.measuredAt.dayPart()
            if (date > today || (part != null && part != slot)) null else Reading(date, slot, value)
        }.toList()
    val points = values.distinctBy { it.date to it.part }.asReversed()
    return Trend(
        start, today, points, values.minOfOrNull { it.value }, values.maxOfOrNull { it.value },
        if (values.isEmpty()) null else values.sumOf { it.value } / values.size,
        if (values.size < 2) null else values.first().value - values.last().value,
    )
}
