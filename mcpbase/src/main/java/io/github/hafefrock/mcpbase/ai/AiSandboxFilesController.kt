package io.github.hafefrock.mcpbase.ai

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Mengelola dialog "Berkas sandbox": daftar berkas hasil kerja agen Antigravity di sandbox cloud-nya dan
 * pengunduhan satu berkas ke lokasi pilihan pengguna. Dipakai oleh layar chat AI; [scope] adalah scope
 * layar itu (thread utama), jadi unduhan yang belum selesai berhenti bila layar ditinggalkan.
 */
class AiSandboxFilesController(
  context: Context,
  private val scope: CoroutineScope,
  private val httpClient: AiHttpClient = AiHttpClient(),
) {
  private val appContext = context.applicationContext
  private val keyStore = AiApiKeyStore(appContext)
  private val serviceUrl = AiProviderPreset.ANTIGRAVITY.defaultBaseUrl

  private val _state = MutableStateFlow<AiSandboxFilesState?>(null)

  /** Keadaan dialog; null bila dialog tertutup. */
  val state: StateFlow<AiSandboxFilesState?> = _state.asStateFlow()

  private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

  /** Pesan singkat untuk pengguna (hasil simpan, kesalahan) yang ditampilkan sebagai snackbar. */
  val messages: SharedFlow<String> = _messages.asSharedFlow()

  private var listJob: Job? = null

  /** Membuka dialog untuk sandbox [environmentId] dan memuat daftar berkasnya. */
  fun open(environmentId: String) {
    if (environmentId.isBlank()) {
      _messages.tryEmit("Percakapan ini belum punya sandbox. Minta agen mengerjakan sesuatu dulu.")
      return
    }
    _state.value = AiSandboxFilesState(environmentId = environmentId, isLoading = true)
    load(environmentId)
  }

  /** Memuat ulang daftar berkas, misalnya setelah agen membuat berkas baru. */
  fun refresh() {
    val current = _state.value ?: return
    if (current.isLoading) return
    _state.update { it?.copy(isLoading = true, error = null) }
    load(current.environmentId)
  }

  fun close() {
    listJob?.cancel()
    listJob = null
    _state.value = null
  }

  private fun load(environmentId: String) {
    listJob?.cancel()
    listJob = scope.launch {
      var listing: AiSandboxListing? = null
      var failure: String? = null
      try {
        listing = httpClient.listSandboxFiles(serviceUrl, antigravityCredential(), environmentId)
      } catch (ce: CancellationException) {
        throw ce
      } catch (ex: Exception) {
        failure = ex.message ?: "Gagal memuat daftar berkas."
      }
      _state.update { dialog ->
        if (dialog == null || dialog.environmentId != environmentId) {
          dialog
        } else {
          dialog.copy(
            isLoading = false,
            files = listing?.files ?: emptyList(),
            omitted = listing?.omitted ?: 0,
            error = failure,
          )
        }
      }
    }
  }

  /** Mengunduh [file] langsung ke lokasi [uri] yang dipilih pengguna lewat pemilih berkas sistem. */
  fun save(file: AiSandboxFile, uri: Uri) {
    val dialog = _state.value ?: return
    if (dialog.savingPath != null) return
    _state.update { it?.copy(savingPath = file.path) }
    val environmentId = dialog.environmentId
    scope.launch {
      val credential = antigravityCredential()
      val message: String = try {
        val written = withContext(Dispatchers.IO) {
          val out = appContext.contentResolver.openOutputStream(uri, "wt")
            ?: error("Tidak bisa menulis ke lokasi yang dipilih.")
          try {
            out.use { stream ->
              httpClient.downloadSandboxFile(serviceUrl, credential, environmentId, file.path, stream)
            }
          } catch (t: Throwable) {
            // Berkas kosong atau separuh yang sudah dibuat pemilih berkas dibuang supaya tidak menyesatkan.
            runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, uri) }
            throw t
          }
        }
        "Tersimpan: ${file.name} (${formatSandboxFileSize(written)})."
      } catch (ce: CancellationException) {
        throw ce
      } catch (ex: Exception) {
        "Gagal menyimpan ${file.name}: ${ex.message ?: "kesalahan tidak diketahui"}"
      }
      _state.update { it?.copy(savingPath = null) }
      _messages.tryEmit(message)
    }
  }

  /** Kunci milik Antigravity; bila kosong dipakai kunci Gemini (keduanya kunci Google AI Studio yang sama). */
  private fun antigravityCredential(): String {
    val own = keyStore.getApiKey(AiProviderPreset.ANTIGRAVITY.id)
    return own.ifBlank { keyStore.getApiKey(AiProviderPreset.GEMINI.id) }
  }
}
