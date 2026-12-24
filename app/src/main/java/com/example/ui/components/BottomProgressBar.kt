package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
      animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
      label = "bottom_progress_fraction",
    )

  val progressDescription = stringResource(id = R.string.progress_bar_cd)

  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(tween(100)),
    exit = fadeOut(tween(220)),
    modifier = modifier,
  ) {
    Box(
      modifier = Modifier.fillMaxWidth().navigationBarsPadding()
    ) {
      Canvas(
        modifier =
          Modifier.fillMaxWidth()
            .height(2.5.dp)
            .testTag("bottom_loading_progress_bar")
            .semantics {
              contentDescription = progressDescription
              progressBarRangeInfo = ProgressBarRangeInfo(animatedProgress, 0f..1f)
            }
      ) {
        drawRect(
          color = Color.Transparent,
          size = size,
        )
        val fillWidth = (size.width * animatedProgress).coerceAtLeast(size.width * 0.05f)
        drawRoundRect(
          brush =
            Brush.horizontalGradient(
              colors = listOf(TamashaCrimson, TamashaAmber),
              startX = 0f,
              endX = fillWidth,
            ),
          size = Size(width = fillWidth, height = size.height),
          cornerRadius = CornerRadius(x = 3f, y = 3f),
        )
      }
    }
  }
}
