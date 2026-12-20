package com.jarvisai.assistant.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.permissions.PermissionDashboardHelper
import com.jarvisai.assistant.presentation.AutomationViewModel
import com.jarvisai.assistant.presentation.ChatViewModel
import com.jarvisai.assistant.presentation.ProductivityViewModel
import com.jarvisai.assistant.ui.components.*
import com.jarvisai.assistant.ui.theme.JarvisColors
import com.jarvisai.assistant.utils.VisionScannerHelper
import kotlinx.coroutines.launch

@Composable
fun PhoneAutomationDashboardScreen(
    automationViewModel: AutomationViewModel,
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit = {}
) {
    val context = LocalContext.current
    val flashlightOn by automationViewModel.flashlightOn.collectAsState()
    val outcome by automationViewModel.lastOutcome.collectAsState()
    var volumePct by remember { mutableFloatStateOf(automationViewModel.getVolumePercent().toFloat()) }
    var brightnessPct by remember { mutableFloatStateOf(automationViewModel.getBrightnessPercent().toFloat()) }
    var ytQuery by remember { mutableStateOf("") }
    var callTarget by remember { mutableStateOf("") }
    var smsRecipient by remember { mutableStateOf("") }
    var smsBody by remember { mutableStateOf("") }
    var refreshTick by remember { mutableIntStateOf(0) }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                volumePct = automationViewModel.getVolumePercent().toFloat()
                brightnessPct = automationViewModel.getBrightnessPercent().toFloat()
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) automationViewModel.toggleFlashlight()
    }

    outcome?.pendingConfirmation?.let { pending ->
        SensitiveActionDialog(
            action = pending,
            onConfirm = { automationViewModel.confirmAction(pending) },
            onDismiss = { automationViewModel.dismissPending() }
        )
    }

    outcome?.disambiguation?.let { request ->
        ContactDisambiguationDialog(
            request = request,
            onSelect = { automationViewModel.selectDisambiguationCandidate(it) },
            onDismiss = { automationViewModel.dismissDisambiguation() }
        )
    }

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            JarvisTopBar(
                title = "Phone Automation",
                subtitle = "Premium control center · safe Android actions only",
                onBack = onBack
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PremiumStatusChip("SAFE MODE", accent = JarvisColors.NeonCyan)
                PremiumStatusChip("CONFIRM SENSITIVE", accent = JarvisColors.WarningAmber)
                PremiumStatusChip(if (flashlightOn) "TORCH ON" else "TORCH OFF", accent = if (flashlightOn) JarvisColors.SuccessGreen else JarvisColors.TextSecondary)
            }

            outcome?.let { res ->
                GlassCard(borderColor = if (res.success) JarvisColors.NeonCyan else JarvisColors.WarningAmber) {
                    PremiumSectionHeader("Last action result", if (res.success) "Completed by existing automation path" else "Failed or needs attention")
                    Spacer(Modifier.height(6.dp))
                    Text(res.message, color = if (res.success) JarvisColors.NeonCyan else JarvisColors.WarningAmber, fontSize = 13.sp)
                }
            }

            PremiumPanel {
                PremiumSectionHeader("Device controls", "Real volume/brightness device controllers (media/ring/notification/alarm)")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        volumePct = automationViewModel.getVolumePercent(com.jarvisai.assistant.automation.PhoneAutomationManager.VolumeStream.MEDIA).toFloat()
                        brightnessPct = automationViewModel.getBrightnessPercent().toFloat()
                    }) { Text("Refresh actual values") }
                }
                Spacer(Modifier.height(8.dp))
                var ringPct by remember { mutableFloatStateOf(automationViewModel.getVolumePercent(com.jarvisai.assistant.automation.PhoneAutomationManager.VolumeStream.RING).toFloat()) }
                var notifPct by remember { mutableFloatStateOf(automationViewModel.getVolumePercent(com.jarvisai.assistant.automation.PhoneAutomationManager.VolumeStream.NOTIFICATION).toFloat()) }
                var alarmPct by remember { mutableFloatStateOf(automationViewModel.getVolumePercent(com.jarvisai.assistant.automation.PhoneAutomationManager.VolumeStream.ALARM).toFloat()) }
                Text("MEDIA VOLUME: ${volumePct.toInt()}%", style = MaterialTheme.typography.labelMedium, color = JarvisColors.TextPrimary)
                Slider(value = volumePct, onValueChange = { volumePct = it; automationViewModel.setVolumePercent(com.jarvisai.assistant.automation.PhoneAutomationManager.VolumeStream.MEDIA, it.toInt()) }, valueRange = 0f..100f)
                Text("RING VOLUME: ${ringPct.toInt()}%", style = MaterialTheme.typography.labelMedium, color = JarvisColors.TextPrimary)
                Slider(value = ringPct, onValueChange = { ringPct = it; automationViewModel.setVolumePercent(com.jarvisai.assistant.automation.PhoneAutomationManager.VolumeStream.RING, it.toInt()) }, valueRange = 0f..100f)
                Text("NOTIFICATION VOLUME: ${notifPct.toInt()}%", style = MaterialTheme.typography.labelMedium, color = JarvisColors.TextPrimary)
                Slider(value = notifPct, onValueChange = { notifPct = it; automationViewModel.setVolumePercent(com.jarvisai.assistant.automation.PhoneAutomationManager.VolumeStream.NOTIFICATION, it.toInt()) }, valueRange = 0f..100f)
                Text("ALARM VOLUME: ${alarmPct.toInt()}%", style = MaterialTheme.typography.labelMedium, color = JarvisColors.TextPrimary)
                Slider(value = alarmPct, onValueChange = { alarmPct = it; automationViewModel.setVolumePercent(com.jarvisai.assistant.automation.PhoneAutomationManager.VolumeStream.ALARM, it.toInt()) }, valueRange = 0f..100f)
                Spacer(Modifier.height(8.dp))
                val brightnessState = remember(brightnessPct) { automationViewModel.readBrightnessState() }
                Text("SCREEN BRIGHTNESS: ${brightnessPct.toInt()}%${if (brightnessState.autoMode) " (auto mode)" else ""}", style = MaterialTheme.typography.labelMedium, color = JarvisColors.TextPrimary)
                Slider(value = brightnessPct, onValueChange = { brightnessPct = it; automationViewModel.setBrightnessPercent(it.toInt()) }, valueRange = 5f..100f)
                Text(
                    if (brightnessState.canWriteSettings) "Write-settings permission: granted. Brightness changes apply directly."
                    else "Write-settings permission needed for brightness control. Use permission settings if blocked.",
                    color = if (brightnessState.canWriteSettings) JarvisColors.TextSecondary else JarvisColors.WarningAmber,
                    fontSize = 10.sp
                )
            }

            PremiumPanel {
                PremiumSectionHeader("Hardware & system panels", "Supported actions only · permissions/confirmation enforced by existing policy")
                Spacer(Modifier.height(8.dp))
                Text("Torch: camera permission. Screenshot/Power dialog: accessibility service. Settings panels: Android settings intents.", color = JarvisColors.TextSecondary, fontSize = 10.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                automationViewModel.toggleFlashlight()
                            } else {
                                cameraLauncher.launch(Manifest.permission.CAMERA)
                            }
                        }
                    ) {
                        Text(if (flashlightOn) "Torch OFF" else "Torch ON")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { automationViewModel.checkBattery() }
                    ) {
                        Text("Battery Info")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { automationViewModel.checkConnectivity() }
                    ) {
                        Text("Wi-Fi/BT Status")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { automationViewModel.runIntent(AssistantIntent.OpenWifiSettings) }
                    ) {
                        Text("Wi-Fi Panel")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { automationViewModel.runIntent(AssistantIntent.OpenBluetoothSettings) }
                    ) {
                        Text("Bluetooth")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { automationViewModel.runIntent(AssistantIntent.TakeScreenshot) }
                    ) {
                        Text("Screenshot")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { automationViewModel.runIntent(AssistantIntent.OpenPowerMenu) }
                    ) {
                        Text("Power Dialog")
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenPermissions, modifier = Modifier.fillMaxWidth()) {
                    Text("Open permission dashboard")
                }
            }

            PremiumPanel {
                PremiumSectionHeader("Media & apps", "Opens supported apps/intents via existing automation path")
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = ytQuery,
                    onValueChange = { ytQuery = it },
                    label = { Text("YouTube search query") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (ytQuery.isNotBlank()) automationViewModel.runIntent(AssistantIntent.SearchYouTube(ytQuery))
                            else automationViewModel.runIntent(AssistantIntent.OpenYouTube)
                        }
                    ) {
                        Text("YouTube")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { automationViewModel.runIntent(AssistantIntent.MediaPlayPause) }
                    ) {
                        Text("Play/Pause")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { automationViewModel.runIntent(AssistantIntent.OpenInstagram) }
                    ) {
                        Text("Reels")
                    }
                }
                Text("Media Play/Pause uses the supported media-key path; app availability depends on installed apps/device.", color = JarvisColors.TextSecondary, fontSize = 10.sp)
            }

            PremiumPanel {
                PremiumSectionHeader("Confirmed communication", "Call/SMS require explicit confirmation before execution")
                Spacer(Modifier.height(8.dp))
                Text("No silent calling or messaging. Existing confirmation dialog and policy guards are used.", color = JarvisColors.TextSecondary, fontSize = 10.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = callTarget,
                    onValueChange = { callTarget = it },
                    label = { Text("Phone number") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                Button(
                    enabled = callTarget.isNotBlank(),
                    onClick = { automationViewModel.runIntent(AssistantIntent.CallContactConfirm(callTarget)) }
                ) {
                    Text("Place Confirmed Call")
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = smsRecipient,
                    onValueChange = { smsRecipient = it },
                    label = { Text("SMS recipient") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = smsBody,
                    onValueChange = { smsBody = it },
                    label = { Text("SMS body") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Button(
                    enabled = smsRecipient.isNotBlank(),
                    onClick = { automationViewModel.runIntent(AssistantIntent.SendSmsConfirm(smsRecipient, smsBody)) }
                ) {
                    Text("Compose Confirmed SMS")
                }

                Spacer(Modifier.height(10.dp))
                PremiumSectionHeader("Multi-step task", "Sequential execution with pause, resume and cancel")
                Spacer(Modifier.height(8.dp))
                var taskText by remember { mutableStateOf("") }
                val taskProgress by automationViewModel.taskProgress.collectAsState()
                OutlinedTextField(
                    value = taskText,
                    onValueChange = { taskText = it },
                    label = { Text("Task, e.g. increase volume and open YouTube") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = taskText.isNotBlank(), onClick = { automationViewModel.runTask(taskText) }) {
                        Text("Run Task")
                    }
                    OutlinedButton(onClick = { automationViewModel.pauseTask() }) { Text("Pause") }
                    OutlinedButton(onClick = { automationViewModel.resumeTask() }) { Text("Resume") }
                    OutlinedButton(onClick = { automationViewModel.cancelTask() }) { Text("Cancel") }
                }
                taskProgress?.let { progress ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        progress.statusMessage.ifBlank { if (progress.completed) "Task completed." else "Task in progress." },
                        color = JarvisColors.TextPrimary,
                        fontSize = 11.sp
                    )
                    progress.steps.forEach { step ->
                        Text(
                            "${step.index + 1}. ${step.intent::class.simpleName}: ${step.outcome.message}",
                            color = JarvisColors.TextSecondary,
                            fontSize = 10.sp
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun PermissionDashboardScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var refreshTick by remember { mutableIntStateOf(0) }
    val entries = remember(refreshTick) { com.jarvisai.assistant.permissions.PermissionCenterCatalog.entries(context) }

    val runtimePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshTick++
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
                title = "Permission Center",
                subtitle = "14-category status · real checks only · no silent requests",
                onBack = onBack,
                trailing = {
                    IconButton(onClick = { refreshTick++ }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = JarvisColors.NeonCyan)
                    }
                }
            )

            PremiumPanel {
                PremiumSectionHeader("Permission status", "Granted/Denied/Not requested/Restricted reflects current real state.")
                Spacer(Modifier.height(8.dp))
                Text("Permissions are requested contextually by features when needed. Special access opens Android settings. Unsupported/undeclared capabilities are shown honestly.", color = JarvisColors.TextSecondary, fontSize = 11.sp)
            }

            entries.forEach { entry ->
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.category, color = JarvisColors.NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Text(entry.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(entry.feature, fontSize = 12.sp, color = JarvisColors.TextSecondary)
                            Spacer(Modifier.height(4.dp))
                            Text("Why: ${entry.why}", fontSize = 11.sp, color = JarvisColors.TextSecondary)
                            Text("Access: ${entry.accessType.name.lowercase().replace('_',' ')} · Permission: ${entry.permission}", fontSize = 10.sp, color = JarvisColors.TextSecondary)
                            if (entry.notes.isNotBlank()) Text(entry.notes, fontSize = 10.sp, color = JarvisColors.WarningAmber)
                        }
                        Spacer(Modifier.width(8.dp))
                        val granted = entry.state == com.jarvisai.assistant.permissions.PermissionGrantState.GRANTED || entry.state == com.jarvisai.assistant.permissions.PermissionGrantState.NOT_APPLICABLE
                        StatusPill(entry.state.name.lowercase().replace('_',' '), granted)
                    }
                    val action = entry.settingsAction
                    val canRequest = entry.runtimePermissions.isNotEmpty() && entry.state != com.jarvisai.assistant.permissions.PermissionGrantState.GRANTED && entry.state != com.jarvisai.assistant.permissions.PermissionGrantState.NOT_APPLICABLE
                    if (canRequest || (action != null && entry.state != com.jarvisai.assistant.permissions.PermissionGrantState.GRANTED && entry.state != com.jarvisai.assistant.permissions.PermissionGrantState.NOT_APPLICABLE)) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = {
                            when {
                                canRequest -> runtimePermLauncher.launch(entry.runtimePermissions.toTypedArray())
                                action != null -> action(context)
                            }
                        }) { Text(entry.actionLabel) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PermissionRowCard(
    title: String,
    desc: String,
    granted: Boolean,
    accessType: String,
    onAction: () -> Unit
) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(desc, fontSize = 12.sp, color = JarvisColors.TextSecondary)
                Spacer(Modifier.height(2.dp))
                Text(accessType, fontSize = 10.sp, color = JarvisColors.TextSecondary)
            }
            Spacer(Modifier.width(8.dp))
            StatusPill(if (granted) "Granted" else "Not granted", granted)
        }
        if (!granted) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onAction) { Text("Grant / Configure") }
        }
    }
}

