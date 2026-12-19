package com.miweight.data

import android.content.Context
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [MeasurementEntity::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun measurementDao(): MeasurementDao

    companion object {
        internal fun create(context: Context, profiles: ProfileStore, snapshots: Snapshots): AppDatabase {
            val upgrade = object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    val rows = db.query("SELECT * FROM measurements ORDER BY id").use { cursor ->
                        buildList { while (cursor.moveToNext()) add(cursor.legacyRow()) }
                    }
                    val profile = runBlocking { profiles.profile.first() }
                    snapshots.save(Archive(profile, rows), "升级前")
                    db.execSQL("ALTER TABLE measurements ADD COLUMN note TEXT")
                    db.execSQL("ALTER TABLE measurements ADD COLUMN deletedAt INTEGER")
                }
            }
            return Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "miweight.db")
                .addMigrations(upgrade)
                .build()
        }
    }
}
