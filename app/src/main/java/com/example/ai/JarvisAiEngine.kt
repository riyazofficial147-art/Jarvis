package com.example.ai

import android.util.Log
import com.example.data.local.AutomationRoutineEntity
import com.example.data.local.LanguageMode
import com.example.data.local.SmartDeviceEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "JarvisAiEngine"

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
    "try again later"
)

enum class JarvisIntentType {
    MAKE_CALL,
    SEND_SMS,
    OPEN_WHATSAPP,
    OPEN_YOUTUBE,
    OPEN_INSTAGRAM,
    OPEN_APP,
    TOGGLE_FLASHLIGHT,
    ADJUST_VOLUME,
    SET_ALARM,
    SET_TIMER,
    WEB_SEARCH,
    DEVICE_STATUS,
    OPEN_SETTINGS,
    CONTROL_SMART_DEVICE,
    CONTROL_ALL_DEVICES,
    RUN_ROUTINE,
    CHAT_RESPONSE
}

data class JarvisCommandDecision(
    val replyText: String,
    val spokenLanguage: String,
    val intentType: JarvisIntentType,
    val target: String,
    val message: String,
    val deviceName: String,
    val deviceState: String,
    val deviceLevel: Int?,
    val roomFilter: String,
    val routineName: String,
    val actionSummary: String
)

data class VoiceCommandResult(
    val transcript: String,
    val decision: JarvisCommandDecision
)

class JarvisAiEngine {

    private val commandSchema = Schema.obj(
        properties = mapOf(
            "replyText" to Schema.string(
                description = "Concise, charismatic J.A.R.V.I.S. AI spoken response (1-2 short sentences). Use natural Indian Tamil script when responding in Tamil, or crisp English when responding in English. No markdown symbols."
            ),
            "spokenLanguage" to Schema.enumeration(
                values = listOf("en-IN", "ta-IN"),
                description = "Language code for TTS playback: en-IN for Indian English, ta-IN for Indian Tamil."
            ),
            "intentType" to Schema.enumeration(
                values = JarvisIntentType.entries.map { it.name },
                description = "The exact mobile or smart home action to execute."
            ),
            "target" to Schema.string(
                description = "Primary target such as phone number/contact name, YouTube search query, Instagram username, app name (camera, maps, spotify, chrome, gmail, calculator, calendar, gallery, contacts, messages, play store, clock, telegram), settings section (wifi, bluetooth, display, sound, battery, location, general), volume action (up, down, mute, max, or percent 0-100), alarm time (e.g. 07:30 PM), timer duration (e.g. 5 minutes), or web search query."
            ),
            "message" to Schema.string(
                description = "Optional message body for SMS or WhatsApp, or label for an alarm."
            ),
            "deviceName" to Schema.string(
                description = "Exact smart home device name from the provided device list when intentType is CONTROL_SMART_DEVICE."
            ),
            "deviceState" to Schema.enumeration(
                values = listOf("ON", "OFF", "TOGGLE", "NONE"),
                description = "Desired power state for flashlight or smart device commands."
            ),
            "deviceLevel" to Schema.integer(
                description = "Optional numeric level such as light brightness 0-100, AC temperature 16-30, or fan speed 1-5.",
                nullable = true
            ),
            "roomFilter" to Schema.string(
                description = "Room name (Living Room, Bedroom, Kitchen, Security) or ALL when intentType is CONTROL_ALL_DEVICES."
            ),
            "routineName" to Schema.string(
                description = "Exact automation routine name when intentType is RUN_ROUTINE."
            ),
            "actionSummary" to Schema.string(
                description = "Short HUD telemetry status tag (3-6 words, e.g., 'Opening YouTube Search', 'Living Room Lights ON')."
            )
        ),
        optionalProperties = listOf(
            "target",
            "message",
            "deviceName",
            "deviceState",
            "deviceLevel",
            "roomFilter",
            "routineName"
        )
    )

