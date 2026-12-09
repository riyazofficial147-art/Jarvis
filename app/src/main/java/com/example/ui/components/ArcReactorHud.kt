package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.ArcCyanGlow
import com.example.ui.theme.ElevatedHudPanel
import com.example.ui.theme.HudBorderCyan
import com.example.ui.theme.HudSlateText
import com.example.ui.theme.IceWhite
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StarkGold
import com.example.ui.theme.TelemetryEmerald
import com.example.viewmodel.ReactorState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

private val HudAmber = Color(0xFFFF9826)
private val HudPrismSteel = Color(0xFF1A3A52)
private val HudPrismEdge = Color(0xFF4CD6FF)

/**
 * Full-bleed centerpiece replicating the uploaded J.A.R.V.I.S. AI Interface:
 * - Armored metallic robotic AI face with glowing cyan eyes & vocal resonator core
 * - 12 glowing triangular cyan arc-reactor prisms in a radial ring
 * - Concentric cyan & amber precision calibration HUD rings
 * - Edge-to-edge multi-layered glowing cyan horizontal soundwave ribbons surging through the mouth core
 */
@Composable
fun JarvisArmoredCoreStage(
    reactorState: ReactorState,
    audioLevel: Float,
    wakeWordArmed: Boolean,
    partialTranscript: String,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    stageHeight: Dp = 286.dp
) {
    val infinite = rememberInfiniteTransition(label = "jarvis_stage")
    val slowAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (reactorState) {
                    ReactorState.THINKING -> 4500
                    ReactorState.LISTENING -> 8500
                    ReactorState.SPEAKING -> 9500
                    else -> 24000
                },
                easing = LinearEasing
            )
        ),
        label = "slow_angle"
    )
    val counterAngle by infinite.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (reactorState) {
                    ReactorState.THINKING -> 3000
                    ReactorState.LISTENING -> 5600
                    else -> 15000
                },
                easing = LinearEasing
            )
        ),
        label = "counter_angle"
    )
    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (reactorState) {
                    ReactorState.LISTENING -> 620
                    ReactorState.SPEAKING -> 700
                    ReactorState.THINKING -> 520
                    else -> 2100
                },
                easing = LinearEasing
            )
        ),
        label = "wave_phase"
    )
    val coreBreath by infinite.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "core_breath"
    )

    val smoothLevel by animateFloatAsState(
        targetValue = audioLevel.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 380f),
        label = "smooth_audio"
    )

    val primaryColor by animateColorAsState(
        targetValue = when (reactorState) {
            ReactorState.IDLE -> ArcCyan
            ReactorState.LISTENING -> ArcCyanGlow
            ReactorState.THINKING -> StarkGold
            ReactorState.SPEAKING -> Color(0xFF00F5D4)
            ReactorState.ERROR -> AlertCrimson
        },
        animationSpec = tween(260),
        label = "primary_core_color"
    )

    val actionDesc = when (reactorState) {
        ReactorState.LISTENING -> "Tap to send voice command to Jarvis"
        ReactorState.SPEAKING -> "Tap to stop Jarvis robotic speech"
        ReactorState.THINKING -> "Jarvis is analyzing your command"
        ReactorState.ERROR -> "Tap to retry command"
        ReactorState.IDLE -> "Tap Jarvis core to speak"
    }

    val coreRingDiameter = (stageHeight * 0.90f).coerceAtMost(272.dp)
    val helmetDiameter = coreRingDiameter * 0.57f

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(stageHeight)
            .semantics { contentDescription = actionDesc }
            .testTag("arc_reactor_mic_button")
            .clickable(role = Role.Button, onClick = onTap)
    ) {
        // Layer 1: Outer blueprint rings, amber calibration bars, and 12 glowing triangular prisms
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val ringRadius = (size.minDimension * 0.45f)

            // Deep cyan radial aura behind entire reactor
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.28f + smoothLevel * 0.16f),
                        primaryColor.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = ringRadius * 1.38f
                ),
                radius = ringRadius * 1.38f,
                center = center
            )

            // Outer concentric HUD blueprint rings
            drawCircle(
                color = primaryColor.copy(alpha = 0.16f),
                radius = ringRadius * 1.18f,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )
            drawCircle(
                color = primaryColor.copy(alpha = 0.28f),
                radius = ringRadius * 1.04f,
                center = center,
                style = Stroke(width = 1.2.dp.toPx())
            )

            // 8 Amber cardinal calibration bars around the outer ring (matching reference)
            for (i in 0 until 8) {
                val deg = i * 45f - 90f
                val rad = deg * (PI / 180.0)
                val innerR = ringRadius * 1.03f
                val outerR = ringRadius * 1.14f
                drawLine(
                    color = HudAmber.copy(alpha = 0.92f),
                    start = Offset(
                        center.x + (cos(rad) * innerR).toFloat(),
                        center.y + (sin(rad) * innerR).toFloat()
                    ),
                    end = Offset(
                        center.x + (cos(rad) * outerR).toFloat(),
                        center.y + (sin(rad) * outerR).toFloat()
                    ),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Rotating inner amber tactical arc ring (between triangles and helmet)
            val innerAmberR = ringRadius * 0.67f
            val amberTopLeft = Offset(center.x - innerAmberR, center.y - innerAmberR)
            val amberSize = Size(innerAmberR * 2f, innerAmberR * 2f)
            for (seg in 0 until 6) {
                drawArc(
                    color = HudAmber.copy(alpha = 0.72f),
                    startAngle = counterAngle + seg * 60f,
                    sweepAngle = 34f,
                    useCenter = false,
                    topLeft = amberTopLeft,
                    size = amberSize,
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Butt)
                )
            }

            // 60 Precision micro-ticks inside amber ring
            val tickInner = ringRadius * 0.60f
            val tickOuter = ringRadius * 0.65f
            for (t in 0 until 60) {
                val rad = (t * 6f + slowAngle * 0.35f) * (PI / 180.0)
                val isMajor = t % 5 == 0
                drawLine(
                    color = if (isMajor) HudAmber.copy(alpha = 0.75f) else primaryColor.copy(alpha = 0.35f),
                    start = Offset(
                        center.x + (cos(rad) * tickInner).toFloat(),
                        center.y + (sin(rad) * tickInner).toFloat()
                    ),
                    end = Offset(
                        center.x + (cos(rad) * tickOuter).toFloat(),
                        center.y + (sin(rad) * tickOuter).toFloat()
                    ),
                    strokeWidth = if (isMajor) 1.8.dp.toPx() else 0.9.dp.toPx()
                )
            }

            // 12 Glowing Triangular Arc-Reactor Prisms arranged in a 360-degree ring pointing inward
            val prismCenterR = ringRadius * 0.855f
            val prismOuterR = ringRadius * 0.985f
            val prismInnerR = ringRadius * 0.72f
            val halfAngleRad = (11.5 * PI / 180.0)
            val prismGlow = (0.72f + smoothLevel * 0.28f) * coreBreath

            for (i in 0 until 12) {
                val deg = i * 30f - 90f + (if (reactorState == ReactorState.THINKING) slowAngle * 0.2f else 0f)
                val rad = deg * (PI / 180.0)

                val tip = Offset(
                    center.x + (cos(rad) * prismInnerR).toFloat(),
                    center.y + (sin(rad) * prismInnerR).toFloat()
                )
                val outerLeft = Offset(
                    center.x + (cos(rad - halfAngleRad) * prismOuterR).toFloat(),
                    center.y + (sin(rad - halfAngleRad) * prismOuterR).toFloat()
                )
                val outerRight = Offset(
                    center.x + (cos(rad + halfAngleRad) * prismOuterR).toFloat(),
                    center.y + (sin(rad + halfAngleRad) * prismOuterR).toFloat()
                )

                val outerPath = Path().apply {
                    moveTo(tip.x, tip.y)
                    lineTo(outerLeft.x, outerLeft.y)
                    lineTo(outerRight.x, outerRight.y)
                    close()
                }
                // Metallic armored housing
                drawPath(path = outerPath, color = HudPrismSteel.copy(alpha = 0.92f))
                drawPath(
                    path = outerPath,
                    color = HudPrismEdge.copy(alpha = 0.65f),
                    style = Stroke(width = 1.3.dp.toPx(), join = StrokeJoin.Round)
                )

                // Inner glowing cyan plasma triangle
                val innerTipR = prismInnerR + (prismOuterR - prismInnerR) * 0.22f
                val innerBaseR = prismOuterR - (prismOuterR - prismInnerR) * 0.16f
                val innerHalfAngle = halfAngleRad * 0.64
                val iTip = Offset(
                    center.x + (cos(rad) * innerTipR).toFloat(),
                    center.y + (sin(rad) * innerTipR).toFloat()
                )
                val iLeft = Offset(
                    center.x + (cos(rad - innerHalfAngle) * innerBaseR).toFloat(),
                    center.y + (sin(rad - innerHalfAngle) * innerBaseR).toFloat()
                )
                val iRight = Offset(
                    center.x + (cos(rad + innerHalfAngle) * innerBaseR).toFloat(),
                    center.y + (sin(rad + innerHalfAngle) * innerBaseR).toFloat()
                )
                val innerPath = Path().apply {
                    moveTo(iTip.x, iTip.y)
                    lineTo(iLeft.x, iLeft.y)
                    lineTo(iRight.x, iRight.y)
                    close()
                }
                val glowCenter = Offset(
                    center.x + (cos(rad) * prismCenterR).toFloat(),
                    center.y + (sin(rad) * prismCenterR).toFloat()
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primaryColor.copy(alpha = 0.42f * prismGlow), Color.Transparent),
                        center = glowCenter,
                        radius = ringRadius * 0.20f
                    ),
                    radius = ringRadius * 0.20f,
                    center = glowCenter
                )
                drawPath(
                    path = innerPath,
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFE6FFFF).copy(alpha = prismGlow),
                            primaryColor.copy(alpha = 0.92f * prismGlow)
                        ),
                        center = glowCenter,
                        radius = ringRadius * 0.16f
                    )
                )
            }
        }

        // Layer 2: Centered Metallic Robotic AI Helmet Core blended cleanly into circular HUD frame
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(helmetDiameter)
                .clip(CircleShape)
                .background(ObsidianVoid)
        ) {
            Image(
                painter = painterResource(id = R.drawable.jarvis_helmet_core_1796741260809),
                contentDescription = "J.A.R.V.I.S. AI Armored Core",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // Radial edge vignette + glowing mouth vocal resonator pulse
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension / 2f
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color.Transparent,
                        0.72f to Color.Transparent,
                        0.92f to ObsidianVoid.copy(alpha = 0.72f),
                        1.0f to ObsidianVoid
                    ),
                    radius = r,
                    center = center
                )
                drawCircle(
                    color = primaryColor.copy(alpha = 0.75f),
                    radius = r - 1.dp.toPx(),
                    center = center,
                    style = Stroke(width = 1.6.dp.toPx())
                )
                // Mouth vocal resonator pulse
                val mouthCenter = Offset(center.x, center.y + size.height * 0.04f)
                val mouthRadius = r * (0.19f + smoothLevel * 0.12f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFE0FFFF).copy(alpha = 0.45f + smoothLevel * 0.45f),
                            primaryColor.copy(alpha = 0.35f + smoothLevel * 0.35f),
                            Color.Transparent
                        ),
                        center = mouthCenter,
                        radius = mouthRadius * 1.5f
                    ),
                    radius = mouthRadius * 1.5f,
                    center = mouthCenter
                )
            }
        }

        // Layer 3: Full-width Multi-Layered Electric-Cyan Horizontal Soundwave Ribbons sweeping through mouth
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val midY = size.height * 0.515f
            val isEnergized = reactorState == ReactorState.LISTENING ||
                reactorState == ReactorState.SPEAKING ||
                reactorState == ReactorState.THINKING
            val baseAmp = if (isEnergized) {
                (22.dp.toPx() + smoothLevel * 30.dp.toPx())
            } else {
                12.dp.toPx() + smoothLevel * 18.dp.toPx()
            }

            // 5 layered holographic wave strands (outer ribbons + high-frequency voice spike carrier)
            val layers = listOf(
                Triple(0.32f, 3.6.dp.toPx(), 0.0f),
                Triple(0.55f, 2.0.dp.toPx(), 0.7f),
                Triple(0.88f, 1.5.dp.toPx(), 1.4f),
                Triple(0.45f, 1.1.dp.toPx(), 2.2f),
                Triple(0.95f, 1.2.dp.toPx(), 3.1f)
            )

            val steps = 110
            layers.forEachIndexed { idx, (alpha, strokeW, phaseOffset) ->
                val path = Path()
                for (s in 0..steps) {
                    val t = s.toFloat() / steps
                    val x = t * w
                    // Envelope peaks strongly on the left & right wings and tapers smoothly at edges + center mouth
                    val distFromCenter = abs(t - 0.5f) * 2f
                    val wingEnvelope = (
                        exp(-((distFromCenter - 0.36f) * (distFromCenter - 0.36f) / 0.065f).toDouble()) +
                            0.55 * exp(-((distFromCenter - 0.72f) * (distFromCenter - 0.72f) / 0.055f).toDouble()) +
                            0.22 * (1.0 - distFromCenter)
                        ).toFloat()

                    val freq = if (idx == 2 || idx == 4) 24.0 else (10.0 + idx * 3.5)
                    val carrier = sin(t * freq * PI + wavePhase * (1.0 + idx * 0.35) + phaseOffset).toFloat()
                    val harmonic = sin(t * (freq * 0.45) * PI - wavePhase * 1.4).toFloat()
                    val y = midY + (carrier * 0.72f + harmonic * 0.28f) * baseAmp * wingEnvelope * (if (idx % 2 == 0) 1f else -0.82f)

                    if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                val color = when {
                    idx == 4 -> Color(0xFFE6FFFF).copy(alpha = alpha)
                    idx == 0 -> primaryColor.copy(alpha = alpha * 0.65f)
                    else -> primaryColor.copy(alpha = alpha)
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }

        // Layer 4: Crisp bottom interactive status callout overlaid neatly under the ring
        val statusText = when {
            reactorState == ReactorState.LISTENING && partialTranscript.isNotBlank() -> partialTranscript.take(38).uppercase()
            reactorState == ReactorState.LISTENING -> "LISTENING • SPEAK TO JARVIS"
            reactorState == ReactorState.THINKING && partialTranscript.isNotBlank() -> partialTranscript.take(38).uppercase()
            reactorState == ReactorState.THINKING -> "ANALYZING COMMAND…"
            reactorState == ReactorState.SPEAKING && partialTranscript.isNotBlank() -> partialTranscript.take(38).uppercase()
            reactorState == ReactorState.SPEAKING -> "SPEAKING • TAP TO STOP"
            reactorState == ReactorState.ERROR -> "TAP TO RETRY"
            wakeWordArmed && partialTranscript.isNotBlank() -> partialTranscript.take(38).uppercase()
            wakeWordArmed -> "WAKE ARMED • SAY \"JARVIS\""
            else -> "MIC OFF • TAP CORE OR BG WAKE"
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .clip(RoundedCornerShape(4.dp))
                .background(ObsidianVoid.copy(alpha = 0.86f))
                .border(1.dp, primaryColor.copy(alpha = 0.75f), RoundedCornerShape(4.dp))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                color = primaryColor
            )
        }
    }
}

