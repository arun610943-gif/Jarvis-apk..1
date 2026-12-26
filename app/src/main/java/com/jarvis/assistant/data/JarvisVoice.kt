package com.jarvis.assistant.data

/** Supported Gemini Live prebuilt voices. */
enum class JarvisVoice(
    val voiceName: String,
    val isFemale: Boolean
) {
    AOEDE("Aoede", true),
    CHARON("Charon", false),
    KORE("Kore", true),
    FENRIR("Fenrir", false),
    PUCK("Puck", false),
    LEDA("Leda", true),
    ORUS("Orus", false),
    ZEPHYR("Zephyr", true);

    val displayName: String
        get() = voiceName.lowercase()

    companion object {
        val DEFAULT: JarvisVoice = KORE

        fun fromName(name: String?): JarvisVoice? {
            if (name.isNullOrBlank()) return null
            val target = name.trim().lowercase()
            return entries.firstOrNull { it.voiceName.lowercase() == target }
        }

        fun fromNameOrDefault(name: String?): JarvisVoice = fromName(name) ?: DEFAULT
    }
}
