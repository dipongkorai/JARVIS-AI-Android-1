package com.jarvisai.assistant.automation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.jarvisai.assistant.domain.AssistantIntent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AutomationOutcome(
    val success: Boolean,
    val message: String,
    val pendingConfirmation: PendingSensitiveAction? = null
)

sealed interface PendingSensitiveAction {
    data class Call(val target: String) : PendingSensitiveAction
    data class Sms(val recipient: String, val body: String) : PendingSensitiveAction
}

class PhoneAutomationManager(private val context: Context) {

    private val _flashlightOn = MutableStateFlow(false)
    val flashlightOn: StateFlow<Boolean> = _flashlightOn.asStateFlow()

    fun execute(intent: AssistantIntent): AutomationOutcome {
        return when (intent) {
            AssistantIntent.IncreaseVolume -> adjustVolume(AudioManager.ADJUST_RAISE, "Increased media volume.")
            AssistantIntent.DecreaseVolume -> adjustVolume(AudioManager.ADJUST_LOWER, "Decreased media volume.")
            AssistantIntent.MuteMedia -> adjustVolume(AudioManager.ADJUST_MUTE, "Muted media volume.")
            AssistantIntent.IncreaseBrightness -> adjustBrightness(delta = 45)
            AssistantIntent.DecreaseBrightness -> adjustBrightness(delta = -45)
            is AssistantIntent.Flashlight -> setFlashlight(intent.enabled)
            AssistantIntent.BatteryStatus -> readBatteryStatus()
            AssistantIntent.OpenWifiSettings -> openWifiPanel()
            AssistantIntent.OpenBluetoothSettings -> openBluetoothSettings()
            AssistantIntent.OpenYouTube -> launchPackageOrWeb("com.google.android.youtube", "https://www.youtube.com", "YouTube")
            is AssistantIntent.SearchYouTube -> searchYouTube(intent.query)
            AssistantIntent.MediaPlayPause -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Toggled media playback.")
            AssistantIntent.MediaNext -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Skipped to next track.")
            AssistantIntent.OpenInstagram -> launchPackageOrWeb("com.instagram.android", "https://www.instagram.com/reels/", "Instagram")
            AssistantIntent.TakeScreenshot -> triggerAccessibilityScreenshot()
            AssistantIntent.OpenPowerMenu -> triggerAccessibilityPowerMenu()
            is AssistantIntent.CallContactConfirm -> AutomationOutcome(
                success = true,
                message = "Confirmation required before placing a call to ${intent.target}.",
                pendingConfirmation = PendingSensitiveAction.Call(intent.target)
            )
            is AssistantIntent.SendSmsConfirm -> AutomationOutcome(
                success = true,
                message = "Confirmation required before composing SMS to ${intent.recipient}.",
                pendingConfirmation = PendingSensitiveAction.Sms(intent.recipient, intent.body)
            )
            is AssistantIntent.LaunchAppByName -> launchAppByLabel(intent.appName)
            else -> AutomationOutcome(false, "Action handled by UI screen.")
        }
    }

    fun getCurrentVolumePercent(): Int {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return (current * 100) / max
    }

    fun setVolumePercent(percent: Int): AutomationOutcome {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = ((percent.coerceIn(0, 100) / 100f) * max).toInt()
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
        return AutomationOutcome(true, "Media volume set to $percent%.")
    }

    private fun adjustVolume(direction: Int, msg: String): AutomationOutcome {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return AutomationOutcome(true, msg)
    }

