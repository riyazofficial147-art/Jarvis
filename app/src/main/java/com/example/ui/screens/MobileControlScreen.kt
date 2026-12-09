package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.control.DeviceTelemetry
import com.example.ui.components.HudPanelCard
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.ElevatedHudPanel
import com.example.ui.theme.HudBorderCyan
import com.example.ui.theme.HudSlateText
import com.example.ui.theme.IceWhite
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StarkGold
import com.example.ui.theme.TelemetryEmerald

private enum class MobileModalType {
    NONE,
    CALL,
    SMS,
    WHATSAPP,
    YOUTUBE,
    INSTAGRAM,
    ALARM
}

@Composable
fun MobileControlScreen(
    telemetry: DeviceTelemetry,
    onDial: (String) -> Unit,
    onSendSms: (String, String) -> Unit,
    onOpenWhatsApp: (String, String) -> Unit,
    onOpenYouTube: (String) -> Unit,
    onOpenInstagram: (String) -> Unit,
    onSetAlarm: (String, String) -> Unit,
    onOpenApp: (String) -> Unit,
    onToggleFlashlight: () -> Unit,
    onSetVolume: (Int) -> Unit,
    onOpenSettings: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeModal by remember { mutableStateOf(MobileModalType.NONE) }
    var volumeSlider by remember(telemetry.mediaVolumePercent) {
        mutableFloatStateOf(telemetry.mediaVolumePercent.toFloat())
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(ObsidianVoid, Color(0xFF061324), ObsidianVoid)
                )
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "MOBILE COMMAND MATRIX",
                        style = MaterialTheme.typography.headlineMedium,
                        color = ArcCyan
                    )
                    Text(
                        text = "Voice & touch uplink for Calls, SMS, WhatsApp, YouTube, Instagram & System",
                        style = MaterialTheme.typography.bodyMedium,
                        color = HudSlateText
                    )
                }
            }

            // Hardware Controls Card (Volume + Flashlight + System Shortcuts)
            item {
                HudPanelCard(
                    modifier = Modifier.fillMaxWidth(),
                    accentColor = ArcCyan
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "HARDWARE SUBSYSTEMS",
                            style = MaterialTheme.typography.titleSmall,
                            color = ArcCyan
                        )
                        Text(
                            text = "BAT ${telemetry.batteryPercent}% • ${telemetry.networkLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TelemetryEmerald
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Media Volume Slider
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VolumeUp,
                            contentDescription = "Media volume",
                            tint = ArcCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Slider(
                            value = volumeSlider,
                            onValueChange = { volumeSlider = it },
                            onValueChangeFinished = { onSetVolume(volumeSlider.toInt()) },
                            valueRange = 0f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = ArcCyan,
                                activeTrackColor = ArcCyan,
                                inactiveTrackColor = HudBorderCyan
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("mobile_volume_slider")
                        )
                        Text(
                            text = "${volumeSlider.toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = IceWhite
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HardwareTogglePill(
                            label = if (telemetry.torchEnabled) "Torch ON" else "Torch",
                            icon = if (telemetry.torchEnabled) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                            accent = if (telemetry.torchEnabled) StarkGold else ArcCyan,
                            highlighted = telemetry.torchEnabled,
                            tag = "mobile_torch_button",
                            onClick = onToggleFlashlight,
                            modifier = Modifier.weight(1f)
                        )
                        HardwareTogglePill(
                            label = "Wi-Fi",
                            icon = Icons.Filled.Wifi,
                            accent = ArcCyan,
                            highlighted = false,
                            tag = "mobile_wifi_button",
                            onClick = { onOpenSettings("wifi") },
                            modifier = Modifier.weight(1f)
                        )
                        HardwareTogglePill(
                            label = "BT",
                            icon = Icons.Filled.Bluetooth,
                            accent = ArcCyan,
                            highlighted = false,
                            tag = "mobile_bt_button",
                            onClick = { onOpenSettings("bluetooth") },
                            modifier = Modifier.weight(1f)
                        )
                        HardwareTogglePill(
                            label = "Display",
                            icon = Icons.Filled.Brightness6,
                            accent = StarkGold,
                            highlighted = false,
                            tag = "mobile_display_button",
                            onClick = { onOpenSettings("display") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Communications Deck: Call, SMS, WhatsApp
            item {
                Text(
                    text = "COMMUNICATION CHANNELS",
                    style = MaterialTheme.typography.titleSmall,
                    color = HudSlateText
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MobileActionCard(
                        title = "Phone Call",
                        subtitle = "தொலைபேசி",
                        icon = Icons.Filled.Call,
                        accent = TelemetryEmerald,
                        tag = "card_call_action",
                        onClick = { activeModal = MobileModalType.CALL },
                        modifier = Modifier.weight(1f)
                    )
                    MobileActionCard(
                        title = "Send SMS",
                        subtitle = "குறுஞ்செய்தி",
                        icon = Icons.Filled.Sms,
                        accent = ArcCyan,
                        tag = "card_sms_action",
                        onClick = { activeModal = MobileModalType.SMS },
                        modifier = Modifier.weight(1f)
                    )
                    MobileActionCard(
                        title = "WhatsApp",
                        subtitle = "வாட்ஸ்அப்",
                        icon = Icons.Filled.Chat,
                        accent = Color(0xFF25D366),
                        tag = "card_whatsapp_action",
                        onClick = { activeModal = MobileModalType.WHATSAPP },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Media & Social Deck: YouTube, Instagram, Spotify
            item {
                Text(
                    text = "MEDIA & SOCIAL UPLINKS",
                    style = MaterialTheme.typography.titleSmall,
                    color = HudSlateText
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MobileActionCard(
                        title = "YouTube",
                        subtitle = "வீடியோ / இசை",
                        icon = Icons.Filled.PlayCircle,
                        accent = Color(0xFFFF4D4D),
                        tag = "card_youtube_action",
                        onClick = { activeModal = MobileModalType.YOUTUBE },
                        modifier = Modifier.weight(1f)
                    )
                    MobileActionCard(
                        title = "Instagram",
                        subtitle = "இன்ஸ்டாகிராம்",
                        icon = Icons.Filled.CameraAlt,
                        accent = Color(0xFFE1306C),
                        tag = "card_instagram_action",
                        onClick = { activeModal = MobileModalType.INSTAGRAM },
                        modifier = Modifier.weight(1f)
                    )
                    MobileActionCard(
                        title = "Spotify",
                        subtitle = "பாடல்கள்",
                        icon = Icons.Filled.MusicNote,
                        accent = Color(0xFF1DB954),
                        tag = "card_spotify_action",
                        onClick = { onOpenApp("spotify") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Utility Deck: Alarm, Maps, Camera, Settings
            item {
                Text(
                    text = "TACTICAL UTILITIES",
                    style = MaterialTheme.typography.titleSmall,
                    color = HudSlateText
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MobileActionCard(
                        title = "Set Alarm",
                        subtitle = "அலாரம்",
                        icon = Icons.Filled.Alarm,
                        accent = StarkGold,
                        tag = "card_alarm_action",
                        onClick = { activeModal = MobileModalType.ALARM },
                        modifier = Modifier.weight(1f)
                    )
                    MobileActionCard(
                        title = "Maps",
                        subtitle = "வரைபடம்",
                        icon = Icons.Filled.Map,
                        accent = ArcCyan,
                        tag = "card_maps_action",
                        onClick = { onOpenApp("maps") },
                        modifier = Modifier.weight(1f)
                    )
                    MobileActionCard(
                        title = "Settings",
                        subtitle = "அமைப்புகள்",
                        icon = Icons.Filled.Settings,
                        accent = HudSlateText,
                        tag = "card_settings_action",
                        onClick = { onOpenSettings("general") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (activeModal != MobileModalType.NONE) {
        MobileActionModal(
            modalType = activeModal,
            onDismiss = { activeModal = MobileModalType.NONE },
            onDial = {
                onDial(it)
                activeModal = MobileModalType.NONE
            },
            onSms = { phone, msg ->
                onSendSms(phone, msg)
                activeModal = MobileModalType.NONE
            },
            onWhatsApp = { phone, msg ->
                onOpenWhatsApp(phone, msg)
                activeModal = MobileModalType.NONE
            },
            onYouTube = { query ->
                onOpenYouTube(query)
                activeModal = MobileModalType.NONE
            },
            onInstagram = { handle ->
                onOpenInstagram(handle)
                activeModal = MobileModalType.NONE
            },
            onAlarm = { time, label ->
                onSetAlarm(time, label)
                activeModal = MobileModalType.NONE
            }
        )
    }
}

@Composable
private fun HardwareTogglePill(
    label: String,
    icon: ImageVector,
    accent: Color,
    highlighted: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(58.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (highlighted) accent.copy(alpha = 0.22f) else ObsidianVoid.copy(alpha = 0.7f))
            .border(1.dp, accent.copy(alpha = if (highlighted) 0.85f else 0.35f), RoundedCornerShape(10.dp))
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = IceWhite,
            maxLines = 1
        )
    }
}

@Composable
private fun MobileActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    HudPanelCard(
        modifier = modifier
            .testTag(tag)
            .clickable(onClick = onClick),
        accentColor = accent,
        contentPadding = 12.dp
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = IceWhite,
            maxLines = 1
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = HudSlateText,
            maxLines = 1
        )
    }
}

@Composable
private fun MobileActionModal(
    modalType: MobileModalType,
    onDismiss: () -> Unit,
    onDial: (String) -> Unit,
    onSms: (String, String) -> Unit,
    onWhatsApp: (String, String) -> Unit,
    onYouTube: (String) -> Unit,
    onInstagram: (String) -> Unit,
    onAlarm: (String, String) -> Unit
) {
    var fieldOne by rememberSaveable(modalType) { mutableStateOf(if (modalType == MobileModalType.ALARM) "07:00" else "") }
    var fieldTwo by rememberSaveable(modalType) { mutableStateOf("") }

    val title = when (modalType) {
        MobileModalType.CALL -> "VOICE DIALER UPLINK"
        MobileModalType.SMS -> "DISPATCH SMS"
        MobileModalType.WHATSAPP -> "WHATSAPP CHANNEL"
        MobileModalType.YOUTUBE -> "YOUTUBE SEARCH / LAUNCH"
        MobileModalType.INSTAGRAM -> "INSTAGRAM LAUNCHER"
        MobileModalType.ALARM -> "SCHEDULE ALARM"
        MobileModalType.NONE -> ""
    }

    val fieldOneLabel = when (modalType) {
        MobileModalType.CALL -> "Phone Number (e.g. +91 9876543210)"
        MobileModalType.SMS -> "Recipient Phone Number"
        MobileModalType.WHATSAPP -> "WhatsApp Number (with country code, optional)"
        MobileModalType.YOUTUBE -> "Search Song / Video (leave blank to open)"
        MobileModalType.INSTAGRAM -> "Username (optional, e.g. nasa)"
        MobileModalType.ALARM -> "Time (24h HH:MM, e.g. 06:30)"
        MobileModalType.NONE -> ""
    }

    val showFieldTwo = modalType == MobileModalType.SMS ||
        modalType == MobileModalType.WHATSAPP ||
        modalType == MobileModalType.ALARM

    val fieldTwoLabel = when (modalType) {
        MobileModalType.SMS, MobileModalType.WHATSAPP -> "Message (English or தமிழ்)"
        MobileModalType.ALARM -> "Alarm Label"
        else -> ""
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ElevatedHudPanel,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = ArcCyan
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = fieldOne,
                    onValueChange = { fieldOne = it },
                    label = { Text(fieldOneLabel, color = HudSlateText) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ArcCyan,
                        unfocusedBorderColor = HudBorderCyan,
                        focusedTextColor = IceWhite,
                        unfocusedTextColor = IceWhite
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                if (showFieldTwo) {
                    OutlinedTextField(
                        value = fieldTwo,
                        onValueChange = { fieldTwo = it },
                        label = { Text(fieldTwoLabel, color = HudSlateText) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ArcCyan,
                            unfocusedBorderColor = HudBorderCyan,
                            focusedTextColor = IceWhite,
                            unfocusedTextColor = IceWhite
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (modalType) {
                        MobileModalType.CALL -> onDial(fieldOne)
                        MobileModalType.SMS -> onSms(fieldOne, fieldTwo)
                        MobileModalType.WHATSAPP -> onWhatsApp(fieldOne, fieldTwo)
                        MobileModalType.YOUTUBE -> onYouTube(fieldOne)
                        MobileModalType.INSTAGRAM -> onInstagram(fieldOne)
                        MobileModalType.ALARM -> onAlarm(fieldOne, fieldTwo)
                        MobileModalType.NONE -> Unit
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ArcCyan,
                    contentColor = ObsidianVoid
                )
            ) {
                Text("EXECUTE")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", color = HudSlateText)
            }
        }
    )
}
