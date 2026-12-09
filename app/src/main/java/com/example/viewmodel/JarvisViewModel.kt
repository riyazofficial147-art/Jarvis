package com.example.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.JarvisAiEngine
import com.example.ai.JarvisCommandDecision
import com.example.ai.JarvisIntentType
import com.example.control.ActionExecutionResult
import com.example.control.DeviceTelemetry
import com.example.control.LocalCommandRouter
import com.example.control.MobileActionController
import com.example.control.SmartHomeRepository
import com.example.data.local.AutomationRoutineEntity
import com.example.data.local.CommandLogEntity
import com.example.data.local.JarvisDatabase
import com.example.data.local.JarvisPreferencesRepository
import com.example.data.local.JarvisSettings
import com.example.data.local.LanguageMode
import com.example.data.local.RoboticVoiceProfile
import com.example.data.local.SmartDeviceEntity
import com.example.data.remote.WorldDossier
import com.example.data.remote.WorldKnowledgeRepository
import com.example.service.BackgroundWakePhase
import com.example.service.JarvisBackgroundService
import com.example.voice.JarvisVoiceEngine
import com.example.voice.RoboticSfxType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val TAG = "JarvisViewModel"

enum class ReactorState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    ERROR
}

data class HudUiState(
    val reactorState: ReactorState = ReactorState.IDLE,
    val lastUserTranscript: String = "",
    val lastJarvisReply: String = "J.A.R.V.I.S. Mark VII online, Boss. Say \"Jarvis\" or tap the Arc Reactor for English and தமிழ் commands.",
    val lastReplyLanguage: String = "en-IN",
    val lastActionBadge: String = "SYSTEMS NOMINAL • BOSS",
    val lastActionSucceeded: Boolean = true,
    val errorBanner: String? = null,
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    val selectedRoomFilter: String = "All"
)

data class WorldIntelUiState(
    val activeQuery: String = "",
    val isLoading: Boolean = false,
    val dossier: WorldDossier? = null,
    val errorMessage: String? = null
)

data class VisionUiState(
    val selectedBitmap: android.graphics.Bitmap? = null,
    val isScanning: Boolean = false,
    val result: JarvisAiEngine.VisionAnalysisResult? = null,
    val errorMessage: String? = null
)

data class TranslatorUiState(
    val isTranslating: Boolean = false,
    val result: JarvisAiEngine.TranslationResult? = null,
    val errorMessage: String? = null
)

