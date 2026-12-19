package com.miweight.data

import com.miweight.protocol.Sex
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferBoundaryTest {
    private val now = java.time.Instant.parse("2026-01-08T04:00:00Z")
    private val profile = UserProfile(Sex.MALE, 173.5, LocalDate.of(1999, 2, 1))

    @Test fun tooManyRowsAreRejectedAndExactCapDoesNotWrite() {
        val overflow = capacityDecision(49999, 2, encodedBytes = 100, replace = false, replacementRows = 50001)
        assertFalse(overflow.write)
        assertEquals("超过 50000 条或 32 MB 上限，已拒绝，未写入", overflow.reason)
        val full = capacityDecision(50000, 0, encodedBytes = 100, replace = false, replacementRows = 50000)
        assertFalse(full.write)
        assertNull(full.reason)
    }

    @Test fun uncompressedLimitIncludesExact32MiB() {
        val exact = ByteArray(MAX_BYTES)
        assertEquals(MAX_BYTES, exact.inputStream().limited().readBytes().size)
        val over = ByteArray(MAX_BYTES + 1)
        assertThrows(IllegalArgumentException::class.java) { over.inputStream().limited().readBytes() }
        val atCap = capacityDecision(1, 0, encodedBytes = MAX_BYTES.toLong(), replace = true, replacementRows = 1)
        val past = capacityDecision(1, 0, encodedBytes = MAX_BYTES.toLong() + 1, replace = true, replacementRows = 1)
        assertTrue(atCap.write)
        assertFalse(past.write)
        assertEquals("超过 50000 条或 32 MB 上限，已拒绝，未写入", past.reason)
    }

    @Test fun sameSourceWindowUsesInclusiveDecimalBound() {
        val kept = scale(id = 1, key = "scale|1", at = 1_700_000_000_000, kg = 70.0)
        val edge = kept.copy(id = 0, dedupKey = "scale|2", measuredAt = kept.measuredAt + 120_000, weightKg = 70.005, weightNative = 70.005)
        val outside = edge.copy(dedupKey = "scale|3", measuredAt = kept.measuredAt + 120_001)
        val hinted = planImport(Archive(profile, listOf(kept)), listOf(edge))
        assertTrue(hinted.additions.isEmpty())
        assertEquals(1, hinted.conflicts.size)
        assertTrue(hinted.conflicts.single().contains("第 1 行"))
        val quiet = planImport(Archive(profile, listOf(kept)), listOf(outside))
        assertEquals(1, quiet.additions.size)
        assertTrue(quiet.conflicts.isEmpty())
    }

    @Test fun sameSecondDifferentWaterIsConflict() {
        val kept = scale(id = 7, key = "same", at = 1_700_000_000_000, kg = 70.0).copy(water = 55.0)
        val incoming = kept.copy(id = 0, water = 56.0)
        val plan = planImport(Archive(profile, listOf(kept)), listOf(incoming), Archive(profile, listOf(incoming)))
        assertEquals(0, plan.duplicates)
        assertTrue(plan.additions.isEmpty())
        assertEquals(1, plan.conflicts.size)
        assertTrue(plan.conflicts.single().contains("第 1 行"))
    }

    @Test fun sameSecondDifferentMuscleIsConflict() {
        val kept = scale(id = 7, key = "same", at = 1_700_000_000_000, kg = 70.0).copy(muscleKg = 30.0)
        val incoming = kept.copy(id = 0, muscleKg = 31.0)
        val plan = planImport(Archive(profile, listOf(kept)), listOf(incoming), Archive(profile, listOf(incoming)))
        assertEquals(0, plan.duplicates)
        assertTrue(plan.additions.isEmpty())
        assertEquals(1, plan.conflicts.size)
    }

    @Test fun changedRecordsInvalidatePreview() {
        val kept = scale(id = 1, key = "scale|1", at = 1_700_000_000_000, kg = 70.0)
        val original = Archive(profile, listOf(kept))
        val plan = planImport(original, emptyList())
        assertFalse(plan.invalidatedBy(original))
        val extra = kept.copy(id = 2, dedupKey = "scale|extra", measuredAt = kept.measuredAt + 3_600_000)
        assertTrue(plan.invalidatedBy(original.copy(rows = listOf(kept, extra))))
    }

    @Test fun sameMillisecondSnapshotsKeepBothFiles() {
        val dir = Files.createTempDirectory("snapshots").toFile()
        val shots = Snapshots(dir) { 1_700_000_000_000L }
        val archive = Archive(profile, emptyList())
        shots.save(archive, "合并前")
        shots.save(archive, "合并前")
        assertEquals(2, shots.list().size)
    }

    @Test fun explicitEmptyFatConflicts() {
        val at = LocalDateTime.of(2025, 8, 15, 9, 0).atZone(ZoneOffset.UTC).toInstant().toEpochMilli()
        val kept = scale(id = 3, key = "manual|$at|6655", at = at, kg = 66.55).copy(
            bodyFat = 20.1,
            source = ManualMeasurement.SOURCE,
            deviceName = "vivo 健康",
            deviceAddress = "",
        )
        val csv = "测量时间,体重kg,体脂率\n2025-08-15 09:00:00,66.55,\n"
        val plan = parseCsv(csv, Archive(profile, listOf(kept)), now, ZoneOffset.UTC)
        assertEquals(0, plan.duplicates)
        assertTrue(plan.additions.isEmpty())
        assertEquals(1, plan.conflicts.size)
        assertTrue(plan.conflicts.single().contains("第 2 行"))
    }

    @Test fun replaceConfirmNamesScope() {
        assertEquals("用文件中的资料和记录替换本机内容", REPLACE_CONFIRM)
    }
}

private fun scale(id: Long, key: String, at: Long, kg: Double) = MeasurementEntity(
    id = id,
    dedupKey = key,
    recordedAt = at,
    measuredAt = at,
    scaleTimeValid = true,
    deviceAddress = "11:22:33:44:55:66",
    deviceName = "小米体脂秤",
    source = "小米体脂秤",
    rssi = null,
    weightKg = kg,
    weightNative = kg,
    weightRaw = 0,
    unit = "KG",
    impedance = null,
    stabilized = true,
    control0 = 0,
    control1 = 0,
    rawHex = "",
)
