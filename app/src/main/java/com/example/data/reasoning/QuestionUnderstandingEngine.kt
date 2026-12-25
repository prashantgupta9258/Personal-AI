package com.example.data.reasoning

import com.example.domain.model.ChatMessage
import com.example.domain.model.MessageRole
import java.util.Locale

enum class QuestionSubject(val label: String) {
  MATHEMATICS("Mathematics"),
  PHYSICS("Physics"),
  ELECTRONICS("Electronics"),
  CHEMISTRY("Chemistry"),
  PROGRAMMING("Programming"),
  COMPUTER_SCIENCE("Computer Science"),
  ENGINEERING("Engineering"),
  ENGLISH("English"),
  GENERAL_KNOWLEDGE("General Knowledge"),
  TECHNICAL_THEORY("Technical Theory"),
  GENERAL_CHAT("General"),
}

enum class QuestionIntent {
  CONVERSATION,
  CALCULATE,
  SOLVE_EQUATION,
  CODE_TASK,
  WRITING_OR_LETTER,
  TRANSLATE_OR_GRAMMAR,
  COMPARE,
  DEFINE,
  EXPLAIN_CONCEPT,
  LIST_OR_ENUMERATE,
  QA_SET,
  SHORT_FACT,
  FOLLOW_UP,
  CLARIFICATION_NEEDED,
}

enum class AnswerFormat {
  DEFAULT,
  SHORT_ANSWER,
  STEP_BY_STEP,
  THEORY_DEFINITION,
  QA_SEPARATED,
  COMPARISON,
  CODE_WITH_EXPLANATION,
}

enum class ResponseLanguage {
  ENGLISH,
  HINGLISH,
  HINDI_DEVANAGARI,
}

data class ExtractedQuantity(
  val symbol: String?,
  val rawValue: Double,
  val unit: String,
  val contextLabel: String = "",
)

data class SubQuestion(
  val index: Int,
  val label: String,
  val text: String,
)

data class QuestionAnalysis(
  val rawQuestion: String,
  val normalizedQuestion: String,
  val subject: QuestionSubject,
  val topic: String,
  val intent: QuestionIntent,
  val answerFormat: AnswerFormat,
  val language: ResponseLanguage,
  val quantities: List<ExtractedQuantity>,
  val conditions: List<String>,
  val subQuestions: List<SubQuestion>,
  val isFollowUp: Boolean,
  val needsClarification: Boolean,
  val clarificationMessage: String?,
  val detectedCorrections: List<String>,
)

/**
 * Structured 8-stage offline Question Understanding Pipeline.
 *
 * Stages:
 * 1. Clean whitespace & preserve exact values/symbols.
 * 2. Normalize Unicode math symbols & safe common spelling mistakes.
 * 3. Classify subject & topic using phrase + keyword scoring.
 * 4. Extract numerical quantities, units, and explicit physical/logical conditions.
 * 5. Detect actual user intent, desired answer format, and language.
 * 6. Decompose multi-part / numbered questions into ordered sub-questions.
 * 7. Resolve follow-up dependency against conversation history.
 * 8. Detect genuinely ambiguous or underspecified questions before guessing.
 */
object QuestionUnderstandingEngine {

  private val WORD_REGEX = Regex("""[\p{L}\p{N}_+#]+""")
  private val MULTI_SPACE_REGEX = Regex("""[ \t]+""")

  // Safe spelling corrections (only unambiguous technical/question typos; never touches code literals)
  private val SPELLING_MAP: Map<String, String> = mapOf(
    "calclate" to "calculate",
    "calculte" to "calculate",
    "calculat" to "calculate",
    "calulate" to "calculate",
    "caculate" to "calculate",
    "resistence" to "resistance",
    "resitence" to "resistance",
    "resister" to "resistor",
    "volatge" to "voltage",
    "voltag" to "voltage",
    "voltege" to "voltage",
    "currnt" to "current",
    "curent" to "current",
    "capcitance" to "capacitance",
    "capasitance" to "capacitance",
    "capcitor" to "capacitor",
    "inducter" to "inductor",
    "inductence" to "inductance",
    "transister" to "transistor",
    "circut" to "circuit",
    "circiut" to "circuit",
    "parllel" to "parallel",
    "paralel" to "parallel",
    "seris" to "series",
    "formulla" to "formula",
    "formla" to "formula",
    "eqution" to "equation",
    "equaton" to "equation",
    "qudratic" to "quadratic",
    "derivtive" to "derivative",
    "dervative" to "derivative",
    "integrl" to "integral",
    "diffrence" to "difference",
    "diference" to "difference",
    "differece" to "difference",
    "algorithem" to "algorithm",
    "algorithim" to "algorithm",
    "photosyntesis" to "photosynthesis",
    "photosynthesys" to "photosynthesis",
    "physis" to "physics",
    "phyics" to "physics",
    "chemisty" to "chemistry",
    "chemestry" to "chemistry",
    "electroncs" to "electronics",
    "electonics" to "electronics",
    "pyhton" to "python",
    "pythn" to "python",
    "javascrpt" to "javascript",
    "javscript" to "javascript",
    "prgram" to "program",
    "progrm" to "program",
    "progam" to "program",
    "programe" to "program",
    "programing" to "programming",
    "explan" to "explain",
    "explian" to "explain",
    "expalin" to "explain",
    "defin" to "define",
    "defination" to "definition",
    "defintion" to "definition",
    "aceleration" to "acceleration",
    "accelaration" to "acceleration",
    "accelration" to "acceleration",
    "velocty" to "velocity",
    "velosity" to "velocity",
    "distence" to "distance",
    "distace" to "distance",
    "frequncy" to "frequency",
    "frecuency" to "frequency",
    "wavelenth" to "wavelength",
    "wavelenght" to "wavelength",
    "molarty" to "molarity",
    "molariti" to "molarity",
    "pressur" to "pressure",
    "presure" to "pressure",
    "temperatue" to "temperature",
    "temprature" to "temperature",
    "tempreture" to "temperature",
    "perimtr" to "perimeter",
    "perimiter" to "perimeter",
    "circmference" to "circumference",
    "circumfernce" to "circumference",
    "kintic" to "kinetic",
    "kinetik" to "kinetic",
    "potental" to "potential",
    "potencial" to "potential",
    "enrgy" to "energy",
    "enegy" to "energy",
    "momntum" to "momentum",
    "mometum" to "momentum",
    "densiti" to "density",
    "dencity" to "density",
    "intrest" to "interest",
    "compund" to "compound",
    "percetage" to "percentage",
    "persentage" to "percentage",
    "persent" to "percent",
    "solv" to "solve",
    "fnd" to "find",
    "wht" to "what",
    "whch" to "which",
    "becuase" to "because",
    "bcoz" to "because",
    "teh" to "the",
    "plz" to "please",
    "pls" to "please",
    "diffrent" to "different",
    "seprate" to "separate",
    "exmaple" to "example",
    "exampl" to "example",
    "compar" to "compare",
    "advantge" to "advantage",
    "disadvantge" to "disadvantage",
    "structre" to "structure",
    "functon" to "function",
    "funciton" to "function",
    "recursio" to "recursion",
    "polynomal" to "polynomial",
    "simultanous" to "simultaneous",
    "trignometry" to "trigonometry",
    "pythagoras" to "pythagorean",
    "advntages" to "advantages",
    "disadvntages" to "disadvantages",
    "explaination" to "explanation",
    "langauge" to "language",
    "probablity" to "probability",
    "triangel" to "triangle",
    "rectangel" to "rectangle",
    "factrial" to "factorial",
    "centigrade" to "celsius",
    "farenheit" to "fahrenheit",
  )

