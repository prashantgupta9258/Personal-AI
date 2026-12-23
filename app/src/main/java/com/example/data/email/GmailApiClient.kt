package com.example.data.email

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

sealed class GmailApiException(message: String) : IOException(message) {
  class Unauthorized(message: String = "Gmail session expired. Please reconnect your Google account.") :
    GmailApiException(message)

  class Forbidden(message: String = "Gmail permission denied. Check granted OAuth scopes and test-user access.") :
    GmailApiException(message)

  class RateLimited(message: String = "Gmail API rate limit reached. Please wait a moment and try again.") :
    GmailApiException(message)

  class NetworkError(message: String) : GmailApiException(message)
}

data class GmailSendReceipt(
  val messageId: String,
  val threadId: String?,
)

data class GmailDraftReceipt(
  val draftId: String,
  val messageId: String?,
)

class GmailApiClient {
  private val client = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .writeTimeout(45, TimeUnit.SECONDS)
    .build()

  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

  suspend fun fetchProfile(accessToken: String): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val json = executeGet("$BASE_URL/profile", accessToken)
      json.optString("emailAddress").takeIf { it.isNotBlank() }
        ?: throw GmailApiException.NetworkError("Gmail profile response did not contain an email address.")
    }
  }

  suspend fun listMessages(
    accessToken: String,
    query: String = "",
    maxResults: Int = 20,
  ): Result<List<GmailMessageSummary>> = withContext(Dispatchers.IO) {
    runCatching {
      val safeMax = maxResults.coerceIn(1, 30)
      val url = buildString {
        append("$BASE_URL/messages?maxResults=$safeMax")
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
          append("&q=").append(URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name()))
        }
      }
      val listJson = executeGet(url, accessToken)
      val items = listJson.optJSONArray("messages") ?: return@runCatching emptyList()
      val summaries = mutableListOf<GmailMessageSummary>()
      for (i in 0 until items.length()) {
        val item = items.optJSONObject(i) ?: continue
        val msgId = item.optString("id")
        if (msgId.isBlank()) continue
        val metaUrl = "$BASE_URL/messages/$msgId?format=metadata" +
          "&metadataHeaders=From&metadataHeaders=Subject&metadataHeaders=Date"
        val meta = runCatching { executeGet(metaUrl, accessToken) }.getOrNull() ?: continue
        summaries.add(parseSummary(meta))
      }
      summaries
    }
  }

  suspend fun getMessageDetail(
    accessToken: String,
    messageId: String,
  ): Result<GmailMessageDetail> = withContext(Dispatchers.IO) {
    runCatching {
      val safeId = URLEncoder.encode(messageId, StandardCharsets.UTF_8.name())
      val json = executeGet("$BASE_URL/messages/$safeId?format=full", accessToken)
      parseMessageDetail(json)
    }
  }

  suspend fun getThreadDetail(
    accessToken: String,
    threadId: String,
  ): Result<GmailThreadDetail> = withContext(Dispatchers.IO) {
    runCatching {
      val safeId = URLEncoder.encode(threadId, StandardCharsets.UTF_8.name())
      val json = executeGet("$BASE_URL/threads/$safeId?format=full", accessToken)
      val messagesArr = json.optJSONArray("messages") ?: JSONArray()
      val messages = mutableListOf<GmailMessageDetail>()
      for (i in 0 until messagesArr.length()) {
        val msgJson = messagesArr.optJSONObject(i) ?: continue
        messages.add(parseMessageDetail(msgJson))
      }
      val threadSubject = messages.firstOrNull()?.subject?.ifBlank { "(No subject)" } ?: "(No subject)"
      GmailThreadDetail(
        threadId = json.optString("id", threadId),
        subject = threadSubject,
        messages = messages,
      )
    }
  }

  suspend fun createDraft(
    accessToken: String,
    rawMimeBase64Url: String,
    threadId: String? = null,
  ): Result<GmailDraftReceipt> = withContext(Dispatchers.IO) {
    runCatching {
      val messageObj = JSONObject().apply {
        put("raw", rawMimeBase64Url)
        if (!threadId.isNullOrBlank()) put("threadId", threadId)
      }
      val payload = JSONObject().apply { put("message", messageObj) }
      val responseJson = executePost("$BASE_URL/drafts", accessToken, payload.toString())
      val draftId = responseJson.optString("id").takeIf { it.isNotBlank() }
        ?: throw GmailApiException.NetworkError("Gmail did not confirm a draft ID.")
      val msgId = responseJson.optJSONObject("message")?.optString("id")?.takeIf { it.isNotBlank() }
      GmailDraftReceipt(draftId = draftId, messageId = msgId)
    }
  }

  suspend fun sendEmail(
    accessToken: String,
    rawMimeBase64Url: String,
    threadId: String? = null,
  ): Result<GmailSendReceipt> = withContext(Dispatchers.IO) {
    runCatching {
      val payload = JSONObject().apply {
        put("raw", rawMimeBase64Url)
        if (!threadId.isNullOrBlank()) put("threadId", threadId)
      }
      val responseJson = executePost("$BASE_URL/messages/send", accessToken, payload.toString())
      val messageId = responseJson.optString("id").takeIf { it.isNotBlank() }
        ?: throw GmailApiException.NetworkError("Gmail did not return a sent message ID.")
      val returnedThreadId = responseJson.optString("threadId").takeIf { it.isNotBlank() }
      GmailSendReceipt(messageId = messageId, threadId = returnedThreadId)
    }
  }

  private fun executeGet(url: String, accessToken: String): JSONObject {
    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $accessToken")
      .header("Accept", "application/json")
      .get()
      .build()
    return executeJson(request)
  }

  private fun executePost(url: String, accessToken: String, bodyJson: String): JSONObject {
    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $accessToken")
      .header("Accept", "application/json")
      .post(bodyJson.toRequestBody(jsonMediaType))
      .build()
    return executeJson(request)
  }

  private fun executeJson(request: Request): JSONObject {
    client.newCall(request).execute().use { response ->
      val bodyText = response.body?.string().orEmpty()
      if (!response.isSuccessful) {
        throw mapHttpError(response.code, bodyText)
      }
      return if (bodyText.isBlank()) JSONObject() else JSONObject(bodyText)
    }
  }

  private fun parseSummary(json: JSONObject): GmailMessageSummary {
    val payload = json.optJSONObject("payload")
    val headers = extractHeaders(payload?.optJSONArray("headers"))
    val labels = mutableSetOf<String>()
    val labelArr = json.optJSONArray("labelIds")
    if (labelArr != null) {
      for (i in 0 until labelArr.length()) {
        labels.add(labelArr.optString(i))
      }
    }
    return GmailMessageSummary(
      id = json.optString("id"),
      threadId = json.optString("threadId"),
      from = headers["from"].orEmpty().ifBlank { "Unknown sender" },
      subject = headers["subject"].orEmpty().ifBlank { "(No subject)" },
      snippet = decodeBasicEntities(json.optString("snippet")),
      dateHeader = headers["date"].orEmpty(),
      isUnread = "UNREAD" in labels,
      hasAttachments = hasAttachments(payload),
    )
  }

  private fun parseMessageDetail(json: JSONObject): GmailMessageDetail {
    val payload = json.optJSONObject("payload")
    val headers = extractHeaders(payload?.optJSONArray("headers"))
    val plainParts = mutableListOf<String>()
    val htmlParts = mutableListOf<String>()
    val attachmentNames = mutableListOf<String>()
    if (payload != null) {
      collectBodyParts(payload, plainParts, htmlParts, attachmentNames)
    }
    val plainBody = when {
      plainParts.isNotEmpty() -> plainParts.joinToString("\n\n").trim()
      htmlParts.isNotEmpty() -> stripHtmlToPlainText(htmlParts.joinToString("\n\n"))
      else -> decodeBasicEntities(json.optString("snippet"))
    }
    return GmailMessageDetail(
      id = json.optString("id"),
      threadId = json.optString("threadId"),
      messageIdHeader = headers["message-id"].orEmpty(),
      referencesHeader = headers["references"].orEmpty(),
      from = headers["from"].orEmpty(),
      to = headers["to"].orEmpty(),
      cc = headers["cc"].orEmpty(),
      subject = headers["subject"].orEmpty().ifBlank { "(No subject)" },
      dateHeader = headers["date"].orEmpty(),
      plainBody = plainBody,
      attachmentNames = attachmentNames,
    )
  }

  private fun extractHeaders(headersArr: JSONArray?): Map<String, String> {
    if (headersArr == null) return emptyMap()
    val map = mutableMapOf<String, String>()
    for (i in 0 until headersArr.length()) {
      val obj = headersArr.optJSONObject(i) ?: continue
      val name = obj.optString("name").lowercase()
      val value = obj.optString("value")
      if (name.isNotBlank()) map[name] = value
    }
    return map
  }

  private fun hasAttachments(payload: JSONObject?): Boolean {
    if (payload == null) return false
    val filename = payload.optString("filename")
    if (filename.isNotBlank()) return true
    val parts = payload.optJSONArray("parts") ?: return false
    for (i in 0 until parts.length()) {
      if (hasAttachments(parts.optJSONObject(i))) return true
    }
    return false
  }

  private fun collectBodyParts(
    part: JSONObject,
    plainParts: MutableList<String>,
    htmlParts: MutableList<String>,
    attachmentNames: MutableList<String>,
  ) {
    val filename = part.optString("filename")
    if (filename.isNotBlank()) {
      attachmentNames.add(filename)
    }
    val mimeType = part.optString("mimeType").lowercase()
    val bodyData = part.optJSONObject("body")?.optString("data").orEmpty()
    if (bodyData.isNotBlank() && filename.isBlank()) {
      val decoded = decodeBase64UrlToUtf8(bodyData)
      when {
        mimeType == "text/plain" -> plainParts.add(decoded)
        mimeType == "text/html" -> htmlParts.add(decoded)
      }
    }
    val subParts = part.optJSONArray("parts") ?: return
    for (i in 0 until subParts.length()) {
      val sub = subParts.optJSONObject(i) ?: continue
      collectBodyParts(sub, plainParts, htmlParts, attachmentNames)
    }
  }

  companion object {
    private const val BASE_URL = "https://gmail.googleapis.com/gmail/v1/users/me"

    fun mapHttpError(code: Int, rawBody: String): GmailApiException {
      val serverMessage = runCatching {
        JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
      }.getOrDefault("")
      return when (code) {
        401 -> GmailApiException.Unauthorized(
          serverMessage.ifBlank { "Gmail session expired. Please reconnect your Google account." }
        )
        403 -> GmailApiException.Forbidden(
          serverMessage.ifBlank { "Gmail access denied. Confirm OAuth scopes and account permissions." }
        )
        429 -> GmailApiException.RateLimited(
          serverMessage.ifBlank { "Gmail API quota temporarily exceeded. Try again shortly." }
        )
        else -> GmailApiException.NetworkError(
          serverMessage.ifBlank { "Gmail request failed (HTTP $code)." }
        )
      }
    }

    fun decodeBase64UrlToUtf8(encoded: String): String {
      if (encoded.isBlank()) return ""
      val normalized = encoded.trim()
      val bytes = runCatching {
        Base64.decode(normalized, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
      }.getOrNull() ?: return ""
      return String(bytes, StandardCharsets.UTF_8)
    }

    fun stripHtmlToPlainText(html: String): String {
      if (html.isBlank()) return ""
      val withoutBlocks = html
        .replace(Regex("(?is)<style[^>]*>.*?</style>"), " ")
        .replace(Regex("(?is)<script[^>]*>.*?</script>"), " ")
        .replace(Regex("(?is)<head[^>]*>.*?</head>"), " ")
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</(p|div|li|tr|h[1-6])>"), "\n")
        .replace(Regex("(?s)<[^>]+>"), "")
      val decoded = decodeBasicEntities(withoutBlocks)
      return decoded
        .lines()
        .map { it.trimEnd() }
        .joinToString("\n")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
    }

    fun decodeBasicEntities(text: String): String =
      text
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
  }
}
