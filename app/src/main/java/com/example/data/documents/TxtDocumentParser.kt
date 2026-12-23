package com.example.data.documents

import android.content.Context
import com.example.domain.model.DocumentFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader

/**
 * Streaming UTF-8 plain text parser that handles BOM, CRLF/CR/LF endings,
 * and paginates large files into logical sections without loading everything at once.
 */
class TxtDocumentParser : DocumentParser {
  override val supportedFormats: Set<DocumentFormat> = setOf(DocumentFormat.TXT)

  override suspend fun parse(
    context: Context,
    file: File,
    fileName: String,
    onProgress: (stage: String, fraction: Float) -> Unit,
  ): Result<ParsedDocument> = withContext(Dispatchers.IO) {
    runCatching {
      val totalBytes = file.length().coerceAtLeast(1L)
      var bytesProcessed = 0L
      val sections = mutableListOf<ParsedSection>()
      val buffer = StringBuilder()
      var sectionNumber = 1
      var reachedCap = false

      BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8), 16_384).use { reader ->
        var isFirstLine = true
        while (true) {
          currentCoroutineContext().ensureActive()
          val rawLine = reader.readLine() ?: break
          bytesProcessed += rawLine.toByteArray(Charsets.UTF_8).size + 1L
          val line = if (isFirstLine) {
            isFirstLine = false
            rawLine.removePrefix("\uFEFF")
          } else {
            rawLine
          }

          buffer.append(line).append('\n')
          if (buffer.length >= SECTION_TARGET_CHARS && (line.isBlank() || buffer.length >= SECTION_HARD_CHARS)) {
            val content = buffer.toString().trim()
            if (content.isNotEmpty()) {
              sections.add(
                ParsedSection(
                  pageNumber = sectionNumber,
                  sectionTitle = "Section $sectionNumber",
                  content = content,
                )
              )
              sectionNumber++
            }
            buffer.clear()
            onProgress(
              "Reading text section $sectionNumber…",
              (bytesProcessed.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.95f),
            )
            if (sections.size >= MAX_SECTIONS) {
              reachedCap = true
              break
            }
          }
        }
      }

      val tail = buffer.toString().trim()
      if (tail.isNotEmpty() && !reachedCap) {
        sections.add(
          ParsedSection(
            pageNumber = sectionNumber,
            sectionTitle = "Section $sectionNumber",
            content = tail,
          )
        )
      }

      if (sections.isEmpty()) {
        throw DocumentParseException.EmptyDocument("This text file contains no readable characters.")
      }

      ParsedDocument(
        format = DocumentFormat.TXT,
        sections = sections,
        metadata = DocumentMetadata(
          title = fileName.substringBeforeLast('.'),
          pageCount = sections.size,
        ),
      )
    }
  }

  companion object {
    private const val SECTION_TARGET_CHARS = 1800
    private const val SECTION_HARD_CHARS = 2400
    private const val MAX_SECTIONS = 400
  }
}
