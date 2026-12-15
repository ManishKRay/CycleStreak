package com.example.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.CurrencyFormatter
import com.example.domain.PlanConfig
import com.example.domain.TrackerCalculationResult
import java.util.Calendar
import java.util.Locale

object ReminderScheduler {
    const val ACTION_DAILY_REMINDER = "com.example.cyclestreak.ACTION_DAILY_REMINDER"
    const val CHANNEL_ID_REMINDERS = "cyclestreak_daily_reminders"

    private const val REQUEST_CODE_DAILY_ALARM = 4201
    private const val NOTIFICATION_ID_DAILY = 4202
    private const val NOTIFICATION_ID_TEST = 4203

    fun formatTime12Hour(hour24: Int, minute: Int): String {
        val safeH = hour24.coerceIn(0, 23)
        val safeM = minute.coerceIn(0, 59)
        val amPm = if (safeH < 12) "AM" else "PM"
        val displayHour = when {
            safeH == 0 -> 12
            safeH > 12 -> safeH - 12
            else -> safeH
        }
        return String.format(Locale.US, "%d:%02d %s", displayHour, safeM, amPm)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID_REMINDERS,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notification_channel_desc)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }
    }

    fun syncSchedule(context: Context, config: PlanConfig) {
        if (config.dailyReminderEnabled) {
            scheduleNextReminder(context, config.reminderHour, config.reminderMinute)
        } else {
            cancelReminder(context)
        }
    }

    fun scheduleNextReminder(context: Context, hour: Int, minute: Int, forceNextDay: Boolean = false) {
        ensureNotificationChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildAlarmPendingIntent(context)

        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (forceNextDay || target.timeInMillis <= now.timeInMillis + 15_000L) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }

        // Play-policy-compliant inexact alarm that still wakes during Doze without special permissions
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            target.timeInMillis,
            pendingIntent
        )
    }

    fun cancelReminder(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarmManager.cancel(buildAlarmPendingIntent(context))
    }

    fun showReminderNotification(
        context: Context,
        result: TrackerCalculationResult,
        isTest: Boolean = false
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureNotificationChannel(context)

        val cfg = result.config
        val summary = result.summary
        val sym = cfg.currencySymbol

        // Skip automatic alerts if user already logged a session today or finished all days
        if (!isTest) {
            if (summary.nextDayNumber == null) return false
            if (summary.sessionsCompletedToday > 0) return false
        }

        val isStreakSaver = cfg.streakSaverEnabled && summary.currentWinStreak > 0
        val nextDayText = summary.nextDayNumber?.let { "Day $it (${summary.nextCycleDayLabel})" }
            ?: "Challenge Complete"

        val title = when {
            isStreakSaver -> "Protect your ${summary.currentWinStreak}-day win streak!"
            else -> "Time for $nextDayText · ${cfg.name}"
        }

        val body = when {
            summary.isTiltGuardrailTriggered ->
                "Tilt Guardrail active (${summary.bustedTodayCount} busts today). Review your plan and stay disciplined."
            isStreakSaver ->
                "$nextDayText is waiting. Bankroll ${CurrencyFormatter.format(summary.currentActualBalance, sym)} · Play ${CurrencyFormatter.format(summary.nextPlayBalance, sym)} · Target +${CurrencyFormatter.format(summary.nextDailyTarget, sym)}."
            else ->
                "Bankroll ${CurrencyFormatter.format(summary.currentActualBalance, sym)} · Next Play ${CurrencyFormatter.format(summary.nextPlayBalance, sym)} · Target +${CurrencyFormatter.format(summary.nextDailyTarget, sym)}."
        }

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            4209,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_bolt)
            .setContentTitle(if (isTest) "[Test] $title" else title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(
                if (isStreakSaver) NotificationCompat.PRIORITY_HIGH
                else NotificationCompat.PRIORITY_DEFAULT
            )
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(
                if (isTest) NOTIFICATION_ID_TEST else NOTIFICATION_ID_DAILY,
                notification
            )
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun buildAlarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, DailyReminderReceiver::class.java).apply {
            action = ACTION_DAILY_REMINDER
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_DAILY_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
