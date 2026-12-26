package io.github.hafefrock.mcpbase.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.server.ServerStatus
import io.github.hafefrock.mcpbase.tunnel.TunnelState
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.CyberShapes
import io.github.hafefrock.mcpbase.ui.theme.JetBrainsMonoFontFamily
import io.github.hafefrock.mcpbase.ui.theme.LocalAppTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BerandaScreen(
  uiState: McpBaseUiState,
  onTogglePower: (Boolean) -> Unit,
  onCopyPublicUrl: (String) -> Unit,
  onCopyLocalUrl: (String) -> Unit,
  onCopyPreset: (ClientSetupPreset) -> Unit,
  onTestConnection: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isStylized = theme != AppTheme.DEFAULT
  var showSetupSheet by remember { mutableStateOf(false) }

  val status = uiState.serverState.status
  val isServerActive = status == ServerStatus.RUNNING || status == ServerStatus.STARTING
  val tunnelDown = isServerActive && uiState.tunnelState is TunnelState.Error

  val statusTitle =
    when {
      status == ServerStatus.ERROR -> stringResource(R.string.mcp_server_error)
      status == ServerStatus.STARTING -> stringResource(R.string.mcp_server_starting)
      !isServerActive -> stringResource(R.string.mcp_server_stopped)
      tunnelDown -> stringResource(R.string.mcp_tunnel_down)
      uiState.tunnelState is TunnelState.Starting -> stringResource(R.string.beranda_sub_connecting)
      else -> stringResource(R.string.mcp_server_running)
    }
  val statusColor =
    when {
      status == ServerStatus.ERROR || tunnelDown -> colorScheme.error
      isServerActive -> colorScheme.primary
      else -> colorScheme.onSurfaceVariant
    }

  val publicUrl = (uiState.tunnelState as? TunnelState.Running)?.publicUrl
  val displayUrl =
    publicUrl?.removePrefix("https://")?.removePrefix("http://")
      ?: stringResource(R.string.beranda_no_public_url)
  val localEndpoint = "http://${uiState.serverState.host}:${uiState.serverState.port}/mcp"
  val cardShape = CyberShapes.card(theme)
  val cardBorder = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.72f))

  Column(
    modifier =
      Modifier.fillMaxSize()
        .verticalScroll(rememberScrollState())
        .widthIn(max = 600.dp)
        .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Surface(
      color = colorScheme.surface,
      shape = cardShape,
      border = cardBorder,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(statusColor))
          Text(
            text = statusTitle,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurface,
            modifier = Modifier.weight(1f).testTag("beranda_status_text"),
          )
          Switch(
            checked = isServerActive,
            onCheckedChange = onTogglePower,
            modifier = Modifier.testTag("power_toggle_button"),
          )
        }
        // Pesan galat tetap ditampilkan supaya penyebabnya bisa diketahui.
        val errorMessage = uiState.serverState.errorMessage
        if (status == ServerStatus.ERROR && !errorMessage.isNullOrBlank()) {
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.error,
          )
        }
      }
    }

    Surface(
      color = colorScheme.surface,
      shape = cardShape,
      border = cardBorder,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column {
        EndpointRow(
          value = displayUrl,
          available = publicUrl != null,
          copyDescription = stringResource(R.string.cd_copy_url),
          textTag = "public_url_pill_text",
          buttonTag = "copy_public_url_button",
          onCopy = { publicUrl?.let(onCopyPublicUrl) },
        )
        HorizontalDivider(
          color = colorScheme.outline.copy(alpha = 0.45f),
          modifier = Modifier.padding(horizontal = 16.dp),
        )
        EndpointRow(
          value = localEndpoint.removePrefix("http://"),
          available = true,
          copyDescription = stringResource(R.string.cd_copy_url),
          textTag = "local_url_text",
          buttonTag = "copy_local_url_button",
          onCopy = { onCopyLocalUrl(localEndpoint) },
        )
      }
    }

    Button(
      onClick = { showSetupSheet = true },
      shape = CyberShapes.button(theme),
      modifier = Modifier.fillMaxWidth().height(52.dp).testTag("copy_setup_button"),
    ) {
      Text(
        text = stringResource(R.string.beranda_copy_setup_button),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
      )
    }

    OutlinedButton(
      onClick = onTestConnection,
      shape = CyberShapes.button(theme),
      modifier = Modifier.fillMaxWidth().height(48.dp).testTag("test_connection_button"),
    ) {
      Text(
        text = stringResource(R.string.beranda_test_connection),
        style = MaterialTheme.typography.labelLarge,
        color = colorScheme.onSurface,
      )
    }

    val testResult = uiState.connectionTestResult
    if (testResult != null) {
      val (text, color) =
        when (testResult) {
          ConnectionTestResult.Testing ->
            stringResource(R.string.beranda_testing_connection) to colorScheme.onSurfaceVariant
          is ConnectionTestResult.Success ->
            stringResource(R.string.beranda_test_ok_format, testResult.toolCount) to colorScheme.primary
          is ConnectionTestResult.Failure -> testResult.message to colorScheme.error
        }
      Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().testTag("test_connection_result"),
      )
    }
  }

  if (showSetupSheet) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = { showSetupSheet = false },
      sheetState = sheetState,
      shape = CyberShapes.sheet(theme),
      containerColor = colorScheme.surface,
      contentColor = colorScheme.onSurface,
      dragHandle = {
        BottomSheetDefaults.DragHandle(
          color = if (isStylized) colorScheme.primary.copy(alpha = 0.6f) else colorScheme.outline,
        )
      },
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
      ) {
        val sheetTitle = stringResource(R.string.sheet_title)
        Text(
          text =
            when (theme) {
              AppTheme.DEFAULT -> sheetTitle
              AppTheme.CYBERPUNK -> "// ${sheetTitle.uppercase()}"
              AppTheme.HACKER -> "# $sheetTitle"
            },
          style =
            if (isStylized) {
              MaterialTheme.typography.titleMedium.copy(
                fontFamily = JetBrainsMonoFontFamily,
                letterSpacing = 1.sp,
              )
            } else {
              MaterialTheme.typography.titleLarge
            },
          color = if (isStylized) colorScheme.primary else colorScheme.onSurface,
          modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )

        Spacer(modifier = Modifier.height(4.dp))

        PresetRow(
          title = stringResource(R.string.sheet_claude_title),
          subtitle = stringResource(R.string.sheet_claude_desc),
          tag = "preset_claude_row",
          theme = theme,
          onClick = {
            onCopyPreset(ClientSetupPreset.CLAUDE)
            showSetupSheet = false
          },
        )
        HorizontalDivider(
          color = colorScheme.outline,
          modifier = Modifier.padding(horizontal = 24.dp),
        )

        PresetRow(
          title = stringResource(R.string.sheet_chatgpt_title),
          subtitle = stringResource(R.string.sheet_chatgpt_desc),
          tag = "preset_chatgpt_row",
          theme = theme,
          onClick = {
            onCopyPreset(ClientSetupPreset.CHATGPT)
            showSetupSheet = false
          },
        )
        HorizontalDivider(
          color = colorScheme.outline,
          modifier = Modifier.padding(horizontal = 24.dp),
        )

        PresetRow(
          title = stringResource(R.string.sheet_gemini_title),
          subtitle = stringResource(R.string.sheet_gemini_desc),
          tag = "preset_gemini_row",
          theme = theme,
          onClick = {
            onCopyPreset(ClientSetupPreset.GEMINI)
            showSetupSheet = false
          },
        )
        HorizontalDivider(
          color = colorScheme.outline,
          modifier = Modifier.padding(horizontal = 24.dp),
        )

        PresetRow(
          title = stringResource(R.string.sheet_json_title),
          subtitle = stringResource(R.string.sheet_json_desc),
          tag = "preset_json_row",
          theme = theme,
          onClick = {
            onCopyPreset(ClientSetupPreset.GENERIC_JSON)
            showSetupSheet = false
          },
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
          text = stringResource(R.string.sheet_footer_note),
          style = MaterialTheme.typography.bodySmall,
          color = colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 24.dp),
        )
      }
    }
  }
}

