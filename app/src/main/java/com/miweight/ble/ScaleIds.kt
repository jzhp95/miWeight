package com.miweight.ble

import java.time.ZonedDateTime
import java.util.UUID

object ScaleIds {
    val BODY_COMPOSITION: UUID = UUID.fromString("0000181b-0000-1000-8000-00805f9b34fb")
    val WEIGHT_SCALE: UUID = UUID.fromString("0000181d-0000-1000-8000-00805f9b34fb")
    val DEVICE_INFO: UUID = UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb")
    val MI_CONFIG: UUID = UUID.fromString("00001530-0000-3512-2118-0009af100700")
    val CURRENT_TIME: UUID = UUID.fromString("00002a2b-0000-1000-8000-00805f9b34fb")
    val HISTORY: UUID = UUID.fromString("00002a2f-0000-3512-2118-0009af100700")
    val WEIGHT_MEASUREMENT: UUID = UUID.fromString("00002a9d-0000-1000-8000-00805f9b34fb")
    val SERIAL: UUID = UUID.fromString("00002a25-0000-1000-8000-00805f9b34fb")
    val SOFTWARE: UUID = UUID.fromString("00002a28-0000-1000-8000-00805f9b34fb")
    val HARDWARE: UUID = UUID.fromString("00002a27-0000-1000-8000-00805f9b34fb")
    val BATTERY: UUID = UUID.fromString("00001543-0000-3512-2118-0009af100700")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    val HISTORY_MAGIC = byteArrayOf(0x01, 0x96.toByte(), 0x8A.toByte(), 0xBD.toByte(), 0x62)

    fun allHistory(userId: Int = 1): ByteArray {
        return byteArrayOf(0x01, 0x00, 0x00, (userId shr 8).toByte(), (userId and 0xFF).toByte())
    }

    fun stopAck(userId: Int = 1): ByteArray {
        return byteArrayOf(0x04, 0xFF.toByte(), 0xFF.toByte(), (userId shr 8).toByte(), (userId and 0xFF).toByte())
    }

    fun currentTime(now: ZonedDateTime = ZonedDateTime.now()): ByteArray {
        val year = now.year
        return byteArrayOf(
            (year and 0xFF).toByte(),
            ((year shr 8) and 0xFF).toByte(),
            now.monthValue.toByte(),
            now.dayOfMonth.toByte(),
            now.hour.toByte(),
            now.minute.toByte(),
            now.second.toByte(),
            0,
            0,
            1,
        )
    }
}

object MeasureSource {
    const val BROADCAST = "广播"
    const val LIVE = "连接测量"
    const val HISTORY = "秤内历史"
}

data class ScaleDevice(
    val address: String,
    val name: String,
    val rssi: Int,
    val lastSeenElapsedMs: Long,
)

data class DeviceInfo(
    val address: String,
    val serial: String? = null,
    val software: String? = null,
    val hardware: String? = null,
    val batteryPercent: Int? = null,
)
