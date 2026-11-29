package com.miweight.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScaleParserTest {
    @Test
    fun parsesStabilizedKilogramsWithImpedance() {
        val payload = byteArrayOf(
            0x02, 0x22,
            0xE9.toByte(), 0x07,
            11, 17, 8, 30, 0,
            0x90.toByte(), 0x01,
            0x70, 0x36,
        )
        val frame = ScaleParser.parseV2(payload)!!
        assertEquals(2025, frame.year)
        assertEquals(11, frame.month)
        assertEquals(17, frame.day)
        assertEquals(8, frame.hour)
        assertEquals(30, frame.minute)
        assertTrue(frame.timeValid)
        assertTrue(frame.stabilized)
        assertFalse(frame.removed)
        assertEquals(400, frame.impedance)
        assertEquals(ScaleUnit.KG, frame.unit)
        assertEquals(69.68, frame.weightKg, 0.001)
        assertTrue(frame.shouldPersist(fromHistory = false))
    }

    @Test
    fun convertsPoundsAndJin() {
        val pounds = ScaleParser.parseV2(
            byteArrayOf(0x03, 0x20, 0xE9.toByte(), 0x07, 1, 1, 0, 0, 0, 0, 0, 0x98.toByte(), 0x3A),
        )!!
        assertEquals(ScaleUnit.LB, pounds.unit)
        assertEquals(150.0, pounds.weightNative, 0.001)
        assertEquals(68.039, pounds.weightKg, 0.001)

        val jin = ScaleParser.parseV2(
            byteArrayOf(0x02, 0x60, 0xE9.toByte(), 0x07, 1, 1, 0, 0, 0, 0, 0, 0x98.toByte(), 0x3A),
        )!!
        assertEquals(ScaleUnit.JIN, jin.unit)
        assertEquals(75.0, jin.weightKg, 0.001)
        assertNull(jin.impedance)
    }

    @Test
    fun unstableOrRemovedReadingsAreNotStored() {
        val unstable = ScaleParser.parseV2(
            byteArrayOf(0x02, 0x02, 0xE9.toByte(), 0x07, 1, 1, 0, 0, 0, 0x90.toByte(), 0x01, 0x70, 0x36),
        )!!
        assertFalse(unstable.stabilized)
        assertEquals(400, unstable.impedance)
        assertFalse(unstable.shouldPersist(fromHistory = false))

        val removed = ScaleParser.parseV2(
            byteArrayOf(0x02, 0xA0.toByte(), 0xE9.toByte(), 0x07, 1, 1, 0, 0, 0, 0, 0, 0x70, 0x36),
        )!!
        assertTrue(removed.removed)
        assertFalse(removed.shouldPersist(fromHistory = false))
    }

    @Test
    fun readsHistoryRecordWithoutImpedance() {
        val frame = ScaleParser.parseHistory10(
            byteArrayOf(0x20, 0x70, 0x36, 0xE9.toByte(), 0x07, 11, 17, 8, 30, 12),
        )!!
        assertEquals(69.68, frame.weightKg, 0.001)
        assertEquals(12, frame.second)
        assertNull(frame.impedance)
        assertTrue(frame.shouldPersist(fromHistory = true))
    }

    @Test
    fun extractsBodyCompositionServiceData() {
        val payload = byteArrayOf(
            0x02, 0x22, 0xE9.toByte(), 0x07, 11, 17, 8, 30, 0, 0x90.toByte(), 0x01, 0x70, 0x36,
        )
        val ad = byteArrayOf(0x02, 0x01, 0x06, 0x10, 0x16, 0x1B, 0x18) + payload
        val extracted = ScaleParser.extractServiceData(ad, 0x181B)
        assertTrue(extracted.contentEquals(payload))
    }

    @Test
    fun parsesMeasurementBeforeCheckingControlByte() {
        val payload = byteArrayOf(0x01, 0x20, 0xE9.toByte(), 0x07, 1, 1, 0, 0, 0, 0, 0, 0x98.toByte(), 0x3A)
        val notification = ScaleParser.parseNotify(payload)
        assertTrue(notification is ScaleNotify.Records)
        val frame = (notification as ScaleNotify.Records).frames.single()
        assertEquals(ScaleUnit.LB, frame.unit)
        assertEquals(150.0, frame.weightNative, 0.001)
    }

    @Test
    fun rejectsImpossibleHistoryDate() {
        val frame = ScaleParser.parseHistory10(
            byteArrayOf(0x20, 0x70, 0x36, 0xE9.toByte(), 0x07, 2, 30, 8, 30, 12),
        )!!
        assertFalse(frame.timeValid)
        assertNull(frame.measuredAtMillis)
        assertFalse(frame.shouldPersist(fromHistory = true))
    }

    @Test
    fun independentReadingsWithoutScaleTimeHaveDifferentKeys() {
        val frame = ScaleParser.parseV2(
            byteArrayOf(0x02, 0x20, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x70, 0x36),
        )!!
        assertFalse(frame.dedupKey("scale", 185_000) == frame.dedupKey("scale", 245_000))
    }

    @Test
    fun parsesHistoryControlMessages() {
        val count = ScaleParser.parseNotify(byteArrayOf(0x01, 0x05, 0xFF.toByte(), 0xFF.toByte(), 0x00, 0x01))
        assertEquals(5, (count as ScaleNotify.Count).count)
        val paddedCount = ScaleParser.parseNotify(byteArrayOf(0x01, 0x05, -1, -1, 0, 1, 0, 0, 0, 0))
        assertEquals(5, (paddedCount as ScaleNotify.Count).count)
        assertTrue(ScaleParser.parseNotify(byteArrayOf(0x03)) is ScaleNotify.Stop)
        val magic = byteArrayOf(0x01, 0x96.toByte(), 0x8A.toByte(), 0xBD.toByte(), 0x62)
        assertTrue(ScaleParser.parseNotify(magic) is ScaleNotify.Ignored)
    }
}
