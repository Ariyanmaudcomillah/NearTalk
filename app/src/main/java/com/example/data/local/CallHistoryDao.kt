package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entities.CallHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CallHistoryDao {
    @Query("SELECT * FROM call_history ORDER BY startTime DESC")
    fun observeAllCalls(): Flow<List<CallHistoryEntity>>

    @Query("SELECT * FROM call_history ORDER BY startTime DESC")
    suspend fun getAllCalls(): List<CallHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(call: CallHistoryEntity)

    suspend fun insertCall(call: CallHistoryEntity) = insert(call)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(calls: List<CallHistoryEntity>)

    @Query("DELETE FROM call_history WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM call_history")
    suspend fun clearAll()
}
