package com.example

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.ui.WebViewViewModel
import com.example.util.OneSignalManager
import com.example.util.TamashaDownloadHelper
import com.example.util.TamashaNotificationHelper
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TamashaSecurityAndHelperTest {

  @Test
  fun sanitizeTargetUrl_allowsTrustedHttpsAndRelativePaths() {
    assertEquals(
      "https://www.tamasha.qd.je/chat/123",
      TamashaNotificationHelper.sanitizeTargetUrl("https://www.tamasha.qd.je/chat/123"),
    )
    assertEquals(
      "https://sub.tamasha.qd.je/video/9",
      TamashaNotificationHelper.sanitizeTargetUrl("https://sub.tamasha.qd.je/video/9"),
    )
    assertEquals(
      "https://www.tamasha.qd.je/reels/42",
      TamashaNotificationHelper.sanitizeTargetUrl("/reels/42"),
    )
  }

  @Test
  fun sanitizeTargetUrl_rejectsHttpUntrustedAndMalformedUrls() {
    assertEquals(
      WebViewViewModel.HOME_URL,
      TamashaNotificationHelper.sanitizeTargetUrl("http://www.tamasha.qd.je/chat/123"),
    )
    assertEquals(
      WebViewViewModel.HOME_URL,
      TamashaNotificationHelper.sanitizeTargetUrl("https://eviltamasha.qd.je/phish"),
    )
    assertEquals(
      WebViewViewModel.HOME_URL,
      TamashaNotificationHelper.sanitizeTargetUrl("https://example.com/"),
    )
    assertEquals(
      WebViewViewModel.HOME_URL,
      TamashaNotificationHelper.sanitizeTargetUrl("javascript:alert(1)"),
    )
    assertEquals(
      WebViewViewModel.HOME_URL,
      TamashaNotificationHelper.sanitizeTargetUrl("   "),
    )
    assertEquals(
      WebViewViewModel.HOME_URL,
      TamashaNotificationHelper.sanitizeTargetUrl(null),
    )
  }

  @Test
  fun sanitizeFileName_blocksPathTraversalAndSpecialChars() {
    val sanitized = TamashaDownloadHelper.sanitizeFileName("../../evil:name?.mp4")
    assertFalse(sanitized.contains("/"))
    assertFalse(sanitized.contains(".."))
    assertFalse(sanitized.contains(":"))
    assertFalse(sanitized.contains("?"))
    assertTrue(sanitized.endsWith(".mp4"))
  }

  @Test
  fun isFilmDownloadUrl_matchesOnlyFilmDownloadEndpoints() {
    assertTrue(
      TamashaDownloadHelper.isFilmDownloadUrl("https://www.tamasha.qd.je/api/films/abc123/download")
    )
    assertTrue(
      TamashaDownloadHelper.isFilmDownloadUrl("https://www.tamasha.qd.je/api/films/99/download?v=1")
    )
    assertFalse(
      TamashaDownloadHelper.isFilmDownloadUrl("https://www.tamasha.qd.je/api/films/abc123")
    )
    assertFalse(
      TamashaDownloadHelper.isFilmDownloadUrl("https://www.tamasha.qd.je/uploads/photo.jpg")
    )
  }

  @Test
  fun extractUsernameFromFileName_parsesExpectedPatterns() {
    assertEquals(
      "nehajatwani",
      TamashaDownloadHelper.extractUsernameFromFileName("YouSeries-nehajatwani-98432.mp4"),
    )
    assertEquals(
      "sohail-parvez",
      TamashaDownloadHelper.extractUsernameFromFileName("YouSeries-sohail-parvez-xyz123.mp4"),
    )
    assertEquals(
      "youseries",
      TamashaDownloadHelper.extractUsernameFromFileName("random_video.mp4"),
    )
    assertEquals(
      "youseries",
      TamashaDownloadHelper.extractUsernameFromFileName(null),
    )
  }

  @Test
  fun richContentHelper_validatesSupportedMimeTypes() {
    assertTrue(com.example.util.RichContentHelper.isSupportedMimeType("image/gif"))
    assertTrue(com.example.util.RichContentHelper.isSupportedMimeType("image/webp"))
    assertTrue(com.example.util.RichContentHelper.isSupportedMimeType("image/png"))
    assertTrue(com.example.util.RichContentHelper.isSupportedMimeType("IMAGE/GIF; charset=utf-8"))
    assertFalse(com.example.util.RichContentHelper.isSupportedMimeType("image/jpeg"))
    assertFalse(com.example.util.RichContentHelper.isSupportedMimeType("text/plain"))
    assertFalse(com.example.util.RichContentHelper.isSupportedMimeType(null))
  }

  @Test
  fun richContentHelper_buildsSafeFilenamesAndJsDeliveryScript() {
    assertEquals(
      "gboard_media_12345.gif",
      com.example.util.RichContentHelper.buildFileName("image/gif", 12345L),
    )
    assertEquals(
      "gboard_media_12345.webp",
      com.example.util.RichContentHelper.buildFileName("image/webp", 12345L),
    )
    assertEquals(
      "gboard_media_12345.png",
      com.example.util.RichContentHelper.buildFileName("image/png", 12345L),
    )

    val payload =
      com.example.util.RichMediaPayload(
        dataUrl = "data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7",
        base64 = "R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7",
        fileName = "gboard_media_12345.gif",
        mimeType = "image/gif",
        byteSize = 42,
      )
    val js = com.example.util.RichContentHelper.buildDeliverRichMediaJs(payload)
    assertTrue(js.contains("youseries:richcontent"))
    assertTrue(js.contains("ClipboardEvent"))
    assertTrue(js.contains("gboard_media_12345.gif"))
    assertTrue(js.contains("image\\/gif") || js.contains("image/gif"))
    assertTrue(js.contains("DataTransfer"))
  }

  @Test
  fun deepLink_resolvesRelativePathsAndNestedOneSignalJson() {
    assertEquals(
      "https://www.tamasha.qd.je/reel/123",
      TamashaNotificationHelper.resolveTrustedTargetUrlOrNull("/reel/123"),
    )
    assertEquals(
      "https://www.tamasha.qd.je/?v=abc",
      TamashaNotificationHelper.resolveTrustedTargetUrlOrNull("?v=abc"),
    )
    assertEquals(
      "https://www.tamasha.qd.je/chat/42",
      TamashaNotificationHelper.resolveTrustedTargetUrlOrNull("//www.tamasha.qd.je/chat/42"),
    )
    assertNull(TamashaNotificationHelper.resolveTrustedTargetUrlOrNull("null"))
    assertNull(TamashaNotificationHelper.resolveTrustedTargetUrlOrNull("https://evil.com/reel/1"))

    val customJson =
      JSONObject(
        """{"u":"https://www.tamasha.qd.je/watch?v=77","a":{"url":"/reel/999"}}"""
      )
    assertEquals(
      "https://www.tamasha.qd.je/watch?v=77",
      TamashaNotificationHelper.extractTargetUrlFromJson(customJson),
    )

    val nestedData = JSONObject("""{"additionalData":{"url":"/chat/55"}}""")
    assertEquals(
      "https://www.tamasha.qd.je/chat/55",
      TamashaNotificationHelper.extractTargetUrlFromJson(nestedData),
    )

    assertEquals(
      "https://www.tamasha.qd.je/reel/88",
      OneSignalManager.extractTargetUrlFromValues(
        launchUrl = "https://www.tamasha.qd.je/reel/88",
        additionalData = null,
      ),
    )
    assertEquals(
      "https://www.tamasha.qd.je/chat/12",
      OneSignalManager.extractTargetUrlFromValues(
        launchUrl = "https://www.tamasha.qd.je/reel/88",
        additionalData = JSONObject("""{"url":"/chat/12"}"""),
      ),
    )
    assertNull(
      OneSignalManager.extractTargetUrlFromValues(
        launchUrl = "https://evil.example/steal",
        additionalData = JSONObject("""{"url":"null"}"""),
      )
    )
  }

  @Test
  fun extractAndConsumeDeepLink_readsIntentExtrasAndClearsThem() {
    val intent =
      Intent().apply {
        putExtra("url", "/watch?v=123")
        putExtra("launchUrl", "https://www.tamasha.qd.je/other")
        putExtra("custom", """{"a":{"targetUrl":"https://www.tamasha.qd.je/chat/7"}}""")
        data = Uri.parse("https://www.tamasha.qd.je/reel/5")
      }

    // launchUrl has higher precedence than url in DEEP_LINK_KEYS
    val resolved = TamashaNotificationHelper.extractAndConsumeDeepLink(intent)
    assertEquals("https://www.tamasha.qd.je/other", resolved)

    // Subsequent extraction (e.g. after rotation) must return null and all extras/data must be gone
    assertNull(intent.getStringExtra("url"))
    assertNull(intent.getStringExtra("launchUrl"))
    assertNull(intent.getStringExtra("custom"))
    assertNull(intent.data)
    assertNull(TamashaNotificationHelper.extractAndConsumeDeepLink(intent))

    // Relative url extra resolves against base URL and is cleared
    val relativeIntent = Intent().apply { putExtra("url", "/watch?v=123") }
    assertEquals(
      "https://www.tamasha.qd.je/watch?v=123",
      TamashaNotificationHelper.extractAndConsumeDeepLink(relativeIntent),
    )
    assertNull(relativeIntent.getStringExtra("url"))

    // OneSignal compact custom JSON extra resolves and is cleared
    val customIntent =
      Intent().apply {
        putExtra("custom", """{"a":{"targetUrl":"https://www.tamasha.qd.je/chat/7"}}""")
      }
    assertEquals(
      "https://www.tamasha.qd.je/chat/7",
      TamashaNotificationHelper.extractAndConsumeDeepLink(customIntent),
    )
    assertNull(customIntent.getStringExtra("custom"))

    // OneSignal SDK's camelCase onesignalData extra resolves and is cleared
    val osDataIntent =
      Intent().apply {
        putExtra("onesignalData", """{"custom":"{\"u\":\"https://www.tamasha.qd.je/messages/9\"}"}""")
      }
    assertEquals(
      "https://www.tamasha.qd.je/messages/9",
      TamashaNotificationHelper.extractAndConsumeDeepLink(osDataIntent),
    )
    assertNull(osDataIntent.getStringExtra("onesignalData"))
  }

  @Test
  fun manifest_suppressesExternalLaunchUrlWhileKeepingAppLaunchEnabled() {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val appInfo =
      context.packageManager.getApplicationInfo(
        context.packageName,
        PackageManager.GET_META_DATA,
      )
    val meta = appInfo.metaData
    assertTrue(meta.getBoolean("com.onesignal.suppressLaunchURLs"))
    assertFalse("DISABLE" == meta.getString("com.onesignal.NotificationOpened.DEFAULT"))
  }
}
