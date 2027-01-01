package com.thumbpulse.app

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import org.json.JSONObject
import java.util.Calendar

object UsageStatsHelper {
  fun hasUsageAccess(context: Context): Boolean {
    val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    } else {
      @Suppress("DEPRECATION")
      appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    }
    return mode == AppOpsManager.MODE_ALLOWED
  }

  private fun startOfDayMillis(offsetDays: Int): Long {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, offsetDays)
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
  }

  private fun queryDayFromEvents(usm: UsageStatsManager, startMs: Long, endMs: Long): MutableMap<String, Long> {
    val durations = ReelTrackerStore.ALL_PLATFORMS.associateWith { 0L }.toMutableMap()
    val activeStart = mutableMapOf<String, Long>()
    val event = UsageEvents.Event()
    val events = runCatching { usm.queryEvents(startMs, endMs) }.getOrNull() ?: return durations

    while (events.hasNextEvent()) {
      events.getNextEvent(event)
      val plat = ReelTrackerStore.platformForPackage(event.packageName) ?: continue
      val isResume = event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND ||
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && event.eventType == UsageEvents.Event.ACTIVITY_RESUMED)
      val isPause = event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND ||
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && event.eventType == UsageEvents.Event.ACTIVITY_PAUSED)

      if (isResume) {
        if (!activeStart.containsKey(plat)) activeStart[plat] = event.timeStamp
      } else if (isPause) {
        val started = activeStart.remove(plat)
        if (started != null && event.timeStamp > started) {
          durations[plat] = (durations[plat] ?: 0L) + (event.timeStamp - started).coerceAtMost(6 * 3600_000L)
        }
      }
    }

    val now = System.currentTimeMillis().coerceAtMost(endMs)
    activeStart.forEach { (plat, started) ->
      if (now > started) {
        durations[plat] = (durations[plat] ?: 0L) + (now - started).coerceAtMost(4 * 3600_000L)
      }
    }
    return durations
  }

  fun readUsageJson(context: Context): JSONObject {
    val result = JSONObject()
    val todayObj = JSONObject()
    val weekObj = JSONObject()
    if (!hasUsageAccess(context)) {
      result.put("today", todayObj)
      result.put("week", weekObj)
      return result
    }

    val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    val now = System.currentTimeMillis()

    for (offset in -6..0) {
      val key = ReelTrackerStore.dateKey(offset)
      val start = startOfDayMillis(offset)
      val end = if (offset == 0) now else start + 86_400_000L - 1L
      val durations = queryDayFromEvents(usm, start, end)

      if (durations.values.sum() == 0L) {
        val stats = runCatching { usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end) }.getOrNull().orEmpty()
        stats.forEach { st ->
          val plat = ReelTrackerStore.platformForPackage(st.packageName) ?: return@forEach
          if (st.totalTimeInForeground > 0L) {
            durations[plat] = (durations[plat] ?: 0L) + st.totalTimeInForeground
          }
        }
      }

      val dJson = JSONObject()
      ReelTrackerStore.ALL_PLATFORMS.forEach { p ->
        val ms = durations[p] ?: 0L
        dJson.put(p, ms)
        if (offset == 0) todayObj.put(p, ms)
      }
      weekObj.put(key, dJson)
    }

    result.put("today", todayObj)
    result.put("week", weekObj)
    return result
  }
}
