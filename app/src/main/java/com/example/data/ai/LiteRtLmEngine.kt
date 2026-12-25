package com.example.data.ai

import android.content.Context
import com.example.domain.model.AiModelDescriptor
import com.example.domain.model.ChatMessage
import com.example.domain.model.EngineConnectionState
import com.example.domain.model.EngineStatus
import com.example.domain.model.InferenceConfig
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Production on-device LLM engine powered by Google AI Edge LiteRT-LM (native CPU / GPU).
 *
 * Strictly follows LiteRT-LM lifecycle & threading guarantees:
 * - Single-thread background executor owns initialize, sendMessageAsync, cancelProcess, and close.
 * - Mutex prevents concurrent load/unload/close races.
 * - Never closes an engine whose initialize() failed.
 * - Always closes Conversation before Engine, each at most once.
 * - Falls back automatically from GPU to CPU when OpenCL/GPU init is unavailable.
 */
class LiteRtLmEngine(
  private val context: Context,
  private val modelsCatalog: List<AiModelDescriptor> = LocalEngineRegistry.catalog,
) : AIEngine {

  private val executor = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "PersonalAI-LiteRT-LM").apply { isDaemon = true }
  }
  private val engineDispatcher = executor.asCoroutineDispatcher()
  private val lifecycleScope = CoroutineScope(SupervisorJob() + engineDispatcher)
  private val mutex = Mutex()

  private var engine: Engine? = null
  private var activeConversation: Conversation? = null
  private var loadedModel: AiModelDescriptor? = null
  private var loadedModelPath: String? = null
  private var loadedBackendName: String = "CPU"
  private var loadedVisionBackendName: String? = null
  private var loadedContextLength: Int = 2048
  private var activeConversationId: String? = null
  private var activeConfigSignature: String? = null
  private var activeEstimatedKvTokens: Int = 0

  private val isStreaming = AtomicBoolean(false)
  private val stopRequested = AtomicBoolean(false)

  private val initialModel = modelsCatalog.firstOrNull { it.id == LocalEngineRegistry.DEFAULT_MODEL_ID }
    ?: modelsCatalog.first()

  private val _status = MutableStateFlow(
    EngineStatus(
      state = EngineConnectionState.UNLOADED,
      activeModelId = initialModel.id,
      activeModelName = initialModel.name,
      loadedModelId = null,
      activeBackend = "CPU",
      isDownloaded = false,
      detailMessage = "Download and load a local model in AI Models to chat completely offline.",
    )
  )
  override val status: StateFlow<EngineStatus> = _status.asStateFlow()

  override fun getAvailableModels(): List<AiModelDescriptor> = modelsCatalog

  override fun getModelStatus(): EngineStatus = _status.value

  override suspend fun initializeModel(
    model: AiModelDescriptor,
    localFilePath: String,
    config: InferenceConfig,
  ): LoadModelResult = loadModel(model, localFilePath, config)

  override suspend fun loadModel(
    model: AiModelDescriptor,
    localFilePath: String,
    config: InferenceConfig,
  ): LoadModelResult = withContext(engineDispatcher) {
    mutex.withLock {
      ensureNativeLibraryPreloaded()
      val file = File(localFilePath)
      if (!file.exists() || file.length() <= 1024L * 1024L) {
        val msg = "Model file is missing or incomplete. Please download ${model.name} first."
        _status.value = EngineStatus(
          state = EngineConnectionState.ERROR,
          activeModelId = model.id,
          activeModelName = model.name,
          loadedModelId = null,
          isDownloaded = file.exists(),
          detailMessage = msg,
        )
        return@withLock LoadModelResult(success = false, modelId = model.id, message = msg)
      }

      // Skip reload if exact same file & effective context length are already active
      val requestedMaxTokens = minOf(config.contextLength, model.contextWindowTokens)
      if (
        engine != null &&
        loadedModelPath == file.absolutePath &&
        loadedContextLength == requestedMaxTokens
      ) {
        return@withLock LoadModelResult(
          success = true,
          modelId = model.id,
          activeBackend = loadedBackendName,
          message = "${model.name} is already loaded on $loadedBackendName.",
        )
      }

      // Unload previous model safely before allocating a new one
      releaseInternal()

      val hasGpuSupport = DeviceCapabilityChecker.hasOpenClLibrary()
      val tryGpu = config.preferGpu && model.supportsGpu && hasGpuSupport

      _status.value = EngineStatus(
        state = EngineConnectionState.LOADING,
        activeModelId = model.id,
        activeModelName = model.name,
        loadedModelId = null,
        activeBackend = if (tryGpu) "GPU" else "CPU",
        isDownloaded = true,
        detailMessage = "Loading ${model.name} into memory…",
      )

      val maxTokens = minOf(config.contextLength, model.contextWindowTokens)
      var effectiveMaxTokens = maxTokens
      var fellBackToCpu = false
      var loadedVision = model.supportsVision

      val initOutcome = run {
        if (tryGpu) {
          val gpuResult = runCatching {
            tryInitEngine(
              absolutePath = file.absolutePath,
              backend = Backend.GPU(),
              visionBackend = if (model.supportsVision) Backend.GPU() else null,
              maxNumTokens = maxTokens,
            )
          }
          if (gpuResult.isSuccess) {
            return@run Triple(gpuResult.getOrThrow(), "GPU", if (model.supportsVision) "GPU" else null)
          }
          fellBackToCpu = true
        }

        val cpuThreads = optimalCpuThreadCount()
        val cpuResult = runCatching {
          tryInitEngine(
            absolutePath = file.absolutePath,
            backend = Backend.CPU(threadCount = cpuThreads),
            visionBackend = if (model.supportsVision) Backend.CPU(threadCount = cpuThreads) else null,
            maxNumTokens = maxTokens,
          )
        }
        if (cpuResult.isSuccess) {
          return@run Triple(cpuResult.getOrThrow(), "CPU", if (model.supportsVision) "CPU" else null)
        }

        val firstCpuErr = cpuResult.exceptionOrNull()!!
        // Clear stale LiteRT-LM cache and retry once when external weights / cache errors occur
        if (isCacheOrExternalWeightError(firstCpuErr)) {
          clearEngineCache()
          val retryResult = runCatching {
            tryInitEngine(
              absolutePath = file.absolutePath,
              backend = Backend.CPU(threadCount = cpuThreads),
              visionBackend = if (model.supportsVision) Backend.CPU(threadCount = cpuThreads) else null,
              maxNumTokens = maxTokens,
            )
          }
          if (retryResult.isSuccess) {
            return@run Triple(retryResult.getOrThrow(), "CPU", if (model.supportsVision) "CPU" else null)
          }
        }

        // If vision sub-model initialization fails on constrained hardware, fall back to text-only
        // so Chat and all 15 AI Tools remain usable offline.
        if (model.supportsVision) {
          val textOnlyResult = runCatching {
            tryInitEngine(
              absolutePath = file.absolutePath,
              backend = Backend.CPU(threadCount = cpuThreads),
              visionBackend = null,
              maxNumTokens = maxTokens,
            )
          }
          if (textOnlyResult.isSuccess) {
            loadedVision = false
            return@run Triple(textOnlyResult.getOrThrow(), "CPU", null)
          }
        }

        // Low-RAM (e.g., 6 GB phone with tight free memory) fallback: cap KV cache at 1024 tokens text-only
        if (maxTokens > 1024) {
          val lowMemResult = runCatching {
            tryInitEngine(
              absolutePath = file.absolutePath,
              backend = Backend.CPU(threadCount = cpuThreads.coerceAtMost(4)),
              visionBackend = null,
              maxNumTokens = 1024,
            )
          }
          if (lowMemResult.isSuccess) {
            loadedVision = false
            effectiveMaxTokens = 1024
            return@run Triple(lowMemResult.getOrThrow(), "CPU", null)
          }
        }

        return@withLock failLoad(model, firstCpuErr)
      }

      engine = initOutcome.first
      loadedModel = model
      loadedModelPath = file.absolutePath
      loadedBackendName = initOutcome.second
      loadedVisionBackendName = initOutcome.third
      loadedContextLength = effectiveMaxTokens
      activeConversationId = null
      activeConfigSignature = null

      val modeLabel = if (loadedVision) "Vision + Text" else "Text only"
      val loadMsg = when {
        effectiveMaxTokens < maxTokens ->
          "${model.name} (Text only · ${effectiveMaxTokens}-token memory-saver) loaded on CPU."
        model.supportsVision && !loadedVision ->
          "${model.name} (Text only) loaded on CPU. Vision backend unavailable; OCR still works for images."
        fellBackToCpu ->
          "${model.name} ($modeLabel) loaded on CPU (GPU backend unavailable on this device)."
        else ->
          "${model.name} ($modeLabel) loaded on $loadedBackendName. Ready offline."
      }

      _status.value = EngineStatus(
        state = EngineConnectionState.READY,
        activeModelId = model.id,
        activeModelName = model.name,
        loadedModelId = model.id,
        loadedSupportsVision = loadedVision,
        activeBackend = loadedBackendName,
        visionBackend = loadedVisionBackendName,
        isDownloaded = true,
        detailMessage = loadMsg,
      )

      LoadModelResult(
        success = true,
        modelId = model.id,
        activeBackend = loadedBackendName,
        message = loadMsg,
        fellBackToCpu = fellBackToCpu,
      )
    }
  }

  private fun tryInitEngine(
    absolutePath: String,
    backend: Backend,
    visionBackend: Backend?,
    maxNumTokens: Int,
  ): Engine {
    ensureNativeLibraryPreloaded()
    runCatching { Engine.setNativeMinLogSeverity(LogSeverity.ERROR) }
    val cacheDir = engineCacheDir()
    val engineConfig = EngineConfig(
      modelPath = absolutePath,
      backend = backend,
      visionBackend = visionBackend,
      maxNumTokens = maxNumTokens,
      cacheDir = cacheDir.absolutePath,
    )
    val candidate = Engine(engineConfig)
    // Only return candidate after initialize() succeeds; never call close() if initialize() throws.
    candidate.initialize()
    return candidate
  }

  private fun engineCacheDir(): File = File(context.cacheDir, "litertlm_cache").apply {
    if (!exists()) mkdirs()
  }

  private fun clearEngineCache() {
    runCatching {
      val dir = File(context.cacheDir, "litertlm_cache")
      if (dir.exists()) {
        dir.deleteRecursively()
      }
      dir.mkdirs()
    }
  }

  private fun isCacheOrExternalWeightError(error: Throwable): Boolean {
    val raw = error.message.orEmpty()
    return raw.contains("tflite_weights", ignoreCase = true) ||
      raw.contains("tf_lite_embedder", ignoreCase = true) ||
      raw.contains("external_weight", ignoreCase = true) ||
      raw.contains("cache", ignoreCase = true)
  }

  private fun failLoad(model: AiModelDescriptor, error: Throwable): LoadModelResult {
    val readable = mapErrorMessage(error, model.name)
    _status.value = EngineStatus(
      state = EngineConnectionState.ERROR,
      activeModelId = model.id,
      activeModelName = model.name,
      loadedModelId = null,
      isDownloaded = true,
      detailMessage = readable,
    )
    return LoadModelResult(
      success = false,
      modelId = model.id,
      message = readable,
    )
  }

  override suspend fun unloadModel() {
    withContext(engineDispatcher) {
      mutex.withLock {
        val current = loadedModel ?: modelsCatalog.first()
        releaseInternal()
        _status.value = EngineStatus(
          state = EngineConnectionState.UNLOADED,
          activeModelId = current.id,
          activeModelName = current.name,
          loadedModelId = null,
          activeBackend = "CPU",
          isDownloaded = false,
          detailMessage = "${current.name} unloaded from memory.",
        )
      }
    }
  }

  override fun resetConversationSession() {
    lifecycleScope.launch {
      mutex.withLock {
        closeActiveConversation()
      }
    }
  }

  override suspend fun stopGeneration() {
    stopRequested.set(true)
    runCatching { activeConversation?.cancelProcess() }
  }

  override suspend fun generateResponse(
    conversationId: String,
    prompt: String,
    history: List<ChatMessage>,
    config: InferenceConfig,
    imageFilePaths: List<String>,
  ): Result<String> {
    val sb = StringBuilder()
    var failure: String? = null
    streamResponse(conversationId, prompt, history, config, imageFilePaths).collect { event ->
      when (event) {
        is LocalInferenceEvent.Token -> sb.append(event.chunk)
        is LocalInferenceEvent.Completed -> Unit
        is LocalInferenceEvent.Stopped -> Unit
        is LocalInferenceEvent.ModelNotReady -> failure = event.detail
        is LocalInferenceEvent.Error -> failure = event.detail
      }
    }
    return if (failure != null) Result.failure(IllegalStateException(failure)) else Result.success(sb.toString())
  }

  override fun streamResponse(
    conversationId: String,
    prompt: String,
    history: List<ChatMessage>,
    config: InferenceConfig,
    imageFilePaths: List<String>,
  ): Flow<LocalInferenceEvent> = flow {
    val currentEngine = engine
    val currentModel = loadedModel
    if (currentEngine == null || currentModel == null) {
      val needsVision = imageFilePaths.isNotEmpty()
      emit(
        LocalInferenceEvent.ModelNotReady(
          title = if (needsVision) "No vision model loaded" else "No local model loaded",
          detail = if (needsVision) {
            "Open AI Models to download and load Gemma 4 E2B Instruct (or Gemma 4 E4B Instruct) to inspect images directly on device."
          } else {
            "Open AI Models to download and load Gemma 4 E2B Instruct before generating offline responses."
          },
        )
      )
      return@flow
    }

    val validImagePaths = imageFilePaths.filter { File(it).let { f -> f.exists() && f.length() > 0L } }
    if (validImagePaths.isNotEmpty() && !currentModel.supportsVision) {
      emit(
        LocalInferenceEvent.ModelNotReady(
          title = "${currentModel.name} is text-only",
          detail = "The currently loaded model is text-only. Switch to Gemma 4 E2B Instruct or Gemma 4 E4B Instruct in AI Models for image understanding, or use Offline OCR.",
        )
      )
      return@flow
    }

    stopRequested.set(false)
    isStreaming.set(true)
    val startMs = System.currentTimeMillis()
    val outputBuffer = StringBuilder()
    var tokenCount = 0

    val effectiveSystemInstruction = buildString {
      append(config.systemInstruction.trim())
      val mem = config.memoryContext.trim()
      if (mem.isNotBlank()) {
        append("\n\n")
        val alreadyLabeled = mem.startsWith("User-approved", ignoreCase = true) ||
          mem.startsWith("Relevant", ignoreCase = true) ||
          mem.startsWith("Document", ignoreCase = true) ||
          mem.startsWith("[")
        if (!alreadyLabeled) {
          append("User-approved local memory (apply only when relevant):\n")
        }
        append(mem)
      }
    }
    val effectiveMaxTokens = minOf(config.contextLength, currentModel.contextWindowTokens)
    val systemTokens = ConversationContextManager.estimateTokens(effectiveSystemInstruction) + 24
    val latestPromptTokens = ConversationContextManager.estimateTokens(prompt) + 16
    val maxAllowedOutput = (effectiveMaxTokens - systemTokens - latestPromptTokens - 32).coerceAtLeast(128)
    val cappedOutputTokens = config.maxOutputTokens.coerceIn(128, maxAllowedOutput)

    val contextResult = ConversationContextManager.buildPrompt(
      history = history,
      latestUserPrompt = prompt,
      contextWindowTokens = effectiveMaxTokens,
      reservedOutputTokens = cappedOutputTokens,
      systemPromptTokens = systemTokens,
    )

    _status.value = _status.value.copy(
      state = EngineConnectionState.GENERATING,
      detailMessage = "Generating on $loadedBackendName…",
    )

    var shouldCloseSession = config.forceFreshSession
    try {
      val (conv, needsFresh) = mutex.withLock {
        val signature = "${config.temperature}_${config.topK}_${config.topP}_${cappedOutputTokens}_${effectiveSystemInstruction.hashCode()}"
        val wouldOverflowKv = activeConversation != null &&
          (activeEstimatedKvTokens + latestPromptTokens + cappedOutputTokens > effectiveMaxTokens - 48)
        val isFresh = config.forceFreshSession ||
          activeConversation == null ||
          activeConversationId != conversationId ||
          activeConfigSignature != signature ||
          contextResult.requiresReplay ||
          wouldOverflowKv

        val resolved = if (isFresh) {
          closeActiveConversation()
          val convConfig = ConversationConfig(
            systemInstruction = Contents.of(effectiveSystemInstruction),
            samplerConfig = SamplerConfig(
              topK = config.topK.coerceIn(1, 40),
              topP = config.topP.toDouble().coerceIn(0.1, 1.0),
              temperature = config.temperature.toDouble().coerceIn(0.0, 1.5),
            ),
            maxOutputToken = cappedOutputTokens,
            thinkingConfig = ThinkingConfig(enableThinking = false, thinkingTokenBudget = 0),
          )
          currentEngine.createConversation(convConfig).also {
            activeConversation = it
            activeConversationId = conversationId
            activeConfigSignature = signature
            activeEstimatedKvTokens = systemTokens
          }
        } else {
          checkNotNull(activeConversation)
        }
        resolved to isFresh
      }

      val messageText = ConversationContextManager.resolveEffectivePrompt(
        contextResult = contextResult,
        latestUserPrompt = prompt,
        needsFreshSession = needsFresh,
      )
      val sentTokens = ConversationContextManager.estimateTokens(messageText) + 16
      val asyncFlow = if (validImagePaths.isNotEmpty() && currentModel.supportsVision) {
        val parts = buildList<Content> {
          validImagePaths.forEach { path -> add(Content.ImageFile(path)) }
          add(Content.Text(messageText.ifBlank { "Describe what you see in the attached image(s)." }))
        }
        conv.sendMessageAsync(Contents.of(parts))
      } else {
        conv.sendMessageAsync(messageText)
      }

      val thinkStripper = StreamingThinkTagStripper()
      val loopGuard = RepetitionLoopGuard()
      var hitLoopStop = false
      asyncFlow.collect { chunk ->
        if (stopRequested.get() || hitLoopStop) {
          runCatching { conv.cancelProcess() }
          return@collect
        }
        val rawText = chunk.toString()
        if (rawText.isNotEmpty()) {
          tokenCount++
          val text = thinkStripper.consume(rawText)
          if (text.isNotEmpty()) {
            outputBuffer.append(text)
            val loopDecision = loopGuard.check(outputBuffer)
            if (loopDecision is LoopCheckResult.StopAndTruncate) {
              hitLoopStop = true
              shouldCloseSession = true
              val safeEnd = loopDecision.cleanLength.coerceIn(0, outputBuffer.length)
              outputBuffer.setLength(safeEnd)
              // Trim trailing whitespace/unclosed duplicate fence
              while (outputBuffer.isNotEmpty() && outputBuffer[outputBuffer.length - 1].isWhitespace()) {
                outputBuffer.setLength(outputBuffer.length - 1)
              }
              runCatching { conv.cancelProcess() }
              val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000f
              emit(
                LocalInferenceEvent.Token(
                  chunk = "",
                  tokensSoFar = tokenCount,
                  tokensPerSecond = tokenCount / elapsedSec,
                  omittedHistoryCount = contextResult.omittedMessageCount,
                )
              )
              return@collect
            }
            val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000f
            val tps = tokenCount / elapsedSec
            emit(
              LocalInferenceEvent.Token(
                chunk = text,
                tokensSoFar = tokenCount,
                tokensPerSecond = tps,
                omittedHistoryCount = contextResult.omittedMessageCount,
              )
            )
          }
          if (thinkStripper.hitEndMarker) {
            shouldCloseSession = true
            runCatching { conv.cancelProcess() }
            return@collect
          }
        }
      }
      if (!hitLoopStop && !thinkStripper.hitEndMarker) {
        val tail = thinkStripper.flush()
        if (tail.isNotEmpty()) {
          outputBuffer.append(tail)
          val loopDecision = loopGuard.check(outputBuffer)
          if (loopDecision is LoopCheckResult.StopAndTruncate) {
            shouldCloseSession = true
            val safeEnd = loopDecision.cleanLength.coerceIn(0, outputBuffer.length)
            outputBuffer.setLength(safeEnd)
            while (outputBuffer.isNotEmpty() && outputBuffer[outputBuffer.length - 1].isWhitespace()) {
              outputBuffer.setLength(outputBuffer.length - 1)
            }
          } else {
            val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000f
            emit(
              LocalInferenceEvent.Token(
                chunk = tail,
                tokensSoFar = tokenCount,
                tokensPerSecond = tokenCount / elapsedSec,
                omittedHistoryCount = contextResult.omittedMessageCount,
              )
            )
          }
        }
      }
      if (stopRequested.get()) {
        shouldCloseSession = true
      }

      val generatedTokensEstimate = ConversationContextManager.estimateTokens(outputBuffer.toString())
      activeEstimatedKvTokens = (activeEstimatedKvTokens + sentTokens + generatedTokensEstimate + 12)
        .coerceAtMost(effectiveMaxTokens)

      val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
      val tps = if (tokenCount > 0) tokenCount / (elapsedMs / 1000f) else 0f

      _status.value = _status.value.copy(
        state = EngineConnectionState.READY,
        lastTokensPerSecond = tps,
        lastElapsedMs = elapsedMs,
        detailMessage = "${currentModel.name} ready on $loadedBackendName · ${"%.1f".format(tps)} tok/s",
      )

      if (stopRequested.get()) {
        emit(LocalInferenceEvent.Stopped(partialText = outputBuffer.toString(), elapsedMs = elapsedMs))
      } else {
        emit(
          LocalInferenceEvent.Completed(
            fullText = outputBuffer.toString(),
            totalTokens = tokenCount,
            tokensPerSecond = tps,
            elapsedMs = elapsedMs,
            omittedHistoryCount = contextResult.omittedMessageCount,
          )
        )
      }
    } catch (e: CancellationException) {
      shouldCloseSession = true
      val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
      runCatching { activeConversation?.cancelProcess() }
      _status.value = _status.value.copy(
        state = EngineConnectionState.READY,
        detailMessage = "${currentModel.name} ready on $loadedBackendName.",
      )
      emit(LocalInferenceEvent.Stopped(partialText = outputBuffer.toString(), elapsedMs = elapsedMs))
      throw e
    } catch (e: Throwable) {
      shouldCloseSession = true
      val readable = mapErrorMessage(e, currentModel.name)
      _status.value = _status.value.copy(
        state = EngineConnectionState.READY,
        detailMessage = readable,
      )
      emit(LocalInferenceEvent.Error(title = "Inference failed", detail = readable))
    } finally {
      if (shouldCloseSession) {
        withContext(NonCancellable) {
          mutex.withLock {
            closeActiveConversation()
          }
        }
      }
      isStreaming.set(false)
    }
  }.flowOn(engineDispatcher)

  private suspend fun releaseInternal() {
    stopRequested.set(true)
    while (isStreaming.get()) {
      runCatching { activeConversation?.cancelProcess() }
      delay(60)
    }
    closeActiveConversation()
    val currentEngine = engine
    engine = null
    loadedModel = null
    loadedModelPath = null
    loadedVisionBackendName = null
    activeConfigSignature = null
    runCatching { currentEngine?.close() }
  }

  private fun closeActiveConversation() {
    val conv = activeConversation
    activeConversation = null
    activeConversationId = null
    activeConfigSignature = null
    activeEstimatedKvTokens = 0
    runCatching { conv?.close() }
  }

  override fun close() {
    lifecycleScope.launch {
      mutex.withLock {
        releaseInternal()
      }
      executor.shutdown()
    }.invokeOnCompletion {
      lifecycleScope.cancel()
    }
  }

  private fun mapErrorMessage(error: Throwable, modelName: String): String {
    val raw = error.message.orEmpty()
    return when {
      error is OutOfMemoryError || raw.contains("out of memory", ignoreCase = true) || raw.contains("alloc", ignoreCase = true) ->
        "Not enough RAM available to run $modelName. Close other background apps and try reloading."
      raw.contains("OpenCL", ignoreCase = true) ->
        "GPU OpenCL acceleration isn't available on this device. Falling back to CPU mode."
      raw.contains("tflite_weights", ignoreCase = true) || raw.contains("tf_lite_embedder", ignoreCase = true) ->
        "Could not open $modelName external weights. Install the latest app update (LiteRT-LM 0.21.0+) or delete and re-download the model in AI Models."
      raw.contains("corrupt", ignoreCase = true) || raw.contains("magic", ignoreCase = true) || raw.contains("invalid", ignoreCase = true) ->
        "The downloaded file for $modelName appears corrupted or incompatible. Delete and re-download it."
      raw.contains("abi", ignoreCase = true) || raw.contains("architecture", ignoreCase = true) || raw.contains("UnsatisfiedLinkError", ignoreCase = true) ->
        "This device's CPU architecture isn't supported by the LiteRT-LM native runtime (requires 64-bit ARM arm64-v8a)."
      raw.isNotBlank() -> "$modelName error: $raw"
      else -> "Failed to run $modelName locally. Please try reloading the model."
    }
  }

  companion object {
    private val nativePreloaded = AtomicBoolean(false)

    /**
     * Loads `liblitertlm_jni.so` explicitly before any LiteRT-LM class triggers
     * `NativeLibraryLoader.load()`, which otherwise invokes `nativeCheckLoaded()`
     * before calling `System.loadLibrary()` and logs an ART linkage error.
     */
    internal fun ensureNativeLibraryPreloaded() {
      if (nativePreloaded.compareAndSet(false, true)) {
        val loaded = runCatching {
          System.loadLibrary("litertlm_jni")
          true
        }.getOrDefault(false)
        if (!loaded) {
          nativePreloaded.set(false)
        }
      }
    }

    internal fun optimalCpuThreadCount(): Int =
      Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
  }
}

