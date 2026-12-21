package com.miweight.ui

import com.miweight.data.*
import java.io.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BackupFlowTest {
    private val data = Archive(UserProfile(), emptyList())
    private val plain = ByteArrayOutputStream().also { ArchiveCodec.write(data, it) }.toByteArray()
    private fun password() = "demo-passphrase".toCharArray()

    @Test fun checkOnlyDoesNotOpenRepository() = runBlocking {
        val bytes = ProtectedArchive.seal(data, password())
        for (file in listOf(plain, bytes)) {
            val check = inspectBackup(file, if (file === plain) null else password(), BackupMode.CheckOnly) {
                error("检查不应访问仓库")
            } as BackupResult.Checked
            assertEquals(file === bytes, check.encrypted)
            assertEquals(0, check.active + check.trash)
            assertFalse(check.hasGoal)
            assertTrue(check.restorable)
        }
    }

    @Test fun failedAuthenticationCannotReachImportAndRetryWorks() {
        val file = ProtectedArchive.seal(data, password())
        var calls = 0
        fun read(secret: CharArray) = runBlocking {
            inspectBackup(file, secret, BackupMode.Import) { calls++; data }
        }
        assertThrows(IllegalArgumentException::class.java) { read("incorrect password".toCharArray()) }
        assertEquals(0, calls)
        assertTrue(read(password()) is BackupResult.Preview)
        assertEquals(1, calls)
    }

    @Test fun legacyPreviewIsMarkedPlain() = runBlocking {
        val legacy = checkNotNull(javaClass.getResourceAsStream("/qingheng-v2-goal.qh")).use { it.readBytes() }
        val result = inspectBackup(legacy, null, BackupMode.Import) { data } as BackupResult.Preview
        assertFalse(result.encrypted)
        assertEquals(ARCHIVE_VERSION_V2, result.plan.backup?.format)
    }

    @Test fun cancelledOrLostPickerDoesNotReportSuccess() {
        val pending = PendingBackup()
        pending.prepare(byteArrayOf(1, 2))
        assertNull(pending.take(false))
        assertNull(pending.take(true))
        assertNull(PendingBackup().take(true))
    }

    @Test fun readbackAndWriteErrorsAreDistinct() {
        val out = ByteArrayOutputStream()
        assertEquals("已写入，未完成校验", writeVerified(plain, { out }, { throw IOException() }))
        assertTrue(writeVerified(plain, { out }, { plain.inputStream() }).contains("已校验"))
        assertThrows(IllegalArgumentException::class.java) { writeVerified(plain, { out }, { plain.copyOf(3).inputStream() }) }
        assertNotEquals(writeFailure(IOException("ENOSPC")), writeFailure(SecurityException()))
        assertTrue(writeFailure(IOException("ENOSPC")).contains("空间不足"))
        assertTrue(writeFailure(IOException("EROFS")).contains("只读"))
    }

    @Test fun encryptedGoalTagsAndTrashSurviveExportAndReadOnlyCheck() = runBlocking {
        val old = checkNotNull(javaClass.getResourceAsStream("/qingheng-v2-goal.qh")).use { ArchiveCodec.read(it) }
        val row = old.rows.single().copy(deletedAt = null, tagsMask = 4, note = "PRIVATE_TEST")
        val trashed = row.copy(id = row.id + 1, dedupKey = "trash-test", deletedAt = row.recordedAt)
        val archive = Archive(old.profile, listOf(row, trashed), old.goal)
        val sealed = ProtectedArchive.seal(archive, password())
        val out = ByteArrayOutputStream()
        writeVerified(sealed, { out }, { out.toByteArray().inputStream() })
        val file = readBackupBytes(out.toByteArray().inputStream())
        assertEquals(archive, ProtectedArchive.open(file, password()))
        val check = inspectBackup(file, password(), BackupMode.CheckOnly) { error("只读") }
        assertEquals(BackupResult.Checked(ARCHIVE_VERSION, true, 1, 1, true, true), check)
        assertFalse(check.toString().contains("PRIVATE_TEST"))
    }

    @Test fun headerCannotBeSubstitutedAfterUnlockPrompt() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { inspectBackup(plain, password(), BackupMode.Import) { error("不能降级到明文") } }
        }
    }
}
