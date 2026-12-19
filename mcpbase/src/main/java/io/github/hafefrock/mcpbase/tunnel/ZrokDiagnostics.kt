package io.github.hafefrock.mcpbase.tunnel

import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Keadaan dialog diagnosis zrok: [report] masih null selama [running]. */
data class ZrokDiagnosticsState(
  val visible: Boolean = false,
  val running: Boolean = false,
  val report: String? = null,
)

/** Hasil pemeriksaan jaringan ke satu host: DNS lalu satu permintaan HTTPS. */
data class ZrokProbeResult(
  val host: String,
  val address: String? = null,
  val dnsMs: Long = 0L,
  val httpStatus: Int? = null,
  val httpMs: Long = 0L,
  val error: String? = null,
) {
  /** Host menjawab HTTPS (status berapa pun, termasuk 404) berarti jalurnya terbuka. */
  val reachable: Boolean
    get() = httpStatus != null
}

/** Dipisah supaya tes tidak memakai jaringan sungguhan. */
fun interface ZrokNetworkProbe {
  fun probe(host: String): ZrokProbeResult
}

object DefaultZrokNetworkProbe : ZrokNetworkProbe {
  private const val HTTP_TIMEOUT_MS = 8_000

  override fun probe(host: String): ZrokProbeResult {
    val dnsStart = System.nanoTime()
    val address =
      try {
        InetAddress.getByName(host).hostAddress
      } catch (e: Exception) {
        return ZrokProbeResult(
          host = host,
          dnsMs = millisSince(dnsStart),
          error = "DNS gagal (${e.javaClass.simpleName})",
        )
      }
    val dnsMs = millisSince(dnsStart)

    val httpStart = System.nanoTime()
    return try {
      val connection = URL("https://$host/").openConnection() as HttpURLConnection
      connection.connectTimeout = HTTP_TIMEOUT_MS
      connection.readTimeout = HTTP_TIMEOUT_MS
      connection.instanceFollowRedirects = false
      try {
        ZrokProbeResult(host, address, dnsMs, connection.responseCode, millisSince(httpStart))
      } finally {
        connection.disconnect()
      }
    } catch (e: Exception) {
      ZrokProbeResult(
        host = host,
        address = address,
        dnsMs = dnsMs,
        httpMs = millisSince(httpStart),
        error = "HTTPS gagal (${e.javaClass.simpleName}: ${e.message.orEmpty().take(80)})",
      )
    }
  }

  private fun millisSince(startNanos: Long): Long = (System.nanoTime() - startNanos) / 1_000_000L
}

private val SECRET_LABEL = Regex("(?i)\\b(secret|account)\\s*token\\b")

/**
 * Menyamarkan rahasia pada keluaran zrok2 sebelum ditampilkan atau disalin: token akun yang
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

/**
 * Diagnosis satu ketukan untuk tunnel zrok: memeriksa biner, data yang tersimpan, jalur jaringan ke
 * layanan zrok, lalu menjalankan perintah baca-saja zrok2 (`version`, `status`, `list names`).
 * Tidak mengubah apa pun di akun zrok. Hasilnya laporan teks yang aman dibagikan (token disamarkan).
 */
