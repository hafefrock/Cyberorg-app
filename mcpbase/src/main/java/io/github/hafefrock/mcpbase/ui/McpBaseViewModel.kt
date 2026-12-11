package io.github.hafefrock.mcpbase.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.hafefrock.mcpbase.McpBaseRuntime
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.apps.FilesMcpApp
import io.github.hafefrock.mcpbase.apps.InstalledAppPickerItem
import io.github.hafefrock.mcpbase.apps.McpAppSummary
import io.github.hafefrock.mcpbase.apps.PinnedAppAccessMode
import io.github.hafefrock.mcpbase.apps.PinnedAppsPreferences
import io.github.hafefrock.mcpbase.apps.ScreenMcpApp
import io.github.hafefrock.mcpbase.apps.TermuxMcpApp
import io.github.hafefrock.mcpbase.auth.TokenGenerator
import io.github.hafefrock.mcpbase.connector.ExternalConnectorCandidate
import io.github.hafefrock.mcpbase.connector.ExternalConnectorDiscoveryUiState
import io.github.hafefrock.mcpbase.server.RequestLogEntry
import io.github.hafefrock.mcpbase.server.ServerState
import io.github.hafefrock.mcpbase.server.ServerStatus
import io.github.hafefrock.mcpbase.service.McpForegroundService
import io.github.hafefrock.mcpbase.tunnel.TunnelState
import io.github.hafefrock.mcpbase.tunnel.ZrokCredentialsInfo
import io.github.hafefrock.mcpbase.tunnel.ZrokTunnelProvider
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

data class TunnelProviderOption(
  val id: String,
  val displayName: String,
)

sealed class ConnectionTestResult {
  data object Testing : ConnectionTestResult()

  data class Success(val toolCount: Int) : ConnectionTestResult()

  data class Failure(val message: String) : ConnectionTestResult()
}

data class SpecialPermissionsState(
  val accessibilityEnabled: Boolean = false,
  val allFilesGranted: Boolean = false,
  val usageStatsGranted: Boolean = false,
  val writeSettingsGranted: Boolean = false,
)

data class PinnedAppsUiSlice(
  val preferences: PinnedAppsPreferences = PinnedAppsPreferences(),
  val pickerLoading: Boolean = false,
  val pickerApps: List<InstalledAppPickerItem> = emptyList(),
)

