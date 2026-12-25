package com.example.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class MessageWithAttachments(
  @Embedded val message: MessageEntity,
  @Relation(
    parentColumn = "id",
    entityColumn = "messageId",
  )
  val attachments: List<AttachmentEntity>,
)

data class SearchMessageHit(
  val conversationId: String,
  val conversationTitle: String,
  val workspaceTag: String,
  val isArchived: Boolean,
  val messageId: String,
  val role: String,
  val content: String,
  val timestamp: Long,
)

data class ImageWithConversation(
  @Embedded val attachment: AttachmentEntity,
  val conversationTitle: String,
)

data class DocumentWithConversation(
  @Embedded val document: DocumentEntity,
  val conversationTitle: String?,
)

@Dao
interface ChatDao {
  // --- Conversations ---
  @Query("SELECT * FROM conversations WHERE isArchived = 0 ORDER BY isPinned DESC, updatedAt DESC")
  fun observeConversations(): Flow<List<ConversationEntity>>

  @Query("SELECT * FROM conversations WHERE isArchived = 1 ORDER BY updatedAt DESC")
  fun observeArchivedConversations(): Flow<List<ConversationEntity>>

  @Query("SELECT * FROM conversations WHERE isArchived = 0 ORDER BY isPinned DESC, LOWER(title) ASC")
  fun observeConversationsAlphabetical(): Flow<List<ConversationEntity>>

  @Query("SELECT * FROM conversations WHERE isArchived = 0 AND workspaceTag = :tag ORDER BY isPinned DESC, updatedAt DESC")
  fun observeConversationsByWorkspace(tag: String): Flow<List<ConversationEntity>>

  @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
  fun observeConversation(id: String): Flow<ConversationEntity?>

  @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
  suspend fun getConversationById(id: String): ConversationEntity?

  @Query("SELECT * FROM conversations ORDER BY isPinned DESC, updatedAt DESC")
  suspend fun getAllConversationsSnapshot(): List<ConversationEntity>

  @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
  suspend fun getConversationIdsForExport(): List<ConversationEntity>

  @Query(
    """
    SELECT DISTINCT c.* FROM conversations c
    LEFT JOIN messages m ON m.conversationId = c.id
    WHERE (c.isArchived = :includeArchived OR :includeArchived = 1)
      AND (
        LOWER(c.title) LIKE '%' || LOWER(:query) || '%'
        OR LOWER(c.previewText) LIKE '%' || LOWER(:query) || '%'
        OR LOWER(m.content) LIKE '%' || LOWER(:query) || '%'
      )
    ORDER BY c.isPinned DESC, c.updatedAt DESC
    """
  )
  fun searchConversations(query: String, includeArchived: Int = 1): Flow<List<ConversationEntity>>

  @Query(
    """
    SELECT c.id AS conversationId,
           c.title AS conversationTitle,
           c.workspaceTag AS workspaceTag,
           c.isArchived AS isArchived,
           m.id AS messageId,
           m.role AS role,
           m.content AS content,
           m.timestamp AS timestamp
    FROM messages m
    INNER JOIN conversations c ON c.id = m.conversationId
    WHERE LOWER(m.content) LIKE '%' || LOWER(:query) || '%'
    ORDER BY m.timestamp DESC
    LIMIT 100
    """
  )
  fun searchMessageHits(query: String): Flow<List<SearchMessageHit>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertConversation(entity: ConversationEntity)

  @Query("UPDATE conversations SET title = :title, updatedAt = :updatedAt WHERE id = :id")
  suspend fun renameConversation(id: String, title: String, updatedAt: Long)

  @Query("UPDATE conversations SET isPinned = :pinned WHERE id = :id")
  suspend fun setConversationPinned(id: String, pinned: Boolean)

  @Query("UPDATE conversations SET isArchived = :archived, isPinned = CASE WHEN :archived = 1 THEN 0 ELSE isPinned END WHERE id = :id")
  suspend fun setConversationArchived(id: String, archived: Boolean)

  @Query("UPDATE conversations SET summary = :summary WHERE id = :id")
  suspend fun updateConversationSummary(id: String, summary: String)

  @Query(
    """
    UPDATE conversations
    SET updatedAt = :updatedAt,
        messageCount = :messageCount,
        previewText = :previewText
    WHERE id = :id
    """
  )
  suspend fun updateConversationMeta(
    id: String,
    updatedAt: Long,
    messageCount: Int,
    previewText: String,
  )

  @Query("DELETE FROM conversations WHERE id = :id")
  suspend fun deleteConversationById(id: String)