/**
 * Stateful streaming filter that removes `<think>...</think>` reasoning blocks emitted
 * by some reasoning models, even when tags are split
 * across token chunks.
 */
internal class StreamingThinkTagStripper {
  private val pending = StringBuilder()
  private var insideThink = false
  private var strippedLeadingWhitespace = false
  var hitEndMarker: Boolean = false
    private set

  fun consume(chunk: String): String {
    if (chunk.isEmpty() || hitEndMarker) return ""
    pending.append(chunk)
    val out = StringBuilder()
    while (pending.isNotEmpty() && !hitEndMarker) {
      if (insideThink) {
        val endIdx = pending.indexOf(CLOSE_TAG, ignoreCase = true)
        if (endIdx >= 0) {
          pending.delete(0, endIdx + CLOSE_TAG.length)
          insideThink = false
          strippedLeadingWhitespace = false
        } else {
          val keep = (CLOSE_TAG.length - 1).coerceAtMost(pending.length)
          pending.delete(0, pending.length - keep)
          break
        }
      } else {
        val startIdx = pending.indexOf(OPEN_TAG, ignoreCase = true)
        val markerIdx = findEarliestEndMarker(pending)
        if (markerIdx >= 0 && (startIdx < 0 || markerIdx < startIdx)) {
          out.append(pending.substring(0, markerIdx))
          pending.setLength(0)
          hitEndMarker = true
          break
        } else if (startIdx >= 0) {
          out.append(pending.substring(0, startIdx))
          pending.delete(0, startIdx + OPEN_TAG.length)
          insideThink = true
        } else {
          var holdLen = partialTagSuffixLength(pending, OPEN_TAG)
          for (marker in END_MARKERS) {
            holdLen = maxOf(holdLen, partialTagSuffixLength(pending, marker))
          }
          val emitEnd = pending.length - holdLen
          if (emitEnd > 0) {
            out.append(pending.substring(0, emitEnd))
            pending.delete(0, emitEnd)
          }
          break
        }
      }
    }
    return normalizeLeadingWhitespace(out.toString())
  }

