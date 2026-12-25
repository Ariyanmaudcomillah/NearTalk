package com.example.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.ArrayDeque

enum class DiagnosticEvent {
    P2P_GROUP_CREATED,
    P2P_GROUP_REMOVED,
    P2P_CLIENT_JOINED,
    P2P_CLIENT_LEFT,
    P2P_OVERFLOW_FALLBACK,
    TCP_CONNECTED,
    TCP_DISCONNECTED,
    SOCKET_TIMEOUT,
    HEARTBEAT_TIMEOUT,
    HEARTBEAT_PROBE_SENT,
    HEARTBEAT_PROBE_RECOVERED,
    TRANSPORT_SELECTED,
    TRANSPORT_CHANGED,
    RECONNECT_STARTED,
    RECONNECT_SUCCEEDED,
    RECONNECT_FAILED,
    FILE_TRANSFER_RESUMED,
    FILE_TRANSFER_REJECTED,
    BLUETOOTH_RADIO_DISABLED,
    CALLER_ID_MISMATCH,
}

data class DiagnosticRecord(
    val timestampMs: Long,
    val event: DiagnosticEvent,
    val localDeviceId: String = "",
    val remoteDeviceId: String = "",
    val sessionId: String = "",
    val transport: String = "",
    val detail: String = "",
)

/**
 * Structured, privacy-safe lifecycle event log for connection stability, Wi-Fi Direct,
 * and FastShare recovery.
 */
object ConnectionDiagnostics {
    private const val MAX_RECORDS = 500
    private val lock = Any()
    private val buffer = ArrayDeque<DiagnosticRecord>(MAX_RECORDS)
    private val _events = MutableStateFlow<List<DiagnosticRecord>>(emptyList())
    val events: StateFlow<List<DiagnosticRecord>> = _events.asStateFlow()

    fun record(
        event: DiagnosticEvent,
        localDeviceId: String = "",
        remoteDeviceId: String = "",
        sessionId: String = "",
        transport: String = "",
        detail: String = "",
        isWarning: Boolean = false,
    ) {
        val entry = DiagnosticRecord(
            timestampMs = System.currentTimeMillis(),
            event = event,
            localDeviceId = localDeviceId.take(40),
            remoteDeviceId = remoteDeviceId.take(40),
            sessionId = sessionId.take(48),
            transport = transport.take(32),
            detail = detail.take(180),
        )
        synchronized(lock) {
            if (buffer.size >= MAX_RECORDS) {
                buffer.removeFirst()
            }
            buffer.addLast(entry)
            _events.value = buffer.toList()
        }
        val msg = buildString {
            append(event.name)
            if (entry.localDeviceId.isNotBlank()) append(" local=").append(entry.localDeviceId)
            if (entry.remoteDeviceId.isNotBlank()) append(" remote=").append(entry.remoteDeviceId)
            if (entry.sessionId.isNotBlank()) append(" id=").append(entry.sessionId)
            if (entry.transport.isNotBlank()) append(" via=").append(entry.transport)
            if (entry.detail.isNotBlank()) append(" (").append(entry.detail).append(')')
        }
        if (isWarning ||
            event == DiagnosticEvent.SOCKET_TIMEOUT ||
            event == DiagnosticEvent.HEARTBEAT_TIMEOUT ||
            event == DiagnosticEvent.RECONNECT_FAILED ||
            event == DiagnosticEvent.CALLER_ID_MISMATCH
        ) {
            Logger.w("Diag", msg)
        } else {
            Logger.i("Diag", msg)
        }
    }

    fun snapshot(): List<DiagnosticRecord> = synchronized(lock) { buffer.toList() }

    fun countOf(event: DiagnosticEvent): Int = synchronized(lock) {
        buffer.count { it.event == event }
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _events.value = emptyList()
        }
    }
}
