package com.example.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.ui.WebViewViewModel
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject

object TamashaNotificationHelper {
  const val CHANNEL_UPDATES = "tamasha_updates"
  const val CHANNEL_DOWNLOADS = "tamasha_downloads"
  const val EXTRA_TARGET_URL = "extra_target_url"

  private val notificationIdCounter = AtomicInteger(1001)

  fun ensureChannels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

    val updatesChannel =
      NotificationChannel(
          CHANNEL_UPDATES,
          context.getString(R.string.notification_channel_updates_name),
          NotificationManager.IMPORTANCE_HIGH,
        )
        .apply {
          description = context.getString(R.string.notification_channel_updates_desc)
          enableVibration(true)
        }

    val downloadsChannel =
      NotificationChannel(
          CHANNEL_DOWNLOADS,
          context.getString(R.string.notification_channel_downloads_name),
          NotificationManager.IMPORTANCE_DEFAULT,
        )
        .apply {
          description = context.getString(R.string.notification_channel_downloads_desc)
        }

    manager.createNotificationChannels(listOf(updatesChannel, downloadsChannel))
  }

  fun hasNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
  }

  val DEEP_LINK_KEYS =
    listOf(
      EXTRA_TARGET_URL,
      "targetUrl",
      "target_url",
      "launchURL",
      "launchUrl",
      "launch_url",
      "url",
      "deepLink",
      "deep_link",
      "link",
      "redirect",
      "chat_url",
      "video_url",
    )

  private val JSON_PAYLOAD_KEYS =
    listOf(
      "custom",
      "onesignalData",
      "onesignalCustom",
      "onesignal_data",
      "additionalData",
      "additional_data",
      "data",
      "payload",
    )

  fun resolveTrustedTargetUrlOrNull(rawUrl: String?): String? {
    if (rawUrl.isNullOrBlank()) return null
    val trimmed = rawUrl.trim()
    if (trimmed.equals("null", ignoreCase = true) || trimmed.equals("undefined", ignoreCase = true)) {
      return null
    }
    val candidate =
      when {
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("/") -> WebViewViewModel.HOME_URL.trimEnd('/') + trimmed
        trimmed.startsWith("?") -> WebViewViewModel.HOME_URL.trimEnd('/') + "/" + trimmed
        else -> trimmed
      }
    val parsed = runCatching { Uri.parse(candidate) }.getOrNull() ?: return null
    val scheme = parsed.scheme?.lowercase()
    val host = parsed.host?.lowercase().orEmpty()
    val isTrusted =
      scheme == "https" &&
        (host == WebViewViewModel.ALLOWED_HOST_SUFFIX ||
          host.endsWith(".${WebViewViewModel.ALLOWED_HOST_SUFFIX}"))
    return if (isTrusted) candidate else null
  }

  fun sanitizeTargetUrl(rawUrl: String?): String {
    return resolveTrustedTargetUrlOrNull(rawUrl) ?: WebViewViewModel.HOME_URL
  }

  fun extractTargetUrlFromJson(json: JSONObject?): String? {
    if (json == null) return null

    // 1. Check standard URL keys directly on this object
    for (key in DEEP_LINK_KEYS) {
      if (!json.has(key) || json.isNull(key)) continue
      val value = json.optString(key, "").trim()
      if (value.isNotEmpty() && !value.equals("null", ignoreCase = true)) {
        val resolved = resolveTrustedTargetUrlOrNull(value)
        if (resolved != null) return resolved
      }
    }

    // 2. Check OneSignal compact "u" (launchURL) and "a" (additionalData) keys
    if (json.has("u") && !json.isNull("u")) {
      val launchFromCustom = json.optString("u", "").trim()
      val resolved = resolveTrustedTargetUrlOrNull(launchFromCustom)
      if (resolved != null) return resolved
    }
    if (json.has("a") && !json.isNull("a")) {
      val nestedA =
        json.optJSONObject("a")
          ?: runCatching { JSONObject(json.optString("a", "")) }.getOrNull()
      val resolved = extractTargetUrlFromJson(nestedA)
      if (resolved != null) return resolved
    }

    // 3. Check nested JSON payload containers (e.g. additionalData.url, custom.a.url, data.url)
    for (containerKey in JSON_PAYLOAD_KEYS) {
      if (!json.has(containerKey) || json.isNull(containerKey)) continue
      val nestedObj =
        json.optJSONObject(containerKey)
          ?: runCatching { JSONObject(json.optString(containerKey, "")) }.getOrNull()
      val resolved = extractTargetUrlFromJson(nestedObj)
      if (resolved != null) return resolved
    }
    return null
  }

  /**
   * Reads any notification deep-link URL from an Intent (direct extras, OneSignal "custom" JSON,
   * FCM extras, or Intent.data) and immediately clears the consumed extras and data URI so screen
   * rotations or reopening the app never reload the stale notification page.
   */
  fun extractAndConsumeDeepLink(intent: Intent?): String? {
    if (intent == null) return null
    var resolvedUrl: String? = null

    val extras = intent.extras
    if (extras != null) {
      for (key in DEEP_LINK_KEYS) {
        if (extras.containsKey(key)) {
          val candidate = extras.getString(key)
          if (resolvedUrl == null) {
            resolvedUrl = resolveTrustedTargetUrlOrNull(candidate)
          }
          intent.removeExtra(key)
        }
      }

      for (jsonKey in JSON_PAYLOAD_KEYS) {
        if (extras.containsKey(jsonKey)) {
          val rawJson = extras.getString(jsonKey)
          if (resolvedUrl == null && !rawJson.isNullOrBlank()) {
            val parsed = runCatching { JSONObject(rawJson) }.getOrNull()
            resolvedUrl = extractTargetUrlFromJson(parsed)
          }
          intent.removeExtra(jsonKey)
        }
      }
    }

    val dataUriString = intent.dataString
    if (!dataUriString.isNullOrBlank()) {
      if (resolvedUrl == null) {
        resolvedUrl = resolveTrustedTargetUrlOrNull(dataUriString)
      }
      intent.data = null
    }

    return resolvedUrl
  }

  fun showUpdateNotification(
    context: Context,
    title: String,
    body: String,
    targetUrl: String? = null,
  ): Boolean {
    ensureChannels(context)
    if (!hasNotificationPermission(context)) return false

    val safeUrl = sanitizeTargetUrl(targetUrl)
    val tapIntent =
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(EXTRA_TARGET_URL, safeUrl)
      }

    val notificationId = notificationIdCounter.incrementAndGet()
    val pendingIntent =
      PendingIntent.getActivity(
        context,
        notificationId,
        tapIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val notification =
      NotificationCompat.Builder(context, CHANNEL_UPDATES)
        .setSmallIcon(R.drawable.ic_stat_tamasha)
        .setColor(ContextCompat.getColor(context, R.color.tamasha_crimson))
        .setContentTitle(title.ifBlank { context.getString(R.string.app_name) })
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setAutoCancel(true)
        .setContentIntent(pendingIntent)
        .build()

    return try {
      NotificationManagerCompat.from(context).notify(notificationId, notification)
      true
    } catch (_: SecurityException) {
      false
    }
  }

  fun showDownloadCompleteNotification(
    context: Context,
    fileName: String,
    fileUri: Uri?,
    mimeType: String?,
    folderLabel: String = "Downloads",
  ) {
    ensureChannels(context)
    if (!hasNotificationPermission(context)) return

    val openIntent =
      if (fileUri != null) {
        Intent(Intent.ACTION_VIEW).apply {
          setDataAndType(fileUri, mimeType ?: "*/*")
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      } else {
        Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      }

    val notificationId = notificationIdCounter.incrementAndGet()
    val pendingIntent =
      PendingIntent.getActivity(
        context,
        notificationId,
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val notification =
      NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
        .setSmallIcon(android.R.drawable.stat_sys_download_done)
        .setContentTitle(context.getString(R.string.download_notification_title))
        .setContentText(context.getString(R.string.download_notification_body, fileName, folderLabel))
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setAutoCancel(true)
        .setContentIntent(pendingIntent)
        .build()

    try {
      NotificationManagerCompat.from(context).notify(notificationId, notification)
    } catch (_: SecurityException) {
      // Permission revoked concurrently
    }
  }
}
