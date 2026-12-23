package com.example.data.documents

import com.example.domain.model.DocumentChunk

/**
 * Splits parsed document sections into meaningful overlapping chunks while preserving
 * exact 1-based page numbers and section headings for traceable RAG citations.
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

      if (clean.length <= targetChars) {
        result.add(
          DocumentChunk(
            documentId = documentId,
            chunkIndex = chunkIndex++,
            pageNumber = section.pageNumber.coerceAtLeast(1),
            sectionTitle = section.sectionTitle,
            content = clean,
            tokenEstimate = estimateTokens(clean),
          )
        )
        if (result.size >= MAX_CHUNKS_PER_DOCUMENT) break
        continue
      }

      // Split into paragraphs first so logical blocks stay intact whenever possible
      val paragraphs = clean.split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }
      val current = StringBuilder()

      fun flushChunk() {
        val text = current.toString().trim()
        if (text.isNotEmpty()) {
          result.add(
            DocumentChunk(
              documentId = documentId,
              chunkIndex = chunkIndex++,
              pageNumber = section.pageNumber.coerceAtLeast(1),
              sectionTitle = section.sectionTitle,
              content = text,
              tokenEstimate = estimateTokens(text),
            )
          )
        }
        val overlap = if (overlapChars > 0 && text.length > overlapChars) {
          text.takeLast(overlapChars).substringAfter(' ', text.takeLast(overlapChars)).trim()
        } else {
          ""
        }
        current.clear()
        if (overlap.isNotEmpty()) {
          current.append(overlap).append("\n")
        }
      }

      for (paragraph in paragraphs) {
        if (result.size >= MAX_CHUNKS_PER_DOCUMENT) break

        if (paragraph.length > targetChars) {
          // Break extra-long paragraph on sentence boundaries (falling back to hard slices)
          if (current.isNotEmpty()) flushChunk()
          val sentences = splitLongParagraph(paragraph, targetChars, overlapChars)
          for (piece in sentences) {
            if (result.size >= MAX_CHUNKS_PER_DOCUMENT) break
            result.add(
              DocumentChunk(
                documentId = documentId,
                chunkIndex = chunkIndex++,
                pageNumber = section.pageNumber.coerceAtLeast(1),
                sectionTitle = section.sectionTitle,
                content = piece,
                tokenEstimate = estimateTokens(piece),
              )
            )
          }
          continue
        }

        if (current.isNotEmpty() && current.length + paragraph.length + 2 > targetChars) {
          flushChunk()
        }
        if (current.isNotEmpty() && !current.endsWith("\n")) {
          current.append("\n\n")
        }
        current.append(paragraph)
      }

      if (result.size < MAX_CHUNKS_PER_DOCUMENT && current.isNotEmpty()) {
        val remainder = current.toString().trim()
        val lastContent = result.lastOrNull()?.content.orEmpty()
        if (remainder.isNotEmpty() && remainder != lastContent) {
          result.add(
            DocumentChunk(
              documentId = documentId,
              chunkIndex = chunkIndex++,
              pageNumber = section.pageNumber.coerceAtLeast(1),
              sectionTitle = section.sectionTitle,
              content = remainder,
              tokenEstimate = estimateTokens(remainder),
            )
          )
        }
      }
      if (result.size >= MAX_CHUNKS_PER_DOCUMENT) break
    }

    return result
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
