package com.jarvisai.assistant.permissions

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import androidx.core.content.ContextCompat
import com.jarvisai.assistant.automation.JarvisAccessibilityService
import com.jarvisai.assistant.services.JarvisNotificationListenerService

enum class PermissionState {
    GRANTED,
    DENIED,
    REQUIRES_SETTINGS,
    RESTRICTED,
    NOT_REQUIRED,
    UNKNOWN
}

data class PermissionStatusSnapshot(
    val microphoneGranted: Boolean,
    val cameraGranted: Boolean,
    val notificationsGranted: Boolean,
    val callPhoneGranted: Boolean,
    val contactsGranted: Boolean,
    val overlayGranted: Boolean,
    val writeSettingsGranted: Boolean,
    val accessibilityEnabled: Boolean,
    val notificationListenerEnabled: Boolean,
    val locationGranted: Boolean,
    val calendarGranted: Boolean = false,
    val dndAccessGranted: Boolean = false,
    val exactAlarmGranted: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false,
    val microphoneState: PermissionState = if (microphoneGranted) PermissionState.GRANTED else PermissionState.DENIED,
    val cameraState: PermissionState = if (cameraGranted) PermissionState.GRANTED else PermissionState.DENIED,
    val notificationsState: PermissionState = if (notificationsGranted) PermissionState.GRANTED else PermissionState.DENIED,
    val overlayState: PermissionState = if (overlayGranted) PermissionState.GRANTED else PermissionState.REQUIRES_SETTINGS,
    val accessibilityState: PermissionState = if (accessibilityEnabled) PermissionState.GRANTED else PermissionState.REQUIRES_SETTINGS,
    val notificationListenerState: PermissionState = if (notificationListenerEnabled) PermissionState.GRANTED else PermissionState.REQUIRES_SETTINGS
)

object PermissionDashboardHelper {

    fun snapshot(context: Context): PermissionStatusSnapshot {
        val mic = hasPermission(context, Manifest.permission.RECORD_AUDIO)
        val cam = hasPermission(context, Manifest.permission.CAMERA)
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
        val call = hasPermission(context, Manifest.permission.CALL_PHONE)
        val contacts = hasPermission(context, Manifest.permission.READ_CONTACTS)
        val calendar = hasPermission(context, Manifest.permission.READ_CALENDAR)
        val overlay = Settings.canDrawOverlays(context)
        val writeSettings = Settings.System.canWrite(context)
        val accessibility = isAccessibilityEnabled(context)
        val notifListener = isNotificationListenerEnabled(context)
        val location = hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
            hasPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        val dnd = isDndAccessGranted(context)
        val exactAlarm = isExactAlarmGranted(context)
        val batteryIgnored = isIgnoringBatteryOptimizations(context)

        fun boolState(granted: Boolean, settingsBased: Boolean = false): PermissionState = when {
            granted -> PermissionState.GRANTED
            settingsBased -> PermissionState.REQUIRES_SETTINGS
            else -> PermissionState.DENIED
        }

        return PermissionStatusSnapshot(
            microphoneGranted = mic,
            cameraGranted = cam,
            notificationsGranted = notif,
            callPhoneGranted = call,
            contactsGranted = contacts,
            overlayGranted = overlay,
            writeSettingsGranted = writeSettings,
            accessibilityEnabled = accessibility,
            notificationListenerEnabled = notifListener,
            locationGranted = location,
            calendarGranted = calendar,
            dndAccessGranted = dnd,
            exactAlarmGranted = exactAlarm,
            batteryOptimizationIgnored = batteryIgnored,
            microphoneState = boolState(mic),
            cameraState = boolState(cam),
            notificationsState = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) PermissionState.NOT_REQUIRED else boolState(notif),
            overlayState = boolState(overlay, settingsBased = true),
            accessibilityState = boolState(accessibility, settingsBased = true),
            notificationListenerState = boolState(notifListener, settingsBased = true)
        )
    }

    private fun hasPermission(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun isAccessibilityEnabled(context: Context): Boolean {
        if (JarvisAccessibilityService.connected.value) return true
        val expected = ComponentName(context, JarvisAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expected, ignoreCase = true)) return true
        }
        return false
    }

    private fun isNotificationListenerEnabled(context: Context): Boolean {
        if (JarvisNotificationListenerService.connected.value) return true
        val expected = ComponentName(context, JarvisNotificationListenerService::class.java).flattenToString()
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        return flat.split(":").any { it.equals(expected, ignoreCase = true) }
    }

    fun openOverlaySettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun openWriteSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun openAccessibilitySettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun openNotificationListenerSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun openDndAccessSettings(context: Context) {
        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openBatteryOptimizationSettings(context: Context) {
        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun isDndAccessGranted(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return nm.isNotificationPolicyAccessGranted
    }

    private fun isExactAlarmGranted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return am.canScheduleExactAlarms()
    }

    private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }
}
