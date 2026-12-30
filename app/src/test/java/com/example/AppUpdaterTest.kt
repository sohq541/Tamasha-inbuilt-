package com.example

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.example.util.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdaterTest {

  @Test
  fun isNewerVersion_comparesNumericDotSegmentsProperly() {
    assertTrue(AppUpdater.isNewerVersion("2.10.1", "2.9"))
    assertTrue(AppUpdater.isNewerVersion("2.10.0", "2.9"))
    assertTrue(AppUpdater.isNewerVersion("v2.10.15", "2.9"))
    assertTrue(AppUpdater.isNewerVersion("2.10.15", "2.10.2"))
    assertTrue(AppUpdater.isNewerVersion("3.0.0", "2.99.99"))
    assertTrue(AppUpdater.isNewerVersion("2.9.1", "2.9"))

    assertFalse(AppUpdater.isNewerVersion("2.9", "2.9"))
    assertFalse(AppUpdater.isNewerVersion("2.9.0", "2.9"))
    assertFalse(AppUpdater.isNewerVersion("2.9", "2.10.0"))
    assertFalse(AppUpdater.isNewerVersion("2.8.5", "2.9"))
    assertFalse(AppUpdater.isNewerVersion("2.10.2", "2.10.15"))
    assertFalse(AppUpdater.isNewerVersion("", "2.9"))
  }

  @Test
  fun parseReleaseJson_extractsApkAssetAndReleaseNotes() {
    val json =
      """
      {
        "tag_name": "v2.10.15",
        "draft": false,
        "body": "Bug fixes and faster video downloads.",
        "assets": [
          {
            "name": "notes.txt",
            "browser_download_url": "https://github.com/sohq541/Tamasha-inbuilt-/releases/download/v2.10.15/notes.txt"
          },
          {
            "name": "YouSeries-Tamasha.apk",
            "browser_download_url": "https://github.com/sohq541/Tamasha-inbuilt-/releases/download/v2.10.15/YouSeries-Tamasha.apk"
          }
        ]
      }
      """.trimIndent()

    val info = AppUpdater.parseReleaseJson(json, currentVersion = "2.9")
    assertNotNull(info)
    assertEquals("2.10.15", info?.versionName)
    assertEquals("Bug fixes and faster video downloads.", info?.releaseNotes)
    assertEquals("YouSeries-Tamasha.apk", info?.fileName)
    assertEquals(
      "https://github.com/sohq541/Tamasha-inbuilt-/releases/download/v2.10.15/YouSeries-Tamasha.apk",
      info?.downloadUrl,
    )
  }

  @Test
  fun parseReleaseJson_ignoresOlderDraftOrUntrustedAssets() {
    val olderJson =
      """
      {
        "tag_name": "v2.9",
        "draft": false,
        "body": "Same version",
        "assets": [
          {
            "name": "YouSeries-Tamasha.apk",
            "browser_download_url": "https://github.com/sohq541/Tamasha-inbuilt-/releases/download/v2.9/YouSeries-Tamasha.apk"
          }
        ]
      }
      """.trimIndent()
    assertNull(AppUpdater.parseReleaseJson(olderJson, currentVersion = "2.10.0"))

    val draftJson =
      """
      {
        "tag_name": "v2.11.0",
        "draft": true,
        "body": "Draft",
        "assets": [
          {
            "name": "YouSeries-Tamasha.apk",
            "browser_download_url": "https://github.com/sohq541/Tamasha-inbuilt-/releases/download/v2.11.0/YouSeries-Tamasha.apk"
          }
        ]
      }
      """.trimIndent()
    assertNull(AppUpdater.parseReleaseJson(draftJson, currentVersion = "2.10.0"))

    val untrustedJson =
      """
      {
        "tag_name": "v2.11.0",
        "draft": false,
        "body": "Untrusted host",
        "assets": [
          {
            "name": "YouSeries-Tamasha.apk",
            "browser_download_url": "https://evil.example/YouSeries-Tamasha.apk"
          }
        ]
      }
      """.trimIndent()
    assertNull(AppUpdater.parseReleaseJson(untrustedJson, currentVersion = "2.10.0"))
    assertNull(AppUpdater.parseReleaseJson("not json", currentVersion = "2.9"))
  }

  @Test
  fun isTrustedDownloadUrl_allowsOnlyHttpsGithubHosts() {
    assertTrue(
      AppUpdater.isTrustedDownloadUrl(
        "https://github.com/sohq541/Tamasha-inbuilt-/releases/download/v2.10.1/YouSeries-Tamasha.apk"
      )
    )
    assertTrue(
      AppUpdater.isTrustedDownloadUrl(
        "https://objects.githubusercontent.com/github-production-release-asset/YouSeries-Tamasha.apk"
      )
    )
    assertFalse(
      AppUpdater.isTrustedDownloadUrl(
        "http://github.com/sohq541/Tamasha-inbuilt-/releases/download/v2.10.1/YouSeries-Tamasha.apk"
      )
    )
    assertFalse(AppUpdater.isTrustedDownloadUrl("https://evilgithub.com/app.apk"))
  }

  @Test
  fun manifest_declaresRequestInstallPackagesAndFileProvider() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pkgInfo =
      context.packageManager.getPackageInfo(
        context.packageName,
        PackageManager.GET_PERMISSIONS or PackageManager.GET_PROVIDERS,
      )
    val permissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
    assertTrue(permissions.contains("android.permission.REQUEST_INSTALL_PACKAGES"))

    val expectedAuthority = "${context.packageName}.fileprovider"
    val hasProvider = pkgInfo.providers?.any { it.authority == expectedAuthority } == true
    assertTrue(hasProvider)
  }
}
