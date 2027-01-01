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

    // Default must strictly be false for YouSeries+ status.
    assertFalse(AppIconManager.isYouSeriesPlus(context))
    assertEquals(AppIconOption.DEFAULT.key, AppIconManager.getCurrentAppIcon(context))
    // Non-default icons are rejected while not YouSeries+.
    assertFalse(AppIconManager.setAppIcon(context, "royal_gold"))
    assertEquals(AppIconOption.DEFAULT.key, AppIconManager.getCurrentAppIcon(context))

    AppIconManager.setYouSeriesPlusStatus(context, true)
    assertTrue(AppIconManager.isYouSeriesPlus(context))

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

    // Reverting to default is always permitted even if YouSeries+ expires.
    AppIconManager.setYouSeriesPlusStatus(context, false)
    assertTrue(AppIconManager.setAppIcon(context, "default"))
    assertEquals("default", AppIconManager.getCurrentAppIcon(context))
  }

  @Test
  fun bridge_enforcesTokenTrustAndPlusGating() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    var pickerOpenedCount = 0
    var plusRequiredCount = 0
    val bridge =
      YouSeriesAppIconBridge(
        context = context,
        bridgeToken = "secret-token",
        isCurrentPageTrusted = { true },
        onIconChanged = {},
        onOpenPicker = { pickerOpenedCount++ },
        onPlusRequired = { plusRequiredCount++ },
      )

    // Invalid token rejected everywhere.
    bridge.setYouSeriesPlusStatus("wrong-token", true)
    assertFalse(AppIconManager.isYouSeriesPlus(context))
    assertFalse(bridge.isYouSeriesPlus("wrong-token"))
    assertFalse(bridge.setAppIcon("wrong-token", "obsidian_gold"))
    assertEquals("default", bridge.getCurrentAppIcon("wrong-token"))

    // Non-Plus user blocked from custom icons and picker dialog.
    assertFalse(bridge.setAppIcon("secret-token", "obsidian_gold"))
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    assertEquals(1, plusRequiredCount)
    assertEquals(0, pickerOpenedCount)

    bridge.openIconPicker("secret-token")
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    assertEquals(2, plusRequiredCount)
    assertEquals(0, pickerOpenedCount)

    // Plus user allowed to open picker and switch custom icons.
    bridge.setYouSeriesPlusStatus("secret-token", true)
    assertTrue(bridge.isYouSeriesPlus("secret-token"))
    assertTrue(bridge.setAppIcon("secret-token", "obsidian_gold"))
    assertEquals("obsidian_gold", bridge.getCurrentAppIcon("secret-token"))

    bridge.openIconPicker("secret-token")
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    assertEquals(1, pickerOpenedCount)

    val js = TamashaWebScripts.buildAppIconBridgeJs("secret-token")
    assertTrue(js.contains("window.YouSeriesApp"))
    assertTrue(js.contains("setYouSeriesPlusStatus"))
    assertTrue(js.contains("setAppIcon"))
    assertTrue(js.contains("getCurrentAppIcon"))
    assertTrue(js.contains("openIconPicker"))
    assertTrue(TamashaWebScripts.SETTINGS_SHEET_ICON_ROW_JS.contains("YouSeries+ Membership & Themes"))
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
