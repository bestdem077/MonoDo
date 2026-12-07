package com.example.data.ai

import android.content.Context
import android.content.SharedPreferences

/**
 * Private on-device storage for user-entered LLM & Deepgram BYOK credentials.
 * Stored exclusively in Context.MODE_PRIVATE SharedPreferences and NEVER exported in JSON or Cloud backups.
 */
class AiConfigManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun loadSettings(): AiAssistantSettings {
        val activeName = prefs.getString(KEY_ACTIVE_PROVIDER, AiProviderType.GEMINI.name)
        val activeProvider = AiProviderType.entries.firstOrNull { it.name == activeName }
            ?: AiProviderType.GEMINI

        val storedDeepgramLang = prefs.getString(KEY_DEEPGRAM_LANGUAGE, AiCatalog.DEFAULT_DEEPGRAM_LANGUAGE)

        return AiAssistantSettings(
            activeProvider = activeProvider,
            gemini = ProviderCredentialConfig(
                apiKey = prefs.getString(KEY_GEMINI_API_KEY, "") ?: "",
                modelId = prefs.getString(KEY_GEMINI_MODEL, "") ?: ""
            ),
            openRouter = ProviderCredentialConfig(
                apiKey = prefs.getString(KEY_OPENROUTER_API_KEY, "") ?: "",
                modelId = prefs.getString(KEY_OPENROUTER_MODEL, "") ?: ""
            ),
            custom = ProviderCredentialConfig(
                apiKey = prefs.getString(KEY_CUSTOM_API_KEY, "") ?: "",
                modelId = prefs.getString(KEY_CUSTOM_MODEL, "") ?: "",
                baseUrl = prefs.getString(KEY_CUSTOM_BASE_URL, "") ?: ""
            ),
            deepgram = DeepgramConfig(
                apiKey = prefs.getString(KEY_DEEPGRAM_API_KEY, "") ?: "",
                model = AiCatalog.DEEPGRAM_MODEL,
                languageCode = AiCatalog.normalizeDeepgramLanguage(storedDeepgramLang)
            )
        )
    }

    fun saveProviderConfig(
        provider: AiProviderType,
        apiKey: String,
        modelId: String,
        baseUrl: String = "",
        activateIfFirstReady: Boolean = true
    ): AiAssistantSettings {
        val before = loadSettings()
        val wasAnyReady = before.isActiveProviderReady()
        val editor = prefs.edit()
        when (provider) {
            AiProviderType.GEMINI -> {
                editor.putString(KEY_GEMINI_API_KEY, apiKey.trim())
                editor.putString(KEY_GEMINI_MODEL, modelId.trim())
            }
            AiProviderType.OPENROUTER -> {
                editor.putString(KEY_OPENROUTER_API_KEY, apiKey.trim())
                editor.putString(KEY_OPENROUTER_MODEL, modelId.trim())
            }
            AiProviderType.CUSTOM -> {
                editor.putString(KEY_CUSTOM_API_KEY, apiKey.trim())
                editor.putString(KEY_CUSTOM_MODEL, modelId.trim())
                editor.putString(KEY_CUSTOM_BASE_URL, baseUrl.trim())
            }
        }
        editor.apply()

        val after = loadSettings()
        if (activateIfFirstReady && !wasAnyReady && after.isProviderConfigured(provider)) {
            return setActiveProvider(provider)
        }
        return after
    }

    fun setActiveProvider(provider: AiProviderType): AiAssistantSettings {
        prefs.edit().putString(KEY_ACTIVE_PROVIDER, provider.name).apply()
        return loadSettings()
    }

    fun saveDeepgramConfig(
        apiKey: String,
        languageCode: String
    ): AiAssistantSettings {
        prefs.edit()
            .putString(KEY_DEEPGRAM_API_KEY, apiKey.trim())
            .putString(KEY_DEEPGRAM_LANGUAGE, AiCatalog.normalizeDeepgramLanguage(languageCode))
            // Clean up any legacy keys from older builds
            .remove("assembly_api_key")
            .remove("assembly_speech_model")
            .remove("assembly_language_code")
            .remove("assembly_prompt")
            .apply()
        return loadSettings()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_NAME = "monodo_ai_config_prefs"
        private const val KEY_ACTIVE_PROVIDER = "active_provider"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_OPENROUTER_API_KEY = "openrouter_api_key"
        private const val KEY_OPENROUTER_MODEL = "openrouter_model"
        private const val KEY_CUSTOM_API_KEY = "custom_api_key"
        private const val KEY_CUSTOM_MODEL = "custom_model"
        private const val KEY_CUSTOM_BASE_URL = "custom_base_url"
        private const val KEY_DEEPGRAM_API_KEY = "deepgram_api_key"
        private const val KEY_DEEPGRAM_LANGUAGE = "deepgram_language_code"
    }
}
