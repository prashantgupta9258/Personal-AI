package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CodeBlockBackgroundDark
import com.example.ui.theme.CodeBlockHeaderDark
import com.example.ui.theme.CodeBlockTextDark
import com.example.ui.theme.JetBrainsMono
import kotlinx.coroutines.delay

private sealed class MarkdownBlock {
  data class Paragraph(val text: String) : MarkdownBlock()
  data class Heading(val level: Int, val text: String) : MarkdownBlock()
  data class BulletItem(val marker: String, val text: String) : MarkdownBlock()
  data class Quote(val text: String) : MarkdownBlock()
  data class CodeBlock(val language: String, val code: String) : MarkdownBlock()
  data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock()
  data class MathBlock(val expression: String) : MarkdownBlock()
}

// Syntax highlight colors tailored for deep navy code blocks
private val SyntaxKeyword = Color(0xFF7DD3FC)
private val SyntaxString = Color(0xFF86EFAC)
private val SyntaxComment = Color(0xFF94A3B8)
private val SyntaxNumber = Color(0xFFFCD34D)
private val SyntaxAnnotation = Color(0xFF5EEAD4)

private val CODE_KEYWORDS = setOf(
  "fun", "val", "var", "class", "interface", "object", "data", "sealed", "enum",
  "if", "else", "when", "switch", "case", "default", "for", "foreach", "while", "do",
  "return", "break", "continue", "try", "catch", "finally", "throw", "throws",
  "import", "include", "using", "namespace", "package", "private", "public", "protected",
  "internal", "static", "final", "readonly", "override", "virtual", "abstract", "suspend",
  "void", "int", "long", "float", "double", "char", "bool", "boolean", "string", "String",
  "struct", "typedef", "auto", "constexpr", "template", "typename", "nullptr", "sizeof",
  "true", "false", "null", "None", "True", "False", "def", "lambda", "with", "yield",
  "from", "as", "async", "await", "function", "const", "let", "export", "type", "extends",
  "implements", "new", "echo", "php", "endif", "endforeach", "require", "isset",
  "SELECT", "FROM", "WHERE", "INSERT", "UPDATE", "DELETE", "CREATE", "TABLE", "JOIN",
  "LEFT", "RIGHT", "INNER", "ORDER", "BY", "GROUP", "HAVING", "LIMIT", "VALUES",
  "AND", "OR", "NOT", "NULL", "AS", "ON", "DISTINCT", "PRIMARY", "KEY",
)

private val CODE_COMMENT_REGEX = Regex("""(//[^\n]*|#[^\n]*)""")
private val CODE_STRING_REGEX = Regex(""""([^"\\]|\\.)*"|'([^'\\]|\\.)*'""")
private val CODE_ANNOTATION_REGEX = Regex("""@[A-Za-z_][A-Za-z0-9_]*""")
private val CODE_NUMBER_REGEX = Regex("""\b\d+(\.\d+)?[fFLl]?\b""")
private val CODE_WORD_REGEX = Regex("""\b[A-Za-z_][A-Za-z0-9_]*\b""")
private val CODE_HIGHLIGHT_PATTERNS = listOf(
  CODE_COMMENT_REGEX to SpanStyle(color = SyntaxComment, fontStyle = FontStyle.Italic),
  CODE_STRING_REGEX to SpanStyle(color = SyntaxString),
  CODE_ANNOTATION_REGEX to SpanStyle(color = SyntaxAnnotation),
  CODE_NUMBER_REGEX to SpanStyle(color = SyntaxNumber),
)
private val MATH_FRAC_REGEX = Regex("""\\frac\{([^}]*)\}\{([^}]*)\}""")
private val TABLE_SEPARATOR_REGEX = Regex("""^\s*\|?\s*:?-+:?\s*(\|\s*:?-+:?\s*)+\|?\s*$""")
private val NUMBERED_LIST_REGEX = Regex("""^\d+\.\s+""")

