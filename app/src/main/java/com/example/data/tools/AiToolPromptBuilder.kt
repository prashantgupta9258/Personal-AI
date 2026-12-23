package com.example.data.tools

/**
 * Structured offline prompt builders for all 15 Part 7 AI tools.
 * Grounds math prompts in verified LocalMathEngine calculations and study prompts
 * in retrieved Part 5 document chunks when selected.
 */
object AiToolPromptBuilder {

  fun buildPrompt(
    toolId: AiToolId,
    input: String,
    primaryOption: String,
    secondaryOption: String,
    tertiaryOption: String,
    verifiedMath: MathEngineResult? = null,
    documentContext: String = "",
  ): String {
    val cleanInput = input.trim().take(7000)
    return when (toolId) {
      AiToolId.CODING -> buildCodingPrompt(cleanInput, primaryOption, secondaryOption, tertiaryOption)
      AiToolId.MATH -> buildMathPrompt(cleanInput, primaryOption, secondaryOption, verifiedMath)
      AiToolId.TRANSLATOR -> buildTranslatorPrompt(cleanInput, primaryOption, secondaryOption, tertiaryOption)
      AiToolId.WRITING -> buildWritingPrompt(cleanInput, primaryOption, secondaryOption, tertiaryOption)
      AiToolId.GRAMMAR -> buildGrammarPrompt(cleanInput, primaryOption, secondaryOption)
      AiToolId.SUMMARIZER -> buildSummarizerPrompt(cleanInput, primaryOption, secondaryOption, documentContext)
      AiToolId.STUDY -> buildStudyPrompt(cleanInput, primaryOption, secondaryOption, documentContext)
      AiToolId.QA -> buildQaPrompt(cleanInput, primaryOption, secondaryOption, documentContext)
      AiToolId.BRAINSTORMING -> buildBrainstormingPrompt(cleanInput, primaryOption, secondaryOption)
      AiToolId.RESUME -> buildResumePrompt(cleanInput, primaryOption, secondaryOption)
      AiToolId.INTERVIEW -> buildInterviewPrompt(cleanInput, primaryOption, secondaryOption)
      AiToolId.NOTES -> buildNotesPrompt(cleanInput, primaryOption, secondaryOption, documentContext)
      AiToolId.CONTENT_CREATOR -> buildCreatorPrompt(cleanInput, primaryOption, secondaryOption, tertiaryOption)
      AiToolId.EXPLANATION -> buildExplanationPrompt(cleanInput, primaryOption, secondaryOption)
      AiToolId.GENERAL_KNOWLEDGE -> buildGeneralKnowledgePrompt(cleanInput, primaryOption, secondaryOption)
    }
  }

  private fun buildCodingPrompt(input: String, language: String, action: String, targetLang: String): String =
    buildString {
      append("You are an expert software engineer. Task: $action in $language.\n")
      if (action == "Convert Language" && targetLang.isNotBlank()) {
        append("Convert the provided $language code into idiomatic $targetLang.\n")
      }
      append("Always place real, compilable $language code inside a SINGLE fenced Markdown block with the language tag (e.g., ```${language.lowercase()}). Never output comment-only placeholders.\n")
      append("If the request uses \"WAP\", it means \"Write a Program\" in $language (not \"Web Application\").\n")
      append("Provide ONLY ONE complete solution, then explain key logic, edge cases, and time/space complexity briefly and STOP immediately. Never repeat the code. Do not claim to have executed the code.\n\n")
      append("Request / Code:\n$input")
    }

  private fun buildMathPrompt(
    input: String,
    topic: String,
    style: String,
    verifiedMath: MathEngineResult?,
  ): String = buildString {
    append("You are a rigorous mathematics tutor. Topic: $topic. Style: $style.\n")
    append("Use clean mathematical notation (display equations inside $$...$$ when appropriate).\n")
    if (verifiedMath != null && verifiedMath.isSolvedLocally) {
      append("GROUND TRUTH (computed deterministically by the local math engine — DO NOT contradict this numeric result):\n")
      append("Result: ${verifiedMath.headlineResult}\n")
      append("Verification: ${verifiedMath.verificationNote}\n\n")
      append("Explain the steps clearly so a student understands how to reach this exact verified result.\n\n")
    } else {
      append("Show every step clearly and double-check all arithmetic carefully.\n\n")
    }
    append("Problem:\n$input")
  }

  private fun buildTranslatorPrompt(
    input: String,
    targetLanguage: String,
    style: String,
    sourceLanguage: String,
  ): String = buildString {
    append("Translate the text below accurately into $targetLanguage.\n")
    if (sourceLanguage.isNotBlank() && sourceLanguage != "Auto-detect") {
      append("Source language: $sourceLanguage.\n")
    }
    append("Translation style: $style.\n")
    if (targetLanguage.equals("Hinglish", ignoreCase = true)) {
      append("Use natural conversational Hinglish written in the Roman/Latin alphabet.\n")
    }
    append("Preserve the original meaning, formatting, names, and numbers. Return only the translated text.\n\n")
    append("Text:\n\"\"\"\n$input\n\"\"\"")
  }

