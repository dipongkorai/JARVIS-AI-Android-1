package com.jarvisai.assistant.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvisai.assistant.R
import com.jarvisai.assistant.automation.PendingSensitiveAction
import com.jarvisai.assistant.ui.theme.JarvisColors

// Orb state type lives next to the shared state bus so Compose and the overlay agree.
typealias OrbState = OrbVisualState

@Composable
fun JarvisHudBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .animateContentSize()
            .fillMaxSize()
            .background(JarvisColors.Obsidian)
    ) {
        Image(
            painter = painterResource(R.drawable.jarvis_bg_dark),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.55f)
        )
        content()
    }
}

@Composable
fun JarvisReactorOrb(
    size: Dp = 210.dp,
    isActive: Boolean = false,
    rmsLevel: Float = 0f,
    onClick: (() -> Unit)? = null,
    state: OrbVisualState? = null,
    lowPower: Boolean = false
) {
    val visualState = state ?: if (isActive) OrbVisualState.LISTENING else OrbVisualState.IDLE
    val infiniteTransition = rememberInfiniteTransition(label = "orb_spin")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (lowPower) 14000 else when (visualState) {
                    OrbVisualState.PROCESSING -> 950
                    OrbVisualState.REASONING -> 1600
                    OrbVisualState.THINKING -> 2100
                    OrbVisualState.SPEAKING, OrbVisualState.RESPONDING -> 1800
                    OrbVisualState.LISTENING -> 2800
                    OrbVisualState.WAKE_WORD -> 3400
                    OrbVisualState.OFFLINE -> 16000
                    OrbVisualState.ERROR -> 8000
                    else -> 9000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_rotation"
    )
    val breath by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (lowPower) 2600 else 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathing_glow"
    )
    val pulseScale by animateFloatAsState(
        targetValue = when (visualState) {
            OrbVisualState.LISTENING -> 1f + rmsLevel * 0.18f
            OrbVisualState.SPEAKING, OrbVisualState.RESPONDING -> 1.03f + (breath - 0.94f) * 0.4f
            OrbVisualState.THINKING -> 1.02f + (breath - 0.94f) * 0.28f
            OrbVisualState.REASONING -> 1.02f + (breath - 0.94f) * 0.42f
            OrbVisualState.PROCESSING -> 1.02f + (breath - 0.94f) * 0.5f
            OrbVisualState.WAKE_WORD -> 1f + (breath - 0.94f) * 0.18f
            OrbVisualState.OFFLINE -> 0.98f
            OrbVisualState.ERROR -> 1.03f
            OrbVisualState.STOPPED -> 0.98f
            else -> breath
        },
        animationSpec = tween(140),
        label = "orb_pulse"
    )

    val coreColors = when (visualState) {
        OrbVisualState.ERROR -> listOf(Color(0xFFFFB15C), JarvisColors.WarningAmber, Color.Transparent)
        OrbVisualState.OFFLINE -> listOf(Color(0xFF6B93B7), Color(0xFF294766), Color.Transparent)
        OrbVisualState.STOPPED -> listOf(JarvisColors.TextSecondary, JarvisColors.CardBorder, Color.Transparent)
        else -> listOf(Color.White, JarvisColors.NeonCyan, JarvisColors.ElectricPurple, Color.Transparent)
    }
    val ringColors = when (visualState) {
        OrbVisualState.ERROR -> listOf(Color(0xFFFF9B45), JarvisColors.WarningAmber, Color.Transparent, Color(0xFFFF9B45))
        OrbVisualState.OFFLINE -> listOf(Color(0xFF5B9DCE), Color(0xFF18324E), Color.Transparent)
        OrbVisualState.STOPPED -> listOf(JarvisColors.TextSecondary, JarvisColors.CardBorder, Color.Transparent)
        else -> listOf(JarvisColors.NeonCyan, Color(0xFF2979FF), JarvisColors.ElectricPurple, Color.Transparent, JarvisColors.NeonCyan)
    }

    Box(
        modifier = Modifier
            .size(size)
            .scale(pulseScale)
            .clip(CircleShape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = androidx.compose.ui.geometry.Offset(this.size.width / 2f, this.size.height / 2f)
            val radius = minOf(this.size.width, this.size.height) / 2f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(coreColors[0].copy(alpha = 0.28f), coreColors[1].copy(alpha = 0.08f), Color.Transparent),
                    center = center,
                    radius = radius * 1.25f
                ),
                radius = radius * 1.25f,
                center = center
            )

            rotate(rotation) {
                drawArc(
                    brush = Brush.sweepGradient(ringColors),
                    startAngle = 0f,
                    sweepAngle = 290f,
                    useCenter = false,
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            rotate(-rotation * 1.4f) {
                val inset = radius * 0.13f
                drawArc(
                    brush = Brush.sweepGradient(ringColors.reversed()),
                    startAngle = 45f,
                    sweepAngle = 230f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(
                        this.size.width - inset * 2,
                        this.size.height - inset * 2
                    ),
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            rotate(rotation * 0.65f) {
                val inset = radius * 0.27f
                drawArc(
                    brush = Brush.sweepGradient(listOf(JarvisColors.NeonCyan, Color.Transparent, Color(0xFF2979FF))),
                    startAngle = 120f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(
                        this.size.width - inset * 2,
                        this.size.height - inset * 2
                    ),
                    style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            if (!lowPower || visualState == OrbVisualState.LISTENING || visualState == OrbVisualState.SPEAKING || visualState == OrbVisualState.RESPONDING) {
                val particleCount = if (lowPower) 6 else 14
                repeat(particleCount) { index ->
                    val angleRad = Math.toRadians((index * 360f / particleCount).toDouble() + rotation.toDouble() * 1.15).toFloat()
                    val orbit = radius * (0.84f + 0.05f * kotlin.math.sin(rotation * 0.03f + index))
                    val particle = androidx.compose.ui.geometry.Offset(
                        center.x + kotlin.math.cos(angleRad) * orbit,
                        center.y + kotlin.math.sin(angleRad) * orbit
                    )
                    drawCircle(
                        color = ringColors[index % ringColors.size].copy(alpha = if (visualState == OrbVisualState.STOPPED) 0.25f else 0.8f),
                        radius = (if (lowPower) 1.4f else 2.2f).dp.toPx(),
                        center = particle
                    )
                }

                val waveStrength = when (visualState) {
                    OrbVisualState.LISTENING -> 0.25f + rmsLevel * 0.75f
                    OrbVisualState.SPEAKING, OrbVisualState.RESPONDING -> 0.35f + 0.35f * kotlin.math.abs(kotlin.math.sin(rotation * 0.08f))
                    OrbVisualState.PROCESSING -> 0.48f
                    OrbVisualState.REASONING -> 0.44f
                    OrbVisualState.WAKE_WORD -> 0.28f
                    OrbVisualState.THINKING -> 0.32f
                    else -> 0.08f
                }
                if (waveStrength > 0.1f) {
                    repeat(28) { index ->
                        val angleRad = Math.toRadians((index * (360f / 28f)).toDouble()).toFloat()
                        val wave = 0.6f + 0.4f * kotlin.math.sin(index * 0.8f + rotation * 0.07f)
                        val inner = radius * 0.62f
                        val outer = inner + radius * 0.16f * waveStrength * wave
                        drawLine(
                            color = ringColors[index % ringColors.size].copy(alpha = 0.55f),
                            start = androidx.compose.ui.geometry.Offset(
                                center.x + kotlin.math.cos(angleRad) * inner,
                                center.y + kotlin.math.sin(angleRad) * inner
                            ),
                            end = androidx.compose.ui.geometry.Offset(
                                center.x + kotlin.math.cos(angleRad) * outer,
                                center.y + kotlin.math.sin(angleRad) * outer
                            ),
                            strokeWidth = 1.6.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(coreColors[0], coreColors[1], Color.Transparent),
                    center = center,
                    radius = radius * 0.42f
                ),
                radius = radius * 0.42f,
                center = center
            )
            if (visualState == OrbVisualState.ERROR) {
                val d = radius * 0.16f
                drawLine(JarvisColors.DangerRed, androidx.compose.ui.geometry.Offset(center.x - d, center.y - d), androidx.compose.ui.geometry.Offset(center.x + d, center.y + d), 3.dp.toPx())
                drawLine(JarvisColors.DangerRed, androidx.compose.ui.geometry.Offset(center.x + d, center.y - d), androidx.compose.ui.geometry.Offset(center.x - d, center.y + d), 3.dp.toPx())
            }
        }

        Image(
            painter = painterResource(R.drawable.jarvis_orb),
            contentDescription = "JARVIS Holographic Orb — ${visualState.name.lowercase()}",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(size * 0.72f)
                .alpha(when (visualState) {
                    OrbVisualState.STOPPED -> 0.35f
                    OrbVisualState.OFFLINE -> 0.48f
                    OrbVisualState.ERROR -> 0.72f
                    else -> 0.85f
                })
                .clip(CircleShape)
        )
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    borderColor: Color = JarvisColors.CardBorder,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = JarvisColors.CardDark),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun JarvisTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = JarvisColors.NeonCyan
                )
            }
        } else {
            Image(
                painter = painterResource(R.drawable.jarvis_logo),
                contentDescription = "JARVIS Logo",
                modifier = Modifier
                    .size(34.dp)
                    .padding(end = 4.dp)
            )
            Spacer(Modifier.width(8.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = JarvisColors.TextPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    fontSize = 10.sp
                )
            }
        }

        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
fun StatusPill(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val bg = if (active) JarvisColors.SuccessGreen.copy(alpha = 0.16f) else JarvisColors.WarningAmber.copy(alpha = 0.16f)
    val fg = if (active) JarvisColors.SuccessGreen else JarvisColors.WarningAmber
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.5f))
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun SensitiveActionDialog(
    action: PendingSensitiveAction,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val (title, body) = when (action) {
        is PendingSensitiveAction.Call ->
            "Confirm Phone Call" to "JARVIS requests confirmation before calling \"${action.target}\". Proceed?"
        is PendingSensitiveAction.Sms ->
            "Confirm SMS Composer" to "Open SMS composer to \"${action.recipient}\" with message:\n\"${action.body}\"?"
        is PendingSensitiveAction.WhatsAppVideoCall ->
            "Confirm WhatsApp Video Call" to "Open WhatsApp for a video call to \"${action.target}\"? JARVIS will open the chat; tap the video-call button to start it."
        is PendingSensitiveAction.WhatsAppMessage ->
            "Review WhatsApp Message" to "Prepare a message for \"${action.target}\"? Check the contact and message in WhatsApp, then tap Send there.\n\n${action.body}"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = JarvisColors.SurfaceDark,
        title = { Text(title, color = JarvisColors.NeonCyan) },
        text = { Text(body, color = JarvisColors.TextPrimary) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = JarvisColors.NeonCyan, contentColor = JarvisColors.Obsidian)
            ) {
                Text(if (action is PendingSensitiveAction.WhatsAppMessage) "Prepare draft" else "Confirm")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel", color = JarvisColors.TextSecondary)
            }
        }
    )
}

