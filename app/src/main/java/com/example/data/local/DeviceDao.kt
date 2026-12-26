package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entities.DeviceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceDao {
    @Query("SELECT * FROM devices ORDER BY lastConnectedAt DESC, displayName ASC")
    fun observeAllDevices(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE isTrusted = 1 AND isBlocked = 0 ORDER BY lastConnectedAt DESC, displayName ASC")
    fun observeTrustedDevices(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE isBlocked = 1 ORDER BY displayName ASC")
    fun observeBlockedDevices(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE id = :id LIMIT 1")
    fun observeDevice(id: String): Flow<DeviceEntity?>

    @Query("SELECT * FROM devices WHERE id = :id LIMIT 1")
    suspend fun getDevice(id: String): DeviceEntity?

    suspend fun getDeviceById(id: String): DeviceEntity? = getDevice(id)

    @Query("SELECT * FROM devices ORDER BY lastConnectedAt DESC")
    suspend fun getAllDevices(): List<DeviceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(device: DeviceEntity)

    suspend fun upsertDevice(device: DeviceEntity) = upsert(device)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(devices: List<DeviceEntity>)

    @Query("UPDATE devices SET isTrusted = :isTrusted WHERE id = :id")
    suspend fun setTrusted(id: String, isTrusted: Boolean)

    @Query("UPDATE devices SET isBlocked = :isBlocked WHERE id = :id")
    suspend fun setBlocked(id: String, isBlocked: Boolean)

    @Query("DELETE FROM devices WHERE id = :id")
    suspend fun deleteDevice(id: String)
}
