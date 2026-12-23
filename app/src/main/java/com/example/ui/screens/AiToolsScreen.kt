package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.QuestionAnswer
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.tools.AiToolCatalog
import com.example.data.tools.AiToolCategory
import com.example.data.tools.AiToolDefinition
import com.example.data.tools.AiToolId
import com.example.data.tools.SavedToolResult
import com.example.data.util.FormatUtils
import com.example.ui.components.ConfirmDeleteDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiToolsDashboardScreen(
  savedResults: List<SavedToolResult>,
  savedSearchQuery: String,
  onSavedSearchChange: (String) -> Unit,
  onOpenTool: (AiToolId) -> Unit,
  onOpenEmailAssistant: () -> Unit = {},
  onOpenSavedResult: (SavedToolResult) -> Unit,
  onRenameSavedResult: (String, String) -> Unit,
  onDeleteSavedResult: (String) -> Unit,
  onCopyText: (String) -> Unit,
  onShareText: (String, String) -> Unit,
  onExportTxt: (String, String, String) -> Unit,
  onContinueInChat: (String, String, String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedTab by rememberSaveable { mutableIntStateOf(0) }
  var selectedCategory by rememberSaveable { mutableStateOf(AiToolCategory.ALL) }
  var toolFilterQuery by rememberSaveable { mutableStateOf("") }
  var resultToRename by remember { mutableStateOf<SavedToolResult?>(null) }
  var resultToDelete by remember { mutableStateOf<SavedToolResult?>(null) }

  val filteredTools = remember(selectedCategory, toolFilterQuery) {
    val q = toolFilterQuery.trim().lowercase()
    AiToolCatalog.allTools.filter { tool ->
      val catMatch = selectedCategory == AiToolCategory.ALL || tool.category == selectedCategory
      val qMatch = q.isEmpty() ||
        tool.title.lowercase().contains(q) ||
        tool.shortDescription.lowercase().contains(q) ||
        tool.category.label.lowercase().contains(q)
      catMatch && qMatch
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .navigationBarsPadding(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 860.dp),
    ) {
      SecondaryTabRow(
        selectedTabIndex = selectedTab,
        containerColor = MaterialTheme.colorScheme.background,
      ) {
        Tab(
          selected = selectedTab == 0,
          onClick = { selectedTab = 0 },
          text = { Text("All Tools (${AiToolCatalog.allTools.size})") },
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("ai_tools_tab_dashboard"),
        )
        Tab(
          selected = selectedTab == 1,
          onClick = { selectedTab = 1 },
          text = { Text("Saved (${savedResults.size})") },
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("ai_tools_tab_saved"),
        )
      }

      if (selectedTab == 0) {
        OutlinedTextField(
          value = toolFilterQuery,
          onValueChange = { toolFilterQuery = it },
          placeholder = { Text("Search 15 offline AI tools…") },
          leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
          trailingIcon = {
            if (toolFilterQuery.isNotEmpty()) {
              IconButton(onClick = { toolFilterQuery = "" }) {
                Icon(Icons.Outlined.Close, contentDescription = "Clear search")
              }
            }
          },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("ai_tools_search_input"),
        )

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AiToolCategory.entries.forEach { cat ->
            FilterChip(
              selected = selectedCategory == cat,
              onClick = { selectedCategory = cat },
              label = { Text(cat.label) },
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("ai_tools_cat_${cat.name.lowercase()}"),
            )
          }
        }

        val showWritingMailCard = remember(selectedCategory, toolFilterQuery) {
          val q = toolFilterQuery.trim().lowercase()
          val catMatch = selectedCategory == AiToolCategory.ALL || selectedCategory == AiToolCategory.WRITING
          val qMatch = q.isEmpty() ||
            "writing mail".contains(q) ||
            "email".contains(q) ||
            "mail".contains(q) ||
            "document".contains(q) ||
            "condition".contains(q)
          catMatch && qMatch
        }

        LazyVerticalGrid(
          columns = GridCells.Adaptive(minSize = 168.dp),
          contentPadding = PaddingValues(16.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          if (showWritingMailCard) {
            item(
              key = "featured_writing_mail",
              span = { GridItemSpan(maxLineSpan) },
            ) {
              Card(
                onClick = onOpenEmailAssistant,
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                  containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier
                  .fillMaxWidth()
                  .heightIn(min = 76.dp)
                  .testTag("ai_tool_card_email_writer"),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector = Icons.Outlined.Email,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(22.dp),
                      )
                    }
                  }
                  Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                  ) {
                    Text(
                      text = "Writing Mail",
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.SemiBold,
                      color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                      text = "Draft polished emails from documents & conditions",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                  ) {
                    Text(
                      text = "Featured",
                      style = MaterialTheme.typography.labelSmall,
                      fontWeight = FontWeight.SemiBold,
                      color = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                  }
                }
              }
            }
          }
          items(filteredTools, key = { it.id.name }) { tool ->
            ToolDashboardCard(
              tool = tool,
              onClick = { onOpenTool(tool.id) },
            )
          }
        }
      } else {
        OutlinedTextField(
          value = savedSearchQuery,
          onValueChange = onSavedSearchChange,
          placeholder = { Text("Search saved tool results…") },
          leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
          trailingIcon = {
            if (savedSearchQuery.isNotEmpty()) {
              IconButton(onClick = { onSavedSearchChange("") }) {
                Icon(Icons.Outlined.Close, contentDescription = "Clear search")
              }
            }
          },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("saved_tools_search_input"),
        )

        if (savedResults.isEmpty()) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .padding(32.dp),
            contentAlignment = Alignment.Center,
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.BookmarkBorder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(44.dp),
              )
              Text(
                text = if (savedSearchQuery.isBlank()) "No saved results yet" else "No matching saved results",
                style = MaterialTheme.typography.titleMedium,
              )
              Text(
                text = "Tap Save inside any tool to keep generated code, math steps, notes, or resumes locally.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        } else {
          LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f),
          ) {
            items(savedResults, key = { it.id }) { item ->
              SavedToolResultCard(
                item = item,
                onOpen = { onOpenSavedResult(item) },
                onRename = { resultToRename = item },
                onCopy = { onCopyText(item.outputText) },
                onShare = { onShareText(item.title, item.outputText) },
                onExportTxt = { onExportTxt(item.title, item.inputText, item.outputText) },
                onContinueInChat = { onContinueInChat(item.title, item.inputText, item.outputText) },
                onDelete = { resultToDelete = item },
              )
            }
          }
        }
      }
    }
  }

  resultToRename?.let { item ->
    var titleText by remember(item.id) { mutableStateOf(item.title) }
    AlertDialog(
      onDismissRequest = { resultToRename = null },
      title = { Text("Rename saved result") },
      text = {
        OutlinedTextField(
          value = titleText,
          onValueChange = { titleText = it },
          label = { Text("Title") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("rename_tool_result_input"),
        )
      },
      confirmButton = {
        Button(
          onClick = {
            if (titleText.isNotBlank()) {
              onRenameSavedResult(item.id, titleText.trim())
              resultToRename = null
            }
          },
          enabled = titleText.isNotBlank(),
          modifier = Modifier.heightIn(min = 48.dp),
        ) { Text("Save") }
      },
      dismissButton = {
        TextButton(
          onClick = { resultToRename = null },
          modifier = Modifier.heightIn(min = 48.dp),
        ) { Text("Cancel") }
      },
    )
  }

  resultToDelete?.let { item ->
    ConfirmDeleteDialog(
      title = "Delete saved result?",
      message = "\"${item.title}\" will be removed from local storage.",
      onDismiss = { resultToDelete = null },
      onConfirm = {
        onDeleteSavedResult(item.id)
        resultToDelete = null
      },
    )
  }
}

