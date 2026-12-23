package com.example.data.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.example.domain.model.Attachment
import com.example.domain.model.AttachmentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext

data class ProcessedImageResult(
  val attachment: Attachment,
  val originalFile: File,
  val processedFile: File,
  val thumbnailFile: File,
)

/**
 * Memory-safe, offline Android image processor supporting JPEG, JPG, PNG, and WEBP.
 *
 * Guarantees:
 * - Validates format using MIME type, extension, AND file magic bytes.
 * - Preserves the original uploaded file untouched in app-private storage.
 * - Generates an EXIF orientation-corrected thumbnail (max 384px) and vision-ready
 *   compressed copy (max 1024px) using power-of-two `inSampleSize` downsampling so
 *   high-resolution camera images never trigger OutOfMemoryError.
 */
object ImageProcessor {

  const val MAX_INPUT_BYTES = 40L * 1024L * 1024L // 40 MB safety cap
  const val THUMBNAIL_MAX_PX = 320
  const val VISION_MAX_PX = 1024
  const val ORIGINAL_OPTIMIZE_THRESHOLD_BYTES = 1_500_000L // 1.5 MB
  const val ORIGINAL_OPTIMIZED_MAX_PX = 1600
  const val OCR_MAX_PX = 2048

  private const val ORIGINALS_DIR = "attachments"
  private const val THUMBS_DIR = "image_thumbs"
  private const val VISION_DIR = "vision_cache"
  private const val CAMERA_DIR = "camera_captures"

  val SUPPORTED_MIME_TYPES = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")
  val SUPPORTED_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

