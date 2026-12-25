package com.example.data.tools

import com.example.data.reasoning.CodeSyntaxValidator
import com.example.data.reasoning.ResponseLanguage
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * Modular local reasoning & deterministic tool helpers (100% offline, API 24+ safe):
 * - Calendar arithmetic: days between ISO dates, add/subtract N days, exact age from DOB
 * - Number theory & practical ratios: GCD/HCF, LCM, prime check + smallest factors, percentage change
 * - Offline live-currency guard (never invents stale live exchange rates)
 * - Static code pre-diagnosis for pasted code debugging queries in Chat
 */
object LocalReasoningToolkit {

  private val NUM_FMT = DecimalFormat("0.######")
  private val FENCE_EXTRACT_REGEX = Regex("""```([a-zA-Z0-9_+#-]*)\s*\n([\s\S]*?)```""")

  private val DATE_DIFF_REGEX = Regex(
    """(?:days|difference)\s+between\s+(\d{4}-\d{1,2}-\d{1,2})\s+(?:and|to)\s+(\d{4}-\d{1,2}-\d{1,2})""",
    RegexOption.IGNORE_CASE,
  )

  private val DATE_SHIFT_FROM_ISO_REGEX = Regex(
    """(?:what\s+date\s+(?:will\s+it\s+be|is\s+it|was\s+it)?\s*)?(after|before)\s+(\d{1,5})\s+days?\s+(?:from|before|of)\s+(\d{4}-\d{1,2}-\d{1,2}|today)""",
    RegexOption.IGNORE_CASE,
  )

  private val AGE_FROM_DOB_REGEX = Regex(
    """(?:age|how\s+old)\s+(?:if\s+born\s+on|from|dob|birth\s*date)?\s*[:=]?\s*(\d{4}-\d{1,2}-\d{1,2})""",
    RegexOption.IGNORE_CASE,
  )

  private val PCT_CHANGE_REGEX = Regex(
    """(?:percentage|percent|%)\s+(?:change|increase|decrease|growth)\s+from\s+(-?\d+(?:\.\d+)?)\s+to\s+(-?\d+(?:\.\d+)?)""",
    RegexOption.IGNORE_CASE,
  )

  private val LCM_GCD_REGEX = Regex(
    """\b(lcm|gcd|hcf)\s*(?:of|:)?\s*(\d+(?:\s*(?:,|and)\s*\d+)+)\b""",
    RegexOption.IGNORE_CASE,
  )

  private val PRIME_CHECK_REGEX = Regex(
    """^(?:is\s+)?(\d{1,9})\s+(?:a\s+)?prime(?:\s+number)?(?:\s+or\s+not|\s+hai|\s+kya)*\s*\??$""",
    RegexOption.IGNORE_CASE,
  )

  private val RATIO_SIMPLIFY_REGEX = Regex(
    """^(?:simplify\s+ratio\s+|ratio\s+of\s+)?(\d{1,9})\s*:\s*(\d{1,9})\s*\??$""",
    RegexOption.IGNORE_CASE,
  )

  private val CURRENCY_CODES = setOf(
    "usd", "inr", "eur", "gbp", "jpy", "aud", "cad", "chf", "cny", "aed", "sar", "sgd",
    "dollar", "dollars", "rupee", "rupees", "euro", "euros", "pound", "pounds",
  )

  fun trySolveDeterministicQuery(
    rawInput: String,
    language: ResponseLanguage = ResponseLanguage.ENGLISH,
    nowMillis: Long = System.currentTimeMillis(),
  ): String? {
    val clean = rawInput.trim()
    if (clean.isBlank()) return null

    tryOfflineCurrencyGuard(clean, language)?.let { return it }
    tryDateDifference(clean, language)?.let { return it }
    tryDateShift(clean, language, nowMillis)?.let { return it }
    tryAgeCalculation(clean, language, nowMillis)?.let { return it }
    tryPercentageChange(clean)?.let { return it }
    tryLcmOrGcd(clean)?.let { return it }
    tryPrimeCheck(clean, language)?.let { return it }
    tryRatioSimplify(clean)?.let { return it }

    return null
  }

