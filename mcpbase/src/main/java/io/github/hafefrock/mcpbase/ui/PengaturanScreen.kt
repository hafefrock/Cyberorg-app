package io.github.hafefrock.mcpbase.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.VpnKeyOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.apps.PinnedAppAccessMode
import io.github.hafefrock.mcpbase.server.ServerStatus
import io.github.hafefrock.mcpbase.tunnel.ManualTunnelProvider
import io.github.hafefrock.mcpbase.tunnel.SshTunnelProvider
import io.github.hafefrock.mcpbase.tunnel.TunnelState
import io.github.hafefrock.mcpbase.tunnel.ZrokDiagnosticsState
import io.github.hafefrock.mcpbase.tunnel.ZrokTunnelProvider
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.CyberShapes
import io.github.hafefrock.mcpbase.ui.theme.JetBrainsMonoFontFamily
import io.github.hafefrock.mcpbase.ui.theme.LocalAppTheme
import io.github.hafefrock.mcpbase.ui.theme.themeAtmosphereBackground
import io.github.hafefrock.mcpbase.ui.theme.themeCardAccents

@Composable
fun PengaturanScreen(
  uiState: McpBaseUiState,
  onSelectTunnelProvider: (String) -> Unit,
  onSaveManualUrl: (String) -> Unit,
  onResetSshHostKey: () -> Unit,
  onCopyToken: () -> Unit,
  onRegenerateToken: () -> Unit,
  onOpenRequestLogs: () -> Unit,
  onOpenAccessibilitySettings: () -> Unit,
  onOpenUsageStatsSettings: () -> Unit,
  onOpenWriteSettings: () -> Unit,
  onSaveZrokCredentials: (token: String, name: String) -> Unit = { _, _ -> },
  zrokDiagnostics: ZrokDiagnosticsState = ZrokDiagnosticsState(),
  onRunZrokDiagnostics: () -> Unit = {},
  onDismissZrokDiagnostics: () -> Unit = {},
  onCopyZrokDiagnostics: (String) -> Unit = {},
  onSelectDefaultPinnedAccessMode: (PinnedAppAccessMode) -> Unit = {},
  onSetShowSystemAppsInPicker: (Boolean) -> Unit = {},
  showHeader: Boolean = true,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isCyberpunk = theme == AppTheme.CYBERPUNK
  val isHacker = theme == AppTheme.HACKER
  val isStylized = isCyberpunk || isHacker
  var providerMenuExpanded by remember { mutableStateOf(false) }
  var defaultModeMenuExpanded by remember { mutableStateOf(false) }
  var showRegenerateDialog by remember { mutableStateOf(false) }
  var showManualUrlDialog by remember { mutableStateOf(false) }
  var showResetSshKeyDialog by remember { mutableStateOf(false) }
  var showZrokDialog by remember { mutableStateOf(false) }

  val (tunnelStatusText, tunnelStatusColor, tunnelStatusBg) =
    when (uiState.tunnelState) {
      is TunnelState.Running ->
        Triple(
          stringResource(R.string.pengaturan_status_connected),
          colorScheme.primary,
          colorScheme.primaryContainer,
        )
      TunnelState.Starting ->
        Triple(
          stringResource(R.string.pengaturan_status_connecting),
          colorScheme.secondary,
          colorScheme.surfaceVariant,
        )
      TunnelState.Idle ->
        Triple(
          stringResource(R.string.pengaturan_status_idle),
          colorScheme.onSurfaceVariant,
          colorScheme.surfaceVariant,
        )
      is TunnelState.Error ->
        Triple(
          stringResource(R.string.pengaturan_status_error),
          colorScheme.error,
          colorScheme.errorContainer,
        )
    }

  val perms = uiState.specialPermissions
  val grantedPermissionsCount =
    listOf(
      perms.accessibilityEnabled,
      perms.usageStatsGranted,
      perms.writeSettingsGranted,
    ).count { it }

  Box(
    modifier = Modifier.fillMaxSize().themeAtmosphereBackground(theme = theme, colorScheme = colorScheme),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(modifier = Modifier.fillMaxSize().widthIn(max = 600.dp)) {
      if (showHeader) {
        Box(
          modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp),
        ) {
          val headerTitle = stringResource(R.string.pengaturan_title)
          Text(
            text =
              when (theme) {
                AppTheme.DEFAULT -> headerTitle
                AppTheme.CYBERPUNK -> "// ${headerTitle.uppercase()}"
                AppTheme.HACKER -> "# ${headerTitle.lowercase()}"
              },
            style =
              if (isStylized) {
                MaterialTheme.typography.headlineMedium.copy(
                  fontFamily = JetBrainsMonoFontFamily,
                  letterSpacing = if (isCyberpunk) 1.4.sp else 0.8.sp,
                )
              } else {
                MaterialTheme.typography.headlineMedium
              },
            color = if (isStylized) colorScheme.primary else colorScheme.onSurface,
          )
        }
      }

      LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding =
          PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = if (showHeader) 8.dp else 16.dp,
            bottom = 28.dp,
          ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
      ) {
        item(key = "overview_card") {
          McpStatusOverviewCard(
            serverStatus = uiState.serverState.status,
            port = uiState.serverState.port,
            tunnelDisplayName = uiState.selectedTunnelDisplayName,
            grantedPermissionsCount = grantedPermissionsCount,
          )
        }

        item(key = "section_tunnel") {
          SettingsSection(title = stringResource(R.string.pengaturan_section_tunnel)) {
            Box {
              SettingsRow(
                icon = Icons.Rounded.Public,
                title = stringResource(R.string.pengaturan_provider_label),
                subtitle = stringResource(R.string.pengaturan_provider_subtitle),
                trailingText = uiState.selectedTunnelDisplayName,
                trailingColor = colorScheme.onSurface,
                trailingIcon = Icons.Rounded.UnfoldMore,
                tag = "settings_tunnel_provider_row",
                onClick = { providerMenuExpanded = true },
              )
              DropdownMenu(
                expanded = providerMenuExpanded,
                onDismissRequest = { providerMenuExpanded = false },
                modifier = Modifier.background(colorScheme.surfaceContainerHigh),
              ) {
                uiState.tunnelProviders.forEach { option ->
                  val isSelected = option.id == uiState.selectedTunnelId
                  DropdownMenuItem(
                    text = {
                      Text(
                        text = option.displayName,
                        color = if (isSelected) colorScheme.primary else colorScheme.onSurface,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                      )
                    },
                    trailingIcon =
                      if (isSelected) {
                        {
                          Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                          )
                        }
                      } else {
                        null
                      },
                    onClick = {
                      providerMenuExpanded = false
                      onSelectTunnelProvider(option.id)
                    },
                    modifier = Modifier.testTag("tunnel_option_${option.id}"),
                  )
                }
              }
            }

            if (uiState.selectedTunnelId == ManualTunnelProvider.ID) {
              SettingsDivider()
              SettingsRow(
                icon = Icons.Rounded.Link,
                title = stringResource(R.string.pengaturan_manual_url_label),
                trailingText =
                  uiState.manualTunnelUrl.ifBlank {
                    stringResource(R.string.pengaturan_manual_url_unset)
                  },
                trailingMonospace = uiState.manualTunnelUrl.isNotBlank(),
                trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                tag = "settings_manual_url_row",
                onClick = { showManualUrlDialog = true },
              )
            }

            if (uiState.selectedTunnelId == ZrokTunnelProvider.ID) {
              SettingsDivider()
              val zrokNameText =
                uiState.zrokName.ifBlank { stringResource(R.string.pengaturan_zrok_unset) }
              SettingsRow(
                icon = Icons.Rounded.AccountCircle,
                title = stringResource(R.string.pengaturan_zrok_account_label),
                trailingBadgeText =
                  stringResource(
                    if (uiState.zrokHasToken) {
                      R.string.pengaturan_zrok_summary_saved
                    } else {
                      R.string.pengaturan_zrok_summary_missing
                    },
                    zrokNameText,
                  ),
                trailingBadgeColor =
                  if (uiState.zrokHasToken) colorScheme.primary else colorScheme.onSurfaceVariant,
                trailingBadgeBackground =
                  if (uiState.zrokHasToken) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                tag = "settings_zrok_account_row",
                onClick = { showZrokDialog = true },
              )
              SettingsDivider()
              SettingsRow(
                icon = Icons.Rounded.QueryStats,
                title = stringResource(R.string.pengaturan_zrok_diagnose_label),
                subtitle = stringResource(R.string.pengaturan_zrok_diagnose_subtitle),
                trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                tag = "settings_zrok_diagnose_row",
                onClick = onRunZrokDiagnostics,
              )
            }

            SettingsDivider()
            SettingsRow(
              icon = Icons.Rounded.Sensors,
              title = stringResource(R.string.pengaturan_status_label),
              trailingBadgeText = tunnelStatusText,
              trailingBadgeColor = tunnelStatusColor,
              trailingBadgeBackground = tunnelStatusBg,
              showStatusDot = true,
              tag = "settings_tunnel_status_row",
            )

            if (uiState.selectedTunnelId == SshTunnelProvider.ID) {
              SettingsDivider()
              SettingsRow(
                icon = Icons.Rounded.VpnKeyOff,
                iconTint = colorScheme.error,
                iconContainerColor = colorScheme.errorContainer.copy(alpha = 0.65f),
                title = stringResource(R.string.pengaturan_reset_ssh_key),
                subtitle = stringResource(R.string.pengaturan_reset_ssh_key_subtitle),
                trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                trailingIconTint = colorScheme.error.copy(alpha = 0.8f),
                tag = "settings_reset_ssh_key_row",
                onClick = { showResetSshKeyDialog = true },
              )
            }
          }
        }

        item(key = "section_security") {
          SettingsSection(title = stringResource(R.string.pengaturan_section_security)) {
            SettingsRow(
              icon = Icons.Rounded.Key,
              title = stringResource(R.string.pengaturan_token_label),
              subtitle = uiState.maskedToken,
              subtitleMonospace = true,
              trailingText = stringResource(R.string.pengaturan_copy_action),
              trailingColor = colorScheme.primary,
              trailingIcon = Icons.Rounded.ContentCopy,
              trailingIconTint = colorScheme.primary,
              tag = "settings_token_copy_row",
              onClick = onCopyToken,
            )
            SettingsDivider()
            SettingsRow(
              icon = Icons.Rounded.Refresh,
              iconTint = colorScheme.error,
              iconContainerColor = colorScheme.errorContainer.copy(alpha = 0.65f),
              title = stringResource(R.string.pengaturan_regenerate_token),
              subtitle = stringResource(R.string.pengaturan_regenerate_token_subtitle),
              trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
              trailingIconTint = colorScheme.error.copy(alpha = 0.8f),
              tag = "settings_regenerate_token_row",
              onClick = { showRegenerateDialog = true },
            )
          }
        }

        item(key = "section_system_access") {
          val activeLabel = stringResource(R.string.pengaturan_perm_granted)
          val missingLabel = stringResource(R.string.pengaturan_perm_missing)
          SettingsSection(
            title = stringResource(R.string.pengaturan_section_system),
            trailingHeaderText =
              stringResource(R.string.pengaturan_section_system_count, grantedPermissionsCount),
          ) {
            SettingsRow(
              icon = Icons.Rounded.TouchApp,
              iconTint =
                if (perms.accessibilityEnabled) colorScheme.primary else colorScheme.onSurfaceVariant,
              iconContainerColor =
                if (perms.accessibilityEnabled) {
                  colorScheme.primaryContainer.copy(alpha = 0.7f)
                } else {
                  colorScheme.surfaceVariant
                },
              title = stringResource(R.string.pengaturan_perm_accessibility),
              subtitle = stringResource(R.string.pengaturan_perm_accessibility_subtitle),
              trailingBadgeText = if (perms.accessibilityEnabled) activeLabel else missingLabel,
              trailingBadgeColor =
                if (perms.accessibilityEnabled) colorScheme.primary else colorScheme.onSurfaceVariant,
              trailingBadgeBackground =
                if (perms.accessibilityEnabled) colorScheme.primaryContainer else colorScheme.surfaceVariant,
              trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
              tag = "settings_perm_accessibility_row",
              onClick = onOpenAccessibilitySettings,
            )
            SettingsDivider()
            SettingsRow(
              icon = Icons.Rounded.QueryStats,
              iconTint =
                if (perms.usageStatsGranted) colorScheme.primary else colorScheme.onSurfaceVariant,
              iconContainerColor =
                if (perms.usageStatsGranted) {
                  colorScheme.primaryContainer.copy(alpha = 0.7f)
                } else {
                  colorScheme.surfaceVariant
                },
              title = stringResource(R.string.pengaturan_perm_usage_stats),
              subtitle = stringResource(R.string.pengaturan_perm_usage_stats_subtitle),
              trailingBadgeText = if (perms.usageStatsGranted) activeLabel else missingLabel,
              trailingBadgeColor =
                if (perms.usageStatsGranted) colorScheme.primary else colorScheme.onSurfaceVariant,
              trailingBadgeBackground =
                if (perms.usageStatsGranted) colorScheme.primaryContainer else colorScheme.surfaceVariant,
              trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
              tag = "settings_perm_usage_stats_row",
              onClick = onOpenUsageStatsSettings,
            )
            SettingsDivider()
            SettingsRow(
              icon = Icons.Rounded.Tune,
              iconTint =
                if (perms.writeSettingsGranted) colorScheme.primary else colorScheme.onSurfaceVariant,
              iconContainerColor =
                if (perms.writeSettingsGranted) {
                  colorScheme.primaryContainer.copy(alpha = 0.7f)
                } else {
                  colorScheme.surfaceVariant
                },
              title = stringResource(R.string.pengaturan_perm_write_settings),
              subtitle = stringResource(R.string.pengaturan_perm_write_settings_subtitle),
              trailingBadgeText = if (perms.writeSettingsGranted) activeLabel else missingLabel,
              trailingBadgeColor =
                if (perms.writeSettingsGranted) colorScheme.primary else colorScheme.onSurfaceVariant,
              trailingBadgeBackground =
                if (perms.writeSettingsGranted) colorScheme.primaryContainer else colorScheme.surfaceVariant,
              trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
              tag = "settings_perm_write_settings_row",
              onClick = onOpenWriteSettings,
            )
          }
        }

        item(key = "section_pinned_apps") {
          val pinnedPrefs = uiState.pinnedAppsPreferences
          val currentModeLabel = localizedAccessModeLabel(pinnedPrefs.defaultAccessMode)
          SettingsSection(title = stringResource(R.string.pengaturan_section_pinned_apps)) {
            Box {
              SettingsRow(
                icon = Icons.Rounded.Apps,
                title = stringResource(R.string.pengaturan_pinned_default_mode),
                subtitle = stringResource(R.string.pengaturan_pinned_default_mode_subtitle),
                trailingText = currentModeLabel,
                trailingColor = colorScheme.onSurface,
                trailingIcon = Icons.Rounded.UnfoldMore,
                tag = "settings_pinned_default_mode_row",
                onClick = { defaultModeMenuExpanded = true },
              )
              DropdownMenu(
                expanded = defaultModeMenuExpanded,
                onDismissRequest = { defaultModeMenuExpanded = false },
                modifier = Modifier.background(colorScheme.surfaceContainerHigh),
              ) {
                PinnedAppAccessMode.entries.forEach { mode ->
                  val isSelected = mode == pinnedPrefs.defaultAccessMode
                  DropdownMenuItem(
                    text = {
                      Text(
                        text = localizedAccessModeLabel(mode),
                        color = if (isSelected) colorScheme.primary else colorScheme.onSurface,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                      )
                    },
                    trailingIcon =
                      if (isSelected) {
                        {
                          Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                          )
                        }
                      } else {
                        null
                      },
                    onClick = {
                      defaultModeMenuExpanded = false
                      onSelectDefaultPinnedAccessMode(mode)
                    },
                    modifier = Modifier.testTag("default_pinned_mode_option_${mode.id}"),
                  )
                }
              }
            }
            SettingsDivider()
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .heightIn(min = 58.dp)
                  .clickable {
                    onSetShowSystemAppsInPicker(!pinnedPrefs.showSystemAppsInPicker)
                  }
                  .padding(horizontal = 16.dp, vertical = 10.dp)
                  .testTag("settings_pinned_show_system_row"),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Box(
                modifier =
                  Modifier.size(34.dp).background(
                    color = colorScheme.surfaceVariant,
                    shape =
                      if (theme == AppTheme.DEFAULT) {
                        RoundedCornerShape(10.dp)
                      } else {
                        CyberShapes.pill(theme)
                      },
                  ),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Rounded.Apps,
                  contentDescription = null,
                  tint = colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(18.dp),
                )
              }
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Text(
                  text = stringResource(R.string.pengaturan_pinned_show_system),
                  style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                  color = colorScheme.onSurface,
                )
                Text(
                  text = stringResource(R.string.pengaturan_pinned_show_system_subtitle),
                  style = MaterialTheme.typography.bodySmall,
                  color = colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = pinnedPrefs.showSystemAppsInPicker,
                onCheckedChange = onSetShowSystemAppsInPicker,
                modifier =
                  Modifier.minimumInteractiveComponentSize()
                    .testTag("settings_pinned_show_system_switch"),
              )
            }
            SettingsDivider()
            SettingsRow(
              icon = Icons.Rounded.Shield,
              iconTint = colorScheme.primary,
              iconContainerColor = colorScheme.primaryContainer.copy(alpha = 0.7f),
              title = stringResource(R.string.pengaturan_pinned_sensitive_guard),
              subtitle = stringResource(R.string.pengaturan_pinned_sensitive_guard_subtitle),
              trailingBadgeText = stringResource(R.string.pengaturan_pinned_sensitive_guard_badge),
              trailingBadgeColor = colorScheme.primary,
              trailingBadgeBackground = colorScheme.primaryContainer,
              tag = "settings_pinned_sensitive_guard_row",
            )
          }
        }

        item(key = "section_advanced") {
          val logsCount = uiState.requestLogs.size
          val logsSubtitle =
            if (logsCount == 0) {
              stringResource(R.string.pengaturan_request_log_empty_subtitle)
            } else {
              stringResource(R.string.pengaturan_request_log_count_subtitle, logsCount)
            }
          SettingsSection(title = stringResource(R.string.pengaturan_section_advanced)) {
            SettingsRow(
              icon = Icons.Rounded.ReceiptLong,
              title = stringResource(R.string.pengaturan_request_log),
              subtitle = logsSubtitle,
              trailingText = stringResource(R.string.pengaturan_view_action),
              trailingColor = colorScheme.primary,
              trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
              tag = "settings_request_log_row",
              onClick = onOpenRequestLogs,
            )
            SettingsDivider()
            SettingsRow(
              icon = Icons.Rounded.Lan,
              title = stringResource(R.string.pengaturan_server_port),
              subtitle = stringResource(R.string.pengaturan_server_port_subtitle),
              trailingBadgeText = uiState.serverState.port.toString(),
              trailingBadgeColor = colorScheme.onSurface,
              trailingBadgeBackground = colorScheme.surfaceVariant,
              trailingMonospace = true,
              tag = "settings_server_port_row",
            )
          }
        }
      }
    }
  }

  if (showRegenerateDialog) {
    AlertDialog(
      onDismissRequest = { showRegenerateDialog = false },
      containerColor = colorScheme.surface,
      titleContentColor = colorScheme.onSurface,
      textContentColor = colorScheme.onSurfaceVariant,
      title = { Text(stringResource(R.string.dialog_regenerate_title)) },
      text = { Text(stringResource(R.string.dialog_regenerate_body)) },
      dismissButton = {
        TextButton(
          onClick = { showRegenerateDialog = false },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(stringResource(R.string.dialog_cancel), color = colorScheme.onSurfaceVariant)
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            showRegenerateDialog = false
            onRegenerateToken()
          },
          modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_regenerate_token_button"),
        ) {
          Text(stringResource(R.string.dialog_regenerate_confirm), color = colorScheme.error)
        }
      },
    )
  }

  if (showManualUrlDialog) {
    var draft by remember(uiState.manualTunnelUrl) { mutableStateOf(uiState.manualTunnelUrl) }
    AlertDialog(
      onDismissRequest = { showManualUrlDialog = false },
      containerColor = colorScheme.surface,
      titleContentColor = colorScheme.onSurface,
      title = { Text(stringResource(R.string.dialog_manual_url_title)) },
      text = {
        OutlinedTextField(
          value = draft,
          onValueChange = { draft = it },
          placeholder = { Text(stringResource(R.string.manual_tunnel_url_placeholder)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("manual_url_dialog_input"),
        )
      },
      dismissButton = {
        TextButton(
          onClick = { showManualUrlDialog = false },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(stringResource(R.string.dialog_cancel), color = colorScheme.onSurfaceVariant)
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            showManualUrlDialog = false
            onSaveManualUrl(draft)
          },
          modifier = Modifier.heightIn(min = 48.dp).testTag("save_manual_url_dialog_button"),
        ) {
          Text(stringResource(R.string.save_manual_url_button), color = colorScheme.primary)
        }
      },
    )
  }

  if (showZrokDialog) {
    var tokenDraft by remember { mutableStateOf("") }
    var nameDraft by remember(uiState.zrokName) { mutableStateOf(uiState.zrokName) }
    var nameInvalid by remember { mutableStateOf(false) }
    AlertDialog(
      onDismissRequest = { showZrokDialog = false },
      containerColor = colorScheme.surface,
      titleContentColor = colorScheme.onSurface,
      title = { Text(stringResource(R.string.dialog_zrok_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          OutlinedTextField(
            value = tokenDraft,
            onValueChange = { tokenDraft = it },
            label = { Text(stringResource(R.string.pengaturan_zrok_token_label)) },
            placeholder = {
              Text(
                if (uiState.zrokHasToken) {
                  stringResource(R.string.zrok_token_keep_placeholder)
                } else {
                  stringResource(R.string.zrok_token_placeholder)
                }
              )
            },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth().testTag("zrok_token_dialog_input"),
          )
          OutlinedTextField(
            value = nameDraft,
            onValueChange = {
              nameDraft = it
              nameInvalid = false
            },
            label = { Text(stringResource(R.string.pengaturan_zrok_name_label)) },
            placeholder = { Text(stringResource(R.string.zrok_name_placeholder)) },
            isError = nameInvalid,
            supportingText =
              if (nameInvalid) {
                { Text(stringResource(R.string.zrok_invalid_name_snackbar)) }
              } else {
                null
              },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("zrok_name_dialog_input"),
          )
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showZrokDialog = false },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(stringResource(R.string.dialog_cancel), color = colorScheme.onSurfaceVariant)
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            // Nama diperiksa di sini supaya dialog (dan token yang sudah ditempel) tidak hilang
            // ketika nama tidak valid.
            if (ZrokTunnelProvider.isValidName(nameDraft.trim().lowercase())) {
              showZrokDialog = false
              onSaveZrokCredentials(tokenDraft, nameDraft)
            } else {
              nameInvalid = true
            }
          },
          modifier = Modifier.heightIn(min = 48.dp).testTag("save_zrok_dialog_button"),
        ) {
          Text(stringResource(R.string.zrok_save_button), color = colorScheme.primary)
        }
      },
    )
  }

  if (zrokDiagnostics.visible) {
    val report = zrokDiagnostics.report
    val finished = !zrokDiagnostics.running && report != null
    AlertDialog(
      onDismissRequest = onDismissZrokDiagnostics,
      containerColor = colorScheme.surface,
      titleContentColor = colorScheme.onSurface,
      title = { Text(stringResource(R.string.dialog_zrok_diagnose_title)) },
      text = {
        if (finished && report != null) {
          Text(
            text = report,
            color = colorScheme.onSurface,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            modifier =
              Modifier.heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState())
                .testTag("zrok_diagnose_report"),
          )
        } else {
          Text(
            text = stringResource(R.string.zrok_diagnose_running),
            color = colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("zrok_diagnose_running"),
          )
        }
      },
      dismissButton = {
        TextButton(
          onClick = onDismissZrokDiagnostics,
          modifier = Modifier.heightIn(min = 48.dp).testTag("zrok_diagnose_close_button"),
        ) {
          Text(stringResource(R.string.zrok_diagnose_close), color = colorScheme.onSurfaceVariant)
        }
      },
      confirmButton = {
        TextButton(
          onClick = { if (report != null) onCopyZrokDiagnostics(report) },
          enabled = finished,
          modifier = Modifier.heightIn(min = 48.dp).testTag("zrok_diagnose_copy_button"),
        ) {
          Text(stringResource(R.string.zrok_diagnose_copy), color = colorScheme.primary)
        }
      },
    )
  }

  if (showResetSshKeyDialog) {
    AlertDialog(
      onDismissRequest = { showResetSshKeyDialog = false },
      containerColor = colorScheme.surface,
      titleContentColor = colorScheme.onSurface,
      textContentColor = colorScheme.onSurfaceVariant,
      title = { Text(stringResource(R.string.dialog_reset_ssh_key_title)) },
      text = { Text(stringResource(R.string.dialog_reset_ssh_key_body)) },
      dismissButton = {
        TextButton(
          onClick = { showResetSshKeyDialog = false },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(stringResource(R.string.dialog_cancel), color = colorScheme.onSurfaceVariant)
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            showResetSshKeyDialog = false
            onResetSshHostKey()
          },
          modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_reset_ssh_key_button"),
        ) {
          Text(stringResource(R.string.dialog_reset_confirm), color = colorScheme.error)
        }
      },
    )
  }
}

