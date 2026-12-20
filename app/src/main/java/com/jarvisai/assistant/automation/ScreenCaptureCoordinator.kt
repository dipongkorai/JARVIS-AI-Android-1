package com.jarvisai.assistant.automation

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import androidx.core.content.ContextCompat
import com.jarvisai.assistant.services.ScreenCaptureBus
import com.jarvisai.assistant.services.ScreenCaptureService

/**
 * Entry points for the user-approved screen observation session (S16.1).
 * The consent dialog is always shown by Android itself; JARVIS never starts
 * capture without its result.
 */
object ScreenCaptureCoordinator {

    fun createConsentIntent(context: Context): Intent {
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        return manager.createScreenCaptureIntent()
    }

    fun start(context: Context, resultCode: Int, data: Intent) {
        val intent = Intent(context, ScreenCaptureService::class.java)
            .setAction(ScreenCaptureService.ACTION_START)
            .putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            .putExtra(ScreenCaptureService.EXTRA_DATA, data)
        ContextCompat.startForegroundService(context, intent)
    }

    fun pause(context: Context) {
        runCatching {
            context.startService(
                Intent(context, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_PAUSE)
            )
        }
    }

    fun resume(context: Context) {
        runCatching {
            context.startService(
                Intent(context, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_RESUME)
            )
        }
    }

    fun stop(context: Context) {
        val intent = Intent(context, ScreenCaptureService::class.java)
            .setAction(ScreenCaptureService.ACTION_STOP)
        runCatching { context.startService(intent) }
        ScreenCaptureBus.setState(ScreenCaptureState.STOPPED)
    }

    /** Keeps the privacy guard in sync with the foreground accessibility app. */
    fun updateProtection(snapshot: ScreenSnapshot?) {
        val protected = snapshot != null && SensitiveScreenPolicy.isProtected(snapshot)
        ScreenCaptureBus.setProtectedScreen(protected)
        if (protected) ScreenCaptureBus.setState(ScreenCaptureState.PAUSED)
    }
}