  /**
   * Builds a compact read-only static code diagnostic hint for Gemma when a user asks to
   * debug/fix/check code pasted inside Chat (either inside a ``` fence or raw multi-line code).
   */
  fun buildStaticDiagnosticHint(rawPrompt: String): String {
    val trimmed = rawPrompt.trim()
    val lower = trimmed.lowercase(Locale.ROOT)
    val asksToAnalyzeCode = Regex(
      """\b(debug|fix|error|errors|bug|bugs|issue|issues|syntax|wrong|failing|not working|find mistake|check this code|correct this)\b""",
      RegexOption.IGNORE_CASE,
    ).containsMatchIn(lower)
    if (!asksToAnalyzeCode && !trimmed.contains("```")) return ""

    val fenceMatch = FENCE_EXTRACT_REGEX.find(trimmed)
    val (langHint, code) = if (fenceMatch != null) {
      fenceMatch.groupValues[1] to fenceMatch.groupValues[2].trim()
    } else {
      val codeLines = trimmed.lines().filter { line ->
        val t = line.trim()
        t.contains('{') || t.contains('}') || t.contains(';') || t.contains("#include") ||
          t.startsWith("def ") || t.startsWith("for ") || t.startsWith("if ") ||
          t.startsWith("while ") || t.startsWith("print(") || t.startsWith("SELECT ", ignoreCase = true)
      }
      if (codeLines.size < 2) return ""
      "" to trimmed
    }

    if (code.length < 12) return ""
    val validation = CodeSyntaxValidator.validate(code, langHint)
    if (validation.issues.isEmpty() && validation.securityWarnings.isEmpty()) {
      return "Static code scan (${validation.language}): Delimiter/quote balance passed; inspect logic, types, and edge cases."
    }
    return buildString {
      append("Static code scan (${validation.language}) findings:")
      validation.issues.forEach { append("\n- Issue: $it") }
      validation.securityWarnings.forEach { append("\n- Security note: $it") }
    }
  }

  private fun tryOfflineCurrencyGuard(clean: String, language: ResponseLanguage): String? {
    val m = Regex(
      """^\s*(?:convert\s+)?-?\d+(?:\.\d+)?\s*([a-zA-Z]{3,8})\s+(?:to|in|into|->)\s+([a-zA-Z]{3,8})\s*\??$""",
      RegexOption.IGNORE_CASE,
    ).find(clean) ?: return null
    val from = m.groupValues[1].lowercase(Locale.ROOT)
    val to = m.groupValues[2].lowercase(Locale.ROOT)
    if (from in CURRENCY_CODES && to in CURRENCY_CODES && from != to) {
      return when (language) {
        ResponseLanguage.HINDI_DEVANAGARI ->
          "ऑफ़लाइन मोड में लाइव मुद्रा विनिमय दर (exchange rate) उपलब्ध नहीं है। मैं गलत या पुरानी दर का अनुमान नहीं लगाऊँगी — कृपया वर्तमान दर जांचकर गुणा करें।"
        ResponseLanguage.HINGLISH ->
          "Offline mode me live currency exchange rates (${from.uppercase()} → ${to.uppercase()}) available nahi hain. Galat rate guess karne ke bajay, current rate check karke multiply karein."
        ResponseLanguage.ENGLISH ->
          "I don't have access to live currency exchange rates (${from.uppercase()} to ${to.uppercase()}) offline, so I won't guess a rate."
      }
    }
    return null
  }

  private fun tryDateDifference(clean: String, language: ResponseLanguage): String? {
    val m = DATE_DIFF_REGEX.find(clean) ?: return null
    val d1 = parseIsoDate(m.groupValues[1]) ?: return invalidDateMessage(language)
    val d2 = parseIsoDate(m.groupValues[2]) ?: return invalidDateMessage(language)
    val diffDays = abs((d2.timeInMillis - d1.timeInMillis) / 86_400_000L)
    val weeks = diffDays / 7
    val remDays = diffDays % 7
    return when (language) {
      ResponseLanguage.HINGLISH ->
        "**${m.groupValues[1]}** aur **${m.groupValues[2]}** ke beech **$diffDays din** ($weeks weeks, $remDays days) ka difference hai."
      ResponseLanguage.HINDI_DEVANAGARI ->
        "**${m.groupValues[1]}** और **${m.groupValues[2]}** के बीच **$diffDays दिन** ($weeks सप्ताह, $remDays दिन) का अंतर है।"
      ResponseLanguage.ENGLISH ->
        "There are **$diffDays day(s)** ($weeks weeks and $remDays days) between **${m.groupValues[1]}** and **${m.groupValues[2]}**."
    }
  }

