package com.thumbpulse.app

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlin.math.abs

class ReelAccessibilityService : AccessibilityService() {

  companion object {
    const val CHANNEL_ID = "doomscroll_alerts"
    private const val MIN_SWIPE_INTERVAL_MS = 650L
    private const val SAME_INDEX_COOLDOWN_MS = 1800L
    private const val HEARTBEAT_MS = 1200L

    private var instance: ReelAccessibilityService? = null

    private val IGNORE_OVERLAY_PACKAGES = setOf(
      "com.android.systemui",
      "com.google.android.inputmethod.latin",
      "com.samsung.android.honeyboard",
      "com.touchtype.swiftkey"
    )

    fun refreshOverlayFromModule(context: Context) {
      val svc = instance ?: return
      val settings = ReelTrackerStore.loadSettings(context)
      if (!settings.floatingPillEnabled || !canDrawOverlay(context)) {
        svc.mainHandler.post { svc.hideOverlay() }
      }
    }

    fun showTestAlert(context: Context, res: SwipeResult) {
      val svc = instance
      if (svc != null && canDrawOverlay(context)) {
        svc.mainHandler.post { svc.showOrUpdateBadge(res.platform, res.platformCount, res.todayTotal) }
      }
      val settings = ReelTrackerStore.loadSettings(context)
      val roast = if (res.alertTitle != null && res.alertBody != null) {
        res.alertTitle to res.alertBody
      } else {
        ReelTrackerStore.pickRoast(res.todayTotal, settings.dailyLimitTotal, res.currentStreak, isTest = true)
      }
      sendNotification(context, roast.first, roast.second)
    }

    fun canDrawOverlay(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun sendNotification(context: Context, title: String, body: String) {
      if (Build.VERSION.SDK_INT >= 33) {
        val granted = ContextCompat.checkSelfPermission(
          context,
          android.Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
      }
      val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        nm.createNotificationChannel(
          NotificationChannel(CHANNEL_ID, "DoomScroll Alerts", NotificationManager.IMPORTANCE_HIGH)
        )
      }
      val openIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
      }
      val pi = PendingIntent.getActivity(
        context, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
      )
      val notif = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle(title)
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setAutoCancel(true)
        .setContentIntent(pi)
        .build()
      nm.notify(4201, notif)
    }
  }

  private val mainHandler = Handler(Looper.getMainLooper())
  private var windowManager: WindowManager? = null
  private var badgeRoot: LinearLayout? = null
  private var badgeCountText: TextView? = null
  private var badgeLabelText: TextView? = null
  private var badgeDotView: android.view.View? = null
  private var badgeParams: WindowManager.LayoutParams? = null
  private var activePlatform: String? = null

  private val lastSwipeTimeMs = mutableMapOf<String, Long>()
  private val lastItemIndex = mutableMapOf<String, Int>()
  private val lastIndexChangeMs = mutableMapOf<String, Long>()

  // Lightweight heartbeat guarantees side counter appears instantly when opening IG/YT/FB/Snap
  // and hides cleanly when returning to Home / WhatsApp / any other app.
  private val heartbeatRunnable = object : Runnable {
    override fun run() {
      val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
      if (pm?.isInteractive == true) {
        val rootPkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
        val settings = ReelTrackerStore.loadSettings(this@ReelAccessibilityService)
        val plat = ReelTrackerStore.platformForPackage(rootPkg)
        if (plat != null) {
          activePlatform = plat
          if (settings.floatingPillEnabled && canDrawOverlay(this@ReelAccessibilityService)) {
            val counts = ReelTrackerStore.getTodayCounts(this@ReelAccessibilityService)
            showOrUpdateBadge(plat, counts[plat] ?: 0, counts.values.sum())
          } else {
            hideOverlay()
          }
        } else if (rootPkg != null && rootPkg !in IGNORE_OVERLAY_PACKAGES) {
          activePlatform = null
          hideOverlay()
        }
      } else {
        hideOverlay()
      }
      mainHandler.postDelayed(this, HEARTBEAT_MS)
    }
  }

