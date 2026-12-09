package com.example.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.example.data.local.RoboticVoiceProfile
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

private const val DSP_TAG = "RoboticVoiceDsp"

private data class DecodedWav(
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val samples: ShortArray
)

/**
 * Real-time Male Robotic J.A.R.V.I.S. DSP audio processor & AudioTrack player.
 * Takes synthesized Android TTS WAV audio and transforms it with:
 * - Warm masculine low-mid vocal body
 * - Dual short-delay Stark-helmet metallic comb resonators
 * - Subtle cybernetic ring modulation for unmistakable AI voice texture
 * - Smooth soft-clip peak limiting and real-time syllable RMS metering for the HUD waveforms
 */
object RoboticVoiceDsp {

    fun playWithRoboticEffect(
        wavFile: File,
        profile: RoboticVoiceProfile,
        stopFlag: AtomicBoolean,
        onLevel: (Float) -> Unit
    ): Boolean {
        val wav = decodeWavFile(wavFile) ?: return false
        if (wav.samples.isEmpty()) return false

        val mono = if (wav.channels > 1) downmixToMono(wav.samples, wav.channels) else wav.samples
        val processed = applyMaleRoboticFilter(mono, wav.sampleRate, profile)

        val channelMask = AudioFormat.CHANNEL_OUT_MONO
        val minBuf = AudioTrack.getMinBufferSize(
            wav.sampleRate,
            channelMask,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(wav.sampleRate)
                        .setChannelMask(channelMask)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            Log.e(DSP_TAG, "Failed to create robotic AudioTrack", e)
            return false
        }

        try {
            track.play()
            val chunkSize = 1024
            var offset = 0
            while (offset < processed.size && !stopFlag.get()) {
                val count = minOf(chunkSize, processed.size - offset)
                var sumSq = 0.0
                for (i in 0 until count) {
                    val s = processed[offset + i].toDouble()
                    sumSq += s * s
                }
                val rms = sqrt(sumSq / count)
                val level = ((rms - 120.0) / 7500.0).toFloat().coerceIn(0.12f, 1f)
                onLevel(level)

                val written = track.write(processed, offset, count)
                if (written <= 0) break
                offset += written
            }
            if (!stopFlag.get()) {
                // Drain tail cleanly
                val silencePad = ShortArray((wav.sampleRate * 0.08).toInt().coerceAtLeast(512))
                track.write(silencePad, 0, silencePad.size)
            }
            return true
        } catch (e: Exception) {
            Log.w(DSP_TAG, "Robotic AudioTrack playback interrupted: ${e.message}")
            return false
        } finally {
            onLevel(0f)
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                    track.stop()
                }
            } catch (_: Exception) {
            }
            try {
                track.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun applyMaleRoboticFilter(
        input: ShortArray,
        sampleRate: Int,
        profile: RoboticVoiceProfile
    ): ShortArray {
        val n = input.size
        val out = ShortArray(n)

        // Profile-tuned robotic parameters (intelligible, masculine, unmistakable Stark AI)
        val combDelayMs1: Double
        val combDelayMs2: Double
        val combFeedback: Double
        val combMix: Double
        val ringFreqHz: Double
        val ringMix: Double
        val bassBoost: Double
        val pitchShiftRatio: Double

        when (profile) {
            RoboticVoiceProfile.JARVIS_CYBER -> {
                combDelayMs1 = 6.2
                combDelayMs2 = 9.7
                combFeedback = 0.34
                combMix = 0.36
                ringFreqHz = 54.0
                ringMix = 0.13
                bassBoost = 0.32
                pitchShiftRatio = 0.94 // subtle extra male warmth
            }
            RoboticVoiceProfile.DEEP_MECH -> {
                combDelayMs1 = 7.8
                combDelayMs2 = 12.1
                combFeedback = 0.42
                combMix = 0.44
                ringFreqHz = 42.0
                ringMix = 0.20
                bassBoost = 0.48
                pitchShiftRatio = 0.88 // deeper titanium male mech
            }
            RoboticVoiceProfile.TACTICAL_AI -> {
                combDelayMs1 = 4.9
                combDelayMs2 = 7.4
                combFeedback = 0.28
                combMix = 0.30
                ringFreqHz = 68.0
                ringMix = 0.10
                bassBoost = 0.24
                pitchShiftRatio = 0.97
            }
            RoboticVoiceProfile.CRISP_NATURAL -> {
                combDelayMs1 = 5.5
                combDelayMs2 = 8.5
                combFeedback = 0.16
                combMix = 0.14
                ringFreqHz = 50.0
                ringMix = 0.04
                bassBoost = 0.22
                pitchShiftRatio = 0.98
            }
        }

        // Gentle resample shift if deeper male timbre requested (keeps tempo tight & natural)
        val resampled = if (pitchShiftRatio < 0.995) {
            val newLen = (n / pitchShiftRatio).toInt().coerceAtLeast(1)
            DoubleArray(newLen) { i ->
                val srcPos = i * pitchShiftRatio
                val idx = srcPos.toInt().coerceIn(0, n - 1)
                val nextIdx = (idx + 1).coerceIn(0, n - 1)
                val frac = srcPos - idx
                val s0 = input[idx].toDouble() / 32768.0
                val s1 = input[nextIdx].toDouble() / 32768.0
                s0 + (s1 - s0) * frac
            }
        } else {
            DoubleArray(n) { i -> input[i].toDouble() / 32768.0 }
        }

        val len = resampled.size
        val result = ShortArray(len)

        val d1 = ((sampleRate * combDelayMs1) / 1000.0).toInt().coerceAtLeast(24)
        val d2 = ((sampleRate * combDelayMs2) / 1000.0).toInt().coerceAtLeast(36)
        val buf1 = DoubleArray(d1)
        val buf2 = DoubleArray(d2)
        var ptr1 = 0
        var ptr2 = 0

        // One-pole low-pass for masculine chest-voice bass reinforcement (~220Hz)
        val lpAlpha = (2.0 * PI * 220.0 / sampleRate).coerceIn(0.01, 0.35)
        var lowState = 0.0
        var prevIn = 0.0

        val twoPiRing = 2.0 * PI * ringFreqHz / sampleRate
        val wetScale = 1.0 - combMix * 0.45

        for (i in 0 until len) {
            val dry = resampled[i]

            // Low-mid masculine warmth + crisp consonant presence
            lowState += lpAlpha * (dry - lowState)
            val highDetail = (dry - prevIn) * 0.18
            prevIn = dry
            val warmed = dry + lowState * bassBoost + highDetail

            // Dual metallic Stark-helmet comb filters
            val delayed1 = buf1[ptr1]
            val delayed2 = buf2[ptr2]
            buf1[ptr1] = warmed + delayed1 * combFeedback
            buf2[ptr2] = warmed - delayed2 * (combFeedback * 0.85)
            ptr1 = (ptr1 + 1) % d1
            ptr2 = (ptr2 + 1) % d2
            val metallic = (delayed1 + delayed2 * 0.7) * 0.55

            val combined = warmed * wetScale + metallic * combMix

            // Cybernetic ring modulation carrier
            val carrier = sin(twoPiRing * i)
            val robotic = combined * (1.0 - ringMix) + (combined * carrier) * (ringMix * 1.45)

            // Smooth warm limiter to maximize loudness without harsh digital clipping
            val limited = tanh(robotic * 1.28)
            result[i] = (limited * 31_000.0).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }

        return result
    }

    private fun downmixToMono(samples: ShortArray, channels: Int): ShortArray {
        val frames = samples.size / channels
        return ShortArray(frames) { f ->
            var sum = 0
            for (c in 0 until channels) {
                sum += samples[f * channels + c].toInt()
            }
            (sum / channels).toShort()
        }
    }

    private fun decodeWavFile(file: File): DecodedWav? {
        if (!file.exists() || file.length() < 44) return null
        val bytes = try {
            file.readBytes()
        } catch (e: Exception) {
            Log.w(DSP_TAG, "Unable to read synthesized TTS WAV", e)
            return null
        }
        if (bytes.size < 44) return null

        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val riff = String(bytes, 0, 4, Charsets.US_ASCII)
        val wave = String(bytes, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || wave != "WAVE") return null

        var sampleRate = 22050
        var channels = 1
        var bitsPerSample = 16
        var dataOffset = -1
        var dataSize = 0

        var pos = 12
        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = bb.getInt(pos + 4)
            val payloadStart = pos + 8
            if (chunkSize < 0 || payloadStart > bytes.size) break

            when (chunkId) {
                "fmt " -> {
                    if (payloadStart + 16 <= bytes.size) {
                        channels = bb.getShort(payloadStart + 2).toInt().coerceAtLeast(1)
                        sampleRate = bb.getInt(payloadStart + 4).coerceIn(8000, 48000)
                        bitsPerSample = bb.getShort(payloadStart + 14).toInt()
                    }
                }
                "data" -> {
                    dataOffset = payloadStart
                    dataSize = minOf(chunkSize, bytes.size - payloadStart)
                    break
                }
            }
            pos = payloadStart + chunkSize + (chunkSize and 1)
        }

        if (dataOffset < 0 || dataSize < 4 || bitsPerSample != 16) return null

        val count = dataSize / 2
        val samples = ShortArray(count)
        for (i in 0 until count) {
            val idx = dataOffset + i * 2
            val lo = bytes[idx].toInt() and 0xFF
            val hi = bytes[idx + 1].toInt()
            samples[i] = ((hi shl 8) or lo).toShort()
        }

        // Guard against silent WAV files
        var peak = 0
        for (s in samples) {
            val a = abs(s.toInt())
            if (a > peak) peak = a
        }
        if (peak < 10) return null

        return DecodedWav(sampleRate, channels, bitsPerSample, samples)
    }
}
