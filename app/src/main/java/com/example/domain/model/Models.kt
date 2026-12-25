package com.example.domain.model

import java.util.UUID

enum class ThemeMode(val label: String) {
  LIGHT("Light"),
  DARK("Dark"),
  SYSTEM("System default"),
}

enum class MessageRole {
  USER,
  ASSISTANT,
  SYSTEM,
}

enum class MessageStatus {
  SENT,
  PENDING,
  STOPPED,
  ENGINE_NOT_READY,
  ERROR,
}

enum class AttachmentType {
  IMAGE,
  DOCUMENT,
}

data class Attachment(
  val id: String = UUID.randomUUID().toString(),
  val name: String,
  val uriString: String,
  val mimeType: String,
  val type: AttachmentType,
  val sizeBytes: Long = 0L,
  val addedAt: Long = System.currentTimeMillis(),
  val thumbnailUri: String? = null,
  val processedUri: String? = null,
  val width: Int = 0,
  val height: Int = 0,
  val ocrText: String = "",
  val ocrLanguage: String = "",
  val isOptimized: Boolean = false,
)

data class ImageLibraryItem(
  val attachment: Attachment,
  val conversationId: String,
  val conversationTitle: String,
)

enum class DocumentFormat(val label: String, val extension: String) {
  PDF("PDF", "pdf"),
  DOCX("DOCX", "docx"),
  XLSX("XLSX", "xlsx"),
  PPTX("PPTX", "pptx"),
  TXT("TXT", "txt"),
  CSV("CSV", "csv"),
}

enum class DocumentProcessingStatus(val label: String) {
  PROCESSING("Processing"),
  READY("Ready"),
  SCANNED_PDF("Scanned PDF"),
  PASSWORD_PROTECTED("Password protected"),
  EMPTY("Empty file"),
  ERROR("Error"),
}

data class DocumentRecord(
  val id: String = UUID.randomUUID().toString(),
  val attachmentId: String,
  val conversationId: String? = null,
  val fileName: String,
  val uriString: String,
  val mimeType: String,
  val format: DocumentFormat,
  val sizeBytes: Long = 0L,
  val pageCount: Int = 0,
  val wordCount: Int = 0,
  val chunkCount: Int = 0,
  val rowCount: Int = 0,
  val author: String = "",
  val title: String = "",
  val subject: String = "",
  val status: DocumentProcessingStatus = DocumentProcessingStatus.READY,
  val errorMessage: String = "",
  val isScanned: Boolean = false,
  val usedOcr: Boolean = false,
  val previewText: String = "",
  val summaryText: String = "",
  val csvHeaders: List<String> = emptyList(),
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis(),
)

data class DocumentChunk(
  val id: String = UUID.randomUUID().toString(),
  val documentId: String,
  val chunkIndex: Int,
  val pageNumber: Int = 1,
  val sectionTitle: String = "",
  val content: String,
  val tokenEstimate: Int = 0,
)

data class DocumentLibraryItem(
  val document: DocumentRecord,
  val conversationTitle: String = "",
)

data class DocumentProcessingProgress(
  val fileName: String,
  val stage: String,
  val fraction: Float = 0f,
  val isIndeterminate: Boolean = true,
)

enum class DocumentAiAction(val label: String, val promptTemplate: String) {
  SUMMARIZE(
    "Summarize",
    "Provide a concise, well-structured summary of this document with key sections and page references.",
  ),
  KEY_POINTS(
    "Key points",
    "Extract the most important points, facts, and takeaways from this document as bullet points with page references.",
  ),
  EXPLAIN(
    "Explain simply",
    "Explain the complex or technical concepts and difficult paragraphs in this document in clear, simple language with page references.",
  ),
  NOTES(
    "Study notes",
    "Generate organized study notes from this document with headings, bullet points, and cited page numbers.",
  ),
  REVISION_NOTES(
    "Revision notes",
    "Create compact revision notes highlighting formulas, dates, rules, and core takeaways from this document with page references.",
  ),
  DEFINITIONS(
    "Definitions",
    "Extract key terms and their definitions directly from this document, citing the page number for each.",
  ),
  QA_SET(
    "Q&A quiz",
    "Generate a question-and-answer revision set grounded strictly in this document, including page references for every answer.",
  ),
  TRANSLATE(
    "Translate",
    "Translate the main extracted content of this document accurately into Spanish (or ask which language I prefer) while keeping page references.",
  ),
  COMPARE(
    "Compare docs",
    "Compare the attached documents, highlighting key similarities, differences, and contradictions with exact file names and page references.",
  ),
}

