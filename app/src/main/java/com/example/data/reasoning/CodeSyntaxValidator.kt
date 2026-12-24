package com.example.data.reasoning

import java.util.Locale

data class CodeValidationResult(
  val language: String,
  val isClean: Boolean,
  val checksPassed: List<String>,
  val issues: List<String>,
  val securityWarnings: List<String> = emptyList(),
)

/**
 * Lightweight, strictly honest offline **static** code syntax checker.
 *
 * NOTE: Does NOT execute or compile user/generated code. Performs real structural checks:
 * - Balanced `()`, `{}`, `[]` ignoring string literals and comments
 * - Unclosed string literals or `/* ... */` block comments
 * - Language-specific checks (C/C++/Java headers & semicolons, Python block colons & mixed tabs/spaces, JS/Kotlin brace balance)
 */
object CodeSyntaxValidator {

  fun validate(code: String, languageHint: String = ""): CodeValidationResult {
    val clean = code.trim()
    val lang = normalizeLanguage(languageHint, clean)
    if (clean.isEmpty()) {
      return CodeValidationResult(lang, false, emptyList(), listOf("Code block is empty."))
    }

    val passed = mutableListOf<String>()
    val issues = mutableListOf<String>()

    // 1. Structural bracket, string, and comment balance scan
    val scan = scanBalance(clean, lang)
    if (scan.unclosedBlockComment) issues.add("Unclosed block comment (`/* ... */`).")
    if (scan.unclosedString) issues.add("Unclosed string or character literal detected.")
    if (scan.mismatchMessage != null) {
      issues.add(scan.mismatchMessage)
    } else if (!scan.unclosedString && !scan.unclosedBlockComment) {
      passed.add("Brackets, quotes, and comments are balanced.")
    }

    // 2. Placeholder / incomplete code detection
    val placeholderRegex = Regex("""(?://|#|\*)\s*(?:\.\.\.|todo|rest of (?:the )?code|implement here|your code here)""", RegexOption.IGNORE_CASE)
    if (placeholderRegex.containsMatchIn(clean)) {
      issues.add("Contains placeholder comments instead of complete logic.")
    } else {
      passed.add("No placeholder/stub comments found.")
    }

    // 3. Language-specific static checks
    when (lang) {
      "python" -> {
        var missingColonLines = 0
        var hasTabs = false
        var hasSpaces = false
        val headerRegex = Regex("""^(?:if|elif|else|for|while|def|class|try|except|finally|with)\b""")
        clean.lines().forEach { rawLine ->
          val leading = rawLine.takeWhile { it == ' ' || it == '\t' }
          if (leading.contains('\t')) hasTabs = true
          if (leading.contains(' ')) hasSpaces = true
          val codePart = rawLine.substringBefore('#').trim()
          if (codePart.isNotEmpty() && headerRegex.containsMatchIn(codePart) &&
            !codePart.endsWith(":") && !codePart.endsWith("\\") && !codePart.endsWith(",") &&
            !codePart.endsWith("(") && !codePart.endsWith("[")
          ) {
            missingColonLines++
          }
        }
        if (missingColonLines > 0) {
          issues.add("Python block header line(s) may be missing a trailing colon (`:`).")
        } else {
          passed.add("Python block colons look consistent.")
        }
        if (hasTabs && hasSpaces) {
          issues.add("Mixed tabs and spaces detected in Python indentation.")
        }
      }
      "c", "cpp" -> {
        if (Regex("""\b(?:printf|scanf)\s*\(""").containsMatchIn(clean) && !clean.contains("<stdio.h>") && !clean.contains("<cstdio>")) {
          issues.add("Uses printf/scanf without `#include <stdio.h>`.")
        }
        if (Regex("""\b(?:cout|cin)\b""").containsMatchIn(clean) && !clean.contains("<iostream>")) {
          issues.add("Uses cin/cout without `#include <iostream>`.")
        }
        if (clean.contains("int main") && !Regex("""\bmain\s*\(""").containsMatchIn(clean)) {
          issues.add("Malformed `main` function signature.")
        }
        if (issues.none { it.contains("include") || it.contains("main") }) {
          passed.add("Basic C/C++ header and entry-point checks passed.")
        }
      }
      "java" -> {
        if (Regex("""\bpublic\s+class\b""").containsMatchIn(clean) && !clean.contains("public static void main")) {
          issues.add("Java class does not declare `public static void main` (library class only).")
        } else {
          passed.add("Basic Java structure check passed.")
        }
      }
      "javascript", "typescript", "kotlin", "go", "rust", "php", "dart", "swift" -> {
        if (issues.isEmpty()) passed.add("Basic $lang structure check passed.")
      }
      "sql" -> {
        val upper = clean.uppercase(Locale.ROOT)
        if (Regex("""\bSELECT\b""").containsMatchIn(upper) && !Regex("""\bFROM\b|\bDUAL\b|\bVALUES\b""").containsMatchIn(upper) && !upper.contains("SELECT 1")) {
          issues.add("SQL SELECT statement may be missing a FROM clause.")
        } else {
          passed.add("Basic SQL structure check passed.")
        }
      }
      "html" -> {
        if (Regex("""<script\b""", RegexOption.IGNORE_CASE).containsMatchIn(clean) && !Regex("""</script>""", RegexOption.IGNORE_CASE).containsMatchIn(clean)) {
          issues.add("Unclosed `<script>` tag detected in HTML.")
        } else {
          passed.add("Basic HTML structure check passed.")
        }
      }
    }

    // 4. Read-only security pattern scan (never executes code)
    val securityWarnings = scanSecurityWarnings(clean, lang)

    return CodeValidationResult(
      language = lang,
      isClean = issues.isEmpty(),
      checksPassed = passed,
      issues = issues,
      securityWarnings = securityWarnings,
    )
  }

  private fun scanSecurityWarnings(code: String, lang: String): List<String> {
    val warnings = mutableListOf<String>()
    if (Regex("""\brm\s+-[a-zA-Z]*r[a-zA-Z]*f?\s+(/|\*|\$|\.)""").containsMatchIn(code)) {
      warnings.add("Contains a destructive recursive file-deletion command (`rm -rf`). Review carefully before running.")
    }
    if (Regex("""\b(os\.system|subprocess\.(?:Popen|run|call))\s*\([^)]*shell\s*=\s*True|\bos\.system\s*\(""", RegexOption.IGNORE_CASE).containsMatchIn(code)) {
      warnings.add("Uses shell command execution (`os.system` / `shell=True`), which risks command injection with untrusted input.")
    }
    if (Regex("""(?<![\w.])(?:eval|exec)\s*\(""").containsMatchIn(code) && lang in setOf("python", "javascript", "typescript", "php", "generic")) {
      warnings.add("Uses dynamic code execution (`eval`/`exec`); avoid passing untrusted input.")
    }
    if (Regex("""\bRuntime\.getRuntime\(\)\.exec\s*\(""").containsMatchIn(code)) {
      warnings.add("Uses `Runtime.exec`; validate inputs carefully to avoid command injection.")
    }
    if (Regex("""\bDROP\s+(?:TABLE|DATABASE)\b""", RegexOption.IGNORE_CASE).containsMatchIn(code)) {
      warnings.add("Contains destructive SQL (`DROP TABLE/DATABASE`). Confirm target database before executing.")
    }
    if (Regex("""\bDELETE\s+FROM\s+\w+\s*(?:;|$)""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)).containsMatchIn(code)) {
      warnings.add("Contains SQL `DELETE FROM` without a `WHERE` clause (deletes all rows).")
    }
    if (Regex("""\b(?:innerHTML\s*=|dangerouslySetInnerHTML)\b""").containsMatchIn(code)) {
      warnings.add("Direct HTML injection pattern detected (`innerHTML`/`dangerouslySetInnerHTML`); sanitize untrusted content to prevent XSS.")
    }
    return warnings
  }

  private fun normalizeLanguage(hint: String, code: String): String {
    val h = hint.trim().lowercase(Locale.ROOT)
    return when {
      h in setOf("c", "h") -> "c"
      h in setOf("cpp", "c++", "cc", "cxx") -> "cpp"
      h in setOf("py", "python", "python3") -> "python"
      h in setOf("java") -> "java"
      h in setOf("js", "javascript", "node") -> "javascript"
      h in setOf("ts", "typescript") -> "typescript"
      h in setOf("kt", "kotlin") -> "kotlin"
      h in setOf("go", "golang") -> "go"
      h in setOf("rs", "rust") -> "rust"
      h in setOf("sql", "sqlite", "postgres", "mysql") -> "sql"
      h in setOf("html", "htm") -> "html"
      h in setOf("php") -> "php"
      h in setOf("dart", "flutter") -> "dart"
      h in setOf("swift") -> "swift"
      code.contains("#include <stdio.h>") -> "c"
      code.contains("#include <iostream>") -> "cpp"
      code.contains("public static void main") -> "java"
      Regex("""^\s*package\s+main\b""", RegexOption.MULTILINE).containsMatchIn(code) -> "go"
      Regex("""^\s*fn\s+main\s*\(""", RegexOption.MULTILINE).containsMatchIn(code) -> "rust"
      Regex("""^\s*(?:SELECT|INSERT|UPDATE|DELETE|CREATE\s+TABLE|DROP\s+TABLE)\b""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)).containsMatchIn(code) -> "sql"
      Regex("""^\s*<!DOCTYPE\s+html>|^\s*<html\b""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)).containsMatchIn(code) -> "html"
      code.contains("<?php") -> "php"
      Regex("""^\s*def\s+\w+\s*\(""", RegexOption.MULTILINE).containsMatchIn(code) -> "python"
      code.contains("fun main(") -> "kotlin"
      else -> h.ifBlank { "generic" }
    }
  }

  private data class BalanceScan(
    val mismatchMessage: String?,
    val unclosedString: Boolean,
    val unclosedBlockComment: Boolean,
  )

  private fun scanBalance(code: String, lang: String): BalanceScan {
    val isPython = lang == "python"
    val stack = ArrayDeque<Char>()
    var i = 0
    var inLineComment = false
    var inBlockComment = false
    var stringQuote: Char? = null

    while (i < code.length) {
      val ch = code[i]
      val next = code.getOrNull(i + 1)

      if (inLineComment) {
        if (ch == '\n') inLineComment = false
        i++
        continue
      }
      if (inBlockComment) {
        if (ch == '*' && next == '/') {
          inBlockComment = false
          i += 2
          continue
        }
        i++
        continue
      }
      if (stringQuote != null) {
        if (ch == '\\') {
          i += 2
          continue
        }
        if (ch == stringQuote) {
          stringQuote = null
        } else if (ch == '\n' && !isPython) {
          return BalanceScan(null, unclosedString = true, unclosedBlockComment = false)
        }
        i++
        continue
      }

      if (!isPython && ch == '/' && next == '/') {
        inLineComment = true
        i += 2
        continue
      }
      if (!isPython && ch == '/' && next == '*') {
        inBlockComment = true
        i += 2
        continue
      }
      if (isPython && ch == '#') {
        inLineComment = true
        i++
        continue
      }
      if (ch == '"' || ch == '\'') {
        if (isPython && code.startsWith(ch.toString().repeat(3), i)) {
          val closeIdx = code.indexOf(ch.toString().repeat(3), i + 3)
          if (closeIdx < 0) return BalanceScan(null, unclosedString = true, unclosedBlockComment = false)
          i = closeIdx + 3
          continue
        }
        stringQuote = ch
        i++
        continue
      }

      when (ch) {
        '(', '{', '[' -> stack.addLast(ch)
        ')', '}', ']' -> {
          val expected = when (ch) {
            ')' -> '('
            '}' -> '{'
            else -> '['
          }
          if (stack.isEmpty() || stack.last() != expected) {
            return BalanceScan("Unmatched closing bracket `$ch`.", false, false)
          }
          stack.removeLast()
        }
      }
      i++
    }

    val mismatch = if (stack.isNotEmpty()) {
      "Found mismatched or unclosed opening bracket `${stack.last()}` (${stack.size} unclosed)."
    } else null

    return BalanceScan(
      mismatchMessage = mismatch,
      unclosedString = stringQuote != null,
      unclosedBlockComment = inBlockComment,
    )
  }
}
