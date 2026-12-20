package io.github.hafefrock.mcpbase

import io.github.hafefrock.mcpbase.ai.TerminalErrorContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Isi terminal yang dikirim ke AI harus bersih, ringkas, dan tanpa rahasia yang jelas. */
class TerminalErrorContextTest {

  private val esc = "\u001B"

  // Contoh kunci dirakit saat tes berjalan supaya tidak ada string mirip kredensial di kode sumber.
  private fun fakeOpenAiKey() = "sk" + "-" + "a1B2c3D4".repeat(4)
  private fun fakeGoogleKey() = "AI" + "za" + "Sy" + "A1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6"
  private fun fakeGithubToken() = "gh" + "p_" + "A1b2C3d4E5f6G7h8I9j0K1l2M3n4"

  @Test
  fun `strips colors cursor moves and title sequences`() {
    val raw = "$esc[31;1merror:$esc[0m gagal$esc[2K$esc[1G\n$esc]0;judul\u0007ok"
    assertEquals("error: gagal\nok", TerminalErrorContext.stripAnsi(raw))
  }

  @Test
  fun `unterminated title sequence does not swallow the rest`() {
    val raw = "$esc]0;judul tanpa penutup\nbaris dua"
    assertTrue(TerminalErrorContext.stripAnsi(raw).contains("baris dua"))
  }

  @Test
  fun `keeps only the final version of overwritten progress lines`() {
    val raw = "unduh 10%\runduh 55%\runduh 100%\nselesai"
    assertEquals("unduh 100%\nselesai", TerminalErrorContext.stripAnsi(raw))
  }

  @Test
  fun `prepare returns null for empty or blank terminals`() {
    assertNull(TerminalErrorContext.prepare(null))
    assertNull(TerminalErrorContext.prepare(""))
    assertNull(TerminalErrorContext.prepare("  \n\n \t "))
    assertNull(TerminalErrorContext.prepare("$esc[0m$esc[2J"))
  }

  @Test
  fun `prepare keeps only the last lines and reports truncation`() {
    val raw = (1..300).joinToString("\n") { "baris $it" }
    val snap = TerminalErrorContext.prepare(raw)!!
    assertTrue(snap.truncated)
    assertEquals(TerminalErrorContext.MAX_LINES, snap.lineCount)
    assertTrue(snap.text.endsWith("baris 300"))
    assertTrue(snap.text.startsWith("baris ${300 - TerminalErrorContext.MAX_LINES + 1}"))
    assertFalse(snap.text.contains("baris 1\n"))
  }

  @Test
  fun `prepare cuts on a line boundary when text is too long`() {
    val raw = (1..100).joinToString("\n") { "x".repeat(100) + " $it" }
    val snap = TerminalErrorContext.prepare(raw)!!
    assertTrue(snap.text.length <= TerminalErrorContext.MAX_CHARS)
    assertTrue(snap.truncated)
    assertTrue(snap.text.lines().all { it.startsWith("xxxx") })
  }

  @Test
  fun `short output is not marked truncated and blank runs are collapsed`() {
    val snap = TerminalErrorContext.prepare("\n\nsatu\n\n\n\n\ndua\n\n")!!
    assertFalse(snap.truncated)
    assertEquals("satu\n\ndua", snap.text)
    assertEquals(3, snap.lineCount)
  }

  @Test
  fun `detects error keywords`() {
    assertTrue(TerminalErrorContext.prepare("bash: foo: command not found")!!.looksLikeError)
    assertTrue(TerminalErrorContext.prepare("E: Unable to locate package xyz")!!.looksLikeError)
    assertTrue(TerminalErrorContext.prepare("npm ERR! code ENOENT")!!.looksLikeError)
    assertTrue(TerminalErrorContext.prepare("proses selesai dengan exit code 2")!!.looksLikeError)
    assertFalse(TerminalErrorContext.prepare("~ \$ ls\nDocuments  Downloads")!!.looksLikeError)
  }

