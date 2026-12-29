package com.example.data.reasoning

import kotlin.math.abs

enum class AnswerConfidence {
  HIGH_CONFIDENCE,
  PARTIAL_CONFIDENCE,
  LOW_CONFIDENCE,
  INSUFFICIENT_QUESTION,
}

data class VerificationReport(
  val refinedAnswer: String,
  val isVerified: Boolean,
  val checksPassed: List<String>,
  val issuesDetected: List<String>,
  val confidence: AnswerConfidence = AnswerConfidence.PARTIAL_CONFIDENCE,
  val confidenceReason: String = "",
)

/**
 * Independent post-generation Answer Verification, Hallucination-Reduction,
 * and 4-Tier Answer Quality Decision System.
 *
 * Strict rules:
 * - Never labels an answer verified or HIGH_CONFIDENCE unless an actual deterministic check
 *   (local math/science solver, verified document citation, verified online source, or clean
 *   static code check + relevance) supports it.
 * - Downgrades or replaces unreliable/hallucinated/degenerate outputs with [HONEST_UNKNOWN_RESPONSE]
 *   instead of letting small offline models invent fake facts.
 */
object AnswerVerificationEngine {

  const val HONEST_UNKNOWN_RESPONSE =
    "I don't know the correct answer to this question. I don't want to provide misleading information."

  fun honestUnknownFor(language: ResponseLanguage, offlineLimitationNote: String = ""): String {
    val base = when (language) {
      ResponseLanguage.HINDI_DEVANAGARI ->
        "मुझे इस सवाल का सही उत्तर नहीं पता। मैं गलत या भ्रामक जानकारी नहीं देना चाहती।"
      ResponseLanguage.HINGLISH ->
        "Mujhe is sawal ka sahi jawab nahi pata. Main galat ya misleading information nahi dena chahti."
      ResponseLanguage.ENGLISH -> HONEST_UNKNOWN_RESPONSE
    }
    return if (offlineLimitationNote.isBlank()) base else "$base\n\n*$offlineLimitationNote*"
  }

