package com.miweight.data

import android.database.Cursor
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalArchiveTest {
    private val now = Instant.parse("2026-06-01T00:00:00Z")
    private val row = v1Row()
    private val goal = Goal(
        startAt = 1_700_000_000_000,
        startCentiKg = 8000,
        targetCentiKg = 7500,
        deadlineEpochDay = LocalDate.of(2026, 12, 1).toEpochDay(),
    )

    @Test
    fun fixedV1BytesReadAsNoGoalAndKeepNote() {
        val bytes = javaClass.classLoader.getResourceAsStream("qingheng-v1-sample.qh")!!.readBytes()
        assertEquals(
            "3ae4427e834b75855d8ab72b0a76487338481d12fa8a299561d5b981bde4338d",
            sha256(bytes),
        )
        var saves = 0
        val archive = ArchiveCodec.read(bytes.inputStream(), now).also { saves++ }
        assertEquals(1, saves)
        assertEquals(ARCHIVE_VERSION_V1, archive.format)
        assertNull(archive.goal)
        assertEquals(UserProfile(), archive.profile)
        assertEquals(row.note, archive.rows.single().note)
        assertEquals(row.deletedAt, archive.rows.single().deletedAt)
        assertEquals(row.weightKg, archive.rows.single().weightKg, 0.0)
        assertEquals(row.dedupKey, archive.rows.single().dedupKey)
    }

    @Test
    fun v2GoalAbsentPresentAndExpiredRoundTrip() {
        val absent = Archive(UserProfile(), listOf(row))
        val present = absent.copy(goal = goal)
        val expired = absent.copy(
            goal = goal.copy(
                startAt = LocalDate.of(2026, 5, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                deadlineEpochDay = LocalDate.of(2026, 5, 20).toEpochDay(),
            ),
        )
        val keptAfterDelete = Archive(UserProfile(), emptyList(), goal)
        assertEquals(absent, roundTrip(absent))
        assertEquals(present, roundTrip(present))
        assertEquals(expired, roundTrip(expired))
        assertEquals(keptAfterDelete, roundTrip(keptAfterDelete))
        assertNull(roundTrip(absent).goal)
        assertEquals(ARCHIVE_VERSION, roundTrip(present).format)
    }

    @Test
    fun v2KeepsTheV1FieldOrderAndAppendsTheGoalTail() {
        val v1 = gunzip(javaClass.classLoader.getResourceAsStream("qingheng-v1-sample.qh")!!.readBytes())
        val v2 = gunzip(javaClass.classLoader.getResourceAsStream("qingheng-v2-nogoal.qh")!!.readBytes())
        assertEquals('1'.code.toByte(), v1[11])
        assertEquals('2'.code.toByte(), v2[11])
        assertEquals(v1.copyOfRange(12, v1.size).toList(), v2.copyOfRange(12, v2.size - 1).toList())
        assertEquals(0, v2.last().toInt())
        val payload = gunzip(ByteArrayOutputStream().also { ArchiveCodec.write(Archive(UserProfile(), listOf(row), goal), it) }.toByteArray())
        val tail = ByteArrayOutputStream()
        java.io.DataOutputStream(tail).use { out ->
            out.writeBoolean(true)
            out.writeLong(goal.startAt)
            out.writeInt(goal.startCentiKg)
            out.writeInt(goal.targetCentiKg)
            out.writeBoolean(true)
            out.writeLong(goal.deadlineEpochDay!!)
        }
        assertArrayEquals(tail.toByteArray(), payload.copyOfRange(payload.size - tail.size(), payload.size))
    }

    @Test
    fun goalChangeInvalidatesTheSameRecords() {
        val original = Archive(UserProfile(), listOf(row), goal)
        val plan = planImport(original, emptyList(), original)
        assertFalse(plan.invalidatedBy(original))
        assertTrue(plan.invalidatedBy(original.copy(goal = goal.copy(targetCentiKg = 7400))))
        assertTrue(plan.invalidatedBy(original.copy(goal = null)))
    }

    @Test
    fun illegalGoalAndUnknownVersionDoNotSave() {
        val payload = gunzip(ByteArrayOutputStream().also {
            ArchiveCodec.write(Archive(UserProfile(), listOf(row), goal.copy(deadlineEpochDay = null)), it)
        }.toByteArray())
        val patched = payload.copyOf()
        putInt(patched, patched.size - 5, goal.startCentiKg)
        var saves = 0
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveCodec.read(gzip(patched).inputStream(), now).also { saves++ }
        }
        val unknown = gunzip(javaClass.classLoader.getResourceAsStream("qingheng-v1-sample.qh")!!.readBytes())
        unknown[11] = '9'.code.toByte()
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveCodec.read(gzip(unknown).inputStream(), now).also { saves++ }
        }
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveCodec.write(Archive(UserProfile(), emptyList(), goal.copy(targetCentiKg = goal.startCentiKg)), ByteArrayOutputStream())
            saves++
        }
        assertEquals(0, saves)
    }

    @Test
    fun replaceClearsAMissingGoalAndMergeKeepsTheLocalOne() {
        val incoming = goal.copy(targetCentiKg = 7400)
        assertEquals(goal, goalAfterImport(goal, incoming, replace = false))
        assertEquals(goal, goalAfterImport(goal, null, replace = false))
        assertNull(goalAfterImport(goal, null, replace = true))
        assertEquals(incoming, goalAfterImport(goal, incoming, replace = true))
        assertEquals("合并保留本机体重目标。", goalTransferNote(replace = false, incoming = null))
        assertEquals("完整替换将清空本机体重目标。", goalTransferNote(replace = true, incoming = null))
        assertEquals("完整替换将改用文件中的体重目标。", goalTransferNote(replace = true, incoming = incoming))
    }

    @Test
    fun endingRequiresConfirmationAndDoesNotDropMeasurements() {
        val ids = listOf(row.id)
        assertEquals(goal to ids, finishGoal(confirmed = false, goal = goal, measurementIds = ids))
        assertEquals(null to ids, finishGoal(confirmed = true, goal = goal, measurementIds = ids))
    }

    @Test
    fun editKeepsTheStartAndANewDirectionMustBeRecreated() {
        val latest = row.copy(deletedAt = null, weightKg = 78.0, weightNative = 78.0)
        val flipped = goal.copy(targetCentiKg = 8500)
        val error = assertThrows(IllegalArgumentException::class.java) {
            resolveGoalWrite(goal, flipped, latest, now, ZoneOffset.UTC, latest.confirm(), goal)
        }
        assertTrue(error.message!!.contains("结束"))
        val edited = resolveGoalWrite(
            goal,
            goal.copy(targetCentiKg = 7400, deadlineEpochDay = LocalDate.of(2026, 12, 2).toEpochDay()),
            latest,
            now,
            ZoneOffset.UTC,
            latest.confirm(),
            goal,
        )
        assertEquals(goal.startAt, edited.startAt)
        assertEquals(goal.startCentiKg, edited.startCentiKg)
        assertEquals(7400, edited.targetCentiKg)
        assertEquals(1, edited.id)
    }

    @Test
    fun staleOrMissingLatestDoesNotProduceAGoal() {
        var writes = 0
        val latest = row.copy(deletedAt = null, weightKg = 70.0, weightNative = 70.0)
        val proposed = Goal(startAt = now.toEpochMilli(), startCentiKg = 6900, targetCentiKg = 6500)
        val stale = assertThrows(IllegalArgumentException::class.java) {
            resolveGoalWrite(null, proposed, latest, now, ZoneOffset.UTC, latest.confirm(), null).also { writes++ }
        }
        assertTrue(stale.message!!.contains("核对"))
        val missing = assertThrows(IllegalArgumentException::class.java) {
            resolveGoalWrite(null, proposed.copy(startCentiKg = 7000), null, now, ZoneOffset.UTC, null, null).also { writes++ }
        }
        assertTrue(missing.message!!.contains("先称重或补录"))
        val sameDay = assertThrows(IllegalArgumentException::class.java) {
            resolveGoalWrite(
                null,
                proposed.copy(startCentiKg = 7000, deadlineEpochDay = LocalDate.of(2026, 6, 1).toEpochDay()),
                latest,
                now,
                ZoneOffset.UTC,
                latest.confirm(),
                null,
            ).also { writes++ }
        }
        assertTrue(sameDay.message!!.contains("晚于"))
        assertEquals(0, writes)
        assertEquals(7001, 70.005.toCentiKg())
        assertEquals(7000, 70.004.toCentiKg())
    }

    @Test
    fun legacyUpgradeSnapshotStaysOnV1AndRoom3AddsTheGoalTable() {
        val dir = Files.createTempDirectory("goal-snapshot").toFile()
        val shots = Snapshots(dir) { 1_700_000_000_000L }
        shots.save(Archive(UserProfile(), listOf(row)), "升级前", legacy = true)
        val stored = ArchiveCodec.readLocal(shots.list().single())
        assertEquals(ARCHIVE_VERSION_V1, stored.format)
        assertNull(stored.goal)
        assertEquals("备注", stored.rows.single().note)
        assertEquals(listOf(1 to 2, 2 to 3, 3 to 4, 4 to 5), ROOM_MIGRATION_STEPS)
        assertEquals(5, ROOM_VERSION)
        assertTrue(GOAL_TABLE_SQL.contains("weight_goal"))
        assertTrue(GOAL_TABLE_SQL.contains("startAt"))
        assertTrue(GOAL_TABLE_SQL.contains("startCentiKg"))
        assertTrue(GOAL_TABLE_SQL.contains("targetCentiKg"))
        assertTrue(GOAL_TABLE_SQL.contains("deadlineEpochDay"))
        assertTrue(GOAL_TABLE_SQL.contains("PRIMARY KEY"))
        val cursor = RowCursor(v2Columns())
        assertTrue(cursor.moveToNext())
        val read = cursor.storedMeasurement()
        assertEquals("备注", read.note)
        assertEquals(0, read.tagsMask)
        assertEquals(row.deletedAt, read.deletedAt)
        assertEquals(row.id, read.id)
        assertEquals(row.weightKg, read.weightKg, 0.0)
    }

    @Test
    fun impossibleOrEarlyOrFutureGoalDatesAreRejectedAndStoredValuesDoNotCrash() {
        val early = goal.copy(deadlineEpochDay = LocalDate.of(2020, 1, 1).toEpochDay())
        assertThrows(IllegalArgumentException::class.java) { roundTrip(Archive(UserProfile(), listOf(row), early)) }
        val future = goal.copy(startAt = now.plusSeconds(3600).toEpochMilli(), deadlineEpochDay = null)
        assertThrows(IllegalArgumentException::class.java) { roundTrip(Archive(UserProfile(), listOf(row), future)) }
        val payload = gunzip(ByteArrayOutputStream().also {
            ArchiveCodec.write(Archive(UserProfile(), listOf(row), goal), it)
        }.toByteArray())
        putLong(payload, payload.size - 8, Long.MAX_VALUE)
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveCodec.read(gzip(payload).inputStream(), now)
        }
        val progress = goal.copy(deadlineEpochDay = Long.MAX_VALUE).progress(7800, LocalDate.of(2026, 6, 1))
        assertEquals(GOAL_DATE_INVALID, progress.deadlineHint)
        assertEquals("距目标 3.00 kg", progress.label)
    }

    @Test
    fun saveClockRejectsADeadlineThatWasValidYesterday() {
        val latest = row.copy(deletedAt = null, weightKg = 80.0, weightNative = 80.0)
        val opened = Instant.parse("2026-06-01T23:59:55Z")
        val proposed = Goal(
            startAt = opened.toEpochMilli(),
            startCentiKg = 8000,
            targetCentiKg = 7500,
            deadlineEpochDay = LocalDate.of(2026, 6, 2).toEpochDay(),
        )
        val rejected = assertThrows(IllegalArgumentException::class.java) {
            resolveGoalWrite(null, proposed, latest, opened.plusSeconds(10), ZoneOffset.UTC, latest.confirm(), null)
        }
        assertTrue(rejected.message!!.contains("晚于"))
        val kept = resolveGoalWrite(
            goal,
            goal.copy(targetCentiKg = 7400),
            latest,
            opened.plusSeconds(10),
            ZoneOffset.UTC,
            latest.confirm(),
            goal,
        )
        assertEquals(goal.startAt, kept.startAt)
    }

    @Test
    fun confirmedIdentityIsRecheckedForSameWeightDeletionAndALaterFrame() {
        val latest = row.copy(deletedAt = null, weightKg = 80.0, weightNative = 80.0, measuredAt = now.toEpochMilli())
        val proposed = Goal(now.toEpochMilli(), 8000, 7500)
        val sameWeight = latest.copy(id = latest.id + 1, dedupKey = "other")
        val differentId = assertThrows(IllegalArgumentException::class.java) {
            resolveGoalWrite(null, proposed, sameWeight, now, ZoneOffset.UTC, latest.confirm(), null)
        }
        assertTrue(differentId.message!!.contains("核对"))
        val deleted = assertThrows(IllegalArgumentException::class.java) {
            resolveGoalWrite(goal, goal.copy(targetCentiKg = 7400), null, now, ZoneOffset.UTC, latest.confirm(), goal)
        }
        assertTrue(deleted.message!!.contains("核对"))
        val later = latest.copy(id = latest.id + 2, dedupKey = "later", measuredAt = now.toEpochMilli())
        val raced = assertThrows(IllegalArgumentException::class.java) {
            resolveGoalWrite(null, proposed, later, now, ZoneOffset.UTC, latest.confirm(), null)
        }
        assertTrue(raced.message!!.contains("核对"))
        val replaced = assertThrows(IllegalArgumentException::class.java) {
            resolveGoalWrite(goal.copy(targetCentiKg = 7300), proposed, latest, now, ZoneOffset.UTC, latest.confirm(), goal)
        }
        assertTrue(replaced.message!!.contains("核对"))
    }

    @Test
    fun goalBytesStayInsideTheArchiveCapAndEndingReleasesCapacity() = kotlinx.coroutines.runBlocking {
        val plain = goal.copy(deadlineEpochDay = null)
        val base = Archive(UserProfile(), listOf(row))
        assertEquals(17L, ArchiveCodec.uncompressedSize(base.copy(goal = plain)) - ArchiveCodec.uncompressedSize(base))
        assertEquals(25L, ArchiveCodec.uncompressedSize(base.copy(goal = goal)) - ArchiveCodec.uncompressedSize(base))
        assertEquals(17L, goalTailBytes(plain) - goalTailBytes(null))
        assertEquals(25L, goalTailBytes(goal) - goalTailBytes(null))
        val atCap = ArchiveUsage(1, MAX_BYTES.toLong())
        assertThrows(ArchiveFull::class.java) { atCap.afterGoal(null, plain) }
        assertThrows(ArchiveFull::class.java) { atCap.afterGoal(null, goal) }
        val released = ArchiveUsage(1, MAX_BYTES + 25L).afterGoal(goal, null)
        assertEquals(MAX_BYTES.toLong(), released.bytes)
        val rows = List(1024) {
            row.copy(id = it + 1L, dedupKey = "k$it", deletedAt = null, rawHex = "a".repeat(30000))
        }
        val paddedBase = Archive(UserProfile(), rows)
        val pad = (MAX_BYTES - ArchiveCodec.uncompressedSize(paddedBase)).toInt()
        assertTrue(pad >= 0)
        val full = paddedBase.copy(rows = rows.mapIndexed { index, item ->
            item.copy(rawHex = item.rawHex + "a".repeat(pad / rows.size + if (index < pad % rows.size) 1 else 0))
        })
        assertEquals(MAX_BYTES.toLong(), ArchiveCodec.uncompressedSize(full))
        assertEquals(17L, ArchiveCodec.uncompressedSize(full.copy(goal = plain)) - MAX_BYTES)
        var writes = 0
        assertThrows(ArchiveFull::class.java) {
            kotlinx.coroutines.runBlocking {
                ArchiveCapacity().replaceGoal(null, plain, { full }) { writes++ }
            }
        }
        assertEquals(0, writes)
        var reads = 0
        val cached = ArchiveCapacity()
        cached.replaceGoal(null, null, { reads++; base }) { writes++ }
        assertEquals(1, reads)
        assertEquals(1, writes)
        cached.replaceGoal(null, null, { reads++; error("cached") }) { writes++ }
        assertEquals(1, reads)
        assertEquals(2, writes)
        assertTrue(LATEST_ON_OR_BEFORE.contains("deletedAt IS NULL"))
        assertTrue(LATEST_ON_OR_BEFORE.contains("measuredAt <= :nowMillis"))
        assertTrue(LATEST_ON_OR_BEFORE.contains("ORDER BY measuredAt DESC, id DESC"))
        assertTrue(LATEST_ON_OR_BEFORE.contains("LIMIT 1"))
    }

    private fun roundTrip(archive: Archive): Archive {
        val bytes = ByteArrayOutputStream().also { ArchiveCodec.write(archive, it) }.toByteArray()
        return ArchiveCodec.read(bytes.inputStream(), now)
    }
}

