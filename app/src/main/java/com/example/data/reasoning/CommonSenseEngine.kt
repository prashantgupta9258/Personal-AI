package com.example.data.reasoning

import java.util.Locale

enum class CommonSenseKind {
  NONE,
  DIRECT_ANSWER,
  LOGIC_DEDUCTION,
  IMPOSSIBLE_PREMISE,
  UNAVAILABLE_OFFLINE,
}

data class CommonSenseResult(
  val kind: CommonSenseKind,
  val response: String,
  val confidence: AnswerConfidence,
  val reason: String,
)

/**
 * Deterministic Common-Sense Reasoning, Logical Deduction, Contradiction Detection,
 * and Honest Unknown/Offline-Limitation Gate.
 *
 * This does NOT restrict the assistant to a fixed list of topics: when a query is
 * open-ended or outside these verified checks, it returns [CommonSenseKind.NONE] so
 * the local LLM handles it freely under strict confidence & hallucination checks.
 */
object CommonSenseEngine {

  private val DAYS_OF_WEEK = listOf(
    "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
  )

  private val FUTURE_YEAR_REGEX = Regex("""\b(202[7-9]|20[3-9]\d|2[1-9]\d\d)\b""")

  // --- 1. Live / Real-time / Private / Unknowable Queries ---
  private val LIVE_REALTIME_REGEX = Regex(
    """\b(live\s+(?:score|match|cricket|football|news|traffic|price|rate)|weather\s+(?:today|now|right\s+now|tomorrow|forecast|outside|in\s+[a-z]+)|current\s+(?:weather|temperature|stock|bitcoin|crypto|gold|silver|petrol|diesel|dollar|exchange)\s*(?:price|rate)?|today'?s?\s+(?:stock|bitcoin|gold|silver|petrol|diesel|match|ipl|cricket|breaking)\s*(?:price|rate|score|news)?|who\s+won\s+(?:yesterday'?s?|today'?s?|last\s+night'?s?)|latest\s+(?:breaking\s+)?news|right\s+now\s+in\s+[a-z]+|stock\s+price\s+of|bitcoin\s+price|crypto\s+price|gold\s+rate\s+today|petrol\s+price\s+today|aaj\s+ka\s+mausam|aaj\s+ki\s+taza\s+khabar|kal\s+ka\s+match\s+kaun\s+jeeta)\b""",
    RegexOption.IGNORE_CASE,
  )

  private val FUTURE_PREDICTION_REGEX = Regex(
    """\b(who\s+will\s+win|what\s+will\s+happen\s+(?:in|next|tomorrow)|predict\s+(?:the\s+)?(?:stock|match|election|future|price|weather)|winner\s+of\s+(?:the\s+)?(?:202[7-9]|20[3-9]\d)|next\s+president\s+after|will\s+bitcoin\s+(?:go|reach)|will\s+it\s+rain\s+(?:next\s+week|next\s+month))\b""",
    RegexOption.IGNORE_CASE,
  )

  private val PRIVATE_INFO_REGEX = Regex(
    """\b(what\s+is\s+(?:my|his|her|their)\s+(?:password|pin|otp|bank\s+balance|wifi\s+password|atm\s+pin|secret|phone\s+number|home\s+address)|(?:phone\s+number|mobile\s+number|whatsapp\s+number|email\s+password|home\s+address)\s+of\s+[a-z]+|read\s+my\s+mind|what\s+am\s+i\s+thinking|where\s+are\s+my\s+keys|find\s+my\s+lost\s+phone|mera\s+password\s+kya\s+hai|mere\s+padosi\s+ka\s+number)\b""",
    RegexOption.IGNORE_CASE,
  )

  // --- 2. Impossible / Contradictory / Unrealistic Premises ---
  private val IMPOSSIBLE_ENTITY_REGEX = Regex(
    """\b(president\s+of\s+mars|prime\s+minister\s+of\s+mars|king\s+of\s+the\s+moon|capital\s+of\s+(?:mars|jupiter|saturn|the\s+moon|the\s+sun|atlantis|narnia|hogwarts)|phone\s+number\s+of\s+(?:albert\s+einstein|isaac\s+newton|mahatma\s+gandhi|shakespeare|napoleon)|email\s+(?:id|address)\s+of\s+(?:albert\s+einstein|isaac\s+newton|mahatma\s+gandhi))\b""",
    RegexOption.IGNORE_CASE,
  )

