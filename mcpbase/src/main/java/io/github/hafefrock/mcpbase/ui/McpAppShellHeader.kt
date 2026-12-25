package io.github.hafefrock.mcpbase.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.server.ServerStatus
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.CyberShapes
import io.github.hafefrock.mcpbase.ui.theme.JetBrainsMonoFontFamily
import io.github.hafefrock.mcpbase.ui.theme.LocalAppTheme
import io.github.hafefrock.mcpbase.ui.theme.themeCardAccents

internal enum class McpAppSubTab {
  BERANDA,
  APLIKASI,
}

@Composable
internal fun McpAppShellHeader(
  selectedTab: McpAppSubTab,
  serverStatus: ServerStatus,
  serverPort: Int,
  activeToolCount: Int,
  activeAppCount: Int,
  cursorVisible: Boolean,
  onSelectTab: (McpAppSubTab) -> Unit,
  onCopyLocalUrl: () -> Unit,
  onOpenSettings: (() -> Unit)?,
  onOpenMenu: (() -> Unit)? = null,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isCyberpunk = theme == AppTheme.CYBERPUNK
  val isHacker = theme == AppTheme.HACKER
  val isStylized = isCyberpunk || isHacker
  val isServerActive =
    serverStatus == ServerStatus.RUNNING || serverStatus == ServerStatus.STARTING
  val isServerError = serverStatus == ServerStatus.ERROR

  val statusColor by
    animateColorAsState(
      targetValue =
        when {
          isServerError -> colorScheme.error
          isServerActive -> colorScheme.primary
          else -> colorScheme.onSurfaceVariant
        },
      animationSpec = spring(),
      label = "shellStatusColor",
    )

  val statusBg by
    animateColorAsState(
      targetValue =
        when {
          isServerError -> colorScheme.errorContainer
          isServerActive -> colorScheme.primaryContainer
          else -> colorScheme.surfaceVariant
        },
      animationSpec = spring(),
      label = "shellStatusBg",
    )

  Surface(
    color =
      colorScheme.surface.copy(
        alpha = if (isStylized) 0.92f else 0.96f,
      ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth(),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .widthIn(max = 600.dp)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          if (onOpenMenu != null) {
            IconButton(onClick = onOpenMenu, modifier = Modifier.testTag("header_menu_button")) {
              Icon(imageVector = Icons.Rounded.Menu, contentDescription = "Buka menu")
            }
          }

          Box(
            modifier =
              Modifier.size(40.dp).background(
                color = statusBg,
                shape =
                  when (theme) {
                    AppTheme.DEFAULT -> RoundedCornerShape(12.dp)
                    AppTheme.CYBERPUNK -> CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp)
                    AppTheme.HACKER -> RoundedCornerShape(3.dp)
                  },
              ),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Hub,
              contentDescription = stringResource(R.string.cd_mcp_brand_logo),
              tint = statusColor,
              modifier = Modifier.size(22.dp),
            )
          }

          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val brandTitle = stringResource(R.string.app_name)
            Text(
              text =
                when (theme) {
                  AppTheme.DEFAULT -> brandTitle
                  AppTheme.CYBERPUNK -> "SYS // ${brandTitle.uppercase()}"
                  AppTheme.HACKER -> "root@mcpbase:~#${if (cursorVisible) "_" else " "}"
                },
              style =
                if (isStylized) {
                  MaterialTheme.typography.titleMedium.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                  )
                } else {
                  MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                },
              color = if (isHacker) colorScheme.primary else colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )

            Text(
              text =
                stringResource(
                  R.string.mcp_header_telemetry_format,
                  serverPort,
                  activeToolCount,
                ),
              style =
                MaterialTheme.typography.labelSmall.copy(
                  fontFamily = JetBrainsMonoFontFamily,
                ),
              color = colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          Surface(
            color = statusBg,
            shape = CyberShapes.pill(theme),
            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
            modifier =
              Modifier.heightIn(min = 36.dp)
                .clip(CyberShapes.pill(theme))
                .clickable(onClick = onCopyLocalUrl)
                .testTag("header_local_endpoint_chip"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Box(
                modifier =
                  Modifier.size(7.dp).background(
                    color = statusColor,
                    shape =
                      when (theme) {
                        AppTheme.DEFAULT -> CircleShape
                        AppTheme.CYBERPUNK -> CutCornerShape(2.dp)
                        AppTheme.HACKER -> RoundedCornerShape(1.dp)
                      },
                  ),
              )
              Text(
                text =
                  stringResource(
                    if (isServerActive) R.string.mcp_status_live_badge else R.string.mcp_status_idle_badge,
                  ),
                style =
                  MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                  ),
                color = statusColor,
              )
            }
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
        }

        McpTopSegmentedSwitcher(
          selectedTab = selectedTab,
          activeAppCount = activeAppCount,
          theme = theme,
          onSelectTab = onSelectTab,
        )
      }

      HorizontalDivider(
        color =
          if (isStylized) {
            colorScheme.primary.copy(alpha = 0.25f)
          } else {
            colorScheme.outline.copy(alpha = 0.6f)
          },
      )
    }
  }
}

