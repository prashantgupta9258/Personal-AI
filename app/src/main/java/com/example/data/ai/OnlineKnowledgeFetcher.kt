package com.example.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class OnlineFactResult(
  val sourceName: String,
  val title: String,
  val snippet: String,
  val url: String,
)

/**
 * Ultra-lightweight online factual & live-weather lookup using free, no-key Wikipedia,
 * DuckDuckGo Instant Answer, and Open-Meteo JSON endpoints.
 *
 * Strict privacy & data minimization guarantees:
 * - Zero idle background polling or telemetry; network is only used during active answers.
 * - Allows active answer lookups to complete cleanly even if the user backgrounds the app mid-answer.
 * - Reads at most 24 KB compressed JSON per call with tight 2–3.5s timeouts.
 * - Never loads images, ads, trackers, or HTML pages.
 * - Keeps a 30-entry / 30-minute in-memory LRU cache so repeated questions use 0 bytes.
 */
object OnlineKnowledgeFetcher {

  private const val USER_AGENT = "PersonalAI-Seetal-Android/1.0 (https://github.com/prashantgupta9258/Personal-AI)"
  private const val MAX_RESPONSE_BYTES = 24 * 1024
  private const val MAX_SNIPPET_CHARS = 700
  private const val CACHE_MAX_ENTRIES = 30
  private const val CACHE_TTL_MS = 30L * 60L * 1000L

  private data class CachedEntry(val result: OnlineFactResult?, val storedAtMs: Long)

