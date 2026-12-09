package io.github.hafefrock.mcpbase.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.CyberShapes
import io.github.hafefrock.mcpbase.ui.theme.JetBrainsMonoFontFamily
import io.github.hafefrock.mcpbase.ui.theme.themeCardAccents

@Composable
internal fun HeroServerCard(
  theme: AppTheme,
  isServerActive: Boolean,
  isServerError: Boolean,
  statusTitle: String,
  statusSubtitle: String,
  accentColor: Color,
  badgeBg: Color,
  localDisplay: String,
  activeToolCount: Int,
  activeAppCount: Int,
  onTogglePower: () -> Unit,
  onCopyLocal: () -> Unit,
  onOpenSettings: (() -> Unit)?,
) {
  val colorScheme = MaterialTheme.colorScheme
  val isStylized = theme != AppTheme.DEFAULT

  Surface(
    color = colorScheme.surface,
    shape = CyberShapes.card(theme),
    border =
      BorderStroke(
        width = 1.dp,
        color =
          if (isServerActive || isServerError) {
            accentColor.copy(alpha = 0.5f)
          } else {
            colorScheme.outline.copy(alpha = 0.72f)
          },
      ),
    modifier =
      Modifier.fillMaxWidth().themeCardAccents(
        theme = theme,
        primaryAccent = colorScheme.primary,
        secondaryAccent = colorScheme.secondary,
      ),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier =
            Modifier.size(44.dp).background(
              color = badgeBg,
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
          val formattedTitle =
            when (theme) {
              AppTheme.DEFAULT -> statusTitle
              AppTheme.CYBERPUNK -> "// ${statusTitle.uppercase()}"
              AppTheme.HACKER -> "[ ${statusTitle.uppercase()} ]"
            }
          Text(
            text = formattedTitle,
            style =
              if (isStylized) {
                MaterialTheme.typography.titleMedium.copy(
                  fontFamily = JetBrainsMonoFontFamily,
                  fontWeight = FontWeight.Bold,
                  letterSpacing = 0.8.sp,
                )
              } else {
                MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
              },
            color = if (isStylized && isServerActive) colorScheme.primary else colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("beranda_status_text"),
          )
          Text(
            text = statusSubtitle,
            style =
              if (isStylized) {
                MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily)
              } else {
                MaterialTheme.typography.bodySmall
              },
            color = colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("beranda_subtitle_text"),
          )
        }

        if (onOpenSettings != null) {
          IconButton(
            onClick = onOpenSettings,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              imageVector = Icons.Rounded.Settings,
              contentDescription = stringResource(R.string.cd_nav_pengaturan),
              tint = colorScheme.onSurfaceVariant,
            )
          }
        }

        Button(
          onClick = onTogglePower,
          shape = CyberShapes.button(theme),
          colors =
            ButtonDefaults.buttonColors(
              containerColor =
                if (isServerActive) colorScheme.errorContainer else colorScheme.primary,
              contentColor =
                if (isServerActive) colorScheme.onErrorContainer else colorScheme.onPrimary,
            ),
          contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
          modifier = Modifier.heightIn(min = 48.dp).testTag("power_toggle_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.PowerSettingsNew,
            contentDescription = stringResource(R.string.cd_power_button),
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text =
              stringResource(
                if (isServerActive) R.string.mcp_action_stop else R.string.mcp_action_start,
              ),
            style =
              if (isStylized) {
                MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily)
              } else {
                MaterialTheme.typography.labelLarge
              },
            fontWeight = FontWeight.SemiBold,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          color = colorScheme.surfaceVariant.copy(alpha = 0.65f),
          shape = CyberShapes.pill(theme),
          border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.45f)),
          modifier =
            Modifier.weight(1f)
              .heightIn(min = 56.dp)
              .clip(CyberShapes.pill(theme))
              .clickable(onClick = onCopyLocal)
              .testTag("copy_local_endpoint_tile"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Lan,
              contentDescription = stringResource(R.string.cd_copy_local_url),
              tint = colorScheme.primary,
              modifier = Modifier.size(16.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.mcp_metric_local_endpoint),
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = localDisplay,
                style =
                  MaterialTheme.typography.bodySmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                  ),
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        Surface(
          color = colorScheme.surfaceVariant.copy(alpha = 0.65f),
          shape = CyberShapes.pill(theme),
          border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.45f)),
          modifier = Modifier.weight(1f).heightIn(min = 56.dp),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Widgets,
              contentDescription = null,
              tint = colorScheme.primary,
              modifier = Modifier.size(16.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.mcp_metric_active_tools),
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text =
                  stringResource(
                    R.string.mcp_metric_tools_value,
                    activeToolCount,
                    activeAppCount,
                  ),
                style =
                  MaterialTheme.typography.bodySmall.copy(
                    fontFamily = if (isStylized) JetBrainsMonoFontFamily else MaterialTheme.typography.bodySmall.fontFamily,
                    fontWeight = FontWeight.SemiBold,
                  ),
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun ConnectionSetupCard(
  theme: AppTheme,
  tunnelDisplayName: String,
  publicUrl: String?,
  displayPublicUrl: String,
  connectionTestResult: ConnectionTestResult?,
  onCopyPublicUrl: () -> Unit,
  onOpenSetupSheet: () -> Unit,
  onTestConnection: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val isStylized = theme != AppTheme.DEFAULT
  val pillShape = CyberShapes.pill(theme)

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
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.mcp_connection_card_title),
          style =
            if (isStylized) {
              MaterialTheme.typography.titleSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold,
              )
            } else {
              MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            },
          color = colorScheme.onSurface,
        )

        if (tunnelDisplayName.isNotBlank()) {
          Surface(
            color = colorScheme.surfaceVariant,
            shape = CyberShapes.pill(theme),
          ) {
            Text(
              text = tunnelDisplayName,
              style =
                MaterialTheme.typography.labelSmall.copy(
                  fontFamily = if (isStylized) JetBrainsMonoFontFamily else MaterialTheme.typography.labelSmall.fontFamily,
                ),
              color = colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
      }

      Row(
        modifier =
          Modifier.fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(pillShape)
            .background(colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .border(1.dp, colorScheme.outline.copy(alpha = 0.6f), pillShape)
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = displayPublicUrl,
          style =
            MaterialTheme.typography.bodyMedium.copy(
              fontFamily =
                if (publicUrl != null || isStylized) {
                  JetBrainsMonoFontFamily
                } else {
                  MaterialTheme.typography.bodyMedium.fontFamily
                },
            ),
          color = if (publicUrl != null) colorScheme.onSurface else colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f).padding(end = 8.dp).testTag("public_url_pill_text"),
        )

        IconButton(
          onClick = onCopyPublicUrl,
          enabled = publicUrl != null,
          modifier =
            Modifier.minimumInteractiveComponentSize()
              .clip(
                when (theme) {
                  AppTheme.DEFAULT -> CircleShape
                  AppTheme.CYBERPUNK -> CutCornerShape(8.dp)
                  AppTheme.HACKER -> RoundedCornerShape(2.dp)
                },
              )
              .testTag("copy_public_url_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.ContentCopy,
            contentDescription = stringResource(R.string.cd_copy_url),
            tint =
              if (publicUrl != null) {
                if (isStylized) colorScheme.primary else colorScheme.onSurface
              } else {
                colorScheme.onSurfaceVariant
              },
            modifier = Modifier.size(18.dp),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(
          onClick = onOpenSetupSheet,
          shape = CyberShapes.button(theme),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = colorScheme.primary,
              contentColor = colorScheme.onPrimary,
            ),
          modifier =
            Modifier.weight(1.4f).heightIn(min = 48.dp).testTag("copy_setup_button"),
        ) {
          Text(
            text = stringResource(R.string.beranda_copy_setup_button),
            style =
              if (isStylized) {
                MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily)
              } else {
                MaterialTheme.typography.labelLarge
              },
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        OutlinedButton(
          onClick = onTestConnection,
          shape = CyberShapes.button(theme),
          border = BorderStroke(1.dp, colorScheme.outline),
          modifier =
            Modifier.weight(1f).heightIn(min = 48.dp).testTag("test_connection_button"),
        ) {
          Text(
            text = stringResource(R.string.mcp_test_button_short),
            style =
              if (isStylized) {
                MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily)
              } else {
                MaterialTheme.typography.labelLarge
              },
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      AnimatedVisibility(visible = connectionTestResult != null) {
        val (text, color) =
          when (connectionTestResult) {
            ConnectionTestResult.Testing ->
              stringResource(R.string.beranda_testing_connection) to colorScheme.onSurfaceVariant
            is ConnectionTestResult.Success ->
              stringResource(R.string.beranda_test_ok_format, connectionTestResult.toolCount) to
                colorScheme.primary
            is ConnectionTestResult.Failure -> connectionTestResult.message to colorScheme.error
            null -> "" to colorScheme.onSurfaceVariant
          }
        Text(
          text = text,
          style =
            if (isStylized) {
              MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily)
            } else {
              MaterialTheme.typography.bodySmall
            },
          color = color,
          modifier = Modifier.testTag("test_connection_result"),
        )
      }
    }
  }
}
