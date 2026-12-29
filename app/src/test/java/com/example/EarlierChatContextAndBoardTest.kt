package com.example

import com.example.data.ai.ConversationContextManager
import com.example.data.ai.OnlineKnowledgeFetcher
import com.example.data.chat.ChatPromptBuilder
import com.example.data.reasoning.AnswerConfidence
import com.example.data.reasoning.AnswerVerificationEngine
import com.example.data.reasoning.ContextResolver
import com.example.data.reasoning.QuestionUnderstandingEngine
import com.example.data.reasoning.VerificationReport
import com.example.domain.model.ChatMessage
import com.example.domain.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EarlierChatContextAndBoardTest {

  @Test
  fun questionTypeFollowUp_usesEarlierTopicAndKeepsChatContext() {
    val history = listOf(
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "abe tu pagal hai", timestamp = 1L),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = "Main theek hoon! Aap kis cheez me help chahte hain?", timestamp = 2L),
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "UP Board Class 10 Science", timestamp = 3L),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = "UP Board Class 10 Science includes Physics, Chemistry, and Biology units.", timestamp = 4L),
    )

    val analysis = QuestionUnderstandingEngine.analyze("question type btaoo only", history)
    assertTrue(analysis.normalizedQuestion.contains("batao"))
    assertTrue(analysis.isFollowUp)

    val plan = ChatPromptBuilder.buildPlan(
      prompt = "question type btaoo only",
      history = history,
      userTemperature = 0.5f,
      userMaxOutputTokens = 512,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 2048,
    )
    assertFalse("Follow-up must keep earlier chat history", plan.isolateTurn)
    assertEquals("UP Board Class 10 Science", plan.activeTopicHint)
    assertTrue(plan.modelPrompt.contains("UP Board Class 10 Science"))

    // When a real prior topic exists, buildVerifiedInstantReply must let model answer from history
    assertNull(ChatPromptBuilder.buildVerifiedInstantReply("question type btaoo only", history))
  }

  @Test
  fun bareQuestionTypeWithNoTopic_asksHelpfulClarificationInsteadOfRoboticError() {
    val noiseHistory = listOf(
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "abe tu pagal hai", timestamp = 1L),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = "Kya hua? Batao kis cheez me help chahiye.", timestamp = 2L),
    )

    val reply = ChatPromptBuilder.buildVerifiedInstantReply("question type btaoo only", noiseHistory)
    assertNotNull(reply)
    assertTrue(reply!!.contains("exam", ignoreCase = true) || reply.contains("subject", ignoreCase = true))
    assertFalse(reply.contains("Please provide the question", ignoreCase = true))
  }

  @Test
  fun upBoardSyllabus_normalizesTyposExpandsBoardKeepsContextAndTriggersFallbackOnFalseClarification() {
    val history = listOf(
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "question type btaoo only", timestamp = 1L),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = "Please provide the question you would like me to answer.", timestamp = 2L),
    )

    val analysis = QuestionUnderstandingEngine.analyze("up board syllbus", history)
    assertTrue(analysis.normalizedQuestion.equals("up board syllabus", ignoreCase = true))
    assertTrue(analysis.detectedCorrections.any { it.contains("syllbus -> syllabus") })

    val plan = ChatPromptBuilder.buildPlan(
      prompt = "up board syllbus",
      history = history,
      userTemperature = 0.5f,
      userMaxOutputTokens = 512,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 2048,
    )
    assertFalse("Short/Hinglish general chat turns must not wipe chat history", plan.isolateTurn)
    assertTrue(plan.modelPrompt.contains("UP Board (UPMSP, Uttar Pradesh Board)"))

    assertEquals(
      "Uttar Pradesh Board syllabus",
      OnlineKnowledgeFetcher.cleanSearchQuery("up board syllbus"),
    )

    val falseClarificationReply =
      "Please tell me which board you are referring to so I can provide you with the correct syllabus. CBSE? ICSE?"
    val report = AnswerVerificationEngine.verifyAndRefine(
      analysis = analysis,
      generatedText = falseClarificationReply,
    )
    assertTrue(
      "Redundant clarification when user clearly asked for UP Board syllabus must trigger minimal online fallback",
      AnswerVerificationEngine.needsOnlineFallback(
        analysis = analysis,
        report = report,
        rawModelOutput = falseClarificationReply,
      ),
    )

    // Ensure normal non-redundant answer does NOT trigger false clarification
    val goodReport = VerificationReport(
      refinedAnswer = "UP Board (UPMSP) Class 10 & 12 syllabus covers Hindi, English, Maths, Science, Social Science...",
      isVerified = false,
      checksPassed = emptyList(),
      issuesDetected = emptyList(),
      confidence = AnswerConfidence.PARTIAL_CONFIDENCE,
    )
    assertFalse(
      AnswerVerificationEngine.needsOnlineFallback(
        analysis = analysis,
        report = goodReport,
        rawModelOutput = goodReport.refinedAnswer,
      ),
    )
  }

  @Test
  fun longChatOmittedTurns_recoversKeywordMatchedEarlierMessagesAndPastChatRecallWorks() {
    val longHistory = listOf(
      ChatMessage(
        conversationId = "c1",
        role = MessageRole.USER,
        content = "Mera target UP Board Class 10 Maths me 95 marks lana hai",
        timestamp = 1L,
      ),
      ChatMessage(
        conversationId = "c1",
        role = MessageRole.ASSISTANT,
        content = "UP Board Class 10 Maths ke main chapters Trigonometry, Quadratic Equations aur Triangles hain.",
        timestamp = 2L,
      ),
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "Explain quadratic formula briefly", timestamp = 3L),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = "Quadratic formula: " + "x = (-b +/- sqrt(b^2 - 4ac)) / (2a). ".repeat(18), timestamp = 4L),
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "Explain trigonometry identities", timestamp = 5L),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = "Main identity: " + "sin^2(theta) + cos^2(theta) = 1. ".repeat(18), timestamp = 6L),
    )

    // Tight budget forces older messages out of the recent sliding window
    val result = ConversationContextManager.buildPrompt(
      history = longHistory,
      latestUserPrompt = "purani chat me UP Board Maths ke kya chapters bataye the?",
      contextWindowTokens = 512,
      reservedOutputTokens = 160,
    )
    assertTrue(result.omittedMessageCount > 0)
    assertTrue(result.requiresReplay)
    assertTrue(
      "Prompt should surface omitted UP Board Maths context: ${result.formattedPrompt}",
      result.formattedPrompt.contains("Trigonometry") || result.formattedPrompt.contains("UP Board Class 10 Maths"),
    )

    assertTrue(ContextResolver.isPastChatRecall("purani chat se answer do"))
    assertTrue(ContextResolver.isPastChatRecall("purai chat me jo diya tha wo btao"))

    val recallPlan = ChatPromptBuilder.buildPlan(
      prompt = "purani chat se answer do",
      history = longHistory,
      userTemperature = 0.5f,
      userMaxOutputTokens = 512,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 2048,
    )
    assertFalse(recallPlan.isolateTurn)
    assertFalse(recallPlan.suppressMemory)
  }
}
