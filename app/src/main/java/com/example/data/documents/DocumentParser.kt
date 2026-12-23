package com.example.data.documents

import android.content.Context
import com.example.domain.model.DocumentFormat
import java.io.File

/**
 * A logical unit extracted from a document (e.g. a PDF page, a DOCX heading section,
 * a paginated TXT block, or a CSV row batch) preserving traceable source references.
 */
data class ParsedSection(
  val pageNumber: Int,
  val sectionTitle: String,
  val content: String,
)

data class DocumentMetadata(
  val title: String = "",
  val author: String = "",
  val subject: String = "",
  val pageCount: Int = 0,
  val rowCount: Int = 0,
  val csvHeaders: List<String> = emptyList(),
  val isScanned: Boolean = false,
  val usedOcr: Boolean = false,
  val isPasswordProtected: Boolean = false,
  val scannedPageNumbers: List<Int> = emptyList(),
)

data class ParsedDocument(
  val format: DocumentFormat,
  val sections: List<ParsedSection>,
  val metadata: DocumentMetadata,
) {
  val totalWords: Int
    get() = sections.sumOf { section ->
      val trimmed = section.content.trim()
      if (trimmed.isEmpty()) 0 else trimmed.split(Regex("\\s+")).size
    }

  val previewText: String
    get() = sections
      .asSequence()
      .map { it.content.trim() }
      .firstOrNull { it.isNotEmpty() }
      .orEmpty()
      .take(420)
}

/**
 * Extensible parser contract so additional formats (e.g. PPTX, EPUB, XLSX, Markdown)
 * can be registered in [DocumentProcessor] without altering chat or retrieval layers.
 */
interface DocumentParser {
  val supportedFormats: Set<DocumentFormat>

  suspend fun parse(
    context: Context,
    file: File,
    fileName: String,
    onProgress: (stage: String, fraction: Float) -> Unit = { _, _ -> },
  ): Result<ParsedDocument>
}

sealed class DocumentParseException(message: String, cause: Throwable? = null) : Exception(message, cause) {
  class UnsupportedFormat(message: String) : DocumentParseException(message)
  class PasswordProtected(message: String, cause: Throwable? = null) : DocumentParseException(message, cause)
  class CorruptedFile(message: String, cause: Throwable? = null) : DocumentParseException(message, cause)
  class EmptyDocument(message: String) : DocumentParseException(message)
  class FileTooLarge(message: String) : DocumentParseException(message)
}
