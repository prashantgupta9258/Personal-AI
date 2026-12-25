package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.School
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.connectivity.ConnectivityStatus
import com.example.data.util.FormatUtils
import com.example.domain.model.Attachment
import com.example.domain.model.DocumentProcessingProgress
import com.example.domain.model.ModelDownloadInfo
import com.example.domain.model.ModelInstallStatus
import com.example.ui.components.BrandLogo
import com.example.ui.components.ChatInput
import com.example.ui.components.ConnectivityBadge
import com.example.ui.components.PromptCard

private data class HomePromptItem(
  val id: String,
  val icon: ImageVector,
  val title: String,
  val subtitle: String,
  val promptTemplate: String,
)

private val homePrompts = listOf(
  HomePromptItem(
    id = "explain",
    icon = Icons.Outlined.School,
    title = "Explain a topic",
    subtitle = "Break down complex ideas clearly",
    promptTemplate = "Explain this concept in simple terms with a practical example: ",
  ),
  HomePromptItem(
    id = "email",
    icon = Icons.Outlined.Email,
    title = "Write an email",
    subtitle = "Draft polite, clear replies",
    promptTemplate = "Write a concise, professional email about: ",
  ),
  HomePromptItem(
    id = "document",
    icon = Icons.Outlined.Description,
    title = "Analyze a document",
    subtitle = "Summarize notes or PDFs",
    promptTemplate = "Summarize the key points and action items from the attached document.",
  ),
  HomePromptItem(
    id = "image",
    icon = Icons.Outlined.Image,
    title = "Understand an image",
    subtitle = "Describe photos & screenshots",
    promptTemplate = "Describe what is shown in the attached image and highlight important details.",
  ),
  HomePromptItem(
    id = "coding",
    icon = Icons.Outlined.Code,
    title = "Help with coding",
    subtitle = "Debug, review, or write code",
    promptTemplate = "Help me write and explain clean Kotlin code for: ",
  ),
  HomePromptItem(
    id = "anything",
    icon = Icons.Outlined.AutoAwesome,
    title = "Ask anything",
    subtitle = "Plan, brainstorm, or explore",
    promptTemplate = "Help me brainstorm ideas for: ",
  ),
)

@Composable
fun HomeScreen(
  draftInput: String,
  pendingAttachments: List<Attachment>,
  connectivity: ConnectivityStatus,
  isGenerating: Boolean,
  sendWithEnter: Boolean,
  onDraftChange: (String) -> Unit,
  onPromptSelected: (String) -> Unit,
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
  starterModelName: String = "Gemma 4 E2B Instruct",
  starterDownloadInfo: ModelDownloadInfo? = null,
  onPauseStarterDownload: () -> Unit = {},
  onResumeStarterDownload: () -> Unit = {},
  onOpenModels: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var visible by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { visible = true }

  Column(modifier = modifier.fillMaxSize()) {
    BoxWithConstraints(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .verticalScroll(rememberScrollState()),
      contentAlignment = Alignment.Center,
    ) {
      val columns = if (maxWidth >= 600.dp) 3 else 2

      androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 12 }),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp)
            .padding(horizontal = 20.dp, vertical = 24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          BrandLogo(size = 56.dp)
          Spacer(modifier = Modifier.height(16.dp))
          Text(
            text = stringResource(R.string.home_greeting),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
          )
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = stringResource(R.string.home_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 460.dp),
          )
          Spacer(modifier = Modifier.height(12.dp))
          ConnectivityBadge(connectivity = connectivity)

          val dlState = starterDownloadInfo?.state
          val showStarterCard = starterDownloadInfo != null && (
            dlState == ModelInstallStatus.DOWNLOADING ||
              dlState == ModelInstallStatus.VERIFYING ||
              dlState == ModelInstallStatus.FAILED ||
              (dlState == ModelInstallStatus.PAUSED && starterDownloadInfo.downloadedBytes > 0L)
            )
          if (showStarterCard && starterDownloadInfo != null) {
            Spacer(modifier = Modifier.height(16.dp))
            HomeStarterDownloadCard(
              modelName = starterModelName,
              info = starterDownloadInfo,
              onPause = onPauseStarterDownload,
              onResume = onResumeStarterDownload,
              onOpenModels = onOpenModels,
            )
          }

          Spacer(modifier = Modifier.height(24.dp))

          // Suggested Prompt Grid (2 columns on phones, 3 on tablets)
          val rows = homePrompts.chunked(columns)
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            rows.forEach { rowItems ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                rowItems.forEach { item ->
                  PromptCard(
                    icon = item.icon,
                    title = item.title,
                    subtitle = item.subtitle,
                    onClick = { onPromptSelected(item.promptTemplate) },
                    modifier = Modifier.weight(1f),
                    testTag = "prompt_card_${item.id}",
                  )
                }
                repeat(columns - rowItems.size) {
                  Spacer(modifier = Modifier.weight(1f))
                }
              }
            }
          }
        }
      }
    }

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

@Composable
private fun HomeStarterDownloadCard(
  modelName: String,
  info: ModelDownloadInfo,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onOpenModels: () -> Unit,
) {
  val isDownloading = info.state == ModelInstallStatus.DOWNLOADING
  val isVerifying = info.state == ModelInstallStatus.VERIFYING
  val isPaused = info.state == ModelInstallStatus.PAUSED
  val isFailed = info.state == ModelInstallStatus.FAILED
  val percent = (info.progressFraction * 100f).toInt().coerceIn(0, 100)

  val headline = when {
    isDownloading -> "Downloading $modelName ($percent%)"
    isVerifying -> "Verifying $modelName…"
    isPaused -> "$modelName download paused ($percent%)"
    isFailed -> "$modelName download paused"
    else -> modelName
  }

  val detail = buildString {
    append(FormatUtils.formatBytes(info.downloadedBytes))
    if (info.totalBytes > 0L) {
      append(" / ").append(FormatUtils.formatBytes(info.totalBytes))
    }
    if (isDownloading && info.speedBytesPerSec > 0L) {
      append(" · ").append(FormatUtils.formatBytes(info.speedBytesPerSec)).append("/s")
    } else if (!info.errorMessage.isNullOrBlank() && (isFailed || isPaused)) {
      append(" · ").append(info.errorMessage)
    }
  }

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("home_starter_download_card"),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = headline,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = detail,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          if (isDownloading) {
            TextButton(
              onClick = onPause,
              modifier = Modifier.testTag("home_starter_pause_button"),
            ) {
              Text("Pause")
            }
          } else if (isPaused || isFailed) {
            TextButton(
              onClick = onResume,
              modifier = Modifier.testTag("home_starter_resume_button"),
            ) {
              Text("Resume")
            }
          }
          TextButton(
            onClick = onOpenModels,
            modifier = Modifier.testTag("home_starter_models_button"),
          ) {
            Text("Models")
          }
        }
      }
      if (isVerifying) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
      } else {
        LinearProgressIndicator(
          progress = { info.progressFraction },
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }
}
