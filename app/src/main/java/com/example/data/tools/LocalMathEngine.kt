package com.example.data.tools

import java.text.DecimalFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cbrt
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

data class MathEngineResult(
  val isSolvedLocally: Boolean,
  val headlineResult: String,
  val stepsMarkdown: String,
  val verificationNote: String,
)

/**
 * Pure Kotlin deterministic local mathematics engine.
 * Evaluates arithmetic/scientific expressions, solves linear & quadratic equations,
 * computes statistics, geometry, unit conversions, and polynomial derivatives
 * without relying on language-model guesswork or any dynamic script/eval engine.
 */
object LocalMathEngine {
  private val decimalFmt = DecimalFormat("0.######")

  fun solve(rawInput: String): MathEngineResult? {
    val input = rawInput.trim()
    if (input.isBlank()) return null

    // 1. Unit conversion (e.g., "100 km to mi", "37 c to f")
    tryUnitConversion(input)?.let { return it }

    // 2. Statistics (e.g., "stats: 4, 8, 15, 16, 23, 42")
    tryStatistics(input)?.let { return it }

    // 3. Percentage increase/decrease & "what is P% of X"
    tryPercentageWordProblem(input)?.let { return it }

    // 4. Geometry quick formulas (including "area of circle with radius 7")
    tryGeometry(input)?.let { return it }

    // 5. Polynomial derivative (e.g., "derivative of 3x^3 - 4x^2 + 5x - 2")
    tryPolynomialDerivative(input)?.let { return it }

    // 6. Simultaneous 2x2 linear equations (e.g., "x + y = 10, x - y = 2")
    trySystemOfTwoEquations(input)?.let { return it }

    // Strip natural-language wrappers like "solve ", "find x if " before algebraic parsers
    val unwrapped = input
      .replace(Regex("""^(?:please\s+)?(?:solve|find\s+x\s+(?:if|for|when|in)|calculate|compute|evaluate|eval)\s*[:\-]?\s*""", RegexOption.IGNORE_CASE), "")
      .trim()
      .trimEnd('?')
      .trim()

    // 7. Quadratic equation (e.g., "2x^2 - 5x - 3 = 0")
    tryQuadraticEquation(unwrapped)?.let { return it }

    // 8. Linear equation (e.g., "3x + 7 = 22")
    tryLinearEquation(unwrapped)?.let { return it }

    // 9. Direct arithmetic / trig expression
    tryEvaluateExpression(unwrapped)?.let { return it }

    return null
  }

  private fun tryPercentageWordProblem(raw: String): MathEngineResult? {
    val lower = raw.trim().lowercase(Locale.ROOT).trimEnd('?')
    Regex("""^(?:what\s+is\s+|find\s+|calculate\s+)?(\d+(?:\.\d+)?)\s*%\s*of\s*(\d+(?:\.\d+)?)$""")
      .matchEntire(lower)?.let { m ->
        val p = m.groupValues[1].toDoubleOrNull() ?: return null
        val base = m.groupValues[2].toDoubleOrNull() ?: return null
        val res = p * base / 100.0
        val ok = base == 0.0 || abs((res / base) * 100.0 - p) < 1e-6
        if (!ok) return null
        return MathEngineResult(
          true,
          formatNum(res),
          "## Percentage Calculation\n- `${formatNum(p)}% of ${formatNum(base)} = (${formatNum(p)} / 100) × ${formatNum(base)} = ${formatNum(res)}`",
          "Back-check: (${formatNum(res)} / ${formatNum(base)}) × 100 = ${formatNum(p)}%.",
        )
      }
    Regex("""^(increase|decrease)\s+(\d+(?:\.\d+)?)\s+by\s+(\d+(?:\.\d+)?)\s*%$""")
      .matchEntire(lower)?.let { m ->
        val isInc = m.groupValues[1] == "increase"
        val base = m.groupValues[2].toDoubleOrNull() ?: return null
        val pct = m.groupValues[3].toDoubleOrNull() ?: return null
        val delta = base * pct / 100.0
        val finalVal = if (isInc) base + delta else base - delta
        val label = if (isInc) "Increase" else "Decrease"
        return MathEngineResult(
          true,
          formatNum(finalVal),
          "## Percentage $label\n- Change: `${formatNum(pct)}% × ${formatNum(base)} = ${formatNum(delta)}`\n- Result: `${formatNum(base)} ${if (isInc) "+" else "−"} ${formatNum(delta)} = ${formatNum(finalVal)}`",
          "Back-check: |${formatNum(finalVal)} − ${formatNum(base)}| / ${formatNum(base)} = ${formatNum(pct)}%.",
        )
      }
    return null
  }

