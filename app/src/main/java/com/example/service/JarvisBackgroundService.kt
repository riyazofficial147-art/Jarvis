package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.ai.JarvisAiEngine
import com.example.ai.JarvisCommandDecision
import com.example.ai.JarvisIntentType
import com.example.control.ActionExecutionResult
import com.example.control.LocalCommandRouter
import com.example.control.MobileActionController
import com.example.control.SmartHomeRepository
import com.example.data.local.CommandLogEntity
import com.example.data.local.JarvisDatabase
import com.example.data.local.JarvisPreferencesRepository
import com.example.data.local.JarvisSettings
import com.example.data.local.LanguageMode
import com.example.data.remote.WorldKnowledgeRepository
import com.example.voice.JarvisAudioHardware
import com.example.voice.JarvisVoiceEngine
import com.example.voice.RoboticSfxType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.math.sqrt

private const val TAG = "JarvisBgService"
private const val CHANNEL_ID = "jarvis_bg_wake_channel"
private const val NOTIFICATION_ID = 4077
private const val SAMPLE_RATE_HZ = 16_000

enum class BackgroundWakePhase {
    OFF,
    ARMED,
    DECODING,
    CONVERSATION_LISTENING,
    THINKING,
    SPEAKING
}

data class BackgroundHudUpdate(
    val userTranscript: String,
    val jarvisReply: String,
    val languageCode: String,
    val actionBadge: String,
    val succeeded: Boolean
)

/**
 * Play-Policy compliant microphone Foreground Service allowing Boss to wake Jarvis ("Jarvis ...")
 * and hold continuous Alexa-style multi-turn voice conversations even while using other apps.
 * Uses adaptive noise-floor VAD + direct hardware AudioRecord + Gemini multimodal WAV decoding.
 */
class JarvisBackgroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var database: JarvisDatabase
    private lateinit var smartHomeRepository: SmartHomeRepository
    private lateinit var preferencesRepository: JarvisPreferencesRepository
    private lateinit var mobileController: MobileActionController
    private lateinit var aiEngine: JarvisAiEngine
    private lateinit var worldRepository: WorldKnowledgeRepository
    private lateinit var voiceEngine: JarvisVoiceEngine

    private var currentSettings = JarvisSettings()
    private var monitorJob: Job? = null
    private val isBusySpeakingOrExecuting = AtomicBoolean(false)
    private val conversationHistory = mutableListOf<Pair<String, String>>()

    override fun onCreate() {
        super.onCreate()
        database = JarvisDatabase.getInstance(applicationContext)
        smartHomeRepository = SmartHomeRepository(database.jarvisDao())
        preferencesRepository = JarvisPreferencesRepository(applicationContext)
        mobileController = MobileActionController(applicationContext)
        aiEngine = JarvisAiEngine()
        worldRepository = WorldKnowledgeRepository()
        voiceEngine = JarvisVoiceEngine(applicationContext, serviceScope)

        serviceScope.launch {
            smartHomeRepository.ensureSeeded()
        }
        serviceScope.launch {
            preferencesRepository.settingsFlow.collect { s ->
                currentSettings = s
                voiceEngine.updateSettings(s)
            }
        }
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                serviceScope.launch {
                    preferencesRepository.setWakeWordEnabled(false)
                }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE_MIC -> {
                isPausedForForeground.set(true)
                monitorJob?.cancel()
                _wakePhase.value = BackgroundWakePhase.ARMED
                _liveStatusHint.value = ""
                return START_STICKY
            }
            ACTION_RESUME_MIC -> {
                isPausedForForeground.set(false)
                if (_isRunning.value) {
                    startHardwareWakeLoop(announceReady = false)
                }
                return START_STICKY
            }
        }

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            Log.e(TAG, "Cannot start background wake service without RECORD_AUDIO permission")
            _isRunning.value = false
            _wakePhase.value = BackgroundWakePhase.OFF
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val notification = buildNotification("Say \"Jarvis\" anytime, Boss — active over all apps")
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            val wasAlreadyRunning = _isRunning.value
            _isRunning.value = true
            isPausedForForeground.set(false)
            startHardwareWakeLoop(announceReady = !wasAlreadyRunning)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to promote JarvisBackgroundService to foreground", e)
            _isRunning.value = false
            _wakePhase.value = BackgroundWakePhase.OFF
            stopSelf()
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    private fun startHardwareWakeLoop(announceReady: Boolean) {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch(Dispatchers.IO) {
            if (announceReady && currentSettings.autoSpeak) {
                delay(350L) // Give TTS engine a brief moment to bind cleanly
                setPhase(BackgroundWakePhase.SPEAKING, "JARVIS WAKE READY")
                val useTamil = currentSettings.languageMode == LanguageMode.TAMIL_IN
                val readyMsg = if (useTamil) {
                    "ஜார்விஸ் தயார், பாஸ். எப்போது வேண்டுமானாலும் ஜார்விஸ் என்று பேசுங்கள்."
                } else {
                    "Jarvis wake mode active, Boss. Say Jarvis anytime to talk."
                }
                speakAndAwait(readyMsg, if (useTamil) "ta-IN" else "en-IN", playChime = true)
            }

            while (isActive && _isRunning.value) {
                if (isPausedForForeground.get() || isBusySpeakingOrExecuting.get()) {
                    delay(180L)
                    continue
                }

                setPhase(BackgroundWakePhase.ARMED, "WAKE ARMED • SAY \"JARVIS\"")
                updateNotification("Say \"Jarvis\" anytime, Boss — active over all apps")

                val capturedWav = captureNextSpokenPhrase(
                    requireSpeechWaitMs = Long.MAX_VALUE,
                    maxPhraseMs = 4_800L,
                    silenceStopMs = 700L,
                    minSpeechMs = 280L
                ) ?: continue

                if (isPausedForForeground.get()) continue

                isBusySpeakingOrExecuting.set(true)
                try {
                    setPhase(BackgroundWakePhase.DECODING, "CHECKING WAKE WORD…")
                    updateNotification("Listening for \"Jarvis\"…")
                    val transcript = try {
                        aiEngine.transcribeAudioCommand(capturedWav, currentSettings.languageMode)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Background wake transcription error: ${e.message}")
                        setPhase(BackgroundWakePhase.ARMED, "NETWORK RETRY • SAY \"JARVIS\"")
                        delay(500L)
                        ""
                    }

                    Log.d(TAG, "Background wake heard: '$transcript'")

                    if (transcript.isNotBlank() && containsWakeWord(transcript)) {
                        val trailing = extractCommandAfterWakeWord(transcript)
                        runAlexaConversationSession(initialCommand = trailing)
                    } else if (transcript.isNotBlank()) {
                        // Show brief feedback on HUD so Boss knows mic heard audio but strictly waited for "Jarvis"
                        setPhase(BackgroundWakePhase.ARMED, "IGNORED NON-WAKE • SAY \"JARVIS\"")
                        delay(650L)
                    }
                } finally {
                    isBusySpeakingOrExecuting.set(false)
                    setPhase(BackgroundWakePhase.ARMED, "WAKE ARMED • SAY \"JARVIS\"")
                    updateNotification("Say \"Jarvis\" anytime, Boss — active over all apps")
                }
            }
        }
    }

    /**
     * Alexa-style hands-free multi-turn conversation session triggered strictly after "Jarvis" wake word.
     * Supports immediate inline command ("Jarvis how are you"), wake-only prompt ("Jarvis" -> "Yes Boss, listening"),
     * and continuous follow-up turns (6.5s window after each reply) until Boss stops speaking or says goodbye.
     */
    private suspend fun runAlexaConversationSession(initialCommand: String) {
        val useTamil = currentSettings.languageMode == LanguageMode.TAMIL_IN
        val ackLang = if (useTamil) "ta-IN" else "en-IN"
        voiceEngine.playRoboticSfx(RoboticSfxType.ACTIVATE)
        delay(220L)

        var pendingCommand: String? = initialCommand.takeIf { it.isNotBlank() }

        // If Boss only said "Jarvis", respond warmly right away and listen for their first message
        if (pendingCommand == null) {
            val wakeReply = if (useTamil) {
                "சொல்லுங்கள் பாஸ், கேட்கிறேன்."
            } else {
                "Yes Boss, I'm listening."
            }
            setPhase(BackgroundWakePhase.SPEAKING, "YES BOSS • LISTENING…")
            updateNotification("Yes Boss, listening…")
            _backgroundEvents.tryEmit(
                BackgroundHudUpdate(
                    userTranscript = "Jarvis",
                    jarvisReply = wakeReply,
                    languageCode = ackLang,
                    actionBadge = "WAKE DETECTED • CONVERSATION OPEN",
                    succeeded = true
                )
            )
            speakAndAwait(wakeReply, ackLang, playChime = false)

            pendingCommand = listenForConversationTurn(
                waitTimeoutMs = 7_500L,
                hudPrompt = "CONVERSATION OPEN • SPEAK TO JARVIS"
            )
            if (pendingCommand.isNullOrBlank()) {
                val standbyNote = if (useTamil) {
                    "சரி பாஸ், தேவைப்படும்போது ஜார்விஸ் என்று அழையுங்கள்."
                } else {
                    "Standing by, Boss. Call Jarvis anytime."
                }
                setPhase(BackgroundWakePhase.SPEAKING, "STANDING BY")
                speakAndAwait(standbyNote, ackLang, playChime = false)
                return
            }
        }

        // Multi-turn Alexa conversation loop (up to 8 turns per wake session)
        var turnCount = 0
        var activeCommand = pendingCommand
        while (serviceScope.isActive && _isRunning.value && !isPausedForForeground.get() && !activeCommand.isNullOrBlank() && turnCount < 8) {
            turnCount++
            val cleanedCmd = extractCommandAfterWakeWord(activeCommand).ifBlank { activeCommand }.trim()

            if (isConversationExitPhrase(cleanedCmd)) {
                val byeReply = if (useTamil || cleanedCmd.any { it in '\u0B80'..'\u0BFF' }) {
                    "மகிழ்ச்சி பாஸ். எப்போது வேண்டுமானாலும் ஜார்விஸ் என்று அழையுங்கள்."
                } else {
                    "You're welcome, Boss. Say Jarvis anytime you need me."
                }
                val byeLang = if (useTamil || cleanedCmd.any { it in '\u0B80'..'\u0BFF' }) "ta-IN" else "en-IN"
                recordAndSpeak(cleanedCmd, byeReply, byeLang, "CONVERSATION_END", "Conversation Ended", true)
                break
            }

            val shouldKeepConversing = handleBackgroundCommand(cleanedCmd)
            if (!shouldKeepConversing || isPausedForForeground.get() || !_isRunning.value) {
                break
            }

            // Alexa Follow-Up Mode: keep mic open for 6.5s so Boss can reply naturally without saying "Jarvis" again
            voiceEngine.playRoboticSfx(RoboticSfxType.ACTIVATE)
            delay(240L)
            activeCommand = listenForConversationTurn(
                waitTimeoutMs = 6_500L,
                hudPrompt = "CONVERSATION ACTIVE • SPEAK TO REPLY"
            )
        }
    }

    private suspend fun listenForConversationTurn(
        waitTimeoutMs: Long,
        hudPrompt: String
    ): String? {
        setPhase(BackgroundWakePhase.CONVERSATION_LISTENING, hudPrompt)
        updateNotification("Listening to Boss…")
        val followUpWav = captureNextSpokenPhrase(
            requireSpeechWaitMs = waitTimeoutMs,
            maxPhraseMs = 7_500L,
            silenceStopMs = 1_100L,
            minSpeechMs = 300L
        ) ?: return null

        if (isPausedForForeground.get()) return null

        setPhase(BackgroundWakePhase.THINKING, "UNDERSTANDING BOSS…")
        updateNotification("Processing Boss message…")
        return try {
            aiEngine.transcribeAudioCommand(followUpWav, currentSettings.languageMode)
                .trim()
                .takeIf { it.isNotBlank() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Follow-up transcription error: ${e.message}")
            null
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun captureNextSpokenPhrase(
        requireSpeechWaitMs: Long,
        maxPhraseMs: Long,
        silenceStopMs: Long,
        minSpeechMs: Long
    ): ByteArray? {
        val excludedSources = mutableSetOf<Int>()
        var handle = JarvisAudioHardware.openBestMicrophone(excludedSources) ?: run {
            delay(800L)
            return null
        }

        val preRollChunks = ArrayDeque<ByteArray>()
        val maxPreRollChunks = 7 // ~0.45s pre-roll so first syllable of "Jarvis" is never clipped
        val pcmOut = ByteArrayOutputStream()
        val readBuf = ShortArray(1024)

        var activeSampleRate = handle.sampleRateHz
        var speechActive = false
        var waitedMs = 0L
        var speechElapsedMs = 0L
        var silenceMs = 0L
        var voiceBurstMs = 0L
        var noiseFloor = 42.0
        var warmupFrames = 0
        var calibrationFrames = 0
        var maxPeakAbs = 0
        var zeroCheckMs = 0L

        isHardwareMicHeld.set(true)
        try {
            handle.recorder.startRecording()
            if (handle.recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                return null
            }

            while (serviceScope.isActive && _isRunning.value && !isPausedForForeground.get()) {
                val currentHandle = handle ?: break
                val readCount = currentHandle.recorder.read(readBuf, 0, readBuf.size)
                if (readCount <= 0) {
                    delay(20L)
                    continue
                }

                val chunkMs = (readCount * 1000L) / currentHandle.sampleRateHz
                val (rms, chunkPeak) = JarvisAudioHardware.computeRmsAndPeak(readBuf, readCount)
                if (chunkPeak > maxPeakAbs) maxPeakAbs = chunkPeak

                // Auto-switch AudioSource if this source delivers pure digital zeros
                if (maxPeakAbs == 0) {
                    zeroCheckMs += chunkMs
                    if (zeroCheckMs >= 450L) {
                        excludedSources.add(currentHandle.audioSource)
                        val fallbackHandle = JarvisAudioHardware.openBestMicrophone(excludedSources)
                        if (fallbackHandle != null) {
                            Log.w(TAG, "BG AudioSource ${currentHandle.audioSource} produced silence; switching to ${fallbackHandle.audioSource}")
                            JarvisAudioHardware.safeRelease(currentHandle.recorder)
                            handle = fallbackHandle
                            activeSampleRate = fallbackHandle.sampleRateHz
                            preRollChunks.clear()
                            zeroCheckMs = 0L
                            warmupFrames = 0
                            calibrationFrames = 0
                            fallbackHandle.recorder.startRecording()
                            continue
                        }
                    }
                }

                val byteChunk = JarvisAudioHardware.shortsToLittleEndianBytes(readBuf, readCount)
                _bgAudioLevel.value = ((rms - 10.0) / 1200.0).toFloat().coerceIn(0f, 1f)

                // Adaptive noise floor calibration after skipping initial warmup frames
                if (warmupFrames < 2) {
                    warmupFrames++
                } else if (!speechActive && calibrationFrames < 3) {
                    val clamped = rms.coerceIn(10.0, 140.0)
                    noiseFloor = if (calibrationFrames == 0) clamped
                    else (noiseFloor * 0.6 + clamped * 0.4)
                    calibrationFrames++
                }

                val startThreshold = maxOf(50.0, (noiseFloor * 1.70 + 22.0).coerceAtMost(360.0))
                val keepThreshold = maxOf(38.0, (noiseFloor * 1.35 + 15.0).coerceAtMost(260.0))

                if (!speechActive) {
                    preRollChunks.addLast(byteChunk)
                    if (preRollChunks.size > maxPreRollChunks) {
                        preRollChunks.removeFirst()
                    }
                    waitedMs += chunkMs
                    if (rms > startThreshold) {
                        voiceBurstMs += chunkMs
                        if (voiceBurstMs >= 80L) {
                            speechActive = true
                            preRollChunks.forEach { pcmOut.write(it) }
                            preRollChunks.clear()
                            speechElapsedMs = voiceBurstMs
                            silenceMs = 0L
                        }
                    } else {
                        voiceBurstMs = 0L
                        noiseFloor = (noiseFloor * 0.94 + rms.coerceIn(10.0, 140.0) * 0.06)
                    }
                    if (waitedMs >= requireSpeechWaitMs) {
                        return null
                    }
                } else {
                    pcmOut.write(byteChunk)
                    speechElapsedMs += chunkMs
                    if (rms > keepThreshold) {
                        silenceMs = 0L
                    } else {
                        silenceMs += chunkMs
                        if (silenceMs >= silenceStopMs && speechElapsedMs >= minSpeechMs) {
                            break
                        }
                    }
                    if (speechElapsedMs >= maxPhraseMs) {
                        break
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Background AudioRecord loop interrupted: ${e.message}")
            return null
        } finally {
            JarvisAudioHardware.safeRelease(handle?.recorder)
            isHardwareMicHeld.set(false)
            _bgAudioLevel.value = 0f
        }

        val pcmBytes = pcmOut.toByteArray()
        val minBytes = (activeSampleRate * 2 * 0.25).toInt()
        if (!speechActive || pcmBytes.size < minBytes || maxPeakAbs < 5) return null
        return JarvisAudioHardware.normalizeAndEncodeWav(pcmBytes, activeSampleRate)
    }

    /**
     * Executes the spoken command or holds natural AI conversation.
     * Returns true if Jarvis should keep the Alexa-style follow-up window open for another turn.
     */
    private suspend fun handleBackgroundCommand(command: String): Boolean {
        setPhase(BackgroundWakePhase.THINKING, "THINKING…")
        updateNotification("Processing: ${command.take(36)}")
        val devices = smartHomeRepository.getDevicesSnapshot()
        val routines = smartHomeRepository.getRoutinesSnapshot()

        // 1. Instant direct Android / Smart Home execution
        val direct = LocalCommandRouter.parseDirectDeviceCommand(
            rawInput = command,
            languageMode = currentSettings.languageMode,
            devices = devices,
            routines = routines
        )
        if (direct != null) {
            val exec = executeDecision(direct)
            val reply = exec.spokenOverride ?: if (exec.succeeded) direct.replyText else "Boss, ${exec.summary}"
            appendConversationMemory(command, reply)
            recordAndSpeak(
                userText = command,
                replyText = reply,
                langCode = direct.spokenLanguage,
                intentName = direct.intentType.name,
                summary = exec.summary,
                succeeded = exec.succeeded,
                launchIntent = exec.launchIntent
            )
            // Keep conversation open after status/math/smart home replies; release cleanly if launching another app/dialer
            return direct.intentType in setOf(
                JarvisIntentType.CHAT_RESPONSE,
                JarvisIntentType.DEVICE_STATUS,
                JarvisIntentType.CONTROL_SMART_DEVICE,
                JarvisIntentType.CONTROL_ALL_DEVICES,
                JarvisIntentType.RUN_ROUTINE,
                JarvisIntentType.TOGGLE_FLASHLIGHT,
                JarvisIntentType.ADJUST_VOLUME
            )
        }

        // 2. Firebase AI Logic (Gemini) for rich Alexa-style conversation & complex commands
        try {
            val decision = aiEngine.interpretCommand(
                userInput = command,
                languageMode = currentSettings.languageMode,
                devices = devices,
                routines = routines,
                recentContext = conversationHistory.toList()
            )
            val exec = executeDecision(decision)
            val reply = exec.spokenOverride ?: if (exec.succeeded) decision.replyText else "Boss, ${exec.summary}"
            appendConversationMemory(command, reply)
            recordAndSpeak(
                userText = command,
                replyText = reply,
                langCode = decision.spokenLanguage,
                intentName = decision.intentType.name,
                summary = exec.summary,
                succeeded = exec.succeeded,
                launchIntent = exec.launchIntent
            )
            return decision.intentType == JarvisIntentType.CHAT_RESPONSE ||
                decision.intentType == JarvisIntentType.DEVICE_STATUS ||
                decision.intentType == JarvisIntentType.CONTROL_SMART_DEVICE ||
                decision.intentType == JarvisIntentType.CONTROL_ALL_DEVICES ||
                decision.intentType == JarvisIntentType.RUN_ROUTINE
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val preferTamil = currentSettings.languageMode == LanguageMode.TAMIL_IN ||
                command.any { it in '\u0B80'..'\u0BFF' }
            val wiki = worldRepository.fetchLiveEncyclopedia(command, preferTamil)
            if (wiki != null) {
                val reply = if (wiki.languageCode.startsWith("ta")) "பாஸ், ${wiki.summary}" else "Boss, ${wiki.summary}"
                appendConversationMemory(command, reply)
                recordAndSpeak(command, reply, wiki.languageCode, "WORLD_INTEL", "World Intel: ${wiki.title}", true)
                return true
            } else {
                val errReply = if (preferTamil) {
                    "பாஸ், உங்கள் குரலை கேட்டேன், ஆனால் தற்போது ஏஐ சேவையகம் பிஸியாக உள்ளது. மீண்டும் முயற்சிக்கவும்."
                } else {
                    "Boss, I heard you clearly, but AI servers are momentarily busy. Please say that again."
                }
                recordAndSpeak(command, errReply, if (preferTamil) "ta-IN" else "en-IN", "BG_ERROR", "AI Busy", false)
                return true
            }
        }
    }

    private fun appendConversationMemory(userText: String, jarvisReply: String) {
        conversationHistory.add(userText to jarvisReply)
        while (conversationHistory.size > 8) {
            conversationHistory.removeAt(0)
        }
    }

    private suspend fun recordAndSpeak(
        userText: String,
        replyText: String,
        langCode: String,
        intentName: String,
        summary: String,
        succeeded: Boolean,
        launchIntent: Intent? = null
    ) {
        smartHomeRepository.logCommand(
            CommandLogEntity(
                userText = "[VOICE] $userText",
                jarvisReply = replyText,
                spokenLanguage = langCode,
                intentType = intentName,
                actionSummary = summary,
                succeeded = succeeded
            )
        )
        _backgroundEvents.tryEmit(
            BackgroundHudUpdate(
                userTranscript = userText,
                jarvisReply = replyText,
                languageCode = langCode,
                actionBadge = "WAKE • ${summary.uppercase()}",
                succeeded = succeeded
            )
        )
        updateNotification("Jarvis: ${replyText.take(58)}", launchIntent)
        if (currentSettings.autoSpeak) {
            setPhase(BackgroundWakePhase.SPEAKING, "JARVIS SPEAKING…")
            speakAndAwait(replyText, langCode, playChime = false)
        }
    }

    private suspend fun speakAndAwait(text: String, langCode: String, playChime: Boolean) {
        // Hard safety timeout so TTS can NEVER deadlock the wake-word communication loop
        withTimeoutOrNull(14_000L) {
            suspendCancellableCoroutine<Unit> { cont ->
                voiceEngine.speakRobotic(text, langCode, playChime) {
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
        delay(240L)
    }

    private fun setPhase(phase: BackgroundWakePhase, hint: String) {
        _wakePhase.value = phase
        _liveStatusHint.value = hint
    }

    private suspend fun executeDecision(decision: JarvisCommandDecision): ActionExecutionResult {
        return when (decision.intentType) {
            JarvisIntentType.MAKE_CALL -> mobileController.dialPhone(decision.target)
            JarvisIntentType.SEND_SMS -> mobileController.composeSms(decision.target, decision.message)
            JarvisIntentType.OPEN_WHATSAPP -> mobileController.openWhatsApp(decision.target, decision.message)
            JarvisIntentType.OPEN_YOUTUBE -> mobileController.openYouTube(decision.target)
            JarvisIntentType.OPEN_INSTAGRAM -> mobileController.openInstagram(decision.target)
            JarvisIntentType.OPEN_APP -> {
                if (decision.target.startsWith("maps:")) {
                    mobileController.openMaps(decision.target.removePrefix("maps:"))
                } else {
                    mobileController.openAppByName(decision.target)
                }
            }
            JarvisIntentType.TOGGLE_FLASHLIGHT -> {
                val desired = when (decision.deviceState.uppercase()) {
                    "ON" -> true
                    "OFF" -> false
                    else -> null
                }
                mobileController.toggleFlashlight(desired)
            }
            JarvisIntentType.ADJUST_VOLUME -> mobileController.adjustVolume(decision.target)
            JarvisIntentType.SET_ALARM -> mobileController.setAlarm(decision.target, decision.message)
            JarvisIntentType.SET_TIMER -> mobileController.setTimer(decision.target, decision.message)
            JarvisIntentType.WEB_SEARCH -> mobileController.searchWeb(decision.target)
            JarvisIntentType.DEVICE_STATUS -> mobileController.buildDeviceStatusReport(
                query = decision.target,
                isTamil = decision.spokenLanguage.startsWith("ta")
            )
            JarvisIntentType.OPEN_SETTINGS -> mobileController.openSettings(decision.target)
            JarvisIntentType.CONTROL_SMART_DEVICE -> smartHomeRepository.controlDeviceByName(
                queryName = decision.deviceName.ifBlank { decision.target },
                desiredState = decision.deviceState,
                desiredLevel = decision.deviceLevel
            )
            JarvisIntentType.CONTROL_ALL_DEVICES -> {
                val turnOn = decision.deviceState.uppercase() != "OFF"
                smartHomeRepository.controlRoomDevices(decision.roomFilter, turnOn)
            }
            JarvisIntentType.RUN_ROUTINE -> smartHomeRepository.executeRoutineByName(
                decision.routineName.ifBlank { decision.target }
            )
            JarvisIntentType.CHAT_RESPONSE -> ActionExecutionResult(
                succeeded = true,
                summary = decision.actionSummary.ifBlank { "Jarvis Conversation" }
            )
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

    private fun isConversationExitPhrase(text: String): Boolean {
        val lower = text.lowercase().trim()
        return Regex("^(?:thank\\s+you|thanks|ok\\s+thanks|okay\\s+thanks|bye|goodbye|bye\\s+jarvis|stop|cancel|never\\s+mind|that'?s\\s+all|nothing|go\\s+to\\s+sleep|standby)[.!\\s]*$")
            .matches(lower) ||
            text.trim() in setOf("நன்றி", "போதும்", "நிறுத்து", "பை")
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "J.A.R.V.I.S. Background Wake",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Jarvis wake word & Alexa-style conversation active while you use other apps"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(statusText: String, launchIntent: Intent? = null): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val speakIntent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_TRIGGER_VOICE
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val speakPending = PendingIntent.getActivity(
            this,
            1,
            speakIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, JarvisBackgroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("J.A.R.V.I.S. // WAKE ARMED")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, "SPEAK NOW", speakPending)

        if (launchIntent != null) {
            val actionPending = PendingIntent.getActivity(
                this,
                3,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "OPEN APP", actionPending)
        }

        return builder
            .addAction(0, "STOP", stopPending)
            .build()
    }

    private fun updateNotification(statusText: String, launchIntent: Intent? = null) {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.notify(NOTIFICATION_ID, buildNotification(statusText, launchIntent))
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        _isRunning.value = false
        _wakePhase.value = BackgroundWakePhase.OFF
        _liveStatusHint.value = ""
        _bgAudioLevel.value = 0f
        monitorJob?.cancel()
        voiceEngine.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.example.jarvis.ACTION_BG_START"
        const val ACTION_STOP = "com.example.jarvis.ACTION_BG_STOP"
        const val ACTION_PAUSE_MIC = "com.example.jarvis.ACTION_BG_PAUSE_MIC"
        const val ACTION_RESUME_MIC = "com.example.jarvis.ACTION_BG_RESUME_MIC"

        private val isPausedForForeground = AtomicBoolean(false)
        private val isHardwareMicHeld = AtomicBoolean(false)

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _wakePhase = MutableStateFlow(BackgroundWakePhase.OFF)
        val wakePhase: StateFlow<BackgroundWakePhase> = _wakePhase.asStateFlow()

        private val _liveStatusHint = MutableStateFlow("")
        val liveStatusHint: StateFlow<String> = _liveStatusHint.asStateFlow()

        private val _bgAudioLevel = MutableStateFlow(0f)
        val bgAudioLevel: StateFlow<Float> = _bgAudioLevel.asStateFlow()

        private val _backgroundEvents = MutableSharedFlow<BackgroundHudUpdate>(extraBufferCapacity = 8)
        val backgroundEvents: SharedFlow<BackgroundHudUpdate> = _backgroundEvents.asSharedFlow()

        fun start(context: Context) {
            val intent = Intent(context.applicationContext, JarvisBackgroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context.applicationContext, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context.applicationContext, JarvisBackgroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.applicationContext.stopService(intent)
            _isRunning.value = false
            _wakePhase.value = BackgroundWakePhase.OFF
            _liveStatusHint.value = ""
        }

        fun pauseForForegroundCapture(context: Context) {
            isPausedForForeground.set(true)
            if (_isRunning.value) {
                val intent = Intent(context.applicationContext, JarvisBackgroundService::class.java).apply {
                    action = ACTION_PAUSE_MIC
                }
                context.applicationContext.startService(intent)
            }
        }

        suspend fun awaitMicReleased(timeoutMs: Long = 1_200L) {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (isHardwareMicHeld.get() && System.currentTimeMillis() < deadline) {
                delay(40L)
            }
        }

        fun resumeAfterForegroundCapture(context: Context) {
            isPausedForForeground.set(false)
            if (_isRunning.value) {
                val intent = Intent(context.applicationContext, JarvisBackgroundService::class.java).apply {
                    action = ACTION_RESUME_MIC
                }
                context.applicationContext.startService(intent)
            }
        }
    }
}
