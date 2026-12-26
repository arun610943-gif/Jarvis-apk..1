package com.jarvis.assistant.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Stores the Gemini API key in EncryptedSharedPreferences (AES256-GCM) and
 * non-secret user preferences in private SharedPreferences.
 */
class JarvisPreferences(context: Context) {

    private val appContext = context.applicationContext

    private val securePrefs: SharedPreferences by lazy {
        createEncryptedPrefs(appContext)
    }

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            SECURE_PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun getApiKey(): String = securePrefs.getString(KEY_API_KEY, "")?.trim().orEmpty()

    fun setApiKey(key: String) {
        val cleaned = key.trim()
        securePrefs.edit().putString(KEY_API_KEY, cleaned).apply()
    }

    fun clearApiKey() {
        securePrefs.edit().remove(KEY_API_KEY).apply()
    }

    fun hasApiKey(): Boolean = getApiKey().isNotEmpty()

    fun getMaskedApiKey(): String {
        val key = getApiKey()
        if (key.isEmpty()) return ""
        val tail = if (key.length > 4) key.takeLast(4) else key
        return "........$tail"
    }

    fun getVoice(): JarvisVoice =
        JarvisVoice.fromNameOrDefault(prefs.getString(KEY_VOICE, JarvisVoice.DEFAULT.voiceName))

    fun setVoice(voice: JarvisVoice) {
        prefs.edit().putString(KEY_VOICE, voice.voiceName).apply()
    }

    fun isWakeWordEnabled(): Boolean = prefs.getBoolean(KEY_WAKE_WORD, true)

    fun setWakeWordEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WAKE_WORD, enabled).apply()
    }

    fun isDarkTheme(): Boolean = prefs.getBoolean(KEY_DARK_THEME, true)

    fun setDarkTheme(dark: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_THEME, dark).apply()
    }

    fun getUserName(): String = prefs.getString(KEY_USER_NAME, "")?.trim().orEmpty()

    fun isBatteryPromptShown(): Boolean = prefs.getBoolean(KEY_BATTERY_PROMPT_SHOWN, false)

    fun setBatteryPromptShown() {
        prefs.edit().putBoolean(KEY_BATTERY_PROMPT_SHOWN, true).apply()
    }

    fun hasCalledNumber(normalizedNumber: String): Boolean {
        val saved = prefs.getStringSet(KEY_CALLED_NUMBERS, emptySet()).orEmpty()
        return saved.contains(normalizedNumber)
    }

    fun recordCalledNumber(normalizedNumber: String) {
        val existing = prefs.getStringSet(KEY_CALLED_NUMBERS, emptySet()).orEmpty().toMutableSet()
        existing.add(normalizedNumber)
        prefs.edit().putStringSet(KEY_CALLED_NUMBERS, existing).apply()
    }

    companion object {
        private const val SECURE_PREFS_NAME = "jarvis_secure_prefs"
        private const val PREFS_NAME = "jarvis_prefs"
        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_VOICE = "selected_voice"
        private const val KEY_WAKE_WORD = "wake_word_enabled"
        private const val KEY_DARK_THEME = "dark_theme"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_BATTERY_PROMPT_SHOWN = "battery_prompt_shown"
        private const val KEY_CALLED_NUMBERS = "called_numbers"
    }
}