/**
 * Top-Left HUD Module matching the uploaded image:
 * J.A.R.V.I.S. / AI INTERFACE + amber hazard ticks + VOICE RECOGNITION // ACTIVE + live bar equalizer.
 */
@Composable
fun JarvisTopLeftTitleModule(
    reactorState: ReactorState,
    wakeWordArmed: Boolean,
    audioLevel: Float,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "spec_bars")
    val animPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "spec_phase"
    )
    val statusLabel = when {
        reactorState == ReactorState.LISTENING -> "LISTENING"
        reactorState == ReactorState.SPEAKING -> "SPEAKING"
        reactorState == ReactorState.THINKING -> "ANALYZING"
        wakeWordArmed -> "WAKE \"JARVIS\""
        else -> "MIC OFF"
    }
    val statusTint = when {
        reactorState == ReactorState.LISTENING -> ArcCyanGlow
        reactorState == ReactorState.SPEAKING -> TelemetryEmerald
        reactorState == ReactorState.THINKING -> StarkGold
        wakeWordArmed -> TelemetryEmerald
        else -> HudSlateText
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Angled J.A.R.V.I.S. AI INTERFACE badge with amber hazard stripes
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val stroke = 1.5.dp.toPx()
                    drawLine(ArcCyan, Offset(0f, 0f), Offset(size.width * 0.62f, 0f), stroke)
                    drawLine(ArcCyan, Offset(0f, 0f), Offset(0f, size.height), stroke * 1.4f)
                    drawLine(ArcCyan.copy(alpha = 0.7f), Offset(0f, size.height), Offset(size.width, size.height), stroke)
                    // Amber diagonal hazard stripes at top-right
                    val startX = size.width * 0.66f
                    for (i in 0 until 5) {
                        val x = startX + i * 7.dp.toPx()
                        if (x < size.width - 2.dp.toPx()) {
                            drawLine(
                                color = HudAmber,
                                start = Offset(x, 6.dp.toPx()),
                                end = Offset(x + 4.dp.toPx(), 0f),
                                strokeWidth = 3.dp.toPx()
                            )
                        }
                    }
                }
                .background(ElevatedHudPanel.copy(alpha = 0.55f))
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Column {
                Text(
                    text = "J.A.R.V.I.S.",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp
                    ),
                    color = IceWhite
                )
                Text(
                    text = "AI INTERFACE",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                    color = ArcCyan
                )
            }
        }

        // VOICE RECOGNITION // ACTIVE strip
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(14.dp)
                    .background(statusTint)
            )
            Text(
                text = "VOICE // $statusLabel",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, letterSpacing = 0.8.sp),
                color = IceWhite,
                maxLines = 1
            )
        }

        // Mini bar-spectrum equalizer graph (matching top-left of reference image)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .background(ObsidianVoid.copy(alpha = 0.55f))
                .border(0.6.dp, HudBorderCyan.copy(alpha = 0.6f))
                .padding(horizontal = 4.dp, vertical = 3.dp)
        ) {
            val barCount = 24
            val gap = size.width / barCount
            val barW = (gap * 0.58f).coerceAtLeast(1.5.dp.toPx())
            val boost = 0.35f + audioLevel * 0.65f
            for (i in 0 until barCount) {
                val centerBias = 1f - abs(i - barCount / 2f) / (barCount / 2f)
                val wave = (sin(animPhase + i * 0.55f) * 0.5f + 0.5f)
                val frac = (0.14f + wave * boost * (0.4f + centerBias * 0.6f)).coerceIn(0.12f, 1f)
                val h = size.height * frac
                drawRect(
                    color = if (i % 5 == 0) IceWhite.copy(alpha = 0.85f) else statusTint.copy(alpha = 0.85f),
                    topLeft = Offset(i * gap, size.height - h),
                    size = Size(barW, h)
                )
            }
        }
    }
}

