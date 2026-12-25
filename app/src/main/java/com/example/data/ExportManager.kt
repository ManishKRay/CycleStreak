package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.domain.CurrencyFormatter
import com.example.domain.DateFormatter
import com.example.domain.DayOutcome
import com.example.domain.LoggedDayInput
import com.example.domain.PlanConfig
import com.example.domain.SessionMood
import com.example.domain.SessionTagPresets
import com.example.domain.TrackerCalculationResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ExportTarget {
    TRACKER_CSV,
    CYCLE_PLAN_CSV,
    FULL_REPORT_PDF
}

data class ImportedTrackerData(
    val planConfig: PlanConfig?,
    val entries: List<LoggedDayInput>
)

object ExportManager {

    fun suggestedFileName(target: ExportTarget): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return when (target) {
            ExportTarget.TRACKER_CSV -> "CycleStreak_365_Tracker_$stamp.csv"
            ExportTarget.CYCLE_PLAN_CSV -> "CycleStreak_Cycle_Plan_$stamp.csv"
            ExportTarget.FULL_REPORT_PDF -> "CycleStreak_Report_$stamp.pdf"
        }
    }

    fun mimeType(target: ExportTarget): String = when (target) {
        ExportTarget.TRACKER_CSV, ExportTarget.CYCLE_PLAN_CSV -> "text/csv"
        ExportTarget.FULL_REPORT_PDF -> "application/pdf"
    }

    private const val PDF_BACKUP_MARKER = "CYCLESTREAK_BACKUP_V1:"

    fun importCsvFromUri(
        context: Context,
        uri: Uri,
        fallbackConfig: PlanConfig
    ): Result<ImportedTrackerData> = importBackupFromUri(context, uri, fallbackConfig)

    fun importBackupFromUri(
        context: Context,
        uri: Uri,
        fallbackConfig: PlanConfig
    ): Result<ImportedTrackerData> = runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Unable to read the selected file.")
        parseBackupBytes(bytes, fallbackConfig).getOrThrow()
    }

    fun parseBackupBytes(
        bytes: ByteArray,
        fallbackConfig: PlanConfig = PlanConfig()
    ): Result<ImportedTrackerData> = runCatching {
        require(bytes.isNotEmpty()) { "The selected file is empty." }
        val isPdf = bytes.size >= 5 &&
            bytes[0] == '%'.code.toByte() &&
            bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[4] == '-'.code.toByte()
        if (isPdf) {
            val embeddedCsv = extractEmbeddedBackupFromPdf(bytes)
                ?: error("This PDF does not contain CycleStreak backup data. Export a PDF from CycleStreak or import a CSV file.")
            parseTrackerCsv(embeddedCsv, fallbackConfig).getOrThrow()
        } else {
            val text = bytes.toString(Charsets.UTF_8)
            parseTrackerCsv(text, fallbackConfig).getOrThrow()
        }
    }

    fun parseTrackerCsv(
        csvText: String,
        fallbackConfig: PlanConfig = PlanConfig()
    ): Result<ImportedTrackerData> = runCatching {
        val cleaned = csvText.removePrefix("\uFEFF")
        val lines = cleaned.lines().filter { it.isNotBlank() }
        require(lines.isNotEmpty()) { "The selected CSV file is empty." }

        var parsedStartBalance: Double? = null
        var parsedDailyPct: Double? = null
        var parsedPlayPct: Double? = null
        var parsedCycleDays: Int? = null
        var parsedStartDateMillis: Long? = null
        var parsedBustRecoveryEnabled: Boolean? = null
        var parsedBustRecoveryDays: Int? = null
        var parsedSymbol: String? = null
        var parsedPlanName: String? = null
        var maxDaySeen = 0

        var headerRowIndex = -1
        var dayCol = -1
        var outcomeCol = -1
        var noteCol = -1
        var moodCol = -1
        var tagsCol = -1
        var completedDateCol = -1

        val allRows = lines.map { parseCsvLine(it) }

        // Extract optional title and parameter rows above the main table header
        allRows.forEachIndexed { idx, cols ->
            val first = cols.firstOrNull()?.trim().orEmpty()
            val second = cols.getOrNull(1)?.trim().orEmpty()

            if (idx == 0 && first.isNotBlank() && !first.startsWith("Day", ignoreCase = true) && !first.startsWith("Cycle #", ignoreCase = true)) {
                val candidate = first.substringBefore("—").trim()
                if (candidate.length in 1..60) parsedPlanName = candidate
            }

            if (first.contains("Starting Balance", ignoreCase = true) || first.contains("Starting Bankroll", ignoreCase = true)) {
                detectCurrencySymbol(second)?.let { parsedSymbol = it }
                parseNumeric(second)?.let { if (it >= 0.01) parsedStartBalance = it }
            } else if (first.contains("Daily Target", ignoreCase = true)) {
                parseNumeric(second)?.let { if (it in 0.01..500.0) parsedDailyPct = it }
            } else if (first.contains("Play Balance", ignoreCase = true) || first.contains("Play Percentage", ignoreCase = true)) {
                parseNumeric(second)?.let { if (it in 0.01..100.0) parsedPlayPct = it }
            } else if (first.equals("Cycle Days", ignoreCase = true)) {
                parseNumeric(second)?.toInt()?.let { if (it in 1..365) parsedCycleDays = it }
            } else if (first.contains("Starting Date", ignoreCase = true)) {
                DateFormatter.parseDateMillis(second)?.let { parsedStartDateMillis = it }
            } else if (first.contains("Split Bust Recovery", ignoreCase = true)) {
                if (second.contains("Disabled", ignoreCase = true)) {
                    parsedBustRecoveryEnabled = false
                } else if (second.contains("Enabled", ignoreCase = true)) {
                    parsedBustRecoveryEnabled = true
                    parseNumeric(second)?.toInt()?.let { if (it in 2..30) parsedBustRecoveryDays = it }
                }
            }

            // Detect daily tracker table header
            if (headerRowIndex == -1 && cols.any { it.trim().equals("Day #", ignoreCase = true) || it.trim().equals("Day", ignoreCase = true) }) {
                val dIdx = cols.indexOfFirst { it.trim().equals("Day #", ignoreCase = true) || it.trim().equals("Day", ignoreCase = true) }
                val oIdx = cols.indexOfFirst { it.contains("Outcome", ignoreCase = true) || it.trim().equals("Result", ignoreCase = true) }
                if (dIdx >= 0 && oIdx >= 0) {
                    headerRowIndex = idx
                    dayCol = dIdx
                    outcomeCol = oIdx
                    noteCol = cols.indexOfFirst { it.trim().equals("Note", ignoreCase = true) || it.trim().equals("Notes", ignoreCase = true) }
                    moodCol = cols.indexOfFirst { it.trim().equals("Mood", ignoreCase = true) }
                    tagsCol = cols.indexOfFirst { it.trim().equals("Tags", ignoreCase = true) || it.trim().equals("Strategy Tags", ignoreCase = true) }
                    completedDateCol = cols.indexOfFirst { it.contains("Completed Date", ignoreCase = true) }
                }
            }
        }

        val entries = mutableListOf<LoggedDayInput>()
        if (headerRowIndex >= 0) {
            for (i in (headerRowIndex + 1) until allRows.size) {
                val cols = allRows[i]
                val dayNum = cols.getOrNull(dayCol)?.trim()?.removePrefix("#")?.toIntOrNull() ?: continue
                if (dayNum !in 1..1000) continue
                if (dayNum > maxDaySeen) maxDaySeen = dayNum
                val rawOutcome = cols.getOrNull(outcomeCol)?.trim().orEmpty()
                val outcome = DayOutcome.fromRaw(rawOutcome) ?: continue
                val note = if (noteCol >= 0) cols.getOrNull(noteCol)?.trim()?.takeIf { it.isNotEmpty() }?.take(200) else null
                val mood = if (moodCol >= 0) SessionMood.fromRaw(cols.getOrNull(moodCol)) else null
                val tags = if (tagsCol >= 0) SessionTagPresets.parseCsvTags(cols.getOrNull(tagsCol)) else emptyList()
                val completedMillis = if (completedDateCol >= 0) {
                    DateFormatter.parseDateMillis(cols.getOrNull(completedDateCol))
                } else null
                entries.add(
                    LoggedDayInput(
                        dayNumber = dayNum,
                        outcome = outcome,
                        note = note,
                        mood = mood,
                        tags = tags,
                        completedDateMillis = completedMillis
                    )
                )
            }
        }

        val hasAnyParam = parsedStartBalance != null || parsedDailyPct != null || parsedPlayPct != null ||
            parsedCycleDays != null || parsedStartDateMillis != null || parsedBustRecoveryEnabled != null
        require(hasAnyParam || entries.isNotEmpty()) {
            "Could not find valid CycleStreak parameters or Day # / Outcome columns in this CSV."
        }

        val planConfig = if (hasAnyParam) {
            fallbackConfig.copy(
                name = parsedPlanName ?: fallbackConfig.name,
                currencySymbol = parsedSymbol ?: fallbackConfig.currencySymbol,
                startingBalance = parsedStartBalance ?: fallbackConfig.startingBalance,
                dailyTargetPct = parsedDailyPct ?: fallbackConfig.dailyTargetPct,
                playBalancePct = parsedPlayPct ?: fallbackConfig.playBalancePct,
                cycleDays = parsedCycleDays ?: fallbackConfig.cycleDays,
                totalDays = if (maxDaySeen in 1..1000) maxDaySeen else fallbackConfig.totalDays,
                bustRecoveryEnabled = parsedBustRecoveryEnabled ?: fallbackConfig.bustRecoveryEnabled,
                bustRecoveryDays = parsedBustRecoveryDays ?: fallbackConfig.bustRecoveryDays,
                startDateMillis = parsedStartDateMillis ?: fallbackConfig.startDateMillis
            )
        } else null

        ImportedTrackerData(
            planConfig = planConfig,
            entries = entries.distinctBy { it.dayNumber }.sortedBy { it.dayNumber }
        )
    }

    private fun detectCurrencySymbol(raw: String): String? = when {
        raw.contains("₹") -> "₹"
        raw.contains("$") -> "$"
        raw.contains("€") -> "€"
        raw.contains("£") -> "£"
        else -> null
    }

    private fun parseNumeric(raw: String): Double? {
        val stripped = raw.replace(Regex("[^0-9.\\-]"), "")
        return stripped.toDoubleOrNull()
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString())
        return result
    }

    fun writeToUri(
        context: Context,
        uri: Uri,
        target: ExportTarget,
        result: TrackerCalculationResult
    ): Result<Unit> = runCatching {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            writePayload(out, target, result)
        } ?: error("Could not open selected file destination.")
    }

    fun generatePreviewPdfFile(
        context: Context,
        result: TrackerCalculationResult
    ): Result<File> = runCatching {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "CycleStreak_Preview_${System.currentTimeMillis()}.pdf")
        dir.listFiles { f -> f.name.startsWith("CycleStreak_Preview_") && f.name.endsWith(".pdf") }
            ?.forEach { old -> if (old.absolutePath != file.absolutePath) old.delete() }
        FileOutputStream(file).use { out ->
            writePayload(out, ExportTarget.FULL_REPORT_PDF, result)
        }
        file
    }

    fun createShareIntent(
        context: Context,
        target: ExportTarget,
        result: TrackerCalculationResult
    ): Result<Intent> = runCatching {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, suggestedFileName(target))
        FileOutputStream(file).use { out ->
            writePayload(out, target, result)
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        Intent(Intent.ACTION_SEND).apply {
            type = mimeType(target)
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "CycleStreak Export — ${result.config.name}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun writePayload(
        output: OutputStream,
        target: ExportTarget,
        result: TrackerCalculationResult
    ) {
        when (target) {
            ExportTarget.TRACKER_CSV -> {
                output.write(buildTrackerCsv(result).toByteArray(Charsets.UTF_8))
            }
            ExportTarget.CYCLE_PLAN_CSV -> {
                output.write(buildCyclePlanCsv(result).toByteArray(Charsets.UTF_8))
            }
            ExportTarget.FULL_REPORT_PDF -> {
                writeReportPdf(output, result)
            }
        }
    }

    fun buildTrackerCsv(result: TrackerCalculationResult): String {
        val cfg = result.config
        val s = result.summary
        val sym = cfg.currencySymbol
        val sb = StringBuilder()

        // UTF-8 BOM so Excel/Sheets renders ₹ symbol cleanly offline
        sb.append('\uFEFF')
        sb.appendLine(
            csvRow(
                "${cfg.name} — ${cfg.cycleDays}-Day Steady Plan & Live Actual Tracker (${cfg.totalDays} Days)"
            )
        )
        sb.appendLine(
            csvRow(
                "Parameters",
                "Value",
                "Current Actual Balance",
                "Current Cycle Target",
                "Next Play (${CurrencyFormatter.formatPercent(cfg.playBalancePct)})",
                "Next Target (${CurrencyFormatter.formatPercent(cfg.dailyTargetPct)})",
                "Remaining to Target",
                "Cycle Status",
                "Win Streak",
                "Best Streak"
            )
        )
        sb.appendLine(
            csvRow(
                "Starting Balance",
                CurrencyFormatter.format(cfg.startingBalance, sym),
                CurrencyFormatter.format(s.currentActualBalance, sym),
                CurrencyFormatter.format(s.currentCycleAchieveTarget, sym),
                CurrencyFormatter.format(s.nextPlayBalance, sym),
                CurrencyFormatter.format(s.nextDailyTarget, sym),
                CurrencyFormatter.format(s.remainingToCycleTarget, sym),
                if (s.cycleTargetAchieved) "Achieved" else "Pending",
                "${s.currentWinStreak} Win(s)",
                "${s.bestWinStreak}"
            )
        )
        sb.appendLine(
            csvRow(
                "Daily Target %",
                CurrencyFormatter.formatPercent(cfg.dailyTargetPct),
                "${s.winsCount} Win / ${s.bustedCount} Busted"
            )
        )
        sb.appendLine(
            csvRow(
                "Play Balance % (Risk)",
                CurrencyFormatter.formatPercent(cfg.playBalancePct)
            )
        )
        sb.appendLine(csvRow("Cycle Days", cfg.cycleDays.toString(), "Sessions Remaining: ${s.sessionsRemaining}"))
        sb.appendLine(csvRow("Starting Date", DateFormatter.formatIso(cfg.startDateMillis), "Finish Date: ${DateFormatter.formatIso(s.challengeEndDateMillis)}"))
        sb.appendLine(
            csvRow(
                "Split Bust Recovery",
                if (cfg.bustRecoveryEnabled) "Enabled (${cfg.bustRecoveryDays} Days)" else "Disabled"
            )
        )
        sb.appendLine()

        sb.appendLine(
            csvRow(
                "Day #",
                "Cycle Day",
                "Scheduled Date",
                "Cycle Base",
                "Steady Play (${CurrencyFormatter.formatPercent(cfg.playBalancePct)})",
                "Steady Target (${CurrencyFormatter.formatPercent(cfg.dailyTargetPct)})",
                "Day ${cfg.cycleDays} Extra Needed",
                "Cycle Achieve Target",
                "Outcome (Win/Busted)",
                "Completed Date",
                "Actual Play [Auto]",
                "Actual Target [Auto]",
                "Actual Balance [Auto]",
                "Gap to Achieve Target [Auto]",
                "Target Achieved [Auto]",
                "Win Streak [Auto]",
                "Mood",
                "Tags",
                "Note"
            )
        )

        result.dailyRows.forEach { row ->
            val outcomeStr = when (row.outcome) {
                DayOutcome.WIN -> "Win"
                DayOutcome.BUSTED -> "Busted"
                null -> ""
            }
            val gapStr = row.gapToAchieveTarget?.let { gap ->
                if (gap > 0.004) CurrencyFormatter.format(gap, sym, signed = true)
                else CurrencyFormatter.format(0.0, sym)
            } ?: ""
            val achievedStr = row.targetAchieved?.let { if (it) "Achieved" else "Pending" } ?: ""
            val completedDateStr = if (cfg.completionDateEnabled && row.completedDateMillis != null) {
                DateFormatter.formatIso(row.completedDateMillis)
            } else ""

            sb.appendLine(
                csvRow(
                    row.dayNumber.toString(),
                    row.cycleDayLabel,
                    DateFormatter.formatIso(row.scheduledDateMillis),
                    CurrencyFormatter.format(row.cycleBase, sym),
                    CurrencyFormatter.format(row.steadyPlay, sym),
                    CurrencyFormatter.format(row.steadyTarget, sym),
                    CurrencyFormatter.format(row.dayCatchUpExtra, sym),
                    CurrencyFormatter.format(row.cycleAchieveTarget, sym),
                    outcomeStr,
                    completedDateStr,
                    row.actualPlay?.let { CurrencyFormatter.format(it, sym) } ?: "",
                    row.actualTarget?.let { CurrencyFormatter.format(it, sym) } ?: "",
                    row.actualBalance?.let { CurrencyFormatter.format(it, sym) } ?: "",
                    gapStr,
                    achievedStr,
                    row.winStreak?.toString() ?: "",
                    row.mood?.label ?: "",
                    row.tags.joinToString(" | "),
                    row.note ?: ""
                )
            )
        }
        return sb.toString()
    }

    fun buildCyclePlanCsv(result: TrackerCalculationResult): String {
        val cfg = result.config
        val sym = cfg.currencySymbol
        val sb = StringBuilder()

        sb.append('\uFEFF')
        sb.appendLine(
            csvRow(
                "${cfg.cycleDays}-Day Cycle Compounding Plan (Steady ${CurrencyFormatter.formatPercent(cfg.dailyTargetPct)} + Day ${cfg.cycleDays} Extra Catch-Up)"
            )
        )
        sb.appendLine()
        sb.appendLine(
            csvRow(
                "Cycle # (${cfg.cycleDays} Days)",
                "Days Range",
                "Cycle Base Balance",
                "Steady Play (${CurrencyFormatter.formatPercent(cfg.playBalancePct)})",
                "Steady Daily Target (${CurrencyFormatter.formatPercent(cfg.dailyTargetPct)})",
                "Day ${cfg.cycleDays} Catch-Up Extra",
                "Day ${cfg.cycleDays} Total Target",
                "Cycle Achieve Target",
                "Logged Days",
                "Status"
            )
        )

        result.cyclePlanRows.forEach { cycle ->
            val status = when {
                cycle.isCycleAchieved -> "Achieved"
                cycle.loggedDaysInCycle > 0 -> "In Progress"
                else -> "Upcoming"
            }
            sb.appendLine(
                csvRow(
                    cycle.cycleNumber.toString(),
                    "D${cycle.startDay}-D${cycle.endDay}",
                    CurrencyFormatter.format(cycle.cycleBaseBalance, sym),
                    CurrencyFormatter.format(cycle.steadyPlay, sym),
                    CurrencyFormatter.format(cycle.steadyDailyTarget, sym),
                    CurrencyFormatter.format(cycle.catchUpExtra, sym),
                    CurrencyFormatter.format(cycle.finalDayTotalTarget, sym),
                    CurrencyFormatter.format(cycle.cycleAchieveTarget, sym),
                    "${cycle.loggedDaysInCycle}/${cycle.endDay - cycle.startDay + 1}",
                    status
                )
            )
        }
        return sb.toString()
    }

    fun writeReportPdfToStream(output: OutputStream, result: TrackerCalculationResult) {
        writeReportPdf(output, result)
    }

    private fun writeReportPdf(output: OutputStream, result: TrackerCalculationResult) {
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val contentWidth = pageWidth - margin * 2
        val cfg = result.config
        val s = result.summary
        val sym = cfg.currencySymbol
        val timestamp = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US).format(Date())

        val headerBgPaint = Paint().apply { color = Color.parseColor("#0D1B2A") }
        val cardBgPaint = Paint().apply { color = Color.parseColor("#F1F5F9") }
        val cardBorderPaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val emeraldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#00875A") }
        val crimsonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DC2626") }
        val amberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D97706") }

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = 10f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 13f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val tableHeaderBg = Paint().apply { color = Color.parseColor("#1E293B") }
        val tableHeaderText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tableRowAltBg = Paint().apply { color = Color.parseColor("#F8FAFC") }
        val tableText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 8f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 8f
        }

        val detailTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 7.4f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
        }
        val dateTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 7.2f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }

        // --- PAGE 1: Executive Summary, KPI Grid, and Growth Chart ---
        var pageNum = 1
        var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
        var page = doc.startPage(pageInfo)
        var canvas = page.canvas

        // Header banner
        canvas.drawRect(0f, 0f, pageWidth.toFloat(), 96f, headerBgPaint)
        canvas.drawText("CycleStreak — ${cfg.name}", margin, 42f, titlePaint)
        canvas.drawText(
            "${cfg.cycleDays}-Day Compounding Plan (${CurrencyFormatter.formatPercent(cfg.dailyTargetPct)} Daily Target · ${CurrencyFormatter.formatPercent(cfg.playBalancePct)} Play Risk) · Exported $timestamp",
            margin,
            64f,
            subtitlePaint
        )
        canvas.drawText(
            "Start: ${DateFormatter.formatShort(cfg.startDateMillis)}  |  Finish: ${DateFormatter.formatShort(s.challengeEndDateMillis)}  |  Bankroll: ${CurrencyFormatter.format(cfg.startingBalance, sym)}  |  Rem: ${s.sessionsRemaining}/${cfg.totalDays}",
            margin,
            80f,
            subtitlePaint
        )

        var y = 116f
        canvas.drawText("Live Performance Summary", margin, y, sectionPaint)
        y += 14f

        // 6 KPI Cards (2 rows x 3 cols)
        val kpis = listOf(
            Triple("Actual Balance", CurrencyFormatter.format(s.currentActualBalance, sym), "${s.winsCount}W / ${s.bustedCount}B (${CurrencyFormatter.formatPercent(s.winRatePct)})"),
            Triple("Cycle ${s.currentCycleNumber} Target", CurrencyFormatter.format(s.currentCycleAchieveTarget, sym), if (s.cycleTargetAchieved) "Achieved" else "Rem: ${CurrencyFormatter.format(s.remainingToCycleTarget, sym)}"),
            Triple("Win Streak", "${s.currentWinStreak} Win(s)", "Best Streak: ${s.bestWinStreak}"),
            Triple("Next Play (${CurrencyFormatter.formatPercent(cfg.playBalancePct)})", CurrencyFormatter.format(s.nextPlayBalance, sym), "Session: ${s.nextCycleDayLabel}"),
            Triple("Next Target (${CurrencyFormatter.formatPercent(cfg.dailyTargetPct)})", CurrencyFormatter.format(s.nextDailyTarget, sym), if (s.nextDayCatchUpExtra > 0.0) "+${CurrencyFormatter.format(s.nextDayCatchUpExtra, sym)} Extra" else "Steady Target"),
            Triple("Net Profit", CurrencyFormatter.format(s.netProfit, sym, signed = true), CurrencyFormatter.formatPercent(s.netProfitPct, signed = true))
        )

        val cardGap = 10f
        val cardW = (contentWidth - cardGap * 2) / 3f
        val cardH = 58f
        kpis.forEachIndexed { idx, (kLabel, kVal, kSub) ->
            val col = idx % 3
            val row = idx / 3
            val cx = margin + col * (cardW + cardGap)
            val cy = y + row * (cardH + cardGap)
            val rect = RectF(cx, cy, cx + cardW, cy + cardH)
            canvas.drawRoundRect(rect, 6f, 6f, cardBgPaint)
            canvas.drawRoundRect(rect, 6f, 6f, cardBorderPaint)
            canvas.drawText(kLabel, cx + 10f, cy + 16f, labelPaint)
            canvas.drawText(kVal, cx + 10f, cy + 35f, valuePaint)
            canvas.drawText(kSub, cx + 10f, cy + 49f, labelPaint)
        }
        y += cardH * 2 + cardGap + 24f

        // Growth Curve Chart on Page 1
        canvas.drawText("Bankroll Growth Curve (Actual vs Cycle Target)", margin, y, sectionPaint)
        y += 12f
        val chartRect = RectF(margin, y, margin + contentWidth, y + 170f)
        drawPdfGrowthChart(canvas, chartRect, result, cardBgPaint, cardBorderPaint, emeraldPaint, amberPaint, labelPaint)
        y += 192f

        // Logged Sessions Table with Date, Mood, Tags & Notes (starts on Page 1, paginates cleanly)
        val loggedRows = result.dailyRows.filter { it.outcome != null }
        canvas.drawText("Logged Daily Sessions (${loggedRows.size} recorded)", margin, y, sectionPaint)
        y += 12f

        // Column widths sum to contentWidth (523f)
        val colWidths = floatArrayOf(30f, 66f, 44f, 44f, 66f, 66f, 78f, 78f, 51f)
        val headers = listOf("Day", "Date", "Cycle", "Result", "Play", "Target", "Balance", "Gap", "Streak")

        fun drawDailyTableHeader(c: Canvas, topY: Float): Float {
            c.drawRect(margin, topY, margin + contentWidth, topY + 20f, tableHeaderBg)
            var x = margin + 4f
            headers.forEachIndexed { i, h ->
                c.drawText(h, x, topY + 13f, tableHeaderText)
                x += colWidths[i]
            }
            return topY + 20f
        }

        if (loggedRows.isEmpty()) {
            canvas.drawText("No daily outcomes logged yet. Log Day 1 in CycleStreak to populate this ledger.", margin, y + 14f, labelPaint)
            y += 28f
        } else {
            y = drawDailyTableHeader(canvas, y)
            loggedRows.forEachIndexed { index, row ->
                val detailParts = buildList {
                    row.mood?.let { add("Mood: ${it.label}") }
                    if (row.tags.isNotEmpty()) add("Tags: ${row.tags.joinToString(", ")}")
                    row.note?.trim()?.takeIf { it.isNotEmpty() }?.let { add("Note: $it") }
                }
                val detailText = detailParts.joinToString("  ·  ")
                val detailLines = if (detailText.isNotEmpty()) {
                    wrapPdfText(detailText, detailTextPaint, contentWidth - 22f)
                } else {
                    emptyList()
                }
                val mainRowH = 16.5f
                val detailRowH = if (detailLines.isNotEmpty()) detailLines.size * 10.5f + 4.5f else 0f
                val totalRowH = mainRowH + detailRowH

                if (y + totalRowH > pageHeight - 46f) {
                    canvas.drawText("CycleStreak Report · Importable Backup Embedded · Page $pageNum", margin, pageHeight - 20f, footerPaint)
                    doc.finishPage(page)
                    pageNum++
                    pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
                    page = doc.startPage(pageInfo)
                    canvas = page.canvas
                    y = 42f
                    canvas.drawText("Logged Daily Sessions (Continued)", margin, y, sectionPaint)
                    y += 14f
                    y = drawDailyTableHeader(canvas, y)
                }

                if (index % 2 == 1) {
                    canvas.drawRect(margin, y, margin + contentWidth, y + totalRowH, tableRowAltBg)
                }

                val sessionDateMillis = if (cfg.completionDateEnabled && row.completedDateMillis != null) {
                    row.completedDateMillis
                } else {
                    row.scheduledDateMillis
                }
                val dateShort = SimpleDateFormat("dd MMM", Locale.US).format(Date(sessionDateMillis))
                val dateCell = if (row.sameDaySessionCount > 1) {
                    "$dateShort ${row.sameDaySessionIndex}/${row.sameDaySessionCount}"
                } else {
                    SimpleDateFormat("dd MMM yy", Locale.US).format(Date(sessionDateMillis))
                }

                var x = margin + 4f
                val values = listOf(
                    "#${row.dayNumber}",
                    dateCell,
                    row.cycleDayLabel.replace(" - ", "-"),
                    if (row.outcome == DayOutcome.WIN) "WIN" else "BUSTED",
                    row.actualPlay?.let { CurrencyFormatter.format(it, sym) } ?: "-",
                    row.actualTarget?.let { CurrencyFormatter.format(it, sym) } ?: "-",
                    row.actualBalance?.let { CurrencyFormatter.format(it, sym) } ?: "-",
                    row.gapToAchieveTarget?.let { g ->
                        if (g > 0.004) CurrencyFormatter.format(g, sym, signed = true) else "Achieved"
                    } ?: "-",
                    "${row.winStreak ?: 0}"
                )
                values.forEachIndexed { i, text ->
                    val p = when {
                        i == 1 -> dateTextPaint
                        i == 3 && row.outcome == DayOutcome.WIN -> Paint(tableText).apply {
                            color = emeraldPaint.color
                            textSize = 7.6f
                            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                        }
                        i == 3 && row.outcome == DayOutcome.BUSTED -> Paint(tableText).apply {
                            color = crimsonPaint.color
                            textSize = 7.6f
                            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                        }
                        else -> Paint(tableText).apply { textSize = 7.4f }
                    }
                    canvas.drawText(text, x, y + 11.5f, p)
                    x += colWidths[i]
                }

                if (detailLines.isNotEmpty()) {
                    val accentPaint = if (row.outcome == DayOutcome.WIN) emeraldPaint else crimsonPaint
                    val detailTop = y + mainRowH - 1f
                    canvas.drawRect(margin + 6f, detailTop + 1f, margin + 8.2f, y + totalRowH - 3f, accentPaint)
                    var dy = detailTop + 8.5f
                    detailLines.forEach { line ->
                        canvas.drawText(line, margin + 14f, dy, detailTextPaint)
                        dy += 10.5f
                    }
                }

                y += totalRowH
            }
        }

        // Finish current page and start Cycle Plan Roadmap pages
        canvas.drawText("CycleStreak Report · Importable Backup Embedded · Page $pageNum", margin, pageHeight - 20f, footerPaint)
        doc.finishPage(page)

        // --- CYCLE PLAN ROADMAP PAGES ---
        val planColWidths = floatArrayOf(46f, 88f, 76f, 76f, 74f, 76f, 87f)
        val planHeaders = listOf("Cycle", "Base Balance", "Steady Play", "Steady Target", "Extra", "Day ${cfg.cycleDays} Total", "Achieve Target")

        fun startPlanPage(continued: Boolean) {
            pageNum++
            pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
            page = doc.startPage(pageInfo)
            canvas = page.canvas
            y = 42f
            canvas.drawText(
                if (continued) "${cfg.cycleDays}-Day Cycle Compounding Plan (Continued)"
                else "${cfg.cycleDays}-Day Cycle Compounding Plan (${result.cyclePlanRows.size} Cycles)",
                margin,
                y,
                sectionPaint
            )
            y += 14f
            canvas.drawRect(margin, y, margin + contentWidth, y + 20f, tableHeaderBg)
            var x = margin + 4f
            planHeaders.forEachIndexed { i, h ->
                canvas.drawText(h, x, y + 13f, tableHeaderText)
                x += planColWidths[i]
            }
            y += 20f
        }

        startPlanPage(continued = false)
        result.cyclePlanRows.forEachIndexed { idx, c ->
            if (y > pageHeight - 54f) {
                canvas.drawText("CycleStreak Report · Importable Backup Embedded · Page $pageNum", margin, pageHeight - 20f, footerPaint)
                doc.finishPage(page)
                startPlanPage(continued = true)
            }
            if (idx % 2 == 1) {
                canvas.drawRect(margin, y, margin + contentWidth, y + 17f, tableRowAltBg)
            }
            var x = margin + 4f
            val rowVals = listOf(
                "C${c.cycleNumber}",
                CurrencyFormatter.format(c.cycleBaseBalance, sym),
                CurrencyFormatter.format(c.steadyPlay, sym),
                CurrencyFormatter.format(c.steadyDailyTarget, sym),
                CurrencyFormatter.format(c.catchUpExtra, sym),
                CurrencyFormatter.format(c.finalDayTotalTarget, sym),
                CurrencyFormatter.format(c.cycleAchieveTarget, sym)
            )
            rowVals.forEachIndexed { i, text ->
                canvas.drawText(text, x, y + 12f, tableText)
                x += planColWidths[i]
            }
            y += 17f
        }

        canvas.drawText("CycleStreak Report · Importable Backup Embedded · Page $pageNum", margin, pageHeight - 20f, footerPaint)
        doc.finishPage(page)

        val pdfBuffer = ByteArrayOutputStream()
        doc.writeTo(pdfBuffer)
        doc.close()

        val withBackup = appendEmbeddedBackupToPdf(pdfBuffer.toByteArray(), buildTrackerCsv(result))
        output.write(withBackup)
    }

    private fun wrapPdfText(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isBlank()) return emptyList()
        val lines = mutableListOf<String>()
        val paragraphs = text.replace('\r', ' ').split('\n')
        paragraphs.forEach { para ->
            val words = para.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) return@forEach
            var current = StringBuilder()
            words.forEach { word ->
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    current = StringBuilder(candidate)
                } else {
                    if (current.isNotEmpty()) {
                        lines.add(current.toString())
                    }
                    // Handle single very long word safely
                    if (paint.measureText(word) <= maxWidth) {
                        current = StringBuilder(word)
                    } else {
                        var chunk = StringBuilder()
                        word.forEach { ch ->
                            val next = chunk.toString() + ch
                            if (paint.measureText(next) <= maxWidth || chunk.isEmpty()) {
                                chunk.append(ch)
                            } else {
                                lines.add(chunk.toString())
                                chunk = StringBuilder().append(ch)
                            }
                        }
                        current = chunk
                    }
                }
            }
            if (current.isNotEmpty()) {
                lines.add(current.toString())
            }
        }
        return lines
    }

    /**
     * Appends a spec-compliant ISO 32000 PDF incremental update carrying the Base64-encoded
     * CycleStreak CSV backup so the PDF opens cleanly in all viewers and can be re-imported.
     */
    internal fun appendEmbeddedBackupToPdf(pdfBytes: ByteArray, csvBackup: String): ByteArray {
        val text = pdfBytes.toString(Charsets.ISO_8859_1)
        val startXrefMatch = Regex("startxref\\s+(\\d+)\\s+%%EOF\\s*$").find(text) ?: return pdfBytes
        val prevXrefOffset = startXrefMatch.groupValues[1].toLongOrNull() ?: return pdfBytes
        val lastTrailerIndex = text.lastIndexOf("trailer")
        if (lastTrailerIndex < 0) return pdfBytes
        val trailerSlice = text.substring(lastTrailerIndex)
        val sizeMatch = Regex("/Size\\s+(\\d+)").find(trailerSlice) ?: return pdfBytes
        val rootMatch = Regex("/Root\\s+(\\d+\\s+\\d+\\s+R)").find(trailerSlice) ?: return pdfBytes
        val currentSize = sizeMatch.groupValues[1].toIntOrNull() ?: return pdfBytes
        val rootRef = rootMatch.groupValues[1]

        val encoded = encodeBase64(csvBackup.toByteArray(Charsets.UTF_8))
        val payloadBytes = "$PDF_BACKUP_MARKER$encoded".toByteArray(Charsets.ISO_8859_1)
        val newObjNum = currentSize
        val newSize = currentSize + 1

        val out = ByteArrayOutputStream(pdfBytes.size + payloadBytes.size + 256)
        out.write(pdfBytes)
        if (pdfBytes.isEmpty() || pdfBytes.last() != '\n'.code.toByte()) {
            out.write('\n'.code)
        }
        val newObjOffset = out.size()
        val objHeader = "$newObjNum 0 obj\n<< /Type /CycleStreakBackup /Length ${payloadBytes.size} >>\nstream\n"
        out.write(objHeader.toByteArray(Charsets.ISO_8859_1))
        out.write(payloadBytes)
        out.write("\nendstream\nendobj\n".toByteArray(Charsets.ISO_8859_1))

        val newXrefOffset = out.size()
        val xrefEntry = String.format(Locale.US, "%010d 00000 n \n", newObjOffset)
        val trailer = buildString {
            append("xref\n")
            append("$newObjNum 1\n")
            append(xrefEntry)
            append("trailer\n")
            append("<< /Size $newSize /Root $rootRef /Prev $prevXrefOffset >>\n")
            append("startxref\n")
            append("$newXrefOffset\n")
            append("%%EOF\n")
        }
        out.write(trailer.toByteArray(Charsets.ISO_8859_1))
        return out.toByteArray()
    }

    internal fun extractEmbeddedBackupFromPdf(pdfBytes: ByteArray): String? {
        val text = pdfBytes.toString(Charsets.ISO_8859_1)
        val markerIdx = text.lastIndexOf(PDF_BACKUP_MARKER)
        if (markerIdx < 0) return null
        val start = markerIdx + PDF_BACKUP_MARKER.length
        val endCandidates = listOf(
            text.indexOf("\nendstream", start),
            text.indexOf("\rendstream", start),
            text.indexOf("endstream", start)
        ).filter { it >= 0 }
        val end = endCandidates.minOrNull() ?: return null
        val b64 = text.substring(start, end).replace(Regex("\\s+"), "")
        if (b64.isEmpty()) return null
        return runCatching {
            decodeBase64(b64).toString(Charsets.UTF_8)
        }.getOrNull()
    }

    private const val BASE64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    private fun encodeBase64(data: ByteArray): String {
        val out = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(BASE64_ALPHABET[(triple ushr 18) and 0x3F])
            out.append(BASE64_ALPHABET[(triple ushr 12) and 0x3F])
            out.append(if (hasB1) BASE64_ALPHABET[(triple ushr 6) and 0x3F] else '=')
            out.append(if (hasB2) BASE64_ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    private fun decodeBase64(encoded: String): ByteArray {
        val lookup = IntArray(128) { -1 }
        BASE64_ALPHABET.forEachIndexed { idx, ch -> lookup[ch.code] = idx }
        val clean = encoded.trim()
        val out = ByteArrayOutputStream((clean.length * 3) / 4)
        var i = 0
        while (i + 3 < clean.length) {
            val c0 = clean[i].code
            val c1 = clean[i + 1].code
            val c2 = clean[i + 2]
            val c3 = clean[i + 3]
            val v0 = if (c0 < 128) lookup[c0] else -1
            val v1 = if (c1 < 128) lookup[c1] else -1
            require(v0 >= 0 && v1 >= 0) { "Invalid backup encoding." }
            val v2 = if (c2 == '=') 0 else if (c2.code < 128) lookup[c2.code] else -1
            val v3 = if (c3 == '=') 0 else if (c3.code < 128) lookup[c3.code] else -1
            require(v2 >= 0 && v3 >= 0) { "Invalid backup encoding." }

            val triple = (v0 shl 18) or (v1 shl 12) or (v2 shl 6) or v3
            out.write((triple ushr 16) and 0xFF)
            if (c2 != '=') out.write((triple ushr 8) and 0xFF)
            if (c3 != '=') out.write(triple and 0xFF)
            i += 4
        }
        return out.toByteArray()
    }

    private fun drawPdfGrowthChart(
        canvas: Canvas,
        rect: RectF,
        result: TrackerCalculationResult,
        bgPaint: Paint,
        borderPaint: Paint,
        emeraldPaint: Paint,
        amberPaint: Paint,
        labelPaint: Paint
    ) {
        canvas.drawRoundRect(rect, 8f, 8f, bgPaint)
        canvas.drawRoundRect(rect, 8f, 8f, borderPaint)

        val padL = 56f
        val padR = 16f
        val padT = 20f
        val padB = 26f
        val plotW = rect.width() - padL - padR
        val plotH = rect.height() - padT - padB
        val startX = rect.left + padL
        val bottomY = rect.bottom - padB

        val logged = result.dailyRows.filter { it.actualBalance != null }
        val points = mutableListOf(result.config.startingBalance)
        logged.forEach { points.add(it.actualBalance!!) }

        val targetPoints = mutableListOf(result.config.startingBalance)
        val dailyRate = result.config.dailyTargetPct / 100.0
        val count = maxOf(points.size - 1, result.config.cycleDays)
        for (d in 1..count) {
            targetPoints.add(result.config.startingBalance * Math.pow(1.0 + dailyRate, d.toDouble()))
        }

        val allVals = points + targetPoints
        val minVal = (allVals.minOrNull() ?: 0.0) * 0.96
        val maxVal = maxOf((allVals.maxOrNull() ?: 100.0) * 1.04, minVal + 10.0)
        val span = maxVal - minVal

        val gridPaint = Paint().apply {
            color = Color.parseColor("#E2E8F0")
            strokeWidth = 0.8f
        }
        val sym = result.config.currencySymbol
        for (i in 0..3) {
            val frac = i / 3f
            val gy = bottomY - frac * plotH
            canvas.drawLine(startX, gy, startX + plotW, gy, gridPaint)
            val v = minVal + frac * span
            canvas.drawText(CurrencyFormatter.formatCompact(v, sym), rect.left + 6f, gy + 3f, labelPaint)
        }

        // Dashed target curve
        val targetLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = amberPaint.color
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
        }
        val targetPath = Path()
        targetPoints.forEachIndexed { idx, v ->
            val px = startX + (idx.toFloat() / count.toFloat()) * plotW
            val py = bottomY - (((v - minVal) / span).toFloat() * plotH)
            if (idx == 0) targetPath.moveTo(px, py) else targetPath.lineTo(px, py)
        }
        canvas.drawPath(targetPath, targetLinePaint)

        // Solid actual balance curve
        val actualLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = emeraldPaint.color
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
        }
        val actualPath = Path()
        points.forEachIndexed { idx, v ->
            val px = startX + (idx.toFloat() / count.toFloat()) * plotW
            val py = bottomY - (((v - minVal) / span).toFloat() * plotH)
            if (idx == 0) actualPath.moveTo(px, py) else actualPath.lineTo(px, py)
            canvas.drawCircle(px, py, 2.8f, emeraldPaint)
        }
        canvas.drawPath(actualPath, actualLinePaint)

        // Legend
        canvas.drawText("— Actual Balance", startX + 4f, rect.top + 13f, Paint(labelPaint).apply { color = emeraldPaint.color })
        canvas.drawText("--- Compounding Target", startX + 100f, rect.top + 13f, Paint(labelPaint).apply { color = amberPaint.color })
    }

    private fun csvRow(vararg cells: String): String =
        cells.joinToString(",") { cell ->
            if (cell.contains(',') || cell.contains('"') || cell.contains('\n')) {
                "\"${cell.replace("\"", "\"\"")}\""
            } else {
                cell
            }
        }
}
