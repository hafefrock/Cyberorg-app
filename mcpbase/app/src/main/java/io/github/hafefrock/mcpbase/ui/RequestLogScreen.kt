package io.github.hafefrock.mcpbase.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.server.RequestLogEntry
import io.github.hafefrock.mcpbase.server.RequestOutcome
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.CyberShapes
import io.github.hafefrock.mcpbase.ui.theme.JetBrainsMonoFontFamily
import io.github.hafefrock.mcpbase.ui.theme.LocalAppTheme
import io.github.hafefrock.mcpbase.ui.theme.themeAtmosphereBackground
import io.github.hafefrock.mcpbase.ui.theme.themeCardAccents

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestLogScreen(
  logs: List<RequestLogEntry>,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isCyberpunk = theme == AppTheme.CYBERPUNK
  val isHacker = theme == AppTheme.HACKER
  val isStylized = isCyberpunk || isHacker

  Scaffold(
    containerColor = colorScheme.background,
    topBar = {
      TopAppBar(
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = if (isStylized) colorScheme.surface else colorScheme.background,
            titleContentColor = if (isStylized) colorScheme.primary else colorScheme.onSurface,
            navigationIconContentColor = colorScheme.onSurface,
          ),
        title = {
          val logTitle = stringResource(R.string.log_screen_title)
          Text(
            text =
              when (theme) {
                AppTheme.DEFAULT -> logTitle
                AppTheme.CYBERPUNK -> "// ${logTitle.uppercase()}"
                AppTheme.HACKER -> "# ${logTitle.lowercase()}"
              },
            style =
              if (isStylized) {
                MaterialTheme.typography.titleLarge.copy(
                  fontFamily = JetBrainsMonoFontFamily,
                  letterSpacing = if (isCyberpunk) 1.sp else 0.6.sp,
                )
              } else {
                MaterialTheme.typography.titleLarge
              },
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("log_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
      )
    },
  ) { innerPadding ->
    Box(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .themeAtmosphereBackground(theme = theme, colorScheme = colorScheme),
      contentAlignment = Alignment.TopCenter,
    ) {
      RequestLogListBody(
        logs = logs,
        modifier = Modifier.fillMaxSize().widthIn(max = 600.dp),
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestLogModalSheet(
  logs: List<RequestLogEntry>,
  onDismiss: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isStylized = theme == AppTheme.CYBERPUNK || theme == AppTheme.HACKER
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    shape = CyberShapes.sheet(theme),
    containerColor = colorScheme.surface,
    contentColor = colorScheme.onSurface,
    dragHandle = { BottomSheetDefaults.DragHandle(color = colorScheme.outline) },
  ) {
    Column(modifier = Modifier.fillMaxWidth().heightIn(min = 320.dp, max = 560.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = stringResource(R.string.log_screen_title),
            style =
              if (isStylized) {
                MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFontFamily)
              } else {
                MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
              },
            color = if (isStylized) colorScheme.primary else colorScheme.onSurface,
          )
          Surface(
            color = colorScheme.surfaceVariant,
            shape = CyberShapes.pill(theme),
          ) {
            Text(
              text = logs.size.toString(),
              style =
                MaterialTheme.typography.labelMedium.copy(
                  fontFamily = JetBrainsMonoFontFamily,
                  fontWeight = FontWeight.SemiBold,
                ),
              color = colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
          }
        }

        IconButton(
          onClick = onDismiss,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("log_back_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.cd_back),
            tint = colorScheme.onSurfaceVariant,
          )
        }
      }

      HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.45f))

      RequestLogListBody(
        logs = logs,
        modifier = Modifier.fillMaxWidth().weight(1f),
      )
    }
  }
}

@Composable
private fun RequestLogListBody(
  logs: List<RequestLogEntry>,
  modifier: Modifier = Modifier,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isStylized = theme == AppTheme.CYBERPUNK || theme == AppTheme.HACKER

  if (logs.isEmpty()) {
    Box(
      modifier = modifier.padding(28.dp),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          modifier =
            Modifier.size(56.dp).background(
              color = colorScheme.surfaceVariant,
              shape =
                if (theme == AppTheme.DEFAULT) {
                  RoundedCornerShape(16.dp)
                } else {
                  CyberShapes.card(theme)
                },
            ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.ReceiptLong,
            contentDescription = null,
            tint = colorScheme.onSurfaceVariant,
            modifier = Modifier.size(28.dp),
          )
        }
        Text(
          text = stringResource(R.string.log_empty_message),
          style =
            if (isStylized) {
              MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily)
            } else {
              MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            },
          color = colorScheme.onSurface,
          textAlign = TextAlign.Center,
        )
        Text(
          text = stringResource(R.string.log_empty_hint),
          style = MaterialTheme.typography.bodySmall,
          color = colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
      }
    }
  } else {
    LazyColumn(
      modifier = modifier,
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(logs) { entry ->
        Surface(
          color = colorScheme.surfaceContainerLow,
          shape = CyberShapes.card(theme),
          border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.65f)),
          modifier =
            Modifier.fillMaxWidth().themeCardAccents(
              theme = theme,
              primaryAccent = colorScheme.primary,
              secondaryAccent = colorScheme.secondary,
            ),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
              Text(
                text = "${entry.method} ${entry.maskedPath}",
                style =
                  MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                  ),
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text =
                  "${entry.durationMs} ms · " +
                    stringResource(
                      when (entry.outcome) {
                        RequestOutcome.SUCCESS -> R.string.request_log_outcome_success
                        RequestOutcome.ERROR -> R.string.request_log_outcome_error
                        RequestOutcome.TIMEOUT -> R.string.request_log_outcome_timeout
                      },
                    ),
                style =
                  if (isStylized) {
                    MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily)
                  } else {
                    MaterialTheme.typography.bodySmall
                  },
                color = colorScheme.onSurfaceVariant,
              )
            }

            val isOk = entry.outcome == RequestOutcome.SUCCESS && entry.status in 200..299
            val statusColor = if (isOk) colorScheme.primary else colorScheme.error
            Surface(
              color = if (isOk) colorScheme.primaryContainer else colorScheme.errorContainer,
              shape = CyberShapes.pill(theme),
            ) {
              Text(
                text = entry.status.toString(),
                style =
                  MaterialTheme.typography.labelMedium.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                  ),
                color = statusColor,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          }
        }
      }
    }
  }
}
