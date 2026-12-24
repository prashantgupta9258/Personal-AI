package com.example.data.ai

import com.example.domain.model.AiModelDescriptor

/**
 * Verified registry containing the downloadable `.litertlm` models hosted on Hugging Face
 * (`litert-community`). Both repositories are Apache 2.0, ungated (no token required), and
 * support multimodal Vision + Text with on-demand vision loading.
 *
 * - Default auto-download model: [Gemma 4 E2B Instruct] (`gemma-4-e2b-it`)
 * - Optional higher-capability upgrade: [Gemma 4 E4B Instruct] (`gemma-4-e4b-it`)
 */
object LocalEngineRegistry {
  const val DEFAULT_MODEL_ID = "gemma-4-e2b-it"
  const val OPTIONAL_E4B_MODEL_ID = "gemma-4-e4b-it"

  val catalog: List<AiModelDescriptor> = listOf(
    AiModelDescriptor(
      id = DEFAULT_MODEL_ID,
      name = "Gemma 4 E2B Instruct",
      family = "Gemma 4",
      parameterSize = "E2B",
      quantization = "Mobile Mix (2/4/8-bit)",
      fileName = "gemma-4-E2B-it.litertlm",
      downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
      sourceRepo = "litert-community/gemma-4-E2B-it-litert-lm",
      expectedSizeBytes = 2_481_831_936L,
      contextWindowTokens = 8192,
      recommendedRamGb = 8,
      minRamGb = 5,
      capabilities = listOf("Vision + Text", "Reasoning", "Coding", "Documents & RAG", "Multilingual"),
      description = "Default offline model (~2.3 GB). Multimodal Vision + Text loaded on demand with strong Hinglish/English chat, coding, PDF/Office Q&A, and image understanding. Supports up to 32K context (capped for mobile RAM). Recommended: 6–8 GB+ RAM.",
      supportsGpu = true,
      supportsVision = true,
      licenseNote = "Apache 2.0 · litert-community",
    ),
    AiModelDescriptor(
      id = OPTIONAL_E4B_MODEL_ID,
      name = "Gemma 4 E4B Instruct",
      family = "Gemma 4",
      parameterSize = "E4B",
      quantization = "Mobile Mix (2/4/8-bit)",
      fileName = "gemma-4-E4B-it.litertlm",
      downloadUrl = "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm",
      sourceRepo = "litert-community/gemma-4-E4B-it-litert-lm",
      expectedSizeBytes = 3_486_040_064L,
      contextWindowTokens = 8192,
      recommendedRamGb = 12,
      minRamGb = 7,
      capabilities = listOf("Vision + Text", "Advanced Reasoning", "Coding", "Documents & RAG", "Multilingual"),
      description = "Optional larger upgrade (~3.25 GB) for higher accuracy in complex reasoning, coding, documents, and image analysis. Recommended for 8–12 GB+ RAM phones and tablets.",
      supportsGpu = true,
      supportsVision = true,
      licenseNote = "Apache 2.0 · litert-community",
    ),
  )

  fun findById(id: String): AiModelDescriptor =
    catalog.firstOrNull { it.id == id }
      ?: catalog.first()
}
