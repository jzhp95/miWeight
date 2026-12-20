package com.miweight.ui

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val sameYear = DateTimeFormatter.ofPattern("M月d日 HH:mm")
private val otherYear = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm")
private val precise = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm:ss")
private val birthFormat = DateTimeFormatter.ofPattern("yyyy年M月d日")

fun Double.digits(count: Int): String = String.format(Locale.getDefault(), "%.${count}f", this)

/** Half-up at display time. Locale-stable, and negative zero prints as zero. */
fun Double.roundedPlain(decimals: Int): String {
    val scaled = BigDecimal(toString()).setScale(decimals, RoundingMode.HALF_UP)
    val printed = if (scaled.signum() == 0) BigDecimal.ZERO.setScale(decimals) else scaled
    return printed.toPlainString()
}

fun Double.signedPlain(decimals: Int): String {
    val text = roundedPlain(decimals)
    return if (text.startsWith("-") || text.toBigDecimal().signum() == 0) text else "+$text"
}

fun Long.asDateTime(withSeconds: Boolean = false): String {
    val zoned = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault())
    val pattern = when {
        withSeconds -> precise
        zoned.year == LocalDate.now().year -> sameYear
        else -> otherYear
    }
    return zoned.format(pattern)
}

fun LocalDate.asBirthday(): String = format(birthFormat)

enum class DayPart {
    Morning,
    Evening,
}

val DayPart.label: String
    get() = if (this == DayPart.Morning) "早晨" else "晚上"

fun Long.dayPart(): DayPart = dayPart(ZoneId.systemDefault())

fun Long.dayPart(zone: ZoneId): DayPart {
    val hour = Instant.ofEpochMilli(this).atZone(zone).hour
    return if (hour < 12) DayPart.Morning else DayPart.Evening
}
