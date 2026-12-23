package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "conversations",
  indices = [
    Index("updatedAt"),
    Index("isPinned"),
    Index("isArchived"),
    Index("title"),
  ],
)
data class ConversationEntity(
  @PrimaryKey val id: String,
  val title: String,
  val workspaceTag: String,
  val createdAt: Long,
  val updatedAt: Long,
  val messageCount: Int,
  val previewText: String,
  val isPinned: Boolean = false,
  val isArchived: Boolean = false,
  val summary: String = "",
)

@Entity(
  tableName = "messages",
  foreignKeys = [
    ForeignKey(
      entity = ConversationEntity::class,
      parentColumns = ["id"],
      childColumns = ["conversationId"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [
    Index("conversationId"),
    Index("timestamp"),
    Index(value = ["conversationId", "timestamp"]),
  ],
)
data class MessageEntity(
  @PrimaryKey val id: String,
  val conversationId: String,
  val role: String,
  val content: String,
  val timestamp: Long,
  val status: String,
  val errorDetails: String?,
  val isEdited: Boolean,
)

@Entity(
  tableName = "attachments",
  foreignKeys = [
    ForeignKey(
      entity = MessageEntity::class,
      parentColumns = ["id"],
      childColumns = ["messageId"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [Index("messageId"), Index("conversationId")],
)
data class AttachmentEntity(
  @PrimaryKey val id: String,
  val messageId: String,
  val conversationId: String,
  val name: String,
  val uriString: String,
  val mimeType: String,
  val type: String,
  val sizeBytes: Long,
  val addedAt: Long,
  val thumbnailUri: String? = null,
  val processedUri: String? = null,
  val width: Int = 0,
  val height: Int = 0,
  val ocrText: String = "",
  val ocrLanguage: String = "",
  val isOptimized: Boolean = false,
)

@Entity(
  tableName = "memory_entries",
  indices = [Index("category"), Index("isEnabled"), Index("updatedAt")],
)
data class MemoryEntryEntity(
  @PrimaryKey val id: String,
  val title: String,
  val content: String,
  val category: String,
  val sourceConversationId: String?,
  val isEnabled: Boolean,
  val createdAt: Long,
  val updatedAt: Long,
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
  @PrimaryKey val query: String,
  val searchedAt: Long,
)

@Entity(
  tableName = "documents",
  indices = [
    Index("attachmentId"),
    Index("conversationId"),
    Index("updatedAt"),
    Index("fileName"),
    Index("format"),
  ],
)
data class DocumentEntity(
  @PrimaryKey val id: String,
  val attachmentId: String,
  val conversationId: String?,
  val fileName: String,
  val uriString: String,
  val mimeType: String,
  val format: String,
  val sizeBytes: Long,
  val pageCount: Int,
  val wordCount: Int,
  val chunkCount: Int,
  val rowCount: Int,
  val author: String,
  val title: String,
  val subject: String,
  val status: String,
  val errorMessage: String,
  val isScanned: Boolean,
  val usedOcr: Boolean,
  val previewText: String,
  val summaryText: String,
  val csvHeadersJson: String,
  val createdAt: Long,
  val updatedAt: Long,
)

@Entity(
  tableName = "document_chunks",
  foreignKeys = [
    ForeignKey(
      entity = DocumentEntity::class,
      parentColumns = ["id"],
      childColumns = ["documentId"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [
    Index("documentId"),
    Index(value = ["documentId", "chunkIndex"]),
    Index(value = ["documentId", "pageNumber"]),
  ],
)
data class DocumentChunkEntity(
  @PrimaryKey val id: String,
  val documentId: String,
  val chunkIndex: Int,
  val pageNumber: Int,
  val sectionTitle: String,
  val content: String,
  val tokenEstimate: Int,
)

@Entity(
  tableName = "email_drafts",
  indices = [
    Index("updatedAt"),
    Index("status"),
    Index("title"),
    Index("subject"),
  ],
)
data class EmailDraftEntity(
  @PrimaryKey val id: String,
  val title: String,
  val toAddresses: String,
  val ccAddresses: String,
  val bccAddresses: String,
  val subject: String,
  val body: String,
  val tone: String,
  val language: String,
  val mode: String,
  val replyType: String?,
  val sourceThreadId: String?,
  val sourceMessageId: String?,
  val sourceSnippet: String,
  val attachmentsJson: String,
  val status: String,
  val gmailDraftId: String?,
  val gmailMessageId: String?,
  val errorMessage: String,
  val createdAt: Long,
  val updatedAt: Long,
  val sentAt: Long?,
)

@Entity(
  tableName = "email_activity",
  indices = [
    Index("timestamp"),
    Index("actionType"),
    Index("linkedDraftId"),
  ],
)
data class EmailActivityEntity(
  @PrimaryKey val id: String,
  val actionType: String,
  val subject: String,
  val recipientSummary: String,
  val status: String,
  val detailNote: String,
  val linkedDraftId: String?,
  val timestamp: Long,
)

@Entity(
  tableName = "tool_results",
  indices = [
    Index("toolId"),
    Index("updatedAt"),
    Index("title"),
  ],
)
data class ToolResultEntity(
  @PrimaryKey val id: String,
  val toolId: String,
  val title: String,
  val inputText: String,
  val outputText: String,
  val verifiedNote: String,
  val optionsSummary: String,
  val linkedDocumentName: String,
  val createdAt: Long,
  val updatedAt: Long,
)
