package io.github.hafefrock.mcpbase.tunnel

import android.content.Context
import io.github.hafefrock.mcpbase.McpBaseRuntime
import io.github.hafefrock.mcpbase.R

/** Provides localized user-facing status and error messages for tunnel providers. */
interface TunnelMessages {
  fun outputEmpty(): String

  fun manualEmptyUrl(): String

  fun manualHttpsRequired(): String

  fun sshStepConnect(): String

  fun sshStepAuth(): String

  fun sshStepSession(): String

  fun sshStepForward(): String

  fun sshStepFailed(stepName: String, errorDetail: String): String

  fun sshUrlTimeout(seenOutput: String): String

  fun sshDisconnectedRetry(): String

  fun sshConnectFailed(): String

  fun sshHostKeyMismatch(): String

  fun cloudflareMissingBinary(): String

  fun cloudflareTimeout(seenOutput: String): String

  fun cloudflareExited(exitCode: Int): String

  fun cloudflareRunFailed(errorDetail: String): String

  fun zrokMissingBinary(): String

  fun zrokMissingCredentials(): String

  fun zrokInvalidName(): String

  fun zrokSetupFailed(errorDetail: String): String

  fun zrokTimeout(seenOutput: String): String

  fun zrokExited(exitCode: Int): String

  /**
   * Seperti [zrokExited], disertai baris keluaran zrok2 yang menjelaskan penyebabnya ([reason], sudah
   * disamarkan). Keluaran itu apa adanya dari zrok2, jadi tidak diterjemahkan.
   */
  fun zrokExited(exitCode: Int, reason: String): String =
    if (reason.isBlank()) zrokExited(exitCode) else zrokExited(exitCode) + "\n" + reason

  fun zrokNameConflict(name: String): String

  /** Nama itu terdaftar di akun zrok pengguna sendiri, tetapi tunnel gagal memakainya. */
  fun zrokNameConflictOwn(name: String): String

  /** Nama itu tidak ada di akun zrok pengguna, jadi dipakai akun lain. */
  fun zrokNameConflictOther(name: String): String

  fun zrokRunFailed(errorDetail: String): String

  fun zrokCommandTimeout(commandLabel: String): String

  fun zrokCommandFailed(commandLabel: String, exitCode: Int, lastOutput: String): String
}

object DefaultTunnelMessages : TunnelMessages {
  override fun outputEmpty(): String = "(kosong)"

  override fun manualEmptyUrl(): String = "URL publik manual belum diisi"

  override fun manualHttpsRequired(): String = "URL tunnel manual harus memakai HTTPS"

  override fun sshStepConnect(): String = "terhubung ke server"

  override fun sshStepAuth(): String = "autentikasi"

  override fun sshStepSession(): String = "membuka sesi"

  override fun sshStepForward(): String = "meminta port forward"

  override fun sshStepFailed(stepName: String, errorDetail: String): String =
    "Gagal pada tahap $stepName: $errorDetail"

  override fun sshUrlTimeout(seenOutput: String): String =
    "Terhubung, tetapi URL belum muncul setelah 40 detik. Keluaran server: $seenOutput"

  override fun sshDisconnectedRetry(): String = "Koneksi SSH terputus, mencoba ulang…"

  override fun sshConnectFailed(): String = "Gagal terhubung ke localhost.run"

  override fun sshHostKeyMismatch(): String = SshHostKeyMismatchException.HOST_KEY_MISMATCH_MESSAGE

  override fun cloudflareMissingBinary(): String =
    "Program cloudflared tidak ditemukan di APK ini. Pasang APK dari build GitHub terbaru."

  override fun cloudflareTimeout(seenOutput: String): String =
    "cloudflared berjalan, tetapi tunnel belum siap setelah 60 detik. Keluaran terakhir: $seenOutput"

  override fun cloudflareExited(exitCode: Int): String =
    "cloudflared berhenti (kode $exitCode), mencoba ulang…"

  override fun cloudflareRunFailed(errorDetail: String): String =
    "Gagal menjalankan cloudflared: $errorDetail"

  override fun zrokMissingBinary(): String =
    "Program zrok2 tidak ditemukan di APK ini. Pasang APK dari build GitHub terbaru."

  override fun zrokMissingCredentials(): String =
    "Isi token akun zrok dan nama reserved di Pengaturan terlebih dahulu."

  override fun zrokInvalidName(): String =
    "Nama zrok hanya boleh huruf kecil, angka, dan tanda hubung."

  override fun zrokSetupFailed(errorDetail: String): String = "Gagal menyiapkan zrok2: $errorDetail"

  override fun zrokTimeout(seenOutput: String): String =
    "zrok2 berjalan, tetapi tunnel belum siap setelah 60 detik. Keluaran terakhir: $seenOutput"

  override fun zrokExited(exitCode: Int): String =
    "zrok2 berhenti (kode $exitCode), mencoba ulang…"

  override fun zrokNameConflict(name: String): String =
    "Nama \"$name\" sudah terdaftar di zrok, tetapi tunnel gagal memakainya. Biasanya karena nama itu " +
      "milik akun lain (nama zrok unik untuk semua pengguna). Ganti nama reserved di Pengaturan."