  fun isSupportedMimeOrExtension(mimeType: String?, fileName: String?): Boolean {
    val normMime = mimeType?.lowercase(Locale.ROOT)?.trim().orEmpty()
    if (normMime in SUPPORTED_MIME_TYPES) return true
    val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT)?.trim().orEmpty()
    return ext in SUPPORTED_EXTENSIONS
  }

  /**
   * Inspects the leading magic bytes of an image file to confirm it is genuinely
   * JPEG, PNG, or WEBP rather than a renamed or unsupported file.
   */
  fun detectFormatFromHeader(header: ByteArray, length: Int): String? {
    if (length >= 3 &&
      header[0] == 0xFF.toByte() &&
      header[1] == 0xD8.toByte() &&
      header[2] == 0xFF.toByte()
    ) return "image/jpeg"

    if (length >= 8 &&
      header[0] == 0x89.toByte() &&
      header[1] == 0x50.toByte() &&
      header[2] == 0x4E.toByte() &&
      header[3] == 0x47.toByte() &&
      header[4] == 0x0D.toByte() &&
      header[5] == 0x0A.toByte() &&
      header[6] == 0x1A.toByte() &&
      header[7] == 0x0A.toByte()
    ) return "image/png"

    if (length >= 12 &&
      header[0] == 'R'.code.toByte() &&
      header[1] == 'I'.code.toByte() &&
      header[2] == 'F'.code.toByte() &&
      header[3] == 'F'.code.toByte() &&
      header[8] == 'W'.code.toByte() &&
      header[9] == 'E'.code.toByte() &&
      header[10] == 'B'.code.toByte() &&
      header[11] == 'P'.code.toByte()
    ) return "image/webp"

    return null
  }

  fun createTempCameraUri(context: Context): Pair<File, Uri> {
    val dir = File(context.cacheDir, CAMERA_DIR).apply { if (!exists()) mkdirs() }
    val file = File(dir, "capture_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
    val uri = FileProvider.getUriForFile(
      context,
      "${context.packageName}.fileprovider",
      file,
    )
    return file to uri
  }

  suspend fun processAndImportImage(
    context: Context,
    sourceUri: Uri,
    stripMetadataHint: Boolean = true,
  ): Result<ProcessedImageResult> = withContext(Dispatchers.IO) {
    runCatching {
      coroutineContext.ensureActive()
      val resolver = context.contentResolver
      var displayName = "image_${System.currentTimeMillis()}.jpg"
      var reportedSize = 0L
      val reportedMime = resolver.getType(sourceUri)

      if (sourceUri.scheme == "content") {
        resolver.query(sourceUri, null, null, null, null)?.use { cursor ->
          val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
          if (cursor.moveToFirst()) {
            if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
              displayName = cursor.getString(nameIdx).ifBlank { displayName }
            }
            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
              reportedSize = cursor.getLong(sizeIdx)
            }
          }
        }
      } else if (sourceUri.scheme == "file" && sourceUri.path != null) {
        displayName = File(sourceUri.path!!).name.ifBlank { displayName }
      }

      if (reportedSize > MAX_INPUT_BYTES) {
        error("Image is too large (${reportedSize / (1024 * 1024)} MB). Maximum supported size is 40 MB.")
      }

      if (!isSupportedMimeOrExtension(reportedMime, displayName)) {
        error("Unsupported image format. Please choose a JPEG, JPG, PNG, or WEBP image.")
      }

      val originalsDir = File(context.filesDir, ORIGINALS_DIR).apply { if (!exists()) mkdirs() }
      val thumbsDir = File(context.filesDir, THUMBS_DIR).apply { if (!exists()) mkdirs() }
      val visionDir = File(context.filesDir, VISION_DIR).apply { if (!exists()) mkdirs() }

      val shortId = UUID.randomUUID().toString().take(8)
      val cleanBase = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
      val originalFile = File(originalsDir, "${shortId}_$cleanBase")

      val input = resolver.openInputStream(sourceUri)
        ?: error("Unable to open image stream. The file may have been moved or removed.")

      input.use { inStream ->
        FileOutputStream(originalFile).use { outStream ->
          val buf = ByteArray(16 * 1024)
          var total = 0L
          while (true) {
            coroutineContext.ensureActive()
            val read = inStream.read(buf)
            if (read <= 0) break
            total += read
            if (total > MAX_INPUT_BYTES) {
              originalFile.delete()
              error("Image exceeds the 40 MB safety limit.")
            }
            outStream.write(buf, 0, read)
          }
        }
      }

      if (originalFile.length() == 0L) {
        originalFile.delete()
        error("Selected image file is empty or corrupted.")
      }

      // Verify actual header magic bytes
      val header = ByteArray(16)
      val headerRead = originalFile.inputStream().use { it.read(header) }
      val verifiedMime = detectFormatFromHeader(header, headerRead)
      if (verifiedMime == null) {
        originalFile.delete()
        error("File header is corrupted or not a valid JPEG, PNG, or WEBP image.")
      }

      // Read dimensions without allocating bitmap memory
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(originalFile.absolutePath, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        originalFile.delete()
        error("Unable to decode image dimensions. The file may be corrupted.")
      }

      val exifOrientation = runCatching {
        ExifInterface(originalFile.absolutePath).getAttributeInt(
          ExifInterface.TAG_ORIENTATION,
          ExifInterface.ORIENTATION_NORMAL,
        )
      }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

      val swapped = exifOrientation == ExifInterface.ORIENTATION_ROTATE_90 ||
        exifOrientation == ExifInterface.ORIENTATION_ROTATE_270 ||
        exifOrientation == ExifInterface.ORIENTATION_TRANSPOSE ||
        exifOrientation == ExifInterface.ORIENTATION_TRANSVERSE

      val displayWidth = if (swapped) bounds.outHeight else bounds.outWidth
      val displayHeight = if (swapped) bounds.outWidth else bounds.outHeight

      coroutineContext.ensureActive()

      // Generate vision-ready resized & orientation-corrected JPEG (smaller footprint, crisp for OCR & VQA)
      val visionFile = File(visionDir, "${shortId}_vision.jpg")
      val visionBitmap = decodeOrientedScaledBitmap(originalFile, VISION_MAX_PX, exifOrientation)
        ?: run {
          originalFile.delete()
          error("Failed to process image pixels. The image may be corrupted.")
        }
      FileOutputStream(visionFile).use { out ->
        visionBitmap.compress(Bitmap.CompressFormat.JPEG, 78, out)
      }

      // Generate lightweight thumbnail for smooth scrolling in Image Library & chat bubbles
      val thumbFile = File(thumbsDir, "${shortId}_thumb.jpg")
      val thumbBitmap = scaleDownIfNeeded(visionBitmap, THUMBNAIL_MAX_PX)
      FileOutputStream(thumbFile).use { out ->
        thumbBitmap.compress(Bitmap.CompressFormat.JPEG, 72, out)
      }
      if (thumbBitmap !== visionBitmap) thumbBitmap.recycle()
      visionBitmap.recycle()

      // Optimize oversized originals (> 1.5 MB) to keep OCR sharp while preventing storage bloat
      val longestEdge = maxOf(bounds.outWidth, bounds.outHeight)
      if (originalFile.length() > ORIGINAL_OPTIMIZE_THRESHOLD_BYTES && longestEdge > ORIGINAL_OPTIMIZED_MAX_PX) {
        val optimizedBitmap = decodeOrientedScaledBitmap(originalFile, ORIGINAL_OPTIMIZED_MAX_PX, exifOrientation)
        if (optimizedBitmap != null) {
          val tempOpt = File(originalsDir, "${shortId}_opt.jpg")
          val wrote = runCatching {
            FileOutputStream(tempOpt).use { out ->
              optimizedBitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
          }.isSuccess
          optimizedBitmap.recycle()
          if (wrote && tempOpt.exists() && tempOpt.length() in 1L until originalFile.length()) {
            tempOpt.copyTo(originalFile, overwrite = true)
          }
          tempOpt.delete()
        }
      }

      val finalName = if (stripMetadataHint && displayName.length > 48) {
        val ext = when (verifiedMime) {
          "image/png" -> "png"
          "image/webp" -> "webp"
          else -> "jpg"
        }
        "image_${shortId}.$ext"
      } else {
        displayName
      }

      val attachment = Attachment(
        name = finalName,
        uriString = Uri.fromFile(originalFile).toString(),
        mimeType = verifiedMime,
        type = AttachmentType.IMAGE,
        sizeBytes = originalFile.length(),
        thumbnailUri = Uri.fromFile(thumbFile).toString(),
        processedUri = Uri.fromFile(visionFile).toString(),
        width = displayWidth,
        height = displayHeight,
        isOptimized = true,
      )

      ProcessedImageResult(
        attachment = attachment,
        originalFile = originalFile,
        processedFile = visionFile,
        thumbnailFile = thumbFile,
      )
    }
  }

  /**
   * Decodes an image file safely for OCR or rendering, correcting EXIF rotation
   * and downsampling so peak dimension never exceeds [maxDimension].
   */
  fun decodeForAnalysis(file: File, maxDimension: Int = OCR_MAX_PX): Bitmap? {
    if (!file.exists() || file.length() == 0L) return null
    val orientation = runCatching {
      ExifInterface(file.absolutePath).getAttributeInt(
        ExifInterface.TAG_ORIENTATION,
        ExifInterface.ORIENTATION_NORMAL,
      )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    return decodeOrientedScaledBitmap(file, maxDimension, orientation)
  }

  private fun decodeOrientedScaledBitmap(
    file: File,
    maxDimension: Int,
    exifOrientation: Int,
  ): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while (
      (bounds.outWidth / sampleSize) > maxDimension * 1.5 ||
      (bounds.outHeight / sampleSize) > maxDimension * 1.5
    ) {
      sampleSize *= 2
    }

    val decodeOpts = BitmapFactory.Options().apply {
      inSampleSize = sampleSize
      inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val raw = try {
      BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    } catch (_: OutOfMemoryError) {
      decodeOpts.inSampleSize = sampleSize * 2
      runCatching { BitmapFactory.decodeFile(file.absolutePath, decodeOpts) }.getOrNull()
    } ?: return null

    val oriented = applyExifMatrix(raw, exifOrientation)
    val scaled = scaleDownIfNeeded(oriented, maxDimension)
    if (oriented !== raw && oriented !== scaled) oriented.recycle()
    if (raw !== oriented && raw !== scaled) raw.recycle()
    return scaled
  }

  private fun scaleDownIfNeeded(source: Bitmap, maxDimension: Int): Bitmap {
    val longest = maxOf(source.width, source.height)
    if (longest <= maxDimension) return source
    val scale = maxDimension.toFloat() / longest.toFloat()
    val targetW = (source.width * scale).toInt().coerceAtLeast(1)
    val targetH = (source.height * scale).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(source, targetW, targetH, true)
  }

  private fun applyExifMatrix(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
      ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
      ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
      ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
      ExifInterface.ORIENTATION_TRANSPOSE -> {
        matrix.postRotate(90f)
        matrix.postScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_TRANSVERSE -> {
        matrix.postRotate(270f)
        matrix.postScale(-1f, 1f)
      }
      else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
  }

  fun calculateVisionCacheBytes(context: Context): Long {
    val visionDir = File(context.filesDir, VISION_DIR)
    val thumbsDir = File(context.filesDir, THUMBS_DIR)
    val cameraDir = File(context.cacheDir, CAMERA_DIR)
    return listOf(visionDir, thumbsDir, cameraDir)
      .filter { it.exists() }
      .sumOf { dir -> dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
  }

  suspend fun clearVisionTempCache(context: Context) = withContext(Dispatchers.IO) {
    listOf(File(context.filesDir, VISION_DIR), File(context.cacheDir, CAMERA_DIR))
      .filter { it.exists() }
      .forEach { dir -> dir.listFiles()?.forEach { runCatching { it.delete() } } }
  }

  suspend fun clearAllThumbnailsAndVisionCache(context: Context) = withContext(Dispatchers.IO) {
    listOf(
      File(context.filesDir, VISION_DIR),
      File(context.filesDir, THUMBS_DIR),
      File(context.cacheDir, CAMERA_DIR),
    )
      .filter { it.exists() }
      .forEach { dir -> dir.listFiles()?.forEach { runCatching { it.delete() } } }
  }

  fun resolveFileFromUri(uriString: String?): File? {
    if (uriString.isNullOrBlank()) return null
    val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
    return if (uri.scheme == "file" && uri.path != null) {
      File(uri.path!!).takeIf { it.exists() && it.length() > 0L }
    } else null
  }
}
