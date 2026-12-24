package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.documents.CsvDocumentParser
import com.example.data.documents.CsvPageData
import com.example.data.documents.DocumentProcessor
import com.example.data.documents.PdfDocumentParser
import com.example.data.util.FormatUtils
import com.example.domain.model.Conversation
import com.example.domain.model.DocumentAiAction
import com.example.domain.model.DocumentChunk
import com.example.domain.model.DocumentFormat
import com.example.domain.model.DocumentLibraryItem
import com.example.domain.model.DocumentProcessingProgress
import com.example.domain.model.DocumentProcessingStatus
import com.example.domain.model.DocumentRecord
import com.example.ui.components.ConversationList
import com.example.ui.components.EmptyState

@Composable
fun DocumentLibraryScreen(
  documents: List<DocumentLibraryItem>,
  documentConversations: List<Conversation>,
  searchQuery: String,
  documentStorageBytes: Long,
  processingProgress: DocumentProcessingProgress?,
  onSearchQueryChange: (String) -> Unit,
  onUploadDocuments: () -> Unit,
  onCancelProcessing: () -> Unit,
  onOpenDocumentDetail: (DocumentLibraryItem) -> Unit,
  onCompareDocuments: (List<DocumentRecord>) -> Unit,
  onSelectConversation: (Conversation) -> Unit,
  onRenameConversation: (Conversation) -> Unit,
  onTogglePinConversation: (Conversation) -> Unit,
  onDuplicateConversation: (Conversation) -> Unit,
  onToggleArchiveConversation: (Conversation) -> Unit,
  onExportConversationJson: (Conversation) -> Unit,
  onExportConversationTxt: (Conversation) -> Unit,
  onDeleteConversation: (Conversation) -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedFormatFilter by remember { mutableStateOf<DocumentFormat?>(null) }
  val filteredDocs = remember(documents, selectedFormatFilter) {
    if (selectedFormatFilter == null) documents
    else documents.filter { it.document.format == selectedFormatFilter }
  }
  val readyDocs = remember(documents) {
    documents.filter { it.document.status == DocumentProcessingStatus.READY && it.document.chunkCount > 0 }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Header & Upload Card
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Document Library",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "PDF, DOCX, TXT & CSV processed offline with local retrieval.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Spacer(modifier = Modifier.width(12.dp))
          Button(
            onClick = onUploadDocuments,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("documents_upload_button"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Upload")
          }
        }

        // Active processing progress bar with Cancel
        AnimatedVisibility(visible = processingProgress != null) {
          processingProgress?.let { prog ->
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = prog.fileName,
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.onSecondaryContainer,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = prog.stage,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                    )
                  }
                  TextButton(
                    onClick = onCancelProcessing,
                    modifier = Modifier.testTag("cancel_document_processing_button"),
                  ) {
                    Text("Cancel")
                  }
                }
                if (prog.isIndeterminate) {
                  LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                  LinearProgressIndicator(
                    progress = { prog.fraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                  )
                }
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
              imageVector = Icons.Outlined.Storage,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.secondary,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = "${documents.size} document${if (documents.size == 1) "" else "s"} · ${FormatUtils.formatBytes(documentStorageBytes)} local",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (readyDocs.size >= 2) {
            TextButton(
              onClick = { onCompareDocuments(readyDocs.take(2).map { it.document }) },
              modifier = Modifier.testTag("compare_recent_docs_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.CompareArrows,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text("Compare 2", style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }
    }

    // Search Bar
    OutlinedTextField(
      value = searchQuery,
      onValueChange = onSearchQueryChange,
      placeholder = { Text("Search filenames, titles, authors, or extracted text…") },
      leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(onClick = { onSearchQueryChange("") }) {
            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
          }
        }
      },
      singleLine = true,
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier
        .fillMaxWidth()
        .testTag("document_library_search_input"),
    )

    // Format Filter Chips
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilterChip(
        selected = selectedFormatFilter == null,
        onClick = { selectedFormatFilter = null },
        label = { Text("All (${documents.size})") },
      )
      DocumentFormat.entries.forEach { fmt ->
        val count = documents.count { it.document.format == fmt }
        FilterChip(
          selected = selectedFormatFilter == fmt,
          onClick = { selectedFormatFilter = if (selectedFormatFilter == fmt) null else fmt },
          label = { Text("${fmt.label} ($count)") },
        )
      }
    }

    if (filteredDocs.isEmpty() && documentConversations.isEmpty()) {
      EmptyState(
        icon = Icons.Outlined.UploadFile,
        title = if (searchQuery.isNotBlank()) "No matching documents" else "No documents indexed yet",
        description = if (searchQuery.isNotBlank()) {
          "Try a different filename or text keyword."
        } else {
          "Import PDF, DOCX, TXT, or CSV files offline. Text is extracted, chunked, and indexed locally for private Q&A."
        },
        actionLabel = "Select Documents",
        onAction = onUploadDocuments,
        modifier = Modifier.weight(1f),
      )
    } else {
      LazyColumn(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
      ) {
        items(items = filteredDocs, key = { it.document.id }) { item ->
          DocumentLibraryCard(
            item = item,
            onClick = { onOpenDocumentDetail(item) },
          )
        }

        if (documentConversations.isNotEmpty()) {
          item(key = "doc_conv_header") {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = "Document Conversations",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          item(key = "doc_conv_list") {
            ConversationList(
              conversations = documentConversations,
              activeConversationId = null,
              onSelectConversation = onSelectConversation,
              onRenameConversation = onRenameConversation,
              onTogglePinConversation = onTogglePinConversation,
              onDuplicateConversation = onDuplicateConversation,
              onToggleArchiveConversation = onToggleArchiveConversation,
              onExportConversationJson = onExportConversationJson,
              onExportConversationTxt = onExportConversationTxt,
              onDeleteConversation = onDeleteConversation,
              showGroupHeaders = false,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun DocumentLibraryCard(
  item: DocumentLibraryItem,
  onClick: () -> Unit,
) {
  val doc = item.document
  val icon = when (doc.format) {
    DocumentFormat.PDF -> Icons.Outlined.PictureAsPdf
    DocumentFormat.CSV, DocumentFormat.XLSX -> Icons.Outlined.TableChart
    DocumentFormat.PPTX -> Icons.Outlined.Description
    DocumentFormat.DOCX, DocumentFormat.TXT -> Icons.Outlined.Description
  }
  val containerTint = when (doc.status) {
    DocumentProcessingStatus.ERROR,
    DocumentProcessingStatus.PASSWORD_PROTECTED -> MaterialTheme.colorScheme.errorContainer
    DocumentProcessingStatus.SCANNED_PDF -> MaterialTheme.colorScheme.tertiaryContainer
    else -> MaterialTheme.colorScheme.secondaryContainer
  }
  val iconTint = when (doc.status) {
    DocumentProcessingStatus.ERROR,
    DocumentProcessingStatus.PASSWORD_PROTECTED -> MaterialTheme.colorScheme.onErrorContainer
    DocumentProcessingStatus.SCANNED_PDF -> MaterialTheme.colorScheme.onTertiaryContainer
    else -> MaterialTheme.colorScheme.onSecondaryContainer
  }

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(16.dp))
      .clickable(onClick = onClick)
      .testTag("document_card_${doc.id}"),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(containerTint),
          contentAlignment = Alignment.Center,
        ) {
          Icon(imageVector = icon, contentDescription = doc.format.label, tint = iconTint, modifier = Modifier.size(22.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = doc.fileName,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          val metaParts = buildList {
            add(doc.format.label)
            add(FormatUtils.formatBytes(doc.sizeBytes))
            if (doc.format == DocumentFormat.CSV && doc.rowCount > 0) {
              add("${doc.rowCount} rows")
            } else if (doc.pageCount > 0) {
              add("${doc.pageCount} pg")
            }
            if (doc.chunkCount > 0) {
              add("${doc.chunkCount} chunks")
            }
          }.joinToString(" · ")
          Text(
            text = metaParts,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Spacer(modifier = Modifier.width(8.dp))
        StatusPill(doc)
      }

      if (doc.previewText.isNotBlank()) {
        Text(
          text = doc.previewText.replace('\n', ' '),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      } else if (doc.errorMessage.isNotBlank()) {
        Text(
          text = doc.errorMessage,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = FormatUtils.formatTimestamp(doc.updatedAt),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (item.conversationTitle.isNotBlank()) {
          Text(
            text = "Chat: ${item.conversationTitle}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 180.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun StatusPill(doc: DocumentRecord) {
  val label = when {
    doc.usedOcr -> "OCR Ready"
    else -> doc.status.label
  }
  val bg = when (doc.status) {
    DocumentProcessingStatus.READY -> MaterialTheme.colorScheme.secondaryContainer
    DocumentProcessingStatus.SCANNED_PDF -> MaterialTheme.colorScheme.tertiaryContainer
    DocumentProcessingStatus.ERROR,
    DocumentProcessingStatus.PASSWORD_PROTECTED -> MaterialTheme.colorScheme.errorContainer
    else -> MaterialTheme.colorScheme.surfaceVariant
  }
  val fg = when (doc.status) {
    DocumentProcessingStatus.READY -> MaterialTheme.colorScheme.onSecondaryContainer
    DocumentProcessingStatus.SCANNED_PDF -> MaterialTheme.colorScheme.onTertiaryContainer
    DocumentProcessingStatus.ERROR,
    DocumentProcessingStatus.PASSWORD_PROTECTED -> MaterialTheme.colorScheme.onErrorContainer
    else -> MaterialTheme.colorScheme.onSurfaceVariant
  }
  Surface(shape = RoundedCornerShape(8.dp), color = bg) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = fg,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DocumentDetailDialog(
  document: DocumentRecord,
  conversationTitle: String?,
  previewChunks: List<DocumentChunk>,
  hasMoreChunks: Boolean,
  searchQuery: String,
  searchResults: List<DocumentChunk>,
  isRunningPdfOcr: Boolean,
  ocrProgressStage: String?,
  onLoadMoreChunks: () -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onRunPdfOcr: () -> Unit,
  onRunAiAction: (DocumentAiAction) -> Unit,
  onAskAi: () -> Unit,
  onExportText: () -> Unit,
  onShareSummary: () -> Unit,
  onOpenConversation: (() -> Unit)?,
  onDelete: () -> Unit,
  onDismiss: () -> Unit,
) {
  var selectedTab by remember { mutableIntStateOf(0) }
  val tabs = listOf("Preview", "Search", "AI Actions")

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(22.dp),
      color = MaterialTheme.colorScheme.surface,
      modifier = Modifier
        .fillMaxWidth(0.95f)
        .fillMaxHeight(0.88f),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        // Header
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = document.fileName,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = buildString {
                append(document.format.label)
                append(" · ")
                append(FormatUtils.formatBytes(document.sizeBytes))
                if (document.format == DocumentFormat.CSV && document.rowCount > 0) {
                  append(" · ${document.rowCount} rows")
                } else if (document.pageCount > 0) {
                  append(" · ${document.pageCount} pages")
                }
                if (document.wordCount > 0) {
                  append(" · ${document.wordCount} words")
                }
              },
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(onClick = onDismiss, modifier = Modifier.testTag("doc_detail_close_button")) {
            Icon(Icons.Outlined.Close, contentDescription = "Close document preview")
          }
        }

        // Metadata / Status Banner
        if (document.author.isNotBlank() || document.title.isNotBlank() || document.subject.isNotBlank()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 18.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = listOfNotNull(
                document.title.takeIf { it.isNotBlank() },
                document.author.takeIf { it.isNotBlank() }?.let { "by $it" },
              ).joinToString(" "),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        // Status Warning + Scanned PDF OCR CTA
        if (document.status == DocumentProcessingStatus.PASSWORD_PROTECTED) {
          StatusBanner(
            icon = Icons.Outlined.Lock,
            text = document.errorMessage.ifBlank { "This PDF is password-protected." },
            isError = true,
          )
        } else if (document.status == DocumentProcessingStatus.ERROR || document.status == DocumentProcessingStatus.EMPTY) {
          StatusBanner(
            icon = Icons.Outlined.WarningAmber,
            text = document.errorMessage.ifBlank { "Unable to extract text from this file." },
            isError = document.status == DocumentProcessingStatus.ERROR,
          )
        } else if (document.format == DocumentFormat.PDF && (document.isScanned || document.status == DocumentProcessingStatus.SCANNED_PDF)) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 6.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Outlined.DocumentScanner,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onTertiaryContainer,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = when {
                    isRunningPdfOcr -> ocrProgressStage ?: "Running offline OCR…"
                    document.usedOcr -> "Text extracted via offline ML Kit OCR."
                    else -> "Scanned PDF detected. Run offline OCR to read its pages."
                  },
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
              }
              if (isRunningPdfOcr) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
              } else {
                TextButton(
                  onClick = onRunPdfOcr,
                  modifier = Modifier.testTag("run_pdf_ocr_button"),
                ) {
                  Text(if (document.usedOcr) "Re-OCR" else "Run OCR")
                }
              }
            }
          }
        }

        // Tabs
        TabRow(selectedTabIndex = selectedTab) {
          tabs.forEachIndexed { idx, label ->
            Tab(
              selected = selectedTab == idx,
              onClick = { selectedTab = idx },
              text = { Text(label) },
              modifier = Modifier.testTag("doc_detail_tab_$idx"),
            )
          }
        }

        // Tab Body
        Box(modifier = Modifier.weight(1f)) {
          when (selectedTab) {
            0 -> DocumentPreviewTab(
              document = document,
              chunks = previewChunks,
              hasMoreChunks = hasMoreChunks,
              onLoadMore = onLoadMoreChunks,
            )
            1 -> DocumentSearchTab(
              query = searchQuery,
              results = searchResults,
              onQueryChange = onSearchQueryChange,
            )
            2 -> Column(
              modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text(
                text = "Run offline AI analysis using your loaded local model. All outputs are grounded in retrieved excerpts with source page references.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                DocumentAiAction.entries.forEach { action ->
                  AssistChip(
                    onClick = { onRunAiAction(action) },
                    enabled = document.chunkCount > 0,
                    label = { Text(action.label) },
                    leadingIcon = {
                      Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                      )
                    },
                    modifier = Modifier.testTag("doc_ai_action_${action.name.lowercase()}"),
                  )
                }
              }
              if (document.summaryText.isNotBlank()) {
                Surface(
                  shape = RoundedCornerShape(14.dp),
                  color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Text(
                      text = "Saved Summary",
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                      text = document.summaryText,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              }
            }
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))

        // Bottom Action Bar
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Button(
            onClick = onAskAi,
            enabled = document.status != DocumentProcessingStatus.PASSWORD_PROTECTED,
            modifier = Modifier.testTag("doc_detail_ask_ai_button"),
          ) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Ask AI")
          }
          if (onOpenConversation != null && !conversationTitle.isNullOrBlank()) {
            OutlinedButton(onClick = onOpenConversation) {
              Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Open Chat")
            }
          }
          OutlinedButton(
            onClick = onExportText,
            enabled = document.chunkCount > 0,
            modifier = Modifier.testTag("doc_detail_export_txt_button"),
          ) {
            Text("Export TXT")
          }
          OutlinedButton(
            onClick = onShareSummary,
            enabled = document.chunkCount > 0 || document.summaryText.isNotBlank(),
          ) {
            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Share")
          }
          TextButton(
            onClick = onDelete,
            modifier = Modifier.testTag("doc_detail_delete_button"),
          ) {
            Icon(
              Icons.Outlined.DeleteOutline,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text("Delete", color = MaterialTheme.colorScheme.error)
          }
        }
      }
    }
  }
}

@Composable
private fun DocumentPreviewTab(
  document: DocumentRecord,
  chunks: List<DocumentChunk>,
  hasMoreChunks: Boolean,
  onLoadMore: () -> Unit,
) {
  if (document.format == DocumentFormat.CSV) {
    CsvTablePreview(document = document)
    return
  }

  var pdfPageIndex by remember(document.id) { mutableIntStateOf(0) }
  var renderedPdfBitmap by remember(document.id, pdfPageIndex) { mutableStateOf<Bitmap?>(null) }
  var pdfRenderError by remember(document.id, pdfPageIndex) { mutableStateOf<String?>(null) }

  if (document.format == DocumentFormat.PDF && document.pageCount > 0) {
    LaunchedEffect(document.uriString, pdfPageIndex) {
      val file = DocumentProcessor.resolveFile(document.uriString)
      if (file == null) {
        pdfRenderError = "PDF file is missing on device storage."
        return@LaunchedEffect
      }
      pdfRenderError = null
      PdfDocumentParser.renderPdfPageBitmap(file, pdfPageIndex)
        .onSuccess { bmp -> renderedPdfBitmap = bmp }
        .onFailure { err -> pdfRenderError = err.message }
    }
    DisposableEffect(renderedPdfBitmap) {
      val current = renderedPdfBitmap
      onDispose {
        if (current != null && !current.isRecycled) current.recycle()
      }
    }
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (document.format == DocumentFormat.PDF && document.pageCount > 0 &&
      document.status != DocumentProcessingStatus.PASSWORD_PROTECTED
    ) {
      item(key = "pdf_visual_preview") {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Page ${pdfPageIndex + 1} of ${document.pageCount}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                  onClick = { pdfPageIndex = (pdfPageIndex - 1).coerceAtLeast(0) },
                  enabled = pdfPageIndex > 0,
                ) {
                  Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous PDF page")
                }
                IconButton(
                  onClick = { pdfPageIndex = (pdfPageIndex + 1).coerceAtMost(document.pageCount - 1) },
                  enabled = pdfPageIndex < document.pageCount - 1,
                ) {
                  Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next PDF page")
                }
              }
            }
            when {
              renderedPdfBitmap != null && !renderedPdfBitmap!!.isRecycled -> {
                Image(
                  bitmap = renderedPdfBitmap!!.asImageBitmap(),
                  contentDescription = "PDF page ${pdfPageIndex + 1} preview",
                  contentScale = ContentScale.Fit,
                  modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface),
                )
              }
              pdfRenderError != null -> {
                Text(
                  text = pdfRenderError!!,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.error,
                )
              }
              else -> {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
              }
            }
          }
        }
      }
    }

    if (chunks.isEmpty()) {
      item(key = "no_chunks") {
        Text(
          text = "No extracted text chunks are available for this file yet.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      items(items = chunks, key = { it.id }) { chunk ->
        ChunkCard(chunk = chunk)
      }
      if (hasMoreChunks) {
        item(key = "load_more_chunks") {
          OutlinedButton(
            onClick = onLoadMore,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Load more sections")
          }
        }
      }
    }
  }
}