private fun v1Row() = MeasurementEntity(
    id = 7,
    dedupKey = "manual|1700000000000|7000",
    recordedAt = 1_700_000_000_000,
    measuredAt = 1_700_000_000_000,
    scaleTimeValid = false,
    deviceAddress = "",
    deviceName = "",
    source = "手动补录",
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

private fun v2Columns(): Map<String, Any?> = linkedMapOf(
    "id" to v1Row().id,
    "dedupKey" to v1Row().dedupKey,
    "recordedAt" to v1Row().recordedAt,
    "measuredAt" to v1Row().measuredAt,
    "scaleTimeValid" to 0,
    "deviceAddress" to v1Row().deviceAddress,
    "deviceName" to v1Row().deviceName,
    "source" to v1Row().source,
    "rssi" to null,
    "weightKg" to v1Row().weightKg,
    "weightNative" to v1Row().weightNative,
    "weightRaw" to v1Row().weightRaw,
    "unit" to v1Row().unit,
    "impedance" to null,
    "stabilized" to 0,
    "control0" to v1Row().control0,
    "control1" to v1Row().control1,
    "rawHex" to v1Row().rawHex,
    "sex" to null,
    "ageYears" to null,
    "heightCm" to null,
    "bmi" to null,
    "bmiLabel" to null,
    "bodyFat" to null,
    "bodyFatLabel" to null,
    "fatMassKg" to null,
    "fatVsIdealKg" to null,
    "water" to null,
    "waterLabel" to null,
    "muscleKg" to null,
    "musclePercent" to null,
    "boneKg" to null,
    "boneLabel" to null,
    "lbmKg" to null,
    "visceralFat" to null,
    "visceralLabel" to null,
    "bmr" to null,
    "protein" to null,
    "proteinLabel" to null,
    "idealWeightKg" to null,
    "metabolicAge" to null,
    "bodyType" to null,
    "note" to "备注",
    "deletedAt" to v1Row().deletedAt,
)

private class RowCursor(private val row: Map<String, Any?>) : Cursor {
    private val names = row.keys.toList()
    private var position = -1
    override fun moveToNext(): Boolean {
        position += 1
        return position == 0
    }
    override fun getColumnIndexOrThrow(name: String): Int {
        val index = names.indexOf(name)
        if (index < 0) throw IllegalArgumentException(name)
        return index
    }
    override fun isNull(index: Int) = row.getValue(names[index]) == null
    override fun getLong(index: Int) = (row.getValue(names[index]) as Number).toLong()
    override fun getInt(index: Int) = (row.getValue(names[index]) as Number).toInt()
    override fun getDouble(index: Int) = (row.getValue(names[index]) as Number).toDouble()
    override fun getString(index: Int) = row.getValue(names[index]) as String
    override fun close() = Unit
    override fun getCount() = 1
    override fun getPosition() = position
    override fun getColumnCount() = names.size
    override fun getColumnNames() = names.toTypedArray()
    override fun getColumnIndex(name: String) = names.indexOf(name)
    override fun getColumnName(index: Int) = names[index]
    override fun moveToFirst() = moveToPosition(0)
    override fun moveToPosition(pos: Int): Boolean {
        position = pos
        return pos == 0
    }
    override fun isFirst() = position == 0
    override fun isLast() = position == 0
    override fun isBeforeFirst() = position < 0
    override fun isAfterLast() = position > 0
    override fun getType(index: Int) = if (isNull(index)) Cursor.FIELD_TYPE_NULL else Cursor.FIELD_TYPE_STRING
    override fun getShort(index: Int) = getInt(index).toShort()
    override fun getFloat(index: Int) = getDouble(index).toFloat()
    override fun getBlob(index: Int) = ByteArray(0)
    override fun copyStringToBuffer(index: Int, buffer: android.database.CharArrayBuffer) = Unit
    override fun deactivate() = Unit
    override fun requery() = false
    override fun isClosed() = false
    override fun registerContentObserver(observer: android.database.ContentObserver) = Unit
    override fun unregisterContentObserver(observer: android.database.ContentObserver) = Unit
    override fun registerDataSetObserver(observer: android.database.DataSetObserver) = Unit
    override fun unregisterDataSetObserver(observer: android.database.DataSetObserver) = Unit
    override fun setNotificationUri(cr: android.content.ContentResolver, uri: android.net.Uri) = Unit
    override fun getNotificationUri() = null
    override fun getWantsAllOnMoveCalls() = false
    override fun getExtras() = android.os.Bundle()
    override fun setExtras(extras: android.os.Bundle) = Unit
    override fun respond(extras: android.os.Bundle) = android.os.Bundle()
    override fun move(offset: Int) = false
    override fun moveToLast() = false
    override fun moveToPrevious() = false
}

private fun sha256(bytes: ByteArray) =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

private fun gunzip(bytes: ByteArray) = GZIPInputStream(bytes.inputStream()).readBytes()

private fun gzip(bytes: ByteArray) = ByteArrayOutputStream().also { out ->
    GZIPOutputStream(out).use { it.write(bytes) }
}.toByteArray()

private fun MeasurementEntity.confirm() = ConfirmedReading(id, measuredAt, weightKg.toCentiKg())

private fun putInt(bytes: ByteArray, at: Int, value: Int) {
    bytes[at] = (value ushr 24).toByte()
    bytes[at + 1] = (value ushr 16).toByte()
    bytes[at + 2] = (value ushr 8).toByte()
    bytes[at + 3] = value.toByte()
}

private fun putLong(bytes: ByteArray, at: Int, value: Long) {
    for (shift in 56 downTo 0 step 8) bytes[at + (56 - shift) / 8] = (value ushr shift).toByte()
}
