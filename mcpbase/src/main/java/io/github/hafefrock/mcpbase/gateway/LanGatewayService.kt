package io.github.hafefrock.mcpbase.gateway

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.hafefrock.mcpbase.McpBaseRuntime
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.auth.AndroidEncryptedPrefsFactory
import io.github.hafefrock.mcpbase.auth.BearerAndPathAuthGate
import io.github.hafefrock.mcpbase.auth.EncryptedTokenStore
import io.github.hafefrock.mcpbase.auth.TokenStore
import io.github.hafefrock.mcpbase.server.McpJsonRpcHandler
import io.ktor.server.application.serverConfig
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LanGatewayState(
  val running: Boolean = false,
  val starting: Boolean = false,
  val host: String = "",
  val port: Int = LanGateway.PORT,
  val toolsShared: Boolean = false,
  val error: String? = null,
)

/** Titik kendali gateway. Sengaja tidak pernah menyala sendiri setelah aplikasi dibuka ulang. */
object LanGateway {
  const val PORT = 8790

  internal val mutableState = MutableStateFlow(LanGatewayState())
  val state: StateFlow<LanGatewayState> = mutableState.asStateFlow()

  @Volatile private var store: TokenStore? = null

  /** Token khusus gateway, terpisah dari token server MCP/tunnel. */
  fun tokenStore(context: Context): TokenStore =
    store ?: synchronized(this) {
      store ?: EncryptedTokenStore(
        AndroidEncryptedPrefsFactory(context.applicationContext, "cyberorg_lan_gateway_prefs"),
      ).also {
        it.getOrCreateToken()
        store = it
      }
    }

  fun start(context: Context, shareTools: Boolean) {
    mutableState.value = LanGatewayState(starting = true, toolsShared = shareTools)
    val intent = Intent(context, LanGatewayService::class.java)
      .setAction(LanGatewayService.ACTION_START)
      .putExtra(LanGatewayService.EXTRA_SHARE_TOOLS, shareTools)
    ContextCompat.startForegroundService(context, intent)
  }

  fun stop(context: Context) {
    context.stopService(Intent(context, LanGatewayService::class.java))
  }
}

class LanGatewayService : Service() {
  private var engine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
  private var wakeLock: PowerManager.WakeLock? = null
  private var wifiLock: WifiManager.WifiLock? = null
  @Volatile private var destroyed = false

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action != ACTION_START) {
      stopSelf()
      return START_NOT_STICKY
    }
    val shareTools = intent.getBooleanExtra(EXTRA_SHARE_TOOLS, false)
    val type =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
      } else {
        0
      }
    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification("Menyiapkan…"), type)
    thread(name = "lan-gateway-start") { startServer(shareTools) }
    return START_NOT_STICKY
  }

  @Synchronized
  private fun startServer(shareTools: Boolean) {
    if (destroyed || engine != null) return
    try {
      val host = LanAddress.current()
        ?: error("Tidak ada jaringan lokal. Sambungkan Wi-Fi atau nyalakan hotspot.")
      // Ketahui lebih awal bila port dipakai; kegagalan bind CIO tidak dilempar ke sini.
      ServerSocket(LanGateway.PORT, 1, InetAddress.getByName(host)).close()

      val appContext = applicationContext
      val authGate = BearerAndPathAuthGate(LanGateway.tokenStore(appContext))
      val controller = McpBaseRuntime.getAiController(appContext)
      val upstream = HttpLlamaUpstream { controller.uiState.value.config.localServerPort }
      val rpc =
        if (shareTools) {
          McpJsonRpcHandler(McpBaseRuntime.getOrCreateContainer(appContext).appRegistry)
        } else {
          null
        }
      val config = serverConfig {
        watchPaths = emptyList()
        developmentMode = false
        module { configureLanGateway(authGate, upstream, rpc?.let { handler -> handler::handle }) }
      }
      val created = embeddedServer(
        factory = CIO,
        rootConfig = config,
        configure = {
          connector {
            this.host = host
            this.port = LanGateway.PORT
          }
        },
      )
      created.start(wait = false)
      engine = created
      acquireLocks()
      LanGateway.mutableState.value = LanGatewayState(running = true, host = host, toolsShared = shareTools)
      ContextCompat.getSystemService(this, NotificationManager::class.java)
        ?.notify(NOTIFICATION_ID, notification("http://$host:${LanGateway.PORT}"))
    } catch (t: Throwable) {
      LanGateway.mutableState.value =
        LanGatewayState(error = t.message ?: t::class.java.simpleName)
      stopSelf()
    }
  }

  @SuppressLint("WakelockTimeout")
  @Suppress("DEPRECATION")
  private fun acquireLocks() {
    wakeLock = (getSystemService(Context.POWER_SERVICE) as? PowerManager)
      ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cyberorg:lan-gateway")
      ?.apply { acquire() }
    wifiLock = (applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
      ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "cyberorg:lan-gateway")
      ?.apply { acquire() }
  }

  private fun notification(text: String): android.app.Notification {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      ContextCompat.getSystemService(this, NotificationManager::class.java)?.createNotificationChannel(
        NotificationChannel(CHANNEL_ID, "Gateway jaringan lokal", NotificationManager.IMPORTANCE_LOW),
      )
    }
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
      (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
    val open = PendingIntent.getActivity(this, 0, Intent(this, LanGatewayActivity::class.java), flags)
    val stop = PendingIntent.getService(
      this, 1, Intent(this, LanGatewayService::class.java).setAction(ACTION_STOP), flags,
    )
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_mcp_notification)
      .setContentTitle("AI dibagikan di jaringan lokal")
      .setContentText(text)
      .setContentIntent(open)
      .setOngoing(true)
      .addAction(0, "Matikan", stop)
      .build()
  }

  override fun onDestroy() {
    destroyed = true
    val running = synchronized(this) { engine.also { engine = null } }
    if (running != null) {
      thread(name = "lan-gateway-stop") { running.stop(250L, 1000L) }
    }
    runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
    runCatching { wifiLock?.takeIf { it.isHeld }?.release() }
    // Pesan galat dipertahankan supaya pengguna tahu mengapa gateway tidak menyala.
    if (LanGateway.mutableState.value.error == null) LanGateway.mutableState.value = LanGatewayState()
    super.onDestroy()
  }

  companion object {
    const val ACTION_START = "io.github.hafefrock.mcpbase.lan.START"
    const val ACTION_STOP = "io.github.hafefrock.mcpbase.lan.STOP"
    const val EXTRA_SHARE_TOOLS = "share_tools"
    private const val CHANNEL_ID = "cyberorg_lan_gateway"
    private const val NOTIFICATION_ID = 8790
  }
}
