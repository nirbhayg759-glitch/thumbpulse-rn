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
      val warnAt = (settings.dailyLimitTotal * 0.8).toInt().coerceAtLeast(1)

      if (total >= settings.dailyLimitTotal && lastLevel < settings.dailyLimitTotal) {
        lastLevel = total
        val roast = pickRoast(total, settings.dailyLimitTotal, currentStreak, isTest = false)
        alertTitle = roast.first
        alertBody = roast.second
      } else if (total >= settings.dailyLimitTotal + 10 && lastLevel >= settings.dailyLimitTotal && (total - lastLevel) >= 10) {
        lastLevel = total
        val roast = pickRoast(total, settings.dailyLimitTotal, currentStreak, isTest = false)
        alertTitle = roast.first
        alertBody = roast.second
      } else if (settings.dailyLimitTotal >= 15 && total >= warnAt && total < settings.dailyLimitTotal && lastLevel < warnAt) {
        lastLevel = warnAt
        val left = settings.dailyLimitTotal - total
        alertTitle = "Chetavni: sirf $left reels bachi hain"
        alertBody = "Haan bhai $total/${settings.dailyLimitTotal} ho gayi — abhi sambhal ja warna roast shuru hone wala hai."
      }

      if (alertTitle != null) {
        sp.edit().putString("last_alert_day", today).putInt("last_alert_level", lastLevel).apply()
      }
    }

    return SwipeResult(platform, newPlatCount, total, currentStreak, longestBinge, alertTitle, alertBody)
  }

  fun pickRoast(total: Int, limit: Int, streak: Int, isTest: Boolean = false): Pair<String, String> {
    val over = (total - limit).coerceAtLeast(0)
    val pool = listOf(
      "Chappal GPS Locked ($total reels)" to "Mummy dekh rahi hain kya? $total reels ho gayi — ab phone rakh de warna flying chappal incoming!",
      "NASA ko call aa gaya" to "Teri ungli ki speed se satellite launch ho sakta hai. $total reels cross kar di bhai!",
      "Brain cells ne group chhod diya" to "Left the chat: Productivity, Neend, aur Dimag. Tu $total reels me akele bacha hai.",
      "Screen bhi sharma gayi" to "Phone ro raha hai bhai — keh raha hai 'bas kar mujhe bhi saans lene de'. $total reels today!",
      "Padosi ka beta alert" to "Wo 3 kaam nipta chuka aur tu abhi tak $total reels pe ungli ghis raha hai ($streak lagatar)!",
      "Maggi kya biryani ban jaati" to "Itni der me poora khana ban jaata bhai. Limit $limit thi, tune $total maar di!",
      "Instagram HR hiring!" to "1 reel aur dekhi toh Meta tujhe 'Chief Time-Waste Officer' ki job offer bhej dega.",
      "Thumb Gym Pro Member" to "Teri ungli me bodybuilder biceps aa chuke hain. $total reels complete — leg day bhi kar le kabhi!",
      "Future neeche chala gaya" to "Tu reels nahi, apna future scroll karke neeche bhej raha hai. (+$over over limit!)",
      "Shaadi resume warning" to "Rishte wale agar tera screen time maang lenge na, sab ghost kar denge. $total reels!",
      "Algorithm tera boss hai" to "Wo nacha raha hai aur tu khushi-khushi naach raha hai. Phone ulta rakh de 5 minute!",
      "Breaking News: 0 progress" to "Ek insaan ne aaj $total baar screen ghisi aur zindagi me bilkul kuch nahi ukhaada.",
      "Doctor ne haath khade kiye" to "Aankhon ka insurance kara le — doctor bhi bolega 'beta tu khoya kahan tha?'.",
      "Tel dhoondhne nikla hai kya?" to "Itna neeche scroll toh zameen ke andar oil nikaalne wale bhi nahi karte. Ruk ja!",
      "Pillow pe phone rakh ke so ja" to "Agar itna hi pyaar hai toh sapne me bhi swipe kar lena. Abhi band kar ($total reels)!",
      "Willpower battery: 0%" to "Phone me 60% charge bacha hai par tera dimag 1% pe chal raha hai. Break le bhai!",
      "Official Time-Pass Trophy" to "Congratulations! Aaj ki sabse faltu ungli exercise ka award tujhe jaata hai ($total reels)!"
    )
    val picked = pool[(Math.random() * pool.size).toInt().coerceIn(0, pool.lastIndex)]
    return if (isTest) picked else picked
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
