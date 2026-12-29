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
  val rollingFactsSummary: String = "",
)

/**
 * Manages conversation context window budgets safely on-device.
 * Keeps the most recent messages fitting inside `contextWindowTokens - reservedOutputTokens`,
 * compacts older assistant turns, and retains a lightweight rolling summary of user-provided
 * facts from dropped turns so the assistant doesn't repeatedly ask for already-given information.
 */
object ConversationContextManager {
  // Conservative average of ~3.8 chars per token for mixed English / code text
  private const val CHARS_PER_TOKEN = 3.8f
  private const val MIN_PROMPT_BUDGET = 256

  private val FACT_SIGNAL_REGEX = Regex(
    """\b(my name is|i am|i'm|mera naam|meri age|mera target|main|we have|use|given|assume|language|in c|in python|in java|in kotlin|budget|deadline|target|prefer|always|never|remember|don't forget|yaad rakhna|hamesha|kabhi nahi|up board|upmsp|cbse|icse|mp board|bihar board|rbse|class\s*\d+|10th|12th|syllabus|exam|subject|chapter|pattern|neet|jee|upsc|b\.?tech|bca|mca)\b|=|\.(?:pdf|docx|xlsx|pptx|csv|txt)\b|\b\d+(?:\.\d+)?\s*(?:gb|mb|kg|g|km|m|cm|ms|sec|min|hr|hrs|hours|days|rs|inr|usd|%)\b""",
    RegexOption.IGNORE_CASE,
  )

