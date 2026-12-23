package com.example.data.email

data class ParsedGeneratedEmail(
  val subject: String?,
  val body: String,
)

/**
 * Structured offline prompt builders for the local LiteRT-LM model covering writing,
 * smart replies, rewriting/grammar, translation, and fact-separated email summarization.
 */
object EmailPromptBuilder {

  /**
   * Builds a focused system instruction tailored to high-quality, ready-to-send emails
   * grounded strictly in supplied documents and user conditions.
   */
  fun buildEmailSystemInstruction(
    tone: EmailTone,
    language: String,
    isExecutiveProfessional: Boolean = false,
    hasDocumentContext: Boolean = false,
    hasConditions: Boolean = false,
  ): String = buildString {
    if (isExecutiveProfessional) {
      append("You are an executive email writer. Write crisp, persuasive, ready-to-send emails in $language with a ${tone.label.lowercase()} tone.\n")
    } else {
      append("You are a skilled email writer. Write clear, natural, ready-to-send emails in $language with a ${tone.label.lowercase()} tone.\n")
    }
    append("Writing quality rules:\n")
    append("- Write a specific, informative Subject line (5-9 words, never vague).\n")
    append("- Open with a respectful greeting and state the exact purpose in the very first sentence.\n")
    append("- Keep paragraphs short (2-3 sentences max) and use concise bullet points when listing multiple dates, figures, or requirements.\n")
    append("- Avoid robotic filler (such as \"I hope this email finds you well\" or repetitive apologies); write naturally and confidently.\n")
    append("- End with one clear call-to-action or next step (plus deadline if provided) and a polite sign-off.\n")
    if (hasDocumentContext) {
      append("- Fact accuracy: Every name, date, amount, reference ID, and term MUST match the source document verbatim. Never invent missing details — use [Bracketed Placeholder] if required information is absent.\n")
    }
    if (hasConditions) {
      append("- Condition compliance: Follow EVERY numbered user condition strictly without skipping any requirement.\n")
    }
    append("- Output ONLY the email starting with \"Subject: ...\". Do NOT add commentary, explanations, or markdown code fences.")
  }

  /**
   * Converts user-supplied conditions (newlines, semicolons, bullets) into a clear numbered
   * checklist so even compact local models comply with every rule reliably.
   */
  fun formatConditionsChecklist(conditions: String): String {
    val rawItems = conditions
      .replace("\r\n", "\n")
      .split('\n', ';')
      .map { line ->
        line.trim()
          .removePrefix("-")
          .removePrefix("*")
          .removePrefix("•")
          .replace(Regex("^\\d+[.)]\\s*"), "")
          .trim()
      }
      .filter { it.isNotBlank() }

    if (rawItems.isEmpty()) return ""
    return rawItems.mapIndexed { idx, item -> "${idx + 1}. $item" }.joinToString("\n")
  }

  fun buildComposePrompt(
    recipient: String,
    subject: String,
    purpose: String,
    mainMessage: String,
    tone: EmailTone,
    language: String,
    isExecutiveProfessional: Boolean = false,
    conditions: String = "",
    documentContext: String = "",
  ): String = buildString {
    if (isExecutiveProfessional) {
      append("Task: Draft a polished, high-impact executive email ready to send.\n")
    } else {
      append("Task: Draft a clear, well-structured, ready-to-send email.\n")
    }
    if (recipient.isNotBlank()) append("Recipient: ${recipient.trim()}\n")
    if (subject.isNotBlank()) append("Subject hint: ${subject.trim()}\n")
    if (purpose.isNotBlank()) append("Purpose: ${purpose.trim()}\n")
    append("Tone: ${tone.label}\n")
    append("Language: $language\n")

    val checklist = formatConditionsChecklist(conditions)
    if (checklist.isNotBlank()) {
      append("\nMandatory conditions (MUST satisfy every numbered item):\n")
      append("$checklist\n")
    }

    if (documentContext.isNotBlank()) {
      append("\nSource document facts (quote dates, amounts, names, and IDs accurately; do NOT invent facts):\n")
      append("${documentContext.trim()}\n")
    }

    if (mainMessage.isNotBlank()) {
      append("\nAdditional message / key points:\n${mainMessage.trim()}\n")
    }

    append(
      "\nOutput format (exact):\n" +
        "Subject: <specific, concise subject line>\n\n" +
        "<greeting>\n\n" +
        "<short opening sentence stating the purpose>\n\n" +
        "<well-structured body — short paragraphs or bullets for key document facts/conditions>\n\n" +
        "<clear call-to-action / next step>\n\n" +
        "<closing>\n" +
        "[Your Name]"
    )
  }

