package io.github.hafefrock.mcpbase.apps

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

data class PinnedAppsPreferences(
  val defaultAccessMode: PinnedAppAccessMode = PinnedAppAccessMode.LAUNCH_AND_INTENT,
  val showSystemAppsInPicker: Boolean = false,
)

interface PinnedUserAppsStore {
  val recordsFlow: Flow<List<PinnedUserAppRecord>>
  val preferencesFlow: Flow<PinnedAppsPreferences>

  suspend fun currentRecords(): List<PinnedUserAppRecord>

  suspend fun currentPreferences(): PinnedAppsPreferences

  suspend fun saveRecords(records: List<PinnedUserAppRecord>)

  suspend fun setDefaultAccessMode(mode: PinnedAppAccessMode)

  suspend fun setShowSystemAppsInPicker(show: Boolean)
}

private val Context.pinnedUserAppsDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "mcpbase_pinned_user_apps")

class DataStorePinnedUserAppsStore(
  context: Context,
) : PinnedUserAppsStore {
  private val dataStore = context.applicationContext.pinnedUserAppsDataStore
  private val json = Json { ignoreUnknownKeys = true }

  override val recordsFlow: Flow<List<PinnedUserAppRecord>> =
    dataStore.data.map { prefs -> decodeRecords(prefs[RECORDS_KEY]) }

  override val preferencesFlow: Flow<PinnedAppsPreferences> =
    dataStore.data.map { prefs ->
      PinnedAppsPreferences(
        defaultAccessMode = PinnedAppAccessMode.fromId(prefs[DEFAULT_MODE_KEY]),
        showSystemAppsInPicker = prefs[SHOW_SYSTEM_KEY] ?: false,
      )
    }

  override suspend fun currentRecords(): List<PinnedUserAppRecord> = recordsFlow.first()

  override suspend fun currentPreferences(): PinnedAppsPreferences = preferencesFlow.first()

  override suspend fun saveRecords(records: List<PinnedUserAppRecord>) {
    val encoded = encodeRecords(records)
    dataStore.edit { prefs -> prefs[RECORDS_KEY] = encoded }
  }

  override suspend fun setDefaultAccessMode(mode: PinnedAppAccessMode) {
    dataStore.edit { prefs -> prefs[DEFAULT_MODE_KEY] = mode.id }
  }

  override suspend fun setShowSystemAppsInPicker(show: Boolean) {
    dataStore.edit { prefs -> prefs[SHOW_SYSTEM_KEY] = show }
  }

  private fun encodeRecords(records: List<PinnedUserAppRecord>): String {
    return buildJsonArray {
      for (record in records) {
        add(
          buildJsonObject {
            put("appId", record.appId)
            put("packageName", record.packageName)
            put("displayName", record.displayName)
            put("enabled", record.enabled)
            put("accessMode", record.accessMode.id)
            put("customNote", record.customNote)
            put("addedAtEpochMs", record.addedAtEpochMs)
          }
        )
      }
    }.toString()
  }

  private fun decodeRecords(raw: String?): List<PinnedUserAppRecord> {
    if (raw.isNullOrBlank()) return emptyList()
    val array = runCatching { json.parseToJsonElement(raw) as? JsonArray }.getOrNull() ?: return emptyList()
    return array.mapNotNull { element ->
      val obj = element as? JsonObject ?: return@mapNotNull null
      val appId = (obj["appId"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@mapNotNull null
      val pkg = (obj["packageName"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@mapNotNull null
      val displayName = (obj["displayName"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: pkg
      val enabled = (obj["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true
      val mode = PinnedAppAccessMode.fromId((obj["accessMode"] as? JsonPrimitive)?.content)
      val note = (obj["customNote"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
      val addedAt = (obj["addedAtEpochMs"] as? JsonPrimitive)?.longOrNull ?: 0L
      PinnedUserAppRecord(
        appId = appId,
        packageName = pkg,
        displayName = displayName,
        enabled = enabled,
        accessMode = mode,
        customNote = note,
        addedAtEpochMs = addedAt,
      )
    }
  }

  private companion object {
    val RECORDS_KEY = stringPreferencesKey("pinned_user_apps_json")
    val DEFAULT_MODE_KEY = stringPreferencesKey("pinned_apps_default_mode")
    val SHOW_SYSTEM_KEY = booleanPreferencesKey("pinned_apps_show_system")
  }
}

class InMemoryPinnedUserAppsStore(
  initialRecords: List<PinnedUserAppRecord> = emptyList(),
  initialPreferences: PinnedAppsPreferences = PinnedAppsPreferences(),
) : PinnedUserAppsStore {
  private val mutex = Mutex()
  private val _records = MutableStateFlow(initialRecords)
  private val _preferences = MutableStateFlow(initialPreferences)

  override val recordsFlow: Flow<List<PinnedUserAppRecord>> = _records.asStateFlow()
  override val preferencesFlow: Flow<PinnedAppsPreferences> = _preferences.asStateFlow()

  override suspend fun currentRecords(): List<PinnedUserAppRecord> = mutex.withLock { _records.value }

  override suspend fun currentPreferences(): PinnedAppsPreferences = mutex.withLock { _preferences.value }

  override suspend fun saveRecords(records: List<PinnedUserAppRecord>) {
    mutex.withLock { _records.value = records.toList() }
  }

  override suspend fun setDefaultAccessMode(mode: PinnedAppAccessMode) {
    mutex.withLock { _preferences.value = _preferences.value.copy(defaultAccessMode = mode) }
  }

  override suspend fun setShowSystemAppsInPicker(show: Boolean) {
    mutex.withLock { _preferences.value = _preferences.value.copy(showSystemAppsInPicker = show) }
  }
}