  private val NEGATIVE_AGE_REGEX = Regex(
    """\b(?:age\s+(?:is|=)\s*-\d+|-\d+\s+years?\s+old)\b""",
    RegexOption.IGNORE_CASE,
  )

  private val INVALID_PROBABILITY_REGEX = Regex(
    """\bprobability\s+(?:of|=|is)?\s*(10[1-9]|1[1-9]\d|[2-9]\d\d|\d{4,})\s*%|\bprobability\s+(?:is|=)\s*-?\d+\.\d+\b""",
    RegexOption.IGNORE_CASE,
  )

  private val IMPOSSIBLE_HOURS_REGEX = Regex(
    """\b(2[5-9]|[3-9]\d|\d{3,})\s+hours?\s+in\s+(?:a|one|1)\s+day\b""",
    RegexOption.IGNORE_CASE,
  )

  private val TRANSITIVE_COMPARE_REGEX = Regex(
    """\bif\s+([A-Za-z0-9]+)\s+is\s+(taller|shorter|bigger|smaller|larger|older|younger|heavier|lighter|faster|slower)\s+than\s+([A-Za-z0-9]+)\s*(?:,|and)\s*\3\s+is\s+\2\s+than\s+([A-Za-z0-9]+)[,.\s]+(?:who|which(?:\s+one)?)\s+is\s+(?:the\s+)?(taller|shorter|bigger|smaller|larger|older|younger|heavier|lighter|faster|slower|tallest|shortest|biggest|smallest|largest|oldest|youngest|heaviest|lightest|fastest|slowest)\b""",
    RegexOption.IGNORE_CASE,
  )

  private val TRANSITIVE_MATH_REGEX = Regex(
    """\bif\s+([A-Za-z])\s*>\s*([A-Za-z])\s+and\s+\2\s*>\s*([A-Za-z])[,.\s]+is\s+([A-Za-z])\s*([<>])\s*([A-Za-z])\??""",
    RegexOption.IGNORE_CASE,
  )

  private val SYLLOGISM_REGEX = Regex(
    """\ball\s+([a-z]+)\s+are\s+([a-z]+)[.,;\s]+([A-Za-z]+)\s+is\s+an?\s+([a-z]+)[.,;\s]+is\s+\3\s+an?\s+([a-z]+)\??""",
    RegexOption.IGNORE_CASE,
  )

  private val DAY_SHIFT_REGEX = Regex(
    """\bif\s+today\s+is\s+(monday|tuesday|wednesday|thursday|friday|saturday|sunday)[,.\s]+what\s+day\s+(?:will\s+it\s+be|is\s+it)\s+(?:after|in)\s+(\d+)\s+days?\??""",
    RegexOption.IGNORE_CASE,
  )

