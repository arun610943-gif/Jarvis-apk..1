package com.jarvis.assistant.data

/** Visual and conversational state of the Jarvis orb. */
enum class OrbState {
    STANDBY,
    LISTENING,
    THINKING,
    SPEAKING;

    val statusLabel: String
        get() = name.lowercase()
}

/** Optional debug override toggled by long-pressing the home status line. */
data class OrbDebugOverride(
    val enabled: Boolean = false,
    val forcedState: OrbState = OrbState.STANDBY,
    val manualAudioLevel: Float = 0.4f,
    val pulseEnabled: Boolean = false
)

/** Immutable UI snapshot exposed by JarvisController. */
data class JarvisUiState(
    val orbState: OrbState = OrbState.STANDBY,
    val audioLevel: Float = 0f,
    val hasApiKey: Boolean = false,
    val maskedApiKey: String = "",
    val selectedVoice: JarvisVoice = JarvisVoice.DEFAULT,
    val wakeWordEnabled: Boolean = true,
    val darkTheme: Boolean = true,
    val phoneControlEnabled: Boolean = false,
    val transientError: String? = null,
    val isTaskRunning: Boolean = false,
    val previewingVoice: JarvisVoice? = null,
    val batteryPromptPending: Boolean = false
)
