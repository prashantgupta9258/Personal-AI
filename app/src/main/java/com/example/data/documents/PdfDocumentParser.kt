package com.example.data.documents

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.data.vision.OfflineOcrEngine
import com.example.domain.model.DocumentFormat
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Offline PDF processor backed by Apache PDFBox-Android (text/structure/metadata/encryption detection)
 * and Android's built-in PdfRenderer + bundled ML Kit Text Recognition v2 for page previews
 * and scanned/mixed PDF OCR.
 *
 * Upgrades:
 * - Detects headings/subheadings inside pages for sharper structural chunking & citations
 * - Reconstructs aligned multi-space columns as Markdown table rows
 * - Uses content-stream ordering fallback when position-sorted extraction interleaves multi-column lines
 * - Normalizes equation & scientific symbols (`−`, `×`, `÷`, `Ω`) without losing prose
 * - Supports selective OCR on missing/scanned pages of mixed PDFs without discarding text pages
 */
class PdfDocumentParser : DocumentParser {
  override val supportedFormats: Set<DocumentFormat> = setOf(DocumentFormat.PDF)

  override suspend fun parse(
    context: Context,
    file: File,
    fileName: String,
    onProgress: (stage: String, fraction: Float) -> Unit,
  ): Result<ParsedDocument> = withContext(Dispatchers.IO) {
    runCatching {
      ensurePdfBoxInitialized(context)
      onProgress("Opening PDF…", 0.05f)

      val document = try {
        PDDocument.load(file)
      } catch (e: InvalidPasswordException) {
        throw DocumentParseException.PasswordProtected(
          "This PDF is password-protected and cannot be read offline without unlocking it first.",
          e,
        )
      } catch (e: Throwable) {
        throw DocumentParseException.CorruptedFile(
          "Unable to open PDF. The file may be corrupted or use an unsupported PDF feature.",
          e,
        )
      }

      document.use { pdDoc ->
        if (pdDoc.isEncrypted) {
          throw DocumentParseException.PasswordProtected(
            "This PDF is password-protected. Please remove the password before importing."
          )
        }

        val pageCount = pdDoc.numberOfPages
        if (pageCount <= 0) {
          throw DocumentParseException.EmptyDocument("This PDF contains no pages.")
        }

        val info = pdDoc.documentInformation
        val title = info?.title?.trim().orEmpty()
        val author = info?.author?.trim().orEmpty()
        val subject = info?.subject?.trim().orEmpty()

        val sortedStripper = PDFTextStripper().apply { sortByPosition = true }
        val streamStripper = PDFTextStripper().apply { sortByPosition = false }
        val sections = mutableListOf<ParsedSection>()
        val scannedPages = mutableListOf<Int>()

        for (page in 1..pageCount) {
          currentCoroutineContext().ensureActive()
          sortedStripper.startPage = page
          sortedStripper.endPage = page
          val sortedRaw = runCatching { sortedStripper.getText(pdDoc) }.getOrDefault("")

          // If position sorting shows heavy wide-gap column interleaving, prefer stream order
          val chosenRaw = if (looksInterleavedTwoColumn(sortedRaw)) {
            streamStripper.startPage = page
            streamStripper.endPage = page
            val streamRaw = runCatching { streamStripper.getText(pdDoc) }.getOrDefault("")
            if (streamRaw.trim().length >= sortedRaw.trim().length * 0.85) streamRaw else sortedRaw
          } else {
            sortedRaw
          }

          val structured = structureExtractedPage(chosenRaw)
          if (structured.length < MIN_SELECTABLE_CHARS_PER_PAGE) {
            scannedPages.add(page)
          }
          if (structured.isNotEmpty()) {
            val heading = detectPrimaryHeading(structured)
            val sectionTitle = if (heading != null) "Page $page: $heading" else "Page $page"
            sections.add(
              ParsedSection(
                pageNumber = page,
                sectionTitle = sectionTitle,
                content = structured,
              )
            )
          }
          onProgress(
            "Extracting page $page of $pageCount",
            0.1f + 0.85f * (page.toFloat() / pageCount.toFloat()),
          )
        }

        val isMostlyScanned = scannedPages.size >= maxOf(1, (pageCount + 1) / 2)
        val hasNoText = sections.isEmpty()

        ParsedDocument(
          format = DocumentFormat.PDF,
          sections = sections,
          metadata = DocumentMetadata(
            title = title,
            author = author,
            subject = subject,
            pageCount = pageCount,
            isScanned = isMostlyScanned || hasNoText || scannedPages.isNotEmpty(),
            usedOcr = false,
            scannedPageNumbers = scannedPages,
          ),
        )
      }
    }
  }

