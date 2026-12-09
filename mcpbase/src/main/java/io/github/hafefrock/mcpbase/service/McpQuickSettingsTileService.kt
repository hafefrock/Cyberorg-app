package io.github.hafefrock.mcpbase.service

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import io.github.hafefrock.mcpbase.McpBaseRuntime
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.server.ServerStatus
import io.github.hafefrock.mcpbase.tunnel.TunnelState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

enum class TileVisualState {
  ACTIVE_CONNECTED,
  ACTIVE_CONNECTING,
  ACTIVE_LOCAL,
  STARTING,
  INACTIVE,
}

@RequiresApi(Build.VERSION_CODES.N)
@OptIn(ExperimentalCoroutinesApi::class)
class McpQuickSettingsTileService : TileService() {
  private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var stateJob: Job? = null

  override fun attachBaseContext(newBase: Context) {
    super.attachBaseContext(McpBaseRuntime.wrapLocaleContext(newBase))
  }

  override fun onTileAdded() {
    super.onTileAdded()
    refreshTileNow()
  }

  override fun onStartListening() {
    super.onStartListening()
    refreshTileNow()
    val container = McpBaseRuntime.getOrCreateContainer(this)
    stateJob?.cancel()
    stateJob =
      tileScope.launch {
        combine(
            container.mcpHttpServer.state,
            container.tunnelRegistry.selectedProvider.flatMapLatest { it.state },
          ) { serverState, tunnelState ->
            serverState.status to tunnelState
          }
          .collectLatest { (serverStatus, tunnelState) ->
            applyTileState(resolveTileVisualState(serverStatus, tunnelState))
          }
      }
  }

  override fun onStopListening() {
    stateJob?.cancel()
    stateJob = null
    super.onStopListening()
  }

  override fun onClick() {
    super.onClick()
    val action = Runnable { toggleServer() }
    if (isLocked && isSecure) {
      unlockAndRun(action)
    } else {
      action.run()
    }
  }

  private fun toggleServer() {
    val container = McpBaseRuntime.getOrCreateContainer(this)
    val currentStatus = container.mcpHttpServer.state.value.status
    if (currentStatus == ServerStatus.RUNNING || currentStatus == ServerStatus.STARTING) {
      McpForegroundService.stop(this)
      applyTileState(TileVisualState.INACTIVE)
    } else {
      applyTileState(TileVisualState.STARTING)
      val started = runCatching { McpForegroundService.start(this) }.isSuccess
      if (!started) {
        openMainActivity()
      }
    }
  }

  private fun openMainActivity() {
    val intent =
      McpBaseRuntime.createLaunchIntent(this).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
      }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      val pendingIntent =
        PendingIntent.getActivity(
          this,
          101,
          intent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
      startActivityAndCollapse(pendingIntent)
    } else {
      @Suppress("DEPRECATION")
      startActivityAndCollapse(intent)
    }
  }

  private fun refreshTileNow() {
    val container = McpBaseRuntime.getOrCreateContainer(this)
    val serverStatus = container.mcpHttpServer.state.value.status
    val tunnelState = container.tunnelRegistry.selectedProvider.value.state.value
    applyTileState(resolveTileVisualState(serverStatus, tunnelState))
  }

  private fun applyTileState(visual: TileVisualState) {
    val tile = qsTile ?: return
    val ctx = McpBaseRuntime.wrapLocaleContext(this)
    val labelText = ctx.getString(R.string.qs_tile_label)
    val subtitleText =
      when (visual) {
        TileVisualState.ACTIVE_CONNECTED -> ctx.getString(R.string.qs_tile_sub_connected)
        TileVisualState.ACTIVE_CONNECTING -> ctx.getString(R.string.qs_tile_sub_connecting)
        TileVisualState.ACTIVE_LOCAL -> ctx.getString(R.string.qs_tile_sub_local)
        TileVisualState.STARTING -> ctx.getString(R.string.qs_tile_sub_starting)
        TileVisualState.INACTIVE -> ctx.getString(R.string.qs_tile_sub_stopped)
      }

    tile.label = labelText
    tile.icon = Icon.createWithResource(ctx, R.drawable.ic_mcp_notification)
    tile.state =
      if (visual == TileVisualState.INACTIVE) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      tile.subtitle = subtitleText
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      tile.stateDescription = subtitleText
    }
    tile.contentDescription = "$labelText: $subtitleText"
    tile.updateTile()
  }

  companion object {
    fun resolveTileVisualState(
      serverStatus: ServerStatus,
      tunnelState: TunnelState,
    ): TileVisualState {
      return when (serverStatus) {
        ServerStatus.STOPPED,
        ServerStatus.ERROR -> TileVisualState.INACTIVE
        ServerStatus.STARTING -> TileVisualState.STARTING
        ServerStatus.RUNNING ->
          when (tunnelState) {
            is TunnelState.Running -> TileVisualState.ACTIVE_CONNECTED
            TunnelState.Starting -> TileVisualState.ACTIVE_CONNECTING
            TunnelState.Idle,
            is TunnelState.Error -> TileVisualState.ACTIVE_LOCAL
          }
      }
    }

    fun requestRefresh(context: Context) {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
      runCatching {
        requestListeningState(
          context.applicationContext,
          ComponentName(context.applicationContext, McpQuickSettingsTileService::class.java),
        )
      }
    }
  }
}
