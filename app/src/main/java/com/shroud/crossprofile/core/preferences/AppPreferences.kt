package com.shroud.crossprofile.core.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shroud.crossprofile.core.model.AIProviderType
import com.shroud.crossprofile.core.model.BubbleSettings
import com.shroud.crossprofile.core.model.SearchEngine
import com.shroud.crossprofile.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "crossprofile_settings")

/**
 * Snapshot of all non-secret user preferences.
 */
data class UserPreferences(
    val selectedProvider: AIProviderType = AIProviderType.GEMINI,
    val geminiModelId: String = AIProviderType.GEMINI.defaultModelId,
    val deepSeekModelId: String = AIProviderType.DEEPSEEK.defaultModelId,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val useDynamicColor: Boolean = true,
    /**
     * OFF by default: the entire identification pipeline runs silently in the background
     * with notifications. Turn ON in Settings to watch the live Processing screen and
     * embedded Brave Search browser in the foreground.
     */
    val showPipelineInForeground: Boolean = false,
    /**
     * OFF by default: extracts one profile name.
     * ON: Multi-Detection extracts all text names AND recognized famous celebrities in the
     * screenshot, searches each on Brave Search, and pops up a squircle results bubble if 2+ found.
     */
    val multiDetectionEnabled: Boolean = false,
    /**
     * On-device ONNX screenshot screening for apps other than Facebook / Instagram.
     * Saves AI tokens by checking for a face, person, or person name locally first.
     */
    val onDeviceScreeningEnabled: Boolean = false,
    val ocrLanguagePacks: Set<String> = setOf("english", "latin"),
    val nerModelId: String = "riidact_ner",
    /** Optional custom package names for redirecting Facebook / Instagram profile links. */
    val customFacebookPackage: String = "",
    val customInstagramPackage: String = "",
    /** Embedded web search engine (Brave Search default, switchable to Google Search). */
    val searchEngine: SearchEngine = SearchEngine.BRAVE,
    val bubbleSettings: BubbleSettings = BubbleSettings()
) {
    fun activeModelId(provider: AIProviderType = selectedProvider): String = when (provider) {
        AIProviderType.GEMINI -> geminiModelId
        AIProviderType.DEEPSEEK -> deepSeekModelId
    }

    fun customPackageFor(platform: com.shroud.crossprofile.core.model.SocialPlatform): String = when (platform) {
        com.shroud.crossprofile.core.model.SocialPlatform.FACEBOOK -> customFacebookPackage.trim()
        com.shroud.crossprofile.core.model.SocialPlatform.INSTAGRAM -> customInstagramPackage.trim()
        else -> ""
    }
}

class AppPreferences(private val context: Context) {

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        val provider = prefs[KEY_SELECTED_PROVIDER]
            ?.let { runCatching { AIProviderType.valueOf(it) }.getOrNull() }
            ?: AIProviderType.GEMINI

        val themeMode = prefs[KEY_THEME_MODE]
            ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.SYSTEM

        val searchEngine = prefs[KEY_SEARCH_ENGINE]
            ?.let { runCatching { SearchEngine.valueOf(it) }.getOrNull() }
            ?: SearchEngine.BRAVE

