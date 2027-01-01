package com.example.ui.components

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    private val dateTimeFormat = SimpleDateFormat("dd/MM/yyyy • HH:mm", Locale("vi", "VN"))
    private val shortDateFormat = SimpleDateFormat("dd/MM/yyyy", Locale("vi", "VN"))

    fun formatDurationMs(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L) / 1000L)
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%02d:%02d".format(minutes, seconds)
        }
    }

    fun formatBytes(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L).toDouble()
        return when {
            b >= 1_073_741_824.0 -> String.format(Locale.US, "%.1f GB", b / 1_073_741_824.0)
            b >= 1_048_576.0 -> String.format(Locale.US, "%.1f MB", b / 1_048_576.0)
            b >= 1024.0 -> String.format(Locale.US, "%.0f KB", b / 1024.0)
            else -> "$bytes B"
        }
    }

    fun formatDateTime(timestampMs: Long): String =
        if (timestampMs <= 0L) "—" else dateTimeFormat.format(Date(timestampMs))

    fun formatShortDate(timestampMs: Long): String =
        if (timestampMs <= 0L) "—" else shortDateFormat.format(Date(timestampMs))
}
