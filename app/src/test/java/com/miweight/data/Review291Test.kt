package com.miweight.data

import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class Review291Test {
    private val old = oldFamilySample()
    private val owner = old.asFamily()
    private val family = owner.copy(members = owner.members + FamilyMember(MemberEntity(2, "B")))
    private fun physical(impedance: Int?) = old.rows.last().let {
        it.copy(scaleTimeValid = true, deviceAddress = "AA:01", impedance = impedance, unit = "KG",
            dedupKey = "AA:01|2025-1-1 8:0:0|${it.weightRaw}|${impedance ?: -1}|KG")
    }

    @Test fun mergeDoesNotMoveScaleReadingsAcrossMembers() {
        val complete = physical(500)
        for (original in listOf(physical(null), physical(null).copy(memberId = null),
            physical(null).copy(deletedAt = 100L), physical(501))) {
            val plan = planImport(family.copy(rows = listOf(original)), listOf(complete), old, target = 2)
            assertTrue(plan.additions.isEmpty())
            assertEquals(1, plan.conflicts.size)
        }
        val other = complete.copy(deviceAddress = "BB:02", dedupKey = complete.dedupKey.replace("AA:01", "BB:02"))
        assertEquals(1, planImport(family.copy(rows = listOf(physical(null))), listOf(other), old, target = 2).additions.size)
    }

    @Test fun reimportLegacyOwnerIsIdempotentButNotesStillMatter() {
        val plan = planImport(owner, old.rows, old)
        assertEquals(old.rows.size, plan.duplicates)
        assertTrue(plan.additions.isEmpty() && plan.conflicts.isEmpty())
        val changed = old.rows.first().copy(note = "different")
        assertEquals(1, planImport(owner, listOf(changed), old).conflicts.size)
    }

    @Test fun postCommitFailureRetriesOnlyLocalCleanup() = runBlocking {
        val dir = Files.createTempDirectory("restore291").toFile()
        try {
            var writes = 0
            var blocked = false
            val coordinator = RestoreCoordinator(RestoreJournal(dir), afterCommit = { error("storage unavailable") }) { _, _ -> writes++ }
            val failure = runCatching { coordinator.replace(owner, false, family) { blocked = true } }
            assertTrue(failure.isFailure && blocked)
            var resets = 0
            val restart = RestoreCoordinator(RestoreJournal(dir), afterCommit = { resets++ }) { _, _ -> writes++ }
            restart.recover(true)
            restart.recover(false)
            assertEquals(1, resets)
            assertEquals(1, writes)
            assertTrue(dir.listFiles()!!.isEmpty())
        } finally { dir.deleteRecursively() }
    }

    @Test fun pendingRollbackWinsOverPreparedCleanup() = runBlocking {
        val dir = Files.createTempDirectory("rollback291").toFile()
        try {
            val journal = RestoreJournal(dir)
            journal.publish(owner, false)
            journal.prepareCleanup()
            var restored: Archive? = null
            val restart = RestoreCoordinator(journal, afterCommit = { fail() }) { archive, _ -> restored = archive }
            restart.recover(false)
            restart.recover(false)
            assertEquals(owner, restored)
            assertTrue(dir.listFiles()!!.isEmpty())
        } finally { dir.deleteRecursively() }
    }

    @Test fun denseIndexAgreesWithFirstOlderMatchAtBothBoundaries() {
        val sample = old.rows.last()
        for (distance in listOf(.005, .00501, .051, .05101)) {
            for (elapsed in listOf(120000L, 120001L)) {
                val rows = List(50) { i ->
                    sample.copy(id = 50L - i, weightKg = when (i) {
                        0 -> 70.0
                        14, 23 -> 70.0 + distance
                        else -> 90.0 + i
                    }, source = if (i == 23) "历史" else "广播",
                        measuredAt = sample.measuredAt - if (i > 0) elapsed else 0L)
                }
                val expected = rows.mapIndexedNotNull { i, row ->
                    rows.drop(i + 1).firstOrNull { row.similarTo(it) }?.let { row to it }
                }
                assertEquals(expected, suspectedDuplicates(rows))
            }
        }
    }

    @Test fun legacyCsvKeyStillMatchesAfterUpgrade() {
        val row = old.rows.first().copy(dedupKey = "csv|1700000000000|70.0", deviceName = "CSV 导入")
        val plan = planImport(owner.copy(rows = listOf(row)), listOf(row), old)
        assertEquals(1, plan.duplicates)
        assertTrue(plan.conflicts.isEmpty())
    }

    @Test fun highPrecisionSingleBucket() {
        val rows = List(50000) { i ->
            old.rows.last().copy(id = 50000L - i, weightKg = 65.0 + i % 10 * .009 + i * 1e-9)
        }
        val start = System.nanoTime()
        val pairs = suspectedDuplicates(rows)
        println("highPrecision50000Ms=" + (System.nanoTime() - start) / 1e6)
        assertEquals(49990, pairs.size)
        pairs.forEachIndexed { i, (a, b) -> assertSame(rows[i], a); assertSame(rows[i + 10], b) }
    }
}
