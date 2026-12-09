package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.screens.CoreHudScreen
import com.example.ui.screens.IntelSubMode
import com.example.ui.screens.MobileControlScreen
import com.example.ui.screens.SmartHomeScreen
import com.example.ui.screens.TerminalVoiceScreen
import com.example.ui.screens.WorldIntelScreen
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.DeepHudSurface
import com.example.ui.theme.HudSlateText
import com.example.ui.theme.ObsidianVoid
import com.example.viewmodel.JarvisViewModel
import com.example.viewmodel.ReactorState

enum class JarvisTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HUD("hud_core", R.string.nav_hud, Icons.Filled.RadioButtonChecked, Icons.Outlined.RadioButtonChecked),
    WORLD("world_intel", R.string.nav_world, Icons.Filled.Public, Icons.Outlined.Public),
    MOBILE("mobile_control", R.string.nav_mobile, Icons.Filled.PhoneAndroid, Icons.Outlined.PhoneAndroid),
    SMARTHOME("smart_home", R.string.nav_smarthome, Icons.Filled.Home, Icons.Outlined.Home),
    TERMINAL("voice_terminal", R.string.nav_terminal, Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq)
}

private enum class PendingMicAction {
    NONE,
    LISTEN_NOW,
    ENABLE_WAKE_WORD
}

