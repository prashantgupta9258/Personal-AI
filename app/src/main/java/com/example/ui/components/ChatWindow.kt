package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.Attachment
import com.example.domain.model.ChatMessage
import com.example.domain.model.MessageStatus
import kotlinx.coroutines.launch

@Composable
fun ChatWindow(
  messages: List<ChatMessage>,
  hasOlderMessages: Boolean,
  olderRemainingCount: Int,
  showTimestamps: Boolean,
  onLoadOlder: () -> Unit,
  onCopyMessage: (String) -> Unit,
  onShareMessage: (String) -> Unit,
  onSaveToMemory: (ChatMessage) -> Unit,
  onEditUserMessage: (ChatMessage) -> Unit,
  onDeleteMessage: (ChatMessage) -> Unit,
  onRegenerateMessage: (ChatMessage) -> Unit,
  onStopGeneration: () -> Unit,
  onOpenModels: () -> Unit,
  onOpenImageDetail: (Attachment) -> Unit = {},
  onOpenDocumentDetail: (Attachment) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val listState = rememberLazyListState()
  val scope = rememberCoroutineScope()

  val showScrollToBottom by remember {
    derivedStateOf {
      val layoutInfo = listState.layoutInfo
      val total = layoutInfo.totalItemsCount
      val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
      total > 0 && lastVisible < total - 1
    }
  }

  val lastMessage = messages.lastOrNull()
  val lastMessageId = lastMessage?.id
  val lastMessageLength = lastMessage?.content?.length ?: 0

  val isNearBottom by remember {
    derivedStateOf {
      val layoutInfo = listState.layoutInfo
      val total = layoutInfo.totalItemsCount
      val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
      total == 0 || lastVisible >= total - 2
    }
  }

  val lastItemIndex = if (hasOlderMessages) messages.size else messages.lastIndex

  LaunchedEffect(lastMessageId) {
    if (messages.isNotEmpty()) {
      listState.animateScrollToItem(lastItemIndex)
    }
  }

  LaunchedEffect(lastMessageLength) {
    if (messages.isNotEmpty() && isNearBottom && lastMessage?.status == MessageStatus.PENDING) {
      listState.scrollToItem(lastItemIndex)
    }
  }

  Box(modifier = modifier.fillMaxSize()) {
    if (messages.isEmpty()) {
      EmptyState(
        icon = Icons.Outlined.ChatBubbleOutline,
        title = "Start this conversation",
        description = "Send a message or attach an image or document below. Everything is stored locally on your device.",
        modifier = Modifier.align(Alignment.Center),
      )
    } else {
      LazyColumn(
        state = listState,
        modifier = Modifier
          .fillMaxSize()
          .testTag("chat_messages_list"),
        contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp),
      ) {
        if (hasOlderMessages) {
          item(key = "load_older_header") {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
              contentAlignment = Alignment.Center,
            ) {
              OutlinedButton(
                onClick = onLoadOlder,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("load_older_messages_button"),
              ) {
                Text("Load older messages ($olderRemainingCount left)")
              }
            }
          }
        }
        items(
          items = messages,
          key = { it.id },
        ) { message ->
          ChatMessageItem(
            message = message,
            showTimestamps = showTimestamps,
            onCopy = onCopyMessage,
            onShare = onShareMessage,
            onSaveToMemory = onSaveToMemory,
            onEditUserMessage = onEditUserMessage,
            onDeleteMessage = onDeleteMessage,
            onRegenerate = onRegenerateMessage,
            onStopGeneration = onStopGeneration,
            onOpenModels = onOpenModels,
            onOpenImageDetail = onOpenImageDetail,
            onOpenDocumentDetail = onOpenDocumentDetail,
          )
        }
      }
    }

    AnimatedVisibility(
      visible = showScrollToBottom,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = 12.dp),
    ) {
      SmallFloatingActionButton(
        onClick = {
          scope.launch {
            if (messages.isNotEmpty()) {
              listState.animateScrollToItem(lastItemIndex)
            }
          }
        },
        shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 3.dp),
        modifier = Modifier.testTag("scroll_to_bottom_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.KeyboardArrowDown,
          contentDescription = stringResource(R.string.cd_scroll_bottom),
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}
