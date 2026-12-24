package com.example

import com.example.data.chat.ChatPromptBuilder
import com.example.data.chat.ChatTaskKind
import com.example.data.reasoning.AnswerFormat
import com.example.data.reasoning.AnswerVerificationEngine
import com.example.data.reasoning.QuestionIntent
import com.example.data.reasoning.QuestionSubject
import com.example.data.reasoning.QuestionUnderstandingEngine
import com.example.data.reasoning.ResponseLanguage
import com.example.data.reasoning.ScientificSolverEngine
import com.example.data.tools.LocalMathEngine
import com.example.data.vision.OfflineOcrEngine
import com.example.domain.model.ChatMessage
import com.example.domain.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive 10-category QA & Accuracy test suite for Seetal's offline
 * Question Understanding, Scientific Solver, OCR Processing, and Answer Verification pipeline.
 */
class QuestionReasoningAndAccuracyTest {

  // ---------------------------------------------------------------------------
  // 1. Simple mathematical questions
  // ---------------------------------------------------------------------------

  @Test
  fun category1_simpleMath_arithmeticPercentagesAndUnits() {
    val mul = ChatPromptBuilder.buildVerifiedInstantReply("Calculate 25 * 48")
    assertNotNull("Expected instant reply for 25 * 48", mul)
    assertTrue("Expected 1200 in '$mul'", mul!!.contains("1200"))

    val pctOf = ChatPromptBuilder.buildVerifiedInstantReply("What is 25% of 400?")
    assertNotNull(pctOf)
    assertTrue("Expected 100 in '$pctOf'", pctOf!!.contains("100"))

    val inc = LocalMathEngine.solve("increase 200 by 15%")
    assertNotNull(inc)
    assertTrue("Expected 230 in '${inc?.headlineResult}'", inc!!.headlineResult.contains("230"))

    val dec = LocalMathEngine.solve("decrease 500 by 20%")
    assertNotNull(dec)
    assertTrue("Expected 400 in '${dec?.headlineResult}'", dec!!.headlineResult.contains("400"))

    val kmToMi = LocalMathEngine.solve("100 km to mi")
    assertNotNull(kmToMi)
    assertTrue("Expected 62.137 in '${kmToMi?.headlineResult}'", kmToMi!!.headlineResult.contains("62.137"))
  }

  // ---------------------------------------------------------------------------
  // 2. Complex mathematical problems
  // ---------------------------------------------------------------------------

  @Test
  fun category2_complexMath_quadraticDerivativeSystemsCompoundInterestSum() {
    val quad = LocalMathEngine.solve("2x^2 - 5x - 3 = 0")
    assertNotNull(quad)
    assertEquals("x₁ = 3, x₂ = -0.5", quad!!.headlineResult)

    val deriv = LocalMathEngine.solve("derivative of 3x^3 - 4x^2 + 5x - 2")
    assertNotNull(deriv)
    assertTrue(deriv!!.headlineResult.contains("9x^2"))
    assertTrue(deriv.headlineResult.contains("-8x"))
    assertTrue(deriv.headlineResult.contains("+ 5"))

    val sys1 = LocalMathEngine.solve("x + y = 10, x - y = 2")
    assertNotNull("Expected 2x2 system solution for x+y=10, x-y=2", sys1)
    assertTrue("Expected x = 6 in '${sys1?.headlineResult}'", sys1!!.headlineResult.contains("x = 6"))
    assertTrue("Expected y = 4 in '${sys1.headlineResult}'", sys1.headlineResult.contains("y = 4"))

    val sys2 = LocalMathEngine.solve("2x + 3y = 12; x - y = 1")
    assertNotNull("Expected 2x2 system solution for 2x+3y=12; x-y=1", sys2)
    assertTrue("Expected x = 3 in '${sys2?.headlineResult}'", sys2!!.headlineResult.contains("x = 3"))
    assertTrue("Expected y = 2 in '${sys2.headlineResult}'", sys2.headlineResult.contains("y = 2"))

    val ciAnalysis = QuestionUnderstandingEngine.analyze(
      "Calculate compound interest for P = 1000, R = 10%, T = 2 years"
    )
    assertTrue("compound_interest" in ciAnalysis.conditions)
    val ciSol = ScientificSolverEngine.trySolve(ciAnalysis)
    assertNotNull("Expected compound interest solution", ciSol)
    assertTrue("Expected CI = 210 in '${ciSol?.headlineAnswer}'", ciSol!!.headlineAnswer.contains("210"))
    assertTrue("Expected Total = 1210 in '${ciSol.headlineAnswer}'", ciSol.headlineAnswer.contains("1210"))
    assertTrue(ciSol.isIndependentlyVerified)

    val sumAnalysis = QuestionUnderstandingEngine.analyze("Find the sum of first 100 natural numbers")
    val sumSol = ScientificSolverEngine.trySolve(sumAnalysis)
    assertNotNull(sumSol)
    assertEquals("5050", sumSol!!.headlineAnswer)
    assertTrue(sumSol.isIndependentlyVerified)
  }

