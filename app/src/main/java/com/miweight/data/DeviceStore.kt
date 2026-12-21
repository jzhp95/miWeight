package com.miweight.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first

internal class DeviceStore(context: Context) {
    private val key = stringPreferencesKey("preferred_address")
    private val store = PreferenceDataStoreFactory.create {
        context.noBackupFilesDir.resolve("scale.preferences_pb")
    }

    suspend fun read(): String? = store.data.first()[key]

    suspend fun save(address: String?) {
        store.edit { if (address == null) it.remove(key) else it[key] = address }
    }
}
