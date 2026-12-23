package com.example.data.email

import java.util.UUID

enum class EmailToolMode(val label: String, val subtitle: String) {
  WRITE("Write Email", "Compose from scratch"),
  REPLY("Reply", "Smart contextual reply"),
  IMPROVE("Improve", "Rewrite & refine clarity"),
  SUMMARIZE("Summarize", "Actions, dates & questions"),
  TRANSLATE("Translate", "Preserve meaning across languages"),
  GRAMMAR("Grammar", "Fix grammar & spelling"),
  PROFESSIONAL("Professional", "Executive email generator"),
}

enum class EmailTone(val label: String) {
  PROFESSIONAL("Professional"),
  FORMAL("Formal"),
  FRIENDLY("Friendly"),
  POLITE("Polite"),
  CASUAL("Casual"),
  ACADEMIC("Academic"),
}

enum class EmailReplyType(val label: String, val instruction: String) {
  POSITIVE("Positive", "Write a clear, affirming positive response."),
  NEGATIVE("Negative", "Decline politely and professionally while keeping goodwill."),
  REQUEST_INFO("Request Info", "Ask clear, concise follow-up questions for the missing details."),
  FOLLOW_UP("Follow-up", "Write a courteous follow-up checking on status or next steps."),
  MEETING_CONFIRM("Meeting Confirm", "Confirm the meeting time/agenda clearly and express readiness."),
  APPLICATION("Application", "Respond professionally to an application submission or status update."),
  JOB_INQUIRY("Job Inquiry", "Respond thoughtfully to a job opportunity or recruiting inquiry."),
  COMPLAINT("Complaint", "Acknowledge the concern empathetically and outline constructive next steps."),
  THANK_YOU("Thank-you", "Express genuine, concise appreciation referencing the email context."),
}

enum class EmailImprovementType(val label: String, val instruction: String) {
  GRAMMAR("Grammar fix", "Fix all grammar mistakes while preserving the exact original meaning."),
  SPELLING("Spelling fix", "Fix spelling, punctuation, and typos while keeping the author's voice."),
  CLARITY("Improve clarity", "Improve sentence flow and clarity so the email is easy to scan."),
  PROFESSIONAL_REWRITE("Professional rewrite", "Rewrite in crisp, polished professional business language."),
  SHORTEN("Shorten", "Make the email significantly more concise without losing key facts or requests."),
  EXPAND("Expand", "Expand politely with helpful structure and supporting transitions."),
  CHANGE_TONE("Change tone", "Rewrite the email in the selected target tone while preserving all facts."),
}

enum class EmailDraftStatus(val label: String) {
  DRAFT("Local draft"),
  OFFLINE_QUEUED("Saved offline"),
  GMAIL_DRAFT("Gmail draft"),
  SENT("Sent"),
  FAILED("Send failed"),
}

data class EmailAttachmentRef(
  val id: String = UUID.randomUUID().toString(),
  val name: String,
  val uriString: String,
  val mimeType: String,
  val sizeBytes: Long,
)

data class EmailDraft(
  val id: String = UUID.randomUUID().toString(),
  val title: String,
  val toAddresses: String = "",
  val ccAddresses: String = "",
  val bccAddresses: String = "",
  val subject: String = "",
  val body: String = "",
  val tone: EmailTone = EmailTone.PROFESSIONAL,
  val language: String = "English",
  val mode: EmailToolMode = EmailToolMode.WRITE,
  val replyType: EmailReplyType? = null,
  val sourceThreadId: String? = null,
  val sourceMessageId: String? = null,
  val sourceSnippet: String = "",
  val attachments: List<EmailAttachmentRef> = emptyList(),
  val status: EmailDraftStatus = EmailDraftStatus.DRAFT,
  val gmailDraftId: String? = null,
  val gmailMessageId: String? = null,
  val errorMessage: String = "",
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis(),
  val sentAt: Long? = null,
)

enum class EmailActivityType(val label: String) {
  DRAFT_SAVED("Saved draft"),
  EMAIL_GENERATED("Generated email"),
  REPLY_GENERATED("Generated reply"),
  IMPROVED("Improved email"),
  SUMMARIZED("Summarized email"),
  TRANSLATED("Translated email"),
  GRAMMAR_CHECK("Grammar check"),
  GMAIL_DRAFT_CREATED("Gmail draft"),
  SENT("Sent via Gmail"),
  OFFLINE_SAVED("Saved offline"),
  SEND_FAILED("Send failed"),
  GMAIL_CONNECTED("Gmail connected"),
  GMAIL_DISCONNECTED("Gmail disconnected"),
}

data class EmailActivityItem(
  val id: String = UUID.randomUUID().toString(),
  val actionType: EmailActivityType,
  val subject: String,
  val recipientSummary: String = "",
  val status: String = "",
  val detailNote: String = "",
  val linkedDraftId: String? = null,
  val timestamp: Long = System.currentTimeMillis(),
)

data class GmailAccountState(
  val isConnected: Boolean = false,
  val emailAddress: String = "",
  val isAuthorizing: Boolean = false,
  val tokenExpired: Boolean = false,
  val statusMessage: String = "Not connected — offline drafting is always available.",
  val grantedScopes: List<String> = emptyList(),
)

data class GmailMessageSummary(
  val id: String,
  val threadId: String,
  val from: String,
  val subject: String,
  val snippet: String,
  val dateHeader: String,
  val isUnread: Boolean,
  val hasAttachments: Boolean,
)

data class GmailMessageDetail(
  val id: String,
  val threadId: String,
  val messageIdHeader: String,
  val referencesHeader: String,
  val from: String,
  val to: String,
  val cc: String,
  val subject: String,
  val dateHeader: String,
  val plainBody: String,
  val attachmentNames: List<String>,
)

data class GmailThreadDetail(
  val threadId: String,
  val subject: String,
  val messages: List<GmailMessageDetail>,
)
