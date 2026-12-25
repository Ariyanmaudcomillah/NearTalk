package com.example.messaging

import com.example.util.Constants
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer

data class WireTextMessage(
    val messageId: String,
    val timestamp: Long,
    val sequenceNumber: Long,
    val content: String,
    val replyToMessageId: String? = null,
    val replyPreview: String? = null,
    val expiresInSeconds: Long = 0L,
)

data class WireImageChunk(
    val messageId: String,
    val timestamp: Long,
    val sequenceNumber: Long,
    val chunkIndex: Int,
    val totalChunks: Int,
    val totalBytes: Int,
    val caption: String,
    val data: ByteArray,
)

data class WireVoiceNoteChunk(
    val messageId: String,
    val timestamp: Long,
    val sequenceNumber: Long,
    val chunkIndex: Int,
    val totalChunks: Int,
    val totalBytes: Int,
    val durationMs: Long,
    val data: ByteArray,
)

data class WireFileChunk(
    val messageId: String,
    val timestamp: Long,
    val sequenceNumber: Long,
    val chunkIndex: Int,
    val totalChunks: Int,
    val totalBytes: Int,
    val fileName: String,
    val mimeType: String,
    val data: ByteArray,
)

data class WireReaction(
    val messageId: String,
    val reaction: String?,
)

data class WireGroupMeshMessage(
    val messageId: String,
    val roomId: String,
    val roomName: String,
    val originSenderId: String,
    val originSenderName: String,
    val timestamp: Long,
    val sequenceNumber: Long,
    val content: String,
    val ttl: Int,
    val hopCount: Int,
    val replyToMessageId: String? = null,
    val replyPreview: String? = null,
    val expiresInSeconds: Long = 0L,
)

data class WireMeshMediaChunk(
    val messageId: String,
    val roomId: String,
    val roomName: String,
    val originSenderId: String,
    val originSenderName: String,
    val mediaKind: Int, // 1=IMAGE, 2=VOICE_NOTE, 3=FILE, 4=VIDEO
    val timestamp: Long,
    val sequenceNumber: Long,
    val chunkIndex: Int,
    val totalChunks: Int,
    val totalBytes: Int,
    val durationMs: Long,
    val fileName: String,
    val mimeType: String,
    val ttl: Int,
    val hopCount: Int,
    val expiresInSeconds: Long = 0L,
    val data: ByteArray,
)

data class WireSosAlert(
    val alertId: String,
    val originSenderId: String,
    val originSenderName: String,
    val note: String,
    val timestamp: Long,
    val ttl: Int,
)

data class WireMessageEdit(
    val messageId: String,
    val newContent: String,
)

data class WireTransferCancel(
    val messageId: String,
)

data class WirePollVote(
    val messageId: String,
    val optionIndex: Int,
    val voterId: String,
    val voterName: String,
)

data class WireUserStatus(
    val statusId: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val bgColorArgb: Int,
    val createdAt: Long,
    val expiresAt: Long,
    val imageBytes: ByteArray? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WireUserStatus) return false
        return statusId == other.statusId &&
            senderId == other.senderId &&
            senderName == other.senderName &&
            text == other.text &&
            bgColorArgb == other.bgColorArgb &&
            createdAt == other.createdAt &&
            expiresAt == other.expiresAt &&
            (imageBytes?.contentEquals(other.imageBytes) ?: (other.imageBytes == null))
    }

    override fun hashCode(): Int = statusId.hashCode()
}

data class MeshDirectoryEntry(
    val deviceId: String,
    val displayName: String,
    val identityPubB64: String,
    val hopCount: Int,
)

data class WireDirectMeshEnvelope(
    val messageId: String,
    val targetPeerId: String,
    val originSenderId: String,
    val originSenderName: String,
    val originIdentityPubB64: String,
    val timestamp: Long,
    val sequenceNumber: Long,
    val contentTypeCode: Int, // 0=TEXT, 1=POLL, 2=GAME
    val ttl: Int,
    val hopCount: Int,
    val isEncryptedE2E: Boolean,
    val payloadBytes: ByteArray,
    val expiresInSeconds: Long = 0L,
    val isViewOnce: Boolean = false,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WireDirectMeshEnvelope) return false
        return messageId == other.messageId &&
            targetPeerId == other.targetPeerId &&
            originSenderId == other.originSenderId &&
            originSenderName == other.originSenderName &&
            originIdentityPubB64 == other.originIdentityPubB64 &&
            timestamp == other.timestamp &&
            sequenceNumber == other.sequenceNumber &&
            contentTypeCode == other.contentTypeCode &&
            ttl == other.ttl &&
            hopCount == other.hopCount &&
            isEncryptedE2E == other.isEncryptedE2E &&
            payloadBytes.contentEquals(other.payloadBytes) &&
            expiresInSeconds == other.expiresInSeconds &&
            isViewOnce == other.isViewOnce
    }

    override fun hashCode(): Int = messageId.hashCode()
}

data class WireDirectMeshAck(
    val messageId: String,
    val originSenderId: String,
    val recipientId: String,
    val hopsTaken: Int,
    val ttl: Int,
)

data class WireMeshCallSignal(
    val callId: String,
    val signalType: Int, // 1=REQUEST, 2=ACCEPT, 3=REJECT, 4=END
    val originSenderId: String,
    val originSenderName: String,
    val targetPeerId: String,
    val isVideo: Boolean,
    val ttl: Int,
    val hopCount: Int,
    val reason: String = "",
)

data class WireMeshMediaFrame(
    val callId: String,
    val originSenderId: String,
    val targetPeerId: String,
    val ttl: Int,
    val hopCount: Int,
    val frameBytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WireMeshMediaFrame) return false
        return callId == other.callId &&
            originSenderId == other.originSenderId &&
            targetPeerId == other.targetPeerId &&
            ttl == other.ttl &&
            hopCount == other.hopCount &&
            frameBytes.contentEquals(other.frameBytes)
    }

    override fun hashCode(): Int = callId.hashCode()
}

