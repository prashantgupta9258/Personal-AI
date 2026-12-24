package com.example.data.documents

import com.example.domain.model.DocumentFormat
import java.io.File
import java.io.FileInputStream
import java.util.Locale

object DocumentValidation {
  /** Safety ceiling to protect app storage & memory on mobile devices (100 MB). */
  const val MAX_DOCUMENT_BYTES: Long = 100L * 1024L * 1024L

  val SUPPORTED_PICKER_MIME_TYPES: Array<String> = arrayOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "text/plain",
    "text/markdown",
    "text/csv",
    "text/comma-separated-values",
    "application/csv",
    "text/tab-separated-values",
  )

  private val EXTENSION_TO_FORMAT = mapOf(
    "pdf" to DocumentFormat.PDF,
    "docx" to DocumentFormat.DOCX,
    "xlsx" to DocumentFormat.XLSX,
    "pptx" to DocumentFormat.PPTX,
    "txt" to DocumentFormat.TXT,
    "md" to DocumentFormat.TXT,
    "log" to DocumentFormat.TXT,
    "csv" to DocumentFormat.CSV,
    "tsv" to DocumentFormat.CSV,
  )

  private val MIME_TO_FORMAT = mapOf(
    "application/pdf" to DocumentFormat.PDF,
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to DocumentFormat.DOCX,
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to DocumentFormat.XLSX,
    "application/vnd.openxmlformats-officedocument.presentationml.presentation" to DocumentFormat.PPTX,
    "text/plain" to DocumentFormat.TXT,
    "text/markdown" to DocumentFormat.TXT,
    "text/csv" to DocumentFormat.CSV,
    "text/comma-separated-values" to DocumentFormat.CSV,
    "application/csv" to DocumentFormat.CSV,
    "text/tab-separated-values" to DocumentFormat.CSV,
  )

  fun detectFormat(mimeType: String?, fileName: String?): DocumentFormat? {
    val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
    val ext = fileName?.substringAfterLast('.', "")?.trim()?.lowercase(Locale.ROOT).orEmpty()

    // Prefer exact extension for ambiguous MIME types like application/octet-stream or text/plain
    if (ext == "csv" || ext == "tsv") return DocumentFormat.CSV
    if (ext == "docx") return DocumentFormat.DOCX
    if (ext == "xlsx") return DocumentFormat.XLSX
    if (ext == "pptx") return DocumentFormat.PPTX
    if (ext == "pdf") return DocumentFormat.PDF

    MIME_TO_FORMAT[cleanMime]?.let { return it }
    return EXTENSION_TO_FORMAT[ext]
  }

  fun isSupported(mimeType: String?, fileName: String?): Boolean =
    detectFormat(mimeType, fileName) != null

  fun validateHeader(file: File, expectedFormat: DocumentFormat): Result<Unit> {
    if (!file.exists() || !file.canRead()) {
      return Result.failure(DocumentParseException.CorruptedFile("Document file could not be read."))
    }
    if (file.length() == 0L) {
      return Result.failure(DocumentParseException.EmptyDocument("The selected document is empty (0 bytes)."))
    }
    if (file.length() > MAX_DOCUMENT_BYTES) {
      return Result.failure(
        DocumentParseException.FileTooLarge("Document exceeds the 100 MB on-device safety limit.")
      )
    }

    val header = ByteArray(16)
    val bytesRead = runCatching {
      FileInputStream(file).use { it.read(header) }
    }.getOrElse { err ->
      return Result.failure(DocumentParseException.CorruptedFile("Unable to read file header.", err))
    }

    if (bytesRead <= 0) {
      return Result.failure(DocumentParseException.EmptyDocument("The selected document is empty."))
    }

    return when (expectedFormat) {
      DocumentFormat.PDF -> {
        val signature = String(header, 0, minOf(bytesRead, 5), Charsets.US_ASCII)
        // PDF spec allows minor leading whitespace before %PDF-
        val hasPdfMagic = signature == "%PDF-" || String(header, 0, bytesRead, Charsets.ISO_8859_1).contains("%PDF-")
        if (hasPdfMagic) Result.success(Unit)
        else Result.failure(DocumentParseException.CorruptedFile("File does not have a valid PDF header."))
      }
      DocumentFormat.DOCX, DocumentFormat.XLSX, DocumentFormat.PPTX -> {
        val isZip = bytesRead >= 4 &&
          header[0] == 0x50.toByte() &&
          header[1] == 0x4B.toByte() &&
          (header[2] == 0x03.toByte() || header[2] == 0x05.toByte() || header[2] == 0x07.toByte()) &&
          (header[3] == 0x04.toByte() || header[3] == 0x06.toByte() || header[3] == 0x08.toByte())
        if (isZip) Result.success(Unit)
        else Result.failure(DocumentParseException.CorruptedFile("File is not a valid ${expectedFormat.label} (Office Open XML) archive."))
      }
      DocumentFormat.TXT, DocumentFormat.CSV -> {
        // Reject obvious binary files containing NUL bytes in the opening header
        val hasNull = (0 until bytesRead).any { header[it] == 0.toByte() }
        if (hasNull) {
          Result.failure(
            DocumentParseException.CorruptedFile("Selected ${expectedFormat.label} file appears to be binary rather than plain text.")
          )
        } else {
          Result.success(Unit)
        }
      }
    }
  }

  fun sanitizeMimeType(rawMime: String?, format: DocumentFormat): String {
    val clean = rawMime?.substringBefore(';')?.trim().orEmpty()
    if (clean.isNotBlank() && clean != "application/octet-stream" && clean != "*/*") {
      return clean
    }
    return when (format) {
      DocumentFormat.PDF -> "application/pdf"
      DocumentFormat.DOCX -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
      DocumentFormat.XLSX -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
      DocumentFormat.PPTX -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
      DocumentFormat.TXT -> "text/plain"
      DocumentFormat.CSV -> "text/csv"
    }
  }
}
