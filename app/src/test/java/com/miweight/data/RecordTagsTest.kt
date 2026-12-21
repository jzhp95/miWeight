package com.miweight.data

import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.zip.GZIPInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordTagsTest {
    private val now = Instant.parse("2026-06-01T04:00:00Z")
    private val zone = ZoneId.of("Asia/Shanghai")
    private val goal = Goal(
        startAt = 1_700_000_000_000,
        startCentiKg = 8000,
        targetCentiKg = 7500,
        deadlineEpochDay = LocalDate.of(2026, 12, 1).toEpochDay(),
    )

    @Test
    fun bitsStayFixedAndExclusiveTagsReplaceThenUndo() {
        assertEquals(
            listOf("空腹", "餐后", "运动后", "睡前", "经期", "其他"),
            RecordTag.entries.map { it.label },
        )
        assertEquals(listOf(0, 1, 2, 3, 4, 5), RecordTag.entries.map { it.bit })
        var mask = RecordTags.toggle(0, RecordTag.Fasting)
        assertEquals(RecordTags.mask(RecordTag.Fasting), mask)
        mask = RecordTags.toggle(mask, RecordTag.AfterMeal)
        assertEquals(RecordTags.mask(RecordTag.AfterMeal), mask)
        mask = RecordTags.toggle(mask, RecordTag.Fasting)
        assertEquals(RecordTags.mask(RecordTag.Fasting), mask)
        mask = RecordTags.toggle(mask, RecordTag.Fasting)
        assertEquals(0, mask)
        mask = RecordTags.mask(RecordTag.AfterExercise, RecordTag.BeforeSleep, RecordTag.Menstrual, RecordTag.Other)
        for (tag in listOf(RecordTag.AfterExercise, RecordTag.BeforeSleep, RecordTag.Menstrual, RecordTag.Other)) {
            mask = RecordTags.toggle(mask, tag)
        }
        assertEquals(0, mask)
        assertEquals("a".repeat(500), normalizeNote("  ${"a".repeat(500)}  "))
        assertNull(normalizeNote("   "))
        val tooLong = assertThrows(IllegalArgumentException::class.java) { normalizeNote("a".repeat(501)) }
        assertEquals("备注过长", tooLong.message)
    }

    @Test
    fun conflictingTagsAreNotWritten() {
        val kept = RecordTags.mask(RecordTag.BeforeSleep)
        val conflict = RecordTag.Fasting.mask or RecordTag.AfterMeal.mask
        val error = assertThrows(IllegalArgumentException::class.java) { RecordTags.checked(conflict) }
        assertTrue(error.message!!.contains("空腹"))
        val row = manual().copy(tagsMask = kept)
        val unchanged = row.withAnnotation("只改备注", conflict)
        assertEquals(kept, unchanged.tagsMask)
        assertEquals("只改备注", unchanged.note)
        assertEquals(row.weightKg, unchanged.weightKg, 0.0)
    }

    @Test
    fun originDecidesWhoMayEditWeight() {
        val manual = manual()
        val csv = manual.copy(deviceName = "CSV 导入")
        val scale = manual.copy(source = "实时称重", deviceName = "体脂秤", deviceAddress = "AA:BB:CC:DD:EE:FF", rawHex = "DEAD", impedance = 500, weightRaw = 14000)
        val namedManual = manual.copy(deviceName = "别名")
        assertEquals(RecordOrigin.Manual, manual.recordOrigin())
        assertEquals(RecordOrigin.Csv, csv.recordOrigin())
        assertEquals(RecordOrigin.ScaleOrOther, scale.recordOrigin())
        assertEquals(RecordOrigin.ScaleOrOther, namedManual.recordOrigin())
        assertTrue(manual.allowsWeightEdit())
        assertFalse(csv.allowsWeightEdit())
        assertFalse(scale.allowsWeightEdit())
        val entry = ManualMeasurement.parse("71.25", LocalDateTime.of(2026, 5, 1, 8, 0), now, zone)
        val edited = manual.copy(tagsMask = RecordTags.mask(RecordTag.Fasting, RecordTag.Other))
            .withManualEdit(entry, UserProfile(), "新备注")
        assertEquals(RecordTags.mask(RecordTag.Fasting, RecordTag.Other), edited.tagsMask)
        assertEquals(71.25, edited.weightKg, 0.0)
        assertEquals(manual.id, edited.id)
        assertEquals(manual.recordedAt, edited.recordedAt)
        assertEquals("新备注", edited.note)
        val refused = assertThrows(IllegalArgumentException::class.java) {
            csv.applyingEdit(entry, UserProfile(), "不能改体重", RecordTags.mask(RecordTag.BeforeSleep))
        }
        assertTrue(refused.message!!.contains("体重"))
        val annotated = csv.applyingEdit(null, UserProfile(), "只改备注", RecordTags.mask(RecordTag.BeforeSleep))
        assertEquals(csv.weightKg, annotated.weightKg, 0.0)
        assertEquals(csv.measuredAt, annotated.measuredAt)
        assertEquals(csv.dedupKey, annotated.dedupKey)
        assertEquals(csv.rawHex, annotated.rawHex)
        assertEquals(csv.impedance, annotated.impedance)
        assertEquals("只改备注", annotated.note)
        assertEquals(RecordTags.mask(RecordTag.BeforeSleep), annotated.tagsMask)
        val metrics = MeasurementMapper.applyMetrics(edited, UserProfile())
        assertEquals(edited.tagsMask, metrics.tagsMask)
        val scaleKept = scale.applyingEdit(null, UserProfile(), "秤备注", RecordTags.mask(RecordTag.AfterExercise))
        assertEquals(scale.weightKg, scaleKept.weightKg, 0.0)
        assertEquals(scale.weightRaw, scaleKept.weightRaw)
        assertEquals(scale.rawHex, scaleKept.rawHex)
        assertEquals(scale.impedance, scaleKept.impedance)
        assertEquals("DEAD", scaleKept.rawHex)
    }

    @Test
    fun v1AndV2ReadAsZeroWhileV3KeepsTagsAndGoal() {
        val v1 = ArchiveCodec.read(resource("qingheng-v1-sample.qh").inputStream(), now)
        assertEquals(ARCHIVE_VERSION_V1, v1.format)
        assertEquals(0, v1.rows.single().tagsMask)
        assertNull(v1.goal)
        assertEquals("备注", v1.rows.single().note)
        val v2 = ArchiveCodec.read(resource("qingheng-v2-goal.qh").inputStream(), now)
        assertEquals("5d821ecdc3591c2d20388ae1294075008155dcd0af9d9a44aa7d538810963df2", sha256(resource("qingheng-v2-goal.qh")))
        assertEquals(ARCHIVE_VERSION_V2, v2.format)
        assertEquals(0, v2.rows.single().tagsMask)
        assertEquals(goal, v2.goal)
        assertEquals("备注", v2.rows.single().note)
        val plain = ArchiveCodec.read(resource("qingheng-v2-nogoal.qh").inputStream(), now)
        assertEquals("746a82d6d015054e26a6cc398903d1927f4f2b5e062351ccae9d4740cc24eb11", sha256(resource("qingheng-v2-nogoal.qh")))
        assertEquals(ARCHIVE_VERSION_V2, plain.format)
        assertNull(plain.goal)
        assertEquals(0, plain.rows.single().tagsMask)

        val tagged = manual().copy(tagsMask = RecordTags.mask(RecordTag.Fasting, RecordTag.Menstrual), deletedAt = null)
        val written = Archive(UserProfile(), listOf(tagged), goal)
        val back = roundTrip(written)
        assertEquals(ARCHIVE_VERSION, back.format)
        assertEquals("QINGHENG/3", back.format)
        assertEquals(tagged.tagsMask, back.rows.single().tagsMask)
        assertEquals(goal, back.goal)
        assertEquals("备注", back.rows.single().note)
        val v2Bytes = gunzip(resource("qingheng-v2-nogoal.qh"))
        val v3Bytes = gunzip(ByteArrayOutputStream().also {
            ArchiveCodec.write(Archive(UserProfile(), listOf(manual())), it)
        }.toByteArray())
        assertEquals('2'.code.toByte(), v2Bytes[11])
        assertEquals('3'.code.toByte(), v3Bytes[11])
        val v2Body = v2Bytes.copyOfRange(12, v2Bytes.size)
        val v3Body = v3Bytes.copyOfRange(12, v3Bytes.size)
        assertEquals(v2Body.dropLast(1).toList(), v3Body.dropLast(5).toList())
        assertEquals(listOf(0, 0, 0, 0, 0), v3Body.takeLast(5).map { it.toInt() })
        val withGoal = gunzip(ByteArrayOutputStream().also { ArchiveCodec.write(written, it) }.toByteArray())
        val tail = ByteArrayOutputStream()
        java.io.DataOutputStream(tail).use { out ->
            out.writeBoolean(true)
            out.writeLong(goal.startAt)
            out.writeInt(goal.startCentiKg)
            out.writeInt(goal.targetCentiKg)
            out.writeBoolean(true)
            out.writeLong(goal.deadlineEpochDay!!)
        }
        assertArrayEquals(tail.toByteArray(), withGoal.copyOfRange(withGoal.size - tail.size(), withGoal.size))
        val maskAt = withGoal.size - tail.size() - 4
        assertEquals(tagged.tagsMask, java.nio.ByteBuffer.wrap(withGoal, maskAt, 4).int)
    }

    @Test
    fun migrationSnapshotKeepsTheGoalOnV2() {
        val dir = Files.createTempDirectory("tag-snapshot").toFile()
        val shots = Snapshots(dir) { 1_700_000_000_000L }
        shots.save(Archive(UserProfile(), listOf(manual()), goal), "升级前", version = ARCHIVE_VERSION_V2)
        val stored = ArchiveCodec.readLocal(shots.list().single())
        assertEquals(ARCHIVE_VERSION_V2, stored.format)
        assertEquals(goal, stored.goal)
        assertEquals(0, stored.rows.single().tagsMask)
        assertEquals("备注", stored.rows.single().note)
        val refused = assertThrows(IllegalArgumentException::class.java) {
            shots.save(Archive(UserProfile(), listOf(manual().copy(tagsMask = 1)), goal), "升级前", version = ARCHIVE_VERSION_V2)
        }
        assertTrue(refused.message!!.contains("标签"))
        assertEquals(5, ROOM_VERSION)
        assertEquals(listOf(1 to 2, 2 to 3, 3 to 4, 4 to 5), ROOM_MIGRATION_STEPS)
        assertEquals(
            "ALTER TABLE measurements ADD COLUMN tagsMask INTEGER NOT NULL DEFAULT 0",
            TAGS_COLUMN_SQL,
        )
    }

    @Test
    fun fullCsvAppendsTagsAndSummaryOmitsMenstrualText() {
        val row = manual().copy(
            deviceName = "CSV 导入",
            tagsMask = RecordTags.mask(RecordTag.Menstrual, RecordTag.Other),
            note = "SENTINEL_NOTE",
            deviceAddress = "AA:BB:SENTINEL",
        )
        val full = renderCsv(listOf(row), CsvScope.Full)
        val header = full.lineSequence().first().removePrefix("\uFEFF").trimEnd()
        assertTrue(header.endsWith(",标签"))
        assertTrue(full.contains("经期|其他"))
        assertEquals("标签", describeExport(CsvScope.Full).fields.last())
        val summary = renderCsv(listOf(row), CsvScope.Summary)
        assertFalse(summary.contains("经期"))
        assertFalse(summary.contains("标签"))
        assertFalse(summary.contains("其他"))
        assertFalse(summary.contains("SENTINEL_NOTE"))
        assertFalse(describeExport(CsvScope.Summary).fields.any { it.contains("标签") || it.contains("经期") })
        val imported = parseCsv(full, Archive(UserProfile(), emptyList()), now, zone)
        assertEquals(row.tagsMask, imported.additions.single().tagsMask)
        val old = "测量时间,体重kg\r\n2026-05-01 08:00:00,70\r\n"
        val legacy = parseCsv(old, Archive(UserProfile(), emptyList()), now, zone)
        assertEquals(0, legacy.additions.single().tagsMask)
        assertTrue(legacy.errors.isEmpty())
        assertFalse(legacy.ignoredColumns.contains("标签"))
        val unknown = "测量时间,体重kg,标签\r\n2026-05-01 08:00:00,70,空腹|神秘\r\n"
        val bad = parseCsv(unknown, Archive(UserProfile(), emptyList()), now, zone)
        assertTrue(bad.additions.isEmpty())
        assertTrue(bad.errors.single().contains("标签"))
        val clash = parseCsv(
            "测量时间,体重kg,标签\r\n2026-05-01 08:00:00,70,空腹|餐后\r\n",
            Archive(UserProfile(), emptyList()),
            now,
            zone,
        )
        assertTrue(clash.additions.isEmpty())
        assertTrue(clash.errors.single().contains("标签"))
        val longNote = "测量时间,体重kg,备注\r\n2026-05-01 08:00:00,70,${"字".repeat(501)}\r\n"
        assertTrue(parseCsv(longNote, Archive(UserProfile(), emptyList()), now, zone).errors.single().contains("备注过长"))
    }

    private fun roundTrip(archive: Archive): Archive {
        val bytes = ByteArrayOutputStream().also { ArchiveCodec.write(archive, it) }.toByteArray()
        return ArchiveCodec.read(bytes.inputStream(), now)
    }

    private fun resource(name: String) = javaClass.classLoader.getResourceAsStream(name)!!.readBytes()

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun gunzip(bytes: ByteArray) = GZIPInputStream(bytes.inputStream()).readBytes()

    private fun manual() = MeasurementEntity(
        id = 7,
        dedupKey = "manual|1700000000000|7000",
        recordedAt = 1_700_000_000_000,
        measuredAt = 1_700_000_000_000,
        scaleTimeValid = false,
        deviceAddress = "",
        deviceName = "",
        source = ManualMeasurement.SOURCE,
        rssi = null,
        weightKg = 70.0,
        weightNative = 70.0,
        weightRaw = 0,
        unit = "KG",
        impedance = null,
        stabilized = false,
        control0 = 0,
        control1 = 0,
        rawHex = "",
        note = "备注",
        deletedAt = 1_700_000_000_000,
    )
}
