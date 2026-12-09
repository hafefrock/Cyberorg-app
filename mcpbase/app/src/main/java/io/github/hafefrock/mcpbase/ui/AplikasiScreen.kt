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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.apps.DeviceMcpApp
import io.github.hafefrock.mcpbase.apps.FilesMcpApp
import io.github.hafefrock.mcpbase.apps.InstalledAppsMcpApp
import io.github.hafefrock.mcpbase.apps.McpAppSummary
import io.github.hafefrock.mcpbase.apps.NotesMcpApp
import io.github.hafefrock.mcpbase.apps.ScreenMcpApp
import io.github.hafefrock.mcpbase.apps.TermuxMcpApp
import io.github.hafefrock.mcpbase.connector.ExternalConnectorCandidate
import io.github.hafefrock.mcpbase.connector.ExternalConnectorDiscoveryUiState
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.CyberShapes
import io.github.hafefrock.mcpbase.ui.theme.JetBrainsMonoFontFamily
import io.github.hafefrock.mcpbase.ui.theme.LocalAppTheme
import io.github.hafefrock.mcpbase.ui.theme.themeAtmosphereBackground
import io.github.hafefrock.mcpbase.ui.theme.themeCardAccents
import android.text.format.DateFormat
import java.util.Date

@Composable
fun AplikasiScreen(
  apps: List<McpAppSummary>,
  selectedSafFolderName: String?,
  allFilesGranted: Boolean,
  externalConnectorDiscoveryUiState: ExternalConnectorDiscoveryUiState,
  onToggleApp: (McpAppSummary, Boolean) -> Unit,
  onPickSafFolder: () -> Unit,
  onAddAppClick: () -> Unit,
  onApproveExternalConnector: (ExternalConnectorCandidate) -> Unit,
  onRejectExternalConnector: (ExternalConnectorCandidate) -> Unit,
  onRevokeExternalConnector: (String) -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isCyberpunk = theme == AppTheme.CYBERPUNK
  val isHacker = theme == AppTheme.HACKER
  val isStylized = isCyberpunk || isHacker
  var candidateForConsent by remember { mutableStateOf<ExternalConnectorCandidate?>(null) }

  Box(
    modifier = Modifier.fillMaxSize().themeAtmosphereBackground(theme = theme, colorScheme = colorScheme),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(modifier = Modifier.fillMaxSize().widthIn(max = 600.dp)) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp),
      ) {
        val headerTitle = stringResource(R.string.aplikasi_title)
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
        Spacer(modifier = Modifier.height(6.dp))
        val subtitle = stringResource(R.string.aplikasi_subtitle)
        Text(
          text =
            when (theme) {
              AppTheme.DEFAULT -> subtitle
              AppTheme.CYBERPUNK -> "> $subtitle"
              AppTheme.HACKER -> "$ $subtitle"
            },
          style =
            if (isHacker) {
              MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily)
            } else {
              MaterialTheme.typography.bodyMedium
            },
          color = colorScheme.onSurfaceVariant,
        )
      }

      LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
      ) {

        item(key = "apps_group") {
          if (apps.isEmpty()) {
            Text(
              text = stringResource(R.string.apps_empty_message),
              style =
                if (isHacker) {
                  MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily)
                } else {
                  MaterialTheme.typography.bodyMedium
                },
              color = colorScheme.onSurfaceVariant,
            )
          } else {
            Surface(
              color = colorScheme.surface,
              shape = CyberShapes.card(theme),
              border = BorderStroke(1.dp, colorScheme.outline),
              modifier =
                Modifier.fillMaxWidth().themeCardAccents(
                  theme = theme,
                  primaryAccent = colorScheme.primary,
                  secondaryAccent = colorScheme.secondary,
                ),
            ) {
              Column {
                apps.forEachIndexed { index, app ->
                  val isFilesApp = app.id == FilesMcpApp.ID
                  AppRow(
                    app = app,
                    theme = theme,
                    selectedSafFolderName = if (isFilesApp) selectedSafFolderName else null,
                    allFilesGranted = if (isFilesApp) allFilesGranted else false,
                    onRowClick = if (isFilesApp) onPickSafFolder else null,
                    onRevokeApproval = if (app.isExternal && app.isTrusted) {
                      { onRevokeExternalConnector(app.id) }
                    } else {
                      null
                    },
                    onToggleActive = { active ->
                      if (isFilesApp && active && selectedSafFolderName == null && !allFilesGranted) {
                        onPickSafFolder()
                      } else {
                        onToggleApp(app, active)
                      }
                    },
                  )
                  if (index < apps.lastIndex) {
                    HorizontalDivider(
                      color = colorScheme.outline,
                      modifier = Modifier.padding(horizontal = 16.dp),
                    )
                  }
                }
              }
            }
          }
        }

        item(key = "external_discovery") {
          ExternalConnectorDiscoverySection(
            state = externalConnectorDiscoveryUiState,
            theme = theme,
            onApprove = { candidateForConsent = it },
            onReject = onRejectExternalConnector,
          )
        }

        item(key = "add_button") {
          val addLabel = stringResource(R.string.aplikasi_scan_external_button)
          OutlinedButton(
            onClick = onAddAppClick,
            shape = CyberShapes.button(theme),
            border =
              BorderStroke(
                1.dp,
                when (theme) {
                  AppTheme.DEFAULT -> colorScheme.outline
                  AppTheme.CYBERPUNK -> colorScheme.secondary.copy(alpha = 0.7f)
                  AppTheme.HACKER -> colorScheme.primary.copy(alpha = 0.7f)
                },
              ),
            modifier = Modifier.fillMaxWidth().height(54.dp).testTag("add_app_button"),
          ) {
            Text(
              text =
                when (theme) {
                  AppTheme.DEFAULT -> addLabel
                  AppTheme.CYBERPUNK -> "[ + ${addLabel.uppercase()} ]"
                  AppTheme.HACKER -> "[ ./${addLabel.lowercase().replace(' ', '_')} ]"
                },
              style =
                if (isStylized) {
                  MaterialTheme.typography.labelLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    letterSpacing = 0.8.sp,
                  )
                } else {
                  MaterialTheme.typography.labelLarge
                },
              color =
                when (theme) {
                  AppTheme.DEFAULT -> colorScheme.onSurface
                  AppTheme.CYBERPUNK -> colorScheme.secondary
                  AppTheme.HACKER -> colorScheme.primary
                },
            )
          }
        }
      }
    }
  }

  candidateForConsent?.let { candidate ->
    val noneLabel = stringResource(R.string.external_connector_capabilities_none)
    val capsText = candidate.capabilities.sorted().joinToString().ifBlank { noneLabel }
    AlertDialog(
      onDismissRequest = { candidateForConsent = null },
      title = { Text(stringResource(R.string.dialog_external_consent_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(stringResource(R.string.external_connector_name_format, candidate.displayName))
          Text(stringResource(R.string.external_connector_package_format, candidate.packageName))
          Text(
            stringResource(
              R.string.external_connector_version_format,
              candidate.versionName,
              candidate.versionCode,
            ),
          )
          Text(stringResource(R.string.external_connector_signer_format, candidate.signerSha256))
          Text(stringResource(R.string.external_connector_capabilities_format, capsText))
          Text(
            text = stringResource(R.string.dialog_external_consent_warning),
            color = colorScheme.error,
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            candidateForConsent = null
            onApproveExternalConnector(candidate)
          },
        ) {
          Text(stringResource(R.string.dialog_external_consent_confirm))
        }
      },
      dismissButton = {
        TextButton(onClick = { candidateForConsent = null }) {
          Text(stringResource(R.string.dialog_cancel))
        }
      },
    )
  }
}

