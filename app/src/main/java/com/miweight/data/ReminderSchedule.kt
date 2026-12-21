package com.miweight.data

import java.time.*

internal data class ReminderSchedule(val days: Set<DayOfWeek>, val time: LocalTime) {
    init {
        require(days.isNotEmpty()) { "请至少选择一天" }
        require(time.second == 0 && time.nano == 0) { "时间精确到分钟" }
    }

    fun occurrence(date: LocalDate, zone: ZoneId): Instant? {
        if (date.dayOfWeek !in days) return null
        val local = date.atTime(time)
        val transition = zone.rules.getTransition(local)
        if (transition?.isGap == true) {
            return transition.instant.takeIf { transition.dateTimeAfter.toLocalDate() == date }
        }
        return local.atZone(zone).withEarlierOffsetAtOverlap().toInstant()
    }
}

internal fun nextOccurrence(schedule: ReminderSchedule, now: Instant, zone: ZoneId): Instant {
    var date = now.atZone(zone).toLocalDate()
    while (true) {
        val next = schedule.occurrence(date, zone)
        if (next != null && next > now) return next
        date = date.plusDays(1)
    }
}

internal data class TodayWindow(val date: LocalDate, val start: Long, val through: Long) {
    fun contains(at: Long, deletedAt: Long?) = deletedAt == null && at in start..through
}

internal fun todayWindow(now: Instant, zone: ZoneId): TodayWindow {
    val date = now.atZone(zone).toLocalDate()
    return TodayWindow(date, date.atStartOfDay(zone).toInstant().toEpochMilli(), now.toEpochMilli())
}
