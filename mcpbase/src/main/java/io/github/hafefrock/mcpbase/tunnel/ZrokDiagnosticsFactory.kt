package io.github.hafefrock.mcpbase.tunnel

import android.content.Context
import java.io.File

/**
 * Membuat [ZrokDiagnostics] dengan biner dan folder kerja yang sama seperti tunnel zrok di
 * McpBaseContainer (libzrok2.so di nativeLibraryDir, HOME di filesDir/zrok2). Data akun dibaca dari
 * penyimpanan terenkripsi yang sama, jadi isinya selalu sama dengan yang dipakai tunnel.
 */
fun createZrokDiagnostics(context: Context): ZrokDiagnostics {
  val appContext = context.applicationContext
  return ZrokDiagnostics(
    credentials = EncryptedZrokCredentialStore(appContext),
    binaryPath = {
      File(appContext.applicationInfo.nativeLibraryDir, ZrokTunnelProvider.BINARY_NAME).absolutePath
    },
    workDir = { File(appContext.filesDir, "zrok2") },
  )
}