  private fun tryDateShift(clean: String, language: ResponseLanguage, nowMillis: Long): String? {
    val m = DATE_SHIFT_FROM_ISO_REGEX.find(clean) ?: return null
    val dir = if (m.groupValues[1].equals("before", ignoreCase = true)) -1 else 1
    val days = m.groupValues[2].toIntOrNull() ?: return null
    val anchorRaw = m.groupValues[3]
    val cal = if (anchorRaw.equals("today", ignoreCase = true)) {
      Calendar.getInstance().apply { timeInMillis = nowMillis }
    } else {
      parseIsoDate(anchorRaw) ?: return invalidDateMessage(language)
    }
    cal.add(Calendar.DAY_OF_YEAR, dir * days)
    val formatted = SimpleDateFormat("EEEE, d MMMM yyyy (yyyy-MM-dd)", Locale.ENGLISH).format(cal.time)
    val relation = if (dir > 0) "after" else "before"
    return "The date **$days day(s) $relation $anchorRaw** is **$formatted**."
  }

  private fun tryAgeCalculation(clean: String, language: ResponseLanguage, nowMillis: Long): String? {
    val m = AGE_FROM_DOB_REGEX.find(clean) ?: return null
    val dob = parseIsoDate(m.groupValues[1]) ?: return invalidDateMessage(language)
    val today = GregorianCalendar.getInstance().apply { timeInMillis = nowMillis }
    if (dob.after(today)) {
      return when (language) {
        ResponseLanguage.HINGLISH -> "Birth date future me nahi ho sakti — please sahi date enter karein."
        ResponseLanguage.HINDI_DEVANAGARI -> "जन्म तिथि भविष्य में नहीं हो सकती — कृपया सही तिथि दर्ज करें।"
        ResponseLanguage.ENGLISH -> "That birth date is in the future relative to the current device date."
      }
    }
    var years = today.get(Calendar.YEAR) - dob.get(Calendar.YEAR)
    var months = today.get(Calendar.MONTH) - dob.get(Calendar.MONTH)
    var days = today.get(Calendar.DAY_OF_MONTH) - dob.get(Calendar.DAY_OF_MONTH)
    if (days < 0) {
      months -= 1
      val prevMonth = (today.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
      days += prevMonth.getActualMaximum(Calendar.DAY_OF_MONTH)
    }
    if (months < 0) {
      years -= 1
      months += 12
    }
    return "**Exact Age:** **$years years, $months months, $days days** (from `${m.groupValues[1]}`)."
  }

  private fun tryPercentageChange(clean: String): String? {
    val m = PCT_CHANGE_REGEX.find(clean) ?: return null
    val oldVal = m.groupValues[1].toDoubleOrNull() ?: return null
    val newVal = m.groupValues[2].toDoubleOrNull() ?: return null
    if (oldVal == 0.0) {
      return "Percentage change from `0` is undefined because division by zero is not valid."
    }
    val delta = newVal - oldVal
    val pct = (delta / abs(oldVal)) * 100.0
    val kind = if (delta >= 0) "Increase" else "Decrease"
    return "## Percentage $kind\n" +
      "- Change: `${NUM_FMT.format(newVal)} − ${NUM_FMT.format(oldVal)} = ${NUM_FMT.format(delta)}`\n" +
      "- Percentage: `(${NUM_FMT.format(delta)} / ${NUM_FMT.format(abs(oldVal))}) × 100 = ${NUM_FMT.format(pct)}%`\n\n" +
      "**Answer:** **${NUM_FMT.format(abs(pct))}% ${kind.lowercase(Locale.ROOT)}** (`${NUM_FMT.format(pct)}%`)"
  }

  private fun tryLcmOrGcd(clean: String): String? {
    val m = LCM_GCD_REGEX.find(clean) ?: return null
    val op = m.groupValues[1].uppercase(Locale.ROOT)
    val nums = Regex("""\d+""").findAll(m.groupValues[2])
      .mapNotNull { it.value.toLongOrNull() }
      .filter { it > 0L }
      .toList()
    if (nums.size < 2 || nums.any { it > 1_000_000_000L }) return null
    return if (op == "LCM") {
      val result = nums.reduce { acc, n -> lcm(acc, n) }
      "**LCM(${nums.joinToString(", ")}) = $result**"
    } else {
      val result = nums.reduce { acc, n -> gcd(acc, n) }
      "**$op(${nums.joinToString(", ")}) = $result**"
    }
  }

  private fun tryPrimeCheck(clean: String, language: ResponseLanguage): String? {
    val m = PRIME_CHECK_REGEX.matchEntire(clean) ?: return null
    val n = m.groupValues[1].toLongOrNull() ?: return null
    if (n < 2L) {
      return "**No**, `$n` is not a prime number (prime numbers are integers greater than 1)."
    }
    var factor = -1L
    var d = 2L
    while (d * d <= n) {
      if (n % d == 0L) {
        factor = d
        break
      }
      d += if (d == 2L) 1L else 2L
    }
    return if (factor < 0L) {
      when (language) {
        ResponseLanguage.HINGLISH -> "**Haan**, **$n** ek **prime number** hai (sirf 1 aur $n se divide hota hai)."
        ResponseLanguage.HINDI_DEVANAGARI -> "**हाँ**, **$n** एक **अभाज्य संख्या (prime number)** है।"
        ResponseLanguage.ENGLISH -> "**Yes**, **$n** is a **prime number** (it has no divisors other than 1 and $n)."
      }
    } else {
      when (language) {
        ResponseLanguage.HINGLISH -> "**Nahi**, **$n** prime nahi hai — ye **$factor** se divide hota hai (`$n = $factor × ${n / factor}`)."
        ResponseLanguage.HINDI_DEVANAGARI -> "**नहीं**, **$n** अभाज्य संख्या नहीं है (`$n = $factor × ${n / factor}`)।"
        ResponseLanguage.ENGLISH -> "**No**, **$n** is not a prime number because it is divisible by **$factor** (`$n = $factor × ${n / factor}`)."
      }
    }
  }

  private fun tryRatioSimplify(clean: String): String? {
    val m = RATIO_SIMPLIFY_REGEX.matchEntire(clean) ?: return null
    val a = m.groupValues[1].toLongOrNull() ?: return null
    val b = m.groupValues[2].toLongOrNull() ?: return null
    if (a == 0L || b == 0L) return null
    val g = gcd(a, b)
    return "**Simplified Ratio:** `${a / g}:${b / g}` (divided both `$a` and `$b` by GCD = `$g`)"
  }

  private fun parseIsoDate(iso: String): Calendar? {
    val parts = iso.split('-')
    if (parts.size != 3) return null
    val y = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    val d = parts[2].toIntOrNull() ?: return null
    if (y !in 1..9999 || m !in 1..12 || d !in 1..31) return null
    val cal = GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.US).apply {
      isLenient = false
      clear()
      set(y, m - 1, d, 0, 0, 0)
    }
    return runCatching {
      cal.timeInMillis // validates lenient=false strict calendar day (rejects Feb 30, etc.)
      cal
    }.getOrNull()
  }

  private fun invalidDateMessage(language: ResponseLanguage): String = when (language) {
    ResponseLanguage.HINGLISH -> "Di gayi date valid calendar date nahi hai (jaise Feb 30 ya April 31 possible nahi hota). Please sahi YYYY-MM-DD date dein."
    ResponseLanguage.HINDI_DEVANAGARI -> "दी गई तारीख मान्य कैलेंडर तिथि नहीं है। कृपया सही YYYY-MM-DD तिथि दें।"
    ResponseLanguage.ENGLISH -> "One of those dates is not a valid calendar date (for example, February cannot have 30 days). Please check the YYYY-MM-DD date."
  }

  private fun gcd(a: Long, b: Long): Long {
    var x = abs(a)
    var y = abs(b)
    while (y != 0L) {
      val t = x % y
      x = y
      y = t
    }
    return x.coerceAtLeast(1L)
  }

  private fun lcm(a: Long, b: Long): Long {
    val g = gcd(a, b)
    return (a / g) * b
  }
}
