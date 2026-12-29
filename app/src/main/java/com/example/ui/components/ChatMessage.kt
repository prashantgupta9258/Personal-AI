package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.util.FormatUtils
import com.example.domain.model.Attachment
import com.example.domain.model.AttachmentType
import com.example.domain.model.ChatMessage
import com.example.domain.model.MessageRole
import com.example.domain.model.MessageStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatMessageItem(
  message: ChatMessage,
  showTimestamps: Boolean,
  onCopy: (String) -> Unit,
  onShare: (String) -> Unit,
  onSaveToMemory: (ChatMessage) -> Unit,
  onEditUserMessage: (ChatMessage) -> Unit,
  onDeleteMessage: (ChatMessage) -> Unit,
  onRegenerate: (ChatMessage) -> Unit,
  onStopGeneration: () -> Unit,
  onOpenModels: () -> Unit,
  onOpenImageDetail: (Attachment) -> Unit = {},
  onOpenDocumentDetail: (Attachment) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val isUser = message.role == MessageRole.USER

  if (isUser) {
    Column(
      modifier = modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 6.dp),
      horizontalAlignment = Alignment.End,
    ) {
      if (message.attachments.isNotEmpty()) {
        FlowRow(
          modifier = Modifier
            .padding(bottom = 6.dp)
            .widthIn(max = 300.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          message.attachments.forEach { attachment ->
            MessageAttachmentChip(
              attachment = attachment,
              onClick = {
                if (attachment.type == AttachmentType.IMAGE) onOpenImageDetail(attachment)
                else onOpenDocumentDetail(attachment)
              },
            )
          }
        }
      }

      if (message.content.isNotBlank()) {
        Surface(
          shape = RoundedCornerShape(
            topStart = 20.dp,
            topEnd = 20.dp,
            bottomStart = 20.dp,
            bottomEnd = 6.dp,
          ),
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.widthIn(max = 310.dp),
        ) {
          Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            MarkdownText(
              content = message.content,
              textColor = MaterialTheme.colorScheme.onPrimary,
            )
          }
        }
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
      ) {
        if (showTimestamps) {
          Text(
            text = FormatUtils.formatTimestamp(message.timestamp) + if (message.isEdited) " · edited" else "",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(
          onClick = { onCopy(message.content) },
          modifier = Modifier.testTag("message_copy_${message.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.ContentCopy,
            contentDescription = stringResource(R.string.cd_copy_message),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
          )
        }
        IconButton(
          onClick = { onEditUserMessage(message) },
          modifier = Modifier.testTag("message_edit_${message.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Edit,
            contentDescription = stringResource(R.string.cd_edit_message),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
          )
        }
        IconButton(
          onClick = { onSaveToMemory(message) },
          modifier = Modifier.testTag("message_save_memory_${message.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.BookmarkAdd,
            contentDescription = "Save to memory",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
          )
        }
        IconButton(
          onClick = { onDeleteMessage(message) },
          modifier = Modifier.testTag("message_delete_${message.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = "Delete message",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }
  } else {
    Row(
      modifier = modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 8.dp),
      verticalAlignment = Alignment.Top,
    ) {
      BrandLogo(size = 28.dp, modifier = Modifier.padding(top = 2.dp))
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        when {
          message.status == MessageStatus.ENGINE_NOT_READY -> {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surface,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp),
                  )
                  Text(
                    text = message.content,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                }
                if (!message.errorDetails.isNullOrBlank()) {
                  Text(
                    text = message.errorDetails,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.End,
                ) {
                  TextButton(onClick = onOpenModels) {
                    Text("Open AI Models")
                  }
                }
              }
            }
          }
          message.status == MessageStatus.ERROR -> {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.errorContainer,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = message.errorDetails ?: message.content,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.End,
                ) {
                  TextButton(onClick = { onRegenerate(message) }) {
                    Text("Retry", color = MaterialTheme.colorScheme.onErrorContainer)
                  }
                }
              }
            }
          }
          message.status == MessageStatus.PENDING && message.content.isBlank() -> {
            InferenceTypingDots()
          }
          else -> {
            MarkdownText(
              content = message.content,
              textColor = MaterialTheme.colorScheme.onSurface,
              isStreaming = message.status == MessageStatus.PENDING,
            )
            if (message.status == MessageStatus.STOPPED) {
              Text(
                text = "Generation stopped",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
              )
            }
          }
        }

        Spacer(modifier = Modifier.height(2.dp))
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.Start,
        ) {
          if (showTimestamps) {
            Text(
              text = FormatUtils.formatTimestamp(message.timestamp),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(4.dp))
          }
          val copyPayload = message.errorDetails?.let { "${message.content}\n\n$it" } ?: message.content
          IconButton(
            onClick = { onCopy(copyPayload) },
            modifier = Modifier.testTag("assistant_copy_${message.id}"),
          ) {
            Icon(
              imageVector = Icons.Outlined.ContentCopy,
              contentDescription = stringResource(R.string.cd_copy_message),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(16.dp),
            )
          }
          if (message.content.isNotBlank() && message.status != MessageStatus.ENGINE_NOT_READY) {
            IconButton(
              onClick = { onShare(copyPayload) },
              modifier = Modifier.testTag("assistant_share_${message.id}"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Share,
                contentDescription = "Share response",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
              )
            }
            IconButton(
              onClick = { onSaveToMemory(message) },
              modifier = Modifier.testTag("assistant_memory_${message.id}"),
            ) {
              Icon(
                imageVector = Icons.Outlined.BookmarkAdd,
                contentDescription = "Save to memory",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
              )
            }
          }
          IconButton(
            onClick = { onRegenerate(message) },
            modifier = Modifier.testTag("assistant_regen_${message.id}"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Refresh,
              contentDescription = stringResource(R.string.cd_regenerate_response),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(16.dp),
            )
          }
          if (message.status == MessageStatus.PENDING) {
            IconButton(
              onClick = onStopGeneration,
              modifier = Modifier.testTag("assistant_stop_${message.id}"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Stop,
                contentDescription = stringResource(R.string.cd_stop_generation),
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp),
              )
            }
          } else {
            IconButton(
              onClick = { onDeleteMessage(message) },
              modifier = Modifier.testTag("assistant_delete_${message.id}"),
            ) {
              Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = "Delete message",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
              )
            }
          }
        }
      }
    }
  }
}

