package io.github.hafefrock.mcpbase.gateway

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hafefrock.mcpbase.McpBaseRuntime
import io.github.hafefrock.mcpbase.auth.TokenGenerator
import io.github.hafefrock.mcpbase.ui.theme.McpBaseTheme

/** Layar pengaturan gateway jaringan lokal, dibuka dari Pengaturan aplikasi. */
class LanGatewayActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val theme = McpBaseRuntime.getOrCreateContainer(this).themePreferencesStore.currentTheme
    setContent {
      McpBaseTheme(appTheme = theme) {
        Surface(modifier = Modifier.fillMaxSize()) { LanGatewayScreen(this) }
      }
    }
  }
}

@Composable
private fun LanGatewayScreen(context: Context) {
  val state by LanGateway.state.collectAsStateWithLifecycle()
  val tokens = remember { LanGateway.tokenStore(context) }
  val token by tokens.tokenState.collectAsStateWithLifecycle()
  var shareTools by remember { mutableStateOf(state.toolsShared) }
  var reveal by remember { mutableStateOf(false) }
  val active = state.running || state.starting

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Text("Gateway jaringan lokal", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Text(
      "Perangkat lain di Wi-Fi yang sama bisa memakai model lokal di HP ini lewat alamat bergaya OpenAI. " +
        "Sambungannya HTTP tanpa enkripsi, jadi pakai hanya di jaringan yang kamu percaya.",
      style = MaterialTheme.typography.bodyMedium,
    )

    SwitchRow(
      title = "Aktifkan gateway",
      detail = when {
        state.starting -> "Menyiapkan…"
        state.running -> "Aktif. Matikan dari sini atau dari notifikasi."
        else -> "Mati"
      },
      checked = active,
      enabled = true,
    ) { on -> if (on) LanGateway.start(context, shareTools) else LanGateway.stop(context) }

    SwitchRow(
      title = "Bagikan juga alat MCP",
      detail = "Berisiko: siapa pun yang punya token bisa menjalankan alat aktif (termasuk perintah " +
        "terminal) tanpa kartu izin. Ubah saat gateway mati.",
      checked = shareTools,
      enabled = !active,
    ) { shareTools = it }

    state.error?.let {
      Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    }

    if (state.running) {
      val base = "http://${state.host}:${state.port}"
      CopyRow(context, "Alamat OpenAI (base URL)", "$base/v1")
      if (state.toolsShared) CopyRow(context, "Alamat MCP", "$base/mcp")
      Text(
        "Model lokal harus sudah berjalan (Pengaturan AI, mesin Lokal). Bila IP Wi-Fi berubah, " +
          "matikan lalu nyalakan lagi.",
        style = MaterialTheme.typography.bodySmall,
      )
    }

    val current = token.orEmpty()
    CopyRow(context, "API key / token", current, if (reveal) current else TokenGenerator.maskToken(current))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      OutlinedButton(onClick = { reveal = !reveal }) { Text(if (reveal) "Sembunyikan" else "Tampilkan") }
      OutlinedButton(onClick = { tokens.regenerateToken() }) { Text("Ganti token") }
    }
  }
}

@Composable
private fun SwitchRow(
  title: String,
  detail: String,
  checked: Boolean,
  enabled: Boolean,
  onChange: (Boolean) -> Unit,
) {
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(title, fontWeight = FontWeight.SemiBold)
      Text(detail, style = MaterialTheme.typography.bodySmall)
    }
    Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
  }
}

@Composable
private fun CopyRow(context: Context, label: String, value: String, shown: String = value) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Text(label, style = MaterialTheme.typography.labelMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(shown, modifier = Modifier.weight(1f), fontFamily = FontFamily.Monospace)
      TextButton(onClick = {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, "Disalin", Toast.LENGTH_SHORT).show()
      }) { Text("Salin") }
    }
  }
}
