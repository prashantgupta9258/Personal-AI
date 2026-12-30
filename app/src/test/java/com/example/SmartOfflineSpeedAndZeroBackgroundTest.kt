package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.DevicePerformanceTuner
import com.example.data.ai.DeviceSpeedProfile
import com.example.data.ai.LocalEngineRegistry
import com.example.data.ai.ModelDownloadManager
import com.example.data.ai.OnlineKnowledgeFetcher
import com.example.data.chat.ChatPromptBuilder
import com.example.data.connectivity.ConnectivityStatus
import com.example.data.email.GmailAccountState
import com.example.data.reasoning.AnswerConfidence
import com.example.data.reasoning.AnswerVerificationEngine
import com.example.data.reasoning.QuestionUnderstandingEngine
import com.example.data.reasoning.VerificationReport
import com.example.domain.model.AppSettings
import com.example.domain.model.EngineConnectionState
import com.example.domain.model.EngineStatus
import com.example.domain.model.ModelInstallStatus
import com.example.domain.model.StorageBreakdown
import com.example.domain.model.StorageStats
import com.example.ui.screens.PrivacySecurityScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.PersonalAiTheme
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SmartOfflineSpeedAndZeroBackgroundTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Before
  fun setUp() {
    OnlineKnowledgeFetcher.setForegroundAllowed(true)
    OnlineKnowledgeFetcher.setBackgroundAllowedDuringActiveAnswer(true)
    OnlineKnowledgeFetcher.clearCache()
    OnlineKnowledgeFetcher.resetSessionBytesForTesting()
  }

  @After
  fun tearDown() {
    OnlineKnowledgeFetcher.setForegroundAllowed(true)
    OnlineKnowledgeFetcher.setBackgroundAllowedDuringActiveAnswer(true)
    OnlineKnowledgeFetcher.clearCache()
    OnlineKnowledgeFetcher.resetSessionBytesForTesting()
  }

  @Test
  fun devicePerformanceTuner_matchesBigLittleCoresAndProtects6GbRam() {
    val sixGbBigLittle = DevicePerformanceTuner.tuneForSpecs(
      totalRamBytes = 5_900_000_000L,
      availableRamBytes = 2_400_000_000L,
      isLowMemory = false,
      hasOpenCl = true,
      supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
      totalCores = 8,
      maxFreqsKhz = listOf(1800000L, 1800000L, 1800000L, 1800000L, 2400000L, 2400000L, 2800000L, 2800000L),
      requestedContextLength = 4096,
      modelMaxContextWindow = 8192,
      userPreferGpu = true,
    )
    assertEquals(4, sixGbBigLittle.performanceCores)
    assertEquals(4, sixGbBigLittle.recommendedCpuThreads)
    assertFalse("6 GB phone must stay on Safe CPU mode even with OpenCL", sixGbBigLittle.useGpuIfEnabled)
    assertEquals(2048, sixGbBigLittle.recommendedContextLength)
    assertEquals(18, sixGbBigLittle.fastTopK)

    val flagship10Core = DevicePerformanceTuner.tuneForSpecs(
      totalRamBytes = 12_000_000_000L,
      availableRamBytes = 5_600_000_000L,
      isLowMemory = false,
      hasOpenCl = true,
      supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
      totalCores = 10,
      maxFreqsKhz = listOf(
        1800000L, 1800000L, 1800000L, 1800000L,
        2600000L, 2600000L, 2600000L, 2600000L, 3200000L, 3200000L,
      ),
      requestedContextLength = 4096,
      modelMaxContextWindow = 8192,
      userPreferGpu = true,
    )
    assertEquals(6, flagship10Core.performanceCores)
    assertEquals(6, flagship10Core.recommendedCpuThreads)
    assertTrue("12 GB phone with OpenCL must allow GPU backend", flagship10Core.useGpuIfEnabled)
    assertEquals(4096, flagship10Core.recommendedContextLength)
    assertEquals(20, flagship10Core.fastTopK)
  }

  @Test
  fun offlineFirstGate_spendsZeroBytesUpfrontOnNormalQuestionsAndAllowsPostFallbackOnlyWhenNeeded() {
    // Ordinary timeless questions do NOT fetch online before trying offline AI (0 bytes upfront)
    assertFalse(ChatPromptBuilder.requiresPreInferenceOnlineLookup("What is photosynthesis?"))
    assertFalse(ChatPromptBuilder.requiresPreInferenceOnlineLookup("Explain Newton's second law"))
    assertFalse(ChatPromptBuilder.requiresPreInferenceOnlineLookup("Photosynthesis kya hai"))

    // Live / current real-time queries trigger minimal upfront lookup
    assertTrue(ChatPromptBuilder.requiresPreInferenceOnlineLookup("today weather in Delhi?"))
    assertTrue(ChatPromptBuilder.requiresPreInferenceOnlineLookup("aaj Mumbai ka mausam kaisa hai"))
    assertTrue(ChatPromptBuilder.requiresPreInferenceOnlineLookup("latest cricket score today"))
    assertTrue(ChatPromptBuilder.requiresPreInferenceOnlineLookup("current prime minister of Japan"))

    // General factual queries CAN fall back online if offline model doesn't know; coding/letters/chat cannot
    assertTrue(ChatPromptBuilder.canUseOnlineFallback("What is photosynthesis?"))
    assertTrue(ChatPromptBuilder.canUseOnlineFallback("Who discovered penicillin?"))
    assertFalse(ChatPromptBuilder.canUseOnlineFallback("Write a Python function for quicksort"))
    assertFalse(ChatPromptBuilder.canUseOnlineFallback("Write a leave application to principal"))
    assertFalse(ChatPromptBuilder.canUseOnlineFallback("mera mood off hai aaj"))

    // Live weather blocked offline, allowed when online fallback active; impossible premise still blocked even online
    val offlineWeather = ChatPromptBuilder.buildVerifiedInstantReply(
      prompt = "today weather in Delhi?",
      allowOnlineFallback = false,
    )
    assertNotNull(offlineWeather)
    val onlineWeatherGate = ChatPromptBuilder.buildVerifiedInstantReply(
      prompt = "today weather in Delhi?",
      allowOnlineFallback = true,
    )
    assertNull("When online fallback is active, live weather should proceed to minimal Open-Meteo fetch", onlineWeatherGate)

    val impossibleOnline = ChatPromptBuilder.buildVerifiedInstantReply(
      prompt = "Who is the president of Mars?",
      allowOnlineFallback = true,
    )
    assertNotNull("Impossible premises must still be caught cleanly", impossibleOnline)
  }

  @Test
  fun answerVerificationEngine_triggersOnlineFallbackOnlyWhenOfflineBrainIsUnsureOrFailed() {
    val factualAnalysis = QuestionUnderstandingEngine.analyze("Who invented the transistor?")
    val codingAnalysis = QuestionUnderstandingEngine.analyze("Write Kotlin code for binary search")

    val unsureReport = VerificationReport(
      refinedAnswer = AnswerVerificationEngine.HONEST_UNKNOWN_RESPONSE,
      isVerified = false,
      checksPassed = emptyList(),
      issuesDetected = emptyList(),
      confidence = AnswerConfidence.PARTIAL_CONFIDENCE,
    )
    assertTrue(
      AnswerVerificationEngine.needsOnlineFallback(
        analysis = factualAnalysis,
        report = unsureReport,
        rawModelOutput = "I'm not sure about who invented the transistor.",
      )
    )
    assertTrue(
      AnswerVerificationEngine.needsOnlineFallback(
        analysis = factualAnalysis,
        report = unsureReport,
        rawModelOutput = "Mujhe is sawal ka sahi jawab nahi pata.",
      )
    )
    assertTrue(
      AnswerVerificationEngine.needsOnlineFallback(
        analysis = factualAnalysis,
        report = unsureReport.copy(confidence = AnswerConfidence.LOW_CONFIDENCE),
        rawModelOutput = "Some off-topic hallucination",
      )
    )

    // Verified math / confident offline answers / coding must NOT trigger extra internet calls
    val verifiedReport = VerificationReport(
      refinedAnswer = "John Bardeen, Walter Brattain, and William Shockley at Bell Labs in 1947.",
      isVerified = false,
      checksPassed = emptyList(),
      issuesDetected = emptyList(),
      confidence = AnswerConfidence.HIGH_CONFIDENCE,
    )
    assertFalse(
      AnswerVerificationEngine.needsOnlineFallback(
        analysis = factualAnalysis,
        report = verifiedReport,
        rawModelOutput = verifiedReport.refinedAnswer,
      )
    )
    assertFalse(
      AnswerVerificationEngine.needsOnlineFallback(
        analysis = codingAnalysis,
        report = unsureReport,
        rawModelOutput = "```kotlin\nfun bs() {}\n```",
      )
    )
  }

  @Test
  fun onlineKnowledgeFetcher_allowsActiveAnswerLookupInBackgroundAndBlocksWhenOfflineOrDisabled() = runTest {
    OnlineKnowledgeFetcher.setForegroundAllowed(false)

    // Active answers MAY continue using minimal internet in the background when online
    assertTrue(
      "Active answer lookup should be permitted in background by default",
      OnlineKnowledgeFetcher.isFetchPermittedForTesting(
        isAppInForeground = false,
        isOnline = true,
      ),
    )

    // When offline, network calls remain strictly blocked (0 B)
    val offlineResult = OnlineKnowledgeFetcher.fetchQuickFact(
      rawPrompt = "today weather in Delhi?",
      isAppInForeground = false,
      isOnline = false,
      preferHindi = false,
    )
    assertNull("Offline state must block all network lookups", offlineResult)
    assertEquals(0L, OnlineKnowledgeFetcher.sessionBytesUsed.value)

    // When background-during-answer is explicitly disabled, background requests stay blocked (0 B)
    OnlineKnowledgeFetcher.setBackgroundAllowedDuringActiveAnswer(false)
    val blockedBgResult = OnlineKnowledgeFetcher.fetchQuickFact(
      rawPrompt = "Photosynthesis",
      isAppInForeground = false,
      isOnline = true,
      preferHindi = false,
    )
    assertNull(blockedBgResult)
    assertEquals(0L, OnlineKnowledgeFetcher.sessionBytesUsed.value)

    // Open-Meteo city extraction & tiny JSON parsing
    assertEquals("Delhi", OnlineKnowledgeFetcher.extractWeatherCity("today weather in Delhi?"))
    assertEquals("Mumbai", OnlineKnowledgeFetcher.extractWeatherCity("aaj Mumbai ka mausam kaisa hai"))

    val geocode = OnlineKnowledgeFetcher.parseOpenMeteoGeocode(
      """{"results":[{"name":"Delhi","latitude":28.65195,"longitude":77.23149,"admin1":"Delhi","country":"India"}]}"""
    )
    assertNotNull(geocode)
    assertEquals("Delhi, India", geocode!!.third)

    val weather = OnlineKnowledgeFetcher.parseOpenMeteoWeather(
      """{"current":{"temperature_2m":29.4,"apparent_temperature":30.1,"relative_humidity_2m":48,"wind_speed_10m":11.5,"weather_code":1}}""",
      geocode.third,
    )
    assertNotNull(weather)
    assertTrue(weather!!.snippet.contains("29.4"))
    assertTrue(weather.snippet.contains("Partly cloudy"))
    assertEquals("Open-Meteo Live Weather", weather.sourceName)
  }

  @Test
  fun modelDownloadManager_allowsBackgroundDownloadsByDefaultAndOnlyPausesWhenDisabled() {
    val context = ApplicationProvider.getApplicationContext<Application>()
    val manager = ModelDownloadManager(context, LocalEngineRegistry.catalog)
    val starter = LocalEngineRegistry.findById(LocalEngineRegistry.DEFAULT_MODEL_ID)

    // Background downloads stay enabled by default even when setForegroundAllowed(false)
    manager.setForegroundAllowed(false)
    var msgWhenAllowedInBg: String? = null
    manager.startOrResumeDownload(
      model = starter,
      availableStorageBytes = 100L, // Trigger storage guard cleanly without hitting live network
    ) { res ->
      msgWhenAllowedInBg = res.exceptionOrNull()?.message
    }
    assertNotNull(msgWhenAllowedInBg)
    assertTrue(
      "Background mode must NOT pause download when background downloads are enabled",
      msgWhenAllowedInBg!!.contains("storage", ignoreCase = true),
    )
    assertTrue(manager.consumeBackgroundPausedModels().isEmpty())

    // Disabling background downloads explicitly pauses/queues backgrounded transfers
    manager.setAllowBackgroundDownloads(false)
    var failureMsg: String? = null
    manager.startOrResumeDownload(
      model = starter,
      availableStorageBytes = 10_000_000_000L,
    ) { res ->
      failureMsg = res.exceptionOrNull()?.message
    }

    assertNotNull(failureMsg)
    assertTrue(failureMsg!!.contains("background", ignoreCase = true))
    assertFalse(manager.states.value[starter.id]?.state == ModelInstallStatus.DOWNLOADING)

    val toResume = manager.consumeBackgroundPausedModels()
    assertTrue(toResume.any { it.id == starter.id })
    assertTrue("Consuming once must clear the pending background queue", manager.consumeBackgroundPausedModels().isEmpty())
    manager.close()
  }

  @Test
  fun privacyScreen_rendersAnswerAndModelBackgroundStatsAndSessionBytes() {
    composeTestRule.setContent {
      PersonalAiTheme {
        PrivacySecurityScreen(
          settings = AppSettings(),
          connectivity = ConnectivityStatus(isOnline = true, transportLabel = "Wi-Fi"),
          gmailAccountState = GmailAccountState(),
          storageBreakdown = StorageBreakdown(),
          onSetPreferOfflineMode = {},
          onSetSaveChatHistory = {},
          onSetLongTermMemoryEnabled = {},
          onSetStripAttachmentMetadata = {},
          onDisconnectGmail = {},
          onExportPersonalData = {},
          onOpenStorage = {},
          onDeleteAllModels = {},
          onClearAllHistory = {},
          onBack = {},
          sessionOnlineBytes = 2048L,
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Background internet usage").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Answers & model setup only").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Online quick facts used").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText(com.example.data.util.FormatUtils.formatBytes(2048L)).performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("On-demand · Answers & downloads").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun settingsScreen_rendersHardwareTuningAndVersion() {
    val profile = DeviceSpeedProfile(
      totalCores = 8,
      performanceCores = 4,
      recommendedCpuThreads = 4,
      useGpuIfEnabled = false,
      recommendedContextLength = 2048,
      fastTopK = 18,
      summaryLabel = "4 CPU perf threads · 2048 ctx",
    )

    composeTestRule.setContent {
      PersonalAiTheme {
        SettingsScreen(
          settings = AppSettings(),
          storageStats = StorageStats(),
          engineStatus = EngineStatus(
            state = EngineConnectionState.READY,
            activeModelId = LocalEngineRegistry.DEFAULT_MODEL_ID,
            activeModelName = "Gemma 4 E2B Instruct",
            lastTokensPerSecond = 24.5f,
            detailMessage = "Ready",
          ),
          connectivity = ConnectivityStatus(isOnline = true, transportLabel = "Wi-Fi"),
          onSetThemeMode = {},
          onSetLanguage = {},
          onOpenModels = {},
          onOpenMemory = {},
          onOpenStorage = {},
          onOpenPrivacy = {},
          onSetLongTermMemoryEnabled = {},
          onSetPreferOfflineMode = {},
          onSetOnlineQuickFactsEnabled = {},
          onSetAutoCacheAssets = {},
          onSetSaveChatHistory = {},
          onSetStripAttachmentMetadata = {},
          onSetSendWithEnter = {},
          onSetShowTimestamps = {},
          onSetTemperature = {},
          onSetMaxOutputTokens = {},
          onSetContextLength = {},
          onSetPreferGpuBackend = {},
          onClearAttachmentCache = {},
          onExportJson = {},
          onExportTxt = {},
          onRestoreBackup = {},
          onClearAllHistory = {},
          deviceSpeedProfile = profile,
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Hardware tuning").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("4 CPU perf threads · 2048 ctx").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("v1.5.4 (Gemma 4)").performScrollTo().assertIsDisplayed()
  }
}
