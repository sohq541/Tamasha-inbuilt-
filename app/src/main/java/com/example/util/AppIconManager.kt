package com.example.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.example.R

enum class AppIconOption(
  val key: String,
  val aliasClassName: String,
  @StringRes val labelRes: Int,
  @DrawableRes val previewDrawableRes: Int,
  val isPlusExclusive: Boolean,
) {
  DEFAULT(
    key = "default",
    aliasClassName = "com.example.IconDefault",
    labelRes = R.string.app_icon_default,
    previewDrawableRes = R.drawable.img_tamasha_logo,
    isPlusExclusive = false,
  ),
  ROYAL_GOLD(
    key = "royal_gold",
    aliasClassName = "com.example.IconRoyalGold",
    labelRes = R.string.app_icon_royal_gold,
    previewDrawableRes = R.drawable.ic_launcher_royal_gold_art,
    isPlusExclusive = true,
  ),
  OBSIDIAN_GOLD(
    key = "obsidian_gold",
    aliasClassName = "com.example.IconObsidianGold",
    labelRes = R.string.app_icon_obsidian_gold,
    previewDrawableRes = R.drawable.ic_launcher_obsidian_gold_art,
    isPlusExclusive = true,
  ),
  ROSE_CRIMSON(
    key = "rose_crimson",
    aliasClassName = "com.example.IconRoseCrimson",
    labelRes = R.string.app_icon_rose_crimson,
    previewDrawableRes = R.drawable.ic_launcher_rose_crimson_art,
    isPlusExclusive = true,
  ),
  THROWBACK(
    key = "throwback",
    aliasClassName = "com.example.IconThrowback",
    labelRes = R.string.app_icon_throwback,
    previewDrawableRes = R.drawable.ic_launcher_throwback_art,
    isPlusExclusive = true,
  );

  companion object {
    fun fromKey(rawKey: String?): AppIconOption? {
      val normalized = rawKey?.trim()?.lowercase().orEmpty()
      return entries.firstOrNull { it.key == normalized }
    }
  }
}

/**
 * Manages switching the YouSeries launcher icon dynamically via Android `<activity-alias>`
 * entries while persisting the active icon key in SharedPreferences.
 */
object AppIconManager {
  private const val PREFS_NAME = "youseries_app_icon_prefs"
  private const val KEY_ACTIVE_ICON = "active_app_icon"
  private const val KEY_IS_YOUSERIES_PLUS = "is_youseries_plus"

  val allOptions: List<AppIconOption> = AppIconOption.entries

  fun isYouSeriesPlus(context: Context): Boolean {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getBoolean(KEY_IS_YOUSERIES_PLUS, false)
  }

  fun setYouSeriesPlusStatus(context: Context, isPlus: Boolean) {
    context
      .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putBoolean(KEY_IS_YOUSERIES_PLUS, isPlus)
      .apply()
  }

  fun canUseIcon(context: Context, option: AppIconOption): Boolean =
    !option.isPlusExclusive || isYouSeriesPlus(context)

  fun getCurrentAppIcon(context: Context): String {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val saved = prefs.getString(KEY_ACTIVE_ICON, AppIconOption.DEFAULT.key)
    return AppIconOption.fromKey(saved)?.key ?: AppIconOption.DEFAULT.key
  }

  fun setAppIcon(context: Context, rawIconKey: String?): Boolean {
    val target = AppIconOption.fromKey(rawIconKey) ?: return false
    if (!canUseIcon(context, target)) return false
    val pm = context.packageManager
    val pkgName = context.packageName

    return try {
      // Enable target alias first so there is never a moment with zero launcher icons active.
      pm.setComponentEnabledSetting(
        ComponentName(pkgName, target.aliasClassName),
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
        PackageManager.DONT_KILL_APP,
      )
      for (option in AppIconOption.entries) {
        if (option != target) {
          pm.setComponentEnabledSetting(
            ComponentName(pkgName, option.aliasClassName),
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
          )
        }
      }
      context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_ACTIVE_ICON, target.key)
        .apply()
      true
    } catch (_: Exception) {
      false
    }
  }
}
