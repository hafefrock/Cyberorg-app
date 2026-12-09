package io.github.hafefrock.mcpbase.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.hafefrock.mcpbase.McpBaseRuntime
import io.github.hafefrock.mcpbase.R

object ActiveServiceNotificationCoordinator {
  const val GROUP_KEY = "com.termux.ACTIVE_SERVICES"
  const val SUMMARY_NOTIFICATION_ID = 1003
  private const val SUMMARY_CHANNEL_ID = "mcpbase_server_channel"
  private const val SUMMARY_COLOR = 0xFF607D8B.toInt()

  data class TerminalSummary(
    val statusText: String,
    val wakeLockHeld: Boolean,
  )

  data class McpSummary(
    val port: Int,
    val tunnelSummary: String,
    val wakeLockEnabled: Boolean,
  )

  private val lock = Any()
  private var terminalSummary: TerminalSummary? = null
  private var mcpSummary: McpSummary? = null
  private var terminalRefreshCallback: (() -> Unit)? = null
  private var mcpRefreshCallback: (() -> Unit)? = null

  fun isGrouped(): Boolean = synchronized(lock) { terminalSummary != null && mcpSummary != null }

  fun setTerminalRefreshCallback(callback: (() -> Unit)?) {
    synchronized(lock) {
      terminalRefreshCallback = callback
    }
  }

  fun setMcpRefreshCallback(callback: (() -> Unit)?) {
    synchronized(lock) {
      mcpRefreshCallback = callback
    }
  }

  fun updateTerminalState(
    context: Context,
    summary: TerminalSummary?,
  ): Boolean {
    var shouldNotifyOther: (() -> Unit)? = null
    var groupSnapshot: Pair<TerminalSummary, McpSummary>? = null

    synchronized(lock) {
      val wasGrouped = terminalSummary != null && mcpSummary != null
      terminalSummary = summary
      val t = terminalSummary
      val m = mcpSummary
      val nowGrouped = t != null && m != null
      if (nowGrouped) {
        groupSnapshot = t!! to m!!
      }
      if (wasGrouped != nowGrouped) {
        shouldNotifyOther = mcpRefreshCallback
      }
    }

    val appContext = context.applicationContext
    syncSummaryNotification(appContext, groupSnapshot)
    shouldNotifyOther?.invoke()
    return groupSnapshot != null
  }

  fun updateMcpState(
    context: Context,
    summary: McpSummary?,
  ): Boolean {
    var shouldNotifyOther: (() -> Unit)? = null
    var groupSnapshot: Pair<TerminalSummary, McpSummary>? = null

    synchronized(lock) {
      val wasGrouped = terminalSummary != null && mcpSummary != null
      mcpSummary = summary
      val t = terminalSummary
      val m = mcpSummary
      val nowGrouped = t != null && m != null
      if (nowGrouped) {
        groupSnapshot = t!! to m!!
      }
      if (wasGrouped != nowGrouped) {
        shouldNotifyOther = terminalRefreshCallback
      }
    }

    val appContext = context.applicationContext
    syncSummaryNotification(appContext, groupSnapshot)
    shouldNotifyOther?.invoke()
    return groupSnapshot != null
  }

  fun refreshAll(context: Context) {
    val groupSnapshot: Pair<TerminalSummary, McpSummary>?
    val terminalCb: (() -> Unit)?
    val mcpCb: (() -> Unit)?
    synchronized(lock) {
      val t = terminalSummary
      val m = mcpSummary
      groupSnapshot = if (t != null && m != null) t to m else null
      terminalCb = terminalRefreshCallback
      mcpCb = mcpRefreshCallback
    }
    syncSummaryNotification(context.applicationContext, groupSnapshot)
    terminalCb?.invoke()
    mcpCb?.invoke()
  }

  private fun syncSummaryNotification(
    context: Context,
    snapshot: Pair<TerminalSummary, McpSummary>?,
  ) {
    val localizedContext = McpBaseRuntime.wrapLocaleContext(context)
    val manager = ContextCompat.getSystemService(localizedContext, NotificationManager::class.java) ?: return
    if (snapshot == null) {
      manager.cancel(SUMMARY_NOTIFICATION_ID)
      return
    }
    ensureSummaryChannel(localizedContext, manager, snapshot.second.port)
    manager.notify(
      SUMMARY_NOTIFICATION_ID,
      buildSummaryNotification(localizedContext, snapshot.first, snapshot.second),
    )
  }

  private fun ensureSummaryChannel(
    context: Context,
    manager: NotificationManager,
    port: Int,
  ) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val channel =
      NotificationChannel(
        SUMMARY_CHANNEL_ID,
        context.getString(R.string.notification_channel_name),
        NotificationManager.IMPORTANCE_LOW,
      ).apply {
        description = context.getString(R.string.notification_channel_desc, port)
        setShowBadge(false)
      }
    manager.createNotificationChannel(channel)
  }

  private fun buildSummaryNotification(
    context: Context,
    terminal: TerminalSummary,
    mcp: McpSummary,
  ): Notification {
    val openIntent =
      (context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?: McpBaseRuntime.createLaunchIntent(context)).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val openPendingIntent =
      PendingIntent.getActivity(
        context,
        SUMMARY_NOTIFICATION_ID,
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val anyWakeLock = terminal.wakeLockHeld || mcp.wakeLockEnabled
    val summaryText =
      if (anyWakeLock) {
        context.getString(
          R.string.notification_group_summary_text_wakelock,
          terminal.statusText,
          mcp.port,
        )
      } else {
        context.getString(
          R.string.notification_group_summary_text,
          terminal.statusText,
          mcp.port,
        )
      }

    val terminalLine =
      context.getString(R.string.notification_group_line_terminal, terminal.statusText)
    val mcpLine =
      context.getString(
        R.string.notification_group_line_mcp,
        mcp.port,
        mcp.tunnelSummary,
      )

    return NotificationCompat.Builder(context, SUMMARY_CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_combined_service_notification)
      .setColor(SUMMARY_COLOR)
      .setContentTitle(context.getString(R.string.notification_group_title))
      .setContentText(summaryText)
      .setStyle(
        NotificationCompat.InboxStyle()
          .addLine(terminalLine)
          .addLine(mcpLine)
          .setSummaryText(summaryText),
      )
      .setGroup(GROUP_KEY)
      .setGroupSummary(true)
      .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setShowWhen(false)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setContentIntent(openPendingIntent)
      .build()
  }
}
