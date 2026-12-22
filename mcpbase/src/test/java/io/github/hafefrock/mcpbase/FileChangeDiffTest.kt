package io.github.hafefrock.mcpbase

import io.github.hafefrock.mcpbase.ai.DiffLineType
import io.github.hafefrock.mcpbase.ai.FileChangeDiff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pratinjau diff di kartu izin harus akurat: salah hitung/tampil berarti pengguna menyetujui yang tidak dilihatnya. */
class FileChangeDiffTest {

  private fun lines(n: Int, prefix: String = "baris") = (1..n).joinToString("\n") { "$prefix $it" }

  private fun types(p: io.github.hafefrock.mcpbase.ai.FileChangePreview) =
    p.lines.joinToString("") {
      when (it.type) {
        DiffLineType.CONTEXT -> "="
        DiffLineType.ADDED -> "+"
        DiffLineType.REMOVED -> "-"
        DiffLineType.GAP -> "~"
      }
    }

  @Test
  fun `missing existing file is shown as all added`() {
    val p = FileChangeDiff.build("a.sh", null, "satu\ndua\ntiga\n", "File tidak ditemukan: a.sh")
    assertTrue(p.isNewFile)
    assertEquals(3, p.added)
    assertEquals(0, p.removed)
    assertEquals("+++", types(p))
    assertEquals(FileChangeDiff.NOTE_NEW_FILE, p.note)
  }

  @Test
  fun `unreadable existing file is never presented as new`() {
    for (error in listOf("Ukuran file melebihi batas baca (262144 byte).", null)) {
      val p = FileChangeDiff.build("besar.log", null, "isi", error)
      assertFalse(p.isNewFile)
      assertTrue(p.unreadable)
      assertTrue(p.note.startsWith(FileChangeDiff.NOTE_UNREADABLE))
    }
  }

  @Test
  fun `identical content has no lines and says so`() {
    val p = FileChangeDiff.build("a.txt", "satu\ndua\n", "satu\ndua\n")
    assertFalse(p.isNewFile)
    assertEquals(0, p.added)
    assertEquals(0, p.removed)
    assertTrue(p.lines.isEmpty())
    assertEquals(FileChangeDiff.NOTE_SAME, p.note)
  }

  @Test
  fun `line ending only difference is reported as such`() {
    val crlf = FileChangeDiff.build("a.txt", "satu\r\ndua\r\n", "satu\ndua\n")
    assertEquals(0, crlf.added + crlf.removed)
    assertEquals(FileChangeDiff.NOTE_ONLY_LINE_ENDINGS, crlf.note)

    val trailing = FileChangeDiff.build("a.txt", "satu\ndua", "satu\ndua\n")
    assertEquals(0, trailing.added + trailing.removed)
    assertEquals(FileChangeDiff.NOTE_ONLY_LINE_ENDINGS, trailing.note)
  }

  @Test
  fun `single changed line shows removed then added with two lines of context`() {
    val old = lines(20)
    val new = old.replace("baris 10", "BARIS SEPULUH")
    val p = FileChangeDiff.build("a.txt", old, new)
    assertEquals(1, p.added)
    assertEquals(1, p.removed)
    // gap, 2 konteks, -, +, 2 konteks, gap
    assertEquals("~==-+==~", types(p))
    assertEquals("baris 10", p.lines.first { it.type == DiffLineType.REMOVED }.text)
    assertEquals("BARIS SEPULUH", p.lines.first { it.type == DiffLineType.ADDED }.text)
    assertEquals("… 7 baris tidak berubah", p.lines.first().text)
    assertEquals("… 8 baris tidak berubah", p.lines.last().text)
  }

  @Test
  fun `a lone unchanged line between two changes is shown instead of a gap`() {
    val old = "a\nb\nc\nd\ne\nf\ng\nh"
    val new = old.replace("b", "B").replace("h", "H")
    val p = FileChangeDiff.build("a.txt", old, new)
    assertEquals("=-+=====-+", types(p))
    assertEquals(2, p.added)
    assertEquals(2, p.removed)
  }

