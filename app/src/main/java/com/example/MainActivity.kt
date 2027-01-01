package com.example

import android.content.BroadcastReceiver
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
import androidx.lifecycle.lifecycleScope
import com.example.ui.TamashaApp
import com.example.ui.components.AppUpdateDialog
import com.example.ui.theme.MyApplicationTheme
import com.example.util.AppUpdateInfo
import com.example.util.AppUpdater
import com.example.util.TamashaNotificationHelper
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  private var notificationTargetUrl by mutableStateOf<String?>(null)
  private var availableUpdate by mutableStateOf<AppUpdateInfo?>(null)
  private var pendingUpdateDownloadId: Long? = null
  private var updateDownloadReceiver: BroadcastReceiver? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    TamashaNotificationHelper.ensureChannels(this)
    if (savedInstanceState == null) {
      extractNotificationTarget(intent)
    }

    updateDownloadReceiver =
      AppUpdater.registerDownloadReceiver(
        context = this,
        getPendingDownloadId = { pendingUpdateDownloadId },
        onHandled = { pendingUpdateDownloadId = null },
      )

    if (savedInstanceState == null) {
      lifecycleScope.launch {
        val update = AppUpdater.checkForUpdate()
        if (update != null) {
          availableUpdate = update
        }
      }
    }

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
          onCheckForUpdate = {
            lifecycleScope.launch {
              val update = AppUpdater.checkForUpdate()
              if (update != null) {
                availableUpdate = update
              } else {
                android.widget.Toast.makeText(
                    this@MainActivity,
                    getString(R.string.update_up_to_date_toast),
                    android.widget.Toast.LENGTH_SHORT,
                  )
                  .show()
              }
            }
          },
        )
        availableUpdate?.let { updateInfo ->
          AppUpdateDialog(
            updateInfo = updateInfo,
            onUpdateNow = {
              val downloadId = AppUpdater.startApkDownload(this@MainActivity, updateInfo)
              if (downloadId != null) {
                pendingUpdateDownloadId = downloadId
                availableUpdate = null
              }
            },
            onLater = { availableUpdate = null },
          )
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    extractNotificationTarget(intent)
  }

  override fun onDestroy() {
    updateDownloadReceiver?.let { receiver ->
      runCatching { unregisterReceiver(receiver) }
    }
    updateDownloadReceiver = null
    super.onDestroy()
  }

  private fun extractNotificationTarget(intent: Intent?) {
    val targetUrl = TamashaNotificationHelper.extractAndConsumeDeepLink(intent)
    if (!targetUrl.isNullOrBlank()) {
      notificationTargetUrl = targetUrl
      setIntent(intent)
    }
  }
}
