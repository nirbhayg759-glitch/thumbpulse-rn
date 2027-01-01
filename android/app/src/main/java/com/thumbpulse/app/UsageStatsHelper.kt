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
  private val pkgToPlatform = mapOf(
    ReelTrackerStore.PKG_INSTAGRAM to ReelTrackerStore.PLAT_IG,
    ReelTrackerStore.PKG_YOUTUBE to ReelTrackerStore.PLAT_YT,
    ReelTrackerStore.PKG_SNAPCHAT to ReelTrackerStore.PLAT_SNAP
  )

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

  private fun queryDayFromEvents(
    usm: UsageStatsManager,
    startMs: Long,
    endMs: Long
  ): Pair<MutableMap<String, Long>, MutableMap<String, Int>> {
    val durations = mutableMapOf(
      ReelTrackerStore.PLAT_IG to 0L,
      ReelTrackerStore.PLAT_YT to 0L,
      ReelTrackerStore.PLAT_SNAP to 0L
    )
    val opens = mutableMapOf(
      ReelTrackerStore.PLAT_IG to 0,
      ReelTrackerStore.PLAT_YT to 0,
      ReelTrackerStore.PLAT_SNAP to 0
    )
    val activeStart = mutableMapOf<String, Long>()
    val event = UsageEvents.Event()
    val events = runCatching { usm.queryEvents(startMs, endMs) }.getOrNull() ?: return durations to opens

    while (events.hasNextEvent()) {
      events.getNextEvent(event)
      val plat = pkgToPlatform[event.packageName] ?: continue
      val isResume = event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND ||
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && event.eventType == UsageEvents.Event.ACTIVITY_RESUMED)
      val isPause = event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND ||
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && event.eventType == UsageEvents.Event.ACTIVITY_PAUSED)

      if (isResume) {
        if (!activeStart.containsKey(plat)) {
          activeStart[plat] = event.timeStamp
          opens[plat] = (opens[plat] ?: 0) + 1
        }
      } else if (isPause) {
        val started = activeStart.remove(plat)
        if (started != null && event.timeStamp > started) {
          val delta = (event.timeStamp - started).coerceAtMost(6 * 3600_000L)
          durations[plat] = (durations[plat] ?: 0L) + delta
        }
      }
    }

    // Include ongoing active session if user is currently inside one of those apps
    val now = System.currentTimeMillis().coerceAtMost(endMs)
    activeStart.forEach { (plat, started) ->
      if (now > started) {
        val delta = (now - started).coerceAtMost(4 * 3600_000L)
        durations[plat] = (durations[plat] ?: 0L) + delta
      }
    }
    return durations to opens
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
      val (durations, opens) = queryDayFromEvents(usm, start, end)

      // Fallback to queryUsageStats if UsageEvents returned 0 (some OEM ROMs clear events faster)
      if (durations.values.sum() == 0L) {
        val stats = runCatching { usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end) }.getOrNull().orEmpty()
        stats.forEach { st ->
          val plat = pkgToPlatform[st.packageName] ?: return@forEach
          if (st.totalTimeInForeground > (durations[plat] ?: 0L)) {
            durations[plat] = st.totalTimeInForeground
          }
        }
      }

      val dJson = JSONObject().apply {
        put(ReelTrackerStore.PLAT_IG, durations[ReelTrackerStore.PLAT_IG] ?: 0L)
        put(ReelTrackerStore.PLAT_YT, durations[ReelTrackerStore.PLAT_YT] ?: 0L)
        put(ReelTrackerStore.PLAT_SNAP, durations[ReelTrackerStore.PLAT_SNAP] ?: 0L)
        put("${ReelTrackerStore.PLAT_IG}_opens", opens[ReelTrackerStore.PLAT_IG] ?: 0)
        put("${ReelTrackerStore.PLAT_YT}_opens", opens[ReelTrackerStore.PLAT_YT] ?: 0)
        put("${ReelTrackerStore.PLAT_SNAP}_opens", opens[ReelTrackerStore.PLAT_SNAP] ?: 0)
      }
      weekObj.put(key, dJson)
      if (offset == 0) {
        todayObj.put(ReelTrackerStore.PLAT_IG, durations[ReelTrackerStore.PLAT_IG] ?: 0L)
        todayObj.put(ReelTrackerStore.PLAT_YT, durations[ReelTrackerStore.PLAT_YT] ?: 0L)
        todayObj.put(ReelTrackerStore.PLAT_SNAP, durations[ReelTrackerStore.PLAT_SNAP] ?: 0L)
        todayObj.put("${ReelTrackerStore.PLAT_IG}_opens", opens[ReelTrackerStore.PLAT_IG] ?: 0)
        todayObj.put("${ReelTrackerStore.PLAT_YT}_opens", opens[ReelTrackerStore.PLAT_YT] ?: 0)
        todayObj.put("${ReelTrackerStore.PLAT_SNAP}_opens", opens[ReelTrackerStore.PLAT_SNAP] ?: 0)
      }
    }

    result.put("today", todayObj)
    result.put("week", weekObj)
    return result
  }
}
