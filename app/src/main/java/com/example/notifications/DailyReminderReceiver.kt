package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.TrackerDatabase
import com.example.domain.CompoundingEngine
import com.example.domain.PlanConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DailyReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val isReminderTrigger = action == ReminderScheduler.ACTION_DAILY_REMINDER
        val isRescheduleEvent = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED

        if (!isReminderTrigger && !isRescheduleEvent) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val dao = TrackerDatabase.getInstance(appContext).trackerDao()
                val config = dao.getPlanOnce()?.toPlanConfig() ?: PlanConfig()
                if (!config.dailyReminderEnabled) {
                    ReminderScheduler.cancelReminder(appContext)
                    return@launch
                }

                if (isReminderTrigger) {
                    val entries = dao.getAllDayEntriesOnce().mapNotNull { it.toLoggedDayInput() }
                    val result = CompoundingEngine.calculate(
                        config = config,
                        loggedByDay = entries.associateBy { it.dayNumber }
                    )
                    ReminderScheduler.showReminderNotification(appContext, result, isTest = false)
                    ReminderScheduler.scheduleNextReminder(
                        context = appContext,
                        hour = config.reminderHour,
                        minute = config.reminderMinute,
                        forceNextDay = true
                    )
                } else {
                    ReminderScheduler.scheduleNextReminder(
                        context = appContext,
                        hour = config.reminderHour,
                        minute = config.reminderMinute,
                        forceNextDay = false
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