data class ChatMessage(
  val id: String = UUID.randomUUID().toString(),
  val conversationId: String,
  val role: MessageRole,
  val content: String,
  val timestamp: Long = System.currentTimeMillis(),
  val status: MessageStatus = MessageStatus.SENT,
  val attachments: List<Attachment> = emptyList(),
  val errorDetails: String? = null,
  val isEdited: Boolean = false,
)

data class Conversation(
  val id: String = UUID.randomUUID().toString(),
  val title: String,
  val workspaceTag: WorkspaceTag = WorkspaceTag.GENERAL,
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis(),
  val messageCount: Int = 0,
  val previewText: String = "",
  val isPinned: Boolean = false,
  val isArchived: Boolean = false,
  val summary: String = "",
)

enum class ConversationSortOrder(val label: String) {
  RECENT("Recent activity"),
  ALPHABETICAL("Alphabetical (A–Z)"),
}

enum class MemoryCategory(val label: String) {
  PREFERENCE("Preference"),
  FACT("Saved Fact"),
  SUMMARY("Summary"),
  PROJECT("Project Note"),
}

data class MemoryEntry(
  val id: String = UUID.randomUUID().toString(),
  val title: String,
  val content: String,
  val category: MemoryCategory = MemoryCategory.FACT,
  val sourceConversationId: String? = null,
  val isEnabled: Boolean = true,
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis(),
)

data class SearchMessagePreview(
  val conversationId: String,
  val conversationTitle: String,
  val workspaceTag: WorkspaceTag,
  val isArchived: Boolean,
  val messageId: String,
  val role: MessageRole,
  val snippet: String,
  val timestamp: Long,
)

enum class WorkspaceTag(val label: String) {
  GENERAL("General"),
  IMAGE("Images"),
  DOCUMENT("Documents"),
  EMAIL("Email"),
  TOOLS("AI Tools"),
}

enum class EngineConnectionState {
  NOT_CONFIGURED,
  UNLOADED,
  LOADING,
  READY,
  GENERATING,
  ERROR,
}

data class EngineStatus(
  val state: EngineConnectionState = EngineConnectionState.UNLOADED,
  val activeModelId: String,
  val activeModelName: String,
  val loadedModelId: String? = null,
  val loadedSupportsVision: Boolean = false,
  val activeBackend: String = "CPU",
  val visionBackend: String? = null,
  val lastTokensPerSecond: Float = 0f,
  val lastElapsedMs: Long = 0L,
  val isDownloaded: Boolean = false,
  val detailMessage: String,
)

enum class ModelInstallStatus(val label: String) {
  NOT_DOWNLOADED("Not downloaded"),
  DOWNLOADING("Downloading"),
  PAUSED("Paused"),
  VERIFYING("Verifying"),
  DOWNLOADED("Downloaded"),
  CORRUPTED("Corrupted"),
  FAILED("Download failed"),
}

