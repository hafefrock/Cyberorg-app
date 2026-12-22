package io.github.hafefrock.mcpbase.ai

enum class AiEngineMode(val id: String) {
  CLOUD("cloud"),
  LOCAL("local");

  companion object {
    fun fromId(id: String?): AiEngineMode =
      entries.firstOrNull { it.id == id } ?: CLOUD
  }
}

enum class AiApiStyle {
  ANTIGRAVITY,
  GEMINI,
  OPENAI_COMPAT,
}

enum class AiProviderPreset(
  val id: String,
  val displayName: String,
  val apiStyle: AiApiStyle,
  val defaultBaseUrl: String,
  val defaultModel: String,
  val suggestedModels: List<String>,
  val keyHint: String,
  val freeTierNote: String,
) {
  ANTIGRAVITY(
    id = "antigravity",
    displayName = "Antigravity (Agent Utama)",
    apiStyle = AiApiStyle.ANTIGRAVITY,
    defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
    defaultModel = "antigravity-preview-09-2026",
    suggestedModels = listOf(
      "antigravity-preview-09-2026",
    ),
    keyHint = "AIza... (API Key Google AI Studio)",
    freeTierNote = "Google Antigravity adalah managed agent (bukan model biasa) yang dijalankan lewat Gemini Interactions API (v1beta/interactions) dengan sandbox cloud & API Key Google AI Studio.",
  ),
  GEMINI(
    id = "gemini",
    displayName = "Gemini (Standard)",
    apiStyle = AiApiStyle.GEMINI,
    defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
    defaultModel = "gemini-3.8-flash",
    suggestedModels = listOf(
      "gemini-3.8-flash",
      "gemini-4-hydrogen",
      "gemini-3.5-flash-lite",
      "gemma-4-31b-it",
    ),
    keyHint = "AIza...",
    freeTierNote = "Model Free Tier aktif Google AI Studio (dengan batas RPM/TPM/RPD gratis per proyek).",
  ),
  GROQ(
    id = "groq",
    displayName = "Groq (Cepat / Gratis)",
    apiStyle = AiApiStyle.OPENAI_COMPAT,
    defaultBaseUrl = "https://api.groq.com/openai/v1",
    defaultModel = "llama-3.3-70b-versatile",
    suggestedModels = listOf(
      "llama-3.3-70b-versatile",
      "qwen/qwen3-32b",
      "llama-3.1-8b-instant",
    ),
    keyHint = "gsk_...",
    freeTierNote = "Kuota rate-limit gratis sangat cepat untuk coding dan chat.",
  ),
  OPENROUTER(
    id = "openrouter",
    displayName = "OpenRouter",
    apiStyle = AiApiStyle.OPENAI_COMPAT,
    defaultBaseUrl = "https://openrouter.ai/api/v1",
    defaultModel = "google/gemini-2.5-flash",
    suggestedModels = listOf(
      "google/gemini-2.5-flash",
      "qwen/qwen-2.5-coder-32b-instruct:free",
    ),
    keyHint = "sk-or-v1-...",
    freeTierNote = "Satu API Key untuk akses Gemini, Qwen, dan model gratis (:free).",
  ),
  CUSTOM(
    id = "custom",
    displayName = "Custom OpenAI URL",
    apiStyle = AiApiStyle.OPENAI_COMPAT,
    defaultBaseUrl = "http://127.0.0.1:11434/v1",
    defaultModel = "qwen2.5-coder:3b",
    suggestedModels = listOf(
      "qwen2.5-coder:3b",
      "gemma3:4b",
    ),
    keyHint = "Opsional (Bearer token)",
    freeTierNote = "Cocok untuk Ollama LAN, vLLM, LM Studio, atau proxy lokal.",
  );

  companion object {
    fun fromId(id: String?): AiProviderPreset =
      entries.firstOrNull { it.id == id } ?: ANTIGRAVITY
  }
}

