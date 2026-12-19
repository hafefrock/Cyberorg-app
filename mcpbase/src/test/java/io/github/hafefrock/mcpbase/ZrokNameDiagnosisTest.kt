package io.github.hafefrock.mcpbase

import io.github.hafefrock.mcpbase.tunnel.InMemoryZrokCredentialStore
import io.github.hafefrock.mcpbase.tunnel.TunnelState
import io.github.hafefrock.mcpbase.tunnel.ZrokNameList
import io.github.hafefrock.mcpbase.tunnel.ZrokProcessStarter
import io.github.hafefrock.mcpbase.tunnel.ZrokTunnelProvider
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Diagnosis nama reserved: setelah 409 dan share gagal, `zrok2 list names` menentukan pesannya. */
class ZrokNameDiagnosisTest {

  private class FakeProcess(
    text: String,
    private val exitCode: Int,
    private val blockUntilDestroyed: Boolean,
  ) : Process() {
    private val latch = CountDownLatch(1)
    private val data = ByteArrayInputStream(text.toByteArray())
    private val input =
      object : InputStream() {
        override fun read(): Int {
          val b = data.read()
          if (b >= 0) return b
          if (blockUntilDestroyed) latch.await()
          return -1
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
          if (data.available() > 0) return data.read(b, off, len)
          if (blockUntilDestroyed) latch.await()
          return -1
        }
      }

    override fun getOutputStream(): OutputStream = ByteArrayOutputStream()

    override fun getInputStream(): InputStream = input

    override fun getErrorStream(): InputStream = ByteArrayInputStream(ByteArray(0))

    override fun waitFor(): Int {
      if (blockUntilDestroyed) latch.await()
      return exitCode
    }

    override fun exitValue(): Int = exitCode

    override fun destroy() {
      latch.countDown()
    }
  }

  private val conflictOutput =
    "[ERROR]: unable to create name ([POST /share/name][409] createShareNameConflict \"\")\n"

  private val table =
    """
    ┌────────────────────────────────┬───────────────┬───────────┬─────────────┬──────────┬──────────────────┐
    │ URL                            │ NAME          │ NAMESPACE │ SHARE TOKEN │ RESERVED │ CREATED          │
    ├────────────────────────────────┼───────────────┼───────────┼─────────────┼──────────┼──────────────────┤
    │ https://cyberorg-hafe.share.zrok.io │ cyberorg-hafe │ public    │ abc123      │ true     │ 2026-12-01 10:00 │
    │                                │ catatan       │ public    │             │ true     │ 2026-12-02 11:00 │
    └────────────────────────────────┴───────────────┴───────────┴─────────────┴──────────┴──────────────────┘
    """.trimIndent()

  private fun newProvider(starter: ZrokProcessStarter): ZrokTunnelProvider {
    val binary = File.createTempFile("libzrok2", ".so").apply { deleteOnExit() }
    val dir = Files.createTempDirectory("zrok2-diag").toFile().apply { deleteOnExit() }
    return ZrokTunnelProvider(
      credentials = InMemoryZrokCredentialStore(initialToken = "tok-123", initialName = "cyberorg-hafe"),
      binaryPath = { binary.absolutePath },
      workDir = { dir },
      processStarter = starter,
      ioDispatcher = Dispatchers.Default,
      initialBackoffMs = 50L,
      maxBackoffMs = 100L,
    )
  }

  /** Penyiapan 409, share gagal, lalu `list names` menjawab [listOutput] dengan kode [listExit]. */
  private fun starterWithList(
    commands: MutableList<List<String>>,
    listOutput: String,
    listExit: Int = 0,
  ) =
    ZrokProcessStarter { command, _ ->
      commands.add(command)
      when (command[1]) {
        "enable" -> FakeProcess("environment enabled\n", 0, false)
        "create" -> FakeProcess(conflictOutput, 1, false)
        "list" -> FakeProcess(listOutput, listExit, false)
        else -> FakeProcess("[ERROR]: unable to share (404)\n", 1, false)
      }
    }

  private suspend fun errorMessageOf(provider: ZrokTunnelProvider): String {
    provider.start(8765)
    val error =
      withTimeout(3_000L) { provider.state.first { it is TunnelState.Error } } as TunnelState.Error
    return error.message
  }

