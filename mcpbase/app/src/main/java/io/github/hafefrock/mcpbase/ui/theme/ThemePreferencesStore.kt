package io.github.hafefrock.mcpbase.ui.theme

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

enum class AppTheme(
  val id: String,
  val displayName: String,
) {
  DEFAULT(id = "default", displayName = "Default"),
  CYBERPUNK(id = "cyberpunk", displayName = "Cyberpunk"),
  HACKER(id = "hacker", displayName = "Hacker"),
  ;

  companion object {
    fun fromId(id: String?): AppTheme {
      return entries.firstOrNull { it.id == id } ?: DEFAULT
    }
  }
}

interface ThemePreferencesStore {
  val selectedThemeFlow: Flow<AppTheme>

  val currentTheme: AppTheme

  suspend fun getSelectedTheme(): AppTheme

  suspend fun setSelectedTheme(theme: AppTheme)

  fun setSelectedThemeImmediate(theme: AppTheme)
}

private val Context.uiThemeDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "mcpbase_ui_prefs")

class DataStoreThemePreferencesStore(
  context: Context,
) : ThemePreferencesStore {
  private val dataStore = context.applicationContext.uiThemeDataStore
  private val persistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val immediateTheme = MutableStateFlow<AppTheme?>(null)

  override val currentTheme: AppTheme
    get() = immediateTheme.value ?: AppTheme.DEFAULT

  override val selectedThemeFlow: Flow<AppTheme> =
    combine(
      dataStore.data.map { prefs -> AppTheme.fromId(prefs[KEY_SELECTED_THEME]) },
      immediateTheme,
    ) { persisted, override ->
      override ?: persisted
    }

  override suspend fun getSelectedTheme(): AppTheme =
    immediateTheme.value ?: selectedThemeFlow.first()

  override suspend fun setSelectedTheme(theme: AppTheme) {
    immediateTheme.value = theme
    dataStore.edit { prefs -> prefs[KEY_SELECTED_THEME] = theme.id }
  }

  override fun setSelectedThemeImmediate(theme: AppTheme) {
    immediateTheme.value = theme
    persistenceScope.launch {
      dataStore.edit { prefs -> prefs[KEY_SELECTED_THEME] = theme.id }
    }
  }

  companion object {
    private val KEY_SELECTED_THEME = stringPreferencesKey("selected_app_theme")
  }
}

class InMemoryThemePreferencesStore(
  initialTheme: AppTheme = AppTheme.DEFAULT,
) : ThemePreferencesStore {
  private val _selectedTheme = MutableStateFlow(initialTheme)
  override val selectedThemeFlow: Flow<AppTheme> = _selectedTheme.asStateFlow()

  override val currentTheme: AppTheme
    get() = _selectedTheme.value

  override suspend fun getSelectedTheme(): AppTheme = _selectedTheme.value

  override suspend fun setSelectedTheme(theme: AppTheme) {
    _selectedTheme.value = theme
  }

  override fun setSelectedThemeImmediate(theme: AppTheme) {
    _selectedTheme.value = theme
  }
}
