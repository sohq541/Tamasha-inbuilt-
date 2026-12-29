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

  fun initialize(context: Context) {
    if (!initialized.compareAndSet(false, true)) return

    OneSignal.Debug.logLevel = LogLevel.WARN
    OneSignal.initWithContext(context.applicationContext, ONESIGNAL_APP_ID)

    OneSignal.Notifications.addClickListener(
      object : INotificationClickListener {
        override fun onClick(event: INotificationClickEvent) {
          val resolvedUrl = extractTargetUrl(event)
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
  ): String? {
    // 1. Prioritize explicit additionalData URLs (targetUrl, url, launchUrl, nested data.url, etc.)
    val fromData = TamashaNotificationHelper.extractTargetUrlFromJson(additionalData)
    if (!fromData.isNullOrBlank()) return fromData

    // 2. Fall back to OneSignal's launchURL property
    return TamashaNotificationHelper.resolveTrustedTargetUrlOrNull(launchUrl)
  }

  private fun extractTargetUrl(event: INotificationClickEvent): String? {
    return extractTargetUrlFromValues(
      launchUrl = event.notification.launchURL,
      additionalData = event.notification.additionalData,
    )
  }
}
