package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import com.example.ui.TamashaApp
import com.example.ui.theme.MyApplicationTheme
import com.example.util.TamashaNotificationHelper

class MainActivity : ComponentActivity() {
  private var notificationTargetUrl by mutableStateOf<String?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    TamashaNotificationHelper.ensureChannels(this)
    extractNotificationTarget(intent)

    setContent {
      val darkTheme = isSystemInDarkTheme()
      SideEffect {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !darkTheme
        controller.isAppearanceLightNavigationBars = !darkTheme
      }
      MyApplicationTheme(darkTheme = darkTheme) {
        TamashaApp(
          deepLinkUrl = notificationTargetUrl,
          onDeepLinkConsumed = { notificationTargetUrl = null },
        )
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    extractNotificationTarget(intent)
  }

  private fun extractNotificationTarget(intent: Intent?) {
    val rawUrl = intent?.getStringExtra(TamashaNotificationHelper.EXTRA_TARGET_URL)
    if (!rawUrl.isNullOrBlank()) {
      notificationTargetUrl = TamashaNotificationHelper.sanitizeTargetUrl(rawUrl)
      intent.removeExtra(TamashaNotificationHelper.EXTRA_TARGET_URL)
    }
  }
}
