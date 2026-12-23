package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.email.EmailDraft
import com.example.data.email.GmailAuthManager
import com.example.data.email.GmailThreadDetail
import com.example.data.util.FormatUtils

@Composable
fun ReviewAndSendEmailDialog(
  initialDraft: EmailDraft,
  senderEmail: String,
  isOnline: Boolean,
  isGmailConnected: Boolean,
  isSending: Boolean,
  onSaveDraft: (EmailDraft) -> Unit,
  onConfirmSend: (EmailDraft) -> Unit,
  onDismiss: () -> Unit,
) {
  var toText by remember(initialDraft.id) { mutableStateOf(initialDraft.toAddresses) }
  var ccText by remember(initialDraft.id) { mutableStateOf(initialDraft.ccAddresses) }
  var bccText by remember(initialDraft.id) { mutableStateOf(initialDraft.bccAddresses) }
  var subjectText by remember(initialDraft.id) { mutableStateOf(initialDraft.subject) }
  var bodyText by remember(initialDraft.id) { mutableStateOf(initialDraft.body) }
  var showCcBcc by remember(initialDraft.id) {
    mutableStateOf(initialDraft.ccAddresses.isNotBlank() || initialDraft.bccAddresses.isNotBlank())
  }

  val canTransmitNow = isOnline && isGmailConnected
  val currentEdited = initialDraft.copy(
    toAddresses = toText.trim(),
    ccAddresses = ccText.trim(),
    bccAddresses = bccText.trim(),
    subject = subjectText.trim(),
    body = bodyText,
  )

  AlertDialog(
    onDismissRequest = { if (!isSending) onDismiss() },
    title = {
      Text(
        text = if (canTransmitNow) "Review & Send Email" else "Review Offline Email",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (!canTransmitNow) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = if (!isOnline) Icons.Outlined.CloudOff else Icons.Outlined.WarningAmber,
                contentDescription = "Offline or disconnected notice",
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = if (!isOnline) {
                  "You are offline. Saving will keep this email locally without sending."
                } else {
                  "Gmail is not connected. Connect Gmail to send, or save as a local draft."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
          }
        } else {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Sending from: ${senderEmail.ifBlank { "Connected Gmail account" }}",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
          }
        }

        OutlinedTextField(
          value = toText,
          onValueChange = { toText = it },
          label = { Text("To") },
          placeholder = { Text("recipient@example.com") },
          singleLine = true,
          enabled = !isSending,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("review_email_to_input"),
        )

        if (!showCcBcc) {
          TextButton(
            onClick = { showCcBcc = true },
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("review_email_show_cc_button"),
          ) {
            Text("Add CC / BCC")
          }
        } else {
          OutlinedTextField(
            value = ccText,
            onValueChange = { ccText = it },
            label = { Text("CC") },
            singleLine = true,
            enabled = !isSending,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("review_email_cc_input"),
          )
          OutlinedTextField(
            value = bccText,
            onValueChange = { bccText = it },
            label = { Text("BCC") },
            singleLine = true,
            enabled = !isSending,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("review_email_bcc_input"),
          )
        }

        OutlinedTextField(
          value = subjectText,
          onValueChange = { subjectText = it },
          label = { Text("Subject") },
          singleLine = true,
          enabled = !isSending,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("review_email_subject_input"),
        )

        OutlinedTextField(
          value = bodyText,
          onValueChange = { bodyText = it },
          label = { Text("Message body") },
          minLines = 5,
          maxLines = 12,
          enabled = !isSending,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("review_email_body_input"),
        )

        if (initialDraft.attachments.isNotEmpty()) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.AttachFile,
                  contentDescription = "Attachments",
                  modifier = Modifier.size(16.dp),
                  tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                  text = "${initialDraft.attachments.size} attachment${if (initialDraft.attachments.size == 1) "" else "s"} (${FormatUtils.formatBytes(initialDraft.attachments.sumOf { it.sizeBytes })})",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
              initialDraft.attachments.forEach { att ->
                Text(
                  text = "• ${att.name} (${FormatUtils.formatBytes(att.sizeBytes)})",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }

        if (canTransmitNow) {
          Text(
            text = "Emails are only sent after you explicitly tap Confirm & Send below.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirmSend(currentEdited) },
        enabled = !isSending,
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("review_email_confirm_send_button"),
      ) {
        Icon(
          imageVector = if (canTransmitNow) Icons.AutoMirrored.Outlined.Send else Icons.Outlined.Save,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          when {
            isSending -> "Sending…"
            canTransmitNow -> "Confirm & Send"
            else -> "Save Offline"
          }
        )
      }
    },
    dismissButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(
          onClick = { onSaveDraft(currentEdited) },
          enabled = !isSending,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("review_email_save_draft_button"),
        ) {
          Text("Save Draft")
        }
        TextButton(
          onClick = onDismiss,
          enabled = !isSending,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("review_email_cancel_button"),
        ) {
          Text("Cancel")
        }
      }
    },
  )
}

