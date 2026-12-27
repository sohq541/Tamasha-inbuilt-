package com.example.ui.components

import android.content.ClipDescription
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.webkit.WebView
import androidx.core.view.ViewCompat
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import com.example.util.RichContentHelper

/**
 * WebView subclass adding native Google Gboard / IME Commit Content API support
 * (GIFs, WebP stickers, and PNG images) via both InputConnectionCompat and
 * ViewCompat.setOnReceiveContentListener.
 */
class RichContentWebView(
  context: Context,
  private val onRichMediaReceived: (
    uri: Uri,
    description: ClipDescription?,
    releasePermission: () -> Unit,
  ) -> Unit,
) : WebView(context) {

  init {
    ViewCompat.setOnReceiveContentListener(this, RichContentHelper.SUPPORTED_MIME_TYPES) {
      _,
      payload ->
      val split = payload.partition { item -> item.uri != null }
      val uriContent = split.first
      val remaining = split.second

      if (uriContent != null) {
        val clip = uriContent.clip
        val description = clip.description
        for (i in 0 until clip.itemCount) {
          val uri = clip.getItemAt(i).uri ?: continue
          if (RichContentHelper.resolveMimeType(context, uri, description) != null) {
            onRichMediaReceived(uri, description) {}
            break
          }
        }
      }

      remaining
    }
  }

  override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
    val baseConnection = super.onCreateInputConnection(outAttrs) ?: return null
    EditorInfoCompat.setContentMimeTypes(outAttrs, RichContentHelper.SUPPORTED_MIME_TYPES)

    val listener =
      InputConnectionCompat.OnCommitContentListener {
        inputContentInfo: InputContentInfoCompat,
        flags: Int,
        _: Bundle? ->
        val description = inputContentInfo.description
        val uri = inputContentInfo.contentUri
        if (RichContentHelper.resolveMimeType(context, uri, description) == null) {
          return@OnCommitContentListener false
        }

        val needsPermission =
          Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1 &&
            (flags and InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION) != 0

        if (needsPermission) {
          try {
            inputContentInfo.requestPermission()
          } catch (_: Exception) {
            return@OnCommitContentListener false
          }
        }

        onRichMediaReceived(uri, description) {
          if (needsPermission) {
            runCatching { inputContentInfo.releasePermission() }
          }
        }
        true
      }

    return InputConnectionCompat.createWrapper(baseConnection, outAttrs, listener)
  }
}
