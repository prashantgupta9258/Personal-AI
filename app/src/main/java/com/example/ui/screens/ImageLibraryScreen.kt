package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.util.FormatUtils
import com.example.domain.model.Attachment
import com.example.domain.model.Conversation
import com.example.domain.model.ImageLibraryItem
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.ConversationList
import com.example.ui.components.EmptyState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImageLibraryScreen(
  imageItems: List<ImageLibraryItem>,
  imageConversations: List<Conversation>,
  searchQuery: String,
  visionCacheBytes: Long,
  isRunningOcrForId: String?,
  hasVisionModelLoaded: Boolean,
  onSearchQueryChange: (String) -> Unit,
  onPickGallery: () -> Unit,
  onCaptureCamera: () -> Unit,
  onUploadFromStorage: () -> Unit,
  onClearVisionCache: () -> Unit,
  onOpenImageDetail: (ImageLibraryItem) -> Unit,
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
  val totalImagesBytes = remember(imageItems) { imageItems.sumOf { it.attachment.sizeBytes } }

  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Upload & Storage Summary Card
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Image Library",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "${imageItems.size} image${if (imageItems.size == 1) "" else "s"} · ${FormatUtils.formatBytes(totalImagesBytes)} originals · ${FormatUtils.formatBytes(visionCacheBytes)} cache",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (visionCacheBytes > 0L) {
            IconButton(
              onClick = onClearVisionCache,
              modifier = Modifier.testTag("clear_vision_cache_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.CleaningServices,
                contentDescription = "Clear vision cache",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }

        // Vision Model Status Hint
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = if (hasVisionModelLoaded) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
          } else {
            MaterialTheme.colorScheme.surfaceVariant
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = if (hasVisionModelLoaded) Icons.Outlined.Visibility else Icons.Outlined.DocumentScanner,
              contentDescription = null,
              tint = if (hasVisionModelLoaded) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = if (hasVisionModelLoaded) {
                "Offline Vision + OCR ready. Tap any image to analyze or extract text."
              } else {
                "Offline OCR ready — load Gemma 4 E2B or E4B Instruct in AI Models for direct Vision + Text analysis."
              },
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = onPickGallery,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("images_gallery_button"),
          ) {
            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Gallery")
          }
          OutlinedButton(
            onClick = onCaptureCamera,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("images_camera_button"),
          ) {
            Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Camera")
          }
          OutlinedButton(
            onClick = onUploadFromStorage,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("images_storage_button"),
          ) {
            Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Storage")
          }
        }
      }
    }

    // Search Images & OCR Text
    OutlinedTextField(
      value = searchQuery,
      onValueChange = onSearchQueryChange,
      placeholder = { Text("Search image names, OCR text, or chats…") },
      leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(onClick = { onSearchQueryChange("") }) {
            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
          }
        }
      },
      singleLine = true,
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier
        .fillMaxWidth()
        .testTag("image_library_search_input"),
    )

    if (imageItems.isEmpty() && imageConversations.isEmpty()) {
      EmptyState(
        icon = Icons.Outlined.Image,
        title = if (searchQuery.isNotBlank()) "No matching images" else "No images stored yet",
        description = if (searchQuery.isNotBlank()) {
          "Try another filename or phrase extracted via offline OCR."
        } else {
          "Select JPEG, PNG, or WEBP images from Gallery, capture with Camera, or upload from Storage. Everything stays private and offline."
        },
        actionLabel = if (searchQuery.isBlank()) "Select from Gallery" else "Clear search",
        onAction = {
          if (searchQuery.isBlank()) onPickGallery() else onSearchQueryChange("")
        },
        modifier = Modifier.weight(1f),
      )
    } else {
      Column(
        modifier = Modifier
          .weight(1f)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        if (imageItems.isNotEmpty()) {
          val rows = imageItems.chunked(3)
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { rowItems ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                rowItems.forEach { item ->
                  val att = item.attachment
                  val hasOcr = att.ocrText.isNotBlank()
                  val isScanning = isRunningOcrForId == att.id

                  Surface(
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                      .weight(1f)
                      .aspectRatio(1f)
                      .clip(RoundedCornerShape(14.dp))
                      .clickable { onOpenImageDetail(item) }
                      .testTag("image_library_item_${att.id}"),
                  ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                      AsyncImage(
                        model = att.thumbnailUri ?: att.uriString,
                        contentDescription = att.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                      )
                      if (isScanning) {
                        Box(
                          modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)),
                          contentAlignment = Alignment.Center,
                        ) {
                          CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                      }
                      if (hasOcr || (att.width > 0 && att.height > 0)) {
                        Surface(
                          shape = RoundedCornerShape(6.dp),
                          color = MaterialTheme.colorScheme.primary.copy(alpha = 0.82f),
                          modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp),
                        ) {
                          Text(
                            text = if (hasOcr) "OCR" else "${att.width}×${att.height}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                          )
                        }
                      }
                    }
                  }
                }
                repeat(3 - rowItems.size) {
                  Spacer(modifier = Modifier.weight(1f))
                }
              }
            }
          }
        }

        if (imageConversations.isNotEmpty() && searchQuery.isBlank()) {
          Text(
            text = "Image Conversations (${imageConversations.size})",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          ConversationList(
            conversations = imageConversations,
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

@Composable
fun ImageDetailDialog(
  attachment: Attachment,
  conversationTitle: String?,
  isRunningOcr: Boolean,
  onRunOcr: () -> Unit,
  onCopyOcr: (String) -> Unit,
  onSaveOcrToMemory: (String) -> Unit,
  onAskAiAboutImage: () -> Unit,
  onOpenConversation: (() -> Unit)?,
  onDeleteImage: (() -> Unit)?,
  onDismiss: () -> Unit,
) {
  var showDeleteConfirm by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = attachment.name,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 460.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          modifier = Modifier
            .fillMaxWidth()
            .height(210.dp),
        ) {
          AsyncImage(
            model = attachment.processedUri ?: attachment.uriString,
            contentDescription = attachment.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
              .fillMaxSize()
              .background(MaterialTheme.colorScheme.surfaceVariant),
          )
        }

        // Metadata
        val dimText = if (attachment.width > 0 && attachment.height > 0) {
          " · ${attachment.width}×${attachment.height}"
        } else ""
        Text(
          text = "${attachment.mimeType.substringAfter('/').uppercase()} · ${FormatUtils.formatBytes(attachment.sizeBytes)}$dimText",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (!conversationTitle.isNullOrBlank() && onOpenConversation != null) {
          TextButton(
            onClick = {
              onDismiss()
              onOpenConversation()
            },
            modifier = Modifier.testTag("image_detail_open_chat"),
          ) {
            Text("Conversation: $conversationTitle")
          }
        }

        // Action Buttons
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = onRunOcr,
            enabled = !isRunningOcr,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
              .weight(1f)
              .testTag("image_detail_run_ocr"),
          ) {
            if (isRunningOcr) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
              Spacer(modifier = Modifier.width(6.dp))
              Text("Scanning…")
            } else {
              Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (attachment.ocrText.isNotBlank()) "Re-scan OCR" else "Run OCR")
            }
          }
          Button(
            onClick = {
              onDismiss()
              onAskAiAboutImage()
            },
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
              .weight(1f)
              .testTag("image_detail_ask_ai"),
          ) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Ask AI")
          }
        }

        // OCR Results Section
        if (attachment.ocrText.isNotBlank()) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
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
                  text = "Extracted text (${attachment.ocrLanguage.ifBlank { "Offline OCR" }})",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Row {
                  IconButton(
                    onClick = { onCopyOcr(attachment.ocrText) },
                    modifier = Modifier.testTag("image_detail_copy_ocr"),
                  ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy OCR text", modifier = Modifier.size(18.dp))
                  }
                  IconButton(
                    onClick = { onSaveOcrToMemory(attachment.ocrText) },
                    modifier = Modifier.testTag("image_detail_save_ocr_memory"),
                  ) {
                    Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Save OCR to memory", modifier = Modifier.size(18.dp))
                  }
                }
              }
              SelectionContainer {
                Text(
                  text = attachment.ocrText,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("Close")
      }
    },
    dismissButton = {
      if (onDeleteImage != null) {
        TextButton(
          onClick = { showDeleteConfirm = true },
          colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("image_detail_delete"),
        ) {
          Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Delete")
        }
      }
    },
  )

  if (showDeleteConfirm && onDeleteImage != null) {
    ConfirmDeleteDialog(
      title = "Delete image?",
      message = "Removes \"${attachment.name}\", its cached thumbnail, and saved OCR text from local storage.",
      onDismiss = { showDeleteConfirm = false },
      onConfirm = {
        showDeleteConfirm = false
        onDismiss()
        onDeleteImage()
      },
    )
  }
}