    private val systemPrompt = content {
        text(
            """
            You are J.A.R.V.I.S., an advanced Iron Man-inspired conversational voice assistant (like Alexa + Tony Stark's J.A.R.V.I.S.) for an Indian Android mobile & smart home system.
            You are fluent in Indian English (en-IN), Tamil (ta-IN, தமிழ்), and Tanglish (Romanized Tamil mixed with English such as "Amma ku call pannu", "YouTube la song podu", "AC 22 vai", "light off pannu", "WhatsApp anuppu", "eppadi irukka").
            
            Core rules:
            1. Always classify the user's request into the single best intentType from the schema.
            2. Match language intelligently:
               - If Preferred Language Mode is TAMIL_IN, reply in natural spoken Indian Tamil (தமிழ் script) and set spokenLanguage = "ta-IN".
               - If Preferred Language Mode is ENGLISH_IN, reply in warm, witty, sleek J.A.R.V.I.S. English and set spokenLanguage = "en-IN".
               - If Preferred Language Mode is BILINGUAL_AUTO: if the user wrote/spoke Tamil or Tanglish, reply in natural spoken Tamil (தமிழ் script) with spokenLanguage = "ta-IN"; otherwise reply in crisp, natural J.A.R.V.I.S. English with spokenLanguage = "en-IN".
            3. Speak naturally like a real voice companion (1-3 crisp spoken sentences), polite, witty, and ALWAYS address the user as "Boss" in English and "பாஸ்" (Boss) in Tamil. Use zero markdown, zero bullet lists, zero asterisks, and zero emojis so every word sounds smooth on robotic TTS.
            4. Use Recent Conversation Context actively so follow-up questions ("tell me more", "what about...", "why?", "another one", "really?") flow smoothly in continuous multi-turn voice conversation just like Alexa.
            5. For smart home requests, match the exact deviceName or routineName from the live device/routine context provided in the user prompt.
            6. For calls, put the phone number or contact name in target. For SMS/WhatsApp, put phone/contact in target and text in message.
            7. For YouTube, put the video/song/search query in target (or empty string to simply open YouTube).
            8. For Instagram, put username/topic in target (or empty string to open Instagram).
            9. For conversation, greetings, jokes, stories, advice, facts, trivia, or personal chat, use intentType = CHAT_RESPONSE and engage warmly like a true conversational voice AI.
            """.trimIndent()
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = commandSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val fastPrimaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private val secondaryFlashModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val hydrogenFallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private fun isAuthOrAppCheckFailure(e: Exception): Boolean {
        val message = e.message.orEmpty().lowercase()
        return "app check" in message ||
            "api key" in message ||
            NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            if (isAuthOrAppCheckFailure(e)) {
                return false
            }
            val message = e.message.orEmpty().lowercase()
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun executeJsonPromptWithFailover(prompt: String): String {
        data class AttemptSpec(
            val label: String,
            val modelProvider: () -> GenerativeModel,
            val useStream: Boolean,
            val timeoutMs: Long,
            val backoffBeforeMs: Long
        )

        val attempts = listOf(
            AttemptSpec("gemini-3.5-flash-lite (stream)", { fastPrimaryModel }, true, 8_000L, 0L),
            AttemptSpec("gemini-3.8-flash (stream)", { secondaryFlashModel }, true, 10_000L, 350L),
            AttemptSpec("gemini-4-hydrogen (stream)", { hydrogenFallbackModel }, true, 10_000L, 600L),
            AttemptSpec("gemini-3.5-flash-lite (unary)", { fastPrimaryModel }, false, 8_000L, 800L)
        )

        var lastError: Exception? = null
        for ((index, spec) in attempts.withIndex()) {
            if (spec.backoffBeforeMs > 0L) {
                delay(spec.backoffBeforeMs)
                currentCoroutineContext().ensureActive()
            }
            try {
                return withTimeout(spec.timeoutMs) {
                    val model = spec.modelProvider()
                    if (spec.useStream) {
                        val buffer = StringBuilder()
                        model.generateContentStream(prompt).collect { chunk ->
                            val delta = chunk.text
                            if (!delta.isNullOrEmpty()) {
                                buffer.append(delta)
                            }
                        }
                        buffer.toString()
                    } else {
                        model.generateContent(prompt).text.orEmpty()
                    }
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "${spec.label} timed out after ${spec.timeoutMs}ms (attempt ${index + 1}/${attempts.size})", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) {
                    throw e
                }
                lastError = e
                Log.w(TAG, "${spec.label} hit transient error (attempt ${index + 1}/${attempts.size}): ${e.message}")
            }
        }
        throw lastError ?: IllegalStateException("All Jarvis AI model endpoints are currently overloaded.")
    }

    suspend fun interpretCommand(
        userInput: String,
        languageMode: LanguageMode,
        devices: List<SmartDeviceEntity>,
        routines: List<AutomationRoutineEntity>,
        recentContext: List<Pair<String, String>>
    ): JarvisCommandDecision {
        val deviceSummary = devices.joinToString("\n") { d ->
            "- name=\"${d.name}\" (tamil=\"${d.tamilName}\"), room=\"${d.room}\", type=${d.deviceType}, state=${if (d.isOn) "ON" else "OFF"}, level=${d.level}${d.unitLabel}"
        }
        val routineSummary = routines.joinToString("\n") { r ->
            "- name=\"${r.name}\" (tamil=\"${r.tamilName}\"), trigger=\"${r.voiceTrigger}\""
        }
        val historySummary = if (recentContext.isEmpty()) {
            "None"
        } else {
            recentContext.takeLast(4).joinToString("\n") { (u, a) ->
                "User: $u\nJarvis: $a"
            }
        }

        val fullPrompt = """
            Preferred Language Mode: ${languageMode.name}
            
            Current Smart Home Devices:
            $deviceSummary
            
            Available Automation Routines:
            $routineSummary
            
            Recent Conversation Context:
            $historySummary
            
            Current User Command:
            $userInput
        """.trimIndent()

        val rawJson = executeJsonPromptWithFailover(fullPrompt)

        if (rawJson.isBlank()) {
            throw IllegalStateException("Jarvis AI core returned an empty response.")
        }

        val json = JSONObject(rawJson)
        val intentName = json.optString("intentType", JarvisIntentType.CHAT_RESPONSE.name)
        val intent = JarvisIntentType.entries.firstOrNull { it.name == intentName }
            ?: JarvisIntentType.CHAT_RESPONSE

        val levelValue = if (json.has("deviceLevel") && !json.isNull("deviceLevel")) {
            json.optInt("deviceLevel")
        } else {
            null
        }

        return JarvisCommandDecision(
            replyText = json.optString("replyText", "Systems online, Boss."),
            spokenLanguage = json.optString("spokenLanguage", "en-IN"),
            intentType = intent,
            target = json.optString("target", ""),
            message = json.optString("message", ""),
            deviceName = json.optString("deviceName", ""),
            deviceState = json.optString("deviceState", "NONE"),
            deviceLevel = levelValue,
            roomFilter = json.optString("roomFilter", ""),
            routineName = json.optString("routineName", ""),
            actionSummary = json.optString("actionSummary", "Command Processed")
        )
    }

    private val worldDossierSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Official title of the topic"),
            "subtitle" to Schema.string(description = "Short 3-8 word classification subtitle"),
            "category" to Schema.string(description = "Category like Space, Geography, Science, History, Technology, India, Nature, Culture"),
            "spokenSummary" to Schema.string(description = "Clear 2-3 sentence robotic J.A.R.V.I.S. briefing addressing the user as Boss (or பாஸ் in Tamil). No markdown or emojis."),
            "deepDetails" to Schema.string(description = "Comprehensive, detailed explanation covering origins, how it works, global significance, and fascinating details (2-3 crisp paragraphs, plain text)."),
            "keyFacts" to Schema.array(
                items = Schema.string(),
                description = "5 to 6 concise, high-impact verified facts about the topic"
            ),
            "stats" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "label" to Schema.string(description = "Short metric label, e.g., Population, Age, Distance, Capital, Year"),
                        "value" to Schema.string(description = "Concise metric value")
                    )
                ),
                description = "3 to 4 quick telemetry stat pairs"
            ),
            "relatedTopics" to Schema.array(
                items = Schema.string(),
                description = "4 related world topics the user can explore next"
            ),
            "spokenLanguage" to Schema.enumeration(
                values = listOf("en-IN", "ta-IN"),
                description = "en-IN for English or ta-IN for Tamil"
            )
        )
    )

    private fun buildDossierConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = worldDossierSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val fastDossierModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildDossierConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val flashDossierModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = buildDossierConfig(ThinkingLevel.LOW)
        )
    }

    private val hydrogenDossierModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildDossierConfig(ThinkingLevel.LOW)
        )
    }

    suspend fun generateWorldDossier(
        topic: String,
        languageMode: LanguageMode,
        encyclopediaContext: String? = null
    ): com.example.data.remote.WorldDossier {
        val wantsTamil = languageMode == LanguageMode.TAMIL_IN ||
            topic.any { it in '\u0B80'..'\u0BFF' }
        val langInstruction = if (wantsTamil) {
            "Respond entirely in clear, rich Indian Tamil (தமிழ் script) and set spokenLanguage = ta-IN. Address the user as பாஸ்."
        } else {
            "Respond in clear, detailed English and set spokenLanguage = en-IN. Address the user as Boss."
        }

        val prompt = buildString {
            appendLine("You are J.A.R.V.I.S., a global encyclopedia & intelligence AI.")
            appendLine(langInstruction)
            appendLine("Provide comprehensive, accurate, detailed world knowledge about: $topic")
            if (!encyclopediaContext.isNullOrBlank()) {
                appendLine("Live Encyclopedia Reference Context:")
                appendLine(encyclopediaContext.take(1600))
            }
        }

        val attempts = listOf(
            Triple("gemini-3.5-flash-lite", { fastDossierModel }, 0L),
            Triple("gemini-3.8-flash", { flashDossierModel }, 450L),
            Triple("gemini-4-hydrogen", { hydrogenDossierModel }, 900L)
        )

        var lastError: Exception? = null
        var rawJson = ""
        for ((label, provider, backoff) in attempts) {
            if (backoff > 0L) {
                delay(backoff)
                currentCoroutineContext().ensureActive()
            }
            try {
                rawJson = withTimeout(14_000L) {
                    val buf = StringBuilder()
                    provider().generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buf.append(delta)
                    }
                    buf.toString()
                }
                if (rawJson.isNotBlank()) break
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "World dossier $label timed out", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) throw e
                lastError = e
                Log.w(TAG, "World dossier $label transient failure: ${e.message}")
            }
        }

        if (rawJson.isBlank()) {
            throw lastError ?: IllegalStateException("World intelligence AI returned empty response.")
        }

        val json = JSONObject(rawJson)
        val factsArr = json.optJSONArray("keyFacts")
        val facts = if (factsArr != null) {
            (0 until factsArr.length()).mapNotNull { factsArr.optString(it).takeIf { s -> s.isNotBlank() } }
        } else emptyList()

        val statsArr = json.optJSONArray("stats")
        val stats = if (statsArr != null) {
            (0 until statsArr.length()).mapNotNull { i ->
                val obj = statsArr.optJSONObject(i) ?: return@mapNotNull null
                val l = obj.optString("label")
                val v = obj.optString("value")
                if (l.isNotBlank() && v.isNotBlank()) l to v else null
            }
        } else emptyList()

        val relatedArr = json.optJSONArray("relatedTopics")
        val related = if (relatedArr != null) {
            (0 until relatedArr.length()).mapNotNull { relatedArr.optString(it).takeIf { s -> s.isNotBlank() } }
        } else emptyList()

        return com.example.data.remote.WorldDossier(
            title = json.optString("title", topic),
            subtitle = json.optString("subtitle", "Global Intelligence Brief"),
            category = json.optString("category", "WORLD INTEL").uppercase(),
            summary = json.optString("spokenSummary", ""),
            deepDetails = json.optString("deepDetails", ""),
            keyFacts = facts,
            quickStats = stats,
            relatedTopics = related,
            sourceLabel = "J.A.R.V.I.S. AI + WORLD ARCHIVE",
            languageCode = json.optString("spokenLanguage", if (wantsTamil) "ta-IN" else "en-IN")
        )
    }

    private val audioCommandSchema = Schema.obj(
        properties = mapOf(
            "heardTranscript" to Schema.string(
                description = "Exact plain-text words spoken by the user in this audio clip (English, Tamil, or Tanglish). Write Jarvis plainly without dots. Output NO_SPEECH only if the clip contains pure silence or non-speech static."
            ),
            "replyText" to Schema.string(
                description = "Concise, charismatic J.A.R.V.I.S. AI spoken response (1-2 short sentences). Address user as Boss (English) or பாஸ் (Tamil). No markdown symbols."
            ),
            "spokenLanguage" to Schema.enumeration(
                values = listOf("en-IN", "ta-IN"),
                description = "Language code for TTS playback: en-IN for Indian English, ta-IN for Indian Tamil."
            ),
            "intentType" to Schema.enumeration(
                values = JarvisIntentType.entries.map { it.name },
                description = "The exact mobile or smart home action to execute based on what the user spoke."
            ),
            "target" to Schema.string(
                description = "Primary target such as phone number/contact name, YouTube search query, Instagram username, app name, settings section (wifi, bluetooth, display, sound, battery, location, general), volume action (up, down, mute, max, or percent 0-100), alarm time, timer duration, or web search query."
            ),
            "message" to Schema.string(
                description = "Optional message body for SMS or WhatsApp, or label for an alarm."
            ),
            "deviceName" to Schema.string(
                description = "Exact smart home device name from the provided device list when intentType is CONTROL_SMART_DEVICE."
            ),
            "deviceState" to Schema.enumeration(
                values = listOf("ON", "OFF", "TOGGLE", "NONE"),
                description = "Desired power state for flashlight or smart device commands."
            ),
            "deviceLevel" to Schema.integer(
                description = "Optional numeric level such as light brightness 0-100, AC temperature 16-30, or fan speed 1-5.",
                nullable = true
            ),
            "roomFilter" to Schema.string(
                description = "Room name (Living Room, Bedroom, Kitchen, Security) or ALL when intentType is CONTROL_ALL_DEVICES."
            ),
            "routineName" to Schema.string(
                description = "Exact automation routine name when intentType is RUN_ROUTINE."
            ),
            "actionSummary" to Schema.string(
                description = "Short HUD telemetry status tag (3-6 words, e.g., 'Opening YouTube Search', 'Living Room Lights ON')."
            )
        ),
        optionalProperties = listOf(
            "target",
            "message",
            "deviceName",
            "deviceState",
            "deviceLevel",
            "roomFilter",
            "routineName"
        )
    )

    private fun buildAudioCommandConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = audioCommandSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val hydrogenAudioCommandModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildAudioCommandConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fastAudioCommandModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildAudioCommandConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private val flashAudioCommandModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = buildAudioCommandConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    /**
     * Single-round-trip multimodal voice command decoder + classifier:
     * Directly listens to the captured 16kHz WAV audio and returns BOTH the spoken transcript
     * and the structured JarvisCommandDecision in one fast call (primary: gemini-4-hydrogen,
     * with automatic failover to gemini-3.5-flash-lite and gemini-3.8-flash).
     */
    suspend fun interpretAudioCommand(
        wavBytes: ByteArray,
        languageMode: LanguageMode,
        devices: List<SmartDeviceEntity>,
        routines: List<AutomationRoutineEntity>,
        recentContext: List<Pair<String, String>>
    ): VoiceCommandResult {
        val deviceSummary = devices.joinToString("\n") { d ->
            "- name=\"${d.name}\" (tamil=\"${d.tamilName}\"), room=\"${d.room}\", type=${d.deviceType}, state=${if (d.isOn) "ON" else "OFF"}, level=${d.level}${d.unitLabel}"
        }
        val routineSummary = routines.joinToString("\n") { r ->
            "- name=\"${r.name}\" (tamil=\"${r.tamilName}\"), trigger=\"${r.voiceTrigger}\""
        }
        val historySummary = if (recentContext.isEmpty()) {
            "None"
        } else {
            recentContext.takeLast(4).joinToString("\n") { (u, a) ->
                "User: $u\nJarvis: $a"
            }
        }
        val langHint = when (languageMode) {
            LanguageMode.TAMIL_IN -> "The user is speaking Tamil (தமிழ்) or Tanglish."
            LanguageMode.ENGLISH_IN -> "The user is speaking Indian English."
            LanguageMode.BILINGUAL_AUTO -> "The user may speak Indian English, Tamil (தமிழ்), or Tanglish."
        }

        val audioPrompt = content {
            inlineData(wavBytes, "audio/wav")
            text(
                """
                Listen carefully to the user's spoken voice command in this audio clip.
                $langHint
                Preferred Language Mode: ${languageMode.name}

                Current Smart Home Devices:
                $deviceSummary

                Available Automation Routines:
                $routineSummary

                Recent Conversation Context:
                $historySummary

                Instructions:
                1. Put the exact spoken words into heardTranscript (write "Jarvis" plainly without dots). Put "NO_SPEECH" ONLY if the audio is pure silence or static noise.
                2. Immediately classify the spoken command into the best actionable intentType (MAKE_CALL, SEND_SMS, OPEN_WHATSAPP, OPEN_YOUTUBE, OPEN_INSTAGRAM, OPEN_APP, TOGGLE_FLASHLIGHT, ADJUST_VOLUME, SET_ALARM, SET_TIMER, WEB_SEARCH, DEVICE_STATUS, OPEN_SETTINGS, CONTROL_SMART_DEVICE, CONTROL_ALL_DEVICES, RUN_ROUTINE, or CHAT_RESPONSE).
                3. If the user asks to open any app, call someone, play a song/video, turn on/off flashlight or smart home devices, change volume, set alarm/timer, or open settings, ALWAYS pick the matching action intentType (NOT CHAT_RESPONSE) and populate target/deviceName/deviceState accurately.
                """.trimIndent()
            )
        }

        val attempts = listOf(
            Triple("gemini-4-hydrogen (audio-cmd)", { hydrogenAudioCommandModel }, 16_000L),
            Triple("gemini-3.5-flash-lite (audio-cmd)", { fastAudioCommandModel }, 14_000L),
            Triple("gemini-3.8-flash (audio-cmd)", { flashAudioCommandModel }, 16_000L)
        )

        var lastError: Exception? = null
        var sawNoSpeech = false
        for ((index, spec) in attempts.withIndex()) {
            val (label, provider, timeoutMs) = spec
            if (index > 0) {
                delay(250L)
                currentCoroutineContext().ensureActive()
            }
            try {
                val rawJson = withTimeout(timeoutMs) {
                    val buf = StringBuilder()
                    provider().generateContentStream(audioPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buf.append(delta)
                    }
                    buf.toString().trim()
                }
                if (rawJson.isBlank()) {
                    Log.w(TAG, "$label returned blank JSON; trying fallback")
                    continue
                }
                val json = JSONObject(rawJson)
                val heard = json.optString("heardTranscript", "")
                    .lineSequence()
                    .firstOrNull { it.isNotBlank() }
                    .orEmpty()
                    .removeSurrounding("\"")
                    .removeSurrounding("'")
                    .trim()

                if (heard.isBlank() || heard.equals("NO_SPEECH", ignoreCase = true)) {
                    sawNoSpeech = true
                    Log.w(TAG, "$label heard NO_SPEECH; trying fallback model to confirm")
                    continue
                }

                val intentName = json.optString("intentType", JarvisIntentType.CHAT_RESPONSE.name)
                val intent = JarvisIntentType.entries.firstOrNull { it.name == intentName }
                    ?: JarvisIntentType.CHAT_RESPONSE
                val levelValue = if (json.has("deviceLevel") && !json.isNull("deviceLevel")) {
                    json.optInt("deviceLevel")
                } else {
                    null
                }

                val decision = JarvisCommandDecision(
                    replyText = json.optString("replyText", "On it, Boss."),
                    spokenLanguage = json.optString("spokenLanguage", if (languageMode == LanguageMode.TAMIL_IN) "ta-IN" else "en-IN"),
                    intentType = intent,
                    target = json.optString("target", ""),
                    message = json.optString("message", ""),
                    deviceName = json.optString("deviceName", ""),
                    deviceState = json.optString("deviceState", "NONE"),
                    deviceLevel = levelValue,
                    roomFilter = json.optString("roomFilter", ""),
                    routineName = json.optString("routineName", ""),
                    actionSummary = json.optString("actionSummary", "Voice Command Executed")
                )
                return VoiceCommandResult(transcript = heard, decision = decision)
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "$label timed out", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isAuthOrAppCheckFailure(e)) throw e
                lastError = e
                Log.w(TAG, "$label failed, trying next model: ${e.message}")
            }
        }

        if (sawNoSpeech && lastError == null) {
            return VoiceCommandResult(
                transcript = "",
                decision = JarvisCommandDecision(
                    replyText = "",
                    spokenLanguage = "en-IN",
                    intentType = JarvisIntentType.CHAT_RESPONSE,
                    target = "",
                    message = "",
                    deviceName = "",
                    deviceState = "NONE",
                    deviceLevel = null,
                    roomFilter = "",
                    routineName = "",
                    actionSummary = "No Speech"
                )
            )
        }
        throw lastError ?: IllegalStateException("Voice command decoder could not reach Jarvis AI.")
    }

    private fun buildAudioTranscriptConfig(level: ThinkingLevel) = generationConfig {
        // Shared with internal thinking tokens; must be large enough to avoid ResponseStoppedException
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val fastAudioModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildAudioTranscriptConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val hydrogenAudioModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildAudioTranscriptConfig(ThinkingLevel.LOW)
        )
    }

    private val flashAudioModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = buildAudioTranscriptConfig(ThinkingLevel.LOW)
        )
    }

    suspend fun transcribeAudioCommand(
        wavBytes: ByteArray,
        languageMode: LanguageMode
    ): String {
        val langHint = when (languageMode) {
            LanguageMode.TAMIL_IN -> "The speaker is likely speaking Tamil (தமிழ்) or Tanglish (Tamil mixed with English). Transcribe Tamil words accurately."
            LanguageMode.ENGLISH_IN -> "The speaker is speaking Indian English."
            LanguageMode.BILINGUAL_AUTO -> "The speaker may speak Indian English, Tamil (தமிழ்), or Tanglish (Tamil mixed with English)."
        }

        val audioPrompt = content {
            inlineData(wavBytes, "audio/wav")
            text(
                """
                Listen carefully to this audio clip spoken to the Jarvis voice assistant.
                $langHint
                Rules:
                - Output ONLY the exact spoken words as a single clean line of plain text (no quotes, no labels, no markdown).
                - If the speaker calls the assistant's name (Jarvis / Hey Jarvis / ஜார்விஸ்), ALWAYS write it plainly as "Jarvis" (never with dots like J.A.R.V.I.S.).
                - Short 1-word wake calls like "Jarvis" or "Hello" ARE valid speech — transcribe them accurately.
                - Only output NO_SPEECH if the clip is pure silence or non-speech static noise.
                """.trimIndent()
            )
        }

        val attempts = listOf(
            Triple("gemini-4-hydrogen (audio)", { hydrogenAudioModel }, 0L),
            Triple("gemini-3.5-flash-lite (audio)", { fastAudioModel }, 250L),
            Triple("gemini-3.8-flash (audio)", { flashAudioModel }, 500L)
        )

        var lastError: Exception? = null
        var sawNoSpeech = false
        for ((label, provider, backoff) in attempts) {
            if (backoff > 0L) {
                delay(backoff)
                currentCoroutineContext().ensureActive()
            }
            try {
                val transcript = withTimeout(14_000L) {
                    val buf = StringBuilder()
                    provider().generateContentStream(audioPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buf.append(delta)
                    }
                    buf.toString().trim()
                }
                val cleaned = transcript
                    .lineSequence()
                    .firstOrNull { it.isNotBlank() }
                    .orEmpty()
                    .removeSurrounding("\"")
                    .removeSurrounding("'")
                    .trim()
                if (cleaned.equals("NO_SPEECH", ignoreCase = true) || cleaned.isBlank()) {
                    sawNoSpeech = true
                    continue
                }
                return cleaned
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "$label timed out", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isAuthOrAppCheckFailure(e)) throw e
                lastError = e
                Log.w(TAG, "$label audio error, trying fallback: ${e.message}")
            }
        }
        if (sawNoSpeech && lastError == null) return ""
        throw lastError ?: IllegalStateException("Voice transcription servers are temporarily busy.")
    }

    data class VisionAnalysisResult(
        val title: String,
        val spokenBrief: String,
        val details: String,
        val detectedItems: List<String>,
        val languageCode: String
    )

    data class TranslationResult(
        val originalText: String,
        val translatedText: String,
        val pronunciation: String,
        val targetLanguage: String,
        val spokenLanguageCode: String
    )

    private val visionSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short 2-5 word title identifying the main subject in the image"),
            "spokenBrief" to Schema.string(description = "Concise 2-sentence J.A.R.V.I.S. robotic briefing addressing the user as Boss (or பாஸ் in Tamil). Plain text, no markdown."),
            "details" to Schema.string(description = "Detailed visual analysis including any text/OCR read from the image, objects, colors, context, or answer to the user's question."),
            "detectedItems" to Schema.array(
                items = Schema.string(),
                description = "3 to 6 key items, labels, or extracted text snippets detected in the image"
            ),
            "spokenLanguage" to Schema.enumeration(
                values = listOf("en-IN", "ta-IN"),
                description = "en-IN for English or ta-IN for Tamil"
            )
        )
    )

    private fun buildVisionConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = visionSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryVisionModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildVisionConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackVisionModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildVisionConfig(ThinkingLevel.MINIMAL)
        )
    }

    suspend fun analyzeImageWithVision(
        bitmap: android.graphics.Bitmap,
        userQuestion: String,
        languageMode: LanguageMode
    ): VisionAnalysisResult {
        val wantsTamil = languageMode == LanguageMode.TAMIL_IN ||
            userQuestion.any { it in '\u0B80'..'\u0BFF' }
        val langInstruction = if (wantsTamil) {
            "Respond in clear Indian Tamil (தமிழ் script), set spokenLanguage = ta-IN, and address the user as பாஸ்."
        } else {
            "Respond in crisp J.A.R.V.I.S. English, set spokenLanguage = en-IN, and address the user as Boss."
        }
        val query = userQuestion.trim().ifBlank {
            "Identify everything in this image, read any visible text accurately, and summarize what you see."
        }

        val visionPrompt = content {
            image(bitmap)
            text(
                """
                You are J.A.R.V.I.S. Visual Intelligence Scanner.
                $langInstruction
                User request: $query
                """.trimIndent()
            )
        }

        val attempts = listOf(
            Triple("gemini-4-hydrogen (vision)", { primaryVisionModel }, 20_000L),
            Triple("gemini-3.5-flash-lite (vision)", { fallbackVisionModel }, 18_000L)
        )

        var lastError: Exception? = null
        var rawJson = ""
        for ((label, provider, timeoutMs) in attempts) {
            try {
                rawJson = withTimeout(timeoutMs) {
                    val buf = StringBuilder()
                    provider().generateContentStream(visionPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buf.append(delta)
                    }
                    buf.toString()
                }
                if (rawJson.isNotBlank()) break
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "$label timed out", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) throw e
                lastError = e
                Log.w(TAG, "$label transient error: ${e.message}")
            }
        }

        if (rawJson.isBlank()) {
            throw lastError ?: IllegalStateException("Vision AI returned an empty response.")
        }

        val json = JSONObject(rawJson)
        val itemsArr = json.optJSONArray("detectedItems")
        val items = if (itemsArr != null) {
            (0 until itemsArr.length()).mapNotNull { itemsArr.optString(it).takeIf { s -> s.isNotBlank() } }
        } else emptyList()

        return VisionAnalysisResult(
            title = json.optString("title", "Visual Scan Complete"),
            spokenBrief = json.optString("spokenBrief", "Visual scan completed, Boss."),
            details = json.optString("details", ""),
            detectedItems = items,
            languageCode = json.optString("spokenLanguage", if (wantsTamil) "ta-IN" else "en-IN")
        )
    }

    private val translationSchema = Schema.obj(
        properties = mapOf(
            "translatedText" to Schema.string(description = "Accurate, natural translation in the requested target language"),
            "pronunciation" to Schema.string(description = "Easy Romanized phonetic pronunciation guide for speaking aloud"),
            "spokenLanguageCode" to Schema.string(description = "BCP-47 locale tag for TTS such as ta-IN, en-IN, hi-IN, ja-JP, es-ES, fr-FR, ar-SA, de-DE")
        )
    )

    private fun buildTranslationConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = translationSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val fastTranslatorModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildTranslationConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primaryTranslatorModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildTranslationConfig(ThinkingLevel.LOW)
        )
    }

    suspend fun translateText(
        sourceText: String,
        targetLanguage: String
    ): TranslationResult {
        val prompt = """
            Translate the following text accurately and naturally into $targetLanguage.
            Also provide a simple Romanized phonetic pronunciation guide.
            Text to translate:
            $sourceText
        """.trimIndent()

        val attempts = listOf(
            Triple("gemini-3.5-flash-lite (translate)", { fastTranslatorModel }, 12_000L),
            Triple("gemini-4-hydrogen (translate)", { primaryTranslatorModel }, 15_000L)
        )

        var lastError: Exception? = null
        var rawJson = ""
        for ((label, provider, timeoutMs) in attempts) {
            try {
                rawJson = withTimeout(timeoutMs) {
                    val buf = StringBuilder()
                    provider().generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buf.append(delta)
                    }
                    buf.toString()
                }
                if (rawJson.isNotBlank()) break
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "$label timed out", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) throw e
                lastError = e
                Log.w(TAG, "$label transient error: ${e.message}")
            }
        }

        if (rawJson.isBlank()) {
            throw lastError ?: IllegalStateException("Translator AI returned an empty response.")
        }

        val json = JSONObject(rawJson)
        return TranslationResult(
            originalText = sourceText,
            translatedText = json.optString("translatedText", sourceText),
            pronunciation = json.optString("pronunciation", ""),
            targetLanguage = targetLanguage,
            spokenLanguageCode = json.optString("spokenLanguageCode", "en-IN")
        )
    }
}
