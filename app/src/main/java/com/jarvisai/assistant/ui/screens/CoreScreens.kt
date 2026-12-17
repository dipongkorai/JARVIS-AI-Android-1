package com.jarvisai.assistant.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.jarvisai.assistant.R
import com.jarvisai.assistant.data.preferences.JarvisSettings
import com.jarvisai.assistant.domain.AssistantAgent
import com.jarvisai.assistant.navigation.JarvisRoutes
import com.jarvisai.assistant.network.NetworkAvailability
import com.jarvisai.assistant.permissions.PermissionDashboardHelper
import com.jarvisai.assistant.presentation.ChatViewModel
import com.jarvisai.assistant.presentation.SettingsViewModel
import com.jarvisai.assistant.services.AssistantServiceState
import com.jarvisai.assistant.services.FloatingOrbService
import com.jarvisai.assistant.services.JarvisServiceController
import com.jarvisai.assistant.services.ServiceStatusBus
import com.jarvisai.assistant.services.VoiceWakeWordService
import com.jarvisai.assistant.services.WakeWordPhase
import com.jarvisai.assistant.services.WakeWordPolicy
import com.jarvisai.assistant.ui.components.*
import com.jarvisai.assistant.ui.theme.JarvisColors
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
    onboardingCompleted: Boolean,
    onNavigateNext: (String) -> Unit
) {
    LaunchedEffect(onboardingCompleted) {
        delay(1200)
        onNavigateNext(if (onboardingCompleted) JarvisRoutes.HOME else JarvisRoutes.ONBOARDING)
    }

    JarvisHudBackground {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(R.drawable.jarvis_splash_logo),
                contentDescription = "JARVIS AI",
                modifier = Modifier.size(160.dp)
            )
            Spacer(Modifier.height(20.dp))
            Text("JARVIS AI", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(6.dp))
            Text("HOLOGRAPHIC PERSONAL ASSISTANT", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(28.dp))
            CircularProgressIndicator(color = JarvisColors.NeonCyan, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
fun OnboardingScreen(
    onFinish: () -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    val steps = listOf(
        Triple(
            "Meet JARVIS AI",
            "A futuristic multi-provider AI assistant powered by Android Keystore encryption, streaming inference, and ElevenLabs voice synthesis.",
            R.drawable.jarvis_logo
        ),
        Triple(
            "Multilingual & Floating Orb",
            "Speak naturally in English, Bengali, or Hindi. Activate the floating holographic orb to summon JARVIS over any app.",
            R.drawable.jarvis_orb
        ),
        Triple(
            "Privacy & Explicit Consent",
            "Your API keys remain encrypted on this device. Calls, SMS, Accessibility, and Overlay features only operate with your explicit permission.",
            R.drawable.jarvis_splash_logo
        )
    )

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.height(16.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painter = painterResource(steps[step].third),
                    contentDescription = null,
                    modifier = Modifier.size(190.dp)
                )
                Spacer(Modifier.height(28.dp))
                Text(
                    steps[step].first,
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    steps[step].second,
                    style = MaterialTheme.typography.bodyLarge,
                    color = JarvisColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onFinish) {
                    Text("Skip", color = JarvisColors.TextSecondary)
                }
                Text("${step + 1} / ${steps.size}", style = MaterialTheme.typography.labelMedium)
                Button(
                    onClick = {
                        if (step < steps.lastIndex) step++ else onFinish()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JarvisColors.NeonCyan,
                        contentColor = JarvisColors.Obsidian
                    )
                ) {
                    Text(if (step < steps.lastIndex) "Next" else "Launch JARVIS")
                }
            }
        }
    }
}

private data class DashboardTile(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val route: String,
    val accent: Color = JarvisColors.NeonCyan
)

