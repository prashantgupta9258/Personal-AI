package com.example.data.vision

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class VisualLayoutKind {
  PROSE_OR_DOCUMENT,
  TABLE_DETECTED,
  MATH_EQUATION,
  POSSIBLE_DIAGRAM_OR_CHART,
  LOW_OR_NO_TEXT,
}

data class OcrQuality(
  val isReliable: Boolean,
  val score: Float,
  val issues: List<String>,
)

data class OcrQuestionPart(
  val label: String,
  val text: String,
)

data class OcrResult(
  val text: String,
  val detectedLanguage: String,
  val blockCount: Int,
  val lineCount: Int,
  val quality: OcrQuality = OcrQuality(isReliable = true, score = 1f, issues = emptyList()),
  val questionParts: List<OcrQuestionPart> = emptyList(),
  val usedPreprocessing: Boolean = false,
  val layoutKind: VisualLayoutKind = VisualLayoutKind.PROSE_OR_DOCUMENT,
  val requiresVisionModelForFullUnderstanding: Boolean = false,
)

/**
 * Bundled, completely offline OCR engine powered by Google ML Kit Text Recognition v2.
 *
 * Improvements for question, table, equation & diagram images:
 * - Preserves reading order top-to-bottom, left-to-right using bounding-box row grouping.
 * - Reconstructs multi-column tables detected spatially into Markdown table rows.
 * - Retries automatically with grayscale + high-contrast preprocessing when the initial
 *   pass is empty or low-quality (e.g. dim or shadowed notebook photos).
 * - Normalizes common math/symbol OCR mistakes without corrupting plain English words.
 * - Classifies visual layout ([VisualLayoutKind]) so text-only models honestly flag diagrams/charts
 *   and recommend a multimodal vision model (Gemma 4 E2B / E4B) instead of guessing pixels.
 * - Splits multi-question images (`Q1.`, `Q2.`, `1)`, `2)`) while keeping question labels.
 */
object OfflineOcrEngine {

  private val recognizer by lazy {
    TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
  }

  suspend fun extractTextFromFile(imageFile: File): Result<OcrResult> = withContext(Dispatchers.IO) {
    runCatching {
      if (!imageFile.exists() || imageFile.length() == 0L) {
        error("Image file is missing or cannot be read.")
      }
      val bitmap = ImageProcessor.decodeForAnalysis(imageFile, maxDimension = ImageProcessor.OCR_MAX_PX)
        ?: error("Unable to decode image for OCR. The format may be unsupported or corrupted.")

      try {
        extractTextFromBitmapInternal(bitmap)
      } finally {
        bitmap.recycle()
      }
    }
  }

  /**
   * Runs offline OCR on an in-memory [bitmap] (for example a rendered scanned PDF page).
   * The caller remains responsible for recycling [bitmap].
   */
  suspend fun extractTextFromBitmap(bitmap: Bitmap): Result<OcrResult> =
    withContext(Dispatchers.IO) {
      runCatching { extractTextFromBitmapInternal(bitmap) }
    }

  private suspend fun extractTextFromBitmapInternal(bitmap: Bitmap): OcrResult {
    val firstPass = runRecognizer(bitmap)
    val firstQuality = assessOcrQuality(firstPass.text)

    var best = firstPass
    var bestQuality = firstQuality
    var usedPreproc = false

    // Retry with contrast-enhanced grayscale bitmap if raw pass was weak or empty
    if (!firstQuality.isReliable || firstPass.text.length < 15) {
      val enhanced = preprocessForOcr(bitmap)
      try {
        val secondPass = runRecognizer(enhanced)
        val secondQuality = assessOcrQuality(secondPass.text)
        if (secondQuality.score > bestQuality.score || (best.text.length < 10 && secondPass.text.length > best.text.length)) {
          best = secondPass
          bestQuality = secondQuality
          usedPreproc = true
        }
      } finally {
        if (enhanced !== bitmap) enhanced.recycle()
      }
    }

    val normalized = normalizeOcrMathText(best.text)
    val finalQuality = assessOcrQuality(normalized)
    val layout = classifyVisualLayout(normalized, best.blockCount, best.lineCount, best.detectedTable)
    val needsVision = layout == VisualLayoutKind.POSSIBLE_DIAGRAM_OR_CHART || layout == VisualLayoutKind.LOW_OR_NO_TEXT
    val parts = splitMultiQuestions(normalized)

    return OcrResult(
      text = normalized,
      detectedLanguage = best.language,
      blockCount = best.blockCount,
      lineCount = best.lineCount,
      quality = finalQuality,
      questionParts = parts,
      usedPreprocessing = usedPreproc,
      layoutKind = layout,
      requiresVisionModelForFullUnderstanding = needsVision,
    )
  }