data class ModelDownloadInfo(
  val state: ModelInstallStatus = ModelInstallStatus.NOT_DOWNLOADED,
  val downloadedBytes: Long = 0L,
  val totalBytes: Long = 0L,
  val speedBytesPerSec: Long = 0L,
  val errorMessage: String? = null,
  val localPath: String? = null,
) {
  val progressFraction: Float
    get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

enum class CompatibilityLevel(val label: String) {
  COMPATIBLE("Compatible"),
  WARNING("Tight fit"),
  UNSUITABLE("Not recommended"),
}

data class ModelCompatibility(
  val level: CompatibilityLevel,
  val reason: String,
  val recommendedModelId: String? = null,
)

data class DeviceCapabilities(
  val totalRamBytes: Long = 0L,
  val availableRamBytes: Long = 0L,
  val totalStorageBytes: Long = 0L,
  val availableStorageBytes: Long = 0L,
  val supportedAbis: List<String> = emptyList(),
  val primaryAbi: String = "arm64-v8a",
  val androidSdkInt: Int = 24,
  val gpuHintAvailable: Boolean = false,
)

data class AiModelDescriptor(
  val id: String,
  val name: String,
  val family: String,
  val parameterSize: String,
  val quantization: String,
  val fileName: String,
  val downloadUrl: String,
  val sourceRepo: String,
  val expectedSizeBytes: Long,
  val contextWindowTokens: Int,
  val recommendedRamGb: Int,
  val minRamGb: Int,
  val capabilities: List<String>,
  val description: String,
  val supportsGpu: Boolean = true,
  val supportsVision: Boolean = false,
  val licenseNote: String = "Open weights · Hugging Face",
) {
  val estimatedStorageMb: Int
    get() = (expectedSizeBytes / (1024L * 1024L)).toInt()
}

data class InferenceConfig(
  val temperature: Float = 0.5f,
  val maxOutputTokens: Int = 1024,
  val contextLength: Int = 4096,
  val topK: Int = 24,
  val topP: Float = 0.88f,
  val preferGpu: Boolean = true,
  val systemInstruction: String = "You are Seetal, a concise, accurate AI assistant on Android. Always answer the exact question directly.",
  val memoryContext: String = "",
  val forceFreshSession: Boolean = false,
)

data class AppSettings(
  val themeMode: ThemeMode = ThemeMode.LIGHT,
  val language: String = "English",
  val defaultModelId: String = "gemma-4-e2b-it",
  val preferOfflineMode: Boolean = true,
  val autoCacheAssets: Boolean = true,
  val saveChatHistory: Boolean = true,
  val stripAttachmentMetadata: Boolean = true,
  val sendWithEnter: Boolean = true,
  val showTimestamps: Boolean = true,
  val temperature: Float = 0.5f,
  val maxOutputTokens: Int = 1024,
  val contextLength: Int = 4096,
  val preferGpuBackend: Boolean = true,
  val longTermMemoryEnabled: Boolean = true,
  val autoDeleteDays: Int = 7,
  val onlineQuickFactsEnabled: Boolean = true,
)

data class StorageStats(
  val conversationCount: Int = 0,
  val messageCount: Int = 0,
  val attachmentCount: Int = 0,
  val memoryCount: Int = 0,
  val databaseSizeBytes: Long = 0L,
  val attachmentCacheBytes: Long = 0L,
  val modelsStorageBytes: Long = 0L,
)

data class StorageBreakdown(
  val modelsBytes: Long = 0L,
  val downloadedModelCount: Int = 0,
  val databaseBytes: Long = 0L,
  val imageFilesBytes: Long = 0L,
  val imageCount: Int = 0,
  val documentFilesBytes: Long = 0L,
  val documentCount: Int = 0,
  val emailAttachmentsBytes: Long = 0L,
  val tempCacheBytes: Long = 0L,
  val conversationCount: Int = 0,
  val messageCount: Int = 0,
  val memoryCount: Int = 0,
  val savedToolResultCount: Int = 0,
  val emailDraftCount: Int = 0,
  val deviceAvailableBytes: Long = 0L,
  val deviceTotalBytes: Long = 0L,
) {
  val totalAppBytes: Long
    get() = modelsBytes + databaseBytes + imageFilesBytes + documentFilesBytes + emailAttachmentsBytes + tempCacheBytes
}

enum class AppRoute(val route: String, val label: String) {
  HOME("home", "New Chat"),
  CHAT("chat", "Chat"),
  SEARCH("search", "Search Chats"),
  TOOLS("tools", "AI Tools"),
  IMAGES("images", "Images"),
  DOCUMENTS("documents", "Documents"),
  EMAIL("email", "Email Assistant"),
  MEMORY("memory", "Memory"),
  MODELS("models", "AI Models"),
  SETTINGS("settings", "Settings"),
  STORAGE("storage", "Storage Management"),
  PRIVACY("privacy", "Privacy & Security"),
}

data class PromptSuggestion(
  val id: String,
  val title: String,
  val subtitle: String,
  val templatePrompt: String,
  val targetWorkspace: WorkspaceTag = WorkspaceTag.GENERAL,
)