/**
 * Top-Right HUD Module matching the uploaded image:
 * AUDIO FREQUENCY MODULATION + live symmetric modulation graph + circular cyan/amber radar dial.
 */
@Composable
fun AudioModulationModule(
    audioLevel: Float,
    batteryPercent: Int,
    networkLabel: String,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "audio_mod")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing)),
        label = "mod_phase"
    )
    val dialSpin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing)),
        label = "dial_spin"
    )

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = "AUDIO MODULATION",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, letterSpacing = 1.sp),
            color = IceWhite,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(ArcCyan.copy(alpha = 0.7f))
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Symmetric audio frequency modulation bars
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
            ) {
                val midY = size.height / 2f
                drawLine(
                    color = HudBorderCyan.copy(alpha = 0.55f),
                    start = Offset(0f, midY),
                    end = Offset(size.width, midY),
                    strokeWidth = 0.8.dp.toPx()
                )
                val count = 20
                val step = size.width / count
                val boost = 0.35f + audioLevel * 0.65f
                for (i in 0 until count) {
                    val env = sin(i.toFloat() / (count - 1) * PI).toFloat()
                    val v = abs(sin(phase + i * 0.65f)).toFloat() * env * boost
                    val halfH = (size.height * 0.46f * v).coerceAtLeast(2.dp.toPx())
                    val x = i * step + step * 0.5f
                    drawLine(
                        color = if (v > 0.55f) IceWhite else ArcCyan,
                        start = Offset(x, midY - halfH),
                        end = Offset(x, midY + halfH),
                        strokeWidth = 1.8.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // Circular amber/cyan radar telemetry dial
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = size.minDimension / 2f - 2.dp.toPx()
                    drawCircle(color = ArcCyan.copy(alpha = 0.25f), radius = r, center = c, style = Stroke(1.dp.toPx()))
                    drawArc(
                        color = ArcCyan,
                        startAngle = dialSpin,
                        sweepAngle = 210f,
                        useCenter = false,
                        topLeft = Offset(c.x - r, c.y - r),
                        size = Size(r * 2f, r * 2f),
                        style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                    val innerR = r * 0.72f
                    drawArc(
                        color = HudAmber,
                        startAngle = -dialSpin * 1.4f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = Offset(c.x - innerR, c.y - innerR),
                        size = Size(innerR * 2f, innerR * 2f),
                        style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Butt)
                    )
                }
                Text(
                    text = "$batteryPercent%",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                    color = IceWhite
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "NET: $networkLabel",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = ArcCyan
            )
            Text(
                text = "PWR: $batteryPercent%",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = HudAmber
            )
        }
    }
}

