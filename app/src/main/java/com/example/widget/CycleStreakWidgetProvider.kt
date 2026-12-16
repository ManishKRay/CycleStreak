package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.TrackerDatabase
import com.example.domain.CompoundingEngine
import com.example.domain.CurrencyFormatter
import com.example.domain.PlanConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Offline Android Home Screen Widget displaying live CycleStreak bankroll,
 * active cycle & remaining sessions, win streak, and next play/target figures.
 * Compatible across Android 7.0 (API 24) through Android 16 (API 36+).
 */
class CycleStreakWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (appWidgetIds.isEmpty()) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                updateWidgets(appContext, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        fun requestUpdate(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val component = ComponentName(appContext, CycleStreakWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                runCatching {
                    updateWidgets(appContext, manager, ids)
                }
            }
        }

        private suspend fun updateWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val dao = TrackerDatabase.getInstance(context).trackerDao()
            val config = dao.getPlanOnce()?.toPlanConfig() ?: PlanConfig()
            val logged = dao.getAllDayEntriesOnce()
                .mapNotNull { it.toLoggedDayInput() }
                .associateBy { it.dayNumber }
            val result = CompoundingEngine.calculate(config, logged)
            val cfg = result.config
            val summary = result.summary
            val sym = cfg.currencySymbol

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                1001,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val todayPart = if (cfg.completionDateEnabled && summary.sessionsCompletedToday > 0) {
                " · ${summary.sessionsCompletedToday} today"
            } else ""
            val subtitleText = "${summary.nextCycleDayLabel} · ${summary.sessionsRemaining} left$todayPart"
            val targetLabelText = if (summary.nextRecoveryAdd > 0.004) {
                "Target + Rec"
            } else {
                "Target (${CurrencyFormatter.formatPercent(cfg.dailyTargetPct)})"
            }
            val profitColor = if (summary.netProfit >= 0.0) {
                Color.parseColor("#00D084")
            } else {
                Color.parseColor("#FF5A5F")
            }

            appWidgetIds.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_cyclestreak).apply {
                    setTextViewText(R.id.widget_title, cfg.name)
                    setTextViewText(R.id.widget_subtitle, subtitleText)
                    setTextViewText(R.id.widget_streak, "${summary.currentWinStreak} Streak")
                    setTextViewText(
                        R.id.widget_balance,
                        CurrencyFormatter.format(summary.currentActualBalance, sym)
                    )
                    setTextViewText(
                        R.id.widget_profit_pct,
                        CurrencyFormatter.formatPercent(summary.netProfitPct, signed = true)
                    )
                    setTextColor(R.id.widget_profit_pct, profitColor)
                    setTextViewText(
                        R.id.widget_play_label,
                        "Play (${CurrencyFormatter.formatPercent(cfg.playBalancePct)})"
                    )
                    setTextViewText(
                        R.id.widget_play_value,
                        CurrencyFormatter.format(summary.nextPlayBalance, sym)
                    )
                    setTextViewText(R.id.widget_target_label, targetLabelText)
                    setTextViewText(
                        R.id.widget_target_value,
                        "+${CurrencyFormatter.format(summary.nextDailyTarget, sym)}"
                    )
                    val sessionTotal = summary.nextPlayBalance + summary.nextDailyTarget
                    setTextViewText(
                        R.id.widget_play_target_total,
                        "Play ${CurrencyFormatter.format(summary.nextPlayBalance, sym)} + Target ${CurrencyFormatter.format(summary.nextDailyTarget, sym)} = Total ${CurrencyFormatter.format(sessionTotal, sym)}"
                    )
                    setOnClickPendingIntent(R.id.widget_root, pendingIntent)
                }
                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }
    }
}