  @Query("DELETE FROM conversations")
  suspend fun deleteAllConversations()

  @Query("SELECT * FROM conversations WHERE updatedAt < :cutoffMs")
  suspend fun getConversationsOlderThan(cutoffMs: Long): List<ConversationEntity>

  // --- Messages (with pagination support for long conversations) ---
  @Transaction
  @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC")
  fun observeMessagesForConversation(conversationId: String): Flow<List<MessageWithAttachments>>

  @Transaction
  @Query(
    """
    SELECT * FROM (
      SELECT * FROM messages
      WHERE conversationId = :conversationId
      ORDER BY timestamp DESC
      LIMIT :limit
    ) ORDER BY timestamp ASC
    """
  )
  fun observeRecentMessagesForConversation(
    conversationId: String,
    limit: Int,
  ): Flow<List<MessageWithAttachments>>

  @Transaction
  @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC")
  suspend fun getMessagesForConversation(conversationId: String): List<MessageWithAttachments>

  @Query("SELECT * FROM messages WHERE id = :messageId LIMIT 1")
  suspend fun getMessageById(messageId: String): MessageEntity?

  @Query("SELECT * FROM messages WHERE status = :status")
  suspend fun getMessagesByStatus(status: String): List<MessageEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertMessage(entity: MessageEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAttachments(entities: List<AttachmentEntity>)

  @Query("DELETE FROM messages WHERE id = :messageId")
  suspend fun deleteMessageById(messageId: String)

  @Query("DELETE FROM messages WHERE conversationId = :conversationId AND timestamp > :afterTimestamp")
  suspend fun deleteMessagesAfter(conversationId: String, afterTimestamp: Long)

  @Query("SELECT COUNT(*) FROM messages WHERE conversationId = :conversationId")
  suspend fun countMessagesInConversation(conversationId: String): Int

  @Query("SELECT COUNT(*) FROM messages WHERE conversationId = :conversationId")
  fun observeMessageCountForConversation(conversationId: String): Flow<Int>

  // --- Attachments ---
  @Query("SELECT * FROM attachments ORDER BY addedAt DESC")
  fun observeAllAttachments(): Flow<List<AttachmentEntity>>

  @Query("SELECT * FROM attachments WHERE type = :type ORDER BY addedAt DESC")
  fun observeAttachmentsByType(type: String): Flow<List<AttachmentEntity>>

  @Query(
    """
    SELECT a.*, c.title AS conversationTitle
    FROM attachments a
    INNER JOIN conversations c ON c.id = a.conversationId
    WHERE a.type = 'IMAGE'
    ORDER BY a.addedAt DESC
    """
  )
  fun observeImageLibrary(): Flow<List<ImageWithConversation>>

  @Query(
    """
    SELECT a.*, c.title AS conversationTitle
    FROM attachments a
    INNER JOIN conversations c ON c.id = a.conversationId
    WHERE a.type = 'IMAGE'
      AND (
        LOWER(a.name) LIKE '%' || LOWER(:query) || '%'
        OR LOWER(a.ocrText) LIKE '%' || LOWER(:query) || '%'
        OR LOWER(c.title) LIKE '%' || LOWER(:query) || '%'
      )
    ORDER BY a.addedAt DESC
    """
  )
  fun searchImageLibrary(query: String): Flow<List<ImageWithConversation>>

  @Query("SELECT * FROM attachments WHERE id = :id LIMIT 1")
  suspend fun getAttachmentById(id: String): AttachmentEntity?

  @Query("UPDATE attachments SET ocrText = :ocrText, ocrLanguage = :ocrLanguage WHERE id = :id")
  suspend fun updateAttachmentOcr(id: String, ocrText: String, ocrLanguage: String)

  @Query("DELETE FROM attachments WHERE id = :id")
  suspend fun deleteAttachmentById(id: String)

  @Query("SELECT * FROM attachments WHERE conversationId = :conversationId")
  suspend fun getAttachmentsForConversation(conversationId: String): List<AttachmentEntity>

  @Query("SELECT * FROM attachments WHERE addedAt < :cutoffMs")
  suspend fun getAttachmentsOlderThan(cutoffMs: Long): List<AttachmentEntity>

  @Query("SELECT * FROM attachments")
  suspend fun getAllAttachmentsSnapshot(): List<AttachmentEntity>

  // --- Storage Stats ---
  @Query("SELECT COUNT(*) FROM conversations")
  fun observeConversationCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM messages")
  fun observeMessageCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM attachments")
  fun observeAttachmentCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM memory_entries")
  fun observeMemoryCount(): Flow<Int>

  // --- Long-Term Local Memory ---
  @Query("SELECT * FROM memory_entries ORDER BY isEnabled DESC, updatedAt DESC")
  fun observeMemoryEntries(): Flow<List<MemoryEntryEntity>>

  @Query("SELECT * FROM memory_entries WHERE isEnabled = 1 ORDER BY updatedAt DESC")
  suspend fun getEnabledMemoryEntries(): List<MemoryEntryEntity>

  @Query("SELECT * FROM memory_entries ORDER BY updatedAt DESC")
  suspend fun observeAllMemorySnapshot(): List<MemoryEntryEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertMemoryEntry(entity: MemoryEntryEntity)

  @Query("UPDATE memory_entries SET isEnabled = :enabled, updatedAt = :updatedAt WHERE id = :id")
  suspend fun setMemoryEntryEnabled(id: String, enabled: Boolean, updatedAt: Long)

  @Query("DELETE FROM memory_entries WHERE id = :id")
  suspend fun deleteMemoryEntryById(id: String)

  @Query("DELETE FROM memory_entries")
  suspend fun deleteAllMemoryEntries()

  // --- Search History ---
  @Query("SELECT * FROM search_history ORDER BY searchedAt DESC LIMIT 12")
  fun observeSearchHistory(): Flow<List<SearchHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSearchHistory(entity: SearchHistoryEntity)

  @Query("DELETE FROM search_history")
  suspend fun clearSearchHistory()

  @Query("DELETE FROM search_history WHERE searchedAt < :cutoffMs")
  suspend fun deleteSearchHistoryOlderThan(cutoffMs: Long)

  // --- Documents & Local Retrieval Chunks ---
  @Query(
    """
    SELECT d.*, c.title AS conversationTitle
    FROM documents d
    LEFT JOIN conversations c ON c.id = d.conversationId
    ORDER BY d.updatedAt DESC
    """
  )
  fun observeDocuments(): Flow<List<DocumentWithConversation>>

  @Query(
    """
    SELECT DISTINCT d.*, c.title AS conversationTitle
    FROM documents d
    LEFT JOIN conversations c ON c.id = d.conversationId
    LEFT JOIN document_chunks ch ON ch.documentId = d.id
    WHERE LOWER(d.fileName) LIKE '%' || LOWER(:query) || '%'
       OR LOWER(d.title) LIKE '%' || LOWER(:query) || '%'
       OR LOWER(d.author) LIKE '%' || LOWER(:query) || '%'
       OR LOWER(d.previewText) LIKE '%' || LOWER(:query) || '%'
       OR LOWER(ch.content) LIKE '%' || LOWER(:query) || '%'
    ORDER BY d.updatedAt DESC
    """
  )
  fun searchDocuments(query: String): Flow<List<DocumentWithConversation>>

  @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
  fun observeDocumentById(id: String): Flow<DocumentEntity?>

  @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
  suspend fun getDocumentById(id: String): DocumentEntity?

  @Query("SELECT * FROM documents WHERE attachmentId = :attachmentId LIMIT 1")
  suspend fun getDocumentByAttachmentId(attachmentId: String): DocumentEntity?

  @Query("SELECT * FROM documents WHERE conversationId = :conversationId ORDER BY updatedAt DESC")
  suspend fun getDocumentsForConversation(conversationId: String): List<DocumentEntity>

  @Query("SELECT * FROM documents WHERE attachmentId IN (:attachmentIds)")
  suspend fun getDocumentsByAttachmentIds(attachmentIds: List<String>): List<DocumentEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertDocument(entity: DocumentEntity)

  @Query("UPDATE documents SET conversationId = :conversationId, updatedAt = :updatedAt WHERE id = :id")
  suspend fun assignDocumentConversation(id: String, conversationId: String, updatedAt: Long)

  @Query("UPDATE documents SET summaryText = :summaryText, updatedAt = :updatedAt WHERE id = :id")
  suspend fun updateDocumentSummary(id: String, summaryText: String, updatedAt: Long)

  @Query("DELETE FROM documents WHERE id = :id")
  suspend fun deleteDocumentById(id: String)

  @Query("DELETE FROM documents")
  suspend fun deleteAllDocuments()

  @Query("SELECT * FROM documents WHERE updatedAt < :cutoffMs")
  suspend fun getDocumentsOlderThan(cutoffMs: Long): List<DocumentEntity>

  @Query("SELECT * FROM documents")
  suspend fun getAllDocumentsSnapshot(): List<DocumentEntity>

  @Query("SELECT COUNT(*) FROM documents")
  fun observeDocumentCount(): Flow<Int>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertDocumentChunks(chunks: List<DocumentChunkEntity>)

  @Query("DELETE FROM document_chunks WHERE documentId = :documentId")
  suspend fun deleteChunksForDocument(documentId: String)

  @Query("SELECT * FROM document_chunks WHERE documentId = :documentId ORDER BY chunkIndex ASC")
  suspend fun getChunksForDocument(documentId: String): List<DocumentChunkEntity>

  @Query(
    """
    SELECT * FROM document_chunks
    WHERE documentId = :documentId
    ORDER BY chunkIndex ASC
    LIMIT :limit OFFSET :offset
    """
  )
  suspend fun getChunksPageForDocument(documentId: String, limit: Int, offset: Int): List<DocumentChunkEntity>

  @Query(
    """
    SELECT * FROM document_chunks
    WHERE documentId IN (:documentIds)
    ORDER BY documentId ASC, chunkIndex ASC
    """
  )
  suspend fun getChunksForDocuments(documentIds: List<String>): List<DocumentChunkEntity>

  @Query(
    """
    SELECT * FROM document_chunks
    WHERE documentId = :documentId
      AND (
        LOWER(content) LIKE '%' || LOWER(:query) || '%'
        OR LOWER(sectionTitle) LIKE '%' || LOWER(:query) || '%'
      )
    ORDER BY pageNumber ASC, chunkIndex ASC
    LIMIT 100
    """
  )
  suspend fun searchChunksInDocument(documentId: String, query: String): List<DocumentChunkEntity>

  // --- Email Drafts & Metadata-only Activity Log ---
  @Query("SELECT * FROM email_drafts ORDER BY updatedAt DESC")
  fun observeEmailDrafts(): Flow<List<EmailDraftEntity>>

  @Query(
    """
    SELECT * FROM email_drafts
    WHERE LOWER(title) LIKE '%' || LOWER(:query) || '%'
       OR LOWER(subject) LIKE '%' || LOWER(:query) || '%'
       OR LOWER(toAddresses) LIKE '%' || LOWER(:query) || '%'
       OR LOWER(body) LIKE '%' || LOWER(:query) || '%'
    ORDER BY updatedAt DESC
    """
  )
  fun searchEmailDrafts(query: String): Flow<List<EmailDraftEntity>>

  @Query("SELECT * FROM email_drafts WHERE id = :id LIMIT 1")
  suspend fun getEmailDraftById(id: String): EmailDraftEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertEmailDraft(entity: EmailDraftEntity)

  @Query("UPDATE email_drafts SET title = :title, updatedAt = :updatedAt WHERE id = :id")
  suspend fun renameEmailDraft(id: String, title: String, updatedAt: Long)

  @Query("DELETE FROM email_drafts WHERE id = :id")
  suspend fun deleteEmailDraftById(id: String)

  @Query("SELECT * FROM email_activity ORDER BY timestamp DESC LIMIT 120")
  fun observeEmailActivity(): Flow<List<EmailActivityEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertEmailActivity(entity: EmailActivityEntity)

  @Query("DELETE FROM email_activity")
  suspend fun clearEmailActivity()

  // --- Saved AI Tool Results (Part 7) ---
  @Query("SELECT * FROM tool_results ORDER BY updatedAt DESC")
  fun observeToolResults(): Flow<List<ToolResultEntity>>

  @Query(
    """
    SELECT * FROM tool_results
    WHERE LOWER(title) LIKE '%' || LOWER(:query) || '%'
       OR LOWER(inputText) LIKE '%' || LOWER(:query) || '%'
       OR LOWER(outputText) LIKE '%' || LOWER(:query) || '%'
       OR LOWER(toolId) LIKE '%' || LOWER(:query) || '%'
    ORDER BY updatedAt DESC
    """
  )
  fun searchToolResults(query: String): Flow<List<ToolResultEntity>>

  @Query("SELECT * FROM tool_results WHERE toolId = :toolId ORDER BY updatedAt DESC")
  fun observeToolResultsByTool(toolId: String): Flow<List<ToolResultEntity>>

  @Query("SELECT * FROM tool_results WHERE id = :id LIMIT 1")
  suspend fun getToolResultById(id: String): ToolResultEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertToolResult(entity: ToolResultEntity)

  @Query("UPDATE tool_results SET title = :title, updatedAt = :updatedAt WHERE id = :id")
  suspend fun renameToolResult(id: String, title: String, updatedAt: Long)

  @Query("DELETE FROM tool_results WHERE id = :id")
  suspend fun deleteToolResultById(id: String)

  @Query("DELETE FROM tool_results")
  suspend fun clearToolResults()
}
