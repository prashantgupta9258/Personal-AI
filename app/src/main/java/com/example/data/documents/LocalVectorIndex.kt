package com.example.data.documents

import java.util.Locale
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Lightweight, zero-dependency, 100% offline hybrid text vectorization & concept expansion engine.
 *
 * Combines three complementary signals (honestly NOT a neural transformer embedding model):
 * 1. **Normalized word tokens** (English + Hinglish/Hindi stopwords + stemming)
 * 2. **Character 3-gram & 4-gram TF-IDF sparse vectors** with L2-normalized cosine similarity
 *    (resilient to spelling errors, OCR glitches, plural/tense variants, and Hinglish transliteration)
 * 3. **Concept-cluster semantic tags** (maps synonyms & bilingual Hinglish/English concepts to
 *    shared cluster IDs so queries match meaning even when exact wording differs)
 *
 * Scores are combined using **Reciprocal Rank Fusion (RRF)** so no single brittle keyword metric
 * dominates retrieval.
 */
object LocalVectorIndex {

  /** English + Hinglish stopwords ignored during lexical & concept scoring. */
  val STOPWORDS: Set<String> = setOf(
    "in", "on", "at", "to", "of", "is", "it", "as", "be", "by", "or", "an", "if",
    "no", "so", "up", "do", "go", "my", "we", "he", "me", "us", "am",
    "the", "and", "for", "that", "this", "with", "from", "your", "what", "when",
    "where", "which", "who", "whom", "whose", "why", "how", "are", "was", "were",
    "been", "have", "has", "had", "does", "did", "can", "could", "would", "should",
    "will", "shall", "may", "might", "must", "into", "onto", "upon", "about", "above",
    "below", "between", "under", "over", "after", "before", "during", "through",
    "please", "tell", "give", "show", "find", "explain", "document", "file", "pdf",
    "docx", "xlsx", "pptx", "txt", "csv", "attached", "uploaded", "also", "more",
    "some", "than", "then", "there", "their", "them", "they", "here", "just",
    "only", "very", "like", "make", "know", "need", "want", "page", "pages",
    // Hinglish common filler words
    "kya", "hai", "hain", "tha", "thi", "the", "kaise", "kaisa", "kaisi", "kab",
    "kahan", "kaun", "kyu", "kyun", "mera", "meri", "mere", "aap", "aapka", "aapki",
    "mujhe", "hum", "iska", "iski", "iske", "uska", "uski", "uske", "mein", "bhi",
    "aur", "par", "nahi", "nhi", "btao", "batao", "karo", "krna", "hota", "hoti",
    "wala", "wali", "wale", "se", "ko", "ka", "ki", "ke", "ye", "yh", "wo", "toh",
  )