@Composable
private fun McpTopSegmentedSwitcher(
  selectedTab: McpAppSubTab,
  activeAppCount: Int,
  theme: AppTheme,
  onSelectTab: (McpAppSubTab) -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val trackShape = CyberShapes.pill(theme)

  Surface(
    color = colorScheme.background.copy(alpha = 0.75f),
    shape = trackShape,
    border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.75f)),
    modifier =
      Modifier.fillMaxWidth().themeCardAccents(
        theme = theme,
        primaryAccent = colorScheme.primary,
        secondaryAccent = colorScheme.secondary,
      ),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(4.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      val berandaLabel = stringResource(R.string.nav_beranda)
      val aplikasiLabel = stringResource(R.string.nav_aplikasi)

      SegmentedTabItem(
        label =
          when (theme) {
            AppTheme.DEFAULT -> berandaLabel
            AppTheme.CYBERPUNK -> berandaLabel.uppercase()
            AppTheme.HACKER -> berandaLabel.lowercase()
          },
        icon = Icons.Rounded.PowerSettingsNew,
        badgeCount = null,
        selected = selectedTab == McpAppSubTab.BERANDA,
        theme = theme,
        tag = "nav_tab_beranda",
        contentDescription = stringResource(R.string.cd_nav_beranda),
        onClick = { onSelectTab(McpAppSubTab.BERANDA) },
        modifier = Modifier.weight(1f),
      )

      SegmentedTabItem(
        label =
          when (theme) {
            AppTheme.DEFAULT -> aplikasiLabel
            AppTheme.CYBERPUNK -> aplikasiLabel.uppercase()
            AppTheme.HACKER -> aplikasiLabel.lowercase()
          },
        icon = Icons.Rounded.Apps,
        badgeCount = activeAppCount,
        selected = selectedTab == McpAppSubTab.APLIKASI,
        theme = theme,
        tag = "nav_tab_aplikasi",
        contentDescription = stringResource(R.string.cd_nav_aplikasi),
        onClick = { onSelectTab(McpAppSubTab.APLIKASI) },
        modifier = Modifier.weight(1f),
      )
    }
  }
}

@Composable
private fun SegmentedTabItem(
  label: String,
  icon: ImageVector,
  badgeCount: Int?,
  selected: Boolean,
  theme: AppTheme,
  tag: String,
  contentDescription: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colorScheme = MaterialTheme.colorScheme
  val isStylized = theme != AppTheme.DEFAULT
  val pillShape = CyberShapes.pill(theme)

  val containerColor by
    animateColorAsState(
      targetValue = if (selected) colorScheme.primaryContainer else Color.Transparent,
      animationSpec = spring(),
      label = "segmentContainer",
    )
  val contentColor by
    animateColorAsState(
      targetValue = if (selected) colorScheme.primary else colorScheme.onSurfaceVariant,
      animationSpec = spring(),
      label = "segmentContent",
    )

  Surface(
    onClick = onClick,
    shape = pillShape,
    color = containerColor,
    border =
      if (selected && isStylized) {
        BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.55f))
      } else {
        null
      },
    modifier = modifier.heightIn(min = 48.dp).testTag(tag),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = contentColor,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = label,
        style =
          if (isStylized) {
            MaterialTheme.typography.labelLarge.copy(
              fontFamily = JetBrainsMonoFontFamily,
              letterSpacing = 0.6.sp,
            )
          } else {
            MaterialTheme.typography.labelLarge
          },
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        color = contentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (badgeCount != null) {
        Spacer(modifier = Modifier.width(6.dp))
        Surface(
          color =
            if (selected) {
              colorScheme.primary.copy(alpha = 0.16f)
            } else {
              colorScheme.surfaceVariant
            },
          shape = CyberShapes.pill(theme),
        ) {
          Text(
            text = "$badgeCount",
            style =
              MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold,
              ),
            color = contentColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
      }
    }
  }
}