  @Test
  fun `redacts well known api keys and tokens`() {
    val raw = "OPENAI ${fakeOpenAiKey()}\nGOOGLE ${fakeGoogleKey()}\nGH ${fakeGithubToken()}"
    val out = TerminalErrorContext.redactSecrets(raw)
    assertFalse(out.contains(fakeOpenAiKey()))
    assertFalse(out.contains(fakeGoogleKey()))
    assertFalse(out.contains(fakeGithubToken()))
    assertEquals("OPENAI ***\nGOOGLE ***\nGH ***", out)
  }

  @Test
  fun `redacts bearer headers and labelled values but keeps the labels`() {
    assertEquals(
      "Authorization: ***",
      TerminalErrorContext.redactSecrets("Authorization: Bearer abcdef1234567890"),
    )
    assertEquals("password=***", TerminalErrorContext.redactSecrets("password=rahasia123"))
    assertEquals("GITHUB_TOKEN=***", TerminalErrorContext.redactSecrets("GITHUB_TOKEN=abc12345"))
    assertEquals("\"api_key\": ***", TerminalErrorContext.redactSecrets("\"api_key\": \"nilai-rahasia\""))
    assertEquals("secret: ***", TerminalErrorContext.redactSecrets("secret: 'dua kata'"))
  }

  @Test
  fun `redacts credentials inside urls`() {
    assertEquals(
      "git clone https://***@github.com/a/b.git",
      TerminalErrorContext.redactSecrets("git clone https://user:pass123@github.com/a/b.git"),
    )
  }

  @Test
  fun `redacts private key blocks even without an end marker`() {
    val begin = "-----BEGIN " + "OPENSSH PRIVATE KEY-----"
    val end = "-----END " + "OPENSSH PRIVATE KEY-----"
    val body = "b3BlbnNzaC1rZXktdjEAAAAABG5vbmU\nAAAAB3NzaC1lZDI1NTE5"
    val full = TerminalErrorContext.prepare("sebelum\n$begin\n$body\n$end\nsesudah")!!
    assertEquals("sebelum\n[kunci privat disamarkan]\nsesudah", full.text)
    val cut = TerminalErrorContext.prepare("sebelum\n$begin\n$body")!!
    assertFalse(cut.text.contains("b3BlbnNz"))
  }

  @Test
  fun `redacts long opaque strings but not ordinary error text`() {
    val opaque = "A1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6Q7"
    assertEquals("kode ***", TerminalErrorContext.redactSecrets("kode $opaque"))

    val normal = listOf(
      "bash: ./configure: No such file or directory",
      "fatal: unable to access 'https://github.com/a/b.git/': Could not resolve host: github.com",
      "/data/data/com.termux/files/usr/lib/python3.12/site-packages/pip/_internal/cli/main.py",
      "ModuleNotFoundErrorWithAVeryLongNameButNoDigitsAtAllInIt",
      "E: Unable to locate package libfoo-dev",
    )
    for (line in normal) assertEquals(line, TerminalErrorContext.redactSecrets(line))
  }

  @Test
  fun `prompt contains the terminal text in a fence and asks for a bash fix`() {
    val snap = TerminalErrorContext.prepare("~ \$ pip install foo\nERROR: No matching distribution found for foo")!!
    val prompt = TerminalErrorContext.buildPrompt(snap)
    assertTrue(prompt.startsWith("Analisis error terminal Termux"))
    assertTrue(prompt.contains("blok kode bash"))
    assertTrue(prompt.contains("```\n~ \$ pip install foo\nERROR: No matching distribution found for foo\n```"))
    assertFalse(prompt.contains("tidak ada kata kunci error"))
  }

  @Test
  fun `prompt notes when nothing looks like an error and when text was truncated`() {
    val calm = TerminalErrorContext.prepare((1..200).joinToString("\n") { "baris $it" })!!
    val prompt = TerminalErrorContext.buildPrompt(calm)
    assertTrue(prompt.contains("tidak ada kata kunci error"))
    assertTrue(prompt.contains("bagian akhir"))
  }

  @Test
  fun `backticks inside terminal output cannot close the fence`() {
    val snap = TerminalErrorContext.prepare("tulis ``` di sini\nERROR: x")!!
    assertFalse(snap.text.contains("```"))
    val prompt = TerminalErrorContext.buildPrompt(snap)
    assertEquals(2, Regex("```").findAll(prompt).count())
    assertNotNull(snap)
  }
}
