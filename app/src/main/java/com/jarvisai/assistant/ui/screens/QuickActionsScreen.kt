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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvisai.assistant.automation.ScreenCaptureCoordinator
import com.jarvisai.assistant.automation.ScreenCaptureState
import com.jarvisai.assistant.navigation.JarvisRoutes
import com.jarvisai.assistant.services.AssistantServiceState
import com.jarvisai.assistant.services.ScreenCaptureBus
import com.jarvisai.assistant.services.JarvisServiceController
import com.jarvisai.assistant.services.ServiceStatusBus
import com.jarvisai.assistant.ui.components.GlassCard
import com.jarvisai.assistant.ui.components.JarvisHudBackground
import com.jarvisai.assistant.ui.components.JarvisReactorOrb
import com.jarvisai.assistant.ui.components.JarvisTopBar
import com.jarvisai.assistant.ui.components.OrbStateBus
import com.jarvisai.assistant.ui.theme.JarvisColors

/** Quick actions opened by a single tap on the floating orb. */
@Composable
fun QuickActionsScreen(onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val context = LocalContext.current
    val orbState by OrbStateBus.state.collectAsState()
    val lowPower by OrbStateBus.lowPower.collectAsState()
    val wake by ServiceStatusBus.wake.collectAsState()

    JarvisHudBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            JarvisTopBar(title = "JARVIS Quick Actions", subtitle = "Tap shortcut from the floating orb", onBack = onBack)

            JarvisReactorOrb(size = 120.dp, state = orbState, lowPower = lowPower)

            GlassCard {
                Text("VOICE", style = MaterialTheme.typography.labelMedium, color = JarvisColors.NeonCyan)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(modifier = Modifier.weight(1f), onClick = { onNavigate(JarvisRoutes.VOICE_ASSISTANT) }) {
                        Text("Voice Console")
                    }
                    OutlinedButton(modifier = Modifier.weight(1f), onClick = { onNavigate(JarvisRoutes.CHAT) }) {
                        Text("AI Chat")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("CURRENT VOICE MODE: ${orbState.name}", fontSize = 12.sp, color = JarvisColors.TextSecondary)
            }

            GlassCard {
                Text("BACKGROUND", style = MaterialTheme.typography.labelMedium, color = JarvisColors.ElectricPurple)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (wake.state == AssistantServiceState.PAUSED) JarvisServiceController.resumeWake(context)
                            else JarvisServiceController.pauseWake(context)
                        }
                    ) { Text(if (wake.state == AssistantServiceState.PAUSED) "Resume mic" else "Pause mic") }
                    OutlinedButton(modifier = Modifier.weight(1f), onClick = { onNavigate(JarvisRoutes.SERVICE_DIAGNOSTICS) }) {
                        Text("Diagnostics")
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { JarvisServiceController.stopOrb(context) }) {
                    Text("Hide floating orb")
                }
            }

            GlassCard {
                Text("SCREEN AGENT", style = MaterialTheme.typography.labelMedium, color = JarvisColors.NeonCyan)
                Spacer(Modifier.height(8.dp))
                val captureState by ScreenCaptureBus.state.collectAsState()
                val protectedScreen by ScreenCaptureBus.protectedScreen.collectAsState()
                Text(
                    "Observation: ${captureState.name}" + if (protectedScreen) " · protected screen" else "",
                    fontSize = 12.sp,
                    color = JarvisColors.TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(modifier = Modifier.weight(1f), onClick = { onNavigate(JarvisRoutes.ACCESSIBILITY_CONTROL) }) {
                        Text(if (captureState == ScreenCaptureState.CAPTURING) "Open" else "Start")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (captureState == ScreenCaptureState.PAUSED) ScreenCaptureCoordinator.resume(context)
                            else ScreenCaptureCoordinator.pause(context)
                        }
                    ) { Text(if (captureState == ScreenCaptureState.PAUSED) "Resume" else "Pause") }
                    OutlinedButton(modifier = Modifier.weight(1f), onClick = { ScreenCaptureCoordinator.stop(context) }) {
                        Text("Stop")
                    }
                }
                Spacer(Modifier.height(6.dp))
                val taskRunning by com.jarvisai.assistant.automation.ScreenAgentBus.running.collectAsState()
                val taskController by com.jarvisai.assistant.automation.ScreenAgentBus.controller.collectAsState()
                val taskProgress by com.jarvisai.assistant.automation.ScreenAgentBus.task.collectAsState()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        enabled = taskRunning && taskController != null,
                        onClick = { taskController?.pause() }
                    ) { Text("Pause task") }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        enabled = taskRunning && taskController != null,
                        onClick = { taskController?.resume() }
                    ) { Text("Resume") }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        enabled = taskRunning && taskController != null,
                        onClick = { taskController?.cancel() }
                    ) { Text("Cancel") }
                }
                taskProgress?.let { progress ->
                    Spacer(Modifier.height(4.dp))
                    Text(progress.statusMessage.ifBlank { "Task in progress." }, fontSize = 10.sp, color = JarvisColors.TextSecondary)
                }
                Spacer(Modifier.height(6.dp))
                Text("Starting needs your approval in the Android screen-capture dialog.", fontSize = 10.sp, color = JarvisColors.TextSecondary)
            }
        }
    }
}
