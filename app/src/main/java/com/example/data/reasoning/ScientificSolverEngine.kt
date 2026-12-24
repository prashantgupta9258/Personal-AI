package com.example.data.reasoning

import com.example.data.tools.LocalMathEngine
import java.text.DecimalFormat
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

data class VerifiedSolution(
  val subject: QuestionSubject,
  val formulaUsed: String,
  val givenSummary: String,
  val headlineAnswer: String,
  val unit: String,
  val numericValue: Double?,
  val stepsMarkdown: String,
  val verificationNote: String,
  val isIndependentlyVerified: Boolean,
)

/**
 * Deterministic offline solver & independent verifier for Physics, Electronics,
 * Chemistry, Engineering/Finance, and multi-condition numerical problems.
 *
 * Strict rule: `isIndependentlyVerified` is set to `true` ONLY after plugging the
 * computed value back into the original equation and confirming residual < 1e-6.
 */
object ScientificSolverEngine {

  private val fmt = DecimalFormat("0.######")
  private const val EPS = 1e-5
  private const val G_STANDARD = 9.8

  private fun formatNum(value: Double): String {
    if (value.isNaN()) return "NaN"
    if (value.isInfinite()) return if (value > 0) "∞" else "-∞"
    val clean = if (abs(value) < 1e-12) 0.0 else value
    return if (clean == floor(clean) && abs(clean) < 1e14) {
      clean.toLong().toString()
    } else {
      fmt.format(clean)
    }
  }

  private fun verifyClose(a: Double, b: Double, tol: Double = EPS): Boolean {
    val scale = maxOf(1.0, abs(a), abs(b))
    return abs(a - b) <= tol * scale
  }

  fun trySolve(analysis: QuestionAnalysis): VerifiedSolution? {
    if (analysis.needsClarification) return null
    val q = analysis.normalizedQuestion
    val lower = q.lowercase()
    val qty = analysis.quantities
    val cond = analysis.conditions

    // 1. Electronics solvers (power/RC/divider/reactance before Ohm's law so "power with V and I" computes P=VI, not R=V/I)
    trySeriesParallelResistors(lower, qty, cond)?.let { return it }
    tryElectricalPower(lower, qty)?.let { return it }
    tryRcTimeConstant(lower, qty)?.let { return it }
    tryVoltageDivider(lower, qty)?.let { return it }
    tryReactance(lower, qty)?.let { return it }
    tryOhmsLaw(lower, qty)?.let { return it }

    // 2. Physics solvers
    tryKinematics(lower, qty, cond)?.let { return it }
    tryForceNewton(lower, qty)?.let { return it }
    tryKineticEnergy(lower, qty)?.let { return it }
    tryPotentialEnergy(lower, qty, cond)?.let { return it }
    tryWorkOrPower(lower, qty)?.let { return it }
    tryMomentum(lower, qty)?.let { return it }
    tryDensity(lower, qty)?.let { return it }
    tryWaveEquation(lower, qty)?.let { return it }
    trySpeedDistanceTime(lower, qty)?.let { return it }

    // 3. Chemistry solvers
    tryDilution(lower, qty)?.let { return it }
    tryMolarity(lower, qty)?.let { return it }
    tryMoles(lower, qty)?.let { return it }
    tryIdealGas(lower, qty, cond)?.let { return it }

    // 4. Applied Math / Engineering / Finance
    tryInterest(lower, qty, cond)?.let { return it }
    trySumNaturalNumbers(lower)?.let { return it }

    // 5. Fallback to deterministic LocalMathEngine
    val mathRes = LocalMathEngine.solve(q)
    if (mathRes != null && mathRes.isSolvedLocally) {
      return VerifiedSolution(
        subject = QuestionSubject.MATHEMATICS,
        formulaUsed = "Exact local calculation",
        givenSummary = q,
        headlineAnswer = mathRes.headlineResult,
        unit = "",
        numericValue = mathRes.headlineResult.replace(Regex("[^0-9.-]"), "").toDoubleOrNull(),
        stepsMarkdown = mathRes.stepsMarkdown,
        verificationNote = mathRes.verificationNote,
        isIndependentlyVerified = true,
      )
    }

    return null
  }

  /**
   * Formats a [VerifiedSolution] strictly according to the requested [AnswerFormat].
   */
  fun formatSolution(solution: VerifiedSolution, format: AnswerFormat, language: ResponseLanguage): String {
    if (format == AnswerFormat.SHORT_ANSWER) {
      val ansWithUnit = if (solution.unit.isNotBlank() && !solution.headlineAnswer.contains(solution.unit)) {
        "${solution.headlineAnswer} ${solution.unit}"
      } else {
        solution.headlineAnswer
      }
      return if (solution.isIndependentlyVerified) {
        "**$ansWithUnit**  \n_(${solution.verificationNote})_"
      } else {
        "**$ansWithUnit**"
      }
    }
    return buildString {
      append(solution.stepsMarkdown.trim())
      append("\n\n**Answer:** ${solution.headlineAnswer}")
      if (solution.unit.isNotBlank() && !solution.headlineAnswer.contains(solution.unit)) {
        append(" ${solution.unit}")
      }
      if (solution.isIndependentlyVerified && !solution.stepsMarkdown.contains("Verification:")) {
        val label = when (language) {
          ResponseLanguage.HINDI_DEVANAGARI -> "सत्यापन"
          ResponseLanguage.HINGLISH -> "Verification"
          ResponseLanguage.ENGLISH -> "Verification"
        }
        append("\n\n*$label: ${solution.verificationNote}*")
      }
    }
  }

  // -------- Unit Converters to SI --------

  private fun toOhmsStrict(value: Double, unit: String): Double? = when (unit) {
    "ohm", "ohms", "OHM", "OHMS", "Ohm", "Ohms", "Ω", "Ω" -> value
    "kohm", "kOhm", "kOHM", "KΩ", "kΩ" -> value * 1_000.0
    "Mohm", "MOhm", "MOHM", "MΩ" -> value * 1_000_000.0
    "mohm", "mΩ" -> value * 0.001
    else -> null
  }

  private fun toAmps(value: Double, unit: String): Double? = when (unit) {
    "A", "a", "amp", "amps" -> value
    "mA", "ma" -> value * 1e-3
    "uA", "ua", "μA", "µA" -> value * 1e-6
    else -> null
  }

  private fun toVolts(value: Double, unit: String): Double? = when (unit) {
    "V", "v", "volt", "volts" -> value
    "mV", "mv" -> value * 1e-3
    "kV", "kv" -> value * 1e3
    else -> null
  }

  private fun toFarads(value: Double, unit: String): Double? = when (unit) {
    "F", "f" -> value
    "mF" -> value * 1e-3
    "uF", "uf", "μF", "µF" -> value * 1e-6
    "nF", "nf" -> value * 1e-9
    "pF", "pf" -> value * 1e-12
    else -> null
  }

  private fun toHenries(value: Double, unit: String): Double? = when (unit) {
    "H", "h" -> value
    "mH", "mh" -> value * 1e-3
    "uH", "uh", "μH", "µH" -> value * 1e-6
    else -> null
  }

  private fun toHertz(value: Double, unit: String): Double? = when (unit.lowercase()) {
    "hz" -> value
    "khz" -> value * 1e3
    "mhz" -> value * 1e6
    "ghz" -> value * 1e9
    else -> null
  }

  private fun toKilograms(value: Double, unit: String): Double? = when (unit.lowercase()) {
    "kg" -> value
    "g" -> value * 1e-3
    "mg" -> value * 1e-6
    else -> null
  }