/**
 * Rich native Markdown renderer supporting:
 * - Headings (# / ## / ###)
 * - Bold, italic, inline code, inline math ($...$)
 * - Bullet & numbered lists
 * - Blockquotes
 * - Responsive Markdown tables (horizontally scrollable on small phones)
 * - Fenced code blocks with syntax highlighting & Copy button
 * - Display mathematical expressions ($$...$$)
 * - Native text selection via SelectionContainer
 */
@Composable
fun MarkdownText(
  content: String,
  textColor: Color,
  modifier: Modifier = Modifier,
  isStreaming: Boolean = false,
) {
  val blocks = remember(content) { parseMarkdownBlocks(content) }
  val codeBg = MaterialTheme.colorScheme.surfaceVariant

  SelectionContainer {
    Column(
      modifier = modifier,
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      blocks.forEachIndexed { idx, block ->
        androidx.compose.runtime.key(idx, block::class) {
          when (block) {
            is MarkdownBlock.CodeBlock -> CodeBlockCard(
              language = block.language,
              code = block.code,
              isStreaming = isStreaming,
            )
          is MarkdownBlock.Table -> MarkdownTableCard(
            headers = block.headers,
            rows = block.rows,
            codeBg = codeBg,
            textColor = textColor,
          )
          is MarkdownBlock.MathBlock -> MathBlockCard(
            expression = block.expression,
            textColor = textColor,
          )
          is MarkdownBlock.Heading -> {
            val style = when (block.level) {
              1 -> MaterialTheme.typography.titleLarge
              2 -> MaterialTheme.typography.titleMedium
              else -> MaterialTheme.typography.titleSmall
            }
            val formatted = remember(block.text, codeBg, textColor) {
              formatInlineMarkdown(block.text, codeBg, textColor)
            }
            Text(
              text = formatted,
              style = style,
              color = textColor,
            )
          }
          is MarkdownBlock.BulletItem -> {
            val formatted = remember(block.text, codeBg, textColor) {
              formatInlineMarkdown(block.text, codeBg, textColor)
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = block.marker,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = textColor.copy(alpha = 0.85f),
              )
              Text(
                text = formatted,
                style = MaterialTheme.typography.bodyLarge,
                color = textColor,
                modifier = Modifier.weight(1f),
              )
            }
          }
          is MarkdownBlock.Quote -> {
            val formatted = remember(block.text, codeBg, textColor) {
              formatInlineMarkdown(block.text, codeBg, textColor)
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .background(textColor.copy(alpha = 0.06f))
                .padding(vertical = 6.dp, horizontal = 10.dp),
            ) {
              Box(
                modifier = Modifier
                  .width(3.dp)
                  .height(18.dp)
                  .background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(2.dp))
              )
              Spacer(modifier = Modifier.width(10.dp))
              Text(
                text = formatted,
                style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                color = textColor.copy(alpha = 0.88f),
              )
            }
          }
          is MarkdownBlock.Paragraph -> {
            val formatted = remember(block.text, codeBg, textColor) {
              formatInlineMarkdown(block.text, codeBg, textColor)
            }
            Text(
              text = formatted,
              style = MaterialTheme.typography.bodyLarge,
              color = textColor,
            )
          }
        }
        }
      }
    }
  }
}

