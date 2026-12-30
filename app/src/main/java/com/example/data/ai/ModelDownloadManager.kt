package com.example.data.ai

import android.content.Context
import com.example.domain.model.AiModelDescriptor
import com.example.domain.model.ModelDownloadInfo
import com.example.domain.model.ModelInstallStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Manages downloading, pausing, resuming (via HTTP Range), integrity verification,
 * and deletion of local `.litertlm` model files stored strictly inside app-private `filesDir/models/`.
 */
class ModelDownloadManager(
  private val context: Context,
  private val catalog: List<AiModelDescriptor> = LocalEngineRegistry.catalog,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val client = OkHttpClient.Builder()
    .connectTimeout(30, TimeUnit.SECONDS)
    .readTimeout(45, TimeUnit.SECONDS)
    .retryOnConnectionFailure(true)
    .followRedirects(true)
    .followSslRedirects(true)
    .build()

  private val activeJobs = mutableMapOf<String, Job>()
  private val activeCalls = mutableMapOf<String, Call>()
  private val backgroundPausedModelIds = mutableSetOf<String>()

  @Volatile
  private var foregroundAllowed: Boolean = true

  @Volatile
  private var allowBackgroundDownloads: Boolean = true

  private val _states = MutableStateFlow<Map<String, ModelDownloadInfo>>(emptyMap())
  val states: StateFlow<Map<String, ModelDownloadInfo>> = _states.asStateFlow()

  private val _totalStorageBytes = MutableStateFlow(0L)
  val totalStorageBytes: StateFlow<Long> = _totalStorageBytes.asStateFlow()

  init {
    scope.launch {
      refreshLocalFiles()
    }
  }

  private fun modelsDir(): File = File(context.filesDir, "models").apply {
    if (!exists()) mkdirs()
  }

  fun modelFile(model: AiModelDescriptor): File = File(modelsDir(), model.fileName)
  private fun partialFile(model: AiModelDescriptor): File = File(modelsDir(), "${model.fileName}.part")

  fun getLocalModelPath(modelId: String): String? {
    val info = _states.value[modelId]
    return if (info?.state == ModelInstallStatus.DOWNLOADED) info.localPath else null
  }

  fun isModelDownloaded(modelId: String): Boolean =
    _states.value[modelId]?.state == ModelInstallStatus.DOWNLOADED

  @Synchronized
  fun refreshLocalFiles() {
    val dir = modelsDir()
    val updated = mutableMapOf<String, ModelDownloadInfo>()
    var totalBytes = 0L

    catalog.forEach { model ->
      val finalFile = modelFile(model)
      val partFile = partialFile(model)
      when {
        finalFile.exists() -> {
          totalBytes += finalFile.length()
          val valid = verifySizeRoughly(finalFile.length(), model.expectedSizeBytes)
          updated[model.id] = if (valid) {
            ModelDownloadInfo(
              state = ModelInstallStatus.DOWNLOADED,
              downloadedBytes = finalFile.length(),
              totalBytes = finalFile.length(),
              localPath = finalFile.absolutePath,
            )
          } else {
            ModelDownloadInfo(
              state = ModelInstallStatus.CORRUPTED,
              downloadedBytes = finalFile.length(),
              totalBytes = model.expectedSizeBytes,
              errorMessage = "File size does not match expected model size. Delete and re-download.",
              localPath = finalFile.absolutePath,
            )
          }
        }
        partFile.exists() -> {
          totalBytes += partFile.length()
          updated[model.id] = ModelDownloadInfo(
            state = if (activeJobs[model.id]?.isActive == true) {
              ModelInstallStatus.DOWNLOADING
            } else {
              ModelInstallStatus.PAUSED
            },
            downloadedBytes = partFile.length(),
            totalBytes = model.expectedSizeBytes,
          )
        }
        else -> {
          updated[model.id] = ModelDownloadInfo(
            state = ModelInstallStatus.NOT_DOWNLOADED,
            downloadedBytes = 0L,
            totalBytes = model.expectedSizeBytes,
          )
        }
      }
    }

    // Account for any orphan files in modelsDir
    val knownNames = catalog.flatMap { listOf(it.fileName, "${it.fileName}.part") }.toSet()
    dir.listFiles()?.filter { it.isFile && it.name !in knownNames }?.forEach { totalBytes += it.length() }

    _states.value = updated
    _totalStorageBytes.value = totalBytes
  }

  /**
   * Checks `assets/models/` for any pre-bundled `.litertlm` file matching the catalog.
   * When present (e.g., in standalone offline APK builds), extracts it atomically into
   * app-private `filesDir/models/`, verifies its size, and returns the first installed model.
   */
  suspend fun installBundledAssetsIfPresent(): List<Pair<AiModelDescriptor, String>> =
    kotlinx.coroutines.withContext(Dispatchers.IO) {
      val bundledNames = runCatching {
        context.assets.list("models")?.toSet().orEmpty()
      }.getOrDefault(emptySet())
      if (bundledNames.isEmpty()) return@withContext emptyList()

      val installed = mutableListOf<Pair<AiModelDescriptor, String>>()
      for (model in catalog) {
        if (model.fileName !in bundledNames) continue
        val finalFile = modelFile(model)
        if (finalFile.exists() && verifySizeRoughly(finalFile.length(), model.expectedSizeBytes)) {
          installed += model to finalFile.absolutePath
          continue
        }

        val partFile = partialFile(model)
        val assetPath = "models/${model.fileName}"
        runCatching {
          val expectedTotal = runCatching {
            context.assets.openFd(assetPath).use { it.length }
          }.getOrElse { model.expectedSizeBytes }

          updateState(model.id) {
            ModelDownloadInfo(
              state = ModelInstallStatus.DOWNLOADING,
              downloadedBytes = 0L,
              totalBytes = expectedTotal,
            )
          }

          var copied = 0L
          var lastEmitTime = System.currentTimeMillis()
          context.assets.open(assetPath).use { input ->
            FileOutputStream(partFile, false).use { output ->
              val buffer = ByteArray(128 * 1024)
              while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                output.write(buffer, 0, read)
                copied += read
                val now = System.currentTimeMillis()
                if (now - lastEmitTime >= 250L) {
                  updateState(model.id) {
                    ModelDownloadInfo(
                      state = ModelInstallStatus.DOWNLOADING,
                      downloadedBytes = copied,
                      totalBytes = maxOf(expectedTotal, copied),
                    )
                  }
                  lastEmitTime = now
                }
              }
              output.flush()
            }
          }

          updateState(model.id) {
            it.copy(
              state = ModelInstallStatus.VERIFYING,
              downloadedBytes = partFile.length(),
              totalBytes = partFile.length(),
            )
          }

          if (!verifySizeRoughly(partFile.length(), model.expectedSizeBytes)) {
            partFile.delete()
            updateState(model.id) {
              ModelDownloadInfo(
                state = ModelInstallStatus.CORRUPTED,
                errorMessage = "Bundled model ${model.name} failed size verification.",
              )
            }
          } else {
            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
              error("Could not finalize pre-installed ${model.name}.")
            }
            updateState(model.id) {
              ModelDownloadInfo(
                state = ModelInstallStatus.DOWNLOADED,
                downloadedBytes = finalFile.length(),
                totalBytes = finalFile.length(),
                localPath = finalFile.absolutePath,
              )
            }
            installed += model to finalFile.absolutePath
          }
        }.onFailure { err ->
          partFile.delete()
          updateState(model.id) {
            ModelDownloadInfo(
              state = ModelInstallStatus.FAILED,
              errorMessage = err.message ?: "Failed to extract pre-installed ${model.name}.",
            )
          }
        }
      }
      refreshTotalStorage()
      installed
    }

  private fun isTransferPermitted(): Boolean = foregroundAllowed || allowBackgroundDownloads

  @Synchronized
  fun setAllowBackgroundDownloads(allowed: Boolean) {
    allowBackgroundDownloads = allowed
    if (!allowed && !foregroundAllowed) {
      pauseAllForBackground()
    }
  }

  @Synchronized
  fun setForegroundAllowed(allowed: Boolean) {
    foregroundAllowed = allowed
    if (!allowed && !allowBackgroundDownloads) {
      pauseAllForBackground()
    }
  }

  @Synchronized
  fun pauseAllForBackground(): List<String> {
    val activeIds = (activeJobs.keys + activeCalls.keys).distinct()
    activeIds.forEach { modelId ->
      backgroundPausedModelIds.add(modelId)
      activeCalls.remove(modelId)?.let { runCatching { it.cancel() } }
      activeJobs.remove(modelId)?.cancel()
      val model = catalog.firstOrNull { it.id == modelId }
      if (model != null) {
        val part = partialFile(model)
        val downloaded = if (part.exists()) part.length() else 0L
        updateState(modelId) {
          ModelDownloadInfo(
            state = if (downloaded > 0L) ModelInstallStatus.PAUSED else ModelInstallStatus.NOT_DOWNLOADED,
            downloadedBytes = downloaded,
            totalBytes = model.expectedSizeBytes,
          )
        }
      }
    }
    return activeIds
  }

  @Synchronized
  fun consumeBackgroundPausedModels(): List<AiModelDescriptor> {
    if (backgroundPausedModelIds.isEmpty()) return emptyList()
    val ids = backgroundPausedModelIds.toList()
    backgroundPausedModelIds.clear()
    return ids.mapNotNull { id -> catalog.firstOrNull { it.id == id } }
  }

  fun startOrResumeDownload(
    model: AiModelDescriptor,
    availableStorageBytes: Long,
    onResult: (Result<String>) -> Unit = {},
  ) {
    if (!isTransferPermitted()) {
      val part = partialFile(model)
      val downloaded = if (part.exists()) part.length() else 0L
      updateState(model.id) {
        ModelDownloadInfo(
          state = if (downloaded > 0L) ModelInstallStatus.PAUSED else ModelInstallStatus.NOT_DOWNLOADED,
          downloadedBytes = downloaded,
          totalBytes = model.expectedSizeBytes,
        )
      }
      synchronized(this) { backgroundPausedModelIds.add(model.id) }
      onResult(Result.failure(IllegalStateException("Paused: background internet usage is disabled.")))
      return
    }
    if (activeJobs[model.id]?.isActive == true) return

    val partFile = partialFile(model)
    val finalFile = modelFile(model)
    val existingOffset = if (partFile.exists()) partFile.length() else 0L
    val remainingEstimate = (model.expectedSizeBytes - existingOffset).coerceAtLeast(0L)

    if (!finalFile.exists() && availableStorageBytes < remainingEstimate + 128L * 1024L * 1024L) {
      val err = "Not enough free storage space to download ${model.name}."
      updateState(model.id) {
        it.copy(state = ModelInstallStatus.FAILED, errorMessage = err)
      }
      onResult(Result.failure(IllegalStateException(err)))
      return
    }

    val job = scope.launch {
      var attempt = 0
      val maxAutoRetries = 3
      var lastError: Throwable? = null
      try {
        while (attempt <= maxAutoRetries && isActive && isTransferPermitted()) {
          var currentCall: Call? = null
          try {
            val resumeOffset = if (partFile.exists()) partFile.length() else 0L
            val requestBuilder = Request.Builder().url(model.downloadUrl)
            if (resumeOffset > 0L) {
              requestBuilder.addHeader("Range", "bytes=$resumeOffset-")
            }

            updateState(model.id) {
              ModelDownloadInfo(
                state = ModelInstallStatus.DOWNLOADING,
                downloadedBytes = resumeOffset,
                totalBytes = model.expectedSizeBytes,
              )
            }

            val call = client.newCall(requestBuilder.build())
            currentCall = call
            synchronized(this@ModelDownloadManager) { activeCalls[model.id] = call }
            call.execute().use { response ->
              if (!response.isSuccessful) {
                val isTransientHttp = response.code in setOf(408, 429, 500, 502, 503, 504)
                if (response.code == 416 && partFile.exists() && attempt < maxAutoRetries) {
                  partFile.delete()
                  attempt++
                  delay(1000L)
                  return@use
                }
                if (isTransientHttp && attempt < maxAutoRetries) {
                  attempt++
                  delay(1500L * attempt)
                  return@use
                }
                val message = when (response.code) {
                  401, 403 -> "Access denied by model host (HTTP ${response.code})."
                  404 -> "Model file not found at source URL (HTTP 404)."
                  416 -> {
                    partFile.delete()
                    "Download state was out of sync. Tap Resume to restart cleanly."
                  }
                  else -> "Server returned HTTP ${response.code}. Check internet and retry."
                }
                updateState(model.id) {
                  it.copy(state = ModelInstallStatus.FAILED, errorMessage = message)
                }
                onResult(Result.failure(IllegalStateException(message)))
                return@launch
              }

              val isPartialResponse = response.code == 206 && resumeOffset > 0L
              val body = response.body ?: error("Empty response body from model host.")
              val contentLength = body.contentLength()
              val totalBytes = when {
                isPartialResponse && contentLength > 0L -> resumeOffset + contentLength
                contentLength > 0L -> contentLength
                else -> model.expectedSizeBytes
              }
              var downloaded = if (isPartialResponse) resumeOffset else 0L

              FileOutputStream(partFile, isPartialResponse).use { output ->
                body.byteStream().use { input ->
                  val buffer = ByteArray(64 * 1024)
                  var lastEmitTime = System.currentTimeMillis()
                  var bytesSinceEmit = 0L

                  while (isActive && isTransferPermitted()) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                    downloaded += read
                    bytesSinceEmit += read

                    val now = System.currentTimeMillis()
                    val delta = now - lastEmitTime
                    if (delta >= 250L) {
                      val speed = (bytesSinceEmit * 1000L) / delta.coerceAtLeast(1L)
                      updateState(model.id) {
                        ModelDownloadInfo(
                          state = ModelInstallStatus.DOWNLOADING,
                          downloadedBytes = downloaded,
                          totalBytes = totalBytes,
                          speedBytesPerSec = speed,
                        )
                      }
                      lastEmitTime = now
                      bytesSinceEmit = 0L
                    }
                  }
                  output.flush()
                }
              }

              if (!isActive || !isTransferPermitted()) {
                updateState(model.id) {
                  ModelDownloadInfo(
                    state = ModelInstallStatus.PAUSED,
                    downloadedBytes = partFile.length(),
                    totalBytes = totalBytes,
                  )
                }
                refreshTotalStorage()
                return@launch
              }

              // Verify integrity before moving into final path
              updateState(model.id) {
                it.copy(
                  state = ModelInstallStatus.VERIFYING,
                  downloadedBytes = partFile.length(),
                  totalBytes = totalBytes,
                  speedBytesPerSec = 0L,
                )
              }

              val finalLength = partFile.length()
              val matchesContentLength = contentLength <= 0L || abs(finalLength - totalBytes) <= 1024L
              val matchesExpected = verifySizeRoughly(finalLength, model.expectedSizeBytes)

              if (!matchesContentLength || !matchesExpected) {
                updateState(model.id) {
                  ModelDownloadInfo(
                    state = ModelInstallStatus.CORRUPTED,
                    downloadedBytes = finalLength,
                    totalBytes = model.expectedSizeBytes,
                    errorMessage = "Downloaded file failed size verification. Delete and try again.",
                  )
                }
                refreshTotalStorage()
                onResult(Result.failure(IllegalStateException("Model integrity check failed.")))
                return@launch
              }

              if (finalFile.exists()) finalFile.delete()
              val renamed = partFile.renameTo(finalFile)
              if (!renamed) {
                error("Unable to finalize downloaded model file on disk.")
              }

              updateState(model.id) {
                ModelDownloadInfo(
                  state = ModelInstallStatus.DOWNLOADED,
                  downloadedBytes = finalFile.length(),
                  totalBytes = finalFile.length(),
                  localPath = finalFile.absolutePath,
                )
              }
              refreshTotalStorage()
              onResult(Result.success(finalFile.absolutePath))
              return@launch
            }
          } catch (e: CancellationException) {
            throw e
          } catch (e: IOException) {
            lastError = e
            if (!isActive || !isTransferPermitted()) throw CancellationException("Paused or cancelled")
            attempt++
            if (attempt <= maxAutoRetries) {
              delay(1500L * attempt)
            } else {
              throw e
            }
          } finally {
            synchronized(this@ModelDownloadManager) {
              if (activeCalls[model.id] === currentCall) {
                activeCalls.remove(model.id)
              }
            }
          }
        }
        if (lastError != null) {
          throw lastError
        }
      } catch (_: CancellationException) {
        updateState(model.id) {
          ModelDownloadInfo(
            state = if (partFile.exists()) ModelInstallStatus.PAUSED else ModelInstallStatus.NOT_DOWNLOADED,
            downloadedBytes = if (partFile.exists()) partFile.length() else 0L,
            totalBytes = model.expectedSizeBytes,
          )
        }
        refreshTotalStorage()
      } catch (e: Throwable) {
        val msg = e.message ?: "Network interrupted while downloading."
        updateState(model.id) {
          ModelDownloadInfo(
            state = if (partFile.exists() && partFile.length() > 0L) ModelInstallStatus.PAUSED else ModelInstallStatus.FAILED,
            downloadedBytes = if (partFile.exists()) partFile.length() else 0L,
            totalBytes = model.expectedSizeBytes,
            errorMessage = msg,
          )
        }
        refreshTotalStorage()
        onResult(Result.failure(e))
      } finally {
        activeJobs.remove(model.id)
      }
    }

    activeJobs[model.id] = job
  }

  @Synchronized
  fun pauseDownload(modelId: String) {
    backgroundPausedModelIds.remove(modelId)
    activeCalls.remove(modelId)?.let { runCatching { it.cancel() } }
    activeJobs.remove(modelId)?.cancel()
    val model = catalog.firstOrNull { it.id == modelId } ?: return
    val part = partialFile(model)
    if (part.exists()) {
      updateState(modelId) {
        ModelDownloadInfo(
          state = ModelInstallStatus.PAUSED,
          downloadedBytes = part.length(),
          totalBytes = model.expectedSizeBytes,
        )
      }
    }
  }

  @Synchronized
  fun deleteModel(modelId: String) {
    backgroundPausedModelIds.remove(modelId)
    activeCalls.remove(modelId)?.let { runCatching { it.cancel() } }
    activeJobs.remove(modelId)?.cancel()
    val model = catalog.firstOrNull { it.id == modelId } ?: return
    modelFile(model).delete()
    partialFile(model).delete()
    updateState(modelId) {
      ModelDownloadInfo(
        state = ModelInstallStatus.NOT_DOWNLOADED,
        downloadedBytes = 0L,
        totalBytes = model.expectedSizeBytes,
      )
    }
    refreshTotalStorage()
  }

  private fun verifySizeRoughly(actualBytes: Long, expectedBytes: Long): Boolean {
    if (actualBytes < 10L * 1024L * 1024L) return false
    if (expectedBytes <= 0L) return true
    // Allow 12% variance for minor HF file repackaging while rejecting truncated downloads
    val ratio = actualBytes.toDouble() / expectedBytes.toDouble()
    return ratio in 0.88..1.15
  }

  private fun refreshTotalStorage() {
    val total = modelsDir().listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
    _totalStorageBytes.value = total
  }

  private fun updateState(modelId: String, transform: (ModelDownloadInfo) -> ModelDownloadInfo) {
    _states.update { map ->
      val current = map[modelId] ?: ModelDownloadInfo()
      map + (modelId to transform(current))
    }
  }

  fun close() {
    activeCalls.values.forEach { runCatching { it.cancel() } }
    activeCalls.clear()
    activeJobs.values.forEach { it.cancel() }
    activeJobs.clear()
    scope.cancel()
  }
}