  private val HINGLISH_MARKERS = setOf(
    "likho", "likh", "likhna", "batao", "bata", "bataiye", "samjhao", "kaise",
    "kaisa", "kaisi", "kya", "kyu", "kyun", "hai", "hain", "nahi", "nhi",
    "mujhe", "mera", "meri", "mere", "mereko", "isko", "iske", "karna", "karo",
    "chahiye", "aaj", "kal", "parso", "banao", "banaye", "matlab", "liye",
    "wala", "wali", "bhai", "yaar", "thoda", "hindi", "hinglish", "ek",
    "ka", "ki", "ke", "mein", "tum", "tumhara", "aap", "aapka", "apna",
    "naam", "kaun", "kitna", "kitni", "hota", "hoti", "karta", "karti",
    "baje", "din", "kab", "kaha", "kahan", "nikalo", "nikalne", "bada", "chhota",
  )

  private val FOLLOW_UP_PHRASES = listOf(
    "above", "previous", "earlier", "same", "that ", "this ", "it ", "them ",
    "those ", "these ", "change ", "modify", "update", "rewrite", "shorten",
    "longer", "expand", "improve", "translate it", "explain it", "fix it",
    "fix this", "debug this", "edit ", "make it", "add ", "remove ",
    "more detail", "in detail", "continue", "keep going", "go on", "next step",
    "what about", "explain more", "tell me more", "give example", "for example",
    "step 1", "step 2", "step 3", "second step", "last step", "now in hindi",
    "now in english", "in short", "short me", "isko", "iske", "isse", "usse",
    "uska", "uski", "is wale", "upar", "pichla", "dobara", "aur batao",
    "aur chhota", "aur bada", "short kar", "change kar", "hindi me", "hinglish me",
    "english me",
  )

  private val SHORT_FOLLOW_UP_WORDS = setOf(
    "more", "continue", "next", "why", "how", "example", "examples", "aur",
    "kyu", "kyun", "kaise", "explain", "samjhao", "elaborate", "verify",
  )

  private val QUANTITY_REGEX = Regex(
    """(?<![a-zA-Z0-9_])(?:([a-zA-Z][a-zA-Z0-9_]{0,6})\s*(?:=|is|of|:)\s*)?(-?\d+(?:\.\d+)?)\s*(kΩ|MΩ|mΩ|Ω|ohms?|ohm|kohm|mohm|mA|uA|μA|µA|A|amp|amps|kV|mV|V|volts?|mF|uF|μF|µF|nF|pF|F|mH|uH|μH|µH|H|MHz|kHz|GHz|Hz|km/h|kmph|m/s\^2|m/s²|m/s|cm/s|cm|mm|km|nm|m|kg|mg|g|ml|mL|L|l|liters?|litres?|kJ|J|kW|W|kN|N|Pa|kPa|atm|mol/L|mol|M|°C|°F|K|deg|years?|yrs?|months?|days?|hours?|hrs?|hr|min|mins|sec|secs|s|%|percent)?\b""",
    RegexOption.IGNORE_CASE,
  )

  private val ASSIGNMENT_NOISE_WORDS = setOf("is", "are", "was", "in", "of", "at", "by", "to", "for", "and", "or", "with", "on", "if", "when", "the", "a", "an", "find", "step", "part", "q", "no")

