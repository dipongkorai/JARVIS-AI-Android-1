package com.jarvisai.assistant.services

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.getSystemService

object BatteryOptimizationHelper {
    fun isIgnoringOptimizations(context: Context): Boolean {
        val manager = context.getSystemService<PowerManager>() ?: return false
        return manager.isIgnoringBatteryOptimizations(context.packageName)
    }

    /**
     * Opens the system battery-optimization list. We intentionally do not request
     * REQUEST_IGNORE_BATTERY_OPTIMIZATIONS directly; the user makes an informed choice.
     */
    fun openSettings(context: Context) {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
        }
    }
}
