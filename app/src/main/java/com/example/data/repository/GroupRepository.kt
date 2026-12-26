package com.example.data.repository

import com.example.data.local.GroupRoomDao
import com.example.data.local.entities.GroupRoomEntity
import com.example.util.Constants
import kotlinx.coroutines.flow.Flow

class GroupRepository(private val groupRoomDao: GroupRoomDao) {
    val allGroups: Flow<List<GroupRoomEntity>> = groupRoomDao.observeAllGroups()

    suspend fun getGroup(roomId: String): GroupRoomEntity? = groupRoomDao.getGroup(roomId)

    suspend fun getAllGroupsSnapshot(): List<GroupRoomEntity> = groupRoomDao.getAllGroups()

    suspend fun upsertGroup(group: GroupRoomEntity) {
        groupRoomDao.upsert(group)
    }

    suspend fun restoreGroups(groups: List<GroupRoomEntity>) {
        if (groups.isNotEmpty()) groupRoomDao.upsertAll(groups)
    }

    suspend fun ensureDefaultMeshRoom() {
        if (groupRoomDao.getGroup(Constants.MESH_PUBLIC_ROOM_ID) == null) {
            groupRoomDao.upsert(
                GroupRoomEntity(
                    roomId = Constants.MESH_PUBLIC_ROOM_ID,
                    roomName = Constants.MESH_PUBLIC_ROOM_NAME,
                    createdBy = "system",
                    createdAt = 0L,
                    isMeshPublic = true,
                ),
            )
        }
    }

    suspend fun deleteGroup(roomId: String) {
        groupRoomDao.deleteGroup(roomId)
    }
}