  /**
   * Compact bilingual (English + Hinglish) concept clusters for semantic matching without
   * downloading a separate embedding model. Each entry maps a canonical concept ID to related terms.
   */
  private val CONCEPT_CLUSTERS: List<Pair<String, Set<String>>> = listOf(
    "c_cost" to setOf("cost", "price", "fee", "fees", "amount", "charge", "expense", "budget", "payment", "pay", "total", "kharch", "rupee", "inr", "usd", "rs"),
    "c_salary" to setOf("salary", "compensation", "wage", "wages", "stipend", "payroll", "ctc", "income", "earning", "earnings", "tankhwah", "vetan"),
    "c_summary" to setOf("summary", "summarize", "overview", "abstract", "conclusion", "gist", "takeaway", "takeaways", "highlight", "highlights", "saar"),
    "c_date" to setOf("date", "deadline", "due", "schedule", "timeline", "when", "expiry", "expire", "valid", "validity", "tarikh", "samay"),
    "c_define" to setOf("definition", "define", "meaning", "means", "concept", "overview", "introduction", "matlab", "paribhasha"),
    "c_formula" to setOf("formula", "equation", "expression", "derive", "derivation", "calculate", "calculation", "compute", "sutra"),
    "c_error" to setOf("error", "bug", "issue", "problem", "fault", "failure", "exception", "mistake", "defect", "warning", "galti"),
    "c_pro" to setOf("advantage", "advantages", "benefit", "benefits", "pro", "pros", "strength", "strengths", "merit", "fayda", "fayde"),
    "c_con" to setOf("disadvantage", "disadvantages", "limitation", "limitations", "risk", "risks", "drawback", "weakness", "con", "cons", "nuksan"),
    "c_compare" to setOf("compare", "comparison", "difference", "differences", "versus", "contrast", "similar", "similarity", "antar"),
    "c_step" to setOf("step", "steps", "procedure", "process", "method", "workflow", "guide", "instruction", "instructions", "algorithm", "tarika"),
    "c_rule" to setOf("rule", "rules", "policy", "terms", "condition", "conditions", "requirement", "requirements", "eligibility", "niyam", "shart"),
    "c_contact" to setOf("contact", "email", "phone", "number", "address", "website", "support", "helpdesk", "author", "owner"),
    "c_result" to setOf("result", "results", "outcome", "score", "grade", "marks", "percentage", "output", "finding", "findings", "parinam"),
    "c_revenue" to setOf("revenue", "sales", "profit", "loss", "margin", "turnover", "growth", "quarter", "annual", "monthly", "munafa"),
    "c_security" to setOf("security", "privacy", "password", "encrypt", "encryption", "permission", "permissions", "data", "safe", "safety", "suraksha"),
    "c_table" to setOf("table", "row", "rows", "column", "columns", "sheet", "data", "dataset", "record", "records", "list", "chart"),
    "c_education" to setOf("exam", "syllabus", "course", "college", "school", "university", "semester", "chapter", "topic", "study", "homework", "pariksha", "padhai"),
    "c_health" to setOf("health", "medical", "symptom", "symptoms", "medicine", "doctor", "report", "blood", "test", "diagnosis", "dose", "dawai", "sehat"),
    "c_location" to setOf("location", "city", "country", "state", "region", "office", "branch", "venue", "place", "headquarters", "jagah", "shahar"),
    "c_person" to setOf("name", "person", "candidate", "employee", "student", "client", "customer", "manager", "team", "director", "naam", "vyakti"),
    "c_tech" to setOf("software", "hardware", "model", "server", "database", "api", "network", "system", "code", "app", "android", "device", "memory"),
  )

  private val TERM_TO_CONCEPTS: Map<String, List<String>> by lazy {
    val map = mutableMapOf<String, MutableList<String>>()
    CONCEPT_CLUSTERS.forEach { (clusterId, words) ->
      words.forEach { w ->
        map.getOrPut(w) { mutableListOf() }.add(clusterId)
      }
    }
    map
  }

  /** Sparse vector mapping feature hash -> TF-IDF weight, L2-normalized. */
  data class SparseVector(val weights: Map<Int, Double>) {
    fun cosineSimilarity(other: SparseVector): Double {
      if (weights.isEmpty() || other.weights.isEmpty()) return 0.0
      val (small, large) = if (weights.size <= other.weights.size) {
        weights to other.weights
      } else {
        other.weights to weights
      }
      var dot = 0.0
      small.forEach { (k, v) ->
        val ov = large[k]
        if (ov != null) dot += v * ov
      }
      return dot.coerceIn(0.0, 1.0)
    }
  }

  fun tokenize(text: String): List<String> {
    if (text.isBlank()) return emptyList()
    return text.lowercase(Locale.ROOT)
      .split(Regex("[^a-z0-9\\u0900-\\u097F]+"))
      .filter { it.length >= 2 && it !in STOPWORDS }
      .map { simpleStem(it) }
  }

  /** Extracts raw unstemmed words for concept lookup. */
  fun rawTerms(text: String): Set<String> {
    if (text.isBlank()) return emptySet()
    return text.lowercase(Locale.ROOT)
      .split(Regex("[^a-z0-9\\u0900-\\u097F]+"))
      .filter { it.length >= 2 && it !in STOPWORDS }
      .toSet()
  }

