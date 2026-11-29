package com.eth3rain.customtailoring.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.eth3rain.customtailoring.domain.InferenceMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

/** 全部用户设置。地址类字段为空表示尚未配置。 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val inferenceMode: InferenceMode = InferenceMode.LOCAL,
    /** 条件不满足时是否回落到演示引擎。 */
    val demoMode: Boolean = true,
    val cloudBaseUrl: String = "",
    /** 模型清单地址，为空时使用应用内置清单。 */
    val modelRegistryUrl: String = "",
    val agentBaseUrl: String = "",
    val agentApiKey: String = "",
    val agentModel: String = "",
) {
    val cloudConfigured: Boolean get() = cloudBaseUrl.isNotBlank()

    val agentConfigured: Boolean get() = agentBaseUrl.isNotBlank() && agentModel.isNotBlank()
}

class SettingsRepository(context: Context) {

    private val dataStore = context.applicationContext.settingsDataStore

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val INFERENCE_MODE = stringPreferencesKey("inference_mode")
        val DEMO_MODE = booleanPreferencesKey("demo_mode")
        val CLOUD_BASE_URL = stringPreferencesKey("cloud_base_url")
        val MODEL_REGISTRY_URL = stringPreferencesKey("model_registry_url")
        val AGENT_BASE_URL = stringPreferencesKey("agent_base_url")
        val AGENT_API_KEY = stringPreferencesKey("agent_api_key")
        val AGENT_MODEL = stringPreferencesKey("agent_model")
    }

    /** 读取出错时回落到默认值，避免界面卡死。 */
    val settings: Flow<AppSettings> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { it.toSettings() }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { prefs ->
            val next = transform(prefs.toSettings())
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.DYNAMIC_COLOR] = next.dynamicColor
            prefs[Keys.INFERENCE_MODE] = next.inferenceMode.name
            prefs[Keys.DEMO_MODE] = next.demoMode
            prefs[Keys.CLOUD_BASE_URL] = next.cloudBaseUrl.trim()
            prefs[Keys.MODEL_REGISTRY_URL] = next.modelRegistryUrl.trim()
            prefs[Keys.AGENT_BASE_URL] = next.agentBaseUrl.trim()
            prefs[Keys.AGENT_API_KEY] = next.agentApiKey.trim()
            prefs[Keys.AGENT_MODEL] = next.agentModel.trim()
        }
    }

    private fun Preferences.toSettings(): AppSettings = AppSettings(
        themeMode = this[Keys.THEME_MODE].toEnumOrDefault(ThemeMode.SYSTEM),
        dynamicColor = this[Keys.DYNAMIC_COLOR] ?: false,
        inferenceMode = this[Keys.INFERENCE_MODE].toEnumOrDefault(InferenceMode.LOCAL),
        demoMode = this[Keys.DEMO_MODE] ?: true,
        cloudBaseUrl = this[Keys.CLOUD_BASE_URL] ?: "",
        modelRegistryUrl = this[Keys.MODEL_REGISTRY_URL] ?: "",
        agentBaseUrl = this[Keys.AGENT_BASE_URL] ?: "",
        agentApiKey = this[Keys.AGENT_API_KEY] ?: "",
        agentModel = this[Keys.AGENT_MODEL] ?: "",
    )

    private inline fun <reified T : Enum<T>> String?.toEnumOrDefault(default: T): T =
        this?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default
}
