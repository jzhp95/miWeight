package com.miweight.ui

import java.time.LocalDate
import java.time.YearMonth

internal data class Streak(val monthDays: Int, val current: Int, val longest: Int)

internal fun streak(days: Collection<LocalDate>, today: LocalDate, month: YearMonth = YearMonth.from(today)): Streak {
    val dates = days.filterTo(HashSet()) { !it.isAfter(today) }
    val end = if (today in dates) today else today.minusDays(1)
    var current = 0
    var longest = 0
    var inMonth = 0
    for (date in dates) {
        if (YearMonth.from(date) == month) inMonth++
        if (date.minusDays(1) in dates) continue
        var length = 1
        while (date.plusDays(length.toLong()) in dates) length++
        if (date.plusDays(length - 1L) == end) current = length
        longest = maxOf(longest, length)
    }
    return Streak(inMonth, current, longest)
}
