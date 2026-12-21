package com.miweight.data

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class FamilyArchiveTest {
    private val old = oldFamilySample().asFamily()
    private val other = FamilyMember(MemberEntity(2,"B", archivedAt=1700000000000),old.goal!!.copy(id=2))
    private val family = old.copy(members = old.members + other,
        rows = listOf(old.rows.first().forMember(2), old.rows.last().copy(memberId=null)))
    @Test fun allMembersRoundTrip() {
        val bytes = ByteArrayOutputStream().also { ArchiveCodec.write(family,it) }.toByteArray()
        assertEquals(family,ArchiveCodec.read(bytes.inputStream()))
        assertEquals(family,ProtectedArchive.open(ProtectedArchive.seal(family,"demo-password".toCharArray()),"demo-password".toCharArray()))
    }
    @Test fun rejectInvalidFamilies() {
        for (bad in listOf(family.copy(members=listOf(other)),family.copy(members=family.members + other),
            family.copy(rows=listOf(old.rows.last().copy(memberId=9))),family.copy(rows=family.rows + family.rows.last()))) {
            assertThrows(IllegalArgumentException::class.java) { ArchiveCodec.write(bad,ByteArrayOutputStream()) }
        }
    }

    @Test fun familyReplacementCannotBeMergedByName() {
        val plan = planImport(old, family.rows, family)
        assertTrue(plan.additions.isEmpty())
        assertEquals(family, plan.backup)
    }

    @Test fun oldBackupAndCsvAreBoundToTheChosenMember() {
        val local = old.copy(members = old.members + other.copy(member = other.member.archiveAt(null)))
        val legacy = oldFamilySample()
        val plan = planImport(local, legacy.rows, legacy, target = 2)
        val manual = plan.additions.single()
        assertEquals(2L, manual.memberId)
        assertTrue(manual.dedupKey.startsWith("member|2|"))
        assertEquals(1, plan.conflicts.size)
        assertEquals(legacy.rows.first().tagsMask, manual.tagsMask)
        val text = "测量时间,体重kg,体脂率\n2025-12-01 08:00,71,20"
        fun csv(archive: Archive) = parseCsv(text, archive, java.time.Instant.parse("2026-01-01T00:00:00Z"),
            java.time.ZoneOffset.UTC, 2)
        val row = csv(local).additions.single()
        assertTrue(row.dedupKey.startsWith("member|2|csv|"))
        assertEquals(20.0, row.bodyFat)
        assertEquals(2L, row.memberId)
        assertEquals(1, csv(local.copy(rows = local.rows + row.copy(id = 1000))).duplicates)
        assertThrows(IllegalArgumentException::class.java) { csv(family) }
    }

    @Test fun interruptedFamilyReplacementRestoresPendingAndArchivedRows() = kotlinx.coroutines.runBlocking {
        val folder = java.nio.file.Files.createTempDirectory("family-journal").toFile()
        try {
            val journal = RestoreJournal(folder)
            journal.publish(family, false)
            var restored: Archive? = null
            val coordinator = RestoreCoordinator(journal) { archive, recalculate ->
                assertFalse(recalculate)
                restored = archive
            }
            coordinator.recover(true)
            assertEquals(family, restored)
            assertFalse(journal.inspect().pending)
        } finally {
            folder.deleteRecursively()
        }
    }
}
