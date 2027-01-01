package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.AppIconPickerDialog
import com.example.ui.components.BottomLoadingProgressBar
import com.example.ui.components.CameraPermissionRationaleDialog
import com.example.ui.components.NotificationPermissionDialog
import com.example.ui.components.OfflineErrorScreen
import com.example.ui.components.RichContentWebView
import com.example.ui.components.SplashOverlay
import com.example.util.AppIconManager
import com.example.util.FileUploadHelper
import com.example.util.MedianOneSignalBridge
import com.example.util.NetworkMonitor
import com.example.util.OneSignalManager
import com.example.util.RichContentHelper
import com.example.util.RichMediaReadResult
import com.example.util.TamashaDownloadBridge
import com.example.util.TamashaDownloadHelper
import com.example.util.TamashaNotificationBridge
import com.example.util.TamashaNotificationHelper
import com.example.util.TamashaWebScripts
import com.example.util.VideoWatermarkProcessor
import com.example.util.YouSeriesAppIconBridge
import com.example.util.YouSeriesNativeUIBridge
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TamashaApp(
  viewModel: WebViewViewModel = viewModel(),
  deepLinkUrl: String? = null,
  onDeepLinkConsumed: () -> Unit = {},
  onCheckForUpdate: () -> Unit = {},
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val scope = rememberCoroutineScope()
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val darkTheme = isSystemInDarkTheme()
  val view = LocalView.current

  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var currentAppIconKey by remember { mutableStateOf(AppIconManager.getCurrentAppIcon(context)) }
  var showAppIconPicker by remember { mutableStateOf(false) }
  var showNativeMenu by remember { mutableStateOf(false) }
  var siteSurfaceColor by remember { mutableStateOf<Color?>(null) }
  var siteIsDark by remember { mutableStateOf<Boolean?>(null) }
  val fallbackSurfaceColor = MaterialTheme.colorScheme.background
  val targetSurfaceColor = siteSurfaceColor ?: fallbackSurfaceColor
  val animatedSurfaceColor by animateColorAsState(
    targetValue = targetSurfaceColor,
    label = "surface_color",
  )
  val effectiveIsDark = siteIsDark ?: darkTheme
  val targetSurfaceArgb = targetSurfaceColor.toArgb()

  LaunchedEffect(targetSurfaceArgb, webViewRef) {
    webViewRef?.setBackgroundColor(targetSurfaceArgb)
  }

  SideEffect {
    val activity = context.findActivity() ?: return@SideEffect
    val controller = WindowCompat.getInsetsController(activity.window, view)
    val useLightBars = !effectiveIsDark && !uiState.isSplashVisible && !uiState.isFullscreenVideo
    controller.isAppearanceLightStatusBars = useLightBars
    controller.isAppearanceLightNavigationBars = useLightBars
  }

  var lastBackPressTime by remember { mutableLongStateOf(0L) }

  // File upload, camera, notification & download runtime state
  var pendingFilePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
  var pendingCameraCaptureUri by remember { mutableStateOf<Uri?>(null) }
  var pendingCameraActionAfterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
  var pendingWebPermissionRequest by remember { mutableStateOf<PermissionRequest?>(null) }
  var pendingDownloadAction by remember { mutableStateOf<(() -> Unit)?>(null) }
  val activeDownloadIds = remember { mutableSetOf<Long>() }
  val currentPageTrusted = remember { AtomicBoolean(true) }
  val bridgeToken = remember { UUID.randomUUID().toString() }

  // Fullscreen HTML5 video view support
  var customFullscreenView by remember { mutableStateOf<View?>(null) }
  var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

  val exitConfirmMsg = stringResource(id = R.string.exit_confirm_snackbar)
  val cameraDeniedMsg = stringResource(id = R.string.camera_permission_denied_snackbar)
  val cameraSettingsAction = stringResource(id = R.string.camera_permission_settings)
  val cameraUnavailableMsg = stringResource(id = R.string.camera_unavailable_snackbar)
  val micDeniedMsg = stringResource(id = R.string.mic_permission_denied_snackbar)
  val externalAppErrorMsg = stringResource(id = R.string.external_app_error)
  val downloadFailedMsg = stringResource(id = R.string.download_failed_snackbar)
  val downloadNoViewerMsg = stringResource(id = R.string.download_no_viewer_snackbar)
  val downloadOpenAction = stringResource(id = R.string.download_open_action)
  val notificationDeniedMsg = stringResource(id = R.string.notification_permission_denied_snackbar)

  fun isTrustedTamashaUrl(rawUrl: String?): Boolean {
    if (rawUrl.isNullOrBlank()) return false
    val host = runCatching { Uri.parse(rawUrl).host?.lowercase() }.getOrNull().orEmpty()
    return host == WebViewViewModel.ALLOWED_HOST_SUFFIX ||
      host.endsWith(".${WebViewViewModel.ALLOWED_HOST_SUFFIX}")
  }

  fun showDownloadCompleteSnackbar(fileName: String, fileUri: Uri?, mimeType: String?) {
    scope.launch {
      val message = context.getString(R.string.download_completed_snackbar, fileName)
      val result =
        snackbarHostState.showSnackbar(
          message = message,
          actionLabel = if (fileUri != null) downloadOpenAction else null,
          duration = SnackbarDuration.Long,
        )
      if (result == SnackbarResult.ActionPerformed && fileUri != null) {
        val opened = TamashaDownloadHelper.openDownloadedFile(context, fileUri, mimeType)
        if (!opened) {
          snackbarHostState.showSnackbar(downloadNoViewerMsg)
        }
      }
    }
  }

  fun finishFileChooser(uris: Array<Uri>?) {
    pendingFilePathCallback?.onReceiveValue(uris)
    pendingFilePathCallback = null
    viewModel.onDismissFileChooser()
  }

  fun cancelWebPermissionRequest() {
    pendingWebPermissionRequest?.deny()
    pendingWebPermissionRequest = null
    viewModel.onShowCameraRationale(false)
  }

  fun exitFullscreenVideo() {
    customViewCallback?.onCustomViewHidden()
    customViewCallback = null
    customFullscreenView = null
    viewModel.onFullscreenVideoChanged(false)
    context.findActivity()?.let { activity ->
      WindowInsetsControllerCompat(activity.window, activity.window.decorView).apply {
        show(WindowInsetsCompat.Type.systemBars())
      }
    }
  }

  fun showCameraDeniedSnackbar() {
    scope.launch {
      val result =
        snackbarHostState.showSnackbar(
          message = cameraDeniedMsg,
          actionLabel = cameraSettingsAction,
          duration = SnackbarDuration.Long,
        )
      if (result == SnackbarResult.ActionPerformed) {
        val intent =
          Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
          }
        runCatching { context.startActivity(intent) }
      }
    }
  }

  // Activity Result Launchers for camera, Photo Picker, and Document Picker
  val takePictureLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
      val capturedUri = pendingCameraCaptureUri
      pendingCameraCaptureUri = null
      if (success && capturedUri != null) {
        finishFileChooser(arrayOf(capturedUri))
      } else {
        finishFileChooser(null)
      }
    }

  val singlePhotoPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      finishFileChooser(uri?.let { arrayOf(it) })
    }

  val multiPhotoPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
      finishFileChooser(if (uris.isNotEmpty()) uris.toTypedArray() else null)
    }

  val singleDocPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      finishFileChooser(uri?.let { arrayOf(it) })
    }

  val multiDocPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
      finishFileChooser(if (uris.isNotEmpty()) uris.toTypedArray() else null)
    }

  val cameraPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      val pendingAction = pendingCameraActionAfterPermission
      pendingCameraActionAfterPermission = null
      if (granted) {
        pendingAction?.invoke()
        pendingWebPermissionRequest?.let { req ->
          req.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
          pendingWebPermissionRequest = null
        }
      } else {
        if (pendingWebPermissionRequest != null) {
          cancelWebPermissionRequest()
        } else {
          finishFileChooser(null)
        }
        showCameraDeniedSnackbar()
      }
    }

  val webMediaPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
      val req = pendingWebPermissionRequest
      pendingWebPermissionRequest = null
      if (req == null) return@rememberLauncherForActivityResult

      val grantedResources = mutableListOf<String>()
      var deniedAudio = false
      var deniedCamera = false

      if (req.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
        val audioGranted =
          results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
              PackageManager.PERMISSION_GRANTED
        if (audioGranted) {
          grantedResources.add(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
        } else {
          deniedAudio = true
        }
      }

      if (req.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) {
        val cameraGranted =
          results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
              PackageManager.PERMISSION_GRANTED
        if (cameraGranted) {
          grantedResources.add(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
        } else {
          deniedCamera = true
        }
      }

      if (grantedResources.isNotEmpty()) {
        req.grant(grantedResources.toTypedArray())
      } else {
        req.deny()
      }

      if (deniedAudio || deniedCamera) {
        val message = if (deniedAudio && !deniedCamera) micDeniedMsg else cameraDeniedMsg
        scope.launch {
          val result =
            snackbarHostState.showSnackbar(
              message = message,
              actionLabel = cameraSettingsAction,
              duration = SnackbarDuration.Long,
            )
          if (result == SnackbarResult.ActionPerformed) {
            val intent =
              Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
              }
            runCatching { context.startActivity(intent) }
          }
        }
      }
    }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        OneSignalManager.onNotificationPermissionGranted()
      } else {
        scope.launch {
          val result =
            snackbarHostState.showSnackbar(
              message = notificationDeniedMsg,
              actionLabel = cameraSettingsAction,
              duration = SnackbarDuration.Long,
            )
          if (result == SnackbarResult.ActionPerformed) {
            val intent =
              Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
              }
            runCatching { context.startActivity(intent) }
          }
        }
      }
    }

  val legacyStoragePermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      val action = pendingDownloadAction
      pendingDownloadAction = null
      if (granted) {
        action?.invoke()
      } else {
        scope.launch { snackbarHostState.showSnackbar(downloadFailedMsg) }
      }
    }

  fun requestNotificationPermissionIfNeeded(showRationaleFirst: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    if (TamashaNotificationHelper.hasNotificationPermission(context)) return
    if (showRationaleFirst) {
      viewModel.onShowNotificationRationale(true)
    } else {
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
  }

  fun runWithLegacyStoragePermission(action: () -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      action()
      return
    }
    val granted =
      ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
        PackageManager.PERMISSION_GRANTED
    if (granted) {
      action()
    } else {
      pendingDownloadAction = action
      legacyStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }
  }

  fun handleBase64Download(base64Data: String, fileName: String?, mimeType: String?) {
    runWithLegacyStoragePermission {
      scope.launch {
        val result =
          withContext(Dispatchers.IO) {
            TamashaDownloadHelper.saveBase64FileToDownloads(
              context = context,
              base64Data = base64Data,
              suggestedFileName = fileName,
              mimeType = mimeType,
            )
          }
        if (result.success) {
          TamashaNotificationHelper.showDownloadCompleteNotification(
            context = context,
            fileName = result.fileName,
            fileUri = result.uri,
            mimeType = result.mimeType,
          )
          showDownloadCompleteSnackbar(result.fileName, result.uri, result.mimeType)
        } else {
          snackbarHostState.showSnackbar(downloadFailedMsg)
        }
      }
    }
  }

  fun launchCameraCapture() {
    val target = FileUploadHelper.createTempImageCaptureTarget(context)
    if (target == null) {
      scope.launch { snackbarHostState.showSnackbar(cameraUnavailableMsg) }
      finishFileChooser(null)
      return
    }
    pendingCameraCaptureUri = target.uri
    try {
      takePictureLauncher.launch(target.uri)
    } catch (_: ActivityNotFoundException) {
      pendingCameraCaptureUri = null
      scope.launch { snackbarHostState.showSnackbar(cameraUnavailableMsg) }
      finishFileChooser(null)
    }
  }

  fun requestCameraAndRun(action: () -> Unit) {
    val granted =
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    if (granted) {
      action()
    } else {
      pendingCameraActionAfterPermission = action
      val shouldShowRationale =
        context.findActivity()?.let {
          ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA)
        } ?: false
      if (shouldShowRationale) {
        viewModel.onShowCameraRationale(true)
      } else {
        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
      }
    }
  }

  fun openExternalUri(uri: Uri) {
    val intent = Intent(Intent.ACTION_VIEW, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    try {
      context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
      scope.launch { snackbarHostState.showSnackbar(externalAppErrorMsg) }
    }
  }

  fun loadDeepLinkIntoWebView(wv: WebView, target: String) {
    val safeUrl = TamashaNotificationHelper.sanitizeTargetUrl(target)
    viewModel.onNavigateToUrl(safeUrl)
    if (NetworkMonitor.isOnline(context)) {
      wv.post {
        wv.stopLoading()
        wv.loadUrl(safeUrl)
      }
    } else {
      viewModel.onOfflineDetected()
    }
  }

  // Route tapped local/Intent notification deep-link URLs into the WebView once initialized
  LaunchedEffect(deepLinkUrl, webViewRef) {
    val target = deepLinkUrl ?: return@LaunchedEffect
    val wv = webViewRef ?: return@LaunchedEffect
    loadDeepLinkIntoWebView(wv, target)
    onDeepLinkConsumed()
  }

  // Route tapped OneSignal notification click deep-link URLs directly into the WebView
  val oneSignalDeepLink by OneSignalManager.pendingDeepLinkUrl.collectAsStateWithLifecycle()
  LaunchedEffect(oneSignalDeepLink, webViewRef) {
    val target = oneSignalDeepLink ?: return@LaunchedEffect
    val wv = webViewRef ?: return@LaunchedEffect
    loadDeepLinkIntoWebView(wv, target)
    OneSignalManager.consumeDeepLinkUrl()
  }

  // Listen for DownloadManager completions for downloads triggered from Tamasha
  DisposableEffect(context) {
    val receiver =
      object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
          if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
          val downloadId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
          if (downloadId == -1L || !activeDownloadIds.remove(downloadId)) return
          val result = TamashaDownloadHelper.queryCompletedDownload(context, downloadId) ?: return
          if (result.success) {
            showDownloadCompleteSnackbar(result.fileName, result.uri, result.mimeType)
          } else {
            scope.launch { snackbarHostState.showSnackbar(downloadFailedMsg) }
          }
        }
      }
    val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
    ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
    onDispose {
      runCatching { context.unregisterReceiver(receiver) }
    }
  }

  // Observe real-time connectivity
  LaunchedEffect(Unit) {
    NetworkMonitor.observeConnectivity(context).collect { isConnected ->
      val wasOffline = uiState.errorState is WebErrorState.Offline
      viewModel.onNetworkStatusChanged(isConnected)
      if (isConnected && wasOffline) {
        if (viewModel.onRetryInitiated(true)) {
          val target = uiState.currentUrl.ifBlank { WebViewViewModel.HOME_URL }
          webViewRef?.loadUrl(target)
        }
      }
    }
  }

  // Sync WebView lifecycle with Activity lifecycle
  DisposableEffect(lifecycleOwner, webViewRef) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> webViewRef?.onResume()
        Lifecycle.Event.ON_PAUSE -> webViewRef?.onPause()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  // Clean up WebView & any pending callbacks on final dispose
  DisposableEffect(Unit) {
    onDispose {
      pendingFilePathCallback?.onReceiveValue(null)
      pendingFilePathCallback = null
      pendingWebPermissionRequest?.deny()
      pendingWebPermissionRequest = null
      webViewRef?.stopLoading()
      webViewRef?.destroy()
      webViewRef = null
    }
  }

  // Back button navigation stack handling
  BackHandler(enabled = true) {
    when {
      customFullscreenView != null -> exitFullscreenVideo()
      uiState.fileChooserRequest != null -> finishFileChooser(null)
      uiState.showNotificationRationaleDialog -> {
        viewModel.onShowNotificationRationale(false)
      }
      uiState.showCameraRationaleDialog -> {
        pendingCameraActionAfterPermission = null
        if (pendingWebPermissionRequest != null) {
          cancelWebPermissionRequest()
        } else {
          viewModel.onShowCameraRationale(false)
          finishFileChooser(null)
        }
      }
      uiState.errorState == null && webViewRef?.canGoBack() == true -> {
        webViewRef?.goBack()
      }
      else -> {
        val now = System.currentTimeMillis()
        if (now - lastBackPressTime <= EXIT_DOUBLE_PRESS_INTERVAL_MS) {
          context.findActivity()?.finish()
        } else {
          lastBackPressTime = now
          scope.launch {
            snackbarHostState.showSnackbar(
              message = exitConfirmMsg,
              duration = SnackbarDuration.Short,
            )
          }
        }
      }
    }
  }

  Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
      containerColor = animatedSurfaceColor,
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = {
        SnackbarHost(
          hostState = snackbarHostState,
          modifier = Modifier.navigationBarsPadding().imePadding(),
        )
      },
    ) { _ ->
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(animatedSurfaceColor)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
      ) {
        // Native Android WebView host with unobstructed scrolling inside all overlays/modals
        AndroidView(
          modifier = Modifier.fillMaxSize().testTag("tamasha_webview"),
          factory = { ctx ->
            RichContentWebView(
              context = ctx,
              onRichMediaReceived = { uri, description, releasePermission ->
                if (!currentPageTrusted.get()) {
                  releasePermission()
                } else {
                  scope.launch {
                    val result =
                      try {
                        withContext(Dispatchers.IO) {
                          RichContentHelper.readRichMedia(ctx, uri, description)
                        }
                      } finally {
                        releasePermission()
                      }
                    when (result) {
                      is RichMediaReadResult.Success -> {
                        if (currentPageTrusted.get()) {
                          webViewRef?.evaluateJavascript(
                            RichContentHelper.buildDeliverRichMediaJs(result.payload),
                            null,
                          )
                        }
                      }

                      RichMediaReadResult.TooLarge -> {
                        Toast.makeText(
                            ctx,
                            ctx.getString(R.string.rich_media_too_large_toast),
                            Toast.LENGTH_SHORT,
                          )
                          .show()
                      }

                      RichMediaReadResult.UnsupportedOrFailed -> {
                        Toast.makeText(
                            ctx,
                            ctx.getString(R.string.rich_media_failed_toast),
                            Toast.LENGTH_SHORT,
                          )
                          .show()
                      }
                    }
                  }
                }
              },
            ).apply {
              layoutParams =
                ViewGroup.LayoutParams(
                  ViewGroup.LayoutParams.MATCH_PARENT,
                  ViewGroup.LayoutParams.MATCH_PARENT,
                )

              setBackgroundColor(targetSurfaceArgb)
              setLayerType(View.LAYER_TYPE_HARDWARE, null)
              isNestedScrollingEnabled = true
              isLongClickable = false
              isVerticalScrollBarEnabled = false
              isHorizontalScrollBarEnabled = false
              isScrollbarFadingEnabled = false
              scrollBarSize = 0
              overScrollMode = View.OVER_SCROLL_NEVER

              settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                @Suppress("DEPRECATION")
                databaseEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                builtInZoomControls = false
                displayZoomControls = false
                setSupportZoom(false)
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                cacheMode = WebSettings.LOAD_DEFAULT
                offscreenPreRaster = true
                allowFileAccess = false
                allowContentAccess = true
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                userAgentString = "$userAgentString TamashaAndroidApp/1.0"
              }

              val webView = this
              CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(webView, true)
              }

              addJavascriptInterface(
                TamashaNotificationBridge(
                  context = ctx,
                  bridgeToken = bridgeToken,
                  isCurrentPageTrusted = { currentPageTrusted.get() },
                  onRequestPermission = {
                    requestNotificationPermissionIfNeeded(showRationaleFirst = true)
                  },
                ),
                "TamashaNotifications",
              )

              addJavascriptInterface(
                TamashaDownloadBridge(
                  bridgeToken = bridgeToken,
                  isCurrentPageTrusted = { currentPageTrusted.get() },
                  onBase64Download = { base64, name, mime ->
                    handleBase64Download(base64, name, mime)
                  },
                  onDownloadRejected = {
                    scope.launch { snackbarHostState.showSnackbar(downloadFailedMsg) }
                  },
                ),
                "TamashaDownloader",
              )

              addJavascriptInterface(
                MedianOneSignalBridge(
                  bridgeToken = bridgeToken,
                  isCurrentPageTrusted = { currentPageTrusted.get() },
                  onRegister = {
                    if (
                      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        !TamashaNotificationHelper.hasNotificationPermission(ctx)
                    ) {
                      requestNotificationPermissionIfNeeded(showRationaleFirst = true)
                    } else {
                      OneSignalManager.onNotificationPermissionGranted()
                    }
                  },
                ),
                "MedianOneSignalBridge",
              )

              addJavascriptInterface(
                YouSeriesNativeUIBridge(
                  bridgeToken = bridgeToken,
                  isCurrentPageTrusted = { currentPageTrusted.get() },
                  onThemeColorDetected = { argb, isDark ->
                    siteSurfaceColor = Color(argb)
                    siteIsDark = isDark
                  },
                ),
                "YouSeriesNativeUI",
              )

              addJavascriptInterface(
                YouSeriesAppIconBridge(
                  context = ctx,
                  bridgeToken = bridgeToken,
                  isCurrentPageTrusted = { currentPageTrusted.get() },
                  onIconChanged = { activeKey -> currentAppIconKey = activeKey },
                  onOpenPicker = {
                    currentAppIconKey = AppIconManager.getCurrentAppIcon(ctx)
                    showAppIconPicker = true
                  },
                ),
                "YouSeriesAppIconBridge",
              )

              setDownloadListener(
                DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                  val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return@DownloadListener
                  when (parsed.scheme?.lowercase()) {
                    "http",
                    "https" -> {
                      val pageReferer = this.url
                      runWithLegacyStoragePermission {
                        requestNotificationPermissionIfNeeded(showRationaleFirst = false)
                        if (TamashaDownloadHelper.isFilmDownloadUrl(url)) {
                          scope.launch {
                            Toast.makeText(
                                ctx,
                                ctx.getString(R.string.video_watermark_downloading),
                                Toast.LENGTH_SHORT,
                              )
                              .show()
                            val outcome =
                              VideoWatermarkProcessor.downloadWatermarkAndSave(
                                context = ctx,
                                url = url,
                                userAgent = userAgent,
                                contentDisposition = contentDisposition,
                                mimeType = mimeType,
                                referer = pageReferer,
                                isTrustedHost = { isTrustedTamashaUrl(it) },
                                onProcessingStarted = {
                                  scope.launch {
                                    Toast.makeText(
                                        ctx,
                                        ctx.getString(R.string.video_watermark_processing),
                                        Toast.LENGTH_SHORT,
                                      )
                                      .show()
                                  }
                                },
                              )
                            if (outcome != null && outcome.result.success) {
                              val res = outcome.result
                              TamashaNotificationHelper.showDownloadCompleteNotification(
                                context = ctx,
                                fileName = res.fileName,
                                fileUri = res.uri,
                                mimeType = res.mimeType,
                                folderLabel = outcome.folderLabel,
                              )
                              val toastMsg =
                                if (outcome.isWatermarked) {
                                  ctx.getString(R.string.video_watermark_saved_toast)
                                } else {
                                  ctx.getString(R.string.video_watermark_fallback_toast)
                                }
                              Toast.makeText(ctx, toastMsg, Toast.LENGTH_LONG).show()
                              showDownloadCompleteSnackbar(res.fileName, res.uri, res.mimeType)
                            } else {
                              Toast.makeText(
                                  ctx,
                                  ctx.getString(R.string.video_watermark_failed_toast),
                                  Toast.LENGTH_LONG,
                                )
                                .show()
                              snackbarHostState.showSnackbar(downloadFailedMsg)
                            }
                          }
                        } else {
                          val started =
                            TamashaDownloadHelper.enqueueHttpDownload(
                              context = ctx,
                              url = url,
                              userAgent = userAgent,
                              contentDisposition = contentDisposition,
                              mimeType = mimeType,
                              referer = pageReferer,
                            )
                          if (started != null) {
                            activeDownloadIds.add(started.downloadId)
                            scope.launch {
                              snackbarHostState.showSnackbar(
                                ctx.getString(R.string.download_started_snackbar, started.fileName)
                              )
                            }
                          } else {
                            scope.launch { snackbarHostState.showSnackbar(downloadFailedMsg) }
                          }
                        }
                      }
                    }

                    "data" -> {
                      val guessedName =
                        URLUtil.guessFileName(url, contentDisposition, mimeType)
                      handleBase64Download(url, guessedName, mimeType)
                    }

                    "blob" -> {
                      val guessedName =
                        URLUtil.guessFileName(url, contentDisposition, mimeType)
                      val safeUrl = JSONObject.quote(url)
                      val safeName = JSONObject.quote(guessedName)
                      val safeMime = JSONObject.quote(mimeType.orEmpty())
                      evaluateJavascript(
                        "window.__tamashaFetchBlob && window.__tamashaFetchBlob($safeUrl, $safeName, $safeMime);",
                        null,
                      )
                    }
                  }
                }
              )

              webViewClient =
                object : WebViewClient() {
                  override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                  ): Boolean {
                    val uri = request?.url ?: return false
                    val scheme = uri.scheme?.lowercase() ?: return false

                    if (scheme == "http" || scheme == "https") {
                      val host = uri.host?.lowercase().orEmpty()
                      val isTamashaHost =
                        host == WebViewViewModel.ALLOWED_HOST_SUFFIX ||
                          host.endsWith(".${WebViewViewModel.ALLOWED_HOST_SUFFIX}")
                      return if (isTamashaHost || request.isForMainFrame.not()) {
                        false
                      } else {
                        openExternalUri(uri)
                        true
                      }
                    }

                    // Non-web schemes (tel:, mailto:, sms:, whatsapp:, intent:, etc.)
                    if (scheme == "intent") {
                      return try {
                        val intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                        ctx.startActivity(intent)
                        true
                      } catch (_: Exception) {
                        val fallbackUrl =
                          runCatching {
                              Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                                .getStringExtra("browser_fallback_url")
                            }
                            .getOrNull()
                        if (!fallbackUrl.isNullOrBlank()) {
                          view?.loadUrl(fallbackUrl)
                        } else {
                          scope.launch { snackbarHostState.showSnackbar(externalAppErrorMsg) }
                        }
                        true
                      }
                    }

                    openExternalUri(uri)
                    return true
                  }

                  override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    val trusted = isTrustedTamashaUrl(url)
                    currentPageTrusted.set(trusted)
                    if (trusted) {
                      view?.evaluateJavascript(
                        TamashaWebScripts.buildMedianOneSignalBridgeJs(bridgeToken),
                        null,
                      )
                    }
                    viewModel.onPageStarted(url)
                  }

                  override fun onPageCommitVisible(view: WebView?, url: String?) {
                    super.onPageCommitVisible(view, url)
                    viewModel.onFirstContentVisible()
                    val trusted = isTrustedTamashaUrl(url)
                    val script =
                      if (trusted) {
                        TamashaWebScripts.buildCombinedUiPolishJs(bridgeToken) +
                          "\n" +
                          TamashaWebScripts.buildMedianOneSignalBridgeJs(bridgeToken)
                      } else {
                        TamashaWebScripts.buildCombinedUiPolishJs(bridgeToken)
                      }
                    view?.evaluateJavascript(script, null)
                  }

                  override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    val trusted = isTrustedTamashaUrl(url)
                    currentPageTrusted.set(trusted)
                    val script =
                      if (trusted) {
                        TamashaWebScripts.buildCombinedTrustedBootstrapJs(bridgeToken)
                      } else {
                        TamashaWebScripts.buildCombinedUiPolishJs(bridgeToken)
                      }
                    view?.evaluateJavascript(script, null)
                    viewModel.onPageFinished(url, view?.canGoBack() == true)
                  }

                  override fun doUpdateVisitedHistory(
                    view: WebView?,
                    url: String?,
                    isReload: Boolean,
                  ) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    currentPageTrusted.set(isTrustedTamashaUrl(url))
                    viewModel.onHistoryUpdated(url, view?.canGoBack() == true)
                  }

                  override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                  ) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) {
                      val online = NetworkMonitor.isOnline(ctx)
                      viewModel.onMainFrameError(
                        description = error?.description?.toString().orEmpty(),
                        errorCode = error?.errorCode ?: -1,
                        isNetworkConnected = online,
                      )
                    }
                  }
                }

              webChromeClient =
                object : WebChromeClient() {
                  override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    super.onProgressChanged(view, newProgress)
                    viewModel.onProgressChanged(newProgress)
                  }

                  override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?,
                  ): Boolean {
                    // Always release any stale callback before taking a new one
                    pendingFilePathCallback?.onReceiveValue(null)
                    pendingFilePathCallback = filePathCallback

                    val acceptTypes =
                      fileChooserParams?.acceptTypes?.toList()?.filter { it.isNotBlank() }
                        ?: emptyList()
                    val isMultiple =
                      fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                    val isCaptureEnabled = fileChooserParams?.isCaptureEnabled == true

                    if (isCaptureEnabled && FileUploadHelper.acceptsImages(acceptTypes)) {
                      requestCameraAndRun { launchCameraCapture() }
                    } else if (FileUploadHelper.canUsePhotoPicker(acceptTypes)) {
                      val mediaType = FileUploadHelper.resolvePhotoPickerMediaType(acceptTypes)
                      val pickerRequest = PickVisualMediaRequest(mediaType)
                      val mimeTypes = FileUploadHelper.resolveMimeTypes(acceptTypes)
                      try {
                        if (isMultiple) {
                          multiPhotoPickerLauncher.launch(pickerRequest)
                        } else {
                          singlePhotoPickerLauncher.launch(pickerRequest)
                        }
                      } catch (_: Exception) {
                        runCatching {
                          if (isMultiple) {
                            multiDocPickerLauncher.launch(mimeTypes)
                          } else {
                            singleDocPickerLauncher.launch(mimeTypes)
                          }
                        }.onFailure { finishFileChooser(null) }
                      }
                    } else {
                      val mimeTypes = FileUploadHelper.resolveMimeTypes(acceptTypes)
                      runCatching {
                        if (isMultiple) {
                          multiDocPickerLauncher.launch(mimeTypes)
                        } else {
                          singleDocPickerLauncher.launch(mimeTypes)
                        }
                      }.onFailure { finishFileChooser(null) }
                    }
                    return true
                  }

                  override fun onPermissionRequest(request: PermissionRequest?) {
                    if (request == null) return
                    val originHost = request.origin?.host?.lowercase().orEmpty()
                    val isTrustedOrigin =
                      originHost == WebViewViewModel.ALLOWED_HOST_SUFFIX ||
                        originHost.endsWith(".${WebViewViewModel.ALLOWED_HOST_SUFFIX}")

                    val wantsAudio =
                      request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                    val wantsVideo =
                      request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)

                    if (!isTrustedOrigin || (!wantsAudio && !wantsVideo)) {
                      request.deny()
                      return
                    }

                    val missingPermissions = mutableListOf<String>()
                    val immediatelyGrantedResources = mutableListOf<String>()

                    if (wantsAudio) {
                      val hasAudio =
                        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                          PackageManager.PERMISSION_GRANTED
                      if (hasAudio) {
                        immediatelyGrantedResources.add(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                      } else {
                        missingPermissions.add(Manifest.permission.RECORD_AUDIO)
                      }
                    }

                    if (wantsVideo) {
                      val hasCamera =
                        ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
                          PackageManager.PERMISSION_GRANTED
                      if (hasCamera) {
                        immediatelyGrantedResources.add(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                      } else {
                        missingPermissions.add(Manifest.permission.CAMERA)
                      }
                    }

                    if (missingPermissions.isEmpty()) {
                      request.grant(immediatelyGrantedResources.toTypedArray())
                    } else {
                      pendingWebPermissionRequest?.deny()
                      pendingWebPermissionRequest = request
                      webMediaPermissionLauncher.launch(missingPermissions.toTypedArray())
                    }
                  }

                  override fun onPermissionRequestCanceled(request: PermissionRequest?) {
                    super.onPermissionRequestCanceled(request)
                    if (pendingWebPermissionRequest == request) {
                      pendingWebPermissionRequest = null
                    }
                  }

                  override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                    if (customFullscreenView != null) {
                      callback?.onCustomViewHidden()
                      return
                    }
                    customFullscreenView = view
                    customViewCallback = callback
                    viewModel.onFullscreenVideoChanged(true)
                    ctx.findActivity()?.let { activity ->
                      WindowInsetsControllerCompat(activity.window, activity.window.decorView).apply {
                        hide(WindowInsetsCompat.Type.systemBars())
                        systemBarsBehavior =
                          WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                      }
                    }
                  }

                  override fun onHideCustomView() {
                    exitFullscreenVideo()
                  }
                }

              webViewRef = this

              val initialDeepLink = deepLinkUrl ?: OneSignalManager.pendingDeepLinkUrl.value
              val initialUrl =
                if (!initialDeepLink.isNullOrBlank()) {
                  OneSignalManager.consumeDeepLinkUrl()
                  onDeepLinkConsumed()
                  TamashaNotificationHelper.sanitizeTargetUrl(initialDeepLink)
                } else {
                  WebViewViewModel.HOME_URL
                }
              viewModel.onNavigateToUrl(initialUrl)
              if (NetworkMonitor.isOnline(ctx)) {
                loadUrl(initialUrl)
              } else {
                viewModel.onOfflineDetected()
              }
            }
          },
          update = { /* State updates are driven imperatively via webViewRef */ },
        )

        // Offline / error screen overlay
        uiState.errorState?.let { error ->
          OfflineErrorScreen(
            errorState = error,
            isChecking = uiState.isCheckingConnection,
            onRetry = {
              val online = NetworkMonitor.isOnline(context)
              if (viewModel.onRetryInitiated(online)) {
                val targetUrl = uiState.currentUrl.ifBlank { WebViewViewModel.HOME_URL }
                webViewRef?.loadUrl(targetUrl)
              }
            },
            onOpenSettings = {
              runCatching { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
            },
            onReturnHome = {
              if (NetworkMonitor.isOnline(context)) {
                viewModel.onReturnHome()
                webViewRef?.loadUrl(WebViewViewModel.HOME_URL)
              } else {
                viewModel.onOfflineDetected()
              }
            },
          )
        }
      }
    }

    // Bottom loading progress bar pinned cleanly over bottom edge above navigation bar
    if (uiState.errorState == null && !uiState.isFullscreenVideo && !uiState.isSplashVisible) {
      BottomLoadingProgressBar(
        progress = uiState.loadProgress,
        visible = uiState.isPageLoading && uiState.loadProgress < 100,
        modifier = Modifier.align(Alignment.BottomCenter),
      )
    }

    // Fullscreen HTML5 video container
    customFullscreenView?.let { videoView ->
      AndroidView(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        factory = { ctx ->
          FrameLayout(ctx).apply {
            (videoView.parent as? ViewGroup)?.removeView(videoView)
            addView(
              videoView,
              FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
              ),
            )
          }
        },
      )
    }

    // Subtle native app menu (edge-anchored so it never covers header or bottom bar icons)
    if (!uiState.isFullscreenVideo && !uiState.isSplashVisible && uiState.errorState == null) {
      Box(
        modifier =
          Modifier.align(Alignment.CenterEnd)
            .navigationBarsPadding()
            .padding(end = 4.dp),
      ) {
        IconButton(
          onClick = { showNativeMenu = true },
          modifier = Modifier.testTag("native_app_menu_button"),
        ) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
            tonalElevation = 2.dp,
            modifier = Modifier.size(34.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = stringResource(id = R.string.native_menu_cd),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
        DropdownMenu(
          expanded = showNativeMenu,
          onDismissRequest = { showNativeMenu = false },
        ) {
          DropdownMenuItem(
            text = { Text(text = stringResource(id = R.string.native_menu_change_icon)) },
            leadingIcon = {
              Icon(
                imageVector = Icons.Rounded.Palette,
                contentDescription = null,
              )
            },
            onClick = {
              showNativeMenu = false
              currentAppIconKey = AppIconManager.getCurrentAppIcon(context)
              showAppIconPicker = true
            },
            modifier = Modifier.testTag("menu_change_app_icon_item"),
          )
          DropdownMenuItem(
            text = { Text(text = stringResource(id = R.string.native_menu_check_update)) },
            leadingIcon = {
              Icon(
                imageVector = Icons.Rounded.SystemUpdate,
                contentDescription = null,
              )
            },
            onClick = {
              showNativeMenu = false
              onCheckForUpdate()
            },
            modifier = Modifier.testTag("menu_check_update_item"),
          )
        }
      }
    }

    // Animated brand splash screen overlay
    SplashOverlay(visible = uiState.isSplashVisible)

    // Custom App Icon Switcher picker dialog (YouSeries+)
    if (showAppIconPicker) {
      AppIconPickerDialog(
        currentIconKey = currentAppIconKey,
        onSelectIcon = { option ->
          val updated = AppIconManager.setAppIcon(context, option.key)
          if (updated) {
            currentAppIconKey = option.key
            val label = context.getString(option.labelRes)
            Toast.makeText(
                context,
                context.getString(R.string.app_icon_changed_toast, label),
                Toast.LENGTH_SHORT,
              )
              .show()
          } else {
            Toast.makeText(
                context,
                context.getString(R.string.app_icon_change_failed_toast),
                Toast.LENGTH_SHORT,
              )
              .show()
          }
        },
        onDismiss = { showAppIconPicker = false },
      )
    }

    // Camera permission rationale dialog
    if (uiState.showCameraRationaleDialog) {
      CameraPermissionRationaleDialog(
        onAllow = {
          viewModel.onShowCameraRationale(false)
          cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        },
        onDismiss = {
          viewModel.onShowCameraRationale(false)
          pendingCameraActionAfterPermission = null
          if (pendingWebPermissionRequest != null) {
            cancelWebPermissionRequest()
          } else {
            finishFileChooser(null)
          }
        },
      )
    }

    // Notification permission rationale dialog (Android 13+)
    if (uiState.showNotificationRationaleDialog) {
      NotificationPermissionDialog(
        onAllow = {
          viewModel.onShowNotificationRationale(false)
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
          }
        },
        onDismiss = { viewModel.onShowNotificationRationale(false) },
      )
    }
  }
}

private tailrec fun Context.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }

private const val EXIT_DOUBLE_PRESS_INTERVAL_MS = 2000L
