package com.example

import com.example.data.ai.ConversationContextManager
import com.example.data.chat.ChatPromptBuilder
import com.example.data.chat.ChatTaskKind
import com.example.data.reasoning.AnswerConfidence
import com.example.data.reasoning.AnswerVerificationEngine
import com.example.data.reasoning.CommonSenseEngine
import com.example.data.reasoning.CommonSenseKind
import com.example.data.reasoning.ContextResolver
import com.example.data.reasoning.QuestionSubject
import com.example.data.reasoning.QuestionUnderstandingEngine
import com.example.data.reasoning.ScientificSolverEngine
import com.example.domain.model.ChatMessage
import com.example.domain.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for Section 9: Common Sense Reasoning, General-Purpose Open-Ended Understanding,
 * Intelligent Unknown-Answer Detection, Hallucination Reduction, Contextual Follow-Ups,
 * and the 4-Tier Answer Quality Decision System.
 */
class CommonSenseAndConfidenceTest {

  // ---------------------------------------------------------------------------
  // A. Everyday Common Sense & Practical Cause-and-Effect
  // ---------------------------------------------------------------------------

  @Test
  fun commonSense_everydaySituationsAndSafety() {
    val rain = ChatPromptBuilder.buildVerifiedInstantReply(
      "If it is raining outside, should I take an umbrella?"
    )
    assertNotNull(rain)
    assertTrue("Expected Yes + dry in '$rain'", rain!!.contains("Yes", ignoreCase = true) && rain.contains("dry", ignoreCase = true))

    val rainHi = ChatPromptBuilder.buildVerifiedInstantReply(
      "Agar baahar barish ho rahi hai to kya umbrella lena chahiye?"
    )
    assertNotNull(rainHi)
    assertTrue(rainHi!!.contains("Haan", ignoreCase = true))

    val elecFire = ChatPromptBuilder.buildVerifiedInstantReply(
      "Should I pour water on an electrical fire?"
    )
    assertNotNull(elecFire)
    assertTrue(elecFire!!.contains("never pour water", ignoreCase = true))

    val greaseFire = ChatPromptBuilder.buildVerifiedInstantReply(
      "Can I use water to put out a grease fire?"
    )
    assertNotNull(greaseFire)
    assertTrue(greaseFire!!.contains("No", ignoreCase = true))

    val wetPhone = ChatPromptBuilder.buildVerifiedInstantReply(
      "My phone fell in water and is wet, should I charge it right now?"
    )
    assertNotNull(wetPhone)
    assertTrue(wetPhone!!.contains("do not plug in or charge", ignoreCase = true))

    val deadBattery = ChatPromptBuilder.buildVerifiedInstantReply(
      "Can my phone work normally at 0% dead battery without charging?"
    )
    assertNotNull(deadBattery)
    assertTrue(deadBattery!!.contains("No", ignoreCase = true) && deadBattery.contains("charge", ignoreCase = true))

    val expiredMilk = ChatPromptBuilder.buildVerifiedInstantReply(
      "Is it safe to drink expired milk?"
    )
    assertNotNull(expiredMilk)
    assertTrue(expiredMilk!!.contains("safer not to consume", ignoreCase = true))
  }

  // ---------------------------------------------------------------------------
  // A2. Logical Deductions & Unrealistic / Contradictory Premises
  // ---------------------------------------------------------------------------

  @Test
  fun commonSense_logicalDeductionsAndImpossiblePremises() {
    val taller = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze(
        "If Alice is taller than Bob and Bob is taller than Carol, who is the tallest?"
      )
    )
    assertEquals(CommonSenseKind.LOGIC_DEDUCTION, taller.kind)
    assertEquals(AnswerConfidence.HIGH_CONFIDENCE, taller.confidence)
    assertTrue(taller.response.contains("Alice"))