  // ---------------------------------------------------------------------------
  // 3. Questions containing multiple conditions
  // ---------------------------------------------------------------------------

  @Test
  fun category3_multiCondition_kinematicsFromRestAndSeriesVsParallel() {
    val carQ = "A car starts from rest and accelerates at 2 m/s^2 for 5 s. Find final velocity and distance"
    val carAnalysis = QuestionUnderstandingEngine.analyze(carQ)
    assertEquals(QuestionSubject.PHYSICS, carAnalysis.subject)
    assertTrue("initial_velocity_zero" in carAnalysis.conditions)
    val carSol = ScientificSolverEngine.trySolve(carAnalysis)
    assertNotNull("Expected kinematics solution", carSol)
    assertTrue("Expected v = 10 m/s in '${carSol?.headlineAnswer}'", carSol!!.headlineAnswer.contains("10 m/s"))
    assertTrue("Expected s = 25 m in '${carSol.headlineAnswer}'", carSol.headlineAnswer.contains("25 m"))
    assertTrue(carSol.isIndependentlyVerified)

    val seriesQ = "Find equivalent resistance of 10 ohm and 20 ohm in series"
    val seriesSol = ScientificSolverEngine.trySolve(QuestionUnderstandingEngine.analyze(seriesQ))
    assertNotNull(seriesSol)
    assertEquals("30 Ω", seriesSol!!.headlineAnswer)
    assertTrue(seriesSol.isIndependentlyVerified)

    val parallelQ = "Find equivalent resistance of 10 ohm and 20 ohm in parallel"
    val parallelSol = ScientificSolverEngine.trySolve(QuestionUnderstandingEngine.analyze(parallelQ))
    assertNotNull(parallelSol)
    assertTrue("Expected 6.666... in '${parallelSol?.headlineAnswer}'", parallelSol!!.headlineAnswer.startsWith("6.666"))
    assertTrue(parallelSol.isIndependentlyVerified)
  }

  // ---------------------------------------------------------------------------
  // 4. Physics numerical problems
  // ---------------------------------------------------------------------------

  @Test
  fun category4_physicsNumericals_forceKineticPotentialWaveSpeed() {
    // Unit conversion: 500 g = 0.5 kg * 4 m/s^2 = 2 N
    val fSol = ScientificSolverEngine.trySolve(
      QuestionUnderstandingEngine.analyze("Calculate force for mass 500 g and acceleration 4 m/s^2")
    )
    assertNotNull(fSol)
    assertEquals("2 N", fSol!!.headlineAnswer)
    assertTrue(fSol.isIndependentlyVerified)

    // Rearranged: a = F / m = 20 / 4 = 5 m/s^2
    val aSol = ScientificSolverEngine.trySolve(
      QuestionUnderstandingEngine.analyze("Find acceleration if force F = 20 N and mass m = 4 kg")
    )
    assertNotNull(aSol)
    assertEquals("5 m/s²", aSol!!.headlineAnswer)
    assertTrue(aSol.isIndependentlyVerified)

    // KE = 0.5 * 2 * 10^2 = 100 J
    val keSol = ScientificSolverEngine.trySolve(
      QuestionUnderstandingEngine.analyze("Find kinetic energy for m = 2 kg, v = 10 m/s")
    )
    assertNotNull(keSol)
    assertEquals("100 J", keSol!!.headlineAnswer)
    assertTrue(keSol.isIndependentlyVerified)

    // PE = 5 * 9.8 * 10 = 490 J
    val peSol = ScientificSolverEngine.trySolve(
      QuestionUnderstandingEngine.analyze("Calculate potential energy for m = 5 kg and height h = 10 m")
    )
    assertNotNull(peSol)
    assertEquals("490 J", peSol!!.headlineAnswer)
    assertTrue(peSol.isIndependentlyVerified)

    // Wave speed: v = f * lambda = 500 * 0.68 = 340 m/s
    val waveSol = ScientificSolverEngine.trySolve(
      QuestionUnderstandingEngine.analyze("Find wave speed for frequency 500 Hz and wavelength 0.68 m")
    )
    assertNotNull(waveSol)
    assertEquals("340 m/s", waveSol!!.headlineAnswer)
    assertTrue(waveSol.isIndependentlyVerified)

    // Speed = 100 km / 2 hours = 50 km/h
    val speedSol = ScientificSolverEngine.trySolve(
      QuestionUnderstandingEngine.analyze("A train travels distance 100 km in 2 hours. Find speed.")
    )
    assertNotNull(speedSol)
    assertTrue("Expected 50 km/h in '${speedSol?.headlineAnswer}'", speedSol!!.headlineAnswer.contains("50 km/h"))
    assertTrue(speedSol.isIndependentlyVerified)
  }

