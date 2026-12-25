package com.example.backup

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.notifications.ReminderScheduler
import java.util.Calendar

object AutoBackupScheduler {
    const val ACTION_AUTO_BACKUP = "com.example.cyclestreak.ACTION_AUTO_BACKUP"

    private const val REQUEST_CODE_AUTO_BACKUP = 4301
    private const val NOTIFICATION_ID_BACKUP = 4302

    fun computeNextTriggerMillis(
        config: AutoBackupConfig,
        nowMillis: Long = System.currentTimeMillis(),
        forceNextOccurrence: Boolean = false
    ): Long {
        val safeHour = config.hour.coerceIn(0, 23)
        val safeMinute = config.minute.coerceIn(0, 59)
        val target = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, safeHour)
            set(Calendar.MINUTE, safeMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        when (config.frequency) {
            AutoBackupFrequency.DAILY -> {
                if (forceNextOccurrence || target.timeInMillis <= nowMillis + 15_000L) {
                    target.add(Calendar.DAY_OF_YEAR, 1)
                }
            }

            AutoBackupFrequency.WEEKLY -> {
                val desiredDay = config.dayOfWeek.takeIf { it in Calendar.SUNDAY..Calendar.SATURDAY }
                    ?: Calendar.SUNDAY
                target.set(Calendar.DAY_OF_WEEK, desiredDay)
                while (target.timeInMillis <= nowMillis + 15_000L) {
                    target.add(Calendar.WEEK_OF_YEAR, 1)
                }
                if (forceNextOccurrence && target.timeInMillis - nowMillis < 24 * 60 * 60 * 1000L) {
                    // Only jump a full week if the current occurrence just fired
                    if (target.get(Calendar.DAY_OF_YEAR) == Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.DAY_OF_YEAR)) {
                        target.add(Calendar.WEEK_OF_YEAR, 1)
                    }
                }
            }
        }
        return target.timeInMillis
    }

    fun formatScheduleSummary(config: AutoBackupConfig): String {
        val time = ReminderScheduler.formatTime12Hour(config.hour, config.minute)
        return when (config.frequency) {
            AutoBackupFrequency.DAILY -> "Daily at $time"
            AutoBackupFrequency.WEEKLY -> "Weekly (${AutoBackupConfig.weekdayShortLabel(config.dayOfWeek)}) at $time"
        }
    }

    fun syncSchedule(context: Context, config: AutoBackupConfig = AutoBackupStore.load(context)) {
        if (config.enabled) {
            scheduleNextBackup(context, config, forceNextOccurrence = false)
        } else {
            cancelBackup(context)
        }
    }

    fun scheduleNextBackup(
        context: Context,
        config: AutoBackupConfig,
        forceNextOccurrence: Boolean = false
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerAt = computeNextTriggerMillis(config, forceNextOccurrence = forceNextOccurrence)
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAt,
            buildAlarmPendingIntent(context)
        )
    }

    fun cancelBackup(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarmManager.cancel(buildAlarmPendingIntent(context))
    }

    fun showBackupNotification(context: Context, runResult: AutoBackupRunResult) {
        if (!ReminderScheduler.hasNotificationPermission(context)) return
        ReminderScheduler.ensureNotificationChannel(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            4309,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_bolt)
            .setContentTitle("Auto Backup Completed")
            .setContentText(runResult.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(runResult.message))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_BACKUP, notification)
        }
    }

    private fun buildAlarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, AutoBackupReceiver::class.java).apply {
            action = ACTION_AUTO_BACKUP
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_AUTO_BACKUP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
