package com.example.data.repository

import com.example.data.local.DeviceDao
import com.example.data.local.entities.DeviceEntity
import kotlinx.coroutines.flow.Flow

class DeviceRepository(private val deviceDao: DeviceDao) {
    val allDevices: Flow<List<DeviceEntity>> = deviceDao.observeAllDevices()
    val trustedDevices: Flow<List<DeviceEntity>> = deviceDao.observeTrustedDevices()
    val blockedDevices: Flow<List<DeviceEntity>> = deviceDao.observeBlockedDevices()

    fun observeDevice(deviceId: String): Flow<DeviceEntity?> = deviceDao.observeDevice(deviceId)

    suspend fun getDevice(deviceId: String): DeviceEntity? = deviceDao.getDevice(deviceId)

    suspend fun getAllDevicesSnapshot(): List<DeviceEntity> = deviceDao.getAllDevices()

    suspend fun isTrusted(deviceId: String): Boolean = deviceDao.getDevice(deviceId)?.isTrusted == true

    suspend fun isBlocked(deviceId: String): Boolean = deviceDao.getDevice(deviceId)?.isBlocked == true

    suspend fun upsertDevice(device: DeviceEntity) {
        deviceDao.upsert(device)
    }

    suspend fun restoreDevices(devices: List<DeviceEntity>) {
        if (devices.isNotEmpty()) deviceDao.upsertAll(devices)
    }

    suspend fun setTrusted(deviceId: String, isTrusted: Boolean) {
        deviceDao.setTrusted(deviceId, isTrusted)
    }

    suspend fun setBlocked(deviceId: String, isBlocked: Boolean) {
        deviceDao.setBlocked(deviceId, isBlocked)
    }

    suspend fun deleteDevice(deviceId: String) {
        deviceDao.deleteDevice(deviceId)
    }
}
