package com.thumbpulse.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class SwipeResult(
  val platform: String,
  val platformCount: Int,
  val todayTotal: Int,
  val currentStreak: Int,
  val longestBinge: Int,
  val alertTitle: String?,
  val alertBody: String?
)

data class TrackerSettings(
  val dailyLimitTotal: Int = 60,
  val floatingPillEnabled: Boolean = true,
  val alertsEnabled: Boolean = true
)

object ReelTrackerStore {
  const val PKG_INSTAGRAM = "com.instagram.android"
  const val PKG_YOUTUBE = "com.google.android.youtube"
  const val PKG_FACEBOOK = "com.facebook.katana"
  const val PKG_FACEBOOK_LITE = "com.facebook.lite"
  const val PKG_SNAPCHAT = "com.snapchat.android"

  const val PLAT_IG = "instagram"
  const val PLAT_YT = "youtube"
  const val PLAT_FB = "facebook"
  const val PLAT_SNAP = "snapchat"
  val ALL_PLATFORMS = listOf(PLAT_IG, PLAT_YT, PLAT_FB, PLAT_SNAP)

  fun platformForPackage(pkg: String?): String? = when (pkg) {
    PKG_INSTAGRAM -> PLAT_IG
    PKG_YOUTUBE -> PLAT_YT
    PKG_FACEBOOK, PKG_FACEBOOK_LITE -> PLAT_FB
    PKG_SNAPCHAT -> PLAT_SNAP
    else -> null
  }

  private const val DATA_FILE = "doomscroll_data.json"
  private const val PREFS = "doomscroll_prefs"
  private const val BINGE_GAP_MS = 90_000L

  fun dateKey(offsetDays: Int = 0): String {
    val cal = Calendar.getInstance()
    if (offsetDays != 0) cal.add(Calendar.DAY_OF_YEAR, offsetDays)
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
  }

  private fun dataFile(context: Context): File = File(context.filesDir, DATA_FILE)

  private fun loadRoot(context: Context): JSONObject {
    val f = dataFile(context)
    if (!f.exists()) return JSONObject().put("days", JSONObject())
    return runCatching { JSONObject(f.readText()) }
      .getOrElse { JSONObject().put("days", JSONObject()) }
  }

  private fun saveRoot(context: Context, root: JSONObject) {
    val days = root.optJSONObject("days")
    if (days != null && days.length() > 45) {
      val keys = mutableListOf<String>()
      val it = days.keys()
      while (it.hasNext()) keys.add(it.next())
      keys.sort()
      for (i in 0 until (keys.size - 45)) days.remove(keys[i])
    }
    dataFile(context).writeText(root.toString())
  }

  private fun ensureDay(root: JSONObject, key: String): JSONObject {
    val days = root.optJSONObject("days") ?: JSONObject().also { root.put("days", it) }
    val day = days.optJSONObject(key) ?: JSONObject().also { days.put(key, it) }
    if (!day.has("counts")) day.put("counts", JSONObject())
    if (!day.has("hourly")) day.put("hourly", JSONObject())
    val hourly = day.getJSONObject("hourly")
    ALL_PLATFORMS.forEach { p ->
      if (!hourly.has(p)) {
        val arr = JSONArray()
        for (h in 0 until 24) arr.put(0)
        hourly.put(p, arr)
      }
    }
    return day
  }

  @Synchronized
  fun loadSettings(context: Context): TrackerSettings {
    val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    return TrackerSettings(
      dailyLimitTotal = sp.getInt("daily_limit_total", 60).coerceIn(5, 1000),
      floatingPillEnabled = sp.getBoolean("floating_pill", true),
      alertsEnabled = sp.getBoolean("alerts_enabled", true)
    )
  }

  @Synchronized
  fun saveSettings(context: Context, jsonStr: String): TrackerSettings {
    val obj = JSONObject(jsonStr)
    val cur = loadSettings(context)
    val updated = TrackerSettings(
      dailyLimitTotal = obj.optInt("dailyLimitTotal", cur.dailyLimitTotal).coerceIn(5, 1000),
      floatingPillEnabled = obj.optBoolean("floatingPillEnabled", cur.floatingPillEnabled),
      alertsEnabled = obj.optBoolean("alertsEnabled", cur.alertsEnabled)
    )
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putInt("daily_limit_total", updated.dailyLimitTotal)
      .putBoolean("floating_pill", updated.floatingPillEnabled)
      .putBoolean("alerts_enabled", updated.alertsEnabled)
      .apply()
    return updated
  }

  @Synchronized
  fun getTodayCounts(context: Context): Map<String, Int> {
    val root = loadRoot(context)
    val counts = root.optJSONObject("days")?.optJSONObject(dateKey(0))?.optJSONObject("counts")
    return ALL_PLATFORMS.associateWith { counts?.optInt(it, 0) ?: 0 }
  }

  @Synchronized
  fun recordSwipe(context: Context, platform: String): SwipeResult {
    val now = System.currentTimeMillis()
    val today = dateKey(0)
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY).coerceIn(0, 23)
    val root = loadRoot(context)
    val day = ensureDay(root, today)

    val counts = day.getJSONObject("counts")
    val newPlatCount = counts.optInt(platform, 0) + 1
    counts.put(platform, newPlatCount)

    val hourlyArr = day.getJSONObject("hourly").getJSONArray(platform)
    hourlyArr.put(hour, hourlyArr.optInt(hour, 0) + 1)

