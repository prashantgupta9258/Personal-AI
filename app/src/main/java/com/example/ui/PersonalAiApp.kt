package com.example.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.AppRoute
import com.example.domain.model.AttachmentType
import com.example.domain.model.ChatMessage
import com.example.domain.model.Conversation
import com.example.domain.model.WorkspaceTag
import com.example.ui.components.AppHeader
import com.example.ui.components.AttachmentMenu
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EditMessageDialog
import com.example.ui.components.ExportJsonDialog
import com.example.ui.components.MemoryEditorDialog
import com.example.ui.components.RenameConversationDialog
import com.example.ui.components.Sidebar
import com.example.data.documents.DocumentValidation
import com.example.data.email.EmailAttachmentValidator
import com.example.data.tools.AiToolCatalog
import com.example.data.vision.ImageProcessor
import com.example.ui.screens.AiToolDetailScreen
import com.example.ui.screens.AiToolsDashboardScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.DocumentDetailDialog
import com.example.ui.screens.DocumentLibraryScreen
import com.example.ui.screens.EmailAssistantHubScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ImageDetailDialog
import com.example.ui.screens.ImageLibraryScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.ModelsScreen
import com.example.ui.screens.PrivacySecurityScreen
import com.example.ui.screens.SearchChatsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StorageManagementScreen
import com.example.ui.viewmodel.PersonalAiViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PersonalAiApp(viewModel: PersonalAiViewModel) {
  val currentRoute by viewModel.currentRoute.collectAsStateWithLifecycle()
  val conversations by viewModel.conversations.collectAsStateWithLifecycle()
  val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
  val searchMessageHits by viewModel.searchMessageHits.collectAsStateWithLifecycle()
  val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
  val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
  val selectedSearchWorkspace by viewModel.selectedSearchWorkspace.collectAsStateWithLifecycle()
  val showArchivedInSearch by viewModel.showArchivedInSearch.collectAsStateWithLifecycle()
  val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
  val memoryEntries by viewModel.memoryEntries.collectAsStateWithLifecycle()
  val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
  val activeConversation by viewModel.activeConversation.collectAsStateWithLifecycle()
  val activeMessages by viewModel.activeMessages.collectAsStateWithLifecycle()
  val hasOlderMessages by viewModel.hasOlderMessages.collectAsStateWithLifecycle()
  val olderRemainingCount by viewModel.olderRemainingCount.collectAsStateWithLifecycle()
  val imageLibraryItems by viewModel.imageLibraryItems.collectAsStateWithLifecycle()
  val imageLibrarySearchQuery by viewModel.imageLibrarySearchQuery.collectAsStateWithLifecycle()
  val visionCacheBytes by viewModel.visionCacheBytes.collectAsStateWithLifecycle()
  val isRunningOcrForId by viewModel.isRunningOcrForId.collectAsStateWithLifecycle()
  val imageDetailTarget by viewModel.imageDetailTarget.collectAsStateWithLifecycle()
  val documentLibraryItems by viewModel.documentLibraryItems.collectAsStateWithLifecycle()
  val documentSearchQuery by viewModel.documentSearchQuery.collectAsStateWithLifecycle()
  val documentProcessingProgress by viewModel.documentProcessingProgress.collectAsStateWithLifecycle()
  val documentStorageBytes by viewModel.documentStorageBytes.collectAsStateWithLifecycle()
  val documentDetailTarget by viewModel.documentDetailTarget.collectAsStateWithLifecycle()
  val documentPreviewChunks by viewModel.documentPreviewChunks.collectAsStateWithLifecycle()
  val documentPreviewHasMore by viewModel.documentPreviewHasMore.collectAsStateWithLifecycle()
  val documentInnerSearchQuery by viewModel.documentInnerSearchQuery.collectAsStateWithLifecycle()
  val documentInnerSearchResults by viewModel.documentInnerSearchResults.collectAsStateWithLifecycle()
  val isRunningPdfOcr by viewModel.isRunningPdfOcr.collectAsStateWithLifecycle()
  val pdfOcrStage by viewModel.pdfOcrStage.collectAsStateWithLifecycle()
  val lastCitedSources by viewModel.lastCitedSources.collectAsStateWithLifecycle()
  val emailDrafts by viewModel.emailDrafts.collectAsStateWithLifecycle()
  val emailDraftSearchQuery by viewModel.emailDraftSearchQuery.collectAsStateWithLifecycle()
  val emailActivity by viewModel.emailActivity.collectAsStateWithLifecycle()
  val gmailAccountState by viewModel.gmailAccountState.collectAsStateWithLifecycle()
  val pendingGmailResolution by viewModel.pendingGmailResolution.collectAsStateWithLifecycle()
  val gmailMessages by viewModel.gmailMessages.collectAsStateWithLifecycle()
  val gmailSearchQuery by viewModel.gmailSearchQuery.collectAsStateWithLifecycle()
  val gmailInboxLoading by viewModel.gmailInboxLoading.collectAsStateWithLifecycle()
  val gmailInboxError by viewModel.gmailInboxError.collectAsStateWithLifecycle()
  val selectedGmailThread by viewModel.selectedGmailThread.collectAsStateWithLifecycle()
  val isLoadingGmailThread by viewModel.isLoadingGmailThread.collectAsStateWithLifecycle()
  val emailComposerDraft by viewModel.emailComposerDraft.collectAsStateWithLifecycle()
  val emailPurposeInput by viewModel.emailPurposeInput.collectAsStateWithLifecycle()
  val emailMainMessageInput by viewModel.emailMainMessageInput.collectAsStateWithLifecycle()
  val emailSourceTextInput by viewModel.emailSourceTextInput.collectAsStateWithLifecycle()
  val emailConditionsInput by viewModel.emailConditionsInput.collectAsStateWithLifecycle()
  val emailSelectedDocumentIds by viewModel.emailSelectedDocumentIds.collectAsStateWithLifecycle()
  val emailDocumentSourcesSummary by viewModel.emailDocumentSourcesSummary.collectAsStateWithLifecycle()
  val emailToolMode by viewModel.emailToolMode.collectAsStateWithLifecycle()
  val emailReplyType by viewModel.emailReplyType.collectAsStateWithLifecycle()
  val emailImprovementType by viewModel.emailImprovementType.collectAsStateWithLifecycle()
  val emailTargetLanguage by viewModel.emailTargetLanguage.collectAsStateWithLifecycle()
  val emailSummaryOutput by viewModel.emailSummaryOutput.collectAsStateWithLifecycle()
  val isGeneratingEmail by viewModel.isGeneratingEmail.collectAsStateWithLifecycle()
  val emailGenerationError by viewModel.emailGenerationError.collectAsStateWithLifecycle()
  val isSendingEmail by viewModel.isSendingEmail.collectAsStateWithLifecycle()
  val activeToolId by viewModel.activeToolId.collectAsStateWithLifecycle()
  val toolInputText by viewModel.toolInputText.collectAsStateWithLifecycle()
  val toolOutputText by viewModel.toolOutputText.collectAsStateWithLifecycle()
  val toolPrimaryOption by viewModel.toolPrimaryOption.collectAsStateWithLifecycle()
  val toolSecondaryOption by viewModel.toolSecondaryOption.collectAsStateWithLifecycle()
  val toolTertiaryOption by viewModel.toolTertiaryOption.collectAsStateWithLifecycle()
  val toolLinkedDocumentId by viewModel.toolLinkedDocumentId.collectAsStateWithLifecycle()
  val toolVerifiedMath by viewModel.toolVerifiedMath.collectAsStateWithLifecycle()
  val isGeneratingTool by viewModel.isGeneratingTool.collectAsStateWithLifecycle()
  val toolGenerationError by viewModel.toolGenerationError.collectAsStateWithLifecycle()
  val savedToolResults by viewModel.savedToolResults.collectAsStateWithLifecycle()
  val savedToolSearchQuery by viewModel.savedToolSearchQuery.collectAsStateWithLifecycle()
  val draftInput by viewModel.draftInput.collectAsStateWithLifecycle()
  val pendingAttachments by viewModel.pendingAttachments.collectAsStateWithLifecycle()
  val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
  val streamingSpeedTps by viewModel.streamingSpeedTps.collectAsStateWithLifecycle()
  val omittedHistoryCount by viewModel.omittedHistoryCount.collectAsStateWithLifecycle()
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val connectivity by viewModel.connectivity.collectAsStateWithLifecycle()
  val engineStatus by viewModel.engineStatus.collectAsStateWithLifecycle()
  val downloadStates by viewModel.downloadStates.collectAsStateWithLifecycle()
  val modelCompatibilities by viewModel.modelCompatibilities.collectAsStateWithLifecycle()
  val deviceCapabilities by viewModel.deviceCapabilities.collectAsStateWithLifecycle()
  val deviceSpeedProfile by viewModel.deviceSpeedProfile.collectAsStateWithLifecycle()
  val sessionOnlineBytes by viewModel.sessionOnlineBytes.collectAsStateWithLifecycle()
  val modelsStorageBytes by viewModel.modelsStorageBytes.collectAsStateWithLifecycle()
  val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
  val storageBreakdown by viewModel.storageBreakdown.collectAsStateWithLifecycle()
  val exportPreviewTitle by viewModel.exportPreviewTitle.collectAsStateWithLifecycle()
  val exportJsonPreview by viewModel.exportJsonPreview.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  val clipboard = LocalClipboardManager.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var showAttachmentMenu by remember { mutableStateOf(false) }
  var conversationToRename by remember { mutableStateOf<Conversation?>(null) }
  var conversationToDelete by remember { mutableStateOf<Conversation?>(null) }
  var messageToEdit by remember { mutableStateOf<ChatMessage?>(null) }
  var messageToDelete by remember { mutableStateOf<ChatMessage?>(null) }
  var messageToMemorize by remember { mutableStateOf<ChatMessage?>(null) }
  var ocrTextToMemorize by remember { mutableStateOf<Pair<String, String?>?>(null) }
  var navigateToChatOnAttach by remember { mutableStateOf(false) }
  var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

  LaunchedEffect(Unit) {
    viewModel.snackbarEvents.collect { msg ->
      snackbarHostState.showSnackbar(msg)
    }
  }

  val multiImagePickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8),
  ) { uris ->
    if (uris.isNotEmpty()) {
      viewModel.attachMultipleImages(uris)
      if (navigateToChatOnAttach) {
        navigateToChatOnAttach = false
        viewModel.navigateTo(AppRoute.HOME)
      }
    } else {
      navigateToChatOnAttach = false
    }
  }

  val imageStoragePickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      viewModel.attachUri(uri, AttachmentType.IMAGE)
      if (navigateToChatOnAttach) {
        navigateToChatOnAttach = false
        viewModel.navigateTo(AppRoute.HOME)
      }
    } else {
      navigateToChatOnAttach = false
    }
  }

  val takePictureLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.TakePicture(),
  ) { success ->
    val captured = pendingCameraUri
    pendingCameraUri = null
    if (success && captured != null) {
      viewModel.attachUri(captured, AttachmentType.IMAGE)
      if (navigateToChatOnAttach) {
        navigateToChatOnAttach = false
        viewModel.navigateTo(AppRoute.HOME)
      }
    } else {
      navigateToChatOnAttach = false
    }
  }

  val launchCameraNow: () -> Unit = {
    runCatching {
      val (_, uri) = ImageProcessor.createTempCameraUri(context)
      pendingCameraUri = uri
      takePictureLauncher.launch(uri)
    }.onFailure { err ->
      pendingCameraUri = null
      navigateToChatOnAttach = false
      viewModel.notifyMessage("Unable to open camera: ${err.message ?: "No camera available"}")
    }
  }

  val cameraPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      launchCameraNow()
    } else {
      navigateToChatOnAttach = false
      viewModel.notifyMessage("Camera permission denied. You can still pick images from Gallery or Storage.")
    }
  }

  val launchCameraWithPermission: (Boolean) -> Unit = { openHome ->
    navigateToChatOnAttach = openHome
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
      PackageManager.PERMISSION_GRANTED
    if (granted) {
      launchCameraNow()
    } else {
      cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }
  }

  val documentPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenMultipleDocuments(),
  ) { uris ->
    if (uris.isNotEmpty()) {
      if (navigateToChatOnAttach) {
        navigateToChatOnAttach = false
        viewModel.startNewChat()
      }
      viewModel.attachMultipleDocuments(uris)
    } else {
      navigateToChatOnAttach = false
    }
  }

  val launchImagePicker: (Boolean) -> Unit = { openHome ->
    navigateToChatOnAttach = openHome
    multiImagePickerLauncher.launch(
      PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    )
  }

  val launchImageStoragePicker: (Boolean) -> Unit = { openHome ->
    navigateToChatOnAttach = openHome
    imageStoragePickerLauncher.launch(arrayOf("image/jpeg", "image/jpg", "image/png", "image/webp"))
  }

  val restoreBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      scope.launch {
        val jsonResult = withContext(Dispatchers.IO) {
          runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
              ?: error("Unable to open selected backup file.")
          }
        }
        jsonResult.onSuccess { json ->
          viewModel.restoreBackupFromJson(json)
        }.onFailure { err ->
          viewModel.notifyMessage("Couldn't read backup file: ${err.message ?: "Unknown error"}")
        }
      }
    }
  }

  val launchDocumentPicker: (Boolean) -> Unit = { openHome ->
    navigateToChatOnAttach = openHome
    documentPickerLauncher.launch(DocumentValidation.SUPPORTED_PICKER_MIME_TYPES)
  }

  val emailAttachmentPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenMultipleDocuments(),
  ) { uris ->
    if (uris.isNotEmpty()) {
      viewModel.attachEmailFiles(uris)
    }
  }

  val emailSourceDocPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenMultipleDocuments(),
  ) { uris ->
    if (uris.isNotEmpty()) {
      viewModel.attachDocumentsForEmailAi(uris)
    }
  }

  val gmailOAuthLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.StartIntentSenderForResult(),
  ) { result ->
    viewModel.handleGmailAuthResolution(result.data)
  }

  LaunchedEffect(pendingGmailResolution) {
    val pendingIntent = pendingGmailResolution ?: return@LaunchedEffect
    runCatching {
      val request = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
      gmailOAuthLauncher.launch(request)
    }.onFailure { err ->
      viewModel.consumePendingGmailResolution()
      viewModel.notifyMessage("Unable to open Google consent dialog: ${err.message ?: "Unknown error"}")
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val isExpanded = maxWidth >= 840.dp
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    BackHandler(enabled = drawerState.isOpen || currentRoute != AppRoute.HOME) {
      if (drawerState.isOpen) {
        scope.launch { drawerState.close() }
      } else if (currentRoute == AppRoute.STORAGE || currentRoute == AppRoute.PRIVACY) {
        viewModel.navigateTo(AppRoute.SETTINGS)
      } else {
        viewModel.navigateTo(AppRoute.HOME)
      }
    }

    val sidebarContent: @Composable () -> Unit = {
      Sidebar(
        currentRoute = currentRoute,
        conversations = conversations,
        activeConversationId = activeConversationId,
        connectivity = connectivity,
        showCloseButton = !isExpanded,
        onCloseDrawer = { scope.launch { drawerState.close() } },
        onNewChat = {
          viewModel.startNewChat()
          if (!isExpanded) scope.launch { drawerState.close() }
        },
        onNavigate = { route ->
          viewModel.navigateTo(route)
          if (!isExpanded) scope.launch { drawerState.close() }
        },
        onSelectConversation = { conv ->
          viewModel.openConversation(conv.id)
          if (!isExpanded) scope.launch { drawerState.close() }
        },
        onRenameConversation = { conv -> conversationToRename = conv },
        onTogglePinConversation = viewModel::togglePinConversation,
        onDuplicateConversation = { conv -> viewModel.duplicateConversation(conv.id) },
        onToggleArchiveConversation = viewModel::toggleArchiveConversation,
        onExportConversationJson = { conv -> viewModel.exportConversationJson(conv.id) },
        onExportConversationTxt = { conv -> viewModel.exportConversationTxt(conv.id) },
        onDeleteConversation = { conv -> conversationToDelete = conv },
      )
    }

    val mainContent: @Composable () -> Unit = {
      val headerTitle = when (currentRoute) {
        AppRoute.HOME -> "Personal AI"
        AppRoute.CHAT -> activeConversation?.title ?: "Chat"
        AppRoute.SEARCH -> "Search Chats"
        AppRoute.TOOLS -> activeToolId?.title ?: "AI Tools"
        AppRoute.IMAGES -> "Images"
        AppRoute.DOCUMENTS -> "Documents"
        AppRoute.EMAIL -> "Email Assistant"
        AppRoute.MEMORY -> "Memory"
        AppRoute.MODELS -> "AI Models"
        AppRoute.SETTINGS -> "Settings"
        AppRoute.STORAGE -> "Storage Management"
        AppRoute.PRIVACY -> "Privacy & Security"
      }

      Scaffold(
        modifier = Modifier
          .fillMaxSize()
          .background(MaterialTheme.colorScheme.background),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
      ) { innerPadding ->
        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding),
        ) {
          AppHeader(
            title = headerTitle,
            engineStatus = engineStatus,
            connectivity = connectivity,
            onOpenDrawer = { scope.launch { drawerState.open() } },
            onOpenSettings = { viewModel.navigateTo(AppRoute.SETTINGS) },
            onModelStatusClick = { viewModel.navigateTo(AppRoute.MODELS) },
            showBackButton = (currentRoute == AppRoute.SETTINGS && !isExpanded) ||
              currentRoute == AppRoute.STORAGE ||
              currentRoute == AppRoute.PRIVACY,
            onBackClick = {
              if (currentRoute == AppRoute.STORAGE || currentRoute == AppRoute.PRIVACY) {
                viewModel.navigateTo(AppRoute.SETTINGS)
              } else {
                viewModel.navigateTo(AppRoute.HOME)
              }
            },
            showBrandLogo = currentRoute == AppRoute.HOME,
            showSettingsShortcut = currentRoute != AppRoute.SETTINGS &&
              currentRoute != AppRoute.STORAGE &&
              currentRoute != AppRoute.PRIVACY,
            showModelStatus = currentRoute == AppRoute.HOME ||
              currentRoute == AppRoute.CHAT ||
              currentRoute == AppRoute.EMAIL,
            activeDownloadInfo = downloadStates[settings.defaultModelId],
          )

          Crossfade(
            targetState = currentRoute,
            label = "route_crossfade",
            modifier = Modifier.weight(1f),
          ) { route ->
            when (route) {
              AppRoute.HOME -> HomeScreen(
                draftInput = draftInput,
                pendingAttachments = pendingAttachments,
                connectivity = connectivity,
                isGenerating = isGenerating,
                sendWithEnter = settings.sendWithEnter,
                onDraftChange = viewModel::updateDraft,
                onPromptSelected = viewModel::applyPromptSuggestion,
                onSend = { viewModel.sendMessage() },
                onStop = viewModel::stopGeneration,
                onOpenAttachmentMenu = { showAttachmentMenu = true },
                onPickImage = { launchImagePicker(false) },
                onCaptureCamera = { launchCameraWithPermission(false) },
                onPickDocument = { launchDocumentPicker(false) },
                onRemoveAttachment = viewModel::removePendingAttachment,
                onClearAllAttachments = viewModel::clearAllPendingAttachments,
                documentProcessingProgress = documentProcessingProgress,
                onCancelDocumentProcessing = viewModel::cancelDocumentProcessing,
                starterModelName = viewModel.starterModelDescriptor().name,
                starterDownloadInfo = downloadStates[settings.defaultModelId],
                onPauseStarterDownload = { viewModel.pauseDownload(settings.defaultModelId) },
                onResumeStarterDownload = viewModel::installStarterModel,
                onOpenModels = { viewModel.navigateTo(AppRoute.MODELS) },
              )

              AppRoute.CHAT -> ChatScreen(
                messages = activeMessages,
                hasOlderMessages = hasOlderMessages,
                olderRemainingCount = olderRemainingCount,
                draftInput = draftInput,
                pendingAttachments = pendingAttachments,
                connectivity = connectivity,
                engineStatus = engineStatus,
                isGenerating = isGenerating,
                streamingSpeedTps = streamingSpeedTps,
                omittedHistoryCount = omittedHistoryCount,
                sendWithEnter = settings.sendWithEnter,
                showTimestamps = settings.showTimestamps,
                onDraftChange = viewModel::updateDraft,
                onSend = { viewModel.sendMessage() },
                onStop = viewModel::stopGeneration,
                onLoadOlder = viewModel::loadOlderMessages,
                onCopyMessage = { text ->
                  clipboard.setText(AnnotatedString(text))
                  viewModel.notifyMessage("Copied to clipboard")
                },
                onShareMessage = { text ->
                  sharePlainText(context, text, activeConversation?.title ?: "Personal AI")
                },
                onSaveToMemory = { msg -> messageToMemorize = msg },
                onEditUserMessage = { msg -> messageToEdit = msg },
                onDeleteMessage = { msg -> messageToDelete = msg },
                onRegenerateMessage = viewModel::regenerateAfter,
                onOpenModels = { viewModel.navigateTo(AppRoute.MODELS) },
                onOpenAttachmentMenu = { showAttachmentMenu = true },
                onPickImage = { launchImagePicker(false) },
                onCaptureCamera = { launchCameraWithPermission(false) },
                onPickDocument = { launchDocumentPicker(false) },
                onRemoveAttachment = viewModel::removePendingAttachment,
                onClearAllAttachments = viewModel::clearAllPendingAttachments,
                onOpenImageDetail = { att -> viewModel.openImageDetail(att) },
                onOpenDocumentDetail = { att -> viewModel.openDocumentDetailByAttachment(att) },
                documentProcessingProgress = documentProcessingProgress,
                onCancelDocumentProcessing = viewModel::cancelDocumentProcessing,
                lastCitedSources = lastCitedSources,
              )

              AppRoute.SEARCH -> SearchChatsScreen(
                query = searchQuery,
                selectedWorkspace = selectedSearchWorkspace,
                showArchivedOnly = showArchivedInSearch,
                sortOrder = sortOrder,
                results = searchResults,
                messageHits = searchMessageHits,
                searchHistory = searchHistory,
                activeConversationId = activeConversationId,
                onQueryChange = viewModel::updateSearchQuery,
                onSubmitSearch = viewModel::submitSearchQuery,
                onClearSearchHistory = viewModel::clearSearchHistory,
                onSelectWorkspace = viewModel::selectSearchWorkspace,
                onToggleShowArchived = viewModel::setShowArchivedInSearch,
                onToggleSortOrder = viewModel::toggleSortOrder,
                onSelectConversation = { viewModel.openConversation(it.id) },
                onOpenConversationId = { viewModel.openConversation(it) },
                onRenameConversation = { conversationToRename = it },
                onTogglePinConversation = viewModel::togglePinConversation,
                onDuplicateConversation = { viewModel.duplicateConversation(it.id) },
                onToggleArchiveConversation = viewModel::toggleArchiveConversation,
                onExportConversationJson = { viewModel.exportConversationJson(it.id) },
                onExportConversationTxt = { viewModel.exportConversationTxt(it.id) },
                onDeleteConversation = { conversationToDelete = it },
                onNewChat = viewModel::startNewChat,
              )

              AppRoute.TOOLS -> {
                val selectedToolId = activeToolId
                if (selectedToolId == null) {
                  AiToolsDashboardScreen(
                    savedResults = savedToolResults,
                    savedSearchQuery = savedToolSearchQuery,
                    onSavedSearchChange = viewModel::updateSavedToolSearch,
                    onOpenTool = viewModel::openAiTool,
                    onOpenEmailAssistant = { viewModel.navigateTo(AppRoute.EMAIL) },
                    onOpenSavedResult = viewModel::openSavedToolResult,
                    onRenameSavedResult = viewModel::renameSavedToolResult,
                    onDeleteSavedResult = viewModel::deleteSavedToolResult,
                    onCopyText = { text ->
                      clipboard.setText(AnnotatedString(text))
                      viewModel.notifyMessage("Copied to clipboard")
                    },
                    onShareText = { title, text -> sharePlainText(context, text, title) },
                    onExportTxt = viewModel::exportToolResultAsTxtPreview,
                    onContinueInChat = viewModel::continueToolResultInChat,
                  )
                } else {
                  AiToolDetailScreen(
                    tool = AiToolCatalog.findById(selectedToolId),
                    inputText = toolInputText,
                    outputText = toolOutputText,
                    primaryOption = toolPrimaryOption,
                    secondaryOption = toolSecondaryOption,
                    tertiaryOption = toolTertiaryOption,
                    linkedDocumentId = toolLinkedDocumentId,
                    availableDocuments = documentLibraryItems,
                    verifiedMath = toolVerifiedMath,
                    isGenerating = isGeneratingTool,
                    generationError = toolGenerationError,
                    engineStatus = engineStatus,
                    onBack = viewModel::closeAiTool,
                    onInputChange = viewModel::updateToolInput,
                    onPrimaryOptionChange = viewModel::setToolPrimaryOption,
                    onSecondaryOptionChange = viewModel::setToolSecondaryOption,
                    onTertiaryOptionChange = viewModel::setToolTertiaryOption,
                    onSelectDocument = viewModel::setToolLinkedDocument,
                    onComputeMathLocally = viewModel::computeMathLocallyOnly,
                    onGenerate = viewModel::generateToolOutput,
                    onStop = viewModel::stopToolGeneration,
                    onClear = viewModel::clearToolWorkspace,
                    onCopyOutput = { text ->
                      clipboard.setText(AnnotatedString(text))
                      viewModel.notifyMessage("Copied to clipboard")
                    },
                    onSaveResult = { viewModel.saveCurrentToolResult() },
                    onShareOutput = { title, text -> sharePlainText(context, text, title) },
                    onExportTxt = viewModel::exportToolResultAsTxtPreview,
                    onContinueInChat = viewModel::continueToolResultInChat,
                    onOpenModels = { viewModel.navigateTo(AppRoute.MODELS) },
                  )
                }
              }

              AppRoute.IMAGES -> ImageLibraryScreen(
                imageItems = imageLibraryItems,
                imageConversations = conversations.filter { it.workspaceTag == WorkspaceTag.IMAGE },
                searchQuery = imageLibrarySearchQuery,
                visionCacheBytes = visionCacheBytes,
                isRunningOcrForId = isRunningOcrForId,
                hasVisionModelLoaded = engineStatus.loadedSupportsVision,
                onSearchQueryChange = viewModel::updateImageLibrarySearch,
                onPickGallery = { launchImagePicker(true) },
                onCaptureCamera = { launchCameraWithPermission(true) },
                onUploadFromStorage = { launchImageStoragePicker(true) },
                onClearVisionCache = viewModel::clearVisionTempCache,
                onOpenImageDetail = { item -> viewModel.openImageDetail(item) },
                onSelectConversation = { viewModel.openConversation(it.id) },
                onRenameConversation = { conversationToRename = it },
                onTogglePinConversation = viewModel::togglePinConversation,
                onDuplicateConversation = { viewModel.duplicateConversation(it.id) },
                onToggleArchiveConversation = viewModel::toggleArchiveConversation,
                onExportConversationJson = { viewModel.exportConversationJson(it.id) },
                onExportConversationTxt = { viewModel.exportConversationTxt(it.id) },
                onDeleteConversation = { conversationToDelete = it },
              )

              AppRoute.DOCUMENTS -> DocumentLibraryScreen(
                documents = documentLibraryItems,
                documentConversations = conversations.filter { it.workspaceTag == WorkspaceTag.DOCUMENT },
                searchQuery = documentSearchQuery,
                documentStorageBytes = documentStorageBytes,
                processingProgress = documentProcessingProgress,
                onSearchQueryChange = viewModel::updateDocumentSearch,
                onUploadDocuments = { launchDocumentPicker(false) },
                onCancelProcessing = viewModel::cancelDocumentProcessing,
                onOpenDocumentDetail = viewModel::openDocumentDetail,
                onCompareDocuments = viewModel::compareDocuments,
                onSelectConversation = { viewModel.openConversation(it.id) },
                onRenameConversation = { conversationToRename = it },
                onTogglePinConversation = viewModel::togglePinConversation,
                onDuplicateConversation = { viewModel.duplicateConversation(it.id) },
                onToggleArchiveConversation = viewModel::toggleArchiveConversation,
                onExportConversationJson = { viewModel.exportConversationJson(it.id) },
                onExportConversationTxt = { viewModel.exportConversationTxt(it.id) },
                onDeleteConversation = { conversationToDelete = it },
              )

              AppRoute.EMAIL -> EmailAssistantHubScreen(
                drafts = emailDrafts,
                draftSearchQuery = emailDraftSearchQuery,
                activityLog = emailActivity,
                gmailAccountState = gmailAccountState,
                gmailMessages = gmailMessages,
                gmailSearchQuery = gmailSearchQuery,
                gmailInboxLoading = gmailInboxLoading,
                gmailInboxError = gmailInboxError,
                selectedGmailThread = selectedGmailThread,
                isLoadingGmailThread = isLoadingGmailThread,
                composerDraft = emailComposerDraft,
                purposeInput = emailPurposeInput,
                mainMessageInput = emailMainMessageInput,
                sourceTextInput = emailSourceTextInput,
                conditionsInput = emailConditionsInput,
                selectedDocumentIds = emailSelectedDocumentIds,
                availableDocuments = documentLibraryItems,
                documentProcessingProgress = documentProcessingProgress,
                citedSourcesSummary = emailDocumentSourcesSummary,
                toolMode = emailToolMode,
                replyType = emailReplyType,
                improvementType = emailImprovementType,
                targetLanguage = emailTargetLanguage,
                summaryOutput = emailSummaryOutput,
                isGeneratingEmail = isGeneratingEmail,
                emailGenerationError = emailGenerationError,
                isSendingEmail = isSendingEmail,
                connectivity = connectivity,
                engineStatus = engineStatus,
                starterModelDownloadInfo = downloadStates[settings.defaultModelId],
                onInstallStarterModel = viewModel::installStarterModel,
                onPauseStarterModelInstall = { viewModel.pauseDownload(settings.defaultModelId) },
                onSelectToolMode = viewModel::setEmailToolMode,
                onSelectReplyType = viewModel::setEmailReplyType,
                onSelectImprovementType = viewModel::setEmailImprovementType,
                onSelectLanguage = viewModel::setEmailTargetLanguage,
                onPurposeChange = viewModel::updateEmailPurpose,
                onMainMessageChange = viewModel::updateEmailMainMessage,
                onSourceTextChange = viewModel::updateEmailSourceText,
                onConditionsChange = viewModel::updateEmailConditions,
                onPickSourceDocuments = {
                  emailSourceDocPickerLauncher.launch(DocumentValidation.SUPPORTED_PICKER_MIME_TYPES)
                },
                onToggleSourceDocument = viewModel::toggleEmailDocumentSelection,
                onClearSourceDocuments = viewModel::clearEmailSelectedDocuments,
                onCancelDocumentProcessing = viewModel::cancelDocumentProcessing,
                onUpdateComposer = viewModel::updateEmailComposer,
                onResetComposer = viewModel::resetEmailComposer,
                onGenerateEmail = viewModel::generateEmailWithLocalAi,
                onStopGeneration = viewModel::stopEmailGeneration,
                onSaveDraftLocal = { draft ->
                  viewModel.updateEmailComposer { draft }
                  viewModel.saveCurrentEmailDraft()
                },
                onSaveDraftToGmail = viewModel::saveDraftToGmail,
                onSendEmailWithApproval = viewModel::sendEmailWithApproval,
                onPickAttachments = {
                  emailAttachmentPickerLauncher.launch(EmailAttachmentValidator.SUPPORTED_PICKER_MIMES)
                },
                onRemoveAttachment = viewModel::removeEmailAttachment,
                onDraftSearchChange = viewModel::updateEmailDraftSearch,
                onLoadDraft = viewModel::loadDraftIntoComposer,
                onRenameDraft = viewModel::renameEmailDraft,
                onDeleteDraft = viewModel::deleteEmailDraft,
                onClearActivity = viewModel::clearEmailActivity,
                onConnectGmail = viewModel::connectGmail,
                onDisconnectGmail = viewModel::disconnectGmail,
                onGmailSearchChange = viewModel::updateGmailSearchQuery,
                onRefreshGmail = viewModel::refreshGmailInbox,
                onOpenGmailThread = viewModel::openGmailThread,
                onDismissGmailThread = viewModel::dismissGmailThread,
                onReplyToThread = { thread -> viewModel.loadGmailThreadForReply(thread) },
                onSummarizeThread = viewModel::loadGmailThreadForSummary,
                onCopyText = { text ->
                  clipboard.setText(AnnotatedString(text))
                  viewModel.notifyMessage("Copied to clipboard")
                },
                onOpenModels = { viewModel.navigateTo(AppRoute.MODELS) },
              )

              AppRoute.MEMORY -> MemoryScreen(
                memoryEntries = memoryEntries,
                longTermMemoryEnabled = settings.longTermMemoryEnabled,
                onToggleGlobalMemory = viewModel::setLongTermMemoryEnabled,
                onSaveMemoryEntry = viewModel::saveMemoryEntry,
                onToggleEntryEnabled = viewModel::setMemoryEntryEnabled,
                onDeleteEntry = viewModel::deleteMemoryEntry,
              )

              AppRoute.MODELS -> ModelsScreen(
                models = viewModel.availableModels,
                selectedModelId = settings.defaultModelId,
                downloadStates = downloadStates,
                compatibilities = modelCompatibilities,
                deviceCapabilities = deviceCapabilities,
                modelsStorageBytes = modelsStorageBytes,
                engineStatus = engineStatus,
                connectivity = connectivity,
                onSelectDefaultModel = viewModel::setDefaultModel,
                onDownloadModel = viewModel::downloadModel,
                onPauseDownload = viewModel::pauseDownload,
                onDeleteModel = viewModel::deleteModel,
                onLoadModel = viewModel::loadModel,
                onUnloadModel = viewModel::unloadModel,
                onRefreshDeviceInfo = viewModel::refreshDeviceCapabilities,
              )

              AppRoute.SETTINGS -> SettingsScreen(
                settings = settings,
                storageStats = storageStats,
                engineStatus = engineStatus,
                connectivity = connectivity,
                onSetThemeMode = viewModel::setThemeMode,
                onSetLanguage = viewModel::setLanguage,
                onOpenModels = { viewModel.navigateTo(AppRoute.MODELS) },
                onOpenMemory = { viewModel.navigateTo(AppRoute.MEMORY) },
                onOpenStorage = { viewModel.navigateTo(AppRoute.STORAGE) },
                onOpenPrivacy = { viewModel.navigateTo(AppRoute.PRIVACY) },
                onSetLongTermMemoryEnabled = viewModel::setLongTermMemoryEnabled,
                onSetPreferOfflineMode = viewModel::setPreferOfflineMode,
                onSetOnlineQuickFactsEnabled = viewModel::setOnlineQuickFactsEnabled,
                onSetAutoCacheAssets = viewModel::setAutoCacheAssets,
                onSetSaveChatHistory = viewModel::setSaveChatHistory,
                onSetStripAttachmentMetadata = viewModel::setStripAttachmentMetadata,
                onSetSendWithEnter = viewModel::setSendWithEnter,
                onSetShowTimestamps = viewModel::setShowTimestamps,
                onSetTemperature = viewModel::setTemperature,
                onSetMaxOutputTokens = viewModel::setMaxOutputTokens,
                onSetContextLength = viewModel::setContextLength,
                onSetPreferGpuBackend = viewModel::setPreferGpuBackend,
                onClearAttachmentCache = viewModel::clearAttachmentCache,
                onExportJson = viewModel::exportBackupJson,
                onExportTxt = viewModel::exportAllTxt,
                onRestoreBackup = {
                  restoreBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                onClearAllHistory = viewModel::clearAllHistory,
                onSwitchModel = viewModel::switchActiveModel,
                downloadStates = downloadStates,
                deviceSpeedProfile = deviceSpeedProfile,
              )

              AppRoute.STORAGE -> StorageManagementScreen(
                breakdown = storageBreakdown,
                models = viewModel.availableModels,
                downloadStates = downloadStates,
                loadedModelId = engineStatus.loadedModelId,
                autoDeleteDays = settings.autoDeleteDays,
                onSetAutoDeleteDays = viewModel::setAutoDeleteDays,
                onRunCleanupNow = viewModel::runAutoCleanupNow,
                onRefresh = viewModel::refreshDeviceCapabilities,
                onDeleteModel = viewModel::deleteModel,
                onClearTemporaryCache = viewModel::clearTemporaryCache,
                onOpenModels = { viewModel.navigateTo(AppRoute.MODELS) },
                onOpenImages = { viewModel.navigateTo(AppRoute.IMAGES) },
                onOpenDocuments = { viewModel.navigateTo(AppRoute.DOCUMENTS) },
                onExportJson = viewModel::exportBackupJson,
                onExportTxt = viewModel::exportAllTxt,
                onRestoreBackup = {
                  restoreBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                onClearAllHistory = viewModel::clearAllHistory,
                onBack = { viewModel.navigateTo(AppRoute.SETTINGS) },
              )

              AppRoute.PRIVACY -> PrivacySecurityScreen(
                settings = settings,
                connectivity = connectivity,
                gmailAccountState = gmailAccountState,
                storageBreakdown = storageBreakdown,
                onSetPreferOfflineMode = viewModel::setPreferOfflineMode,
                onSetSaveChatHistory = viewModel::setSaveChatHistory,
                onSetLongTermMemoryEnabled = viewModel::setLongTermMemoryEnabled,
                onSetStripAttachmentMetadata = viewModel::setStripAttachmentMetadata,
                onDisconnectGmail = viewModel::disconnectGmail,
                onExportPersonalData = viewModel::exportBackupJson,
                onOpenStorage = { viewModel.navigateTo(AppRoute.STORAGE) },
                onDeleteAllModels = viewModel::deleteAllDownloadedModels,
                onClearAllHistory = viewModel::clearAllHistory,
                onBack = { viewModel.navigateTo(AppRoute.SETTINGS) },
                sessionOnlineBytes = sessionOnlineBytes,
              )
            }
          }
        }
      }
    }

    if (isExpanded) {
      PermanentNavigationDrawer(
        drawerContent = sidebarContent,
        content = mainContent,
      )
    } else {
      ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = sidebarContent,
        content = mainContent,
      )
    }
  }

  if (showAttachmentMenu) {
    AttachmentMenu(
      onDismiss = { showAttachmentMenu = false },
      onPickImage = { launchImagePicker(false) },
      onCaptureCamera = { launchCameraWithPermission(false) },
      onPickImageFromStorage = { launchImageStoragePicker(false) },
      onPickDocument = { launchDocumentPicker(false) },
    )
  }

  conversationToRename?.let { conv ->
    RenameConversationDialog(
      currentTitle = conv.title,
      onDismiss = { conversationToRename = null },
      onConfirm = { newTitle ->
        viewModel.renameConversation(conv.id, newTitle)
        conversationToRename = null
      },
    )
  }

  conversationToDelete?.let { conv ->
    ConfirmDeleteDialog(
      title = "Delete conversation?",
      message = "\"${conv.title}\" and all its saved messages will be removed from local storage.",
      onDismiss = { conversationToDelete = null },
      onConfirm = {
        viewModel.deleteConversation(conv.id)
        conversationToDelete = null
      },
    )
  }

  messageToEdit?.let { msg ->
    EditMessageDialog(
      initialContent = msg.content,
      onDismiss = { messageToEdit = null },
      onConfirm = { updated ->
        viewModel.editUserMessageAndResend(msg, updated)
        messageToEdit = null
      },
    )
  }

  messageToDelete?.let { msg ->
    ConfirmDeleteDialog(
      title = "Delete message?",
      message = "This single message will be removed from this local conversation.",
      onDismiss = { messageToDelete = null },
      onConfirm = {
        viewModel.deleteMessage(msg.id)
        messageToDelete = null
      },
    )
  }

  messageToMemorize?.let { msg ->
    MemoryEditorDialog(
      initialEntry = null,
      prefilledContent = msg.content.take(400),
      sourceConversationId = msg.conversationId,
      onDismiss = { messageToMemorize = null },
      onSave = { entry ->
        viewModel.saveMemoryEntry(entry)
        messageToMemorize = null
      },
    )
  }

  ocrTextToMemorize?.let { (ocrText, convId) ->
    MemoryEditorDialog(
      initialEntry = null,
      prefilledContent = ocrText.take(400),
      sourceConversationId = convId,
      onDismiss = { ocrTextToMemorize = null },
      onSave = { entry ->
        viewModel.saveMemoryEntry(entry)
        ocrTextToMemorize = null
      },
    )
  }

  imageDetailTarget?.let { item ->
    ImageDetailDialog(
      attachment = item.attachment,
      conversationTitle = item.conversationTitle.takeIf { it.isNotBlank() },
      isRunningOcr = isRunningOcrForId == item.attachment.id,
      onRunOcr = { viewModel.runOfflineOcr(item.attachment) },
      onCopyOcr = { text ->
        clipboard.setText(AnnotatedString(text))
        viewModel.notifyMessage("Extracted OCR text copied")
      },
      onSaveOcrToMemory = { text ->
        ocrTextToMemorize = text to item.conversationId.takeIf { it.isNotBlank() }
      },
      onAskAiAboutImage = { viewModel.askAiAboutImage(item.attachment) },
      onOpenConversation = item.conversationId.takeIf { it.isNotBlank() }?.let { cid ->
        { viewModel.openConversation(cid) }
      },
      onDeleteImage = item.conversationId.takeIf { it.isNotBlank() }?.let {
        { viewModel.deleteImageAttachment(item.attachment.id) }
      },
      onDismiss = viewModel::dismissImageDetail,
    )
  }

  documentDetailTarget?.let { item ->
    DocumentDetailDialog(
      document = item.document,
      conversationTitle = item.conversationTitle.takeIf { it.isNotBlank() },
      previewChunks = documentPreviewChunks,
      hasMoreChunks = documentPreviewHasMore,
      searchQuery = documentInnerSearchQuery,
      searchResults = documentInnerSearchResults,
      isRunningPdfOcr = isRunningPdfOcr,
      ocrProgressStage = pdfOcrStage,
      onLoadMoreChunks = viewModel::loadMoreDocumentPreviewChunks,
      onSearchQueryChange = viewModel::updateDocumentInnerSearch,
      onRunPdfOcr = { viewModel.runOcrOnDocumentPdf(item.document) },
      onRunAiAction = { action -> viewModel.askAiAboutDocument(item.document, action.promptTemplate) },
      onAskAi = { viewModel.askAiAboutDocument(item.document) },
      onExportText = { viewModel.exportDocumentText(item.document) },
      onShareSummary = {
        val shareBody = item.document.summaryText.ifBlank { item.document.previewText }
        sharePlainText(context, shareBody, item.document.fileName)
      },
      onOpenConversation = item.document.conversationId?.takeIf { it.isNotBlank() }?.let { cid ->
        {
          viewModel.dismissDocumentDetail()
          viewModel.openConversation(cid)
        }
      },
      onDelete = { viewModel.deleteDocumentRecord(item.document.id) },
      onDismiss = viewModel::dismissDocumentDetail,
    )
  }

  exportJsonPreview?.let { previewText ->
    val title = exportPreviewTitle ?: "Local export"
    ExportJsonDialog(
      title = title,
      jsonPreview = previewText,
      copyLabel = "Copy",
      onShare = {
        sharePlainText(context, previewText, title)
      },
      onCopy = {
        clipboard.setText(AnnotatedString(previewText))
        viewModel.dismissExportPreview()
        viewModel.notifyMessage("Copied export to clipboard")
      },
      onDismiss = viewModel::dismissExportPreview,
    )
  }
}

private fun sharePlainText(context: Context, text: String, subject: String) {
  val sendIntent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_SUBJECT, subject)
    putExtra(Intent.EXTRA_TEXT, text)
  }
  val chooser = Intent.createChooser(sendIntent, "Share via")
  context.startActivity(chooser)
}