  fun evaluate(
    analysis: QuestionAnalysis,
    hasAttachedDocs: Boolean = false,
    hasOnlineContext: Boolean = false,
    currentYear: Int = 2026,
  ): CommonSenseResult {
    val q = analysis.normalizedQuestion.trim()
    val lower = q.lowercase(Locale.ROOT)
    val lang = analysis.language

    // Do not block document-grounded questions (user might be asking about a PDF containing forecasts/dates)
    if (hasAttachedDocs) {
      return noneResult()
    }

    // 1. Fictional / impossible entities & historical anachronisms
    if (IMPOSSIBLE_ENTITY_REGEX.containsMatchIn(q)) {
      val msg = when (lang) {
        ResponseLanguage.HINDI_DEVANAGARI ->
          "यह सवाल किसी काल्पनिक या असंभव तथ्य पर आधारित है — इसका कोई वास्तविक जवाब नहीं है, इसलिए मैं गलत जानकारी नहीं दूँगी।"
        ResponseLanguage.HINGLISH ->
          "Ye sawal ek unrealistic ya impossible premise par based hai — iska koi real answer exist nahi karta, isliye main fake information nahi dungi."
        ResponseLanguage.ENGLISH ->
          "That premise isn't realistic (for example, planets like Mars don't have a president or capital, and historical figures don't have phone numbers or emails). I don't want to invent a fake answer."
      }
      return CommonSenseResult(
        kind = CommonSenseKind.IMPOSSIBLE_PREMISE,
        response = msg,
        confidence = AnswerConfidence.LOW_CONFIDENCE,
        reason = "Impossible or fictional factual premise detected.",
      )
    }

    // 2. Physical / numerical contradictions & impossible quantities
    checkNumericalContradictions(q, lower, lang)?.let { return it }

    // 3. Future / Live / Real-time / Private unanswerable queries
    if (!hasOnlineContext && LIVE_REALTIME_REGEX.containsMatchIn(q)) {
      val msg = when (lang) {
        ResponseLanguage.HINDI_DEVANAGARI ->
          "मैं इस समय लाइव/रीयल-टाइम जानकारी (जैसे मौसम, लाइव स्कोर, शेयर/क्रिप्टो कीमतें या ताज़ा खबरें) ऑफ़लाइन नहीं देख सकती। गलत जानकारी न देने के लिए मैं अनुमान नहीं लगाऊँगी।"
        ResponseLanguage.HINGLISH ->
          "Mere paas live/real-time data (jaise abhi ka weather, live score, stock/gold/crypto price, ya breaking news) offline available nahi hai. Galat jankari na dene ke liye main guess nahi karungi."
        ResponseLanguage.ENGLISH ->
          "I don't have access to live or real-time information (such as current weather, live match scores, stock/crypto prices, or breaking news) offline. I don't want to guess or provide misleading information."
      }
      return CommonSenseResult(
        kind = CommonSenseKind.UNAVAILABLE_OFFLINE,
        response = msg,
        confidence = AnswerConfidence.LOW_CONFIDENCE,
        reason = "Requires live/real-time data unavailable offline.",
      )
    }

    val futureYearMatch = FUTURE_YEAR_REGEX.find(q)?.groupValues?.getOrNull(1)?.toIntOrNull()
    val asksAboutFutureEvent = FUTURE_PREDICTION_REGEX.containsMatchIn(q) ||
      (futureYearMatch != null && futureYearMatch > currentYear &&
        Regex("""\b(won|winner|happened|result|score|elected|champion|news|price|gdp|population)\b""").containsMatchIn(lower))
    if (asksAboutFutureEvent) {
      val msg = when (lang) {
        ResponseLanguage.HINDI_DEVANAGARI ->
          "मुझे भविष्य की घटनाओं या आने वाले परिणामों की सही जानकारी नहीं है। मैं गलत या अनुमानित जानकारी नहीं देना चाहती।"
        ResponseLanguage.HINGLISH ->
          "Main future events ya outcomes predict nahi kar sakti — mujhe iska confirmed answer nahi pata aur main galat guess nahi karna chahti."
        ResponseLanguage.ENGLISH ->
          "I don't know the outcome of future events, and I can't predict them reliably. I don't want to provide misleading information."
      }
      return CommonSenseResult(
        kind = CommonSenseKind.UNAVAILABLE_OFFLINE,
        response = msg,
        confidence = AnswerConfidence.LOW_CONFIDENCE,
        reason = "Future event outcome cannot be known offline.",
      )
    }

    if (PRIVATE_INFO_REGEX.containsMatchIn(q)) {
      val msg = when (lang) {
        ResponseLanguage.HINDI_DEVANAGARI ->
          "मेरे पास निजी या व्यक्तिगत जानकारी (जैसे पासवर्ड, OTP, बैंक बैलेंस या किसी का निजी नंबर/पता) उपलब्ध नहीं है।"
        ResponseLanguage.HINGLISH ->
          "Mere paas kisi ki private ya personal info (password, OTP, bank balance, phone number, ya lost item ki location) nahi hoti."
        ResponseLanguage.ENGLISH ->
          "I don't have access to private personal information (such as passwords, OTPs, bank details, someone's private contact details, or personal locations), and I cannot read minds."
      }
      return CommonSenseResult(
        kind = CommonSenseKind.UNAVAILABLE_OFFLINE,
        response = msg,
        confidence = AnswerConfidence.LOW_CONFIDENCE,
        reason = "Private/unknowable information requested.",
      )
    }

    // 4. Deterministic Logical Deductions (transitive ordering, inequalities, syllogism, conditional, day-shift)
    tryTransitiveLogic(q)?.let { return it }
    trySyllogism(q)?.let { return it }
    tryConditionalLogic(q)?.let { return it }
    tryDayShift(q)?.let { return it }

    // 5. Everyday Practical Common-Sense Situations (cause-effect & safety)
    tryEverydayCommonSense(lower, lang)?.let { return it }

    return noneResult()
  }