  override fun zrokNameConflictOwn(name: String): String =
    "Nama \"$name\" ada di akun zrok Anda, tetapi tunnel gagal memakainya. Kemungkinan masih dipegang " +
      "share lama (mis. dari pemasangan sebelumnya). Ganti nama reserved di Pengaturan."

  override fun zrokNameConflictOther(name: String): String =
    "Nama \"$name\" tidak ada di daftar nama akun zrok Anda, jadi kemungkinan sudah dipakai akun lain " +
      "(nama zrok unik untuk semua pengguna). Ganti nama reserved di Pengaturan."

  override fun zrokRunFailed(errorDetail: String): String = "Gagal menjalankan zrok2: $errorDetail"

  override fun zrokCommandTimeout(commandLabel: String): String =
    "$commandLabel tidak selesai dalam 60 detik. Periksa koneksi internet."

  override fun zrokCommandFailed(commandLabel: String, exitCode: Int, lastOutput: String): String =
    "$commandLabel gagal (kode $exitCode). Keluaran terakhir: $lastOutput"
}

class AndroidTunnelMessages(context: Context) : TunnelMessages {
  private val appContext = context.applicationContext

  private fun ctx(): Context = McpBaseRuntime.wrapLocaleContext(appContext)

  override fun outputEmpty(): String = ctx().getString(R.string.tunnel_output_empty)

  override fun manualEmptyUrl(): String = ctx().getString(R.string.tunnel_manual_empty_url)

  override fun manualHttpsRequired(): String =
    ctx().getString(R.string.tunnel_manual_https_required)

  override fun sshStepConnect(): String = ctx().getString(R.string.tunnel_ssh_step_connect)

  override fun sshStepAuth(): String = ctx().getString(R.string.tunnel_ssh_step_auth)

  override fun sshStepSession(): String = ctx().getString(R.string.tunnel_ssh_step_session)

  override fun sshStepForward(): String = ctx().getString(R.string.tunnel_ssh_step_forward)

  override fun sshStepFailed(stepName: String, errorDetail: String): String =
    ctx().getString(R.string.tunnel_ssh_step_failed_format, stepName, errorDetail)

  override fun sshUrlTimeout(seenOutput: String): String =
    ctx().getString(R.string.tunnel_ssh_url_timeout_format, seenOutput)

  override fun sshDisconnectedRetry(): String =
    ctx().getString(R.string.tunnel_ssh_disconnected_retry)

  override fun sshConnectFailed(): String = ctx().getString(R.string.tunnel_ssh_connect_failed)

  override fun sshHostKeyMismatch(): String = ctx().getString(R.string.tunnel_ssh_host_key_mismatch)

  override fun cloudflareMissingBinary(): String =
    ctx().getString(R.string.tunnel_cloudflare_missing_binary)

  override fun cloudflareTimeout(seenOutput: String): String =
    ctx().getString(R.string.tunnel_cloudflare_timeout_format, seenOutput)

  override fun cloudflareExited(exitCode: Int): String =
    ctx().getString(R.string.tunnel_cloudflare_exited_format, exitCode)

  override fun cloudflareRunFailed(errorDetail: String): String =
    ctx().getString(R.string.tunnel_cloudflare_run_failed_format, errorDetail)

  override fun zrokMissingBinary(): String = ctx().getString(R.string.tunnel_zrok_missing_binary)

  override fun zrokMissingCredentials(): String =
    ctx().getString(R.string.tunnel_zrok_missing_credentials)

  override fun zrokInvalidName(): String = ctx().getString(R.string.tunnel_zrok_invalid_name)

  override fun zrokSetupFailed(errorDetail: String): String =
    ctx().getString(R.string.tunnel_zrok_setup_failed_format, errorDetail)

  override fun zrokTimeout(seenOutput: String): String =
    ctx().getString(R.string.tunnel_zrok_timeout_format, seenOutput)

  override fun zrokExited(exitCode: Int): String =
    ctx().getString(R.string.tunnel_zrok_exited_format, exitCode)

  override fun zrokNameConflict(name: String): String =
    ctx().getString(R.string.tunnel_zrok_name_conflict_format, name)

  override fun zrokNameConflictOwn(name: String): String =
    ctx().getString(R.string.tunnel_zrok_name_conflict_own_format, name)

  override fun zrokNameConflictOther(name: String): String =
    ctx().getString(R.string.tunnel_zrok_name_conflict_other_format, name)

  override fun zrokRunFailed(errorDetail: String): String =
    ctx().getString(R.string.tunnel_zrok_run_failed_format, errorDetail)

  override fun zrokCommandTimeout(commandLabel: String): String =
    ctx().getString(R.string.tunnel_zrok_command_timeout_format, commandLabel)

  override fun zrokCommandFailed(commandLabel: String, exitCode: Int, lastOutput: String): String =
    ctx().getString(R.string.tunnel_zrok_command_failed_format, commandLabel, exitCode, lastOutput)
}
