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
 * Offline PDF processor backed by Apache PDFBox-Android (text/metadata/encryption detection)
 * and Android's built-in PdfRenderer + bundled ML Kit Text Recognition v2 for page previews
 * and scanned PDF OCR.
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

        val stripper = PDFTextStripper().apply {
          sortByPosition = true
        }
        val sections = mutableListOf<ParsedSection>()
        val scannedPages = mutableListOf<Int>()

        for (page in 1..pageCount) {
          currentCoroutineContext().ensureActive()
          stripper.startPage = page
          stripper.endPage = page
          val rawText = runCatching { stripper.getText(pdDoc) }.getOrDefault("")
          val normalized = normalizeExtractedText(rawText)
          if (normalized.length < MIN_SELECTABLE_CHARS_PER_PAGE) {
            scannedPages.add(page)
          }
          if (normalized.isNotEmpty()) {
            sections.add(
              ParsedSection(
                pageNumber = page,
                sectionTitle = "Page $page",
                content = normalized,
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
            isScanned = isMostlyScanned || hasNoText,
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
   */
  suspend fun extractScannedPdfWithOcr(
    file: File,
    maxPages: Int = DEFAULT_MAX_OCR_PAGES,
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
          val pagesToScan = minOf(totalPages, maxPages)
          val sections = mutableListOf<ParsedSection>()

          for (index in 0 until pagesToScan) {
            currentCoroutineContext().ensureActive()
            val pageNum = index + 1
            onProgress(
              "Running offline OCR on page $pageNum of $pagesToScan…",
              index.toFloat() / pagesToScan.toFloat(),
            )
            val bitmap = renderPageFromRenderer(pdf, index, targetWidthPx = OCR_RENDER_WIDTH_PX)
            try {
              val ocr = OfflineOcrEngine.extractTextFromBitmap(bitmap).getOrNull()
              val text = ocr?.text?.trim().orEmpty()
              if (text.isNotEmpty()) {
                sections.add(
                  ParsedSection(
                    pageNumber = pageNum,
                    sectionTitle = "Page $pageNum (OCR)",
                    content = text,
                  )
                )
              }
            } finally {
              bitmap.recycle()
            }
          }

          onProgress("Finished offline OCR", 1f)
          ParsedDocument(
            format = DocumentFormat.PDF,
            sections = sections,
            metadata = DocumentMetadata(
              pageCount = totalPages,
              isScanned = true,
              usedOcr = true,
              scannedPageNumbers = emptyList(),
            ),
          )
        }
      }
    }
  }

  companion object {
    private const val MIN_SELECTABLE_CHARS_PER_PAGE = 20
    private const val DEFAULT_MAX_OCR_PAGES = 25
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

    private fun normalizeExtractedText(raw: String): String =
      raw.replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace(Regex("[ \t]+\n"), "\n")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
  }
}
