package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.URLUtil
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.OverlaySettings
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.example.R
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

data class WatermarkDownloadOutcome(
  val result: DownloadCompletionResult,
  val isWatermarked: Boolean,
  val folderLabel: String,
)

private data class CachedVideoDownload(
  val file: File,
  val fileName: String,
)

private data class VideoMetadata(
  val width: Int,
  val height: Int,
  val durationMs: Long,
)

/**
 * Downloads /api/films/.../download videos to app cache, applies an Instagram Reels-style
 * YouSeries watermark via Jetpack Media3 Transformer (floating right-side badge + 2s dimmed
 * centered outro card), and saves the result to Movies/YouSeries. Falls back cleanly to
 * saving the original MP4 in Downloads/YouSeries if transformation fails on any codec/video.
 */
object VideoWatermarkProcessor {
  private const val CACHE_DIR_NAME = "video_downloads"
  private const val OUTRO_DURATION_US = 2_000_000L
  private const val MAX_OVERLAY_DIM_PX = 1080
  private const val CONNECT_TIMEOUT_MS = 20_000
  private const val READ_TIMEOUT_MS = 60_000
  private const val MAX_REDIRECTS = 5

  suspend fun downloadWatermarkAndSave(
    context: Context,
    url: String,
    userAgent: String?,
    contentDisposition: String?,
    mimeType: String?,
    referer: String?,
    isTrustedHost: (String) -> Boolean,
    onProcessingStarted: () -> Unit = {},
  ): WatermarkDownloadOutcome? {
    val appContext = context.applicationContext
    val cached =
      withContext(Dispatchers.IO) {
        downloadVideoToCache(
          context = appContext,
          url = url,
          userAgent = userAgent,
          contentDisposition = contentDisposition,
          mimeType = mimeType,
          referer = referer,
          isTrustedHost = isTrustedHost,
        )
      } ?: return null

    val cacheDir = cached.file.parentFile
    val outputFile = File(cacheDir, "wm_${System.currentTimeMillis()}.mp4")
    val username = TamashaDownloadHelper.extractUsernameFromFileName(cached.fileName)

    return try {
      onProcessingStarted()

      val watermarkSuccess =
        try {
          applyWatermarkWithMedia3(
            context = appContext,
            inputFile = cached.file,
            outputFile = outputFile,
            username = username,
          )
          outputFile.exists() && outputFile.length() > 0L
        } catch (ce: CancellationException) {
          throw ce
        } catch (_: Throwable) {
          false
        }

      withContext(Dispatchers.IO) {
        if (watermarkSuccess) {
          val saved =
            TamashaDownloadHelper.saveVideoFileToGallery(
              context = appContext,
              sourceFile = outputFile,
              suggestedFileName = cached.fileName,
            )
          if (saved.success) {
            WatermarkDownloadOutcome(
              result = saved,
              isWatermarked = true,
              folderLabel = "Movies/YouSeries",
            )
          } else {
            val fallback =
              TamashaDownloadHelper.saveFallbackVideoToDownloads(
                context = appContext,
                sourceFile = cached.file,
                suggestedFileName = cached.fileName,
              )
            WatermarkDownloadOutcome(
              result = fallback,
              isWatermarked = false,
              folderLabel = "Downloads/YouSeries",
            )
          }
        } else {
          val fallback =
            TamashaDownloadHelper.saveFallbackVideoToDownloads(
              context = appContext,
              sourceFile = cached.file,
              suggestedFileName = cached.fileName,
            )
          WatermarkDownloadOutcome(
            result = fallback,
            isWatermarked = false,
            folderLabel = "Downloads/YouSeries",
          )
        }
      }
    } finally {
      runCatching { cached.file.delete() }
      runCatching { outputFile.delete() }
    }
  }

  private fun downloadVideoToCache(
    context: Context,
    url: String,
    userAgent: String?,
    contentDisposition: String?,
    mimeType: String?,
    referer: String?,
    isTrustedHost: (String) -> Boolean,
  ): CachedVideoDownload? {
    val cacheDir = File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
    val targetFile = File(cacheDir, "raw_${System.currentTimeMillis()}.mp4")
    var currentUrl = url
    var connection: HttpURLConnection? = null

    return try {
      var redirects = 0
      while (redirects <= MAX_REDIRECTS) {
        val parsed = URL(currentUrl)
        val scheme = parsed.protocol.lowercase()
        if (scheme != "https") return null

        connection =
          (parsed.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            requestMethod = "GET"
            if (isTrustedHost(currentUrl)) {
              CookieManager.getInstance()
                .getCookie(currentUrl)
                ?.takeIf { it.isNotBlank() }
                ?.let { setRequestProperty("Cookie", it) }
            }
            userAgent?.takeIf { it.isNotBlank() }?.let { setRequestProperty("User-Agent", it) }
            referer?.takeIf { it.isNotBlank() }?.let { setRequestProperty("Referer", it) }
          }

        val code = connection.responseCode
        if (code in 300..399) {
          val location = connection.getHeaderField("Location")?.takeIf { it.isNotBlank() }
          connection.disconnect()
          if (location == null) return null
          currentUrl = URL(parsed, location).toString()
          redirects++
          continue
        }

        if (code !in 200..299) return null

        val headerDisposition =
          connection.getHeaderField("Content-Disposition") ?: contentDisposition
        val headerMime = connection.contentType?.substringBefore(';')?.trim() ?: mimeType
        val resolvedName =
          TamashaDownloadHelper.sanitizeFileName(
            URLUtil.guessFileName(currentUrl, headerDisposition, headerMime)
          )

        connection.inputStream.use { input ->
          FileOutputStream(targetFile).use { output -> input.copyTo(output, bufferSize = 64 * 1024) }
        }

        if (targetFile.length() <= 0L) {
          targetFile.delete()
          return null
        }

        return CachedVideoDownload(file = targetFile, fileName = resolvedName)
      }
      targetFile.delete()
      null
    } catch (_: Exception) {
      targetFile.delete()
      null
    } finally {
      connection?.disconnect()
    }
  }

