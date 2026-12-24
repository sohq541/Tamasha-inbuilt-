package com.example.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

/**
 * Exposes native Android notification capabilities to trusted tamasha.qd.je pages
 * and bridges standard Web Notification API calls.
 */
class TamashaNotificationBridge(
  private val context: Context,
  private val isCurrentPageTrusted: () -> Boolean,
  private val onRequestPermission: () -> Unit,
) {
  private val mainHandler = Handler(Looper.getMainLooper())

  @JavascriptInterface
  fun isPermissionGranted(): Boolean {
    if (!isCurrentPageTrusted()) return false
    return TamashaNotificationHelper.hasNotificationPermission(context)
  }

  @JavascriptInterface
  fun requestPermission() {
    if (!isCurrentPageTrusted()) return
    mainHandler.post { onRequestPermission() }
  }

  @JavascriptInterface
  fun showNotification(title: String?, body: String?, targetUrl: String?): Boolean {
    if (!isCurrentPageTrusted()) return false
    val safeTitle = title?.take(120).orEmpty()
    val safeBody = body?.take(500).orEmpty()
    return TamashaNotificationHelper.showUpdateNotification(
      context = context,
      title = safeTitle,
      body = safeBody,
      targetUrl = targetUrl,
    )
  }
}

/**
 * Receives base64-encoded blob:/data: download payloads converted in JS by the trusted page.
 */
class TamashaDownloadBridge(
  private val isCurrentPageTrusted: () -> Boolean,
  private val onBase64Download: (base64: String, fileName: String?, mimeType: String?) -> Unit,
) {
  private val mainHandler = Handler(Looper.getMainLooper())

  @JavascriptInterface
  fun saveBase64(base64Data: String?, fileName: String?, mimeType: String?) {
    if (!isCurrentPageTrusted() || base64Data.isNullOrBlank()) return
    mainHandler.post { onBase64Download(base64Data, fileName, mimeType) }
  }
}

/**
 * Handles median.onesignal calls invoked by https://www.tamasha.qd.je/ without modifying the site.
 */
class MedianOneSignalBridge(
  private val isCurrentPageTrusted: () -> Boolean,
  private val onRegister: () -> Unit,
) {
  private val mainHandler = Handler(Looper.getMainLooper())

  @JavascriptInterface
  fun login(externalId: String?) {
    if (!isCurrentPageTrusted()) return
    val cleanId = externalId?.trim().orEmpty()
    if (cleanId.isNotEmpty()) {
      OneSignalManager.login(cleanId)
    }
  }

  @JavascriptInterface
  fun logout() {
    if (!isCurrentPageTrusted()) return
    OneSignalManager.logout()
  }

  @JavascriptInterface
  fun register() {
    if (!isCurrentPageTrusted()) return
    mainHandler.post { onRegister() }
  }
}

object TamashaWebScripts {
  /**
   * Lightweight script injected into trusted tamasha.qd.je pages to:
   * 1. Polyfill standard window.Notification onto the native Android Notification bridge.
   * 2. Provide helper conversion for blob: downloads triggered via <a download> or DownloadListener.
   */
  const val TRUSTED_BRIDGE_BOOTSTRAP_JS = """
    (function() {
      if (window.__tamashaNativeBridged) return;
      window.__tamashaNativeBridged = true;

      if (window.TamashaNotifications) {
        function NativeNotification(title, options) {
          var opts = options || {};
          var body = opts.body || '';
          var url = (opts.data && opts.data.url) ? opts.data.url : window.location.href;
          window.TamashaNotifications.showNotification(String(title || ''), String(body), String(url));
          this.title = title;
          this.body = body;
          this.close = function() {};
        }
        Object.defineProperty(NativeNotification, 'permission', {
          get: function() {
            return window.TamashaNotifications.isPermissionGranted() ? 'granted' : 'default';
          }
        });
        NativeNotification.requestPermission = function(cb) {
          window.TamashaNotifications.requestPermission();
          var status = window.TamashaNotifications.isPermissionGranted() ? 'granted' : 'default';
          if (typeof cb === 'function') cb(status);
          return Promise.resolve(status);
        };
        window.Notification = NativeNotification;
      }

      if (window.TamashaDownloader) {
        window.__tamashaFetchBlob = function(blobUrl, suggestedName, mimeType) {
          fetch(blobUrl)
            .then(function(res) { return res.blob(); })
            .then(function(blob) {
              var reader = new FileReader();
              reader.onloadend = function() {
                window.TamashaDownloader.saveBase64(
                  reader.result || '',
                  suggestedName || '',
                  mimeType || blob.type || ''
                );
              };
              reader.readAsDataURL(blob);
            })
            .catch(function() {});
        };
      }
    })();
  """

