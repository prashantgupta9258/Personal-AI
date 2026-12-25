package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.LocalEngineRegistry
import com.example.data.ai.LoopCheckResult
import com.example.data.ai.RepetitionLoopGuard
import com.example.data.chat.ChatPromptBuilder
import com.example.data.chat.ChatTaskKind
import com.example.data.local.AppDatabase
import com.example.data.preferences.SettingsRepository
import com.example.data.reasoning.AnswerVerificationEngine
import com.example.data.reasoning.QuestionUnderstandingEngine
import com.example.data.storage.RoomChatStorageService
import com.example.domain.model.AppSettings
import com.example.domain.model.ChatMessage
import com.example.domain.model.MessageRole
import com.example.domain.model.MessageStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SpeedPersistenceAndCodingUpgradeTest {

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var storage: RoomChatStorageService
  private lateinit var settingsRepo: SettingsRepository

  @Before
  fun setup() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    storage = RoomChatStorageService(context, db.chatDao())
    settingsRepo = SettingsRepository(context)
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun loopGuard_allowsMultiClassModularCodeAndCatchesGenuineDuplicateBlocks() {
    val guard = RepetitionLoopGuard()
    val modularProgram = """
      ```kotlin
      class LruNode(
        val key: Int,
        var value: Int,
        var prev: LruNode? = null,
        var next: LruNode? = null,
      )
      ```
      ```kotlin
      class LruCache(private val capacity: Int) {
        private val map = HashMap<Int, LruNode>()
        private val head = LruNode(-1, -1)
        private val tail = LruNode(-1, -1)
        init {
          head.next = tail
          tail.prev = head
        }
        fun get(key: Int): Int = map[key]?.value ?: -1
      }
      ```
    """.trimIndent()
    assertEquals(LoopCheckResult.Ok, guard.check(modularProgram))

    val longRepeatedBlock = """
      ```python
      def dijkstra_shortest_paths(graph, source_node):
          import heapq
          distances = {node: float('inf') for node in graph}
          distances[source_node] = 0
          priority_queue = [(0, source_node)]
          while priority_queue:
              current_distance, current_node = heapq.heappop(priority_queue)
              if current_distance > distances[current_node]:
                  continue
              for neighbor, weight in graph[current_node]:
                  candidate_distance = current_distance + weight
                  if candidate_distance < distances[neighbor]:
                      distances[neighbor] = candidate_distance
                      heapq.heappush(priority_queue, (candidate_distance, neighbor))
          return distances
      ```
    """.trimIndent()
    val duplicateInput = "$longRepeatedBlock\n\n$longRepeatedBlock"
    assertTrue(guard.check(duplicateInput) is LoopCheckResult.StopAndTruncate)
  }

  @Test
  fun storageService_finalizeOrphanedPendingMessagesPreservesPromptBlocksAndDeletesEmptyPlaceholders() = runTest {
    val conv = storage.createConversation("Prompt Engineering Notes")
    val emptyPending = ChatMessage(
      id = "msg-empty-pending",
      conversationId = conv.id,
      role = MessageRole.ASSISTANT,
      content = "   ",
      timestamp = 1000L,
      status = MessageStatus.PENDING,
    )
    val openPromptBlock = ChatMessage(
      id = "msg-open-prompt",
      conversationId = conv.id,
      role = MessageRole.ASSISTANT,
      content = "Here is your reusable assistant prompt:\n\n```prompt\nAct as a senior Kotlin architect.\nAlways validate thread safety and edge cases.",
      timestamp = 2000L,
      status = MessageStatus.PENDING,
    )
    storage.saveMessage(emptyPending)
    storage.saveMessage(openPromptBlock)

    storage.finalizeOrphanedPendingMessages()

    val persisted = storage.getMessages(conv.id)
    assertEquals(1, persisted.size)
    val recovered = persisted.first()
    assertEquals("msg-open-prompt", recovered.id)
    assertEquals(MessageStatus.STOPPED, recovered.status)
    assertTrue(recovered.content.contains("Act as a senior Kotlin architect."))
    assertTrue(recovered.content.trimEnd().endsWith("```"))
    assertEquals(0, Regex("```").findAll(recovered.content).count() % 2)
  }

  @Test
  fun settingsRepository_persistsActiveConversationIdAndRaisedDefaultsAcrossReopen() = runTest {
    val freshDefaults = AppSettings()
    assertEquals(1024, freshDefaults.maxOutputTokens)
    assertEquals(4096, freshDefaults.contextLength)
    assertEquals(LocalEngineRegistry.DEFAULT_MODEL_ID, freshDefaults.defaultModelId)

    settingsRepo.setActiveConversationId("conv-restart-123")
    assertEquals("conv-restart-123", settingsRepo.getActiveConversationId())

    val reopenedRepo = SettingsRepository(context)
    assertEquals("conv-restart-123", reopenedRepo.getActiveConversationId())
    assertEquals(1024, reopenedRepo.settings.first().maxOutputTokens)
    assertEquals(4096, reopenedRepo.settings.first().contextLength)

    reopenedRepo.setActiveConversationId(null)
    assertNull(reopenedRepo.getActiveConversationId())
  }

  @Test
  fun verificationEngine_preservesPromptBlocksWithoutFalseCodeErrorsAndMergesMultiLineOverlap() {
    val promptAnswer = """
      Use this structured prompt template:

      ```prompt
      Role: Principal Backend Engineer
      Task: Design a distributed rate limiter {using token bucket}
      Output: API spec + architecture diagram
      ```

      You can paste this block directly into any workflow.
    """.trimIndent()
    assertFalse(AnswerVerificationEngine.needsCodeContinuation(promptAnswer))
    val analysis = QuestionUnderstandingEngine.analyze("Give me a reusable prompt block for system design")
    val verified = AnswerVerificationEngine.verifyAndRefine(analysis, promptAnswer)
    assertFalse(verified.issuesDetected.any { it.contains("brace", ignoreCase = true) || it.contains("mismatched", ignoreCase = true) })
    assertTrue(verified.refinedAnswer.contains("```prompt"))
    assertTrue(verified.refinedAnswer.contains("Design a distributed rate limiter"))

    // Multi-line overlap deduplication for multi-pass long coding answers
    val part1 = """
      ```kotlin
      class RateLimiter(private val capacity: Int) {
        private var tokens = capacity
        fun allowRequest(): Boolean {
          if (tokens <= 0) return false
    """.trimIndent()
    val part2 = """
        fun allowRequest(): Boolean {
          if (tokens <= 0) return false
          tokens--
          return true
        }
      }
      ```
    """.trimIndent()
    val merged = AnswerVerificationEngine.mergeCodeContinuation(part1, part2)
    assertEquals(1, Regex("""fun allowRequest\(\)""").findAll(merged).count())
    assertTrue(merged.contains("tokens--"))
    assertFalse(AnswerVerificationEngine.needsCodeContinuation(merged))
  }

  @Test
  fun chatPromptBuilder_allocatesDeepBudgetForLongAndHardCodingWithoutSingleBlockCaps() {
    val hardPrompt =
      "Implement a complete thread-safe LRU cache with TTL expiration, custom doubly linked list, " +
        "unit test harness, and time/space complexity analysis in Kotlin using clean OOP architecture."
    val plan = ChatPromptBuilder.buildPlan(
      prompt = hardPrompt,
      history = emptyList(),
      userTemperature = 0.5f,
      userMaxOutputTokens = 1024,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 4096,
    )
    assertEquals(ChatTaskKind.CODING, plan.taskKind)
    assertTrue("Expected complex coding token budget >= 1536, was ${plan.maxOutputTokens}", plan.maxOutputTokens >= 1536)
    assertFalse(plan.systemInstruction.contains("ONLY ONE", ignoreCase = true))
    assertFalse(plan.systemInstruction.contains("Use C or Python", ignoreCase = true))
    assertFalse(plan.systemInstruction.contains("2-line explanation", ignoreCase = true))

    val simplePlan = ChatPromptBuilder.buildPlan(
      prompt = "write a program to add two numbers",
      history = emptyList(),
      userTemperature = 0.5f,
      userMaxOutputTokens = 1024,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 4096,
    )
    assertEquals(ChatTaskKind.CODING, simplePlan.taskKind)
    assertTrue(simplePlan.systemInstruction.contains("Use C or Python"))
  }

  @Test
  fun modelCatalog_onlyExposesGemma4E2bDefaultAndSwitchableE4bWithRemovedModelsExcluded() {
    val ids = LocalEngineRegistry.catalog.map { it.id }
    val names = LocalEngineRegistry.catalog.map { it.name }
    assertEquals(listOf("gemma-4-e2b-it", "gemma-4-e4b-it"), ids)
    assertEquals("gemma-4-e2b-it", LocalEngineRegistry.DEFAULT_MODEL_ID)
    assertNotNull(LocalEngineRegistry.findById("gemma-4-e2b-it"))
    assertEquals("Gemma 4 E4B Instruct", LocalEngineRegistry.findById("gemma-4-e4b-it").name)

    val combinedCatalogText = (ids + names + LocalEngineRegistry.catalog.map { it.description }).joinToString(" ").lowercase()
    listOf("qwen2.5", "qwen3", "smollm", "360m").forEach { forbidden ->
      assertFalse("Forbidden removed model fragment found: $forbidden", combinedCatalogText.contains(forbidden))
    }
  }
}