/** -------------------------------------------------------------------------- */
/**  NEW DESIGN SYSTEM – AI COMMAND CENTER                                     */
/** -------------------------------------------------------------------------- */

/**
 * Animated circuit-board grid background. Faint cyan grid lines with a slow
 * breathing glow; low-power mode reduces animation cost.
 */
@Composable
fun CircuitGridBackground(
    modifier: Modifier = Modifier,
    lowPower: Boolean = false
) {
    val pulse by animateFloatAsState(
        targetValue = if (lowPower) 0.15f else 0.45f,
        animationSpec = tween(
            durationMillis = if (lowPower) 6000 else 3000,
            easing = LinearOutSlowInEasing
        ),
        label = "circuit_pulse"
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(JarvisColors.Obsidian)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height
            val spacing = 40f
            val strokeWidth = 1f

            // Vertical grid lines
            var x = 0f
            while (x <= width) {
                drawLine(
                    color = JarvisColors.CircuitGrid.copy(alpha = pulse),
                    start = androidx.compose.ui.geometry.Offset(x, 0f),
                    end = androidx.compose.ui.geometry.Offset(x, height),
                    strokeWidth = strokeWidth
                )
                x += spacing
            }
            // Horizontal grid lines
            var y = 0f
            while (y <= height) {
                drawLine(
                    color = JarvisColors.CircuitGrid.copy(alpha = pulse),
                    start = androidx.compose.ui.geometry.Offset(0f, y),
                    end = androidx.compose.ui.geometry.Offset(width, y),
                    strokeWidth = strokeWidth
                )
                y += spacing
            }

            // Faint luminous crosshair at center for the AI Core anchor
            val cx = width / 2f
            val cy = height / 2f
            drawLine(
                color = JarvisColors.CircuitGlow.copy(alpha = pulse * 0.6f),
                start = androidx.compose.ui.geometry.Offset(cx - 60f, cy),
                end = androidx.compose.ui.geometry.Offset(cx + 60f, cy),
                strokeWidth = 1.5f
            )
            drawLine(
                color = JarvisColors.CircuitGlow.copy(alpha = pulse * 0.6f),
                start = androidx.compose.ui.geometry.Offset(cx, cy - 60f),
                end = androidx.compose.ui.geometry.Offset(cx, cy + 60f),
                strokeWidth = 1.5f
            )
        }
    }
}

