package com.example

import com.example.ui.WebViewViewModel
import com.example.util.TamashaDownloadHelper
import com.example.util.TamashaNotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
