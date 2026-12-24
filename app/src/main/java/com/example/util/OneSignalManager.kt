package com.example.util

import android.content.Context
import com.onesignal.OneSignal
import com.onesignal.debug.LogLevel
import com.onesignal.notifications.INotificationClickEvent
import com.onesignal.notifications.INotificationClickListener
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

object OneSignalManager {
  const val ONESIGNAL_APP_ID = "4effaca8-c7ef-4957-a6fc-1039b749f99c"

  private val initialized = AtomicBoolean(false)
  private val _pendingDeepLinkUrl = MutableStateFlow<String?>(null)
  val pendingDeepLinkUrl: StateFlow<String?> = _pendingDeepLinkUrl.asStateFlow()

  private val DEEP_LINK_KEYS =
    listOf(
      "url",
      "targetUrl",
      "target_url",
      "launchURL",
      "launch_url",
      "deepLink",
      "deep_link",
      "link",
      "redirect",
      "chat_url",
      "video_url",
    )

  fun initialize(context: Context) {
    if (!initialized.compareAndSet(false, true)) return

    OneSignal.Debug.logLevel = LogLevel.WARN
    OneSignal.initWithContext(context.applicationContext, ONESIGNAL_APP_ID)

    OneSignal.Notifications.addClickListener(
      object : INotificationClickListener {
        override fun onClick(event: INotificationClickEvent) {
          val rawTargetUrl = extractTargetUrl(event)
          if (!rawTargetUrl.isNullOrBlank()) {
            _pendingDeepLinkUrl.value = TamashaNotificationHelper.sanitizeTargetUrl(rawTargetUrl)
          }
        }
      }
    )

    // Opt in silently only when permission is granted and not already opted in
    if (TamashaNotificationHelper.hasNotificationPermission(context)) {
      runCatching {
        if (!OneSignal.User.pushSubscription.optedIn) {
          OneSignal.User.pushSubscription.optIn()
        }
      }
    }
  }

  fun login(externalId: String) {
    val cleanId = externalId.trim()
    if (cleanId.isEmpty() || !initialized.get()) return
    runCatching { OneSignal.login(cleanId) }
  }

  fun logout() {
    if (!initialized.get()) return
    runCatching { OneSignal.logout() }
  }

  fun onNotificationPermissionGranted() {
    if (!initialized.get()) return
    runCatching {
      if (!OneSignal.User.pushSubscription.optedIn) {
        OneSignal.User.pushSubscription.optIn()
      }
    }
  }

  fun consumeDeepLinkUrl() {
    _pendingDeepLinkUrl.value = null
  }

  private fun extractTargetUrl(event: INotificationClickEvent): String? {
    val data: JSONObject? = event.notification.additionalData
    val explicitTarget = data?.optString("targetUrl", "")?.trim()
    if (!explicitTarget.isNullOrEmpty()) return explicitTarget

    val launchUrl = event.notification.launchURL?.trim()
    if (!launchUrl.isNullOrEmpty()) return launchUrl

    if (data == null) return null
    for (key in DEEP_LINK_KEYS) {
      val value = data.optString(key, "").trim()
      if (value.isNotEmpty()) return value
    }
    return null
  }
}
