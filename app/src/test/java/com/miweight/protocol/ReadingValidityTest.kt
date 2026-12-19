package com.miweight.protocol

import com.miweight.data.MeasurementMapper
import com.miweight.data.UserProfile
import com.miweight.ui.measurementStatus
import org.junit.Assert.*
import org.junit.Test

class ReadingValidityTest {
    private val frame = ScaleParser.parseV2(
        byteArrayOf(2, 0x22, 0xE9.toByte(), 7, 11, 17, 8, 30, 0, 0x90.toByte(), 1, 0x70, 0x36),
    )!!
    private val now = frame.measuredAtMillis!!

    @Test fun futureScaleTimeIsNeverStoredAsTheMeasurementDate() {
        assertNull(frame.atReception(now - 1, true))
        val live = frame.atReception(now - 1, false)!!
        assertFalse(live.timeValid)
        assertNull(live.measuredAtMillis)
        assertEquals(now, frame.atReception(now, true)?.measuredAtMillis)
        assertNull(frame.copy(timeValid = false).atReception(now, true))
    }

    @Test fun impossibleWeightCannotBecomeALiveReading() {
        for (kg in listOf(Double.NaN, Double.POSITIVE_INFINITY, 250.1)) {
            assertNull(frame.copy(weightKg = kg).atReception(now, false))
            assertNull(frame.copy(weightKg = kg).atReception(now, true))
        }
        assertTrue(frame.copy(weightKg = 250.0).shouldPersist(true))
        assertFalse(frame.copy(weightKg = 0.99).shouldPersist(true))
    }

    @Test fun invalidImpedanceIsNotAnOrdinaryWeightOnlyPacket() {
        val bad = frame.copy(impedance = null)
        assertTrue(bad.invalidImpedance)
        assertFalse(bad.shouldPersist(true))
        assertTrue(bad.shouldPersist(false))
        assertTrue(bad.copy(control1 = 0x20).shouldPersist(true))
        val row = MeasurementMapper.toEntity(bad, UserProfile(), "广播", "test", "秤", -50, now)
        assertTrue(row.measurementStatus().contains("阻抗异常"))
        assertTrue(row.copy(control1 = 0x20).measurementStatus().contains("未测得阻抗"))
        val imported = row.copy(source = "手动补录", deviceName = "vivo 健康", bodyFat = 22.0)
        assertTrue(imported.measurementStatus().contains("vivo 健康"))
        assertTrue(imported.measurementStatus().contains("体脂"))
    }
}