@Composable
fun JarvisAppShell(
    viewModel: JarvisViewModel,
    externalVoiceTrigger: Int = 0
) {
    val context = LocalContext.current
    var currentTab by rememberSaveable { mutableStateOf(JarvisTab.HUD) }
    var intelSubMode by rememberSaveable { mutableStateOf(IntelSubMode.ARCHIVE) }
    var pendingMicAction by remember { mutableStateOf(PendingMicAction.NONE) }

    val hudState by viewModel.hudState.collectAsStateWithLifecycle()
    val worldIntelState by viewModel.worldIntelState.collectAsStateWithLifecycle()
    val visionState by viewModel.visionState.collectAsStateWithLifecycle()
    val translatorState by viewModel.translatorState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val devices by viewModel.smartDevices.collectAsStateWithLifecycle()
    val routines by viewModel.routines.collectAsStateWithLifecycle()
    val commandLogs by viewModel.commandLogs.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val isWakeWordArmed by viewModel.isWakeWordArmed.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val audioLevel by viewModel.audioLevel.collectAsStateWithLifecycle()
    val ttsStatus by viewModel.ttsLanguagesStatus.collectAsStateWithLifecycle()

    val multiPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val action = pendingMicAction
        pendingMicAction = PendingMicAction.NONE
        if (micGranted) {
            when (action) {
                PendingMicAction.LISTEN_NOW -> viewModel.startVoiceListening()
                PendingMicAction.ENABLE_WAKE_WORD -> viewModel.setWakeWordMode(true)
                PendingMicAction.NONE -> Unit
            }
        } else {
            viewModel.showMicError("Microphone permission denied, Boss. Allow Microphone in Android Settings to use voice commands and background wake.")
        }
    }

    LaunchedEffect(externalVoiceTrigger) {
        if (externalVoiceTrigger > 0) {
            currentTab = JarvisTab.HUD
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                viewModel.startVoiceListening()
            } else {
                pendingMicAction = PendingMicAction.LISTEN_NOW
                multiPermLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            }
        }
    }

    val handleReactorTap: () -> Unit = {
        when {
            viewModel.isForegroundMicListening() -> {
                // Stop foreground capture immediately and process what Boss just spoke
                viewModel.stopVoiceListening()
            }
            hudState.reactorState == ReactorState.SPEAKING -> {
                viewModel.stopSpeaking()
            }
            else -> {
                val hasMic = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    viewModel.startVoiceListening()
                } else {
                    pendingMicAction = PendingMicAction.LISTEN_NOW
                    multiPermLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                }
            }
        }
    }

    val handleToggleWakeWord: (Boolean) -> Unit = { enable ->
        if (!enable) {
            viewModel.setWakeWordMode(false)
        } else {
            val needed = mutableListOf<String>()
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (needed.isEmpty()) {
                viewModel.setWakeWordMode(true)
            } else {
                pendingMicAction = PendingMicAction.ENABLE_WAKE_WORD
                multiPermLauncher.launch(needed.toTypedArray())
            }
        }
    }

    BackHandler(enabled = currentTab != JarvisTab.HUD) {
        currentTab = JarvisTab.HUD
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid)
    ) {
        val useRail = maxWidth >= 600.dp

        if (useRail) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                NavigationRail(
                    containerColor = DeepHudSurface,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    JarvisTab.entries.forEach { tab ->
                        val selected = currentTab == tab
                        NavigationRailItem(
                            selected = selected,
                            onClick = { currentTab = tab },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = stringResource(tab.labelRes)
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(tab.labelRes),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = ObsidianVoid,
                                selectedTextColor = ArcCyan,
                                indicatorColor = ArcCyan,
                                unselectedIconColor = HudSlateText,
                                unselectedTextColor = HudSlateText
                            ),
                            modifier = Modifier.testTag("nav_${tab.route}")
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    TabContent(
                        currentTab = currentTab,
                        intelSubMode = intelSubMode,
                        viewModel = viewModel,
                        hudState = hudState,
                        worldIntelState = worldIntelState,
                        visionState = visionState,
                        translatorState = translatorState,
                        settings = settings,
                        devices = devices,
                        routines = routines,
                        commandLogs = commandLogs,
                        isSpeaking = isSpeaking,
                        isWakeWordArmed = isWakeWordArmed,
                        partialTranscript = partialTranscript,
                        audioLevel = audioLevel,
                        ttsStatus = ttsStatus,
                        onReactorTap = handleReactorTap,
                        onToggleWakeWord = handleToggleWakeWord,
                        onOpenVision = {
                            intelSubMode = IntelSubMode.VISION
                            currentTab = JarvisTab.WORLD
                        }
                    )
                }
            }
        } else {
            Scaffold(
                containerColor = ObsidianVoid,
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    NavigationBar(
                        containerColor = DeepHudSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        JarvisTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ObsidianVoid,
                                    selectedTextColor = ArcCyan,
                                    indicatorColor = ArcCyan,
                                    unselectedIconColor = HudSlateText,
                                    unselectedTextColor = HudSlateText
                                ),
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                TabContent(
                    currentTab = currentTab,
                    intelSubMode = intelSubMode,
                    viewModel = viewModel,
                    hudState = hudState,
                    worldIntelState = worldIntelState,
                    visionState = visionState,
                    translatorState = translatorState,
                    settings = settings,
                    devices = devices,
                    routines = routines,
                    commandLogs = commandLogs,
                    isSpeaking = isSpeaking,
                    isWakeWordArmed = isWakeWordArmed,
                    partialTranscript = partialTranscript,
                    audioLevel = audioLevel,
                    ttsStatus = ttsStatus,
                    onReactorTap = handleReactorTap,
                    onToggleWakeWord = handleToggleWakeWord,
                    onOpenVision = {
                        intelSubMode = IntelSubMode.VISION
                        currentTab = JarvisTab.WORLD
                    },
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }
    }
}

