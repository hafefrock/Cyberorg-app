package io.github.hafefrock.mcpbase.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Teks yang dibagikan dari aplikasi lain (menu "Bagikan" Android), menunggu dimasukkan ke kolom chat.
 * Sengaja tidak pernah dikirim otomatis: pengguna memeriksanya dulu lalu menekan kirim sendiri.
 */
object AiSharedDraft {
  const val MAX_CHARS = 20_000

  private val _pending = MutableStateFlow<String?>(null)
  val pending: StateFlow<String?> = _pending.asStateFlow()

  /** Menyimpan teks bagikan. Mengembalikan false bila teksnya kosong. */
  @JvmStatic
  fun offer(text: CharSequence?): Boolean {
    val cleaned = clean(text?.toString()) ?: return false
    _pending.value = merge(_pending.value.orEmpty(), cleaned)
    return true
  }

  /** Mengambil teks yang menunggu; setiap teks hanya bisa diambil sekali. */
  fun take(): String? {
    while (true) {
      val current = _pending.value ?: return null
      if (_pending.compareAndSet(current, null)) return current
    }
  }

  fun clean(text: String?): String? {
    val trimmed = text?.replace("\r\n", "\n")?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    if (trimmed.length <= MAX_CHARS) return trimmed
    var end = MAX_CHARS
    // Jangan memotong di tengah pasangan surrogate (emoji).
    if (Character.isHighSurrogate(trimmed[end - 1])) end--
    return trimmed.substring(0, end)
  }

  /** Menambahkan teks bagikan di bawah teks yang sudah diketik, tanpa menghapusnya. */
  fun merge(current: String, shared: String): String =
    if (current.isBlank()) shared else current.trimEnd() + "\n\n" + shared
}
