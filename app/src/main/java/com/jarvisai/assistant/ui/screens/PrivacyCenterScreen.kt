package com.jarvisai.assistant.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jarvisai.assistant.presentation.PrivacyCenterViewModel
import com.jarvisai.assistant.ui.components.GlassCard
import com.jarvisai.assistant.ui.components.JarvisHudBackground
import com.jarvisai.assistant.ui.components.JarvisTopBar
import com.jarvisai.assistant.ui.components.PremiumPanel
import com.jarvisai.assistant.ui.components.PremiumSectionHeader
import com.jarvisai.assistant.ui.components.PremiumStatusChip
import com.jarvisai.assistant.ui.theme.JarvisColors

@Composable
fun PrivacyCenterScreen(
    viewModel: PrivacyCenterViewModel,
    onBack: () -> Unit,
    onOpenProviderSettings: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onOpenActivityTimeline: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var pendingExportType by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        val type = pendingExportType
        pendingExportType = null
        if (uri == null || type == null) return@rememberLauncherForActivityResult
        val payload = when (type) {
            "ledger" -> viewModel.exportPrivacyLedger()
            "conversations" -> viewModel.exportConversationData()
            else -> return@rememberLauncherForActivityResult
        }
        runCatching {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(payload) }
        }.onFailure { viewModel.refreshStatus("Export failed: ${it.message?.take(80)}") }
    }

    JarvisHudBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            JarvisTopBar(title = "Data & Privacy Center", subtitle = "Real consent, permissions, ledger and local-data controls", onBack = onBack)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PremiumStatusChip("FAILOVER ${state.failoverPolicy.name}", accent = if (state.failoverPolicy.name.contains("DISABLED", true)) JarvisColors.WarningAmber else JarvisColors.NeonCyan)
                    PremiumStatusChip(if (state.microphoneGranted) "MIC GRANTED" else "MIC NOT GRANTED", accent = if (state.microphoneGranted) JarvisColors.SuccessGreen else JarvisColors.WarningAmber)
                    PremiumStatusChip(if (state.wakeServiceRunning) "WAKE RUNNING" else "WAKE OFF", accent = if (state.wakeServiceRunning) JarvisColors.NeonCyan else JarvisColors.TextSecondary)
                }

                state.statusMessage?.let {
                    GlassCard { Text(it, color = JarvisColors.TextPrimary) }
                }

                PremiumPanel {
                    PremiumSectionHeader("Current privacy state", "Real provider/consent/service status")
                    Spacer(Modifier.height(8.dp))
                    Text("Active provider: ${state.activeProvider}", color = JarvisColors.TextPrimary)
                    Text("Configured model: ${state.activeModel}", color = JarvisColors.TextSecondary)
                    Text("Cloud failover consent: ${state.failoverPolicy.name}", color = JarvisColors.TextSecondary)
                    Text("Web research: ${if (state.webResearchAvailable) "Network available (used only when requested)" else "No network / not active"}", color = JarvisColors.TextSecondary)
                    Text("Wake-word service running: ${state.wakeServiceRunning}", color = JarvisColors.TextSecondary)
                    Text("Floating orb running: ${state.orbServiceRunning}", color = JarvisColors.TextSecondary)
                    Text("Microphone permission: ${if (state.microphoneGranted) "granted" else "not granted"}", color = JarvisColors.TextSecondary)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onOpenProviderSettings) { Text("Provider settings") }
                        OutlinedButton(onClick = onOpenVoiceSettings) { Text("Voice settings") }
                    }
                }

                PremiumPanel {
                    PremiumSectionHeader("Voice / STT / TTS", "Measured status from existing voice engine")
                    Spacer(Modifier.height(8.dp))
                    val v = state.voiceStatus
                    Text("TTS engine: ${v.engineLabel}", color = JarvisColors.TextPrimary)
                    Text("Voice: ${v.voiceName.ifBlank { "default" }}", color = JarvisColors.TextSecondary)
                    Text("Language: ${v.languageCode}", color = JarvisColors.TextSecondary)
                    Text("STT: ${v.sttSummary.ifBlank { "status unavailable" }}", color = JarvisColors.TextSecondary)
                    Text("TTS offline fallback: ${v.ttsOfflineFallbackHint.ifBlank { "not reported" }}", color = JarvisColors.TextSecondary)
                    Text("Network: ${if (v.networkAvailable) "available" else "not available"}", color = JarvisColors.TextSecondary)
                    if (v.note.isNotBlank()) Text("Note: ${v.note}", color = JarvisColors.WarningAmber)
                }

                PremiumPanel {
                    PremiumSectionHeader("Permissions (real status)", "Declared purpose and current Android grant state")
                    Spacer(Modifier.height(8.dp))
                    state.permissions.forEach { p ->
                        Text("${p.name}: ${if (p.granted) "granted" else "not granted"}", color = if (p.granted) JarvisColors.TextPrimary else JarvisColors.WarningAmber)
                        Text(p.detail, color = JarvisColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(4.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onOpenPermissionSettings) { Text("Open permission settings") }
                }

                PremiumPanel {
                    PremiumSectionHeader("Activity / retention", "Privacy-safe ledger and local data summary")
                    Spacer(Modifier.height(8.dp))
                    val s = state.ledgerSummary
                    Text("Privacy-safe activity events: ${s.total}", color = JarvisColors.TextPrimary)
                    Text("Provider ${s.provider} · Web research ${s.webResearch} · Voice ${s.voice} · Privacy ${s.privacy} · Actions ${s.actions} · Confirmations ${s.confirmations} · Skills ${s.skills}", color = JarvisColors.TextSecondary)
                    Text("Memory retention setting: ${if (state.retentionDays <= 0) "no auto-expiry" else "${state.retentionDays} days"}", color = JarvisColors.TextSecondary)
                    state.ledgerIntegrityWarning?.let { Text("Integrity: $it", color = JarvisColors.WarningAmber) }
                    Spacer(Modifier.height(8.dp))
                    Text(state.localDataSummary, color = JarvisColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onOpenActivityTimeline) { Text("Review activity history") }
                }

                PremiumPanel {
                    PremiumSectionHeader("Export / delete (user control)", "Local-only controls; remote provider data cannot be deleted by JARVIS")
                    Spacer(Modifier.height(8.dp))
                    Text("Exports are privacy-safe/local. Third-party providers may retain data they processed; JARVIS cannot delete remote provider-side data.", color = JarvisColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { pendingExportType = "ledger"; exportLauncher.launch("jarvis-privacy-ledger.json") }) { Text("Export ledger") }
                        OutlinedButton(onClick = { pendingExportType = "conversations"; exportLauncher.launch("jarvis-conversation-export.json") }) { Text("Export conversations") }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (confirmDelete == null) {
                        OutlinedButton(onClick = { confirmDelete = "ledger" }) { Text("Clear activity ledger") }
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = { confirmDelete = "conversations" }) { Text("Delete conversation history") }
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = { confirmDelete = "notes" }) { Text("Delete notes & reminders") }
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = { confirmDelete = "memory" }) { Text("Delete memory facts") }
                    } else {
                        Text("Confirm deletion: $confirmDelete. This affects local data only.", color = JarvisColors.WarningAmber)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                when (confirmDelete) {
                                    "ledger" -> viewModel.clearActivityLedger()
                                    "conversations" -> viewModel.deleteConversationHistory()
                                    "notes" -> viewModel.deleteNotesAndReminders()
                                    "memory" -> viewModel.deleteMemoryFacts()
                                }
                                confirmDelete = null
                            }) { Text("Confirm delete") }
                            TextButton(onClick = { confirmDelete = null }) { Text("Cancel") }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