  private val FENCE_REGEX = Regex("""```([a-zA-Z0-9_+#-]*)\s*\n([\s\S]*?)```""")
  private val UNSUPPORTED_OFFLINE_CLAIMS = listOf(
    Regex("""\bI\s+(?:just\s+)?(?:ran|executed|compiled|tested)\s+(?:this|the)\s+code\b""", RegexOption.IGNORE_CASE),
    Regex("""\bverified\s+by\s+running\b""", RegexOption.IGNORE_CASE),
    Regex("""\bI\s+(?:just\s+)?(?:searched|browsed|checked)\s+(?:the\s+internet|google|live\s+data)\b""", RegexOption.IGNORE_CASE),
  )
  private val SELF_UNCERTAINTY_REGEX = Regex(
    """\b(i\s+(?:don't|do\s+not)\s+know|i'm\s+not\s+(?:sure|certain)|i\s+cannot\s+(?:verify|confirm|know)|not\s+enough\s+information|as\s+an\s+(?:offline|ai)\s+model.{0,40}(?:cannot|don't|no\s+access)|unclear\s+from|cannot\s+reliably)\b""",
    RegexOption.IGNORE_CASE,
  )
  private val FABRICATED_URL_REGEX = Regex("""https?://[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}(?:/[^\s)]*)?""")
  private val FABRICATED_PHONE_REGEX = Regex("""(?<!\d)\+?\d{1,3}[\s-]?\(?\d{3}\)?[\s-]?\d{3}[\s-]?\d{4}(?!\d)""")
  private val OBSCURE_SPECIFIC_FACT_REGEX = Regex(
    """\b(exact\s+(?:date|population|distance|number|price|salary|year|percentage)|when\s+(?:exactly|was)\s+.+\s+(?:born|founded|invented|died)|who\s+(?:invented|discovered|founded|wrote|directed|won)\b|isbn|doi|reference\s+number|citation|case\s+number|law\s+section)\b""",
    RegexOption.IGNORE_CASE,
  )
  private val SPECIFIC_YEAR_REGEX = Regex("""\b(1\d{3}|20\d{2})\b""")
  private val FABRICATED_CONFIDENCE_REGEX = Regex(
    """\b(?:i\s+am\s+)?\d{2,3}%\s*(?:confident|sure|certain|accurate|guaranteed|correct|verified)\b""",
    RegexOption.IGNORE_CASE,
  )
  private val FINAL_X_REGEX = Regex("""\bx\s*=\s*(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
  private val NUMBER_REGEX = Regex("""-?\d+(?:\.\d+)?""")
  private val HINGLISH_UNCERTAINTY_REGEX = Regex(
    """\b(mujhe\s+(?:is\s+sawal\s+ka\s+)?(?:sahi\s+)?(?:jawab|answer|jankari)\s+nahi\s+pata|pata\s+nahi|confirm\s+nahi|internet\s+ki\s+zaroorat)\b""",
    RegexOption.IGNORE_CASE,
  )
  private val FALSE_CLARIFICATION_REGEX = Regex(
    """\b(please\s+tell\s+me\s+which|please\s+specify\s+which|which\s+board\s+you\s+are\s+referring|please\s+provide\s+the\s+question|once\s+you\s+specify|could\s+you\s+(?:please\s+)?(?:clarify|specify)\s+which|kindly\s+specify\s+which)\b""",
    RegexOption.IGNORE_CASE,
  )

  fun needsOnlineFallback(
    analysis: QuestionAnalysis,
    report: VerificationReport,
    rawModelOutput: String,
  ): Boolean {
    if (report.confidence == AnswerConfidence.INSUFFICIENT_QUESTION) return false
    if (report.isVerified) return false
    if (analysis.subject == QuestionSubject.PROGRAMMING ||
      analysis.intent == QuestionIntent.CODE_TASK ||
      analysis.intent == QuestionIntent.WRITING_OR_LETTER ||
      analysis.intent == QuestionIntent.CONVERSATION
    ) {
      return false
    }
    if (rawModelOutput.isBlank() || report.confidence == AnswerConfidence.LOW_CONFIDENCE) return true
    if (SELF_UNCERTAINTY_REGEX.containsMatchIn(rawModelOutput) || HINGLISH_UNCERTAINTY_REGEX.containsMatchIn(rawModelOutput)) {
      return true
    }
    if (FALSE_CLARIFICATION_REGEX.containsMatchIn(rawModelOutput) &&
      com.example.data.ai.OnlineKnowledgeFetcher.extractKeywords(analysis.normalizedQuestion).size >= 2
    ) {
      return true
    }
    return report.issuesDetected.any { issue ->
      issue.contains("could not be independently verified", ignoreCase = true) ||
        issue.contains("may not directly address", ignoreCase = true) ||
        issue.contains("redundant clarification", ignoreCase = true) ||
        issue.contains("repetition loop", ignoreCase = true) ||
        issue.contains("Model returned no answer", ignoreCase = true)
    }
  }

  fun verifyAndRefine(
    analysis: QuestionAnalysis,
    generatedText: String,
    verifiedSolution: VerifiedSolution? = null,
    usedOnlineContext: Boolean = false,
    hasDocContext: Boolean = false,
    activeTopicHint: String = "",
  ): VerificationReport {
    if (analysis.needsClarification) {
      return VerificationReport(
        refinedAnswer = analysis.clarificationMessage ?: honestUnknownFor(analysis.language),
        isVerified = false,
        checksPassed = emptyList(),
        issuesDetected = listOf("Insufficient or ambiguous question."),
        confidence = AnswerConfidence.INSUFFICIENT_QUESTION,
        confidenceReason = "Question lacks required context or values.",
      )
    }

    val raw = generatedText.trim()
    if (raw.isEmpty()) {
      return VerificationReport(
        refinedAnswer = honestUnknownFor(analysis.language),
        isVerified = false,
        checksPassed = emptyList(),
        issuesDetected = listOf("Empty model output."),
        confidence = AnswerConfidence.LOW_CONFIDENCE,
        confidenceReason = "Model returned no answer.",
      )
    }

    val checksPassed = mutableListOf<String>()
    val issues = mutableListOf<String>()
    var output = raw
    var severeFailure = false
    var partialCaution = false

    // 1. Degenerate repetition / looping check (guard against stuck generation in quantized local models)
    // Never discard a valid multi-method program just because boilerplate lines repeat across methods.
    if (isDegenerateLoop(output)) {
      val salvaged = salvageNonRepeatingPrefix(output)
      if (salvaged != null) {
        issues.add("Trimmed repeated trailing text while keeping the valid part of the answer.")
        output = "$salvaged\n\n*Note: Generation started repeating near the end, so I kept the clean part above.*"
        partialCaution = true
      } else {
        return VerificationReport(
          refinedAnswer = honestUnknownFor(
            analysis.language,
            "My offline model got stuck repeating itself instead of forming a reliable answer.",
          ),
          isVerified = false,
          checksPassed = emptyList(),
          issuesDetected = listOf("Detected degenerate repetition loop in model output."),
          confidence = AnswerConfidence.LOW_CONFIDENCE,
          confidenceReason = "Model output degenerated into repeated text.",
        )
      }
    }

    // 2. Honesty guard: flag unsupported execution / live-search claims
    for (pattern in UNSUPPORTED_OFFLINE_CLAIMS) {
      if (usedOnlineContext && pattern.pattern.contains("searched")) continue
      if (pattern.containsMatchIn(output)) {
        issues.add("Removed/flagged unsupported offline execution or live-search claim.")
        output = output.replace(pattern) {
          "[Note: I cannot execute code or browse live websites directly; please test locally]"
        }
        partialCaution = true
      }
    }

    // 3. Ground-truth mathematical/scientific cross-check
    var mathVerified = false
    if (verifiedSolution != null && verifiedSolution.isIndependentlyVerified) {
      val expectedNum = verifiedSolution.numericValue
      if (expectedNum != null) {
        val mentionedNums = NUMBER_REGEX.findAll(output)
          .mapNotNull { it.value.toDoubleOrNull() }
          .toList()
        val tol = maxOf(0.02, abs(expectedNum) * 0.01)
        val hasExpected = mentionedNums.any { abs(it - expectedNum) <= tol }
        if (hasExpected) {
          checksPassed.add("Numeric result matches independent local calculation.")
          mathVerified = true
        } else {
          issues.add("Generated text did not match the independently calculated result (${verifiedSolution.headlineAnswer}).")
          output = buildString {
            append(verifiedSolution.stepsMarkdown.trim())
            append("\n\n**Answer:** ${verifiedSolution.headlineAnswer}")
            if (verifiedSolution.unit.isNotBlank() && !verifiedSolution.headlineAnswer.contains(verifiedSolution.unit)) {
              append(" ${verifiedSolution.unit}")
            }
            append("\n\n*Verification: ${verifiedSolution.verificationNote}*")
          }
          mathVerified = true
        }
      }
    }

    // 4. Static code verification (for programming answers or any fenced code block)
    var codePassed = false
    var codeFailed = false
    if (analysis.subject == QuestionSubject.PROGRAMMING || FENCE_REGEX.containsMatchIn(output)) {
      val codeCheck = verifyCodeBlocks(output)
      checksPassed.addAll(codeCheck.first)
      issues.addAll(codeCheck.second)
      codePassed = codeCheck.first.isNotEmpty() && codeCheck.second.isEmpty()
      codeFailed = codeCheck.second.isNotEmpty()
      if (codeFailed) {
        output += "\n\n*Static code check note:* " + codeCheck.second.joinToString(" ")
        partialCaution = true
      }
    }

    // 5. Internal numeric contradiction check (e.g., "x = 5 ... x = 9" for a linear equation)
    if (analysis.subject == QuestionSubject.MATHEMATICS && !analysis.normalizedQuestion.contains("^2")) {
      val xMatches = FINAL_X_REGEX.findAll(output)
        .mapNotNull { it.groupValues[1].toDoubleOrNull() }
        .distinct()
        .toList()
      if (xMatches.size >= 2 && (xMatches.max() - xMatches.min()) > 0.01) {
        issues.add("Detected conflicting values for x (${xMatches.joinToString(", ")}). Double-check the algebra.")
        partialCaution = true
      }
    }

    // 6. Simple yes/no polarity contradiction check
    if (hasPolarityContradiction(output)) {
      issues.add("Detected possible internal contradiction (conflicting Yes/No statements).")
      partialCaution = true
    }

    // 7. Hallucinated contact info / ungrounded URLs when offline with no doc/online grounding
    if (!usedOnlineContext && !hasDocContext && analysis.subject != QuestionSubject.PROGRAMMING) {
      if (FABRICATED_URL_REGEX.containsMatchIn(output)) {
        issues.add("Removed/flagged unverified URL generated offline.")
        output = output.replace(FABRICATED_URL_REGEX, "[unverified link removed]")
        partialCaution = true
      }
      if (FABRICATED_PHONE_REGEX.containsMatchIn(output) &&
        !Regex("""\d{3}[- ]?\d{3}[- ]?\d{4}""").containsMatchIn(analysis.rawQuestion)
      ) {
        issues.add("Flagged unverified phone number generated offline.")
        output = output.replace(FABRICATED_PHONE_REGEX, "[unverified number removed]")
        partialCaution = true
      }
    }

    // 8. Question relevance sanity check on non-conversational theory/factual answers
    val combinedTopicText = listOf(analysis.normalizedQuestion, activeTopicHint)
      .filter { it.isNotBlank() }
      .joinToString(" ")
    if (
      analysis.subject !in setOf(QuestionSubject.GENERAL_CHAT, QuestionSubject.ENGLISH) &&
      verifiedSolution == null &&
      !analysis.isFollowUp &&
      analysis.intent !in setOf(QuestionIntent.CONVERSATION, QuestionIntent.WRITING_OR_LETTER)
    ) {
      val qTokens = Regex("""[a-zA-Z]{4,}""")
        .findAll(combinedTopicText.lowercase())
        .map { it.value }
        .filterNot { it in STOP_WORDS }
        .distinct()
        .toList()
      if (qTokens.size >= 2) {
        val outLower = output.lowercase()
        val overlap = qTokens.count { token ->
          outLower.contains(token.take(minOf(token.length, 5)))
        }
        if (overlap == 0 && output.length > 40) {
          issues.add("Warning: This answer may not directly address your question. Please verify or ask more specifically.")
          output += "\n\n*Note: Please check whether this directly answers your question — small on-device models can sometimes drift on complex topics.*"
          severeFailure = true
        }
      }
    }

    // 9. Self-acknowledged uncertainty or redundant clarification from the model
    val modelAdmitsUncertainty = SELF_UNCERTAINTY_REGEX.containsMatchIn(output)
    val falseClarification = !usedOnlineContext && !hasDocContext &&
      FALSE_CLARIFICATION_REGEX.containsMatchIn(output) &&
      com.example.data.ai.OnlineKnowledgeFetcher.extractKeywords(combinedTopicText).size >= 2
    if (falseClarification) {
      issues.add("Model gave a redundant clarification instead of answering directly.")
      partialCaution = true
    }
    if (modelAdmitsUncertainty && !mathVerified) {
      partialCaution = true
    }

    // 10. Specific offline-fact hallucination guard:
    // On an obscure/exact factual question with NO online/doc grounding, specific dates/years from
    // an on-device Gemma 4 E2B Instruct model should be marked PARTIAL_CONFIDENCE with an honest uncertainty caveat.
    val ungroundedSpecificFact = !usedOnlineContext && !hasDocContext && !mathVerified &&
      OBSCURE_SPECIFIC_FACT_REGEX.containsMatchIn(analysis.normalizedQuestion) &&
      (SPECIFIC_YEAR_REGEX.containsMatchIn(output) || Regex("""\b\d{4,}\b""").containsMatchIn(output))
    if (ungroundedSpecificFact) {
      issues.add("Specific offline factual details could not be independently verified.")
      if (!output.contains("verify", ignoreCase = true) && !output.contains("not sure", ignoreCase = true)) {
        output += "\n\n*Uncertainty note: I generated this offline without external verification — please double-check exact dates, names, or figures before relying on them.*"
      }
      partialCaution = true
    }

    // 11. Strip fabricated confidence/accuracy percentages unless backed by deterministic verification
    if (!mathVerified && FABRICATED_CONFIDENCE_REGEX.containsMatchIn(output)) {
      output = output.replace(FABRICATED_CONFIDENCE_REGEX, "unverified estimate")
      issues.add("Removed fabricated confidence/accuracy percentage claim.")
      partialCaution = true
    }

    // 11b. Multi-part completeness check when the user asked 2+ distinct sub-questions
    if (analysis.subQuestions.size >= 2) {
      val missingParts = findMissingSubQuestionParts(analysis.subQuestions, output)
      if (missingParts.isNotEmpty()) {
        issues.add("Response may not have answered part(s): ${missingParts.joinToString(", ")}.")
        output += "\n\n*Note: It looks like part(s) ${missingParts.joinToString(", ")} of your question may be missing — ask me to answer that part specifically if needed.*"
        partialCaution = true
      }
    }

    // 12. Classify final AnswerConfidence honestly
    val (confidence, reason) = when {
      severeFailure ->
        AnswerConfidence.LOW_CONFIDENCE to "Response showed zero topic overlap with the question."
      mathVerified ->
        AnswerConfidence.HIGH_CONFIDENCE to "Independently verified by local deterministic solver."
      (usedOnlineContext || hasDocContext) && !codeFailed && !modelAdmitsUncertainty && !partialCaution ->
        AnswerConfidence.HIGH_CONFIDENCE to "Grounded in retrieved local document or online reference."
      codePassed && !partialCaution && !modelAdmitsUncertainty ->
        AnswerConfidence.HIGH_CONFIDENCE to "Code block passed static fence and delimiter balance checks."
      partialCaution || codeFailed || modelAdmitsUncertainty || ungroundedSpecificFact ->
        AnswerConfidence.PARTIAL_CONFIDENCE to "Response contains unverified offline details or minor caution flags."
      analysis.subject in setOf(QuestionSubject.GENERAL_CHAT, QuestionSubject.ENGLISH) ->
        AnswerConfidence.PARTIAL_CONFIDENCE to "Generated locally by the on-device language model."
      else ->
        AnswerConfidence.PARTIAL_CONFIDENCE to "Generated offline without independent deterministic verification."
    }

    return VerificationReport(
      refinedAnswer = output,
      isVerified = mathVerified,
      checksPassed = checksPassed,
      issuesDetected = issues,
      confidence = confidence,
      confidenceReason = reason,
    )
  }

  private val SEPARATOR_LINE_REGEX = Regex("""^[\s\-=*_#/~`+|.,;:()\[\]{}'"]+$|(-{6,}|={6,}|\*{6,}|_{6,})""")
  private val CODE_BOILERPLATE_REGEX = Regex(
    """^(?:std::)?(?:cout|cin|cerr|printf|scanf|puts|print|println|getline|System\.out\.print(?:ln)?|return|break|continue|case\s+|default\s*:|else\b|try\b|catch\b|finally\b|public\s*:|private\s*:|protected\s*:|override\b|//|#include|import\s+|using\s+namespace)""",
    RegexOption.IGNORE_CASE,
  )
  private val CODE_LINE_HINT_REGEX = Regex(
    """[;{}]|^\s*(?:#include|class\s+|struct\s+|void\s+|int\s+|double\s+|float\s+|bool\s+|string\s+|std::|cout\s*<<|cin\s*>>|def\s+|func\s+|fn\s+|public\s+|private\s+|protected\s+)""",
    RegexOption.IGNORE_CASE,
  )

  internal fun isDegenerateLoop(text: String): Boolean {
    if (text.length < 60) return false

    val codeBlocks = FENCE_REGEX.findAll(text).map { it.groupValues[2] }.toList()
    val proseOnly = FENCE_REGEX.replace(text, "\n").trim()

    // Check prose outside fenced code blocks (unless the entire text is unfenced code)
    if (proseOnly.isNotEmpty()) {
      if (isLikelyUnfencedCode(proseOnly)) {
        if (hasCodeRepetitionLoop(proseOnly)) return true
      } else {
        if (hasProseRepetitionLoop(proseOnly)) return true
      }
    }

    // Check inside fenced code blocks using strict consecutive non-boilerplate rules
    if (codeBlocks.any { hasCodeRepetitionLoop(it) }) return true

    return false
  }

  private fun isLikelyUnfencedCode(text: String): Boolean {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.size < 4) return false
    val codeLikeCount = lines.count { CODE_LINE_HINT_REGEX.containsMatchIn(it) }
    return codeLikeCount * 2 >= lines.size
  }

  private fun hasProseRepetitionLoop(prose: String): Boolean {
    val sentences = prose.split(Regex("""[.!?\n]+"""))
      .map { it.trim().lowercase() }
      .filter { it.length >= 12 && it.any(Char::isLetterOrDigit) && !SEPARATOR_LINE_REGEX.matches(it) }
    if (sentences.size >= 3) {
      // 3+ identical consecutive prose sentences
      var run = 1
      for (i in 1 until sentences.size) {
        if (sentences[i] == sentences[i - 1]) {
          run++
          if (run >= 3) return true
        } else {
          run = 1
        }
      }
    }
    if (sentences.size >= 4) {
      val maxCount = sentences.groupingBy { it }.eachCount().values.maxOrNull() ?: 0
      // Only flag non-consecutive repeats when one sentence dominates >= 35% of the prose
      if (maxCount >= 3 && maxCount * 100 >= sentences.size * 35) return true
    }
    // Single word repeated >= 6 times consecutively
    if (Regex("""\b([a-zA-Z]{2,})\b(?:\s+\1){5,}""", RegexOption.IGNORE_CASE).containsMatchIn(prose)) {
      return true
    }
    return false
  }

  private fun hasCodeRepetitionLoop(code: String): Boolean {
    val lines = code.lines()
      .map { it.trim() }
      .filter { it.length >= 16 && !SEPARATOR_LINE_REGEX.matches(it) && !CODE_BOILERPLATE_REGEX.containsMatchIn(it) }
    if (lines.size >= 4) {
      var run = 1
      for (i in 1 until lines.size) {
        if (lines[i] == lines[i - 1]) {
          run++
          if (run >= 4) return true
        } else {
          run = 1
        }
      }
    }
    // Word stuttering inside code (higher threshold to spare intentional padding/examples)
    if (Regex("""\b([a-zA-Z]{2,})\b(?:\s+\1){7,}""", RegexOption.IGNORE_CASE).containsMatchIn(code)) {
      return true
    }
    return false
  }

  private val NON_CODE_FENCE_LANGUAGES = setOf(
    "prompt", "text", "txt", "plain", "plaintext", "md", "markdown",
  )

  private fun salvageNonRepeatingPrefix(text: String): String? {
    val blocks = FENCE_REGEX.findAll(text).toList()
    if (blocks.isNotEmpty()) {
      val keptBlocks = mutableListOf<String>()
      for (block in blocks) {
        val lang = block.groupValues[1]
        val content = block.groupValues[2].trim()
        if (content.length >= 20 && !hasCodeRepetitionLoop(content)) {
          keptBlocks.add(block.value.trim())
        } else {
          val deduped = trimConsecutiveRepeatedLines(content)
          if (deduped.length >= 40 && !hasCodeRepetitionLoop(deduped)) {
            keptBlocks.add("```$lang\n$deduped\n```")
          }
          break
        }
      }
      if (keptBlocks.isNotEmpty()) {
        return keptBlocks.joinToString("\n\n")
      }
    }
    return null
  }

  private fun trimConsecutiveRepeatedLines(text: String): String {
    val out = mutableListOf<String>()
    var lastTrimmed = ""
    var repeatCount = 0
    for (line in text.lines()) {
      val trimmed = line.trim()
      if (trimmed.length >= 16 && !SEPARATOR_LINE_REGEX.matches(trimmed) && trimmed == lastTrimmed) {
        repeatCount++
        if (repeatCount >= 2) break
      } else {
        lastTrimmed = trimmed
        repeatCount = 1
      }
      out.add(line)
    }
    return out.joinToString("\n").trimEnd()
  }

  private fun hasPolarityContradiction(text: String): Boolean {
    val firstParagraph = text.take(320).lowercase()
    val saysYes = Regex("""^\s*(?:yes|haan|ji haan)[,.!\s]|\bit is true\b|\byeh sahi hai\b""").containsMatchIn(firstParagraph)
    val saysNo = Regex("""\bno,\s+it\s+is\s+not\b|\bit is false\b|\bit is actually not\b|\byeh sahi nahi\b|\bnahi,\s+yeh galat\b|\bgalat hai\b""").containsMatchIn(firstParagraph)
    return saysYes && saysNo
  }

  private fun findMissingSubQuestionParts(subQuestions: List<SubQuestion>, output: String): List<String> {
    val outLower = output.lowercase()
    val missing = mutableListOf<String>()
    subQuestions.forEach { part ->
      val label = part.label.ifBlank { part.index.toString() }
      val tokens = Regex("""[a-zA-Z]{4,}""")
        .findAll(part.text.lowercase())
        .map { it.value }
        .filterNot { it in STOP_WORDS }
        .distinct()
        .toList()
      if (tokens.isEmpty()) return@forEach
      val hasOverlap = tokens.any { tok -> outLower.contains(tok.take(minOf(tok.length, 5))) }
      if (!hasOverlap) missing.add(label)
    }
    return missing
  }

  fun balanceOpenCodeFences(text: String): String {
    val trimmed = text.trimEnd()
    if (trimmed.isEmpty()) return ""
    val fenceCount = Regex("```").findAll(trimmed).count()
    return if (fenceCount % 2 != 0) "$trimmed\n```" else trimmed
  }

  /**
   * Returns true if a generated response appears cut off mid-code-block
   * (odd number of triple-backtick fences or unclosed `{` / `(` / `[` inside the last block).
   */
  fun needsCodeContinuation(text: String): Boolean {
    val clean = text.trim()
    if (clean.length < 20) return false
    val fenceCount = Regex("```").findAll(clean).count()
    if (fenceCount % 2 != 0) return true
    val lastBlock = FENCE_REGEX.findAll(clean).lastOrNull() ?: return false
    val lang = lastBlock.groupValues[1].lowercase().trim()
    if (lang in NON_CODE_FENCE_LANGUAGES) return false
    val (_, issues) = verifyCodeBlocks(lastBlock.value)
    return issues.any { it.contains("mismatched") || it.contains("unclosed") }
  }

  /**
   * Stitches a continuation chunk onto a truncated code response, stripping duplicated
   * multi-line overlaps or redundant opening fences if the model repeated them.
   */
  fun mergeCodeContinuation(original: String, continuation: String): String {
    val orig = original.trimEnd()
    var cont = continuation.trim()
    if (cont.isEmpty()) return orig
    // Drop repeated opening fence if continuation echoed ```lang
    if (Regex("```").findAll(orig).count() % 2 != 0) {
      cont = cont.replaceFirst(Regex("""^```[a-zA-Z0-9_+#-]*\s*\n"""), "")
    }
    val origNonBlank = orig.lines().filter { it.isNotBlank() }.map { it.trim() }
    val contLines = cont.lines().toMutableList()
    while (contLines.isNotEmpty() && contLines.first().isBlank()) {
      contLines.removeAt(0)
    }
    var dropCount = 0
    val maxOverlap = minOf(6, origNonBlank.size, contLines.size)
    for (k in maxOverlap downTo 1) {
      val origTail = origNonBlank.takeLast(k)
      val contHead = contLines.take(k).map { it.trim() }
      if (origTail == contHead && origTail.any { it.length >= 4 }) {
        dropCount = k
        break
      }
    }
    val deduped = if (dropCount > 0) {
      contLines.drop(dropCount).joinToString("\n")
    } else {
      val lastLine = origNonBlank.lastOrNull().orEmpty()
      if (lastLine.length >= 4 && contLines.firstOrNull()?.trim() == lastLine) {
        contLines.drop(1).joinToString("\n")
      } else {
        contLines.joinToString("\n")
      }
    }
    val merged = when {
      deduped.isBlank() -> orig
      orig.endsWith("\n") || deduped.startsWith("\n") -> orig + deduped
      else -> "$orig\n$deduped"
    }
    return balanceOpenCodeFences(merged)
  }

  /**
   * Statically checks Markdown fenced code blocks for unbalanced fences, braces,
   * parentheses, and brackets (skipping non-code prompt/text blocks).
   */
  internal fun verifyCodeBlocks(text: String): Pair<List<String>, List<String>> {
    val passed = mutableListOf<String>()
    val issues = mutableListOf<String>()

    val fenceCount = Regex("```").findAll(text).count()
    if (fenceCount % 2 != 0) {
      issues.add("Code block fence (```) appears unclosed or truncated.")
      return passed to issues
    }

    val blocks = FENCE_REGEX.findAll(text).toList()
    if (blocks.isEmpty()) return passed to issues

    for ((idx, block) in blocks.withIndex()) {
      val lang = block.groupValues[1].lowercase().trim()
      val code = block.groupValues[2].trim()
      if (code.length < 8) {
        issues.add("Code block ${idx + 1} looks incomplete or empty.")
        continue
      }
      if (lang in NON_CODE_FENCE_LANGUAGES) {
        passed.add("Prompt/text block ${idx + 1} verified with balanced Markdown fences.")
        continue
      }
      val result = CodeSyntaxValidator.validate(code, lang)
      if (result.isClean) {
        passed.add("Code block ${idx + 1} (${result.language}) passed static syntax & balance checks.")
      } else {
        result.issues.forEach { issue ->
          issues.add("Code block ${idx + 1} (${result.language}): $issue")
        }
      }
      result.securityWarnings.forEach { warning ->
        issues.add("Security note (block ${idx + 1}): $warning")
      }
    }

    return passed to issues
  }

  private val STOP_WORDS = setOf(
    "what", "when", "where", "which", "that", "this", "with", "from", "about",
    "explain", "define", "write", "give", "tell", "find", "calculate", "solve",
    "please", "short", "step", "answer", "question", "hindi", "english", "hinglish",
    "difference", "between", "does", "have", "your", "into", "more", "some",
  )
}
