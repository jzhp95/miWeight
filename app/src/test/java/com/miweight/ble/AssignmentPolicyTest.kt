package com.miweight.ble

import com.miweight.data.*
import org.junit.Assert.*
import org.junit.Test

class AssignmentPolicyTest {
    private val base = oldFamilySample().rows.last()
    private val members = listOf(MemberEntity(1,"主人"),MemberEntity(2,"B"))
    private val now = 1800000000000L
    private val a = listOf(68.0, 70.0, 72.0).map { base.copy(weightKg=it, measuredAt=now) }
    @Test fun medianBoundaryAndAmbiguity() {
        assertNull(suggestMember(70.0, members, a.take(2), now))
        assertEquals(1L, suggestMember(72.0, members, a, now))
        assertNull(suggestMember(72.01, members, a, now))
        val both = a + a.map { it.copy(memberId=2) }
        assertNull(suggestMember(70.0, members, both, now))
        assertEquals(1L, suggestMember(70.0, listOf(members.first(), members.last().archiveAt(now)), both, now))
        assertNull(suggestMember(70.0, members, a.map { it.copy(measuredAt=now-31L*86400000) }, now))
    }
    @Test fun assignmentNeverTransfersEstimatesOrMovesManualEntries() {
        val row = base.copy(memberId=null, bmi=25.0,bodyFat=23.0)
        val result = assignReading(row, null, members.last())
        assertNull(result.bmi)
        assertNull(result.bodyFat)
        assertEquals(2L, result.memberId)
        assertEquals(row.dedupKey,result.dedupKey)
        assertThrows(IllegalArgumentException::class.java) { assignReading(result, null, members.first()) }
        assertThrows(IllegalArgumentException::class.java) { assignReading(row.copy(source=ManualMeasurement.SOURCE), null, members.last()) }
    }
}
