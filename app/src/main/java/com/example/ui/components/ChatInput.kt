package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.util.FormatUtils
import com.example.domain.model.Attachment
import com.example.domain.model.AttachmentType
import com.example.domain.model.DocumentProcessingProgress

@Composable
fun ChatInput(
  value: String,
  onValueChange: (String) -> Unit,
  attachments: List<Attachment>,
  isGenerating: Boolean,
  sendWithEnter: Boolean,
  placeholder: String = "Message Personal AI…",
  onSend: () -> Unit,
  onStop: () -> Unit,
  onOpenAttachmentMenu: () -> Unit,
  onPickImage: () -> Unit,
  onCaptureCamera: () -> Unit = {},
  onPickDocument: () -> Unit,
  onRemoveAttachment: (String) -> Unit,
  onClearAllAttachments: () -> Unit = {},
  documentProcessingProgress: DocumentProcessingProgress? = null,
  onCancelDocumentProcessing: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val canSend = value.isNotBlank() || attachments.isNotEmpty()

  Column(
    modifier = modifier
      .fillMaxWidth()
      .background(MaterialTheme.colorScheme.background)
      .navigationBarsPadding()
      .imePadding()
      .padding(horizontal = 14.dp, vertical = 10.dp),
  ) {
    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(26.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      tonalElevation = 1.dp,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 6.dp, vertical = 6.dp),
      ) {
        // Live document processing indicator with Cancel
        AnimatedVisibility(visible = documentProcessingProgress != null) {
          documentProcessingProgress?.let { prog ->
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "${prog.fileName} · ${prog.stage}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.secondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                TextButton(
                  onClick = onCancelDocumentProcessing,
                  modifier = Modifier.testTag("chat_input_cancel_doc_button"),
                ) {
                  Text("Cancel", style = MaterialTheme.typography.labelSmall)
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

        // Horizontal Attachment Preview Strip with Clear-all control
        AnimatedVisibility(visible = attachments.isNotEmpty()) {
          Column(modifier = Modifier.fillMaxWidth()) {
            if (attachments.size > 1) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(start = 12.dp, end = 6.dp, top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "${attachments.size} attached",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                  onClick = onClearAllAttachments,
                  modifier = Modifier.testTag("clear_all_attachments_button"),
                ) {
                  Text("Remove all", style = MaterialTheme.typography.labelSmall)
                }
              }
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              attachments.forEach { attachment ->
                PendingAttachmentPreview(
                  attachment = attachment,
                  onRemove = { onRemoveAttachment(attachment.id) },
                )
              }
            }
          }
        }

        // Multiline Input Field with Enter-to-send & Shift+Enter newline
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
          if (value.isEmpty()) {
            Text(
              text = placeholder,
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = MaterialTheme.typography.bodyLarge.copy(
              color = MaterialTheme.colorScheme.onSurface,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
            maxLines = 6,
            keyboardOptions = KeyboardOptions(
              capitalization = KeyboardCapitalization.Sentences,
              imeAction = if (sendWithEnter) ImeAction.Send else ImeAction.Default,
            ),
            keyboardActions = KeyboardActions(
              onSend = {
                if (canSend && !isGenerating) onSend()
              }
            ),
            modifier = Modifier
              .fillMaxWidth()
              .onPreviewKeyEvent { event ->
                if (
                  sendWithEnter &&
                  event.type == KeyEventType.KeyDown &&
                  event.key == Key.Enter
                ) {
                  if (event.isShiftPressed) {
                    false // allow newline on Shift + Enter
                  } else if (canSend && !isGenerating) {
                    onSend()
                    true
                  } else {
                    true
                  }
                } else {
                  false
                }
              }
              .testTag("chat_input_field"),
          )
        }

        // Bottom Action Row: Attachments + Quick Image/Doc Shortcuts + Send/Stop
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = onOpenAttachmentMenu,
              modifier = Modifier.testTag("input_attachment_menu_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.cd_add_attachment),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
              )
            }
            IconButton(
              onClick = onPickImage,
              modifier = Modifier.testTag("input_image_picker_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Image,
                contentDescription = stringResource(R.string.cd_pick_image),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
            }
            IconButton(
              onClick = onCaptureCamera,
              modifier = Modifier.testTag("input_camera_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.CameraAlt,
                contentDescription = "Capture photo with camera",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
            }
            IconButton(
              onClick = onPickDocument,
              modifier = Modifier.testTag("input_document_picker_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Description,
                contentDescription = stringResource(R.string.cd_pick_document),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
            }
          }

          if (isGenerating) {
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.error)
                .clickable(onClick = onStop)
                .testTag("input_stop_button"),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Rounded.Stop,
                contentDescription = stringResource(R.string.cd_stop_generation),
                tint = MaterialTheme.colorScheme.onError,
                modifier = Modifier.size(20.dp),
              )
            }
          } else {
            val buttonBg = if (canSend) {
              MaterialTheme.colorScheme.primary
            } else {
              MaterialTheme.colorScheme.surfaceVariant
            }
            val iconTint = if (canSend) {
              MaterialTheme.colorScheme.onPrimary
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            }
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(40.dp)
                .clip(CircleShape)
                .background(buttonBg)
                .clickable(enabled = canSend, onClick = onSend)
                .testTag("input_send_button"),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.Send,
                contentDescription = stringResource(R.string.cd_send_message),
                tint = iconTint,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PendingAttachmentPreview(
  attachment: Attachment,
  onRemove: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceVariant,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
  ) {
    Row(
      modifier = Modifier
        .widthIn(max = 200.dp)
        .padding(start = 6.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (attachment.type == AttachmentType.IMAGE) {
        AsyncImage(
          model = attachment.thumbnailUri ?: attachment.uriString,
          contentDescription = attachment.name,
          contentScale = ContentScale.Crop,
          modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp)),
        )
      } else {
        Box(
          modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Outlined.Description,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      Spacer(modifier = Modifier.width(8.dp))
      Column(modifier = Modifier.weight(1f, fill = false)) {
        Text(
          text = attachment.name,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = FormatUtils.formatBytes(attachment.sizeBytes),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
        )
      }

      IconButton(
        onClick = onRemove,
        modifier = Modifier.testTag("remove_attachment_${attachment.id}"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = stringResource(R.string.cd_remove_attachment),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(16.dp),
        )
      }
    }
  }
}