/**
 * Premium glass-like panel with a thin luminous border. The border brightens
 * when [active] is true.
 */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    borderColor: Color = JarvisColors.GlassBorder,
    active: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val border = if (active) JarvisColors.GlassBorderActive else borderColor
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .border(BorderStroke(1.dp, border)),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = JarvisColors.GlassSurface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            content = content
        )
    }
}

/**
 * Status chip showing online/offline connection state honestly.
 */
@Composable
fun ConnectionStatusChip(
    hasInternet: Boolean,
    modifier: Modifier = Modifier
) {
    val active = hasInternet
    val bg = if (active) JarvisColors.StatusOnline.copy(alpha = 0.16f) else JarvisColors.StatusOffline.copy(alpha = 0.16f)
    val fg = if (active) JarvisColors.StatusOnline else JarvisColors.StatusOffline
    Surface(
        modifier = modifier,
        color = bg,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.5f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            androidx.compose.foundation.Canvas(Modifier.size(6.dp)) {
                drawCircle(if (active) fg else fg, radius = 3.dp.toPx())
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (active) "ONLINE" else "OFFLINE",
                color = fg,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

/**
 * A single connected module node. Tapping navigates to its route.
 * The [accent] color drives the neon border and connector-line glow.
 */
@Composable
fun ModuleNode(
    title: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false
) {
    val pulse by animateFloatAsState(
        targetValue = if (active) 1f else 0.5f,
        animationSpec = tween(1500),
        label = "module_pulse"
    )
    Box(
        modifier = modifier
            .size(120.dp)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.25f * pulse), Color.Transparent),
                            center = Alignment.Center,
                            radius = 22.dp.toPx()
                        )
                    )
                    .border(BorderStroke(1.dp, accent.copy(alpha = 0.8f * pulse)), CircleShape)
                    .clip(CircleShape)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                color = JarvisColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Draws a glowing connector line between two points in the [DrawScope].
 */
internal fun DrawScope.connectorLine(
    from: androidx.compose.ui.geometry.Offset,
    to: androidx.compose.ui.geometry.Offset,
    color: Color,
    pulse: Float,
    width: Dp = 1.5.dp
) {
    drawLine(
        color = color.copy(alpha = 0.35f + 0.45f * pulse),
        start = from,
        end = to,
        strokeWidth = width.toPx(),
        cap = StrokeCap.Round
    )
}

/**
 * Describes one connected module shown around the AI Core.
 */
data class DashboardModule(
    val id: String,
    val title: String,
    val icon: ImageVector,
    val route: String,
    val accent: Color
)

/**
 * Layout for the six connected module nodes arranged around the central AI Core.
 * Module nodes are placed in an arc to the left of the orb, with neon connector
 * lines drawn from each node toward the orb edge.
 */
@Composable
fun ConnectedModuleLayout(
    orbCenter: androidx.compose.ui.geometry.Offset,
    orbRadius: Float,
    modules: List<DashboardModule>,
    activeModule: String?,
    onModuleClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize()
    ) {
        // Neon connector lines drawn behind the nodes
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = orbCenter.x
            val cy = orbCenter.y

            modules.forEachIndexed { index, module ->
                val angle = Math.toRadians(180.0 - index * 20.0).toFloat()
                val nodeDistance = orbRadius + 70f
                val nodeX = cx + kotlin.math.cos(angle) * nodeDistance
                val nodeY = cy + kotlin.math.sin(angle) * nodeDistance

                val edgeDistance = orbRadius + 8f
                val edgeX = cx + kotlin.math.cos(angle) * edgeDistance
                val edgeY = cy + kotlin.math.sin(angle) * edgeDistance

                val pulse = if (activeModule == module.id) 1f else 0.5f
                connectorLine(
                    from = androidx.compose.ui.geometry.Offset(nodeX, nodeY),
                    to = androidx.compose.ui.geometry.Offset(edgeX, edgeY),
                    color = module.accent,
                    pulse = pulse
                )
            }
        }

        // Module nodes positioned absolutely in an arc to the left of the orb
        modules.forEachIndexed { index, module ->
            val angle = Math.toRadians(180.0 - index * 20.0).toFloat()
            val nodeDistance = orbRadius + 70f
            val nodeX = orbCenter.x + kotlin.math.cos(angle) * nodeDistance
            val nodeY = orbCenter.y + kotlin.math.sin(angle) * nodeDistance

            Box(
                modifier = Modifier
                    .offset(
                        x = { (nodeX - 60f).dp },
                        y = { (nodeY - 60f).dp }
                    )
                    .size(120.dp)
                    .clickable { onModuleClick(module.id) },
                contentAlignment = Alignment.Center
            ) {
                ModuleNode(
                    title = module.title,
                    icon = module.icon,
                    accent = module.accent,
                    active = activeModule == module.id,
                    onClick = {}
                )
            }
        }
    }
}