  override fun onServiceConnected() {
    super.onServiceConnected()
    instance = this
    windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    mainHandler.removeCallbacks(heartbeatRunnable)
    mainHandler.postDelayed(heartbeatRunnable, 600L)
  }

  override fun onUnbind(intent: Intent?): Boolean {
    mainHandler.removeCallbacks(heartbeatRunnable)
    hideOverlay()
    instance = null
    return super.onUnbind(intent)
  }

  override fun onDestroy() {
    mainHandler.removeCallbacks(heartbeatRunnable)
    hideOverlay()
    instance = null
    super.onDestroy()
  }

  override fun onInterrupt() {
    hideOverlay()
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    if (event == null) return
    val pkg = event.packageName?.toString() ?: return
    if (pkg in IGNORE_OVERLAY_PACKAGES) return

    val platform = ReelTrackerStore.platformForPackage(pkg)
    if (platform == null) {
      activePlatform = null
      mainHandler.post { hideOverlay() }
      return
    }

    activePlatform = platform
    val settings = ReelTrackerStore.loadSettings(this)

    // IMMEDIATELY show/update the sleek side badge on ANY window/content change inside IG/YT/FB/Snap
    if (settings.floatingPillEnabled && canDrawOverlay(this)) {
      if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || badgeRoot == null) {
        val counts = ReelTrackerStore.getTodayCounts(this)
        mainHandler.post { showOrUpdateBadge(platform, counts[platform] ?: 0, counts.values.sum()) }
      }
    } else {
      mainHandler.post { hideOverlay() }
    }

    if (event.eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED) return

    // Skip obvious non-reel interactions (chats, comments, search, seekbars, horizontal carousels)
    val cls = event.className?.toString()?.lowercase().orEmpty()
    if (cls.contains("horizontalscrollview") || cls.contains("seekbar") || cls.contains("tablayout")) return

