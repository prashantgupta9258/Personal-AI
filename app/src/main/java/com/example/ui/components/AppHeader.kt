package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.connectivity.ConnectivityStatus
import com.example.domain.model.EngineStatus
import com.example.domain.model.ModelDownloadInfo

@Composable
fun AppHeader(
  title: String,
  engineStatus: EngineStatus,
  connectivity: ConnectivityStatus,
  onOpenDrawer: () -> Unit,
  onOpenSettings: () -> Unit,
  onModelStatusClick: () -> Unit,
  modifier: Modifier = Modifier,
  showBackButton: Boolean = false,
  onBackClick: () -> Unit = {},
  showBrandLogo: Boolean = true,
  showSettingsShortcut: Boolean = true,
  showModelStatus: Boolean = true,
  showDivider: Boolean = true,
  activeDownloadInfo: ModelDownloadInfo? = null,
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .background(MaterialTheme.colorScheme.surface)
      .statusBarsPadding(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (showBackButton) {
        IconButton(
          onClick = onBackClick,
          modifier = Modifier.testTag("header_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = stringResource(R.string.cd_navigate_back),
            tint = MaterialTheme.colorScheme.onSurface,
          )
        }
      } else {
        IconButton(
          onClick = onOpenDrawer,
          modifier = Modifier.testTag("header_menu_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Menu,
            contentDescription = stringResource(R.string.cd_open_drawer),
            tint = MaterialTheme.colorScheme.onSurface,
          )
        }
      }

      if (showBrandLogo) {
        BrandLogo(size = 28.dp)
        Spacer(modifier = Modifier.width(10.dp))
      } else {
        Spacer(modifier = Modifier.width(4.dp))
      }

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (!connectivity.isOnline) {
          Text(
            text = "Offline · Local storage active",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
          )
        }
      }

      if (showModelStatus) {
        Spacer(modifier = Modifier.width(6.dp))
        ModelStatus(
          engineStatus = engineStatus,
          connectivity = connectivity,
          onClick = onModelStatusClick,
          compact = true,
          activeDownloadInfo = activeDownloadInfo,
        )
      }

      if (showSettingsShortcut) {
        IconButton(
          onClick = onOpenSettings,
          modifier = Modifier.testTag("header_settings_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Settings,
            contentDescription = stringResource(R.string.cd_open_settings),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
          )
        }
      }
    }

    if (showDivider) {
      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
    }
  }
}