  private fun checkNumericalContradictions(q: String, lower: String, lang: ResponseLanguage): CommonSenseResult? {
    if (NEGATIVE_AGE_REGEX.containsMatchIn(q)) {
      return CommonSenseResult(
        kind = CommonSenseKind.IMPOSSIBLE_PREMISE,
        response = when (lang) {
          ResponseLanguage.HINGLISH -> "Age negative nahi ho sakti — kisi insaan ya object ki age 0 ya usse zyada hoti hai. Please values dobara check karein."
          ResponseLanguage.HINDI_DEVANAGARI -> "आयु (age) ऋणात्मक (negative) नहीं हो सकती — यह 0 या उससे अधिक होनी चाहिए। कृपया मान जांच लें।"
          else -> "Age cannot be negative — a person or object's age must be 0 or greater. Please double-check the value in your question."
        },
        confidence = AnswerConfidence.HIGH_CONFIDENCE,
        reason = "Detected physically impossible negative age.",
      )
    }

    if (INVALID_PROBABILITY_REGEX.containsMatchIn(q)) {
      val negCheck = Regex("""probability\s+(?:is|=)\s*-\d""", RegexOption.IGNORE_CASE).containsMatchIn(q)
      val decimalOverOne = Regex("""probability\s+(?:is|=)\s*([1-9]\d*\.\d+|\d+\.\d+)""", RegexOption.IGNORE_CASE)
        .find(q)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { it > 1.0 } == true
      if (negCheck || decimalOverOne || q.contains("%")) {
        return CommonSenseResult(
          kind = CommonSenseKind.IMPOSSIBLE_PREMISE,
          response = when (lang) {
            ResponseLanguage.HINGLISH -> "Probability hamesha **0 se 1** (ya **0% se 100%**) ke beech hoti hai. 0 se kam ya 100% se zyada probability possible nahi hai."
            ResponseLanguage.HINDI_DEVANAGARI -> "प्रायिकता (probability) हमेशा **0 से 1** (या **0% से 100%**) के बीच होती है। इससे कम या अधिक मान संभव नहीं है।"
            else -> "A probability must always be between **0 and 1** (or **0% to 100%**). A probability below 0 or above 100% is mathematically impossible."
          },
          confidence = AnswerConfidence.HIGH_CONFIDENCE,
          reason = "Probability outside [0, 1] / [0%, 100%].",
        )
      }
    }

    if (IMPOSSIBLE_HOURS_REGEX.containsMatchIn(q)) {
      return CommonSenseResult(
        kind = CommonSenseKind.IMPOSSIBLE_PREMISE,
        response = when (lang) {
          ResponseLanguage.HINGLISH -> "Earth par ek din me sirf **24 hours** hote hain, isliye 24 ghante se zyada ek din me possible nahi hain."
          ResponseLanguage.HINDI_DEVANAGARI -> "पृथ्वी पर एक दिन में केवल **24 घंटे** होते हैं, इसलिए एक दिन में इससे अधिक घंटे संभव नहीं हैं।"
          else -> "A standard day on Earth has only **24 hours**, so having more than 24 hours in a single day is not possible."
        },
        confidence = AnswerConfidence.HIGH_CONFIDENCE,
        reason = "Detected impossible hours in one day.",
      )
    }

    // Impossible calendar dates like "February 30", "Feb 31", "April 31"
    val badMonthDay = Regex(
      """\b(?:(february|feb)\s+(30|31)|(april|apr|june|jun|september|sep|sept|november|nov)\s+31)\b""",
      RegexOption.IGNORE_CASE,
    ).find(q)
    if (badMonthDay != null) {
      val datePhrase = badMonthDay.value
      return CommonSenseResult(
        kind = CommonSenseKind.IMPOSSIBLE_PREMISE,
        response = when (lang) {
          ResponseLanguage.HINGLISH -> "**$datePhrase** calendar me exist nahi karta — February me maximum 28/29 din aur April/June/September/November me maximum 30 din hote hain."
          ResponseLanguage.HINDI_DEVANAGARI -> "**$datePhrase** कैलेंडर में संभव नहीं है — फरवरी में 28/29 दिन और अप्रैल/जून/सितंबर/नवंबर में अधिकतम 30 दिन होते हैं।"
          else -> "**$datePhrase** does not exist on the calendar (February has at most 28–29 days, and April, June, September, and November have 30 days)."
        },
        confidence = AnswerConfidence.HIGH_CONFIDENCE,
        reason = "Impossible calendar date ($datePhrase).",
      )
    }

    // Negative mass / distance / length contradiction
    val negPhysical = Regex("""\b(mass|distance|length|radius|height|width)\s+(?:of|=|is)\s*-\d+(?:\.\d+)?\b""", RegexOption.IGNORE_CASE).find(q)
    if (negPhysical != null) {
      return CommonSenseResult(
        kind = CommonSenseKind.IMPOSSIBLE_PREMISE,
        response = when (lang) {
          ResponseLanguage.HINGLISH -> "${negPhysical.groupValues[1].replaceFirstChar { it.uppercaseChar() }} negative nahi ho sakta — physical dimensions/mass hamesha 0 ya positive hote hain."
          ResponseLanguage.HINDI_DEVANAGARI -> "${negPhysical.groupValues[1]} ऋणात्मक नहीं हो सकता — कृपया मान जांचें।"
          else -> "A physical **${negPhysical.groupValues[1].lowercase()}** cannot be negative. Please provide a non-negative value."
        },
        confidence = AnswerConfidence.HIGH_CONFIDENCE,
        reason = "Negative physical magnitude detected.",
      )
    }

    // Boiling water to freeze it
    if (lower.contains("boil") && lower.contains("water") && lower.contains("freeze")) {
      return CommonSenseResult(
        kind = CommonSenseKind.IMPOSSIBLE_PREMISE,
        response = when (lang) {
          ResponseLanguage.HINGLISH -> "Nahi — paani boil karne se wo garam hokar steam banta hai. Ice jamane ke liye paani ko **0 °C (32 °F) ya usse neeche cool** karna padta hai."
          ResponseLanguage.HINDI_DEVANAGARI -> "नहीं — पानी उबालने से भाप बनता है। बर्फ जमाने के लिए पानी को **0 °C या उससे नीचे ठंडा** करना आवश्यक है।"
          else -> "No — boiling water heats it up (to 100 °C at sea level) and turns it into steam. To freeze water into ice, you need to **cool it to 0 °C (32 °F) or below**."
        },
        confidence = AnswerConfidence.HIGH_CONFIDENCE,
        reason = "Thermodynamic contradiction (boiling vs freezing).",
      )
    }

    // Walking 50+ km in a few minutes
    val walkMatch = Regex("""walk(?:ed)?\s+(\d+(?:\.\d+)?)\s*km\s+in\s+(\d+(?:\.\d+)?)\s*(minute|minutes|min|mins)\b""", RegexOption.IGNORE_CASE).find(lower)
    if (walkMatch != null) {
      val km = walkMatch.groupValues[1].toDoubleOrNull() ?: 0.0
      val mins = walkMatch.groupValues[2].toDoubleOrNull() ?: 1.0
      if (mins > 0.0) {
        val speedKmh = km / (mins / 60.0)
        if (speedKmh > 15.0) {
          val fmtSpeed = "%.1f".format(Locale.US, speedKmh)
          return CommonSenseResult(
            kind = CommonSenseKind.IMPOSSIBLE_PREMISE,
            response = when (lang) {
              ResponseLanguage.HINGLISH -> "Normal walking ke liye ye realistic nahi hai: **$km km in $mins minutes** ka matlab **$fmtSpeed km/h** speed hogi, jabki normal insaan 4–6 km/h se chalta hai."
              ResponseLanguage.HINDI_DEVANAGARI -> "सामान्य पैदल चलने के लिए यह व्यावहारिक नहीं है: **$km किमी / $mins मिनट** की गति **$fmtSpeed किमी/घंटा** होती है, जबकि सामान्य चाल 4–6 किमी/घंटा है।"
              else -> "That isn't physically realistic for normal walking: **$km km in $mins minutes** requires a speed of **$fmtSpeed km/h**, whereas average human walking speed is only about **4–6 km/h**."
            },
            confidence = AnswerConfidence.HIGH_CONFIDENCE,
            reason = "Speed sanity check failed (${speedKmh} km/h walking).",
          )
        }
      }
    }

    return null
  }

