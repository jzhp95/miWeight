package com.miweight.data

import java.io.File

internal class Snapshots(
    private val dir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private fun timestamp(file: File) = file.name.substringBefore('-').toLongOrNull() ?: 0L
    private fun sequence(file: File) = file.nameWithoutExtension.substringAfterLast('-').toLongOrNull() ?: 0L

    fun list() = dir.listFiles().orEmpty().filter { it.isFile && it.extension == "qh" }
        .sortedWith(compareByDescending<File> { timestamp(it) }.thenByDescending { sequence(it) })

    @Synchronized
    fun save(
        archive: Archive,
        reason: String,
        legacy: Boolean = false,
        version: String = if (legacy) ARCHIVE_VERSION_V1 else ARCHIVE_VERSION,
    ) {
        require(!legacy || version == ARCHIVE_VERSION_V1)
        dir.mkdirs()
        val file = File.createTempFile("backup-", ".tmp", dir)
        try {
            ArchiveCodec.writeSnapshot(archive, file.outputStream(), version)
            val expected = archive.copy(format = version)
            check(ArchiveCodec.readLocal(file) == expected) { "快照校验失败" }
            // Keep creation order even when wall time moves backwards. UI uses lastModified.
            val newest = list().firstOrNull()
            val now = maxOf(clock(), newest?.let(::timestamp) ?: 0L)
            val next = if (newest != null && timestamp(newest) == now) sequence(newest) + 1 else 1L
            val dest = File(dir, "$now-$reason-$next.qh")
            check(file.renameTo(dest)) { "快照保存失败" }
            list().drop(5).forEach { it.delete() }
        } finally {
            file.delete()
        }
    }
}
