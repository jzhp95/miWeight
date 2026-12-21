package com.miweight.ui

import com.miweight.data.*
import java.io.InputStream
import java.io.OutputStream

internal enum class BackupMode { CheckOnly, Import }

internal sealed interface BackupResult {
    data class Checked(
        val format: String, val encrypted: Boolean, val active: Int, val trash: Int,
        val hasGoal: Boolean, val restorable: Boolean,
        val memberCount: Int = 1, val archived: Int = 0, val pending: Int = 0,
        val goalCount: Int = if (hasGoal) 1 else 0,
    ) : BackupResult

    data class Preview(val plan: ImportPlan, val encrypted: Boolean) : BackupResult
}

internal fun isProtectedBackup(file: ByteArray): Boolean = when {
    ProtectedArchive.matches(file) -> true
    file.size >= 2 && file[0] == 0x1f.toByte() && file[1] == 0x8b.toByte() -> false
    else -> throw IllegalArgumentException(BAD_BACKUP)
}

internal suspend fun inspectBackup(
    file: ByteArray, password: CharArray?, mode: BackupMode, target: Long = OWNER, original: suspend () -> Archive,
): BackupResult {
    val archive = try {
        require(file.size <= PROTECTED_LIMIT) { "备份文件超过 34 MiB" }
        if (password != null) ProtectedArchive.open(file, password)
        else {
            require(!isProtectedBackup(file)) { "此备份需要口令" }
            ArchiveCodec.read(file.inputStream())
        }
    } finally {
        password?.fill('\u0000')
    }
    if (mode == BackupMode.Import) {
        return BackupResult.Preview(planImport(original(), archive.rows, archive, target = target), password != null)
    }
    val trash = archive.rows.count { it.deletedAt != null }
    val canReplace = capacityDecision(0, 0, ArchiveCodec.encodedSize(archive), true, archive.rows.size).write
    val family = archive.asFamily().members
    return BackupResult.Checked(archive.format, password != null, archive.rows.size - trash, trash,
        family.any { it.goal != null }, canReplace, family.size, family.count { it.member.archivedAt != null },
        archive.rows.count { it.memberId == null }, family.count { it.goal != null })
}

// The system picker only ever holds a destination request. Keep ciphertext, never a password.
internal class PendingBackup {
    private var bytes: ByteArray? = null
    fun prepare(file: ByteArray) { bytes = file }
    fun take(accepted: Boolean): ByteArray? {
        val file = bytes
        bytes = null
        return file.takeIf { accepted }
    }
}

internal fun writeFailure(error: Exception): String {
    val messages = generateSequence<Throwable>(error) { it.cause }.take(5).map { it.message.orEmpty() }.joinToString()
    return when {
        "ENOSPC" in messages || "No space" in messages || "EDQUOT" in messages -> "存储空间不足，请清理空间或更换位置"
        "EROFS" in messages || "Read-only" in messages -> "存储位置只读，请更换位置"
        error is SecurityException || "EACCES" in messages -> "没有写入权限，请重新选择位置"
        else -> "备份写入失败，请检查文件权限和存储空间"
    }
}

internal fun writeVerified(file: ByteArray, output: () -> OutputStream?, input: () -> InputStream?): String {
    try {
        checkNotNull(output()).use { it.write(file) }
    } catch (failure: Exception) {
        throw IllegalArgumentException(writeFailure(failure))
    }
    // Compare the provider's bytes exactly with the sealed, validated archive.
    val same = try {
        input()?.use { stream ->
            val buffer = ByteArray(16384)
            var pos = 0
            while (pos < file.size) {
                val n = stream.read(buffer, 0, minOf(buffer.size, file.size - pos))
                if (n <= 0) return@use false
                for (i in 0 until n) if (buffer[i] != file[pos++]) return@use false
            }
            stream.read() == -1
        }
    } catch (_: Exception) {
        null
    }
    if (same == null) return "已写入，未完成校验"
    require(same) { "写入后校验不一致，请勿使用此文件，需重新备份" }
    return "加密备份已保存，已校验"
}
