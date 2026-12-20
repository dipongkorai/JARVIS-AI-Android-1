package com.jarvisai.assistant.ui.screens

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.jarvisai.assistant.automation.JarvisAccessibilityService
import com.jarvisai.assistant.automation.ScreenAgentState
import com.jarvisai.assistant.automation.ScreenAgentStateInput
import com.jarvisai.assistant.automation.ScreenAgentStateReducer
import com.jarvisai.assistant.automation.ScreenCaptureCoordinator
import com.jarvisai.assistant.automation.ScreenCaptureState
import com.jarvisai.assistant.automation.SensitiveScreenPolicy
import com.jarvisai.assistant.presentation.AutomationViewModel
import com.jarvisai.assistant.services.ScreenCaptureBus
import com.jarvisai.assistant.ui.components.GlassCard
import com.jarvisai.assistant.ui.components.JarvisHudBackground
import com.jarvisai.assistant.ui.components.JarvisTopBar
import com.jarvisai.assistant.ui.components.PremiumPanel
import com.jarvisai.assistant.ui.components.PremiumSectionHeader
import com.jarvisai.assistant.ui.components.StatusPill
import com.jarvisai.assistant.ui.theme.JarvisColors

/**
 * Dedicated Screen Vision control surface (S16.7).
 * Every control performs a real operation; no preview or OCR text is simulated.
 */
@Composable
fun ScreenVisionScreen(
    automationViewModel: AutomationViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val captureState by ScreenCaptureBus.state.collectAsState()
    val recognizedText by ScreenCaptureBus.latestText.collectAsState()
    val protectedScreen by ScreenCaptureBus.protectedScreen.collectAsState()
    val captureError by ScreenCaptureBus.error.collectAsState()
    val taskProgress by automationViewModel.taskProgress.collectAsState()
    val taskRunning by automationViewModel.taskRunning.collectAsState()

    var message by remember { mutableStateOf("No action yet.") }
    var screenSummary by remember { mutableStateOf<String?>(null) }
    var taskInput by remember { mutableStateOf("") }

    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { activityResult ->
        val data = activityResult.data
        if (activityResult.resultCode == Activity.RESULT_OK && data != null) {
            ScreenCaptureCoordinator.start(context, activityResult.resultCode, data)
            message = "Screen observation approved by user."
        } else {
            message = "Screen observation consent was not granted."
        }
    }

    val accessibilityConnected by JarvisAccessibilityService.connected.collectAsState()
    val foregroundPackage by JarvisAccessibilityService.foregroundPackage.collectAsState()

    val agentState = ScreenAgentStateReducer.reduce(
        ScreenAgentStateInput(
            captureState = captureState,
            protectedScreen = protectedScreen,
            task = taskProgress,
            taskRunning = taskRunning,
            hasError = captureError != null || taskProgress?.timedOut == true
        )
    )

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            JarvisTopBar(
                title = "Screen Vision",
                subtitle = "Consent-based observation · on-device understanding",
                onBack = onBack
            )

            PremiumPanel {
                PremiumSectionHeader("Agent state", "Derived from real capture and task state only")
                Spacer(Modifier.height(8.dp))
                StatusPill(agentState.name, agentState == ScreenAgentState.OBSERVING || agentState == ScreenAgentState.EXECUTING)
                Spacer(Modifier.height(6.dp))
                Text(
                    ScreenAgentStateReducer.describe(agentState, taskProgress),
                    color = JarvisColors.TextPrimary,
                    fontSize = 12.sp
                )
                if (protectedScreen) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Protected screen detected: observation is paused and content is withheld.",
                        color = JarvisColors.WarningAmber,
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Capture: ${captureState.name} · Accessibility: ${if (accessibilityConnected) "connected" else "disconnected"} · " +
                        "Foreground: ${foregroundPackage.ifBlank { "unknown" }}",
                    color = JarvisColors.TextSecondary,
                    fontSize = 11.sp
                )
                captureError?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = JarvisColors.WarningAmber, fontSize = 11.sp)
                }
            }

            PremiumPanel {
                PremiumSectionHeader("Observation controls", "Android shows its own consent dialog every session")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { consentLauncher.launch(ScreenCaptureCoordinator.createConsentIntent(context)) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Start") }
                    OutlinedButton(
                        onClick = {
                            ScreenCaptureCoordinator.stop(context)
                            message = "Screen observation stopped."
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Stop") }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            if (captureState == ScreenCaptureState.PAUSED) ScreenCaptureCoordinator.resume(context)
                            else ScreenCaptureCoordinator.pause(context)
                            message = if (captureState == ScreenCaptureState.PAUSED) "Resume requested." else "Pause requested."
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(if (captureState == ScreenCaptureState.PAUSED) "Resume" else "Pause") }
                    OutlinedButton(
                        onClick = {
                            ScreenCaptureBus.clearRecognizedText()
                            message = "Recognized screen text cleared."
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Clear text") }
                }
                Spacer(Modifier.height(6.dp))
                Text(message, color = JarvisColors.TextSecondary, fontSize = 11.sp)
            }

            PremiumPanel {
                PremiumSectionHeader("Understood screen", "Structured accessibility snapshot, protected screens blocked")
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    val snapshot = JarvisAccessibilityService.instance?.captureScreenModel()
                    screenSummary = when {
                        snapshot == null -> "Accessibility service not connected or no active window."
                        else -> SensitiveScreenPolicy.protectionReason(snapshot) ?: snapshot.summarize()
                    }
                }) { Text("Refresh snapshot summary") }
                screenSummary?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = JarvisColors.TextPrimary, fontSize = 11.sp)
                }
            }

            GlassCard {
                Text("Recognized screen text (on device)", color = JarvisColors.TextPrimary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (recognizedText.isBlank()) "No text captured yet. Frames are discarded after OCR."
                    else recognizedText.take(1500),
                    color = JarvisColors.TextSecondary,
                    fontSize = 11.sp
                )
            }

            PremiumPanel {
                PremiumSectionHeader("Screen task", "Sequential execution with fresh-screen verification")
                Spacer(Modifier.height(8.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = taskInput,
                    onValueChange = { taskInput = it },
                    label = { Text("e.g. scroll down and read screen") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { automationViewModel.runTask(taskInput) },
                        enabled = taskInput.isNotBlank() && !taskRunning,
                        modifier = Modifier.weight(1f)
                    ) { Text("Run") }
                    OutlinedButton(
                        onClick = { automationViewModel.cancelTask() },
                        enabled = taskRunning,
                        modifier = Modifier.weight(1f)
                    ) { Text("Cancel") }
                }
                taskProgress?.let { progress ->
                    Spacer(Modifier.height(6.dp))
                    Text(progress.statusMessage.ifBlank { "Task in progress." }, color = JarvisColors.TextPrimary, fontSize = 11.sp)
                    progress.steps.forEach { step ->
                        Text(
                            "${step.index + 1}. ${step.intent::class.simpleName} · ${step.verification.name}: ${step.outcome.message}",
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
