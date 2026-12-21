package com.jarvisai.assistant.services

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.jarvisai.assistant.JarvisApplication
import com.jarvisai.assistant.R
import com.jarvisai.assistant.automation.ScreenCapturePolicy
import com.jarvisai.assistant.automation.ScreenCaptureState
import com.jarvisai.assistant.presentation.MainActivity

/**
 * Foreground service that captures the screen after the user approves the
 * Android MediaProjection consent dialog (S16.1).
 *
 * Privacy:
 * - Frames are analyzed on device with ML Kit OCR and then discarded.
 * - Only recognized text is published to [ScreenCaptureBus].
 * - Observation is skipped while the screen is marked protected (banking,
 *   password/OTP) by the accessibility layer.
 * - The projection is released immediately on stop or system revocation.
 */
class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var recognizer: TextRecognizer? = null
    private val workerThread = HandlerThread("jarvis-screen-capture").apply { start() }
    private val workerHandler = Handler(workerThread.looper)
    private var lastOcrAt = 0L
    private var foregroundStarted = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            com.jarvisai.assistant.services.LifecycleDiagnostics.record(
                "ScreenCaptureService", "MediaProjection revoked by system/user", isError = true
            )
            ScreenCaptureBus.setState(ScreenCaptureState.STOPPED)
            releaseCapture()
            stopSelfSafely()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        com.jarvisai.assistant.services.LifecycleDiagnostics.record(
            "ScreenCaptureService", "onStartCommand ${intent?.action ?: "null"}"
        )
        when (intent?.action) {
            ACTION_START -> {
                startForegroundSafely()
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val data = intent.getParcelableExtra<Intent>(EXTRA_DATA)
                if (resultCode != Activity.RESULT_OK || data == null) {
                    ScreenCaptureBus.setError("Screen capture consent was not granted.")
                    ScreenCaptureBus.setState(ScreenCaptureState.IDLE)
                    stopSelfSafely()
                    return START_NOT_STICKY
                }
                startCapture(resultCode, data)
            }
            ACTION_PAUSE -> {
                ScreenCaptureBus.setState(ScreenCapturePolicy.onPause(ScreenCaptureBus.state.value))
            }
            ACTION_RESUME -> {
                ScreenCaptureBus.setState(
                    ScreenCapturePolicy.onResume(ScreenCaptureBus.state.value, ScreenCaptureBus.protectedScreen.value)
                )
            }
            ACTION_STOP -> {
                releaseCapture()
                ScreenCaptureBus.setState(ScreenCaptureState.STOPPED)
                stopSelfSafely()
            }
            else -> stopSelfSafely()
        }
        return START_NOT_STICKY
    }

    private fun startCapture(resultCode: Int, data: Intent) {
        if (mediaProjection != null) return
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = runCatching { manager.getMediaProjection(resultCode, data) }.getOrNull()
        if (projection == null) {
            ScreenCaptureBus.setError("Could not start screen capture. Please approve the screen-capture dialog again.")
            ScreenCaptureBus.setState(ScreenCaptureState.IDLE)
            stopSelfSafely()
            return
        }
        projection.registerCallback(projectionCallback, workerHandler)
        mediaProjection = projection
        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

        val metrics = resources.displayMetrics
        val captureWidth = (metrics.widthPixels * CAPTURE_SCALE).toInt().coerceAtLeast(1)
        val captureHeight = (metrics.heightPixels * CAPTURE_SCALE).toInt().coerceAtLeast(1)
        val density = metrics.densityDpi

        val reader = ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        reader.setOnImageAvailableListener({ r ->
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                if (!ScreenCapturePolicy.canObserve(ScreenCaptureBus.state.value, ScreenCaptureBus.protectedScreen.value)) return@setOnImageAvailableListener
                val now = SystemClock.elapsedRealtime()
                if (now - lastOcrAt < OCR_MIN_INTERVAL_MS) return@setOnImageAvailableListener
                lastOcrAt = now
                val bitmap = imageToBitmap(image, captureWidth, captureHeight)
                runOcr(bitmap)
            } finally {
                image.close()
            }
        }, workerHandler)

        virtualDisplay = projection.createVirtualDisplay(
            "JarvisScreenCapture",
            captureWidth,
            captureHeight,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            workerHandler
        )
        ScreenCaptureBus.setState(ScreenCaptureState.CAPTURING)
    }

    private fun imageToBitmap(image: Image, width: Int, height: Int): Bitmap {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * width
        val paddedWidth = width + rowPadding / pixelStride
        val padded = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
        padded.copyPixelsFromBuffer(buffer)
        if (paddedWidth == width) return padded
        val cropped = Bitmap.createBitmap(padded, 0, 0, width, height)
        padded.recycle()
        return cropped
    }

    private fun runOcr(bitmap: Bitmap) {
        val client = recognizer
        if (client == null) {
            bitmap.recycle()
            return
        }
        client.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result -> ScreenCaptureBus.onRecognizedText(result.text) }
            .addOnCompleteListener { bitmap.recycle() }
    }

    private fun releaseCapture() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { recognizer?.close() }
        recognizer = null
        mediaProjection?.let {
            runCatching { it.unregisterCallback(projectionCallback) }
            runCatching { it.stop() }
        }
        mediaProjection = null
    }

    private fun startForegroundSafely() {
        if (foregroundStarted) return
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                } else {
                    0
                }
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        foregroundStarted = true
    }

    private fun buildNotification(): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val openIntent = PendingIntent.getActivity(
            this, 11, Intent(this, MainActivity::class.java), flags
        )
        val stopIntent = PendingIntent.getService(
            this, 12, Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP), flags
        )
        return NotificationCompat.Builder(this, JarvisApplication.CHANNEL_ORB)
            .setContentTitle("JARVIS screen observation active")
            .setContentText("You approved screen capture. Tap stop to end it immediately.")
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun stopSelfSafely() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        foregroundStarted = false
        stopSelf()
    }

    override fun onDestroy() {
        com.jarvisai.assistant.services.LifecycleDiagnostics.record("ScreenCaptureService", "onDestroy")
        releaseCapture()
        workerThread.quitSafely()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.jarvisai.assistant.action.START_SCREEN_CAPTURE"
        const val ACTION_STOP = "com.jarvisai.assistant.action.STOP_SCREEN_CAPTURE"
        const val ACTION_PAUSE = "com.jarvisai.assistant.action.PAUSE_SCREEN_CAPTURE"
        const val ACTION_RESUME = "com.jarvisai.assistant.action.RESUME_SCREEN_CAPTURE"
        const val EXTRA_RESULT_CODE = "screen_capture_result_code"
        const val EXTRA_DATA = "screen_capture_data"
        const val NOTIFICATION_ID = 4212
        private const val CAPTURE_SCALE = 0.75f
        private const val OCR_MIN_INTERVAL_MS = 2_000L
    }
}
