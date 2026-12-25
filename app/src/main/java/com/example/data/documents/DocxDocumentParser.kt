package com.example.data.documents

import android.content.Context
import com.example.domain.model.DocumentFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipInputStream

/**
 * Memory-safe, offline DOCX parser using Android's streaming [ZipInputStream] and [XmlPullParser].
 *
 * Extracts:
 * - Headings (`Heading1`..`Heading6`, `Title`)
 * - Paragraphs
 * - Bulleted/numbered list items (`w:numPr`)
 * - Tables (`w:tbl` formatted as Markdown rows)
 * - Document metadata from `docProps/core.xml`
 *
 * Includes ZIP-bomb / oversized-entry guards to keep untrusted archives safe on mobile.
 */
class DocxDocumentParser : DocumentParser {
  override val supportedFormats: Set<DocumentFormat> = setOf(DocumentFormat.DOCX)

  override suspend fun parse(
    context: Context,
    file: File,
    fileName: String,
    onProgress: (stage: String, fraction: Float) -> Unit,
  ): Result<ParsedDocument> = withContext(Dispatchers.IO) {
    runCatching {
      onProgress("Reading DOCX archive…", 0.1f)

      var documentXml: ByteArray? = null
      var coreXml: ByteArray? = null
      val supplementalXmls = sortedMapOf<String, ByteArray>()
      var totalUncompressedBytes = 0L

      try {
        ZipInputStream(FileInputStream(file).buffered()).use { zip ->
          var entryCount = 0
          var entry = zip.nextEntry
          while (entry != null) {
            currentCoroutineContext().ensureActive()
            entryCount++
            if (entryCount > MAX_ZIP_ENTRIES) {
              throw DocumentParseException.FileTooLarge("DOCX archive contains too many entries to parse safely.")
            }
            val name = entry.name.replace('\\', '/')
            // Path traversal guard (relative traversal or absolute path)
            if (name.contains("..") || name.startsWith('/')) {
              throw DocumentParseException.CorruptedFile("Invalid archive entry detected in DOCX.")
            }

            val isSupplemental = name == "word/footnotes.xml" ||
              (name.startsWith("word/header") && name.endsWith(".xml")) ||
              (name.startsWith("word/footer") && name.endsWith(".xml"))

            if (name == "word/document.xml" || name == "docProps/core.xml" || isSupplemental) {
              val buffer = ByteArrayOutputStream()
              val chunk = ByteArray(8192)
              var entryBytes = 0L
              while (true) {
                val read = zip.read(chunk)
                if (read <= 0) break
                entryBytes += read
                totalUncompressedBytes += read
                if (entryBytes > MAX_XML_ENTRY_BYTES || totalUncompressedBytes > MAX_TOTAL_READ_BYTES) {
                  throw DocumentParseException.FileTooLarge(
                    "DOCX XML payload is too large to parse safely on-device."
                  )
                }
                buffer.write(chunk, 0, read)
              }
              when {
                name == "word/document.xml" -> documentXml = buffer.toByteArray()
                name == "docProps/core.xml" -> coreXml = buffer.toByteArray()
                else -> supplementalXmls[name] = buffer.toByteArray()
              }
            }
            zip.closeEntry()
            entry = zip.nextEntry
          }
        }
      } catch (e: DocumentParseException) {
        throw e
      } catch (e: Throwable) {
        throw DocumentParseException.CorruptedFile(
          "Unable to open DOCX archive. The file may be corrupted or encrypted.",
          e,
        )
      }

      val xmlBytes = documentXml
        ?: throw DocumentParseException.CorruptedFile(
          "Missing word/document.xml inside DOCX archive."
        )

      onProgress("Extracting document structure…", 0.45f)
      val metadata = coreXml?.let { parseCoreMetadata(it) } ?: DocumentMetadata()
      val baseSections = parseDocumentXml(xmlBytes).toMutableList()
      if (supplementalXmls.isNotEmpty()) {
        val notesText = buildString {
          supplementalXmls.forEach { (partName, bytes) ->
            val partSections = parseDocumentXml(bytes)
            val joined = partSections.joinToString("\n") { it.content }.trim()
            if (joined.length >= 4) {
              val label = when {
                partName.contains("footnote") -> "Footnotes"
                partName.contains("header") -> "Header"
                else -> "Footer"
              }
              append("[$label]\n").append(joined).append("\n\n")
            }
          }
        }.trim()
        if (notesText.isNotEmpty()) {
          val nextPage = (baseSections.maxOfOrNull { it.pageNumber } ?: 0) + 1
          baseSections.add(
            ParsedSection(
              pageNumber = nextPage,
              sectionTitle = "Headers & Footnotes",
              content = notesText,
            )
          )
        }
      }
      val sections = baseSections.toList()

      if (sections.isEmpty()) {
        throw DocumentParseException.EmptyDocument("No readable text found inside this DOCX file.")
      }

      onProgress("Indexing sections…", 0.9f)
      ParsedDocument(
        format = DocumentFormat.DOCX,
        sections = sections,
        metadata = metadata.copy(pageCount = sections.size.coerceAtLeast(1)),
      )
    }
  }

