package io.github.hafefrock.mcpbase.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DisplaySettings
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.CyberShapes
import io.github.hafefrock.mcpbase.ui.theme.JetBrainsMonoFontFamily
import io.github.hafefrock.mcpbase.ui.theme.LocalAppTheme
import io.github.hafefrock.mcpbase.ui.theme.themeAtmosphereBackground
import io.github.hafefrock.mcpbase.ui.theme.themeCardAccents
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TerminalSettingOption(
  val value: String,
  val label: String,
)

data class TerminalSettingsUiState(
  val activeSessionsCount: Int = 0,
  val showWorkspaceHeader: Boolean = true,
  val floatingEnabled: Boolean = false,
  val floatingOverlayGranted: Boolean = false,
  val floatingMode: String = "manual",
  val floatingOpacity: String = "90",
  val widgetRunTarget: String = "workspace",
  val automationEnabled: Boolean = false,
  val automationSummary: String = "",
  val builtinApiEnabled: Boolean = true,
  val builtinApiSummary: String = "",
  val showTermuxFloatPlugin: Boolean = false,
  val showTermuxTaskerPlugin: Boolean = false,
  val showTermuxWidgetPlugin: Boolean = false,
  val floatingModeOptions: List<TerminalSettingOption> = emptyList(),
  val floatingOpacityOptions: List<TerminalSettingOption> = emptyList(),
  val widgetTargetOptions: List<TerminalSettingOption> = emptyList(),
  val overviewTitle: String = "",
  val overviewSubtitle: String = "",
  val overviewBadge: String = "",
  val statusActiveLabel: String = "",
  val statusInactiveLabel: String = "",
  val statusPermissionMissingLabel: String = "",
  val sectionDisplayTitle: String = "",
  val workspaceHeaderTitle: String = "",
  val workspaceHeaderSubtitle: String = "",
  val sectionFloatingTitle: String = "",
  val floatingEnabledTitle: String = "",
  val floatingEnabledSubtitle: String = "",
  val floatingModeTitle: String = "",
  val floatingOpacityTitle: String = "",
  val floatingOverlayPermTitle: String = "",
  val floatingOverlayPermSubtitle: String = "",
  val sectionWidgetTitle: String = "",
  val widgetTargetTitle: String = "",
  val sectionAutomationApiTitle: String = "",
  val automationTitle: String = "",
  val builtinApiTitle: String = "",
  val sectionCoreTitle: String = "",
  val debuggingTitle: String = "",
  val debuggingSubtitle: String = "",
  val terminalIoTitle: String = "",
  val terminalIoSubtitle: String = "",
  val terminalViewTitle: String = "",
  val terminalViewSubtitle: String = "",
  val sectionPluginsTitle: String = "",
  val floatPluginTitle: String = "",
  val floatPluginSubtitle: String = "",
  val taskerPluginTitle: String = "",
  val taskerPluginSubtitle: String = "",
  val widgetPluginTitle: String = "",
  val widgetPluginSubtitle: String = "",
)

class TerminalSettingsStateHolder(initialState: TerminalSettingsUiState) {
  private val _state = MutableStateFlow(initialState)
  val state: StateFlow<TerminalSettingsUiState> = _state.asStateFlow()

  fun update(newState: TerminalSettingsUiState) {
    _state.value = newState
  }
}

interface TerminalSettingsCallbacks {
  fun onToggleWorkspaceHeader(enabled: Boolean)

  fun onToggleFloatingTerminal(enabled: Boolean)

  fun onSelectFloatingMode(modeValue: String)

  fun onSelectFloatingOpacity(opacityValue: String)

  fun onOpenFloatingOverlayPermission()

  fun onSelectWidgetRunTarget(targetValue: String)

  fun onOpenAutomation()

  fun onOpenTermuxApi()

  fun onOpenDebugging()

  fun onOpenTerminalIo()

  fun onOpenTerminalView()

  fun onOpenTermuxFloatPlugin()

  fun onOpenTermuxTaskerPlugin()

  fun onOpenTermuxWidgetPlugin()
}

