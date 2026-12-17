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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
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
