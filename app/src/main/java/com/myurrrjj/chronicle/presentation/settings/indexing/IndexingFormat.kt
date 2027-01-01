package com.myurrrjj.chronicle.presentation.settings.indexing

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Face
import androidx.compose.ui.graphics.vector.ImageVector
import com.myurrrjj.chronicle.domain.model.IndexingOutcome
import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

val IndexingPipeline.title: String
    get() = when (this) {
        IndexingPipeline.PEOPLE -> "People"
        IndexingPipeline.SMART_SEARCH -> "Smart Search"
    }

val IndexingPipeline.icon: ImageVector
    get() = when (this) {
        IndexingPipeline.PEOPLE -> Icons.Rounded.Face
        IndexingPipeline.SMART_SEARCH -> Icons.Rounded.AutoAwesome
    }

fun formatCount(value: Int): String = NumberFormat.getIntegerInstance().format(value)

fun formatClock(timestampMs: Long): String =
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timestampMs))

fun formatDuration(durationMs: Long): String {
    val seconds = (durationMs / 1000L).coerceAtLeast(0L)
    val minutes = seconds / 60L
    val hours = minutes / 60L
    return when {
        hours > 0L -> "${hours}h ${minutes % 60L}m"
        minutes > 0L -> "${minutes}m ${seconds % 60L}s"
        else -> "${seconds}s"
    }
}

fun dayLabel(timestampMs: Long, now: Long): String {
    val calendar = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val todayStart = calendar.timeInMillis
    val yesterdayStart = todayStart - 24L * 60L * 60L * 1000L
    return when {
        timestampMs >= todayStart -> "Today"
        timestampMs >= yesterdayStart -> "Yesterday"
        else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(timestampMs))
    }
}

fun relativeTime(timestampMs: Long, now: Long): String {
    val diff = (now - timestampMs).coerceAtLeast(0L)
    val minutes = diff / 60_000L
    val hours = minutes / 60L
    val days = hours / 24L
    return when {
        minutes < 1L -> "just now"
        minutes < 60L -> "${minutes}m ago"
        hours < 24L -> "${hours}h ago"
        days < 7L -> "${days}d ago"
        else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(timestampMs))
    }
}

fun IndexingOutcome.label(): String = when (this) {
    IndexingOutcome.COMPLETED -> "Finished"
    IndexingOutcome.PARTIAL -> "Partly done"
    IndexingOutcome.CANCELLED -> "Stopped"
    IndexingOutcome.FAILED -> "Failed"
}