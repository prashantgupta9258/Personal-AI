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

  private fun getAttachmentsDir(context: Context): File {
    val dir = File(context.filesDir, ATTACHMENTS_DIR)
    if (!dir.exists()) dir.mkdirs()
    return dir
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
    runCatching {
      val resolver = context.contentResolver
      val rawMime = resolver.getType(sourceUri) ?: when (type) {
        AttachmentType.IMAGE -> "image/jpeg"
        AttachmentType.DOCUMENT -> "application/octet-stream"
      }

      var displayName = if (type == AttachmentType.IMAGE) "image_${System.currentTimeMillis()}.jpg"
      else "document_${System.currentTimeMillis()}"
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

      val safeFileName = "${UUID.randomUUID().toString().take(8)}_${displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
      val targetFile = File(getAttachmentsDir(context), safeFileName)

      val input = resolver.openInputStream(sourceUri)
        ?: error("Unable to open selected file stream.")

      input.use { inStream ->
        FileOutputStream(targetFile).use { outStream ->
          inStream.copyTo(outStream)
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
