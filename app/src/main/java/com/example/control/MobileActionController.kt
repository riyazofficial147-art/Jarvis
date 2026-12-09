package com.example.control

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "MobileActionController"

data class DeviceTelemetry(
    val batteryPercent: Int = 85,
    val isCharging: Boolean = false,
    val networkLabel: String = "ONLINE",
    val mediaVolumePercent: Int = 70,
    val torchEnabled: Boolean = false,
    val torchAvailable: Boolean = false
)

data class ActionExecutionResult(
    val succeeded: Boolean,
    val summary: String,
    val spokenOverride: String? = null,
    val launchIntent: Intent? = null
)

class MobileActionController(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var torchEnabledState = false

    fun readTelemetry(): DeviceTelemetry {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, 85) ?: 85
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (scale > 0) (level * 100) / scale else 85
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNet = cm.activeNetwork
        val caps = if (activeNet != null) cm.getNetworkCapabilities(activeNet) else null
        val netLabel = when {
            caps == null -> "OFFLINE"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WI-FI"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "5G/LTE"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "LAN"
            else -> "ONLINE"
        }

        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val volPct = ((curVol * 100f) / maxVol).toInt().coerceIn(0, 100)

        return DeviceTelemetry(
            batteryPercent = pct.coerceIn(0, 100),
            isCharging = charging,
            networkLabel = netLabel,
            mediaVolumePercent = volPct,
            torchEnabled = torchEnabledState,
            torchAvailable = findFlashCameraId() != null
        )
    }

    fun buildDeviceStatusReport(query: String, isTamil: Boolean): ActionExecutionResult {
        val telemetry = readTelemetry()
        val lower = query.lowercase()
        val now = Date()
        val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(now)
        val dateFmt = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.getDefault()).format(now)

        return when {
            query.startsWith("briefing:") -> {
                val parts = query.split(":")
                val activeNodes = parts.getOrNull(1)?.toIntOrNull() ?: 0
                val totalNodes = parts.getOrNull(2)?.toIntOrNull() ?: 0
                val watts = parts.getOrNull(3)?.toIntOrNull() ?: 0
                val chargeNote = if (telemetry.isCharging) "charging" else "on battery"
                val spoken = if (isTamil) {
                    "வணக்கம் பாஸ். இன்றைய தேதி $dateFmt, நேரம் $timeFmt. பேட்டரி ${telemetry.batteryPercent} சதவீதம், நெட்வொர்க் ${telemetry.networkLabel}. ஸ்மார்ட் ஹோமில் $activeNodes சாதனங்கள் இயங்குகின்றன, மொத்த மின் பயன்பாடு $watts வாட்ஸ்."
                } else {
                    "Stark Daily Briefing, Boss. Today is $dateFmt, time $timeFmt. Battery is at ${telemetry.batteryPercent} percent $chargeNote on ${telemetry.networkLabel}. Smart home has $activeNodes of $totalNodes nodes active drawing $watts watts. All systems nominal."
                }
                ActionExecutionResult(
                    succeeded = true,
                    summary = "Briefing • $timeFmt • $activeNodes/$totalNodes Active",
                    spokenOverride = spoken
                )
            }
            "time" in lower || "நேரம்" in query -> {
                val spoken = if (isTamil) {
                    "பாஸ், தற்போதைய நேரம் $timeFmt."
                } else {
                    "The current time is $timeFmt, Boss."
                }
                ActionExecutionResult(true, "Time: $timeFmt", spoken)
            }
            "date" in lower || "day" in lower || "தேதி" in query -> {
                val spoken = if (isTamil) {
                    "பாஸ், இன்றைய தேதி $dateFmt."
                } else {
                    "Today is $dateFmt, Boss."
                }
                ActionExecutionResult(true, "Date: $dateFmt", spoken)
            }
            "battery" in lower || "charge" in lower || "பேட்டரி" in query -> {
                val chargeEn = if (telemetry.isCharging) "and currently charging" else "on battery power"
                val spoken = if (isTamil) {
                    "பாஸ், பேட்டரி அளவு ${telemetry.batteryPercent} சதவீதம் உள்ளது."
                } else {
                    "Battery is at ${telemetry.batteryPercent} percent $chargeEn, Boss."
                }
                ActionExecutionResult(true, "Battery: ${telemetry.batteryPercent}%", spoken)
            }
            else -> {
                val spoken = if (isTamil) {
                    "பாஸ், நேரம் $timeFmt. பேட்டரி ${telemetry.batteryPercent} சதவீதம், நெட்வொர்க் ${telemetry.networkLabel}."
                } else {
                    "Time is $timeFmt, Boss. Battery at ${telemetry.batteryPercent} percent, network ${telemetry.networkLabel}, volume ${telemetry.mediaVolumePercent} percent."
                }
                ActionExecutionResult(
                    true,
                    "BAT ${telemetry.batteryPercent}% • ${telemetry.networkLabel} • $timeFmt",
                    spoken
                )
            }
        }
    }

    fun dialPhone(target: String): ActionExecutionResult {
        val cleaned = target.filter { it.isDigit() || it == '+' }
        val uri = if (cleaned.isNotBlank()) Uri.parse("tel:$cleaned") else Uri.parse("tel:")
        val intent = Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntent(
            intent = intent,
            successSummary = if (target.isNotBlank()) "Dialer ready: $target" else "Phone dialer opened"
        )
    }

    fun composeSms(target: String, message: String): ActionExecutionResult {
        val cleaned = target.filter { it.isDigit() || it == '+' }
        val uri = Uri.parse("smsto:$cleaned")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            if (message.isNotBlank()) {
                putExtra("sms_body", message)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val res = launchIntent(
            intent = intent,
            successSummary = if (target.isNotBlank()) "SMS composer ready for $target" else "SMS composer opened"
        )
        if (res.succeeded) return res

        val fallback = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntent(fallback, "Messages app opened")
    }

    fun openWhatsApp(target: String, message: String): ActionExecutionResult {
        val digits = target.filter { it.isDigit() }
        if (digits.length >= 7) {
            val encodedText = if (message.isNotBlank()) "?text=${Uri.encode(message)}" else ""
            val url = "https://wa.me/$digits$encodedText"
            val waIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val res = launchIntent(waIntent, "WhatsApp chat ready: $target")
            if (res.succeeded) return res
        }

        if (message.isNotBlank()) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, message)
                setPackage("com.whatsapp")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val direct = launchIntent(sendIntent, "WhatsApp message prepared")
            if (direct.succeeded) return direct
        }

        val launch = context.packageManager.getLaunchIntentForPackage("com.whatsapp")
            ?: context.packageManager.getLaunchIntentForPackage("com.whatsapp.w4b")
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return launchIntent(launch, "WhatsApp launched")
        }

        val webUrl = if (message.isNotBlank()) {
            "https://wa.me/?text=${Uri.encode(message)}"
        } else {
            "https://web.whatsapp.com"
        }
        val webFallback = Intent(Intent.ACTION_VIEW, Uri.parse(webUrl))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntent(webFallback, "WhatsApp web opened")
    }

    fun openYouTube(query: String): ActionExecutionResult {
        if (query.isNotBlank()) {
            val searchUri = Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}")
            val appIntent = Intent(Intent.ACTION_VIEW, searchUri).apply {
                setPackage("com.google.android.youtube")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val appRes = launchIntent(appIntent, "YouTube searching: $query")
            if (appRes.succeeded) return appRes

            val webIntent = Intent(Intent.ACTION_VIEW, searchUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return launchIntent(webIntent, "YouTube search opened: $query")
        }

        val launch = context.packageManager.getLaunchIntentForPackage("com.google.android.youtube")
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return launchIntent(launch, "YouTube launched")
        }

        val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntent(fallback, "YouTube opened in browser")
    }

    fun openInstagram(target: String): ActionExecutionResult {
        val handle = target.trim().removePrefix("@")
        if (handle.isNotBlank()) {
            val uri = Uri.parse("https://www.instagram.com/${Uri.encode(handle)}/")
            val appIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.instagram.android")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val appRes = launchIntent(appIntent, "Instagram opened: @$handle")
            if (appRes.succeeded) return appRes

            val webIntent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return launchIntent(webIntent, "Instagram web opened: @$handle")
        }

        val launch = context.packageManager.getLaunchIntentForPackage("com.instagram.android")
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return launchIntent(launch, "Instagram launched")
        }

        val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntent(fallback, "Instagram opened in browser")
    }

    fun searchWeb(query: String): ActionExecutionResult {
        val cleaned = query.trim()
        val url = if (cleaned.startsWith("http://") || cleaned.startsWith("https://")) {
            cleaned
        } else if (cleaned.matches(Regex("^[a-zA-Z0-9-]+\\.[a-zA-Z]{2,}(/.*)?$"))) {
            "https://$cleaned"
        } else {
            "https://www.google.com/search?q=${Uri.encode(cleaned)}"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntent(intent, "Web search: ${cleaned.take(28)}")
    }

    fun openMaps(destination: String): ActionExecutionResult {
        val cleaned = destination.trim()
        val geoUri = if (cleaned.isNotBlank()) {
            Uri.parse("geo:0,0?q=${Uri.encode(cleaned)}")
        } else {
            Uri.parse("geo:0,0?q=")
        }
        val mapIntent = Intent(Intent.ACTION_VIEW, geoUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val res = launchIntent(
            mapIntent,
            if (cleaned.isNotBlank()) "Maps navigating: $cleaned" else "Maps opened"
        )
        if (res.succeeded) return res

        val webUrl = if (cleaned.isNotBlank()) {
            "https://www.google.com/maps/search/?api=1&query=${Uri.encode(cleaned)}"
        } else {
            "https://maps.google.com"
        }
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntent(webIntent, "Google Maps opened in browser")
    }

    fun openAppByName(appName: String): ActionExecutionResult {
        val raw = appName.trim()
        val normalized = raw.lowercase()
        return when {
            "youtube" in normalized -> openYouTube("")
            "instagram" in normalized || normalized == "insta" -> openInstagram("")
            "whatsapp" in normalized -> openWhatsApp("", "")
            "camera" in normalized || "selfie" in normalized || "photo" in normalized && "photos" !in normalized -> {
                val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                launchIntent(intent, "Camera system active")
            }
            "map" in normalized -> openMaps("")
            "chrome" in normalized || "browser" in normalized -> {
                launchPackageOrCategoryOrWeb(
                    packages = listOf("com.android.chrome"),
                    category = Intent.CATEGORY_APP_BROWSER,
                    webFallback = "https://www.google.com",
                    label = "Browser"
                )
            }
            "gmail" in normalized || "mail" in normalized -> {
                launchPackageOrCategoryOrWeb(
                    packages = listOf("com.google.android.gm"),
                    category = Intent.CATEGORY_APP_EMAIL,
                    webFallback = "https://mail.google.com",
                    label = "Email"
                )
            }
            "calculator" in normalized || "calc" in normalized -> {
                launchPackageOrCategoryOrWeb(
                    packages = listOf("com.google.android.calculator", "com.android.calculator2"),
                    category = Intent.CATEGORY_APP_CALCULATOR,
                    webFallback = "https://www.google.com/search?q=calculator",
                    label = "Calculator"
                )
            }
            "calendar" in normalized -> {
                launchPackageOrCategoryOrWeb(
                    packages = listOf("com.google.android.calendar"),
                    category = Intent.CATEGORY_APP_CALENDAR,
                    webFallback = "https://calendar.google.com",
                    label = "Calendar"
                )
            }
            "gallery" in normalized || "photos" in normalized -> {
                launchPackageOrCategoryOrWeb(
                    packages = listOf("com.google.android.apps.photos"),
                    category = Intent.CATEGORY_APP_GALLERY,
                    webFallback = "https://photos.google.com",
                    label = "Photos & Gallery"
                )
            }
            "contact" in normalized -> {
                launchPackageOrCategoryOrWeb(
                    packages = emptyList(),
                    category = Intent.CATEGORY_APP_CONTACTS,
                    webFallback = "https://contacts.google.com",
                    label = "Contacts"
                )
            }
            "message" in normalized || "sms" in normalized -> {
                launchPackageOrCategoryOrWeb(
                    packages = emptyList(),
                    category = Intent.CATEGORY_APP_MESSAGING,
                    webFallback = null,
                    label = "Messages"
                )
            }
            "play store" in normalized || "playstore" in normalized || "store" in normalized -> {
                launchPackageOrCategoryOrWeb(
                    packages = listOf("com.android.vending"),
                    category = Intent.CATEGORY_APP_MARKET,
                    webFallback = "https://play.google.com/store",
                    label = "Play Store"
                )
            }
            "spotify" in normalized || "music" in normalized -> {
                launchPackageOrCategoryOrWeb(
                    packages = listOf("com.spotify.music"),
                    category = Intent.CATEGORY_APP_MUSIC,
                    webFallback = "https://open.spotify.com",
                    label = "Spotify / Music"
                )
            }
            "telegram" in normalized -> {
                launchPackageOrCategoryOrWeb(
                    packages = listOf("org.telegram.messenger"),
                    category = null,
                    webFallback = "https://web.telegram.org",
                    label = "Telegram"
                )
            }
            "facebook" in normalized -> {
                launchPackageOrCategoryOrWeb(
                    packages = listOf("com.facebook.katana"),
                    category = null,
                    webFallback = "https://www.facebook.com",
                    label = "Facebook"
                )
            }
            "twitter" in normalized || normalized == "x" -> {
                launchPackageOrCategoryOrWeb(
                    packages = listOf("com.twitter.android"),
                    category = null,
                    webFallback = "https://x.com",
                    label = "X / Twitter"
                )
            }
            "netflix" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("com.netflix.mediaclient"),
                category = null,
                webFallback = "https://www.netflix.com",
                label = "Netflix"
            )
            "amazon" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("in.amazon.mShop.android.shopping", "com.amazon.mShop.android.shopping"),
                category = null,
                webFallback = "https://www.amazon.in",
                label = "Amazon"
            )
            "flipkart" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("com.flipkart.android"),
                category = null,
                webFallback = "https://www.flipkart.com",
                label = "Flipkart"
            )
            "snapchat" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("com.snapchat.android"),
                category = null,
                webFallback = "https://web.snapchat.com",
                label = "Snapchat"
            )
            "paytm" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("net.one97.paytm"),
                category = null,
                webFallback = "https://paytm.com",
                label = "Paytm"
            )
            "phonepe" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("com.phonepe.app"),
                category = null,
                webFallback = "https://www.phonepe.com",
                label = "PhonePe"
            )
            "gpay" in normalized || "google pay" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("com.google.android.apps.nbu.paisa.user"),
                category = null,
                webFallback = "https://pay.google.com",
                label = "Google Pay"
            )
            "zomato" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("com.application.zomato"),
                category = null,
                webFallback = "https://www.zomato.com",
                label = "Zomato"
            )
            "swiggy" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("in.swiggy.android"),
                category = null,
                webFallback = "https://www.swiggy.com",
                label = "Swiggy"
            )
            "uber" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("com.ubercab"),
                category = null,
                webFallback = "https://m.uber.com",
                label = "Uber"
            )
            "discord" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("com.discord"),
                category = null,
                webFallback = "https://discord.com/app",
                label = "Discord"
            )
            "linkedin" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("com.linkedin.android"),
                category = null,
                webFallback = "https://www.linkedin.com",
                label = "LinkedIn"
            )
            "reddit" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("com.reddit.frontpage"),
                category = null,
                webFallback = "https://www.reddit.com",
                label = "Reddit"
            )
            "prime video" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("com.amazon.avod.thirdpartyclient"),
                category = null,
                webFallback = "https://www.primevideo.com",
                label = "Prime Video"
            )
            "hotstar" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("in.startv.hotstar"),
                category = null,
                webFallback = "https://www.hotstar.com",
                label = "Hotstar"
            )
            "keep" in normalized || "notes" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("com.google.android.keep"),
                category = null,
                webFallback = "https://keep.google.com",
                label = "Notes"
            )
            "drive" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("com.google.android.apps.docs"),
                category = null,
                webFallback = "https://drive.google.com",
                label = "Google Drive"
            )
            "meet" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("com.google.android.apps.meetings"),
                category = null,
                webFallback = "https://meet.google.com",
                label = "Google Meet"
            )
            "zoom" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("us.zoom.videomeetings"),
                category = null,
                webFallback = "https://zoom.us",
                label = "Zoom"
            )
            "files" in normalized -> launchPackageOrCategoryOrWeb(
                packages = listOf("com.google.android.apps.nbu.files", "com.android.documentsui"),
                category = null,
                webFallback = null,
                label = "Files"
            )
            "phone" in normalized || "dialer" in normalized -> dialPhone("")
            "google" in normalized -> searchWeb("https://www.google.com")
            "clock" in normalized || "alarm" in normalized || "timer" in normalized -> {
                val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val res = launchIntent(intent, "Clock & alarms opened")
                if (res.succeeded) res else launchPackageOrCategoryOrWeb(
                    packages = listOf("com.google.android.deskclock"),
                    category = null,
                    webFallback = null,
                    label = "Clock"
                )
            }
            "setting" in normalized -> openSettings("general")
            else -> searchWeb(raw)
        }
    }

    private fun launchPackageOrCategoryOrWeb(
        packages: List<String>,
        category: String?,
        webFallback: String?,
        label: String
    ): ActionExecutionResult {
        for (pkg in packages) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val res = launchIntent(launch, "$label launched")
                if (res.succeeded) return res
            }
        }
        if (category != null) {
            val catIntent = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val res = launchIntent(catIntent, "$label launched")
            if (res.succeeded) return res
        }
        if (webFallback != null) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webFallback))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return launchIntent(webIntent, "$label opened in browser")
        }
        return ActionExecutionResult(false, "$label app is not installed on this device")
    }

    fun setAlarm(timeText: String, label: String): ActionExecutionResult {
        val lower = timeText.lowercase()
        val match = Regex("(\\d{1,2})(?:[:.](\\d{2}))?").find(lower)
        var hour = match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 7
        val minute = match?.groupValues?.getOrNull(2)?.toIntOrNull()?.coerceIn(0, 59) ?: 0

        val isPm = lower.contains("pm") || lower.contains("p.m") || lower.contains("evening") || lower.contains("night")
        val isAm = lower.contains("am") || lower.contains("a.m") || lower.contains("morning")
        if (isPm && hour in 1..11) {
            hour += 12
        } else if (isAm && hour == 12) {
            hour = 0
        }
        hour = hour.coerceIn(0, 23)

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Jarvis Boss Alert" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val formatted = String.format(Locale.US, "%02d:%02d", hour, minute)
        val res = launchIntent(intent, "Alarm scheduled for $formatted")
        if (res.succeeded) return res

        val showAlarms = Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntent(showAlarms, "Clock alarms opened")
    }

    fun setTimer(durationText: String, label: String): ActionExecutionResult {
        val lower = durationText.lowercase()
        val amount = Regex("(\\d+)").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
        val seconds = when {
            "hour" in lower || "hr" in lower || "மணி" in durationText -> amount * 3600
            "sec" in lower || "விநாடி" in durationText -> amount
            else -> amount * 60
        }.coerceIn(1, 86_400)

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Jarvis Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val display = when {
            seconds >= 3600 -> "${seconds / 3600} hr"
            seconds >= 60 -> "${seconds / 60} min"
            else -> "$seconds sec"
        }
        val res = launchIntent(intent, "Timer set for $display")
        if (res.succeeded) return res

        val showTimers = Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntent(showTimers, "Clock opened")
    }

    fun openSettings(section: String): ActionExecutionResult {
        val norm = section.trim().lowercase()
        val action = when {
            "wifi" in norm || "wi-fi" in norm || "internet" in norm -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" in norm || norm == "bt" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" in norm || "brightness" in norm || "screen" in norm -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" in norm || "audio" in norm || "volume" in norm -> Settings.ACTION_SOUND_SETTINGS
            "battery" in norm -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "airplane" in norm || "flight" in norm -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "location" in norm || "gps" in norm -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "app" in norm -> Settings.ACTION_APPLICATION_SETTINGS
            "date" in norm || "time" in norm -> Settings.ACTION_DATE_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val res = launchIntent(intent, "Settings opened (${section.ifBlank { "general" }})")
        if (res.succeeded) return res

        val fallback = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntent(fallback, "System settings opened")
    }

    fun toggleFlashlight(desiredState: Boolean?): ActionExecutionResult {
        val cameraId = findFlashCameraId()
            ?: return ActionExecutionResult(
                succeeded = false,
                summary = "Flashlight hardware unavailable on this device",
                spokenOverride = "Boss, this device does not have a hardware camera flash available."
            )
        val targetState = desiredState ?: !torchEnabledState
        return try {
            cameraManager.setTorchMode(cameraId, targetState)
            torchEnabledState = targetState
            ActionExecutionResult(
                true,
                if (targetState) "Flashlight beam ENGAGED" else "Flashlight beam OFF"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Torch toggle failed", e)
            ActionExecutionResult(
                succeeded = false,
                summary = "Flashlight busy or unavailable",
                spokenOverride = "Boss, I could not toggle the flashlight hardware right now."
            )
        }
    }

    fun adjustVolume(command: String): ActionExecutionResult {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val normalized = command.trim().lowercase()
        val explicitPercent = Regex("\\b(\\d{1,3})\\b").find(normalized)?.groupValues?.getOrNull(1)?.toIntOrNull()

        return try {
            when {
                explicitPercent != null -> {
                    val pct = explicitPercent.coerceIn(0, 100)
                    val target = ((pct / 100f) * maxVol).toInt().coerceIn(0, maxVol)
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
                    ActionExecutionResult(true, "Media volume set to $pct%")
                }
                "unmute" in normalized -> {
                    val target = (maxVol * 0.65f).toInt().coerceAtLeast(1)
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
                    ActionExecutionResult(true, "Media audio unmuted")
                }
                "mute" in normalized || "silent" in normalized -> {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
                    ActionExecutionResult(true, "Media audio muted")
                }
                "max" in normalized || "full" in normalized -> {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, AudioManager.FLAG_SHOW_UI)
                    ActionExecutionResult(true, "Media volume set to 100%")
                }
                "down" in normalized || "low" in normalized || "decrease" in normalized || "quiet" in normalized -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI
                    )
                    ActionExecutionResult(true, "Media volume decreased")
                }
                else -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_RAISE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    ActionExecutionResult(true, "Media volume increased")
                }
            }
        } catch (e: Exception) {
            ActionExecutionResult(false, "Volume control unavailable")
        }
    }

    fun setMediaVolumePercent(percent: Int) {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = ((percent.coerceIn(0, 100) / 100f) * maxVol).toInt().coerceIn(0, maxVol)
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to set media volume", e)
        }
    }

    private fun findFlashCameraId(): String? {
        return try {
            cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun launchIntent(intent: Intent, successSummary: String): ActionExecutionResult {
        return try {
            context.startActivity(intent)
            ActionExecutionResult(true, successSummary, launchIntent = intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No activity found for intent: $intent", e)
            ActionExecutionResult(
                succeeded = false,
                summary = "Target app is not installed on this device"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Intent execution failed", e)
            ActionExecutionResult(
                succeeded = false,
                summary = "Action failed: ${e.localizedMessage}",
                launchIntent = intent
            )
        }
    }
}