  private fun parseCoreMetadata(xmlBytes: ByteArray): DocumentMetadata {
    var title = ""
    var author = ""
    var subject = ""
    runCatching {
      val parser = newXmlParser(xmlBytes)
      var currentTag = ""
      var event = parser.eventType
      while (event != XmlPullParser.END_DOCUMENT) {
        when (event) {
          XmlPullParser.START_TAG -> currentTag = parser.name.substringAfter(':')
          XmlPullParser.TEXT -> {
            val value = parser.text?.trim().orEmpty()
            if (value.isNotEmpty()) {
              when (currentTag) {
                "title" -> if (title.isEmpty()) title = value
                "creator" -> if (author.isEmpty()) author = value
                "subject" -> if (subject.isEmpty()) subject = value
              }
            }
          }
          XmlPullParser.END_TAG -> currentTag = ""
        }
        event = parser.next()
      }
    }
    return DocumentMetadata(title = title, author = author, subject = subject)
  }

  private suspend fun parseDocumentXml(xmlBytes: ByteArray): List<ParsedSection> {
    val parser = newXmlParser(xmlBytes)
    val sections = mutableListOf<ParsedSection>()

    var currentSectionTitle = "Document"
    val sectionBuffer = StringBuilder()
    var sectionIndex = 1

    var inParagraph = false
    var isHeading = false
    var headingLevel = 0
    var isListItem = false
    val paragraphBuffer = StringBuilder()

    var inTable = false
    val currentTableRows = mutableListOf<List<String>>()
    var currentRowCells: MutableList<String>? = null
    val currentCellBuffer = StringBuilder()
    var inTableCell = false

    fun flushSection(nextTitle: String) {
      val body = sectionBuffer.toString().trim()
      if (body.isNotEmpty()) {
        sections.add(
          ParsedSection(
            pageNumber = sectionIndex++,
            sectionTitle = currentSectionTitle,
            content = body,
          )
        )
      }
      sectionBuffer.clear()
      currentSectionTitle = nextTitle.ifBlank { "Section $sectionIndex" }
    }

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      currentCoroutineContext().ensureActive()
      when (event) {
        XmlPullParser.START_TAG -> {
          val local = parser.name.substringAfter(':')
          when (local) {
            "tbl" -> {
              inTable = true
              currentTableRows.clear()
            }
            "tr" -> if (inTable) {
              currentRowCells = mutableListOf()
            }
            "tc" -> if (inTable) {
              inTableCell = true
              currentCellBuffer.clear()
            }
            "p" -> {
              inParagraph = true
              isHeading = false
              headingLevel = 0
              isListItem = false
              paragraphBuffer.clear()
            }
            "pStyle" -> if (inParagraph) {
              val styleVal = parser.getAttributeValue(null, "w:val")
                ?: parser.getAttributeValue(null, "val")
                ?: (0 until parser.attributeCount).firstOrNull {
                  parser.getAttributeName(it).endsWith("val")
                }?.let { parser.getAttributeValue(it) }
                ?: ""
              val lower = styleVal.lowercase()
              if (lower.startsWith("heading") || lower == "title" || lower == "subtitle") {
                isHeading = true
                headingLevel = lower.removePrefix("heading").toIntOrNull() ?: 1
              }
            }
            "numPr" -> if (inParagraph) {
              isListItem = true
            }
            "tab" -> {
              if (inTableCell) currentCellBuffer.append(" ")
              else if (inParagraph) paragraphBuffer.append("\t")
            }
            "br", "cr" -> {
              if (inTableCell) currentCellBuffer.append(" ")
              else if (inParagraph) paragraphBuffer.append("\n")
            }
          }
        }
        XmlPullParser.TEXT -> {
          val text = parser.text.orEmpty()
          if (text.isNotEmpty()) {
            if (inTableCell) {
              currentCellBuffer.append(text)
            } else if (inParagraph) {
              paragraphBuffer.append(text)
            }
          }
        }
        XmlPullParser.END_TAG -> {
          val local = parser.name.substringAfter(':')
          when (local) {
            "p" -> {
              if (inTableCell) {
                if (currentCellBuffer.isNotEmpty() && !currentCellBuffer.endsWith(" ")) {
                  currentCellBuffer.append(" ")
                }
              } else if (inParagraph) {
                val cleaned = paragraphBuffer.toString().trim()
                if (cleaned.isNotEmpty()) {
                  when {
                    isHeading -> {
                      if (sectionBuffer.isNotEmpty()) {
                        flushSection(cleaned)
                      } else {
                        currentSectionTitle = cleaned
                      }
                      val hashes = "#".repeat(headingLevel.coerceIn(1, 3))
                      sectionBuffer.append("$hashes $cleaned\n\n")
                    }
                    isListItem -> {
                      sectionBuffer.append("- $cleaned\n")
                    }
                    else -> {
                      sectionBuffer.append(cleaned).append("\n\n")
                    }
                  }
                  if (sectionBuffer.length >= MAX_CHARS_PER_SECTION) {
                    flushSection(currentSectionTitle)
                  }
                }
              }
              inParagraph = false
            }
            "tc" -> if (inTableCell) {
              currentRowCells?.add(
                currentCellBuffer.toString().replace(Regex("\\s+"), " ").trim()
              )
              inTableCell = false
            }
            "tr" -> if (inTable) {
              val row = currentRowCells
              if (!row.isNullOrEmpty() && row.any { it.isNotEmpty() }) {
                currentTableRows.add(row)
              }
              currentRowCells = null
            }
            "tbl" -> if (inTable) {
              if (currentTableRows.isNotEmpty()) {
                sectionBuffer.append(formatTableAsMarkdown(currentTableRows)).append("\n\n")
              }
              inTable = false
              currentTableRows.clear()
            }
          }
        }
      }
      event = parser.next()
    }

