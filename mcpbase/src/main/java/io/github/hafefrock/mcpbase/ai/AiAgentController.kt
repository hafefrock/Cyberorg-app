package io.github.hafefrock.mcpbase.ai

import android.content.Context
import android.net.Uri
import io.github.hafefrock.mcpbase.apps.AppRegistry
import io.github.hafefrock.mcpbase.apps.AutomationSpec
import io.github.hafefrock.mcpbase.apps.McpToolDefinition
import io.github.hafefrock.mcpbase.apps.ToolDispatchResult
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Jumlah pesan terakhir yang ikut dikirim sebagai riwayat. Server lokal membaca prompt sangat lambat
 * di HP (sekitar 5 token per detik pada CPU kelas bawah), jadi riwayatnya dibuat pendek.
 */
private const val LOCAL_HISTORY_MESSAGES = 6
private const val CLOUD_HISTORY_MESSAGES = 14

/** Teks streaming dikirim ke layar paling sering sekali per interval ini agar tampilan tidak boros. */
private const val STREAM_UI_INTERVAL_MS = 120L

/** Di bawah kecepatan ini (token per detik) jawaban terasa lambat dan pengguna disarankan mengubah model. */
private const val SLOW_TOKENS_PER_SECOND = 4.0

/** Saran kecepatan baru muncul bila jawaban cukup panjang, supaya ukurannya bisa dipercaya. */
private const val SLOW_HINT_MIN_TOKENS = 16

/** Tool berkas MCP (nama sudah berawalan id aplikasi) untuk pratinjau perubahan di kartu izin. */
private const val FILES_WRITE_TOOL = "files_write"
private const val SAVE_SCRIPT_TOOL = "automation_save_script"
private const val READ_SCRIPT_TOOL = "automation_read_script"
private const val FILES_READ_TOOL = "files_read"

/** Teks pesan bila pengguna hanya mengirim lampiran tanpa mengetik apa pun. */
private const val DEFAULT_ATTACHMENT_PROMPT = "Tolong periksa lampiran ini."

