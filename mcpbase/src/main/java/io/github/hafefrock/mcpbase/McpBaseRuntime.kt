package io.github.hafefrock.mcpbase

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.View
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.hafefrock.mcpbase.ai.AiSharedDraft
import io.github.hafefrock.mcpbase.ai.AiProviderPreset
import io.github.hafefrock.mcpbase.ai.AiHistoryRequest
import io.github.hafefrock.mcpbase.ai.AiEngineMode
import io.github.hafefrock.mcpbase.ai.AiAgentController
import io.github.hafefrock.mcpbase.ai.AiHostBridge
import io.github.hafefrock.mcpbase.apps.AutomationHostBridge
import io.github.hafefrock.mcpbase.apps.AutomationMcpApp
import io.github.hafefrock.mcpbase.apps.FilesMcpApp
import io.github.hafefrock.mcpbase.apps.TermuxHostBridge
import io.github.hafefrock.mcpbase.apps.TermuxMcpApp
import io.github.hafefrock.mcpbase.server.ServerStatus
import io.github.hafefrock.mcpbase.service.ActiveServiceNotificationCoordinator
import io.github.hafefrock.mcpbase.service.McpForegroundService
import io.github.hafefrock.mcpbase.service.McpQuickSettingsTileService
import io.github.hafefrock.mcpbase.tunnel.AndroidSecurityProviders
import io.github.hafefrock.mcpbase.tunnel.TunnelState
import io.github.hafefrock.mcpbase.ui.McpBaseApp
import io.github.hafefrock.mcpbase.ui.McpSettingsScreen
import io.github.hafefrock.mcpbase.ui.McpSettingsSection
import io.github.hafefrock.mcpbase.ui.TerminalSettingsCallbacks
import io.github.hafefrock.mcpbase.ui.TerminalSettingsScreen
import io.github.hafefrock.mcpbase.ui.TerminalSettingsStateHolder
import io.github.hafefrock.mcpbase.ui.ai.AiSettingsScreen
import io.github.hafefrock.mcpbase.ui.ai.AiWorkspaceScreen
import io.github.hafefrock.mcpbase.ui.theme.AppTheme
import io.github.hafefrock.mcpbase.ui.theme.McpBaseTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

data class McpDashboardSnapshot(
  val status: ServerStatus,
  val host: String,
  val port: Int,
  val tunnelDisplayName: String,
  val tunnelState: TunnelState,
  val activeAppsCount: Int,
  val activeToolsCount: Int,
  val totalAppsCount: Int,
  val wakeLockEnabled: Boolean = false,
)

fun interface McpLaunchIntentCustomizer {
  fun customize(intent: Intent)
}

fun interface McpDashboardListener {
  fun onSnapshot(snapshot: McpDashboardSnapshot)
}

fun interface WakeLockSyncListener {
  fun onWakeLockChanged(enabled: Boolean)
}

fun interface McpLocaleContextProvider {
  fun wrap(context: Context): Context
}

object McpBaseRuntime {
  @Volatile private var containerInstance: McpBaseContainer? = null
  @Volatile private var launchActivityClass: Class<out Activity>? = null
  @Volatile private var launchIntentCustomizer: McpLaunchIntentCustomizer? = null
  @Volatile private var termuxHostBridge: TermuxHostBridge? = null
  @Volatile private var aiHostBridge: AiHostBridge? = null
  @Volatile private var automationHostBridge: AutomationHostBridge? = null
  @Volatile private var localeContextProvider: McpLocaleContextProvider? = null
  @Volatile private var cachedWakeLockEnabled: Boolean? = null
  @Volatile private var wakeLockSyncListener: WakeLockSyncListener? = null
  @Volatile private var wakeLockObserverJob: Job? = null
  private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  @JvmStatic
  fun setLocaleContextProvider(provider: McpLocaleContextProvider?) {
    localeContextProvider = provider
  }

  @JvmStatic
  fun wrapLocaleContext(context: Context): Context = localeContextProvider?.wrap(context) ?: context

  @JvmStatic
  fun refreshLocale(context: Context) {
    val appContext = context.applicationContext
    ActiveServiceNotificationCoordinator.refreshAll(appContext)
    McpQuickSettingsTileService.requestRefresh(appContext)
    containerInstance?.externalConnectorManager?.refreshInBackground()
  }

