package io.github.hafefrock.mcpbase.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.apps.InstalledAppPickerItem
import io.github.hafefrock.mcpbase.apps.PinnedAppAccessMode
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.CyberShapes
import io.github.hafefrock.mcpbase.ui.theme.JetBrainsMonoFontFamily
import io.github.hafefrock.mcpbase.ui.theme.LocalAppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun InstalledAppLauncherIcon(
  packageName: String?,
  isActive: Boolean,
  theme: AppTheme,
  modifier: Modifier = Modifier.size(36.dp),
) {
  val context = LocalContext.current
  val colorScheme = MaterialTheme.colorScheme
  val iconBitmap by
    produceState<ImageBitmap?>(initialValue = null, packageName) {
      if (packageName.isNullOrBlank()) {
        value = null
      } else {
        value =
          withContext(Dispatchers.IO) {
            runCatching {
              val drawable = context.packageManager.getApplicationIcon(packageName)
              drawableToBitmap(drawable).asImageBitmap()
            }.getOrNull()
          }
      }
    }

  val iconShape =
    if (theme == AppTheme.DEFAULT) RoundedCornerShape(10.dp) else CyberShapes.pill(theme)

  val loaded = iconBitmap
  if (loaded != null) {
    Image(
      bitmap = loaded,
      contentDescription = null,
      modifier = modifier.clip(iconShape),
    )
  } else {
    Box(
      modifier =
        modifier.background(
          color =
            if (isActive) {
              colorScheme.primaryContainer.copy(alpha = 0.85f)
            } else {
              colorScheme.surfaceVariant
            },
          shape = iconShape,
        ),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Rounded.Android,
        contentDescription = null,
        tint = if (isActive) colorScheme.primary else colorScheme.onSurfaceVariant,
        modifier = Modifier.size(18.dp),
      )
    }
  }
}

