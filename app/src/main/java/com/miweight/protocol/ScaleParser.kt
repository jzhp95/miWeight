package com.miweight.protocol

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class ScaleUnit(val label: String) {
    KG("kg"),
    LB("lb"),
    JIN("斤"),
}

/**
 * 小米体脂秤 2（XMTZC05HM）一帧测量。
 * 广播和连接通知共用 13 字节；秤内旧记录有时是不含阻抗的 10 字节。
 */
data class ScaleFrame(
    val control0: Int,
    val control1: Int,
    val year: Int,
    val month: Int,
    val day: Int,
    val hour: Int,
    val minute: Int,
    val second: Int,
    val timeValid: Boolean,
    val weightRaw: Int,
    val unit: ScaleUnit,
    val weightNative: Double,
    val weightKg: Double,
    val impedance: Int?,
    val stabilized: Boolean,
    val removed: Boolean,
    val rawHex: String,
) {
    val measuredAtMillis: Long?
        get() {
            if (!timeValid) return null
            return runCatching {
                ZonedDateTime.of(year, month, day, hour, minute, second, 0, ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
        }

    fun measurementPrefix(address: String, receivedAtMillis: Long): String {
        val timePart = if (timeValid) {
            "$year-$month-$day $hour:$minute:$second"
        } else {
            "phone:$receivedAtMillis"
        }
        return "$address|$timePart|$weightRaw|"
    }

    fun dedupKey(address: String, receivedAtMillis: Long): String =
        measurementPrefix(address, receivedAtMillis) + "${impedance ?: -1}|${unit.name}"

    val invalidImpedance: Boolean
        get() = control1 and 0x02 != 0 && impedance !in 1..3000

    // A live reading can use the phone clock. An offline record cannot be dated by arrival.
    fun atReception(now: Long, fromHistory: Boolean): ScaleFrame? {
        if (!removed && (!weightKg.isFinite() || weightKg > 250.0)) return null
        val time = measuredAtMillis
        if (time == null || time > now) {
            if (fromHistory) return null
            return copy(timeValid = false)
        }
        return this
    }

    fun shouldPersist(fromHistory: Boolean): Boolean {
        if (!stabilized || removed || weightKg !in 1.0..250.0) return false
        if (fromHistory && (measuredAtMillis == null || invalidImpedance)) return false
        return true
    }
}

sealed interface ScaleNotify {
    data object Stop : ScaleNotify
    data class Count(val count: Int) : ScaleNotify
    data class Records(val frames: List<ScaleFrame>) : ScaleNotify
    data class Chunk(val bytes: ByteArray) : ScaleNotify
    data class Ignored(val reason: String) : ScaleNotify
}

object ScaleParser {
    fun parseV2(payload: ByteArray): ScaleFrame? {
        if (payload.size < 13) return null
        val data = if (payload.size == 13) payload else payload.copyOf(13)
        val c0 = data[0].toInt() and 0xFF
        val c1 = data[1].toInt() and 0xFF
        val year = u16(data, 2)
        val month = data[4].toInt() and 0xFF
        val day = data[5].toInt() and 0xFF
        val hour = data[6].toInt() and 0xFF
        val minute = data[7].toInt() and 0xFF
        val second = data[8].toInt() and 0xFF
        val impedanceRaw = u16(data, 9)
        val weightRaw = u16(data, 11)
        val hasImpedance = c1 and 0x02 != 0 && impedanceRaw in 1..3000
        return buildFrame(
            control0 = c0,
            control1 = c1,
            year = year,
            month = month,
            day = day,
            hour = hour,
            minute = minute,
            second = second,
            weightRaw = weightRaw,
            isLb = c0 and 0x01 != 0,
            isJin = c1 and 0x40 != 0,
            impedance = if (hasImpedance) impedanceRaw else null,
            stabilized = c1 and 0x20 != 0,
            removed = c1 and 0x80 != 0,
            raw = data,
        )
    }

    /** 10 字节历史：状态、体重、年月日时分秒，没有阻抗。 */
    fun parseHistory10(payload: ByteArray): ScaleFrame? {
        if (payload.size < 10) return null
        val data = payload.copyOf(10)
        val status = data[0].toInt() and 0xFF
        val weightRaw = u16(data, 1)
        val year = u16(data, 3)
        return buildFrame(
            control0 = status,
            control1 = 0,
            year = year,
            month = data[5].toInt() and 0xFF,
            day = data[6].toInt() and 0xFF,
            hour = data[7].toInt() and 0xFF,
            minute = data[8].toInt() and 0xFF,
            second = data[9].toInt() and 0xFF,
            weightRaw = weightRaw,
            isLb = status and 0x01 != 0,
            isJin = status and 0x10 != 0,
            impedance = null,
            stabilized = status and 0x20 != 0,
            removed = status and 0x80 != 0,
            raw = data,
        )
    }

    fun parseNotify(data: ByteArray): ScaleNotify {
        if (data.isEmpty()) return ScaleNotify.Ignored("空数据")
        if (data.size == 1 && (data[0].toInt() and 0xFF) == 0x03) return ScaleNotify.Stop
        if (data.size % 13 == 0 && data.size >= 13 && looksLikeRepeatedV2(data)) {
            val frames = (0 until data.size step 13).mapNotNull {
                parseV2(data.copyOfRange(it, it + 13))
            }
            if (frames.isNotEmpty()) return ScaleNotify.Records(frames)
        }
        if (data.size >= 6 && (data[0].toInt() and 0xFF) == 0x01) {
            val marker = u16(data, 2)
            if (marker == 0xFFFF || marker == 0x0000) return ScaleNotify.Count(data[1].toInt() and 0xFF)
            if (data.size < 10) return ScaleNotify.Ignored("控制应答")
        }
        if (data.size >= 10) return ScaleNotify.Chunk(data.copyOf())
        return ScaleNotify.Ignored("长度 ${data.size}")
    }

    fun extractServiceData(ad: ByteArray, uuid16: Int): ByteArray? {
        var index = 0
        while (index < ad.size) {
            val length = ad[index].toInt() and 0xFF
            if (length == 0) break
            val next = index + 1 + length
            if (next > ad.size) break
            val type = ad[index + 1].toInt() and 0xFF
            if (type == 0x16 && length >= 16) {
                val id = (ad[index + 2].toInt() and 0xFF) or ((ad[index + 3].toInt() and 0xFF) shl 8)
                if (id == uuid16 && next - (index + 4) >= 13) {
                    return ad.copyOfRange(index + 4, index + 17)
                }
            }
            index = next
        }
        return null
    }

    private fun looksLikeRepeatedV2(data: ByteArray): Boolean {
        for (offset in 0 until data.size step 13) {
            if (!looksLikeDate(data, offset + 2)) return false
        }
        return true
    }

    private fun looksLikeDate(data: ByteArray, yearOffset: Int): Boolean {
        if (yearOffset + 6 >= data.size) return false
        val year = u16(data, yearOffset)
        val month = data[yearOffset + 2].toInt() and 0xFF
        val day = data[yearOffset + 3].toInt() and 0xFF
        val hour = data[yearOffset + 4].toInt() and 0xFF
        val minute = data[yearOffset + 5].toInt() and 0xFF
        val second = data[yearOffset + 6].toInt() and 0xFF
        return year in 2017..2036 &&
            month in 1..12 &&
            day in 1..31 &&
            hour in 0..23 &&
            minute in 0..59 &&
            second in 0..59
    }

    private fun buildFrame(
        control0: Int,
        control1: Int,
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int,
        weightRaw: Int,
        isLb: Boolean,
        isJin: Boolean,
        impedance: Int?,
        stabilized: Boolean,
        removed: Boolean,
        raw: ByteArray,
    ): ScaleFrame {
        val unit = when {
            isJin -> ScaleUnit.JIN
            isLb -> ScaleUnit.LB
            else -> ScaleUnit.KG
        }
        val divisor = if (unit == ScaleUnit.KG) 200.0 else 100.0
        val native = weightRaw / divisor
        val kg = when (unit) {
            ScaleUnit.KG -> native
            ScaleUnit.LB -> native * 0.45359237
            ScaleUnit.JIN -> native * 0.5
        }
        val timeValid = year in 2017..2036 && runCatching {
            LocalDateTime.of(year, month, day, hour, minute, second)
        }.isSuccess
        return ScaleFrame(
            control0 = control0,
            control1 = control1,
            year = year,
            month = month,
            day = day,
            hour = hour,
            minute = minute,
            second = second,
            timeValid = timeValid,
            weightRaw = weightRaw,
            unit = unit,
            weightNative = native,
            weightKg = kg,
            impedance = impedance,
            stabilized = stabilized,
            removed = removed,
            rawHex = raw.toHexString(),
        )
    }

    private fun u16(data: ByteArray, offset: Int): Int {
        return (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
    }
}

fun ByteArray.toHexString(): String = joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
