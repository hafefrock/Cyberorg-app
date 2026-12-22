package io.github.hafefrock.mcpbase

import io.github.hafefrock.mcpbase.ai.ToolSafety
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolSafetyTest {

  @Test
  fun changingToolsAlwaysNeedApproval() {
    listOf(
      "files_write", "notes_save", "notes_delete", "device_clipboard_set", "device_settings_set",
      "termux_run", "termux_run_script", "termux_pkg_install", "screen_tap", "screen_scroll",
      "screen_global", "userapp_share_text", "automation_save_script", "automation_save_rule",
      "automation_delete_rule",
    ).forEach { assertFalse(it, ToolSafety.isLikelyReadOnly(it)) }
  }

  @Test
  fun readingToolsCanBeAutoApproved() {
    listOf(
      "files_list", "files_read", "notes_list", "device_info", "device_clipboard_get",
      "device_settings_get", "device_usage_stats", "termux_status", "automation_list",
      "automation_read_script",
    ).forEach { assertTrue(it, ToolSafety.isLikelyReadOnly(it)) }
  }
}