/**
 * Bottom-Left HUD Panel matching the uploaded image:
 * ARC REACTOR CORE // STABLE + mini circular dial + live metric bars.
 */
@Composable
fun ArcReactorStablePanel(
    batteryPercent: Int,
    volumePercent: Int,
    audioLevel: Float,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "stable_dial")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(11000, easing = LinearEasing)),
        label = "stable_spin"
    )

    Column(
        modifier = modifier
            .background(ElevatedHudPanel.copy(alpha = 0.48f))
            .border(0.8.dp, HudBorderCyan.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(11.dp)
                    .background(HudAmber)
            )
            Text(
                text = "ARC CORE // STABLE",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.8.sp),
                color = ArcCyan,
                maxLines = 1
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Canvas(modifier = Modifier.size(38.dp)) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension / 2f - 2.dp.toPx()
                drawCircle(color = ArcCyan.copy(alpha = 0.25f), radius = r, center = c, style = Stroke(1.5.dp.toPx()))
                drawArc(
                    color = ArcCyan,
                    startAngle = spin,
                    sweepAngle = 230f,
                    useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(2.2.dp.toPx())
                )
                drawArc(
                    color = HudAmber,
                    startAngle = spin + 245f,
                    sweepAngle = 80f,
                    useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(3.dp.toPx())
                )
                drawCircle(color = ArcCyan.copy(alpha = 0.65f), radius = r * 0.42f, center = c, style = Stroke(1.dp.toPx()))
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MiniMetricBar("PWR", batteryPercent / 100f, ArcCyan)
                MiniMetricBar("VOL", volumePercent / 100f, HudAmber)
                MiniMetricBar("MIC", (0.2f + audioLevel * 0.8f).coerceIn(0f, 1f), TelemetryEmerald)
            }
        }
    }
}

