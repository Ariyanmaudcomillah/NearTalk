package com.example.audio

import com.example.util.Constants
import java.util.TreeMap

/**
 * Sequence-ordered adaptive jitter buffer for 20 ms Opus voice frames.
 * Pre-buffers [targetFrames] before playout begins, drops overly stale packets,
 * and signals missing sequence numbers for Opus PLC.
 */
class JitterBuffer(
    private val targetFrames: Int = Constants.JITTER_BUFFER_TARGET_FRAMES,
    private val maxFrames: Int = Constants.JITTER_BUFFER_MAX_FRAMES,
) {
    sealed class PopResult {
        data class Frame(val packet: AudioPacket) : PopResult()
        data object PacketLoss : PopResult()
        data object Buffering : PopResult()
    }

    private val queue = TreeMap<Int, AudioPacket>()
    private var nextExpectedSeq: Int? = null
    private var isBuffering: Boolean = true
    private var consecutiveLossCount: Int = 0

    @Synchronized
    fun push(packet: AudioPacket) {
        val expected = nextExpectedSeq
        if (expected != null) {
            val behind = expected - packet.sequence
            val ahead = packet.sequence - expected
            if (behind > 4 || ahead > maxFrames * 4) {
                // Remote sender restarted its stream or jumped sequence epoch
                queue.clear()
                nextExpectedSeq = null
                isBuffering = true
                consecutiveLossCount = 0
            } else if (packet.sequence < expected) {
                // Too late; already played or concealed
                return
            }
        }
        queue[packet.sequence] = packet
        while (queue.size > maxFrames) {
            val oldestKey = queue.firstKey()
            queue.remove(oldestKey)
            if (nextExpectedSeq != null && oldestKey >= nextExpectedSeq!!) {
                nextExpectedSeq = oldestKey + 1
            }
        }
    }

    @Synchronized
    fun pop(): PopResult {
        if (isBuffering) {
            if (queue.size < targetFrames) {
                return PopResult.Buffering
            }
            isBuffering = false
            val firstAvailable = queue.firstKey()
            nextExpectedSeq = nextExpectedSeq?.let { maxOf(it, firstAvailable) } ?: firstAvailable
        }

        val expected = nextExpectedSeq ?: return PopResult.Buffering
        val exact = queue.remove(expected)
        if (exact != null) {
            nextExpectedSeq = expected + 1
            consecutiveLossCount = 0
            return PopResult.Frame(exact)
        }

        // Later sequence frames already arrived -> missing sequence was genuinely dropped on link
        if (queue.isNotEmpty()) {
            nextExpectedSeq = expected + 1
            consecutiveLossCount++
            return PopResult.PacketLoss
        }

        // Queue is empty (Bluetooth radio burst gap): conceal briefly WITHOUT advancing nextExpectedSeq
        // so delayed frames arriving in the next burst are still played cleanly instead of dropped.
        consecutiveLossCount++
        if (consecutiveLossCount > 2) {
            isBuffering = true
            consecutiveLossCount = 0
            return PopResult.Buffering
        }
        return PopResult.PacketLoss
    }

    @Synchronized
    fun clear() {
        queue.clear()
        nextExpectedSeq = null
        isBuffering = true
        consecutiveLossCount = 0
    }

    @Synchronized
    fun bufferedCount(): Int = queue.size
}