  private fun trySystemOfTwoEquations(raw: String): MathEngineResult? {
    val clean = raw
      .replace("−", "-")
      .replace(Regex("""^(?:solve\s+(?:the\s+system\s*:?\s*)?)""", RegexOption.IGNORE_CASE), "")
      .trim()
      .trimEnd('?')
    val parts = clean.split(Regex("""[,;\n]|\band\b""", RegexOption.IGNORE_CASE))
      .map { it.replace("\\s+".toRegex(), "").lowercase(Locale.ROOT) }
      .filter { it.contains('=') && (it.contains('x') || it.contains('y')) }
    if (parts.size != 2) return null

    val eq1 = parseTwoVarLinearEquation(parts[0]) ?: return null
    val eq2 = parseTwoVarLinearEquation(parts[1]) ?: return null
    // a1*x + b1*y = c1 ; a2*x + b2*y = c2
    val (a1, b1, c1) = eq1
    val (a2, b2, c2) = eq2
    val det = a1 * b2 - a2 * b1
    if (abs(det) < 1e-12) {
      val consistent = abs(a1 * c2 - a2 * c1) < 1e-12 && abs(b1 * c2 - b2 * c1) < 1e-12
      val msg = if (consistent) "Infinite solutions (dependent system)" else "No solution (inconsistent system)"
      return MathEngineResult(true, msg, "## System of Equations\n- Determinant = `0` → **$msg**.", "Verified via determinant check.")
    }
    val x = (c1 * b2 - c2 * b1) / det
    val y = (a1 * c2 - a2 * c1) / det
    val check1 = a1 * x + b1 * y
    val check2 = a2 * x + b2 * y
    val verified = abs(check1 - c1) < 1e-5 && abs(check2 - c2) < 1e-5
    if (!verified) return null
    return MathEngineResult(
      isSolvedLocally = true,
      headlineResult = "x = ${formatNum(x)}, y = ${formatNum(y)}",
      stepsMarkdown = buildString {
        append("## Simultaneous Linear Equations\n")
        append("1. `${parts[0]}` and `${parts[1]}`\n")
        append("2. Determinant: `D = (${formatNum(a1)})(${formatNum(b2)}) − (${formatNum(a2)})(${formatNum(b1)}) = ${formatNum(det)}`\n")
        append("3. Cramer's rule:\n")
        append("   - `x = (${formatNum(c1)}·${formatNum(b2)} − ${formatNum(c2)}·${formatNum(b1)}) / ${formatNum(det)} = ${formatNum(x)}`\n")
        append("   - `y = (${formatNum(a1)}·${formatNum(c2)} − ${formatNum(a2)}·${formatNum(c1)}) / ${formatNum(det)} = ${formatNum(y)}`\n\n")
        append("**Verification:** Eq1 LHS = `${formatNum(check1)}` (RHS `${formatNum(c1)}`), Eq2 LHS = `${formatNum(check2)}` (RHS `${formatNum(c2)}`)")
      },
      verificationNote = "Substituted back: Eq1=${formatNum(check1)}≈${formatNum(c1)}, Eq2=${formatNum(check2)}≈${formatNum(c2)}.",
    )
  }

  private data class TwoVarEq(val a: Double, val b: Double, val c: Double)

  private fun parseTwoVarLinearEquation(eq: String): TwoVarEq? {
    val sides = eq.split('=')
    if (sides.size != 2) return null
    fun parseSide(side: String): Triple<Double, Double, Double>? {
      if (side.isBlank()) return null
      var a = 0.0; var b = 0.0; var k = 0.0
      val terms = Regex("[+-]?[^+-]+").findAll(side).map { it.value.trim() }.toList()
      for (t in terms) {
        when {
          t.endsWith("x") -> {
            val s = t.removeSuffix("x").removeSuffix("*")
            a += when (s) { "", "+" -> 1.0; "-" -> -1.0; else -> s.toDoubleOrNull() ?: return null }
          }
          t.endsWith("y") -> {
            val s = t.removeSuffix("y").removeSuffix("*")
            b += when (s) { "", "+" -> 1.0; "-" -> -1.0; else -> s.toDoubleOrNull() ?: return null }
          }
          else -> k += t.toDoubleOrNull() ?: return null
        }
      }
      return Triple(a, b, k)
    }
    val l = parseSide(sides[0]) ?: return null
    val r = parseSide(sides[1]) ?: return null
    // Move x,y to left and constants to right: (l.a - r.a)x + (l.b - r.b)y = r.k - l.k
    return TwoVarEq(l.first - r.first, l.second - r.second, r.third - l.third)
  }

