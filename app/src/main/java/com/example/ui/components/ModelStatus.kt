package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.connectivity.ConnectivityStatus
import com.example.domain.model.EngineConnectionState
import com.example.domain.model.EngineStatus
import com.example.domain.model.ModelDownloadInfo
import com.example.domain.model.ModelInstallStatus
import com.example.ui.theme.StatusIdleDark
import com.example.ui.theme.StatusIdleLight
import com.example.ui.theme.StatusOfflineDark
import com.example.ui.theme.StatusOfflineLight
import com.example.ui.theme.StatusOnlineDark
import com.example.ui.theme.StatusOnlineLight

@Composable
fun ModelStatus(
  engineStatus: EngineStatus,
  connectivity: ConnectivityStatus,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  compact: Boolean = false,
  activeDownloadInfo: ModelDownloadInfo? = null,
) {
  val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
  val readyColor = if (isDark) StatusOnlineDark else StatusOnlineLight
  val warnColor = if (isDark) StatusOfflineDark else StatusOfflineLight
  val idleColor = if (isDark) StatusIdleDark else StatusIdleLight

  val isLoaded = engineStatus.loadedModelId != null &&
    (engineStatus.state == EngineConnectionState.READY || engineStatus.state == EngineConnectionState.GENERATING)
  val isDownloading = activeDownloadInfo?.state == ModelInstallStatus.DOWNLOADING
  val isVerifying = activeDownloadInfo?.state == ModelInstallStatus.VERIFYING
  val percent = ((activeDownloadInfo?.progressFraction ?: 0f) * 100f).toInt().coerceIn(0, 100)

  val targetDotColor = when {
    engineStatus.state == EngineConnectionState.READY || engineStatus.state == EngineConnectionState.GENERATING -> readyColor
    engineStatus.state == EngineConnectionState.LOADING || isDownloading || isVerifying -> warnColor
    engineStatus.state == EngineConnectionState.ERROR -> MaterialTheme.colorScheme.error
    !connectivity.isOnline -> warnColor
    else -> idleColor
  }
  val dotColor by animateColorAsState(targetValue = targetDotColor, label = "status_dot")

  val statusLabel = when {
    engineStatus.state == EngineConnectionState.LOADING -> "Loading…"
    engineStatus.state == EngineConnectionState.GENERATING -> "Generating…"
    isLoaded && compact -> "${engineStatus.activeModelName.substringBefore(" ")} · ${engineStatus.activeBackend}"
    isLoaded -> "${engineStatus.activeModelName} (${engineStatus.activeBackend})"
    isDownloading && compact -> "Setup $percent%"
    isDownloading -> "Downloading $percent%"
    isVerifying -> "Verifying…"
    engineStatus.isDownloaded -> "Load model"
    !connectivity.isOnline -> "No model"
    else -> "Get model"
  }

  Row(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(50))
      .background(MaterialTheme.colorScheme.surfaceVariant)
      .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(50))
      .clickable(onClick = onClick)
      .padding(horizontal = 10.dp, vertical = 6.dp)
      .testTag("model_status_pill"),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.Center,
  ) {
    Box(
      modifier = Modifier
        .size(7.dp)
        .clip(CircleShape)
        .background(dotColor)
    )
    Spacer(modifier = Modifier.width(6.dp))
    Text(
      text = statusLabel,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun ConnectivityBadge(
  connectivity: ConnectivityStatus,
  modifier: Modifier = Modifier,
) {
  val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
  val color = if (connectivity.isOnline) {
    if (isDark) StatusOnlineDark else StatusOnlineLight
  } else {
    if (isDark) StatusOfflineDark else StatusOfflineLight
  }

  Row(
    modifier = modifier
      .clip(RoundedCornerShape(50))
      .background(color.copy(alpha = 0.14f))
      .padding(horizontal = 10.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .size(6.dp)
        .clip(CircleShape)
        .background(color)
    )
    Spacer(modifier = Modifier.width(6.dp))
    Text(
      text = if (connectivity.isOnline) "Online · ${connectivity.transportLabel}" else "Offline mode",
      style = MaterialTheme.typography.labelSmall,
      color = color,
    )
  }
}
