package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.util.FormatUtils
import com.example.domain.model.AiModelDescriptor
import com.example.domain.model.ModelDownloadInfo
import com.example.domain.model.ModelInstallStatus
import com.example.domain.model.StorageBreakdown
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.SettingsActionRow
import com.example.ui.components.SettingsInfoRow
import com.example.ui.components.SettingsPanel

@Composable
fun StorageManagementScreen(
  breakdown: StorageBreakdown,
  models: List<AiModelDescriptor>,
  downloadStates: Map<String, ModelDownloadInfo>,
  loadedModelId: String?,
  autoDeleteDays: Int = 7,
  onSetAutoDeleteDays: (Int) -> Unit = {},
  onRunCleanupNow: () -> Unit = {},
  onRefresh: () -> Unit,
  onDeleteModel: (AiModelDescriptor) -> Unit,
  onClearTemporaryCache: () -> Unit,
  onOpenModels: () -> Unit,
  onOpenImages: () -> Unit,
  onOpenDocuments: () -> Unit,
  onExportJson: () -> Unit,
  onExportTxt: () -> Unit,
  onRestoreBackup: () -> Unit,
  onClearAllHistory: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler { onBack() }

  var modelToDelete by remember { mutableStateOf<AiModelDescriptor?>(null) }
  var showClearTempDialog by remember { mutableStateOf(false) }
  var showClearHistoryDialog by remember { mutableStateOf(false) }

  val downloadedModels = remember(models, downloadStates) {
    models.filter { downloadStates[it.id]?.state == ModelInstallStatus.DOWNLOADED }
  }

  val usedDeviceFraction = remember(breakdown.deviceAvailableBytes, breakdown.deviceTotalBytes) {
    if (breakdown.deviceTotalBytes > 0L) {
      ((breakdown.deviceTotalBytes - breakdown.deviceAvailableBytes).toFloat() /
        breakdown.deviceTotalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .navigationBarsPadding()
      .padding(horizontal = 16.dp, vertical = 14.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(18.dp),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 680.dp),
      verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
      // Visual overview card
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
          containerColor = MaterialTheme.colorScheme.surface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Personal AI Storage",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "${FormatUtils.formatBytes(breakdown.totalAppBytes)} used in app-private storage",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = onRefresh,
              modifier = Modifier.testTag("storage_refresh_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = "Refresh storage usage",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          LinearProgressIndicator(
            progress = { usedDeviceFraction },
            modifier = Modifier
              .fillMaxWidth()
              .height(8.dp)
              .clip(RoundedCornerShape(4.dp)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Device free: ${FormatUtils.formatBytes(breakdown.deviceAvailableBytes)}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.secondary,
            )
            Text(
              text = if (breakdown.deviceTotalBytes > 0L) {
                "Total: ${FormatUtils.formatBytes(breakdown.deviceTotalBytes)}"
              } else "",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      // Breakdown panel
      SettingsPanel(title = "Storage Breakdown") {
        SettingsInfoRow(
          icon = Icons.Outlined.Memory,
          title = "Downloaded AI models",
          value = "${FormatUtils.formatBytes(breakdown.modelsBytes)} (${downloadedModels.size})",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Storage,
          title = "Local database (WAL/SHM)",
          value = FormatUtils.formatBytes(breakdown.databaseBytes),
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Image,
          title = "Image library & thumbs",
          value = "${FormatUtils.formatBytes(breakdown.imageFilesBytes)} (${breakdown.imageCount})",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Description,
          title = "Documents & OCR store",
          value = "${FormatUtils.formatBytes(breakdown.documentFilesBytes)} (${breakdown.documentCount})",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Email,
          title = "Email attachments",
          value = FormatUtils.formatBytes(breakdown.emailAttachmentsBytes),
        )
        SettingsInfoRow(
          icon = Icons.Outlined.CleaningServices,
          title = "Temporary cache",
          value = FormatUtils.formatBytes(breakdown.tempCacheBytes),
          showDivider = false,
        )
      }

      // Local records count
      SettingsPanel(title = "Saved Local Records") {
        SettingsInfoRow(
          icon = Icons.Outlined.Storage,
          title = "Conversations & messages",
          value = "${breakdown.conversationCount} chats · ${breakdown.messageCount} msgs",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Memory,
          title = "Memory entries",
          value = "${breakdown.memoryCount} saved",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Email,
          title = "Email drafts & tool results",
          value = "${breakdown.emailDraftCount} drafts · ${breakdown.savedToolResultCount} tools",
          showDivider = false,
        )
      }

      // Downloaded models with individual deletion
      SettingsPanel(title = "Downloaded AI Models") {
        if (downloadedModels.isEmpty()) {
          SettingsActionRow(
            icon = Icons.Outlined.Memory,
            title = "No local models downloaded",
            subtitle = "Open AI Models to download a compatible model",
            showDivider = false,
            onClick = onOpenModels,
            testTag = "storage_open_models_empty_row",
          )
        } else {
          downloadedModels.forEachIndexed { idx, model ->
            val info = downloadStates[model.id]
            val sizeBytes = info?.totalBytes?.takeIf { it > 0L } ?: model.expectedSizeBytes
            val isLoaded = loadedModelId == model.id
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Outlined.Memory,
                contentDescription = null,
                tint = if (isLoaded) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
              )
              Column(
                modifier = Modifier
                  .weight(1f)
                  .padding(horizontal = 12.dp),
              ) {
                Text(
                  text = model.name,
                  style = MaterialTheme.typography.bodyLarge,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = buildString {
                    append(FormatUtils.formatBytes(sizeBytes))
                    append(" · ")
                    append(model.quantization)
                    if (isLoaded) append(" · Loaded")
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              IconButton(
                onClick = { modelToDelete = model },
                modifier = Modifier.testTag("storage_delete_model_${model.id}"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.DeleteOutline,
                  contentDescription = "Delete ${model.name}",
                  tint = MaterialTheme.colorScheme.error,
                )
              }
            }
            if (idx < downloadedModels.lastIndex) {
              HorizontalDivider(
                modifier = Modifier.padding(start = 16.dp),
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
              )
            }
          }
        }
      }

      // Quick Library Management
      SettingsPanel(title = "Manage Saved Libraries") {
        SettingsActionRow(
          icon = Icons.Outlined.Image,
          title = "Manage image library",
          subtitle = "Preview or delete individual saved images",
          valueText = "${breakdown.imageCount}",
          onClick = onOpenImages,
          testTag = "storage_manage_images_row",
        )
        SettingsActionRow(
          icon = Icons.Outlined.Description,
          title = "Manage document library",
          subtitle = "Review or remove individual uploaded documents",
          valueText = "${breakdown.documentCount}",
          showDivider = false,
          onClick = onOpenDocuments,
          testTag = "storage_manage_documents_row",
        )
      }

      // Auto-cleanup retention policy (default: 7 days)
      SettingsPanel(title = "Auto-Delete (Storage Saver)") {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = if (autoDeleteDays > 0) {
              "Chats, photos & PDFs older than $autoDeleteDays days are automatically deleted. AI models & saved memory stay safe."
            } else {
              "Auto-delete is off. Chats, photos & PDFs stay until you delete them manually."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            listOf(7 to "7 days", 14 to "14 days", 30 to "30 days", 0 to "Off").forEach { (days, label) ->
              FilterChip(
                selected = autoDeleteDays == days,
                onClick = { onSetAutoDeleteDays(days) },
                label = { Text(label, maxLines = 1) },
                modifier = Modifier.testTag("storage_autodelete_${days}"),
              )
            }
          }
        }
        HorizontalDivider(
          modifier = Modifier.padding(start = 16.dp),
          color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
        )
        SettingsActionRow(
          icon = Icons.Outlined.CleaningServices,
          title = "Run optimization now",
          subtitle = "Deletes expired chats/media, orphan files & compacts database",
          valueText = if (autoDeleteDays > 0) "${autoDeleteDays}d" else "Off",
          showDivider = false,
          onClick = onRunCleanupNow,
          testTag = "storage_run_cleanup_now_row",
        )
      }

      // Safe temporary cache cleanup
      SettingsPanel(title = "Cache Cleanup (Safe)") {
        SettingsActionRow(
          icon = Icons.Outlined.CleaningServices,
          title = "Clear temporary cache",
          subtitle = "Removes temp camera files and vision previews only. Saved chats, models, images, and documents stay safe.",
          valueText = FormatUtils.formatBytes(breakdown.tempCacheBytes),
          showDivider = false,
          onClick = { showClearTempDialog = true },
          testTag = "storage_clear_temp_cache_row",
        )
      }

      // Backup & Restore
      SettingsPanel(title = "Backup & Restore") {
        SettingsActionRow(
          icon = Icons.Outlined.Code,
          title = "Export backup (JSON)",
          subtitle = "Inspect, copy, or share all chats and memory entries",
          onClick = onExportJson,
          testTag = "storage_export_json_row",
        )
        SettingsActionRow(
          icon = Icons.Outlined.Description,
          title = "Export all chats (TXT)",
          subtitle = "Readable plain-text transcript of local conversations",
          onClick = onExportTxt,
          testTag = "storage_export_txt_row",
        )
        SettingsActionRow(
          icon = Icons.Outlined.UploadFile,
          title = "Restore backup (JSON)",
          subtitle = "Import conversations and memory from a local file",
          showDivider = false,
          onClick = onRestoreBackup,
          testTag = "storage_restore_backup_row",
        )
      }

      // Destructive permanent cleanup
      SettingsPanel(title = "Permanent Data Deletion") {
        SettingsActionRow(
          icon = Icons.Outlined.DeleteForever,
          title = "Clear all conversations",
          subtitle = "Permanently deletes local chats, messages, and cached attachments",
          isDestructive = true,
          showDivider = false,
          onClick = { showClearHistoryDialog = true },
          testTag = "storage_clear_all_history_row",
        )
      }

      Spacer(modifier = Modifier.height(12.dp))
    }
  }

  modelToDelete?.let { model ->
    ConfirmDeleteDialog(
      title = "Delete ${model.name}?",
      message = "This removes the downloaded model file from device storage. If loaded, it will be unloaded first. Your chats and documents are kept.",
      confirmLabel = "Delete model",
      onDismiss = { modelToDelete = null },
      onConfirm = {
        val target = model
        modelToDelete = null
        onDeleteModel(target)
      },
    )
  }

  if (showClearTempDialog) {
    ConfirmDeleteDialog(
      title = "Clear temporary cache?",
      message = "This safely clears temporary camera captures and resized vision previews (${FormatUtils.formatBytes(breakdown.tempCacheBytes)}). Your saved conversations, models, images, and documents will NOT be deleted.",
      confirmLabel = "Clear temp cache",
      onDismiss = { showClearTempDialog = false },
      onConfirm = {
        showClearTempDialog = false
        onClearTemporaryCache()
      },
    )
  }

  if (showClearHistoryDialog) {
    ConfirmDeleteDialog(
      title = "Delete all conversations?",
      message = "This permanently removes every locally saved conversation, message, and cached attachment. This action cannot be undone.",
      confirmLabel = "Delete all",
      onDismiss = { showClearHistoryDialog = false },
      onConfirm = {
        showClearHistoryDialog = false
        onClearAllHistory()
      },
    )
  }
}