  private data class PassData(
    val text: String,
    val language: String,
    val blockCount: Int,
    val lineCount: Int,
    val detectedTable: Boolean,
  )

  private data class PositionedLine(
    val top: Int,
    val left: Int,
    val right: Int,
    val height: Int,
    val text: String,
  )

  private suspend fun runRecognizer(bitmap: Bitmap): PassData {
    val inputImage = InputImage.fromBitmap(bitmap, 0)
    val visionText = suspendCancellableCoroutine { cont ->
      recognizer.process(inputImage)
        .addOnSuccessListener { result ->
          if (cont.isActive) cont.resume(result)
        }
        .addOnFailureListener { err ->
          if (cont.isActive) cont.resumeWithException(err)
        }
    }

    val languageCounts = mutableMapOf<String, Int>()
    val allLines = mutableListOf<PositionedLine>()

    visionText.textBlocks.forEach { block ->
      val lang = block.recognizedLanguage
      if (lang.isNotBlank() && lang != "und") {
        languageCounts[lang] = (languageCounts[lang] ?: 0) + 1
      }
      block.lines.forEach { line ->
        val t = line.text.trim()
        val box = line.boundingBox
        if (t.isNotEmpty() && box != null) {
          allLines.add(
            PositionedLine(
              top = box.top,
              left = box.left,
              right = box.right,
              height = (box.bottom - box.top).coerceAtLeast(1),
              text = t,
            )
          )
        }
      }
    }

    val (combined, detectedTable) = reconstructLayoutLines(allLines)

    val detectedCode = languageCounts.maxByOrNull { it.value }?.key
    val readableLang = if (!detectedCode.isNullOrBlank()) {
      val loc = Locale.forLanguageTag(detectedCode)
      loc.displayLanguage.ifBlank { detectedCode.uppercase(Locale.ROOT) }
    } else {
      if (combined.isNotEmpty()) "Latin script" else "None detected"
    }

    return PassData(
      text = combined,
      language = readableLang,
      blockCount = visionText.textBlocks.size,
      lineCount = allLines.size,
      detectedTable = detectedTable,
    )
  }

  /**
   * Groups ML Kit lines into horizontal reading rows and converts multi-column aligned rows
   * into Markdown table format so row/column relationships are preserved.
   */
  private fun reconstructLayoutLines(lines: List<PositionedLine>): Pair<String, Boolean> {
    if (lines.isEmpty()) return "" to false
    val medianH = lines.map { it.height }.sorted()[lines.size / 2].coerceAtLeast(10)
    val rowTolerance = (medianH * 0.65f).toInt().coerceIn(8, 28)

    val sorted = lines.sortedWith(compareBy<PositionedLine> { it.top }.thenBy { it.left })
    val rows = mutableListOf<MutableList<PositionedLine>>()

    for (line in sorted) {
      val targetRow = rows.lastOrNull { row ->
        val avgTop = row.map { it.top }.average()
        kotlin.math.abs(line.top - avgTop) <= rowTolerance
      }
      if (targetRow != null) {
        targetRow.add(line)
      } else {
        rows.add(mutableListOf(line))
      }
    }

    val rowCells = rows.map { row ->
      row.sortBy { it.left }
      val cells = mutableListOf<String>()
      var currentCell = StringBuilder(row.first().text)
      var prevRight = row.first().right
      val colGap = (medianH * 2.1f).toInt().coerceAtLeast(28)

      for (i in 1 until row.size) {
        val next = row[i]
        if (next.left - prevRight >= colGap) {
          cells.add(currentCell.toString().trim())
          currentCell = StringBuilder(next.text)
        } else {
          currentCell.append(' ').append(next.text)
        }
        prevRight = next.right
      }
      cells.add(currentCell.toString().trim())
      cells.toList()
    }

    val out = mutableListOf<String>()
    var tableBuf = mutableListOf<List<String>>()
    var foundTable = false

    fun flushTable() {
      if (tableBuf.size >= 2) {
        foundTable = true
        val maxCols = tableBuf.maxOf { it.size }
        val padded = tableBuf.map { r -> if (r.size < maxCols) r + List(maxCols - r.size) { "" } else r }
        out.add("| " + padded.first().joinToString(" | ") { it.ifEmpty { " " } } + " |")
        out.add("| " + List(maxCols) { "---" }.joinToString(" | ") + " |")
        padded.drop(1).forEach { r ->
          out.add("| " + r.joinToString(" | ") { it.replace("|", "\\|") } + " |")
        }
        out.add("")
      } else {
        tableBuf.forEach { r -> out.add(r.joinToString(" ")) }
      }
      tableBuf.clear()
    }

    rowCells.forEach { cells ->
      if (cells.size >= 3 && cells.all { it.length <= 42 }) {
        tableBuf.add(cells)
      } else {
        flushTable()
        out.add(cells.joinToString("  "))
      }
    }
    flushTable()

    return out.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim() to foundTable
  }

