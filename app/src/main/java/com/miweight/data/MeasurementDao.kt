package com.miweight.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MeasurementDao {
    @Query("SELECT * FROM measurements ORDER BY measuredAt DESC, id DESC")
    fun observeAll(): Flow<List<MeasurementEntity>>

    @Query("SELECT * FROM measurements ORDER BY measuredAt DESC, id DESC LIMIT 2")
    fun observeRecent(): Flow<List<MeasurementEntity>>

    @Query("SELECT * FROM measurements WHERE id = :id")
    fun observe(id: Long): Flow<MeasurementEntity?>

    @Query("SELECT * FROM measurements ORDER BY measuredAt ASC, id ASC")
    suspend fun allChronological(): List<MeasurementEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: MeasurementEntity): Long

    @Query("SELECT id FROM measurements WHERE dedupKey = :dedupKey")
    suspend fun findIdByDedupKey(dedupKey: String): Long?

    @Update
    suspend fun update(items: List<MeasurementEntity>)

    @Query("DELETE FROM measurements WHERE id = :id")
    suspend fun delete(id: Long)
}
