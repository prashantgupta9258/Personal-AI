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
 * Memory-safe, offline OOXML PowerPoint (`.pptx`) parser using [ZipInputStream] + [XmlPullParser].
 *
 * Extracts in logical slide order:
 * - Slide titles and body paragraphs / bullets
 * - Slide tables (`a:tbl`) formatted cleanly as Markdown rows
 * - Speaker notes (`ppt/notesSlides/notesSlide*.xml`)
 * - Core presentation metadata (`docProps/core.xml`)
 */
class PptxDocumentParser : DocumentParser {
  override val supportedFormats: Set<DocumentFormat> = setOf(DocumentFormat.PPTX)

  override suspend fun parse(
    context: Context,
    file: File,
    fileName: String,
    onProgress: (stage: String, fraction: Float) -> Unit,
  ): Result<ParsedDocument> = withContext(Dispatchers.IO) {
    runCatching {
      onProgress("Opening PPTX presentation…", 0.08f)

      val slideXmls = sortedMapOf<Int, ByteArray>()
      val notesXmls = sortedMapOf<Int, ByteArray>()
      var coreXml: ByteArray? = null
      var totalBytesRead = 0L

      try {
        ZipInputStream(FileInputStream(file).buffered()).use { zip ->
          var entryCount = 0
          var entry = zip.nextEntry
          while (entry != null) {
            currentCoroutineContext().ensureActive()
            entryCount++
            if (entryCount > MAX_ZIP_ENTRIES) {
              throw DocumentParseException.FileTooLarge("PPTX archive contains too many entries to parse safely.")
            }
            val name = entry.name.replace('\\', '/')
            if (name.contains("..") || name.startsWith('/')) {
              throw DocumentParseException.CorruptedFile("Invalid archive entry detected in PPTX.")
            }

            val slideNum = Regex("""^ppt/slides/slide(\d+)\.xml$""").find(name)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val notesNum = Regex("""^ppt/notesSlides/notesSlide(\d+)\.xml$""").find(name)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val isCore = name == "docProps/core.xml"

            if (slideNum != null || notesNum != null || isCore) {
              val out = ByteArrayOutputStream()
              val buf = ByteArray(8192)
              var entryBytes = 0L
              while (true) {
                val read = zip.read(buf)
                if (read <= 0) break
                entryBytes += read
                totalBytesRead += read
                if (entryBytes > MAX_ENTRY_BYTES || totalBytesRead > MAX_TOTAL_READ_BYTES) {
                  throw DocumentParseException.FileTooLarge(
                    "PPTX XML payload exceeds safe on-device memory limits."
                  )
                }
                out.write(buf, 0, read)
              }
              val bytes = out.toByteArray()
              when {
                slideNum != null -> slideXmls[slideNum] = bytes
                notesNum != null -> notesXmls[notesNum] = bytes
                isCore -> coreXml = bytes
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
          "Unable to open PPTX archive. The file may be corrupted or encrypted.",
          e,
        )
      }

      if (slideXmls.isEmpty()) {
        throw DocumentParseException.EmptyDocument("No slides found inside this PPTX presentation.")
      }

      val sections = mutableListOf<ParsedSection>()
      val totalSlides = slideXmls.size
      var processed = 0

      slideXmls.forEach { (slideNumber, xmlBytes) ->
        currentCoroutineContext().ensureActive()
        processed++
        val slideText = extractSlideContent(xmlBytes)
        val notesText = notesXmls[slideNumber]?.let { extractPlainParagraphs(it) }.orEmpty()

        val firstHeading = slideText.lines().firstOrNull { it.isNotBlank() }?.removePrefix("# ")?.trim().orEmpty()
        val sectionTitle = if (firstHeading.length in 3..72) {
          "Slide $slideNumber: $firstHeading"
        } else {
          "Slide $slideNumber"
        }

        val combined = buildString {
          if (slideText.isNotBlank()) append(slideText.trim())
          if (notesText.isNotBlank()) {
            if (isNotEmpty()) append("\n\n")
            append("Speaker Notes:\n").append(notesText.trim())
          }
        }.trim()

        if (combined.isNotEmpty()) {
          sections.add(
            ParsedSection(
              pageNumber = slideNumber,
              sectionTitle = sectionTitle,
              content = combined,
            )
          )
        }

        onProgress(
          "Extracting slide $processed of $totalSlides…",
          0.15f + 0.78f * (processed.toFloat() / totalSlides.coerceAtLeast(1)),
        )
      }

      if (sections.isEmpty()) {
        throw DocumentParseException.EmptyDocument("No readable text found inside this PPTX presentation.")
      }

      val coreMeta = coreXml?.let { parseCoreMetadata(it) } ?: DocumentMetadata()
      ParsedDocument(
        format = DocumentFormat.PPTX,
        sections = sections,
        metadata = coreMeta.copy(
          title = coreMeta.title.ifBlank { fileName.substringBeforeLast('.') },
          pageCount = totalSlides,
        ),
      )
    }
  }

  private fun extractSlideContent(xmlBytes: ByteArray): String {
    val parser = newXmlParser(xmlBytes)
    val sb = StringBuilder()

    var inShape = false
    var isTitleShape = false
    var inParagraph = false
    val pBuf = StringBuilder()

    var inTable = false
    var inRow = false
    var inCell = false
    val tableRows = mutableListOf<List<String>>()
    var currentRow = mutableListOf<String>()
    val cellBuf = StringBuilder()

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      when (event) {
        XmlPullParser.START_TAG -> {
          val local = parser.name.substringAfter(':')
          when (local) {
            "sp" -> {
              inShape = true
              isTitleShape = false
            }
            "ph" -> if (inShape) {
              val phType = (0 until parser.attributeCount).firstOrNull {
                parser.getAttributeName(it).substringAfter(':') == "type"
              }?.let { parser.getAttributeValue(it).lowercase() }.orEmpty()
              if (phType == "title" || phType == "ctrtitle" || phType == "subtitle") {
                isTitleShape = true
              }
            }
            "tbl" -> {
              inTable = true
              tableRows.clear()
            }
            "tr" -> if (inTable) {
              inRow = true
              currentRow = mutableListOf()
            }
            "tc" -> if (inTable && inRow) {
              inCell = true
              cellBuf.clear()
            }
            "p" -> {
              inParagraph = true
              pBuf.clear()
            }
            "br" -> {
              if (inCell) cellBuf.append(" ")
              else if (inParagraph) pBuf.append("\n")
            }
          }
        }
        XmlPullParser.TEXT -> {
          val t = parser.text.orEmpty()
          if (t.isNotEmpty()) {
            if (inCell) cellBuf.append(t)
            else if (inParagraph) pBuf.append(t)
          }
        }
        XmlPullParser.END_TAG -> {
          val local = parser.name.substringAfter(':')
          when (local) {
            "p" -> {
              if (inCell) {
                if (cellBuf.isNotEmpty() && !cellBuf.endsWith(" ")) cellBuf.append(" ")
              } else if (inParagraph) {
                val cleaned = pBuf.toString().replace(Regex("[ \t]+"), " ").trim()
                if (cleaned.isNotEmpty()) {
                  if (isTitleShape) {
                    sb.append("# ").append(cleaned).append("\n\n")
                    isTitleShape = false
                  } else {
                    sb.append("- ").append(cleaned).append("\n")
                  }
                }
              }
              inParagraph = false
            }
            "tc" -> if (inCell) {
              currentRow.add(cellBuf.toString().replace(Regex("\\s+"), " ").trim())
              inCell = false
            }
            "tr" -> if (inRow) {
              if (currentRow.any { it.isNotEmpty() }) tableRows.add(currentRow.toList())
              inRow = false
            }
            "tbl" -> if (inTable) {
              if (tableRows.isNotEmpty()) {
                sb.append("\n").append(formatTableAsMarkdown(tableRows)).append("\n\n")
              }
              inTable = false
              tableRows.clear()
            }
            "sp" -> {
              inShape = false
              isTitleShape = false
            }
          }
        }
      }
      event = parser.next()
    }
    return sb.toString().replace(Regex("\n{3,}"), "\n\n").trim()
  }

  private fun extractPlainParagraphs(xmlBytes: ByteArray): String {
    val lines = mutableListOf<String>()
    val parser = newXmlParser(xmlBytes)
    var inParagraph = false
    val buf = StringBuilder()
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      when (event) {
        XmlPullParser.START_TAG -> {
          if (parser.name.substringAfter(':') == "p") {
            inParagraph = true
            buf.clear()
          }
        }
        XmlPullParser.TEXT -> if (inParagraph) buf.append(parser.text.orEmpty())
        XmlPullParser.END_TAG -> {
          if (parser.name.substringAfter(':') == "p") {
            val cleaned = buf.toString().replace(Regex("\\s+"), " ").trim()
            // Ignore lone slide page number footers inside notes
            if (cleaned.length > 2 && !cleaned.all { it.isDigit() }) {
              lines.add(cleaned)
            }
            inParagraph = false
          }
        }
      }
      event = parser.next()
    }
    return lines.joinToString("\n")
  }

  private fun formatTableAsMarkdown(rows: List<List<String>>): String = buildString {
    val maxCols = rows.maxOfOrNull { it.size } ?: return@buildString
    val padded = rows.map { row ->
      if (row.size < maxCols) row + List(maxCols - row.size) { "" } else row
    }
    append("| ").append(padded.first().joinToString(" | ") { it.ifEmpty { " " } }).append(" |\n")
    append("| ").append(List(maxCols) { "---" }.joinToString(" | ")).append(" |\n")
    padded.drop(1).forEach { row ->
      append("| ").append(row.joinToString(" | ") { it.replace("|", "\\|") }).append(" |\n")
    }
  }.trimEnd()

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
            val v = parser.text?.trim().orEmpty()
            if (v.isNotEmpty()) {
              when (currentTag) {
                "title" -> if (title.isEmpty()) title = v
                "creator" -> if (author.isEmpty()) author = v
                "subject" -> if (subject.isEmpty()) subject = v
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

  private fun newXmlParser(bytes: ByteArray): XmlPullParser {
    val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
    return factory.newPullParser().apply { setInput(ByteArrayInputStream(bytes), "UTF-8") }
  }

  companion object {
    private const val MAX_ZIP_ENTRIES = 2_000
    private const val MAX_ENTRY_BYTES = 16L * 1024L * 1024L
    private const val MAX_TOTAL_READ_BYTES = 32L * 1024L * 1024L
  }
}
