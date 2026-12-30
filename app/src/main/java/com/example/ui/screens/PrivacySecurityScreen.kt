package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.connectivity.ConnectivityStatus
import com.example.data.email.GmailAccountState
import com.example.data.util.FormatUtils
import com.example.domain.model.AppSettings
import com.example.domain.model.StorageBreakdown
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.SettingsActionRow
import com.example.ui.components.SettingsInfoRow
import com.example.ui.components.SettingsPanel
import com.example.ui.components.SettingsToggleRow

@Composable
fun PrivacySecurityScreen(
  settings: AppSettings,
  connectivity: ConnectivityStatus,
  gmailAccountState: GmailAccountState,
  storageBreakdown: StorageBreakdown,
  onSetPreferOfflineMode: (Boolean) -> Unit,
  onSetSaveChatHistory: (Boolean) -> Unit,
  onSetLongTermMemoryEnabled: (Boolean) -> Unit,
  onSetStripAttachmentMetadata: (Boolean) -> Unit,
  onDisconnectGmail: () -> Unit,
  onExportPersonalData: () -> Unit,
  onOpenStorage: () -> Unit,
  onDeleteAllModels: () -> Unit,
  onClearAllHistory: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  sessionOnlineBytes: Long = 0L,
) {
  BackHandler { onBack() }

  val context = LocalContext.current
  val cameraGranted = remember {
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
      PackageManager.PERMISSION_GRANTED
  }

  var showDisconnectGmailDialog by remember { mutableStateOf(false) }
  var showDeleteModelsDialog by remember { mutableStateOf(false) }
  var showClearHistoryDialog by remember { mutableStateOf(false) }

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
      // Plain-language privacy overview
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
          containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
          verticalAlignment = Alignment.Top,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.Shield,
            contentDescription = "Local-first privacy shield",
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(26.dp),
          )
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "Your data stays on this device",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "Chats, memory, OCR text, documents, and AI model inference run locally on your phone. There is zero idle background tracking — network is only used for minimal quick facts (~1–5 KB while answering questions), AI model downloads/loading (which can continue in the background), or optional Gmail.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      // Live Data & Cloud Status
      SettingsPanel(title = "Local Data & Cloud Status") {
        SettingsInfoRow(
          icon = Icons.Outlined.CloudOff,
          title = "Cloud AI chat uploads",
          value = "Disabled (local only)",
          valueColor = MaterialTheme.colorScheme.secondary,
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Shield,
          title = "Background internet usage",
          value = "Answers & model setup only",
          valueColor = MaterialTheme.colorScheme.secondary,
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Wifi,
          title = "Online quick facts used",
          value = FormatUtils.formatBytes(sessionOnlineBytes),
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Wifi,
          title = "Network state",
          value = if (connectivity.isOnline) "Online (${connectivity.transportLabel})" else "Offline",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Email,
          title = "Gmail connection",
          value = when {
            gmailAccountState.isConnected -> gmailAccountState.emailAddress.ifBlank { "Connected" }
            gmailAccountState.tokenExpired -> "Expired"
            else -> "Not connected"
          },
          showDivider = gmailAccountState.isConnected || gmailAccountState.tokenExpired,
        )
        if (gmailAccountState.isConnected || gmailAccountState.tokenExpired) {
          SettingsInfoRow(
            icon = Icons.Outlined.Security,
            title = "Gmail scopes",
            value = "Read & Compose only",
          )
          SettingsActionRow(
            icon = Icons.Outlined.LinkOff,
            title = "Disconnect Gmail",
            subtitle = "Revokes access token and clears encrypted local credentials",
            isDestructive = true,
            showDivider = false,
            onClick = { showDisconnectGmailDialog = true },
            testTag = "privacy_disconnect_gmail_row",
          )
        }
      }

      // Permissions Overview
      SettingsPanel(title = "Android Permissions") {
        SettingsInfoRow(
          icon = Icons.Outlined.CameraAlt,
          title = "Camera (optional)",
          value = if (cameraGranted) "Granted" else "Not granted",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.PhotoLibrary,
          title = "Gallery photos",
          value = "Photo Picker (no broad permission)",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.FolderOpen,
          title = "Documents & files",
          value = "SAF picker (no storage permission)",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Wifi,
          title = "Internet access",
          value = "On-demand · Answers & downloads",
          showDivider = false,
        )
      }

      // Privacy Controls
      SettingsPanel(title = "Privacy Controls") {
        SettingsToggleRow(
          icon = Icons.Outlined.CloudOff,
          title = "Prefer offline-first mode",
          subtitle = "Keep navigation, chats, and loaded models strictly local",
          checked = settings.preferOfflineMode,
          onCheckedChange = onSetPreferOfflineMode,
          testTag = "privacy_offline_toggle",
        )
        SettingsToggleRow(
          icon = Icons.Outlined.History,
          title = "Save chat history locally",
          subtitle = "Persist conversations across app restarts",
          checked = settings.saveChatHistory,
          onCheckedChange = onSetSaveChatHistory,
          testTag = "privacy_save_history_toggle",
        )
        SettingsToggleRow(
          icon = Icons.Outlined.Psychology,
          title = "Long-term local memory",
          subtitle = "Use manually approved facts in local prompts",
          checked = settings.longTermMemoryEnabled,
          onCheckedChange = onSetLongTermMemoryEnabled,
          testTag = "privacy_memory_toggle",
        )
        SettingsToggleRow(
          icon = Icons.Outlined.Lock,
          title = "Anonymize long attachment names",
          subtitle = "Shorten metadata-heavy file names on import",
          checked = settings.stripAttachmentMetadata,
          showDivider = false,
          onCheckedChange = onSetStripAttachmentMetadata,
          testTag = "privacy_anonymize_toggle",
        )
      }

      // Built-in security safeguards
      SettingsPanel(title = "Security Safeguards") {
        SettingsInfoRow(
          icon = Icons.Outlined.Lock,
          title = "Gmail token storage",
          value = "Android Keystore AES-256-GCM",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Security,
          title = "Network transport",
          value = "HTTPS enforced (HTTP blocked)",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Backup,
          title = "Cloud backup exclusions",
          value = "Tokens & models excluded",
        )
        SettingsInfoRow(
          icon = Icons.Outlined.Shield,
          title = "Code & password safety",
          value = "No passwords · no auto-exec",
          showDivider = false,
        )
      }

      // Personal Data Controls
      SettingsPanel(title = "Personal Data Controls") {
        SettingsActionRow(
          icon = Icons.Outlined.Code,
          title = "Export personal data (JSON)",
          subtitle = "Review, copy, or share your chats and memory entries",
          onClick = onExportPersonalData,
          testTag = "privacy_export_data_row",
        )
        SettingsActionRow(
          icon = Icons.Outlined.Storage,
          title = "Open Storage Management",
          subtitle = "Inspect disk usage, delete individual models, or clear temp cache",
          onClick = onOpenStorage,
          testTag = "privacy_open_storage_row",
        )
        SettingsActionRow(
          icon = Icons.Outlined.Memory,
          title = "Delete all downloaded AI models",
          subtitle = "${storageBreakdown.downloadedModelCount} model(s) stored on device",
          isDestructive = storageBreakdown.downloadedModelCount > 0,
          onClick = { showDeleteModelsDialog = true },
          testTag = "privacy_delete_models_row",
        )
        SettingsActionRow(
          icon = Icons.Outlined.DeleteForever,
          title = "Clear all conversations",
          subtitle = "Permanently remove local chats and cached attachments",
          isDestructive = true,
          showDivider = false,
          onClick = { showClearHistoryDialog = true },
          testTag = "privacy_clear_history_row",
        )
      }

      Spacer(modifier = Modifier.height(12.dp))
    }
  }

  if (showDisconnectGmailDialog) {
    ConfirmDeleteDialog(
      title = "Disconnect Gmail?",
      message = "Personal AI will revoke the current OAuth token and clear the encrypted credential from this device. Your local email drafts remain safely stored.",
      confirmLabel = "Disconnect",
      onDismiss = { showDisconnectGmailDialog = false },
      onConfirm = {
        showDisconnectGmailDialog = false
        onDisconnectGmail()
      },
    )
  }

  if (showDeleteModelsDialog) {
    ConfirmDeleteDialog(
      title = "Delete all AI models?",
      message = "Every downloaded local model file will be removed from device storage and unloaded from memory. Your chats and documents are kept.",
      confirmLabel = "Delete models",
      onDismiss = { showDeleteModelsDialog = false },
      onConfirm = {
        showDeleteModelsDialog = false
        onDeleteAllModels()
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
