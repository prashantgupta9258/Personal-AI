package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.LocalEngineRegistry
import com.example.data.connectivity.ConnectivityStatus
import com.example.data.util.FormatUtils
import com.example.domain.model.AiModelDescriptor
import com.example.domain.model.CompatibilityLevel
import com.example.domain.model.DeviceCapabilities
import com.example.domain.model.EngineConnectionState
import com.example.domain.model.EngineStatus
import com.example.domain.model.ModelCompatibility
import com.example.domain.model.ModelDownloadInfo
import com.example.domain.model.ModelInstallStatus
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.ConnectivityBadge
import com.example.ui.theme.StatusOfflineDark
import com.example.ui.theme.StatusOfflineLight
import com.example.ui.theme.StatusOnlineDark
import com.example.ui.theme.StatusOnlineLight

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModelsScreen(
  models: List<AiModelDescriptor>,
  selectedModelId: String,
  downloadStates: Map<String, ModelDownloadInfo>,
  compatibilities: Map<String, ModelCompatibility>,
  deviceCapabilities: DeviceCapabilities,
  modelsStorageBytes: Long,
  engineStatus: EngineStatus,
  connectivity: ConnectivityStatus,
  onSelectDefaultModel: (String) -> Unit,
  onDownloadModel: (AiModelDescriptor) -> Unit,
  onPauseDownload: (String) -> Unit,
  onDeleteModel: (AiModelDescriptor) -> Unit,
  onLoadModel: (AiModelDescriptor) -> Unit,
  onUnloadModel: () -> Unit,
  onRefreshDeviceInfo: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var modelToConfirmDownload by remember { mutableStateOf<AiModelDescriptor?>(null) }
  var modelToConfirmDelete by remember { mutableStateOf<AiModelDescriptor?>(null) }
  var filterVisionOnly by remember { mutableStateOf<Boolean?>(null) }

  val textReadyCount = remember(models, downloadStates) {
    models.count { !it.supportsVision && downloadStates[it.id]?.state == ModelInstallStatus.DOWNLOADED }
  }
  val visionReadyCount = remember(models, downloadStates) {
    models.count { it.supportsVision && downloadStates[it.id]?.state == ModelInstallStatus.DOWNLOADED }
  }
  val filteredModels = remember(models, filterVisionOnly) {
    when (filterVisionOnly) {
      true -> models.filter { it.supportsVision }
      false -> models.filterNot { it.supportsVision }
      null -> models
    }
  }

  val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
  val okColor = if (isDark) StatusOnlineDark else StatusOnlineLight
  val warnColor = if (isDark) StatusOfflineDark else StatusOfflineLight

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Active Engine Status Card
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 680.dp),
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Local AI Engine (LiteRT-LM)",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
          )
          ConnectivityBadge(connectivity = connectivity)
        }
        Text(
          text = engineStatus.detailMessage,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (engineStatus.loadedModelId != null) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = buildString {
                append("Backend: ${engineStatus.activeBackend}")
                if (engineStatus.lastTokensPerSecond > 0f) {
                  append(" · ${"%.1f".format(engineStatus.lastTokensPerSecond)} tok/s")
                }
              },
              style = MaterialTheme.typography.labelMedium,
              color = okColor,
            )
            OutlinedButton(
              onClick = onUnloadModel,
              shape = RoundedCornerShape(10.dp),
              enabled = engineStatus.state != EngineConnectionState.GENERATING,
              modifier = Modifier.testTag("unload_active_model_button"),
            ) {
              Text("Unload")
            }
          }
        }
      }
    }

    // Real Device Capabilities Card
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 680.dp),
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Outlined.Smartphone,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.secondary,
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "Device Capabilities",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          IconButton(
            onClick = onRefreshDeviceInfo,
            modifier = Modifier.testTag("refresh_device_caps_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Refresh,
              contentDescription = "Refresh device capabilities",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          CapabilityMetric(
            label = "RAM (avail / total)",
            value = "${FormatUtils.formatBytes(deviceCapabilities.availableRamBytes)} / ${FormatUtils.formatBytes(deviceCapabilities.totalRamBytes)}",
            modifier = Modifier.weight(1f),
          )
          CapabilityMetric(
            label = "Free storage",
            value = FormatUtils.formatBytes(deviceCapabilities.availableStorageBytes),
            modifier = Modifier.weight(1f),
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          CapabilityMetric(
            label = "Architecture / API",
            value = "${deviceCapabilities.primaryAbi} · API ${deviceCapabilities.androidSdkInt}",
            modifier = Modifier.weight(1f),
          )
          CapabilityMetric(
            label = "Models on disk",
            value = FormatUtils.formatBytes(modelsStorageBytes),
            modifier = Modifier.weight(1f),
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          CapabilityMetric(
            label = "Text models ready",
            value = if (textReadyCount > 0) "$textReadyCount downloaded" else "None yet",
            modifier = Modifier.weight(1f),
          )
          CapabilityMetric(
            label = "Vision models ready",
            value = if (visionReadyCount > 0) "$visionReadyCount downloaded" else "None yet",
            modifier = Modifier.weight(1f),
          )
        }
      }
    }

    // Filter Chips (All / Vision + Text / Text Only)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 680.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilterChip(
        selected = filterVisionOnly == null,
        onClick = { filterVisionOnly = null },
        label = { Text("All (${models.size})") },
        modifier = Modifier.testTag("models_filter_all"),
      )
      FilterChip(
        selected = filterVisionOnly == true,
        onClick = { filterVisionOnly = true },
        label = { Text("Vision + Text") },
        leadingIcon = { Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(16.dp)) },
        modifier = Modifier.testTag("models_filter_vision"),
      )
      FilterChip(
        selected = filterVisionOnly == false,
        onClick = { filterVisionOnly = false },
        label = { Text("Text only") },
        leadingIcon = { Icon(Icons.Outlined.TextFields, contentDescription = null, modifier = Modifier.size(16.dp)) },
        modifier = Modifier.testTag("models_filter_text"),
      )
    }

    Text(
      text = "Verified On-Device Models (.litertlm · Hugging Face)",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 680.dp)
        .padding(horizontal = 4.dp),
    )

    filteredModels.forEach { model ->
      val info = downloadStates[model.id] ?: ModelDownloadInfo(totalBytes = model.expectedSizeBytes)
      val compat = compatibilities[model.id]
      val isLoaded = engineStatus.loadedModelId == model.id
      val isLoadingThis = engineStatus.state == EngineConnectionState.LOADING && engineStatus.activeModelId == model.id
      val isDefault = model.id == selectedModelId

      val badgeColor = when (compat?.level) {
        CompatibilityLevel.COMPATIBLE -> okColor
        CompatibilityLevel.WARNING -> warnColor
        CompatibilityLevel.UNSUITABLE -> MaterialTheme.colorScheme.error
        null -> MaterialTheme.colorScheme.onSurfaceVariant
      }

      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
          width = if (isLoaded || isDefault) 1.5.dp else 1.dp,
          color = when {
            isLoaded -> okColor
            isDefault -> MaterialTheme.colorScheme.secondary
            else -> MaterialTheme.colorScheme.outline
          },
        ),
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 680.dp)
          .testTag("model_card_${model.id}"),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          // Header Row
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                  if (isLoaded) okColor.copy(alpha = 0.16f)
                  else MaterialTheme.colorScheme.surfaceVariant
                ),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Outlined.Memory,
                contentDescription = null,
                tint = if (isLoaded) okColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = model.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "${model.parameterSize} · ${model.quantization} · ${model.contextWindowTokens} ctx",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (isLoaded) {
              Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Loaded",
                tint = okColor,
                modifier = Modifier.size(22.dp),
              )
            }
          }

          Text(
            text = model.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          // Compatibility & Metadata Pills
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = if (model.supportsVision) {
                MaterialTheme.colorScheme.secondaryContainer
              } else {
                MaterialTheme.colorScheme.surfaceVariant
              },
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  imageVector = if (model.supportsVision) Icons.Outlined.Visibility else Icons.Outlined.TextFields,
                  contentDescription = null,
                  tint = if (model.supportsVision) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                  } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                  },
                  modifier = Modifier.size(13.dp),
                )
                Text(
                  text = if (model.supportsVision) "Vision + Text" else "Text only",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (model.supportsVision) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                  } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                  },
                )
              }
            }
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = badgeColor.copy(alpha = 0.14f),
            ) {
              Text(
                text = compat?.level?.label ?: "Checking",
                style = MaterialTheme.typography.labelSmall,
                color = badgeColor,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
              Text(
                text = FormatUtils.formatBytes(model.expectedSizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
              Text(
                text = "${model.minRamGb}–${model.recommendedRamGb} GB RAM",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }

          // Warning / Recommendation Notice
          if (compat != null && compat.level != CompatibilityLevel.COMPATIBLE) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = badgeColor.copy(alpha = 0.1f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.Top,
              ) {
                Icon(
                  imageVector = Icons.Outlined.WarningAmber,
                  contentDescription = null,
                  tint = badgeColor,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    text = compat.reason,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  compat.recommendedModelId?.takeIf { it != model.id }?.let { recId ->
                    val rec = LocalEngineRegistry.findById(recId)
                    Text(
                      text = "Recommended alternative: ${rec.name} (${FormatUtils.formatBytes(rec.expectedSizeBytes)})",
                      style = MaterialTheme.typography.labelSmall,
                      color = badgeColor,
                    )
                  }
                }
              }
            }
          }

          // Download Progress Area
          if (info.state == ModelInstallStatus.DOWNLOADING ||
            info.state == ModelInstallStatus.PAUSED ||
            info.state == ModelInstallStatus.VERIFYING
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              if (info.state == ModelInstallStatus.VERIFYING) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                  text = "Verifying file integrity…",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.secondary,
                )
              } else {
                LinearProgressIndicator(
                  progress = { info.progressFraction },
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp)),
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = "${FormatUtils.formatBytes(info.downloadedBytes)} / ${FormatUtils.formatBytes(info.totalBytes)}" +
                      if (info.state == ModelInstallStatus.PAUSED) " (Paused)" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  if (info.speedBytesPerSec > 0L) {
                    Text(
                      text = "${FormatUtils.formatBytes(info.speedBytesPerSec)}/s",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.secondary,
                    )
                  }
                }
              }
            }
          }

          if (!info.errorMessage.isNullOrBlank()) {
            Text(
              text = info.errorMessage,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.error,
            )
          }

          // Source line
          Text(
            text = "${model.sourceRepo} · ${model.licenseNote}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )

          // Action Row
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            when (info.state) {
              ModelInstallStatus.NOT_DOWNLOADED, ModelInstallStatus.FAILED -> {
                Button(
                  onClick = { modelToConfirmDownload = model },
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier
                    .weight(1f)
                    .testTag("download_model_${model.id}"),
                ) {
                  Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Download (${FormatUtils.formatBytes(model.expectedSizeBytes)})")
                }
                if (!isDefault) {
                  TextButton(
                    onClick = { onSelectDefaultModel(model.id) },
                    modifier = Modifier.testTag("set_default_model_${model.id}"),
                  ) {
                    Text("Set default")
                  }
                }
              }
              ModelInstallStatus.DOWNLOADING -> {
                OutlinedButton(
                  onClick = { onPauseDownload(model.id) },
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier
                    .weight(1f)
                    .testTag("pause_model_${model.id}"),
                ) {
                  Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Pause")
                }
                IconButton(
                  onClick = { modelToConfirmDelete = model },
                  modifier = Modifier.testTag("delete_partial_${model.id}"),
                ) {
                  Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = "Cancel and delete partial download",
                    tint = MaterialTheme.colorScheme.error,
                  )
                }
              }
              ModelInstallStatus.PAUSED -> {
                Button(
                  onClick = { onDownloadModel(model) },
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier
                    .weight(1f)
                    .testTag("resume_model_${model.id}"),
                ) {
                  Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Resume")
                }
                if (!isDefault) {
                  TextButton(
                    onClick = { onSelectDefaultModel(model.id) },
                    modifier = Modifier.testTag("set_default_model_${model.id}"),
                  ) {
                    Text("Set default")
                  }
                }
                IconButton(
                  onClick = { modelToConfirmDelete = model },
                  modifier = Modifier.testTag("delete_partial_${model.id}"),
                ) {
                  Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete partial download",
                    tint = MaterialTheme.colorScheme.error,
                  )
                }
              }
              ModelInstallStatus.VERIFYING -> {
                OutlinedButton(
                  onClick = {},
                  enabled = false,
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.weight(1f),
                ) {
                  CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                  Spacer(modifier = Modifier.width(8.dp))
                  Text("Verifying…")
                }
              }
              ModelInstallStatus.CORRUPTED -> {
                Button(
                  onClick = { modelToConfirmDelete = model },
                  colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                  ),
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Delete corrupted file")
                }
              }
              ModelInstallStatus.DOWNLOADED -> {
                if (isLoaded) {
                  OutlinedButton(
                    onClick = onUnloadModel,
                    enabled = engineStatus.state != EngineConnectionState.GENERATING,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                      .weight(1f)
                      .testTag("unload_model_${model.id}"),
                  ) {
                    Text("Unload")
                  }
                } else {
                  Button(
                    onClick = { onLoadModel(model) },
                    enabled = !isLoadingThis && engineStatus.state != EngineConnectionState.GENERATING,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                      .weight(1f)
                      .testTag("load_model_${model.id}"),
                  ) {
                    if (isLoadingThis) {
                      CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                      )
                      Spacer(modifier = Modifier.width(8.dp))
                      Text("Loading…")
                    } else {
                      Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                      Spacer(modifier = Modifier.width(6.dp))
                      Text("Load Model")
                    }
                  }
                }
                if (!isDefault) {
                  TextButton(onClick = { onSelectDefaultModel(model.id) }) {
                    Text("Set default")
                  }
                }
                IconButton(
                  onClick = { modelToConfirmDelete = model },
                  modifier = Modifier.testTag("delete_model_${model.id}"),
                ) {
                  Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete downloaded model",
                    tint = MaterialTheme.colorScheme.error,
                  )
                }
              }
            }
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(16.dp))
  }

  modelToConfirmDownload?.let { model ->
    AlertDialog(
      onDismissRequest = { modelToConfirmDownload = null },
      title = { Text("Download ${model.name}?") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Size: ${FormatUtils.formatBytes(model.expectedSizeBytes)} (${model.quantization})",
            style = MaterialTheme.typography.bodyMedium,
          )
          Text(
            text = "Free storage: ${FormatUtils.formatBytes(deviceCapabilities.availableStorageBytes)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = "Source: Hugging Face (${model.sourceRepo}). Files stay privately on this device for offline inference.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            modelToConfirmDownload = null
            onDownloadModel(model)
          },
          modifier = Modifier.testTag("confirm_download_button"),
        ) {
          Text("Download")
        }
      },
      dismissButton = {
        TextButton(onClick = { modelToConfirmDownload = null }) {
          Text("Cancel")
        }
      },
    )
  }

  modelToConfirmDelete?.let { model ->
    ConfirmDeleteDialog(
      title = "Delete ${model.name}?",
      message = "Removes the local model file (${FormatUtils.formatBytes(model.expectedSizeBytes)}) and frees device storage. Your chat history is kept.",
      confirmLabel = "Delete",
      onDismiss = { modelToConfirmDelete = null },
      onConfirm = {
        modelToConfirmDelete = null
        onDeleteModel(model)
      },
    )
  }
}

@Composable
private fun CapabilityMetric(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .clip(RoundedCornerShape(12.dp))
      .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
      .padding(horizontal = 10.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