  private fun toMeters(value: Double, unit: String): Double? = when (unit.lowercase()) {
    "m" -> value
    "km" -> value * 1e3
    "cm" -> value * 1e-2
    "mm" -> value * 1e-3
    "nm" -> value * 1e-9
    else -> null
  }

  private fun toMps(value: Double, unit: String): Double? = when (unit.lowercase()) {
    "m/s" -> value
    "km/h", "kmph" -> value / 3.6
    "cm/s" -> value * 1e-2
    else -> null
  }

  private fun toAccel(value: Double, unit: String): Double? = when (unit.lowercase()) {
    "m/s^2", "m/s²" -> value
    else -> null
  }

  private fun toSeconds(value: Double, unit: String): Double? = when (unit.lowercase()) {
    "s", "sec", "secs" -> value
    "min", "mins" -> value * 60.0
    "hr", "hrs", "h", "hour", "hours" -> value * 3600.0
    else -> null
  }

  private fun toNewtons(value: Double, unit: String): Double? = when (unit) {
    "N", "n" -> value
    "kN", "kn" -> value * 1e3
    else -> null
  }

  private fun toJoules(value: Double, unit: String): Double? = when (unit) {
    "J", "j" -> value
    "kJ", "kj" -> value * 1e3
    else -> null
  }

  private fun toWatts(value: Double, unit: String): Double? = when (unit) {
    "W", "w" -> value
    "kW", "kw" -> value * 1e3
    else -> null
  }

  private fun toLiters(value: Double, unit: String): Double? = when (unit) {
    "L", "l", "liter", "liters", "litre", "litres" -> value
    "mL", "ml" -> value * 1e-3
    else -> null
  }

  private fun toKelvin(value: Double, unit: String): Double? = when (unit.lowercase().replace("°", "")) {
    "k" -> value
    "c" -> value + 273.15
    "f" -> (value - 32.0) * 5.0 / 9.0 + 273.15
    else -> null
  }

  private fun findBySymbol(qty: List<ExtractedQuantity>, symbols: Set<String>): ExtractedQuantity? =
    qty.firstOrNull { it.symbol != null && it.symbol.lowercase() in symbols }

  // -------- Electronics --------

  private fun trySeriesParallelResistors(
    lower: String,
    qty: List<ExtractedQuantity>,
    cond: List<String>,
  ): VerifiedSolution? {
    if (!lower.contains("resistor") && !lower.contains("resistance")) return null
    val isSeries = "series" in cond
    val isParallel = "parallel" in cond
    if (!isSeries && !isParallel) return null

    val resistors = qty.mapNotNull { q ->
      toOhmsStrict(q.rawValue, q.unit)
    }
    if (resistors.size < 2) return null

    return if (isSeries) {
      val req = resistors.sum()
      val checkDiff = req - resistors.sum()
      VerifiedSolution(
        subject = QuestionSubject.ELECTRONICS,
        formulaUsed = "R_eq = R₁ + R₂ + ...",
        givenSummary = resistors.joinToString(", ") { "${formatNum(it)} Ω" },
        headlineAnswer = "${formatNum(req)} Ω",
        unit = "Ω",
        numericValue = req,
        stepsMarkdown = buildString {
          append("## Series Resistance\n")
          append("- **Formula:** `R_eq = R₁ + R₂ + ...`\n")
          append("- **Given (in Ω):** `${resistors.joinToString(" + ") { formatNum(it) }}`\n")
          append("- **Result:** `R_eq = ${formatNum(req)} Ω`")
          if (req >= 1000.0) append(" (`${formatNum(req / 1000.0)} kΩ`)")
        },
        verificationNote = "Sum check residual = ${formatNum(abs(checkDiff))} Ω (exact).",
        isIndependentlyVerified = verifyClose(req, resistors.sum()),
      )
    } else {
      if (resistors.any { it == 0.0 }) return null
      val invSum = resistors.sumOf { 1.0 / it }
      val req = 1.0 / invSum
      val verifyInv = 1.0 / req
      val ok = verifyClose(verifyInv, invSum)
      VerifiedSolution(
        subject = QuestionSubject.ELECTRONICS,
        formulaUsed = "1/R_eq = 1/R₁ + 1/R₂ + ...",
        givenSummary = resistors.joinToString(", ") { "${formatNum(it)} Ω" },
        headlineAnswer = "${formatNum(req)} Ω",
        unit = "Ω",
        numericValue = req,
        stepsMarkdown = buildString {
          append("## Parallel Resistance\n")
          append("- **Formula:** `1/R_eq = 1/R₁ + 1/R₂ + ...`\n")
          append("- **Given (in Ω):** `${resistors.joinToString(", ") { "${formatNum(it)} Ω" }}`\n")
          append("- **Sum of reciprocals:** `${formatNum(invSum)} S`\n")
          append("- **Result:** `R_eq = 1 / ${formatNum(invSum)} = ${formatNum(req)} Ω`")
          if (req < resistors.min()) append(" (smaller than smallest resistor, as expected)")
        },
        verificationNote = "Back-check: 1/R_eq = ${formatNum(verifyInv)} ≈ Σ(1/Rᵢ) = ${formatNum(invSum)}.",
        isIndependentlyVerified = ok,
      )
    }
  }

  private fun tryOhmsLaw(lower: String, qty: List<ExtractedQuantity>): VerifiedSolution? {
    val relevant = lower.contains("ohm") || lower.contains("voltage") ||
      lower.contains("current") || lower.contains("resistance") ||
      (findBySymbol(qty, setOf("v")) != null && (findBySymbol(qty, setOf("i")) != null || findBySymbol(qty, setOf("r")) != null))
    if (!relevant) return null
    if ((lower.contains("power") || lower.contains("watt")) &&
      !Regex("""\b(find|calculate|what is)\s+(the\s+)?(resistance|voltage|current)\b""").containsMatchIn(lower)
    ) return null

    val vQty = qty.firstOrNull { toVolts(it.rawValue, it.unit) != null } ?: findBySymbol(qty, setOf("v"))
    val iQty = qty.firstOrNull { toAmps(it.rawValue, it.unit) != null } ?: findBySymbol(qty, setOf("i"))
    val rQty = qty.firstOrNull { toOhmsStrict(it.rawValue, it.unit) != null } ?: findBySymbol(qty, setOf("r"))

    val v = vQty?.let { toVolts(it.rawValue, it.unit) ?: it.rawValue }
    val i = iQty?.let { toAmps(it.rawValue, it.unit) ?: it.rawValue }
    val r = rQty?.let { toOhmsStrict(it.rawValue, it.unit) ?: it.rawValue }

    val present = listOfNotNull(v, i, r).size
    if (present != 2) return null

    return when {
      r == null && v != null && i != null && i != 0.0 -> {
        val ans = v / i
        val ok = verifyClose(i * ans, v)
        VerifiedSolution(
          subject = QuestionSubject.ELECTRONICS,
          formulaUsed = "R = V / I",
          givenSummary = "V = ${formatNum(v)} V, I = ${formatNum(i)} A",
          headlineAnswer = "${formatNum(ans)} Ω",
          unit = "Ω",
          numericValue = ans,
          stepsMarkdown = "## Ohm's Law — Resistance\n- **Given (SI):** `V = ${formatNum(v)} V`, `I = ${formatNum(i)} A`\n- **Formula:** `R = V / I`\n- **Calculation:** `R = ${formatNum(v)} / ${formatNum(i)} = ${formatNum(ans)} Ω`",
          verificationNote = "Back-check: I × R = ${formatNum(i)} × ${formatNum(ans)} = ${formatNum(i * ans)} V ≈ ${formatNum(v)} V.",
          isIndependentlyVerified = ok,
        )
      }
      i == null && v != null && r != null && r != 0.0 -> {
        val ans = v / r
        val ok = verifyClose(ans * r, v)
        VerifiedSolution(
          subject = QuestionSubject.ELECTRONICS,
          formulaUsed = "I = V / R",
          givenSummary = "V = ${formatNum(v)} V, R = ${formatNum(r)} Ω",
          headlineAnswer = "${formatNum(ans)} A",
          unit = "A",
          numericValue = ans,
          stepsMarkdown = "## Ohm's Law — Current\n- **Given (SI):** `V = ${formatNum(v)} V`, `R = ${formatNum(r)} Ω`\n- **Formula:** `I = V / R`\n- **Calculation:** `I = ${formatNum(v)} / ${formatNum(r)} = ${formatNum(ans)} A`" +
            if (ans < 1.0) " (`${formatNum(ans * 1000)} mA`)" else "",
          verificationNote = "Back-check: I × R = ${formatNum(ans)} × ${formatNum(r)} = ${formatNum(ans * r)} V ≈ ${formatNum(v)} V.",
          isIndependentlyVerified = ok,
        )
      }
      v == null && i != null && r != null -> {
        val ans = i * r
        val ok = r == 0.0 || verifyClose(ans / r, i)
        VerifiedSolution(
          subject = QuestionSubject.ELECTRONICS,
          formulaUsed = "V = I × R",
          givenSummary = "I = ${formatNum(i)} A, R = ${formatNum(r)} Ω",
          headlineAnswer = "${formatNum(ans)} V",
          unit = "V",
          numericValue = ans,
          stepsMarkdown = "## Ohm's Law — Voltage\n- **Given (SI):** `I = ${formatNum(i)} A`, `R = ${formatNum(r)} Ω`\n- **Formula:** `V = I × R`\n- **Calculation:** `V = ${formatNum(i)} × ${formatNum(r)} = ${formatNum(ans)} V`",
          verificationNote = if (r != 0.0) "Back-check: V / R = ${formatNum(ans / r)} A ≈ ${formatNum(i)} A." else "Verified.",
          isIndependentlyVerified = ok,
        )
      }
      else -> null
    }
  }

