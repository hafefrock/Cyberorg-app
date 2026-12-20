package io.github.hafefrock.mcpbase

import io.github.hafefrock.mcpbase.tunnel.redactZrokSecrets
import org.junit.Assert.assertEquals
import org.junit.Test

/** Keluaran zrok2 yang masuk ke pesan galat tidak boleh memuat token. */
class ZrokSecretsTest {

  @Test
  fun `masks values after secret labels but keeps unset markers`() {
    assertEquals("Account Token ***", redactZrokSecrets("Account Token   abc123", null))
    assertEquals("Secret Token ***", redactZrokSecrets("Secret Token: xyz789", null))
    assertEquals("Account Token   <unset>", redactZrokSecrets("Account Token   <unset>", null))
    assertEquals("Ziti Identity   abc", redactZrokSecrets("Ziti Identity   abc", null))
  }

  @Test
  fun `replaces the stored token wherever it appears`() {
    assertEquals("pakai *** di sini", redactZrokSecrets("pakai tok-1 di sini", "tok-1"))
    assertEquals("*** dan ***", redactZrokSecrets("tok-1 dan tok-1", "tok-1"))
    assertEquals("tanpa rahasia", redactZrokSecrets("tanpa rahasia", ""))
    assertEquals("tanpa rahasia", redactZrokSecrets("tanpa rahasia", null))
  }
}
