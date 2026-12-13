package io.github.hafefrock.mcpbase.ui.ai

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hafefrock.mcpbase.ai.AiAgentController
import io.github.hafefrock.mcpbase.ai.AiEngineMode
import io.github.hafefrock.mcpbase.ai.AiInstalledModel
import io.github.hafefrock.mcpbase.ai.AiLocalModelSpec
import io.github.hafefrock.mcpbase.ai.AiProviderPreset
import io.github.hafefrock.mcpbase.ai.AiRamFit
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.CyberShapes
import io.github.hafefrock.mcpbase.ui.theme.JetBrainsMonoFontFamily
import io.github.hafefrock.mcpbase.ui.theme.themeAtmosphereBackground
import java.util.Locale

private val CompactButtonPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)

// Tab daftar model lokal: yang sudah terpasang atau katalog unduhan.
private const val MODEL_TAB_INSTALLED = 0
private const val MODEL_TAB_CATALOG = 1

// Tipografi khusus layar pengaturan AI: sedikit lebih kecil agar tombol, chip, dan keterangan
// tidak saling tumpang tindih. Hanya berlaku di layar ini, bukan di seluruh aplikasi.
private fun Typography.compactForSettings(): Typography = copy(
  titleMedium = titleMedium.copy(fontSize = 15.sp, lineHeight = 20.sp),
  titleSmall = titleSmall.copy(fontSize = 14.sp, lineHeight = 19.sp),
  bodyMedium = bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp),
  bodySmall = bodySmall.copy(fontSize = 11.5.sp, lineHeight = 16.sp),
  labelLarge = labelLarge.copy(fontSize = 13.sp, lineHeight = 18.sp),
  labelMedium = labelMedium.copy(fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = 0.2.sp),
  labelSmall = labelSmall.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
)

