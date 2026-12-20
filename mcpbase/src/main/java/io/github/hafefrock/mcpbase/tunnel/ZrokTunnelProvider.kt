package io.github.hafefrock.mcpbase.tunnel

import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Memulai proses zrok2. Dipisah supaya bisa diganti di tes. */
fun interface ZrokProcessStarter {
  fun start(command: List<String>, workDir: File): Process
}

object DefaultZrokProcessStarter : ZrokProcessStarter {
  override fun start(command: List<String>, workDir: File): Process {
    workDir.mkdirs()
    val builder = ProcessBuilder(command)
    builder.redirectErrorStream(true)
    builder.directory(workDir)
    // zrok2 menyimpan lingkungannya di ~/.zrok2, jadi HOME harus menunjuk ke folder aplikasi.
    builder.environment()["HOME"] = workDir.absolutePath
    builder.environment()["TMPDIR"] = workDir.absolutePath
    return builder.start()
  }
}

object ZrokUrlParser {
  private val ANSI_REGEX = Regex("\u001B\\[[0-9;]*[A-Za-z]")

  fun stripAnsi(text: String): String = ANSI_REGEX.replace(text, "")

  /**
   * Mengambil URL publik yang diawali nama reserved, misalnya https://nama.share.zrok.io. zrok2 v2
   * mencetak endpoint tanpa awalan https://, jadi awalan itu opsional dan hasilnya selalu
   * dinormalkan menjadi https://host. Tanpa awalan, nama harus berdiri sendiri (bukan bagian dari
   * host lain) atau langsung mengikuti urutan \n literal pada baris log JSON.
   */
  fun extractUrl(text: String, name: String): String? {
    val regex =
      Regex(
        "(?:https://|(?<=\\\\n)|(?<![A-Za-z0-9./-]))" +
          Regex.escape(name) +
          "\\.[A-Za-z0-9.-]*[A-Za-z0-9]",
        RegexOption.IGNORE_CASE,
      )
    val match = regex.findAll(stripAnsi(text)).map { it.value }.lastOrNull() ?: return null
    val host = if (match.startsWith("https://", ignoreCase = true)) match.substring(8) else match
    return "https://$host"
  }
}

/**
 * Memilih baris keluaran zrok2 yang paling menjelaskan kenapa `share` berhenti: baris pertama yang
 * memuat kata galat (error, gagal, kode 4xx/5xx, dan sejenisnya), atau bila tidak ada, baris terakhir.
 * Baris dalam jejak panic Go (goroutine, alamat) sengaja tidak diutamakan.
 */
object ZrokShareOutput {
  private val SIGNIFICANT =
    Regex("error|fatal|panic|fail|unable|denied|refused|timeout|timed out|\\b[45]\\d\\d\\b", RegexOption.IGNORE_CASE)

  private val UNAUTHORIZED = Regex("\\b401\\b|unauthori[sz]ed", RegexOption.IGNORE_CASE)

  /**
   * `share` ditolak controller dengan 401: environment lokal tidak berlaku lagi di server (misalnya
   * dinonaktifkan atau dihapus di konsol zrok), sehingga `zrok2 enable` perlu diulang.
   */
  fun looksUnauthorized(lines: List<String>): Boolean =
    lines.any { UNAUTHORIZED.containsMatchIn(ZrokUrlParser.stripAnsi(it)) }

  fun pick(lines: List<String>, max: Int = 3, maxChars: Int = 200): List<String> {
    val clean = lines.map { ZrokUrlParser.stripAnsi(it).trim() }.filter { it.isNotEmpty() }
    val significant = clean.filter { SIGNIFICANT.containsMatchIn(it) }
    val chosen = if (significant.isNotEmpty()) significant.take(max) else clean.takeLast(max)
    return chosen.map { it.takeLast(maxChars) }
  }
}

/**
 * Menjalankan zrok2 (libzrok2.so di nativeLibraryDir) dengan nama reserved supaya alamat publik
 * tetap. Pertama kali: `enable <token>` lalu `create name -n public <nama>`. Setelah itu hanya
 * `share public`, dengan watchdog dan backoff seperti CloudflareTunnelProvider.
 */
