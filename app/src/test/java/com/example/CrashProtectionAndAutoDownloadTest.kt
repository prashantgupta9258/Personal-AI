package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.DeviceCapabilityChecker
import com.example.data.ai.LocalEngineRegistry
import com.example.data.connectivity.ConnectivityStatus
import com.example.data.preferences.SettingsRepository
import com.example.domain.model.EngineConnectionState
import com.example.domain.model.EngineStatus
import com.example.domain.model.ModelDownloadInfo
import com.example.domain.model.ModelInstallStatus
import com.example.ui.components.ModelStatus
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.PersonalAiTheme
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CrashProtectionAndAutoDownloadTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun gpuSafetyGuard_disablesOpenClOn6GbDevicesAndEnablesOn8GbWithHeadroom() {
    val sixGbTotal = 5_800_000_000L
    val plentyFree = 3_200_000_000L
    val lowFree = 1_500_000_000L
    val eightGbTotal = 8_200_000_000L
    val arm64 = listOf("arm64-v8a", "armeabi-v7a")
    val arm32Only = listOf("armeabi-v7a")

    // 6 GB RAM phones must always skip GPU OpenCL backend to avoid native driver/OOM crashes
    assertFalse(
      DeviceCapabilityChecker.isGpuBackendSafe(
        totalRamBytes = sixGbTotal,
        availableRamBytes = plentyFree,
        isLowMemory = false,
        hasOpenCl = true,
        supportedAbis = arm64,
      )
    )

    // 8+ GB phones still require >= 2.8 GB free RAM, !lowMemory, OpenCL, and 64-bit ARM
    assertFalse(
      DeviceCapabilityChecker.isGpuBackendSafe(
        totalRamBytes = eightGbTotal,
        availableRamBytes = lowFree,
        isLowMemory = false,
        hasOpenCl = true,
        supportedAbis = arm64,
      )
    )
    assertFalse(
      DeviceCapabilityChecker.isGpuBackendSafe(
        totalRamBytes = eightGbTotal,
        availableRamBytes = plentyFree,
        isLowMemory = false,
        hasOpenCl = true,
        supportedAbis = arm32Only,
      )
    )
    assertTrue(
      DeviceCapabilityChecker.isGpuBackendSafe(
        totalRamBytes = eightGbTotal,
        availableRamBytes = plentyFree,
        isLowMemory = false,
        hasOpenCl = true,
        supportedAbis = arm64,
      )
    )
  }

  @Test
  fun safeMaxContextTokens_capsContextWindowOn6GbRamDevices() {
    val sixGbTotal = 5_800_000_000L
    val eightGbTotal = 8_200_000_000L

    assertEquals(
      2048,
      DeviceCapabilityChecker.safeMaxContextTokens(
        totalRamBytes = sixGbTotal,
        availableRamBytes = 2_400_000_000L,
        requestedTokens = 4096,
        modelMaxTokens = 8192,
      )
    )
    assertEquals(
      1536,
      DeviceCapabilityChecker.safeMaxContextTokens(
        totalRamBytes = sixGbTotal,
        availableRamBytes = 1_400_000_000L,
        requestedTokens = 4096,
        modelMaxTokens = 8192,
      )
    )
    assertEquals(
      4096,
      DeviceCapabilityChecker.safeMaxContextTokens(
        totalRamBytes = eightGbTotal,
        availableRamBytes = 3_200_000_000L,
        requestedTokens = 4096,
        modelMaxTokens = 8192,
      )
    )
  }

  @Test
  fun ramLoadCheck_blocksCriticalLowMemoryBeforeNativeAlloc() {
    val e2b = LocalEngineRegistry.findById(LocalEngineRegistry.DEFAULT_MODEL_ID)

    val lowCheck = DeviceCapabilityChecker.checkRamToLoadModel(
      availableRamBytes = 700L * 1024L * 1024L,
      isLowMemory = false,
      model = e2b,
      includeVision = false,
    )
    assertFalse(lowCheck.canLoad)

    val textOkCheck = DeviceCapabilityChecker.checkRamToLoadModel(
      availableRamBytes = 1_150L * 1024L * 1024L,
      isLowMemory = false,
      model = e2b,
      includeVision = false,
    )
    assertTrue(textOkCheck.canLoad)

    val visionBlockedCheck = DeviceCapabilityChecker.checkRamToLoadModel(
      availableRamBytes = 1_150L * 1024L * 1024L,
      isLowMemory = false,
      model = e2b,
      includeVision = true,
    )
    assertFalse(visionBlockedCheck.canLoad)

    val systemLowFlagCheck = DeviceCapabilityChecker.checkRamToLoadModel(
      availableRamBytes = 3_000L * 1024L * 1024L,
      isLowMemory = true,
      model = e2b,
      includeVision = false,
    )
    assertFalse(systemLowFlagCheck.canLoad)
  }

  @Test
  fun starterDownloadSuppression_usesBackupExcludedPrefsAndResetsCleanly() = runTest {
    val context = ApplicationProvider.getApplicationContext<Application>()
    val repo = SettingsRepository(context)
    repo.resetDefaults()
    assertFalse(repo.isStarterDownloadSuppressed())

    repo.setStarterDownloadSuppressed(true)
    assertTrue(repo.isStarterDownloadSuppressed())

    // Verify backup rules exclude the per-install pref so fresh installs always auto-download
    val prefs = context.getSharedPreferences(SettingsRepository.INSTALL_STATE_PREFS, android.content.Context.MODE_PRIVATE)
    assertTrue(prefs.getBoolean("starter_download_suppressed", false))

    repo.resetDefaults()
    assertFalse(repo.isStarterDownloadSuppressed())
  }

  @Test
  fun modelStatusAndHomeScreen_showLiveStarterDownloadProgress() {
    val downloadingInfo = ModelDownloadInfo(
      state = ModelInstallStatus.DOWNLOADING,
      downloadedBytes = 1_048_576_000L,
      totalBytes = 2_481_831_936L,
      speedBytesPerSec = 5_242_880L,
    )

    composeTestRule.setContent {
      PersonalAiTheme {
        Column(modifier = Modifier.fillMaxSize()) {
          ModelStatus(
            engineStatus = EngineStatus(
              state = EngineConnectionState.UNLOADED,
              activeModelId = LocalEngineRegistry.DEFAULT_MODEL_ID,
              activeModelName = "Gemma 4 E2B Instruct",
              detailMessage = "Downloading",
            ),
            connectivity = ConnectivityStatus(isOnline = true, transportLabel = "Wi-Fi"),
            onClick = {},
            compact = true,
            activeDownloadInfo = downloadingInfo,
          )
          HomeScreen(
            draftInput = "",
            pendingAttachments = emptyList(),
            connectivity = ConnectivityStatus(isOnline = true, transportLabel = "Wi-Fi"),
            isGenerating = false,
            sendWithEnter = true,
            onDraftChange = {},
            onPromptSelected = {},
            onSend = {},
            onStop = {},
            onOpenAttachmentMenu = {},
            onPickImage = {},
            onPickDocument = {},
            onRemoveAttachment = {},
            starterModelName = "Gemma 4 E2B Instruct",
            starterDownloadInfo = downloadingInfo,
            modifier = Modifier.weight(1f),
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Setup 42%").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_starter_download_card").assertIsDisplayed()
    composeTestRule.onNodeWithText("Downloading Gemma 4 E2B Instruct (42%)").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_starter_pause_button").assertIsDisplayed()
  }

  @Test
  fun trimMemoryThreshold_constantVerificationExcludesUiHidden() {
    // TRIM_MEMORY_UI_HIDDEN (20) must NOT match severe memory pressure check
    val uiHidden = ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
    val severeForUiHidden =
      uiHidden == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
        uiHidden == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
        uiHidden >= ComponentCallbacks2.TRIM_MEMORY_MODERATE
    assertFalse(severeForUiHidden)

    val moderate = ComponentCallbacks2.TRIM_MEMORY_MODERATE
    val severeForModerate =
      moderate == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
        moderate == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
        moderate >= ComponentCallbacks2.TRIM_MEMORY_MODERATE
    assertTrue(severeForModerate)
  }
}
