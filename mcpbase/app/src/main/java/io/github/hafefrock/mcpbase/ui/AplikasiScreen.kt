package io.github.hafefrock.mcpbase.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.apps.McpAppSummary
import io.github.hafefrock.mcpbase.connector.ExternalConnectorCandidate
import io.github.hafefrock.mcpbase.connector.ExternalConnectorDiscoveryUiState
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.CyberShapes
import io.github.hafefrock.mcpbase.ui.theme.JetBrainsMonoFontFamily
import io.github.hafefrock.mcpbase.ui.theme.LocalAppTheme
import io.github.hafefrock.mcpbase.ui.theme.themeAtmosphereBackground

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
  showHeader: Boolean = false,
  applyBackground: Boolean = true,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isCyberpunk = theme == AppTheme.CYBERPUNK
  val isHacker = theme == AppTheme.HACKER
  val isStylized = isCyberpunk || isHacker
  var candidateForConsent by remember { mutableStateOf<ExternalConnectorCandidate?>(null) }

  val rootModifier =
    if (applyBackground) {
      Modifier.fillMaxSize().themeAtmosphereBackground(theme = theme, colorScheme = colorScheme)
    } else {
      Modifier.fillMaxSize()
    }

  Box(
    modifier = rootModifier,
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(modifier = Modifier.fillMaxSize().widthIn(max = 600.dp)) {
      Column(
        modifier =
          Modifier.fillMaxWidth().padding(
            start = 16.dp,
            end = 16.dp,
            top = if (showHeader) 20.dp else 14.dp,
            bottom = 8.dp,
          ),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        if (showHeader) {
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
        }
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
              MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily)
            } else {
              MaterialTheme.typography.bodySmall
            },
          color = colorScheme.onSurfaceVariant,
        )
      }

      LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        item(key = "apps_group") {
          UnifiedAppsListCard(
            apps = apps,
            theme = theme,
            selectedSafFolderName = selectedSafFolderName,
            allFilesGranted = allFilesGranted,
            onToggleApp = onToggleApp,
            onPickSafFolder = onPickSafFolder,
            onRevokeExternalConnector = onRevokeExternalConnector,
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
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("add_app_button"),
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

        item(key = "external_discovery") {
          CollapsibleExternalConnectorsSection(
            state = externalConnectorDiscoveryUiState,
            theme = theme,
            onReviewCandidate = { candidateForConsent = it },
            onRejectCandidate = onRejectExternalConnector,
          )
        }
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
