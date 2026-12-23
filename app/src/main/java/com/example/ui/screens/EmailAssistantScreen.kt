package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Drafts
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.connectivity.ConnectivityStatus
import com.example.data.email.EmailActivityItem
import com.example.data.email.EmailDraft
import com.example.data.email.EmailDraftStatus
import com.example.data.email.EmailImprovementType
import com.example.data.email.EmailReplyType
import com.example.data.email.EmailTone
import com.example.data.email.EmailToolMode
import com.example.data.email.GmailAccountState
import com.example.data.email.GmailMessageSummary
import com.example.data.email.GmailThreadDetail
import com.example.data.util.FormatUtils
import com.example.domain.model.DocumentLibraryItem
import com.example.domain.model.DocumentProcessingProgress
import com.example.domain.model.EngineConnectionState
import com.example.domain.model.EngineStatus
import com.example.domain.model.ModelDownloadInfo
import com.example.domain.model.ModelInstallStatus
import com.example.ui.components.ConfirmDeleteDialog

private val EMAIL_LANGUAGES = listOf(
  "English",
  "Spanish",
  "French",
  "German",
  "Hindi",
  "Japanese",
  "Portuguese",
  "Arabic",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmailAssistantHubScreen(
  drafts: List<EmailDraft>,
  draftSearchQuery: String,
  activityLog: List<EmailActivityItem>,
  gmailAccountState: GmailAccountState,
  gmailMessages: List<GmailMessageSummary>,
  gmailSearchQuery: String,
  gmailInboxLoading: Boolean,
  gmailInboxError: String?,
  selectedGmailThread: GmailThreadDetail?,
  isLoadingGmailThread: Boolean,
  composerDraft: EmailDraft,
  purposeInput: String,
  mainMessageInput: String,
  sourceTextInput: String,
  conditionsInput: String,
  selectedDocumentIds: Set<String>,
  availableDocuments: List<DocumentLibraryItem>,
  documentProcessingProgress: DocumentProcessingProgress?,
  citedSourcesSummary: String?,
  toolMode: EmailToolMode,
  replyType: EmailReplyType,
  improvementType: EmailImprovementType,
  targetLanguage: String,
  summaryOutput: String,
  isGeneratingEmail: Boolean,
  emailGenerationError: String?,
  isSendingEmail: Boolean,
  connectivity: ConnectivityStatus,
  engineStatus: EngineStatus,
  starterModelDownloadInfo: ModelDownloadInfo? = null,
  onInstallStarterModel: () -> Unit = {},
  onPauseStarterModelInstall: () -> Unit = {},
  onSelectToolMode: (EmailToolMode) -> Unit,
  onSelectReplyType: (EmailReplyType) -> Unit,
  onSelectImprovementType: (EmailImprovementType) -> Unit,
  onSelectLanguage: (String) -> Unit,
  onPurposeChange: (String) -> Unit,
  onMainMessageChange: (String) -> Unit,
  onSourceTextChange: (String) -> Unit,
  onConditionsChange: (String) -> Unit,
  onPickSourceDocuments: () -> Unit,
  onToggleSourceDocument: (String) -> Unit,
  onClearSourceDocuments: () -> Unit,
  onCancelDocumentProcessing: () -> Unit,
  onUpdateComposer: ((EmailDraft) -> EmailDraft) -> Unit,
  onResetComposer: () -> Unit,
  onGenerateEmail: () -> Unit,
  onStopGeneration: () -> Unit,
  onSaveDraftLocal: (EmailDraft) -> Unit,
  onSaveDraftToGmail: (EmailDraft) -> Unit,
  onSendEmailWithApproval: (EmailDraft, (Boolean) -> Unit) -> Unit,
  onPickAttachments: () -> Unit,
  onRemoveAttachment: (String) -> Unit,
  onDraftSearchChange: (String) -> Unit,
  onLoadDraft: (EmailDraft) -> Unit,
  onRenameDraft: (String, String) -> Unit,
  onDeleteDraft: (String) -> Unit,
  onClearActivity: () -> Unit,
  onConnectGmail: () -> Unit,
  onDisconnectGmail: () -> Unit,
  onGmailSearchChange: (String) -> Unit,
  onRefreshGmail: (String?) -> Unit,
  onOpenGmailThread: (String) -> Unit,
  onDismissGmailThread: () -> Unit,
  onReplyToThread: (GmailThreadDetail) -> Unit,
  onSummarizeThread: (GmailThreadDetail) -> Unit,
  onCopyText: (String) -> Unit,
  onOpenModels: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedTab by rememberSaveable { mutableIntStateOf(0) }
  var reviewDraft by remember { mutableStateOf<EmailDraft?>(null) }
  var draftToRename by remember { mutableStateOf<EmailDraft?>(null) }
  var draftToDelete by remember { mutableStateOf<EmailDraft?>(null) }
  var showClearActivityDialog by remember { mutableStateOf(false) }
  var showPrivacyDialog by remember { mutableStateOf(false) }

  val tabTitles = listOf(
    "Studio",
    "Drafts (${drafts.size})",
    "Gmail",
    "Activity",
  )

  Column(
    modifier = modifier
      .fillMaxSize()
      .navigationBarsPadding(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 760.dp),
    ) {
      GmailStatusCard(
        accountState = gmailAccountState,
        connectivity = connectivity,
        onConnect = onConnectGmail,
        onDisconnect = onDisconnectGmail,
        onRefresh = {
          selectedTab = 2
          onRefreshGmail(null)
        },
        onShowPrivacy = { showPrivacyDialog = true },
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
      )

      SecondaryTabRow(
        selectedTabIndex = selectedTab,
        containerColor = MaterialTheme.colorScheme.background,
      ) {
        tabTitles.forEachIndexed { index, title ->
          Tab(
            selected = selectedTab == index,
            onClick = { selectedTab = index },
            text = {
              Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("email_tab_$index"),
          )
        }
      }

      when (selectedTab) {
        0 -> EmailStudioTab(
          composerDraft = composerDraft,
          purposeInput = purposeInput,
          mainMessageInput = mainMessageInput,
          sourceTextInput = sourceTextInput,
          conditionsInput = conditionsInput,
          selectedDocumentIds = selectedDocumentIds,
          availableDocuments = availableDocuments,
          documentProcessingProgress = documentProcessingProgress,
          citedSourcesSummary = citedSourcesSummary,
          toolMode = toolMode,
          replyType = replyType,
          improvementType = improvementType,
          targetLanguage = targetLanguage,
          summaryOutput = summaryOutput,
          isGenerating = isGeneratingEmail,
          generationError = emailGenerationError,
          isSending = isSendingEmail,
          connectivity = connectivity,
          engineStatus = engineStatus,
          starterModelDownloadInfo = starterModelDownloadInfo,
          onInstallStarterModel = onInstallStarterModel,
          onPauseStarterModelInstall = onPauseStarterModelInstall,
          isGmailConnected = gmailAccountState.isConnected,
          onSelectToolMode = onSelectToolMode,
          onOpenDraftsTab = { selectedTab = 1 },
          onSelectReplyType = onSelectReplyType,
          onSelectImprovementType = onSelectImprovementType,
          onSelectLanguage = onSelectLanguage,
          onPurposeChange = onPurposeChange,
          onMainMessageChange = onMainMessageChange,
          onSourceTextChange = onSourceTextChange,
          onConditionsChange = onConditionsChange,
          onPickSourceDocuments = onPickSourceDocuments,
          onToggleSourceDocument = onToggleSourceDocument,
          onClearSourceDocuments = onClearSourceDocuments,
          onCancelDocumentProcessing = onCancelDocumentProcessing,
          onUpdateComposer = onUpdateComposer,
          onResetComposer = onResetComposer,
          onGenerate = onGenerateEmail,
          onStop = onStopGeneration,
          onSaveLocal = { onSaveDraftLocal(composerDraft) },
          onSaveGmailDraft = { onSaveDraftToGmail(composerDraft) },
          onReviewAndSend = { reviewDraft = composerDraft },
          onPickAttachments = onPickAttachments,
          onRemoveAttachment = onRemoveAttachment,
          onCopySummary = onCopyText,
          onOpenModels = onOpenModels,
        )

        1 -> EmailDraftsTab(
          drafts = drafts,
          searchQuery = draftSearchQuery,
          onSearchChange = onDraftSearchChange,
          onNewDraft = {
            onResetComposer()
            selectedTab = 0
          },
          onLoadDraft = { draft ->
            onLoadDraft(draft)
            selectedTab = 0
          },
          onRenameDraft = { draftToRename = it },
          onReviewDraft = { reviewDraft = it },
          onDeleteDraft = { draftToDelete = it },
        )

        2 -> GmailInboxTab(
          accountState = gmailAccountState,
          connectivity = connectivity,
          messages = gmailMessages,
          searchQuery = gmailSearchQuery,
          isLoading = gmailInboxLoading,
          isLoadingThread = isLoadingGmailThread,
          errorMessage = gmailInboxError,
          onConnect = onConnectGmail,
          onSearchChange = onGmailSearchChange,
          onRefresh = onRefreshGmail,
          onOpenThread = onOpenGmailThread,
        )

        3 -> EmailActivityTab(
          activityLog = activityLog,
          onRequestClear = { showClearActivityDialog = true },
        )
      }
    }
  }

  reviewDraft?.let { draft ->
    ReviewAndSendEmailDialog(
      initialDraft = draft,
      senderEmail = gmailAccountState.emailAddress,
      isOnline = connectivity.isOnline,
      isGmailConnected = gmailAccountState.isConnected,
      isSending = isSendingEmail,
      onSaveDraft = { edited ->
        onSaveDraftLocal(edited)
        reviewDraft = null
      },
      onConfirmSend = { edited ->
        onSendEmailWithApproval(edited) { sent ->
          if (sent || !connectivity.isOnline || !gmailAccountState.isConnected) {
            reviewDraft = null
          }
        }
      },
      onDismiss = { reviewDraft = null },
    )
  }

  selectedGmailThread?.let { thread ->
    GmailThreadReaderDialog(
      thread = thread,
      onSummarize = {
        selectedTab = 0
        onSummarizeThread(thread)
      },
      onSmartReply = {
        selectedTab = 0
        onReplyToThread(thread)
      },
      onDismiss = onDismissGmailThread,
    )
  }

  draftToRename?.let { draft ->
    RenameDraftDialog(
      currentTitle = draft.title,
      onDismiss = { draftToRename = null },
      onConfirm = { newTitle ->
        onRenameDraft(draft.id, newTitle)
        draftToRename = null
      },
    )
  }

  draftToDelete?.let { draft ->
    ConfirmDeleteDialog(
      title = "Delete email draft?",
      message = "\"${draft.title}\" will be removed from local storage.",
      onDismiss = { draftToDelete = null },
      onConfirm = {
        onDeleteDraft(draft.id)
        draftToDelete = null
      },
    )
  }

  if (showClearActivityDialog) {
    ConfirmDeleteDialog(
      title = "Clear email activity log?",
      message = "Removes local metadata history entries. Saved drafts are not affected.",
      confirmLabel = "Clear",
      onDismiss = { showClearActivityDialog = false },
      onConfirm = {
        onClearActivity()
        showClearActivityDialog = false
      },
    )
  }

  if (showPrivacyDialog) {
    GmailRevocationInfoDialog(
      emailAddress = gmailAccountState.emailAddress,
      isConnected = gmailAccountState.isConnected,
      onDisconnect = onDisconnectGmail,
      onDismiss = { showPrivacyDialog = false },
    )
  }
}

@Composable
private fun GmailStatusCard(
  accountState: GmailAccountState,
  connectivity: ConnectivityStatus,
  onConnect: () -> Unit,
  onDisconnect: () -> Unit,
  onRefresh: () -> Unit,
  onShowPrivacy: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val containerColor = when {
    accountState.isConnected && connectivity.isOnline ->
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    accountState.tokenExpired ->
      MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
  }

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = containerColor,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = when {
            accountState.isConnected && connectivity.isOnline -> Icons.Outlined.CloudDone
            !connectivity.isOnline -> Icons.Outlined.CloudOff
            accountState.tokenExpired -> Icons.Outlined.WarningAmber
            else -> Icons.Outlined.MailOutline
          },
          contentDescription = "Gmail connection status",
          tint = when {
            accountState.isConnected && connectivity.isOnline -> MaterialTheme.colorScheme.primary
            accountState.tokenExpired -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurfaceVariant
          },
          modifier = Modifier.size(22.dp),
        )

        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = when {
              accountState.isAuthorizing -> "Connecting Gmail…"
              accountState.isConnected && accountState.emailAddress.isNotBlank() -> accountState.emailAddress
              accountState.isConnected -> "Gmail connected"
              accountState.tokenExpired -> "Gmail session expired"
              else -> "Gmail not connected"
            },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = if (!connectivity.isOnline) {
              "Offline · Local AI drafting ready · Gmail needs internet"
            } else {
              accountState.statusMessage
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }

        IconButton(
          onClick = onShowPrivacy,
          modifier = Modifier.testTag("gmail_privacy_info_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = "Gmail privacy and OAuth permissions",
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (accountState.isConnected) {
          OutlinedButton(
            onClick = onRefresh,
            enabled = connectivity.isOnline,
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("gmail_status_refresh_button"),
          ) {
            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Refresh")
          }
          TextButton(
            onClick = onDisconnect,
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("gmail_status_disconnect_button"),
          ) {
            Icon(Icons.Outlined.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Disconnect")
          }
        } else {
          Button(
            onClick = onConnect,
            enabled = !accountState.isAuthorizing && connectivity.isOnline,
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("gmail_status_connect_button"),
          ) {
            if (accountState.isAuthorizing) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
              Spacer(modifier = Modifier.width(6.dp))
            }
            Text(if (accountState.tokenExpired) "Reconnect Gmail" else "Connect Gmail")
          }
        }
      }
    }
  }
}

