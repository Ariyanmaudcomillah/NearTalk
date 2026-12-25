package com.example.util

import java.util.UUID

object Constants {
    const val APP_NAME = "NEAR TALK"
    const val PROTOCOL_VERSION: Byte = 1

    // Unique 128-bit UUIDs for NEAR TALK BLE discovery, GATT Friend Request, & RFCOMM transport
    val NEAR_TALK_BLE_SERVICE_UUID: UUID = UUID.fromString("8E4A7C10-3B2F-4D9A-9E12-7A6B5C4D3E21")
    val NEAR_TALK_RFCOMM_UUID: UUID = UUID.fromString("9F5B8D21-4C30-4EAB-AF23-8B7C6D5E4F32")
    val NEAR_TALK_GATT_SERVICE_UUID: UUID = UUID.fromString("A16C9E32-5D41-4FBC-B034-9C8D7E6F5043")
    val CHAR_FRIEND_REQUEST_UUID: UUID = UUID.fromString("A16C9E33-5D41-4FBC-B034-9C8D7E6F5043")
    val CHAR_FRIEND_DECISION_UUID: UUID = UUID.fromString("A16C9E34-5D41-4FBC-B034-9C8D7E6F5043")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    const val RFCOMM_SERVICE_NAME = "NearTalkDirect"

    // Built-in offline mesh group channel
    const val MESH_PUBLIC_ROOM_ID = "mesh_public"
    const val MESH_PUBLIC_ROOM_NAME = "Nearby Mesh Room"
    const val GROUP_CONVERSATION_PREFIX = "group:"
    const val MESH_DEFAULT_TTL = 4
    const val MAX_CONNECTED_PEERS = 5

    // Discovery & connection timings
    const val BLE_SCAN_TIMEOUT_MS = 25_000L
    const val RFCOMM_CONNECT_TIMEOUT_MS = 12_000L
    const val HANDSHAKE_TIMEOUT_MS = 10_000L
    const val HEARTBEAT_INTERVAL_MS = 5_000L
    const val HEARTBEAT_TIMEOUT_MS = 40_000L
    const val HEARTBEAT_PROBE_GRACE_MS = 8_000L
    const val WIFI_DIRECT_MAX_CLIENTS = 6
    const val RECONNECT_MAX_ATTEMPTS = 5
    const val RECONNECT_INITIAL_DELAY_MS = 1_500L
    const val AUTO_RECONNECT_COOLDOWN_MS = 18_000L
    const val PROXIMITY_WATCHDOG_INTERVAL_MS = 12_000L
    const val WIFI_DIRECT_AUTO_DISCOVERY_INTERVAL_MS = 24_000L
    const val DUPLICATE_SESSION_REASON = "DUPLICATE_SESSION"

    // Local Wi-Fi / Hotspot LAN discovery & high-speed TCP transport
    const val WIFI_LAN_TCP_PORT = 45882
    const val WIFI_LAN_DISCOVERY_PORT = 45883
    const val FAST_SHARE_TCP_PORT = 45884
    const val MULTI_DEVICE_SYNC_TCP_PORT = 45885
    const val FAST_SHARE_CHUNK_BYTES = 524_288 // 512 KB high-speed TCP encrypted blocks
    const val WIFI_LAN_BEACON_MAGIC = "NTWIFI1"
    const val WIFI_LAN_BEACON_INTERVAL_MS = 2_500L
    const val WIFI_LAN_PEER_STALE_MS = 25_000L
    const val WIFI_LAN_CONNECT_TIMEOUT_MS = 6_000L

    // Packet limits & bounded queues
    const val PACKET_MAGIC_0: Byte = 0x4E // 'N'
    const val PACKET_MAGIC_1: Byte = 0x54 // 'T'
    const val MAX_PACKET_PAYLOAD_BYTES = 65_536 // 64 KB cap per RFCOMM/TCP frame
    const val AUDIO_OUTBOUND_QUEUE_CAPACITY = 16
    const val VIDEO_OUTBOUND_QUEUE_CAPACITY = 2
    const val CONTROL_OUTBOUND_QUEUE_CAPACITY = 256
    const val IMAGE_CHUNK_SIZE_BYTES = 49_152
    const val FILE_CHUNK_SIZE_BYTES = 49_152
    const val MAX_CHAT_IMAGE_BYTES = 100 * 1024 * 1024 // 100 MB HD / original photos
    const val MAX_CHAT_FILE_BYTES_LONG = 4L * 1024L * 1024L * 1024L // 4 GB Fast Share Wi-Fi Turbo files
    const val MAX_CHAT_VIDEO_BYTES_LONG = 4L * 1024L * 1024L * 1024L // 4 GB Fast Share Wi-Fi Turbo videos
    const val MAX_CHAT_FILE_BYTES = 1_500 * 1024 * 1024 // ~1.5 GB legacy Bluetooth Int-bounded fallback cap
    const val MAX_CHAT_VIDEO_BYTES = 1_500 * 1024 * 1024 // ~1.5 GB legacy Bluetooth Int-bounded fallback cap
    const val MAX_ORDINARY_CHAT_FILE_BYTES = 25L * 1024L * 1024L // 25 MB ordinary chat documents/files
    const val MAX_ORDINARY_CHAT_VIDEO_BYTES = 25L * 1024L * 1024L // 25 MB ordinary chat short clips
    const val MAX_VOICE_NOTE_BYTES = 15 * 1024 * 1024 // 15 MB voice notes
    const val PROXIMITY_ALERT_COOLDOWN_MS = 5 * 60_000L

    // Audio & Opus configuration (16 kHz mono 20 ms speech frames)
    const val AUDIO_SAMPLE_RATE_HZ = 16_000
    const val AUDIO_CHANNELS = 1
    const val AUDIO_FRAME_DURATION_MS = 20
    const val AUDIO_FRAME_SAMPLES = 320 // 16000 * 0.020
    const val OPUS_DEFAULT_BITRATE_BPS = 16_000
    const val OPUS_MIN_BITRATE_BPS = 10_000
    const val OPUS_MAX_BITRATE_BPS = 24_000
    const val OPUS_WIFI_BITRATE_BPS = 28_000
    const val JITTER_BUFFER_MAX_FRAMES = 14
    const val JITTER_BUFFER_TARGET_FRAMES = 2

    // Notification channels & IDs
    const val CHANNEL_CALLS = "neartalk_calls"
    const val CHANNEL_BLUETOOTH = "neartalk_bluetooth"
    const val CHANNEL_MESSAGES = "neartalk_messages"
    const val NOTIFICATION_ID_BLUETOOTH = 1001
    const val NOTIFICATION_ID_ACTIVE_CALL = 1002
    const val NOTIFICATION_ID_INCOMING_CALL = 1003
    const val NOTIFICATION_ID_MESSAGE_BASE = 2000
    const val NOTIFICATION_ID_PROXIMITY_BASE = 3000
}
