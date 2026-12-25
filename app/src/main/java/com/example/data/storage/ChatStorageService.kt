package com.example.data.storage

import com.example.domain.model.Attachment
import com.example.domain.model.AttachmentType
import com.example.domain.model.ChatMessage
import com.example.domain.model.Conversation
import com.example.domain.model.ConversationSortOrder
import com.example.domain.model.DocumentChunk
import com.example.domain.model.DocumentLibraryItem
import com.example.domain.model.DocumentRecord
import com.example.domain.model.ImageLibraryItem
import com.example.domain.model.MemoryEntry
import com.example.domain.model.SearchMessagePreview
import com.example.domain.model.StorageStats
import com.example.data.email.EmailActivityItem
import com.example.data.email.EmailDraft
import com.example.data.tools.AiToolId
import com.example.data.tools.SavedToolResult
import com.example.domain.model.WorkspaceTag
import kotlinx.coroutines.flow.Flow

data class RestoreSummary(
  val conversationsRestored: Int,
  val messagesRestored: Int,
  val memoriesRestored: Int,
)

data class AutoDeleteSummary(
  val deletedConversations: Int = 0,
  val deletedImages: Int = 0,
  val deletedDocuments: Int = 0,
  val deletedOrphanFiles: Int = 0,
  val reclaimedBytes: Long = 0L,
) {
  val totalDeletedItems: Int
    get() = deletedConversations + deletedImages + deletedDocuments + deletedOrphanFiles
}

/**
 * Modular storage contract so the underlying persistence backend (Room SQLite)
 * can be swapped or upgraded without changing UI components or ViewModels.
 */
interface ChatStorageService {
  fun observeConversations(sortOrder: ConversationSortOrder = ConversationSortOrder.RECENT): Flow<List<Conversation>>
  fun observeArchivedConversations(): Flow<List<Conversation>>
  fun observeConversationsByWorkspace(workspace: WorkspaceTag): Flow<List<Conversation>>
  fun observeConversation(conversationId: String): Flow<Conversation?>
  fun searchConversations(query: String, includeArchived: Boolean = true): Flow<List<Conversation>>
  fun searchMessagePreviews(query: String): Flow<List<SearchMessagePreview>>

  fun observeMessages(conversationId: String): Flow<List<ChatMessage>>
  fun observeRecentMessages(conversationId: String, limit: Int): Flow<List<ChatMessage>>
  fun observeMessageCount(conversationId: String): Flow<Int>

  fun observeAttachments(type: AttachmentType? = null): Flow<List<Attachment>>
  fun observeImageLibrary(query: String = ""): Flow<List<ImageLibraryItem>>
  suspend fun updateAttachmentOcr(id: String, ocrText: String, ocrLanguage: String)
  suspend fun deleteAttachment(id: String)
  fun observeStorageStats(): Flow<StorageStats>

  // Documents & local retrieval chunks
  fun observeDocuments(query: String = ""): Flow<List<DocumentLibraryItem>>
  fun observeDocument(documentId: String): Flow<DocumentRecord?>
  suspend fun saveDocumentWithChunks(record: DocumentRecord, chunks: List<DocumentChunk>)
  suspend fun assignDocumentToConversation(documentId: String, conversationId: String)
  suspend fun updateDocumentSummary(documentId: String, summary: String)
  suspend fun getDocumentByAttachmentId(attachmentId: String): DocumentRecord?
  suspend fun getDocumentsByAttachmentIds(attachmentIds: List<String>): List<DocumentRecord>
  suspend fun getDocumentsForConversation(conversationId: String): List<DocumentRecord>
  suspend fun getDocumentChunks(documentId: String): List<DocumentChunk>
  suspend fun getDocumentChunksPage(documentId: String, limit: Int, offset: Int): List<DocumentChunk>
  suspend fun getChunksForDocuments(documentIds: List<String>): Map<String, List<DocumentChunk>>
  suspend fun searchChunksInDocument(documentId: String, query: String): List<DocumentChunk>
  suspend fun deleteDocument(documentId: String)

  // Search history
  fun observeSearchHistory(): Flow<List<String>>
  suspend fun recordSearchQuery(query: String)
  suspend fun clearSearchHistory()

  // Long-term user-approved local memory
  fun observeMemoryEntries(): Flow<List<MemoryEntry>>
  suspend fun getEnabledMemoryEntries(): List<MemoryEntry>
  suspend fun saveMemoryEntry(entry: MemoryEntry)
  suspend fun setMemoryEntryEnabled(id: String, enabled: Boolean)
  suspend fun deleteMemoryEntry(id: String)
  suspend fun clearAllMemoryEntries()

  // Conversation management
  suspend fun createConversation(
    title: String,
    workspaceTag: WorkspaceTag = WorkspaceTag.GENERAL,
  ): Conversation

  suspend fun renameConversation(conversationId: String, newTitle: String)
  suspend fun setConversationPinned(conversationId: String, pinned: Boolean)
  suspend fun setConversationArchived(conversationId: String, archived: Boolean)
  suspend fun duplicateConversation(conversationId: String): Conversation?
  suspend fun deleteConversation(conversationId: String)
  suspend fun clearAllConversations()

  // Messages
  suspend fun saveMessage(message: ChatMessage)
  suspend fun updateMessage(message: ChatMessage)
  suspend fun finalizeOrphanedPendingMessages()
  suspend fun deleteMessage(messageId: String)
  suspend fun deleteMessagesAfter(conversationId: String, afterTimestamp: Long)
  suspend fun getMessages(conversationId: String): List<ChatMessage>
  suspend fun getConversation(conversationId: String): Conversation?

  // Export & Backup / Restore
  suspend fun exportConversationJson(conversationId: String): String
  suspend fun exportConversationTxt(conversationId: String): String
  suspend fun exportConversationsJson(): String
  suspend fun exportConversationsTxt(): String
  suspend fun restoreBackupJson(json: String): Result<RestoreSummary>

  fun observeEmailDrafts(query: String = ""): Flow<List<EmailDraft>>
  suspend fun getEmailDraftById(id: String): EmailDraft?
  suspend fun saveEmailDraft(draft: EmailDraft)
  suspend fun renameEmailDraft(id: String, newTitle: String)
  suspend fun deleteEmailDraft(id: String)
  fun observeEmailActivity(): Flow<List<EmailActivityItem>>
  suspend fun recordEmailActivity(item: EmailActivityItem)
  suspend fun clearEmailActivity()

  // Saved AI tool results (Part 7)
  fun observeToolResults(query: String = ""): Flow<List<SavedToolResult>>
  fun observeToolResultsByTool(toolId: AiToolId): Flow<List<SavedToolResult>>
  suspend fun getToolResultById(id: String): SavedToolResult?
  suspend fun saveToolResult(result: SavedToolResult)
  suspend fun renameToolResult(id: String, newTitle: String)
  suspend fun deleteToolResult(id: String)
  suspend fun clearToolResults()

  // Storage optimization & retention cleanup
  suspend fun purgeExpiredData(
    retentionDays: Int,
    nowMs: Long = System.currentTimeMillis(),
  ): AutoDeleteSummary
}
