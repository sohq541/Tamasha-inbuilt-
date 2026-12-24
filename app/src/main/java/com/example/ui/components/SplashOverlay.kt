package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.TamashaAmber
import com.example.ui.theme.TamashaCrimson
import com.example.ui.theme.TamashaDarkText
import com.example.ui.theme.TamashaDarkTextMuted
import com.example.ui.theme.TamashaNavy

@Composable
fun SplashOverlay(
  visible: Boolean,
  modifier: Modifier = Modifier,
) {
  var logoEntered by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { logoEntered = true }

  val logoScale by
    animateFloatAsState(
      targetValue = if (logoEntered) 1f else 0.72f,
      animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
      label = "splash_logo_scale",
    )

  val logoAlpha by
    animateFloatAsState(
      targetValue = if (logoEntered) 1f else 0f,
      animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
      label = "splash_logo_alpha",
    )

  val infiniteTransition = rememberInfiniteTransition(label = "splash_pulse")
  val pulseScale by
    infiniteTransition.animateFloat(
      initialValue = 0.94f,
      targetValue = 1.18f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "pulse_scale",
    )
  val pulseAlpha by
    infiniteTransition.animateFloat(
      initialValue = 0.34f,
      targetValue = 0.08f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "pulse_alpha",
    )
  val shimmerOffset by
    infiniteTransition.animateFloat(
      initialValue = -1f,
      targetValue = 2f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "shimmer_offset",
    )

  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(tween(100)),
    exit = fadeOut(tween(200)) + scaleOut(targetScale = 1.04f, animationSpec = tween(200)),
    modifier = modifier,
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .testTag("splash_overlay")
          .background(TamashaNavy)
          .drawBehind {
            drawCircle(
              brush =
                Brush.radialGradient(
                  colors =
                    listOf(
                      TamashaCrimson.copy(alpha = 0.24f),
                      TamashaAmber.copy(alpha = 0.06f),
                      Color.Transparent,
                    ),
                  center = Offset(size.width * 0.5f, size.height * 0.42f),
                  radius = size.minDimension * 0.72f,
                ),
              center = Offset(size.width * 0.5f, size.height * 0.42f),
              radius = size.minDimension * 0.72f,
            )
          },
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(horizontal = 32.dp),
      ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(168.dp)) {
          Box(
            modifier =
              Modifier.size(144.dp)
                .scale(pulseScale)
                .clip(CircleShape)
                .background(
                  Brush.radialGradient(
                    colors =
                      listOf(
                        TamashaCrimson.copy(alpha = pulseAlpha),
                        TamashaAmber.copy(alpha = pulseAlpha * 0.5f),
                        Color.Transparent,
                      )
                  )
                )
          )
          Image(
            painter = painterResource(id = R.drawable.img_tamasha_logo),
            contentDescription = stringResource(id = R.string.splash_logo_cd),
            contentScale = ContentScale.Crop,
            modifier =
              Modifier.size(128.dp)
                .scale(logoScale)
                .alpha(logoAlpha)
                .clip(RoundedCornerShape(32.dp)),
          )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
          text = stringResource(id = R.string.app_name),
          style =
            MaterialTheme.typography.displaySmall.copy(
              fontWeight = FontWeight.ExtraBold,
              letterSpacing = 1.2.sp,
            ),
          color = TamashaDarkText,
          modifier = Modifier.alpha(logoAlpha),
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
          text = stringResource(id = R.string.splash_tagline),
          style = MaterialTheme.typography.bodyMedium.copy(letterSpacing = 0.6.sp),
          color = TamashaDarkTextMuted,
          modifier = Modifier.alpha(logoAlpha),
        )
      }

      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 44.dp),
      ) {
        Box(
          modifier =
            Modifier.width(120.dp)
              .height(4.dp)
              .clip(CircleShape)
              .background(Color.White.copy(alpha = 0.12f))
              .drawBehind {
                val barWidth = size.width * 0.45f
                val startX = size.width * shimmerOffset - barWidth * 0.5f
                drawRoundRect(
                  brush =
                    Brush.horizontalGradient(
                      colors = listOf(Color.Transparent, TamashaCrimson, TamashaAmber, Color.Transparent),
                      startX = startX,
                      endX = startX + barWidth,
                    )
                )
              }
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
          text = stringResource(id = R.string.splash_loading),
          style = MaterialTheme.typography.labelMedium,
          color = TamashaDarkTextMuted.copy(alpha = 0.85f),
        )
      }
    }
  }
}
