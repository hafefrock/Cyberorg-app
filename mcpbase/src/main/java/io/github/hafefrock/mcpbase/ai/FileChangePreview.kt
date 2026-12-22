package io.github.hafefrock.mcpbase.ai

enum class DiffLineType { CONTEXT, ADDED, REMOVED, GAP }

data class DiffLine(val type: DiffLineType, val text: String)

/**
 * Pratinjau perubahan satu berkas yang akan ditulis AI, untuk ditampilkan di kartu izin sebelum
 * pengguna menekan Izinkan.
 */
data class FileChangePreview(
  val path: String,
  val isNewFile: Boolean,
  val added: Int,
  val removed: Int,
  val lines: List<DiffLine>,
  val note: String = "",
  /** Benar bila isi lama ada kemungkinan tertimpa tetapi tidak bisa dibandingkan. */
  val unreadable: Boolean = false,
)

/**
 * Pembanding baris murni Kotlin (tanpa Android) untuk pratinjau penulisan berkas. Bagian awal dan
 * akhir yang sama dilewati lebih dulu, sisanya dibandingkan dengan LCS; hanya baris yang berubah dan
 * sedikit baris di sekitarnya yang ditampilkan.
 */
object FileChangeDiff {
  const val MAX_CHARS = 400_000
  const val MAX_DP_CELLS = 1_000_000L
  const val CONTEXT_LINES = 2
  const val MAX_SHOWN_LINES = 300
  const val MAX_LINE_CHARS = 200

  const val NOTE_NEW_FILE = "File baru."
  const val NOTE_UNREADABLE = "Isi lama tidak bisa dibaca, jadi tidak bisa dibandingkan. Kalau file sudah ada, isinya akan diganti seluruhnya."
  private val NOT_FOUND_PREFIXES = listOf("File tidak ditemukan", "Folder induk tidak ditemukan")
  const val NOTE_SAME = "Isi sama persis dengan file sekarang; tidak ada perubahan."
  const val NOTE_ONLY_LINE_ENDINGS = "Hanya beda penutup baris (baris baru di akhir atau CRLF)."
  const val NOTE_TOO_BIG = "Perubahan terlalu besar untuk pratinjau baris per baris."

  /**
   * [existing] bernilai null bila berkas belum ada atau isinya tidak bisa dibaca; [readError] adalah
   * pesan dari tool baca untuk membedakan keduanya.
   */
  fun build(path: String, existing: String?, updated: String, readError: String? = null): FileChangePreview {
    val newLines = splitLines(updated)
    if (existing == null) {
      val ops = newLines.map { DiffLine(DiffLineType.ADDED, it) }
      val missing = readError != null && NOT_FOUND_PREFIXES.any { readError.startsWith(it) }
      if (missing) return finish(path, isNewFile = true, ops = ops, note = NOTE_NEW_FILE)
      val reason = readError?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
      return finish(path, isNewFile = false, ops = ops, note = NOTE_UNREADABLE + reason).copy(unreadable = true)
    }

    val oldLines = splitLines(existing)
    if (existing.length > MAX_CHARS || updated.length > MAX_CHARS) {
      return tooBig(path, oldLines.size, newLines.size)
    }
    val ops = diffOps(oldLines, newLines) ?: return tooBig(path, oldLines.size, newLines.size)

    val note = when {
      ops.any { it.type != DiffLineType.CONTEXT } -> ""
      existing == updated -> NOTE_SAME
      else -> NOTE_ONLY_LINE_ENDINGS
    }
    return finish(path, isNewFile = false, ops = ops, note = note)
  }

  private fun tooBig(path: String, oldCount: Int, newCount: Int): FileChangePreview =
    FileChangePreview(
      path = path,
      isNewFile = false,
      added = newCount,
      removed = oldCount,
      lines = listOf(DiffLine(DiffLineType.GAP, "Lama: $oldCount baris, baru: $newCount baris")),
      note = NOTE_TOO_BIG,
    )

  private fun finish(
    path: String,
    isNewFile: Boolean,
    ops: List<DiffLine>,
    note: String,
  ): FileChangePreview {
    val added = ops.count { it.type == DiffLineType.ADDED }
    val removed = ops.count { it.type == DiffLineType.REMOVED }
    val shown = if (added == 0 && removed == 0) emptyList() else limit(collapse(ops))
    return FileChangePreview(
      path = path,
      isNewFile = isNewFile,
      added = added,
      removed = removed,
      lines = shown,
      note = note,
    )
  }