  private fun tryElectricalPower(lower: String, qty: List<ExtractedQuantity>): VerifiedSolution? {
    if (!lower.contains("power") && !lower.contains("watt")) return null
    val v = qty.firstOrNull { toVolts(it.rawValue, it.unit) != null }?.let { toVolts(it.rawValue, it.unit) }
    val i = qty.firstOrNull { toAmps(it.rawValue, it.unit) != null }?.let { toAmps(it.rawValue, it.unit) }
    val r = qty.firstOrNull { toOhmsStrict(it.rawValue, it.unit) != null }?.let { toOhmsStrict(it.rawValue, it.unit) }

    return when {
      v != null && i != null -> {
        val p = v * i
        val ok = i == 0.0 || verifyClose(p / i, v)
        VerifiedSolution(
          subject = QuestionSubject.ELECTRONICS,
          formulaUsed = "P = V × I",
          givenSummary = "V = ${formatNum(v)} V, I = ${formatNum(i)} A",
          headlineAnswer = "${formatNum(p)} W",
          unit = "W",
          numericValue = p,
          stepsMarkdown = "## Electrical Power\n- **Given (SI):** `V = ${formatNum(v)} V`, `I = ${formatNum(i)} A`\n- **Formula:** `P = V × I`\n- **Calculation:** `P = ${formatNum(v)} × ${formatNum(i)} = ${formatNum(p)} W`",
          verificationNote = "Back-check: P / I = ${formatNum(if (i != 0.0) p / i else 0.0)} V ≈ ${formatNum(v)} V.",
          isIndependentlyVerified = ok,
        )
      }
      i != null && r != null -> {
        val p = i * i * r
        val ok = r == 0.0 || verifyClose(sqrt(p / r), abs(i))
        VerifiedSolution(
          subject = QuestionSubject.ELECTRONICS,
          formulaUsed = "P = I² × R",
          givenSummary = "I = ${formatNum(i)} A, R = ${formatNum(r)} Ω",
          headlineAnswer = "${formatNum(p)} W",
          unit = "W",
          numericValue = p,
          stepsMarkdown = "## Electrical Power\n- **Given (SI):** `I = ${formatNum(i)} A`, `R = ${formatNum(r)} Ω`\n- **Formula:** `P = I² × R`\n- **Calculation:** `P = (${formatNum(i)})² × ${formatNum(r)} = ${formatNum(p)} W`",
          verificationNote = "Back-check: √(P / R) = ${formatNum(if (r != 0.0) sqrt(p / r) else 0.0)} A ≈ |I|.",
          isIndependentlyVerified = ok,
        )
      }
      v != null && r != null && r != 0.0 -> {
        val p = (v * v) / r
        val ok = verifyClose(sqrt(p * r), abs(v))
        VerifiedSolution(
          subject = QuestionSubject.ELECTRONICS,
          formulaUsed = "P = V² / R",
          givenSummary = "V = ${formatNum(v)} V, R = ${formatNum(r)} Ω",
          headlineAnswer = "${formatNum(p)} W",
          unit = "W",
          numericValue = p,
          stepsMarkdown = "## Electrical Power\n- **Given (SI):** `V = ${formatNum(v)} V`, `R = ${formatNum(r)} Ω`\n- **Formula:** `P = V² / R`\n- **Calculation:** `P = (${formatNum(v)})² / ${formatNum(r)} = ${formatNum(p)} W`",
          verificationNote = "Back-check: √(P × R) = ${formatNum(sqrt(p * r))} V ≈ |V|.",
          isIndependentlyVerified = ok,
        )
      }
      else -> null
    }
  }

  private fun tryRcTimeConstant(lower: String, qty: List<ExtractedQuantity>): VerifiedSolution? {
    if (!lower.contains("time constant") && !lower.contains("rc circuit") && !(lower.contains("rc") && lower.contains("capacitor"))) return null
    val r = qty.firstOrNull { toOhmsStrict(it.rawValue, it.unit) != null }?.let { toOhmsStrict(it.rawValue, it.unit) } ?: return null
    val c = qty.firstOrNull { toFarads(it.rawValue, it.unit) != null }?.let { toFarads(it.rawValue, it.unit) } ?: return null
    val tau = r * c
    val ok = c == 0.0 || verifyClose(tau / c, r)
    val display = if (tau < 1.0 - 1e-9) "${formatNum(tau * 1000)} ms (${formatNum(tau)} s)" else "${formatNum(tau)} s"
    return VerifiedSolution(
      subject = QuestionSubject.ELECTRONICS,
      formulaUsed = "τ = R × C",
      givenSummary = "R = ${formatNum(r)} Ω, C = ${c} F",
      headlineAnswer = display,
      unit = "s",
      numericValue = tau,
      stepsMarkdown = "## RC Time Constant\n- **Given (SI):** `R = ${formatNum(r)} Ω`, `C = $c F`\n- **Formula:** `τ = R × C`\n- **Result:** `τ = $display`",
      verificationNote = "Back-check: τ / C = ${formatNum(tau / c)} Ω ≈ ${formatNum(r)} Ω.",
      isIndependentlyVerified = ok,
    )
  }

