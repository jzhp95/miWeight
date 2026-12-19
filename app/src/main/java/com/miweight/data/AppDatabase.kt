package com.miweight.data

import android.content.Context
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

internal const val ROOM_VERSION = 3
internal val ROOM_MIGRATION_STEPS = listOf(1 to 2, 2 to 3)
internal const val GOAL_TABLE_SQL =
    "CREATE TABLE IF NOT EXISTS `weight_goal` (`id` INTEGER NOT NULL, `startAt` INTEGER NOT NULL, " +
        "`startCentiKg` INTEGER NOT NULL, `targetCentiKg` INTEGER NOT NULL, `deadlineEpochDay` INTEGER, " +
        "PRIMARY KEY(`id`))"

@Database(entities = [MeasurementEntity::class, Goal::class], version = ROOM_VERSION, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun measurementDao(): MeasurementDao
    abstract fun goalDao(): GoalDao

    companion object {
        internal fun create(context: Context, profiles: ProfileStore, snapshots: Snapshots): AppDatabase {
            val toVersion2 = object : Migration(ROOM_MIGRATION_STEPS[0].first, ROOM_MIGRATION_STEPS[0].second) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    val rows = db.query("SELECT * FROM measurements ORDER BY id").use { cursor ->
                        buildList { while (cursor.moveToNext()) add(cursor.legacyRow()) }
                    }
                    val profile = runBlocking { profiles.profile.first() }
                    snapshots.save(Archive(profile, rows), "升级前", legacy = true)
                    db.execSQL("ALTER TABLE measurements ADD COLUMN note TEXT")
                    db.execSQL("ALTER TABLE measurements ADD COLUMN deletedAt INTEGER")
                }
            }
            val toVersion3 = object : Migration(ROOM_MIGRATION_STEPS[1].first, ROOM_MIGRATION_STEPS[1].second) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    val rows = db.query("SELECT * FROM measurements ORDER BY id").use { cursor ->
                        buildList { while (cursor.moveToNext()) add(cursor.storedMeasurement()) }
                    }
                    val profile = runBlocking { profiles.profile.first() }
                    snapshots.save(Archive(profile, rows), "升级前", legacy = true)
                    db.execSQL(GOAL_TABLE_SQL)
                }
            }
            return Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "miweight.db")
                .addMigrations(toVersion2, toVersion3)
                .build()
        }
    }
}