@Composable
private fun McpStatusOverviewCard(
  serverStatus: ServerStatus,
  port: Int,
  tunnelDisplayName: String,
  grantedPermissionsCount: Int,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isHacker = theme == AppTheme.HACKER

  val isActive = serverStatus == ServerStatus.RUNNING || serverStatus == ServerStatus.STARTING
  val isError = serverStatus == ServerStatus.ERROR

  val accentColor =
    when {
      isError -> colorScheme.error
      isActive -> colorScheme.primary
      else -> colorScheme.onSurfaceVariant
    }
  val containerBg =
    when {
      isError -> colorScheme.errorContainer
      isActive -> colorScheme.primaryContainer
      else -> colorScheme.surfaceVariant
    }
  val titleText =
    when (serverStatus) {
      ServerStatus.RUNNING -> stringResource(R.string.pengaturan_overview_running)
      ServerStatus.STARTING -> stringResource(R.string.pengaturan_overview_starting)
      ServerStatus.STOPPED -> stringResource(R.string.pengaturan_overview_stopped)
      ServerStatus.ERROR -> stringResource(R.string.pengaturan_overview_error)
    }

  Surface(
    color = colorScheme.surface,
    shape = CyberShapes.card(theme),
    border =
      BorderStroke(
        width = 1.dp,
        color =
          if (isActive || isError) {
            accentColor.copy(alpha = 0.45f)
          } else {
            colorScheme.outline.copy(alpha = 0.7f)
          },
      ),
    modifier =
      Modifier.fillMaxWidth().themeCardAccents(
        theme = theme,
        primaryAccent = colorScheme.primary,
        secondaryAccent = colorScheme.secondary,
      ),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier.size(40.dp).background(
            color = containerBg,
            shape =
              if (theme == AppTheme.DEFAULT) {
                RoundedCornerShape(12.dp)
              } else {
                CyberShapes.pill(theme)
              },
          ),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.Hub,
          contentDescription = null,
          tint = accentColor,
          modifier = Modifier.size(22.dp),
        )
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = titleText,
          style =
            if (isHacker) {
              MaterialTheme.typography.titleSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold,
              )
            } else {
              MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            },
          color = colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = stringResource(R.string.pengaturan_overview_subtitle, port, tunnelDisplayName),
          style =
            MaterialTheme.typography.bodySmall.copy(
              fontFamily = JetBrainsMonoFontFamily,
            ),
          color = colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      StatusBadgePill(
        text = stringResource(R.string.pengaturan_overview_perms_badge, grantedPermissionsCount),
        textColor =
          if (grantedPermissionsCount == 3) colorScheme.primary else colorScheme.onSurfaceVariant,
        backgroundColor =
          if (grantedPermissionsCount == 3) {
            colorScheme.primaryContainer
          } else {
            colorScheme.surfaceVariant
          },
        monospace = isHacker,
      )
    }
  }
}

