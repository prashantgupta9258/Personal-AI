package com.example.data.vision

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

data class OcrResult(
  val text: String,
  val detectedLanguage: String,
  val blockCount: Int,
  val lineCount: Int,
)

/**
 * Bundled, completely offline OCR engine powered by Google ML Kit Text Recognition v2.
 *
 * Because the Latin recognizer weights are statically bundled (`com.google.mlkit:text-recognition`),
 * text extraction works immediately with zero internet connection and zero Play Services download wait.
 * Images are decoded with EXIF orientation correction before recognition to handle rotated photos.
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
  suspend fun extractTextFromBitmap(bitmap: android.graphics.Bitmap): Result<OcrResult> =
    withContext(Dispatchers.IO) {
      runCatching { extractTextFromBitmapInternal(bitmap) }
    }

  private suspend fun extractTextFromBitmapInternal(bitmap: android.graphics.Bitmap): OcrResult {
    // Orientation is already corrected onto the bitmap pixels, so rotationDegrees = 0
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

    // Preserve reading order by sorting blocks top-to-bottom, then left-to-right within rows
    val sortedBlocks = visionText.textBlocks.sortedWith(
      compareBy<com.google.mlkit.vision.text.Text.TextBlock> {
        (it.boundingBox?.top ?: 0) / 24
      }.thenBy {
        it.boundingBox?.left ?: 0
      }
    )

    val orderedLines = mutableListOf<String>()
    val languageCounts = mutableMapOf<String, Int>()
    sortedBlocks.forEach { block ->
      val lang = block.recognizedLanguage
      if (lang.isNotBlank() && lang != "und") {
        languageCounts[lang] = (languageCounts[lang] ?: 0) + 1
      }
      val lines = block.lines.sortedWith(
        compareBy<com.google.mlkit.vision.text.Text.Line> { it.boundingBox?.top ?: 0 }
          .thenBy { it.boundingBox?.left ?: 0 }
      )
      lines.forEach { line ->
        val t = line.text.trim()
        if (t.isNotEmpty()) orderedLines.add(t)
      }
      if (lines.isNotEmpty()) orderedLines.add("")
    }

    val combined = orderedLines
      .joinToString("\n")
      .replace(Regex("\n{3,}"), "\n\n")
      .trim()

    val detectedCode = languageCounts.maxByOrNull { it.value }?.key
    val readableLang = if (!detectedCode.isNullOrBlank()) {
      val loc = Locale.forLanguageTag(detectedCode)
      loc.displayLanguage.ifBlank { detectedCode.uppercase(Locale.ROOT) }
    } else {
      if (combined.isNotEmpty()) "Latin script" else "None detected"
    }

    return OcrResult(
      text = combined,
      detectedLanguage = readableLang,
      blockCount = sortedBlocks.size,
      lineCount = orderedLines.count { it.isNotEmpty() },
    )
  }
}
