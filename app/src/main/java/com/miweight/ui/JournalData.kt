package com.miweight.ui

import com.miweight.data.MeasurementEntity
import java.math.BigDecimal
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

internal fun Long.localDay(): LocalDate = localDay(ZoneId.systemDefault())

internal fun Long.localDay(zone: ZoneId): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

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

// A clock tick is only a refresh signal. Never reinterpret a wall time in a new zone.
internal fun readingTime(instant: Instant, zone: ZoneId) = instant.atZone(zone)

// The DAO returns newest first. Each point is the last reading for that half-day.
// Summary statistics include every valid measurement in the window that is not after `now`.
internal fun List<MeasurementEntity>.trend(
    metric: Metric,
    period: Period,
    today: LocalDate,
    part: DayPart? = null,
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault(),
    checkpoint: () -> Unit = {},
): Trend {
    val nowMillis = now.toEpochMilli()
    val start = period.start(today, lastOrNull()?.measuredAt?.localDay(zone) ?: today)
    val points = ArrayList<Reading>()
    var sum = BigDecimal.ZERO
    var count = 0
    var low = Double.POSITIVE_INFINITY
    var high = Double.NEGATIVE_INFINITY
    var newest = 0.0
    var oldest = 0.0
    for ((index, row) in withIndex()) {
        if (index % 256 == 0) checkpoint()
        if (row.deletedAt != null || row.measuredAt > nowMillis) continue
        val time = Instant.ofEpochMilli(row.measuredAt).atZone(zone)
        val date = time.toLocalDate()
        if (date < start) break
        val slot = if (time.hour < 12) DayPart.Morning else DayPart.Evening
        if (date > today || (part != null && part != slot)) continue
        val value = metric.read(row)?.takeIf { it.isFinite() } ?: continue
        val last = points.lastOrNull()
        if (last?.date != date || last.part != slot) points.add(Reading(date, slot, value))
        if (count++ == 0) newest = value
        oldest = value
        sum += value.toStatDecimal()
        low = minOf(low, value)
        high = maxOf(high, value)
    }
    points.reverse()
    return Trend(start, today, points, low.takeIf { count > 0 }, high.takeIf { count > 0 },
        if (count == 0) null else sum.statMean(count).toStatDouble(),
        if (count < 2) null else (newest.toStatDecimal() - oldest.toStatDecimal()).toStatDouble())
}