    fun getCurrentBrightnessPercent(): Int {
        val raw = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)
        return (raw * 100) / 255
    }

    fun setBrightnessPercent(percent: Int): AutomationOutcome {
        if (!Settings.System.canWrite(context)) {
            openWriteSettingsPermission()
            return AutomationOutcome(false, "Allow 'Modify system settings' permission to adjust brightness.")
        }
        val clamped = ((percent.coerceIn(5, 100) / 100f) * 255).toInt()
        Settings.System.putInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, clamped)
        return AutomationOutcome(true, "Screen brightness set to $percent%.")
    }

    private fun adjustBrightness(delta: Int): AutomationOutcome {
        if (!Settings.System.canWrite(context)) {
            openWriteSettingsPermission()
            return AutomationOutcome(false, "Modify system settings permission is required to control brightness.")
        }
        val current = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        val next = (current + delta).coerceIn(10, 255)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, next)
        val pct = (next * 100) / 255
        return AutomationOutcome(true, "Screen brightness adjusted to $pct%.")
    }

    fun setFlashlight(enabled: Boolean): AutomationOutcome {
        return runCatching {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return AutomationOutcome(false, "No camera flash hardware found on this device.")

            cameraManager.setTorchMode(cameraId, enabled)
            _flashlightOn.value = enabled
            AutomationOutcome(true, if (enabled) "Flashlight turned ON." else "Flashlight turned OFF.")
        }.getOrElse { err ->
            AutomationOutcome(false, "Unable to toggle flashlight: ${err.message}")
        }
    }

    fun readBatteryStatus(): AutomationOutcome {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val tempC = tempTenths / 10f
        val stateLabel = if (charging) "Charging" else "Discharging"
        return AutomationOutcome(true, "Battery is at $pct% ($stateLabel, ${tempC}°C).")
    }

    private fun openWifiPanel(): AutomationOutcome {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return AutomationOutcome(true, "Opened Wi-Fi settings panel (Android prohibits silent background toggling).")
    }

    private fun openBluetoothSettings(): AutomationOutcome {
        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return AutomationOutcome(true, "Opened Bluetooth settings.")
    }

    private fun searchYouTube(query: String): AutomationOutcome {
        val cleanQuery = query.trim()
        val uri = Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(cleanQuery)}")
        val ytIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.google.android.youtube")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(ytIntent)
            AutomationOutcome(true, "Searching YouTube for \"$cleanQuery\".")
        }.getOrElse {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            AutomationOutcome(true, "Opened YouTube web search for \"$cleanQuery\".")
        }
    }

    private fun dispatchMediaKey(keyCode: Int, message: String): AutomationOutcome {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return AutomationOutcome(true, message)
    }

    private fun launchPackageOrWeb(pkg: String, fallbackUrl: String, label: String): AutomationOutcome {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl))
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        return AutomationOutcome(true, "Launched $label.")
    }

    private fun launchAppByLabel(appName: String): AutomationOutcome {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, 0)
        val match = apps.firstOrNull {
            it.loadLabel(pm).toString().contains(appName.trim(), ignoreCase = true)
        }
        if (match != null) {
            val pkg = match.activityInfo.packageName
            val launch = pm.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return AutomationOutcome(true, "Launched ${match.loadLabel(pm)}.")
            }
        }
        return AutomationOutcome(false, "Could not find an installed app matching \"$appName\".")
    }

    private fun triggerAccessibilityScreenshot(): AutomationOutcome {
        val service = JarvisAccessibilityService.instance
            ?: return AutomationOutcome(false, "Enable JARVIS Accessibility Service in Permissions to take screenshots.")
        val ok = service.takeSystemScreenshot()
        return AutomationOutcome(ok, if (ok) "Screenshot captured." else "Screenshot action failed on this Android version.")
    }

    private fun triggerAccessibilityPowerMenu(): AutomationOutcome {
        val service = JarvisAccessibilityService.instance
            ?: return AutomationOutcome(false, "Enable JARVIS Accessibility Service in Permissions to open the power menu.")
        val ok = service.openSystemPowerDialog()
        return AutomationOutcome(ok, if (ok) "Opened power dialog." else "Could not open power dialog.")
    }

    fun executeConfirmedCall(target: String): AutomationOutcome {
        val sanitized = target.filter { it.isDigit() || it == '+' }
        val hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        val action = if (hasCallPerm && sanitized.isNotEmpty()) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:${Uri.encode(sanitized.ifEmpty { target })}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return AutomationOutcome(true, if (action == Intent.ACTION_CALL) "Calling $target..." else "Opened dialer for $target.")
    }

    fun executeConfirmedSms(recipient: String, body: String): AutomationOutcome {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(recipient)}")).apply {
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return AutomationOutcome(true, "Opened messaging composer for $recipient with your message pre-filled.")
    }

    private fun openWriteSettingsPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
