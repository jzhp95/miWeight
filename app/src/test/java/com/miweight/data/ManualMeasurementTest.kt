package com.miweight.data

import com.miweight.protocol.Sex
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ManualMeasurementTest {
    private val now = Instant.parse("2026-11-29T12:00:00Z")
    private val measuredAt = LocalDateTime.parse("2026-11-28T08:05:00")

    @Test
    fun mapsManualWeightAndTimeWithoutInventingScaleData() {
        val entry = ManualMeasurement.parse("72,50", measuredAt, now, ZoneOffset.UTC)
        val profile = UserProfile(Sex.MALE, 175.0, LocalDate.parse("1990-01-01"))
        val row = MeasurementMapper.toManualEntity(entry, profile, now.toEpochMilli())

        assertEquals("手动补录", row.source)
        assertEquals(72.5, row.weightKg, 0.0)
        assertEquals(Instant.parse("2026-11-28T08:05:00Z").toEpochMilli(), row.measuredAt)
        assertEquals(now.toEpochMilli(), row.recordedAt)
        assertEquals(23.673, row.bmi!!, 0.001)
        assertNull(row.impedance)
        assertNull(row.bodyFat)
        assertNull(row.visceralFat)
        assertNull(row.bmr)
        assertEquals("", row.rawHex)
    }

    @Test
    fun rejectsInvalidWeightAndFutureTimestamp() {
        for (weight in listOf("", "NaN", "0.99", "250.01", "72.555", "1e2")) {
            assertThrows(IllegalArgumentException::class.java) {
                ManualMeasurement.parse(weight, measuredAt, now, ZoneOffset.UTC)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            ManualMeasurement.parse("72.5", LocalDateTime.parse("2026-11-29T12:01:00"), now, ZoneOffset.UTC)
        }
    }

    @Test
    fun csvLabelsManualSourceAndLeavesHardwareColumnsEmpty() {
        val entry = ManualMeasurement.parse("72.5", measuredAt, now, ZoneOffset.UTC)
        val row = MeasurementMapper.toManualEntity(entry, UserProfile(), now.toEpochMilli())
        val fields = csvHeader().split(',').zip(row.csvRow().split(',')).toMap()

        assertEquals("手动", fields["时间来源"])
        assertEquals("手动补录", fields["数据来源"])
        assertEquals("72.5", fields["体重kg"])
        assertEquals("", fields["体重原始值"])
        assertEquals("", fields["阻抗欧姆"])
        assertEquals("", fields["体脂率"])
        assertEquals("", fields["控制字"])
    }

    @Test
    fun rejectsTimeThatDoesNotExistDueToDaylightSavingTime() {
        assertThrows(IllegalArgumentException::class.java) {
            ManualMeasurement.parse(
                "72.5",
                LocalDateTime.parse("2026-03-08T02:30:00"),
                now,
                ZoneId.of("America/New_York"),
            )
        }
    }

    @Test
    fun retryUsesSameKeyAndAnotherWeightIsIndependent() {
        val first = ManualMeasurement.parse("72.50", measuredAt, now, ZoneOffset.UTC)
        val retry = ManualMeasurement.parse("72.5", measuredAt, now.plusSeconds(2), ZoneOffset.UTC)
        val other = ManualMeasurement.parse("72.51", measuredAt, now, ZoneOffset.UTC)

        assertEquals(first.dedupKey, retry.dedupKey)
        assertNotEquals(first.dedupKey, other.dedupKey)
    }
}
