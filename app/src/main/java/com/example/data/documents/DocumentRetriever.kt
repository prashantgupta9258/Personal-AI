package com.example.data.documents

import com.example.domain.model.DocumentChunk
import com.example.domain.model.DocumentRecord
import java.util.Locale
import kotlin.math.ln

data class RetrievedChunk(
  val documentName: String,
  val chunk: DocumentChunk,
  val score: Double,
)

data class DocumentRetrievalResult(
  val selectedChunks: List<RetrievedChunk>,
  val contextBlock: String,
  val citedSourcesSummary: String,
  val totalChunksConsidered: Int,
  val wasTruncatedForBudget: Boolean,
)

/**
 * Fully offline local retrieval engine (BM25-weighted lexical + phrase + section-title scoring).
 *
 * Used because the currently bundled LiteRT-LM models (`SmolLM2`, `Qwen`, `Gemma 4`) are
 * generative language/vision models rather than dedicated dense embedding models. Designed so
 * a local embedding retriever can be swapped in behind this contract later.
 */
object DocumentRetriever {

  private val STOPWORDS = setOf(
    "the", "and", "for", "that", "this", "with", "from", "your", "what", "when",
    "where", "which", "who", "whom", "whose", "why", "how", "are", "was", "were",
    "been", "have", "has", "had", "does", "did", "can", "could", "would", "should",
    "will", "shall", "may", "might", "must", "into", "onto", "upon", "about", "above",
    "below", "between", "under", "over", "after", "before", "during", "through",
    "please", "tell", "give", "show", "find", "explain", "document", "file", "pdf",
    "docx", "txt", "csv", "attached", "uploaded", "also", "more", "some", "than",
  )

  private val BROAD_OVERVIEW_KEYWORDS = setOf(
    "summarize", "summary", "overview", "outline", "notes", "revision", "quiz",
    "definitions", "compare", "differences", "translate", "main points", "key points",
    "takeaways", "all", "everything",
  )

