package com.example

import android.app.Application
import com.example.util.OneSignalManager
import com.example.util.TamashaNotificationHelper

class YouSeriesApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    TamashaNotificationHelper.ensureChannels(this)
    OneSignalManager.initialize(this)
  }
}
