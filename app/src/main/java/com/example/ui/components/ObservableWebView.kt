package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.WebView
import kotlin.math.abs

/**
 * WebView subclass that tracks vertical pull-down gestures strictly when scrolled to the top,
 * enabling smooth Compose pull-to-refresh without breaking native scrolling or horizontal carousels.
 */
class ObservableWebView(context: Context) : WebView(context) {

  var isRefreshEnabled: Boolean = true
  var isCurrentlyRefreshing: Boolean = false
  var onPullProgress: ((fraction: Float) -> Unit)? = null
  var onPullTriggered: (() -> Unit)? = null

  private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
  private val refreshThresholdPx = context.resources.displayMetrics.density * 88f
  private val maxPullPx = refreshThresholdPx * 1.6f

  private var startX = 0f
  private var startY = 0f
  private var isTrackingPull = false
  private var isPullCancelledByHorizontal = false
  private var currentPullFraction = 0f

  @SuppressLint("ClickableViewAccessibility")
  override fun onTouchEvent(event: MotionEvent): Boolean {
    if (!isRefreshEnabled || isCurrentlyRefreshing) {
      resetPullIfNeeded()
      return super.onTouchEvent(event)
    }

    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        startX = event.x
        startY = event.y
        isTrackingPull = false
        isPullCancelledByHorizontal = false
        currentPullFraction = 0f
      }

      MotionEvent.ACTION_MOVE -> {
        if (event.pointerCount > 1) {
          resetPullIfNeeded()
          return super.onTouchEvent(event)
        }

        val dx = event.x - startX
        val dy = event.y - startY

        if (!isTrackingPull) {
          if (!isPullCancelledByHorizontal && abs(dx) > touchSlop && abs(dx) > abs(dy)) {
            isPullCancelledByHorizontal = true
          }
          val atTop = scrollY <= 0
          if (atTop && !isPullCancelledByHorizontal && dy > touchSlop && abs(dy) > abs(dx) * 1.25f) {
            isTrackingPull = true
          }
        }

        if (isTrackingPull) {
          if (dy <= 0f || scrollY > 0) {
            resetPullIfNeeded()
            return super.onTouchEvent(event)
          }
          // Rubber-band resistance for tactile feel
          val damped = (dy - touchSlop) * 0.55f
          val fraction = (damped.coerceIn(0f, maxPullPx) / refreshThresholdPx)
          currentPullFraction = fraction
          onPullProgress?.invoke(fraction)
          return true
        }
      }

      MotionEvent.ACTION_UP,
      MotionEvent.ACTION_CANCEL -> {
        if (isTrackingPull) {
          val shouldRefresh = event.actionMasked == MotionEvent.ACTION_UP && currentPullFraction >= 1f
          isTrackingPull = false
          currentPullFraction = 0f
          if (shouldRefresh) {
            onPullProgress?.invoke(1f)
            onPullTriggered?.invoke()
          } else {
            onPullProgress?.invoke(0f)
          }
          val cancelEvent = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
          super.onTouchEvent(cancelEvent)
          cancelEvent.recycle()
          return true
        }
      }
    }

    return super.onTouchEvent(event)
  }

  private fun resetPullIfNeeded() {
    if (isTrackingPull || currentPullFraction > 0f) {
      isTrackingPull = false
      currentPullFraction = 0f
      onPullProgress?.invoke(0f)
    }
  }
}
