package com.miweight.data

import com.miweight.protocol.Sex
import java.io.ByteArrayOutputStream
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class DataTransferTest {
    private val now = Instant.parse("2026-12-15T00:00:00Z")
    private val profile = UserProfile(Sex.MALE, 173.5, LocalDate.of(1999, 2, 1))
    private val entry = ManualMeasurement.parse("66.55", LocalDateTime.of(2025, 8, 15, 9, 0), now, ZoneOffset.UTC)
    private val row = MeasurementMapper.toManualEntity(entry, profile, now.toEpochMilli())
        .copy(id = 7, note = "早餐前,\n\"散步\"", bodyFat = 20.1, deviceName = "vivo 健康")
    private val archive = Archive(profile, listOf(row, row.copy(id = 8, dedupKey = "other",
        deletedAt = 1L, note = null, deviceName = "秤", impedance = 400, water = 55.0, control1 = 34)))

    @Test fun sourceAwareDuplicateDetection() {
        val other = row.copy(deviceName = "CSV 导入", weightKg = 66.6, measuredAt = row.measuredAt - 120000)
        assertEquals(1, suspectedDuplicates(listOf(row, other)).size)
        assertTrue(suspectedDuplicates(listOf(row, other.copy(deviceName = row.deviceName))).isEmpty())
        assertTrue(suspectedDuplicates(listOf(row, other.copy(measuredAt = other.measuredAt - 1))).isEmpty())
    }

    @Test fun completeBackupRoundTripAndTruncation() {
        val bytes = ByteArrayOutputStream().also { ArchiveCodec.write(archive, it) }.toByteArray()
        assertEquals(archive, ArchiveCodec.read(bytes.inputStream()))
        assertThrows(java.io.IOException::class.java) {
            ArchiveCodec.read(bytes.copyOf(bytes.size - 3).inputStream())
        }
    }

    @Test fun rejectDuplicateKeysInFullRestore() {
        val bad = Archive(profile, listOf(row, row.copy(id = 9)))
        val bytes = ByteArrayOutputStream().also { ArchiveCodec.write(bad, it) }.toByteArray()
        assertThrows(IllegalArgumentException::class.java) { ArchiveCodec.read(bytes.inputStream()) }
    }

    @Test fun exportedCsvWithQuotesNewlinesAndBom() {
        val text = "\uFEFF" + csvHeader() + "\r\n" + row.csvRow() + "\r\n"
        val plan = parseCsv(text, Archive(profile, emptyList()), now, ZoneId.systemDefault())
        val imported = plan.additions.single()
        assertEquals(row.note, imported.note)
        assertEquals(row.measuredAt, imported.measuredAt)
        assertEquals(row.bodyFat, imported.bodyFat)
        assertEquals(row.weightKg, imported.weightKg, 0.0)
    }

    @Test fun skipsInvalidAndConflictingRows() {
        val csv = """测量时间,体重kg,体脂率
            |2025-08-15 09:00,66.55,20.1
            |2025-08-15 09:02,66.6,
            |2025-08-15 09:03,66.55,
            |2025-08-15 09:03,66.55,
            |2025-02-30 06:00,63,
            |2025-08-20 09:27,NaN,
            |2027-01-01 10:00,55,
            |2025-08-02 12:58,79,110
        """.trimMargin()
        val plan = parseCsv(csv, Archive(profile, listOf(row.copy(note = null))), now, ZoneOffset.UTC)
        assertEquals(1, plan.additions.size)
        assertEquals(2, plan.duplicates)
        assertEquals(1, plan.conflicts.size)
        assertEquals(4, plan.errors.size)
        assertNull(plan.additions.single().bodyFat)
    }

    @Test fun mergeNeverResurrectsTrash() {
        val deleted = row.copy(deletedAt = now.toEpochMilli())
        val plan = planImport(Archive(profile, listOf(deleted)), listOf(row))
        assertEquals(1, plan.conflicts.size)
        assertTrue(plan.additions.isEmpty())
    }

    @Test fun malformedCsvCannotProducePartialPlan() {
        assertThrows(IllegalArgumentException::class.java) {
            parseCsv("测量时间,体重kg\n2025-08-15 09:00,66\n\"oops", archive, now, ZoneOffset.UTC)
        }
    }
}
