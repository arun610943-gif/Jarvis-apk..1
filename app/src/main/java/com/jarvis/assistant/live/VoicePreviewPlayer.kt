package com.jarvis.assistant.live

import android.content.Context
import android.util.Base64
import com.google.gson.JsonObject
import com.jarvis.assistant.audio.AudioSessionRouter
import com.jarvis.assistant.audio.PcmPlayer
import com.jarvis.assistant.data.JarvisVoice
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Streams a short live preview for a chosen voice using Gemini Live and closes cleanly.
 */
class VoicePreviewPlayer(
    context: Context,
    private val onPreviewFinished: () -> Unit,
    private val onError: (String) -> Unit
) {
    private val router = AudioSessionRouter(context)
    private val active = AtomicBoolean(false)

    @Volatile private var client: GeminiLiveClient? = null
    @Volatile private var player: PcmPlayer? = null

    fun play(apiKey: String, voice: JarvisVoice) {
        stop()
        if (apiKey.isBlank()) {
            onError("add your api key in settings")
            onPreviewFinished()
            return
        }

        active.set(true)
        router.acquire()

        val pcmPlayer = PcmPlayer(
            onAudioLevel = {},
            onPlaybackStateChanged = {}
        )
        pcmPlayer.start()
        player = pcmPlayer

        val liveClient = GeminiLiveClient(object : GeminiLiveClient.Listener {
            override fun onSetupComplete() {
                if (!active.get()) return
                client?.sendUserTextTurn(PREVIEW_PROMPT)
            }

            override fun onAudioChunk(base64Pcm24k: String) {
                if (!active.get()) return
                val bytes = try {
                    Base64.decode(base64Pcm24k, Base64.DEFAULT)
                } catch (_: Exception) {
                    return
                }
                player?.enqueue(bytes)
            }

            override fun onInterrupted() {
                player?.interrupt()
            }

            override fun onTurnComplete() {
                Thread({
                    player?.awaitDrain(5_000L)
                    stop()
                }, "jarvis-preview-drain").start()
            }

            override fun onToolCall(callId: String, name: String, args: JsonObject) {}

            override fun onGoAway() {
                stop()
            }

            override fun onFailure(message: String, isTransient: Boolean) {
                onError(message)
                stop()
            }

            override fun onClosed() {
                stop()
            }
        })

        client = liveClient
        liveClient.connect(
            apiKey = apiKey.trim(),
            voice = voice,
            systemInstruction = "You are Jarvis. Speak clearly and warmly.",
            includeTools = false
        )
    }

    fun stop() {
        if (!active.compareAndSet(true, false)) return
        val c = client
        client = null
        c?.close()

        val p = player
        player = null
        p?.stopAndRelease()

        router.release()
        onPreviewFinished()
    }

    companion object {
        private const val PREVIEW_PROMPT = "Say only: Hi, this is my new voice."
    }
}