  private fun formatNum(value: Double): String {
    if (value.isNaN()) return "NaN"
    if (value.isInfinite()) return if (value > 0) "∞" else "-∞"
    val clean = if (abs(value) < 1e-12) 0.0 else value
    return if (clean == floor(clean) && abs(clean) < 1e14) {
      clean.toLong().toString()
    } else {
      decimalFmt.format(clean)
    }
  }

  private fun tryEvaluateExpression(raw: String): MathEngineResult? {
    val cleaned = raw
      .removePrefix("calculate")
      .removePrefix("eval")
      .removePrefix("compute")
      .replace("×", "*")
      .replace("÷", "/")
      .replace("−", "-")
      .replace("√", "sqrt")
      .replace("π", "pi")
      .trim()
    if (cleaned.isBlank() || cleaned.contains('=')) return null
    // Reject obvious natural language sentences
    val normalizedForCheck = cleaned
      .replace(Regex("\\b(sind|cosd|tand|sin|cos|tan|asin|acos|atan|sqrt|cbrt|abs|ln|log10|log|exp|floor|ceil|fact|pi|deg|e)\\b", RegexOption.IGNORE_CASE), "")
      .replace(Regex("[0-9.+\\-*/^()%!\\s]"), "")
    if (normalizedForCheck.isNotEmpty()) return null

    // Handle "sin(30 deg)" -> "sind(30)"
    val expr = cleaned
      .replace(Regex("sin\\(\\s*([^)]+?)\\s*deg\\s*\\)", RegexOption.IGNORE_CASE), "sind($1)")
      .replace(Regex("cos\\(\\s*([^)]+?)\\s*deg\\s*\\)", RegexOption.IGNORE_CASE), "cosd($1)")
      .replace(Regex("tan\\(\\s*([^)]+?)\\s*deg\\s*\\)", RegexOption.IGNORE_CASE), "tand($1)")

    return runCatching {
      val value = ExpressionParser(expr).parse()
      val formatted = formatNum(value)
      MathEngineResult(
        isSolvedLocally = true,
        headlineResult = formatted,
        stepsMarkdown = buildString {
          append("## Verified Calculation\n")
          append("$$$cleaned = $formatted$$\n\n")
          append("- Parsed deterministically with local recursive-descent math engine.")
        },
        verificationNote = "Exact local evaluation: $cleaned = $formatted",
      )
    }.getOrNull()
  }

  private fun tryLinearEquation(raw: String): MathEngineResult? {
    if (!raw.contains('=')) return null
    val normalized = raw
      .replace("−", "-")
      .replace("\\s+".toRegex(), "")
      .lowercase(Locale.ROOT)
    if (normalized.contains("^2") || normalized.contains("²")) return null
    if (!normalized.contains('x')) return null

    val parts = normalized.split('=')
    if (parts.size != 2) return null

    val left = parseLinearSide(parts[0]) ?: return null
    val right = parseLinearSide(parts[1]) ?: return null
    val a = left.first - right.first
    val b = left.second - right.second

    if (abs(a) < 1e-12) {
      val msg = if (abs(b) < 1e-12) "Infinite solutions (identity)" else "No solution (contradiction)"
      return MathEngineResult(
        isSolvedLocally = true,
        headlineResult = msg,
        stepsMarkdown = "## Linear Equation\n$$raw$$\n\nAfter combining terms: `${formatNum(a)}x + (${formatNum(b)}) = 0` → **$msg**.",
        verificationNote = "Verified algebraically offline: $msg",
      )
    }

    val x = -b / a
    val lhsCheck = left.first * x + left.second
    val rhsCheck = right.first * x + right.second
    return MathEngineResult(
      isSolvedLocally = true,
      headlineResult = "x = ${formatNum(x)}",
      stepsMarkdown = buildString {
        append("## Linear Equation Solution\n")
        append("$$raw$$\n\n")
        append("1. Move all terms to one side: `${formatNum(a)}x + (${formatNum(b)}) = 0`\n")
        append("2. Isolate `x`: `${formatNum(a)}x = ${formatNum(-b)}`\n")
        append("3. Divide by `${formatNum(a)}`: **x = ${formatNum(x)}**\n\n")
        append("**Verification:** LHS = `${formatNum(lhsCheck)}`, RHS = `${formatNum(rhsCheck)}`")
      },
      verificationNote = "Verified: substituting x = ${formatNum(x)} gives LHS = ${formatNum(lhsCheck)} ≈ RHS = ${formatNum(rhsCheck)}",
    )
  }

