package io.github.hafefrock.mcpbase

import android.content.Context
import io.github.hafefrock.mcpbase.apps.AndroidDeviceSystemBridge
import io.github.hafefrock.mcpbase.apps.AndroidExternalStorageBridge
import io.github.hafefrock.mcpbase.apps.AndroidInstalledAppsBridge
import io.github.hafefrock.mcpbase.apps.AndroidSafFolderStorage
import io.github.hafefrock.mcpbase.apps.AndroidScreenControlBridge
import io.github.hafefrock.mcpbase.apps.AndroidTermuxBridge
import io.github.hafefrock.mcpbase.apps.AndroidUserAppBridge
import io.github.hafefrock.mcpbase.apps.AppRegistry
import io.github.hafefrock.mcpbase.apps.AutomationHostBridge
import io.github.hafefrock.mcpbase.apps.AutomationMcpApp
import io.github.hafefrock.mcpbase.apps.DataStorePinnedUserAppsStore
import io.github.hafefrock.mcpbase.apps.TermuxHostBridge
import io.github.hafefrock.mcpbase.apps.DemoMcpApp
import io.github.hafefrock.mcpbase.apps.DeviceMcpApp
import io.github.hafefrock.mcpbase.apps.FilesMcpApp
import io.github.hafefrock.mcpbase.apps.InstalledAppsMcpApp
import io.github.hafefrock.mcpbase.apps.JsonFileNotesRepository
import io.github.hafefrock.mcpbase.apps.NotesMcpApp
import io.github.hafefrock.mcpbase.apps.PinnedUserAppsManager
import io.github.hafefrock.mcpbase.apps.PinnedUserAppsStore
import io.github.hafefrock.mcpbase.apps.ScreenMcpApp
import io.github.hafefrock.mcpbase.apps.TermuxMcpApp
import io.github.hafefrock.mcpbase.apps.UserAppBridge
import io.github.hafefrock.mcpbase.auth.AuthGate
import io.github.hafefrock.mcpbase.auth.BearerAndPathAuthGate
import io.github.hafefrock.mcpbase.auth.EncryptedTokenStore
import io.github.hafefrock.mcpbase.auth.TokenStore
import io.github.hafefrock.mcpbase.connector.DataStoreExternalConnectorApprovalStore
import io.github.hafefrock.mcpbase.connector.DataStoreExternalConnectorDiscoverySnapshotStore
import io.github.hafefrock.mcpbase.connector.DataStoreExternalConnectorToolCacheStore
import io.github.hafefrock.mcpbase.connector.ExternalConnectorManager
import io.github.hafefrock.mcpbase.server.McpHttpServer
import io.github.hafefrock.mcpbase.server.McpProtocol
import io.github.hafefrock.mcpbase.server.RequestLogBuffer
import io.github.hafefrock.mcpbase.service.DataStoreServicePreferencesStore
import io.github.hafefrock.mcpbase.service.ServicePreferencesStore
import io.github.hafefrock.mcpbase.tunnel.AndroidTunnelMessages
import io.github.hafefrock.mcpbase.tunnel.CloudflareTunnelProvider
import io.github.hafefrock.mcpbase.tunnel.DataStoreTunnelPreferencesStore
import io.github.hafefrock.mcpbase.tunnel.EncryptedZrokCredentialStore
import io.github.hafefrock.mcpbase.tunnel.ManualTunnelProvider
import io.github.hafefrock.mcpbase.tunnel.SshTunnelProvider
import io.github.hafefrock.mcpbase.tunnel.SshjLocalhostRunConnector
import io.github.hafefrock.mcpbase.tunnel.TunnelMessages
import io.github.hafefrock.mcpbase.tunnel.TunnelPreferencesStore
import io.github.hafefrock.mcpbase.tunnel.TunnelRegistry
import io.github.hafefrock.mcpbase.tunnel.ZrokCredentialStore
import io.github.hafefrock.mcpbase.tunnel.ZrokTunnelProvider
import io.github.hafefrock.mcpbase.ai.AiAgentController
import io.github.hafefrock.mcpbase.ai.AiHostBridge
import io.github.hafefrock.mcpbase.ui.theme.DataStoreThemePreferencesStore
import io.github.hafefrock.mcpbase.ui.theme.ThemePreferencesStore
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow

