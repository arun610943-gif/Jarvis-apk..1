package com.jarvis.assistant.data

/** Single source of truth for offline wake phrases. */
object WakeConstants {
    val WAKE_PHRASES: List<String> = listOf("hey jarvis", "ok jarvis", "jarvis")
    val WAKE_GRAMMAR_JSON: String = """["hey jarvis","ok jarvis","jarvis","[unk]"]"""
}