@Composable
fun GmailThreadReaderDialog(
  thread: GmailThreadDetail,
  onSummarize: () -> Unit,
  onSmartReply: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = thread.subject,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${thread.messages.size} message${if (thread.messages.size == 1) "" else "s"} · plain-text view (HTML scripts blocked)",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        thread.messages.forEachIndexed { idx, msg ->
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = msg.from.ifBlank { "Unknown sender" },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
              )
              if (msg.dateHeader.isNotBlank()) {
                Text(
                  text = msg.dateHeader,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (msg.to.isNotBlank()) {
                Text(
                  text = "To: ${msg.to}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
              Text(
                text = msg.plainBody.ifBlank { "(No text content)" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              if (msg.attachmentNames.isNotEmpty()) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  modifier = Modifier.padding(top = 4.dp),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.AttachFile,
                    contentDescription = "Attachments",
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = msg.attachmentNames.joinToString(", "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
          if (idx < thread.messages.lastIndex) {
            Spacer(modifier = Modifier.height(2.dp))
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onSmartReply,
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("gmail_thread_reply_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Outlined.Reply,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text("Smart Reply")
      }
    },
    dismissButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(
          onClick = onSummarize,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("gmail_thread_summarize_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.AutoAwesome,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text("Summarize")
        }
        TextButton(
          onClick = onDismiss,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("gmail_thread_close_button"),
        ) {
          Text("Close")
        }
      }
    },
  )
}

@Composable
fun RenameDraftDialog(
  currentTitle: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var titleText by remember(currentTitle) { mutableStateOf(currentTitle) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Rename draft") },
    text = {
      OutlinedTextField(
        value = titleText,
        onValueChange = { titleText = it },
        label = { Text("Draft title") },
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("rename_draft_input"),
      )
    },
    confirmButton = {
      Button(
        onClick = { if (titleText.isNotBlank()) onConfirm(titleText.trim()) },
        enabled = titleText.isNotBlank(),
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("rename_draft_confirm_button"),
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("rename_draft_cancel_button"),
      ) {
        Text("Cancel")
      }
    },
  )
}

@Composable
fun GmailRevocationInfoDialog(
  emailAddress: String,
  isConnected: Boolean,
  onDisconnect: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Outlined.Lock,
        contentDescription = "Gmail privacy",
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = { Text("Gmail Privacy & Permissions") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (emailAddress.isNotBlank()) {
          Text(
            text = "Account: $emailAddress",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
          )
        }
        Text(
          text = "Personal AI requests only the minimum Gmail OAuth 2.0 scopes needed:",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text("• gmail.readonly — view messages & threads you choose to open", style = MaterialTheme.typography.bodySmall)
            Text("• gmail.compose — create Gmail drafts & send emails after your approval", style = MaterialTheme.typography.bodySmall)
          }
        }
        Text(
          text = "Tokens are encrypted on-device with Android Keystore AES-256-GCM and never written to app logs. Gmail threads stay in memory unless you explicitly save a reply draft. No email is ever sent automatically.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
          onClick = {
            runCatching {
              context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(GmailAuthManager.GOOGLE_PERMISSIONS_URL))
              )
            }
          },
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("gmail_open_google_permissions_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("Manage access in Google Account")
        }
      }
    },
    confirmButton = {
      if (isConnected) {
        Button(
          onClick = {
            onDisconnect()
            onDismiss()
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
          ),
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("gmail_privacy_disconnect_button"),
        ) {
          Text("Disconnect")
        }
      } else {
        Button(
          onClick = onDismiss,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("gmail_privacy_done_button"),
        ) {
          Text("Done")
        }
      }
    },
    dismissButton = {
      if (isConnected) {
        TextButton(
          onClick = onDismiss,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("gmail_privacy_close_button"),
        ) {
          Text("Close")
        }
      }
    },
  )
}
