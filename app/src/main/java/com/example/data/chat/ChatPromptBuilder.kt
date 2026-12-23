package com.example.data.chat

import com.example.domain.model.ChatMessage

enum class ChatTaskKind {
  CODING,
  LETTER_OR_EMAIL,
  WRITING,
  GENERAL,
}

data class ChatExecutionPlan(
  val taskKind: ChatTaskKind,
  val modelPrompt: String,
  val systemInstruction: String,
  val temperature: Float,
  val topK: Int,
  val topP: Float,
  val maxOutputTokens: Int,
  val suppressMemory: Boolean,
  val isolateTurn: Boolean,
)

/**
 * Task-aware prompt, instruction, and sampling planner for normal chat.
 *
 * Small on-device models (e.g. 0.6B INT4) produce noticeably cleaner letters,
 * emails, and compilable code when given task-specific structure, lower
 * sampling temperature, enough output token headroom, and clean isolation from
 * unrelated prior turns or saved memory.
 */
object ChatPromptBuilder {

  private val WORD_REGEX = Regex("[a-z0-9_+#]+")
  private val WAP_REGEX = Regex("""\bwap\b""", RegexOption.IGNORE_CASE)

  private val CODING_KEYWORDS = setOf(
    "code", "program", "programming", "script", "function", "method", "class",
    "algorithm", "wap", "coding", "debug", "compile", "syntax", "refactor",
    "python", "java", "kotlin", "javascript", "js", "typescript", "html", "css",
    "sql", "cpp", "c++", "csharp", "c#", "php", "rust", "golang", "swift",
    "dart", "flutter", "react", "android", "fibonacci", "palindrome", "factorial",
    "prime", "armstrong", "sorting", "bubble", "binary", "loop", "array", "matrix",
    "linkedlist", "stack", "queue", "recursion", "regex", "json", "api", "query",
    "pattern", "pyramid", "calculator", "even", "odd", "swap", "reverse",
  )

  private val LETTER_KEYWORDS = setOf(
    "letter", "application", "email", "mail", "patra", "chithi", "leave",
    "resignation", "complaint", "apology", "invitation", "notice", "memo",
    "principal", "headmaster", "manager", "hr", "boss", "teacher", "bank",
    "scholarship", "bonafide", "certificate", "sick", "absent", "fever",
  )

  private val WRITING_KEYWORDS = setOf(
    "essay", "paragraph", "article", "speech", "story", "poem", "blog",
    "report", "summary", "summarize", "notes", "caption", "bio", "resume",
    "cv", "slogan", "scriptwriting", "dialogue", "debate",
  )

  private val HINGLISH_KEYWORDS = setOf(
    "likho", "likh", "likhna", "batao", "bata", "samjhao", "kaise", "kya",
    "kyu", "kyun", "hai", "hain", "nahi", "nhi", "mujhe", "mera", "meri",
    "mere", "mereko", "isko", "iske", "karna", "karo", "chahiye", "aaj",
    "kal", "banao", "banaye", "matlab", "liye", "wala", "wali", "bhai",
    "yaar", "thoda", "hindi", "hinglish", "ek", "ka", "ki", "ke", "me",
    "mein", "par", "pe", "se", "ko", "ho", "raha", "rahi", "wala",
  )

  private val FOLLOW_UP_PHRASES = listOf(
    "above", "previous", "same", "that ", "this ", "it ", "them ",
    "change ", "modify", "update", "rewrite", "shorten", "longer",
    "expand", "improve", "translate it", "explain it", "fix it",
    "fix this", "debug this", "edit ", "make it", "add ", "remove ",
    "isko", "iske", "usse", "uska", "uski", "is wale", "upar", "pichla",
    "dobara", "aur chhota", "aur bada", "short kar", "change kar",
  )

  private val LANGUAGE_DISPLAY_NAMES = listOf(
    "c++" to "C++",
    "cpp" to "C++",
    "c#" to "C#",
    "csharp" to "C#",
    "python" to "Python",
    "javascript" to "JavaScript",
    "typescript" to "TypeScript",
    "kotlin" to "Kotlin",
    "java" to "Java",
    "html" to "HTML",
    "css" to "CSS",
    "sql" to "SQL",
    "rust" to "Rust",
    "swift" to "Swift",
    "php" to "PHP",
    "dart" to "Dart",
    "go " to "Go",
  )

