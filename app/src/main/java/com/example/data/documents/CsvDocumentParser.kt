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

data class CsvPageData(
  val headers: List<String>,
  val rows: List<List<String>>,
  val totalRowsRead: Int,
  val hasMore: Boolean,
)

/**
 * Memory-efficient streaming CSV/TSV parser (RFC-4180 aware).
 *
 * - Auto-detects delimiter (`,`, `;`, or `\t`).
 * - Handles quoted cells, escaped quotes (`""`), and BOM markers.
 * - Never loads massive CSVs completely into memory: builds single-pass column summary stats
 *   plus grouped row chunks for local retrieval and paginated table previews.
 */
class CsvDocumentParser : DocumentParser {
  override val supportedFormats: Set<DocumentFormat> = setOf(DocumentFormat.CSV)

  override suspend fun parse(
    context: Context,
    file: File,
    fileName: String,
    onProgress: (stage: String, fraction: Float) -> Unit,
  ): Result<ParsedDocument> = withContext(Dispatchers.IO) {
    runCatching {
      val totalBytes = file.length().coerceAtLeast(1L)
      var bytesRead = 0L

      val sections = mutableListOf<ParsedSection>()
      var headers: List<String> = emptyList()
      var delimiter = ','
      var totalRows = 0
      var sectionNum = 1
      val batchLines = mutableListOf<String>()

      // Single-pass column stats for grounded summaries
      var nonEmptyCounts = IntArray(0)
      var numericCounts = IntArray(0)
      var numericSums = DoubleArray(0)
      var numericMins = DoubleArray(0)
      var numericMaxs = DoubleArray(0)

      BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8), 16_384).use { reader ->
        var first = true
        while (true) {
          currentCoroutineContext().ensureActive()
          val rawLine = readLogicalCsvRecord(reader) ?: break
          bytesRead += rawLine.toByteArray(Charsets.UTF_8).size + 1L
          val line = if (first) {
            first = false
            val stripped = rawLine.removePrefix("\uFEFF")
            delimiter = detectDelimiter(stripped)
            stripped
          } else {
            rawLine
          }
          if (line.isBlank()) continue

          val fields = parseCsvLine(line, delimiter)
          if (headers.isEmpty()) {
            headers = fields.mapIndexed { idx, col ->
              col.trim().ifBlank { "Column ${idx + 1}" }
            }
            nonEmptyCounts = IntArray(headers.size)
            numericCounts = IntArray(headers.size)
            numericSums = DoubleArray(headers.size)
            numericMins = DoubleArray(headers.size) { Double.POSITIVE_INFINITY }
            numericMaxs = DoubleArray(headers.size) { Double.NEGATIVE_INFINITY }
            continue
          }

          totalRows++
          headers.indices.forEach { col ->
            val value = fields.getOrNull(col)?.trim().orEmpty()
            if (value.isNotEmpty()) {
              nonEmptyCounts[col]++
              val parsed = value.replace(",", "").toDoubleOrNull()
              if (parsed != null && parsed.isFinite()) {
                numericCounts[col]++
                numericSums[col] += parsed
                if (parsed < numericMins[col]) numericMins[col] = parsed
                if (parsed > numericMaxs[col]) numericMaxs[col] = parsed
              }
            }
          }

          // Store up to MAX_INDEXED_ROWS into retrieval chunks so huge CSVs don't bloat SQLite
          if (totalRows <= MAX_INDEXED_ROWS) {
            val rowText = headers.mapIndexed { idx, h ->
              "$h=${fields.getOrNull(idx)?.trim().orEmpty()}"
            }.joinToString(", ")
            batchLines.add("Row $totalRows: $rowText")
            if (batchLines.size >= ROWS_PER_CHUNK) {
              val firstRow = totalRows - batchLines.size + 1
              sections.add(
                ParsedSection(
                  pageNumber = sectionNum++,
                  sectionTitle = "Rows $firstRow–$totalRows",
                  content = batchLines.joinToString("\n"),
                )
              )
              batchLines.clear()
            }
          }

          if (totalRows % 500 == 0) {
            onProgress(
              "Streaming CSV row $totalRows…",
              (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0.05f, 0.95f),
            )
          }
          if (totalRows >= MAX_SCAN_ROWS) break
        }
      }

      if (headers.isEmpty()) {
        throw DocumentParseException.EmptyDocument("This CSV file appears to be empty.")
      }

      if (batchLines.isNotEmpty()) {
        val firstRow = (totalRows.coerceAtMost(MAX_INDEXED_ROWS) - batchLines.size + 1).coerceAtLeast(1)
        val lastRow = totalRows.coerceAtMost(MAX_INDEXED_ROWS)
        sections.add(
          ParsedSection(
            pageNumber = sectionNum,
            sectionTitle = "Rows $firstRow–$lastRow",
            content = batchLines.joinToString("\n"),
          )
        )
      }

