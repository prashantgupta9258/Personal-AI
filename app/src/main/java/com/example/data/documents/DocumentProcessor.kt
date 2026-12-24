package com.example.data.documents

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.domain.model.Attachment
import com.example.domain.model.AttachmentType
import com.example.domain.model.DocumentChunk
import com.example.domain.model.DocumentFormat
import com.example.domain.model.DocumentRecord
import com.example.domain.model.DocumentProcessingStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

data class ProcessedDocumentBundle(
  val attachment: Attachment,
  val document: DocumentRecord,
  val chunks: List<DocumentChunk>,
)

/**
 * Coordinates safe SAF copying, format validation, extensible parser dispatch,
 * overlapping chunk creation, and local document storage management.
 */
object DocumentProcessor {
  private const val DOCUMENTS_DIR = "documents"

  private val pdfParser = PdfDocumentParser()
  private val parsers: Map<DocumentFormat, DocumentParser> = buildMap {
    listOf(
      pdfParser,
      DocxDocumentParser(),
      XlsxDocumentParser(),
      PptxDocumentParser(),
      TxtDocumentParser(),
      CsvDocumentParser(),
    ).forEach { parser ->
      parser.supportedFormats.forEach { format -> put(format, parser) }
    }
  }

  private fun getDocumentsDir(context: Context): File =
    File(context.filesDir, DOCUMENTS_DIR).apply { if (!exists()) mkdirs() }

  suspend fun importAndProcess(
    context: Context,
    sourceUri: Uri,
    stripMetadataHint: Boolean = false,
    onProgress: (stage: String, fraction: Float) -> Unit = { _, _ -> },
  ): Result<ProcessedDocumentBundle> = withContext(Dispatchers.IO) {
    var copiedFile: File? = null
    runCatching {
      val resolver = context.contentResolver
      val rawMime = resolver.getType(sourceUri)
      var displayName = "document_${System.currentTimeMillis()}"
      var reportedSize = 0L

      resolver.query(sourceUri, null, null, null, null)?.use { cursor ->
        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (cursor.moveToFirst()) {
          if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
            displayName = cursor.getString(nameIdx).ifBlank { displayName }
          }
          if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
            reportedSize = cursor.getLong(sizeIdx)
          }
        }
      }

      val format = DocumentValidation.detectFormat(rawMime, displayName)
        ?: throw DocumentParseException.UnsupportedFormat(
          "Unsupported format for \"$displayName\". Please select a PDF, DOCX, XLSX, PPTX, TXT, or CSV file."
        )

      if (reportedSize > DocumentValidation.MAX_DOCUMENT_BYTES) {
        throw DocumentParseException.FileTooLarge(
          "\"$displayName\" exceeds the 100 MB on-device safety limit."
        )
      }

      onProgress("Copying file to private storage…", 0.05f)
      val baseDir = getDocumentsDir(context)
      val safeSuffix = displayName
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .replace(Regex("[^a-zA-Z0-9._-]"), "_")
        .trimStart('.', '_')
        .take(80)
        .ifBlank { "document.${format.extension}" }
      val targetFile = File(baseDir, "${UUID.randomUUID().toString().take(8)}_$safeSuffix")
      if (!targetFile.canonicalPath.startsWith(baseDir.canonicalPath + File.separator)) {
        throw DocumentParseException.CorruptedFile("Invalid destination path for document.")
      }
      copiedFile = targetFile

      val input = resolver.openInputStream(sourceUri)
        ?: throw DocumentParseException.CorruptedFile("Unable to open selected document stream.")

      var totalWritten = 0L
      input.use { inStream ->
        FileOutputStream(targetFile).use { outStream ->
          val buffer = ByteArray(16_384)
          while (true) {
            val read = inStream.read(buffer)
            if (read <= 0) break
            totalWritten += read
            if (totalWritten > DocumentValidation.MAX_DOCUMENT_BYTES) {
              throw DocumentParseException.FileTooLarge(
                "\"$displayName\" exceeds the 100 MB on-device safety limit."
              )
            }
            outStream.write(buffer, 0, read)
          }
        }
      }

