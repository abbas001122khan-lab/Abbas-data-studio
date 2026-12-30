package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AiProviderMode
import com.example.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(name = "studio_settings")

class SettingsStore(private val context: Context) {

    private object Keys {
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val LANGUAGE = stringPreferencesKey("language_code")
        val AI_MODE = stringPreferencesKey("ai_provider_mode")
        val AUTO_FALLBACK = booleanPreferencesKey("auto_fallback")
        val GEMINI_KEY = stringPreferencesKey("gemini_key")
        val OPENAI_KEY = stringPreferencesKey("openai_key")
        val DEEPSEEK_KEY = stringPreferencesKey("deepseek_key")
        val CLAUDE_KEY = stringPreferencesKey("claude_key")
        val GEMINI_CONNECTED = booleanPreferencesKey("gemini_connected")
        val OPENAI_CONNECTED = booleanPreferencesKey("openai_connected")
        val DEEPSEEK_CONNECTED = booleanPreferencesKey("deepseek_connected")
        val CLAUDE_CONNECTED = booleanPreferencesKey("claude_connected")
        val MY_NAME = stringPreferencesKey("my_name")
        val MY_LOGO_URI = stringPreferencesKey("my_logo_uri")
        val MY_PICTURE_URI = stringPreferencesKey("my_picture_uri")
        val FONT_SCALE = floatPreferencesKey("font_scale")
    }

    val settingsFlow: Flow<AppSettings> = context.studioDataStore.data.map { prefs ->
        AppSettings(
            darkMode = prefs[Keys.DARK_MODE] ?: false,
            languageCode = prefs[Keys.LANGUAGE] ?: "en",
            aiProviderMode = runCatching {
                AiProviderMode.valueOf(prefs[Keys.AI_MODE] ?: AiProviderMode.AUTO.name)
            }.getOrDefault(AiProviderMode.AUTO),
            autoFallback = prefs[Keys.AUTO_FALLBACK] ?: true,
            geminiKey = prefs[Keys.GEMINI_KEY] ?: "",
            openaiKey = prefs[Keys.OPENAI_KEY] ?: "",
            deepseekKey = prefs[Keys.DEEPSEEK_KEY] ?: "",
            claudeKey = prefs[Keys.CLAUDE_KEY] ?: "",
            geminiConnected = prefs[Keys.GEMINI_CONNECTED] ?: false,
            openaiConnected = prefs[Keys.OPENAI_CONNECTED] ?: false,
            deepseekConnected = prefs[Keys.DEEPSEEK_CONNECTED] ?: false,
            claudeConnected = prefs[Keys.CLAUDE_CONNECTED] ?: false,
            myName = prefs[Keys.MY_NAME] ?: "Qari Muhammad Abbas",
            myLogoUri = prefs[Keys.MY_LOGO_URI] ?: "",
            myPictureUri = prefs[Keys.MY_PICTURE_URI] ?: "",
            fontScale = (prefs[Keys.FONT_SCALE] ?: 1.0f).coerceIn(0.85f, 1.35f)
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.studioDataStore.edit { prefs ->
            val current = AppSettings(
                darkMode = prefs[Keys.DARK_MODE] ?: false,
                languageCode = prefs[Keys.LANGUAGE] ?: "en",
                aiProviderMode = runCatching {
                    AiProviderMode.valueOf(prefs[Keys.AI_MODE] ?: AiProviderMode.AUTO.name)
                }.getOrDefault(AiProviderMode.AUTO),
                autoFallback = prefs[Keys.AUTO_FALLBACK] ?: true,
                geminiKey = prefs[Keys.GEMINI_KEY] ?: "",
                openaiKey = prefs[Keys.OPENAI_KEY] ?: "",
                deepseekKey = prefs[Keys.DEEPSEEK_KEY] ?: "",
                claudeKey = prefs[Keys.CLAUDE_KEY] ?: "",
                geminiConnected = prefs[Keys.GEMINI_CONNECTED] ?: false,
                openaiConnected = prefs[Keys.OPENAI_CONNECTED] ?: false,
                deepseekConnected = prefs[Keys.DEEPSEEK_CONNECTED] ?: false,
                claudeConnected = prefs[Keys.CLAUDE_CONNECTED] ?: false,
                myName = prefs[Keys.MY_NAME] ?: "Qari Muhammad Abbas",
                myLogoUri = prefs[Keys.MY_LOGO_URI] ?: "",
                myPictureUri = prefs[Keys.MY_PICTURE_URI] ?: "",
                fontScale = (prefs[Keys.FONT_SCALE] ?: 1.0f).coerceIn(0.85f, 1.35f)
            )
            val next = transform(current)
            prefs[Keys.DARK_MODE] = next.darkMode
            prefs[Keys.LANGUAGE] = next.languageCode
            prefs[Keys.AI_MODE] = next.aiProviderMode.name
            prefs[Keys.AUTO_FALLBACK] = next.autoFallback
            prefs[Keys.GEMINI_KEY] = next.geminiKey
            prefs[Keys.OPENAI_KEY] = next.openaiKey
            prefs[Keys.DEEPSEEK_KEY] = next.deepseekKey
            prefs[Keys.CLAUDE_KEY] = next.claudeKey
            prefs[Keys.GEMINI_CONNECTED] = next.geminiConnected
            prefs[Keys.OPENAI_CONNECTED] = next.openaiConnected
            prefs[Keys.DEEPSEEK_CONNECTED] = next.deepseekConnected
            prefs[Keys.CLAUDE_CONNECTED] = next.claudeConnected
            prefs[Keys.MY_NAME] = next.myName
            prefs[Keys.MY_LOGO_URI] = next.myLogoUri
            prefs[Keys.MY_PICTURE_URI] = next.myPictureUri
            prefs[Keys.FONT_SCALE] = next.fontScale.coerceIn(0.85f, 1.35f)
        }
    }
}
