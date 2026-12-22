package io.github.hafefrock.mcpbase

import io.github.hafefrock.mcpbase.apps.AutomationHostBridge
import io.github.hafefrock.mcpbase.apps.AutomationMcpApp
import io.github.hafefrock.mcpbase.apps.AutomationRuleInfo
import io.github.hafefrock.mcpbase.apps.AutomationSpec
import io.github.hafefrock.mcpbase.apps.WidgetScriptInfo
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationMcpAppTest {

  private class FakeHost(var enabled: Boolean = true) : AutomationHostBridge {
    val scripts = LinkedHashMap<String, String>()
    val rules = LinkedHashMap<String, AutomationRuleInfo>()

    override fun isAutomationEnabled() = enabled
    override fun listScripts() = scripts.keys.map { WidgetScriptInfo(it, false) }
    override fun readScript(name: String, background: Boolean) = scripts[name]
    override fun saveScript(name: String, content: String, background: Boolean): String {
      scripts[name] = content
      return "/home/.shortcuts/$name"
    }
    override fun listRules() = rules.values.toList()
    override fun saveRule(rule: AutomationRuleInfo) {
      rules[rule.id] = rule
    }
    override fun deleteRule(id: String) = rules.remove(id) != null
  }

  private val host = FakeHost()
  private val app = AutomationMcpApp({ host }, initialActive = true, newRuleId = { "ai_1" })

  private fun call(tool: String, vararg args: Pair<String, Any>) = runBlocking {
    app.callTool(
      tool,
      buildJsonObject {
        args.forEach { (key, value) ->
          when (value) {
            is Int -> put(key, value)
            is Boolean -> put(key, value)
            else -> put(key, JsonPrimitive(value.toString()))
          }
        }
      },
    )
  }

  @Test
  fun saveScriptAddsShebangAndTrailingNewline() {
    val result = call("save_script", "name" to "update.sh", "content" to "pkg update -y")
    assertFalse(result.isError)
    assertEquals("${AutomationSpec.DEFAULT_SHEBANG}\npkg update -y\n", host.scripts["update.sh"])
  }

  @Test
  fun unsafeScriptNamesAreRejected() {
    listOf("../x.sh", "a/b.sh", ".hidden", "", "x\ny", "x".repeat(65)).forEach { name ->
      assertTrue(name, call("save_script", "name" to name, "content" to "ls").isError)
    }
    assertTrue(host.scripts.isEmpty())
  }

  @Test
  fun missingScriptReportsNotFoundForDiffPreview() {
    val result = call("read_script", "name" to "none.sh")
    assertTrue(result.isError)
    assertTrue(result.content.first().text.startsWith("File tidak ditemukan"))
  }

  @Test
  fun dailyRuleNeedsAnHour() {
    assertTrue(call("save_rule", "name" to "x", "trigger" to "schedule_daily", "command" to "ls").isError)
    assertFalse(
      call("save_rule", "name" to "x", "trigger" to "schedule_daily", "command" to "ls", "hour" to 2).isError,
    )
    assertEquals(2, host.rules["ai_1"]?.hour)
  }

  @Test
  fun shortIntervalAndUnknownTriggerAreRejected() {
    assertTrue(
      call("save_rule", "name" to "x", "trigger" to "interval", "command" to "ls", "intervalMinutes" to 5).isError,
    )
    assertTrue(call("save_rule", "name" to "x", "trigger" to "hourly", "command" to "ls").isError)
    assertTrue(host.rules.isEmpty())
  }

  @Test
  fun updatingUnknownRuleFails() {
    assertTrue(call("save_rule", "id" to "nope", "name" to "x", "trigger" to "boot", "command" to "ls").isError)
  }

  @Test
  fun warnsWhenAutomationIsSwitchedOff() {
    host.enabled = false
    val result = call("save_rule", "name" to "x", "trigger" to "boot", "command" to "ls")
    assertFalse(result.isError)
    assertTrue(result.content.first().text.contains("masih mati"))
  }

  @Test
  fun deleteRuleRemovesOnlyExistingRules() {
    call("save_rule", "name" to "x", "trigger" to "boot", "command" to "ls")
    assertFalse(call("delete_rule", "id" to "ai_1").isError)
    assertTrue(call("delete_rule", "id" to "ai_1").isError)
    assertNull(host.rules["ai_1"])
    assertNotNull(app.tools.firstOrNull { it.name == "delete_rule" })
  }
}
