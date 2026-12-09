package com.example.control

import com.example.ai.JarvisCommandDecision
import com.example.ai.JarvisIntentType
import com.example.data.local.AutomationRoutineEntity
import com.example.data.local.LanguageMode
import com.example.data.local.SmartDeviceEntity

/**
 * Instant, deterministic on-device parser for explicit real Android hardware/app intents,
 * live system telemetry queries, and Room smart-home controls (English, Tamil, and Tanglish).
 * Open-ended questions, conversations, and world knowledge queries return null so they route
 * directly to Firebase AI Logic (Gemini).
 */
object LocalCommandRouter {

    private val DOTTED_JARVIS_REGEX = Regex("(?i)\\bj\\.?\\s*a\\.?\\s*r\\.?\\s*v\\.?\\s*i\\.?\\s*s\\.?")

    private val LEADING_FILLER_REGEX = Regex(
        "(?i)^(?:(?:hey|ok|okay|hi|hello)\\s+)?(?:jarvis|jarves|jarvish|ஜார்விஸ்|ஜாவிஸ்)?[,\\s.:!?-]*(?:please\\s+|can\\s+you\\s+|could\\s+you\\s+|kindly\\s+|boss\\s+)*"
    )

    fun parseDirectDeviceCommand(
        rawInput: String,
        languageMode: LanguageMode,
        devices: List<SmartDeviceEntity>,
        routines: List<AutomationRoutineEntity>
    ): JarvisCommandDecision? {
        val normalizedWake = rawInput.trim().replace(DOTTED_JARVIS_REGEX, "Jarvis")
        val cleaned = normalizedWake.replaceFirst(LEADING_FILLER_REGEX, "").trim()
        if (cleaned.isEmpty()) return null

        val text = cleaned
        val lower = text.lowercase()
        val isTamil = languageMode == LanguageMode.TAMIL_IN ||
            text.any { it in '\u0B80'..'\u0BFF' } ||
            listOf("pannu", "podu", "vai", "anuppu", "thira", "off pannu", "on pannu", "vilakku", "sollu")
                .any { it in lower }
        val lang = if (isTamil) "ta-IN" else "en-IN"

        fun reply(en: String, ta: String) = if (isTamil) ta else en

        // Avoid intercepting open-ended knowledge questions like "what is youtube" or "who invented telephone"
        val isKnowledgeQuestion = Regex("(?i)^(what\\s+is|what\\s+are|who\\s+is|who\\s+was|who\\s+invented|explain|tell\\s+me\\s+about|history\\s+of|why\\s+is|how\\s+does)\\b")
            .containsMatchIn(lower) &&
            !Regex("(?i)\\b(time|date|day|battery|charge|volume|status)\\b").containsMatchIn(lower)
        if (isKnowledgeQuestion) return null

        // 1. Live Device Telemetry (Time, Date, Battery, Daily Briefing)
        if (Regex("(?i)\\b(daily\\s+briefing|brief\\s+me|system\\s+report|status\\s+report|system\\s+status|full\\s+report)\\b").containsMatchIn(lower) ||
            "இன்றைய நிலை" in text
        ) {
            val activeCount = devices.count { it.isOn }
            val totalWatts = devices.filter { it.isOn }.sumOf { it.powerWatts }
            return decision(
                replyText = reply(
                    "Compiling Stark daily briefing, Boss.",
                    "இன்றைய முழு நிலை அறிக்கையை தயார் செய்கிறேன், பாஸ்."
                ),
                lang = lang,
                intent = JarvisIntentType.DEVICE_STATUS,
                target = "briefing:$activeCount:${devices.size}:$totalWatts",
                actionSummary = "Stark Daily Briefing"
            )
        }

        // 1b. Instant Offline Math Solver ("calculate 25 * 48", "15% of 2400", "120 + 450")
        val quickMath = evaluateSimpleMath(lower)
        if (quickMath != null) {
            val (exprLabel, resultStr) = quickMath
            return decision(
                replyText = reply(
                    "Boss, $exprLabel equals $resultStr.",
                    "பாஸ், $exprLabel விடை $resultStr."
                ),
                lang = lang,
                intent = JarvisIntentType.CHAT_RESPONSE,
                target = resultStr,
                actionSummary = "Calc: $resultStr"
            )
        }

        if (Regex("(?i)\\b(what\\s+time|current\\s+time|tell.*time|time\\s+now|time\\s+please)\\b").containsMatchIn(lower) ||
            lower == "time" ||
            "நேரம்" in text ||
            Regex("(?i)\\b(what.*date|today.*date|what\\s+day\\s+is|current\\s+date)\\b").containsMatchIn(lower) ||
            lower == "date" ||
            "தேதி" in text ||
            Regex("(?i)\\b(battery\\s+level|battery\\s+percent|battery\\s+status|check\\s+battery|how\\s+much\\s+battery)\\b").containsMatchIn(lower) ||
            "பேட்டரி" in text
        ) {
            return decision(
                replyText = reply("Reading live device telemetry, Boss.", "சாதன நிலையை சரிபார்க்கிறேன், பாஸ்."),
                lang = lang,
                intent = JarvisIntentType.DEVICE_STATUS,
                target = text,
                actionSummary = "Device Telemetry"
            )
        }

        // 2. Smart Home Automation Routines
        val matchedRoutine = routines.firstOrNull { r ->
            lower.contains(r.name.lowercase()) ||
                text.contains(r.tamilName) ||
                lower.contains(r.voiceTrigger.lowercase()) ||
                (r.iconKey == "morning" && (Regex("(?i)\\bgood\\s+morning\\b").containsMatchIn(lower) || "காலை" in text)) ||
                (r.iconKey == "movie" && (Regex("(?i)\\b(movie\\s+night|cinema\\s+mode)\\b").containsMatchIn(lower) || "சினிமா" in text)) ||
                (r.iconKey == "sleep" && (Regex("(?i)\\b(sleep\\s+mode|good\\s+night)\\b").containsMatchIn(lower) || "இரவு" in text)) ||
                (r.iconKey == "shield" && (Regex("(?i)\\b(away\\s+mode|away\\s+shield|security\\s+mode)\\b").containsMatchIn(lower) || "பாதுகாப்பு நிலை" in text))
        }
        if (matchedRoutine != null) {
            return decision(
                replyText = reply(
                    "Engaging ${matchedRoutine.name} protocol, Boss.",
                    "${matchedRoutine.tamilName} தானியங்கி செயல்பாட்டை இயக்குகிறேன், பாஸ்."
                ),
                lang = lang,
                intent = JarvisIntentType.RUN_ROUTINE,
                target = matchedRoutine.name,
                deviceState = "ON",
                routineName = matchedRoutine.name,
                actionSummary = "${matchedRoutine.name} Protocol"
            )
        }

        // 3. YouTube
        if (Regex("(?i)\\byoutube\\b").containsMatchIn(lower) || "யூடியூப்" in text) {
            val query = text
                .replace(Regex("(?i)\\b(open|launch|start|play|search|watch|find|on|in|for|and|la|youtube|video|videos|song|songs|podu|thira)\\b"), " ")
                .replace("யூடியூப்", " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            return decision(
                replyText = if (query.isNotBlank()) {
                    reply("Searching YouTube for $query, Boss.", "யூடியூபில் $query தேடுகிறேன், பாஸ்.")
                } else {
                    reply("Launching YouTube, Boss.", "யூடியூப் செயலியை திறக்கிறேன், பாஸ்.")
                },
                lang = lang,
                intent = JarvisIntentType.OPEN_YOUTUBE,
                target = query,
                actionSummary = if (query.isNotBlank()) "YouTube: $query" else "Open YouTube"
            )
        }

        // 4. Instagram
        if (Regex("(?i)\\b(instagram|insta)\\b").containsMatchIn(lower) || "இன்ஸ்டா" in text) {
            val handle = Regex("@([A-Za-z0-9._]+)").find(text)?.groupValues?.getOrNull(1).orEmpty()
            return decision(
                replyText = reply("Launching Instagram, Boss.", "இன்ஸ்டாகிராம் செயலியை திறக்கிறேன், பாஸ்."),
                lang = lang,
                intent = JarvisIntentType.OPEN_INSTAGRAM,
                target = handle,
                actionSummary = if (handle.isNotBlank()) "Instagram @$handle" else "Open Instagram"
            )
        }

        // 5. WhatsApp
        if (Regex("(?i)\\bwhatsapp\\b").containsMatchIn(lower) || "வாட்ஸ்அப்" in text) {
            val phone = Regex("\\+?\\d[\\d\\s-]{6,}").find(text)?.value.orEmpty()
            val cleanedMsg = text
                .replace(Regex("(?i)\\b(open|launch|send|a|whatsapp|message|msg|to|on|la|ku|anuppu|thira)\\b"), " ")
                .replace("வாட்ஸ்அப்", " ")
                .replace(phone, " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            return decision(
                replyText = reply("Opening WhatsApp communication channel, Boss.", "வாட்ஸ்அப் செய்தியை திறக்கிறேன், பாஸ்."),
                lang = lang,
                intent = JarvisIntentType.OPEN_WHATSAPP,
                target = phone,
                message = cleanedMsg,
                actionSummary = "WhatsApp Uplink"
            )
        }

        // 6. Phone Call / Dialer
        if (Regex("(?i)\\b(call|dial|ring|phone\\s+dialer|open\\s+phone)\\b").containsMatchIn(lower) ||
            "அழைப்பு" in text || "கால்" in text
        ) {
            val phone = Regex("\\+?\\d[\\d\\s-]{2,}").find(text)?.value.orEmpty()
            val contactName = text
                .replace(Regex("(?i)\\b(make|a|phone|call|dial|ring|to|ku|pannu|open|dialer)\\b"), " ")
                .replace("அழைப்பு", " ")
                .replace("கால்", " ")
                .replace(phone, " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            val target = phone.ifBlank { contactName }
            return decision(
                replyText = if (target.isNotBlank()) {
                    reply("Opening phone dialer for $target, Boss.", "$target அழைப்பை தயார் செய்கிறேன், பாஸ்.")
                } else {
                    reply("Opening phone dialer, Boss.", "தொலைபேசி டயலரை திறக்கிறேன், பாஸ்.")
                },
                lang = lang,
                intent = JarvisIntentType.MAKE_CALL,
                target = target,
                actionSummary = if (target.isNotBlank()) "Dial: $target" else "Phone Dialer"
            )
        }

        // 7. SMS / Text Message
        if (Regex("(?i)\\b(sms|text\\s+message|send\\s+message|send\\s+text)\\b").containsMatchIn(lower) ||
            "குறுஞ்செய்தி" in text
        ) {
            val phone = Regex("\\+?\\d[\\d\\s-]{2,}").find(text)?.value.orEmpty()
            val msg = text
                .replace(Regex("(?i)\\b(send|open|sms|text|message|to|anuppu)\\b"), " ")
                .replace("குறுஞ்செய்தி", " ")
                .replace(phone, " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            return decision(
                replyText = reply("SMS composer ready, Boss.", "குறுஞ்செய்தி அனுப்ப தயார் செய்துள்ளேன், பாஸ்."),
                lang = lang,
                intent = JarvisIntentType.SEND_SMS,
                target = phone,
                message = msg,
                actionSummary = "SMS Composer"
            )
        }

        // 8. Flashlight / Torch
        if (Regex("(?i)\\b(flashlight|flash\\s*light|torch|camera\\s*light)\\b").containsMatchIn(lower) ||
            Regex("(?i)\\b(turn\\s+(?:on|off)\\s+(?:the\\s+)?flash|flash\\s+(?:on|off)|switch\\s+(?:on|off)\\s+(?:the\\s+)?flash)\\b").containsMatchIn(lower) ||
            "டார்ச்" in text
        ) {
            val state = when {
                Regex("(?i)\\b(off|stop|disable|close)\\b").containsMatchIn(lower) || "அணை" in text -> "OFF"
                Regex("(?i)\\b(on|start|enable|open)\\b").containsMatchIn(lower) || "ஆன்" in text -> "ON"
                else -> "TOGGLE"
            }
            return decision(
                replyText = reply("Adjusting auxiliary torch beam, Boss.", "டார்ச் ஒளியை மாற்றுகிறேன், பாஸ்."),
                lang = lang,
                intent = JarvisIntentType.TOGGLE_FLASHLIGHT,
                deviceState = state,
                actionSummary = "Flashlight $state"
            )
        }

        // 9. Volume Control
        if (Regex("(?i)\\b(volume|mute|unmute|louder|quieter|silent\\s+mode|sound\\s+up|sound\\s+down|increase\\s+sound|decrease\\s+sound|full\\s+sound)\\b").containsMatchIn(lower) ||
            "சத்தம்" in text
        ) {
            val explicitPct = Regex("\\b(\\d{1,3})\\b").find(lower)?.groupValues?.getOrNull(1)
            val dir = when {
                explicitPct != null -> explicitPct
                "unmute" in lower -> "unmute"
                "mute" in lower || "silent" in lower -> "mute"
                "max" in lower || "full" in lower || "100" in lower -> "max"
                "down" in lower || "low" in lower || "decrease" in lower || "quiet" in lower || "reduce" in lower || "குறை" in text -> "down"
                else -> "up"
            }
            return decision(
                replyText = reply("Adjusting audio volume, Boss.", "ஒலி அளவை மாற்றுகிறேன், பாஸ்."),
                lang = lang,
                intent = JarvisIntentType.ADJUST_VOLUME,
                target = dir,
                actionSummary = "Volume: $dir"
            )
        }

        // 10. Timer
        if (Regex("(?i)\\b(timer|countdown)\\b").containsMatchIn(lower) || "டைமர்" in text) {
            val duration = Regex("(?i)\\d+\\s*(?:hours?|hrs?|minutes?|mins?|seconds?|secs?|மணி|நிமிடம்|விநாடி)?")
                .find(text)?.value?.trim().orEmpty().ifBlank { "1 minute" }
            return decision(
                replyText = reply("Starting a $duration timer, Boss.", "$duration டைமர் அமைக்கிறேன், பாஸ்."),
                lang = lang,
                intent = JarvisIntentType.SET_TIMER,
                target = duration,
                message = "Jarvis Boss Timer",
                actionSummary = "Timer: $duration"
            )
        }

        // 11. Alarm
        if (Regex("(?i)\\b(alarm|wake\\s+me\\s+up)\\b").containsMatchIn(lower) || "அலாரம்" in text) {
            val time = Regex("(?i)(\\d{1,2}(?:[:.]\\d{2})?\\s*(?:am|pm|a\\.m\\.|p\\.m\\.)?)")
                .find(text)?.value?.trim().orEmpty().ifBlank { "07:00 AM" }
            return decision(
                replyText = reply("Scheduling alarm for $time, Boss.", "$time மணிக்கு அலாரம் அமைக்கிறேன், பாஸ்."),
                lang = lang,
                intent = JarvisIntentType.SET_ALARM,
                target = time,
                message = "Jarvis Boss Alert",
                actionSummary = "Alarm $time"
            )
        }

        // 12. Navigation / Google Maps
        if (Regex("(?i)\\b(navigate\\s+to|directions\\s+to|route\\s+to|open\\s+maps|google\\s+maps|launch\\s+maps)\\b").containsMatchIn(lower)) {
            val dest = text
                .replace(Regex("(?i)\\b(open|launch|google|maps|navigate|directions|route|show|me|to|on)\\b"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            return decision(
                replyText = if (dest.isNotBlank()) {
                    reply("Opening navigation to $dest, Boss.", "$dest வழித்தடத்தை வரைபடத்தில் திறக்கிறேன், பாஸ்.")
                } else {
                    reply("Opening Google Maps, Boss.", "கூகுள் மேப்ஸை திறக்கிறேன், பாஸ்.")
                },
                lang = lang,
                intent = JarvisIntentType.OPEN_APP,
                target = if (dest.isNotBlank()) "maps:$dest" else "maps",
                actionSummary = if (dest.isNotBlank()) "Navigate: $dest" else "Open Maps"
            )
        }

        // 13. System Settings (Wi-Fi, Bluetooth, Brightness, Battery, Airplane, Location, General)
        if (Regex("(?i)\\b(wi-?fi|bluetooth|brightness|display\\s+settings|sound\\s+settings|battery\\s+settings|airplane\\s+mode|flight\\s+mode|location\\s+settings|gps\\s+settings|settings)\\b").containsMatchIn(lower) ||
            "அமைப்புகள்" in text
        ) {
            val section = when {
                "wifi" in lower || "wi-fi" in lower -> "wifi"
                "bluetooth" in lower -> "bluetooth"
                "display" in lower || "brightness" in lower -> "display"
                "sound" in lower -> "sound"
                "battery" in lower -> "battery"
                "airplane" in lower || "flight" in lower -> "airplane"
                "location" in lower || "gps" in lower -> "location"
                else -> "general"
            }
            return decision(
                replyText = reply("Opening $section settings, Boss.", "அமைப்புகள் பகுதியை திறக்கிறேன், பாஸ்."),
                lang = lang,
                intent = JarvisIntentType.OPEN_SETTINGS,
                target = section,
                actionSummary = "Settings: $section"
            )
        }

        // 14. Web Search / Google Search
        val searchMatch = Regex("(?i)^(?:google|search\\s+(?:google\\s+)?(?:for\\s+)?|look\\s+up|find\\s+online)\\s+(.+)$")
            .find(text)
        if (searchMatch != null) {
            val query = searchMatch.groupValues[1].trim()
            if (query.isNotBlank()) {
                return decision(
                    replyText = reply("Searching the web for $query, Boss.", "இணையத்தில் $query தேடுகிறேன், பாஸ்."),
                    lang = lang,
                    intent = JarvisIntentType.WEB_SEARCH,
                    target = query,
                    actionSummary = "Web: ${query.take(22)}"
                )
            }
        }

        // 15. Direct App Launch ("open camera", "take a photo", "open chrome", "open calculator", "play music", etc.)
        if (Regex("(?i)\\b(take\\s+a?\\s*(photo|picture|selfie)|open\\s+camera|launch\\s+camera)\\b").containsMatchIn(lower) ||
            lower == "camera"
        ) {
            return decision(
                replyText = reply("Activating camera system, Boss.", "கேமராவை திறக்கிறேன், பாஸ்."),
                lang = lang,
                intent = JarvisIntentType.OPEN_APP,
                target = "camera",
                actionSummary = "Open Camera"
            )
        }

        if (Regex("(?i)\\b(play\\s+music|open\\s+music|open\\s+spotify|launch\\s+spotify)\\b").containsMatchIn(lower)) {
            return decision(
                replyText = reply("Launching music system, Boss.", "இசை செயலியை திறக்கிறேன், பாஸ்."),
                lang = lang,
                intent = JarvisIntentType.OPEN_APP,
                target = "spotify",
                actionSummary = "Open Music"
            )
        }

        // 15b. "Play <song/video>" -> YouTube search directly
        val playMediaMatch = Regex("(?i)^play\\s+(.+)$").find(text)
        if (playMediaMatch != null) {
            val songQuery = playMediaMatch.groupValues[1]
                .replace(Regex("(?i)\\b(song|songs|video|videos|please)\\b"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (songQuery.isNotBlank() && !songQuery.equals("store", ignoreCase = true)) {
                return decision(
                    replyText = reply("Playing $songQuery on YouTube, Boss.", "யூடியூபில் $songQuery இயக்குகிறேன், பாஸ்."),
                    lang = lang,
                    intent = JarvisIntentType.OPEN_YOUTUBE,
                    target = songQuery,
                    actionSummary = "YouTube: ${songQuery.take(20)}"
                )
            }
        }

        val openAppMatch = Regex("(?i)^(?:open|launch|start|run)\\s+(.+)$").find(text)
        if (openAppMatch != null) {
            val requested = openAppMatch.groupValues[1]
                .replace(Regex("(?i)\\b(the|my|app|application|please)\\b"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            val reqLower = requested.lowercase()
            val isSmartDeviceWord = listOf("light", "lights", "fan", "ac", "door", "lock", "tv", "routine", "mode")
                .any { it in reqLower }
            val knownApp = listOf(
                "chrome", "browser", "gmail", "email", "mail", "calculator", "calc",
                "calendar", "gallery", "photos", "contacts", "messages", "play store",
                "playstore", "clock", "spotify", "music", "telegram", "facebook",
                "twitter", "x", "netflix", "amazon", "flipkart", "google", "camera", "maps",
                "snapchat", "paytm", "phonepe", "gpay", "google pay", "zomato", "swiggy",
                "uber", "ola", "discord", "linkedin", "reddit", "pinterest", "prime video",
                "hotstar", "jiocinema", "files", "notes", "keep", "drive", "meet", "zoom",
                "phone", "dialer"
            ).any { reqLower == it || reqLower.contains(it) } ||
                requested.matches(Regex("^[a-zA-Z0-9-]+\\.[a-zA-Z]{2,}(/.*)?$"))

            if (!isSmartDeviceWord && requested.isNotBlank() && (knownApp || requested.split(" ").size <= 2)) {
                return decision(
                    replyText = reply("Launching $requested, Boss.", "$requested செயலியை திறக்கிறேன், பாஸ்."),
                    lang = lang,
                    intent = JarvisIntentType.OPEN_APP,
                    target = requested,
                    actionSummary = "Open $requested"
                )
            }
        }

        // 16. Control All Smart Home Devices / Room
        val wantsOff = Regex("(?i)\\b(off|stop|shut|close|disable|power\\s+down|turn\\s+off|switch\\s+off)\\b").containsMatchIn(lower) ||
            "அணை" in text || "நிறுத்து" in text || "ஆஃப்" in text
        val wantsOn = Regex("(?i)\\b(on|start|enable|power\\s+up|turn\\s+on|switch\\s+on|podu|vai)\\b").containsMatchIn(lower) ||
            "ஆன்" in text || "இயக்கு" in text || "போடு" in text

        if ((Regex("(?i)\\b(all|everything)\\b").containsMatchIn(lower) || "அனைத்து" in text) && (wantsOn || wantsOff)) {
            val room = when {
                "living" in lower || "hall" in lower -> "Living Room"
                "bedroom" in lower -> "Bedroom"
                "kitchen" in lower -> "Kitchen"
                "security" in lower -> "Security"
                else -> "ALL"
            }
            val stateStr = if (wantsOff && !wantsOn) "OFF" else "ON"
            return decision(
                replyText = if (stateStr == "ON") {
                    reply("Powering up $room smart devices, Boss.", "ஸ்மார்ட் சாதனங்களை இயக்குகிறேன், பாஸ்.")
                } else {
                    reply("Powering down $room smart devices, Boss.", "ஸ்மார்ட் சாதனங்களை அணைக்கிறேன், பாஸ்.")
                },
                lang = lang,
                intent = JarvisIntentType.CONTROL_ALL_DEVICES,
                target = room,
                deviceState = stateStr,
                roomFilter = room,
                actionSummary = "$room -> $stateStr"
            )
        }

        // 17. Specific Smart Home Device Match (English + Tamil + Tanglish + User-Added Devices)
        val matchedDevice = devices.firstOrNull { d ->
            lower.contains(d.name.lowercase()) || text.contains(d.tamilName)
        } ?: devices.firstOrNull { d ->
            when (d.deviceType) {
                "AC" -> Regex("(?i)\\b(ac|a\\.c\\.|air\\s*conditioner|cooling)\\b").containsMatchIn(lower) || "ஏசி" in text
                "FAN" -> Regex("(?i)\\b(fan|ceiling\\s*fan)\\b").containsMatchIn(lower) || "மின்விசிறி" in text
                "TV" -> Regex("(?i)\\b(tv|television|smart\\s*tv)\\b").containsMatchIn(lower) || "டிவி" in text
                "LOCK" -> Regex("(?i)\\b(lock|unlock|door\\s*lock|main\\s*door)\\b").containsMatchIn(lower) || "பூட்டு" in text || "கதவு" in text
                "CAMERA" -> Regex("(?i)\\b(security\\s*cam|cctv|perimeter\\s*cam)\\b").containsMatchIn(lower) || "பாதுகாப்பு கேமரா" in text
                "LIGHT" -> {
                    val isLightWord = Regex("(?i)\\b(light|lights|lamp|bulb|vilakku)\\b").containsMatchIn(lower) || "விளக்கு" in text
                    if (!isLightWord) false
                    else if ("kitchen" in lower || "சமையலறை" in text) d.room.equals("Kitchen", ignoreCase = true)
                    else d.room.equals("Living Room", ignoreCase = true)
                }
                else -> false
            }
        }

        if (matchedDevice != null) {
            val numberMatch = Regex("\\b(\\d{1,3})\\b").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val desiredState = when {
                "unlock" in lower -> "OFF"
                matchedDevice.deviceType == "LOCK" && Regex("(?i)\\block\\b").containsMatchIn(lower) && !wantsOff -> "ON"
                wantsOff && !wantsOn -> "OFF"
                wantsOn || numberMatch != null -> "ON"
                else -> "TOGGLE"
            }
            val levelText = if (numberMatch != null) " to $numberMatch${matchedDevice.unitLabel}" else ""
            return decision(
                replyText = reply(
                    "${matchedDevice.name} switched ${if (desiredState == "OFF") "off" else "on"}$levelText, Boss.",
                    "${matchedDevice.tamilName} ${if (desiredState == "OFF") "அணைக்கப்பட்டது" else "இயக்கப்பட்டது"}, பாஸ்."
                ),
                lang = lang,
                intent = JarvisIntentType.CONTROL_SMART_DEVICE,
                target = matchedDevice.name,
                deviceName = matchedDevice.name,
                deviceState = desiredState,
                deviceLevel = numberMatch,
                actionSummary = "${matchedDevice.name} -> $desiredState"
            )
        }

        return null
    }

    private fun decision(
        replyText: String,
        lang: String,
        intent: JarvisIntentType,
        target: String = "",
        message: String = "",
        deviceName: String = "",
        deviceState: String = "NONE",
        deviceLevel: Int? = null,
        roomFilter: String = "",
        routineName: String = "",
        actionSummary: String
    ) = JarvisCommandDecision(
        replyText = replyText,
        spokenLanguage = lang,
        intentType = intent,
        target = target,
        message = message,
        deviceName = deviceName,
        deviceState = deviceState,
        deviceLevel = deviceLevel,
        roomFilter = roomFilter,
        routineName = routineName,
        actionSummary = actionSummary
    )

    private fun evaluateSimpleMath(lower: String): Pair<String, String>? {
        val pctMatch = Regex("(?i)(\\d+(?:\\.\\d+)?)\\s*(?:%|percent)\\s+of\\s+(\\d+(?:\\.\\d+)?)").find(lower)
        if (pctMatch != null) {
            val p = pctMatch.groupValues[1].toDoubleOrNull() ?: return null
            val total = pctMatch.groupValues[2].toDoubleOrNull() ?: return null
            val ans = (p / 100.0) * total
            return "${pctMatch.groupValues[1]} percent of ${pctMatch.groupValues[2]}" to formatMathNumber(ans)
        }

        val opMatch = Regex("(?i)(?:calculate|what\\s+is|solve|compute)?\\s*(\\d+(?:\\.\\d+)?)\\s*(\\+|-|\\*|x|×|/|÷|plus|minus|times|multiplied\\s+by|divided\\s+by)\\s*(\\d+(?:\\.\\d+)?)").find(lower)
            ?: return null
        val a = opMatch.groupValues[1].toDoubleOrNull() ?: return null
        val rawOp = opMatch.groupValues[2].lowercase().trim()
        val b = opMatch.groupValues[3].toDoubleOrNull() ?: return null

        val ans = when {
            rawOp == "+" || rawOp == "plus" -> a + b
            rawOp == "-" || rawOp == "minus" -> a - b
            rawOp == "*" || rawOp == "x" || rawOp == "×" || rawOp.startsWith("multipl") || rawOp == "times" -> a * b
            rawOp == "/" || rawOp == "÷" || rawOp.startsWith("divid") -> if (b != 0.0) a / b else return null
            else -> return null
        }
        val sym = when {
            rawOp == "+" || rawOp == "plus" -> "+"
            rawOp == "-" || rawOp == "minus" -> "-"
            rawOp == "/" || rawOp == "÷" || rawOp.startsWith("divid") -> "÷"
            else -> "×"
        }
        return "${opMatch.groupValues[1]} $sym ${opMatch.groupValues[3]}" to formatMathNumber(ans)
    }

    private fun formatMathNumber(value: Double): String {
        return if (value % 1.0 == 0.0 && value in -1e12..1e12) {
            value.toLong().toString()
        } else {
            String.format(java.util.Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
        }
    }
}
