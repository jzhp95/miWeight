package com.miweight.data

import com.miweight.protocol.Sex
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoveryPolicyTest {
    private val originalProfile = UserProfile(Sex.FEMALE, 160.0, LocalDate.of(1990, 1, 2))
    private val incomingProfile = UserProfile(Sex.MALE, 180.0, LocalDate.of(1988, 5, 6))
    private val original = StoreSnapshot(originalProfile, listOf(row(1, "old", 50.0)), recalculate = true)
    private val incoming = StoreSnapshot(incomingProfile, listOf(row(2, "new", 80.0)), recalculate = false)

    @Test fun policyMatrix() {
        assertEquals(RecoveryAction.Proceed, RecoveryPolicy.action(pending = false, backupValid = false))
        assertEquals(RecoveryAction.Proceed, RecoveryPolicy.action(pending = false, backupValid = true))
        assertEquals(RecoveryAction.RollBack, RecoveryPolicy.action(pending = true, backupValid = true))
        assertEquals(RecoveryAction.Block, RecoveryPolicy.action(pending = true, backupValid = false))
    }

    @Test fun crashBeforeMarkerKeepsOriginal() {
        val outcome = replayRecovery(listOf(JournalEvent.WriteBackup), original, incoming, backupValid = true)
        assertEquals(RecoveryAction.Proceed, outcome.action)
        assertEquals(original, outcome.stored)
        assertEquals(0, outcome.startupWrites)
        assertFalse(outcome.pending)
    }

    @Test fun crashAfterProfileRollsBack() {
        val outcome = replayRecovery(afterProfile, original, incoming, backupValid = true)
        assertEquals(RecoveryAction.RollBack, outcome.action)
        assertEquals(original, outcome.stored)
        assertEquals(2, outcome.startupWrites)
        assertFalse(outcome.pending)
    }

    @Test fun crashAfterRoomBeforeClearRollsBack() {
        val outcome = replayRecovery(afterRoom, original, incoming, backupValid = true)
        assertEquals(RecoveryAction.RollBack, outcome.action)
        assertEquals(original, outcome.stored)
        assertEquals(2, outcome.startupWrites)
        assertFalse(outcome.pending)
    }

    @Test fun interruptedRollbackIsReentrant() {
        val events = afterRoom + listOf(JournalEvent.BeginRollback, JournalEvent.RestoreProfile)
        val outcome = replayRecovery(events, original, incoming, backupValid = true)
        assertEquals(RecoveryAction.RollBack, outcome.action)
        assertEquals(original, outcome.stored)
        assertEquals(2, outcome.startupWrites)
        assertFalse(outcome.pending)
    }

    @Test fun clearMarkerKeepsIncoming() {
        val events = afterRoom + JournalEvent.ClearPending
        val outcome = replayRecovery(events, original, incoming, backupValid = true)
        assertEquals(RecoveryAction.Proceed, outcome.action)
        assertEquals(incoming, outcome.stored)
        assertEquals(0, outcome.startupWrites)
        assertFalse(outcome.pending)
    }

    @Test fun corruptBackupDoesNotWrite() {
        val outcome = replayRecovery(afterRoom, original, incoming, backupValid = false)
        assertEquals(RecoveryAction.Block, outcome.action)
        assertEquals(0, outcome.startupWrites)
        assertTrue(outcome.pending)
        assertEquals(incoming.profile, outcome.stored.profile)
        assertEquals(incoming.rows, outcome.stored.rows)
        assertEquals("原始备份损坏或不完整，已停止写入。请重试恢复原数据", outcome.message)
    }

    @Test fun corruptFileWritesZeroAndKeepsFiles() {
        val dir = Files.createTempDirectory("restore-journal").toFile()
        val journal = RestoreJournal(dir)
        val archive = Archive(originalProfile, original.rows)
        journal.publish(archive, true)
        java.io.File(dir, "original.qh").writeBytes(byteArrayOf(1, 2, 3, 4))
        var writes = 0
        val coordinator = RestoreCoordinator(journal) { _, _ -> writes++ }
        val failure = runCatching { runBlocking { coordinator.recover(required = true) } }.exceptionOrNull()
        assertEquals(RECOVERY_BLOCKED_MESSAGE, failure?.message)
        val status = journal.inspect()
        val action = RecoveryPolicy.action(status.pending, status.backupValid)
        assertEquals(RecoveryAction.Block, action)
        assertEquals(0, writes)
        assertTrue(java.io.File(dir, "pending").exists())
        assertTrue(java.io.File(dir, "original.qh").exists())
    }

    @Test fun validPendingRestoresBothStoresThenDropsMarker() {
        val dir = Files.createTempDirectory("restore-ok").toFile()
        val journal = RestoreJournal(dir)
        val archive = Archive(originalProfile, original.rows)
        journal.publish(archive, true)
        var profiles = 0
        var rowWrites = 0
        val coordinator = RestoreCoordinator(journal) { saved, recalculate ->
            profiles++
            assertEquals(originalProfile, saved.profile)
            assertTrue(recalculate)
            rowWrites++
            assertEquals(original.rows, saved.rows)
        }
        val action = runBlocking { coordinator.recover(required = true) }
        assertEquals(RecoveryAction.RollBack, action)
        assertEquals(1, profiles)
        assertEquals(1, rowWrites)
        assertFalse(journal.inspect().pending)
        assertFalse(java.io.File(dir, "original.qh").exists())
    }

    @Test fun idleCleanupRemovesJournalTempsOnly() {
        val root = Files.createTempDirectory("restore-clean").toFile()
        val shots = java.io.File(root, "snapshots").apply { mkdirs() }
        val keep = java.io.File(shots, "1-升级前-1.qh").apply { writeText("keep") }
        val journalDir = java.io.File(root, "restore").apply { mkdirs() }
        java.io.File(journalDir, "original.qh").writeText("stale")
        java.io.File(journalDir, "pad.tmp").writeText("tmp")
        RestoreJournal(journalDir).cleanupIdle()
        assertTrue(keep.exists())
        assertEquals("keep", keep.readText())
        assertFalse(java.io.File(journalDir, "pad.tmp").exists())
        assertFalse(java.io.File(journalDir, "original.qh").exists())
    }

    @Test fun cleanupDoesNotDropPendingBackup() {
        val dir = Files.createTempDirectory("restore-keep").toFile()
        val journal = RestoreJournal(dir)
        journal.publish(Archive(originalProfile, original.rows), true)
        journal.cleanupIdle()
        val status = journal.inspect()
        assertTrue(status.pending)
        assertTrue(status.backupValid)
    }
}

private val afterProfile = listOf(JournalEvent.WriteBackup, JournalEvent.PublishPending, JournalEvent.WriteProfile)
private val afterRoom = afterProfile + JournalEvent.CommitRoom

private fun row(id: Long, key: String, kg: Double) = MeasurementEntity(
    id = id,
    dedupKey = key,
    recordedAt = 1_700_000_000_000,
    measuredAt = 1_700_000_000_000,
    scaleTimeValid = false,
    deviceAddress = "",
    deviceName = "",
    source = ManualMeasurement.SOURCE,
    rssi = null,
    weightKg = kg,
    weightNative = kg,
    weightRaw = 0,
    unit = "KG",
    impedance = null,
    stabilized = false,
    control0 = 0,
    control1 = 0,
    rawHex = "",
)
