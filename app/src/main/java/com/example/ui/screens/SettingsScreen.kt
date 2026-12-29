package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ai.DeviceSpeedProfile
import com.example.data.ai.LocalEngineRegistry
import com.example.data.connectivity.ConnectivityStatus
import com.example.data.util.FormatUtils
import com.example.domain.model.AiModelDescriptor
import com.example.domain.model.AppSettings
import com.example.domain.model.EngineStatus
import com.example.domain.model.ModelDownloadInfo
import com.example.domain.model.ModelInstallStatus
import com.example.domain.model.StorageStats
import com.example.domain.model.ThemeMode
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.SettingsActionRow
import com.example.ui.components.SettingsInfoRow
import com.example.ui.components.SettingsPanel
import com.example.ui.components.SettingsToggleRow
import com.example.ui.components.SingleChoiceDialog

@Composable
fun SettingsScreen(
  settings: AppSettings,
  storageStats: StorageStats,
  engineStatus: EngineStatus,
  connectivity: ConnectivityStatus,
  onSetThemeMode: (ThemeMode) -> Unit,
  onSetLanguage: (String) -> Unit,
  onOpenModels: () -> Unit,
  onOpenMemory: () -> Unit,
  onOpenStorage: () -> Unit,
  onOpenPrivacy: () -> Unit,
  onSetLongTermMemoryEnabled: (Boolean) -> Unit,
  onSetPreferOfflineMode: (Boolean) -> Unit,
  onSetOnlineQuickFactsEnabled: (Boolean) -> Unit,
  onSetAutoCacheAssets: (Boolean) -> Unit,
  onSetSaveChatHistory: (Boolean) -> Unit,
  onSetStripAttachmentMetadata: (Boolean) -> Unit,
  onSetSendWithEnter: (Boolean) -> Unit,
  onSetShowTimestamps: (Boolean) -> Unit,
  onSetTemperature: (Float) -> Unit,
  onSetMaxOutputTokens: (Int) -> Unit,
  onSetContextLength: (Int) -> Unit,
  onSetPreferGpuBackend: (Boolean) -> Unit,
  onClearAttachmentCache: () -> Unit,
  onExportJson: () -> Unit,
  onExportTxt: () -> Unit,
  onRestoreBackup: () -> Unit,
  onClearAllHistory: () -> Unit,
  modifier: Modifier = Modifier,
  onSwitchModel: (AiModelDescriptor) -> Unit = {},
  downloadStates: Map<String, ModelDownloadInfo> = emptyMap(),
  deviceSpeedProfile: DeviceSpeedProfile? = null,
) {
  var showThemeDialog by remember { mutableStateOf(false) }
  var showLanguageDialog by remember { mutableStateOf(false) }
  var showMaxTokensDialog by remember { mutableStateOf(false) }
  var showContextDialog by remember { mutableStateOf(false) }
  var showModelSwitcherDialog by remember { mutableStateOf(false) }
  var showClearHistoryDialog by remember { mutableStateOf(false) }
  var showClearCacheDialog by remember { mutableStateOf(false) }

  val languages = listOf("English", "Spanish", "French", "German", "Hindi", "Japanese", "Arabic")
  val tokenOptions = listOf(128, 256, 512, 1024, 2048, 3072, 4096)
  val contextOptions = listOf(1024, 2048, 4096, 8192)

  val activeModelName = remember(settings.defaultModelId) {
    LocalEngineRegistry.findById(settings.defaultModelId).name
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
      SettingsPanel(title = "Appearance") {
        SettingsActionRow(
          icon = Icons.Outlined.Palette,
          title = "Theme",
          subtitle = "Light theme by default",
          valueText = settings.themeMode.label,
          onClick = { showThemeDialog = true },
          testTag = "settings_theme_row",
        )
        SettingsToggleRow(
          icon = Icons.Outlined.Schedule,
          title = "Show timestamps",
          subtitle = "Display message time under chat bubbles",
          checked = settings.showTimestamps,
          onCheckedChange = onSetShowTimestamps,
          testTag = "settings_timestamps_toggle",
        )
        SettingsToggleRow(
          icon = Icons.Outlined.Keyboard,
          title = "Send with Enter",
          subtitle = "Shift + Enter inserts a new line",
          checked = settings.sendWithEnter,
          showDivider = false,
          onCheckedChange = onSetSendWithEnter,
          testTag = "settings_enter_toggle",
        )
      }

      SettingsPanel(title = "Language") {
        SettingsActionRow(
          icon = Icons.Outlined.Language,
          title = "App language",
          subtitle = "Preferred prompt & interface locale",
          valueText = settings.language,
          showDivider = false,
          onClick = { showLanguageDialog = true },
          testTag = "settings_language_row",
        )
      }

      SettingsPanel(title = "Local AI Engine") {
        SettingsActionRow(
          icon = Icons.Outlined.Memory,
          title = "Active AI model",
          subtitle = if (engineStatus.loadedModelId != null) {
            "Loaded on ${engineStatus.activeBackend} · Tap to switch"
          } else {
            "Tap to switch Gemma 4 E2B / E4B or manage"
          },
          valueText = activeModelName,
          onClick = { showModelSwitcherDialog = true },
          testTag = "settings_default_model_row",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Speed,
          title = "Generation speed",
          value = if (engineStatus.lastTokensPerSecond > 0f) {
            "${"%.1f".format(engineStatus.lastTokensPerSecond)} tok/s"
          } else {
            "No runs yet"
          },
        )
        if (deviceSpeedProfile != null) {
          SettingsInfoRow(
            icon = Icons.Outlined.Tune,
            title = "Hardware tuning",
            value = deviceSpeedProfile.summaryLabel,
          )
        }
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Temperature",
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "%.2f".format(settings.temperature),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.secondary,
            )
          }
          Slider(
            value = settings.temperature,
            onValueChange = onSetTemperature,
            valueRange = 0.0f..1.5f,
            steps = 14,
          )
          Text(
            text = "Lower values are more focused; higher values are more creative.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        HorizontalDivider(
          modifier = Modifier.padding(start = 16.dp),
          color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
        )
        SettingsActionRow(
          icon = Icons.Outlined.Tune,
          title = "Max output tokens",
          subtitle = "Reserved reply budget per turn",
          valueText = "${settings.maxOutputTokens}",
          onClick = { showMaxTokensDialog = true },
          testTag = "settings_max_tokens_row",
        )
        SettingsActionRow(
          icon = Icons.Outlined.History,
          title = "Context length",
          subtitle = "Reloads engine when changed",
          valueText = "${settings.contextLength} tokens",
          onClick = { showContextDialog = true },
          testTag = "settings_context_length_row",
        )
        SettingsToggleRow(
          icon = Icons.Outlined.Speed,
          title = "Prefer GPU acceleration",
          subtitle = "Used on 8 GB+ RAM phones with OpenCL; 6 GB devices use Safe CPU mode automatically",
          checked = settings.preferGpuBackend,
          showDivider = false,
          onCheckedChange = onSetPreferGpuBackend,
          testTag = "settings_gpu_toggle",
        )
      }

      SettingsPanel(title = "Offline Mode Preferences") {
        SettingsInfoRow(
          icon = Icons.Outlined.Wifi,
          title = "Network connectivity",
          value = if (connectivity.isOnline) "Online (${connectivity.transportLabel})" else "Offline",
          valueColor = MaterialTheme.colorScheme.secondary,
        )
        SettingsToggleRow(
          icon = Icons.Outlined.CloudOff,
          title = "Prefer offline-first mode",
          subtitle = "Keep navigation, chats & loaded models strictly local",
          checked = settings.preferOfflineMode,
          onCheckedChange = onSetPreferOfflineMode,
          testTag = "settings_offline_toggle",
        )
        SettingsToggleRow(
          icon = Icons.Outlined.Wifi,
          title = "Online quick facts (foreground only)",
          subtitle = "Uses ~1–5 KB only while app is open for factual answers. Never runs in background.",
          checked = settings.onlineQuickFactsEnabled,
          onCheckedChange = onSetOnlineQuickFactsEnabled,
          testTag = "settings_online_facts_toggle",
        )
        SettingsToggleRow(
          icon = Icons.Outlined.Download,
          title = "Cache local UI & attachments",
          subtitle = "Store selected files in app-private storage",
          checked = settings.autoCacheAssets,
          showDivider = false,
          onCheckedChange = onSetAutoCacheAssets,
          testTag = "settings_cache_toggle",
        )
      }

      SettingsPanel(title = "Conversation Memory") {
        SettingsToggleRow(
          icon = Icons.Outlined.Psychology,
          title = "Long-term local memory",
          subtitle = "Include approved facts & preferences in local prompts",
          checked = settings.longTermMemoryEnabled,
          onCheckedChange = onSetLongTermMemoryEnabled,
          testTag = "settings_long_term_memory_toggle",
        )
        SettingsActionRow(
          icon = Icons.Outlined.Psychology,
          title = "Manage saved memory",
          subtitle = "Review, edit, disable, or delete entries stored locally",
          valueText = "${storageStats.memoryCount} entries",
          showDivider = false,
          onClick = onOpenMemory,
          testTag = "settings_manage_memory_row",
        )
      }

      SettingsPanel(title = "Storage Management") {
        SettingsActionRow(
          icon = Icons.Outlined.Storage,
          title = "Storage Management",
          subtitle = "Inspect breakdown, free space, delete models & clear temp cache",
          valueText = FormatUtils.formatBytes(storageStats.modelsStorageBytes + storageStats.databaseSizeBytes + storageStats.attachmentCacheBytes),
          onClick = onOpenStorage,
          testTag = "settings_open_storage_row",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Memory,
          title = "Downloaded models",
          value = FormatUtils.formatBytes(storageStats.modelsStorageBytes),
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Storage,
          title = "Local SQLite database",
          value = FormatUtils.formatBytes(storageStats.databaseSizeBytes),
        )
        SettingsInfoRow(
          icon = Icons.Outlined.History,
          title = "Saved records",
          value = "${storageStats.conversationCount} chats · ${storageStats.messageCount} msgs · ${storageStats.memoryCount} mem",
        )
        SettingsActionRow(
          icon = Icons.Outlined.DeleteSweep,
          title = "Clear attachment cache",
          subtitle = "${storageStats.attachmentCount} files · ${FormatUtils.formatBytes(storageStats.attachmentCacheBytes)}",
          onClick = { showClearCacheDialog = true },
          testTag = "settings_clear_cache_row",
        )
        SettingsActionRow(
          icon = Icons.Outlined.Code,
          title = "Export backup (JSON)",
          subtitle = "Inspect, copy, or share all chats and memory entries",
          onClick = onExportJson,
          testTag = "settings_export_json_row",
        )
        SettingsActionRow(
          icon = Icons.Outlined.Description,
          title = "Export all chats (TXT)",
          subtitle = "Readable plain-text transcript of local conversations",
          onClick = onExportTxt,
          testTag = "settings_export_txt_row",
        )
        SettingsActionRow(
          icon = Icons.Outlined.UploadFile,
          title = "Restore backup (JSON)",
          subtitle = "Import conversations and memory from a local JSON file",
          showDivider = false,
          onClick = onRestoreBackup,
          testTag = "settings_restore_backup_row",
        )
      }

      SettingsPanel(title = "Chat History Management") {
        SettingsToggleRow(
          icon = Icons.Outlined.History,
          title = "Save chat history locally",
          subtitle = "Persist conversations across app restarts",
          checked = settings.saveChatHistory,
          onCheckedChange = onSetSaveChatHistory,
          testTag = "settings_save_history_toggle",
        )
        SettingsActionRow(
          icon = Icons.Outlined.DeleteForever,
          title = "Clear all conversations",
          subtitle = "Permanently remove local chats and cached files",
          isDestructive = true,
          showDivider = false,
          onClick = { showClearHistoryDialog = true },
          testTag = "settings_clear_history_row",
        )
      }

      SettingsPanel(title = "Privacy Settings") {
        SettingsActionRow(
          icon = Icons.Outlined.Lock,
          title = "Privacy & Security",
          subtitle = "Permissions, Gmail connection, safeguards & data controls",
          onClick = onOpenPrivacy,
          testTag = "settings_open_privacy_row",
        )
        SettingsToggleRow(
          icon = Icons.Outlined.Lock,
          title = "Anonymize long attachment names",
          subtitle = "Reduce metadata exposure in local file names",
          checked = settings.stripAttachmentMetadata,
          onCheckedChange = onSetStripAttachmentMetadata,
          testTag = "settings_privacy_metadata_toggle",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Lock,
          title = "Conversation cloud uploads",
          value = "Disabled (local only)",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Lock,
          title = "Long-term memory consent",
          value = "Manual approval only",
          showDivider = false,
        )
      }

      SettingsPanel(title = "About Application") {
        SettingsInfoRow(
          icon = Icons.Outlined.Info,
          title = "Personal AI",
          value = "v1.5.4 (Gemma 4)",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Storage,
          title = "Persistence engine",
          value = "Room SQLite (v6)",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Memory,
          title = "Inference runtime",
          value = "LiteRT-LM 0.21.0",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Description,
          title = "Document parsing",
          value = "PDFBox 2.0.27 · DOCX · CSV · TXT",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Info,
          title = "OCR & Retrieval",
          value = "ML Kit v2 + Local BM25 RAG",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Lock,
          title = "Email & Gmail",
          value = "Gmail REST v1 + OAuth 2.0",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Tune,
          title = "AI Tools & Math",
          value = "15 Offline Tools + Local Solver",
          showDivider = false,
        )
      }

      Spacer(modifier = Modifier.height(12.dp))
    }
  }

  if (showThemeDialog) {
    SingleChoiceDialog(
      title = "Appearance",
      options = ThemeMode.entries.map { it.label },
      selectedOption = settings.themeMode.label,
      onDismiss = { showThemeDialog = false },
      onSelect = { label ->
        val mode = ThemeMode.entries.firstOrNull { it.label == label } ?: ThemeMode.LIGHT
        onSetThemeMode(mode)
      },
    )
  }

  if (showLanguageDialog) {
    SingleChoiceDialog(
      title = "App language",
      options = languages,
      selectedOption = settings.language,
      onDismiss = { showLanguageDialog = false },
      onSelect = onSetLanguage,
    )
  }

  if (showMaxTokensDialog) {
    SingleChoiceDialog(
      title = "Max output tokens",
      options = tokenOptions.map { "$it tokens" },
      selectedOption = "${settings.maxOutputTokens} tokens",
      onDismiss = { showMaxTokensDialog = false },
      onSelect = { label ->
        label.substringBefore(" ").toIntOrNull()?.let(onSetMaxOutputTokens)
      },
    )
  }

  if (showContextDialog) {
    SingleChoiceDialog(
      title = "Context length",
      options = contextOptions.map { "$it tokens" },
      selectedOption = "${settings.contextLength} tokens",
      onDismiss = { showContextDialog = false },
      onSelect = { label ->
        label.substringBefore(" ").toIntOrNull()?.let(onSetContextLength)
      },
    )
  }

  if (showClearCacheDialog) {
    ConfirmDeleteDialog(
      title = "Clear attachment cache?",
      message = "Cached copies of attached images and documents will be deleted from app storage.",
      confirmLabel = "Clear cache",
      onDismiss = { showClearCacheDialog = false },
      onConfirm = {
        showClearCacheDialog = false
        onClearAttachmentCache()
      },
    )
  }

  if (showModelSwitcherDialog) {
    AlertDialog(
      onDismissRequest = { showModelSwitcherDialog = false },
      title = { Text("Switch Local AI Model") },
      text = {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          LocalEngineRegistry.catalog.forEach { model ->
            val isSelected = model.id == settings.defaultModelId
            val isLoaded = engineStatus.loadedModelId == model.id
            val isDownloaded = downloadStates[model.id]?.state == ModelInstallStatus.DOWNLOADED
            val statusLabel = when {
              isLoaded -> "Loaded · ${engineStatus.activeBackend}"
              isDownloaded -> "Downloaded · Ready to load"
              else -> "Not downloaded yet"
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  showModelSwitcherDialog = false
                  onSwitchModel(model)
                }
                .padding(vertical = 8.dp)
                .testTag("switch_model_option_${model.id}"),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              RadioButton(
                selected = isSelected,
                onClick = {
                  showModelSwitcherDialog = false
                  onSwitchModel(model)
                },
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = if (model.id == LocalEngineRegistry.DEFAULT_MODEL_ID) {
                    "${model.name} (Default)"
                  } else {
                    model.name
                  },
                  style = MaterialTheme.typography.bodyLarge,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = "${FormatUtils.formatBytes(model.expectedSizeBytes)} · $statusLabel",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            showModelSwitcherDialog = false
            onOpenModels()
          },
          modifier = Modifier.testTag("open_models_manager_from_switcher"),
        ) {
          Text("AI Models")
        }
      },
      dismissButton = {
        TextButton(onClick = { showModelSwitcherDialog = false }) {
          Text("Close")
        }
      },
    )
  }

  if (showClearHistoryDialog) {
    ConfirmDeleteDialog(
      title = "Delete all conversations?",
      message = "This permanently removes every locally saved conversation, message, and cached attachment.",
      confirmLabel = "Delete all",
      onDismiss = { showClearHistoryDialog = false },
      onConfirm = {
        showClearHistoryDialog = false
        onClearAllHistory()
      },
    )
  }
}