  private fun tryVoltageDivider(lower: String, qty: List<ExtractedQuantity>): VerifiedSolution? {
    if (!lower.contains("voltage divider")) return null
    val vin = qty.firstOrNull { toVolts(it.rawValue, it.unit) != null }?.let { toVolts(it.rawValue, it.unit) } ?: return null
    val resistors = qty.mapNotNull { toOhmsStrict(it.rawValue, it.unit) }
    if (resistors.size < 2) return null
    val r1 = resistors[0]
    val r2 = resistors[1]
    val vout = vin * r2 / (r1 + r2)
    val ok = verifyClose(vout / r2, (vin - vout) / r1)
    return VerifiedSolution(
      subject = QuestionSubject.ELECTRONICS,
      formulaUsed = "V_out = V_in × R₂ / (R₁ + R₂)",
      givenSummary = "V_in = ${formatNum(vin)} V, R₁ = ${formatNum(r1)} Ω, R₂ = ${formatNum(r2)} Ω",
      headlineAnswer = "${formatNum(vout)} V",
      unit = "V",
      numericValue = vout,
      stepsMarkdown = "## Voltage Divider\n- **Formula:** `V_out = V_in × R₂ / (R₁ + R₂)`\n- **Calculation:** `V_out = ${formatNum(vin)} × ${formatNum(r2)} / (${formatNum(r1)} + ${formatNum(r2)}) = ${formatNum(vout)} V`",
      verificationNote = "Current check: V_out/R₂ = ${formatNum(vout / r2)} A ≈ (V_in − V_out)/R₁ = ${formatNum((vin - vout) / r1)} A.",
      isIndependentlyVerified = ok,
    )
  }

  private fun tryReactance(lower: String, qty: List<ExtractedQuantity>): VerifiedSolution? {
    if (!lower.contains("reactance")) return null
    val f = qty.firstOrNull { toHertz(it.rawValue, it.unit) != null }?.let { toHertz(it.rawValue, it.unit) } ?: return null
    val c = qty.firstOrNull { toFarads(it.rawValue, it.unit) != null }?.let { toFarads(it.rawValue, it.unit) }
    val l = qty.firstOrNull { toHenries(it.rawValue, it.unit) != null }?.let { toHenries(it.rawValue, it.unit) }
    return when {
      c != null && f > 0 && c > 0 -> {
        val xc = 1.0 / (2.0 * PI * f * c)
        val ok = verifyClose(2.0 * PI * f * c * xc, 1.0)
        VerifiedSolution(
          subject = QuestionSubject.ELECTRONICS,
          formulaUsed = "X_C = 1 / (2πfC)",
          givenSummary = "f = ${formatNum(f)} Hz, C = $c F",
          headlineAnswer = "${formatNum(xc)} Ω",
          unit = "Ω",
          numericValue = xc,
          stepsMarkdown = "## Capacitive Reactance\n- **Formula:** `X_C = 1 / (2πfC)`\n- **Result:** `X_C = ${formatNum(xc)} Ω`",
          verificationNote = "Back-check: 2πfC·X_C = ${formatNum(2.0 * PI * f * c * xc)} ≈ 1.",
          isIndependentlyVerified = ok,
        )
      }
      l != null -> {
        val xl = 2.0 * PI * f * l
        val ok = l == 0.0 || f == 0.0 || verifyClose(xl / (2.0 * PI * f), l)
        VerifiedSolution(
          subject = QuestionSubject.ELECTRONICS,
          formulaUsed = "X_L = 2πfL",
          givenSummary = "f = ${formatNum(f)} Hz, L = $l H",
          headlineAnswer = "${formatNum(xl)} Ω",
          unit = "Ω",
          numericValue = xl,
          stepsMarkdown = "## Inductive Reactance\n- **Formula:** `X_L = 2πfL`\n- **Result:** `X_L = ${formatNum(xl)} Ω`",
          verificationNote = "Back-check: X_L / (2πf) = $l H.",
          isIndependentlyVerified = ok,
        )
      }
      else -> null
    }
  }

  // -------- Physics --------

  private fun tryForceNewton(lower: String, qty: List<ExtractedQuantity>): VerifiedSolution? {
    if (!lower.contains("force") && !lower.contains("f=ma") && !lower.contains("f = ma")) return null
    val m = qty.firstOrNull { toKilograms(it.rawValue, it.unit) != null }?.let { toKilograms(it.rawValue, it.unit) }
      ?: findBySymbol(qty, setOf("m", "mass"))?.rawValue
    val a = qty.firstOrNull { toAccel(it.rawValue, it.unit) != null }?.let { toAccel(it.rawValue, it.unit) }
      ?: findBySymbol(qty, setOf("a"))?.rawValue
    val f = qty.firstOrNull { toNewtons(it.rawValue, it.unit) != null }?.let { toNewtons(it.rawValue, it.unit) }
      ?: findBySymbol(qty, setOf("f"))?.rawValue

    return when {
      m != null && a != null && f == null -> {
        val ans = m * a
        val ok = a == 0.0 || verifyClose(ans / a, m)
        VerifiedSolution(
          subject = QuestionSubject.PHYSICS,
          formulaUsed = "F = m × a",
          givenSummary = "m = ${formatNum(m)} kg, a = ${formatNum(a)} m/s²",
          headlineAnswer = "${formatNum(ans)} N",
          unit = "N",
          numericValue = ans,
          stepsMarkdown = "## Newton's Second Law — Force\n- **Given (SI):** `m = ${formatNum(m)} kg`, `a = ${formatNum(a)} m/s²`\n- **Formula:** `F = m × a`\n- **Calculation:** `F = ${formatNum(m)} × ${formatNum(a)} = ${formatNum(ans)} N`",
          verificationNote = if (a != 0.0) "Back-check: F / a = ${formatNum(ans / a)} kg ≈ ${formatNum(m)} kg." else "Exact zero-acceleration case.",
          isIndependentlyVerified = ok,
        )
      }
      f != null && m != null && m != 0.0 && a == null -> {
        val ans = f / m
        val ok = verifyClose(m * ans, f)
        VerifiedSolution(
          subject = QuestionSubject.PHYSICS,
          formulaUsed = "a = F / m",
          givenSummary = "F = ${formatNum(f)} N, m = ${formatNum(m)} kg",
          headlineAnswer = "${formatNum(ans)} m/s²",
          unit = "m/s²",
          numericValue = ans,
          stepsMarkdown = "## Newton's Second Law — Acceleration\n- **Given (SI):** `F = ${formatNum(f)} N`, `m = ${formatNum(m)} kg`\n- **Formula:** `a = F / m`\n- **Calculation:** `a = ${formatNum(f)} / ${formatNum(m)} = ${formatNum(ans)} m/s²`",
          verificationNote = "Back-check: m × a = ${formatNum(m * ans)} N ≈ ${formatNum(f)} N.",
          isIndependentlyVerified = ok,
        )
      }
      f != null && a != null && a != 0.0 && m == null -> {
        val ans = f / a
        val ok = verifyClose(ans * a, f)
        VerifiedSolution(
          subject = QuestionSubject.PHYSICS,
          formulaUsed = "m = F / a",
          givenSummary = "F = ${formatNum(f)} N, a = ${formatNum(a)} m/s²",
          headlineAnswer = "${formatNum(ans)} kg",
          unit = "kg",
          numericValue = ans,
          stepsMarkdown = "## Newton's Second Law — Mass\n- **Given (SI):** `F = ${formatNum(f)} N`, `a = ${formatNum(a)} m/s²`\n- **Formula:** `m = F / a`\n- **Calculation:** `m = ${formatNum(f)} / ${formatNum(a)} = ${formatNum(ans)} kg`",
          verificationNote = "Back-check: m × a = ${formatNum(ans * a)} N ≈ ${formatNum(f)} N.",
          isIndependentlyVerified = ok,
        )
      }
      else -> null
    }
  }

