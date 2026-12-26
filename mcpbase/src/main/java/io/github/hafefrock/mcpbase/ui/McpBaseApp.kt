package io.github.hafefrock.mcpbase.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.server.ServerStatus
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.McpBaseTheme
import io.github.hafefrock.mcpbase.ui.theme.themeAtmosphereBackground
import kotlinx.coroutines.launch

@Composable
fun McpBaseApp(
  viewModel: McpBaseViewModel = viewModel(),
  contentWindowInsets: WindowInsets = WindowInsets.safeDrawing,
  showSettingsTab: Boolean = true,
  onOpenMenu: (() -> Unit)? = null,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val lifecycleOwner = LocalLifecycleOwner.current

  DisposableEffect(lifecycleOwner, viewModel) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.refreshSpecialPermissions()
        viewModel.scanExternalConnectors()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  var selectedSubTab by rememberSaveable { mutableStateOf(McpAppSubTab.BERANDA) }
  var showSettingsPage by rememberSaveable { mutableStateOf(false) }
  if (!showSettingsTab && showSettingsPage) {
    showSettingsPage = false
  }
  var showRequestLogs by rememberSaveable { mutableStateOf(false) }

  BackHandler(enabled = showSettingsTab && showSettingsPage && !showRequestLogs) {
    showSettingsPage = false
  }
  BackHandler(
    enabled =
      selectedSubTab == McpAppSubTab.APLIKASI &&
        !(showSettingsTab && showSettingsPage) &&
        !showRequestLogs,
  ) {
    selectedSubTab = McpAppSubTab.BERANDA
  }

  val tokenRecoveredMsg = stringResource(R.string.token_recovered_snackbar)

  LaunchedEffect(viewModel) {
    if (viewModel.consumeTokenRecoveryNotice()) {
      snackbarHostState.showSnackbar(tokenRecoveredMsg)
    }
    viewModel.events.collect { message -> snackbarHostState.showSnackbar(message) }
  }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
      viewModel.onNotificationPermissionResult(granted)
      viewModel.setServerRunning(true)
    }

  val safFolderPickerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
      if (uri != null) {
        viewModel.onSafFolderSelected(uri) { folderName ->
          context.getString(R.string.aplikasi_folder_selected_snackbar, folderName)
        }
      }
    }

  val onPowerToggle: (Boolean) -> Unit = { enable ->
    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      if (granted) {
        viewModel.onNotificationPermissionResult(true)
        viewModel.setServerRunning(true)
      } else {
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    } else {
      viewModel.setServerRunning(enable)
    }
  }

  val urlCopiedMsg = stringResource(R.string.tunnel_url_copied_snackbar)
  val localUrlCopiedMsg = stringResource(R.string.mcp_local_url_copied_snackbar)
  McpBaseTheme(appTheme = uiState.selectedTheme) {
    if (showRequestLogs) {
      RequestLogScreen(
        logs = uiState.requestLogs,
        onBack = { showRequestLogs = false },
      )
    } else {
      val colorScheme = MaterialTheme.colorScheme
      Scaffold(
        containerColor = colorScheme.background,
        contentWindowInsets = contentWindowInsets,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
          if (showSettingsTab && showSettingsPage) {
            Column(modifier = Modifier.fillMaxSize()) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                IconButton(
                  onClick = { showSettingsPage = false },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = colorScheme.onSurface,
                  )
                }
                Text(
                  text = stringResource(R.string.pengaturan_title),
                  style = MaterialTheme.typography.titleLarge,
                  color = colorScheme.onSurface,
                )
              }
              HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.5f))
              Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                McpSettingsContent(
                  uiState = uiState,
                  viewModel = viewModel,
                  snackbarHostState = snackbarHostState,
                  showHeader = false,
                  onOpenRequestLogs = { showRequestLogs = true },
                )
              }
            }
          } else {
            val isHacker = uiState.selectedTheme == AppTheme.HACKER
            val isServerActive =
              uiState.serverState.status == ServerStatus.RUNNING ||
                uiState.serverState.status == ServerStatus.STARTING
            val activeApps = remember(uiState.apps) { uiState.apps.filter { it.isActive } }
            val matrixPhase =
              if (isHacker) {
                val transition = rememberInfiniteTransition(label = "shellHackerMatrix")
                val animated by
                  transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1.25f,
                    animationSpec =
                      infiniteRepeatable(
                        animation = tween(durationMillis = 5500, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart,
                      ),
                    label = "shellMatrixPhase",
                  )
                animated
              } else {
                0.25f
              }

            Column(
              modifier =
                Modifier.fillMaxSize().themeAtmosphereBackground(
                  theme = uiState.selectedTheme,
                  colorScheme = colorScheme,
                  activeBoost = isServerActive,
                  matrixPhase = matrixPhase,
                ),
            ) {
              McpAppShellHeader(
                selectedTab = selectedSubTab,
                activeAppCount = activeApps.size,
                onSelectTab = { selectedSubTab = it },
                onOpenMenu = onOpenMenu,
                onOpenSettings =
                  if (showSettingsTab) {
                    { showSettingsPage = true }
                  } else {
                    null
                  },
              )

              Crossfade(
                targetState = selectedSubTab,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                label = "mcpSubTabCrossfade",
              ) { tab ->
                when (tab) {
                  McpAppSubTab.BERANDA ->
                    BerandaScreen(
                      uiState = uiState,
                      onTogglePower = onPowerToggle,
                      onCopyPublicUrl = { url ->
                        SensitiveClipboard.copyPlain(context, "McpBase Public URL", url)
                        scope.launch { snackbarHostState.showSnackbar(urlCopiedMsg) }
                      },
                      onCopyLocalUrl = { url ->
                        SensitiveClipboard.copyPlain(context, "McpBase Local URL", url)
                        scope.launch { snackbarHostState.showSnackbar(localUrlCopiedMsg) }
                      },
                      onCopyPreset = { preset ->
                        val payload = viewModel.formatClientPreset(preset)
                        SensitiveClipboard.copySensitive(context, "McpBase ${preset.label}", payload)
                        val msg = context.getString(R.string.preset_copied_snackbar, preset.label)
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                      },
                      onTestConnection = viewModel::testSelfConnection,
                    )

                  McpAppSubTab.APLIKASI ->
                    AplikasiScreen(
                      apps = uiState.apps,
                      selectedSafFolderName = uiState.selectedSafFolderName,
                      allFilesGranted = uiState.specialPermissions.allFilesGranted,
                      accessibilityEnabled = uiState.specialPermissions.accessibilityEnabled,
                      externalConnectorDiscoveryUiState = uiState.externalConnectorDiscoveryUiState,
                      pinnedAppsPreferences = uiState.pinnedAppsPreferences,
                      pickerApps = uiState.pickerApps,
                      pickerLoading = uiState.pickerLoading,
                      onToggleApp = { app, active ->
                        when {
                          app.isUserApp -> viewModel.setPinnedUserAppEnabled(app.id, active)
                          app.isExternal -> viewModel.setExternalConnectorEnabled(app.id, active)
                          else -> viewModel.setAppActive(app.id, active)
                        }
                      },
                      onPickSafFolder = { safFolderPickerLauncher.launch(null) },
                      onAddAppClick = viewModel::scanExternalConnectors,
                      onOpenUserAppPicker = viewModel::loadPickerApps,
                      onToggleShowSystemApps = { show ->
                        viewModel.setShowSystemAppsInPicker(show)
                        viewModel.loadPickerApps()
                      },
                      onPinUserApp = viewModel::pinUserApp,
                      onUpdatePinnedUserApp = viewModel::updatePinnedUserAppConfig,
                      onRemovePinnedUserApp = viewModel::unpinUserApp,
                      onApproveExternalConnector = viewModel::approveExternalConnector,
                      onRejectExternalConnector = { candidate ->
                        viewModel.rejectExternalConnector(candidate.connectorId)
                      },
                      onRevokeExternalConnector = viewModel::revokeExternalConnector,
                      showHeader = false,
                      applyBackground = false,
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
fun McpSettingsScreen(
  viewModel: McpBaseViewModel = viewModel(),
  contentWindowInsets: WindowInsets = WindowInsets(0, 0, 0, 0),
  showHeader: Boolean = false,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val lifecycleOwner = LocalLifecycleOwner.current

  DisposableEffect(lifecycleOwner, viewModel) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.refreshSpecialPermissions()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  var showRequestLogs by rememberSaveable { mutableStateOf(false) }

  LaunchedEffect(viewModel) {
    viewModel.events.collect { message -> snackbarHostState.showSnackbar(message) }
  }

  McpBaseTheme(appTheme = uiState.selectedTheme) {
    if (showRequestLogs && showHeader) {
      RequestLogScreen(
        logs = uiState.requestLogs,
        onBack = { showRequestLogs = false },
      )
    } else {
      Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = contentWindowInsets,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
          McpSettingsContent(
            uiState = uiState,
            viewModel = viewModel,
            snackbarHostState = snackbarHostState,
            showHeader = showHeader,
            onOpenRequestLogs = { showRequestLogs = true },
          )
        }
      }
      if (showRequestLogs) {
        RequestLogModalSheet(
          logs = uiState.requestLogs,
          onDismiss = { showRequestLogs = false },
        )
      }
    }
  }
}

/** Pengaturan MCP tanpa gulir sendiri, untuk ditaruh di dalam halaman Pengaturan gabungan. */
@Composable
fun McpSettingsSection(viewModel: McpBaseViewModel = viewModel()) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }
  val lifecycleOwner = LocalLifecycleOwner.current
  var showRequestLogs by rememberSaveable { mutableStateOf(false) }

  DisposableEffect(lifecycleOwner, viewModel) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.refreshSpecialPermissions()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(viewModel) {
    viewModel.events.collect { message -> snackbarHostState.showSnackbar(message) }
  }

  // Di dalam daftar pengaturan tidak ada tempat snackbar, jadi pesannya tampil sebagai toast.
  val message = snackbarHostState.currentSnackbarData
  LaunchedEffect(message) {
    message?.let {
      Toast.makeText(context, it.visuals.message, Toast.LENGTH_SHORT).show()
      it.dismiss()
    }
  }

  McpBaseTheme(appTheme = uiState.selectedTheme) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
      McpSettingsContent(
        uiState = uiState,
        viewModel = viewModel,
        snackbarHostState = snackbarHostState,
        showHeader = false,
        onOpenRequestLogs = { showRequestLogs = true },
        embedded = true,
      )
    }
    if (showRequestLogs) {
      RequestLogModalSheet(
        logs = uiState.requestLogs,
        onDismiss = { showRequestLogs = false },
      )
    }
  }
}

