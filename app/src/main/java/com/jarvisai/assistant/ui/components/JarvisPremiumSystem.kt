package com.jarvisai.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvisai.assistant.ui.theme.JarvisColors

/** S14.1 — Premium design tokens for the JARVIS 2.0 command-center UI. */
object JarvisPremiumTokens {
    val ScreenPadding = 16.dp
    val SectionSpacing = 14.dp
    val CardRadius = 20.dp
    val ChipRadius = 999.dp
    val TileRadius = 18.dp
    val Accent = JarvisColors.NeonCyan
    val AccentSoft = JarvisColors.NeonCyan.copy(alpha = 0.14f)
    val Surface = JarvisColors.SurfaceDark.copy(alpha = 0.82f)
    val SurfaceBorder = JarvisColors.NeonCyan.copy(alpha = 0.18f)
}

@Composable
fun PremiumPanel(
    modifier: Modifier = Modifier,
    accent: Color = JarvisPremiumTokens.Accent,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(JarvisPremiumTokens.CardRadius)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        accent.copy(alpha = 0.08f),
                        JarvisPremiumTokens.Surface,
                        JarvisColors.DarkBackground.copy(alpha = 0.92f)
                    )
                )
            )
            .border(1.dp, accent.copy(alpha = 0.22f), shape)
            .padding(14.dp),
        content = content
    )
}

@Composable
fun PremiumSectionHeader(
    title: String,
    subtitle: String? = null,
    accent: Color = JarvisPremiumTokens.Accent
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.1.sp
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = JarvisColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PremiumStatusChip(
    label: String,
    accent: Color = JarvisPremiumTokens.Accent,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(JarvisPremiumTokens.ChipRadius))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(JarvisPremiumTokens.ChipRadius))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CommandActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color = JarvisPremiumTokens.Accent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(JarvisPremiumTokens.TileRadius)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(JarvisColors.SurfaceDark.copy(alpha = 0.72f))
            .border(1.dp, accent.copy(alpha = 0.18f), shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = JarvisColors.TextPrimary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = JarvisColors.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun PremiumMetricPill(
    label: String,
    value: String,
    accent: Color = JarvisPremiumTokens.Accent,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.08f))
            .border(1.dp, accent.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(label.uppercase(), color = JarvisColors.TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(value, color = accent, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