@Composable
private fun CsvTablePreview(document: DocumentRecord) {
  var rowFilter by remember(document.id) { mutableStateOf("") }
  var offsetRows by remember(document.id) { mutableIntStateOf(0) }
  var pageData by remember(document.id) { mutableStateOf<CsvPageData?>(null) }
  var loadError by remember(document.id) { mutableStateOf<String?>(null) }
  val pageSize = 25

  LaunchedEffect(document.uriString, offsetRows, rowFilter) {
    val file = DocumentProcessor.resolveFile(document.uriString)
    if (file == null) {
      loadError = "CSV file missing from local storage."
      return@LaunchedEffect
    }
    CsvDocumentParser.readPage(file, offsetRows = offsetRows, limitRows = pageSize, filterQuery = rowFilter)
      .onSuccess {
        pageData = it
        loadError = null
      }
      .onFailure { loadError = it.message }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    OutlinedTextField(
      value = rowFilter,
      onValueChange = {
        rowFilter = it
        offsetRows = 0
      },
      placeholder = { Text("Filter CSV rows offline…") },
      leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
      singleLine = true,
      shape = RoundedCornerShape(12.dp),
      modifier = Modifier
        .fillMaxWidth()
        .testTag("csv_row_filter_input"),
    )

    loadError?.let { err ->
      Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }

    val data = pageData
    if (data == null) {
      Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
      }
    } else {
      val horizScroll = rememberScrollState()
      LazyColumn(modifier = Modifier.weight(1f)) {
        item(key = "csv_header") {
          Row(
            modifier = Modifier
              .horizontalScroll(horizScroll)
              .background(MaterialTheme.colorScheme.secondaryContainer)
              .padding(vertical = 8.dp),
          ) {
            data.headers.forEach { h ->
              Text(
                text = h,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                  .width(120.dp)
                  .padding(horizontal = 8.dp),
              )
            }
          }
        }
        items(items = data.rows.indices.toList()) { idx ->
          val row = data.rows[idx]
          Row(
            modifier = Modifier
              .horizontalScroll(horizScroll)
              .background(
                if (idx % 2 == 0) MaterialTheme.colorScheme.surface
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
              )
              .padding(vertical = 7.dp),
          ) {
            data.headers.indices.forEach { col ->
              Text(
                text = row.getOrNull(col).orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                  .width(120.dp)
                  .padding(horizontal = 8.dp),
              )
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedButton(
          onClick = { offsetRows = (offsetRows - pageSize).coerceAtLeast(0) },
          enabled = offsetRows > 0,
        ) {
          Text("Prev")
        }
        Text(
          text = "Rows ${offsetRows + 1}–${offsetRows + data.rows.size} (of ${document.rowCount})",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
          onClick = { offsetRows += pageSize },
          enabled = data.hasMore,
        ) {
          Text("Next")
        }
      }
    }
  }
}

@Composable
private fun DocumentSearchTab(
  query: String,
  results: List<DocumentChunk>,
  onQueryChange: (String) -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    OutlinedTextField(
      value = query,
      onValueChange = onQueryChange,
      placeholder = { Text("Search inside this document…") },
      leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
      singleLine = true,
      shape = RoundedCornerShape(12.dp),
      modifier = Modifier
        .fillMaxWidth()
        .testTag("doc_inner_search_input"),
    )

    if (query.isBlank()) {
      Text(
        text = "Type a keyword or phrase to search every indexed page and section offline.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else if (results.isEmpty()) {
      Text(
        text = "No matches found for \"$query\" in this document.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      Text(
        text = "${results.size} matching section${if (results.size == 1) "" else "s"}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.secondary,
      )
      LazyColumn(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(items = results, key = { it.id }) { chunk ->
          ChunkCard(chunk = chunk)
        }
      }
    }
  }
}

@Composable
private fun ChunkCard(chunk: DocumentChunk) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = chunk.sectionTitle.ifBlank { "Page ${chunk.pageNumber}" },
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.secondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "p.${chunk.pageNumber}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Text(
        text = chunk.content,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

@Composable
private fun StatusBanner(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  text: String,
  isError: Boolean,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 6.dp),
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
