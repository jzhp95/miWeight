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
    val members: List<FamilyMember> = emptyList(),
)

internal const val MAX_ROWS = 50000
internal const val MAX_BYTES = 32 * 1024 * 1024
internal const val ARCHIVE_VERSION_V1 = "QINGHENG/1"
internal const val ARCHIVE_VERSION_V2 = "QINGHENG/2"
internal const val FAMILY_VERSION = "QINGHENG/4"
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

    fun uncompressedSize(archive: Archive, version: String = if (archive.format == FAMILY_VERSION) FAMILY_VERSION else ARCHIVE_VERSION): Long {
        val sink = Counter()
        DataOutputStream(sink).writePayload(archive, version)
        return sink.bytes
    }

    fun encodedSize(archive: Archive): Long = uncompressedSize(archive, archive.format)

    fun rowSize(row: MeasurementEntity, family: Boolean = false): Long {
        val sink = Counter()
        DataOutputStream(sink).writeRow(row, if (family) FAMILY_VERSION else ARCHIVE_VERSION)
        return sink.bytes
    }

    // A full legacy file can grow by four bytes per row solely from the zero tag
    // fields. Only use a smaller encoding when it represents every field exactly.
    fun portableArchive(archive: Archive): Archive {
        if (archive.format == FAMILY_VERSION) {
            if (encodedSize(archive) <= MAX_BYTES) return archive
            // Only a migrated, unchanged single-owner layout can be represented without membership fields.
            require(archive.members.singleOrNull()?.member?.displayName == "主人" &&
                archive.rows.all { it.memberId == OWNER }) { "家庭备份超过 32 MiB，请先缩短备注或清理回收站" }
            return portableArchive(archive.copy(format = ARCHIVE_VERSION, members = emptyList()))
        }
        return archive.copy(format = portableVersion(archive))
    }

    fun portableVersion(archive: Archive): String {
        if (uncompressedSize(archive) <= MAX_BYTES) return if (archive.format == FAMILY_VERSION) FAMILY_VERSION else ARCHIVE_VERSION
        require(archive.format != FAMILY_VERSION) { "家庭备份超过 32 MiB，请先缩短备注或清理回收站" }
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
    fun writeLocal(archive: Archive, stream: OutputStream) = writeSnapshot(archive, stream, archive.format)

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
        require(version in listOf(ARCHIVE_VERSION_V1, ARCHIVE_VERSION_V2, ARCHIVE_VERSION, FAMILY_VERSION)) { "不支持的备份格式" }
        writeUTF(version)
        if (version == FAMILY_VERSION) {
            archive.validateFamily()
            writeInt(archive.members.size)
            for ((member, goal) in archive.members.sortedBy { it.member.id }) {
                writeLong(member.id)
                writeUTF(member.displayName)
                writeProfile(member.profile)
                writeBoolean(member.archivedAt != null)
                member.archivedAt?.let(::writeLong)
                writeGoal(goal)
            }
        } else {
            require(archive.members.isEmpty() && archive.rows.all { it.memberId == OWNER }) { "旧格式不能保存家庭成员" }
            if (version != ARCHIVE_VERSION) require(archive.rows.all { it.tagsMask == 0 }) { "旧格式快照不能写入标签" }
            writeProfile(archive.profile)
        }
        writeInt(archive.rows.size)
        archive.rows.forEach { writeRow(it, version) }
        if (version == ARCHIVE_VERSION_V1) require(archive.goal == null)
        else if (version != FAMILY_VERSION) writeGoal(archive.goal)
    }

    private fun DataOutputStream.writeProfile(value: UserProfile) {
        writeUTF(value.sex?.name.orEmpty())
        writeUTF(value.heightCm?.toString().orEmpty())
        writeUTF(value.birthday?.toString().orEmpty())
    }

    private fun DataInputStream.readProfile() = UserProfile(
        readUTF().ifEmpty { null }?.let(Sex::valueOf),
        readUTF().ifEmpty { null }?.toDouble(),
        readUTF().ifEmpty { null }?.let(LocalDate::parse),
    )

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
        archive.members.forEach { (member, goal) ->
            member.profile.validateForSave(now.atZone(ZoneId.systemDefault()).toLocalDate())
            require(member.archivedAt == null || member.archivedAt <= now.toEpochMilli()) { "归档时间无效" }
            goal?.checkArchiveSchedule(now)
        }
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
            require(magic == FAMILY_VERSION || magic == ARCHIVE_VERSION || magic == ARCHIVE_VERSION_V2 || magic == ARCHIVE_VERSION_V1) {
                "不支持的备份格式"
            }
            val family = if (magic == FAMILY_VERSION) {
                val size = input.readInt()
                require(size in 1..MAX_ROWS) { "家庭成员数量无效" }
                List(size) {
                    val id = input.readLong()
                    val member = MemberEntity(id, input.readUTF()).withProfile(input.readProfile())
                        .copy(archivedAt = if (input.readBoolean()) input.readLong() else null)
                    FamilyMember(member, input.readGoal()?.copy(id = id))
                }
            } else emptyList()
            val owner = family.firstOrNull { it.member.id == OWNER }
            val profile = if (magic == FAMILY_VERSION) requireNotNull(owner) { "缺少主人" }.member.profile else input.readProfile()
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
            val goal = when (magic) {
                FAMILY_VERSION -> owner?.goal
                ARCHIVE_VERSION_V1 -> null
                else -> input.readGoal()
            }
            require(input.read() == -1)
            Archive(profile, rows, goal, magic, family).also { if (magic == FAMILY_VERSION) it.validateFamily() }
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
        if (version == ARCHIVE_VERSION || version == FAMILY_VERSION) writeInt(RecordTags.checked(row.tagsMask))
        if (version == FAMILY_VERSION) {
            writeBoolean(row.memberId != null)
            row.memberId?.let(::writeLong)
        }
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
        tagsMask = if (version == ARCHIVE_VERSION || version == FAMILY_VERSION) RecordTags.checked(readInt()) else 0,
        memberId = if (version != FAMILY_VERSION) OWNER else if (readBoolean()) readLong() else null,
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