    val remaining = sectionBuffer.toString().trim()
    if (remaining.isNotEmpty()) {
      sections.add(
        ParsedSection(
          pageNumber = sectionIndex,
          sectionTitle = currentSectionTitle,
          content = remaining,
        )
      )
    }
    return sections
  }

  private fun formatTableAsMarkdown(rows: List<List<String>>): String = buildString {
    val maxCols = rows.maxOfOrNull { it.size } ?: return@buildString
    val padded = rows.map { row ->
      if (row.size < maxCols) row + List(maxCols - row.size) { "" } else row
    }
    val header = padded.first()
    append("| ").append(header.joinToString(" | ") { it.ifEmpty { " " } }).append(" |\n")
    append("| ").append(List(maxCols) { "---" }.joinToString(" | ")).append(" |\n")
    padded.drop(1).forEach { row ->
      append("| ").append(row.joinToString(" | ") { it.replace("|", "\\|") }).append(" |\n")
    }
  }.trimEnd()

  private fun newXmlParser(bytes: ByteArray): XmlPullParser {
    val factory = XmlPullParserFactory.newInstance().apply {
      isNamespaceAware = false
    }
    return factory.newPullParser().apply {
      setInput(ByteArrayInputStream(bytes), "UTF-8")
    }
  }

  companion object {
    private const val MAX_ZIP_ENTRIES = 2_000
    private const val MAX_XML_ENTRY_BYTES = 24L * 1024L * 1024L
    private const val MAX_TOTAL_READ_BYTES = 32L * 1024L * 1024L
    private const val MAX_CHARS_PER_SECTION = 2400
  }
}
