package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SortByAlpha
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.util.FormatUtils
import com.example.domain.model.Conversation
import com.example.domain.model.ConversationSortOrder
import com.example.domain.model.MessageRole
import com.example.domain.model.SearchMessagePreview
import com.example.domain.model.WorkspaceTag
import com.example.ui.components.ConversationList
import com.example.ui.components.EmptyState

@Composable
fun SearchChatsScreen(
  query: String,
  selectedWorkspace: WorkspaceTag?,
  showArchivedOnly: Boolean,
  sortOrder: ConversationSortOrder,
  results: List<Conversation>,
  messageHits: List<SearchMessagePreview>,
  searchHistory: List<String>,
  activeConversationId: String?,
  onQueryChange: (String) -> Unit,
  onSubmitSearch: (String) -> Unit,
  onClearSearchHistory: () -> Unit,
  onSelectWorkspace: (WorkspaceTag?) -> Unit,
  onToggleShowArchived: (Boolean) -> Unit,
  onToggleSortOrder: () -> Unit,
  onSelectConversation: (Conversation) -> Unit,
  onOpenConversationId: (String) -> Unit,
  onRenameConversation: (Conversation) -> Unit,
  onTogglePinConversation: (Conversation) -> Unit,
  onDuplicateConversation: (Conversation) -> Unit,
  onToggleArchiveConversation: (Conversation) -> Unit,
  onExportConversationJson: (Conversation) -> Unit,
  onExportConversationTxt: (Conversation) -> Unit,
  onDeleteConversation: (Conversation) -> Unit,
  onNewChat: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val suggestions = listOf("email", "kotlin", "summary", "document", "image", "plan")
  val highlightBg = MaterialTheme.colorScheme.secondaryContainer
  val highlightFg = MaterialTheme.colorScheme.onSecondaryContainer

  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(top = 12.dp),
  ) {
    OutlinedTextField(
      value = query,
      onValueChange = onQueryChange,
      placeholder = { Text("Search titles, user messages & AI replies…") },
      leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
      trailingIcon = {
        if (query.isNotEmpty()) {
          IconButton(onClick = { onQueryChange("") }) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = stringResource(R.string.cd_clear_search),
            )
          }
        }
      },
      singleLine = true,
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      keyboardActions = KeyboardActions(onSearch = { onSubmitSearch(query) }),
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)
        .testTag("search_chats_input"),
    )

    Spacer(modifier = Modifier.height(10.dp))

    // Workspace + Archived + Sort Chips
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilterChip(
        selected = showArchivedOnly,
        onClick = { onToggleShowArchived(!showArchivedOnly) },
        leadingIcon = {
          Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
        },
        label = { Text("Archived") },
      )
      FilterChip(
        selected = selectedWorkspace == null && !showArchivedOnly,
        onClick = {
          onToggleShowArchived(false)
          onSelectWorkspace(null)
        },
        label = { Text("All") },
      )
      WorkspaceTag.entries.forEach { tag ->
        FilterChip(
          selected = selectedWorkspace == tag,
          onClick = { onSelectWorkspace(if (selectedWorkspace == tag) null else tag) },
          label = { Text(tag.label) },
        )
      }
      AssistChip(
        onClick = onToggleSortOrder,
        leadingIcon = {
          Icon(Icons.Outlined.SortByAlpha, contentDescription = null, modifier = Modifier.size(16.dp))
        },
        label = { Text(if (sortOrder == ConversationSortOrder.RECENT) "Recent" else "A–Z") },
      )
    }

    // Recent Search History & Suggestions when query is empty
    if (query.isBlank()) {
      if (searchHistory.isNotEmpty()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 10.dp, top = 6.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Outlined.History,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Recent searches",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          TextButton(onClick = onClearSearchHistory) {
            Text("Clear")
          }
        }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          searchHistory.forEach { item ->
            AssistChip(
              onClick = {
                onQueryChange(item)
                onSubmitSearch(item)
              },
              label = { Text(item) },
            )
          }
        }
      } else {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          suggestions.forEach { hint ->
            AssistChip(
              onClick = {
                onQueryChange(hint)
                onSubmitSearch(hint)
              },
              label = { Text(hint) },
            )
          }
        }
      }
    }

    if (results.isEmpty() && messageHits.isEmpty()) {
      EmptyState(
        icon = if (showArchivedOnly) Icons.Outlined.Archive else Icons.Outlined.Search,
        title = when {
          showArchivedOnly -> "No archived chats"
          query.isBlank() -> "No conversations yet"
          else -> "No matching chats"
        },
        description = when {
          showArchivedOnly -> "Archive any chat from its menu to tuck it away here. You can restore it anytime."
          query.isBlank() -> "Start a new chat and it will be indexed locally in SQLite."
          else -> "Try another keyword or clear your workspace filter."
        },
        actionLabel = if (!showArchivedOnly && query.isBlank()) "Start New Chat" else null,
        onAction = if (!showArchivedOnly && query.isBlank()) onNewChat else null,
        modifier = Modifier.weight(1f),
      )
    } else {
      Column(
        modifier = Modifier
          .weight(1f)
          .verticalScroll(rememberScrollState())
          .padding(bottom = 24.dp),
      ) {
        if (results.isNotEmpty()) {
          Text(
            text = "${results.size} conversation${if (results.size == 1) "" else "s"}" +
              if (showArchivedOnly) " (archived)" else "",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
          )
          ConversationList(
            conversations = results,
            activeConversationId = activeConversationId,
            onSelectConversation = onSelectConversation,
            onRenameConversation = onRenameConversation,
            onTogglePinConversation = onTogglePinConversation,
            onDuplicateConversation = onDuplicateConversation,
            onToggleArchiveConversation = onToggleArchiveConversation,
            onExportConversationJson = onExportConversationJson,
            onExportConversationTxt = onExportConversationTxt,
            onDeleteConversation = onDeleteConversation,
            showGroupHeaders = sortOrder == ConversationSortOrder.RECENT && !showArchivedOnly,
            compact = false,
          )
        }

        // Highlighted message-level matches
        if (query.isNotBlank() && messageHits.isNotEmpty()) {
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = "Matching messages (${messageHits.size})",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
          )
          messageHits.forEach { hit ->
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.surface,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable {
                  onSubmitSearch(query)
                  onOpenConversationId(hit.conversationId)
                },
            ) {
              Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = hit.conversationTitle + if (hit.isArchived) " (Archived)" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text = "${if (hit.role == MessageRole.USER) "You" else "AI"} · ${FormatUtils.formatTimestamp(hit.timestamp)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Text(
                  text = highlightQuery(hit.snippet, query, highlightBg, highlightFg),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 3,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }
    }
  }
}

private fun highlightQuery(
  text: String,
  query: String,
  highlightBg: androidx.compose.ui.graphics.Color,
  highlightFg: androidx.compose.ui.graphics.Color,
): AnnotatedString = buildAnnotatedString {
  append(text)
  val trimmed = query.trim()
  if (trimmed.isEmpty()) return@buildAnnotatedString
  var startIdx = 0
  while (startIdx < text.length) {
    val found = text.indexOf(trimmed, startIdx, ignoreCase = true)
    if (found < 0) break
    addStyle(
      SpanStyle(
        background = highlightBg,
        color = highlightFg,
        fontWeight = FontWeight.SemiBold,
      ),
      found,
      found + trimmed.length,
    )
    startIdx = found + trimmed.length
  }
}
