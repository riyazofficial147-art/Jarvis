package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class SmartDeviceType {
    LIGHT,
    AC,
    FAN,
    TV,
    LOCK,
    PLUG,
    CAMERA
}

@Entity(tableName = "smart_devices")
data class SmartDeviceEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val tamilName: String,
    val room: String,
    val deviceType: String,
    val isOn: Boolean = false,
    val level: Int = 50,
    val unitLabel: String = "%",
    val powerWatts: Int = 15,
    val webhookUrl: String = "",
    val lastUpdated: Long = System.currentTimeMillis()
)

@Entity(tableName = "automation_routines")
data class AutomationRoutineEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val tamilName: String,
    val voiceTrigger: String,
    val description: String,
    val iconKey: String,
    val actionsJson: String,
    val lastRunAt: Long = 0L
)

@Entity(tableName = "command_logs")
data class CommandLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val userText: String,
    val jarvisReply: String,
    val spokenLanguage: String,
    val intentType: String,
    val actionSummary: String,
    val succeeded: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)
