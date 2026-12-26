package io.github.hafefrock.mcpbase.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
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
import io.github.hafefrock.mcpbase.ui.theme.LocalAppTheme
import io.github.hafefrock.mcpbase.ui.theme.themeCardAccents

internal enum class McpAppSubTab {
  BERANDA,
  APLIKASI,
}

@Composable
internal fun McpAppShellHeader(
  selectedTab: McpAppSubTab,
  activeAppCount: Int,
  onSelectTab: (McpAppSubTab) -> Unit,
  onOpenSettings: (() -> Unit)?,
  onOpenMenu: (() -> Unit)? = null,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current

  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .widthIn(max = 600.dp)
          .padding(horizontal = 4.dp, vertical = 4.dp)
          .heightIn(min = 48.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (onOpenMenu != null) {
        IconButton(onClick = onOpenMenu, modifier = Modifier.testTag("header_menu_button")) {
          Icon(imageVector = Icons.Rounded.Menu, contentDescription = "Buka menu")
        }
      }
      Text(
        text = stringResource(R.string.mcp_title),
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = colorScheme.onSurface,
        modifier = Modifier.weight(1f).padding(start = if (onOpenMenu != null) 4.dp else 12.dp),
      )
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

    Box(modifier = Modifier.widthIn(max = 600.dp).padding(horizontal = 16.dp)) {
      McpTopSegmentedSwitcher(
        selectedTab = selectedTab,
        activeAppCount = activeAppCount,
        theme = theme,
        onSelectTab = onSelectTab,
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
      val berandaLabel = stringResource(R.string.mcp_tab_server)
      val aplikasiLabel = "${stringResource(R.string.nav_aplikasi)} · $activeAppCount"

      SegmentedTabItem(
        label =
          when (theme) {
            AppTheme.DEFAULT -> berandaLabel
            AppTheme.CYBERPUNK -> berandaLabel.uppercase()
            AppTheme.HACKER -> berandaLabel.lowercase()
          },
        selected = selectedTab == McpAppSubTab.BERANDA,
        theme = theme,
        tag = "nav_tab_beranda",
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
        selected = selectedTab == McpAppSubTab.APLIKASI,
        theme = theme,
        tag = "nav_tab_aplikasi",
        onClick = { onSelectTab(McpAppSubTab.APLIKASI) },
        modifier = Modifier.weight(1f),
      )
    }
  }
}

@Composable
private fun SegmentedTabItem(
  label: String,
  selected: Boolean,
  theme: AppTheme,
  tag: String,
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
    }
  }
}
