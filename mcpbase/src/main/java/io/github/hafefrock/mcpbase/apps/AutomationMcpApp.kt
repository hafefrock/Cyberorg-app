package io.github.hafefrock.mcpbase.apps

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

data class AutomationRuleInfo(
  val id: String,
  val name: String,
  val trigger: String,
  val command: String,
  val hour: Int,
  val minute: Int,
  val intervalMinutes: Int,
  val enabled: Boolean,
)

data class WidgetScriptInfo(val name: String, val background: Boolean)

/** Jembatan ke fitur widget dan otomatisasi bawaan aplikasi (diimplementasikan di modul app). */
interface AutomationHostBridge {
  /** Saklar utama Otomatisasi di Pengaturan; aturan tidak berjalan bila mati. */
  fun isAutomationEnabled(): Boolean

  fun listScripts(): List<WidgetScriptInfo>

  /** Isi skrip, atau null bila berkasnya tidak ada. */
  fun readScript(name: String, background: Boolean): String?

  /** Menyimpan skrip (bisa dieksekusi) dan memperbarui widget; mengembalikan path lengkapnya. */
  fun saveScript(name: String, content: String, background: Boolean): String

  fun listRules(): List<AutomationRuleInfo>

  fun saveRule(rule: AutomationRuleInfo)

  fun deleteRule(id: String): Boolean
}

/** Aturan validasi skrip dan jadwal; murni Kotlin supaya bisa diuji tanpa Android. */
object AutomationSpec {
  const val MAX_NAME_CHARS = 64
  const val MAX_SCRIPT_CHARS = 32_000
  const val MAX_COMMAND_CHARS = 2_000
  const val MIN_INTERVAL_MINUTES = 15
  const val DEFAULT_SHEBANG = "#!/data/data/com.termux/files/usr/bin/bash"

  const val TRIGGER_BOOT = "boot"
  const val TRIGGER_DAILY = "schedule_daily"
  const val TRIGGER_INTERVAL = "interval"
  const val TRIGGER_WIFI = "wifi_connected"
  const val TRIGGER_CHARGING = "power_connected"
  val TRIGGERS = listOf(TRIGGER_BOOT, TRIGGER_DAILY, TRIGGER_INTERVAL, TRIGGER_WIFI, TRIGGER_CHARGING)

  private val NAME_PATTERN = Regex("[A-Za-z0-9_][A-Za-z0-9 _.\\-]*")

  /** Null bila nama aman dipakai sebagai nama berkas, selain itu alasan penolakannya. */
  fun nameError(name: String): String? = when {
    name.isBlank() -> "Nama skrip kosong."
    name.length > MAX_NAME_CHARS -> "Nama skrip terlalu panjang (maksimal $MAX_NAME_CHARS karakter)."
    !NAME_PATTERN.matches(name) || name.endsWith(" ") ->
      "Nama skrip hanya boleh huruf, angka, spasi, titik, garis bawah, dan tanda hubung, tanpa garis miring."
    else -> null
  }

  /** Isi persis yang akan ditulis: akhiran baris LF, ada shebang, diakhiri baris baru. */
  fun normalizeScript(content: String): String {
    var text = content.replace("\r\n", "\n")
    if (!text.startsWith("#!")) text = "$DEFAULT_SHEBANG\n$text"
    if (!text.endsWith("\n")) text += "\n"
    return text
  }

  fun scriptError(content: String): String? = when {
    content.isBlank() -> "Isi skrip kosong."
    content.length > MAX_SCRIPT_CHARS -> "Isi skrip terlalu panjang (maksimal $MAX_SCRIPT_CHARS karakter)."
    content.indexOf('\u0000') >= 0 -> "Isi skrip mengandung karakter tidak sah."
    else -> null
  }

  fun ruleError(rule: AutomationRuleInfo): String? = when {
    rule.name.isBlank() || rule.name.length > MAX_NAME_CHARS -> "Nama aturan wajib diisi (maksimal $MAX_NAME_CHARS karakter)."
    rule.trigger !in TRIGGERS -> "Pemicu tidak dikenal. Pilih salah satu: ${TRIGGERS.joinToString()}."
    rule.command.isBlank() -> "Perintah aturan kosong."
    rule.command.length > MAX_COMMAND_CHARS -> "Perintah terlalu panjang (maksimal $MAX_COMMAND_CHARS karakter)."
    rule.trigger == TRIGGER_DAILY && (rule.hour !in 0..23 || rule.minute !in 0..59) ->
      "Jadwal harian butuh hour 0-23 dan minute 0-59."
    rule.trigger == TRIGGER_INTERVAL && rule.intervalMinutes < MIN_INTERVAL_MINUTES ->
      "Interval minimal $MIN_INTERVAL_MINUTES menit (batas Android)."
    else -> null
  }
}