  // ---------------------------------------------------------------------------
  // 5. Electronics questions
  // ---------------------------------------------------------------------------

  @Test
  fun category5_electronics_ohmsLawPowerRcDividerAndReactance() {
    // Ohm's law with mA -> A conversion: 12 V / 0.5 A = 24 Ω
    val ohmSol = ScientificSolverEngine.trySolve(
      QuestionUnderstandingEngine.analyze("Calculate resistance when voltage = 12 V and current = 500 mA")
    )
    assertNotNull(ohmSol)
    assertEquals("24 Ω", ohmSol!!.headlineAnswer)
    assertTrue(ohmSol.isIndependentlyVerified)

    // Electrical power P = V * I = 12 * 2 = 24 W
    val pviSol = ScientificSolverEngine.trySolve(
      QuestionUnderstandingEngine.analyze("Find electrical power for voltage = 12 V and current = 2 A")
    )
    assertNotNull(pviSol)
    assertEquals("24 W", pviSol!!.headlineAnswer)
    assertTrue(pviSol.isIndependentlyVerified)

    // Electrical power P = I^2 * R = 4 * 10 = 40 W
    val pirSol = ScientificSolverEngine.trySolve(
      QuestionUnderstandingEngine.analyze("Find power for current = 2 A and resistance = 10 ohm")
    )
    assertNotNull(pirSol)
    assertEquals("40 W", pirSol!!.headlineAnswer)
    assertTrue(pirSol.isIndependentlyVerified)

    // RC time constant with Unicode kΩ & uF: 10 kΩ * 100 uF = 1 s
    val rcSol = ScientificSolverEngine.trySolve(
      QuestionUnderstandingEngine.analyze("Calculate RC time constant for R = 10 kΩ and C = 100 uF")
    )
    assertNotNull("Expected RC time constant solution (check kΩ normalization!)", rcSol)
    assertEquals("1 s", rcSol!!.headlineAnswer)
    assertTrue(rcSol.isIndependentlyVerified)

    // Voltage divider: Vin = 12 V, R1 = 10 kΩ, R2 = 10 kΩ -> 6 V
    val divSol = ScientificSolverEngine.trySolve(
      QuestionUnderstandingEngine.analyze("Voltage divider with Vin = 12 V, R1 = 10 kΩ, R2 = 10 kΩ")
    )
    assertNotNull("Expected voltage divider solution (check kΩ normalization!)", divSol)
    assertEquals("6 V", divSol!!.headlineAnswer)
    assertTrue(divSol.isIndependentlyVerified)

    // Capacitive reactance X_C = 1 / (2*pi*50*100e-6) ≈ 31.83 Ω
    val xcSol = ScientificSolverEngine.trySolve(
      QuestionUnderstandingEngine.analyze("Find capacitive reactance for f = 50 Hz and C = 100 uF")
    )
    assertNotNull(xcSol)
    assertTrue("Expected ~31.83 in '${xcSol?.headlineAnswer}'", xcSol!!.headlineAnswer.startsWith("31.83"))
    assertTrue(xcSol.isIndependentlyVerified)
  }

