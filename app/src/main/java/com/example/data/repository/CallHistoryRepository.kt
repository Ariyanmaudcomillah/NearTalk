package com.example.data.repository

import com.example.data.local.CallHistoryDao
import com.example.data.local.entities.CallHistoryEntity
import kotlinx.coroutines.flow.Flow

class CallHistoryRepository(private val callHistoryDao: CallHistoryDao) {
    val allCalls: Flow<List<CallHistoryEntity>> = callHistoryDao.observeAllCalls()

    suspend fun getAllCallsSnapshot(): List<CallHistoryEntity> = callHistoryDao.getAllCalls()

    suspend fun recordCall(call: CallHistoryEntity) {
        callHistoryDao.insert(call)
    }

    suspend fun restoreCalls(calls: List<CallHistoryEntity>) {
        if (calls.isNotEmpty()) callHistoryDao.insertAll(calls)
    }

    suspend fun deleteCall(id: String) {
        callHistoryDao.deleteById(id)
    }

    suspend fun clearAll() {
        callHistoryDao.clearAll()
    }
}
