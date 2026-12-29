package com.example

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import com.example.domain.model.ChatMessage
import com.example.domain.model.MessageRole
import com.example.domain.model.MessageStatus
import com.example.ui.components.ChatWindow
import com.example.ui.theme.PersonalAiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatStreamingScrollTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun userCanScrollUpAndDownFreelyWhileAiIsStreaming() {
    val initialHistory = (1..12).map { index ->
      ChatMessage(
        id = "msg_$index",
        conversationId = "conv_1",
        role = if (index % 2 == 1) MessageRole.USER else MessageRole.ASSISTANT,
        content = if (index == 1) {
          "FIRST_TOP_PROMPT_MARKER"
        } else {
          "Historical message number $index with enough lines to fill the screen.\nLine 2 of message $index."
        },
        timestamp = index * 1000L,
        status = MessageStatus.SENT,
      )
    }

    val streamingParagraphs = (1..25).joinToString("\n\n") { "Streaming paragraph $it: detailed explanation content." }
    var uiMessages by mutableStateOf(
      initialHistory + ChatMessage(
        id = "streaming_ai",
        conversationId = "conv_1",
        role = MessageRole.ASSISTANT,
        content = streamingParagraphs,
        timestamp = 99_000L,
        status = MessageStatus.PENDING,
      )
    )

    composeTestRule.setContent {
      PersonalAiTheme {
        ChatWindow(
          messages = uiMessages,
          hasOlderMessages = false,
          olderRemainingCount = 0,
          showTimestamps = false,
          onLoadOlder = {},
          onCopyMessage = {},
          onShareMessage = {},
          onSaveToMemory = {},
          onEditUserMessage = {},
          onDeleteMessage = {},
          onRegenerateMessage = {},
          onStopGeneration = {},
          onOpenModels = {},
          modifier = Modifier.fillMaxSize(),
        )
      }
    }

    composeTestRule.waitForIdle()

    // User swipes down on the list to scroll UP while AI is actively streaming (PENDING)
    composeTestRule.onNodeWithTag("chat_messages_list").performTouchInput {
      swipeDown(startY = top + 80f, endY = bottom - 80f, durationMillis = 180L)
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("chat_messages_list").performTouchInput {
      swipeDown(startY = top + 80f, endY = bottom - 80f, durationMillis = 180L)
    }
    composeTestRule.waitForIdle()

    // Scroll-to-bottom FAB must appear because the user scrolled up from the bottom
    composeTestRule.onNodeWithTag("scroll_to_bottom_button").assertIsDisplayed()

    // New tokens arrive while the user is scrolled up reading earlier content
    uiMessages = uiMessages.dropLast(1) + uiMessages.last().copy(
      content = streamingParagraphs + "\n\nStreaming paragraph 26: newly arrived token chunk!"
    )
    composeTestRule.waitForIdle()

    // Viewport must NOT snap back down on new token updates — user stays where they scrolled
    composeTestRule.onNodeWithTag("scroll_to_bottom_button").assertIsDisplayed()

    // User can also scroll partway DOWN without snapping back to the top of the long AI message
    composeTestRule.onNodeWithTag("chat_messages_list").performTouchInput {
      swipeUp(startY = bottom - 120f, endY = centerY, durationMillis = 150L)
    }
    composeTestRule.waitForIdle()

    // More tokens arrive
    uiMessages = uiMessages.dropLast(1) + uiMessages.last().copy(
      content = streamingParagraphs + "\n\nStreaming paragraph 26: newly arrived token chunk!\n\nStreaming paragraph 27: more output!"
    )
    composeTestRule.waitForIdle()

    // Tapping scroll-to-bottom FAB re-enables auto-follow and returns to the bottom
    composeTestRule.onNodeWithTag("scroll_to_bottom_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Streaming paragraph 27: more output!", substring = true).assertIsDisplayed()
  }
}