  @JvmStatic
  @JvmOverloads
  fun initialize(
    context: Context,
    launchActivity: Class<out Activity>? = null,
    intentCustomizer: McpLaunchIntentCustomizer? = null,
    hostBridge: TermuxHostBridge? = null,
  ): McpBaseContainer {
    if (launchActivity != null) {
      launchActivityClass = launchActivity
    }
    launchIntentCustomizer = intentCustomizer
    if (hostBridge != null) {
      termuxHostBridge = hostBridge
    }
    return getOrCreateContainer(context)
  }

  @JvmStatic
  fun getOrCreateContainer(context: Context): McpBaseContainer {
    containerInstance?.let { return it }
    synchronized(this) {
      containerInstance?.let { return it }
      AndroidSecurityProviders.ensureFullBouncyCastle()
      val created =
        McpBaseContainer(
          context = context.applicationContext,
          termuxHostProvider = { termuxHostBridge },
          aiHostProvider = { aiHostBridge },
          automationHostProvider = { automationHostBridge },
        )
      containerInstance = created
      return created
    }
  }

  @JvmStatic
  fun setAiHostBridge(context: Context, bridge: AiHostBridge?) {
    aiHostBridge = bridge
    containerInstance?.aiAgentController?.refreshEnvironment()
  }

  @JvmStatic
  fun setAutomationHostBridge(bridge: AutomationHostBridge?) {
    automationHostBridge = bridge
  }

  @JvmStatic
  fun getAiController(context: Context): AiAgentController {
    return getOrCreateContainer(context).aiAgentController
  }

  @JvmStatic
  fun syncAppTheme(context: Context, themeId: String?) {
    getOrCreateContainer(context).themePreferencesStore.setSelectedThemeImmediate(AppTheme.fromId(themeId))
  }

  @JvmStatic
  fun syncTerminalControlEnabled(context: Context, enabled: Boolean) {
    val registry = getOrCreateContainer(context).appRegistry
    registry.setAppActive(TermuxMcpApp.ID, enabled)
    registry.setAppActive(AutomationMcpApp.ID, enabled)
  }

  @JvmStatic
  fun syncAllFilesAccess(context: Context, granted: Boolean) {
    val container = getOrCreateContainer(context)
    container.appRegistry.setAppActive(
      FilesMcpApp.ID,
      granted || container.safFolderStorage.hasFolder(),
    )
  }

  @JvmStatic
  fun onNotificationPermissionResult(context: Context, granted: Boolean) {
    getOrCreateContainer(context).notificationPermissionDenied.value = !granted
  }

  @JvmStatic
  fun isWakeLockEnabled(context: Context): Boolean {
    cachedWakeLockEnabled?.let { return it }
    val value = runBlocking(Dispatchers.IO) {
      getOrCreateContainer(context).servicePreferencesStore.isWakeLockEnabled()
    }
    cachedWakeLockEnabled = value
    return value
  }

  @JvmStatic
  fun setWakeLockEnabled(context: Context, enabled: Boolean) {
    cachedWakeLockEnabled = enabled
    val container = getOrCreateContainer(context)
    runtimeScope.launch(Dispatchers.IO) {
      container.servicePreferencesStore.setWakeLockEnabled(enabled)
    }
    wakeLockSyncListener?.onWakeLockChanged(enabled)
  }

  @JvmStatic
  fun setWakeLockSyncListener(context: Context, listener: WakeLockSyncListener?) {
    wakeLockSyncListener = listener
    wakeLockObserverJob?.cancel()
    if (listener == null) {
      wakeLockObserverJob = null
      return
    }
    val container = getOrCreateContainer(context)
    wakeLockObserverJob =
      runtimeScope.launch {
        container.servicePreferencesStore.wakeLockEnabledFlow
          .distinctUntilChanged()
          .collectLatest { enabled ->
            cachedWakeLockEnabled = enabled
            listener.onWakeLockChanged(enabled)
          }
      }
  }

  @JvmStatic
  fun setTerminalNotificationRefreshListener(listener: Runnable?) {
    ActiveServiceNotificationCoordinator.setTerminalRefreshCallback(
      if (listener != null) {
        { listener.run() }
      } else {
        null
      },
    )
  }

  @JvmStatic
  fun updateTerminalNotificationState(
    context: Context,
    statusText: String,
    wakeLockHeld: Boolean,
  ): Boolean {
    return ActiveServiceNotificationCoordinator.updateTerminalState(
      context = context,
      summary = ActiveServiceNotificationCoordinator.TerminalSummary(
        statusText = statusText,
        wakeLockHeld = wakeLockHeld,
      ),
    )
  }

