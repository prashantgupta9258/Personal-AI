package com.example.data.ai

import com.example.domain.model.AiModelDescriptor
import com.example.domain.model.ChatMessage
import com.example.domain.model.EngineStatus
import com.example.domain.model.InferenceConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Events emitted during local on-device LLM inference.
 */
sealed class LocalInferenceEvent {
  data class Token(
    val chunk: String,
    val tokensSoFar: Int,
    val tokensPerSecond: Float,
    val omittedHistoryCount: Int = 0,
  ) : LocalInferenceEvent()

  data class Completed(
    val fullText: String,
    val totalTokens: Int,
    val tokensPerSecond: Float,
    val elapsedMs: Long,
    val omittedHistoryCount: Int = 0,
  ) : LocalInferenceEvent()

  data class Stopped(
    val partialText: String,
    val elapsedMs: Long,
  ) : LocalInferenceEvent()

  data class ModelNotReady(
    val title: String,
    val detail: String,
  ) : LocalInferenceEvent()

  data class Error(
    val title: String,
    val detail: String,
  ) : LocalInferenceEvent()
}

data class LoadModelResult(
  val success: Boolean,
  val modelId: String,
  val activeBackend: String = "CPU",
  val message: String,
  val fellBackToCpu: Boolean = false,
)

/**
 * Dedicated interface for model initialization, loading, unloading, and status inspection.
 */
interface ModelLoader {
  val status: StateFlow<EngineStatus>
  suspend fun initializeModel(
    model: AiModelDescriptor,
    localFilePath: String,
    config: InferenceConfig,
    requireVision: Boolean = false,
  ): LoadModelResult

  suspend fun loadModel(
    model: AiModelDescriptor,
    localFilePath: String,
    config: InferenceConfig,
    requireVision: Boolean = false,
  ): LoadModelResult

  suspend fun unloadModel()
  fun getModelStatus(): EngineStatus
  fun close()
}

/**
 * Dedicated interface for synchronous and streaming prompt inference.
 */
interface LocalInferenceEngine {
  suspend fun generateResponse(
    conversationId: String,
    prompt: String,
    history: List<ChatMessage>,
    config: InferenceConfig,
    imageFilePaths: List<String> = emptyList(),
  ): Result<String>

  fun streamResponse(
    conversationId: String,
    prompt: String,
    history: List<ChatMessage>,
    config: InferenceConfig,
    imageFilePaths: List<String> = emptyList(),
  ): Flow<LocalInferenceEvent>

  suspend fun stopGeneration()
  fun resetConversationSession()
}

/**
 * Unified local AI engine contract matching the Part 2 modular architecture.
 */
interface AIEngine : ModelLoader, LocalInferenceEngine {
  fun getAvailableModels(): List<AiModelDescriptor>
}
