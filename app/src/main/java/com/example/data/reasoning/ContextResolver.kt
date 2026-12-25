package com.example.data.reasoning

import com.example.domain.model.ChatMessage
import com.example.domain.model.MessageRole
import java.util.Locale

data class ResolvedFollowUp(
  val isFollowUp: Boolean,
  val previousUserQuestion: String = "",
  val activeTopic: String = "",
  val inheritedSubject: QuestionSubject? = null,
  val contextCue: String = "",
  val inheritedLanguage: ResponseLanguage? = null,
  val resolvedRetrievalQuery: String = "",
  val referencedEntities: List<String> = emptyList(),
)

/**
 * Context-aware multi-turn follow-up resolver.
 *
 * Understands natural elliptical follow-ups such as:
 * - User: "What is a variable in C?" -> "Give me an example."
 * - User: "Explain recursion." -> "Now in Python." / "Simpler please."
 * - User: "What is solar energy?" -> "What about its advantages?" / "Iske fayde?"
 * - Assistant lists options -> User asks "Explain the second one" / "Doosra wala samjhao" / "Compare both"
 * - User: "Solve 3x + 7 = 22" -> "Explain step 2."
 *
 * Preserves active topic, extracted entities, subject, and reply language across recent turns,
 * and produces a keyword-enriched [resolvedRetrievalQuery] for offline RAG and long-term memory.
 */
object ContextResolver {

  private val WORD_REGEX = Regex("""[\p{L}\p{N}_+#]+""")
  private val DEVANAGARI_REGEX = Regex("""[\u0900-\u097F]""")
  private val HINGLISH_HINT_REGEX = Regex(
    """\b(kya|hai|hain|kaise|batao|btao|samjhao|iske|iska|iski|fayda|fayde|nuksan|nahi|nhi|mera|meri|mere|karo|matlab|kaun|acha|achha|kyu|kyun|dono|doosra|pehla)\b""",
    RegexOption.IGNORE_CASE,
  )

  private val FOLLOW_UP_PHRASES = listOf(
    "give me an example", "give an example", "show me an example", "show an example",
    "for example", "another example", "one more example", "example please", "example of it",
    "example of this", "sample code", "code example", "show code", "give code",
    "show me how", "how does it work", "how do i use it", "what does it do",
    "explain it", "explain that", "explain this", "explain more", "explain simply",
    "explain simpler", "explain better", "tell me more", "more detail", "in detail",
    "make it simpler", "make it shorter", "make it longer", "make it easy",
    "keep going", "go on", "continue", "next step", "what else", "anything else",
    "is there another", "any other way", "simpler way", "better way", "why is that",
    "why so", "how so", "what about", "how about", "and in ", "now in ",
    "same in ", "convert it", "translate it", "rewrite it", "shorten it",
    "fix it", "fix this", "debug it", "debug this", "edit it", "modify it",
    "update it", "improve it", "repeat that", "above", "previous", "earlier",
    "same thing", "that one", "this one", "those ", "these ", "its uses",
    "its syntax", "its formula", "its advantage", "its disadvantage", "its pros", "its cons",
    "advantages", "disadvantages", "benefits", "drawbacks", "limitations",
    "difference between them", "which one is better", "which one is faster",
    "compare both", "compare them", "both of them", "first one", "second one", "third one",
    "last one", "1st one", "2nd one", "3rd one", "option 1", "option 2", "option a", "option b",
    "step 1", "step 2", "step 3", "second step", "first step", "last step",
    "in hindi", "in english", "in hinglish", "short me", "easy me", "detail me",
    "hindi me", "english me", "hinglish me", "isko", "iske", "isse", "usse",
    "uska", "uski", "is wale", "usme", "is document me", "upar", "pichla", "dobara", "aur batao",
    "aur chhota", "aur bada", "short kar", "change kar", "iska example",
    "iske fayde", "iske nuksan", "fayda", "nuksan", "kya fayda",
    "iska matlab", "uska formula", "kaun sa best", "kaun sa acha", "kaun sa better",
    "doosra", "dusra", "pehla", "pehle wala", "doosra wala", "dusra wala", "dono",
    "ek example", "example do", "example dikhao", "aur ek", "phir se",
  )

  private val SHORT_FOLLOW_UP_WORDS = setOf(
    "more", "continue", "next", "why", "how", "example", "examples", "another",
    "simpler", "shorter", "longer", "elaborate", "expand", "verify", "explain",
    "aur", "kyu", "kyun", "kaise", "samjhao", "hindi", "hinglish", "english",
    "code", "syntax", "uses", "pros", "cons", "please", "plz", "pls", "simply",
    "simple", "briefly", "short", "detail", "details", "it", "this", "that",
    "one", "me", "give", "show", "in", "batao", "dikhao", "karo", "do", "ek",
    "advantages", "disadvantages", "benefits", "drawbacks", "limitations",
    "fayda", "fayde", "nuksan", "its", "their", "them", "about", "what",
    "both", "dono", "first", "second", "third", "doosra", "dusra", "pehla",
  )

