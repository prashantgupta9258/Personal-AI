package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.ai.LocalEngineRegistry
import com.example.data.connectivity.ConnectivityStatus
import com.example.domain.model.Attachment
import com.example.domain.model.AttachmentType
import com.example.domain.model.ChatMessage
import com.example.domain.model.DocumentProcessingProgress
import com.example.domain.model.EngineStatus
import com.example.ui.components.ChatInput
import com.example.ui.components.ChatWindow

@Composable
fun ChatScreen(
  messages: List<ChatMessage>,
  hasOlderMessages: Boolean,
  olderRemainingCount: Int,
  draftInput: String,
  pendingAttachments: List<Attachment>,
  connectivity: ConnectivityStatus,
  engineStatus: EngineStatus,
  isGenerating: Boolean,
  streamingSpeedTps: Float,
  omittedHistoryCount: Int,
  sendWithEnter: Boolean,
  showTimestamps: Boolean,
  onDraftChange: (String) -> Unit,
  onSend: () -> Unit,
  onStop: () -> Unit,
  onLoadOlder: () -> Unit,
  onCopyMessage: (String) -> Unit,
  onShareMessage: (String) -> Unit,
  onSaveToMemory: (ChatMessage) -> Unit,
  onEditUserMessage: (ChatMessage) -> Unit,
  onDeleteMessage: (ChatMessage) -> Unit,
  onRegenerateMessage: (ChatMessage) -> Unit,
  onOpenModels: () -> Unit,
  onOpenAttachmentMenu: () -> Unit,
  onPickImage: () -> Unit,
  onCaptureCamera: () -> Unit = {},
  onPickDocument: () -> Unit,
  onRemoveAttachment: (String) -> Unit,
  onClearAllAttachments: () -> Unit = {},
  onOpenImageDetail: (Attachment) -> Unit = {},
  onOpenDocumentDetail: (Attachment) -> Unit = {},
  documentProcessingProgress: DocumentProcessingProgress? = null,
  onCancelDocumentProcessing: () -> Unit = {},
  lastCitedSources: String? = null,
  modifier: Modifier = Modifier,
) {
  val hasLoadedModel = engineStatus.loadedModelId != null
  val hasPendingImages = pendingAttachments.any { it.type == AttachmentType.IMAGE }

  Column(modifier = modifier.fillMaxSize()) {
    AnimatedVisibility(visible = !connectivity.isOnline) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(MaterialTheme.colorScheme.surfaceVariant)
          .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Outlined.WifiOff,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = when {
            hasLoadedModel -> "Offline · ${engineStatus.activeModelName} running locally on ${engineStatus.activeBackend}."
            engineStatus.isDownloaded -> "Offline · Load your downloaded model in AI Models to chat locally."
            else -> "Offline · No local model downloaded yet. Connect once to download."
          },
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    AnimatedVisibility(visible = isGenerating || omittedHistoryCount > 0) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
          .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (isGenerating) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Outlined.Speed,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = if (streamingSpeedTps > 0f) {
                "Generating locally · ${"%.1f".format(streamingSpeedTps)} tok/s"
              } else {
                "Starting local inference…"
              },
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
          }
        }
        if (omittedHistoryCount > 0) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Outlined.History,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = "$omittedHistoryCount older msg${if (omittedHistoryCount == 1) "" else "s"} trimmed",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
          }
        }
      }
    }

    AnimatedVisibility(visible = hasPendingImages && !engineStatus.loadedSupportsVision) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(MaterialTheme.colorScheme.surfaceVariant)
          .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Outlined.VisibilityOff,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        val modelSupportsVision = LocalEngineRegistry.findById(engineStatus.activeModelId).supportsVision
        Text(
          text = when {
            hasLoadedModel && modelSupportsVision ->
              "${engineStatus.activeModelName} Vision activates automatically when you send — offline OCR is also ready."
            hasLoadedModel ->
              "${engineStatus.activeModelName} is text-only — images are read using offline OCR."
            else ->
              "Download Gemma 4 E2B Instruct in AI Models for Vision + Text, or tap any image to run offline OCR."
          },
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onOpenModels) {
          Text("Models", style = MaterialTheme.typography.labelSmall)
        }
      }
    }

    AnimatedVisibility(visible = !lastCitedSources.isNullOrBlank()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f))
          .padding(horizontal = 16.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Sources grounded: ${lastCitedSources.orEmpty()}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSecondaryContainer,
          maxLines = 1,
        )
      }
    }

    ChatWindow(
      messages = messages,
      hasOlderMessages = hasOlderMessages,
      olderRemainingCount = olderRemainingCount,
      showTimestamps = showTimestamps,
      onLoadOlder = onLoadOlder,
      onCopyMessage = onCopyMessage,
      onShareMessage = onShareMessage,
      onSaveToMemory = onSaveToMemory,
      onEditUserMessage = onEditUserMessage,
      onDeleteMessage = onDeleteMessage,
      onRegenerateMessage = onRegenerateMessage,
      onStopGeneration = onStop,
      onOpenModels = onOpenModels,
      onOpenImageDetail = onOpenImageDetail,
      onOpenDocumentDetail = onOpenDocumentDetail,
      modifier = Modifier.weight(1f),
    )

    ChatInput(
      value = draftInput,
      onValueChange = onDraftChange,
      attachments = pendingAttachments,
      isGenerating = isGenerating,
      sendWithEnter = sendWithEnter,
      onSend = onSend,
      onStop = onStop,
      onOpenAttachmentMenu = onOpenAttachmentMenu,
      onPickImage = onPickImage,
      onCaptureCamera = onCaptureCamera,
      onPickDocument = onPickDocument,
      onRemoveAttachment = onRemoveAttachment,
      onClearAllAttachments = onClearAllAttachments,
      documentProcessingProgress = documentProcessingProgress,
      onCancelDocumentProcessing = onCancelDocumentProcessing,
    )
  }
}
