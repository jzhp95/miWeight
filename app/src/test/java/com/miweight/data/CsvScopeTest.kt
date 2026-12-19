package com.miweight.data

import java.nio.file.Files
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvScopeTest {
    private val now = Instant.parse("2026-01-08T04:00:00Z")
    private val zone = ZoneId.of("Asia/Shanghai")
    private val note = "SENTINEL_NOTE_9f3a"
    private val address = "AA:BB:SENTINEL:ADDR"
    private val frame = "DEADBEEF_FRAME_SENTINEL"

    @Test fun summaryRoundTripHidesSentinels() {
        val row = sample().copy(note = note, deviceAddress = address, rawHex = frame, deviceName = "秤A")
        val text = renderCsv(listOf(row), CsvScope.Summary)
        assertTrue(text.startsWith("\uFEFF"))
        assertTrue(text.contains("测量时间,体重kg,体脂率,肌肉量kg,水分率"))
        assertFalse(text.contains(note))
        assertFalse(text.contains(address))
        assertFalse(text.contains(frame))
        assertFalse(text.contains("秤A"))
        val plan = parseCsv(text, Archive(UserProfile(), emptyList()), now, zone)
        val imported = plan.additions.single()
        assertEquals(70.5, imported.weightKg, 0.0)
        assertEquals(21.5, imported.bodyFat)
        assertEquals(30.25, imported.muscleKg)
        assertEquals(55.0, imported.water)
        assertNull(imported.note)
        assertEquals("", imported.deviceAddress)
        assertEquals("", imported.rawHex)
    }

    @Test fun fullExportKeepsCommaNewlineAndFormulaAsText() {
        val row = sample().copy(note = "=1+1,\"两行\"\n下一行")
        val text = renderCsv(listOf(row), CsvScope.Full)
        assertTrue(text.startsWith("\uFEFF"))
        assertTrue(text.contains(csvHeader(CsvScope.Full)))
        assertTrue(text.contains("'=1+1"))
        assertFalse(text.lineSequence().any { line -> line.startsWith("=") })
        val plan = parseCsv(text, Archive(UserProfile(), emptyList()), now, zone)
        assertEquals(1, plan.additions.size)
        val imported = plan.additions.single().note.orEmpty()
        assertTrue(imported.startsWith("'"))
        assertTrue(imported.contains("两行"))
        assertTrue(imported.contains("下一行"))
        assertEquals(row.weightKg, plan.additions.single().weightKg, 0.0)
    }

    @Test fun exportCopyDescribesScope() {
        val summary = describeExport(CsvScope.Summary)
        assertEquals(listOf("测量时间", "体重kg", "体脂率", "肌肉量kg", "水分率"), summary.fields)
        assertNull(summary.privacy)
        val full = describeExport(CsvScope.Full)
        assertTrue(full.fields.contains("设备地址"))
        assertTrue(full.fields.contains("原始数据"))
        assertTrue(full.fields.contains("备注"))
        assertTrue(full.privacy!!.contains("设备地址"))
        assertTrue(full.privacy.contains("原始数据"))
        assertTrue(full.privacy.contains("资料"))
        assertTrue(full.privacy.contains("备注"))
    }

    @Test fun missingShareTargetIsExplained() {
        assertEquals("没有可分享的应用", shareBlock(0))
        assertNull(shareBlock(1))
    }

    @Test fun selectionMustMatchEvenWhenCountIsUnchanged() {
        val approved = listOf(sample())
        for (scope in CsvScope.entries) {
            val modified = sample().copy(note = "新备注")
            val added = sample().copy(id = 88)
            for (current in listOf(listOf(modified), listOf(added), approved + added, emptyList())) {
                val error = runCatching { verifiedExport(approved, current, scope) }.exceptionOrNull()
                assertEquals("记录已变化，请重新确认导出", error?.message)
            }
            assertEquals(renderCsv(approved, scope), verifiedExport(approved, approved, scope))
        }
    }

    @Test fun sameMillisecondAcrossInstancesAndReasons() {
        val dir = Files.createTempDirectory("snapshots").toFile()
        val empty = Archive(UserProfile(), emptyList())
        val now = 1700000000000L
        ArchiveCodec.write(empty, dir.resolve("$now-升级前.qh").outputStream())
        repeat(6) { index ->
            Snapshots(dir) { now }.save(empty.copy(rows = listOf(sample().copy(id = index + 1L))),
                if (index % 2 == 0) "恢复前" else "合并前")
        }
        assertEquals(listOf(6L, 5L, 4L, 3L, 2L), Snapshots(dir).list().map {
            ArchiveCodec.read(it.inputStream()).rows.single().id
        })
    }

    @Test fun startupPurgesOnlyOldExportFiles() {
        val root = Files.createTempDirectory("exports").toFile()
        val exports = java.io.File(root, "exports").apply { mkdirs() }
        val shots = java.io.File(root, "snapshots").apply { mkdirs() }
        val keepShot = java.io.File(shots, "1-升级前-1.qh").apply { writeText("shot") }
        val fresh = java.io.File(exports, "miweight-111.csv").apply { writeText("a") }
        val stale = java.io.File(exports, "miweight-222.csv").apply { writeText("b") }
        val unrelated = exports.resolve("stale.csv").apply { writeText("keep") }
        val now = 1_800_000_000_000L
        unrelated.setLastModified(now - EXPORT_MAX_AGE_MS - 1)
        fresh.setLastModified(now - 23 * 3_600_000L)
        stale.setLastModified(now - 24 * 3_600_000L - 1)
        purgeExpiredExports(exports, now)
        assertTrue(fresh.exists())
        assertFalse(stale.exists())
        assertTrue(unrelated.exists())
        assertTrue(keepShot.exists())
        assertEquals("shot", keepShot.readText())
    }
}

private fun sample() = MeasurementEntity(
    id = 4,
    dedupKey = "csv|1|70.5",
    recordedAt = 1_700_000_000_000,
    measuredAt = 1_735_000_000_000,
    scaleTimeValid = false,
    deviceAddress = "",
    deviceName = "CSV 导入",
    source = ManualMeasurement.SOURCE,
    rssi = null,
    weightKg = 70.5,
    weightNative = 70.5,
    weightRaw = 0,
    unit = "KG",
    impedance = null,
    stabilized = false,
    control0 = 0,
    control1 = 0,
    rawHex = "",
    bodyFat = 21.5,
    muscleKg = 30.25,
    water = 55.0,
)