      // Validate file magic bytes / binary guard before dispatching parser
      DocumentValidation.validateHeader(targetFile, format).getOrThrow()

      val cleanMime = DocumentValidation.sanitizeMimeType(rawMime, format)
      val finalName = if (stripMetadataHint && displayName.length > 56) {
        "doc_${targetFile.name.take(6)}.${format.extension}"
      } else {
        displayName
      }
      val fileSize = targetFile.length().coerceAtLeast(reportedSize)
      val attachment = Attachment(
        name = finalName,
        uriString = Uri.fromFile(targetFile).toString(),
        mimeType = cleanMime,
        type = AttachmentType.DOCUMENT,
        sizeBytes = fileSize,
      )

      val parser = parsers[format]
        ?: throw DocumentParseException.UnsupportedFormat("No parser registered for ${format.label}.")

      val parseOutcome = parser.parse(context, targetFile, finalName, onProgress)
      val docId = UUID.randomUUID().toString()
      val now = System.currentTimeMillis()

      if (parseOutcome.isFailure) {
        val err = parseOutcome.exceptionOrNull()
        val status = when (err) {
          is DocumentParseException.PasswordProtected -> DocumentProcessingStatus.PASSWORD_PROTECTED
          is DocumentParseException.EmptyDocument -> DocumentProcessingStatus.EMPTY
          else -> DocumentProcessingStatus.ERROR
        }
        val failedRecord = DocumentRecord(
          id = docId,
          attachmentId = attachment.id,
          fileName = finalName,
          uriString = attachment.uriString,
          mimeType = cleanMime,
          format = format,
          sizeBytes = fileSize,
          status = status,
          errorMessage = err?.message ?: "Failed to parse document.",
          createdAt = now,
          updatedAt = now,
        )
        return@runCatching ProcessedDocumentBundle(
          attachment = attachment,
          document = failedRecord,
          chunks = emptyList(),
        )
      }

      val parsed = parseOutcome.getOrThrow()
      onProgress("Chunking & indexing locally…", 0.96f)
      val chunks = DocumentChunker.chunkSections(docId, parsed.sections)

      val status = when {
        format == DocumentFormat.PDF && parsed.metadata.isScanned && chunks.isEmpty() ->
          DocumentProcessingStatus.SCANNED_PDF
        chunks.isEmpty() ->
          DocumentProcessingStatus.EMPTY
        else ->
          DocumentProcessingStatus.READY
      }

      val scannedPagesNote = when {
        status == DocumentProcessingStatus.SCANNED_PDF ->
          "No selectable text found. Run Offline OCR on this PDF to extract text."
        format == DocumentFormat.PDF && parsed.metadata.scannedPageNumbers.isNotEmpty() -> {
          val preview = parsed.metadata.scannedPageNumbers.take(6).joinToString(", ")
          val extra = if (parsed.metadata.scannedPageNumbers.size > 6) "…" else ""
          "Mixed PDF: page(s) $preview$extra have little/no selectable text and may need Offline OCR."
        }
        else -> ""
      }

      val record = DocumentRecord(
        id = docId,
        attachmentId = attachment.id,
        fileName = finalName,
        uriString = attachment.uriString,
        mimeType = cleanMime,
        format = format,
        sizeBytes = fileSize,
        pageCount = parsed.metadata.pageCount,
        wordCount = parsed.totalWords,
        chunkCount = chunks.size,
        rowCount = parsed.metadata.rowCount,
        author = parsed.metadata.author,
        title = parsed.metadata.title,
        subject = parsed.metadata.subject,
        status = status,
        errorMessage = scannedPagesNote,
        isScanned = parsed.metadata.isScanned,
        usedOcr = parsed.metadata.usedOcr,
        previewText = parsed.previewText,
        csvHeaders = parsed.metadata.csvHeaders,
        createdAt = now,
        updatedAt = now,
      )

