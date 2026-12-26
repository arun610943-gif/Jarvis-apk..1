package com.jarvis.assistant.wake

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.google.gson.JsonParser
import com.jarvis.assistant.data.WakeConstants
import org.vosk.Model
import org.vosk.Recognizer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Offline wake word detector powered by Vosk constrained to WAKE_PHRASES + [unk].
 * Ignores partial results completely; fires only on finalized exact matches.
 * Uses a custom AudioRecord (VOICE_RECOGNITION fallback MIC) so stopping releases
 * the mic synchronously before LiveVoiceSession opens it.
 */
class WakeWordEngine(
    context: Context,
    private val onWakeDetected: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val running = AtomicBoolean(false)

    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var recognizer: Recognizer? = null
    @Volatile private var worker: Thread? = null
    @Volatile private var model: Model? = null

    fun isRunning(): Boolean = running.get()

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (!running.compareAndSet(false, true)) return true

        val loadedModel = model ?: VoskModelLoader.load(appContext)?.also { model = it }
        if (loadedModel == null) {
            running.set(false)
            onError("wake model unavailable")
            return false
        }

        val rec = try {
            Recognizer(loadedModel, SAMPLE_RATE.toFloat(), WakeConstants.WAKE_GRAMMAR_JSON)
        } catch (_: Exception) {
            running.set(false)
            onError("wake recognizer error")
            return false
        }

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            closeRecognizer(rec)
            running.set(false)
            onError("mic unavailable")
            return false
        }
        val bufSize = maxOf(minBuf * 2, READ_BYTES * 4)
        val record = openWithFallback(bufSize)
        if (record == null) {
            closeRecognizer(rec)
            running.set(false)
            onError("mic unavailable")
            return false
        }

        recognizer = rec
        audioRecord = record

        val thread = Thread({
            val buffer = ByteArray(READ_BYTES)
            var wakeHit: String? = null
            while (running.get()) {
                val read = try {
                    record.read(buffer, 0, READ_BYTES)
                } catch (_: Exception) {
                    break
                }
                if (read <= 0) continue

                // Ignore partialResult completely; only inspect finalized acceptWaveForm results
                val isFinal = try {
                    rec.acceptWaveForm(buffer, read)
                } catch (_: Exception) {
                    break
                }
                if (!isFinal) continue

                val text = extractFinalText(rec.result)
                if (text in WakeConstants.WAKE_PHRASES) {
                    wakeHit = text
                    break
                }
            }

            if (wakeHit != null && running.get()) {
                // Stop & release AudioRecord and Recognizer synchronously before notifying caller
                releaseInternal()
                onWakeDetected(wakeHit)
            }
        }, "jarvis-wake")
        worker = thread
        thread.start()
        return true
    }

    /** Synchronously stops AudioRecord, joins worker thread, and closes Recognizer. */
    fun stopAndRelease() {
        running.set(false)
        releaseInternal()
    }

    private fun releaseInternal() {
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
                    t.join(500L)
                } catch (_: InterruptedException) {
                }
            }
        }
        worker = null
        try {
            record?.release()
        } catch (_: Exception) {
        }
        val rec = recognizer
        recognizer = null
        closeRecognizer(rec)
    }

    private fun closeRecognizer(rec: Recognizer?) {
        try {
            rec?.close()
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun openWithFallback(bufSize: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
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

    private fun extractFinalText(json: String?): String {
        if (json.isNullOrBlank()) return ""
        return try {
            JsonParser.parseString(json)
                .asJsonObject
                .get("text")
                ?.asString
                ?.trim()
                ?.lowercase()
                .orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    companion object {
        private const val SAMPLE_RATE = 16_000
        private const val READ_BYTES = 3200 // 100 ms chunks at 16 kHz mono 16-bit PCM
    }
}
