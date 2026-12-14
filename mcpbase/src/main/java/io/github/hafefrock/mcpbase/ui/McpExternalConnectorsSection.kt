package io.github.hafefrock.mcpbase.ui

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.connector.ExternalConnectorCandidate
import io.github.hafefrock.mcpbase.connector.ExternalConnectorDiscoveryUiState
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.CyberShapes
import io.github.hafefrock.mcpbase.ui.theme.JetBrainsMonoFontFamily
import io.github.hafefrock.mcpbase.ui.theme.themeCardAccents
import java.util.Date

@Composable
internal fun CollapsibleExternalConnectorsSection(
  state: ExternalConnectorDiscoveryUiState,
  theme: AppTheme,
  approvedConnectorIds: Set<String> = emptySet(),
  onReviewCandidate: (ExternalConnectorCandidate) -> Unit,
  onRejectCandidate: (ExternalConnectorCandidate) -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val isStylized = theme != AppTheme.DEFAULT
  val result = state.result
  // Hasil pindai selalu memuat semua connector yang ditemukan, termasuk yang sudah disetujui.
  // Kartu "Tinjau/Tolak" hanya untuk yang belum disetujui; yang sudah disetujui diurus lewat
  // daftar aplikasi (saklar dan cabut persetujuan).
  val pendingCandidates =
    result?.candidates.orEmpty().filterNot { it.connectorId in approvedConnectorIds }
  val hasImmediateItems =
    state.isScanning ||
      (result != null && (result.candidates.isNotEmpty() || result.issues.isNotEmpty()))
  var historyExpanded by rememberSaveable { mutableStateOf(false) }

  val historyCount =
    state.cachedToolLists.size + state.discoveredConnectorSnapshots.size
  val noneCapabilitiesLabel = stringResource(R.string.external_connector_capabilities_none)
  val unknownPackageLabel = stringResource(R.string.external_connector_unknown_package)

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if (state.isScanning) {
      Surface(
        color = colorScheme.surface,
        shape = CyberShapes.card(theme),
        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = stringResource(R.string.aplikasi_external_scanning),
          style =
            if (isStylized) {
              MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily)
            } else {
              MaterialTheme.typography.bodyMedium
            },
          color = colorScheme.primary,
          modifier = Modifier.padding(16.dp),
        )
      }
    }

    pendingCandidates.forEach { candidate ->
      val issueReason = result?.issues?.firstOrNull {
        it.packageName == candidate.packageName || it.connectorId == candidate.connectorId
      }?.reason
      val capsText = candidate.capabilities.sorted().joinToString().ifBlank { noneCapabilitiesLabel }
      Surface(
        color = colorScheme.surface,
        shape = CyberShapes.card(theme),
        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.5f)),
        modifier =
          Modifier.fillMaxWidth().themeCardAccents(
            theme = theme,
            primaryAccent = colorScheme.primary,
            secondaryAccent = colorScheme.secondary,
          ),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = candidate.displayName,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colorScheme.onSurface,
          )
          Text(
            text = stringResource(R.string.external_connector_package_format, candidate.packageName),
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.onSurfaceVariant,
          )
          Text(
            text =
              stringResource(
                R.string.external_connector_version_format,
                candidate.versionName,
                candidate.versionCode,
              ),
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.onSurfaceVariant,
          )
          Text(
            text = stringResource(R.string.external_connector_signer_format, candidate.signerSha256),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
            color = colorScheme.onSurfaceVariant,
          )
          Text(
            text = stringResource(R.string.external_connector_capabilities_format, capsText),
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.onSurfaceVariant,
          )
          issueReason?.let {
            Text(
              text = stringResource(R.string.external_connector_issue_format, it),
              color = colorScheme.error,
              style = MaterialTheme.typography.bodySmall,
            )
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
              onClick = { onReviewCandidate(candidate) },
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Text(stringResource(R.string.aplikasi_external_review_button))
            }
            TextButton(
              onClick = { onRejectCandidate(candidate) },
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Text(
                text = stringResource(R.string.aplikasi_external_reject_button),
                color = colorScheme.onSurfaceVariant,
              )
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
            text =
              stringResource(
                R.string.external_connector_unusable_format,
                issue.packageName.ifBlank { unknownPackageLabel },
              ),
            style = MaterialTheme.typography.titleSmall,
            color = colorScheme.onErrorContainer,
          )
          issue.connectorId?.let {
            Text(
              text = stringResource(R.string.external_connector_id_format, it),
              style = MaterialTheme.typography.bodySmall,
              color = colorScheme.onErrorContainer,
            )
          }
          Text(
            text = issue.reason,
            color = colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodySmall,
          )
        }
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
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .heightIn(min = 54.dp)
              .clickable { historyExpanded = !historyExpanded }
              .padding(horizontal = 16.dp, vertical = 12.dp)
              .testTag("external_history_toggle"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Extension,
            contentDescription = null,
            tint = colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.mcp_external_section_title),
              style =
                if (isStylized) {
                  MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Medium,
                  )
                } else {
                  MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                },
              color = colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (historyCount > 0) {
              Text(
                text = "$historyCount",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = colorScheme.onSurfaceVariant,
              )
            }
          }
          Icon(
            imageVector = if (historyExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = stringResource(R.string.cd_toggle_external_history),
            tint = colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
          )
        }

        AnimatedVisibility(visible = historyExpanded) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.45f))

            if (!hasImmediateItems && result == null) {
              Text(
                text = stringResource(R.string.aplikasi_external_no_scan_yet),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
              )
            } else if (
              result != null &&
                result.candidates.isEmpty() &&
                result.issues.isEmpty() &&
                !state.isScanning
            ) {
              Text(
                text = stringResource(R.string.aplikasi_external_none_found),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
              )
            }

            if (state.cachedToolLists.isNotEmpty()) {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = stringResource(R.string.aplikasi_external_cached_tools_title),
                  style = MaterialTheme.typography.titleSmall,
                  color = colorScheme.onSurface,
                )
                Text(
                  text = stringResource(R.string.aplikasi_external_cached_tools_desc),
                  style = MaterialTheme.typography.bodySmall,
                  color = colorScheme.onSurfaceVariant,
                )
                state.cachedToolLists.forEach { cached ->
                  Spacer(modifier = Modifier.height(2.dp))
                  Text(
                    text = "${cached.connectorId} · ${cached.packageName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurface,
                  )
                  Text(
                    text =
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
                    text =
                      stringResource(
                        R.string.aplikasi_external_last_updated_format,
                        DateFormat.format("dd MMM yyyy, HH:mm", Date(cached.fetchedAtEpochMillis))
                          .toString(),
                      ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                  )
                }
              }
            }

            if (state.discoveredConnectorSnapshots.isNotEmpty()) {
              if (state.cachedToolLists.isNotEmpty()) {
                HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.35f))
              }
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = stringResource(R.string.aplikasi_external_history_title),
                  style = MaterialTheme.typography.titleSmall,
                  color = colorScheme.onSurface,
                )
                Text(
                  text = stringResource(R.string.aplikasi_external_history_desc),
                  style = MaterialTheme.typography.bodySmall,
                  color = colorScheme.onSurfaceVariant,
                )
                state.discoveredConnectorSnapshots.forEach { snapshot ->
                  Spacer(modifier = Modifier.height(2.dp))
                  Text(
                    text = snapshot.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurface,
                  )
                  Text(
                    text = "${snapshot.connectorId} · ${snapshot.packageName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text =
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
                    text =
                      stringResource(
                        R.string.aplikasi_external_last_seen_format,
                        DateFormat.format("dd MMM yyyy, HH:mm", Date(snapshot.lastSeenEpochMillis))
                          .toString(),
                      ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun ExternalConsentDialog(
  candidate: ExternalConnectorCandidate,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val noneLabel = stringResource(R.string.external_connector_capabilities_none)
  val capsText = candidate.capabilities.sorted().joinToString().ifBlank { noneLabel }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = colorScheme.surface,
    titleContentColor = colorScheme.onSurface,
    textContentColor = colorScheme.onSurfaceVariant,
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
        onClick = onConfirm,
        modifier = Modifier.heightIn(min = 48.dp),
      ) {
        Text(stringResource(R.string.dialog_external_consent_confirm))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = 48.dp),
      ) {
        Text(stringResource(R.string.dialog_cancel))
      }
    },
  )
}
