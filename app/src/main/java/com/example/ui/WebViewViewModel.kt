package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed class WebErrorState {
  data object Offline : WebErrorState()

  data class PageError(val description: String, val errorCode: Int) : WebErrorState()
}

data class FileChooserRequest(
  val acceptTypes: List<String>,
  val isMultiple: Boolean,
  val isCaptureEnabled: Boolean,
)

data class WebUiState(
  val isSplashVisible: Boolean = true,
  val loadProgress: Int = 0,
  val isPageLoading: Boolean = true,
  val isRefreshing: Boolean = false,
  val canGoBack: Boolean = false,
  val currentUrl: String = WebViewViewModel.HOME_URL,
  val errorState: WebErrorState? = null,
  val isNetworkConnected: Boolean = true,
  val isCheckingConnection: Boolean = false,
  val fileChooserRequest: FileChooserRequest? = null,
  val showCameraRationaleDialog: Boolean = false,
  val showNotificationRationaleDialog: Boolean = false,
  val isFullscreenVideo: Boolean = false,
)

class WebViewViewModel : ViewModel() {

  private val _uiState = MutableStateFlow(WebUiState())
  val uiState: StateFlow<WebUiState> = _uiState.asStateFlow()

  private var minSplashElapsed = false
  private var initialLoadSettled = false

  init {
    viewModelScope.launch {
      delay(MIN_SPLASH_DURATION_MS)
      minSplashElapsed = true
      tryDismissSplash()
    }
    // Failsafe so splash never hangs indefinitely on slow mobile networks
    viewModelScope.launch {
      delay(MAX_SPLASH_DURATION_MS)
      initialLoadSettled = true
      minSplashElapsed = true
      tryDismissSplash()
    }
  }

  private fun tryDismissSplash() {
    if (minSplashElapsed && initialLoadSettled) {
      _uiState.update { state ->
        if (state.isSplashVisible) state.copy(isSplashVisible = false) else state
      }
    }
  }

  fun onNetworkStatusChanged(isConnected: Boolean) {
    _uiState.update { it.copy(isNetworkConnected = isConnected) }
  }

  fun onPageStarted(url: String?) {
    _uiState.update { state ->
      state.copy(
        isPageLoading = true,
        currentUrl = url ?: state.currentUrl,
        loadProgress = state.loadProgress.coerceAtLeast(10),
      )
    }
  }

  fun onProgressChanged(progress: Int) {
    val clamped = progress.coerceIn(0, 100)
    _uiState.update { state ->
      state.copy(
        loadProgress = clamped,
        isPageLoading = clamped < 100,
        isRefreshing = if (clamped >= 100) false else state.isRefreshing,
      )
    }
    if (clamped >= 90) {
      initialLoadSettled = true
      tryDismissSplash()
    }
  }

  fun onPageFinished(url: String?, canGoBack: Boolean) {
    _uiState.update { state ->
      state.copy(
        isPageLoading = false,
        loadProgress = 100,
        isRefreshing = false,
        isCheckingConnection = false,
        canGoBack = canGoBack,
        currentUrl = url ?: state.currentUrl,
      )
    }
    initialLoadSettled = true
    tryDismissSplash()
  }

  fun onHistoryUpdated(url: String?, canGoBack: Boolean) {
    _uiState.update { state ->
      state.copy(
        canGoBack = canGoBack,
        currentUrl = url ?: state.currentUrl,
      )
    }
  }

  fun onOfflineDetected() {
    _uiState.update { state ->
      state.copy(
        isPageLoading = false,
        isRefreshing = false,
        isCheckingConnection = false,
        errorState = WebErrorState.Offline,
      )
    }
    initialLoadSettled = true
    tryDismissSplash()
  }

  fun onMainFrameError(description: String, errorCode: Int, isNetworkConnected: Boolean) {
    val mappedError =
      if (!isNetworkConnected || errorCode in OFFLINE_ERROR_CODES) {
        WebErrorState.Offline
      } else {
        WebErrorState.PageError(description = description, errorCode = errorCode)
      }
    _uiState.update { state ->
      state.copy(
        isPageLoading = false,
        isRefreshing = false,
        isCheckingConnection = false,
        errorState = mappedError,
      )
    }
    initialLoadSettled = true
    tryDismissSplash()
  }

  fun onRefreshStarted() {
    _uiState.update { state ->
      state.copy(
        isRefreshing = true,
        isPageLoading = true,
        loadProgress = 12,
      )
    }
  }

  fun onRefreshFinished() {
    _uiState.update { it.copy(isRefreshing = false) }
  }

  fun onRetryInitiated(isNetworkConnected: Boolean): Boolean {
    _uiState.update { it.copy(isCheckingConnection = true) }
    return if (isNetworkConnected) {
      _uiState.update {
        it.copy(
          errorState = null,
          isPageLoading = true,
          loadProgress = 10,
          isCheckingConnection = false,
        )
      }
      true
    } else {
      viewModelScope.launch {
        delay(RETRY_FEEDBACK_DELAY_MS)
        _uiState.update {
          it.copy(
            isCheckingConnection = false,
            errorState = WebErrorState.Offline,
          )
        }
      }
      false
    }
  }

  fun onReturnHome() {
    onNavigateToUrl(HOME_URL)
  }

  fun onNavigateToUrl(url: String) {
    _uiState.update {
      it.copy(
        errorState = null,
        currentUrl = url,
        isPageLoading = true,
        loadProgress = 10,
      )
    }
  }

  fun onShowFileChooser(request: FileChooserRequest) {
    _uiState.update { it.copy(fileChooserRequest = request) }
  }

  fun onDismissFileChooser() {
    _uiState.update { it.copy(fileChooserRequest = null) }
  }

  fun onShowCameraRationale(show: Boolean) {
    _uiState.update { it.copy(showCameraRationaleDialog = show) }
  }

  fun onShowNotificationRationale(show: Boolean) {
    _uiState.update { it.copy(showNotificationRationaleDialog = show) }
  }

  fun onFullscreenVideoChanged(isFullscreen: Boolean) {
    _uiState.update { it.copy(isFullscreenVideo = isFullscreen) }
  }

  companion object {
    const val HOME_URL = "https://www.tamasha.qd.je/"
    const val ALLOWED_HOST_SUFFIX = "tamasha.qd.je"
    private const val MIN_SPLASH_DURATION_MS = 1300L
    private const val MAX_SPLASH_DURATION_MS = 4500L
    private const val RETRY_FEEDBACK_DELAY_MS = 600L

    private val OFFLINE_ERROR_CODES =
      setOf(
        -2, // ERROR_HOST_LOOKUP
        -6, // ERROR_CONNECT
        -8, // ERROR_TIMEOUT
        -11, // ERROR_FAILED_SSL_HANDSHAKE handled carefully only if disconnected
      )
  }
}
