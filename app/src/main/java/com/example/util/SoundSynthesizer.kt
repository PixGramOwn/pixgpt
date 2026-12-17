package com.example.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.SoundPool
import kotlin.math.sin

object SoundSynthesizer {

    // How much faster than normal speed the message chimes play. SoundPool's rate parameter
    // supports 0.5x-2.0x; 1.3x makes the ding feel snappier/more immediate without sounding like
    // a chipmunk.
    private const val PLAYBACK_RATE = 1.3f

    private const val SEND_FILE = "massage1.mp3"
    private const val RECEIVE_FILE = "Comp_1.mp3"

    @Volatile private var soundPool: SoundPool? = null
    @Volatile private var sendSoundId: Int? = null
    @Volatile private var receiveSoundId: Int? = null
    @Volatile private var loadAttempted = false

    // SoundPool decodes each clip into memory exactly once, up front, so actual playback later is
    // just handing already-decoded PCM to the audio driver - a few milliseconds instead of the
    // 50-200ms+ that MediaPlayer's per-call setDataSource()+prepare() (which re-decodes the MP3
    // from scratch every single time) was adding, which is why the chime used to feel "late".
    private fun ensureLoaded(context: Context) {
        if (loadAttempted) return
        loadAttempted = true
        try {
            val pool = SoundPool.Builder()
                .setMaxStreams(2)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .build()
            soundPool = pool

            val assetsList = context.assets.list("") ?: emptyArray()
            if (assetsList.contains(SEND_FILE)) {
                context.assets.openFd(SEND_FILE).use { afd ->
                    sendSoundId = pool.load(afd, 1)
                }
            }
            if (assetsList.contains(RECEIVE_FILE)) {
                context.assets.openFd(RECEIVE_FILE).use { afd ->
                    receiveSoundId = pool.load(afd, 1)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun preload(context: Context) {
        ensureLoaded(context)
    }

    fun playSound(context: Context, isSend: Boolean) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL) {
            return
        }

        ensureLoaded(context)
        val pool = soundPool
        val soundId = if (isSend) sendSoundId else receiveSoundId
        if (pool != null && soundId != null) {
            pool.play(soundId, 1f, 1f, 1, 0, PLAYBACK_RATE)
            return
        }

        // Fallback: SoundPool failed to load (asset missing, or load() hadn't finished decoding
        // yet on a very first cold call) - synthesize a simple tone instead of staying silent.
        synthesizeFallbackTone(isSend)
    }

    private fun synthesizeFallbackTone(isSend: Boolean) {
        Thread {
            try {
                val sampleRate = 44100
                val durationMs = if (isSend) 120 else 260
                val numSamples = (sampleRate * (durationMs / 1000.0)).toInt()
                val samples = FloatArray(numSamples)

                if (isSend) {
                    for (i in 0 until numSamples) {
                        val t = i.toDouble() / sampleRate
                        val freq = 950.0 + (400.0 * (i.toDouble() / numSamples))
                        val envelope = if (t < 0.02) {
                            t / 0.02
                        } else if (t > 0.08) {
                            (0.12 - t).coerceAtLeast(0.0) / 0.04
                        } else {
                            1.0
                        }
                        samples[i] = (sin(2 * Math.PI * freq * t) * 0.45 * envelope).toFloat()
                    }
                } else {
                    val firstChimeEnd = (numSamples * 0.38).toInt()
                    val pauseEnd = (numSamples * 0.52).toInt()

                    for (i in 0 until numSamples) {
                        val t = i.toDouble() / sampleRate
                        if (i < firstChimeEnd) {
                            val tChime = t
                            val durationChime = firstChimeEnd.toDouble() / sampleRate
                            val envelope = if (tChime < 0.02) tChime / 0.02 else (durationChime - tChime) / (durationChime - 0.02)
                            samples[i] = (sin(2 * Math.PI * 800.0 * tChime) * 0.4 * envelope).toFloat()
                        } else if (i < pauseEnd) {
                            samples[i] = 0f
                        } else {
                            val tChime = t - (pauseEnd.toDouble() / sampleRate)
                            val durationChime = (numSamples - pauseEnd).toDouble() / sampleRate
                            val envelope = if (tChime < 0.02) tChime / 0.02 else (durationChime - tChime) / (durationChime - 0.02)
                            samples[i] = (sin(2 * Math.PI * 1100.0 * tChime) * 0.4 * envelope).toFloat()
                        }
                    }
                }

                val buffer = ShortArray(numSamples)
                for (i in 0 until numSamples) {
                    buffer[i] = (samples[i] * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }

                val audioTrack = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(buffer.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                audioTrack.write(buffer, 0, buffer.size)
                audioTrack.play()

                Thread.sleep(durationMs.toLong() + 60)
                audioTrack.stop()
                audioTrack.release()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }.start()
    }
}