  private fun tryTransitiveLogic(q: String): CommonSenseResult? {
    TRANSITIVE_MATH_REGEX.find(q)?.let { m ->
      val a = m.groupValues[1].uppercase(Locale.ROOT)
      val c = m.groupValues[3].uppercase(Locale.ROOT)
      val qLeft = m.groupValues[4].uppercase(Locale.ROOT)
      val op = m.groupValues[5]
      val qRight = m.groupValues[6].uppercase(Locale.ROOT)
      val answer = when {
        qLeft == a && qRight == c && op == ">" -> "**Yes**, $a > $c is **true** (by transitivity: $a > ${m.groupValues[2].uppercase()} > $c)."
        qLeft == c && qRight == a && op == "<" -> "**Yes**, $c < $a is **true** (because $a > $c)."
        qLeft == c && qRight == a && op == ">" -> "**No**, $c > $a is **false** (since $a > ${m.groupValues[2].uppercase()} > $c, $c is actually smaller than $a)."
        qLeft == a && qRight == c && op == "<" -> "**No**, $a < $c is **false** (since $a > ${m.groupValues[2].uppercase()} > $c, $a is greater than $c)."
        else -> null
      }
      if (answer != null) {
        return CommonSenseResult(
          kind = CommonSenseKind.LOGIC_DEDUCTION,
          response = answer,
          confidence = AnswerConfidence.HIGH_CONFIDENCE,
          reason = "Verified by transitive order logic.",
        )
      }
    }

    TRANSITIVE_COMPARE_REGEX.find(q)?.let { m ->
      val first = m.groupValues[1]
      val rel = m.groupValues[2].lowercase(Locale.ROOT)
      val mid = m.groupValues[3]
      val last = m.groupValues[4]
      val ask = m.groupValues[5].lowercase(Locale.ROOT)
      val oppositeMap = mapOf(
        "taller" to "shortest", "shorter" to "tallest",
        "bigger" to "smallest", "smaller" to "biggest",
        "larger" to "smallest", "older" to "youngest",
        "younger" to "oldest", "heavier" to "lightest",
        "lighter" to "heaviest", "faster" to "slowest",
        "slower" to "fastest",
      )
      val sameSuperlative = mapOf(
        "taller" to "tallest", "shorter" to "shortest",
        "bigger" to "biggest", "smaller" to "smallest",
        "larger" to "largest", "older" to "oldest",
        "younger" to "youngest", "heavier" to "heaviest",
        "lighter" to "lightest", "faster" to "fastest",
        "slower" to "slowest",
      )
      val asksFirst = ask == rel || ask == sameSuperlative[rel]
      val asksLast = ask == oppositeMap[rel] || (rel in oppositeMap && ask.startsWith(oppositeMap[rel]!!.take(4)))
      val winner = when {
        asksFirst -> first
        asksLast -> last
        else -> return null
      }
      return CommonSenseResult(
        kind = CommonSenseKind.LOGIC_DEDUCTION,
        response = "**$winner** is the $ask.\n\n*Reasoning:* $first → $mid → $last (chain of \"$rel\").",
        confidence = AnswerConfidence.HIGH_CONFIDENCE,
        reason = "Verified by transitive comparison chain.",
      )
    }
    return null
  }

