package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.JarvisSettings
import com.example.data.local.LanguageMode
import com.example.ui.components.ArcReactorStablePanel
import com.example.ui.components.AudioModulationModule
import com.example.ui.components.HudPanelCard
import com.example.ui.components.HudStatusPill
import com.example.ui.components.JarvisArmoredCoreStage
import com.example.ui.components.JarvisTopLeftTitleModule
import com.example.ui.components.SystemStatusOnlinePanel
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.ElevatedHudPanel
import com.example.ui.theme.HudBorderCyan
import com.example.ui.theme.HudSlateText
import com.example.ui.theme.IceWhite
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StarkGold
import com.example.ui.theme.TelemetryEmerald
import com.example.viewmodel.HudUiState

private data class QuickPromptChip(
    val label: String,
    val command: String,
    val isTamil: Boolean
)

private data class QuickDockAction(
    val label: String,
    val icon: ImageVector,
    val tint: Color,
    val tag: String,
    val onClick: () -> Unit
)

@Composable
fun CoreHudScreen(
    hudState: HudUiState,
    settings: JarvisSettings,
    isSpeaking: Boolean,
    isWakeWordArmed: Boolean,
    partialTranscript: String,
    audioLevel: Float,
    onReactorTap: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onSubmitCommand: (String) -> Unit,
    onSelectLanguage: (LanguageMode) -> Unit,
    onReplayVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onRetryCommand: () -> Unit,
    onDismissError: () -> Unit,
    onQuickCall: () -> Unit,
    onQuickSms: () -> Unit,
    onQuickWhatsApp: () -> Unit,
    onQuickYouTube: () -> Unit,
    onQuickInstagram: () -> Unit,
    onQuickFlashlight: () -> Unit,
    onOpenVision: () -> Unit,
    onDailyBriefing: () -> Unit,
    modifier: Modifier = Modifier
) {
    var textCommand by rememberSaveable { mutableStateOf("") }

    val quickPrompts = listOf(
        QuickPromptChip("Daily Briefing", "Daily briefing", false),
        QuickPromptChip("Open YouTube AR Rahman", "Open YouTube and play AR Rahman hits", false),
        QuickPromptChip("வீட்டு விளக்கு ஆன் செய்", "வீட்டு விளக்கை ஆன் செய்", true),
        QuickPromptChip("AC 22°C set pannu", "Master Bedroom AC 22 degrees set pannu", true),
        QuickPromptChip("Movie Night Protocol", "Activate Movie Night routine", false),
        QuickPromptChip("15% of 2400", "15% of 2400", false),
        QuickPromptChip("Set alarm 7 AM", "Set alarm for 7:00 AM", false),
        QuickPromptChip("Open Chrome", "Open Chrome", false)
    )

    val quickDock = listOf(
        QuickDockAction("Vision", Icons.Filled.CameraAlt, ArcCyan, "quick_vision_btn", onOpenVision),
        QuickDockAction("Briefing", Icons.Filled.VolumeUp, StarkGold, "quick_briefing_btn", onDailyBriefing),
        QuickDockAction("Call", Icons.Filled.Call, TelemetryEmerald, "quick_call_btn", onQuickCall),
        QuickDockAction("SMS", Icons.Filled.Sms, ArcCyan, "quick_sms_btn", onQuickSms),
        QuickDockAction("WhatsApp", Icons.Filled.Chat, Color(0xFF25D366), "quick_whatsapp_btn", onQuickWhatsApp),
        QuickDockAction("YouTube", Icons.Filled.PlayCircle, Color(0xFFFF4D4D), "quick_youtube_btn", onQuickYouTube),
        QuickDockAction("Insta", Icons.Filled.CameraAlt, Color(0xFFE1306C), "quick_instagram_btn", onQuickInstagram),
        QuickDockAction(
            if (hudState.telemetry.torchEnabled) "Torch ON" else "Torch",
            Icons.Filled.FlashlightOn,
            StarkGold,
            "quick_torch_btn",
            onQuickFlashlight
        )
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF071A2F),
                        Color(0xFF040E1B),
                        ObsidianVoid
                    )
                )
            )
    ) {
        // Subtle full-screen holographic blueprint radar rings behind all HUD elements
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height * 0.34f)
            val maxR = size.maxDimension * 0.6f
            listOf(0.32f, 0.52f, 0.74f, 0.96f).forEach { factor ->
                drawCircle(
                    color = ArcCyan.copy(alpha = 0.06f),
                    radius = maxR * factor,
                    center = center,
                    style = Stroke(width = 1.dp.toPx())
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 760.dp)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(top = 10.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Top Stark Dual Telemetry Row (matching uploaded image top-left & top-right)
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        JarvisTopLeftTitleModule(
                            reactorState = hudState.reactorState,
                            wakeWordArmed = isWakeWordArmed,
                            audioLevel = audioLevel,
                            modifier = Modifier.weight(1f)
                        )
                        AudioModulationModule(
                            audioLevel = audioLevel,
                            batteryPercent = hudState.telemetry.batteryPercent,
                            networkLabel = hudState.telemetry.networkLabel,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Error Banner if active
                item {
                    AnimatedVisibility(visible = hudState.errorBanner != null) {
                        hudState.errorBanner?.let { err ->
                            HudPanelCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                accentColor = AlertCrimson,
                                contentPadding = 10.dp
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = err,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = IceWhite,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (hudState.lastUserTranscript.isNotBlank()) {
                                            TextButton(
                                                onClick = onRetryCommand,
                                                modifier = Modifier.testTag("retry_command_button")
                                            ) {
                                                Text("RETRY", color = StarkGold)
                                            }
                                        }
                                        IconButton(
                                            onClick = onDismissError,
                                            modifier = Modifier.testTag("dismiss_error_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Dismiss error",
                                                tint = AlertCrimson
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Centerpiece Armored Robotic AI Face + 12 Glowing Triangles + Full-Width Cyan Waveforms
                item {
                    JarvisArmoredCoreStage(
                        reactorState = hudState.reactorState,
                        audioLevel = audioLevel,
                        wakeWordArmed = isWakeWordArmed,
                        partialTranscript = partialTranscript,
                        onTap = onReactorTap,
                        stageHeight = 286.dp
                    )
                }

                // Bottom-Left & Bottom-Right HUD Telemetry Panels (matching uploaded image)
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ArcReactorStablePanel(
                            batteryPercent = hudState.telemetry.batteryPercent,
                            volumePercent = hudState.telemetry.mediaVolumePercent,
                            audioLevel = audioLevel,
                            modifier = Modifier.weight(1f)
                        )
                        SystemStatusOnlinePanel(
                            audioLevel = audioLevel,
                            wakeWordArmed = isWakeWordArmed,
                            onToggleWakeWord = onToggleWakeWord,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Bilingual Language Mode Selector (compact tactical strip)
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(ElevatedHudPanel.copy(alpha = 0.6f))
                            .border(1.dp, HudBorderCyan.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        LanguageMode.entries.forEach { mode ->
                            val selected = settings.languageMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (selected) ArcCyan.copy(alpha = 0.22f) else Color.Transparent)
                                    .border(
                                        width = if (selected) 1.dp else 0.dp,
                                        color = if (selected) ArcCyan else Color.Transparent,
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .testTag("lang_mode_${mode.code}")
                                    .clickable { onSelectLanguage(mode) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.shortLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) ArcCyan else HudSlateText
                                )
                            }
                        }
                    }
                }

                // Holographic Command & Robotic Voice Output Visor
                item {
                    val badgeAccent = if (hudState.lastActionSucceeded) TelemetryEmerald else StarkGold
                    HudPanelCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .testTag("jarvis_response_card"),
                        accentColor = ArcCyan,
                        contentPadding = 12.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HudStatusPill(
                                text = hudState.lastActionBadge.take(30),
                                accentColor = badgeAccent
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (hudState.lastReplyLanguage.startsWith("ta")) "தமிழ்" else "EN-IN",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StarkGold
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                IconButton(
                                    onClick = if (isSpeaking) onStopVoice else onReplayVoice,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("replay_voice_button")
                                ) {
                                    Icon(
                                        imageVector = if (isSpeaking) Icons.Filled.StopCircle else Icons.Filled.VolumeUp,
                                        contentDescription = if (isSpeaking) "Stop speaking" else "Speak response in robotic voice",
                                        tint = if (isSpeaking) TelemetryEmerald else ArcCyan
                                    )
                                }
                            }
                        }

                        if (hudState.lastUserTranscript.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "CMD > ${hudState.lastUserTranscript}",
                                style = MaterialTheme.typography.labelMedium,
                                color = HudSlateText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = hudState.lastJarvisReply,
                            style = MaterialTheme.typography.bodyLarge,
                            color = IceWhite
                        )
                    }
                }

                // Direct Mobile Uplink Dock
                item {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "DIRECT MOBILE UPLINK",
                            style = MaterialTheme.typography.labelSmall,
                            color = HudSlateText
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(quickDock) { action ->
                                Column(
                                    modifier = Modifier
                                        .width(70.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(ElevatedHudPanel.copy(alpha = 0.78f))
                                        .border(1.dp, action.tint.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                        .testTag(action.tag)
                                        .clickable(onClick = action.onClick)
                                        .padding(vertical = 8.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(action.tint.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = action.icon,
                                            contentDescription = action.label,
                                            tint = action.tint,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    Text(
                                        text = action.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = IceWhite,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Quick Voice & Tap Command Protocols
                item {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "VOICE PROTOCOLS (ENGLISH / தமிழ்)",
                            style = MaterialTheme.typography.labelSmall,
                            color = HudSlateText
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(quickPrompts) { chip ->
                                val chipColor = if (chip.isTamil) StarkGold else ArcCyan
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(chipColor.copy(alpha = 0.12f))
                                        .border(1.dp, chipColor.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                        .clickable { onSubmitCommand(chip.command) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = chip.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = IceWhite
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Tactical Command Bar
            Row(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .background(ObsidianVoid.copy(alpha = 0.96f))
                    .border(width = 1.dp, color = HudBorderCyan.copy(alpha = 0.5f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = textCommand,
                    onValueChange = { textCommand = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.command_input_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = HudSlateText
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (textCommand.isNotBlank()) {
                                onSubmitCommand(textCommand)
                                textCommand = ""
                            }
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ArcCyan,
                        unfocusedBorderColor = HudBorderCyan,
                        focusedTextColor = IceWhite,
                        unfocusedTextColor = IceWhite,
                        cursorColor = ArcCyan,
                        focusedContainerColor = ElevatedHudPanel.copy(alpha = 0.7f),
                        unfocusedContainerColor = ElevatedHudPanel.copy(alpha = 0.5f)
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("command_text_input")
                )

                val isCoreListening = hudState.reactorState == com.example.viewmodel.ReactorState.LISTENING
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (isCoreListening) AlertCrimson.copy(alpha = 0.25f) else ElevatedHudPanel)
                        .border(
                            width = if (isCoreListening) 1.5.dp else 1.dp,
                            color = if (isCoreListening) AlertCrimson else ArcCyan.copy(alpha = 0.75f),
                            shape = CircleShape
                        )
                        .testTag("jarvis_direct_mic_button")
                        .clickable(onClick = onReactorTap),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isCoreListening) Icons.Filled.StopCircle else Icons.Filled.Mic,
                        contentDescription = if (isCoreListening) "Stop Jarvis mic and send" else "Speak to Jarvis mic",
                        tint = if (isCoreListening) AlertCrimson else ArcCyan,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(ArcCyan.copy(alpha = if (textCommand.isNotBlank()) 0.95f else 0.24f))
                        .testTag("send_command_button")
                        .clickable(enabled = textCommand.isNotBlank()) {
                            onSubmitCommand(textCommand)
                            textCommand = ""
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send command to Jarvis",
                        tint = if (textCommand.isNotBlank()) ObsidianVoid else ArcCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
