package com.example.data.documents

import com.example.domain.model.DocumentChunk
import com.example.domain.model.DocumentRecord
import java.util.Locale
import kotlin.math.ln

data class RetrievedChunk(
  val documentName: String,
  val chunk: DocumentChunk,
  val score: Double,
  val bm25Score: Double = 0.0,
  val vectorSimilarity: Double = 0.0,
  val conceptOverlap: Int = 0,
)

data class DocumentRetrievalResult(
  val selectedChunks: List<RetrievedChunk>,
  val contextBlock: String,
  val citedSourcesSummary: String,
  val totalChunksConsidered: Int,
  val wasTruncatedForBudget: Boolean,
  val hasLowRelevanceMatch: Boolean = false,
  val retrievalMode: String = "hybrid-bm25-ngram-concept",
)

/**
 * Fully offline **Hybrid Local RAG Retrieval Engine**.
 *
 * Combines:
 * 1. **BM25 lexical scoring** (English + Hinglish stopwords, stemmed words, section titles, exact phrases)
 * 2. **Character 3/4-gram TF-IDF cosine similarity** (resilient to typos, OCR glitches, & transliteration)
 * 3. **Bilingual concept-cluster matching** (English + Hinglish semantic equivalents)
 * 4. **Reciprocal Rank Fusion (RRF)** to pick consensus top passages
 * 5. **Relevance-floor honesty guard** so irrelevant documents aren't treated as containing the answer
 * 6. **Even whole-document sampling** for summaries, outlines, and multi-document comparisons
 */
object DocumentRetriever {

  private val BROAD_OVERVIEW_KEYWORDS = setOf(
    "summarize", "summary", "overview", "outline", "notes", "revision", "quiz",
    "definitions", "compare", "differences", "translate", "main points", "key points",
    "takeaways", "all", "everything", "whole document", "entire document", "saar",
    "poora", "sab", "compare docs",
  )

  private const val MIN_VECTOR_MATCH = 0.18
  private const val MIN_LEXICAL_MATCH = 0.35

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
    val queryTokenSet = queryTokens.toSet()
    val queryConcepts = LocalVectorIndex.extractConcepts(query)

    // Build TF-IDF character n-gram sparse vectors for fuzzy/OCR-tolerant semantic overlap
    val chunkCombinedTexts = allItems.map { (_, chunk) -> "${chunk.sectionTitle} ${chunk.content}" }
    val (queryVector, chunkVectors) = LocalVectorIndex.buildTfIdfVectors(query, chunkCombinedTexts)

    // Precompute BM25 stats across all candidate chunks
    val tokenizedChunks = chunkCombinedTexts.map { tokenize(it) }
    val totalDocs = tokenizedChunks.size
    val avgDocLen = tokenizedChunks.sumOf { it.size }.toDouble() / totalDocs.coerceAtLeast(1)
    val docFreq = mutableMapOf<String, Int>()
    queryTokenSet.forEach { term ->
      docFreq[term] = tokenizedChunks.count { tokens -> tokens.contains(term) }
    }