  fun analyze(
    rawQuestion: String,
    history: List<ChatMessage> = emptyList(),
    hasImages: Boolean = false,
    hasAttachedDocs: Boolean = false,
  ): QuestionAnalysis {
    val trimmed = rawQuestion.trim()
    val (normalized, corrections) = normalizeQuestion(trimmed)
    val language = detectLanguage(trimmed, normalized)
    val hasPriorAssistant = history.any { it.role == MessageRole.ASSISTANT }
    val followUp = ContextResolver.resolve(normalized, history)
    val isFollowUp = followUp.isFollowUp || (hasPriorAssistant && isFollowUpReference(normalized))
    val answerFormat = detectAnswerFormat(normalized)
    val quantities = extractQuantities(normalized)
    val conditions = extractConditions(normalized)
    val (rawSubject, rawTopic) = classifySubjectAndTopic(normalized, quantities, conditions)
    val subject = if (
      rawSubject == QuestionSubject.GENERAL_CHAT &&
      isFollowUp &&
      followUp.inheritedSubject != null
    ) {
      followUp.inheritedSubject
    } else {
      rawSubject
    }
    val topic = if (rawTopic == QuestionSubject.GENERAL_CHAT.label && followUp.activeTopic.isNotBlank() && isFollowUp) {
      followUp.activeTopic
    } else {
      rawTopic
    }
    val subQuestions = decomposeMultiPart(normalized)
    val intent = detectIntent(normalized, subject, isFollowUp, answerFormat)
    val (needsClarification, clarificationMsg) = checkAmbiguity(
      normalized = normalized,
      subject = subject,
      topic = topic,
      intent = intent,
      quantities = quantities,
      conditions = conditions,
      language = language,
      hasPriorAssistant = hasPriorAssistant,
      isFollowUp = isFollowUp,
      referencedEntities = followUp.referencedEntities,
      hasImages = hasImages,
      hasAttachedDocs = hasAttachedDocs,
    )

    return QuestionAnalysis(
      rawQuestion = rawQuestion,
      normalizedQuestion = normalized,
      subject = subject,
      topic = topic,
      intent = if (needsClarification) QuestionIntent.CLARIFICATION_NEEDED else intent,
      answerFormat = answerFormat,
      language = language,
      quantities = quantities,
      conditions = conditions,
      subQuestions = subQuestions,
      isFollowUp = isFollowUp,
      needsClarification = needsClarification,
      clarificationMessage = clarificationMsg,
      detectedCorrections = corrections,
    )
  }

  /**
   * Normalizes Unicode math/unit symbols and fixes unambiguous common typos outside code blocks.
   */
  fun normalizeQuestion(raw: String): Pair<String, List<String>> {
    if (raw.isBlank()) return "" to emptyList()
    // Preserve code blocks untouched
    if (raw.contains("```")) {
      return raw.trim() to emptyList()
    }

    var text = raw.trim()
      .replace("\r\n", "\n")
      .replace("×", "*")
      .replace("÷", "/")
      .replace("−", "-")
      .replace("–", "-")
      .replace("√", "sqrt")
      .replace("π", "pi")
      .replace("µ", "u")
      .replace("μ", "u")
      .replace(Regex("""[kK][ΩΩ]"""), "kohm")
      .replace(Regex("""M[ΩΩ]"""), "Mohm")
      .replace(Regex("""m[ΩΩ]"""), "mohm")
      .replace("Ω", " ohm")
      .replace("Ω", " ohm")
      .replace("m/s²", "m/s^2")
      .replace("cm²", "cm^2")
      .replace("m²", "m^2")
      .replace("²", "^2")
      .replace("³", "^3")
      .replace(MULTI_SPACE_REGEX, " ")
      .replace(Regex("""\s*\n\s*"""), "\n")
      .trim()

    val corrections = mutableListOf<String>()
    val replaced = Regex("""\b([A-Za-z]{3,16})\b""").replace(text) { match ->
      val word = match.value
      val lower = word.lowercase(Locale.ROOT)
      val fix = SPELLING_MAP[lower]
      if (fix != null && fix != lower) {
        corrections.add("$word -> $fix")
        if (word[0].isUpperCase()) fix.replaceFirstChar { it.uppercaseChar() } else fix
      } else {
        word
      }
    }
    text = replaced.replace(MULTI_SPACE_REGEX, " ").trim()
    return text to corrections.distinct()
  }

  fun detectLanguage(raw: String, normalized: String): ResponseLanguage {
    if (raw.any { it in '\u0900'..'\u097F' }) return ResponseLanguage.HINDI_DEVANAGARI
    val lower = normalized.lowercase(Locale.ROOT)
    if (lower.contains("in english") || lower.contains("english me") || lower.contains("english mein")) {
      return ResponseLanguage.ENGLISH
    }
    if (lower.contains("in hindi") && !raw.any { it in '\u0900'..'\u097F' }) {
      return ResponseLanguage.HINDI_DEVANAGARI
    }
    if (lower.contains("hinglish")) {
      return ResponseLanguage.HINGLISH
    }
    val tokens = WORD_REGEX.findAll(lower).map { it.value }.toList()
    val hits = tokens.count { it in HINGLISH_MARKERS }
    return if (hits >= 2 || (hits >= 1 && tokens.size <= 5)) {
      ResponseLanguage.HINGLISH
    } else {
      ResponseLanguage.ENGLISH
    }
  }