  private fun trySyllogism(q: String): CommonSenseResult? {
    SYLLOGISM_REGEX.find(q)?.let { m ->
      val groupPlural = m.groupValues[1].lowercase(Locale.ROOT)
      val category = m.groupValues[2].lowercase(Locale.ROOT)
      val subject = m.groupValues[3]
      val instanceType = m.groupValues[4].lowercase(Locale.ROOT)
      val askedCategory = m.groupValues[5].lowercase(Locale.ROOT)

      val matchesGroup = groupPlural == instanceType || groupPlural == "${instanceType}s" || instanceType == "${groupPlural}s"
      val matchesCat = category == askedCategory || category == "${askedCategory}s" || askedCategory == "${category}s"
      if (matchesGroup && matchesCat) {
        return CommonSenseResult(
          kind = CommonSenseKind.LOGIC_DEDUCTION,
          response = "**Yes**, $subject is a $askedCategory.\n\n*Reasoning:* All $groupPlural are $category, and $subject is a $instanceType — so $subject must also be a $askedCategory.",
          confidence = AnswerConfidence.HIGH_CONFIDENCE,
          reason = "Valid categorical syllogism (Barbara / modus ponens).",
        )
      }
    }

    // Negation syllogism: "No <group> are <category>. <Subject> is a <instance>. Is <Subject> a <askedCategory>?"
    val negMatch = Regex(
      """\bno\s+([a-z]+)\s+are\s+([a-z]+)[.,;\s]+([A-Za-z]+)\s+is\s+an?\s+([a-z]+)[.,;\s]+is\s+\3\s+an?\s+([a-z]+)\??""",
      RegexOption.IGNORE_CASE,
    ).find(q)
    if (negMatch != null) {
      val groupPlural = negMatch.groupValues[1].lowercase(Locale.ROOT)
      val category = negMatch.groupValues[2].lowercase(Locale.ROOT)
      val subject = negMatch.groupValues[3]
      val instanceType = negMatch.groupValues[4].lowercase(Locale.ROOT)
      val askedCategory = negMatch.groupValues[5].lowercase(Locale.ROOT)
      val matchesGroup = groupPlural == instanceType || groupPlural == "${instanceType}s" || instanceType == "${groupPlural}s"
      val matchesCat = category == askedCategory || category == "${askedCategory}s" || askedCategory == "${category}s"
      if (matchesGroup && matchesCat) {
        return CommonSenseResult(
          kind = CommonSenseKind.LOGIC_DEDUCTION,
          response = "**No**, $subject is **not** a $askedCategory.\n\n*Reasoning:* Since no $groupPlural are $category, and $subject is a $instanceType, $subject cannot be a $askedCategory.",
          confidence = AnswerConfidence.HIGH_CONFIDENCE,
          reason = "Valid negative categorical syllogism (Celarent).",
        )
      }
    }
    return null
  }

