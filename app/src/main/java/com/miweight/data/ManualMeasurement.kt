package com.miweight.data

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

internal class ManualMeasurement private constructor(
    val weightKg: Double,
    val measuredAtMillis: Long,
    val dedupKey: String,
) {
    companion object {
        const val SOURCE = "手动补录"
        private val weightFormat = Regex("[0-9]+(?:[.,][0-9]{1,2})?")

        fun parse(
            weightText: String,
            measuredAt: LocalDateTime,
            now: Instant,
            zone: ZoneId,
        ): ManualMeasurement {
            val text = weightText.trim()
            require(weightFormat.matches(text)) { "请输入体重，最多保留两位小数" }
            val weight = text.replace(',', '.').toBigDecimal()
            require(weight >= 1.toBigDecimal() && weight <= 250.toBigDecimal()) {
                "体重需要在 1 到 250 公斤之间"
            }

            require(measuredAt.year >= FIRST_YEAR) { "测量时间不能早于 1900 年" }
            val zoned = measuredAt.atZone(zone)
            require(zoned.toLocalDateTime() == measuredAt) { "该时间在当前时区不存在，请重新选择" }
            val instant = zoned.toInstant()
            require(!instant.isAfter(now)) { "测量时间不能在未来" }

            val millis = instant.toEpochMilli()
            val centiKg = weight.movePointRight(2).intValueExact()
            return ManualMeasurement(weight.toDouble(), millis, "manual|$millis|$centiKg")
        }
    }
}