@Composable
private fun EmailStudioTab(
  composerDraft: EmailDraft,
  purposeInput: String,
  mainMessageInput: String,
  sourceTextInput: String,
  conditionsInput: String,
  selectedDocumentIds: Set<String>,
  availableDocuments: List<DocumentLibraryItem>,
  documentProcessingProgress: DocumentProcessingProgress?,
  citedSourcesSummary: String?,
  toolMode: EmailToolMode,
  replyType: EmailReplyType,
  improvementType: EmailImprovementType,
  targetLanguage: String,
  summaryOutput: String,
  isGenerating: Boolean,
  generationError: String?,
  isSending: Boolean,
  connectivity: ConnectivityStatus,
  engineStatus: EngineStatus,
  starterModelDownloadInfo: ModelDownloadInfo? = null,
  onInstallStarterModel: () -> Unit = {},
  onPauseStarterModelInstall: () -> Unit = {},
  isGmailConnected: Boolean,
  onSelectToolMode: (EmailToolMode) -> Unit,
  onOpenDraftsTab: () -> Unit,
  onSelectReplyType: (EmailReplyType) -> Unit,
  onSelectImprovementType: (EmailImprovementType) -> Unit,
  onSelectLanguage: (String) -> Unit,
  onPurposeChange: (String) -> Unit,
  onMainMessageChange: (String) -> Unit,
  onSourceTextChange: (String) -> Unit,
  onConditionsChange: (String) -> Unit,
  onPickSourceDocuments: () -> Unit,
  onToggleSourceDocument: (String) -> Unit,
  onClearSourceDocuments: () -> Unit,
  onCancelDocumentProcessing: () -> Unit,
  onUpdateComposer: ((EmailDraft) -> EmailDraft) -> Unit,
  onResetComposer: () -> Unit,
  onGenerate: () -> Unit,
  onStop: () -> Unit,
  onSaveLocal: () -> Unit,
  onSaveGmailDraft: () -> Unit,
  onReviewAndSend: () -> Unit,
  onPickAttachments: () -> Unit,
  onRemoveAttachment: (String) -> Unit,
  onCopySummary: (String) -> Unit,
  onOpenModels: () -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Tool mode quick selector (7 AI modes + Saved Drafts shortcut)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(
        text = "Email Tools",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        EmailToolMode.entries.forEach { mode ->
          FilterChip(
            selected = toolMode == mode,
            onClick = { onSelectToolMode(mode) },
            label = { Text(mode.label) },
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("email_tool_${mode.name.lowercase()}"),
          )
        }
        FilterChip(
          selected = false,
          onClick = onOpenDraftsTab,
          label = { Text("Saved Drafts") },
          leadingIcon = {
            Icon(Icons.Outlined.Drafts, contentDescription = null, modifier = Modifier.size(16.dp))
          },
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("email_tool_saved_drafts"),
        )
      }
      Text(
        text = toolMode.subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    val dlState = starterModelDownloadInfo?.state
    val showModelBanner = engineStatus.loadedModelId == null && (
      !engineStatus.isDownloaded ||
        engineStatus.state == EngineConnectionState.LOADING ||
        dlState == ModelInstallStatus.DOWNLOADING ||
        dlState == ModelInstallStatus.VERIFYING
      )
    if (showModelBanner) {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Outlined.AutoAwesome,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            val bannerText = when {
              engineStatus.state == EngineConnectionState.LOADING ->
                "Loading ${engineStatus.activeModelName} into memory…"
              dlState == ModelInstallStatus.DOWNLOADING -> {
                val pct = ((starterModelDownloadInfo.progressFraction) * 100f).toInt().coerceIn(0, 100)
                val speed = if (starterModelDownloadInfo.speedBytesPerSec > 0L) {
                  " · ${FormatUtils.formatBytes(starterModelDownloadInfo.speedBytesPerSec)}/s"
                } else {
                  ""
                }
                "Installing ${engineStatus.activeModelName}… $pct%$speed"
              }
              dlState == ModelInstallStatus.VERIFYING ->
                "Verifying ${engineStatus.activeModelName}…"
              dlState == ModelInstallStatus.PAUSED -> {
                val pct = ((starterModelDownloadInfo.progressFraction) * 100f).toInt().coerceIn(0, 100)
                "${engineStatus.activeModelName} install paused ($pct%)."
              }
              dlState == ModelInstallStatus.FAILED ->
                starterModelDownloadInfo.errorMessage ?: "Local AI model install paused. Tap Retry when online."
              !connectivity.isOnline ->
                "Connect to internet once to auto-install ${engineStatus.activeModelName} for offline email writing."
              else ->
                "Installing starter AI model (${engineStatus.activeModelName}) for offline email writing."
            }
            Text(
              text = bannerText,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.weight(1f),
            )
            when {
              dlState == ModelInstallStatus.DOWNLOADING -> {
                TextButton(
                  onClick = onPauseStarterModelInstall,
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("email_pause_starter_model_button"),
                ) {
                  Text("Pause")
                }
              }
              dlState == ModelInstallStatus.PAUSED || dlState == ModelInstallStatus.FAILED -> {
                TextButton(
                  onClick = onInstallStarterModel,
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("email_retry_starter_model_button"),
                ) {
                  Text(if (dlState == ModelInstallStatus.PAUSED) "Resume" else "Retry")
                }
              }
              engineStatus.state != EngineConnectionState.LOADING && dlState != ModelInstallStatus.VERIFYING -> {
                TextButton(
                  onClick = onOpenModels,
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("email_open_models_button"),
                ) {
                  Text("Models")
                }
              }
            }
          }
          if (dlState == ModelInstallStatus.DOWNLOADING) {
            LinearProgressIndicator(
              progress = { starterModelDownloadInfo.progressFraction.coerceIn(0f, 1f) },
              modifier = Modifier.fillMaxWidth(),
            )
          } else if (dlState == ModelInstallStatus.VERIFYING || engineStatus.state == EngineConnectionState.LOADING) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
          }
        }
      }
    }

    // Mode-specific inputs
    val isComposeMode = toolMode == EmailToolMode.WRITE || toolMode == EmailToolMode.PROFESSIONAL
    val supportsDocsAndConditions = isComposeMode || toolMode == EmailToolMode.REPLY

    if (supportsDocsAndConditions) {
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.weight(1f),
            ) {
              Icon(
                imageVector = Icons.Outlined.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
              )
              Column {
                Text(
                  text = "Document & Conditions",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = if (selectedDocumentIds.isEmpty()) {
                    "Upload PDF, DOCX, TXT or CSV and add your rules"
                  } else {
                    "${selectedDocumentIds.size} source doc${if (selectedDocumentIds.size == 1) "" else "s"} selected for AI"
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            if (selectedDocumentIds.isNotEmpty()) {
              TextButton(
                onClick = onClearSourceDocuments,
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("email_clear_source_docs_button"),
              ) {
                Text("Clear")
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            OutlinedButton(
              onClick = onPickSourceDocuments,
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("email_upload_source_doc_button"),
            ) {
              Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Upload Document")
            }
          }

          documentProcessingProgress?.let { prog ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "${prog.fileName} · ${prog.stage}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.secondary,
                  modifier = Modifier.weight(1f),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                TextButton(
                  onClick = onCancelDocumentProcessing,
                  modifier = Modifier.heightIn(min = 48.dp),
                ) {
                  Text("Cancel")
                }
              }
              if (prog.isIndeterminate) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
              } else {
                LinearProgressIndicator(
                  progress = { prog.fraction.coerceIn(0f, 1f) },
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            }
          }

          if (availableDocuments.isNotEmpty()) {
            val readyDocs = remember(availableDocuments) {
              availableDocuments.filter { it.document.chunkCount > 0 }
            }
            if (readyDocs.isNotEmpty()) {
              Text(
                text = "Tap to use uploaded documents",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                readyDocs.forEach { item ->
                  val selected = item.document.id in selectedDocumentIds
                  FilterChip(
                    selected = selected,
                    onClick = { onToggleSourceDocument(item.document.id) },
                    label = {
                      Text(
                        text = item.document.fileName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    },
                    modifier = Modifier
                      .heightIn(min = 48.dp)
                      .testTag("email_source_doc_chip_${item.document.id}"),
                  )
                }
              }
            }
          }

          OutlinedTextField(
            value = conditionsInput,
            onValueChange = onConditionsChange,
            label = { Text("Conditions / Rules for Email") },
            placeholder = {
              Text("e.g., Mention invoice amount & due date; polite but firm; max 120 words")
            },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("email_conditions_input"),
          )
        }
      }
    }

    Card(
      shape = RoundedCornerShape(16.dp),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (isComposeMode) {
          OutlinedTextField(
            value = composerDraft.toAddresses,
            onValueChange = { value -> onUpdateComposer { it.copy(toAddresses = value) } },
            label = { Text("Recipient (To)") },
            placeholder = { Text("name@example.com") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("email_to_input"),
          )
          OutlinedTextField(
            value = composerDraft.subject,
            onValueChange = { value -> onUpdateComposer { it.copy(subject = value) } },
            label = { Text("Subject hint") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("email_subject_hint_input"),
          )
          OutlinedTextField(
            value = purposeInput,
            onValueChange = onPurposeChange,
            label = { Text("Purpose") },
            placeholder = { Text("e.g., Schedule project kickoff next Tuesday") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("email_purpose_input"),
          )
          OutlinedTextField(
            value = mainMessageInput,
            onValueChange = onMainMessageChange,
            label = { Text("Main message / key points") },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("email_main_message_input"),
          )
        } else {
          OutlinedTextField(
            value = sourceTextInput,
            onValueChange = onSourceTextChange,
            label = {
              Text(
                when (toolMode) {
                  EmailToolMode.REPLY -> "Original email to reply to"
                  EmailToolMode.SUMMARIZE -> "Email text to summarize"
                  EmailToolMode.TRANSLATE -> "Email text to translate"
                  else -> "Existing email draft"
                }
              )
            },
            minLines = 4,
            maxLines = 10,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("email_source_text_input"),
          )

          if (toolMode == EmailToolMode.REPLY) {
            Text(
              text = "Reply intent",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              EmailReplyType.entries.forEach { type ->
                FilterChip(
                  selected = replyType == type,
                  onClick = { onSelectReplyType(type) },
                  label = { Text(type.label) },
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("email_reply_type_${type.name.lowercase()}"),
                )
              }
            }
            OutlinedTextField(
              value = mainMessageInput,
              onValueChange = onMainMessageChange,
              label = { Text("Extra details to include (optional)") },
              minLines = 2,
              maxLines = 4,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("email_reply_extra_notes_input"),
            )
          }

          if (toolMode == EmailToolMode.IMPROVE) {
            Text(
              text = "Improvement goal",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              EmailImprovementType.entries.forEach { goal ->
                FilterChip(
                  selected = improvementType == goal,
                  onClick = { onSelectImprovementType(goal) },
                  label = { Text(goal.label) },
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("email_improve_${goal.name.lowercase()}"),
                )
              }
            }
          }
        }

        if (toolMode != EmailToolMode.TRANSLATE && toolMode != EmailToolMode.SUMMARIZE) {
          Text(
            text = "Tone",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            EmailTone.entries.forEach { tone ->
              FilterChip(
                selected = composerDraft.tone == tone,
                onClick = { onUpdateComposer { it.copy(tone = tone) } },
                label = { Text(tone.label) },
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("email_tone_${tone.name.lowercase()}"),
              )
            }
          }
        }

        Text(
          text = if (toolMode == EmailToolMode.TRANSLATE) "Target language" else "Language",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          EMAIL_LANGUAGES.forEach { lang ->
            FilterChip(
              selected = targetLanguage == lang,
              onClick = { onSelectLanguage(lang) },
              label = { Text(lang) },
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("email_lang_${lang.lowercase()}"),
            )
          }
        }

        AnimatedVisibility(visible = generationError != null) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = generationError.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.padding(10.dp),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (isGenerating) {
            OutlinedButton(
              onClick = onStop,
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("email_stop_button"),
            ) {
              Icon(Icons.Outlined.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Stop")
            }
          } else {
            Button(
              onClick = onGenerate,
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("email_generate_button"),
            ) {
              Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                if ((selectedDocumentIds.isNotEmpty() || conditionsInput.isNotBlank()) &&
                  (toolMode == EmailToolMode.WRITE || toolMode == EmailToolMode.PROFESSIONAL)
                ) {
                  "Write Email from Doc"
                } else {
                  "Generate Offline"
                }
              )
            }
          }
          TextButton(
            onClick = onResetComposer,
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("email_reset_button"),
          ) {
            Text("Clear")
          }
        }

        if (isGenerating) {
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
      }
    }

    // Structured summary card for Summarize mode
    if (toolMode == EmailToolMode.SUMMARIZE) {
      if (summaryOutput.isNotBlank()) {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
          ),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Email Summary",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
              TextButton(
                onClick = { onCopySummary(summaryOutput) },
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("email_copy_summary_button"),
              ) {
                Text("Copy")
              }
            }
            Text(
              text = "Facts from the email are listed separately from AI-suggested next steps.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = summaryOutput,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }
    } else {
      // Editable draft card with attachments and save/send actions
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Draft Editor",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            StatusPill(status = composerDraft.status)
          }

          if (!citedSourcesSummary.isNullOrBlank()) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = "Grounded in: $citedSourcesSummary",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }
          }

          OutlinedTextField(
            value = composerDraft.subject,
            onValueChange = { value -> onUpdateComposer { it.copy(subject = value) } },
            label = { Text("Subject") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("email_draft_subject_input"),
          )

          OutlinedTextField(
            value = composerDraft.body,
            onValueChange = { value -> onUpdateComposer { it.copy(body = value) } },
            label = { Text("Email body") },
            minLines = 6,
            maxLines = 16,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("email_draft_body_input"),
          )

          // Attachments section (18 MB raw limit -> 25 MB Base64 MIME)
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Attachments (max 18 MB raw)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              OutlinedButton(
                onClick = onPickAttachments,
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("email_attach_files_button"),
              ) {
                Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Attach")
              }
            }
            composerDraft.attachments.forEach { att ->
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.AttachFile,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary,
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = att.name,
                      style = MaterialTheme.typography.bodySmall,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = FormatUtils.formatBytes(att.sizeBytes),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  IconButton(
                    onClick = { onRemoveAttachment(att.id) },
                    modifier = Modifier.testTag("email_remove_attachment_${att.id}"),
                  ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Remove attachment")
                  }
                }
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = onSaveLocal,
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("email_save_local_button"),
            ) {
              Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Save Local")
            }
            OutlinedButton(
              onClick = onSaveGmailDraft,
              enabled = !isSending,
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("email_save_gmail_draft_button"),
            ) {
              Icon(Icons.Outlined.Drafts, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Gmail Draft")
            }
          }

          Button(
            onClick = onReviewAndSend,
            enabled = !isSending,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("email_review_send_button"),
          ) {
            Icon(
              imageVector = if (connectivity.isOnline && isGmailConnected) {
                Icons.AutoMirrored.Outlined.Send
              } else {
                Icons.Outlined.Save
              },
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              if (connectivity.isOnline && isGmailConnected) {
                "Review & Send via Gmail"
              } else {
                "Review & Save Offline"
              }
            )
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(12.dp))
  }
}

