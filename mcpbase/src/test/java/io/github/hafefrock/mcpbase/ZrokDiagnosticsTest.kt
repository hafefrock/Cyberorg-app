package io.github.hafefrock.mcpbase

import io.github.hafefrock.mcpbase.tunnel.InMemoryZrokCredentialStore
import io.github.hafefrock.mcpbase.tunnel.ZrokDiagnostics
import io.github.hafefrock.mcpbase.tunnel.ZrokNetworkProbe
import io.github.hafefrock.mcpbase.tunnel.ZrokProbeResult
import io.github.hafefrock.mcpbase.tunnel.ZrokProcessStarter
import io.github.hafefrock.mcpbase.tunnel.redactZrokSecrets
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Diagnosis zrok: laporan, ringkasan dugaan, dan penyamaran rahasia. */
class ZrokDiagnosticsTest {

  private class FakeProcess(
    text: String,
    private val exitCode: Int,
    private val blockUntilDestroyed: Boolean = false,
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

  private val okProbe = ZrokNetworkProbe { host -> ZrokProbeResult(host, "10.0.0.1", 12, 200, 150) }
  private val failProbe = ZrokNetworkProbe { host -> ZrokProbeResult(host, error = "DNS gagal (UnknownHostException)") }
  private val onlyControlProbe =
    ZrokNetworkProbe { host ->
      if (host == ZrokDiagnostics.CONTROL_HOST) {
        ZrokProbeResult(host, "10.0.0.1", 12, 200, 150)
      } else {
        ZrokProbeResult(host, "10.0.0.2", 30, error = "HTTPS gagal (SocketTimeoutException: timeout)")
      }
    }

  private val namesTable =
    "URL  NAME  NAMESPACE\nhttps://cyberorg-hafe.share.zrok.io  cyberorg-hafe  public\n"

  private fun diagnostics(
    starter: ZrokProcessStarter,
    probe: ZrokNetworkProbe = okProbe,
    withBinary: Boolean = true,
    token: String? = "tok-secret-123",
    commandTimeoutMs: Long = 5_000L,
  ): ZrokDiagnostics {
    val binary = File.createTempFile("libzrok2", ".so").apply { deleteOnExit() }
    val dir = Files.createTempDirectory("zrok2-diag").toFile().apply { deleteOnExit() }
    return ZrokDiagnostics(
      credentials = InMemoryZrokCredentialStore(initialToken = token, initialName = "cyberorg-hafe"),
      binaryPath = { if (withBinary) binary.absolutePath else File(dir, "tidak-ada.so").absolutePath },
      workDir = { dir },
      processStarter = starter,
      networkProbe = probe,
      ioDispatcher = Dispatchers.Default,
      commandTimeoutMs = commandTimeoutMs,
      probeTimeoutMs = 2_000L,
      clock = { 0L },
    )
  }

  /** `version` dan `status` selalu berhasil; `list names` menjawab [listOutput] dengan kode [listExit]. */
  private fun starter(
    commands: MutableList<List<String>>,
    listOutput: String,
    listExit: Int,
    statusOutput: String = "environment ok\n",
    blockList: Boolean = false,
  ) =
    ZrokProcessStarter { command, _ ->
      commands.add(command)
      when (command[1]) {
        "version" -> FakeProcess("zrok2 v2.0.11\n", 0)
        "status" -> FakeProcess(statusOutput, 0)
        else -> FakeProcess(listOutput, listExit, blockList)
      }
    }

  @Test
  fun `report lists the checks and runs only read-only commands in order`() = runBlocking {
    val commands = CopyOnWriteArrayList<List<String>>()
    val report = diagnostics(starter(commands, namesTable, 0)).run()

    assertEquals(
      listOf(listOf("version"), listOf("status"), listOf("list", "names")),
      commands.map { it.drop(1) },
    )
    assertTrue(report.contains("== Aplikasi =="))
    assertTrue(report.contains("== Jaringan =="))
    assertTrue(report.contains("== Perintah zrok2 =="))
    assertTrue(report.contains("Nama reserved: cyberorg-hafe"))
    assertTrue(report.contains("Token akun: tersimpan"))
    assertTrue(report.contains("api-v2.zrok.io: DNS 10.0.0.1 (12 ms), HTTPS 200 (150 ms)"))
    assertTrue(report.contains("$ zrok2 version"))
    assertTrue(report.contains("zrok2 v2.0.11"))
    assertTrue(report.contains("Diagnosa zrok - 1970-01-01 00:00 UTC"))
    assertTrue(report.contains("internet dan akun zrok berfungsi"))
  }

  @Test
  fun `report never contains the account token`() = runBlocking {
    val commands = CopyOnWriteArrayList<List<String>>()
    val leaky =
      "Account Token   tok-secret-123\nSecret Token: abc999\nApi Endpoint  https://api-v2.zrok.io\n"
    val report = diagnostics(starter(commands, namesTable, 0, statusOutput = leaky)).run()

    assertFalse(report, report.contains("tok-secret-123"))
    assertFalse(report, report.contains("abc999"))
    assertTrue(report.contains("https://api-v2.zrok.io"))
    assertTrue(report.contains("Account Token   ***"))
    assertTrue(report.contains("Secret Token ***"))
  }

  @Test
  fun `summary blames the network when even the control site fails`() = runBlocking {
    val report = diagnostics(starter(CopyOnWriteArrayList(), namesTable, 0), probe = failProbe).run()
    assertTrue(report, report.contains("tidak ada koneksi internet yang berfungsi"))
  }

  @Test
  fun `summary blames the zrok service when only the control site works`() = runBlocking {
    val report =
      diagnostics(starter(CopyOnWriteArrayList(), namesTable, 0), probe = onlyControlProbe).run()
    assertTrue(report, report.contains("api-v2.zrok.io tidak terjangkau"))
    assertTrue(report.contains("SocketTimeoutException"))
  }

  @Test
  fun `summary recognizes a 500 from the service`() = runBlocking {
    val out = "[ERROR]: unable to list names ([GET /overview][500] internalServerError)\n"
    val report = diagnostics(starter(CopyOnWriteArrayList(), out, 1)).run()
    assertTrue(report, report.contains("error 500"))
    assertTrue(report.contains("(kode keluar 1)"))
  }

  @Test
  fun `summary recognizes rejected tokens and a missing environment`() = runBlocking {
    val unauthorized = diagnostics(starter(CopyOnWriteArrayList(), "[ERROR]: 401 unauthorized\n", 1)).run()
    assertTrue(unauthorized, unauthorized.contains("token atau environment ditolak"))

    val notEnabled =
      diagnostics(starter(CopyOnWriteArrayList(), "[ERROR]: unable to load environment, run zrok2 enable\n", 1))
        .run()
    assertTrue(notEnabled, notEnabled.contains("environment zrok belum aktif"))
  }

  @Test
  fun `a hanging command is stopped and reported as slow`() = runBlocking {
    val report =
      diagnostics(
          starter(CopyOnWriteArrayList(), "", 0, blockList = true),
          commandTimeoutMs = 300L,
        )
        .run()
    assertTrue(report, report.contains("dihentikan: tidak selesai dalam 0 detik"))
    assertTrue(report.contains("layanan zrok sangat lambat"))
  }

  @Test
  fun `missing binary skips every command and says so`() = runBlocking {
    val commands = CopyOnWriteArrayList<List<String>>()
    val report = diagnostics(starter(commands, namesTable, 0), withBinary = false).run()
    assertTrue(commands.isEmpty())
    assertTrue(report.contains("TIDAK DITEMUKAN"))
    assertTrue(report.contains("biner zrok2 tidak ada di aplikasi ini"))
  }

  @Test
  fun `a command that cannot start is reported without crashing`() = runBlocking {
    val report =
      diagnostics(ZrokProcessStarter { _, _ -> throw IOException("Permission denied") }).run()
    assertTrue(report, report.contains("gagal dijalankan: Permission denied"))
    assertTrue(report.contains("zrok2 tidak bisa dijalankan di perangkat ini"))
  }

  @Test
  fun `start publishes running state then the finished report and dismiss clears it`() = runBlocking {
    val diag = diagnostics(starter(CopyOnWriteArrayList(), namesTable, 0))
    assertFalse(diag.state.value.visible)

    diag.start()
    assertTrue(diag.state.value.visible)
    val done = withTimeout(5_000L) { diag.state.first { it.report != null } }
    assertFalse(done.running)
    assertTrue(done.report!!.contains("== Jaringan =="))

    diag.dismiss()
    assertFalse(diag.state.value.visible)
    assertEquals(null, diag.state.value.report)
  }

  @Test
  fun `redactZrokSecrets masks values after secret labels but keeps unset markers`() {
    assertEquals("Account Token ***", redactZrokSecrets("Account Token   abc123", null))
    assertEquals("Secret Token ***", redactZrokSecrets("Secret Token: xyz789", null))
    assertEquals("Account Token   <unset>", redactZrokSecrets("Account Token   <unset>", null))
    assertEquals("Ziti Identity   abc", redactZrokSecrets("Ziti Identity   abc", null))
    assertEquals("pakai *** di sini", redactZrokSecrets("pakai tok-1 di sini", "tok-1"))
    assertEquals("tanpa rahasia", redactZrokSecrets("tanpa rahasia", ""))
  }
}
