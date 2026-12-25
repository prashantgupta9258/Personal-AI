package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppSettings
import com.example.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "personal_ai_settings"
)

class SettingsRepository(private val context: Context) {

  private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val LANGUAGE = stringPreferencesKey("language")
    val DEFAULT_MODEL_ID = stringPreferencesKey("default_model_id")
    val PREFER_OFFLINE = booleanPreferencesKey("prefer_offline_mode")
    val AUTO_CACHE_ASSETS = booleanPreferencesKey("auto_cache_assets")
    val SAVE_CHAT_HISTORY = booleanPreferencesKey("save_chat_history")
    val STRIP_METADATA = booleanPreferencesKey("strip_attachment_metadata")
    val SEND_WITH_ENTER = booleanPreferencesKey("send_with_enter")
    val SHOW_TIMESTAMPS = booleanPreferencesKey("show_timestamps")
    val TEMPERATURE = floatPreferencesKey("inference_temperature")
    val MAX_OUTPUT_TOKENS = intPreferencesKey("inference_max_output_tokens")
    val CONTEXT_LENGTH = intPreferencesKey("inference_context_length")
    val PREFER_GPU = booleanPreferencesKey("inference_prefer_gpu")
    val LONG_TERM_MEMORY = booleanPreferencesKey("long_term_memory_enabled")
    val STARTER_MODEL_SETUP_DONE = booleanPreferencesKey("starter_model_auto_setup_done")
    val AUTO_DELETE_DAYS = intPreferencesKey("auto_delete_days")
    val ONLINE_QUICK_FACTS = booleanPreferencesKey("online_quick_facts_enabled")
    val ACTIVE_CONVERSATION_ID = stringPreferencesKey("active_conversation_id")
  }

  val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
    val themeName = prefs[Keys.THEME_MODE] ?: ThemeMode.LIGHT.name
    AppSettings(
      themeMode = runCatching { ThemeMode.valueOf(themeName) }.getOrDefault(ThemeMode.LIGHT),
      language = prefs[Keys.LANGUAGE] ?: "English",
      defaultModelId = com.example.data.ai.LocalEngineRegistry.findById(
        prefs[Keys.DEFAULT_MODEL_ID] ?: com.example.data.ai.LocalEngineRegistry.DEFAULT_MODEL_ID
      ).id,
      preferOfflineMode = prefs[Keys.PREFER_OFFLINE] ?: true,
      autoCacheAssets = prefs[Keys.AUTO_CACHE_ASSETS] ?: true,
      saveChatHistory = prefs[Keys.SAVE_CHAT_HISTORY] ?: true,
      stripAttachmentMetadata = prefs[Keys.STRIP_METADATA] ?: true,
      sendWithEnter = prefs[Keys.SEND_WITH_ENTER] ?: true,
      showTimestamps = prefs[Keys.SHOW_TIMESTAMPS] ?: true,
      temperature = (prefs[Keys.TEMPERATURE] ?: 0.5f).coerceIn(0.0f, 1.5f),
      maxOutputTokens = (prefs[Keys.MAX_OUTPUT_TOKENS] ?: 1024).coerceIn(128, 4096),
      contextLength = (prefs[Keys.CONTEXT_LENGTH] ?: 4096).coerceIn(1024, 8192),
      preferGpuBackend = prefs[Keys.PREFER_GPU] ?: true,
      longTermMemoryEnabled = prefs[Keys.LONG_TERM_MEMORY] ?: true,
      autoDeleteDays = (prefs[Keys.AUTO_DELETE_DAYS] ?: 7).coerceIn(0, 365),
      onlineQuickFactsEnabled = prefs[Keys.ONLINE_QUICK_FACTS] ?: true,
    )
  }

  suspend fun setThemeMode(mode: ThemeMode) {
    context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
  }

  suspend fun setLanguage(language: String) {
    context.settingsDataStore.edit { it[Keys.LANGUAGE] = language }
  }

  suspend fun setDefaultModelId(modelId: String) {
    context.settingsDataStore.edit { it[Keys.DEFAULT_MODEL_ID] = modelId }
  }

  suspend fun setPreferOfflineMode(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.PREFER_OFFLINE] = enabled }
  }

  suspend fun setAutoCacheAssets(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.AUTO_CACHE_ASSETS] = enabled }
  }

  suspend fun setSaveChatHistory(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.SAVE_CHAT_HISTORY] = enabled }
  }

  suspend fun setStripAttachmentMetadata(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.STRIP_METADATA] = enabled }
  }

  suspend fun setSendWithEnter(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.SEND_WITH_ENTER] = enabled }
  }

  suspend fun setShowTimestamps(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.SHOW_TIMESTAMPS] = enabled }
  }

  suspend fun setTemperature(value: Float) {
    context.settingsDataStore.edit { it[Keys.TEMPERATURE] = value.coerceIn(0.0f, 1.5f) }
  }

  suspend fun setMaxOutputTokens(tokens: Int) {
    context.settingsDataStore.edit { it[Keys.MAX_OUTPUT_TOKENS] = tokens.coerceIn(128, 4096) }
  }

  suspend fun setContextLength(tokens: Int) {
    context.settingsDataStore.edit { it[Keys.CONTEXT_LENGTH] = tokens.coerceIn(1024, 8192) }
  }

  suspend fun setPreferGpuBackend(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.PREFER_GPU] = enabled }
  }

  suspend fun setLongTermMemoryEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.LONG_TERM_MEMORY] = enabled }
  }

  private val installPrefs by lazy {
    context.getSharedPreferences(INSTALL_STATE_PREFS, Context.MODE_PRIVATE)
  }

  suspend fun isStarterModelSetupDone(): Boolean =
    context.settingsDataStore.data.first()[Keys.STARTER_MODEL_SETUP_DONE] ?: false

  suspend fun setStarterModelSetupDone(done: Boolean) {
    context.settingsDataStore.edit { it[Keys.STARTER_MODEL_SETUP_DONE] = done }
  }

  fun isStarterDownloadSuppressed(): Boolean =
    installPrefs.getBoolean(KEY_STARTER_DOWNLOAD_SUPPRESSED, false)

  fun setStarterDownloadSuppressed(suppressed: Boolean) {
    installPrefs.edit().putBoolean(KEY_STARTER_DOWNLOAD_SUPPRESSED, suppressed).apply()
  }

  suspend fun setAutoDeleteDays(days: Int) {
    context.settingsDataStore.edit { it[Keys.AUTO_DELETE_DAYS] = days.coerceIn(0, 365) }
  }

  suspend fun setOnlineQuickFactsEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.ONLINE_QUICK_FACTS] = enabled }
  }

  suspend fun getActiveConversationId(): String? =
    context.settingsDataStore.data.first()[Keys.ACTIVE_CONVERSATION_ID]?.takeIf { it.isNotBlank() }

  suspend fun setActiveConversationId(conversationId: String?) {
    context.settingsDataStore.edit { prefs ->
      if (conversationId.isNullOrBlank()) {
        prefs.remove(Keys.ACTIVE_CONVERSATION_ID)
      } else {
        prefs[Keys.ACTIVE_CONVERSATION_ID] = conversationId
      }
    }
  }

  suspend fun resetDefaults() {
    context.settingsDataStore.edit { it.clear() }
    installPrefs.edit().clear().apply()
  }

  companion object {
    const val INSTALL_STATE_PREFS = "personal_ai_install_state"
    private const val KEY_STARTER_DOWNLOAD_SUPPRESSED = "starter_download_suppressed"
  }
}
