package com.jarvis.assistant.live

import android.content.Context
import android.util.Base64
import com.google.gson.JsonObject
import com.jarvis.assistant.audio.AudioSessionRouter
import com.jarvis.assistant.audio.ChimePlayer
import com.jarvis.assistant.audio.MicRecorder
import com.jarvis.assistant.audio.PcmPlayer
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.data.JarvisVoice
import com.jarvis.assistant.data.OrbState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Full-duplex Gemini Live voice conversation session.
 * Handles mic capture, low-latency PCM output, barge-in interrupts, 10s silence timeout,
 * goAway/transient reconnects (up to 2 retries), and seamless set_voice switching.
 */
class LiveVoiceSession(
    context: Context,
    private val prefs: JarvisPreferences,
    private val executeTool: suspend (name: String, args: JsonObject) -> JsonObject,
    private val onStateChanged: (OrbState) -> Unit,
    private val onAudioLevel: (Float) -> Unit,
    private val onError: (String) -> Unit,
    private val onSessionEnded: () -> Unit
) {
    private val router = AudioSessionRouter(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val running = AtomicBoolean(false)
    private val setupReady = AtomicBoolean(false)
    private val retries = AtomicInteger(0)
    private val lastActivityMs = AtomicLong(0L)
    private val pendingVoiceSwitch = AtomicReference<JarvisVoice?>(null)
    private val switchingVoice = AtomicBoolean(false)

    @Volatile private var currentVoice: JarvisVoice = prefs.getVoice()
    @Volatile private var activeClient: GeminiLiveClient? = null
    @Volatile private var micRecorder: MicRecorder? = null
    @Volatile private var pcmPlayer: PcmPlayer? = null
    @Volatile private var watchdogJob: Job? = null

    fun isActive(): Boolean = running.get()

    fun start(apiKey: String): Boolean {
        if (!running.compareAndSet(false, true)) return true
        if (apiKey.isBlank()) {
            running.set(false)
            onError("add your api key in settings")
            return false
        }

        retries.set(0)
        pendingVoiceSwitch.set(null)
        switchingVoice.set(false)
        currentVoice = prefs.getVoice()
        touchActivity()

        router.acquire()
        ChimePlayer.playConnectChimeAsync()

        val player = PcmPlayer(
            onAudioLevel = { lvl ->
                if (running.get() && pcmPlayer?.isSpeaking() == true) {
                    onAudioLevel(lvl)
                }
            },
            onPlaybackStateChanged = { isSpeaking ->
                if (!running.get()) return@PcmPlayer
                touchActivity()
                onStateChanged(if (isSpeaking) OrbState.SPEAKING else OrbState.LISTENING)
            }
        )
        player.start()
        pcmPlayer = player

        val recorder = MicRecorder(
            onPcmChunk = { base64 ->
                if (running.get() && setupReady.get()) {
                    activeClient?.sendAudioChunk(base64)
                }
            },
            onAudioLevel = { lvl ->
                if (running.get()) {
                    if (lvl > SPEECH_ACTIVITY_THRESHOLD) {
                        touchActivity()
                    }
                    if (pcmPlayer?.isSpeaking() != true) {
                        onAudioLevel(lvl)
                    }
                }
            },
            onError = { err ->
                onError(err)
                stop()
            }
        )
        if (!recorder.start()) {
            player.stopAndRelease()
            pcmPlayer = null
            router.release()
            running.set(false)
            return false
        }
        micRecorder = recorder

        onStateChanged(OrbState.THINKING)
        openSocket(apiKey, currentVoice)
        startWatchdog(apiKey)
        return true
    }

    /** Called by JarvisController when set_voice succeeds. */
    fun scheduleVoiceSwitch(newVoice: JarvisVoice) {
        pendingVoiceSwitch.set(newVoice)
        touchActivity()
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        setupReady.set(false)
        watchdogJob?.cancel()
        watchdogJob = null

        val c = activeClient
        activeClient = null
        c?.close()

        val r = micRecorder
        micRecorder = null
        r?.stopAndRelease()

        val p = pcmPlayer
        pcmPlayer = null
        p?.stopAndRelease()

        router.release()
        onAudioLevel(0f)
        onStateChanged(OrbState.STANDBY)
        onSessionEnded()
    }

    private fun openSocket(apiKey: String, voice: JarvisVoice) {
        setupReady.set(false)
        val old = activeClient
        activeClient = null
        old?.close()

        val systemPrompt = PromptBuilder.build(
            userName = prefs.getUserName(),
            language = "auto"
        )

        val client = GeminiLiveClient(object : GeminiLiveClient.Listener {
            override fun onSetupComplete() {
                if (!running.get()) return
                setupReady.set(true)
                retries.set(0)
                switchingVoice.set(false)
                touchActivity()
                onStateChanged(OrbState.LISTENING)
            }

            override fun onAudioChunk(base64Pcm24k: String) {
                if (!running.get()) return
                touchActivity()
                val bytes = try {
                    Base64.decode(base64Pcm24k, Base64.DEFAULT)
                } catch (_: Exception) {
                    return
                }
                pcmPlayer?.enqueue(bytes)
            }

            override fun onInterrupted() {
                if (!running.get()) return
                touchActivity()
                pcmPlayer?.interrupt()
                onStateChanged(OrbState.LISTENING)

                val switchTarget = pendingVoiceSwitch.getAndSet(null)
                if (switchTarget != null) {
                    reconnectForVoice(switchTarget)
                }
            }

            override fun onTurnComplete() {
                if (!running.get()) return
                touchActivity()
                val switchTarget = pendingVoiceSwitch.getAndSet(null)
                if (switchTarget != null) {
                    scope.launch {
                        pcmPlayer?.awaitDrain(4_000L)
                        if (running.get()) {
                            reconnectForVoice(switchTarget)
                        }
                    }
                }
            }

            override fun onToolCall(callId: String, name: String, args: JsonObject) {
                if (!running.get()) return
                touchActivity()
                onStateChanged(OrbState.THINKING)
                scope.launch {
                    val response = try {
                        executeTool(name, args)
                    } catch (e: Exception) {
                        JsonObject().apply {
                            addProperty("ok", false)
                            addProperty("error", e.message?.take(60) ?: "tool_error")
                        }
                    }
                    touchActivity()
                    activeClient?.sendToolResponse(callId, name, response)
                }
            }

            override fun onGoAway() {
                if (!running.get()) return
                tryReconnect(apiKey, "session dropped")
            }

            override fun onFailure(message: String, isTransient: Boolean) {
                if (!running.get()) return
                if (isTransient && retries.get() < MAX_RETRIES) {
                    tryReconnect(apiKey, message)
                } else {
                    onError(message)
                    stop()
                }
            }

            override fun onClosed() {
                if (!running.get() || switchingVoice.get()) return
                if (retries.get() < MAX_RETRIES) {
                    tryReconnect(apiKey, "socket closed")
                } else {
                    stop()
                }
            }
        })

        activeClient = client
        client.connect(
            apiKey = apiKey.trim(),
            voice = voice,
            systemInstruction = systemPrompt,
            includeTools = true
        )
    }

    private fun reconnectForVoice(newVoice: JarvisVoice) {
        if (!running.get()) return
        if (!switchingVoice.compareAndSet(false, true)) return
        currentVoice = newVoice
        val key = prefs.getApiKey()
        if (key.isBlank()) {
            stop()
            return
        }
        onStateChanged(OrbState.THINKING)
        openSocket(key, newVoice)
    }

    private fun tryReconnect(apiKey: String, reason: String) {
        val attempt = retries.incrementAndGet()
        if (attempt > MAX_RETRIES) {
            onError(reason)
            stop()
            return
        }
        setupReady.set(false)
        scope.launch {
            delay(400L * attempt)
            if (running.get()) {
                onStateChanged(OrbState.THINKING)
                openSocket(apiKey, currentVoice)
            }
        }
    }

    private fun startWatchdog(apiKey: String) {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            while (isActive && running.get()) {
                delay(500L)
                if (pcmPlayer?.isSpeaking() == true) {
                    touchActivity()
                    continue
                }
                val idleMs = System.currentTimeMillis() - lastActivityMs.get()
                if (setupReady.get() && idleMs >= SILENCE_TIMEOUT_MS) {
                    stop()
                    break
                }
                if (apiKey.isBlank()) {
                    stop()
                    break
                }
            }
        }
    }

    private fun touchActivity() {
        lastActivityMs.set(System.currentTimeMillis())
    }

    companion object {
        private const val SILENCE_TIMEOUT_MS = 10_000L
        private const val MAX_RETRIES = 2
        private const val SPEECH_ACTIVITY_THRESHOLD = 0.09f
    }
}
