package com.example.data.ai

import com.example.domain.model.AiModelDescriptor

/**
 * Verified registry containing the single default downloadable `.litertlm` model hosted on
 * Hugging Face (`litert-community`). No authentication token is required and nothing is
 * auto-downloaded without explicit confirmation or first-run setup with sufficient storage.
 */
object LocalEngineRegistry {
  const val DEFAULT_MODEL_ID = "qwen2.5-1.5b-it"

  val catalog: List<AiModelDescriptor> = listOf(
    AiModelDescriptor(
      id = DEFAULT_MODEL_ID,
      name = "Qwen2.5 1.5B Instruct",
      family = "Qwen2.5",
      parameterSize = "1.5B",
      quantization = "Q8 (ekv4096)",
      fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
      downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
      sourceRepo = "litert-community/Qwen2.5-1.5B-Instruct",
      expectedSizeBytes = 1_597_922_856L,
      contextWindowTokens = 4096,
      recommendedRamGb = 6,
      minRamGb = 5,
      capabilities = listOf("Text Only", "Coding", "Documents & RAG", "Multilingual"),
      description = "Default offline instruction-tuned model for everyday chat, Hinglish, complete coding, PDF/Office document Q&A, and OCR-assisted image text reading.",
      supportsGpu = true,
      supportsVision = false,
      licenseNote = "Apache 2.0 · litert-community",
    ),
  )

  fun findById(id: String): AiModelDescriptor =
    catalog.firstOrNull { it.id == id }
      ?: catalog.first()
}