        UserPreferences(
            selectedProvider = provider,
            geminiModelId = prefs[KEY_GEMINI_MODEL]?.takeIf { it.isNotBlank() }
                ?: AIProviderType.GEMINI.defaultModelId,
            deepSeekModelId = prefs[KEY_DEEPSEEK_MODEL]?.takeIf { it.isNotBlank() }
                ?: AIProviderType.DEEPSEEK.defaultModelId,
            themeMode = themeMode,
            useDynamicColor = prefs[KEY_DYNAMIC_COLOR] ?: true,
            showPipelineInForeground = prefs[KEY_SHOW_PIPELINE_FOREGROUND] ?: false,
            multiDetectionEnabled = prefs[KEY_MULTI_DETECTION] ?: false,
            onDeviceScreeningEnabled = prefs[KEY_ON_DEVICE_SCREENING] ?: false,
            ocrLanguagePacks = prefs[KEY_OCR_LANGS]
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toSet()
                ?.takeIf { it.isNotEmpty() }
                ?: setOf("english", "latin"),
            nerModelId = prefs[KEY_NER_MODEL]?.takeIf { it.isNotBlank() } ?: "riidact_ner",
            customFacebookPackage = prefs[KEY_CUSTOM_FACEBOOK_PKG].orEmpty().trim(),
            customInstagramPackage = prefs[KEY_CUSTOM_INSTAGRAM_PKG].orEmpty().trim(),
            searchEngine = searchEngine,
            bubbleSettings = BubbleSettings(
                enabled = prefs[KEY_BUBBLE_ENABLED] ?: false,
                sizeDp = (prefs[KEY_BUBBLE_SIZE] ?: 58f).coerceIn(44f, 84f),
                opacity = (prefs[KEY_BUBBLE_OPACITY] ?: 0.90f).coerceIn(0.35f, 1.0f),
                posX = prefs[KEY_BUBBLE_X] ?: 24,
                posY = prefs[KEY_BUBBLE_Y] ?: 420
            )
        )
    }

    suspend fun current(): UserPreferences = preferencesFlow.first()

    suspend fun setSelectedProvider(provider: AIProviderType) {
        context.dataStore.edit { it[KEY_SELECTED_PROVIDER] = provider.name }
    }

    suspend fun setModelId(provider: AIProviderType, modelId: String) {
        val cleaned = modelId.trim()
        if (cleaned.isEmpty()) return
        context.dataStore.edit {
            when (provider) {
                AIProviderType.GEMINI -> it[KEY_GEMINI_MODEL] = cleaned
                AIProviderType.DEEPSEEK -> it[KEY_DEEPSEEK_MODEL] = cleaned
            }
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[KEY_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setShowPipelineInForeground(enabled: Boolean) {
        context.dataStore.edit { it[KEY_SHOW_PIPELINE_FOREGROUND] = enabled }
    }

    suspend fun setMultiDetectionEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_MULTI_DETECTION] = enabled }
    }

    suspend fun setOnDeviceScreeningEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_ON_DEVICE_SCREENING] = enabled }
    }

    suspend fun setOcrLanguagePacks(packs: Set<String>) {
        context.dataStore.edit { it[KEY_OCR_LANGS] = packs.joinToString(",") }
    }

    suspend fun setNerModelId(modelId: String) {
        context.dataStore.edit { it[KEY_NER_MODEL] = modelId }
    }

    suspend fun setCustomPackageName(
        platform: com.shroud.crossprofile.core.model.SocialPlatform,
        packageName: String
    ) {
        val cleaned = packageName.trim()
        context.dataStore.edit {
            when (platform) {
                com.shroud.crossprofile.core.model.SocialPlatform.FACEBOOK -> it[KEY_CUSTOM_FACEBOOK_PKG] = cleaned
                com.shroud.crossprofile.core.model.SocialPlatform.INSTAGRAM -> it[KEY_CUSTOM_INSTAGRAM_PKG] = cleaned
                else -> Unit
            }
        }
    }

    suspend fun setSearchEngine(engine: SearchEngine) {
        context.dataStore.edit { it[KEY_SEARCH_ENGINE] = engine.name }
    }

    suspend fun setBubbleEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_BUBBLE_ENABLED] = enabled }
    }

    suspend fun setBubbleSize(sizeDp: Float) {
        context.dataStore.edit { it[KEY_BUBBLE_SIZE] = sizeDp.coerceIn(44f, 84f) }
    }

    suspend fun setBubbleOpacity(opacity: Float) {
        context.dataStore.edit { it[KEY_BUBBLE_OPACITY] = opacity.coerceIn(0.35f, 1.0f) }
    }

    suspend fun setBubblePosition(x: Int, y: Int) {
        context.dataStore.edit {
            it[KEY_BUBBLE_X] = x
            it[KEY_BUBBLE_Y] = y
        }
    }

    companion object {
        private val KEY_SELECTED_PROVIDER = stringPreferencesKey("selected_provider")
        private val KEY_GEMINI_MODEL = stringPreferencesKey("gemini_model_id")
        private val KEY_DEEPSEEK_MODEL = stringPreferencesKey("deepseek_model_id")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        private val KEY_SHOW_PIPELINE_FOREGROUND = booleanPreferencesKey("show_pipeline_in_foreground")
        private val KEY_MULTI_DETECTION = booleanPreferencesKey("multi_detection_enabled")
        private val KEY_ON_DEVICE_SCREENING = booleanPreferencesKey("on_device_screening_enabled")
        private val KEY_OCR_LANGS = stringPreferencesKey("ocr_language_packs")
        private val KEY_NER_MODEL = stringPreferencesKey("ner_model_id")
        private val KEY_CUSTOM_FACEBOOK_PKG = stringPreferencesKey("custom_facebook_package")
        private val KEY_CUSTOM_INSTAGRAM_PKG = stringPreferencesKey("custom_instagram_package")
        private val KEY_SEARCH_ENGINE = stringPreferencesKey("search_engine")
        private val KEY_BUBBLE_ENABLED = booleanPreferencesKey("bubble_enabled")
        private val KEY_BUBBLE_SIZE = floatPreferencesKey("bubble_size_dp")
        private val KEY_BUBBLE_OPACITY = floatPreferencesKey("bubble_opacity")
        private val KEY_BUBBLE_X = intPreferencesKey("bubble_pos_x")
        private val KEY_BUBBLE_Y = intPreferencesKey("bubble_pos_y")
    }
}