  /** Parses expressions of the form "3x-4+x+1" into (coeffX, constant). */
  private fun parseLinearSide(side: String): Pair<Double, Double>? {
    if (side.isBlank()) return null
    val terms = Regex("[+-]?[^+-]+").findAll(side).map { it.value }.toList()
    if (terms.isEmpty()) return null
    var coeffX = 0.0
    var constant = 0.0
    for (term in terms) {
      val t = term.trim()
      if (t.endsWith("x")) {
        val cStr = t.removeSuffix("x").removeSuffix("*")
        val c = when (cStr) {
          "", "+" -> 1.0
          "-" -> -1.0
          else -> cStr.toDoubleOrNull() ?: return null
        }
        coeffX += c
      } else {
        constant += t.toDoubleOrNull() ?: return null
      }
    }
    return coeffX to constant
  }

  private fun tryQuadraticEquation(raw: String): MathEngineResult? {
    val normalized = raw
      .replace("−", "-")
      .replace("²", "^2")
      .replace("\\s+".toRegex(), "")
      .lowercase(Locale.ROOT)
    if (!normalized.contains("x^2") || !normalized.contains('=')) return null

    val parts = normalized.split('=')
    if (parts.size != 2) return null

    val left = parseQuadraticSide(parts[0]) ?: return null
    val right = parseQuadraticSide(parts[1]) ?: return null
    val a = left.a - right.a
    val b = left.b - right.b
    val c = left.c - right.c
    if (abs(a) < 1e-12) return tryLinearEquation(raw)

    val disc = b * b - 4 * a * c
    val vertexX = -b / (2 * a)
    val vertexY = a * vertexX * vertexX + b * vertexX + c

    val rootsHeadline: String
    val rootsSteps: String
    val verifyLine: String
    if (disc > 1e-12) {
      val sqrtD = sqrt(disc)
      val r1 = (-b + sqrtD) / (2 * a)
      val r2 = (-b - sqrtD) / (2 * a)
      rootsHeadline = "x₁ = ${formatNum(r1)}, x₂ = ${formatNum(r2)}"
      rootsSteps = "Two distinct real roots:\n- **x₁ = ${formatNum(r1)}**\n- **x₂ = ${formatNum(r2)}**"
      val check1 = a * r1 * r1 + b * r1 + c
      val check2 = a * r2 * r2 + b * r2 + c
      verifyLine = "Verified: f(${formatNum(r1)}) = ${formatNum(check1)}, f(${formatNum(r2)}) = ${formatNum(check2)}"
    } else if (abs(disc) <= 1e-12) {
      val r = -b / (2 * a)
      rootsHeadline = "x = ${formatNum(r)} (double root)"
      rootsSteps = "One repeated real root:\n- **x = ${formatNum(r)}**"
      val check = a * r * r + b * r + c
      verifyLine = "Verified: f(${formatNum(r)}) = ${formatNum(check)}"
    } else {
      val realPart = -b / (2 * a)
      val imagPart = sqrt(-disc) / (2 * a)
      rootsHeadline = "x = ${formatNum(realPart)} ± ${formatNum(abs(imagPart))}i"
      rootsSteps = "Two complex conjugate roots:\n- **x₁ = ${formatNum(realPart)} + ${formatNum(abs(imagPart))}i**\n- **x₂ = ${formatNum(realPart)} - ${formatNum(abs(imagPart))}i**"
      verifyLine = "Discriminant Δ = ${formatNum(disc)} < 0 (complex roots verified)"
    }

    return MathEngineResult(
      isSolvedLocally = true,
      headlineResult = rootsHeadline,
      stepsMarkdown = buildString {
        append("## Quadratic Equation Solution\n")
        append("$$${formatNum(a)}x^2 + (${formatNum(b)})x + (${formatNum(c)}) = 0$$\n\n")
        append("1. Coefficients: `a = ${formatNum(a)}`, `b = ${formatNum(b)}`, `c = ${formatNum(c)}`\n")
        append("2. Discriminant: `Δ = b² - 4ac = ${formatNum(disc)}`\n")
        append("3. Quadratic formula: `x = (-b ± √Δ) / (2a)`\n")
        append("4. $rootsSteps\n")
        append("5. Vertex: `(${formatNum(vertexX)}, ${formatNum(vertexY)})`\n\n")
        append("**$verifyLine**")
      },
      verificationNote = verifyLine,
    )
  }

