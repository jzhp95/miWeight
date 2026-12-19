package com.miweight.data

import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ArchiveSafetyTest {
    private val now = Instant.parse("2026-01-01T00:00:00Z")
    private val profile = UserProfile()
    private val row = MeasurementMapper.toManualEntity(
        ManualMeasurement.parse("70", LocalDateTime.parse("1969-12-31T08:00"), now, ZoneOffset.UTC),
        profile, now.toEpochMilli()
    ).copy(id = 1)
    private fun bytes(data: Archive) = ByteArrayOutputStream().also { ArchiveCodec.write(data, it) }.toByteArray()

    @Test fun epochAndHistoricalDatesRoundTripBothFormats() {
        for (instant in listOf("1900-01-01T00:00:00Z", "1969-12-31T23:59:59Z", "1970-01-01T00:00:00Z")) {
            val archive = Archive(profile, listOf(row.copy(measuredAt = Instant.parse(instant).toEpochMilli())))
            assertEquals(archive, ArchiveCodec.read(bytes(archive).inputStream(), now))
            val csv = "测量时间,体重kg\n" + instant.dropLast(1) + ",70"
            assertEquals(archive.rows.first().measuredAt,
                parseCsv(csv, Archive(profile, emptyList()), now, ZoneOffset.UTC).additions.single().measuredAt)
        }
    }

    @Test fun privateJournalPreservesBadBirthdayButNewProfileAndExternalFileRejectIt() {
        val future = profile.copy(birthday = LocalDate.of(2027, 1, 1))
        val old = Archive(future, listOf(row))
        val journal = RestoreJournal(Files.createTempDirectory("profile").toFile())
        journal.publish(old, true)
        assertEquals(old to true, journal.readVerified())
        assertThrows(IllegalArgumentException::class.java) { future.validateForSave(LocalDate.of(2026, 1, 1)) }
        assertThrows(IllegalArgumentException::class.java) { ArchiveCodec.read(bytes(old).inputStream(), now) }
        future.copy(birthday = LocalDate.of(2000, 1, 1)).validateForSave(LocalDate.of(2026, 1, 1))
    }

    @Test fun invalidMeasurementsAreRejectedEvenWithValidCrc() {
        for (bad in listOf(row.copy(water = -1.0), row.copy(muscleKg = Double.NaN),
            row.copy(bmr = Double.POSITIVE_INFINITY), row.copy(weightNative = Double.NEGATIVE_INFINITY),
            row.copy(protein = 101.0), row.copy(impedance = 0), row.copy(bodyFat = 101.0),
            row.copy(recordedAt = now.toEpochMilli() + 1), row.copy(deletedAt = now.toEpochMilli() + 1))) {
            val data = bytes(Archive(profile, listOf(bad)))
            assertThrows(IllegalArgumentException::class.java) { ArchiveCodec.read(data.inputStream(), now) }
        }
    }

    @Test fun activeAndTrashShareOneCapacityAndRefusalNeverWrites() = runBlocking {
        val gate = ArchiveCapacity()
        val data = Archive(profile, List(MAX_ROWS - 1) { i ->
            row.copy(id = i + 1L, dedupKey = "k$i", deletedAt = if (i == 0) 1L else null)
        })
        var reads = 0
        var writes = 0
        suspend fun insert(item: MeasurementEntity) = gate.insert(item, { reads++; data }, { ++writes; 50000L })
        assertEquals(50000L, insert(row.copy(id = 0)))
        for (source in listOf(ManualMeasurement.SOURCE, "广播", "历史")) {
            val result = runCatching { insert(row.copy(source = source, dedupKey = source)) }
            assertTrue(result.exceptionOrNull() is ArchiveFull)
        }
        assertEquals(1, reads)
        assertEquals(1, writes)
        gate.invalidate()
        assertEquals(50000L, insert(row))
        assertEquals(2, reads)
    }

    @Test fun failedWritesInvalidateCacheAndDuplicateDoesNotUseCapacity() = runBlocking {
        val gate = ArchiveCapacity()
        var reads = 0
        suspend fun current(): Archive { reads++; return Archive(profile, emptyList()) }
        assertEquals(-1L, gate.insert(row, ::current) { -1L })
        val failure = runCatching { gate.insert(row, ::current) { error("interrupted") } }
        assertTrue(failure.isFailure)
        assertEquals(1, reads)
        assertEquals(1L, gate.insert(row, ::current) { 1L })
        assertEquals(2, reads)
    }

    @Test fun sizeIncludesUtfAndGeneratedIdAndEdits() {
        val updated = row.copy(note = "中文\u0000🙂")
        val before = ArchiveUsage(Archive(profile, listOf(row)))
        assertEquals(ArchiveUsage(Archive(profile, listOf(updated))), before.afterEdit(row, updated))
        assertEquals(ArchiveCodec.rowSize(row), ArchiveCodec.rowSize(row.copy(id = 0)))
        assertThrows(ArchiveFull::class.java) { ArchiveUsage(1, MAX_BYTES.toLong()).afterEdit(row, updated) }
        assertThrows(ArchiveFull::class.java) { ArchiveUsage(1, MAX_BYTES + 1L).checked() }
    }

    @Test fun exactAndNearPrecedenceAcrossTimeAndWeightBuckets() {
        val base = row.copy(measuredAt = -1L, weightKg = 70.099)
        val cross = base.copy(id = 2, measuredAt = 119999L, weightKg = 70.150, source = "广播", dedupKey = "b")
        val original = Archive(profile, listOf(base))
        assertEquals(1, planImport(original, listOf(cross)).conflicts.size)
        assertEquals(1, planImport(original, listOf(cross.copy(measuredAt = 120000L))).additions.size)
        val exact = base.copy(id = 3, weightKg = 70.09901, dedupKey = "exact")
        assertEquals(1, planImport(original, listOf(exact), compare = FieldCompare.Csv(emptySet())).duplicates)
        val changedKey = base.copy(weightKg = 88.0)
        assertEquals(1, planImport(original, listOf(changedKey)).conflicts.size)
    }

    @Test fun trashMetadataCountsWithoutBlockingCleanupOfOldOversizeArchives() {
        val stamp = now.toEpochMilli()
        val extra = ArchiveCodec.rowSize(row.copy(deletedAt = stamp)) - ArchiveCodec.rowSize(row)
        assertTrue(extra > 0)
        ArchiveUsage(MAX_ROWS, MAX_BYTES - extra).checkTrash(row, stamp)
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveUsage(MAX_ROWS, MAX_BYTES - extra + 1).checkTrash(row, stamp)
        }
        ArchiveUsage(MAX_ROWS + 1, MAX_BYTES + 1L).checkTrash(row, stamp)
    }

    @Test fun indexedDuplicateScanMatchesReferenceOrdering() {
        val random = kotlin.random.Random(229)
        val rows = List(600) { i ->
            row.copy(id = i.toLong() + 1, weightKg = 69.0 + random.nextInt(400) / 100.0,
                source = if (i % 3 == 0) "广播" else "历史", measuredAt = random.nextLong(300) * 1000)
        }.sortedWith(compareByDescending<MeasurementEntity> { it.measuredAt }.thenByDescending { it.id })
        val expected = rows.mapIndexedNotNull { i, record ->
            rows.subList(i + 1, rows.size).firstOrNull { record.similarTo(it) }?.let { record to it }
        }
        assertEquals(expected, suspectedDuplicates(rows))
    }

    @Test fun densePreviewWithAndWithoutMatchingKeys() {
        val rows = List(500) { i ->
            row.copy(id = i + 1L, dedupKey = "item$i", weightKg = 50.0 + i * 0.01)
        }
        val archive = Archive(profile, rows)
        val renamed = rows.map { it.copy(dedupKey = "other" + it.id) }
        for (items in listOf(rows, renamed)) {
            val times = List(13) {
                val start = System.nanoTime()
                val plan = if (items === rows) planImport(archive, items, archive)
                    else planImport(archive, items, compare = FieldCompare.Csv(emptySet()))
                assertEquals(500, plan.duplicates)
                assertTrue(plan.additions.isEmpty() && plan.conflicts.isEmpty())
                (System.nanoTime() - start) / 1000
            }.drop(3).sorted()
            println("keysMatch=${items === rows} medianUs=${(times[4] + times[5]) / 2} maxUs=${times.last()}")
        }
    }
}