  @JvmStatic
  fun clearTerminalNotificationState(context: Context) {
    ActiveServiceNotificationCoordinator.updateTerminalState(context, null)
  }

  @JvmStatic
  fun getActiveServicesNotificationGroupKey(): String = ActiveServiceNotificationCoordinator.GROUP_KEY

  @JvmStatic
  fun createLaunchIntent(context: Context): Intent {
    val targetClass = launchActivityClass
    val baseIntent =
      if (targetClass != null) {
        Intent(context, targetClass)
      } else {
        context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent()
      }
    return baseIntent.apply {
      launchIntentCustomizer?.customize(this)
    }
  }

  @JvmStatic
  fun createMcpTabComposeView(
    context: Context,
    onOpenMenu: Runnable,
  ): View {
    getOrCreateContainer(context)
    return ComposeView(context).apply {
      setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
      setContent {
        McpBaseApp(
          contentWindowInsets = WindowInsets(0, 0, 0, 0),
          showSettingsTab = false,
          onOpenMenu = { onOpenMenu.run() },
        )
      }
    }
  }

  @JvmStatic
  fun createAiTabComposeView(
    context: Context,
    onOpenMenu: Runnable,
  ): View {
    val container = getOrCreateContainer(context)
    return ComposeView(context).apply {
      setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
      setContent {
        val selectedTheme by
          container.themePreferencesStore.selectedThemeFlow.collectAsStateWithLifecycle(
            initialValue = container.themePreferencesStore.currentTheme,
          )
        McpBaseTheme(appTheme = selectedTheme) {
          AiWorkspaceScreen(
            onOpenMenu = { onOpenMenu.run() },
            controller = container.aiAgentController,
            selectedTheme = selectedTheme,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
          )
        }
      }
    }
  }

  /**
   * Mengirim pesan dari Dashboard sebagai obrolan baru. Bila belum bisa dikirim (AI masih menjawab,
   * ada lampiran menunggu, atau API key belum diisi), teksnya ditaruh di kolom chat agar tidak hilang.
   */
  @JvmStatic
  fun startAiChat(context: Context, prompt: String) {
    val controller = getOrCreateContainer(context).aiAgentController
    if (controller.uiState.value.activeThread?.messages?.isEmpty() != true) {
      controller.createNewThread()
    }
    val state = controller.uiState.value
    val missingKey = state.config.engineMode == AiEngineMode.CLOUD &&
      state.config.cloudPreset != AiProviderPreset.CUSTOM &&
      !state.hasActiveCloudApiKey()
    if (state.isGenerating || state.pendingAttachments.isNotEmpty() || missingKey) {
      AiSharedDraft.offer(prompt)
    } else {
      controller.sendMessage(prompt)
    }
  }

  /** Menaruh teks di kolom ketik obrolan baru tanpa mengirimnya. */
  @JvmStatic
  fun draftAiChat(context: Context, text: String) {
    val controller = getOrCreateContainer(context).aiAgentController
    if (controller.uiState.value.activeThread?.messages?.isEmpty() != true) {
      controller.createNewThread()
    }
    AiSharedDraft.offer(text)
  }

  /** Obrolan berisi pesan, terbaru dulu, sebagai pasangan (id, judul). */
  @JvmStatic
  fun recentAiChats(context: Context, limit: Int): List<Pair<String, String>> =
    getOrCreateContainer(context).aiAgentController.uiState.value.threads
      .filter { it.messages.isNotEmpty() }
      .sortedByDescending { it.updatedAtMs }
      .take(limit)
      .map { it.id to it.title }

  @JvmStatic
  fun openAiChat(context: Context, threadId: String) {
    getOrCreateContainer(context).aiAgentController.selectThread(threadId)
  }

  @JvmStatic
  fun requestAiHistory() {
    AiHistoryRequest.request()
  }

  @JvmStatic
  @JvmOverloads
  fun createAiSettingsComposeView(
    context: Context,
    embedded: Boolean = false,
  ): View {
    val container = getOrCreateContainer(context)
    return ComposeView(context).apply {
      setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
      setContent {
        val selectedTheme by
          container.themePreferencesStore.selectedThemeFlow.collectAsStateWithLifecycle(
            initialValue = container.themePreferencesStore.currentTheme,
          )
        McpBaseTheme(appTheme = selectedTheme) {
          AiSettingsScreen(
            controller = container.aiAgentController,
            selectedTheme = selectedTheme,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            embedded = embedded,
          )
        }
      }
    }
  }