@Composable
private fun TabContent(
    currentTab: JarvisTab,
    intelSubMode: IntelSubMode,
    viewModel: JarvisViewModel,
    hudState: com.example.viewmodel.HudUiState,
    worldIntelState: com.example.viewmodel.WorldIntelUiState,
    visionState: com.example.viewmodel.VisionUiState,
    translatorState: com.example.viewmodel.TranslatorUiState,
    settings: com.example.data.local.JarvisSettings,
    devices: List<com.example.data.local.SmartDeviceEntity>,
    routines: List<com.example.data.local.AutomationRoutineEntity>,
    commandLogs: List<com.example.data.local.CommandLogEntity>,
    isSpeaking: Boolean,
    isWakeWordArmed: Boolean,
    partialTranscript: String,
    audioLevel: Float,
    ttsStatus: String,
    onReactorTap: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onOpenVision: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (currentTab) {
        JarvisTab.HUD -> CoreHudScreen(
            hudState = hudState,
            settings = settings,
            isSpeaking = isSpeaking,
            isWakeWordArmed = isWakeWordArmed,
            partialTranscript = partialTranscript,
            audioLevel = audioLevel,
            onReactorTap = onReactorTap,
            onToggleWakeWord = onToggleWakeWord,
            onSubmitCommand = viewModel::processUserCommand,
            onSelectLanguage = viewModel::setLanguageMode,
            onReplayVoice = viewModel::replayLastResponse,
            onStopVoice = viewModel::stopSpeaking,
            onRetryCommand = viewModel::retryLastCommand,
            onDismissError = viewModel::dismissError,
            onQuickCall = { viewModel.quickDial("") },
            onQuickSms = { viewModel.quickSms("", "") },
            onQuickWhatsApp = { viewModel.quickWhatsApp("", "") },
            onQuickYouTube = { viewModel.quickYouTube("") },
            onQuickInstagram = { viewModel.quickInstagram("") },
            onQuickFlashlight = viewModel::quickToggleFlashlight,
            onOpenVision = onOpenVision,
            onDailyBriefing = viewModel::runDailyBriefing,
            modifier = modifier
        )

        JarvisTab.WORLD -> WorldIntelScreen(
            uiState = worldIntelState,
            visionState = visionState,
            translatorState = translatorState,
            initialMode = intelSubMode,
            isSpeaking = isSpeaking,
            onSearchTopic = viewModel::searchWorldIntel,
            onSpeakDossier = viewModel::speakWorldDossier,
            onAnalyzeImage = viewModel::analyzeVisionImage,
            onTranslateText = viewModel::translatePhrase,
            onSpeakCustom = viewModel::speakCustomText,
            onStopVoice = viewModel::stopSpeaking,
            modifier = modifier
        )

        JarvisTab.MOBILE -> MobileControlScreen(
            telemetry = hudState.telemetry,
            onDial = viewModel::quickDial,
            onSendSms = viewModel::quickSms,
            onOpenWhatsApp = viewModel::quickWhatsApp,
            onOpenYouTube = viewModel::quickYouTube,
            onOpenInstagram = viewModel::quickInstagram,
            onSetAlarm = viewModel::quickSetAlarm,
            onOpenApp = viewModel::quickOpenApp,
            onToggleFlashlight = viewModel::quickToggleFlashlight,
            onSetVolume = viewModel::setMediaVolume,
            onOpenSettings = viewModel::quickOpenSettings,
            modifier = modifier
        )

        JarvisTab.SMARTHOME -> SmartHomeScreen(
            devices = devices,
            routines = routines,
            selectedRoom = hudState.selectedRoomFilter,
            onSelectRoom = viewModel::selectRoomFilter,
            onToggleDevice = viewModel::toggleSmartDevice,
            onUpdateLevel = viewModel::updateSmartDeviceLevel,
            onAllDevicesPower = viewModel::setAllSmartDevices,
            onRunRoutine = viewModel::runRoutine,
            onAddDevice = viewModel::addSmartDevice,
            onDeleteDevice = viewModel::deleteSmartDevice,
            modifier = modifier
        )

        JarvisTab.TERMINAL -> TerminalVoiceScreen(
            settings = settings,
            isWakeWordArmed = isWakeWordArmed,
            ttsLanguagesStatus = ttsStatus,
            commandLogs = commandLogs,
            onToggleWakeWord = onToggleWakeWord,
            onSelectVoiceProfile = viewModel::setVoiceProfile,
            onSetPitch = viewModel::setVoicePitch,
            onSetRate = viewModel::setVoiceRate,
            onToggleAutoSpeak = viewModel::setAutoSpeak,
            onToggleSfx = viewModel::setRoboticSfx,
            onTestEnglishVoice = { viewModel.testRoboticVoice(tamil = false) },
            onTestTamilVoice = { viewModel.testRoboticVoice(tamil = true) },
            onClearHistory = viewModel::clearHistory,
            modifier = modifier
        )
    }
}