private fun drawableToBitmap(drawable: Drawable): Bitmap {
  if (drawable is BitmapDrawable && drawable.bitmap != null) {
    return drawable.bitmap
  }
  val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 96
  val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 96
  val size = maxOf(width, height).coerceIn(64, 144)
  val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
  val canvas = Canvas(bitmap)
  drawable.setBounds(0, 0, canvas.width, canvas.height)
  drawable.draw(canvas)
  return bitmap
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PinnedAppPickerSheet(
  apps: List<InstalledAppPickerItem>,
  isLoading: Boolean,
  showSystemApps: Boolean,
  onToggleShowSystemApps: (Boolean) -> Unit,
  onSelectApp: (InstalledAppPickerItem) -> Unit,
  onDismiss: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val theme = LocalAppTheme.current
  val isStylized = theme != AppTheme.DEFAULT
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var searchQuery by remember { mutableStateOf("") }

  val filteredApps =
    remember(apps, searchQuery) {
      val q = searchQuery.trim()
      if (q.isEmpty()) {
        apps
      } else {
        apps.filter {
          it.displayName.contains(q, ignoreCase = true) ||
            it.packageName.contains(q, ignoreCase = true)
        }
      }
    }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    shape = CyberShapes.sheet(theme),
    containerColor = colorScheme.surface,
    contentColor = colorScheme.onSurface,
    dragHandle = { BottomSheetDefaults.DragHandle(color = colorScheme.outline) },
  ) {
    Column(modifier = Modifier.fillMaxWidth().heightIn(min = 380.dp, max = 600.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.pinned_app_picker_title),
          style =
            if (isStylized) {
              MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFontFamily)
            } else {
              MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
            },
          color = if (isStylized) colorScheme.primary else colorScheme.onSurface,
        )
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("pinned_app_picker_close"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.cd_back),
            tint = colorScheme.onSurfaceVariant,
          )
        }
      }

      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        placeholder = { Text(stringResource(R.string.pinned_app_picker_search_hint)) },
        leadingIcon = {
          Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
        },
        singleLine = true,
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag("pinned_app_picker_search"),
      )

      Row(
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.pinned_app_picker_show_system),
          style = MaterialTheme.typography.bodyMedium,
          color = colorScheme.onSurfaceVariant,
        )
        Switch(
          checked = showSystemApps,
          onCheckedChange = onToggleShowSystemApps,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("picker_show_system_switch"),
        )
      }

      HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.45f))

      when {
        isLoading -> {
          Box(
            modifier = Modifier.fillMaxWidth().weight(1f).padding(24.dp),
            contentAlignment = Alignment.Center,
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              CircularProgressIndicator()
              Text(
                text = stringResource(R.string.pinned_app_picker_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.onSurfaceVariant,
              )
            }
          }
        }
        filteredApps.isEmpty() -> {
          Box(
            modifier = Modifier.fillMaxWidth().weight(1f).padding(24.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = stringResource(R.string.pinned_app_picker_empty),
              style = MaterialTheme.typography.bodyMedium,
              color = colorScheme.onSurfaceVariant,
            )
          }
        }
        else -> {
          LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(filteredApps, key = { it.packageName }) { item ->
              Surface(
                color = colorScheme.surfaceContainerLow,
                shape = CyberShapes.card(theme),
                border =
                  BorderStroke(
                    1.dp,
                    if (item.isAlreadyPinned) {
                      colorScheme.primary.copy(alpha = 0.55f)
                    } else {
                      colorScheme.outline.copy(alpha = 0.45f)
                    },
                  ),
                modifier =
                  Modifier.fillMaxWidth()
                    .clickable { onSelectApp(item) }
                    .testTag("picker_item_${item.packageName}"),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  InstalledAppLauncherIcon(
                    packageName = item.packageName,
                    isActive = !item.isSensitive,
                    theme = theme,
                  )
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                      Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                      )
                      if (item.isSensitive) {
                        PickerSmallBadge(
                          text = stringResource(R.string.pinned_app_picker_sensitive_badge),
                          textColor = colorScheme.error,
                          bgColor = colorScheme.errorContainer,
                          theme = theme,
                        )
                      } else if (item.isSystemApp) {
                        PickerSmallBadge(
                          text = stringResource(R.string.pinned_app_picker_system_badge),
                          textColor = colorScheme.onSurfaceVariant,
                          bgColor = colorScheme.surfaceVariant,
                          theme = theme,
                        )
                      }
                      if (item.isAlreadyPinned) {
                        PickerSmallBadge(
                          text = stringResource(R.string.pinned_app_picker_pinned_badge),
                          textColor = colorScheme.primary,
                          bgColor = colorScheme.primaryContainer,
                          theme = theme,
                        )
                      }
                    }
                    Text(
                      text = item.packageName,
                      style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                      color = colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  if (item.isAlreadyPinned) {
                    Icon(
                      imageVector = Icons.Rounded.Check,
                      contentDescription = stringResource(R.string.pinned_app_picker_pinned_badge),
                      tint = colorScheme.primary,
                      modifier = Modifier.size(18.dp),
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
}

@Composable
private fun PickerSmallBadge(
  text: String,
  textColor: androidx.compose.ui.graphics.Color,
  bgColor: androidx.compose.ui.graphics.Color,
  theme: AppTheme,
) {
  Surface(color = bgColor, shape = CyberShapes.pill(theme)) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = textColor,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
    )
  }
}

@Composable
internal fun PinUserAppConfirmDialog(
  app: InstalledAppPickerItem,
  initialMode: PinnedAppAccessMode,
  accessibilityEnabled: Boolean,
  onConfirm: (PinnedAppAccessMode, String) -> Unit,
  onDismiss: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val effectiveInitial =
    if (app.isSensitive) PinnedAppAccessMode.LAUNCH_AND_INTENT else initialMode
  var selectedMode by remember(app.packageName) { mutableStateOf(effectiveInitial) }
  var customNote by remember(app.packageName) { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = colorScheme.surface,
    titleContentColor = colorScheme.onSurface,
    textContentColor = colorScheme.onSurfaceVariant,
    title = { Text(stringResource(R.string.pinned_app_confirm_title, app.displayName)) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = app.packageName,
          style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
          color = colorScheme.onSurfaceVariant,
        )

        if (app.isSensitive) {
          Surface(
            color = colorScheme.errorContainer,
            shape = RoundedCornerShape(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(10.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.Top,
            ) {
              Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = stringResource(R.string.pinned_app_sensitive_warning),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onErrorContainer,
              )
            }
          }
        }

        Text(
          text = stringResource(R.string.pinned_app_access_mode_label),
          style = MaterialTheme.typography.labelLarge,
          color = colorScheme.onSurface,
        )

        AccessModeRadioOption(
          title = stringResource(R.string.pinned_app_mode_launch),
          description = stringResource(R.string.pinned_app_mode_launch_desc),
          selected = selectedMode == PinnedAppAccessMode.LAUNCH_AND_INTENT,
          enabled = true,
          onClick = { selectedMode = PinnedAppAccessMode.LAUNCH_AND_INTENT },
        )
        AccessModeRadioOption(
          title = stringResource(R.string.pinned_app_mode_read),
          description = stringResource(R.string.pinned_app_mode_read_desc),
          selected = selectedMode == PinnedAppAccessMode.READ_ONLY,
          enabled = !app.isSensitive,
          onClick = { selectedMode = PinnedAppAccessMode.READ_ONLY },
        )
        AccessModeRadioOption(
          title = stringResource(R.string.pinned_app_mode_interactive),
          description = stringResource(R.string.pinned_app_mode_interactive_desc),
          selected = selectedMode == PinnedAppAccessMode.INTERACTIVE,
          enabled = !app.isSensitive,
          onClick = { selectedMode = PinnedAppAccessMode.INTERACTIVE },
        )

        if (!accessibilityEnabled &&
          !app.isSensitive &&
          selectedMode != PinnedAppAccessMode.LAUNCH_AND_INTENT
        ) {
          Text(
            text = stringResource(R.string.pinned_app_accessibility_hint),
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.primary,
          )
        }

        Spacer(modifier = Modifier.height(2.dp))
        OutlinedTextField(
          value = customNote,
          onValueChange = { customNote = it },
          label = { Text(stringResource(R.string.pinned_app_note_label)) },
          placeholder = { Text(stringResource(R.string.pinned_app_note_hint)) },
          maxLines = 3,
          modifier = Modifier.fillMaxWidth().testTag("pinned_app_note_input"),
        )
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = 48.dp),
      ) {
        Text(stringResource(R.string.dialog_cancel), color = colorScheme.onSurfaceVariant)
      }
    },
    confirmButton = {
      TextButton(
        onClick = { onConfirm(selectedMode, customNote) },
        modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_pin_user_app_button"),
      ) {
        Text(stringResource(R.string.pinned_app_add_confirm), color = colorScheme.primary)
      }
    },
  )
}

