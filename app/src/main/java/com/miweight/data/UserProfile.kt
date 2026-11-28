package com.miweight.data

import com.miweight.protocol.Sex
import java.time.LocalDate
import java.time.Period

data class UserProfile(
    val sex: Sex? = null,
    val heightCm: Double? = null,
    val birthday: LocalDate? = null,
) {
    val complete: Boolean
        get() = sex != null && heightCm != null && birthday != null

    fun ageOn(date: LocalDate): Int? {
        val birth = birthday ?: return null
        if (date.isBefore(birth)) return null
        return Period.between(birth, date).years
    }
}

val Sex.label: String
    get() = if (this == Sex.MALE) "男" else "女"
