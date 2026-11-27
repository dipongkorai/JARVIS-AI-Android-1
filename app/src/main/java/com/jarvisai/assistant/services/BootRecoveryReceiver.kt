package com.jarvisai.assistant.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Records that a reboot happened while opt-in recovery is enabled. Android 14+ forbids starting
 * microphone foreground services from BOOT_COMPLETED, so restoration is deliberately deferred to
 * the next user-initiated app launch in MainActivity. An explicit Force Stop still cannot be
 * overridden; the user must reopen JARVIS.
 */
class BootRecoveryReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != QUICKBOOT_ACTION) return

        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val settings = AppSettingsStore(context.applicationContext).settingsFlow.first()
                if (settings.resumeAfterBoot) {
                    AppSettingsStore(context.applicationContext).setBootRecoveryPending(true)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val QUICKBOOT_ACTION = "android.intent.action.QUICKBOOT_POWERON"
    }
}
