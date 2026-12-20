package com.miweight.data

import com.miweight.protocol.Sex
import java.io.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal data class Archive(
    val profile: UserProfile,
    val rows: List<MeasurementEntity>,
    val goal: Goal? = null,
    val format: String = ARCHIVE_VERSION,
)

internal const val MAX_ROWS = 50000
internal const val MAX_BYTES = 32 * 1024 * 1024
internal const val ARCHIVE_VERSION_V1 = "QINGHENG/1"
internal const val ARCHIVE_VERSION_V2 = "QINGHENG/2"
internal const val ARCHIVE_VERSION = "QINGHENG/3"

internal fun goalTailBytes(goal: Goal?): Long {
    var size = 1L
    if (goal == null) return size
    size += 8 + 4 + 4 + 1
    if (goal.deadlineEpochDay != null) size += 8
    return size
}

// Versioned, fixed field order. No JVM object deserialization or executable content.
internal object ArchiveCodec {
    // Count the exact modified UTF-8 payload without retaining a second copy in memory.
    private class Counter : OutputStream() {
        var bytes = 0L
        override fun write(b: Int) { bytes++ }
        override fun write(b: ByteArray, off: Int, len: Int) { bytes += len }
    }

    fun uncompressedSize(archive: Archive, version: String = ARCHIVE_VERSION): Long {
        val sink = Counter()
        DataOutputStream(sink).writePayload(archive, version)
        return sink.bytes
    }

    fun encodedSize(archive: Archive): Long = uncompressedSize(archive, archive.format)

    fun rowSize(row: MeasurementEntity): Long {
        val sink = Counter()
        DataOutputStream(sink).writeRow(row, ARCHIVE_VERSION)
        return sink.bytes
    }

    // A full legacy file can grow by four bytes per row solely from the zero tag
    // fields. Only use a smaller encoding when it represents every field exactly.
    fun portableVersion(archive: Archive): String {
        if (uncompressedSize(archive) <= MAX_BYTES) return ARCHIVE_VERSION
        require(archive.rows.all { it.tagsMask == 0 }) { "备份超过 32 MiB，无法无损保存标签" }
        if (uncompressedSize(archive, ARCHIVE_VERSION_V2) <= MAX_BYTES) return ARCHIVE_VERSION_V2
        require(archive.goal == null && uncompressedSize(archive, ARCHIVE_VERSION_V1) <= MAX_BYTES) {
            "文件解压后超过 32 MB"
        }
        return ARCHIVE_VERSION_V1
    }

    fun write(archive: Archive, stream: OutputStream) {
        require(archive.rows.size <= MAX_ROWS) { "备份记录过多" }
        require(encodedSize(archive) <= MAX_BYTES) { "文件解压后超过 32 MB" }
        writeVersion(archive, stream, archive.format)
    }

    // Only private migration snapshots and rollback journals may contain legacy outliers.
    fun writeLocal(archive: Archive, stream: OutputStream) = writeSnapshot(archive, stream, ARCHIVE_VERSION)

    fun writeLegacy(archive: Archive, stream: OutputStream) {
        require(archive.goal == null) { "旧格式快照不能写入体重目标" }
        writeSnapshot(archive, stream, ARCHIVE_VERSION_V1)
    }

    internal fun writeSnapshot(archive: Archive, stream: OutputStream, version: String) =
        writeVersion(archive, stream, version)

    private fun writeVersion(archive: Archive, stream: OutputStream, version: String) {
        DataOutputStream(BufferedOutputStream(GZIPOutputStream(stream))).use { it.writePayload(archive, version) }
    }

    private fun DataOutputStream.writePayload(archive: Archive, version: String) {
        require(version == ARCHIVE_VERSION || version == ARCHIVE_VERSION_V2 || version == ARCHIVE_VERSION_V1) {
            "不支持的备份格式"
        }
        if (version != ARCHIVE_VERSION) require(archive.rows.all { it.tagsMask == 0 }) { "旧格式快照不能写入标签" }
        writeUTF(version)
        writeUTF(archive.profile.sex?.name.orEmpty())
        writeUTF(archive.profile.heightCm?.toString().orEmpty())
        writeUTF(archive.profile.birthday?.toString().orEmpty())
        writeInt(archive.rows.size)
        archive.rows.forEach { writeRow(it, version) }
        if (version == ARCHIVE_VERSION_V1) require(archive.goal == null) else writeGoal(archive.goal)
    }

    private fun DataOutputStream.writeGoal(goal: Goal?) {
        writeBoolean(goal != null)
        if (goal == null) return
        goal.checkArchiveSchedule(Instant.now())
        writeLong(goal.startAt)
        writeInt(goal.startCentiKg)
        writeInt(goal.targetCentiKg)
        writeBoolean(goal.deadlineEpochDay != null)
        if (goal.deadlineEpochDay != null) writeLong(goal.deadlineEpochDay)
    }

    fun read(stream: InputStream, now: Instant = Instant.now()): Archive {
        val archive = decode(GZIPInputStream(stream).limited(), MAX_ROWS)
        archive.profile.validateForSave(now.atZone(ZoneId.systemDefault()).toLocalDate())
        archive.rows.forEach { it.validateImported(now) }
        archive.goal?.checkArchiveSchedule(now)
        return archive
    }

    fun readLocal(file: File): Archive = file.inputStream().use {
        decode(GZIPInputStream(it), Int.MAX_VALUE)
    }