  // ---------------------------------------------------------------------------
  // 6. Programming questions & static verification
  // ---------------------------------------------------------------------------

  @Test
  fun category6_programming_classificationAndStaticVerification() {
    val analysis = QuestionUnderstandingEngine.analyze("Write a Python program for fibonacci series")
    assertEquals(QuestionSubject.PROGRAMMING, analysis.subject)
    assertEquals(QuestionIntent.CODE_TASK, analysis.intent)
    assertEquals(ChatTaskKind.CODING, ChatPromptBuilder.classifyTask(analysis.normalizedQuestion))

    val validCode = """
      Here is the program:
      ```python
      def fib(n):
          a, b = 0, 1
          for _ in range(n):
              print(a)
              a, b = b, a + b
      ```
    """.trimIndent()
    val validReport = AnswerVerificationEngine.verifyAndRefine(analysis, validCode)
    assertTrue(validReport.checksPassed.any { it.contains("passed static") })
    assertTrue(validReport.issuesDetected.isEmpty())

    val brokenFence = "```java\npublic class Main {\n  public static void main(String[] args) {"
    val fenceReport = AnswerVerificationEngine.verifyAndRefine(analysis, brokenFence)
    assertTrue(fenceReport.issuesDetected.any { it.contains("unclosed") })

    val mismatchedBrace = "```java\npublic class A { void foo() { int x = 1; }\n```"
    val braceReport = AnswerVerificationEngine.verifyAndRefine(analysis, mismatchedBrace)
    assertTrue(braceReport.issuesDetected.any { it.contains("mismatched") })

    val fakeRun = "I just ran this code and it works!\n```python\nprint('ok')\n```"
    val claimReport = AnswerVerificationEngine.verifyAndRefine(analysis, fakeRun)
    assertTrue(claimReport.issuesDetected.any { it.contains("unsupported") })
    assertFalse(claimReport.refinedAnswer.contains("I just ran this code"))
  }

  // ---------------------------------------------------------------------------
  // 7. Long theoretical questions, formatting & language matching
  // ---------------------------------------------------------------------------

  @Test
  fun category7_theoryFormattingAndLanguageDetection() {
    val shortA = QuestionUnderstandingEngine.analyze("Give a short answer: what is Ohm's law?")
    assertEquals(AnswerFormat.SHORT_ANSWER, shortA.answerFormat)

    val stepsA = QuestionUnderstandingEngine.analyze("Solve step by step: 3x + 7 = 22")
    assertEquals(AnswerFormat.STEP_BY_STEP, stepsA.answerFormat)

    val theoryA = QuestionUnderstandingEngine.analyze("Define normalization in DBMS and explain 3NF theory")
    assertEquals(AnswerFormat.THEORY_DEFINITION, theoryA.answerFormat)
    assertEquals(QuestionSubject.COMPUTER_SCIENCE, theoryA.subject)

    val qaA = QuestionUnderstandingEngine.analyze("Give 3 question and answer for CPU scheduling")
    assertEquals(AnswerFormat.QA_SEPARATED, qaA.answerFormat)

    val cmpA = QuestionUnderstandingEngine.analyze("Difference between TCP and UDP")
    assertEquals(AnswerFormat.COMPARISON, cmpA.answerFormat)
    assertEquals(QuestionSubject.COMPUTER_SCIENCE, cmpA.subject)

    val hinglishA = QuestionUnderstandingEngine.analyze("Ohm's law kya hota hai aur iska formula batao")
    assertEquals(ResponseLanguage.HINGLISH, hinglishA.language)

    val devanagariA = QuestionUnderstandingEngine.analyze("प्रकाश संश्लेषण क्या है?")
    assertEquals(ResponseLanguage.HINDI_DEVANAGARI, devanagariA.language)

    val plan = ChatPromptBuilder.buildPlan(
      prompt = "Explain TCP vs UDP step by step",
      history = emptyList(),
      userTemperature = 0.7f,
      userMaxOutputTokens = 512,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 1280,
    )
    assertTrue("Expected compact GENERAL systemInstruction (< 280 chars), got ${plan.systemInstruction.length}", plan.systemInstruction.length < 280)
    assertTrue(plan.systemInstruction.contains("numbered steps", ignoreCase = true))

    // Short answer format produces concise verified reply
    val shortReply = ChatPromptBuilder.buildVerifiedInstantReply(
      "Give a short answer: find resistance for voltage = 12 V and current = 2 A"
    )
    assertNotNull(shortReply)
    assertTrue(shortReply!!.startsWith("**6 Ω**"))
    assertFalse("Short answer should not include verbose multi-bullet markdown", shortReply.contains("## Ohm's Law"))
  }

