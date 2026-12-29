package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AIEngine
import com.example.data.ai.DeviceCapabilityChecker
import com.example.data.ai.DevicePerformanceTuner
import com.example.data.ai.DeviceSpeedProfile
import com.example.data.ai.LiteRtLmEngine
import com.example.data.ai.LocalEngineRegistry
import com.example.data.ai.LocalInferenceEvent
import com.example.data.ai.ModelDownloadManager
import com.example.data.ai.OnlineFactResult
import com.example.data.ai.OnlineKnowledgeFetcher
import com.example.data.chat.ChatPromptBuilder
import com.example.data.connectivity.ConnectivityMonitor
import com.example.data.connectivity.ConnectivityStatus
import com.example.data.reasoning.AnswerVerificationEngine
import com.example.data.reasoning.ContextResolver
import com.example.data.reasoning.QuestionUnderstandingEngine
import java.util.concurrent.atomic.AtomicBoolean
import com.example.data.email.EmailActivityItem
import com.example.data.email.EmailActivityType
import com.example.data.email.EmailAttachmentRef
import com.example.data.email.EmailAttachmentValidator
import com.example.data.email.EmailDraft
import com.example.data.email.EmailDraftStatus
import com.example.data.email.EmailImprovementType
import com.example.data.email.EmailMimeBuilder
import com.example.data.email.EmailPromptBuilder
import com.example.data.email.EmailReplyType
import com.example.data.email.EmailTokenStore
import com.example.data.email.EmailToolMode
import com.example.data.email.GmailAccountState
import com.example.data.email.GmailApiClient
import com.example.data.email.GmailApiException
import com.example.data.email.GmailAuthManager
import com.example.data.email.GmailAuthResult
import com.example.data.email.GmailMessageSummary
import com.example.data.email.GmailThreadDetail
import com.example.data.local.AppDatabase
import com.example.data.preferences.SettingsRepository
import com.example.data.storage.ChatStorageService
import com.example.data.storage.RoomChatStorageService
import com.example.data.storage.StorageInspector
import com.example.data.util.AttachmentUtils
import com.example.data.util.FormatUtils
import com.example.data.documents.DocumentProcessor
import com.example.data.documents.DocumentRetriever
import com.example.data.tools.AiToolCatalog
import com.example.data.tools.AiToolId
import com.example.data.tools.AiToolPromptBuilder
import com.example.data.tools.LocalMathEngine
import com.example.data.tools.MathEngineResult
import com.example.data.tools.SavedToolResult
import com.example.data.vision.ImageProcessor
import com.example.data.vision.OfflineOcrEngine
import com.example.domain.model.AiModelDescriptor
import com.example.domain.model.AppRoute
import com.example.domain.model.AppSettings
import com.example.domain.model.Attachment
import com.example.domain.model.AttachmentType
import com.example.domain.model.ChatMessage
import com.example.domain.model.CompatibilityLevel
import com.example.domain.model.Conversation
import com.example.domain.model.ConversationSortOrder
import com.example.domain.model.DeviceCapabilities
import com.example.domain.model.DocumentAiAction
import com.example.domain.model.DocumentChunk
import com.example.domain.model.DocumentLibraryItem
import com.example.domain.model.DocumentProcessingProgress
import com.example.domain.model.DocumentRecord
import com.example.domain.model.EngineConnectionState
import com.example.domain.model.EngineStatus
import com.example.domain.model.ImageLibraryItem
import com.example.domain.model.InferenceConfig
import com.example.domain.model.MemoryCategory
import com.example.domain.model.MemoryEntry
import com.example.domain.model.MessageRole
import com.example.domain.model.MessageStatus
import com.example.domain.model.ModelCompatibility
import com.example.domain.model.ModelDownloadInfo
import com.example.domain.model.ModelInstallStatus
import com.example.domain.model.SearchMessagePreview
import com.example.domain.model.StorageBreakdown
import com.example.domain.model.StorageStats
import com.example.domain.model.ThemeMode
import com.example.domain.model.WorkspaceTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class PersonalAiViewModel(
  application: Application,
) : AndroidViewModel(application) {

  private val db = AppDatabase.getInstance(application)
  private val storage: ChatStorageService = RoomChatStorageService(application, db.chatDao())
  private val settingsRepo = SettingsRepository(application)
  private val connectivityMonitor = ConnectivityMonitor(application)

  val availableModels: List<AiModelDescriptor> = LocalEngineRegistry.catalog
  private val aiEngine: AIEngine = LiteRtLmEngine(application, availableModels)
  private val downloadManager = ModelDownloadManager(application, availableModels)
  private val emailTokenStore = EmailTokenStore(application)
  private val gmailAuthManager = GmailAuthManager(application)
  private val gmailApiClient = GmailApiClient()

  private var generationJob: Job? = null
  private var emailGenerationJob: Job? = null
  private var toolGenerationJob: Job? = null
  private val isAppInForeground = AtomicBoolean(true)
  private val autoProvisionMutex = Mutex()
  private val autoDownloadAnnounced = AtomicBoolean(false)
  private val lowStorageWarningShown = AtomicBoolean(false)

  fun setAppInForeground(inForeground: Boolean) {
    val previous = isAppInForeground.getAndSet(inForeground)
    OnlineKnowledgeFetcher.setForegroundAllowed(inForeground)
    downloadManager.setForegroundAllowed(inForeground)
    if (!inForeground) {
      downloadManager.pauseAllForBackground()
    } else if (!previous) {
      viewModelScope.launch {
        val toResume = downloadManager.consumeBackgroundPausedModels()
        val net = connectivityMonitor.currentStatus()
        if (net.isOnline && toResume.isNotEmpty()) {
          val caps = withContext(Dispatchers.IO) {
            refreshCapabilitiesInternal()
            _deviceCapabilities.value
          }
          toResume.forEach { model ->
            downloadManager.startOrResumeDownload(
              model = model,
              availableStorageBytes = caps.availableStorageBytes,
            )
          }
        }
        maybeAutoDownloadStarterModel()
      }
    }
  }

  private val _currentRoute = MutableStateFlow(AppRoute.HOME)
  val currentRoute: StateFlow<AppRoute> = _currentRoute.asStateFlow()

  private val _activeConversationId = MutableStateFlow<String?>(null)
  val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

  private val _draftInput = MutableStateFlow("")
  val draftInput: StateFlow<String> = _draftInput.asStateFlow()

  private val _pendingAttachments = MutableStateFlow<List<Attachment>>(emptyList())
  val pendingAttachments: StateFlow<List<Attachment>> = _pendingAttachments.asStateFlow()

  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

  private val _selectedSearchWorkspace = MutableStateFlow<WorkspaceTag?>(null)
  val selectedSearchWorkspace: StateFlow<WorkspaceTag?> = _selectedSearchWorkspace.asStateFlow()

  private val _showArchivedInSearch = MutableStateFlow(false)
  val showArchivedInSearch: StateFlow<Boolean> = _showArchivedInSearch.asStateFlow()

  private val _sortOrder = MutableStateFlow(ConversationSortOrder.RECENT)
  val sortOrder: StateFlow<ConversationSortOrder> = _sortOrder.asStateFlow()

  private val _messagePageLimit = MutableStateFlow(50)

  private val _streamingMessage = MutableStateFlow<ChatMessage?>(null)

  private val _isGenerating = MutableStateFlow(false)
  val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

  private val _streamingSpeedTps = MutableStateFlow(0f)
  val streamingSpeedTps: StateFlow<Float> = _streamingSpeedTps.asStateFlow()

  private val _omittedHistoryCount = MutableStateFlow(0)
  val omittedHistoryCount: StateFlow<Int> = _omittedHistoryCount.asStateFlow()

  private val _exportPreviewTitle = MutableStateFlow<String?>(null)
  val exportPreviewTitle: StateFlow<String?> = _exportPreviewTitle.asStateFlow()

  private val _exportJsonPreview = MutableStateFlow<String?>(null)
  val exportJsonPreview: StateFlow<String?> = _exportJsonPreview.asStateFlow()

  private val _deviceCapabilities = MutableStateFlow(DeviceCapabilities())
  val deviceCapabilities: StateFlow<DeviceCapabilities> = _deviceCapabilities.asStateFlow()

  private val _deviceSpeedProfile = MutableStateFlow(DevicePerformanceTuner.inspect(application))
  val deviceSpeedProfile: StateFlow<DeviceSpeedProfile> = _deviceSpeedProfile.asStateFlow()

  val sessionOnlineBytes: StateFlow<Long> = OnlineKnowledgeFetcher.sessionBytesUsed

  private val _imageLibrarySearchQuery = MutableStateFlow("")
  val imageLibrarySearchQuery: StateFlow<String> = _imageLibrarySearchQuery.asStateFlow()

  private val _visionCacheBytes = MutableStateFlow(0L)
  val visionCacheBytes: StateFlow<Long> = _visionCacheBytes.asStateFlow()

  private val _isRunningOcrForId = MutableStateFlow<String?>(null)
  val isRunningOcrForId: StateFlow<String?> = _isRunningOcrForId.asStateFlow()

  private val _imageDetailTarget = MutableStateFlow<ImageLibraryItem?>(null)
  val imageDetailTarget: StateFlow<ImageLibraryItem?> = _imageDetailTarget.asStateFlow()

  private var documentProcessingJob: Job? = null
  private val _documentSearchQuery = MutableStateFlow("")
  val documentSearchQuery: StateFlow<String> = _documentSearchQuery.asStateFlow()

  private val _documentProcessingProgress = MutableStateFlow<DocumentProcessingProgress?>(null)
  val documentProcessingProgress: StateFlow<DocumentProcessingProgress?> = _documentProcessingProgress.asStateFlow()

  private val _documentStorageBytes = MutableStateFlow(0L)
  val documentStorageBytes: StateFlow<Long> = _documentStorageBytes.asStateFlow()

  private val _documentDetailTarget = MutableStateFlow<DocumentLibraryItem?>(null)
  val documentDetailTarget: StateFlow<DocumentLibraryItem?> = _documentDetailTarget.asStateFlow()

  private val _documentPreviewChunks = MutableStateFlow<List<DocumentChunk>>(emptyList())
  val documentPreviewChunks: StateFlow<List<DocumentChunk>> = _documentPreviewChunks.asStateFlow()

  private val _documentPreviewHasMore = MutableStateFlow(false)
  val documentPreviewHasMore: StateFlow<Boolean> = _documentPreviewHasMore.asStateFlow()

  private val _documentInnerSearchQuery = MutableStateFlow("")
  val documentInnerSearchQuery: StateFlow<String> = _documentInnerSearchQuery.asStateFlow()

  private val _documentInnerSearchResults = MutableStateFlow<List<DocumentChunk>>(emptyList())
  val documentInnerSearchResults: StateFlow<List<DocumentChunk>> = _documentInnerSearchResults.asStateFlow()

  private val _isRunningPdfOcr = MutableStateFlow(false)
  val isRunningPdfOcr: StateFlow<Boolean> = _isRunningPdfOcr.asStateFlow()

  private val _pdfOcrStage = MutableStateFlow<String?>(null)
  val pdfOcrStage: StateFlow<String?> = _pdfOcrStage.asStateFlow()

  private val _lastCitedSources = MutableStateFlow<String?>(null)
  val lastCitedSources: StateFlow<String?> = _lastCitedSources.asStateFlow()

  private val _emailDraftSearchQuery = MutableStateFlow("")
  val emailDraftSearchQuery: StateFlow<String> = _emailDraftSearchQuery.asStateFlow()

  private val _gmailAccountState = MutableStateFlow(restoreGmailAccountState())
  val gmailAccountState: StateFlow<GmailAccountState> = _gmailAccountState.asStateFlow()

  private val _pendingGmailResolution = MutableStateFlow<android.app.PendingIntent?>(null)
  val pendingGmailResolution: StateFlow<android.app.PendingIntent?> = _pendingGmailResolution.asStateFlow()

  private val _gmailMessages = MutableStateFlow<List<GmailMessageSummary>>(emptyList())
  val gmailMessages: StateFlow<List<GmailMessageSummary>> = _gmailMessages.asStateFlow()

  private val _gmailSearchQuery = MutableStateFlow("")
  val gmailSearchQuery: StateFlow<String> = _gmailSearchQuery.asStateFlow()

  private val _gmailInboxLoading = MutableStateFlow(false)
  val gmailInboxLoading: StateFlow<Boolean> = _gmailInboxLoading.asStateFlow()

  private val _gmailInboxError = MutableStateFlow<String?>(null)
  val gmailInboxError: StateFlow<String?> = _gmailInboxError.asStateFlow()

  private val _selectedGmailThread = MutableStateFlow<GmailThreadDetail?>(null)
  val selectedGmailThread: StateFlow<GmailThreadDetail?> = _selectedGmailThread.asStateFlow()

  private val _isLoadingGmailThread = MutableStateFlow(false)
  val isLoadingGmailThread: StateFlow<Boolean> = _isLoadingGmailThread.asStateFlow()

  private val _emailComposerDraft = MutableStateFlow(EmailDraft(title = "New Email Draft"))
  val emailComposerDraft: StateFlow<EmailDraft> = _emailComposerDraft.asStateFlow()

  private val _emailPurposeInput = MutableStateFlow("")
  val emailPurposeInput: StateFlow<String> = _emailPurposeInput.asStateFlow()

  private val _emailMainMessageInput = MutableStateFlow("")
  val emailMainMessageInput: StateFlow<String> = _emailMainMessageInput.asStateFlow()

  private val _emailSourceTextInput = MutableStateFlow("")
  val emailSourceTextInput: StateFlow<String> = _emailSourceTextInput.asStateFlow()

  private val _emailConditionsInput = MutableStateFlow("")
  val emailConditionsInput: StateFlow<String> = _emailConditionsInput.asStateFlow()

  private val _emailSelectedDocumentIds = MutableStateFlow<Set<String>>(emptySet())
  val emailSelectedDocumentIds: StateFlow<Set<String>> = _emailSelectedDocumentIds.asStateFlow()

  private val _emailDocumentSourcesSummary = MutableStateFlow<String?>(null)
  val emailDocumentSourcesSummary: StateFlow<String?> = _emailDocumentSourcesSummary.asStateFlow()

  private val _emailToolMode = MutableStateFlow(EmailToolMode.WRITE)
  val emailToolMode: StateFlow<EmailToolMode> = _emailToolMode.asStateFlow()

  private val _emailReplyType = MutableStateFlow(EmailReplyType.POSITIVE)
  val emailReplyType: StateFlow<EmailReplyType> = _emailReplyType.asStateFlow()

  private val _emailImprovementType = MutableStateFlow(EmailImprovementType.CLARITY)
  val emailImprovementType: StateFlow<EmailImprovementType> = _emailImprovementType.asStateFlow()

  private val _emailTargetLanguage = MutableStateFlow("English")
  val emailTargetLanguage: StateFlow<String> = _emailTargetLanguage.asStateFlow()

  private val _emailSummaryOutput = MutableStateFlow("")
  val emailSummaryOutput: StateFlow<String> = _emailSummaryOutput.asStateFlow()

  private val _isGeneratingEmail = MutableStateFlow(false)
  val isGeneratingEmail: StateFlow<Boolean> = _isGeneratingEmail.asStateFlow()

  private val _emailGenerationError = MutableStateFlow<String?>(null)
  val emailGenerationError: StateFlow<String?> = _emailGenerationError.asStateFlow()

  private val _isSendingEmail = MutableStateFlow(false)
  val isSendingEmail: StateFlow<Boolean> = _isSendingEmail.asStateFlow()

  // --- Part 7: AI Tools State ---
  private val _activeToolId = MutableStateFlow<AiToolId?>(null)
  val activeToolId: StateFlow<AiToolId?> = _activeToolId.asStateFlow()

  private val _toolInputText = MutableStateFlow("")
  val toolInputText: StateFlow<String> = _toolInputText.asStateFlow()

  private val _toolOutputText = MutableStateFlow("")
  val toolOutputText: StateFlow<String> = _toolOutputText.asStateFlow()

  private val _toolPrimaryOption = MutableStateFlow("")
  val toolPrimaryOption: StateFlow<String> = _toolPrimaryOption.asStateFlow()

  private val _toolSecondaryOption = MutableStateFlow("")
  val toolSecondaryOption: StateFlow<String> = _toolSecondaryOption.asStateFlow()

  private val _toolTertiaryOption = MutableStateFlow("")
  val toolTertiaryOption: StateFlow<String> = _toolTertiaryOption.asStateFlow()

  private val _toolLinkedDocumentId = MutableStateFlow<String?>(null)
  val toolLinkedDocumentId: StateFlow<String?> = _toolLinkedDocumentId.asStateFlow()

  private val _toolVerifiedMath = MutableStateFlow<MathEngineResult?>(null)
  val toolVerifiedMath: StateFlow<MathEngineResult?> = _toolVerifiedMath.asStateFlow()

  private val _isGeneratingTool = MutableStateFlow(false)
  val isGeneratingTool: StateFlow<Boolean> = _isGeneratingTool.asStateFlow()

  private val _toolGenerationError = MutableStateFlow<String?>(null)
  val toolGenerationError: StateFlow<String?> = _toolGenerationError.asStateFlow()

  private val _savedToolSearchQuery = MutableStateFlow("")
  val savedToolSearchQuery: StateFlow<String> = _savedToolSearchQuery.asStateFlow()

  private val _storageBreakdown = MutableStateFlow(StorageBreakdown())
  val storageBreakdown: StateFlow<StorageBreakdown> = _storageBreakdown.asStateFlow()

  private val _snackbarEvents = MutableSharedFlow<String>()
  val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

  val downloadStates: StateFlow<Map<String, ModelDownloadInfo>> = downloadManager.states
  val modelsStorageBytes: StateFlow<Long> = downloadManager.totalStorageBytes

  val settings: StateFlow<AppSettings> = settingsRepo.settings
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

  val connectivity: StateFlow<ConnectivityStatus> = connectivityMonitor.status
    .stateIn(
      viewModelScope,
      SharingStarted.WhileSubscribed(5000),
      connectivityMonitor.currentStatus(),
    )

  val engineStatus: StateFlow<EngineStatus> = combine(
    aiEngine.status,
    settings,
    downloadStates,
    connectivity,
  ) { raw, s, downloads, net ->
    val activeModel = LocalEngineRegistry.findById(s.defaultModelId)
    val info = downloads[activeModel.id]
    val isDownloaded = info?.state == ModelInstallStatus.DOWNLOADED
    val isLoaded = raw.loadedModelId != null

    val detail = when {
      raw.state == EngineConnectionState.LOADING || raw.state == EngineConnectionState.GENERATING ->
        raw.detailMessage
      isLoaded -> raw.detailMessage
      info?.state == ModelInstallStatus.DOWNLOADING ->
        "Downloading ${activeModel.name} (${(info.progressFraction * 100).toInt()}%)…"
      info?.state == ModelInstallStatus.VERIFYING ->
        "Verifying ${activeModel.name}…"
      isDownloaded -> "${activeModel.name} downloaded. Tap Load in AI Models to chat offline."
      !net.isOnline -> "Offline — connect once to auto-download ${activeModel.name}."
      else -> "${activeModel.name} ready to auto-download."
    }

    raw.copy(
      activeModelId = raw.loadedModelId ?: activeModel.id,
      activeModelName = if (raw.loadedModelId != null) {
        LocalEngineRegistry.findById(raw.loadedModelId).name
      } else {
        activeModel.name
      },
      isDownloaded = isDownloaded || isLoaded,
      detailMessage = detail,
    )
  }.stateIn(
    viewModelScope,
    SharingStarted.WhileSubscribed(5000),
    aiEngine.getModelStatus(),
  )

  val modelCompatibilities: StateFlow<Map<String, ModelCompatibility>> = combine(
    _deviceCapabilities,
    downloadStates,
  ) { caps, downloads ->
    availableModels.associate { model ->
      val downloaded = downloads[model.id]?.state == ModelInstallStatus.DOWNLOADED
      model.id to DeviceCapabilityChecker.evaluateModel(model, caps, downloaded, availableModels)
    }
  }.stateIn(
    viewModelScope,
    SharingStarted.WhileSubscribed(5000),
    availableModels.associate { model ->
      model.id to DeviceCapabilityChecker.evaluateModel(
        model,
        _deviceCapabilities.value,
        false,
        availableModels,
      )
    },
  )

  val conversations: StateFlow<List<Conversation>> = _sortOrder
    .flatMapLatest { storage.observeConversations(it) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val archivedConversations: StateFlow<List<Conversation>> = storage.observeArchivedConversations()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val searchResults: StateFlow<List<Conversation>> = combine(
    combine(_searchQuery, _showArchivedInSearch) { q, showArch -> q to showArch }
      .flatMapLatest { (q, showArch) ->
        if (q.isBlank() && showArch) {
          storage.observeArchivedConversations()
        } else if (q.isBlank()) {
          storage.observeConversations(_sortOrder.value)
        } else {
          storage.searchConversations(q, includeArchived = true)
        }
      },
    _selectedSearchWorkspace,
    _showArchivedInSearch,
    _sortOrder,
  ) { results, workspace, showArchOnly, order ->
    val filteredByArchive = if (showArchOnly) {
      results.filter { it.isArchived }
    } else {
      results.filterNot { it.isArchived }
    }
    val filteredByWorkspace = if (workspace == null) {
      filteredByArchive
    } else {
      filteredByArchive.filter { it.workspaceTag == workspace }
    }
    when (order) {
      ConversationSortOrder.RECENT -> filteredByWorkspace.sortedWith(
        compareByDescending<Conversation> { it.isPinned }.thenByDescending { it.updatedAt }
      )
      ConversationSortOrder.ALPHABETICAL -> filteredByWorkspace.sortedWith(
        compareByDescending<Conversation> { it.isPinned }.thenBy { it.title.lowercase() }
      )
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val searchMessageHits: StateFlow<List<SearchMessagePreview>> = _searchQuery
    .flatMapLatest { storage.searchMessagePreviews(it) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val searchHistory: StateFlow<List<String>> = storage.observeSearchHistory()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val memoryEntries: StateFlow<List<MemoryEntry>> = storage.observeMemoryEntries()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val activeConversation: StateFlow<Conversation?> = _activeConversationId
    .flatMapLatest { id ->
      if (id == null) flowOf(null) else storage.observeConversation(id)
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

  val activeMessageCount: StateFlow<Int> = _activeConversationId
    .flatMapLatest { id ->
      if (id == null) flowOf(0) else storage.observeMessageCount(id)
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

  private val dbActiveMessages = combine(
    _activeConversationId,
    _messagePageLimit,
  ) { id, limit -> id to limit }
    .flatMapLatest { (id, limit) ->
      if (id == null) flowOf(emptyList()) else storage.observeRecentMessages(id, limit)
    }

  val activeMessages: StateFlow<List<ChatMessage>> = combine(
    dbActiveMessages,
    _streamingMessage,
    _activeConversationId,
  ) { persisted, streaming, activeId ->
    if (streaming == null || activeId == null || streaming.conversationId != activeId) {
      persisted
    } else {
      val idx = persisted.indexOfFirst { it.id == streaming.id }
      if (idx >= 0) {
        persisted.toMutableList().apply { set(idx, streaming) }
      } else {
        persisted + streaming
      }
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val hasOlderMessages: StateFlow<Boolean> = combine(activeMessageCount, activeMessages) { total, loaded ->
    total > loaded.size
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

  val olderRemainingCount: StateFlow<Int> = combine(activeMessageCount, activeMessages) { total, loaded ->
    (total - loaded.size).coerceAtLeast(0)
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

  val imageAttachments: StateFlow<List<Attachment>> = storage.observeAttachments(AttachmentType.IMAGE)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val imageLibraryItems: StateFlow<List<ImageLibraryItem>> = _imageLibrarySearchQuery
    .flatMapLatest { storage.observeImageLibrary(it) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val documentAttachments: StateFlow<List<Attachment>> = storage.observeAttachments(AttachmentType.DOCUMENT)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val documentLibraryItems: StateFlow<List<DocumentLibraryItem>> = _documentSearchQuery
    .flatMapLatest { storage.observeDocuments(it) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val emailDrafts: StateFlow<List<EmailDraft>> = _emailDraftSearchQuery
    .flatMapLatest { storage.observeEmailDrafts(it) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val emailActivity: StateFlow<List<EmailActivityItem>> = storage.observeEmailActivity()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val savedToolResults: StateFlow<List<SavedToolResult>> = _savedToolSearchQuery
    .flatMapLatest { storage.observeToolResults(it) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val storageStats: StateFlow<StorageStats> = combine(
    storage.observeStorageStats(),
    modelsStorageBytes,
  ) { stats, modelBytes ->
    stats.copy(modelsStorageBytes = modelBytes)
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StorageStats())

  init {
    viewModelScope.launch {
      withContext(Dispatchers.IO) {
        runCatching { LiteRtLmEngine.ensureNativeLibraryPreloaded() }
        runCatching { storage.finalizeOrphanedPendingMessages() }
        runCatching { runAutoCleanupIfEnabled() }
        refreshCapabilitiesInternal()
      }
      runCatching {
        val initialSettings = settingsRepo.settings.first()
        if (initialSettings.saveChatHistory) {
          val savedConvId = settingsRepo.getActiveConversationId()
          if (savedConvId != null && _activeConversationId.value == null) {
            val savedConv = storage.getConversation(savedConvId)
            if (savedConv != null && !savedConv.isArchived) {
              _activeConversationId.value = savedConv.id
              _currentRoute.value = AppRoute.CHAT
            } else {
              settingsRepo.setActiveConversationId(null)
            }
          }
        } else {
          settingsRepo.setActiveConversationId(null)
        }
      }
      autoProvisionStarterModel()
    }
    viewModelScope.launch {
      connectivity.collect { net ->
        if (net.isOnline && isAppInForeground.get()) {
          maybeAutoDownloadStarterModel()
        }
      }
    }
  }

  private fun refreshCapabilitiesInternal() {
    val app = getApplication<Application>()
    _deviceCapabilities.value = DeviceCapabilityChecker.inspect(app)
    val s = settings.value
    val activeModel = LocalEngineRegistry.findById(s.defaultModelId)
    _deviceSpeedProfile.value = DevicePerformanceTuner.inspect(
      context = app,
      requestedContextLength = s.contextLength,
      modelMaxContextWindow = activeModel.contextWindowTokens,
      userPreferGpu = s.preferGpuBackend,
    )
    _visionCacheBytes.value = ImageProcessor.calculateVisionCacheBytes(app)
    _documentStorageBytes.value = DocumentProcessor.calculateStorageBytes(app)
    downloadManager.refreshLocalFiles()
  }

  fun refreshDeviceCapabilities() {
    viewModelScope.launch {
      withContext(Dispatchers.IO) {
        refreshCapabilitiesInternal()
      }
      refreshStorageBreakdown()
    }
  }

  fun refreshStorageBreakdown() {
    viewModelScope.launch {
      val context = getApplication<Application>()
      val stats = storageStats.value
      val downloadedCount = downloadStates.value.values.count { it.state == ModelInstallStatus.DOWNLOADED }
      val imgCount = imageAttachments.value.size
      val docCount = documentLibraryItems.value.size
      val toolCount = savedToolResults.value.size
      val draftCount = emailDrafts.value.size
      val breakdown = withContext(Dispatchers.IO) {
        StorageInspector.inspect(
          context = context,
          downloadedModelCount = downloadedCount,
          conversationCount = stats.conversationCount,
          messageCount = stats.messageCount,
          memoryCount = stats.memoryCount,
          imageCount = imgCount,
          documentCount = docCount,
          savedToolResultCount = toolCount,
          emailDraftCount = draftCount,
        )
      }
      _storageBreakdown.value = breakdown
    }
  }

  fun navigateTo(route: AppRoute) {
    _currentRoute.value = route
    if (route == AppRoute.MODELS ||
      route == AppRoute.IMAGES ||
      route == AppRoute.DOCUMENTS ||
      route == AppRoute.STORAGE ||
      route == AppRoute.PRIVACY ||
      route == AppRoute.SETTINGS
    ) {
      refreshDeviceCapabilities()
    }
  }

  fun startNewChat() {
    stopGeneration()
    aiEngine.resetConversationSession()
    _activeConversationId.value = null
    _streamingMessage.value = null
    viewModelScope.launch { settingsRepo.setActiveConversationId(null) }
    _draftInput.value = ""
    _pendingAttachments.value = emptyList()
    _omittedHistoryCount.value = 0
    _lastCitedSources.value = null
    _currentRoute.value = AppRoute.HOME
  }

  fun openConversation(conversationId: String) {
    stopGeneration()
    aiEngine.resetConversationSession()
    _activeConversationId.value = conversationId
    _streamingMessage.value = null
    viewModelScope.launch {
      if (settings.value.saveChatHistory) {
        settingsRepo.setActiveConversationId(conversationId)
      }
    }
    _messagePageLimit.value = 50
    _omittedHistoryCount.value = 0
    _lastCitedSources.value = null
    _currentRoute.value = AppRoute.CHAT
  }

  fun loadOlderMessages() {
    _messagePageLimit.value = _messagePageLimit.value + 50
  }

  fun updateDraft(text: String) {
    _draftInput.value = text
  }

  fun updateSearchQuery(query: String) {
    _searchQuery.value = query
  }

  fun submitSearchQuery(query: String) {
    _searchQuery.value = query
    viewModelScope.launch { storage.recordSearchQuery(query) }
  }

  fun clearSearchHistory() {
    viewModelScope.launch {
      storage.clearSearchHistory()
      _snackbarEvents.emit("Search history cleared")
    }
  }

  fun selectSearchWorkspace(tag: WorkspaceTag?) {
    _selectedSearchWorkspace.value = tag
  }

  fun setShowArchivedInSearch(showArchived: Boolean) {
    _showArchivedInSearch.value = showArchived
  }

  fun toggleSortOrder() {
    _sortOrder.value = if (_sortOrder.value == ConversationSortOrder.RECENT) {
      ConversationSortOrder.ALPHABETICAL
    } else {
      ConversationSortOrder.RECENT
    }
  }

  fun applyPromptSuggestion(prompt: String) {
    _draftInput.value = prompt
  }

  fun updateImageLibrarySearch(query: String) {
    _imageLibrarySearchQuery.value = query
  }

  fun openImageDetail(item: ImageLibraryItem) {
    _imageDetailTarget.value = item
  }

  fun openImageDetail(attachment: Attachment, conversationId: String? = null, conversationTitle: String = "") {
    _imageDetailTarget.value = ImageLibraryItem(
      attachment = attachment,
      conversationId = conversationId ?: _activeConversationId.value.orEmpty(),
      conversationTitle = conversationTitle.ifBlank { activeConversation.value?.title.orEmpty() },
    )
  }

  fun dismissImageDetail() {
    _imageDetailTarget.value = null
  }

  fun attachUri(uri: Uri, type: AttachmentType) {
    viewModelScope.launch {
      val stripHint = settings.value.stripAttachmentMetadata
      if (type == AttachmentType.IMAGE) {
        ImageProcessor.processAndImportImage(
          context = getApplication(),
          sourceUri = uri,
          stripMetadataHint = stripHint,
        ).onSuccess { processed ->
          _pendingAttachments.value = _pendingAttachments.value + processed.attachment
          _visionCacheBytes.value = ImageProcessor.calculateVisionCacheBytes(getApplication())
          _snackbarEvents.emit("Attached ${processed.attachment.name} (${processed.attachment.width}×${processed.attachment.height})")
        }.onFailure { err ->
          _snackbarEvents.emit(err.message ?: "Unable to process image.")
        }
      } else {
        attachMultipleDocuments(listOf(uri))
      }
    }
  }

  fun attachMultipleDocuments(uris: List<Uri>) {
    if (uris.isEmpty()) return
    documentProcessingJob?.cancel()
    documentProcessingJob = viewModelScope.launch {
      val stripHint = settings.value.stripAttachmentMetadata
      var successCount = 0
      var warningMessage: String? = null
      try {
        uris.forEachIndexed { index, uri ->
          val label = "Document ${index + 1} of ${uris.size}"
          _documentProcessingProgress.value = DocumentProcessingProgress(
            fileName = label,
            stage = "Preparing file…",
            fraction = 0f,
            isIndeterminate = true,
          )
          DocumentProcessor.importAndProcess(
            context = getApplication(),
            sourceUri = uri,
            stripMetadataHint = stripHint,
            onProgress = { stage, fraction ->
              _documentProcessingProgress.value = DocumentProcessingProgress(
                fileName = label,
                stage = stage,
                fraction = fraction,
                isIndeterminate = false,
              )
            },
          ).onSuccess { bundle ->
            val existingMatch = findExistingDuplicate(bundle.document.uriString)
            if (existingMatch != null) {
              val reusedAttachment = com.example.domain.model.Attachment(
                id = existingMatch.attachmentId.ifBlank { bundle.attachment.id },
                name = existingMatch.fileName,
                uriString = existingMatch.uriString,
                mimeType = existingMatch.mimeType,
                type = com.example.domain.model.AttachmentType.DOCUMENT,
                sizeBytes = existingMatch.sizeBytes,
              )
              if (_pendingAttachments.value.none { it.uriString == reusedAttachment.uriString }) {
                _pendingAttachments.value = _pendingAttachments.value + reusedAttachment
              }
              successCount++
              warningMessage = "Already indexed: \"${existingMatch.fileName}\" (reused existing copy)."
            } else {
              storage.saveDocumentWithChunks(bundle.document, bundle.chunks)
              _pendingAttachments.value = _pendingAttachments.value + bundle.attachment
              successCount++
              if (bundle.document.errorMessage.isNotBlank()) {
                warningMessage = "${bundle.document.fileName}: ${bundle.document.errorMessage}"
              }
            }
          }.onFailure { err ->
            if (err is kotlinx.coroutines.CancellationException) throw err
            warningMessage = err.message ?: "Unable to import document."
          }
        }
        _documentStorageBytes.value = DocumentProcessor.calculateStorageBytes(getApplication())
        when {
          successCount > 0 && warningMessage != null -> _snackbarEvents.emit("Added $successCount doc(s). $warningMessage")
          successCount > 0 -> _snackbarEvents.emit("Indexed $successCount document${if (successCount == 1) "" else "s"} offline.")
          warningMessage != null -> _snackbarEvents.emit(warningMessage)
        }
      } catch (_: kotlinx.coroutines.CancellationException) {
        _snackbarEvents.emit("Document processing cancelled.")
      } finally {
        _documentProcessingProgress.value = null
      }
    }
  }

  fun cancelDocumentProcessing() {
    documentProcessingJob?.cancel()
    documentProcessingJob = null
    _documentProcessingProgress.value = null
  }

  /**
   * Checks off the main thread whether an imported file matches an already-indexed document
   * by size + SHA-256 digest. If matched, deletes the redundant copy and returns the existing record.
   */
  private suspend fun findExistingDuplicate(newUriString: String): DocumentRecord? =
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
      val snapshot = documentLibraryItems.value
      if (snapshot.isEmpty()) return@withContext null
      val newFile = DocumentProcessor.resolveFile(newUriString) ?: return@withContext null
      val existingDocs = snapshot.mapNotNull { item ->
        val f = DocumentProcessor.resolveFile(item.document.uriString)
        if (f != null) item.document.id to f else null
      }
      val duplicateId = DocumentProcessor.findDuplicateByHash(newFile, existingDocs)
        ?: return@withContext null
      val match = snapshot.firstOrNull { it.document.id == duplicateId }?.document
        ?: return@withContext null
      runCatching { newFile.delete() }
      match
    }

  fun updateDocumentSearch(query: String) {
    _documentSearchQuery.value = query
  }

  fun openDocumentDetail(item: DocumentLibraryItem) {
    _documentDetailTarget.value = item
    _documentInnerSearchQuery.value = ""
    _documentInnerSearchResults.value = emptyList()
    _documentPreviewChunks.value = emptyList()
    _documentPreviewHasMore.value = false
    viewModelScope.launch {
      val page = storage.getDocumentChunksPage(item.document.id, limit = 15, offset = 0)
      _documentPreviewChunks.value = page
      _documentPreviewHasMore.value = item.document.chunkCount > page.size
    }
  }

  fun openDocumentDetailByAttachment(attachment: Attachment) {
    viewModelScope.launch {
      val existing = storage.getDocumentByAttachmentId(attachment.id)
      if (existing != null) {
        val convTitle = existing.conversationId?.let { storage.getConversation(it)?.title }.orEmpty()
        openDocumentDetail(DocumentLibraryItem(existing, convTitle))
      } else {
        _snackbarEvents.emit("No parsed document index found for ${attachment.name}.")
      }
    }
  }

  fun loadMoreDocumentPreviewChunks() {
    val doc = _documentDetailTarget.value?.document ?: return
    viewModelScope.launch {
      val current = _documentPreviewChunks.value
      val next = storage.getDocumentChunksPage(doc.id, limit = 15, offset = current.size)
      val merged = current + next
      _documentPreviewChunks.value = merged
      _documentPreviewHasMore.value = doc.chunkCount > merged.size
    }
  }

  fun updateDocumentInnerSearch(query: String) {
    _documentInnerSearchQuery.value = query
    val doc = _documentDetailTarget.value?.document ?: return
    viewModelScope.launch {
      _documentInnerSearchResults.value = storage.searchChunksInDocument(doc.id, query)
    }
  }

  fun dismissDocumentDetail() {
    _documentDetailTarget.value = null
    _documentInnerSearchQuery.value = ""
    _documentInnerSearchResults.value = emptyList()
  }

  fun runOcrOnDocumentPdf(document: DocumentRecord) {
    if (_isRunningPdfOcr.value) return
    _isRunningPdfOcr.value = true
    _pdfOcrStage.value = "Preparing PDF pages…"
    viewModelScope.launch {
      try {
        DocumentProcessor.runOcrOnPdf(document, context = getApplication()) { stage, _ ->
          _pdfOcrStage.value = stage
        }.onSuccess { (updated, chunks) ->
          storage.saveDocumentWithChunks(updated, chunks)
          val currentTitle = _documentDetailTarget.value?.conversationTitle.orEmpty()
          _documentDetailTarget.value = DocumentLibraryItem(updated, currentTitle)
          _documentPreviewChunks.value = chunks.take(15)
          _documentPreviewHasMore.value = chunks.size > 15
          _snackbarEvents.emit("Extracted ${updated.wordCount} words via offline OCR.")
        }.onFailure { err ->
          _snackbarEvents.emit("PDF OCR failed: ${err.message ?: "Unknown error"}")
        }
      } finally {
        _isRunningPdfOcr.value = false
        _pdfOcrStage.value = null
      }
    }
  }

  fun deleteDocumentRecord(documentId: String) {
    viewModelScope.launch {
      storage.deleteDocument(documentId)
      _documentStorageBytes.value = DocumentProcessor.calculateStorageBytes(getApplication())
      refreshStorageBreakdown()
      if (_documentDetailTarget.value?.document?.id == documentId) {
        dismissDocumentDetail()
      }
      _snackbarEvents.emit("Deleted document and local index.")
    }
  }

  fun askAiAboutDocument(document: DocumentRecord, prompt: String = "") {
    val attachment = Attachment(
      id = document.attachmentId,
      name = document.fileName,
      uriString = document.uriString,
      mimeType = document.mimeType,
      type = AttachmentType.DOCUMENT,
      sizeBytes = document.sizeBytes,
    )
    dismissDocumentDetail()
    startNewChat()
    _pendingAttachments.value = listOf(attachment)
    if (prompt.isNotBlank()) {
      sendMessage(
        overrideText = prompt,
        workspaceTag = WorkspaceTag.DOCUMENT,
        initialTitle = document.fileName.substringBeforeLast('.').take(42),
      )
    } else {
      _draftInput.value = "Summarize the key points in ${document.fileName} with page references."
      _currentRoute.value = AppRoute.HOME
    }
  }

  fun compareDocuments(docs: List<DocumentRecord>) {
    if (docs.size < 2) return
    val attachments = docs.map { d ->
      Attachment(
        id = d.attachmentId,
        name = d.fileName,
        uriString = d.uriString,
        mimeType = d.mimeType,
        type = AttachmentType.DOCUMENT,
        sizeBytes = d.sizeBytes,
      )
    }
    startNewChat()
    _pendingAttachments.value = attachments
    sendMessage(
      overrideText = DocumentAiAction.COMPARE.promptTemplate,
      workspaceTag = WorkspaceTag.DOCUMENT,
      initialTitle = "Compare: ${docs.take(2).joinToString(" vs ") { it.fileName.substringBeforeLast('.') }}".take(48),
    )
  }

  fun exportDocumentText(document: DocumentRecord) {
    viewModelScope.launch {
      val chunks = storage.getDocumentChunks(document.id)
      val text = buildString {
        append("# ${document.fileName}\n")
        if (document.title.isNotBlank()) append("Title: ${document.title}\n")
        if (document.author.isNotBlank()) append("Author: ${document.author}\n")
        append("Format: ${document.format.label} | Pages/Sections: ${document.pageCount} | Words: ${document.wordCount}\n")
        if (document.summaryText.isNotBlank()) {
          append("\n## Saved Summary\n${document.summaryText}\n")
        }
        append("\n## Extracted Content\n")
        chunks.forEach { ch ->
          append("\n[Page ${ch.pageNumber}${ch.sectionTitle.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}]\n")
          append(ch.content).append("\n")
        }
      }
      _exportPreviewTitle.value = "Export TXT · ${document.fileName}"
      _exportJsonPreview.value = text
    }
  }

  fun attachMultipleImages(uris: List<Uri>) {
    if (uris.isEmpty()) return
    viewModelScope.launch {
      val stripHint = settings.value.stripAttachmentMetadata
      var added = 0
      var lastError: String? = null
      uris.forEach { uri ->
        ImageProcessor.processAndImportImage(
          context = getApplication(),
          sourceUri = uri,
          stripMetadataHint = stripHint,
        ).onSuccess { processed ->
          _pendingAttachments.value = _pendingAttachments.value + processed.attachment
          added++
        }.onFailure { err ->
          lastError = err.message
        }
      }
      _visionCacheBytes.value = ImageProcessor.calculateVisionCacheBytes(getApplication())
      when {
        added > 0 && lastError != null -> _snackbarEvents.emit("Attached $added image(s); skipped 1: $lastError")
        added > 0 -> _snackbarEvents.emit("Attached $added image${if (added == 1) "" else "s"}")
        lastError != null -> _snackbarEvents.emit(lastError!!)
      }
    }
  }

  fun removePendingAttachment(attachmentId: String) {
    _pendingAttachments.value = _pendingAttachments.value.filterNot { it.id == attachmentId }
  }

  fun clearAllPendingAttachments() {
    _pendingAttachments.value = emptyList()
  }

  fun runOfflineOcr(attachment: Attachment) {
    if (_isRunningOcrForId.value != null) return
    val file = ImageProcessor.resolveFileFromUri(attachment.processedUri)
      ?: ImageProcessor.resolveFileFromUri(attachment.uriString)
    if (file == null) {
      notifyMessage("Image file could not be found on disk.")
      return
    }
    _isRunningOcrForId.value = attachment.id
    viewModelScope.launch {
      try {
        OfflineOcrEngine.extractTextFromFile(file).onSuccess { ocr ->
          storage.updateAttachmentOcr(attachment.id, ocr.text, ocr.detectedLanguage)
          val updated = attachment.copy(ocrText = ocr.text, ocrLanguage = ocr.detectedLanguage)
          _imageDetailTarget.value = _imageDetailTarget.value?.takeIf { it.attachment.id == attachment.id }?.copy(attachment = updated)
          _pendingAttachments.value = _pendingAttachments.value.map {
            if (it.id == attachment.id) updated else it
          }
          if (ocr.text.isBlank()) {
            _snackbarEvents.emit("No readable text detected in this image.")
          } else {
            _snackbarEvents.emit("Extracted ${ocr.lineCount} line(s) (${ocr.detectedLanguage}) offline.")
          }
        }.onFailure { err ->
          _snackbarEvents.emit("OCR failed: ${err.message ?: "Unable to recognize text."}")
        }
      } finally {
        _isRunningOcrForId.value = null
      }
    }
  }

  fun deleteImageAttachment(attachmentId: String) {
    viewModelScope.launch {
      storage.deleteAttachment(attachmentId)
      _visionCacheBytes.value = ImageProcessor.calculateVisionCacheBytes(getApplication())
      refreshStorageBreakdown()
      _snackbarEvents.emit("Deleted image from library")
    }
  }

  fun clearVisionTempCache() {
    viewModelScope.launch {
      ImageProcessor.clearVisionTempCache(getApplication())
      _visionCacheBytes.value = ImageProcessor.calculateVisionCacheBytes(getApplication())
      _snackbarEvents.emit("Cleared temporary vision & camera cache")
    }
  }

  fun askAiAboutImage(attachment: Attachment) {
    val alreadyAttached = _pendingAttachments.value.any { it.id == attachment.id }
    if (!alreadyAttached) {
      _pendingAttachments.value = _pendingAttachments.value + attachment
    }
    if (_draftInput.value.isBlank()) {
      _draftInput.value = "Describe what is shown in this image and explain any important details."
    }
    _currentRoute.value = if (_activeConversationId.value != null) AppRoute.CHAT else AppRoute.HOME
  }

  // --- Model Management Actions ---

  fun downloadModel(model: AiModelDescriptor) {
    if (!isAppInForeground.get()) return
    viewModelScope.launch {
      withContext(Dispatchers.IO) {
        refreshCapabilitiesInternal()
      }
      val net = connectivity.value
      if (!net.isOnline) {
        notifyMessage("Internet connection required to download ${model.name}.")
        return@launch
      }
      if (!isAppInForeground.get()) return@launch
      if (model.id == LocalEngineRegistry.DEFAULT_MODEL_ID) {
        settingsRepo.setStarterDownloadSuppressed(false)
      }
      val caps = _deviceCapabilities.value
      downloadManager.startOrResumeDownload(
        model = model,
        availableStorageBytes = caps.availableStorageBytes,
      ) { result ->
        result.onSuccess {
          viewModelScope.launch {
            withContext(Dispatchers.IO) { refreshCapabilitiesInternal() }
            if (isAppInForeground.get() && aiEngine.getModelStatus().loadedModelId == null) {
              loadModel(model)
            } else {
              _snackbarEvents.emit("${model.name} downloaded and verified.")
            }
          }
        }.onFailure { err ->
          viewModelScope.launch {
            _snackbarEvents.emit(err.message ?: "Download failed.")
          }
        }
      }
    }
  }

  fun starterModelDescriptor(): AiModelDescriptor =
    LocalEngineRegistry.findById(settings.value.defaultModelId)

  fun installStarterModel() {
    downloadModel(starterModelDescriptor())
  }

  private suspend fun autoProvisionStarterModel() {
    // 1. If a `.litertlm` file is pre-bundled inside `assets/models/`, install it offline first.
    val bundledInstalled = downloadManager.installBundledAssetsIfPresent()
    if (bundledInstalled.isNotEmpty()) {
      withContext(Dispatchers.IO) { refreshCapabilitiesInternal() }
      settingsRepo.setStarterModelSetupDone(true)
      settingsRepo.setStarterDownloadSuppressed(false)
      if (isAppInForeground.get()) {
        val loadResult = ensureLocalModelReady()
        loadResult.onFailure { err ->
          _snackbarEvents.emit(err.message ?: "Unable to load pre-installed model.")
        }
      }
      return
    }

    // 2. If any local model already exists on disk, auto-load it safely into memory if foreground & RAM allow.
    withContext(Dispatchers.IO) { downloadManager.refreshLocalFiles() }
    val hasLocalModel = availableModels.any { downloadManager.isModelDownloaded(it.id) }
    if (hasLocalModel) {
      settingsRepo.setStarterModelSetupDone(true)
      settingsRepo.setStarterDownloadSuppressed(false)
      if (isAppInForeground.get()) {
        ensureLocalModelReady()
      }
      return
    }

    // 3. On fresh install/reinstall with no local model yet, automatically download the default model.
    maybeAutoDownloadStarterModel()
  }

  private suspend fun maybeAutoDownloadStarterModel() {
    autoProvisionMutex.withLock {
      if (!isAppInForeground.get()) return
      if (settingsRepo.isStarterDownloadSuppressed()) return
      if (availableModels.any { downloadManager.isModelDownloaded(it.id) }) return

      val starter = LocalEngineRegistry.findById(LocalEngineRegistry.DEFAULT_MODEL_ID)
      val currentDownloadState = downloadStates.value[starter.id]?.state
      if (currentDownloadState == ModelInstallStatus.DOWNLOADING ||
        currentDownloadState == ModelInstallStatus.VERIFYING ||
        currentDownloadState == ModelInstallStatus.DOWNLOADED
      ) {
        return
      }

      val net = connectivityMonitor.currentStatus()
      if (!net.isOnline || !isAppInForeground.get()) return

      val caps = withContext(Dispatchers.IO) {
        refreshCapabilitiesInternal()
        _deviceCapabilities.value
      }
      val partLength = downloadStates.value[starter.id]?.downloadedBytes ?: 0L
      val remainingNeeded = (starter.expectedSizeBytes - partLength).coerceAtLeast(0L) + 256L * 1024L * 1024L
      if (caps.availableStorageBytes < remainingNeeded) {
        if (lowStorageWarningShown.compareAndSet(false, true)) {
          _snackbarEvents.emit(
            "Need ${FormatUtils.formatBytes(remainingNeeded)} free storage to auto-download ${starter.name}."
          )
        }
        return
      }

      if (autoDownloadAnnounced.compareAndSet(false, true)) {
        _snackbarEvents.emit("Auto-downloading default AI model (${starter.name})…")
      }

      downloadManager.startOrResumeDownload(
        model = starter,
        availableStorageBytes = caps.availableStorageBytes,
      ) { result ->
        result.onSuccess {
          viewModelScope.launch {
            settingsRepo.setStarterModelSetupDone(true)
            withContext(Dispatchers.IO) { refreshCapabilitiesInternal() }
            if (isAppInForeground.get() && aiEngine.getModelStatus().loadedModelId == null) {
              loadModel(starter)
            } else {
              _snackbarEvents.emit("${starter.name} ready! Tap Load in AI Models when ready to chat.")
            }
          }
        }.onFailure { err ->
          viewModelScope.launch {
            _snackbarEvents.emit(
              err.message ?: "Auto-download paused — open AI Models to resume ${starter.name}."
            )
          }
        }
      }
    }
  }

  fun pauseDownload(modelId: String) {
    downloadManager.pauseDownload(modelId)
    viewModelScope.launch {
      settingsRepo.setStarterModelSetupDone(true)
      if (modelId == LocalEngineRegistry.DEFAULT_MODEL_ID) {
        settingsRepo.setStarterDownloadSuppressed(true)
      }
    }
    notifyMessage("Download paused.")
  }

  fun deleteModel(model: AiModelDescriptor) {
    viewModelScope.launch {
      settingsRepo.setStarterModelSetupDone(true)
      if (model.id == LocalEngineRegistry.DEFAULT_MODEL_ID) {
        settingsRepo.setStarterDownloadSuppressed(true)
      }
      if (aiEngine.getModelStatus().loadedModelId == model.id) {
        aiEngine.unloadModel()
      }
      downloadManager.deleteModel(model.id)
      withContext(Dispatchers.IO) { refreshCapabilitiesInternal() }
      refreshStorageBreakdown()
      _snackbarEvents.emit("Deleted ${model.name} from device storage.")
    }
  }

  fun loadModel(model: AiModelDescriptor) {
    viewModelScope.launch {
      withContext(Dispatchers.IO) { refreshCapabilitiesInternal() }
      val localPath = downloadManager.getLocalModelPath(model.id)
      if (localPath == null) {
        _snackbarEvents.emit("Download ${model.name} before loading.")
        return@launch
      }
      val compat = modelCompatibilities.value[model.id]
      if (compat?.level == CompatibilityLevel.UNSUITABLE &&
        _deviceCapabilities.value.totalRamBytes / (1024L * 1024L * 1024L) < model.minRamGb
      ) {
        _snackbarEvents.emit(compat.reason)
        return@launch
      }

      settingsRepo.setDefaultModelId(model.id)
      val s = settings.value
      val config = InferenceConfig(
        temperature = s.temperature,
        maxOutputTokens = s.maxOutputTokens,
        contextLength = s.contextLength,
        preferGpu = s.preferGpuBackend,
      )
      val result = aiEngine.loadModel(model, localPath, config, requireVision = false)
      _snackbarEvents.emit(result.message)
    }
  }

  fun unloadModel() {
    viewModelScope.launch {
      aiEngine.unloadModel()
      _snackbarEvents.emit("Model unloaded from memory.")
    }
  }

  /**
   * Auto-loads the default downloaded model, or falls back to any downloaded compatible
   * model on disk (activating vision on-demand only when images are attached).
   */
  private suspend fun ensureLocalModelReady(
    minOutputTokens: Int = 256,
    preferVision: Boolean = false,
  ): Result<Unit> {
    val currentStatus = aiEngine.getModelStatus()
    if (currentStatus.loadedModelId != null && (!preferVision || currentStatus.loadedSupportsVision)) {
      return Result.success(Unit)
    }

    val s = settings.value
    val preferred = LocalEngineRegistry.findById(s.defaultModelId)
    val candidate: Pair<AiModelDescriptor, String>? = if (preferVision) {
      val preferredVision = if (preferred.supportsVision) {
        downloadManager.getLocalModelPath(preferred.id)?.let { preferred to it }
      } else {
        null
      }
      preferredVision ?: LocalEngineRegistry.catalog
        .filter { it.supportsVision }
        .firstNotNullOfOrNull { m -> downloadManager.getLocalModelPath(m.id)?.let { m to it } }
    } else {
      downloadManager.getLocalModelPath(preferred.id)?.let { preferred to it }
        ?: LocalEngineRegistry.catalog
          .firstNotNullOfOrNull { m -> downloadManager.getLocalModelPath(m.id)?.let { m to it } }
    }

    // No suitable downloaded file on disk; let the engine emit its actionable ModelNotReady event.
    if (candidate == null) return Result.success(Unit)

    val (model, localPath) = candidate
    val loadOutcome = aiEngine.loadModel(
      model = model,
      localFilePath = localPath,
      config = InferenceConfig(
        temperature = s.temperature,
        maxOutputTokens = s.maxOutputTokens.coerceAtLeast(minOutputTokens),
        contextLength = s.contextLength,
        preferGpu = s.preferGpuBackend,
      ),
      requireVision = preferVision,
    )
    return if (loadOutcome.success) {
      settingsRepo.setDefaultModelId(model.id)
      Result.success(Unit)
    } else {
      Result.failure(IllegalStateException("Unable to load ${model.name}: ${loadOutcome.message}"))
    }
  }

  fun deleteAllDownloadedModels() {
    viewModelScope.launch {
      settingsRepo.setStarterDownloadSuppressed(true)
      val loadedId = aiEngine.getModelStatus().loadedModelId
      if (loadedId != null) {
        aiEngine.unloadModel()
      }
      var deletedCount = 0
      availableModels.forEach { model ->
        val state = downloadStates.value[model.id]?.state
        if (state == ModelInstallStatus.DOWNLOADED || downloadManager.getLocalModelPath(model.id) != null) {
          downloadManager.deleteModel(model.id)
          deletedCount++
        }
      }
      withContext(Dispatchers.IO) { refreshCapabilitiesInternal() }
      refreshStorageBreakdown()
      _snackbarEvents.emit(
        if (deletedCount > 0) "Deleted $deletedCount downloaded model(s) from device storage."
        else "No downloaded AI models to delete."
      )
    }
  }

  fun onLowMemoryTrim() {
    val busyGenerating = _isGenerating.value || _isGeneratingEmail.value || _isGeneratingTool.value
    val status = aiEngine.getModelStatus()
    if (!busyGenerating && status.state != EngineConnectionState.LOADING && status.loadedModelId != null) {
      viewModelScope.launch {
        aiEngine.unloadModel()
        _snackbarEvents.emit("Unloaded local model to free system memory.")
      }
    }
  }

  // --- Chat & Local Inference ---

  fun sendMessage(
    overrideText: String? = null,
    workspaceTag: WorkspaceTag = WorkspaceTag.GENERAL,
    initialTitle: String? = null,
  ) {
    val content = (overrideText ?: _draftInput.value).trim()
    val attachments = _pendingAttachments.value
    if (content.isEmpty() && attachments.isEmpty()) return

    viewModelScope.launch {
      val existingId = _activeConversationId.value
      val targetConv = if (existingId == null) {
        val derivedWorkspace = when {
          workspaceTag != WorkspaceTag.GENERAL -> workspaceTag
          attachments.any { it.type == AttachmentType.IMAGE } -> WorkspaceTag.IMAGE
          attachments.any { it.type == AttachmentType.DOCUMENT } -> WorkspaceTag.DOCUMENT
          else -> WorkspaceTag.GENERAL
        }
        val title = initialTitle ?: FormatUtils.deriveConversationTitle(
          prompt = content,
          attachmentNames = attachments.map { it.name },
        )
        val created = storage.createConversation(title = title, workspaceTag = derivedWorkspace)
        _activeConversationId.value = created.id
        created
      } else {
        storage.getConversation(existingId) ?: storage.createConversation(
          title = initialTitle ?: FormatUtils.deriveConversationTitle(content, attachments.map { it.name }),
          workspaceTag = workspaceTag,
        ).also { _activeConversationId.value = it.id }
      }

      val userMessage = ChatMessage(
        conversationId = targetConv.id,
        role = MessageRole.USER,
        content = content,
        timestamp = System.currentTimeMillis(),
        status = MessageStatus.SENT,
        attachments = attachments,
      )

      storage.saveMessage(userMessage)
      if (settings.value.saveChatHistory) {
        settingsRepo.setActiveConversationId(targetConv.id)
      }
      // Link any uploaded document attachments to this conversation so follow-up Q&A stays grounded
      attachments.filter { it.type == AttachmentType.DOCUMENT }.forEach { att ->
        storage.getDocumentByAttachmentId(att.id)?.let { doc ->
          storage.assignDocumentToConversation(doc.id, targetConv.id)
        }
      }
      _draftInput.value = ""
      _pendingAttachments.value = emptyList()
      _currentRoute.value = AppRoute.CHAT

      runLocalInference(targetConv.id, content)
    }
  }

  fun regenerateAfter(message: ChatMessage) {
    viewModelScope.launch {
      if (message.role == MessageRole.ASSISTANT) {
        storage.deleteMessage(message.id)
      }
      val history = storage.getMessages(message.conversationId)
      val lastUser = history.lastOrNull { it.role == MessageRole.USER } ?: return@launch
      aiEngine.resetConversationSession()
      runLocalInference(message.conversationId, lastUser.content)
    }
  }

  fun editUserMessageAndResend(message: ChatMessage, updatedContent: String) {
    val cleaned = updatedContent.trim()
    if (cleaned.isEmpty()) return
    viewModelScope.launch {
      val edited = message.copy(
        content = cleaned,
        isEdited = true,
        status = MessageStatus.SENT,
      )
      storage.updateMessage(edited)
      storage.deleteMessagesAfter(message.conversationId, message.timestamp)
      aiEngine.resetConversationSession()
      runLocalInference(message.conversationId, cleaned)
    }
  }

  private fun runLocalInference(conversationId: String, prompt: String) {
    generationJob?.cancel()
    _isGenerating.value = true
    _streamingSpeedTps.value = 0f

    generationJob = viewModelScope.launch {
      val s = settings.value
      val history = storage.getMessages(conversationId)
      // Resolve real vision-ready image paths from the latest user message, or fall back
      // to the most recent images in the conversation so follow-up visual Q&A keeps context.
      val latestUserWithImages = history.lastOrNull {
        it.role == MessageRole.USER && it.attachments.any { att -> att.type == AttachmentType.IMAGE }
      }
      val imageFilePaths = latestUserWithImages?.attachments
        ?.filter { it.type == AttachmentType.IMAGE }
        ?.mapNotNull { att ->
          ImageProcessor.resolveFileFromUri(att.processedUri)?.absolutePath
            ?: ImageProcessor.resolveFileFromUri(att.uriString)?.absolutePath
        }
        .orEmpty()

      val hasImages = imageFilePaths.isNotEmpty()
      val hasAnyDocs = history.any { it.attachments.any { att -> att.type == AttachmentType.DOCUMENT } }

      // Extract & validate offline OCR text for attached images as supplemental grounding
      // (and primary text when a non-vision model is loaded).
      val ocrExtractedParts = mutableListOf<String>()
      val ocrWarnings = mutableListOf<String>()
      if (hasImages) {
        val imageAtts = latestUserWithImages?.attachments?.filter { it.type == AttachmentType.IMAGE }.orEmpty()
        for (att in imageAtts) {
          val cachedText = att.ocrText.trim()
          if (cachedText.isNotEmpty()) {
            val normText = OfflineOcrEngine.normalizeOcrMathText(cachedText)
            val qCheck = OfflineOcrEngine.assessOcrQuality(normText)
            if (!qCheck.isReliable) ocrWarnings.addAll(qCheck.issues)
            ocrExtractedParts.add(normText)
          } else {
            val file = ImageProcessor.resolveFileFromUri(att.uriString)
              ?: ImageProcessor.resolveFileFromUri(att.processedUri)
            if (file != null) {
              OfflineOcrEngine.extractTextFromFile(file).onSuccess { ocr ->
                if (ocr.text.isNotBlank()) {
                  storage.updateAttachmentOcr(att.id, ocr.text, ocr.detectedLanguage)
                  ocrExtractedParts.add(ocr.text)
                }
                if (!ocr.quality.isReliable) {
                  ocrWarnings.addAll(ocr.quality.issues)
                }
                if (ocr.requiresVisionModelForFullUnderstanding && !aiEngine.getModelStatus().loadedSupportsVision) {
                  ocrWarnings.add(
                    "This image looks like a diagram/chart or has very little readable text. Load Gemma 4 E2B Instruct or Gemma 4 E4B Instruct in AI Models for direct visual understanding."
                  )
                }
              }
            }
          }
        }
      }
      val ocrCombinedText = ocrExtractedParts.joinToString("\n\n").trim()
      val activeSupportsVision = aiEngine.getModelStatus().loadedSupportsVision
      val effectivePrompt = when {
        hasImages && ocrCombinedText.isNotBlank() && !activeSupportsVision ->
          buildString {
            if (prompt.isNotBlank()) append(prompt.trim()).append("\n\n")
            append("Text read from uploaded image:\n").append(ocrCombinedText)
          }
        hasImages && ocrCombinedText.isNotBlank() ->
          buildString {
            append(prompt.ifBlank { "Read and solve the question shown in the image." })
            append("\n\nOCR text (double-check against image):\n").append(ocrCombinedText)
          }
        else -> prompt
      }

      // If text-only model + image produced NO readable OCR text, warn honestly instead of guessing
      if (hasImages && ocrCombinedText.isBlank() && !activeSupportsVision && prompt.length < 40) {
        val msg = buildString {
          append("I could not reliably read text from the uploaded image using offline OCR")
          if (ocrWarnings.isNotEmpty()) {
            append(" (${ocrWarnings.distinct().joinToString("; ")})")
          }
          append(".\n\nTips: crop tightly around the question, keep the photo bright & straight, use printed English/math text, or type/paste the question directly.")
        }
        storage.saveMessage(
          ChatMessage(
            conversationId = conversationId,
            role = MessageRole.ASSISTANT,
            content = msg,
            status = MessageStatus.SENT,
          )
        )
        _isGenerating.value = false
        return@launch
      }

      // Offline-first gate: normal/timeless questions spend 0 bytes upfront and fall back online
      // only if the local brain cannot answer accurately; live weather/news/current facts look up
      // upfront in parallel with model/doc/memory prep. Never runs in background.
      val netNow = connectivityMonitor.currentStatus()
      val canUseOnlineFallback = !hasImages &&
        !hasAnyDocs &&
        s.onlineQuickFactsEnabled &&
        isAppInForeground.get() &&
        netNow.isOnline
      val promptForInstant = if (hasImages && ocrCombinedText.isNotBlank() && prompt.length < 30) {
        ocrCombinedText
      } else {
        effectivePrompt
      }
      val allowOnlineFallbackForTurn = canUseOnlineFallback &&
        ChatPromptBuilder.canUseOnlineFallback(promptForInstant, hasAttachments = false)

      // Unified Question Understanding + Deterministic Verified Solver / Clarification Pipeline
      val instantReply = ChatPromptBuilder.buildVerifiedInstantReply(
        prompt = promptForInstant,
        history = history,
        hasImages = hasImages && ocrCombinedText.isBlank(),
        hasAttachedDocs = hasAnyDocs,
        allowOnlineFallback = allowOnlineFallbackForTurn,
      )
      if (instantReply != null) {
        val finalInstant = if (hasImages && ocrWarnings.isNotEmpty()) {
          "> *OCR caution: ${ocrWarnings.distinct().joinToString(" ")} Please double-check the extracted numbers.*\n\n$instantReply"
        } else {
          instantReply
        }
        storage.saveMessage(
          ChatMessage(
            conversationId = conversationId,
            role = MessageRole.ASSISTANT,
            content = finalInstant,
            status = MessageStatus.SENT,
          )
        )
        _isGenerating.value = false
        return@launch
      }

      val requiresPreLookup = canUseOnlineFallback &&
        ChatPromptBuilder.requiresPreInferenceOnlineLookup(effectivePrompt, hasAttachments = false)

      val (onlineFact, readyResult, conversationDocs, enabledMemoryEntries) = coroutineScope {
        val factDeferred = async(Dispatchers.IO) {
          if (requiresPreLookup) {
            OnlineKnowledgeFetcher.fetchQuickFact(
              rawPrompt = effectivePrompt,
              isAppInForeground = isAppInForeground.get(),
              isOnline = connectivityMonitor.currentStatus().isOnline,
              preferHindi = ChatPromptBuilder.prefersDevanagariHindi(effectivePrompt),
            )
          } else {
            null
          }
        }
        val readyDeferred = async {
          ensureLocalModelReady(
            minOutputTokens = s.maxOutputTokens,
            preferVision = hasImages,
          )
        }
        val docsDeferred = async(Dispatchers.IO) {
          buildList {
            addAll(storage.getDocumentsForConversation(conversationId))
            val attIds = history.flatMap { it.attachments }
              .filter { it.type == AttachmentType.DOCUMENT }
              .map { it.id }
              .distinct()
            if (attIds.isNotEmpty()) {
              val byAtt = storage.getDocumentsByAttachmentIds(attIds)
              byAtt.forEach { d -> if (none { it.id == d.id }) add(d) }
            }
          }.filter { it.chunkCount > 0 }
        }
        val memoryDeferred = async(Dispatchers.IO) {
          if (s.longTermMemoryEnabled) storage.getEnabledMemoryEntries() else emptyList()
        }
        Tuple4(factDeferred.await(), readyDeferred.await(), docsDeferred.await(), memoryDeferred.await())
      }

      val postLoadSupportsVision = aiEngine.getModelStatus().loadedSupportsVision
      val resolvedPrompt = when {
        hasImages && ocrCombinedText.isNotBlank() && !postLoadSupportsVision ->
          buildString {
            if (prompt.isNotBlank()) append(prompt.trim()).append("\n\n")
            append("Text read from uploaded image:\n").append(ocrCombinedText)
          }
        hasImages && ocrCombinedText.isNotBlank() ->
          buildString {
            append(prompt.ifBlank { "Read and solve the question shown in the image." })
            append("\n\nOCR text (double-check against image):\n").append(ocrCombinedText)
          }
        else -> prompt
      }

      if (readyResult.isFailure || (!hasImages && aiEngine.getModelStatus().loadedModelId == null)) {
        val noModelFact = onlineFact ?: if (
          allowOnlineFallbackForTurn &&
          isAppInForeground.get() &&
          connectivityMonitor.currentStatus().isOnline &&
          ChatPromptBuilder.canUseOnlineFallback(resolvedPrompt, hasAttachments = false)
        ) {
          OnlineKnowledgeFetcher.fetchQuickFact(
            rawPrompt = resolvedPrompt,
            isAppInForeground = isAppInForeground.get(),
            isOnline = connectivityMonitor.currentStatus().isOnline,
            preferHindi = ChatPromptBuilder.prefersDevanagariHindi(resolvedPrompt),
          )
        } else {
          null
        }
        if (noModelFact != null) {
          storage.saveMessage(
            ChatMessage(
              conversationId = conversationId,
              role = MessageRole.ASSISTANT,
              content = formatOnlineFactAnswer(noModelFact, resolvedPrompt),
              status = MessageStatus.SENT,
            )
          )
          _isGenerating.value = false
          return@launch
        } else if (readyResult.isFailure) {
          storage.saveMessage(
            ChatMessage(
              conversationId = conversationId,
              role = MessageRole.ASSISTANT,
              content = "Unable to load local model",
              errorDetails = readyResult.exceptionOrNull()?.message,
              status = MessageStatus.ERROR,
            )
          )
          _isGenerating.value = false
          return@launch
        }
      }

      val onlineContextText = if (onlineFact != null) {
        "${onlineFact.title} (${onlineFact.sourceName}): ${onlineFact.snippet}"
      } else {
        ""
      }

      val loadedModelDesc = aiEngine.getModelStatus().loadedModelId
        ?.let { LocalEngineRegistry.findById(it) }
        ?: LocalEngineRegistry.findById(s.defaultModelId)
      val effectiveContextWindow = minOf(s.contextLength, loadedModelDesc.contextWindowTokens)

      val docRetrieval = if (conversationDocs.isNotEmpty()) {
        val docIds = conversationDocs.map { it.id }
        val chunkMap = storage.getChunksForDocuments(docIds)
        val docBudget = if (effectiveContextWindow <= 1536) {
          ((effectiveContextWindow - 420) * 0.45f).toInt().coerceIn(180, 420)
        } else {
          ((effectiveContextWindow - s.maxOutputTokens) * 0.50f).toInt().coerceIn(220, 1800)
        }
        DocumentRetriever.retrieve(
          query = prompt,
          documents = conversationDocs,
          chunksByDocumentId = chunkMap,
          maxContextTokens = docBudget,
        )
      } else {
        null
      }
      _lastCitedSources.value = docRetrieval?.citedSourcesSummary?.takeIf { it.isNotBlank() }

      val chatPlan = ChatPromptBuilder.buildPlan(
        prompt = resolvedPrompt,
        history = history,
        userTemperature = s.temperature,
        userMaxOutputTokens = s.maxOutputTokens,
        hasAttachedDocs = conversationDocs.isNotEmpty(),
        hasImages = hasImages,
        modelContextWindow = effectiveContextWindow,
        onlineContext = onlineContextText,
      )

      val pastChatRecallBlock = if (s.saveChatHistory && ContextResolver.isPastChatRecall(resolvedPrompt)) {
        withContext(Dispatchers.IO) {
          buildPastChatRecallContext(
            currentConversationId = conversationId,
            query = resolvedPrompt,
          )
        }
      } else {
        ""
      }

      val memoryBlock = buildString {
        if (s.longTermMemoryEnabled && !chatPlan.suppressMemory) {
          val enabled = enabledMemoryEntries
          val memoryQuery = listOf(resolvedPrompt, chatPlan.activeTopicHint)
            .filter { it.isNotBlank() }
            .joinToString(" ")
          val promptKeywords = OnlineKnowledgeFetcher.extractKeywords(memoryQuery).toSet()
          val relevantEntries = enabled.filter { entry ->
            if (entry.category == MemoryCategory.PREFERENCE) {
              true
            } else {
              val entryKeywords = OnlineKnowledgeFetcher.extractKeywords("${entry.title} ${entry.content}")
              promptKeywords.any { kw -> entryKeywords.any { ek -> ek == kw || (kw.length >= 4 && ek.startsWith(kw.take(4))) } }
            }
          }.take(4)
          if (relevantEntries.isNotEmpty()) {
            val rulesBuilder = StringBuilder("User rules/memory:\n")
            for (entry in relevantEntries) {
              val line = "- ${entry.title}: ${entry.content.take(90)}\n"
              if (rulesBuilder.length + line.length > 350) break
              rulesBuilder.append(line)
            }
            append(rulesBuilder)
          }
        }
        if (pastChatRecallBlock.isNotBlank()) {
          if (isNotEmpty()) append("\n\n")
          append(pastChatRecallBlock)
        }
        if (docRetrieval != null && docRetrieval.contextBlock.isNotBlank()) {
          if (isNotEmpty()) append("\n\n")
          append(docRetrieval.contextBlock)
        }
      }.trim()

      val inferenceConfig = InferenceConfig(
        temperature = chatPlan.temperature,
        maxOutputTokens = chatPlan.maxOutputTokens,
        contextLength = s.contextLength,
        topK = chatPlan.topK,
        topP = chatPlan.topP,
        preferGpu = s.preferGpuBackend,
        systemInstruction = chatPlan.systemInstruction,
        memoryContext = memoryBlock,
        forceFreshSession = chatPlan.isolateTurn,
      )
      val historyForEngine = if (chatPlan.isolateTurn) emptyList() else history

      val assistantId = UUID.randomUUID().toString()
      val baseTimestamp = System.currentTimeMillis()
      val buffer = StringBuilder()
      var lastUiEmitTime = 0L
      var lastPersistTime = 0L
      var persistedPlaceholder = false
      var latestBestContent = ""
      var pendingCodeContinuationSource: String? = null
      var finalizedMessage = false

      _streamingMessage.value = ChatMessage(
        id = assistantId,
        conversationId = conversationId,
        role = MessageRole.ASSISTANT,
        content = "",
        timestamp = baseTimestamp,
        status = MessageStatus.PENDING,
      )

      try {
        aiEngine.streamResponse(
          conversationId = conversationId,
          prompt = chatPlan.modelPrompt,
          history = historyForEngine,
          config = inferenceConfig,
          imageFilePaths = imageFilePaths,
        ).collect { event ->
          when (event) {
            is LocalInferenceEvent.Token -> {
              buffer.append(event.chunk)
              _streamingSpeedTps.value = event.tokensPerSecond
              _omittedHistoryCount.value = event.omittedHistoryCount
              val now = System.currentTimeMillis()
              if (now - lastUiEmitTime >= 75L || !persistedPlaceholder) {
                val currentText = buffer.toString()
                latestBestContent = currentText
                val snapshot = ChatMessage(
                  id = assistantId,
                  conversationId = conversationId,
                  role = MessageRole.ASSISTANT,
                  content = currentText,
                  timestamp = baseTimestamp,
                  status = MessageStatus.PENDING,
                )
                _streamingMessage.value = snapshot
                lastUiEmitTime = now
                if (!persistedPlaceholder || now - lastPersistTime >= 2500L) {
                  if (!persistedPlaceholder) {
                    storage.saveMessage(snapshot)
                    persistedPlaceholder = true
                  } else {
                    storage.updateMessage(snapshot)
                  }
                  lastPersistTime = now
                }
              }
            }
            is LocalInferenceEvent.Completed -> {
              _streamingSpeedTps.value = event.tokensPerSecond
              _omittedHistoryCount.value = event.omittedHistoryCount
              val rawFinal = event.fullText.ifBlank { buffer.toString() }
              latestBestContent = rawFinal
              if (chatPlan.taskKind == com.example.data.chat.ChatTaskKind.CODING &&
                AnswerVerificationEngine.needsCodeContinuation(rawFinal) &&
                rawFinal.length >= 40
              ) {
                pendingCodeContinuationSource = rawFinal
                val pendingMsg = ChatMessage(
                  id = assistantId,
                  conversationId = conversationId,
                  role = MessageRole.ASSISTANT,
                  content = rawFinal,
                  timestamp = baseTimestamp,
                  status = MessageStatus.PENDING,
                )
                _streamingMessage.value = pendingMsg
                storage.updateMessage(pendingMsg)
                persistedPlaceholder = true
              } else {
                val analysisForVerify = chatPlan.analysis ?: QuestionUnderstandingEngine.analyze(resolvedPrompt, history, hasImages, hasAnyDocs)
                val verification = AnswerVerificationEngine.verifyAndRefine(
                  analysis = analysisForVerify,
                  generatedText = rawFinal,
                  verifiedSolution = chatPlan.verifiedSolution,
                  usedOnlineContext = onlineContextText.isNotBlank(),
                  hasDocContext = conversationDocs.isNotEmpty(),
                  activeTopicHint = chatPlan.activeTopicHint,
                )

                var resolvedContent = verification.refinedAnswer
                // Smart minimal-data post-inference online fallback:
                // Only runs in foreground when internet is ON, offline model failed to know/verify,
                // and no upfront lookup was performed.
                if (!requiresPreLookup &&
                  allowOnlineFallbackForTurn &&
                  onlineFact == null &&
                  isAppInForeground.get() &&
                  connectivityMonitor.currentStatus().isOnline &&
                  ChatPromptBuilder.canUseOnlineFallback(resolvedPrompt, hasAttachments = false) &&
                  AnswerVerificationEngine.needsOnlineFallback(analysisForVerify, verification, rawFinal)
                ) {
                  val fallbackFact = OnlineKnowledgeFetcher.fetchQuickFact(
                    rawPrompt = resolvedPrompt,
                    isAppInForeground = isAppInForeground.get(),
                    isOnline = connectivityMonitor.currentStatus().isOnline,
                    preferHindi = ChatPromptBuilder.prefersDevanagariHindi(resolvedPrompt),
                  )
                  if (fallbackFact != null) {
                    resolvedContent = formatOnlineFactAnswer(fallbackFact, resolvedPrompt)
                  }
                }

                val finalContent = if (hasImages && ocrWarnings.isNotEmpty()) {
                  "> *OCR caution: ${ocrWarnings.distinct().joinToString(" ")} Please double-check the extracted numbers.*\n\n$resolvedContent"
                } else {
                  resolvedContent
                }
                _streamingMessage.value = null
                val finalMessage = ChatMessage(
                  id = assistantId,
                  conversationId = conversationId,
                  role = MessageRole.ASSISTANT,
                  content = finalContent,
                  timestamp = baseTimestamp,
                  status = MessageStatus.SENT,
                )
                if (persistedPlaceholder) {
                  storage.updateMessage(finalMessage)
                } else {
                  storage.saveMessage(finalMessage)
                }
                finalizedMessage = true
                if (conversationDocs.size == 1 &&
                  prompt.contains("summarize", ignoreCase = true) &&
                  finalContent.isNotBlank()
                ) {
                  storage.updateDocumentSummary(conversationDocs.first().id, finalContent.take(1600))
                }
              }
            }
            is LocalInferenceEvent.Stopped -> {
              val partial = event.partialText.ifBlank { buffer.toString() }
              if (partial.isNotBlank()) {
                val balanced = AnswerVerificationEngine.balanceOpenCodeFences(partial)
                latestBestContent = balanced
                _streamingMessage.value = null
                storage.updateMessage(
                  ChatMessage(
                    id = assistantId,
                    conversationId = conversationId,
                    role = MessageRole.ASSISTANT,
                    content = balanced,
                    timestamp = baseTimestamp,
                    status = MessageStatus.STOPPED,
                  )
                )
                finalizedMessage = true
              } else if (persistedPlaceholder) {
                _streamingMessage.value = null
                storage.deleteMessage(assistantId)
                finalizedMessage = true
              }
            }
            is LocalInferenceEvent.ModelNotReady -> {
              _streamingMessage.value = null
              storage.saveMessage(
                ChatMessage(
                  id = assistantId,
                  conversationId = conversationId,
                  role = MessageRole.ASSISTANT,
                  content = event.title,
                  errorDetails = event.detail,
                  timestamp = baseTimestamp,
                  status = MessageStatus.ENGINE_NOT_READY,
                )
              )
              finalizedMessage = true
            }
            is LocalInferenceEvent.Error -> {
              _streamingMessage.value = null
              storage.saveMessage(
                ChatMessage(
                  id = assistantId,
                  conversationId = conversationId,
                  role = MessageRole.ASSISTANT,
                  content = event.title,
                  errorDetails = event.detail,
                  timestamp = baseTimestamp,
                  status = MessageStatus.ERROR,
                )
              )
              finalizedMessage = true
            }
          }
        }

        // Up to 3 adaptive continuation passes for long or multi-file coding answers
        var workingCode = pendingCodeContinuationSource
        if (workingCode != null && !finalizedMessage) {
          var pass = 1
          while (
            pass <= 3 &&
            AnswerVerificationEngine.needsCodeContinuation(workingCode!!) &&
            workingCode.length >= 40
          ) {
            val currentSource = workingCode
            val tailSnippet = currentSource.takeLast(1200)
            val contPrompt =
              "Continue this exact code cleanly from where it stopped. " +
                "Output ONLY the remaining lines and closing markdown ``` fence. " +
                "Do NOT restart, summarize, or repeat earlier lines:\n\n$tailSnippet"
            val contConfig = inferenceConfig.copy(
              temperature = 0.2f,
              maxOutputTokens = if (effectiveContextWindow <= 1536) 560 else 1536,
              systemInstruction = "Continue the unfinished code directly from the last line. Complete all remaining functions/classes cleanly and close every brace and ``` fence. Do not restart.",
              memoryContext = "",
              forceFreshSession = true,
            )
            val contBuf = StringBuilder()
            var passCompletedText: String? = null
            var passStoppedText: String? = null
            var passLastUiTime = 0L

            aiEngine.streamResponse(
              conversationId = conversationId,
              prompt = contPrompt,
              history = emptyList(),
              config = contConfig,
            ).collect { ev ->
              when (ev) {
                is LocalInferenceEvent.Token -> {
                  contBuf.append(ev.chunk)
                  _streamingSpeedTps.value = ev.tokensPerSecond
                  val now = System.currentTimeMillis()
                  if (now - passLastUiTime >= 75L) {
                    val liveMerged = AnswerVerificationEngine.mergeCodeContinuation(currentSource, contBuf.toString())
                    latestBestContent = liveMerged
                    _streamingMessage.value = ChatMessage(
                      id = assistantId,
                      conversationId = conversationId,
                      role = MessageRole.ASSISTANT,
                      content = liveMerged,
                      timestamp = baseTimestamp,
                      status = MessageStatus.PENDING,
                    )
                    passLastUiTime = now
                  }
                }
                is LocalInferenceEvent.Completed -> {
                  passCompletedText = ev.fullText.ifBlank { contBuf.toString() }
                }
                is LocalInferenceEvent.Stopped -> {
                  passStoppedText = ev.partialText.ifBlank { contBuf.toString() }
                }
                else -> Unit
              }
            }

            if (passStoppedText != null) {
              val mergedStopped = AnswerVerificationEngine.balanceOpenCodeFences(
                AnswerVerificationEngine.mergeCodeContinuation(currentSource, passStoppedText!!)
              )
              latestBestContent = mergedStopped
              _streamingMessage.value = null
              storage.updateMessage(
                ChatMessage(
                  id = assistantId,
                  conversationId = conversationId,
                  role = MessageRole.ASSISTANT,
                  content = mergedStopped,
                  timestamp = baseTimestamp,
                  status = MessageStatus.STOPPED,
                )
              )
              finalizedMessage = true
              break
            }

            val contChunk = passCompletedText ?: contBuf.toString()
            if (contChunk.count { !it.isWhitespace() } < 12) break
            val merged = AnswerVerificationEngine.mergeCodeContinuation(currentSource, contChunk)
            if (merged.length <= currentSource.length + 8) break
            workingCode = merged
            latestBestContent = merged
            _streamingMessage.value = ChatMessage(
              id = assistantId,
              conversationId = conversationId,
              role = MessageRole.ASSISTANT,
              content = merged,
              timestamp = baseTimestamp,
              status = MessageStatus.PENDING,
            )
            storage.updateMessage(
              ChatMessage(
                id = assistantId,
                conversationId = conversationId,
                role = MessageRole.ASSISTANT,
                content = merged,
                timestamp = baseTimestamp,
                status = MessageStatus.PENDING,
              )
            )
            pass++
          }

          if (!finalizedMessage && workingCode != null) {
            val balanced = AnswerVerificationEngine.balanceOpenCodeFences(workingCode)
            val verification = AnswerVerificationEngine.verifyAndRefine(
              analysis = chatPlan.analysis ?: QuestionUnderstandingEngine.analyze(resolvedPrompt, history, hasImages, hasAnyDocs),
              generatedText = balanced,
              verifiedSolution = chatPlan.verifiedSolution,
              usedOnlineContext = onlineContextText.isNotBlank(),
              hasDocContext = conversationDocs.isNotEmpty(),
              activeTopicHint = chatPlan.activeTopicHint,
            )
            val finalContent = if (hasImages && ocrWarnings.isNotEmpty()) {
              "> *OCR caution: ${ocrWarnings.distinct().joinToString(" ")} Please double-check the extracted numbers.*\n\n${verification.refinedAnswer}"
            } else {
              verification.refinedAnswer
            }
            _streamingMessage.value = null
            storage.updateMessage(
              ChatMessage(
                id = assistantId,
                conversationId = conversationId,
                role = MessageRole.ASSISTANT,
                content = finalContent,
                timestamp = baseTimestamp,
                status = MessageStatus.SENT,
              )
            )
            finalizedMessage = true
          }
        }
      } catch (cancelEx: kotlinx.coroutines.CancellationException) {
        withContext(NonCancellable) {
          if (!finalizedMessage) {
            val partial = latestBestContent.ifBlank { buffer.toString() }
            if (partial.isNotBlank()) {
              val balanced = AnswerVerificationEngine.balanceOpenCodeFences(partial)
              storage.updateMessage(
                ChatMessage(
                  id = assistantId,
                  conversationId = conversationId,
                  role = MessageRole.ASSISTANT,
                  content = balanced,
                  timestamp = baseTimestamp,
                  status = MessageStatus.STOPPED,
                )
              )
            } else if (persistedPlaceholder) {
              storage.deleteMessage(assistantId)
            }
            finalizedMessage = true
          }
        }
        throw cancelEx
      } finally {
        withContext(NonCancellable) {
          _streamingMessage.value = null
          _isGenerating.value = false
        }
      }
    }
  }

  private suspend fun buildPastChatRecallContext(
    currentConversationId: String,
    query: String,
  ): String {
    val recallFiller = setOf(
      "purani", "purai", "pichli", "pichle", "pehle", "previous", "earlier", "old", "last",
      "chat", "history", "maine", "answer", "jawab", "diya", "bataya", "pucha", "tha",
      "usme", "uska", "uski", "se", "me", "mein", "bhi", "sikho", "sikhe", "do",
    )
    val topicKeywords = OnlineKnowledgeFetcher.extractKeywords(query)
      .filterNot { it in recallFiller }
      .take(2)

    val lines = mutableListOf<String>()
    if (topicKeywords.isNotEmpty()) {
      val seenMessageIds = mutableSetOf<String>()
      for (kw in topicKeywords) {
        val hits = runCatching { storage.searchMessagePreviews(kw).first() }.getOrDefault(emptyList())
        hits.filter { it.conversationId != currentConversationId && !it.isArchived && it.snippet.isNotBlank() }
          .take(3)
          .forEach { hit ->
            if (seenMessageIds.add(hit.messageId)) {
              val cleanSnippet = hit.snippet.replace(Regex("\\s+"), " ").trim().take(130)
              val role = if (hit.role == MessageRole.USER) "User" else "Seetal"
              lines.add("- [${hit.conversationTitle.take(28)} · $role]: $cleanSnippet")
            }
          }
        if (lines.size >= 3) break
      }
    }

    if (lines.isEmpty()) {
      val recentConvs = runCatching { storage.observeConversations(ConversationSortOrder.RECENT).first() }
        .getOrDefault(emptyList())
        .filter { it.id != currentConversationId && !it.isArchived && it.messageCount > 0 }
        .take(2)
      for (conv in recentConvs) {
        val msgs = runCatching { storage.getMessages(conv.id) }.getOrDefault(emptyList())
          .filter { (it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT) && it.content.isNotBlank() }
          .takeLast(2)
        msgs.forEach { m ->
          val cleanBody = m.content.replace(Regex("\\s+"), " ").trim().take(130)
          val role = if (m.role == MessageRole.USER) "User" else "Seetal"
          lines.add("- [${conv.title.take(28)} · $role]: $cleanBody")
        }
        if (lines.size >= 3) break
      }
    }

    if (lines.isEmpty()) return ""
    return ("Relevant context from earlier saved chats:\n" + lines.take(3).joinToString("\n")).take(420)
  }

  private fun formatOnlineFactAnswer(fact: OnlineFactResult, userPrompt: String): String {
    val label = if (ChatPromptBuilder.prefersDevanagariHindi(userPrompt)) {
      "ऑनलाइन सत्यापित (${fact.sourceName})"
    } else {
      "Verified online (${fact.sourceName})"
    }
    return "**${fact.title}**\n\n${fact.snippet}\n\n*$label*"
  }

  private data class Tuple4<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

  fun stopGeneration() {
    viewModelScope.launch {
      aiEngine.stopGeneration()
    }
    generationJob?.cancel()
    generationJob = null
    _isGenerating.value = false
  }

  fun renameConversation(conversationId: String, newTitle: String) {
    viewModelScope.launch {
      storage.renameConversation(conversationId, newTitle)
      _snackbarEvents.emit("Renamed conversation")
    }
  }

  fun togglePinConversation(conversation: Conversation) {
    viewModelScope.launch {
      val next = !conversation.isPinned
      storage.setConversationPinned(conversation.id, next)
      _snackbarEvents.emit(if (next) "Conversation pinned" else "Conversation unpinned")
    }
  }

  fun toggleArchiveConversation(conversation: Conversation) {
    viewModelScope.launch {
      val next = !conversation.isArchived
      storage.setConversationArchived(conversation.id, next)
      if (next && _activeConversationId.value == conversation.id) {
        _activeConversationId.value = null
        settingsRepo.setActiveConversationId(null)
        aiEngine.resetConversationSession()
        if (_currentRoute.value == AppRoute.CHAT) {
          _currentRoute.value = AppRoute.HOME
        }
      }
      _snackbarEvents.emit(if (next) "Conversation archived" else "Conversation restored")
    }
  }

  fun duplicateConversation(conversationId: String) {
    viewModelScope.launch {
      val copy = storage.duplicateConversation(conversationId)
      if (copy != null) {
        _snackbarEvents.emit("Created copy \"${copy.title}\"")
      }
    }
  }

  fun deleteMessage(messageId: String) {
    viewModelScope.launch {
      storage.deleteMessage(messageId)
      aiEngine.resetConversationSession()
      _snackbarEvents.emit("Message deleted")
    }
  }

  fun saveMemoryEntry(entry: MemoryEntry) {
    viewModelScope.launch {
      storage.saveMemoryEntry(entry)
      aiEngine.resetConversationSession()
      _snackbarEvents.emit("Saved to local memory")
    }
  }

  fun setMemoryEntryEnabled(id: String, enabled: Boolean) {
    viewModelScope.launch {
      storage.setMemoryEntryEnabled(id, enabled)
      aiEngine.resetConversationSession()
    }
  }

  fun deleteMemoryEntry(id: String) {
    viewModelScope.launch {
      storage.deleteMemoryEntry(id)
      aiEngine.resetConversationSession()
      _snackbarEvents.emit("Memory entry deleted")
    }
  }

  fun deleteConversation(conversationId: String) {
    viewModelScope.launch {
      storage.deleteConversation(conversationId)
      if (_activeConversationId.value == conversationId) {
        _activeConversationId.value = null
        settingsRepo.setActiveConversationId(null)
        aiEngine.resetConversationSession()
        if (_currentRoute.value == AppRoute.CHAT) {
          _currentRoute.value = AppRoute.HOME
        }
      }
      _snackbarEvents.emit("Conversation deleted")
    }
  }

  fun clearAllHistory() {
    viewModelScope.launch {
      storage.clearAllConversations()
      AttachmentUtils.clearAttachmentFiles(getApplication())
      ImageProcessor.clearAllThumbnailsAndVisionCache(getApplication())
      _activeConversationId.value = null
      _streamingMessage.value = null
      settingsRepo.setActiveConversationId(null)
      aiEngine.resetConversationSession()
      refreshDeviceCapabilities()
      _currentRoute.value = AppRoute.HOME
      _snackbarEvents.emit("Cleared all local conversations")
    }
  }

  fun clearTemporaryCache() {
    viewModelScope.launch {
      val freed = StorageInspector.clearTemporaryCachesOnly(getApplication())
      _visionCacheBytes.value = ImageProcessor.calculateVisionCacheBytes(getApplication())
      refreshStorageBreakdown()
      val freedText = FormatUtils.formatBytes(freed)
      _snackbarEvents.emit(
        if (freed > 0L) "Cleared $freedText of temporary cache. Saved data was kept."
        else "Temporary cache is already clean. Saved data was kept."
      )
    }
  }

  fun setAutoDeleteDays(days: Int) {
    viewModelScope.launch {
      val clamped = days.coerceIn(0, 365)
      settingsRepo.setAutoDeleteDays(clamped)
      if (clamped > 0) {
        val summary = storage.purgeExpiredData(clamped)
        refreshDeviceCapabilities()
        if (summary.totalDeletedItems > 0 || summary.reclaimedBytes > 0L) {
          _snackbarEvents.emit(
            "Auto-delete set to $clamped days · Freed ${FormatUtils.formatBytes(summary.reclaimedBytes)}"
          )
        } else {
          _snackbarEvents.emit("Auto-delete set to $clamped days for chats, photos & PDFs.")
        }
      } else {
        _snackbarEvents.emit("Auto-delete turned off. Chats, photos & PDFs will stay until deleted.")
      }
    }
  }

  fun runAutoCleanupNow() {
    viewModelScope.launch {
      val days = settings.value.autoDeleteDays
      val summary = if (days > 0) {
        storage.purgeExpiredData(days)
      } else {
        // Still clean expired temp cache and compact DB safely even if retention is off
        val freedTemp = StorageInspector.clearExpiredTempFiles(getApplication())
        StorageInspector.compactDatabase(getApplication())
        com.example.data.storage.AutoDeleteSummary(reclaimedBytes = freedTemp)
      }
      refreshDeviceCapabilities()
      val msg = if (summary.totalDeletedItems > 0 || summary.reclaimedBytes > 0L) {
        buildString {
          append("Cleaned ")
          append(FormatUtils.formatBytes(summary.reclaimedBytes))
          val parts = buildList {
            if (summary.deletedConversations > 0) add("${summary.deletedConversations} chat(s)")
            if (summary.deletedImages > 0) add("${summary.deletedImages} photo(s)")
            if (summary.deletedDocuments > 0) add("${summary.deletedDocuments} doc(s)")
            if (summary.deletedOrphanFiles > 0) add("${summary.deletedOrphanFiles} temp file(s)")
          }
          if (parts.isNotEmpty()) append(" (${parts.joinToString(", ")})")
        }
      } else {
        "Storage is already optimized."
      }
      _snackbarEvents.emit(msg)
    }
  }

  private suspend fun runAutoCleanupIfEnabled() {
    runCatching {
      val days = settingsRepo.settings.first().autoDeleteDays
      if (days > 0) {
        val summary = storage.purgeExpiredData(days)
        if (summary.totalDeletedItems > 0) {
          val activeId = _activeConversationId.value
          if (activeId != null && storage.getConversation(activeId) == null) {
            _activeConversationId.value = null
            settingsRepo.setActiveConversationId(null)
            aiEngine.resetConversationSession()
          }
          refreshStorageBreakdown()
        }
      }
    }
  }

  fun clearAttachmentCache() {
    viewModelScope.launch {
      AttachmentUtils.clearAttachmentFiles(getApplication())
      refreshDeviceCapabilities()
      _snackbarEvents.emit("Cleared cached attachment files")
    }
  }

  fun exportConversationJson(conversationId: String) {
    viewModelScope.launch {
      val conv = storage.getConversation(conversationId)
      _exportPreviewTitle.value = "Export JSON · ${conv?.title ?: "Chat"}"
      _exportJsonPreview.value = storage.exportConversationJson(conversationId)
    }
  }

  fun exportConversationTxt(conversationId: String) {
    viewModelScope.launch {
      val conv = storage.getConversation(conversationId)
      _exportPreviewTitle.value = "Export TXT · ${conv?.title ?: "Chat"}"
      _exportJsonPreview.value = storage.exportConversationTxt(conversationId)
    }
  }

  fun exportBackupJson() {
    viewModelScope.launch {
      _exportPreviewTitle.value = "Full Backup (JSON)"
      _exportJsonPreview.value = storage.exportConversationsJson()
    }
  }

  fun exportAllTxt() {
    viewModelScope.launch {
      _exportPreviewTitle.value = "All Conversations (TXT)"
      _exportJsonPreview.value = storage.exportConversationsTxt()
    }
  }

  fun restoreBackupFromJson(json: String) {
    viewModelScope.launch {
      storage.restoreBackupJson(json).onSuccess { summary ->
        aiEngine.resetConversationSession()
        _snackbarEvents.emit(
          "Restored ${summary.conversationsRestored} chat(s), ${summary.messagesRestored} msg(s), ${summary.memoriesRestored} memory item(s)."
        )
      }.onFailure { err ->
        _snackbarEvents.emit("Backup restore failed: ${err.message ?: "Invalid JSON"}")
      }
    }
  }

  fun dismissExportPreview() {
    _exportPreviewTitle.value = null
    _exportJsonPreview.value = null
  }

  fun notifyMessage(message: String) {
    viewModelScope.launch { _snackbarEvents.emit(message) }
  }

  // --- Settings Actions ---

  fun setThemeMode(mode: ThemeMode) {
    viewModelScope.launch { settingsRepo.setThemeMode(mode) }
  }

  fun setLanguage(language: String) {
    viewModelScope.launch { settingsRepo.setLanguage(language) }
  }

  fun setDefaultModel(modelId: String) {
    viewModelScope.launch {
      val model = LocalEngineRegistry.findById(modelId)
      settingsRepo.setDefaultModelId(model.id)
      val localPath = downloadManager.getLocalModelPath(model.id)
      if (localPath != null && aiEngine.getModelStatus().loadedModelId != model.id) {
        loadModel(model)
      } else {
        _snackbarEvents.emit("Selected ${model.name} as default model.")
      }
    }
  }

  fun switchActiveModel(model: AiModelDescriptor) {
    viewModelScope.launch {
      settingsRepo.setDefaultModelId(model.id)
      val localPath = downloadManager.getLocalModelPath(model.id)
      if (localPath != null) {
        loadModel(model)
      } else {
        _snackbarEvents.emit("Selected ${model.name} as default. Download it in AI Models to use offline.")
        _currentRoute.value = AppRoute.MODELS
        refreshDeviceCapabilities()
      }
    }
  }

  fun setPreferOfflineMode(enabled: Boolean) {
    viewModelScope.launch { settingsRepo.setPreferOfflineMode(enabled) }
  }

  fun setOnlineQuickFactsEnabled(enabled: Boolean) {
    viewModelScope.launch {
      settingsRepo.setOnlineQuickFactsEnabled(enabled)
      if (!enabled) {
        OnlineKnowledgeFetcher.clearCache()
      }
    }
  }

  fun setAutoCacheAssets(enabled: Boolean) {
    viewModelScope.launch { settingsRepo.setAutoCacheAssets(enabled) }
  }

  fun setSaveChatHistory(enabled: Boolean) {
    viewModelScope.launch {
      settingsRepo.setSaveChatHistory(enabled)
      if (!enabled) {
        settingsRepo.setActiveConversationId(null)
      } else {
        settingsRepo.setActiveConversationId(_activeConversationId.value)
      }
    }
  }

  fun setLongTermMemoryEnabled(enabled: Boolean) {
    viewModelScope.launch {
      settingsRepo.setLongTermMemoryEnabled(enabled)
      aiEngine.resetConversationSession()
    }
  }

  fun setStripAttachmentMetadata(enabled: Boolean) {
    viewModelScope.launch { settingsRepo.setStripAttachmentMetadata(enabled) }
  }

  fun setSendWithEnter(enabled: Boolean) {
    viewModelScope.launch { settingsRepo.setSendWithEnter(enabled) }
  }

  fun setShowTimestamps(enabled: Boolean) {
    viewModelScope.launch { settingsRepo.setShowTimestamps(enabled) }
  }

  fun setTemperature(value: Float) {
    viewModelScope.launch { settingsRepo.setTemperature(value) }
  }

  fun setMaxOutputTokens(tokens: Int) {
    viewModelScope.launch { settingsRepo.setMaxOutputTokens(tokens) }
  }

  fun setContextLength(tokens: Int) {
    viewModelScope.launch {
      settingsRepo.setContextLength(tokens)
      withContext(Dispatchers.IO) { refreshCapabilitiesInternal() }
    }
  }

  fun setPreferGpuBackend(enabled: Boolean) {
    viewModelScope.launch {
      settingsRepo.setPreferGpuBackend(enabled)
      withContext(Dispatchers.IO) { refreshCapabilitiesInternal() }
    }
  }

  private fun restoreGmailAccountState(): GmailAccountState {
    val hasToken = emailTokenStore.hasSession()
    val email = emailTokenStore.readEmail()
    val scopes = emailTokenStore.readScopes()
    val expired = emailTokenStore.isExpired()
    return when {
      hasToken && !expired -> GmailAccountState(
        isConnected = true,
        emailAddress = email,
        tokenExpired = false,
        statusMessage = if (email.isNotBlank()) "Connected as $email" else "Gmail connected",
        grantedScopes = scopes,
      )
      hasToken && expired -> GmailAccountState(
        isConnected = false,
        emailAddress = email,
        tokenExpired = true,
        statusMessage = "Gmail session expired — reconnect to access inbox or send.",
        grantedScopes = scopes,
      )
      else -> GmailAccountState()
    }
  }

  fun setEmailToolMode(mode: EmailToolMode) {
    _emailToolMode.value = mode
    _emailGenerationError.value = null
    _emailComposerDraft.value = _emailComposerDraft.value.copy(mode = mode)
  }

  fun setEmailReplyType(replyType: EmailReplyType) {
    _emailReplyType.value = replyType
    _emailComposerDraft.value = _emailComposerDraft.value.copy(replyType = replyType)
  }

  fun setEmailImprovementType(type: EmailImprovementType) {
    _emailImprovementType.value = type
  }

  fun setEmailTargetLanguage(language: String) {
    _emailTargetLanguage.value = language
    _emailComposerDraft.value = _emailComposerDraft.value.copy(language = language)
  }

  fun updateEmailPurpose(text: String) { _emailPurposeInput.value = text }
  fun updateEmailMainMessage(text: String) { _emailMainMessageInput.value = text }
  fun updateEmailSourceText(text: String) { _emailSourceTextInput.value = text }
  fun updateEmailConditions(text: String) { _emailConditionsInput.value = text }
  fun updateEmailDraftSearch(query: String) { _emailDraftSearchQuery.value = query }
  fun updateGmailSearchQuery(query: String) { _gmailSearchQuery.value = query }

  fun toggleEmailDocumentSelection(documentId: String) {
    val current = _emailSelectedDocumentIds.value
    _emailSelectedDocumentIds.value = if (documentId in current) current - documentId else current + documentId
    _emailDocumentSourcesSummary.value = null
  }

  fun clearEmailSelectedDocuments() {
    _emailSelectedDocumentIds.value = emptySet()
    _emailDocumentSourcesSummary.value = null
  }

  fun attachDocumentsForEmailAi(uris: List<Uri>) {
    if (uris.isEmpty()) return
    documentProcessingJob?.cancel()
    documentProcessingJob = viewModelScope.launch {
      val stripHint = settings.value.stripAttachmentMetadata
      var successCount = 0
      val addedIds = mutableSetOf<String>()
      var warningMessage: String? = null
      try {
        uris.forEachIndexed { index, uri ->
          val label = "Document ${index + 1} of ${uris.size}"
          _documentProcessingProgress.value = DocumentProcessingProgress(
            fileName = label,
            stage = "Reading for email…",
            fraction = 0f,
            isIndeterminate = true,
          )
          DocumentProcessor.importAndProcess(
            context = getApplication(),
            sourceUri = uri,
            stripMetadataHint = stripHint,
            onProgress = { stage, fraction ->
              _documentProcessingProgress.value = DocumentProcessingProgress(
                fileName = label,
                stage = stage,
                fraction = fraction,
                isIndeterminate = false,
              )
            },
          ).onSuccess { bundle ->
            val existingMatch = findExistingDuplicate(bundle.document.uriString)
            if (existingMatch != null) {
              addedIds.add(existingMatch.id)
              successCount++
              warningMessage = "Already in library: \"${existingMatch.fileName}\" (reused existing copy)."
            } else {
              storage.saveDocumentWithChunks(bundle.document, bundle.chunks)
              addedIds.add(bundle.document.id)
              successCount++
              if (bundle.document.errorMessage.isNotBlank()) {
                warningMessage = "${bundle.document.fileName}: ${bundle.document.errorMessage}"
              }
            }
          }.onFailure { err ->
            if (err is kotlinx.coroutines.CancellationException) throw err
            warningMessage = err.message ?: "Unable to read document."
          }
        }
        if (addedIds.isNotEmpty()) {
          _emailSelectedDocumentIds.value = _emailSelectedDocumentIds.value + addedIds
          _emailDocumentSourcesSummary.value = null
        }
        _documentStorageBytes.value = DocumentProcessor.calculateStorageBytes(getApplication())
        when {
          successCount > 0 && warningMessage != null -> _snackbarEvents.emit("Ready: $successCount doc(s) added. $warningMessage")
          successCount > 0 -> _snackbarEvents.emit("Document ready for email writing ($successCount added).")
          warningMessage != null -> _snackbarEvents.emit(warningMessage)
        }
      } catch (_: kotlinx.coroutines.CancellationException) {
        _snackbarEvents.emit("Document reading cancelled.")
      } finally {
        _documentProcessingProgress.value = null
      }
    }
  }

  fun updateEmailComposer(transform: (EmailDraft) -> EmailDraft) {
    _emailComposerDraft.value = transform(_emailComposerDraft.value)
  }

  fun loadDraftIntoComposer(draft: EmailDraft) {
    _emailComposerDraft.value = draft
    _emailToolMode.value = draft.mode
    _emailTargetLanguage.value = draft.language
    draft.replyType?.let { _emailReplyType.value = it }
    _emailGenerationError.value = null
    _emailSummaryOutput.value = ""
  }

  fun resetEmailComposer() {
    stopEmailGeneration()
    _emailComposerDraft.value = EmailDraft(
      title = "New Email Draft",
      language = settings.value.language.ifBlank { "English" },
      mode = _emailToolMode.value,
    )
    _emailPurposeInput.value = ""
    _emailMainMessageInput.value = ""
    _emailSourceTextInput.value = ""
    _emailConditionsInput.value = ""
    _emailSelectedDocumentIds.value = emptySet()
    _emailDocumentSourcesSummary.value = null
    _emailSummaryOutput.value = ""
    _emailGenerationError.value = null
  }

  fun saveCurrentEmailDraft(customTitle: String? = null) {
    viewModelScope.launch {
      val current = _emailComposerDraft.value
      val title = customTitle?.trim()?.takeIf { it.isNotBlank() }
        ?: current.subject.trim().takeIf { it.isNotBlank() }
        ?: "${current.mode.label} Draft"
      val status = if (current.status == EmailDraftStatus.SENT) EmailDraftStatus.DRAFT else current.status
      val toSave = current.copy(title = title, status = status, errorMessage = "", updatedAt = System.currentTimeMillis())
      storage.saveEmailDraft(toSave)
      _emailComposerDraft.value = toSave
      storage.recordEmailActivity(
        EmailActivityItem(
          actionType = EmailActivityType.DRAFT_SAVED,
          subject = toSave.subject.ifBlank { toSave.title },
          recipientSummary = toSave.toAddresses.take(80),
          status = status.label,
          linkedDraftId = toSave.id,
        )
      )
      _snackbarEvents.emit("Saved email draft locally.")
    }
  }

  fun renameEmailDraft(draftId: String, newTitle: String) {
    viewModelScope.launch {
      storage.renameEmailDraft(draftId, newTitle)
      if (_emailComposerDraft.value.id == draftId) {
        _emailComposerDraft.value = _emailComposerDraft.value.copy(title = newTitle.trim())
      }
      _snackbarEvents.emit("Renamed email draft.")
    }
  }

  fun deleteEmailDraft(draftId: String) {
    viewModelScope.launch {
      storage.deleteEmailDraft(draftId)
      if (_emailComposerDraft.value.id == draftId) resetEmailComposer()
      _snackbarEvents.emit("Deleted email draft.")
    }
  }

  fun clearEmailActivity() {
    viewModelScope.launch {
      storage.clearEmailActivity()
      _snackbarEvents.emit("Cleared email activity log.")
    }
  }

  fun attachEmailFiles(uris: List<Uri>) {
    if (uris.isEmpty()) return
    viewModelScope.launch {
      val context = getApplication<Application>()
      val existing = _emailComposerDraft.value.attachments
      var totalBytes = existing.sumOf { it.sizeBytes }
      val added = mutableListOf<EmailAttachmentRef>()
      var lastError: String? = null

      withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "email_attachments").apply { if (!exists()) mkdirs() }
        uris.forEach { uri ->
          runCatching {
            val resolver = context.contentResolver
            var displayName = "attachment_${System.currentTimeMillis()}"
            var reportedSize = 0L
            resolver.query(uri, null, null, null, null)?.use { cursor ->
              val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
              val sizeIdx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
              if (cursor.moveToFirst()) {
                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) displayName = cursor.getString(nameIdx).ifBlank { displayName }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) reportedSize = cursor.getLong(sizeIdx)
              }
            }
            val mimeType = resolver.getType(uri) ?: "application/octet-stream"
            if (!EmailAttachmentValidator.isSupportedAttachment(mimeType, displayName)) {
              error("Unsupported file type \"$displayName\". Use PDF, DOCX, TXT, JPEG, PNG, or WEBP.")
            }
            if (reportedSize > EmailAttachmentValidator.MAX_SINGLE_ATTACHMENT_BYTES) {
              error("\"$displayName\" exceeds the 18 MB Gmail raw attachment limit.")
            }
            val safeName = "${UUID.randomUUID().toString().take(8)}_${displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
            val targetFile = File(dir, safeName)
            val input = resolver.openInputStream(uri) ?: error("Unable to open \"$displayName\".")
            var copied = 0L
            val maxAllowed = (EmailAttachmentValidator.MAX_TOTAL_ATTACHMENTS_BYTES - totalBytes).coerceAtLeast(0L)
            try {
              input.use { inStream ->
                FileOutputStream(targetFile).use { outStream ->
                  val buf = ByteArray(16 * 1024)
                  while (true) {
                    val read = inStream.read(buf)
                    if (read <= 0) break
                    copied += read
                    if (copied > maxAllowed) error("Attachments exceed the 18 MB limit (25 MB after MIME encoding).")
                    outStream.write(buf, 0, read)
                  }
                }
              }
            } catch (e: Throwable) {
              targetFile.delete()
              throw e
            }
            EmailAttachmentValidator.validateAttachment(displayName, mimeType, copied, totalBytes).getOrThrow()
            totalBytes += copied
            added.add(EmailAttachmentRef(name = displayName, uriString = Uri.fromFile(targetFile).toString(), mimeType = mimeType, sizeBytes = copied))
          }.onFailure { err -> lastError = err.message }
        }
      }

      if (added.isNotEmpty()) {
        _emailComposerDraft.value = _emailComposerDraft.value.copy(attachments = _emailComposerDraft.value.attachments + added)
        _snackbarEvents.emit("Attached ${added.size} file${if (added.size == 1) "" else "s"}." + (lastError?.let { " Skipped: $it" } ?: ""))
      } else if (lastError != null) {
        _snackbarEvents.emit(lastError!!)
      }
    }
  }

  fun removeEmailAttachment(attachmentId: String) {
    _emailComposerDraft.value = _emailComposerDraft.value.copy(attachments = _emailComposerDraft.value.attachments.filterNot { it.id == attachmentId })
  }

  fun generateEmailWithLocalAi() {
    val mode = _emailToolMode.value
    val draft = _emailComposerDraft.value
    val purpose = _emailPurposeInput.value.trim()
    val mainMsg = _emailMainMessageInput.value.trim()
    val conditions = _emailConditionsInput.value.trim()
    val selectedDocIds = _emailSelectedDocumentIds.value
    val sourceText = _emailSourceTextInput.value.trim().ifBlank { draft.body.trim() }
    val language = _emailTargetLanguage.value.ifBlank { "English" }

    when (mode) {
      EmailToolMode.WRITE, EmailToolMode.PROFESSIONAL -> {
        if (
          mainMsg.isBlank() &&
          purpose.isBlank() &&
          draft.subject.isBlank() &&
          conditions.isBlank() &&
          selectedDocIds.isEmpty()
        ) {
          _emailGenerationError.value = "Upload a document, add conditions, or enter email details before generating."
          return
        }
      }
      EmailToolMode.REPLY -> {
        if (sourceText.isBlank()) {
          _emailGenerationError.value = "Paste the email you want to reply to (or pick one from Gmail)."
          return
        }
      }
      EmailToolMode.IMPROVE -> {
        if (sourceText.isBlank()) {
          _emailGenerationError.value = "Paste or write an email body to improve."
          return
        }
      }
      EmailToolMode.GRAMMAR -> {
        if (sourceText.isBlank()) {
          _emailGenerationError.value = "Paste or write an email body to check grammar."
          return
        }
      }
      EmailToolMode.TRANSLATE -> {
        if (sourceText.isBlank()) {
          _emailGenerationError.value = "Paste or write an email body to translate."
          return
        }
      }
      EmailToolMode.SUMMARIZE -> {
        if (sourceText.isBlank()) {
          _emailGenerationError.value = "Paste an email (or open a Gmail thread) to summarize."
          return
        }
      }
    }

    emailGenerationJob?.cancel()
    _isGeneratingEmail.value = true
    _emailGenerationError.value = null
    _emailDocumentSourcesSummary.value = null
    if (mode == EmailToolMode.SUMMARIZE) _emailSummaryOutput.value = ""

    emailGenerationJob = viewModelScope.launch {
      try {
        val s = settings.value
        val needsDocContext = selectedDocIds.isNotEmpty() &&
          (mode == EmailToolMode.WRITE || mode == EmailToolMode.PROFESSIONAL || mode == EmailToolMode.REPLY)
        val docRetrieval = if (needsDocContext) {
          val selectedDocs = documentLibraryItems.value
            .map { it.document }
            .filter { it.id in selectedDocIds && it.chunkCount > 0 }
          if (selectedDocs.isNotEmpty()) {
            val chunkMap = storage.getChunksForDocuments(selectedDocs.map { it.id })
            val retrievalQuery = listOf(purpose, conditions, mainMsg, draft.subject)
              .filter { it.isNotBlank() }
              .joinToString(" ")
              .ifBlank { "summary overview key points" }
            val activeModel = LocalEngineRegistry.findById(
              aiEngine.getModelStatus().loadedModelId ?: s.defaultModelId
            )
            val maxDocBudget = if (activeModel.contextWindowTokens <= 1536) 520 else 960
            val docBudget = ((s.contextLength - s.maxOutputTokens.coerceAtMost(420)) * 0.45f)
              .toInt()
              .coerceIn(240, maxDocBudget)
            DocumentRetriever.retrieve(
              query = retrievalQuery,
              documents = selectedDocs,
              chunksByDocumentId = chunkMap,
              maxContextTokens = docBudget,
            )
          } else {
            null
          }
        } else {
          null
        }
        _emailDocumentSourcesSummary.value = docRetrieval?.citedSourcesSummary?.takeIf { it.isNotBlank() }
        val docContext = docRetrieval?.contextBlock.orEmpty()

        val prompt = when (mode) {
          EmailToolMode.WRITE, EmailToolMode.PROFESSIONAL -> EmailPromptBuilder.buildComposePrompt(
            recipient = draft.toAddresses,
            subject = draft.subject,
            purpose = purpose,
            mainMessage = mainMsg.ifBlank {
              if (docContext.isBlank() && conditions.isBlank()) purpose.ifBlank { draft.subject } else ""
            },
            tone = draft.tone,
            language = language,
            isExecutiveProfessional = mode == EmailToolMode.PROFESSIONAL,
            conditions = conditions,
            documentContext = docContext,
          )
          EmailToolMode.REPLY -> EmailPromptBuilder.buildReplyPrompt(
            originalEmail = sourceText,
            replyType = _emailReplyType.value,
            tone = draft.tone,
            language = language,
            extraNotes = mainMsg,
            conditions = conditions,
            documentContext = docContext,
          )
          EmailToolMode.IMPROVE -> EmailPromptBuilder.buildImprovePrompt(sourceText, _emailImprovementType.value, draft.tone, language)
          EmailToolMode.GRAMMAR -> EmailPromptBuilder.buildImprovePrompt(sourceText, EmailImprovementType.GRAMMAR, draft.tone, language)
          EmailToolMode.TRANSLATE -> EmailPromptBuilder.buildTranslatePrompt(sourceText, language)
          EmailToolMode.SUMMARIZE -> EmailPromptBuilder.buildSummarizePrompt(sourceText, language)
        }

        val emailMaxOutput = s.maxOutputTokens.coerceIn(256, 420)
        val readyResult = ensureLocalModelReady(minOutputTokens = emailMaxOutput)
        if (readyResult.isFailure) {
          _emailGenerationError.value = readyResult.exceptionOrNull()?.message
          return@launch
        }

        val buffer = StringBuilder()
        val hasGroundedRules = docContext.isNotBlank() || conditions.isNotBlank()
        val emailSystemInstruction = if (mode == EmailToolMode.SUMMARIZE) {
          "You are a precise email analyst. Summarize faithfully without inventing details."
        } else {
          EmailPromptBuilder.buildEmailSystemInstruction(
            tone = draft.tone,
            language = language,
            isExecutiveProfessional = mode == EmailToolMode.PROFESSIONAL,
            hasDocumentContext = docContext.isNotBlank(),
            hasConditions = conditions.isNotBlank(),
          )
        }
        val emailConfig = InferenceConfig(
          temperature = if (hasGroundedRules) s.temperature.coerceAtMost(0.30f) else s.temperature.coerceAtMost(0.45f),
          maxOutputTokens = emailMaxOutput,
          contextLength = s.contextLength,
          topK = 20,
          topP = 0.85f,
          preferGpu = s.preferGpuBackend,
          systemInstruction = emailSystemInstruction,
        )

        aiEngine.streamResponse("email_studio_${draft.id}", prompt, emptyList(), emailConfig).collect { event ->
          when (event) {
            is LocalInferenceEvent.Token -> {
              buffer.append(event.chunk)
              if (mode == EmailToolMode.SUMMARIZE) {
                _emailSummaryOutput.value = buffer.toString()
              } else {
                val parsed = EmailPromptBuilder.parseGeneratedEmail(buffer.toString())
                _emailComposerDraft.value = _emailComposerDraft.value.copy(
                  subject = parsed.subject ?: _emailComposerDraft.value.subject,
                  body = parsed.body,
                )
              }
            }
            is LocalInferenceEvent.Completed -> {
              val finalText = event.fullText.ifBlank { buffer.toString() }
              if (mode == EmailToolMode.SUMMARIZE) {
                _emailSummaryOutput.value = finalText
              } else {
                val parsed = EmailPromptBuilder.parseGeneratedEmail(finalText)
                _emailComposerDraft.value = _emailComposerDraft.value.copy(
                  subject = parsed.subject ?: _emailComposerDraft.value.subject,
                  body = parsed.body,
                  mode = mode,
                  language = language,
                )
              }
              val activityType = when (mode) {
                EmailToolMode.WRITE, EmailToolMode.PROFESSIONAL -> EmailActivityType.EMAIL_GENERATED
                EmailToolMode.REPLY -> EmailActivityType.REPLY_GENERATED
                EmailToolMode.IMPROVE -> EmailActivityType.IMPROVED
                EmailToolMode.SUMMARIZE -> EmailActivityType.SUMMARIZED
                EmailToolMode.TRANSLATE -> EmailActivityType.TRANSLATED
                EmailToolMode.GRAMMAR -> EmailActivityType.GRAMMAR_CHECK
              }
              storage.recordEmailActivity(
                EmailActivityItem(
                  actionType = activityType,
                  subject = _emailComposerDraft.value.subject.ifBlank { mode.label },
                  recipientSummary = _emailComposerDraft.value.toAddresses.take(80),
                  status = "Generated offline",
                  detailNote = "${draft.tone.label} · $language",
                  linkedDraftId = draft.id,
                )
              )
            }
            is LocalInferenceEvent.Stopped -> Unit
            is LocalInferenceEvent.ModelNotReady -> {
              _emailGenerationError.value = "${event.title} — ${event.detail} Open AI Models to download and load a local model."
            }
            is LocalInferenceEvent.Error -> {
              _emailGenerationError.value = "${event.title}: ${event.detail}"
            }
          }
        }
      } finally {
        _isGeneratingEmail.value = false
      }
    }
  }

  fun stopEmailGeneration() {
    viewModelScope.launch { aiEngine.stopGeneration() }
    emailGenerationJob?.cancel()
    emailGenerationJob = null
    _isGeneratingEmail.value = false
  }

  fun connectGmail() {
    if (!isAppInForeground.get()) return
    if (!connectivity.value.isOnline) {
      notifyMessage("Internet connection is required to connect Gmail. Offline drafting still works.")
      return
    }
    viewModelScope.launch {
      _gmailAccountState.value = _gmailAccountState.value.copy(isAuthorizing = true, statusMessage = "Requesting Gmail OAuth 2.0 consent…")
      when (val result = gmailAuthManager.requestAuthorization()) {
        is GmailAuthResult.NeedsResolution -> _pendingGmailResolution.value = result.pendingIntent
        is GmailAuthResult.Authorized -> completeGmailSession(result.accessToken, result.grantedScopes)
        is GmailAuthResult.Error -> {
          _gmailAccountState.value = _gmailAccountState.value.copy(isAuthorizing = false, isConnected = false, statusMessage = result.message)
          _snackbarEvents.emit(result.message)
        }
      }
    }
  }

  fun consumePendingGmailResolution() { _pendingGmailResolution.value = null }

  fun handleGmailAuthResolution(data: android.content.Intent?) {
    _pendingGmailResolution.value = null
    viewModelScope.launch {
      when (val parsed = gmailAuthManager.parseResolutionIntent(data)) {
        is GmailAuthResult.Authorized -> completeGmailSession(parsed.accessToken, parsed.grantedScopes)
        is GmailAuthResult.Error -> {
          _gmailAccountState.value = _gmailAccountState.value.copy(isAuthorizing = false, isConnected = false, statusMessage = parsed.message)
          _snackbarEvents.emit(parsed.message)
        }
        is GmailAuthResult.NeedsResolution -> _gmailAccountState.value = _gmailAccountState.value.copy(isAuthorizing = false)
      }
    }
  }

  private suspend fun completeGmailSession(accessToken: String, scopes: List<String>) {
    val profileResult = gmailApiClient.fetchProfile(accessToken)
    if (profileResult.isFailure && profileResult.exceptionOrNull() is GmailApiException.Unauthorized) {
      handleGmailUnauthorized()
      return
    }
    val emailAddress = profileResult.getOrNull().orEmpty()
    emailTokenStore.saveSession(accessToken, emailAddress.ifBlank { null }, scopes)
    _gmailAccountState.value = GmailAccountState(
      isConnected = true,
      emailAddress = emailAddress,
      isAuthorizing = false,
      tokenExpired = false,
      statusMessage = if (emailAddress.isNotBlank()) "Connected as $emailAddress" else "Gmail connected",
      grantedScopes = scopes,
    )
    storage.recordEmailActivity(EmailActivityItem(actionType = EmailActivityType.GMAIL_CONNECTED, subject = emailAddress.ifBlank { "Google Account" }, status = "OAuth 2.0 connected"))
    if (profileResult.isFailure) {
      _gmailInboxError.value = profileResult.exceptionOrNull()?.message
    }
    _snackbarEvents.emit(if (emailAddress.isNotBlank()) "Connected Gmail: $emailAddress" else "Gmail connected.")
    refreshGmailInbox()
  }

  fun disconnectGmail() {
    viewModelScope.launch {
      val token = emailTokenStore.readAccessToken()
      val oldEmail = emailTokenStore.readEmail()
      gmailAuthManager.revokeTokenBestEffort(token)
      gmailAuthManager.clearCachedToken(token)
      emailTokenStore.clear()
      _gmailMessages.value = emptyList()
      _selectedGmailThread.value = null
      _gmailInboxError.value = null
      _gmailAccountState.value = GmailAccountState(isConnected = false, statusMessage = "Disconnected. Local drafts remain safely on this device.")
      storage.recordEmailActivity(EmailActivityItem(actionType = EmailActivityType.GMAIL_DISCONNECTED, subject = oldEmail.ifBlank { "Google Account" }, status = "Disconnected"))
      _snackbarEvents.emit("Disconnected Gmail and cleared stored token.")
    }
  }

  fun refreshGmailInbox(queryOverride: String? = null) {
    if (!isAppInForeground.get()) return
    val query = queryOverride ?: _gmailSearchQuery.value
    if (queryOverride != null) _gmailSearchQuery.value = query
    val token = emailTokenStore.readAccessToken() ?: run {
      _gmailInboxError.value = "Connect your Gmail account to view accessible emails."
      return
    }
    if (!connectivity.value.isOnline) {
      _gmailInboxError.value = "Offline — reconnect to the internet to refresh Gmail."
      return
    }
    viewModelScope.launch {
      _gmailInboxLoading.value = true
      _gmailInboxError.value = null
      gmailApiClient.listMessages(token, query = query, maxResults = 20)
        .onSuccess { list ->
          _gmailMessages.value = list
          if (_gmailAccountState.value.emailAddress.isBlank()) {
            gmailApiClient.fetchProfile(token).onSuccess { email ->
              emailTokenStore.updateEmail(email)
              _gmailAccountState.value = _gmailAccountState.value.copy(emailAddress = email, statusMessage = "Connected as $email")
            }
          }
        }
        .onFailure { err ->
          if (err is GmailApiException.Unauthorized) handleGmailUnauthorized()
          else _gmailInboxError.value = err.message ?: "Unable to load Gmail messages."
        }
      _gmailInboxLoading.value = false
    }
  }

  fun openGmailThread(threadId: String) {
    if (!isAppInForeground.get()) return
    val token = emailTokenStore.readAccessToken() ?: run {
      notifyMessage("Please connect Gmail first.")
      return
    }
    if (!connectivity.value.isOnline) {
      notifyMessage("Internet connection required to read this Gmail thread.")
      return
    }
    viewModelScope.launch {
      _isLoadingGmailThread.value = true
      gmailApiClient.getThreadDetail(token, threadId)
        .onSuccess { _selectedGmailThread.value = it }
        .onFailure { err ->
          if (err is GmailApiException.Unauthorized) handleGmailUnauthorized()
          else _snackbarEvents.emit(err.message ?: "Unable to open Gmail thread.")
        }
      _isLoadingGmailThread.value = false
    }
  }

  fun dismissGmailThread() { _selectedGmailThread.value = null }

  fun loadGmailThreadForReply(thread: GmailThreadDetail, replyType: EmailReplyType = EmailReplyType.POSITIVE) {
    val latest = thread.messages.lastOrNull() ?: return
    val replySubject = if (thread.subject.startsWith("Re:", ignoreCase = true)) thread.subject else "Re: ${thread.subject}"
    val transcript = thread.messages.takeLast(3).joinToString("\n\n---\n") { msg ->
      "From: ${msg.from}\nDate: ${msg.dateHeader}\nSubject: ${msg.subject}\n\n${msg.plainBody}"
    }
    _selectedGmailThread.value = null
    _emailToolMode.value = EmailToolMode.REPLY
    _emailReplyType.value = replyType
    _emailSourceTextInput.value = transcript
    _emailComposerDraft.value = EmailDraft(
      title = replySubject,
      toAddresses = latest.from,
      subject = replySubject,
      body = "",
      tone = _emailComposerDraft.value.tone,
      language = _emailTargetLanguage.value,
      mode = EmailToolMode.REPLY,
      replyType = replyType,
      sourceThreadId = thread.threadId,
      sourceMessageId = latest.messageIdHeader.ifBlank { null },
      sourceSnippet = latest.plainBody.take(180),
    )
    _emailGenerationError.value = null
    notifyMessage("Loaded thread for reply — tap Generate to draft offline.")
  }

  fun loadGmailThreadForSummary(thread: GmailThreadDetail) {
    val transcript = thread.messages.takeLast(5).joinToString("\n\n---\n") { msg ->
      "From: ${msg.from}\nDate: ${msg.dateHeader}\nSubject: ${msg.subject}\n\n${msg.plainBody}"
    }
    _selectedGmailThread.value = null
    _emailToolMode.value = EmailToolMode.SUMMARIZE
    _emailSourceTextInput.value = transcript
    _emailComposerDraft.value = _emailComposerDraft.value.copy(subject = thread.subject, mode = EmailToolMode.SUMMARIZE)
    _emailGenerationError.value = null
    generateEmailWithLocalAi()
  }

  fun saveDraftToGmail(draft: EmailDraft) {
    val token = emailTokenStore.readAccessToken()
    if (!connectivity.value.isOnline || !isAppInForeground.get()) {
      viewModelScope.launch {
        val offlineDraft = draft.copy(
          status = EmailDraftStatus.OFFLINE_QUEUED,
          errorMessage = "Offline — saved locally. Connect to the internet to upload as a Gmail draft.",
          updatedAt = System.currentTimeMillis(),
        )
        storage.saveEmailDraft(offlineDraft)
        _emailComposerDraft.value = offlineDraft
        _snackbarEvents.emit("Offline: saved locally (not uploaded to Gmail).")
      }
      return
    }
    if (token == null || !_gmailAccountState.value.isConnected) {
      notifyMessage("Connect Gmail before creating a Gmail draft.")
      return
    }
    if (draft.toAddresses.isNotBlank()) {
      val addrCheck = EmailAttachmentValidator.validateRecipientFields(draft.toAddresses, draft.ccAddresses, draft.bccAddresses)
      if (addrCheck.isFailure) {
        notifyMessage(addrCheck.exceptionOrNull()?.message ?: "Invalid email address.")
        return
      }
    }

    viewModelScope.launch {
      _isSendingEmail.value = true
      try {
        val attachmentData = EmailMimeBuilder.loadAttachmentBytes(draft.attachments).getOrElse { err ->
          _snackbarEvents.emit(err.message ?: "Unable to read attachment.")
          return@launch
        }
        val rawMime = EmailMimeBuilder.buildRawMessage(draft.toAddresses, draft.ccAddresses, draft.bccAddresses, draft.subject, draft.body, attachmentData, draft.sourceMessageId)
        val encoded = EmailMimeBuilder.encodeGmailRawBase64Url(rawMime)
        gmailApiClient.createDraft(token, encoded, draft.sourceThreadId)
          .onSuccess { receipt ->
            val updated = draft.copy(status = EmailDraftStatus.GMAIL_DRAFT, gmailDraftId = receipt.draftId, gmailMessageId = receipt.messageId, errorMessage = "", updatedAt = System.currentTimeMillis())
            storage.saveEmailDraft(updated)
            _emailComposerDraft.value = updated
            storage.recordEmailActivity(EmailActivityItem(actionType = EmailActivityType.GMAIL_DRAFT_CREATED, subject = updated.subject.ifBlank { updated.title }, recipientSummary = updated.toAddresses.take(80), status = "Gmail draft saved", detailNote = "Draft ID: ${receipt.draftId.take(12)}", linkedDraftId = updated.id))
            _snackbarEvents.emit("Saved draft to your Gmail account.")
          }
          .onFailure { err ->
            if (err is GmailApiException.Unauthorized) handleGmailUnauthorized()
            else _snackbarEvents.emit(err.message ?: "Failed to create Gmail draft.")
          }
      } finally {
        _isSendingEmail.value = false
      }
    }
  }

  fun sendEmailWithApproval(draft: EmailDraft, onFinished: (Boolean) -> Unit = {}) {
    val recipientCheck = EmailAttachmentValidator.validateRecipientFields(draft.toAddresses, draft.ccAddresses, draft.bccAddresses)
    if (recipientCheck.isFailure) {
      notifyMessage(recipientCheck.exceptionOrNull()?.message ?: "Please enter a valid recipient.")
      onFinished(false)
      return
    }
    if (draft.subject.isBlank() && draft.body.isBlank()) {
      notifyMessage("Please include a subject or message body before sending.")
      onFinished(false)
      return
    }

    val token = emailTokenStore.readAccessToken()
    if (!connectivity.value.isOnline || !isAppInForeground.get() || token == null || !_gmailAccountState.value.isConnected) {
      val reason = if (!connectivity.value.isOnline) "Offline — email was NOT sent. Saved locally so you can send when online."
      else "Gmail not connected — email was NOT sent. Saved locally."
      viewModelScope.launch {
        val queued = draft.copy(title = draft.title.ifBlank { draft.subject.ifBlank { "Offline Email" } }, status = EmailDraftStatus.OFFLINE_QUEUED, errorMessage = reason, updatedAt = System.currentTimeMillis())
        storage.saveEmailDraft(queued)
        _emailComposerDraft.value = queued
        storage.recordEmailActivity(EmailActivityItem(actionType = EmailActivityType.OFFLINE_SAVED, subject = queued.subject.ifBlank { queued.title }, recipientSummary = queued.toAddresses.take(80), status = "Not sent (saved offline)", detailNote = reason, linkedDraftId = queued.id))
        _snackbarEvents.emit(reason)
        onFinished(false)
      }
      return
    }

    viewModelScope.launch {
      _isSendingEmail.value = true
      try {
        val attachmentData = EmailMimeBuilder.loadAttachmentBytes(draft.attachments).getOrElse { err ->
          _snackbarEvents.emit(err.message ?: "Unable to read email attachment.")
          onFinished(false)
          return@launch
        }
        val rawMime = EmailMimeBuilder.buildRawMessage(draft.toAddresses, draft.ccAddresses, draft.bccAddresses, draft.subject, draft.body, attachmentData, draft.sourceMessageId)
        val encoded = EmailMimeBuilder.encodeGmailRawBase64Url(rawMime)
        gmailApiClient.sendEmail(token, encoded, draft.sourceThreadId)
          .onSuccess { receipt ->
            val sentNow = System.currentTimeMillis()
            val sentDraft = draft.copy(title = draft.title.ifBlank { draft.subject.ifBlank { "Sent Email" } }, status = EmailDraftStatus.SENT, gmailMessageId = receipt.messageId, sourceThreadId = receipt.threadId ?: draft.sourceThreadId, errorMessage = "", updatedAt = sentNow, sentAt = sentNow)
            storage.saveEmailDraft(sentDraft)
            _emailComposerDraft.value = sentDraft
            storage.recordEmailActivity(EmailActivityItem(actionType = EmailActivityType.SENT, subject = sentDraft.subject.ifBlank { sentDraft.title }, recipientSummary = sentDraft.toAddresses.take(80), status = "Sent via Gmail", detailNote = "Message ID: ${receipt.messageId.take(14)}", linkedDraftId = sentDraft.id))
            _snackbarEvents.emit("Email sent via Gmail (ID: ${receipt.messageId.take(10)}…).")
            onFinished(true)
          }
          .onFailure { err ->
            val errMsg = err.message ?: "Gmail rejected the send request."
            val failedDraft = draft.copy(status = EmailDraftStatus.FAILED, errorMessage = errMsg, updatedAt = System.currentTimeMillis())
            storage.saveEmailDraft(failedDraft)
            _emailComposerDraft.value = failedDraft
            storage.recordEmailActivity(EmailActivityItem(actionType = EmailActivityType.SEND_FAILED, subject = failedDraft.subject.ifBlank { failedDraft.title }, recipientSummary = failedDraft.toAddresses.take(80), status = "Send failed", detailNote = errMsg, linkedDraftId = failedDraft.id))
            if (err is GmailApiException.Unauthorized) handleGmailUnauthorized()
            else _snackbarEvents.emit("Send failed: $errMsg")
            onFinished(false)
          }
      } finally {
        _isSendingEmail.value = false
      }
    }
  }

  private fun handleGmailUnauthorized() {
    emailTokenStore.markTokenExpired(true)
    _gmailAccountState.value = _gmailAccountState.value.copy(isConnected = false, isAuthorizing = false, tokenExpired = true, statusMessage = "Gmail session expired — reconnect to continue.")
    _gmailInboxError.value = "Gmail session expired. Tap Reconnect above to authorize again."
    notifyMessage("Gmail session expired. Please reconnect your Google account.")
  }

  // =====================================================================
  // PART 7: ADVANCED AI TOOLS & LOCAL MATHEMATICS ENGINE
  // =====================================================================

  fun openAiTool(toolId: AiToolId) {
    stopToolGeneration()
    val def = AiToolCatalog.findById(toolId)
    _activeToolId.value = toolId
    _toolInputText.value = ""
    _toolOutputText.value = ""
    _toolPrimaryOption.value = def.primaryOptions.firstOrNull().orEmpty()
    _toolSecondaryOption.value = def.secondaryOptions.firstOrNull().orEmpty()
    _toolTertiaryOption.value = def.tertiaryOptions.firstOrNull().orEmpty()
    _toolLinkedDocumentId.value = null
    _toolVerifiedMath.value = null
    _toolGenerationError.value = null
  }

  fun closeAiTool() {
    stopToolGeneration()
    _activeToolId.value = null
  }

  fun updateToolInput(text: String) {
    _toolInputText.value = text
    if (_activeToolId.value == AiToolId.MATH) {
      _toolVerifiedMath.value = LocalMathEngine.solve(text)
    }
  }

  fun setToolPrimaryOption(value: String) { _toolPrimaryOption.value = value }
  fun setToolSecondaryOption(value: String) { _toolSecondaryOption.value = value }
  fun setToolTertiaryOption(value: String) { _toolTertiaryOption.value = value }
  fun setToolLinkedDocument(documentId: String?) { _toolLinkedDocumentId.value = documentId }
  fun updateSavedToolSearch(query: String) { _savedToolSearchQuery.value = query }

  fun clearToolWorkspace() {
    stopToolGeneration()
    _toolInputText.value = ""
    _toolOutputText.value = ""
    _toolVerifiedMath.value = null
    _toolGenerationError.value = null
  }

  fun computeMathLocallyOnly() {
    val input = _toolInputText.value.trim()
    if (input.isBlank()) {
      _toolGenerationError.value = "Enter an arithmetic expression, equation, unit conversion, or stats list."
      return
    }
    val solved = LocalMathEngine.solve(input)
    _toolVerifiedMath.value = solved
    if (solved != null) {
      _toolOutputText.value = solved.stepsMarkdown
      _toolGenerationError.value = null
      notifyMessage("Verified offline: ${solved.headlineResult}")
    } else {
      _toolGenerationError.value = "Could not solve directly with the symbolic engine — tap Generate to ask your local AI model for a step-by-step explanation."
    }
  }

  fun generateToolOutput() {
    val toolId = _activeToolId.value ?: return
    val input = _toolInputText.value.trim()
    val linkedDocId = _toolLinkedDocumentId.value

    if (input.isBlank() && linkedDocId.isNullOrBlank()) {
      _toolGenerationError.value = "Enter a prompt or pick an example before generating."
      return
    }

    val verifiedMath = if (toolId == AiToolId.MATH) {
      LocalMathEngine.solve(input).also { _toolVerifiedMath.value = it }
    } else null

    toolGenerationJob?.cancel()
    _isGeneratingTool.value = true
    _toolGenerationError.value = null
    _toolOutputText.value = ""

    toolGenerationJob = viewModelScope.launch {
      try {
        // Pull grounded chunks from Part 5 local documents when attached
        var docContext = ""
        if (!linkedDocId.isNullOrBlank()) {
          val docRecord = documentLibraryItems.value.firstOrNull { it.document.id == linkedDocId }?.document
          if (docRecord != null) {
            val chunks = storage.getDocumentChunks(docRecord.id)
            val retrieved = DocumentRetriever.retrieve(
              query = input.ifBlank { docRecord.fileName },
              documents = listOf(docRecord),
              chunksByDocumentId = mapOf(docRecord.id to chunks),
              maxContextTokens = 900,
            )
            docContext = retrieved.contextBlock
          }
        }

        val prompt = AiToolPromptBuilder.buildPrompt(
          toolId = toolId,
          input = input,
          primaryOption = _toolPrimaryOption.value,
          secondaryOption = _toolSecondaryOption.value,
          tertiaryOption = _toolTertiaryOption.value,
          verifiedMath = verifiedMath,
          documentContext = docContext,
        )

        val s = settings.value
        val readyResult = ensureLocalModelReady(minOutputTokens = s.maxOutputTokens.coerceAtLeast(512))
        if (readyResult.isFailure) {
          val errMsg = readyResult.exceptionOrNull()?.message ?: "Unable to load local model."
          if (verifiedMath != null) {
            _toolOutputText.value = verifiedMath.stepsMarkdown
            _toolGenerationError.value = "$errMsg Showing verified local calculation above."
          } else {
            _toolGenerationError.value = errMsg
          }
          return@launch
        }

        val config = InferenceConfig(
          temperature = when (toolId) {
            AiToolId.MATH, AiToolId.GRAMMAR, AiToolId.TRANSLATOR -> s.temperature.coerceAtMost(0.4f)
            AiToolId.CODING -> s.temperature.coerceAtMost(0.55f)
            else -> s.temperature.coerceAtMost(0.8f)
          },
          maxOutputTokens = if (toolId == AiToolId.CODING) {
            s.maxOutputTokens.coerceAtLeast(1536).coerceAtMost(3072)
          } else {
            s.maxOutputTokens.coerceAtLeast(640)
          },
          contextLength = s.contextLength,
          preferGpu = s.preferGpuBackend,
          forceFreshSession = true,
        )

        val buffer = StringBuilder()
        aiEngine.streamResponse("tool_${toolId.name}", prompt, emptyList(), config).collect { event ->
          when (event) {
            is LocalInferenceEvent.Token -> {
              buffer.append(event.chunk)
              _toolOutputText.value = buffer.toString()
            }
            is LocalInferenceEvent.Completed -> {
              val finalBody = event.fullText.ifBlank { buffer.toString() }
              _toolOutputText.value = if (verifiedMath != null && !finalBody.contains(verifiedMath.headlineResult)) {
                "${verifiedMath.stepsMarkdown}\n\n---\n\n### Local AI Explanation\n$finalBody"
              } else {
                finalBody
              }
            }
            is LocalInferenceEvent.Stopped -> Unit
            is LocalInferenceEvent.ModelNotReady -> {
              if (verifiedMath != null) {
                _toolOutputText.value = verifiedMath.stepsMarkdown
                _toolGenerationError.value = "Verified calculation shown above. Download and load a local model in AI Models for AI tutoring explanations."
              } else {
                _toolGenerationError.value = "${event.title} — ${event.detail} Open AI Models to download and load a local model."
              }
            }
            is LocalInferenceEvent.Error -> {
              if (verifiedMath != null) _toolOutputText.value = verifiedMath.stepsMarkdown
              _toolGenerationError.value = "${event.title}: ${event.detail}"
            }
          }
        }
      } finally {
        _isGeneratingTool.value = false
      }
    }
  }

  fun stopToolGeneration() {
    viewModelScope.launch { aiEngine.stopGeneration() }
    toolGenerationJob?.cancel()
    toolGenerationJob = null
    _isGeneratingTool.value = false
  }

  fun saveCurrentToolResult(customTitle: String? = null) {
    val toolId = _activeToolId.value ?: return
    val output = _toolOutputText.value.trim()
    if (output.isBlank()) {
      notifyMessage("Generate or compute a result before saving.")
      return
    }
    val docName = _toolLinkedDocumentId.value?.let { id ->
      documentLibraryItems.value.firstOrNull { it.document.id == id }?.document?.fileName
    }.orEmpty()
    val optionsSummary = listOf(_toolPrimaryOption.value, _toolSecondaryOption.value, _toolTertiaryOption.value)
      .filter { it.isNotBlank() }
      .joinToString(" · ")
    val title = customTitle?.trim()?.takeIf { it.isNotBlank() }
      ?: _toolInputText.value.trim().lineSequence().firstOrNull()?.take(48)?.ifBlank { null }
      ?: "${toolId.title} Result"

    viewModelScope.launch {
      storage.saveToolResult(
        SavedToolResult(
          toolId = toolId,
          title = title,
          inputText = _toolInputText.value,
          outputText = output,
          verifiedNote = _toolVerifiedMath.value?.verificationNote.orEmpty(),
          optionsSummary = optionsSummary,
          linkedDocumentName = docName,
        )
      )
      _snackbarEvents.emit("Saved result locally.")
    }
  }

  fun openSavedToolResult(result: SavedToolResult) {
    stopToolGeneration()
    _activeToolId.value = result.toolId
    _toolInputText.value = result.inputText
    _toolOutputText.value = result.outputText
    _toolVerifiedMath.value = if (result.toolId == AiToolId.MATH) LocalMathEngine.solve(result.inputText) else null
    _toolGenerationError.value = null
  }

  fun renameSavedToolResult(id: String, newTitle: String) {
    viewModelScope.launch {
      storage.renameToolResult(id, newTitle)
      _snackbarEvents.emit("Renamed saved result.")
    }
  }

  fun deleteSavedToolResult(id: String) {
    viewModelScope.launch {
      storage.deleteToolResult(id)
      _snackbarEvents.emit("Deleted saved result.")
    }
  }

  fun exportToolResultAsTxtPreview(title: String, inputText: String, outputText: String) {
    val content = buildString {
      append("Personal AI — $title\n")
      append("========================================\n\n")
      if (inputText.isNotBlank()) {
        append("INPUT:\n")
        append(inputText.trim())
        append("\n\n----------------------------------------\n\n")
      }
      append("OUTPUT:\n")
      append(outputText.trim())
      append("\n")
    }
    _exportPreviewTitle.value = "$title (TXT)"
    _exportJsonPreview.value = content
  }

  fun continueToolResultInChat(
    toolTitle: String,
    inputText: String,
    outputText: String,
  ) {
    if (outputText.isBlank()) {
      notifyMessage("Generate a result first to continue in chat.")
      return
    }
    viewModelScope.launch {
      val convTitle = inputText.trim().lineSequence().firstOrNull()?.take(40)?.ifBlank { null }
        ?: toolTitle
      val conv = storage.createConversation(convTitle, WorkspaceTag.TOOLS)
      val now = System.currentTimeMillis()
      storage.saveMessage(
        ChatMessage(
          conversationId = conv.id,
          role = MessageRole.USER,
          content = "[$toolTitle]\n${inputText.trim()}",
          timestamp = now,
        )
      )
      storage.saveMessage(
        ChatMessage(
          conversationId = conv.id,
          role = MessageRole.ASSISTANT,
          content = outputText.trim(),
          timestamp = now + 1L,
        )
      )
      _activeConversationId.value = conv.id
      if (settings.value.saveChatHistory) {
        settingsRepo.setActiveConversationId(conv.id)
      }
      _currentRoute.value = AppRoute.CHAT
      _snackbarEvents.emit("Opened in chat — ask follow-up questions anytime.")
    }
  }

  override fun onCleared() {
    generationJob?.cancel()
    documentProcessingJob?.cancel()
    emailGenerationJob?.cancel()
    toolGenerationJob?.cancel()
    downloadManager.close()
    aiEngine.close()
    super.onCleared()
  }
}
