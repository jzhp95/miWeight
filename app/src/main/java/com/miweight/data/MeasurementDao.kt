package com.miweight.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

internal const val LATEST_ON_OR_BEFORE =
    "SELECT * FROM measurements WHERE deletedAt IS NULL AND measuredAt <= :nowMillis ORDER BY measuredAt DESC, id DESC LIMIT 1"

@Dao
interface MeasurementDao {
    @Query("SELECT EXISTS(SELECT 1 FROM measurements WHERE deletedAt IS NULL AND measuredAt BETWEEN :start AND :through)")
    suspend fun hasReading(start: Long, through: Long): Boolean

    @Query("SELECT * FROM measurements WHERE deletedAt IS NULL ORDER BY measuredAt DESC, id DESC")
    fun observeAll(): Flow<List<MeasurementEntity>>

    @Query("SELECT * FROM measurements WHERE deletedAt IS NULL ORDER BY measuredAt DESC, id DESC LIMIT 2")
    fun observeRecent(): Flow<List<MeasurementEntity>>

    @Query("SELECT * FROM measurements WHERE id IN (:left, :right) AND deletedAt IS NULL")
    fun observePair(left: Long, right: Long): Flow<List<MeasurementEntity>>

    @Query("SELECT * FROM measurements WHERE id = :id AND deletedAt IS NULL")
    fun observe(id: Long): Flow<MeasurementEntity?>

    @Query("SELECT * FROM measurements WHERE deletedAt IS NULL ORDER BY measuredAt ASC, id ASC")
    suspend fun allChronological(): List<MeasurementEntity>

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

    @Update
    suspend fun update(items: List<MeasurementEntity>)

    @Query("SELECT * FROM measurements ORDER BY id")
    suspend fun archiveRows(): List<MeasurementEntity>

    @Query(LATEST_ON_OR_BEFORE)
    suspend fun latestOnOrBefore(nowMillis: Long): MeasurementEntity?

    @Query("SELECT * FROM measurements WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeTrash(): Flow<List<MeasurementEntity>>

    @Query("SELECT * FROM measurements WHERE id = :id")
    suspend fun byId(id: Long): MeasurementEntity?

    @Query("UPDATE measurements SET deletedAt = :now WHERE id = :id AND deletedAt IS NULL")
    suspend fun trash(id: Long, now: Long): Int

    @Query("UPDATE measurements SET deletedAt = NULL WHERE id = :id AND deletedAt IS NOT NULL")
    suspend fun restore(id: Long): Int

    @Query("DELETE FROM measurements WHERE id = :id AND deletedAt IS NOT NULL")
    suspend fun purge(id: Long): Int

    @Query("DELETE FROM measurements")
    suspend fun clearForRestore()

    @Insert
    suspend fun insertAll(rows: List<MeasurementEntity>)
}