  /**
   * Classifies what kind of image content OCR extracted so text-only models stay strictly honest
   * about diagrams, charts, graphs, or handwritten sketches.
   */
  internal fun classifyVisualLayout(
    text: String,
    blockCount: Int,
    lineCount: Int,
    detectedTable: Boolean = false,
  ): VisualLayoutKind {
    val clean = text.trim()
    if (clean.isEmpty() || clean.length < 6) return VisualLayoutKind.LOW_OR_NO_TEXT
    if (detectedTable || clean.lines().count { it.trim().startsWith("|") && it.count { c -> c == '|' } >= 3 } >= 2) {
      return VisualLayoutKind.TABLE_DETECTED
    }
    val words = clean.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val avgWordsPerBlock = words.size.toFloat() / blockCount.coerceAtLeast(1)
    val shortLabelBlocks = clean.lines().count { it.trim().length in 1..14 }
    val shortLabelRatio = shortLabelBlocks.toFloat() / lineCount.coerceAtLeast(1)
    val hasMathOperators = Regex("""[=+\-*/^√∫∑]|(?:\b(?:sin|cos|tan|log|lim|ohm|kohm|Mohm|volt|amp|Hz)\b)""", RegexOption.IGNORE_CASE)
      .findAll(clean).count() >= 2

    if (blockCount >= 4 && avgWordsPerBlock <= 3.5f && shortLabelRatio >= 0.65f) {
      return VisualLayoutKind.POSSIBLE_DIAGRAM_OR_CHART
    }
    if (hasMathOperators && words.size <= 60) {
      return VisualLayoutKind.MATH_EQUATION
    }
    return VisualLayoutKind.PROSE_OR_DOCUMENT
  }

  /**
   * Produces a grayscale, contrast-boosted bitmap to improve OCR on dim, yellowed, or shadowed photos.
   */
  private fun preprocessForOcr(source: Bitmap): Bitmap {
    val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    val gray = ColorMatrix().apply { setSaturation(0f) }
    val contrast = 1.45f
    val translate = (-0.5f * contrast + 0.5f) * 255f + 12f
    val contrastMatrix = ColorMatrix(
      floatArrayOf(
        contrast, 0f, 0f, 0f, translate,
        0f, contrast, 0f, 0f, translate,
        0f, 0f, contrast, 0f, translate,
        0f, 0f, 0f, 1f, 0f,
      )
    )
    gray.postConcat(contrastMatrix)
    paint.colorFilter = ColorMatrixColorFilter(gray)
    canvas.drawBitmap(source, 0f, 0f, paint)
    return out
  }