data class McpBaseUiState(
  val serverState: ServerState = ServerState(),
  val maskedToken: String = "",
  val apps: List<McpAppSummary> = emptyList(),
  val selectedSafFolderName: String? = null,
  val specialPermissions: SpecialPermissionsState = SpecialPermissionsState(),
  val notificationPermissionDenied: Boolean = false,
  val tunnelProviders: List<TunnelProviderOption> = emptyList(),
  val selectedTunnelId: String = "",
  val selectedTunnelDisplayName: String = "",
  val tunnelState: TunnelState = TunnelState.Idle,
  val manualTunnelUrl: String = "",
  val zrokHasToken: Boolean = false,
  val zrokName: String = "",
  val requestLogs: List<RequestLogEntry> = emptyList(),
  val connectionTestResult: ConnectionTestResult? = null,
  val selectedTheme: AppTheme = AppTheme.DEFAULT,
  val externalConnectorDiscoveryUiState: ExternalConnectorDiscoveryUiState = ExternalConnectorDiscoveryUiState(),
  val pinnedAppsPreferences: PinnedAppsPreferences = PinnedAppsPreferences(),
  val pickerLoading: Boolean = false,
  val pickerApps: List<InstalledAppPickerItem> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class McpBaseViewModel(application: Application) : AndroidViewModel(application) {
  private val container = McpBaseRuntime.getOrCreateContainer(application)
  private val notificationDenied = container.notificationPermissionDenied
  private val connectionTestState = MutableStateFlow<ConnectionTestResult?>(null)
  private val specialPermissionsState = MutableStateFlow(readSpecialPermissions())
  private val pickerLoadingState = MutableStateFlow(false)
  private val pickerAppsState = MutableStateFlow<List<InstalledAppPickerItem>>(emptyList())
  private var prevAccessibility = specialPermissionsState.value.accessibilityEnabled
  private var prevAllFiles = specialPermissionsState.value.allFilesGranted
  private var prevTermuxGranted = container.termuxBridge.getStatus().permissionGranted
  private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val events: SharedFlow<String> = _events.asSharedFlow()

  private val json = Json { ignoreUnknownKeys = true }

  init {
    viewModelScope.launch {
      container.screenControlBridge.isConnected.collect { connected ->
        if (connected && !prevAccessibility) {
          container.appRegistry.setAppActive(ScreenMcpApp.ID, true)
        }
        prevAccessibility = connected
        specialPermissionsState.value = readSpecialPermissions()
      }
    }
  }

  private val providerOptions =
    container.tunnelRegistry.providers.map { provider ->
      TunnelProviderOption(id = provider.id, displayName = provider.displayName)
    }

  private val activeTunnelStateFlow =
    container.tunnelRegistry.selectedProvider.flatMapLatest { it.state }

  private val coreStateFlow =
    combine(
      container.mcpHttpServer.state,
      container.tokenStore.tokenState,
      container.appRegistry.appsState,
      container.safFolderStorage.selectedFolderName,
      notificationDenied,
    ) { serverState, rawToken, apps, safFolderName, permDenied ->
      CoreUiSlice(serverState, TokenGenerator.maskToken(rawToken), apps, safFolderName, permDenied)
    }

  private val tunnelSliceFlow =
    combine(
      container.tunnelRegistry.selectedProvider,
      activeTunnelStateFlow,
      container.manualTunnelProvider.manualUrlFlow,
      container.zrokCredentialStore.info,
    ) { provider, tunnelState, manualUrl, zrokInfo ->
      TunnelUiSlice(provider.id, provider.displayName, tunnelState, manualUrl, zrokInfo)
    }

  private val miscUiSliceFlow =
    combine(
      container.logBuffer.entriesFlow,
      connectionTestState,
      specialPermissionsState,
      container.themePreferencesStore.selectedThemeFlow,
    ) { logs, testResult, permissions, selectedTheme ->
      MiscUiSlice(logs.asReversed(), testResult, permissions, selectedTheme)
    }

  private val pinnedAppsSliceFlow =
    combine(
      container.pinnedUserAppsManager.preferencesFlow,
      pickerLoadingState,
      pickerAppsState,
    ) { prefs, loading, pickerApps ->
      PinnedAppsUiSlice(prefs, loading, pickerApps)
    }

  val uiState: StateFlow<McpBaseUiState> =
    combine(
      coreStateFlow,
      tunnelSliceFlow,
      miscUiSliceFlow,
      container.externalConnectorManager.discoveryState,
      pinnedAppsSliceFlow,
    ) { core, tunnel, misc, externalConnectorDiscoveryUiState, pinned ->
      McpBaseUiState(
        serverState = core.serverState,
        maskedToken = core.maskedToken,
        apps = core.apps,
        selectedSafFolderName = core.selectedSafFolderName,
        specialPermissions = misc.specialPermissions,
        notificationPermissionDenied = core.notificationPermissionDenied,
        tunnelProviders = providerOptions,
        selectedTunnelId = tunnel.selectedId,
        selectedTunnelDisplayName = tunnel.selectedDisplayName,
        tunnelState = tunnel.tunnelState,
        manualTunnelUrl = tunnel.manualUrl,
        zrokHasToken = tunnel.zrokInfo.hasToken,
        zrokName = tunnel.zrokInfo.name,
        requestLogs = misc.requestLogs,
        connectionTestResult = misc.connectionTestResult,
        selectedTheme = misc.selectedTheme,
        externalConnectorDiscoveryUiState = externalConnectorDiscoveryUiState,
        pinnedAppsPreferences = pinned.preferences,
        pickerLoading = pinned.pickerLoading,
        pickerApps = pinned.pickerApps,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue =
        McpBaseUiState(
          serverState = container.mcpHttpServer.state.value,
          maskedToken = TokenGenerator.maskToken(container.tokenStore.getToken()),
          apps = container.appRegistry.appsState.value,
          selectedSafFolderName = container.safFolderStorage.selectedFolderName.value,
          specialPermissions = specialPermissionsState.value,
          tunnelProviders = providerOptions,
          selectedTunnelId = container.tunnelRegistry.selectedProvider.value.id,
          selectedTunnelDisplayName = container.tunnelRegistry.selectedProvider.value.displayName,
          tunnelState = container.tunnelRegistry.selectedProvider.value.state.value,
          zrokHasToken = container.zrokCredentialStore.info.value.hasToken,
          zrokName = container.zrokCredentialStore.info.value.name,
          selectedTheme = container.themePreferencesStore.currentTheme,
          externalConnectorDiscoveryUiState = container.externalConnectorManager.discoveryState.value,
          pinnedAppsPreferences = container.pinnedUserAppsManager.preferencesFlow.value,
        ),
    )

  fun setServerRunning(enabled: Boolean) {
    val context = getApplication<Application>()
    connectionTestState.value = null
    if (enabled) {
      McpForegroundService.start(context)
    } else {
      McpForegroundService.stop(context)
    }
  }

  fun getRawTokenForCopy(): String = container.tokenStore.getOrCreateToken()

  fun activePublicUrlOrLocal(): String {
    val tunnel = uiState.value.tunnelState
    return if (tunnel is TunnelState.Running) {
      tunnel.publicUrl
    } else {
      val server = uiState.value.serverState
      "http://${server.host}:${server.port}"
    }
  }

  fun formatClientPreset(preset: ClientSetupPreset): String {
    return ClientSetupFormatter.format(
      preset = preset,
      publicUrl = activePublicUrlOrLocal(),
      token = getRawTokenForCopy(),
    )
  }

  private fun localizedContext(): Context = McpBaseRuntime.wrapLocaleContext(getApplication())

  fun testSelfConnection() {
    val serverState = uiState.value.serverState
    if (serverState.status != ServerStatus.RUNNING) {
      connectionTestState.value =
        ConnectionTestResult.Failure(localizedContext().getString(R.string.error_server_not_running))
      return
    }
    connectionTestState.value = ConnectionTestResult.Testing
    viewModelScope.launch {
      val result =
        withContext(Dispatchers.IO) {
          runCatching {
            val token = container.tokenStore.getOrCreateToken()
            val url = URL("http://${serverState.host}:${serverState.port}/mcp")
            val conn = (url.openConnection() as HttpURLConnection).apply {
              requestMethod = "POST"
              connectTimeout = 3_000
              readTimeout = 3_000
              doOutput = true
              setRequestProperty("Authorization", "Bearer $token")
              setRequestProperty("Content-Type", "application/json")
            }
            try {
              val payload = """{"jsonrpc":"2.0","id":1,"method":"tools/list"}"""
              conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
              val code = conn.responseCode
              val body =
                (if (code in 200..299) conn.inputStream else conn.errorStream)
                  ?.bufferedReader(Charsets.UTF_8)
                  ?.use { it.readText() }
                  .orEmpty()
              if (code != 200) {
                error("HTTP $code")
              }
              val toolsArray =
                json.parseToJsonElement(body).jsonObject["result"]!!.jsonObject["tools"]!!.jsonArray
              ConnectionTestResult.Success(toolsArray.size)
            } finally {
              conn.disconnect()
            }
          }
        }
      connectionTestState.value =
        result.fold(
          onSuccess = { it },
          onFailure = {
            ConnectionTestResult.Failure(
              it.message ?: localizedContext().getString(R.string.error_server_unreachable),
            )
          },
        )
    }
  }

  fun regenerateToken() {
    container.tokenStore.regenerateToken()
  }

  fun setAppActive(appId: String, active: Boolean) {
    container.appRegistry.setAppActive(appId, active)
  }

  fun loadPickerApps() {
    viewModelScope.launch {
      pickerLoadingState.value = true
      runCatching { container.pinnedUserAppsManager.listPickerItems() }
        .onSuccess { items -> pickerAppsState.value = items }
        .onFailure {
          _events.tryEmit(
            it.message ?: localizedContext().getString(R.string.error_pinned_apps_load_failed),
          )
        }
      pickerLoadingState.value = false
    }
  }

  fun pinUserApp(
    packageName: String,
    displayName: String,
    accessMode: PinnedAppAccessMode,
    customNote: String = "",
  ) {
    viewModelScope.launch {
      runCatching {
        container.pinnedUserAppsManager.pinApp(
          packageName = packageName,
          displayName = displayName,
          accessMode = accessMode,
          customNote = customNote,
        )
      }.onSuccess { record ->
        pickerAppsState.value =
          pickerAppsState.value.map { item ->
            if (item.packageName == record.packageName) item.copy(isAlreadyPinned = true) else item
          }
        _events.tryEmit(
          localizedContext().getString(R.string.pinned_app_added_snackbar, record.displayName),
        )
      }.onFailure {
        _events.tryEmit(
          it.message ?: localizedContext().getString(R.string.error_pinned_app_save_failed),
        )
      }
    }
  }

  fun setPinnedUserAppEnabled(appId: String, enabled: Boolean) {
    viewModelScope.launch {
      container.pinnedUserAppsManager.setEnabled(appId, enabled)
    }
  }

  fun updatePinnedUserAppConfig(
    appId: String,
    accessMode: PinnedAppAccessMode,
    customNote: String,
  ) {
    viewModelScope.launch {
      val updated = container.pinnedUserAppsManager.updateConfig(appId, accessMode, customNote)
      if (updated) {
        _events.tryEmit(localizedContext().getString(R.string.pinned_app_updated_snackbar))
      }
    }
  }

  fun unpinUserApp(appId: String) {
    viewModelScope.launch {
      val removed = container.pinnedUserAppsManager.unpinApp(appId)
      if (removed) {
        runCatching { container.pinnedUserAppsManager.listPickerItems() }
          .onSuccess { items -> pickerAppsState.value = items }
        _events.tryEmit(localizedContext().getString(R.string.pinned_app_removed_snackbar))
      }
    }
  }

  fun setDefaultPinnedAccessMode(mode: PinnedAppAccessMode) {
    viewModelScope.launch {
      container.pinnedUserAppsManager.setDefaultAccessMode(mode)
    }
  }

  fun setShowSystemAppsInPicker(show: Boolean) {
    viewModelScope.launch {
      container.pinnedUserAppsManager.setShowSystemAppsInPicker(show)
    }
  }

  fun scanExternalConnectors() {
    viewModelScope.launch {
      runCatching { container.externalConnectorManager.refresh() }
        .onFailure {
          _events.tryEmit(
            it.message ?: localizedContext().getString(R.string.error_external_scan_failed),
          )
        }
    }
  }

  fun approveExternalConnector(candidate: ExternalConnectorCandidate) {
    viewModelScope.launch {
      val approved =
        runCatching { container.externalConnectorManager.approveAndEnable(candidate) }
          .getOrElse {
            _events.tryEmit(
              it.message ?: localizedContext().getString(R.string.error_external_approve_failed),
            )
            return@launch
          }
      if (!approved) {
        _events.tryEmit(localizedContext().getString(R.string.error_external_cannot_enable))
      }
    }
  }

  fun rejectExternalConnector(connectorId: String) {
    viewModelScope.launch {
      runCatching { container.externalConnectorManager.reject(connectorId) }
        .onFailure {
          _events.tryEmit(
            it.message ?: localizedContext().getString(R.string.error_external_reject_failed),
          )
        }
    }
  }

  fun revokeExternalConnector(connectorId: String) {
    viewModelScope.launch {
      runCatching { container.externalConnectorManager.revoke(connectorId) }
        .onFailure {
          _events.tryEmit(
            it.message ?: localizedContext().getString(R.string.error_external_revoke_failed),
          )
        }
    }
  }

  fun setExternalConnectorEnabled(connectorId: String, enabled: Boolean) {
    viewModelScope.launch {
      val updated =
        runCatching { container.externalConnectorManager.setEnabled(connectorId, enabled) }
          .getOrElse {
            _events.tryEmit(
              it.message ?: localizedContext().getString(R.string.error_external_toggle_failed),
            )
            return@launch
          }
      if (!updated) {
        _events.tryEmit(localizedContext().getString(R.string.error_external_cannot_toggle))
      }
    }
  }

  fun onSafFolderSelected(uri: Uri, successMessage: (String) -> String) {
    val folderName =
      container.safFolderStorage.setSelectedTreeUri(uri)
        ?: localizedContext().getString(R.string.default_folder_name)
    container.appRegistry.setAppActive(FilesMcpApp.ID, true)
    _events.tryEmit(successMessage(folderName))
  }

  fun selectTunnelProvider(id: String) {
    viewModelScope.launch {
      val activePort =
        if (container.mcpHttpServer.state.value.status == ServerStatus.RUNNING) {
          container.mcpHttpServer.port
        } else {
          null
        }
      try {
        container.tunnelRegistry.selectProvider(id, activeLocalPort = activePort)
      } catch (e: NotImplementedError) {
        _events.tryEmit(
          e.message ?: localizedContext().getString(R.string.error_tunnel_not_implemented),
        )
      }
    }
  }

  fun saveManualTunnelUrl(url: String) {
    viewModelScope.launch {
      container.manualTunnelProvider.setManualUrl(url)
    }
  }

  /**
   * Menyimpan token akun zrok dan nama reserved. Token kosong berarti token tersimpan dipertahankan.
   * Jika tunnel zrok sedang aktif, tunnel dijalankan ulang dengan data baru.
   */
  fun saveZrokCredentials(
    token: String,
    name: String,
    savedMessage: String,
    invalidNameMessage: String,
  ) {
    val cleanName = name.trim().lowercase()
    if (!ZrokTunnelProvider.isValidName(cleanName)) {
      _events.tryEmit(invalidNameMessage)
      return
    }
    viewModelScope.launch {
      val saved =
        withContext(Dispatchers.IO) {
          runCatching { container.zrokCredentialStore.save(token, cleanName) }
        }
      if (saved.isFailure) {
        _events.tryEmit(
          saved.exceptionOrNull()?.message
            ?: localizedContext().getString(R.string.error_zrok_save_failed),
        )
        return@launch
      }
      _events.tryEmit(savedMessage)
      val serverRunning = container.mcpHttpServer.state.value.status == ServerStatus.RUNNING
      if (serverRunning && container.tunnelRegistry.selectedProvider.value.id == ZrokTunnelProvider.ID) {
        runCatching { container.zrokTunnelProvider.start(container.mcpHttpServer.port) }
      }
    }
  }

  fun resetSshHostKey(successMessage: String) {
    viewModelScope.launch {
      val hostPortKey =
        "${io.github.hafefrock.mcpbase.tunnel.SshjLocalhostRunConnector.LOCALHOST_RUN_HOST}:${io.github.hafefrock.mcpbase.tunnel.SshjLocalhostRunConnector.DEFAULT_SSH_PORT}"
      container.tunnelPreferencesStore.clearSshHostKeyFingerprint(hostPortKey)
      _events.tryEmit(successMessage)
    }
  }

  fun consumeTokenRecoveryNotice(): Boolean = container.tokenStore.consumeRecoveryNotice()

  fun onNotificationPermissionResult(granted: Boolean) {
    container.notificationPermissionDenied.value = !granted
  }

  fun refreshSpecialPermissions() {
    val updated = readSpecialPermissions()
    if (updated.accessibilityEnabled && !prevAccessibility) {
      container.appRegistry.setAppActive(ScreenMcpApp.ID, true)
    }
    if (updated.allFilesGranted && !prevAllFiles) {
      container.appRegistry.setAppActive(FilesMcpApp.ID, true)
    }
    val termuxGranted = container.termuxBridge.getStatus().permissionGranted
    if (termuxGranted != prevTermuxGranted) {
      container.appRegistry.setAppActive(TermuxMcpApp.ID, termuxGranted)
      prevTermuxGranted = termuxGranted
    }
    prevAccessibility = updated.accessibilityEnabled
    prevAllFiles = updated.allFilesGranted
    specialPermissionsState.value = updated
  }

  private fun readSpecialPermissions(): SpecialPermissionsState {
    return SpecialPermissionsState(
      accessibilityEnabled = container.screenControlBridge.isServiceConnected(),
      allFilesGranted = container.externalStorageBridge.hasAllFilesAccess(),
      usageStatsGranted = container.deviceSystemBridge.hasUsageStatsAccess(),
      writeSettingsGranted = container.deviceSystemBridge.hasWriteSettingsAccess(),
    )
  }

  private data class CoreUiSlice(
    val serverState: ServerState,
    val maskedToken: String,
    val apps: List<McpAppSummary>,
    val selectedSafFolderName: String?,
    val notificationPermissionDenied: Boolean,
  )

  private data class TunnelUiSlice(
    val selectedId: String,
    val selectedDisplayName: String,
    val tunnelState: TunnelState,
    val manualUrl: String,
    val zrokInfo: ZrokCredentialsInfo,
  )

  private data class MiscUiSlice(
    val requestLogs: List<RequestLogEntry>,
    val connectionTestResult: ConnectionTestResult?,
    val specialPermissions: SpecialPermissionsState,
    val selectedTheme: AppTheme,
  )
}
