package io.github.hafefrock.mcpbase.ui.ai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hafefrock.mcpbase.ai.AiAgentController
import io.github.hafefrock.mcpbase.ai.AiChatThread
import io.github.hafefrock.mcpbase.ai.AiEngineMode
import io.github.hafefrock.mcpbase.ai.AiMessage
import io.github.hafefrock.mcpbase.ai.AiMessageRole
import io.github.hafefrock.mcpbase.ai.AiPendingToolApproval
import io.github.hafefrock.mcpbase.ai.AiUiState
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
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val clipboardManager = LocalClipboardManager.current
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val listState = rememberLazyListState()

  var promptInput by rememberSaveable { mutableStateOf("") }
  var showThreadsSheet by rememberSaveable { mutableStateOf(false) }
  var showMenu by remember { mutableStateOf(false) }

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

  val colorScheme = MaterialTheme.colorScheme
  Scaffold(
    containerColor = colorScheme.background,
    contentWindowInsets = contentWindowInsets,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .themeAtmosphereBackground(
          theme = selectedTheme,
          colorScheme = colorScheme,
          activeBoost = uiState.isGenerating || uiState.localServerStatus.isRunning,
        )
        .imePadding(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 600.dp),
      ) {
        // Minimal Header: Active Engine Badge + Clean Chat Actions + Open Pengaturan AI
        Surface(
          color = colorScheme.surface.copy(alpha = 0.94f),
          tonalElevation = 1.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            IconButton(
              onClick = onBack,
              modifier = Modifier.testTag("ai_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Kembali",
                tint = colorScheme.onSurface,
              )
            }

            val engineReady = if (uiState.config.engineMode == AiEngineMode.CLOUD) {
              uiState.hasActiveCloudApiKey()
            } else {
              uiState.localServerStatus.isRunning || uiState.config.localSelectedModelPath.isNotBlank()
            }
            Surface(
              color = colorScheme.surfaceVariant,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.55f)),
              modifier = Modifier
                .weight(1f)
                .padding(end = 4.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { controller.openAiSettings() }
                .testTag("ai_engine_pill"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (engineReady) colorScheme.primary else colorScheme.error),
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = uiState.activeEngineBadge(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = if (uiState.config.mcpToolsEnabled) {
                      "MCP Aktif (${uiState.activeToolCount} tool)"
                    } else {
                      "Mode Chat Murni"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                  )
                }
              }
            }

            IconButton(
              onClick = { controller.createNewThread() },
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("ai_new_thread_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.AddComment,
                contentDescription = "Obrolan AI Baru",
                tint = colorScheme.onSurface,
              )
            }

            IconButton(
              onClick = { showThreadsSheet = true },
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("ai_threads_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Forum,
                contentDescription = "Riwayat Sesi AI",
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
              }
            }
          }
        }
        HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.45f))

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
              onOpenFloating = { controller.openFloatingOverlay() },
              onSelectStarter = { starter ->
                promptInput = starter
              },
            )
          } else {
            LazyColumn(
              state = listState,
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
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
                )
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

        // Bottom Input Bar
        Surface(
          color = colorScheme.surface.copy(alpha = 0.96f),
          tonalElevation = 2.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.45f))
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.Bottom,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedTextField(
                value = promptInput,
                onValueChange = { promptInput = it },
                placeholder = {
                  Text(
                    text = "Tanya kode, debug error, atau perintah MCP…",
                    style = MaterialTheme.typography.bodyMedium,
                  )
                },
                maxLines = 5,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                  .weight(1f)
                  .testTag("ai_prompt_input"),
              )

              if (uiState.isGenerating) {
                FilledTonalButton(
                  onClick = { controller.stopGeneration() },
                  colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = colorScheme.errorContainer,
                    contentColor = colorScheme.onErrorContainer,
                  ),
                  modifier = Modifier
                    .height(52.dp)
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
                  enabled = promptInput.isNotBlank(),
                  shape = RoundedCornerShape(16.dp),
                  modifier = Modifier
                    .height(52.dp)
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

@Composable
private fun AiEmptyWorkspaceView(
  uiState: AiUiState,
  selectedTheme: AppTheme,
  onOpenSettings: () -> Unit,
  onOpenFloating: () -> Unit,
  onSelectStarter: (String) -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val needsSetup =
    (uiState.config.engineMode == AiEngineMode.CLOUD && !uiState.hasActiveCloudApiKey()) ||
      (uiState.config.engineMode == AiEngineMode.LOCAL && uiState.config.localSelectedModelPath.isBlank())

  LazyColumn(
    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 20.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
    modifier = Modifier.fillMaxSize(),
  ) {
    item {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Surface(
            color = colorScheme.primaryContainer,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.size(44.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = colorScheme.onPrimaryContainer,
              )
            }
          }
          Column {
            Text(
              text = "Cyberorg AI",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = "Google Antigravity Cloud & Model Lokal .gguf",
              style = MaterialTheme.typography.bodySmall,
              color = colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    if (needsSetup) {
      item {
        Surface(
          color = colorScheme.surfaceVariant.copy(alpha = 0.9f),
          shape = CyberShapes.card(selectedTheme),
          border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.45f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = if (uiState.config.engineMode == AiEngineMode.CLOUD) {
                "Masukkan API Key Google AI Studio di Pengaturan AI untuk mulai memakai Antigravity, atau aktifkan model lokal offline."
              } else {
                "Belum ada model lokal .gguf dipilih. Unduh atau impor model di Pengaturan AI."
              },
              style = MaterialTheme.typography.bodySmall,
              color = colorScheme.onSurface,
            )
            Button(onClick = onOpenSettings) {
              Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Buka Pengaturan AI")
            }
          }
        }
      }
    }

    item {
      Text(
        text = "MULAI CEPAT",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = colorScheme.primary,
        modifier = Modifier.padding(horizontal = 2.dp),
      )
    }

    val starters = listOf(
      "Cek RAM & penyimpanan lewat MCP" to "Cek info perangkat (RAM, baterai, penyimpanan) lewat tool MCP lalu beri saran model lokal.",
      "Buat skrip webserver Python di ~/" to "Buatkan skrip Python webserver HTTP sederhana di ~/ dan jelaskan cara menjalankannya.",
      "Periksa berkas di folder kerja" to "Periksa daftar file di folder kerja menggunakan tool MCP files.",
    )

    items(starters) { (shortTitle, fullPrompt) ->
      Surface(
        color = colorScheme.surface.copy(alpha = 0.94f),
        shape = CyberShapes.card(selectedTheme),
        border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 52.dp)
          .clip(CyberShapes.card(selectedTheme))
          .clickable { onSelectStarter(fullPrompt) },
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Code,
            contentDescription = null,
            tint = colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = shortTitle,
            style = MaterialTheme.typography.bodyMedium,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    item {
      Spacer(Modifier.height(2.dp))
      OutlinedButton(
        onClick = onOpenFloating,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Buka AI Mengambang di Luar APK")
      }
    }
  }
}

@Composable
private fun AiMessageBubble(
  message: AiMessage,
  onCopyText: (String) -> Unit,
  onRunShellCode: (String) -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val isUser = message.role == AiMessageRole.USER
  val alignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart

  Box(modifier = Modifier.fillMaxWidth(), contentAlignment = alignment) {
    Card(
      colors = CardDefaults.cardColors(
        containerColor = when {
          message.isError -> colorScheme.errorContainer
          isUser -> colorScheme.primaryContainer
          else -> colorScheme.surface.copy(alpha = 0.96f)
        },
      ),
      border = if (isUser) null else BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.55f)),
      shape = RoundedCornerShape(18.dp),
      modifier = Modifier.widthIn(max = 560.dp),
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = when {
              isUser -> "Anda"
              message.engineLabel.isNotBlank() -> message.engineLabel
              else -> "Cyberorg AI"
            },
            style = MaterialTheme.typography.labelSmall,
            color = when {
              message.isError -> colorScheme.onErrorContainer
              isUser -> colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
              else -> colorScheme.primary
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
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
        }

        if (message.toolTraces.isNotEmpty()) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            message.toolTraces.forEach { trace ->
              Surface(
                color = colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Icon(
                    imageVector = if (trace.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = if (trace.isError) colorScheme.error else colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                  )
                  Text(
                    text = "${trace.toolName}: ${trace.outputSummary}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }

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
                border = BorderStroke(1.dp, colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .background(colorScheme.surfaceVariant)
                      .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = block.language.ifBlank { "code" },
                      style = MaterialTheme.typography.labelSmall,
                      fontFamily = JetBrainsMonoFontFamily,
                      color = colorScheme.primary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                      IconButton(
                        onClick = { onCopyText(block.code) },
                        modifier = Modifier.size(32.dp),
                      ) {
                        Icon(
                          imageVector = Icons.Rounded.ContentCopy,
                          contentDescription = "Salin Kode",
                          modifier = Modifier.size(16.dp),
                          tint = colorScheme.onSurface,
                        )
                      }
                      if (isRunnableShellBlock(block.language, block.code)) {
                        FilledTonalButton(
                          onClick = { onRunShellCode(block.code) },
                          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                          modifier = Modifier.height(30.dp),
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
    }
  }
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
      Text(
        text = pending.argumentsJson,
        style = MaterialTheme.typography.bodySmall,
        fontFamily = JetBrainsMonoFontFamily,
        maxLines = 4,
        overflow = TextOverflow.Ellipsis,
      )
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