data class AiConfig(
  val engineMode: AiEngineMode = AiEngineMode.CLOUD,
  val cloudPreset: AiProviderPreset = AiProviderPreset.ANTIGRAVITY,
  val cloudModelsByProvider: Map<String, String> = emptyMap(),
  val customBaseUrl: String = AiProviderPreset.CUSTOM.defaultBaseUrl,
  val localSelectedModelPath: String = "",
  val localServerPort: Int = 8080,
  val localContextSize: Int = 4096,
  val localThreads: Int = 4,
  val mcpToolsEnabled: Boolean = true,
  val autoApproveReadOnlyTools: Boolean = true,
  val customSystemPrompt: String = "",
) {
  fun activeCloudModel(): String {
    val configured = cloudModelsByProvider[cloudPreset.id]?.trim().orEmpty()
    return configured.ifEmpty { cloudPreset.defaultModel }
  }
}

enum class AiRamFit {
  RECOMMENDED,
  COMPATIBLE,
  HEAVY,
}

data class AiLocalModelSpec(
  val id: String,
  val displayName: String,
  val family: String,
  val paramsLabel: String,
  val quantLabel: String,
  val approxSizeMb: Int,
  val minRamMb: Int,
  val downloadUrl: String,
  val fileName: String,
  val highlight: String,
  val summary: String,
) {
  fun evaluateRamFit(deviceRamMb: Long): AiRamFit {
    if (deviceRamMb <= 0L) return AiRamFit.COMPATIBLE
    return when {
      deviceRamMb >= minRamMb + 1024L -> AiRamFit.RECOMMENDED
      deviceRamMb >= minRamMb -> AiRamFit.COMPATIBLE
      else -> AiRamFit.HEAVY
    }
  }
}

data class AiInstalledModel(
  val filePath: String,
  val fileName: String,
  val displayName: String,
  val sizeBytes: Long,
  val catalogId: String? = null,
)

data class AiDownloadProgress(
  val catalogId: String,
  val fileName: String,
  val downloadedBytes: Long,
  val totalBytes: Long,
) {
  val percent: Int
    get() = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else -1
}

data class AiLocalServerStatus(
  val isLlamaInstalled: Boolean = false,
  val isRunning: Boolean = false,
  val isBusy: Boolean = false,
  val activeModelPath: String = "",
  val port: Int = 8080,
  val statusMessage: String = "",
)

enum class AiMessageRole(val id: String) {
  USER("user"),
  ASSISTANT("assistant"),
  TOOL("tool");

  companion object {
    fun fromId(id: String?): AiMessageRole =
      entries.firstOrNull { it.id == id } ?: ASSISTANT
  }
}

data class AiToolExecutionTrace(
  val toolName: String,
  val argumentsSummary: String,
  val outputSummary: String,
  val isError: Boolean,
)

/**
 * Berkas yang dilampirkan pengguna ke sebuah pesan. Salinannya disimpan di folder privat aplikasi
 * ([path]); gambar sudah diperkecil, file teks disisipkan ke prompt saat dikirim.
 */
data class AiAttachment(
  val name: String,
  val mimeType: String,
  val path: String,
  val isImage: Boolean,
)

data class AiMessage(
  val id: String,
  val role: AiMessageRole,
  val text: String,
  val timestampMs: Long,
  val engineLabel: String = "",
  val toolTraces: List<AiToolExecutionTrace> = emptyList(),
  val isError: Boolean = false,
  val attachments: List<AiAttachment> = emptyList(),
)

data class AiChatThread(
  val id: String,
  val title: String,
  val updatedAtMs: Long,
  val messages: List<AiMessage>,
  val lastInteractionId: String = "",
  val antigravityEnvId: String = "",
)

data class AiPendingToolApproval(
  val callId: String,
  val toolName: String,
  val argumentsJson: String,
  val isReadOnlyLikely: Boolean,
  /** Pratinjau perubahan bila tool yang diminta menulis berkas; null untuk tool lain. */
  val fileChange: FileChangePreview? = null,
)

data class AiConnectionTestResult(
  val success: Boolean,
  val message: String,
)