@Composable
private fun ExternalConnectorDiscoverySection(
  state: ExternalConnectorDiscoveryUiState,
  theme: AppTheme,
  onApprove: (ExternalConnectorCandidate) -> Unit,
  onReject: (ExternalConnectorCandidate) -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val noneCapabilitiesLabel = stringResource(R.string.external_connector_capabilities_none)
  val unknownPackageLabel = stringResource(R.string.external_connector_unknown_package)
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(
      text = stringResource(R.string.aplikasi_external_discovered_title),
      style = MaterialTheme.typography.titleMedium,
      color = colorScheme.onSurface,
    )
    if (state.isScanning) {
      Text(
        text = stringResource(R.string.aplikasi_external_scanning),
        color = colorScheme.primary,
      )
    }
    val result = state.result
    if (result == null && !state.isScanning) {
      Text(
        text = stringResource(R.string.aplikasi_external_no_scan_yet),
        style = MaterialTheme.typography.bodySmall,
        color = colorScheme.onSurfaceVariant,
      )
    }
    result?.candidates?.forEach { candidate ->
      val issueReason = result.issues.firstOrNull {
        it.packageName == candidate.packageName || it.connectorId == candidate.connectorId
      }?.reason
      val capsText = candidate.capabilities.sorted().joinToString().ifBlank { noneCapabilitiesLabel }
      Surface(
        color = colorScheme.surface,
        shape = CyberShapes.card(theme),
        border = BorderStroke(1.dp, colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(candidate.displayName, style = MaterialTheme.typography.titleSmall)
          Text(
            stringResource(R.string.external_connector_package_format, candidate.packageName),
            style = MaterialTheme.typography.bodySmall,
          )
          Text(
            stringResource(
              R.string.external_connector_version_format,
              candidate.versionName,
              candidate.versionCode,
            ),
            style = MaterialTheme.typography.bodySmall,
          )
          Text(
            stringResource(R.string.external_connector_signer_format, candidate.signerSha256),
            style = MaterialTheme.typography.bodySmall,
          )
          Text(
            stringResource(R.string.external_connector_capabilities_format, capsText),
            style = MaterialTheme.typography.bodySmall,
          )
          issueReason?.let {
            Text(
              stringResource(R.string.external_connector_issue_format, it),
              color = colorScheme.error,
              style = MaterialTheme.typography.bodySmall,
            )
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { onApprove(candidate) }) {
              Text(stringResource(R.string.aplikasi_external_review_button))
            }
            TextButton(onClick = { onReject(candidate) }) {
              Text(stringResource(R.string.aplikasi_external_reject_button))
            }
          }
        }
      }
    }
    result?.issues?.forEach { issue ->
      Surface(
        color = colorScheme.errorContainer,
        shape = CyberShapes.card(theme),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            stringResource(
              R.string.external_connector_unusable_format,
              issue.packageName.ifBlank { unknownPackageLabel },
            ),
          )
          issue.connectorId?.let {
            Text(
              stringResource(R.string.external_connector_id_format, it),
              style = MaterialTheme.typography.bodySmall,
            )
          }
          Text(issue.reason, color = colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
        }
      }
    }
    if (state.cachedToolLists.isNotEmpty()) {
      Surface(
        color = colorScheme.surface,
        shape = CyberShapes.card(theme),
        border = BorderStroke(1.dp, colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            stringResource(R.string.aplikasi_external_cached_tools_title),
            style = MaterialTheme.typography.titleSmall,
          )
          Text(
            stringResource(R.string.aplikasi_external_cached_tools_desc),
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.onSurfaceVariant,
          )
          state.cachedToolLists.forEach { cached ->
            Spacer(modifier = Modifier.height(4.dp))
            Text("${cached.connectorId} · ${cached.packageName}", style = MaterialTheme.typography.bodyMedium)
            Text(
              stringResource(
                R.string.aplikasi_external_cached_tools_version_format,
                cached.versionName,
                cached.versionCode,
                cached.toolCount,
              ),
              style = MaterialTheme.typography.bodySmall,
              color = colorScheme.onSurfaceVariant,
            )
            Text(
              stringResource(
                R.string.aplikasi_external_last_updated_format,
                DateFormat.format("dd MMM yyyy, HH:mm", Date(cached.fetchedAtEpochMillis)).toString(),
              ),
              style = MaterialTheme.typography.bodySmall,
              color = colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
    if (state.discoveredConnectorSnapshots.isNotEmpty()) {
      Surface(
        color = colorScheme.surface,
        shape = CyberShapes.card(theme),
        border = BorderStroke(1.dp, colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            stringResource(R.string.aplikasi_external_history_title),
            style = MaterialTheme.typography.titleSmall,
          )
          Text(
            stringResource(R.string.aplikasi_external_history_desc),
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.onSurfaceVariant,
          )
          state.discoveredConnectorSnapshots.forEach { snapshot ->
            Spacer(modifier = Modifier.height(4.dp))
            Text(snapshot.displayName, style = MaterialTheme.typography.bodyMedium)
            Text("${snapshot.connectorId} · ${snapshot.packageName}", style = MaterialTheme.typography.bodySmall)
            Text(
              stringResource(
                R.string.aplikasi_external_history_version_format,
                snapshot.versionName,
                snapshot.versionCode,
                snapshot.contractVersion,
              ),
              style = MaterialTheme.typography.bodySmall,
              color = colorScheme.onSurfaceVariant,
            )
            Text(
              stringResource(
                R.string.aplikasi_external_last_seen_format,
                DateFormat.format("dd MMM yyyy, HH:mm", Date(snapshot.lastSeenEpochMillis)).toString(),
              ),
              style = MaterialTheme.typography.bodySmall,
              color = colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
    if (result != null && result.candidates.isEmpty() && result.issues.isEmpty() && !state.isScanning) {
      Text(
        stringResource(R.string.aplikasi_external_none_found),
        color = colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun AppRow(
  app: McpAppSummary,
  theme: AppTheme,
  selectedSafFolderName: String?,
  allFilesGranted: Boolean,
  onRowClick: (() -> Unit)?,
  onRevokeApproval: (() -> Unit)?,
  onToggleActive: (Boolean) -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val isCyberpunk = theme == AppTheme.CYBERPUNK
  val isHacker = theme == AppTheme.HACKER
  val isStylized = isCyberpunk || isHacker
  val isFilesApp = app.id == FilesMcpApp.ID
  val subtitle =
    when {
      isFilesApp && app.isActive && selectedSafFolderName != null ->
        stringResource(
          R.string.aplikasi_tools_folder_format,
          app.tools.size,
          app.id,
          selectedSafFolderName,
        )
      isFilesApp && app.isActive && allFilesGranted ->
        stringResource(R.string.aplikasi_tools_all_files_format, app.tools.size, app.id)
      isFilesApp && !app.isActive && selectedSafFolderName == null && !allFilesGranted ->
        stringResource(R.string.aplikasi_pick_folder_hint, app.id)
      app.isActive -> stringResource(R.string.aplikasi_tools_format, app.tools.size, app.id)
      else -> stringResource(R.string.aplikasi_inactive_format, app.id)
    }

  val displayName = localizedAppName(app)
  val noneCapabilitiesLabel = stringResource(R.string.external_connector_capabilities_none)
  val unavailableLabel = stringResource(R.string.external_connector_unavailable)
  val unknownStatusLabel = stringResource(R.string.external_connector_status_unknown)

  val rowModifier =
    Modifier.fillMaxWidth()
      .let { base -> if (onRowClick != null) base.clickable(onClick = onRowClick) else base }
      .heightIn(min = 68.dp)
      .padding(horizontal = 16.dp, vertical = 12.dp)
      .testTag("app_row_${app.id}")

  Row(
    modifier = rowModifier,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    if (isStylized) {
      Box(
        modifier =
          Modifier.width(3.dp)
            .height(34.dp)
            .background(if (app.isActive) colorScheme.primary else colorScheme.outline),
      )
      Spacer(modifier = Modifier.width(12.dp))
    }

    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text =
            when (theme) {
              AppTheme.DEFAULT -> displayName
              AppTheme.CYBERPUNK -> displayName.uppercase()
              AppTheme.HACKER -> "> ${displayName.lowercase()}"
            },
          style =
            if (isStylized) {
              MaterialTheme.typography.titleMedium.copy(
                fontFamily = JetBrainsMonoFontFamily,
                letterSpacing = 0.5.sp,
              )
            } else {
              MaterialTheme.typography.titleMedium
            },
          color = colorScheme.onSurface,
        )
        if (isStylized) {
          Text(
            text =
              when {
                isHacker && app.isActive -> "[OK]"
                isHacker -> "[--]"
                app.isActive -> "[ON]"
                else -> "[OFF]"
              },
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
            color = if (app.isActive) colorScheme.primary else colorScheme.onSurfaceVariant,
          )
        }
      }
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = subtitle,
        style =
          if (isStylized) {
            MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily)
          } else {
            MaterialTheme.typography.bodySmall
          },
        color = colorScheme.onSurfaceVariant,
      )
      if (app.isExternal) {
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text =
            stringResource(
              R.string.external_connector_row_package_version_format,
              app.packageName.orEmpty(),
              app.versionName ?: "?",
            ),
          style = MaterialTheme.typography.bodySmall,
          color = colorScheme.onSurfaceVariant,
        )
        Text(
          text =
            stringResource(
              R.string.external_connector_row_fingerprint_format,
              app.signerSha256 ?: unavailableLabel,
            ),
          style = MaterialTheme.typography.bodySmall,
          color = colorScheme.onSurfaceVariant,
        )
        Text(
          text =
            stringResource(
              R.string.external_connector_capabilities_format,
              app.capabilities.sorted().joinToString().ifBlank { noneCapabilitiesLabel },
            ),
          style = MaterialTheme.typography.bodySmall,
          color = colorScheme.onSurfaceVariant,
        )
        Text(
          text =
            stringResource(
              R.string.external_connector_row_status_format,
              app.connectionStatus ?: unknownStatusLabel,
              app.tools.size,
            ),
          style = MaterialTheme.typography.bodySmall,
          color = if (app.isActive) colorScheme.primary else colorScheme.onSurfaceVariant,
        )
        app.connectionReason?.let { reason ->
          Text(
            text = stringResource(R.string.external_connector_row_reason_format, reason),
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.error,
          )
        }
        if (onRevokeApproval != null) {
          TextButton(onClick = onRevokeApproval) {
            Text(stringResource(R.string.aplikasi_external_revoke_button))
          }
        }
      }
    }

    Switch(
      checked = app.isActive,
      onCheckedChange = onToggleActive,
      enabled = !app.isExternal || app.isTrusted || app.isActive,
      colors =
        SwitchDefaults.colors(
          checkedThumbColor = colorScheme.onPrimary,
          checkedTrackColor = colorScheme.primary,
          checkedBorderColor = Color.Transparent,
          uncheckedThumbColor = colorScheme.onSurfaceVariant,
          uncheckedTrackColor = colorScheme.surfaceContainerHighest,
          uncheckedBorderColor = Color.Transparent,
        ),
      modifier = Modifier.minimumInteractiveComponentSize().testTag("app_toggle_${app.id}"),
    )
  }
}

@Composable
private fun localizedAppName(app: McpAppSummary): String {
  if (app.isExternal) return app.name
  return when (app.id) {
    "demo" -> stringResource(R.string.app_display_demo)
    NotesMcpApp.ID -> stringResource(R.string.app_display_notes)
    DeviceMcpApp.ID -> stringResource(R.string.app_display_device)
    FilesMcpApp.ID -> stringResource(R.string.app_display_files)
    ScreenMcpApp.ID -> stringResource(R.string.app_display_screen)
    TermuxMcpApp.ID -> stringResource(R.string.app_display_termux)
    InstalledAppsMcpApp.ID -> stringResource(R.string.app_display_installed_apps)
    else -> app.name
  }
}