  /** Expands query/chunk terms into canonical bilingual concept cluster IDs. */
  fun extractConcepts(text: String): Set<String> {
    val concepts = mutableSetOf<String>()
    rawTerms(text).forEach { term ->
      TERM_TO_CONCEPTS[term]?.let { concepts.addAll(it) }
      val stemmed = simpleStem(term)
      TERM_TO_CONCEPTS[stemmed]?.let { concepts.addAll(it) }
    }
    return concepts
  }

  /** Extracts hashed character 3-gram and 4-gram term frequencies (typo & OCR tolerant). */
  fun extractCharNgramCounts(text: String, maxGrams: Int = 360): Map<Int, Int> {
    val clean = text.lowercase(Locale.ROOT)
      .replace(Regex("[^a-z0-9\\u0900-\\u097F ]+"), " ")
      .replace(Regex("\\s+"), " ")
      .trim()
    if (clean.length < 3) return emptyMap()
    val counts = HashMap<Int, Int>()
    val words = clean.split(' ').filter { it.length >= 3 && it !in STOPWORDS }
    outer@ for (w in words) {
      val padded = " $w "
      for (n in 3..4) {
        if (padded.length < n) continue
        for (i in 0..padded.length - n) {
          val h = padded.substring(i, i + n).hashCode()
          if (h !in counts && counts.size >= maxGrams) break@outer
          counts[h] = (counts[h] ?: 0) + 1
        }
      }
    }
    return counts
  }

  /** Builds L2-normalized TF-IDF sparse vectors for a corpus of document chunks + query. */
  fun buildTfIdfVectors(
    query: String,
    chunkTexts: List<String>,
  ): Pair<SparseVector, List<SparseVector>> {
    val queryGrams = extractCharNgramCounts(query, maxGrams = 180)
    val chunkGrams = chunkTexts.map { extractCharNgramCounts(it, maxGrams = 360) }
    val totalDocs = (chunkGrams.size + 1).toDouble()

    val df = HashMap<Int, Int>()
    queryGrams.keys.forEach { k -> df[k] = (df[k] ?: 0) + 1 }
    chunkGrams.forEach { map ->
      map.keys.forEach { k -> df[k] = (df[k] ?: 0) + 1 }
    }

    fun normalize(counts: Map<Int, Int>): SparseVector {
      if (counts.isEmpty()) return SparseVector(emptyMap())
      val weighted = HashMap<Int, Double>(counts.size)
      var normSq = 0.0
      counts.forEach { (k, c) ->
        val tf = 1.0 + ln(c.toDouble())
        val idf = ln((totalDocs + 1.0) / ((df[k] ?: 0).toDouble() + 1.0)) + 1.0
        val w = tf * idf
        weighted[k] = w
        normSq += w * w
      }
      val invNorm = if (normSq > 0.0) 1.0 / sqrt(normSq) else 1.0
      return SparseVector(weighted.mapValues { (_, v) -> v * invNorm })
    }

    return normalize(queryGrams) to chunkGrams.map { normalize(it) }
  }

  /**
   * Computes Reciprocal Rank Fusion score across multiple ranked lists (0-indexed ranks).
   * Higher score = stronger consensus relevance across lexical, subword vector, and concept signals.
   */
  fun reciprocalRankFusion(
    ranks: List<Int>,
    k: Int = 60,
  ): Double = ranks.sumOf { r -> 1.0 / (k + r + 1.0) }

  private fun simpleStem(word: String): String = when {
    word.length > 5 && word.endsWith("tion") -> word.dropLast(4) + "t"
    word.length > 5 && word.endsWith("ing") -> word.dropLast(3)
    word.length > 4 && word.endsWith("ies") -> word.dropLast(3) + "y"
    word.length > 4 && word.endsWith("ed") -> word.dropLast(2)
    word.length > 4 && word.endsWith("es") -> word.dropLast(2)
    word.length > 3 && word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
    else -> word
  }
}