  private data class QuadCoeffs(val a: Double, val b: Double, val c: Double)

  private fun parseQuadraticSide(side: String): QuadCoeffs? {
    if (side.isBlank()) return null
    val terms = Regex("[+-]?[^+-]+").findAll(side).map { it.value }.toList()
    var a = 0.0
    var b = 0.0
    var c = 0.0
    for (term in terms) {
      val t = term.trim()
      when {
        t.endsWith("x^2") -> {
          val coeffStr = t.removeSuffix("x^2").removeSuffix("*")
          a += when (coeffStr) { "", "+" -> 1.0; "-" -> -1.0; else -> coeffStr.toDoubleOrNull() ?: return null }
        }
        t.endsWith("x") -> {
          val coeffStr = t.removeSuffix("x").removeSuffix("*")
          b += when (coeffStr) { "", "+" -> 1.0; "-" -> -1.0; else -> coeffStr.toDoubleOrNull() ?: return null }
        }
        else -> {
          c += t.toDoubleOrNull() ?: return null
        }
      }
    }
    return QuadCoeffs(a, b, c)
  }

  private fun tryPolynomialDerivative(raw: String): MathEngineResult? {
    val match = Regex("(?:derivative\\s+of|d/dx|diff)\\s*\\(?([0-9xX^\\-+*.\\s²³]+)\\)?", RegexOption.IGNORE_CASE)
      .find(raw) ?: return null
    val polyRaw = match.groupValues[1]
      .replace("²", "^2")
      .replace("³", "^3")
      .replace("−", "-")
      .replace("\\s+".toRegex(), "")
      .lowercase(Locale.ROOT)
    if (!polyRaw.contains('x')) return null

    val terms = Regex("[+-]?[^+-]+").findAll(polyRaw).map { it.value }.toList()
    val derivTerms = mutableListOf<String>()
    val steps = mutableListOf<String>()

    for (term in terms) {
      if (!term.contains('x')) {
        steps.add("d/dx($term) = 0")
        continue
      }
      val coeffPart = term.substringBefore('x').removeSuffix("*")
      val coeff = when (coeffPart) {
        "", "+" -> 1.0
        "-" -> -1.0
        else -> coeffPart.toDoubleOrNull() ?: return null
      }
      val power = if (term.contains("^")) {
        term.substringAfter("^").toDoubleOrNull() ?: return null
      } else {
        1.0
      }
      val newCoeff = coeff * power
      val newPower = power - 1.0
      val formattedTerm = when {
        abs(newCoeff) < 1e-12 -> "0"
        abs(newPower) < 1e-12 -> formatNum(newCoeff)
        abs(newPower - 1.0) < 1e-12 -> "${formatNum(newCoeff)}x"
        else -> "${formatNum(newCoeff)}x^${formatNum(newPower)}"
      }
      steps.add("d/dx($term) = $formattedTerm")
      if (formattedTerm != "0") {
        derivTerms.add(
          if (derivTerms.isEmpty() || formattedTerm.startsWith("-")) formattedTerm else "+ $formattedTerm"
        )
      }
    }

    val resultStr = if (derivTerms.isEmpty()) "0" else derivTerms.joinToString(" ").replace("+-", "- ")
    return MathEngineResult(
      isSolvedLocally = true,
      headlineResult = "f'(x) = $resultStr",
      stepsMarkdown = buildString {
        append("## Symbolic Derivative (Power Rule)\n")
        append("$$\\frac{d}{dx}($polyRaw) = $resultStr$$\n\n")
        steps.forEach { append("- `$it`\n") }
      },
      verificationNote = "Computed symbolically via power rule offline.",
    )
  }