class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val database = JarvisDatabase.getInstance(application)
    private val smartHomeRepository = SmartHomeRepository(database.jarvisDao())
    private val preferencesRepository = JarvisPreferencesRepository(application)
    private val mobileController = MobileActionController(application)
    private val aiEngine = JarvisAiEngine()
    private val worldRepository = WorldKnowledgeRepository()
    private val voiceEngine = JarvisVoiceEngine(application, viewModelScope)

    private val recentConversation = mutableListOf<Pair<String, String>>()
    private var activeVoiceJob: kotlinx.coroutines.Job? = null

    private val _hudState = MutableStateFlow(HudUiState())
    val hudState: StateFlow<HudUiState> = _hudState.asStateFlow()

    private val _worldIntelState = MutableStateFlow(WorldIntelUiState())
    val worldIntelState: StateFlow<WorldIntelUiState> = _worldIntelState.asStateFlow()

    private val _visionState = MutableStateFlow(VisionUiState())
    val visionState: StateFlow<VisionUiState> = _visionState.asStateFlow()

    private val _translatorState = MutableStateFlow(TranslatorUiState())
    val translatorState: StateFlow<TranslatorUiState> = _translatorState.asStateFlow()

    val settings: StateFlow<JarvisSettings> = preferencesRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = JarvisSettings()
        )

    val smartDevices: StateFlow<List<SmartDeviceEntity>> = smartHomeRepository.devicesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val routines: StateFlow<List<AutomationRoutineEntity>> = smartHomeRepository.routinesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val commandLogs: StateFlow<List<CommandLogEntity>> = smartHomeRepository.commandLogsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val isListening: StateFlow<Boolean> = combine(
        voiceEngine.isListening,
        JarvisBackgroundService.wakePhase
    ) { fg, phase -> fg || phase == BackgroundWakePhase.CONVERSATION_LISTENING }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = false
        )
    val isWakeWordArmed: StateFlow<Boolean> = JarvisBackgroundService.isRunning
    val isSpeaking: StateFlow<Boolean> = combine(
        voiceEngine.isSpeaking,
        JarvisBackgroundService.wakePhase
    ) { fg, phase -> fg || phase == BackgroundWakePhase.SPEAKING }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = false
        )
    val partialTranscript: StateFlow<String> = combine(
        voiceEngine.partialTranscript,
        JarvisBackgroundService.liveStatusHint
    ) { fg, bg -> fg.ifBlank { bg } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ""
        )
    val audioLevel: StateFlow<Float> = combine(
        voiceEngine.audioLevel,
        JarvisBackgroundService.bgAudioLevel
    ) { fg, bg -> maxOf(fg, bg) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = 0f
        )
    val ttsLanguagesStatus: StateFlow<String> = voiceEngine.ttsAvailableLanguages

    init {
        voiceEngine.onTtsReadyCallback = {
            if (settings.value.autoSpeak) {
                val useTamil = settings.value.languageMode == LanguageMode.TAMIL_IN
                val greeting = if (useTamil) {
                    "வணக்கம் பாஸ். ஜார்விஸ் தயாராக உள்ளேன்."
                } else {
                    "Jarvis Mark 7 online, Boss. Ready for your command."
                }
                voiceEngine.speakRobotic(
                    text = greeting,
                    languageCode = if (useTamil) "ta-IN" else "en-IN",
                    playChime = true
                )
            }
        }

        viewModelScope.launch {
            smartHomeRepository.ensureSeeded()
        }

        viewModelScope.launch {
            preferencesRepository.settingsFlow.collect { newSettings ->
                voiceEngine.updateSettings(newSettings)
            }
        }

        viewModelScope.launch {
            voiceEngine.isListening.collect { listening ->
                if (listening) {
                    _hudState.update { it.copy(reactorState = ReactorState.LISTENING, errorBanner = null) }
                } else if (_hudState.value.reactorState == ReactorState.LISTENING) {
                    _hudState.update { it.copy(reactorState = ReactorState.IDLE) }
                }
            }
        }

        viewModelScope.launch {
            voiceEngine.isSpeaking.collect { speaking ->
                if (speaking) {
                    _hudState.update { it.copy(reactorState = ReactorState.SPEAKING) }
                } else if (_hudState.value.reactorState == ReactorState.SPEAKING) {
                    _hudState.update { it.copy(reactorState = ReactorState.IDLE) }
                }
            }
        }

        viewModelScope.launch {
            JarvisBackgroundService.wakePhase.collect { phase ->
                if (!voiceEngine.isListening.value && !voiceEngine.isSpeaking.value) {
                    val mapped = when (phase) {
                        BackgroundWakePhase.CONVERSATION_LISTENING -> ReactorState.LISTENING
                        BackgroundWakePhase.DECODING, BackgroundWakePhase.THINKING -> ReactorState.THINKING
                        BackgroundWakePhase.SPEAKING -> ReactorState.SPEAKING
                        BackgroundWakePhase.ARMED, BackgroundWakePhase.OFF -> ReactorState.IDLE
                    }
                    _hudState.update { state ->
                        if (state.reactorState == ReactorState.ERROR && mapped == ReactorState.IDLE) state
                        else state.copy(reactorState = mapped)
                    }
                }
            }
        }

        viewModelScope.launch {
            JarvisBackgroundService.backgroundEvents.collect { evt ->
                _hudState.update {
                    it.copy(
                        lastUserTranscript = evt.userTranscript,
                        lastJarvisReply = evt.jarvisReply,
                        lastReplyLanguage = evt.languageCode,
                        lastActionBadge = evt.actionBadge,
                        lastActionSucceeded = evt.succeeded,
                        errorBanner = null
                    )
                }
                refreshTelemetry()
            }
        }

        viewModelScope.launch {
            while (isActive) {
                refreshTelemetry()
                delay(15_000L)
            }
        }
    }

    fun refreshTelemetry() {
        val latest = mobileController.readTelemetry()
        _hudState.update { it.copy(telemetry = latest) }
    }

    fun setWakeWordMode(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setWakeWordEnabled(enabled)
        }
        val appContext = getApplication<Application>()
        if (enabled) {
            voiceEngine.stopSpeaking()
            val useTamil = settings.value.languageMode == LanguageMode.TAMIL_IN
            val msg = if (useTamil) {
                "ஜார்விஸ் பின்னணி வேக் வர்ட் தயார், பாஸ். எப்போது வேண்டுமானாலும் ஜார்விஸ் என்று பேசுங்கள்."
            } else {
                "Jarvis wake mode active, Boss. Say \"Jarvis\" anytime to start a hands-free conversation, even over other apps."
            }
            _hudState.update {
                it.copy(
                    lastActionBadge = "BG WAKE: 'JARVIS' ARMED",
                    lastJarvisReply = msg,
                    lastReplyLanguage = if (useTamil) "ta-IN" else "en-IN",
                    errorBanner = null
                )
            }
            try {
                // JarvisBackgroundService itself announces readiness cleanly before opening the mic (no race condition)
                JarvisBackgroundService.start(appContext)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start background wake service", e)
                _hudState.update {
                    it.copy(errorBanner = "Could not start background wake mode: ${e.localizedMessage}")
                }
            }
        } else {
            JarvisBackgroundService.stop(appContext)
            _hudState.update { it.copy(lastActionBadge = "BG WAKE STANDBY OFF") }
        }
    }

    private fun resumeWakeWordIfEnabled() {
        val appContext = getApplication<Application>()
        if (JarvisBackgroundService.isRunning.value) {
            JarvisBackgroundService.resumeAfterForegroundCapture(appContext)
        }
    }

    fun showMicError(message: String) {
        _hudState.update {
            it.copy(
                reactorState = ReactorState.IDLE,
                errorBanner = message
            )
        }
    }

    fun isForegroundMicListening(): Boolean = voiceEngine.isListening.value

    fun startVoiceListening() {
        activeVoiceJob?.cancel()
        activeVoiceJob = null
        voiceEngine.stopSpeaking()
        val appContext = getApplication<Application>()
        val bgWasRunning = JarvisBackgroundService.isRunning.value
        if (bgWasRunning) {
            JarvisBackgroundService.pauseForForegroundCapture(appContext)
        }
        _hudState.update { it.copy(errorBanner = null) }
        activeVoiceJob = viewModelScope.launch {
            if (bgWasRunning) {
                JarvisBackgroundService.awaitMicReleased(1_200L)
            }
            voiceEngine.startDirectMicCapture(
                onAudioCaptured = { wavBytes ->
                    transcribeAndExecuteVoice(wavBytes)
                },
                onNoAudioDetected = { msg ->
                    voiceEngine.playRoboticSfx(RoboticSfxType.ALERT)
                    _hudState.update {
                        it.copy(
                            reactorState = ReactorState.IDLE,
                            errorBanner = msg
                        )
                    }
                    resumeWakeWordIfEnabled()
                },
                onHardwareError = { errMsg ->
                    Log.w(TAG, "Direct mic hardware error: $errMsg")
                    voiceEngine.playRoboticSfx(RoboticSfxType.ALERT)
                    _hudState.update {
                        it.copy(
                            reactorState = ReactorState.IDLE,
                            errorBanner = errMsg
                        )
                    }
                    resumeWakeWordIfEnabled()
                }
            )
        }
    }

    private fun transcribeAndExecuteVoice(wavBytes: ByteArray) {
        _hudState.update {
            it.copy(
                reactorState = ReactorState.THINKING,
                lastActionBadge = "DECODING VOICE COMMAND…",
                errorBanner = null
            )
        }
        activeVoiceJob?.cancel()
        activeVoiceJob = viewModelScope.launch {
            try {
                val devicesSnapshot = smartHomeRepository.getDevicesSnapshot()
                val routinesSnapshot = smartHomeRepository.getRoutinesSnapshot()

                // Single-round-trip multimodal audio decode + command classification
                val voiceResult = aiEngine.interpretAudioCommand(
                    wavBytes = wavBytes,
                    languageMode = settings.value.languageMode,
                    devices = devicesSnapshot,
                    routines = routinesSnapshot,
                    recentContext = recentConversation.toList()
                )

                val rawTranscript = voiceResult.transcript.trim()
                if (rawTranscript.isBlank()) {
                    voiceEngine.playRoboticSfx(RoboticSfxType.ALERT)
                    _hudState.update {
                        it.copy(
                            reactorState = ReactorState.IDLE,
                            lastActionBadge = "NO SPEECH DETECTED",
                            errorBanner = "Could not catch clear speech, Boss. Speak closer to the mic and tap the core again."
                        )
                    }
                    resumeWakeWordIfEnabled()
                    return@launch
                }

                val cleaned = voiceEngine.stripWakeWordIfPresent(rawTranscript).trim()
                if (cleaned.isEmpty()) {
                    // User called "Jarvis" directly on core tap -> reply immediately and listen for their command!
                    val useTamil = settings.value.languageMode == LanguageMode.TAMIL_IN ||
                        rawTranscript.any { it in '\u0B80'..'\u0BFF' }
                    val greeting = if (useTamil) "சொல்லுங்கள் பாஸ், கேட்கிறேன்." else "Yes Boss, I'm listening."
                    val lang = if (useTamil) "ta-IN" else "en-IN"
                    _hudState.update {
                        it.copy(
                            reactorState = ReactorState.IDLE,
                            lastUserTranscript = rawTranscript,
                            lastJarvisReply = greeting,
                            lastReplyLanguage = lang,
                            lastActionBadge = "CONVERSATION OPEN",
                            lastActionSucceeded = true,
                            errorBanner = null
                        )
                    }
                    if (settings.value.autoSpeak) {
                        voiceEngine.speakRobotic(greeting, lang, playChime = true) {
                            startVoiceListening()
                        }
                    } else {
                        startVoiceListening()
                    }
                    return@launch
                }

                // Immediately show Boss the exact heard voice command on the HUD
                _hudState.update {
                    it.copy(
                        lastUserTranscript = cleaned,
                        lastActionBadge = "EXECUTING VOICE COMMAND…"
                    )
                }

                // Deterministic local router override guarantees explicit phone/app/smart-home voice commands
                // ALWAYS execute even if the LLM defaulted to CHAT_RESPONSE
                val directDecision = LocalCommandRouter.parseDirectDeviceCommand(
                    rawInput = cleaned,
                    languageMode = settings.value.languageMode,
                    devices = devicesSnapshot,
                    routines = routinesSnapshot
                )
                val finalDecision = directDecision ?: voiceResult.decision

                val execResult = executeDecision(finalDecision)
                refreshTelemetry()
                val finalReply = execResult.spokenOverride
                    ?: if (execResult.succeeded) {
                        finalDecision.replyText
                    } else {
                        "Boss, ${execResult.summary}"
                    }

                recentConversation.add(cleaned to finalReply)
                if (recentConversation.size > 10) recentConversation.removeAt(0)

                smartHomeRepository.logCommand(
                    CommandLogEntity(
                        userText = cleaned,
                        jarvisReply = finalReply,
                        spokenLanguage = finalDecision.spokenLanguage,
                        intentType = finalDecision.intentType.name,
                        actionSummary = execResult.summary,
                        succeeded = execResult.succeeded
                    )
                )

                _hudState.update {
                    it.copy(
                        reactorState = ReactorState.IDLE,
                        lastUserTranscript = cleaned,
                        lastJarvisReply = finalReply,
                        lastReplyLanguage = finalDecision.spokenLanguage,
                        lastActionBadge = execResult.summary.uppercase(),
                        lastActionSucceeded = execResult.succeeded,
                        errorBanner = null
                    )
                }

                if (settings.value.autoSpeak) {
                    voiceEngine.speakRobotic(
                        text = finalReply,
                        languageCode = finalDecision.spokenLanguage,
                        playChime = true
                    ) {
                        resumeWakeWordIfEnabled()
                    }
                } else {
                    voiceEngine.playRoboticSfx(
                        if (execResult.succeeded) RoboticSfxType.EXECUTE_OK else RoboticSfxType.ALERT
                    )
                    resumeWakeWordIfEnabled()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice command execution failed", e)
                voiceEngine.playRoboticSfx(RoboticSfxType.ALERT)
                val detail = e.localizedMessage?.take(110).orEmpty()
                _hudState.update {
                    it.copy(
                        reactorState = ReactorState.IDLE,
                        errorBanner = if (detail.isNotBlank()) {
                            "Voice decoder error: $detail"
                        } else {
                            "Jarvis voice decoder is momentarily busy, Boss. Please tap the mic and speak again."
                        }
                    )
                }
                resumeWakeWordIfEnabled()
            }
        }
    }

    fun stopVoiceListening() {
        voiceEngine.stopDirectMicCapture()
    }

    fun stopSpeaking() {
        voiceEngine.stopSpeaking()
        resumeWakeWordIfEnabled()
    }

    fun replayLastResponse() {
        val state = _hudState.value
        voiceEngine.speakRobotic(state.lastJarvisReply, state.lastReplyLanguage, playChime = false) {
            resumeWakeWordIfEnabled()
        }
    }

    fun retryLastCommand() {
        val lastCmd = _hudState.value.lastUserTranscript.trim()
        if (lastCmd.isNotEmpty()) {
            processUserCommand(lastCmd)
        } else {
            dismissError()
        }
    }

    fun dismissError() {
        _hudState.update {
            it.copy(
                errorBanner = null,
                reactorState = if (it.reactorState == ReactorState.ERROR) ReactorState.IDLE else it.reactorState
            )
        }
    }

    fun processUserCommand(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        voiceEngine.stopSpeaking()
        _hudState.update {
            it.copy(
                reactorState = ReactorState.THINKING,
                lastUserTranscript = trimmed,
                errorBanner = null
            )
        }

        viewModelScope.launch {
            val devicesSnapshot = smartHomeRepository.getDevicesSnapshot()
            val routinesSnapshot = smartHomeRepository.getRoutinesSnapshot()

            // 1. Instant execution for clear, direct Android OS & Room Smart Home commands
            val directDecision = LocalCommandRouter.parseDirectDeviceCommand(
                rawInput = trimmed,
                languageMode = settings.value.languageMode,
                devices = devicesSnapshot,
                routines = routinesSnapshot
            )
            if (directDecision != null) {
                val execResult = executeDecision(directDecision)
                refreshTelemetry()
                val finalReply = execResult.spokenOverride
                    ?: if (execResult.succeeded) {
                        directDecision.replyText
                    } else {
                        "Boss, ${execResult.summary}"
                    }

                recentConversation.add(trimmed to finalReply)
                if (recentConversation.size > 10) recentConversation.removeAt(0)

                smartHomeRepository.logCommand(
                    CommandLogEntity(
                        userText = trimmed,
                        jarvisReply = finalReply,
                        spokenLanguage = directDecision.spokenLanguage,
                        intentType = directDecision.intentType.name,
                        actionSummary = execResult.summary,
                        succeeded = execResult.succeeded
                    )
                )

                _hudState.update {
                    it.copy(
                        reactorState = ReactorState.IDLE,
                        lastJarvisReply = finalReply,
                        lastReplyLanguage = directDecision.spokenLanguage,
                        lastActionBadge = execResult.summary.uppercase(),
                        lastActionSucceeded = execResult.succeeded,
                        errorBanner = null
                    )
                }

                if (settings.value.autoSpeak) {
                    voiceEngine.speakRobotic(
                        text = finalReply,
                        languageCode = directDecision.spokenLanguage,
                        playChime = true
                    ) {
                        resumeWakeWordIfEnabled()
                    }
                } else {
                    voiceEngine.playRoboticSfx(
                        if (execResult.succeeded) RoboticSfxType.EXECUTE_OK else RoboticSfxType.ALERT
                    )
                    resumeWakeWordIfEnabled()
                }
                return@launch
            }

            // 2. Firebase AI Logic (Gemini) for complex natural language, reasoning, and open-ended requests
            try {
                val decision = aiEngine.interpretCommand(
                    userInput = trimmed,
                    languageMode = settings.value.languageMode,
                    devices = devicesSnapshot,
                    routines = routinesSnapshot,
                    recentContext = recentConversation.toList()
                )

                val execResult = executeDecision(decision)
                refreshTelemetry()
                val finalReply = execResult.spokenOverride
                    ?: if (execResult.succeeded) decision.replyText else "Boss, ${execResult.summary}"

                recentConversation.add(trimmed to finalReply)
                if (recentConversation.size > 10) {
                    recentConversation.removeAt(0)
                }

                smartHomeRepository.logCommand(
                    CommandLogEntity(
                        userText = trimmed,
                        jarvisReply = finalReply,
                        spokenLanguage = decision.spokenLanguage,
                        intentType = decision.intentType.name,
                        actionSummary = execResult.summary,
                        succeeded = execResult.succeeded
                    )
                )

                _hudState.update {
                    it.copy(
                        reactorState = ReactorState.IDLE,
                        lastJarvisReply = finalReply,
                        lastReplyLanguage = decision.spokenLanguage,
                        lastActionBadge = execResult.summary.uppercase(),
                        lastActionSucceeded = execResult.succeeded,
                        errorBanner = null
                    )
                }

                if (settings.value.autoSpeak) {
                    voiceEngine.speakRobotic(
                        text = finalReply,
                        languageCode = decision.spokenLanguage,
                        playChime = true
                    ) {
                        resumeWakeWordIfEnabled()
                    }
                } else {
                    voiceEngine.playRoboticSfx(RoboticSfxType.EXECUTE_OK)
                    resumeWakeWordIfEnabled()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val rawMsg = e.localizedMessage.orEmpty()
                val isOverload = rawMsg.contains("overloaded", ignoreCase = true) ||
                    rawMsg.contains("503") ||
                    rawMsg.contains("high demand", ignoreCase = true) ||
                    e is TimeoutCancellationException

                // 3. If Gemini fails on a factual/world query, query live English/Tamil Wikipedia REST API
                val preferTamil = settings.value.languageMode == LanguageMode.TAMIL_IN ||
                    trimmed.any { it in '\u0B80'..'\u0BFF' }
                val wikiDossier = worldRepository.fetchLiveEncyclopedia(trimmed, preferTamil)
                if (wikiDossier != null) {
                    val replyText = if (wikiDossier.languageCode.startsWith("ta")) {
                        "பாஸ், ${wikiDossier.summary}"
                    } else {
                        "Boss, ${wikiDossier.summary}"
                    }
                    _worldIntelState.update {
                        it.copy(
                            activeQuery = trimmed,
                            isLoading = false,
                            dossier = wikiDossier,
                            errorMessage = null
                        )
                    }
                    smartHomeRepository.logCommand(
                        CommandLogEntity(
                            userText = trimmed,
                            jarvisReply = replyText,
                            spokenLanguage = wikiDossier.languageCode,
                            intentType = "WORLD_INTEL",
                            actionSummary = "World Intel: ${wikiDossier.title}",
                            succeeded = true
                        )
                    )
                    _hudState.update {
                        it.copy(
                            reactorState = ReactorState.IDLE,
                            lastJarvisReply = replyText,
                            lastReplyLanguage = wikiDossier.languageCode,
                            lastActionBadge = "WORLD INTEL: ${wikiDossier.title.uppercase()}",
                            lastActionSucceeded = true,
                            errorBanner = null
                        )
                    }
                    if (settings.value.autoSpeak) {
                        voiceEngine.speakRobotic(replyText, wikiDossier.languageCode, playChime = true) {
                            resumeWakeWordIfEnabled()
                        }
                    } else {
                        voiceEngine.playRoboticSfx(RoboticSfxType.EXECUTE_OK)
                        resumeWakeWordIfEnabled()
                    }
                    return@launch
                }

                Log.e(TAG, "Jarvis AI inference failed", e)
                voiceEngine.playRoboticSfx(RoboticSfxType.ALERT)
                val friendlyMsg = if (isOverload) {
                    "Boss, Gemini cloud servers are temporarily overloaded. Tap RETRY in a moment, or explore any topic in the World tab."
                } else {
                    rawMsg.ifBlank { "Unable to connect to Jarvis AI core." }
                }
                _hudState.update {
                    it.copy(
                        reactorState = ReactorState.ERROR,
                        errorBanner = friendlyMsg
                    )
                }
                if (settings.value.autoSpeak) {
                    voiceEngine.speakRobotic(
                        text = friendlyMsg,
                        languageCode = "en-IN",
                        playChime = false
                    ) {
                        resumeWakeWordIfEnabled()
                    }
                } else {
                    resumeWakeWordIfEnabled()
                }
            }
        }
    }

    fun searchWorldIntel(rawTopic: String) {
        val topic = rawTopic.trim()
        if (topic.isEmpty()) return

        _worldIntelState.update {
            it.copy(activeQuery = topic, isLoading = true, errorMessage = null)
        }

        viewModelScope.launch {
            val preferTamil = settings.value.languageMode == LanguageMode.TAMIL_IN ||
                topic.any { it in '\u0B80'..'\u0BFF' }

            // 1. Fetch live verified world encyclopedia summary (English & Tamil Wikipedia)
            val wikiDossier = worldRepository.fetchLiveEncyclopedia(topic, preferTamil)

            // 2. Enrich with Gemini AI deep structured world dossier (when available)
            val finalDossier = try {
                aiEngine.generateWorldDossier(
                    topic = topic,
                    languageMode = settings.value.languageMode,
                    encyclopediaContext = wikiDossier?.deepDetails
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Gemini world dossier unavailable, using live encyclopedia record: ${e.message}")
                wikiDossier
            }

            if (finalDossier != null) {
                _worldIntelState.update {
                    it.copy(
                        activeQuery = topic,
                        isLoading = false,
                        dossier = finalDossier,
                        errorMessage = null
                    )
                }
                val speakText = finalDossier.summary.ifBlank { finalDossier.deepDetails.take(260) }
                if (settings.value.autoSpeak && speakText.isNotBlank()) {
                    voiceEngine.speakRobotic(speakText, finalDossier.languageCode, playChime = true) {
                        resumeWakeWordIfEnabled()
                    }
                }
            } else {
                _worldIntelState.update {
                    it.copy(
                        activeQuery = topic,
                        isLoading = false,
                        errorMessage = "Could not retrieve world records for \"$topic\", Boss. Check your internet connection and try again."
                    )
                }
            }
        }
    }

    fun speakWorldDossier(dossier: WorldDossier) {
        val text = buildString {
            append(dossier.title)
            append(". ")
            append(dossier.summary.ifBlank { dossier.deepDetails.take(360) })
        }
        voiceEngine.speakRobotic(text, dossier.languageCode, playChime = true) {
            resumeWakeWordIfEnabled()
        }
    }

    fun analyzeVisionImage(bitmap: android.graphics.Bitmap, question: String) {
        _visionState.update {
            it.copy(
                selectedBitmap = bitmap,
                isScanning = true,
                errorMessage = null
            )
        }
        viewModelScope.launch {
            try {
                val res = aiEngine.analyzeImageWithVision(
                    bitmap = bitmap,
                    userQuestion = question,
                    languageMode = settings.value.languageMode
                )
                _visionState.update {
                    it.copy(isScanning = false, result = res, errorMessage = null)
                }
                if (settings.value.autoSpeak && res.spokenBrief.isNotBlank()) {
                    voiceEngine.speakRobotic(res.spokenBrief, res.languageCode, playChime = true) {
                        resumeWakeWordIfEnabled()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Vision scan failed", e)
                _visionState.update {
                    it.copy(
                        isScanning = false,
                        errorMessage = e.localizedMessage ?: "Vision scanner could not reach Jarvis AI."
                    )
                }
            }
        }
    }

    fun translatePhrase(sourceText: String, targetLanguage: String) {
        val cleaned = sourceText.trim()
        if (cleaned.isEmpty()) return
        _translatorState.update { it.copy(isTranslating = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val res = aiEngine.translateText(cleaned, targetLanguage)
                _translatorState.update {
                    it.copy(isTranslating = false, result = res, errorMessage = null)
                }
                if (settings.value.autoSpeak && res.translatedText.isNotBlank()) {
                    voiceEngine.speakRobotic(res.translatedText, res.spokenLanguageCode, playChime = true) {
                        resumeWakeWordIfEnabled()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Translation failed", e)
                _translatorState.update {
                    it.copy(
                        isTranslating = false,
                        errorMessage = e.localizedMessage ?: "Translation core temporarily unavailable."
                    )
                }
            }
        }
    }

    fun speakCustomText(text: String, languageCode: String) {
        voiceEngine.speakRobotic(text, languageCode, playChime = true) {
            resumeWakeWordIfEnabled()
        }
    }

    fun runDailyBriefing() {
        processUserCommand("Daily briefing")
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
                summary = decision.actionSummary.ifBlank { "AI Core Response" }
            )
        }
    }

    fun executeQuickMobileAction(
        label: String,
        spokenEn: String,
        spokenTa: String,
        action: () -> ActionExecutionResult
    ) {
        val result = action()
        refreshTelemetry()
        val useTamil = settings.value.languageMode == LanguageMode.TAMIL_IN
        val reply = if (useTamil) spokenTa else spokenEn
        val langCode = if (useTamil) "ta-IN" else "en-IN"

        _hudState.update {
            it.copy(
                lastActionBadge = result.summary.uppercase(),
                lastActionSucceeded = result.succeeded,
                lastJarvisReply = reply,
                lastReplyLanguage = langCode
            )
        }

        viewModelScope.launch {
            smartHomeRepository.logCommand(
                CommandLogEntity(
                    userText = label,
                    jarvisReply = reply,
                    spokenLanguage = langCode,
                    intentType = "QUICK_CONTROL",
                    actionSummary = result.summary,
                    succeeded = result.succeeded
                )
            )
        }

        if (settings.value.autoSpeak) {
            voiceEngine.speakRobotic(reply, langCode, playChime = true) {
                resumeWakeWordIfEnabled()
            }
        } else {
            voiceEngine.playRoboticSfx(RoboticSfxType.EXECUTE_OK)
        }
    }

    fun quickDial(number: String) = executeQuickMobileAction(
        label = "Dial $number",
        spokenEn = if (number.isNotBlank()) "Opening phone dialer for $number, Boss." else "Opening phone dialer, Boss.",
        spokenTa = if (number.isNotBlank()) "$number எண்ணுக்கு அழைப்பு தயார் செய்கிறேன், பாஸ்." else "தொலைபேசி டயலரை திறக்கிறேன், பாஸ்."
    ) { mobileController.dialPhone(number) }

    fun quickSms(recipient: String, body: String) = executeQuickMobileAction(
        label = "SMS to $recipient",
        spokenEn = "SMS interface ready for $recipient, Boss.",
        spokenTa = "குறுஞ்செய்தி அனுப்ப தயார் செய்துள்ளேன், பாஸ்."
    ) { mobileController.composeSms(recipient, body) }

    fun quickWhatsApp(recipient: String, body: String) = executeQuickMobileAction(
        label = "WhatsApp $recipient",
        spokenEn = "Launching WhatsApp communication channel, Boss.",
        spokenTa = "வாட்ஸ்அப் செய்தியை திறக்கிறேன், பாஸ்."
    ) { mobileController.openWhatsApp(recipient, body) }

    fun quickYouTube(query: String) = executeQuickMobileAction(
        label = if (query.isNotBlank()) "YouTube: $query" else "Open YouTube",
        spokenEn = if (query.isNotBlank()) "Searching YouTube for $query, Boss." else "Launching YouTube interface, Boss.",
        spokenTa = if (query.isNotBlank()) "யூடியூபில் $query தேடுகிறேன், பாஸ்." else "யூடியூப் செயலியை திறக்கிறேன், பாஸ்."
    ) { mobileController.openYouTube(query) }

    fun quickInstagram(handle: String) = executeQuickMobileAction(
        label = if (handle.isNotBlank()) "Instagram @$handle" else "Open Instagram",
        spokenEn = "Launching Instagram feed, Boss.",
        spokenTa = "இன்ஸ்டாகிராம் செயலியை திறக்கிறேன், பாஸ்."
    ) { mobileController.openInstagram(handle) }

    fun quickOpenApp(appName: String) = executeQuickMobileAction(
        label = "Open $appName",
        spokenEn = "Opening $appName, Boss.",
        spokenTa = "$appName செயலியை திறக்கிறேன், பாஸ்."
    ) { mobileController.openAppByName(appName) }

    fun quickToggleFlashlight() = executeQuickMobileAction(
        label = "Toggle Flashlight",
        spokenEn = "Toggling auxiliary torch beam, Boss.",
        spokenTa = "டார்ச் ஒளியை மாற்றுகிறேன், பாஸ்."
    ) { mobileController.toggleFlashlight(null) }

    fun quickOpenSettings(section: String) = executeQuickMobileAction(
        label = "Settings: $section",
        spokenEn = "Accessing $section control module, Boss.",
        spokenTa = "அமைப்புகள் பகுதியை திறக்கிறேன், பாஸ்."
    ) { mobileController.openSettings(section) }

    fun quickSetAlarm(time: String, label: String) = executeQuickMobileAction(
        label = "Set Alarm $time",
        spokenEn = "Scheduling alarm for $time, Boss.",
        spokenTa = "$time மணிக்கு அலாரம் அமைக்கிறேன், பாஸ்."
    ) { mobileController.setAlarm(time, label) }

    fun setMediaVolume(percent: Int) {
        mobileController.setMediaVolumePercent(percent)
        refreshTelemetry()
    }

    fun selectRoomFilter(room: String) {
        _hudState.update { it.copy(selectedRoomFilter = room) }
    }

    fun toggleSmartDevice(device: SmartDeviceEntity) {
        viewModelScope.launch {
            val result = smartHomeRepository.toggleDevice(device)
            val nextOn = !device.isOn
            val useTamil = settings.value.languageMode == LanguageMode.TAMIL_IN
            val spoken = if (useTamil) {
                "${device.tamilName} ${if (nextOn) "இயக்கப்பட்டது" else "நிறுத்தப்பட்டது"}, பாஸ்."
            } else {
                "${device.name} switched ${if (nextOn) "on" else "off"}, Boss."
            }
            val lang = if (useTamil) "ta-IN" else "en-IN"
            _hudState.update {
                it.copy(
                    lastActionBadge = result.summary.uppercase(),
                    lastActionSucceeded = result.succeeded,
                    lastJarvisReply = spoken,
                    lastReplyLanguage = lang
                )
            }
            if (settings.value.autoSpeak) {
                voiceEngine.speakRobotic(spoken, lang, playChime = true) {
                    resumeWakeWordIfEnabled()
                }
            } else {
                voiceEngine.playRoboticSfx(RoboticSfxType.EXECUTE_OK)
            }
        }
    }

    fun updateSmartDeviceLevel(device: SmartDeviceEntity, level: Int) {
        viewModelScope.launch {
            val result = smartHomeRepository.setDeviceLevel(device, level)
            _hudState.update {
                it.copy(
                    lastActionBadge = result.summary.uppercase(),
                    lastActionSucceeded = result.succeeded
                )
            }
        }
    }

    fun setAllSmartDevices(turnOn: Boolean) {
        viewModelScope.launch {
            val room = _hudState.value.selectedRoomFilter
            val filter = if (room == "All") "ALL" else room
            val result = smartHomeRepository.controlRoomDevices(filter, turnOn)
            val useTamil = settings.value.languageMode == LanguageMode.TAMIL_IN
            val spoken = if (useTamil) {
                if (turnOn) "அனைத்து ஸ்மார்ட் சாதனங்களும் இயக்கப்பட்டன, பாஸ்." else "அனைத்து ஸ்மார்ட் சாதனங்களும் அணைக்கப்பட்டன, பாஸ்."
            } else {
                if (turnOn) "All smart home systems online, Boss." else "All smart home systems powered down, Boss."
            }
            val lang = if (useTamil) "ta-IN" else "en-IN"
            _hudState.update {
                it.copy(
                    lastActionBadge = result.summary.uppercase(),
                    lastActionSucceeded = result.succeeded,
                    lastJarvisReply = spoken,
                    lastReplyLanguage = lang
                )
            }
            if (settings.value.autoSpeak) {
                voiceEngine.speakRobotic(spoken, lang, playChime = true) {
                    resumeWakeWordIfEnabled()
                }
            }
        }
    }

    fun runRoutine(routine: AutomationRoutineEntity) {
        viewModelScope.launch {
            val result = smartHomeRepository.executeRoutine(routine)
            val useTamil = settings.value.languageMode == LanguageMode.TAMIL_IN
            val spoken = if (useTamil) {
                "${routine.tamilName} தானியங்கி செயல்பாடு இயக்கப்பட்டது, பாஸ்."
            } else {
                "${routine.name} protocol engaged, Boss."
            }
            val lang = if (useTamil) "ta-IN" else "en-IN"
            smartHomeRepository.logCommand(
                CommandLogEntity(
                    userText = "Routine: ${routine.name}",
                    jarvisReply = spoken,
                    spokenLanguage = lang,
                    intentType = JarvisIntentType.RUN_ROUTINE.name,
                    actionSummary = result.summary,
                    succeeded = result.succeeded
                )
            )
            _hudState.update {
                it.copy(
                    lastActionBadge = result.summary.uppercase(),
                    lastActionSucceeded = result.succeeded,
                    lastJarvisReply = spoken,
                    lastReplyLanguage = lang
                )
            }
            if (settings.value.autoSpeak) {
                voiceEngine.speakRobotic(spoken, lang, playChime = true) {
                    resumeWakeWordIfEnabled()
                }
            }
        }
    }

    fun addSmartDevice(
        name: String,
        tamilName: String,
        room: String,
        type: String,
        webhookUrl: String
    ) {
        viewModelScope.launch {
            val unit = when (type) {
                "AC" -> "°C"
                "FAN" -> " SPD"
                else -> "%"
            }
            val defaultLevel = when (type) {
                "AC" -> 24
                "FAN" -> 3
                else -> 80
            }
            val watts = when (type) {
                "AC" -> 1400
                "TV" -> 110
                "FAN" -> 60
                "LIGHT" -> 20
                else -> 15
            }
            smartHomeRepository.addOrUpdateDevice(
                SmartDeviceEntity(
                    name = name.trim(),
                    tamilName = tamilName.trim().ifBlank { name.trim() },
                    room = room.trim().ifBlank { "Living Room" },
                    deviceType = type,
                    isOn = false,
                    level = defaultLevel,
                    unitLabel = unit,
                    powerWatts = watts,
                    webhookUrl = webhookUrl.trim()
                )
            )
        }
    }

    fun deleteSmartDevice(id: Int) {
        viewModelScope.launch { smartHomeRepository.deleteDevice(id) }
    }

    fun setLanguageMode(mode: LanguageMode) {
        viewModelScope.launch { preferencesRepository.setLanguageMode(mode) }
    }

    fun setVoiceProfile(profile: RoboticVoiceProfile) {
        viewModelScope.launch { preferencesRepository.setVoiceProfile(profile) }
    }

    fun setVoicePitch(pitch: Float) {
        viewModelScope.launch { preferencesRepository.setVoicePitch(pitch) }
    }

    fun setVoiceRate(rate: Float) {
        viewModelScope.launch { preferencesRepository.setVoiceRate(rate) }
    }

    fun setAutoSpeak(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoSpeak(enabled) }
    }

    fun setRoboticSfx(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setRoboticSfx(enabled) }
    }

    fun testRoboticVoice(tamil: Boolean) {
        val text = if (tamil) {
            "வணக்கம் பாஸ். ஜார்விஸ் ரோபோடிக் குரல் அமைப்பு முழுமையாக செயல்படுகிறது."
        } else {
            "Systems online, Boss. Jarvis robotic voice synthesis is calibrated and awaiting your command."
        }
        val lang = if (tamil) "ta-IN" else "en-IN"
        voiceEngine.speakRobotic(text, lang, playChime = true) {
            resumeWakeWordIfEnabled()
        }
    }

    fun clearHistory() {
        viewModelScope.launch { smartHomeRepository.clearHistory() }
    }

    override fun onCleared() {
        super.onCleared()
        voiceEngine.release()
    }
}
