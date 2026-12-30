package com.example.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.util.AppUpdateInfo

@Composable
fun AppUpdateDialog(
  updateInfo: AppUpdateInfo,
  onUpdateNow: () -> Unit,
  onLater: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onLater,
    modifier = Modifier.testTag("update_dialog"),
    icon = {
      Icon(
        imageVector = Icons.Rounded.SystemUpdate,
        contentDescription = stringResource(id = R.string.update_dialog_title),
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = stringResource(id = R.string.update_dialog_title),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
      )
    },
    text = {
      Column(modifier = Modifier.fillMaxWidth()) {
        Text(
          text = stringResource(id = R.string.update_dialog_message, updateInfo.versionName),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        if (updateInfo.releaseNotes.isNotBlank()) {
          Spacer(modifier = Modifier.height(12.dp))
          Text(
            text = stringResource(id = R.string.update_dialog_release_notes_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
          )
          Spacer(modifier = Modifier.height(6.dp))
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = updateInfo.releaseNotes,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier =
                Modifier.heightIn(max = 180.dp)
                  .verticalScroll(rememberScrollState())
                  .padding(12.dp),
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onUpdateNow,
        modifier = Modifier.heightIn(min = 48.dp).testTag("update_now_button"),
      ) {
        Text(text = stringResource(id = R.string.update_dialog_update_now))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onLater,
        modifier = Modifier.heightIn(min = 48.dp).testTag("update_later_button"),
      ) {
        Text(text = stringResource(id = R.string.update_dialog_later))
      }
    },
  )
}