  fun buildReplyPrompt(
    originalEmail: String,
    replyType: EmailReplyType,
    tone: EmailTone,
    language: String,
    extraNotes: String = "",
    conditions: String = "",
    documentContext: String = "",
  ): String = buildString {
    append("Task: Write a crisp, ready-to-send email reply grounded in the original email.\n")
    append("Reply intent: ${replyType.label} — ${replyType.instruction}\n")
    append("Tone: ${tone.label}\n")
    append("Language: $language\n")

    val checklist = formatConditionsChecklist(conditions)
    if (checklist.isNotBlank()) {
      append("\nMandatory conditions (MUST satisfy every numbered item):\n$checklist\n")
    }

    if (documentContext.isNotBlank()) {
      append("\nSource document facts (quote accurately; do NOT invent missing details):\n${documentContext.trim()}\n")
    }

    if (extraNotes.isNotBlank()) {
      append("\nAdditional details from the user: ${extraNotes.trim()}\n")
    }

    append("\nOriginal email:\n\"\"\"\n${originalEmail.trim().take(6000)}\n\"\"\"\n\n")
    append(
      "Output format (exact):\n" +
        "Subject: Re: <appropriate subject>\n\n" +
        "<greeting>\n\n" +
        "<clear reply body addressing every relevant point>\n\n" +
        "<next step / call-to-action>\n\n" +
        "<closing>\n" +
        "[Your Name]\n" +
        "Do not invent facts that weren't provided."
    )
  }

  fun buildImprovePrompt(
    emailText: String,
    improvementType: EmailImprovementType,
    tone: EmailTone,
    language: String,
  ): String = buildString {
    append("Edit the email below according to this instruction: ${improvementType.instruction}\n")
    append("Target tone: ${tone.label}\n")
    append("Language: $language\n")
    append("IMPORTANT: Preserve every fact, date, name, amount, and commitment exactly.\n\n")
    append("Original email:\n\"\"\"\n${emailText.trim().take(6000)}\n\"\"\"\n\n")
    append("Return only the polished email (keep the Subject: line if present in the original).")
  }

  fun buildTranslatePrompt(
    emailText: String,
    targetLanguage: String,
  ): String = buildString {
    append("Translate the email below accurately into $targetLanguage.\n")
    append("Preserve formatting, names, dates, numbers, and polite tone. Do not omit sentences.\n\n")
    append("Email:\n\"\"\"\n${emailText.trim().take(6000)}\n\"\"\"\n\n")
    append("Return only the translated email.")
  }

  fun buildSummarizePrompt(
    emailText: String,
    language: String = "English",
  ): String = buildString {
    append("Analyze the email below and write a structured summary in $language.\n")
    append("Clearly separate facts found directly in the email from your suggested next steps.\n\n")
    append("Email:\n\"\"\"\n${emailText.trim().take(6500)}\n\"\"\"\n\n")
    append(
      "Use these exact headings:\n" +
        "## Short Summary\n" +
        "## Important Points (from email)\n" +
        "## Requested Actions\n" +
        "## Important Dates & Deadlines\n" +
        "## Questions Requiring a Response\n" +
        "## AI-Suggested Next Steps (not stated in email)\n\n" +
        "Write \"None mentioned\" under any heading where the email provides no details."
    )
  }

  fun parseGeneratedEmail(raw: String): ParsedGeneratedEmail {
    var cleaned = raw.trim()
    // Strip wrapping markdown code fences emitted by some compact models
    if (cleaned.startsWith("```")) {
      cleaned = cleaned
        .removePrefix("```markdown")
        .removePrefix("```text")
        .removePrefix("```")
        .trimStart('\r', '\n', ' ')
      if (cleaned.endsWith("```")) {
        cleaned = cleaned.removeSuffix("```").trimEnd()
      }
    }

    val lines = cleaned.lines()
    val subjectLineIdx = lines.indexOfFirst { line ->
      val normalized = line.trim().replace("**", "")
      normalized.startsWith("Subject:", ignoreCase = true)
    }

    return if (subjectLineIdx in 0..4) {
      val subjectLine = lines[subjectLineIdx].trim().replace("**", "")
      val subject = subjectLine.substringAfter(':').trim().trim('"')
      val remaining = lines.drop(subjectLineIdx + 1).joinToString("\n").trim()
      ParsedGeneratedEmail(
        subject = subject.ifBlank { null },
        body = remaining.ifBlank { cleaned },
      )
    } else {
      ParsedGeneratedEmail(subject = null, body = cleaned)
    }
  }
}