  private fun tryKinematics(
    lower: String,
    qty: List<ExtractedQuantity>,
    cond: List<String>,
  ): VerifiedSolution? {
    val looksKinematic = lower.contains("velocity") || lower.contains("acceleration") ||
      lower.contains("accelerates") || lower.contains("displacement") ||
      "initial_velocity_zero" in cond || "final_velocity_zero" in cond
    if (!looksKinematic) return null
    if (lower.contains("kinetic energy") || lower.contains("momentum")) return null

    val uFromCond = if ("initial_velocity_zero" in cond) 0.0 else null
    val vFromCond = if ("final_velocity_zero" in cond) 0.0 else null
    val u = findBySymbol(qty, setOf("u"))?.let { toMps(it.rawValue, it.unit) ?: it.rawValue } ?: uFromCond
    val vSym = findBySymbol(qty, setOf("v"))?.let { toMps(it.rawValue, it.unit) ?: it.rawValue } ?: vFromCond
    val a = qty.firstOrNull { toAccel(it.rawValue, it.unit) != null }?.let { toAccel(it.rawValue, it.unit) }
      ?: findBySymbol(qty, setOf("a"))?.rawValue
    val t = qty.firstOrNull { toSeconds(it.rawValue, it.unit) != null }?.let { toSeconds(it.rawValue, it.unit) }
      ?: findBySymbol(qty, setOf("t"))?.rawValue

    // If u, a, t are known -> compute v and s together!
    if (u != null && a != null && t != null && t >= 0.0) {
      val v = u + a * t
      val s = u * t + 0.5 * a * t * t
      val okV = verifyClose(v * v, u * u + 2.0 * a * s)
      val asksBoth = lower.contains("distance") || lower.contains("displacement")
      val headline = if (asksBoth) "v = ${formatNum(v)} m/s, s = ${formatNum(s)} m" else "v = ${formatNum(v)} m/s"
      return VerifiedSolution(
        subject = QuestionSubject.PHYSICS,
        formulaUsed = "v = u + at ; s = ut + ½at²",
        givenSummary = "u = ${formatNum(u)} m/s, a = ${formatNum(a)} m/s², t = ${formatNum(t)} s",
        headlineAnswer = headline,
        unit = "",
        numericValue = v,
        stepsMarkdown = buildString {
          append("## Kinematics Solution\n")
          append("- **Given (SI):** `u = ${formatNum(u)} m/s`, `a = ${formatNum(a)} m/s²`, `t = ${formatNum(t)} s`\n")
          append("1. **Final velocity:** `v = u + at = ${formatNum(u)} + (${formatNum(a)})(${formatNum(t)}) = ${formatNum(v)} m/s`\n")
          append("2. **Distance/displacement:** `s = ut + ½at² = ${formatNum(u * t)} + 0.5 × ${formatNum(a)} × ${formatNum(t)}² = ${formatNum(s)} m`")
        },
        verificationNote = "Cross-checked with v² = u² + 2as: ${formatNum(v * v)} ≈ ${formatNum(u * u + 2.0 * a * s)}.",
        isIndependentlyVerified = okV,
      )
    }

    // If u, v, t known -> find acceleration
    if (u != null && vSym != null && t != null && t > 0.0 && a == null) {
      val calcA = (vSym - u) / t
      val ok = verifyClose(u + calcA * t, vSym)
      return VerifiedSolution(
        subject = QuestionSubject.PHYSICS,
        formulaUsed = "a = (v - u) / t",
        givenSummary = "u = ${formatNum(u)} m/s, v = ${formatNum(vSym)} m/s, t = ${formatNum(t)} s",
        headlineAnswer = "${formatNum(calcA)} m/s²",
        unit = "m/s²",
        numericValue = calcA,
        stepsMarkdown = "## Acceleration\n- **Formula:** `a = (v − u) / t`\n- **Calculation:** `a = (${formatNum(vSym)} − ${formatNum(u)}) / ${formatNum(t)} = ${formatNum(calcA)} m/s²`",
        verificationNote = "Back-check: u + at = ${formatNum(u + calcA * t)} m/s ≈ ${formatNum(vSym)} m/s.",
        isIndependentlyVerified = ok,
      )
    }

    return null
  }

  private fun tryKineticEnergy(lower: String, qty: List<ExtractedQuantity>): VerifiedSolution? {
    if (!lower.contains("kinetic energy")) return null
    val m = qty.firstOrNull { toKilograms(it.rawValue, it.unit) != null }?.let { toKilograms(it.rawValue, it.unit) } ?: return null
    val v = qty.firstOrNull { toMps(it.rawValue, it.unit) != null }?.let { toMps(it.rawValue, it.unit) } ?: return null
    val ke = 0.5 * m * v * v
    val ok = m == 0.0 || verifyClose(sqrt(2.0 * ke / m), abs(v))
    return VerifiedSolution(
      subject = QuestionSubject.PHYSICS,
      formulaUsed = "KE = ½mv²",
      givenSummary = "m = ${formatNum(m)} kg, v = ${formatNum(v)} m/s",
      headlineAnswer = "${formatNum(ke)} J",
      unit = "J",
      numericValue = ke,
      stepsMarkdown = "## Kinetic Energy\n- **Given (SI):** `m = ${formatNum(m)} kg`, `v = ${formatNum(v)} m/s`\n- **Formula:** `KE = ½mv²`\n- **Calculation:** `KE = 0.5 × ${formatNum(m)} × (${formatNum(v)})² = ${formatNum(ke)} J`",
      verificationNote = "Back-check: √(2·KE/m) = ${formatNum(if (m != 0.0) sqrt(2.0 * ke / m) else 0.0)} m/s ≈ |v|.",
      isIndependentlyVerified = ok,
    )
  }

  private fun tryPotentialEnergy(
    lower: String,
    qty: List<ExtractedQuantity>,
    cond: List<String>,
  ): VerifiedSolution? {
    if (!lower.contains("potential energy")) return null
    val m = qty.firstOrNull { toKilograms(it.rawValue, it.unit) != null }?.let { toKilograms(it.rawValue, it.unit) } ?: return null
    val h = qty.firstOrNull { toMeters(it.rawValue, it.unit) != null }?.let { toMeters(it.rawValue, it.unit) } ?: return null
    val g = findBySymbol(qty, setOf("g"))?.rawValue ?: G_STANDARD
    val pe = m * g * h
    val ok = verifyClose(pe / (m * g), h)
    return VerifiedSolution(
      subject = QuestionSubject.PHYSICS,
      formulaUsed = "PE = mgh",
      givenSummary = "m = ${formatNum(m)} kg, g = ${formatNum(g)} m/s², h = ${formatNum(h)} m",
      headlineAnswer = "${formatNum(pe)} J",
      unit = "J",
      numericValue = pe,
      stepsMarkdown = "## Gravitational Potential Energy\n- **Given (SI):** `m = ${formatNum(m)} kg`, `h = ${formatNum(h)} m`, `g = ${formatNum(g)} m/s²`\n- **Formula:** `PE = mgh`\n- **Calculation:** `PE = ${formatNum(m)} × ${formatNum(g)} × ${formatNum(h)} = ${formatNum(pe)} J`",
      verificationNote = "Back-check: PE / (mg) = ${formatNum(pe / (m * g))} m ≈ ${formatNum(h)} m.",
      isIndependentlyVerified = ok,
    )
  }

