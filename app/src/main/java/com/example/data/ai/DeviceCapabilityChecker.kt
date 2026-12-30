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
  private const val GPU_SAFE_MIN_TOTAL_RAM_BYTES = 7_500_000_000L // ~7.5 GB+ (skip OpenCL on 6 GB phones)
  private const val GPU_SAFE_MIN_AVAIL_RAM_BYTES = 2_800_000_000L // 2.8 GB+ free RAM before GPU alloc
  private const val LOW_RAM_THRESHOLD_BYTES = 7_500_000_000L
  private const val CRITICAL_AVAIL_RAM_BYTES = 1_800_000_000L
  private const val LARGE_MODEL_THRESHOLD_BYTES = 2_700_000_000L

  data class RamLoadCheck(
    val canLoad: Boolean,
    val availableMb: Long,
    val requiredMb: Long,
    val isLowMemory: Boolean,
  )

  fun inspect(context: Context): DeviceCapabilities {
    val memInfo = readMemoryInfo(context)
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

  private fun readMemoryInfo(context: Context): ActivityManager.MemoryInfo {
    val memInfo = ActivityManager.MemoryInfo()
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    am?.getMemoryInfo(memInfo)
    return memInfo
  }

  fun isArm64Device(supportedAbis: List<String> = Build.SUPPORTED_ABIS?.toList().orEmpty()): Boolean =
    supportedAbis.any { it.equals("arm64-v8a", ignoreCase = true) }

  fun isGpuBackendSafe(
    totalRamBytes: Long,
    availableRamBytes: Long,
    isLowMemory: Boolean,
    hasOpenCl: Boolean,
    supportedAbis: List<String>,
  ): Boolean {
    if (!hasOpenCl || isLowMemory || !isArm64Device(supportedAbis)) return false
    return totalRamBytes >= GPU_SAFE_MIN_TOTAL_RAM_BYTES &&
      availableRamBytes >= GPU_SAFE_MIN_AVAIL_RAM_BYTES
  }

  fun isGpuBackendSafe(context: Context): Boolean {
    val memInfo = readMemoryInfo(context)
    val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
    return isGpuBackendSafe(
      totalRamBytes = memInfo.totalMem,
      availableRamBytes = memInfo.availMem,
      isLowMemory = memInfo.lowMemory,
      hasOpenCl = hasOpenClLibrary(),
      supportedAbis = abis,
    )
  }

  fun safeMaxContextTokens(
    totalRamBytes: Long,
    availableRamBytes: Long,
    requestedTokens: Int,
    modelMaxTokens: Int,
  ): Int {
    val clamped = requestedTokens.coerceIn(1024, modelMaxTokens.coerceAtLeast(1024))
    return when {
      totalRamBytes in 1L until LOW_RAM_THRESHOLD_BYTES && availableRamBytes in 1L until CRITICAL_AVAIL_RAM_BYTES ->
        minOf(clamped, 1536)
      totalRamBytes in 1L until LOW_RAM_THRESHOLD_BYTES ->
        minOf(clamped, 2048)
      availableRamBytes in 1L until 2_200_000_000L ->
        minOf(clamped, 2048)
      else -> clamped
    }
  }

  fun safeMaxContextTokens(
    context: Context,
    requestedTokens: Int,
    modelMaxTokens: Int,
  ): Int {
    val memInfo = readMemoryInfo(context)
    return safeMaxContextTokens(
      totalRamBytes = memInfo.totalMem,
      availableRamBytes = memInfo.availMem,
      requestedTokens = requestedTokens,
      modelMaxTokens = modelMaxTokens,
    )
  }

  fun checkRamToLoadModel(
    availableRamBytes: Long,
    isLowMemory: Boolean,
    model: AiModelDescriptor,
    includeVision: Boolean,
  ): RamLoadCheck {
    val isLargeModel = model.expectedSizeBytes > LARGE_MODEL_THRESHOLD_BYTES
    val requiredBytes = when {
      isLargeModel && includeVision -> 2_200L * 1024L * 1024L
      isLargeModel -> 1_650L * 1024L * 1024L
      includeVision -> 1_400L * 1024L * 1024L
      else -> 950L * 1024L * 1024L
    }
    val availMb = (availableRamBytes / (1024L * 1024L)).coerceAtLeast(0L)
    val reqMb = requiredBytes / (1024L * 1024L)
    val canLoad = !isLowMemory && (availableRamBytes <= 0L || availableRamBytes >= requiredBytes)
    return RamLoadCheck(
      canLoad = canLoad,
      availableMb = availMb,
      requiredMb = reqMb,
      isLowMemory = isLowMemory,
    )
  }

  fun hasEnoughRamToLoadModel(
    context: Context,
    model: AiModelDescriptor,
    includeVision: Boolean,
  ): RamLoadCheck {
    val memInfo = readMemoryInfo(context)
    return checkRamToLoadModel(
      availableRamBytes = memInfo.availMem,
      isLowMemory = memInfo.lowMemory,
      model = model,
      includeVision = includeVision,
    )
  }

  @Volatile
  private var cachedOpenClPresent: Boolean? = null

  fun hasOpenClLibrary(): Boolean = cachedOpenClPresent ?: listOf(
    "/system/vendor/lib64/libOpenCL.so",
    "/vendor/lib64/libOpenCL.so",
    "/system/lib64/libOpenCL.so",
  ).any { File(it).exists() }.also { cachedOpenClPresent = it }

  fun evaluateModel(
    model: AiModelDescriptor,
    capabilities: DeviceCapabilities,
    isAlreadyDownloaded: Boolean,
    catalog: List<AiModelDescriptor> = LocalEngineRegistry.catalog,
  ): ModelCompatibility {
    val totalRamGb = capabilities.totalRamBytes / (1024.0 * 1024.0 * 1024.0)
    val neededStorage = if (isAlreadyDownloaded) 0L else model.expectedSizeBytes + STORAGE_SAFETY_MARGIN_BYTES
    val hasArm64 = isArm64Device(capabilities.supportedAbis)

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
        reason = "Runs in Safe CPU Mode (${"%.1f".format(totalRamGb)} GB RAM; ${model.recommendedRamGb} GB recommended for GPU/vision). Keep heavy apps closed.",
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