/**
 * Compact navigation drawer launcher button. Opens the module drawer screen
 * for all secondary features not shown on the home dashboard.
 */
@Composable
fun ModuleLauncherButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.size(52.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = JarvisColors.GlassSurface,
            shape = CircleShape,
            modifier = Modifier
                .size(48.dp)
                .border(BorderStroke(1.dp, JarvisColors.CardBorder))
                .clickable { onClick() }
        ) {
            Icon(
                imageVector = Icons.Default.MoreHoriz,
                contentDescription = "Open module launcher",
                tint = JarvisColors.NeonCyan,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/** A single transcript message bubble in the Live Transcript panel. */
@Composable
fun TranscriptMessage(
    sender: String,
    text: String,
    isUser: Boolean,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = if (isUser) "YOU" else "JARVIS",
            style = MaterialTheme.typography.labelMedium,
            color = if (isUser) accent else JarvisColors.NeonCyan,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = JarvisColors.TextPrimary,
            maxLines = 3
        )
    }
}

/** Stop AI button – interrupts TTS and clears listening state. */
@Composable
fun StopAiButton(
    onClick: () -> Unit,
    isActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isActive) JarvisColors.DangerRed else JarvisColors.CardBorder,
            contentColor = if (isActive) JarvisColors.Obsidian else JarvisColors.TextSecondary
        ),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Stop,
                contentDescription = "Stop AI",
                tint = if (isActive) JarvisColors.Obsidian else JarvisColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "STOP AI",
                color = if (isActive) JarvisColors.Obsidian else JarvisColors.TextSecondary,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )
        }
    }
}

/** Simple feature tile used by the secondary module launcher screen. */
data class DashboardTile(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val route: String,
    val accent: Color = JarvisColors.NeonCyan
)