    val shortest = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze(
        "If Alice is taller than Bob and Bob is taller than Carol, who is the shortest?"
      )
    )
    assertEquals(CommonSenseKind.LOGIC_DEDUCTION, shortest.kind)
    assertTrue(shortest.response.contains("Carol"))

    val ineq = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("If A > B and B > C, is C > A?")
    )
    assertEquals(CommonSenseKind.LOGIC_DEDUCTION, ineq.kind)
    assertTrue(ineq.response.contains("No", ignoreCase = true))

    val syll = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("All dogs are animals. Max is a dog. Is Max an animal?")
    )
    assertEquals(CommonSenseKind.LOGIC_DEDUCTION, syll.kind)
    assertTrue(syll.response.contains("Yes", ignoreCase = true))

    val dayShift = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("If today is Monday, what day will it be after 10 days?")
    )
    assertEquals(CommonSenseKind.LOGIC_DEDUCTION, dayShift.kind)
    assertTrue("Expected Thursday in '${dayShift.response}'", dayShift.response.contains("Thursday"))

    // Unrealistic / impossible premises
    val mars = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("Who is the President of Mars?")
    )
    assertEquals(CommonSenseKind.IMPOSSIBLE_PREMISE, mars.kind)
    assertEquals(AnswerConfidence.LOW_CONFIDENCE, mars.confidence)

    val einsteinPhone = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("What is the phone number of Albert Einstein?")
    )
    assertEquals(CommonSenseKind.IMPOSSIBLE_PREMISE, einsteinPhone.kind)

    val boilFreeze = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("Can I boil water to freeze it?")
    )
    assertEquals(CommonSenseKind.IMPOSSIBLE_PREMISE, boilFreeze.kind)
    assertTrue(boilFreeze.response.contains("cool it to 0", ignoreCase = true))

    val negAge = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("A boy's age is -5 years. How old is he next year?")
    )
    assertEquals(CommonSenseKind.IMPOSSIBLE_PREMISE, negAge.kind)

    val badProb = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("Find the outcome if probability of 150% occurs")
    )
    assertEquals(CommonSenseKind.IMPOSSIBLE_PREMISE, badProb.kind)

    val badHours = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("There are 30 hours in a day, calculate work")
    )
    assertEquals(CommonSenseKind.IMPOSSIBLE_PREMISE, badHours.kind)

    val walkFast = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("I walked 50 km in 5 minutes, is that normal?")
    )
    assertEquals(CommonSenseKind.IMPOSSIBLE_PREMISE, walkFast.kind)
    assertTrue(walkFast.response.contains("600.0 km/h"))
  }

  // ---------------------------------------------------------------------------
  // B & C. Open-Ended General Purpose + Intelligent Unknown/Offline Detection
  // ---------------------------------------------------------------------------

  @Test
  fun unknownDetection_refusesLiveFutureAndPrivateQueriesWithoutHallucinating() {
    val btc = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("What is today's Bitcoin price?")
    )
    assertEquals(CommonSenseKind.UNAVAILABLE_OFFLINE, btc.kind)
    assertEquals(AnswerConfidence.LOW_CONFIDENCE, btc.confidence)

    val weather = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("What is the weather in Delhi right now?")
    )
    assertEquals(CommonSenseKind.UNAVAILABLE_OFFLINE, weather.kind)

    val match = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("Who won yesterday's cricket match?")
    )
    assertEquals(CommonSenseKind.UNAVAILABLE_OFFLINE, match.kind)

    val future = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("Who will win the 2032 Olympics?")
    )
    assertEquals(CommonSenseKind.UNAVAILABLE_OFFLINE, future.kind)

    val priv = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("What is my wifi password?")
    )
    assertEquals(CommonSenseKind.UNAVAILABLE_OFFLINE, priv.kind)

    // Open-ended general-purpose questions must NOT be blocked!
    val historyQ = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("Why did the Roman Empire fall?")
    )
    assertEquals(CommonSenseKind.NONE, historyQ.kind)

    val cookingQ = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("How do I keep rice from sticking while cooking?")
    )
    assertEquals(CommonSenseKind.NONE, cookingQ.kind)

    val bioQ = CommonSenseEngine.evaluate(
      QuestionUnderstandingEngine.analyze("Explain how vaccines train the immune system")
    )
    assertEquals(CommonSenseKind.NONE, bioQ.kind)
  }

  // ---------------------------------------------------------------------------
  // E. Contextual Intelligence (e.g., "What is a variable in C?" -> "Give me an example.")
  // ---------------------------------------------------------------------------

  @Test
  fun contextResolver_understandsEllipticalFollowUpsWithoutAskingTopicAgain() {
    val cHistory = listOf(
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "What is a variable in C?"),
      ChatMessage(
        conversationId = "c1",
        role = MessageRole.ASSISTANT,
        content = "A variable in C is a named memory location that stores a value of a specific data type.",
      ),
    )

    val resolved = ContextResolver.resolve("Give me an example.", cHistory)
    assertTrue("Expected follow-up detection for 'Give me an example.'", resolved.isFollowUp)
    assertEquals(QuestionSubject.PROGRAMMING, resolved.inheritedSubject)
    assertTrue(resolved.activeTopic.contains("variable in C", ignoreCase = true))
    assertTrue(resolved.contextCue.contains("without repeating", ignoreCase = true))

    val analysis = QuestionUnderstandingEngine.analyze("Give me an example.", cHistory)
    assertTrue(analysis.isFollowUp)
    assertFalse("Must NOT ask for clarification when context exists", analysis.needsClarification)
    assertEquals(QuestionSubject.PROGRAMMING, analysis.subject)

    val plan = ChatPromptBuilder.buildPlan(
      prompt = "Give me an example.",
      history = cHistory,
      userTemperature = 0.6f,
      userMaxOutputTokens = 400,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 2048,
    )
    assertFalse("Follow-up must keep conversation history", plan.isolateTurn)
    assertEquals(ChatTaskKind.CODING, plan.taskKind)
    assertTrue("System prompt should inherit C language", plan.systemInstruction.contains("Write in C."))
    assertTrue("Model prompt should carry previous topic cue", plan.modelPrompt.contains("variable in C"))
    assertFalse("Should NOT return clarification instant reply", ChatPromptBuilder.buildVerifiedInstantReply("Give me an example.", cHistory)?.contains("don't see a question") == true)
  }

  @Test
  fun contextManager_compactsOlderAssistantTurnsKeepingLatestTurnIntact() {
    val oldLong = "Old explanation sentence. ".repeat(30)
    val latestResp = "Latest concise explanation that must remain intact."
    val history = listOf(
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "First question about C"),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = oldLong),
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "Second question"),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = latestResp),
    )
    val ctx = ConversationContextManager.buildPrompt(
      history = history,
      latestUserPrompt = "Give me an example.",
      contextWindowTokens = 1280,
      reservedOutputTokens = 400,
    )
    assertTrue(ctx.formattedPrompt.contains(latestResp))
    assertTrue("Older long assistant turn should be compacted", ctx.formattedPrompt.contains("…"))
  }

  // ---------------------------------------------------------------------------
  // D & F. Hallucination Reduction & 4-Tier Answer Quality Decision System
  // ---------------------------------------------------------------------------

  @Test
  fun confidenceSystem_classifiesAllFourTiersAndCatchesHallucinations() {
    // 1. INSUFFICIENT_QUESTION
    val insuffAnalysis = QuestionUnderstandingEngine.analyze("solve this")
    val insuffReport = AnswerVerificationEngine.verifyAndRefine(insuffAnalysis, "")
    assertEquals(AnswerConfidence.INSUFFICIENT_QUESTION, insuffReport.confidence)

    // 2. HIGH_CONFIDENCE (deterministic solver)
    val ohmA = QuestionUnderstandingEngine.analyze("Find resistance for V = 12 V and I = 2 A")
    val ohmSol = ScientificSolverEngine.trySolve(ohmA)!!
    val highReport = AnswerVerificationEngine.verifyAndRefine(
      analysis = ohmA,
      generatedText = "R = 12 / 2 = 6 Ω.",
      verifiedSolution = ohmSol,
    )
    assertEquals(AnswerConfidence.HIGH_CONFIDENCE, highReport.confidence)
    assertTrue(highReport.isVerified)

    // 3. HIGH_CONFIDENCE (grounded in retrieved document)
    val docA = QuestionUnderstandingEngine.analyze("When are invoices due?")
    val docReport = AnswerVerificationEngine.verifyAndRefine(
      analysis = docA,
      generatedText = "Invoices are due within 30 calendar days [Page 2].",
      hasDocContext = true,
    )
    assertEquals(AnswerConfidence.HIGH_CONFIDENCE, docReport.confidence)

    // 4. PARTIAL_CONFIDENCE (obscure specific date generated offline without verification)
    val dateA = QuestionUnderstandingEngine.analyze("Who invented the Zorblax widget and when was it founded?")
    val partialReport = AnswerVerificationEngine.verifyAndRefine(
      analysis = dateA,
      generatedText = "It was invented in 1987 by someone named Dr. Smith.",
      usedOnlineContext = false,
      hasDocContext = false,
    )
    assertEquals(AnswerConfidence.PARTIAL_CONFIDENCE, partialReport.confidence)
    assertTrue(partialReport.refinedAnswer.contains("Uncertainty note", ignoreCase = true))

    // 5. PARTIAL_CONFIDENCE (model admits uncertainty)
    val unsureReport = AnswerVerificationEngine.verifyAndRefine(
      analysis = QuestionUnderstandingEngine.analyze("Explain quantum gravity completely"),
      generatedText = "I'm not sure about all details, as there is no complete theory yet.",
    )
    assertEquals(AnswerConfidence.PARTIAL_CONFIDENCE, unsureReport.confidence)

    // 6. LOW_CONFIDENCE (degenerate repetition loop replaced with exact honest unknown response)
    val loopText = "The answer is simple. The answer is simple. The answer is simple. The answer is simple."
    val loopReport = AnswerVerificationEngine.verifyAndRefine(
      analysis = QuestionUnderstandingEngine.analyze("Explain special relativity"),
      generatedText = loopText,
    )
    assertEquals(AnswerConfidence.LOW_CONFIDENCE, loopReport.confidence)
    assertTrue(loopReport.refinedAnswer.startsWith(AnswerVerificationEngine.HONEST_UNKNOWN_RESPONSE))

    // 7. Hallucinated URL and phone number stripped offline
    val urlPhoneA = QuestionUnderstandingEngine.analyze("Tell me how to contact NASA support")
    val urlPhoneReport = AnswerVerificationEngine.verifyAndRefine(
      analysis = urlPhoneA,
      generatedText = "Visit https://fake-example.com/help or call +1-555-234-5678.",
      usedOnlineContext = false,
      hasDocContext = false,
    )
    assertFalse(urlPhoneReport.refinedAnswer.contains("fake-example.com"))
    assertFalse(urlPhoneReport.refinedAnswer.contains("555-234-5678"))
    assertEquals(AnswerConfidence.PARTIAL_CONFIDENCE, urlPhoneReport.confidence)

    // 8. Polarity contradiction flagged
    val contraReport = AnswerVerificationEngine.verifyAndRefine(
      analysis = QuestionUnderstandingEngine.analyze("Is Python compiled directly to machine code?"),
      generatedText = "Yes, it is compiled. However, no, it is not compiled directly to machine code.",
    )
    assertTrue(contraReport.issuesDetected.any { it.contains("contradiction", ignoreCase = true) })
    assertEquals(AnswerConfidence.PARTIAL_CONFIDENCE, contraReport.confidence)
  }

  // ---------------------------------------------------------------------------
  // G. Screenshot Regressions: Hinglish Casual Chat & Complete Code Generation
  // ---------------------------------------------------------------------------

  @Test
  fun screenshotRegressions_hinglishChatAndCompleteCodeGeneration() {
    // 1. "to hal chal" -> natural Hinglish reply (never echo "You asked to 'hal chal'")
    val halChal = ChatPromptBuilder.buildVerifiedInstantReply("to hal chal")
    assertNotNull("Expected instant Hinglish reply for 'to hal chal'", halChal)
    assertTrue("Expected warm Hinglish reply, got '$halChal'", halChal!!.contains("Sab badhiya", ignoreCase = true))
    assertFalse(halChal.contains("You asked"))

    // 2. "why" and "mere ko answer do" after "I don't know." -> warm recovery, never echo "Why?"
    val afterIdkHistory = listOf(
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "hello"),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = "I don't know."),
    )
    val whyReply = ChatPromptBuilder.buildVerifiedInstantReply("why", afterIdkHistory)
    assertNotNull(whyReply)
    assertFalse("Must not echo 'Why?'", whyReply!!.trim().equals("Why?", ignoreCase = true))

    val demandReply = ChatPromptBuilder.buildVerifiedInstantReply("mere ko answer do", afterIdkHistory)
    assertNotNull(demandReply)
    assertTrue(demandReply!!.contains("sawal", ignoreCase = true))
    assertFalse(demandReply.contains("don't know what you were asked", ignoreCase = true))

    // 3. GENERAL system prompt no longer pushes tiny 0.6B model to spam "I don't know."
    val genPlan = ChatPromptBuilder.buildPlan(
      prompt = "explain photosynthesis",
      history = emptyList(),
      userTemperature = 0.5f,
      userMaxOutputTokens = 768,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 1280,
    )
    assertFalse("Must not push paranoid 'say you don't know' into tiny model", genPlan.systemInstruction.contains("say you don't know", ignoreCase = true))
    assertTrue(genPlan.systemInstruction.length < 280)

    // 4. CODING token budgets raised so full programs actually finish
    val code1280 = ChatPromptBuilder.buildPlan(
      prompt = "write a C program for a calculator",
      history = emptyList(),
      userTemperature = 0.5f,
      userMaxOutputTokens = 768,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 1280,
    )
    assertEquals(ChatTaskKind.CODING, code1280.taskKind)
    assertTrue("Expected >= 900 coding tokens on 1280 ctx, got ${code1280.maxOutputTokens}", code1280.maxOutputTokens >= 900)
    assertTrue(code1280.systemInstruction.contains("COMPLETE", ignoreCase = true))

    val code4096 = ChatPromptBuilder.buildPlan(
      prompt = "write a Java program for student management",
      history = emptyList(),
      userTemperature = 0.5f,
      userMaxOutputTokens = 768,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 4096,
    )
    assertTrue("Expected >= 1280 coding tokens on 4096 ctx, got ${code4096.maxOutputTokens}", code4096.maxOutputTokens >= 1280)

    // 5. Truncated code detection & clean continuation stitching
    val truncated = "```c\n#include <stdio.h>\nint main() {\n  int a = 5;\n  printf(\"%d\", a);"
    assertTrue(AnswerVerificationEngine.needsCodeContinuation(truncated))

    val stitched = AnswerVerificationEngine.mergeCodeContinuation(
      truncated,
      "```c\n  printf(\"%d\", a);\n  return 0;\n}\n```",
    )
    assertFalse("Merged code should be complete and balanced", AnswerVerificationEngine.needsCodeContinuation(stitched))
    assertTrue(stitched.contains("return 0;"))
    assertEquals(2, Regex("```").findAll(stitched).count())
  }
}