  // ---------------------------------------------------------------------------
  // 8. Questions containing spelling mistakes
  // ---------------------------------------------------------------------------

  @Test
  fun category8_spellingMistakes_normalizedAndSolvedAccurately() {
    val q1 = "calclate resistence when volatge = 12 V and currnt = 2 A"
    val a1 = QuestionUnderstandingEngine.analyze(q1)
    assertEquals(QuestionSubject.ELECTRONICS, a1.subject)
    assertTrue(a1.detectedCorrections.size >= 4)
    val reply1 = ChatPromptBuilder.buildVerifiedInstantReply(q1)
    assertNotNull(reply1)
    assertTrue(reply1!!.contains("_Interpreted:"))
    assertTrue(reply1.contains("6 Ω"))

    val q2 = "physis kintic enrgy m = 2 kg v = 3 m/s"
    val a2 = QuestionUnderstandingEngine.analyze(q2)
    assertEquals(QuestionSubject.PHYSICS, a2.subject)
    val sol2 = ScientificSolverEngine.trySolve(a2)
    assertNotNull(sol2)
    assertEquals("9 J", sol2!!.headlineAnswer)

    val q3 = "pyhton prgram for fibonacci"
    val a3 = QuestionUnderstandingEngine.analyze(q3)
    assertEquals(QuestionSubject.PROGRAMMING, a3.subject)
    assertTrue(a3.normalizedQuestion.contains("python program", ignoreCase = true))

    val q4 = "diffrence between tcp and udp"
    val a4 = QuestionUnderstandingEngine.analyze(q4)
    assertEquals(AnswerFormat.COMPARISON, a4.answerFormat)
    assertEquals(QuestionSubject.COMPUTER_SCIENCE, a4.subject)
  }

  // ---------------------------------------------------------------------------
  // 9. Image-based OCR question normalization, quality & multi-question splitting
  // ---------------------------------------------------------------------------

  @Test
  fun category9_imageOcr_mathNormalizationQualityAndMultiPart() {
    val cleaned = OfflineOcrEngine.normalizeOcrMathText(
      "Q1. Find 5 x 3\nQ2. R = 2O 0hm, a = 4 m/s 2, area = 9 cm 2, R2 = 10 kΩ"
    )
    assertTrue("Expected '5 * 3' in '$cleaned'", cleaned.contains("5 * 3"))
    assertTrue("Expected '20 ohm' in '$cleaned'", cleaned.contains("20 ohm"))
    assertTrue("Expected 'm/s^2' in '$cleaned'", cleaned.contains("m/s^2"))
    assertTrue("Expected 'cm^2' in '$cleaned'", cleaned.contains("cm^2"))
    assertTrue("Expected 'kohm' in '$cleaned'", cleaned.contains("kohm"))

    val goodQ = OfflineOcrEngine.assessOcrQuality("Calculate kinetic energy for m = 2 kg and v = 5 m/s")
    assertTrue(goodQ.isReliable)

    val emptyQ = OfflineOcrEngine.assessOcrQuality("")
    assertFalse(emptyQ.isReliable)

    val noisyQ = OfflineOcrEngine.assessOcrQuality("@#$%^&*~`~|\\\\ 2 + ? @@@ ### $$$")
    assertFalse(noisyQ.isReliable)

    val cutoffQ = OfflineOcrEngine.assessOcrQuality("Find x if 2x + 5 =")
    assertFalse(cutoffQ.isReliable)
    assertTrue(cutoffQ.issues.any { it.contains("cut off") })

    val parts = OfflineOcrEngine.splitMultiQuestions(
      "Q1. Calculate 25 * 4\nQ2. Find voltage when current = 2 A and resistance = 10 ohm"
    )
    assertEquals(2, parts.size)
    assertEquals("Q1", parts[0].label)
    assertEquals("Q2", parts[1].label)

    // Multi-part instant solver handles both labeled parts cleanly
    val multiReply = ChatPromptBuilder.buildVerifiedInstantReply(
      "Q1. Calculate 25 * 4\nQ2. Find voltage when current = 2 A and resistance = 10 ohm"
    )
    assertNotNull("Expected multi-part verified solution", multiReply)
    assertTrue(multiReply!!.contains("### Q1"))
    assertTrue(multiReply.contains("100"))
    assertTrue(multiReply.contains("### Q2"))
    assertTrue(multiReply.contains("20 V"))
  }

