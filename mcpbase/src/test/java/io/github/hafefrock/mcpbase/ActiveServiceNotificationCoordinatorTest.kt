package io.github.hafefrock.mcpbase

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.hafefrock.mcpbase.service.ActiveServiceNotificationCoordinator
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class ActiveServiceNotificationCoordinatorTest {
  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

  @After
  fun tearDown() {
    ActiveServiceNotificationCoordinator.setTerminalRefreshCallback(null)
    ActiveServiceNotificationCoordinator.setMcpRefreshCallback(null)
    ActiveServiceNotificationCoordinator.updateTerminalState(context, null)
    ActiveServiceNotificationCoordinator.updateMcpState(context, null)
  }

  @Test
  fun groupsAndPostsCombinedSummaryOnlyWhenBothServicesAreActive() {
    val notificationManager =
      context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val shadowNotificationManager = Shadows.shadowOf(notificationManager)

    var terminalRefreshes = 0
    var mcpRefreshes = 0
    ActiveServiceNotificationCoordinator.setTerminalRefreshCallback { terminalRefreshes++ }
    ActiveServiceNotificationCoordinator.setMcpRefreshCallback { mcpRefreshes++ }

    // Only Terminal active -> ungrouped, no summary
    assertFalse(
      ActiveServiceNotificationCoordinator.updateTerminalState(
        context,
        ActiveServiceNotificationCoordinator.TerminalSummary("1 session", wakeLockHeld = false),
      ),
    )
    assertFalse(ActiveServiceNotificationCoordinator.isGrouped())
    assertNull(
      shadowNotificationManager.getNotification(
        ActiveServiceNotificationCoordinator.SUMMARY_NOTIFICATION_ID,
      ),
    )
    assertEquals(0, mcpRefreshes)

    // MCP starts too -> grouped, summary posted, Terminal notified to join group
    assertTrue(
      ActiveServiceNotificationCoordinator.updateMcpState(
        context,
        ActiveServiceNotificationCoordinator.McpSummary(
          port = 3000,
          tunnelSummary = "Tunnel: https://example.test",
          wakeLockEnabled = false,
        ),
      ),
    )
    assertTrue(ActiveServiceNotificationCoordinator.isGrouped())
    assertEquals(1, terminalRefreshes)
    val summaryNotification =
      shadowNotificationManager.getNotification(
        ActiveServiceNotificationCoordinator.SUMMARY_NOTIFICATION_ID,
      )
    assertNotNull(summaryNotification)
    assertEquals(ActiveServiceNotificationCoordinator.GROUP_KEY, summaryNotification!!.group)

    // Terminal stops while MCP still running -> ungrouped, summary removed, MCP notified to ungroup
    assertFalse(ActiveServiceNotificationCoordinator.updateTerminalState(context, null))
    assertFalse(ActiveServiceNotificationCoordinator.isGrouped())
    assertEquals(1, mcpRefreshes)
    assertNull(
      shadowNotificationManager.getNotification(
        ActiveServiceNotificationCoordinator.SUMMARY_NOTIFICATION_ID,
      ),
    )
  }
}
