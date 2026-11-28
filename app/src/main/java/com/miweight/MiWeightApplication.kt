package com.miweight

import android.app.Application
import com.miweight.ble.ScaleRepository
import com.miweight.data.AppDatabase
import com.miweight.data.ProfileStore

class MiWeightApplication : Application() {
    lateinit var repository: ScaleRepository
        private set
    lateinit var profileStore: ProfileStore
        private set

    override fun onCreate() {
        super.onCreate()
        val database = AppDatabase.create(this)
        profileStore = ProfileStore(this)
        repository = ScaleRepository(this, database.measurementDao(), profileStore)
    }
}
