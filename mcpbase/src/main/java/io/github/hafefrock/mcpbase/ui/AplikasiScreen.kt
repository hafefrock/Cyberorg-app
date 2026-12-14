package io.github.hafefrock.mcpbase.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import io.github.hafefrock.mcpbase.apps.InstalledAppPickerItem
import io.github.hafefrock.mcpbase.apps.McpAppSummary
import io.github.hafefrock.mcpbase.apps.PinnedAppAccessMode
import io.github.hafefrock.mcpbase.apps.PinnedAppsPreferences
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
  accessibilityEnabled: Boolean = false,
  externalConnectorDiscoveryUiState: ExternalConnectorDiscoveryUiState,
  pinnedAppsPreferences: PinnedAppsPreferences = PinnedAppsPreferences(),
  pickerApps: List<InstalledAppPickerItem> = emptyList(),
  pickerLoading: Boolean = false,
  onToggleApp: (McpAppSummary, Boolean) -> Unit,
  onPickSafFolder: () -> Unit,
  onAddAppClick: () -> Unit,
  onOpenUserAppPicker: () -> Unit = {},
  onToggleShowSystemApps: (Boolean) -> Unit = {},
  onPinUserApp: (
    packageName: String,
    displayName: String,
    accessMode: PinnedAppAccessMode,
    customNote: String,
  ) -> Unit = { _, _, _, _ -> },
  onUpdatePinnedUserApp: (appId: String, mode: PinnedAppAccessMode, note: String) -> Unit = { _, _, _ -> },
  onRemovePinnedUserApp: (String) -> Unit = {},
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
  var showPickerSheet by remember { mutableStateOf(false) }
  var pickerItemToConfirm by remember { mutableStateOf<InstalledAppPickerItem?>(null) }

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
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        item(key = "apps_group") {
          UnifiedAppsListCard(
            apps = apps,
            theme = theme,
            selectedSafFolderName = selectedSafFolderName,
            allFilesGranted = allFilesGranted,
            accessibilityEnabled = accessibilityEnabled,
            onToggleApp = onToggleApp,
            onPickSafFolder = onPickSafFolder,
            onRevokeExternalConnector = onRevokeExternalConnector,
            onUpdatePinnedUserApp = onUpdatePinnedUserApp,
            onRemovePinnedUserApp = onRemovePinnedUserApp,
          )
        }

        item(key = "add_user_app_button") {
          val addPhoneAppLabel = stringResource(R.string.aplikasi_add_user_app_button)
          Button(
            onClick = {
              onOpenUserAppPicker()
              showPickerSheet = true
            },
            shape = CyberShapes.button(theme),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = colorScheme.primary,
                contentColor = colorScheme.onPrimary,
              ),
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("add_pinned_app_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Add,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text =
                when (theme) {
                  AppTheme.DEFAULT -> addPhoneAppLabel
                  AppTheme.CYBERPUNK -> "+ ${addPhoneAppLabel.uppercase()}"
                  AppTheme.HACKER -> "+ ${addPhoneAppLabel.lowercase()}"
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
            )
          }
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
          val approvedConnectorIds =
            remember(apps) { apps.filter { it.isExternal && it.isTrusted }.map { it.id }.toSet() }
          CollapsibleExternalConnectorsSection(
            state = externalConnectorDiscoveryUiState,
            theme = theme,
            approvedConnectorIds = approvedConnectorIds,
            onReviewCandidate = { candidateForConsent = it },
            onRejectCandidate = onRejectExternalConnector,
          )
        }
      }
    }
  }

  if (showPickerSheet) {
    PinnedAppPickerSheet(
      apps = pickerApps,
      isLoading = pickerLoading,
      showSystemApps = pinnedAppsPreferences.showSystemAppsInPicker,
      onToggleShowSystemApps = { show ->
        onToggleShowSystemApps(show)
      },
      onSelectApp = { picked ->
        showPickerSheet = false
        pickerItemToConfirm = picked
      },
      onDismiss = { showPickerSheet = false },
    )
  }

  pickerItemToConfirm?.let { candidate ->
    PinUserAppConfirmDialog(
      app = candidate,
      initialMode = pinnedAppsPreferences.defaultAccessMode,
      accessibilityEnabled = accessibilityEnabled,
      onConfirm = { mode, note ->
        pickerItemToConfirm = null
        onPinUserApp(candidate.packageName, candidate.displayName, mode, note)
      },
      onDismiss = { pickerItemToConfirm = null },
    )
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
