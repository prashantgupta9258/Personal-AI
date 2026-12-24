package com.example.data.documents

import com.example.domain.model.DocumentChunk

/**
 * Splits parsed document sections into meaningful overlapping chunks while preserving
 * exact 1-based page numbers, section headings, and intact Markdown tables for traceable RAG citations.
 */
object DocumentChunker {
  const val DEFAULT_CHUNK_CHARS = 880
  const val DEFAULT_OVERLAP_CHARS = 120
  const val MAX_CHUNKS_PER_DOCUMENT = 600

  fun chunkSections(
    documentId: String,
    sections: List<ParsedSection>,
    targetChars: Int = DEFAULT_CHUNK_CHARS,
    overlapChars: Int = DEFAULT_OVERLAP_CHARS,
  ): List<DocumentChunk> {
    val result = mutableListOf<DocumentChunk>()
    var chunkIndex = 0

    for (section in sections) {
      val clean = section.content.trim()
      if (clean.isEmpty()) continue

      val pageNum = section.pageNumber.coerceAtLeast(1)
      val title = section.sectionTitle.trim()

      if (clean.length <= targetChars) {
        result.add(
          DocumentChunk(
            documentId = documentId,
            chunkIndex = chunkIndex++,
            pageNumber = pageNum,
            sectionTitle = title,
            content = clean,
            tokenEstimate = estimateTokens(clean),
          )
        )
        if (result.size >= MAX_CHUNKS_PER_DOCUMENT) break
        continue
      }

      // Split into logical blocks (keeping Markdown tables intact whenever possible)
      val blocks = splitPreservingTables(clean)
      val current = StringBuilder()
      var isContinuation = false

      fun flushChunk() {
        val text = current.toString().trim()
        if (text.isNotEmpty()) {
          val labeledText = if (
            isContinuation &&
            title.isNotBlank() &&
            !title.startsWith("Page ") &&
            !text.startsWith("[Section:")
          ) {
            "[Section: $title]\n$text"
          } else {
            text
          }
          result.add(
            DocumentChunk(
              documentId = documentId,
              chunkIndex = chunkIndex++,
              pageNumber = pageNum,
              sectionTitle = title,
              content = labeledText,
              tokenEstimate = estimateTokens(labeledText),
            )
          )
          isContinuation = true
        }
        val overlap = if (overlapChars > 0 && text.length > overlapChars && !text.trimEnd().endsWith("|")) {
          text.takeLast(overlapChars).substringAfter(' ', text.takeLast(overlapChars)).trim()
        } else {
          ""
        }
        current.clear()
        if (overlap.isNotEmpty()) {
          current.append(overlap).append("\n")
        }
      }

      for (block in blocks) {
        if (result.size >= MAX_CHUNKS_PER_DOCUMENT) break

        if (block.length > targetChars) {
          if (current.isNotEmpty()) flushChunk()
          val isTableBlock = block.lines().count { it.trim().startsWith("|") } >= 2
          val pieces = if (isTableBlock) {
            splitLargeTableKeepingHeader(block, targetChars)
          } else {
            splitLongParagraph(block, targetChars, overlapChars)
          }
          for (piece in pieces) {
            if (result.size >= MAX_CHUNKS_PER_DOCUMENT) break
            val labeled = if (
              isContinuation &&
              title.isNotBlank() &&
              !title.startsWith("Page ") &&
              !piece.startsWith("[Section:")
            ) {
              "[Section: $title]\n$piece"
            } else {
              piece
            }
            result.add(
              DocumentChunk(
                documentId = documentId,
                chunkIndex = chunkIndex++,
                pageNumber = pageNum,
                sectionTitle = title,
                content = labeled,
                tokenEstimate = estimateTokens(labeled),
              )
            )
            isContinuation = true
          }
          continue
        }

        if (current.isNotEmpty() && current.length + block.length + 2 > targetChars) {
          flushChunk()
        }
        if (current.isNotEmpty() && !current.endsWith("\n")) {
          current.append("\n\n")
        }
        current.append(block)
      }

      if (result.size < MAX_CHUNKS_PER_DOCUMENT && current.isNotEmpty()) {
        val remainder = current.toString().trim()
        val lastContent = result.lastOrNull()?.content.orEmpty()
        if (remainder.isNotEmpty() && remainder != lastContent) {
          val labeled = if (
            isContinuation &&
            title.isNotBlank() &&
            !title.startsWith("Page ") &&
            !remainder.startsWith("[Section:")
          ) {
            "[Section: $title]\n$remainder"
          } else {
            remainder
          }
          result.add(
            DocumentChunk(
              documentId = documentId,
              chunkIndex = chunkIndex++,
              pageNumber = pageNum,
              sectionTitle = title,
              content = labeled,
              tokenEstimate = estimateTokens(labeled),
            )
          )
        }
      }
      if (result.size >= MAX_CHUNKS_PER_DOCUMENT) break
    }

    return result
  }

