package com.example.util

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CaptureTarget(val file: File, val uri: Uri)

object FileUploadHelper {
  private const val CAPTURE_DIR_NAME = "camera_captures"

  fun createTempImageCaptureTarget(context: Context): CaptureTarget? {
    return try {
      val captureDir = File(context.cacheDir, CAPTURE_DIR_NAME).apply { mkdirs() }
      cleanupOldCaptures(captureDir)
      val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
      val imageFile = File(captureDir, "TAMASHA_${timeStamp}.jpg")
      val authority = "${context.packageName}.fileprovider"
      val contentUri = FileProvider.getUriForFile(context, authority, imageFile)
      CaptureTarget(file = imageFile, uri = contentUri)
    } catch (_: Exception) {
      null
    }
  }

  private fun cleanupOldCaptures(dir: File) {
    val maxAgeMillis = 24L * 60L * 60L * 1000L
    val now = System.currentTimeMillis()
    dir.listFiles()?.forEach { file ->
      if (now - file.lastModified() > maxAgeMillis) {
        file.delete()
      }
    }
  }

  fun resolveMimeTypes(acceptTypes: List<String>): Array<String> {
    val cleaned =
      acceptTypes
        .flatMap { it.split(",") }
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { token ->
          if (token.startsWith(".")) {
            val ext = token.removePrefix(".").lowercase(Locale.US)
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
          } else {
            token
          }
        }
        .distinct()

    return if (cleaned.isEmpty()) arrayOf("*/*") else cleaned.toTypedArray()
  }

  fun resolvePhotoPickerMediaType(acceptTypes: List<String>): PickVisualMedia.VisualMediaType {
    val mimeTypes = resolveMimeTypes(acceptTypes)
    if (mimeTypes.contains("*/*")) {
      return PickVisualMedia.ImageAndVideo
    }
    val acceptsImages = mimeTypes.any { it.startsWith("image/") }
    val acceptsVideos = mimeTypes.any { it.startsWith("video/") }
    return when {
      acceptsImages && !acceptsVideos -> PickVisualMedia.ImageOnly
      acceptsVideos && !acceptsImages -> PickVisualMedia.VideoOnly
      else -> PickVisualMedia.ImageAndVideo
    }
  }

  fun canUsePhotoPicker(acceptTypes: List<String>): Boolean {
    val mimeTypes = resolveMimeTypes(acceptTypes)
    return mimeTypes.contains("*/*") ||
      mimeTypes.any { it.startsWith("image/") || it.startsWith("video/") }
  }

  fun acceptsImages(acceptTypes: List<String>): Boolean {
    val mimeTypes = resolveMimeTypes(acceptTypes)
    return mimeTypes.contains("*/*") || mimeTypes.any { it.startsWith("image/") }
  }
}