  fun splitLines(text: String): List<String> {
    val t = text.replace("\r\n", "\n")
    if (t.isEmpty()) return emptyList()
    val parts = t.split('\n')
    return if (t.endsWith('\n')) parts.dropLast(1) else parts
  }

  /** Urutan lengkap baris (konteks, dihapus, ditambah); null bila terlalu besar untuk LCS. */
  private fun diffOps(a: List<String>, b: List<String>): List<DiffLine>? {
    var start = 0
    while (start < a.size && start < b.size && a[start] == b[start]) start++
    var endA = a.size
    var endB = b.size
    while (endA > start && endB > start && a[endA - 1] == b[endB - 1]) {
      endA--
      endB--
    }
    val n = endA - start
    val m = endB - start
    if (n > 0 && m > 0 && n.toLong() * m > MAX_DP_CELLS) return null

    val out = ArrayList<DiffLine>(a.size + b.size)
    for (i in 0 until start) out.add(DiffLine(DiffLineType.CONTEXT, a[i]))

    if (n == 0 || m == 0) {
      for (i in start until endA) out.add(DiffLine(DiffLineType.REMOVED, a[i]))
      for (j in start until endB) out.add(DiffLine(DiffLineType.ADDED, b[j]))
    } else {
      val w = m + 1
      val t = IntArray((n + 1) * w)
      for (i in n - 1 downTo 0) {
        for (j in m - 1 downTo 0) {
          t[i * w + j] =
            if (a[start + i] == b[start + j]) {
              t[(i + 1) * w + j + 1] + 1
            } else {
              maxOf(t[(i + 1) * w + j], t[i * w + j + 1])
            }
        }
      }
      var i = 0
      var j = 0
      while (i < n && j < m) {
        when {
          a[start + i] == b[start + j] -> {
            out.add(DiffLine(DiffLineType.CONTEXT, a[start + i]))
            i++
            j++
          }
          t[(i + 1) * w + j] >= t[i * w + j + 1] -> {
            out.add(DiffLine(DiffLineType.REMOVED, a[start + i]))
            i++
          }
          else -> {
            out.add(DiffLine(DiffLineType.ADDED, b[start + j]))
            j++
          }
        }
      }
      while (i < n) out.add(DiffLine(DiffLineType.REMOVED, a[start + i++]))
      while (j < m) out.add(DiffLine(DiffLineType.ADDED, b[start + j++]))
    }

    for (i in endA until a.size) out.add(DiffLine(DiffLineType.CONTEXT, a[i]))
    return out
  }

  /** Menyisakan baris yang berubah plus [CONTEXT_LINES] baris di sekitarnya; sisanya jadi satu baris GAP. */
  private fun collapse(ops: List<DiffLine>): List<DiffLine> {
    val keep = BooleanArray(ops.size)
    for (idx in ops.indices) {
      if (ops[idx].type == DiffLineType.CONTEXT) continue
      val from = maxOf(0, idx - CONTEXT_LINES)
      val to = minOf(ops.lastIndex, idx + CONTEXT_LINES)
      for (k in from..to) keep[k] = true
    }
    val out = ArrayList<DiffLine>()
    var idx = 0
    while (idx < ops.size) {
      if (keep[idx]) {
        out.add(ops[idx])
        idx++
        continue
      }
      var end = idx
      while (end < ops.size && !keep[end]) end++
      val run = end - idx
      if (run == 1) {
        out.add(ops[idx])
      } else {
        out.add(DiffLine(DiffLineType.GAP, "… $run baris tidak berubah"))
      }
      idx = end
    }
    return out
  }

  /** Membatasi jumlah baris yang ditampilkan dan panjang tiap baris agar kartu tetap ringan. */
  private fun limit(lines: List<DiffLine>): List<DiffLine> {
    val clipped = lines.map { line ->
      val text = line.text.replace("\t", "  ")
      if (text.length > MAX_LINE_CHARS) line.copy(text = text.take(MAX_LINE_CHARS) + "…") else line.copy(text = text)
    }
    if (clipped.size <= MAX_SHOWN_LINES) return clipped
    val hidden = clipped.drop(MAX_SHOWN_LINES).count {
      it.type == DiffLineType.ADDED || it.type == DiffLineType.REMOVED
    }
    return clipped.take(MAX_SHOWN_LINES) + DiffLine(DiffLineType.GAP, "… $hidden baris perubahan lain disembunyikan")
  }
}