  private val STANDALONE_C_REGEX = Regex("""\b(in|using|language|ka|me|mein)\s+c\b|\bc\s+(language|code|program)\b""", RegexOption.IGNORE_CASE)
  private val SHORT_LETTER_PHRASE = Regex("""\b(write|draft|compose|make|likho|likh)\b.*\b(letter|email|mail|application|patra)\b""", RegexOption.IGNORE_CASE)
  private val REVERSE_LETTER_PHRASE = Regex("""\b(letter|email|mail|application|patra)\b.*\b(write|draft|likho|likh|banao|de|do)\b""", RegexOption.IGNORE_CASE)

  fun classifyTask(prompt: String): ChatTaskKind {
    val trimmed = prompt.trim()
    if (trimmed.isEmpty()) return ChatTaskKind.GENERAL
    val lower = trimmed.lowercase()

    if (SHORT_LETTER_PHRASE.containsMatchIn(lower) || REVERSE_LETTER_PHRASE.containsMatchIn(lower)) {
      return ChatTaskKind.LETTER_OR_EMAIL
    }

    val tokens = WORD_REGEX.findAll(lower).map { it.value }.toSet()
    val hasLetterWord = tokens.any { it in LETTER_KEYWORDS } ||
      lower.contains("cover letter") || lower.contains("leave application") || lower.contains("formal letter")
    val hasCodingWord = tokens.any { it in CODING_KEYWORDS } ||
      lower.contains("hello world") || lower.contains("write a program") ||
      lower.contains("write code") || lower.contains("```")
    val hasWritingWord = tokens.any { it in WRITING_KEYWORDS }

    return when {
      hasCodingWord -> ChatTaskKind.CODING
      hasLetterWord -> ChatTaskKind.LETTER_OR_EMAIL
      hasWritingWord -> ChatTaskKind.WRITING
      else -> ChatTaskKind.GENERAL
    }
  }

  fun prefersHinglish(prompt: String): Boolean {
    val tokens = WORD_REGEX.findAll(prompt.lowercase()).map { it.value }.toList()
    if (tokens.isEmpty()) return false
    var hits = 0
    for (t in tokens) {
      if (t in HINGLISH_KEYWORDS) hits++
    }
    return hits >= 2 || (hits >= 1 && tokens.size <= 5)
  }

  fun isFollowUpReference(prompt: String): Boolean {
    val lower = prompt.lowercase()
    return FOLLOW_UP_PHRASES.any { lower.contains(it) }
  }

  fun detectProgrammingLanguage(prompt: String): String? {
    val lower = prompt.lowercase()
    for ((token, label) in LANGUAGE_DISPLAY_NAMES) {
      if (lower.contains(token)) return label
    }
    if (STANDALONE_C_REGEX.containsMatchIn(prompt) || lower.trim().endsWith(" c")) {
      return "C"
    }
    return null
  }

  fun normalizePromptForModel(prompt: String, taskKind: ChatTaskKind): String {
    val clean = prompt.trim()
    if (taskKind != ChatTaskKind.CODING) return clean
    if (!WAP_REGEX.containsMatchIn(clean)) return clean

    val withoutOnlyWap = clean.replace(WAP_REGEX, "").trim()
    if (withoutOnlyWap.isEmpty()) {
      return "Write a complete, compilable example program in C that prints \"Hello, World!\" and adds two numbers, with sample output."
    }
    return clean.replace(WAP_REGEX, "Write a complete program")
  }

