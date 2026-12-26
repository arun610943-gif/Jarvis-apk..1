package com.jarvis.assistant.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.data.JarvisUiState
import com.jarvis.assistant.data.JarvisVoice
import com.jarvis.assistant.data.OrbState
import com.jarvis.assistant.live.ApiKeyTester
import com.jarvis.assistant.live.LiveVoiceSession
import com.jarvis.assistant.live.VoicePreviewPlayer
import com.jarvis.assistant.tools.ToolDispatcher
import com.jarvis.assistant.wake.WakeWordEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Single owner of app state and microphone ownership transitions.
 * Strictly serializes WakeWordEngine and LiveVoiceSession so only one AudioRecord
 * is open at any moment.
 */
class JarvisController(context: Context) {

    private val appContext = context.applicationContext
    val prefs = JarvisPreferences(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val micLock = Any()

    private val _uiState = MutableStateFlow(
        JarvisUiState(
            hasApiKey = prefs.hasApiKey(),
            maskedApiKey = prefs.getMaskedApiKey(),
            selectedVoice = prefs.getVoice(),
            wakeWordEnabled = prefs.isWakeWordEnabled(),
            darkTheme = prefs.isDarkTheme(),
            phoneControlEnabled = JarvisAccessibilityService.isEnabled(appContext),
            batteryPromptPending = shouldShowBatteryPrompt()
        )
    )
    val uiState: StateFlow<JarvisUiState> = _uiState.asStateFlow()

    @Volatile private var errorJob: Job? = null

    private val toolDispatcher = ToolDispatcher(
        context = appContext,
        prefs = prefs,
        onVoiceChanged = { newVoice ->
            _uiState.update { it.copy(selectedVoice = newVoice) }
            liveSession.scheduleVoiceSwitch(newVoice)
        },
        onTaskStateChanged = { running ->
            _uiState.update { it.copy(isTaskRunning = running) }
            JarvisForegroundService.updateTaskState(appContext, running)
        }
    )

    private val liveSession: LiveVoiceSession = LiveVoiceSession(
        context = appContext,
        prefs = prefs,
        executeTool = { name, args -> toolDispatcher.dispatch(name, args) },
        onStateChanged = { state ->
            _uiState.update { it.copy(orbState = state) }
        },
        onAudioLevel = { level ->
            _uiState.update { it.copy(audioLevel = level) }
        },
        onError = { message -> showTransientError(message) },
        onSessionEnded = {
            toolDispatcher.resetTaskBudget()
            scope.launch {
                ensureWakeWordIfReady()
            }
        }
    )

    private val wakeEngine: WakeWordEngine = WakeWordEngine(
        context = appContext,
        onWakeDetected = {
            scope.launch {
                startLiveSession()
            }
        },
        onError = { message -> showTransientError(message) }
    )

    private val voicePreview = VoicePreviewPlayer(
        context = appContext,
        onPreviewFinished = {
            _uiState.update { it.copy(previewingVoice = null) }
            scope.launch { ensureWakeWordIfReady() }
        },
        onError = { message -> showTransientError(message) }
    )

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun refreshPhoneControl() {
        _uiState.update {
            it.copy(phoneControlEnabled = JarvisAccessibilityService.isEnabled(appContext))
        }
    }

    fun saveApiKey(key: String) {
        prefs.setApiKey(key)
        _uiState.update {
            it.copy(
                hasApiKey = prefs.hasApiKey(),
                maskedApiKey = prefs.getMaskedApiKey(),
                transientError = null
            )
        }
        scope.launch { ensureWakeWordIfReady() }
    }

    fun clearApiKey() {
        prefs.clearApiKey()
        _uiState.update {
            it.copy(
                hasApiKey = false,
                maskedApiKey = ""
            )
        }
        stopActiveTaskOrSession()
        stopWakeWord()
    }

    suspend fun testApiKey(candidate: String?): Boolean {
        val key = candidate?.trim().takeIf { !it.isNullOrEmpty() } ?: prefs.getApiKey()
        return ApiKeyTester.test(key, _uiState.value.selectedVoice)
    }

    fun selectVoice(voice: JarvisVoice) {
        prefs.setVoice(voice)
        _uiState.update { it.copy(selectedVoice = voice) }
    }

    fun previewVoice(voice: JarvisVoice) {
        val key = prefs.getApiKey()
        if (key.isBlank()) {
            showTransientError("add your api key in settings")
            return
        }
        synchronized(micLock) {
            if (liveSession.isActive()) liveSession.stop()
            wakeEngine.stopAndRelease()
        }
        _uiState.update { it.copy(previewingVoice = voice) }
        voicePreview.play(key, voice)
    }

    fun stopVoicePreview() {
        voicePreview.stop()
    }

    fun toggleWakeWord() {
        val next = !_uiState.value.wakeWordEnabled
        prefs.setWakeWordEnabled(next)
        _uiState.update { it.copy(wakeWordEnabled = next) }
        if (next && hasMicPermission()) {
            JarvisForegroundService.start(appContext)
            scope.launch { ensureWakeWordIfReady() }
        } else {
            stopWakeWord()
            JarvisForegroundService.stop(appContext)
        }
    }

    fun toggleTheme() {
        val next = !_uiState.value.darkTheme
        prefs.setDarkTheme(next)
        _uiState.update { it.copy(darkTheme = next) }
    }

    fun markBatteryPromptHandled() {
        prefs.setBatteryPromptShown()
        _uiState.update { it.copy(batteryPromptPending = false) }
    }

    fun onOrbTapped() {
        if (!hasMicPermission()) {
            showTransientError("microphone permission required")
            return
        }
        if (!prefs.hasApiKey()) {
            showTransientError("add your api key in settings")
            return
        }
        scope.launch {
            if (liveSession.isActive()) {
                stopActiveTaskOrSession()
            } else {
                startLiveSession()
            }
        }
    }

    fun startLiveSession() {
        synchronized(micLock) {
            if (liveSession.isActive()) return
            if (!hasMicPermission()) {
                showTransientError("microphone permission required")
                return
            }
            val key = prefs.getApiKey()
            if (key.isBlank()) {
                showTransientError("add your api key in settings")
                return
            }
            voicePreview.stop()
            // Always stop & release wake word mic BEFORE opening LiveVoiceSession mic
            wakeEngine.stopAndRelease()
            toolDispatcher.resetTaskBudget()
            liveSession.start(key)
        }
    }

    fun stopActiveTaskOrSession() {
        toolDispatcher.cancelActiveTask()
        synchronized(micLock) {
            liveSession.stop()
        }
    }

    fun ensureWakeWordIfReady() {
        synchronized(micLock) {
            if (!prefs.isWakeWordEnabled()) return
            if (!prefs.hasApiKey()) return
            if (!hasMicPermission()) return
            if (liveSession.isActive()) return
            if (_uiState.value.previewingVoice != null) return
            if (!wakeEngine.isRunning()) {
                wakeEngine.start()
            }
        }
    }

    fun stopWakeWord() {
        synchronized(micLock) {
            wakeEngine.stopAndRelease()
        }
    }

    fun showTransientError(message: String) {
        errorJob?.cancel()
        _uiState.update { it.copy(transientError = message.take(64)) }
        errorJob = scope.launch {
            delay(ERROR_DISPLAY_MS)
            _uiState.update { it.copy(transientError = null) }
        }
    }

    private fun shouldShowBatteryPrompt(): Boolean {
        if (prefs.isBatteryPromptShown()) return false
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        return !pm.isIgnoringBatteryOptimizations(appContext.packageName)
    }

    companion object {
        private const val ERROR_DISPLAY_MS = 4_500L
    }
}