  private val cacheLock = Any()
  private val cache = object : LinkedHashMap<String, CachedEntry>(CACHE_MAX_ENTRIES, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedEntry>?): Boolean =
      size > CACHE_MAX_ENTRIES
  }

  private val foregroundAllowed = AtomicBoolean(true)
  private val allowBackgroundDuringActiveAnswer = AtomicBoolean(true)
  private val activeCalls = CopyOnWriteArraySet<Call>()
  private val totalSessionBytes = AtomicLong(0L)

  private val _sessionBytesUsed = MutableStateFlow(0L)
  val sessionBytesUsed: StateFlow<Long> = _sessionBytesUsed.asStateFlow()

  private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(2, TimeUnit.SECONDS)
      .readTimeout(2500, TimeUnit.MILLISECONDS)
      .callTimeout(3500, TimeUnit.MILLISECONDS)
      .retryOnConnectionFailure(false)
      .build()
  }

  fun setBackgroundAllowedDuringActiveAnswer(allowed: Boolean) {
    allowBackgroundDuringActiveAnswer.set(allowed)
    if (!allowed && !foregroundAllowed.get()) {
      cancelActiveRequests()
    }
  }

  fun setForegroundAllowed(allowed: Boolean) {
    foregroundAllowed.set(allowed)
    if (!allowed && !allowBackgroundDuringActiveAnswer.get()) {
      cancelActiveRequests()
    }
  }

  fun cancelActiveRequests() {
    activeCalls.forEach { call ->
      runCatching { call.cancel() }
    }
    activeCalls.clear()
  }

  internal fun recordBytesForTesting(bytes: Long) {
    if (bytes > 0L) {
      _sessionBytesUsed.value = totalSessionBytes.addAndGet(bytes)
    }
  }

  internal fun resetSessionBytesForTesting() {
    totalSessionBytes.set(0L)
    _sessionBytesUsed.value = 0L
  }

  private val WEATHER_QUERY_REGEX = Regex(
    """\b(weather|mausam|temperature|temp|forecast|humidity|rain|barish|baarish|mosam)\b""",
    RegexOption.IGNORE_CASE,
  )

  private val WEATHER_CITY_EXTRACT_REGEX = Regex(
    """(?:weather|mausam|mosam|temperature|temp|forecast|barish|baarish|humidity)\s+(?:in|of|at|for|me|mein|ka|ki)\s+([a-zA-Z\u0900-\u097F][a-zA-Z\u0900-\u097F\s.-]{1,40})""",
    RegexOption.IGNORE_CASE,
  )

  private val HINGLISH_CITY_BEFORE_WEATHER_REGEX = Regex(
    """(?:aaj\s+|abhi\s+)?([a-zA-Z\u0900-\u097F][a-zA-Z\u0900-\u097F\s.-]{1,35}?)\s+(?:ka|ki|ke|me|mein)\s+(?:aaj\s+ka\s+)?(?:weather|mausam|mosam|temperature|temp)\b""",
    RegexOption.IGNORE_CASE,
  )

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

  private val ONLINE_TYPO_MAP = mapOf(
    "syllbus" to "syllabus",
    "sylabus" to "syllabus",
    "syallbus" to "syllabus",
    "sylbus" to "syllabus",
    "slybus" to "syllabus",
    "btaoo" to "batao",
    "bataoo" to "batao",
    "btao" to "batao",
  )

  internal fun cleanSearchQuery(rawPrompt: String): String {
    var q = rawPrompt.trim()
      .replace(Regex("[?!।]+$"), "")
      .replace(Regex("\\s+"), " ")
      .trim()
    q = Regex("""\b([A-Za-z]{3,16})\b""").replace(q) { m ->
      ONLINE_TYPO_MAP[m.value.lowercase()] ?: m.value
    }
    repeat(2) {
      q = q.replace(FILLER_PREFIX_REGEX, "").trim()
      q = q.replace(HINGLISH_SUFFIX_REGEX, "").trim()
    }
    q = q
      .replace(Regex("""\bup\s+board\b""", RegexOption.IGNORE_CASE), "Uttar Pradesh Board")
      .replace(Regex("""\bmp\s+board\b""", RegexOption.IGNORE_CASE), "Madhya Pradesh Board")
      .replace(Regex("""\bbihar\s+board\b""", RegexOption.IGNORE_CASE), "Bihar Board")
      .replace(Regex("""\bupmsp\b""", RegexOption.IGNORE_CASE), "Board of High School and Intermediate Education Uttar Pradesh")
      .replace(Regex("""\brbse\b""", RegexOption.IGNORE_CASE), "Board of Secondary Education Rajasthan")
      .replace(Regex("""\bhbse\b""", RegexOption.IGNORE_CASE), "Board of School Education Haryana")
    return q.take(120).trim()
  }

  internal fun extractWeatherCity(rawPrompt: String): String? {
    if (!WEATHER_QUERY_REGEX.containsMatchIn(rawPrompt)) return null
    val rawCandidate = WEATHER_CITY_EXTRACT_REGEX.find(rawPrompt)?.groupValues?.getOrNull(1)
      ?: HINGLISH_CITY_BEFORE_WEATHER_REGEX.find(rawPrompt)?.groupValues?.getOrNull(1)
      ?: return null

    val cleaned = rawCandidate
      .replace(Regex("""\b(today|now|right\s+now|tomorrow|aaj|kal|abhi|kaisa|kaisi|hai|h|he|please|plz)\b""", RegexOption.IGNORE_CASE), " ")
      .replace(Regex("""\s+"""), " ")
      .trim(' ', ',', '.', '?', '!')
    return cleaned.takeIf { it.length >= 2 }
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

    if (DISAMBIG_PHRASES.any { lowerSnippet.contains(it) || lowerTitle.contains("($it)") }) {
      return false
    }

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

    if (cleanLowerQuery.length >= 3 && (lowerTitle == cleanLowerQuery || lowerTitle.contains(cleanLowerQuery))) {
      return true
    }

    fun tokenMatches(kw: String, pool: Set<String>, rawText: String): Boolean {
      if (kw in pool) return true
      if (kw.length >= 4 && pool.any { it.startsWith(kw.take(minOf(kw.length, 5))) || (it.length >= 4 && kw.startsWith(it.take(minOf(it.length, 5)))) }) {
        return true
      }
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

  private fun isNetworkExecutionPermitted(allowBackgroundDuringAnswer: Boolean): Boolean =
    foregroundAllowed.get() || allowBackgroundDuringAnswer

  internal fun isFetchPermittedForTesting(
    isAppInForeground: Boolean = true,
    isOnline: Boolean = true,
    allowBackgroundDuringAnswer: Boolean = allowBackgroundDuringActiveAnswer.get(),
  ): Boolean = isOnline && (allowBackgroundDuringAnswer || (isAppInForeground && foregroundAllowed.get()))

  suspend fun fetchQuickFact(
    rawPrompt: String,
    isAppInForeground: Boolean = true,
    isOnline: Boolean,
    preferHindi: Boolean = false,
    allowBackgroundDuringAnswer: Boolean = allowBackgroundDuringActiveAnswer.get(),
  ): OnlineFactResult? {
    val canFetch = isOnline && (allowBackgroundDuringAnswer || (isAppInForeground && foregroundAllowed.get()))
    if (!canFetch) return null

    // Dedicated ultra-tiny Open-Meteo path for weather/temperature questions (< 1 KB total JSON)
    val weatherCity = extractWeatherCity(rawPrompt)
    val query = weatherCity ?: cleanSearchQuery(rawPrompt)
    if (query.length < 2 || extractKeywords(query).isEmpty()) return null

    val cacheKey = "${if (weatherCity != null) "wx" else if (preferHindi) "hi" else "en"}:${query.lowercase()}"
    val now = System.currentTimeMillis()
    synchronized(cacheLock) {
      val cached = cache[cacheKey]
      if (cached != null && now - cached.storedAtMs <= CACHE_TTL_MS) {
        return cached.result
      }
    }

    val result = withContext(Dispatchers.IO) {
      if (!allowBackgroundDuringAnswer && !foregroundAllowed.get()) return@withContext null
      if (weatherCity != null) {
        fetchCompactWeather(weatherCity, allowBackgroundDuringAnswer)
      } else {
        val lang = if (preferHindi) "hi" else "en"
        fetchFromWikipedia(query, lang, rawPrompt, allowBackgroundDuringAnswer)
          ?: (if (preferHindi) fetchFromWikipedia(query, "en", rawPrompt, allowBackgroundDuringAnswer) else null)
          ?: fetchFromDuckDuckGo(query, rawPrompt, allowBackgroundDuringAnswer)
      }
    }

    if (result != null && isNetworkExecutionPermitted(allowBackgroundDuringAnswer)) {
      synchronized(cacheLock) {
        cache[cacheKey] = CachedEntry(result = result, storedAtMs = now)
      }
    }
    return result
  }

  private fun fetchCompactWeather(
    cityQuery: String,
    allowBackgroundDuringAnswer: Boolean,
  ): OnlineFactResult? {
    return runCatching {
      val encoded = URLEncoder.encode(cityQuery, "UTF-8")
      val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json"
      val geoJson = executeBoundedGet(geoUrl, allowBackgroundDuringAnswer) ?: return null
      val place = parseOpenMeteoGeocode(geoJson) ?: return null
      val (lat, lon, displayName) = place

      val wxUrl = "https://api.open-meteo.com/v1/forecast" +
        "?latitude=$lat&longitude=$lon" +
        "&current=temperature_2m,relative_humidity_2m,apparent_temperature,wind_speed_10m,weather_code" +
        "&timezone=auto"
      val wxJson = executeBoundedGet(wxUrl, allowBackgroundDuringAnswer) ?: return null
      parseOpenMeteoWeather(wxJson, displayName)
    }.getOrNull()
  }

  internal fun parseOpenMeteoGeocode(jsonText: String): Triple<Double, Double, String>? {
    val root = JSONObject(jsonText)
    val results = root.optJSONArray("results") ?: return null
    if (results.length() == 0) return null
    val first = results.optJSONObject(0) ?: return null
    val name = first.optString("name").trim()
    if (name.isBlank() || !first.has("latitude") || !first.has("longitude")) return null
    val lat = first.optDouble("latitude")
    val lon = first.optDouble("longitude")
    val admin = first.optString("admin1").trim()
    val country = first.optString("country").trim()
    val display = listOf(name, admin, country).filter { it.isNotBlank() }.distinct().joinToString(", ")
    return Triple(lat, lon, display)
  }

  internal fun parseOpenMeteoWeather(jsonText: String, locationLabel: String): OnlineFactResult? {
    val root = JSONObject(jsonText)
    val current = root.optJSONObject("current") ?: return null
    if (!current.has("temperature_2m")) return null
    val tempC = current.optDouble("temperature_2m")
    val feelsLike = current.optDouble("apparent_temperature", tempC)
    val humidity = current.optInt("relative_humidity_2m", -1)
    val windKmh = current.optDouble("wind_speed_10m", -1.0)
    val code = current.optInt("weather_code", -1)
    val condition = wmoCodeDescription(code)

    val summary = buildString {
      append("Current weather in $locationLabel: ${"%.1f".format(tempC)}°C ($condition)")
      append(", feels like ${"%.1f".format(feelsLike)}°C")
      if (humidity >= 0) append(", humidity $humidity%")
      if (windKmh >= 0.0) append(", wind ${"%.1f".format(windKmh)} km/h")
      append(".")
    }
    return OnlineFactResult(
      sourceName = "Open-Meteo Live Weather",
      title = "Weather — $locationLabel",
      snippet = summary,
      url = "https://open-meteo.com/",
    )
  }

  private fun wmoCodeDescription(code: Int): String = when (code) {
    0 -> "Clear sky"
    1, 2 -> "Partly cloudy"
    3 -> "Overcast"
    45, 48 -> "Foggy"
    51, 53, 55 -> "Light drizzle"
    61, 63, 65 -> "Rain"
    66, 67 -> "Freezing rain"
    71, 73, 75, 77 -> "Snow"
    80, 81, 82 -> "Rain showers"
    85, 86 -> "Snow showers"
    95, 96, 99 -> "Thunderstorm"
    else -> "Live reading"
  }

  private fun fetchFromWikipedia(
    query: String,
    lang: String,
    rawPrompt: String,
    allowBackgroundDuringAnswer: Boolean,
  ): OnlineFactResult? {
    return runCatching {
      val encoded = URLEncoder.encode(query, "UTF-8")
      val url = "https://$lang.wikipedia.org/w/api.php" +
        "?action=query&generator=search&gsrsearch=$encoded&gsrlimit=2" +
        "&prop=extracts&exintro=1&explaintext=1&exchars=650" +
        "&format=json&formatversion=2"
      val jsonText = executeBoundedGet(url, allowBackgroundDuringAnswer) ?: return null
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

  private fun fetchFromDuckDuckGo(
    query: String,
    rawPrompt: String,
    allowBackgroundDuringAnswer: Boolean,
  ): OnlineFactResult? {
    return runCatching {
      val encoded = URLEncoder.encode(query, "UTF-8")
      val url = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
      val jsonText = executeBoundedGet(url, allowBackgroundDuringAnswer) ?: return null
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

  private fun executeBoundedGet(url: String, allowBackgroundDuringAnswer: Boolean): String? {
    if (!isNetworkExecutionPermitted(allowBackgroundDuringAnswer)) return null
    val request = Request.Builder()
      .url(url)
      .header("User-Agent", USER_AGENT)
      .header("Accept", "application/json")
      .get()
      .build()

    val call = client.newCall(request)
    activeCalls.add(call)
    try {
      call.execute().use { response ->
        if (!response.isSuccessful || !isNetworkExecutionPermitted(allowBackgroundDuringAnswer)) return null
        val body = response.body ?: return null
        val stream = body.byteStream()
        val buffer = ByteArray(4096)
        val out = java.io.ByteArrayOutputStream()
        var total = 0
        while (total < MAX_RESPONSE_BYTES && isNetworkExecutionPermitted(allowBackgroundDuringAnswer)) {
          val toRead = minOf(buffer.size, MAX_RESPONSE_BYTES - total)
          val read = stream.read(buffer, 0, toRead)
          if (read <= 0) break
          out.write(buffer, 0, read)
          total += read
        }
        if (total > 0) {
          _sessionBytesUsed.value = totalSessionBytes.addAndGet(total.toLong())
        }
        return if (isNetworkExecutionPermitted(allowBackgroundDuringAnswer)) {
          out.toString(Charsets.UTF_8.name())
        } else {
          null
        }
      }
    } finally {
      activeCalls.remove(call)
    }
  }

  fun clearCache() {
    synchronized(cacheLock) {
      cache.clear()
    }
  }
}