  fun detectAnswerFormat(normalized: String): AnswerFormat {
    val lower = normalized.lowercase(Locale.ROOT)
    return when {
      Regex("""\b(short answer|in short|briefly|concise|one line|one sentence|2 lines|only answer|just the answer|short me|seedha answer)\b""")
        .containsMatchIn(lower) -> AnswerFormat.SHORT_ANSWER
      Regex("""\b(step by step|step-by-step|with steps|show steps|derivation|derive|full solution|detailed solution|solve completely|kaise solve)\b""")
        .containsMatchIn(lower) -> AnswerFormat.STEP_BY_STEP
      Regex("""\b(q\s*&\s*a|question and answer|questions and answers|viva|flashcard|quiz)\b""")
        .containsMatchIn(lower) -> AnswerFormat.QA_SEPARATED
      Regex("""\b(difference between|compare|contrast|distinguish|vs\.?|versus|antar)\b""")
        .containsMatchIn(lower) -> AnswerFormat.COMPARISON
      Regex("""\b(define|definition|what is meant by|theory|concept|principle|law of|explain the theory|explain)\b""")
        .containsMatchIn(lower) && !Regex("""\b(program|code|script|wap)\b""").containsMatchIn(lower) ->
        AnswerFormat.THEORY_DEFINITION
      Regex("""\b(program|code|script|wap|python|java|kotlin|c\+\+|cpp|javascript|html|css|sql|php)\b""")
        .containsMatchIn(lower) -> AnswerFormat.CODE_WITH_EXPLANATION
      else -> AnswerFormat.DEFAULT
    }
  }

  fun isFollowUpReference(normalized: String): Boolean {
    val lower = normalized.trim().lowercase(Locale.ROOT)
    if (lower.isEmpty()) return false
    val words = WORD_REGEX.findAll(lower).map { it.value }.toList()
    if (words.size <= 2 && words.any { it in SHORT_FOLLOW_UP_WORDS }) return true
    return FOLLOW_UP_PHRASES.any { lower.contains(it) }
  }

  fun extractQuantities(normalized: String): List<ExtractedQuantity> {
    val results = mutableListOf<ExtractedQuantity>()
    val seenRanges = mutableListOf<IntRange>()
    for (m in QUANTITY_REGEX.findAll(normalized)) {
      if (seenRanges.any { m.range.first <= it.last && m.range.last >= it.first }) continue
      val rawSym = m.groupValues[1].trim().takeIf {
        it.isNotEmpty() && it.lowercase(Locale.ROOT) !in ASSIGNMENT_NOISE_WORDS
      }
      val numStr = m.groupValues[2]
      val value = numStr.toDoubleOrNull() ?: continue
      val unitRaw = m.groupValues[3].trim()
      // Ignore bare question numbering like "Q1." or "1)" when there's no unit and no symbol
      val before = normalized.substring(0, m.range.first).trimEnd()
      val after = normalized.substring(m.range.last).trimStart()
      val isQuestionIndex = rawSym == null && unitRaw.isEmpty() &&
        (after.startsWith(")") || after.startsWith(". ")) &&
        (before.isEmpty() || before.endsWith("\n") || before.endsWith("Q", ignoreCase = true) || before.endsWith("q"))
      if (isQuestionIndex) continue

      val contextStart = (m.range.first - 22).coerceAtLeast(0)
      val ctx = normalized.substring(contextStart, m.range.first).trim().lowercase(Locale.ROOT)
      results.add(
        ExtractedQuantity(
          symbol = rawSym,
          rawValue = value,
          unit = unitRaw,
          contextLabel = ctx,
        )
      )
      seenRanges.add(m.range)
    }
    return results
  }

  fun extractConditions(normalized: String): List<String> {
    val lower = normalized.lowercase(Locale.ROOT)
    val conds = mutableListOf<String>()
    if (Regex("""\b(from rest|starts from rest|initially at rest|at rest initially|u\s*=\s*0)\b""").containsMatchIn(lower)) {
      conds.add("initial_velocity_zero")
    }
    if (Regex("""\b(comes to rest|stops|final velocity (is )?zero|v\s*=\s*0)\b""").containsMatchIn(lower)) {
      conds.add("final_velocity_zero")
    }
    if (Regex("""\b(free fall|dropped from|thrown vertically|gravity)\b""").containsMatchIn(lower)) {
      conds.add("gravity_9.8")
    }
    if (Regex("""\b(in series|series connection|series circuit|connected in series)\b""").containsMatchIn(lower)) {
      conds.add("series")
    }
    if (Regex("""\b(in parallel|parallel connection|parallel circuit|connected in parallel)\b""").containsMatchIn(lower)) {
      conds.add("parallel")
    }
    if (Regex("""\b(constant velocity|uniform velocity|zero acceleration)\b""").containsMatchIn(lower)) {
      conds.add("constant_velocity")
    }
    if (Regex("""\b(at stp|standard temperature and pressure)\b""").containsMatchIn(lower)) {
      conds.add("stp")
    }
    if (Regex("""\b(compound interest|compounded annually)\b""").containsMatchIn(lower)) {
      conds.add("compound_interest")
    }
    if (Regex("""\b(simple interest)\b""").containsMatchIn(lower)) {
      conds.add("simple_interest")
    }
    return conds
  }

