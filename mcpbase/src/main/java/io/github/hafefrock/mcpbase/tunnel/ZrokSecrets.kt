package io.github.hafefrock.mcpbase.tunnel

private val SECRET_LABEL = Regex("(?i)\\b(secret|account)\\s*token\\b")

/**
 * Menyamarkan rahasia pada keluaran zrok2 sebelum ditampilkan di pesan galat: token akun yang
 * tersimpan, dan nilai di belakang label "Account Token" / "Secret Token" (nilai kosong atau
 * `<unset>` dibiarkan supaya kelihatan bahwa belum terisi).
 */
fun redactZrokSecrets(text: String, token: String?): String {
  val masked = if (token.isNullOrBlank()) text else text.replace(token, "***")
  return masked.lines().joinToString("\n") { line ->
    val label = SECRET_LABEL.find(line) ?: return@joinToString line
    val rest = line.substring(label.range.last + 1)
    val value = rest.trim().trimStart(':', '=', '│', '|').trim()
    if (value.isEmpty() || value.equals("<unset>", ignoreCase = true) || value == "***") {
      line
    } else {
      line.substring(0, label.range.last + 1) + " ***"
    }
  }
}
