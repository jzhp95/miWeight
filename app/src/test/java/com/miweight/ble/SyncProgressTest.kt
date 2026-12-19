package com.miweight.ble

import org.junit.Assert.*
import org.junit.Test

class SyncProgressTest {
    @Test fun onlyFullyStoredBatchesAreConfirmed() {
        val p = SyncProgress(expected = 3, saved = 2, duplicates = 1)
        assertTrue(p.canConfirm)
        assertEquals(3, p.processed)
        assertFalse(p.copy(expected = 4).canConfirm)
        assertFalse(p.copy(expected = 2).canConfirm)
        assertFalse(p.copy(saved = 1, failed = 1).canConfirm)
        assertFalse(p.copy(saved = 1, rejected = 1).canConfirm)
        assertTrue(SyncProgress(expected = 0).canConfirm)
        assertTrue(SyncProgress(duplicates = 2).canConfirm)
        assertFalse(SyncProgress(rejected = 1).canConfirm)
    }

    @Test fun retriesAreBounded() {
        assertEquals(listOf(2000L, 5000L, 15000L, null), (1..4).map(::scanRetryDelay))
        assertEquals(listOf(1500L, 4000L, null), (0..2).map(::reconnectDelay))
    }
}
