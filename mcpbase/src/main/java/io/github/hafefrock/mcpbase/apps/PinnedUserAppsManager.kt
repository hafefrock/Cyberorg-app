package io.github.hafefrock.mcpbase.apps

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class PinnedUserAppsManager(
  private val appRegistry: AppRegistry,
  private val store: PinnedUserAppsStore,
  private val bridge: UserAppBridge,
  private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
  private val mutex = Mutex()

  val preferencesFlow: StateFlow<PinnedAppsPreferences> =
    store.preferencesFlow.stateIn(
      scope = scope,
      started = SharingStarted.Eagerly,
      initialValue = PinnedAppsPreferences(),
    )

  fun restoreInBackground() {
    scope.launch { restore() }
  }

  suspend fun restore() {
    mutex.withLock {
      val records = store.currentRecords()
      val updated = mutableListOf<PinnedUserAppRecord>()
      var dirty = false
      for (record in records) {
        val caps = bridge.inspectCapabilities(record.packageName)
        val isSensitive =
          caps?.isSensitive == true ||
            SensitiveScreenGuard.isSensitiveApp(record.packageName, record.displayName)
        val normalizedRecord =
          if (isSensitive && record.accessMode != PinnedAppAccessMode.LAUNCH_AND_INTENT) {
            dirty = true
            record.copy(accessMode = PinnedAppAccessMode.LAUNCH_AND_INTENT)
          } else {
            record
          }
        updated.add(normalizedRecord)
        appRegistry.register(
          PinnedUserAppMcpApp(
            record = normalizedRecord,
            capabilitiesSnapshot = caps,
            bridge = bridge,
          )
        )
      }
      if (dirty) {
        store.saveRecords(updated)
      }
    }
  }

  suspend fun listPickerItems(): List<InstalledAppPickerItem> {
    val prefs = store.currentPreferences()
    val pinnedPackages = store.currentRecords().map { it.packageName }.toSet()
    return bridge.listPickerApps(includeSystem = prefs.showSystemAppsInPicker).map { item ->
      item.copy(isAlreadyPinned = item.packageName in pinnedPackages)
    }
  }

  suspend fun pinApp(
    packageName: String,
    displayName: String,
    accessMode: PinnedAppAccessMode,
    customNote: String = "",
  ): PinnedUserAppRecord =
    mutex.withLock {
      val cleanPkg = packageName.trim()
      require(cleanPkg.isNotEmpty()) { "packageName must not be empty" }
      val cleanName = displayName.trim().ifBlank { cleanPkg }
      val caps = bridge.inspectCapabilities(cleanPkg)
      val isSensitive =
        caps?.isSensitive == true || SensitiveScreenGuard.isSensitiveApp(cleanPkg, cleanName)
      val effectiveMode =
        if (isSensitive) PinnedAppAccessMode.LAUNCH_AND_INTENT else accessMode

      val existing = store.currentRecords().toMutableList()
      val existingIndex = existing.indexOfFirst { it.packageName == cleanPkg }
      val record =
        if (existingIndex >= 0) {
          existing[existingIndex].copy(
            displayName = cleanName,
            enabled = true,
            accessMode = effectiveMode,
            customNote = customNote.trim(),
          )
        } else {
          PinnedUserAppRecord(
            appId = PinnedUserAppIdGenerator.generate(cleanPkg, cleanName),
            packageName = cleanPkg,
            displayName = cleanName,
            enabled = true,
            accessMode = effectiveMode,
            customNote = customNote.trim(),
            addedAtEpochMs = System.currentTimeMillis(),
          )
        }

      if (existingIndex >= 0) {
        existing[existingIndex] = record
      } else {
        existing.add(record)
      }
      store.saveRecords(existing)
      appRegistry.register(
        PinnedUserAppMcpApp(
          record = record,
          capabilitiesSnapshot = caps,
          bridge = bridge,
        )
      )
      record
    }

  suspend fun setEnabled(appId: String, enabled: Boolean): Boolean =
    mutex.withLock {
      val records = store.currentRecords().toMutableList()
      val index = records.indexOfFirst { it.appId == appId }
      if (index < 0) return@withLock false
      val updated = records[index].copy(enabled = enabled)
      records[index] = updated
      store.saveRecords(records)
      appRegistry.setAppActive(appId, enabled)
      true
    }

  suspend fun updateConfig(
    appId: String,
    accessMode: PinnedAppAccessMode,
    customNote: String,
  ): Boolean =
    mutex.withLock {
      val records = store.currentRecords().toMutableList()
      val index = records.indexOfFirst { it.appId == appId }
      if (index < 0) return@withLock false
      val current = records[index]
      val caps = bridge.inspectCapabilities(current.packageName)
      val isSensitive =
        caps?.isSensitive == true ||
          SensitiveScreenGuard.isSensitiveApp(current.packageName, current.displayName)
      val effectiveMode =
        if (isSensitive) PinnedAppAccessMode.LAUNCH_AND_INTENT else accessMode
      val updated =
        current.copy(
          accessMode = effectiveMode,
          customNote = customNote.trim(),
        )
      records[index] = updated
      store.saveRecords(records)
      appRegistry.register(
        PinnedUserAppMcpApp(
          record = updated,
          capabilitiesSnapshot = caps,
          bridge = bridge,
        )
      )
      true
    }

  suspend fun unpinApp(appId: String): Boolean =
    mutex.withLock {
      val records = store.currentRecords()
      val remaining = records.filterNot { it.appId == appId }
      if (remaining.size == records.size) return@withLock false
      store.saveRecords(remaining)
      appRegistry.unregister(appId)
      true
    }

  suspend fun setDefaultAccessMode(mode: PinnedAppAccessMode) {
    store.setDefaultAccessMode(mode)
  }

  suspend fun setShowSystemAppsInPicker(show: Boolean) {
    store.setShowSystemAppsInPicker(show)
  }
}