    val rawScores = allItems.mapIndexed { idx, (docName, chunk) ->
      val tokens = tokenizedChunks[idx]
      val sectionLower = chunk.sectionTitle.lowercase(Locale.ROOT)
      val contentLower = chunk.content.lowercase(Locale.ROOT)

      var bm25 = 0.0
      if (queryTokenSet.isNotEmpty()) {
        val termCounts = tokens.groupingBy { it }.eachCount()
        val k1 = 1.4
        val b = 0.75
        val dl = tokens.size.toDouble().coerceAtLeast(1.0)
        queryTokenSet.forEach { term ->
          val tf = termCounts[term]?.toDouble() ?: 0.0
          if (tf > 0.0) {
            val df = (docFreq[term] ?: 0).toDouble()
            val idf = ln(((totalDocs - df + 0.5) / (df + 0.5)) + 1.0).coerceAtLeast(0.1)
            val normTf = (tf * (k1 + 1.0)) / (tf + k1 * (1.0 - b + b * (dl / avgDocLen.coerceAtLeast(1.0))))
            bm25 += idf * normTf
          }
          if (sectionLower.contains(term)) {
            bm25 += 0.95
          }
        }
        // Boost exact multi-word phrase match
        if (lowerQuery.length >= 6 && contentLower.contains(lowerQuery)) {
          bm25 += 3.5
        }
        // Boost exact numeric/date/code values mentioned in query
        Regex("""\b\d{2,}\b""").findAll(lowerQuery).forEach { num ->
          if (contentLower.contains(num.value)) bm25 += 1.2
        }
      }

      val vecSim = queryVector.cosineSimilarity(chunkVectors[idx])
      val chunkConcepts = LocalVectorIndex.extractConcepts(chunkCombinedTexts[idx])
      val conceptHits = if (queryConcepts.isNotEmpty()) queryConcepts.intersect(chunkConcepts).size else 0

      // Keep dataset summary / opening sections favored on broad requests
      val broadBoost = if (isBroadQuery) {
        (if (chunk.sectionTitle.contains("Summary", ignoreCase = true) || chunk.pageNumber == 1) 2.0 else 0.0) +
          (0.1 / (1.0 + chunk.chunkIndex * 0.15))
      } else {
        0.0
      }

      Triple(bm25 + broadBoost, vecSim, conceptHits)
    }

    // Rank each signal independently for Reciprocal Rank Fusion
    val bm25Rank = rawScores.indices.sortedByDescending { rawScores[it].first }
      .withIndex().associate { (rank, idx) -> idx to rank }
    val vecRank = rawScores.indices.sortedByDescending { rawScores[it].second }
      .withIndex().associate { (rank, idx) -> idx to rank }
    val conceptRank = rawScores.indices.sortedByDescending { rawScores[it].third }
      .withIndex().associate { (rank, idx) -> idx to rank }

    val scored = allItems.mapIndexed { idx, (docName, chunk) ->
      val (bm25, vecSim, conceptHits) = rawScores[idx]
      val hasAnyMatch = bm25 >= MIN_LEXICAL_MATCH || vecSim >= MIN_VECTOR_MATCH || conceptHits > 0
      val rrf = if (hasAnyMatch) {
        val ranks = buildList {
          if (bm25 > 0.0) add(bm25Rank[idx] ?: allItems.size)
          if (vecSim > 0.0) add(vecRank[idx] ?: allItems.size)
          if (conceptHits > 0) add(conceptRank[idx] ?: allItems.size)
        }
        LocalVectorIndex.reciprocalRankFusion(ranks)
      } else {
        0.0
      }
      // Weighted fused score preserves clear separation between strong hits and background noise
      val fusedScore = (bm25 * 0.45) + (vecSim * 6.0) + (conceptHits * 0.85) + (rrf * 25.0)
      RetrievedChunk(
        documentName = docName,
        chunk = chunk,
        score = fusedScore,
        bm25Score = bm25,
        vectorSimilarity = vecSim,
        conceptOverlap = conceptHits,
      )
    }

    val bestLexical = scored.maxOfOrNull { it.bm25Score } ?: 0.0
    val bestVec = scored.maxOfOrNull { it.vectorSimilarity } ?: 0.0
    val bestConcept = scored.maxOfOrNull { it.conceptOverlap } ?: 0
    val lowRelevance = !isBroadQuery &&
      queryTokenSet.isNotEmpty() &&
      bestLexical < MIN_LEXICAL_MATCH &&
      bestVec < MIN_VECTOR_MATCH &&
      bestConcept == 0

