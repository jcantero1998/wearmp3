package com.wearmp3.mobile.ui

import android.content.Context
import com.wearmp3.mobile.R
import java.util.Locale

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

fun formatDurationMs(ms: Long): String {
    if (ms <= 0L) return "--:--"
    val totalSeconds = ms / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

fun formatRemainingMs(context: Context, positionMs: Long, durationMs: Long): String {
    if (durationMs <= 0L) return context.getString(R.string.duration_unknown_min)
    val remainingMs = (durationMs - positionMs).coerceAtLeast(0L)
    val totalMinutes = remainingMs / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours > 0L -> context.getString(R.string.remaining_hours_mins, hours, minutes)
        totalMinutes > 0L -> context.getString(R.string.remaining_mins, totalMinutes)
        else -> context.getString(R.string.remaining_less_than_min)
    }
}
