package io.github.hafefrock.mcpbase.ai

/** Menebak apakah sebuah tool hanya membaca, untuk opsi "izinkan otomatis tool baca". */
object ToolSafety {
  private val MUTATING_FRAGMENTS = listOf(
    "write", "edit", "delete", "remove", "create", "mkdir", "move", "rename",
    "run", "exec", "install", "upgrade", "tap", "click", "swipe", "input", "type", "open", "launch",
  )

  /** Dicocokkan per kata (dipisah "_"), supaya "settings_get" tidak dianggap "set". */
  private val MUTATING_WORDS = setOf(
    "save", "set", "share", "global", "scroll", "send", "update", "put", "post", "add", "schedule", "kill", "stop",
  )

  fun isLikelyReadOnly(toolName: String): Boolean {
    val lower = toolName.lowercase()
    if (MUTATING_FRAGMENTS.any { lower.contains(it) }) return false
    return lower.split('_', '-', '.').none { it in MUTATING_WORDS }
  }
}