data class WireViewOnceOpened(
    val messageId: String,
)

data class WireGameMove(
    val messageId: String,
    val updatedBoardJson: String,
)

data class WireLocationUpdate(
    val messageId: String,
    val updatedLocationJson: String,
)

data class TicTacToeState(
    val board: String = "         ", // 9 chars: ' ', 'X', 'O'
    val playerXId: String = "",
    val playerXName: String = "",
    val playerOId: String = "",
    val playerOName: String = "",
    val nextTurnSymbol: String = "X",
    val winnerSymbol: String = "", // "", "X", "O", "D"
)

object GameContentCodec {
    const val MESH_GAME_PREFIX = "__NEARTALK_GAME__:"

    fun initial(creatorId: String, creatorName: String): TicTacToeState = TicTacToeState(
        board = "         ",
        playerXId = creatorId,
        playerXName = creatorName.ifBlank { "Player X" },
        playerOId = "",
        playerOName = "",
        nextTurnSymbol = "X",
        winnerSymbol = "",
    )

    fun encode(state: TicTacToeState): String {
        return JSONObject().apply {
            put("b", state.board)
            put("xId", state.playerXId)
            put("xN", state.playerXName)
            put("oId", state.playerOId)
            put("oN", state.playerOName)
            put("t", state.nextTurnSymbol)
            put("w", state.winnerSymbol)
        }.toString()
    }

    fun decode(raw: String): TicTacToeState? = runCatching {
        val clean = raw.removePrefix(MESH_GAME_PREFIX)
        val obj = JSONObject(clean)
        val board = obj.getString("b")
        if (board.length != 9) return null
        TicTacToeState(
            board = board,
            playerXId = obj.optString("xId", ""),
            playerXName = obj.optString("xN", "Player X"),
            playerOId = obj.optString("oId", ""),
            playerOName = obj.optString("oN", "Player O"),
            nextTurnSymbol = obj.optString("t", "X"),
            winnerSymbol = obj.optString("w", ""),
        )
    }.getOrNull()

    fun applyMove(
        raw: String,
        cellIndex: Int,
        actorId: String,
        actorName: String,
        reset: Boolean = false,
    ): String {
        val cur = decode(raw) ?: return raw
        if (reset) {
            return encode(
                cur.copy(
                    board = "         ",
                    nextTurnSymbol = "X",
                    winnerSymbol = "",
                ),
            )
        }
        if (cellIndex !in 0..8 || cur.winnerSymbol.isNotBlank() || cur.board[cellIndex] != ' ') {
            return raw
        }
        val expectedSymbol = cur.nextTurnSymbol
        // Assign Player O automatically on first non-X player's tap
        var nextXId = cur.playerXId
        var nextXName = cur.playerXName
        var nextOId = cur.playerOId
        var nextOName = cur.playerOName

        if (expectedSymbol == "X") {
            if (nextXId.isNotBlank() && nextXId != actorId) return raw
            if (nextXId.isBlank()) {
                nextXId = actorId
                nextXName = actorName
            }
        } else {
            if (nextOId.isBlank()) {
                if (actorId == nextXId) return raw // Same user can't play both X and O unless single-seat impossible
                nextOId = actorId
                nextOName = actorName
            } else if (nextOId != actorId) {
                return raw
            }
        }

        val chars = cur.board.toCharArray()
        chars[cellIndex] = expectedSymbol[0]
        val newBoard = String(chars)
        val winner = evaluateWinner(newBoard)
        val nextTurn = if (winner.isBlank()) (if (expectedSymbol == "X") "O" else "X") else cur.nextTurnSymbol

        return encode(
            TicTacToeState(
                board = newBoard,
                playerXId = nextXId,
                playerXName = nextXName,
                playerOId = nextOId,
                playerOName = nextOName,
                nextTurnSymbol = nextTurn,
                winnerSymbol = winner,
            ),
        )
    }

    private fun evaluateWinner(b: String): String {
        val lines = arrayOf(
            intArrayOf(0, 1, 2),
            intArrayOf(3, 4, 5),
            intArrayOf(6, 7, 8),
            intArrayOf(0, 3, 6),
            intArrayOf(1, 4, 7),
            intArrayOf(2, 5, 8),
            intArrayOf(0, 4, 8),
            intArrayOf(2, 4, 6),
        )
        for (line in lines) {
            val a = b[line[0]]
            if (a != ' ' && a == b[line[1]] && a == b[line[2]]) {
                return a.toString()
            }
        }
        return if (' ' !in b) "D" else ""
    }
}

data class PollOptionData(
    val text: String,
    val voterIds: List<String> = emptyList(),
)

data class PollData(
    val question: String,
    val options: List<PollOptionData>,
)

object PollContentCodec {
    const val MESH_POLL_PREFIX = "__NEARTALK_POLL__:"

    fun encode(poll: PollData): String {
        val root = JSONObject().apply {
            put("q", poll.question)
            put("o", JSONArray().apply {
                poll.options.forEach { opt ->
                    put(JSONObject().apply {
                        put("t", opt.text)
                        put("v", JSONArray(opt.voterIds))
                    })
                }
            })
        }
        return root.toString()
    }

    fun decode(raw: String): PollData? = runCatching {
        val clean = raw.removePrefix(MESH_POLL_PREFIX)
        val root = JSONObject(clean)
        val q = root.getString("q")
        val arr = root.getJSONArray("o")
        val opts = buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val vArr = o.optJSONArray("v") ?: JSONArray()
                val voters = buildList {
                    for (j in 0 until vArr.length()) {
                        val v = vArr.optString(j)
                        if (v.isNotBlank()) add(v)
                    }
                }
                add(PollOptionData(text = o.getString("t"), voterIds = voters))
            }
        }
        if (opts.isEmpty()) return null
        PollData(question = q, options = opts)
    }.getOrNull()

    fun applyVote(raw: String, optionIndex: Int, voterId: String): String {
        val decoded = decode(raw) ?: return raw
        if (optionIndex !in decoded.options.indices || voterId.isBlank()) return raw
        val updatedOptions = decoded.options.mapIndexed { idx, opt ->
            val cleanVoters = opt.voterIds.filter { it != voterId }
            if (idx == optionIndex && voterId !in opt.voterIds) {
                opt.copy(voterIds = cleanVoters + voterId)
            } else {
                opt.copy(voterIds = cleanVoters)
            }
        }
        return encode(decoded.copy(options = updatedOptions))
    }
}

