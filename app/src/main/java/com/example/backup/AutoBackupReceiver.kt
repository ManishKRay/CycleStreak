package com.example.backup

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

class AutoBackupReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val isBackupTrigger = action == AutoBackupScheduler.ACTION_AUTO_BACKUP
        val isRescheduleEvent = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED

        if (!isBackupTrigger && !isRescheduleEvent) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val backupConfig = AutoBackupStore.load(appContext)
                if (!backupConfig.enabled) {
                    AutoBackupScheduler.cancelBackup(appContext)
                    return@launch
                }

                if (isBackupTrigger) {
                    val dao = TrackerDatabase.getInstance(appContext).trackerDao()
                    val planConfig = dao.getPlanOnce()?.toPlanConfig() ?: PlanConfig()
                    val entries = dao.getAllDayEntriesOnce().mapNotNull { it.toLoggedDayInput() }
                    val result = CompoundingEngine.calculate(
                        config = planConfig,
                        loggedByDay = entries.associateBy { it.dayNumber }
                    )
                    val backupRun = AutoBackupManager.performBackupNow(
                        context = appContext,
                        result = result,
                        config = backupConfig
                    )
                    backupRun.onSuccess { outcome ->
                        AutoBackupScheduler.showBackupNotification(appContext, outcome)
                    }
                    AutoBackupScheduler.scheduleNextBackup(
                        context = appContext,
                        config = AutoBackupStore.load(appContext),
                        forceNextOccurrence = true
                    )
                } else {
                    AutoBackupScheduler.scheduleNextBackup(
                        context = appContext,
                        config = backupConfig,
                        forceNextOccurrence = false
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
