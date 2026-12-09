package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.data.local.JarvisSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.sin

private const val TAG = "JarvisVoiceEngine"
private const val SAMPLE_RATE_HZ = 16_000

enum class RoboticSfxType {
    ACTIVATE,
    EXECUTE_OK,
    ALERT
}

private data class PendingSpeech(
    val text: String,
    val languageCode: String,
    val playChime: Boolean,
    val onComplete: (() -> Unit)?
)

class JarvisVoiceEngine(
    private val context: Context,
    private val scope: CoroutineScope
) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    @Volatile private var isTtsReady = false
    @Volatile private var ttsInitFailed = false
    private var currentSettings = JarvisSettings()
    private var speakingPulseJob: Job? = null
    private var speechDispatchJob: Job? = null
    private var micCaptureJob: Job? = null
    private val stopCaptureRequested = AtomicBoolean(false)
    private val stopDspPlayback = AtomicBoolean(false)
    private val synthWaiters = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    @Volatile private var onSpeechCompleteCallback: (() -> Unit)? = null
    @Volatile private var pendingSpeech: PendingSpeech? = null
    private var hasPlayedStartupGreeting = false

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var activeFocusRequest: android.media.AudioFocusRequest? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _ttsAvailableLanguages = MutableStateFlow("INIT TTS…")
    val ttsAvailableLanguages: StateFlow<String> = _ttsAvailableLanguages.asStateFlow()

    var onTtsReadyCallback: (() -> Unit)? = null

    init {
        initTtsEngine()
    }

    private fun initTtsEngine() {
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = TextToSpeech(context.applicationContext, this)
    }

    fun updateSettings(settings: JarvisSettings) {
        currentSettings = settings
        if (isTtsReady) {
            tts?.setPitch(settings.voicePitch)
            tts?.setSpeechRate(settings.voiceRate)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isTtsReady = true
            val engine = tts ?: return

            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            engine.setPitch(currentSettings.voicePitch)
            engine.setSpeechRate(currentSettings.voiceRate)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    if (utteranceId != null && synthWaiters.containsKey(utteranceId)) return
                    _isSpeaking.value = true
                    startSpeakingWaveSimulation()
                }

                override fun onDone(utteranceId: String?) {
                    val synthDeferred = utteranceId?.let { synthWaiters.remove(it) }
                    if (synthDeferred != null) {
                        synthDeferred.complete(true)
                        return
                    }
                    stopSpeakingWaveSimulation()
                    abandonVoiceAudioFocus()
                    _isSpeaking.value = false
                    val cb = onSpeechCompleteCallback
                    onSpeechCompleteCallback = null
                    cb?.invoke()
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    val synthDeferred = utteranceId?.let { synthWaiters.remove(it) }
                    if (synthDeferred != null) {
                        synthDeferred.complete(false)
                        return
                    }
                    Log.e(TAG, "TTS utterance error (legacy) for id=$utteranceId")
                    stopSpeakingWaveSimulation()
                    abandonVoiceAudioFocus()
                    _isSpeaking.value = false
                    val cb = onSpeechCompleteCallback
                    onSpeechCompleteCallback = null
                    cb?.invoke()
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    val synthDeferred = utteranceId?.let { synthWaiters.remove(it) }
                    if (synthDeferred != null) {
                        synthDeferred.complete(false)
                        return
                    }
                    Log.e(TAG, "TTS utterance error code=$errorCode for id=$utteranceId")
                    stopSpeakingWaveSimulation()
                    abandonVoiceAudioFocus()
                    _isSpeaking.value = false
                    val cb = onSpeechCompleteCallback
                    onSpeechCompleteCallback = null
                    cb?.invoke()
                }
            })

            val enInStatus = engine.isLanguageAvailable(Locale("en", "IN"))
            val enUsStatus = engine.isLanguageAvailable(Locale.US)
            val taInStatus = engine.isLanguageAvailable(Locale("ta", "IN"))
            val parts = mutableListOf<String>()
            when {
                enInStatus >= TextToSpeech.LANG_AVAILABLE -> parts.add("EN-IN")
                enUsStatus >= TextToSpeech.LANG_AVAILABLE -> parts.add("EN-US")
                else -> parts.add("EN")
            }
            if (taInStatus >= TextToSpeech.LANG_AVAILABLE) {
                parts.add("தமிழ்")
            } else {
                parts.add("TA-READY")
            }
            _ttsAvailableLanguages.value = parts.joinToString(" • ")

            val queued = pendingSpeech
            pendingSpeech = null
            if (queued != null) {
                speakRobotic(queued.text, queued.languageCode, queued.playChime, queued.onComplete)
            } else if (!hasPlayedStartupGreeting) {
                hasPlayedStartupGreeting = true
                onTtsReadyCallback?.invoke()
            }
        } else {
            isTtsReady = false
            ttsInitFailed = true
            _ttsAvailableLanguages.value = "TTS UNAVAILABLE"
            Log.e(TAG, "TextToSpeech init failed with status=$status")
            val queued = pendingSpeech
            pendingSpeech = null
            queued?.onComplete?.invoke()
        }
    }

    fun speakRobotic(
        text: String,
        languageCode: String,
        playChime: Boolean = true,
        onComplete: (() -> Unit)? = null
    ) {
        val cleanText = text.replace("*", "").replace("#", "").trim()
        if (cleanText.isBlank()) {
            onComplete?.invoke()
            return
        }

        if (ttsInitFailed) {
            onComplete?.invoke()
            return
        }

        if (!isTtsReady || tts == null) {
            pendingSpeech?.onComplete?.invoke()
            pendingSpeech = PendingSpeech(cleanText, languageCode, playChime, onComplete)
            if (tts == null) {
                initTtsEngine()
            }
            return
        }

        try {
            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (curVol == 0) {
                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                audioManager.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    (maxVol * 0.65f).toInt().coerceAtLeast(1),
                    0
                )
            }
        } catch (_: Exception) {
        }

        stopDspPlayback.set(true)
        speechDispatchJob?.cancel()

        speechDispatchJob = scope.launch(Dispatchers.Main) {
            stopDspPlayback.set(false)
            if (playChime && currentSettings.roboticSfxEnabled) {
                playRoboticSfx(RoboticSfxType.EXECUTE_OK)
                delay(160L)
            }
            dispatchMaleRoboticSpeech(cleanText, languageCode, onComplete)
        }
    }

    private suspend fun dispatchMaleRoboticSpeech(
        cleanText: String,
        languageCode: String,
        onComplete: (() -> Unit)?
    ) {
        val engine = tts ?: run {
            onComplete?.invoke()
            return
        }

        val wantsTamil = languageCode.startsWith("ta", ignoreCase = true) ||
            cleanText.any { it in '\u0B80'..'\u0BFF' }

        configureMaleVoice(engine, wantsTamil)

        // Slight pitch calibration: deep masculine voice even on engines with fewer male voices
        val configuredPitch = currentSettings.voicePitch.coerceIn(0.50f, 1.30f)
        val configuredRate = currentSettings.voiceRate.coerceIn(0.70f, 1.45f)
        engine.setPitch(configuredPitch)
        engine.setSpeechRate(configuredRate)

        requestVoiceAudioFocus()

        // Step 1: Synthesize TTS to local temp WAV and process through real-time Male Robotic DSP
        val tempWav = File(context.cacheDir, "jarvis_tts_${UUID.randomUUID()}.wav")
        val synthId = "jarvis_synth_${UUID.randomUUID()}"
        val waiter = CompletableDeferred<Boolean>()
        synthWaiters[synthId] = waiter

        val synthParams = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val synthCode = try {
            engine.synthesizeToFile(cleanText, synthParams, tempWav, synthId)
        } catch (e: Exception) {
            Log.w(TAG, "synthesizeToFile threw exception, falling back to direct male TTS", e)
            TextToSpeech.ERROR
        }

        if (synthCode == TextToSpeech.SUCCESS) {
            val synthesizedOk = withTimeoutOrNull(2_200L) { waiter.await() } == true
            synthWaiters.remove(synthId)
            if (synthesizedOk && tempWav.exists() && tempWav.length() > 100 && !stopDspPlayback.get()) {
                _isSpeaking.value = true
                val playedOk = try {
                    withContext(Dispatchers.IO) {
                        RoboticVoiceDsp.playWithRoboticEffect(
                            wavFile = tempWav,
                            profile = currentSettings.voiceProfile,
                            stopFlag = stopDspPlayback,
                            onLevel = { level -> _audioLevel.value = level }
                        )
                    }
                } finally {
                    try {
                        tempWav.delete()
                    } catch (_: Exception) {
                    }
                    _isSpeaking.value = false
                    _audioLevel.value = 0f
                    abandonVoiceAudioFocus()
                }
                if (playedOk) {
                    onComplete?.invoke()
                    return
                }
            } else {
                try {
                    tempWav.delete()
                } catch (_: Exception) {
                }
            }
        } else {
            synthWaiters.remove(synthId)
            try {
                tempWav.delete()
            } catch (_: Exception) {
            }
        }

        // Step 2: Direct male TTS fallback if synthesizeToFile isn't supported on this device
        if (stopDspPlayback.get()) {
            abandonVoiceAudioFocus()
            onComplete?.invoke()
            return
        }
        onSpeechCompleteCallback = onComplete
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
        }
        val utteranceId = "jarvis_${UUID.randomUUID()}"
        val speakResult = engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, params, utteranceId)

        if (speakResult != TextToSpeech.SUCCESS) {
            engine.setLanguage(Locale.US)
            val fallbackResult = engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, params, "${utteranceId}_fb")
            if (fallbackResult != TextToSpeech.SUCCESS) {
                abandonVoiceAudioFocus()
                _isSpeaking.value = false
                val cb = onSpeechCompleteCallback
                onSpeechCompleteCallback = null
                cb?.invoke()
            }
        }
    }

    /**
     * Explicitly selects a local MALE Android TTS voice (preferring British/Indian/US male voices
     * for English and Tamil male voices for Tamil) rather than Android's default female voice.
     */
    private fun configureMaleVoice(engine: TextToSpeech, wantsTamil: Boolean) {
        val candidateLocales = if (wantsTamil) {
            listOf(Locale("ta", "IN"), Locale("ta"), Locale("en", "IN"), Locale.UK, Locale.US)
        } else {
            // Prefer Indian & British English first (closest to Paul Bettany's J.A.R.V.I.S. diction), then US
            listOf(Locale("en", "IN"), Locale.UK, Locale.US, Locale.ENGLISH, Locale.getDefault())
        }

        for (locale in candidateLocales) {
            val res = engine.setLanguage(locale)
            if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
                break
            }
        }

        try {
            val voices = engine.voices ?: return
            val targetLang = if (wantsTamil) "ta" else "en"
            val matching = voices.filter { v ->
                v.locale?.language.equals(targetLang, ignoreCase = true)
            }
            if (matching.isEmpty()) return

            val bestMale: Voice? = matching.maxByOrNull { v -> scoreMaleVoice(v, wantsTamil) }
            if (bestMale != null) {
                engine.voice = bestMale
                Log.d(TAG, "Selected male voice: ${bestMale.name} (${bestMale.locale})")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Voice enumeration skipped: ${e.message}")
        }
    }

    private fun scoreMaleVoice(voice: Voice, wantsTamil: Boolean): Int {
        val name = voice.name.lowercase()
        val features = voice.features?.joinToString(" ")?.lowercase().orEmpty()
        var score = 0

        // Prefer offline/local voices for instant robotic DSP synthesis
        if (!voice.isNetworkConnectionRequired) score += 40
        if (voice.quality >= Voice.QUALITY_NORMAL) score += 10

        // Explicit male gender metadata or well-known Google Android TTS male voice IDs
        val maleTokens = listOf(
            "male", "man", "baritone", "bass",
            "en-in-x-end", "en-in-x-enc", "en-in-x-ahp",
            "en-gb-x-gbd", "en-gb-x-gbb", "en-gb-x-rjs", "en-gb-x-fis",
            "en-us-x-tpd", "en-us-x-iom", "en-us-x-iol", "en-us-x-iob",
            "ta-in-x-tad", "ta-in-x-tac-m"
        )
        val femaleTokens = listOf(
            "female", "woman",
            "en-in-x-ene", "en-in-x-ena", "en-in-x-cxx",
            "en-gb-x-gba", "en-gb-x-gbc", "en-gb-x-gbg",
            "en-us-x-sfg", "en-us-x-tpf", "en-us-x-iog", "en-us-x-tpc",
            "ta-in-x-tac"
        )

        if ("female" in name || "female" in features) {
            score -= 200
        } else if ("male" in name || "male" in features) {
            score += 200
        }

        if (maleTokens.any { it in name }) score += 120
        if (femaleTokens.any { it in name }) score -= 120

        // Region priority
        val country = voice.locale?.country.orEmpty().uppercase()
        if (!wantsTamil) {
            when (country) {
                "GB" -> score += 25 // Iconic Stark J.A.R.V.I.S. diction
                "IN" -> score += 22
                "US" -> score += 18
            }
        } else if (country == "IN") {
            score += 30
        }

        return score
    }

    private fun requestVoiceAudioFocus() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                val req = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .build()
                activeFocusRequest = req
                audioManager.requestAudioFocus(req)
            }
        } catch (_: Exception) {
        }
    }

    private fun abandonVoiceAudioFocus() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                activeFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                activeFocusRequest = null
            }
        } catch (_: Exception) {
        }
    }

    fun stopSpeaking() {
        stopDspPlayback.set(true)
        speechDispatchJob?.cancel()
        synthWaiters.values.forEach { it.complete(false) }
        synthWaiters.clear()
        onSpeechCompleteCallback = null
        pendingSpeech = null
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        abandonVoiceAudioFocus()
        stopSpeakingWaveSimulation()
        _isSpeaking.value = false
    }

    fun playRoboticSfx(type: RoboticSfxType) {
        if (!currentSettings.roboticSfxEnabled) return
        scope.launch(Dispatchers.Default) {
            try {
                val sampleRate = 22050
                val durationMs = when (type) {
                    RoboticSfxType.ACTIVATE -> 150
                    RoboticSfxType.EXECUTE_OK -> 130
                    RoboticSfxType.ALERT -> 190
                }
                val numSamples = (sampleRate * durationMs) / 1000
                val pcm = ShortArray(numSamples)

                for (i in 0 until numSamples) {
                    val t = i.toDouble() / sampleRate
                    val progress = i.toDouble() / numSamples
                    val envelope = sin(PI * progress)
                    val freq = when (type) {
                        RoboticSfxType.ACTIVATE -> 520.0 + 780.0 * progress
                        RoboticSfxType.EXECUTE_OK -> if (progress < 0.45) 880.0 else 1320.0
                        RoboticSfxType.ALERT -> 440.0 - 180.0 * progress
                    }
                    val carrier = sin(2.0 * PI * freq * t)
                    val modulator = 0.65 + 0.35 * sin(2.0 * PI * 42.0 * t)
                    val sample = (carrier * modulator * envelope * 0.25 * Short.MAX_VALUE).toInt()
                    pcm[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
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
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(pcm, 0, pcm.size)
                track.play()
                delay(durationMs.toLong() + 30L)
                track.stop()
                track.release()
            } catch (e: Exception) {
                Log.w(TAG, "Robotic SFX playback skipped", e)
            }
        }
    }

    /**
     * Captures microphone audio directly via Android hardware AudioRecord (Jarvis-native, zero Google Mic).
     * Automatically selects the best working AudioSource & sample rate, switches sources if one delivers
     * dead zeros, adapts to room noise floor, and applies automatic gain normalization before WAV encoding.
     */
    @SuppressLint("MissingPermission")
    fun startDirectMicCapture(
        onAudioCaptured: (wavBytes: ByteArray) -> Unit,
        onNoAudioDetected: (String) -> Unit,
        onHardwareError: (String) -> Unit
    ) {
        stopSpeaking()
        stopCaptureRequested.set(false)
        micCaptureJob?.cancel()

        micCaptureJob = scope.launch(Dispatchers.IO) {
            if (currentSettings.roboticSfxEnabled) {
                playRoboticSfx(RoboticSfxType.ACTIVATE)
                // Let the 150ms activation chime finish decaying through the speaker before opening mic
                delay(260L)
            }

            val excludedSources = mutableSetOf<Int>()
            var handle = JarvisAudioHardware.openBestMicrophone(excludedSources)
            if (handle == null) {
                withContext(Dispatchers.Main) {
                    _isListening.value = false
                    _audioLevel.value = 0f
                    onHardwareError("Unable to open device microphone. Allow Microphone permission in Android Settings, Boss.")
                }
                return@launch
            }

            val pcmOut = ByteArrayOutputStream()
            var activeSampleRate = handle.sampleRateHz
            var speechDetected = false
            var consecutiveVoiceMs = 0L
            var silenceAfterSpeechMs = 0L
            var totalRecordedMs = 0L
            var maxPeakAbs = 0
            var noiseFloor = 38.0
            var warmupFrames = 0
            var calibrationFrames = 0
            var zeroCheckMs = 0L

            try {
                handle.recorder.startRecording()
                if (handle.recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    throw IllegalStateException("AudioRecord failed to enter recording state")
                }

                withContext(Dispatchers.Main) {
                    _isListening.value = true
                    _partialTranscript.value = "MIC LIVE • SPEAK COMMAND NOW"
                }

                val maxDurationMs = 9_000L
                val noSpeechTimeoutMs = 6_500L
                val silenceStopMs = 1_250L
                val readBuffer = ShortArray(1024)

                while (isActive && !stopCaptureRequested.get() && totalRecordedMs < maxDurationMs) {
                    val currentHandle = handle ?: break
                    val readCount = currentHandle.recorder.read(readBuffer, 0, readBuffer.size)
                    if (readCount <= 0) {
                        delay(20L)
                        continue
                    }

                    val chunkMs = (readCount * 1000L) / currentHandle.sampleRateHz
                    val (rms, chunkPeak) = JarvisAudioHardware.computeRmsAndPeak(readBuffer, readCount)
                    if (chunkPeak > maxPeakAbs) maxPeakAbs = chunkPeak

                    // If first ~350ms from this AudioSource is pure digital zeros, switch automatically to next source!
                    if (maxPeakAbs == 0) {
                        zeroCheckMs += chunkMs
                        if (zeroCheckMs >= 350L) {
                            excludedSources.add(currentHandle.audioSource)
                            val fallbackHandle = JarvisAudioHardware.openBestMicrophone(excludedSources)
                            if (fallbackHandle != null) {
                                Log.w(TAG, "AudioSource ${currentHandle.audioSource} produced silence; switching to ${fallbackHandle.audioSource}")
                                JarvisAudioHardware.safeRelease(currentHandle.recorder)
                                handle = fallbackHandle
                                activeSampleRate = fallbackHandle.sampleRateHz
                                pcmOut.reset()
                                totalRecordedMs = 0L
                                zeroCheckMs = 0L
                                warmupFrames = 0
                                calibrationFrames = 0
                                fallbackHandle.recorder.startRecording()
                                continue
                            }
                        }
                    }

                    totalRecordedMs += chunkMs
                    pcmOut.write(JarvisAudioHardware.shortsToLittleEndianBytes(readBuffer, readCount))

                    // Skip first 2 frames (~100ms) for noise-floor calibration so speaker chime decay never inflates threshold
                    if (warmupFrames < 2) {
                        warmupFrames++
                    } else if (!speechDetected && calibrationFrames < 3) {
                        val clamped = rms.coerceIn(10.0, 120.0)
                        noiseFloor = if (calibrationFrames == 0) clamped
                        else (noiseFloor * 0.6 + clamped * 0.4)
                        calibrationFrames++
                    }

                    val normalizedLevel = ((rms - 10.0) / 1200.0).toFloat().coerceIn(0.08f, 1f)
                    _audioLevel.value = normalizedLevel

                    val startThreshold = maxOf(46.0, (noiseFloor * 1.65 + 20.0).coerceAtMost(320.0))
                    val keepThreshold = maxOf(34.0, (noiseFloor * 1.30 + 14.0).coerceAtMost(240.0))

                    if (!speechDetected) {
                        if (rms > startThreshold) {
                            consecutiveVoiceMs += chunkMs
                            if (consecutiveVoiceMs >= 80L) {
                                speechDetected = true
                                silenceAfterSpeechMs = 0L
                                _partialTranscript.value = "VOICE LOCKED • LISTENING…"
                            }
                        } else {
                            consecutiveVoiceMs = 0L
                            noiseFloor = (noiseFloor * 0.92 + rms.coerceIn(10.0, 120.0) * 0.08)
                            if (totalRecordedMs >= noSpeechTimeoutMs) {
                                break
                            }
                        }
                    } else {
                        if (rms > keepThreshold) {
                            silenceAfterSpeechMs = 0L
                        } else {
                            silenceAfterSpeechMs += chunkMs
                            if (silenceAfterSpeechMs >= silenceStopMs && totalRecordedMs >= 750L) {
                                break
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Direct AudioRecord capture failed", e)
                withContext(Dispatchers.Main) {
                    _isListening.value = false
                    _audioLevel.value = 0f
                    _partialTranscript.value = ""
                    onHardwareError("Microphone capture error: ${e.localizedMessage ?: "hardware busy"}")
                }
                return@launch
            } finally {
                JarvisAudioHardware.safeRelease(handle?.recorder)
                _isListening.value = false
                _audioLevel.value = 0f
            }

            val pcmBytes = pcmOut.toByteArray()
            val minRequiredBytes = (activeSampleRate * 2 * 0.25).toInt() // 0.25s minimum audio

            if (pcmBytes.size < minRequiredBytes || maxPeakAbs < 5) {
                withContext(Dispatchers.Main) {
                    _partialTranscript.value = ""
                    onNoAudioDetected("Microphone received silence, Boss. Check that your device/emulator mic is enabled and speak closer.")
                }
                return@launch
            }

            val wavBytes = JarvisAudioHardware.normalizeAndEncodeWav(pcmBytes, activeSampleRate)
            withContext(Dispatchers.Main) {
                _partialTranscript.value = "PROCESSING VOICE SIGNAL…"
                onAudioCaptured(wavBytes)
            }
        }
    }

    fun stopDirectMicCapture() {
        stopCaptureRequested.set(true)
    }

    fun stripWakeWordIfPresent(text: String): String {
        return if (containsWakeWord(text)) {
            extractCommandAfterWakeWord(text)
        } else {
            text
        }
    }

    private fun containsWakeWord(text: String): Boolean {
        val compact = text.lowercase().replace(".", "").replace("-", " ").replace("'", "")
        val noSpaces = compact.replace(" ", "")
        val variants = listOf(
            "jarvis", "jarves", "jarvish", "jarviss", "jarviz", "jarvas",
            "jervis", "garvis", "charvis", "sarvis", "jaavis", "jarbis", "jarvi"
        )
        return variants.any { it in compact || it in noSpaces } ||
            "ஜார்விஸ்" in text ||
            "ஜாவிஸ்" in text ||
            "ஜார்வீஸ்" in text ||
            "சார்விஸ்" in text
    }

    private fun extractCommandAfterWakeWord(text: String): String {
        val normalized = text.replace(Regex("(?i)j\\.?\\s*a\\.?\\s*r\\.?\\s*v\\.?\\s*i\\.?\\s*s\\.?"), "Jarvis")
        val regex = Regex("(?i).*?(?:hey\\s+|ok\\s+|okay\\s+|hi\\s+|hello\\s+)?(?:jarvis|jarves|jarvish|jarviss|jarviz|jarvas|jervis|garvis|charvis|sarvis|jaavis|jarbis|jarvi|ஜார்விஸ்|ஜாவிஸ்|ஜார்வீஸ்|சார்விஸ்)[,\\s.:!?-]*")
        return normalized.replaceFirst(regex, "").trim()
    }

    private fun startSpeakingWaveSimulation() {
        speakingPulseJob?.cancel()
        speakingPulseJob = scope.launch {
            var phase = 0.0
            while (isActive && _isSpeaking.value) {
                phase += 0.45
                val wave = (0.35 + 0.45 * kotlin.math.abs(sin(phase)) + 0.15 * kotlin.math.abs(sin(phase * 2.3))).toFloat()
                _audioLevel.value = wave.coerceIn(0.15f, 1f)
                delay(55L)
            }
            _audioLevel.value = 0f
        }
    }

    private fun stopSpeakingWaveSimulation() {
        speakingPulseJob?.cancel()
        _audioLevel.value = 0f
    }

    fun release() {
        stopCaptureRequested.set(true)
        micCaptureJob?.cancel()
        speechDispatchJob?.cancel()
        speakingPulseJob?.cancel()
        abandonVoiceAudioFocus()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
    }
}
