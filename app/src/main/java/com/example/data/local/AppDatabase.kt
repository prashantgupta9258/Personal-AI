package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [
    ConversationEntity::class,
    MessageEntity::class,
    AttachmentEntity::class,
    MemoryEntryEntity::class,
    SearchHistoryEntity::class,
    DocumentEntity::class,
    DocumentChunkEntity::class,
    EmailDraftEntity::class,
    EmailActivityEntity::class,
    ToolResultEntity::class,
  ],
  version = 6,
  exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun chatDao(): ChatDao

  companion object {
    const val DB_NAME = "personal_ai_local.db"

    val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE conversations ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE conversations ADD COLUMN isArchived INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE conversations ADD COLUMN summary TEXT NOT NULL DEFAULT ''")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_conversations_updatedAt ON conversations(updatedAt)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_conversations_isPinned ON conversations(isPinned)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_conversations_isArchived ON conversations(isArchived)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_conversations_title ON conversations(title)")
        db.execSQL(
          "CREATE INDEX IF NOT EXISTS index_messages_conversationId_timestamp ON messages(conversationId, timestamp)"
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS memory_entries (
            id TEXT NOT NULL PRIMARY KEY,
            title TEXT NOT NULL,
            content TEXT NOT NULL,
            category TEXT NOT NULL,
            sourceConversationId TEXT,
            isEnabled INTEGER NOT NULL,
            createdAt INTEGER NOT NULL,
            updatedAt INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_entries_category ON memory_entries(category)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_entries_isEnabled ON memory_entries(isEnabled)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_entries_updatedAt ON memory_entries(updatedAt)")
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS search_history (
            query TEXT NOT NULL PRIMARY KEY,
            searchedAt INTEGER NOT NULL
          )
          """.trimIndent()
        )
      }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE attachments ADD COLUMN thumbnailUri TEXT")
        db.execSQL("ALTER TABLE attachments ADD COLUMN processedUri TEXT")
        db.execSQL("ALTER TABLE attachments ADD COLUMN width INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE attachments ADD COLUMN height INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE attachments ADD COLUMN ocrText TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE attachments ADD COLUMN ocrLanguage TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE attachments ADD COLUMN isOptimized INTEGER NOT NULL DEFAULT 0")
      }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS documents (
            id TEXT NOT NULL PRIMARY KEY,
            attachmentId TEXT NOT NULL,
            conversationId TEXT,
            fileName TEXT NOT NULL,
            uriString TEXT NOT NULL,
            mimeType TEXT NOT NULL,
            format TEXT NOT NULL,
            sizeBytes INTEGER NOT NULL,
            pageCount INTEGER NOT NULL,
            wordCount INTEGER NOT NULL,
            chunkCount INTEGER NOT NULL,
            rowCount INTEGER NOT NULL,
            author TEXT NOT NULL,
            title TEXT NOT NULL,
            subject TEXT NOT NULL,
            status TEXT NOT NULL,
            errorMessage TEXT NOT NULL,
            isScanned INTEGER NOT NULL,
            usedOcr INTEGER NOT NULL,
            previewText TEXT NOT NULL,
            summaryText TEXT NOT NULL,
            csvHeadersJson TEXT NOT NULL,
            createdAt INTEGER NOT NULL,
            updatedAt INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_documents_attachmentId ON documents(attachmentId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_documents_conversationId ON documents(conversationId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_documents_updatedAt ON documents(updatedAt)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_documents_fileName ON documents(fileName)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_documents_format ON documents(format)")
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS document_chunks (
            id TEXT NOT NULL PRIMARY KEY,
            documentId TEXT NOT NULL,
            chunkIndex INTEGER NOT NULL,
            pageNumber INTEGER NOT NULL,
            sectionTitle TEXT NOT NULL,
            content TEXT NOT NULL,
            tokenEstimate INTEGER NOT NULL,
            FOREIGN KEY(documentId) REFERENCES documents(id) ON DELETE CASCADE
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_document_chunks_documentId ON document_chunks(documentId)")
        db.execSQL(
          "CREATE INDEX IF NOT EXISTS index_document_chunks_documentId_chunkIndex ON document_chunks(documentId, chunkIndex)"
        )
        db.execSQL(
          "CREATE INDEX IF NOT EXISTS index_document_chunks_documentId_pageNumber ON document_chunks(documentId, pageNumber)"
        )
      }
    }

    val MIGRATION_4_5 = object : Migration(4, 5) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS email_drafts (
            id TEXT NOT NULL PRIMARY KEY,
            title TEXT NOT NULL,
            toAddresses TEXT NOT NULL,
            ccAddresses TEXT NOT NULL,
            bccAddresses TEXT NOT NULL,
            subject TEXT NOT NULL,
            body TEXT NOT NULL,
            tone TEXT NOT NULL,
            language TEXT NOT NULL,
            mode TEXT NOT NULL,
            replyType TEXT,
            sourceThreadId TEXT,
            sourceMessageId TEXT,
            sourceSnippet TEXT NOT NULL,
            attachmentsJson TEXT NOT NULL,
            status TEXT NOT NULL,
            gmailDraftId TEXT,
            gmailMessageId TEXT,
            errorMessage TEXT NOT NULL,
            createdAt INTEGER NOT NULL,
            updatedAt INTEGER NOT NULL,
            sentAt INTEGER
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_email_drafts_updatedAt ON email_drafts(updatedAt)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_email_drafts_status ON email_drafts(status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_email_drafts_title ON email_drafts(title)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_email_drafts_subject ON email_drafts(subject)")
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS email_activity (
            id TEXT NOT NULL PRIMARY KEY,
            actionType TEXT NOT NULL,
            subject TEXT NOT NULL,
            recipientSummary TEXT NOT NULL,
            status TEXT NOT NULL,
            detailNote TEXT NOT NULL,
            linkedDraftId TEXT,
            timestamp INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_email_activity_timestamp ON email_activity(timestamp)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_email_activity_actionType ON email_activity(actionType)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_email_activity_linkedDraftId ON email_activity(linkedDraftId)")
      }
    }

    val MIGRATION_5_6 = object : Migration(5, 6) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS tool_results (
            id TEXT NOT NULL PRIMARY KEY,
            toolId TEXT NOT NULL,
            title TEXT NOT NULL,
            inputText TEXT NOT NULL,
            outputText TEXT NOT NULL,
            verifiedNote TEXT NOT NULL,
            optionsSummary TEXT NOT NULL,
            linkedDocumentName TEXT NOT NULL,
            createdAt INTEGER NOT NULL,
            updatedAt INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_tool_results_toolId ON tool_results(toolId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_tool_results_updatedAt ON tool_results(updatedAt)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_tool_results_title ON tool_results(title)")
      }
    }

    @Volatile
    private var INSTANCE: AppDatabase? = null

    fun getInstance(context: Context): AppDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          AppDatabase::class.java,
          DB_NAME,
        )
          .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
          .build()
          .also { INSTANCE = it }
      }
    }
  }
}