    val dy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) abs(event.scrollDeltaY) else 0
    val dx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) abs(event.scrollDeltaX) else 0
    if (dx > 60 && dx > dy) return

    val fromIdx = event.fromIndex
    val toIdx = event.toIndex
    val indexChanged = fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx
    val verticalScroll = dy >= 180 || event.maxScrollY >= 300 || event.scrollY > 200
    if (!indexChanged && !verticalScroll) return

    // Ensure it is NOT a DM chat, comment drawer, or typing screen
    if (isInChatOrCommentBox(runCatching { rootInActiveWindow }.getOrNull(), 0)) return

    // Clean pager-like check: accept ViewPager/RecyclerView/List/Clips/Shorts/Opera/Reels
    val looksLikeScrollContainer =
      cls.contains("viewpager") ||
        cls.contains("recyclerview") ||
        cls.contains("listview") ||
        cls.contains("clips") ||
        cls.contains("reel") ||
        cls.contains("opera") ||
        cls.contains("shorts") ||
        cls.contains("spotlight") ||
        indexChanged

    if (!looksLikeScrollContainer) return

    // Anti-double-count debounce (650ms between swipes, ignore duplicate index echo)
    val now = System.currentTimeMillis()
    val prevMs = lastSwipeTimeMs[platform] ?: 0L
    if (now - prevMs < MIN_SWIPE_INTERVAL_MS) return

    if (toIdx >= 0) {
      val prevIdx = lastItemIndex[platform] ?: -99
      val prevIdxMs = lastIndexChangeMs[platform] ?: 0L
      if (toIdx == prevIdx && now - prevIdxMs < SAME_INDEX_COOLDOWN_MS) return
      lastItemIndex[platform] = toIdx
      lastIndexChangeMs[platform] = now
    }

    lastSwipeTimeMs[platform] = now
    val res = ReelTrackerStore.recordSwipe(this, platform)

    if (settings.floatingPillEnabled && canDrawOverlay(this)) {
      mainHandler.post { showOrUpdateBadge(platform, res.platformCount, res.todayTotal) }
    }
    if (res.alertTitle != null && res.alertBody != null) {
      sendNotification(this, res.alertTitle, res.alertBody)
    }
  }

  private fun isInChatOrCommentBox(node: AccessibilityNodeInfo?, depth: Int): Boolean {
    if (node == null || depth > 5) return false
    if (node.isEditable && node.isFocused) return true
    val id = node.viewIdResourceName?.lowercase().orEmpty()
    if (
      id.contains("direct_thread") ||
      id.contains("message_list") ||
      id.contains("comment_composer") ||
      id.contains("chat_input")
    ) return true
    val count = node.childCount.coerceAtMost(8)
    for (i in 0 until count) {
      if (isInChatOrCommentBox(node.getChild(i), depth + 1)) return true
    }
    return false
  }

  @SuppressLint("ClickableViewAccessibility")
  private fun ensureBadgeCreated() {
    if (badgeRoot != null) return
    val wm = windowManager ?: return

    val dot = android.view.View(this).apply {
      layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply { bottomMargin = dp(4) }
    }
    val countTv = TextView(this).apply {
      setTextColor(Color.parseColor("#111827"))
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      gravity = Gravity.CENTER
    }
    val lblTv = TextView(this).apply {
      setTextColor(Color.parseColor("#6B7280"))
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      gravity = Gravity.CENTER
    }

    val container = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER_HORIZONTAL
      setPadding(dp(11), dp(9), dp(11), dp(9))
      background = GradientDrawable().apply {
        setColor(Color.parseColor("#F5FFFFFF"))
        cornerRadii = floatArrayOf(
          dp(16).toFloat(), dp(16).toFloat(),
          dp(4).toFloat(), dp(4).toFloat(),
          dp(4).toFloat(), dp(4).toFloat(),
          dp(16).toFloat(), dp(16).toFloat()
        )
        setStroke(dp(1), Color.parseColor("#E5E7EB"))
      }
      elevation = dp(10).toFloat()
      addView(dot)
      addView(countTv)
      addView(lblTv)
    }

    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
      @Suppress("DEPRECATION")
      WindowManager.LayoutParams.TYPE_PHONE
    }

    val params = WindowManager.LayoutParams(
      WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.WRAP_CONTENT,
      type,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT
    ).apply {
      gravity = Gravity.CENTER_VERTICAL or Gravity.END
      x = 0
      y = -dp(40)
    }

    var startY = 0
    var touchY = 0f
    var moved = false
    container.setOnTouchListener { _, ev ->
      when (ev.action) {
        MotionEvent.ACTION_DOWN -> {
          startY = params.y; touchY = ev.rawY; moved = false; true
        }
        MotionEvent.ACTION_MOVE -> {
          val deltaY = (ev.rawY - touchY).toInt()
          if (abs(deltaY) > dp(6)) moved = true
          params.y = startY + deltaY
          runCatching { wm.updateViewLayout(container, params) }
          true
        }
        MotionEvent.ACTION_UP -> {
          if (!moved) {
            runCatching {
              startActivity(
                Intent(this, MainActivity::class.java).apply {
                  flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
              )
            }
          }
          true
        }
        else -> false
      }
    }

    runCatching {
      wm.addView(container, params)
      badgeRoot = container
      badgeDotView = dot
      badgeCountText = countTv
      badgeLabelText = lblTv
      badgeParams = params
    }
  }

  private fun showOrUpdateBadge(platform: String, platCount: Int, total: Int) {
    ensureBadgeCreated()
    val (tag, hex) = when (platform) {
      ReelTrackerStore.PLAT_IG -> "IG" to "#E1306C"
      ReelTrackerStore.PLAT_YT -> "YT" to "#EF4444"
      ReelTrackerStore.PLAT_FB -> "FB" to "#1877F2"
      else -> "SN" to "#F59E0B"
    }
    badgeDotView?.background = GradientDrawable().apply {
      shape = GradientDrawable.OVAL
      setColor(Color.parseColor(hex))
    }
    badgeCountText?.text = "$platCount"
    badgeLabelText?.text = "$tag·$total"
  }

  private fun hideOverlay() {
    val v = badgeRoot ?: return
    runCatching { windowManager?.removeView(v) }
    badgeRoot = null
    badgeDotView = null
    badgeCountText = null
    badgeLabelText = null
    badgeParams = null
  }

  private fun dp(v: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
}
