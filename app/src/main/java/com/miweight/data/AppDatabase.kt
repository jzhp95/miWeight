package com.miweight.data

import android.content.Context
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

internal const val ROOM_VERSION = 5
internal val ROOM_MIGRATION_STEPS = listOf(1 to 2, 2 to 3, 3 to 4, 4 to 5)
internal const val TAGS_COLUMN_SQL =
    "ALTER TABLE measurements ADD COLUMN tagsMask INTEGER NOT NULL DEFAULT 0"
internal const val GOAL_TABLE_SQL =
    "CREATE TABLE IF NOT EXISTS `weight_goal` (`id` INTEGER NOT NULL, `startAt` INTEGER NOT NULL, " +
        "`startCentiKg` INTEGER NOT NULL, `targetCentiKg` INTEGER NOT NULL, `deadlineEpochDay` INTEGER, " +
        "PRIMARY KEY(`id`))"

@Database(entities = [MeasurementEntity::class, Goal::class, MemberEntity::class], version = ROOM_VERSION, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun measurementDao(): MeasurementDao
    abstract fun memberDao(): MemberDao
    abstract fun goalDao(): GoalDao

    companion object {
        internal fun create(context: Context, profiles: ProfileStore, snapshots: Snapshots, journal: RestoreJournal): AppDatabase {
            // A rollback must use the schema it was written against. The coordinator
            // keeps the marker until the upgraded copy has also been verified.
            fun recoverOld(db: SupportSQLiteDatabase, version: Int) {
                if (db.version != version || !journal.inspect().pending) return
                val (old, recalculate) = journal.readVerified()
                check(version in 2..4 && old.format == "QINGHENG/${version - 1}") { RECOVERY_BLOCKED_MESSAGE }
                db.execSQL("DELETE FROM measurements")
                old.rows.forEach { row ->
                    check(db.insert("measurements", android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, row.legacyValues(version)) == row.id)
                }
                if (version >= 3) {
                    db.execSQL("DELETE FROM weight_goal")
                    old.goal?.let {
                        db.execSQL("INSERT INTO weight_goal VALUES (1,?,?,?,?)", arrayOf(it.startAt,it.startCentiKg,it.targetCentiKg,it.deadlineEpochDay))
                    }
                }
                runBlocking { profiles.writeState(old.profile, recalculate) }
            }
            val toVersion2 = object : Migration(ROOM_MIGRATION_STEPS[0].first, ROOM_MIGRATION_STEPS[0].second) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    recoverOld(db, 1)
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
                    recoverOld(db, 2)
                    val rows = db.query("SELECT * FROM measurements ORDER BY id").use { cursor ->
                        buildList { while (cursor.moveToNext()) add(cursor.storedMeasurement()) }
                    }
                    val profile = runBlocking { profiles.profile.first() }
                    snapshots.save(Archive(profile, rows), "升级前", legacy = true)
                    db.execSQL(GOAL_TABLE_SQL)
                }
            }
            val toVersion4 = object : Migration(ROOM_MIGRATION_STEPS[2].first, ROOM_MIGRATION_STEPS[2].second) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    recoverOld(db, 3)
                    val rows = db.query("SELECT * FROM measurements ORDER BY id").use { cursor ->
                        buildList { while (cursor.moveToNext()) add(cursor.storedMeasurement()) }
                    }
                    val goal = db.query(
                        "SELECT startAt, startCentiKg, targetCentiKg, deadlineEpochDay FROM weight_goal WHERE id = 1",
                    ).use { cursor -> if (cursor.moveToNext()) cursor.storedGoal() else null }
                    val profile = runBlocking { profiles.profile.first() }
                    snapshots.save(Archive(profile, rows, goal), "升级前", version = ARCHIVE_VERSION_V2)
                    db.execSQL(TAGS_COLUMN_SQL)
                }
            }
            val toVersion5 = object : Migration(4, 5) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    recoverOld(db, 4)
                    val rows = db.query("SELECT * FROM measurements ORDER BY id").use { c ->
                        buildList { while (c.moveToNext()) add(c.storedMeasurement()) }
                    }
                    val goal = db.query("SELECT * FROM weight_goal WHERE id=1").use { if (it.moveToNext()) it.storedGoal() else null }
                    val profile = runBlocking { profiles.profile.first() }
                    snapshots.save(Archive(profile, rows, goal), "升级前", version = ARCHIVE_VERSION)
                    db.execSQL("CREATE TABLE members (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, displayName TEXT NOT NULL, sex TEXT, heightCm REAL, birthdayEpochDay INTEGER, archivedAt INTEGER)")
                    db.execSQL("CREATE UNIQUE INDEX index_members_displayName ON members(displayName)")
                    db.execSQL("INSERT INTO members (id,displayName,sex,heightCm,birthdayEpochDay) VALUES (1,'主人',?,?,?)",
                        arrayOf(profile.sex?.name, profile.heightCm, profile.birthday?.toEpochDay()))
                    if (runBlocking { profiles.needsRecalculation.first() }) {
                        rows.forEach { row ->
                            val values = MeasurementMapper.applyMetrics(row, profile).legacyValues(4)
                            check(db.update("measurements", android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, values, "id=?", arrayOf(row.id)) == 1)
                        }
                    }
                    db.execSQL("ALTER TABLE measurements ADD COLUMN memberId INTEGER DEFAULT 1")
                    db.execSQL("CREATE INDEX index_measurements_memberId_deletedAt_measuredAt ON measurements(memberId,deletedAt,measuredAt)")
                    db.execSQL("ALTER TABLE weight_goal RENAME TO old_goal")
                    db.execSQL("CREATE TABLE weight_goal (memberId INTEGER NOT NULL PRIMARY KEY, startAt INTEGER NOT NULL, startCentiKg INTEGER NOT NULL, targetCentiKg INTEGER NOT NULL, deadlineEpochDay INTEGER)")
                    db.execSQL("INSERT INTO weight_goal SELECT 1,startAt,startCentiKg,targetCentiKg,deadlineEpochDay FROM old_goal WHERE id=1")
                    db.execSQL("DROP TABLE old_goal")
                }
            }
            return Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "miweight.db")
                .addMigrations(toVersion2, toVersion3, toVersion4, toVersion5)
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("INSERT INTO members(id,displayName) VALUES(1,'主人')")
                    }
                })
                .build()
        }
    }
}