  fun buildPlan(
    prompt: String,
    history: List<ChatMessage>,
    userTemperature: Float,
    userMaxOutputTokens: Int,
    hasAttachedDocs: Boolean,
    hasImages: Boolean,
    modelContextWindow: Int,
  ): ChatExecutionPlan {
    val taskKind = if (hasImages && prompt.isBlank()) ChatTaskKind.GENERAL else classifyTask(prompt)
    val isHinglish = prefersHinglish(prompt)
    val isFollowUp = history.any { it.role == com.example.domain.model.MessageRole.ASSISTANT } &&
      isFollowUpReference(prompt)
    val modelPrompt = normalizePromptForModel(prompt, taskKind)

    val safeMaxCap = if (modelContextWindow <= 1536) 512 else 768
    val desiredOutputTokens = when (taskKind) {
      ChatTaskKind.CODING, ChatTaskKind.LETTER_OR_EMAIL, ChatTaskKind.WRITING ->
        userMaxOutputTokens.coerceAtLeast(if (modelContextWindow <= 1536) 480 else 640).coerceAtMost(safeMaxCap)
      ChatTaskKind.GENERAL ->
        userMaxOutputTokens.coerceIn(320, safeMaxCap)
    }

    val systemInstruction = when (taskKind) {
      ChatTaskKind.CODING -> {
        val detectedLang = detectProgrammingLanguage(prompt)
        buildString {
          append("You are Personal AI, an accurate offline coding assistant.")
          if (detectedLang != null) {
            append(" Write the solution in $detectedLang.")
          } else {
            append(" Use C or Python if no programming language is specified.")
          }
          append(" Always put complete, real, compilable code inside a fenced Markdown block (with language tag). Never write comment-only placeholders.")
          append(" \"WAP\" always means \"Write a Program\", never \"Web Application\".")
          append(" After the code block, give a short explanation and sample output.")
          if (isHinglish) {
            append(" Keep code in English; explain briefly in simple Hinglish.")
          }
        }
      }
      ChatTaskKind.LETTER_OR_EMAIL -> {
        val asksHindi = prompt.contains("hindi", ignoreCase = true) ||
          prompt.contains("hinglish", ignoreCase = true)
        buildString {
          append("You are Personal AI, an expert formal letter and email writer.")
          append(" Write a complete, polished, ready-to-send letter/application — never an outline or fragment.")
          append(" Include proper structure: To/Recipient (if applicable), Date: [Date], Subject line, Salutation, clear polite body paragraphs with [placeholders] for missing details, Closing, and Signature.")
          append(" Do not invent personal names, dates, or facts not provided.")
          if (!asksHindi) {
            append(" Write the letter itself in clean formal English.")
          } else {
            append(" Write the letter in clear, respectful language as requested.")
          }
        }
      }
      ChatTaskKind.WRITING -> {
        buildString {
          append("You are Personal AI, a clear and structured writing assistant running offline.")
          append(" Write the complete requested draft directly with clean headings or paragraphs and natural phrasing. Do not stop halfway or add unnecessary filler.")
          if (isHinglish) {
            append(" Reply in clear Roman Hinglish if the user writes in Hinglish, unless English is requested.")
          }
        }
      }
      ChatTaskKind.GENERAL -> {
        buildString {
          append("You are Personal AI, a helpful, accurate, and honest assistant running offline on this device.")
          append(" Answer the user's request directly and clearly without internal monologue, filler, or fake facts.")
          if (isHinglish) {
            append(" If the user writes in Hinglish, reply in natural, easy-to-understand Hinglish (Roman script).")
          }
        }
      }
    }

    val temperature = when (taskKind) {
      ChatTaskKind.CODING -> userTemperature.coerceAtMost(0.25f)
      ChatTaskKind.LETTER_OR_EMAIL -> userTemperature.coerceAtMost(0.35f)
      ChatTaskKind.WRITING -> userTemperature.coerceAtMost(0.50f)
      ChatTaskKind.GENERAL -> userTemperature.coerceAtMost(0.45f)
    }

    val topK = when (taskKind) {
      ChatTaskKind.CODING -> 16
      ChatTaskKind.LETTER_OR_EMAIL -> 20
      ChatTaskKind.WRITING, ChatTaskKind.GENERAL -> 24
    }

    val topP = when (taskKind) {
      ChatTaskKind.CODING -> 0.80f
      ChatTaskKind.LETTER_OR_EMAIL -> 0.85f
      ChatTaskKind.WRITING, ChatTaskKind.GENERAL -> 0.88f
    }

    val isStandaloneTask = !isFollowUp && !hasAttachedDocs && !hasImages &&
      (taskKind == ChatTaskKind.CODING || taskKind == ChatTaskKind.LETTER_OR_EMAIL)

    return ChatExecutionPlan(
      taskKind = taskKind,
      modelPrompt = modelPrompt,
      systemInstruction = systemInstruction,
      temperature = temperature,
      topK = topK,
      topP = topP,
      maxOutputTokens = desiredOutputTokens,
      suppressMemory = isStandaloneTask && taskKind == ChatTaskKind.CODING,
      isolateTurn = isStandaloneTask,
    )
  }
}