  private fun readVideoMetadata(file: File): VideoMetadata {
    val retriever = MediaMetadataRetriever()
    return try {
      retriever.setDataSource(file.absolutePath)
      val rawWidth =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
          ?: 1080
      val rawHeight =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
          ?: 1920
      val rotation =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
          ?: 0
      val durationMs =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
          ?: 0L

      val (orientedW, orientedH) =
        if (rotation == 90 || rotation == 270) {
          rawHeight to rawWidth
        } else {
          rawWidth to rawHeight
        }
      VideoMetadata(
        width = orientedW.coerceAtLeast(16),
        height = orientedH.coerceAtLeast(16),
        durationMs = durationMs.coerceAtLeast(0L),
      )
    } finally {
      runCatching { retriever.release() }
    }
  }

  @OptIn(UnstableApi::class)
  private suspend fun applyWatermarkWithMedia3(
    context: Context,
    inputFile: File,
    outputFile: File,
    username: String,
  ) {
    val metadata = withContext(Dispatchers.IO) { readVideoMetadata(inputFile) }
    val scaleFactor =
      min(1f, MAX_OVERLAY_DIM_PX.toFloat() / max(metadata.width, metadata.height).toFloat())
    val overlayW = max(16, (metadata.width * scaleFactor).roundToInt())
    val overlayH = max(16, (metadata.height * scaleFactor).roundToInt())
    val scaleX = metadata.width.toFloat() / overlayW.toFloat()
    val scaleY = metadata.height.toFloat() / overlayH.toFloat()

    val durationUs = metadata.durationMs * 1_000L
    val outroStartUs = if (durationUs > OUTRO_DURATION_US) durationUs - OUTRO_DURATION_US else 0L

    val (floatingBitmap, outroBitmap) =
      withContext(Dispatchers.Default) {
        val iconBitmap = loadLauncherIconBitmap(context, max(96, (min(overlayW, overlayH) * 0.24f).roundToInt()))
        try {
          val floating = renderFloatingWatermarkBitmap(overlayW, overlayH, iconBitmap, username)
          val outro = renderOutroWatermarkBitmap(overlayW, overlayH, iconBitmap, username)
          floating to outro
        } finally {
          if (!iconBitmap.isRecycled) {
            iconBitmap.recycle()
          }
        }
      }

    val overlay =
      YouSeriesWatermarkOverlay(
        floatingBitmap = floatingBitmap,
        outroBitmap = outroBitmap,
        outroStartUs = outroStartUs,
        scaleX = scaleX,
        scaleY = scaleY,
      )

    withContext(Dispatchers.Main) {
      suspendCancellableCoroutine<Unit> { continuation ->
        val transformer =
          Transformer.Builder(context)
            .addListener(
              object : Transformer.Listener {
                override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: ExportResult) {
                  if (continuation.isActive) {
                    continuation.resume(Unit)
                  }
                }

                override fun onError(
                  composition: androidx.media3.transformer.Composition,
                  exportResult: ExportResult,
                  exportException: ExportException,
                ) {
                  if (continuation.isActive) {
                    continuation.resumeWithException(exportException)
                  }
                }
              }
            )
            .build()

        continuation.invokeOnCancellation {
          runCatching { transformer.cancel() }
        }

        val mediaItem = MediaItem.fromUri(Uri.fromFile(inputFile))
        val effects = Effects(emptyList(), listOf<Effect>(OverlayEffect(listOf(overlay))))
        val editedMediaItem = EditedMediaItem.Builder(mediaItem).setEffects(effects).build()

        if (outputFile.exists()) outputFile.delete()
        transformer.start(editedMediaItem, outputFile.absolutePath)
      }
    }
  }

  private fun loadLauncherIconBitmap(context: Context, sizePx: Int): Bitmap {
    val drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
    val rawBitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val rawCanvas = Canvas(rawBitmap)
    if (drawable != null) {
      drawable.setBounds(0, 0, sizePx, sizePx)
      drawable.draw(rawCanvas)
    } else {
      rawCanvas.drawColor(Color.rgb(225, 48, 108))
    }

    // Clip cleanly to a rounded square icon matching modern launcher aesthetics
    val rounded = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(rounded)
    val paint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = BitmapShader(rawBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
      }
    val radius = sizePx * 0.24f
    canvas.drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), radius, radius, paint)
    rawBitmap.recycle()
    return rounded
  }

  private fun renderFloatingWatermarkBitmap(
    width: Int,
    height: Int,
    iconBitmap: Bitmap,
    username: String,
  ): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val minDim = min(width, height).toFloat()

    val iconSize = (minDim * 0.068f).coerceIn(30f, 84f)
    val textSize = (iconSize * 0.62f).coerceIn(18f, 44f)
    val label = "@$username"

    val textPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        this.textSize = textSize
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setShadowLayer(textSize * 0.24f, 0f, 2f, Color.argb(190, 0, 0, 0))
      }

    val textWidth = textPaint.measureText(label)
    val hPad = iconSize * 0.34f
    val vPad = iconSize * 0.20f
    val gap = iconSize * 0.28f
    val pillWidth = hPad + iconSize + gap + textWidth + hPad
    val pillHeight = iconSize + vPad * 2f

    // Floating on the right side (Instagram Reels style), clear of edges and UI corners
    val rightMargin = width * 0.045f
    val pillRight = width - rightMargin
    val pillLeft = (pillRight - pillWidth).coerceAtLeast(width * 0.04f)
    val pillCenterY = height * 0.64f
    val pillTop = pillCenterY - pillHeight / 2f
    val pillBottom = pillCenterY + pillHeight / 2f

    val bgPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(115, 0, 0, 0)
      }
    val pillRect = RectF(pillLeft, pillTop, pillRight, pillBottom)
    canvas.drawRoundRect(pillRect, pillHeight / 2f, pillHeight / 2f, bgPaint)

    val iconLeft = pillLeft + hPad
    val iconTop = pillCenterY - iconSize / 2f
    val iconRect = RectF(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize)
    canvas.drawBitmap(iconBitmap, null, iconRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

    val fontMetrics = textPaint.fontMetrics
    val textBaseline = pillCenterY - (fontMetrics.ascent + fontMetrics.descent) / 2f
    canvas.drawText(label, iconLeft + iconSize + gap, textBaseline, textPaint)

    return bitmap
  }

  private fun renderOutroWatermarkBitmap(
    width: Int,
    height: Int,
    iconBitmap: Bitmap,
    username: String,
  ): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val minDim = min(width, height).toFloat()

    // Dim the video cleanly for the final 2-second YouSeries end card
    canvas.drawColor(Color.argb(185, 0, 0, 0))

    val iconSize = (minDim * 0.24f).coerceIn(88f, 240f)
    val textSize = (minDim * 0.062f).coerceIn(26f, 62f)
    val label = "@$username"

    val textPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        this.textSize = textSize
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setShadowLayer(textSize * 0.2f, 0f, 3f, Color.argb(170, 0, 0, 0))
      }

    val gap = iconSize * 0.22f
    val fontMetrics = textPaint.fontMetrics
    val textHeight = fontMetrics.descent - fontMetrics.ascent
    val totalHeight = iconSize + gap + textHeight
    val startY = (height - totalHeight) / 2f

    val centerX = width / 2f
    val iconLeft = centerX - iconSize / 2f
    val iconTop = startY
    val iconRect = RectF(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize)

    // Subtle soft white border halo around centered logo
    val haloPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(65, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = (iconSize * 0.025f).coerceAtLeast(2f)
      }
    val radius = iconSize * 0.24f
    canvas.drawRoundRect(iconRect, radius, radius, haloPaint)
    canvas.drawBitmap(iconBitmap, null, iconRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

    val textBaseline = iconTop + iconSize + gap - fontMetrics.ascent
    canvas.drawText(label, centerX, textBaseline, textPaint)

    return bitmap
  }
}

@OptIn(UnstableApi::class)
private class YouSeriesWatermarkOverlay(
  private val floatingBitmap: Bitmap,
  private val outroBitmap: Bitmap,
  private val outroStartUs: Long,
  scaleX: Float,
  scaleY: Float,
) : BitmapOverlay() {

  private val fullFrameSettings: OverlaySettings =
    StaticOverlaySettings.Builder()
      .setBackgroundFrameAnchor(0f, 0f)
      .setOverlayFrameAnchor(0f, 0f)
      .setScale(scaleX, scaleY)
      .build()

  override fun getBitmap(presentationTimeUs: Long): Bitmap {
    return if (presentationTimeUs >= outroStartUs) outroBitmap else floatingBitmap
  }

  override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings = fullFrameSettings

  override fun release() {
    super.release()
    if (!floatingBitmap.isRecycled) {
      floatingBitmap.recycle()
    }
    if (!outroBitmap.isRecycled) {
      outroBitmap.recycle()
    }
  }
}
