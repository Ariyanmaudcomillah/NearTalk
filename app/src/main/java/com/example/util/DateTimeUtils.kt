package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object DateTimeUtils {
    private val timeFormat get() = SimpleDateFormat("h:mm a", Locale.getDefault())
    private val dateShortFormat get() = SimpleDateFormat("MMM d", Locale.getDefault())
    private val fullDateTimeFormat get() = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())

    fun formatMessageTime(timestampMs: Long): String {
        if (timestampMs <= 0L) return ""
        return timeFormat.format(Date(timestampMs))
    }

    fun formatConversationTime(timestampMs: Long): String {
        if (timestampMs <= 0L) return ""
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply { timeInMillis = timestampMs }
        val sameDay = now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
        if (sameDay) {
            return timeFormat.format(Date(timestampMs))
        }
        now.add(Calendar.DAY_OF_YEAR, -1)
        val yesterday = now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
        return if (yesterday) {
            "Yesterday"
        } else {
            dateShortFormat.format(Date(timestampMs))
        }
    }

    fun formatFullDateTime(timestampMs: Long): String {
        if (timestampMs <= 0L) return ""
        return fullDateTimeFormat.format(Date(timestampMs))
    }

    fun formatCallDuration(durationSeconds: Long): String {
        val safe = durationSeconds.coerceAtLeast(0L)
        val hours = safe / 3600L
        val minutes = (safe % 3600L) / 60L
        val seconds = safe % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}