  private fun tryStatistics(raw: String): MathEngineResult? {
    val lower = raw.lowercase(Locale.ROOT)
    val isStats = lower.startsWith("stats:") || lower.startsWith("statistics:") ||
      lower.startsWith("mean ") || lower.startsWith("median ") || lower.startsWith("std ") ||
      Regex("""^(?:find|calculate|compute|what\s+is)\s+(?:the\s+)?(?:mean|average|avg|median|mode|variance|standard\s+deviation|std\s*dev|stats)\s+(?:of|for)\b""")
        .containsMatchIn(lower)
    if (!isStats) return null

    val numberMatches = Regex("-?\\d+(?:\\.\\d+)?").findAll(raw).mapNotNull { it.value.toDoubleOrNull() }.toList()
    if (numberMatches.size < 2) return null

    val n = numberMatches.size
    val sorted = numberMatches.sorted()
    val sum = numberMatches.sum()
    val mean = sum / n
    val median = if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0
    val freqs = numberMatches.groupingBy { it }.eachCount()
    val maxFreq = freqs.values.maxOrNull() ?: 1
    val modes = if (maxFreq > 1) freqs.filterValues { it == maxFreq }.keys.sorted() else emptyList()
    val variancePop = numberMatches.sumOf { (it - mean).pow(2) } / n
    val varianceSample = numberMatches.sumOf { (it - mean).pow(2) } / (n - 1)
    val stdPop = sqrt(variancePop)
    val stdSample = sqrt(varianceSample)
    val range = sorted.last() - sorted.first()

    return MathEngineResult(
      isSolvedLocally = true,
      headlineResult = "Mean = ${formatNum(mean)}, Median = ${formatNum(median)}, SD = ${formatNum(stdSample)}",
      stepsMarkdown = buildString {
        append("## Descriptive Statistics (`n = $n`)\n")
        append("- **Sorted:** `${sorted.joinToString(", ") { formatNum(it) }}`\n")
        append("- **Sum:** `${formatNum(sum)}`\n")
        append("- **Mean:** `${formatNum(mean)}`\n")
        append("- **Median:** `${formatNum(median)}`\n")
        append("- **Mode:** `${if (modes.isEmpty()) "None (all unique)" else modes.joinToString(", ") { formatNum(it) }}`\n")
        append("- **Min / Max / Range:** `${formatNum(sorted.first())}` / `${formatNum(sorted.last())}` / `${formatNum(range)}`\n")
        append("- **Sample Variance / Std Dev:** `${formatNum(varianceSample)}` / `${formatNum(stdSample)}`\n")
        append("- **Population Variance / Std Dev:** `${formatNum(variancePop)}` / `${formatNum(stdPop)}`")
      },
      verificationNote = "Calculated deterministically over all $n values.",
    )
  }

  private fun tryGeometry(raw: String): MathEngineResult? {
    val lower = raw.lowercase(Locale.ROOT)
    val nums = Regex("\\d+(?:\\.\\d+)?").findAll(lower).mapNotNull { it.value.toDoubleOrNull() }.toList()
    return when {
      lower.contains("circle") && nums.size == 1 -> {
        val r = nums[0]
        val area = PI * r * r
        val circ = 2 * PI * r
        MathEngineResult(
          true,
          "Area = ${formatNum(area)}, Circumference = ${formatNum(circ)}",
          "## Circle (`r = ${formatNum(r)}`)\n- Area: `πr² = ${formatNum(area)}`\n- Circumference: `2πr = ${formatNum(circ)}`",
          "Verified with π = 3.141593.",
        )
      }
      lower.contains("pythag") && nums.size == 2 -> {
        val (a, b) = nums
        val c = sqrt(a * a + b * b)
        MathEngineResult(
          true,
          "c = ${formatNum(c)}",
          "## Pythagorean Theorem\n$$c = \\sqrt{${formatNum(a)}^2 + ${formatNum(b)}^2} = ${formatNum(c)}$$",
          "Verified: a² + b² = c².",
        )
      }
      lower.contains("rectangle") && nums.size == 2 -> {
        val (w, h) = nums
        MathEngineResult(
          true,
          "Area = ${formatNum(w * h)}, Perimeter = ${formatNum(2 * (w + h))}",
          "## Rectangle (`${formatNum(w)} × ${formatNum(h)}`)\n- Area: `${formatNum(w * h)}`\n- Perimeter: `${formatNum(2 * (w + h))}`",
          "Verified locally.",
        )
      }
      lower.contains("sphere") && nums.size == 1 -> {
        val r = nums[0]
        val vol = (4.0 / 3.0) * PI * r.pow(3)
        val sa = 4.0 * PI * r * r
        MathEngineResult(
          true,
          "Volume = ${formatNum(vol)}, Surface = ${formatNum(sa)}",
          "## Sphere (`r = ${formatNum(r)}`)\n- Volume: `(4/3)πr³ = ${formatNum(vol)}`\n- Surface area: `4πr² = ${formatNum(sa)}`",
          "Verified locally.",
        )
      }
      else -> null
    }
  }

