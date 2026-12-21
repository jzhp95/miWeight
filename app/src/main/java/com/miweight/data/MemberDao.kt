package com.miweight.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface MemberDao {
    @Query("SELECT * FROM members ORDER BY id")
    fun observe(): Flow<List<MemberEntity>>
    @Query("SELECT * FROM members ORDER BY id")
    suspend fun all(): List<MemberEntity>
    @Query("SELECT * FROM members WHERE id = :id")
    suspend fun get(id: Long): MemberEntity?
    @Query("SELECT * FROM members WHERE id = :id AND archivedAt IS NULL")
    fun observeActive(id: Long): Flow<MemberEntity?>
    @Query("SELECT EXISTS(SELECT 1 FROM members WHERE id != 1)")
    suspend fun hasFamily(): Boolean
    @Insert suspend fun insert(member: MemberEntity): Long
    @Update suspend fun update(member: MemberEntity)
    @Query("DELETE FROM members") suspend fun clearForRestore()
}
