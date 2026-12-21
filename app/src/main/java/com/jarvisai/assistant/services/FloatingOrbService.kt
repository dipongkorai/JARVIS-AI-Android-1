package com.jarvisai.assistant.services

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.jarvisai.assistant.JarvisApplication
import com.jarvisai.assistant.R
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.presentation.MainActivity
import com.jarvisai.assistant.automation.ScreenAgentBus
import com.jarvisai.assistant.automation.ScreenAgentOrbMapper
import com.jarvisai.assistant.automation.ScreenAgentState
import com.jarvisai.assistant.automation.ScreenAgentStateInput
import com.jarvisai.assistant.automation.ScreenAgentStateReducer
import com.jarvisai.assistant.ui.components.OrbStateBus
import com.jarvisai.assistant.ui.components.OrbVisualState
import com.jarvisai.assistant.ui.components.JarvisReactorOrb
import com.jarvisai.assistant.ui.theme.JarvisTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import org.koin.android.ext.android.inject

/**
 * Floating holographic orb overlay. Uses TYPE_APPLICATION_OVERLAY with explicit user consent.
 * Visuals are the same Compose orb used inside the app, so Idle / Listening / Processing /
 * Speaking / Error / Stopped are identical in both places.
 */
class FloatingOrbService : Service(),
    androidx.lifecycle.LifecycleOwner,
    androidx.lifecycle.ViewModelStoreOwner,
    androidx.savedstate.SavedStateRegistryOwner {

    // A ComposeView hosted in a service window has no Activity to inherit these owners
    // from. Without them, composition attach throws
    // "IllegalStateException: ViewTreeLifecycleOwner not found" and the app crashes.
    private val overlayLifecycle = androidx.lifecycle.LifecycleRegistry(this)
    private val overlayViewModelStore = androidx.lifecycle.ViewModelStore()
    private val overlaySavedState = androidx.savedstate.SavedStateRegistryController.create(this)

    override val lifecycle: androidx.lifecycle.Lifecycle get() = overlayLifecycle
    override val viewModelStore: androidx.lifecycle.ViewModelStore get() = overlayViewModelStore
    override val savedStateRegistry: androidx.savedstate.SavedStateRegistry
        get() = overlaySavedState.savedStateRegistry

    private val settingsStore: AppSettingsStore by inject()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var windowManager: WindowManager
    private var orbView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var foregroundStarted = false
    private var startContractSatisfied = false
    private var doubleTapEnabled = false
    private var longPressEnabled = false

    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f
    private var moved = false
    private var longPressFired = false
    private var lastTapAt = 0L
    private var pendingTap: Runnable? = null
    private val expanded = MutableStateFlow(false)
    private val longPressRunnable = Runnable {
        if (!moved && Settings.canDrawOverlays(this) && longPressEnabled) {
            longPressFired = true
            stopService("Long-press hide by user")
        }
    }

    override fun onCreate() {
        LifecycleDiagnostics.record("FloatingOrbService", "onCreate")
        super.onCreate()
        overlaySavedState.performAttach()
        overlaySavedState.performRestore(null)
        overlayLifecycle.currentState = androidx.lifecycle.Lifecycle.State.CREATED
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        // Gesture settings are observed live so Settings changes apply without restarting the orb.
        serviceScope.launch {
            settingsStore.settingsFlow.collect { settings ->
                doubleTapEnabled = settings.orbDoubleTapEnabled
                longPressEnabled = settings.orbLongPressEnabled
                OrbStateBus.setLowPower(settings.lowPowerMode)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Each startForegroundService request must be answered by startForeground or a stop.
        startContractSatisfied = false
        when (intent?.action) {
            ACTION_STOP -> {
                stopService("Hidden by user")
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                pauseService()
                return START_NOT_STICKY
            }
            ACTION_RESUME -> {
                if (!overlayAllowed()) return START_NOT_STICKY
                resumeService()
                return START_STICKY
            }
            ACTION_RESTART -> {
                if (!overlayAllowed()) return START_NOT_STICKY
                restartOverlay()
                return START_STICKY
            }
            ACTION_TOGGLE_PANEL -> {
                expanded.value = !expanded.value
                refreshOrbUi()
                return START_STICKY
            }
        }

        if (!overlayAllowed()) return START_NOT_STICKY
        if (orbView != null) return START_STICKY

        promoteToForeground("Floating orb active")
        if (!attachOrbIfNeeded()) {
            demoteToNotification("Overlay could not be attached")
            return START_NOT_STICKY
        }
        ServiceStatusBus.updateOrb(ServiceCommand.START, "Floating orb visible")
        OrbStateBus.applyServiceState(OrbVisualState.IDLE)
        _isRunning.value = true
        return START_STICKY
    }

    private fun overlayAllowed(): Boolean {
        if (Settings.canDrawOverlays(this)) return true
        detachOrb()
        ServiceStatusBus.updateOrb(
            ServiceCommand.PERMISSION_MISSING,
            "Overlay permission required",
            "SYSTEM_ALERT_WINDOW was revoked or not granted"
        )
        OrbStateBus.applyServiceState(OrbVisualState.ERROR)
        demoteToNotification("Overlay permission required")
        _isRunning.value = false
        return false
    }

    private fun resumeService() {
        serviceScope.launch { settingsStore.setFloatingOrbEnabled(true) }
        if (!attachOrbIfNeeded()) return
        promoteToForeground("Floating orb active")
        ServiceStatusBus.updateOrb(ServiceCommand.RESUME, "Floating orb visible")
        OrbStateBus.applyServiceState(OrbVisualState.IDLE)
        _isRunning.value = true
    }

    /** Recreates the window without starting a second foreground service. */
    private fun restartOverlay() {
        detachOrb()
        if (!attachOrbIfNeeded()) return
        ServiceStatusBus.updateOrb(ServiceCommand.RESTART, "Restarting floating orb")
        promoteToForeground("Floating orb active")
        OrbStateBus.applyServiceState(OrbVisualState.IDLE)
        _isRunning.value = orbView != null
    }

    private fun pauseService() {
        detachOrb()
        serviceScope.launch { settingsStore.setFloatingOrbEnabled(false) }
        ServiceStatusBus.updateOrb(ServiceCommand.PAUSE, "Orb paused — overlay hidden")
        OrbStateBus.applyServiceState(OrbVisualState.STOPPED)
        demoteToNotification("Paused — overlay hidden")
    }

    private fun stopService(detail: String) {
        LifecycleDiagnostics.record("FloatingOrbService", "stopService: $detail")
        detachOrb()
        serviceScope.launch { settingsStore.setFloatingOrbEnabled(false) }
        ServiceStatusBus.updateOrb(ServiceCommand.STOP, detail)
        ServiceStatusBus.updateOrbRuntime(foregroundActive = false)
        OrbStateBus.applyServiceState(OrbVisualState.STOPPED)
        _isRunning.value = false
        cancelNotification()
        stopSelf()
    }

    private fun attachOrbIfNeeded(): Boolean {
        if (orbView != null) return true
        val widthPx = (220 * resources.displayMetrics.density).toInt()
        val params = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 36
            y = 320
        }

        val view = ComposeView(this).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            contentDescription = "JARVIS Floating Holographic Orb"
            elevation = 16f
            setContent {
                JarvisTheme {
                    val voiceState by OrbStateBus.state.collectAsState()
                    val lowPower by OrbStateBus.lowPower.collectAsState()
                    val waveform by OrbStateBus.waveform.collectAsState()
                    val captureState by ScreenCaptureBus.state.collectAsState()
                    val protectedScreen by ScreenCaptureBus.protectedScreen.collectAsState()
                    val taskProgress by ScreenAgentBus.task.collectAsState()
                    val taskRunning by ScreenAgentBus.running.collectAsState()
                    val transcript by FloatingOrbTranscriptStore.state.collectAsState()
                    val isExpanded by expanded.collectAsState()
                    val wakeStatus by ServiceStatusBus.wake.collectAsState()
                    val agentState = ScreenAgentStateReducer.reduce(
                        ScreenAgentStateInput(
                            captureState = captureState,
                            protectedScreen = protectedScreen,
                            task = taskProgress,
                            taskRunning = taskRunning,
                            hasError = taskProgress?.timedOut == true
                        )
                    )
                    val agentPresentation = ScreenAgentOrbMapper.map(agentState)
                    // Automation state is shown only when it is real and active;
                    // otherwise the voice/orb state stays authoritative.
                    val shownState = if (agentState == ScreenAgentState.IDLE) voiceState else agentPresentation.visual
                    androidx.compose.foundation.layout.Column(
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
                    ) {
                        JarvisReactorOrb(
                            size = 92.dp,
                            state = shownState,
                            lowPower = lowPower,
                            rmsLevel = waveform
                        )
                        val line = when {
                            isExpanded -> buildString {
                                append("State: ").append(shownState.name)
                                if (transcript.userText.isNotBlank()) append("\nYou: ").append(transcript.userText.take(180))
                                if (transcript.assistantText.isNotBlank()) append("\nJARVIS: ").append(transcript.assistantText.take(260))
                            }
                            transcript.assistantText.isNotBlank() -> "JARVIS: " + transcript.assistantText.take(90)
                            transcript.userText.isNotBlank() -> "You: " + transcript.userText.take(90)
                            else -> shownState.name
                        }
                        androidx.compose.material3.Surface(
                            color = androidx.compose.ui.graphics.Color(0xCC10131A),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
                        ) {
                            androidx.compose.foundation.layout.Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                androidx.compose.material3.Text(
                                    text = line,
                                    color = androidx.compose.ui.graphics.Color(0xFFE6F7FF),
                                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                                    maxLines = if (isExpanded) 10 else 3
                                )
                                if (isExpanded) {
                                    androidx.compose.foundation.layout.Row {
                                        androidx.compose.material3.TextButton(onClick = {
                                            val action = if (wakeStatus.state == AssistantServiceState.PAUSED)
                                                VoiceWakeWordService.ACTION_RESUME else VoiceWakeWordService.ACTION_PAUSE
                                            val intent = Intent(this@FloatingOrbService, VoiceWakeWordService::class.java).setAction(action)
                                            runCatching { androidx.core.content.ContextCompat.startForegroundService(this@FloatingOrbService, intent) }
                                        }) { androidx.compose.material3.Text(if (wakeStatus.state == AssistantServiceState.PAUSED) "Resume" else "Pause", color = androidx.compose.ui.graphics.Color(0xFF7FE7FF)) }
                                        androidx.compose.material3.TextButton(onClick = {
                                            val intent = Intent(this@FloatingOrbService, VoiceWakeWordService::class.java).setAction(VoiceWakeWordService.ACTION_STOP)
                                            runCatching { startService(intent) }
                                        }) { androidx.compose.material3.Text("Stop", color = androidx.compose.ui.graphics.Color(0xFFFF9A9A)) }
                                    }
                                    androidx.compose.foundation.layout.Row {
                                        androidx.compose.material3.TextButton(onClick = { openApp(EXTRA_OPEN_QUICK_ACTIONS to true) }) {
                                            androidx.compose.material3.Text("Open", color = androidx.compose.ui.graphics.Color(0xFFBFEFFF))
                                        }
                                        androidx.compose.material3.TextButton(onClick = {
                                            expanded.value = false
                                            refreshOrbUi()
                                        }) { androidx.compose.material3.Text("Close", color = androidx.compose.ui.graphics.Color(0xFFBFEFFF)) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Provide the owners the ComposeView needs before it is attached to the window.
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        overlayLifecycle.currentState = androidx.lifecycle.Lifecycle.State.RESUMED
        view.setOnTouchListener { _, event -> handleTouch(event, params) }
        runCatching { windowManager.addView(view, params) }
            .onFailure { err ->
                ServiceStatusBus.recordOrbError("Overlay attach failed: ${err.message?.take(80)}")
                ServiceStatusBus.updateOrb(
                    ServiceCommand.PERMISSION_MISSING,
                    "Overlay could not be attached",
                    err.message
                )
                return false
            }
        orbView = view
        layoutParams = params
        // Accessible label follows the real agent state (no invented transitions).
        serviceScope.launch {
            kotlinx.coroutines.flow.combine(
                ScreenCaptureBus.state,
                ScreenCaptureBus.protectedScreen,
                ScreenAgentBus.task,
                ScreenAgentBus.running
            ) { capture, protected, task, running ->
                ScreenAgentStateReducer.reduce(
                    ScreenAgentStateInput(
                        captureState = capture,
                        protectedScreen = protected,
                        task = task,
                        taskRunning = running,
                        hasError = task?.timedOut == true
                    )
                )
            }.collect { state ->
                val label = ScreenAgentOrbMapper.map(state).label
                orbView?.contentDescription = "JARVIS Floating Holographic Orb. $label"
            }
        }
        return true
    }

    private fun handleTouch(event: MotionEvent, params: WindowManager.LayoutParams): Boolean {
        val view = orbView ?: return false
        if (expanded.value) return false // let Compose controls receive touches when expanded
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                initialX = params.x
                initialY = params.y
                initialTouchX = event.rawX
                initialTouchY = event.rawY
                moved = false
                longPressFired = false
                handler.postDelayed(longPressRunnable, 550L)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - initialTouchX
                val dy = event.rawY - initialTouchY
                if (abs(dx) > 12 || abs(dy) > 12) moved = true
                params.x = initialX + dx.toInt()
                params.y = initialY + dy.toInt()
                runCatching { windowManager.updateViewLayout(view, params) }
                return true
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPressRunnable)
                if (moved || longPressFired) return true
                val now = SystemClock.uptimeMillis()
                val isDoubleTap = now - lastTapAt < 320L
                lastTapAt = now
                pendingTap?.let { handler.removeCallbacks(it) }

                if (isDoubleTap && doubleTapEnabled) {
                    lastTapAt = 0L
                    openApp(EXTRA_OPEN_VOICE to true)
                } else {
                    val tap = Runnable {
                        if (!overlayAllowed()) return@Runnable
                        expanded.value = !expanded.value
                        refreshOrbUi()
                    }
                    pendingTap = tap
                    handler.postDelayed(tap, 330L)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                pendingTap?.let { handler.removeCallbacks(it) }
                return true
            }
        }
        return false
    }

    private fun refreshOrbUi() {
        val view = orbView ?: return
        val params = layoutParams ?: return
        val density = resources.displayMetrics.density
        params.width = ((if (expanded.value) 300 else 220) * density).toInt()
        params.height = WindowManager.LayoutParams.WRAP_CONTENT
        params.flags = if (expanded.value) {
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }
        runCatching { windowManager.updateViewLayout(view, params) }
        promoteToForeground(ServiceStatusBus.orb.value.detail.ifBlank { "Floating orb visible" })
    }

    private fun openApp(extra: Pair<String, Boolean>) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(extra.first, extra.second)
        }
        runCatching { startActivity(intent) }
            .onFailure { ServiceStatusBus.recordOrbError("Could not open JARVIS: ${it.message?.take(60)}") }
    }

    private fun detachOrb() {
        pendingTap?.let { handler.removeCallbacks(it) }
        handler.removeCallbacks(longPressRunnable)
        if (orbView != null) LifecycleDiagnostics.record("FloatingOrbService", "orb view removed")
        orbView?.let { runCatching { windowManager.removeView(it) } }
        orbView = null
        layoutParams = null
    }

    private fun startForegroundOverlay(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun promoteToForeground(statusText: String) {
        val notification = buildNotification(statusText)
        if (foregroundStarted && startContractSatisfied) {
            try {
                NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
            } catch (_: SecurityException) {
                ServiceStatusBus.recordOrbError("Notification update blocked")
            }
            ServiceStatusBus.updateOrbRuntime(foregroundActive = true)
            return
        }
        startForegroundOverlay(notification)
        foregroundStarted = true
        startContractSatisfied = true
        ServiceStatusBus.updateOrbRuntime(foregroundActive = true)
    }

    private fun satisfyForegroundStartContract(statusText: String) {
        if (startContractSatisfied) return
        runCatching {
            startForegroundOverlay(buildNotification(statusText))
            startContractSatisfied = true
            foregroundStarted = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        ServiceStatusBus.updateOrbRuntime(foregroundActive = false)
    }

    private fun demoteToNotification(statusText: String) {
        val notification = buildNotification(statusText)
        if (!startContractSatisfied) {
            runCatching {
                startForegroundOverlay(notification)
                startContractSatisfied = true
                foregroundStarted = false
            }.onFailure { ServiceStatusBus.recordOrbError("Notification update failed") }
        }
        if (startContractSatisfied) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
        }
        foregroundStarted = false
        ServiceStatusBus.updateOrbRuntime(foregroundActive = false)
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            ServiceStatusBus.recordOrbError("Notification update blocked")
        }
    }

    private fun cancelNotification() {
        satisfyForegroundStartContract("Stopping floating orb")
        if (foregroundStarted) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            foregroundStarted = false
        }
        NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
        ServiceStatusBus.updateOrbRuntime(foregroundActive = false)
    }

    private fun buildNotification(statusText: String): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val openIntent = PendingIntent.getActivity(
            this,
            5,
            Intent(this, MainActivity::class.java).apply { putExtra(EXTRA_OPEN_QUICK_ACTIONS, true) },
            flags
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, FloatingOrbService::class.java).setAction(ACTION_STOP),
            flags
        )
        val pauseIntent = PendingIntent.getService(
            this,
            6,
            Intent(this, FloatingOrbService::class.java).setAction(ACTION_PAUSE),
            flags
        )
        val resumeIntent = PendingIntent.getForegroundService(
            this,
            7,
            Intent(this, FloatingOrbService::class.java).setAction(ACTION_RESUME),
            flags
        )
        val togglePanelIntent = PendingIntent.getService(
            this,
            8,
            Intent(this, FloatingOrbService::class.java).setAction(ACTION_TOGGLE_PANEL),
            flags
        )
        val stopVoiceIntent = PendingIntent.getService(
            this,
            9,
            Intent(this, VoiceWakeWordService::class.java).setAction(VoiceWakeWordService.ACTION_STOP),
            flags
        )
        val state = ServiceStatusBus.orb.value.state
        val transcript = FloatingOrbTranscriptStore.state.value
        val detail = buildString {
            append(statusText)
            if (transcript.userText.isNotBlank()) append("\nYou: ").append(transcript.userText.take(160))
            if (transcript.assistantText.isNotBlank()) append("\nJARVIS: ").append(transcript.assistantText.take(220))
        }
        return NotificationCompat.Builder(this, JarvisApplication.CHANNEL_ORB)
            .setContentTitle("JARVIS Orb · ${state.name.replace('_', ' ')}")
            .setContentText(statusText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, if (state == AssistantServiceState.PAUSED) "Resume" else "Pause",
                if (state == AssistantServiceState.PAUSED) resumeIntent else pauseIntent)
            .addAction(0, if (expanded.value) "Collapse" else "Expand", togglePanelIntent)
            .addAction(0, "Stop Voice", stopVoiceIntent)
            .addAction(0, "Hide Orb", stopIntent)
            .build()
    }

    override fun onDestroy() {
        LifecycleDiagnostics.record("FloatingOrbService", "onDestroy")
        detachOrb()
        if (ServiceStatusBus.orb.value.state != AssistantServiceState.STOPPED) {
            ServiceStatusBus.updateOrb(ServiceCommand.STOP, "Service destroyed")
        }
        OrbStateBus.applyServiceState(OrbVisualState.STOPPED)
        _isRunning.value = false
        cancelNotification()
        serviceScope.cancel()
        overlayLifecycle.currentState = androidx.lifecycle.Lifecycle.State.DESTROYED
        overlayViewModelStore.clear()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.jarvisai.assistant.action.START_ORB"
        const val ACTION_PAUSE = "com.jarvisai.assistant.action.PAUSE_ORB"
        const val ACTION_RESUME = "com.jarvisai.assistant.action.RESUME_ORB"
        const val ACTION_STOP = "com.jarvisai.assistant.action.STOP_ORB"
        const val ACTION_TOGGLE_PANEL = "com.jarvisai.assistant.action.TOGGLE_ORB_PANEL"
        const val ACTION_RESTART = "com.jarvisai.assistant.action.RESTART_ORB"
        const val EXTRA_OPEN_VOICE = "extra_open_voice"
        const val EXTRA_OPEN_QUICK_ACTIONS = "extra_open_quick_actions"
        private const val NOTIFICATION_ID = 2002

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }
}