@Composable
private fun CodeBlockCard(
  language: String,
  code: String,
  isStreaming: Boolean = false,
) {
  val context = LocalContext.current
  val latestCode by rememberUpdatedState(code)
  val latestLanguage by rememberUpdatedState(language)
  var copied by remember(code) { mutableStateOf(false) }
  val highlighted = remember(code, language, isStreaming) {
    highlightCode(code, skipRegexHighlighting = isStreaming && code.length > 240)
  }

  LaunchedEffect(copied) {
    if (copied) {
      delay(1600)
      copied = false
    }
  }

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(14.dp),
    color = CodeBlockBackgroundDark,
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      DisableSelection {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(CodeBlockHeaderDark)
            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = language.ifBlank { "code" },
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
            color = CodeBlockTextDark.copy(alpha = 0.78f),
          )
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = {
                val payload = latestCode.trim('\r', '\n')
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                  type = "text/plain"
                  putExtra(Intent.EXTRA_SUBJECT, latestLanguage.ifBlank { "Code snippet" })
                  putExtra(Intent.EXTRA_TEXT, payload)
                }
                runCatching {
                  context.startActivity(Intent.createChooser(sendIntent, "Share code"))
                }
              },
              modifier = Modifier.testTag("code_block_share_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Share,
                contentDescription = "Share code block",
                tint = CodeBlockTextDark.copy(alpha = 0.82f),
                modifier = Modifier.size(16.dp),
              )
            }
            IconButton(
              onClick = {
                val payload = latestCode.trim('\r', '\n')
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(
                  ClipData.newPlainText(latestLanguage.ifBlank { "code" }, payload)
                )
                copied = true
              },
              modifier = Modifier.testTag("code_block_copy_button"),
            ) {
              Icon(
                imageVector = if (copied) Icons.Rounded.Check else Icons.Outlined.ContentCopy,
                contentDescription = if (copied) "Copied code" else "Copy code block",
                tint = if (copied) MaterialTheme.colorScheme.secondary else CodeBlockTextDark.copy(alpha = 0.82f),
                modifier = Modifier.size(16.dp),
              )
            }
          }
        }
      }
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(12.dp),
      ) {
        Text(
          text = highlighted,
          style = MaterialTheme.typography.bodySmall.copy(
            fontFamily = JetBrainsMono,
            fontSize = 13.sp,
            lineHeight = 19.sp,
          ),
        )
      }
    }
  }
}