  private val LEADING_CONTINUATION_REGEX = Regex(
    """^(and|also|then|but|so|now|or|what about|how about|in|with|using)\b""",
    RegexOption.IGNORE_CASE,
  )

  private val STANDALONE_NEW_TOPIC_REGEX = Regex(
    """^(hi+|hey+|hello+|namaste|good\s+(morning|afternoon|evening|night)|bye+|thanks|thank\s+you|what\s+is\s+your\s+name|who\s+are\s+you)\b""",
    RegexOption.IGNORE_CASE,
  )

  private val ORDINAL_ITEM_REGEX = Regex(
    """(?m)^\s*(?:\d+[.)]|[-*])\s+\*{0,2}([^:\n*]{3,60})\*{0,2}""",
  )

  fun isFollowUp(normalizedQuestion: String, history: List<ChatMessage>): Boolean {
    val hasPriorAssistant = history.any { it.role == MessageRole.ASSISTANT && it.content.isNotBlank() }
    if (!hasPriorAssistant) return false

    val clean = normalizedQuestion.trim()
    val lower = clean.lowercase(Locale.ROOT)
    if (clean.isEmpty() || STANDALONE_NEW_TOPIC_REGEX.containsMatchIn(lower)) return false

    val words = WORD_REGEX.findAll(lower).map { it.value }.toList()
    if (words.isNotEmpty() && words.size <= 3 && words.all { it in SHORT_FOLLOW_UP_WORDS }) return true
    if (FOLLOW_UP_PHRASES.any { lower.contains(it) }) return true
    if (words.size <= 6 && LEADING_CONTINUATION_REGEX.containsMatchIn(lower)) return true

    // Pronoun-anchored short question ("Where is it used?", "When was that?")
    if (words.size <= 8 && Regex("""\b(it|its|that|this|they|them|their|there|both|dono)\b""").containsMatchIn(lower)) {
      return true
    }
    return false
  }

  /**
   * Produces a retrieval-friendly query for RAG & Memory: if the prompt is an elliptical follow-up,
   * merges the resolved topic/entities from recent turns into the search query.
   */
  fun resolveRetrievalQuery(query: String, history: List<ChatMessage>): String {
    val clean = query.trim()
    if (clean.isBlank()) return ""
    val resolved = resolve(clean, history)
    return if (resolved.isFollowUp && resolved.resolvedRetrievalQuery.isNotBlank()) {
      resolved.resolvedRetrievalQuery
    } else {
      clean
    }
  }