  /** Groups consecutive Markdown table lines so rows never separate from headers needlessly. */
  private fun splitPreservingTables(text: String): List<String> {
    val rawParagraphs = text.split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }
    val out = mutableListOf<String>()
    for (p in rawParagraphs) {
      val lines = p.lines()
      val buf = mutableListOf<String>()
      var inTable = false
      for (line in lines) {
        val isTableLine = line.trim().startsWith("|") && line.count { it == '|' } >= 2
        if (isTableLine != inTable && buf.isNotEmpty()) {
          out.add(buf.joinToString("\n").trim())
          buf.clear()
        }
        inTable = isTableLine
        buf.add(line)
      }
      if (buf.isNotEmpty()) {
        out.add(buf.joinToString("\n").trim())
      }
    }
    return out.filter { it.isNotEmpty() }
  }

  /** Splits oversized Markdown tables across chunks while repeating the header + separator row. */
  private fun splitLargeTableKeepingHeader(table: String, targetChars: Int): List<String> {
    val lines = table.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
    if (lines.size <= 3) return listOf(table)
    val hasSeparator = lines.getOrNull(1)?.contains("---") == true
    val headerLines = if (hasSeparator) lines.take(2) else lines.take(1)
    val headerPrefix = headerLines.joinToString("\n")
    val bodyLines = lines.drop(headerLines.size)

    val chunks = mutableListOf<String>()
    val cur = StringBuilder(headerPrefix)
    for (row in bodyLines) {
      if (cur.length + row.length + 1 > targetChars && cur.length > headerPrefix.length) {
        chunks.add(cur.toString().trim())
        cur.clear()
        cur.append(headerPrefix)
      }
      cur.append('\n').append(row)
    }
    if (cur.length > headerPrefix.length) {
      chunks.add(cur.toString().trim())
    }
    return chunks.ifEmpty { listOf(table) }
  }

  private fun splitLongParagraph(
    paragraph: String,
    targetChars: Int,
    overlapChars: Int,
  ): List<String> {
    val pieces = mutableListOf<String>()
    var start = 0
    while (start < paragraph.length) {
      val tentativeEnd = (start + targetChars).coerceAtMost(paragraph.length)
      val end = if (tentativeEnd < paragraph.length) {
        val sentenceBreak = paragraph.lastIndexOf('.', tentativeEnd).takeIf { it > start + targetChars / 2 }
        val spaceBreak = paragraph.lastIndexOf(' ', tentativeEnd).takeIf { it > start + targetChars / 2 }
        sentenceBreak?.plus(1) ?: spaceBreak ?: tentativeEnd
      } else {
        tentativeEnd
      }
      val slice = paragraph.substring(start, end).trim()
      if (slice.isNotEmpty()) pieces.add(slice)
      if (end >= paragraph.length) break
      start = (end - overlapChars).coerceAtLeast(start + 1)
    }
    return pieces
  }

  /** Approximate token count (~4 characters per token for English Latin text). */
  fun estimateTokens(text: String): Int = (text.length / 4).coerceAtLeast(1)
}