/**
 * Keadaan dialog "Berkas sandbox": daftar berkas hasil kerja agen di sandbox Antigravity milik percakapan
 * aktif. [savingPath] berisi path berkas yang sedang diunduh ke HP (null bila tidak ada).
 */
data class AiSandboxFilesState(
  val environmentId: String,
  val isLoading: Boolean = false,
  val files: List<AiSandboxFile> = emptyList(),
  val omitted: Int = 0,
  val error: String? = null,
  val savingPath: String? = null,
)

data class AiUiState(
  val config: AiConfig = AiConfig(),
  val apiKeyConfiguredByProvider: Map<String, Boolean> = emptyMap(),
  val apiKeyMaskedByProvider: Map<String, String> = emptyMap(),
  val threads: List<AiChatThread> = emptyList(),
  val activeThreadId: String = "",
  val isGenerating: Boolean = false,
  val generationStatusText: String = "",
  val pendingToolApproval: AiPendingToolApproval? = null,
  val deviceRamMb: Long = 0L,
  val availableStorageMb: Long = 0L,
  val catalogModels: List<AiLocalModelSpec> = AiLocalModelCatalog.MODELS,
  val installedModels: List<AiInstalledModel> = emptyList(),
  val downloadProgress: AiDownloadProgress? = null,
  val localServerStatus: AiLocalServerStatus = AiLocalServerStatus(),
  val activeToolCount: Int = 0,
  val connectionTestResult: AiConnectionTestResult? = null,
  val isTestingConnection: Boolean = false,
  val statusBanner: String? = null,
  /** Lampiran yang sudah dipilih tetapi belum dikirim (ikut terkirim bersama pesan berikutnya). */
  val pendingAttachments: List<AiAttachment> = emptyList(),
) {
  val activeThread: AiChatThread?
    get() = threads.firstOrNull { it.id == activeThreadId } ?: threads.firstOrNull()

  fun hasActiveCloudApiKey(): Boolean {
    if (config.cloudPreset == AiProviderPreset.CUSTOM) return true
    if (apiKeyConfiguredByProvider[config.cloudPreset.id] == true) return true
    if (config.cloudPreset == AiProviderPreset.ANTIGRAVITY &&
      apiKeyConfiguredByProvider[AiProviderPreset.GEMINI.id] == true
    ) {
      return true
    }
    return false
  }

  fun activeEngineBadge(): String {
    return if (config.engineMode == AiEngineMode.CLOUD) {
      val shortProvider = config.cloudPreset.displayName.substringBefore(" (")
      val modelLabel = config.activeCloudModel().let {
        if (it == "antigravity-preview-09-2026") "antigravity" else it
      }
      "$shortProvider • $modelLabel"
    } else {
      val selectedName =
        installedModels.firstOrNull { it.filePath == config.localSelectedModelPath }?.displayName
          ?: "Belum dipilih"
      "Lokal • $selectedName"
    }
  }
}

fun interface AiOperationCallback {
  fun onComplete(success: Boolean, message: String)
}

fun interface AiUiStateListener {
  fun onStateChanged(state: AiUiState)
}

interface AiHostBridge {
  fun getDeviceRamMb(): Long

  fun getAvailableStorageMb(): Long

  fun getModelsDirPath(): String

  fun isLlamaServerInstalled(): Boolean

  fun probeLocalServer(port: Int): Boolean

  fun installLlamaServer(callback: AiOperationCallback)

  fun startLlamaServer(
    modelPath: String,
    port: Int,
    contextSize: Int,
    threads: Int,
    callback: AiOperationCallback,
  )

  fun stopLlamaServer(callback: AiOperationCallback)

  fun runCommandInTerminal(command: String)

  /**
   * Isi (scrollback) sesi terminal Termux yang sedang aktif sebagai teks polos, atau null bila tidak
   * ada sesi/isi yang bisa dibaca. Aman dipanggil dari thread mana pun.
   */
  fun readTerminalTranscript(): String? = null

  fun openFloatingAiOverlay()

  fun openAiSettings()
}