      ProcessedDocumentBundle(attachment = attachment, document = record, chunks = chunks)
    }.onFailure {
      // Clean up partial copy if validation or stream failed before persisting record
      runCatching { copiedFile?.delete() }
    }
  }

  /**
   * Runs offline ML Kit OCR across scanned/missing pages of a PDF while preserving selectable
   * text pages on mixed PDFs, then re-chunks the merged pages in exact order.
   */
  suspend fun runOcrOnPdf(
    document: DocumentRecord,
    context: Context? = null,
    onProgress: (stage: String, fraction: Float) -> Unit = { _, _ -> },
  ): Result<Pair<DocumentRecord, List<DocumentChunk>>> = withContext(Dispatchers.IO) {
    runCatching {
      val file = resolveFile(document.uriString)
        ?: error("PDF file is missing from local storage.")
      var existingSections: List<ParsedSection> = emptyList()
      var missingPages: List<Int> = emptyList()
      if (context != null) {
        val textPass = pdfParser.parse(context, file, document.fileName) { _, _ -> }.getOrNull()
        if (textPass != null && textPass.sections.isNotEmpty() && textPass.metadata.scannedPageNumbers.isNotEmpty()) {
          existingSections = textPass.sections
          missingPages = textPass.metadata.scannedPageNumbers
        }
      }
      val parsed = pdfParser.extractScannedPdfWithOcr(
        file = file,
        targetPages = missingPages,
        existingTextSections = existingSections,
        onProgress = onProgress,
      ).getOrThrow()
      val chunks = DocumentChunker.chunkSections(document.id, parsed.sections)
      val unreadableNote = when {
        chunks.isEmpty() -> "No readable text detected by offline OCR."
        parsed.metadata.scannedPageNumbers.isNotEmpty() -> {
          val preview = parsed.metadata.scannedPageNumbers.take(6).joinToString(", ")
          "Offline OCR finished; page(s) $preview still had no readable text."
        }
        else -> ""
      }
      val updated = document.copy(
        wordCount = parsed.totalWords,
        chunkCount = chunks.size,
        status = if (chunks.isNotEmpty()) DocumentProcessingStatus.READY else DocumentProcessingStatus.EMPTY,
        errorMessage = unreadableNote,
        isScanned = true,
        usedOcr = true,
        previewText = parsed.previewText,
        updatedAt = System.currentTimeMillis(),
      )
      updated to chunks
    }
  }

  fun resolveFile(uriString: String?): File? {
    if (uriString.isNullOrBlank()) return null
    val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
    if (uri.scheme == "file" && uri.path != null) {
      return File(uri.path!!).takeIf { it.exists() && it.isFile }
    }
    return null
  }

  /**
   * Computes a streaming SHA-256 hex digest without loading the whole document into RAM.
   */
  fun computeSha256(file: File): String? = runCatching {
    if (!file.exists() || !file.isFile) return@runCatching null
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(16_384)
    FileInputStream(file).use { input ->
      while (true) {
        val read = input.read(buffer)
        if (read <= 0) break
        digest.update(buffer, 0, read)
      }
    }
    digest.digest().joinToString("") { b -> "%02x".format(b) }
  }.getOrNull()

  /**
   * Checks whether [candidateFile] is byte-for-byte identical to any existing document in
   * [existingDocs] (pairs of `documentId to file`), pre-filtering by exact file size before hashing.
   * Returns the matching documentId, or `null` if unique.
   */
  fun findDuplicateByHash(
    candidateFile: File,
    existingDocs: List<Pair<String, File>>,
  ): String? {
    if (!candidateFile.exists() || !candidateFile.isFile || candidateFile.length() == 0L) return null
    val candidateSize = candidateFile.length()
    val sizeMatches = existingDocs.filter { (_, f) ->
      f.exists() && f.isFile && f.canonicalPath != candidateFile.canonicalPath && f.length() == candidateSize
    }
    if (sizeMatches.isEmpty()) return null
    val candidateHash = computeSha256(candidateFile) ?: return null
    return sizeMatches.firstOrNull { (_, f) -> computeSha256(f) == candidateHash }?.first
  }

  fun calculateStorageBytes(context: Context): Long {
    val dir = File(context.filesDir, DOCUMENTS_DIR)
    if (!dir.exists()) return 0L
    return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
  }
}