@Composable
fun AiSettingsScreen(
  controller: AiAgentController,
  selectedTheme: AppTheme,
  contentWindowInsets: WindowInsets = WindowInsets(0, 0, 0, 0),
) {
  val baseTypography = MaterialTheme.typography
  val compactTypography = remember(baseTypography) { baseTypography.compactForSettings() }
  MaterialTheme(typography = compactTypography) {
    AiSettingsContent(controller, selectedTheme, contentWindowInsets)
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiSettingsContent(
  controller: AiAgentController,
  selectedTheme: AppTheme,
  contentWindowInsets: WindowInsets,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val colorScheme = MaterialTheme.colorScheme
  val cfg = uiState.config
  val preset = cfg.cloudPreset
  val server = uiState.localServerStatus
  val snackbarHostState = remember { SnackbarHostState() }

  var modelInput by remember(preset, cfg.activeCloudModel()) {
    mutableStateOf(cfg.activeCloudModel())
  }
  var customUrlInput by remember(cfg.customBaseUrl) { mutableStateOf(cfg.customBaseUrl) }
  var apiKeyDraft by remember(preset) { mutableStateOf("") }
  var revealKey by remember { mutableStateOf(false) }
  // Bagian "Lanjutan" tertutup secara bawaan; untuk penyedia Custom langsung terbuka karena Base URL wajib diisi.
  var cloudAdvancedOpen by remember(preset) { mutableStateOf(preset == AiProviderPreset.CUSTOM) }
  var localAdvancedOpen by remember { mutableStateOf(false) }
  // null = belum memilih tab: otomatis ke "Terpasang" bila sudah ada model, selain itu ke "Katalog".
  var modelTabChoice by remember { mutableStateOf<Int?>(null) }
  var showAllCatalog by remember { mutableStateOf(false) }

  val ggufPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      controller.importGgufFromUri(uri)
    }
  }

  LaunchedEffect(Unit) {
    controller.refreshEnvironment()
  }

  LaunchedEffect(uiState.statusBanner) {
    val msg = uiState.statusBanner
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg)
      controller.dismissStatusBanner()
    }
  }

  val ramGb =
    if (uiState.deviceRamMb > 0) String.format(Locale.US, "%.1f GB", uiState.deviceRamMb / 1024.0) else "—"
  val freeGb =
    if (uiState.availableStorageMb > 0) String.format(Locale.US, "%.1f GB", uiState.availableStorageMb / 1024.0) else "—"

  val installedCount = uiState.installedModels.size
  val modelTab = modelTabChoice ?: if (installedCount > 0) MODEL_TAB_INSTALLED else MODEL_TAB_CATALOG
  // Katalog hanya menampilkan model yang cukup untuk RAM perangkat, kecuali pengguna minta semuanya.
  val fittingCatalog = uiState.catalogModels.filter { it.evaluateRamFit(uiState.deviceRamMb) != AiRamFit.HEAVY }
  val visibleCatalog = if (showAllCatalog || fittingCatalog.isEmpty()) uiState.catalogModels else fittingCatalog
  val hiddenCatalogCount = uiState.catalogModels.size - visibleCatalog.size

  Scaffold(
    containerColor = colorScheme.background,
    contentWindowInsets = contentWindowInsets,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .themeAtmosphereBackground(theme = selectedTheme, colorScheme = colorScheme),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 600.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // Pilihan mesin AI. Bagian di bawahnya menyesuaikan pilihan ini.
        item {
          Column(
            modifier = Modifier.padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = "Mesin AI",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilterChip(
                selected = cfg.engineMode == AiEngineMode.CLOUD,
                onClick = { controller.setEngineMode(AiEngineMode.CLOUD) },
                leadingIcon = {
                  Icon(Icons.Rounded.Cloud, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("Cloud", maxLines = 1) },
                modifier = Modifier
                  .weight(1f)
                  .testTag("ai_settings_mode_cloud"),
              )
              FilterChip(
                selected = cfg.engineMode == AiEngineMode.LOCAL,
                onClick = { controller.setEngineMode(AiEngineMode.LOCAL) },
                leadingIcon = {
                  Icon(Icons.Rounded.Memory, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("Lokal", maxLines = 1) },
                modifier = Modifier
                  .weight(1f)
                  .testTag("ai_settings_mode_local"),
              )
            }
            Text(
              text = if (cfg.engineMode == AiEngineMode.CLOUD) {
                "Lewat internet, memakai API Key milikmu."
              } else {
                "Berjalan offline di HP, memakai model .gguf."
              },
              style = MaterialTheme.typography.bodySmall,
              color = colorScheme.onSurfaceVariant,
            )
          }
        }

        if (cfg.engineMode == AiEngineMode.CLOUD) {
          // Section: Cloud AI & API Key
          item {
            SettingsSectionLabel("Cloud")
            Spacer(Modifier.height(6.dp))
            Surface(
              color = colorScheme.surface.copy(alpha = 0.94f),
              shape = CyberShapes.card(selectedTheme),
              border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.25f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Text(
                  text = "Penyedia Cloud",
                  style = MaterialTheme.typography.labelLarge,
                  color = colorScheme.onSurfaceVariant,
                )
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  AiProviderPreset.entries.forEach { option ->
                    FilterChip(
                      selected = option == preset,
                      onClick = { controller.selectCloudPreset(option) },
                      label = { Text(option.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                  }
                }

                Surface(
                  color = colorScheme.surfaceVariant,
                  shape = RoundedCornerShape(10.dp),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = preset.freeTierNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(10.dp),
                  )
                }

                val masked = uiState.apiKeyMaskedByProvider[preset.id].orEmpty()
                val sharedGeminiMasked =
                  if (preset == AiProviderPreset.ANTIGRAVITY && masked.isBlank()) {
                    uiState.apiKeyMaskedByProvider[AiProviderPreset.GEMINI.id].orEmpty()
                  } else {
                    ""
                  }

                val hasKey = masked.isNotBlank() || sharedGeminiMasked.isNotBlank()

                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  if (hasKey) {
                    Icon(
                      imageVector = Icons.Rounded.CheckCircle,
                      contentDescription = null,
                      tint = colorScheme.primary,
                      modifier = Modifier.size(16.dp),
                    )
                  }
                  Text(
                    text = when {
                      masked.isNotBlank() -> "API Key tersimpan (terenkripsi) · $masked"
                      sharedGeminiMasked.isNotBlank() -> "Memakai API Key Google AI Studio · $sharedGeminiMasked"
                      else -> "API Key belum disimpan untuk ${preset.displayName}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (hasKey) colorScheme.primary else colorScheme.onSurfaceVariant,
                  )
                }

                OutlinedTextField(
                  value = apiKeyDraft,
                  onValueChange = { apiKeyDraft = it },
                  label = { Text(if (masked.isNotBlank()) "Ganti API Key" else "API Key", maxLines = 1) },
                  supportingText = { Text("Format: ${preset.keyHint}") },
                  singleLine = true,
                  visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                  trailingIcon = {
                    IconButton(onClick = { revealKey = !revealKey }) {
                      Icon(
                        imageVector = if (revealKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = "Tampilkan/Sembunyikan API Key",
                      )
                    }
                  },
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_api_key_input"),
                )

                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Button(
                    onClick = {
                      if (apiKeyDraft.isNotBlank()) {
                        controller.saveApiKey(preset, apiKeyDraft)
                        apiKeyDraft = ""
                      }
                    },
                    enabled = apiKeyDraft.isNotBlank(),
                    contentPadding = CompactButtonPadding,
                    modifier = Modifier.testTag("ai_save_key_button"),
                  ) {
                    Text("Simpan Key", maxLines = 1)
                  }
                  if (masked.isNotBlank()) {
                    OutlinedButton(
                      onClick = { controller.clearApiKey(preset) },
                      contentPadding = CompactButtonPadding,
                    ) {
                      Text("Hapus", maxLines = 1)
                    }
                  }
                  FilledTonalButton(
                    onClick = { controller.testCloudConnection() },
                    enabled = !uiState.isTestingConnection,
                    contentPadding = CompactButtonPadding,
                    modifier = Modifier.testTag("ai_test_connection_button"),
                  ) {
                    Text(if (uiState.isTestingConnection) "Menguji…" else "Uji Koneksi", maxLines = 1)
                  }
                }

                uiState.connectionTestResult?.let { testRes ->
                  Surface(
                    color = if (testRes.success) colorScheme.primaryContainer else colorScheme.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Text(
                      text = testRes.message,
                      style = MaterialTheme.typography.bodySmall,
                      color = if (testRes.success) colorScheme.onPrimaryContainer else colorScheme.onErrorContainer,
                      modifier = Modifier.padding(10.dp),
                    )
                  }
                }

                HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.35f))
                AdvancedToggleRow(
                  expanded = cloudAdvancedOpen,
                  onToggle = { cloudAdvancedOpen = !cloudAdvancedOpen },
                  summary = if (modelInput.isNotBlank()) "Model: $modelInput" else null,
                )
                if (cloudAdvancedOpen) {
                  if (preset == AiProviderPreset.CUSTOM) {
                    OutlinedTextField(
                      value = customUrlInput,
                      onValueChange = {
                        customUrlInput = it
                        controller.setCustomBaseUrl(it)
                      },
                      label = { Text("Base URL OpenAI-Compatible") },
                      singleLine = true,
                      modifier = Modifier.fillMaxWidth(),
                    )
                  }

                  OutlinedTextField(
                    value = modelInput,
                    onValueChange = {
                      modelInput = it
                      controller.setCloudModel(preset, it)
                    },
                    label = {
                      Text(if (preset == AiProviderPreset.ANTIGRAVITY) "ID Agent Antigravity" else "ID Model")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                  )

                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    preset.suggestedModels.forEach { suggested ->
                      AssistChip(
                        onClick = {
                          modelInput = suggested
                          controller.setCloudModel(preset, suggested)
                        },
                        label = {
                          Text(
                            suggested,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                          )
                        },
                      )
                    }
                  }
                }
              }
            }
          }
        }

        if (cfg.engineMode == AiEngineMode.LOCAL) {
          // Section: Local llama.cpp Server
          item {
            SettingsSectionLabel("Mesin Lokal")
            Spacer(Modifier.height(6.dp))
            Surface(
              color = colorScheme.surface.copy(alpha = 0.94f),
              shape = CyberShapes.card(selectedTheme),
              border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.25f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Text(
                  text = "RAM $ramGb · Sisa penyimpanan $freeGb",
                  style = MaterialTheme.typography.labelMedium,
                  color = colorScheme.onSurfaceVariant,
                )
                Text(
                  text = when {
                    uiState.deviceRamMb in 1..3400 -> "Saran: model 0.6B–1B (Qwen3 0.6B / Llama 3.2 1B)"
                    uiState.deviceRamMb in 3401..6400 -> "Saran: model 1.5B–3B (Qwen2.5-Coder 1.5B)"
                    else -> "RAM cukup untuk model 3B & Gemma 4 E2B lokal"
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = colorScheme.primary,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = when {
                    server.isBusy -> server.statusMessage
                    !server.isLlamaInstalled -> "llama-server belum terpasang di Termux (127.0.0.1:${cfg.localServerPort})."
                    server.isRunning -> "llama-server aktif di port ${cfg.localServerPort} dan siap offline."
                    else -> "llama-server terpasang dan siap dijalankan."
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = colorScheme.onSurfaceVariant,
                )
                if (server.isBusy) {
                  LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  if (!server.isLlamaInstalled) {
                    Button(
                      onClick = { controller.installLlamaCpp() },
                      enabled = !server.isBusy,
                      contentPadding = CompactButtonPadding,
                    ) {
                      Text("Pasang llama.cpp", maxLines = 1)
                    }
                  } else if (server.isRunning) {
                    OutlinedButton(
                      onClick = { controller.stopLocalServer() },
                      enabled = !server.isBusy,
                      contentPadding = CompactButtonPadding,
                    ) {
                      Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(Modifier.width(4.dp))
                      Text("Hentikan", maxLines = 1)
                    }
                  } else {
                    Button(
                      onClick = { controller.startLocalServer() },
                      enabled = !server.isBusy && cfg.localSelectedModelPath.isNotBlank(),
                      contentPadding = CompactButtonPadding,
                    ) {
                      Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(Modifier.width(4.dp))
                      Text("Jalankan Server", maxLines = 1)
                    }
                  }

                  OutlinedButton(
                    onClick = { ggufPickerLauncher.launch(arrayOf("*/*")) },
                    contentPadding = CompactButtonPadding,
                  ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Impor .gguf", maxLines = 1)
                  }
                }

                HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.35f))
                AdvancedToggleRow(
                  expanded = localAdvancedOpen,
                  onToggle = { localAdvancedOpen = !localAdvancedOpen },
                  summary = "Konteks ${cfg.localContextSize} token",
                )
                if (localAdvancedOpen) {
                  Text(
                    text = "Ukuran konteks (token)",
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurfaceVariant,
                  )
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    listOf(2048, 4096, 8192).forEach { ctx ->
                      FilterChip(
                        selected = cfg.localContextSize == ctx,
                        onClick = { controller.setLocalContextSize(ctx) },
                        label = { Text("$ctx") },
                      )
                    }
                  }
                }
              }
            }
          }
        }

        // Section: Alat MCP (berlaku untuk Cloud maupun Lokal)
        item {
          SettingsSectionLabel("Alat MCP")
          Spacer(Modifier.height(6.dp))
          Surface(
            color = colorScheme.surface.copy(alpha = 0.94f),
            shape = CyberShapes.card(selectedTheme),
            border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.fillMaxWidth()) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                  Text("Agen Tool MCP", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                  Text(
                    text = "Izinkan AI memanggil tool file, info perangkat & Termux (${uiState.activeToolCount} aktif)",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = cfg.mcpToolsEnabled,
                  onCheckedChange = { controller.setMcpToolsEnabled(it) },
                )
              }
              HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.35f))
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                  Text("Auto-Approve Tool Baca Saja", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                  Text(
                    text = "Tool mutasi / shell tetap meminta konfirmasi Anda",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = cfg.autoApproveReadOnlyTools,
                  onCheckedChange = { controller.setAutoApproveReadOnlyTools(it) },
                )
              }
            }
          }
        }

        if (cfg.engineMode == AiEngineMode.LOCAL) {
          // Active Download Progress
          uiState.downloadProgress?.let { dl ->
            item {
              Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.primaryContainer.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(
                  modifier = Modifier.padding(12.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(
                    text = "Mengunduh ${dl.fileName} (${dl.downloadedBytes / (1024 * 1024)} MB / ${dl.totalBytes / (1024 * 1024)} MB)",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                  if (dl.percent >= 0) {
                    LinearProgressIndicator(
                      progress = { dl.percent / 100f },
                      modifier = Modifier.fillMaxWidth(),
                    )
                  } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                  }
                  OutlinedButton(
                    onClick = { controller.cancelDownload() },
                    contentPadding = CompactButtonPadding,
                  ) {
                    Text("Batalkan Unduhan", maxLines = 1)
                  }
                }
              }
            }
          }

          // Model lokal: dua tab, "Terpasang" dan "Katalog".
          item {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilterChip(
                selected = modelTab == MODEL_TAB_INSTALLED,
                onClick = { modelTabChoice = MODEL_TAB_INSTALLED },
                label = { Text("Terpasang ($installedCount)", maxLines = 1) },
                modifier = Modifier.testTag("ai_settings_models_installed"),
              )
              FilterChip(
                selected = modelTab == MODEL_TAB_CATALOG,
                onClick = { modelTabChoice = MODEL_TAB_CATALOG },
                label = { Text("Katalog", maxLines = 1) },
                modifier = Modifier.testTag("ai_settings_models_catalog"),
              )
            }
          }

          if (modelTab == MODEL_TAB_INSTALLED) {
            if (uiState.installedModels.isEmpty()) {
              item {
                Text(
                  text = "Belum ada model terpasang. Unduh dari tab Katalog atau impor file .gguf.",
                  style = MaterialTheme.typography.bodySmall,
                  color = colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(horizontal = 4.dp),
                )
              }
            } else {
              items(uiState.installedModels, key = { it.filePath }) { installed ->
                InstalledModelRowCard(
                  model = installed,
                  isSelected = installed.filePath == cfg.localSelectedModelPath,
                  onSelect = { controller.setLocalModelPath(installed.filePath) },
                  onDelete = { controller.deleteInstalledModel(installed) },
                )
              }
            }
          } else {
            items(visibleCatalog, key = { it.id }) { spec ->
              val installedMatch = uiState.installedModels.firstOrNull {
                it.fileName.equals(spec.fileName, ignoreCase = true)
              }
              CatalogModelRowCard(
                spec = spec,
                deviceRamMb = uiState.deviceRamMb,
                isInstalled = installedMatch != null,
                isSelected = installedMatch != null && installedMatch.filePath == cfg.localSelectedModelPath,
                isDownloadingThis = uiState.downloadProgress?.catalogId == spec.id,
                isAnyDownloadActive = uiState.downloadProgress != null,
                onDownload = { controller.downloadModel(spec) },
                onUseInstalled = {
                  if (installedMatch != null) {
                    controller.setLocalModelPath(installedMatch.filePath)
                    controller.setEngineMode(AiEngineMode.LOCAL)
                  }
                },
              )
            }
            if (hiddenCatalogCount > 0) {
              item {
                TextButton(onClick = { showAllCatalog = true }) {
                  Text("Tampilkan semua ($hiddenCatalogCount model lagi, butuh RAM lebih besar)")
                }
              }
            } else if (showAllCatalog && fittingCatalog.isNotEmpty() && fittingCatalog.size < uiState.catalogModels.size) {
              item {
                TextButton(onClick = { showAllCatalog = false }) {
                  Text("Hanya tampilkan yang cocok untuk RAM $ramGb")
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SettingsSectionLabel(text: String) {
  Text(
    text = text,
    style = MaterialTheme.typography.titleSmall,
    fontWeight = FontWeight.SemiBold,
    color = MaterialTheme.colorScheme.onSurface,
    modifier = Modifier.padding(horizontal = 4.dp),
  )
}

/** Baris pembuka/penutup bagian "Lanjutan"; [summary] menampilkan nilai saat ini ketika bagian tertutup. */
@Composable
private fun AdvancedToggleRow(
  expanded: Boolean,
  onToggle: () -> Unit,
  summary: String? = null,
) {
  val colorScheme = MaterialTheme.colorScheme
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onToggle)
      .padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = "Lanjutan",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = colorScheme.onSurface,
      )
      if (!expanded && !summary.isNullOrBlank()) {
        Text(
          text = summary,
          style = MaterialTheme.typography.bodySmall,
          color = colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    Icon(
      imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
      contentDescription = if (expanded) "Tutup Lanjutan" else "Buka Lanjutan",
      tint = colorScheme.onSurfaceVariant,
      modifier = Modifier.size(22.dp),
    )
  }
}

@Composable
private fun InstalledModelRowCard(
  model: AiInstalledModel,
  isSelected: Boolean,
  onSelect: () -> Unit,
  onDelete: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  Surface(
    color = if (isSelected) colorScheme.primaryContainer.copy(alpha = 0.5f) else colorScheme.surface,
    border = BorderStroke(1.dp, if (isSelected) colorScheme.primary else colorScheme.outline.copy(alpha = 0.25f)),
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = model.displayName,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${model.fileName} • ${model.sizeBytes / (1024 * 1024)} MB",
          style = MaterialTheme.typography.labelSmall,
          fontFamily = JetBrainsMonoFontFamily,
          color = colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      FilledTonalButton(onClick = onSelect, contentPadding = CompactButtonPadding) {
        Text(if (isSelected) "Dipilih" else "Pilih", maxLines = 1)
      }
      IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Hapus Model", tint = colorScheme.error)
      }
    }
  }
}

@Composable
private fun CatalogModelRowCard(
  spec: AiLocalModelSpec,
  deviceRamMb: Long,
  isInstalled: Boolean,
  isSelected: Boolean,
  isDownloadingThis: Boolean,
  isAnyDownloadActive: Boolean,
  onDownload: () -> Unit,
  onUseInstalled: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val fit = spec.evaluateRamFit(deviceRamMb)
  val fitLabel = when (fit) {
    AiRamFit.RECOMMENDED -> "Cocok RAM"
    AiRamFit.COMPATIBLE -> "Kompatibel"
    AiRamFit.HEAVY -> "Butuh RAM Besar"
  }
  val fitColor = when (fit) {
    AiRamFit.RECOMMENDED -> colorScheme.primary
    AiRamFit.COMPATIBLE -> colorScheme.secondary
    AiRamFit.HEAVY -> colorScheme.error
  }

  Card(
    colors = CardDefaults.cardColors(containerColor = colorScheme.surface.copy(alpha = 0.94f)),
    border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.25f)),
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = spec.displayName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${spec.paramsLabel} • ~${spec.approxSizeMb} MB • Min RAM ${spec.minRamMb / 1024} GB",
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurfaceVariant,
          )
        }
        Surface(
          color = fitColor.copy(alpha = 0.16f),
          shape = RoundedCornerShape(8.dp),
        ) {
          Text(
            text = fitLabel,
            style = MaterialTheme.typography.labelSmall,
            color = fitColor,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }

      Text(
        text = spec.summary,
        style = MaterialTheme.typography.bodySmall,
        color = colorScheme.onSurfaceVariant,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = spec.highlight,
          style = MaterialTheme.typography.labelSmall,
          color = colorScheme.primary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        when {
          isInstalled -> {
            Button(
              onClick = onUseInstalled,
              colors = if (isSelected) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors(),
              contentPadding = CompactButtonPadding,
            ) {
              Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text(if (isSelected) "Terpilih" else "Gunakan", maxLines = 1)
            }
          }
          else -> {
            FilledTonalButton(
              onClick = onDownload,
              enabled = !isAnyDownloadActive,
              contentPadding = CompactButtonPadding,
            ) {
              Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text(if (isDownloadingThis) "Mengunduh…" else "Unduh", maxLines = 1)
            }
          }
        }
      }
    }
  }
}
