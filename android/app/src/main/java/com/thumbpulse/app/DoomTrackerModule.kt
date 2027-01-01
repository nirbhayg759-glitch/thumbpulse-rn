package com.thumbpulse.app

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod

class DoomTrackerModule(private val ctx: ReactApplicationContext) : ReactContextBaseJavaModule(ctx) {

  override fun getName(): String = "DoomTrackerModule"

  private fun isAccessibilityEnabled(): Boolean {
    val expected = ComponentName(ctx, ReelAccessibilityService::class.java).flattenToString()
    val enabled = Settings.Secure.getString(
      ctx.contentResolver,
      Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    val splitter = TextUtils.SimpleStringSplitter(':')
    splitter.setString(enabled)
    while (splitter.hasNext()) {
      if (splitter.next().equals(expected, ignoreCase = true)) return true
    }
    return false
  }

  private fun areNotificationsEnabled(): Boolean {
    val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    return nm.areNotificationsEnabled()
  }

  @ReactMethod
  fun getPermissionStatus(promise: Promise) {
    val map = Arguments.createMap().apply {
      putBoolean("usageAccess", UsageStatsHelper.hasUsageAccess(ctx))
      putBoolean("accessibility", isAccessibilityEnabled())
      putBoolean("overlay", ReelAccessibilityService.canDrawOverlay(ctx))
      putBoolean("notifications", areNotificationsEnabled())
    }
    promise.resolve(map)
  }

  @ReactMethod
  fun openUsageAccessSettings(promise: Promise) {
    runCatching {
      val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      ctx.startActivity(intent)
      promise.resolve(true)
    }.onFailure { promise.reject("OPEN_ERR", it) }
  }

  @ReactMethod
  fun openAccessibilitySettings(promise: Promise) {
    runCatching {
      val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      ctx.startActivity(intent)
      promise.resolve(true)
    }.onFailure { promise.reject("OPEN_ERR", it) }
  }

  @ReactMethod
  fun openOverlaySettings(promise: Promise) {
    runCatching {
      val intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${ctx.packageName}")
      ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
      ctx.startActivity(intent)
      promise.resolve(true)
    }.onFailure { promise.reject("OPEN_ERR", it) }
  }

  @ReactMethod
  fun openNotificationSettings(promise: Promise) {
    runCatching {
      val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
          putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
        }
      } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
      }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
      ctx.startActivity(intent)
      promise.resolve(true)
    }.onFailure { promise.reject("OPEN_ERR", it) }
  }

  @ReactMethod
  fun openAppBatterySettings(promise: Promise) {
    runCatching {
      val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${ctx.packageName}")
      ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
      ctx.startActivity(intent)
      promise.resolve(true)
    }.onFailure { promise.reject("OPEN_ERR", it) }
  }

  @ReactMethod
  fun getDashboardData(promise: Promise) {
    Thread {
      runCatching {
        val usage = UsageStatsHelper.readUsageJson(ctx)
        val dashboard = ReelTrackerStore.buildDashboardJson(ctx, usage)
        promise.resolve(dashboard.toString())
      }.onFailure { e ->
        promise.reject("STATS_ERR", e)
      }
    }.start()
  }

  @ReactMethod
  fun saveSettings(settingsJson: String, promise: Promise) {
    runCatching {
      ReelTrackerStore.saveSettings(ctx, settingsJson)
      ReelAccessibilityService.refreshOverlayFromModule(ctx)
      promise.resolve(true)
    }.onFailure { promise.reject("SAVE_ERR", it) }
  }

  @ReactMethod
  fun recordTestSwipe(platform: String, promise: Promise) {
    runCatching {
      val safePlat = if (platform in ReelTrackerStore.ALL_PLATFORMS) platform else ReelTrackerStore.PLAT_IG
      val res = ReelTrackerStore.recordSwipe(ctx, safePlat)
      ReelAccessibilityService.showTestAlert(ctx, res)
      promise.resolve(res.todayTotal)
    }.onFailure { promise.reject("TEST_ERR", it) }
  }

  @ReactMethod
  fun resetToday(promise: Promise) {
    runCatching {
      ReelTrackerStore.resetToday(ctx)
      promise.resolve(true)
    }.onFailure { promise.reject("RESET_ERR", it) }
  }
}