/**
 * Shown strictly while real LiteRT-LM inference is active and awaiting its first token.
 */
@Composable
private fun InferenceTypingDots() {
  val transition = rememberInfiniteTransition(label = "inference_dots")
  val a1 by transition.animateFloat(
    initialValue = 0.25f, targetValue = 1f,
    animationSpec = infiniteRepeatable(tween(550, easing = LinearEasing), RepeatMode.Reverse),
    label = "dot1",
  )
  val a2 by transition.animateFloat(
    initialValue = 0.25f, targetValue = 1f,
    animationSpec = infiniteRepeatable(tween(550, delayMillis = 160, easing = LinearEasing), RepeatMode.Reverse),
    label = "dot2",
  )
  val a3 by transition.animateFloat(
    initialValue = 0.25f, targetValue = 1f,
    animationSpec = infiniteRepeatable(tween(550, delayMillis = 320, easing = LinearEasing), RepeatMode.Reverse),
    label = "dot3",
  )

  Row(
    modifier = Modifier.padding(vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    listOf(a1, a2, a3).forEach { alpha ->
      Box(
        modifier = Modifier
          .size(8.dp)
          .alpha(alpha)
          .clip(CircleShape)
          .background(MaterialTheme.colorScheme.secondary),
      )
    }
  }
}

@Composable
private fun MessageAttachmentChip(
  attachment: Attachment,
  onClick: () -> Unit = {},
) {
  if (attachment.type == AttachmentType.IMAGE) {
    Box(
      modifier = Modifier
        .size(112.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant)
        .clickable(onClick = onClick)
        .testTag("chat_image_${attachment.id}"),
    ) {
      AsyncImage(
        model = attachment.thumbnailUri ?: attachment.uriString,
        contentDescription = attachment.name,
        contentScale = ContentScale.Crop,
        modifier = Modifier.matchParentSize(),
      )
      if (attachment.ocrText.isNotBlank()) {
        Surface(
          shape = RoundedCornerShape(6.dp),
          color = MaterialTheme.colorScheme.primary.copy(alpha = 0.84f),
          modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(5.dp),
        ) {
          Text(
            text = "OCR",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
          )
        }
      }
    }
  } else {
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = MaterialTheme.colorScheme.surfaceVariant,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      modifier = Modifier
        .clip(RoundedCornerShape(12.dp))
        .clickable(onClick = onClick)
        .testTag("chat_document_${attachment.id}"),
    ) {
      Row(
        modifier = Modifier
          .widthIn(max = 220.dp)
          .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Outlined.Description,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.secondary,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column {
          Text(
            text = attachment.name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${attachment.name.substringAfterLast('.', "DOC").uppercase()} · ${FormatUtils.formatBytes(attachment.sizeBytes)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}
