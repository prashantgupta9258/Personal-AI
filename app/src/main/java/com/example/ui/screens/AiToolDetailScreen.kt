package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.tools.AiToolDefinition
import com.example.data.tools.AiToolId
import com.example.data.tools.MathEngineResult
import com.example.domain.model.DocumentLibraryItem
import com.example.domain.model.EngineStatus
import com.example.ui.components.MarkdownText

@Composable
fun AiToolDetailScreen(
  tool: AiToolDefinition,
  inputText: String,
  outputText: String,
  primaryOption: String,
  secondaryOption: String,
  tertiaryOption: String,
  linkedDocumentId: String?,
  availableDocuments: List<DocumentLibraryItem>,
  verifiedMath: MathEngineResult?,
  isGenerating: Boolean,
  generationError: String?,
  engineStatus: EngineStatus,
  onBack: () -> Unit,
  onInputChange: (String) -> Unit,
  onPrimaryOptionChange: (String) -> Unit,
  onSecondaryOptionChange: (String) -> Unit,
  onTertiaryOptionChange: (String) -> Unit,
  onSelectDocument: (String?) -> Unit,
  onComputeMathLocally: () -> Unit,
  onGenerate: () -> Unit,
  onStop: () -> Unit,
  onClear: () -> Unit,
  onCopyOutput: (String) -> Unit,
  onSaveResult: () -> Unit,
  onShareOutput: (String, String) -> Unit,
  onExportTxt: (String, String, String) -> Unit,
  onContinueInChat: (String, String, String) -> Unit,
  onOpenModels: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)

  Column(
    modifier = modifier
      .fillMaxSize()
      .navigationBarsPadding(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 780.dp)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Header bar with Back arrow
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        IconButton(
          onClick = onBack,
          modifier = Modifier.testTag("tool_detail_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = "Back to AI Tools",
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = tool.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = tool.shortDescription,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // Contextual notices
      if (tool.showsNoCodeExecutionNotice) {
        NoticeBanner(
          icon = Icons.Outlined.Security,
          text = "Safe inspection mode: generated code is syntax-highlighted for review and copy/share only. It is never executed automatically.",
        )
      }

      if (tool.showsOfflineKnowledgeNotice) {
        NoticeBanner(
          icon = Icons.Outlined.CloudOff,
          text = "Offline local AI — answers come solely from your on-device model without live internet access and may not reflect recent events.",
        )
      }

      if (engineStatus.loadedModelId == null && !engineStatus.isDownloaded && tool.id != AiToolId.MATH) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.AutoAwesome,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = "No local model downloaded yet. Open AI Models to download one for offline generation.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.weight(1f),
            )
            TextButton(
              onClick = onOpenModels,
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("tool_open_models_button"),
            ) {
              Text("Models")
            }
          }
        }
      }

      // Tool options
      if (tool.primaryOptions.isNotEmpty() || tool.secondaryOptions.isNotEmpty() || tool.tertiaryOptions.isNotEmpty()) {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (tool.primaryOptions.isNotEmpty()) {
              OptionChipRow(
                label = tool.primaryOptionLabel ?: "Option",
                options = tool.primaryOptions,
                selected = primaryOption,
                onSelect = onPrimaryOptionChange,
                tagPrefix = "tool_opt1",
              )
            }
            if (tool.secondaryOptions.isNotEmpty()) {
              OptionChipRow(
                label = tool.secondaryOptionLabel ?: "Style",
                options = tool.secondaryOptions,
                selected = secondaryOption,
                onSelect = onSecondaryOptionChange,
                tagPrefix = "tool_opt2",
              )
            }
            if (tool.tertiaryOptions.isNotEmpty()) {
              val showTertiary = tool.id != AiToolId.CODING || secondaryOption == "Convert Language"
              if (showTertiary) {
                OptionChipRow(
                  label = tool.tertiaryOptionLabel ?: "Extra",
                  options = tool.tertiaryOptions,
                  selected = tertiaryOption,
                  onSelect = onTertiaryOptionChange,
                  tagPrefix = "tool_opt3",
                )
              }
            }
            if (tool.supportsDocumentContext && availableDocuments.isNotEmpty()) {
              Text(
                text = "Optional Part 5 Document Context",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                FilterChip(
                  selected = linkedDocumentId == null,
                  onClick = { onSelectDocument(null) },
                  label = { Text("None") },
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("tool_doc_none"),
                )
                availableDocuments.take(8).forEach { docItem ->
                  FilterChip(
                    selected = linkedDocumentId == docItem.document.id,
                    onClick = { onSelectDocument(docItem.document.id) },
                    leadingIcon = {
                      Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = {
                      Text(
                        text = docItem.document.fileName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    },
                    modifier = Modifier
                      .heightIn(min = 48.dp)
                      .testTag("tool_doc_${docItem.document.id}"),
                  )
                }
              }
            }
          }
        }
      }

      // Input area
      OutlinedTextField(
        value = inputText,
        onValueChange = onInputChange,
        label = { Text(tool.inputLabel) },
        placeholder = { Text(tool.inputPlaceholder) },
        minLines = if (tool.id == AiToolId.CODING || tool.id == AiToolId.GRAMMAR || tool.id == AiToolId.SUMMARIZER) 5 else 3,
        maxLines = 12,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("tool_input_field"),
      )

      // Example prompt chips
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = "Try an example",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          tool.examplePrompts.forEachIndexed { idx, prompt ->
            FilterChip(
              selected = false,
              onClick = { onInputChange(prompt) },
              label = {
                Text(
                  text = prompt,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.widthIn(max = 220.dp),
                )
              },
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("tool_example_$idx"),
            )
          }
        }
      }

      // Instant Verified Local Math Banner (updates live as user types)
      if (tool.id == AiToolId.MATH && verifiedMath != null && verifiedMath.isSolvedLocally) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("math_verified_card"),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
          ) {
            Icon(
              imageVector = Icons.Outlined.CheckCircle,
              contentDescription = "Verified offline calculation",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = "Verified Local Result: ${verifiedMath.headlineResult}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
              Text(
                text = verifiedMath.verificationNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
              )
            }
          }
        }
      }

      // Action buttons
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (tool.id == AiToolId.MATH && !isGenerating) {
          OutlinedButton(
            onClick = onComputeMathLocally,
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("tool_math_solve_local_button"),
          ) {
            Icon(Icons.Outlined.Calculate, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Solve Offline")
          }
        }
        if (isGenerating) {
          OutlinedButton(
            onClick = onStop,
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("tool_stop_button"),
          ) {
            Icon(Icons.Outlined.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Stop")
          }
        } else {
          Button(
            onClick = onGenerate,
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("tool_generate_button"),
          ) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (tool.id == AiToolId.MATH) "Explain w/ AI" else "Generate")
          }
        }
        TextButton(
          onClick = onClear,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("tool_clear_button"),
        ) {
          Text("Clear")
        }
      }

      if (isGenerating) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
      }

      AnimatedVisibility(visible = generationError != null) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = generationError.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.weight(1f),
            )
            TextButton(
              onClick = onOpenModels,
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("tool_error_open_models_button"),
            ) {
              Text("Models")
            }
          }
        }
      }

      // Separate Original vs Output Comparison for Translator & Grammar Checker
      if (tool.showsComparisonView && outputText.isNotBlank() && inputText.isNotBlank()) {
        Card(
          shape = RoundedCornerShape(14.dp),
          colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
          ),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              text = "Original",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = inputText.trim(),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }

      // Output area with syntax-highlighted Markdown & math notation
      if (outputText.isNotBlank()) {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("tool_output_card"),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = when {
                tool.id == AiToolId.TRANSLATOR -> "Translated ($primaryOption)"
                tool.id == AiToolId.GRAMMAR -> "Improved Result"
                else -> "Output"
              },
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.primary,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
            MarkdownText(
              content = outputText,
              textColor = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.fillMaxWidth(),
              isStreaming = isGenerating,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))

            // Primary action bar
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              val latestOutputState = androidx.compose.runtime.rememberUpdatedState(outputText)
              val hasFencedCode = tool.id == AiToolId.CODING && outputText.contains("```")
              OutlinedButton(
                onClick = {
                  val payload = if (hasFencedCode) {
                    com.example.ui.components.extractCodeBlocksForCopy(latestOutputState.value)
                  } else {
                    latestOutputState.value
                  }
                  onCopyOutput(payload)
                },
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("tool_copy_output_button"),
              ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(if (hasFencedCode) "Copy Code" else "Copy")
              }
              OutlinedButton(
                onClick = onGenerate,
                enabled = !isGenerating,
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("tool_regenerate_button"),
              ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Regenerate")
              }
              OutlinedButton(
                onClick = onSaveResult,
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("tool_save_result_button"),
              ) {
                Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Save")
              }
              OutlinedButton(
                onClick = { onShareOutput(tool.title, outputText) },
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("tool_share_output_button"),
              ) {
                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Share")
              }
              if (tool.showsTxtExportShortcut) {
                OutlinedButton(
                  onClick = { onExportTxt(tool.title, inputText, outputText) },
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("tool_export_txt_button"),
                ) {
                  Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Export TXT")
                }
              }
            }

            Button(
              onClick = { onContinueInChat(tool.title, inputText, outputText) },
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("tool_continue_in_chat_button"),
            ) {
              Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Continue in Chat")
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}

@Composable
private fun OptionChipRow(
  label: String,
  options: List<String>,
  selected: String,
  onSelect: (String) -> Unit,
  tagPrefix: String,
) {
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      options.forEachIndexed { idx, opt ->
        FilterChip(
          selected = selected == opt,
          onClick = { onSelect(opt) },
          label = { Text(opt) },
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("${tagPrefix}_$idx"),
        )
      }
    }
  }
}

@Composable
private fun NoticeBanner(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  text: String,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(10.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
