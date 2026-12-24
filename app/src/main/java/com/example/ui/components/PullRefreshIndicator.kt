package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun PullRefreshIndicatorOverlay(
  pullFraction: Float,
  isRefreshing: Boolean,
  modifier: Modifier = Modifier,
) {
  val targetVisible = isRefreshing || pullFraction > 0.04f
  val animatedOffset by
    animateFloatAsState(
      targetValue =
        when {
          isRefreshing -> 68f
          pullFraction > 0f -> (pullFraction * 78f).coerceAtMost(96f)
          else -> -52f
        },
      animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
      label = "pull_offset",
    )

  val animatedScale by
    animateFloatAsState(
      targetValue = if (targetVisible) (0.75f + 0.25f * pullFraction.coerceIn(0f, 1f)) else 0.5f,
      animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
      label = "pull_scale",
    )

  val animatedAlpha by
    animateFloatAsState(
      targetValue = if (targetVisible) 1f else 0f,
      animationSpec = spring(stiffness = Spring.StiffnessMedium),
      label = "pull_alpha",
    )

  Box(
    contentAlignment = Alignment.TopCenter,
    modifier = modifier.fillMaxWidth().statusBarsPadding().padding(top = 4.dp),
  ) {
    Surface(
      shape = CircleShape,
      color = MaterialTheme.colorScheme.surface,
      shadowElevation = 6.dp,
      tonalElevation = 4.dp,
      modifier =
        Modifier.offset { IntOffset(x = 0, y = animatedOffset.dp.roundToPx()) }
          .scale(animatedScale)
          .alpha(animatedAlpha)
          .size(44.dp)
          .testTag("pull_to_refresh_indicator"),
    ) {
      Box(contentAlignment = Alignment.Center) {
        if (isRefreshing) {
          CircularProgressIndicator(
            strokeWidth = 3.dp,
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
            modifier = Modifier.size(22.dp),
          )
        } else {
          val clamped = pullFraction.coerceIn(0f, 1f)
          CircularProgressIndicator(
            progress = { clamped * 0.85f },
            strokeWidth = 3.dp,
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            modifier = Modifier.size(22.dp).rotate(clamped * 220f),
          )
        }
      }
    }
  }
}
