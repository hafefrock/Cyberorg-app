package io.github.hafefrock.mcpbase.ui.ai

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hafefrock.mcpbase.ai.AiAgentController
import io.github.hafefrock.mcpbase.ai.AiAttachment
import io.github.hafefrock.mcpbase.ai.AiChatThread
import io.github.hafefrock.mcpbase.ai.AiEngineMode
import io.github.hafefrock.mcpbase.ai.AiMessage
import io.github.hafefrock.mcpbase.ai.AiMessageRole
import io.github.hafefrock.mcpbase.ai.AiPendingToolApproval
import io.github.hafefrock.mcpbase.ai.AiProviderPreset
import io.github.hafefrock.mcpbase.ai.AiSandboxFile
import io.github.hafefrock.mcpbase.ai.AiSandboxFilesController
import io.github.hafefrock.mcpbase.ai.AiSandboxFilesState
import io.github.hafefrock.mcpbase.ai.AiHistoryRequest
import io.github.hafefrock.mcpbase.ai.AiSharedDraft
import io.github.hafefrock.mcpbase.ai.AiUiState
import io.github.hafefrock.mcpbase.ai.DiffLineType
import io.github.hafefrock.mcpbase.ai.FileChangePreview
import io.github.hafefrock.mcpbase.ai.formatSandboxFileSize
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.CyberShapes
import io.github.hafefrock.mcpbase.ui.theme.JetBrainsMonoFontFamily
import io.github.hafefrock.mcpbase.ui.theme.themeAtmosphereBackground
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiWorkspaceScreen(
  controller: AiAgentController,
  selectedTheme: AppTheme,
  contentWindowInsets: WindowInsets = WindowInsets(0, 0, 0, 0),
  onBack: () -> Unit = {},
  onOpenMenu: (() -> Unit)? = null,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val streamingText by controller.streamingText.collectAsStateWithLifecycle()
  val clipboardManager = LocalClipboardManager.current
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val listState = rememberLazyListState()

  var promptInput by rememberSaveable { mutableStateOf("") }
  var showThreadsSheet by rememberSaveable { mutableStateOf(false) }
  var showMenu by remember { mutableStateOf(false) }
  var showEngineMenu by remember { mutableStateOf(false) }

  // Teks dari menu "Bagikan" Android masuk ke kolom chat, tidak langsung dikirim.
  val sharedDraft by AiSharedDraft.pending.collectAsStateWithLifecycle()
  LaunchedEffect(sharedDraft) {
    if (sharedDraft != null) {
      AiSharedDraft.take()?.let { promptInput = AiSharedDraft.merge(promptInput, it) }
    }
  }

  val historyRequested by AiHistoryRequest.pending.collectAsStateWithLifecycle()
  LaunchedEffect(historyRequested) {
    if (historyRequested) {
      showThreadsSheet = true
      AiHistoryRequest.consume()
    }
  }

  // Pemilih lampiran (gambar atau file teks/kode). Hasilnya disalin ke folder privat oleh controller.
  val attachPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      controller.addAttachment(uri)
    }
  }

  // "Simpan" pada blok kode: pengguna memilih lokasi lewat pemilih berkas sistem, lalu kode ditulis ke sana.
  // Sengaja remember biasa (bukan rememberSaveable): kode bisa besar dan tidak boleh membebani Bundle.
  var pendingSaveText by remember { mutableStateOf<String?>(null) }
  val saveFileLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
  ) { uri ->
    val text = pendingSaveText
    pendingSaveText = null
    if (uri != null && text != null) {
      controller.saveTextToUri(uri, text)
    }
  }
  val onSaveCode: (String, String) -> Unit = { language, code ->
    pendingSaveText = code
    saveFileLauncher.launch(suggestedCodeFileName(language))
  }

  // "Berkas sandbox": pengguna memilih lokasi simpan lewat pemilih berkas sistem, lalu berkas diunduh
  // langsung ke sana (tidak lewat memori).
  val appContext = LocalContext.current.applicationContext
  val sandboxController = remember(controller) { AiSandboxFilesController(appContext, scope) }
  val sandboxDialogState by sandboxController.state.collectAsStateWithLifecycle()
  LaunchedEffect(sandboxController) {
    sandboxController.messages.collect { snackbarHostState.showSnackbar(it) }
  }
  var pendingSandboxFile by remember { mutableStateOf<AiSandboxFile?>(null) }
  val saveSandboxFileLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
  ) { uri ->
    val file = pendingSandboxFile
    pendingSandboxFile = null
    if (uri != null && file != null) {
      sandboxController.save(file, uri)
    }
  }
  val sandboxDialog = sandboxDialogState
  if (sandboxDialog != null) {
    AiSandboxFilesDialog(
      state = sandboxDialog,
      onClose = { sandboxController.close() },
      onRefresh = { sandboxController.refresh() },
      onSave = { file ->
        pendingSandboxFile = file
        saveSandboxFileLauncher.launch(file.name)
      },
    )
  }

  val activeMessages = uiState.activeThread?.messages.orEmpty()

  LaunchedEffect(activeMessages.size) {
    if (activeMessages.isNotEmpty()) {
      listState.animateScrollToItem(activeMessages.size - 1)
    }
  }

  LaunchedEffect(uiState.statusBanner) {
    val msg = uiState.statusBanner
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg)
      controller.dismissStatusBanner()
    }
  }

  // Layar AI baru dibuat saat tabnya dibuka. Untuk mesin lokal, nyalakan llama-server sekarang
  // supaya model sudah dimuat sebelum pesan pertama dikirim.
  LaunchedEffect(uiState.config.engineMode) {
    controller.warmUpLocalServerIfNeeded()
  }

  // Gelembung jawaban yang sedang ditulis model muncul di bawah pesan terakhir; tampilkan saat mulai.
  LaunchedEffect(streamingText.isNotBlank()) {
    if (streamingText.isNotBlank()) {
      listState.scrollToItem(activeMessages.size)
    }
  }

  val colorScheme = MaterialTheme.colorScheme
  Scaffold(
    containerColor = colorScheme.background,
    contentWindowInsets = contentWindowInsets,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
  ) { innerPadding ->
    // Tinggi yang tersedia sudah dikurangi keyboard: TermuxActivity memakai adjustResize, jadi
    // jendela mengecil sendiri saat keyboard muncul. imePadding() dihapus supaya tinggi keyboard
    // tidak terhitung dua kali (itu yang membuat area chat hilang).
    BoxWithConstraints(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .themeAtmosphereBackground(
          theme = selectedTheme,
          colorScheme = colorScheme,
          activeBoost = uiState.isGenerating || uiState.localServerStatus.isRunning,
        ),
      contentAlignment = Alignment.TopCenter,
    ) {
      // Layar pendek (biasanya saat keyboard terbuka): header dan kolom input dibuat ringkas
      // agar area pesan tetap terlihat.
      val compact = maxHeight < 500.dp

      // Saat ukuran berubah (keyboard muncul/hilang) tampilkan lagi pesan terbaru.
      LaunchedEffect(maxHeight) {
        if (activeMessages.isNotEmpty()) {
          listState.scrollToItem(activeMessages.size - 1)
        }
      }

      Column(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 600.dp),
      ) {
        // Header ringkas: kembali, nama engine (ketuk untuk ganti Cloud/Lokal), obrolan baru, menu.
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = if (compact) 0.dp else 4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onOpenMenu ?: onBack,
            modifier = Modifier.testTag("ai_back_button"),
          ) {
            Icon(
              imageVector =
                if (onOpenMenu != null) Icons.Rounded.Menu else Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = if (onOpenMenu != null) "Buka menu" else "Kembali",
              tint = colorScheme.onSurface,
            )
          }

          val engineReady = if (uiState.config.engineMode == AiEngineMode.CLOUD) {
            uiState.hasActiveCloudApiKey()
          } else {
            uiState.localServerStatus.isRunning || uiState.config.localSelectedModelPath.isNotBlank()
          }
          Box(modifier = Modifier.weight(1f)) {
            Row(
              modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .clickable { showEngineMenu = true }
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .testTag("ai_engine_pill"),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Box(
                modifier = Modifier
                  .size(8.dp)
                  .clip(CircleShape)
                  .background(if (engineReady) colorScheme.primary else colorScheme.error),
              )
              Text(
                text = uiState.activeEngineBadge(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
              )
              Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
              )
            }
            DropdownMenu(expanded = showEngineMenu, onDismissRequest = { showEngineMenu = false }) {
              DropdownMenuItem(
                text = { Text("Cloud · internet + API Key") },
                trailingIcon = {
                  if (uiState.config.engineMode == AiEngineMode.CLOUD) {
                    Icon(Icons.Rounded.Check, contentDescription = null)
                  }
                },
                onClick = {
                  showEngineMenu = false
                  controller.setEngineMode(AiEngineMode.CLOUD)
                },
                modifier = Modifier.testTag("ai_engine_cloud"),
              )
              DropdownMenuItem(
                text = { Text("Lokal · offline di HP") },
                trailingIcon = {
                  if (uiState.config.engineMode == AiEngineMode.LOCAL) {
                    Icon(Icons.Rounded.Check, contentDescription = null)
                  }
                },
                onClick = {
                  showEngineMenu = false
                  controller.setEngineMode(AiEngineMode.LOCAL)
                },
                modifier = Modifier.testTag("ai_engine_local"),
              )
              HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.45f))
              Text(
                text = "Mode cloud",
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
              )
              // Cepat = Gemini biasa yang langsung menjawab; Agen = Antigravity yang menyiapkan sandbox dan
              // menjalankan langkah-langkah dulu, jadi jauh lebih lama (menit) untuk pertanyaan sederhana.
              DropdownMenuItem(
                text = { Text("Cepat · Gemini, langsung menjawab") },
                trailingIcon = {
                  if (uiState.config.engineMode == AiEngineMode.CLOUD &&
                    uiState.config.cloudPreset == AiProviderPreset.GEMINI
                  ) {
                    Icon(Icons.Rounded.Check, contentDescription = null)
                  }
                },
                onClick = {
                  showEngineMenu = false
                  controller.setEngineMode(AiEngineMode.CLOUD)
                  controller.selectCloudPreset(AiProviderPreset.GEMINI)
                },
                modifier = Modifier.testTag("ai_engine_fast"),
              )
              DropdownMenuItem(
                text = { Text("Agen · Antigravity, sandbox (lebih lama)") },
                trailingIcon = {
                  if (uiState.config.engineMode == AiEngineMode.CLOUD &&
                    uiState.config.cloudPreset == AiProviderPreset.ANTIGRAVITY
                  ) {
                    Icon(Icons.Rounded.Check, contentDescription = null)
                  }
                },
                onClick = {
                  showEngineMenu = false
                  controller.setEngineMode(AiEngineMode.CLOUD)
                  controller.selectCloudPreset(AiProviderPreset.ANTIGRAVITY)
                },
                modifier = Modifier.testTag("ai_engine_agent"),
              )
            }
          }

          IconButton(
            onClick = { controller.createNewThread() },
            modifier = Modifier.testTag("ai_new_thread_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.AddComment,
              contentDescription = "Obrolan AI Baru",
              tint = colorScheme.onSurface,
            )
          }

          Box {
            IconButton(
              onClick = { showMenu = true },
              modifier = Modifier.testTag("ai_more_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "Menu lainnya",
                tint = colorScheme.onSurface,
              )
            }
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
              DropdownMenuItem(
                text = { Text("Riwayat Sesi") },
                leadingIcon = { Icon(Icons.Rounded.Forum, contentDescription = null) },
                onClick = {
                  showMenu = false
                  showThreadsSheet = true
                },
                modifier = Modifier.testTag("ai_threads_button"),
              )
              DropdownMenuItem(
                text = { Text("AI Mengambang") },
                leadingIcon = { Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = null) },
                onClick = {
                  showMenu = false
                  controller.openFloatingOverlay()
                },
                modifier = Modifier.testTag("ai_floating_button"),
              )
              DropdownMenuItem(
                text = { Text("Pengaturan AI") },
                leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                onClick = {
                  showMenu = false
                  controller.openAiSettings()
                },
                modifier = Modifier.testTag("ai_settings_button"),
              )
              if (uiState.config.engineMode == AiEngineMode.CLOUD &&
                uiState.config.cloudPreset == AiProviderPreset.ANTIGRAVITY &&
                uiState.activeThread?.antigravityEnvId.orEmpty().isNotBlank()
              ) {
                DropdownMenuItem(
                  text = { Text("Berkas Sandbox") },
                  leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                  onClick = {
                    showMenu = false
                    sandboxController.open(uiState.activeThread?.antigravityEnvId.orEmpty())
                  },
                  modifier = Modifier.testTag("ai_sandbox_files_button"),
                )
              }
              HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.45f))
              Text(
                text = when {
                  uiState.config.engineMode == AiEngineMode.LOCAL -> "Mode lokal ringan · tanpa tool MCP"
                  uiState.config.mcpToolsEnabled -> "MCP aktif · ${uiState.activeToolCount} tool"
                  else -> "Mode chat murni"
                },
                style = MaterialTheme.typography.labelMedium,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              )
            }
          }
        }

        // Active Progress Bar
        AnimatedVisibility(visible = uiState.isGenerating) {
          Column(modifier = Modifier.fillMaxWidth()) {
            LinearProgressIndicator(
              modifier = Modifier.fillMaxWidth(),
              color = colorScheme.primary,
            )
            if (uiState.generationStatusText.isNotBlank()) {
              Text(
                text = uiState.generationStatusText,
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
              )
            }
          }
        }

        // Main Conversation Area
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        ) {
          if (activeMessages.isEmpty()) {
            AiEmptyWorkspaceView(
              uiState = uiState,
              selectedTheme = selectedTheme,
              onOpenSettings = { controller.openAiSettings() },
              onSelectStarter = { starter ->
                promptInput = starter
              },
              onAnalyzeTerminal = { controller.analyzeTerminalError() },
            )
          } else {
            LazyColumn(
              state = listState,
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
              verticalArrangement = Arrangement.spacedBy(16.dp),
              modifier = Modifier.fillMaxSize(),
            ) {
              items(activeMessages, key = { it.id }) { msg ->
                AiMessageBubble(
                  message = msg,
                  onCopyText = { textToCopy ->
                    clipboardManager.setText(AnnotatedString(textToCopy))
                    scope.launch { snackbarHostState.showSnackbar("Disalin ke papan klip") }
                  },
                  onRunShellCode = { code ->
                    controller.runShellCodeInTerminal(code)
                  },
                  onSaveCode = onSaveCode,
                )
              }
              if (uiState.isGenerating && streamingText.isNotBlank()) {
                item(key = "ai_streaming_message") {
                  AiMessageBubble(
                    message = AiMessage(
                      id = "ai_streaming_message",
                      role = AiMessageRole.ASSISTANT,
                      text = streamingText,
                      timestampMs = 0L,
                    ),
                    onCopyText = { textToCopy ->
                      clipboardManager.setText(AnnotatedString(textToCopy))
                      scope.launch { snackbarHostState.showSnackbar("Disalin ke papan klip") }
                    },
                    onRunShellCode = { code ->
                      controller.runShellCodeInTerminal(code)
                    },
                    onSaveCode = onSaveCode,
                  )
                }
              }
            }
          }
        }

        // Inline MCP Tool Approval Gate
        uiState.pendingToolApproval?.let { pending ->
          AiToolApprovalCard(
            pending = pending,
            onApprove = { controller.approveToolCall(true) },
            onReject = { controller.approveToolCall(false) },
          )
        }

        // Lampiran yang menunggu dikirim (bisa dihapus satu per satu sebelum kirim).
        if (uiState.pendingAttachments.isNotEmpty()) {
          AiPendingAttachmentsRow(
            attachments = uiState.pendingAttachments,
            onRemove = { controller.removePendingAttachment(it) },
          )
        }

        // Kolom input: tanpa panel dan garis pemisah, menyatu dengan latar layar chat.
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = if (compact) 6.dp else 10.dp),
          verticalAlignment = Alignment.Bottom,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = promptInput,
            onValueChange = { promptInput = it },
            placeholder = {
              Text(
                text = "Tanya Cyberorg AI…",
                style = MaterialTheme.typography.bodyLarge,
              )
            },
            leadingIcon = {
              Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
              )
            },
            trailingIcon = {
              Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                  onClick = { controller.analyzeTerminalError() },
                  enabled = !uiState.isGenerating,
                  modifier = Modifier.testTag("ai_terminal_analyze_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.BugReport,
                    contentDescription = "Analisis error terminal",
                    modifier = Modifier.size(20.dp),
                  )
                }
                IconButton(
                  onClick = { attachPickerLauncher.launch(arrayOf("*/*")) },
                  modifier = Modifier.testTag("ai_attach_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.AttachFile,
                    contentDescription = "Lampirkan file atau gambar",
                    modifier = Modifier.size(20.dp),
                  )
                }
              }
            },
            maxLines = 5,
            shape = RoundedCornerShape(28.dp),
            colors = OutlinedTextFieldDefaults.colors(
              focusedContainerColor = colorScheme.surface.copy(alpha = 0.92f),
              unfocusedContainerColor = colorScheme.surface.copy(alpha = 0.92f),
              focusedBorderColor = colorScheme.primary.copy(alpha = 0.7f),
              unfocusedBorderColor = colorScheme.outline.copy(alpha = 0.35f),
              focusedPlaceholderColor = colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
              unfocusedPlaceholderColor = colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
              focusedLeadingIconColor = colorScheme.primary,
              unfocusedLeadingIconColor = colorScheme.primary.copy(alpha = 0.75f),
            ),
            modifier = Modifier
              .weight(1f)
              .testTag("ai_prompt_input"),
          )

          if (uiState.isGenerating) {
            FilledTonalButton(
              onClick = { controller.stopGeneration() },
              shape = CircleShape,
              contentPadding = PaddingValues(0.dp),
              colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = colorScheme.errorContainer,
                contentColor = colorScheme.onErrorContainer,
              ),
              modifier = Modifier
                .size(56.dp)
                .testTag("ai_stop_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Stop,
                contentDescription = "Hentikan",
              )
            }
          } else {
            Button(
              onClick = {
                val text = promptInput
                promptInput = ""
                controller.sendMessage(text)
              },
              enabled = promptInput.isNotBlank() || uiState.pendingAttachments.isNotEmpty(),
              shape = CircleShape,
              contentPadding = PaddingValues(0.dp),
              modifier = Modifier
                .size(56.dp)
                .testTag("ai_send_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.Send,
                contentDescription = "Kirim Prompt",
              )
            }
          }
        }
      }
    }
  }

  if (showThreadsSheet) {
    ModalBottomSheet(onDismissRequest = { showThreadsSheet = false }) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Riwayat Sesi AI",
            style = MaterialTheme.typography.titleLarge,
          )
          FilledTonalButton(
            onClick = {
              controller.createNewThread()
              showThreadsSheet = false
            },
          ) {
            Icon(Icons.Rounded.AddComment, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Sesi Baru")
          }
        }

        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .height(340.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(uiState.threads, key = { it.id }) { thread ->
            AiThreadRow(
              thread = thread,
              isActive = thread.id == uiState.activeThreadId,
              onSelect = {
                controller.selectThread(thread.id)
                showThreadsSheet = false
              },
              onDelete = { controller.deleteThread(thread.id) },
            )
          }
        }
        Spacer(Modifier.height(12.dp))
      }
    }
  }
}

