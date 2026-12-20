package io.github.hafefrock.mcpbase

import io.github.hafefrock.mcpbase.tunnel.InMemoryZrokCredentialStore
import io.github.hafefrock.mcpbase.tunnel.TunnelState
import io.github.hafefrock.mcpbase.tunnel.ZrokProcessStarter
import io.github.hafefrock.mcpbase.tunnel.ZrokShareOutput
import io.github.hafefrock.mcpbase.tunnel.ZrokTunnelProvider
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pesan "zrok2 berhenti" harus memuat penyebab dari keluaran zrok2, bukan hanya kode keluar. */
class ZrokShareExitTest {

  private class FinishedProcess(text: String, private val exitCode: Int) : Process() {
    private val input: InputStream = ByteArrayInputStream(text.toByteArray())

    override fun getOutputStream(): OutputStream = ByteArrayOutputStream()

    override fun getInputStream(): InputStream = input

    override fun getErrorStream(): InputStream = ByteArrayInputStream(ByteArray(0))

    override fun waitFor(): Int = exitCode

    override fun exitValue(): Int = exitCode

    override fun destroy() = Unit
  }

  private fun newProvider(starter: ZrokProcessStarter): ZrokTunnelProvider {
    val binary = File.createTempFile("libzrok2", ".so").apply { deleteOnExit() }
    val dir = Files.createTempDirectory("zrok2-exit").toFile().apply { deleteOnExit() }
    return ZrokTunnelProvider(
      credentials = InMemoryZrokCredentialStore(initialToken = "tok-123", initialName = "mcp-test"),
      binaryPath = { binary.absolutePath },
      workDir = { dir },
      processStarter = starter,
      ioDispatcher = Dispatchers.Default,
      initialBackoffMs = 50L,
      maxBackoffMs = 100L,
    )
  }

  @Test
  fun `exit message carries the error line from zrok2 and never the token`() = runBlocking {
    val shareOutput =
      "starting share for tok-123\n" +
        "[ERROR]: unable to create share (unable to create share: [POST /share][500] shareInternalServerError \"\")\n" +
        "goroutine 1 [running]:\n"
    val starter =
      ZrokProcessStarter { command, _ ->
        when (command[1]) {
          "enable" -> FinishedProcess("environment enabled\n", 0)
          "create" -> FinishedProcess("ok\n", 0)
          else -> FinishedProcess(shareOutput, 1)
        }
      }
    val provider = newProvider(starter)

    provider.start(8765)
    val error =
      withTimeout(3_000L) { provider.state.first { it is TunnelState.Error } } as TunnelState.Error

    assertTrue(error.message, error.message.contains("kode 1"))
    assertTrue(error.message, error.message.contains("[POST /share][500]"))
    assertFalse(error.message, error.message.contains("tok-123"))
    assertFalse(error.message, error.message.contains("goroutine"))
    provider.stop()
  }

  @Test
  fun `exit message without any output falls back to the plain text`() = runBlocking {
    val starter =
      ZrokProcessStarter { command, _ ->
        when (command[1]) {
          "enable" -> FinishedProcess("environment enabled\n", 0)
          "create" -> FinishedProcess("ok\n", 0)
          else -> FinishedProcess("", 1)
        }
      }
    val provider = newProvider(starter)

    provider.start(8765)
    val error =
      withTimeout(3_000L) { provider.state.first { it is TunnelState.Error } } as TunnelState.Error

    assertEquals("zrok2 berhenti (kode 1), mencoba ulang…", error.message)
    provider.stop()
  }

  @Test
  fun `pick prefers the first error lines and otherwise the last lines`() {
    val withError =
      listOf("starting", "\u001B[31m[ERROR]: unable to bind\u001B[0m", "retrying", "[ERROR]: second", "x")
    assertEquals(listOf("[ERROR]: unable to bind", "[ERROR]: second"), ZrokShareOutput.pick(withError))

    val noError = listOf("a", "b", "c", "d", "e")
    assertEquals(listOf("c", "d", "e"), ZrokShareOutput.pick(noError))

    assertEquals(emptyList<String>(), ZrokShareOutput.pick(listOf("", "  ")))
    assertEquals(200, ZrokShareOutput.pick(listOf("e".repeat(500) + " error")).single().length)
  }
}