  fun classifySubjectAndTopic(
    normalized: String,
    quantities: List<ExtractedQuantity>,
    conditions: List<String>,
  ): Pair<QuestionSubject, String> {
    val lower = normalized.lowercase(Locale.ROOT)
    val tokens = WORD_REGEX.findAll(lower).map { it.value }.toSet()

    // Explicit non-question coding/letter guard
    val hasExplicitCode = lower.contains("```") ||
      lower.contains("write a program") ||
      lower.contains("write code") ||
      lower.contains("hello world") ||
      Regex("""\bwap\b""").containsMatchIn(lower) ||
      Regex("""\b(in|using)\s+(c|go)\b|\bc\s+(language|code|program)\b""").containsMatchIn(lower) ||
      tokens.any {
        it in setOf(
          "python", "java", "kotlin", "javascript", "typescript", "html", "css",
          "sql", "cpp", "c++", "csharp", "c#", "php", "rust", "golang", "swift",
          "dart", "flutter", "react", "nodejs", "compile", "syntax", "debug",
          "refactor", "fibonacci", "palindrome", "armstrong", "pseudocode", "flowchart",
        )
      }
    if (hasExplicitCode) {
      val topic = when {
        "sorting" in tokens || "sort" in tokens || "bubble" in tokens -> "Sorting & Algorithms"
        "recursion" in tokens -> "Recursion"
        "sql" in tokens -> "Databases & SQL"
        "html" in tokens || "css" in tokens -> "Web Development"
        else -> "Programming"
      }
      return QuestionSubject.PROGRAMMING to topic
    }

    val scores = mutableMapOf<QuestionSubject, Int>()
    fun addScore(subject: QuestionSubject, points: Int) {
      scores[subject] = (scores[subject] ?: 0) + points
    }

    // Electronics
    val electronicsTerms = setOf(
      "ohm", "ohms", "resistor", "resistors", "resistance", "voltage", "current",
      "capacitor", "capacitance", "inductor", "inductance", "diode", "transistor",
      "mosfet", "bjt", "opamp", "amplifier", "rectifier", "zener", "led", "rc",
      "reactance", "impedance", "divider", "kirchhoff", "kvl", "kcl", "thevenin",
      "norton", "circuit", "semiconductor", "pcb", "microcontroller", "arduino",
      "flipflop", "kohm", "mohm", "ma", "uf", "nf", "pf", "khz", "mhz",
    )
    val electronicsHits = tokens.count { it in electronicsTerms }
    if (electronicsHits > 0) addScore(QuestionSubject.ELECTRONICS, electronicsHits * 3)
    if (lower.contains("ohm's law") || lower.contains("ohms law") || lower.contains("voltage divider") || lower.contains("time constant")) {
      addScore(QuestionSubject.ELECTRONICS, 6)
    }
    if ("series" in conditions || "parallel" in conditions) addScore(QuestionSubject.ELECTRONICS, 4)

    // Physics
    val physicsTerms = setOf(
      "force", "mass", "acceleration", "velocity", "speed", "momentum", "impulse",
      "kinetic", "potential", "energy", "work", "joule", "joules", "newton", "newtons",
      "gravity", "gravitational", "friction", "pressure", "density", "wavelength",
      "frequency", "velocity", "displacement", "distance", "kinematics", "optics",
      "lens", "mirror", "refraction", "reflection", "thermodynamics", "entropy",
      "torque", "power", "watt", "watts", "pendulum", "projectile", "vector",
      "scalar", "relativity", "quantum", "photon", "coulomb", "magnetic", "flux",
      "motion", "inertia", "buoyancy",
    )
    val physicsHits = tokens.count { it in physicsTerms }
    if (physicsHits > 0) addScore(QuestionSubject.PHYSICS, physicsHits * 3)
    if (lower.contains("newton's") || lower.contains("kinetic energy") || lower.contains("potential energy") ||
      lower.contains("initial velocity") || lower.contains("final velocity") || lower.contains("m/s")
    ) {
      addScore(QuestionSubject.PHYSICS, 5)
    }
    if ("initial_velocity_zero" in conditions || "final_velocity_zero" in conditions || "gravity_9.8" in conditions) {
      addScore(QuestionSubject.PHYSICS, 5)
    }

    // Chemistry
    val chemistryTerms = setOf(
      "molarity", "molality", "mole", "moles", "mol", "molar", "dilution", "ph",
      "acid", "base", "alkali", "salt", "atom", "atomic", "molecule", "molecular",
      "electron", "proton", "neutron", "isotope", "periodic", "element", "compound",
      "reaction", "oxidation", "reduction", "redox", "catalyst", "enthalpy", "bond",
      "covalent", "ionic", "stoichiometry", "valency", "solution", "solute", "solvent",
      "gas", "boyle", "charles", "avogadro", "ideal", "organic", "alkane", "alkene",
    )
    val chemHits = tokens.count { it in chemistryTerms }
    if (chemHits > 0) addScore(QuestionSubject.CHEMISTRY, chemHits * 3)
    if (lower.contains("ideal gas") || lower.contains("molar mass") || lower.contains("periodic table")) {
      addScore(QuestionSubject.CHEMISTRY, 6)
    }

    // Mathematics
    val mathTerms = setOf(
      "solve", "equation", "quadratic", "linear", "polynomial", "derivative",
      "integral", "matrix", "determinant", "factorial", "logarithm", "log",
      "sin", "cos", "tan", "trigonometry", "triangle", "circle", "sphere",
      "rectangle", "area", "volume", "perimeter", "circumference", "radius",
      "diameter", "pythagorean", "hypotenuse", "mean", "median", "mode",
      "variance", "deviation", "statistics", "probability", "permutation",
      "combination", "percentage", "percent", "discount", "interest", "ratio",
      "algebra", "calculus", "geometry", "simultaneous", "prime", "lcm", "hcf",
      "gcd", "fraction", "decimal", "square", "cube", "sqrt", "root", "roots",
    )
    val mathHits = tokens.count { it in mathTerms }
    if (mathHits > 0) addScore(QuestionSubject.MATHEMATICS, mathHits * 3)
    if (Regex("""[0-9]+\s*[+\-*/^]\s*[0-9]+""").containsMatchIn(normalized) ||
      Regex("""[0-9]*x\s*[\^+\-=]""").containsMatchIn(lower)
    ) {
      addScore(QuestionSubject.MATHEMATICS, 6)
    }
    if ("simple_interest" in conditions || "compound_interest" in conditions) {
      addScore(QuestionSubject.MATHEMATICS, 6)
    }

    // Computer Science
    val csTerms = setOf(
      "algorithm", "algorithms", "complexity", "big-o", "dbms", "normalization",
      "3nf", "deadlock", "semaphore", "mutex", "scheduling", "paging", "tcp",
      "udp", "http", "https", "dns", "osi", "binary", "tree", "graph", "hash",
      "compiler", "interpreter", "operating", "memory", "cache", "cpu", "gpu",
      "network", "encryption", "rsa", "aes", "database", "indexing", "acid",
    )
    val csHits = tokens.count { it in csTerms }
    if (csHits > 0) addScore(QuestionSubject.COMPUTER_SCIENCE, csHits * 3)

    // Engineering
    val engTerms = setOf(
      "stress", "strain", "modulus", "beam", "shear", "bending", "torsion",
      "fluid", "reynolds", "bernoulli", "heat", "conduction", "convection",
      "radiation", "turbine", "compressor", "motor", "generator", "transformer",
      "pid", "control", "signal", "fourier", "laplace", "nyquist", "bode",
      "concrete", "truss", "machining", "lathe", "cad",
    )
    val engHits = tokens.count { it in engTerms }
    if (engHits > 0) addScore(QuestionSubject.ENGINEERING, engHits * 3)

    // English / Grammar / Writing
    val engLangTerms = setOf(
      "grammar", "tense", "verb", "noun", "adjective", "adverb", "synonym",
      "antonym", "idiom", "essay", "paragraph", "letter", "application", "email",
      "mail", "speech", "poem", "story", "summary", "summarize", "translate",
      "translation", "sentence", "active", "passive", "punctuation", "spelling",
    )
    val engLangHits = tokens.count { it in engLangTerms }
    if (engLangHits > 0) addScore(QuestionSubject.ENGLISH, engLangHits * 3)

    // General Knowledge
    val gkTerms = setOf(
      "capital", "president", "minister", "country", "continent", "river",
      "mountain", "ocean", "history", "founded", "invented", "inventor",
      "population", "currency", "planet", "sun", "moon", "photosynthesis",
      "biology", "cell", "dna", "vitamin", "disease", "india", "world",
    )
    val gkHits = tokens.count { it in gkTerms }
    if (gkHits > 0) addScore(QuestionSubject.GENERAL_KNOWLEDGE, gkHits * 3)

    // Resolve tie-break carefully: "power" with V/I/R is Electronics, with W/t is Physics
    if (tokens.contains("power") && (tokens.contains("voltage") || tokens.contains("current") || tokens.contains("resistance") || quantities.any { it.unit.lowercase() in setOf("v", "a", "ohm") })) {
      addScore(QuestionSubject.ELECTRONICS, 4)
    }

    val best = scores.maxByOrNull { it.value }
    if (best == null || best.value < 3) {
      val fallbackSubject = if (Regex("""\b(explain|define|what is|why|how does)\b""").containsMatchIn(lower)) {
        QuestionSubject.TECHNICAL_THEORY
      } else {
        QuestionSubject.GENERAL_CHAT
      }
      return fallbackSubject to fallbackSubject.label
    }

    val topic = inferTopic(best.key, lower, tokens, conditions)
    return best.key to topic
  }

