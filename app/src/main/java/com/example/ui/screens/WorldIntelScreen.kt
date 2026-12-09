package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Biotech
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.TempleHindu
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.remote.WorldDossier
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
import com.example.viewmodel.TranslatorUiState
import com.example.viewmodel.VisionUiState
import com.example.viewmodel.WorldIntelUiState

enum class IntelSubMode(val label: String) {
    ARCHIVE("WORLD"),
    VISION("VISION AI"),
    TRANSLATE("TRANSLATE")
}

private data class WorldDomain(
    val title: String,
    val tamilTitle: String,
    val icon: ImageVector,
    val accent: Color,
    val sampleTopics: List<String>
)

@Composable
fun WorldIntelScreen(
    uiState: WorldIntelUiState,
    visionState: VisionUiState,
    translatorState: TranslatorUiState,
    initialMode: IntelSubMode,
    isSpeaking: Boolean,
    onSearchTopic: (String) -> Unit,
    onSpeakDossier: (WorldDossier) -> Unit,
    onAnalyzeImage: (Bitmap, String) -> Unit,
    onTranslateText: (String, String) -> Unit,
    onSpeakCustom: (String, String) -> Unit,
    onStopVoice: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var activeMode by rememberSaveable { mutableStateOf(initialMode) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedDomainIndex by rememberSaveable { mutableStateOf(0) }
    var visionQuestion by rememberSaveable { mutableStateOf("") }
    var translateInput by rememberSaveable { mutableStateOf("") }
    var targetLanguage by rememberSaveable { mutableStateOf("Tamil (தமிழ்)") }

    LaunchedEffect(initialMode) {
        activeMode = initialMode
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            try {
                val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val src = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(src) { decoder, _, _ ->
                        decoder.isMutableRequired = true
                    }
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
                val scaled = scaleBitmapForVision(bmp)
                onAnalyzeImage(scaled, visionQuestion)
            } catch (_: Exception) {
            }
        }
    }

    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bmp ->
        if (bmp != null) {
            onAnalyzeImage(scaleBitmapForVision(bmp), visionQuestion)
        }
    }

    val domains = listOf(
        WorldDomain(
            title = "Earth & Countries",
            tamilTitle = "உலக நாடுகள்",
            icon = Icons.Filled.Public,
            accent = ArcCyan,
            sampleTopics = listOf("Earth", "India", "Japan", "United States", "Amazon Rainforest", "Mount Everest")
        ),
        WorldDomain(
            title = "Space & Cosmos",
            tamilTitle = "விண்வெளி",
            icon = Icons.Filled.RocketLaunch,
            accent = StarkGold,
            sampleTopics = listOf("Solar System", "Mars", "Black hole", "ISRO", "James Webb Space Telescope", "Milky Way")
        ),
        WorldDomain(
            title = "Science & Body",
            tamilTitle = "அறிவியல்",
            icon = Icons.Filled.Biotech,
            accent = TelemetryEmerald,
            sampleTopics = listOf("Quantum mechanics", "Human brain", "DNA", "Photosynthesis", "Electricity", "Relativity")
        ),
        WorldDomain(
            title = "Tech & AI",
            tamilTitle = "தொழில்நுட்பம்",
            icon = Icons.Filled.Memory,
            accent = Color(0xFF8C9EFF),
            sampleTopics = listOf("Artificial intelligence", "Robotics", "Internet", "Semiconductor", "Electric vehicle", "Fusion power")
        ),
        WorldDomain(
            title = "World History",
            tamilTitle = "உலக வரலாறு",
            icon = Icons.Filled.HistoryEdu,
            accent = Color(0xFFFF8A65),
            sampleTopics = listOf("Chola dynasty", "Indus Valley Civilisation", "Ancient Egypt", "World War II", "Renaissance", "Industrial Revolution")
        ),
        WorldDomain(
            title = "India & தமிழ்",
            tamilTitle = "இந்தியா & தமிழ்",
            icon = Icons.Filled.TempleHindu,
            accent = StarkGold,
            sampleTopics = listOf("Tamil Nadu", "Thirukkural", "Chennai", "Brihadisvara Temple", "A. P. J. Abdul Kalam", "Indian Constitution")
        )
    )

    val targetLanguages = listOf(
        "Tamil (தமிழ்)",
        "English",
        "Hindi (हिन्दी)",
        "Japanese",
        "Spanish",
        "French",
        "Arabic",
        "German"
    )

    val activeDomain = domains[selectedDomainIndex.coerceIn(domains.indices)]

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
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "STARK INTEL SUITE",
                            style = MaterialTheme.typography.headlineMedium,
                            color = ArcCyan
                        )
                        Text(
                            text = "World Archive • Vision Scanner • AI Translator",
                            style = MaterialTheme.typography.bodyMedium,
                            color = HudSlateText
                        )
                    }
                    HudStatusPill(
                        text = activeMode.label,
                        accentColor = TelemetryEmerald
                    )
                }
            }

            // 3-Mode Tactical Switcher: WORLD | VISION AI | TRANSLATE
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ElevatedHudPanel.copy(alpha = 0.72f))
                        .border(1.dp, HudBorderCyan, RoundedCornerShape(10.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IntelSubMode.entries.forEach { mode ->
                        val selected = activeMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) ArcCyan.copy(alpha = 0.24f) else Color.Transparent)
                                .border(
                                    width = if (selected) 1.dp else 0.dp,
                                    color = if (selected) ArcCyan else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .testTag("intel_mode_${mode.name.lowercase()}")
                                .clickable { activeMode = mode },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) ArcCyan else HudSlateText
                            )
                        }
                    }
                }
            }

            when (activeMode) {
                IntelSubMode.ARCHIVE -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.world_search_hint),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = HudSlateText
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        if (searchQuery.isNotBlank()) onSearchTopic(searchQuery)
                                    }
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ArcCyan,
                                    unfocusedBorderColor = HudBorderCyan,
                                    focusedTextColor = IceWhite,
                                    unfocusedTextColor = IceWhite,
                                    cursorColor = ArcCyan,
                                    focusedContainerColor = ElevatedHudPanel.copy(alpha = 0.75f),
                                    unfocusedContainerColor = ElevatedHudPanel.copy(alpha = 0.55f)
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("world_search_input")
                            )

                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(ArcCyan)
                                    .testTag("world_search_button")
                                    .clickable(enabled = searchQuery.isNotBlank()) {
                                        onSearchTopic(searchQuery)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = "Search world knowledge",
                                    tint = ObsidianVoid
                                )
                            }
                        }
                    }

                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(domains.indices.toList()) { idx ->
                                val domain = domains[idx]
                                val selected = idx == selectedDomainIndex
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (selected) domain.accent.copy(alpha = 0.22f) else ElevatedHudPanel.copy(alpha = 0.7f)
                                        )
                                        .border(
                                            1.dp,
                                            if (selected) domain.accent else HudBorderCyan,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .testTag("world_domain_$idx")
                                        .clickable { selectedDomainIndex = idx }
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = domain.icon,
                                        contentDescription = domain.title,
                                        tint = if (selected) domain.accent else HudSlateText,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = domain.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) IceWhite else HudSlateText
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "${activeDomain.title.uppercase()} • ${activeDomain.tamilTitle}",
                                style = MaterialTheme.typography.titleSmall,
                                color = activeDomain.accent
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(activeDomain.sampleTopics) { topic ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(activeDomain.accent.copy(alpha = 0.12f))
                                            .border(1.dp, activeDomain.accent.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                            .clickable {
                                                searchQuery = topic
                                                onSearchTopic(topic)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 9.dp)
                                    ) {
                                        Text(
                                            text = topic,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = IceWhite
                                        )
                                    }
                                }
                            }
                        }
                    }

                    when {
                        uiState.isLoading -> {
                            item {
                                HudPanelCard(modifier = Modifier.fillMaxWidth(), accentColor = StarkGold) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 18.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = ArcCyan,
                                            strokeWidth = 3.dp,
                                            modifier = Modifier.size(26.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = "SCANNING GLOBAL ARCHIVES FOR \"${uiState.activeQuery.uppercase()}\"…",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = StarkGold
                                        )
                                    }
                                }
                            }
                        }
                        uiState.errorMessage != null -> {
                            item {
                                HudPanelCard(modifier = Modifier.fillMaxWidth(), accentColor = AlertCrimson) {
                                    Text(uiState.errorMessage, style = MaterialTheme.typography.bodyMedium, color = IceWhite)
                                }
                            }
                        }
                        uiState.dossier != null -> {
                            val dossier = uiState.dossier
                            item {
                                DossierDetailCard(
                                    dossier = dossier,
                                    isSpeaking = isSpeaking,
                                    onSpeak = { onSpeakDossier(dossier) },
                                    onStop = onStopVoice,
                                    onSelectRelated = { related ->
                                        searchQuery = related
                                        onSearchTopic(related)
                                    }
                                )
                            }
                        }
                        else -> {
                            item {
                                HudPanelCard(modifier = Modifier.fillMaxWidth(), accentColor = ArcCyan) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = StarkGold)
                                        Text("GLOBAL KNOWLEDGE READY, BOSS", style = MaterialTheme.typography.titleSmall, color = ArcCyan)
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "Search any country, planet, historical empire, scientific discovery, Tamil literature, or world wonder above to open a full holographic dossier with robotic voice briefing.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = HudSlateText
                                    )
                                }
                            }
                        }
                    }
                }

                IntelSubMode.VISION -> {
                    item {
                        HudPanelCard(modifier = Modifier.fillMaxWidth(), accentColor = ArcCyan) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.CenterFocusStrong, contentDescription = null, tint = ArcCyan)
                                Text("J.A.R.V.I.S. VISION SCANNER", style = MaterialTheme.typography.titleSmall, color = ArcCyan)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Snap a live photo or pick any image to identify objects, read documents/signs, or translate text into English or தமிழ்.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = HudSlateText
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = visionQuestion,
                                onValueChange = { visionQuestion = it },
                                placeholder = {
                                    Text(
                                        text = "Optional question (e.g. Read this text / What is this?)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = HudSlateText
                                    )
                                },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ArcCyan,
                                    unfocusedBorderColor = HudBorderCyan,
                                    focusedTextColor = IceWhite,
                                    unfocusedTextColor = IceWhite
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("vision_question_input")
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { cameraPreviewLauncher.launch(null) },
                                    colors = ButtonDefaults.buttonColors(containerColor = ArcCyan, contentColor = ObsidianVoid),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("vision_camera_button")
                                ) {
                                    Icon(Icons.Filled.CameraAlt, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("SNAP PHOTO")
                                }
                                OutlinedButton(
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("vision_gallery_button")
                                ) {
                                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = StarkGold)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("PICK IMAGE", color = StarkGold)
                                }
                            }
                        }
                    }

                    visionState.selectedBitmap?.let { bmp ->
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.5.dp, ArcCyan, RoundedCornerShape(10.dp))
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Scanned visual target",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (visionState.isScanning) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(ObsidianVoid.copy(alpha = 0.55f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            CircularProgressIndicator(color = ArcCyan)
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text("ANALYZING VISUAL TARGET…", style = MaterialTheme.typography.labelMedium, color = ArcCyan)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    visionState.errorMessage?.let { err ->
                        item {
                            HudPanelCard(modifier = Modifier.fillMaxWidth(), accentColor = AlertCrimson) {
                                Text(err, style = MaterialTheme.typography.bodyMedium, color = IceWhite)
                            }
                        }
                    }

                    visionState.result?.let { res ->
                        item {
                            HudPanelCard(modifier = Modifier.fillMaxWidth(), accentColor = TelemetryEmerald) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    HudStatusPill(text = "VISION INTEL LOCKED", accentColor = TelemetryEmerald)
                                    IconButton(
                                        onClick = {
                                            if (isSpeaking) onStopVoice()
                                            else onSpeakCustom(res.spokenBrief, res.languageCode)
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isSpeaking) Icons.Filled.StopCircle else Icons.Filled.VolumeUp,
                                            contentDescription = "Speak visual analysis",
                                            tint = ArcCyan
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(res.title, style = MaterialTheme.typography.headlineSmall, color = IceWhite)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(res.details.ifBlank { res.spokenBrief }, style = MaterialTheme.typography.bodyLarge, color = IceWhite)
                                if (res.detectedItems.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text("DETECTED ELEMENTS", style = MaterialTheme.typography.labelSmall, color = StarkGold)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(res.detectedItems) { tag ->
                                            HudStatusPill(text = tag, accentColor = ArcCyan)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                IntelSubMode.TRANSLATE -> {
                    item {
                        HudPanelCard(modifier = Modifier.fillMaxWidth(), accentColor = StarkGold) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.Translate, contentDescription = null, tint = StarkGold)
                                Text("UNIVERSAL VOICE TRANSLATOR", style = MaterialTheme.typography.titleSmall, color = StarkGold)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = translateInput,
                                onValueChange = { translateInput = it },
                                placeholder = {
                                    Text(
                                        text = "Enter English, Tamil, or any text to translate…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = HudSlateText
                                    )
                                },
                                minLines = 2,
                                maxLines = 4,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = StarkGold,
                                    unfocusedBorderColor = HudBorderCyan,
                                    focusedTextColor = IceWhite,
                                    unfocusedTextColor = IceWhite
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("translator_input")
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("TARGET LANGUAGE", style = MaterialTheme.typography.labelSmall, color = HudSlateText)
                            Spacer(modifier = Modifier.height(6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(targetLanguages) { lang ->
                                    val selected = targetLanguage == lang
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (selected) StarkGold.copy(alpha = 0.22f) else ElevatedHudPanel)
                                            .border(
                                                1.dp,
                                                if (selected) StarkGold else HudBorderCyan,
                                                RoundedCornerShape(6.dp)
                                            )
                                            .clickable { targetLanguage = lang }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = lang,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) StarkGold else IceWhite
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { onTranslateText(translateInput, targetLanguage) },
                                enabled = translateInput.isNotBlank() && !translatorState.isTranslating,
                                colors = ButtonDefaults.buttonColors(containerColor = ArcCyan, contentColor = ObsidianVoid),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("translate_execute_button")
                            ) {
                                if (translatorState.isTranslating) {
                                    CircularProgressIndicator(color = ObsidianVoid, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("TRANSLATING…")
                                } else {
                                    Icon(Icons.Filled.Translate, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("TRANSLATE & SPEAK ALOUD")
                                }
                            }
                        }
                    }

                    translatorState.errorMessage?.let { err ->
                        item {
                            HudPanelCard(modifier = Modifier.fillMaxWidth(), accentColor = AlertCrimson) {
                                Text(err, style = MaterialTheme.typography.bodyMedium, color = IceWhite)
                            }
                        }
                    }

                    translatorState.result?.let { res ->
                        item {
                            HudPanelCard(modifier = Modifier.fillMaxWidth(), accentColor = TelemetryEmerald) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    HudStatusPill(text = res.targetLanguage.uppercase(), accentColor = TelemetryEmerald)
                                    IconButton(
                                        onClick = {
                                            if (isSpeaking) onStopVoice()
                                            else onSpeakCustom(res.translatedText, res.spokenLanguageCode)
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isSpeaking) Icons.Filled.StopCircle else Icons.Filled.VolumeUp,
                                            contentDescription = "Speak translation",
                                            tint = ArcCyan
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(res.translatedText, style = MaterialTheme.typography.headlineSmall, color = IceWhite)
                                if (res.pronunciation.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Pronunciation: ${res.pronunciation}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = StarkGold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun scaleBitmapForVision(src: Bitmap): Bitmap {
    val maxDim = 1024
    val w = src.width
    val h = src.height
    if (w <= maxDim && h <= maxDim) return src
    val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
    return Bitmap.createScaledBitmap(
        src,
        (w * ratio).toInt().coerceAtLeast(1),
        (h * ratio).toInt().coerceAtLeast(1),
        true
    )
}

@Composable
private fun DossierDetailCard(
    dossier: WorldDossier,
    isSpeaking: Boolean,
    onSpeak: () -> Unit,
    onStop: () -> Unit,
    onSelectRelated: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HudPanelCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("world_dossier_card"),
            accentColor = ArcCyan
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudStatusPill(text = dossier.sourceLabel, accentColor = TelemetryEmerald)
                IconButton(
                    onClick = if (isSpeaking) onStop else onSpeak,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("speak_dossier_button")
                ) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Filled.StopCircle else Icons.Filled.VolumeUp,
                        contentDescription = if (isSpeaking) "Stop briefing" else "Speak dossier in robotic voice",
                        tint = if (isSpeaking) TelemetryEmerald else ArcCyan
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(dossier.title, style = MaterialTheme.typography.headlineMedium, color = IceWhite)
            if (dossier.subtitle.isNotBlank()) {
                Text(dossier.subtitle, style = MaterialTheme.typography.labelMedium, color = StarkGold)
            }

            if (dossier.quickStats.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    dossier.quickStats.take(3).forEach { (label, value) ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ObsidianVoid.copy(alpha = 0.72f))
                                .border(1.dp, HudBorderCyan, RoundedCornerShape(8.dp))
                                .padding(8.dp)
                        ) {
                            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = HudSlateText)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(value, style = MaterialTheme.typography.labelMedium, color = ArcCyan)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text("COMPLETE INTELLIGENCE BRIEFING", style = MaterialTheme.typography.titleSmall, color = ArcCyan)
            Spacer(modifier = Modifier.height(6.dp))
            Text(dossier.deepDetails.ifBlank { dossier.summary }, style = MaterialTheme.typography.bodyLarge, color = IceWhite)

            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = if (isSpeaking) onStop else onSpeak,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isSpeaking) TelemetryEmerald else ArcCyan,
                    contentColor = ObsidianVoid
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Icon(
                    imageVector = if (isSpeaking) Icons.Filled.StopCircle else Icons.Filled.VolumeUp,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isSpeaking) "STOP ROBOTIC BRIEFING" else "READ BRIEFING ALOUD (ROBOTIC VOICE)")
            }
        }

        if (dossier.keyFacts.isNotEmpty()) {
            HudPanelCard(modifier = Modifier.fillMaxWidth(), accentColor = StarkGold) {
                Text("VERIFIED KEY FACTS", style = MaterialTheme.typography.titleSmall, color = StarkGold)
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    dossier.keyFacts.forEachIndexed { i, fact ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(String.format("%02d", i + 1), style = MaterialTheme.typography.labelMedium, color = ArcCyan)
                            Text(fact, style = MaterialTheme.typography.bodyMedium, color = IceWhite, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (dossier.relatedTopics.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("EXPLORE RELATED WORLD TOPICS", style = MaterialTheme.typography.titleSmall, color = HudSlateText)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(dossier.relatedTopics) { topic ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(ElevatedHudPanel)
                                .border(1.dp, ArcCyan.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                .clickable { onSelectRelated(topic) }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text(topic, style = MaterialTheme.typography.bodyMedium, color = ArcCyan)
                        }
                    }
                }
            }
        }
    }
}
