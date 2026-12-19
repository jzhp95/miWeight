package com.miweight.data

import com.miweight.protocol.Sex
import java.io.*
import java.time.LocalDate
import java.time.Instant
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal data class Archive(val profile: UserProfile, val rows: List<MeasurementEntity>)

internal const val MAX_ROWS = 50000
internal const val MAX_BYTES = 32 * 1024 * 1024
internal const val ARCHIVE_VERSION = "QINGHENG/1"

// Versioned, fixed field order. No JVM object deserialization or executable content.
internal object ArchiveCodec {
    private const val MAGIC = ARCHIVE_VERSION

    // Count the exact modified UTF-8 payload without retaining a second copy in memory.
    private class Counter : OutputStream() {
        var bytes = 0L
        override fun write(b: Int) { bytes++ }
        override fun write(b: ByteArray, off: Int, len: Int) { bytes += len }
    }

    fun uncompressedSize(archive: Archive): Long {
        val sink = Counter()
        DataOutputStream(sink).writePayload(archive)
        return sink.bytes
    }

    fun rowSize(row: MeasurementEntity): Long {
        val sink = Counter()
        DataOutputStream(sink).writeRow(row)
        return sink.bytes
    }

    fun write(archive: Archive, stream: OutputStream) {
        require(archive.rows.size <= MAX_ROWS) { "备份记录过多" }
        require(uncompressedSize(archive) <= MAX_BYTES) { "文件解压后超过 32 MB" }
        writeLocal(archive, stream)
    }

    // Only private migration snapshots and rollback journals may contain legacy outliers.
    fun writeLocal(archive: Archive, stream: OutputStream) {
        DataOutputStream(BufferedOutputStream(GZIPOutputStream(stream))).use { it.writePayload(archive) }
    }

    private fun DataOutputStream.writePayload(archive: Archive) {
        writeUTF(MAGIC)
        writeUTF(archive.profile.sex?.name.orEmpty())
        writeUTF(archive.profile.heightCm?.toString().orEmpty())
        writeUTF(archive.profile.birthday?.toString().orEmpty())
        writeInt(archive.rows.size)
        archive.rows.forEach { writeRow(it) }
    }

    fun read(stream: InputStream, now: Instant = Instant.now()): Archive {
        val archive = decode(GZIPInputStream(stream).limited(), MAX_ROWS)
        archive.profile.validateForSave(now.atZone(java.time.ZoneId.systemDefault()).toLocalDate())
        archive.rows.forEach { it.validateImported(now) }
        return archive
    }

    fun readLocal(file: File): Archive = file.inputStream().use {
        decode(GZIPInputStream(it), Int.MAX_VALUE)
    }

    private fun decode(stream: InputStream, rowLimit: Int): Archive =
        DataInputStream(BufferedInputStream(stream)).use { input ->
            require(input.readUTF() == MAGIC) { "不支持的备份格式" }
            val sex = input.readUTF().ifEmpty { null }?.let(Sex::valueOf)
            val height = input.readUTF().ifEmpty { null }?.toDouble()
            val birthday = input.readUTF().ifEmpty { null }?.let(LocalDate::parse)
            val count = input.readInt()
            require(count in 0..rowLimit) { "备份记录数量无效" }
            val rows = ArrayList<MeasurementEntity>(minOf(count, MAX_ROWS))
            val ids = HashSet<Long>()
            val keys = HashSet<String>()
            repeat(count) {
                val row = input.readRow()
                require(row.id in 1 until Long.MAX_VALUE && row.dedupKey.isNotBlank() &&
                    ids.add(row.id) && keys.add(row.dedupKey)) { "备份记录标识无效或重复" }
                rows.add(row)
            }
            require(input.read() == -1)
            Archive(UserProfile(sex, height, birthday), rows)
        }

    private fun DataOutputStream.optional(value: Any?) {
        writeBoolean(value != null)
        if (value != null) writeUTF(value.toString())
    }

    private fun DataInputStream.optional(): String? = if (readBoolean()) readUTF() else null

    private fun DataOutputStream.writeRow(row: MeasurementEntity) {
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
    }

    private fun DataInputStream.readRow() = MeasurementEntity(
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
