package com.example.util

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

data class DownloadStartResult(val downloadId: Long, val fileName: String)

data class DownloadCompletionResult(
  val fileName: String,
  val uri: Uri?,
  val mimeType: String?,
  val success: Boolean,
)

object TamashaDownloadHelper {
  const val MAX_BASE64_BYTES = 25 * 1024 * 1024
  // ~4/3 expansion plus minor whitespace/data-URI header overhead
  const val MAX_BASE64_CHAR_LENGTH = 34 * 1024 * 1024

  fun enqueueHttpDownload(
    context: Context,
    url: String,
    userAgent: String?,
    contentDisposition: String?,
    mimeType: String?,
    referer: String?,
  ): DownloadStartResult? {
    val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return null
    val scheme = parsed.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return null

    val guessedName = sanitizeFileName(URLUtil.guessFileName(url, contentDisposition, mimeType))
    val resolvedMime =
      mimeType?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
        ?: guessMimeTypeFromFileName(guessedName)

    val request =
      DownloadManager.Request(parsed).apply {
        setTitle(guessedName)
        setDescription(url)
        if (!resolvedMime.isNullOrBlank()) {
          setMimeType(resolvedMime)
        }
        setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        setAllowedOverMetered(true)
        setAllowedOverRoaming(true)
        setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, guessedName)

        CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }?.let { cookie ->
          addRequestHeader("Cookie", cookie)
        }
        userAgent?.takeIf { it.isNotBlank() }?.let { ua -> addRequestHeader("User-Agent", ua) }
        referer?.takeIf { it.isNotBlank() }?.let { ref -> addRequestHeader("Referer", ref) }
      }

    return try {
      val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return null
      val id = manager.enqueue(request)
      DownloadStartResult(downloadId = id, fileName = guessedName)
    } catch (_: Exception) {
      null
    }
  }

  fun queryCompletedDownload(context: Context, downloadId: Long): DownloadCompletionResult? {
    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return null
    val query = DownloadManager.Query().setFilterById(downloadId)
    var cursor: Cursor? = null
    return try {
      cursor = manager.query(query)
      if (cursor == null || !cursor.moveToFirst()) return null

      val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
      val title =
        cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)) ?: "download"
      val mimeType =
        cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_MEDIA_TYPE))

      if (status == DownloadManager.STATUS_SUCCESSFUL) {
        val uri = manager.getUriForDownloadedFile(downloadId)
        DownloadCompletionResult(
          fileName = title,
          uri = uri,
          mimeType = mimeType ?: guessMimeTypeFromFileName(title),
          success = true,
        )
      } else {
        DownloadCompletionResult(fileName = title, uri = null, mimeType = mimeType, success = false)
      }
    } catch (_: Exception) {
      null
    } finally {
      cursor?.close()
    }
  }

  fun saveBase64FileToDownloads(
    context: Context,
    base64Data: String,
    suggestedFileName: String?,
    mimeType: String?,
  ): DownloadCompletionResult {
    val resolvedMime = mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
    val extension =
      MimeTypeMap.getSingleton().getExtensionFromMimeType(resolvedMime)?.takeIf { it.isNotBlank() }
    val rawName =
      suggestedFileName?.takeIf { it.isNotBlank() }
        ?: "tamasha_download_${System.currentTimeMillis()}${extension?.let { ".$it" }.orEmpty()}"
    val fileName = sanitizeFileName(rawName)

    if (base64Data.length > MAX_BASE64_CHAR_LENGTH) {
      return DownloadCompletionResult(fileName, null, resolvedMime, success = false)
    }
    val pureBase64 = base64Data.substringAfter(",", missingDelimiterValue = base64Data).trim()
    val bytes =
      try {
        Base64.decode(pureBase64, Base64.DEFAULT)
      } catch (_: IllegalArgumentException) {
        return DownloadCompletionResult(fileName, null, resolvedMime, success = false)
      }

    if (bytes.isEmpty() || bytes.size > MAX_BASE64_BYTES) {
      return DownloadCompletionResult(fileName, null, resolvedMime, success = false)
    }

    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      saveViaMediaStore(context, bytes, fileName, resolvedMime)
    } else {
      saveViaLegacyDownloadsDir(context, bytes, fileName, resolvedMime)
    }
  }

  private fun saveViaMediaStore(
    context: Context,
    bytes: ByteArray,
    fileName: String,
    mimeType: String,
  ): DownloadCompletionResult {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
      return DownloadCompletionResult(fileName, null, mimeType, success = false)
    }
    val resolver = context.contentResolver
    val values =
      ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
        put(MediaStore.Downloads.MIME_TYPE, mimeType)
        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        put(MediaStore.Downloads.IS_PENDING, 1)
      }

    val uri =
      resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: return DownloadCompletionResult(fileName, null, mimeType, success = false)

    return try {
      resolver.openOutputStream(uri)?.use { stream -> stream.write(bytes) }
        ?: return DownloadCompletionResult(fileName, null, mimeType, success = false)
      values.clear()
      values.put(MediaStore.Downloads.IS_PENDING, 0)
      resolver.update(uri, values, null, null)
      val actualDisplayName =
        resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { c ->
          if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
        } ?: fileName
      DownloadCompletionResult(
        fileName = actualDisplayName,
        uri = uri,
        mimeType = mimeType,
        success = true,
      )
    } catch (_: Exception) {
      resolver.delete(uri, null, null)
      DownloadCompletionResult(fileName, null, mimeType, success = false)
    }
  }

  @Suppress("DEPRECATION")
  private fun saveViaLegacyDownloadsDir(
    context: Context,
    bytes: ByteArray,
    fileName: String,
    mimeType: String,
  ): DownloadCompletionResult {
    return try {
      val downloadsDir =
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply {
          mkdirs()
        }
      val targetFile = File(downloadsDir, fileName)
      FileOutputStream(targetFile).use { it.write(bytes) }
      MediaScannerConnection.scanFile(context, arrayOf(targetFile.absolutePath), arrayOf(mimeType), null)
      val uri =
        runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", targetFile)
          }
          .getOrNull()
          ?: Uri.fromFile(targetFile)
      DownloadCompletionResult(fileName = fileName, uri = uri, mimeType = mimeType, success = true)
    } catch (_: Exception) {
      DownloadCompletionResult(fileName, null, mimeType, success = false)
    }
  }

  fun openDownloadedFile(context: Context, uri: Uri, mimeType: String?): Boolean {
    val intent =
      Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeType ?: "*/*")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    return try {
      context.startActivity(intent)
      true
    } catch (_: ActivityNotFoundException) {
      false
    } catch (_: Exception) {
      false
    }
  }

  fun sanitizeFileName(raw: String): String {
    val base = raw.substringAfterLast('/').substringAfterLast('\\')
    val cleaned = base.replace(Regex("[^a-zA-Z0-9._\\- ]"), "_").trim()
    return cleaned.ifBlank { "tamasha_file_${System.currentTimeMillis()}" }.take(120)
  }

  fun isFilmDownloadUrl(rawUrl: String): Boolean {
    val lower = rawUrl.lowercase()
    return lower.contains("/api/films/") && lower.contains("/download")
  }

  /**
   * Extracts creator username from "YouSeries-<username>-<id>.mp4"
   * (supports usernames containing hyphens).
   */
  fun extractUsernameFromFileName(fileName: String?): String {
    if (fileName.isNullOrBlank()) return "youseries"
    val cleanBase = fileName.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')
    val match = Regex("^YouSeries-(.+)-[^-]+$", RegexOption.IGNORE_CASE).find(cleanBase)
    val extracted = match?.groupValues?.getOrNull(1)?.trim()?.trimStart('@')
    val sanitized = extracted?.replace(Regex("[^a-zA-Z0-9._\\-]"), "")?.take(40)
    return if (!sanitized.isNullOrBlank()) sanitized else "youseries"
  }

  fun saveVideoFileToGallery(
    context: Context,
    sourceFile: File,
    suggestedFileName: String,
  ): DownloadCompletionResult {
    val fileName = ensureMp4Extension(sanitizeFileName(suggestedFileName))
    val mimeType = "video/mp4"
    val relativePath = "${Environment.DIRECTORY_MOVIES}/YouSeries"

    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      saveFileViaMediaStore(
        context = context,
        sourceFile = sourceFile,
        collectionUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        fileName = fileName,
        mimeType = mimeType,
        relativePath = relativePath,
      )
    } else {
      saveFileViaLegacyDir(
        context = context,
        sourceFile = sourceFile,
        parentPublicDir = Environment.DIRECTORY_MOVIES,
        subDir = "YouSeries",
        fileName = fileName,
        mimeType = mimeType,
      )
    }
  }

  fun saveFallbackVideoToDownloads(
    context: Context,
    sourceFile: File,
    suggestedFileName: String,
  ): DownloadCompletionResult {
    val fileName = ensureMp4Extension(sanitizeFileName(suggestedFileName))
    val mimeType = "video/mp4"
    val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/YouSeries"

    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      saveFileViaMediaStore(
        context = context,
        sourceFile = sourceFile,
        collectionUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        fileName = fileName,
        mimeType = mimeType,
        relativePath = relativePath,
      )
    } else {
      saveFileViaLegacyDir(
        context = context,
        sourceFile = sourceFile,
        parentPublicDir = Environment.DIRECTORY_DOWNLOADS,
        subDir = "YouSeries",
        fileName = fileName,
        mimeType = mimeType,
      )
    }
  }

  private fun ensureMp4Extension(name: String): String {
    return if (name.lowercase().endsWith(".mp4")) name else "${name.substringBeforeLast('.')}.mp4"
  }

  private fun saveFileViaMediaStore(
    context: Context,
    sourceFile: File,
    collectionUri: Uri,
    fileName: String,
    mimeType: String,
    relativePath: String,
  ): DownloadCompletionResult {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
      return DownloadCompletionResult(fileName, null, mimeType, success = false)
    }
    val resolver = context.contentResolver
    val values =
      ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
        put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
      }

    val uri =
      resolver.insert(collectionUri, values)
        ?: return DownloadCompletionResult(fileName, null, mimeType, success = false)

    return try {
      resolver.openOutputStream(uri)?.use { out ->
        sourceFile.inputStream().use { input -> input.copyTo(out, bufferSize = 64 * 1024) }
      } ?: return DownloadCompletionResult(fileName, null, mimeType, success = false)

      values.clear()
      values.put(MediaStore.MediaColumns.IS_PENDING, 0)
      resolver.update(uri, values, null, null)

      val actualDisplayName =
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
          if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
        } ?: fileName

      DownloadCompletionResult(
        fileName = actualDisplayName,
        uri = uri,
        mimeType = mimeType,
        success = true,
      )
    } catch (_: Exception) {
      resolver.delete(uri, null, null)
      DownloadCompletionResult(fileName, null, mimeType, success = false)
    }
  }

  @Suppress("DEPRECATION")
  private fun saveFileViaLegacyDir(
    context: Context,
    sourceFile: File,
    parentPublicDir: String,
    subDir: String,
    fileName: String,
    mimeType: String,
  ): DownloadCompletionResult {
    return try {
      val targetDir =
        File(Environment.getExternalStoragePublicDirectory(parentPublicDir), subDir).apply {
          mkdirs()
        }
      val targetFile = uniqueFileInDir(targetDir, fileName)
      sourceFile.inputStream().use { input ->
        FileOutputStream(targetFile).use { output -> input.copyTo(output, bufferSize = 64 * 1024) }
      }
      MediaScannerConnection.scanFile(
        context,
        arrayOf(targetFile.absolutePath),
        arrayOf(mimeType),
        null,
      )
      val uri =
        runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", targetFile)
          }
          .getOrNull()
          ?: Uri.fromFile(targetFile)
      DownloadCompletionResult(
        fileName = targetFile.name,
        uri = uri,
        mimeType = mimeType,
        success = true,
      )
    } catch (_: Exception) {
      DownloadCompletionResult(fileName, null, mimeType, success = false)
    }
  }

  private fun uniqueFileInDir(dir: File, fileName: String): File {
    var candidate = File(dir, fileName)
    if (!candidate.exists()) return candidate
    val base = fileName.substringBeforeLast('.')
    val ext = fileName.substringAfterLast('.', missingDelimiterValue = "")
    var index = 1
    while (candidate.exists() && index < 1000) {
      val numbered = if (ext.isNotEmpty()) "$base ($index).$ext" else "$base ($index)"
      candidate = File(dir, numbered)
      index++
    }
    return candidate
  }

  private fun guessMimeTypeFromFileName(fileName: String): String? {
    val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
    return if (ext.isNotEmpty()) MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) else null
  }
}
