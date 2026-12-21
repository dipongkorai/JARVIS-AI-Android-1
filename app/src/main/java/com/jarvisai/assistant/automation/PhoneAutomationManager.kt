package com.jarvisai.assistant.automation

import android.Manifest
import android.content.ActivityNotFoundException
import android.provider.AlarmClock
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
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.data.preferences.JarvisSettings
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.CallLaunchMode
import com.jarvisai.assistant.domain.DeviceActionDisposition
import com.jarvisai.assistant.domain.DeviceActionPolicy
import com.jarvisai.assistant.domain.activity.ActionLedger
import com.jarvisai.assistant.domain.activity.ActionLedgerPolicy
import com.jarvisai.assistant.domain.activity.LedgerEvent
import com.jarvisai.assistant.services.AlarmScheduler
import com.jarvisai.assistant.services.JarvisServiceController
import com.jarvisai.assistant.utils.VisionScannerHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar

data class ContactCandidate(val displayName: String, val number: String)

enum class DisambiguationActionKind { CALL, SMS, WHATSAPP_CALL, WHATSAPP_MESSAGE, EMAIL }

data class DisambiguationRequest(
    val actionKind: DisambiguationActionKind,
    val query: String,
    val candidates: List<ContactCandidate>,
    val messageBody: String = "",
    val subject: String = ""
)

data class AutomationOutcome(
    val success: Boolean,
    val message: String,
    val pendingConfirmation: PendingSensitiveAction? = null,
    val disambiguation: DisambiguationRequest? = null
)

/** One verified execution audit record. Success is only recorded from the real outcome. */
data class ActionAuditRecord(
    val actionId: String,
    val intentLabel: String,
    val success: Boolean,
    val message: String,
    val timestampMillis: Long,
    val requiresConfirmation: Boolean,
    val pendingConfirmation: Boolean
)

fun newConfirmationId(): String = java.util.UUID.randomUUID().toString()

sealed interface PendingSensitiveAction {
    val confirmationId: String
    data class Call(val target: String, override val confirmationId: String = newConfirmationId()) : PendingSensitiveAction
    data class Sms(val recipient: String, val body: String, override val confirmationId: String = newConfirmationId()) : PendingSensitiveAction
    data class WhatsAppVideoCall(val target: String, override val confirmationId: String = newConfirmationId()) : PendingSensitiveAction
    data class WhatsAppMessage(val target: String, val body: String, override val confirmationId: String = newConfirmationId()) : PendingSensitiveAction
    data class AccessibilityTap(val target: String, override val confirmationId: String = newConfirmationId()) : PendingSensitiveAction
    data class AccessibilityType(val textPreview: String, val text: String, override val confirmationId: String = newConfirmationId()) : PendingSensitiveAction
    data class AccessibilityLongPress(val target: String, override val confirmationId: String = newConfirmationId()) : PendingSensitiveAction
    data class Email(val to: String, val subject: String, val body: String, override val confirmationId: String = newConfirmationId()) : PendingSensitiveAction
    data class CalendarCreate(
        val title: String,
        val startMillis: Long? = null,
        val endMillis: Long? = null,
        val location: String = "",
        override val confirmationId: String = newConfirmationId()
    ) : PendingSensitiveAction
}