    // For broad requests (summarize/compare/notes), sample evenly across pages/docs.
    // When 2+ docs are attached for a focused query, seed 1 top relevant chunk per doc first so
    // a large PDF never starves another relevant PDF/DOCX/XLSX within the mobile context budget.
    val ordered = when {
      isBroadQuery && documents.size > 1 ->
        interleaveByDocument(scored, documents.map { it.fileName })
      isBroadQuery ->
        sampleEvenlyAcrossPages(scored)
      lowRelevance ->
        interleaveByDocument(
          scored.sortedWith(compareBy<RetrievedChunk> { it.chunk.pageNumber }.thenBy { it.chunk.chunkIndex }),
          documents.map { it.fileName },
        )
      documents.size > 1 -> {
        val rankedAll = scored.sortedWith(
          compareByDescending<RetrievedChunk> { it.score }
            .thenBy { it.chunk.pageNumber }
            .thenBy { it.chunk.chunkIndex }
        )
        val seededPerDoc = documents.mapNotNull { doc ->
          rankedAll.firstOrNull {
            it.documentName == doc.fileName &&
              (it.bm25Score >= MIN_LEXICAL_MATCH || it.vectorSimilarity >= MIN_VECTOR_MATCH || it.conceptOverlap > 0)
          }
        }
        val seededIds = seededPerDoc.map { it.chunk.id }.toSet()
        seededPerDoc + rankedAll.filterNot { it.chunk.id in seededIds }
      }
      else ->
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

    val scannedWarnings = documents.filter { it.isScanned && !it.usedOcr }.map { it.fileName }
    val skippedNote = documents.filter { it.errorMessage.isNotBlank() && it.chunkCount > 0 }
      .joinToString("; ") { "${it.fileName}: ${it.errorMessage}" }

    val contextBlock = buildString {
      append("GROUNDED DOCUMENT EXCERPTS (Local offline hybrid retrieval — answer strictly from these excerpts when answering about uploaded documents):\n")
      if (documents.size > 1) {
        append("Attached documents: ${documents.joinToString { it.fileName }}\n")
      }
      if (lowRelevance) {
        append("RETRIEVAL NOTE: No passage strongly matched the exact query terms. Do NOT guess or fabricate document facts — if the answer is absent, state clearly that it was not found in the document.\n")
      }
      if (scannedWarnings.isNotEmpty()) {
        append("WARNING: Scanned/low-text PDF detected (${scannedWarnings.joinToString()}). Some pages may require Offline OCR.\n")
      }
      if (skippedNote.isNotBlank()) {
        append("NOTICE: $skippedNote\n")
      }
      presentationOrder.forEach { item ->
        val secLabel = item.chunk.sectionTitle.takeIf { it.isNotBlank() }?.let { " | $it" }.orEmpty()
        append("\n[Source: ${item.documentName} | Page ${item.chunk.pageNumber}$secLabel]\n")
        append(item.chunk.content.trim()).append("\n")
      }
      append(
        "\nCITATION & GROUNDING RULES:\n" +
          "- Cite exact source page/slide/sheet numbers (e.g. [Page 2] or [file.pdf, Page 2]) for claims derived from the excerpts.\n" +
          "- Clearly distinguish facts from the document vs. general knowledge.\n" +
          "- If the requested information is NOT present in the excerpts above, clearly state: \"This information was not found in the uploaded document.\"\n" +
          "- Do not invent facts or pretend to have read skipped or unreadable pages.\n"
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
      hasLowRelevanceMatch = lowRelevance,
    )
  }

  /** Ensures broad single-document requests see beginning, middle, and ending pages instead of just page 1. */
  private fun sampleEvenlyAcrossPages(scored: List<RetrievedChunk>): List<RetrievedChunk> {
    if (scored.size <= 10) {
      return scored.sortedWith(compareBy<RetrievedChunk> { it.chunk.pageNumber }.thenBy { it.chunk.chunkIndex })
    }
    val sortedByPage = scored.sortedWith(compareBy<RetrievedChunk> { it.chunk.pageNumber }.thenBy { it.chunk.chunkIndex })
    val first = sortedByPage.first()
    val last = sortedByPage.last()
    val middle = sortedByPage.drop(1).dropLast(1)
    val sampled = mutableListOf(first)
    val step = (middle.size.toDouble() / 8.0).coerceAtLeast(1.0)
    var pos = 0.0
    while (pos < middle.size && sampled.size < 9) {
      sampled.add(middle[pos.toInt()])
      pos += step
    }
    sampled.add(last)
    val remainder = sortedByPage.filterNot { it in sampled }
    return sampled + remainder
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

  fun tokenize(text: String): List<String> = LocalVectorIndex.tokenize(text)
}
