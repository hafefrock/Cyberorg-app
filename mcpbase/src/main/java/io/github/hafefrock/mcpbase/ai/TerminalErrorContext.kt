package io.github.hafefrock.mcpbase.ai

/**
 * Menyiapkan isi terminal (scrollback sesi Termux aktif) supaya ringkas dan aman dikirim ke AI untuk
 * dianalisis: kode warna ANSI dibuang, rahasia yang jelas (API key, token, kata sandi) disamarkan,
 * dan hanya bagian akhir yang diambil. Murni Kotlin tanpa Android agar mudah diuji.
 *
 * Penyamaran bersifat upaya terbaik, bukan jaminan. Karena itu teks yang dikirim selalu tampil utuh
 * sebagai pesan di chat, sehingga pengguna bisa melihat persis apa yang dikirim.
 */
object TerminalErrorContext {
  const val MAX_LINES = 120
  const val MAX_CHARS = 6000

  const val NO_TERMINAL_MESSAGE =
    "Belum ada isi terminal yang bisa dianalisis. Buka tab Terminal, jalankan perintah sampai muncul error, lalu coba lagi."

  private const val REDACTED = "***"
  private const val PRIVATE_KEY_REDACTED = "[kunci privat disamarkan]"

  /** Hasil persiapan: [text] sudah bersih dan disamarkan, siap dimasukkan ke prompt. */
  data class Snapshot(
    val text: String,
    val lineCount: Int,
    val looksLikeError: Boolean,
    val truncated: Boolean,
  )

