package com.example.data.ai

import com.example.domain.model.ChatMessage
import com.example.domain.model.MessageRole
import com.example.domain.model.MessageStatus

data class ContextBuildResult(
  val formattedPrompt: String,
  val includedMessages: List<ChatMessage>,
  val omittedMessageCount: Int,
  val estimatedPromptTokens: Int,
  val requiresReplay: Boolean,
)

/**
 * Manages conversation context window budgets safely on-device.
 * Keeps the most recent messages fitting inside `contextWindowTokens - reservedOutputTokens`
 * and reports exactly how many older messages were excluded.
 */
object ConversationContextManager {
  // Conservative average of ~3.8 chars per token for mixed English / code text
  private const val CHARS_PER_TOKEN = 3.8f
  private const val MIN_PROMPT_BUDGET = 256

  fun estimateTokens(text: String): Int {
    if (text.isBlank()) return 0
    return (text.length / CHARS_PER_TOKEN).toInt().coerceAtLeast(1)
  }

  fun buildPrompt(
    history: List<ChatMessage>,
    latestUserPrompt: String,
    contextWindowTokens: Int,
    reservedOutputTokens: Int,
    systemPromptTokens: Int = 0,
    extraContextTokens: Int = 0,
  ): ContextBuildResult {
    val usableHistory = history.filter {
      (it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT) &&
        it.status != MessageStatus.ENGINE_NOT_READY &&
        it.status != MessageStatus.ERROR &&
        it.content.isNotBlank()
    }

    // Exclude the trailing duplicate copy of latestUserPrompt if already persisted in Room
    val priorMessages = if (
      usableHistory.lastOrNull()?.role == MessageRole.USER &&
      usableHistory.lastOrNull()?.content?.trim() == latestUserPrompt.trim()
    ) {
      usableHistory.dropLast(1)
    } else {
      usableHistory
    }

    val promptBudget = (contextWindowTokens - reservedOutputTokens - systemPromptTokens - extraContextTokens)
      .coerceAtLeast(MIN_PROMPT_BUDGET)
    val latestTokens = estimateTokens(latestUserPrompt) + 16

    val kept = mutableListOf<ChatMessage>()
    var usedTokens = latestTokens

    for (msg in priorMessages.asReversed()) {
      val msgTokens = estimateTokens(msg.content) + 10
      if (usedTokens + msgTokens > promptBudget) break
      kept.add(msg)
      usedTokens += msgTokens
    }
    kept.reverse()

    val omitted = (priorMessages.size - kept.size).coerceAtLeast(0)
    val requiresReplay = kept.isNotEmpty() && omitted > 0

    // Do NOT end with "Assistant:" because LiteRT-LM already wraps sendMessageAsync()
    // inside the model's native user/assistant chat template.
    val formatted = if (kept.isEmpty()) {
      latestUserPrompt
    } else {
      buildString {
        append("Earlier messages in this chat:\n")
        kept.forEach { msg ->
          val roleLabel = if (msg.role == MessageRole.USER) "User" else "Assistant"
          append("$roleLabel: ${msg.content.trim()}\n")
        }
        append("\nCurrent request:\n${latestUserPrompt.trim()}")
      }
    }

    return ContextBuildResult(
      formattedPrompt = formatted,
      includedMessages = kept,
      omittedMessageCount = omitted,
      estimatedPromptTokens = usedTokens,
      requiresReplay = requiresReplay,
    )
  }

  /**
   * Determines the prompt text sent to the LLM.
   * Replays formatted history when older turns were trimmed OR when the engine
   * created a fresh Conversation session (e.g. after reopening a chat, editing,
   * regenerating, or changing memory/sampler settings).
   */
  fun resolveEffectivePrompt(
    contextResult: ContextBuildResult,
    latestUserPrompt: String,
    needsFreshSession: Boolean,
  ): String {
    val shouldReplay = contextResult.requiresReplay ||
      (needsFreshSession && contextResult.includedMessages.isNotEmpty())
    return if (shouldReplay) contextResult.formattedPrompt else latestUserPrompt
  }
}