  fun flush(): String {
    if (insideThink || hitEndMarker) {
      pending.setLength(0)
      return ""
    }
    val markerIdx = findEarliestEndMarker(pending)
    val raw = if (markerIdx >= 0) {
      hitEndMarker = true
      pending.substring(0, markerIdx)
    } else {
      pending.toString()
    }
    pending.setLength(0)
    return normalizeLeadingWhitespace(raw)
  }

  private fun findEarliestEndMarker(buffer: CharSequence): Int {
    var earliest = -1
    for (marker in END_MARKERS) {
      val idx = buffer.indexOf(marker, ignoreCase = false)
      if (idx >= 0 && (earliest < 0 || idx < earliest)) {
        earliest = idx
      }
    }
    return earliest
  }

  private fun normalizeLeadingWhitespace(text: String): String {
    val cleaned = stripControlMarkers(text)
    if (cleaned.isEmpty() || strippedLeadingWhitespace) return cleaned
    val trimmed = cleaned.trimStart('\r', '\n', ' ')
    if (trimmed.isNotEmpty()) {
      strippedLeadingWhitespace = true
    }
    return trimmed
  }

  private fun stripControlMarkers(text: String): String {
    var result = text
    for (marker in END_MARKERS) {
      val idx = result.indexOf(marker)
      if (idx >= 0) {
        hitEndMarker = true
        result = result.substring(0, idx)
      }
    }
    return result
  }