class ZrokDiagnostics(
  private val credentials: ZrokCredentialStore,
  private val binaryPath: () -> String?,
  private val workDir: () -> File,
  private val processStarter: ZrokProcessStarter = DefaultZrokProcessStarter,
  private val networkProbe: ZrokNetworkProbe = DefaultZrokNetworkProbe,
  private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
  private val commandTimeoutMs: Long = 20_000L,
  private val probeTimeoutMs: Long = 20_000L,
  private val clock: () -> Long = System::currentTimeMillis,
) {
  private val _state = MutableStateFlow(ZrokDiagnosticsState())
  val state: StateFlow<ZrokDiagnosticsState> = _state.asStateFlow()

  private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
  private val lock = Any()
  private var job: Job? = null

  /** Memulai diagnosis di latar belakang dan membuka dialog; hasilnya muncul di [state]. */
  fun start() {
    synchronized(lock) {
      job?.cancel()
      _state.value = ZrokDiagnosticsState(visible = true, running = true)
      job =
        scope.launch {
          val report =
            try {
              run()
            } catch (ce: CancellationException) {
              throw ce
            } catch (t: Throwable) {
              "Diagnosa gagal dijalankan: ${t.message ?: t.javaClass.simpleName}"
            }
          _state.value = ZrokDiagnosticsState(visible = true, running = false, report = report)
        }
    }
  }

  /** Menutup dialog dan membatalkan diagnosis yang masih berjalan. */
  fun dismiss() {
    synchronized(lock) {
      job?.cancel()
      job = null
      _state.value = ZrokDiagnosticsState()
    }
  }

  private class Outcome(
    val exitCode: Int?,
    val output: String,
    val timedOut: Boolean,
    val startError: String?,
  )

  /** Menjalankan semua pemeriksaan dan mengembalikan laporan teks. */
  suspend fun run(): String {
    val token = credentials.getToken()
    val name = credentials.getName()
    val setup = credentials.getSetupState()
    val binary: File? = binaryPath()?.let { File(it) }?.takeIf { it.exists() }

    val body = StringBuilder()

    body.appendLine("== Aplikasi ==")
    body.appendLine(
      "Biner: " + (binary?.let { "${it.absolutePath} (${it.length()} byte)" } ?: "TIDAK DITEMUKAN")
    )
    body.appendLine("Token akun: " + if (token.isNullOrBlank()) "belum diisi" else "tersimpan")
    body.appendLine(
      "Nama reserved: " +
        when {
          name.isNullOrBlank() -> "belum diisi"
          ZrokTunnelProvider.isValidName(name) -> name
          else -> "$name (format tidak valid)"
        }
    )
    body.appendLine(
      "Catatan penyiapan: enable " +
        (if (setup.tokenFingerprint != null) "sudah dicatat" else "belum dicatat") +
        ", nama dibuat " +
        (if (name != null && name in setup.createdNames) "ya" else "belum dicatat")
    )

    // Kedua pemeriksaan berjalan bersamaan dan berbagi satu batas waktu.
    val controlProbe = startProbe(CONTROL_HOST)
    val apiProbe = startProbe(ZROK_API_HOST)
    val deadline = System.nanoTime() + probeTimeoutMs * 1_000_000L
    val controlResult = awaitProbe(controlProbe, deadline)
    val apiResult = awaitProbe(apiProbe, deadline)
    body.appendLine()
    body.appendLine("== Jaringan ==")
    body.appendLine("$CONTROL_HOST (kontrol): ${describe(controlResult)}")
    body.appendLine("$ZROK_API_HOST: ${describe(apiResult)}")

    body.appendLine()
    body.appendLine("== Perintah zrok2 ==")
    var listNames: Outcome? = null
    if (binary == null) {
      body.appendLine("Dilewati: biner zrok2 tidak ada.")
    } else {
      val dir = workDir()
      for (args in COMMANDS) {
        val outcome = runCommand(binary.absolutePath, dir, args)
        if (args == LIST_NAMES) listNames = outcome
        body.appendLine("$ zrok2 ${args.joinToString(" ")}")
        body.appendLine(formatOutcome(outcome, token))
        body.appendLine()
      }
    }

    val header = StringBuilder()
    header.appendLine("Diagnosa zrok - ${formatTime(clock())}")
    header.appendLine(
      "Ringkasan (dugaan dari hasil di bawah, bukan kepastian): " +
        summarize(binary != null, controlResult, apiResult, listNames)
    )
    header.appendLine()
    return (header.toString() + body.toString()).trimEnd()
  }

  private fun startProbe(host: String): Deferred<ZrokProbeResult> =
    scope.async {
      try {
        networkProbe.probe(host)
      } catch (ce: CancellationException) {
        throw ce
      } catch (t: Throwable) {
        ZrokProbeResult(host = host, error = t.message ?: t.javaClass.simpleName)
      }
    }

  /** Menunggu hasil sampai [deadlineNanos]; pemeriksaan yang macet dibiarkan lepas, tidak ditunggu. */
  private suspend fun awaitProbe(probe: Deferred<ZrokProbeResult>, deadlineNanos: Long): ZrokProbeResult? {
    val remainingMs = ((deadlineNanos - System.nanoTime()) / 1_000_000L).coerceAtLeast(1L)
    val result = withTimeoutOrNull(remainingMs) { probe.await() }
    if (result == null) probe.cancel()
    return result
  }

  private fun describe(result: ZrokProbeResult?): String =
    when {
      result == null -> "tidak selesai dalam ${probeTimeoutMs / 1000} detik"
      result.address == null -> result.error ?: "DNS gagal"
      result.httpStatus == null ->
        "DNS ${result.address} (${result.dnsMs} ms), ${result.error ?: "HTTPS gagal"}"
      else ->
        "DNS ${result.address} (${result.dnsMs} ms), HTTPS ${result.httpStatus} (${result.httpMs} ms)"
    }

  private suspend fun runCommand(path: String, dir: File, args: List<String>): Outcome =
    coroutineScope {
      val process =
        try {
          processStarter.start(listOf(path) + args, dir)
        } catch (ce: CancellationException) {
          throw ce
        } catch (t: Throwable) {
          return@coroutineScope Outcome(null, "", false, t.message ?: t.javaClass.simpleName)
        }
      val timedOut = AtomicBoolean(false)
      val timer = launch {
        delay(commandTimeoutMs)
        timedOut.set(true)
        process.destroy()
      }
      try {
        withContext(ioDispatcher) {
          val text = process.inputStream.bufferedReader().use { it.readText() }
          Outcome(process.waitFor(), text, timedOut.get(), null)
        }
      } finally {
        timer.cancel()
        process.destroy()
      }
    }

  private fun formatOutcome(outcome: Outcome, token: String?): String {
    outcome.startError?.let { return "(gagal dijalankan: ${redactZrokSecrets(it, token)})" }
    val lines =
      redactZrokSecrets(ZrokUrlParser.stripAnsi(outcome.output), token)
        .lines()
        .map { it.trimEnd().take(MAX_LINE_CHARS) }
        .filter { it.isNotBlank() }
    val shown = lines.takeLast(MAX_OUTPUT_LINES)
    val text = StringBuilder()
    if (lines.size > shown.size) text.appendLine("(${lines.size - shown.size} baris awal dipotong)")
    if (shown.isEmpty()) text.appendLine("(tidak ada keluaran)") else shown.forEach { text.appendLine(it) }
    text.append(
      if (outcome.timedOut) {
        "(dihentikan: tidak selesai dalam ${commandTimeoutMs / 1000} detik)"
      } else {
        "(kode keluar ${outcome.exitCode})"
      }
    )
    return text.toString()
  }

  private fun summarize(
    binaryExists: Boolean,
    control: ZrokProbeResult?,
    api: ZrokProbeResult?,
    listNames: Outcome?,
  ): String {
    if (!binaryExists) {
      return "biner zrok2 tidak ada di aplikasi ini. Pasang APK terbaru dari build GitHub."
    }
    val controlOk = control?.reachable == true
    val apiOk = api?.reachable == true
    if (!controlOk && !apiOk) {
      return "tidak ada koneksi internet yang berfungsi dari aplikasi (situs kontrol dan zrok sama-sama " +
        "gagal). Periksa Wi-Fi atau data seluler, DNS pribadi, atau VPN."
    }
    if (!apiOk) {
      return "internet berfungsi, tetapi $ZROK_API_HOST tidak terjangkau dari jaringan ini: layanan " +
        "zrok sedang bermasalah atau diblokir jaringan/operator. Coba ganti jaringan (Wi-Fi atau data seluler)."
    }
    if (listNames == null) return "belum ada kesimpulan."
    val text = ZrokUrlParser.stripAnsi(listNames.output).lowercase()
    return when {
      listNames.startError != null -> "zrok2 tidak bisa dijalankan di perangkat ini (${listNames.startError})."
      listNames.timedOut ->
        "zrok2 list names tidak selesai dalam ${commandTimeoutMs / 1000} detik: layanan zrok sangat " +
          "lambat dari jaringan ini."
      listNames.exitCode == 0 ->
        "internet dan akun zrok berfungsi (daftar nama terbaca). Bila tunnel tetap gagal, masalahnya " +
          "ada di langkah share; kirim laporan ini."
      "500" in text || "internalservererror" in text ->
        "layanan zrok mengembalikan error 500: masalah di sisi layanan zrok, bukan di aplikasi."
      "401" in text || "unauthorized" in text ->
        "token atau environment ditolak oleh zrok. Periksa token akun di Pengaturan."
      "enable" in text || "environment" in text ->
        "environment zrok belum aktif di HP ini. Nyalakan tunnel zrok sekali supaya enable berjalan."
      else -> "zrok2 list names gagal; lihat keluarannya di bawah."
    }
  }

  private fun formatTime(millis: Long): String {
    val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    format.timeZone = TimeZone.getTimeZone("UTC")
    return format.format(Date(millis)) + " UTC"
  }

  companion object {
    const val CONTROL_HOST = "www.cloudflare.com"
    const val ZROK_API_HOST = "api-v2.zrok.io"
    private val LIST_NAMES = listOf("list", "names")
    private val COMMANDS = listOf(listOf("version"), listOf("status"), LIST_NAMES)
    private const val MAX_OUTPUT_LINES = 30
    private const val MAX_LINE_CHARS = 200
  }
}