  private val RETRIEVAL_STOP_WORDS = setOf(
    "the", "and", "for", "that", "this", "with", "from", "what", "when", "where", "which",
    "who", "why", "how", "are", "was", "were", "have", "has", "had", "can", "could", "will",
    "would", "should", "tell", "give", "show", "about", "please", "only", "more", "explain",
    "kya", "hai", "hain", "kaise", "batao", "btao", "btaoo", "samjhao", "sirf", "bas",
    "mera", "meri", "mere", "tum", "aap", "chat", "purani", "pichli", "pehle", "earlier", "previous",
  )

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
      val effectiveContent = if (kept.size >= 2 && msg.role == MessageRole.ASSISTANT && msg.content.length > 360) {
        msg.content.trim().take(340) + "…"
      } else {
        msg.content.trim()
      }
      val msgTokens = estimateTokens(effectiveContent) + 10
      if (usedTokens + msgTokens > promptBudget) break
      kept.add(msg)
      usedTokens += msgTokens
    }
    kept.reverse()

    val omitted = (priorMessages.size - kept.size).coerceAtLeast(0)
    val droppedMessages = if (omitted > 0) priorMessages.take(omitted) else emptyList()
    val rollingFacts = if (droppedMessages.isNotEmpty()) extractRollingFacts(droppedMessages) else ""
    val relevantOmitted = if (droppedMessages.isNotEmpty()) {
      retrieveRelevantOmittedTurns(droppedMessages, latestUserPrompt)
    } else {
      ""
    }
    val rollingTokens = if (rollingFacts.isNotBlank()) estimateTokens(rollingFacts) + 8 else 0
    val omittedRecallTokens = if (relevantOmitted.isNotBlank()) estimateTokens(relevantOmitted) + 8 else 0
    val requiresReplay = (kept.isNotEmpty() && omitted > 0) || rollingFacts.isNotBlank() || relevantOmitted.isNotBlank()

    // Do NOT end with "Assistant:" because LiteRT-LM already wraps sendMessageAsync()
    // inside the model's native user/assistant chat template.
    val formatted = if (kept.isEmpty() && rollingFacts.isBlank() && relevantOmitted.isBlank()) {
      latestUserPrompt
    } else {
      buildString {
        if (rollingFacts.isNotBlank()) {
          append("Earlier key facts from this chat: $rollingFacts\n\n")
        }
        if (relevantOmitted.isNotBlank()) {
          append("Relevant earlier messages from this chat:\n$relevantOmitted\n\n")
        }
        if (kept.isNotEmpty()) {
          append("Earlier messages in this chat:\n")
          kept.forEachIndexed { idx, msg ->
            val roleLabel = if (msg.role == MessageRole.USER) "User" else "Assistant"
            val isLatestTurn = idx >= kept.size - 2
            val body = if (!isLatestTurn && msg.role == MessageRole.ASSISTANT && msg.content.length > 360) {
              msg.content.trim().take(340) + "…"
            } else {
              msg.content.trim()
            }
            append("$roleLabel: $body\n")
          }
        }
        append("\nCurrent request:\n${latestUserPrompt.trim()}")
      }
    }

    return ContextBuildResult(
      formattedPrompt = formatted,
      includedMessages = kept,
      omittedMessageCount = omitted,
      estimatedPromptTokens = usedTokens + rollingTokens + omittedRecallTokens,
      requiresReplay = requiresReplay,
      rollingFactsSummary = rollingFacts,
    )
  }

  /**
   * Extracts compact, deterministic user-stated facts/constraints from dropped older turns
   * (names, numeric assignments, preferences, target language, board/class/exam) without calling an extra LLM pass.
   */
  internal fun extractRollingFacts(dropped: List<ChatMessage>): String {
    val facts = LinkedHashSet<String>()
    dropped.filter { it.role == MessageRole.USER }.forEach { msg ->
      val text = msg.content.replace(Regex("\\s+"), " ").trim()
      if (text.length in 6..200 && FACT_SIGNAL_REGEX.containsMatchIn(text)) {
        facts.add(text.take(110))
      }
    }
    return facts.take(4).joinToString(" | ").take(320)
  }

  /**
   * Retrieves up to 2 compact earlier turns from trimmed history that match the current query's keywords
   * (or earliest substantive turns when user explicitly asks about earlier/purani chat).
   */
  internal fun retrieveRelevantOmittedTurns(dropped: List<ChatMessage>, query: String): String {
    if (dropped.isEmpty()) return ""
    val queryKeywords = Regex("""[\p{L}\p{N}_+#]{3,}""")
      .findAll(query.lowercase())
      .map { it.value }
      .filterNot { it in RETRIEVAL_STOP_WORDS }
      .distinct()
      .toList()

    val isExplicitRecall = com.example.data.reasoning.ContextResolver.isPastChatRecall(query)
    if (queryKeywords.isEmpty() && !isExplicitRecall) return ""

    val pickedIndices = if (queryKeywords.isNotEmpty()) {
      dropped.mapIndexed { idx, msg ->
        val lower = msg.content.lowercase()
        val score = queryKeywords.count { kw -> lower.contains(kw) }
        idx to score
      }
        .filter { it.second > 0 }
        .sortedByDescending { it.second }
        .map { it.first }
        .distinct()
        .take(2)
    } else {
      // Explicit recall with generic wording: pick the first substantive turn pair
      val firstUserIdx = dropped.indexOfFirst { it.role == MessageRole.USER && it.content.length >= 4 }
      if (firstUserIdx >= 0) listOf(firstUserIdx) else emptyList()
    }

    if (pickedIndices.isEmpty()) return ""

    val lines = mutableListOf<String>()
    val addedIndices = mutableSetOf<Int>()
    for (idx in pickedIndices) {
      if (addedIndices.add(idx)) {
        val m = dropped[idx]
        val role = if (m.role == MessageRole.USER) "User" else "Assistant"
        lines.add("$role: ${m.content.replace(Regex("\\s+"), " ").trim().take(150)}")
      }
      // Include immediate assistant reply paired with a matched user turn for complete context
      if (dropped[idx].role == MessageRole.USER && idx + 1 < dropped.size && dropped[idx + 1].role == MessageRole.ASSISTANT) {
        if (addedIndices.add(idx + 1)) {
          val reply = dropped[idx + 1]
          lines.add("Assistant: ${reply.content.replace(Regex("\\s+"), " ").trim().take(170)}")
        }
      }
      if (lines.joinToString("\n").length >= 360) break
    }
    return lines.joinToString("\n").take(380)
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
      (needsFreshSession && (contextResult.includedMessages.isNotEmpty() || contextResult.rollingFactsSummary.isNotBlank()))
    return if (shouldReplay) contextResult.formattedPrompt else latestUserPrompt
  }
}
