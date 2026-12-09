package io.github.hafefrock.mcpbase

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.View
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.hafefrock.mcpbase.server.ServerStatus
import io.github.hafefrock.mcpbase.service.McpForegroundService
import io.github.hafefrock.mcpbase.tunnel.AndroidSecurityProviders
import io.github.hafefrock.mcpbase.tunnel.TunnelState
import io.github.hafefrock.mcpbase.ui.McpBaseApp
import io.github.hafefrock.mcpbase.ui.McpSettingsScreen
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

data class McpDashboardSnapshot(
  val status: ServerStatus,
  val host: String,
  val port: Int,
  val tunnelDisplayName: String,
  val tunnelState: TunnelState,
  val activeAppsCount: Int,
  val activeToolsCount: Int,
  val totalAppsCount: Int,
)

fun interface McpLaunchIntentCustomizer {
  fun customize(intent: Intent)
}

fun interface McpDashboardListener {
  fun onSnapshot(snapshot: McpDashboardSnapshot)
}

object McpBaseRuntime {
  @Volatile private var containerInstance: McpBaseContainer? = null
  @Volatile private var launchActivityClass: Class<out Activity> = MainActivity::class.java
  @Volatile private var launchIntentCustomizer: McpLaunchIntentCustomizer? = null

  @JvmStatic
  @JvmOverloads
  fun initialize(
    context: Context,
    launchActivity: Class<out Activity> = MainActivity::class.java,
    intentCustomizer: McpLaunchIntentCustomizer? = null,
  ): McpBaseContainer {
    launchActivityClass = launchActivity
    launchIntentCustomizer = intentCustomizer
    return getOrCreateContainer(context)
  }

  @JvmStatic
  fun getOrCreateContainer(context: Context): McpBaseContainer {
    containerInstance?.let { return it }
    synchronized(this) {
      containerInstance?.let { return it }
      AndroidSecurityProviders.ensureFullBouncyCastle()
      val created = McpBaseContainer(context.applicationContext)
      containerInstance = created
      return created
    }
  }

  @JvmStatic
  fun createLaunchIntent(context: Context): Intent {
    return Intent(context, launchActivityClass).apply {
      launchIntentCustomizer?.customize(this)
    }
  }

  @JvmStatic
  @JvmOverloads
  fun createMcpTabComposeView(
    context: Context,
    showBootOverlay: Boolean = true,
  ): View {
    getOrCreateContainer(context)
    return ComposeView(context).apply {
      setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
      setContent {
        McpBaseApp(
          contentWindowInsets = WindowInsets(0, 0, 0, 0),
          showBootOverlayOnStart = showBootOverlay,
          showSettingsTab = false,
        )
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
        ) { serverState, provider, tunnelState, apps ->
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
          )
        }.collectLatest { snapshot ->
          listener.onSnapshot(snapshot)
        }
      }
    }
  }
}
