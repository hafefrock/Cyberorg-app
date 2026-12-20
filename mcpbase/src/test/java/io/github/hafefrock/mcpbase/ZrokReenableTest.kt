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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `share` ditolak 401 (environment tidak dikenal server lagi): enable diulang sekali dengan token yang
 * sama, nama reserved dipertahankan, dan bila masih 401 pengulangan berhenti dengan alasannya.
 */
class ZrokReenableTest {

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

  private fun newProvider(
    credentials: InMemoryZrokCredentialStore,
    starter: ZrokProcessStarter,
  ): ZrokTunnelProvider {
    val binary = File.createTempFile("libzrok2", ".so").apply { deleteOnExit() }
    val dir = Files.createTempDirectory("zrok2-reenable").toFile().apply { deleteOnExit() }
    return ZrokTunnelProvider(
      credentials = credentials,
      binaryPath = { binary.absolutePath },
      workDir = { dir },
      processStarter = starter,
      ioDispatcher = Dispatchers.Default,
      initialBackoffMs = 50L,
      maxBackoffMs = 100L,
    )
  }

  private val unauthorizedOutput =
    "[ERROR]: unable to run share (the zrok controller answered '401 unauthorized'; check the account token tok-123)\n"
  private val runningUrl = "https://mcp-test.share.zrok.io"

  @Test
  fun `a 401 from share re-enables once and then shares again keeping the created name`() = runBlocking {
    val commands = CopyOnWriteArrayList<List<String>>()
    val shares = AtomicInteger()
    val credentials = InMemoryZrokCredentialStore(initialToken = "tok-123", initialName = "mcp-test")
    val starter =
      ZrokProcessStarter { command, _ ->
        commands.add(command)
        when (command[1]) {
          "enable" -> FakeProcess("environment enabled\n", 0, false)
          "create" -> FakeProcess("ok\n", 0, false)
          else ->
            if (shares.incrementAndGet() == 1) FakeProcess(unauthorizedOutput, 2, false)
            else FakeProcess("$runningUrl\n", 0, true)
        }
      }
    val provider = newProvider(credentials, starter)

    provider.start(8765)
    withTimeout(3_000L) { provider.state.first { it == TunnelState.Running(runningUrl) } }

    assertEquals(listOf("enable", "create", "share", "enable", "share"), commands.map { it[1] })
    assertTrue("mcp-test" in credentials.getSetupState().createdNames)
    provider.stop()
  }

  @Test
  fun `a 401 that survives the re-enable stops retrying and shows the reason without the token`() =
    runBlocking {
      val commands = CopyOnWriteArrayList<List<String>>()
      val credentials = InMemoryZrokCredentialStore(initialToken = "tok-123", initialName = "mcp-test")
      val starter =
        ZrokProcessStarter { command, _ ->
          commands.add(command)
          when (command[1]) {
            "enable" -> FakeProcess("environment enabled\n", 0, false)
            "create" -> FakeProcess("ok\n", 0, false)
            else -> FakeProcess(unauthorizedOutput, 2, false)
          }
        }
      val provider = newProvider(credentials, starter)

      provider.start(8765)
      val error =
        withTimeout(3_000L) { provider.state.first { it is TunnelState.Error } } as TunnelState.Error
      assertTrue(error.message, error.message.contains("kode 2"))
      assertTrue(error.message, error.message.contains("401 unauthorized"))
      assertFalse(error.message, error.message.contains("tok-123"))

      delay(500L) // jauh lebih lama dari backoff (50 ms): bila masih mengulang, jumlah share bertambah
      assertEquals(listOf("enable", "create", "share", "enable", "share"), commands.map { it[1] })
      assertTrue(provider.state.value is TunnelState.Error)
      provider.stop()
    }

  @Test
  fun `a failed re-enable reports the enable error and the next start enables again`() = runBlocking {
    val commands = CopyOnWriteArrayList<List<String>>()
    val enables = AtomicInteger()
    val shares = AtomicInteger()
    val credentials = InMemoryZrokCredentialStore(initialToken = "tok-123", initialName = "mcp-test")
    val starter =
      ZrokProcessStarter { command, _ ->
        commands.add(command)
        when (command[1]) {
          "enable" ->
            if (enables.incrementAndGet() == 2) FakeProcess("[ERROR]: token tok-123 rejected\n", 1, false)
            else FakeProcess("environment enabled\n", 0, false)
          "create" -> FakeProcess("ok\n", 0, false)
          else ->
            if (shares.incrementAndGet() == 1) FakeProcess(unauthorizedOutput, 2, false)
            else FakeProcess("$runningUrl\n", 0, true)
        }
      }
    val provider = newProvider(credentials, starter)

    provider.start(8765)
    val error =
      withTimeout(3_000L) { provider.state.first { it is TunnelState.Error } } as TunnelState.Error
    assertTrue(error.message, error.message.contains("zrok2 enable gagal"))
    assertFalse(error.message, error.message.contains("tok-123"))
    assertNull(credentials.getSetupState().tokenFingerprint)

    provider.stop()
    provider.start(8765)
    withTimeout(3_000L) { provider.state.first { it == TunnelState.Running(runningUrl) } }
    assertEquals(3, commands.count { it[1] == "enable" })
    provider.stop()
  }

  @Test
  fun `a share failure that is not a 401 never re-enables`() = runBlocking {
    val commands = CopyOnWriteArrayList<List<String>>()
    val credentials = InMemoryZrokCredentialStore(initialToken = "tok-123", initialName = "mcp-test")
    val starter =
      ZrokProcessStarter { command, _ ->
        commands.add(command)
        when (command[1]) {
          "enable" -> FakeProcess("environment enabled\n", 0, false)
          "create" -> FakeProcess("ok\n", 0, false)
          else -> FakeProcess("[ERROR]: unable to create share ([POST /share][500])\n", 1, false)
        }
      }
    val provider = newProvider(credentials, starter)

    provider.start(8765)
    withTimeout(3_000L) { provider.state.first { it is TunnelState.Error } }
    delay(300L)
    provider.stop()

    assertEquals(1, commands.count { it[1] == "enable" })
    assertTrue(commands.count { it[1] == "share" } >= 2)
  }

  @Test
  fun `looksUnauthorized recognizes 401 wordings and ignores other numbers`() {
    assertTrue(ZrokShareOutput.looksUnauthorized(listOf("the zrok controller answered '401 unauthorized'")))
    assertTrue(ZrokShareOutput.looksUnauthorized(listOf("a", "[POST /share][401] shareUnauthorized")))
    assertTrue(ZrokShareOutput.looksUnauthorized(listOf("\u001B[31mUnauthorised\u001B[0m")))
    assertFalse(ZrokShareOutput.looksUnauthorized(listOf("[POST /share][500] shareInternalServerError")))
    assertFalse(ZrokShareOutput.looksUnauthorized(listOf("listening on 14010", "port 4011")))
    assertFalse(ZrokShareOutput.looksUnauthorized(emptyList()))
  }
}
