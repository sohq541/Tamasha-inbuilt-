package com.example.util

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.R
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class AppUpdateInfo(
  val versionName: String,
  val releaseNotes: String,
  val downloadUrl: String,
  val fileName: String = AppUpdater.APK_FILE_NAME,
)

/**
 * Checks GitHub Releases for newer YouSeries APKs, downloads them via DownloadManager,
 * and launches Android's package installer using FileProvider.
 */
object AppUpdater {
  private const val TAG = "AppUpdater"
  const val GITHUB_LATEST_RELEASE_URL =
    "https://api.github.com/repos/sohq541/Tamasha-inbuilt-/releases/latest"
  const val APK_FILE_NAME = "YouSeries-Tamasha.apk"
  const val APK_MIME_TYPE = "application/vnd.android.package-archive"

  private const val CONNECT_TIMEOUT_MS = 8_000
  private const val READ_TIMEOUT_MS = 8_000
  private const val MAX_RELEASE_NOTES_LENGTH = 600

  private val ALLOWED_DOWNLOAD_HOST_SUFFIXES =
    listOf(
      "github.com",
      "githubusercontent.com",
    )

  /**
   * Checks GitHub Releases in the background. Fails silently on network issues,
   * rate limits, missing releases, or invalid payloads so the app never crashes.
   */
  suspend fun checkForUpdate(
    currentVersion: String = BuildConfig.VERSION_NAME,
  ): AppUpdateInfo? =
    withContext(Dispatchers.IO) {
      var connection: HttpURLConnection? = null
      try {
        val url = URL(GITHUB_LATEST_RELEASE_URL)
        connection =
          (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "YouSeries-Android/$currentVersion")
          }

        val statusCode = connection.responseCode
        if (statusCode != HttpURLConnection.HTTP_OK) {
          Log.w(TAG, "Update check skipped with HTTP $statusCode")
          return@withContext null
        }

        val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        parseReleaseJson(body, currentVersion)
      } catch (e: Exception) {
        Log.w(TAG, "Update check failed silently: ${e.javaClass.simpleName}")
        null
      } finally {
        connection?.disconnect()
      }
    }

  internal fun normalizeVersion(rawVersion: String): String {
    return rawVersion.trim().removePrefix("v").removePrefix("V").trim()
  }

  private fun parseVersionSegments(rawVersion: String): List<Int> {
    val clean = normalizeVersion(rawVersion)
    if (clean.isEmpty()) return emptyList()
    return clean.split('.').map { part ->
      val digits = part.takeWhile { it.isDigit() }
      digits.toIntOrNull() ?: 0
    }
  }

  /**
   * Numeric dot-separated version comparison (e.g. `2.10.1` > `2.9`, `2.10.0` > `2.9`).
   */
  internal fun isNewerVersion(latestRaw: String, currentRaw: String): Boolean {
    val latest = parseVersionSegments(latestRaw)
    val current = parseVersionSegments(currentRaw)
    if (latest.isEmpty()) return false
    if (current.isEmpty()) return true

    val maxLen = maxOf(latest.size, current.size)
    for (i in 0 until maxLen) {
      val l = latest.getOrElse(i) { 0 }
      val c = current.getOrElse(i) { 0 }
      if (l != c) return l > c
    }
    return false
  }

  internal fun isTrustedDownloadUrl(rawUrl: String?): Boolean {
    if (rawUrl.isNullOrBlank()) return false
    val uri = runCatching { Uri.parse(rawUrl.trim()) }.getOrNull() ?: return false
    if (uri.scheme?.lowercase() != "https") return false
    val host = uri.host?.lowercase().orEmpty()
    return ALLOWED_DOWNLOAD_HOST_SUFFIXES.any { suffix ->
      host == suffix || host.endsWith(".$suffix")
    }
  }

  internal fun parseReleaseJson(jsonBody: String, currentVersion: String): AppUpdateInfo? {
    val json = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return null
    if (json.optBoolean("draft", false)) return null

    val tagName = json.optString("tag_name", "").trim()
    val latestVersion = normalizeVersion(tagName)
    if (latestVersion.isEmpty() || !isNewerVersion(latestVersion, currentVersion)) {
      return null
    }

    val assets = json.optJSONArray("assets") ?: return null
    var fallbackApkUrl: String? = null
    var preferredApkUrl: String? = null
    var preferredFileName = APK_FILE_NAME

    for (i in 0 until assets.length()) {
      val asset = assets.optJSONObject(i) ?: continue
      val name = asset.optString("name", "").trim()
      val downloadUrl = asset.optString("browser_download_url", "").trim()
      if (!name.endsWith(".apk", ignoreCase = true)) continue
      if (!isTrustedDownloadUrl(downloadUrl)) continue

      if (name.equals(APK_FILE_NAME, ignoreCase = true)) {
        preferredApkUrl = downloadUrl
        preferredFileName = name
        break
      }
      if (fallbackApkUrl == null) {
        fallbackApkUrl = downloadUrl
        preferredFileName = name.ifBlank { APK_FILE_NAME }
      }
    }

    val resolvedUrl = preferredApkUrl ?: fallbackApkUrl ?: return null
    val rawNotes = json.optString("body", "").replace("\r\n", "\n").trim()
    val notes =
      if (rawNotes.length > MAX_RELEASE_NOTES_LENGTH) {
        rawNotes.take(MAX_RELEASE_NOTES_LENGTH).trimEnd() + "…"
      } else {
        rawNotes
      }

    return AppUpdateInfo(
      versionName = latestVersion,
      releaseNotes = notes,
      downloadUrl = resolvedUrl,
      fileName = preferredFileName,
    )
  }

  fun canInstallPackages(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      context.packageManager.canRequestPackageInstalls()
    } else {
      true
    }
  }

  fun openUnknownSourcesSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    Toast.makeText(
        context,
        context.getString(R.string.update_install_permission_toast),
        Toast.LENGTH_LONG,
      )
      .show()
    val intent =
      Intent(
          Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
          Uri.parse("package:${context.packageName}"),
        )
        .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    runCatching { context.startActivity(intent) }
      .onFailure {
        Toast.makeText(
            context,
            context.getString(R.string.update_install_failed_toast),
            Toast.LENGTH_SHORT,
          )
          .show()
      }
  }

  /**
   * Starts downloading the update APK into the app's external downloads directory via
   * DownloadManager. Returns the queued download ID, or null if permission is needed or failed.
   */
  fun startApkDownload(context: Context, updateInfo: AppUpdateInfo): Long? {
    if (!canInstallPackages(context)) {
      openUnknownSourcesSettings(context)
      return null
    }
    if (!isTrustedDownloadUrl(updateInfo.downloadUrl)) {
      Toast.makeText(
          context,
          context.getString(R.string.update_download_failed_toast),
          Toast.LENGTH_SHORT,
        )
        .show()
      return null
    }

    val downloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
    if (downloadsDir == null) {
      Toast.makeText(
          context,
          context.getString(R.string.update_download_failed_toast),
          Toast.LENGTH_SHORT,
        )
        .show()
      return null
    }
    if (!downloadsDir.exists()) {
      downloadsDir.mkdirs()
    }
    val existingFile = File(downloadsDir, APK_FILE_NAME)
    if (existingFile.exists()) {
      runCatching { existingFile.delete() }
    }

    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
    if (manager == null) {
      Toast.makeText(
          context,
          context.getString(R.string.update_download_failed_toast),
          Toast.LENGTH_SHORT,
        )
        .show()
      return null
    }

    return try {
      val request =
        DownloadManager.Request(Uri.parse(updateInfo.downloadUrl))
          .setTitle(context.getString(R.string.update_download_title, updateInfo.versionName))
          .setDescription(context.getString(R.string.update_download_description))
          .setMimeType(APK_MIME_TYPE)
          .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
          .setAllowedOverMetered(true)
          .setAllowedOverRoaming(true)
          .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, APK_FILE_NAME)

      val downloadId = manager.enqueue(request)
      Toast.makeText(
          context,
          context.getString(R.string.update_downloading_toast, updateInfo.versionName),
          Toast.LENGTH_SHORT,
        )
        .show()
      downloadId
    } catch (e: Exception) {
      Log.w(TAG, "Failed to enqueue update APK download: ${e.javaClass.simpleName}")
      Toast.makeText(
          context,
          context.getString(R.string.update_download_failed_toast),
          Toast.LENGTH_SHORT,
        )
        .show()
      null
    }
  }

  /**
   * Registers a BroadcastReceiver for DownloadManager.ACTION_DOWNLOAD_COMPLETE using
   * RECEIVER_EXPORTED on Android 13+.
   */
  fun registerDownloadReceiver(
    context: Context,
    getPendingDownloadId: () -> Long?,
    onHandled: () -> Unit,
  ): BroadcastReceiver {
    val receiver =
      object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
          if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
          val pendingId = getPendingDownloadId() ?: return
          val completedId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
          if (completedId != pendingId) return
          onHandled()
          handleDownloadComplete(context, completedId)
        }
      }
    val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
    ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
    return receiver
  }

  fun handleDownloadComplete(context: Context, downloadId: Long) {
    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return
    val query = DownloadManager.Query().setFilterById(downloadId)
    var localUriString: String? = null
    var status = -1

    try {
      manager.query(query)?.use { cursor ->
        if (cursor.moveToFirst()) {
          val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
          if (statusIdx >= 0) status = cursor.getInt(statusIdx)
          val uriIdx = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
          if (uriIdx >= 0) localUriString = cursor.getString(uriIdx)
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Failed querying DownloadManager: ${e.javaClass.simpleName}")
    }

    if (status != DownloadManager.STATUS_SUCCESSFUL) {
      Toast.makeText(
          context,
          context.getString(R.string.update_download_failed_toast),
          Toast.LENGTH_SHORT,
        )
        .show()
      return
    }

    val downloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
    val uriFile =
      localUriString?.let { raw ->
        val parsed = runCatching { Uri.parse(raw) }.getOrNull()
        if (parsed?.scheme == "file") parsed.path?.let { File(it) } else null
      }
    val apkFile =
      when {
        uriFile != null && uriFile.exists() -> uriFile
        downloadsDir != null -> File(downloadsDir, APK_FILE_NAME)
        else -> null
      }

    if (apkFile == null || !apkFile.exists()) {
      Toast.makeText(
          context,
          context.getString(R.string.update_install_failed_toast),
          Toast.LENGTH_SHORT,
        )
        .show()
      return
    }

    try {
      val apkUri =
        FileProvider.getUriForFile(
          context,
          "${context.packageName}.fileprovider",
          apkFile,
        )
      val installIntent =
        Intent(Intent.ACTION_VIEW).apply {
          setDataAndType(apkUri, APK_MIME_TYPE)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(installIntent)
    } catch (e: Exception) {
      Log.w(TAG, "Failed launching package installer: ${e.javaClass.simpleName}")
      Toast.makeText(
          context,
          context.getString(R.string.update_install_failed_toast),
          Toast.LENGTH_SHORT,
        )
        .show()
    }
  }
}
