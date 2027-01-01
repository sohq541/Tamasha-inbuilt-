package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.util.AppIconManager
import com.example.util.AppIconOption

@Composable
fun AppIconPickerDialog(
  currentIconKey: String,
  onSelectIcon: (AppIconOption) -> Unit,
  onDismiss: () -> Unit,
) {
  val rows = AppIconManager.allOptions.chunked(2)

  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.testTag("app_icon_picker_dialog"),
    icon = {
      Icon(
        imageVector = Icons.Rounded.AutoAwesome,
        contentDescription = stringResource(id = R.string.app_icon_picker_title),
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = stringResource(id = R.string.app_icon_picker_title),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
      )
    },
    text = {
      Column(modifier = Modifier.fillMaxWidth()) {
        Text(
          text = stringResource(id = R.string.app_icon_picker_subtitle),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Column(
          verticalArrangement = Arrangement.spacedBy(10.dp),
          modifier =
            Modifier.fillMaxWidth()
              .heightIn(max = 420.dp)
              .verticalScroll(rememberScrollState())
              .padding(horizontal = 2.dp, vertical = 6.dp)
              .testTag("app_icon_picker_scroll_grid"),
        ) {
          rows.forEach { rowItems ->
            Row(
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              rowItems.forEach { option ->
                val isSelected = option.key == currentIconKey
                Box(modifier = Modifier.weight(1f)) {
                  AppIconGridCard(
                    option = option,
                    isSelected = isSelected,
                    onClick = { onSelectIcon(option) },
                  )
                }
              }
              if (rowItems.size == 1) {
                Spacer(modifier = Modifier.weight(1f))
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = 48.dp).testTag("app_icon_picker_done_button"),
      ) {
        Text(text = stringResource(id = R.string.app_icon_picker_close))
      }
    },
  )
}

@Composable
private fun AppIconGridCard(
  option: AppIconOption,
  isSelected: Boolean,
  onClick: () -> Unit,
) {
  val borderColor by animateColorAsState(
    targetValue =
      if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
    label = "icon_card_border",
  )
  val containerColor by animateColorAsState(
    targetValue =
      if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
      else MaterialTheme.colorScheme.surfaceContainerLow,
    label = "icon_card_bg",
  )
  val label = stringResource(id = option.labelRes)

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(16.dp),
    color = containerColor,
    border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
    modifier = Modifier.fillMaxWidth().testTag("app_icon_card_${option.key}"),
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
    ) {
      Box(
        modifier = Modifier.fillMaxWidth().height(72.dp),
        contentAlignment = Alignment.Center,
      ) {
        Image(
          painter = painterResource(id = option.previewDrawableRes),
          contentDescription = label,
          contentScale = ContentScale.Crop,
          modifier =
            Modifier.size(68.dp)
              .clip(RoundedCornerShape(16.dp))
              .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        if (isSelected) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.align(Alignment.TopEnd).size(22.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.CheckCircle,
              contentDescription = stringResource(id = R.string.app_icon_selected_cd),
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
      }
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(4.dp))
      if (option.isPlusExclusive) {
        Surface(
          shape = RoundedCornerShape(50),
          color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
          Text(
            text = stringResource(id = R.string.app_icon_plus_badge),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
          )
        }
      } else {
        Spacer(modifier = Modifier.height(18.dp))
      }
    }
  }
}