@Composable
private fun MarkdownTableCard(
  headers: List<String>,
  rows: List<List<String>>,
  codeBg: Color,
  textColor: Color,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = textColor.copy(alpha = 0.04f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.8f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
    ) {
      Column(modifier = Modifier.width(IntrinsicSize.Max)) {
        Row(
          modifier = Modifier
            .background(textColor.copy(alpha = 0.08f))
            .padding(vertical = 8.dp),
        ) {
          headers.forEach { header ->
            Text(
              text = formatInlineMarkdown(header, codeBg, textColor),
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = textColor,
              modifier = Modifier
                .widthIn(min = 96.dp, max = 220.dp)
                .padding(horizontal = 12.dp),
            )
          }
        }
        rows.forEachIndexed { idx, row ->
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
          Row(
            modifier = Modifier
              .background(if (idx % 2 == 1) textColor.copy(alpha = 0.025f) else Color.Transparent)
              .padding(vertical = 7.dp),
          ) {
            headers.indices.forEach { colIdx ->
              val cell = row.getOrNull(colIdx).orEmpty()
              Text(
                text = formatInlineMarkdown(cell, codeBg, textColor),
                style = MaterialTheme.typography.bodySmall,
                color = textColor,
                modifier = Modifier
                  .widthIn(min = 96.dp, max = 220.dp)
                  .padding(horizontal = 12.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun MathBlockCard(
  expression: String,
  textColor: Color,
) {
  val rendered = remember(expression) { formatMathSymbols(expression) }
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = textColor.copy(alpha = 0.06f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 14.dp, vertical = 10.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = rendered,
        style = MaterialTheme.typography.bodyLarge.copy(
          fontFamily = FontFamily.Serif,
          fontStyle = FontStyle.Italic,
          letterSpacing = 0.3.sp,
        ),
        color = textColor,
      )
    }
  }
}

private fun highlightCode(
  code: String,
  skipRegexHighlighting: Boolean = false,
): AnnotatedString = buildAnnotatedString {
  append(code)
  addStyle(SpanStyle(color = CodeBlockTextDark), 0, code.length)
  if (skipRegexHighlighting || code.length > 6000) {
    return@buildAnnotatedString
  }

  CODE_HIGHLIGHT_PATTERNS.forEach { (regex, style) ->
    regex.findAll(code).forEach { match ->
      addStyle(style, match.range.first, match.range.last + 1)
    }
  }

  // Keywords (skipping matches already inside strings/comments conservatively via word regex)
  CODE_WORD_REGEX.findAll(code).forEach { match ->
    val word = match.value
    if (word in CODE_KEYWORDS) {
      addStyle(SpanStyle(color = SyntaxKeyword, fontWeight = FontWeight.Medium), match.range.first, match.range.last + 1)
    }
  }
}

private fun formatMathSymbols(raw: String): String {
  var s = raw.trim()
  val replacements = listOf(
    "\\alpha" to "α", "\\beta" to "β", "\\gamma" to "γ", "\\delta" to "δ",
    "\\theta" to "θ", "\\lambda" to "λ", "\\mu" to "μ", "\\pi" to "π",
    "\\sigma" to "σ", "\\omega" to "ω", "\\Delta" to "Δ", "\\Sigma" to "∑",
    "\\sum" to "∑", "\\prod" to "∏", "\\int" to "∫", "\\infty" to "∞",
    "\\sqrt" to "√", "\\leq" to "≤", "\\geq" to "≥", "\\neq" to "≠",
    "\\approx" to "≈", "\\times" to "×", "\\div" to "÷", "\\pm" to "±",
    "\\cdot" to "·", "\\rightarrow" to "→", "\\to" to "→", "\\in" to "∈",
    "^2" to "²", "^3" to "³",
  )
  replacements.forEach { (k, v) -> s = s.replace(k, v) }
  s = MATH_FRAC_REGEX.replace(s) { m ->
    "(${m.groupValues[1]} / ${m.groupValues[2]})"
  }
  s = s.replace("{", "").replace("}", "")
  return s
}

private fun parseMarkdownBlocks(input: String): List<MarkdownBlock> {
  val lines = input.replace("\r\n", "\n").split("\n")
  val result = mutableListOf<MarkdownBlock>()
  var i = 0
  val paragraphBuffer = mutableListOf<String>()

  fun flushParagraph() {
    if (paragraphBuffer.isNotEmpty()) {
      result.add(MarkdownBlock.Paragraph(paragraphBuffer.joinToString("\n")))
      paragraphBuffer.clear()
    }
  }

  while (i < lines.size) {
    val line = lines[i]
    val trimmed = line.trimStart()
    when {
      trimmed.startsWith("```") -> {
        flushParagraph()
        val lang = trimmed.removePrefix("```").trim()
        val codeLines = mutableListOf<String>()
        i++
        while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
          codeLines.add(lines[i])
          i++
        }
        result.add(MarkdownBlock.CodeBlock(lang, codeLines.joinToString("\n")))
      }
      trimmed.startsWith("$$") -> {
        flushParagraph()
        val singleLine = trimmed.removePrefix("$$")
        if (singleLine.contains("$$")) {
          result.add(MarkdownBlock.MathBlock(singleLine.substringBefore("$$")))
        } else {
          val exprLines = mutableListOf<String>()
          if (singleLine.isNotBlank()) exprLines.add(singleLine)
          i++
          while (i < lines.size && !lines[i].contains("$$")) {
            exprLines.add(lines[i])
            i++
          }
          if (i < lines.size) {
            val tail = lines[i].substringBefore("$$")
            if (tail.isNotBlank()) exprLines.add(tail)
          }
          result.add(MarkdownBlock.MathBlock(exprLines.joinToString("\n")))
        }
      }
      trimmed.contains("|") &&
        i + 1 < lines.size &&
        TABLE_SEPARATOR_REGEX.matches(lines[i + 1]) -> {
        flushParagraph()
        val headers = splitTableRow(line)
        i += 2 // skip separator line
        val rows = mutableListOf<List<String>>()
        while (i < lines.size && lines[i].contains("|") && lines[i].isNotBlank()) {
          rows.add(splitTableRow(lines[i]))
          i++
        }
        i-- // outer loop increments
        result.add(MarkdownBlock.Table(headers, rows))
      }
      trimmed.startsWith("### ") -> {
        flushParagraph()
        result.add(MarkdownBlock.Heading(3, trimmed.removePrefix("### ").trim()))
      }
      trimmed.startsWith("## ") -> {
        flushParagraph()
        result.add(MarkdownBlock.Heading(2, trimmed.removePrefix("## ").trim()))
      }
      trimmed.startsWith("# ") -> {
        flushParagraph()
        result.add(MarkdownBlock.Heading(1, trimmed.removePrefix("# ").trim()))
      }
      trimmed.startsWith("> ") -> {
        flushParagraph()
        result.add(MarkdownBlock.Quote(trimmed.removePrefix("> ").trim()))
      }
      trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
        flushParagraph()
        result.add(MarkdownBlock.BulletItem("•", trimmed.drop(2).trim()))
      }
      NUMBERED_LIST_REGEX.containsMatchIn(trimmed) -> {
        flushParagraph()
        val dot = trimmed.indexOf('.')
        val num = trimmed.substring(0, dot + 1)
        val body = trimmed.substring(dot + 1).trim()
        result.add(MarkdownBlock.BulletItem(num, body))
      }
      trimmed.isEmpty() -> flushParagraph()
      else -> paragraphBuffer.add(line)
    }
    i++
  }
  flushParagraph()
  return result
}

private fun splitTableRow(line: String): List<String> =
  line.trim().trim('|').split('|').map { it.trim() }

private fun formatInlineMarkdown(
  text: String,
  inlineCodeBg: Color,
  baseColor: Color,
): AnnotatedString = buildAnnotatedString {
  var i = 0
  while (i < text.length) {
    when {
      text.startsWith("`", i) -> {
        val end = text.indexOf('`', i + 1)
        if (end > i) {
          val start = length
          append(text.substring(i + 1, end))
          addStyle(
            SpanStyle(
              fontFamily = JetBrainsMono,
              fontSize = 13.sp,
              background = inlineCodeBg.copy(alpha = 0.85f),
              color = baseColor,
            ),
            start,
            length,
          )
          i = end + 1
        } else {
          append(text[i])
          i++
        }
      }
      text.startsWith("$", i) && !text.startsWith("$$", i) -> {
        val end = text.indexOf('$', i + 1)
        if (end > i + 1) {
          val start = length
          append(formatMathSymbols(text.substring(i + 1, end)))
          addStyle(
            SpanStyle(
              fontFamily = FontFamily.Serif,
              fontStyle = FontStyle.Italic,
              background = inlineCodeBg.copy(alpha = 0.45f),
            ),
            start,
            length,
          )
          i = end + 1
        } else {
          append(text[i])
          i++
        }
      }
      text.startsWith("**", i) -> {
        val end = text.indexOf("**", i + 2)
        if (end > i + 1) {
          val start = length
          append(text.substring(i + 2, end))
          addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, length)
          i = end + 2
        } else {
          append(text[i])
          i++
        }
      }
      text.startsWith("*", i) && !text.startsWith("**", i) -> {
        val end = text.indexOf('*', i + 1)
        if (end > i) {
          val start = length
          append(text.substring(i + 1, end))
          addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
          i = end + 1
        } else {
          append(text[i])
          i++
        }
      }
      else -> {
        append(text[i])
        i++
      }
    }
  }
}

/**
 * Extracts clean code from fenced Markdown blocks when present so Copy actions on
 * Coding Assistant outputs copy ready-to-paste code without backtick fences or prose.
 */
fun extractCodeBlocksForCopy(markdown: String): String {
  val blocks = parseMarkdownBlocks(markdown)
    .filterIsInstance<MarkdownBlock.CodeBlock>()
    .map { it.code.trim('\r', '\n') }
    .filter { it.isNotBlank() }
  return if (blocks.isNotEmpty()) blocks.joinToString("\n\n") else markdown.trim()
}
