package com.jarvisai.assistant.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvisai.assistant.data.preferences.AssistantLanguage
import com.jarvisai.assistant.navigation.JarvisRoutes
import com.jarvisai.assistant.permissions.PermissionDashboardHelper
import com.jarvisai.assistant.presentation.SettingsViewModel
import com.jarvisai.assistant.services.AssistantServiceState
import com.jarvisai.assistant.services.BatteryOptimizationHelper
import com.jarvisai.assistant.services.JarvisServiceController
import com.jarvisai.assistant.services.ServiceStatusBus
import com.jarvisai.assistant.services.WakeWordPolicy
import com.jarvisai.assistant.ui.components.GlassCard
import com.jarvisai.assistant.ui.components.JarvisHudBackground
import com.jarvisai.assistant.ui.components.JarvisTopBar
import com.jarvisai.assistant.ui.components.PremiumPanel
import com.jarvisai.assistant.ui.components.PremiumSectionHeader
import com.jarvisai.assistant.ui.components.PremiumStatusChip
import com.jarvisai.assistant.ui.components.StatusPill
import com.jarvisai.assistant.domain.cognitive.IntelligenceMode
import com.jarvisai.assistant.domain.cognitive.ProviderSelectionPolicy
import com.jarvisai.assistant.domain.cognitive.UnavailableLocalModelProvider
import com.jarvisai.assistant.domain.cognitive.intelligenceModeDetail
import com.jarvisai.assistant.ui.theme.JarvisColors
import com.jarvisai.assistant.voice.TtsVoiceInspector
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ServiceDiagnosticsScreen(
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val context = LocalContext.current
    val settings by settingsViewModel.settings.collectAsState()
    val voice by settingsViewModel.voiceStatus.collectAsState()
    val voiceSession by settingsViewModel.voiceSession.collectAsState()
    val providerConfigs by settingsViewModel.providerConfigs.collectAsState()
    val termuxConnection by com.jarvisai.assistant.ui.components.TermuxConnectionBus.state.collectAsState()
    val timeFormat = remember { java.text.SimpleDateFormat("MMM d, h:mm a", java.util.Locale.getDefault()) }
    val wake by ServiceStatusBus.wake.collectAsState()
    val orb by ServiceStatusBus.orb.collectAsState()
    val lifecycleEntries by com.jarvisai.assistant.services.LifecycleDiagnostics.entries.collectAsState()
    val lastLifecycleError by com.jarvisai.assistant.services.LifecycleDiagnostics.lastError.collectAsState()
    var permissions by remember { mutableStateOf(PermissionDashboardHelper.snapshot(context)) }
    var batteryExempt by remember { mutableStateOf(BatteryOptimizationHelper.isIgnoringOptimizations(context)) }

    fun refresh() {
        permissions = PermissionDashboardHelper.snapshot(context)
        batteryExempt = BatteryOptimizationHelper.isIgnoringOptimizations(context)
        settingsViewModel.refreshVoiceDiagnostics()
    }

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            JarvisTopBar(
                title = "Service Diagnostics",
                subtitle = "Live background, voice, provider and permission state",
                onBack = onBack,
                trailing = {
                    IconButton(onClick = { refresh() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = JarvisColors.NeonCyan)
                    }
                }
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PremiumStatusChip("WAKE ${wake.state.name}", accent = if (wake.state == AssistantServiceState.RUNNING) JarvisColors.SuccessGreen else if (wake.state == AssistantServiceState.PERMISSION_REQUIRED) JarvisColors.DangerRed else JarvisColors.WarningAmber)
                PremiumStatusChip("ORB ${orb.state.name}", accent = if (orb.state == AssistantServiceState.RUNNING) JarvisColors.SuccessGreen else JarvisColors.TextSecondary)
                PremiumStatusChip(if (voice.networkAvailable) "NETWORK ONLINE" else "NETWORK OFFLINE", accent = if (voice.networkAvailable) JarvisColors.NeonCyan else JarvisColors.WarningAmber)
            }

            PremiumPanel {
                PremiumSectionHeader(
                    "Background lifecycle log",
                    "Real recent events from the app, services and accessibility connection. No speech or screen content is logged."
                )
                Spacer(Modifier.height(6.dp))
                lastLifecycleError?.let { err ->
                    Text(
                        "Last error: ${err.component} · ${err.event}",
                        color = JarvisColors.DangerRed,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(4.dp))
                }
                if (lifecycleEntries.isEmpty()) {
                    Text("No lifecycle events recorded yet in this process.", color = JarvisColors.TextSecondary, fontSize = 11.sp)
                } else {
                    lifecycleEntries.takeLast(15).reversed().forEach { entry ->
                        Text(
                            "${timeFormat.format(java.util.Date(entry.timestampMillis))} · ${entry.component}: ${entry.event}",
                            color = if (entry.isError) JarvisColors.DangerRed else JarvisColors.TextSecondary,
                            fontSize = 10.sp
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { com.jarvisai.assistant.services.LifecycleDiagnostics.clear() }) {
                    Text("Clear log")
                }
            }

            PremiumPanel {
                PremiumSectionHeader("Live diagnostics", "Real service/provider/voice/permission state. No fake uptime or health scores.")
                Spacer(Modifier.height(8.dp))
                DiagnosticsRow(
                    "Voice foreground service",
                    wake.state.name,
                    wake.state == AssistantServiceState.RUNNING,
                    "${if (wake.foregroundActive) "Microphone/special-use FGS" else "Notification only"} · ${wake.detail}"
                )
                DiagnosticsRow(
                    "Floating orb service",
                    orb.state.name,
                    orb.state == AssistantServiceState.RUNNING,
                    "${if (orb.foregroundActive) "Special-use FGS" else "Notification only"} · ${orb.detail}"
                )
                DiagnosticsRow("Microphone wake lock", if (wake.wakeLockHeld) "Held" else "Released", !wake.wakeLockHeld || wake.state == AssistantServiceState.RUNNING, "Supports screen-off wake-word listening where Android permits.")
                DiagnosticsRow("Microphone permission", if (permissions.microphoneGranted) "Granted" else "Required", permissions.microphoneGranted)
                DiagnosticsRow("Overlay permission", if (permissions.overlayGranted) "Granted" else "Required", permissions.overlayGranted)
                DiagnosticsRow("Notifications", if (permissions.notificationsGranted) "Granted" else "Required", permissions.notificationsGranted)
                val activeProviderItem = providerConfigs.firstOrNull { it.type == settings.activeProvider }
                val intelligenceMode = ProviderSelectionPolicy.select(
                    local = UnavailableLocalModelProvider.availability(),
                    cloudConfigured = activeProviderItem?.hasApiKey == true,
                    hasInternet = voice.networkAvailable
                )
                DiagnosticsRow(
                    "Intelligence mode",
                    intelligenceMode.name,
                    intelligenceMode != IntelligenceMode.OFFLINE_RULES,
                    intelligenceModeDetail(intelligenceMode)
                )
                DiagnosticsRow(
                    "Proactive initiative",
                    "Not active",
                    false,
                    "Preference: ${settings.initiativeLevel}. ProactiveEngine/SpeechDeliveryPlanner: not connected to a production trigger; no proactive messages are sent."
                )
                DiagnosticsRow(
                    "Active provider / model",
                    settings.activeProvider.displayName,
                    activeProviderItem?.hasApiKey == true || settings.activeProvider == com.jarvisai.assistant.providers.AiProviderType.TERMUX_LOCAL,
                    "Model: ${activeProviderItem?.model ?: settings.activeProvider.defaultModel}. Failover before first token: configured providers only. Termux outage uses local fallback."
                )
                DiagnosticsRow(
                    "Termux Local Server",
                    termuxConnection.statusLabel,
                    termuxConnection.status == com.jarvisai.assistant.domain.termux.TermuxConnectionStatus.CONNECTED,
                    "Endpoint: ${termuxConnection.endpoint}. Auth: ${termuxConnection.authLabel}. " +
                        "Cleartext HTTP allowed only for loopback; the gateway token is stored encrypted and never shown."
                )
                DiagnosticsRow(
                    "Termux gateway models",
                    termuxConnection.modelCount.toString(),
                    termuxConnection.modelCount > 0,
                    "Selected model: ${termuxConnection.activeModel.ifBlank { "none" }}. " +
                        "Models are discovered from the live /models endpoint, never hardcoded."
                )
                DiagnosticsRow(
                    "Termux last success",
                    termuxConnection.lastSuccessAt?.let { timeFormat.format(java.util.Date(it)) } ?: "Never",
                    termuxConnection.lastSuccessAt != null,
                    "Timestamp of the last successful /models response from the gateway. " +
                        "Measured latency: ${termuxConnection.lastLatencyMs?.let { "$it ms" } ?: "not measured yet"}."
                )
                DiagnosticsRow(
                    "Termux last error",
                    termuxConnection.lastError?.take(60) ?: "None",
                    termuxConnection.lastError == null,
                    "Most recent connection failure. Secrets are never included; API keys are never logged."
                )
                DiagnosticsRow(
                    "Bengali TTS voice (bn-BD)",
                    when {
                        voice.bengaliOfflineVoiceInstalled -> "On-device"
                        voice.bengaliVoiceInstalled -> "Network only"
                        else -> "Missing"
                    },
                    voice.bengaliOfflineVoiceInstalled,
                    when {
                        voice.bengaliOfflineVoiceInstalled ->
                            "Measured on-device Bengali voice available; offline replies can be spoken."
                        voice.bengaliVoiceInstalled ->
                            "Bengali voice data detected, but no on-device offline Bengali voice. ${voice.note}"
                        else -> voice.note
                    }
                )
                DiagnosticsRow("Selected voice engine", settings.voiceEngine.label, true, voice.delivery.label)
                DiagnosticsRow("Current voice mode", voice.delivery.label, voice.delivery != com.jarvisai.assistant.voice.VoiceDelivery.NONE, voice.note)
                DiagnosticsRow(
                    "Offline speech input",
                    if (voice.sttOfflineGuaranteed) "Guaranteed" else "Not guaranteed",
                    voice.sttOfflineGuaranteed,
                    voice.sttSummary.ifBlank { "Offline speech capability has not been measured yet." }
                )
                val offlineTtsMeasured = voice.ttsOfflineFallbackHint.startsWith(
                    "Offline replies can still be spoken",
                    ignoreCase = true
                )
                DiagnosticsRow(
                    "Offline speech output",
                    when {
                        offlineTtsMeasured -> "On-device voice"
                        voice.ttsOfflineFallbackHint.isNotBlank() -> "Not available offline"
                        else -> "Not checked"
                    },
                    offlineTtsMeasured,
                    voice.ttsOfflineFallbackHint.ifBlank { "Refresh diagnostics to measure installed voices." }
                )
                DiagnosticsRow("Network for cloud voice", if (voice.networkAvailable) "Online" else "Offline", voice.networkAvailable, "Online routing is used only when a validated network is available.")
                DiagnosticsRow(
                    "Battery optimization",
                    if (batteryExempt) "Exempted" else "Active (may pause service)",
                    batteryExempt,
                    "Android may restrict background audio while optimization is active."
                )
                DiagnosticsRow(
                    "Wake-word status",
                    if (settings.wakeWordEnabled) "Enabled (${settings.wakeWordPhrase})" else "Disabled",
                    !settings.wakeWordEnabled || wake.state == AssistantServiceState.RUNNING,
                    "Wake word requires the microphone foreground service."
                )
                DiagnosticsRow(
                    "Wake-word phase",
                    WakeWordPolicy.phaseFor(wake).name.replace('_', ' '),
                    wake.state != AssistantServiceState.PERMISSION_REQUIRED,
                    "Battery saver slows listening cycles and releases the wake lock; Android may still restrict background listening."
                )
                DiagnosticsRow(
                    "Microphone session",
                    "${voiceSession.owner.name} · ${voiceSession.phase.name}",
                    voiceSession.phase != com.jarvisai.assistant.voice.VoiceSessionPhase.ERROR,
                    "Only one owner (chat, vision or wake word) can hold the microphone at a time. " +
                        (voiceSession.lastError?.let { "Last error: $it" } ?: "No voice session error.")
                )
                DiagnosticsRow(
                    "Last service error",
                    wake.lastError ?: orb.lastError ?: "None",
                    wake.lastError == null && orb.lastError == null
                )
                DiagnosticsRow(
                    "Last status update",
                    if (wake.updatedAtMillis == 0L) "Never" else
                        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(wake.updatedAtMillis)),
                    true,
                    "Voice status refreshed at ${voice.lastUpdatedMillis.takeIf { it > 0L }?.let { SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it)) } ?: "startup"}."
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = { JarvisServiceController.restartBoth(context); refresh() }
                ) { Text("Restart services") }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (wake.state == AssistantServiceState.PAUSED) JarvisServiceController.resumeWake(context)
                        else JarvisServiceController.pauseWake(context)
                        refresh()
                    }
                ) { Text(if (wake.state == AssistantServiceState.PAUSED) "Resume" else "Pause mic") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { TtsVoiceInspector(context).openVoiceInstallation() }
                ) { Text("Install Bengali voice") }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { BatteryOptimizationHelper.openSettings(context); refresh() }
                ) { Text("Battery settings") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        settingsViewModel.testConnectionFor(
                            com.jarvisai.assistant.providers.AiProviderType.TERMUX_LOCAL
                        )
                    }
                ) { Text("Test Termux connection") }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        settingsViewModel.discoverModelsFor(
                            com.jarvisai.assistant.providers.AiProviderType.TERMUX_LOCAL
                        )
                    }
                ) { Text("Refresh models") }
            }

            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = { onNavigate(JarvisRoutes.PERMISSION_DASHBOARD) }
            ) { Text("Open permission dashboard") }

            GlassCard {
                Text("LANGUAGE CHECK", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                listOf(AssistantLanguage.BENGALI, AssistantLanguage.ENGLISH, AssistantLanguage.HINDI).forEach { lang ->
                    Text(
                        "• ${lang.nativeLabel} (${lang.code}) — ${if (settings.language == lang) "selected" else "available"}",
                        fontSize = 12.sp,
                        color = JarvisColors.TextSecondary
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    voice.ttsOfflineFallbackHint.ifBlank { "Installed voice capability is measured from the system TTS engine. Offline speech recognition is not guaranteed by Android." },
                    fontSize = 12.sp,
                    color = JarvisColors.TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Android stops apps independently after Force Stop. JARVIS will not restart itself in that case; reopen the app to restore services.",
                    fontSize = 12.sp,
                    color = JarvisColors.WarningAmber
                )
            }
        }
    }
}

@Composable
private fun DiagnosticsRow(title: String, value: String, ok: Boolean, detail: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, fontSize = 13.sp)
            if (!detail.isNullOrBlank()) {
                Text(detail.take(140), fontSize = 11.sp, color = JarvisColors.TextSecondary)
            }
        }
        StatusPill(value.take(20), ok)
    }
}