  /**
   * Cleans common OCR glitches in mathematical/scientific expressions while preserving prose.
   */
  internal fun normalizeOcrMathText(raw: String): String {
    if (raw.isBlank()) return ""
    return raw
      .replace("\r\n", "\n")
      .replace("−", "-")
      .replace("–", "-")
      .replace("—", "-")
      .replace("×", "*")
      .replace("÷", "/")
      .replace(Regex("""[kK][ΩΩ]"""), "kohm")
      .replace(Regex("""M[ΩΩ]"""), "Mohm")
      .replace(Regex("""m[ΩΩ]"""), "mohm")
      .replace("Ω", " ohm")
      .replace("Ω", " ohm")
      .replace(Regex("""(\d)\s+[xX]\s+(\d)"""), "$1 * $2")
      .replace(Regex("""\b0(hms?)\b""", RegexOption.IGNORE_CASE), "o$1")
      .replace(Regex("""(\d)[Oo](\d)"""), "$1" + "0" + "$2")
      .replace(Regex("""(\d)[Oo]\b"""), "$1" + "0")
      .replace(Regex("""\bm/s\s+2\b""", RegexOption.IGNORE_CASE), "m/s^2")
      .replace(Regex("""\bcm\s+2\b""", RegexOption.IGNORE_CASE), "cm^2")
      .replace(Regex("""[ \t]+"""), " ")
      .replace(Regex("""\n{3,}"""), "\n\n")
      .trim()
  }

  /**
   * Evaluates OCR text quality honestly so downstream solvers never guess unreadable values.
   */
  internal fun assessOcrQuality(text: String): OcrQuality {
    val clean = text.trim()
    if (clean.isEmpty()) {
      return OcrQuality(
        isReliable = false,
        score = 0f,
        issues = listOf("No readable text detected in the image (bundled OCR supports printed Latin/English text and numbers)."),
      )
    }

    val issues = mutableListOf<String>()
    var score = 1.0f

    val nonSpace = clean.filterNot { it.isWhitespace() }
    val validChars = nonSpace.count { it.isLetterOrDigit() || it in ".,;:?!+-*/=^()[]{}%|°_'\"" }
    val noiseRatio = 1f - (validChars.toFloat() / nonSpace.length.coerceAtLeast(1))
    if (noiseRatio > 0.25f) {
      issues.add("High symbol noise (${(noiseRatio * 100).toInt()}%) — image may be blurry, rotated, or handwritten.")
      score -= 0.4f
    } else if (noiseRatio > 0.12f) {
      issues.add("Some unclear symbols detected; please verify extracted numbers/signs.")
      score -= 0.15f
    }

    val lines = clean.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val shortFragmentLines = lines.count { it.length <= 2 && it.none { c -> c.isDigit() } }
    if (lines.size >= 4 && shortFragmentLines.toFloat() / lines.size > 0.4f) {
      issues.add("Text appears heavily fragmented across lines (possible diagram labels, skewed photo, or handwriting).")
      score -= 0.25f
    }

    if (Regex("""[+\-*/=]\s*$""").containsMatchIn(clean) || Regex("""^\s*[*/=]""").containsMatchIn(clean)) {
      issues.add("An equation appears cut off or missing a value near an operator (+, −, *, /, =).")
      score -= 0.2f
    }

    val clamped = score.coerceIn(0f, 1f)
    return OcrQuality(
      isReliable = clamped >= 0.65f && issues.none { it.contains("No readable") || it.contains("cut off") },
      score = clamped,
      issues = issues,
    )
  }

  /**
   * Splits multi-question OCR text (`Q1.`, `Q2.`, `1)`, `2)`, `(a)`, `(b)`) while keeping labels.
   */
  internal fun splitMultiQuestions(text: String): List<OcrQuestionPart> {
    val clean = text.trim()
    if (clean.isEmpty()) return emptyList()

    val lineMatches = Regex("""(?m)^\s*(Q\.?\s*\d+|\d+[.)]|\([a-z0-9]+\))\s+(.+)$""").findAll(clean).toList()
    if (lineMatches.size >= 2) {
      return lineMatches.map { m ->
        OcrQuestionPart(
          label = m.groupValues[1].trim(),
          text = m.groupValues[2].trim(),
        )
      }
    }

    val inlineMatches = Regex("""(?:^|\s)(Q\.?\s*\d+)[.:)]\s*""").findAll(clean).toList()
    if (inlineMatches.size >= 2) {
      return inlineMatches.mapIndexed { idx, hit ->
        val start = hit.range.last + 1
        val end = if (idx + 1 < inlineMatches.size) inlineMatches[idx + 1].range.first else clean.length
        OcrQuestionPart(
          label = hit.groupValues[1].trim(),
          text = clean.substring(start, end).trim(),
        )
      }.filter { it.text.isNotBlank() }
    }

    return listOf(OcrQuestionPart(label = "Q1", text = clean))
  }
}
