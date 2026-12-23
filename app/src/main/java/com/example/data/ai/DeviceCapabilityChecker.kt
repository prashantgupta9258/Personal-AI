package com.example.data.ai

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import com.example.data.util.FormatUtils
import com.example.domain.model.AiModelDescriptor
import com.example.domain.model.CompatibilityLevel
import com.example.domain.model.DeviceCapabilities
import com.example.domain.model.ModelCompatibility
import java.io.File

object DeviceCapabilityChecker {

  private const val MIN_ANDROID_SDK = 24
  private const val STORAGE_SAFETY_MARGIN_BYTES = 256L * 1024L * 1024L // 256 MB headroom

  fun inspect(context: Context): DeviceCapabilities {
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    activityManager.getMemoryInfo(memInfo)

    val statFs = StatFs(context.filesDir.absolutePath)
    val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
    val primaryAbi = abis.firstOrNull() ?: "unknown"
    val openClPresent = hasOpenClLibrary()

    return DeviceCapabilities(
      totalRamBytes = memInfo.totalMem,
      availableRamBytes = memInfo.availMem,
      totalStorageBytes = statFs.totalBytes,
      availableStorageBytes = statFs.availableBytes,
      supportedAbis = abis,
      primaryAbi = primaryAbi,
      androidSdkInt = Build.VERSION.SDK_INT,
      gpuHintAvailable = openClPresent,
    )
  }

  fun hasOpenClLibrary(): Boolean = listOf(
    "/system/vendor/lib64/libOpenCL.so",
    "/vendor/lib64/libOpenCL.so",
    "/system/lib64/libOpenCL.so",
  ).any { File(it).exists() }

  fun evaluateModel(
    model: AiModelDescriptor,
    capabilities: DeviceCapabilities,
    isAlreadyDownloaded: Boolean,
    catalog: List<AiModelDescriptor> = LocalEngineRegistry.catalog,
  ): ModelCompatibility {
    val totalRamGb = capabilities.totalRamBytes / (1024.0 * 1024.0 * 1024.0)
    val neededStorage = if (isAlreadyDownloaded) 0L else model.expectedSizeBytes + STORAGE_SAFETY_MARGIN_BYTES
    val hasArm64 = capabilities.supportedAbis.any { it.equals("arm64-v8a", ignoreCase = true) }

    val smallerRecommendation = catalog
      .filter { it.expectedSizeBytes < model.expectedSizeBytes }
      .sortedBy { it.expectedSizeBytes }
      .firstOrNull { candidate ->
        totalRamGb >= candidate.minRamGb &&
          capabilities.availableStorageBytes >= (candidate.expectedSizeBytes + STORAGE_SAFETY_MARGIN_BYTES)
      }?.id ?: catalog.minByOrNull { it.expectedSizeBytes }?.id

    return when {
      capabilities.androidSdkInt < MIN_ANDROID_SDK -> ModelCompatibility(
        level = CompatibilityLevel.UNSUITABLE,
        reason = "Requires Android 7.0 (API 24) or higher.",
        recommendedModelId = null,
      )
      !hasArm64 -> ModelCompatibility(
        level = CompatibilityLevel.WARNING,
        reason = "Detected ${capabilities.primaryAbi} ABI. On-device LiteRT-LM performs best on 64-bit ARM (arm64-v8a) phones.",
        recommendedModelId = smallerRecommendation,
      )
      totalRamGb < model.minRamGb -> ModelCompatibility(
        level = CompatibilityLevel.UNSUITABLE,
        reason = "Needs ~${model.minRamGb} GB RAM (device has ${"%.1f".format(totalRamGb)} GB). Loading may fail or be killed by Android.",
        recommendedModelId = smallerRecommendation,
      )
      !isAlreadyDownloaded && capabilities.availableStorageBytes < neededStorage -> ModelCompatibility(
        level = CompatibilityLevel.UNSUITABLE,
        reason = "Needs ${FormatUtils.formatBytes(neededStorage)} free storage (${FormatUtils.formatBytes(capabilities.availableStorageBytes)} available).",
        recommendedModelId = smallerRecommendation,
      )
      totalRamGb < model.recommendedRamGb -> ModelCompatibility(
        level = CompatibilityLevel.WARNING,
        reason = "Runs near memory limit (${"%.1f".format(totalRamGb)} GB total RAM; ${model.recommendedRamGb} GB recommended). Keep other apps closed.",
        recommendedModelId = smallerRecommendation,
      )
      else -> ModelCompatibility(
        level = CompatibilityLevel.COMPATIBLE,
        reason = if (capabilities.gpuHintAvailable && model.supportsGpu) {
          "Compatible with CPU & GPU acceleration on this device."
        } else {
          "Compatible with CPU inference on this device."
        },
        recommendedModelId = null,
      )
    }
  }
}