@Composable
private fun SettingsSection(
  title: String,
  trailingHeaderText: String? = null,
  content: @Composable () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isCyberpunk = theme == AppTheme.CYBERPUNK
  val isHacker = theme == AppTheme.HACKER
  val isStylized = isCyberpunk || isHacker
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text =
          when (theme) {
            AppTheme.DEFAULT -> title
            AppTheme.CYBERPUNK -> "[ $title ]"
            AppTheme.HACKER -> "# ./${title.lowercase().replace(' ', '_')}"
          },
        style =
          if (isStylized) {
            MaterialTheme.typography.labelMedium.copy(
              fontFamily = JetBrainsMonoFontFamily,
              letterSpacing = if (isCyberpunk) 1.2.sp else 0.6.sp,
            )
          } else {
            MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
          },
        color =
          when (theme) {
            AppTheme.DEFAULT -> colorScheme.onSurfaceVariant
            AppTheme.CYBERPUNK -> colorScheme.secondary
            AppTheme.HACKER -> colorScheme.primary
          },
      )
      if (trailingHeaderText != null) {
        Text(
          text = trailingHeaderText,
          style =
            MaterialTheme.typography.labelSmall.copy(
              fontFamily = if (isStylized) JetBrainsMonoFontFamily else MaterialTheme.typography.labelSmall.fontFamily,
            ),
          color = colorScheme.onSurfaceVariant,
        )
      }
    }
    Surface(
      color = colorScheme.surface,
      shape = CyberShapes.card(theme),
      border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.72f)),
      modifier =
        Modifier.fillMaxWidth().themeCardAccents(
          theme = theme,
          primaryAccent = colorScheme.primary,
          secondaryAccent = colorScheme.secondary,
        ),
    ) {
      Column { content() }
    }
  }
}