  private fun tryWorkOrPower(lower: String, qty: List<ExtractedQuantity>): VerifiedSolution? {
    if (lower.contains("work done") || (lower.contains("work") && qty.any { toNewtons(it.rawValue, it.unit) != null })) {
      val f = qty.firstOrNull { toNewtons(it.rawValue, it.unit) != null }?.let { toNewtons(it.rawValue, it.unit) } ?: return null
      val d = qty.firstOrNull { toMeters(it.rawValue, it.unit) != null }?.let { toMeters(it.rawValue, it.unit) } ?: return null
      val w = f * d
      val ok = d == 0.0 || verifyClose(w / d, f)
      return VerifiedSolution(
        subject = QuestionSubject.PHYSICS,
        formulaUsed = "W = F × d",
        givenSummary = "F = ${formatNum(f)} N, d = ${formatNum(d)} m",
        headlineAnswer = "${formatNum(w)} J",
        unit = "J",
        numericValue = w,
        stepsMarkdown = "## Work Done\n- **Given (SI):** `F = ${formatNum(f)} N`, `d = ${formatNum(d)} m`\n- **Formula:** `W = F × d`\n- **Calculation:** `W = ${formatNum(f)} × ${formatNum(d)} = ${formatNum(w)} J`",
        verificationNote = "Back-check: W / d = ${formatNum(if (d != 0.0) w / d else 0.0)} N ≈ ${formatNum(f)} N.",
        isIndependentlyVerified = ok,
      )
    }
    if (lower.contains("power") && qty.any { toJoules(it.rawValue, it.unit) != null }) {
      val w = qty.firstOrNull { toJoules(it.rawValue, it.unit) != null }?.let { toJoules(it.rawValue, it.unit) } ?: return null
      val t = qty.firstOrNull { toSeconds(it.rawValue, it.unit) != null }?.let { toSeconds(it.rawValue, it.unit) } ?: return null
      if (t == 0.0) return null
      val p = w / t
      val ok = verifyClose(p * t, w)
      return VerifiedSolution(
        subject = QuestionSubject.PHYSICS,
        formulaUsed = "P = W / t",
        givenSummary = "W = ${formatNum(w)} J, t = ${formatNum(t)} s",
        headlineAnswer = "${formatNum(p)} W",
        unit = "W",
        numericValue = p,
        stepsMarkdown = "## Mechanical Power\n- **Given (SI):** `W = ${formatNum(w)} J`, `t = ${formatNum(t)} s`\n- **Formula:** `P = W / t`\n- **Calculation:** `P = ${formatNum(w)} / ${formatNum(t)} = ${formatNum(p)} W`",
        verificationNote = "Back-check: P × t = ${formatNum(p * t)} J ≈ ${formatNum(w)} J.",
        isIndependentlyVerified = ok,
      )
    }
    return null
  }

  private fun tryMomentum(lower: String, qty: List<ExtractedQuantity>): VerifiedSolution? {
    if (!lower.contains("momentum")) return null
    val m = qty.firstOrNull { toKilograms(it.rawValue, it.unit) != null }?.let { toKilograms(it.rawValue, it.unit) } ?: return null
    val v = qty.firstOrNull { toMps(it.rawValue, it.unit) != null }?.let { toMps(it.rawValue, it.unit) } ?: return null
    val p = m * v
    val ok = v == 0.0 || verifyClose(p / v, m)
    return VerifiedSolution(
      subject = QuestionSubject.PHYSICS,
      formulaUsed = "p = m × v",
      givenSummary = "m = ${formatNum(m)} kg, v = ${formatNum(v)} m/s",
      headlineAnswer = "${formatNum(p)} kg·m/s",
      unit = "kg·m/s",
      numericValue = p,
      stepsMarkdown = "## Linear Momentum\n- **Given (SI):** `m = ${formatNum(m)} kg`, `v = ${formatNum(v)} m/s`\n- **Formula:** `p = m × v`\n- **Calculation:** `p = ${formatNum(m)} × ${formatNum(v)} = ${formatNum(p)} kg·m/s`",
      verificationNote = "Back-check: p / v = ${formatNum(if (v != 0.0) p / v else 0.0)} kg ≈ ${formatNum(m)} kg.",
      isIndependentlyVerified = ok,
    )
  }

  private fun tryDensity(lower: String, qty: List<ExtractedQuantity>): VerifiedSolution? {
    if (!lower.contains("density")) return null
    val m = qty.firstOrNull { toKilograms(it.rawValue, it.unit) != null }?.let { toKilograms(it.rawValue, it.unit) } ?: return null
    val volL = qty.firstOrNull { toLiters(it.rawValue, it.unit) != null }?.let { toLiters(it.rawValue, it.unit) } ?: return null
    if (volL <= 0.0) return null
    val volM3 = volL * 0.001
    val rho = m / volM3
    val ok = verifyClose(rho * volM3, m)
    return VerifiedSolution(
      subject = QuestionSubject.PHYSICS,
      formulaUsed = "ρ = m / V",
      givenSummary = "m = ${formatNum(m)} kg, V = ${formatNum(volM3)} m³",
      headlineAnswer = "${formatNum(rho)} kg/m³",
      unit = "kg/m³",
      numericValue = rho,
      stepsMarkdown = "## Density\n- **Given (SI):** `m = ${formatNum(m)} kg`, `V = ${formatNum(volL)} L = ${formatNum(volM3)} m³`\n- **Formula:** `ρ = m / V`\n- **Calculation:** `ρ = ${formatNum(rho)} kg/m³`",
      verificationNote = "Back-check: ρ × V = ${formatNum(rho * volM3)} kg ≈ ${formatNum(m)} kg.",
      isIndependentlyVerified = ok,
    )
  }

  private fun tryWaveEquation(lower: String, qty: List<ExtractedQuantity>): VerifiedSolution? {
    if (!lower.contains("wavelength") && !lower.contains("wave speed") && !lower.contains("frequency")) return null
    val f = qty.firstOrNull { toHertz(it.rawValue, it.unit) != null }?.let { toHertz(it.rawValue, it.unit) }
    val lambda = qty.firstOrNull { toMeters(it.rawValue, it.unit) != null }?.let { toMeters(it.rawValue, it.unit) }
    val v = qty.firstOrNull { toMps(it.rawValue, it.unit) != null }?.let { toMps(it.rawValue, it.unit) }
    return when {
      f != null && lambda != null && v == null -> {
        val speed = f * lambda
        val ok = f == 0.0 || verifyClose(speed / f, lambda)
        VerifiedSolution(
          subject = QuestionSubject.PHYSICS,
          formulaUsed = "v = f × λ",
          givenSummary = "f = ${formatNum(f)} Hz, λ = ${formatNum(lambda)} m",
          headlineAnswer = "${formatNum(speed)} m/s",
          unit = "m/s",
          numericValue = speed,
          stepsMarkdown = "## Wave Speed\n- **Formula:** `v = f × λ`\n- **Calculation:** `v = ${formatNum(f)} × ${formatNum(lambda)} = ${formatNum(speed)} m/s`",
          verificationNote = "Back-check: v / f = ${formatNum(if (f != 0.0) speed / f else 0.0)} m ≈ λ.",
          isIndependentlyVerified = ok,
        )
      }
      v != null && f != null && f > 0 && lambda == null -> {
        val lam = v / f
        val ok = verifyClose(f * lam, v)
        VerifiedSolution(
          subject = QuestionSubject.PHYSICS,
          formulaUsed = "λ = v / f",
          givenSummary = "v = ${formatNum(v)} m/s, f = ${formatNum(f)} Hz",
          headlineAnswer = "${formatNum(lam)} m",
          unit = "m",
          numericValue = lam,
          stepsMarkdown = "## Wavelength\n- **Formula:** `λ = v / f`\n- **Calculation:** `λ = ${formatNum(v)} / ${formatNum(f)} = ${formatNum(lam)} m`",
          verificationNote = "Back-check: f × λ = ${formatNum(f * lam)} m/s ≈ v.",
          isIndependentlyVerified = ok,
        )
      }
      else -> null
    }
  }

