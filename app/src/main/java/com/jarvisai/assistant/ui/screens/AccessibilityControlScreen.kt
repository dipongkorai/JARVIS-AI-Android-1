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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.jarvisai.assistant.automation.JarvisAccessibilityService
import com.jarvisai.assistant.automation.ScreenCaptureCoordinator
import com.jarvisai.assistant.automation.ScreenCaptureState
import com.jarvisai.assistant.automation.SensitiveScreenPolicy
import com.jarvisai.assistant.services.ScreenCaptureBus
import com.jarvisai.assistant.permissions.PermissionDashboardHelper
import com.jarvisai.assistant.ui.components.GlassCard
import com.jarvisai.assistant.ui.theme.JarvisColors
import com.jarvisai.assistant.ui.components.JarvisHudBackground
import com.jarvisai.assistant.ui.components.JarvisTopBar
import com.jarvisai.assistant.ui.components.PremiumPanel
import com.jarvisai.assistant.ui.components.PremiumSectionHeader
import com.jarvisai.assistant.ui.components.StatusPill

@Composable
fun AccessibilityControlScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val connected by JarvisAccessibilityService.connected.collectAsState()
    val foregroundPkg by JarvisAccessibilityService.foregroundPackage.collectAsState()
    var targetText by remember { mutableStateOf("") }
    var typeText by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("No action yet.") }

    JarvisHudBackground {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            JarvisTopBar(title = "Accessibility Control", subtitle = "User-enabled service · real actions only", onBack = onBack)

            PremiumPanel {
                PremiumSectionHeader("Service status", "Accessibility works only when you enable it in Android settings.")
                Spacer(Modifier.height(8.dp))
                StatusPill(if (connected) "Connected" else "Disconnected", connected)
                Spacer(Modifier.height(6.dp))
                Text("Foreground app: ${if (foregroundPkg.isBlank()) "Unknown (waiting for accessibility event)" else foregroundPkg}", color = JarvisColors.TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { PermissionDashboardHelper.openAccessibilitySettings(context) }) { Text("Open Accessibility Settings") }
            }

            PremiumPanel {
                PremiumSectionHeader("Screen observation", "MediaProjection requires your approval in the Android dialog every session.")
                Spacer(Modifier.height(8.dp))
                val captureState by ScreenCaptureBus.state.collectAsState()
                val recognizedText by ScreenCaptureBus.latestText.collectAsState()
                val protectedScreen by ScreenCaptureBus.protectedScreen.collectAsState()
                val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { activityResult ->
                    val data = activityResult.data
                    if (activityResult.resultCode == Activity.RESULT_OK && data != null) {
                        ScreenCaptureCoordinator.start(context, activityResult.resultCode, data)
                        result = "Screen observation approved by user."
                    } else {
                        result = "Screen observation consent was not granted."
                    }
                }
                StatusPill(captureState.name, captureState == ScreenCaptureState.CAPTURING)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (protectedScreen) "Protected screen detected: observation paused (banking/payment/password/OTP)."
                    else "Only recognized text is kept on device; screen images are discarded.",
                    color = JarvisColors.TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { consentLauncher.launch(ScreenCaptureCoordinator.createConsentIntent(context)) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Start observation") }
                    OutlinedButton(
                        onClick = {
                            ScreenCaptureCoordinator.stop(context)
                            result = "Screen observation stopped."
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Stop") }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    val snapshot = JarvisAccessibilityService.instance?.captureScreenModel()
                    result = when {
                        snapshot == null -> "Accessibility service not connected or no active window."
                        else -> SensitiveScreenPolicy.protectionReason(snapshot)
                            ?: snapshot.summarize()
                    }
                }) { Text("Understand current screen") }
                if (recognizedText.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text("Screen text (on device): ${recognizedText.take(400)}", color = JarvisColors.TextPrimary, fontSize = 11.sp)
                }
            }

            PremiumPanel {
                PremiumSectionHeader("Safe actions", "Actions run only when service is connected. Sensitive/password fields are blocked.")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { result = JarvisAccessibilityService.instance?.scroll(true)?.message ?: "Accessibility service not connected." }, modifier = Modifier.weight(1f)) { Text("Scroll Down") }
                    OutlinedButton(onClick = { result = JarvisAccessibilityService.instance?.scroll(false)?.message ?: "Accessibility service not connected." }, modifier = Modifier.weight(1f)) { Text("Scroll Up") }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { result = if (JarvisAccessibilityService.instance?.navigateBack() == true) "Back action sent." else "Accessibility service not connected." }, modifier = Modifier.weight(1f)) { Text("Back") }
                    OutlinedButton(onClick = { result = if (JarvisAccessibilityService.instance?.navigateHome() == true) "Home action sent." else "Accessibility service not connected." }, modifier = Modifier.weight(1f)) { Text("Home") }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { result = JarvisAccessibilityService.instance?.readVisibleText()?.message ?: "Accessibility service not connected." }) { Text("Read Visible Text (filtered)") }
            }

            GlassCard {
                Text("Tap by visible text", color = JarvisColors.TextPrimary)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = targetText, onValueChange = { targetText = it }, label = { Text("Target text/content description") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Button(onClick = { result = JarvisAccessibilityService.instance?.tapByText(targetText)?.message ?: "Accessibility service not connected." }) { Text("Tap Target") }
            }

            GlassCard {
                Text("Type into focused field (non-sensitive only)", color = JarvisColors.TextPrimary)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = typeText, onValueChange = { typeText = it }, label = { Text("Text to type") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Button(onClick = { result = JarvisAccessibilityService.instance?.typeIntoFocusedField(typeText)?.message ?: "Accessibility service not connected." }) { Text("Type Text") }
            }

            PremiumPanel {
                PremiumSectionHeader("Result", "Real action feedback")
                Spacer(Modifier.height(8.dp))
                Text(result, color = JarvisColors.TextSecondary, fontSize = 12.sp)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
