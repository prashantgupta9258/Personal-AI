package com.example.data.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object FormatUtils {
  fun formatTimestamp(timestampMillis: Long): String {
    val cal = Calendar.getInstance()
    val todayDay = cal.get(Calendar.DAY_OF_YEAR)
    val todayYear = cal.get(Calendar.YEAR)

    cal.timeInMillis = timestampMillis
    val sameDay = cal.get(Calendar.DAY_OF_YEAR) == todayDay && cal.get(Calendar.YEAR) == todayYear
    val pattern = if (sameDay) "h:mm a" else "MMM d, h:mm a"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timestampMillis))
  }

  /**
   * Groups conversations into the exact Part 3 history buckets:
   * Today, Yesterday, Previous 7 days, Previous 30 days, Older.
   */
  fun formatHistoryBucket(timestampMillis: Long): String {
    val nowCal = Calendar.getInstance().apply {
      set(Calendar.HOUR_OF_DAY, 0)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }
    val startOfToday = nowCal.timeInMillis
    val dayMs = 24L * 60L * 60L * 1000L

    return when {
      timestampMillis >= startOfToday -> "Today"
      timestampMillis >= startOfToday - dayMs -> "Yesterday"
      timestampMillis >= startOfToday - 7L * dayMs -> "Previous 7 days"
      timestampMillis >= startOfToday - 30L * dayMs -> "Previous 30 days"
      else -> "Older"
    }
  }

  fun formatRelativeDate(timestampMillis: Long): String = formatHistoryBucket(timestampMillis)

  fun extractSearchSnippet(content: String, query: String, maxChars: Int = 110): String {
    val singleLine = content.replace(Regex("\\s+"), " ").trim()
    if (singleLine.length <= maxChars) return singleLine
    val matchIndex = singleLine.indexOf(query.trim(), ignoreCase = true)
    if (matchIndex < 0) return singleLine.take(maxChars).trimEnd() + "…"

    val start = (matchIndex - 32).coerceAtLeast(0)
    val end = (start + maxChars).coerceAtMost(singleLine.length)
    val prefix = if (start > 0) "…" else ""
    val suffix = if (end < singleLine.length) "…" else ""
    return prefix + singleLine.substring(start, end).trim() + suffix
  }

  fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
    val value = bytes / 1024.0.pow(digitGroups.toDouble())
    return String.format(Locale.getDefault(), if (digitGroups == 0) "%.0f %s" else "%.1f %s", value, units[digitGroups])
  }

  fun deriveConversationTitle(prompt: String, attachmentNames: List<String> = emptyList()): String {
    val cleaned = prompt.trim().replace(Regex("\\s+"), " ")
    return when {
      cleaned.isNotEmpty() -> {
        if (cleaned.length <= 42) cleaned else cleaned.take(40).trimEnd() + "…"
      }
      attachmentNames.isNotEmpty() -> {
        val first = attachmentNames.first()
        if (first.length <= 36) "File: $first" else "File: ${first.take(33)}…"
      }
      else -> "New Chat"
    }
  }
}