  private fun inferTopic(
    subject: QuestionSubject,
    lower: String,
    tokens: Set<String>,
    conditions: List<String>,
  ): String = when (subject) {
    QuestionSubject.MATHEMATICS -> when {
      "quadratic" in tokens || lower.contains("x^2") -> "Quadratic Equations"
      "simultaneous" in tokens || (lower.contains("x") && lower.contains("y") && lower.contains("=")) -> "System of Equations"
      "derivative" in tokens || lower.contains("d/dx") -> "Calculus (Derivatives)"
      "mean" in tokens || "median" in tokens || "deviation" in tokens || "stats" in tokens -> "Statistics"
      "interest" in tokens || "simple_interest" in conditions || "compound_interest" in conditions -> "Interest"
      "circle" in tokens || "rectangle" in tokens || "sphere" in tokens || "pythagorean" in tokens -> "Geometry"
      "percentage" in tokens || "percent" in tokens || lower.contains("%") -> "Percentages"
      else -> "Arithmetic & Algebra"
    }
    QuestionSubject.PHYSICS -> when {
      "kinetic" in tokens || "potential" in tokens || "energy" in tokens -> "Work & Energy"
      "force" in tokens || "newton" in tokens -> "Laws of Motion"
      "acceleration" in tokens || "velocity" in tokens || "displacement" in tokens || "distance" in tokens -> "Kinematics"
      "momentum" in tokens -> "Momentum"
      "density" in tokens -> "Density & Matter"
      "wavelength" in tokens || "frequency" in tokens -> "Waves"
      else -> "Physics"
    }
    QuestionSubject.ELECTRONICS -> when {
      "series" in conditions || "parallel" in conditions -> "Resistor Networks"
      "capacitor" in tokens || "capacitance" in tokens -> "Capacitors & RC Circuits"
      "divider" in tokens -> "Voltage Divider"
      "reactance" in tokens || "inductor" in tokens -> "AC Reactance"
      "power" in tokens -> "Electrical Power"
      "ohm" in tokens || "resistance" in tokens || "voltage" in tokens || "current" in tokens -> "Ohm's Law & DC Circuits"
      else -> "Electronics"
    }
    QuestionSubject.CHEMISTRY -> when {
      "molarity" in tokens || "dilution" in tokens -> "Solutions & Molarity"
      "mole" in tokens || "moles" in tokens -> "Mole Concept"
      "gas" in tokens || "stp" in conditions -> "Gas Laws"
      else -> "Chemistry"
    }
    else -> subject.label
  }

