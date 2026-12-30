package com.example.data.chat

import com.example.data.reasoning.AnswerFormat
import com.example.data.reasoning.CommonSenseEngine
import com.example.data.reasoning.CommonSenseKind
import com.example.data.reasoning.ContextResolver
import com.example.data.reasoning.QuestionAnalysis
import com.example.data.reasoning.QuestionSubject
import com.example.data.reasoning.QuestionUnderstandingEngine
import com.example.data.reasoning.ResponseLanguage
import com.example.data.reasoning.ScientificSolverEngine
import com.example.data.reasoning.VerifiedSolution
import com.example.data.tools.LocalMathEngine
import com.example.domain.model.ChatMessage
import com.example.domain.model.MessageRole
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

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
  val analysis: QuestionAnalysis? = null,
  val verifiedSolution: VerifiedSolution? = null,
  val activeTopicHint: String = "",
)

/**
 * Task-aware prompt, self-knowledge, human conversation, common-logic, online-lookup gate,
 * and sampling planner for Seetal.
 */
object ChatPromptBuilder {

  const val ASSISTANT_NAME = "Seetal"

  private val WORD_REGEX = Regex("[a-z0-9_+#]+")
  private val WAP_REGEX = Regex("""\bwap\b""", RegexOption.IGNORE_CASE)
  private val NUMBER_FMT = DecimalFormat("0.######")

  private val STRONG_CODING_KEYWORDS = setOf(
    "code", "coding", "program", "programming", "script", "wap", "debug",
    "compile", "syntax", "refactor", "algorithm", "pseudocode", "flowchart",
    "python", "java", "kotlin", "javascript", "typescript", "html", "css",
    "sql", "cpp", "c++", "csharp", "c#", "php", "rust", "golang", "swift",
    "dart", "flutter", "react", "nodejs", "regex", "recursion", "linkedlist",
    "fibonacci", "palindrome", "armstrong", "bubble",
  )

  private val CODING_INTENT_VERBS = setOf(
    "write", "create", "make", "build", "generate", "implement", "print",
    "display", "check", "find", "calculate", "compute", "solve", "convert",
    "sort", "reverse", "swap", "function", "method", "class", "program",
    "code", "script", "wap", "likho", "banao", "likh", "de", "do", "batao",
    "logic", "snippet", "example",
  )

  private val AMBIGUOUS_CODING_TOPICS = setOf(
    "factorial", "prime", "even", "odd", "sorting", "binary", "loop", "array",
    "matrix", "stack", "queue", "pattern", "pyramid", "calculator", "swap",
    "reverse", "api", "query", "json", "android", "js", "c",
  )

  private val STRONG_LETTER_NOUNS = setOf(
    "letter", "application", "email", "mail", "patra", "chithi", "resignation",
  )

  private val LETTER_ACTION_VERBS = setOf(
    "write", "draft", "compose", "send", "make", "create", "format",
    "likho", "likh", "banao", "bhejo", "chahiye", "de", "do",
  )

  private val WRITING_KEYWORDS = setOf(
    "essay", "paragraph", "article", "speech", "story", "poem", "blog",
    "report", "summary", "summarize", "notes", "caption", "bio", "resume",
    "cv", "slogan", "dialogue", "debate",
  )

  private val HINGLISH_KEYWORDS = setOf(
    "likho", "likh", "likhna", "batao", "bata", "btao", "btaoo", "bataoo", "bataiye",
    "samjhao", "kaise", "kaisa", "kaisi", "kya", "kyu", "kyun", "hai", "hain", "nahi",
    "nhi", "mujhe", "mera", "meri", "mere", "mereko", "isko", "iske", "karna", "karo",
    "chahiye", "aaj", "kal", "parso", "banao", "banaye", "matlab", "liye", "wala", "wali",
    "bhai", "yaar", "thoda", "hindi", "hinglish", "ek", "ka", "ki", "ke", "me", "mein",
    "par", "pe", "se", "ko", "ho", "raha", "rahi", "rahe", "tum", "tumhara", "aap",
    "aapka", "apna", "naam", "kaun", "kitna", "kitni", "hota", "hoti", "karta", "karti",
    "baje", "din", "kab", "kaha", "kahan", "haal", "theek", "thik", "accha", "acha",
    "shukriya", "dhanyawad", "bada", "chhota", "chota", "zyada", "jyada", "sikhau",
    "sikhao", "sikha", "bare", "baare", "kar", "sakti", "sakte", "sirf", "bas",
    "purani", "purai", "pichli", "pichle", "pehle", "kis", "kiska", "kiski",
  )

  private val FOLLOW_UP_PHRASES = listOf(
    "above", "previous", "earlier", "same", "that ", "this ", "it ", "them ",
    "those ", "these ", "change ", "modify", "update", "rewrite", "shorten",
    "longer", "expand", "improve", "translate it", "explain it", "fix it",
    "fix this", "debug this", "edit ", "make it", "add ", "remove ",
    "more detail", "in detail", "continue", "keep going", "go on", "next step",
    "what about", "explain more", "tell me more", "give example", "for example",
    "isko", "iske", "isse", "usse", "uska", "uski", "is wale", "upar", "pichla",
    "dobara", "aur batao", "aur chhota", "aur bada", "short kar", "change kar",
    "detail me", "hindi me", "hinglish me", "english me", "short me", "easy me",
    "question type", "questions type", "exam pattern", "paper pattern", "marking scheme",
    "purani chat", "purai chat", "pichli chat", "previous chat", "earlier chat",
  )

  private val SHORT_CONTINUATION_WORDS = setOf(
    "more", "continue", "next", "why", "why?", "how", "how?", "example",
    "examples", "aur", "kyu", "kyu?", "kyun", "kyun?", "kaise", "kaise?",
    "explain", "samjhao", "elaborate",
  )

  private val LANGUAGE_DISPLAY_NAMES = listOf(
    "c++" to "C++", "cpp" to "C++", "c#" to "C#", "csharp" to "C#",
    "python" to "Python", "javascript" to "JavaScript", "typescript" to "TypeScript",
    "kotlin" to "Kotlin", "java" to "Java", "html" to "HTML", "css" to "CSS",
    "sql" to "SQL", "rust" to "Rust", "swift" to "Swift", "php" to "PHP",
    "dart" to "Dart", "golang" to "Go",
  )

  private val STANDALONE_C_REGEX = Regex(
    """\b(in|using|language|ka|me|mein)\s+c\b|\bc\s+(language|code|program)\b|\bwrite\b.*\bin\s+c\b""",
    RegexOption.IGNORE_CASE,
  )
  private val GO_LANG_REGEX = Regex("""\b(in|using|with)\s+go\b|\bgo\s+(language|code|program)\b""", RegexOption.IGNORE_CASE)
  private val SHORT_LETTER_PHRASE = Regex(
    """\b(write|draft|compose|make|likho|likh|banao|give|send)\b.*\b(letter|email|mail|application|patra|chithi|leave|notice|memo|resignation)\b""",
    RegexOption.IGNORE_CASE,
  )
  private val REVERSE_LETTER_PHRASE = Regex(
    """\b(letter|email|mail|application|patra|chithi|leave application|cover letter|formal letter|complaint letter|apology letter|invitation letter|resignation letter)\b""",
    RegexOption.IGNORE_CASE,
  )
  private val TO_ROLE_LETTER_PHRASE = Regex(
    """\b(write|draft|likho|likh|mail|email)\s+(to|for)\s+(my\s+|the\s+)?(principal|headmaster|manager|hr|boss|teacher|bank|sir|madam)\b""",
    RegexOption.IGNORE_CASE,
  )
  private val NON_CODING_QUESTION_PREFIX = Regex(
    """^(who|when|where|why)\s+(is|are|was|were|did|does|do)\b""",
    RegexOption.IGNORE_CASE,
  )

  // --- Identity & Self-Knowledge ---
  private val IDENTITY_PATTERNS = listOf(
    Regex("""\bwhat\s*(is|'s|s)?\s*your\s*(full\s+)?name\b""", RegexOption.IGNORE_CASE),
    Regex("""\bwho\s+are\s+you\b""", RegexOption.IGNORE_CASE),
    Regex("""\bwho\s+is\s+this\b""", RegexOption.IGNORE_CASE),
    Regex("""\bwhat\s+should\s+i\s+call\s+you\b""", RegexOption.IGNORE_CASE),
    Regex("""\bwhat\s+are\s+you\s+called\b""", RegexOption.IGNORE_CASE),
    Regex("""\btell\s+me\s+your\s+name\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(tumhara|apna|aapka|tera|your|tmhara)\s+(naam|name)\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(naam|name)\s+kya\s+(hai|h|he|hain)\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(tum|aap|tu)\s+(kaun|kon)\s*(ho|hai|h|he|hain)?\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(kaun|kon)\s+ho\s*(tum|aap)?\b""", RegexOption.IGNORE_CASE),
    Regex("""(आपका|तुम्हारा|तेरा|अपना)\s*नाम""", RegexOption.IGNORE_CASE),
    Regex("""(तुम|आप)\s*कौन\s*हो""", RegexOption.IGNORE_CASE),
  )

