package com.miweight.ble

import com.miweight.data.MeasurementMapper
import com.miweight.data.UserProfile
import com.miweight.protocol.ScaleParser
import com.miweight.protocol.ScaleUnit
import com.miweight.protocol.Sex
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ImpedanceTest {
    private val profile = UserProfile(Sex.MALE, 175.0, LocalDate.of(1990, 1, 1))
    private val initial = packet(0x24, 0)
    private val valid = packet(0x26, 500)
    private val saved = MeasurementMapper.toEntity(
        initial, profile, "广播", "scale", "test", -55, 1_750_000_000_000L,
    ).copy(id = 7)

    private fun packet(flags: Int, ohms: Int) = ScaleParser.parseV2(
        byteArrayOf(
            2, flags.toByte(), 0, 0, 0, 0, 0, 0, 0,
            ohms.toByte(), (ohms shr 8).toByte(), 0x30, 0x36,
        ),
    )!!

    private fun completed() = CompletedWeighing("scale", initial.weightKg, IMPEDANCE_WAIT_MS, null, saved)

    @Test
    fun stableWeightWithoutImpedanceWaitsFifteenSeconds() {
        assertTrue(initial.shouldPersist(false))
        assertNull(initial.impedance)
        assertFalse(initial.invalidImpedance)
        assertTrue(packet(0x26, 0).invalidImpedance)
        assertTrue(packet(0x26, 3001).invalidImpedance)
        assertEquals(500, valid.impedance)
        assertEquals(15_000L, IMPEDANCE_WAIT_MS)
    }

    @Test
    fun latePacketIsConsumedOnlyOnceEvenWhenRepeated() {
        val c = completed()
        assertTrue(c.continues("scale", valid, 15_100))
        assertEquals(saved, c.takeSupplement("scale", valid, 15_100))
        assertTrue(c.continues("scale", valid, 16_000))
        assertNull(c.takeSupplement("scale", valid, 16_000))
    }

    @Test
    fun repeatedWeightDoesNotExtendTheCorrectionWindow() {
        val c = completed()
        assertTrue(c.continues("scale", initial, 21_000))
        assertTrue(c.continues("scale", valid, 23_000))
        assertNull(c.takeSupplement("scale", valid, 23_000))
        assertNotNull(completed().takeSupplement("scale", valid, 22_999))
    }

    @Test
    fun rejectsUnrelatedOrUnstablePacketsWithoutUsingUpTheCorrection() {
        val c = completed()
        assertNull(c.takeSupplement("other", valid, 16_000))
        for (frame in listOf(
            initial, packet(0x26, 0), packet(0x06, 500), packet(0xA6, 500),
            valid.copy(weightRaw = valid.weightRaw + 1), valid.copy(unit = ScaleUnit.JIN),
            valid.copy(year = 2025, month = 1, day = 1, timeValid = true),
        )) assertNull(c.takeSupplement("scale", frame, 16_000))
        assertNotNull(c.takeSupplement("scale", valid, 16_000))
    }

    @Test
    fun sameScaleTimeAfterSilenceDoesNotStartAnotherRecord() {
        val weight = ScaleParser.parseV2(
            byteArrayOf(2, 0x24, 0xE8.toByte(), 7, 2, 1, 8, 0, 0, 0, 0, 0x30, 0x36),
        )!!
        val late = weight.copy(control1 = 0x26, impedance = 500)
        val completed = CompletedWeighing("scale", weight.weightKg, 15_000L, weight.measuredAtMillis)
        assertTrue(late.shouldPersist(false))
        assertTrue(completed.continues("scale", late, 23_001L))
        assertFalse(completed.continues("other", late, 23_001L))
        assertFalse(
            CompletedWeighing("scale", weight.weightKg, 15_000L, weight.measuredAtMillis)
                .continues("scale", late.copy(hour = 9), 23_001L),
        )
        val saved = MeasurementMapper.toEntity(weight, profile, "广播", "scale", "test", -55, 15_000L).copy(id = 9)
        val held = CompletedWeighing("scale", weight.weightKg, 15_000L, weight.measuredAtMillis, saved)
        assertEquals(saved, held.takeSupplement("scale", late, 23_001L))
        assertFalse(CompletedWeighing("scale", weight.weightKg, 0).continues("scale", weight, 9_000L))
    }

    @Test
    fun stepOffWithoutScaleTimePreventsMergingAnotherPerson() {
        val c = completed()
        c.stepOff("scale", 15_500)
        assertNull(c.takeSupplement("scale", valid, 15_600))
        assertFalse(c.continues("scale", valid, 16_500))
    }

    @Test
    fun updateKeepsIdentityTimeAndEditedNoteWhileRefreshingMetricsAndRawFrame() {
        val current = saved.copy(note = "test")
        val updated = current.withLateImpedance(saved, valid, profile)!!
        assertEquals(saved.id, updated.id)
        assertEquals(saved.measuredAt, updated.measuredAt)
        assertEquals(saved.recordedAt, updated.recordedAt)
        assertEquals("test", updated.note)
        assertEquals(valid.rawHex, updated.rawHex)
        assertEquals(valid.control1, updated.control1)
        assertEquals(valid.dedupKey("scale", saved.recordedAt), updated.dedupKey)
        assertEquals(500, updated.impedance)
        assertNotNull(updated.bodyFat)
        assertNull(updated.withLateImpedance(saved, valid, profile))
    }

    @Test
    fun neverRevivesDeletedOrReplacedMeasurements() {
        for (row in listOf(
            saved.copy(deletedAt = 1L), saved.copy(id = 8), saved.copy(recordedAt = 5),
            saved.copy(deviceAddress = "other"), saved.copy(dedupKey = "different"),
        )) assertNull(row.withLateImpedance(saved, valid, profile))
    }

    @Test
    fun missingProfileStillSavesImpedanceWithoutInventingFat() {
        val updated = saved.withLateImpedance(saved, valid, UserProfile())!!
        assertEquals(500, updated.impedance)
        assertNull(updated.bodyFat)
    }
}
