package com.example.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class OnlineFactResult(
  val sourceName: String,
  val title: String,
  val snippet: String,
  val url: String,
)

/**
 * Ultra-lightweight, foreground-only online factual lookup using free, no-key
 * Wikipedia and DuckDuckGo Instant Answer JSON endpoints.
 *
 * Strict privacy & data guarantees:
 * - Never executes when `isAppInForeground` is false (zero background network traffic).
 * - Never polls, prefetches, or downloads images/HTML pages.
 * - Reads at most 48 KB per call with strict 4–7s timeouts.
 * - Keeps a tiny 30-entry / 30-minute in-memory LRU cache so repeated questions use 0 bytes.
 */
object OnlineKnowledgeFetcher {

  private const val USER_AGENT = "PersonalAI-Seetal-Android/1.0 (https://github.com/prashantgupta9258/Personal-AI)"
  private const val MAX_RESPONSE_BYTES = 48 * 1024
  private const val MAX_SNIPPET_CHARS = 900
  private const val CACHE_MAX_ENTRIES = 30
  private const val CACHE_TTL_MS = 30L * 60L * 1000L

  private data class CachedEntry(val result: OnlineFactResult?, val storedAtMs: Long)

  private val cacheLock = Any()
  private val cache = object : LinkedHashMap<String, CachedEntry>(CACHE_MAX_ENTRIES, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedEntry>?): Boolean =
      size > CACHE_MAX_ENTRIES
  }

  private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(2, TimeUnit.SECONDS)
      .readTimeout(2500, TimeUnit.MILLISECONDS)
      .callTimeout(3500, TimeUnit.MILLISECONDS)
      .retryOnConnectionFailure(false)
      .build()
  }

  private val FILLER_PREFIX_REGEX = Regex(
    """^(please\s+|plz\s+|can\s+you\s+|could\s+you\s+|tell\s+me\s+(about\s+)?|do\s+you\s+know\s+|what\s+is\s+(a\s+|an\s+|the\s+)?|what\s+are\s+(the\s+)?|who\s+is\s+(the\s+)?|who\s+was\s+(the\s+)?|where\s+is\s+(the\s+)?|when\s+(was|did|is)\s+(the\s+)?|why\s+(is|are|do|does|did)\s+(the\s+)?|how\s+(is|are|do|does|did|to)\s+(the\s+)?|define\s+|explain\s+|meaning\s+of\s+|about\s+)""",
    RegexOption.IGNORE_CASE,
  )
  private val HINGLISH_SUFFIX_REGEX = Regex(
    """\s+(kya\s+hai|kya\s+hota\s+hai|kya\s+hoti\s+hai|kya\s+hain|kaun\s+hai|kaun\s+tha|kaun\s+the|kon\s+hai|kaha\s+hai|kahan\s+hai|kab\s+hua|kab\s+hui|kaise\s+hai|kaise\s+hota\s+hai|batao|bataiye|bata|ke\s+bare\s+me|ke\s+baare\s+mein|samjhao|matlab|hindi\s+me|hinglish\s+me|english\s+me)\s*\??$""",
    RegexOption.IGNORE_CASE,
  )

  private val SEARCH_STOP_WORDS = setOf(
    "a", "an", "the", "is", "are", "was", "were", "be", "been", "being",
    "in", "on", "at", "to", "for", "of", "with", "by", "from", "as", "into",
    "and", "or", "but", "not", "this", "that", "these", "those", "it", "its",
    "who", "what", "when", "where", "why", "how", "which", "whose", "whom",
    "can", "could", "will", "would", "shall", "should", "may", "might", "do", "does", "did",
    "tell", "me", "give", "show", "about", "please", "plz", "explain", "define", "meaning",
    "simple", "simply", "short", "brief", "detail", "details", "hindi", "hinglish", "english",
    "kya", "hai", "hain", "h", "he", "tha", "thi", "the", "ka", "ki", "ke", "ko", "se", "me", "mein",
    "par", "pe", "or", "aur", "ya", "bhi", "nahi", "nhi", "kaun", "kon", "kaha", "kahan", "kab",
    "kaise", "kaisa", "kaisi", "kyu", "kyun", "batao", "bataiye", "bata", "samjhao", "matlab",
    "bare", "baare", "hota", "hoti", "hote", "hua", "hui", "kar", "karo", "karna", "liye",
  )

  private val TOKEN_REGEX = Regex("""[\p{L}\p{N}]+""")
  private val DISAMBIG_PHRASES = listOf(
    "may refer to:",
    "can refer to:",
    "commonly refers to:",
    "may also refer to:",
    "most commonly refers to:",
    "disambiguation",
    "यह बहुविकल्पी पृष्ठ",
    "से संबंधित हो सकता है",
  )

  internal fun cleanSearchQuery(rawPrompt: String): String {
    var q = rawPrompt.trim()
      .replace(Regex("[?!।]+$"), "")
      .replace(Regex("\\s+"), " ")
      .trim()
    repeat(2) {
      q = q.replace(FILLER_PREFIX_REGEX, "").trim()
      q = q.replace(HINGLISH_SUFFIX_REGEX, "").trim()
    }
    return q.take(120).trim()
  }

  internal fun extractKeywords(text: String): List<String> {
    return TOKEN_REGEX.findAll(text.lowercase())
      .map { it.value }
      .filter { token -> token.length >= 2 && token !in SEARCH_STOP_WORDS }
      .distinct()
      .toList()
  }

  internal fun isRelevantResult(
    query: String,
    title: String,
    snippet: String,
    rawPrompt: String = query,
  ): Boolean {
    val lowerTitle = title.trim().lowercase()
    val lowerSnippet = snippet.trim().lowercase()
    if (lowerTitle.isBlank() || lowerSnippet.isBlank()) return false

    // Reject disambiguation pages
    if (DISAMBIG_PHRASES.any { lowerSnippet.contains(it) || lowerTitle.contains("($it)") }) {
      return false
    }

    // Reject unrequested "List of ..." index pages
    val userAskedForList = rawPrompt.lowercase().contains("list") || query.lowercase().contains("list")
    if (!userAskedForList && lowerTitle.startsWith("list of ")) {
      return false
    }

    val keywords = extractKeywords(query)
    if (keywords.isEmpty()) return false

    val cleanLowerQuery = query.trim().lowercase()
    val combined = "$lowerTitle $lowerSnippet"
    val titleTokens = TOKEN_REGEX.findAll(lowerTitle).map { it.value }.toSet()
    val snippetLead = lowerSnippet.take(220)
    val snippetLeadTokens = TOKEN_REGEX.findAll(snippetLead).map { it.value }.toSet()
    val allCombinedTokens = TOKEN_REGEX.findAll(combined).map { it.value }.toSet()

    // Direct phrase match in title is always strongly relevant
    if (cleanLowerQuery.length >= 3 && (lowerTitle == cleanLowerQuery || lowerTitle.contains(cleanLowerQuery))) {
      return true
    }

    fun tokenMatches(kw: String, pool: Set<String>, rawText: String): Boolean {
      if (kw in pool) return true
      // Prefix stem match for longer words (e.g. "planet" vs "planets", "india" vs "indian")
      if (kw.length >= 4 && pool.any { it.startsWith(kw.take(minOf(kw.length, 5))) || (it.length >= 4 && kw.startsWith(it.take(minOf(it.length, 5)))) }) {
        return true
      }
      // Devanagari / non-ASCII substring match
      if (kw.any { it.code > 127 } && rawText.contains(kw)) return true
      return false
    }

    if (keywords.size == 1) {
      val kw = keywords.first()
      return tokenMatches(kw, titleTokens, lowerTitle) || tokenMatches(kw, snippetLeadTokens, snippetLead)
    }

    val titleMatches = keywords.count { tokenMatches(it, titleTokens, lowerTitle) }
    val totalMatches = keywords.count { tokenMatches(it, allCombinedTokens, combined) }
    val matchRatio = totalMatches.toDouble() / keywords.size.toDouble()

    return (titleMatches >= 1 && matchRatio >= 0.5) || matchRatio >= 0.75
  }

  suspend fun fetchQuickFact(
    rawPrompt: String,
    isAppInForeground: Boolean,
    isOnline: Boolean,
    preferHindi: Boolean = false,
  ): OnlineFactResult? {
    if (!isAppInForeground || !isOnline) return null
    val query = cleanSearchQuery(rawPrompt)
    if (query.length < 2 || extractKeywords(query).isEmpty()) return null

    val cacheKey = "${if (preferHindi) "hi" else "en"}:${query.lowercase()}"
    val now = System.currentTimeMillis()
    synchronized(cacheLock) {
      val cached = cache[cacheKey]
      if (cached != null && now - cached.storedAtMs <= CACHE_TTL_MS) {
        return cached.result
      }
    }

    val result = withContext(Dispatchers.IO) {
      // Single compact JSON request (~2–4 KB) via MediaWiki generator=search (top 3 checked for relevance)
      val lang = if (preferHindi) "hi" else "en"
      fetchFromWikipedia(query, lang, rawPrompt)
        ?: if (preferHindi) fetchFromWikipedia(query, "en", rawPrompt) else null
        ?: fetchFromDuckDuckGo(query, rawPrompt)
    }

    synchronized(cacheLock) {
      cache[cacheKey] = CachedEntry(result = result, storedAtMs = now)
    }
    return result
  }

  private fun fetchFromWikipedia(query: String, lang: String, rawPrompt: String): OnlineFactResult? {
    return runCatching {
      val encoded = URLEncoder.encode(query, "UTF-8")
      val url = "https://$lang.wikipedia.org/w/api.php" +
        "?action=query&generator=search&gsrsearch=$encoded&gsrlimit=3" +
        "&prop=extracts&exintro=1&explaintext=1&exsentences=3" +
        "&format=json&formatversion=2"
      val jsonText = executeBoundedGet(url) ?: return null
      parseWikipediaExtract(jsonText, lang, query = query, rawPrompt = rawPrompt)
    }.getOrNull()
  }

  internal fun parseWikipediaExtract(
    jsonText: String,
    lang: String = "en",
    query: String = "",
    rawPrompt: String = query,
  ): OnlineFactResult? {
    val root = JSONObject(jsonText)
    val pages = root.optJSONObject("query")?.optJSONArray("pages") ?: return null
    if (pages.length() == 0) return null

    val candidates = buildList {
      for (i in 0 until pages.length()) {
        val page = pages.optJSONObject(i) ?: continue
        add(page)
      }
    }.sortedBy { it.optInt("index", Int.MAX_VALUE) }

    for (page in candidates) {
      val title = page.optString("title").trim()
      val extract = page.optString("extract")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(MAX_SNIPPET_CHARS)
      if (title.isBlank() || extract.length < 25) continue
      if (query.isNotBlank() && !isRelevantResult(query, title, extract, rawPrompt)) {
        continue
      }
      val slug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
      return OnlineFactResult(
        sourceName = if (lang == "hi") "Hindi Wikipedia" else "Wikipedia",
        title = title,
        snippet = extract,
        url = "https://$lang.wikipedia.org/wiki/$slug",
      )
    }
    return null
  }

  private fun fetchFromDuckDuckGo(query: String, rawPrompt: String): OnlineFactResult? {
    return runCatching {
      val encoded = URLEncoder.encode(query, "UTF-8")
      val url = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
      val jsonText = executeBoundedGet(url) ?: return null
      parseDuckDuckGoJson(jsonText, query = query, rawPrompt = rawPrompt)
    }.getOrNull()
  }

  internal fun parseDuckDuckGoJson(
    jsonText: String,
    query: String = "",
    rawPrompt: String = query,
  ): OnlineFactResult? {
    val root = JSONObject(jsonText)
    val abstractText = root.optString("AbstractText").replace(Regex("\\s+"), " ").trim()
    val answerText = root.optString("Answer").replace(Regex("\\s+"), " ").trim()
    val snippet = when {
      abstractText.length >= 25 -> abstractText.take(MAX_SNIPPET_CHARS)
      answerText.length >= 4 -> answerText.take(MAX_SNIPPET_CHARS)
      else -> return null
    }
    val heading = root.optString("Heading").trim().ifBlank { "Instant Answer" }
    if (query.isNotBlank() && answerText.length < 4 && !isRelevantResult(query, heading, snippet, rawPrompt)) {
      return null
    }
    if (query.isNotBlank() && abstractText.length >= 25 && !isRelevantResult(query, heading, abstractText, rawPrompt)) {
      return null
    }
    val source = root.optString("AbstractSource").trim().ifBlank { "DuckDuckGo" }
    val abstractUrl = root.optString("AbstractURL").trim()
    return OnlineFactResult(
      sourceName = source,
      title = heading,
      snippet = snippet,
      url = abstractUrl,
    )
  }

  private fun executeBoundedGet(url: String): String? {
    val request = Request.Builder()
      .url(url)
      .header("User-Agent", USER_AGENT)
      .header("Accept", "application/json")
      .get()
      .build()

    client.newCall(request).execute().use { response ->
      if (!response.isSuccessful) return null
      val body = response.body ?: return null
      val stream = body.byteStream()
      val buffer = ByteArray(4096)
      val out = java.io.ByteArrayOutputStream()
      var total = 0
      while (total < MAX_RESPONSE_BYTES) {
        val toRead = minOf(buffer.size, MAX_RESPONSE_BYTES - total)
        val read = stream.read(buffer, 0, toRead)
        if (read <= 0) break
        out.write(buffer, 0, read)
        total += read
      }
      return out.toString(Charsets.UTF_8.name())
    }
  }

  fun clearCache() {
    synchronized(cacheLock) {
      cache.clear()
    }
  }
}
