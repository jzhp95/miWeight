package com.miweight.data

internal class ArchiveFull : IllegalArgumentException(
    "记录已达 50000 条或 32 MiB 上限，未保存。请先备份，再清理回收站。",
)

internal data class ArchiveUsage(val count: Int, val bytes: Long, val family: Boolean = false) {
    constructor(archive: Archive) : this(archive.rows.size, ArchiveCodec.uncompressedSize(archive), archive.format == FAMILY_VERSION)

    fun checked(): ArchiveUsage {
        if (count > MAX_ROWS || bytes > MAX_BYTES) throw ArchiveFull()
        return this
    }

    fun checkTrash(old: MeasurementEntity, deletedAt: Long) {
        val updated = old.copy(deletedAt = deletedAt)
        val delta = ArchiveCodec.rowSize(updated, family) - ArchiveCodec.rowSize(old, family)
        // Never trap a legacy database already beyond the limit: it needs trash and purge.
        if (bytes <= MAX_BYTES && bytes + delta > MAX_BYTES) {
            throw IllegalArgumentException("回收站时间会使备份超过 32 MiB，请先清理回收站或缩短备注")
        }
    }

    fun afterEdit(old: MeasurementEntity, updated: MeasurementEntity): ArchiveUsage {
        val next = copy(bytes = bytes - ArchiveCodec.rowSize(old, family) + ArchiveCodec.rowSize(updated, family))
        if (next.bytes > MAX_BYTES && updated.tagsMask != 0 && old.tagsMask != updated.tagsMask) {
            throw ArchiveFull()
        }
        // Legacy databases already above the limit can still shrink.
        return if (next.bytes <= bytes) next else next.checked()
    }

    fun afterGoal(before: Goal?, after: Goal?): ArchiveUsage {
        val next = copy(bytes = bytes + goalTailBytes(after) - goalTailBytes(before))
        return if (next.bytes <= bytes) next else next.checked()
    }
}

// Owned by ScaleRepository under StorageGate. Count once per sync, then only the new row.
// A generated id always occupies the same eight bytes as the placeholder.
internal class ArchiveCapacity {
    private var usage: ArchiveUsage? = null

    fun invalidate() { usage = null }

    suspend fun measure(current: suspend () -> Archive): ArchiveUsage =
        usage ?: ArchiveUsage(current()).also { usage = it }

    suspend fun insert(
        entity: MeasurementEntity,
        current: suspend () -> Archive,
        persist: suspend (MeasurementEntity) -> Long,
    ): Long {
        val before = measure(current)
        val next = before.copy(count = before.count + 1, bytes = before.bytes + ArchiveCodec.rowSize(entity, before.family)).checked()
        invalidate() // A cancelled DAO call may have committed. Recount on the next attempt.
        val id = persist(entity)
        usage = if (id > 0) next else before
        return id
    }

    suspend fun replaceGoal(
        before: Goal?,
        after: Goal?,
        current: suspend () -> Archive,
        persist: suspend () -> Unit,
    ) {
        val next = measure(current).afterGoal(before, after)
        invalidate()
        persist()
        usage = next
    }
}
