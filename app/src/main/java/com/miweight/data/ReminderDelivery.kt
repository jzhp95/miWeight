package com.miweight.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class ReminderState(
    val plan: ReminderSchedule? = null,
    val generation: Long = 0,
    val handled: LocalDate? = null,
    val memberId: Long = OWNER,
) {
    fun replace(next: ReminderSchedule?, member: Long = memberId) = copy(
        plan = next, generation = generation + 1, memberId = member,
        handled = handled.takeIf { memberId == member },
    )
}

// Serialized with edits and deletion. Consume the day before posting so a repeated
// broadcast or removal of the day's last reading cannot replay the reminder.
internal suspend fun deliverReminder(
    state: ReminderState, token: Long, due: Instant, now: Instant, zone: ZoneId,
    schedule: (Instant) -> Unit, recorded: suspend () -> Boolean?,
    mark: suspend (LocalDate) -> Unit, notify: () -> Unit,
) {
    val plan = state.plan ?: return
    if (state.generation != token) return
    schedule(nextOccurrence(plan, now, zone))
    val today = now.atZone(zone).toLocalDate()
    if (due > now || plan.occurrence(today, zone) != due || state.handled == today) return
    val hasRecord = recorded()
    mark(today)
    if (hasRecord != false) return
    try {
        notify()
    } catch (_: SecurityException) {
        // Permission may be revoked between checking availability and posting.
    }
}