class PhoneAutomationManager(
    private val context: Context,
    private val settingsStore: AppSettingsStore,
    private val actionLedger: ActionLedger
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var lastSettings = JarvisSettings()
    @Volatile private var weatherProvider: WeatherProvider = UnconfiguredWeatherProvider()
    @Volatile private var locationProvider: LocationProvider = AndroidLocationProvider(context)

    fun attachEnvironmentProviders(weather: WeatherProvider, location: LocationProvider) {
        weatherProvider = weather
        locationProvider = location
    }

    private enum class ConfirmationState { PENDING, EXECUTING, CONSUMED, CANCELLED, REJECTED }
    private data class ConfirmationRecord(val action: PendingSensitiveAction, var state: ConfirmationState, val createdAtMs: Long)
    private val confirmations = LinkedHashMap<String, ConfirmationRecord>()
    private val confirmationLock = Any()
    private val confirmationTtlMs = 5 * 60 * 1000L

    private fun pruneConfirmationsLocked(now: Long = System.currentTimeMillis()) {
        val it = confirmations.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            val expired = now - entry.value.createdAtMs > confirmationTtlMs
            val terminal = entry.value.state == ConfirmationState.CONSUMED || entry.value.state == ConfirmationState.CANCELLED || entry.value.state == ConfirmationState.REJECTED
            if (expired && terminal) it.remove()
        }
        while (confirmations.size > 100) {
            val firstKey = confirmations.entries.firstOrNull()?.key ?: break
            confirmations.remove(firstKey)
        }
    }

    internal fun registerPendingConfirmation(action: PendingSensitiveAction, now: Long = System.currentTimeMillis()) {
        synchronized(confirmationLock) {
            pruneConfirmationsLocked(now)
            confirmations[action.confirmationId] = ConfirmationRecord(action, ConfirmationState.PENDING, now)
        }
    }

    private fun claimConfirmation(action: PendingSensitiveAction, now: Long = System.currentTimeMillis()): AutomationOutcome? {
        synchronized(confirmationLock) {
            pruneConfirmationsLocked(now)
            val record = confirmations[action.confirmationId]
                ?: return AutomationOutcome(false, "This confirmation request was not found or has expired.")
            if (record.action != action) {
                record.state = ConfirmationState.REJECTED
                return AutomationOutcome(false, "Confirmation payload mismatch. Action rejected for safety.")
            }
            if (now - record.createdAtMs > confirmationTtlMs) {
                record.state = ConfirmationState.REJECTED
                return AutomationOutcome(false, "This confirmation request expired. Please request the action again.")
            }
            return when (record.state) {
                ConfirmationState.PENDING -> {
                    record.state = ConfirmationState.EXECUTING
                    null
                }
                ConfirmationState.EXECUTING -> AutomationOutcome(false, "This action is already executing.")
                ConfirmationState.CONSUMED -> AutomationOutcome(false, "This confirmation was already used.")
                ConfirmationState.CANCELLED -> AutomationOutcome(false, "This confirmation was cancelled.")
                ConfirmationState.REJECTED -> AutomationOutcome(false, "This confirmation was rejected.")
            }
        }
    }

    private fun markConfirmationConsumed(id: String) {
        synchronized(confirmationLock) { confirmations[id]?.let { if (it.state == ConfirmationState.EXECUTING) it.state = ConfirmationState.CONSUMED } }
    }

    private fun markConfirmationFailed(id: String) {
        synchronized(confirmationLock) { confirmations[id]?.let { if (it.state == ConfirmationState.EXECUTING) it.state = ConfirmationState.REJECTED } }
    }

    private fun cancelConfirmation(id: String): Boolean {
        synchronized(confirmationLock) {
            val record = confirmations[id] ?: return false
            if (record.state == ConfirmationState.PENDING) {
                record.state = ConfirmationState.CANCELLED
                return true
            }
            return false
        }
    }

    init {
        scope.launch {
            settingsStore.settingsFlow.collect { lastSettings = it }
        }
    }

    private val _flashlightOn = MutableStateFlow(false)
    val flashlightOn: StateFlow<Boolean> = _flashlightOn.asStateFlow()

    private val _auditLog = MutableStateFlow<List<ActionAuditRecord>>(emptyList())
    val auditLog: StateFlow<List<ActionAuditRecord>> = _auditLog.asStateFlow()

    private fun recordAudit(intent: AssistantIntent, outcome: AutomationOutcome) {
        val label = intent.javaClass.simpleName ?: "UnknownAction"
        val record = ActionAuditRecord(
            actionId = label.lowercase(),
            intentLabel = label,
            success = outcome.success,
            message = outcome.message,
            timestampMillis = System.currentTimeMillis(),
            requiresConfirmation = DeviceActionPolicy.requiresConfirmation(intent),
            pendingConfirmation = outcome.pendingConfirmation != null
        )
        _auditLog.value = (_auditLog.value + record).takeLast(50)
        recordLedger(
            ActionLedgerPolicy.eventForIntent(
                intent = intent,
                success = outcome.success,
                pending = outcome.pendingConfirmation
            )
        )
    }

    /** Ledger failures are isolated and can never alter the real device action outcome. */
    private fun recordLedger(event: LedgerEvent) {
        runCatching { actionLedger.record(event) }
    }

    private fun recorded(event: LedgerEvent, outcome: AutomationOutcome): AutomationOutcome {
        recordLedger(event)
        return outcome
    }

    /** Records a pending sensitive request that arrived through an external UI intent. */
    fun recordSensitiveRequest(action: PendingSensitiveAction) {
        recordLedger(
            ActionLedgerPolicy.eventForIntent(
                intent = AssistantIntent.None,
                success = true,
                pending = action
            )
        )
    }

    /** Records one task-runner lifecycle event (progress/history) into the ledger. */
    fun recordTaskLifecycle(action: String, success: Boolean) {
        ActionLedgerPolicy.eventForTask(action, success)?.let { recordLedger(it) }
    }

    /** Records an explicit user cancellation of a pending sensitive action. */
    fun recordSensitiveCancellation(action: PendingSensitiveAction) {
        val cancelled = cancelConfirmation(action.confirmationId)
        if (cancelled) {
            recordLedger(ActionLedgerPolicy.eventForCancelledAction(action))
        }
    }

    fun execute(intent: AssistantIntent): AutomationOutcome {
        val outcome = when (intent) {
            AssistantIntent.IncreaseVolume -> adjustVolume(AudioManager.ADJUST_RAISE, "Increased media volume.")
            AssistantIntent.DecreaseVolume -> adjustVolume(AudioManager.ADJUST_LOWER, "Decreased media volume.")
            AssistantIntent.MuteMedia -> adjustVolume(AudioManager.ADJUST_MUTE, "Muted media volume.")
            is AssistantIntent.SetVolumePercent -> {
                val stream = when (intent.stream.lowercase()) {
                    "ring" -> VolumeStream.RING
                    "notification" -> VolumeStream.NOTIFICATION
                    "alarm" -> VolumeStream.ALARM
                    else -> VolumeStream.MEDIA
                }
                setVolumePercent(stream, intent.percent)
            }
            AssistantIntent.IncreaseBrightness -> adjustBrightness(delta = 45)
            AssistantIntent.DecreaseBrightness -> adjustBrightness(delta = -45)
            is AssistantIntent.SetBrightnessPercent -> setBrightnessPercent(intent.percent)
            is AssistantIntent.Flashlight -> setFlashlightCore(intent.enabled)
            AssistantIntent.BatteryStatus -> readBatteryStatusCore()
            AssistantIntent.ConnectivityStatus -> readConnectivityStatus()
            AssistantIntent.ReadNotifications -> readRecentNotifications()
            AssistantIntent.OpenWifiSettings -> openWifiPanel()
            AssistantIntent.OpenBluetoothSettings -> openBluetoothSettings()
            AssistantIntent.OpenYouTube -> {
                val outcome = launchPackageOrWeb("com.google.android.youtube", "https://www.youtube.com", "YouTube")
                keepBackgroundReady()
                if (lastSettings.backgroundCommandMode) {
                    outcome.copy(message = "YouTube opened. JARVIS will keep listening in the background.")
                } else {
                    outcome
                }
            }
            is AssistantIntent.SearchYouTube -> {
                val outcome = searchYouTube(intent.query)
                keepBackgroundReady()
                outcome
            }
            AssistantIntent.MediaPlayPause -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Toggled media playback.")
            AssistantIntent.MediaNext -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Skipped to next track.")
            AssistantIntent.OpenInstagram -> {
                val outcome = launchPackageOrWeb("com.instagram.android", "https://www.instagram.com/reels/", "Instagram")
                keepBackgroundReady()
                outcome
            }
            AssistantIntent.OpenInstagramReels -> {
                val outcome = openInstagramReels()
                keepBackgroundReady()
                outcome
            }
            AssistantIntent.EnableBackgroundMode -> enableBackgroundMode()
            AssistantIntent.DisableBackgroundMode -> disableBackgroundMode()
            is AssistantIntent.SetAlarm -> setAlarm(intent)
            is AssistantIntent.NavigateTo -> openMapsDestination(intent.destination, intent.startNavigation)
            is AssistantIntent.OpenCalendarCreate -> {
                val cleanTitle = intent.title.trim()
                val cleanLoc = intent.location.trim()
                val whenSuffix = intent.startMillis?.let { " at ${VisionScannerHelper.formatTimestamp(it)}" }.orEmpty()
                AutomationOutcome(
                    success = true,
                    message = "Confirmation required before opening calendar for event \"$cleanTitle\"$whenSuffix.",
                    pendingConfirmation = PendingSensitiveAction.CalendarCreate(
                        title = cleanTitle,
                        startMillis = intent.startMillis,
                        endMillis = intent.endMillis,
                        location = cleanLoc
                    )
                )
            }
            is AssistantIntent.WeatherQuery -> weatherStatus(intent.location)
            is AssistantIntent.WhatsAppVideoCallConfirm -> requestWhatsAppCallConfirmation(intent.target)
            is AssistantIntent.WhatsAppMessageConfirm -> requestWhatsAppMessageConfirmation(intent.target, intent.body)
            is AssistantIntent.EmailConfirm -> requestEmailConfirmation(intent.to, intent.subject, intent.body)
            AssistantIntent.TakeScreenshot -> triggerAccessibilityScreenshot()
            AssistantIntent.OpenPowerMenu -> triggerAccessibilityPowerMenu()
            AssistantIntent.AccessibilityScrollDown -> runAccessibilityAction { it.scroll(forward = true) }
            AssistantIntent.AccessibilityScrollUp -> runAccessibilityAction { it.scroll(forward = false) }
            AssistantIntent.AccessibilityBack -> runAccessibilityGlobal("Back action sent.") { it.navigateBack() }
            AssistantIntent.AccessibilityHome -> runAccessibilityGlobal("Home action sent.") { it.navigateHome() }
            AssistantIntent.AccessibilityReadScreen -> runAccessibilityAction { it.readVisibleText() }
            is AssistantIntent.AccessibilityTypeText -> requestAccessibilityTypeConfirmation(intent.text)
            is AssistantIntent.AccessibilityTapText -> requestAccessibilityTapConfirmation(intent.target)
            is AssistantIntent.AccessibilityFindText -> runAccessibilityAction { it.findByText(intent.query) }
            is AssistantIntent.AccessibilityLongPressText -> requestAccessibilityLongPressConfirmation(intent.target)
            is AssistantIntent.AccessibilitySwipe -> runAccessibilityAction { it.swipe(intent.direction) }
            is AssistantIntent.CallContactConfirm -> requestCallConfirmation(intent.target)
            is AssistantIntent.SendSmsConfirm -> requestSmsConfirmation(intent.recipient, intent.body)
            is AssistantIntent.LaunchAppByName -> launchAppByLabel(intent.appName)
            else -> when (DeviceActionPolicy.disposition(intent)) {
                DeviceActionDisposition.RUNS_IN_UI ->
                    AutomationOutcome(false, DeviceActionPolicy.nonExecutableReason(intent).orEmpty())
                DeviceActionDisposition.UNSUPPORTED ->
                    AutomationOutcome(false, DeviceActionPolicy.nonExecutableReason(intent).orEmpty())
                DeviceActionDisposition.REQUIRES_CONFIRMATION ->
                    AutomationOutcome(false, DeviceActionPolicy.nonExecutableReason(intent).orEmpty())
                DeviceActionDisposition.EXECUTE_DIRECTLY ->
                    AutomationOutcome(false, "Action is not available in this automation layer.")
            }
        }
        outcome.pendingConfirmation?.let { registerPendingConfirmation(it) }
        recordAudit(intent, outcome)
        return outcome
    }

    /** Suspend execution entry point supporting real async Weather + Location resolution (S15.6). */
    suspend fun executeSuspending(intent: AssistantIntent): AutomationOutcome {
        if (intent is AssistantIntent.WeatherQuery) {
            val outcome = executeWeatherQuery(intent.location)
            recordAudit(intent, outcome)
            return outcome
        }
        return execute(intent)
    }

    private suspend fun executeWeatherQuery(location: String): AutomationOutcome {
        val loc = location.trim()
        if (loc.isNotBlank()) {
            val res = weatherProvider.getWeather(loc)
            return AutomationOutcome(res.success, res.message)
        }
        val settings = runCatching { settingsStore.settingsFlow.first() }.getOrDefault(lastSettings)
        if (settings.weatherProviderMode == com.jarvisai.assistant.data.preferences.WeatherProviderMode.UNCONFIGURED) {
            val res = weatherProvider.getWeather("")
            return AutomationOutcome(res.success, res.message)
        }
        if (settings.weatherDefaultLocation.isNotBlank()) {
            val res = weatherProvider.getWeather(settings.weatherDefaultLocation)
            return AutomationOutcome(res.success, res.message)
        }
        return when (val locResult = locationProvider.getCurrentLocation()) {
            is LocationResult.Success -> {
                val res = weatherProvider.getWeatherByCoordinates(locResult.latitude, locResult.longitude)
                AutomationOutcome(res.success, res.message)
            }
            LocationResult.PermissionMissing -> AutomationOutcome(
                false,
                "Location permission is required to check local weather. Grant Location permission in Permission Center or ask \"weather in <city>\"."
            )
            LocationResult.ServicesDisabled -> AutomationOutcome(
                false,
                "Location services are turned off on your device. Enable Location or ask \"weather in <city>\"."
            )
            is LocationResult.Unavailable -> AutomationOutcome(
                false,
                "${locResult.reason} Try asking \"weather in <city>\"."
            )
        }
    }

    enum class VolumeStream(val streamType: Int, val label: String) {
        MEDIA(AudioManager.STREAM_MUSIC, "Media"),
        RING(AudioManager.STREAM_RING, "Ring"),
        NOTIFICATION(AudioManager.STREAM_NOTIFICATION, "Notification"),
        ALARM(AudioManager.STREAM_ALARM, "Alarm")
    }

    data class VolumeState(val stream: VolumeStream, val percent: Int, val max: Int, val current: Int)

    fun getVolumePercent(stream: VolumeStream = VolumeStream.MEDIA): Int {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val current = audio.getStreamVolume(stream.streamType)
        val max = audio.getStreamMaxVolume(stream.streamType).coerceAtLeast(1)
        return PhoneControlPolicy.streamLevelToPercent(current, max)
    }

    fun readVolumeStates(): List<VolumeState> {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return VolumeStream.values().map { stream ->
            val current = audio.getStreamVolume(stream.streamType)
            val max = audio.getStreamMaxVolume(stream.streamType).coerceAtLeast(1)
            VolumeState(stream, PhoneControlPolicy.streamLevelToPercent(current, max), max, current)
        }
    }

    fun getCurrentVolumePercent(): Int = getVolumePercent(VolumeStream.MEDIA)

    fun setVolumePercent(percent: Int): AutomationOutcome = setVolumePercent(VolumeStream.MEDIA, percent)

    fun setVolumePercent(stream: VolumeStream, percent: Int): AutomationOutcome {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = audio.getStreamMaxVolume(stream.streamType)
        val target = PhoneControlPolicy.percentToStreamLevel(percent, max)
        audio.setStreamVolume(stream.streamType, target, AudioManager.FLAG_SHOW_UI)
        val actual = getVolumePercent(stream)
        val outcome = AutomationOutcome(true, "${stream.label} volume set to $actual%.")
        return if (stream == VolumeStream.MEDIA) recorded(ActionLedgerPolicy.eventForVolumeSet(true), outcome) else outcome
    }

    private fun adjustVolume(direction: Int, msg: String): AutomationOutcome {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        val actual = getCurrentVolumePercent()
        return AutomationOutcome(true, "$msg ($actual%).")
    }

    data class BrightnessState(val percent: Int, val autoMode: Boolean, val canWriteSettings: Boolean)

    fun readBrightnessState(): BrightnessState {
        val raw = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)
        val mode = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
        }.getOrDefault(Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        return BrightnessState(
            percent = PhoneControlPolicy.brightnessRawToPercent(raw),
            autoMode = mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
            canWriteSettings = Settings.System.canWrite(context)
        )
    }

    fun getCurrentBrightnessPercent(): Int = readBrightnessState().percent

    fun setBrightnessPercent(percent: Int): AutomationOutcome {
        if (!Settings.System.canWrite(context)) {
            openWriteSettingsPermission()
            return recorded(
                ActionLedgerPolicy.eventForBrightnessSet(false),
                AutomationOutcome(false, "Allow 'Modify system settings' permission to adjust brightness.")
            )
        }
        val clamped = PhoneControlPolicy.brightnessPercentToRaw(percent)
        Settings.System.putInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, clamped)
        return recorded(
            ActionLedgerPolicy.eventForBrightnessSet(true),
            AutomationOutcome(true, "Screen brightness set to $percent%.")
        )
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
        val outcome = setFlashlightCore(enabled)
        return recorded(
            ActionLedgerPolicy.eventForFlashlight(enabled, outcome.success),
            outcome
        )
    }

    private fun setFlashlightCore(enabled: Boolean): AutomationOutcome {
        return runCatching {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return@runCatching AutomationOutcome(false, "No camera flash hardware found on this device.")

            cameraManager.setTorchMode(cameraId, enabled)
            _flashlightOn.value = enabled
            AutomationOutcome(true, if (enabled) "Flashlight turned ON." else "Flashlight turned OFF.")
        }.getOrElse { err ->
            AutomationOutcome(false, "Unable to toggle flashlight: ${err.message}")
        }
    }

    fun readBatteryStatus(): AutomationOutcome {
        val outcome = readBatteryStatusCore()
        return recorded(
            ActionLedgerPolicy.eventForBatteryCheck(outcome.success),
            outcome
        )
    }

    private fun readBatteryStatusCore(): AutomationOutcome {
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

    /**
     * Reads only what the authorized notification listener already captured.
     * It never asks Android for more access and reports the real blocker.
     */
    fun readRecentNotifications(): AutomationOutcome {
        if (!com.jarvisai.assistant.services.JarvisNotificationListenerService.connected.value) {
            return AutomationOutcome(
                false,
                "Notification access is not enabled. Grant Notification Access in Android settings to let JARVIS read notifications."
            )
        }
        val items = com.jarvisai.assistant.services.JarvisNotificationListenerService.recentNotifications.value
        if (items.isEmpty()) {
            return AutomationOutcome(false, "No notifications available right now.")
        }
        val spoken = items.take(5).joinToString(". ") { item ->
            val app = item.packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
            val body = item.title.ifBlank { item.text }.take(60)
            "$app: $body"
        }
        return AutomationOutcome(true, "You have ${items.size} recent notifications. $spoken")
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

    fun readConnectivityStatus(): AutomationOutcome {
        val wifiEnabled = runCatching {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
            wifi?.isWifiEnabled == true
        }.getOrDefault(false)
        val bluetoothEnabled = runCatching {
            val bt = context.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
            bt?.adapter?.isEnabled == true
        }.getOrDefault(false)
        val wifiLabel = if (wifiEnabled) "enabled" else "disabled/unavailable"
        val btLabel = if (bluetoothEnabled) "enabled" else "disabled/unavailable"
        return AutomationOutcome(true, "Wi-Fi is $wifiLabel. Bluetooth is $btLabel. Android may require Settings panels for changes.")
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
        val cleanName = appName.trim()
        if (cleanName.isBlank()) {
            return AutomationOutcome(false, "Tell me which app you want to open.")
        }

        return runCatching {
            val pm = context.packageManager
            val normalized = cleanName.lowercase().replace(Regex("""\s+"""), " ").trim()

            // Prefer deterministic system intents and package IDs for well-known apps.
            // This avoids launching a similarly named companion app just because it
            // happened to be first in PackageManager's launcher query result.
            val systemIntent = when (normalized) {
                "settings", "phone settings", "সেটিংস" -> Intent(Settings.ACTION_SETTINGS)
                "camera", "ক্যামেরা" -> Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                else -> null
            }
            if (systemIntent != null) {
                systemIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(systemIntent)
                return@runCatching AutomationOutcome(true, "Opened $cleanName.")
            }

            val packageCandidates = when (normalized) {
                "facebook" -> listOf("com.facebook.katana", "com.facebook.lite")
                "whatsapp" -> listOf("com.whatsapp", "com.whatsapp.w4b")
                "instagram" -> listOf("com.instagram.android")
                "youtube" -> listOf("com.google.android.youtube")
                "chrome", "google chrome" -> listOf("com.android.chrome")
                "gmail", "google mail" -> listOf("com.google.android.gm")
                "maps", "google maps" -> listOf("com.google.android.apps.maps")
                "messenger", "facebook messenger" -> listOf("com.facebook.orca")
                "telegram" -> listOf("org.telegram.messenger")
                else -> emptyList()
            }
            for (packageName in packageCandidates) {
                val launch = pm.getLaunchIntentForPackage(packageName) ?: continue
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return@runCatching AutomationOutcome(true, "Opened $cleanName.")
            }

            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = pm.queryIntentActivities(mainIntent, 0)
                .distinctBy { it.activityInfo.packageName }
                .mapNotNull { info ->
                    val label = runCatching { info.loadLabel(pm).toString() }.getOrNull()
                        ?: return@mapNotNull null
                    label to info.activityInfo.packageName
                }

            val exactMatches = apps.filter { it.first.equals(cleanName, ignoreCase = true) }
            val matches = if (exactMatches.isNotEmpty()) exactMatches else {
                apps.filter { it.first.contains(cleanName, ignoreCase = true) }
            }
            val selected = when {
                matches.size == 1 -> matches.single()
                matches.isEmpty() -> return@runCatching AutomationOutcome(
                    false,
                    "Could not find an installed app matching \"$cleanName\"."
                )
                else -> return@runCatching AutomationOutcome(
                    false,
                    "More than one installed app matches \"$cleanName\". Say the exact app name."
                )
            }
            val launch = pm.getLaunchIntentForPackage(selected.second)
                ?: return@runCatching AutomationOutcome(false, "The app \"${selected.first}\" has no launch activity.")
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
            AutomationOutcome(true, "Opened ${selected.first}.")
        }.getOrElse { error ->
            AutomationOutcome(false, "Could not open \"$cleanName\": ${error.message ?: "Android rejected the launch request."}")
        }
    }

    private fun triggerAccessibilityScreenshot(): AutomationOutcome {
        val service = JarvisAccessibilityService.instance
            ?: return AutomationOutcome(false, "Enable JARVIS Accessibility Service in Permissions to take screenshots.")
        val ok = service.takeSystemScreenshot()
        return AutomationOutcome(ok, if (ok) "Screenshot captured." else "Screenshot action failed on this Android version.")
    }


    private fun runAccessibilityAction(block: (JarvisAccessibilityService) -> com.jarvisai.assistant.automation.AccessibilityActionResult): AutomationOutcome {
        val service = JarvisAccessibilityService.instance
            ?: return AutomationOutcome(false, "Enable JARVIS Accessibility Service in Android settings to use this action.")
        val result = runCatching { block(service) }.getOrElse {
            return AutomationOutcome(false, "Accessibility action failed: ${it.message ?: "unknown error"}")
        }
        return AutomationOutcome(result.success, result.message)
    }

    private fun runAccessibilityGlobal(successMessage: String, block: (JarvisAccessibilityService) -> Boolean): AutomationOutcome {
        val service = JarvisAccessibilityService.instance
            ?: return AutomationOutcome(false, "Enable JARVIS Accessibility Service in Android settings to use this action.")
        val ok = runCatching { block(service) }.getOrDefault(false)
        return AutomationOutcome(ok, if (ok) successMessage else "Accessibility action failed.")
    }

    private fun isAmbiguousTapTarget(target: String): Boolean {
        val t = target.trim().lowercase()
        if (t.isBlank()) return true
        val blocked = listOf("to pay", "pay", "send", "delete", "buy", "purchase", "confirm payment", "submit payment", "install", "uninstall")
        return blocked.any { t == it || t.startsWith("$it ") || t.contains(" $it ") }
    }

    private fun requestAccessibilityTapConfirmation(target: String): AutomationOutcome {
        val clean = target.trim()
        if (isAmbiguousTapTarget(clean)) {
            return AutomationOutcome(false, "Tap target is ambiguous or safety-sensitive. Please specify the exact visible label to tap.")
        }
        val pending = PendingSensitiveAction.AccessibilityTap(clean)
        return AutomationOutcome(
            success = true,
            message = "Confirmation required before tapping \"$clean\".",
            pendingConfirmation = pending
        )
    }

    private fun requestAccessibilityTypeConfirmation(text: String): AutomationOutcome {
        val clean = text.trim()
        if (clean.isBlank()) return AutomationOutcome(false, "No text provided to type.")
        val lower = clean.lowercase()
        if (listOf("password", "otp", "passcode", "cvv", "card number").any { it in lower }) {
            return AutomationOutcome(false, "Blocked: cannot type sensitive credential/payment text.")
        }
        val preview = if (clean.length > 40) clean.take(40) + "…" else clean
        val pending = PendingSensitiveAction.AccessibilityType(preview, clean)
        return AutomationOutcome(
            success = true,
            message = "Confirmation required before typing into the focused field.",
            pendingConfirmation = pending
        )
    }

    fun executeConfirmedAccessibilityTap(target: String): AutomationOutcome {
        val clean = target.trim()
        if (isAmbiguousTapTarget(clean)) {
            return AutomationOutcome(false, "Tap target is ambiguous or safety-sensitive. Action cancelled.")
        }
        val outcome = runAccessibilityAction { it.tapByText(clean) }
        return recorded(ActionLedgerPolicy.eventForIntent(AssistantIntent.AccessibilityTapText(clean), outcome.success), outcome)
    }

    fun executeConfirmedAccessibilityType(text: String): AutomationOutcome {
        val clean = text.trim()
        if (clean.isBlank()) return AutomationOutcome(false, "No text provided to type.")
        val outcome = runAccessibilityAction { it.typeIntoFocusedField(clean) }
        return recorded(ActionLedgerPolicy.eventForIntent(AssistantIntent.AccessibilityTypeText(clean), outcome.success), outcome)
    }

    private fun requestAccessibilityLongPressConfirmation(target: String): AutomationOutcome {
        val clean = target.trim()
        if (isAmbiguousTapTarget(clean)) {
            return AutomationOutcome(false, "Long-press target is ambiguous or safety-sensitive. Please specify the exact visible label.")
        }
        val pending = PendingSensitiveAction.AccessibilityLongPress(clean)
        return AutomationOutcome(
            success = true,
            message = "Confirmation required before long-pressing \"$clean\".",
            pendingConfirmation = pending
        )
    }

    private fun requestSmsConfirmation(recipient: String, body: String): AutomationOutcome {
        val raw = recipient.trim()
        val cleanBody = body.trim()
        if (raw.isBlank()) return AutomationOutcome(false, "SMS recipient is required.")
        if (cleanBody.isBlank()) return AutomationOutcome(false, "SMS message is required.")
        val looksLikeNumber = raw.any { it.isDigit() }
        val resolved = if (looksLikeNumber) {
            ContactLookupResult.Exact(ContactMatch(raw, raw))
        } else {
            ContactResolver.lookupByName(context, raw)
        }
        return when (resolved) {
            is ContactLookupResult.Exact -> AutomationOutcome(
                success = true,
                message = "Confirmation required before opening SMS composer to ${resolved.match.displayName} (${resolved.match.number}).",
                pendingConfirmation = PendingSensitiveAction.Sms(resolved.match.number, cleanBody)
            )
            is ContactLookupResult.Ambiguous -> {
                val candidates = resolved.matches.map { ContactCandidate(it.displayName, it.number) }
                AutomationOutcome(
                    success = false,
                    message = "Multiple contacts matched \"$raw\". Select the correct number.",
                    disambiguation = DisambiguationRequest(DisambiguationActionKind.SMS, raw, candidates, messageBody = cleanBody)
                )
            }
            ContactLookupResult.PermissionMissing ->
                AutomationOutcome(false, "Contacts permission is required to look up \"$raw\". Grant Contacts permission or provide a phone number.")
            ContactLookupResult.NotFound ->
                AutomationOutcome(false, "No contact found for \"$raw\". Provide a phone number or grant/access contacts.")
            is ContactLookupResult.ProviderError ->
                AutomationOutcome(false, "Could not read contacts (${resolved.reason}). Provide a phone number directly.")
        }
    }

    private fun resolveContactTarget(rawInput: String): ContactLookupResult {
        val raw = rawInput.trim()
        val looksLikeNumber = raw.any { it.isDigit() }
        return if (looksLikeNumber) {
            ContactLookupResult.Exact(ContactMatch(raw, ContactResolver.normalizeNumber(raw).ifBlank { raw }))
        } else {
            ContactResolver.lookupByName(context, raw)
        }
    }

    private fun unresolvedContactFallback(raw: String): ContactMatch {
        val normalized = ContactResolver.normalizeNumber(raw)
        return ContactMatch(raw, normalized.ifBlank { raw })
    }

    private fun requestWhatsAppCallConfirmation(target: String): AutomationOutcome {
        val raw = target.trim()
        if (raw.isBlank()) return AutomationOutcome(false, "WhatsApp call target is required.")
        return when (val resolved = resolveContactTarget(raw)) {
            is ContactLookupResult.Exact -> AutomationOutcome(
                success = true,
                message = "Confirmation required before opening a WhatsApp video call to ${resolved.match.displayName.ifBlank { resolved.match.number }}.",
                pendingConfirmation = PendingSensitiveAction.WhatsAppVideoCall(resolved.match.number)
            )
            is ContactLookupResult.Ambiguous -> {
                val candidates = resolved.matches.map { ContactCandidate(it.displayName, it.number) }
                AutomationOutcome(
                    success = false,
                    message = "Multiple contacts matched \"$raw\". Select the correct number.",
                    disambiguation = DisambiguationRequest(DisambiguationActionKind.WHATSAPP_CALL, raw, candidates)
                )
            }
            ContactLookupResult.PermissionMissing, ContactLookupResult.NotFound -> {
                val fallback = unresolvedContactFallback(raw)
                AutomationOutcome(
                    success = true,
                    message = "Confirmation required before opening a WhatsApp video call to ${fallback.displayName}. Contact lookup unavailable/unmatched; confirm the exact target.",
                    pendingConfirmation = PendingSensitiveAction.WhatsAppVideoCall(fallback.number)
                )
            }
            is ContactLookupResult.ProviderError ->
                AutomationOutcome(false, "Could not look up WhatsApp contact (${resolved.reason}). Provide a phone number directly.")
        }
    }

    private fun requestWhatsAppMessageConfirmation(target: String, body: String): AutomationOutcome {
        val raw = target.trim()
        val cleanBody = body.trim()
        if (raw.isBlank()) return AutomationOutcome(false, "WhatsApp recipient is required.")
        if (cleanBody.isBlank()) return AutomationOutcome(false, "WhatsApp message is required.")
        return when (val resolved = resolveContactTarget(raw)) {
            is ContactLookupResult.Exact -> AutomationOutcome(
                success = true,
                message = "Confirmation required before opening WhatsApp for ${resolved.match.displayName.ifBlank { resolved.match.number }}.",
                pendingConfirmation = PendingSensitiveAction.WhatsAppMessage(resolved.match.number, cleanBody)
            )
            is ContactLookupResult.Ambiguous -> {
                val candidates = resolved.matches.map { ContactCandidate(it.displayName, it.number) }
                AutomationOutcome(
                    success = false,
                    message = "Multiple contacts matched \"$raw\". Select the correct number.",
                    disambiguation = DisambiguationRequest(DisambiguationActionKind.WHATSAPP_MESSAGE, raw, candidates, messageBody = cleanBody)
                )
            }
            ContactLookupResult.PermissionMissing, ContactLookupResult.NotFound -> {
                val fallback = unresolvedContactFallback(raw)
                AutomationOutcome(
                    success = true,
                    message = "Confirmation required before opening WhatsApp for ${fallback.displayName}. Contact lookup unavailable/unmatched; confirm the exact target.",
                    pendingConfirmation = PendingSensitiveAction.WhatsAppMessage(fallback.number, cleanBody)
                )
            }
            is ContactLookupResult.ProviderError ->
                AutomationOutcome(false, "Could not look up WhatsApp contact (${resolved.reason}). Provide a phone number directly.")
        }
    }

    private fun requestEmailConfirmation(to: String, subject: String, body: String): AutomationOutcome {
        val raw = to.trim()
        if (raw.isBlank()) return AutomationOutcome(false, "Email recipient is required.")
        if ("@" in raw) {
            if (raw.contains(" ") || raw.startsWith("@") || raw.endsWith("@") || !raw.substringAfter("@").contains(".")) {
                return AutomationOutcome(false, "Invalid email address. Please provide a valid recipient email.")
            }
            return AutomationOutcome(
                success = true,
                message = "Confirmation required before opening email composer to $raw.",
                pendingConfirmation = PendingSensitiveAction.Email(raw, subject.trim().take(200), body.trim().take(4000))
            )
        }
        return when (val resolved = ContactResolver.lookupEmailByName(context, raw)) {
            is ContactLookupResult.Exact -> AutomationOutcome(
                success = true,
                message = "Confirmation required before opening email composer to ${resolved.match.displayName} (${resolved.match.number}).",
                pendingConfirmation = PendingSensitiveAction.Email(resolved.match.number, subject.trim().take(200), body.trim().take(4000))
            )
            is ContactLookupResult.Ambiguous -> {
                val candidates = resolved.matches.map { ContactCandidate(it.displayName, it.number) }
                AutomationOutcome(
                    success = false,
                    message = "Multiple contacts matched \"$raw\". Select the correct email address.",
                    disambiguation = DisambiguationRequest(
                        actionKind = DisambiguationActionKind.EMAIL,
                        query = raw,
                        candidates = candidates,
                        messageBody = body.trim().take(4000),
                        subject = subject.trim().take(200)
                    )
                )
            }
            ContactLookupResult.PermissionMissing ->
                AutomationOutcome(false, "Contacts permission is required to look up email for \"$raw\". Grant Contacts permission or enter an email address.")
            ContactLookupResult.NotFound ->
                AutomationOutcome(false, "No email contact found for \"$raw\". Please provide an email address.")
            is ContactLookupResult.ProviderError ->
                AutomationOutcome(false, "Could not read email contacts (${resolved.reason}). Please enter an email address directly.")
        }
    }

    private fun requestCallConfirmation(target: String): AutomationOutcome {
        val raw = target.trim()
        if (raw.isBlank()) return AutomationOutcome(false, "No contact or number was provided.")
        val looksLikeNumber = raw.any { it.isDigit() }
        val resolved = if (looksLikeNumber) {
            ContactLookupResult.Exact(ContactMatch(raw, raw))
        } else {
            ContactResolver.lookupByName(context, raw)
        }
        return when (resolved) {
            is ContactLookupResult.Exact -> AutomationOutcome(
                success = true,
                message = "Confirmation required before placing a call to ${resolved.match.displayName} (${resolved.match.number}).",
                pendingConfirmation = PendingSensitiveAction.Call(resolved.match.number)
            )
            is ContactLookupResult.Ambiguous -> {
                val candidates = resolved.matches.map { ContactCandidate(it.displayName, it.number) }
                AutomationOutcome(
                    success = false,
                    message = "Multiple contacts matched \"$raw\". Select the correct number.",
                    disambiguation = DisambiguationRequest(DisambiguationActionKind.CALL, raw, candidates)
                )
            }
            ContactLookupResult.PermissionMissing ->
                AutomationOutcome(false, "Contacts permission is required to look up \"$raw\". Grant Contacts permission in Permission Center.")
            ContactLookupResult.NotFound ->
                AutomationOutcome(false, "No contact found for \"$raw\". Provide a phone number or grant/access contacts.")
            is ContactLookupResult.ProviderError ->
                AutomationOutcome(false, "Could not read contacts (${resolved.reason}). Provide a phone number directly.")
        }
    }

    fun executeConfirmedAccessibilityLongPress(target: String): AutomationOutcome {
        val clean = target.trim()
        if (isAmbiguousTapTarget(clean)) {
            return AutomationOutcome(false, "Long-press target is ambiguous or safety-sensitive. Action cancelled.")
        }
        val outcome = runAccessibilityAction { it.longPressByText(clean) }
        return recorded(ActionLedgerPolicy.eventForIntent(AssistantIntent.AccessibilityLongPressText(clean), outcome.success), outcome)
    }
    private fun triggerAccessibilityPowerMenu(): AutomationOutcome {
        val service = JarvisAccessibilityService.instance
            ?: return AutomationOutcome(false, "Enable JARVIS Accessibility Service in Permissions to open the power menu.")
        val ok = service.openSystemPowerDialog()
        return AutomationOutcome(ok, if (ok) "Opened power dialog." else "Could not open power dialog.")
    }

    fun createPendingActionFromDisambiguation(request: DisambiguationRequest, candidate: ContactCandidate): AutomationOutcome {
        val number = candidate.number.trim()
        if (number.isBlank()) return AutomationOutcome(false, "Selected contact has no phone number.")
        val pending = when (request.actionKind) {
            DisambiguationActionKind.CALL -> PendingSensitiveAction.Call(number)
            DisambiguationActionKind.SMS -> {
                val body = request.messageBody.trim()
                if (body.isBlank()) return AutomationOutcome(false, "SMS message is required.")
                PendingSensitiveAction.Sms(number, body)
            }
            DisambiguationActionKind.WHATSAPP_CALL -> PendingSensitiveAction.WhatsAppVideoCall(number)
            DisambiguationActionKind.WHATSAPP_MESSAGE -> {
                val body = request.messageBody.trim()
                if (body.isBlank()) return AutomationOutcome(false, "WhatsApp message is required.")
                PendingSensitiveAction.WhatsAppMessage(number, body)
            }
            DisambiguationActionKind.EMAIL -> {
                if (!number.contains("@")) return AutomationOutcome(false, "Selected contact has no valid email address.")
                PendingSensitiveAction.Email(number, request.subject.trim().take(200), request.messageBody.trim().take(4000))
            }
        }
        registerPendingConfirmation(pending)
        recordSensitiveRequest(pending)
        return AutomationOutcome(
            success = true,
            message = "Confirmation required for ${candidate.displayName.ifBlank { number }} (${number}).",
            pendingConfirmation = pending
        )
    }

    fun confirmPendingAction(action: PendingSensitiveAction, nowMillis: Long = System.currentTimeMillis()): AutomationOutcome {
        val claimError = claimConfirmation(action, nowMillis)
        if (claimError != null) return claimError
        val outcome = when (action) {
            is PendingSensitiveAction.Call -> executeConfirmedCall(action.target)
            is PendingSensitiveAction.Sms -> executeConfirmedSms(action.recipient, action.body)
            is PendingSensitiveAction.WhatsAppVideoCall -> executeConfirmedWhatsAppVideoCall(action.target)
            is PendingSensitiveAction.WhatsAppMessage -> executeConfirmedWhatsAppMessage(action.target, action.body)
            is PendingSensitiveAction.AccessibilityTap -> executeConfirmedAccessibilityTap(action.target)
            is PendingSensitiveAction.AccessibilityType -> executeConfirmedAccessibilityType(action.text)
            is PendingSensitiveAction.AccessibilityLongPress -> executeConfirmedAccessibilityLongPress(action.target)
            is PendingSensitiveAction.Email -> executeConfirmedEmail(action.to, action.subject, action.body)
            is PendingSensitiveAction.CalendarCreate -> executeConfirmedCalendarCreate(
                title = action.title,
                startMillis = action.startMillis,
                endMillis = action.endMillis,
                location = action.location
            )
        }
        if (outcome.success) markConfirmationConsumed(action.confirmationId) else markConfirmationFailed(action.confirmationId)
        return outcome
    }

    fun executeConfirmedCall(target: String): AutomationOutcome {
        val outcome = executeConfirmedCallCore(target)
        return recorded(
            ActionLedgerPolicy.eventForConfirmedAction(PendingSensitiveAction.Call(target), outcome.success),
            outcome
        )
    }

    private fun executeConfirmedCallCore(target: String): AutomationOutcome {
        val sanitized = DeviceActionPolicy.sanitizedPhoneTarget(target)
        val hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        val mode = DeviceActionPolicy.callLaunchMode(hasCallPerm, target)
        val action = if (mode == CallLaunchMode.DIRECT_CALL) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:${Uri.encode(sanitized.ifEmpty { target })}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) == null) {
            return AutomationOutcome(false, "No phone or dialer app is installed on this device.")
        }
        return try {
            context.startActivity(intent)
            AutomationOutcome(true, if (action == Intent.ACTION_CALL) "Calling $target..." else "Opened dialer for $target.")
        } catch (_: SecurityException) {
            AutomationOutcome(false, "Call permission was denied by the system. Grant Phone permission in Permission Center.")
        } catch (_: ActivityNotFoundException) {
            AutomationOutcome(false, "No phone or dialer app is installed on this device.")
        } catch (err: Exception) {
            AutomationOutcome(false, "Could not open the dialer or place the call: ${err.message ?: "unexpected error"}")
        }
    }

    fun executeConfirmedSms(recipient: String, body: String): AutomationOutcome {
        val outcome = executeConfirmedSmsCore(recipient, body)
        return recorded(
            ActionLedgerPolicy.eventForConfirmedAction(
                PendingSensitiveAction.Sms(recipient, body),
                outcome.success
            ),
            outcome
        )
    }

    private fun executeConfirmedSmsCore(recipient: String, body: String): AutomationOutcome {
        val cleanRecipient = recipient.trim()
        val cleanBody = body.trim().take(4000)
        if (cleanRecipient.isBlank()) return AutomationOutcome(false, "SMS recipient is required.")
        if (cleanBody.isBlank()) return AutomationOutcome(false, "SMS message is required.")
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(cleanRecipient)}")).apply {
            putExtra("sms_body", cleanBody)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) == null) {
            return AutomationOutcome(false, "No SMS messaging app is installed on this device.")
        }
        return try {
            context.startActivity(intent)
            AutomationOutcome(true, "Opened messaging composer for $cleanRecipient with your message pre-filled. JARVIS did not send it.")
        } catch (_: SecurityException) {
            AutomationOutcome(false, "Permission denied while opening the messaging app.")
        } catch (_: ActivityNotFoundException) {
            AutomationOutcome(false, "No SMS messaging app is installed on this device.")
        } catch (err: Exception) {
            AutomationOutcome(false, "Could not open a messaging composer: ${err.message ?: "unexpected error"}")
        }
    }

    fun executeConfirmedWhatsAppVideoCall(target: String): AutomationOutcome {
        val outcome = executeConfirmedWhatsAppVideoCallCore(target)
        return recorded(
            ActionLedgerPolicy.eventForConfirmedAction(
                PendingSensitiveAction.WhatsAppVideoCall(target),
                outcome.success
            ),
            outcome
        )
    }

    private fun installedWhatsAppPackage(): String? =
        listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg ->
            context.packageManager.getLaunchIntentForPackage(pkg) != null
        }

    private fun executeConfirmedWhatsAppVideoCallCore(target: String): AutomationOutcome {
        val pkg = installedWhatsAppPackage()
            ?: return AutomationOutcome(false, "WhatsApp is not installed on this device. Install WhatsApp to place a video call.")
        val digits = DeviceActionPolicy.sanitizedPhoneTarget(target)
        if (digits.replace("+", "").length >= 7) {
            val chatUri = Uri.parse("https://wa.me/${digits.trimStart('+')}")
            val appIntent = Intent(Intent.ACTION_VIEW, chatUri).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                context.startActivity(appIntent)
                AutomationOutcome(
                    true,
                    "WhatsApp chat with $digits is open. Tap the video-call button to start the call."
                )
            } catch (_: ActivityNotFoundException) {
                AutomationOutcome(false, "WhatsApp could not handle the chat link on this device.")
            } catch (_: SecurityException) {
                AutomationOutcome(false, "Permission denied while opening WhatsApp.")
            } catch (err: Exception) {
                AutomationOutcome(false, "Could not open WhatsApp: ${err.message ?: "unexpected error"}")
            }
        }

        val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: return AutomationOutcome(false, "WhatsApp is not installed. Install it to place a video call.")
        return try {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
            AutomationOutcome(true, "WhatsApp is open. Find \"$target\" and tap the video-call button.")
        } catch (_: ActivityNotFoundException) {
            AutomationOutcome(false, "WhatsApp is not available on this device.")
        } catch (_: SecurityException) {
            AutomationOutcome(false, "Permission denied while launching WhatsApp.")
        } catch (err: Exception) {
            AutomationOutcome(false, "Could not open WhatsApp: ${err.message ?: "unexpected error"}")
        }
    }

    /** Opens WhatsApp and fills a draft after the user has reviewed the exact recipient and text.
     * JARVIS deliberately leaves the final Send action to the user inside WhatsApp. */
    fun executeConfirmedCalendarCreate(
        title: String,
        startMillis: Long? = null,
        endMillis: Long? = null,
        location: String = ""
    ): AutomationOutcome {
        val clean = title.trim().take(120)
        if (clean.isBlank()) return AutomationOutcome(false, "Event title is required.")
        val outcome = openCalendarCreate(clean, startMillis, endMillis, location.trim().take(120))
        return recorded(
            ActionLedgerPolicy.eventForConfirmedAction(
                PendingSensitiveAction.CalendarCreate(clean, startMillis, endMillis, location.trim().take(120)),
                outcome.success
            ),
            outcome
        )
    }

    fun executeConfirmedEmail(to: String, subject: String, body: String): AutomationOutcome {
        val outcome = executeConfirmedEmailCore(to, subject, body)
        return recorded(
            ActionLedgerPolicy.eventForConfirmedAction(
                PendingSensitiveAction.Email(to, subject, body),
                outcome.success
            ),
            outcome
        )
    }

    private fun executeConfirmedEmailCore(to: String, subject: String, body: String): AutomationOutcome {
        val cleanTo = to.trim()
        val cleanSubject = subject.trim().take(200)
        val cleanBody = body.trim().take(4000)
        if (cleanTo.isBlank()) return AutomationOutcome(false, "Email recipient is required.")
        if (!cleanTo.contains("@") || cleanTo.contains(" ")) {
            return AutomationOutcome(false, "Invalid email address. Please provide a valid recipient email.")
        }
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:${Uri.encode(cleanTo)}")
            putExtra(Intent.EXTRA_EMAIL, arrayOf(cleanTo))
            putExtra(Intent.EXTRA_SUBJECT, cleanSubject)
            putExtra(Intent.EXTRA_TEXT, cleanBody)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) == null) {
            return AutomationOutcome(false, "No email app is installed on this device to compose an email.")
        }
        return try {
            context.startActivity(Intent.createChooser(intent, "Send email").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            AutomationOutcome(true, "Opened email composer for $cleanTo. Review and send from your email app (JARVIS did not send it).")
        } catch (_: ActivityNotFoundException) {
            AutomationOutcome(false, "No email app is installed on this device.")
        } catch (_: SecurityException) {
            AutomationOutcome(false, "Permission denied while opening your email app.")
        } catch (err: Exception) {
            AutomationOutcome(false, "Could not open an email app: ${err.message ?: "unexpected error"}")
        }
    }

    fun executeConfirmedWhatsAppMessage(target: String, body: String): AutomationOutcome {
        val outcome = executeConfirmedWhatsAppMessageCore(target, body)
        return recorded(
            ActionLedgerPolicy.eventForConfirmedAction(
                PendingSensitiveAction.WhatsAppMessage(target, body),
                outcome.success
            ),
            outcome
        )
    }

    private fun executeConfirmedWhatsAppMessageCore(target: String, body: String): AutomationOutcome {
        val cleanTarget = target.trim().take(100)
        val cleanBody = body.trim().take(4000)
        if (cleanTarget.isBlank() || cleanBody.isBlank()) {
            return AutomationOutcome(false, "A contact name and message are required.")
        }
        if (installedWhatsAppPackage() == null) {
            return AutomationOutcome(false, "WhatsApp or WhatsApp Business is not installed on this device.")
        }
        val service = JarvisAccessibilityService.instance
            ?: return AutomationOutcome(
                false,
                "Enable JARVIS Accessibility in Permissions to prepare a WhatsApp draft."
            )
        return service.openWhatsAppDraft(cleanTarget, cleanBody)
    }

    private fun keepBackgroundReady() {
        if (!lastSettings.backgroundCommandMode) return
        JarvisServiceController.resumeWake(context)
        if (lastSettings.floatingOrbEnabled) JarvisServiceController.resumeOrb(context)
    }

    private fun enableBackgroundMode(): AutomationOutcome {
        scope.launch {
            settingsStore.setBackgroundCommandMode(true)
            settingsStore.setWakeWordEnabled(true)
        }
        JarvisServiceController.startWake(context)
        if (lastSettings.floatingOrbEnabled) JarvisServiceController.resumeOrb(context)
        return AutomationOutcome(
            true,
            "Background command mode is on. I will keep listening for your commands."
        )
    }

    private fun disableBackgroundMode(): AutomationOutcome {
        scope.launch { settingsStore.setBackgroundCommandMode(false) }
        JarvisServiceController.stopWake(context)
        return AutomationOutcome(true, "Background command mode is off.")
    }

    private fun weatherStatus(location: String): AutomationOutcome {
        val loc = location.trim().take(120)
        return AutomationOutcome(
            success = false,
            message = if (loc.isBlank()) {
                "Weather provider is not configured. No weather data was fetched."
            } else {
                "Weather provider is not configured for \"$loc\". No weather data was fetched."
            }
        )
    }

    private fun openCalendarCreate(
        title: String,
        startMillis: Long? = null,
        endMillis: Long? = null,
        location: String = ""
    ): AutomationOutcome {
        val clean = title.trim().take(120)
        if (clean.isBlank()) return AutomationOutcome(false, "Event title is required.")
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = android.provider.CalendarContract.Events.CONTENT_URI
            putExtra(android.provider.CalendarContract.Events.TITLE, clean)
            if (startMillis != null) {
                putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
                putExtra(
                    android.provider.CalendarContract.EXTRA_EVENT_END_TIME,
                    endMillis ?: (startMillis + 60 * 60 * 1000L)
                )
            }
            if (location.isNotBlank()) {
                putExtra(android.provider.CalendarContract.Events.EVENT_LOCATION, location.take(120))
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) == null) {
            return AutomationOutcome(false, "No calendar app is installed on this device.")
        }
        return try {
            context.startActivity(intent)
            AutomationOutcome(true, "Opened calendar to create event \"$clean\". JARVIS did not create or save the event.")
        } catch (_: ActivityNotFoundException) {
            AutomationOutcome(false, "No calendar app is installed on this device.")
        } catch (_: SecurityException) {
            AutomationOutcome(false, "Permission denied while opening calendar app.")
        } catch (err: Exception) {
            AutomationOutcome(false, "Could not open calendar app: ${err.message ?: "unexpected error"}")
        }
    }

    private fun openMapsDestination(destination: String, startNavigation: Boolean = false): AutomationOutcome {
        val clean = destination.trim().take(200)
        if (clean.isBlank()) return AutomationOutcome(false, "Destination is required.")
        val primaryUri = if (startNavigation) {
            Uri.parse("google.navigation:q=${Uri.encode(clean)}")
        } else {
            Uri.parse("geo:0,0?q=${Uri.encode(clean)}")
        }
        val primaryIntent = Intent(Intent.ACTION_VIEW, primaryUri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        val fallbackUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(clean)}")
        val fallbackIntent = Intent(Intent.ACTION_VIEW, fallbackUri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        val chosen = when {
            primaryIntent.resolveActivity(context.packageManager) != null -> primaryIntent
            fallbackIntent.resolveActivity(context.packageManager) != null -> fallbackIntent
            else -> return AutomationOutcome(false, "No maps or browser app is installed on this device.")
        }
        return try {
            context.startActivity(chosen)
            val msg = if (startNavigation && chosen === primaryIntent) {
                "Opened turn-by-turn navigation preview for \"$clean\"."
            } else {
                "Opened maps for \"$clean\". JARVIS did not start navigation automatically."
            }
            AutomationOutcome(true, msg)
        } catch (_: ActivityNotFoundException) {
            AutomationOutcome(false, "No maps app is installed on this device.")
        } catch (_: SecurityException) {
            AutomationOutcome(false, "Permission denied while opening maps.")
        } catch (err: Exception) {
            AutomationOutcome(false, "Could not open a maps app: ${err.message ?: "unexpected error"}")
        }
    }

    private fun openInstagramReels(): AutomationOutcome {
        val deepLink = Intent(Intent.ACTION_VIEW, Uri.parse("instagram://reels")).apply {
            setPackage("com.instagram.android")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(deepLink)
            AutomationOutcome(true, "Opened Instagram Reels.")
        }.getOrElse {
            val launcher = context.packageManager.getLaunchIntentForPackage("com.instagram.android")
            if (launcher != null) {
                runCatching {
                    launcher.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launcher)
                    AutomationOutcome(true, "Instagram is open. Reels is available from the bottom bar.")
                }.getOrElse {
                    openReelsWebFallback()
                }
            } else {
                openReelsWebFallback()
            }
        }
    }

    private fun openReelsWebFallback(): AutomationOutcome = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/reels/"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        AutomationOutcome(true, "Opened Instagram Reels in your browser.")
    }.getOrElse { err ->
        AutomationOutcome(false, "Could not open Instagram Reels: ${err.message}")
    }

    private fun setAlarm(intent: AssistantIntent.SetAlarm): AutomationOutcome {
        val calendar = Calendar.getInstance().apply { timeInMillis = intent.triggerAtMillis }
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val minute = calendar.get(Calendar.MINUTE)
        val formatted = VisionScannerHelper.formatTimestamp(intent.triggerAtMillis)

        // Android's Clock intent sets a time but cannot carry a calendar date. Use it only for
        // time-only requests; dated commands go straight to the exact in-app alarm.
        if (!intent.hasExplicitDate) {
            val clockIntent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, intent.label.take(80))
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (clockIntent.resolveActivity(context.packageManager) != null) {
                return runCatching {
                    context.startActivity(clockIntent)
                    AutomationOutcome(true, "System Clock alarm set for $formatted.")
                }.getOrElse {
                    AlarmScheduler.schedule(context, intent.triggerAtMillis, intent.label)
                }
            }
        }
        return AlarmScheduler.schedule(context, intent.triggerAtMillis, intent.label)
    }

    private fun openWriteSettingsPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
