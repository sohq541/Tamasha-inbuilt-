package com.example.util

import android.content.Context
import android.util.Log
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
  private const val TAG = "YouSeriesDeepLink"

  private val initialized = AtomicBoolean(false)
  private val _pendingDeepLinkUrl = MutableStateFlow<String?>(null)
  val pendingDeepLinkUrl: StateFlow<String?> = _pendingDeepLinkUrl.asStateFlow()

  fun initialize(context: Context) {
    if (!initialized.compareAndSet(false, true)) return

    OneSignal.Debug.logLevel = LogLevel.WARN
    OneSignal.initWithContext(context.applicationContext, ONESIGNAL_APP_ID)

    OneSignal.Notifications.addClickListener(
      object : INotificationClickListener {
        override fun onClick(event: INotificationClickEvent) {
          val resolvedUrl = extractTargetUrl(event)
          val dataKeys =
            event.notification.additionalData?.keys()?.asSequence()?.toList()?.joinToString(",")
              ?: "none"
          Log.d(
            TAG,
            "Notification clicked: resolved=${resolvedUrl != null} hasLaunchUrl=${!event.notification.launchURL.isNullOrBlank()} hasResultUrl=${!event.result.url.isNullOrBlank()} groupedCount=${event.notification.groupedNotifications?.size ?: 0} dataKeys=[$dataKeys]",
          )
          if (!resolvedUrl.isNullOrBlank()) {
            _pendingDeepLinkUrl.value = resolvedUrl
          }
        }
      }
    )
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

  internal fun extractTargetUrlFromValues(
    launchUrl: String?,
    additionalData: JSONObject?,
    resultUrl: String? = null,
    rawPayload: String? = null,
  ): String? {
    var homeFallback: String? = null

    fun consider(candidate: String?): String? {
      if (candidate.isNullOrBlank()) return null
      if (!TamashaNotificationHelper.isHomeUrl(candidate)) return candidate
      if (homeFallback == null) homeFallback = candidate
      return null
    }

    // 1. Prioritize explicit additionalData URLs (targetUrl, url, launchUrl, nested data.url, etc.)
    consider(TamashaNotificationHelper.extractTargetUrlFromJson(additionalData))?.let { return it }

    // 2. Check OneSignal click result url
    consider(TamashaNotificationHelper.resolveTrustedTargetUrlOrNull(resultUrl))?.let { return it }

    // 3. Check OneSignal notification launchURL property
    consider(TamashaNotificationHelper.resolveTrustedTargetUrlOrNull(launchUrl))?.let { return it }

    // 4. Fall back to raw FCM/OneSignal JSON payload (custom.u, custom.a, etc.)
    if (!rawPayload.isNullOrBlank()) {
      val parsed = runCatching { JSONObject(rawPayload) }.getOrNull()
      consider(TamashaNotificationHelper.extractTargetUrlFromJson(parsed))?.let { return it }
    }

    return homeFallback
  }

  private fun extractTargetUrl(event: INotificationClickEvent): String? {
    var homeFallback: String? = null

    fun consider(candidate: String?): String? {
      if (candidate.isNullOrBlank()) return null
      if (!TamashaNotificationHelper.isHomeUrl(candidate)) return candidate
      if (homeFallback == null) homeFallback = candidate
      return null
    }

    val notification = event.notification
    consider(
      extractTargetUrlFromValues(
        launchUrl = notification.launchURL,
        additionalData = notification.additionalData,
        resultUrl = event.result.url,
        rawPayload = notification.rawPayload,
      )
    )?.let { return it }

    // When OneSignal stacks multiple chat notifications into a summary, inspect child notifications
    val grouped = notification.groupedNotifications.orEmpty()
    for (child in grouped) {
      consider(
        extractTargetUrlFromValues(
          launchUrl = child.launchURL,
          additionalData = child.additionalData,
          resultUrl = null,
          rawPayload = child.rawPayload,
        )
      )?.let { return it }
    }

    return homeFallback
  }
}
