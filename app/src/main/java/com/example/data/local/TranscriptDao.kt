package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entities.TranscriptEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TranscriptDao {
    @Query("SELECT * FROM transcripts")
    fun observeAll(): Flow<List<TranscriptEntity>>

    @Query("SELECT * FROM transcripts WHERE messageId = :messageId LIMIT 1")
    suspend fun getByMessageId(messageId: String): TranscriptEntity?

    @Query("SELECT * FROM transcripts")
    suspend fun getAllTranscripts(): List<TranscriptEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TranscriptEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<TranscriptEntity>)

    @Query("DELETE FROM transcripts WHERE messageId = :messageId")
    suspend fun deleteByMessageId(messageId: String)
}