@Composable
private fun AccessModeRadioOption(
  title: String,
  description: String,
  selected: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(8.dp))
        .clickable(enabled = enabled, onClick = onClick)
        .padding(vertical = 4.dp),
    verticalAlignment = Alignment.Top,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    RadioButton(
      selected = selected,
      onClick = if (enabled) onClick else null,
      enabled = enabled,
    )
    Column(modifier = Modifier.weight(1f).padding(top = 6.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
          color = if (enabled) colorScheme.onSurface else colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        )
        if (!enabled) {
          Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            tint = colorScheme.error.copy(alpha = 0.7f),
            modifier = Modifier.size(14.dp),
          )
        }
      }
      Text(
        text = description,
        style = MaterialTheme.typography.bodySmall,
        color =
          if (enabled) {
            colorScheme.onSurfaceVariant
          } else {
            colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
          },
      )
    }
  }
}

@Composable
internal fun EditPinnedAppNoteDialog(
  appName: String,
  initialNote: String,
  onSave: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  var draft by remember(initialNote) { mutableStateOf(initialNote) }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = colorScheme.surface,
    titleContentColor = colorScheme.onSurface,
    title = { Text("$appName · ${stringResource(R.string.pinned_app_edit_note_button)}") },
    text = {
      OutlinedTextField(
        value = draft,
        onValueChange = { draft = it },
        label = { Text(stringResource(R.string.pinned_app_note_label)) },
        placeholder = { Text(stringResource(R.string.pinned_app_note_hint)) },
        maxLines = 4,
        modifier = Modifier.fillMaxWidth().testTag("edit_pinned_app_note_input"),
      )
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = 48.dp),
      ) {
        Text(stringResource(R.string.dialog_cancel), color = colorScheme.onSurfaceVariant)
      }
    },
    confirmButton = {
      TextButton(
        onClick = { onSave(draft) },
        modifier = Modifier.heightIn(min = 48.dp).testTag("save_pinned_app_note_button"),
      ) {
        Text(stringResource(R.string.pinned_app_save_config), color = colorScheme.primary)
      }
    },
  )
}