@Composable
fun TerminalSettingsScreen(
  uiState: TerminalSettingsUiState,
  callbacks: TerminalSettingsCallbacks,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isHacker = theme == AppTheme.HACKER

  var floatingModeExpanded by remember { mutableStateOf(false) }
  var floatingOpacityExpanded by remember { mutableStateOf(false) }
  var widgetTargetExpanded by remember { mutableStateOf(false) }

  val currentFloatingModeLabel =
    uiState.floatingModeOptions.firstOrNull { it.value == uiState.floatingMode }?.label
      ?: uiState.floatingMode
  val currentFloatingOpacityLabel =
    uiState.floatingOpacityOptions.firstOrNull { it.value == uiState.floatingOpacity }?.label
      ?: uiState.floatingOpacity
  val currentWidgetTargetLabel =
    uiState.widgetTargetOptions.firstOrNull { it.value == uiState.widgetRunTarget }?.label
      ?: uiState.widgetRunTarget

  Box(
    modifier =
      Modifier.fillMaxSize().themeAtmosphereBackground(theme = theme, colorScheme = colorScheme),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(modifier = Modifier.fillMaxSize().widthIn(max = 600.dp)) {
      LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
      ) {
        item(key = "terminal_overview_card") {
          TerminalStatusOverviewCard(
            isActive = uiState.activeSessionsCount > 0,
            titleText = uiState.overviewTitle,
            subtitleText = uiState.overviewSubtitle,
            badgeText = uiState.overviewBadge,
          )
        }

        item(key = "section_display") {
          TerminalSettingsSection(title = uiState.sectionDisplayTitle) {
            TerminalSwitchRow(
              icon = Icons.Rounded.ViewAgenda,
              iconTint =
                if (uiState.showWorkspaceHeader) colorScheme.primary else colorScheme.onSurfaceVariant,
              iconContainerColor =
                if (uiState.showWorkspaceHeader) {
                  colorScheme.primaryContainer.copy(alpha = 0.7f)
                } else {
                  colorScheme.surfaceVariant
                },
              title = uiState.workspaceHeaderTitle,
              subtitle = uiState.workspaceHeaderSubtitle,
              checked = uiState.showWorkspaceHeader,
              tag = "terminal_workspace_header_switch",
              onCheckedChange = callbacks::onToggleWorkspaceHeader,
            )
          }
        }

        item(key = "section_floating") {
          val floatingStatusText =
            if (uiState.floatingEnabled) uiState.statusActiveLabel else uiState.statusInactiveLabel
          TerminalSettingsSection(
            title = uiState.sectionFloatingTitle,
            trailingHeaderText = floatingStatusText,
          ) {
            TerminalSwitchRow(
              icon = Icons.Rounded.PictureInPictureAlt,
              iconTint =
                if (uiState.floatingEnabled) colorScheme.primary else colorScheme.onSurfaceVariant,
              iconContainerColor =
                if (uiState.floatingEnabled) {
                  colorScheme.primaryContainer.copy(alpha = 0.7f)
                } else {
                  colorScheme.surfaceVariant
                },
              title = uiState.floatingEnabledTitle,
              subtitle = uiState.floatingEnabledSubtitle,
              checked = uiState.floatingEnabled,
              tag = "terminal_floating_enabled_switch",
              onCheckedChange = callbacks::onToggleFloatingTerminal,
            )

            TerminalSettingsDivider()
            Box {
              TerminalSettingsRow(
                icon = Icons.Rounded.Layers,
                title = uiState.floatingModeTitle,
                trailingText = currentFloatingModeLabel,
                trailingColor =
                  if (uiState.floatingEnabled) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                trailingIcon = Icons.Rounded.UnfoldMore,
                enabled = uiState.floatingEnabled,
                tag = "terminal_floating_mode_row",
                onClick = { floatingModeExpanded = true },
              )
              DropdownMenu(
                expanded = floatingModeExpanded,
                onDismissRequest = { floatingModeExpanded = false },
                modifier = Modifier.background(colorScheme.surfaceContainerHigh),
              ) {
                uiState.floatingModeOptions.forEach { option ->
                  val isSelected = option.value == uiState.floatingMode
                  DropdownMenuItem(
                    text = {
                      Text(
                        text = option.label,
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
                      floatingModeExpanded = false
                      callbacks.onSelectFloatingMode(option.value)
                    },
                    modifier = Modifier.testTag("terminal_floating_mode_${option.value}"),
                  )
                }
              }
            }

            TerminalSettingsDivider()
            Box {
              TerminalSettingsRow(
                icon = Icons.Rounded.Opacity,
                title = uiState.floatingOpacityTitle,
                trailingText = currentFloatingOpacityLabel,
                trailingColor =
                  if (uiState.floatingEnabled) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                trailingMonospace = isHacker,
                trailingIcon = Icons.Rounded.UnfoldMore,
                enabled = uiState.floatingEnabled,
                tag = "terminal_floating_opacity_row",
                onClick = { floatingOpacityExpanded = true },
              )
              DropdownMenu(
                expanded = floatingOpacityExpanded,
                onDismissRequest = { floatingOpacityExpanded = false },
                modifier = Modifier.background(colorScheme.surfaceContainerHigh),
              ) {
                uiState.floatingOpacityOptions.forEach { option ->
                  val isSelected = option.value == uiState.floatingOpacity
                  DropdownMenuItem(
                    text = {
                      Text(
                        text = option.label,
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
                      floatingOpacityExpanded = false
                      callbacks.onSelectFloatingOpacity(option.value)
                    },
                    modifier = Modifier.testTag("terminal_floating_opacity_${option.value}"),
                  )
                }
              }
            }

            TerminalSettingsDivider()
            TerminalSettingsRow(
              icon = Icons.Rounded.OpenInNew,
              iconTint =
                if (uiState.floatingOverlayGranted) colorScheme.primary else colorScheme.onSurfaceVariant,
              iconContainerColor =
                if (uiState.floatingOverlayGranted) {
                  colorScheme.primaryContainer.copy(alpha = 0.7f)
                } else {
                  colorScheme.surfaceVariant
                },
              title = uiState.floatingOverlayPermTitle,
              subtitle = uiState.floatingOverlayPermSubtitle,
              trailingBadgeText =
                if (uiState.floatingOverlayGranted) {
                  uiState.statusActiveLabel
                } else {
                  uiState.statusPermissionMissingLabel
                },
              trailingBadgeColor =
                if (uiState.floatingOverlayGranted) colorScheme.primary else colorScheme.onSurfaceVariant,
              trailingBadgeBackground =
                if (uiState.floatingOverlayGranted) {
                  colorScheme.primaryContainer
                } else {
                  colorScheme.surfaceVariant
                },
              trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
              tag = "terminal_floating_overlay_perm_row",
              onClick = callbacks::onOpenFloatingOverlayPermission,
            )
          }
        }

        item(key = "section_widget") {
          TerminalSettingsSection(title = uiState.sectionWidgetTitle) {
            Box {
              TerminalSettingsRow(
                icon = Icons.Rounded.Widgets,
                title = uiState.widgetTargetTitle,
                trailingText = currentWidgetTargetLabel,
                trailingColor = colorScheme.onSurface,
                trailingIcon = Icons.Rounded.UnfoldMore,
                tag = "terminal_widget_target_row",
                onClick = { widgetTargetExpanded = true },
              )
              DropdownMenu(
                expanded = widgetTargetExpanded,
                onDismissRequest = { widgetTargetExpanded = false },
                modifier = Modifier.background(colorScheme.surfaceContainerHigh),
              ) {
                uiState.widgetTargetOptions.forEach { option ->
                  val isSelected = option.value == uiState.widgetRunTarget
                  DropdownMenuItem(
                    text = {
                      Text(
                        text = option.label,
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
                      widgetTargetExpanded = false
                      callbacks.onSelectWidgetRunTarget(option.value)
                    },
                    modifier = Modifier.testTag("terminal_widget_target_${option.value}"),
                  )
                }
              }
            }
          }
        }

        item(key = "section_automation_api") {
          TerminalSettingsSection(title = uiState.sectionAutomationApiTitle) {
            TerminalSettingsRow(
              icon = Icons.Rounded.Schedule,
              iconTint =
                if (uiState.automationEnabled) colorScheme.primary else colorScheme.onSurfaceVariant,
              iconContainerColor =
                if (uiState.automationEnabled) {
                  colorScheme.primaryContainer.copy(alpha = 0.7f)
                } else {
                  colorScheme.surfaceVariant
                },
              title = uiState.automationTitle,
              subtitle = uiState.automationSummary,
              trailingBadgeText =
                if (uiState.automationEnabled) uiState.statusActiveLabel else uiState.statusInactiveLabel,
              trailingBadgeColor =
                if (uiState.automationEnabled) colorScheme.primary else colorScheme.onSurfaceVariant,
              trailingBadgeBackground =
                if (uiState.automationEnabled) {
                  colorScheme.primaryContainer
                } else {
                  colorScheme.surfaceVariant
                },
              trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
              tag = "terminal_automation_row",
              onClick = callbacks::onOpenAutomation,
            )

            TerminalSettingsDivider()
            TerminalSettingsRow(
              icon = Icons.Rounded.Api,
              iconTint =
                if (uiState.builtinApiEnabled) colorScheme.primary else colorScheme.onSurfaceVariant,
              iconContainerColor =
                if (uiState.builtinApiEnabled) {
                  colorScheme.primaryContainer.copy(alpha = 0.7f)
                } else {
                  colorScheme.surfaceVariant
                },
              title = uiState.builtinApiTitle,
              subtitle = uiState.builtinApiSummary,
              trailingBadgeText =
                if (uiState.builtinApiEnabled) uiState.statusActiveLabel else uiState.statusInactiveLabel,
              trailingBadgeColor =
                if (uiState.builtinApiEnabled) colorScheme.primary else colorScheme.onSurfaceVariant,
              trailingBadgeBackground =
                if (uiState.builtinApiEnabled) {
                  colorScheme.primaryContainer
                } else {
                  colorScheme.surfaceVariant
                },
              trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
              tag = "terminal_builtin_api_row",
              onClick = callbacks::onOpenTermuxApi,
            )
          }
        }

        item(key = "section_core_terminal") {
          TerminalSettingsSection(title = uiState.sectionCoreTitle) {
            TerminalSettingsRow(
              icon = Icons.Rounded.BugReport,
              title = uiState.debuggingTitle,
              subtitle = uiState.debuggingSubtitle,
              trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
              tag = "terminal_debugging_row",
              onClick = callbacks::onOpenDebugging,
            )

            TerminalSettingsDivider()
            TerminalSettingsRow(
              icon = Icons.Rounded.Keyboard,
              title = uiState.terminalIoTitle,
              subtitle = uiState.terminalIoSubtitle,
              trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
              tag = "terminal_io_row",
              onClick = callbacks::onOpenTerminalIo,
            )

            TerminalSettingsDivider()
            TerminalSettingsRow(
              icon = Icons.Rounded.DisplaySettings,
              title = uiState.terminalViewTitle,
              subtitle = uiState.terminalViewSubtitle,
              trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
              tag = "terminal_view_row",
              onClick = callbacks::onOpenTerminalView,
            )
          }
        }

        if (uiState.showTermuxFloatPlugin || uiState.showTermuxTaskerPlugin || uiState.showTermuxWidgetPlugin) {
          item(key = "section_plugins") {
            TerminalSettingsSection(title = uiState.sectionPluginsTitle) {
              var hasPrevious = false
              if (uiState.showTermuxFloatPlugin) {
                TerminalSettingsRow(
                  icon = Icons.Rounded.Extension,
                  title = uiState.floatPluginTitle,
                  subtitle = uiState.floatPluginSubtitle,
                  trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                  tag = "terminal_plugin_float_row",
                  onClick = callbacks::onOpenTermuxFloatPlugin,
                )
                hasPrevious = true
              }
              if (uiState.showTermuxTaskerPlugin) {
                if (hasPrevious) TerminalSettingsDivider()
                TerminalSettingsRow(
                  icon = Icons.Rounded.Extension,
                  title = uiState.taskerPluginTitle,
                  subtitle = uiState.taskerPluginSubtitle,
                  trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                  tag = "terminal_plugin_tasker_row",
                  onClick = callbacks::onOpenTermuxTaskerPlugin,
                )
                hasPrevious = true
              }
              if (uiState.showTermuxWidgetPlugin) {
                if (hasPrevious) TerminalSettingsDivider()
                TerminalSettingsRow(
                  icon = Icons.Rounded.Extension,
                  title = uiState.widgetPluginTitle,
                  subtitle = uiState.widgetPluginSubtitle,
                  trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                  tag = "terminal_plugin_widget_row",
                  onClick = callbacks::onOpenTermuxWidgetPlugin,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun TerminalStatusOverviewCard(
  isActive: Boolean,
  titleText: String,
  subtitleText: String,
  badgeText: String,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isHacker = theme == AppTheme.HACKER
  val accentColor = if (isActive) colorScheme.primary else colorScheme.onSurfaceVariant
  val containerBg = if (isActive) colorScheme.primaryContainer else colorScheme.surfaceVariant

  Surface(
    color = colorScheme.surface,
    shape = CyberShapes.card(theme),
    border =
      BorderStroke(
        width = 1.dp,
        color = if (isActive) accentColor.copy(alpha = 0.45f) else colorScheme.outline.copy(alpha = 0.7f),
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
          imageVector = Icons.Rounded.Terminal,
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
          text = subtitleText,
          style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
          color = colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      TerminalStatusBadgePill(
        text = badgeText,
        textColor = if (isActive) colorScheme.primary else colorScheme.onSurfaceVariant,
        backgroundColor = if (isActive) colorScheme.primaryContainer else colorScheme.surfaceVariant,
        monospace = isHacker,
        showDot = isActive,
      )
    }
  }
}

@Composable
private fun TerminalSettingsSection(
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
              fontFamily =
                if (isStylized) {
                  JetBrainsMonoFontFamily
                } else {
                  MaterialTheme.typography.labelSmall.fontFamily
                },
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
private fun TerminalSettingsDivider() {
  HorizontalDivider(
    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.42f),
    modifier = Modifier.padding(start = 62.dp, end = 16.dp),
  )
}

@Composable
private fun TerminalSwitchRow(
  icon: ImageVector,
  iconTint: Color,
  iconContainerColor: Color,
  title: String,
  subtitle: String,
  checked: Boolean,
  tag: String,
  onCheckedChange: (Boolean) -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isHacker = theme == AppTheme.HACKER

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .heightIn(min = 58.dp)
        .clickable { onCheckedChange(!checked) }
        .padding(horizontal = 16.dp, vertical = 12.dp)
        .testTag(tag),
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
      Text(
        text = subtitle,
        style =
          MaterialTheme.typography.bodySmall.copy(
            fontFamily =
              if (isHacker) {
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

    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors =
        SwitchDefaults.colors(
          checkedThumbColor = colorScheme.onPrimary,
          checkedTrackColor = colorScheme.primary,
          checkedBorderColor = Color.Transparent,
          uncheckedThumbColor = colorScheme.onSurfaceVariant,
          uncheckedTrackColor = colorScheme.surfaceContainerHighest,
          uncheckedBorderColor = Color.Transparent,
        ),
      modifier = Modifier.minimumInteractiveComponentSize().testTag("${tag}_control"),
    )
  }
}

@Composable
private fun TerminalSettingsRow(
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
  trailingIcon: ImageVector? = null,
  trailingIconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  enabled: Boolean = true,
  tag: String,
  onClick: (() -> Unit)? = null,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isHacker = theme == AppTheme.HACKER
  val baseModifier =
    Modifier.fillMaxWidth()
      .heightIn(min = 58.dp)
      .let { mod -> if (onClick != null && enabled) mod.clickable(onClick = onClick) else mod }
      .alpha(if (enabled) 1f else 0.48f)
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
      if (!subtitle.isNullOrBlank()) {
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
        TerminalStatusBadgePill(
          text = trailingBadgeText,
          textColor = trailingBadgeColor,
          backgroundColor = trailingBadgeBackground,
          monospace = trailingMonospace || isHacker,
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
              fontWeight = if (onClick != null && enabled) FontWeight.Medium else FontWeight.Normal,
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
private fun TerminalStatusBadgePill(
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
