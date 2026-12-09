package com.example.control

import android.util.Log
import com.example.data.local.AutomationRoutineEntity
import com.example.data.local.CommandLogEntity
import com.example.data.local.JarvisDao
import com.example.data.local.SmartDeviceEntity
import com.example.data.local.SmartDeviceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val TAG = "SmartHomeController"

class SmartHomeRepository(private val dao: JarvisDao) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    val devicesFlow: Flow<List<SmartDeviceEntity>> = dao.observeSmartDevices()
    val routinesFlow: Flow<List<AutomationRoutineEntity>> = dao.observeRoutines()
    val commandLogsFlow: Flow<List<CommandLogEntity>> = dao.observeCommandLogs()

    suspend fun ensureSeeded() {
        if (dao.getSmartDevicesOnce().isEmpty()) {
            dao.insertSmartDevices(defaultSmartDevices())
        }
        if (dao.getRoutinesOnce().isEmpty()) {
            dao.insertRoutines(defaultRoutines())
        }
    }

    suspend fun getDevicesSnapshot(): List<SmartDeviceEntity> = dao.getSmartDevicesOnce()

    suspend fun getRoutinesSnapshot(): List<AutomationRoutineEntity> = dao.getRoutinesOnce()

    suspend fun logCommand(entry: CommandLogEntity) = dao.insertCommandLog(entry)

    suspend fun clearHistory() = dao.clearCommandLogs()

    suspend fun addOrUpdateDevice(device: SmartDeviceEntity) {
        dao.insertSmartDevice(device.copy(lastUpdated = System.currentTimeMillis()))
    }

    suspend fun deleteDevice(deviceId: Int) = dao.deleteSmartDevice(deviceId)

    suspend fun addRoutine(routine: AutomationRoutineEntity) {
        dao.insertRoutine(routine)
    }

    suspend fun deleteRoutine(routineId: Int) = dao.deleteRoutine(routineId)

    suspend fun toggleDevice(device: SmartDeviceEntity): ActionExecutionResult {
        val updated = device.copy(
            isOn = !device.isOn,
            lastUpdated = System.currentTimeMillis()
        )
        dao.updateSmartDevice(updated)
        val webhookNote = dispatchWebhookIfConfigured(updated)
        val stateWord = if (updated.isOn) "ON" else "OFF"
        return ActionExecutionResult(
            succeeded = true,
            summary = "${updated.name} -> $stateWord$webhookNote"
        )
    }

    suspend fun setDeviceLevel(device: SmartDeviceEntity, newLevel: Int): ActionExecutionResult {
        val clamped = clampLevel(device.deviceType, newLevel)
        val updated = device.copy(
            isOn = true,
            level = clamped,
            lastUpdated = System.currentTimeMillis()
        )
        dao.updateSmartDevice(updated)
        val webhookNote = dispatchWebhookIfConfigured(updated)
        return ActionExecutionResult(
            succeeded = true,
            summary = "${updated.name} set to $clamped${updated.unitLabel}$webhookNote"
        )
    }

    suspend fun controlDeviceByName(
        queryName: String,
        desiredState: String,
        desiredLevel: Int?
    ): ActionExecutionResult {
        val devices = dao.getSmartDevicesOnce()
        val match = findBestMatchingDevice(devices, queryName)
            ?: return ActionExecutionResult(
                succeeded = false,
                summary = "Smart device '$queryName' not found in home matrix"
            )

        val nextOn = when (desiredState.uppercase()) {
            "ON" -> true
            "OFF" -> false
            "TOGGLE" -> !match.isOn
            else -> if (desiredLevel != null) true else !match.isOn
        }
        val nextLevel = if (desiredLevel != null) {
            clampLevel(match.deviceType, desiredLevel)
        } else {
            match.level
        }

        val updated = match.copy(
            isOn = nextOn,
            level = nextLevel,
            lastUpdated = System.currentTimeMillis()
        )
        dao.updateSmartDevice(updated)
        val webhookNote = dispatchWebhookIfConfigured(updated)

        val levelSuffix = if (desiredLevel != null) " (${nextLevel}${updated.unitLabel})" else ""
        return ActionExecutionResult(
            succeeded = true,
            summary = "${updated.name}: ${if (nextOn) "ON" else "OFF"}$levelSuffix$webhookNote"
        )
    }

    suspend fun controlRoomDevices(roomFilter: String, turnOn: Boolean): ActionExecutionResult {
        val devices = dao.getSmartDevicesOnce()
        val normalized = roomFilter.trim().lowercase()
        val targets = if (normalized.isBlank() || normalized == "all" || normalized == "home") {
            devices
        } else {
            devices.filter {
                it.room.lowercase().contains(normalized) ||
                    it.name.lowercase().contains(normalized) ||
                    it.deviceType.lowercase().contains(normalized)
            }
        }

        if (targets.isEmpty()) {
            return ActionExecutionResult(false, "No devices matched '$roomFilter'")
        }

        targets.forEach { d ->
            val updated = d.copy(isOn = turnOn, lastUpdated = System.currentTimeMillis())
            dao.updateSmartDevice(updated)
            dispatchWebhookIfConfigured(updated)
        }
        val label = if (normalized.isBlank() || normalized == "all") "All Home Systems" else roomFilter
        return ActionExecutionResult(
            succeeded = true,
            summary = "$label (${targets.size} nodes) -> ${if (turnOn) "ACTIVE" else "STANDBY"}"
        )
    }

    suspend fun executeRoutineByName(queryName: String): ActionExecutionResult {
        val routines = dao.getRoutinesOnce()
        val normalized = queryName.trim().lowercase()
        val routine = routines.firstOrNull {
            it.name.lowercase() == normalized ||
                it.tamilName.lowercase() == normalized ||
                it.name.lowercase().contains(normalized) ||
                normalized.contains(it.name.lowercase()) ||
                it.voiceTrigger.lowercase().contains(normalized)
        } ?: return ActionExecutionResult(false, "Routine '$queryName' not found")

        return executeRoutine(routine)
    }

    suspend fun executeRoutine(routine: AutomationRoutineEntity): ActionExecutionResult {
        val devices = dao.getSmartDevicesOnce()
        var affectedCount = 0
        try {
            val actions = JSONArray(routine.actionsJson)
            for (i in 0 until actions.length()) {
                val obj = actions.getJSONObject(i)
                val targetName = obj.optString("device")
                val stateOn = obj.optBoolean("isOn", true)
                val level = if (obj.has("level") && !obj.isNull("level")) obj.optInt("level") else null

                val match = findBestMatchingDevice(devices, targetName)
                if (match != null) {
                    val updated = match.copy(
                        isOn = stateOn,
                        level = if (level != null) clampLevel(match.deviceType, level) else match.level,
                        lastUpdated = System.currentTimeMillis()
                    )
                    dao.updateSmartDevice(updated)
                    dispatchWebhookIfConfigured(updated)
                    affectedCount++
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error executing routine actions JSON", e)
        }

        dao.updateRoutine(routine.copy(lastRunAt = System.currentTimeMillis()))
        return ActionExecutionResult(
            succeeded = true,
            summary = "Protocol '${routine.name}' deployed ($affectedCount devices synced)"
        )
    }

    private suspend fun dispatchWebhookIfConfigured(device: SmartDeviceEntity): String {
        val url = device.webhookUrl.trim()
        if (url.isBlank() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
            return ""
        }
        return withContext(Dispatchers.IO) {
            try {
                val payload = JSONObject().apply {
                    put("device", device.name)
                    put("room", device.room)
                    put("state", if (device.isOn) "ON" else "OFF")
                    put("level", device.level)
                }.toString()

                val request = Request.Builder()
                    .url(url)
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) " • Hub OK (${response.code})"
                    else " • Hub HTTP ${response.code}"
                }
            } catch (e: Exception) {
                Log.w(TAG, "Webhook dispatch failed for ${device.name}: ${e.localizedMessage}")
                " • Local State Saved"
            }
        }
    }

    private fun findBestMatchingDevice(
        devices: List<SmartDeviceEntity>,
        query: String
    ): SmartDeviceEntity? {
        val q = query.trim().lowercase()
        if (q.isBlank()) return null
        return devices.firstOrNull { it.name.lowercase() == q || it.tamilName.lowercase() == q }
            ?: devices.firstOrNull {
                it.name.lowercase().contains(q) ||
                    q.contains(it.name.lowercase()) ||
                    it.tamilName.lowercase().contains(q)
            }
            ?: devices.firstOrNull {
                val words = q.split(" ").filter { w -> w.length >= 2 }
                words.any { w ->
                    it.name.lowercase().contains(w) ||
                        it.room.lowercase().contains(w) ||
                        it.deviceType.lowercase().contains(w)
                }
            }
    }

    private fun clampLevel(deviceType: String, level: Int): Int {
        return when (deviceType) {
            SmartDeviceType.AC.name -> level.coerceIn(16, 30)
            SmartDeviceType.FAN.name -> level.coerceIn(1, 5)
            else -> level.coerceIn(0, 100)
        }
    }

    private fun defaultSmartDevices(): List<SmartDeviceEntity> = listOf(
        SmartDeviceEntity(
            name = "Living Room Lights",
            tamilName = "வரவேற்பறை விளக்கு",
            room = "Living Room",
            deviceType = SmartDeviceType.LIGHT.name,
            isOn = true,
            level = 80,
            unitLabel = "%",
            powerWatts = 24
        ),
        SmartDeviceEntity(
            name = "Master Bedroom AC",
            tamilName = "படுக்கையறை ஏசி",
            room = "Bedroom",
            deviceType = SmartDeviceType.AC.name,
            isOn = false,
            level = 23,
            unitLabel = "°C",
            powerWatts = 1450
        ),
        SmartDeviceEntity(
            name = "Hall Ceiling Fan",
            tamilName = "ஹால் மின்விசிறி",
            room = "Living Room",
            deviceType = SmartDeviceType.FAN.name,
            isOn = true,
            level = 3,
            unitLabel = " SPD",
            powerWatts = 65
        ),
        SmartDeviceEntity(
            name = "Living Room Smart TV",
            tamilName = "ஸ்மார்ட் டிவி",
            room = "Living Room",
            deviceType = SmartDeviceType.TV.name,
            isOn = false,
            level = 45,
            unitLabel = "%",
            powerWatts = 110
        ),
        SmartDeviceEntity(
            name = "Main Door Lock",
            tamilName = "முன் கதவு பூட்டு",
            room = "Security",
            deviceType = SmartDeviceType.LOCK.name,
            isOn = true,
            level = 100,
            unitLabel = "%",
            powerWatts = 5
        ),
        SmartDeviceEntity(
            name = "Kitchen Strip Light",
            tamilName = "சமையலறை விளக்கு",
            room = "Kitchen",
            deviceType = SmartDeviceType.LIGHT.name,
            isOn = false,
            level = 70,
            unitLabel = "%",
            powerWatts = 18
        ),
        SmartDeviceEntity(
            name = "Perimeter Security Cam",
            tamilName = "பாதுகாப்பு கேமரா",
            room = "Security",
            deviceType = SmartDeviceType.CAMERA.name,
            isOn = true,
            level = 100,
            unitLabel = "%",
            powerWatts = 12
        )
    )

    private fun defaultRoutines(): List<AutomationRoutineEntity> = listOf(
        AutomationRoutineEntity(
            name = "Good Morning",
            tamilName = "காலை வணக்கம்",
            voiceTrigger = "Good morning Jarvis",
            description = "Lights 85%, Kitchen ON, AC OFF",
            iconKey = "morning",
            actionsJson = """
                [
                  {"device":"Living Room Lights","isOn":true,"level":85},
                  {"device":"Kitchen Strip Light","isOn":true,"level":100},
                  {"device":"Master Bedroom AC","isOn":false},
                  {"device":"Hall Ceiling Fan","isOn":true,"level":2}
                ]
            """.trimIndent()
        ),
        AutomationRoutineEntity(
            name = "Movie Night",
            tamilName = "சினிமா நேரம்",
            voiceTrigger = "Start movie night",
            description = "Dim lights 20%, TV ON, Fan Speed 3",
            iconKey = "movie",
            actionsJson = """
                [
                  {"device":"Living Room Lights","isOn":true,"level":20},
                  {"device":"Living Room Smart TV","isOn":true,"level":60},
                  {"device":"Hall Ceiling Fan","isOn":true,"level":3},
                  {"device":"Kitchen Strip Light","isOn":false}
                ]
            """.trimIndent()
        ),
        AutomationRoutineEntity(
            name = "Sleep Mode",
            tamilName = "இரவு பயன்முறை",
            voiceTrigger = "Activate sleep mode",
            description = "AC 24°C, All Hall OFF, Lock Armed",
            iconKey = "sleep",
            actionsJson = """
                [
                  {"device":"Living Room Lights","isOn":false},
                  {"device":"Kitchen Strip Light","isOn":false},
                  {"device":"Living Room Smart TV","isOn":false},
                  {"device":"Master Bedroom AC","isOn":true,"level":24},
                  {"device":"Main Door Lock","isOn":true}
                ]
            """.trimIndent()
        ),
        AutomationRoutineEntity(
            name = "Away Shield",
            tamilName = "பாதுகாப்பு நிலை",
            voiceTrigger = "Activate away mode",
            description = "All Appliances OFF, Lock & Cam Armed",
            iconKey = "shield",
            actionsJson = """
                [
                  {"device":"Living Room Lights","isOn":false},
                  {"device":"Kitchen Strip Light","isOn":false},
                  {"device":"Master Bedroom AC","isOn":false},
                  {"device":"Hall Ceiling Fan","isOn":false},
                  {"device":"Living Room Smart TV","isOn":false},
                  {"device":"Main Door Lock","isOn":true},
                  {"device":"Perimeter Security Cam","isOn":true}
                ]
            """.trimIndent()
        )
    )
}
