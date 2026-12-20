package com.jarvisai.assistant.permissions

import android.Manifest
import android.content.Context
import android.os.Build

enum class PermissionAccessType { RUNTIME, SPECIAL_ACCESS, APP_SETTING, NOT_DECLARED }
enum class PermissionGrantState { GRANTED, DENIED, NOT_REQUESTED, RESTRICTED, NOT_APPLICABLE, UNKNOWN }

data class PermissionEntry(
    val category: String,
    val permission: String,
    val title: String,
    val why: String,
    val feature: String,
    val accessType: PermissionAccessType,
    val state: PermissionGrantState,
    val actionLabel: String,
    val settingsAction: ((Context) -> Unit)? = null,
    val runtimePermissions: List<String> = emptyList(),
    val notes: String = ""
)

object PermissionCenterCatalog {
    fun entries(context: Context): List<PermissionEntry> {
        val snap = PermissionDashboardHelper.snapshot(context)
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (snap.notificationsGranted) PermissionGrantState.GRANTED else PermissionGrantState.DENIED
        } else PermissionGrantState.NOT_APPLICABLE

        return listOf(
            PermissionEntry(
                category = "1. Microphone & Voice",
                permission = Manifest.permission.RECORD_AUDIO,
                title = "Microphone",
                why = "Speech recognition, voice commands and wake-word listening.",
                feature = "Voice Assistant / Background Wake Word",
                accessType = PermissionAccessType.RUNTIME,
                state = if (snap.microphoneGranted) PermissionGrantState.GRANTED else PermissionGrantState.DENIED,
                actionLabel = "Grant microphone",
                runtimePermissions = listOf(Manifest.permission.RECORD_AUDIO)
            ),
            PermissionEntry(
                category = "2. Background Voice & Wake Word",
                permission = "FOREGROUND_SERVICE_MICROPHONE / notification",
                title = "Background voice service",
                why = "Runs user-enabled foreground listening and shows persistent controls.",
                feature = "Wake word / background assistant",
                accessType = PermissionAccessType.RUNTIME,
                state = if (snap.microphoneGranted && notif != PermissionGrantState.DENIED) PermissionGrantState.GRANTED else PermissionGrantState.RESTRICTED,
                actionLabel = "Check permissions",
                runtimePermissions = listOf(Manifest.permission.RECORD_AUDIO),
                notes = "Android 14–16 may block background microphone FGS; OEM battery restrictions may stop service."
            ),
            PermissionEntry(
                category = "3. Camera & Vision",
                permission = Manifest.permission.CAMERA,
                title = "Camera",
                why = "CameraX preview, OCR/vision analysis and flashlight.",
                feature = "Vision / Camera / Flashlight",
                accessType = PermissionAccessType.RUNTIME,
                state = if (snap.cameraGranted) PermissionGrantState.GRANTED else PermissionGrantState.DENIED,
                actionLabel = "Grant camera",
                runtimePermissions = listOf(Manifest.permission.CAMERA)
            ),
            PermissionEntry(
                category = "4. Flashlight, Volume & Brightness",
                permission = Manifest.permission.WRITE_SETTINGS,
                title = "Modify system settings",
                why = "Brightness control may require special app access.",
                feature = "Brightness control",
                accessType = PermissionAccessType.SPECIAL_ACCESS,
                state = if (snap.writeSettingsGranted) PermissionGrantState.GRANTED else PermissionGrantState.DENIED,
                actionLabel = "Open write-settings",
                settingsAction = { PermissionDashboardHelper.openWriteSettings(it) },
                notes = "Flashlight uses camera permission; volume uses audio APIs."
            ),
            PermissionEntry(
                category = "5. Wi-Fi & Bluetooth Control",
                permission = "Android settings panels / nearby devices (if added)",
                title = "Wi-Fi/Bluetooth control",
                why = "Open supported settings panels; direct toggle is restricted by Android.",
                feature = "Wi-Fi/Bluetooth panel control",
                accessType = PermissionAccessType.APP_SETTING,
                state = PermissionGrantState.RESTRICTED,
                actionLabel = "Open settings",
                notes = "Direct enable/disable is not claimed for normal apps on modern Android."
            ),
            PermissionEntry(
                category = "6. Accessibility Interaction",
                permission = "Accessibility Service (user-enabled)",
                title = "Accessibility service",
                why = "User-approved UI actions like tap/scroll/type/read visible text where permitted.",
                feature = "App interaction automation",
                accessType = PermissionAccessType.SPECIAL_ACCESS,
                state = if (snap.accessibilityEnabled) PermissionGrantState.GRANTED else PermissionGrantState.DENIED,
                actionLabel = "Open accessibility settings",
                settingsAction = { PermissionDashboardHelper.openAccessibilitySettings(it) },
                notes = "Only explicit user-enabled actions; no silent credential capture."
            ),
            PermissionEntry(
                category = "7. Contacts & Phone Calls",
                permission = Manifest.permission.CALL_PHONE + " / " + Manifest.permission.READ_CONTACTS,
                title = "Phone calls & contacts",
                why = "Look up contacts and place calls only after explicit confirmation.",
                feature = "Contact lookup + call confirmation flow",
                accessType = PermissionAccessType.RUNTIME,
                state = if (snap.callPhoneGranted && snap.contactsGranted) PermissionGrantState.GRANTED else PermissionGrantState.DENIED,
                actionLabel = "Grant phone/contact permissions",
                runtimePermissions = listOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS),
                notes = "Calls/messages are never sent without explicit confirmation."
            ),
            PermissionEntry(
                category = "8. SMS & WhatsApp",
                permission = "SMS/WhatsApp intents",
                title = "SMS / WhatsApp",
                why = "Prepare/send flows use supported intents with explicit confirmation.",
                feature = "SMS / WhatsApp confirmation flows",
                accessType = PermissionAccessType.APP_SETTING,
                state = PermissionGrantState.RESTRICTED,
                actionLabel = "Open app settings",
                notes = "No READ_SMS/SMS-role claimed. No message sent without confirmation/supported workflow."
            ),
            PermissionEntry(
                category = "9. Email Integration",
                permission = "Email app intent / provider auth (not configured)",
                title = "Email",
                why = "Compose via supported email apps; provider auth only when configured securely.",
                feature = "Email compose (planned/limited)",
                accessType = PermissionAccessType.NOT_DECLARED,
                state = PermissionGrantState.NOT_REQUESTED,
                actionLabel = "Unavailable",
                notes = "No plaintext password storage. External provider credentials not configured."
            ),
            PermissionEntry(
                category = "10. Gallery & Photo Analysis",
                permission = "Photo Picker / scoped media access",
                title = "Gallery / photos",
                why = "User-selected image analysis via Android Photo Picker where implemented.",
                feature = "Photo Picker OCR (on-device)",
                accessType = PermissionAccessType.NOT_DECLARED,
                state = PermissionGrantState.NOT_REQUESTED,
                actionLabel = "Unavailable",
                notes = "Uses the Android Photo Picker for user-selected images; broad gallery access is not requested. Cloud image analysis requires explicit consent."
            ),
            PermissionEntry(
                category = "11. Maps & Navigation",
                permission = Manifest.permission.ACCESS_FINE_LOCATION,
                title = "Location / maps",
                why = "Current location and navigation require location permission when used.",
                feature = "Maps handoff",
                accessType = PermissionAccessType.RUNTIME,
                state = if (snap.locationGranted) PermissionGrantState.GRANTED else PermissionGrantState.DENIED,
                actionLabel = "Grant location",
                runtimePermissions = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                notes = "Opens the maps app for a destination; JARVIS does not start navigation or invent your location. Current-location features need location permission."
            ),
            PermissionEntry(
                category = "12. Calendar & Weather",
                permission = "READ/WRITE_CALENDAR (not declared) / weather API",
                title = "Calendar & weather",
                why = "Calendar read/write and weather provider access when configured.",
                feature = "Calendar handoff / weather provider",
                accessType = PermissionAccessType.NOT_DECLARED,
                state = PermissionGrantState.NOT_REQUESTED,
                actionLabel = "Unavailable",
                notes = "Calendar opens the system form only after confirmation; JARVIS does not save events. Weather requires a configured provider/API key and network, and reports no data when unconfigured."
            ),
            PermissionEntry(
                category = "13. Intelligent Task Automation",
                permission = "Uses existing granted permissions/confirmations",
                title = "Automation execution",
                why = "Multi-step actions require permission-aware execution and confirmations.",
                feature = "Skills/Automation/Action Ledger",
                accessType = PermissionAccessType.APP_SETTING,
                state = PermissionGrantState.RESTRICTED,
                actionLabel = "Review permissions",
                notes = "Task runner is wired to the automation dashboard with progress, pause/resume/cancel; sensitive actions require confirmation and audit logging."
            ),
            PermissionEntry(
                category = "14. Permission & Privacy Dashboard",
                permission = "POST_NOTIFICATIONS / settings access",
                title = "Notifications & privacy controls",
                why = "Shows status, privacy controls, and opens Android settings.",
                feature = "Permission Center / Privacy Center",
                accessType = PermissionAccessType.RUNTIME,
                state = notif,
                actionLabel = "Grant notifications",
                runtimePermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList(),
                notes = "On Android <13 notifications are not a runtime permission."
            )
        )
    }
}