  /**
   * Injects a global stylesheet hiding both document and nested-container scrollbars
   * while keeping scrolling gestures fully functional.
   */
  const val HIDE_SCROLLBARS_JS = """
    (function() {
      var id = '__tamasha_hide_scrollbars';
      if (document.getElementById(id)) return;
      var style = document.createElement('style');
      style.id = id;
      style.type = 'text/css';
      style.textContent =
        'html, body, * { scrollbar-width: none !important; -ms-overflow-style: none !important; }' +
        'html::-webkit-scrollbar, body::-webkit-scrollbar, *::-webkit-scrollbar {' +
        ' display: none !important; width: 0 !important; height: 0 !important; background: transparent !important; }';
      var parent = document.head || document.documentElement;
      if (parent) parent.appendChild(style);
    })();
  """

  /**
   * Disables native text selection handles and the Copy / Select All / Web Search popup
   * on non-editable page content while keeping chat inputs and textareas fully usable.
   */
  const val DISABLE_TEXT_SELECTION_JS = """
    (function() {
      var id = '__tamasha_disable_selection';
      if (!document.getElementById(id)) {
        var style = document.createElement('style');
        style.id = id;
        style.type = 'text/css';
        style.textContent =
          'html, body, * {' +
          ' -webkit-user-select: none !important;' +
          ' user-select: none !important;' +
          ' -webkit-touch-callout: none !important; }' +
          'input, textarea, [contenteditable="true"], [contenteditable=""] {' +
          ' -webkit-user-select: text !important;' +
          ' user-select: text !important;' +
          ' -webkit-touch-callout: default !important; }';
        var parent = document.head || document.documentElement;
        if (parent) parent.appendChild(style);
      }
      if (window.__tamashaSelectionBlocked) return;
      window.__tamashaSelectionBlocked = true;
      var isEditable = function(node) {
        if (!node || !node.closest) return false;
        return Boolean(node.closest('input, textarea, [contenteditable="true"], [contenteditable=""]'));
      };
      document.addEventListener('selectstart', function(e) {
        if (!isEditable(e.target)) {
          e.preventDefault();
        }
      }, true);
      document.addEventListener('contextmenu', function(e) {
        if (!isEditable(e.target)) {
          e.preventDefault();
        }
      }, true);
    })();
  """

  /**
   * Exposes window.median.onesignal.{login, logout, register} and
   * window.median.onesignal.externalUserId.{set, remove} so the existing website
   * integrates directly with OneSignal Android SDK v5 without website changes.
   */
  const val MEDIAN_ONESIGNAL_BRIDGE_JS = """
    (function() {
      window.median = window.median || {};
      if (!window.MedianOneSignalBridge) return;
      if (window.median.onesignal && window.median.onesignal.__youSeriesBridged) return;
      var loginFn = function(externalId) {
        var id = '';
        if (typeof externalId === 'string' || typeof externalId === 'number') {
          id = String(externalId);
        } else if (externalId && typeof externalId === 'object') {
          id = String(externalId.externalId || externalId.id || '');
        }
        window.MedianOneSignalBridge.login(id);
        return Promise.resolve();
      };
      var logoutFn = function() {
        window.MedianOneSignalBridge.logout();
        return Promise.resolve();
      };
      window.median.onesignal = {
        __youSeriesBridged: true,
        login: loginFn,
        logout: logoutFn,
        register: function() {
          window.MedianOneSignalBridge.register();
          return Promise.resolve();
        },
        externalUserId: {
          set: function(params) {
            var value = (params && typeof params === 'object' && params.externalId !== undefined)
              ? params.externalId
              : params;
            return loginFn(value);
          },
          remove: function() {
            return logoutFn();
          }
        }
      };
    })();
  """

  val COMBINED_UI_POLISH_JS: String = HIDE_SCROLLBARS_JS + "\n" + DISABLE_TEXT_SELECTION_JS

  val COMBINED_TRUSTED_BOOTSTRAP_JS: String =
    HIDE_SCROLLBARS_JS +
      "\n" +
      DISABLE_TEXT_SELECTION_JS +
      "\n" +
      MEDIAN_ONESIGNAL_BRIDGE_JS +
      "\n" +
      TRUSTED_BRIDGE_BOOTSTRAP_JS
}
