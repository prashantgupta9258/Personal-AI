package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.util.FormatUtils
import com.example.domain.model.Attachment
import com.example.domain.model.Conversation
import com.example.domain.model.WorkspaceTag
import com.example.ui.components.ConversationList
import com.example.ui.components.EmptyState

@Composable
fun ImagesWorkspaceScreen(
  imageAttachments: List<Attachment>,
  imageConversations: List<Conversation>,
  onPickImageAndStartChat: () -> Unit,
  onSelectConversation: (Conversation) -> Unit,
  onRenameConversation: (Conversation) -> Unit,
  onDeleteConversation: (Conversation) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Images Library",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Attach photos privately for future offline vision understanding.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Button(
          onClick = onPickImageAndStartChat,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.testTag("images_attach_button"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Add")
        }
      }
    }

    if (imageAttachments.isEmpty() && imageConversations.isEmpty()) {
      EmptyState(
        icon = Icons.Outlined.Image,
        title = "No images attached yet",
        description = "Use Android's private Photo Picker to attach an image and prepare it in a local chat thread.",
        actionLabel = "Select Image",
        onAction = onPickImageAndStartChat,
        modifier = Modifier.weight(1f),
      )
    } else {
      Column(
        modifier = Modifier
          .weight(1f)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        if (imageAttachments.isNotEmpty()) {
          Text(
            text = "Saved Attachments (${imageAttachments.size})",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          val rows = imageAttachments.chunked(3)
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { rowItems ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                rowItems.forEach { att ->
                  Surface(
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                      .weight(1f)
                      .aspectRatio(1f),
                  ) {
                    AsyncImage(
                      model = att.uriString,
                      contentDescription = att.name,
                      contentScale = ContentScale.Crop,
                      modifier = Modifier.fillMaxSize(),
                    )
                  }
                }
                repeat(3 - rowItems.size) {
                  Spacer(modifier = Modifier.weight(1f))
                }
              }
            }
          }
        }

        if (imageConversations.isNotEmpty()) {
          Text(
            text = "Image Conversations",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          ConversationList(
            conversations = imageConversations,
            activeConversationId = null,
            onSelectConversation = onSelectConversation,
            onRenameConversation = onRenameConversation,
            onDeleteConversation = onDeleteConversation,
            showGroupHeaders = false,
          )
        }
      }
    }
  }
}

@Composable
fun DocumentsWorkspaceScreen(
  documentAttachments: List<Attachment>,
  documentConversations: List<Conversation>,
  onPickDocumentAndStartChat: () -> Unit,
  onSelectConversation: (Conversation) -> Unit,
  onRenameConversation: (Conversation) -> Unit,
  onDeleteConversation: (Conversation) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Documents Workspace",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Import PDFs, TXT, CSV, or code files into private offline storage.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Button(
          onClick = onPickDocumentAndStartChat,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.testTag("documents_attach_button"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Import")
        }
      }
    }

    if (documentAttachments.isEmpty() && documentConversations.isEmpty()) {
      EmptyState(
        icon = Icons.Outlined.Description,
        title = "No documents stored yet",
        description = "Import a document using Android's Storage Access Framework to keep it ready for local analysis.",
        actionLabel = "Select Document",
        onAction = onPickDocumentAndStartChat,
        modifier = Modifier.weight(1f),
      )
    } else {
      Column(
        modifier = Modifier
          .weight(1f)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (documentAttachments.isNotEmpty()) {
          Text(
            text = "Stored Files (${documentAttachments.size})",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          documentAttachments.forEach { att ->
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.surface,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(
                  modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Description,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                  )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = att.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = "${att.mimeType} · ${FormatUtils.formatBytes(att.sizeBytes)} · ${FormatUtils.formatTimestamp(att.addedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }

        if (documentConversations.isNotEmpty()) {
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "Document Conversations",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          ConversationList(
            conversations = documentConversations,
            activeConversationId = null,
            onSelectConversation = onSelectConversation,
            onRenameConversation = onRenameConversation,
            onDeleteConversation = onDeleteConversation,
            showGroupHeaders = false,
          )
        }
      }
    }
  }
}

@Composable
fun EmailAssistantScreen(
  emailConversations: List<Conversation>,
  onCreateEmailBrief: (prompt: String, title: String) -> Unit,
  onSelectConversation: (Conversation) -> Unit,
  onRenameConversation: (Conversation) -> Unit,
  onDeleteConversation: (Conversation) -> Unit,
  modifier: Modifier = Modifier,
) {
  var recipient by remember { mutableStateOf("") }
  var subject by remember { mutableStateOf("") }
  var keyPoints by remember { mutableStateOf("") }
  var selectedTone by remember { mutableStateOf("Professional") }
  val tones = listOf("Professional", "Concise", "Warm", "Direct", "Follow-up")

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 680.dp),
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Outlined.Email,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(22.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = "Prepare an email brief",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
        Text(
          text = "Structure your email details and save them to a chat thread ready for your local AI engine.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
          value = recipient,
          onValueChange = { recipient = it },
          label = { Text("Recipient (optional)") },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("email_recipient_input"),
        )
        OutlinedTextField(
          value = subject,
          onValueChange = { subject = it },
          label = { Text("Subject / topic") },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("email_subject_input"),
        )

        Text(
          text = "Tone",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          tones.forEach { tone ->
            FilterChip(
              selected = tone == selectedTone,
              onClick = { selectedTone = tone },
              label = { Text(tone) },
            )
          }
        }

        OutlinedTextField(
          value = keyPoints,
          onValueChange = { keyPoints = it },
          label = { Text("Key points to cover") },
          minLines = 3,
          maxLines = 6,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("email_points_input"),
        )

        Button(
          onClick = {
            val prompt = buildString {
              append("Draft a **$selectedTone** email")
              if (recipient.isNotBlank()) append(" to $recipient")
              if (subject.isNotBlank()) append(" about \"$subject\"")
              append(".\n\n")
              if (keyPoints.isNotBlank()) {
                append("Key points to include:\n$keyPoints")
              }
            }.trim()
            val title = if (subject.isNotBlank()) "Email: $subject" else "Email draft ($selectedTone)"
            onCreateEmailBrief(prompt, title)
            recipient = ""
            subject = ""
            keyPoints = ""
          },
          enabled = subject.isNotBlank() || keyPoints.isNotBlank(),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("email_create_brief_button"),
        ) {
          Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Save Brief to Chat")
        }
      }
    }

    if (emailConversations.isNotEmpty()) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 680.dp),
      ) {
        Text(
          text = "Recent Email Threads",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
        )
        ConversationList(
          conversations = emailConversations,
          activeConversationId = null,
          onSelectConversation = onSelectConversation,
          onRenameConversation = onRenameConversation,
          onDeleteConversation = onDeleteConversation,
          showGroupHeaders = false,
        )
      }
    }
  }
}