@Composable
private fun EndpointRow(
  value: String,
  available: Boolean,
  copyDescription: String,
  textTag: String,
  buttonTag: String,
  onCopy: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  Row(
    modifier =
      Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 16.dp, end = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = value,
      style =
        MaterialTheme.typography.bodyMedium.copy(
          fontFamily =
            if (available) JetBrainsMonoFontFamily else MaterialTheme.typography.bodyMedium.fontFamily,
        ),
      color = if (available) colorScheme.onSurface else colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f).padding(end = 8.dp).testTag(textTag),
    )
    IconButton(
      onClick = onCopy,
      enabled = available,
      modifier = Modifier.testTag(buttonTag),
    ) {
      Icon(
        imageVector = Icons.Rounded.ContentCopy,
        contentDescription = copyDescription,
        tint = if (available) colorScheme.onSurface else colorScheme.onSurfaceVariant,
        modifier = Modifier.size(18.dp),
      )
    }
  }
}

@Composable
private fun PresetRow(
  title: String,
  subtitle: String,
  tag: String,
  theme: AppTheme,
  onClick: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val isStylized = theme != AppTheme.DEFAULT
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .heightIn(min = 64.dp)
        .clickable(onClick = onClick)
        .padding(horizontal = 24.dp, vertical = 12.dp)
        .testTag(tag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    if (theme == AppTheme.CYBERPUNK) {
      Box(
        modifier =
          Modifier.width(3.dp)
            .height(30.dp)
            .background(colorScheme.secondary),
      )
      Spacer(modifier = Modifier.width(12.dp))
    } else if (theme == AppTheme.HACKER) {
      Text(
        text = ">",
        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
        color = colorScheme.primary,
      )
      Spacer(modifier = Modifier.width(10.dp))
    }
    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
      Text(
        text =
          when (theme) {
            AppTheme.DEFAULT -> title
            AppTheme.CYBERPUNK -> title.uppercase()
            AppTheme.HACKER -> title.lowercase()
          },
        style =
          if (isStylized) {
            MaterialTheme.typography.titleMedium.copy(
              fontFamily = JetBrainsMonoFontFamily,
              letterSpacing = 0.6.sp,
            )
          } else {
            MaterialTheme.typography.titleMedium
          },
        color = colorScheme.onSurface,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = colorScheme.onSurfaceVariant,
      )
    }
    Icon(
      imageVector = Icons.Rounded.ContentCopy,
      contentDescription = stringResource(R.string.cd_copy_preset),
      tint = if (isStylized) colorScheme.primary else colorScheme.onSurfaceVariant,
      modifier = Modifier.size(20.dp),
    )
  }
}