@Composable
fun NotesRemindersScreen(
    productivityViewModel: ProductivityViewModel,
    onBack: () -> Unit
) {
    val notes by productivityViewModel.notes.collectAsState()
    val reminders by productivityViewModel.reminders.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var noteTitle by remember { mutableStateOf("") }
    var noteBody by remember { mutableStateOf("") }
    var remTitle by remember { mutableStateOf("") }
    var remMins by remember { mutableStateOf("15") }

    JarvisHudBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            JarvisTopBar(title = "Notes & Reminders", onBack = onBack)

            TabRow(selectedTabIndex = tab, containerColor = JarvisColors.SurfaceDark) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Notes (${notes.size})") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Reminders (${reminders.size})") })
            }

            if (tab == 0) {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    item {
                        GlassCard {
                            OutlinedTextField(noteTitle, { noteTitle = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(noteBody, { noteBody = it }, label = { Text("Note Content") }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = {
                                if (noteBody.isNotBlank()) {
                                    productivityViewModel.addNote(noteTitle, noteBody)
                                    noteTitle = ""; noteBody = ""
                                }
                            }) { Text("Save Note") }
                        }
                    }
                    items(notes, key = { it.id }) { note ->
                        GlassCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(note.title, fontWeight = FontWeight.Bold, color = JarvisColors.NeonCyan)
                                    Text(note.content, style = MaterialTheme.typography.bodyMedium)
                                }
                                IconButton(onClick = { productivityViewModel.deleteNote(note) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = JarvisColors.DangerRed)
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    item {
                        GlassCard {
                            OutlinedTextField(remTitle, { remTitle = it }, label = { Text("Reminder") }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(remMins, { remMins = it }, label = { Text("In Minutes") }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = {
                                if (remTitle.isNotBlank()) {
                                    productivityViewModel.addReminder(remTitle, remMins.toLongOrNull() ?: 15L)
                                    remTitle = ""
                                }
                            }) { Text("Add Reminder") }
                        }
                    }
                    items(reminders, key = { it.id }) { rem ->
                        GlassCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = rem.isCompleted, onCheckedChange = { productivityViewModel.toggleReminder(rem) })
                                Column(Modifier.weight(1f)) {
                                    Text(rem.title, fontWeight = FontWeight.SemiBold)
                                    Text("Due: ${VisionScannerHelper.formatTimestamp(rem.triggerAtMillis)}", fontSize = 11.sp, color = JarvisColors.TextSecondary)
                                }
                                IconButton(onClick = { productivityViewModel.deleteReminder(rem) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = JarvisColors.DangerRed)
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
fun ConversationHistoryScreen(
    chatViewModel: ChatViewModel,
    onOpenConversation: (Long) -> Unit,
    onBack: () -> Unit
) {
    val conversations by chatViewModel.conversations.collectAsState()

    JarvisHudBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            JarvisTopBar(title = "Conversation History", subtitle = "${conversations.size} Stored Sessions", onBack = onBack)

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (conversations.isEmpty()) {
                    item {
                        GlassCard {
                            Text("No saved conversations yet. Start chatting in AI Chat Console!", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                items(conversations, key = { it.id }) { conv ->
                    GlassCard(onClick = {
                        chatViewModel.selectConversation(conv.id)
                        onOpenConversation(conv.id)
                    }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(conv.title, fontWeight = FontWeight.Bold, color = JarvisColors.NeonCyan)
                                Text("${conv.providerId.uppercase()} • ${conv.modelName} • ${VisionScannerHelper.formatTimestamp(conv.updatedAt)}", fontSize = 11.sp, color = JarvisColors.TextSecondary)
                            }
                            IconButton(onClick = { chatViewModel.deleteConversation(conv.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = JarvisColors.DangerRed)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OcrQrToolsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ocrResult by remember { mutableStateOf("Pick an image to extract text via on-device Google ML Kit OCR.") }
    var qrResults by remember { mutableStateOf<List<String>>(emptyList()) }

    val ocrPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                ocrResult = "Processing image..."
                VisionScannerHelper.recognizeTextFromUri(context, uri).fold(
                    onSuccess = { ocrResult = it },
                    onFailure = { ocrResult = "OCR failed: ${it.message}" }
                )
            }
        }
    }

    val qrPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                VisionScannerHelper.scanQrFromUri(context, uri).fold(
                    onSuccess = { qrResults = it.ifEmpty { listOf("No QR or barcode found in image.") } },
                    onFailure = { qrResults = listOf("QR scan failed: ${it.message}") }
                )
            }
        }
    }

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            JarvisTopBar(title = "OCR & QR Vision Scanner", subtitle = "On-Device ML Kit", onBack = onBack)

            GlassCard {
                Text("TEXT RECOGNITION (OCR)", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { ocrPicker.launch("image/*") }) {
                    Text("Select Image for OCR")
                }
                Spacer(Modifier.height(10.dp))
                Text(ocrResult, style = MaterialTheme.typography.bodyMedium)
            }

            GlassCard {
                Text("QR & BARCODE SCANNER", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { qrPicker.launch("image/*") }) {
                    Text("Select Image with QR Code")
                }
                Spacer(Modifier.height(10.dp))
                qrResults.forEach { code ->
                    Text("• $code", color = JarvisColors.NeonCyan, modifier = Modifier.padding(vertical = 2.dp))
                    if (code.startsWith("http://") || code.startsWith("https://")) {
                        TextButton(onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(code)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }) {
                            Text("Open URL")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WebResearchScreen(
    productivityViewModel: ProductivityViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val result by productivityViewModel.researchResult.collectAsState()
    val loading by productivityViewModel.researchLoading.collectAsState()
    var query by remember { mutableStateOf("") }

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            JarvisTopBar(title = "Web Research Engine", subtitle = "DuckDuckGo & Wikipedia Instant Lookup", onBack = onBack)

            GlassCard {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Enter Research Topic") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    enabled = query.isNotBlank() && !loading,
                    onClick = { productivityViewModel.runWebResearch(query) }
                ) {
                    Text(if (loading) "Researching..." else "Search Live Web")
                }
            }

            result?.let { res ->
                GlassCard(borderColor = JarvisColors.NeonCyan) {
                    Text(res.sourceTitle, style = MaterialTheme.typography.titleMedium, color = JarvisColors.NeonCyan)
                    Spacer(Modifier.height(6.dp))
                    Text(res.summary, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(res.sourceUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) {
                        Text("Open Source Page")
                    }
                }
            }
        }
    }
}
