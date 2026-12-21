package com.miweight.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface GoalDao {
    @Query("SELECT * FROM weight_goal WHERE memberId = :member")
    fun observe(member: Long): Flow<Goal?>
    @Query("SELECT * FROM weight_goal WHERE memberId = :member")
    suspend fun current(member: Long): Goal?
    @Query("SELECT * FROM weight_goal ORDER BY memberId")
    suspend fun all(): List<Goal>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(goal: Goal)
    @Query("DELETE FROM weight_goal WHERE memberId = :member")
    suspend fun clear(member: Long)
    @Query("DELETE FROM weight_goal")
    suspend fun clearForRestore()
}