object MessageWireCodec {
    const val MEDIA_KIND_IMAGE = 1
    const val MEDIA_KIND_VOICE = 2
    const val MEDIA_KIND_FILE = 3
    const val MEDIA_KIND_VIDEO = 4
    const val VIEW_ONCE_CAPTION_PREFIX = "__VIEW_ONCE__|"
    const val DIRECT_CONTENT_TEXT = 0
    const val DIRECT_CONTENT_POLL = 1
    const val DIRECT_CONTENT_GAME = 2
    const val DIRECT_CONTENT_GAME_MOVE = 3
    const val DIRECT_CONTENT_VIEW_ONCE_OPENED = 4
    const val DIRECT_CONTENT_LOCATION = 5
    const val DIRECT_CONTENT_LOCATION_UPDATE = 6
    const val CALL_SIGNAL_REQUEST = 1
    const val CALL_SIGNAL_ACCEPT = 2
    const val CALL_SIGNAL_REJECT = 3
    const val CALL_SIGNAL_END = 4

    fun encodeTextMessage(msg: WireTextMessage): ByteArray {
        val idBytes = msg.messageId.toByteArray(Charsets.UTF_8)
        val contentBytes = msg.content.toByteArray(Charsets.UTF_8)
        val replyIdBytes = (msg.replyToMessageId ?: "").toByteArray(Charsets.UTF_8)
        val replyPreviewBytes = (msg.replyPreview ?: "").toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(
            4 + idBytes.size + 8 + 8 + 4 + contentBytes.size + 4 + replyIdBytes.size + 4 + replyPreviewBytes.size + 8,
        )
            .putInt(idBytes.size).put(idBytes)
            .putLong(msg.timestamp)
            .putLong(msg.sequenceNumber)
            .putInt(contentBytes.size).put(contentBytes)
            .putInt(replyIdBytes.size).put(replyIdBytes)
            .putInt(replyPreviewBytes.size).put(replyPreviewBytes)
            .putLong(msg.expiresInSeconds)
            .array()
    }