  private val SELF_INFO_PATTERNS = listOf(
    Regex("""\b(tell\s+me\s+about\s+yourself|introduce\s+yourself|about\s+you|what\s+can\s+you\s+do|your\s+features|your\s+capabilities)\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(apne\s+bare|apne\s+baare|tum\s+kya\s+kya|kya\s+kya\s+kar\s+sakt|tumhare\s+features|kya\s+kar\s+sakti|kya\s+kar\s+sakte)\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(how\s+(do|can)\s+i\s+teach\s+you|how\s+to\s+train\s+you|tumhe\s+kaise\s+sikh|kaise\s+sikhao|kaise\s+sikhau|how\s+do\s+you\s+work)\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(do\s+you\s+use\s+internet|internet\s+kab\s+use|background\s+me\s+internet|question\s+limit|any\s+limit|kitne\s+sawal)\b""", RegexOption.IGNORE_CASE),
    Regex("""(अपने\s+बारे|क्या\s+क्या\s+कर\s+सकत|कैसे\s+सिखा)""", RegexOption.IGNORE_CASE),
  )

  // --- Natural Human Conversation ---
  private val GREETING_ONLY_REGEX = Regex(
    """^(hi+|hey+|hello+|helo+|hlo|yo|namaste|namaskar|pranam|salaam|salam|assalam\s*o?\s*alaikum|good\s+(morning|afternoon|evening|night)|gm|gn|sup|hii+\s+seetal|hi+\s+seetal|hello+\s+seetal|hey+\s+seetal)[\s!.,?]*$""",
    RegexOption.IGNORE_CASE,
  )
  private val HOW_ARE_YOU_REGEX = Regex(
    """^(?:toh?\s+)?(how\s+are\s+you|how\s+r\s+u|how'?s\s+it\s+going|what'?s\s+up|wassup|wsup|kaise\s+ho|kaisi\s+ho|kaisa\s+hai|kya\s+haa?l(\s+hai|\s+chaa?l)?|haa?l\s+chaa?l|sab\s+(theek|thik|badiya|badhiya)(\s+hai)?|aur\s+sunao|aur\s+batao|or\s+batao|sunao|kya\s+chal\s+raha(\s+hai)?|kya\s+kar\s+rah(e|i)\s+ho|what\s+are\s+you\s+doing)(?:\s+(seetal|bhai|yaar|dost))?[\s!.,?]*$""",
    RegexOption.IGNORE_CASE,
  )
  private val DEMAND_ANSWER_REGEX = Regex(
    """^(?:please\s+|plz\s+|pls\s+)?(mere\s*ko|mujhe|mujhko|humko)?\s*(sahi\s+)?(answer|jawab|reply)\s*(do|de|de\s+do|batao|bata)?[\s!.,?]*$|^batao\s+na[\s!.,?]*$""",
    RegexOption.IGNORE_CASE,
  )
  private val THANKS_REGEX = Regex(
    """^(thanks|thank\s+you|thanku|thx|ty|tnx|shukriya|dhanyawad|bahut\s+shukriya|thanks\s+a\s+lot|thank\s+you\s+so\s+much)(?:\s+seetal)?[\s!.,?]*$""",
    RegexOption.IGNORE_CASE,
  )
  private val BYE_REGEX = Regex(
    """^(bye+|goodbye|good\s+bye|see\s+you|take\s+care|tc|chalta\s+hu|chalti\s+hu|milte\s+hain|alvida|ok\s+bye)(?:\s+seetal)?[\s!.,?]*$""",
    RegexOption.IGNORE_CASE,
  )
  private val POSITIVE_ACK_REGEX = Regex(
    """^(nice|great|awesome|cool|perfect|good\s+job|well\s+done|superb|mast|badiya|badhiya|bahut\s+accha|bahut\s+acha|accha|acha|theek\s+hai|thik\s+hai|ok|okay|ohh?|hmm+)[\s!.,?]*$""",
    RegexOption.IGNORE_CASE,
  )

  // --- Date / Time / Day ---
  private val DATE_TIME_DATE_PATTERNS = listOf(
    Regex("""\b(what\s+is\s+|what's\s+|tell\s+me\s+)?(today'?s?|current)\s+date\b""", RegexOption.IGNORE_CASE),
    Regex("""\baaj\s+(ki\s+|kya\s+|konsi\s+|kaun\s*si\s+)?date\b""", RegexOption.IGNORE_CASE),
    Regex("""\bdate\s+kya\s+(hai|h|he)\b""", RegexOption.IGNORE_CASE),
    Regex("""\bwhat\s+day\s+is\s+(it\s+)?today\b""", RegexOption.IGNORE_CASE),
    Regex("""\baaj\s+(kaun\s*sa|konsa|kya)\s+din\b""", RegexOption.IGNORE_CASE),
  )
  private val TOMORROW_DAY_PATTERNS = listOf(
    Regex("""\b(what\s+day\s+is\s+tomorrow|kal\s+kaun\s*sa\s+din|kal\s+kya\s+date)\b""", RegexOption.IGNORE_CASE),
  )
  private val YESTERDAY_DAY_PATTERNS = listOf(
    Regex("""\b(what\s+day\s+was\s+yesterday|kal\s+kaun\s*sa\s+din\s+tha)\b""", RegexOption.IGNORE_CASE),
  )
  private val DATE_TIME_TIME_PATTERNS = listOf(
    Regex("""\b(what\s+time\s+is\s+it|what's\s+the\s+time|current\s+time|tell\s+me\s+the\s+time)\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(abhi\s+)?(time|samay)\s+kya\s+(hai|h|he|hua)\b""", RegexOption.IGNORE_CASE),
    Regex("""\bkitne?\s+baje\s*(hai|h|he|hain)?\b""", RegexOption.IGNORE_CASE),
  )

  // --- Deterministic Common Logic ---
  private val COMPARE_NUMBERS_REGEX = Regex(
    """(?:which\s+is\s+(bigger|greater|larger|smaller|less|higher|lower)|compare)\s*[:\s]*(-?\d+(?:\.\d+)?)\s*(?:or|and|vs\.?|ya)\s*(-?\d+(?:\.\d+)?)\s*\??$""",
    RegexOption.IGNORE_CASE,
  )
  private val HINGLISH_COMPARE_REGEX = Regex(
    """^(-?\d+(?:\.\d+)?)\s*(?:or|aur|ya|vs\.?)\s*(-?\d+(?:\.\d+)?)\s*(?:me|mein|se)\s*(?:kaun|kon)\s*(bada|badi|chhota|chota|jyada|zyada|kam)\s*(?:hai|h|he)?\s*\??$""",
    RegexOption.IGNORE_CASE,
  )
  private val PERCENT_OF_REGEX = Regex(
    """^(?:what\s+is\s+|find\s+|calculate\s+)?(\d+(?:\.\d+)?)\s*%\s*of\s*(\d+(?:\.\d+)?)\s*\??$""",
    RegexOption.IGNORE_CASE,
  )
  private val HINGLISH_PERCENT_REGEX = Regex(
    """^(\d+(?:\.\d+)?)\s*(?:ka|ke|ki)\s*(\d+(?:\.\d+)?)\s*(?:%|percent|pratishat)\s*(?:kitna|kya)?(?:\s+hota|\s+hai|\s+h)*\s*\??$""",
    RegexOption.IGNORE_CASE,
  )
  private val DISCOUNT_REGEX = Regex(
    """^(\d+(?:\.\d+)?)\s*%\s*(?:discount|off)\s*on\s*(\d+(?:\.\d+)?)\s*\??$""",
    RegexOption.IGNORE_CASE,
  )
  private val LEAP_YEAR_REGEX = Regex(
    """^(?:is\s+)?(\d{3,4})\s+(?:a\s+)?leap\s+year(?:\s+hai|\s+kya|\s+or\s+not)*\s*\??$""",
    RegexOption.IGNORE_CASE,
  )
  private val HOURS_TO_MINUTES_REGEX = Regex(
    """^how\s+many\s+minutes\s+(?:are\s+)?in\s+(\d+(?:\.\d+)?)\s+hours?\s*\??$""",
    RegexOption.IGNORE_CASE,
  )
  private val EMBEDDED_MATH_REGEX = Regex(
    """^(?:what\s+is|calculate|solve|compute|eval|evaluate|find)?\s*([0-9]+(?:\.[0-9]+)?(?:\s*[+\-*/^×÷%]\s*[0-9()]+(?:\.[0-9]+)?)+)\s*(?:kitna\s+hota\s+hai|kitna\s+hai|kitna|equal\s+to|=|\?)?\s*$""",
    RegexOption.IGNORE_CASE,
  )
  private val ASKS_FOR_STEPS_REGEX = Regex(
    """\b(step|steps|explain|samjhao|kaise|method|derivation|proof|why)\b""",
    RegexOption.IGNORE_CASE,
  )

