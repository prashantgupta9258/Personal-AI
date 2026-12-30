package com.example.data.ai

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import java.io.File

data class DeviceSpeedProfile(
  val totalCores: Int,
  val performanceCores: Int,
  val recommendedCpuThreads: Int,
  val useGpuIfEnabled: Boolean,
  val recommendedContextLength: Int,
  val fastTopK: Int,
  val summaryLabel: String,
)

/**
 * Hardware-aware local inference speed tuner.
 *
 * Inspects SoC core topology (`/sys/devices/system/cpu/cpu[N]/cpufreq/cpuinfo_max_freq`),
 * RAM availability, and OpenCL support to maximize token-per-second throughput on each
 * device while preserving 6 GB RAM crash-safety guards.
 */
object DevicePerformanceTuner {

  fun lightweightDefaults(): DeviceSpeedProfile {
    val totalCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    val perfCores = when {
      totalCores >= 10 -> 6
      totalCores >= 8 -> 4
      else -> totalCores
    }
    val threads = when {
      totalCores >= 8 -> 6
      totalCores >= 6 -> 4
      else -> totalCores.coerceIn(2, 4)
    }
    return DeviceSpeedProfile(
      totalCores = totalCores,
      performanceCores = perfCores,
      recommendedCpuThreads = threads,
      useGpuIfEnabled = false,
      recommendedContextLength = 2048,
      fastTopK = 20,
      summaryLabel = "$threads CPU perf threads · 2048 ctx",
    )
  }

  fun inspect(
    context: Context,
    requestedContextLength: Int = 4096,
    modelMaxContextWindow: Int = 8192,
    userPreferGpu: Boolean = false,
  ): DeviceSpeedProfile {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    am?.getMemoryInfo(memInfo)

    val totalCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    val maxFreqs = readCpuMaxFrequenciesKhz(totalCores)
    val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
    val hasOpenCl = DeviceCapabilityChecker.hasOpenClLibrary()

    return tuneForSpecs(
      totalRamBytes = memInfo.totalMem,
      availableRamBytes = memInfo.availMem,
      isLowMemory = memInfo.lowMemory,
      hasOpenCl = hasOpenCl,
      supportedAbis = abis,
      totalCores = totalCores,
      maxFreqsKhz = maxFreqs,
      requestedContextLength = requestedContextLength,
      modelMaxContextWindow = modelMaxContextWindow,
      userPreferGpu = userPreferGpu,
    )
  }

  fun tuneForSpecs(
    totalRamBytes: Long,
    availableRamBytes: Long,
    isLowMemory: Boolean,
    hasOpenCl: Boolean,
    supportedAbis: List<String>,
    totalCores: Int,
    maxFreqsKhz: List<Long>,
    requestedContextLength: Int = 4096,
    modelMaxContextWindow: Int = 8192,
    userPreferGpu: Boolean = false,
  ): DeviceSpeedProfile {
    val safeCores = totalCores.coerceAtLeast(1)
    val validFreqs = maxFreqsKhz.filter { it > 0L }

    val performanceCores: Int
    val recommendedCpuThreads: Int

    if (validFreqs.size >= 4) {
      val maxF = validFreqs.max()
      val minF = validFreqs.min()
      val hasBigLittleClusters = maxF > (minF * 1.08).toLong()
      if (hasBigLittleClusters) {
        val perfThreshold = (maxF * 0.72).toLong()
        val fastCount = validFreqs.count { it >= perfThreshold }.coerceAtLeast(2)
        performanceCores = fastCount
        recommendedCpuThreads = when {
          safeCores >= 10 -> fastCount.coerceIn(5, 6)
          safeCores >= 8 -> fastCount.coerceIn(4, 6)
          safeCores >= 6 -> fastCount.coerceIn(3, 5)
          else -> fastCount.coerceIn(2, safeCores.coerceAtMost(4))
        }
      } else {
        performanceCores = safeCores
        recommendedCpuThreads = when {
          safeCores >= 8 -> 6
          safeCores >= 6 -> 4
          else -> safeCores.coerceIn(2, 4)
        }
      }
    } else {
      performanceCores = when {
        safeCores >= 10 -> 6
        safeCores >= 8 -> 4
        else -> safeCores
      }
      recommendedCpuThreads = when {
        safeCores >= 8 -> 6
        safeCores >= 6 -> 4
        else -> safeCores.coerceIn(2, 4)
      }
    }

    val gpuSafe = DeviceCapabilityChecker.isGpuBackendSafe(
      totalRamBytes = totalRamBytes,
      availableRamBytes = availableRamBytes,
      isLowMemory = isLowMemory,
      hasOpenCl = hasOpenCl,
      supportedAbis = supportedAbis,
    )
    val useGpu = userPreferGpu && gpuSafe

    val recommendedCtx = DeviceCapabilityChecker.safeMaxContextTokens(
      totalRamBytes = totalRamBytes,
      availableRamBytes = availableRamBytes,
      requestedTokens = requestedContextLength,
      modelMaxTokens = modelMaxContextWindow,
    )

    // Lean topK improves per-token sampler speed while preserving deterministic clarity
    val fastTopK = if (totalRamBytes in 1L until 7_500_000_000L) 18 else 20

    val backendText = if (useGpu) "GPU + $recommendedCpuThreads CPU threads" else "$recommendedCpuThreads CPU perf threads"
    val summary = "$backendText · $recommendedCtx ctx"

    return DeviceSpeedProfile(
      totalCores = safeCores,
      performanceCores = performanceCores,
      recommendedCpuThreads = recommendedCpuThreads,
      useGpuIfEnabled = useGpu,
      recommendedContextLength = recommendedCtx,
      fastTopK = fastTopK,
      summaryLabel = summary,
    )
  }

  internal fun readCpuMaxFrequenciesKhz(maxProbeCores: Int = 12): List<Long> {
    val limit = maxProbeCores.coerceIn(1, 16)
    val freqs = mutableListOf<Long>()
    for (idx in 0 until limit) {
      val file = File("/sys/devices/system/cpu/cpu$idx/cpufreq/cpuinfo_max_freq")
      if (!file.exists()) continue
      val khz = runCatching { file.readText().trim().toLongOrNull() }.getOrNull()
      if (khz != null && khz > 0L) {
        freqs.add(khz)
      }
    }
    return freqs
  }
}