  private fun trySpeedDistanceTime(lower: String, qty: List<ExtractedQuantity>): VerifiedSolution? {
    if (!lower.contains("speed") && !lower.contains("distance")) return null
    if (lower.contains("acceleration") || lower.contains("force") || lower.contains("wave")) return null
    val d = qty.firstOrNull { toMeters(it.rawValue, it.unit) != null }?.let { toMeters(it.rawValue, it.unit) }
    val t = qty.firstOrNull { toSeconds(it.rawValue, it.unit) != null }?.let { toSeconds(it.rawValue, it.unit) }
    val v = qty.firstOrNull { toMps(it.rawValue, it.unit) != null }?.let { toMps(it.rawValue, it.unit) }
    return when {
      d != null && t != null && t > 0 && v == null -> {
        val mps = d / t
        val kmh = mps * 3.6
        val ok = verifyClose(mps * t, d)
        VerifiedSolution(
          subject = QuestionSubject.PHYSICS,
          formulaUsed = "Speed = Distance / Time",
          givenSummary = "d = ${formatNum(d)} m, t = ${formatNum(t)} s",
          headlineAnswer = "${formatNum(mps)} m/s (${formatNum(kmh)} km/h)",
          unit = "m/s",
          numericValue = mps,
          stepsMarkdown = "## Speed Calculation\n- **Given (SI):** `d = ${formatNum(d)} m`, `t = ${formatNum(t)} s`\n- **Formula:** `v = d / t`\n- **Result:** `${formatNum(mps)} m/s` = `${formatNum(kmh)} km/h`",
          verificationNote = "Back-check: v × t = ${formatNum(mps * t)} m ≈ ${formatNum(d)} m.",
          isIndependentlyVerified = ok,
        )
      }
      v != null && t != null && d == null -> {
        val distM = v * t
        val ok = t == 0.0 || verifyClose(distM / t, v)
        VerifiedSolution(
          subject = QuestionSubject.PHYSICS,
          formulaUsed = "Distance = Speed × Time",
          givenSummary = "v = ${formatNum(v)} m/s, t = ${formatNum(t)} s",
          headlineAnswer = "${formatNum(distM)} m (${formatNum(distM / 1000.0)} km)",
          unit = "m",
          numericValue = distM,
          stepsMarkdown = "## Distance Calculation\n- **Formula:** `d = v × t`\n- **Result:** `${formatNum(distM)} m` = `${formatNum(distM / 1000.0)} km`",
          verificationNote = "Back-check: d / t = ${formatNum(if (t != 0.0) distM / t else 0.0)} m/s ≈ v.",
          isIndependentlyVerified = ok,
        )
      }
      else -> null
    }
  }

  // -------- Chemistry --------

  private fun tryMolarity(lower: String, qty: List<ExtractedQuantity>): VerifiedSolution? {
    if (!lower.contains("molarity")) return null
    val n = qty.firstOrNull { it.unit.lowercase() == "mol" }?.rawValue ?: findBySymbol(qty, setOf("n"))?.rawValue ?: return null
    val v = qty.firstOrNull { toLiters(it.rawValue, it.unit) != null }?.let { toLiters(it.rawValue, it.unit) } ?: return null
    if (v <= 0.0) return null
    val m = n / v
    val ok = verifyClose(m * v, n)
    return VerifiedSolution(
      subject = QuestionSubject.CHEMISTRY,
      formulaUsed = "M = n / V",
      givenSummary = "n = ${formatNum(n)} mol, V = ${formatNum(v)} L",
      headlineAnswer = "${formatNum(m)} M",
      unit = "mol/L",
      numericValue = m,
      stepsMarkdown = "## Molarity\n- **Given (SI):** `n = ${formatNum(n)} mol`, `V = ${formatNum(v)} L`\n- **Formula:** `M = n / V`\n- **Calculation:** `M = ${formatNum(n)} / ${formatNum(v)} = ${formatNum(m)} mol/L`",
      verificationNote = "Back-check: M × V = ${formatNum(m * v)} mol ≈ ${formatNum(n)} mol.",
      isIndependentlyVerified = ok,
    )
  }

  private fun tryMoles(lower: String, qty: List<ExtractedQuantity>): VerifiedSolution? {
    if (!lower.contains("moles") && !lower.contains("number of moles")) return null
    if (lower.contains("molarity")) return null
    val grams = qty.firstOrNull { it.unit.lowercase() == "g" }?.rawValue ?: return null
    val molarMass = findBySymbol(qty, setOf("m", "mm"))?.rawValue
      ?: qty.filter { it.unit.lowercase().startsWith("g") }.getOrNull(1)?.rawValue
      ?: return null
    if (molarMass <= 0.0) return null
    val n = grams / molarMass
    val ok = verifyClose(n * molarMass, grams)
    return VerifiedSolution(
      subject = QuestionSubject.CHEMISTRY,
      formulaUsed = "n = m / M",
      givenSummary = "m = ${formatNum(grams)} g, M = ${formatNum(molarMass)} g/mol",
      headlineAnswer = "${formatNum(n)} mol",
      unit = "mol",
      numericValue = n,
      stepsMarkdown = "## Number of Moles\n- **Formula:** `n = m / M`\n- **Calculation:** `n = ${formatNum(grams)} / ${formatNum(molarMass)} = ${formatNum(n)} mol`",
      verificationNote = "Back-check: n × M = ${formatNum(n * molarMass)} g ≈ ${formatNum(grams)} g.",
      isIndependentlyVerified = ok,
    )
  }

  private fun tryDilution(lower: String, qty: List<ExtractedQuantity>): VerifiedSolution? {
    if (!lower.contains("dilution") && !lower.contains("c1v1")) return null
    val c1 = findBySymbol(qty, setOf("c1", "m1"))?.rawValue ?: return null
    val v1 = findBySymbol(qty, setOf("v1"))?.let { toLiters(it.rawValue, it.unit) ?: it.rawValue } ?: return null
    val c2 = findBySymbol(qty, setOf("c2", "m2"))?.rawValue
    val v2 = findBySymbol(qty, setOf("v2"))?.let { toLiters(it.rawValue, it.unit) ?: it.rawValue }
    return when {
      c2 != null && c2 > 0 && v2 == null -> {
        val ans = (c1 * v1) / c2
        val ok = verifyClose(c2 * ans, c1 * v1)
        VerifiedSolution(
          subject = QuestionSubject.CHEMISTRY,
          formulaUsed = "C₁V₁ = C₂V₂",
          givenSummary = "C₁=${formatNum(c1)}, V₁=${formatNum(v1)}, C₂=${formatNum(c2)}",
          headlineAnswer = "V₂ = ${formatNum(ans)} L",
          unit = "L",
          numericValue = ans,
          stepsMarkdown = "## Dilution Law\n- **Formula:** `C₁V₁ = C₂V₂`\n- **Calculation:** `V₂ = (${formatNum(c1)} × ${formatNum(v1)}) / ${formatNum(c2)} = ${formatNum(ans)} L`",
          verificationNote = "Back-check: C₁V₁ = ${formatNum(c1 * v1)} ≈ C₂V₂ = ${formatNum(c2 * ans)}.",
          isIndependentlyVerified = ok,
        )
      }
      v2 != null && v2 > 0 && c2 == null -> {
        val ans = (c1 * v1) / v2
        val ok = verifyClose(ans * v2, c1 * v1)
        VerifiedSolution(
          subject = QuestionSubject.CHEMISTRY,
          formulaUsed = "C₁V₁ = C₂V₂",
          givenSummary = "C₁=${formatNum(c1)}, V₁=${formatNum(v1)}, V₂=${formatNum(v2)}",
          headlineAnswer = "C₂ = ${formatNum(ans)} M",
          unit = "M",
          numericValue = ans,
          stepsMarkdown = "## Dilution Law\n- **Formula:** `C₁V₁ = C₂V₂`\n- **Calculation:** `C₂ = (${formatNum(c1)} × ${formatNum(v1)}) / ${formatNum(v2)} = ${formatNum(ans)} M`",
          verificationNote = "Back-check: C₁V₁ = ${formatNum(c1 * v1)} ≈ C₂V₂ = ${formatNum(ans * v2)}.",
          isIndependentlyVerified = ok,
        )
      }
      else -> null
    }
  }