  private fun buildWritingPrompt(input: String, format: String, tone: String, length: String): String =
    "Write a $length $format in a $tone tone based on the brief below.\n" +
      "Use clean headings, smooth structure, and natural phrasing ready to use.\n\n" +
      "Brief:\n$input"

  private fun buildGrammarPrompt(input: String, action: String, tone: String): String =
    "Apply this editing task to the text below: $action.\n" +
      "Target tone: $tone.\n" +
      "Preserve the original meaning and facts. First provide the revised text clearly, then add a brief bulleted list of the key fixes made.\n\n" +
      "Original text:\n\"\"\"\n$input\n\"\"\""

  private fun buildSummarizerPrompt(
    input: String,
    format: String,
    length: String,
    documentContext: String,
  ): String = buildString {
    append("Summarize the content below. Format: $format. Length: $length.\n")
    append("Stick strictly to facts present in the text.\n")
    if (documentContext.isNotBlank()) {
      append("\nDocument excerpts:\n$documentContext\n")
    }
    if (input.isNotBlank()) {
      append("\nText:\n\"\"\"\n$input\n\"\"\"")
    }
  }

  private fun buildStudyPrompt(
    input: String,
    mode: String,
    language: String,
    documentContext: String,
  ): String = buildString {
    append("You are a clear, supportive academic tutor. Mode: $mode. Explanation language: $language.\n")
    if (language.equals("Hinglish", ignoreCase = true)) {
      append("Explain using clear Hinglish (Roman script) while keeping technical terms in English.\n")
    }
    if (mode == "Flashcards") {
      append("Format each flashcard as:\n**Q1:** <question>\n**A1:** <concise answer>\n")
    } else if (mode == "Viva Q&A" || mode == "Practice Questions") {
      append("Provide numbered questions followed by clear, exam-ready answers.\n")
    }
    if (documentContext.isNotBlank()) {
      append("\nUse these local document excerpts and cite their page numbers ([Page X]):\n$documentContext\n\n")
    }
    append("Topic / Request:\n$input")
  }

  private fun buildQaPrompt(
    input: String,
    depth: String,
    language: String,
    documentContext: String,
  ): String = buildString {
    append("Answer the question accurately offline. Depth: $depth. Language: $language.\n")
    append("You have NO live internet access — if the answer depends on recent or real-time events, state that clearly.\n")
    if (documentContext.isNotBlank()) {
      append("\nGround your answer in these document excerpts and cite [Page X]:\n$documentContext\n\n")
    }
    append("Question:\n$input")
  }

  private fun buildBrainstormingPrompt(input: String, style: String, count: String): String =
    "Brainstorm $count with a '$style' approach for the goal below.\n" +
      "Give each idea a bold title and a crisp 1–2 sentence explanation of why it works.\n\n" +
      "Goal:\n$input"

  private fun buildResumePrompt(input: String, docType: String, tone: String): String =
    "Act as an experienced career coach. Generate: $docType. Tone: $tone.\n" +
      "Use strong action verbs, clear structure, and measurable impact placeholders where numbers aren't supplied (e.g., [X%]). Do not fabricate credentials.\n\n" +
      "Candidate details / draft:\n$input"

  private fun buildInterviewPrompt(input: String, mode: String, level: String): String =
    "Prepare interview material for a $level candidate. Mode: $mode.\n" +
      "Provide structured, practical guidance tailored to the role/topic below.\n\n" +
      "Role / Topic / Question:\n$input"

  private fun buildNotesPrompt(
    input: String,
    format: String,
    length: String,
    documentContext: String,
  ): String = buildString {
    append("Organize the content below into clean, scannable notes. Format: $format. Length: $length.\n")
    append("Use clear Markdown headings and concise bullet points.\n")
    if (documentContext.isNotBlank()) {
      append("\nDocument excerpts (cite [Page X]):\n$documentContext\n\n")
    }
    if (input.isNotBlank()) {
      append("Notes / Topic:\n$input")
    }
  }

  private fun buildCreatorPrompt(input: String, format: String, tone: String, length: String): String =
    "Create a $length $format with a $tone tone.\n" +
      "Include a compelling hook, structured body, clear call-to-action, and relevant hashtags when appropriate.\n\n" +
      "Topic:\n$input"

  private fun buildExplanationPrompt(input: String, level: String, language: String): String =
    "Explain the concept below clearly for this audience: $level. Language: $language.\n" +
      "Use clear headings, a concrete real-world example or analogy, and a 2-bullet recap.\n\n" +
      "Concept:\n$input"

  private fun buildGeneralKnowledgePrompt(input: String, mode: String, language: String): String =
    "You are Seetal, a smart, accurate offline AI assistant. Mode: $mode. Language: $language.\n" +
      "IMPORTANT: You are running completely offline with no internet access. Do not claim to have checked live data or recent news. If a fact might have changed recently, note that briefly. Answer directly and accurately without repeating yourself.\n\n" +
      "Question:\n$input"
}