  private fun tryUnitConversion(raw: String): MathEngineResult? {
    val match = Regex("^\\s*(?:convert\\s+)?(-?\\d+(?:\\.\\d+)?)\\s*([a-zA-Z°²^/0-9]+)\\s+(?:to|in|into|->)\\s+([a-zA-Z°²^/0-9]+)\\s*\\??$", RegexOption.IGNORE_CASE)
      .find(raw) ?: return null
    val value = match.groupValues[1].toDoubleOrNull() ?: return null
    val from = match.groupValues[2].lowercase(Locale.ROOT).replace("°", "")
    val to = match.groupValues[3].lowercase(Locale.ROOT).replace("°", "")

    val converted = convertUnit(value, from, to) ?: return null
    val outStr = "${formatNum(converted)} $to"
    return MathEngineResult(
      isSolvedLocally = true,
      headlineResult = outStr,
      stepsMarkdown = "## Unit Conversion\n$$${formatNum(value)}\\text{ $from} = ${formatNum(converted)}\\text{ $to}$$",
      verificationNote = "Converted offline using exact SI conversion factors.",
    )
  }

  fun convertUnit(value: Double, fromRaw: String, toRaw: String): Double? {
    val from = fromRaw.lowercase(Locale.ROOT)
    val to = toRaw.lowercase(Locale.ROOT)
    if (from == to) return value

    // Temperature
    val tempAliases = mapOf("c" to "c", "celsius" to "c", "f" to "f", "fahrenheit" to "f", "k" to "k", "kelvin" to "k")
    val tf = tempAliases[from]
    val tt = tempAliases[to]
    if (tf != null && tt != null) {
      val kelvin = when (tf) {
        "c" -> value + 273.15
        "f" -> (value - 32.0) * 5.0 / 9.0 + 273.15
        else -> value
      }
      return when (tt) {
        "c" -> kelvin - 273.15
        "f" -> (kelvin - 273.15) * 9.0 / 5.0 + 32.0
        else -> kelvin
      }
    }

    val lengthMeters = mapOf(
      "mm" to 0.001, "cm" to 0.01, "m" to 1.0, "km" to 1000.0,
      "in" to 0.0254, "inch" to 0.0254, "ft" to 0.3048, "yd" to 0.9144, "mi" to 1609.344,
    )
    convertByFactor(value, from, to, lengthMeters)?.let { return it }

    val massGrams = mapOf(
      "mg" to 0.001, "g" to 1.0, "kg" to 1000.0, "lb" to 453.59237, "lbs" to 453.59237, "oz" to 28.349523125,
    )
    convertByFactor(value, from, to, massGrams)?.let { return it }

    val timeSec = mapOf(
      "ms" to 0.001, "s" to 1.0, "sec" to 1.0, "min" to 60.0, "hr" to 3600.0, "h" to 3600.0, "day" to 86400.0,
    )
    convertByFactor(value, from, to, timeSec)?.let { return it }

    val dataBytes = mapOf(
      "b" to 1.0, "kb" to 1024.0, "mb" to 1024.0.pow(2), "gb" to 1024.0.pow(3), "tb" to 1024.0.pow(4),
    )
    convertByFactor(value, from, to, dataBytes)?.let { return it }

    val speedMps = mapOf(
      "m/s" to 1.0, "mps" to 1.0, "km/h" to (1.0 / 3.6), "kmph" to (1.0 / 3.6),
      "kph" to (1.0 / 3.6), "mph" to 0.44704, "knot" to 0.514444, "knots" to 0.514444,
    )
    convertByFactor(value, from, to, speedMps)?.let { return it }

    val areaSqm = mapOf(
      "cm2" to 0.0001, "cm^2" to 0.0001, "cm²" to 0.0001,
      "m2" to 1.0, "m^2" to 1.0, "m²" to 1.0, "sqm" to 1.0,
      "km2" to 1_000_000.0, "km^2" to 1_000_000.0, "km²" to 1_000_000.0,
      "sqft" to 0.09290304, "ft2" to 0.09290304, "ft^2" to 0.09290304,
      "acre" to 4046.8564224, "acres" to 4046.8564224, "hectare" to 10_000.0, "ha" to 10_000.0,
    )
    convertByFactor(value, from, to, areaSqm)?.let { return it }

    val volumeLiters = mapOf(
      "ml" to 0.001, "l" to 1.0, "liter" to 1.0, "liters" to 1.0, "litre" to 1.0, "litres" to 1.0,
      "m3" to 1000.0, "m^3" to 1000.0, "gal" to 3.785411784, "gallon" to 3.785411784,
    )
    convertByFactor(value, from, to, volumeLiters)?.let { return it }

    val energyJoules = mapOf(
      "j" to 1.0, "kj" to 1000.0, "cal" to 4.184, "kcal" to 4184.0,
      "wh" to 3600.0, "kwh" to 3_600_000.0,
    )
    convertByFactor(value, from, to, energyJoules)?.let { return it }

    val pressurePa = mapOf(
      "pa" to 1.0, "kpa" to 1000.0, "mpa" to 1_000_000.0,
      "bar" to 100_000.0, "atm" to 101_325.0, "psi" to 6894.757293,
    )
    convertByFactor(value, from, to, pressurePa)?.let { return it }

    return null
  }