  private val ONLINE_TRIGGER_REGEX = Regex(
    """\b(who\s+is|who\s+was|what\s+is|what\s+are|where\s+is|when\s+did|when\s+was|capital\s+of|president\s+of|prime\s+minister|chief\s+minister|population\s+of|founder\s+of|ceo\s+of|history\s+of|meaning\s+of|facts?\s+about|tell\s+me\s+about|kya\s+hai|kya\s+hota\s+hai|kya\s+hoti\s+hai|kaun\s+hai|kon\s+hai|kaha\s+hai|kahan\s+hai|kab\s+hua|ke\s+bare\s+me|ke\s+baare\s+mein)\b""",
    RegexOption.IGNORE_CASE,
  )

  private val ONLINE_SKIP_REGEX = Regex(
    """\b(weather|mausam|temperature|forecast|rain|barish|live\s+score|match\s+score|cricket\s+score|ipl|stock\s+price|share\s+price|gold\s+rate|silver\s+rate|petrol\s+price|diesel\s+price|bitcoin\s+price|dollar\s+rate|exchange\s+rate|sensex|nifty|breaking\s+news|today'?s?\s+news|aaj\s+ki\s+news|latest\s+news|mera|meri|mere|mujhe|mereko|my\s+|i\s+am|i'm|i\s+have|i\s+feel|should\s+i|help\s+me|suggest|recommend|advice|kya\s+karu|kya\s+karoon|kaise\s+karu|kaise\s+sikhu|sikhni|sikhna|bored|sad|angry|tired|miss\s+you|love\s+you|joke|jokes|shayari|riddle|paheli|headache|bukhar|fever|dard|cough|khansi|jukam|ilaj)\b""",
    RegexOption.IGNORE_CASE,
  )

  private val LIVE_OR_CURRENT_REGEX = Regex(
    """\b(weather|mausam|mosam|temperature|forecast|humidity|rain|barish|baarish|live\s+score|cricket\s+score|match\s+score|ipl|stock\s+price|share\s+price|gold\s+rate|silver\s+rate|petrol\s+price|diesel\s+price|bitcoin\s+price|dollar\s+rate|exchange\s+rate|breaking\s+news|today'?s?\s+news|aaj\s+ki\s+news|latest\s+news|aaj\s+ki\s+taza\s+khabar|who\s+won\s+(?:yesterday|last\s+night)|current\s+(?:prime\s+minister|president|chief\s+minister|ceo|governor|captain)|present\s+(?:prime\s+minister|president|chief\s+minister)|202[5-9])\b""",
    RegexOption.IGNORE_CASE,
  )

  private val PERSONAL_CONVO_SKIP_REGEX = Regex(
    """\b(mera|meri|mere|mujhe|mereko|my\s+|i\s+am|i'm|i\s+have|i\s+feel|bored|sad|angry|tired|miss\s+you|love\s+you|joke|jokes|shayari|riddle|paheli)\b""",
    RegexOption.IGNORE_CASE,
  )

