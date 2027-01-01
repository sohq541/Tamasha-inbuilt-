package com.example.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import org.json.JSONObject

/**
 * Exposes native Android notification capabilities to trusted tamasha.qd.je pages
 * and bridges standard Web Notification API calls.
 */
class TamashaNotificationBridge(
  private val context: Context,
  private val bridgeToken: String,
  private val isCurrentPageTrusted: () -> Boolean,
  private val onRequestPermission: () -> Unit,
) {
  private val mainHandler = Handler(Looper.getMainLooper())

  private fun isAuthorized(token: String?): Boolean =
    token == bridgeToken && isCurrentPageTrusted()

  @JavascriptInterface
  fun isPermissionGranted(token: String?): Boolean {
    if (!isAuthorized(token)) return false
    return TamashaNotificationHelper.hasNotificationPermission(context)
  }

  @JavascriptInterface
  fun requestPermission(token: String?) {
    if (!isAuthorized(token)) return
    mainHandler.post { onRequestPermission() }
  }

  @JavascriptInterface
  fun showNotification(token: String?, title: String?, body: String?, targetUrl: String?): Boolean {
    if (!isAuthorized(token)) return false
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
  private val bridgeToken: String,
  private val isCurrentPageTrusted: () -> Boolean,
  private val onBase64Download: (base64: String, fileName: String?, mimeType: String?) -> Unit,
  private val onDownloadRejected: () -> Unit,
) {
  private val mainHandler = Handler(Looper.getMainLooper())

  @JavascriptInterface
  fun saveBase64(token: String?, base64Data: String?, fileName: String?, mimeType: String?) {
    if (token != bridgeToken || !isCurrentPageTrusted() || base64Data.isNullOrBlank()) return
    if (base64Data.length > TamashaDownloadHelper.MAX_BASE64_CHAR_LENGTH) {
      mainHandler.post { onDownloadRejected() }
      return
    }
    mainHandler.post { onBase64Download(base64Data, fileName, mimeType) }
  }
}

/**
 * Handles median.onesignal calls invoked by https://www.tamasha.qd.je/ without modifying the site.
 */
class MedianOneSignalBridge(
  private val bridgeToken: String,
  private val isCurrentPageTrusted: () -> Boolean,
  private val onRegister: () -> Unit,
) {
  private val mainHandler = Handler(Looper.getMainLooper())

  private fun isAuthorized(token: String?): Boolean =
    token == bridgeToken && isCurrentPageTrusted()

  @JavascriptInterface
  fun login(token: String?, externalId: String?) {
    if (!isAuthorized(token)) return
    val cleanId = externalId?.trim().orEmpty()
    if (cleanId.isNotEmpty()) {
      OneSignalManager.login(cleanId)
    }
  }

  @JavascriptInterface
  fun logout(token: String?) {
    if (!isAuthorized(token)) return
    OneSignalManager.logout()
  }

  @JavascriptInterface
  fun register(token: String?) {
    if (!isAuthorized(token)) return
    mainHandler.post { onRegister() }
  }
}

/**
 * Syncs the live website background/theme color to the native Android status bar,
 * navigation bar, and WebView surface so the app blends seamlessly edge-to-edge.
 */
class YouSeriesNativeUIBridge(
  private val bridgeToken: String,
  private val isCurrentPageTrusted: () -> Boolean,
  private val onThemeColorDetected: (argb: Int, isDark: Boolean) -> Unit,
) {
  private val mainHandler = Handler(Looper.getMainLooper())

  @JavascriptInterface
  fun reportSurfaceColor(token: String?, r: Int, g: Int, b: Int) {
    if (token != bridgeToken || !isCurrentPageTrusted()) return
    val cr = r.coerceIn(0, 255)
    val cg = g.coerceIn(0, 255)
    val cb = b.coerceIn(0, 255)
    val argb = (0xFF shl 24) or (cr shl 16) or (cg shl 8) or cb
    val luminance = (0.299 * cr + 0.587 * cg + 0.114 * cb) / 255.0
    val isDark = luminance < 0.5
    mainHandler.post { onThemeColorDetected(argb, isDark) }
  }
}

/**
 * Exposes dynamic YouSeries+ launcher icon switching to trusted tamasha.qd.je pages.
 */
class YouSeriesAppIconBridge(
  private val context: Context,
  private val bridgeToken: String,
  private val isCurrentPageTrusted: () -> Boolean,
  private val onIconChanged: (String) -> Unit,
  private val onOpenPicker: () -> Unit,
) {
  private val mainHandler = Handler(Looper.getMainLooper())

  private fun isAuthorized(token: String?): Boolean =
    token == bridgeToken && isCurrentPageTrusted()

  @JavascriptInterface
  fun setAppIcon(token: String?, iconKey: String?): Boolean {
    if (!isAuthorized(token)) return false
    val updated = AppIconManager.setAppIcon(context, iconKey)
    if (updated) {
      val activeKey = AppIconManager.getCurrentAppIcon(context)
      mainHandler.post { onIconChanged(activeKey) }
    }
    return updated
  }

  @JavascriptInterface
  fun getCurrentAppIcon(token: String?): String {
    if (!isAuthorized(token)) return AppIconOption.DEFAULT.key
    return AppIconManager.getCurrentAppIcon(context)
  }

  @JavascriptInterface
  fun openIconPicker(token: String?) {
    if (!isAuthorized(token)) return
    mainHandler.post { onOpenPicker() }
  }
}

object TamashaWebScripts {
  /**
   * Lightweight script injected into trusted tamasha.qd.je pages to:
   * 1. Polyfill standard window.Notification onto the native Android Notification bridge.
   * 2. Provide helper conversion for blob: downloads triggered via <a download> or DownloadListener.
   */
  fun buildTrustedBridgeBootstrapJs(bridgeToken: String): String {
    val quotedToken = JSONObject.quote(bridgeToken)
    return """
    (function() {
      if (window.__tamashaNativeBridged) return;
      window.__tamashaNativeBridged = true;
      var _token = $quotedToken;

      if (window.TamashaNotifications) {
        function NativeNotification(title, options) {
          var opts = options || {};
          var body = opts.body || '';
          var url = (opts.data && opts.data.url) ? opts.data.url : window.location.href;
          window.TamashaNotifications.showNotification(_token, String(title || ''), String(body), String(url));
          this.title = title;
          this.body = body;
          this.close = function() {};
        }
        Object.defineProperty(NativeNotification, 'permission', {
          get: function() {
            return window.TamashaNotifications.isPermissionGranted(_token) ? 'granted' : 'default';
          }
        });
        NativeNotification.requestPermission = function(cb) {
          window.TamashaNotifications.requestPermission(_token);
          var status = window.TamashaNotifications.isPermissionGranted(_token) ? 'granted' : 'default';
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
                  _token,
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
  }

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
  fun buildMedianOneSignalBridgeJs(bridgeToken: String): String {
    val quotedToken = JSONObject.quote(bridgeToken)
    return """
    (function() {
      window.median = window.median || {};
      if (!window.MedianOneSignalBridge) return;
      if (window.median.onesignal && window.median.onesignal.__youSeriesBridged) return;
      var _token = $quotedToken;
      var loginFn = function(externalId) {
        var id = '';
        if (typeof externalId === 'string' || typeof externalId === 'number') {
          id = String(externalId);
        } else if (externalId && typeof externalId === 'object') {
          id = String(externalId.externalId || externalId.id || '');
        }
        window.MedianOneSignalBridge.login(_token, id);
        return Promise.resolve();
      };
      var logoutFn = function() {
        window.MedianOneSignalBridge.logout(_token);
        return Promise.resolve();
      };
      window.median.onesignal = {
        __youSeriesBridged: true,
        login: loginFn,
        logout: logoutFn,
        register: function() {
          window.MedianOneSignalBridge.register(_token);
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
  }

  /**
   * Makes the web UI feel native like Instagram: locks mobile viewport (no accidental zoom),
   * kills gray/blue tap highlight boxes, disables ghost image dragging, removes 300ms click delay,
   * and syncs live dark/light surface color to Android system bars.
   */
  fun buildNativeInstagramPolishJs(bridgeToken: String): String {
    val quotedToken = JSONObject.quote(bridgeToken)
    return """
    (function() {
      var _token = $quotedToken;
      // 1. Lock viewport like a native app (no accidental pinch/double-tap zoom)
      var vp = document.querySelector('meta[name="viewport"]');
      if (!vp && document.head) {
        vp = document.createElement('meta');
        vp.name = 'viewport';
        document.head.appendChild(vp);
      }
      if (vp) {
        vp.setAttribute('content', 'width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover');
      }

      // 2. Native touch feel: no tap highlight flash, no image drag ghost, fast taps
      var styleId = '__youseries_native_polish';
      if (!document.getElementById(styleId)) {
        var style = document.createElement('style');
        style.id = styleId;
        style.type = 'text/css';
        style.textContent =
          'html, body, *, button, a, input, textarea, [role="button"] {' +
          ' -webkit-tap-highlight-color: transparent !important;' +
          ' outline: none !important; }' +
          'html, body {' +
          ' overscroll-behavior-x: none !important;' +
          ' touch-action: manipulation; }' +
          'img, video, svg, a {' +
          ' -webkit-user-drag: none !important;' +
          ' user-drag: none !important; }' +
          'div, section, main, article, ul, ol {' +
          ' -webkit-overflow-scrolling: touch; }';
        var parent = document.head || document.documentElement;
        if (parent) parent.appendChild(style);
      }

      // 3. Report actual computed surface color so Android status/nav bars match live theme
      if (!window.YouSeriesNativeUI) return;
      var lastReported = '';
      var parseColor = function(str) {
        if (!str || str === 'transparent') return null;
        var m = str.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)(?:,\s*([0-9.]+))?\)/);
        if (m) {
          var a = m[4] !== undefined ? parseFloat(m[4]) : 1;
          if (a < 0.85) return null;
          return [parseInt(m[1], 10), parseInt(m[2], 10), parseInt(m[3], 10)];
        }
        var h = str.trim().match(/^#([0-9a-f]{3}|[0-9a-f]{6})$/i);
        if (h) {
          var hex = h[1];
          if (hex.length === 3) {
            hex = hex[0] + hex[0] + hex[1] + hex[1] + hex[2] + hex[2];
          }
          return [
            parseInt(hex.slice(0, 2), 16),
            parseInt(hex.slice(2, 4), 16),
            parseInt(hex.slice(4, 6), 16)
          ];
        }
        return null;
      };
      var syncThemeColor = function() {
        try {
          var rootEl = document.querySelector('#root, #app, [data-reactroot], main');
          var metaTheme = document.querySelector('meta[name="theme-color"]');
          var candidates = [
            document.body ? getComputedStyle(document.body).backgroundColor : null,
            document.documentElement ? getComputedStyle(document.documentElement).backgroundColor : null,
            rootEl ? getComputedStyle(rootEl).backgroundColor : null,
            metaTheme ? metaTheme.getAttribute('content') : null
          ];
          var rgb = null;
          for (var i = 0; i < candidates.length; i++) {
            rgb = parseColor(candidates[i]);
            if (rgb) break;
          }
          if (!rgb) return;
          var key = rgb.join(',');
          if (key === lastReported) return;
          lastReported = key;
          window.YouSeriesNativeUI.reportSurfaceColor(_token, rgb[0], rgb[1], rgb[2]);
        } catch (e) {}
      };
      syncThemeColor();
      setTimeout(syncThemeColor, 180);
      setTimeout(syncThemeColor, 600);
      if (!window.__youSeriesThemeWatcher) {
        window.__youSeriesThemeWatcher = true;
        var scheduleSync = function() {
          setTimeout(syncThemeColor, 120);
          setTimeout(syncThemeColor, 420);
        };
        document.addEventListener('click', scheduleSync, true);
        window.addEventListener('popstate', scheduleSync);
        window.addEventListener('hashchange', scheduleSync);
        if (window.MutationObserver && document.documentElement) {
          var observer = new MutationObserver(syncThemeColor);
          observer.observe(document.documentElement, { attributes: true, attributeFilter: ['class', 'style', 'data-theme'] });
          if (document.body) {
            observer.observe(document.body, { attributes: true, attributeFilter: ['class', 'style', 'data-theme'] });
          }
        }
      }
    })();
  """
  }

  fun buildAppIconBridgeJs(bridgeToken: String): String {
    val quotedToken = JSONObject.quote(bridgeToken)
    return """
    (function() {
      if (!window.YouSeriesAppIconBridge) return;
      if (window.YouSeriesAppIcon && window.YouSeriesAppIcon.__youSeriesBridged) return;
      var _token = $quotedToken;
      window.YouSeriesAppIcon = {
        __youSeriesBridged: true,
        setAppIcon: function(iconKey) {
          return Boolean(window.YouSeriesAppIconBridge.setAppIcon(_token, String(iconKey || '')));
        },
        getCurrentAppIcon: function() {
          return String(window.YouSeriesAppIconBridge.getCurrentAppIcon(_token) || 'default');
        },
        openPicker: function() {
          window.YouSeriesAppIconBridge.openIconPicker(_token);
        }
      };
    })();
  """
  }

  fun buildCombinedUiPolishJs(bridgeToken: String): String =
    HIDE_SCROLLBARS_JS + "\n" + DISABLE_TEXT_SELECTION_JS + "\n" + buildNativeInstagramPolishJs(bridgeToken)

  fun buildCombinedTrustedBootstrapJs(bridgeToken: String): String =
    HIDE_SCROLLBARS_JS +
      "\n" +
      DISABLE_TEXT_SELECTION_JS +
      "\n" +
      buildNativeInstagramPolishJs(bridgeToken) +
      "\n" +
      buildMedianOneSignalBridgeJs(bridgeToken) +
      "\n" +
      buildAppIconBridgeJs(bridgeToken) +
      "\n" +
      buildTrustedBridgeBootstrapJs(bridgeToken)
}
