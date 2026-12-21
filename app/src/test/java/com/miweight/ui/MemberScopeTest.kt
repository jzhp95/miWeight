package com.miweight.ui

import com.miweight.data.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking

class MemberScopeTest {
    @Test fun historyDetailAndTrashDropStaleCollectorsOnSwitch() = runBlocking {
        val selection = MutableStateFlow(MemberScope(1, 0))
        val row = oldFamilySample().rows.last()
        val rows = List(3) { row.copy(id = it + 1L) } + row.copy(id = 4, memberId = 2) +
            row.copy(id = 5, deletedAt = 123)
        fun history() = selection.scoped(emptyList()) { member ->
            flowOf(rows.filter { it.memberId == member && it.deletedAt == null })
        }
        val prior = history()
        assertEquals(3, prior.first().size)
        selection.value = MemberScope(2, 1)
        assertTrue(prior.first().isEmpty())
        assertEquals(4L, history().first().single().id)
        assertNull(selection.scoped<MeasurementEntity?>(null) { id ->
            flowOf(rows.find { it.memberId == id && it.id == 1L })
        }.first())
        assertTrue(selection.scoped(emptyList()) { id ->
            flowOf(rows.filter { it.memberId == id && it.deletedAt != null })
        }.first().isEmpty())
        selection.value = MemberScope(1, 2)
        assertTrue(prior.first().isEmpty())
        assertEquals(3, history().first().size)
    }

    @Test fun staleScopeCannotWriteOrRead() {
        val a = MemberScope(1, 0)
        val b = MemberScope(2, 1)
        assertThrows(IllegalArgumentException::class.java) { a.checkCurrent(b) }
        assertThrows(IllegalArgumentException::class.java) { a.checkCurrent(MemberScope(1, 2)) }
        val row = oldFamilySample().rows.last()
        val rows = List(3) { row.copy(id=it+1L, note="PRIVATE_A") } + row.copy(id=4,memberId=2,note="PRIVATE_B")
        a.checkExport(rows.take(3))
        b.checkExport(rows.takeLast(1))
        assertThrows(IllegalArgumentException::class.java) { b.checkExport(rows) }
        assertThrows(IllegalArgumentException::class.java) { a.checkExport(rows.takeLast(1)) }
        assertThrows(IllegalArgumentException::class.java) { a.checkExport(listOf(row.copy(deletedAt = 10))) }
        assertFalse(renderCsv(rows.takeLast(1), CsvScope.Full).contains("PRIVATE_A"))
    }

    @Test fun editingAnotherMembersGoalKeepsItsIdentityAfterRecreation() {
        val state = androidx.lifecycle.SavedStateHandle()
        val goal = Goal(1700000000000, 8000, 7500, id = 2)
        val form = GoalForm(state)
        form.bind(goal, emptyList(), java.time.Instant.ofEpochMilli(1800000000000), java.time.ZoneOffset.UTC)
        form.editTarget("74")
        assertFalse(form.state().goalChanged)
        assertEquals(goal, GoalForm(state).baseline())
    }

    @Test fun oldRemindersBelongToOwnerAndOtherMembersStartFresh() {
        val old = ReminderState(handled = java.time.LocalDate.of(2026, 12, 1))
        assertEquals(OWNER, old.memberId)
        assertEquals(old.handled, old.replace(null, OWNER).handled)
        val changed = old.replace(null, 2)
        assertEquals(2L, changed.memberId)
        assertNull(changed.handled)
        assertNotEquals(old.generation, changed.generation)
    }
}
