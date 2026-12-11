package io.github.hafefrock.mcpbase.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.apps.DeviceMcpApp
import io.github.hafefrock.mcpbase.apps.FilesMcpApp
import io.github.hafefrock.mcpbase.apps.InstalledAppsMcpApp
import io.github.hafefrock.mcpbase.apps.McpAppSummary
import io.github.hafefrock.mcpbase.apps.NotesMcpApp
import io.github.hafefrock.mcpbase.apps.PinnedAppAccessMode
import io.github.hafefrock.mcpbase.apps.ScreenMcpApp
import io.github.hafefrock.mcpbase.apps.TermuxMcpApp
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.CyberShapes
import io.github.hafefrock.mcpbase.ui.theme.JetBrainsMonoFontFamily
import io.github.hafefrock.mcpbase.ui.theme.themeCardAccents

@Composable
internal fun UnifiedAppsListCard(
  apps: List<McpAppSummary>,
  theme: AppTheme,
  selectedSafFolderName: String?,
  allFilesGranted: Boolean,
  accessibilityEnabled: Boolean,
  onToggleApp: (McpAppSummary, Boolean) -> Unit,
  onPickSafFolder: () -> Unit,
  onRevokeExternalConnector: (String) -> Unit,
  onUpdatePinnedUserApp: (appId: String, mode: PinnedAppAccessMode, note: String) -> Unit,
  onRemovePinnedUserApp: (String) -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val isHacker = theme == AppTheme.HACKER

  if (apps.isEmpty()) {
    Surface(
      color = colorScheme.surface,
      shape = CyberShapes.card(theme),
      border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.72f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Text(
        text = stringResource(R.string.apps_empty_message),
        style =
          if (isHacker) {
            MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily)
          } else {
            MaterialTheme.typography.bodyMedium
          },
        color = colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(16.dp),
      )
    }
    return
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
    Column {
      apps.forEachIndexed { index, app ->
        val isFilesApp = app.id == FilesMcpApp.ID
        UnifiedAppRow(
          app = app,
          theme = theme,
          selectedSafFolderName = if (isFilesApp) selectedSafFolderName else null,
          allFilesGranted = if (isFilesApp) allFilesGranted else false,
          accessibilityEnabled = accessibilityEnabled,
          onRowClick = if (isFilesApp) onPickSafFolder else null,
          onRevokeApproval =
            if (app.isExternal && app.isTrusted) {
              { onRevokeExternalConnector(app.id) }
            } else {
              null
            },
          onUpdatePinnedConfig = { mode, note -> onUpdatePinnedUserApp(app.id, mode, note) },
          onRemovePinned = { onRemovePinnedUserApp(app.id) },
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
            color = colorScheme.outline.copy(alpha = 0.45f),
            modifier = Modifier.padding(start = 64.dp, end = 16.dp),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnifiedAppRow(
  app: McpAppSummary,
  theme: AppTheme,
  selectedSafFolderName: String?,
  allFilesGranted: Boolean,
  accessibilityEnabled: Boolean,
  onRowClick: (() -> Unit)?,
  onRevokeApproval: (() -> Unit)?,
  onUpdatePinnedConfig: (PinnedAppAccessMode, String) -> Unit,
  onRemovePinned: () -> Unit,
  onToggleActive: (Boolean) -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val isCyberpunk = theme == AppTheme.CYBERPUNK
  val isHacker = theme == AppTheme.HACKER
  val isStylized = isCyberpunk || isHacker
  val isFilesApp = app.id == FilesMcpApp.ID
  var detailsExpanded by rememberSaveable(app.id) { mutableStateOf(false) }
  var showEditNoteDialog by rememberSaveable(app.id) { mutableStateOf(false) }

  val displayName = unifiedLocalizedAppName(app)
  val icon = appCategoryIcon(app)
  val currentMode = app.userAppAccessMode ?: PinnedAppAccessMode.LAUNCH_AND_INTENT
  val accessModeLabel = localizedAccessModeLabel(currentMode)

  val subtitle =
    when {
      isFilesApp && app.isActive && selectedSafFolderName != null -> selectedSafFolderName
      isFilesApp && app.isActive && allFilesGranted ->
        stringResource(R.string.aplikasi_tools_all_files_format, app.tools.size, app.id)
      isFilesApp && !app.isActive && selectedSafFolderName == null && !allFilesGranted ->
        stringResource(R.string.aplikasi_pick_folder_hint, app.id)
      app.isUserApp ->
        stringResource(R.string.pinned_app_row_package_format, app.packageName.orEmpty(), accessModeLabel)
      app.isExternal -> {
        val statusText = app.connectionStatus ?: stringResource(R.string.external_connector_status_unknown)
        app.connectionReason ?: statusText
      }
      else -> "${app.id}_"
    }

  val expandable = app.isExternal || app.isUserApp

  val rowModifier =
    Modifier.fillMaxWidth()
      .let { base ->
        when {
          onRowClick != null -> base.clickable(onClick = onRowClick)
          expandable -> base.clickable { detailsExpanded = !detailsExpanded }
          else -> base
        }
      }
      .heightIn(min = 64.dp)
      .padding(horizontal = 16.dp, vertical = 10.dp)
      .testTag("app_row_${app.id}")

  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = rowModifier,
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (app.isUserApp) {
        InstalledAppLauncherIcon(
          packageName = app.packageName,
          isActive = app.isActive,
          theme = theme,
        )
      } else {
        Box(
          modifier =
            Modifier.size(36.dp).background(
              color =
                if (app.isActive) {
                  colorScheme.primaryContainer.copy(alpha = 0.85f)
                } else {
                  colorScheme.surfaceVariant
                },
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
            tint = if (app.isActive) colorScheme.primary else colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                MaterialTheme.typography.titleSmall.copy(
                  fontFamily = JetBrainsMonoFontFamily,
                  fontWeight = FontWeight.SemiBold,
                  letterSpacing = 0.4.sp,
                )
              } else {
                MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
              },
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )

          Surface(
            color =
              if (app.isActive) {
                colorScheme.primaryContainer
              } else {
                colorScheme.surfaceVariant
              },
            shape = CyberShapes.pill(theme),
          ) {
            Text(
              text =
                if (app.isActive) {
                  stringResource(R.string.mcp_tool_count_badge, app.tools.size)
                } else {
                  stringResource(R.string.mcp_status_off_badge)
                },
              style =
                MaterialTheme.typography.labelSmall.copy(
                  fontFamily = if (isStylized) JetBrainsMonoFontFamily else MaterialTheme.typography.labelSmall.fontFamily,
                  fontWeight = FontWeight.SemiBold,
                ),
              color = if (app.isActive) colorScheme.primary else colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
          }

          if (app.isUserApp || app.isExternal) {
            Surface(
              color =
                if (app.isSensitiveProtected) {
                  colorScheme.errorContainer
                } else {
                  colorScheme.secondaryContainer.copy(alpha = 0.7f)
                },
              shape = CyberShapes.pill(theme),
            ) {
              Text(
                text =
                  when {
                    app.isSensitiveProtected -> stringResource(R.string.pinned_app_picker_sensitive_badge)
                    app.isUserApp -> stringResource(R.string.app_type_badge_phone)
                    else -> stringResource(R.string.app_type_badge_connector)
                  },
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color =
                  if (app.isSensitiveProtected) {
                    colorScheme.onErrorContainer
                  } else {
                    colorScheme.onSecondaryContainer
                  },
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              )
            }
          }
        }

        Text(
          text = subtitle,
          style =
            if (isStylized) {
              MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily)
            } else {
              MaterialTheme.typography.bodySmall
            },
          color =
            if (app.isExternal && app.connectionReason != null && !app.isActive) {
              colorScheme.error
            } else {
              colorScheme.onSurfaceVariant
            },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      if (expandable) {
        Icon(
          imageVector =
            if (detailsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
          contentDescription =
            stringResource(
              if (detailsExpanded) {
                R.string.mcp_external_details_hide
              } else {
                R.string.mcp_external_details_show
              },
            ),
          tint = colorScheme.onSurfaceVariant,
          modifier = Modifier.size(18.dp),
        )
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

    if (app.isUserApp) {
      AnimatedVisibility(visible = detailsExpanded) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(start = 64.dp, end = 16.dp, bottom = 12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
          if (app.isSensitiveProtected) {
            Text(
              text = stringResource(R.string.pinned_app_sensitive_warning),
              style = MaterialTheme.typography.bodySmall,
              color = colorScheme.error,
            )
          }
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            PinnedAppAccessMode.entries.forEach { mode ->
              val locked = app.isSensitiveProtected && mode != PinnedAppAccessMode.LAUNCH_AND_INTENT
              FilterChip(
                selected = currentMode == mode,
                enabled = !locked,
                onClick = { onUpdatePinnedConfig(mode, app.userAppNote) },
                leadingIcon =
                  if (locked) {
                    {
                      Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                      )
                    }
                  } else {
                    null
                  },
                label = { Text(localizedAccessModeLabel(mode)) },
                modifier = Modifier.testTag("pinned_mode_${app.id}_${mode.id}"),
              )
            }
          }
          if (!accessibilityEnabled &&
            !app.isSensitiveProtected &&
            currentMode != PinnedAppAccessMode.LAUNCH_AND_INTENT
          ) {
            Text(
              text = stringResource(R.string.pinned_app_accessibility_hint),
              style = MaterialTheme.typography.bodySmall,
              color = colorScheme.primary,
            )
          }
          if (app.userAppNote.isNotBlank()) {
            Text(
              text = stringResource(R.string.pinned_app_row_note_format, app.userAppNote),
              style = MaterialTheme.typography.bodySmall,
              color = colorScheme.onSurfaceVariant,
            )
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
              onClick = { showEditNoteDialog = true },
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Text(stringResource(R.string.pinned_app_edit_note_button))
            }
            TextButton(
              onClick = onRemovePinned,
              modifier = Modifier.heightIn(min = 48.dp).testTag("remove_pinned_${app.id}"),
            ) {
              Text(
                text = stringResource(R.string.pinned_app_remove_button),
                color = colorScheme.error,
              )
            }
          }
        }
      }
    }

    if (app.isExternal) {
      val noneCapabilitiesLabel = stringResource(R.string.external_connector_capabilities_none)
      val unavailableLabel = stringResource(R.string.external_connector_unavailable)
      val unknownStatusLabel = stringResource(R.string.external_connector_status_unknown)
      AnimatedVisibility(visible = detailsExpanded) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(start = 64.dp, end = 16.dp, bottom = 12.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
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
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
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
          if (onRevokeApproval != null) {
            Spacer(modifier = Modifier.height(2.dp))
            TextButton(
              onClick = onRevokeApproval,
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Text(
                text = stringResource(R.string.aplikasi_external_revoke_button),
                color = colorScheme.error,
              )
            }
          }
        }
      }
    }
  }

  if (showEditNoteDialog) {
    EditPinnedAppNoteDialog(
      appName = app.name,
      initialNote = app.userAppNote,
      onSave = { updatedNote ->
        showEditNoteDialog = false
        onUpdatePinnedConfig(currentMode, updatedNote)
      },
      onDismiss = { showEditNoteDialog = false },
    )
  }
}

@Composable
internal fun localizedAccessModeLabel(mode: PinnedAppAccessMode): String =
  when (mode) {
    PinnedAppAccessMode.LAUNCH_AND_INTENT -> stringResource(R.string.pinned_app_mode_launch)
    PinnedAppAccessMode.READ_ONLY -> stringResource(R.string.pinned_app_mode_read)
    PinnedAppAccessMode.INTERACTIVE -> stringResource(R.string.pinned_app_mode_interactive)
  }

private fun appCategoryIcon(app: McpAppSummary): ImageVector {
  if (app.isExternal) return Icons.Rounded.Extension
  return when (app.id) {
    FilesMcpApp.ID -> Icons.Rounded.FolderOpen
    TermuxMcpApp.ID -> Icons.Rounded.Terminal
    DeviceMcpApp.ID -> Icons.Rounded.Smartphone
    NotesMcpApp.ID -> Icons.Rounded.Description
    ScreenMcpApp.ID -> Icons.Rounded.TouchApp
    InstalledAppsMcpApp.ID -> Icons.Rounded.Apps
    "demo" -> Icons.Rounded.Bolt
    else -> Icons.Rounded.Extension
  }
}

@Composable
private fun unifiedLocalizedAppName(app: McpAppSummary): String {
  if (app.isExternal || app.isUserApp) return app.name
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
