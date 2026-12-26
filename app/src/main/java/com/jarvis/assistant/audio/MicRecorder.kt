package com.jarvis.assistant.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import android.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Captures 16 kHz mono 16-bit PCM in 20 ms chunks (640 bytes) on an urgent-audio thread.
 * Uses VOICE_COMMUNICATION with automatic fallback to MIC, enables AEC/NS when available,
 * and mutes outbound sending for the first 180 ms so the connecting chime does not echo.
 */
class MicRecorder(
    private val onPcmChunk: (base64: String) -> Unit,
    private val onAudioLevel: (Float) -> Unit,
    private val onError: (String) -> Unit
) {
    private val running = AtomicBoolean(false)
    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var aec: AcousticEchoCanceler? = null
    @Volatile private var ns: NoiseSuppressor? = null
    @Volatile private var worker: Thread? = null

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (!running.compareAndSet(false, true)) return true

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            running.set(false)
            onError("mic unavailable")
            return false
        }
        val bufSize = maxOf(minBuf * 2, CHUNK_BYTES * 8)

        val record = openWithFallback(bufSize)
        if (record == null) {
            running.set(false)
            onError("mic unavailable")
            return false
        }

        audioRecord = record
        attachEffects(record.audioSessionId)

        val startTimeMs = System.currentTimeMillis()
        val thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val buffer = ByteArray(CHUNK_BYTES)
            while (running.get()) {
                val read = try {
                    record.read(buffer, 0, CHUNK_BYTES)
                } catch (_: Exception) {
                    break
                }
                if (read <= 0) continue

                val elapsed = System.currentTimeMillis() - startTimeMs
                if (elapsed < MUTE_INITIAL_MS) {
                    onAudioLevel(0f)
                    continue
                }

                val level = computeRmsLevel(buffer, read)
                onAudioLevel(level)

                val encoded = Base64.encodeToString(buffer, 0, read, Base64.NO_WRAP)
                onPcmChunk(encoded)
            }
        }, "jarvis-mic")
        worker = thread
        thread.start()
        return true
    }

    @SuppressLint("MissingPermission")
    private fun openWithFallback(bufSize: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC
        )
        for (source in sources) {
            var candidate: AudioRecord? = null
            try {
                candidate = AudioRecord(
                    source,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                )
                if (candidate.state != AudioRecord.STATE_INITIALIZED) {
                    candidate.release()
                    continue
                }
                candidate.startRecording()
                if (candidate.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    return candidate
                }
                candidate.release()
            } catch (_: Exception) {
                try {
                    candidate?.release()
                } catch (_: Exception) {
                }
            }
        }
        return null
    }

    private fun attachEffects(sessionId: Int) {
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                aec = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }
        } catch (_: Exception) {
        }
        try {
            if (NoiseSuppressor.isAvailable()) {
                ns = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }
        } catch (_: Exception) {
        }
    }

    fun stopAndRelease() {
        running.set(false)
        val record = audioRecord
        audioRecord = null
        try {
            record?.stop()
        } catch (_: Exception) {
        }
        worker?.let { t ->
            if (t !== Thread.currentThread()) {
                try {
                    t.join(400L)
                } catch (_: InterruptedException) {
                }
            }
        }
        worker = null
        try {
            aec?.release()
        } catch (_: Exception) {
        }
        aec = null
        try {
            ns?.release()
        } catch (_: Exception) {
        }
        ns = null
        try {
            record?.release()
        } catch (_: Exception) {
        }
        onAudioLevel(0f)
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val CHUNK_BYTES = 640 // 20 ms at 16 kHz mono 16-bit PCM
        const val MUTE_INITIAL_MS = 180L

        internal fun computeRmsLevel(bytes: ByteArray, length: Int): Float {
            val samples = length / 2
            if (samples <= 0) return 0f
            var sumSq = 0.0
            var i = 0
            while (i + 1 < length) {
                val lo = bytes[i].toInt() and 0xFF
                val hi = bytes[i + 1].toInt()
                val s = ((hi shl 8) or lo).toShort().toDouble() / 32768.0
                sumSq += s * s
                i += 2
            }
            val rms = sqrt(sumSq / samples).toFloat()
            return (rms * 4.5f).coerceIn(0f, 1f)
        }
    }
}
