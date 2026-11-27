package com.jarvisai.assistant.services

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.jarvisai.assistant.JarvisApplication
import com.jarvisai.assistant.R
import com.jarvisai.assistant.automation.AutomationOutcome
import com.jarvisai.assistant.presentation.MainActivity

/**
 * In-app alarm fallback. Android's system Clock intent cannot carry a calendar date, so dated
 * Bengali commands are scheduled here with RTC_WAKEUP and surfaced as a notification.
 */
object AlarmScheduler {

    const val EXTRA_LABEL = "extra_jarvis_alarm_label"
    const val EXTRA_TRIGGER = "extra_jarvis_alarm_trigger"

    fun schedule(context: Context, triggerAtMillis: Long, label: String): AutomationOutcome {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_LABEL, label)
            putExtra(EXTRA_TRIGGER, triggerAtMillis)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pending = PendingIntent.getBroadcast(
            context,
            triggerAtMillis.toInt(),
            intent,
            flags
        )

        val exactAllowed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.canScheduleExactAlarms()
        } else {
            true
        }

        return runCatching {
            if (exactAllowed) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            }
            AutomationOutcome(
                success = true,
                message = if (exactAllowed) {
                    "JARVIS alarm scheduled for ${com.jarvisai.assistant.utils.VisionScannerHelper.formatTimestamp(triggerAtMillis)}."
                } else {
                    "JARVIS alarm scheduled (approximate time; allow exact alarms in system settings for precision)."
                }
            )
        }.getOrElse { err ->
            AutomationOutcome(false, "Could not schedule the alarm: ${err.message}")
        }
    }
}

/** Posts the alarm notification even when JARVIS is in the background. */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val label = intent.getStringExtra(AlarmScheduler.EXTRA_LABEL).orEmpty().ifBlank { "JARVIS alarm" }
        val trigger = intent.getLongExtra(AlarmScheduler.EXTRA_TRIGGER, System.currentTimeMillis())
        val open = PendingIntent.getActivity(
            context,
            trigger.toInt(),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, JarvisApplication.CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("JARVIS · Alarm")
            .setContentText(label)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_VIBRATE)
            .setSound(Settings.System.DEFAULT_ALARM_ALERT_URI)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(trigger.toInt(), notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS can be revoked; the exact alarm still fired silently.
        }
    }
}