  private fun partialTagSuffixLength(buffer: CharSequence, tag: String): Int {
    val maxCheck = minOf(tag.length - 1, buffer.length)
    for (len in maxCheck downTo 1) {
      if (buffer.substring(buffer.length - len).equals(tag.substring(0, len), ignoreCase = true)) {
        return len
      }
    }
    return 0
  }

  companion object {
    private const val OPEN_TAG = "<think>"
    private const val CLOSE_TAG = "</think>"
    private val END_MARKERS = listOf(
      "<|im_end|>",
      "<|im_start|>",
      "<|endoftext|>",
      "<end_of_turn>",
      "<start_of_turn>",
      "<|eot_id|>",
      "<|end|>",
      "<|assistant|>",
      "<|user|>",
    )
  }
}

internal sealed class LoopCheckResult {
  data object Ok : LoopCheckResult()
  data class StopAndTruncate(val cleanLength: Int) : LoopCheckResult()
}

/**
 * Pure Kotlin real-time repetition loop detector for small on-device LLMs (where
 * LiteRT-LM's SamplerConfig does not expose repeatPenalty). Stops infinite duplicate
 * code blocks, repeated multi-line loops, and trailing phrase loops immediately.
 */
internal class RepetitionLoopGuard {
  private val punctuationOnlyLine = Regex("""^[\s{}()\[\];,.:`'"]*$""")
  private val dividerOrBoilerplateLine = Regex(
    """(-{6,}|={6,}|\*{6,}|_{6,})|^(?:std::)?(?:cout|cin|cerr|printf|scanf|getline|print|println|System\.out\.print(?:ln)?|return|break|continue|case\s+|default\s*:|//)""",
    RegexOption.IGNORE_CASE,
  )
  private val fencedBlockStart = Regex("""^```""")