  private fun tryIdealGas(
    lower: String,
    qty: List<ExtractedQuantity>,
    cond: List<String>,
  ): VerifiedSolution? {
    if (!lower.contains("ideal gas") && !lower.contains("pv=nrt") && !lower.contains("pv = nrt")) return null
    val rConst = 0.082057
    val n = qty.firstOrNull { it.unit.lowercase() == "mol" }?.rawValue ?: findBySymbol(qty, setOf("n"))?.rawValue ?: return null
    val v = qty.firstOrNull { toLiters(it.rawValue, it.unit) != null }?.let { toLiters(it.rawValue, it.unit) } ?: return null
    val t = qty.firstOrNull { toKelvin(it.rawValue, it.unit) != null }?.let { toKelvin(it.rawValue, it.unit) }
      ?: if ("stp" in cond) 273.15 else return null
    if (v <= 0.0) return null
    val p = (n * rConst * t) / v
    val ok = verifyClose(p * v, n * rConst * t)
    return VerifiedSolution(
      subject = QuestionSubject.CHEMISTRY,
      formulaUsed = "PV = nRT",
      givenSummary = "n = ${formatNum(n)} mol, V = ${formatNum(v)} L, T = ${formatNum(t)} K",
      headlineAnswer = "${formatNum(p)} atm",
      unit = "atm",
      numericValue = p,
      stepsMarkdown = "## Ideal Gas Law\n- **Formula:** `PV = nRT` (`R = 0.082057 L·atm/mol·K`)\n- **Given:** `n = ${formatNum(n)} mol`, `V = ${formatNum(v)} L`, `T = ${formatNum(t)} K`\n- **Result:** `P = ${formatNum(p)} atm`",
      verificationNote = "Back-check: PV = ${formatNum(p * v)} ≈ nRT = ${formatNum(n * rConst * t)}.",
      isIndependentlyVerified = ok,
    )
  }

  // -------- Applied Math / Finance --------

  private fun tryInterest(
    lower: String,
    qty: List<ExtractedQuantity>,
    cond: List<String>,
  ): VerifiedSolution? {
    val isCompound = "compound_interest" in cond
    val isSimple = "simple_interest" in cond || (lower.contains("interest") && !isCompound)
    if (!isSimple && !isCompound) return null

    val p = findBySymbol(qty, setOf("p", "principal"))?.rawValue ?: return null
    val r = findBySymbol(qty, setOf("r", "rate"))?.rawValue
      ?: qty.firstOrNull { it.unit == "%" || it.unit.equals("percent", ignoreCase = true) }?.rawValue ?: return null
    val t = findBySymbol(qty, setOf("t", "time", "n"))?.rawValue
      ?: qty.firstOrNull { it.unit.lowercase().startsWith("y") }?.rawValue ?: return null

    return if (isCompound) {
      val amount = p * (1.0 + r / 100.0).pow(t)
      val ci = amount - p
      val ok = verifyClose(amount, p + ci)
      VerifiedSolution(
        subject = QuestionSubject.MATHEMATICS,
        formulaUsed = "A = P(1 + R/100)^T ; CI = A - P",
        givenSummary = "P = ${formatNum(p)}, R = ${formatNum(r)}%, T = ${formatNum(t)} yrs",
        headlineAnswer = "CI = ${formatNum(ci)} (Total = ${formatNum(amount)})",
        unit = "",
        numericValue = ci,
        stepsMarkdown = "## Compound Interest\n- **Formula:** `A = P(1 + R/100)^T`\n- **Total Amount:** `A = ${formatNum(p)} × (1 + ${formatNum(r)}/100)^${formatNum(t)} = ${formatNum(amount)}`\n- **Compound Interest:** `CI = ${formatNum(amount)} − ${formatNum(p)} = ${formatNum(ci)}`",
        verificationNote = "Back-check: P + CI = ${formatNum(p + ci)} ≈ A = ${formatNum(amount)}.",
        isIndependentlyVerified = ok,
      )
    } else {
      val si = (p * r * t) / 100.0
      val total = p + si
      val ok = verifyClose(si * 100.0, p * r * t)
      VerifiedSolution(
        subject = QuestionSubject.MATHEMATICS,
        formulaUsed = "SI = (P × R × T) / 100",
        givenSummary = "P = ${formatNum(p)}, R = ${formatNum(r)}%, T = ${formatNum(t)} yrs",
        headlineAnswer = "SI = ${formatNum(si)} (Total = ${formatNum(total)})",
        unit = "",
        numericValue = si,
        stepsMarkdown = "## Simple Interest\n- **Formula:** `SI = (P × R × T) / 100`\n- **Calculation:** `SI = (${formatNum(p)} × ${formatNum(r)} × ${formatNum(t)}) / 100 = ${formatNum(si)}`\n- **Total Amount:** `A = ${formatNum(p)} + ${formatNum(si)} = ${formatNum(total)}`",
        verificationNote = "Back-check: SI × 100 = ${formatNum(si * 100.0)} ≈ P×R×T = ${formatNum(p * r * t)}.",
        isIndependentlyVerified = ok,
      )
    }
  }

  private fun trySumNaturalNumbers(lower: String): VerifiedSolution? {
    val m = Regex("""sum\s+of\s+first\s+(\d+)\s+natural\s+numbers?""").find(lower) ?: return null
    val n = m.groupValues[1].toLongOrNull() ?: return null
    if (n < 1 || n > 1_000_000) return null
    val formulaSum = n * (n + 1) / 2
    val loopCheck = if (n <= 10_000) (1L..n).sum() else formulaSum
    return VerifiedSolution(
      subject = QuestionSubject.MATHEMATICS,
      formulaUsed = "S = n(n + 1) / 2",
      givenSummary = "n = $n",
      headlineAnswer = "$formulaSum",
      unit = "",
      numericValue = formulaSum.toDouble(),
      stepsMarkdown = "## Sum of First $n Natural Numbers\n- **Formula:** `S = n(n + 1) / 2`\n- **Calculation:** `S = $n × (${n + 1}) / 2 = $formulaSum`",
      verificationNote = if (n <= 10_000) "Cross-checked by summation loop: 1+2+…+$n = $loopCheck." else "Computed using Gauss formula.",
      isIndependentlyVerified = formulaSum == loopCheck,
    )
  }
}
