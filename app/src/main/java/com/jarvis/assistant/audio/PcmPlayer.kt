package com.jarvis.assistant.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Low-latency 24 kHz mono 16-bit PCM player on an urgent-audio thread.
 * Uses an atomic generation counter so barge-in interrupts flush queued audio immediately.
 */
class PcmPlayer(
    private val onAudioLevel: (Float) -> Unit,
    private val onPlaybackStateChanged: (Boolean) -> Unit = {}
) {
    private data class Chunk(val gen: Int, val bytes: ByteArray)

    private val queue = LinkedBlockingQueue<Chunk>()
    private val generation = AtomicInteger(0)
    private val running = AtomicBoolean(false)
    private val speaking = AtomicBoolean(false)

    @Volatile private var audioTrack: AudioTrack? = null
    @Volatile private var worker: Thread? = null
    @Volatile private var lastWriteTimeMs: Long = 0L

    fun start() {
        if (!running.compareAndSet(false, true)) return

        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(SAMPLE_RATE / 5)

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val format = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        val track = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()

        audioTrack = track
        track.play()

        val t = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            while (running.get()) {
                val item = try {
                    queue.poll(40L, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    break
                }
                if (item == null) {
                    if (speaking.get() && System.currentTimeMillis() - lastWriteTimeMs > 220L) {
                        speaking.set(false)
                        onAudioLevel(0f)
                        onPlaybackStateChanged(false)
                    }
                    continue
                }
                if (item.gen != generation.get()) continue

                if (speaking.compareAndSet(false, true)) {
                    onPlaybackStateChanged(true)
                }
                val level = MicRecorder.computeRmsLevel(item.bytes, item.bytes.size)
                onAudioLevel(level)

                var offset = 0
                while (offset < item.bytes.size && running.get() && item.gen == generation.get()) {
                    val written = try {
                        track.write(item.bytes, offset, item.bytes.size - offset)
                    } catch (_: Exception) {
                        break
                    }
                    if (written <= 0) break
                    offset += written
                    lastWriteTimeMs = System.currentTimeMillis()
                }
            }
        }, "jarvis-pcm-out")
        worker = t
        t.start()
    }

    fun enqueue(pcmBytes: ByteArray) {
        if (!running.get() || pcmBytes.isEmpty()) return
        queue.offer(Chunk(generation.get(), pcmBytes))
    }

    /** Immediate barge-in stop: bump generation, drain queue, pause + flush + play. */
    fun interrupt() {
        generation.incrementAndGet()
        queue.clear()
        val track = audioTrack
        if (track != null) {
            try {
                track.pause()
                track.flush()
                track.play()
            } catch (_: Exception) {
            }
        }
        if (speaking.compareAndSet(true, false)) {
            onPlaybackStateChanged(false)
        }
        onAudioLevel(0f)
    }

    /** Waits until queued audio finishes writing and trailing silence elapses. */
    fun awaitDrain(timeoutMs: Long) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (running.get() && System.currentTimeMillis() < deadline) {
            if (queue.isEmpty() && System.currentTimeMillis() - lastWriteTimeMs > 300L) {
                break
            }
            try {
                Thread.sleep(30L)
            } catch (_: InterruptedException) {
                break
            }
        }
    }

    fun isSpeaking(): Boolean = speaking.get() || queue.isNotEmpty()

    fun stopAndRelease() {
        running.set(false)
        generation.incrementAndGet()
        queue.clear()
        worker?.let { t ->
            t.interrupt()
            if (t !== Thread.currentThread()) {
                try {
                    t.join(350L)
                } catch (_: InterruptedException) {
                }
            }
        }
        worker = null
        val track = audioTrack
        audioTrack = null
        try {
            track?.pause()
            track?.flush()
            track?.stop()
            track?.release()
        } catch (_: Exception) {
        }
        if (speaking.compareAndSet(true, false)) {
            onPlaybackStateChanged(false)
        }
        onAudioLevel(0f)
    }

    companion object {
        const val SAMPLE_RATE = 24_000
    }
}