  private fun detectIntent(
    normalized: String,
    subject: QuestionSubject,
    isFollowUp: Boolean,
    answerFormat: AnswerFormat,
  ): QuestionIntent {
    val lower = normalized.lowercase(Locale.ROOT)
    return when {
      subject == QuestionSubject.PROGRAMMING -> QuestionIntent.CODE_TASK
      Regex("""\b(write|draft|compose|likho|likh)\b.*\b(letter|email|mail|application|patra|essay|speech|story|poem)\b""").containsMatchIn(lower) ->
        QuestionIntent.WRITING_OR_LETTER
      Regex("""\b(translate|grammar|correct this sentence|rephrase|proofread)\b""").containsMatchIn(lower) ->
        QuestionIntent.TRANSLATE_OR_GRAMMAR
      isFollowUp -> QuestionIntent.FOLLOW_UP
      answerFormat == AnswerFormat.QA_SEPARATED -> QuestionIntent.QA_SET
      answerFormat == AnswerFormat.COMPARISON -> QuestionIntent.COMPARE
      Regex("""\b(define|definition|what is meant by|meaning of)\b""").containsMatchIn(lower) -> QuestionIntent.DEFINE
      lower.contains("=") && lower.contains("x") -> QuestionIntent.SOLVE_EQUATION
      subject in setOf(QuestionSubject.MATHEMATICS, QuestionSubject.PHYSICS, QuestionSubject.ELECTRONICS, QuestionSubject.CHEMISTRY) &&
        Regex("""\b(find|calculate|compute|solve|evaluate|convert|how much|how many|what is the value|nikalo|kitna|kitni)\b|[0-9]""").containsMatchIn(lower) ->
        QuestionIntent.CALCULATE
      Regex("""\b(list|types of|examples of|advantages of|disadvantages of|uses of)\b""").containsMatchIn(lower) ->
        QuestionIntent.LIST_OR_ENUMERATE
      Regex("""\b(explain|why|how does|how do|describe|samjhao)\b""").containsMatchIn(lower) ->
        QuestionIntent.EXPLAIN_CONCEPT
      Regex("""\b(who|when|where|capital|president|minister|invented|founded)\b""").containsMatchIn(lower) ->
        QuestionIntent.SHORT_FACT
      else -> QuestionIntent.CONVERSATION
    }
  }

  /**
   * Splits numbered or explicitly labeled multi-part questions while preserving their labels
   * (e.g. `Q1.`, `Q2.`, `1)`, `2)`, `(a)`, `(b)`).
   */
  fun decomposeMultiPart(normalized: String): List<SubQuestion> {
    val numberedPattern = Regex("""(?m)^\s*(Q\.?\s*\d+|\(\s*[a-z0-9]+\s*\)|\d+[.)])\s+(.+)$""")
    val matches = numberedPattern.findAll(normalized).toList()
    if (matches.size >= 2) {
      return matches.mapIndexed { idx, m ->
        SubQuestion(
          index = idx + 1,
          label = m.groupValues[1].trim(),
          text = m.groupValues[2].trim(),
        )
      }
    }

    // Inline "Q1: ... Q2: ..." on a single line (common in OCR or pasted exam questions)
    val inlineQPattern = Regex("""(?:^|\s)(Q\.?\s*\d+)[.:)]\s*""")
    val inlineHits = inlineQPattern.findAll(normalized).toList()
    if (inlineHits.size >= 2) {
      return inlineHits.mapIndexed { idx, hit ->
        val start = hit.range.last + 1
        val end = if (idx + 1 < inlineHits.size) inlineHits[idx + 1].range.first else normalized.length
        SubQuestion(
          index = idx + 1,
          label = hit.groupValues[1].trim(),
          text = normalized.substring(start, end).trim().trimEnd(';', ','),
        )
      }.filter { it.text.isNotBlank() }
    }

    // Single question
    return listOf(SubQuestion(index = 1, label = "Q1", text = normalized))
  }

