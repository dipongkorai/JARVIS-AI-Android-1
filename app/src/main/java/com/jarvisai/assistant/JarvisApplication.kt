package com.jarvisai.assistant

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.jarvisai.assistant.di.appModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class JarvisApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        com.jarvisai.assistant.services.LifecycleDiagnostics.record("Process", "process start (in-memory log reset)")
        startKoin {
            androidContext(this@JarvisApplication)
            modules(appModule)
        }
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channels = listOf(
                NotificationChannel(
                    CHANNEL_VOICE,
                    getString(R.string.voice_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ),
                NotificationChannel(
                    CHANNEL_ORB,
                    getString(R.string.orb_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ),
                NotificationChannel(
                    CHANNEL_REMINDERS,
                    getString(R.string.reminder_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
            manager.createNotificationChannels(channels)
        }
    }

    companion object {
        const val CHANNEL_VOICE = "jarvis_voice_channel"
        const val CHANNEL_ORB = "jarvis_orb_channel"
        const val CHANNEL_REMINDERS = "jarvis_reminders_channel"
    }
}