  fun check(buffer: CharSequence): LoopCheckResult {
    val text = buffer.toString()
    if (text.length < 90) return LoopCheckResult.Ok

    // 1. Duplicate fenced code block detection (stops immediately on 2nd matching code block)
    checkDuplicateCodeBlock(text)?.let { return it }

    // 2. Repeated line / multi-line block detection
    checkRepeatedLines(text)?.let { return it }

    // 3. Repeated trailing substring (phrase loop, e.g. ABAB with len >= 36)
    checkTrailingSubstringLoop(text)?.let { return it }

    return LoopCheckResult.Ok
  }

  private fun checkDuplicateCodeBlock(text: String): LoopCheckResult.StopAndTruncate? {
    val lines = text.split('\n')
    data class FenceSpan(val startOffset: Int, val contentStart: Int, val contentEnd: Int, val closed: Boolean)

    val blocks = mutableListOf<FenceSpan>()
    var offset = 0
    var inFence = false
    var fenceStartOffset = 0
    var contentStartOffset = 0

    for (line in lines) {
      val trimmed = line.trim()
      if (fencedBlockStart.containsMatchIn(trimmed)) {
        if (!inFence) {
          inFence = true
          fenceStartOffset = offset
          contentStartOffset = (offset + line.length + 1).coerceAtMost(text.length)
        } else {
          blocks.add(FenceSpan(fenceStartOffset, contentStartOffset, offset, closed = true))
          inFence = false
        }
      }
      offset += line.length + 1
    }
    if (inFence) {
      blocks.add(FenceSpan(fenceStartOffset, contentStartOffset, text.length, closed = false))
    }

    if (blocks.size < 2) return null

    val latest = blocks.last()
    val latestNorm = normalizeCode(text.substring(latest.contentStart.coerceAtMost(text.length), latest.contentEnd.coerceAtMost(text.length)))
    if (latestNorm.length < 120) return null

    for (i in 0 until blocks.size - 1) {
      val prev = blocks[i]
      val prevNorm = normalizeCode(text.substring(prev.contentStart.coerceAtMost(text.length), prev.contentEnd.coerceAtMost(text.length)))
      if (prevNorm.length < 120) continue
      val minLen = minOf(prevNorm.length, latestNorm.length)
      val requiredPrefix = maxOf(140, (minLen * 0.85).toInt()).coerceAtMost(minLen)
      if (latestNorm == prevNorm || prevNorm.take(requiredPrefix) == latestNorm.take(requiredPrefix)) {
        return LoopCheckResult.StopAndTruncate(latest.startOffset)
      }
    }
    return null
  }