  private fun checkAmbiguity(
    normalized: String,
    subject: QuestionSubject,
    topic: String,
    intent: QuestionIntent,
    quantities: List<ExtractedQuantity>,
    conditions: List<String>,
    language: ResponseLanguage,
    hasPriorAssistant: Boolean,
    isFollowUp: Boolean,
    referencedEntities: List<String>,
    hasImages: Boolean,
    hasAttachedDocs: Boolean,
  ): Pair<Boolean, String?> {
    val lower = normalized.lowercase(Locale.ROOT).trim().trimEnd('?', '.', '!')

    // 1. Dangling bare request with nothing to refer to
    val danglingRequests = setOf(
      "solve this", "solve it", "calculate this", "calculate it", "answer this",
      "explain this", "explain it", "fix this", "fix it", "do this", "check this",
      "debug this", "debug it",
      "isko solve karo", "ise solve karo", "ye solve karo", "iska answer batao",
    )
    if (lower in danglingRequests && !hasPriorAssistant && !hasImages && !hasAttachedDocs) {
      val msg = when (language) {
        ResponseLanguage.HINDI_DEVANAGARI ->
          "कृपया पूरा सवाल या इमेज/डॉक्यूमेंट शेयर करें — अभी मेरे पास हल करने के लिए कोई सवाल या पिछला संदर्भ नहीं है।"
        ResponseLanguage.HINGLISH ->
          "Aapka sawal clearly nahi mila — please poora question likhein ya image/document attach karein taaki main sahi jawab de sakoon."
        ResponseLanguage.ENGLISH ->
          "I don't see a question or previous context to solve yet. Please paste the full question or attach an image/document."
      }
      return true to msg
    }

    // 1b. Bare comparison without two clear items to compare
    val bareCompare = lower in setOf(
      "compare both", "compare them", "which one is better", "which is better",
      "dono ko compare karo", "dono me kya antar hai", "kaun sa better hai",
    )
    if (bareCompare && !hasAttachedDocs && !hasImages && referencedEntities.size < 2) {
      val msg = when (language) {
        ResponseLanguage.HINDI_DEVANAGARI ->
          "कृपया वे दो चीज़ें या विकल्प स्पष्ट लिखें जिनकी तुलना (compare) आप चाहते हैं।"
        ResponseLanguage.HINGLISH ->
          "Please dono cheezein ya options clearly batayein jinhe compare karna hai — abhi mere paas comparison ke liye do clear items nahi hain."
        ResponseLanguage.ENGLISH ->
          "Which two options or items would you like me to compare? Please name both clearly."
      }
      return true to msg
    }

    // 2. Numerical requests missing ALL required values (fires on fresh turns OR topic switches!)
    val isBareCalculationVerb = Regex("""^(find|calculate|compute|solve|nikalo)\s+(the\s+)?""").containsMatchIn(lower)
    val asksConceptNotNumber = Regex("""\b(formula|define|definition|what is|explain|unit|units|si unit|law|meaning|kya hota|kya hai|theory|derive)\b""").containsMatchIn(lower)
    val noResolvedContext = !hasImages && !hasAttachedDocs && (!hasPriorAssistant || !isFollowUp)

    if (isBareCalculationVerb && !asksConceptNotNumber && quantities.isEmpty() && noResolvedContext) {
      val missingPrompt: String? = when {
        lower.contains("force") && subject == QuestionSubject.PHYSICS ->
          askMissing("force (F = m × a)", "mass (m in kg) and acceleration (a in m/s²)", language)
        lower.contains("kinetic energy") ->
          askMissing("kinetic energy (KE = ½mv²)", "mass (m in kg) and velocity (v in m/s)", language)
        lower.contains("potential energy") ->
          askMissing("potential energy (PE = mgh)", "mass (m in kg) and height (h in m)", language)
        lower.contains("speed") ->
          askMissing("speed (v = d / t)", "distance and time", language)
        lower.contains("resistance") && "series" !in conditions && "parallel" !in conditions ->
          askMissing("resistance (R = V / I)", "voltage (V) and current (I), or resistor values", language)
        lower.contains("voltage") ->
          askMissing("voltage (V = I × R)", "current (I) and resistance (R)", language)
        lower.contains("current") ->
          askMissing("current (I = V / R)", "voltage (V) and resistance (R)", language)
        lower.contains("molarity") ->
          askMissing("molarity (M = n / V)", "moles of solute (n) and volume of solution (V in L)", language)
        lower.contains("compound interest") || lower.contains("simple interest") ->
          askMissing("interest", "principal (P), annual rate (R%), and time (T in years)", language)
        lower.contains("area of circle") ->
          askMissing("area of a circle (A = πr²)", "the radius (r) or diameter", language)
        lower.contains("area") && !lower.contains("surface area") ->
          askMissing("area", "the shape (e.g., circle, rectangle, triangle) and its dimensions", language)
        lower.contains("quadratic") && !lower.contains("x") ->
          askMissing("a quadratic equation", "the equation (e.g., 2x^2 - 5x - 3 = 0)", language)
        else -> null
      }
      if (missingPrompt != null) return true to missingPrompt
    }

    // 3. Only 1 numeric value when formula strictly needs 2 (without "from rest" etc.)
    if (isBareCalculationVerb && !asksConceptNotNumber && quantities.size == 1 && noResolvedContext) {
      val missingTwo: String? = when {
        lower.contains("force") && !lower.contains("weight") ->
          askMissing("force (F = m × a)", "both mass (m) and acceleration (a) — I only found one value", language)
        lower.contains("kinetic energy") ->
          askMissing("kinetic energy (KE = ½mv²)", "both mass (m) and velocity (v) — I only found one value", language)
        topic == "Ohm's Law & DC Circuits" && (lower.contains("resistance") || lower.contains("voltage") || lower.contains("current")) ->
          askMissing("Ohm's law", "at least two values from V, I, and R — I only found one value", language)
        else -> null
      }
      if (missingTwo != null) return true to missingTwo
    }

    return false to null
  }

  private fun askMissing(what: String, need: String, language: ResponseLanguage): String = when (language) {
    ResponseLanguage.HINDI_DEVANAGARI ->
      "$what निकालने के लिए कृपया **$need** के मान बताएं।"
    ResponseLanguage.HINGLISH ->
      "$what calculate karne ke liye please **$need** ki values bataiye — main bina sahi values ke guess nahi karungi."
    ResponseLanguage.ENGLISH ->
      "To calculate $what accurately, please provide **$need**. I won't guess missing values."
  }

  /**
   * Builds a compact structured analysis summary string (for optional debugging/test reports).
   */
  fun summarizeForPrompt(analysis: QuestionAnalysis): String = buildString {
    append("Subject: ${analysis.subject.label}")
    if (analysis.topic != analysis.subject.label) append(" (${analysis.topic})")
    if (analysis.answerFormat != AnswerFormat.DEFAULT) {
      append(" | Format: ${analysis.answerFormat.name.lowercase(Locale.ROOT).replace('_', ' ')}")
    }
    if (analysis.conditions.isNotEmpty()) {
      append(" | Conditions: ${analysis.conditions.joinToString(", ") { it.replace('_', ' ') }}")
    }
    if (analysis.subQuestions.size > 1) {
      append(" | Parts: ${analysis.subQuestions.size} (answer each label clearly)")
    }
  }
}
