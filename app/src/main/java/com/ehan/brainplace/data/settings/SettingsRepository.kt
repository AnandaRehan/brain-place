package com.ehan.brainplace.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class AppLanguage(val code: String?) {
    SYSTEM(null),
    INDONESIAN("id"),
    ENGLISH("en"),
}

data class AppSettings(
    /** Empty means the localized default prompt is used. */
    val systemPrompt: String = "",
    val temperature: Float = 0.7f,
    val topP: Float = 0.95f,
    val maxTokens: Int = 512,
    val contextSize: Int = 2048,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val activeModelId: String? = null,
)

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "brain_place_settings",
)

class SettingsRepository(context: Context) {
    private val dataStore = context.applicationContext.settingsDataStore

    private object Keys {
        val systemPrompt = stringPreferencesKey("system_prompt")
        val temperature = floatPreferencesKey("temperature")
        val topP = floatPreferencesKey("top_p")
        val maxTokens = intPreferencesKey("max_tokens")
        val contextSize = intPreferencesKey("context_size")
        val themeMode = stringPreferencesKey("theme_mode")
        val language = stringPreferencesKey("language")
        val activeModelId = stringPreferencesKey("active_model_id")
    }

    val settings: Flow<AppSettings> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw error
        }
        .map { prefs ->
            val contextSize = prefs[Keys.contextSize] ?: 2048
            AppSettings(
                systemPrompt = prefs[Keys.systemPrompt] ?: "",
                temperature = (prefs[Keys.temperature] ?: 0.7f).coerceIn(0f, 2f),
                topP = (prefs[Keys.topP] ?: 0.95f).coerceIn(0.05f, 1f),
                maxTokens = (prefs[Keys.maxTokens] ?: 512).coerceIn(64, 2048),
                contextSize = if (contextSize >= 4096) 4096 else 2048,
                themeMode = prefs[Keys.themeMode].toEnum(ThemeMode.SYSTEM),
                language = prefs[Keys.language].toEnum(AppLanguage.SYSTEM, AppLanguage.entries) {
                    it.name.lowercase()
                },
                activeModelId = prefs[Keys.activeModelId]?.takeIf { it.isNotBlank() },
            )
        }

    suspend fun setSystemPrompt(value: String) = edit { it[Keys.systemPrompt] = value }

    suspend fun setTemperature(value: Float) = edit { it[Keys.temperature] = value.coerceIn(0f, 2f) }

    suspend fun setTopP(value: Float) = edit { it[Keys.topP] = value.coerceIn(0.05f, 1f) }

    suspend fun setMaxTokens(value: Int) = edit { it[Keys.maxTokens] = value.coerceIn(64, 2048) }

    suspend fun setContextSize(value: Int) = edit { it[Keys.contextSize] = if (value >= 4096) 4096 else 2048 }

    suspend fun setThemeMode(value: ThemeMode) = edit { it[Keys.themeMode] = value.name }

    suspend fun setLanguage(value: AppLanguage) = edit { it[Keys.language] = value.name }

    suspend fun setActiveModel(modelId: String?) = edit {
        if (modelId == null) it.remove(Keys.activeModelId) else it[Keys.activeModelId] = modelId
    }

    /** Restores prompt, sampler, and appearance defaults but keeps the active model. */
    suspend fun resetDefaults() = edit { prefs ->
        prefs.remove(Keys.systemPrompt)
        prefs.remove(Keys.temperature)
        prefs.remove(Keys.topP)
        prefs.remove(Keys.maxTokens)
        prefs.remove(Keys.contextSize)
        prefs.remove(Keys.themeMode)
        prefs.remove(Keys.language)
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        dataStore.edit { block(it) }
    }

    private inline fun <reified T : Enum<T>> String?.toEnum(
        default: T,
        values: List<T> = enumValues<T>().toList(),
        key: (T) -> String = { it.name },
    ): T {
        if (this == null) return default
        return values.firstOrNull { key(it).equals(this, ignoreCase = true) } ?: default
    }
}
