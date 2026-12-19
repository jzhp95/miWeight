package com.miweight.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GoalDao {
    @Query("SELECT * FROM weight_goal WHERE id = 1")
    fun observe(): Flow<Goal?>

    @Query("SELECT * FROM weight_goal WHERE id = 1")
    suspend fun current(): Goal?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(goal: Goal)

    @Query("DELETE FROM weight_goal")
    suspend fun clear()
}
