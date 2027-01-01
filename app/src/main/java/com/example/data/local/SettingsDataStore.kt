package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.EngineMode
import com.example.domain.model.EngineSettings
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "yggdrasil_settings"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val ENGINE_MODE = stringPreferencesKey("engine_mode")
        val SERVER_URL = stringPreferencesKey("server_url")
        val API_TOKEN = stringPreferencesKey("api_token")
        val MODEL_ID = stringPreferencesKey("model_id")
        val COOKBOOK_CATALOG_URL = stringPreferencesKey("cookbook_catalog_url")
        val ACTIVE_LOCAL_MODEL_NAME = stringPreferencesKey("active_local_model_name")
        val ACTIVE_LOCAL_MODEL_PATH = stringPreferencesKey("active_local_model_path")
        val HAS_SEEN_COOKBOOK_PROMPT = booleanPreferencesKey("has_seen_cookbook_prompt")
        val THEME = stringPreferencesKey("theme_preference")
        val LAST_HEALTH_STATUS = stringPreferencesKey("last_health_status")
        val LAST_HEALTH_LATENCY = longPreferencesKey("last_health_latency_ms")
    }

    val settings: Flow<EngineSettings> = context.settingsDataStore.data.map { prefs ->
        val mode = prefs[Keys.ENGINE_MODE]
            ?.let { raw -> EngineMode.entries.firstOrNull { it.name == raw } }
            ?: EngineMode.PREVIEW
        val theme = prefs[Keys.THEME]
            ?.let { raw -> ThemePreference.entries.firstOrNull { it.name == raw } }
            ?: ThemePreference.SYSTEM
        EngineSettings(
            engineMode = mode,
            serverBaseUrl = prefs[Keys.SERVER_URL].orEmpty(),
            apiToken = prefs[Keys.API_TOKEN].orEmpty(),
            selectedModelId = prefs[Keys.MODEL_ID].orEmpty(),
            cookbookCatalogUrl = prefs[Keys.COOKBOOK_CATALOG_URL].orEmpty(),
            activeLocalModelName = prefs[Keys.ACTIVE_LOCAL_MODEL_NAME].orEmpty(),
            activeLocalModelPath = prefs[Keys.ACTIVE_LOCAL_MODEL_PATH].orEmpty(),
            hasSeenCookbookPrompt = prefs[Keys.HAS_SEEN_COOKBOOK_PROMPT] ?: false,
            themePreference = theme,
            lastHealthStatus = prefs[Keys.LAST_HEALTH_STATUS],
            lastHealthLatencyMs = prefs[Keys.LAST_HEALTH_LATENCY]
        )
    }

    suspend fun updateEngineMode(mode: EngineMode) {
        context.settingsDataStore.edit { it[Keys.ENGINE_MODE] = mode.name }
    }

    suspend fun updateServerConfig(baseUrl: String, apiToken: String, modelId: String) {
        context.settingsDataStore.edit {
            it[Keys.SERVER_URL] = baseUrl.trim().trimEnd('/')
            it[Keys.API_TOKEN] = apiToken.trim()
            it[Keys.MODEL_ID] = modelId.trim()
        }
    }

    suspend fun updateCookbookCatalogUrl(url: String) {
        context.settingsDataStore.edit { it[Keys.COOKBOOK_CATALOG_URL] = url.trim() }
    }

    suspend fun setActiveLocalModel(modelId: String, modelName: String, localPath: String, autoSwitchEngine: Boolean = true) {
        context.settingsDataStore.edit {
            it[Keys.MODEL_ID] = modelId
            it[Keys.ACTIVE_LOCAL_MODEL_NAME] = modelName
            it[Keys.ACTIVE_LOCAL_MODEL_PATH] = localPath
            if (autoSwitchEngine) {
                it[Keys.ENGINE_MODE] = EngineMode.ON_DEVICE.name
            }
            it[Keys.HAS_SEEN_COOKBOOK_PROMPT] = true
        }
    }

    suspend fun clearActiveLocalModel() {
        context.settingsDataStore.edit {
            it.remove(Keys.ACTIVE_LOCAL_MODEL_NAME)
            it.remove(Keys.ACTIVE_LOCAL_MODEL_PATH)
        }
    }

    suspend fun markCookbookPromptSeen() {
        context.settingsDataStore.edit { it[Keys.HAS_SEEN_COOKBOOK_PROMPT] = true }
    }

    suspend fun updateHealth(status: String?, latencyMs: Long?) {
        context.settingsDataStore.edit {
            if (status != null) it[Keys.LAST_HEALTH_STATUS] = status else it.remove(Keys.LAST_HEALTH_STATUS)
            if (latencyMs != null) it[Keys.LAST_HEALTH_LATENCY] = latencyMs else it.remove(Keys.LAST_HEALTH_LATENCY)
        }
    }

    suspend fun updateTheme(preference: ThemePreference) {
        context.settingsDataStore.edit { it[Keys.THEME] = preference.name }
    }
}