  /**
   * Ranks chunks across one or more documents and assembles a token-budgeted grounding context
   * block containing traceable `[File | Page X | Section]` citations.
   */
  fun retrieve(
    query: String,
    documents: List<DocumentRecord>,
    chunksByDocumentId: Map<String, List<DocumentChunk>>,
    maxContextTokens: Int,
  ): DocumentRetrievalResult {
    if (documents.isEmpty() || maxContextTokens <= 64) {
      return DocumentRetrievalResult(emptyList(), "", "", 0, false)
    }

    val allItems = documents.flatMap { doc ->
      chunksByDocumentId[doc.id].orEmpty().map { chunk -> doc.fileName to chunk }
    }
    if (allItems.isEmpty()) {
      return DocumentRetrievalResult(emptyList(), "", "", 0, false)
    }

    val lowerQuery = query.trim().lowercase(Locale.ROOT)
    val isBroadQuery = BROAD_OVERVIEW_KEYWORDS.any { lowerQuery.contains(it) }
    val queryTokens = tokenize(query)

    // Precompute BM25 stats across all candidate chunks
    val tokenizedChunks = allItems.map { (_, chunk) ->
      tokenize("${chunk.sectionTitle} ${chunk.content}")
    }
    val totalDocs = tokenizedChunks.size
    val avgDocLen = tokenizedChunks.sumOf { it.size }.toDouble() / totalDocs.coerceAtLeast(1)
    val docFreq = mutableMapOf<String, Int>()
    queryTokens.toSet().forEach { term ->
      docFreq[term] = tokenizedChunks.count { tokens -> tokens.contains(term) }
    }

    val scored = allItems.mapIndexed { idx, (docName, chunk) ->
      val tokens = tokenizedChunks[idx]
      val sectionLower = chunk.sectionTitle.lowercase(Locale.ROOT)
      val contentLower = chunk.content.lowercase(Locale.ROOT)

      var score = 0.0
      if (queryTokens.isNotEmpty()) {
        val termCounts = tokens.groupingBy { it }.eachCount()
        val k1 = 1.4
        val b = 0.75
        val dl = tokens.size.toDouble().coerceAtLeast(1.0)
        queryTokens.toSet().forEach { term ->
          val tf = termCounts[term]?.toDouble() ?: 0.0
          if (tf > 0.0) {
            val df = (docFreq[term] ?: 0).toDouble()
            val idf = ln(((totalDocs - df + 0.5) / (df + 0.5)) + 1.0).coerceAtLeast(0.1)
            val normTf = (tf * (k1 + 1.0)) / (tf + k1 * (1.0 - b + b * (dl / avgDocLen.coerceAtLeast(1.0))))
            score += idf * normTf
          }
          if (sectionLower.contains(term)) {
            score += 0.9
          }
        }
        // Boost exact multi-word phrase match
        if (lowerQuery.length >= 6 && contentLower.contains(lowerQuery)) {
          score += 3.5
        }
      }

      // Always keep CSV dataset summary / opening sections slightly favored on broad requests
      if (isBroadQuery) {
        if (chunk.sectionTitle.contains("Summary", ignoreCase = true) || chunk.pageNumber == 1) {
          score += 2.0
        }
        // Spread coverage across pages instead of only taking chunk 0
        score += 0.1 / (1.0 + chunk.chunkIndex * 0.15)
      }

      RetrievedChunk(documentName = docName, chunk = chunk, score = score)
    }

    // For broad requests (summarize/compare/notes) or zero-match queries, sample evenly across docs
    val ordered = if (isBroadQuery && documents.size > 1) {
      interleaveByDocument(scored, documents.map { it.fileName })
    } else if (scored.all { it.score <= 0.0 }) {
      interleaveByDocument(
        scored.sortedWith(compareBy<RetrievedChunk> { it.chunk.pageNumber }.thenBy { it.chunk.chunkIndex }),
        documents.map { it.fileName },
      )
    } else {
      scored.sortedWith(
        compareByDescending<RetrievedChunk> { it.score }
          .thenBy { it.chunk.pageNumber }
          .thenBy { it.chunk.chunkIndex }
      )
    }

    val selected = mutableListOf<RetrievedChunk>()
    var usedTokens = 0
    var truncated = false
    val maxChunks = if (maxContextTokens >= 1500) 10 else 6

    for (candidate in ordered) {
      if (selected.size >= maxChunks) {
        truncated = true
        break
      }
      val chunkTokens = candidate.chunk.tokenEstimate.coerceAtLeast(DocumentChunker.estimateTokens(candidate.chunk.content)) + 24
      if (usedTokens + chunkTokens > maxContextTokens && selected.isNotEmpty()) {
        truncated = true
        continue
      }
      selected.add(candidate)
      usedTokens += chunkTokens
    }

    // Present selected excerpts in logical document & page order for coherent LLM reasoning
    val presentationOrder = selected.sortedWith(
      compareBy<RetrievedChunk> { it.documentName }
        .thenBy { it.chunk.pageNumber }
        .thenBy { it.chunk.chunkIndex }
    )

    val contextBlock = buildString {
      append("GROUNDED DOCUMENT EXCERPTS (Local offline retrieval — answer strictly from these excerpts when answering about the uploaded documents):\n")
      if (documents.size > 1) {
        append("Attached documents: ${documents.joinToString { it.fileName }}\n")
      }
      presentationOrder.forEach { item ->
        val secLabel = item.chunk.sectionTitle.takeIf { it.isNotBlank() }?.let { " | $it" }.orEmpty()
        append("\n[Source: ${item.documentName} | Page ${item.chunk.pageNumber}$secLabel]\n")
        append(item.chunk.content.trim()).append("\n")
      }
      append(
        "\nCITATION & GROUNDING RULES:\n" +
          "- Cite exact source page numbers (e.g. [Page 2] or [file.pdf, Page 2]) for claims derived from the excerpts.\n" +
          "- If the requested information is NOT present in the excerpts above, clearly state: \"This information was not found in the uploaded document.\"\n" +
          "- Do not invent facts or pretend to have read skipped pages.\n"
      )
    }.trim()

    val sourceSummary = presentationOrder
      .groupBy { it.documentName }
      .entries
      .joinToString(" · ") { (name, list) ->
        val pages = list.map { it.chunk.pageNumber }.distinct().sorted()
        val pageLabel = when {
          pages.size <= 3 -> pages.joinToString(",") { "p.$it" }
          else -> "p.${pages.first()}–${pages.last()}"
        }
        "$name ($pageLabel)"
      }

    return DocumentRetrievalResult(
      selectedChunks = presentationOrder,
      contextBlock = contextBlock,
      citedSourcesSummary = sourceSummary,
      totalChunksConsidered = allItems.size,
      wasTruncatedForBudget = truncated,
    )
  }

  private fun interleaveByDocument(
    scored: List<RetrievedChunk>,
    docOrder: List<String>,
  ): List<RetrievedChunk> {
    val buckets = docOrder.associateWith { name ->
      scored.filter { it.documentName == name }
        .sortedByDescending { it.score }
        .toMutableList()
    }
    val out = mutableListOf<RetrievedChunk>()
    var added = true
    while (added) {
      added = false
      for (name in docOrder) {
        val list = buckets[name] ?: continue
        if (list.isNotEmpty()) {
          out.add(list.removeAt(0))
          added = true
        }
      }
    }
    return out
  }

  fun tokenize(text: String): List<String> {
    return text.lowercase(Locale.ROOT)
      .split(Regex("[^a-z0-9]+"))
      .filter { it.length >= 2 && it !in STOPWORDS }
      .map { simpleStem(it) }
  }

  private fun simpleStem(word: String): String = when {
    word.length > 5 && word.endsWith("ing") -> word.dropLast(3)
    word.length > 4 && word.endsWith("ies") -> word.dropLast(3) + "y"
    word.length > 4 && word.endsWith("ed") -> word.dropLast(2)
    word.length > 4 && word.endsWith("es") -> word.dropLast(2)
    word.length > 3 && word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
    else -> word
  }
}