class AiAgentController(
  private val context: Context,
  private val appRegistry: AppRegistry,
  private val hostBridgeProvider: () -> AiHostBridge?,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val apiKeyStore = AiApiKeyStore(context)
  private val configStore = AiConfigStore(context)
  private val threadStore = AiThreadStore(context)
  private val fileManager = AiModelFileManager(context)
  private val attachmentStore = AiAttachmentStore(context)
  private val httpClient = AiHttpClient()

  private var generationJob: Job? = null
  private var downloadJob: Job? = null
  private var pendingApprovalDeferred: CompletableDeferred<Boolean>? = null

  // Proses menyalakan llama-server yang sedang berjalan; tombol Jalankan, penyalaan awal, dan pesan
  // pertama berbagi satu proses supaya server yang sedang memuat model tidak dimatikan lalu dimulai ulang.
  private var serverStart: CompletableDeferred<Pair<Boolean, String>>? = null
  private var serverStartModelPath = ""
  private var warmUpAttemptedForModel = ""
  private var lastSpeedHintKey = ""

  private val _uiState = MutableStateFlow(AiUiState())
  val uiState: StateFlow<AiUiState> = _uiState.asStateFlow()

  // Teks jawaban yang sedang ditulis model lokal. Dipisah dari uiState agar pembaruan sering ini
  // tidak ikut disebarkan ke semua listener state.
  private val _streamingText = MutableStateFlow("")
  val streamingText: StateFlow<String> = _streamingText.asStateFlow()
  private val stateListeners = CopyOnWriteArrayList<AiUiStateListener>()

  init {
    val initialConfig = configStore.load()
    val initialThreads = threadStore.load().ifEmpty {
      listOf(createEmptyThread())
    }
    _uiState.value = AiUiState(
      config = initialConfig,
      apiKeyConfiguredByProvider = apiKeyStore.getConfiguredMap(),
      apiKeyMaskedByProvider = apiKeyStore.getMaskedMap(),
      threads = initialThreads,
      activeThreadId = initialThreads.first().id,
      activeToolCount = appRegistry.listActiveTools().size,
    )

    scope.launch {
      appRegistry.toolsRevision.collectLatest {
        _uiState.update { it.copy(activeToolCount = appRegistry.listActiveTools().size) }
      }
    }
    scope.launch {
      _uiState.collect { latest ->
        stateListeners.forEach { listener -> listener.onStateChanged(latest) }
      }
    }
    refreshEnvironment()
  }

  fun addStateListener(listener: AiUiStateListener) {
    stateListeners.addIfAbsent(listener)
    scope.launch {
      listener.onStateChanged(_uiState.value)
    }
  }

  fun removeStateListener(listener: AiUiStateListener) {
    stateListeners.remove(listener)
  }

  fun refreshEnvironment() {
    scope.launch(Dispatchers.IO) {
      val bridge = hostBridgeProvider()
      val modelsDir = bridge?.getModelsDirPath().orEmpty()
      val installed = if (modelsDir.isNotEmpty()) fileManager.scanInstalledModels(modelsDir) else emptyList()
      val ramMb = bridge?.getDeviceRamMb() ?: 0L
      val storageMb = bridge?.getAvailableStorageMb() ?: 0L
      val llamaInstalled = bridge?.isLlamaServerInstalled() ?: false
      val port = _uiState.value.config.localServerPort
      val serverUp = bridge?.probeLocalServer(port) ?: false

      _uiState.update { current ->
        var updatedConfig = current.config
        if (updatedConfig.localSelectedModelPath.isBlank() && installed.isNotEmpty()) {
          updatedConfig = updatedConfig.copy(localSelectedModelPath = installed.first().filePath)
          configStore.save(updatedConfig)
        }
        current.copy(
          config = updatedConfig,
          deviceRamMb = ramMb,
          availableStorageMb = storageMb,
          installedModels = installed,
          localServerStatus = current.localServerStatus.copy(
            isLlamaInstalled = llamaInstalled,
            isRunning = serverUp,
            port = port,
            activeModelPath = if (serverUp) {
              current.localServerStatus.activeModelPath.ifBlank { updatedConfig.localSelectedModelPath }
            } else {
              ""
            },
          ),
        )
      }
    }
  }

  fun createNewThread() {
    val thread = createEmptyThread()
    _uiState.update { state ->
      val nextThreads = listOf(thread) + state.threads
      threadStore.save(nextThreads)
      state.copy(threads = nextThreads, activeThreadId = thread.id)
    }
  }

  fun selectThread(threadId: String) {
    _uiState.update { it.copy(activeThreadId = threadId) }
  }

  fun deleteThread(threadId: String) {
    // Salinan lampiran milik sesi ini ikut dihapus supaya tidak menumpuk di penyimpanan.
    val doomedAttachments = _uiState.value.threads
      .firstOrNull { it.id == threadId }
      ?.messages
      .orEmpty()
      .flatMap { it.attachments }
    if (doomedAttachments.isNotEmpty()) {
      scope.launch(Dispatchers.IO) { attachmentStore.deleteAll(doomedAttachments) }
    }
    _uiState.update { state ->
      val remaining = state.threads.filterNot { it.id == threadId }
      val nextThreads = remaining.ifEmpty { listOf(createEmptyThread()) }
      val nextActive = if (state.activeThreadId == threadId) nextThreads.first().id else state.activeThreadId
      threadStore.save(nextThreads)
      state.copy(threads = nextThreads, activeThreadId = nextActive)
    }
  }

  fun setEngineMode(mode: AiEngineMode) {
    updateConfig { it.copy(engineMode = mode) }
  }

  fun selectCloudPreset(preset: AiProviderPreset) {
    updateConfig { it.copy(cloudPreset = preset) }
  }

  fun setCloudModel(preset: AiProviderPreset, model: String) {
    val cleaned = model.trim()
    updateConfig { cfg ->
      val map = cfg.cloudModelsByProvider.toMutableMap()
      if (cleaned.isEmpty()) map.remove(preset.id) else map[preset.id] = cleaned
      cfg.copy(cloudModelsByProvider = map)
    }
  }

  fun setCustomBaseUrl(url: String) {
    updateConfig { it.copy(customBaseUrl = url.trim()) }
  }

  fun saveApiKey(preset: AiProviderPreset, rawKey: String) {
    apiKeyStore.setApiKey(preset.id, rawKey)
    _uiState.update {
      it.copy(
        apiKeyConfiguredByProvider = apiKeyStore.getConfiguredMap(),
        apiKeyMaskedByProvider = apiKeyStore.getMaskedMap(),
        connectionTestResult = null,
      )
    }
  }

  fun clearApiKey(preset: AiProviderPreset) {
    saveApiKey(preset, "")
  }

  fun setLocalModelPath(path: String) {
    updateConfig { it.copy(localSelectedModelPath = path) }
  }

  fun setLocalContextSize(ctxSize: Int) {
    updateConfig { it.copy(localContextSize = ctxSize.coerceIn(1024, 16384)) }
  }

  fun setLocalThreads(threads: Int) {
    updateConfig { it.copy(localThreads = threads.coerceIn(1, 12)) }
  }

  fun setMcpToolsEnabled(enabled: Boolean) {
    updateConfig { it.copy(mcpToolsEnabled = enabled) }
  }

  fun setAutoApproveReadOnlyTools(enabled: Boolean) {
    updateConfig { it.copy(autoApproveReadOnlyTools = enabled) }
  }

  fun setCustomSystemPrompt(prompt: String) {
    updateConfig { it.copy(customSystemPrompt = prompt) }
  }

  fun dismissStatusBanner() {
    _uiState.update { it.copy(statusBanner = null) }
  }

  fun clearConnectionTestResult() {
    _uiState.update { it.copy(connectionTestResult = null) }
  }

  private fun resolveApiKey(preset: AiProviderPreset): String {
    val direct = apiKeyStore.getApiKey(preset.id)
    if (direct.isNotBlank()) return direct
    if (preset == AiProviderPreset.ANTIGRAVITY) {
      return apiKeyStore.getApiKey(AiProviderPreset.GEMINI.id)
    }
    if (preset == AiProviderPreset.GEMINI) {
      return apiKeyStore.getApiKey(AiProviderPreset.ANTIGRAVITY.id)
    }
    return ""
  }

  fun testCloudConnection() {
    val state = _uiState.value
    val cfg = state.config
    val preset = cfg.cloudPreset
    val apiKey = resolveApiKey(preset)
    if (preset != AiProviderPreset.CUSTOM && apiKey.isBlank()) {
      _uiState.update {
        it.copy(
          connectionTestResult = AiConnectionTestResult(
            false,
            "Masukkan API Key untuk ${preset.displayName} terlebih dahulu.",
          ),
        )
      }
      return
    }
    val baseUrl = if (preset == AiProviderPreset.CUSTOM) cfg.customBaseUrl else preset.defaultBaseUrl
    val model = cfg.activeCloudModel()
    scope.launch {
      _uiState.update { it.copy(isTestingConnection = true, connectionTestResult = null) }
      val res = httpClient.testConnection(
        style = preset.apiStyle,
        baseUrl = baseUrl,
        apiKey = apiKey,
        model = model,
        isLocalServer = false,
      )
      _uiState.update { it.copy(isTestingConnection = false, connectionTestResult = res) }
    }
  }

  fun installLlamaCpp() {
    val bridge = hostBridgeProvider() ?: return
    _uiState.update {
      it.copy(
        localServerStatus = it.localServerStatus.copy(
          isBusy = true,
          statusMessage = "Memasang llama.cpp. Prosesnya tampil di tab Terminal; kalau perlu compile bisa lebih dari satu jam.",
        ),
      )
    }
    bridge.installLlamaServer { ok, msg ->
      _uiState.update {
        it.copy(
          localServerStatus = it.localServerStatus.copy(
            isBusy = false,
            isLlamaInstalled = bridge.isLlamaServerInstalled(),
            statusMessage = msg,
          ),
          statusBanner = msg,
        )
      }
      refreshEnvironment()
    }
  }

  fun startLocalServer() {
    val bridge = hostBridgeProvider() ?: return
    val cfg = _uiState.value.config
    val modelPath = cfg.localSelectedModelPath
    if (modelPath.isBlank() || !File(modelPath).exists()) {
      _uiState.update {
        it.copy(statusBanner = "Pilih atau unduh file model .gguf terlebih dahulu.")
      }
      return
    }
    _uiState.update {
      it.copy(
        localServerStatus = it.localServerStatus.copy(
          isBusy = true,
          statusMessage = "Menyalakan llama-server lokal…",
        ),
      )
    }
    val pending = requestServerStart(bridge, cfg)
    scope.launch {
      val (ok, msg) = pending.await()
      _uiState.update {
        it.copy(
          localServerStatus = it.localServerStatus.copy(
            isBusy = false,
            isRunning = ok,
            activeModelPath = if (ok) modelPath else "",
            port = cfg.localServerPort,
            statusMessage = msg,
          ),
          statusBanner = msg,
        )
      }
    }
  }

  /**
   * Menyalakan server lokal saat layar AI dibuka (mesin lokal, model sudah dipilih, llama-server
   * terpasang, server belum hidup), supaya memuat model sudah berjalan sebelum pesan pertama dikirim.
   * Dicoba sekali per model selama aplikasi hidup.
   */
  fun warmUpLocalServerIfNeeded() {
    val bridge = hostBridgeProvider() ?: return
    val state = _uiState.value
    val cfg = state.config
    if (cfg.engineMode != AiEngineMode.LOCAL || state.isGenerating || state.localServerStatus.isBusy) return
    val modelPath = cfg.localSelectedModelPath
    if (modelPath.isBlank() || modelPath == warmUpAttemptedForModel) return
    scope.launch {
      val needsStart = kotlinx.coroutines.withContext(Dispatchers.IO) {
        File(modelPath).exists() &&
          bridge.isLlamaServerInstalled() &&
          !bridge.probeLocalServer(cfg.localServerPort)
      }
      val latest = _uiState.value
      if (!needsStart || latest.isGenerating || latest.localServerStatus.isBusy) return@launch
      warmUpAttemptedForModel = modelPath
      startLocalServer()
    }
  }

  /** Memulai llama-server, atau memakai proses start yang sedang berjalan untuk model yang sama. */
  private fun requestServerStart(
    bridge: AiHostBridge,
    cfg: AiConfig,
  ): CompletableDeferred<Pair<Boolean, String>> {
    serverStart?.let { running ->
      if (running.isActive && serverStartModelPath == cfg.localSelectedModelPath) return running
    }
    val deferred = CompletableDeferred<Pair<Boolean, String>>()
    serverStart = deferred
    serverStartModelPath = cfg.localSelectedModelPath
    bridge.startLlamaServer(
      modelPath = cfg.localSelectedModelPath,
      port = cfg.localServerPort,
      contextSize = cfg.localContextSize,
      threads = cfg.localThreads,
    ) { ok, msg ->
      deferred.complete(ok to msg)
    }
    return deferred
  }

  /** Memperbarui teks status tiap detik dengan lama menunggu, supaya terlihat prosesnya masih jalan. */
  private fun CoroutineScope.launchStatusTicker(render: (Long) -> String): Job = launch {
    val startedAt = System.currentTimeMillis()
    while (isActive) {
      delay(1000L)
      val seconds = (System.currentTimeMillis() - startedAt) / 1000L
      val text = render(seconds)
      _uiState.update { it.copy(generationStatusText = text) }
    }
  }

  private fun formatSpeed(tokensPerSecond: Double): String =
    String.format(Locale.forLanguageTag("id-ID"), "%.1f", tokensPerSecond)

  /**
   * Bila model lokal terukur lambat, tampilkan saran sekali per model: model katalog yang lebih
   * kecil dan jumlah thread yang cocok dengan CPU perangkat. Rekomendasi katalog hanya memakai RAM,
   * padahal kecepatan ditentukan CPU, jadi ukuran nyata dipakai untuk mengoreksinya.
   */
  private fun maybeSuggestFasterModel(tokensPerSecond: Double, tokens: Int, cfg: AiConfig) {
    if (tokens < SLOW_HINT_MIN_TOKENS || tokensPerSecond <= 0.0 || tokensPerSecond >= SLOW_TOKENS_PER_SECOND) return
    val fileName = File(cfg.localSelectedModelPath).name
    if (fileName.isEmpty() || fileName == lastSpeedHintKey) return
    lastSpeedHintKey = fileName

    val current = AiLocalModelCatalog.findByFileName(fileName)
    val suggestion = if (current != null) {
      AiLocalModelCatalog.MODELS
        .filter { it.approxSizeMb < current.approxSizeMb }
        .maxByOrNull { it.approxSizeMb }
    } else {
      AiLocalModelCatalog.MODELS.minByOrNull { it.approxSizeMb }
    }
    val recommendedThreads = AiDeviceProfile.recommendedThreads()

    val parts = mutableListOf(
      "Model lokal berjalan sekitar ${formatSpeed(tokensPerSecond)} token/detik di perangkat ini (lambat).",
    )
    if (suggestion != null) {
      parts += "Coba model lebih kecil, misalnya ${suggestion.displayName} (±${suggestion.approxSizeMb} MB), di Pengaturan AI."
    }
    if (recommendedThreads != cfg.localThreads) {
      parts += "Jumlah thread yang disarankan: $recommendedThreads (sekarang ${cfg.localThreads})."
    }
    _uiState.update { it.copy(statusBanner = parts.joinToString(" ")) }
  }

  fun stopLocalServer() {
    val bridge = hostBridgeProvider() ?: return
    _uiState.update {
      it.copy(
        localServerStatus = it.localServerStatus.copy(
          isBusy = true,
          statusMessage = "Menghentikan llama-server…",
        ),
      )
    }
    bridge.stopLlamaServer { _, msg ->
      _uiState.update {
        it.copy(
          localServerStatus = it.localServerStatus.copy(
            isBusy = false,
            isRunning = false,
            activeModelPath = "",
            statusMessage = msg,
          ),
          statusBanner = msg,
        )
      }
    }
  }

  fun downloadModel(spec: AiLocalModelSpec) {
    val bridge = hostBridgeProvider() ?: return
    val modelsDir = bridge.getModelsDirPath()
    if (modelsDir.isBlank()) return
    downloadJob?.cancel()
    downloadJob = scope.launch {
      _uiState.update {
        it.copy(
          downloadProgress = AiDownloadProgress(
            catalogId = spec.id,
            fileName = spec.fileName,
            downloadedBytes = 0L,
            totalBytes = spec.approxSizeMb.toLong() * 1024L * 1024L,
          ),
        )
      }
      val result = fileManager.downloadCatalogModel(spec, modelsDir) { downloaded, total ->
        _uiState.update { st ->
          if (st.downloadProgress?.catalogId == spec.id) {
            st.copy(
              downloadProgress = AiDownloadProgress(
                catalogId = spec.id,
                fileName = spec.fileName,
                downloadedBytes = downloaded,
                totalBytes = total,
              ),
            )
          } else {
            st
          }
        }
      }
      result.fold(
        onSuccess = { installed ->
          updateConfig { it.copy(localSelectedModelPath = installed.filePath) }
          _uiState.update {
            it.copy(
              downloadProgress = null,
              statusBanner = "Model ${installed.displayName} selesai diunduh.",
            )
          }
          refreshEnvironment()
        },
        onFailure = { err ->
          _uiState.update {
            it.copy(
              downloadProgress = null,
              statusBanner = "Gagal mengunduh ${spec.displayName}: ${err.message}",
            )
          }
        },
      )
    }
  }

  fun cancelDownload() {
    downloadJob?.cancel()
    downloadJob = null
    _uiState.update {
      it.copy(downloadProgress = null, statusBanner = "Unduhan model dibatalkan.")
    }
  }

  fun deleteInstalledModel(model: AiInstalledModel) {
    scope.launch(Dispatchers.IO) {
      val server = _uiState.value.localServerStatus
      if (server.isRunning && server.activeModelPath == model.filePath) {
        hostBridgeProvider()?.stopLlamaServer { _, _ -> }
      }
      runCatching { File(model.filePath).delete() }
      if (_uiState.value.config.localSelectedModelPath == model.filePath) {
        updateConfig { it.copy(localSelectedModelPath = "") }
      }
      refreshEnvironment()
      _uiState.update { it.copy(statusBanner = "Model ${model.displayName} dihapus.") }
    }
  }

  fun importGgufFromUri(uri: Uri) {
    val modelsDir = hostBridgeProvider()?.getModelsDirPath().orEmpty()
    if (modelsDir.isBlank()) return
    scope.launch {
      _uiState.update { it.copy(statusBanner = "Mengimpor file .gguf ke penyimpanan Cyberorg…") }
      val res = fileManager.importGgufUri(uri, modelsDir)
      res.fold(
        onSuccess = { imported ->
          updateConfig { it.copy(localSelectedModelPath = imported.filePath) }
          _uiState.update { it.copy(statusBanner = "Model ${imported.displayName} siap digunakan.") }
          refreshEnvironment()
        },
        onFailure = { err ->
          _uiState.update { it.copy(statusBanner = "Gagal impor .gguf: ${err.message}") }
        },
      )
    }
  }

  /** Gambar hanya bisa dikirim ke agen Antigravity (mesin Cloud); mesin lain menolak atau mengabaikannya. */
  private fun supportsImages(cfg: AiConfig): Boolean =
    cfg.engineMode == AiEngineMode.CLOUD && cfg.cloudPreset == AiProviderPreset.ANTIGRAVITY

  /** Menyalin berkas pilihan pengguna ke daftar lampiran yang akan dikirim bersama pesan berikutnya. */
  fun addAttachment(uri: Uri) {
    if (_uiState.value.pendingAttachments.size >= AI_MAX_ATTACHMENTS) {
      _uiState.update {
        it.copy(statusBanner = "Maksimal $AI_MAX_ATTACHMENTS lampiran per pesan.")
      }
      return
    }
    val allowImages = supportsImages(_uiState.value.config)
    scope.launch {
      val result = kotlinx.coroutines.withContext(Dispatchers.IO) {
        attachmentStore.importUri(uri, allowImages)
      }
      result.fold(
        onSuccess = { attachment ->
          _uiState.update { state ->
            if (state.pendingAttachments.size < AI_MAX_ATTACHMENTS) {
              state.copy(pendingAttachments = state.pendingAttachments + attachment)
            } else {
              state
            }
          }
          // Daftar sudah penuh (misalnya beberapa berkas dipilih hampir bersamaan): buang salinannya.
          if (_uiState.value.pendingAttachments.none { it.path == attachment.path }) {
            scope.launch(Dispatchers.IO) { attachmentStore.delete(attachment) }
            _uiState.update {
              it.copy(statusBanner = "Maksimal $AI_MAX_ATTACHMENTS lampiran per pesan.")
            }
          }
        },
        onFailure = { err ->
          _uiState.update {
            it.copy(statusBanner = err.message ?: "Gagal melampirkan berkas.")
          }
        },
      )
    }
  }

  fun removePendingAttachment(attachment: AiAttachment) {
    _uiState.update { state ->
      state.copy(pendingAttachments = state.pendingAttachments.filterNot { it.path == attachment.path })
    }
    scope.launch(Dispatchers.IO) { attachmentStore.delete(attachment) }
  }

  /** Menulis teks (misalnya isi blok kode) ke lokasi yang dipilih pengguna lewat pemilih file sistem. */
  fun saveTextToUri(uri: Uri, text: String) {
    scope.launch(Dispatchers.IO) {
      val result = runCatching {
        val out = context.contentResolver.openOutputStream(uri, "wt")
          ?: error("Tidak bisa menulis ke lokasi yang dipilih.")
        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
      }
      _uiState.update {
        it.copy(
          statusBanner = if (result.isSuccess) {
            "File tersimpan."
          } else {
            "Gagal menyimpan file: ${result.exceptionOrNull()?.message ?: "kesalahan tidak diketahui"}"
          },
        )
      }
    }
  }

  fun approveToolCall(approved: Boolean) {
    pendingApprovalDeferred?.complete(approved)
    pendingApprovalDeferred = null
    _uiState.update { it.copy(pendingToolApproval = null) }
  }

  fun stopGeneration() {
    pendingApprovalDeferred?.complete(false)
    pendingApprovalDeferred = null
    generationJob?.cancel()
    generationJob = null
    // Putuskan koneksi ke server lokal supaya llama-server berhenti menghitung. Dijalankan di thread
    // latar belakang karena menutup koneksi tidak boleh dilakukan di thread utama.
    scope.launch(Dispatchers.IO) { httpClient.cancelActiveRequest() }
    _streamingText.value = ""
    _uiState.update {
      it.copy(
        isGenerating = false,
        generationStatusText = "",
        pendingToolApproval = null,
      )
    }
  }

  fun runShellCodeInTerminal(code: String) {
    val cleaned = code.trim()
    if (cleaned.isEmpty()) return
    hostBridgeProvider()?.runCommandInTerminal(cleaned)
  }

  /**
   * Analisis error terminal satu ketuk: membaca scrollback sesi Termux yang aktif, membersihkan dan
   * menyamarkan rahasia yang jelas, lalu mengirimnya sebagai pesan biasa. Teks yang dikirim tampil
   * utuh di chat sehingga pengguna bisa melihat persis apa yang diteruskan ke mesin AI.
   */
  fun analyzeTerminalError() {
    if (_uiState.value.isGenerating) return
    val bridge = hostBridgeProvider()
    if (bridge == null) {
      _uiState.update { it.copy(statusBanner = "Terminal Termux tidak tersedia.") }
      return
    }
    scope.launch {
      val raw = kotlinx.coroutines.withContext(Dispatchers.IO) {
        runCatching { bridge.readTerminalTranscript() }.getOrNull()
      }
      val snapshot = TerminalErrorContext.prepare(raw)
      if (snapshot == null) {
        _uiState.update { it.copy(statusBanner = TerminalErrorContext.NO_TERMINAL_MESSAGE) }
        return@launch
      }
      sendMessage(TerminalErrorContext.buildPrompt(snapshot))
    }
  }

  fun openFloatingOverlay() {
    hostBridgeProvider()?.openFloatingAiOverlay()
  }

  fun openAiSettings() {
    hostBridgeProvider()?.openAiSettings()
  }

  fun sendMessage(rawPrompt: String) {
    if (_uiState.value.isGenerating) return
    val pending = _uiState.value.pendingAttachments
    // Lampiran boleh dikirim tanpa teks: pakai kalimat bawaan supaya model tahu apa yang diminta.
    val prompt = rawPrompt.trim().ifEmpty { if (pending.isNotEmpty()) DEFAULT_ATTACHMENT_PROMPT else "" }
    if (prompt.isEmpty()) return

    val currentState = _uiState.value
    val cfg = currentState.config

    if (cfg.engineMode == AiEngineMode.CLOUD &&
      cfg.cloudPreset != AiProviderPreset.CUSTOM &&
      resolveApiKey(cfg.cloudPreset).isBlank()
    ) {
      appendErrorMessage(
        "API Key ${cfg.cloudPreset.displayName} belum diisi. Buka Pengaturan → AI untuk memasukkan API Key Google AI Studio (mendukung Antigravity & rate-limit gratis).",
      )
      return
    }

    val userMsg = AiMessage(
      id = UUID.randomUUID().toString(),
      role = AiMessageRole.USER,
      text = prompt,
      timestampMs = System.currentTimeMillis(),
      attachments = pending,
    )

    val activeThread = currentState.activeThread ?: createEmptyThread()
    val nextTitle =
      if (activeThread.messages.isEmpty()) prompt.lineSequence().first().take(44) else activeThread.title
    val updatedThread = activeThread.copy(
      title = nextTitle,
      updatedAtMs = System.currentTimeMillis(),
      messages = activeThread.messages + userMsg,
    )
    replaceThread(updatedThread)
    // Lampiran sekarang milik pesan yang terkirim; daftar "menunggu" dikosongkan.
    _uiState.update { it.copy(pendingAttachments = emptyList()) }

    generationJob = scope.launch {
      try {
        _uiState.update {
          it.copy(
            isGenerating = true,
            generationStatusText = if (cfg.engineMode == AiEngineMode.LOCAL) {
              "Memproses di llama-server lokal…"
            } else {
              "Menghubungi ${cfg.cloudPreset.displayName}…"
            },
          )
        }

        val bridge = hostBridgeProvider()
        val isLocal = cfg.engineMode == AiEngineMode.LOCAL
        if (isLocal) {
          val up = kotlinx.coroutines.withContext(Dispatchers.IO) {
            bridge?.probeLocalServer(cfg.localServerPort) == true
          }
          if (!up) {
            if (cfg.localSelectedModelPath.isBlank()) {
              error("Model lokal .gguf belum dipilih. Unduh atau pilih model di Pengaturan AI.")
            }
            _uiState.update { it.copy(generationStatusText = "Menyalakan llama-server lokal…") }
            if (bridge == null) {
              error("Host bridge Termux tidak tersedia.")
            }
            val startPending = requestServerStart(bridge, cfg)
            val startTicker = launchStatusTicker { seconds ->
              "Menyalakan llama-server lokal (memuat model)… $seconds dtk"
            }
            val (ok, msg) = try {
              startPending.await()
            } finally {
              startTicker.cancel()
            }
            if (!ok) error(msg)
          }
        }

        // Mode ringan untuk model lokal: daftar alat MCP tidak dikirim. Definisi alat membuat prompt
        // jauh lebih panjang (dibaca lambat di HP), dan model kecil tidak andal memanggil alat.
        val activeTools: List<McpToolDefinition> =
          if (cfg.mcpToolsEnabled && !isLocal) appRegistry.listActiveTools() else emptyList()

        val systemPrompt = buildSystemPrompt(cfg, activeTools)
        val isAntigravity = !isLocal && cfg.cloudPreset == AiProviderPreset.ANTIGRAVITY
        // Membaca lampiran (berkas di penyimpanan aplikasi + base64 gambar) tidak boleh di thread utama.
        val turns = kotlinx.coroutines.withContext(Dispatchers.IO) {
          buildInitialTurns(
            messages = updatedThread.messages,
            maxMessages = if (isLocal) LOCAL_HISTORY_MESSAGES else CLOUD_HISTORY_MESSAGES,
            // Antigravity mengingat percakapan lewat interaction id, jadi berkas teks lama tidak
            // dikirim ulang; mesin lain tidak punya memori sisi server dan butuh isinya di tiap giliran.
            embedAllTextAttachments = !isAntigravity,
            sendImages = supportsImages(cfg),
          )
        }
        if (!supportsImages(cfg) && updatedThread.messages.lastOrNull()?.attachments?.any { it.isImage } == true) {
          _uiState.update {
            it.copy(statusBanner = "Gambar tidak dikirim: hanya mesin Cloud · Antigravity yang bisa membaca gambar.")
          }
        }
        val executedTraces = mutableListOf<AiToolExecutionTrace>()
        // Langkah agen (kode, pencarian web, dll.) dikirim ulang di setiap respons selama satu giliran;
        // kunci ini mencegah kartu yang sama tampil dua kali.
        val seenAgentStepKeys = HashSet<String>()

        val engineStyle = if (isLocal) AiApiStyle.OPENAI_COMPAT else cfg.cloudPreset.apiStyle
        val baseUrl = when {
          isLocal -> "http://127.0.0.1:${cfg.localServerPort}/v1"
          cfg.cloudPreset == AiProviderPreset.CUSTOM -> cfg.customBaseUrl
          else -> cfg.cloudPreset.defaultBaseUrl
        }
        val apiKey = if (isLocal) "" else resolveApiKey(cfg.cloudPreset)
        val modelName = if (isLocal) {
          File(cfg.localSelectedModelPath).name.ifBlank { "local-gguf" }
        } else {
          cfg.activeCloudModel()
        }
        val engineBadge = _uiState.value.activeEngineBadge()

        var prevInteractionId = if (!isLocal && cfg.cloudPreset == AiProviderPreset.ANTIGRAVITY) {
          updatedThread.lastInteractionId
        } else {
          ""
        }
        var currentEnvId = if (!isLocal && cfg.cloudPreset == AiProviderPreset.ANTIGRAVITY) {
          updatedThread.antigravityEnvId
        } else {
          ""
        }

        var finalReplyText = ""
        var hops = 0
        while (hops < 6) {
          hops++

          // Pemantauan jawaban model lokal: jumlah token, waktu token pertama/terakhir, dan kapan
          // teks terakhir dikirim ke layar. Callback streaming berjalan di thread lain, jadi atomik.
          val streamedTokens = AtomicInteger(0)
          val firstTokenAtMs = AtomicLong(0L)
          val lastTokenAtMs = AtomicLong(0L)
          val lastPushAtMs = AtomicLong(0L)
          val onStream: (AiStreamUpdate) -> Unit = { update ->
            val now = System.currentTimeMillis()
            streamedTokens.set(update.tokens)
            firstTokenAtMs.compareAndSet(0L, now)
            lastTokenAtMs.set(now)
            if (now - lastPushAtMs.get() >= STREAM_UI_INTERVAL_MS) {
              lastPushAtMs.set(now)
              _streamingText.value = update.text
            }
          }
          val generationTicker: Job? = if (isLocal) {
            launchStatusTicker { seconds ->
              val tokens = streamedTokens.get()
              if (tokens == 0) {
                "Membaca prompt… $seconds dtk"
              } else {
                val writingSeconds = (System.currentTimeMillis() - firstTokenAtMs.get()) / 1000.0
                val speed = if (tokens >= 3 && writingSeconds > 0.5) {
                  " · ${formatSpeed(tokens / writingSeconds)} token/dtk"
                } else {
                  ""
                }
                "Menulis jawaban… $tokens token$speed"
              }
            }
          } else {
            null
          }

          val response = try {
            httpClient.generateCompletion(
              style = engineStyle,
              baseUrl = baseUrl,
              apiKey = apiKey,
              model = modelName,
              systemPrompt = systemPrompt,
              turns = turns,
              tools = activeTools,
              isLocalServer = isLocal,
              previousInteractionId = prevInteractionId,
              environmentId = currentEnvId,
              onStatusUpdate = { statusMsg ->
                _uiState.update { it.copy(generationStatusText = statusMsg) }
              },
              // Streaming: model lokal dan agen Antigravity (teks muncul bertahap di layar).
              onStream = if (isLocal || cfg.cloudPreset == AiProviderPreset.ANTIGRAVITY) onStream else null,
            )
          } finally {
            generationTicker?.cancel()
          }

          if (isLocal) {
            val ownTokens = streamedTokens.get()
            val writingMs = lastTokenAtMs.get() - firstTokenAtMs.get()
            val ownSpeed = if (ownTokens >= 5 && writingMs > 500L) (ownTokens - 1) * 1000.0 / writingMs else 0.0
            maybeSuggestFasterModel(
              tokensPerSecond = if (response.tokensPerSecond > 0.0) response.tokensPerSecond else ownSpeed,
              tokens = if (response.generatedTokens > 0) response.generatedTokens else ownTokens,
              cfg = cfg,
            )
          }
          if (response.interactionId.isNotBlank()) {
            prevInteractionId = response.interactionId
          }
          if (response.environmentId.isNotBlank()) {
            currentEnvId = response.environmentId
          }
          // Langkah yang dikerjakan agen sendiri di sandbox Google (menjalankan kode, mencari di web,
          // membaca halaman) ikut dicatat supaya tampil sebagai kartu di chat.
          for (step in response.agentSteps) {
            if (seenAgentStepKeys.add(step.key)) {
              executedTraces.add(step.trace)
            }
          }

          if (response.toolCalls.isEmpty()) {
            finalReplyText = response.text
            break
          }

          // Teks yang sempat tampil bertahap adalah catatan sebelum memanggil alat, bukan jawaban akhir.
          _streamingText.value = ""
          turns.add(AiConversationTurn.Assistant(response.text, response.toolCalls))

          for (call in response.toolCalls) {
            val isReadOnly = ToolSafety.isLikelyReadOnly(call.toolName)
            val needsApproval = !(cfg.autoApproveReadOnlyTools && isReadOnly)
            val approved = if (needsApproval) {
              // Untuk penulisan berkas, tunjukkan apa yang berubah (bukan hanya JSON mentah) sebelum izin.
              val fileChange = when (call.toolName) {
                FILES_WRITE_TOOL -> previewFileWrite(call.argumentsObject)
                SAVE_SCRIPT_TOOL -> previewScriptWrite(call.argumentsObject)
                else -> null
              }
              _uiState.update {
                it.copy(
                  generationStatusText = "Menunggu izin untuk ${call.toolName}…",
                  pendingToolApproval = AiPendingToolApproval(
                    callId = call.callId,
                    toolName = call.toolName,
                    argumentsJson = call.argumentsJson,
                    isReadOnlyLikely = isReadOnly,
                    fileChange = fileChange,
                  ),
                )
              }
              val deferred = CompletableDeferred<Boolean>()
              pendingApprovalDeferred = deferred
              deferred.await()
            } else {
              true
            }

            if (!approved) {
              val deniedText = "Pengguna menolak eksekusi tool ${call.toolName}."
              turns.add(
                AiConversationTurn.ToolResult(
                  callId = call.callId,
                  toolName = call.toolName,
                  output = deniedText,
                  isError = true,
                ),
              )
              executedTraces.add(
                AiToolExecutionTrace(
                  toolName = call.toolName,
                  argumentsSummary = call.argumentsJson.take(140),
                  outputSummary = "Ditolak pengguna",
                  isError = true,
                ),
              )
              continue
            }

            _uiState.update {
              it.copy(generationStatusText = "Menjalankan tool MCP: ${call.toolName}…")
            }
            val resultText: String
            val isError: Boolean
            when (val res = appRegistry.callTool(call.toolName, call.argumentsObject)) {
              is ToolDispatchResult.Success -> {
                isError = res.result.isError
                resultText = res.result.content.joinToString("\n") { it.text }.ifBlank { "(selesai tanpa output teks)" }
              }
              is ToolDispatchResult.Error -> {
                isError = true
                resultText = "Error tool (${res.code.name}): ${res.code.userMessage}"
              }
            }
            turns.add(
              AiConversationTurn.ToolResult(
                callId = call.callId,
                toolName = call.toolName,
                output = resultText,
                isError = isError,
              ),
            )
            executedTraces.add(
              AiToolExecutionTrace(
                toolName = call.toolName,
                argumentsSummary = call.argumentsJson.take(140),
                outputSummary = resultText.take(220),
                isError = isError,
              ),
            )
          }
          _uiState.update {
            it.copy(generationStatusText = "Menyusun jawaban akhir…")
          }
        }

        if (finalReplyText.isBlank()) {
          finalReplyText = if (executedTraces.isNotEmpty()) {
            "Eksekusi tool selesai (${executedTraces.size} panggilan). Periksa ringkasan tool di atas."
          } else {
            "(Tidak ada respons teks dari model)"
          }
        }

        val assistantMsg = AiMessage(
          id = UUID.randomUUID().toString(),
          role = AiMessageRole.ASSISTANT,
          text = finalReplyText,
          timestampMs = System.currentTimeMillis(),
          engineLabel = engineBadge,
          toolTraces = executedTraces,
        )
        appendMessageToThread(
          threadId = updatedThread.id,
          message = assistantMsg,
          lastInteractionId = prevInteractionId,
          antigravityEnvId = currentEnvId,
        )
      } catch (ce: CancellationException) {
        throw ce
      } catch (t: Throwable) {
        // Setelah Hentikan, koneksi diputus dan muncul error jaringan; itu bukan kesalahan yang perlu dilaporkan.
        if (isActive) {
          appendErrorMessage(t.message ?: "Terjadi kesalahan saat memproses permintaan AI.")
        }
      } finally {
        pendingApprovalDeferred = null
        _streamingText.value = ""
        _uiState.update {
          it.copy(
            isGenerating = false,
            generationStatusText = "",
            pendingToolApproval = null,
          )
        }
      }
    }
  }

  private fun appendErrorMessage(message: String) {
    val activeThread = _uiState.value.activeThread ?: return
    val errMsg = AiMessage(
      id = UUID.randomUUID().toString(),
      role = AiMessageRole.ASSISTANT,
      text = message,
      timestampMs = System.currentTimeMillis(),
      engineLabel = _uiState.value.activeEngineBadge(),
      isError = true,
    )
    appendMessageToThread(activeThread.id, errMsg)
  }

  private fun appendMessageToThread(
    threadId: String,
    message: AiMessage,
    lastInteractionId: String = "",
    antigravityEnvId: String = "",
  ) {
    _uiState.update { state ->
      val nextThreads = state.threads.map { t ->
        if (t.id == threadId) {
          t.copy(
            updatedAtMs = System.currentTimeMillis(),
            messages = t.messages + message,
            lastInteractionId = lastInteractionId.ifBlank { t.lastInteractionId },
            antigravityEnvId = antigravityEnvId.ifBlank { t.antigravityEnvId },
          )
        } else {
          t
        }
      }.sortedByDescending { it.updatedAtMs }
      threadStore.save(nextThreads)
      state.copy(threads = nextThreads)
    }
  }

  private fun replaceThread(updated: AiChatThread) {
    _uiState.update { state ->
      val exists = state.threads.any { it.id == updated.id }
      val nextThreads = if (exists) {
        state.threads.map { if (it.id == updated.id) updated else it }
      } else {
        listOf(updated) + state.threads
      }.sortedByDescending { it.updatedAtMs }
      threadStore.save(nextThreads)
      state.copy(threads = nextThreads, activeThreadId = updated.id)
    }
  }

  private fun updateConfig(transform: (AiConfig) -> AiConfig) {
    _uiState.update { state ->
      val next = transform(state.config)
      configStore.save(next)
      state.copy(config = next)
    }
  }

  private fun createEmptyThread(): AiChatThread = AiChatThread(
    id = UUID.randomUUID().toString(),
    title = "Sesi AI Baru",
    updatedAtMs = System.currentTimeMillis(),
    messages = emptyList(),
  )

  /**
   * Menyusun riwayat percakapan untuk dikirim ke model. Berjalan di thread IO karena membaca berkas
   * lampiran.
   *
   * - Berkas teks/kode disisipkan ke dalam teks pesan penggunanya. Untuk pesan terbaru selalu
   *   disisipkan; untuk pesan lama hanya bila [embedAllTextAttachments] (mesin tanpa memori sisi server).
   * - Gambar hanya dikirim untuk pesan pengguna terbaru, dan hanya bila [sendImages].
   */
  private fun buildInitialTurns(
    messages: List<AiMessage>,
    maxMessages: Int,
    embedAllTextAttachments: Boolean,
    sendImages: Boolean,
  ): MutableList<AiConversationTurn> {
    // Riwayat dipotong dari belakang; pesan asisten di awal dibuang karena beberapa template chat
    // (misalnya Gemma) mewajibkan percakapan dimulai dari pengguna.
    val recent = messages
      .filter { !it.isError }
      .takeLast(maxMessages)
      .dropWhile { it.role != AiMessageRole.USER }
    val lastIndex = recent.lastIndex
    return recent.mapIndexedNotNull { index, msg ->
      when (msg.role) {
        AiMessageRole.USER -> {
          val isLatest = index == lastIndex
          val text = StringBuilder(msg.text)
          val images = mutableListOf<AiImagePart>()
          for (att in msg.attachments) {
            if (att.isImage) {
              if (isLatest && sendImages) {
                attachmentStore.readImagePart(att)?.let { images.add(it) }
                  ?: text.append("\n\n[Lampiran gambar tidak bisa dibaca: ${att.name}]")
              } else {
                text.append("\n\n[Lampiran gambar: ${att.name}]")
              }
            } else if (isLatest || embedAllTextAttachments) {
              val content = attachmentStore.readText(att)
              if (content != null) {
                text.append("\n\n----- Awal lampiran: ${att.name} -----\n")
                text.append(content)
                text.append("\n----- Akhir lampiran: ${att.name} -----")
              } else {
                text.append("\n\n[Lampiran tidak bisa dibaca: ${att.name}]")
              }
            } else {
              text.append("\n\n[Lampiran: ${att.name}]")
            }
          }
          AiConversationTurn.User(text.toString(), images)
        }
        AiMessageRole.ASSISTANT -> AiConversationTurn.Assistant(msg.text)
        AiMessageRole.TOOL -> null
      }
    }.toMutableList()
  }

  private fun buildSystemPrompt(cfg: AiConfig, tools: List<McpToolDefinition>): String {
    val base = StringBuilder()
    base.append(
      "Anda adalah Cyberorg AI, asisten coding, Linux/Termux, dan agen otomasi perangkat Android di dalam aplikasi Cyberorg. " +
        "Jawab dalam Bahasa Indonesia kecuali pengguna meminta bahasa lain. " +
        "Untuk perintah shell atau skrip, gunakan blok kode markdown ```bash ... ``` atau bahasa pemrograman yang tepat agar mudah disalin dan dijalankan di Terminal.",
    )
    if (tools.isNotEmpty()) {
      base.append(
        "\nAnda memiliki akses ke MCP tools nyata (${tools.size} tools aktif). " +
          "Gunakan tool secara akurat hanya bila diperlukan untuk memeriksa file, catatan, info perangkat, atau menjalankan perintah Termux.",
      )
    }
    if (tools.any { it.name == SAVE_SCRIPT_TOOL }) {
      base.append(
        "\nBila pengguna minta tombol, widget, pintasan, atau jadwal otomatis: buat skripnya dengan " +
          "automation_save_script (background=true bila tidak perlu terlihat), lalu bila perlu dijadwalkan " +
          "pakai automation_save_rule dengan perintah yang menunjuk ke skrip itu. Cek automation_list " +
          "lebih dulu agar tidak menimpa atau menggandakan yang sudah ada.",
      )
    }
    if (cfg.customSystemPrompt.isNotBlank()) {
      base.append("\n\nInstruksi tambahan pengguna:\n").append(cfg.customSystemPrompt.trim())
    }
    return base.toString()
  }

  /** Seperti [previewFileWrite], untuk skrip widget yang akan disimpan AI. */
  private suspend fun previewScriptWrite(arguments: JsonObject): FileChangePreview? {
    val name = (arguments["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
      ?: return null
    val content = (arguments["content"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
    val background = (arguments["background"] as? JsonPrimitive)?.content == "true"
    return try {
      val readArgs = buildJsonObject {
        put("name", name)
        put("background", background)
      }
      val read = (appRegistry.callTool(READ_SCRIPT_TOOL, readArgs) as? ToolDispatchResult.Success)?.result
      val readText = read?.content?.joinToString("\n") { it.text }
      val folder = if (background) "~/.shortcuts/tasks/" else "~/.shortcuts/"
      kotlinx.coroutines.withContext(Dispatchers.Default) {
        FileChangeDiff.build(
          folder + name,
          if (read?.isError == false) readText else null,
          AutomationSpec.normalizeScript(content),
          if (read?.isError == true) readText else null,
        )
      }
    } catch (ce: CancellationException) {
      throw ce
    } catch (_: Exception) {
      null
    }
  }

  /**
   * Membaca isi berkas yang sekarang lewat tool baca (hanya-baca) lalu membandingkannya dengan isi
   * yang akan ditulis AI. Null bila argumen tidak lengkap atau pratinjau gagal; kartu izin lalu
   * menampilkan argumen mentah seperti biasa.
   */
  private suspend fun previewFileWrite(arguments: JsonObject): FileChangePreview? {
    val path = (arguments["path"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
      ?: return null
    val content = (arguments["content"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
    return try {
      val readArgs = buildJsonObject {
        put("path", path)
        (arguments["scope"] as? JsonPrimitive)?.takeIf { it.isString }?.let { put("scope", it.content) }
      }
      val read = (appRegistry.callTool(FILES_READ_TOOL, readArgs) as? ToolDispatchResult.Success)?.result
      val readText = read?.content?.joinToString("\n") { it.text }
      val existing = if (read?.isError == false) readText else null
      val readError = if (read?.isError == true) readText else null
      kotlinx.coroutines.withContext(Dispatchers.Default) {
        FileChangeDiff.build(path, existing, content, readError)
      }
    } catch (ce: CancellationException) {
      throw ce
    } catch (_: Exception) {
      null
    }
  }

}