  fun resolve(
    normalizedQuestion: String,
    history: List<ChatMessage>,
  ): ResolvedFollowUp {
    if (!isFollowUp(normalizedQuestion, history)) {
      return ResolvedFollowUp(
        isFollowUp = false,
        resolvedRetrievalQuery = normalizedQuestion.trim(),
      )
    }

    val cleanNow = normalizedQuestion.trim()
    val lowerNow = cleanNow.lowercase(Locale.ROOT)

    // Walk backwards across prior user turns (skipping bare "more"/"example" follow-ups)
    val priorUsers = history
      .filter { it.role == MessageRole.USER && it.content.isNotBlank() }
      .dropLastWhile { it.content.trim().equals(cleanNow, ignoreCase = true) }

    val nonTopicNoise = setOf(
      "hi", "hii", "hello", "hey", "namaste", "why", "ok", "okay", "hmm",
      "mere ko answer do", "answer do", "jawab do", "to hal chal", "hal chal", "kya hal hai",
    )
    val anchorUsers = priorUsers.asReversed().filter { msg ->
      val clean = msg.content.trim().lowercase(Locale.ROOT).trimEnd('?', '.', '!')
      val w = WORD_REGEX.findAll(clean).count()
      w >= 4 && clean !in nonTopicNoise && !FOLLOW_UP_PHRASES.any { clean == it }
    }.take(3)

    val anchorUser = anchorUsers.firstOrNull() ?: priorUsers.lastOrNull { msg ->
      val clean = msg.content.trim().lowercase(Locale.ROOT).trimEnd('?', '.', '!')
      clean !in nonTopicNoise
    }

    val prevText = anchorUser?.content?.trim().orEmpty()
    val activeTopic = extractTopicPhrase(prevText)
    val prevAnalysis = if (prevText.isNotBlank()) {
      QuestionUnderstandingEngine.classifySubjectAndTopic(
        normalized = QuestionUnderstandingEngine.normalizeQuestion(prevText).first,
        quantities = emptyList(),
        conditions = emptyList(),
      )
    } else null

    val inheritedSubject = prevAnalysis?.first?.takeIf { it != QuestionSubject.GENERAL_CHAT }
    val inheritedLanguage = when {
      prevText.isBlank() -> null
      DEVANAGARI_REGEX.containsMatchIn(prevText) -> ResponseLanguage.HINDI_DEVANAGARI
      HINGLISH_HINT_REGEX.containsMatchIn(prevText) -> ResponseLanguage.HINGLISH
      else -> ResponseLanguage.ENGLISH
    }

    // Extract enumerated items / entities from the latest assistant turn for ordinal resolution ("second one", "both")
    val lastAssistantText = history.lastOrNull { it.role == MessageRole.ASSISTANT && it.content.isNotBlank() }?.content.orEmpty()
    val listedItems = extractListedItems(lastAssistantText)
    val ordinalTarget = resolveOrdinalTarget(lowerNow, listedItems)

    val multiTurnTopics = anchorUsers
      .map { extractTopicPhrase(it.content) }
      .filter { it.isNotBlank() }
      .distinct()
    val entities = buildList {
      if (ordinalTarget != null) add(ordinalTarget)
      multiTurnTopics.forEach { if (it !in this) add(it) }
      if (listedItems.size >= 2 && (lowerNow.contains("both") || lowerNow.contains("dono") || lowerNow.contains("compare") || lowerNow.contains("them"))) {
        listedItems.take(3).forEach { if (it !in this) add(it) }
      }
    }.take(4)

    val retrievalQuery = buildString {
      append(cleanNow)
      val topicAnchor = ordinalTarget ?: activeTopic
      if (topicAnchor.isNotBlank() && !cleanNow.contains(topicAnchor, ignoreCase = true)) {
        append(" ").append(topicAnchor)
      }
      multiTurnTopics.drop(1).forEach { extraTopic ->
        if (length + extraTopic.length < 220 && !contains(extraTopic, ignoreCase = true)) {
          append(" ").append(extraTopic)
        }
      }
    }.trim()

    val cue = when {
      ordinalTarget != null ->
        "Resolved item \"$ordinalTarget\" from earlier turn (topic: \"$activeTopic\"). Answer ONLY what the user asks now without repeating earlier explanations."
      activeTopic.isNotBlank() && prevText.isNotBlank() ->
        "Resolved topic from earlier turn: \"$activeTopic\" (previous question: \"${prevText.take(140)}\"). Answer ONLY what the user asks now without repeating the full previous explanation."
      prevText.isNotBlank() ->
        "Context from previous question: \"${prevText.take(160)}\". Answer ONLY what the user asks now without repeating the full previous explanation."
      else ->
        "Answer ONLY what the user asks now using the earlier chat context without repeating earlier explanations."
    }

    return ResolvedFollowUp(
      isFollowUp = true,
      previousUserQuestion = prevText,
      activeTopic = ordinalTarget ?: activeTopic,
      inheritedSubject = inheritedSubject,
      contextCue = cue,
      inheritedLanguage = inheritedLanguage,
      resolvedRetrievalQuery = retrievalQuery,
      referencedEntities = entities,
    )
  }

  private fun extractListedItems(assistantText: String): List<String> {
    if (assistantText.isBlank()) return emptyList()
    return ORDINAL_ITEM_REGEX.findAll(assistantText)
      .map { it.groupValues[1].trim().trimEnd('.', '-', ':') }
      .filter { it.length in 3..55 }
      .distinct()
      .take(6)
      .toList()
  }

  private fun resolveOrdinalTarget(lowerNow: String, items: List<String>): String? {
    if (items.isEmpty()) return null
    return when {
      Regex("""\b(first one|1st one|option 1|option a|pehla|pehle wala)\b""").containsMatchIn(lowerNow) ->
        items.getOrNull(0)
      Regex("""\b(second one|2nd one|option 2|option b|doosra|dusra|doosra wala|dusra wala)\b""").containsMatchIn(lowerNow) ->
        items.getOrNull(1)
      Regex("""\b(third one|3rd one|option 3|option c|teesra)\b""").containsMatchIn(lowerNow) ->
        items.getOrNull(2)
      Regex("""\b(last one|aakhri)\b""").containsMatchIn(lowerNow) ->
        items.lastOrNull()
      else -> null
    }
  }

  private fun extractTopicPhrase(prevQuestion: String): String {
    if (prevQuestion.isBlank()) return ""
    var t = prevQuestion.trim().trimEnd('?', '.', '!')
    t = t.replace(
      Regex("""^(what\s+is\s+(?:an?\s+)?|what\s+are\s+|explain\s+|define\s+|tell\s+me\s+about\s+|how\s+does\s+|how\s+to\s+|write\s+(?:an?\s+)?|describe\s+)""", RegexOption.IGNORE_CASE),
      "",
    ).trim()
    return t.take(80)
  }
}
