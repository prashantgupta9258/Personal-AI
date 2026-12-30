package com.example.data.storage

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.AttachmentEntity
import com.example.data.local.ChatDao
import com.example.data.local.ConversationEntity
import com.example.data.local.DocumentChunkEntity
import com.example.data.local.DocumentEntity
import com.example.data.local.MemoryEntryEntity
import com.example.data.local.MessageEntity
import com.example.data.local.MessageWithAttachments
import com.example.data.local.SearchHistoryEntity
import com.example.data.email.EmailActivityItem
import com.example.data.email.EmailActivityType
import com.example.data.email.EmailAttachmentRef
import com.example.data.email.EmailDraft
import com.example.data.email.EmailDraftStatus
import com.example.data.email.EmailReplyType
import com.example.data.email.EmailTone
import com.example.data.email.EmailToolMode
import com.example.data.local.EmailActivityEntity
import com.example.data.local.EmailDraftEntity
import com.example.data.local.ToolResultEntity
import com.example.data.tools.AiToolId
import com.example.data.tools.SavedToolResult
import com.example.data.util.AttachmentUtils
import com.example.data.util.FormatUtils
import com.example.domain.model.Attachment
import com.example.domain.model.AttachmentType
import com.example.domain.model.ChatMessage
import com.example.domain.model.Conversation
import com.example.domain.model.ConversationSortOrder
import com.example.domain.model.DocumentChunk
import com.example.domain.model.DocumentFormat
import com.example.domain.model.DocumentLibraryItem
import com.example.domain.model.DocumentProcessingStatus
import com.example.domain.model.DocumentRecord
import com.example.domain.model.ImageLibraryItem
import com.example.domain.model.MemoryCategory
import com.example.domain.model.MemoryEntry
import com.example.domain.model.MessageRole
import com.example.domain.model.MessageStatus
import com.example.domain.model.SearchMessagePreview
import com.example.domain.model.StorageStats
import com.example.domain.model.WorkspaceTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class RoomChatStorageService(
  private val context: Context,
  private val dao: ChatDao,
) : ChatStorageService {

  override fun observeConversations(sortOrder: ConversationSortOrder): Flow<List<Conversation>> {
    val source = when (sortOrder) {
      ConversationSortOrder.RECENT -> dao.observeConversations()
      ConversationSortOrder.ALPHABETICAL -> dao.observeConversationsAlphabetical()
    }
    return source.map { list -> list.map { it.toDomain() } }
  }

  override fun observeArchivedConversations(): Flow<List<Conversation>> =
    dao.observeArchivedConversations().map { list -> list.map { it.toDomain() } }

  override fun observeConversationsByWorkspace(workspace: WorkspaceTag): Flow<List<Conversation>> =
    dao.observeConversationsByWorkspace(workspace.name).map { list -> list.map { it.toDomain() } }

  override fun observeConversation(conversationId: String): Flow<Conversation?> =
    dao.observeConversation(conversationId).map { it?.toDomain() }

  override fun searchConversations(query: String, includeArchived: Boolean): Flow<List<Conversation>> {
    val trimmed = query.trim()
    return if (trimmed.isEmpty()) {
      observeConversations(ConversationSortOrder.RECENT)
    } else {
      dao.searchConversations(trimmed, if (includeArchived) 1 else 0).map { list ->
        list.map { it.toDomain() }
      }
    }
  }

  override fun searchMessagePreviews(query: String): Flow<List<SearchMessagePreview>> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return flowOf(emptyList())
    return dao.searchMessageHits(trimmed).map { hits ->
      hits.map { hit ->
        SearchMessagePreview(
          conversationId = hit.conversationId,
          conversationTitle = hit.conversationTitle,
          workspaceTag = runCatching { WorkspaceTag.valueOf(hit.workspaceTag) }.getOrDefault(WorkspaceTag.GENERAL),
          isArchived = hit.isArchived,
          messageId = hit.messageId,
          role = runCatching { MessageRole.valueOf(hit.role) }.getOrDefault(MessageRole.USER),
          snippet = FormatUtils.extractSearchSnippet(hit.content, trimmed),
          timestamp = hit.timestamp,
        )
      }
    }
  }

  override fun observeMessages(conversationId: String): Flow<List<ChatMessage>> =
    dao.observeMessagesForConversation(conversationId).map { list ->
      list.map { it.toDomain() }
    }

  override fun observeRecentMessages(conversationId: String, limit: Int): Flow<List<ChatMessage>> =
    dao.observeRecentMessagesForConversation(conversationId, limit.coerceAtLeast(10)).map { list ->
      list.map { it.toDomain() }
    }

  override fun observeMessageCount(conversationId: String): Flow<Int> =
    dao.observeMessageCountForConversation(conversationId)

  override fun observeAttachments(type: AttachmentType?): Flow<List<Attachment>> {
    val source = if (type == null) dao.observeAllAttachments() else dao.observeAttachmentsByType(type.name)
    return source.map { list -> list.map { it.toDomain() } }
  }

  override fun observeImageLibrary(query: String): Flow<List<ImageLibraryItem>> {
    val trimmed = query.trim()
    val source = if (trimmed.isEmpty()) dao.observeImageLibrary() else dao.searchImageLibrary(trimmed)
    return source.map { list ->
      list.map { row ->
        ImageLibraryItem(
          attachment = row.attachment.toDomain(),
          conversationId = row.attachment.conversationId,
          conversationTitle = row.conversationTitle,
        )
      }
    }
  }

  override suspend fun updateAttachmentOcr(id: String, ocrText: String, ocrLanguage: String) {
    dao.updateAttachmentOcr(id = id, ocrText = ocrText, ocrLanguage = ocrLanguage)
  }

  override suspend fun deleteAttachment(id: String) = withContext(Dispatchers.IO) {
    val existing = dao.getAttachmentById(id) ?: return@withContext
    listOfNotNull(existing.uriString, existing.thumbnailUri, existing.processedUri).forEach { uriStr ->
      runCatching {
        val uri = android.net.Uri.parse(uriStr)
        if (uri.scheme == "file" && uri.path != null) {
          File(uri.path!!).delete()
        }
      }
    }
    dao.deleteAttachmentById(id)
  }

  override fun observeStorageStats(): Flow<StorageStats> =
    combine(
      dao.observeConversationCount(),
      dao.observeMessageCount(),
      dao.observeAttachmentCount(),
      dao.observeMemoryCount(),
    ) { convCount, msgCount, attCount, memCount ->
      val dbFile = context.getDatabasePath(AppDatabase.DB_NAME)
      val dbWal = context.getDatabasePath("${AppDatabase.DB_NAME}-wal")
      val dbShm = context.getDatabasePath("${AppDatabase.DB_NAME}-shm")
      val dbSize = listOf(dbFile, dbWal, dbShm).filter { it.exists() }.sumOf { it.length() }
      val cacheBytes = AttachmentUtils.calculateCacheSizeBytes(context) +
        com.example.data.documents.DocumentProcessor.calculateStorageBytes(context)
      val modelsDir = File(context.filesDir, "models")
      val modelsBytes = if (modelsDir.exists()) {
        modelsDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
      } else {
        0L
      }
      StorageStats(
        conversationCount = convCount,
        messageCount = msgCount,
        attachmentCount = attCount,
        memoryCount = memCount,
        databaseSizeBytes = dbSize,
        attachmentCacheBytes = cacheBytes,
        modelsStorageBytes = modelsBytes,
      )
    }.flowOn(Dispatchers.IO)

  // --- Documents & Local Retrieval Chunks ---
  override fun observeDocuments(query: String): Flow<List<DocumentLibraryItem>> {
    val trimmed = query.trim()
    val source = if (trimmed.isEmpty()) dao.observeDocuments() else dao.searchDocuments(trimmed)
    return source.map { list ->
      list.map { row ->
        DocumentLibraryItem(
          document = row.document.toDomain(),
          conversationTitle = row.conversationTitle.orEmpty(),
        )
      }
    }
  }

  override fun observeDocument(documentId: String): Flow<DocumentRecord?> =
    dao.observeDocumentById(documentId).map { it?.toDomain() }

  override suspend fun saveDocumentWithChunks(record: DocumentRecord, chunks: List<DocumentChunk>) {
    dao.upsertDocument(record.toEntity())
    dao.deleteChunksForDocument(record.id)
    if (chunks.isNotEmpty()) {
      dao.insertDocumentChunks(chunks.map { it.toEntity() })
    }
  }

  override suspend fun assignDocumentToConversation(documentId: String, conversationId: String) {
    dao.assignDocumentConversation(documentId, conversationId, System.currentTimeMillis())
  }

  override suspend fun updateDocumentSummary(documentId: String, summary: String) {
    dao.updateDocumentSummary(documentId, summary, System.currentTimeMillis())
  }

  override suspend fun getDocumentByAttachmentId(attachmentId: String): DocumentRecord? =
    dao.getDocumentByAttachmentId(attachmentId)?.toDomain()

  override suspend fun getDocumentsByAttachmentIds(attachmentIds: List<String>): List<DocumentRecord> {
    if (attachmentIds.isEmpty()) return emptyList()
    return dao.getDocumentsByAttachmentIds(attachmentIds).map { it.toDomain() }
  }

  override suspend fun getDocumentsForConversation(conversationId: String): List<DocumentRecord> =
    dao.getDocumentsForConversation(conversationId).map { it.toDomain() }

  override suspend fun getDocumentChunks(documentId: String): List<DocumentChunk> =
    dao.getChunksForDocument(documentId).map { it.toDomain() }

  override suspend fun getDocumentChunksPage(
    documentId: String,
    limit: Int,
    offset: Int,
  ): List<DocumentChunk> =
    dao.getChunksPageForDocument(documentId, limit, offset).map { it.toDomain() }

  override suspend fun getChunksForDocuments(documentIds: List<String>): Map<String, List<DocumentChunk>> {
    if (documentIds.isEmpty()) return emptyMap()
    return dao.getChunksForDocuments(documentIds)
      .map { it.toDomain() }
      .groupBy { it.documentId }
  }

  override suspend fun searchChunksInDocument(documentId: String, query: String): List<DocumentChunk> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return emptyList()
    return dao.searchChunksInDocument(documentId, trimmed).map { it.toDomain() }
  }

  override suspend fun deleteDocument(documentId: String) = withContext(Dispatchers.IO) {
    val existing = dao.getDocumentById(documentId) ?: return@withContext
    runCatching {
      val uri = android.net.Uri.parse(existing.uriString)
      if (uri.scheme == "file" && uri.path != null) {
        File(uri.path!!).delete()
      }
    }
    dao.deleteDocumentById(documentId)
    dao.deleteAttachmentById(existing.attachmentId)
  }

  // --- Search history ---
  override fun observeSearchHistory(): Flow<List<String>> =
    dao.observeSearchHistory().map { list -> list.map { it.query } }

  override suspend fun recordSearchQuery(query: String) {
    val cleaned = query.trim()
    if (cleaned.length < 2) return
    dao.upsertSearchHistory(SearchHistoryEntity(query = cleaned, searchedAt = System.currentTimeMillis()))
  }

  override suspend fun clearSearchHistory() {
    dao.clearSearchHistory()
  }

  // --- Long-term Memory ---
  override fun observeMemoryEntries(): Flow<List<MemoryEntry>> =
    dao.observeMemoryEntries().map { list -> list.map { it.toDomain() } }

  override suspend fun getEnabledMemoryEntries(): List<MemoryEntry> =
    dao.getEnabledMemoryEntries().map { it.toDomain() }

  override suspend fun saveMemoryEntry(entry: MemoryEntry) {
    dao.upsertMemoryEntry(entry.copy(updatedAt = System.currentTimeMillis()).toEntity())
  }

  override suspend fun setMemoryEntryEnabled(id: String, enabled: Boolean) {
    dao.setMemoryEntryEnabled(id, enabled, System.currentTimeMillis())
  }

  override suspend fun deleteMemoryEntry(id: String) {
    dao.deleteMemoryEntryById(id)
  }

  override suspend fun clearAllMemoryEntries() {
    dao.deleteAllMemoryEntries()
  }

  // --- Conversation Management ---
  override suspend fun createConversation(
    title: String,
    workspaceTag: WorkspaceTag,
  ): Conversation {
    val now = System.currentTimeMillis()
    val conv = Conversation(
      title = title.ifBlank { "New Chat" },
      workspaceTag = workspaceTag,
      createdAt = now,
      updatedAt = now,
      messageCount = 0,
      previewText = "",
    )
    dao.upsertConversation(conv.toEntity())
    return conv
  }

  override suspend fun renameConversation(conversationId: String, newTitle: String) {
    val cleaned = newTitle.trim().ifBlank { return }
    dao.renameConversation(
      id = conversationId,
      title = cleaned,
      updatedAt = System.currentTimeMillis(),
    )
  }

  override suspend fun setConversationPinned(conversationId: String, pinned: Boolean) {
    dao.setConversationPinned(conversationId, pinned)
  }

  override suspend fun setConversationArchived(conversationId: String, archived: Boolean) {
    dao.setConversationArchived(conversationId, archived)
  }

  override suspend fun duplicateConversation(conversationId: String): Conversation? {
    val original = dao.getConversationById(conversationId) ?: return null
    val now = System.currentTimeMillis()
    val newId = UUID.randomUUID().toString()
    val duplicated = original.copy(
      id = newId,
      title = "${original.title} (Copy)",
      createdAt = now,
      updatedAt = now,
      isPinned = false,
      isArchived = false,
    )
    dao.upsertConversation(duplicated)

    val messages = dao.getMessagesForConversation(conversationId)
    messages.forEach { msgWithAtt ->
      val newMsgId = UUID.randomUUID().toString()
      dao.upsertMessage(
        msgWithAtt.message.copy(
          id = newMsgId,
          conversationId = newId,
        )
      )
      if (msgWithAtt.attachments.isNotEmpty()) {
        dao.insertAttachments(
          msgWithAtt.attachments.map { att ->
            att.copy(
              id = UUID.randomUUID().toString(),
              messageId = newMsgId,
              conversationId = newId,
            )
          }
        )
      }
    }
    refreshConversationMetadata(newId)
    return dao.getConversationById(newId)?.toDomain()
  }

  override suspend fun deleteConversation(conversationId: String) = withContext(Dispatchers.IO) {
    val attachments = dao.getAttachmentsForConversation(conversationId)
    attachments.forEach { deleteLocalAttachmentFiles(it.uriString, it.thumbnailUri, it.processedUri) }
    val docs = dao.getDocumentsForConversation(conversationId)
    docs.forEach { doc ->
      deleteLocalFileUri(doc.uriString)
      dao.deleteDocumentById(doc.id)
    }
    dao.deleteConversationById(conversationId)
  }

  override suspend fun clearAllConversations() = withContext(Dispatchers.IO) {
    dao.getAllAttachmentsSnapshot().forEach {
      deleteLocalAttachmentFiles(it.uriString, it.thumbnailUri, it.processedUri)
    }
    dao.getAllDocumentsSnapshot().forEach { doc ->
      deleteLocalFileUri(doc.uriString)
    }
    dao.deleteAllDocuments()
    dao.deleteAllConversations()
    StorageInspector.compactDatabase(context)
  }

  // --- Messages ---
  override suspend fun saveMessage(message: ChatMessage) {
    dao.upsertMessage(message.toEntity())
    if (message.attachments.isNotEmpty()) {
      dao.insertAttachments(message.attachments.map { it.toEntity(message.id, message.conversationId) })
    }
    refreshConversationMetadata(message.conversationId)
  }

  override suspend fun updateMessage(message: ChatMessage) {
    dao.upsertMessage(message.toEntity())
    if (message.attachments.isNotEmpty()) {
      dao.insertAttachments(message.attachments.map { it.toEntity(message.id, message.conversationId) })
    }
    refreshConversationMetadata(message.conversationId)
  }

  override suspend fun finalizeOrphanedPendingMessages() = withContext(Dispatchers.IO) {
    val orphaned = dao.getMessagesByStatus(MessageStatus.PENDING.name)
    if (orphaned.isEmpty()) return@withContext
    val touchedConvs = LinkedHashSet<String>()
    for (entity in orphaned) {
      touchedConvs.add(entity.conversationId)
      if (entity.content.isBlank()) {
        dao.deleteMessageById(entity.id)
      } else {
        val balanced = com.example.data.reasoning.AnswerVerificationEngine.balanceOpenCodeFences(entity.content)
        dao.upsertMessage(
          entity.copy(
            content = balanced,
            status = MessageStatus.STOPPED.name,
          )
        )
      }
    }
    touchedConvs.forEach { refreshConversationMetadata(it) }
  }

  override suspend fun deleteMessage(messageId: String) {
    val existing = dao.getMessageById(messageId) ?: return
    dao.deleteMessageById(messageId)
    refreshConversationMetadata(existing.conversationId)
  }

  override suspend fun deleteMessagesAfter(conversationId: String, afterTimestamp: Long) {
    dao.deleteMessagesAfter(conversationId, afterTimestamp)
    refreshConversationMetadata(conversationId)
  }

  override suspend fun getMessages(conversationId: String): List<ChatMessage> =
    dao.getMessagesForConversation(conversationId).map { it.toDomain() }

  override suspend fun getConversation(conversationId: String): Conversation? =
    dao.getConversationById(conversationId)?.toDomain()

  // --- Export & Backup / Restore ---
  override suspend fun exportConversationJson(conversationId: String): String = withContext(Dispatchers.IO) {
    val conv = dao.getConversationById(conversationId) ?: return@withContext "{}"
    val root = JSONObject()
    root.put("app", "Personal AI")
    root.put("version", 2)
    root.put("exportedAt", System.currentTimeMillis())
    val conversationsArray = JSONArray().apply { put(serializeConversation(conv)) }
    root.put("conversations", conversationsArray)
    root.toString(2)
  }

  override suspend fun exportConversationTxt(conversationId: String): String = withContext(Dispatchers.IO) {
    val conv = dao.getConversationById(conversationId) ?: return@withContext ""
    buildConversationTxt(conv)
  }

  override suspend fun exportConversationsJson(): String = withContext(Dispatchers.IO) {
    val root = JSONObject()
    root.put("app", "Personal AI")
    root.put("version", 2)
    root.put("exportedAt", System.currentTimeMillis())

    val conversationsArray = JSONArray()
    dao.getConversationIdsForExport().forEach { conv ->
      conversationsArray.put(serializeConversation(conv))
    }
    root.put("conversations", conversationsArray)

    val memoriesArray = JSONArray()
    dao.observeAllMemorySnapshot().forEach { mem ->
      memoriesArray.put(
        JSONObject().apply {
          put("id", mem.id)
          put("title", mem.title)
          put("content", mem.content)
          put("category", mem.category)
          put("sourceConversationId", mem.sourceConversationId ?: JSONObject.NULL)
          put("isEnabled", mem.isEnabled)
          put("createdAt", mem.createdAt)
          put("updatedAt", mem.updatedAt)
        }
      )
    }
    root.put("memoryEntries", memoriesArray)
    root.toString(2)
  }

  override suspend fun exportConversationsTxt(): String = withContext(Dispatchers.IO) {
    val convs = dao.getConversationIdsForExport()
    buildString {
      append("Personal AI — Local Conversations Export\n")
      append("Total conversations: ${convs.size}\n")
      append("========================================\n\n")
      convs.forEach { conv ->
        append(buildConversationTxt(conv))
        append("\n----------------------------------------\n\n")
      }
    }
  }

  override suspend fun restoreBackupJson(json: String): Result<RestoreSummary> = withContext(Dispatchers.IO) {
    runCatching {
      val root = JSONObject(json)
      val convArray = root.optJSONArray("conversations") ?: JSONArray()
      var restoredConvs = 0
      var restoredMsgs = 0
      var restoredMems = 0

      for (i in 0 until convArray.length()) {
        val convObj = convArray.optJSONObject(i) ?: continue
        val convId = convObj.optString("id").ifBlank { UUID.randomUUID().toString() }
        val title = convObj.optString("title").ifBlank { "Restored Chat" }
        val workspace = convObj.optString("workspace").ifBlank { WorkspaceTag.GENERAL.name }
        val createdAt = convObj.optLong("createdAt", System.currentTimeMillis())
        val updatedAt = convObj.optLong("updatedAt", createdAt)
        val isPinned = convObj.optBoolean("isPinned", false)
        val isArchived = convObj.optBoolean("isArchived", false)
        val summary = convObj.optString("summary", "")

        dao.upsertConversation(
          ConversationEntity(
            id = convId,
            title = title,
            workspaceTag = workspace,
            createdAt = createdAt,
            updatedAt = updatedAt,
            messageCount = 0,
            previewText = "",
            isPinned = isPinned,
            isArchived = isArchived,
            summary = summary,
          )
        )
        restoredConvs++

        val msgArray = convObj.optJSONArray("messages") ?: JSONArray()
        for (j in 0 until msgArray.length()) {
          val msgObj = msgArray.optJSONObject(j) ?: continue
          val msgId = msgObj.optString("id").ifBlank { UUID.randomUUID().toString() }
          dao.upsertMessage(
            MessageEntity(
              id = msgId,
              conversationId = convId,
              role = msgObj.optString("role", MessageRole.USER.name),
              content = msgObj.optString("content", ""),
              timestamp = msgObj.optLong("timestamp", updatedAt),
              status = msgObj.optString("status", MessageStatus.SENT.name),
              errorDetails = msgObj.optString("errorDetails").ifBlank { null },
              isEdited = msgObj.optBoolean("isEdited", false),
            )
          )
          restoredMsgs++
        }
        refreshConversationMetadata(convId)
      }

      val memArray = root.optJSONArray("memoryEntries") ?: JSONArray()
      for (i in 0 until memArray.length()) {
        val memObj = memArray.optJSONObject(i) ?: continue
        val memId = memObj.optString("id").ifBlank { UUID.randomUUID().toString() }
        val title = memObj.optString("title").trim()
        val content = memObj.optString("content").trim()
        if (title.isEmpty() || content.isEmpty()) continue
        dao.upsertMemoryEntry(
          MemoryEntryEntity(
            id = memId,
            title = title,
            content = content,
            category = memObj.optString("category", MemoryCategory.FACT.name),
            sourceConversationId = memObj.optString("sourceConversationId").takeIf { it.isNotBlank() && it != "null" },
            isEnabled = memObj.optBoolean("isEnabled", true),
            createdAt = memObj.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = memObj.optLong("updatedAt", System.currentTimeMillis()),
          )
        )
        restoredMems++
      }

      RestoreSummary(
        conversationsRestored = restoredConvs,
        messagesRestored = restoredMsgs,
        memoriesRestored = restoredMems,
      )
    }
  }

  private suspend fun serializeConversation(conv: ConversationEntity): JSONObject {
    val convObj = JSONObject()
    convObj.put("id", conv.id)
    convObj.put("title", conv.title)
    convObj.put("workspace", conv.workspaceTag)
    convObj.put("createdAt", conv.createdAt)
    convObj.put("updatedAt", conv.updatedAt)
    convObj.put("isPinned", conv.isPinned)
    convObj.put("isArchived", conv.isArchived)
    convObj.put("summary", conv.summary)

    val messagesArray = JSONArray()
    dao.getMessagesForConversation(conv.id).forEach { msgWithAtt ->
      val m = msgWithAtt.message
      val msgObj = JSONObject()
      msgObj.put("id", m.id)
      msgObj.put("role", m.role)
      msgObj.put("content", m.content)
      msgObj.put("timestamp", m.timestamp)
      msgObj.put("status", m.status)
      msgObj.put("isEdited", m.isEdited)
      if (!m.errorDetails.isNullOrBlank()) {
        msgObj.put("errorDetails", m.errorDetails)
      }
      val attArray = JSONArray()
      msgWithAtt.attachments.forEach { att ->
        attArray.put(
          JSONObject().apply {
            put("name", att.name)
            put("mimeType", att.mimeType)
            put("type", att.type)
            put("sizeBytes", att.sizeBytes)
            put("width", att.width)
            put("height", att.height)
            if (att.ocrText.isNotBlank()) put("ocrText", att.ocrText)
            if (att.ocrLanguage.isNotBlank()) put("ocrLanguage", att.ocrLanguage)
          }
        )
      }
      msgObj.put("attachments", attArray)
      messagesArray.put(msgObj)
    }
    convObj.put("messages", messagesArray)
    return convObj
  }

  private suspend fun buildConversationTxt(conv: ConversationEntity): String = buildString {
    append("# ${conv.title}\n")
    append("Workspace: ${conv.workspaceTag} | Updated: ${FormatUtils.formatTimestamp(conv.updatedAt)}\n\n")
    dao.getMessagesForConversation(conv.id).forEach { item ->
      val m = item.message
      val label = if (m.role == MessageRole.USER.name) "You" else "Personal AI"
      append("[$label · ${FormatUtils.formatTimestamp(m.timestamp)}]\n")
      if (m.content.isNotBlank()) {
        append(m.content.trim()).append("\n")
      }
      if (item.attachments.isNotEmpty()) {
        append("Attachments: ${item.attachments.joinToString { it.name }}\n")
      }
      append("\n")
    }
  }

  private suspend fun refreshConversationMetadata(conversationId: String) {
    val count = dao.countMessagesInConversation(conversationId)
    val messages = dao.getMessagesForConversation(conversationId)
    val latest = messages.lastOrNull()?.message
    val preview = latest?.content?.replace("\n", " ")?.take(96).orEmpty()
    val updatedAt = latest?.timestamp ?: System.currentTimeMillis()
    dao.updateConversationMeta(
      id = conversationId,
      updatedAt = updatedAt,
      messageCount = count,
      previewText = preview.ifBlank {
        if (messages.lastOrNull()?.attachments?.isNotEmpty() == true) {
          "Attached ${messages.last().attachments.first().name}"
        } else {
          ""
        }
      },
    )
  }

  private fun ConversationEntity.toDomain() = Conversation(
    id = id,
    title = title,
    workspaceTag = runCatching { WorkspaceTag.valueOf(workspaceTag) }.getOrDefault(WorkspaceTag.GENERAL),
    createdAt = createdAt,
    updatedAt = updatedAt,
    messageCount = messageCount,
    previewText = previewText,
    isPinned = isPinned,
    isArchived = isArchived,
    summary = summary,
  )

  private fun Conversation.toEntity() = ConversationEntity(
    id = id,
    title = title,
    workspaceTag = workspaceTag.name,
    createdAt = createdAt,
    updatedAt = updatedAt,
    messageCount = messageCount,
    previewText = previewText,
    isPinned = isPinned,
    isArchived = isArchived,
    summary = summary,
  )

  private fun MessageWithAttachments.toDomain() = ChatMessage(
    id = message.id,
    conversationId = message.conversationId,
    role = runCatching { MessageRole.valueOf(message.role) }.getOrDefault(MessageRole.USER),
    content = message.content,
    timestamp = message.timestamp,
    status = runCatching { MessageStatus.valueOf(message.status) }.getOrDefault(MessageStatus.SENT),
    attachments = attachments.map { it.toDomain() },
    errorDetails = message.errorDetails,
    isEdited = message.isEdited,
  )

  private fun ChatMessage.toEntity() = MessageEntity(
    id = id,
    conversationId = conversationId,
    role = role.name,
    content = content,
    timestamp = timestamp,
    status = status.name,
    errorDetails = errorDetails,
    isEdited = isEdited,
  )

  private fun AttachmentEntity.toDomain() = Attachment(
    id = id,
    name = name,
    uriString = uriString,
    mimeType = mimeType,
    type = runCatching { AttachmentType.valueOf(type) }.getOrDefault(AttachmentType.DOCUMENT),
    sizeBytes = sizeBytes,
    addedAt = addedAt,
    thumbnailUri = thumbnailUri,
    processedUri = processedUri,
    width = width,
    height = height,
    ocrText = ocrText,
    ocrLanguage = ocrLanguage,
    isOptimized = isOptimized,
  )

  private fun Attachment.toEntity(messageId: String, conversationId: String) = AttachmentEntity(
    id = id,
    messageId = messageId,
    conversationId = conversationId,
    name = name,
    uriString = uriString,
    mimeType = mimeType,
    type = type.name,
    sizeBytes = sizeBytes,
    addedAt = addedAt,
    thumbnailUri = thumbnailUri,
    processedUri = processedUri,
    width = width,
    height = height,
    ocrText = ocrText,
    ocrLanguage = ocrLanguage,
    isOptimized = isOptimized,
  )

  private fun MemoryEntryEntity.toDomain() = MemoryEntry(
    id = id,
    title = title,
    content = content,
    category = runCatching { MemoryCategory.valueOf(category) }.getOrDefault(MemoryCategory.FACT),
    sourceConversationId = sourceConversationId,
    isEnabled = isEnabled,
    createdAt = createdAt,
    updatedAt = updatedAt,
  )

  private fun MemoryEntry.toEntity() = MemoryEntryEntity(
    id = id,
    title = title,
    content = content,
    category = category.name,
    sourceConversationId = sourceConversationId,
    isEnabled = isEnabled,
    createdAt = createdAt,
    updatedAt = updatedAt,
  )

  private fun DocumentEntity.toDomain(): DocumentRecord {
    val headers = runCatching {
      val arr = JSONArray(csvHeadersJson.ifBlank { "[]" })
      (0 until arr.length()).map { arr.optString(it) }
    }.getOrDefault(emptyList())
    return DocumentRecord(
      id = id,
      attachmentId = attachmentId,
      conversationId = conversationId,
      fileName = fileName,
      uriString = uriString,
      mimeType = mimeType,
      format = runCatching { DocumentFormat.valueOf(format) }.getOrDefault(DocumentFormat.TXT),
      sizeBytes = sizeBytes,
      pageCount = pageCount,
      wordCount = wordCount,
      chunkCount = chunkCount,
      rowCount = rowCount,
      author = author,
      title = title,
      subject = subject,
      status = runCatching { DocumentProcessingStatus.valueOf(status) }.getOrDefault(DocumentProcessingStatus.READY),
      errorMessage = errorMessage,
      isScanned = isScanned,
      usedOcr = usedOcr,
      previewText = previewText,
      summaryText = summaryText,
      csvHeaders = headers,
      createdAt = createdAt,
      updatedAt = updatedAt,
    )
  }

  private fun DocumentRecord.toEntity(): DocumentEntity {
    val headersJson = JSONArray().apply { csvHeaders.forEach { put(it) } }.toString()
    return DocumentEntity(
      id = id,
      attachmentId = attachmentId,
      conversationId = conversationId,
      fileName = fileName,
      uriString = uriString,
      mimeType = mimeType,
      format = format.name,
      sizeBytes = sizeBytes,
      pageCount = pageCount,
      wordCount = wordCount,
      chunkCount = chunkCount,
      rowCount = rowCount,
      author = author,
      title = title,
      subject = subject,
      status = status.name,
      errorMessage = errorMessage,
      isScanned = isScanned,
      usedOcr = usedOcr,
      previewText = previewText,
      summaryText = summaryText,
      csvHeadersJson = headersJson,
      createdAt = createdAt,
      updatedAt = updatedAt,
    )
  }

  private fun DocumentChunkEntity.toDomain() = DocumentChunk(
    id = id,
    documentId = documentId,
    chunkIndex = chunkIndex,
    pageNumber = pageNumber,
    sectionTitle = sectionTitle,
    content = content,
    tokenEstimate = tokenEstimate,
  )

  private fun DocumentChunk.toEntity() = DocumentChunkEntity(
    id = id,
    documentId = documentId,
    chunkIndex = chunkIndex,
    pageNumber = pageNumber,
    sectionTitle = sectionTitle,
    content = content,
    tokenEstimate = tokenEstimate,
  )

  override fun observeEmailDrafts(query: String): Flow<List<EmailDraft>> {
    val trimmed = query.trim()
    val source = if (trimmed.isEmpty()) dao.observeEmailDrafts() else dao.searchEmailDrafts(trimmed)
    return source.map { list -> list.map { it.toDomain() } }
  }

  override suspend fun getEmailDraftById(id: String): EmailDraft? =
    dao.getEmailDraftById(id)?.toDomain()

  override suspend fun saveEmailDraft(draft: EmailDraft) {
    dao.upsertEmailDraft(draft.copy(updatedAt = System.currentTimeMillis()).toEntity())
  }

  override suspend fun renameEmailDraft(id: String, newTitle: String) {
    val cleaned = newTitle.trim().ifBlank { return }
    dao.renameEmailDraft(id, cleaned, System.currentTimeMillis())
  }

  override suspend fun deleteEmailDraft(id: String) {
    dao.deleteEmailDraftById(id)
  }

  override fun observeEmailActivity(): Flow<List<EmailActivityItem>> =
    dao.observeEmailActivity().map { list -> list.map { it.toDomain() } }

  override suspend fun recordEmailActivity(item: EmailActivityItem) {
    dao.insertEmailActivity(item.toEntity())
  }

  override suspend fun clearEmailActivity() {
    dao.clearEmailActivity()
  }

  private fun EmailDraftEntity.toDomain(): EmailDraft {
    val parsedAttachments = runCatching {
      val arr = JSONArray(attachmentsJson.ifBlank { "[]" })
      (0 until arr.length()).mapNotNull { idx ->
        val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
        val uriStr = obj.optString("uriString")
        val name = obj.optString("name")
        if (uriStr.isBlank() || name.isBlank()) return@mapNotNull null
        EmailAttachmentRef(
          id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
          name = name,
          uriString = uriStr,
          mimeType = obj.optString("mimeType", "application/octet-stream"),
          sizeBytes = obj.optLong("sizeBytes", 0L),
        )
      }
    }.getOrDefault(emptyList())

    return EmailDraft(
      id = id,
      title = title,
      toAddresses = toAddresses,
      ccAddresses = ccAddresses,
      bccAddresses = bccAddresses,
      subject = subject,
      body = body,
      tone = runCatching { EmailTone.valueOf(tone) }.getOrDefault(EmailTone.PROFESSIONAL),
      language = language.ifBlank { "English" },
      mode = runCatching { EmailToolMode.valueOf(mode) }.getOrDefault(EmailToolMode.WRITE),
      replyType = replyType?.let { runCatching { EmailReplyType.valueOf(it) }.getOrNull() },
      sourceThreadId = sourceThreadId,
      sourceMessageId = sourceMessageId,
      sourceSnippet = sourceSnippet,
      attachments = parsedAttachments,
      status = runCatching { EmailDraftStatus.valueOf(status) }.getOrDefault(EmailDraftStatus.DRAFT),
      gmailDraftId = gmailDraftId,
      gmailMessageId = gmailMessageId,
      errorMessage = errorMessage,
      createdAt = createdAt,
      updatedAt = updatedAt,
      sentAt = sentAt,
    )
  }

  private fun EmailDraft.toEntity(): EmailDraftEntity {
    val arr = JSONArray().apply {
      attachments.forEach { att ->
        put(
          JSONObject().apply {
            put("id", att.id)
            put("name", att.name)
            put("uriString", att.uriString)
            put("mimeType", att.mimeType)
            put("sizeBytes", att.sizeBytes)
          }
        )
      }
    }
    return EmailDraftEntity(
      id = id,
      title = title.ifBlank { subject.ifBlank { "Untitled Draft" } },
      toAddresses = toAddresses,
      ccAddresses = ccAddresses,
      bccAddresses = bccAddresses,
      subject = subject,
      body = body,
      tone = tone.name,
      language = language.ifBlank { "English" },
      mode = mode.name,
      replyType = replyType?.name,
      sourceThreadId = sourceThreadId,
      sourceMessageId = sourceMessageId,
      sourceSnippet = sourceSnippet.take(500),
      attachmentsJson = arr.toString(),
      status = status.name,
      gmailDraftId = gmailDraftId,
      gmailMessageId = gmailMessageId,
      errorMessage = errorMessage,
      createdAt = createdAt,
      updatedAt = updatedAt,
      sentAt = sentAt,
    )
  }

  private fun EmailActivityEntity.toDomain() = EmailActivityItem(
    id = id,
    actionType = runCatching { EmailActivityType.valueOf(actionType) }.getOrDefault(EmailActivityType.DRAFT_SAVED),
    subject = subject,
    recipientSummary = recipientSummary,
    status = status,
    detailNote = detailNote,
    linkedDraftId = linkedDraftId,
    timestamp = timestamp,
  )

  private fun EmailActivityItem.toEntity() = EmailActivityEntity(
    id = id,
    actionType = actionType.name,
    subject = subject,
    recipientSummary = recipientSummary,
    status = status,
    detailNote = detailNote,
    linkedDraftId = linkedDraftId,
    timestamp = timestamp,
  )

  // --- Saved AI Tool Results (Part 7) ---
  override fun observeToolResults(query: String): Flow<List<SavedToolResult>> {
    val trimmed = query.trim()
    val source = if (trimmed.isEmpty()) dao.observeToolResults() else dao.searchToolResults(trimmed)
    return source.map { list -> list.map { it.toDomain() } }
  }

  override fun observeToolResultsByTool(toolId: AiToolId): Flow<List<SavedToolResult>> =
    dao.observeToolResultsByTool(toolId.name).map { list -> list.map { it.toDomain() } }

  override suspend fun getToolResultById(id: String): SavedToolResult? =
    dao.getToolResultById(id)?.toDomain()

  override suspend fun saveToolResult(result: SavedToolResult) {
    dao.upsertToolResult(result.toEntity())
  }

  override suspend fun renameToolResult(id: String, newTitle: String) {
    val cleaned = newTitle.trim().ifBlank { return }
    dao.renameToolResult(id, cleaned, System.currentTimeMillis())
  }

  override suspend fun deleteToolResult(id: String) {
    dao.deleteToolResultById(id)
  }

  override suspend fun clearToolResults() {
    dao.clearToolResults()
  }

  private fun ToolResultEntity.toDomain() = SavedToolResult(
    id = id,
    toolId = runCatching { AiToolId.valueOf(toolId) }.getOrDefault(AiToolId.GENERAL_KNOWLEDGE),
    title = title,
    inputText = inputText,
    outputText = outputText,
    verifiedNote = verifiedNote,
    optionsSummary = optionsSummary,
    linkedDocumentName = linkedDocumentName,
    createdAt = createdAt,
    updatedAt = updatedAt,
  )

  private fun SavedToolResult.toEntity() = ToolResultEntity(
    id = id,
    toolId = toolId.name,
    title = title.ifBlank { "${toolId.title} Result" },
    inputText = inputText,
    outputText = outputText,
    verifiedNote = verifiedNote,
    optionsSummary = optionsSummary,
    linkedDocumentName = linkedDocumentName,
    createdAt = createdAt,
    updatedAt = updatedAt,
  )

  override suspend fun purgeExpiredData(
    retentionDays: Int,
    nowMs: Long,
  ): AutoDeleteSummary = withContext(Dispatchers.IO) {
    if (retentionDays <= 0) return@withContext AutoDeleteSummary()
    val cutoffMs = nowMs - (retentionDays.toLong() * 86_400_000L)
    var reclaimedBytes = 0L

    // 1. Delete expired conversations along with their local media & linked documents
    val expiredConvs = dao.getConversationsOlderThan(cutoffMs)
    val deletedConvIds = HashSet<String>(expiredConvs.size)
    expiredConvs.forEach { conv ->
      deletedConvIds.add(conv.id)
      dao.getAttachmentsForConversation(conv.id).forEach { att ->
        reclaimedBytes += deleteLocalAttachmentFiles(att.uriString, att.thumbnailUri, att.processedUri)
      }
      dao.getDocumentsForConversation(conv.id).forEach { doc ->
        reclaimedBytes += deleteLocalFileUri(doc.uriString)
        dao.deleteDocumentById(doc.id)
      }
      dao.deleteConversationById(conv.id)
    }

    // 2. Delete any remaining expired documents / PDFs (including unattached ones)
    val expiredDocs = dao.getDocumentsOlderThan(cutoffMs)
    expiredDocs.forEach { doc ->
      reclaimedBytes += deleteLocalFileUri(doc.uriString)
      dao.deleteDocumentById(doc.id)
      dao.deleteAttachmentById(doc.attachmentId)
    }

    // 3. Delete any remaining expired photos / attachments inside still-active chats
    val expiredAtts = dao.getAttachmentsOlderThan(cutoffMs)
    expiredAtts.forEach { att ->
      reclaimedBytes += deleteLocalAttachmentFiles(att.uriString, att.thumbnailUri, att.processedUri)
      dao.deleteAttachmentById(att.id)
    }

    // 4. Trim old search history entries
    dao.deleteSearchHistoryOlderThan(cutoffMs)

    // 5. Remove any orphaned files on disk no longer referenced by Room
    val validPaths = HashSet<String>()
    dao.getAllAttachmentsSnapshot().forEach { att ->
      listOfNotNull(att.uriString, att.thumbnailUri, att.processedUri).forEach { uriStr ->
        resolveLocalFile(uriStr)?.let { file ->
          validPaths.add(file.absolutePath)
          runCatching { validPaths.add(file.canonicalPath) }
        }
      }
    }
    dao.getAllDocumentsSnapshot().forEach { doc ->
      resolveLocalFile(doc.uriString)?.let { file ->
        validPaths.add(file.absolutePath)
        runCatching { validPaths.add(file.canonicalPath) }
      }
    }
    val (orphanCount, orphanBytes) = StorageInspector.pruneOrphanedFiles(context, validPaths)
    reclaimedBytes += orphanBytes

    // 6. Remove expired temporary caches (24h+) and legacy LiteRT-LM disk cache without touching models
    reclaimedBytes += StorageInspector.clearExpiredTempFiles(
      context = context,
      maxAgeMs = 24L * 60L * 60L * 1000L,
      nowMs = nowMs,
    )

    val deletedImagesCount = expiredAtts.count { it.type == AttachmentType.IMAGE.name }
    val summary = AutoDeleteSummary(
      deletedConversations = expiredConvs.size,
      deletedImages = deletedImagesCount,
      deletedDocuments = expiredDocs.size,
      deletedOrphanFiles = orphanCount,
      reclaimedBytes = reclaimedBytes,
    )

    if (summary.totalDeletedItems > 0 || reclaimedBytes > 0L) {
      StorageInspector.compactDatabase(context)
    }

    summary
  }

  private fun resolveLocalFile(uriStr: String): File? {
    if (uriStr.isBlank()) return null
    return runCatching {
      val uri = android.net.Uri.parse(uriStr)
      if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
        File(uri.path!!)
      } else null
    }.getOrNull()
  }

  private fun deleteLocalFileUri(uriStr: String?): Long {
    if (uriStr.isNullOrBlank()) return 0L
    val file = resolveLocalFile(uriStr) ?: return 0L
    if (!file.exists()) return 0L
    val size = file.length()
    return if (runCatching { file.delete() }.getOrDefault(false)) size else 0L
  }

  private fun deleteLocalAttachmentFiles(vararg uris: String?): Long {
    var total = 0L
    uris.filterNotNull().distinct().forEach { uri ->
      total += deleteLocalFileUri(uri)
    }
    return total
  }
}
