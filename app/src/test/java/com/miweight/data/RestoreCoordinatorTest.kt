package com.miweight.data

import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RestoreCoordinatorTest {
    private val dir = Files.createTempDirectory("restore-test").toFile()
    private val journal = RestoreJournal(dir)
    private val original = Archive(UserProfile(heightCm = 170.0), emptyList())
    private val incoming = Archive(UserProfile(heightCm = 175.0), emptyList())

    @Test fun verifiedCommitDropsBothMarkers() = runBlocking {
        val operations = mutableListOf<Pair<Archive, Boolean>>()
        val coordinator = RestoreCoordinator(journal) { archive, flag ->
            assertEquals(original to true, journal.readVerified())
            operations.add(archive to flag)
        }
        coordinator.replace(original, true, incoming) { fail() }
        assertEquals(listOf(incoming to false), operations)
        assertFalse(journal.inspect().pending)
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test fun cancellationAfterPublicationRestoresBeforePropagation() = runBlocking {
        var saved = original to true
        val coordinator = RestoreCoordinator(journal) { archive, flag ->
            saved = archive to flag
            if (archive == incoming) throw CancellationException("interrupted")
        }
        val error = runCatching { coordinator.replace(original, true, incoming) { fail() } }.exceptionOrNull()
        assertTrue(error is CancellationException)
        assertEquals(original to true, saved)
        assertFalse(journal.inspect().pending)
    }

    @Test fun verificationFailureOnlyReportsRollbackAfterVerifiedOriginal() = runBlocking {
        val calls = mutableListOf<Archive>()
        val coordinator = RestoreCoordinator(journal) { archive, _ ->
            calls.add(archive)
            check(archive != incoming)
        }
        val error = runCatching { coordinator.replace(original, true, incoming) { fail() } }.exceptionOrNull()
        assertEquals("恢复未能完成，已退回原数据", error?.message)
        assertEquals(listOf(incoming, original), calls)
        assertFalse(journal.inspect().pending)
    }

    @Test fun damagedBackupBlocksAndRetainsEvidence() = checkBlock {
        dir.resolve("original.qh").writeText("broken")
        error("failure")
    }

    @Test fun missingMarkerCannotPassAsSuccessfulRollbackOrCleanRestart() = checkBlock {
        check(dir.resolve("pending").delete())
    }

    @Test fun failedMarkerRemovalBlocksAndCanRetry() = runBlocking {
        checkBlock {
            val guard = dir.resolve("writing")
            check(guard.delete() && guard.mkdir())
            guard.resolve("child").writeText("busy")
        }
        dir.resolve("writing/child").delete()
        var restored = false
        RestoreCoordinator(journal) { archive, flag ->
            assertEquals(original, archive)
            assertTrue(flag)
            restored = true
        }.recover(required = true)
        assertTrue(restored)
        assertFalse(journal.inspect().pending)
    }

    private fun checkBlock(fault: () -> Unit) = runBlocking {
        var blocked = false
        val coordinator = RestoreCoordinator(journal) { archive, _ -> if (archive == incoming) fault() }
        val failure = runCatching { coordinator.replace(original, true, incoming) { blocked = true } }.exceptionOrNull()
        assertTrue(blocked)
        assertEquals(RECOVERY_BLOCKED_MESSAGE, failure?.message)
        assertTrue(RestoreJournal(dir).inspect().pending)
        assertTrue(dir.resolve("original.qh").exists())
    }

    @Test fun oldWaitersCannotWriteAfterSuccessfulRetry() = runBlocking {
        val gate = StorageGate()
        var writes = 0
        coroutineScope {
            gate.withLock {
                launch(start = CoroutineStart.UNDISPATCHED) { gate.recover { assertTrue(it) } }
                repeat(2) {
                    launch(start = CoroutineStart.UNDISPATCHED) { gate.withLock { writes++ } }
                }
                gate.block()
                assertTrue(runCatching { gate.withLock { writes++ } }.exceptionOrNull() is StaleOperation)
            }
        }
        assertEquals(0, writes)
        gate.withLock { writes++ }
        assertEquals(1, writes)
    }

    @Test fun requiredRetryCannotSilentlyProceedWithoutJournal() = runBlocking {
        val gate = StorageGate()
        gate.withLock { gate.block() }
        val coordinator = RestoreCoordinator(journal) { _, _ -> fail() }
        val failure = runCatching { gate.recover { coordinator.recover(it) } }.exceptionOrNull()
        assertEquals(RECOVERY_BLOCKED_MESSAGE, failure?.message)
        assertTrue(gate.blocked)
    }
}
