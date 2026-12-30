package com.example

import android.content.Context
import android.content.pm.PackageManager
import androidx.room.Room
import java.io.File
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.ConversationContextManager
import com.example.data.ai.DeviceCapabilityChecker
import com.example.data.ai.LiteRtLmEngine
import com.example.data.ai.LocalEngineRegistry
import com.example.data.ai.LocalInferenceEvent
import com.example.data.documents.CsvDocumentParser
import com.example.data.documents.DocumentChunker
import com.example.data.documents.DocumentParseException
import com.example.data.documents.DocumentRetriever
import com.example.data.documents.DocumentValidation
import com.example.data.documents.DocxDocumentParser
import com.example.data.documents.ParsedSection
import com.example.data.documents.PdfDocumentParser
import com.example.data.documents.TxtDocumentParser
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
import com.example.data.email.EmailTone
import com.example.data.email.EmailToolMode
import com.example.data.email.GmailApiClient
import com.example.data.email.GmailApiException
import com.example.data.local.AppDatabase
import com.example.data.storage.RoomChatStorageService
import com.example.data.storage.StorageInspector
import com.example.data.tools.AiToolCatalog
import com.example.data.tools.AiToolId
import com.example.data.tools.AiToolPromptBuilder
import com.example.data.tools.LocalMathEngine
import com.example.data.tools.SavedToolResult
import com.example.data.util.FormatUtils
import com.example.data.vision.ImageProcessor
import com.example.domain.model.Attachment
import com.example.domain.model.AttachmentType
import com.example.domain.model.ChatMessage
import com.example.domain.model.CompatibilityLevel
import com.example.domain.model.DeviceCapabilities
import com.example.domain.model.DocumentFormat
import com.example.domain.model.DocumentProcessingStatus
import com.example.domain.model.DocumentRecord
import com.example.domain.model.MemoryCategory
import com.example.domain.model.MemoryEntry
import com.example.domain.model.MessageRole
import com.example.domain.model.WorkspaceTag
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PersonalAiCoreTest {

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var storage: RoomChatStorageService

  @Before
  fun setup() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    storage = RoomChatStorageService(context, db.chatDao())
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun appName_matchesPersonalAi() {
    assertEquals("Personal AI", context.getString(R.string.app_name))
  }

  @Test
  fun storageService_persistsSearchRenamesExportsAndDeletes() = runTest {
    val conv = storage.createConversation("Draft", WorkspaceTag.DOCUMENT)
    val msg = ChatMessage(
      conversationId = conv.id,
      role = MessageRole.USER,
      content = "Summarize quarterly roadmap notes",
      attachments = listOf(
        Attachment(
          name = "roadmap.pdf",
          uriString = "file:///roadmap.pdf",
          mimeType = "application/pdf",
          type = AttachmentType.DOCUMENT,
          sizeBytes = 2048L,
        )
      ),
    )
    storage.saveMessage(msg)

    val found = storage.searchConversations("roadmap").first()
    assertEquals(1, found.size)
    assertEquals(1, found.first().messageCount)

    storage.renameConversation(conv.id, "Q4 Roadmap Summary")
    val renamed = storage.getConversation(conv.id)
    assertEquals("Q4 Roadmap Summary", renamed?.title)

    val docs = storage.observeAttachments(AttachmentType.DOCUMENT).first()
    assertEquals(1, docs.size)
    assertEquals("roadmap.pdf", docs.first().name)

    val exported = storage.exportConversationsJson()
    assertTrue(exported.contains("Q4 Roadmap Summary"))
    assertTrue(exported.contains("roadmap.pdf"))

    storage.deleteConversation(conv.id)
    assertTrue(storage.observeConversations().first().isEmpty())
    assertTrue(storage.observeAttachments(AttachmentType.DOCUMENT).first().isEmpty())
  }

  @Test
  fun contextManager_trimsOldMessagesWithinTokenBudget() {
    val longBody = "on-device inference context message ".repeat(40)
    val history = (1..8).map { idx ->
      ChatMessage(
        conversationId = "c1",
        role = if (idx % 2 == 1) MessageRole.USER else MessageRole.ASSISTANT,
        content = "Msg $idx: $longBody",
        timestamp = idx.toLong(),
      )
    }

    val result = ConversationContextManager.buildPrompt(
      history = history,
      latestUserPrompt = "Latest question",
      contextWindowTokens = 1024,
      reservedOutputTokens = 256,
    )

    assertTrue("Expected older turns to be omitted", result.omittedMessageCount > 0)
    assertTrue("Expected recent turns to remain", result.includedMessages.isNotEmpty())
    assertTrue(result.requiresReplay)
    assertTrue(result.formattedPrompt.contains("Latest question"))
  }

  @Test
  fun deviceCapabilityChecker_warnsAndRecommendsSmallerModelOnLowRam() {
    val lowRamDevice = DeviceCapabilities(
      totalRamBytes = 4L * 1024L * 1024L * 1024L,
      availableRamBytes = 2L * 1024L * 1024L * 1024L,
      totalStorageBytes = 64L * 1024L * 1024L * 1024L,
      availableStorageBytes = 20L * 1024L * 1024L * 1024L,
      supportedAbis = listOf("arm64-v8a"),
      primaryAbi = "arm64-v8a",
      androidSdkInt = 34,
      gpuHintAvailable = true,
    )
    val e4bModel = LocalEngineRegistry.findById("gemma-4-e4b-it")
    val check = DeviceCapabilityChecker.evaluateModel(e4bModel, lowRamDevice, isAlreadyDownloaded = false)
    assertEquals(CompatibilityLevel.UNSUITABLE, check.level)
    assertEquals("gemma-4-e2b-it", check.recommendedModelId)
  }

  @Test
  fun modelCatalog_usesVerifiedHuggingFaceLitertLmUrls() {
    assertEquals(2, LocalEngineRegistry.catalog.size)
    assertEquals("gemma-4-e2b-it", LocalEngineRegistry.DEFAULT_MODEL_ID)
    assertEquals("gemma-4-e2b-it", com.example.domain.model.AppSettings().defaultModelId)
    assertEquals("gemma-4-e2b-it", LocalEngineRegistry.findById("non-existent-id").id)
    assertEquals("gemma-4-e2b-it", LocalEngineRegistry.findById("qwen2.5-1.5b-it").id)
    assertEquals("gemma-4-e4b-it", LocalEngineRegistry.findById("gemma-4-e4b-it").id)
    LocalEngineRegistry.catalog.forEach { model ->
      assertTrue(model.downloadUrl.startsWith("https://huggingface.co/litert-community/"))
      assertTrue(model.downloadUrl.contains("/resolve/main/"))
      assertTrue(model.fileName.endsWith(".litertlm"))
      assertTrue(model.expectedSizeBytes > 100L * 1024L * 1024L)
    }
  }

  @Test
  fun formatUtils_derivesTitlesAndSizesCleanly() {
    assertEquals("2.0 KB", FormatUtils.formatBytes(2048L))
    assertEquals("File: photo.png", FormatUtils.deriveConversationTitle("", listOf("photo.png")))
    assertEquals("Hello world", FormatUtils.deriveConversationTitle("  Hello   world  "))
  }

  @Test
  fun part3_pinArchiveRestoreDuplicateAndSingleMessageDelete() = runTest {
    val conv = storage.createConversation("Release Plan", WorkspaceTag.GENERAL)
    val m1 = ChatMessage(conversationId = conv.id, role = MessageRole.USER, content = "First note", timestamp = 1000L)
    val m2 = ChatMessage(conversationId = conv.id, role = MessageRole.ASSISTANT, content = "Second note", timestamp = 2000L)
    storage.saveMessage(m1)
    storage.saveMessage(m2)

    storage.setConversationPinned(conv.id, true)
    assertTrue(storage.getConversation(conv.id)?.isPinned == true)

    val copy = storage.duplicateConversation(conv.id)
    assertNotNull(copy)
    assertEquals("Release Plan (Copy)", copy?.title)
    assertEquals(2, storage.getMessages(copy!!.id).size)

    storage.setConversationArchived(conv.id, true)
    assertEquals(1, storage.observeArchivedConversations().first().size)

    storage.setConversationArchived(conv.id, false)
    assertTrue(storage.observeArchivedConversations().first().isEmpty())

    storage.deleteMessage(m2.id)
    assertEquals(1, storage.getMessages(conv.id).size)
    assertEquals(1, storage.getConversation(conv.id)?.messageCount)
  }

  @Test
  fun part3_memoryCrudSearchHistoryAndSnippets() = runTest {
    val entry = MemoryEntry(
      title = "Preferred language",
      content = "Use Kotlin examples with Jetpack Compose",
      category = MemoryCategory.PREFERENCE,
    )
    storage.saveMemoryEntry(entry)
    assertEquals(1, storage.observeMemoryEntries().first().size)
    assertEquals(1, storage.getEnabledMemoryEntries().size)

    storage.setMemoryEntryEnabled(entry.id, false)
    assertTrue(storage.getEnabledMemoryEntries().isEmpty())

    storage.deleteMemoryEntry(entry.id)
    assertTrue(storage.observeMemoryEntries().first().isEmpty())

    storage.recordSearchQuery("kotlin")
    storage.recordSearchQuery("a") // ignored (< 2 chars)
    assertEquals(listOf("kotlin"), storage.observeSearchHistory().first())
    storage.clearSearchHistory()
    assertTrue(storage.observeSearchHistory().first().isEmpty())

    val snippet = FormatUtils.extractSearchSnippet(
      "This is a very long offline note discussing Jetpack Compose state management and Room SQLite indexes.",
      "Compose",
    )
    assertTrue(snippet.contains("Compose"))
  }

  @Test
  fun part3_historyBucketsCoverAllFiveRanges() {
    val startOfToday = java.util.Calendar.getInstance().apply {
      set(java.util.Calendar.HOUR_OF_DAY, 0)
      set(java.util.Calendar.MINUTE, 0)
      set(java.util.Calendar.SECOND, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis
    val day = 86_400_000L
    assertEquals("Today", FormatUtils.formatHistoryBucket(startOfToday + 1_000L))
    assertEquals("Yesterday", FormatUtils.formatHistoryBucket(startOfToday - 1_000L))
    assertEquals("Previous 7 days", FormatUtils.formatHistoryBucket(startOfToday - 3 * day))
    assertEquals("Previous 30 days", FormatUtils.formatHistoryBucket(startOfToday - 15 * day))
    assertEquals("Older", FormatUtils.formatHistoryBucket(startOfToday - 45 * day))
  }

  @Test
  fun part3_exportTxtAndBackupRestoreRoundTrip() = runTest {
    val conv = storage.createConversation("Math Notes", WorkspaceTag.GENERAL)
    storage.saveMessage(
      ChatMessage(
        conversationId = conv.id,
        role = MessageRole.USER,
        content = "Solve \$E = mc^2\$",
        timestamp = 1000L,
      )
    )
    val mem = MemoryEntry(
      title = "Tone",
      content = "Keep explanations concise",
      category = MemoryCategory.PREFERENCE,
    )
    storage.saveMemoryEntry(mem)

    val txt = storage.exportConversationTxt(conv.id)
    assertTrue(txt.contains("Math Notes"))
    assertTrue(txt.contains("E = mc^2"))

    val json = storage.exportConversationsJson()
    assertTrue(json.contains("memoryEntries"))

    storage.clearAllConversations()
    storage.clearAllMemoryEntries()
    assertTrue(storage.observeConversations().first().isEmpty())
    assertTrue(storage.observeMemoryEntries().first().isEmpty())

    val restore = storage.restoreBackupJson(json).getOrThrow()
    assertEquals(1, restore.conversationsRestored)
    assertEquals(1, restore.messagesRestored)
    assertEquals(1, restore.memoriesRestored)
    assertEquals(1, storage.observeConversations().first().size)
    assertEquals(1, storage.observeMemoryEntries().first().size)
  }

  @Test
  fun part4_imageFormatAndMagicByteValidation() {
    assertTrue(ImageProcessor.isSupportedMimeOrExtension("image/jpeg", "photo.jpg"))
    assertTrue(ImageProcessor.isSupportedMimeOrExtension("image/png", "shot.png"))
    assertTrue(ImageProcessor.isSupportedMimeOrExtension("image/webp", "pic.webp"))
    assertTrue(!ImageProcessor.isSupportedMimeOrExtension("application/pdf", "doc.pdf"))
    assertTrue(!ImageProcessor.isSupportedMimeOrExtension("image/gif", "anim.gif"))

    val jpegHeader = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
    assertEquals("image/jpeg", ImageProcessor.detectFormatFromHeader(jpegHeader, jpegHeader.size))

    val pngHeader = byteArrayOf(
      0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )
    assertEquals("image/png", ImageProcessor.detectFormatFromHeader(pngHeader, pngHeader.size))

    val webpHeader = "RIFF0000WEBP".toByteArray()
    assertEquals("image/webp", ImageProcessor.detectFormatFromHeader(webpHeader, webpHeader.size))

    val badHeader = "NOTANIMG".toByteArray()
    assertEquals(null, ImageProcessor.detectFormatFromHeader(badHeader, badHeader.size))
  }

  @Test
  fun part4_multiImageLibraryOcrSearchAndDelete() = runTest {
    val conv = storage.createConversation("Receipt Scan", WorkspaceTag.IMAGE)
    val img1 = Attachment(
      name = "receipt_jan.jpg",
      uriString = "file:///tmp/receipt_jan.jpg",
      thumbnailUri = "file:///tmp/receipt_jan_thumb.jpg",
      processedUri = "file:///tmp/receipt_jan_vision.jpg",
      mimeType = "image/jpeg",
      type = AttachmentType.IMAGE,
      sizeBytes = 4096L,
      width = 1200,
      height = 1600,
      isOptimized = true,
    )
    val img2 = Attachment(
      name = "diagram_arch.png",
      uriString = "file:///tmp/diagram_arch.png",
      mimeType = "image/png",
      type = AttachmentType.IMAGE,
      sizeBytes = 2048L,
      width = 800,
      height = 600,
    )
    storage.saveMessage(
      ChatMessage(
        conversationId = conv.id,
        role = MessageRole.USER,
        content = "Compare these two images",
        attachments = listOf(img1, img2),
      )
    )

    val allImages = storage.observeImageLibrary().first()
    assertEquals(2, allImages.size)

    storage.updateAttachmentOcr(img1.id, "Total Due: $42.50 Coffee Shop", "English")
    val byOcr = storage.observeImageLibrary("Coffee Shop").first()
    assertEquals(1, byOcr.size)
    assertEquals("receipt_jan.jpg", byOcr.first().attachment.name)
    assertEquals("English", byOcr.first().attachment.ocrLanguage)

    storage.deleteAttachment(img2.id)
    assertEquals(1, storage.observeImageLibrary().first().size)
  }

  @Test
  fun part4_catalogAccuratelyDistinguishesTextOnlyAndVisionModels() {
    assertEquals(2, LocalEngineRegistry.catalog.size)
    val e2b = LocalEngineRegistry.findById("gemma-4-e2b-it")
    val e4b = LocalEngineRegistry.findById("gemma-4-e4b-it")
    assertEquals("gemma-4-e2b-it", e2b.id)
    assertEquals("gemma-4-e4b-it", e4b.id)
    assertTrue("gemma-4-e2b-it must support vision", e2b.supportsVision)
    assertTrue("gemma-4-e4b-it must support vision", e4b.supportsVision)

    val midRamDevice = DeviceCapabilities(
      totalRamBytes = 6L * 1024L * 1024L * 1024L,
      availableRamBytes = 3L * 1024L * 1024L * 1024L,
      totalStorageBytes = 64L * 1024L * 1024L * 1024L,
      availableStorageBytes = 10L * 1024L * 1024L * 1024L,
      supportedAbis = listOf("arm64-v8a"),
      primaryAbi = "arm64-v8a",
      androidSdkInt = 34,
      gpuHintAvailable = true,
    )
    val e4bCompat = DeviceCapabilityChecker.evaluateModel(e4b, midRamDevice, isAlreadyDownloaded = false)
    assertEquals(CompatibilityLevel.UNSUITABLE, e4bCompat.level)
    assertEquals("gemma-4-e2b-it", e4bCompat.recommendedModelId)
  }

  @Test
  fun part5_documentValidationChecksFormatsHeadersAndErrors() {
    assertEquals(DocumentFormat.PDF, DocumentValidation.detectFormat("application/pdf", "report.pdf"))
    assertEquals(
      DocumentFormat.DOCX,
      DocumentValidation.detectFormat(
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "notes.docx",
      ),
    )
    assertEquals(DocumentFormat.TXT, DocumentValidation.detectFormat("text/plain", "readme.txt"))
    assertEquals(DocumentFormat.CSV, DocumentValidation.detectFormat("text/csv", "sales.csv"))
    assertEquals(DocumentFormat.CSV, DocumentValidation.detectFormat("text/plain", "data.csv"))
    assertEquals(null, DocumentValidation.detectFormat("application/x-msdownload", "app.exe"))

    val tempDir = context.cacheDir
    val emptyFile = java.io.File(tempDir, "empty_test.pdf").apply { writeBytes(ByteArray(0)) }
    val badPdf = java.io.File(tempDir, "bad_test.pdf").apply { writeText("NOT A PDF FILE") }
    val goodPdf = java.io.File(tempDir, "good_test.pdf").apply { writeText("%PDF-1.4\n%test") }
    val badDocx = java.io.File(tempDir, "bad_test.docx").apply { writeText("plain text") }
    val goodDocx = java.io.File(tempDir, "good_test.docx").apply {
      writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00))
    }

    try {
      assertTrue(DocumentValidation.validateHeader(emptyFile, DocumentFormat.PDF).exceptionOrNull() is DocumentParseException.EmptyDocument)
      assertTrue(DocumentValidation.validateHeader(badPdf, DocumentFormat.PDF).exceptionOrNull() is DocumentParseException.CorruptedFile)
      assertTrue(DocumentValidation.validateHeader(goodPdf, DocumentFormat.PDF).isSuccess)
      assertTrue(DocumentValidation.validateHeader(badDocx, DocumentFormat.DOCX).exceptionOrNull() is DocumentParseException.CorruptedFile)
      assertTrue(DocumentValidation.validateHeader(goodDocx, DocumentFormat.DOCX).isSuccess)
    } finally {
      listOf(emptyFile, badPdf, goodPdf, badDocx, goodDocx).forEach { it.delete() }
    }
  }

  @Test
  fun part5_docxParserExtractsHeadingsListsTablesAndMetadata() = runTest {
    val docxFile = java.io.File(context.cacheDir, "sample_report.docx")
    val documentXml = """
      <?xml version="1.0" encoding="UTF-8"?>
      <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
        <w:body>
          <w:p>
            <w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
            <w:r><w:t>Architecture Overview</w:t></w:r>
          </w:p>
          <w:p>
            <w:r><w:t>Local inference runs offline without cloud APIs.</w:t></w:r>
          </w:p>
          <w:p>
            <w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr>
            <w:r><w:t>Supports PDF, DOCX, TXT, and CSV</w:t></w:r>
          </w:p>
          <w:tbl>
            <w:tr>
              <w:tc><w:p><w:r><w:t>Format</w:t></w:r></w:p></w:tc>
              <w:tc><w:p><w:r><w:t>Engine</w:t></w:r></w:p></w:tc>
            </w:tr>
            <w:tr>
              <w:tc><w:p><w:r><w:t>PDF</w:t></w:r></w:p></w:tc>
              <w:tc><w:p><w:r><w:t>PDFBox</w:t></w:r></w:p></w:tc>
            </w:tr>
          </w:tbl>
        </w:body>
      </w:document>
    """.trimIndent()
    val coreXml = """
      <?xml version="1.0" encoding="UTF-8"?>
      <cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties"
                         xmlns:dc="http://purl.org/dc/elements/1.1/">
        <dc:title>Personal AI Spec</dc:title>
        <dc:creator>Engineering Team</dc:creator>
      </cp:coreProperties>
    """.trimIndent()

    java.util.zip.ZipOutputStream(java.io.FileOutputStream(docxFile)).use { zip ->
      zip.putNextEntry(java.util.zip.ZipEntry("word/document.xml"))
      zip.write(documentXml.toByteArray(Charsets.UTF_8))
      zip.closeEntry()
      zip.putNextEntry(java.util.zip.ZipEntry("docProps/core.xml"))
      zip.write(coreXml.toByteArray(Charsets.UTF_8))
      zip.closeEntry()
    }

    try {
      val parsed = DocxDocumentParser().parse(context, docxFile, "sample_report.docx").getOrThrow()
      assertEquals(DocumentFormat.DOCX, parsed.format)
      assertEquals("Personal AI Spec", parsed.metadata.title)
      assertEquals("Engineering Team", parsed.metadata.author)
      val text = parsed.sections.joinToString("\n") { it.content }
      assertTrue("Expected heading", text.contains("# Architecture Overview"))
      assertTrue("Expected bullet list item", text.contains("- Supports PDF, DOCX, TXT, and CSV"))
      assertTrue("Expected Markdown table", text.contains("| Format | Engine |") && text.contains("| PDF | PDFBox |"))
    } finally {
      docxFile.delete()
    }
  }

  @Test
  fun part5_txtAndCsvStreamingParsersHandleLargeFilesAndPagination() = runTest {
    val txtFile = java.io.File(context.cacheDir, "large_notes.txt")
    val csvFile = java.io.File(context.cacheDir, "metrics.csv")
    try {
      val paragraph = "Offline document processing preserves privacy and enables local retrieval.\r\n\r\n"
      txtFile.writeText("\uFEFF" + paragraph.repeat(80), Charsets.UTF_8)
      val parsedTxt = TxtDocumentParser().parse(context, txtFile, "large_notes.txt").getOrThrow()
      assertTrue("Expected multi-section pagination", parsedTxt.sections.size >= 2)
      assertTrue("BOM should be stripped", !parsedTxt.sections.first().content.startsWith("\uFEFF"))

      val csvContent = buildString {
        append("\uFEFFRegion,Product,Revenue\r\n")
        append("\"North, America\",Widget A,1200.50\r\n")
        append("Europe,\"Widget \"\"Pro\"\"\",850.25\r\n")
        for (i in 3..50) {
          append("APAC,Widget $i,${100 + i}\r\n")
        }
      }
      csvFile.writeText(csvContent, Charsets.UTF_8)
      val parsedCsv = CsvDocumentParser().parse(context, csvFile, "metrics.csv").getOrThrow()
      assertEquals(50, parsedCsv.metadata.rowCount)
      assertEquals(listOf("Region", "Product", "Revenue"), parsedCsv.metadata.csvHeaders)
      assertTrue(parsedCsv.sections.first().content.contains("min="))

      val page = CsvDocumentParser.readPage(csvFile, offsetRows = 0, limitRows = 10, filterQuery = "Europe").getOrThrow()
      assertEquals(1, page.rows.size)
      assertEquals("Widget \"Pro\"", page.rows.first()[1])
    } finally {
      txtFile.delete()
      csvFile.delete()
    }
  }

  @Test
  fun part5_chunkerRetrieverAndRoomPersistenceWithPageCitations() = runTest {
    val conv = storage.createConversation("Contract Review", WorkspaceTag.DOCUMENT)
    val sections = listOf(
      ParsedSection(1, "Introduction", "This agreement defines service level targets and uptime commitments."),
      ParsedSection(2, "Payment Terms", "Invoices are due within 30 calendar days after delivery. Late fee is 1.5 percent monthly."),
      ParsedSection(3, "Termination", "Either party may terminate with 60 days written notice."),
    )
    val docId = "doc-contract-1"
    val chunks = DocumentChunker.chunkSections(docId, sections)
    assertEquals(3, chunks.size)

    val record = DocumentRecord(
      id = docId,
      attachmentId = "att-contract-1",
      conversationId = conv.id,
      fileName = "contract.pdf",
      uriString = "file:///tmp/contract.pdf",
      mimeType = "application/pdf",
      format = DocumentFormat.PDF,
      sizeBytes = 12_345L,
      pageCount = 3,
      wordCount = 32,
      chunkCount = chunks.size,
      status = DocumentProcessingStatus.READY,
      previewText = sections.first().content,
    )
    storage.saveDocumentWithChunks(record, chunks)

    // Library search hits chunk text even when not in filename
    val libraryHits = storage.observeDocuments("Late fee").first()
    assertEquals(1, libraryHits.size)
    assertEquals("contract.pdf", libraryHits.first().document.fileName)
    assertEquals("Contract Review", libraryHits.first().conversationTitle)

    // Inner-document search returns exact page number
    val innerHits = storage.searchChunksInDocument(docId, "60 days")
    assertEquals(1, innerHits.size)
    assertEquals(3, innerHits.first().pageNumber)

    // BM25 retriever selects Page 2 first for payment question & formats page citation
    val retrieval = DocumentRetriever.retrieve(
      query = "When are invoices due and what is the late fee?",
      documents = listOf(record),
      chunksByDocumentId = mapOf(docId to chunks),
      maxContextTokens = 600,
    )
    assertTrue(retrieval.selectedChunks.any { it.chunk.pageNumber == 2 })
    assertTrue(retrieval.contextBlock.contains("[Source: contract.pdf | Page 2"))
    assertTrue(retrieval.contextBlock.contains("not found in the uploaded document"))

    // Summary persistence & cascade delete
    storage.updateDocumentSummary(docId, "Payment due in 30 days [Page 2].")
    assertEquals("Payment due in 30 days [Page 2].", storage.observeDocument(docId).first()?.summaryText)

    storage.deleteDocument(docId)
    assertTrue(storage.observeDocuments().first().isEmpty())
    assertTrue(storage.getDocumentChunks(docId).isEmpty())
  }

  @Test
  fun part5_pdfParserExtractsRealMultiPagePdfWithMetadata() = runTest {
    PdfDocumentParser.ensurePdfBoxInitialized(context)
    val pdfFile = java.io.File(context.cacheDir, "real_sample.pdf")
    try {
      val pdDoc = com.tom_roush.pdfbox.pdmodel.PDDocument()
      pdDoc.documentInformation.title = "Offline AI Manual"
      pdDoc.documentInformation.author = "Personal AI Tests"
      val font = com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA

      val p1 = com.tom_roush.pdfbox.pdmodel.PDPage()
      pdDoc.addPage(p1)
      com.tom_roush.pdfbox.pdmodel.PDPageContentStream(pdDoc, p1).use { cs ->
        cs.beginText()
        cs.setFont(font, 12f)
        cs.newLineAtOffset(50f, 700f)
        cs.showText("Page one explains local on-device inference.")
        cs.endText()
      }

      val p2 = com.tom_roush.pdfbox.pdmodel.PDPage()
      pdDoc.addPage(p2)
      com.tom_roush.pdfbox.pdmodel.PDPageContentStream(pdDoc, p2).use { cs ->
        cs.beginText()
        cs.setFont(font, 12f)
        cs.newLineAtOffset(50f, 700f)
        cs.showText("Page two describes warranty duration of 24 months.")
        cs.endText()
      }

      pdDoc.save(pdfFile)
      pdDoc.close()

      val parsed = PdfDocumentParser().parse(context, pdfFile, "real_sample.pdf").getOrThrow()
      assertEquals(DocumentFormat.PDF, parsed.format)
      assertEquals(2, parsed.metadata.pageCount)
      assertEquals("Offline AI Manual", parsed.metadata.title)
      assertEquals("Personal AI Tests", parsed.metadata.author)
      assertEquals(1, parsed.sections[0].pageNumber)
      assertTrue(parsed.sections[0].content.contains("local on-device inference"))
      assertEquals(2, parsed.sections[1].pageNumber)
      assertTrue(parsed.sections[1].content.contains("24 months"))
    } finally {
      pdfFile.delete()
    }
  }

  @Test
  fun part6_emailAddressAndAttachmentValidationWithHeaderSanitization() {
    assertTrue(
      EmailAttachmentValidator.validateRecipientFields(
        toRaw = "Alice <alice@example.com>, bob@company.org",
        ccRaw = "team@company.org",
        bccRaw = "",
      ).isSuccess
    )
    assertTrue(
      EmailAttachmentValidator.validateRecipientFields(
        toRaw = "not-an-email",
      ).isFailure
    )
    assertTrue(
      EmailAttachmentValidator.validateRecipientFields(toRaw = "   ").isFailure
    )

    assertTrue(EmailAttachmentValidator.isSupportedAttachment("application/pdf", "report.pdf"))
    assertTrue(EmailAttachmentValidator.isSupportedAttachment("image/webp", "photo.webp"))
    assertTrue(!EmailAttachmentValidator.isSupportedAttachment("application/x-msdownload", "evil.exe"))

    val overLimit = EmailAttachmentValidator.MAX_TOTAL_ATTACHMENTS_BYTES + 1L
    assertTrue(
      EmailAttachmentValidator.validateAttachment("huge.pdf", "application/pdf", overLimit, 0L).isFailure
    )
    assertTrue(
      EmailAttachmentValidator.validateAttachment(
        "second.pdf",
        "application/pdf",
        5L * 1024L * 1024L,
        15L * 1024L * 1024L,
      ).isFailure
    )
    assertTrue(
      EmailAttachmentValidator.validateAttachment("note.txt", "text/plain", 1024L, 0L).isSuccess
    )

    val sanitized = EmailAttachmentValidator.sanitizeMimeHeader("Hello\r\nBcc: attacker@evil.com")
    assertTrue(!sanitized.contains("\r") && !sanitized.contains("\n"))
  }

  @Test
  fun part6_mimeBuilderProducesRfc2822MultipartPayloadAndSafeHeaders() {
    val attachmentRef = EmailAttachmentRef(
      name = "notes\r\n\".txt",
      uriString = "file:///tmp/notes.txt",
      mimeType = "text/plain",
      sizeBytes = 11L,
    )
    val mime = EmailMimeBuilder.buildRawMessage(
      toAddresses = "Alice <alice@example.com>",
      ccAddresses = "cc@example.com",
      subject = "Project\r\nUpdate",
      body = "Hello Alice,\n\nAttached are the notes.",
      attachments = listOf(attachmentRef to "hello world".toByteArray(Charsets.UTF_8)),
      inReplyTo = "<msg-1@example.com>",
      references = "<msg-0@example.com>",
    )

    assertTrue(mime.contains("To: alice@example.com\r\n"))
    assertTrue(mime.contains("Cc: cc@example.com\r\n"))
    assertTrue(mime.contains("Subject: Project Update\r\n"))
    assertTrue(mime.contains("In-Reply-To: <msg-1@example.com>\r\n"))
    assertTrue(mime.contains("References: <msg-0@example.com> <msg-1@example.com>\r\n"))
    assertTrue(mime.contains("multipart/mixed; boundary=\"personal_ai_"))
    assertTrue(mime.contains("Content-Disposition: attachment; filename=\"notes '.txt\""))

    val encoded = EmailMimeBuilder.encodeGmailRawBase64Url(mime)
    assertTrue(encoded.isNotBlank())
    assertTrue(!encoded.contains('+') && !encoded.contains('/') && !encoded.contains('='))
  }

  @Test
  fun part6_promptBuildersAndSubjectParserCoverAllEmailModes() {
    val compose = EmailPromptBuilder.buildComposePrompt(
      recipient = "client@example.com",
      subject = "Kickoff",
      purpose = "Confirm schedule",
      mainMessage = "Tuesday at 10am UTC",
      tone = EmailTone.FORMAL,
      language = "English",
      isExecutiveProfessional = true,
    )
    assertTrue(compose.contains("executive email", ignoreCase = true))
    assertTrue(compose.contains("Tone: Formal"))

    val reply = EmailPromptBuilder.buildReplyPrompt(
      originalEmail = "Can we move the demo to Friday?",
      replyType = EmailReplyType.MEETING_CONFIRM,
      tone = EmailTone.POLITE,
      language = "English",
      extraNotes = "Friday 2pm works.",
    )
    assertTrue(reply.contains("Meeting Confirm"))
    assertTrue(reply.contains("Friday 2pm works."))

    val improve = EmailPromptBuilder.buildImprovePrompt(
      emailText = "pls send doc thx",
      improvementType = EmailImprovementType.PROFESSIONAL_REWRITE,
      tone = EmailTone.PROFESSIONAL,
      language = "English",
    )
    assertTrue(improve.contains("Preserve every fact, date, name, amount, and commitment exactly"))

    val translate = EmailPromptBuilder.buildTranslatePrompt("Thank you for your help.", "Spanish")
    assertTrue(translate.contains("Spanish"))

    val summary = EmailPromptBuilder.buildSummarizePrompt("Please submit the invoice by Friday.", "English")
    assertTrue(summary.contains("AI-Suggested Next Steps (not stated in email)"))
    assertTrue(summary.contains("Requested Actions"))

    val parsed = EmailPromptBuilder.parseGeneratedEmail(
      "Subject: Re: Kickoff Meeting\n\nHi Alice,\n\nTuesday works well.\n\nBest,\n[Your Name]"
    )
    assertEquals("Re: Kickoff Meeting", parsed.subject)
    assertTrue(parsed.body.startsWith("Hi Alice,"))
  }

  @Test
  fun part6_roomV5PersistsSearchRenamesOfflineDraftsAttachmentsAndActivity() = runTest {
    val att = EmailAttachmentRef(
      name = "proposal.pdf",
      uriString = "file:///tmp/proposal.pdf",
      mimeType = "application/pdf",
      sizeBytes = 2048L,
    )
    val draft = EmailDraft(
      id = "draft-1",
      title = "Initial Proposal",
      toAddresses = "partner@example.com",
      subject = "Q3 Partnership Proposal",
      body = "Sharing the revised Q3 timeline.",
      tone = EmailTone.PROFESSIONAL,
      language = "English",
      mode = EmailToolMode.REPLY,
      replyType = EmailReplyType.FOLLOW_UP,
      attachments = listOf(att),
      status = EmailDraftStatus.OFFLINE_QUEUED,
      errorMessage = "Offline — saved locally.",
    )
    storage.saveEmailDraft(draft)

    val found = storage.observeEmailDrafts("Partnership").first()
    assertEquals(1, found.size)
    assertEquals(EmailDraftStatus.OFFLINE_QUEUED, found.first().status)
    assertEquals(1, found.first().attachments.size)
    assertEquals("proposal.pdf", found.first().attachments.first().name)

    storage.renameEmailDraft("draft-1", "Q3 Partner Follow-up")
    assertEquals(
      "Q3 Partner Follow-up",
      storage.observeEmailDrafts().first().firstOrNull { it.id == "draft-1" }?.title,
    )

    storage.recordEmailActivity(
      EmailActivityItem(
        actionType = EmailActivityType.OFFLINE_SAVED,
        subject = "Q3 Partnership Proposal",
        recipientSummary = "partner@example.com",
        status = "Not sent (saved offline)",
        linkedDraftId = "draft-1",
      )
    )
    val activity = storage.observeEmailActivity().first()
    assertEquals(1, activity.size)
    assertEquals(EmailActivityType.OFFLINE_SAVED, activity.first().actionType)

    storage.deleteEmailDraft("draft-1")
    assertTrue(storage.observeEmailDrafts().first().isEmpty())

    storage.clearEmailActivity()
    assertTrue(storage.observeEmailActivity().first().isEmpty())
  }

  @Test
  fun part6_gmailApiClientStripsHtmlSafelyAndMapsHttpErrors() {
    val html = "<html><head><style>body{color:red}</style></head><body>" +
      "<script>alert('xss')</script><p>Hello &amp; welcome!</p>" +
      "<br/><div>Next line &lt;test&gt;</div></body></html>"
    val stripped = GmailApiClient.stripHtmlToPlainText(html)
    assertTrue(!stripped.contains("alert"))
    assertTrue(!stripped.contains("color:red"))
    assertTrue(stripped.contains("Hello & welcome!"))
    assertTrue(stripped.contains("Next line <test>"))

    assertTrue(GmailApiClient.mapHttpError(401, "{}") is GmailApiException.Unauthorized)
    assertTrue(GmailApiClient.mapHttpError(403, "{}") is GmailApiException.Forbidden)
    assertTrue(GmailApiClient.mapHttpError(429, "{}") is GmailApiException.RateLimited)
    val serverMapped = GmailApiClient.mapHttpError(
      500,
      """{"error":{"message":"Backend temporarily unavailable"}}""",
    )
    assertTrue(serverMapped is GmailApiException.NetworkError)
    assertEquals("Backend temporarily unavailable", serverMapped.message)
  }

  @Test
  fun part7_toolCatalogIncludesAll15ToolsAndAll11CodingLanguages() {
    assertEquals(15, AiToolCatalog.allTools.size)
    assertEquals(AiToolId.entries.toSet(), AiToolCatalog.allTools.map { it.id }.toSet())

    val expectedLangs = listOf("C", "C++", "C#", "Java", "Python", "JavaScript", "TypeScript", "HTML", "CSS", "SQL", "PHP")
    assertEquals(expectedLangs, AiToolCatalog.CODING_LANGUAGES)

    val coding = AiToolCatalog.findById(AiToolId.CODING)
    assertTrue(coding.showsNoCodeExecutionNotice)
    assertEquals(10, coding.secondaryOptions.size)

    val translator = AiToolCatalog.findById(AiToolId.TRANSLATOR)
    assertTrue(translator.primaryOptions.containsAll(listOf("English", "Hindi", "Hinglish")))
    assertTrue(translator.showsComparisonView)

    val grammar = AiToolCatalog.findById(AiToolId.GRAMMAR)
    assertTrue(grammar.showsComparisonView)
    assertEquals(8, grammar.primaryOptions.size)

    val study = AiToolCatalog.findById(AiToolId.STUDY)
    assertTrue(study.supportsDocumentContext)
    assertTrue(study.secondaryOptions.containsAll(listOf("English", "Hindi")))

    val gk = AiToolCatalog.findById(AiToolId.GENERAL_KNOWLEDGE)
    assertTrue(gk.showsOfflineKnowledgeNotice)
  }

  @Test
  fun part7_localMathEngineEvaluatesArithmeticLinearQuadraticDerivativeStatsGeometryAndUnits() {
    // Arithmetic & trig
    val expr = LocalMathEngine.solve("sin(30 deg) + sqrt(144) + 2^3")
    assertNotNull(expr)
    assertEquals("20.5", expr!!.headlineResult)

    // Factorial & parentheses
    val fact = LocalMathEngine.solve("(5! / 10) + 3")
    assertNotNull(fact)
    assertEquals("15", fact!!.headlineResult)

    // Linear equation
    val linear = LocalMathEngine.solve("3x + 7 = 22")
    assertNotNull(linear)
    assertEquals("x = 5", linear!!.headlineResult)
    assertTrue(linear.stepsMarkdown.contains("Verification"))

    // Quadratic equation (real roots)
    val quad = LocalMathEngine.solve("2x^2 - 5x - 3 = 0")
    assertNotNull(quad)
    assertEquals("x₁ = 3, x₂ = -0.5", quad!!.headlineResult)

    // Quadratic equation (complex roots)
    val complex = LocalMathEngine.solve("x^2 + 4 = 0")
    assertNotNull(complex)
    assertTrue(complex!!.headlineResult.contains("2i"))

    // Symbolic polynomial derivative
    val deriv = LocalMathEngine.solve("derivative of 3x^3 - 4x^2 + 5x - 2")
    assertNotNull(deriv)
    assertTrue(deriv!!.headlineResult.contains("9x^2"))
    assertTrue(deriv.headlineResult.contains("-8x"))
    assertTrue(deriv.headlineResult.contains("+ 5"))

    // Statistics
    val stats = LocalMathEngine.solve("stats: 10, 20, 20, 30, 40")
    assertNotNull(stats)
    assertTrue(stats!!.headlineResult.contains("Mean = 24"))
    assertTrue(stats.headlineResult.contains("Median = 20"))
    assertTrue(stats.stepsMarkdown.contains("Mode:** `20`"))

    // Geometry
    val pythag = LocalMathEngine.solve("pythagorean 3 and 4")
    assertNotNull(pythag)
    assertEquals("c = 5", pythag!!.headlineResult)

    // Unit conversion
    val kmToMi = LocalMathEngine.solve("100 km to mi")
    assertNotNull(kmToMi)
    assertTrue(kmToMi!!.headlineResult.startsWith("62.137"))

    val cToF = LocalMathEngine.solve("100 c to f")
    assertNotNull(cToF)
    assertEquals("212 f", cToF!!.headlineResult)
  }

  @Test
  fun part7_promptBuildersCoverCodingMathTranslationGrammarStudyResumeContentAndOfflineGk() {
    val codingPrompt = AiToolPromptBuilder.buildPrompt(
      toolId = AiToolId.CODING,
      input = "Sort array",
      primaryOption = "Python",
      secondaryOption = "Convert Language",
      tertiaryOption = "TypeScript",
    )
    assertTrue(codingPrompt.contains("Python"))
    assertTrue(codingPrompt.contains("TypeScript"))
    assertTrue(codingPrompt.contains("Do not claim to have executed the code"))

    val mathVerified = LocalMathEngine.solve("3x + 7 = 22")
    val mathPrompt = AiToolPromptBuilder.buildPrompt(
      toolId = AiToolId.MATH,
      input = "3x + 7 = 22",
      primaryOption = "Linear Equation",
      secondaryOption = "Step-by-Step",
      tertiaryOption = "",
      verifiedMath = mathVerified,
    )
    assertTrue(mathPrompt.contains("GROUND TRUTH"))
    assertTrue(mathPrompt.contains("x = 5"))

    val translatePrompt = AiToolPromptBuilder.buildPrompt(
      toolId = AiToolId.TRANSLATOR,
      input = "Good morning, please review the attached notes.",
      primaryOption = "Hinglish",
      secondaryOption = "Casual",
      tertiaryOption = "English",
    )
    assertTrue(translatePrompt.contains("Hinglish"))
    assertTrue(translatePrompt.contains("Roman/Latin alphabet"))

    val grammarPrompt = AiToolPromptBuilder.buildPrompt(
      toolId = AiToolId.GRAMMAR,
      input = "He don't know where is it.",
      primaryOption = "Grammar Correction",
      secondaryOption = "Professional",
      tertiaryOption = "",
    )
    assertTrue(grammarPrompt.contains("Grammar Correction"))

    val studyPrompt = AiToolPromptBuilder.buildPrompt(
      toolId = AiToolId.STUDY,
      input = "Explain normalization",
      primaryOption = "Study Notes",
      secondaryOption = "Hindi",
      tertiaryOption = "",
      documentContext = "[Source: dbms.pdf | Page 4] 3NF removes transitive dependencies.",
    )
    assertTrue(studyPrompt.contains("Hindi"))
    assertTrue(studyPrompt.contains("dbms.pdf | Page 4"))

    val resumePrompt = AiToolPromptBuilder.buildPrompt(
      toolId = AiToolId.RESUME,
      input = "Kotlin developer, 2 yrs experience",
      primaryOption = "Professional Summary",
      secondaryOption = "Concise",
      tertiaryOption = "",
    )
    assertTrue(resumePrompt.contains("Do not fabricate credentials"))

    val contentPrompt = AiToolPromptBuilder.buildPrompt(
      toolId = AiToolId.CONTENT_CREATOR,
      input = "Offline AI privacy tips",
      primaryOption = "Instagram Caption",
      secondaryOption = "Engaging",
      tertiaryOption = "Short",
    )
    assertTrue(contentPrompt.contains("hashtags"))

    val gkPrompt = AiToolPromptBuilder.buildPrompt(
      toolId = AiToolId.GENERAL_KNOWLEDGE,
      input = "How do solar panels work?",
      primaryOption = "Direct Answer",
      secondaryOption = "English",
      tertiaryOption = "",
    )
    assertTrue(gkPrompt.contains("no internet access", ignoreCase = true))
  }

  @Test
  fun part7_roomV6PersistsSearchesRenamesAndDeletesSavedToolResults() = runTest {
    val codingSaved = SavedToolResult(
      id = "tool-res-1",
      toolId = AiToolId.CODING,
      title = "Binary Search Python",
      inputText = "Write binary search",
      outputText = "```python\ndef bs(a, x): pass\n```",
      optionsSummary = "Python · Generate Code",
    )
    val mathSaved = SavedToolResult(
      id = "tool-res-2",
      toolId = AiToolId.MATH,
      title = "Quadratic Solver",
      inputText = "2x^2 - 5x - 3 = 0",
      outputText = "x1 = 3, x2 = -0.5",
      verifiedNote = "Verified offline",
      optionsSummary = "Quadratic Equation · Step-by-Step",
    )
    storage.saveToolResult(codingSaved)
    storage.saveToolResult(mathSaved)

    assertEquals(2, storage.observeToolResults().first().size)
    assertEquals(1, storage.observeToolResultsByTool(AiToolId.MATH).first().size)

    val hits = storage.observeToolResults("Binary").first()
    assertEquals(1, hits.size)
    assertEquals("Binary Search Python", hits.first().title)

    storage.renameToolResult("tool-res-1", "Python BS O(log n)")
    assertEquals("Python BS O(log n)", storage.getToolResultById("tool-res-1")?.title)

    storage.deleteToolResult("tool-res-2")
    assertEquals(1, storage.observeToolResults().first().size)

    storage.clearToolResults()
    assertTrue(storage.observeToolResults().first().isEmpty())
  }

  @Test
  fun part8_storageInspectorMeasuresBreakdownAndPreservesSavedDataOnTempCacheClear() = runTest {
    val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
    val imagesDir = File(context.filesDir, "attachments").apply { mkdirs() }
    val thumbsDir = File(context.filesDir, "image_thumbs").apply { mkdirs() }
    val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
    val emailDir = File(context.filesDir, "email_attachments").apply { mkdirs() }
    val visionDir = File(context.filesDir, "vision_cache").apply { mkdirs() }
    val cameraDir = File(context.cacheDir, "camera_captures").apply { mkdirs() }

    val modelFile = File(modelsDir, "test.litertlm").apply { writeBytes(ByteArray(1200)) }
    val imageFile = File(imagesDir, "photo.jpg").apply { writeBytes(ByteArray(500)) }
    val thumbFile = File(thumbsDir, "thumb.jpg").apply { writeBytes(ByteArray(100)) }
    val docFile = File(docsDir, "report.pdf").apply { writeBytes(ByteArray(800)) }
    val emailAttFile = File(emailDir, "invoice.pdf").apply { writeBytes(ByteArray(300)) }
    val visionTempFile = File(visionDir, "resized.jpg").apply { writeBytes(ByteArray(400)) }
    val cameraTempFile = File(cameraDir, "cap.jpg").apply { writeBytes(ByteArray(250)) }

    val before = StorageInspector.inspect(
      context = context,
      downloadedModelCount = 1,
      imageCount = 1,
      documentCount = 1,
    )
    assertTrue(before.modelsBytes >= 1200L)
    assertTrue(before.imageFilesBytes >= 600L)
    assertTrue(before.documentFilesBytes >= 800L)
    assertTrue(before.emailAttachmentsBytes >= 300L)
    assertTrue(before.tempCacheBytes >= 650L)

    val freed = StorageInspector.clearTemporaryCachesOnly(context)
    assertTrue(freed >= 650L)

    // Temp cache cleared
    assertTrue(!visionTempFile.exists())
    assertTrue(!cameraTempFile.exists())

    // Permanent user files & downloaded model strictly preserved
    assertTrue(modelFile.exists())
    assertTrue(imageFile.exists())
    assertTrue(thumbFile.exists())
    assertTrue(docFile.exists())
    assertTrue(emailAttFile.exists())

    val after = StorageInspector.inspect(context = context)
    assertEquals(0L, after.tempCacheBytes)
    assertTrue(after.modelsBytes >= 1200L)
  }

  @Test
  fun part8_manifestUsesMinimalPermissionsAndDisablesCleartext() {
    val pkgInfo = context.packageManager.getPackageInfo(
      context.packageName,
      PackageManager.GET_PERMISSIONS,
    )
    val permissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
    val forbiddenBroadStorage = setOf(
      "android.permission.READ_EXTERNAL_STORAGE",
      "android.permission.WRITE_EXTERNAL_STORAGE",
      "android.permission.READ_MEDIA_IMAGES",
      "android.permission.READ_MEDIA_VIDEO",
      "android.permission.READ_MEDIA_AUDIO",
      "android.permission.MANAGE_EXTERNAL_STORAGE",
    )
    forbiddenBroadStorage.forEach { forbidden ->
      assertTrue("Unexpected broad permission: $forbidden", forbidden !in permissions)
    }

    val manifestFile = listOf(
      File("src/main/AndroidManifest.xml"),
      File("app/src/main/AndroidManifest.xml"),
    ).firstOrNull { it.exists() }
    assertNotNull("AndroidManifest.xml should be readable in test workspace", manifestFile)
    val manifestText = manifestFile!!.readText()
    assertTrue(
      "Cleartext traffic must be disabled",
      manifestText.contains("android:usesCleartextTraffic=\"false\""),
    )
  }

  @Test
  fun part8_backupAndDataExtractionRulesExcludeTokensAndModels() {
    val backupXml = listOf(
      File("src/main/res/xml/backup_rules.xml"),
      File("app/src/main/res/xml/backup_rules.xml"),
    ).firstOrNull { it.exists() }?.readText().orEmpty()
    val extractionXml = listOf(
      File("src/main/res/xml/data_extraction_rules.xml"),
      File("app/src/main/res/xml/data_extraction_rules.xml"),
    ).firstOrNull { it.exists() }?.readText().orEmpty()

    assertTrue(backupXml.contains("personal_ai_gmail_secure_store.xml"))
    assertTrue(backupXml.contains("models/"))
    assertTrue(extractionXml.contains("personal_ai_gmail_secure_store.xml"))
    assertTrue(extractionXml.contains("models/"))
  }

  @Test
  fun part8_proguardRulesProtectNativeAndSerializationClasses() {
    val proguardText = listOf(
      File("proguard-rules.pro"),
      File("app/proguard-rules.pro"),
    ).firstOrNull { it.exists() }?.readText().orEmpty()

    assertTrue(proguardText.contains("com.google.ai.edge.litertlm"))
    assertTrue(proguardText.contains("androidx.room"))
    assertTrue(proguardText.contains("com.example.data.local"))
    assertTrue(proguardText.contains("okhttp3"))
    assertTrue(proguardText.contains("com.tom_roush.pdfbox"))
  }

  @Test
  fun part9_deleteDocumentAlsoRemovesLinkedAttachmentAndDiskFile() = runTest {
    val conv = storage.createConversation("Doc Cleanup QA", WorkspaceTag.DOCUMENT)
    val docFile = File(context.filesDir, "documents/qa_cleanup.txt").apply {
      parentFile?.mkdirs()
      writeText("Sample text for cleanup verification.")
    }
    val att = Attachment(
      id = "att-qa-doc-1",
      name = "qa_cleanup.txt",
      uriString = "file://${docFile.absolutePath}",
      mimeType = "text/plain",
      type = AttachmentType.DOCUMENT,
      sizeBytes = docFile.length(),
    )
    storage.saveMessage(
      ChatMessage(
        conversationId = conv.id,
        role = MessageRole.USER,
        content = "Summarize qa_cleanup.txt",
        attachments = listOf(att),
      )
    )
    val docRecord = DocumentRecord(
      id = "doc-qa-1",
      attachmentId = att.id,
      conversationId = conv.id,
      fileName = "qa_cleanup.txt",
      uriString = att.uriString,
      mimeType = att.mimeType,
      format = DocumentFormat.TXT,
      sizeBytes = att.sizeBytes,
      wordCount = 5,
      chunkCount = 1,
      status = DocumentProcessingStatus.READY,
    )
    val chunks = DocumentChunker.chunkSections(docRecord.id, listOf(ParsedSection(1, "Body", "Sample text")))
    storage.saveDocumentWithChunks(docRecord, chunks)

    assertEquals(1, storage.observeDocuments().first().size)
    assertEquals(1, storage.observeAttachments(AttachmentType.DOCUMENT).first().size)

    storage.deleteDocument(docRecord.id)

    assertTrue(!docFile.exists())
    assertTrue(storage.observeDocuments().first().isEmpty())
    assertTrue(storage.observeAttachments(AttachmentType.DOCUMENT).first().isEmpty())
    assertTrue(storage.getDocumentChunks(docRecord.id).isEmpty())
  }

  @Test
  fun part9_clearAllThumbnailsAndVisionCachePreservesModelsAndDocuments() = runTest {
    val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
    val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
    val thumbsDir = File(context.filesDir, "image_thumbs").apply { mkdirs() }
    val visionDir = File(context.filesDir, "vision_cache").apply { mkdirs() }
    val cameraDir = File(context.cacheDir, "camera_captures").apply { mkdirs() }

    val modelFile = File(modelsDir, "keep_model.litertlm").apply { writeBytes(ByteArray(128)) }
    val docFile = File(docsDir, "keep_doc.pdf").apply { writeBytes(ByteArray(128)) }
    val thumbFile = File(thumbsDir, "clear_thumb.jpg").apply { writeBytes(ByteArray(64)) }
    val visionFile = File(visionDir, "clear_vision.jpg").apply { writeBytes(ByteArray(64)) }
    val cameraFile = File(cameraDir, "clear_cam.jpg").apply { writeBytes(ByteArray(64)) }

    ImageProcessor.clearAllThumbnailsAndVisionCache(context)

    assertTrue(!thumbFile.exists())
    assertTrue(!visionFile.exists())
    assertTrue(!cameraFile.exists())
    assertTrue(modelFile.exists())
    assertTrue(docFile.exists())
  }

  @Test
  fun part9_engineNeverEmitsFakeAiResponseWhenModelNotLoaded() = runTest {
    val engine = LiteRtLmEngine(context, LocalEngineRegistry.catalog)
    try {
      val textEvents = mutableListOf<LocalInferenceEvent>()
      engine.streamResponse("conv-1", "Hello offline", emptyList(), com.example.domain.model.InferenceConfig())
        .collect { textEvents.add(it) }
      assertEquals(1, textEvents.size)
      assertTrue(textEvents.first() is LocalInferenceEvent.ModelNotReady)

      val visionEvents = mutableListOf<LocalInferenceEvent>()
      engine.streamResponse(
        conversationId = "conv-1",
        prompt = "What is in this photo?",
        history = emptyList(),
        config = com.example.domain.model.InferenceConfig(),
        imageFilePaths = listOf("/nonexistent/sample.jpg"),
      ).collect { visionEvents.add(it) }
      assertEquals(1, visionEvents.size)
      val modelNotReady = visionEvents.first() as LocalInferenceEvent.ModelNotReady
      assertTrue(modelNotReady.title.contains("vision", ignoreCase = true))
    } finally {
      engine.close()
    }
  }

  @Test
  fun part9_fullOfflineBackupAndRestoreRecoversChatsAndMemory() = runTest {
    val conv = storage.createConversation("Offline Trip Plan", WorkspaceTag.GENERAL)
    storage.saveMessage(ChatMessage(conversationId = conv.id, role = MessageRole.USER, content = "List 3 packing items"))
    storage.saveMessage(ChatMessage(conversationId = conv.id, role = MessageRole.ASSISTANT, content = "Charger, passport, water bottle"))
    storage.saveMemoryEntry(MemoryEntry(title = "Home city", content = "Jaipur", category = MemoryCategory.FACT))

    val backupJson = storage.exportConversationsJson()
    assertTrue(backupJson.contains("Offline Trip Plan"))
    assertTrue(backupJson.contains("Jaipur"))

    storage.clearAllConversations()
    storage.clearAllMemoryEntries()
    assertTrue(storage.observeConversations().first().isEmpty())
    assertTrue(storage.observeMemoryEntries().first().isEmpty())

    val restored = storage.restoreBackupJson(backupJson).getOrThrow()
    assertEquals(1, restored.conversationsRestored)
    assertEquals(2, restored.messagesRestored)
    assertEquals(1, restored.memoriesRestored)
    assertEquals(1, storage.observeConversations().first().size)
    assertEquals("Jaipur", storage.observeMemoryEntries().first().first().content)
  }

  @Test
  fun part9_homeSubtitleReflectsActiveOfflineEngine() {
    val subtitle = context.getString(R.string.home_subtitle)
    assertTrue("Subtitle should mention LiteRT-LM", subtitle.contains("LiteRT-LM"))
    assertTrue(
      "Subtitle should not claim future engine",
      !subtitle.contains("future local inference engine", ignoreCase = true),
    )
    assertEquals("Personal AI", context.getString(R.string.app_name))
  }

  @Test
  fun contextManager_replaysFullHistoryOnFreshSessionEvenWithoutTrimming() {
    val history = listOf(
      ChatMessage(conversationId = "c2", role = MessageRole.USER, content = "My name is Aarav", timestamp = 1L),
      ChatMessage(conversationId = "c2", role = MessageRole.ASSISTANT, content = "Nice to meet you, Aarav!", timestamp = 2L),
    )

    val result = ConversationContextManager.buildPrompt(
      history = history,
      latestUserPrompt = "What is my name?",
      contextWindowTokens = 2048,
      reservedOutputTokens = 512,
    )

    assertEquals(0, result.omittedMessageCount)
    assertTrue(!result.requiresReplay)

    val freshPrompt = ConversationContextManager.resolveEffectivePrompt(
      contextResult = result,
      latestUserPrompt = "What is my name?",
      needsFreshSession = true,
    )
    assertTrue("Fresh session must replay prior turns", freshPrompt.contains("My name is Aarav"))
    assertTrue(freshPrompt.contains("What is my name?"))

    val warmPrompt = ConversationContextManager.resolveEffectivePrompt(
      contextResult = result,
      latestUserPrompt = "What is my name?",
      needsFreshSession = false,
    )
    assertEquals("What is my name?", warmPrompt)
  }

  @Test
  fun emailPromptBuilder_formatsConditionsChecklist() {
    val raw = "- Keep it under 150 words\n2. Mention refund deadline;\n• Polite firm tone\n\n* Ask for confirmation"
    val checklist = com.example.data.email.EmailPromptBuilder.formatConditionsChecklist(raw)
    assertEquals(
      "1. Keep it under 150 words\n" +
        "2. Mention refund deadline\n" +
        "3. Polite firm tone\n" +
        "4. Ask for confirmation",
      checklist,
    )
    assertEquals("", com.example.data.email.EmailPromptBuilder.formatConditionsChecklist("  ; \n  "))
  }

  @Test
  fun emailPromptBuilder_systemInstructionAndPromptsIncludeDocsAndConditions() {
    val sys = com.example.data.email.EmailPromptBuilder.buildEmailSystemInstruction(
      tone = com.example.data.email.EmailTone.FORMAL,
      language = "English",
      isExecutiveProfessional = true,
      hasDocumentContext = true,
      hasConditions = true,
    )
    assertTrue(sys.contains("executive email writer", ignoreCase = true))
    assertTrue(sys.contains("Fact accuracy:", ignoreCase = true))
    assertTrue(sys.contains("Condition compliance:", ignoreCase = true))
    assertTrue(sys.contains("[Bracketed Placeholder]"))

    val composePrompt = com.example.data.email.EmailPromptBuilder.buildComposePrompt(
      recipient = "billing@vendor.com",
      subject = "Invoice INV-402",
      purpose = "Request correction",
      mainMessage = "Please share revised invoice",
      tone = com.example.data.email.EmailTone.FORMAL,
      language = "English",
      isExecutiveProfessional = true,
      conditions = "Quote invoice number; Set deadline Friday",
      documentContext = "Invoice INV-402, Amount: $1,250, Due: 2026-12-30",
    )
    assertTrue(composePrompt.contains("1. Quote invoice number"))
    assertTrue(composePrompt.contains("2. Set deadline Friday"))
    assertTrue(composePrompt.contains("Invoice INV-402, Amount: $1,250"))

    val replyPrompt = com.example.data.email.EmailPromptBuilder.buildReplyPrompt(
      originalEmail = "Hi, can you confirm the shipment date?",
      replyType = com.example.data.email.EmailReplyType.POSITIVE,
      tone = com.example.data.email.EmailTone.POLITE,
      language = "English",
      conditions = "Confirm tracking ID; Keep short",
      documentContext = "Tracking: TRK-8821, ETA: Jan 5",
    )
    assertTrue(replyPrompt.contains("1. Confirm tracking ID"))
    assertTrue(replyPrompt.contains("2. Keep short"))
    assertTrue(replyPrompt.contains("Tracking: TRK-8821"))
  }

  @Test
  fun emailPromptBuilder_parseGeneratedEmailStripsFencesAndBoldSubject() {
    val raw = """
      ```markdown
      **Subject:** "Payment Clarification for Invoice INV-402"

      Dear Billing Team,

      Thank you for sending Invoice INV-402. Please revise the total amount.

      Best regards,
      [Your Name]
      ```
    """.trimIndent()

    val parsed = com.example.data.email.EmailPromptBuilder.parseGeneratedEmail(raw)
    assertEquals("Payment Clarification for Invoice INV-402", parsed.subject)
    assertTrue(!parsed.body.contains("```"))
    assertTrue(parsed.body.startsWith("Dear Billing Team,"))
  }

  @Test
  fun starterModelPreinstall_preferencePersistsAndEmptyAssetsReturnsEmpty() = runTest {
    val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
    val settingsRepo = com.example.data.preferences.SettingsRepository(context)
    settingsRepo.resetDefaults()
    assertTrue(!settingsRepo.isStarterModelSetupDone())
    settingsRepo.setStarterModelSetupDone(true)
    assertTrue(settingsRepo.isStarterModelSetupDone())

    val downloadManager = com.example.data.ai.ModelDownloadManager(context)
    try {
      val installed = downloadManager.installBundledAssetsIfPresent()
      assertTrue(installed.isEmpty())
    } finally {
      downloadManager.close()
    }
  }

  @Test
  fun streamingThinkTagStripper_stripsThinkingBlocksAcrossSplitChunks() {
    val stripper = com.example.data.ai.StreamingThinkTagStripper()
    val chunks = listOf("<thi", "nk>internal", " reasoning </thi", "nk>\n\nSubject: Invoice", " Update")
    val out = StringBuilder()
    chunks.forEach { out.append(stripper.consume(it)) }
    out.append(stripper.flush())
    assertEquals("Subject: Invoice Update", out.toString())

    val stripper2 = com.example.data.ai.StreamingThinkTagStripper()
    val out2 = stripper2.consume("Hello <think>never closed") + stripper2.flush()
    assertEquals("Hello ", out2)

    val stripper3 = com.example.data.ai.StreamingThinkTagStripper()
    val out3 = stripper3.consume("Direct clean answer.") + stripper3.flush()
    assertEquals("Direct clean answer.", out3)
  }

  @Test
  fun codeCopyAndWapPrompt_extractCleanCodeAndClarifyWap() {
    val md = """
      Here is the program:
      ```c
      #include <stdio.h>
      int main() {
        printf("Hi\n");
        return 0;
      }
      ```
      Explanation follows.
    """.trimIndent()
    val extracted = com.example.ui.components.extractCodeBlocksForCopy(md)
    assertTrue(extracted.startsWith("#include <stdio.h>"))
    assertTrue(extracted.endsWith("}"))
    assertTrue(!extracted.contains("```"))
    assertTrue(!extracted.contains("Here is the program:"))

    val plain = "No code fence here."
    assertEquals(plain, com.example.ui.components.extractCodeBlocksForCopy(plain))

    val streaming = "```python\nprint('ok')"
    assertEquals("print('ok')", com.example.ui.components.extractCodeBlocksForCopy(streaming))

    val prompt = com.example.data.tools.AiToolPromptBuilder.buildPrompt(
      toolId = com.example.data.tools.AiToolId.CODING,
      input = "WAP to add two numbers",
      primaryOption = "C",
      secondaryOption = "Generate Code",
      tertiaryOption = "",
    )
    assertTrue(prompt.contains("Write a Program"))
  }

  @Test
  fun chatPromptBuilder_plansCodingLetterHinglishAndFollowUpsAccurately() {
    val codingPlan = com.example.data.chat.ChatPromptBuilder.buildPlan(
      prompt = "WAP to print fibonacci in C",
      history = emptyList(),
      userTemperature = 0.6f,
      userMaxOutputTokens = 320,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 1280,
    )
    assertEquals(com.example.data.chat.ChatTaskKind.CODING, codingPlan.taskKind)
    assertTrue(codingPlan.temperature in 0.30f..0.40f)
    assertTrue(codingPlan.maxOutputTokens >= 480)
    assertTrue(codingPlan.suppressMemory)
    assertTrue(codingPlan.isolateTurn)
    assertTrue(codingPlan.modelPrompt.contains("Write a complete program"))
    assertTrue(codingPlan.systemInstruction.contains("Seetal"))
    assertTrue(codingPlan.systemInstruction.contains("in C."))
    assertTrue(codingPlan.systemInstruction.contains("Write a Program"))
    assertTrue(codingPlan.systemInstruction.contains("ONLY ONE"))

    val letterPlan = com.example.data.chat.ChatPromptBuilder.buildPlan(
      prompt = "ek leave letter likho 2 din ka",
      history = emptyList(),
      userTemperature = 0.7f,
      userMaxOutputTokens = 300,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 1280,
    )
    assertEquals(com.example.data.chat.ChatTaskKind.LETTER_OR_EMAIL, letterPlan.taskKind)
    assertTrue(letterPlan.temperature <= 0.40f)
    assertTrue(letterPlan.maxOutputTokens >= 480)
    assertTrue(letterPlan.isolateTurn)
    assertTrue(letterPlan.systemInstruction.contains("Seetal"))
    assertTrue(letterPlan.systemInstruction.contains("Subject line"))
    assertTrue(letterPlan.systemInstruction.contains("clean formal English"))

    val followUpHistory = listOf(
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "Write a leave letter", timestamp = 1L),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = "Subject: Leave Request...", timestamp = 2L),
    )
    val followUpPlan = com.example.data.chat.ChatPromptBuilder.buildPlan(
      prompt = "change that letter to 5 days",
      history = followUpHistory,
      userTemperature = 0.5f,
      userMaxOutputTokens = 384,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 2048,
    )
    assertEquals(com.example.data.chat.ChatTaskKind.LETTER_OR_EMAIL, followUpPlan.taskKind)
    assertTrue(!followUpPlan.isolateTurn)
    assertTrue(!followUpPlan.suppressMemory)

    // Unrelated general question after coding/letter history MUST be isolated so old topics don't hijack answers
    val unrelatedGeneral = com.example.data.chat.ChatPromptBuilder.buildPlan(
      prompt = "what is photosynthesis",
      history = followUpHistory,
      userTemperature = 0.5f,
      userMaxOutputTokens = 384,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 1280,
    )
    assertEquals(com.example.data.chat.ChatTaskKind.GENERAL, unrelatedGeneral.taskKind)
    assertTrue(unrelatedGeneral.isolateTurn)
    assertTrue(unrelatedGeneral.systemInstruction.contains("Seetal"))

    // Short continuation keeps prior context
    val continuationPlan = com.example.data.chat.ChatPromptBuilder.buildPlan(
      prompt = "aur batao",
      history = followUpHistory,
      userTemperature = 0.5f,
      userMaxOutputTokens = 384,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 1280,
    )
    assertTrue(!continuationPlan.isolateTurn)
  }

  @Test
  fun chatPromptBuilder_avoidsMisclassifyingGeneralQuestionsAndFixesSeetalIdentity() {
    assertEquals(
      com.example.data.chat.ChatTaskKind.GENERAL,
      com.example.data.chat.ChatPromptBuilder.classifyTask("who is the prime minister of India?"),
    )
    assertEquals(
      com.example.data.chat.ChatTaskKind.GENERAL,
      com.example.data.chat.ChatPromptBuilder.classifyTask("fever ka ilaj kya hai"),
    )
    assertEquals(
      com.example.data.chat.ChatTaskKind.GENERAL,
      com.example.data.chat.ChatPromptBuilder.classifyTask("why is the sky blue even at sunset?"),
    )
    assertEquals(
      com.example.data.chat.ChatTaskKind.GENERAL,
      com.example.data.chat.ChatPromptBuilder.classifyTask("principal amount kya hota hai"),
    )
    assertEquals(
      com.example.data.chat.ChatTaskKind.CODING,
      com.example.data.chat.ChatPromptBuilder.classifyTask("write a python program for prime number"),
    )
    assertEquals(
      com.example.data.chat.ChatTaskKind.LETTER_OR_EMAIL,
      com.example.data.chat.ChatPromptBuilder.classifyTask("write an email to my manager"),
    )

    // Identity answers must always return Seetal
    val enName = com.example.data.chat.ChatPromptBuilder.tryInstantReply("What is your name?")
    assertTrue(enName != null && enName.contains("Seetal"))
    val hinglishName = com.example.data.chat.ChatPromptBuilder.tryInstantReply("tumhara naam kya hai?")
    assertTrue(hinglishName != null && hinglishName.contains("Seetal"))
    val hiName = com.example.data.chat.ChatPromptBuilder.tryInstantReply("आपका नाम क्या है?")
    assertTrue(hiName != null && hiName.contains("Seetal"))
    // Don't hijack letter/code prompts mentioning "yourself" or "name"
    assertEquals(
      null,
      com.example.data.chat.ChatPromptBuilder.tryInstantReply("write a letter introducing yourself"),
    )

    // Exact deterministic math
    val mathReply = com.example.data.chat.ChatPromptBuilder.tryInstantReply("25 * 48")
    assertTrue(mathReply != null && mathReply.contains("1200"))
    val hinglishMath = com.example.data.chat.ChatPromptBuilder.tryInstantReply("25 * 48 kitna hota hai")
    assertTrue(hinglishMath != null && hinglishMath.contains("1200"))

    // Date query returns real formatted year
    val dateReply = com.example.data.chat.ChatPromptBuilder.tryInstantReply("aaj ki date kya hai")
    assertTrue(dateReply != null && dateReply.contains("20"))
  }

  @Test
  fun chatPromptBuilder_handlesSelfInfoHumanTalkCommonLogicAndOnlineGate() = runTest {
    // Full self-knowledge & how to teach Seetal
    val selfReply = com.example.data.chat.ChatPromptBuilder.tryInstantReply("apne bare me batao")
    assertTrue(selfReply != null && selfReply.contains("Seetal") && selfReply.contains("Memory") && selfReply.contains("background"))
    val teachReply = com.example.data.chat.ChatPromptBuilder.tryInstantReply("tumhe kaise sikhau")
    assertTrue(teachReply != null && teachReply.contains("Memory"))

    // Natural human conversation
    val greet = com.example.data.chat.ChatPromptBuilder.tryInstantReply("hi")
    assertTrue(greet != null && greet.contains("Seetal"))
    val howAreYou = com.example.data.chat.ChatPromptBuilder.tryInstantReply("kaise ho")
    assertTrue(howAreYou != null && howAreYou.contains("theek"))
    val thanks = com.example.data.chat.ChatPromptBuilder.tryInstantReply("thank you")
    assertTrue(thanks != null && thanks.contains("welcome"))
    val bye = com.example.data.chat.ChatPromptBuilder.tryInstantReply("bye")
    assertTrue(bye != null && bye.contains("Bye"))

    // Common logic (classic 9.11 vs 9.9 trap, percentages, discount, leap year, hours)
    val cmpTrap = com.example.data.chat.ChatPromptBuilder.tryInstantReply("which is bigger: 9.11 or 9.9")
    assertTrue(cmpTrap != null && cmpTrap.startsWith("**9.9**"))
    val hinglishCmp = com.example.data.chat.ChatPromptBuilder.tryInstantReply("9.11 ya 9.9 me kaun bada hai")
    assertTrue(hinglishCmp != null && hinglishCmp.startsWith("**9.9**"))
    val pct = com.example.data.chat.ChatPromptBuilder.tryInstantReply("20% of 500")
    assertTrue(pct != null && pct.contains("100"))
    val disc = com.example.data.chat.ChatPromptBuilder.tryInstantReply("15% discount on 1000")
    assertTrue(disc != null && disc.contains("850"))
    val leap = com.example.data.chat.ChatPromptBuilder.tryInstantReply("is 2024 a leap year")
    assertTrue(leap != null && leap.contains("Yes"))
    val notLeap = com.example.data.chat.ChatPromptBuilder.tryInstantReply("2026 leap year hai kya")
    assertTrue(notLeap != null && notLeap.contains("Nahi"))
    val mins = com.example.data.chat.ChatPromptBuilder.tryInstantReply("how many minutes in 3 hours")
    assertTrue(mins != null && mins.contains("180"))

    // Online lookup gate saves data: skips greetings, code, letters, math, identity
    assertTrue(!com.example.data.chat.ChatPromptBuilder.shouldUseOnlineLookup("hi"))
    assertTrue(!com.example.data.chat.ChatPromptBuilder.shouldUseOnlineLookup("write a python program for prime"))
    assertTrue(!com.example.data.chat.ChatPromptBuilder.shouldUseOnlineLookup("25 * 48"))
    assertTrue(!com.example.data.chat.ChatPromptBuilder.shouldUseOnlineLookup("tumhara naam kya hai"))
    assertTrue(com.example.data.chat.ChatPromptBuilder.shouldUseOnlineLookup("who is the president of India?"))
    assertTrue(com.example.data.chat.ChatPromptBuilder.shouldUseOnlineLookup("photosynthesis kya hai"))

    // Active answer lookup may continue in background when permitted, while offline or explicit disable blocks all calls
    assertTrue(
      com.example.data.ai.OnlineKnowledgeFetcher.isFetchPermittedForTesting(
        isAppInForeground = false,
        isOnline = true,
        allowBackgroundDuringAnswer = true,
      )
    )
    val bgBlockedResult = com.example.data.ai.OnlineKnowledgeFetcher.fetchQuickFact(
      rawPrompt = "who is Albert Einstein",
      isAppInForeground = false,
      isOnline = true,
      allowBackgroundDuringAnswer = false,
    )
    assertEquals(null, bgBlockedResult)
    val offlineBlockedResult = com.example.data.ai.OnlineKnowledgeFetcher.fetchQuickFact(
      rawPrompt = "who is Albert Einstein",
      isAppInForeground = false,
      isOnline = false,
      allowBackgroundDuringAnswer = true,
    )
    assertEquals(null, offlineBlockedResult)

    // Query cleaner & Wikipedia/DDG JSON parsers
    assertEquals(
      "Albert Einstein",
      com.example.data.ai.OnlineKnowledgeFetcher.cleanSearchQuery("who is Albert Einstein?"),
    )
    val wikiJson = """{"query":{"pages":[{"title":"India","extract":"India is a country in South Asia. It is the seventh-largest country by area."}]}}"""
    val wikiParsed = com.example.data.ai.OnlineKnowledgeFetcher.parseWikipediaExtract(wikiJson, "en")
    assertTrue(wikiParsed != null && wikiParsed.title == "India" && wikiParsed.sourceName == "Wikipedia")

    val ddgJson = """{"Heading":"Mars","AbstractSource":"Wikipedia","AbstractText":"Mars is the fourth planet from the Sun and the second-smallest planet.","AbstractURL":"https://en.wikipedia.org/wiki/Mars"}"""
    val ddgParsed = com.example.data.ai.OnlineKnowledgeFetcher.parseDuckDuckGoJson(ddgJson)
    assertTrue(ddgParsed != null && ddgParsed.title == "Mars")

    // General chat keeps user-taught Memory enabled while still isolating old history
    val genPlan = com.example.data.chat.ChatPromptBuilder.buildPlan(
      prompt = "explain gravity simply",
      history = listOf(ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = "Old code", timestamp = 1L)),
      userTemperature = 0.5f,
      userMaxOutputTokens = 384,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 1280,
      onlineContext = "Gravity (Wikipedia): Gravity is a fundamental interaction.",
    )
    assertTrue(genPlan.isolateTurn)
    assertTrue(!genPlan.suppressMemory)
    assertTrue(genPlan.modelPrompt.contains("Wikipedia"))
    val refIdx = genPlan.modelPrompt.indexOf("Reference fact:")
    val qIdx = genPlan.modelPrompt.indexOf("Question: explain gravity simply")
    assertTrue("Expected reference fact BEFORE question for recency focus", refIdx in 0 until qIdx)
    assertTrue(genPlan.systemInstruction.length < 280)

    // Online lookup gate skips live/personal/advice queries
    assertTrue(!com.example.data.chat.ChatPromptBuilder.shouldUseOnlineLookup("today weather in Delhi?"))
    assertTrue(!com.example.data.chat.ChatPromptBuilder.shouldUseOnlineLookup("aaj mausam kaisa hai?"))
    assertTrue(!com.example.data.chat.ChatPromptBuilder.shouldUseOnlineLookup("gold rate today?"))
    assertTrue(!com.example.data.chat.ChatPromptBuilder.shouldUseOnlineLookup("mujhe bukhar hai kya karu?"))
    assertTrue(!com.example.data.chat.ChatPromptBuilder.shouldUseOnlineLookup("tell me a joke?"))

    // Relevance filter rejects unrelated articles, disambiguation, and unrequested List-of pages
    assertTrue(
      !com.example.data.ai.OnlineKnowledgeFetcher.isRelevantResult(
        query = "photosynthesis",
        title = "Quantum mechanics",
        snippet = "Quantum mechanics is a fundamental theory in physics.",
      )
    )
    assertTrue(
      !com.example.data.ai.OnlineKnowledgeFetcher.isRelevantResult(
        query = "Mercury",
        title = "Mercury",
        snippet = "Mercury may refer to: Mercury (planet), Mercury (element), Mercury (mythology).",
      )
    )
    assertTrue(
      !com.example.data.ai.OnlineKnowledgeFetcher.isRelevantResult(
        query = "planets",
        title = "List of planets in Star Wars",
        snippet = "This is a list of fictional planets in Star Wars.",
      )
    )
    assertTrue(
      com.example.data.ai.OnlineKnowledgeFetcher.isRelevantResult(
        query = "list of planets",
        title = "List of planets in the Solar System",
        snippet = "The Solar System has eight planets orbiting the Sun.",
      )
    )
    assertTrue(
      com.example.data.ai.OnlineKnowledgeFetcher.isRelevantResult(
        query = "Albert Einstein",
        title = "Albert Einstein",
        snippet = "Albert Einstein was a German-born theoretical physicist who developed relativity.",
      )
    )

    // MediaWiki search results sorted by `index`, not array order; skips irrelevant top entry
    val multiWikiJson = """
      {"query":{"pages":[
        {"index":2,"title":"Photosynthesis","extract":"Photosynthesis is a process used by plants to convert light energy into chemical energy."},
        {"index":1,"title":"Plants","extract":"Plants may refer to: Botany, Industrial plant."}
      ]}}
    """.trimIndent()
    val chosen = com.example.data.ai.OnlineKnowledgeFetcher.parseWikipediaExtract(
      jsonText = multiWikiJson,
      lang = "en",
      query = "photosynthesis",
    )
    assertTrue(chosen != null && chosen.title == "Photosynthesis")

    // forceFreshSession defaults to false and toggles cleanly
    assertTrue(!com.example.domain.model.InferenceConfig().forceFreshSession)
    assertTrue(com.example.domain.model.InferenceConfig(forceFreshSession = true).forceFreshSession)
  }

  @Test
  fun contextManager_avoidsTrailingAssistantMarkerAndBudgetsSystemTokens() {
    val history = listOf(
      ChatMessage(conversationId = "c3", role = MessageRole.USER, content = "Hello " + "world ".repeat(150), timestamp = 1L),
      ChatMessage(conversationId = "c3", role = MessageRole.ASSISTANT, content = "Hi " + "there ".repeat(150), timestamp = 2L),
      ChatMessage(conversationId = "c3", role = MessageRole.USER, content = "Recent question", timestamp = 3L),
      ChatMessage(conversationId = "c3", role = MessageRole.ASSISTANT, content = "Recent answer", timestamp = 4L),
    )
    val result = ConversationContextManager.buildPrompt(
      history = history,
      latestUserPrompt = "Follow up",
      contextWindowTokens = 1024,
      reservedOutputTokens = 384,
      systemPromptTokens = 300,
    )
    assertTrue("Expected no trailing Assistant: marker", !result.formattedPrompt.endsWith("Assistant:"))
    assertTrue(result.formattedPrompt.contains("Current request:\nFollow up"))
    assertTrue(result.omittedMessageCount > 0)
  }

  @Test
  fun streamingThinkTagStripper_stripsAndStopsAtEndMarkersAcrossChunks() {
    val stripper = com.example.data.ai.StreamingThinkTagStripper()
    val part1 = stripper.consume("Hello world<|im_")
    val part2 = stripper.consume("end|>duplicate garbage that must never appear")
    val tail = stripper.flush()
    assertEquals("Hello world", part1 + part2 + tail)
    assertTrue(stripper.hitEndMarker)
  }

  @Test
  fun repetitionLoopGuard_stopsDuplicateCodeBlocksAndLineLoops() {
    val guard = com.example.data.ai.RepetitionLoopGuard()

    val oneCleanProgram = """
      ```c
      #include <stdio.h>
      int main() {
          int a = 5, b = 10;
          printf("Sum = %d\n", a + b);
          return 0;
      }
      ```
      This program adds two integers and prints the result.
    """.trimIndent()
    assertEquals(com.example.data.ai.LoopCheckResult.Ok, guard.check(oneCleanProgram))

    val duplicateProgram = """
      ```c
      #include <stdio.h>
      int main() {
          int a = 5, b = 10;
          printf("Sum = %d\n", a + b);
          return 0;
      }
      ```
      ```c
      #include <stdio.h>
      int main() {
          int a = 5, b = 10;
          printf("Sum = %d\n", a + b);
          return 0;
      }
      ```
    """.trimIndent()
    val dupResult = guard.check(duplicateProgram)
    assertTrue("Expected StopAndTruncate on duplicate fenced block", dupResult is com.example.data.ai.LoopCheckResult.StopAndTruncate)
    val trimmed = duplicateProgram.substring(0, (dupResult as com.example.data.ai.LoopCheckResult.StopAndTruncate).cleanLength).trim()
    assertEquals(1, Regex("```c").findAll(trimmed).count())

    val lineLoop = (1..3).joinToString("\n") {
      "printf(\"Hello World %d\\n\", i);"
    } + "\n" + (1..3).joinToString("\n") {
      "printf(\"Hello World %d\\n\", i);"
    }
    assertTrue(guard.check(lineLoop) is com.example.data.ai.LoopCheckResult.StopAndTruncate)

    val phraseLoop = "The quick answer explains how recursion works clearly. " +
      "The quick answer explains how recursion works clearly. "
    assertTrue(guard.check(phraseLoop) is com.example.data.ai.LoopCheckResult.StopAndTruncate)
  }

  @Test
  fun storageAutoDelete_defaultsTo7DaysAndPurgesOnlyExpiredDataAndOrphans() = runTest {
    assertEquals(7, com.example.domain.model.AppSettings().autoDeleteDays)

    val now = 1_800_000_000_000L
    val eightDaysAgo = now - (8L * 86_400_000L)
    val twoDaysAgo = now - (2L * 86_400_000L)

    val attDir = File(context.filesDir, "attachments").apply { mkdirs() }
    val docDir = File(context.filesDir, "documents").apply { mkdirs() }
    val modelsDir = File(context.filesDir, "models").apply { mkdirs() }

    val oldPhotoFile = File(attDir, "old_photo.jpg").apply { writeBytes(ByteArray(512) { 1 }) }
    val freshPhotoFile = File(attDir, "fresh_photo.jpg").apply { writeBytes(ByteArray(512) { 2 }) }
    val orphanPhotoFile = File(attDir, "orphan_photo.jpg").apply { writeBytes(ByteArray(256) { 3 }) }
    val oldPdfFile = File(docDir, "old_doc.pdf").apply { writeBytes(ByteArray(1024) { 4 }) }
    val freshPdfFile = File(docDir, "fresh_doc.pdf").apply { writeBytes(ByteArray(1024) { 5 }) }
    val modelFile = File(modelsDir, "starter.litertlm").apply { writeBytes(ByteArray(2048) { 9 }) }

    // Seed old conversation + photo
    val oldConv = storage.createConversation("Old Chat")
    storage.saveMessage(
      ChatMessage(
        conversationId = oldConv.id,
        role = MessageRole.USER,
        content = "Old message",
        timestamp = eightDaysAgo,
        attachments = listOf(
          Attachment(
            id = "att-old",
            name = "old_photo.jpg",
            uriString = android.net.Uri.fromFile(oldPhotoFile).toString(),
            mimeType = "image/jpeg",
            type = AttachmentType.IMAGE,
            sizeBytes = oldPhotoFile.length(),
            addedAt = eightDaysAgo,
          )
        ),
      )
    )
    db.chatDao().updateConversationMeta(oldConv.id, eightDaysAgo, 1, "Old message")

    // Seed fresh conversation + photo
    val freshConv = storage.createConversation("Fresh Chat")
    storage.saveMessage(
      ChatMessage(
        conversationId = freshConv.id,
        role = MessageRole.USER,
        content = "Fresh message",
        timestamp = twoDaysAgo,
        attachments = listOf(
          Attachment(
            id = "att-fresh",
            name = "fresh_photo.jpg",
            uriString = android.net.Uri.fromFile(freshPhotoFile).toString(),
            mimeType = "image/jpeg",
            type = AttachmentType.IMAGE,
            sizeBytes = freshPhotoFile.length(),
            addedAt = twoDaysAgo,
          )
        ),
      )
    )
    db.chatDao().updateConversationMeta(freshConv.id, twoDaysAgo, 1, "Fresh message")

    // Seed old & fresh PDF documents
    storage.saveDocumentWithChunks(
      DocumentRecord(
        id = "doc-old",
        attachmentId = "att-doc-old",
        fileName = "old_doc.pdf",
        uriString = android.net.Uri.fromFile(oldPdfFile).toString(),
        mimeType = "application/pdf",
        format = DocumentFormat.PDF,
        sizeBytes = oldPdfFile.length(),
        chunkCount = 1,
        createdAt = eightDaysAgo,
        updatedAt = eightDaysAgo,
      ),
      listOf(com.example.domain.model.DocumentChunk(id = "ch-old", documentId = "doc-old", chunkIndex = 0, content = "Old PDF")),
    )
    storage.saveDocumentWithChunks(
      DocumentRecord(
        id = "doc-fresh",
        attachmentId = "att-doc-fresh",
        fileName = "fresh_doc.pdf",
        uriString = android.net.Uri.fromFile(freshPdfFile).toString(),
        mimeType = "application/pdf",
        format = DocumentFormat.PDF,
        sizeBytes = freshPdfFile.length(),
        chunkCount = 1,
        createdAt = twoDaysAgo,
        updatedAt = twoDaysAgo,
      ),
      listOf(com.example.domain.model.DocumentChunk(id = "ch-fresh", documentId = "doc-fresh", chunkIndex = 0, content = "Fresh PDF")),
    )

    // Saved memory must never be auto-deleted
    storage.saveMemoryEntry(MemoryEntry(title = "My Name", content = "Rahul", category = MemoryCategory.FACT))

    // retentionDays = 0 disables cleanup
    val offSummary = storage.purgeExpiredData(retentionDays = 0, nowMs = now)
    assertEquals(0, offSummary.totalDeletedItems)
    assertTrue(oldPhotoFile.exists())

    // retentionDays = 7 deletes expired chat, photo, PDF, and orphan file while preserving fresh items, memory & model
    val summary = storage.purgeExpiredData(retentionDays = 7, nowMs = now)
    assertEquals(1, summary.deletedConversations)
    assertEquals(1, summary.deletedDocuments)
    assertTrue(summary.deletedOrphanFiles >= 1)
    assertTrue(!oldPhotoFile.exists())
    assertTrue(!oldPdfFile.exists())
    assertTrue(!orphanPhotoFile.exists())
    assertTrue(freshPhotoFile.exists())
    assertTrue(freshPdfFile.exists())
    assertTrue(modelFile.exists())
    assertEquals(null, storage.getConversation(oldConv.id))
    assertNotNull(storage.getConversation(freshConv.id))
    assertEquals(1, storage.getEnabledMemoryEntries().size)

    // Deleting the remaining fresh conversation must also remove its disk photo
    storage.deleteConversation(freshConv.id)
    assertTrue(!freshPhotoFile.exists())
  }

  @Test
  fun liteRtLmEngineConfigUsesNoCacheDirectiveToAvoid950MbDiskCache() {
    assertEquals(":nocache", LiteRtLmEngine.resolvedEngineCacheDir())
    assertEquals(":nocache", LiteRtLmEngine.NO_CACHE_DIRECTIVE)
    assertTrue(StorageInspector.isEngineDiskCacheArtifact("gemma-4-E2B-it.litertlm.xnnpack_cache"))
    assertTrue(StorageInspector.isEngineDiskCacheArtifact("gemma_mldrift_weight_cache.bin"))
    assertTrue(StorageInspector.isEngineDiskCacheArtifact("gemma_mldrift_program_cache.bin"))
    assertTrue(!StorageInspector.isEngineDiskCacheArtifact("gemma-4-E2B-it.litertlm"))
    assertTrue(!StorageInspector.isEngineDiskCacheArtifact("gemma-4-E4B-it.litertlm.part"))
  }

  @Test
  fun storageInspectorReclaimsLegacyEngineDiskCacheWhilePreservingModels() = runTest {
    val legacyDir = File(context.cacheDir, "litertlm_cache").apply { mkdirs() }
    val staleXnnpack = File(legacyDir, "gemma-4-E2B-it.litertlm.xnnpack_cache").apply {
      writeBytes(ByteArray(4096))
    }
    val staleMldriftWeight = File(context.cacheDir, "gemma_mldrift_weight_cache.bin").apply {
      writeBytes(ByteArray(2048))
    }
    val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
    val strayModelDirCache = File(modelsDir, "gemma-4-E2B-it.litertlm.xnnpack_cache").apply {
      writeBytes(ByteArray(1024))
    }
    val realModel = File(modelsDir, "gemma-4-E2B-it.litertlm").apply {
      writeBytes(ByteArray(2048))
    }
    val partialDownload = File(modelsDir, "gemma-4-E4B-it.litertlm.part").apply {
      writeBytes(ByteArray(1024))
    }

    val freed = StorageInspector.clearExpiredTempFiles(context)

    assertTrue(freed >= 7168L)
    assertTrue(!legacyDir.exists())
    assertTrue(!staleXnnpack.exists())
    assertTrue(!staleMldriftWeight.exists())
    assertTrue(!strayModelDirCache.exists())
    assertTrue(realModel.exists())
    assertTrue(partialDownload.exists())
  }

  @Test
  fun standbyConversationSignatureMatchesDefaultGeneralChatPlan() {
    val fixedNow = 1_767_100_000_000L
    val standbyInstruction = com.example.data.chat.ChatPromptBuilder.defaultStandbySystemInstruction(nowMillis = fixedNow)
    val plan = com.example.data.chat.ChatPromptBuilder.buildPlan(
      prompt = "Suggest five ways to improve daily focus",
      history = emptyList(),
      userTemperature = 0.4f,
      userMaxOutputTokens = 1024,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 4096,
      nowMillis = fixedNow,
    )
    assertEquals(plan.systemInstruction, standbyInstruction)
    assertEquals(
      LiteRtLmEngine.buildBaseConversationSignature(
        temperature = 0.4f,
        topK = 20,
        topP = 0.88f,
        effectiveSystemInstruction = standbyInstruction,
      ),
      LiteRtLmEngine.buildBaseConversationSignature(
        temperature = plan.temperature,
        topK = plan.topK,
        topP = plan.topP,
        effectiveSystemInstruction = plan.systemInstruction,
      ),
    )
    assertEquals("__standby_warm_conversation__", LiteRtLmEngine.STANDBY_CONVERSATION_ID)
  }

  @Test
  fun devicePerformanceTunerLightweightDefaultsProduceValidProfile() {
    val profile = com.example.data.ai.DevicePerformanceTuner.lightweightDefaults()
    assertTrue(profile.totalCores >= 1)
    assertTrue(profile.recommendedCpuThreads >= 1)
    assertTrue(profile.recommendedContextLength >= 1024)
    assertTrue(profile.summaryLabel.isNotBlank())
  }
}
