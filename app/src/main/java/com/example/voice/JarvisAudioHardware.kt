package com.example.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val HW_TAG = "JarvisAudioHardware"

data class OpenedMicHandle(
    val recorder: AudioRecord,
    val sampleRateHz: Int,
    val audioSource: Int,
    val bufferBytes: Int
)

/**
 * Direct Android hardware AudioRecord helper with:
 * - MIC-first AudioSource priority (avoids silent VOICE_RECOGNITION DSP routing on many devices)
 * - Automatic sample-rate fallback (16kHz -> 44.1kHz -> 48kHz -> 8kHz)
 * - Automatic DC-offset removal + software gain normalization before WAV encoding
 *   so even quiet phone or emulator microphones decode crisply in Gemini AI.
 */
object JarvisAudioHardware {

    private val AUDIO_SOURCES = listOf(
        MediaRecorder.AudioSource.MIC,
        MediaRecorder.AudioSource.DEFAULT,
        MediaRecorder.AudioSource.VOICE_COMMUNICATION,
        MediaRecorder.AudioSource.VOICE_RECOGNITION
    )

    private val SAMPLE_RATES = listOf(16_000, 44_100, 48_000, 8_000)

    @SuppressLint("MissingPermission")
    fun openBestMicrophone(excludeSources: Set<Int> = emptySet()): OpenedMicHandle? {
        for (source in AUDIO_SOURCES) {
            if (source in excludeSources) continue
            for (rate in SAMPLE_RATES) {
                try {
                    val minBuf = AudioRecord.getMinBufferSize(
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    )
                    if (minBuf <= 0) continue
                    val bufferBytes = (minBuf * 2).coerceAtLeast(4096)
                    val rec = AudioRecord(
                        source,
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferBytes
                    )
                    if (rec.state == AudioRecord.STATE_INITIALIZED) {
                        Log.d(HW_TAG, "Opened AudioRecord source=$source rate=${rate}Hz buf=$bufferBytes")
                        return OpenedMicHandle(rec, rate, source, bufferBytes)
                    }
                    rec.release()
                } catch (e: Exception) {
                    Log.w(HW_TAG, "AudioRecord init failed source=$source rate=$rate: ${e.message}")
                }
            }
        }
        return null
    }

    fun safeRelease(recorder: AudioRecord?) {
        if (recorder == null) return
        try {
            if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                recorder.stop()
            }
        } catch (_: Exception) {
        }
        try {
            recorder.release()
        } catch (_: Exception) {
        }
    }

    fun computeRmsAndPeak(buffer: ShortArray, count: Int): Pair<Double, Int> {
        if (count <= 0) return 0.0 to 0
        var sumSq = 0.0
        var peak = 0
        for (i in 0 until count) {
            val s = buffer[i].toInt()
            val a = abs(s)
            if (a > peak) peak = a
            sumSq += s.toDouble() * s.toDouble()
        }
        return sqrt(sumSq / count) to peak
    }

    fun shortsToLittleEndianBytes(buffer: ShortArray, count: Int): ByteArray {
        val out = ByteArray(count * 2)
        for (i in 0 until count) {
            val v = buffer[i].toInt()
            out[i * 2] = (v and 0xFF).toByte()
            out[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        return out
    }

    /**
     * Removes DC offset, boosts quiet microphone recordings cleanly up to ~72% full scale
     * (capped at 20x gain so silence is never amplified into loud static), resamples down to
     * compact standard 16,000 Hz mono PCM when recorded at higher hardware rates (44.1/48kHz),
     * and wraps in a standard 16-bit mono PCM WAV header for fast, reliable Gemini audio decoding.
     */
    fun normalizeAndEncodeWav(rawPcmBytes: ByteArray, sampleRateHz: Int): ByteArray {
        val sampleCount = rawPcmBytes.size / 2
        if (sampleCount <= 0) return encodeWavHeaderAndPcm(rawPcmBytes, sampleRateHz)

        val samples = ShortArray(sampleCount)
        var sum = 0L
        for (i in 0 until sampleCount) {
            val lo = rawPcmBytes[i * 2].toInt() and 0xFF
            val hi = rawPcmBytes[i * 2 + 1].toInt()
            val s = ((hi shl 8) or lo).toShort()
            samples[i] = s
            sum += s.toLong()
        }
        val dcOffset = (sum / sampleCount).toInt()

        var peakAbs = 0
        for (i in 0 until sampleCount) {
            val centered = (samples[i].toInt() - dcOffset).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            samples[i] = centered.toShort()
            val a = abs(centered)
            if (a > peakAbs) peakAbs = a
        }

        // Apply smooth automatic gain normalization for quiet phone/emulator microphones
        if (peakAbs in 6..18_000) {
            val gain = (23_500.0 / peakAbs.toDouble()).coerceIn(1.0, 22.0)
            for (i in 0 until sampleCount) {
                val boosted = (samples[i] * gain).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                samples[i] = boosted.toShort()
            }
        }

        val targetRate = if (sampleRateHz > 16_000) 16_000 else sampleRateHz
        val finalSamples = if (targetRate != sampleRateHz) {
            resampleLinear(samples, sampleRateHz, targetRate)
        } else {
            samples
        }

        val normalizedPcm = shortsToLittleEndianBytes(finalSamples, finalSamples.size)
        return encodeWavHeaderAndPcm(normalizedPcm, targetRate)
    }

    private fun resampleLinear(input: ShortArray, fromRate: Int, toRate: Int): ShortArray {
        if (input.isEmpty() || fromRate == toRate) return input
        val ratio = fromRate.toDouble() / toRate.toDouble()
        val outLen = (input.size / ratio).toInt().coerceAtLeast(1)
        val out = ShortArray(outLen)
        val lastIdx = input.size - 1
        for (i in 0 until outLen) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, lastIdx)
            val idx1 = (idx0 + 1).coerceAtMost(lastIdx)
            val frac = srcPos - idx0
            val interpolated = input[idx0] * (1.0 - frac) + input[idx1] * frac
            out[i] = interpolated.roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return out
    }

    private fun encodeWavHeaderAndPcm(pcmData: ByteArray, sampleRateHz: Int): ByteArray {
        val channels = 1
        val bitsPerSample = 16
        val byteRate = sampleRateHz * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val dataSize = pcmData.size
        val chunkSize = 36 + dataSize

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(chunkSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(channels.toShort())
            putInt(sampleRateHz)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()

        return ByteArray(header.size + pcmData.size).also { out ->
            System.arraycopy(header, 0, out, 0, header.size)
            System.arraycopy(pcmData, 0, out, header.size, pcmData.size)
        }
    }
}
