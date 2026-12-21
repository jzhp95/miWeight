package com.miweight.ble

import org.junit.Assert.*
import org.junit.Test

class SyncSummaryTest {
    @Test fun tenFramesCannotConfirmPartialBatch() {
        val ledger = SyncLedger()
        ledger.expected(10)
        val frames = List(5) { Outcome.Inserted } + listOf(Outcome.Updated, Outcome.Duplicate,
            Outcome.Duplicate, Outcome.Invalid, Outcome.Failed)
        frames.forEach { ledger.receive() }
        frames.forEach { ledger.resolve(it) }
        val p = ledger.progress
        assertEquals(10, p.received)
        assertEquals(0, p.pending)
        assertEquals(listOf(5, 1, 2, 1, 1), listOf(p.saved, p.updated, p.duplicates, p.rejected, p.failed))
        assertEquals(p.received, p.processed + p.pending)
        assertFalse(p.canConfirm)
        assertEquals(SyncPhase.Partial, ledger.finish(true, false, "")!!.phase)
        assertNull(ledger.finish(true, false, ""))
    }

    @Test fun lastWriteBlocksEvenWithoutExpectedCount() {
        val ledger = SyncLedger()
        ledger.receive()
        assertFalse(ledger.progress.canConfirm)
        assertNull(ledger.finish(true, false, ""))
        ledger.resolve(Outcome.Updated)
        assertTrue(ledger.progress.canConfirm)
        assertEquals(SyncPhase.Complete, ledger.finish(true, false, "")!!.phase)
    }

    @Test fun cancellationAndTimeoutKeepSavedCount() {
        for (cancel in listOf(true, false)) {
            val ledger = SyncLedger()
            ledger.receive()
            ledger.resolve(Outcome.Inserted)
            val result = ledger.finish(false, cancel, "连接超时")!!
            assertEquals(1, result.progress.saved)
            assertEquals(if (cancel) SyncPhase.Cancelled else SyncPhase.Partial, result.phase)
            assertEquals(if (cancel) SyncError.Cancelled else SyncError.Timeout, result.error)
        }
    }

    @Test fun abortedOrIncompleteBatchesNeverAcknowledge() {
        val ledger = SyncLedger()
        ledger.expected(2)
        ledger.receive()
        ledger.resolve(Outcome.Duplicate)
        assertFalse(ledger.canAcknowledge(false, true))
        assertEquals(SyncError.Incomplete, ledger.finish(true, false, "")!!.error)
        val empty = SyncLedger()
        empty.expected(0)
        assertTrue(empty.canAcknowledge(false, true))
        assertFalse(empty.canAcknowledge(true, true))
        assertFalse(empty.canAcknowledge(false, false))
        empty.otherWriteFailed()
        assertFalse(empty.canAcknowledge(false, true))
        assertEquals(0, empty.progress.received)
        assertEquals(SyncError.Storage, empty.finish(true, false, "")!!.error)
    }
}
