package io.github.hafefrock.mcpbase.apps

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

class PinnedUserAppMcpApp(
  private val record: PinnedUserAppRecord,
  private val capabilitiesSnapshot: PinnedUserAppCapabilities?,
  private val bridge: UserAppBridge,
) : McpApp {
  override val id: String = record.appId
  override val name: String = record.displayName
  @Volatile override var isActive: Boolean = record.enabled

  override val isUserApp: Boolean = true
  override val packageName: String = record.packageName
  override val versionName: String? = capabilitiesSnapshot?.versionName?.takeIf { it.isNotBlank() }
  override val isSensitiveProtected: Boolean =
    capabilitiesSnapshot?.isSensitive == true ||
      SensitiveScreenGuard.isSensitiveApp(record.packageName, record.displayName)
  override val userAppAccessMode: PinnedAppAccessMode =
    if (isSensitiveProtected) PinnedAppAccessMode.LAUNCH_AND_INTENT else record.accessMode
  override val userAppNote: String = record.customNote.trim()

  override val capabilities: Set<String> = buildSet {
    add("open")
    if (capabilitiesSnapshot?.supportsShareText == true) add("share_text")
    add("open_uri")
    if (!isSensitiveProtected) {
      when (userAppAccessMode) {
        PinnedAppAccessMode.LAUNCH_AND_INTENT -> Unit
        PinnedAppAccessMode.READ_ONLY -> add("read")
        PinnedAppAccessMode.INTERACTIVE -> {
          add("read")
          add("tap")
          add("input")
          add("scroll")
        }
      }
    }
  }

  private fun noteSuffix(): String =
    if (userAppNote.isNotEmpty()) " User instruction for ${record.displayName}: $userAppNote" else ""

  override val tools: List<McpToolDefinition> = buildList {
    val noteHint = noteSuffix()
    add(
      McpToolDefinition(
        name = "open",
        description = "Launches ${record.displayName} (${record.packageName}) to the foreground.$noteHint",
        inputSchema =
          buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {}
            put("additionalProperties", false)
          },
      )
    )
    add(
      McpToolDefinition(
        name = "info",
        description = "Returns installed version, supported intent capabilities, access mode, and user notes for ${record.displayName}.",
        inputSchema =
          buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {}
            put("additionalProperties", false)
          },
      )
    )
    if (capabilitiesSnapshot?.supportsShareText == true) {
      add(
        McpToolDefinition(
          name = "share_text",
          description = "Sends plain text directly into ${record.displayName} using Android ACTION_SEND.$noteHint",
          inputSchema =
            buildJsonObject {
              put("type", "object")
              putJsonObject("properties") {
                putJsonObject("text") {
                  put("type", "string")
                  put("description", "Text content to send into ${record.displayName}.")
                }
              }
              put("required", buildJsonArray { add(JsonPrimitive("text")) })
              put("additionalProperties", false)
            },
        )
      )
    }
    add(
      McpToolDefinition(
        name = "open_uri",
        description = "Opens an HTTP/HTTPS or app-specific deep link URI directly inside ${record.displayName}.$noteHint",
        inputSchema =
          buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
              putJsonObject("uri") {
                put("type", "string")
                put("description", "Target URI supported by ${record.displayName}.")
              }
            }
            put("required", buildJsonArray { add(JsonPrimitive("uri")) })
            put("additionalProperties", false)
          },
      )
    )
    if (!isSensitiveProtected &&
      (userAppAccessMode == PinnedAppAccessMode.READ_ONLY ||
        userAppAccessMode == PinnedAppAccessMode.INTERACTIVE)
    ) {
      add(
        McpToolDefinition(
          name = "read",
          description =
            "Reads visible UI elements ONLY while ${record.displayName} (${record.packageName}) is in the foreground.$noteHint",
          inputSchema =
            buildJsonObject {
              put("type", "object")
              putJsonObject("properties") {
                putJsonObject("max_nodes") {
                  put("type", "integer")
                  put("description", "Maximum number of UI nodes to return (default 120).")
                }
              }
              put("additionalProperties", false)
            },
        )
      )
    }
    if (!isSensitiveProtected && userAppAccessMode == PinnedAppAccessMode.INTERACTIVE) {
      add(
        McpToolDefinition(
          name = "tap",
          description =
            "Taps a UI element or screen coordinates ONLY while ${record.displayName} (${record.packageName}) is active.$noteHint",
          inputSchema =
            buildJsonObject {
              put("type", "object")
              putJsonObject("properties") {
                putJsonObject("target") {
                  put("type", "string")
                  put("description", "Visible text, content description, or view ID to tap.")
                }
                putJsonObject("x") {
                  put("type", "number")
                  put("description", "Optional screen X coordinate in pixels.")
                }
                putJsonObject("y") {
                  put("type", "number")
                  put("description", "Optional screen Y coordinate in pixels.")
                }
              }
              put("additionalProperties", false)
            },
        )
      )
      add(
        McpToolDefinition(
          name = "input",
          description =
            "Types text into an editable field ONLY while ${record.displayName} (${record.packageName}) is active.$noteHint",
          inputSchema =
            buildJsonObject {
              put("type", "object")
              putJsonObject("properties") {
                putJsonObject("text") {
                  put("type", "string")
                  put("description", "Text to enter into the input field.")
                }
                putJsonObject("target") {
                  put("type", "string")
                  put("description", "Optional hint, label, or viewId of the input field.")
                }
              }
              put("required", buildJsonArray { add(JsonPrimitive("text")) })
              put("additionalProperties", false)
            },
        )
      )
      add(
        McpToolDefinition(
          name = "scroll",
          description =
            "Scrolls the screen ONLY while ${record.displayName} (${record.packageName}) is active.$noteHint",
          inputSchema =
            buildJsonObject {
              put("type", "object")
              putJsonObject("properties") {
                putJsonObject("direction") {
                  put("type", "string")
                  put("description", "Scroll direction: up, down, left, or right.")
                }
              }
              put("required", buildJsonArray { add(JsonPrimitive("direction")) })
              put("additionalProperties", false)
            },
        )
      )
    }
  }

  override suspend fun callTool(toolName: String, arguments: JsonObject?): McpToolResult {
    return when (toolName) {
      "open" -> toActionResult(bridge.openApp(record.packageName))
      "info" -> handleInfo()
      "share_text" -> handleShareText(arguments)
      "open_uri" -> handleOpenUri(arguments)
      "read" -> handleRead(arguments)
      "tap" -> handleTap(arguments)
      "input" -> handleInput(arguments)
      "scroll" -> handleScroll(arguments)
      else -> McpToolResult(listOf(McpToolContent(text = "Unknown tool: $toolName")), isError = true)
    }
  }

  private suspend fun handleInfo(): McpToolResult {
    val latest = bridge.inspectCapabilities(record.packageName) ?: capabilitiesSnapshot
    val payload =
      buildJsonObject {
        put("appId", record.appId)
        put("displayName", record.displayName)
        put("packageName", record.packageName)
        put("installed", latest != null)
        put("versionName", latest?.versionName.orEmpty())
        put("versionCode", latest?.versionCode ?: 0L)
        put("hasLauncher", latest?.hasLauncher ?: false)
        put("supportsShareText", latest?.supportsShareText ?: false)
        put("accessMode", userAppAccessMode.id)
        put("isSensitiveProtected", isSensitiveProtected)
        put("customNote", userAppNote)
      }.toString()
    return McpToolResult(listOf(McpToolContent(text = payload)))
  }

  private suspend fun handleShareText(arguments: JsonObject?): McpToolResult {
    if (capabilitiesSnapshot?.supportsShareText != true) {
      return McpToolResult(
        listOf(McpToolContent(text = "${record.displayName} tidak mendukung share_text.")),
        isError = true,
      )
    }
    val text = (arguments?.get("text") as? JsonPrimitive)?.takeIf { it.isString }?.content
    if (text.isNullOrEmpty()) {
      return McpToolResult(
        listOf(McpToolContent(text = "Missing required string parameter 'text'.")),
        isError = true,
      )
    }
    return toActionResult(bridge.shareText(record.packageName, text))
  }

  private suspend fun handleOpenUri(arguments: JsonObject?): McpToolResult {
    val uri = (arguments?.get("uri") as? JsonPrimitive)?.takeIf { it.isString }?.content
    if (uri.isNullOrBlank()) {
      return McpToolResult(
        listOf(McpToolContent(text = "Missing required string parameter 'uri'.")),
        isError = true,
      )
    }
    return toActionResult(bridge.openUri(record.packageName, uri))
  }

  private suspend fun handleRead(arguments: JsonObject?): McpToolResult {
    if (isSensitiveProtected ||
      (userAppAccessMode != PinnedAppAccessMode.READ_ONLY &&
        userAppAccessMode != PinnedAppAccessMode.INTERACTIVE)
    ) {
      return McpToolResult(
        listOf(McpToolContent(text = "Akses baca layar dinonaktifkan untuk ${record.displayName}.")),
        isError = true,
      )
    }
    val maxNodes =
      ((arguments?.get("max_nodes") as? JsonPrimitive)?.intOrNull ?: 120).coerceIn(1, 300)
    return when (val res = bridge.readAppScreen(record.packageName, maxNodes)) {
      is ScreenReadResult.Ok -> {
        val payload =
          buildJsonObject {
            put("packageName", res.dump.packageName)
            put("truncated", res.dump.truncated)
            put(
              "nodes",
              buildJsonArray {
                for (node in res.dump.nodes) {
                  add(
                    buildJsonObject {
                      put("index", node.index)
                      put("className", node.className)
                      node.text?.let { put("text", it) }
                      node.contentDescription?.let { put("contentDescription", it) }
                      node.viewId?.let { put("viewId", it) }
                      put("bounds", JsonArray(node.bounds.map { JsonPrimitive(it) }))
                      put("clickable", node.isClickable)
                      put("editable", node.isEditable)
                      put("scrollable", node.isScrollable)
                    }
                  )
                }
              },
            )
          }.toString()
        McpToolResult(listOf(McpToolContent(text = payload)))
      }
      is ScreenReadResult.Err ->
        McpToolResult(listOf(McpToolContent(text = res.message)), isError = true)
    }
  }

  private suspend fun handleTap(arguments: JsonObject?): McpToolResult {
    if (isSensitiveProtected || userAppAccessMode != PinnedAppAccessMode.INTERACTIVE) {
      return McpToolResult(
        listOf(McpToolContent(text = "Akses ketuk interaktif dinonaktifkan untuk ${record.displayName}.")),
        isError = true,
      )
    }
    val target = (arguments?.get("target") as? JsonPrimitive)?.takeIf { it.isString }?.content
    val x = (arguments?.get("x") as? JsonPrimitive)?.floatOrNull
    val y = (arguments?.get("y") as? JsonPrimitive)?.floatOrNull
    if (target.isNullOrBlank() && (x == null || y == null)) {
      return McpToolResult(
        listOf(McpToolContent(text = "Provide either 'target' or numeric 'x' and 'y'.")),
        isError = true,
      )
    }
    return toScreenResult(bridge.tapOnApp(record.packageName, target = target, x = x, y = y))
  }

  private suspend fun handleInput(arguments: JsonObject?): McpToolResult {
    if (isSensitiveProtected || userAppAccessMode != PinnedAppAccessMode.INTERACTIVE) {
      return McpToolResult(
        listOf(McpToolContent(text = "Akses input teks dinonaktifkan untuk ${record.displayName}.")),
        isError = true,
      )
    }
    val text = (arguments?.get("text") as? JsonPrimitive)?.takeIf { it.isString }?.content
    if (text == null) {
      return McpToolResult(
        listOf(McpToolContent(text = "Missing required string parameter 'text'.")),
        isError = true,
      )
    }
    val target = (arguments["target"] as? JsonPrimitive)?.takeIf { it.isString }?.content
    return toScreenResult(bridge.inputOnApp(record.packageName, text = text, target = target))
  }

  private suspend fun handleScroll(arguments: JsonObject?): McpToolResult {
    if (isSensitiveProtected || userAppAccessMode != PinnedAppAccessMode.INTERACTIVE) {
      return McpToolResult(
        listOf(McpToolContent(text = "Akses scroll interaktif dinonaktifkan untuk ${record.displayName}.")),
        isError = true,
      )
    }
    val direction = (arguments?.get("direction") as? JsonPrimitive)?.takeIf { it.isString }?.content
    if (direction.isNullOrBlank()) {
      return McpToolResult(
        listOf(McpToolContent(text = "Missing required string parameter 'direction'.")),
        isError = true,
      )
    }
    return toScreenResult(bridge.scrollOnApp(record.packageName, direction))
  }

  private fun toActionResult(res: UserAppActionResult): McpToolResult {
    return when (res) {
      is UserAppActionResult.Ok -> McpToolResult(listOf(McpToolContent(text = res.message)))
      is UserAppActionResult.Err -> McpToolResult(listOf(McpToolContent(text = res.message)), isError = true)
    }
  }

  private fun toScreenResult(res: ScreenActionResult): McpToolResult {
    return when (res) {
      is ScreenActionResult.Ok -> McpToolResult(listOf(McpToolContent(text = res.message)))
      is ScreenActionResult.Err -> McpToolResult(listOf(McpToolContent(text = res.message)), isError = true)
    }
  }
}
