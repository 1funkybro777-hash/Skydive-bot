package dev.skydive.agent.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import dev.skydive.agent.model.AiProviderId
import dev.skydive.agent.model.AppSettings
import dev.skydive.agent.model.Defaults
import dev.skydive.agent.model.ProviderSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SecureSettingsStore(context: Context) {
    private val prefs: SharedPreferences
    private val _settings: MutableStateFlow<AppSettings>

    val settings: StateFlow<AppSettings>

    init {
        val appContext = context.applicationContext
        val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
        prefs = EncryptedSharedPreferences.create(
            PREFS_NAME,
            masterKeyAlias,
            appContext,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
        _settings = MutableStateFlow(read())
        settings = _settings.asStateFlow()
    }

    fun current(): AppSettings = _settings.value

    @Synchronized
    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        write(next)
        _settings.value = next
    }

    private fun read(): AppSettings {
        val providerName = prefs.getString(KEY_PROVIDER, AiProviderId.GROK.name) ?: AiProviderId.GROK.name
        val provider = runCatching { AiProviderId.valueOf(providerName) }.getOrDefault(AiProviderId.GROK)
        return AppSettings(
            provider = provider,
            grok = ProviderSettings(
                apiKey = prefs.getString(KEY_GROK_KEY, "").orEmpty(),
                model = prefs.getString(KEY_GROK_MODEL, Defaults.GROK_MODEL) ?: Defaults.GROK_MODEL,
                baseUrl = prefs.getString(KEY_GROK_BASE, Defaults.GROK_BASE_URL) ?: Defaults.GROK_BASE_URL,
            ),
            gemini = ProviderSettings(
                apiKey = prefs.getString(KEY_GEMINI_KEY, "").orEmpty(),
                model = prefs.getString(KEY_GEMINI_MODEL, Defaults.GEMINI_MODEL) ?: Defaults.GEMINI_MODEL,
                baseUrl = prefs.getString(KEY_GEMINI_BASE, Defaults.GEMINI_BASE_URL) ?: Defaults.GEMINI_BASE_URL,
            ),
            grokVoiceModel = prefs.getString(KEY_GROK_VOICE, Defaults.GROK_VOICE_MODEL) ?: Defaults.GROK_VOICE_MODEL,
            captureFps = prefs.getFloat(KEY_FPS, Defaults.CAPTURE_FPS),
            jpegQuality = prefs.getInt(KEY_JPEG, Defaults.JPEG_QUALITY),
            maxFrameEdge = prefs.getInt(KEY_EDGE, Defaults.MAX_FRAME_EDGE),
            reviewAgentEnabled = prefs.getBoolean(KEY_REVIEW, true),
            voiceEnabled = prefs.getBoolean(KEY_VOICE, true),
            preferRealtimeVoice = prefs.getBoolean(KEY_REALTIME, true),
            maxSteps = prefs.getInt(KEY_MAX_STEPS, Defaults.MAX_STEPS),
        )
    }

    private fun write(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_PROVIDER, settings.provider.name)
            .putString(KEY_GROK_KEY, settings.grok.apiKey)
            .putString(KEY_GROK_MODEL, settings.grok.model)
            .putString(KEY_GROK_BASE, settings.grok.baseUrl)
            .putString(KEY_GEMINI_KEY, settings.gemini.apiKey)
            .putString(KEY_GEMINI_MODEL, settings.gemini.model)
            .putString(KEY_GEMINI_BASE, settings.gemini.baseUrl)
            .putString(KEY_GROK_VOICE, settings.grokVoiceModel)
            .putFloat(KEY_FPS, settings.captureFps)
            .putInt(KEY_JPEG, settings.jpegQuality)
            .putInt(KEY_EDGE, settings.maxFrameEdge)
            .putBoolean(KEY_REVIEW, settings.reviewAgentEnabled)
            .putBoolean(KEY_VOICE, settings.voiceEnabled)
            .putBoolean(KEY_REALTIME, settings.preferRealtimeVoice)
            .putInt(KEY_MAX_STEPS, settings.maxSteps)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "skydive_secure_settings"
        private const val KEY_PROVIDER = "provider"
        private const val KEY_GROK_KEY = "grok_api_key"
        private const val KEY_GROK_MODEL = "grok_model"
        private const val KEY_GROK_BASE = "grok_base_url"
        private const val KEY_GEMINI_KEY = "gemini_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_GEMINI_BASE = "gemini_base_url"
        private const val KEY_GROK_VOICE = "grok_voice_model"
        private const val KEY_FPS = "capture_fps"
        private const val KEY_JPEG = "jpeg_quality"
        private const val KEY_EDGE = "max_frame_edge"
        private const val KEY_REVIEW = "review_agent_enabled"
        private const val KEY_VOICE = "voice_enabled"
        private const val KEY_REALTIME = "prefer_realtime_voice"
        private const val KEY_MAX_STEPS = "max_steps"
    }
}
