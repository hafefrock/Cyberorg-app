package io.github.hafefrock.mcpbase.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.apps.McpAppSummary
import io.github.hafefrock.mcpbase.connector.ExternalConnectorCandidate
import io.github.hafefrock.mcpbase.server.ServerStatus
import io.github.hafefrock.mcpbase.tunnel.TunnelState
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.CyberShapes
import io.github.hafefrock.mcpbase.ui.theme.JetBrainsMonoFontFamily
import io.github.hafefrock.mcpbase.ui.theme.LocalAppTheme
import io.github.hafefrock.mcpbase.ui.theme.themeAtmosphereBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun McpUnifiedScreen(
  uiState: McpBaseUiState,
  onTogglePower: (Boolean) -> Unit,
  onCopyLocalUrl: (String) -> Unit,
  onCopyPublicUrl: (String) -> Unit,
  onCopyPreset: (ClientSetupPreset) -> Unit,
  onTestConnection: () -> Unit,
  onToggleApp: (McpAppSummary, Boolean) -> Unit,
  onPickSafFolder: () -> Unit,
  onScanExternalConnectors: () -> Unit,
  onApproveExternalConnector: (ExternalConnectorCandidate) -> Unit,
  onRejectExternalConnector: (ExternalConnectorCandidate) -> Unit,
  onRevokeExternalConnector: (String) -> Unit,
  onOpenSettings: (() -> Unit)? = null,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isCyberpunk = theme == AppTheme.CYBERPUNK
  val isHacker = theme == AppTheme.HACKER
  val isStylized = isCyberpunk || isHacker

  var showSetupSheet by remember { mutableStateOf(false) }
  var candidateForConsent by remember { mutableStateOf<ExternalConnectorCandidate?>(null) }

  val isServerActive =
    uiState.serverState.status == ServerStatus.RUNNING ||
      uiState.serverState.status == ServerStatus.STARTING
  val isServerError = uiState.serverState.status == ServerStatus.ERROR

  val activeApps = remember(uiState.apps) { uiState.apps.filter { it.isActive } }
  val activeToolCount = remember(activeApps) { activeApps.sumOf { it.tools.size } }
  val activeAppCount = activeApps.size

  val localEndpoint = "http://${uiState.serverState.host}:${uiState.serverState.port}/mcp"
  val localDisplay = "${uiState.serverState.host}:${uiState.serverState.port}"

  val publicUrl = (uiState.tunnelState as? TunnelState.Running)?.publicUrl
  val displayPublicUrl =
    publicUrl?.removePrefix("https://")?.removePrefix("http://")
      ?: stringResource(R.string.beranda_no_public_url)

  val statusTitle =
    when (uiState.serverState.status) {
      ServerStatus.RUNNING -> stringResource(R.string.beranda_status_running)
      ServerStatus.STARTING -> stringResource(R.string.beranda_status_starting)
      ServerStatus.STOPPED -> stringResource(R.string.beranda_status_stopped)
      ServerStatus.ERROR -> stringResource(R.string.beranda_status_error)
    }

  val statusSubtitle =
    when {
      isServerError ->
        uiState.serverState.errorMessage ?: stringResource(R.string.beranda_sub_stopped)
      !isServerActive -> stringResource(R.string.beranda_sub_stopped)
      uiState.tunnelState is TunnelState.Running -> stringResource(R.string.beranda_sub_connected)
      uiState.tunnelState is TunnelState.Starting -> stringResource(R.string.beranda_sub_connecting)
      uiState.tunnelState is TunnelState.Error -> stringResource(R.string.beranda_sub_tunnel_error)
      else -> stringResource(R.string.beranda_sub_local)
    }

  val accentColor by
    animateColorAsState(
      targetValue =
        when {
          isServerError -> colorScheme.error
          isServerActive -> colorScheme.primary
          else -> colorScheme.onSurfaceVariant
        },
      animationSpec = spring(),
      label = "mcpAccentColor",
    )

  val badgeBg by
    animateColorAsState(
      targetValue =
        when {
          isServerError -> colorScheme.errorContainer
          isServerActive -> colorScheme.primaryContainer
          else -> colorScheme.surfaceVariant
        },
      animationSpec = spring(),
      label = "mcpBadgeBg",
    )

  val matrixPhase =
    if (isHacker) {
      val transition = rememberInfiniteTransition(label = "hackerMatrixRain")
      val animated by
        transition.animateFloat(
          initialValue = 0f,
          targetValue = 1.25f,
          animationSpec =
            infiniteRepeatable(
              animation = tween(durationMillis = 5500, easing = LinearEasing),
              repeatMode = RepeatMode.Restart,
            ),
          label = "matrixPhase",
        )
      animated
    } else {
      0.25f
    }

  Box(
    modifier =
      Modifier.fillMaxSize().themeAtmosphereBackground(
        theme = theme,
        colorScheme = colorScheme,
        activeBoost = isServerActive,
        matrixPhase = matrixPhase,
      ),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 600.dp),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      item(key = "hero_server_card") {
        HeroServerCard(
          theme = theme,
          isServerActive = isServerActive,
          isServerError = isServerError,
          statusTitle = statusTitle,
          statusSubtitle = statusSubtitle,
          accentColor = accentColor,
          badgeBg = badgeBg,
          localDisplay = localDisplay,
          activeToolCount = activeToolCount,
          activeAppCount = activeAppCount,
          onTogglePower = { onTogglePower(!isServerActive) },
          onCopyLocal = { onCopyLocalUrl(localEndpoint) },
          onOpenSettings = onOpenSettings,
        )
      }

      item(key = "connection_setup_card") {
        ConnectionSetupCard(
          theme = theme,
          tunnelDisplayName = uiState.selectedTunnelDisplayName,
          publicUrl = publicUrl,
          displayPublicUrl = displayPublicUrl,
          connectionTestResult = uiState.connectionTestResult,
          onCopyPublicUrl = { publicUrl?.let(onCopyPublicUrl) },
          onOpenSetupSheet = { showSetupSheet = true },
          onTestConnection = onTestConnection,
        )
      }

      item(key = "apps_section_header") {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          val sectionTitle = stringResource(R.string.mcp_apps_section_title)
          Text(
            text =
              when (theme) {
                AppTheme.DEFAULT -> sectionTitle
                AppTheme.CYBERPUNK -> "[ ${sectionTitle.uppercase()} ]"
                AppTheme.HACKER -> "# ./${sectionTitle.lowercase().replace(' ', '_')}"
              },
            style =
              if (isStylized) {
                MaterialTheme.typography.titleSmall.copy(
                  fontFamily = JetBrainsMonoFontFamily,
                  letterSpacing = 0.8.sp,
                )
              } else {
                MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
              },
            color =
              when (theme) {
                AppTheme.DEFAULT -> colorScheme.onSurface
                AppTheme.CYBERPUNK -> colorScheme.secondary
                AppTheme.HACKER -> colorScheme.primary
              },
          )

          TextButton(
            onClick = onScanExternalConnectors,
            shape = CyberShapes.button(theme),
            modifier = Modifier.heightIn(min = 48.dp).testTag("add_app_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Refresh,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.mcp_scan_short),
              style =
                if (isStylized) {
                  MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily)
                } else {
                  MaterialTheme.typography.labelLarge
                },
            )
          }
        }
      }

      item(key = "apps_list_card") {
        UnifiedAppsListCard(
          apps = uiState.apps,
          theme = theme,
          selectedSafFolderName = uiState.selectedSafFolderName,
          allFilesGranted = uiState.specialPermissions.allFilesGranted,
          onToggleApp = onToggleApp,
          onPickSafFolder = onPickSafFolder,
          onRevokeExternalConnector = onRevokeExternalConnector,
        )
      }

      item(key = "external_connectors_section") {
        CollapsibleExternalConnectorsSection(
          state = uiState.externalConnectorDiscoveryUiState,
          theme = theme,
          onReviewCandidate = { candidateForConsent = it },
          onRejectCandidate = onRejectExternalConnector,
        )
      }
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
      Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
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

        UnifiedPresetRow(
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

        UnifiedPresetRow(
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

        UnifiedPresetRow(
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

        UnifiedPresetRow(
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

  candidateForConsent?.let { candidate ->
    ExternalConsentDialog(
      candidate = candidate,
      onConfirm = {
        candidateForConsent = null
        onApproveExternalConnector(candidate)
      },
      onDismiss = { candidateForConsent = null },
    )
  }
}

@Composable
private fun UnifiedPresetRow(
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
