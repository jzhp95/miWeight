package com.miweight.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

internal data class JournalStatus(val pending: Boolean, val backupValid: Boolean, val reason: String?)

internal class RestoreJournal(private val dir: File) {
    private val backup = File(dir, "original.qh")
    private val recalculate = File(dir, "recalculate")
    private val pending = File(dir, "pending")

    // A second marker keeps a missing pending file from looking like a clean start.
    private val writing = File(dir, "writing")
    private val cleanup = File(dir, "cleanup")

    // While pending exists we must roll back. Once it is gone only local
    // selection and reminder cleanup may be replayed, never the old database.
    fun prepareCleanup() = writeAtomic(cleanup, PENDING_MARK.toByteArray(Charsets.UTF_8))

    fun needsCleanup() = !Files.notExists(cleanup.toPath(), NOFOLLOW_LINKS)

    fun finishCleanup() { Files.deleteIfExists(cleanup.toPath()) }

    fun inspect(): JournalStatus {
        val verified = runCatching {
            if (Files.notExists(pending.toPath(), NOFOLLOW_LINKS) &&
                Files.notExists(writing.toPath(), NOFOLLOW_LINKS)
            ) return JournalStatus(false, false, null)
            check(validMarker()) { "恢复标记损坏" }
            readVerified()
        }
        return if (verified.isSuccess) JournalStatus(pending = true, backupValid = true, reason = null)
        else JournalStatus(
            pending = true,
            backupValid = false,
            reason = verified.exceptionOrNull()?.message ?: RECOVERY_BLOCKED_MESSAGE,
        )
    }

    fun publish(original: Archive, recalculateFlag: Boolean) {
        check(!inspect().pending && !needsCleanup()) { RECOVERY_BLOCKED_MESSAGE }
        dir.mkdirs()
        val bytes = ByteArrayOutputStream().also { ArchiveCodec.writeLocal(original, it) }.toByteArray()
        writeAtomic(backup, bytes)
        check(ArchiveCodec.readLocal(backup) == original) { "原始备份校验失败" }
        val flag = if (recalculateFlag) "true" else "false"
        writeAtomic(recalculate, flag.toByteArray(Charsets.UTF_8))
        check(recalculate.readText() == flag) { "重算状态校验失败" }
        writeAtomic(pending, PENDING_MARK.toByteArray(Charsets.UTF_8))
        writeAtomic(writing, PENDING_MARK.toByteArray(Charsets.UTF_8))
        check(validMarker()) { "恢复标记校验失败" }
    }

    fun readVerified(): Pair<Archive, Boolean> {
        val archive = ArchiveCodec.readLocal(backup)
        val flag = if (recalculate.isFile) recalculate.readText() else error("缺少重算状态")
        require(flag == "true" || flag == "false") { "重算状态损坏" }
        return archive to (flag == "true")
    }

    fun cleanupIdle() {
        if (inspect().pending) return
        dir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            if (file.extension == "tmp" || file.name == "original.qh" || file.name == "recalculate" || file.name == "pending") {
                file.delete()
            }
        }
    }

    private fun validMarker() = Files.isRegularFile(pending.toPath(), NOFOLLOW_LINKS) &&
        pending.length() == PENDING_MARK.length.toLong() && pending.readText() == PENDING_MARK

    fun clearPending() {
        check(validMarker()) { "无法验证恢复标记" }
        Files.deleteIfExists(writing.toPath())
        Files.delete(pending.toPath())
    }

    fun discardBackup() {
        backup.delete()
        recalculate.delete()
    }

    private fun writeAtomic(target: File, bytes: ByteArray) {
        val tmp = File(dir, "${target.name}.${System.nanoTime()}.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(bytes)
            out.fd.sync()
        }
        check(tmp.readBytes().contentEquals(bytes)) { "发布后读回不一致" }
        if (target.exists() && !target.delete()) {
            tmp.delete()
            error("无法替换 ${target.name}")
        }
        if (!tmp.renameTo(target)) {
            tmp.delete()
            error("无法发布 ${target.name}")
        }
    }

    private companion object {
        const val PENDING_MARK = "QINGHENG/1\n"
    }
}