@Composable
private fun McpSettingsContent(
  uiState: McpBaseUiState,
  viewModel: McpBaseViewModel,
  snackbarHostState: SnackbarHostState,
  showHeader: Boolean,
  onOpenRequestLogs: () -> Unit,
  embedded: Boolean = false,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val sshKeyResetMsg = stringResource(R.string.ssh_key_reset_snackbar)
  val tokenCopiedMsg = stringResource(R.string.token_copied_snackbar)
  val tokenRegeneratedMsg = stringResource(R.string.token_regenerated_snackbar)
  val manualUrlSavedMsg = stringResource(R.string.manual_url_saved_snackbar)
  val zrokSavedMsg = stringResource(R.string.zrok_saved_snackbar)
  val zrokInvalidNameMsg = stringResource(R.string.zrok_invalid_name_snackbar)

  PengaturanScreen(
    uiState = uiState,
    onSelectTunnelProvider = viewModel::selectTunnelProvider,
    onSaveManualUrl = { url ->
      viewModel.saveManualTunnelUrl(url)
      scope.launch { snackbarHostState.showSnackbar(manualUrlSavedMsg) }
    },
    onSaveZrokCredentials = { token, name ->
      viewModel.saveZrokCredentials(token, name, zrokSavedMsg, zrokInvalidNameMsg)
    },
    onResetSshHostKey = { viewModel.resetSshHostKey(sshKeyResetMsg) },
    onCopyToken = {
      val raw = viewModel.getRawTokenForCopy()
      SensitiveClipboard.copySensitive(context, "McpBase Token", raw)
      scope.launch { snackbarHostState.showSnackbar(tokenCopiedMsg) }
    },
    onRegenerateToken = {
      viewModel.regenerateToken()
      scope.launch { snackbarHostState.showSnackbar(tokenRegeneratedMsg) }
    },
    onOpenRequestLogs = onOpenRequestLogs,
    onOpenAccessibilitySettings = {
      openSystemSettings(context, Settings.ACTION_ACCESSIBILITY_SETTINGS)
    },
    onOpenUsageStatsSettings = {
      openSystemSettings(
        context,
        Settings.ACTION_USAGE_ACCESS_SETTINGS,
        withPackageUri = true,
        fallbackAction = Settings.ACTION_USAGE_ACCESS_SETTINGS,
      )
    },
    onOpenWriteSettings = {
      openSystemSettings(
        context,
        Settings.ACTION_MANAGE_WRITE_SETTINGS,
        withPackageUri = true,
        fallbackAction = Settings.ACTION_MANAGE_WRITE_SETTINGS,
      )
    },
    onSelectDefaultPinnedAccessMode = viewModel::setDefaultPinnedAccessMode,
    onSetShowSystemAppsInPicker = viewModel::setShowSystemAppsInPicker,
    showHeader = showHeader,
    embedded = embedded,
  )
}

private fun openSystemSettings(
  context: Context,
  action: String,
  withPackageUri: Boolean = false,
  fallbackAction: String = Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
) {
  val pkgUri = Uri.fromParts("package", context.packageName, null)
  val primary =
    Intent(action).apply {
      if (withPackageUri) data = pkgUri
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  val launchedPrimary = runCatching { context.startActivity(primary) }.isSuccess
  if (!launchedPrimary) {
    val fallback =
      Intent(fallbackAction).apply {
        if (fallbackAction == Settings.ACTION_APPLICATION_DETAILS_SETTINGS) {
          data = pkgUri
        }
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    runCatching { context.startActivity(fallback) }
  }
}