      // Prepend a concise dataset overview section so summarization & schema Q&A always have exact stats
      val summaryContent = buildString {
        append("Dataset: $fileName\n")
        append("Columns (${headers.size}): ${headers.joinToString(", ")}\n")
        append("Total rows scanned: $totalRows")
        if (totalRows >= MAX_SCAN_ROWS) append(" (capped at $MAX_SCAN_ROWS for mobile performance)")
        append("\n")
        if (totalRows > MAX_INDEXED_ROWS) {
          append("Detailed row search indexes the first $MAX_INDEXED_ROWS rows; column stats cover all $totalRows scanned rows.\n")
        }
        append("\nColumn Statistics:\n")
        headers.forEachIndexed { idx, col ->
          append("- $col: ${nonEmptyCounts[idx]} non-empty")
          if (numericCounts[idx] > 0 && numericCounts[idx] >= nonEmptyCounts[idx] / 2) {
            val avg = numericSums[idx] / numericCounts[idx]
            append(
              " | numeric min=${"%.2f".format(numericMins[idx])}, max=${"%.2f".format(numericMaxs[idx])}, avg=${"%.2f".format(avg)}"
            )
          }
          append("\n")
        }
      }.trim()

      val allSections = listOf(
        ParsedSection(
          pageNumber = 1,
          sectionTitle = "Dataset Summary",
          content = summaryContent,
        )
      ) + sections.mapIndexed { idx, sec -> sec.copy(pageNumber = idx + 2) }

      ParsedDocument(
        format = DocumentFormat.CSV,
        sections = allSections,
        metadata = DocumentMetadata(
          title = fileName.substringBeforeLast('.'),
          pageCount = allSections.size,
          rowCount = totalRows,
          csvHeaders = headers,
        ),
      )
    }
  }

  companion object {
    private const val ROWS_PER_CHUNK = 18
    private const val MAX_INDEXED_ROWS = 3000
    private const val MAX_SCAN_ROWS = 100_000

    /**
     * Reads a single page of CSV rows directly from disk with optional case-insensitive search
     * filter — never loading the entire file into RAM.
     */
    suspend fun readPage(
      file: File,
      offsetRows: Int = 0,
      limitRows: Int = 40,
      filterQuery: String = "",
    ): Result<CsvPageData> = withContext(Dispatchers.IO) {
      runCatching {
        val needle = filterQuery.trim().lowercase()
        var headers: List<String> = emptyList()
        var delimiter = ','
        val rows = mutableListOf<List<String>>()
        var matchedCount = 0
        var hasMore = false

        BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8), 16_384).use { reader ->
          var first = true
          while (true) {
            val rawLine = readLogicalCsvRecord(reader) ?: break
            val line = if (first) {
              first = false
              val stripped = rawLine.removePrefix("\uFEFF")
              delimiter = detectDelimiter(stripped)
              stripped
            } else rawLine
            if (line.isBlank()) continue
            val fields = parseCsvLine(line, delimiter)
            if (headers.isEmpty()) {
              headers = fields.mapIndexed { idx, c -> c.trim().ifBlank { "Column ${idx + 1}" } }
              continue
            }
            if (needle.isNotEmpty() && !line.lowercase().contains(needle)) continue
            if (matchedCount >= offsetRows) {
              if (rows.size < limitRows) {
                rows.add(fields.map { it.trim() })
              } else {
                hasMore = true
                break
              }
            }
            matchedCount++
          }
        }
        CsvPageData(headers = headers, rows = rows, totalRowsRead = matchedCount, hasMore = hasMore)
      }
    }

    fun detectDelimiter(headerLine: String): Char {
      val counts = mapOf(
        ',' to headerLine.count { it == ',' },
        ';' to headerLine.count { it == ';' },
        '\t' to headerLine.count { it == '\t' },
      )
      return counts.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.key ?: ','
    }

    fun parseCsvLine(line: String, delimiter: Char): List<String> {
      val result = mutableListOf<String>()
      val cell = StringBuilder()
      var inQuotes = false
      var i = 0
      while (i < line.length) {
        val ch = line[i]
        when {
          ch == '"' -> {
            if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
              cell.append('"')
              i++
            } else {
              inQuotes = !inQuotes
            }
          }
          ch == delimiter && !inQuotes -> {
            result.add(cell.toString())
            cell.clear()
          }
          else -> cell.append(ch)
        }
        i++
      }
      result.add(cell.toString())
      return result
    }

    /** Handles quoted CSV fields that span multiple lines safely. */
    private fun readLogicalCsvRecord(reader: BufferedReader): String? {
      val firstLine = reader.readLine() ?: return null
      if (firstLine.count { it == '"' } % 2 == 0) return firstLine
      val combined = StringBuilder(firstLine)
      var linesAdded = 0
      while (combined.count { it == '"' } % 2 != 0 && linesAdded < 20) {
        val next = reader.readLine() ?: break
        combined.append('\n').append(next)
        linesAdded++
      }
      return combined.toString()
    }
  }
}
