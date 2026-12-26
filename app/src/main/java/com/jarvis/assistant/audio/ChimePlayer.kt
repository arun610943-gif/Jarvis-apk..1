package com.jarvis.assistant.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

/** Plays a brief synthetic two-tone chime while opening a voice session. */
object ChimePlayer {

    private const val SAMPLE_RATE = 24_000

    fun playConnectChimeAsync() {
        Thread({
            var track: AudioTrack? = null
            try {
                val tone1 = synthTone(523.25, 0.065, 0.16)
                val gap = ShortArray((SAMPLE_RATE * 0.025).toInt())
                val tone2 = synthTone(659.25, 0.085, 0.16)
                val total = ShortArray(tone1.size + gap.size + tone2.size)
                System.arraycopy(tone1, 0, total, 0, tone1.size)
                System.arraycopy(tone2, 0, total, tone1.size + gap.size, tone2.size)

                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()

                val format = AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()

                track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(total.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(total, 0, total.size)
                track.play()
                Thread.sleep(220L)
            } catch (_: Exception) {
            } finally {
                try {
                    track?.stop()
                    track?.release()
                } catch (_: Exception) {
                }
            }
        }, "jarvis-chime").start()
    }

    private fun synthTone(freqHz: Double, durationSec: Double, volume: Double): ShortArray {
        val count = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(count)
        val fade = (count * 0.18).toInt().coerceAtLeast(1)
        for (i in 0 until count) {
            val env = when {
                i < fade -> i.toDouble() / fade
                i > count - fade -> (count - i).toDouble() / fade
                else -> 1.0
            }
            val sample = sin(2.0 * PI * freqHz * i / SAMPLE_RATE) * env * volume
            out[i] = (sample * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }
}