@Composable
private fun MiniMetricBar(label: String, fraction: Float, tint: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
            color = HudSlateText,
            modifier = Modifier.width(24.dp)
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(4.dp)
        ) {
            drawRoundRect(
                color = ObsidianVoid.copy(alpha = 0.85f),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
            drawRoundRect(
                color = tint,
                size = Size(size.width * fraction.coerceIn(0.05f, 1f), size.height),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
        }
    }
}

/**
 * Bottom-Right HUD Panel matching the uploaded image:
 * SYSTEM STATUS: ONLINE + live oscilloscope trace + interactive BG WAKE status pill.
 */
@Composable
fun SystemStatusOnlinePanel(
    audioLevel: Float,
    wakeWordArmed: Boolean,
    onToggleWakeWord: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "sys_osc")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing)),
        label = "osc_phase"
    )
    val wakeAccent = if (wakeWordArmed) TelemetryEmerald else HudAmber

    Column(
        modifier = modifier
            .background(ElevatedHudPanel.copy(alpha = 0.48f))
            .border(0.8.dp, HudBorderCyan.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "STATUS: ONLINE",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.8.sp),
                color = ArcCyan,
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(wakeAccent.copy(alpha = if (wakeWordArmed) 0.25f else 0.14f))
                    .border(0.8.dp, wakeAccent, RoundedCornerShape(4.dp))
                    .testTag("wake_word_hud_toggle")
                    .clickable { onToggleWakeWord(!wakeWordArmed) }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (wakeWordArmed) "BG WAKE: ON" else "BG WAKE: OFF",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                    color = wakeAccent
                )
            }
        }

        // Live horizontal oscilloscope trace (matching bottom-right of reference image)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(ObsidianVoid.copy(alpha = 0.65f))
                .border(0.6.dp, HudBorderCyan.copy(alpha = 0.5f))
                .padding(horizontal = 3.dp, vertical = 2.dp)
        ) {
            val midY = size.height / 2f
            drawLine(
                color = HudBorderCyan.copy(alpha = 0.45f),
                start = Offset(0f, midY),
                end = Offset(size.width, midY),
                strokeWidth = 0.7.dp.toPx()
            )
            val path = Path()
            val pts = 48
            val amp = size.height * (0.20f + audioLevel * 0.26f)
            for (i in 0..pts) {
                val t = i.toFloat() / pts
                val env = sin(t * PI).toFloat()
                val y = midY + sin(t * 14.0 * PI + phase).toFloat() * cos(t * 4.0 * PI - phase * 0.7).toFloat() * amp * env
                val x = t * size.width
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = if (wakeWordArmed) TelemetryEmerald else ArcCyan,
                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
fun HudPanelCard(
    modifier: Modifier = Modifier,
    accentColor: Color = ArcCyan,
    contentPadding: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        ElevatedHudPanel.copy(alpha = 0.90f),
                        ObsidianVoid.copy(alpha = 0.92f)
                    )
                )
            )
            .border(width = 1.dp, color = HudBorderCyan.copy(alpha = 0.7f), shape = shape)
            .drawBehind {
                val bracketLen = 12.dp.toPx()
                val stroke = 2.dp.toPx()
                val c = accentColor.copy(alpha = 0.88f)
                drawLine(c, Offset(0f, bracketLen), Offset(0f, 0f), stroke)
                drawLine(c, Offset(0f, 0f), Offset(bracketLen, 0f), stroke)
                drawLine(c, Offset(size.width - bracketLen, size.height), Offset(size.width, size.height), stroke)
                drawLine(c, Offset(size.width, size.height - bracketLen), Offset(size.width, size.height), stroke)
            }
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun RoboticWaveformStrip(
    active: Boolean,
    audioLevel: Float,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "wave_strip")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "wave_phase"
    )
    Row(
        modifier = modifier.height(22.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val barCount = 15
        for (i in 0 until barCount) {
            val centerFactor = 1f - abs(i - barCount / 2f) / (barCount / 2f)
            val heightFrac = if (active) {
                val osc = (sin(phase + i * 0.7f) * 0.5f + 0.5f)
                (0.22f + osc * (0.45f + audioLevel * 0.4f) * (0.5f + centerFactor * 0.5f)).coerceIn(0.18f, 1f)
            } else {
                0.18f + centerFactor * 0.14f
            }
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(22.dp * heightFrac)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accentColor.copy(alpha = if (active) 0.92f else 0.35f))
            )
        }
    }
}

@Composable
fun HudStatusPill(
    text: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(accentColor.copy(alpha = 0.14f))
            .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(accentColor)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accentColor
        )
    }
}
