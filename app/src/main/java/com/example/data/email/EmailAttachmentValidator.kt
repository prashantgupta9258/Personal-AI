package com.example.data.email

import java.util.Locale

/**
 * Validates email addresses, attachment MIME types, and Gmail's ~25 MB MIME size ceiling.
 */
object EmailAttachmentValidator {
  /** Safe raw attachment budget so Base64 MIME overhead stays under Gmail's 25 MB limit. */
  const val MAX_SINGLE_ATTACHMENT_BYTES: Long = 18L * 1024L * 1024L
  const val MAX_TOTAL_ATTACHMENTS_BYTES: Long = 18L * 1024L * 1024L

  val SUPPORTED_PICKER_MIMES: Array<String> = arrayOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "text/plain",
    "image/jpeg",
    "image/jpg",
    "image/png",
    "image/webp",
  )

  private val ALLOWED_MIMES = setOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "text/plain",
    "image/jpeg",
    "image/jpg",
    "image/png",
    "image/webp",
  )

  private val ALLOWED_EXTENSIONS = setOf("pdf", "docx", "txt", "jpg", "jpeg", "png", "webp")

  private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$")

  fun isSupportedAttachment(mimeType: String?, fileName: String?): Boolean {
    val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
    val ext = fileName?.substringAfterLast('.', "")?.trim()?.lowercase(Locale.ROOT).orEmpty()
    return cleanMime in ALLOWED_MIMES || ext in ALLOWED_EXTENSIONS
  }

  fun validateAttachment(
    fileName: String,
    mimeType: String,
    sizeBytes: Long,
    existingTotalBytes: Long,
  ): Result<Unit> {
    if (!isSupportedAttachment(mimeType, fileName)) {
      return Result.failure(
        IllegalArgumentException("Unsupported email attachment type for \"$fileName\". Use PDF, DOCX, TXT, JPEG, PNG, or WEBP.")
      )
    }
    if (sizeBytes <= 0L) {
      return Result.failure(IllegalArgumentException("\"$fileName\" is empty and cannot be attached."))
    }
    if (sizeBytes > MAX_SINGLE_ATTACHMENT_BYTES) {
      return Result.failure(
        IllegalArgumentException("\"$fileName\" exceeds the 18 MB Gmail raw attachment limit.")
      )
    }
    if (existingTotalBytes + sizeBytes > MAX_TOTAL_ATTACHMENTS_BYTES) {
      return Result.failure(
        IllegalArgumentException("Total email attachments exceed the 18 MB limit (25 MB after MIME encoding).")
      )
    }
    return Result.success(Unit)
  }

  fun parseEmailList(raw: String): List<String> =
    raw.split(',', ';')
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .map { entry ->
        if (entry.contains('<') && entry.contains('>')) {
          entry.substringAfter('<').substringBefore('>').trim()
        } else {
          entry
        }
      }

  fun validateRecipientFields(
    toRaw: String,
    ccRaw: String = "",
    bccRaw: String = "",
  ): Result<Unit> {
    val toList = parseEmailList(toRaw)
    if (toList.isEmpty()) {
      return Result.failure(IllegalArgumentException("Please enter at least one recipient email address."))
    }
    val all = toList + parseEmailList(ccRaw) + parseEmailList(bccRaw)
    val invalid = all.firstOrNull { !EMAIL_REGEX.matches(it) }
    if (invalid != null) {
      return Result.failure(IllegalArgumentException("Invalid email address: \"$invalid\""))
    }
    return Result.success(Unit)
  }

  fun sanitizeMimeHeader(value: String): String =
    value.replace(Regex("[\\r\\n]+"), " ").trim()
}