  private fun tryConditionalLogic(q: String): CommonSenseResult? {
    // Modus ponens: "If P, then Q. P happens. What happens / Does Q happen?"
    val mp = Regex(
      """^\s*if\s+([^,.?!]{4,60}),\s*(?:then\s+)?([^.?!]{4,60})[.;]\s+([^.?!]{4,60})[.;\s]+(?:does|will|is|what\s+happens)\b""",
      RegexOption.IGNORE_CASE,
    ).find(q) ?: return null
    val antecedent = mp.groupValues[1].trim().lowercase(Locale.ROOT)
    val consequent = mp.groupValues[2].trim()
    val premiseFact = mp.groupValues[3].trim().lowercase(Locale.ROOT)
    val antWords = antecedent.split(Regex("\\s+")).filter { it.length >= 3 }.toSet()
    val factWords = premiseFact.split(Regex("\\s+")).filter { it.length >= 3 }.toSet()
    if (antWords.isEmpty()) return null
    val overlap = antWords.intersect(factWords).size.toDouble() / antWords.size
    val negated = premiseFact.contains("not ") || premiseFact.contains("doesn't ") || premiseFact.contains("didn't ")
    if (!negated && overlap >= 0.75) {
      return CommonSenseResult(
        kind = CommonSenseKind.LOGIC_DEDUCTION,
        response = "**Yes — $consequent.**\n\n*Reasoning (Modus Ponens):* Given `If $antecedent, then $consequent`, and `$premiseFact` holds true, the result **$consequent** follows logically.",
        confidence = AnswerConfidence.HIGH_CONFIDENCE,
        reason = "Verified by modus ponens conditional inference.",
      )
    }
    return null
  }

  private fun tryDayShift(q: String): CommonSenseResult? {
    val m = DAY_SHIFT_REGEX.find(q) ?: return null
    val startName = m.groupValues[1].lowercase(Locale.ROOT)
    val offset = m.groupValues[2].toIntOrNull() ?: return null
    val idx = DAYS_OF_WEEK.indexOf(startName)
    if (idx < 0) return null
    val targetIdx = (idx + (offset % 7)) % 7
    val targetDay = DAYS_OF_WEEK[targetIdx].replaceFirstChar { it.uppercaseChar() }
    val startDisplay = startName.replaceFirstChar { it.uppercaseChar() }
    return CommonSenseResult(
      kind = CommonSenseKind.LOGIC_DEDUCTION,
      response = "It will be **$targetDay**.\n\n*Verification:* $offset mod 7 = ${offset % 7}; moving ${offset % 7} day(s) forward from $startDisplay gives **$targetDay**.",
      confidence = AnswerConfidence.HIGH_CONFIDENCE,
      reason = "Verified by modular 7-day calendar arithmetic.",
    )
  }

