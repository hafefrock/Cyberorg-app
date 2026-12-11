package io.github.hafefrock.mcpbase

import io.github.hafefrock.mcpbase.apps.AppRegistry
import io.github.hafefrock.mcpbase.apps.InMemoryPinnedUserAppsStore
import io.github.hafefrock.mcpbase.apps.InstalledAppPickerItem
import io.github.hafefrock.mcpbase.apps.PinnedAppAccessMode
import io.github.hafefrock.mcpbase.apps.PinnedUserAppIdGenerator
import io.github.hafefrock.mcpbase.apps.PinnedUserAppMcpApp
import io.github.hafefrock.mcpbase.apps.PinnedUserAppRecord
import io.github.hafefrock.mcpbase.apps.PinnedUserAppsManager
import io.github.hafefrock.mcpbase.apps.ScreenActionResult
import io.github.hafefrock.mcpbase.apps.ScreenDump
import io.github.hafefrock.mcpbase.apps.ScreenNodeInfo
import io.github.hafefrock.mcpbase.apps.ScreenReadResult
import io.github.hafefrock.mcpbase.apps.SensitiveScreenGuard
import io.github.hafefrock.mcpbase.apps.ToolDispatchResult
import io.github.hafefrock.mcpbase.apps.UserAppActionResult
import io.github.hafefrock.mcpbase.apps.UserAppBridge
import io.github.hafefrock.mcpbase.apps.PinnedUserAppCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinnedUserAppsTest {
  private class FakeUserAppBridge : UserAppBridge {
    val calls = mutableListOf<String>()
    var capsMap = mutableMapOf<String, PinnedUserAppCapabilities>()
    var pickerList = emptyList<InstalledAppPickerItem>()

    override suspend fun listPickerApps(includeSystem: Boolean): List<InstalledAppPickerItem> =
      pickerList.filter { includeSystem || !it.isSystemApp }

    override suspend fun inspectCapabilities(packageName: String): PinnedUserAppCapabilities? =
      capsMap[packageName]

    override suspend fun openApp(packageName: String): UserAppActionResult {
      calls.add("open:$packageName")
      return UserAppActionResult.Ok("Opened $packageName")
    }

    override suspend fun shareText(packageName: String, text: String): UserAppActionResult {
      calls.add("share:$packageName:$text")
      return UserAppActionResult.Ok("Shared to $packageName")
    }

    override suspend fun openUri(packageName: String, uri: String): UserAppActionResult {
      calls.add("uri:$packageName:$uri")
      return UserAppActionResult.Ok("Opened uri $uri")
    }

    override suspend fun readAppScreen(packageName: String, maxNodes: Int): ScreenReadResult {
      calls.add("read:$packageName:$maxNodes")
      return ScreenReadResult.Ok(
        ScreenDump(
          packageName = packageName,
          nodes =
            listOf(
              ScreenNodeInfo(
                index = 0,
                className = "TextView",
                text = "Chat",
                contentDescription = null,
                viewId = null,
                bounds = listOf(0, 0, 100, 40),
                isClickable = true,
                isEditable = false,
                isScrollable = false,
              )
            ),
          truncated = false,
        )
      )
    }

    override suspend fun tapOnApp(
      packageName: String,
      target: String?,
      x: Float?,
      y: Float?,
    ): ScreenActionResult {
      calls.add("tap:$packageName:$target")
      return ScreenActionResult.Ok("Tapped $target")
    }

    override suspend fun inputOnApp(
      packageName: String,
      text: String,
      target: String?,
    ): ScreenActionResult {
      calls.add("input:$packageName:$text")
      return ScreenActionResult.Ok("Typed $text")
    }

    override suspend fun scrollOnApp(packageName: String, direction: String): ScreenActionResult {
      calls.add("scroll:$packageName:$direction")
      return ScreenActionResult.Ok("Scrolled $direction")
    }
  }

  @Test
  fun generatedAppIdNeverContainsUnderscoreAndIsDeterministic() {
    val id1 = PinnedUserAppIdGenerator.generate("com.whatsapp", "WhatsApp Messenger_Beta")
    val id2 = PinnedUserAppIdGenerator.generate("com.whatsapp", "WhatsApp Messenger_Beta")
    val idOther = PinnedUserAppIdGenerator.generate("com.whatsapp.w4b", "WhatsApp Messenger_Beta")

    assertTrue(id1.startsWith("u-"))
    assertFalse(id1.contains('_'))
    assertEquals(id1, id2)
    assertFalse(id1 == idOther)
  }

  @Test
  fun accessModesExposeExpectedToolsAndRespectSensitiveScreenGuard() = runBlocking {
    val bridge = FakeUserAppBridge()
    bridge.capsMap["com.whatsapp"] =
      PinnedUserAppCapabilities(
        packageName = "com.whatsapp",
        versionName = "2.25",
        versionCode = 225L,
        hasLauncher = true,
        supportsShareText = true,
        isSensitive = false,
      )
    bridge.capsMap["id.co.bri.brimo"] =
      PinnedUserAppCapabilities(
        packageName = "id.co.bri.brimo",
        versionName = "3.0",
        versionCode = 30L,
        hasLauncher = true,
        supportsShareText = false,
        isSensitive = true,
      )

    val store = InMemoryPinnedUserAppsStore()
    val registry = AppRegistry()
    val manager =
      PinnedUserAppsManager(
        appRegistry = registry,
        store = store,
        bridge = bridge,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
      )

    val waRecord =
      manager.pinApp(
        packageName = "com.whatsapp",
        displayName = "WhatsApp",
        accessMode = PinnedAppAccessMode.INTERACTIVE,
        customNote = "Tanya sebelum kirim pesan",
      )

    val waTools = registry.listActiveTools()
    val waToolNames = waTools.map { it.name }.toSet()
    assertEquals(
      setOf(
        "${waRecord.appId}_open",
        "${waRecord.appId}_info",
        "${waRecord.appId}_share_text",
        "${waRecord.appId}_open_uri",
        "${waRecord.appId}_read",
        "${waRecord.appId}_tap",
        "${waRecord.appId}_input",
        "${waRecord.appId}_scroll",
      ),
      waToolNames,
    )
    assertTrue(
      waTools.first { it.name == "${waRecord.appId}_open" }.description.contains("Tanya sebelum kirim pesan"),
    )

    val tapRes =
      registry.callTool(
        "${waRecord.appId}_tap",
        buildJsonObject { put("target", JsonPrimitive("Send")) },
      )
    assertTrue(tapRes is ToolDispatchResult.Success)
    assertTrue("tap:com.whatsapp:Send" in bridge.calls)

    // Sensitive banking app must be forced to LAUNCH_AND_INTENT regardless of requested mode.
    val brimoRecord =
      manager.pinApp(
        packageName = "id.co.bri.brimo",
        displayName = "BRImo",
        accessMode = PinnedAppAccessMode.INTERACTIVE,
      )
    assertEquals(PinnedAppAccessMode.LAUNCH_AND_INTENT, brimoRecord.accessMode)
    val brimoTools = registry.listActiveTools().filter { it.name.startsWith("${brimoRecord.appId}_") }
    assertEquals(
      setOf("${brimoRecord.appId}_open", "${brimoRecord.appId}_info", "${brimoRecord.appId}_open_uri"),
      brimoTools.map { it.name }.toSet(),
    )
    assertTrue(
      SensitiveScreenGuard.isSensitiveApp(brimoRecord.packageName, brimoRecord.displayName),
    )
  }

  @Test
  fun managerUpdatesConfigTogglesAndUnpinsCleanly() = runBlocking {
    val bridge = FakeUserAppBridge()
    bridge.capsMap["com.spotify.music"] =
      PinnedUserAppCapabilities(
        packageName = "com.spotify.music",
        versionName = "8.9",
        versionCode = 89L,
        hasLauncher = true,
        supportsShareText = false,
        isSensitive = false,
      )
    val store = InMemoryPinnedUserAppsStore()
    val registry = AppRegistry()
    val manager =
      PinnedUserAppsManager(
        appRegistry = registry,
        store = store,
        bridge = bridge,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
      )

    val record = manager.pinApp("com.spotify.music", "Spotify", PinnedAppAccessMode.LAUNCH_AND_INTENT)
    assertEquals(1, registry.appsState.value.size)
    assertFalse(registry.listActiveTools().any { it.name == "${record.appId}_read" })

    assertTrue(manager.updateConfig(record.appId, PinnedAppAccessMode.READ_ONLY, "Baca judul lagu"))
    assertTrue(registry.listActiveTools().any { it.name == "${record.appId}_read" })
    assertFalse(registry.listActiveTools().any { it.name == "${record.appId}_tap" })

    assertTrue(manager.setEnabled(record.appId, false))
    assertTrue(registry.listActiveTools().none { it.name.startsWith("${record.appId}_") })

    assertTrue(manager.unpinApp(record.appId))
    assertTrue(registry.appsState.value.isEmpty())
    assertTrue(store.currentRecords().isEmpty())
  }

  @Test
  fun restoreNormalizesSensitiveRecordDowngrade() = runBlocking {
    val bridge = FakeUserAppBridge()
    val store =
      InMemoryPinnedUserAppsStore(
        initialRecords =
          listOf(
            PinnedUserAppRecord(
              appId = "u-bitwarden-1234",
              packageName = "com.x8bit.bitwarden",
              displayName = "Bitwarden",
              enabled = true,
              accessMode = PinnedAppAccessMode.INTERACTIVE,
            )
          )
      )
    val registry = AppRegistry()
    val manager =
      PinnedUserAppsManager(
        appRegistry = registry,
        store = store,
        bridge = bridge,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
      )

    manager.restore()

    val restored = store.currentRecords().single()
    assertEquals(PinnedAppAccessMode.LAUNCH_AND_INTENT, restored.accessMode)
    val summary = registry.appsState.value.single()
    assertTrue(summary.isUserApp)
    assertTrue(summary.isSensitiveProtected)
    assertEquals(PinnedAppAccessMode.LAUNCH_AND_INTENT, summary.userAppAccessMode)
  }
}
