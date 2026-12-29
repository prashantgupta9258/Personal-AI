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
)

/**
 * Context-aware follow-up resolver.
 *
 * Understands natural elliptical follow-ups such as:
 * - User: "What is a variable in C?" -> "Give me an example."
 * - User: "Explain recursion." -> "Now in Python." / "Simpler please."
 * - User: "What is solar energy?" -> "What about its advantages?"
 * - User: "Solve 3x + 7 = 22" -> "Explain step 2."
 *
 * Preserves the active topic, subject, and reply language from earlier turns and instructs
 * the model to answer ONLY the new request without repeating earlier explanations unnecessarily.
 */
object ContextResolver {

  private val WORD_REGEX = Regex("""[\p{L}\p{N}_+#]+""")
  private val DEVANAGARI_REGEX = Regex("""[\u0900-\u097F]""")
  private val HINGLISH_HINT_REGEX = Regex(
    """\b(kya|hai|hain|kaise|batao|btao|btaoo|bataoo|btana|samjhao|iske|iska|iski|fayda|fayde|nuksan|nahi|nhi|mera|meri|mere|karo|matlab|kaun|acha|achha|kyu|kyun|sirf|bas|purani|pichli|pehle|kis|kiska|kiski)\b""",
    RegexOption.IGNORE_CASE,
  )

  private val PAST_CHAT_RECALL_REGEX = Regex(
    """\b(purani\s+chat|purai\s+chat|pichli\s+chat|pichle\s+chat|pehle\s+wali\s+chat|previous\s+chat|earlier\s+chat|old\s+chat|last\s+chat|chat\s+history|maine\s+pehle\s+kya|earlier\s+in\s+(?:this\s+|the\s+)?chat|what\s+did\s+i\s+ask\s+(?:earlier|before))\b""",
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
    "step 1", "step 2", "step 3", "second step", "first step", "last step",
    "in hindi", "in english", "in hinglish", "short me", "easy me", "detail me",
    "hindi me", "english me", "hinglish me", "isko", "iske", "isse", "usse",
    "uska", "uski", "is wale", "upar", "pichla", "dobara", "aur batao",
    "aur chhota", "aur bada", "short kar", "change kar", "iska example",
    "iske fayde", "iske nuksan", "fayda", "nuksan", "kya fayda",
    "iska matlab", "uska formula", "kaun sa best", "kaun sa acha",
    "ek example", "example do", "example dikhao", "aur ek", "phir se",
    "question type", "questions type", "exam pattern", "paper pattern", "marking scheme",
    "model paper", "sample paper", "important topics", "important questions",
    "purani chat", "purai chat", "pichli chat", "previous chat", "earlier chat",
    "maine jo", "jo maine", "jo pucha", "jo bataya", "upar jo", "pehle jo",
  )

  private val SHORT_FOLLOW_UP_WORDS = setOf(
    "more", "continue", "next", "why", "how", "example", "examples", "another",
    "simpler", "shorter", "longer", "elaborate", "expand", "verify", "explain",
    "aur", "kyu", "kyun", "kaise", "samjhao", "hindi", "hinglish", "english",
    "code", "syntax", "uses", "pros", "cons", "please", "plz", "pls", "simply",
    "simple", "briefly", "short", "detail", "details", "it", "this", "that",
    "one", "me", "give", "show", "in", "batao", "btao", "btaoo", "bataoo", "dikhao", "karo", "do", "ek",
    "advantages", "disadvantages", "benefits", "drawbacks", "limitations",
    "fayda", "fayde", "nuksan", "its", "their", "them", "about", "what",
    "only", "sirf", "bas", "type", "types", "question", "questions", "pattern",
    "syllabus", "syllbus", "chapter", "chapters", "topic", "topics", "notes", "summary",
    "mcq", "marks", "weightage", "format", "answer", "answers",
  )

  private val LEADING_CONTINUATION_REGEX = Regex(
    """^(and|also|then|but|so|now|or|what about|how about|in|with|using|only|sirf|bas)\b""",
    RegexOption.IGNORE_CASE,
  )

  private val STANDALONE_NEW_TOPIC_REGEX = Regex(
    """^(hi+|hey+|hello+|namaste|good\s+(morning|afternoon|evening|night)|bye+|thanks|thank\s+you|what\s+is\s+your\s+name|who\s+are\s+you)\b""",
    RegexOption.IGNORE_CASE,
  )

  private val SELF_CONTAINED_DEFINITION_REGEX = Regex(
    """^(what\s+(?:is|are)|who\s+(?:is|was|are)|define|explain\s+(?:the\s+)?(?:concept|theory|law|process)\s+of|write\s+(?:a\s+)?(?:program|code|letter|essay))\b""",
    RegexOption.IGNORE_CASE,
  )

  fun isPastChatRecall(query: String): Boolean =
    PAST_CHAT_RECALL_REGEX.containsMatchIn(query.trim())

