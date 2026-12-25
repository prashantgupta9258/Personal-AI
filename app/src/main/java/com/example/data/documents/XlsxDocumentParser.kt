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
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Memory-safe, offline OOXML Excel (`.xlsx`) parser using [ZipInputStream] + [XmlPullParser].
 *
 * Extracts:
 * - Sheet names mapped via `xl/workbook.xml` + `xl/_rels/workbook.xml.rels`
 * - Shared string table (`xl/sharedStrings.xml`)
 * - Exact cell/row/column relationships (preserving header names on every row batch)
 * - Formula text when cached value is absent
 * - Per-sheet numeric summary statistics (min, max, sum, avg)
 * - ZIP-bomb & path-traversal safety guards
 */
class XlsxDocumentParser : DocumentParser {
  override val supportedFormats: Set<DocumentFormat> = setOf(DocumentFormat.XLSX)

  override suspend fun parse(
    context: Context,
    file: File,
    fileName: String,
    onProgress: (stage: String, fraction: Float) -> Unit,
  ): Result<ParsedDocument> = withContext(Dispatchers.IO) {
    runCatching {
      onProgress("Opening XLSX workbook…", 0.08f)

      var sharedStringsXml: ByteArray? = null
      var workbookXml: ByteArray? = null
      var relsXml: ByteArray? = null
      var coreXml: ByteArray? = null
      val sheetEntries = sortedMapOf<String, ByteArray>()
      var totalBytesRead = 0L

      try {
        ZipInputStream(FileInputStream(file).buffered()).use { zip ->
          var entryCount = 0
          var entry = zip.nextEntry
          while (entry != null) {
            currentCoroutineContext().ensureActive()
            entryCount++
            if (entryCount > MAX_ZIP_ENTRIES) {
              throw DocumentParseException.FileTooLarge("XLSX archive contains too many entries to parse safely.")
            }
            val name = entry.name.replace('\\', '/')
            if (name.contains("..") || name.startsWith('/')) {
              throw DocumentParseException.CorruptedFile("Invalid archive entry detected in XLSX.")
            }

            val shouldRead = name == "xl/sharedStrings.xml" ||
              name == "xl/workbook.xml" ||
              name == "xl/_rels/workbook.xml.rels" ||
              name == "docProps/core.xml" ||
              (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml"))

            if (shouldRead) {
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
                    "XLSX workbook payload exceeds safe on-device memory limits."
                  )
                }
                out.write(buf, 0, read)
              }
              val bytes = out.toByteArray()
              when {
                name == "xl/sharedStrings.xml" -> sharedStringsXml = bytes
                name == "xl/workbook.xml" -> workbookXml = bytes
                name == "xl/_rels/workbook.xml.rels" -> relsXml = bytes
                name == "docProps/core.xml" -> coreXml = bytes
                else -> sheetEntries[name] = bytes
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
          "Unable to open XLSX archive. The file may be corrupted or encrypted.",
          e,
        )
      }

      if (sheetEntries.isEmpty()) {
        throw DocumentParseException.EmptyDocument("No worksheets found inside this XLSX file.")
      }

      onProgress("Reading spreadsheet strings & sheets…", 0.35f)
      val sharedStrings = sharedStringsXml?.let { parseSharedStrings(it) }.orEmpty()
      val relTargets = relsXml?.let { parseWorkbookRels(it) }.orEmpty()
      val orderedSheets = workbookXml?.let { parseWorkbookSheets(it, relTargets) }
        .takeUnless { it.isNullOrEmpty() }
        ?: sheetEntries.keys.sortedBy { extractTrailingNumber(it) }
          .mapIndexed { idx, path -> "Sheet ${idx + 1}" to path }

      val sections = mutableListOf<ParsedSection>()
      var sectionNumber = 1
      var totalRowsAcrossWorkbook = 0
      var firstSheetHeaders: List<String> = emptyList()

      orderedSheets.forEachIndexed { sheetIdx, (sheetName, path) ->
        currentCoroutineContext().ensureActive()
        val xmlBytes = sheetEntries[path] ?: return@forEachIndexed
        val parsedRows = parseWorksheetRows(xmlBytes, sharedStrings)
        if (parsedRows.isEmpty()) return@forEachIndexed

        val maxCols = parsedRows.maxOfOrNull { it.size } ?: 0
        if (maxCols == 0) return@forEachIndexed
        val normalizedRows = parsedRows.map { row ->
          if (row.size < maxCols) row + List(maxCols - row.size) { "" } else row
        }
        val headers = normalizedRows.first().mapIndexed { idx, h ->
          h.trim().ifBlank { "Column ${columnIndexToLetters(idx)}" }
        }
        val dataRows = normalizedRows.drop(1)
        if (firstSheetHeaders.isEmpty()) firstSheetHeaders = headers
        totalRowsAcrossWorkbook += dataRows.size

        // Summary section with exact column numeric stats
        val summary = buildSheetSummary(fileName, sheetName, headers, dataRows)
        sections.add(
          ParsedSection(
            pageNumber = sectionNumber++,
            sectionTitle = "Sheet: $sheetName (Summary)",
            content = summary,
          )
        )

        // Chunk data rows into structured header=value records so row/column relationships stay intact
        val batchLimit = dataRows.size.coerceAtMost(MAX_INDEXED_ROWS_PER_SHEET)
        var start = 0
        while (start < batchLimit) {
          val end = (start + ROWS_PER_SECTION).coerceAtMost(batchLimit)
          val block = buildString {
            append("Sheet: $sheetName | Columns: ${headers.joinToString(" | ")}\n")
            for (r in start until end) {
              val row = dataRows[r]
              val pairs = headers.mapIndexed { colIdx, h -> "$h=${row.getOrElse(colIdx) { "" }}" }
                .filterNot { it.endsWith("=") }
              if (pairs.isNotEmpty()) {
                append("Row ${r + 2}: ").append(pairs.joinToString(", ")).append("\n")
              }
            }
          }.trim()
          if (block.isNotEmpty()) {
            sections.add(
              ParsedSection(
                pageNumber = sectionNumber++,
                sectionTitle = "$sheetName (Rows ${start + 2}–${end + 1})",
                content = block,
              )
            )
          }
          start = end
        }

        onProgress(
          "Parsed sheet ${sheetIdx + 1} of ${orderedSheets.size}: $sheetName",
          0.35f + 0.55f * ((sheetIdx + 1).toFloat() / orderedSheets.size.coerceAtLeast(1)),
        )
      }

      if (sections.isEmpty()) {
        throw DocumentParseException.EmptyDocument("No readable cell values found in this XLSX workbook.")
      }

      val coreMeta = coreXml?.let { parseCoreMetadata(it) } ?: DocumentMetadata()
      ParsedDocument(
        format = DocumentFormat.XLSX,
        sections = sections,
        metadata = coreMeta.copy(
          title = coreMeta.title.ifBlank { fileName.substringBeforeLast('.') },
          pageCount = orderedSheets.size.coerceAtLeast(1),
          rowCount = totalRowsAcrossWorkbook,
          csvHeaders = firstSheetHeaders,
        ),
      )
    }
  }

  private fun buildSheetSummary(
    fileName: String,
    sheetName: String,
    headers: List<String>,
    dataRows: List<List<String>>,
  ): String = buildString {
    append("Workbook: $fileName | Sheet: $sheetName\n")
    append("Columns (${headers.size}): ${headers.joinToString(", ")}\n")
    append("Data rows: ${dataRows.size}\n")
    if (dataRows.isNotEmpty()) {
      append("\nPreview Table:\n")
      append("| ").append(headers.joinToString(" | ")).append(" |\n")
      append("| ").append(List(headers.size) { "---" }.joinToString(" | ")).append(" |\n")
      dataRows.take(5).forEach { row ->
        append("| ").append(row.joinToString(" | ") { it.replace("|", "\\|").ifBlank { " " } }).append(" |\n")
      }
      append("\nColumn Statistics:\n")
      headers.forEachIndexed { colIdx, colName ->
        var nonEmpty = 0
        var numCount = 0
        var sum = 0.0
        var min = Double.POSITIVE_INFINITY
        var max = Double.NEGATIVE_INFINITY
        dataRows.forEach { row ->
          val raw = row.getOrElse(colIdx) { "" }.trim()
          if (raw.isNotEmpty()) {
            nonEmpty++
            val isAccountingNeg = raw.startsWith("(") && raw.endsWith(")")
            var cleaned = if (isAccountingNeg) raw.substring(1, raw.length - 1).trim() else raw
            cleaned = cleaned
              .replace(",", "")
              .replace(Regex("""^(?:INR|USD|EUR|GBP|Rs\.?|\$|₹|€|£)\s*""", RegexOption.IGNORE_CASE), "")
              .removeSuffix("%")
              .trim()
            if (isAccountingNeg && cleaned.isNotEmpty() && !cleaned.startsWith("-")) {
              cleaned = "-$cleaned"
            }
            val v = cleaned.toDoubleOrNull()
            if (v != null && v.isFinite()) {
              numCount++
              sum += v
              if (v < min) min = v
              if (v > max) max = v
            }
          }
        }
        append("- $colName: $nonEmpty non-empty")
        if (numCount > 0 && numCount >= maxOf(1, nonEmpty / 2)) {
          val avg = sum / numCount
          append(
            String.format(
              Locale.US,
              " | sum=%.2f, min=%.2f, max=%.2f, avg=%.2f",
              sum,
              min,
              max,
              avg,
            )
          )
        }
        append("\n")
      }
    }
  }.trim()

  private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
    val strings = mutableListOf<String>()
    val parser = newXmlParser(xmlBytes)
    var inSi = false
    var inText = false
    val sb = StringBuilder()
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      when (event) {
        XmlPullParser.START_TAG -> {
          val local = parser.name.substringAfter(':')
          if (local == "si") {
            inSi = true
            sb.clear()
          } else if (inSi && local == "t") {
            inText = true
          }
        }
        XmlPullParser.TEXT -> if (inSi && inText) sb.append(parser.text.orEmpty())
        XmlPullParser.END_TAG -> {
          val local = parser.name.substringAfter(':')
          if (local == "t") inText = false
          else if (local == "si") {
            strings.add(sb.toString())
            inSi = false
          }
        }
      }
      event = parser.next()
    }
    return strings
  }

  private fun parseWorkbookRels(xmlBytes: ByteArray): Map<String, String> {
    val map = mutableMapOf<String, String>()
    runCatching {
      val parser = newXmlParser(xmlBytes)
      var event = parser.eventType
      while (event != XmlPullParser.END_DOCUMENT) {
        if (event == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "Relationship") {
          val id = attr(parser, "Id")
          val targetRaw = attr(parser, "Target").replace('\\', '/').trim().removePrefix("/")
          val cleanTarget = targetRaw.removePrefix("./")
          if (id.isNotBlank() && cleanTarget.isNotBlank() && !cleanTarget.contains("..")) {
            val normalized = if (cleanTarget.startsWith("xl/")) cleanTarget else "xl/$cleanTarget"
            map[id] = normalized
          }
        }
        event = parser.next()
      }
    }
    return map
  }

  private fun parseWorkbookSheets(
    xmlBytes: ByteArray,
    relTargets: Map<String, String>,
  ): List<Pair<String, String>> {
    val result = mutableListOf<Pair<String, String>>()
    runCatching {
      val parser = newXmlParser(xmlBytes)
      var event = parser.eventType
      var idx = 1
      while (event != XmlPullParser.END_DOCUMENT) {
        if (event == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "sheet") {
          val name = attr(parser, "name").ifBlank { "Sheet $idx" }
          val rId = attr(parser, "id")
          val target = relTargets[rId] ?: "xl/worksheets/sheet$idx.xml"
          result.add(name to target)
          idx++
        }
        event = parser.next()
      }
    }
    return result
  }

  private suspend fun parseWorksheetRows(
    xmlBytes: ByteArray,
    sharedStrings: List<String>,
  ): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    val parser = newXmlParser(xmlBytes)
    var inRow = false
    var inCell = false
    var inValue = false
    var inInlineStr = false
    var inFormula = false
    var cellType = ""
    var cellRef = ""
    val valueBuf = StringBuilder()
    val formulaBuf = StringBuilder()
    var currentRowCells = mutableMapOf<Int, String>()
    var nextColIndex = 0

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      currentCoroutineContext().ensureActive()
      when (event) {
        XmlPullParser.START_TAG -> {
          val local = parser.name.substringAfter(':')
          when (local) {
            "row" -> {
              inRow = true
              currentRowCells = mutableMapOf()
              nextColIndex = 0
            }
            "c" -> if (inRow) {
              inCell = true
              cellType = attr(parser, "t")
              cellRef = attr(parser, "r")
              valueBuf.clear()
              formulaBuf.clear()
            }
            "v" -> if (inCell) inValue = true
            "t" -> if (inCell && cellType == "inlineStr") inInlineStr = true
            "f" -> if (inCell) inFormula = true
          }
        }
        XmlPullParser.TEXT -> {
          val txt = parser.text.orEmpty()
          if (inValue || inInlineStr) valueBuf.append(txt)
          else if (inFormula) formulaBuf.append(txt)
        }
        XmlPullParser.END_TAG -> {
          val local = parser.name.substringAfter(':')
          when (local) {
            "v" -> inValue = false
            "t" -> inInlineStr = false
            "f" -> inFormula = false
            "c" -> if (inCell) {
              val colIdx = parseColumnIndexFromCellRef(cellRef) ?: nextColIndex
              nextColIndex = colIdx + 1
              val rawVal = valueBuf.toString().trim()
              val resolved = when (cellType) {
                "s" -> rawVal.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                "b" -> if (rawVal == "1") "TRUE" else "FALSE"
                "str", "inlineStr" -> rawVal
                else -> rawVal.ifBlank { formulaBuf.toString().trim().takeIf { it.isNotEmpty() }?.let { "=$it" }.orEmpty() }
              }.replace(Regex("\\s+"), " ").trim()
              if (resolved.isNotEmpty()) {
                currentRowCells[colIdx] = resolved
              }
              inCell = false
            }
            "row" -> if (inRow) {
              if (currentRowCells.isNotEmpty()) {
                val maxCol = currentRowCells.keys.maxOrNull() ?: 0
                val boundedMax = maxCol.coerceAtMost(MAX_COLUMNS - 1)
                val rowList = List(boundedMax + 1) { col -> currentRowCells[col].orEmpty() }
                if (rowList.any { it.isNotBlank() }) {
                  rows.add(rowList)
                }
              }
              inRow = false
              if (rows.size >= MAX_SCAN_ROWS_PER_SHEET) return rows
            }
          }
        }
      }
      event = parser.next()
    }
    return rows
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

  private fun parseColumnIndexFromCellRef(ref: String): Int? {
    if (ref.isBlank()) return null
    val letters = ref.takeWhile { it.isLetter() }.uppercase(Locale.ROOT)
    if (letters.isEmpty()) return null
    var index = 0
    for (ch in letters) {
      index = index * 26 + (ch - 'A' + 1)
    }
    return (index - 1).coerceAtLeast(0)
  }

  private fun columnIndexToLetters(index: Int): String {
    var n = index + 1
    val sb = StringBuilder()
    while (n > 0) {
      val rem = (n - 1) % 26
      sb.append(('A' + rem))
      n = (n - 1) / 26
    }
    return sb.reverse().toString()
  }

  private fun extractTrailingNumber(path: String): Int =
    Regex("""(\d+)\.xml$""").find(path)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE

  private fun attr(parser: XmlPullParser, localName: String): String {
    for (i in 0 until parser.attributeCount) {
      val name = parser.getAttributeName(i)
      if (name == localName || name.substringAfter(':') == localName) {
        return parser.getAttributeValue(i).orEmpty()
      }
    }
    return ""
  }

  private fun newXmlParser(bytes: ByteArray): XmlPullParser {
    val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
    return factory.newPullParser().apply { setInput(ByteArrayInputStream(bytes), "UTF-8") }
  }

  companion object {
    private const val MAX_ZIP_ENTRIES = 2_000
    private const val MAX_ENTRY_BYTES = 24L * 1024L * 1024L
    private const val MAX_TOTAL_READ_BYTES = 40L * 1024L * 1024L
    private const val MAX_COLUMNS = 64
    private const val MAX_SCAN_ROWS_PER_SHEET = 10_000
    private const val MAX_INDEXED_ROWS_PER_SHEET = 1_500
    private const val ROWS_PER_SECTION = 16
  }
}