class McpBaseContainer(
  context: Context,
  serverPort: Int = McpProtocol.DEFAULT_PORT,
  termuxHostProvider: () -> TermuxHostBridge? = { null },
  aiHostProvider: () -> AiHostBridge? = { null },
  automationHostProvider: () -> AutomationHostBridge? = { null },
) {
  private val appContext = context.applicationContext

  init {
    require(serverPort in 1..65_535) { "serverPort must be between 1 and 65535" }
  }

  val tokenStore: TokenStore = EncryptedTokenStore(appContext)
  val authGate: AuthGate = BearerAndPathAuthGate(tokenStore)
  val safFolderStorage = AndroidSafFolderStorage(appContext)
  val externalStorageBridge = AndroidExternalStorageBridge()
  val deviceSystemBridge = AndroidDeviceSystemBridge(appContext)
  val screenControlBridge = AndroidScreenControlBridge(appContext)
  val termuxBridge = AndroidTermuxBridge(appContext, termuxHostProvider)
  val installedAppsBridge = AndroidInstalledAppsBridge(appContext)
  val notesRepository = JsonFileNotesRepository(File(appContext.filesDir, "mcp_notes.json"))
  val appRegistry: AppRegistry =
    AppRegistry(
      initialApps =
        listOf(
          DemoMcpApp(),
          NotesMcpApp(notesRepository),
          DeviceMcpApp(deviceSystemBridge),
          FilesMcpApp(
            storage = safFolderStorage,
            initialActive = safFolderStorage.hasFolder() || externalStorageBridge.hasAllFilesAccess(),
            externalStorage = externalStorageBridge,
          ),
          ScreenMcpApp(
            bridge = screenControlBridge,
            initialActive = screenControlBridge.isServiceConnected(),
          ),
          TermuxMcpApp(
            bridge = termuxBridge,
            initialActive = termuxBridge.getStatus().let { it.installed && it.permissionGranted },
          ),
          InstalledAppsMcpApp(installedAppsBridge),
          AutomationMcpApp(
            hostProvider = automationHostProvider,
            initialActive = termuxBridge.getStatus().let { it.installed && it.permissionGranted },
          ),
        )
    )
  val userAppBridge: UserAppBridge = AndroidUserAppBridge(appContext, screenControlBridge)
  val pinnedUserAppsStore: PinnedUserAppsStore = DataStorePinnedUserAppsStore(appContext)
  val pinnedUserAppsManager =
    PinnedUserAppsManager(
      appRegistry = appRegistry,
      store = pinnedUserAppsStore,
      bridge = userAppBridge,
    )
  val externalConnectorApprovalStore = DataStoreExternalConnectorApprovalStore(appContext)
  val externalConnectorDiscoverySnapshotStore = DataStoreExternalConnectorDiscoverySnapshotStore(appContext)
  val externalConnectorToolCacheStore = DataStoreExternalConnectorToolCacheStore(appContext)
  val externalConnectorManager =
    ExternalConnectorManager(
      context = appContext,
      appRegistry = appRegistry,
      approvalStore = externalConnectorApprovalStore,
      discoverySnapshotStore = externalConnectorDiscoverySnapshotStore,
      toolCacheStore = externalConnectorToolCacheStore,
    )
  val logBuffer: RequestLogBuffer = RequestLogBuffer()
  val notificationPermissionDenied = MutableStateFlow(false)
  val mcpHttpServer: McpHttpServer =
    McpHttpServer(
      authGate = authGate,
      appRegistry = appRegistry,
      logBuffer = logBuffer,
      port = serverPort,
    )

  private val tunnelMessages: TunnelMessages = AndroidTunnelMessages(appContext)
  val tunnelPreferencesStore: TunnelPreferencesStore = DataStoreTunnelPreferencesStore(appContext)
  val manualTunnelProvider = ManualTunnelProvider(tunnelPreferencesStore, tunnelMessages)
  val sshTunnelProvider =
    SshTunnelProvider(
      connector = SshjLocalhostRunConnector(prefsStore = tunnelPreferencesStore, messages = tunnelMessages),
      messages = tunnelMessages,
    )
  val cloudflareTunnelProvider =
    CloudflareTunnelProvider(
      binaryPath = {
        File(appContext.applicationInfo.nativeLibraryDir, CloudflareTunnelProvider.BINARY_NAME)
          .absolutePath
      },
      workDir = { File(appContext.filesDir, "cloudflared") },
      messages = tunnelMessages,
    )
  val zrokCredentialStore: ZrokCredentialStore = EncryptedZrokCredentialStore(appContext)
  val zrokTunnelProvider =
    ZrokTunnelProvider(
      credentials = zrokCredentialStore,
      binaryPath = {
        File(appContext.applicationInfo.nativeLibraryDir, ZrokTunnelProvider.BINARY_NAME)
          .absolutePath
      },
      workDir = { File(appContext.filesDir, "zrok2") },
      messages = tunnelMessages,
    )
  val tunnelRegistry =
    TunnelRegistry(
      providers =
        listOf(
          manualTunnelProvider,
          sshTunnelProvider,
          cloudflareTunnelProvider,
          zrokTunnelProvider,
        ),
      prefsStore = tunnelPreferencesStore,
    )

  val themePreferencesStore: ThemePreferencesStore = DataStoreThemePreferencesStore(appContext)
  val servicePreferencesStore: ServicePreferencesStore =
    DataStoreServicePreferencesStore(appContext)
  val aiAgentController: AiAgentController =
    AiAgentController(
      context = appContext,
      appRegistry = appRegistry,
      hostBridgeProvider = aiHostProvider,
    )

  init {
    tokenStore.getOrCreateToken()
    externalConnectorManager.refreshInBackground()
    pinnedUserAppsManager.restoreInBackground()
  }
}