/** Daftar berkas hasil kerja agen di sandbox; ketuk ikon simpan untuk mengunduhnya ke HP. */
@Composable
private fun AiSandboxFilesDialog(
  state: AiSandboxFilesState,
  onClose: () -> Unit,
  onRefresh: () -> Unit,
  onSave: (AiSandboxFile) -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val error = state.error
  AlertDialog(
    onDismissRequest = onClose,
    title = { Text("Berkas sandbox") },
    text = {
      Column(modifier = Modifier.fillMaxWidth()) {
        when {
          state.isLoading -> {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
              Text("Memuat daftar berkas…", style = MaterialTheme.typography.bodyMedium)
            }
          }
          error != null -> {
            Text(error, style = MaterialTheme.typography.bodyMedium, color = colorScheme.error)
          }
          state.files.isEmpty() -> {
            Text(
              "Belum ada berkas di sandbox. Minta agen membuat berkas (misalnya \"simpan hasilnya ke file\"), lalu muat ulang.",
              style = MaterialTheme.typography.bodyMedium,
              color = colorScheme.onSurfaceVariant,
            )
          }
          else -> {
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
              items(state.files, key = { it.path }) { file ->
                AiSandboxFileRow(
                  file = file,
                  isSaving = state.savingPath == file.path,
                  saveEnabled = state.savingPath == null,
                  onSave = { onSave(file) },
                )
              }
              if (state.omitted > 0) {
                item(key = "ai_sandbox_omitted") {
                  Text(
                    "…dan ${state.omitted} berkas lain tidak ditampilkan.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                  )
                }
              }
            }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = onClose) { Text("Tutup") } },
    dismissButton = {
      TextButton(onClick = onRefresh, enabled = !state.isLoading) {
        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Muat ulang")
      }
    },
  )
}

@Composable
private fun AiSandboxFileRow(
  file: AiSandboxFile,
  isSaving: Boolean,
  saveEnabled: Boolean,
  onSave: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val folder = file.path.substringBeforeLast('/', missingDelimiterValue = "")
  val detail = if (folder.isEmpty()) {
    formatSandboxFileSize(file.sizeBytes)
  } else {
    "${formatSandboxFileSize(file.sizeBytes)} · $folder"
  }
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Icon(
      imageVector = Icons.Rounded.Description,
      contentDescription = null,
      tint = colorScheme.onSurfaceVariant,
      modifier = Modifier.size(20.dp),
    )
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = file.name,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = detail,
        style = MaterialTheme.typography.labelSmall,
        color = colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    if (isSaving) {
      CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
    } else {
      IconButton(onClick = onSave, enabled = saveEnabled) {
        Icon(Icons.Rounded.Save, contentDescription = "Simpan ${file.name} ke HP")
      }
    }
  }
}

