package com.example.data.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.domain.model.Attachment
import com.example.domain.model.AttachmentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

object AttachmentUtils {
  private const val ATTACHMENTS_DIR = "attachments"
  const val MAX_ATTACHMENT_BYTES: Long = 100L * 1024L * 1024L
  private const val MAX_SAFE_NAME_LENGTH = 80

  private fun getAttachmentsDir(context: Context): File {
    val dir = File(context.filesDir, ATTACHMENTS_DIR)
    if (!dir.exists()) dir.mkdirs()
    return dir
  }

  internal fun sanitizeDisplayName(rawName: String, fallback: String): String {
    val cleaned = rawName
      .substringAfterLast('/')
      .substringAfterLast('\\')
      .replace(Regex("[^a-zA-Z0-9._-]"), "_")
      .trimStart('.', '_')
      .take(MAX_SAFE_NAME_LENGTH)
      .trimEnd('.', '_')
    return cleaned.ifBlank { fallback }
  }

  /**
   * Copies a user-selected image or document from Photo Picker / SAF into app-private storage
   * so offline previews and future local inference can access it reliably without broad permissions.
   */
  suspend fun importAttachment(
    context: Context,
    sourceUri: Uri,
    type: AttachmentType,
    stripMetadataHint: Boolean = true,
  ): Result<Attachment> = withContext(Dispatchers.IO) {
    var copiedFile: File? = null
    runCatching {
      val resolver = context.contentResolver
      val rawMime = resolver.getType(sourceUri) ?: when (type) {
        AttachmentType.IMAGE -> "image/jpeg"
        AttachmentType.DOCUMENT -> "application/octet-stream"
      }

      val fallbackName = if (type == AttachmentType.IMAGE) "image_${System.currentTimeMillis()}.jpg"
      else "document_${System.currentTimeMillis()}"
      var displayName = fallbackName
      var reportedSize = 0L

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

      if (reportedSize > MAX_ATTACHMENT_BYTES) {
        error("Selected file exceeds the 100 MB on-device safety limit.")
      }

      val baseDir = getAttachmentsDir(context)
      val safeSuffix = sanitizeDisplayName(displayName, fallbackName)
      val safeFileName = "${UUID.randomUUID().toString().take(8)}_$safeSuffix"
      val targetFile = File(baseDir, safeFileName)
      if (!targetFile.canonicalPath.startsWith(baseDir.canonicalPath + File.separator)) {
        error("Invalid attachment path.")
      }
      copiedFile = targetFile

      val input = resolver.openInputStream(sourceUri)
        ?: error("Unable to open selected file stream.")

      var totalWritten = 0L
      input.use { inStream ->
        FileOutputStream(targetFile).use { outStream ->
          val buffer = ByteArray(16_384)
          while (true) {
            val read = inStream.read(buffer)
            if (read <= 0) break
            totalWritten += read
            if (totalWritten > MAX_ATTACHMENT_BYTES) {
              error("Selected file exceeds the 100 MB on-device safety limit.")
            }
            outStream.write(buffer, 0, read)
          }
        }
      }

      val finalName = if (stripMetadataHint && type == AttachmentType.IMAGE && displayName.length > 48) {
        "image_${safeFileName.take(6)}.${displayName.substringAfterLast('.', "jpg")}"
      } else {
        displayName
      }

      Attachment(
        name = finalName,
        uriString = Uri.fromFile(targetFile).toString(),
        mimeType = rawMime,
        type = type,
        sizeBytes = if (targetFile.length() > 0L) targetFile.length() else reportedSize,
      )
    }.onFailure {
      runCatching { copiedFile?.delete() }
    }
  }

  fun calculateCacheSizeBytes(context: Context): Long {
    val dir = File(context.filesDir, ATTACHMENTS_DIR)
    if (!dir.exists()) return 0L
    return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
  }

  suspend fun clearAttachmentFiles(context: Context): Boolean = withContext(Dispatchers.IO) {
    val dir = File(context.filesDir, ATTACHMENTS_DIR)
    if (!dir.exists()) return@withContext true
    dir.listFiles()?.forEach { file ->
      runCatching { file.delete() }
    }
    true
  }
}
