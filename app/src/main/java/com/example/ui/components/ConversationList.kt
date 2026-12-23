package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.util.FormatUtils
import com.example.domain.model.Conversation

@Composable
fun ConversationList(
  conversations: List<Conversation>,
  activeConversationId: String?,
  onSelectConversation: (Conversation) -> Unit,
  onRenameConversation: (Conversation) -> Unit,
  onDeleteConversation: (Conversation) -> Unit,
  onTogglePinConversation: (Conversation) -> Unit = {},
  onDuplicateConversation: (Conversation) -> Unit = {},
  onToggleArchiveConversation: (Conversation) -> Unit = {},
  onExportConversationJson: (Conversation) -> Unit = {},
  onExportConversationTxt: (Conversation) -> Unit = {},
  modifier: Modifier = Modifier,
  showGroupHeaders: Boolean = true,
  showExtendedActions: Boolean = true,
  compact: Boolean = false,
) {
  val (pinned, unpinned) = remember(conversations) {
    conversations.partition { it.isPinned && !it.isArchived }
  }
  val grouped = remember(unpinned) {
    val order = listOf("Today", "Yesterday", "Previous 7 days", "Previous 30 days", "Older")
    unpinned
      .groupBy { FormatUtils.formatHistoryBucket(it.updatedAt) }
      .toList()
      .sortedBy { (label, _) -> order.indexOf(label).takeIf { it >= 0 } ?: 99 }
  }

  Column(modifier = modifier.fillMaxWidth()) {
    if (pinned.isNotEmpty() && showGroupHeaders) {
      Text(
        text = "Pinned",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.padding(
          start = if (compact) 12.dp else 16.dp,
          end = if (compact) 12.dp else 16.dp,
          top = 8.dp,
          bottom = 4.dp,
        ),
      )
      pinned.forEach { conversation ->
        ConversationRow(
          conversation = conversation,
          isActive = conversation.id == activeConversationId,
          compact = compact,
          showExtendedActions = showExtendedActions,
          onClick = { onSelectConversation(conversation) },
          onRename = { onRenameConversation(conversation) },
          onTogglePin = { onTogglePinConversation(conversation) },
          onDuplicate = { onDuplicateConversation(conversation) },
          onToggleArchive = { onToggleArchiveConversation(conversation) },
          onExportJson = { onExportConversationJson(conversation) },
          onExportTxt = { onExportConversationTxt(conversation) },
          onDelete = { onDeleteConversation(conversation) },
        )
      }
    }

    grouped.forEach { (dateLabel, items) ->
      if (showGroupHeaders) {
        Text(
          text = dateLabel,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(
            start = if (compact) 12.dp else 16.dp,
            end = if (compact) 12.dp else 16.dp,
            top = 10.dp,
            bottom = 4.dp,
          ),
        )
      }

      items.forEach { conversation ->
        ConversationRow(
          conversation = conversation,
          isActive = conversation.id == activeConversationId,
          compact = compact,
          showExtendedActions = showExtendedActions,
          onClick = { onSelectConversation(conversation) },
          onRename = { onRenameConversation(conversation) },
          onTogglePin = { onTogglePinConversation(conversation) },
          onDuplicate = { onDuplicateConversation(conversation) },
          onToggleArchive = { onToggleArchiveConversation(conversation) },
          onExportJson = { onExportConversationJson(conversation) },
          onExportTxt = { onExportConversationTxt(conversation) },
          onDelete = { onDeleteConversation(conversation) },
        )
      }
    }
  }
}

@Composable
fun ConversationRow(
  conversation: Conversation,
  isActive: Boolean,
  compact: Boolean,
  showExtendedActions: Boolean,
  onClick: () -> Unit,
  onRename: () -> Unit,
  onTogglePin: () -> Unit,
  onDuplicate: () -> Unit,
  onToggleArchive: () -> Unit,
  onExportJson: () -> Unit,
  onExportTxt: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var menuExpanded by remember { mutableStateOf(false) }

  val bgColor = if (isActive) {
    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
  } else {
    MaterialTheme.colorScheme.surface.copy(alpha = 0f)
  }

  Row(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = 2.dp)
      .clip(RoundedCornerShape(12.dp))
      .background(bgColor)
      .clickable(onClick = onClick)
      .padding(
        start = 12.dp,
        end = 2.dp,
        top = if (compact) 6.dp else 10.dp,
        bottom = if (compact) 6.dp else 10.dp,
      )
      .testTag("conversation_item_${conversation.id}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = if (conversation.isPinned) Icons.Rounded.PushPin else Icons.Rounded.ChatBubbleOutline,
      contentDescription = null,
      tint = when {
        conversation.isPinned -> MaterialTheme.colorScheme.secondary
        isActive -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
      },
      modifier = Modifier.size(if (compact) 16.dp else 18.dp),
    )
    Spacer(modifier = Modifier.width(10.dp))
    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = conversation.title,
        style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleSmall,
        color = if (isActive) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (!compact && conversation.previewText.isNotBlank()) {
        Text(
          text = conversation.previewText,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (!compact) {
        Text(
          text = buildString {
            if (conversation.isArchived) append("Archived · ")
            append("${conversation.workspaceTag.label} · ${conversation.messageCount} msgs · ${FormatUtils.formatTimestamp(conversation.updatedAt)}")
          },
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    Box {
      IconButton(
        onClick = { menuExpanded = true },
        modifier = Modifier.testTag("conversation_menu_${conversation.id}"),
      ) {
        Icon(
          imageVector = Icons.Rounded.MoreVert,
          contentDescription = stringResource(R.string.cd_more_options),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(18.dp),
        )
      }
      DropdownMenu(
        expanded = menuExpanded,
        onDismissRequest = { menuExpanded = false },
      ) {
        if (showExtendedActions && !conversation.isArchived) {
          DropdownMenuItem(
            text = { Text(if (conversation.isPinned) "Unpin" else "Pin") },
            leadingIcon = { Icon(Icons.Outlined.PushPin, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onTogglePin()
            },
          )
        }
        DropdownMenuItem(
          text = { Text("Rename") },
          leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
          onClick = {
            menuExpanded = false
            onRename()
          },
        )
        if (showExtendedActions) {
          DropdownMenuItem(
            text = { Text("Duplicate") },
            leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onDuplicate()
            },
          )
          DropdownMenuItem(
            text = { Text(if (conversation.isArchived) "Restore" else "Archive") },
            leadingIcon = {
              Icon(
                if (conversation.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                contentDescription = null,
              )
            },
            onClick = {
              menuExpanded = false
              onToggleArchive()
            },
          )
          DropdownMenuItem(
            text = { Text("Export JSON") },
            leadingIcon = { Icon(Icons.Outlined.Download, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onExportJson()
            },
          )
          DropdownMenuItem(
            text = { Text("Export TXT") },
            leadingIcon = { Icon(Icons.Outlined.Download, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onExportTxt()
            },
          )
        }
        DropdownMenuItem(
          text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
          leadingIcon = {
            Icon(
              Icons.Outlined.DeleteOutline,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.error,
            )
          },
          onClick = {
            menuExpanded = false
            onDelete()
          },
        )
      }
    }
  }
  if (!compact) {
    Spacer(modifier = Modifier.height(2.dp))
  }
}