@Composable
private fun SettingsDivider() {
  HorizontalDivider(
    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.42f),
    modifier = Modifier.padding(start = 62.dp, end = 16.dp),
  )
}

@Composable
private fun SettingsRow(
  icon: ImageVector,
  iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  iconContainerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
  title: String,
  subtitle: String? = null,
  subtitleMonospace: Boolean = false,
  trailingText: String? = null,
  trailingColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  trailingMonospace: Boolean = false,
  trailingBadgeText: String? = null,
  trailingBadgeColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  trailingBadgeBackground: Color = MaterialTheme.colorScheme.surfaceVariant,
  showStatusDot: Boolean = false,
  trailingIcon: ImageVector? = null,
  trailingIconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  tag: String,
  onClick: (() -> Unit)? = null,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isHacker = theme == AppTheme.HACKER
  val baseModifier =
    Modifier.fillMaxWidth()
      .heightIn(min = 58.dp)
      .let { mod -> if (onClick != null) mod.clickable(onClick = onClick) else mod }
      .padding(horizontal = 16.dp, vertical = 12.dp)
      .testTag(tag)

  Row(
    modifier = baseModifier,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Box(
      modifier =
        Modifier.size(34.dp).background(
          color = iconContainerColor,
          shape =
            if (theme == AppTheme.DEFAULT) {
              RoundedCornerShape(10.dp)
            } else {
              CyberShapes.pill(theme)
            },
        ),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = iconTint,
        modifier = Modifier.size(18.dp),
      )
    }

    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = title,
        style =
          if (isHacker) {
            MaterialTheme.typography.bodyMedium.copy(
              fontFamily = JetBrainsMonoFontFamily,
              fontWeight = FontWeight.Medium,
            )
          } else {
            MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium)
          },
        color = colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (subtitle != null) {
        Text(
          text = subtitle,
          style =
            MaterialTheme.typography.bodySmall.copy(
              fontFamily =
                if (subtitleMonospace || isHacker) {
                  JetBrainsMonoFontFamily
                } else {
                  MaterialTheme.typography.bodySmall.fontFamily
                },
            ),
          color = colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (trailingBadgeText != null) {
        StatusBadgePill(
          text = trailingBadgeText,
          textColor = trailingBadgeColor,
          backgroundColor = trailingBadgeBackground,
          monospace = trailingMonospace || isHacker,
          showDot = showStatusDot,
        )
      } else if (trailingText != null) {
        Text(
          text = trailingText,
          style =
            MaterialTheme.typography.bodyMedium.copy(
              fontFamily =
                if (trailingMonospace || isHacker) {
                  JetBrainsMonoFontFamily
                } else {
                  MaterialTheme.typography.bodyMedium.fontFamily
                },
              fontWeight = if (onClick != null) FontWeight.Medium else FontWeight.Normal,
            ),
          color = trailingColor,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.widthIn(max = 152.dp),
        )
      }

      if (trailingIcon != null) {
        Icon(
          imageVector = trailingIcon,
          contentDescription = null,
          tint = trailingIconTint,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

@Composable
private fun StatusBadgePill(
  text: String,
  textColor: Color,
  backgroundColor: Color,
  monospace: Boolean = false,
  showDot: Boolean = false,
) {
  val theme = LocalAppTheme.current
  Surface(
    color = backgroundColor,
    shape = CyberShapes.pill(theme),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      if (showDot) {
        Box(modifier = Modifier.size(6.dp).background(color = textColor, shape = CircleShape))
      }
      Text(
        text = text,
        style =
          MaterialTheme.typography.labelMedium.copy(
            fontFamily =
              if (monospace) {
                JetBrainsMonoFontFamily
              } else {
                MaterialTheme.typography.labelMedium.fontFamily
              },
            fontWeight = FontWeight.SemiBold,
          ),
        color = textColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
