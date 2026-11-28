package com.miweight.ui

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

fun Long.dayPart(): DayPart {
    val hour = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).hour
    return if (hour < 12) DayPart.Morning else DayPart.Evening
}