    private fun decode(stream: InputStream, rowLimit: Int): Archive =
        DataInputStream(BufferedInputStream(stream)).use { input ->
            val magic = input.readUTF()
            require(magic == ARCHIVE_VERSION || magic == ARCHIVE_VERSION_V2 || magic == ARCHIVE_VERSION_V1) {
                "不支持的备份格式"
            }
            val sex = input.readUTF().ifEmpty { null }?.let(Sex::valueOf)
            val height = input.readUTF().ifEmpty { null }?.toDouble()
            val birthday = input.readUTF().ifEmpty { null }?.let(LocalDate::parse)
            val count = input.readInt()
            require(count in 0..rowLimit) { "备份记录数量无效" }
            val rows = ArrayList<MeasurementEntity>(minOf(count, MAX_ROWS))
            val ids = HashSet<Long>()
            val keys = HashSet<String>()
            repeat(count) {
                val row = input.readRow(magic)
                require(row.id in 1 until Long.MAX_VALUE && row.dedupKey.isNotBlank() &&
                    ids.add(row.id) && keys.add(row.dedupKey)) { "备份记录标识无效或重复" }
                rows.add(row)
            }
            val goal = if (magic == ARCHIVE_VERSION_V1) null else input.readGoal()
            require(input.read() == -1)
            Archive(UserProfile(sex, height, birthday), rows, goal, magic)
        }

    private fun DataInputStream.readGoal(): Goal? {
        if (!readBoolean()) return null
        val goal = Goal(
            startAt = readLong(),
            startCentiKg = readInt(),
            targetCentiKg = readInt(),
            deadlineEpochDay = if (readBoolean()) readLong() else null,
        )
        goal.checkArchiveShape()
        return goal
    }

    private fun DataOutputStream.optional(value: Any?) {
        writeBoolean(value != null)
        if (value != null) writeUTF(value.toString())
    }

    private fun DataInputStream.optional(): String? = if (readBoolean()) readUTF() else null

    private fun DataOutputStream.writeRow(row: MeasurementEntity, version: String) {
        writeLong(row.id)
        writeUTF(row.dedupKey)
        writeLong(row.recordedAt)
        writeLong(row.measuredAt)
        writeBoolean(row.scaleTimeValid)
        writeUTF(row.deviceAddress)
        writeUTF(row.deviceName)
        writeUTF(row.source)
        optional(row.rssi)
        writeDouble(row.weightKg)
        writeDouble(row.weightNative)
        writeInt(row.weightRaw)
        writeUTF(row.unit)
        optional(row.impedance)
        writeBoolean(row.stabilized)
        writeInt(row.control0)
        writeInt(row.control1)
        writeUTF(row.rawHex)
        optional(row.sex)
        optional(row.ageYears)
        optional(row.heightCm)
        optional(row.bmi)
        optional(row.bmiLabel)
        optional(row.bodyFat)
        optional(row.bodyFatLabel)
        optional(row.fatMassKg)
        optional(row.fatVsIdealKg)
        optional(row.water)
        optional(row.waterLabel)
        optional(row.muscleKg)
        optional(row.musclePercent)
        optional(row.boneKg)
        optional(row.boneLabel)
        optional(row.lbmKg)
        optional(row.visceralFat)
        optional(row.visceralLabel)
        optional(row.bmr)
        optional(row.protein)
        optional(row.proteinLabel)
        optional(row.idealWeightKg)
        optional(row.metabolicAge)
        optional(row.bodyType)
        optional(row.note)
        optional(row.deletedAt)
        if (version == ARCHIVE_VERSION) writeInt(RecordTags.checked(row.tagsMask))
    }

    private fun DataInputStream.readRow(version: String) = MeasurementEntity(
        id = readLong(),
        dedupKey = readUTF(),
        recordedAt = readLong(),
        measuredAt = readLong(),
        scaleTimeValid = readBoolean(),
        deviceAddress = readUTF(),
        deviceName = readUTF(),
        source = readUTF(),
        rssi = optional()?.toInt(),
        weightKg = readDouble(),
        weightNative = readDouble(),
        weightRaw = readInt(),
        unit = readUTF(),
        impedance = optional()?.toInt(),
        stabilized = readBoolean(),
        control0 = readInt(),
        control1 = readInt(),
        rawHex = readUTF(),
        sex = optional(),
        ageYears = optional()?.toInt(),
        heightCm = optional()?.toDouble(),
        bmi = optional()?.toDouble(),
        bmiLabel = optional(),
        bodyFat = optional()?.toDouble(),
        bodyFatLabel = optional(),
        fatMassKg = optional()?.toDouble(),
        fatVsIdealKg = optional()?.toDouble(),
        water = optional()?.toDouble(),
        waterLabel = optional(),
        muscleKg = optional()?.toDouble(),
        musclePercent = optional()?.toDouble(),
        boneKg = optional()?.toDouble(),
        boneLabel = optional(),
        lbmKg = optional()?.toDouble(),
        visceralFat = optional()?.toDouble(),
        visceralLabel = optional(),
        bmr = optional()?.toDouble(),
        protein = optional()?.toDouble(),
        proteinLabel = optional(),
        idealWeightKg = optional()?.toDouble(),
        metabolicAge = optional()?.toInt(),
        bodyType = optional(),
        note = optional(),
        deletedAt = optional()?.toLong(),
        tagsMask = if (version == ARCHIVE_VERSION) RecordTags.checked(readInt()) else 0,
    )
}

internal fun InputStream.limited() = object : FilterInputStream(this) {
    private var count = 0
    private fun account(n: Int) {
        count += n
        require(count <= MAX_BYTES) { "文件解压后超过 32 MB" }
    }
    override fun read(): Int = super.read().also { if (it >= 0) account(1) }
    override fun read(b: ByteArray, off: Int, len: Int): Int =
        super.read(b, off, len).also { if (it > 0) account(it) }
}