  fun isFollowUp(normalizedQuestion: String, history: List<ChatMessage>): Boolean {
    val hasPriorAssistant = history.any { it.role == MessageRole.ASSISTANT && it.content.isNotBlank() }
    if (!hasPriorAssistant) return false

    val clean = normalizedQuestion.trim()
    val lower = clean.lowercase(Locale.ROOT)
    if (clean.isEmpty() || STANDALONE_NEW_TOPIC_REGEX.containsMatchIn(lower)) return false
    if (isPastChatRecall(clean)) return true

    val words = WORD_REGEX.findAll(lower).map { it.value }.toList()
    if (words.isNotEmpty() && words.size <= 4 && words.all { it in SHORT_FOLLOW_UP_WORDS }) return true
    if (FOLLOW_UP_PHRASES.any { lower.contains(it) }) return true
    if (words.size <= 6 && LEADING_CONTINUATION_REGEX.containsMatchIn(lower)) return true

    // Short modifier / aspect-only query in an ongoing chat (e.g. "question type btaoo only", "chapter 3 notes")
    if (
      words.size in 1..5 &&
      !SELF_CONTAINED_DEFINITION_REGEX.containsMatchIn(lower) &&
      words.any { it in setOf("only", "sirf", "bas", "type", "types", "pattern", "syllabus", "chapter", "chapters", "topic", "topics", "notes", "marks", "weightage", "batao", "btao", "btaoo") }
    ) {
      return true
    }

    // Keyword overlap with the recent user/assistant turns in this chat
    if (words.size <= 7 && !SELF_CONTAINED_DEFINITION_REGEX.containsMatchIn(lower)) {
      val contentWords = words.filter { it.length >= 4 && it !in SHORT_FOLLOW_UP_WORDS }.toSet()
      if (contentWords.isNotEmpty()) {
        val recentText = history.takeLast(6)
          .joinToString(" ") { it.content }
          .lowercase(Locale.ROOT)
        if (contentWords.any { recentText.contains(it) }) {
          return true
        }
      }
    }

    // Pronoun-anchored short question ("Where is it used?", "When was that?")
    if (words.size <= 7 && Regex("""\b(it|its|that|this|they|them|their|there|iska|iski|iske|uska|uski|uske)\b""").containsMatchIn(lower)) {
      return true
    }
    return false
  }

  fun resolve(
    normalizedQuestion: String,
    history: List<ChatMessage>,
  ): ResolvedFollowUp {
    if (!isFollowUp(normalizedQuestion, history)) {
      return ResolvedFollowUp(isFollowUp = false)
    }

    // Walk backwards to find the most recent substantive USER question (skipping bare "more"/"example" follow-ups)
    val priorUsers = history
      .filter { it.role == MessageRole.USER && it.content.isNotBlank() }
      .dropLastWhile { it.content.trim().equals(normalizedQuestion.trim(), ignoreCase = true) }

    val nonTopicNoise = setOf(
      "hi", "hii", "hello", "hey", "namaste", "why", "ok", "okay", "hmm",
      "mere ko answer do", "answer do", "jawab do", "to hal chal", "hal chal", "kya hal hai",
      "abe tu pagal hai", "tu pagal hai", "pagal hai",
    )
    fun isSubstantiveTurn(content: String, minWords: Int): Boolean {
      val clean = content.trim().lowercase(Locale.ROOT).trimEnd('?', '.', '!')
      val tokens = WORD_REGEX.findAll(clean).map { it.value }.toList()
      if (tokens.size < minWords) return false
      if (clean in nonTopicNoise || isPastChatRecall(clean)) return false
      if (FOLLOW_UP_PHRASES.any { clean == it }) return false
      if (tokens.all { it in SHORT_FOLLOW_UP_WORDS }) return false
      return true
    }

    val anchorUser = priorUsers.asReversed().firstOrNull { msg ->
      isSubstantiveTurn(msg.content, minWords = 2)
    } ?: priorUsers.asReversed().firstOrNull { msg ->
      isSubstantiveTurn(msg.content, minWords = 1)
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
    val cue = when {
      activeTopic.isNotBlank() && prevText.isNotBlank() ->
        "Resolved topic from earlier turn in this chat: \"$activeTopic\" (previous question: \"${prevText.take(140)}\"). Use earlier messages in this chat and answer ONLY what the user asks now without repeating the full previous explanation."
      prevText.isNotBlank() ->
        "Context from previous question in this chat: \"${prevText.take(160)}\". Use earlier messages in this chat and answer ONLY what the user asks now."
      else ->
        "Use the earlier messages in this chat to understand the ongoing topic and answer what the user asks now."
    }

    return ResolvedFollowUp(
      isFollowUp = true,
      previousUserQuestion = prevText,
      activeTopic = activeTopic,
      inheritedSubject = inheritedSubject,
      contextCue = cue,
      inheritedLanguage = inheritedLanguage,
    )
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
