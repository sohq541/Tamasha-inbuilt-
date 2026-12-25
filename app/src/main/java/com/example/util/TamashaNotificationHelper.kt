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

  fun sanitizeTargetUrl(rawUrl: String?): String {
    if (rawUrl.isNullOrBlank()) return WebViewViewModel.HOME_URL
    val trimmed = rawUrl.trim()
    val candidate =
      if (trimmed.startsWith("/")) {
        WebViewViewModel.HOME_URL.trimEnd('/') + trimmed
      } else {
        trimmed
      }
    val parsed = runCatching { Uri.parse(candidate) }.getOrNull() ?: return WebViewViewModel.HOME_URL
    val scheme = parsed.scheme?.lowercase()
    val host = parsed.host?.lowercase().orEmpty()
    val isTrusted =
      scheme == "https" &&
        (host == WebViewViewModel.ALLOWED_HOST_SUFFIX ||
          host.endsWith(".${WebViewViewModel.ALLOWED_HOST_SUFFIX}"))
    return if (isTrusted) candidate else WebViewViewModel.HOME_URL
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