  /**
   * Renders scanned/low-text PDF pages using Android's [PdfRenderer] and extracts text
   * offline with the bundled ML Kit Text Recognition v2 engine.
   *
   * When [existingTextSections] are provided (mixed PDF), selectable pages are preserved and
   * OCR runs ONLY on [targetPages] (missing/low-text pages), keeping complete page numbering.
   */
  suspend fun extractScannedPdfWithOcr(
    file: File,
    maxPages: Int = DEFAULT_MAX_OCR_PAGES,
    targetPages: List<Int> = emptyList(),
    existingTextSections: List<ParsedSection> = emptyList(),
    onProgress: (stage: String, fraction: Float) -> Unit = { _, _ -> },
  ): Result<ParsedDocument> = withContext(Dispatchers.IO) {
    runCatching {
      val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
      descriptor.use { pfd ->
        val renderer = try {
          PdfRenderer(pfd)
        } catch (e: SecurityException) {
          throw DocumentParseException.PasswordProtected(
            "This PDF is password-protected and cannot be rendered for OCR.",
            e,
          )
        } catch (e: Throwable) {
          throw DocumentParseException.CorruptedFile(
            "Unable to render PDF pages for offline OCR.",
            e,
          )
        }

        renderer.use { pdf ->
          val totalPages = pdf.pageCount
          if (totalPages <= 0) {
            throw DocumentParseException.EmptyDocument("This PDF contains no pages.")
          }
          val pagesQueue = if (targetPages.isNotEmpty()) {
            targetPages.filter { it in 1..totalPages }.distinct().sorted().take(maxPages)
          } else {
            (1..minOf(totalPages, maxPages)).toList()
          }
          val sectionsByPage = existingTextSections.associateBy { it.pageNumber }.toMutableMap()
          val unreadablePages = mutableListOf<Int>()

          pagesQueue.forEachIndexed { idx, pageNum ->
            currentCoroutineContext().ensureActive()
            onProgress(
              "Running offline OCR on page $pageNum (${idx + 1}/${pagesQueue.size})…",
              idx.toFloat() / pagesQueue.size.coerceAtLeast(1).toFloat(),
            )
            val bitmap = renderPageFromRenderer(pdf, pageNum - 1, targetWidthPx = OCR_RENDER_WIDTH_PX)
            try {
              val ocr = OfflineOcrEngine.extractTextFromBitmap(bitmap).getOrNull()
              val text = ocr?.text?.trim().orEmpty()
              if (text.isNotEmpty()) {
                val structured = structureExtractedPage(text)
                val qualityNote = if (ocr != null && !ocr.quality.isReliable && ocr.quality.issues.isNotEmpty()) {
                  "[OCR Caution: ${ocr.quality.issues.first()}]\n"
                } else {
                  ""
                }
                sectionsByPage[pageNum] = ParsedSection(
                  pageNumber = pageNum,
                  sectionTitle = "Page $pageNum (OCR)",
                  content = "$qualityNote$structured".trim(),
                )
              } else {
                unreadablePages.add(pageNum)
              }
            } finally {
              bitmap.recycle()
            }
          }

          onProgress("Finished offline OCR", 1f)
          val ordered = sectionsByPage.values.sortedBy { it.pageNumber }
          ParsedDocument(
            format = DocumentFormat.PDF,
            sections = ordered,
            metadata = DocumentMetadata(
              pageCount = totalPages,
              isScanned = true,
              usedOcr = true,
              scannedPageNumbers = unreadablePages,
            ),
          )
        }
      }
    }
  }