/**
 * Alat untuk membuat tombol widget (~/.shortcuts) dan aturan otomatisasi. Aktif mengikuti saklar
 * kontrol terminal, karena skrip dan aturan pada akhirnya menjalankan perintah shell.
 */
class AutomationMcpApp(
  private val hostProvider: () -> AutomationHostBridge?,
  initialActive: Boolean = false,
  private val newRuleId: () -> String = { "ai_" + System.currentTimeMillis() },
) : McpApp {
  override val id: String = ID
  override val name: String = "Widget & Otomatisasi"
  @Volatile override var isActive: Boolean = initialActive

  override val tools: List<McpToolDefinition> =
    listOf(
      McpToolDefinition(
        name = "list",
        description = "Lists widget scripts in ~/.shortcuts and the app's automation rules.",
        inputSchema = schema(),
      ),
      McpToolDefinition(
        name = "read_script",
        description = "Reads one widget script from ~/.shortcuts (or ~/.shortcuts/tasks when background=true).",
        inputSchema = schema(listOf("name")) {
          property("name", "string", "Script file name, e.g. update-pkg.sh")
          property("background", "boolean", "True for scripts in ~/.shortcuts/tasks.")
        },
      ),
      McpToolDefinition(
        name = "save_script",
        description =
          "Creates or replaces a home screen widget script in ~/.shortcuts and makes it executable. " +
            "background=true saves to ~/.shortcuts/tasks, which runs without opening a terminal.",
        inputSchema = schema(listOf("name", "content")) {
          property("name", "string", "Script file name without folders, e.g. backup.sh")
          property("content", "string", "Full script text. A bash shebang is added if missing.")
          property("background", "boolean", "Run silently in the background instead of in a terminal.")
        },
      ),
      McpToolDefinition(
        name = "save_rule",
        description =
          "Creates or updates an automation rule that runs a shell command automatically. " +
            "Triggers: boot, schedule_daily (hour, minute), interval (intervalMinutes >= 15), " +
            "wifi_connected, power_connected. Pass id to update an existing rule.",
        inputSchema = schema(listOf("name", "trigger", "command")) {
          property("id", "string", "Existing rule id when updating.")
          property("name", "string", "Short rule name.")
          property("trigger", "string", "One of: ${AutomationSpec.TRIGGERS.joinToString()}.")
          property("command", "string", "Shell command, e.g. ~/.shortcuts/tasks/backup.sh")
          property("hour", "integer", "0-23, for schedule_daily.")
          property("minute", "integer", "0-59, for schedule_daily.")
          property("intervalMinutes", "integer", "For interval; at least 15.")
          property("enabled", "boolean", "Defaults to true.")
        },
      ),
      McpToolDefinition(
        name = "delete_rule",
        description = "Deletes an automation rule by id.",
        inputSchema = schema(listOf("id")) { property("id", "string", "Rule id from list.") },
      ),
    )

  override suspend fun callTool(toolName: String, arguments: JsonObject?): McpToolResult {
    val host = hostProvider() ?: return failure("Fitur widget dan otomatisasi tidak tersedia.")
    val args = arguments ?: JsonObject(emptyMap())
    return withContext(Dispatchers.IO) {
      when (toolName) {
        "list" -> list(host)
        "read_script" -> readScript(host, args)
        "save_script" -> saveScript(host, args)
        "save_rule" -> saveRule(host, args)
        "delete_rule" -> deleteRule(host, args)
        else -> failure("Tool tidak dikenal.")
      }
    }
  }

  private fun list(host: AutomationHostBridge): McpToolResult {
    val scripts = host.listScripts()
    val rules = host.listRules()
    val json = buildJsonObject {
      put("automationEnabled", host.isAutomationEnabled())
      put("scripts", buildJsonArray {
        scripts.forEach { add(buildJsonObject { put("name", it.name); put("background", it.background) }) }
      })
      put("rules", buildJsonArray {
        rules.forEach {
          add(buildJsonObject {
            put("id", it.id)
            put("name", it.name)
            put("trigger", it.trigger)
            put("command", it.command)
            put("hour", it.hour)
            put("minute", it.minute)
            put("intervalMinutes", it.intervalMinutes)
            put("enabled", it.enabled)
          })
        }
      })
    }
    return success(json.toString())
  }

  private fun readScript(host: AutomationHostBridge, args: JsonObject): McpToolResult {
    val name = args.text("name").orEmpty()
    AutomationSpec.nameError(name)?.let { return failure(it) }
    val content = host.readScript(name, args.flag("background") ?: false)
      ?: return failure("File tidak ditemukan: $name")
    return success(content)
  }

  private fun saveScript(host: AutomationHostBridge, args: JsonObject): McpToolResult {
    val name = args.text("name").orEmpty()
    val content = args.text("content").orEmpty()
    (AutomationSpec.nameError(name) ?: AutomationSpec.scriptError(content))?.let { return failure(it) }
    return try {
      val path = host.saveScript(name, AutomationSpec.normalizeScript(content), args.flag("background") ?: false)
      success("Skrip disimpan di $path. Skrip muncul di widget Cyberorg di layar utama.")
    } catch (e: Exception) {
      failure("Gagal menyimpan skrip: ${e.message ?: e::class.java.simpleName}")
    }
  }

  private fun saveRule(host: AutomationHostBridge, args: JsonObject): McpToolResult {
    val requestedId = args.text("id")?.takeIf { it.isNotBlank() }
    val existing = requestedId?.let { wanted -> host.listRules().firstOrNull { it.id == wanted } }
    if (requestedId != null && existing == null) return failure("Aturan dengan id $requestedId tidak ada.")
    val rule = AutomationRuleInfo(
      id = requestedId ?: newRuleId(),
      name = args.text("name").orEmpty().trim(),
      trigger = args.text("trigger").orEmpty(),
      command = args.text("command").orEmpty(),
      hour = args.number("hour") ?: existing?.hour ?: -1,
      minute = args.number("minute") ?: existing?.minute ?: 0,
      intervalMinutes = args.number("intervalMinutes") ?: existing?.intervalMinutes ?: 60,
      enabled = args.flag("enabled") ?: true,
    )
    AutomationSpec.ruleError(rule)?.let { return failure(it) }
    host.saveRule(rule.copy(hour = rule.hour.coerceIn(0, 23)))
    val warning =
      if (host.isAutomationEnabled()) {
        ""
      } else {
        " Saklar Otomatisasi di Pengaturan masih mati, jadi aturan belum akan berjalan sampai dinyalakan pengguna."
      }
    return success("Aturan '${rule.name}' disimpan (id ${rule.id}).$warning")
  }

  private fun deleteRule(host: AutomationHostBridge, args: JsonObject): McpToolResult {
    val ruleId = args.text("id").orEmpty()
    return if (ruleId.isNotBlank() && host.deleteRule(ruleId)) {
      success("Aturan $ruleId dihapus.")
    } else {
      failure("Aturan dengan id '$ruleId' tidak ada.")
    }
  }

  private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

  private fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

  private fun JsonObject.number(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

  private fun success(text: String) = McpToolResult(listOf(McpToolContent(text = text)))

  private fun failure(text: String) = McpToolResult(listOf(McpToolContent(text = text)), isError = true)

  private class Properties {
    val entries = LinkedHashMap<String, Pair<String, String>>()

    fun property(name: String, type: String, description: String) {
      entries[name] = type to description
    }
  }

  private fun schema(required: List<String> = emptyList(), build: Properties.() -> Unit = {}): JsonObject {
    val properties = Properties().apply(build)
    return buildJsonObject {
      put("type", "object")
      putJsonObject("properties") {
        properties.entries.forEach { (key, value) ->
          putJsonObject(key) {
            put("type", value.first)
            put("description", value.second)
          }
        }
      }
      put("required", buildJsonArray { required.forEach { add(JsonPrimitive(it)) } })
      put("additionalProperties", false)
    }
  }

  companion object {
    const val ID = "automation"
  }
}
