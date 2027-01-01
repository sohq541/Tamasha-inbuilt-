package com.example

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.example.util.AppIconManager
import com.example.util.AppIconOption
import com.example.util.TamashaWebScripts
import com.example.util.YouSeriesAppIconBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppIconManagerTest {

  @Test
  fun setAppIcon_switchesActivityAliasAndPersistsPreference() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pm = context.packageManager

    assertEquals(AppIconOption.DEFAULT.key, AppIconManager.getCurrentAppIcon(context))
    assertTrue(AppIconManager.setAppIcon(context, "royal_gold"))
    assertEquals("royal_gold", AppIconManager.getCurrentAppIcon(context))

    assertEquals(
      PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
      pm.getComponentEnabledSetting(ComponentName(context.packageName, "com.example.IconRoyalGold")),
    )
    assertEquals(
      PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
      pm.getComponentEnabledSetting(ComponentName(context.packageName, "com.example.IconDefault")),
    )
    assertEquals(
      PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
      pm.getComponentEnabledSetting(
        ComponentName(context.packageName, "com.example.IconObsidianGold")
      ),
    )

    assertFalse(AppIconManager.setAppIcon(context, "unknown_icon"))
    assertEquals("royal_gold", AppIconManager.getCurrentAppIcon(context))
  }

  @Test
  fun bridge_enforcesTokenAndTrustCheck() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val bridge =
      YouSeriesAppIconBridge(
        context = context,
        bridgeToken = "secret-token",
        isCurrentPageTrusted = { true },
        onIconChanged = {},
        onOpenPicker = {},
      )

    assertFalse(bridge.setAppIcon("wrong-token", "obsidian_gold"))
    assertEquals("default", bridge.getCurrentAppIcon("wrong-token"))

    assertTrue(bridge.setAppIcon("secret-token", "obsidian_gold"))
    assertEquals("obsidian_gold", bridge.getCurrentAppIcon("secret-token"))

    val js = TamashaWebScripts.buildAppIconBridgeJs("secret-token")
    assertTrue(js.contains("window.YouSeriesAppIcon"))
    assertTrue(js.contains("setAppIcon"))
    assertTrue(js.contains("getCurrentAppIcon"))
  }

  @Test
  fun manifest_containsAllFiveLauncherAliases() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pm = context.packageManager
    val expectedAliases =
      listOf(
        "com.example.IconDefault",
        "com.example.IconRoyalGold",
        "com.example.IconObsidianGold",
        "com.example.IconRoseCrimson",
        "com.example.IconThrowback",
      )
    val pkgInfo =
      pm.getPackageInfo(
        context.packageName,
        PackageManager.GET_ACTIVITIES or PackageManager.MATCH_DISABLED_COMPONENTS,
      )
    val activityNames = pkgInfo.activities?.map { it.name }?.toSet().orEmpty()
    for (alias in expectedAliases) {
      assertTrue("Missing alias $alias in manifest", activityNames.contains(alias))
    }
  }
}
