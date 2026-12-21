package com.miweight.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

internal const val LATEST_ON_OR_BEFORE =
    "SELECT * FROM measurements WHERE memberId = :member AND deletedAt IS NULL AND measuredAt <= :nowMillis ORDER BY measuredAt DESC, id DESC LIMIT 1"

@Dao
interface MeasurementDao {
    @Query("SELECT EXISTS(SELECT 1 FROM measurements WHERE memberId = :member AND deletedAt IS NULL AND measuredAt BETWEEN :start AND :through)")
    suspend fun hasReading(member: Long, start: Long, through: Long): Boolean

    @Query("SELECT * FROM measurements WHERE memberId = :member AND deletedAt IS NULL ORDER BY measuredAt DESC, id DESC")
    fun observeAll(member: Long): Flow<List<MeasurementEntity>>

    @Query("SELECT * FROM measurements WHERE memberId = :member AND deletedAt IS NULL ORDER BY measuredAt DESC, id DESC LIMIT 2")
    fun observeRecent(member: Long): Flow<List<MeasurementEntity>>

    @Query("SELECT * FROM measurements WHERE memberId = :member AND id IN (:left, :right) AND deletedAt IS NULL")
    fun observePair(member: Long, left: Long, right: Long): Flow<List<MeasurementEntity>>

    @Query("SELECT * FROM measurements WHERE memberId = :member AND id = :id AND deletedAt IS NULL")
    fun observe(member: Long, id: Long): Flow<MeasurementEntity?>

    @Query("SELECT * FROM measurements WHERE memberId = :member AND deletedAt IS NULL ORDER BY measuredAt ASC, id ASC")
    suspend fun allChronological(member: Long): List<MeasurementEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: MeasurementEntity): Long

    @Query("SELECT id FROM measurements WHERE dedupKey = :dedupKey")
    suspend fun findIdByDedupKey(dedupKey: String): Long?

    // Range on the indexed legacy key includes both -1 and decimal impedance.
    // Include trash so a replay cannot resurrect a deleted measurement.
    @Query(
        "SELECT * FROM measurements WHERE dedupKey >= :prefix AND dedupKey < :upper " +
            "AND scaleTimeValid = 1 AND deviceAddress = :address AND weightRaw = :raw AND unit = :unit " +
            "ORDER BY dedupKey DESC LIMIT 1",
    )
    suspend fun byScaleReading(prefix: String, upper: String, address: String, raw: Int, unit: String): MeasurementEntity?

    @Query("SELECT * FROM measurements WHERE id = :id AND dedupKey = :key AND deletedAt IS NULL")
    suspend fun byPhysicalIdentity(id: Long, key: String): MeasurementEntity?

    @Query("SELECT * FROM measurements WHERE id = :id AND memberId IS :member AND deletedAt IS NULL")
    suspend fun assigned(id: Long, member: Long?): MeasurementEntity?

    @Query("SELECT * FROM measurements WHERE memberId IS NULL AND deletedAt IS NULL ORDER BY measuredAt DESC, id DESC")
    fun pending(): Flow<List<MeasurementEntity>>

    @Query("SELECT COUNT(*) FROM measurements WHERE memberId IS NULL AND deletedAt IS NULL")
    fun pendingCount(): Flow<Int>

    @Query("""
        SELECT m.* FROM members AS u JOIN measurements AS m ON m.id IN (
            SELECT id FROM measurements WHERE memberId = u.id AND deletedAt IS NULL
            AND measuredAt BETWEEN :start AND :end ORDER BY measuredAt DESC, id DESC LIMIT 5
        ) WHERE u.archivedAt IS NULL
    """)
    suspend fun samples(start: Long, end: Long): List<MeasurementEntity>

    @Update
    suspend fun update(items: List<MeasurementEntity>)

    @Query("SELECT * FROM measurements ORDER BY id")
    suspend fun archiveRows(): List<MeasurementEntity>

    @Query(LATEST_ON_OR_BEFORE)
    suspend fun latestOnOrBefore(member: Long, nowMillis: Long): MeasurementEntity?

    @Query("SELECT * FROM measurements WHERE memberId = :member AND deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeTrash(member: Long): Flow<List<MeasurementEntity>>

    @Query("SELECT * FROM measurements WHERE memberId = :member AND id = :id")
    suspend fun byId(member: Long, id: Long): MeasurementEntity?

    @Query("UPDATE measurements SET deletedAt = :now WHERE memberId = :member AND id = :id AND deletedAt IS NULL")
    suspend fun trash(member: Long, id: Long, now: Long): Int

    @Query("UPDATE measurements SET deletedAt = NULL WHERE memberId = :member AND id = :id AND deletedAt IS NOT NULL")
    suspend fun restore(member: Long, id: Long): Int

    @Query("DELETE FROM measurements WHERE memberId = :member AND id = :id AND deletedAt IS NOT NULL")
    suspend fun purge(member: Long, id: Long): Int

    @Query("DELETE FROM measurements")
    suspend fun clearForRestore()

    @Insert
    suspend fun insertAll(rows: List<MeasurementEntity>)
}