@Composable
fun HomeDashboardScreen(
    settings: JarvisSettings,
    chatViewModel: ChatViewModel,
    onNavigate: (String) -> Unit
) {
    val context = LocalContext.current
    val uiState by chatViewModel.uiState.collectAsState()
    val isListening by chatViewModel.isListening.collectAsState()
    val isSpeaking by chatViewModel.isSpeaking.collectAsState()
    val rmsLevel by chatViewModel.rmsLevel.collectAsState()
    val partialTranscript by chatViewModel.partialTranscript.collectAsState()
    val orbState by OrbStateBus.state.collectAsState()
    val lowPower by OrbStateBus.lowPower.collectAsState()
    val voiceStatus by chatViewModel.voiceStatus.collectAsState()
    val wakeStatus by ServiceStatusBus.wake.collectAsState()
    val networkAvailability = remember(context) { NetworkAvailability(context) }
    val networkFlow = remember(networkAvailability) { networkAvailability.observeValidatedInternet() }
    val hasInternet by networkFlow.collectAsState(initial = networkAvailability.hasValidatedInternet())

    val appBrainState = OrbStateReducer.resolve(
        isListening = isListening,
        isSpeaking = isSpeaking,
        isGenerating = uiState.isGenerating,
        hasStreamedOutput = uiState.streamingBuffer.isNotEmpty(),
        status = uiState.statusBanner,
        hasError = uiState.errorBanner != null,
        useSpeakingState = true
    )
    val wakePhase = WakeWordPolicy.phaseFor(wakeStatus)
    val wakeOrb = WakeWordPolicy.orbStateFor(wakePhase)
    val brainState = when {
        appBrainState != OrbVisualState.IDLE &&
            !(appBrainState == OrbVisualState.OFFLINE && hasInternet) -> appBrainState
        wakeOrb != null -> wakeOrb
        !hasInternet -> OrbVisualState.OFFLINE
        else -> orbState
    }

    val tiles = remember {
        listOf(
            DashboardTile("AI Chat", "Streaming LLM", Icons.Default.Chat, JarvisRoutes.CHAT),
            DashboardTile("Voice Console", "EN / BN / HI", Icons.Default.Mic, JarvisRoutes.VOICE_ASSISTANT, JarvisColors.ElectricPurple),
            DashboardTile("Floating Orb", "System Overlay", Icons.Default.BlurCircular, JarvisRoutes.HOLOGRAPHIC_ORB),
            DashboardTile("Automation", "Device Controls", Icons.Default.Tune, JarvisRoutes.PHONE_AUTOMATION, JarvisColors.ElectricPurple),
            DashboardTile("AI Providers", "7 Model Hubs", Icons.Default.Hub, JarvisRoutes.PROVIDER_SETTINGS),
            DashboardTile("API Vault", "Keystore AES-256", Icons.Default.VpnKey, JarvisRoutes.API_KEY_MANAGEMENT, JarvisColors.ElectricPurple),
            DashboardTile("ElevenLabs", "Neural Voices", Icons.Default.GraphicEq, JarvisRoutes.ELEVENLABS_SETTINGS),
            DashboardTile("Voice Profiles", "Custom Voice IDs", Icons.Default.RecordVoiceOver, JarvisRoutes.VOICE_PROFILE_MANAGER, JarvisColors.ElectricPurple),
            DashboardTile("Languages", "Speech & TTS", Icons.Default.Translate, JarvisRoutes.LANGUAGE_SETTINGS),
            DashboardTile("Personalization", "Preferred Name", Icons.Default.Person, JarvisRoutes.PERSONALIZATION, JarvisColors.ElectricPurple),
            DashboardTile("Vision Camera", "Face tracking · On-device", Icons.Default.QrCodeScanner, JarvisRoutes.VISION_CAMERA, JarvisColors.ElectricPurple),
            DashboardTile("Web Research", "Live Search", Icons.Default.TravelExplore, JarvisRoutes.WEB_RESEARCH),
            DashboardTile("Notes & Tasks", "Room Storage", Icons.Default.EditNote, JarvisRoutes.NOTES_REMINDERS, JarvisColors.ElectricPurple),
            DashboardTile("History", "Saved Chats", Icons.Default.History, JarvisRoutes.CONVERSATION_HISTORY),
            DashboardTile("User Memory", "Context Facts", Icons.Default.Psychology, JarvisRoutes.USER_MEMORY, JarvisColors.ElectricPurple),
            DashboardTile("Permissions", "Consent Audit", Icons.Default.Security, JarvisRoutes.PERMISSION_DASHBOARD),
            DashboardTile("Diagnostics", "Service & Voice Health", Icons.Default.Build, JarvisRoutes.SERVICE_DIAGNOSTICS, JarvisColors.ElectricPurple),
            DashboardTile("About JARVIS", "Architecture", Icons.Default.Info, JarvisRoutes.ABOUT, JarvisColors.ElectricPurple)
        )
    }

    JarvisHudBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            JarvisTopBar(
                title = "JARVIS AI",
                subtitle = "${settings.activeProvider.displayName.uppercase()} • ${settings.language.code}",
                trailing = {
                    StatusPill(
                        label = voiceStatus.delivery.label.substringBefore(" ("),
                        active = voiceStatus.delivery != com.jarvisai.assistant.voice.VoiceDelivery.NONE
                    )
                }
            )

            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                val brainHeight = minOf(
                    (maxWidth * 0.64f).coerceAtLeast(170.dp),
                    238.dp,
                    maxWidth / (312f / 325f)
                )
                HolographicBrain(
                    state = brainState,
                    lowPower = lowPower,
                    waveform = rmsLevel,
                    hasInternet = hasInternet,
                    statusText = when {
                        uiState.errorBanner != null -> uiState.errorBanner.orEmpty()
                        isListening -> partialTranscript.ifBlank { "Microphone active" }
                        uiState.isGenerating -> uiState.statusBanner
                        isSpeaking -> "Speaking response"
                        wakeStatus.detail.contains("Working", ignoreCase = true) -> wakeStatus.detail
                        wakePhase == WakeWordPhase.FOLLOW_UP -> "Listening for your follow-up"
                        wakePhase == WakeWordPhase.LISTENING -> wakeStatus.detail
                        brainState == OrbVisualState.OFFLINE -> "Offline · local commands ready"
                        else -> "Ready when you are"
                    },
                    modifier = Modifier
                        .height(brainHeight)
                        .width(brainHeight * (312f / 325f))
                        .clickable { onNavigate(JarvisRoutes.VOICE_ASSISTANT) }
                )
            }

            val activityTitle = when {
                isListening -> "Listening to you"
                uiState.isGenerating && uiState.streamingBuffer.isNotEmpty() -> "Forming a response"
                uiState.isGenerating -> "Thinking through your request"
                isSpeaking -> "Speaking with you"
                brainState == OrbVisualState.OFFLINE -> "Offline · local commands ready"
                wakeStatus.detail.contains("Working", ignoreCase = true) -> wakeStatus.detail
                wakeStatus.state == AssistantServiceState.RUNNING -> "Background voice is ready"
                else -> "Ready when you are"
            }
            GlassCard(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                borderColor = if (isListening || uiState.isGenerating || isSpeaking) JarvisColors.NeonCyan else JarvisColors.CardBorder
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = when {
                            isListening -> Icons.Default.Mic
                            uiState.isGenerating -> Icons.Default.AutoAwesome
                            isSpeaking -> Icons.Default.GraphicEq
                            else -> Icons.Default.Bolt
                        },
                        contentDescription = null,
                        tint = JarvisColors.NeonCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("LIVE ACTIVITY", style = MaterialTheme.typography.labelSmall, color = JarvisColors.NeonCyan)
                        Text(activityTitle, style = MaterialTheme.typography.bodyMedium, color = JarvisColors.TextPrimary)
                        Text(
                            text = when {
                                wakeStatus.state == AssistantServiceState.RUNNING -> wakeStatus.detail
                                brainState == OrbVisualState.OFFLINE -> "Cloud AI and web research need internet"
                                else -> uiState.statusBanner
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = JarvisColors.TextSecondary,
                            maxLines = 1
                        )
                    }
                    StatusPill(
                        label = if (wakeStatus.state == AssistantServiceState.RUNNING) "ACTIVE" else "READY",
                        active = wakeStatus.state == AssistantServiceState.RUNNING || isListening || isSpeaking || uiState.isGenerating
                    )
                }
                if (uiState.isGenerating || wakeStatus.detail.contains("Working", ignoreCase = true)) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = JarvisColors.NeonCyan,
                        trackColor = JarvisColors.CardBorder
                    )
                }
            }

            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val columns = when {
                    maxWidth < 360.dp -> 1
                    maxWidth < 700.dp -> 2
                    else -> 3
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(tiles) { tile ->
                        GlassCard(
                            borderColor = tile.accent.copy(alpha = 0.35f),
                            onClick = { onNavigate(tile.route) }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(tile.icon, contentDescription = null, tint = tile.accent, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(tile.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = JarvisColors.TextPrimary)
                                    Text(tile.subtitle, fontSize = 11.sp, color = JarvisColors.TextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChatScreen(
    settings: JarvisSettings,
    chatViewModel: ChatViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val context = LocalContext.current
    val uiState by chatViewModel.uiState.collectAsState()
    val messages by chatViewModel.activeMessages.collectAsState()
    val isListening by chatViewModel.isListening.collectAsState()
    val isSpeaking by chatViewModel.isSpeaking.collectAsState()
    val pendingMemory by chatViewModel.pendingMemoryCandidates.collectAsState()
    var input by remember { mutableStateOf("") }

    DisposableEffect(chatViewModel) {
        onDispose { chatViewModel.stopVoiceCapture() }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) chatViewModel.startVoiceCapture(autoSendAndSpeak = true)
    }

    LaunchedEffect(uiState.navigationTrigger) {
        when (uiState.navigationTrigger) {
            "ocr", "qr" -> {
                chatViewModel.clearNavigationTrigger()
                onNavigate(JarvisRoutes.OCR_QR_TOOLS)
            }
        }
    }

    uiState.pendingSensitiveAction?.let { action ->
        SensitiveActionDialog(
            action = action,
            onConfirm = { chatViewModel.confirmSensitiveAction() },
            onDismiss = { chatViewModel.dismissSensitiveAction() }
        )
    }

    pendingMemory.firstOrNull()?.let { candidate ->
        AlertDialog(
            onDismissRequest = { chatViewModel.dismissMemoryCandidate(candidate) },
            containerColor = JarvisColors.SurfaceDark,
            title = { Text("Save to long-term memory?", color = JarvisColors.NeonCyan) },
            text = {
                Text(
                    "Possible personal fact from your message:\n\n${candidate.key}: ${candidate.value}\n\nSource: ${candidate.source} (confidence ${(candidate.confidence * 100).toInt()}%).\n\nSave as user-approved memory? Remembered facts are shared with your AI provider when memory is enabled.",
                    color = JarvisColors.TextPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = { chatViewModel.confirmMemoryCandidate(candidate) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JarvisColors.NeonCyan,
                        contentColor = JarvisColors.Obsidian
                    )
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { chatViewModel.dismissMemoryCandidate(candidate) }) {
                    Text("Dismiss", color = JarvisColors.TextSecondary)
                }
            }
        )
    }

    JarvisHudBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            JarvisTopBar(
                title = "AI Chat Console",
                subtitle = "${settings.activeProvider.displayName} • ${if (settings.streamingEnabled) "SSE Streaming" else "Standard"}",
                onBack = onBack,
                trailing = {
                    Row {
                        IconButton(onClick = { chatViewModel.startNewConversation() }) {
                            Icon(Icons.Default.AddComment, contentDescription = "New Chat", tint = JarvisColors.NeonCyan)
                        }
                        if (isSpeaking) {
                            IconButton(onClick = { chatViewModel.stopSpeaking() }) {
                                Icon(Icons.Default.VolumeOff, contentDescription = "Stop Speech", tint = JarvisColors.DangerRed)
                            }
                        }
                    }
                }
            )

            uiState.errorBanner?.let { err ->
                GlassCard(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    borderColor = JarvisColors.DangerRed
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(err, color = JarvisColors.DangerRed, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { chatViewModel.clearError() }) { Text("Dismiss") }
                    }
                }
            }

            Column(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 4.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
                    items(AssistantAgent.entries) { agent ->
                        FilterChip(
                            selected = uiState.activeAgent == agent,
                            onClick = { chatViewModel.selectAgent(agent) },
                            label = { Text(agent.title) },
                            leadingIcon = if (uiState.activeAgent == agent) ({ Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) }) else null
                        )
                    }
                }
                Text(uiState.activeAgent.description, color = JarvisColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                if (messages.isEmpty() && !uiState.isGenerating) {
                    item {
                        GlassCard {
                            Text("JARVIS ONLINE", style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Ask anything, or try commands like:\n• \"Increase volume\" / \"Turn on flashlight\"\n• \"Search YouTube for space documentary\"\n• \"Research quantum computing\"\n• \"Take a note: Buy batteries\"",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                items(messages, key = { it.id }) { msg ->
                    val isUser = msg.role == "user"
                    GlassCard(
                        borderColor = if (isUser) JarvisColors.ElectricPurple.copy(alpha = 0.6f) else JarvisColors.NeonCyan.copy(alpha = 0.45f)
                    ) {
                        Text(
                            text = if (isUser) "YOU" else "JARVIS (${msg.providerName ?: "AI"})",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isUser) JarvisColors.ElectricPurple else JarvisColors.NeonCyan
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(msg.content, style = MaterialTheme.typography.bodyLarge)
                    }
                }

                if (uiState.isGenerating) {
                    item {
                        GlassCard(borderColor = JarvisColors.NeonCyan) {
                            Text("JARVIS (STREAMING...)", style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                uiState.streamingBuffer.ifBlank { "Connecting to ${settings.activeProvider.displayName}..." },
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = JarvisColors.NeonCyan
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(JarvisColors.SurfaceDark)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (isListening) {
                            chatViewModel.stopVoiceCapture()
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            chatViewModel.startVoiceCapture(autoSendAndSpeak = true)
                        } else {
                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = "Voice Input",
                        tint = if (isListening) JarvisColors.DangerRed else JarvisColors.NeonCyan
                    )
                }

                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Message JARVIS...") },
                    maxLines = 4
                )

                Spacer(Modifier.width(6.dp))

                IconButton(
                    enabled = input.isNotBlank() && !uiState.isGenerating,
                    onClick = {
                        val toSend = input
                        input = ""
                        chatViewModel.sendUserMessage(toSend, speakReply = false)
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = JarvisColors.NeonCyan)
                }
            }
        }
    }
}

@Composable
fun VoiceAssistantScreen(
    settings: JarvisSettings,
    chatViewModel: ChatViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val uiState by chatViewModel.uiState.collectAsState()
    val isListening by chatViewModel.isListening.collectAsState()
    val isSpeaking by chatViewModel.isSpeaking.collectAsState()
    val rmsLevel by chatViewModel.rmsLevel.collectAsState()
    val partial by chatViewModel.partialTranscript.collectAsState()
    val engineNote by chatViewModel.ttsEngineNote.collectAsState()
    val orbState by OrbStateBus.state.collectAsState()
    val lowPower by OrbStateBus.lowPower.collectAsState()
    val voiceStatus by chatViewModel.voiceStatus.collectAsState()
    val voiceSession by chatViewModel.voiceSession.collectAsState()

    DisposableEffect(chatViewModel) {
        onDispose { chatViewModel.stopVoiceCapture() }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) chatViewModel.startVoiceCapture(autoSendAndSpeak = true)
    }

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            JarvisTopBar(
                title = "Voice Console",
                subtitle = "STT: ${settings.language.nativeLabel} • TTS: $engineNote",
                onBack = onBack
            )

            Spacer(Modifier.weight(0.5f))

            JarvisReactorOrb(
                size = 240.dp,
                isActive = isListening || isSpeaking || uiState.isGenerating,
                state = orbState,
                lowPower = lowPower,
                rmsLevel = rmsLevel,
                onClick = {
                    if (isListening) {
                        chatViewModel.stopVoiceCapture()
                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        chatViewModel.startVoiceCapture(autoSendAndSpeak = true)
                    } else {
                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            )

            Spacer(Modifier.height(24.dp))

            GlassCard {
                Text(
                    text = if (isListening) "LISTENING..." else uiState.statusBanner.uppercase(),
                    style = MaterialTheme.typography.labelMedium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = partial.ifBlank { "Tap the holographic orb and speak in ${settings.language.displayName}." },
                    style = MaterialTheme.typography.bodyLarge
                )
                if (uiState.streamingBuffer.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(uiState.streamingBuffer, color = JarvisColors.NeonCyan, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Voice session: ${voiceSession.phase.name} · mic owner: ${voiceSession.owner.name}" +
                        if (voiceSession.interruptedByUser) " · interrupted by user" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = JarvisColors.TextSecondary
                )
                if (voiceStatus.sttSummary.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = voiceStatus.sttSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = JarvisColors.TextSecondary
                    )
                }
                if (voiceStatus.ttsOfflineFallbackHint.isNotBlank()) {
                    Text(
                        text = voiceStatus.ttsOfflineFallbackHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = JarvisColors.TextSecondary
                    )
                }
            }

            Spacer(Modifier.weight(0.7f))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (isListening) chatViewModel.stopVoiceCapture()
                        else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            chatViewModel.startVoiceCapture(autoSendAndSpeak = true)
                        } else {
                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isListening) JarvisColors.DangerRed else JarvisColors.NeonCyan,
                        contentColor = JarvisColors.Obsidian
                    )
                ) {
                    Icon(if (isListening) Icons.Default.Stop else Icons.Default.Mic, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (isListening) "Stop Mic" else "Speak")
                }

                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { chatViewModel.stopSpeaking() }
                ) {
                    Icon(Icons.Default.VolumeOff, contentDescription = null, tint = JarvisColors.TextPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text(if (isSpeaking) "Interrupt Speech" else "Mute Speech", color = JarvisColors.TextPrimary)
                }
            }
        }
    }
}

@Composable
fun HolographicOrbScreen(
    settings: JarvisSettings,
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val orbStatus by ServiceStatusBus.orb.collectAsState()
    val wakeStatus by ServiceStatusBus.wake.collectAsState()
    val orbState by OrbStateBus.state.collectAsState()
    val lowPower by OrbStateBus.lowPower.collectAsState()
    val voiceStatus by settingsViewModel.voiceStatus.collectAsState()
    var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var wakePhrase by remember(settings.wakeWordPhrase) { mutableStateOf(settings.wakeWordPhrase) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            JarvisServiceController.startWake(context)
        } else {
            settingsViewModel.setWakeWordEnabled(false)
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) overlayGranted = Settings.canDrawOverlays(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            JarvisTopBar(title = "Holographic Orb & Wake-Word", onBack = onBack)

            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                JarvisReactorOrb(
                    size = 160.dp,
                    state = if (orbStatus.state == AssistantServiceState.STOPPED && orbState == OrbVisualState.IDLE) OrbVisualState.STOPPED else orbState,
                    lowPower = lowPower
                )
            }
            Text(
                text = "Voice: ${voiceStatus.delivery.label} · ${voiceStatus.note}",
                fontSize = 11.sp,
                color = JarvisColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            if (voiceStatus.sttSummary.isNotBlank()) {
                Text(
                    text = voiceStatus.sttSummary,
                    fontSize = 11.sp,
                    color = JarvisColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Floating System Orb", style = MaterialTheme.typography.titleMedium)
                        Text("Draggable holographic HUD above other apps. Single tap opens quick actions.", style = MaterialTheme.typography.bodyMedium)
                    }
                    StatusPill(orbStatus.state.name.replace('_', ' '), orbStatus.state == AssistantServiceState.RUNNING)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!overlayGranted) {
                        Button(onClick = {
                            PermissionDashboardHelper.openOverlaySettings(context)
                            overlayGranted = Settings.canDrawOverlays(context)
                        }) { Text("Grant Overlay") }
                    } else {
                        Button(onClick = {
                            when (orbStatus.state) {
                                AssistantServiceState.RUNNING -> {
                                    settingsViewModel.setFloatingOrbEnabled(false)
                                    JarvisServiceController.pauseOrb(context)
                                }
                                AssistantServiceState.PAUSED -> {
                                    settingsViewModel.setFloatingOrbEnabled(true)
                                    JarvisServiceController.resumeOrb(context)
                                }
                                else -> {
                                    settingsViewModel.setFloatingOrbEnabled(true)
                                    JarvisServiceController.startOrb(context)
                                }
                            }
                        }) {
                            Text(when (orbStatus.state) {
                                AssistantServiceState.RUNNING -> "Pause Orb"
                                AssistantServiceState.PAUSED -> "Resume Orb"
                                else -> "Launch Orb"
                            })
                        }
                    }
                    OutlinedButton(onClick = {
                        overlayGranted = Settings.canDrawOverlays(context)
                        settingsViewModel.refreshVoiceDiagnostics()
                    }) { Text("Refresh") }
                }
            }

            GlassCard {
                Text("ORB INTERACTIONS", style = MaterialTheme.typography.labelMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Double-tap → Voice Console")
                        Text("Only active when enabled", fontSize = 11.sp, color = JarvisColors.TextSecondary)
                    }
                    Switch(
                        checked = settings.orbDoubleTapEnabled,
                        onCheckedChange = { settingsViewModel.setOrbDoubleTapEnabled(it) }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Long-press → Hide orb")
                        Text("Only active when enabled", fontSize = 11.sp, color = JarvisColors.TextSecondary)
                    }
                    Switch(
                        checked = settings.orbLongPressEnabled,
                        onCheckedChange = { settingsViewModel.setOrbLongPressEnabled(it) }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Low-power animation")
                        Text("Fewer particles, slower rotation", fontSize = 11.sp, color = JarvisColors.TextSecondary)
                    }
                    Switch(
                        checked = settings.lowPowerMode,
                        onCheckedChange = { settingsViewModel.setLowPowerMode(it) }
                    )
                }
            }

            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Background Wake-Word Service", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Foreground microphone service where Android permits. Background listening is best-effort: Android may restrict microphone access or stop services, and battery saver slows listening cycles and releases the wake lock.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    StatusPill(wakeStatus.state.name.replace('_', ' '), wakeStatus.state == AssistantServiceState.RUNNING)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "State: ${wakeStatus.detail}" +
                        (if (wakeStatus.wakeLockHeld) " · wake lock held" else " · wake lock released") +
                        (if (wakeStatus.foregroundActive) " · foreground active" else " · notification only"),
                    fontSize = 11.sp,
                    color = JarvisColors.TextSecondary
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Enabled")
                        Text(if (wakeStatus.lastError != null) "Last error: ${wakeStatus.lastError}" else "No recent service errors", fontSize = 11.sp, color = JarvisColors.TextSecondary)
                    }
                    Switch(
                        checked = settings.wakeWordEnabled,
                        onCheckedChange = { enabled ->
                            settingsViewModel.setWakeWordEnabled(enabled)
                            if (enabled) {
                                if (!JarvisServiceController.hasMicrophone(context)) {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    JarvisServiceController.startWake(context)
                                }
                            } else {
                                JarvisServiceController.stopWake(context)
                            }
                        }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Background command mode")
                        Text(
                            "After opening YouTube, Instagram or another app, JARVIS keeps listening for wake-word commands.",
                            fontSize = 11.sp,
                            color = JarvisColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = settings.backgroundCommandMode,
                        onCheckedChange = { settingsViewModel.setBackgroundCommandMode(it) }
                    )
                }
                OutlinedTextField(
                    value = wakePhrase,
                    onValueChange = { wakePhrase = it },
                    label = { Text("Wake-Word Phrase") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { settingsViewModel.setWakeWordPhrase(wakePhrase) }) {
                    Text("Save Wake Phrase")
                }
            }

            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Resume after device restart")
                        Text("Opt-in boot recovery; never bypasses Force Stop", fontSize = 11.sp, color = JarvisColors.TextSecondary)
                    }
                    Switch(
                        checked = settings.resumeAfterBoot,
                        onCheckedChange = { settingsViewModel.setResumeAfterBoot(it) }
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { onNavigate(JarvisRoutes.SERVICE_DIAGNOSTICS) }) {
                    Text("Open Service Diagnostics")
                }
            }
        }
    }
}
