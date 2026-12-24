package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.TamashaAmber
import com.example.ui.theme.TamashaCrimson

@Composable
fun BottomLoadingProgressBar(
  progress: Int,
  visible: Boolean,
  modifier: Modifier = Modifier,
) {
  val animatedProgress by
    animateFloatAsState(
      targetValue = (progress.coerceIn(0, 100) / 100f),
      animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
      label = "bottom_progress_fraction",
    )

  val progressDescription = stringResource(id = R.string.progress_bar_cd)

  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(tween(140)) + slideInVertically { it },
    exit = fadeOut(tween(260)) + slideOutVertically { it },
    modifier = modifier,
  ) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .navigationBarsPadding()
          .padding(horizontal = 0.dp)
          .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
    ) {
      Canvas(
        modifier =
          Modifier.fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
            .testTag("bottom_loading_progress_bar")
            .semantics {
              contentDescription = progressDescription
              progressBarRangeInfo = ProgressBarRangeInfo(animatedProgress, 0f..1f)
            }
      ) {
        // Subtle track
        drawRect(
          color = TamashaCrimson.copy(alpha = 0.14f),
          size = size,
        )
        // Active gradient bar
        val fillWidth = (size.width * animatedProgress).coerceAtLeast(size.width * 0.06f)
        drawRoundRect(
          brush =
            Brush.horizontalGradient(
              colors = listOf(TamashaCrimson, TamashaAmber),
              startX = 0f,
              endX = fillWidth,
            ),
          size = Size(width = fillWidth, height = size.height),
          cornerRadius = CornerRadius(x = 4f, y = 4f),
        )
      }
    }
  }
}