    fun decodeTextMessage(bytes: ByteArray): WireTextMessage? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        val idLen = bb.int
        require(idLen in 1..128)
        val idBytes = ByteArray(idLen).also { bb.get(it) }
        val ts = bb.long
        val seq = bb.long
        val contentLen = bb.int
        require(contentLen in 0..14_000)
        val contentBytes = ByteArray(contentLen).also { bb.get(it) }
        var replyToId: String? = null
        var replyPreview: String? = null
        var expiresSec = 0L
        if (bb.remaining() >= 4) {
            val rIdLen = bb.int
            if (rIdLen in 1..128 && bb.remaining() >= rIdLen) {
                replyToId = ByteArray(rIdLen).also { bb.get(it) }.toString(Charsets.UTF_8)
            } else if (rIdLen in 0..128 && bb.remaining() >= rIdLen) {
                bb.position(bb.position() + rIdLen)
            }
            if (bb.remaining() >= 4) {
                val rPrevLen = bb.int
                if (rPrevLen in 1..512 && bb.remaining() >= rPrevLen) {
                    replyPreview = ByteArray(rPrevLen).also { bb.get(it) }.toString(Charsets.UTF_8)
                } else if (rPrevLen == 0) {
                    replyPreview = null
                }
            }
            if (bb.remaining() >= 8) {
                expiresSec = bb.long.coerceAtLeast(0L)
            }
        }
        WireTextMessage(
            messageId = String(idBytes, Charsets.UTF_8),
            timestamp = ts,
            sequenceNumber = seq,
            content = String(contentBytes, Charsets.UTF_8),
            replyToMessageId = replyToId,
            replyPreview = replyPreview,
            expiresInSeconds = expiresSec,
        )
    }.getOrNull()

    fun encodeImageChunk(chunk: WireImageChunk): ByteArray {
        val idBytes = chunk.messageId.toByteArray(Charsets.UTF_8)
        val captionBytes = chunk.caption.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(
            4 + idBytes.size + 8 + 8 + 4 + 4 + 4 + 4 + captionBytes.size + 4 + chunk.data.size,
        )
            .putInt(idBytes.size).put(idBytes)
            .putLong(chunk.timestamp)
            .putLong(chunk.sequenceNumber)
            .putInt(chunk.chunkIndex)
            .putInt(chunk.totalChunks)
            .putInt(chunk.totalBytes)
            .putInt(captionBytes.size).put(captionBytes)
            .putInt(chunk.data.size).put(chunk.data)
            .array()
    }

    fun decodeImageChunk(bytes: ByteArray): WireImageChunk? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        val idLen = bb.int
        require(idLen in 1..128)
        val idBytes = ByteArray(idLen).also { bb.get(it) }
        val ts = bb.long
        val seq = bb.long
        val chunkIndex = bb.int
        val totalChunks = bb.int
        val totalBytes = bb.int
        require(chunkIndex in 0 until totalChunks)
        require(totalChunks in 1..20_000)
        require(totalBytes in 1..Constants.MAX_CHAT_IMAGE_BYTES)
        val captionLen = bb.int
        require(captionLen in 0..1024)
        val captionBytes = ByteArray(captionLen).also { bb.get(it) }
        val dataLen = bb.int
        require(dataLen in 1..56_000)
        val dataBytes = ByteArray(dataLen).also { bb.get(it) }
        WireImageChunk(
            messageId = String(idBytes, Charsets.UTF_8),
            timestamp = ts,
            sequenceNumber = seq,
            chunkIndex = chunkIndex,
            totalChunks = totalChunks,
            totalBytes = totalBytes,
            caption = String(captionBytes, Charsets.UTF_8),
            data = dataBytes,
        )
    }.getOrNull()

    fun encodeVoiceNoteChunk(chunk: WireVoiceNoteChunk): ByteArray {
        val idBytes = chunk.messageId.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(4 + idBytes.size + 8 + 8 + 4 + 4 + 4 + 8 + 4 + chunk.data.size)
            .putInt(idBytes.size).put(idBytes)
            .putLong(chunk.timestamp)
            .putLong(chunk.sequenceNumber)
            .putInt(chunk.chunkIndex)
            .putInt(chunk.totalChunks)
            .putInt(chunk.totalBytes)
            .putLong(chunk.durationMs)
            .putInt(chunk.data.size).put(chunk.data)
            .array()
    }

    fun decodeVoiceNoteChunk(bytes: ByteArray): WireVoiceNoteChunk? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        val idLen = bb.int
        require(idLen in 1..128)
        val idBytes = ByteArray(idLen).also { bb.get(it) }
        val ts = bb.long
        val seq = bb.long
        val chunkIndex = bb.int
        val totalChunks = bb.int
        val totalBytes = bb.int
        require(chunkIndex in 0 until totalChunks)
        require(totalChunks in 1..4_000)
        require(totalBytes in 1..Constants.MAX_VOICE_NOTE_BYTES)
        val durationMs = bb.long
        val dataLen = bb.int
        require(dataLen in 1..56_000)
        val dataBytes = ByteArray(dataLen).also { bb.get(it) }
        WireVoiceNoteChunk(
            messageId = String(idBytes, Charsets.UTF_8),
            timestamp = ts,
            sequenceNumber = seq,
            chunkIndex = chunkIndex,
            totalChunks = totalChunks,
            totalBytes = totalBytes,
            durationMs = durationMs,
            data = dataBytes,
        )
    }.getOrNull()

    fun encodeFileChunk(chunk: WireFileChunk): ByteArray {
        val idBytes = chunk.messageId.toByteArray(Charsets.UTF_8)
        val nameBytes = chunk.fileName.toByteArray(Charsets.UTF_8)
        val mimeBytes = chunk.mimeType.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(
            4 + idBytes.size + 8 + 8 + 4 + 4 + 4 + 4 + nameBytes.size + 4 + mimeBytes.size + 4 + chunk.data.size,
        )
            .putInt(idBytes.size).put(idBytes)
            .putLong(chunk.timestamp)
            .putLong(chunk.sequenceNumber)
            .putInt(chunk.chunkIndex)
            .putInt(chunk.totalChunks)
            .putInt(chunk.totalBytes)
            .putInt(nameBytes.size).put(nameBytes)
            .putInt(mimeBytes.size).put(mimeBytes)
            .putInt(chunk.data.size).put(chunk.data)
            .array()
    }

    fun decodeFileChunk(bytes: ByteArray): WireFileChunk? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        val idLen = bb.int
        require(idLen in 1..128)
        val idBytes = ByteArray(idLen).also { bb.get(it) }
        val ts = bb.long
        val seq = bb.long
        val chunkIndex = bb.int
        val totalChunks = bb.int
        val totalBytes = bb.int
        require(chunkIndex in 0 until totalChunks)
        require(totalChunks in 1..150_000)
        require(totalBytes in 1..Constants.MAX_CHAT_FILE_BYTES)
        val nameLen = bb.int
        require(nameLen in 0..512)
        val nameBytes = ByteArray(nameLen).also { bb.get(it) }
        val mimeLen = bb.int
        require(mimeLen in 0..256)
        val mimeBytes = ByteArray(mimeLen).also { bb.get(it) }
        val dataLen = bb.int
        require(dataLen in 1..56_000)
        val dataBytes = ByteArray(dataLen).also { bb.get(it) }
        WireFileChunk(
            messageId = String(idBytes, Charsets.UTF_8),
            timestamp = ts,
            sequenceNumber = seq,
            chunkIndex = chunkIndex,
            totalChunks = totalChunks,
            totalBytes = totalBytes,
            fileName = String(nameBytes, Charsets.UTF_8),
            mimeType = String(mimeBytes, Charsets.UTF_8),
            data = dataBytes,
        )
    }.getOrNull()

    fun encodeReaction(r: WireReaction): ByteArray {
        val idBytes = r.messageId.toByteArray(Charsets.UTF_8)
        val reactBytes = (r.reaction ?: "").toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(4 + idBytes.size + 4 + reactBytes.size)
            .putInt(idBytes.size).put(idBytes)
            .putInt(reactBytes.size).put(reactBytes)
            .array()
    }

    fun decodeReaction(bytes: ByteArray): WireReaction? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        val idLen = bb.int
        require(idLen in 1..128)
        val id = ByteArray(idLen).also { bb.get(it) }.toString(Charsets.UTF_8)
        val rLen = bb.int
        require(rLen in 0..32)
        val react = if (rLen > 0) ByteArray(rLen).also { bb.get(it) }.toString(Charsets.UTF_8) else null
        WireReaction(id, react)
    }.getOrNull()

    fun encodeGroupMeshMessage(msg: WireGroupMeshMessage): ByteArray {
        val idB = msg.messageId.toByteArray(Charsets.UTF_8)
        val roomIdB = msg.roomId.toByteArray(Charsets.UTF_8)
        val roomNameB = msg.roomName.toByteArray(Charsets.UTF_8)
        val originIdB = msg.originSenderId.toByteArray(Charsets.UTF_8)
        val originNameB = msg.originSenderName.toByteArray(Charsets.UTF_8)
        val contentB = msg.content.toByteArray(Charsets.UTF_8)
        val replyIdB = (msg.replyToMessageId ?: "").toByteArray(Charsets.UTF_8)
        val replyPrevB = (msg.replyPreview ?: "").toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(
            4 + idB.size +
                4 + roomIdB.size +
                4 + roomNameB.size +
                4 + originIdB.size +
                4 + originNameB.size +
                8 + 8 +
                4 + contentB.size +
                4 + 4 +
                4 + replyIdB.size +
                4 + replyPrevB.size +
                8,
        )
            .putInt(idB.size).put(idB)
            .putInt(roomIdB.size).put(roomIdB)
            .putInt(roomNameB.size).put(roomNameB)
            .putInt(originIdB.size).put(originIdB)
            .putInt(originNameB.size).put(originNameB)
            .putLong(msg.timestamp)
            .putLong(msg.sequenceNumber)
            .putInt(contentB.size).put(contentB)
            .putInt(msg.ttl)
            .putInt(msg.hopCount)
            .putInt(replyIdB.size).put(replyIdB)
            .putInt(replyPrevB.size).put(replyPrevB)
            .putLong(msg.expiresInSeconds)
            .array()
    }

    fun decodeGroupMeshMessage(bytes: ByteArray): WireGroupMeshMessage? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        fun readStr(maxLen: Int): String {
            val len = bb.int
            require(len in 0..maxLen)
            return if (len == 0) "" else ByteArray(len).also { bb.get(it) }.toString(Charsets.UTF_8)
        }
        val msgId = readStr(128).also { require(it.isNotEmpty()) }
        val roomId = readStr(128).also { require(it.isNotEmpty()) }
        val roomName = readStr(256).ifBlank { "Group Room" }
        val originId = readStr(128).also { require(it.isNotEmpty()) }
        val originName = readStr(128).ifBlank { "NEAR TALK User" }
        val ts = bb.long
        val seq = bb.long
        val content = readStr(12_000)
        val ttl = bb.int
        val hopCount = bb.int
        val replyId = readStr(128).takeIf { it.isNotBlank() }
        val replyPrev = readStr(512).takeIf { it.isNotBlank() }
        val expiresSec = if (bb.remaining() >= 8) bb.long.coerceAtLeast(0L) else 0L
        WireGroupMeshMessage(
            messageId = msgId,
            roomId = roomId,
            roomName = roomName,
            originSenderId = originId,
            originSenderName = originName,
            timestamp = ts,
            sequenceNumber = seq,
            content = content,
            ttl = ttl,
            hopCount = hopCount,
            replyToMessageId = replyId,
            replyPreview = replyPrev,
            expiresInSeconds = expiresSec,
        )
    }.getOrNull()

    fun encodeMeshMediaChunk(chunk: WireMeshMediaChunk): ByteArray {
        val idB = chunk.messageId.toByteArray(Charsets.UTF_8)
        val roomIdB = chunk.roomId.toByteArray(Charsets.UTF_8)
        val roomNameB = chunk.roomName.toByteArray(Charsets.UTF_8)
        val originIdB = chunk.originSenderId.toByteArray(Charsets.UTF_8)
        val originNameB = chunk.originSenderName.toByteArray(Charsets.UTF_8)
        val fileNameB = chunk.fileName.toByteArray(Charsets.UTF_8)
        val mimeB = chunk.mimeType.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(
            4 + idB.size +
                4 + roomIdB.size +
                4 + roomNameB.size +
                4 + originIdB.size +
                4 + originNameB.size +
                4 + 8 + 8 +
                4 + 4 + 4 + 8 +
                4 + fileNameB.size +
                4 + mimeB.size +
                4 + 4 + 8 +
                4 + chunk.data.size,
        )
            .putInt(idB.size).put(idB)
            .putInt(roomIdB.size).put(roomIdB)
            .putInt(roomNameB.size).put(roomNameB)
            .putInt(originIdB.size).put(originIdB)
            .putInt(originNameB.size).put(originNameB)
            .putInt(chunk.mediaKind)
            .putLong(chunk.timestamp)
            .putLong(chunk.sequenceNumber)
            .putInt(chunk.chunkIndex)
            .putInt(chunk.totalChunks)
            .putInt(chunk.totalBytes)
            .putLong(chunk.durationMs)
            .putInt(fileNameB.size).put(fileNameB)
            .putInt(mimeB.size).put(mimeB)
            .putInt(chunk.ttl)
            .putInt(chunk.hopCount)
            .putLong(chunk.expiresInSeconds)
            .putInt(chunk.data.size).put(chunk.data)
            .array()
    }

    fun decodeMeshMediaChunk(bytes: ByteArray): WireMeshMediaChunk? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        fun readStr(maxLen: Int): String {
            val len = bb.int
            require(len in 0..maxLen)
            return if (len == 0) "" else ByteArray(len).also { bb.get(it) }.toString(Charsets.UTF_8)
        }
        val msgId = readStr(128).also { require(it.isNotEmpty()) }
        val roomId = readStr(128).also { require(it.isNotEmpty()) }
        val roomName = readStr(256).ifBlank { "Group Room" }
        val originId = readStr(128).also { require(it.isNotEmpty()) }
        val originName = readStr(128).ifBlank { "NEAR TALK User" }
        val mediaKind = bb.int
        require(mediaKind in MEDIA_KIND_IMAGE..MEDIA_KIND_VIDEO)
        val ts = bb.long
        val seq = bb.long
        val chunkIndex = bb.int
        val totalChunks = bb.int
        val totalBytes = bb.int
        require(chunkIndex in 0 until totalChunks)
        require(totalChunks in 1..150_000)
        require(totalBytes in 1..Constants.MAX_CHAT_FILE_BYTES)
        val durationMs = bb.long
        val fileName = readStr(512)
        val mimeType = readStr(256)
        val ttl = bb.int
        val hopCount = bb.int
        val expiresSec = bb.long.coerceAtLeast(0L)
        val dataLen = bb.int
        require(dataLen in 1..56_000)
        val data = ByteArray(dataLen).also { bb.get(it) }
        WireMeshMediaChunk(
            messageId = msgId,
            roomId = roomId,
            roomName = roomName,
            originSenderId = originId,
            originSenderName = originName,
            mediaKind = mediaKind,
            timestamp = ts,
            sequenceNumber = seq,
            chunkIndex = chunkIndex,
            totalChunks = totalChunks,
            totalBytes = totalBytes,
            durationMs = durationMs,
            fileName = fileName,
            mimeType = mimeType,
            ttl = ttl,
            hopCount = hopCount,
            expiresInSeconds = expiresSec,
            data = data,
        )
    }.getOrNull()

    fun encodeSosAlert(alert: WireSosAlert): ByteArray {
        val idB = alert.alertId.toByteArray(Charsets.UTF_8)
        val senderIdB = alert.originSenderId.toByteArray(Charsets.UTF_8)
        val senderNameB = alert.originSenderName.toByteArray(Charsets.UTF_8)
        val noteB = alert.note.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(4 + idB.size + 4 + senderIdB.size + 4 + senderNameB.size + 4 + noteB.size + 8 + 4)
            .putInt(idB.size).put(idB)
            .putInt(senderIdB.size).put(senderIdB)
            .putInt(senderNameB.size).put(senderNameB)
            .putInt(noteB.size).put(noteB)
            .putLong(alert.timestamp)
            .putInt(alert.ttl)
            .array()
    }

    fun decodeSosAlert(bytes: ByteArray): WireSosAlert? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        fun readStr(maxLen: Int): String {
            val len = bb.int
            require(len in 0..maxLen)
            return if (len == 0) "" else ByteArray(len).also { bb.get(it) }.toString(Charsets.UTF_8)
        }
        val alertId = readStr(128).also { require(it.isNotEmpty()) }
        val senderId = readStr(128).also { require(it.isNotEmpty()) }
        val senderName = readStr(128).ifBlank { "Nearby Contact" }
        val note = readStr(512)
        val ts = bb.long
        val ttl = bb.int
        WireSosAlert(alertId, senderId, senderName, note, ts, ttl)
    }.getOrNull()

    fun encodeAck(messageId: String): ByteArray = messageId.toByteArray(Charsets.UTF_8)

    fun decodeAck(bytes: ByteArray): String? =
        runCatching { String(bytes, Charsets.UTF_8).takeIf { it.isNotBlank() } }.getOrNull()

    fun encodeReadReceipt(messageIds: List<String>): ByteArray =
        messageIds.joinToString("\n").toByteArray(Charsets.UTF_8)

    fun decodeReadReceipt(bytes: ByteArray): List<String> =
        String(bytes, Charsets.UTF_8).split('\n').filter { it.isNotBlank() }

    fun encodeMessageEdit(edit: WireMessageEdit): ByteArray {
        val idB = edit.messageId.toByteArray(Charsets.UTF_8)
        val textB = edit.newContent.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(4 + idB.size + 4 + textB.size)
            .putInt(idB.size).put(idB)
            .putInt(textB.size).put(textB)
            .array()
    }

    fun decodeMessageEdit(bytes: ByteArray): WireMessageEdit? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        val idLen = bb.int
        require(idLen in 1..128)
        val id = ByteArray(idLen).also { bb.get(it) }.toString(Charsets.UTF_8)
        val textLen = bb.int
        require(textLen in 1..14_000)
        val text = ByteArray(textLen).also { bb.get(it) }.toString(Charsets.UTF_8)
        WireMessageEdit(id, text)
    }.getOrNull()

    fun encodeTransferCancel(cancel: WireTransferCancel): ByteArray =
        cancel.messageId.toByteArray(Charsets.UTF_8)

    fun decodeTransferCancel(bytes: ByteArray): WireTransferCancel? = runCatching {
        val id = String(bytes, Charsets.UTF_8).trim()
        require(id.isNotEmpty() && id.length <= 128)
        WireTransferCancel(id)
    }.getOrNull()

    fun encodePollVote(vote: WirePollVote): ByteArray {
        val idB = vote.messageId.toByteArray(Charsets.UTF_8)
        val voterIdB = vote.voterId.toByteArray(Charsets.UTF_8)
        val voterNameB = vote.voterName.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(4 + idB.size + 4 + 4 + voterIdB.size + 4 + voterNameB.size)
            .putInt(idB.size).put(idB)
            .putInt(vote.optionIndex)
            .putInt(voterIdB.size).put(voterIdB)
            .putInt(voterNameB.size).put(voterNameB)
            .array()
    }

    fun decodePollVote(bytes: ByteArray): WirePollVote? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        fun readStr(max: Int): String {
            val len = bb.int
            require(len in 0..max)
            return if (len == 0) "" else ByteArray(len).also { bb.get(it) }.toString(Charsets.UTF_8)
        }
        val msgId = readStr(128).also { require(it.isNotEmpty()) }
        val idx = bb.int
        require(idx in 0..32)
        val voterId = readStr(128).also { require(it.isNotEmpty()) }
        val voterName = readStr(128)
        WirePollVote(msgId, idx, voterId, voterName)
    }.getOrNull()

    fun encodeUserStatus(status: WireUserStatus): ByteArray {
        val idB = status.statusId.toByteArray(Charsets.UTF_8)
        val sIdB = status.senderId.toByteArray(Charsets.UTF_8)
        val sNameB = status.senderName.toByteArray(Charsets.UTF_8)
        val textB = status.text.toByteArray(Charsets.UTF_8)
        val imgLen = status.imageBytes?.size ?: 0
        return ByteBuffer.allocate(
            4 + idB.size + 4 + sIdB.size + 4 + sNameB.size + 4 + textB.size + 4 + 8 + 8 + 4 + imgLen,
        )
            .putInt(idB.size).put(idB)
            .putInt(sIdB.size).put(sIdB)
            .putInt(sNameB.size).put(sNameB)
            .putInt(textB.size).put(textB)
            .putInt(status.bgColorArgb)
            .putLong(status.createdAt)
            .putLong(status.expiresAt)
            .putInt(imgLen)
            .apply { if (status.imageBytes != null && imgLen > 0) put(status.imageBytes) }
            .array()
    }

    fun decodeUserStatus(bytes: ByteArray): WireUserStatus? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        fun readStr(max: Int): String {
            val len = bb.int
            require(len in 0..max)
            return if (len == 0) "" else ByteArray(len).also { bb.get(it) }.toString(Charsets.UTF_8)
        }
        val id = readStr(128).also { require(it.isNotEmpty()) }
        val sId = readStr(128).also { require(it.isNotEmpty()) }
        val sName = readStr(128).ifBlank { "Friend" }
        val text = readStr(1024)
        val bg = bb.int
        val created = bb.long
        val expires = bb.long
        val imgLen = bb.int
        require(imgLen in 0..700_000)
        val imgBytes = if (imgLen > 0) ByteArray(imgLen).also { bb.get(it) } else null
        WireUserStatus(id, sId, sName, text, bg, created, expires, imgBytes)
    }.getOrNull()

    fun encodeMeshDirectory(entries: List<MeshDirectoryEntry>): ByteArray {
        val arr = JSONArray()
        entries.take(32).forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.deviceId)
                put("n", e.displayName)
                put("pk", e.identityPubB64)
                put("h", e.hopCount)
            })
        }
        return arr.toString().toByteArray(Charsets.UTF_8)
    }

    fun decodeMeshDirectory(bytes: ByteArray): List<MeshDirectoryEntry> = runCatching {
        val arr = JSONArray(String(bytes, Charsets.UTF_8))
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val id = obj.optString("id", "")
                if (id.isNotBlank()) {
                    add(
                        MeshDirectoryEntry(
                            deviceId = id,
                            displayName = obj.optString("n", "NEAR TALK User"),
                            identityPubB64 = obj.optString("pk", ""),
                            hopCount = obj.optInt("h", 1).coerceIn(1, 6),
                        ),
                    )
                }
            }
        }
    }.getOrDefault(emptyList())

    fun encodeDirectMeshEnvelope(env: WireDirectMeshEnvelope): ByteArray {
        val idB = env.messageId.toByteArray(Charsets.UTF_8)
        val tgtB = env.targetPeerId.toByteArray(Charsets.UTF_8)
        val origIdB = env.originSenderId.toByteArray(Charsets.UTF_8)
        val origNameB = env.originSenderName.toByteArray(Charsets.UTF_8)
        val origPkB = env.originIdentityPubB64.toByteArray(Charsets.UTF_8)
        val flags = (if (env.isEncryptedE2E) 1 else 0) or (if (env.isViewOnce) 2 else 0)
        return ByteBuffer.allocate(
            4 + idB.size +
                4 + tgtB.size +
                4 + origIdB.size +
                4 + origNameB.size +
                4 + origPkB.size +
                8 + 8 + 4 + 4 + 4 + 4 + 8 +
                4 + env.payloadBytes.size,
        )
            .putInt(idB.size).put(idB)
            .putInt(tgtB.size).put(tgtB)
            .putInt(origIdB.size).put(origIdB)
            .putInt(origNameB.size).put(origNameB)
            .putInt(origPkB.size).put(origPkB)
            .putLong(env.timestamp)
            .putLong(env.sequenceNumber)
            .putInt(env.contentTypeCode)
            .putInt(env.ttl)
            .putInt(env.hopCount)
            .putInt(flags)
            .putLong(env.expiresInSeconds)
            .putInt(env.payloadBytes.size).put(env.payloadBytes)
            .array()
    }

    fun decodeDirectMeshEnvelope(bytes: ByteArray): WireDirectMeshEnvelope? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        fun readStr(max: Int): String {
            val len = bb.int
            require(len in 0..max)
            return if (len == 0) "" else ByteArray(len).also { bb.get(it) }.toString(Charsets.UTF_8)
        }
        val id = readStr(128).also { require(it.isNotEmpty()) }
        val tgt = readStr(128).also { require(it.isNotEmpty()) }
        val origId = readStr(128).also { require(it.isNotEmpty()) }
        val origName = readStr(128).ifBlank { "NEAR TALK User" }
        val origPk = readStr(512)
        val ts = bb.long
        val seq = bb.long
        val contentCode = bb.int
        val ttl = bb.int
        val hopCount = bb.int
        val flags = bb.int
        val expiresSec = bb.long.coerceAtLeast(0L)
        val payLen = bb.int
        require(payLen in 1..16_384)
        val payload = ByteArray(payLen).also { bb.get(it) }
        WireDirectMeshEnvelope(
            messageId = id,
            targetPeerId = tgt,
            originSenderId = origId,
            originSenderName = origName,
            originIdentityPubB64 = origPk,
            timestamp = ts,
            sequenceNumber = seq,
            contentTypeCode = contentCode,
            ttl = ttl,
            hopCount = hopCount,
            isEncryptedE2E = (flags and 1) != 0,
            payloadBytes = payload,
            expiresInSeconds = expiresSec,
            isViewOnce = (flags and 2) != 0,
        )
    }.getOrNull()

    fun encodeDirectMeshAck(ack: WireDirectMeshAck): ByteArray {
        val idB = ack.messageId.toByteArray(Charsets.UTF_8)
        val origB = ack.originSenderId.toByteArray(Charsets.UTF_8)
        val recB = ack.recipientId.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(4 + idB.size + 4 + origB.size + 4 + recB.size + 4 + 4)
            .putInt(idB.size).put(idB)
            .putInt(origB.size).put(origB)
            .putInt(recB.size).put(recB)
            .putInt(ack.hopsTaken)
            .putInt(ack.ttl)
            .array()
    }

    fun decodeDirectMeshAck(bytes: ByteArray): WireDirectMeshAck? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        fun readStr(max: Int): String {
            val len = bb.int
            require(len in 0..max)
            return if (len == 0) "" else ByteArray(len).also { bb.get(it) }.toString(Charsets.UTF_8)
        }
        val id = readStr(128).also { require(it.isNotEmpty()) }
        val orig = readStr(128).also { require(it.isNotEmpty()) }
        val rec = readStr(128).also { require(it.isNotEmpty()) }
        val hops = bb.int
        val ttl = bb.int
        WireDirectMeshAck(id, orig, rec, hops, ttl)
    }.getOrNull()

    fun encodeMeshCallSignal(sig: WireMeshCallSignal): ByteArray {
        val callB = sig.callId.toByteArray(Charsets.UTF_8)
        val origIdB = sig.originSenderId.toByteArray(Charsets.UTF_8)
        val origNameB = sig.originSenderName.toByteArray(Charsets.UTF_8)
        val tgtB = sig.targetPeerId.toByteArray(Charsets.UTF_8)
        val reasonB = sig.reason.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(
            4 + callB.size + 4 + 4 + origIdB.size + 4 + origNameB.size + 4 + tgtB.size + 4 + 4 + 4 + 4 + reasonB.size,
        )
            .putInt(callB.size).put(callB)
            .putInt(sig.signalType)
            .putInt(origIdB.size).put(origIdB)
            .putInt(origNameB.size).put(origNameB)
            .putInt(tgtB.size).put(tgtB)
            .putInt(if (sig.isVideo) 1 else 0)
            .putInt(sig.ttl)
            .putInt(sig.hopCount)
            .putInt(reasonB.size).put(reasonB)
            .array()
    }

    fun decodeMeshCallSignal(bytes: ByteArray): WireMeshCallSignal? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        fun readStr(max: Int): String {
            val len = bb.int
            require(len in 0..max)
            return if (len == 0) "" else ByteArray(len).also { bb.get(it) }.toString(Charsets.UTF_8)
        }
        val callId = readStr(128).also { require(it.isNotEmpty()) }
        val sigType = bb.int
        require(sigType in CALL_SIGNAL_REQUEST..CALL_SIGNAL_END)
        val origId = readStr(128).also { require(it.isNotEmpty()) }
        val origName = readStr(128).ifBlank { "NEAR TALK Contact" }
        val tgt = readStr(128).also { require(it.isNotEmpty()) }
        val isVideo = bb.int == 1
        val ttl = bb.int
        val hop = bb.int
        val reason = readStr(256)
        WireMeshCallSignal(callId, sigType, origId, origName, tgt, isVideo, ttl, hop, reason)
    }.getOrNull()

    fun encodeMeshMediaFrame(frame: WireMeshMediaFrame): ByteArray {
        val callB = frame.callId.toByteArray(Charsets.UTF_8)
        val origB = frame.originSenderId.toByteArray(Charsets.UTF_8)
        val tgtB = frame.targetPeerId.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(4 + callB.size + 4 + origB.size + 4 + tgtB.size + 4 + 4 + 4 + frame.frameBytes.size)
            .putInt(callB.size).put(callB)
            .putInt(origB.size).put(origB)
            .putInt(tgtB.size).put(tgtB)
            .putInt(frame.ttl)
            .putInt(frame.hopCount)
            .putInt(frame.frameBytes.size).put(frame.frameBytes)
            .array()
    }

    fun decodeMeshMediaFrame(bytes: ByteArray): WireMeshMediaFrame? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        fun readStr(max: Int): String {
            val len = bb.int
            require(len in 0..max)
            return if (len == 0) "" else ByteArray(len).also { bb.get(it) }.toString(Charsets.UTF_8)
        }
        val callId = readStr(128).also { require(it.isNotEmpty()) }
        val orig = readStr(128).also { require(it.isNotEmpty()) }
        val tgt = readStr(128).also { require(it.isNotEmpty()) }
        val ttl = bb.int
        val hop = bb.int
        val len = bb.int
        require(len in 1..Constants.MAX_PACKET_PAYLOAD_BYTES)
        val payload = ByteArray(len).also { bb.get(it) }
        WireMeshMediaFrame(callId, orig, tgt, ttl, hop, payload)
    }.getOrNull()

    fun encodeViewOnceOpened(v: WireViewOnceOpened): ByteArray =
        v.messageId.toByteArray(Charsets.UTF_8)

    fun decodeViewOnceOpened(bytes: ByteArray): WireViewOnceOpened? = runCatching {
        val id = String(bytes, Charsets.UTF_8).trim()
        require(id.isNotEmpty() && id.length <= 128)
        WireViewOnceOpened(id)
    }.getOrNull()

    fun encodeGameMove(move: WireGameMove): ByteArray {
        val idB = move.messageId.toByteArray(Charsets.UTF_8)
        val jsonB = move.updatedBoardJson.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(4 + idB.size + 4 + jsonB.size)
            .putInt(idB.size).put(idB)
            .putInt(jsonB.size).put(jsonB)
            .array()
    }

    fun decodeGameMove(bytes: ByteArray): WireGameMove? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        val idLen = bb.int
        require(idLen in 1..128)
        val id = ByteArray(idLen).also { bb.get(it) }.toString(Charsets.UTF_8)
        val jsonLen = bb.int
        require(jsonLen in 1..4096)
        val json = ByteArray(jsonLen).also { bb.get(it) }.toString(Charsets.UTF_8)
        WireGameMove(id, json)
    }.getOrNull()

    fun encodeLocationUpdate(update: WireLocationUpdate): ByteArray {
        val idB = update.messageId.toByteArray(Charsets.UTF_8)
        val jsonB = update.updatedLocationJson.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(4 + idB.size + 4 + jsonB.size)
            .putInt(idB.size).put(idB)
            .putInt(jsonB.size).put(jsonB)
            .array()
    }

    fun decodeLocationUpdate(bytes: ByteArray): WireLocationUpdate? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        val idLen = bb.int
        require(idLen in 1..128)
        val id = ByteArray(idLen).also { bb.get(it) }.toString(Charsets.UTF_8)
        val jsonLen = bb.int
        require(jsonLen in 1..4096)
        val json = ByteArray(jsonLen).also { bb.get(it) }.toString(Charsets.UTF_8)
        WireLocationUpdate(id, json)
    }.getOrNull()
}
