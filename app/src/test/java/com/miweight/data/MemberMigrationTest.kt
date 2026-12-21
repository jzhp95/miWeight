package com.miweight.data

import org.junit.Assert.*
import org.junit.Test

internal fun oldFamilySample() = ArchiveCodec.read(checkNotNull(MemberMigrationTest::class.java.getResourceAsStream("/qingheng-v3-family.qh")))
class MemberMigrationTest {
    @Test fun originalRowsStayIntact() {
        val old = oldFamilySample()
        val next = old.asFamily()
        assertEquals(old.rows, next.rows)
        assertTrue(next.rows.all { it.memberId == 1L })
        assertEquals(old.profile, next.members.single().member.profile)
        assertEquals(old.goal, next.members.single().goal)
        assertTrue(next.rows.any { it.deletedAt != null && it.tagsMask == 4 && it.rawHex == "ABCD" })
        assertEquals(UserProfile(), Archive(UserProfile(), emptyList()).asFamily().members.single().member.profile)
    }

    @Test fun namesAndKeys() {
        val owner = MemberEntity(1, "主人")
        assertEquals("小明", memberName(" 小明 ", listOf(owner)))
        for (name in listOf(" ", " 主人 ", "a".repeat(21))) {
            assertThrows(IllegalArgumentException::class.java) { memberName(name, listOf(owner)) }
        }
        assertThrows(IllegalArgumentException::class.java) { owner.archiveAt(100) }
        val (manual, scale) = oldFamilySample().rows
        assertNotEquals(manual.forMember(1).dedupKey, manual.forMember(2).dedupKey)
        assertEquals(scale.forMember(1).dedupKey, scale.forMember(2).dedupKey)
    }
}
