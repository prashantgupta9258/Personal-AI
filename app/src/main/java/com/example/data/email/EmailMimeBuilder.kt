package com.example.data.email

import android.util.Base64
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Pure RFC-2822 / RFC-2045 MIME builder producing URL-safe Base64 `raw` payloads
 * compatible with the official Gmail REST API (`users.drafts.create`, `users.messages.send`).
 */
object EmailMimeBuilder {

  fun buildRawMessage(
    toAddresses: String,
    ccAddresses: String = "",
    bccAddresses: String = "",
    subject: String,
    body: String,
    attachments: List<Pair<EmailAttachmentRef, ByteArray>> = emptyList(),
    inReplyTo: String? = null,
    references: String? = null,
  ): String {
    val crlf = "\r\n"
    val cleanTo = EmailAttachmentValidator.parseEmailList(toAddresses).joinToString(", ")
    val cleanCc = EmailAttachmentValidator.parseEmailList(ccAddresses).joinToString(", ")
    val cleanBcc = EmailAttachmentValidator.parseEmailList(bccAddresses).joinToString(", ")
    val cleanSubject = encodeHeaderUtf8(EmailAttachmentValidator.sanitizeMimeHeader(subject))

    val sb = StringBuilder()
    if (cleanTo.isNotEmpty()) sb.append("To: ").append(cleanTo).append(crlf)
    if (cleanCc.isNotEmpty()) sb.append("Cc: ").append(cleanCc).append(crlf)
    if (cleanBcc.isNotEmpty()) sb.append("Bcc: ").append(cleanBcc).append(crlf)
    sb.append("Subject: ").append(cleanSubject).append(crlf)
    sb.append("MIME-Version: 1.0").append(crlf)

    val cleanReplyTo = inReplyTo?.let { EmailAttachmentValidator.sanitizeMimeHeader(it) }.orEmpty()
    if (cleanReplyTo.isNotEmpty()) {
      sb.append("In-Reply-To: ").append(cleanReplyTo).append(crlf)
      val cleanRefs = references?.let { EmailAttachmentValidator.sanitizeMimeHeader(it) }.orEmpty()
      val mergedRefs = listOf(cleanRefs, cleanReplyTo).filter { it.isNotBlank() }.joinToString(" ")
      sb.append("References: ").append(mergedRefs).append(crlf)
    }

    if (attachments.isEmpty()) {
      sb.append("Content-Type: text/plain; charset=UTF-8").append(crlf)
      sb.append("Content-Transfer-Encoding: base64").append(crlf)
      sb.append(crlf)
      sb.append(encodeStandardBase64Wrapped(body.toByteArray(StandardCharsets.UTF_8)))
    } else {
      val boundary = "personal_ai_${UUID.randomUUID().toString().replace("-", "")}"
      sb.append("Content-Type: multipart/mixed; boundary=\"$boundary\"").append(crlf)
      sb.append(crlf)

      sb.append("--").append(boundary).append(crlf)
      sb.append("Content-Type: text/plain; charset=UTF-8").append(crlf)
      sb.append("Content-Transfer-Encoding: base64").append(crlf)
      sb.append(crlf)
      sb.append(encodeStandardBase64Wrapped(body.toByteArray(StandardCharsets.UTF_8)))
      sb.append(crlf)

      attachments.forEach { (ref, bytes) ->
        val safeName = EmailAttachmentValidator.sanitizeMimeHeader(ref.name)
          .replace("\"", "'")
          .replace("\\", "_")
        val safeMime = EmailAttachmentValidator.sanitizeMimeHeader(ref.mimeType)
          .ifBlank { "application/octet-stream" }
        sb.append("--").append(boundary).append(crlf)
        sb.append("Content-Type: ").append(safeMime).append("; name=\"").append(safeName).append("\"").append(crlf)
        sb.append("Content-Disposition: attachment; filename=\"").append(safeName).append("\"").append(crlf)
        sb.append("Content-Transfer-Encoding: base64").append(crlf)
        sb.append(crlf)
        sb.append(encodeStandardBase64Wrapped(bytes))
        sb.append(crlf)
      }

      sb.append("--").append(boundary).append("--").append(crlf)
    }

    return sb.toString()
  }

  fun encodeGmailRawBase64Url(mimeMessage: String): String {
    val bytes = mimeMessage.toByteArray(StandardCharsets.UTF_8)
    return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
  }

  fun loadAttachmentBytes(attachments: List<EmailAttachmentRef>): Result<List<Pair<EmailAttachmentRef, ByteArray>>> =
    runCatching {
      var total = 0L
      attachments.map { ref ->
        val uri = android.net.Uri.parse(ref.uriString)
        val file = if (uri.scheme == "file" && uri.path != null) File(uri.path!!) else null
        if (file == null || !file.exists()) {
          error("Attachment file \"${ref.name}\" could not be found on local storage.")
        }
        val size = file.length()
        EmailAttachmentValidator.validateAttachment(ref.name, ref.mimeType, size, total).getOrThrow()
        total += size
        ref to file.readBytes()
      }
    }

  private fun encodeHeaderUtf8(value: String): String {
    val isAscii = value.all { it.code in 32..126 }
    if (isAscii) return value
    val b64 = Base64.encodeToString(value.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
    return "=?UTF-8?B?$b64?="
  }

  private fun encodeStandardBase64Wrapped(bytes: ByteArray): String =
    Base64.encodeToString(bytes, Base64.DEFAULT).replace("\n", "\r\n")
}
