package com.example.data.storage

import com.example.data.documents.LocalVectorIndex
import com.example.domain.model.MemoryCategory
import com.example.domain.model.MemoryEntry

/**
 * Offline hybrid retriever for long-term user memory entries.
 * Combines lexical tokens, character n-gram TF-IDF similarity, and bilingual concept overlap
 * while always preserving active [MemoryCategory.PREFERENCE] rules within the compact token budget.
 */
object MemoryRetriever {

  fun selectRelevant(
    entries: List<MemoryEntry>,
    query: String,
    activeTopicHint: String = "",
    maxEntries: Int = 5,
  ): List<MemoryEntry> {
    if (entries.isEmpty()) return emptyList()
    val enabled = entries.filter { it.isEnabled }
    if (enabled.isEmpty()) return emptyList()

    val preferences = enabled.filter { it.category == MemoryCategory.PREFERENCE }
    val others = enabled.filterNot { it.category == MemoryCategory.PREFERENCE }

    val combinedQuery = listOf(query, activeTopicHint)
      .filter { it.isNotBlank() }
      .joinToString(" ")
      .trim()

    if (others.isEmpty() || combinedQuery.isBlank()) {
      return (preferences + others).take(maxEntries)
    }

    val queryTokens = LocalVectorIndex.tokenize(combinedQuery).toSet()
    val queryConcepts = LocalVectorIndex.extractConcepts(combinedQuery)
    val otherTexts = others.map { "${it.title} ${it.content}" }
    val (qVec, itemVecs) = LocalVectorIndex.buildTfIdfVectors(combinedQuery, otherTexts)

    val rankedOthers = others.mapIndexed { idx, entry ->
      val text = otherTexts[idx]
      val entryTokens = LocalVectorIndex.tokenize(text).toSet()
      val lexicalHits = queryTokens.count { qt ->
        entryTokens.any { et -> et == qt || (qt.length >= 4 && et.startsWith(qt.take(4))) }
      }
      val vecSim = qVec.cosineSimilarity(itemVecs[idx])
      val entryConcepts = LocalVectorIndex.extractConcepts(text)
      val conceptHits = queryConcepts.intersect(entryConcepts).size
      val score = (lexicalHits * 2.5) + (vecSim * 8.0) + (conceptHits * 2.0)
      entry to score
    }
      .filter { it.second >= 1.2 }
      .sortedWith(compareByDescending<Pair<MemoryEntry, Double>> { it.second }.thenByDescending { it.first.updatedAt })
      .map { it.first }

    val result = mutableListOf<MemoryEntry>()
    for (pref in preferences) {
      if (result.size >= maxEntries) break
      result.add(pref)
    }
    for (item in rankedOthers) {
      if (result.size >= maxEntries) break
      if (result.none { it.id == item.id }) {
        result.add(item)
      }
    }
    return result
  }

  fun formatMemoryBlock(
    entries: List<MemoryEntry>,
    query: String,
    activeTopicHint: String = "",
    maxEntries: Int = 5,
    maxTotalChars: Int = 480,
  ): String {
    val relevant = selectRelevant(entries, query, activeTopicHint, maxEntries)
    if (relevant.isEmpty()) return ""
    val sb = StringBuilder("User rules/memory:\n")
    for (entry in relevant) {
      val cleanContent = entry.content.replace(Regex("\\s+"), " ").trim().take(140)
      val line = "- ${entry.title}: $cleanContent\n"
      if (sb.length + line.length > maxTotalChars) break
      sb.append(line)
    }
    return sb.toString().trim()
  }
}