  companion object {
    private const val MIN_SELECTABLE_CHARS_PER_PAGE = 20
    private const val DEFAULT_MAX_OCR_PAGES = 40
    private const val OCR_RENDER_WIDTH_PX = 1440
    private const val PREVIEW_RENDER_WIDTH_PX = 960
    private val initialized = AtomicBoolean(false)

    fun ensurePdfBoxInitialized(context: Context) {
      if (initialized.compareAndSet(false, true)) {
        runCatching { PDFBoxResourceLoader.init(context.applicationContext) }
          .onFailure { initialized.set(false) }
      }
    }

    /**
     * Renders a single 0-indexed PDF page into a crisp white-backed Bitmap for in-app preview.
     */
    suspend fun renderPdfPageBitmap(
      file: File,
      pageIndex: Int,
      targetWidthPx: Int = PREVIEW_RENDER_WIDTH_PX,
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
      runCatching {
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        descriptor.use { pfd ->
          PdfRenderer(pfd).use { renderer ->
            val safeIndex = pageIndex.coerceIn(0, (renderer.pageCount - 1).coerceAtLeast(0))
            renderPageFromRenderer(renderer, safeIndex, targetWidthPx)
          }
        }
      }
    }

    private fun renderPageFromRenderer(
      renderer: PdfRenderer,
      pageIndex: Int,
      targetWidthPx: Int,
    ): Bitmap {
      val page = renderer.openPage(pageIndex)
      return page.use { p ->
        val safeWidth = targetWidthPx.coerceIn(320, 1800)
        val scale = safeWidth.toFloat() / p.width.toFloat().coerceAtLeast(1f)
        val height = (p.height * scale).toInt().coerceIn(320, 2600)
        val bitmap = Bitmap.createBitmap(safeWidth, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        p.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        bitmap
      }
    }

    /** Detects wide mid-line whitespace gaps repeated across prose lines (2-column layout symptom). */
    internal fun looksInterleavedTwoColumn(raw: String): Boolean {
      val lines = raw.lines().filter { it.trim().length >= 35 }
      if (lines.size < 8) return false
      val wideGapLines = lines.count { line ->
        Regex("""[a-z.,;:] {6,}[A-Z]""").containsMatchIn(line)
      }
      return wideGapLines.toFloat() / lines.size >= 0.45f
    }

    /**
     * Normalizes math/symbol characters, preserves multi-column tables as Markdown rows,
     * and tags likely headings/subheadings cleanly.
     */
    internal fun structureExtractedPage(raw: String): String {
      if (raw.isBlank()) return ""
      val normalized = raw
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace("−", "-")
        .replace("×", "*")
        .replace("÷", "/")
        .replace("ﬁ", "fi")
        .replace("ﬂ", "fl")
        .replace(Regex("[ \t]+\n"), "\n")

      val rawLines = normalized.lines()
      val out = mutableListOf<String>()
      var tableBuffer = mutableListOf<List<String>>()

      fun flushTable() {
        if (tableBuffer.size >= 2) {
          val maxCols = tableBuffer.maxOf { it.size }
          val padded = tableBuffer.map { r -> if (r.size < maxCols) r + List(maxCols - r.size) { "" } else r }
          out.add("| " + padded.first().joinToString(" | ") { it.ifEmpty { " " } } + " |")
          out.add("| " + List(maxCols) { "---" }.joinToString(" | ") + " |")
          padded.drop(1).forEach { r ->
            out.add("| " + r.joinToString(" | ") { it.replace("|", "\\|") } + " |")
          }
          out.add("")
        } else {
          tableBuffer.forEach { r -> out.add(r.joinToString("  ")) }
        }
        tableBuffer.clear()
      }

      for (line in rawLines) {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
          flushTable()
          out.add("")
          continue
        }
        // Detect aligned tabular rows separated by 2+ spaces with 3+ cells
        val cells = trimmed.split(Regex("\\s{2,}")).map { it.trim() }.filter { it.isNotEmpty() }
        if (cells.size >= 3 && cells.all { it.length <= 42 }) {
          tableBuffer.add(cells)
          continue
        }
        flushTable()
        if (isLikelyHeading(trimmed)) {
          out.add("## $trimmed")
        } else {
          out.add(trimmed.replace(Regex("[ \t]{2,}"), " "))
        }
      }
      flushTable()

      return out.joinToString("\n")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
    }

    private fun isLikelyHeading(line: String): Boolean {
      if (line.length !in 4..72) return false
      if (line.endsWith(".") || line.endsWith(",") || line.endsWith(";")) return false
      if (Regex("""^(?:CHAPTER|SECTION|UNIT|MODULE|PART)\s+\d+""", RegexOption.IGNORE_CASE).containsMatchIn(line)) {
        return true
      }
      if (Regex("""^\d+(?:\.\d+){0,2}\s+[A-Z]""").containsMatchIn(line) && line.split(" ").size <= 9) {
        return true
      }
      val letters = line.filter { it.isLetter() }
      if (letters.length in 4..48 && letters.all { it.isUpperCase() } && line.split(" ").size <= 8) {
        return true
      }
      return false
    }

    internal fun detectPrimaryHeading(structured: String): String? =
      structured.lines()
        .firstOrNull { it.startsWith("## ") }
        ?.removePrefix("## ")
        ?.trim()
        ?.take(56)
        ?.takeIf { it.length >= 3 }
  }
}