@Composable
private fun EmailDraftsTab(
  drafts: List<EmailDraft>,
  searchQuery: String,
  onSearchChange: (String) -> Unit,
  onNewDraft: () -> Unit,
  onLoadDraft: (EmailDraft) -> Unit,
  onRenameDraft: (EmailDraft) -> Unit,
  onReviewDraft: (EmailDraft) -> Unit,
  onDeleteDraft: (EmailDraft) -> Unit,
) {
  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchChange,
        placeholder = { Text("Search saved drafts") },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        trailingIcon = {
          if (searchQuery.isNotEmpty()) {
            IconButton(onClick = { onSearchChange("") }) {
              Icon(Icons.Outlined.Close, contentDescription = "Clear search")
            }
          }
        },
        singleLine = true,
        modifier = Modifier
          .weight(1f)
          .testTag("email_drafts_search_input"),
      )
      Button(
        onClick = onNewDraft,
        contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("email_new_draft_button"),
      ) {
        Icon(Icons.Outlined.Add, contentDescription = "New draft")
      }
    }

    if (drafts.isEmpty()) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(32.dp),
        contentAlignment = Alignment.Center,
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.Drafts,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(44.dp),
          )
          Text(
            text = if (searchQuery.isBlank()) "No saved email drafts yet" else "No matching drafts",
            style = MaterialTheme.typography.titleMedium,
          )
          Text(
            text = "Drafts stay securely on this device and work offline.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    } else {
      LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        items(drafts, key = { it.id }) { draft ->
          Card(
            onClick = { onLoadDraft(draft) },
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("email_draft_card_${draft.id}"),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = draft.title,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                StatusPill(status = draft.status)
              }

              if (draft.toAddresses.isNotBlank()) {
                Text(
                  text = "To: ${draft.toAddresses}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (draft.body.isNotBlank()) {
                Text(
                  text = draft.body,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (draft.errorMessage.isNotBlank()) {
                Text(
                  text = draft.errorMessage,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.error,
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "${draft.tone.label} · ${FormatUtils.formatTimestamp(draft.updatedAt)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row {
                  IconButton(
                    onClick = { onRenameDraft(draft) },
                    modifier = Modifier.testTag("email_draft_rename_${draft.id}"),
                  ) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Rename draft", modifier = Modifier.size(18.dp))
                  }
                  IconButton(
                    onClick = { onReviewDraft(draft) },
                    modifier = Modifier.testTag("email_draft_send_${draft.id}"),
                  ) {
                    Icon(
                      Icons.AutoMirrored.Outlined.Send,
                      contentDescription = "Review and send draft",
                      modifier = Modifier.size(18.dp),
                    )
                  }
                  IconButton(
                    onClick = { onDeleteDraft(draft) },
                    modifier = Modifier.testTag("email_draft_delete_${draft.id}"),
                  ) {
                    Icon(
                      Icons.Outlined.DeleteOutline,
                      contentDescription = "Delete draft",
                      tint = MaterialTheme.colorScheme.error,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun GmailInboxTab(
  accountState: GmailAccountState,
  connectivity: ConnectivityStatus,
  messages: List<GmailMessageSummary>,
  searchQuery: String,
  isLoading: Boolean,
  isLoadingThread: Boolean,
  errorMessage: String?,
  onConnect: () -> Unit,
  onSearchChange: (String) -> Unit,
  onRefresh: (String?) -> Unit,
  onOpenThread: (String) -> Unit,
) {
  Column(modifier = Modifier.fillMaxSize()) {
    if (!accountState.isConnected) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(32.dp),
        contentAlignment = Alignment.Center,
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.Email,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp),
          )
          Text(
            text = "Connect Gmail via OAuth 2.0",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "View accessible threads, summarize emails, draft replies offline, and send after your explicit approval. Threads remain in memory only unless you save a reply draft.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(
            onClick = onConnect,
            enabled = connectivity.isOnline && !accountState.isAuthorizing,
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("gmail_tab_connect_button"),
          ) {
            Text(if (connectivity.isOnline) "Connect Gmail" else "Offline — Connect When Online")
          }
        }
      }
      return@Column
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchChange,
        placeholder = { Text("Search Gmail (e.g., from:boss)") },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onRefresh(searchQuery) }),
        modifier = Modifier
          .weight(1f)
          .testTag("gmail_search_input"),
      )
      IconButton(
        onClick = { onRefresh(searchQuery) },
        enabled = connectivity.isOnline && !isLoading,
        modifier = Modifier.testTag("gmail_search_refresh_button"),
      ) {
        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh Gmail inbox")
      }
    }

    Text(
      text = "Privacy: fetched Gmail messages stay in memory only unless you explicitly save a reply draft.",
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 16.dp),
    )

    if (isLoading || isLoadingThread) {
      LinearProgressIndicator(
        modifier = Modifier
          .fillMaxWidth()
          .padding(top = 8.dp),
      )
    }

    errorMessage?.let { err ->
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 8.dp),
      ) {
        Text(
          text = err,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onErrorContainer,
          modifier = Modifier.padding(12.dp),
        )
      }
    }

    if (messages.isEmpty() && !isLoading) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(32.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = if (errorMessage == null) "No Gmail messages matched. Tap Refresh to load." else "Unable to display messages.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        items(messages, key = { it.id }) { msg ->
          Card(
            onClick = { onOpenThread(msg.threadId) },
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(
              containerColor = if (msg.isUnread) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
              } else {
                MaterialTheme.colorScheme.surface
              },
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("gmail_message_card_${msg.id}"),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                if (msg.isUnread) {
                  Icon(
                    imageVector = Icons.Outlined.MarkEmailUnread,
                    contentDescription = "Unread",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                  )
                }
                Text(
                  text = msg.from,
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = if (msg.isUnread) FontWeight.Bold else FontWeight.Medium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                if (msg.hasAttachments) {
                  Icon(
                    imageVector = Icons.Outlined.AttachFile,
                    contentDescription = "Has attachments",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                  )
                }
              }
              Text(
                text = msg.subject,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (msg.isUnread) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (msg.snippet.isNotBlank()) {
                Text(
                  text = msg.snippet,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (msg.dateHeader.isNotBlank()) {
                Text(
                  text = msg.dateHeader,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun EmailActivityTab(
  activityLog: List<EmailActivityItem>,
  onRequestClear: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Local Email Activity",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = "Metadata only — no email bodies or OAuth tokens are logged.",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (activityLog.isNotEmpty()) {
        TextButton(
          onClick = onRequestClear,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("email_clear_activity_button"),
        ) {
          Text("Clear")
        }
      }
    }

    if (activityLog.isEmpty()) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(32.dp),
        contentAlignment = Alignment.Center,
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.History,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(44.dp),
          )
          Text(
            text = "No email activity recorded yet",
            style = MaterialTheme.typography.titleMedium,
          )
        }
      }
    } else {
      LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(activityLog, key = { it.id }) { item ->
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalAlignment = Alignment.Top,
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Outlined.Reply,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = item.actionType.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Text(
                    text = FormatUtils.formatTimestamp(item.timestamp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Text(
                  text = item.subject,
                  style = MaterialTheme.typography.bodySmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (item.recipientSummary.isNotBlank()) {
                  Text(
                    text = "To: ${item.recipientSummary}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                if (item.status.isNotBlank() || item.detailNote.isNotBlank()) {
                  Text(
                    text = listOf(item.status, item.detailNote).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StatusPill(status: EmailDraftStatus) {
  val bgColor = when (status) {
    EmailDraftStatus.SENT -> MaterialTheme.colorScheme.primaryContainer
    EmailDraftStatus.GMAIL_DRAFT -> MaterialTheme.colorScheme.tertiaryContainer
    EmailDraftStatus.OFFLINE_QUEUED -> MaterialTheme.colorScheme.secondaryContainer
    EmailDraftStatus.FAILED -> MaterialTheme.colorScheme.errorContainer
    EmailDraftStatus.DRAFT -> MaterialTheme.colorScheme.surfaceVariant
  }
  val fgColor = when (status) {
    EmailDraftStatus.SENT -> MaterialTheme.colorScheme.onPrimaryContainer
    EmailDraftStatus.GMAIL_DRAFT -> MaterialTheme.colorScheme.onTertiaryContainer
    EmailDraftStatus.OFFLINE_QUEUED -> MaterialTheme.colorScheme.onSecondaryContainer
    EmailDraftStatus.FAILED -> MaterialTheme.colorScheme.onErrorContainer
    EmailDraftStatus.DRAFT -> MaterialTheme.colorScheme.onSurfaceVariant
  }

  Surface(
    shape = RoundedCornerShape(999.dp),
    color = bgColor,
  ) {
    Text(
      text = status.label,
      style = MaterialTheme.typography.labelSmall,
      color = fgColor,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
    )
  }
}