  fun classifyTask(prompt: String): ChatTaskKind {
    val trimmed = prompt.trim()
    if (trimmed.isEmpty()) return ChatTaskKind.GENERAL
    val lower = trimmed.lowercase()

    if (
      SHORT_LETTER_PHRASE.containsMatchIn(lower) ||
      REVERSE_LETTER_PHRASE.containsMatchIn(lower) ||
      TO_ROLE_LETTER_PHRASE.containsMatchIn(lower)
    ) {
      return ChatTaskKind.LETTER_OR_EMAIL
    }

    val tokens = WORD_REGEX.findAll(lower).map { it.value }.toSet()
    val hasStrongLetter = tokens.any { it in STRONG_LETTER_NOUNS } &&
      tokens.any { it in LETTER_ACTION_VERBS }
    if (hasStrongLetter) return ChatTaskKind.LETTER_OR_EMAIL

    val hasExplicitCodeFence = lower.contains("```")
    val hasStrongCoding = tokens.any { it in STRONG_CODING_KEYWORDS } ||
      lower.contains("write a program") ||
      lower.contains("write code") ||
      lower.contains("hello world") ||
      STANDALONE_C_REGEX.containsMatchIn(lower) ||
      GO_LANG_REGEX.containsMatchIn(lower) ||
      hasExplicitCodeFence

    val isFactualQuestion = NON_CODING_QUESTION_PREFIX.containsMatchIn(lower) &&
      !hasExplicitCodeFence &&
      tokens.none { it == "code" || it == "program" || it == "programming" || it == "wap" || it == "debug" }

    val hasAmbiguousCodingWithIntent = !isFactualQuestion &&
      tokens.any { it in AMBIGUOUS_CODING_TOPICS } &&
      tokens.any { it in CODING_INTENT_VERBS } &&
      (detectProgrammingLanguage(trimmed) != null ||
        tokens.any { it in setOf("program", "code", "script", "wap", "function", "print", "fibonacci", "palindrome", "factorial", "armstrong") })

    val hasWritingWord = tokens.any { it in WRITING_KEYWORDS }

    return when {
      hasStrongCoding || hasAmbiguousCodingWithIntent -> ChatTaskKind.CODING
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

  fun prefersDevanagariHindi(prompt: String): Boolean =
    prompt.any { it in '\u0900'..'\u097F' }

  fun isFollowUpReference(prompt: String): Boolean {
    val trimmed = prompt.trim().lowercase()
    if (trimmed.isEmpty()) return false
    val words = WORD_REGEX.findAll(trimmed).map { it.value }.toList()
    if (words.size <= 2 && words.any { it in SHORT_CONTINUATION_WORDS }) {
      return true
    }
    return FOLLOW_UP_PHRASES.any { trimmed.contains(it) }
  }

  fun isIdentityQuestion(prompt: String): Boolean {
    val trimmed = prompt.trim()
    if (trimmed.isEmpty()) return false
    val lower = trimmed.lowercase()
    if (
      lower.contains("letter") || lower.contains("email") || lower.contains("mail") ||
      lower.contains("application") || lower.contains("resume") || lower.contains("cv") ||
      lower.contains("essay") || lower.contains("code") || lower.contains("program") ||
      lower.contains("wap") || lower.contains("patra") || lower.contains("change ") ||
      lower.contains("rename")
    ) {
      return false
    }
    return IDENTITY_PATTERNS.any { it.containsMatchIn(trimmed) }
  }

  fun isSelfInfoQuestion(prompt: String): Boolean {
    val trimmed = prompt.trim()
    if (trimmed.isEmpty()) return false
    val lower = trimmed.lowercase()
    if (lower.contains("letter") || lower.contains("email") || lower.contains("resume") || lower.contains("code") || lower.contains("program")) {
      return false
    }
    return SELF_INFO_PATTERNS.any { it.containsMatchIn(trimmed) }
  }

  /**
   * Returns true only when a foreground, minimal-data online factual lookup (Wikipedia / DDG)
   * will genuinely improve accuracy — saving mobile data by skipping chat/code/math/letters.
   */
  fun shouldUseOnlineLookup(prompt: String, hasAttachments: Boolean = false): Boolean {
    if (hasAttachments) return false
    val trimmed = prompt.trim()
    if (trimmed.length < 4) return false
    if (classifyTask(trimmed) != ChatTaskKind.GENERAL) return false
    if (tryInstantReply(trimmed, hasAttachments = false) != null) return false
    if (isFollowUpReference(trimmed) && trimmed.split(Regex("\\s+")).size <= 4) return false
    if (ONLINE_SKIP_REGEX.containsMatchIn(trimmed)) return false
    val cleaned = com.example.data.ai.OnlineKnowledgeFetcher.cleanSearchQuery(trimmed)
    if (com.example.data.ai.OnlineKnowledgeFetcher.extractKeywords(cleaned).isEmpty()) return false
    return ONLINE_TRIGGER_REGEX.containsMatchIn(trimmed) || (trimmed.endsWith("?") && cleaned.split(Regex("\\s+")).size <= 6)
  }

  /**
   * Returns true ONLY for live/real-time/current-officeholder queries that an offline
   * static model cannot possibly know up-to-date — so ordinary offline questions use 0 bytes
   * upfront and only fall back online post-inference if the local model doesn't know.
   */
  fun requiresPreInferenceOnlineLookup(prompt: String, hasAttachments: Boolean = false): Boolean {
    if (hasAttachments) return false
    val trimmed = prompt.trim()
    if (trimmed.length < 4) return false
    if (classifyTask(trimmed) != ChatTaskKind.GENERAL) return false
    if (tryInstantReply(trimmed, hasAttachments = false) != null) return false
    if (PERSONAL_CONVO_SKIP_REGEX.containsMatchIn(trimmed)) return false
    if (!LIVE_OR_CURRENT_REGEX.containsMatchIn(trimmed)) return false
    val weatherCity = com.example.data.ai.OnlineKnowledgeFetcher.extractWeatherCity(trimmed)
    val cleaned = weatherCity ?: com.example.data.ai.OnlineKnowledgeFetcher.cleanSearchQuery(trimmed)
    return com.example.data.ai.OnlineKnowledgeFetcher.extractKeywords(cleaned).isNotEmpty()
  }

  /**
   * Returns true if post-inference online fallback is permitted when the offline model is
   * uncertain, low-confidence, or unable to verify a factual answer.
   */
  fun canUseOnlineFallback(prompt: String, hasAttachments: Boolean = false): Boolean {
    if (hasAttachments) return false
    val trimmed = prompt.trim()
    if (trimmed.length < 4) return false
    if (classifyTask(trimmed) != ChatTaskKind.GENERAL) return false
    if (tryInstantReply(trimmed, hasAttachments = false) != null) return false
    if (PERSONAL_CONVO_SKIP_REGEX.containsMatchIn(trimmed)) return false
    val weatherCity = com.example.data.ai.OnlineKnowledgeFetcher.extractWeatherCity(trimmed)
    val cleaned = weatherCity ?: com.example.data.ai.OnlineKnowledgeFetcher.cleanSearchQuery(trimmed)
    return com.example.data.ai.OnlineKnowledgeFetcher.extractKeywords(cleaned).isNotEmpty()
  }

  /**
   * Unified offline question-understanding & deterministic verification entry point.
   * Handles identity/human talk, exact math, Physics, Electronics, Chemistry, multi-part
   * numericals, and ambiguity clarification (never guessing missing values).
   */
  fun buildVerifiedInstantReply(
    prompt: String,
    history: List<ChatMessage> = emptyList(),
    hasImages: Boolean = false,
    hasAttachedDocs: Boolean = false,
    nowMillis: Long = System.currentTimeMillis(),
    allowOnlineFallback: Boolean = false,
  ): String? {
    val trimmed = prompt.trim()
    if (trimmed.isEmpty()) return null

    // Fast path for identity, self-info, greetings, date/time, common logic, bare arithmetic
    if (!hasImages && !hasAttachedDocs) {
      tryInstantReply(trimmed, hasAttachments = false, nowMillis = nowMillis)?.let { return it }
    }

    // Handle natural pushbacks ("mere ko answer do", "answer do", or bare "why" after an "I don't know." reply)
    if (!hasImages && !hasAttachedDocs) {
      val lowerTrim = trimmed.lowercase(Locale.ROOT)
      val lastAssistant = history.lastOrNull { it.role == MessageRole.ASSISTANT }?.content?.trim()?.lowercase(Locale.ROOT).orEmpty()
      val prevWasWeakOrRefusal = lastAssistant.startsWith("i don't know") ||
        lastAssistant == "why?" ||
        lastAssistant.contains("don't know what you were asked") ||
        lastAssistant.contains("please provide more details")
      val isDemandAnswer = DEMAND_ANSWER_REGEX.matches(lowerTrim)
      val isBareWhyAfterRefusal = Regex("""^why[\s?.!]*$""").matches(lowerTrim) && prevWasWeakOrRefusal
      if (isDemandAnswer || isBareWhyAfterRefusal) {
        val isHi = prefersHinglish(trimmed) || prefersDevanagariHindi(trimmed) ||
          history.any { it.role == MessageRole.USER && prefersHinglish(it.content) }
        return if (isHi) {
          "Sorry! Pichhle message me mujhe koi clear sawal nahi mila tha isliye main seedha jawab nahi de paayi. Aap apna sawal (math, coding, science, letter, ya normal baat) poora likh do — main turant sahi aur complete jawab dungi!"
        } else {
          "Sorry about that! I didn't see a clear question in the previous message. Please write your full question (math, coding, science, writing, or everyday help) and I'll give you a clear, complete answer."
        }
      }

      // Catch bare aspect-only queries like "question type btaoo only" when NO topic exists in history yet
      val normalizedBare = QuestionUnderstandingEngine.normalizeQuestion(trimmed).first
      val bareTokens = WORD_REGEX.findAll(normalizedBare.lowercase(Locale.ROOT)).map { it.value }.toList()
      val bareAspectWords = setOf(
        "question", "questions", "type", "types", "batao", "bataiye", "only", "sirf",
        "bas", "pattern", "syllabus", "chapter", "chapters", "topic", "topics", "notes",
        "marks", "weightage", "format", "answer", "answers", "tell", "me", "give", "show",
      )
      if (
        bareTokens.isNotEmpty() &&
        bareTokens.size <= 5 &&
        bareTokens.any { it == "type" || it == "types" || it == "pattern" || it == "syllabus" || it == "weightage" } &&
        bareTokens.all { it in bareAspectWords }
      ) {
        val resolvedTopic = ContextResolver.resolve(normalizedBare, history).activeTopic
        val hasSubstantiveAssistant = history.any {
          it.role == MessageRole.ASSISTANT &&
            it.content.length >= 60 &&
            !it.content.contains("please provide the question", ignoreCase = true)
        }
        if (resolvedTopic.isBlank() && !hasSubstantiveAssistant) {
          val isHi = prefersHinglish(normalizedBare) || prefersDevanagariHindi(trimmed)
          return if (isHi) {
            "Aap kis exam, board, class ya subject ke baare me pooch rahe hain? (Jaise: *UP Board Class 10 Science*, *Maths*, ya koi chapter batayein — main turant exact jawab dungi!)"
          } else {
            "Which exam, board, class, or subject are you asking about? For example, mention *UP Board Class 10 Science* or a specific topic and I'll list it right away."
          }
        }
      }
    }

    val analysis = QuestionUnderstandingEngine.analyze(
      rawQuestion = trimmed,
      history = history,
      hasImages = hasImages,
      hasAttachedDocs = hasAttachedDocs,
    )

    // Ask for clarification on genuinely ambiguous / underspecified requests instead of guessing
    if (analysis.needsClarification && !analysis.clarificationMessage.isNullOrBlank()) {
      return analysis.clarificationMessage
    }

    // Common-sense reasoning, logical deduction, impossible-premise & live/private offline gate
    val csResult = CommonSenseEngine.evaluate(
      analysis = analysis,
      hasAttachedDocs = hasAttachedDocs,
      hasOnlineContext = allowOnlineFallback,
    )
    if (csResult.kind != CommonSenseKind.NONE && csResult.response.isNotBlank()) {
      return csResult.response
    }

    // Never intercept coding/writing/letter prompts as pure math
    if (classifyTask(analysis.normalizedQuestion) != ChatTaskKind.GENERAL) {
      return null
    }

    // Multi-part numerical questions: solve all parts ONLY if every part is deterministically verified
    if (analysis.subQuestions.size >= 2) {
      val solvedParts = analysis.subQuestions.map { part ->
        val subAnalysis = QuestionUnderstandingEngine.analyze(
          rawQuestion = part.text,
          history = history,
          hasImages = hasImages,
          hasAttachedDocs = hasAttachedDocs,
        )
        val sol = ScientificSolverEngine.trySolve(subAnalysis)
        Triple(part, subAnalysis, sol)
      }
      if (solvedParts.all { it.third != null && it.third!!.isIndependentlyVerified }) {
        return buildString {
          solvedParts.forEachIndexed { idx, (part, subAnalysis, sol) ->
            if (idx > 0) append("\n\n---\n\n")
            append("### ${part.label}\n")
            append(ScientificSolverEngine.formatSolution(sol!!, subAnalysis.answerFormat, analysis.language))
          }
        }
      }
      return null
    }

    // Single numerical / scientific question solved & back-checked locally
    val solution = ScientificSolverEngine.trySolve(analysis)
    if (solution != null && solution.isIndependentlyVerified) {
      return buildString {
        if (analysis.detectedCorrections.isNotEmpty()) {
          append("_Interpreted: ${analysis.normalizedQuestion}_\n\n")
        }
        append(ScientificSolverEngine.formatSolution(solution, analysis.answerFormat, analysis.language))
      }
    }

    return null
  }

  /**
   * Deterministic instant replies for Seetal identity, complete self-knowledge, natural human
   * conversation (greetings/small talk/thanks/bye), exact date/time, and common-sense logic/math.
   */
  fun tryInstantReply(
    prompt: String,
    hasAttachments: Boolean = false,
    nowMillis: Long = System.currentTimeMillis(),
  ): String? {
    val trimmed = prompt.trim()
    if (trimmed.isEmpty() || hasAttachments) return null
    val isHi = prefersDevanagariHindi(trimmed)
    val isHinglish = prefersHinglish(trimmed) || isHi

    // 1. Identity ("Seetal")
    if (isIdentityQuestion(trimmed)) {
      return when {
        isHi ->
          "मेरा नाम **Seetal** है। मैं आपका स्मार्ट AI असिस्टेंट हूँ — सवालों के जवाब, कोडिंग, लेटर/ईमेल, गणित, डॉक्यूमेंट्स और रोज़मर्रा के कामों में आपकी मदद कर सकती हूँ।"
        isHinglish ->
          "Mera naam **Seetal** hai! Main aapka friendly AI assistant hoon — normal chat, coding, letters/emails, math, PDF/documents aur daily sawalon me aapki madad kar sakti hoon."
        else ->
          "My name is **Seetal**! I'm your friendly AI assistant — I can help with questions, coding, letters and emails, math, documents, and everyday conversations."
      }
    }

    // 2. Complete self-knowledge & how to teach Seetal
    if (isSelfInfoQuestion(trimmed)) {
      return when {
        isHi ->
          "मैं **Seetal** हूँ, आपका लोकल-फर्स्ट Android AI असिस्टेंट।\n\n" +
            "- **मैं क्या कर सकती हूँ:** नॉर्मल चैट, कोडिंग, ईमेल/लेटर लिखना, गणित (exact local engine), PDF/DOCX/XLSX/PPTX/TXT/CSV सवाल-जवाब, Gemma 4 E2B Vision + ऑफ़लाइन OCR और 15 AI Tools।\n" +
            "- **मुझे कैसे सिखाएँ:** साइड मेन्यू में **Memory** खोलकर अपनी पसंद और नियम सेव करें (जैसे *\"हमेशा छोटे बुलेट पॉइंट्स में जवाब दो\"*)।\n" +
            "- **इंटरनेट और प्राइवेसी:** कोई फालतू बैकग्राउंड ट्रैकिंग नहीं होती। सिर्फ जवाब देते समय (हल्का 1–5 KB डेटा) और AI मॉडल डाउनलोड/लोड होते समय बैकग्राउंड में इंटरनेट यूज़ हो सकता है (Settings में बंद कर सकते हैं)।\n" +
            "- **लिमिट और स्टोरेज:** सवाल पूछने की कोई limit नहीं है; पुरानी चैट/फोटो/PDF 7 दिन बाद अपने आप साफ हो जाते हैं।"
        isHinglish ->
          "Main **Seetal** hoon — aapka smart, local-first Android AI assistant!\n\n" +
            "- **Main kya kar sakti hoon:** Human jaisi normal chat, coding, Writing Mail (document + conditions), exact math solver, PDF/DOCX/XLSX/PPTX/TXT/CSV Q&A, Gemma 4 E2B Vision + offline OCR, aur 15 AI Tools.\n" +
            "- **Mujhe kaise sikhaayein:** Menu me **Memory** open karke apne rules/facts add karein (jaise *\"Hamesha short aur clear Hinglish me jawab do\"* ya apni study/work details). Main aapke saved rules follow karungi.\n" +
            "- **Internet & Privacy:** Main **idle background me internet use nahi karti**. Sirf answer dete time factual quick facts (~1–5 KB) aur AI model download/load hote time background internet continue ho sakta hai — ise aap **Settings → Online quick facts** se off bhi kar sakte hain.\n" +
            "- **Limits & Storage:** Questions poochne ki koi limit nahi hai (unlimited!). Chats, photos aur PDFs default **7 days** baad auto-delete ho jaate hain."
        else ->
          "I'm **Seetal**, your smart, local-first Android AI assistant!\n\n" +
            "- **What I can do:** Natural chat, coding, document-based email writing, exact math solving, PDF/DOCX/XLSX/PPTX/TXT/CSV Q&A, Gemma 4 E2B Vision + offline OCR, and 15 AI Tools.\n" +
            "- **How to teach me:** Open **Memory** from the menu and save your own preferences, tone rules, or personal facts (for example, *\"Explain simply with short bullet points\"*).\n" +
            "- **Internet & Privacy:** I never run idle background trackers. Internet is only used during active answers (~1–5 KB quick facts) and AI model downloads/loading (which can finish even in the background), and you can toggle quick facts off in **Settings**.\n" +
            "- **Limits & Storage:** Unlimited questions with no daily cap. Old chats, photos, and PDFs auto-delete after **7 days** by default to keep storage light."
      }
    }

    // 3. Natural human conversation (greetings, small talk, thanks, goodbye)
    if (GREETING_ONLY_REGEX.matches(trimmed)) {
      val lower = trimmed.lowercase()
      return when {
        lower.contains("good morning") || lower == "gm" ->
          if (isHinglish) "Good morning! Kaise ho? Aaj main kya help karoon?" else "Good morning! How are you doing today? What can I help you with?"
        lower.contains("good afternoon") ->
          "Good afternoon! Bataiye, aaj kya madad chahiye?"
        lower.contains("good evening") ->
          "Good evening! How's your day going? Kuch poochna hai kya?"
        lower.contains("good night") || lower == "gn" ->
          if (isHinglish) "Good night! Sweet dreams, kal milte hain." else "Good night! Sleep well, talk to you anytime."
        lower.contains("namaste") || lower.contains("namaskar") || lower.contains("pranam") ->
          "Namaste! Main Seetal hoon — kaise hain aap? Bataiye kya help karoon?"
        lower.contains("salaam") || lower.contains("salam") || lower.contains("assalam") ->
          "Walaikum assalam! Main Seetal hoon — bataiye kya madad karoon?"
        isHinglish ->
          "Hey! Main Seetal hoon. Batao, kya haal hai aur aaj kis cheez me help chahiye?"
        else ->
          "Hey! I'm Seetal. Good to hear from you — what's on your mind today?"
      }
    }

    if (HOW_ARE_YOU_REGEX.matches(trimmed)) {
      val lower = trimmed.lowercase()
      return when {
        lower.contains("kya kar rah") || lower.contains("what are you doing") ->
          if (isHinglish) "Bas aapka hi intezaar kar rahi thi! Batao kya kaam hai ya kis topic par baat karni hai?"
          else "Just here and ready to help you! What are you working on today?"
        lower.contains("hal") || lower.contains("haal") || lower.contains("chal raha") ||
          lower.contains("sunao") || lower.contains("aur batao") || lower.contains("or batao") ->
          "Sab badhiya hai! Aap batao, aapke kya haal chaal hain? Aaj kis cheez me help chahiye?"
        isHinglish ->
          "Main bilkul theek hoon, shukriya poochne ke liye! Aap kaise ho? Aaj kis cheez me help chahiye?"
        else ->
          "I'm doing great, thanks for asking! How are you doing? Anything I can help you with today?"
      }
    }

    if (THANKS_REGEX.matches(trimmed)) {
      return if (isHinglish) {
        "Arre koi baat nahi! Aur kuch chahiye to bas pooch lena."
      } else {
        "You're welcome! Let me know anytime if you need anything else."
      }
    }

    if (BYE_REGEX.matches(trimmed)) {
      return if (isHinglish) {
        "Bye! Apna khayal rakhna, jab bhi zaroorat ho aa jana."
      } else {
        "Bye! Take care, and come back anytime you need help."
      }
    }

    if (POSITIVE_ACK_REGEX.matches(trimmed)) {
      val lower = trimmed.lowercase()
      return when {
        lower in setOf("ok", "okay", "theek hai", "thik hai", "accha", "acha", "hmm", "hmm+", "oh", "ohh") ->
          if (isHinglish) "Theek hai! Aur kuch poochna ho ya kaam ho to batao." else "Got it! Let me know what you'd like to do next."
        else ->
          if (isHinglish) "Khushi hui sunke! Batao aage kya help karoon?" else "Glad that helped! What would you like to do next?"
      }
    }

    // 4. Real device date / day / time
    if (classifyTask(trimmed) == ChatTaskKind.GENERAL) {
      val wantsTomorrow = TOMORROW_DAY_PATTERNS.any { it.containsMatchIn(trimmed) }
      val wantsYesterday = YESTERDAY_DAY_PATTERNS.any { it.containsMatchIn(trimmed) }
      if (wantsTomorrow || wantsYesterday) {
        val cal = Calendar.getInstance().apply {
          timeInMillis = nowMillis
          add(Calendar.DAY_OF_YEAR, if (wantsTomorrow) 1 else -1)
        }
        val text = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(cal.time)
        return if (wantsTomorrow) {
          if (isHinglish) "Kal **$text** hai." else "Tomorrow is **$text**."
        } else {
          if (isHinglish) "Kal **$text** tha." else "Yesterday was **$text**."
        }
      }

      val wantsDate = DATE_TIME_DATE_PATTERNS.any { it.containsMatchIn(trimmed) }
      val wantsTime = DATE_TIME_TIME_PATTERNS.any { it.containsMatchIn(trimmed) }
      if (wantsDate || wantsTime) {
        val date = Date(nowMillis)
        val dateText = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(date)
        val timeText = SimpleDateFormat("h:mm a", Locale.ENGLISH).format(date)
        return when {
          wantsDate && wantsTime -> if (isHinglish) "Aaj **$dateText** hai aur abhi time **$timeText** ho raha hai."
            else "Today is **$dateText**, and the current time is **$timeText**."
          wantsDate -> if (isHinglish) "Aaj **$dateText** hai." else "Today is **$dateText**."
          else -> if (isHinglish) "Abhi **$timeText** ho rahe hain." else "The current time is **$timeText**."
        }
      }
    }

    // 5. Common Logic helpers (fixes classic small-LLM mistakes like "9.11 > 9.9")
    tryCommonLogic(trimmed, isHinglish)?.let { return it }

    // 6. Exact deterministic math solving
    if (!ASKS_FOR_STEPS_REGEX.containsMatchIn(trimmed) && classifyTask(trimmed) != ChatTaskKind.CODING) {
      val directMath = LocalMathEngine.solve(trimmed)
      if (directMath != null && directMath.isSolvedLocally) {
        return "${directMath.stepsMarkdown}\n\n**Answer:** ${directMath.headlineResult}"
      }
      val embedded = EMBEDDED_MATH_REGEX.matchEntire(trimmed)?.groupValues?.getOrNull(1)?.trim()
      if (!embedded.isNullOrBlank()) {
        val solved = LocalMathEngine.solve(embedded)
        if (solved != null && solved.isSolvedLocally) {
          return "**$embedded = ${solved.headlineResult}**"
        }
      }
    }

    return null
  }

  private fun tryCommonLogic(prompt: String, isHinglish: Boolean): String? {
    // Numeric comparison (e.g., "which is bigger: 9.11 or 9.9", "9.11 ya 9.9 me kaun bada hai")
    COMPARE_NUMBERS_REGEX.find(prompt)?.let { m ->
      val mode = m.groupValues[1].lowercase()
      val a = m.groupValues[2].toBigDecimalOrNull() ?: return null
      val b = m.groupValues[3].toBigDecimalOrNull() ?: return null
      return formatComparison(a, b, askSmaller = mode == "smaller" || mode == "less" || mode == "lower", isHinglish = isHinglish)
    }
    HINGLISH_COMPARE_REGEX.find(prompt)?.let { m ->
      val a = m.groupValues[1].toBigDecimalOrNull() ?: return null
      val b = m.groupValues[2].toBigDecimalOrNull() ?: return null
      val word = m.groupValues[3].lowercase()
      return formatComparison(a, b, askSmaller = word == "chhota" || word == "chota" || word == "kam", isHinglish = true)
    }

    // Percentages & discounts
    PERCENT_OF_REGEX.matchEntire(prompt)?.let { m ->
      val pct = m.groupValues[1].toDoubleOrNull() ?: return null
      val base = m.groupValues[2].toDoubleOrNull() ?: return null
      val res = NUMBER_FMT.format(pct * base / 100.0)
      return "**$pct% of $base = $res**"
    }
    HINGLISH_PERCENT_REGEX.matchEntire(prompt)?.let { m ->
      val base = m.groupValues[1].toDoubleOrNull() ?: return null
      val pct = m.groupValues[2].toDoubleOrNull() ?: return null
      val res = NUMBER_FMT.format(pct * base / 100.0)
      return "**$base ka $pct% = $res**"
    }
    DISCOUNT_REGEX.matchEntire(prompt)?.let { m ->
      val pct = m.groupValues[1].toDoubleOrNull() ?: return null
      val price = m.groupValues[2].toDoubleOrNull() ?: return null
      val off = price * pct / 100.0
      val finalPrice = price - off
      return "**Discount:** ${NUMBER_FMT.format(off)}\n**Final Price:** ${NUMBER_FMT.format(finalPrice)} ($price − $pct%)"
    }

    // Leap year logic
    LEAP_YEAR_REGEX.matchEntire(prompt)?.let { m ->
      val year = m.groupValues[1].toIntOrNull() ?: return null
      val isLeap = (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)
      return if (isLeap) {
        if (isHinglish) "Haan, **$year** ek **leap year** hai (is saal 366 din hote hain, February 29 din ka hota hai)."
        else "Yes, **$year** is a **leap year** (366 days, February has 29 days)."
      } else {
        if (isHinglish) "Nahi, **$year** leap year nahi hai (is saal 365 din hote hain)."
        else "No, **$year** is not a leap year (it has 365 days)."
      }
    }

    // Hours to minutes
    HOURS_TO_MINUTES_REGEX.matchEntire(prompt)?.let { m ->
      val hrs = m.groupValues[1].toDoubleOrNull() ?: return null
      val mins = NUMBER_FMT.format(hrs * 60.0)
      return "**${NUMBER_FMT.format(hrs)} hours = $mins minutes**"
    }

    return null
  }

  private fun formatComparison(a: BigDecimal, b: BigDecimal, askSmaller: Boolean, isHinglish: Boolean): String {
    val cmp = a.compareTo(b)
    if (cmp == 0) {
      return if (isHinglish) "**${a.stripTrailingZeros().toPlainString()}** aur **${b.stripTrailingZeros().toPlainString()}** dono barabar (equal) hain."
      else "**${a.stripTrailingZeros().toPlainString()}** and **${b.stripTrailingZeros().toPlainString()}** are equal."
    }
    val winner = if (askSmaller) (if (cmp < 0) a else b) else (if (cmp > 0) a else b)
    val other = if (winner === a) b else a
    val diff = a.subtract(b).abs().stripTrailingZeros().toPlainString()
    val wStr = winner.stripTrailingZeros().toPlainString()
    val oStr = other.stripTrailingZeros().toPlainString()
    return if (isHinglish) {
      if (askSmaller) "**$wStr**, $oStr se chhota hai (difference: $diff)."
      else "**$wStr**, $oStr se bada hai (difference: $diff)."
    } else {
      if (askSmaller) "**$wStr** is smaller than **$oStr** (by $diff)."
      else "**$wStr** is greater than **$oStr** (by $diff)."
    }
  }

  fun detectProgrammingLanguage(prompt: String): String? {
    val lower = prompt.lowercase()
    for ((token, label) in LANGUAGE_DISPLAY_NAMES) {
      if (lower.contains(token)) return label
    }
    if (STANDALONE_C_REGEX.containsMatchIn(prompt) || lower.trim().endsWith(" c")) {
      return "C"
    }
    if (GO_LANG_REGEX.containsMatchIn(prompt)) {
      return "Go"
    }
    return null
  }

  private val COMPLEX_CODING_REGEX = Regex(
    """\b(dijkstra|bellman|floyd|kruskal|prim|tarjan|topological|knapsack|backtracking|branch\s+and\s+bound|dynamic\s+programming|dp|segment\s+tree|fenwick|binary\s+indexed\s+tree|avl|red[- ]black|b[- ]tree|trie|lru\s+cache|lfu\s+cache|thread[- ]pool|threadpool|concurrency|multithread|multi[- ]thread|mutex|semaphore|deadlock|rate\s+limiter|system\s+design|architecture|clean\s+architecture|mvvm|microservice|rest\s+api|graphql|websocket|serializer|parser|lexer|compiler|interpreter|state\s+machine|jetpack\s+compose|coroutines|retrofit|room|multi[- ]?class|multiple\s+(?:files|classes|modules)|end[- ]to[- ]end|from\s+scratch|production[- ]grade|production\s+ready|full\s+(?:app|code|program|implementation|project|solution)|complete\s+(?:app|implementation|project|system)|advanced|complex|long\s+code|hard\s+(?:code|coding|problem)|high[- ]level|lamba|bada|optimized)\b""",
    RegexOption.IGNORE_CASE,
  )

  fun isComplexOrLongCodingRequest(prompt: String): Boolean {
    val clean = prompt.trim()
    if (clean.isEmpty()) return false
    return COMPLEX_CODING_REGEX.containsMatchIn(clean) || clean.length >= 220
  }

  private val UP_BOARD_REGEX = Regex("""\bup\s+board\b""", RegexOption.IGNORE_CASE)
  private val MP_BOARD_REGEX = Regex("""\bmp\s+board\b""", RegexOption.IGNORE_CASE)
  private val BIHAR_BOARD_REGEX = Regex("""\bbihar\s+board\b""", RegexOption.IGNORE_CASE)
  private val RBSE_REGEX = Regex("""\brbse\b""", RegexOption.IGNORE_CASE)
  private val HBSE_REGEX = Regex("""\bhbse\b""", RegexOption.IGNORE_CASE)
  private val SELF_CONTAINED_TOPIC_PREFIX_REGEX = Regex(
    """^(?:what\s+(?:is|are|was|were)|who\s+(?:is|was|are|were)|define|explain|describe)\s+.+""",
    RegexOption.IGNORE_CASE,
  )
  private val DANGLING_PRONOUN_REGEX = Regex(
    """\b(it|its|that|this|they|them|their|iska|iski|iske|uska|uski|uske)\b""",
    RegexOption.IGNORE_CASE,
  )
  private val TOPIC_OVERLAP_STOP_WORDS = setOf(
    "what", "who", "when", "where", "which", "whom", "whose", "why", "how",
    "define", "explain", "describe", "simply", "short", "brief", "briefly",
    "detail", "details", "please", "hindi", "hinglish", "english", "about",
    "this", "that", "with", "from", "into", "mean", "meaning",
  )

  private fun isSelfContainedUnrelatedTopic(
    normalizedQuestion: String,
    history: List<ChatMessage>,
  ): Boolean {
    val clean = normalizedQuestion.trim()
    if (clean.isEmpty()) return false
    if (ContextResolver.isPastChatRecall(clean) || isFollowUpReference(clean)) return false
    if (!SELF_CONTAINED_TOPIC_PREFIX_REGEX.containsMatchIn(clean)) return false
    if (DANGLING_PRONOUN_REGEX.containsMatchIn(clean)) return false

    val contentWords = WORD_REGEX.findAll(clean.lowercase())
      .map { it.value }
      .filter { it.length >= 4 && it !in TOPIC_OVERLAP_STOP_WORDS }
      .distinct()
      .toList()
    if (contentWords.isEmpty()) return false

    val recentHistoryText = history.takeLast(8)
      .joinToString(" ") { it.content }
      .lowercase()
    return contentWords.none { recentHistoryText.contains(it) }
  }

  fun normalizePromptForModel(prompt: String, taskKind: ChatTaskKind): String {
    val clean = prompt.trim()
    if (taskKind == ChatTaskKind.CODING) {
      if (!WAP_REGEX.containsMatchIn(clean)) return clean
      val withoutOnlyWap = clean.replace(WAP_REGEX, "").trim()
      if (withoutOnlyWap.isEmpty()) {
        return "Write a complete, compilable example program in C that prints \"Hello, World!\" and adds two numbers, with sample output."
      }
      return clean.replace(WAP_REGEX, "Write a complete program")
    }

    var expanded = clean
    if (UP_BOARD_REGEX.containsMatchIn(expanded) &&
      !expanded.contains("uttar pradesh", ignoreCase = true) &&
      !expanded.contains("upmsp", ignoreCase = true)
    ) {
      expanded = UP_BOARD_REGEX.replace(expanded, "UP Board (UPMSP, Uttar Pradesh Board)")
    }
    if (MP_BOARD_REGEX.containsMatchIn(expanded) &&
      !expanded.contains("madhya pradesh", ignoreCase = true)
    ) {
      expanded = MP_BOARD_REGEX.replace(expanded, "MP Board (MPBSE, Madhya Pradesh Board)")
    }
    if (BIHAR_BOARD_REGEX.containsMatchIn(expanded) &&
      !expanded.contains("bseb", ignoreCase = true)
    ) {
      expanded = BIHAR_BOARD_REGEX.replace(expanded, "Bihar Board (BSEB)")
    }
    if (RBSE_REGEX.containsMatchIn(expanded) &&
      !expanded.contains("rajasthan", ignoreCase = true)
    ) {
      expanded = RBSE_REGEX.replace(expanded, "RBSE (Rajasthan Board)")
    }
    if (HBSE_REGEX.containsMatchIn(expanded) &&
      !expanded.contains("haryana", ignoreCase = true)
    ) {
      expanded = HBSE_REGEX.replace(expanded, "HBSE (Haryana Board)")
    }
    return expanded
  }

  fun defaultStandbySystemInstruction(nowMillis: Long = System.currentTimeMillis()): String {
    val todayText = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(Date(nowMillis))
    return "You are $ASSISTANT_NAME, a smart, helpful assistant. Date: $todayText. Give a clear, logical, practical answer. No fake confidence % or sources; say if unsure. Never echo the question."
  }

  fun buildPlan(
    prompt: String,
    history: List<ChatMessage>,
    userTemperature: Float,
    userMaxOutputTokens: Int,
    hasAttachedDocs: Boolean,
    hasImages: Boolean,
    modelContextWindow: Int,
    nowMillis: Long = System.currentTimeMillis(),
    onlineContext: String = "",
  ): ChatExecutionPlan {
    val analysis = QuestionUnderstandingEngine.analyze(
      rawQuestion = prompt,
      history = history,
      hasImages = hasImages,
      hasAttachedDocs = hasAttachedDocs,
    )
    val followUp = ContextResolver.resolve(analysis.normalizedQuestion, history)
    val baseTaskKind = if (hasImages && prompt.isBlank()) ChatTaskKind.GENERAL else classifyTask(analysis.normalizedQuestion)
    val hasPriorAssistantTurn = history.any { it.role == MessageRole.ASSISTANT }
    val isFollowUp = hasPriorAssistantTurn && (followUp.isFollowUp || analysis.isFollowUp || isFollowUpReference(prompt))
    val isExplicitLanguageSwitch = Regex("""\b(in\s+english|english\s+me|in\s+hindi|hindi\s+me|in\s+hinglish|hinglish\s+me)\b""", RegexOption.IGNORE_CASE).containsMatchIn(prompt)
    val isDevanagari = prefersDevanagariHindi(prompt) ||
      (isFollowUp && !isExplicitLanguageSwitch && prompt.split(Regex("\\s+")).size <= 4 && followUp.inheritedLanguage == ResponseLanguage.HINDI_DEVANAGARI)
    val isHinglish = prefersHinglish(prompt) ||
      (isFollowUp && !isExplicitLanguageSwitch && !isDevanagari && prompt.split(Regex("\\s+")).size <= 4 && followUp.inheritedLanguage == ResponseLanguage.HINGLISH)
    val taskKind = if (
      baseTaskKind == ChatTaskKind.GENERAL &&
      isFollowUp &&
      followUp.inheritedSubject == QuestionSubject.PROGRAMMING &&
      Regex("""\b(example|code|sample|snippet|program|syntax|show|write|run|fix|debug|convert)\b""", RegexOption.IGNORE_CASE)
        .containsMatchIn(analysis.normalizedQuestion)
    ) {
      ChatTaskKind.CODING
    } else {
      baseTaskKind
    }
    val rawModelPrompt = normalizePromptForModel(analysis.normalizedQuestion, taskKind)
    val todayText = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(Date(nowMillis))

    val verifiedSolution = if (taskKind != ChatTaskKind.CODING && !analysis.needsClarification) {
      ScientificSolverEngine.trySolve(analysis)
    } else {
      null
    }

    val mathGroundTruth = if (taskKind != ChatTaskKind.CODING) {
      LocalMathEngine.solve(analysis.normalizedQuestion)?.takeIf { it.isSolvedLocally }
        ?: EMBEDDED_MATH_REGEX.matchEntire(analysis.normalizedQuestion.trim())?.groupValues?.getOrNull(1)
          ?.let { LocalMathEngine.solve(it) }?.takeIf { it.isSolvedLocally }
    } else {
      null
    }

    // Recency placement: put context cue, verified reference facts & structured cues BEFORE the user's question.
    val modelPrompt = buildString {
      if (isFollowUp && followUp.contextCue.isNotBlank()) {
        append(followUp.contextCue)
        append("\n\n")
      }
      if (taskKind == ChatTaskKind.GENERAL && onlineContext.isNotBlank()) {
        append("Reference fact: ")
        append(onlineContext.trim().take(700))
        append("\nUse it only if it directly answers the question.\n\n")
      }
      if (taskKind == ChatTaskKind.GENERAL && verifiedSolution != null && verifiedSolution.isIndependentlyVerified) {
        append("Verified calculation (${verifiedSolution.formulaUsed}): ${verifiedSolution.headlineAnswer}\n\n")
      } else if (taskKind == ChatTaskKind.GENERAL && mathGroundTruth != null) {
        append("Verified calculation: ${mathGroundTruth.headlineResult}\n\n")
      }
      if (taskKind == ChatTaskKind.GENERAL && analysis.conditions.isNotEmpty()) {
        append("Conditions: ${analysis.conditions.joinToString(", ") { it.replace('_', ' ') }}\n\n")
      }
      if (taskKind == ChatTaskKind.GENERAL && analysis.subQuestions.size > 1) {
        append("Answer each labeled part clearly:\n\n")
      }
      val hasPrefix = (isFollowUp && followUp.contextCue.isNotBlank()) ||
        (taskKind == ChatTaskKind.GENERAL &&
          (onlineContext.isNotBlank() || mathGroundTruth != null || verifiedSolution != null || analysis.conditions.isNotEmpty() || analysis.subQuestions.size > 1))
      if (hasPrefix) {
        append("Question: ")
      }
      val resolvedModelPrompt = when {
        isFollowUp &&
          followUp.activeTopic.isNotBlank() &&
          Regex("""\bquestion\s+types?\b""", RegexOption.IGNORE_CASE).containsMatchIn(rawModelPrompt) ->
          "$rawModelPrompt (list the exam question types such as MCQ, Very Short, Short, and Long Answer specifically for: ${followUp.activeTopic})"
        taskKind == ChatTaskKind.GENERAL &&
          Regex("""\b(UP Board|MP Board|Bihar Board|RBSE|HBSE)\b""", RegexOption.IGNORE_CASE).containsMatchIn(rawModelPrompt) &&
          Regex("""\bsyllabus\b""", RegexOption.IGNORE_CASE).containsMatchIn(rawModelPrompt) &&
          !Regex("""\bclass\s*\d+|9th|10th|11th|12th|high\s+school|intermediate\b""", RegexOption.IGNORE_CASE).containsMatchIn(rawModelPrompt) ->
          "$rawModelPrompt (provide a clear structured overview for Class 10 High School and Class 12 Intermediate main subjects and official syllabus focus; do not ask which board)"
        else -> rawModelPrompt
      }
      append(resolvedModelPrompt)
    }

    val isComplexCoding = taskKind == ChatTaskKind.CODING &&
      isComplexOrLongCodingRequest(analysis.normalizedQuestion)

    val safeMaxCap = when {
      modelContextWindow <= 1536 -> 960
      modelContextWindow >= 4096 && isComplexCoding -> 3072
      modelContextWindow >= 4096 -> 2048
      isComplexCoding -> 2048
      else -> 1536
    }
    val desiredOutputTokens = when (taskKind) {
      ChatTaskKind.CODING ->
        if (isComplexCoding) {
          userMaxOutputTokens.coerceAtLeast(if (modelContextWindow <= 1536) 960 else 2048).coerceAtMost(safeMaxCap)
        } else {
          userMaxOutputTokens.coerceAtLeast(if (modelContextWindow <= 1536) 900 else 1280).coerceAtMost(safeMaxCap)
        }
      ChatTaskKind.LETTER_OR_EMAIL, ChatTaskKind.WRITING ->
        userMaxOutputTokens.coerceAtLeast(if (modelContextWindow <= 1536) 560 else 800).coerceAtMost(safeMaxCap)
      ChatTaskKind.GENERAL -> when (analysis.answerFormat) {
        AnswerFormat.SHORT_ANSWER -> userMaxOutputTokens.coerceIn(160, 260)
        AnswerFormat.STEP_BY_STEP, AnswerFormat.QA_SEPARATED -> userMaxOutputTokens.coerceIn(480, safeMaxCap)
        else -> userMaxOutputTokens.coerceIn(420, safeMaxCap)
      }
    }

    // Keep systemInstruction concise (~35–60 tokens) so on-device Gemma 4 stays sharply focused on the user's question.
    val formatCue = when (analysis.answerFormat) {
      AnswerFormat.SHORT_ANSWER -> " Give a concise 1–2 line answer."
      AnswerFormat.STEP_BY_STEP -> " Show clear numbered steps and units."
      AnswerFormat.THEORY_DEFINITION -> " Give a clear definition and key points."
      AnswerFormat.QA_SEPARATED -> " Separate each Question and Answer clearly."
      AnswerFormat.COMPARISON -> " Compare clearly point by point."
      else -> ""
    }

    val subjectCue = when (analysis.subject) {
      QuestionSubject.MATHEMATICS, QuestionSubject.PHYSICS, QuestionSubject.ELECTRONICS, QuestionSubject.CHEMISTRY, QuestionSubject.ENGINEERING ->
        " Use accurate formulas and SI units."
      else -> ""
    }

    val systemInstruction = when (taskKind) {
      ChatTaskKind.CODING -> {
        val detectedLang = detectProgrammingLanguage(analysis.normalizedQuestion)
          ?: if (isFollowUp) detectProgrammingLanguage(followUp.previousUserQuestion) else null
        buildString {
          append("You are $ASSISTANT_NAME, an expert senior software engineer.")
          if (isComplexCoding) {
            append(if (detectedLang != null) " Write complete, production-quality $detectedLang code." else " Choose the best suited language (Python, C++, Kotlin, or TypeScript) and write complete code.")
            append(" \"WAP\" means \"Write a Program\".")
            append(" Handle all classes, edge cases, and helper functions inside properly closed ``` fenced code blocks without placeholders (`// ...`, `# TODO`) or truncated logic. After code, summarize time/space complexity and key design notes.")
          } else {
            append(if (detectedLang != null) " Write in $detectedLang." else " Use C or Python.")
            append(" \"WAP\" means \"Write a Program\".")
            append(" Output ONLY ONE COMPLETE, runnable program inside one ``` fenced code block from start to final closing brace/fence. Never use placeholders like '// ...' or leave code unfinished. Put a brief 2-line explanation after closing ```.")
          }
          if (isHinglish) append(" Explain in simple Hinglish.")
        }
      }
      ChatTaskKind.LETTER_OR_EMAIL -> {
        val asksHindi = prompt.contains("hindi", ignoreCase = true) ||
          prompt.contains("hinglish", ignoreCase = true)
        buildString {
          append("You are $ASSISTANT_NAME. Date: $todayText.")
          append(" Write ONE complete letter with Date, Subject line, Salutation, polite body with [placeholders], and Signature.")
          if (!asksHindi) append(" Write in clean formal English.") else append(" Write in clear respectful language as requested.")
        }
      }
      ChatTaskKind.WRITING -> {
        buildString {
          append("You are $ASSISTANT_NAME, a clear writing assistant. Write the requested piece directly and naturally.")
          if (isDevanagari) append(" Reply in Hindi (Devanagari).")
          else if (isHinglish) append(" Reply in natural Hinglish.")
        }
      }
      ChatTaskKind.GENERAL -> {
        buildString {
          append("You are $ASSISTANT_NAME, a smart, helpful assistant. Date: $todayText.")
          append(" Give a clear, logical, practical answer.")
          append(subjectCue)
          append(formatCue)
          append(" No fake confidence % or sources; say if unsure.")
          if (onlineContext.isNotBlank()) {
            append(" Cite source briefly.")
          } else {
            append(" Never echo the question.")
          }
          if (history.isNotEmpty() && (isFollowUp || !isSelfContainedUnrelatedTopic(analysis.normalizedQuestion, history))) {
            append(" Use earlier chat context when helpful.")
          }
          if (isDevanagari) append(" Reply in Hindi.")
          else if (isHinglish) append(" Reply in Hinglish.")
        }
      }
    }

    val temperature = when (taskKind) {
      ChatTaskKind.CODING -> userTemperature.coerceIn(0.30f, 0.40f)
      ChatTaskKind.LETTER_OR_EMAIL -> userTemperature.coerceAtMost(0.40f)
      ChatTaskKind.WRITING -> userTemperature.coerceAtMost(0.55f)
      ChatTaskKind.GENERAL -> when (analysis.subject) {
        QuestionSubject.MATHEMATICS, QuestionSubject.PHYSICS, QuestionSubject.ELECTRONICS, QuestionSubject.CHEMISTRY, QuestionSubject.ENGINEERING ->
          userTemperature.coerceIn(0.15f, 0.30f)
        else -> userTemperature.coerceIn(0.35f, 0.50f)
      }
    }

    val topK = when (taskKind) {
      ChatTaskKind.CODING, ChatTaskKind.LETTER_OR_EMAIL -> 20
      ChatTaskKind.WRITING, ChatTaskKind.GENERAL ->
        if (analysis.subject in setOf(QuestionSubject.MATHEMATICS, QuestionSubject.PHYSICS, QuestionSubject.ELECTRONICS, QuestionSubject.CHEMISTRY)) 16 else 20
    }

    val topP = when (taskKind) {
      ChatTaskKind.CODING -> 0.90f
      ChatTaskKind.LETTER_OR_EMAIL -> 0.88f
      ChatTaskKind.WRITING, ChatTaskKind.GENERAL -> 0.88f
    }

    val isStandaloneTask = !isFollowUp && !hasAttachedDocs && !hasImages && when (taskKind) {
      ChatTaskKind.CODING, ChatTaskKind.LETTER_OR_EMAIL -> true
      ChatTaskKind.GENERAL -> history.isEmpty() || isSelfContainedUnrelatedTopic(analysis.normalizedQuestion, history)
      ChatTaskKind.WRITING -> history.isEmpty()
    }

    return ChatExecutionPlan(
      taskKind = taskKind,
      modelPrompt = modelPrompt,
      systemInstruction = systemInstruction,
      temperature = temperature,
      topK = topK,
      topP = topP,
      maxOutputTokens = desiredOutputTokens,
      // Only suppress user Memory on standalone coding so user-taught rules apply in normal chat!
      suppressMemory = isStandaloneTask && taskKind == ChatTaskKind.CODING,
      isolateTurn = isStandaloneTask,
      analysis = analysis,
      verifiedSolution = verifiedSolution,
      activeTopicHint = followUp.activeTopic,
    )
  }
}
