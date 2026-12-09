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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.CommandLogEntity
import com.example.data.local.JarvisSettings
import com.example.data.local.RoboticVoiceProfile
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TerminalVoiceScreen(
    settings: JarvisSettings,
    isWakeWordArmed: Boolean,
    ttsLanguagesStatus: String,
    commandLogs: List<CommandLogEntity>,
    onToggleWakeWord: (Boolean) -> Unit,
    onSelectVoiceProfile: (RoboticVoiceProfile) -> Unit,
    onSetPitch: (Float) -> Unit,
    onSetRate: (Float) -> Unit,
    onToggleAutoSpeak: (Boolean) -> Unit,
    onToggleSfx: (Boolean) -> Unit,
    onTestEnglishVoice: () -> Unit,
    onTestTamilVoice: () -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "ROBOTIC VOICE CORE",
                            style = MaterialTheme.typography.headlineMedium,
                            color = ArcCyan
                        )
                        Text(
                            text = "Synthesizer tuning & mission telemetry logs",
                            style = MaterialTheme.typography.bodyMedium,
                            color = HudSlateText
                        )
                    }
                    HudStatusPill(
                        text = ttsLanguagesStatus,
                        accentColor = TelemetryEmerald
                    )
                }
            }

            // Robotic Voice Profile Selector
            item {
                HudPanelCard(
                    modifier = Modifier.fillMaxWidth(),
                    accentColor = ArcCyan
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RecordVoiceOver,
                            contentDescription = null,
                            tint = ArcCyan
                        )
                        Text(
                            text = "ROBOTIC VOICE MODULATION",
                            style = MaterialTheme.typography.titleSmall,
                            color = ArcCyan
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RoboticVoiceProfile.entries.chunked(2).forEach { rowProfiles ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowProfiles.forEach { profile ->
                                    val selected = settings.voiceProfile == profile
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (selected) ArcCyan.copy(alpha = 0.2f) else ObsidianVoid.copy(alpha = 0.7f)
                                            )
                                            .border(
                                                1.dp,
                                                if (selected) ArcCyan else HudBorderCyan,
                                                RoundedCornerShape(10.dp)
                                            )
                                            .testTag("voice_profile_${profile.id}")
                                            .clickable { onSelectVoiceProfile(profile) }
                                            .padding(10.dp)
                                    ) {
                                        Text(
                                            text = profile.label,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = if (selected) ArcCyan else IceWhite
                                        )
                                        Text(
                                            text = profile.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = HudSlateText
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Pitch slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("ROBOTIC PITCH", style = MaterialTheme.typography.labelMedium, color = HudSlateText)
                        Text(
                            text = String.format(Locale.US, "%.2fx", settings.voicePitch),
                            style = MaterialTheme.typography.labelMedium,
                            color = ArcCyan
                        )
                    }
                    Slider(
                        value = settings.voicePitch,
                        onValueChange = onSetPitch,
                        valueRange = 0.50f..1.30f,
                        colors = SliderDefaults.colors(
                            thumbColor = ArcCyan,
                            activeTrackColor = ArcCyan,
                            inactiveTrackColor = HudBorderCyan
                        ),
                        modifier = Modifier.testTag("voice_pitch_slider")
                    )

                    // Rate slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("SPEECH CADENCE", style = MaterialTheme.typography.labelMedium, color = HudSlateText)
                        Text(
                            text = String.format(Locale.US, "%.2fx", settings.voiceRate),
                            style = MaterialTheme.typography.labelMedium,
                            color = StarkGold
                        )
                    }
                    Slider(
                        value = settings.voiceRate,
                        onValueChange = onSetRate,
                        valueRange = 0.70f..1.45f,
                        colors = SliderDefaults.colors(
                            thumbColor = StarkGold,
                            activeTrackColor = StarkGold,
                            inactiveTrackColor = HudBorderCyan
                        ),
                        modifier = Modifier.testTag("voice_rate_slider")
                    )

                    // Toggles
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Wake Word: \"Jarvis\"", style = MaterialTheme.typography.bodyMedium, color = IceWhite)
                            Text("Say \"Jarvis\" hands-free (Addresses you as Boss)", style = MaterialTheme.typography.labelSmall, color = HudSlateText)
                        }
                        Switch(
                            checked = isWakeWordArmed,
                            onCheckedChange = onToggleWakeWord,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianVoid,
                                checkedTrackColor = TelemetryEmerald
                            ),
                            modifier = Modifier.testTag("wake_word_settings_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-Speak Robotic Replies", style = MaterialTheme.typography.bodyMedium, color = IceWhite)
                        Switch(
                            checked = settings.autoSpeak,
                            onCheckedChange = onToggleAutoSpeak,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianVoid,
                                checkedTrackColor = ArcCyan
                            ),
                            modifier = Modifier.testTag("auto_speak_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Iron Man HUD Audio Chimes", style = MaterialTheme.typography.bodyMedium, color = IceWhite)
                        Switch(
                            checked = settings.roboticSfxEnabled,
                            onCheckedChange = onToggleSfx,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianVoid,
                                checkedTrackColor = StarkGold
                            ),
                            modifier = Modifier.testTag("robotic_sfx_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Live Test Robotic Speech Buttons (EN-IN & TA-IN)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onTestEnglishVoice,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ArcCyan,
                                contentColor = ObsidianVoid
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("test_en_voice_button")
                        ) {
                            Icon(Icons.Filled.GraphicEq, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("TEST EN-IN")
                        }

                        OutlinedButton(
                            onClick = onTestTamilVoice,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("test_ta_voice_button")
                        ) {
                            Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = StarkGold)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("தமிழ் TEST", color = StarkGold)
                        }
                    }
                }
            }

            // Mission Command Log Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "MISSION LOG (${commandLogs.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = HudSlateText
                    )
                    if (commandLogs.isNotEmpty()) {
                        TextButton(
                            onClick = onClearHistory,
                            modifier = Modifier.testTag("clear_logs_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteSweep,
                                contentDescription = "Clear logs",
                                tint = AlertCrimson
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("CLEAR", color = AlertCrimson)
                        }
                    }
                }
            }

            if (commandLogs.isEmpty()) {
                item {
                    HudPanelCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = HudBorderCyan
                    ) {
                        Text(
                            text = "No commands logged yet. Speak to J.A.R.V.I.S. on the HUD Core or trigger any mobile/smart-home action to record telemetry here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = HudSlateText
                        )
                    }
                }
            } else {
                items(commandLogs, key = { it.id }) { log ->
                    HudPanelCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = if (log.succeeded) TelemetryEmerald else AlertCrimson,
                        contentPadding = 12.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = log.actionSummary.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (log.succeeded) TelemetryEmerald else AlertCrimson
                            )
                            Text(
                                text = "${if (log.spokenLanguage.startsWith("ta")) "தமிழ்" else "EN"} • ${timeFormatter.format(Date(log.timestamp))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = HudSlateText
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "> ${log.userText}",
                            style = MaterialTheme.typography.labelMedium,
                            color = ArcCyan
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = log.jarvisReply,
                            style = MaterialTheme.typography.bodyMedium,
                            color = IceWhite
                        )
                    }
                }
            }
        }
    }
}
