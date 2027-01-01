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
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class ReelAccessibilityService : AccessibilityService() {

  companion object {
    const val CHANNEL_ID = "thumbpulse_alerts"
    private const val MIN_SWIPE_INTERVAL_MS = 850L
    private const val SAME_INDEX_COOLDOWN_MS = 2500L

    private var instance: ReelAccessibilityService? = null

    fun refreshOverlayFromModule(context: Context) {
      val svc = instance ?: return
      val settings = ReelTrackerStore.loadSettings(context)
      if (!settings.floatingPillEnabled || !canDrawOverlay(context)) {
        svc.mainHandler.post { svc.hideOverlay() }
      }
    }

    fun showTestAlert(context: Context, res: SwipeResult) {
      val svc = instance
      if (svc != null) {
        svc.mainHandler.post { svc.updateOverlayText(res.platform, res.platformCount, res.todayTotal) }
      }
      sendNotification(
        context,
        res.alertTitle ?: "ThumbPulse Test Alert",
        res.alertBody ?: "Tracking ready! Today: ${res.todayTotal} reels · Streak: ${res.currentStreak}"
      )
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
        val ch = NotificationChannel(
          CHANNEL_ID,
          "Doomscroll Limit Alerts",
          NotificationManager.IMPORTANCE_HIGH
        ).apply {
          description = "Reality-check alerts when you hit your daily Reels/Shorts/Spotlight limit."
        }
        nm.createNotificationChannel(ch)
      }
      val openIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
      }
      val pi = PendingIntent.getActivity(
        context,
        0,
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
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
  private var overlayView: TextView? = null
  private var overlayParams: WindowManager.LayoutParams? = null
  private var currentActivePlatform: String? = null

  private val lastSwipeTimeMs = mutableMapOf<String, Long>()
  private val lastItemIndex = mutableMapOf<String, Int>()
  private val lastIndexChangeMs = mutableMapOf<String, Long>()

  override fun onServiceConnected() {
    super.onServiceConnected()
    instance = this
    windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
  }

  override fun onUnbind(intent: Intent?): Boolean {
    hideOverlay()
    instance = null
    return super.onUnbind(intent)
  }

  override fun onDestroy() {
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
    val platform = when (pkg) {
      ReelTrackerStore.PKG_INSTAGRAM -> ReelTrackerStore.PLAT_IG
      ReelTrackerStore.PKG_YOUTUBE -> ReelTrackerStore.PLAT_YT
      ReelTrackerStore.PKG_SNAPCHAT -> ReelTrackerStore.PLAT_SNAP
      else -> {
        if (currentActivePlatform != null) {
          currentActivePlatform = null
          mainHandler.post { hideOverlay() }
        }
        return
      }
    }

    currentActivePlatform = platform
    val settings = ReelTrackerStore.loadSettings(this)

    // Keep floating pill updated when inside a tracked app
    if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
      val counts = ReelTrackerStore.getTodayCounts(this)
      val tot = counts.values.sum()
      val platCnt = counts[platform] ?: 0
      if (settings.floatingPillEnabled && canDrawOverlay(this)) {
        mainHandler.post { updateOverlayText(platform, platCnt, tot) }
      } else {
        mainHandler.post { hideOverlay() }
      }
    }

    if (event.eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED) return
    if (!looksLikeShortFormSwipe(event, platform)) return

    val now = System.currentTimeMillis()
    val prevMs = lastSwipeTimeMs[platform] ?: 0L
    if (now - prevMs < MIN_SWIPE_INTERVAL_MS) return

    val toIdx = event.toIndex
    val fromIdx = event.fromIndex
    val idxKey = "$fromIdx->$toIdx"
    if (fromIdx >= 0 && toIdx >= 0) {
      val prevIdx = lastItemIndex[platform] ?: -99
      val prevIdxMs = lastIndexChangeMs[platform] ?: 0L
      if (toIdx == prevIdx && now - prevIdxMs < SAME_INDEX_COOLDOWN_MS) return
      lastItemIndex[platform] = toIdx
      lastIndexChangeMs[platform] = now
    }

    // Require non-empty scroll signature (index advance OR meaningful vertical scroll)
    val indexMoved = fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx
    val verticalDelta = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) kotlin.math.abs(event.scrollDeltaY) else 0
    val bigVerticalScroll = event.maxScrollY > 200 || verticalDelta > 180 || event.scrollY > 0
    if (!indexMoved && !bigVerticalScroll) {
      return
    }
    // Avoid counting tiny horizontal swipes (e.g. stories left/right)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val dx = kotlin.math.abs(event.scrollDeltaX)
      if (dx > 80 && dx > verticalDelta) return
    }
    // Extra safety: ignore empty/duplicate signature when class isn't a pager/list
    val cls = event.className?.toString()?.lowercase().orEmpty()
    if (cls.contains("horizontalscrollview") || cls.contains("seekbar") || cls.contains("tablayout")) return
    if (idxKey == "-1->-1" && !bigVerticalScroll) return

    lastSwipeTimeMs[platform] = now
    val res = ReelTrackerStore.recordSwipe(this, platform)

    if (settings.floatingPillEnabled && canDrawOverlay(this)) {
      mainHandler.post { updateOverlayText(platform, res.platformCount, res.todayTotal) }
    }
    if (res.alertTitle != null && res.alertBody != null) {
      sendNotification(this, res.alertTitle, res.alertBody)
    }
  }

  private fun looksLikeShortFormSwipe(event: AccessibilityEvent, platform: String): Boolean {
    val cls = event.className?.toString()?.lowercase().orEmpty()
    val isPagerLike = cls.contains("viewpager") ||
      cls.contains("recyclerview") ||
      cls.contains("clips") ||
      cls.contains("reel") ||
      cls.contains("opera") ||
      cls.contains("spotlight")

    // Fast path: check event source bounds height >= 60% of screen height (full-screen vertical video!)
    val dm = resources.displayMetrics
    val screenH = dm.heightPixels.coerceAtLeast(1)
    val rect = Rect()
    val sourceTallEnough = runCatching {
      val src = event.source
      if (src != null) {
        src.getBoundsInScreen(rect)
        rect.height() >= screenH * 0.58 && rect.width() >= dm.widthPixels * 0.65
      } else false
    }.getOrDefault(false)

    // Inspect active window viewIds to distinguish Reels/Shorts/Spotlight from DMs, comments & normal feed
    val root = runCatching { rootInActiveWindow }.getOrNull()
    val idSignals = if (root != null) scanWindowSignals(root, platform, 0) else SignalResult()

    if (idSignals.isCommentOrChat) return false
    if (idSignals.matchedShortForm) return true
    return isPagerLike && sourceTallEnough && !idSignals.isCommentOrChat
  }

  private data class SignalResult(
    val matchedShortForm: Boolean = false,
    val isCommentOrChat: Boolean = false
  )

  private fun scanWindowSignals(node: AccessibilityNodeInfo?, platform: String, depth: Int): SignalResult {
    if (node == null || depth > 7) return SignalResult()
    val id = node.viewIdResourceName?.lowercase().orEmpty()

    val isChatOrComments = id.contains("comment") ||
      id.contains("direct_thread") ||
      id.contains("composer") ||
      id.contains("message_list") ||
      id.contains("chat_input") ||
      id.contains("search_edit") ||
      (node.isEditable && node.isFocused)

    if (isChatOrComments) return SignalResult(isCommentOrChat = true)

    val matched = when (platform) {
      ReelTrackerStore.PLAT_IG ->
        id.contains("clips_viewer") ||
          id.contains("clips_video") ||
          id.contains("clips_media") ||
          id.contains("reel_viewer") ||
          id.contains("clips_swipe")
      ReelTrackerStore.PLAT_YT ->
        id.contains("reel_recycler") ||
          id.contains("reel_player") ||
          id.contains("reel_watch") ||
          id.contains("shorts_player")
      ReelTrackerStore.PLAT_SNAP ->
        id.contains("spotlight") ||
          id.contains("opera_") ||
          id.contains("vertical_pager") ||
          id.contains("snap_player")
      else -> false
    }
    if (matched) return SignalResult(matchedShortForm = true)

    val maxKids = node.childCount.coerceAtMost(12)
    var sawShort = false
    for (i in 0 until maxKids) {
      val r = scanWindowSignals(node.getChild(i), platform, depth + 1)
      if (r.isCommentOrChat) return SignalResult(isCommentOrChat = true)
      if (r.matchedShortForm) sawShort = true
    }
    return SignalResult(matchedShortForm = sawShort)
  }

  @SuppressLint("ClickableViewAccessibility")
  private fun ensureOverlayCreated() {
    if (overlayView != null) return
    val wm = windowManager ?: return

    val pill = TextView(this).apply {
      setTextColor(Color.WHITE)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      setPadding(dp(12), dp(6), dp(12), dp(6))
      background = GradientDrawable().apply {
        setColor(Color.parseColor("#DD0F172A"))
        cornerRadius = dp(999).toFloat()
        setStroke(dp(1), Color.parseColor("#662DD4BF"))
      }
      elevation = dp(8).toFloat()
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
      gravity = Gravity.TOP or Gravity.END
      x = dp(12)
      y = dp(96)
    }

    var startX = 0
    var startY = 0
    var touchX = 0f
    var touchY = 0f
    pill.setOnTouchListener { _, ev ->
      when (ev.action) {
        MotionEvent.ACTION_DOWN -> {
          startX = params.x; startY = params.y
          touchX = ev.rawX; touchY = ev.rawY
          true
        }
        MotionEvent.ACTION_MOVE -> {
          params.x = startX - (ev.rawX - touchX).toInt()
          params.y = startY + (ev.rawY - touchY).toInt()
          runCatching { wm.updateViewLayout(pill, params) }
          true
        }
        else -> false
      }
    }

    runCatching {
      wm.addView(pill, params)
      overlayView = pill
      overlayParams = params
    }
  }

  private fun updateOverlayText(platform: String, platCount: Int, total: Int) {
    ensureOverlayCreated()
    val tag = when (platform) {
      ReelTrackerStore.PLAT_IG -> "IG"
      ReelTrackerStore.PLAT_YT -> "YT"
      else -> "SNAP"
    }
    overlayView?.text = "● $platCount $tag · $total today"
  }

  private fun hideOverlay() {
    val v = overlayView ?: return
    runCatching { windowManager?.removeView(v) }
    overlayView = null
    overlayParams = null
  }

  private fun dp(v: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
}
