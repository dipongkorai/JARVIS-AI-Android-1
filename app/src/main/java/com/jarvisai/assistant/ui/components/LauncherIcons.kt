package com.jarvisai.assistant.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.BlurCircular
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.ui.graphics.vector.ImageVector
import com.jarvisai.assistant.navigation.JarvisRoutes

/**
 * Explicit icon for every module-launcher destination.
 *
 * Keep this complete: the launcher previously used `Map.getValue`, so a tile
 * added without an icon crashed the whole screen. [launcherIconFor] now falls
 * back safely, and [LauncherRoutingTest] asserts every tile has an explicit icon.
 */
val LauncherIconsByRoute: Map<String, ImageVector> = mapOf(
    JarvisRoutes.SKILLS_CENTER to Icons.Default.Extension,
    JarvisRoutes.ACTIVITY_TIMELINE to Icons.Default.History,
    JarvisRoutes.PRIVACY_CENTER to Icons.Default.Security,
    JarvisRoutes.CHAT to Icons.Default.Chat,
    JarvisRoutes.VOICE_ASSISTANT to Icons.Default.Mic,
    JarvisRoutes.HOLOGRAPHIC_ORB to Icons.Default.BlurCircular,
    JarvisRoutes.PHONE_AUTOMATION to Icons.Default.Tune,
    JarvisRoutes.PHONE_CONTROL_CENTER to Icons.Default.Tune,
    JarvisRoutes.ACCESSIBILITY_CONTROL to Icons.Default.Accessibility,
    JarvisRoutes.AUTOMATION_HISTORY to Icons.Default.History,
    JarvisRoutes.PROVIDER_SETTINGS to Icons.Default.Hub,
    JarvisRoutes.API_KEY_MANAGEMENT to Icons.Default.VpnKey,
    JarvisRoutes.ELEVENLABS_SETTINGS to Icons.Default.GraphicEq,
    JarvisRoutes.VOICE_PROFILE_MANAGER to Icons.Default.RecordVoiceOver,
    JarvisRoutes.LANGUAGE_SETTINGS to Icons.Default.Translate,
    JarvisRoutes.PERSONALIZATION to Icons.Default.Person,
    JarvisRoutes.VISION_CAMERA to Icons.Default.QrCodeScanner,
    JarvisRoutes.WEB_RESEARCH to Icons.Default.TravelExplore,
    JarvisRoutes.NOTES_REMINDERS to Icons.Default.EditNote,
    JarvisRoutes.CONVERSATION_HISTORY to Icons.Default.History,
    JarvisRoutes.USER_MEMORY to Icons.Default.Psychology,
    JarvisRoutes.PERMISSION_DASHBOARD to Icons.Default.Security,
    JarvisRoutes.SERVICE_DIAGNOSTICS to Icons.Default.Build,
    JarvisRoutes.QUICK_ACTIONS to Icons.Default.Bolt,
    JarvisRoutes.SCREEN_VISION to Icons.Default.Visibility,
    JarvisRoutes.ABOUT to Icons.Default.Info
)

/** Never throws for an unknown route; unknown destinations get a neutral icon. */
fun launcherIconFor(route: String): ImageVector = LauncherIconsByRoute[route] ?: Icons.Default.Apps