  private fun tryEverydayCommonSense(lower: String, lang: ResponseLanguage): CommonSenseResult? {
    if (lower.contains("program") || lower.contains("code") || lower.contains("equation") || lower.contains("essay")) {
      return null
    }
    val isHi = lang == ResponseLanguage.HINGLISH || lang == ResponseLanguage.HINDI_DEVANAGARI
    val reply: String? = when {
      (lower.contains("rain") || lower.contains("barish")) && lower.contains("umbrella") ->
        if (isHi) "**Haan**, agar baahar baarish ho rahi hai to **umbrella (chhata)** le jaana chahiye — isse aap bheegne se bache rahenge."
        else "**Yes**, taking an umbrella when it is raining will help keep you dry and protect you from getting wet."
      (lower.contains("electrical fire") || (lower.contains("electric") && lower.contains("fire"))) && lower.contains("water") ->
        if (isHi) "**Nahi — electrical fire par kabhi paani mat daaliye!** Paani electricity conduct karta hai jisse current lag sakta hai. Power switch off karein aur **CO₂ / Class C dry powder extinguisher** use karein."
        else "**No — never pour water on an electrical fire.** Water conducts electricity and can cause severe electric shock or spread the hazard. If it's safe, turn off the power source and use a **Class C / CO₂ / dry-chemical fire extinguisher**, or call emergency services."
      (lower.contains("oil fire") || lower.contains("grease fire")) && lower.contains("water") ->
        if (isHi) "**Nahi — tel (oil/grease) ki aag par paani bilkul na daalein.** Isse aag aur tez bhadakti hai. Gas/heat band karein aur metal ke dhakkan se dhak dein."
        else "**No — never pour water on a grease or oil fire.** Water causes burning oil to splash and flare up violently. Turn off the heat and smother it carefully with a metal lid, baking soda, or a fire extinguisher."
      (lower.contains("wet") || lower.contains("water")) && (lower.contains("phone") || lower.contains("laptop") || lower.contains("charger")) &&
        (lower.contains("charge") || lower.contains("plug")) ->
        if (isHi) "**Nahi — geele phone ya laptop ko charge par bilkul mat lagaiye.** Turant band karein, ponch kar poori tarah sookhne dein warna short-circuit ya shock lag sakta hai."
        else "**No — do not plug in or charge a wet phone or laptop.** Turn it off immediately, unplug it, gently wipe it dry, and let it air-dry completely before powering it on to avoid short circuits or electric shock."
      (lower.contains("battery") || lower.contains("phone")) && (lower.contains("0%") || lower.contains("dead") || lower.contains("completely drained")) &&
        (lower.contains("work") || lower.contains("turn on") || lower.contains("use")) && !lower.contains("replace") ->
        if (isHi) "Nahi — 0% dead battery wala device bina **charge kiye** ya power source ke on nahi ho sakta."
        else "No — a device with a completely drained (0%) battery cannot turn on or work normally until you **charge it** or connect it to a power source."
      lower.contains("expired") && (lower.contains("milk") || lower.contains("food") || lower.contains("medicine")) &&
        (lower.contains("eat") || lower.contains("drink") || lower.contains("take") || lower.contains("safe")) ->
        if (isHi) "**Expired khana, doodh, ya dawai lena safe nahi hota** — isse health problem ho sakti hai ya dawai ka asar khatam ho sakta hai."
        else "It's **safer not to consume expired food, milk, or medicine** — especially dairy or medication, which can spoil or lose effectiveness and make you sick."
      (lower.contains("freezing") || lower.contains("very cold") || lower.contains("snowing")) &&
        (lower.contains("jacket") || lower.contains("coat") || lower.contains("sweater") || lower.contains("warm clothes")) ->
        if (isHi) "**Haan**, thand me jacket ya garam kapde pehenne se body heat bachi rehti hai aur aap safe rehte hain."
        else "**Yes**, wearing a jacket or warm layers in freezing/cold weather helps retain body heat and keeps you comfortable and safe."
      (lower.contains("thirsty") || lower.contains("dehydrated")) && lower.contains("what should i") ->
        if (isHi) "Saaf **paani** (ya ORS/electrolyte) piyein aur thandi jagah aaram karein."
        else "Drink clean **water** (or an oral rehydration drink if heavily dehydrated), rest in a cool place, and avoid too much caffeine or sugary soda."
      else -> null
    }
    return reply?.let {
      CommonSenseResult(
        kind = CommonSenseKind.DIRECT_ANSWER,
        response = it,
        confidence = AnswerConfidence.HIGH_CONFIDENCE,
        reason = "Everyday cause-and-effect / practical safety reasoning.",
      )
    }
  }

  private fun noneResult(): CommonSenseResult = CommonSenseResult(
    kind = CommonSenseKind.NONE,
    response = "",
    confidence = AnswerConfidence.PARTIAL_CONFIDENCE,
    reason = "",
  )
}
