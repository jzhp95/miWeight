package com.miweight.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.miweight.protocol.Sex
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.profileDataStore by preferencesDataStore("profile")

class ProfileStore(context: Context) {
    private val dataStore = context.applicationContext.profileDataStore

    val needsRecalculation: Flow<Boolean> = dataStore.data.map { it[Keys.RECALCULATE] == true }

    val profile: Flow<UserProfile> = dataStore.data.map { prefs ->
        UserProfile(
            sex = prefs[Keys.SEX]?.let { runCatching { Sex.valueOf(it) }.getOrNull() },
            heightCm = prefs[Keys.HEIGHT]?.toDoubleOrNull(),
            birthday = prefs[Keys.BIRTHDAY]?.let { LocalDate.ofEpochDay(it) },
        )
    }

    suspend fun save(profile: UserProfile) = writeState(profile, true)

    internal suspend fun restore(profile: UserProfile) = writeState(profile, false)

    internal suspend fun writeState(profile: UserProfile, recalculate: Boolean) {
        dataStore.edit { prefs ->
            if (profile.sex == null) prefs.remove(Keys.SEX) else prefs[Keys.SEX] = profile.sex.name
            if (profile.heightCm == null) prefs.remove(Keys.HEIGHT) else prefs[Keys.HEIGHT] = profile.heightCm.toString()
            if (profile.birthday == null) prefs.remove(Keys.BIRTHDAY) else prefs[Keys.BIRTHDAY] = profile.birthday.toEpochDay()
            if (recalculate) prefs[Keys.RECALCULATE] = true else prefs.remove(Keys.RECALCULATE)
        }
    }

    suspend fun finishRecalculation() {
        dataStore.edit { it.remove(Keys.RECALCULATE) }
    }

    private object Keys {
        val SEX = stringPreferencesKey("sex")
        val HEIGHT = stringPreferencesKey("height_cm")
        val BIRTHDAY = longPreferencesKey("birthday_epoch_day")
        val RECALCULATE = booleanPreferencesKey("recalculate_measurements")
    }
}
