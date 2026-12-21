package com.miweight.data

import android.content.Context
import androidx.datastore.preferences.core.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first

internal class ReminderStore(context: Context) {
    private val store = PreferenceDataStoreFactory.create {
        context.noBackupFilesDir.resolve("reminder.preferences_pb")
    }
    private val member = longPreferencesKey("memberId")
    private val days = intPreferencesKey("weekdays")
    private val minutes = intPreferencesKey("minutes")
    private val generation = longPreferencesKey("generation")
    private val handled = longPreferencesKey("handledDate")

    suspend fun read(): ReminderState {
        val data = store.data.first()
        val plan = data[days]?.let { mask ->
            ReminderSchedule(
                DayOfWeek.entries.filterTo(mutableSetOf()) { mask and (1 shl it.ordinal) != 0 },
                LocalTime.ofSecondOfDay(requireNotNull(data[minutes]) * 60L),
            )
        }
        return ReminderState(plan, data[generation] ?: 0, data[handled]?.let(LocalDate::ofEpochDay), data[member] ?: OWNER)
    }

    suspend fun write(state: ReminderState) {
        store.edit { data ->
            data[member] = state.memberId
            data[generation] = state.generation
            val plan = state.plan
            if (plan == null) {
                data.remove(days)
                data.remove(minutes)
            } else {
                data[days] = plan.days.sumOf { 1 shl it.ordinal }
                data[minutes] = plan.time.toSecondOfDay() / 60
            }
            state.handled?.let { data[handled] = it.toEpochDay() } ?: data.remove(handled)
        }
    }
}
