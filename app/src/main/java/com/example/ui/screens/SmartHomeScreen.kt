package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AutomationRoutineEntity
import com.example.data.local.SmartDeviceEntity
import com.example.data.local.SmartDeviceType
import com.example.ui.components.HudPanelCard
import com.example.ui.components.HudStatusPill
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.ElevatedHudPanel
import com.example.ui.theme.HudBorderCyan
import com.example.ui.theme.HudSlateText
import com.example.ui.theme.IceWhite
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StarkGold
import com.example.ui.theme.TelemetryEmerald

@Composable
fun SmartHomeScreen(
    devices: List<SmartDeviceEntity>,
    routines: List<AutomationRoutineEntity>,
    selectedRoom: String,
    onSelectRoom: (String) -> Unit,
    onToggleDevice: (SmartDeviceEntity) -> Unit,
    onUpdateLevel: (SmartDeviceEntity, Int) -> Unit,
    onAllDevicesPower: (Boolean) -> Unit,
    onRunRoutine: (AutomationRoutineEntity) -> Unit,
    onAddDevice: (name: String, tamilName: String, room: String, type: String, webhookUrl: String) -> Unit,
    onDeleteDevice: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddDialog by remember { mutableStateOf(false) }

    val rooms = remember(devices) {
        listOf("All") + devices.map { it.room }.distinct().sorted()
    }
    val filteredDevices = remember(devices, selectedRoom) {
        if (selectedRoom == "All") devices else devices.filter { it.room == selectedRoom }
    }
    val activeCount = devices.count { it.isOn }
    val totalWatts = devices.filter { it.isOn }.sumOf { it.powerWatts }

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
            // Holographic Blueprint Hero Card
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, ArcCyan.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_smarthome_blueprint_1796739124706),
                        contentDescription = "Holographic smart home blueprint",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        ObsidianVoid.copy(alpha = 0.25f),
                                        ObsidianVoid.copy(alpha = 0.88f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HudStatusPill(
                                text = "$activeCount / ${devices.size} NODES ACTIVE",
                                accentColor = TelemetryEmerald
                            )
                            HudStatusPill(
                                text = "${totalWatts}W LOAD",
                                accentColor = StarkGold
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text(
                                    text = "SMART HOME GRID",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = ArcCyan
                                )
                                Text(
                                    text = "ஸ்மார்ட் ஹோம் தானியங்கி கட்டுப்பாடு",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = IceWhite
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { onAllDevicesPower(false) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("smarthome_all_off_btn")
                                ) {
                                    Text("ALL OFF", style = MaterialTheme.typography.labelSmall, color = AlertCrimson)
                                }
                                Button(
                                    onClick = { onAllDevicesPower(true) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ArcCyan,
                                        contentColor = ObsidianVoid
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("smarthome_all_on_btn")
                                ) {
                                    Text("ALL ON", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }

            // Automation Routines Strip
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "AUTOMATION PROTOCOLS",
                        style = MaterialTheme.typography.titleSmall,
                        color = HudSlateText
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(routines, key = { it.id }) { routine ->
                            RoutineCard(
                                routine = routine,
                                onClick = { onRunRoutine(routine) }
                            )
                        }
                    }
                }
            }

            // Room Filters & Add Device Button
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(rooms) { room ->
                            val selected = room == selectedRoom
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (selected) ArcCyan.copy(alpha = 0.22f) else ElevatedHudPanel)
                                    .border(
                                        1.dp,
                                        if (selected) ArcCyan else HudBorderCyan,
                                        RoundedCornerShape(50)
                                    )
                                    .clickable { onSelectRoom(room) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = room,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) ArcCyan else HudSlateText
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(StarkGold.copy(alpha = 0.2f))
                            .border(1.dp, StarkGold, CircleShape)
                            .testTag("add_smart_device_btn")
                            .clickable { showAddDialog = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Add smart home device",
                            tint = StarkGold
                        )
                    }
                }
            }

            // Smart Home Device Cards
            items(filteredDevices, key = { it.id }) { device ->
                SmartDeviceCard(
                    device = device,
                    onToggle = { onToggleDevice(device) },
                    onLevelChange = { level -> onUpdateLevel(device, level) },
                    onDelete = { onDeleteDevice(device.id) }
                )
            }
        }
    }

    if (showAddDialog) {
        AddSmartDeviceDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { name, tamil, room, type, webhook ->
                onAddDevice(name, tamil, room, type, webhook)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun RoutineCard(
    routine: AutomationRoutineEntity,
    onClick: () -> Unit
) {
    val (icon, accent) = when (routine.iconKey) {
        "morning" -> Icons.Filled.WbSunny to StarkGold
        "movie" -> Icons.Filled.Movie to ArcCyan
        "sleep" -> Icons.Filled.Bedtime to Color(0xFF7C8BFF)
        else -> Icons.Filled.Security to TelemetryEmerald
    }

    HudPanelCard(
        modifier = Modifier
            .width(172.dp)
            .testTag("routine_card_${routine.id}")
            .clickable(onClick = onClick),
        accentColor = accent,
        contentPadding = 12.dp
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = routine.name,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column {
                Text(
                    text = routine.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = routine.tamilName,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    maxLines = 1
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = routine.description,
            style = MaterialTheme.typography.bodyMedium,
            color = HudSlateText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SmartDeviceCard(
    device: SmartDeviceEntity,
    onToggle: () -> Unit,
    onLevelChange: (Int) -> Unit,
    onDelete: () -> Unit
) {
    val accent = if (device.isOn) ArcCyan else HudSlateText
    val icon: ImageVector = when (device.deviceType) {
        SmartDeviceType.LIGHT.name -> Icons.Filled.Lightbulb
        SmartDeviceType.AC.name -> Icons.Filled.AcUnit
        SmartDeviceType.FAN.name -> Icons.Filled.Air
        SmartDeviceType.TV.name -> Icons.Filled.Tv
        SmartDeviceType.LOCK.name -> Icons.Filled.Lock
        SmartDeviceType.CAMERA.name -> Icons.Filled.Videocam
        else -> Icons.Filled.Power
    }

    val supportsSlider = device.deviceType in setOf(
        SmartDeviceType.LIGHT.name,
        SmartDeviceType.AC.name,
        SmartDeviceType.FAN.name,
        SmartDeviceType.TV.name
    )
    val sliderRange = when (device.deviceType) {
        SmartDeviceType.AC.name -> 16f..30f
        SmartDeviceType.FAN.name -> 1f..5f
        else -> 5f..100f
    }

    var localLevel by remember(device.id, device.level) {
        mutableFloatStateOf(device.level.toFloat().coerceIn(sliderRange.start, sliderRange.endInclusive))
    }

    HudPanelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("smart_device_card_${device.id}"),
        accentColor = if (device.isOn) ArcCyan else HudBorderCyan
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = device.name,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column {
                    Text(
                        text = device.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = IceWhite
                    )
                    Text(
                        text = "${device.tamilName} • ${device.room}",
                        style = MaterialTheme.typography.labelSmall,
                        color = HudSlateText
                    )
                    if (device.webhookUrl.isNotBlank()) {
                        Text(
                            text = "HTTP HUB LINKED",
                            style = MaterialTheme.typography.labelSmall,
                            color = TelemetryEmerald
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Remove ${device.name}",
                        tint = HudSlateText.copy(alpha = 0.7f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Switch(
                    checked = device.isOn,
                    onCheckedChange = { onToggle() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianVoid,
                        checkedTrackColor = ArcCyan,
                        uncheckedThumbColor = HudSlateText,
                        uncheckedTrackColor = ObsidianVoid
                    ),
                    modifier = Modifier.testTag("device_switch_${device.id}")
                )
            }
        }

        if (supportsSlider && device.isOn) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = when (device.deviceType) {
                        SmartDeviceType.AC.name -> "TEMP"
                        SmartDeviceType.FAN.name -> "SPEED"
                        SmartDeviceType.TV.name -> "VOL"
                        else -> "LEVEL"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = StarkGold
                )
                Slider(
                    value = localLevel,
                    onValueChange = { localLevel = it },
                    onValueChangeFinished = { onLevelChange(localLevel.toInt()) },
                    valueRange = sliderRange,
                    steps = if (device.deviceType == SmartDeviceType.FAN.name) 3 else 0,
                    colors = SliderDefaults.colors(
                        thumbColor = ArcCyan,
                        activeTrackColor = ArcCyan,
                        inactiveTrackColor = HudBorderCyan
                    ),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${localLevel.toInt()}${device.unitLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    color = ArcCyan
                )
            }
        }
    }
}

@Composable
private fun AddSmartDeviceDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, tamilName: String, room: String, type: String, webhookUrl: String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var tamilName by rememberSaveable { mutableStateOf("") }
    var room by rememberSaveable { mutableStateOf("Living Room") }
    var selectedType by rememberSaveable { mutableStateOf(SmartDeviceType.LIGHT.name) }
    var webhookUrl by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ElevatedHudPanel,
        title = {
            Text(
                text = "REGISTER SMART NODE",
                style = MaterialTheme.typography.headlineSmall,
                color = ArcCyan
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Device Name (e.g. Study Lamp)", color = HudSlateText) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ArcCyan,
                        unfocusedBorderColor = HudBorderCyan,
                        focusedTextColor = IceWhite,
                        unfocusedTextColor = IceWhite
                    )
                )
                OutlinedTextField(
                    value = tamilName,
                    onValueChange = { tamilName = it },
                    label = { Text("Tamil Name (e.g. படிப்பு விளக்கு)", color = HudSlateText) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ArcCyan,
                        unfocusedBorderColor = HudBorderCyan,
                        focusedTextColor = IceWhite,
                        unfocusedTextColor = IceWhite
                    )
                )
                OutlinedTextField(
                    value = room,
                    onValueChange = { room = it },
                    label = { Text("Room (Living Room, Bedroom, Kitchen)", color = HudSlateText) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ArcCyan,
                        unfocusedBorderColor = HudBorderCyan,
                        focusedTextColor = IceWhite,
                        unfocusedTextColor = IceWhite
                    )
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(SmartDeviceType.entries) { type ->
                        val active = type.name == selectedType
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) ArcCyan.copy(alpha = 0.25f) else ObsidianVoid)
                                .border(1.dp, if (active) ArcCyan else HudBorderCyan, RoundedCornerShape(8.dp))
                                .clickable { selectedType = type.name }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = type.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) ArcCyan else HudSlateText
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = webhookUrl,
                    onValueChange = { webhookUrl = it },
                    label = { Text("Optional HTTP Webhook URL (ESP32 / HA)", color = HudSlateText) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ArcCyan,
                        unfocusedBorderColor = HudBorderCyan,
                        focusedTextColor = IceWhite,
                        unfocusedTextColor = IceWhite
                    )
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name, tamilName, room, selectedType, webhookUrl) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ArcCyan,
                    contentColor = ObsidianVoid
                )
            ) {
                Text("ADD NODE")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", color = HudSlateText)
            }
        }
    )
}