@Composable
private fun AiEmptyWorkspaceView(
  uiState: AiUiState,
  selectedTheme: AppTheme,
  onOpenSettings: () -> Unit,
  onSelectStarter: (String) -> Unit,
  onAnalyzeTerminal: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val cardShape = CyberShapes.card(selectedTheme)
  val needsSetup =
    (uiState.config.engineMode == AiEngineMode.CLOUD && !uiState.hasActiveCloudApiKey()) ||
      (uiState.config.engineMode == AiEngineMode.LOCAL && uiState.config.localSelectedModelPath.isBlank())

  val starters = listOf(
    "Buat tombol widget di layar utama" to "Buatkan skrip widget di ~/.shortcuts untuk memperbarui paket Termux, lalu jelaskan cara memasang widgetnya.",
    "Cek RAM & penyimpanan lewat MCP" to "Cek info perangkat (RAM, baterai, penyimpanan) lewat tool MCP lalu beri saran model lokal.",
    "Buat skrip webserver Python di ~/" to "Buatkan skrip Python webserver HTTP sederhana di ~/ dan jelaskan cara menjalankannya.",
    "Periksa berkas di folder kerja" to "Periksa daftar file di folder kerja menggunakan tool MCP files.",
  )

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 24.dp, vertical = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Column(
      modifier = Modifier
        .widthIn(max = 420.dp)
        .fillMaxWidth(),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      if (needsSetup) {
        Surface(
          color = colorScheme.surfaceVariant.copy(alpha = 0.8f),
          shape = cardShape,
          border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.45f)),
          modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .clickable(onClick = onOpenSettings),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = if (uiState.config.engineMode == AiEngineMode.CLOUD) {
                "Belum ada API Key · Atur"
              } else {
                "Belum ada model lokal · Atur"
              },
              style = MaterialTheme.typography.bodySmall,
              color = colorScheme.onSurface,
              modifier = Modifier.weight(1f),
            )
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
              contentDescription = null,
              tint = colorScheme.primary,
            )
          }
        }
        Spacer(Modifier.height(20.dp))
      }

      Surface(
        color = colorScheme.primaryContainer,
        shape = CircleShape,
        modifier = Modifier.size(48.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = colorScheme.onPrimaryContainer,
          )
        }
      }
      Spacer(Modifier.height(16.dp))
      Text(
        text = "Ada yang bisa dibantu?",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        color = colorScheme.onSurface,
        textAlign = TextAlign.Center,
      )
      Spacer(Modifier.height(20.dp))

      Surface(
        color = colorScheme.primaryContainer.copy(alpha = 0.55f),
        shape = cardShape,
        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 44.dp)
          .clip(cardShape)
          .clickable(onClick = onAnalyzeTerminal)
          .testTag("ai_terminal_analyze_card"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.BugReport,
            contentDescription = null,
            tint = colorScheme.primary,
            modifier = Modifier.size(20.dp),
          )
          Text(
            text = "Analisis error di terminal",
            style = MaterialTheme.typography.bodyMedium,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      Spacer(Modifier.height(8.dp))

      starters.forEach { (shortTitle, fullPrompt) ->
        Surface(
          color = colorScheme.surface.copy(alpha = 0.7f),
          shape = cardShape,
          border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.35f)),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(cardShape)
            .clickable { onSelectStarter(fullPrompt) },
        ) {
          Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart,
          ) {
            Text(
              text = shortTitle,
              style = MaterialTheme.typography.bodyMedium,
              color = colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Spacer(Modifier.height(8.dp))
      }
    }
  }
}

