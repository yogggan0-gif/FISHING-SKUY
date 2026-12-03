package com.example.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.example.model.FishingLocation
import com.example.model.WeatherType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class SoundEffect {
    UI_CLICK,
    CAST_WHOOSH,
    WATER_SPLASH,
    BITE_ALERT,
    REEL_TICK,
    CATCH_FANFARE,
    COIN_CLINK,
    SPIN_TICK,
    GACHA_REVEAL,
    THUNDER
}

class AudioManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var bgmJob: Job? = null

    @Volatile
    var isMuted: Boolean = false
        private set

    @Volatile
    private var currentLocation: FishingLocation = FishingLocation.SUWUK

    @Volatile
    private var currentWeather: WeatherType = WeatherType.CERAH

    private val sampleRate = 22050

    fun startBgm() {
        if (bgmJob?.isActive == true) return
        bgmJob = scope.launch {
            var track: AudioTrack? = null
            try {
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)

                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                track.play()

                val chunkSamples = 2048
                val pcm = ShortArray(chunkSamples)
                var sampleIndex = 0L
                var noiseState = 0f

                // Location-specific relaxing pentatonic scales (Hz)
                val suwukScale = doubleArrayOf(261.63, 293.66, 329.63, 392.00, 440.00, 523.25)
                val semporScale = doubleArrayOf(220.00, 261.63, 293.66, 329.63, 392.00, 440.00)
                val wadasScale = doubleArrayOf(196.00, 220.00, 261.63, 311.13, 349.23, 392.00)
                val sungaiScale = doubleArrayOf(293.66, 329.63, 369.99, 440.00, 493.88, 587.33)

                while (isActive) {
                    if (isMuted) {
                        pcm.fill(0)
                    } else {
                        val loc = currentLocation
                        val weather = currentWeather
                        val scale = when (loc) {
                            FishingLocation.SUWUK -> suwukScale
                            FishingLocation.SEMPOR -> semporScale
                            FishingLocation.WADASLINTANG -> wadasScale
                            FishingLocation.SUNGAI -> sungaiScale
                        }
                        val notePeriodSamples = when (loc) {
                            FishingLocation.SUWUK -> sampleRate * 2
                            FishingLocation.SEMPOR -> (sampleRate * 2.4).toInt()
                            FishingLocation.WADASLINTANG -> (sampleRate * 2.8).toInt()
                            FishingLocation.SUNGAI -> (sampleRate * 1.6).toInt()
                        }
                        val rainGain = when (weather) {
                            WeatherType.HUJAN -> 0.045
                            WeatherType.BADAI -> 0.075
                            else -> if (loc == FishingLocation.SUWUK) 0.028 else 0.012
                        }

                        for (i in 0 until chunkSamples) {
                            val idx = sampleIndex + i
                            val t = idx.toDouble() / sampleRate
                            val noteIdx = ((idx / notePeriodSamples) % scale.size).toInt()
                            val notePhase = (idx % notePeriodSamples).toDouble() / sampleRate
                            val env = exp(-notePhase * 1.45) * (1.0 - exp(-notePhase * 28.0))
                            val freq = scale[(noteIdx * 7 + (idx / (notePeriodSamples * 3)).toInt()) % scale.size]

                            val pad = sin(2.0 * PI * (freq * 0.5) * t) * 0.055
                            val pluck = sin(2.0 * PI * freq * t) * 0.085 * env

                            // Filtered noise for surf / stream / rain
                            val white = (Random.nextFloat() * 2f - 1f)
                            noiseState = noiseState * 0.92f + white * 0.08f
                            val waveMod = 0.65 + 0.35 * sin(2.0 * PI * 0.18 * t)
                            val ambient = noiseState.toDouble() * rainGain * waveMod

                            val mixed = ((pad + pluck + ambient) * 24000.0).toInt().coerceIn(-32767, 32767)
                            pcm[i] = mixed.toShort()
                        }
                        sampleIndex += chunkSamples
                    }
                    track.write(pcm, 0, chunkSamples)
                }
            } catch (e: Exception) {
                Log.w("AudioManager", "BGM loop stopped: ${e.message}")
            } finally {
                try {
                    track?.stop()
                    track?.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun updateEnvironment(location: FishingLocation, weather: WeatherType) {
        val prevWeather = currentWeather
        currentLocation = location
        currentWeather = weather
        if (weather == WeatherType.BADAI && prevWeather != WeatherType.BADAI) {
            playSfx(SoundEffect.THUNDER)
        }
    }

    fun toggleMute(): Boolean {
        isMuted = !isMuted
        return isMuted
    }

    fun playSfx(effect: SoundEffect) {
        if (isMuted) return
        scope.launch {
            var track: AudioTrack? = null
            try {
                val samples = synthesizeSfx(effect)
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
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
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(samples, 0, samples.size)
                track.play()
                val durationMs = (samples.size * 1000L / sampleRate) + 40L
                kotlinx.coroutines.delay(durationMs)
            } catch (e: Exception) {
                Log.w("AudioManager", "SFX playback skipped: ${e.message}")
            } finally {
                try {
                    track?.stop()
                    track?.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun synthesizeSfx(effect: SoundEffect): ShortArray {
        val durSec = when (effect) {
            SoundEffect.UI_CLICK -> 0.06
            SoundEffect.REEL_TICK -> 0.05
            SoundEffect.SPIN_TICK -> 0.045
            SoundEffect.CAST_WHOOSH -> 0.28
            SoundEffect.WATER_SPLASH -> 0.36
            SoundEffect.BITE_ALERT -> 0.32
            SoundEffect.COIN_CLINK -> 0.24
            SoundEffect.CATCH_FANFARE -> 0.55
            SoundEffect.GACHA_REVEAL -> 0.65
            SoundEffect.THUNDER -> 0.75
        }
        val count = (sampleRate * durSec).toInt()
        val out = ShortArray(count)
        var lp = 0f

        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val progress = i.toDouble() / count
            val v: Double = when (effect) {
                SoundEffect.UI_CLICK -> {
                    sin(2.0 * PI * 760.0 * t) * exp(-t * 48.0) * 0.45
                }
                SoundEffect.REEL_TICK -> {
                    sin(2.0 * PI * 980.0 * t) * exp(-t * 62.0) * 0.35
                }
                SoundEffect.SPIN_TICK -> {
                    sin(2.0 * PI * 1120.0 * t) * exp(-t * 68.0) * 0.40
                }
                SoundEffect.CAST_WHOOSH -> {
                    val white = (Random.nextFloat() * 2f - 1f)
                    lp = lp * 0.85f + white * 0.15f
                    val sweep = sin(2.0 * PI * (320.0 + 480.0 * (1.0 - progress)) * t) * 0.22
                    (lp * 0.5 + sweep) * sin(progress * PI)
                }
                SoundEffect.WATER_SPLASH -> {
                    val white = (Random.nextFloat() * 2f - 1f)
                    lp = lp * 0.78f + white * 0.22f
                    val drop = sin(2.0 * PI * (240.0 + 380.0 * progress) * t) * 0.25
                    (lp * 0.6 + drop) * exp(-t * 7.5)
                }
                SoundEffect.BITE_ALERT -> {
                    val f = if (progress < 0.45) 880.0 else 1174.66
                    sin(2.0 * PI * f * t) * exp(-((t % 0.16) * 14.0)) * 0.55
                }
                SoundEffect.COIN_CLINK -> {
                    val f = if (progress < 0.35) 1318.5 else 1760.0
                    sin(2.0 * PI * f * t) * exp(-t * 11.0) * 0.5
                }
                SoundEffect.CATCH_FANFARE -> {
                    val f = when {
                        progress < 0.28 -> 523.25
                        progress < 0.56 -> 659.25
                        else -> 783.99
                    }
                    sin(2.0 * PI * f * t) * exp(-t * 3.8) * 0.55
                }
                SoundEffect.GACHA_REVEAL -> {
                    val f = when {
                        progress < 0.25 -> 440.0
                        progress < 0.50 -> 554.37
                        progress < 0.75 -> 659.25
                        else -> 880.0
                    }
                    (sin(2.0 * PI * f * t) + sin(2.0 * PI * (f * 1.5) * t) * 0.4) * exp(-t * 2.8) * 0.5
                }
                SoundEffect.THUNDER -> {
                    val white = (Random.nextFloat() * 2f - 1f)
                    lp = lp * 0.96f + white * 0.04f
                    val rumble = sin(2.0 * PI * 58.0 * t) * 0.35
                    (lp * 1.1 + rumble) * exp(-t * 2.6)
                }
            }
            out[i] = (v * 28000.0).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    fun release() {
        bgmJob?.cancel()
        scope.cancel()
    }
}