  @Test
  fun `insertion at the end and deletion at the start are counted exactly`() {
    val appended = FileChangeDiff.build("a.txt", "a\nb", "a\nb\nc\nd")
    assertEquals(2, appended.added)
    assertEquals(0, appended.removed)

    val trimmed = FileChangeDiff.build("a.txt", "a\nb\nc", "c")
    assertEquals(0, trimmed.added)
    assertEquals(2, trimmed.removed)
  }

  @Test
  fun `moving a line is reported as one removal and one addition`() {
    val p = FileChangeDiff.build("a.txt", "a\nb\nc\nd", "a\nc\nd\nb")
    assertEquals(1, p.added)
    assertEquals(1, p.removed)
    assertEquals("b", p.lines.first { it.type == DiffLineType.REMOVED }.text)
    assertEquals("b", p.lines.first { it.type == DiffLineType.ADDED }.text)
  }

  @Test
  fun `rewriting a whole file removes everything old and adds everything new`() {
    val p = FileChangeDiff.build("a.txt", "x\ny", "p\nq\nr")
    assertEquals(3, p.added)
    assertEquals(2, p.removed)
    assertEquals("--+++", types(p))
  }

  @Test
  fun `diff is consistent with both sides when replayed`() {
    val old = (1..60).joinToString("\n") { "nilai ${it * 7 % 13}" }
    val new = (1..55).joinToString("\n") { "nilai ${it * 5 % 11}" }
    val p = FileChangeDiff.build("a.txt", old, new)
    // Tanpa konteks yang dilipat, tiap baris lama = konteks + dihapus, tiap baris baru = konteks + ditambah.
    val ctx = p.lines.count { it.type == DiffLineType.CONTEXT }
    val gaps = p.lines.filter { it.type == DiffLineType.GAP }
    val hiddenContext = gaps.sumOf { it.text.removePrefix("… ").substringBefore(' ').toInt() }
    assertEquals(60, ctx + hiddenContext + p.removed)
    assertEquals(55, ctx + hiddenContext + p.added)
  }

  @Test
  fun `huge rewrite falls back to counts only`() {
    val old = lines(1500, "lama")
    val new = lines(1500, "baru")
    val p = FileChangeDiff.build("besar.txt", old, new)
    assertEquals(FileChangeDiff.NOTE_TOO_BIG, p.note)
    assertEquals(1500, p.added)
    assertEquals(1500, p.removed)
    assertEquals(1, p.lines.size)
    assertEquals(DiffLineType.GAP, p.lines[0].type)
  }

  @Test
  fun `very large files fall back to counts only`() {
    val old = "x".repeat(FileChangeDiff.MAX_CHARS + 1)
    val p = FileChangeDiff.build("besar.txt", old, "kecil")
    assertEquals(FileChangeDiff.NOTE_TOO_BIG, p.note)
    assertEquals(1, p.added)
    assertEquals(1, p.removed)
  }

  @Test
  fun `many changes are capped but still fully counted`() {
    val old = (1..400).joinToString("\n") { "lama $it" }
    val new = (1..400).joinToString("\n") { "baru $it" }
    val p = FileChangeDiff.build("a.txt", old, new)
    assertEquals(400, p.added)
    assertEquals(400, p.removed)
    assertEquals(FileChangeDiff.MAX_SHOWN_LINES + 1, p.lines.size)
    val last = p.lines.last()
    assertEquals(DiffLineType.GAP, last.type)
    assertEquals("… 500 baris perubahan lain disembunyikan", last.text)
  }

  @Test
  fun `long lines and tabs are shortened for display`() {
    val p = FileChangeDiff.build("a.txt", "x", "\tkolom\t" + "y".repeat(500))
    val added = p.lines.first { it.type == DiffLineType.ADDED }.text
    assertTrue(added.endsWith("…"))
    assertEquals(FileChangeDiff.MAX_LINE_CHARS + 1, added.length)
    assertTrue(added.startsWith("  kolom  "))
  }

  @Test
  fun `empty new content deletes every old line`() {
    val p = FileChangeDiff.build("a.txt", "a\nb\nc", "")
    assertEquals(0, p.added)
    assertEquals(3, p.removed)
    assertEquals("---", types(p))
  }
}
