package com.example.data.repository

import com.example.data.local.TransferHistoryDao
import com.example.data.local.entities.TransferHistoryEntity
import kotlinx.coroutines.flow.Flow

class TransferHistoryRepository(private val dao: TransferHistoryDao) {
    val allTransfers: Flow<List<TransferHistoryEntity>> = dao.observeAll()
    val sentTransfers: Flow<List<TransferHistoryEntity>> = dao.observeOutgoing()
    val receivedTransfers: Flow<List<TransferHistoryEntity>> = dao.observeIncoming()

    suspend fun recordTransfer(entry: TransferHistoryEntity) {
        dao.upsert(entry)
    }

    suspend fun deleteById(id: String) {
        dao.deleteById(id)
    }

    suspend fun clearAll() {
        dao.clearAll()
    }
}