  private val ansiOsc = Regex("\u001B\\][^\u0007\u001B]*(?:\u0007|\u001B\\\\)")
  private val ansiCsi = Regex("\u001B\\[[0-9;?<=>]*[ -/]*[@-~]")
  private val ansiOther = Regex("\u001B[@-Z\\\\-_]")
  private val controlChars = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]")

  private val privateKeyBlock =
    Regex("-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?(?:-----END [A-Z ]*PRIVATE KEY-----|\$)")
  private val urlCredentials = Regex("(?<=://)[^/\\s:@]+:[^/\\s@]+@")
  private val bearerToken = Regex("(?i)\\bBearer\\s+[A-Za-z0-9._~+/\\-]{8,}=*")
  private val knownTokenPrefixes = listOf(
    Regex("\\bsk-[A-Za-z0-9_\\-]{16,}"),
    Regex("\\bAIza[0-9A-Za-z_\\-]{30,}"),
    Regex("\\bgh[pousr]_[A-Za-z0-9]{20,}"),
    Regex("\\bgithub_pat_[A-Za-z0-9_]{20,}"),
    Regex("\\bAKIA[0-9A-Z]{16}\\b"),
    Regex("\\bxox[baprs]-[A-Za-z0-9\\-]{10,}"),
  )
  private val keyedSecret = Regex(
    "(?i)([A-Za-z0-9_.\\-]*(?:password|passwd|passphrase|secret|token|api[_-]?key|apikey|access[_-]?key|authorization)" +
      "[A-Za-z0-9_.\\-]*)([\"']?\\s*[=:]\\s*)((?:Bearer|Basic)\\s+\\S+|\"[^\"]*\"|'[^']*'|[^\\s\"']{4,})",
  )
  private val longOpaqueString = Regex(
    "(?<![A-Za-z0-9_])(?=[A-Za-z0-9_]*\\d)(?=[A-Za-z0-9_]*[A-Za-z])[A-Za-z0-9_]{32,}(?![A-Za-z0-9_])",
  )

  private val errorHints = Regex(
    "(?i)\\b(error|err|fatal|failed|failure|exception|traceback|panic|segmentation fault|permission denied|" +
      "no such file|command not found|cannot|can't|could not|unable to|not found|denied|killed|aborted|" +
      "enoent|eacces|enospc|eaddrinuse|econnrefused)\\b" +
      "|\\bE: |\\bexit(?:ed with)? (?:code |status )?[1-9]",
  )

  /** Membuang kode warna/kontrol terminal; baris progres yang ditimpa `\r` hanya disimpan versi akhirnya. */
  fun stripAnsi(raw: String): String {
    var s = raw.replace("\r\n", "\n")
    s = ansiOsc.replace(s, "")
    s = ansiCsi.replace(s, "")
    s = ansiOther.replace(s, "")
    s = s.split('\n').joinToString("\n") { line ->
      if ('\r' in line) line.split('\r').lastOrNull { it.isNotBlank() } ?: "" else line
    }
    return controlChars.replace(s, "")
  }

  /** Menyamarkan rahasia yang jelas terlihat. Upaya terbaik; lihat catatan di kepala berkas. */
  fun redactSecrets(text: String): String {
    var s = privateKeyBlock.replace(text, PRIVATE_KEY_REDACTED)
    s = urlCredentials.replace(s, "$REDACTED@")
    s = bearerToken.replace(s, "Bearer $REDACTED")
    for (re in knownTokenPrefixes) s = re.replace(s, REDACTED)
    s = keyedSecret.replace(s) { m ->
      val value = m.groupValues[3]
      if (value == REDACTED) m.value else m.groupValues[1] + m.groupValues[2] + REDACTED
    }
    s = longOpaqueString.replace(s, REDACTED)
    return s
  }

  /** Mengembalikan null bila terminal kosong. */
  fun prepare(raw: String?): Snapshot? {
    if (raw.isNullOrBlank()) return null
    val cleaned = privateKeyBlock.replace(stripAnsi(raw), PRIVATE_KEY_REDACTED)

    val lines = collapseBlankRuns(cleaned.split('\n').map { it.trimEnd() })
    var truncated = lines.size > MAX_LINES
    var body = redactSecrets(lines.takeLast(MAX_LINES).joinToString("\n")).trim()

    if (body.length > MAX_CHARS) {
      val tail = body.takeLast(MAX_CHARS)
      val firstBreak = tail.indexOf('\n')
      body = if (firstBreak in 0 until tail.length - 1) tail.substring(firstBreak + 1) else tail
      truncated = true
    }
    if (body.isBlank()) return null

    body = body.replace("```", "` ` `")
    return Snapshot(
      text = body,
      lineCount = body.count { it == '\n' } + 1,
      looksLikeError = errorHints.containsMatchIn(body),
      truncated = truncated,
    )
  }

  /** Prompt berbahasa Indonesia yang meminta penyebab singkat dan perintah perbaikan siap jalan. */
  fun buildPrompt(snapshot: Snapshot): String = buildString {
    append("Analisis error terminal Termux\n\n")
    append("Tolong analisis keluaran terminal saya di bawah ini.\n")
    append("1. Jelaskan penyebab masalahnya dengan singkat (1–3 kalimat). Kalau ada beberapa kemungkinan, sebut yang paling mungkin dulu.\n")
    append("2. Beri perintah perbaikan berurutan dalam satu blok kode bash. Jangan sertakan perintah yang menghapus data tanpa peringatan.\n")
    append("3. Kalau tidak ada error di keluaran ini, katakan saja dan jelaskan apa yang terjadi.\n")
    if (!snapshot.looksLikeError) {
      append("\nCatatan: tidak ada kata kunci error yang jelas di keluaran ini, jadi periksa dulu apakah memang ada masalah.\n")
    }
    append("\nKeluaran terminal (")
    append(if (snapshot.truncated) "bagian akhir, " else "")
    append("${snapshot.lineCount} baris; kode rahasia yang terdeteksi sudah disamarkan):\n")
    append("```\n")
    append(snapshot.text)
    append("\n```")
  }

  private fun collapseBlankRuns(lines: List<String>): List<String> {
    val out = ArrayList<String>(lines.size)
    var blankRun = 0
    for (line in lines) {
      if (line.isBlank()) {
        blankRun++
        if (blankRun > 1) continue
        out.add("")
      } else {
        blankRun = 0
        out.add(line)
      }
    }
    while (out.isNotEmpty() && out.first().isEmpty()) out.removeAt(0)
    while (out.isNotEmpty() && out.last().isEmpty()) out.removeAt(out.size - 1)
    return out
  }
}
