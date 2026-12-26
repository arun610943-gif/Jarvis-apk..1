package com.jarvis.assistant.live

import com.google.gson.JsonObject
import com.jarvis.assistant.data.JarvisVoice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Opens a real Gemini Live WebSocket, waits for setupComplete (9s timeout), and closes. */
object ApiKeyTester {

    private const val TIMEOUT_MS = 9_000L

    suspend fun test(apiKey: String, voice: JarvisVoice): Boolean = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext false
        val result = CompletableDeferred<Boolean>()
        val client = GeminiLiveClient(object : GeminiLiveClient.Listener {
            override fun onSetupComplete() {
                result.complete(true)
            }

            override fun onAudioChunk(base64Pcm24k: String) {}
            override fun onInterrupted() {}
            override fun onTurnComplete() {}
            override fun onToolCall(callId: String, name: String, args: JsonObject) {}
            override fun onGoAway() {
                result.complete(false)
            }

            override fun onFailure(message: String, isTransient: Boolean) {
                result.complete(false)
            }

            override fun onClosed() {
                result.complete(false)
            }
        })

        try {
            client.connect(
                apiKey = apiKey.trim(),
                voice = voice,
                systemInstruction = "Connection test.",
                includeTools = false
            )
            withTimeoutOrNull(TIMEOUT_MS) { result.await() } ?: false
        } catch (_: Exception) {
            false
        } finally {
            client.close()
        }
    }
}