class ZrokTunnelProvider(
  private val credentials: ZrokCredentialStore,
  private val binaryPath: () -> String?,
  private val workDir: () -> File,
  private val processStarter: ZrokProcessStarter = DefaultZrokProcessStarter,
  private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
  private val initialBackoffMs: Long = 2_000L,
  private val maxBackoffMs: Long = 30_000L,
  private val setupTimeoutMs: Long = 60_000L,
  private val startWaitMs: Long = 60_000L,
  private val messages: TunnelMessages = DefaultTunnelMessages,
) : TunnelProvider {
  override val id: String = ID
  override val displayName: String = "Zrok Tunnel"

  private val _state = MutableStateFlow<TunnelState>(TunnelState.Idle)
  override val state: StateFlow<TunnelState> = _state.asStateFlow()

  private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
  private val lock = Any()
  private var supervisorJob: Job? = null
  @Volatile private var activeProcess: Process? = null
  @Volatile private var isRunningRequested: Boolean = false

  override suspend fun start(localPort: Int) {
    stop()
    synchronized(lock) {
      isRunningRequested = true
      _state.value = TunnelState.Starting
      supervisorJob = scope.launch { runLoop(localPort) }
    }
  }

  override suspend fun stop() {
    val jobToCancel: Job?
    val processToStop: Process?
    synchronized(lock) {
      isRunningRequested = false
      jobToCancel = supervisorJob
      supervisorJob = null
      processToStop = activeProcess
      activeProcess = null
    }
    processToStop?.destroy()
    jobToCancel?.cancel()
    runCatching { jobToCancel?.join() }
    _state.value = TunnelState.Idle
  }

  private suspend fun CoroutineScope.runLoop(localPort: Int) {
    var backoffMs = initialBackoffMs
    // Satu kali per start: bila share ditolak 401, environment diaktifkan ulang dengan token yang sama.
    var reEnabled = false
    var forceEnable = false

    while (isActive && isRunningRequested) {
      val path = binaryPath()
      if (path == null || !File(path).exists()) {
        _state.value = TunnelState.Error(messages.zrokMissingBinary())
        break
      }

      val token = credentials.getToken()
      val name = credentials.getName()
      if (token.isNullOrBlank() || name.isNullOrBlank()) {
        _state.value = TunnelState.Error(messages.zrokMissingCredentials())
        break
      }
      if (!isValidName(name)) {
        _state.value = TunnelState.Error(messages.zrokInvalidName())
        break
      }

      val dir = workDir()
      _state.value = TunnelState.Starting

      // Nama reserved yang sudah ada di zrok (409): bisa milik akun ini dari pemasangan sebelumnya, bisa
      // juga milik akun lain. Keduanya dicoba dengan `share`; hanya bila itu gagal, pesannya dijelaskan.
      var nameConflict = false
      val setupError =
        try {
          val outcome = ensureSetup(path, dir, token, name, forceEnable)
          forceEnable = false
          nameConflict = outcome.nameConflict
          outcome.error
        } catch (ce: CancellationException) {
          throw ce
        } catch (t: Throwable) {
          messages.zrokSetupFailed(t.message ?: t.javaClass.simpleName)
        }
      if (setupError != null) {
        // Kegagalan penyiapan (token salah, tidak ada internet) tidak diulang otomatis.
        if (isActive && isRunningRequested) _state.value = TunnelState.Error(setupError)
        break
      }

      var process: Process? = null
      var watchdog: Job? = null
      var everRunning = false
      var giveUp = false
      var retryNow = false

      try {
        val command =
          listOf(
            path,
            "share",
            "public",
            "--headless",
            "-b",
            "proxy",
            "http://127.0.0.1:$localPort",
            "-n",
            "public:$name",
          )
        val started = processStarter.start(command, dir)
        process = started
        activeProcess = started

        var lastLine = ""
        val recentLines = ArrayDeque<String>()

        watchdog = launch {
          delay(startWaitMs)
          if (isRunningRequested && _state.value !is TunnelState.Running) {
            val seen = redact(lastLine, token).takeLast(160).ifBlank { messages.outputEmpty() }
            _state.value =
              TunnelState.Error(
                if (nameConflict) messages.zrokNameConflict(name) else messages.zrokTimeout(seen)
              )
          }
        }

        val exitCode =
          withContext(ioDispatcher) {
            started.inputStream.bufferedReader().use { reader ->
              while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                lastLine = ZrokUrlParser.stripAnsi(line)
                recentLines.addLast(lastLine)
                if (recentLines.size > MAX_RECENT_LINES) recentLines.removeFirst()

                val url = ZrokUrlParser.extractUrl(line, name)
                if (url != null && isRunningRequested) {
                  everRunning = true
                  if (nameConflict) {
                    // Tunnel jalan, jadi nama itu memang milik akun ini: catat supaya tidak dibuat lagi.
                    nameConflict = false
                    val known = credentials.getSetupState()
                    credentials.setSetupState(known.copy(createdNames = known.createdNames + name))
                  }
                  val current = _state.value
                  if (current !is TunnelState.Running || current.publicUrl != url) {
                    _state.value = TunnelState.Running(url)
                  }
                }
              }
            }
            started.waitFor()
          }

        if (isActive && isRunningRequested) {
          val unauthorized =
            !everRunning && exitCode != 0 && ZrokShareOutput.looksUnauthorized(recentLines.toList())
          if (unauthorized && !reEnabled) {
            // 401 saat share, padahal akun dan jaringan normal: environment lokal sudah tidak dikenal server.
            // Perbaikannya (dari staf zrok) adalah `zrok2 enable` ulang dengan token yang sama; nama reserved
            // tetap milik akun, jadi dipertahankan. Hanya sekali, supaya tidak menumpuk environment.
            reEnabled = true
            forceEnable = true
            retryNow = true
          } else if (nameConflict && !everRunning && exitCode != 0 && !unauthorized) {
            // Pengulangan tidak menolong. Cari tahu apakah nama itu ada di akun ini atau milik akun lain.
            val listed = nameListedInAccount(path, dir, name)
            if (isActive && isRunningRequested) {
              _state.value =
                TunnelState.Error(
                  when (listed) {
                    true -> messages.zrokNameConflictOwn(name)
                    false -> messages.zrokNameConflictOther(name)
                    null -> messages.zrokNameConflict(name)
                  }
                )
            }
            giveUp = true
          } else {
            // Sertakan penyebab dari zrok2 sendiri: tanpa itu pesan hanya "kode 1" dan tidak bisa ditelusuri.
            val reason = redactZrokSecrets(ZrokShareOutput.pick(recentLines.toList()).joinToString("\n"), token)
            _state.value = TunnelState.Error(messages.zrokExited(exitCode, reason))
            // Masih 401 setelah enable ulang: mengulang share tidak menolong, tokennya yang perlu dicek.
            if (unauthorized) giveUp = true
          }
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (t: Throwable) {
        if (isActive && isRunningRequested) {
          _state.value =
            TunnelState.Error(messages.zrokRunFailed(t.message ?: t.javaClass.simpleName))
        }
      } finally {
        watchdog?.cancel()
        activeProcess = null
        process?.destroy()
      }

      if (!isActive || !isRunningRequested || giveUp) break
      if (retryNow) continue

      if (everRunning) backoffMs = initialBackoffMs
      delay(backoffMs)
      backoffMs = (backoffMs * 2).coerceAtMost(maxBackoffMs)
    }
  }

  /** Hasil penyiapan: [error] berisi pesan galat (null bila beres); [nameConflict] true bila nama sudah ada (409). */
  private class SetupOutcome(val error: String?, val nameConflict: Boolean = false)

  private suspend fun CoroutineScope.ensureSetup(
    path: String,
    dir: File,
    token: String,
    name: String,
    forceEnable: Boolean = false,
  ): SetupOutcome {
    val fingerprint = fingerprintOf(token)
    var setup = credentials.getSetupState()

    if (forceEnable || setup.tokenFingerprint != fingerprint) {
      // Token sama dengan sebelumnya (enable paksa): nama yang sudah dibuat milik akun, bukan environment.
      val keptNames = if (setup.tokenFingerprint == fingerprint) setup.createdNames else emptySet()
      // Tandai belum aktif sebelum menghapus: bila enable gagal, start berikutnya mengulanginya.
      credentials.setSetupState(ZrokSetupState(null, keptNames))
      // Token baru atau environment rusak: buang lingkungan lama supaya `enable` tidak menolak.
      File(dir, ".zrok2").deleteRecursively()
      val result = runCommand(listOf(path, "enable", token), dir)
      if (result.exitCode != 0) return SetupOutcome(failure("zrok2 enable", result, token))
      setup = ZrokSetupState(fingerprint, keptNames)
      credentials.setSetupState(setup)
    }

    var nameConflict = false
    if (name !in setup.createdNames) {
      val result = runCommand(listOf(path, "create", "name", "-n", "public", name), dir)
      nameConflict = result.exitCode != 0 && isNameConflict(result.output)
      if (result.exitCode != 0 && !nameConflict) {
        return SetupOutcome(failure("zrok2 create name", result, token))
      }
      // Pada konflik, nama baru dicatat setelah tunnel terbukti jalan (lihat runLoop).
      if (!nameConflict) credentials.setSetupState(setup.copy(createdNames = setup.createdNames + name))
    }
    return SetupOutcome(error = null, nameConflict = nameConflict)
  }

  /**
   * Apakah [name] terdaftar di akun ini menurut `zrok2 list names`. null bila daftar tidak bisa dibaca
   * (perintah gagal, kehabisan waktu, atau keluarannya kosong): pemanggil memakai pesan umum.
   */
  private suspend fun CoroutineScope.nameListedInAccount(path: String, dir: File, name: String): Boolean? {
    val result =
      try {
        runCommand(listOf(path, "list", "names"), dir)
      } catch (ce: CancellationException) {
        throw ce
      } catch (t: Throwable) {
        return null
      }
    if (result.timedOut || result.exitCode != 0 || result.output.isBlank()) return null
    return ZrokNameList.contains(result.output, name)
  }

  /** zrok2 melaporkan nama yang sudah ada sebagai "409 ... createShareNameConflict" atau "already exists". */
  private fun isNameConflict(output: String): Boolean {
    val text = ZrokUrlParser.stripAnsi(output)
    return text.contains("409") ||
      text.contains("conflict", ignoreCase = true) ||
      text.contains("exist", ignoreCase = true)
  }

  private class CommandResult(val exitCode: Int, val output: String, val timedOut: Boolean)

  private suspend fun CoroutineScope.runCommand(command: List<String>, dir: File): CommandResult {
    val process = processStarter.start(command, dir)
    activeProcess = process
    val timedOut = AtomicBoolean(false)
    val timer = launch {
      delay(setupTimeoutMs)
      timedOut.set(true)
      process.destroy()
    }
    try {
      return withContext(ioDispatcher) {
        val text = process.inputStream.bufferedReader().use { it.readText() }
        CommandResult(process.waitFor(), text, timedOut.get())
      }
    } finally {
      timer.cancel()
      activeProcess = null
      process.destroy()
    }
  }

  private fun failure(label: String, result: CommandResult, token: String): String {
    if (result.timedOut) {
      return messages.zrokCommandTimeout(label)
    }
    val last =
      redact(ZrokUrlParser.stripAnsi(result.output), token)
        .lines()
        .lastOrNull { it.isNotBlank() }
        ?.takeLast(160)
        ?: messages.outputEmpty()
    return messages.zrokCommandFailed(label, result.exitCode, last)
  }

  private fun redact(text: String, token: String): String = text.replace(token, "***")

  private fun fingerprintOf(token: String): String =
    MessageDigest.getInstance("SHA-256")
      .digest(token.toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it) }
      .take(16)

  companion object {
    const val ID = "zrok"
    const val BINARY_NAME = "libzrok2.so"
    private const val MAX_RECENT_LINES = 40
    private val NAME_REGEX = Regex("^[a-z0-9][a-z0-9-]{0,62}$")
    private const val MISSING_BINARY_MESSAGE =
      "Program zrok2 tidak ditemukan di APK ini. Pasang APK dari build GitHub terbaru."
    private const val MISSING_CREDENTIALS_MESSAGE =
      "Isi token akun zrok dan nama reserved di Pengaturan terlebih dahulu."
    private const val INVALID_NAME_MESSAGE =
      "Nama zrok hanya boleh huruf kecil, angka, dan tanda hubung."

    fun isValidName(name: String): Boolean = NAME_REGEX.matches(name)
  }
}
