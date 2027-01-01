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
  val limitInstagram: Int = 30,
  val limitYoutube: Int = 20,
  val limitSnapchat: Int = 15,
  val floatingPillEnabled: Boolean = true,
  val alertsEnabled: Boolean = true,
  val roastMode: Boolean = true
)

object ReelTrackerStore {
  const val PKG_INSTAGRAM = "com.instagram.android"
  const val PKG_YOUTUBE = "com.google.android.youtube"
  const val PKG_SNAPCHAT = "com.snapchat.android"

  const val PLAT_IG = "instagram"
  const val PLAT_YT = "youtube"
  const val PLAT_SNAP = "snapchat"
  val ALL_PLATFORMS = listOf(PLAT_IG, PLAT_YT, PLAT_SNAP)

  private const val DATA_FILE = "thumbpulse_data.json"
  private const val PREFS = "thumbpulse_prefs"
  private const val BINGE_GAP_MS = 90_000L // <= 90s between swipes counts as 1 binge session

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
    // Keep last 45 days so storage stays tiny forever
    val days = root.optJSONObject("days")
    if (days != null && days.length() > 45) {
      val keys = mutableListOf<String>()
      val it = days.keys()
      while (it.hasNext()) keys.add(it.next())
      keys.sort()
      val dropCount = keys.size - 45
      for (i in 0 until dropCount) days.remove(keys[i])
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
      limitInstagram = sp.getInt("limit_instagram", 30).coerceIn(5, 500),
      limitYoutube = sp.getInt("limit_youtube", 20).coerceIn(5, 500),
      limitSnapchat = sp.getInt("limit_snapchat", 15).coerceIn(5, 500),
      floatingPillEnabled = sp.getBoolean("floating_pill", true),
      alertsEnabled = sp.getBoolean("alerts_enabled", true),
      roastMode = sp.getBoolean("roast_mode", true)
    )
  }

  @Synchronized
  fun saveSettings(context: Context, jsonStr: String): TrackerSettings {
    val obj = JSONObject(jsonStr)
    val cur = loadSettings(context)
    val updated = TrackerSettings(
      dailyLimitTotal = obj.optInt("dailyLimitTotal", cur.dailyLimitTotal).coerceIn(5, 1000),
      limitInstagram = obj.optInt("limitInstagram", cur.limitInstagram).coerceIn(5, 500),
      limitYoutube = obj.optInt("limitYoutube", cur.limitYoutube).coerceIn(5, 500),
      limitSnapchat = obj.optInt("limitSnapchat", cur.limitSnapchat).coerceIn(5, 500),
      floatingPillEnabled = obj.optBoolean("floatingPillEnabled", cur.floatingPillEnabled),
      alertsEnabled = obj.optBoolean("alertsEnabled", cur.alertsEnabled),
      roastMode = obj.optBoolean("roastMode", cur.roastMode)
    )
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putInt("daily_limit_total", updated.dailyLimitTotal)
      .putInt("limit_instagram", updated.limitInstagram)
      .putInt("limit_youtube", updated.limitYoutube)
      .putInt("limit_snapchat", updated.limitSnapchat)
      .putBoolean("floating_pill", updated.floatingPillEnabled)
      .putBoolean("alerts_enabled", updated.alertsEnabled)
      .putBoolean("roast_mode", updated.roastMode)
      .apply()
    return updated
  }

  @Synchronized
  fun getTodayCounts(context: Context): Map<String, Int> {
    val root = loadRoot(context)
    val day = root.optJSONObject("days")?.optJSONObject(dateKey(0))
    val counts = day?.optJSONObject("counts")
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

    // Binge streak tracking
    val lastMs = day.optLong("lastScrollMs", 0L)
    val currentStreak = if (lastMs > 0L && now - lastMs <= BINGE_GAP_MS) {
      day.optInt("currentStreak", 0) + 1
    } else 1
    val longestBinge = maxOf(day.optInt("longestBinge", 0), currentStreak)

    day.put("lastScrollMs", now)
    day.put("currentStreak", currentStreak)
    day.put("longestBinge", longestBinge)
    if (!day.has("firstScrollMs")) day.put("firstScrollMs", now)

    saveRoot(context, root)

    val total = ALL_PLATFORMS.sumOf { counts.optInt(it, 0) }
    val settings = loadSettings(context)
    var alertTitle: String? = null
    var alertBody: String? = null

    if (settings.alertsEnabled) {
      val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      val lastAlertKey = sp.getString("last_alert_day", "")
      var lastLevel = if (lastAlertKey == today) sp.getInt("last_alert_level", 0) else 0

      val hitTotalLimit = total >= settings.dailyLimitTotal && lastLevel < settings.dailyLimitTotal
      val hitOverrun = total >= settings.dailyLimitTotal + 25 &&
        (total - lastLevel) >= 25 &&
        lastLevel >= settings.dailyLimitTotal
      val nearLimit = settings.dailyLimitTotal >= 20 &&
        total == (settings.dailyLimitTotal * 0.8).toInt() &&
        lastLevel < (settings.dailyLimitTotal * 0.8).toInt()

      if (hitTotalLimit) {
        lastLevel = total
        alertTitle = if (settings.roastMode) "Limit Cross! $total Reels ho gayi" else "Daily Limit Reached ($total)"
        alertBody = if (settings.roastMode) {
          "Bhai bas kar! Phone rakh de 5 min — aaj ka ${settings.dailyLimitTotal} reels goal khatam ho chuka hai."
        } else {
          "You hit your daily goal of ${settings.dailyLimitTotal} short videos. Time for a break."
        }
      } else if (hitOverrun) {
        lastLevel = total
        alertTitle = if (settings.roastMode) "COOKED Alert: $total Reels today" else "High Doomscroll Alert ($total)"
        alertBody = if (settings.roastMode) {
          "Thumb marathon chal raha hai kya? $total reels scroll ho chuki hain ($currentStreak streak)."
        } else {
          "You have scrolled $total short videos today. Current sitting streak: $currentStreak."
        }
      } else if (nearLimit) {
        lastLevel = total
        alertTitle = if (settings.roastMode) "Heads up: $total/${settings.dailyLimitTotal} reels" else "80% of daily limit used"
        alertBody = "Only ${settings.dailyLimitTotal - total} reels left in today's budget."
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

    val igToday = todayCounts?.optInt(PLAT_IG, 0) ?: 0
    val ytToday = todayCounts?.optInt(PLAT_YT, 0) ?: 0
    val snapToday = todayCounts?.optInt(PLAT_SNAP, 0) ?: 0
    val totalToday = igToday + ytToday + snapToday

    val combinedHourly = JSONArray()
    val igHourly = JSONArray()
    val ytHourly = JSONArray()
    val snapHourly = JSONArray()
    var peakHour = -1
    var peakHourCount = 0

    for (h in 0 until 24) {
      val igH = todayHourly?.optJSONArray(PLAT_IG)?.optInt(h, 0) ?: 0
      val ytH = todayHourly?.optJSONArray(PLAT_YT)?.optInt(h, 0) ?: 0
      val snH = todayHourly?.optJSONArray(PLAT_SNAP)?.optInt(h, 0) ?: 0
      val sumH = igH + ytH + snH
      igHourly.put(igH)
      ytHourly.put(ytH)
      snapHourly.put(snH)
      combinedHourly.put(sumH)
      if (sumH > peakHourCount) {
        peakHourCount = sumH
        peakHour = h
      }
    }

    val weekArray = JSONArray()
    val screenWeek = usageJson.optJSONObject("week") ?: JSONObject()
    var weekTotalReels = 0
    var weekIg = 0
    var weekYt = 0
    var weekSnap = 0
    val labelFmt = SimpleDateFormat("EEE", Locale.US)

    for (offset in -6..0) {
      val k = dateKey(offset)
      val d = daysObj.optJSONObject(k)?.optJSONObject("counts")
      val ig = d?.optInt(PLAT_IG, 0) ?: 0
      val yt = d?.optInt(PLAT_YT, 0) ?: 0
      val sn = d?.optInt(PLAT_SNAP, 0) ?: 0
      val tot = ig + yt + sn
      weekTotalReels += tot
      weekIg += ig
      weekYt += yt
      weekSnap += sn

      val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }
      val dayScreen = screenWeek.optJSONObject(k)
      weekArray.put(
        JSONObject().apply {
          put("date", k)
          put("label", if (offset == 0) "Today" else labelFmt.format(Date(cal.timeInMillis)))
          put("instagram", ig)
          put("youtube", yt)
          put("snapchat", sn)
          put("total", tot)
          put("longestBinge", daysObj.optJSONObject(k)?.optInt("longestBinge", 0) ?: 0)
          put("igMs", dayScreen?.optLong(PLAT_IG, 0L) ?: 0L)
          put("ytMs", dayScreen?.optLong(PLAT_YT, 0L) ?: 0L)
          put("snapMs", dayScreen?.optLong(PLAT_SNAP, 0L) ?: 0L)
        }
      )
    }

    val todayScreen = usageJson.optJSONObject("today") ?: JSONObject()
    val igMs = todayScreen.optLong(PLAT_IG, 0L)
    val ytMs = todayScreen.optLong(PLAT_YT, 0L)
    val snapMs = todayScreen.optLong(PLAT_SNAP, 0L)
    val totalScreenMs = igMs + ytMs + snapMs

    // Avg thumb swipe distance per vertical reel ~ 11 cm (0.11 m)
    val thumbMeters = totalToday * 0.11
    val estReelsMinutes = if (totalToday > 0) (totalToday * 24) / 60 else 0 // ~24s conservative avg/reel

    return JSONObject().apply {
      put("todayKey", todayKey)
      put("totalReels", totalToday)
      put("instagramReels", igToday)
      put("youtubeReels", ytToday)
      put("snapchatReels", snapToday)
      put("instagramScreenMs", igMs)
      put("youtubeScreenMs", ytMs)
      put("snapchatScreenMs", snapMs)
      put("totalScreenMs", totalScreenMs)
      put("instagramOpens", todayScreen.optInt("${PLAT_IG}_opens", 0))
      put("youtubeOpens", todayScreen.optInt("${PLAT_YT}_opens", 0))
      put("snapchatOpens", todayScreen.optInt("${PLAT_SNAP}_opens", 0))
      put("longestBinge", todayDay?.optInt("longestBinge", 0) ?: 0)
      put("currentStreak", todayDay?.optInt("currentStreak", 0) ?: 0)
      put("peakHour", peakHour)
      put("peakHourCount", peakHourCount)
      put("thumbMeters", thumbMeters)
      put("estReelsMinutes", estReelsMinutes)
      put("hourlyCombined", combinedHourly)
      put("hourlyInstagram", igHourly)
      put("hourlyYoutube", ytHourly)
      put("hourlySnapchat", snapHourly)
      put("weekTotalReels", weekTotalReels)
      put("weekInstagram", weekIg)
      put("weekYoutube", weekYt)
      put("weekSnapchat", weekSnap)
      put("week", weekArray)
      put(
        "settings",
        JSONObject().apply {
          put("dailyLimitTotal", settings.dailyLimitTotal)
          put("limitInstagram", settings.limitInstagram)
          put("limitYoutube", settings.limitYoutube)
          put("limitSnapchat", settings.limitSnapchat)
          put("floatingPillEnabled", settings.floatingPillEnabled)
          put("alertsEnabled", settings.alertsEnabled)
          put("roastMode", settings.roastMode)
        }
      )
    }
  }
}