@Composable
private fun AiMessageBubble(
  message: AiMessage,
  onCopyText: (String) -> Unit,
  onRunShellCode: (String) -> Unit,
  onSaveCode: (String, String) -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val isUser = message.role == AiMessageRole.USER

  if (isUser) {
    // Pesan pengguna: gelembung di kanan, tanpa label.
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
      Surface(
        color = colorScheme.primaryContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.widthIn(max = 480.dp),
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          message.attachments.forEach { attachment ->
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = if (attachment.isImage) Icons.Rounded.Image else Icons.Rounded.Description,
                contentDescription = null,
                tint = colorScheme.onPrimaryContainer,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = attachment.name,
                style = MaterialTheme.typography.labelMedium,
                color = colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          AiMessageBlocks(
            message = message,
            isUser = true,
            onCopyText = onCopyText,
            onRunShellCode = onRunShellCode,
            onSaveCode = onSaveCode,
          )
        }
      }
    }
  } else {
    // Jawaban AI: teks polos selebar layar tanpa kartu dan label, seperti aplikasi AI umumnya.
    Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      AiToolTraceSummary(message = message)

      if (message.isError) {
        Surface(
          color = colorScheme.errorContainer,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            AiMessageBlocks(
              message = message,
              isUser = false,
              onCopyText = onCopyText,
              onRunShellCode = onRunShellCode,
              onSaveCode = onSaveCode,
            )
          }
        }
      } else {
        AiMessageBlocks(
          message = message,
          isUser = false,
          onCopyText = onCopyText,
          onRunShellCode = onRunShellCode,
          onSaveCode = onSaveCode,
        )
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        IconButton(
          onClick = { onCopyText(message.text) },
          modifier = Modifier.size(32.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.ContentCopy,
            contentDescription = "Salin Pesan",
            modifier = Modifier.size(16.dp),
            tint = colorScheme.onSurfaceVariant,
          )
        }
        if (message.engineLabel.isNotBlank()) {
          Text(
            text = message.engineLabel,
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

// Langkah yang dikerjakan agen (tool MCP di HP, kode di sandbox, pencarian web, dll.) dilipat jadi satu
// baris "Menjalankan N langkah"; ketuk untuk melihat judul, argumen, dan hasil tiap langkah.
@Composable
private fun AiToolTraceSummary(message: AiMessage) {
  if (message.toolTraces.isNotEmpty()) {
    val colorScheme = MaterialTheme.colorScheme
    var expanded by remember(message.id) { mutableStateOf(false) }
    val hasError = message.toolTraces.any { it.isError }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        modifier = Modifier
          .clip(RoundedCornerShape(12.dp))
          .clickable { expanded = !expanded }
          .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Build,
          contentDescription = null,
          tint = if (hasError) colorScheme.error else colorScheme.onSurfaceVariant,
          modifier = Modifier.size(14.dp),
        )
        Text(
          text = if (hasError) {
            "Menjalankan ${message.toolTraces.size} langkah · ada error"
          } else {
            "Menjalankan ${message.toolTraces.size} langkah"
          },
          style = MaterialTheme.typography.labelMedium,
          color = colorScheme.onSurfaceVariant,
        )
        Icon(
          imageVector = if (expanded) {
            Icons.Rounded.KeyboardArrowDown
          } else {
            Icons.AutoMirrored.Rounded.KeyboardArrowRight
          },
          contentDescription = null,
          tint = colorScheme.onSurfaceVariant,
          modifier = Modifier.size(16.dp),
        )
      }

      AnimatedVisibility(visible = expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          message.toolTraces.forEach { trace ->
            Surface(
              color = colorScheme.surfaceVariant,
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = if (trace.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                  contentDescription = null,
                  tint = if (trace.isError) colorScheme.error else colorScheme.primary,
                  modifier = Modifier
                    .padding(top = 2.dp)
                    .size(14.dp),
                )
                Column(
                  modifier = Modifier.weight(1f),
                  verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                  Text(
                    text = trace.toolName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                  if (trace.argumentsSummary.isNotBlank()) {
                    Text(
                      text = trace.argumentsSummary,
                      style = MaterialTheme.typography.labelSmall,
                      fontFamily = JetBrainsMonoFontFamily,
                      color = colorScheme.onSurfaceVariant,
                      maxLines = 3,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  if (trace.outputSummary.isNotBlank()) {
                    Text(
                      text = trace.outputSummary,
                      style = MaterialTheme.typography.labelSmall,
                      fontFamily = JetBrainsMonoFontFamily,
                      color = if (trace.isError) colorScheme.error else colorScheme.onSurfaceVariant,
                      maxLines = 4,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

// Isi pesan: teks biasa dan blok kode. Dipakai oleh gelembung pengguna dan jawaban AI.
@Composable
private fun AiMessageBlocks(
  message: AiMessage,
  isUser: Boolean,
  onCopyText: (String) -> Unit,
  onRunShellCode: (String) -> Unit,
  onSaveCode: (String, String) -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val blocks = remember(message.text) { parseMarkdownCodeBlocks(message.text) }
  blocks.forEach { block ->
    when (block) {
      is ParsedBlock.Text -> {
        if (block.content.isNotBlank()) {
          Text(
            text = block.content,
            style = MaterialTheme.typography.bodyMedium,
            color = when {
              message.isError -> colorScheme.onErrorContainer
              isUser -> colorScheme.onPrimaryContainer
              else -> colorScheme.onSurface
            },
          )
        }
      }
      is ParsedBlock.Code -> {
        Surface(
          color = colorScheme.background,
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.5f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .background(colorScheme.surfaceVariant.copy(alpha = 0.6f))
                .padding(horizontal = 10.dp, vertical = 2.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = block.language.ifBlank { "code" },
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFontFamily,
                color = colorScheme.primary,
              )
              Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                IconButton(
                  onClick = { onCopyText(block.code) },
                  modifier = Modifier.size(28.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Salin Kode",
                    modifier = Modifier.size(14.dp),
                    tint = colorScheme.onSurface,
                  )
                }
                IconButton(
                  onClick = { onSaveCode(block.language, block.code) },
                  modifier = Modifier.size(28.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Save,
                    contentDescription = "Simpan sebagai file",
                    modifier = Modifier.size(14.dp),
                    tint = colorScheme.onSurface,
                  )
                }
                if (isRunnableShellBlock(block.language, block.code)) {
                  FilledTonalButton(
                    onClick = { onRunShellCode(block.code) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(26.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Terminal,
                      contentDescription = null,
                      modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Jalankan", style = MaterialTheme.typography.labelSmall)
                  }
                }
              }
            }
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(10.dp),
            ) {
              Text(
                text = block.code,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = JetBrainsMonoFontFamily,
                color = colorScheme.onBackground,
              )
            }
          }
        }
      }
    }
  }
}

// Lampiran yang sudah dipilih tetapi belum dikirim: satu chip per berkas dengan tombol hapus.
@Composable
private fun AiPendingAttachmentsRow(
  attachments: List<AiAttachment>,
  onRemove: (AiAttachment) -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState())
      .padding(horizontal = 12.dp, vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    attachments.forEach { attachment ->
      Surface(
        color = colorScheme.secondaryContainer,
        shape = RoundedCornerShape(16.dp),
      ) {
        Row(
          modifier = Modifier.padding(start = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = if (attachment.isImage) Icons.Rounded.Image else Icons.Rounded.Description,
            contentDescription = null,
            tint = colorScheme.onSecondaryContainer,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = attachment.name,
            style = MaterialTheme.typography.labelMedium,
            color = colorScheme.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 180.dp),
          )
          IconButton(
            onClick = { onRemove(attachment) },
            modifier = Modifier.size(32.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = "Hapus lampiran",
              tint = colorScheme.onSecondaryContainer,
              modifier = Modifier.size(14.dp),
            )
          }
        }
      }
    }
  }
}

// Nama berkas yang disarankan saat menyimpan blok kode; ekstensi diambil dari bahasa pada pagar kode.
private fun suggestedCodeFileName(language: String): String {
  val key = language.trim().substringBefore(' ').lowercase()
  val extension = when (key) {
    "python", "python3", "py" -> "py"
    "bash", "sh", "shell", "zsh", "termux", "console", "terminal" -> "sh"
    "json" -> "json"
    "kotlin", "kt" -> "kt"
    "java" -> "java"
    "javascript", "js", "node" -> "js"
    "typescript", "ts" -> "ts"
    "html" -> "html"
    "css" -> "css"
    "csv" -> "csv"
    "xml" -> "xml"
    "yaml", "yml" -> "yml"
    "markdown", "md" -> "md"
    "sql" -> "sql"
    "c" -> "c"
    "cpp", "c++" -> "cpp"
    else -> "txt"
  }
  return "kode.$extension"
}

@Composable
private fun AiToolApprovalCard(
  pending: AiPendingToolApproval,
  onApprove: () -> Unit,
  onReject: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  Card(
    colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
    border = BorderStroke(1.dp, colorScheme.primary),
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 12.dp, vertical = 6.dp)
      .testTag("ai_tool_approval_card"),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(Icons.Rounded.Security, contentDescription = null, tint = colorScheme.primary)
        Text(
          text = "Izin Eksekusi Tool MCP",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
      }
      Text(
        text = pending.toolName,
        style = MaterialTheme.typography.labelLarge,
        fontFamily = JetBrainsMonoFontFamily,
        color = colorScheme.primary,
      )
      val fileChange = pending.fileChange
      if (fileChange != null) {
        AiFileChangeView(fileChange)
      } else {
        // Argumen ditampilkan utuh (bisa digulir) supaya perintah yang disetujui tidak tersembunyi.
        Column(modifier = Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
          Text(
            text = pending.argumentsJson,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = JetBrainsMonoFontFamily,
          )
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = onReject,
          modifier = Modifier
            .weight(1f)
            .testTag("ai_tool_reject_button"),
        ) {
          Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(4.dp))
          Text("Tolak")
        }
        Button(
          onClick = onApprove,
          modifier = Modifier
            .weight(1f)
            .testTag("ai_tool_approve_button"),
        ) {
          Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(4.dp))
          Text("Izinkan")
        }
      }
    }
  }
}

/** Pratinjau diff berkas di kartu izin: hijau = ditambah, merah = dihapus. Tingginya dibatasi. */
@Composable
private fun AiFileChangeView(change: FileChangePreview) {
  val colorScheme = MaterialTheme.colorScheme
  val addedColor = Color(0xFF2E9E4F)
  val removedColor = Color(0xFFD64545)
  Column(
    modifier = Modifier.fillMaxWidth().testTag("ai_tool_file_diff"),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Text(
      text = change.path,
      style = MaterialTheme.typography.bodySmall,
      fontFamily = JetBrainsMonoFontFamily,
      fontWeight = FontWeight.Bold,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = "+${change.added}  −${change.removed} baris",
      style = MaterialTheme.typography.labelMedium,
      color = colorScheme.onSurfaceVariant,
    )
    if (change.note.isNotEmpty()) {
      Text(
        text = change.note,
        style = MaterialTheme.typography.bodySmall,
        color = if (change.unreadable) colorScheme.error else colorScheme.onSurfaceVariant,
      )
    }
    if (change.lines.isNotEmpty()) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 200.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(colorScheme.surface)
          .verticalScroll(rememberScrollState()),
      ) {
        for (line in change.lines) {
          val (prefix, tint) = when (line.type) {
            DiffLineType.ADDED -> "+ " to addedColor
            DiffLineType.REMOVED -> "- " to removedColor
            DiffLineType.CONTEXT -> "  " to null
            DiffLineType.GAP -> "" to null
          }
          Text(
            text = prefix + line.text,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = JetBrainsMonoFontFamily,
            color = if (line.type == DiffLineType.GAP) colorScheme.onSurfaceVariant else colorScheme.onSurface,
            modifier = Modifier
              .fillMaxWidth()
              .background(tint?.copy(alpha = 0.22f) ?: Color.Transparent)
              .padding(horizontal = 6.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun AiThreadRow(
  thread: AiChatThread,
  isActive: Boolean,
  onSelect: () -> Unit,
  onDelete: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  Surface(
    color = if (isActive) colorScheme.primaryContainer.copy(alpha = 0.45f) else colorScheme.surfaceVariant,
    shape = RoundedCornerShape(14.dp),
    border = if (isActive) BorderStroke(1.dp, colorScheme.primary) else null,
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .clickable(onClick = onSelect),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = thread.title,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${thread.messages.size} pesan",
          style = MaterialTheme.typography.labelSmall,
          color = colorScheme.onSurfaceVariant,
        )
      }
      IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
        Icon(
          imageVector = Icons.Rounded.DeleteOutline,
          contentDescription = "Hapus Sesi",
          tint = colorScheme.error,
        )
      }
    }
  }
}

sealed class ParsedBlock {
  data class Text(val content: String) : ParsedBlock()
  data class Code(val language: String, val code: String) : ParsedBlock()
}

fun parseMarkdownCodeBlocks(raw: String): List<ParsedBlock> {
  val result = mutableListOf<ParsedBlock>()
  val regex = Regex("```([a-zA-Z0-9_+-]*)\\n([\\s\\S]*?)```")
  var lastIndex = 0
  for (match in regex.findAll(raw)) {
    if (match.range.first > lastIndex) {
      result.add(ParsedBlock.Text(raw.substring(lastIndex, match.range.first).trim()))
    }
    val lang = match.groupValues[1].trim()
    val code = match.groupValues[2].trimEnd()
    result.add(ParsedBlock.Code(lang, code))
    lastIndex = match.range.last + 1
  }
  if (lastIndex < raw.length) {
    result.add(ParsedBlock.Text(raw.substring(lastIndex).trim()))
  }
  if (result.isEmpty()) {
    result.add(ParsedBlock.Text(raw))
  }
  return result
}

private fun isRunnableShellBlock(language: String, code: String): Boolean {
  val norm = language.lowercase()
  if (norm in setOf("bash", "sh", "shell", "zsh", "termux", "console")) return true
  if (norm.isBlank() && (code.startsWith("pkg ") || code.startsWith("apt ") || code.startsWith("python") || code.startsWith("ls "))) {
    return true
  }
  return false
}