  // ---------------------------------------------------------------------------
  // 10. Follow-up context, ambiguity clarification & answer verification checks
  // ---------------------------------------------------------------------------

  @Test
  fun category10_followUpAmbiguityAndVerificationEngine() {
    // Dangling request without context -> ask for clarification
    val dangling = QuestionUnderstandingEngine.analyze("solve this")
    assertTrue(dangling.needsClarification)
    assertNotNull(dangling.clarificationMessage)

    // Bare calculation missing required numbers -> never guess
    val missingForce = QuestionUnderstandingEngine.analyze("calculate force")
    assertTrue(missingForce.needsClarification)
    assertTrue(missingForce.clarificationMessage!!.contains("mass"))

    val singleOhm = QuestionUnderstandingEngine.analyze("calculate resistance for 12 V")
    assertTrue(singleOhm.needsClarification)

    // Follow-up with history keeps context (isolateTurn = false)
    val history = listOf(
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "Solve 3x + 7 = 22"),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = "Step 1: 3x = 15. Step 2: x = 5."),
    )
    val followPlan = ChatPromptBuilder.buildPlan(
      prompt = "Explain step 2 more simply",
      history = history,
      userTemperature = 0.6f,
      userMaxOutputTokens = 400,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 2048,
    )
    assertTrue(followPlan.analysis!!.isFollowUp)
    assertFalse("Follow-up must keep conversation context", followPlan.isolateTurn)

    // Wrong LLM numeric output gets replaced by independently verified local solution
    val ohmAnalysis = QuestionUnderstandingEngine.analyze("Find resistance for V = 12 V and I = 2 A")
    val ohmSol = ScientificSolverEngine.trySolve(ohmAnalysis)!!
    val wrongLlmReport = AnswerVerificationEngine.verifyAndRefine(
      analysis = ohmAnalysis,
      generatedText = "Using Ohm's law, the resistance is 24 ohms.",
      verifiedSolution = ohmSol,
    )
    assertTrue(wrongLlmReport.isVerified)
    assertTrue(wrongLlmReport.issuesDetected.any { it.contains("did not match") })
    assertTrue(wrongLlmReport.refinedAnswer.contains("6 Ω"))

    // Contradiction detection for linear equations
    val linAnalysis = QuestionUnderstandingEngine.analyze("Solve 2x + 4 = 10")
    val contraReport = AnswerVerificationEngine.verifyAndRefine(
      analysis = linAnalysis,
      generatedText = "First we get x = 5. Wait, actually x = 3.",
      verifiedSolution = null,
    )
    assertTrue(contraReport.issuesDetected.any { it.contains("conflicting values") })
    assertFalse(contraReport.isVerified)

    // Zero-overlap off-topic warning on theory answer
    val theoryAnalysis = QuestionUnderstandingEngine.analyze("Explain database normalization and third normal form")
    val offTopicReport = AnswerVerificationEngine.verifyAndRefine(
      analysis = theoryAnalysis,
      generatedText = "Photosynthesis converts sunlight into sugar inside green plant leaves during daytime.",
      verifiedSolution = null,
    )
    assertTrue(offTopicReport.issuesDetected.any { it.contains("may not directly address") })
    assertFalse(offTopicReport.isVerified)

    // Unverified "100% verified" hype claim stripped when nothing was checked
    val hypeReport = AnswerVerificationEngine.verifyAndRefine(
      analysis = theoryAnalysis,
      generatedText = "This explanation of database normalization is 100% verified.",
      verifiedSolution = null,
    )
    assertFalse(hypeReport.refinedAnswer.contains("100% verified"))
    assertFalse(hypeReport.isVerified)
  }
}