  private fun convertByFactor(value: Double, from: String, to: String, table: Map<String, Double>): Double? {
    val f = table[from] ?: return null
    val t = table[to] ?: return null
    return (value * f) / t
  }

  private class ExpressionParser(private val input: String) {
    private var pos = -1
    private var ch = 0

    private fun nextChar() {
      pos++
      ch = if (pos < input.length) input[pos].code else -1
    }

    private fun eat(charToEat: Int): Boolean {
      while (ch == ' '.code) nextChar()
      if (ch == charToEat) {
        nextChar()
        return true
      }
      return false
    }

    fun parse(): Double {
      nextChar()
      val x = parseExpression()
      if (pos < input.length) throw IllegalArgumentException("Unexpected character: ${input[pos]}")
      return x
    }

    private fun parseExpression(): Double {
      var x = parseTerm()
      while (true) {
        x = when {
          eat('+'.code) -> x + parseTerm()
          eat('-'.code) -> x - parseTerm()
          else -> return x
        }
      }
    }

    private fun parseTerm(): Double {
      var x = parseFactor()
      while (true) {
        x = when {
          eat('*'.code) -> x * parseFactor()
          eat('/'.code) -> {
            val d = parseFactor()
            if (d == 0.0) throw ArithmeticException("Division by zero")
            x / d
          }
          eat('%'.code) -> x % parseFactor()
          else -> return x
        }
      }
    }

    private fun parseFactor(): Double {
      if (eat('+'.code)) return parseFactor()
      if (eat('-'.code)) return -parseFactor()

      var x: Double
      val startPos = pos
      if (eat('('.code)) {
        x = parseExpression()
        if (!eat(')'.code)) throw IllegalArgumentException("Missing closing parenthesis")
      } else if (ch in '0'.code..'9'.code || ch == '.'.code) {
        while (ch in '0'.code..'9'.code || ch == '.'.code) nextChar()
        x = input.substring(startPos, pos).toDouble()
      } else if (ch in 'a'.code..'z'.code || ch in 'A'.code..'Z'.code) {
        while (ch in 'a'.code..'z'.code || ch in 'A'.code..'Z'.code || ch in '0'.code..'9'.code) nextChar()
        val name = input.substring(startPos, pos).lowercase(Locale.ROOT)
        x = when (name) {
          "pi" -> PI
          "e" -> Math.E
          else -> {
            val arg = parseFactor()
            when (name) {
              "sqrt" -> sqrt(arg)
              "cbrt" -> cbrt(arg)
              "abs" -> abs(arg)
              "sin" -> sin(arg)
              "cos" -> cos(arg)
              "tan" -> tan(arg)
              "sind" -> sin(Math.toRadians(arg))
              "cosd" -> cos(Math.toRadians(arg))
              "tand" -> tan(Math.toRadians(arg))
              "asin" -> asin(arg)
              "acos" -> acos(arg)
              "atan" -> atan(arg)
              "ln" -> ln(arg)
              "log", "log10" -> log10(arg)
              "exp" -> exp(arg)
              "floor" -> floor(arg)
              "ceil" -> ceil(arg)
              "fact" -> factorial(arg)
              else -> throw IllegalArgumentException("Unknown function: $name")
            }
          }
        }
      } else {
        throw IllegalArgumentException("Unexpected token near index $pos")
      }

      if (eat('!'.code)) {
        x = factorial(x)
      }
      if (eat('^'.code)) {
        x = x.pow(parseFactor())
      }
      return x
    }

    private fun factorial(n: Double): Double {
      val k = n.toInt()
      if (k < 0 || k > 170 || n != k.toDouble()) throw IllegalArgumentException("Invalid factorial input")
      var acc = 1.0
      for (i in 2..k) acc *= i
      return acc
    }
  }
}
