package com.example.util

import android.content.ClipDescription
import android.content.Context
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import org.json.JSONObject

data class RichMediaPayload(
  val dataUrl: String,
  val base64: String,
  val fileName: String,
  val mimeType: String,
  val byteSize: Int,
)

sealed class RichMediaReadResult {
  data class Success(val payload: RichMediaPayload) : RichMediaReadResult()

  data object TooLarge : RichMediaReadResult()

  data object UnsupportedOrFailed : RichMediaReadResult()
}

/**
 * Safely validates, reads, encodes, and builds main-frame JS delivery scripts for
 * Gboard / IME Commit Content GIFs, WebP stickers, and PNG images.
 */
object RichContentHelper {
  val SUPPORTED_MIME_TYPES: Array<String> = arrayOf("image/gif", "image/webp", "image/png")
  const val MAX_RICH_MEDIA_BYTES: Int = 12 * 1024 * 1024

  fun isSupportedMimeType(mimeType: String?): Boolean {
    if (mimeType.isNullOrBlank()) return false
    val normalized = mimeType.substringBefore(';').trim().lowercase()
    return SUPPORTED_MIME_TYPES.any { it == normalized }
  }

  fun resolveMimeType(
    context: Context,
    uri: Uri,
    description: ClipDescription?,
  ): String? {
    if (description != null) {
      for (i in 0 until description.mimeTypeCount) {
        val candidate = description.getMimeType(i)?.substringBefore(';')?.trim()?.lowercase()
        if (isSupportedMimeType(candidate)) return candidate
      }
    }
    val resolverMime =
      runCatching { context.contentResolver.getType(uri) }
        .getOrNull()
        ?.substringBefore(';')
        ?.trim()
        ?.lowercase()
    return if (isSupportedMimeType(resolverMime)) resolverMime else null
  }

  fun buildFileName(mimeType: String, timestampMs: Long = System.currentTimeMillis()): String {
    val ext =
      when (mimeType.lowercase()) {
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        "image/png" -> "png"
        else -> "bin"
      }
    return "gboard_media_${timestampMs}.$ext"
  }

  fun readRichMedia(
    context: Context,
    uri: Uri,
    description: ClipDescription?,
  ): RichMediaReadResult {
    val mimeType =
      resolveMimeType(context, uri, description) ?: return RichMediaReadResult.UnsupportedOrFailed

    val bytes =
      try {
        context.contentResolver.openInputStream(uri)?.use { input ->
          val output = ByteArrayOutputStream()
          val buffer = ByteArray(16 * 1024)
          var total = 0
          while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > MAX_RICH_MEDIA_BYTES) {
              return RichMediaReadResult.TooLarge
            }
            output.write(buffer, 0, read)
          }
          output.toByteArray()
        } ?: return RichMediaReadResult.UnsupportedOrFailed
      } catch (_: SecurityException) {
        return RichMediaReadResult.UnsupportedOrFailed
      } catch (_: Exception) {
        return RichMediaReadResult.UnsupportedOrFailed
      }

    if (bytes.isEmpty()) return RichMediaReadResult.UnsupportedOrFailed

    val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
    val dataUrl = "data:$mimeType;base64,$base64"
    val fileName = buildFileName(mimeType)
    return RichMediaReadResult.Success(
      RichMediaPayload(
        dataUrl = dataUrl,
        base64 = base64,
        fileName = fileName,
        mimeType = mimeType,
        byteSize = bytes.size,
      )
    )
  }

  /**
   * Builds a main-frame-only JavaScript snippet that delivers the committed GIF/sticker
   * to the active comment/chat input via:
   * 1. CustomEvent('youseries:richcontent') with File + dataUrl
   * 2. Standard ClipboardEvent('paste') carrying a real File in DataTransfer
   * 3. Fallback assignment to the nearest compatible <input type="file"> if paste was unhandled
   */
  fun buildDeliverRichMediaJs(payload: RichMediaPayload): String {
    val safeBase64 = JSONObject.quote(payload.base64)
    val safeDataUrl = JSONObject.quote(payload.dataUrl)
    val safeName = JSONObject.quote(payload.fileName)
    val safeMime = JSONObject.quote(payload.mimeType)
    return """
      (function() {
        try {
          var b64 = $safeBase64;
          var dataUrl = $safeDataUrl;
          var fileName = $safeName;
          var mimeType = $safeMime;

          var binary = atob(b64);
          var len = binary.length;
          var bytes = new Uint8Array(len);
          for (var i = 0; i < len; i++) {
            bytes[i] = binary.charCodeAt(i);
          }

          var file = new File([bytes], fileName, { type: mimeType });
          var dt = new DataTransfer();
          dt.items.add(file);

          var active = document.activeElement && document.activeElement !== document.body
            ? document.activeElement
            : document.body;

          var customEvent = new CustomEvent('youseries:richcontent', {
            bubbles: true,
            cancelable: true,
            detail: {
              file: file,
              dataUrl: dataUrl,
              fileName: fileName,
              mimeType: mimeType
            }
          });
          var handled = !active.dispatchEvent(customEvent);
          if (!handled) {
            window.dispatchEvent(new CustomEvent('youseries:richcontent', {
              detail: {
                file: file,
                dataUrl: dataUrl,
                fileName: fileName,
                mimeType: mimeType
              }
            }));
          }

          if (!handled && typeof ClipboardEvent === 'function') {
            var pasteEvent = new ClipboardEvent('paste', {
              clipboardData: dt,
              bubbles: true,
              cancelable: true
            });
            handled = !active.dispatchEvent(pasteEvent);
          }

          if (!handled) {
            var scope = active.closest ? (active.closest('form, [role="dialog"], .modal, section, main') || document) : document;
            var inputs = scope.querySelectorAll('input[type="file"]');
            var targetInput = null;
            for (var j = 0; j < inputs.length; j++) {
              var inp = inputs[j];
              if (inp.disabled) continue;
              var accept = (inp.getAttribute('accept') || '').toLowerCase();
              var matches = !accept ||
                accept.indexOf('image/') !== -1 ||
                accept.indexOf('gif') !== -1 ||
                accept.indexOf('webp') !== -1 ||
                accept.indexOf('*/*') !== -1;
              if (matches) {
                targetInput = inp;
                break;
              }
            }
            if (!targetInput && scope !== document) {
              var allInputs = document.querySelectorAll('input[type="file"]');
              for (var k = 0; k < allInputs.length; k++) {
                var globalInp = allInputs[k];
                if (globalInp.disabled) continue;
                var gAccept = (globalInp.getAttribute('accept') || '').toLowerCase();
                if (!gAccept || gAccept.indexOf('image/') !== -1 || gAccept.indexOf('gif') !== -1 || gAccept.indexOf('*/*') !== -1) {
                  targetInput = globalInp;
                  break;
                }
              }
            }
            if (targetInput) {
              targetInput.files = dt.files;
              targetInput.dispatchEvent(new Event('input', { bubbles: true }));
              targetInput.dispatchEvent(new Event('change', { bubbles: true }));
              handled = true;
            }
          }
        } catch (e) {}
      })();
    """
  }
}
