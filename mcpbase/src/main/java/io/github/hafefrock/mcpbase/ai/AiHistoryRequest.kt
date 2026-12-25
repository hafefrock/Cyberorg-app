package io.github.hafefrock.mcpbase.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Permintaan dari sidebar aplikasi agar layar AI membuka daftar riwayat obrolan. */
object AiHistoryRequest {
  private val _pending = MutableStateFlow(false)
  val pending: StateFlow<Boolean> = _pending.asStateFlow()

  fun request() {
    _pending.value = true
  }

  fun consume() {
    _pending.value = false
  }
}