    val lastMs = day.optLong("lastScrollMs", 0L)
    val currentStreak = if (lastMs > 0L && now - lastMs <= BINGE_GAP_MS) {
      day.optInt("currentStreak", 0) + 1
    } else 1
    val longestBinge = maxOf(day.optInt("longestBinge", 0), currentStreak)

    day.put("lastScrollMs", now)
    day.put("currentStreak", currentStreak)
    day.put("longestBinge", longestBinge)
    saveRoot(context, root)

    val total = ALL_PLATFORMS.sumOf { counts.optInt(it, 0) }
    val settings = loadSettings(context)
    var alertTitle: String? = null
    var alertBody: String? = null

    if (settings.alertsEnabled) {
      val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      val lastDay = sp.getString("last_alert_day", "")
      var lastLevel = if (lastDay == today) sp.getInt("last_alert_level", 0) else 0

      if (total >= settings.dailyLimitTotal && lastLevel < settings.dailyLimitTotal) {
        lastLevel = total
        alertTitle = "Daily limit reached ($total reels)"
        alertBody = "Time for a short break — you reached your goal of ${settings.dailyLimitTotal} reels today."
      } else if (total >= settings.dailyLimitTotal + 25 && lastLevel >= settings.dailyLimitTotal && (total - lastLevel) >= 25) {
        lastLevel = total
        alertTitle = "$total reels scrolled today"
        alertBody = "That's ${total - settings.dailyLimitTotal} over your daily limit."
      }

      if (alertTitle != null) {
        sp.edit().putString("last_alert_day", today).putInt("last_alert_level", lastLevel).apply()
      }
    }

    return SwipeResult(platform, newPlatCount, total, currentStreak, longestBinge, alertTitle, alertBody)
  }

  @Synchronized
  fun resetToday(context: Context) {
    val root = loadRoot(context)
    root.optJSONObject("days")?.remove(dateKey(0))
    saveRoot(context, root)
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putString("last_alert_day", "")
      .putInt("last_alert_level", 0)
      .apply()
  }

  @Synchronized
  fun buildDashboardJson(context: Context, usageJson: JSONObject): JSONObject {
    val root = loadRoot(context)
    val daysObj = root.optJSONObject("days") ?: JSONObject()
    val settings = loadSettings(context)
    val todayKey = dateKey(0)
    val todayDay = daysObj.optJSONObject(todayKey)
    val todayCounts = todayDay?.optJSONObject("counts")
    val todayHourly = todayDay?.optJSONObject("hourly")

    val ig = todayCounts?.optInt(PLAT_IG, 0) ?: 0
    val yt = todayCounts?.optInt(PLAT_YT, 0) ?: 0
    val fb = todayCounts?.optInt(PLAT_FB, 0) ?: 0
    val snap = todayCounts?.optInt(PLAT_SNAP, 0) ?: 0
    val totalToday = ig + yt + fb + snap

    var peakHour = -1
    var peakHourCount = 0
    for (h in 0 until 24) {
      val sumH = ALL_PLATFORMS.sumOf { todayHourly?.optJSONArray(it)?.optInt(h, 0) ?: 0 }
      if (sumH > peakHourCount) {
        peakHourCount = sumH
        peakHour = h
      }
    }

    val weekArray = JSONArray()
    val screenWeek = usageJson.optJSONObject("week") ?: JSONObject()
    val labelFmt = SimpleDateFormat("EEE", Locale.US)

    for (offset in -6..0) {
      val k = dateKey(offset)
      val c = daysObj.optJSONObject(k)?.optJSONObject("counts")
      val dIg = c?.optInt(PLAT_IG, 0) ?: 0
      val dYt = c?.optInt(PLAT_YT, 0) ?: 0
      val dFb = c?.optInt(PLAT_FB, 0) ?: 0
      val dSnap = c?.optInt(PLAT_SNAP, 0) ?: 0
      val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }
      val ds = screenWeek.optJSONObject(k)
      val totalDayMs = ALL_PLATFORMS.sumOf { ds?.optLong(it, 0L) ?: 0L }

      weekArray.put(
        JSONObject().apply {
          put("date", k)
          put("label", if (offset == 0) "Today" else labelFmt.format(Date(cal.timeInMillis)))
          put("instagram", dIg)
          put("youtube", dYt)
          put("facebook", dFb)
          put("snapchat", dSnap)
          put("total", dIg + dYt + dFb + dSnap)
          put("screenMs", totalDayMs)
        }
      )
    }

    val ts = usageJson.optJSONObject("today") ?: JSONObject()
    val igMs = ts.optLong(PLAT_IG, 0L)
    val ytMs = ts.optLong(PLAT_YT, 0L)
    val fbMs = ts.optLong(PLAT_FB, 0L)
    val snapMs = ts.optLong(PLAT_SNAP, 0L)

    return JSONObject().apply {
      put("totalReels", totalToday)
      put("instagramReels", ig)
      put("youtubeReels", yt)
      put("facebookReels", fb)
      put("snapchatReels", snap)
      put("instagramScreenMs", igMs)
      put("youtubeScreenMs", ytMs)
      put("facebookScreenMs", fbMs)
      put("snapchatScreenMs", snapMs)
      put("totalScreenMs", igMs + ytMs + fbMs + snapMs)
      put("longestBinge", todayDay?.optInt("longestBinge", 0) ?: 0)
      put("peakHour", peakHour)
      put("peakHourCount", peakHourCount)
      put("week", weekArray)
      put(
        "settings",
        JSONObject().apply {
          put("dailyLimitTotal", settings.dailyLimitTotal)
          put("floatingPillEnabled", settings.floatingPillEnabled)
          put("alertsEnabled", settings.alertsEnabled)
        }
      )
    }
  }
}
