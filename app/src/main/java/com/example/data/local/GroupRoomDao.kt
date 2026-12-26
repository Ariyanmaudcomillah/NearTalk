package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entities.GroupRoomEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GroupRoomDao {
    @Query("SELECT * FROM group_rooms ORDER BY isMeshPublic DESC, createdAt DESC")
    fun observeAllGroups(): Flow<List<GroupRoomEntity>>

    @Query("SELECT * FROM group_rooms WHERE roomId = :roomId LIMIT 1")
    suspend fun getGroup(roomId: String): GroupRoomEntity?

    @Query("SELECT * FROM group_rooms ORDER BY isMeshPublic DESC, createdAt DESC")
    suspend fun getAllGroups(): List<GroupRoomEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(group: GroupRoomEntity)

    suspend fun upsertGroup(group: GroupRoomEntity) = upsert(group)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(groups: List<GroupRoomEntity>)

    @Query("DELETE FROM group_rooms WHERE roomId = :roomId")
    suspend fun deleteGroup(roomId: String)
}
