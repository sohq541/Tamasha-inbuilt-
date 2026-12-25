package com.example

import com.example.ui.WebErrorState
import com.example.ui.WebViewViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WebViewViewModelTest {

  private val testDispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun timeoutErrorWhileOnline_mapsToPageErrorNotOffline() = runTest(testDispatcher) {
    val vm = WebViewViewModel()
    vm.onMainFrameError(
      description = "ERR_CONNECTION_TIMED_OUT",
      errorCode = -8,
      isNetworkConnected = true,
    )

    val error = vm.uiState.value.errorState
    assertTrue("Expected PageError for timeout while online, got $error", error is WebErrorState.PageError)
    assertEquals(-8, (error as WebErrorState.PageError).errorCode)
    assertFalse(vm.uiState.value.isPageLoading)
  }

  @Test
  fun sslHandshakeErrorWhileOnline_mapsToPageErrorNotOffline() = runTest(testDispatcher) {
    val vm = WebViewViewModel()
    vm.onMainFrameError(
      description = "ERR_SSL_PROTOCOL_ERROR",
      errorCode = -11,
      isNetworkConnected = true,
    )

    val error = vm.uiState.value.errorState
    assertTrue("Expected PageError for SSL error while online, got $error", error is WebErrorState.PageError)
    assertEquals(-11, (error as WebErrorState.PageError).errorCode)
  }

  @Test
  fun hostLookupOrDisconnectedError_mapsToOffline() = runTest(testDispatcher) {
    val vm = WebViewViewModel()
    vm.onMainFrameError(
      description = "ERR_NAME_NOT_RESOLVED",
      errorCode = -2,
      isNetworkConnected = true,
    )
    assertEquals(WebErrorState.Offline, vm.uiState.value.errorState)

    vm.onMainFrameError(
      description = "ERR_CONNECTION_TIMED_OUT",
      errorCode = -8,
      isNetworkConnected = false,
    )
    assertEquals(WebErrorState.Offline, vm.uiState.value.errorState)
  }

  @Test
  fun retryWhenOnline_clearsErrorAndStartsLoading() = runTest(testDispatcher) {
    val vm = WebViewViewModel()
    vm.onOfflineDetected()
    assertEquals(WebErrorState.Offline, vm.uiState.value.errorState)

    val shouldReload = vm.onRetryInitiated(isNetworkConnected = true)
    assertTrue(shouldReload)
    assertNull(vm.uiState.value.errorState)
    assertTrue(vm.uiState.value.isPageLoading)
  }

  @Test
  fun retryWhenOffline_keepsOfflineStateAndStopsSpinner() = runTest(testDispatcher) {
    val vm = WebViewViewModel()
    vm.onOfflineDetected()

    val shouldReload = vm.onRetryInitiated(isNetworkConnected = false)
    assertFalse(shouldReload)
    assertTrue(vm.uiState.value.isCheckingConnection)

    advanceTimeBy(500L)
    assertFalse(vm.uiState.value.isCheckingConnection)
    assertEquals(WebErrorState.Offline, vm.uiState.value.errorState)
  }

  @Test
  fun pageFinishedAndReturnHome_updateStateCorrectly() = runTest(testDispatcher) {
    val vm = WebViewViewModel()
    vm.onMainFrameError("timeout", -8, isNetworkConnected = true)
    vm.onReturnHome()
    assertNull(vm.uiState.value.errorState)
    assertEquals(WebViewViewModel.HOME_URL, vm.uiState.value.currentUrl)
    assertTrue(vm.uiState.value.isPageLoading)

    vm.onPageFinished("https://www.tamasha.qd.je/reels/1", canGoBack = true)
    assertFalse(vm.uiState.value.isPageLoading)
    assertEquals(100, vm.uiState.value.loadProgress)
    assertTrue(vm.uiState.value.canGoBack)
  }
}