@Composable
private fun ToolDashboardCard(
  tool: AiToolDefinition,
  onClick: () -> Unit,
) {
  Card(
    onClick = onClick,
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("ai_tool_card_${tool.id.name.lowercase()}"),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        ) {
          Icon(
            imageVector = iconForTool(tool.id),
            contentDescription = tool.title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
              .padding(8.dp)
              .size(20.dp),
          )
        }
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
          Text(
            text = tool.category.label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }
      Text(
        text = tool.title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = tool.shortDescription,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun SavedToolResultCard(
  item: SavedToolResult,
  onOpen: () -> Unit,
  onRename: () -> Unit,
  onCopy: () -> Unit,
  onShare: () -> Unit,
  onExportTxt: () -> Unit,
  onContinueInChat: () -> Unit,
  onDelete: () -> Unit,
) {
  Card(
    onClick = onOpen,
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("saved_tool_card_${item.id}"),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = iconForTool(item.toolId),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = item.title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Text(
          text = FormatUtils.formatTimestamp(item.updatedAt),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (item.optionsSummary.isNotBlank()) {
        Text(
          text = "${item.toolId.title} · ${item.optionsSummary}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Text(
        text = item.outputText,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        IconButton(onClick = onRename) {
          Icon(Icons.Outlined.Edit, contentDescription = "Rename saved result", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onCopy) {
          Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy saved result", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onShare) {
          Icon(Icons.Outlined.Share, contentDescription = "Share saved result", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onExportTxt) {
          Icon(Icons.Outlined.Description, contentDescription = "Export TXT", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onContinueInChat) {
          Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = "Continue in chat", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onDelete) {
          Icon(
            Icons.Outlined.DeleteOutline,
            contentDescription = "Delete saved result",
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

private fun iconForTool(id: AiToolId): ImageVector = when (id) {
  AiToolId.CODING -> Icons.Outlined.Code
  AiToolId.MATH -> Icons.Outlined.Calculate
  AiToolId.TRANSLATOR -> Icons.Outlined.Translate
  AiToolId.WRITING -> Icons.Outlined.EditNote
  AiToolId.GRAMMAR -> Icons.Outlined.Spellcheck
  AiToolId.SUMMARIZER -> Icons.Outlined.Summarize
  AiToolId.STUDY -> Icons.Outlined.School
  AiToolId.QA -> Icons.Outlined.QuestionAnswer
  AiToolId.BRAINSTORMING -> Icons.Outlined.Lightbulb
  AiToolId.RESUME -> Icons.Outlined.WorkOutline
  AiToolId.INTERVIEW -> Icons.Outlined.RecordVoiceOver
  AiToolId.NOTES -> Icons.Outlined.MenuBook
  AiToolId.CONTENT_CREATOR -> Icons.Outlined.Campaign
  AiToolId.EXPLANATION -> Icons.Outlined.HelpOutline
  AiToolId.GENERAL_KNOWLEDGE -> Icons.Outlined.Public
}