  @JvmStatic
  fun createMcpSettingsComposeView(context: Context): View {
    getOrCreateContainer(context)
    return ComposeView(context).apply {
      setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
      setContent {
        McpSettingsScreen(
          contentWindowInsets = WindowInsets(0, 0, 0, 0),
          showHeader = false,
        )
      }
    }
  }

  @JvmStatic
  fun createMcpSettingsSectionView(context: Context): View {
    getOrCreateContainer(context)
    return ComposeView(context).apply {
      setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
      setContent { McpSettingsSection() }
    }
  }

  @JvmStatic
  fun createTerminalSettingsComposeView(
    context: Context,
    stateHolder: TerminalSettingsStateHolder,
    callbacks: TerminalSettingsCallbacks,
  ): View {
    val container = getOrCreateContainer(context)
    return ComposeView(context).apply {
      setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
      setContent {
        val selectedTheme by
          container.themePreferencesStore.selectedThemeFlow.collectAsStateWithLifecycle(
            initialValue = container.themePreferencesStore.currentTheme,
          )
        val uiState by stateHolder.state.collectAsStateWithLifecycle()
        McpBaseTheme(appTheme = selectedTheme) {
          TerminalSettingsScreen(
            uiState = uiState,
            callbacks = callbacks,
          )
        }
      }
    }
  }

  @JvmStatic
  fun getDashboardSnapshot(context: Context): McpDashboardSnapshot {
    val container = getOrCreateContainer(context)
    val serverState = container.mcpHttpServer.state.value
    val provider = container.tunnelRegistry.selectedProvider.value
    val tunnelState = provider.state.value
    val apps = container.appRegistry.appsState.value
    val activeApps = apps.filter { it.isActive }
    return McpDashboardSnapshot(
      status = serverState.status,
      host = serverState.host,
      port = serverState.port,
      tunnelDisplayName = provider.displayName,
      tunnelState = tunnelState,
      activeAppsCount = activeApps.size,
      activeToolsCount = activeApps.sumOf { it.tools.size },
      totalAppsCount = apps.size,
      wakeLockEnabled = cachedWakeLockEnabled ?: isWakeLockEnabled(context),
    )
  }

  @JvmStatic
  fun toggleServer(context: Context) {
    val status = getOrCreateContainer(context).mcpHttpServer.state.value.status
    if (status == ServerStatus.RUNNING || status == ServerStatus.STARTING) {
      McpForegroundService.stop(context)
    } else {
      McpForegroundService.start(context)
    }
  }

  @JvmStatic
  fun startServer(context: Context) {
    McpForegroundService.start(context)
  }

  @JvmStatic
  fun stopServer(context: Context) {
    McpForegroundService.stop(context)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @JvmStatic
  fun observeDashboardState(
    context: Context,
    lifecycleOwner: LifecycleOwner,
    listener: McpDashboardListener,
  ) {
    val container = getOrCreateContainer(context)
    lifecycleOwner.lifecycleScope.launch {
      lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
        val activeTunnelFlow = container.tunnelRegistry.selectedProvider.flatMapLatest { it.state }
        combine(
          container.mcpHttpServer.state,
          container.tunnelRegistry.selectedProvider,
          activeTunnelFlow,
          container.appRegistry.appsState,
          container.servicePreferencesStore.wakeLockEnabledFlow,
        ) { serverState, provider, tunnelState, apps, wakeLockEnabled ->
          cachedWakeLockEnabled = wakeLockEnabled
          val activeApps = apps.filter { it.isActive }
          McpDashboardSnapshot(
            status = serverState.status,
            host = serverState.host,
            port = serverState.port,
            tunnelDisplayName = provider.displayName,
            tunnelState = tunnelState,
            activeAppsCount = activeApps.size,
            activeToolsCount = activeApps.sumOf { it.tools.size },
            totalAppsCount = apps.size,
            wakeLockEnabled = wakeLockEnabled,
          )
        }.collectLatest { snapshot ->
          listener.onSnapshot(snapshot)
        }
      }
    }
  }
}
