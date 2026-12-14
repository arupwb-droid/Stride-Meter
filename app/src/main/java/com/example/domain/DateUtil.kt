package com.example.domain

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object DateUtil {
  private fun isoFormatter(): SimpleDateFormat =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }

  fun todayIso(nowMs: Long = System.currentTimeMillis()): String =
    isoFormatter().format(Date(nowMs))

  fun addDays(isoDate: String, deltaDays: Int): String {
    val parsed = isoFormatter().parse(isoDate) ?: return isoDate
    val cal = Calendar.getInstance()
    cal.time = parsed
    cal.add(Calendar.DAY_OF_YEAR, deltaDays)
    return isoFormatter().format(cal.time)
  }

  fun dateRangeIso(endIso: String, countDays: Int): List<String> {
    if (countDays <= 0) return emptyList()
    return (-(countDays - 1)..0).map { offset -> addDays(endIso, offset) }
  }

  fun formatShortDayLabel(isoDate: String): String {
    val parsed = isoFormatter().parse(isoDate) ?: return isoDate
    return SimpleDateFormat("EEE", Locale.getDefault()).format(parsed)
  }

  fun formatMonthDay(isoDate: String): String {
    val parsed = isoFormatter().parse(isoDate) ?: return isoDate
    return SimpleDateFormat("MMM d", Locale.getDefault()).format(parsed)
  }

  fun formatFullDate(isoDate: String): String {
    val parsed = isoFormatter().parse(isoDate) ?: return isoDate
    return SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(parsed)
  }

  fun formatLastUpdated(epochMs: Long?, nowMs: Long = System.currentTimeMillis()): String {
    if (epochMs == null || epochMs <= 0L) return "No readings recorded yet"
    val diffMs = (nowMs - epochMs).coerceAtLeast(0L)
    val diffSec = diffMs / 1000L
    return when {
      diffSec < 15 -> "Just now"
      diffSec < 60 -> "${diffSec}s ago"
      diffSec < 3600 -> "${diffSec / 60}m ago"
      diffSec < 86400 -> SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(epochMs))
      else -> SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(epochMs))
    }
  }
}
