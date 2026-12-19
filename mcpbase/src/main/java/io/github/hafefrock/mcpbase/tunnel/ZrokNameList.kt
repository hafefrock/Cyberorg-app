package io.github.hafefrock.mcpbase.tunnel

/**
 * Membaca keluaran `zrok2 list names` (tabel: URL, nama, namespace, share, reserved, waktu dibuat)
 * untuk mengetahui apakah sebuah nama reserved terdaftar di akun ini. Format tabelnya tidak
 * didokumentasikan rinci, jadi pembacaannya longgar: keluaran dipecah menjadi potongan teks per
 * spasi atau garis tabel, lalu dicari potongan yang sama persis dengan nama, atau URL yang label
 * pertama host-nya adalah nama itu.
 */
object ZrokNameList {
  private val CELL_SEPARATORS = Regex("[│┃┆|]|\\s+")

  /** Kata yang juga muncul sebagai nama namespace, jadi kecocokan persis tidak boleh dipakai. */
  private val NAMESPACE_WORDS = setOf("public")

  fun contains(output: String, name: String): Boolean {
    val wanted = name.trim().lowercase()
    if (wanted.isEmpty()) return false
    for (line in ZrokUrlParser.stripAnsi(output).lineSequence()) {
      for (raw in line.split(CELL_SEPARATORS)) {
        val cell = raw.trim().trim('"', '\'', ',', ';').lowercase()
        if (cell.isEmpty()) continue
        if (cell.contains("://")) {
          val host = cell.substringAfter("://").substringBefore('/').substringBefore(':')
          if (host.contains('.') && host.substringBefore('.') == wanted) return true
          continue
        }
        // Bentuk "namespace:nama" juga dikenali.
        val bare = if (cell.contains(':')) cell.substringAfterLast(':') else cell
        if (bare == wanted && wanted !in NAMESPACE_WORDS) return true
        if (bare.contains('.') && bare.substringBefore('.') == wanted && bare.substringAfter('.').contains('.')) {
          return true
        }
      }
    }
    return false
  }
}