  private fun checkRepeatedLines(text: String): LoopCheckResult.StopAndTruncate? {
    data class LineEntry(val startOffset: Int, val trimmed: String)
    val nonEmpty = mutableListOf<LineEntry>()
    var offset = 0
    for (line in text.split('\n')) {
      val trimmed = line.trim()
      if (trimmed.isNotEmpty()) {
        nonEmpty.add(LineEntry(offset, trimmed))
      }
      offset += line.length + 1
    }

    // 2a. 4 identical consecutive meaningful lines
    if (nonEmpty.size >= 4) {
      val last = nonEmpty.last().trimmed
      if (last.length >= 6 && !punctuationOnlyLine.matches(last)) {
        val prev3 = nonEmpty.subList(nonEmpty.size - 4, nonEmpty.size - 1)
        if (prev3.all { it.trimmed == last }) {
          return LoopCheckResult.StopAndTruncate(nonEmpty[nonEmpty.size - 3].startOffset)
        }
      }
    }

    // 2b. Multi-line consecutive block loop (2..25 lines repeated verbatim, requiring substantial length to spare valid switch/if-else code)
    val maxBlock = minOf(25, nonEmpty.size / 2)
    for (blockSize in maxBlock downTo 2) {
      val secondStart = nonEmpty.size - blockSize
      val firstStart = secondStart - blockSize
      var allMatch = true
      var totalChars = 0
      var hasSubstantialLine = false
      for (k in 0 until blockSize) {
        val a = nonEmpty[firstStart + k].trimmed
        val b = nonEmpty[secondStart + k].trimmed
        if (a != b) {
          allMatch = false
          break
        }
        totalChars += a.length
        if (a.length >= 16 && !punctuationOnlyLine.matches(a)) {
          hasSubstantialLine = true
        }
      }
      if (allMatch && hasSubstantialLine && totalChars >= 80) {
        return LoopCheckResult.StopAndTruncate(nonEmpty[secondStart].startOffset)
      }
    }

    // 2c. Same substantial non-boilerplate line repeated >= 4 times inside the last 40 non-empty lines
    if (nonEmpty.size >= 8) {
      val windowStart = (nonEmpty.size - 40).coerceAtLeast(0)
      val latest = nonEmpty.last()
      if (latest.trimmed.length >= 28 &&
        !punctuationOnlyLine.matches(latest.trimmed) &&
        !dividerOrBoilerplateLine.containsMatchIn(latest.trimmed) &&
        !latest.trimmed.startsWith("```")
      ) {
        var count = 0
        for (i in windowStart until nonEmpty.size) {
          if (nonEmpty[i].trimmed == latest.trimmed) count++
        }
        if (count >= 4) {
          return LoopCheckResult.StopAndTruncate(latest.startOffset)
        }
      }
    }

    return null
  }

  private fun checkTrailingSubstringLoop(text: String): LoopCheckResult.StopAndTruncate? {
    val len = text.length
    val maxPeriod = minOf(220, len / 2)
    for (p in 48..maxPeriod) {
      val secondStart = len - p
      val firstStart = secondStart - p
      var match = true
      for (i in 0 until p) {
        if (text[firstStart + i] != text[secondStart + i]) {
          match = false
          break
        }
      }
      if (match) {
        val sample = text.substring(secondStart, len)
        if (sample.any { it.isLetterOrDigit() }) {
          return LoopCheckResult.StopAndTruncate(secondStart)
        }
      }
    }
    return null
  }

  private fun normalizeCode(raw: String): String =
    raw.replace(Regex("\\s+"), "")
}