  @Test
  fun `ZrokNameList finds the name in the NAME column or in the URL`() {
    assertTrue(ZrokNameList.contains(table, "cyberorg-hafe"))
    assertTrue(ZrokNameList.contains(table, "catatan"))
    assertTrue(ZrokNameList.contains("\u001B[32mcyberorg-hafe\u001B[0m  public  true", "cyberorg-hafe"))
    assertTrue(ZrokNameList.contains("public:cyberorg-hafe", "cyberorg-hafe"))
    assertTrue(ZrokNameList.contains("cyberorg-hafe.share.zrok.io", "cyberorg-hafe"))
    assertTrue(ZrokNameList.contains("CYBERORG-HAFE", "cyberorg-hafe"))
  }

  @Test
  fun `ZrokNameList does not match partial names or namespace words`() {
    assertFalse(ZrokNameList.contains(table, "cyberorg"))
    assertFalse(ZrokNameList.contains(table, "hafe"))
    assertFalse(ZrokNameList.contains(table, "cyberorg-hafe-2"))
    assertFalse(ZrokNameList.contains(table, "zrok"))
    // "public" adalah nama namespace di setiap baris, jadi tidak dianggap sebagai nama.
    assertFalse(ZrokNameList.contains(table, "public"))
    assertFalse(ZrokNameList.contains("", "cyberorg-hafe"))
  }

  @Test
  fun `says the name is in your account when list names shows it`() = runBlocking {
    val commands = CopyOnWriteArrayList<List<String>>()
    val provider = newProvider(starterWithList(commands, table))

    val message = errorMessageOf(provider)

    assertTrue(message.contains("cyberorg-hafe"))
    assertTrue(message.contains("ada di akun zrok Anda"))
    assertEquals(listOf("enable", "create", "share", "list"), commands.map { it[1] })
    assertEquals(listOf("list", "names"), commands.last().drop(1))
    provider.stop()
  }

  @Test
  fun `says another account probably owns the name when list names does not show it`() = runBlocking {
    val commands = CopyOnWriteArrayList<List<String>>()
    val onlyOthers = table.lines().filterNot { it.contains("cyberorg-hafe") }.joinToString("\n")
    val provider = newProvider(starterWithList(commands, onlyOthers))

    val message = errorMessageOf(provider)

    assertTrue(message.contains("cyberorg-hafe"))
    assertTrue(message.contains("tidak ada di daftar nama akun zrok Anda"))
    assertTrue(message.contains("Ganti nama"))
    provider.stop()
  }

  @Test
  fun `falls back to the general conflict message when list names fails or is empty`() = runBlocking {
    for ((output, exit) in listOf("[ERROR]: unauthorized\n" to 1, "" to 0)) {
      val commands = CopyOnWriteArrayList<List<String>>()
      val provider = newProvider(starterWithList(commands, output, exit))

      val message = errorMessageOf(provider)

      assertTrue(message, message.contains("sudah terdaftar di zrok"))
      assertFalse(message.contains("ada di akun zrok Anda"))
      assertFalse(message.contains("tidak ada di daftar"))
      provider.stop()
    }
  }

  @Test
  fun `does not run list names or retry after the diagnosis`() = runBlocking {
    val commands = CopyOnWriteArrayList<List<String>>()
    val provider = newProvider(starterWithList(commands, table))

    errorMessageOf(provider)
    delay(500L) // jauh lebih lama dari backoff (50 ms)

    assertEquals(1, commands.count { it[1] == "share" })
    assertEquals(1, commands.count { it[1] == "list" })
    provider.stop()
  }

  @Test
  fun `does not run list names when share works after a 409`() = runBlocking {
    val commands = CopyOnWriteArrayList<List<String>>()
    val starter =
      ZrokProcessStarter { command, _ ->
        commands.add(command)
        when (command[1]) {
          "enable" -> FakeProcess("environment enabled\n", 0, false)
          "create" -> FakeProcess(conflictOutput, 1, false)
          else -> FakeProcess("https://cyberorg-hafe.share.zrok.io\n", 0, true)
        }
      }
    val provider = newProvider(starter)
    val expectedUrl = TunnelState.Running("https://cyberorg-hafe.share.zrok.io")

    provider.start(8765)
    withTimeout(3_000L) { provider.state.first { it == expectedUrl } }

    assertEquals(listOf("enable", "create", "share"), commands.map { it[1] })
    provider.stop()
  }
}
