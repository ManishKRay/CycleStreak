package com.example

import com.example.backup.AutoBackupConfig
import com.example.backup.AutoBackupFrequency
import com.example.backup.AutoBackupManager
import com.example.backup.AutoBackupScheduler
import com.example.data.ExportManager
import com.example.domain.CompoundingEngine
import com.example.domain.CurrencyFormatter
import com.example.domain.DateFormatter
import com.example.domain.DayOutcome
import com.example.domain.LoggedDayInput
import com.example.domain.PlanConfig
import com.example.domain.SessionMood
import com.example.notifications.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class CompoundingEngineTest {

    @Test
    fun matchesSpreadsheet52WeekCyclePlanExactValues() {
        val result = CompoundingEngine.calculate(PlanConfig(), emptyMap())

        assertEquals(53, result.cyclePlanRows.size)

        // Cycle 1: Base ₹500.00, Play ₹30.00, Daily ₹15.00, Extra ₹9.94, Day7 Total ₹24.94, Achieve ₹614.94
        val c1 = result.cyclePlanRows[0]
        assertEquals(500.00, c1.cycleBaseBalance, 0.01)
        assertEquals(30.00, c1.steadyPlay, 0.01)
        assertEquals(15.00, c1.steadyDailyTarget, 0.01)
        assertEquals(9.94, c1.catchUpExtra, 0.01)
        assertEquals(24.94, c1.finalDayTotalTarget, 0.01)
        assertEquals(614.94, c1.cycleAchieveTarget, 0.01)

        // Cycle 2: Base ₹614.94, Play ₹36.90, Daily ₹18.45, Extra ₹12.22, Day7 Total ₹30.67, Achieve ₹756.29
        val c2 = result.cyclePlanRows[1]
        assertEquals(614.94, c2.cycleBaseBalance, 0.01)
        assertEquals(36.90, c2.steadyPlay, 0.01)
        assertEquals(18.45, c2.steadyDailyTarget, 0.01)
        assertEquals(12.22, c2.catchUpExtra, 0.01)
        assertEquals(30.67, c2.finalDayTotalTarget, 0.01)
        assertEquals(756.29, c2.cycleAchieveTarget, 0.01)

        // Cycle 52 & 53 matching spreadsheet end rows
        val c52 = result.cyclePlanRows[51]
        assertEquals(19_136_355.22, c52.cycleBaseBalance, 0.05)
        assertEquals(23_535_303.17, c52.cycleAchieveTarget, 0.05)

        val c53 = result.cyclePlanRows[52]
        assertEquals(23_535_303.17, c53.cycleBaseBalance, 0.05)
        assertEquals(28_945_454.28, c53.cycleAchieveTarget, 0.10)
    }

    @Test
    fun matchesSpreadsheetDay1WinAndDay2PreviewAndBustedStreakReset() {
        // Day 1 WIN matches user's CSV row 1 & row 2 preview
        val afterDay1 = CompoundingEngine.calculate(
            PlanConfig(),
            mapOf(1 to LoggedDayInput(1, DayOutcome.WIN))
        )

        assertEquals(515.00, afterDay1.summary.currentActualBalance, 0.01)
        assertEquals(614.94, afterDay1.summary.currentCycleAchieveTarget, 0.01)
        assertEquals(30.90, afterDay1.summary.nextPlayBalance, 0.01)
        assertEquals(15.45, afterDay1.summary.nextDailyTarget, 0.01)
        assertEquals(99.94, afterDay1.summary.remainingToCycleTarget, 0.01)
        assertEquals(1, afterDay1.summary.currentWinStreak)
        assertEquals(1, afterDay1.summary.bestWinStreak)
        assertEquals(364, afterDay1.summary.sessionsRemaining)
        assertEquals(6, afterDay1.summary.cycleSessionsRemaining)
        assertFalse(afterDay1.summary.cycleTargetAchieved)

        val day2Preview = afterDay1.dailyRows[1]
        assertTrue(day2Preview.isNextActiveDay)
        assertEquals(30.90, day2Preview.actualPlay!!, 0.01)
        assertEquals(15.45, day2Preview.actualTarget!!, 0.01)

        // Day 2 BUSTED loses 6% actual play (₹30.90) -> balance ₹484.10, streak resets to 0, best remains 1
        val afterDay2 = CompoundingEngine.calculate(
            PlanConfig(),
            mapOf(
                1 to LoggedDayInput(1, DayOutcome.WIN),
                2 to LoggedDayInput(2, DayOutcome.BUSTED)
            )
        )
        assertEquals(484.10, afterDay2.summary.currentActualBalance, 0.01)
        assertEquals(0, afterDay2.summary.currentWinStreak)
        assertEquals(1, afterDay2.summary.bestWinStreak)
        assertEquals(1, afterDay2.summary.winsCount)
        assertEquals(1, afterDay2.summary.bustedCount)
        assertEquals(363, afterDay2.summary.sessionsRemaining)
        assertEquals(5, afterDay2.summary.cycleSessionsRemaining)

        // Verify CSV builders include expected headers & values
        val trackerCsv = ExportManager.buildTrackerCsv(afterDay1)
        assertTrue(trackerCsv.contains("C1 - D1"))
        assertTrue(trackerCsv.contains("₹515.00"))
        assertTrue(trackerCsv.contains("Win"))

        val planCsv = ExportManager.buildCyclePlanCsv(afterDay1)
        assertTrue(planCsv.contains("₹614.94"))
        assertTrue(planCsv.contains("₹9.94"))
    }

    @Test
    fun supportsCustomBalanceAndCustomPercentagesPerPlanAndPerDay() {
        val customConfig = PlanConfig(
            currencySymbol = "$",
            startingBalance = 2500.0,
            dailyTargetPct = 2.25,
            playBalancePct = 12.5,
            cycleDays = 10,
            totalDays = 100
        )

        val result = CompoundingEngine.calculate(
            customConfig,
            mapOf(
                // Day 1: custom 5% win instead of 2.25% -> $2500 + $125 = $2625
                1 to LoggedDayInput(1, DayOutcome.WIN, customPct = 5.0),
                // Day 2: direct custom closing balance override (e.g. deposit/adjustment) -> $3000
                2 to LoggedDayInput(2, DayOutcome.WIN, customBalance = 3000.0),
                // Day 3: custom 2% busted loss instead of 12.5% -> $3000 - $60 = $2940
                3 to LoggedDayInput(3, DayOutcome.BUSTED, customPct = 2.0)
            )
        )

        assertEquals(10, result.cyclePlanRows.size)
        assertEquals(2625.00, result.dailyRows[0].actualBalance!!, 0.01)
        assertEquals(3000.00, result.dailyRows[1].actualBalance!!, 0.01)
        assertEquals(2940.00, result.dailyRows[2].actualBalance!!, 0.01)
        assertEquals(2940.00, result.summary.currentActualBalance, 0.01)
        // Next play & base target scale off live $2940 balance, plus 7-day split recovery of $60 loss ($8.57/day)
        assertEquals(367.50, result.summary.nextPlayBalance, 0.01)
        assertEquals(66.15, result.summary.nextBaseDailyTarget, 0.01)
        assertEquals(60.0 / 7.0, result.summary.nextRecoveryAdd, 0.01)
        assertEquals(66.15 + (60.0 / 7.0), result.summary.nextDailyTarget, 0.01)
        assertEquals(97, result.summary.sessionsRemaining)
        assertEquals(7, result.summary.cycleSessionsRemaining)

        // Formatting checks
        assertEquals("3.0%", CurrencyFormatter.formatPercent(3.0))
        assertEquals("2.25%", CurrencyFormatter.formatPercent(2.25))
        assertEquals("500", CurrencyFormatter.formatEditableNumber(500.0))
        assertEquals("2.25", CurrencyFormatter.formatEditableNumber(2.25))
    }

    @Test
    fun splitsBustLossAcrossNextSevenDaysAndTracksDatesAndSessionsRemaining() {
        val startMillis = DateFormatter.parseDateMillis("2026-12-15")!!
        val doneDay1Millis = DateFormatter.parseDateMillis("2026-12-15")!!

        // 1. Enabled (default 7 days): Day 1 BUSTED loses ₹30 -> ₹30 / 7 = ₹4.2857/day over Days 2..8
        val enabledConfig = PlanConfig(
            startingBalance = 500.0,
            dailyTargetPct = 3.0,
            playBalancePct = 6.0,
            cycleDays = 7,
            totalDays = 365,
            bustRecoveryEnabled = true,
            bustRecoveryDays = 7,
            startDateMillis = startMillis,
            completionDateEnabled = true
        )
        val afterBust = CompoundingEngine.calculate(
            enabledConfig,
            mapOf(1 to LoggedDayInput(1, DayOutcome.BUSTED, completedDateMillis = doneDay1Millis))
        )
        assertEquals(470.00, afterBust.summary.currentActualBalance, 0.01)
        assertEquals(30.00, afterBust.summary.activeRecoveryPool, 0.01)
        assertEquals(7, afterBust.summary.recoveryDaysRemaining)
        assertEquals(30.0 / 7.0, afterBust.summary.nextRecoveryAdd, 0.01)
        assertEquals(14.10, afterBust.summary.nextBaseDailyTarget, 0.01)
        assertEquals(14.10 + 30.0 / 7.0, afterBust.summary.nextDailyTarget, 0.01)

        // Verify scheduled dates & completion date
        assertEquals("2026-12-15", DateFormatter.formatIso(afterBust.dailyRows[0].scheduledDateMillis))
        assertEquals("2026-12-21", DateFormatter.formatIso(afterBust.dailyRows[6].scheduledDateMillis))
        assertEquals("2027-12-14", DateFormatter.formatIso(afterBust.summary.challengeEndDateMillis))
        assertEquals(doneDay1Millis, afterBust.dailyRows[0].completedDateMillis)
        assertEquals(364, afterBust.summary.sessionsRemaining)
        assertEquals(6, afterBust.summary.cycleSessionsRemaining)

        // After 7 consecutive WIN sessions (Days 2..8), recovery pool is fully cleared
        val afterRecovery = CompoundingEngine.calculate(
            enabledConfig,
            buildMap {
                put(1, LoggedDayInput(1, DayOutcome.BUSTED, completedDateMillis = doneDay1Millis))
                for (day in 2..8) {
                    put(day, LoggedDayInput(day, DayOutcome.WIN))
                }
            }
        )
        assertEquals(0.0, afterRecovery.summary.activeRecoveryPool, 0.01)
        assertEquals(0, afterRecovery.summary.recoveryDaysRemaining)
        assertEquals(0.0, afterRecovery.summary.nextRecoveryAdd, 0.01)
        assertEquals(357, afterRecovery.summary.sessionsRemaining)
        assertEquals(6, afterRecovery.summary.cycleSessionsRemaining) // Cycle 2 Day 1 done -> 6 left

        // 2. Disabled: no recovery slice added
        val disabledConfig = enabledConfig.copy(bustRecoveryEnabled = false)
        val afterBustDisabled = CompoundingEngine.calculate(
            disabledConfig,
            mapOf(1 to LoggedDayInput(1, DayOutcome.BUSTED))
        )
        assertEquals(0.0, afterBustDisabled.summary.activeRecoveryPool, 0.01)
        assertEquals(0, afterBustDisabled.summary.recoveryDaysRemaining)
        assertEquals(0.0, afterBustDisabled.summary.nextRecoveryAdd, 0.01)
        assertEquals(14.10, afterBustDisabled.summary.nextDailyTarget, 0.01)
    }

    @Test
    fun handlesMultipleSessionsCompletedInSingleDayAccurately() {
        val dec15 = DateFormatter.parseDateMillis("2026-12-15")!!
        val config = PlanConfig(
            startingBalance = 500.0,
            dailyTargetPct = 3.0,
            playBalancePct = 6.0,
            cycleDays = 7,
            totalDays = 365,
            startDateMillis = dec15,
            completionDateEnabled = true
        )

        // 3 sessions all completed on 2026-12-15
        val res = CompoundingEngine.calculate(
            config,
            mapOf(
                1 to LoggedDayInput(1, DayOutcome.WIN, completedDateMillis = dec15),
                2 to LoggedDayInput(2, DayOutcome.WIN, completedDateMillis = dec15),
                3 to LoggedDayInput(3, DayOutcome.WIN, completedDateMillis = dec15)
            )
        )

        // Completed rows all show 2026-12-15 with same-day index 1/3, 2/3, 3/3
        assertEquals("2026-12-15", DateFormatter.formatIso(res.dailyRows[0].scheduledDateMillis))
        assertEquals(1, res.dailyRows[0].sameDaySessionIndex)
        assertEquals(3, res.dailyRows[0].sameDaySessionCount)

        assertEquals("2026-12-15", DateFormatter.formatIso(res.dailyRows[1].scheduledDateMillis))
        assertEquals(2, res.dailyRows[1].sameDaySessionIndex)
        assertEquals(3, res.dailyRows[1].sameDaySessionCount)

        assertEquals("2026-12-15", DateFormatter.formatIso(res.dailyRows[2].scheduledDateMillis))
        assertEquals(3, res.dailyRows[2].sameDaySessionIndex)
        assertEquals(3, res.dailyRows[2].sameDaySessionCount)

        // Next session (Session 4) smoothly anchors to 2026-12-16 instead of skipping to Dec 18
        assertEquals("2026-12-16", DateFormatter.formatIso(res.dailyRows[3].scheduledDateMillis))
        assertEquals("2026-12-16", DateFormatter.formatIso(res.summary.nextScheduledDateMillis))
        // Cycle 1 end date & Challenge Finish Date both pull forward by 2 days!
        assertEquals("2026-12-19", DateFormatter.formatIso(res.cyclePlanRows[0].endDateMillis))
        assertEquals("2027-12-12", DateFormatter.formatIso(res.summary.challengeEndDateMillis))
        assertEquals(362, res.summary.sessionsRemaining)
    }

    @Test
    fun parsesExportedCsvAndOriginalSpreadsheetCsvAccurately() {
        val startMillis = DateFormatter.parseDateMillis("2026-12-15")!!
        val doneMillis = DateFormatter.parseDateMillis("2026-12-16")!!

        // 1. Round-trip CycleStreak exported CSV
        val original = CompoundingEngine.calculate(
            PlanConfig(
                startingBalance = 1000.0,
                dailyTargetPct = 3.5,
                playBalancePct = 6.0,
                cycleDays = 7,
                bustRecoveryEnabled = true,
                bustRecoveryDays = 10,
                startDateMillis = startMillis,
                completionDateEnabled = true
            ),
            mapOf(
                1 to LoggedDayInput(1, DayOutcome.WIN, "Clean start", completedDateMillis = doneMillis),
                2 to LoggedDayInput(2, DayOutcome.BUSTED, "Stop loss hit")
            )
        )
        val csv = ExportManager.buildTrackerCsv(original)
        val parsedRoundTrip = ExportManager.parseTrackerCsv(csv).getOrThrow()
        val rtConfig = parsedRoundTrip.planConfig
        assertNotNull(rtConfig)
        assertEquals(1000.0, rtConfig!!.startingBalance, 0.01)
        assertEquals(3.5, rtConfig.dailyTargetPct, 0.01)
        assertTrue(rtConfig.bustRecoveryEnabled)
        assertEquals(10, rtConfig.bustRecoveryDays)
        assertEquals(startMillis, rtConfig.startDateMillis)
        assertEquals(2, parsedRoundTrip.entries.size)
        assertEquals(DayOutcome.WIN, parsedRoundTrip.entries[0].outcome)
        assertEquals("Clean start", parsedRoundTrip.entries[0].note)
        assertEquals(doneMillis, parsedRoundTrip.entries[0].completedDateMillis)
        assertEquals(DayOutcome.BUSTED, parsedRoundTrip.entries[1].outcome)

        // 2. Parse user's original Google Sheets CSV format
        val sheetCsv = """
            500 INR Bankroll — 7-Day Steady Plan (₹15/Day + Day 7 Extra) & Live Actual Tracker (365 Days),,,,,,,,,,,,,
            Parameters (Editable),,,Current Actual Balance,,
            Starting Balance (INR),₹500.00,,₹515.00,,
            Daily Target %,3.0%,,,,,,,,,,,,
            Play Balance % (Risk),6.0%,,1 Win / 0 Busted,,
            Cycle Days,7,,,,,,,,,,,,
            ,,,,,,,,,,,,,
            Day #,Cycle Day,Cycle Base,Steady Play (6%),Steady Target (3%),Day 7 Extra Needed,Cycle Achieve Target,Outcome (Win/Busted),Actual Play (6%) [Auto],Actual Target (3%) [Auto],Actual Balance [Auto],Gap to Achieve Target [Auto],Target Achieved [Auto],Win Streak [Auto]
            1,C1 - D1,₹500.00,₹30.00,₹15.00,₹0.00,₹614.94,Win,₹30.00,₹15.00,₹515.00,+₹99.94,Pending,1
            2,C1 - D2,₹500.00,₹30.00,₹15.00,₹0.00,₹614.94,,₹30.90,₹15.45,,,,
            22,C4 - D1,₹930.15,₹55.81,₹27.90,₹0.00,"₹1,143.96",Busted,,,,,,
        """.trimIndent()

        val parsedSheet = ExportManager.parseTrackerCsv(sheetCsv).getOrThrow()
        val sheetConfig = parsedSheet.planConfig
        assertNotNull(sheetConfig)
        assertEquals(500.0, sheetConfig!!.startingBalance, 0.01)
        assertEquals("₹", sheetConfig.currencySymbol)
        assertEquals(3.0, sheetConfig.dailyTargetPct, 0.01)
        assertEquals(6.0, sheetConfig.playBalancePct, 0.01)
        assertEquals(7, sheetConfig.cycleDays)
        assertEquals(2, parsedSheet.entries.size)
        assertEquals(1, parsedSheet.entries[0].dayNumber)
        assertEquals(DayOutcome.WIN, parsedSheet.entries[0].outcome)
        assertEquals(22, parsedSheet.entries[1].dayNumber)
        assertEquals(DayOutcome.BUSTED, parsedSheet.entries[1].outcome)
    }

    @Test
    fun triggersTiltGuardrailOnDailyBustLimitAndRoundTripsMoodAndTags() {
        val today = DateFormatter.todayUtcMidnightMillis()
        val config = PlanConfig(
            tiltGuardrailEnabled = true,
            maxDailyBusts = 2,
            startDateMillis = today
        )

        // 1 bust today -> guardrail NOT triggered yet
        val oneBust = CompoundingEngine.calculate(
            config,
            mapOf(
                1 to LoggedDayInput(
                    dayNumber = 1,
                    outcome = DayOutcome.BUSTED,
                    note = "Rushed entry",
                    mood = SessionMood.RUSHED,
                    tags = listOf("FOMO", "Overplayed"),
                    completedDateMillis = today
                )
            )
        )
        assertEquals(1, oneBust.summary.bustedTodayCount)
        assertFalse(oneBust.summary.isTiltGuardrailTriggered)
        assertEquals(SessionMood.RUSHED, oneBust.dailyRows[0].mood)
        assertEquals(listOf("FOMO", "Overplayed"), oneBust.dailyRows[0].tags)

        // 2 busts today -> Tilt Guardrail triggers
        val twoBusts = CompoundingEngine.calculate(
            config,
            mapOf(
                1 to LoggedDayInput(
                    dayNumber = 1,
                    outcome = DayOutcome.BUSTED,
                    note = "Rushed entry",
                    mood = SessionMood.RUSHED,
                    tags = listOf("FOMO", "Overplayed"),
                    completedDateMillis = today
                ),
                2 to LoggedDayInput(
                    dayNumber = 2,
                    outcome = DayOutcome.BUSTED,
                    note = "Chased loss",
                    mood = SessionMood.TILTED,
                    tags = listOf("Chased Loss"),
                    completedDateMillis = today
                )
            )
        )
        assertEquals(2, twoBusts.summary.bustedTodayCount)
        assertTrue(twoBusts.summary.isTiltGuardrailTriggered)

        // Disabled guardrail never triggers
        val disabled = CompoundingEngine.calculate(
            config.copy(tiltGuardrailEnabled = false),
            mapOf(
                1 to LoggedDayInput(1, DayOutcome.BUSTED, completedDateMillis = today),
                2 to LoggedDayInput(2, DayOutcome.BUSTED, completedDateMillis = today)
            )
        )
        assertFalse(disabled.summary.isTiltGuardrailTriggered)

        // CSV round-trip preserves Mood & Tags
        val csv = ExportManager.buildTrackerCsv(twoBusts)
        val parsed = ExportManager.parseTrackerCsv(csv).getOrThrow()
        assertEquals(SessionMood.RUSHED, parsed.entries[0].mood)
        assertEquals(listOf("FOMO", "Overplayed"), parsed.entries[0].tags)
        assertEquals(SessionMood.TILTED, parsed.entries[1].mood)
        assertEquals(listOf("Chased Loss"), parsed.entries[1].tags)

        // Reminder time formatting check
        assertEquals("8:00 PM", ReminderScheduler.formatTime12Hour(20, 0))
        assertEquals("12:05 AM", ReminderScheduler.formatTime12Hour(0, 5))
        assertEquals("12:30 PM", ReminderScheduler.formatTime12Hour(12, 30))
    }

    @Test
    fun embedsAndExtractsBackupFromPdfRoundTripPreservingDatesMoodTagsAndNotes() {
        val startMillis = DateFormatter.parseDateMillis("2026-12-15")!!
        val doneMillis = DateFormatter.parseDateMillis("2026-12-18")!!
        val result = CompoundingEngine.calculate(
            PlanConfig(
                name = "PDF RoundTrip",
                startingBalance = 750.0,
                dailyTargetPct = 3.0,
                playBalancePct = 6.0,
                cycleDays = 7,
                startDateMillis = startMillis,
                completionDateEnabled = true
            ),
            mapOf(
                1 to LoggedDayInput(
                    dayNumber = 1,
                    outcome = DayOutcome.WIN,
                    note = "Patient entry with target hit",
                    mood = SessionMood.FOCUSED,
                    tags = listOf("Disciplined", "A+ Setup"),
                    completedDateMillis = doneMillis
                )
            )
        )

        // Minimal classic PDF structure matching Android PdfDocument output
        val samplePdf = (
            "%PDF-1.4\n" +
                "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n" +
                "2 0 obj\n<< /Type /Pages /Kids [] /Count 0 >>\nendobj\n" +
                "xref\n0 3\n" +
                "0000000000 65535 f \n" +
                "0000000009 00000 n \n" +
                "0000000058 00000 n \n" +
                "trailer\n<< /Size 3 /Root 1 0 R >>\n" +
                "startxref\n109\n%%EOF\n"
            ).toByteArray(Charsets.ISO_8859_1)

        // Plain PDF without embedded backup returns a helpful failure
        val missingBackup = ExportManager.parseBackupBytes(samplePdf)
        assertTrue(missingBackup.isFailure)
        assertTrue(missingBackup.exceptionOrNull()?.message?.contains("CycleStreak backup") == true)

        // Embed backup via incremental update and confirm spec markers & exact 20-byte xref entry
        val csv = ExportManager.buildTrackerCsv(result)
        val embeddedPdf = ExportManager.appendEmbeddedBackupToPdf(samplePdf, csv)
        val embeddedText = embeddedPdf.toString(Charsets.ISO_8859_1)
        assertTrue(embeddedText.contains("/Prev 109"))
        assertTrue(embeddedText.contains("/Size 4"))
        assertTrue(embeddedText.contains("/Root 1 0 R"))
        assertTrue(embeddedText.trimEnd().endsWith("%%EOF"))
        val newXrefMatch = Regex("xref\\n3 1\\n(\\d{10} 00000 n \\n)").find(embeddedText)
        assertNotNull(newXrefMatch)

        // Parse directly from PDF bytes via parseBackupBytes
        val imported = ExportManager.parseBackupBytes(embeddedPdf).getOrThrow()
        assertNotNull(imported.planConfig)
        assertEquals("PDF RoundTrip", imported.planConfig!!.name)
        assertEquals(750.0, imported.planConfig!!.startingBalance, 0.01)
        assertEquals(startMillis, imported.planConfig!!.startDateMillis)
        assertEquals(1, imported.entries.size)
        val entry = imported.entries[0]
        assertEquals(DayOutcome.WIN, entry.outcome)
        assertEquals("Patient entry with target hit", entry.note)
        assertEquals(SessionMood.FOCUSED, entry.mood)
        assertEquals(listOf("Disciplined", "A+ Setup"), entry.tags)
        assertEquals(doneMillis, entry.completedDateMillis)
    }

    @Test
    fun calculatesDailyAndWeeklyAutoBackupTimersAndResolvesBackupFolder() {
        // Subfolder resolution avoids double-nesting AppBackups/CycleStreak
        assertEquals(
            listOf("AppBackups", "CycleStreak"),
            AutoBackupManager.resolveSubfolderNames("MyFolder")
        )
        assertEquals(
            listOf("CycleStreak"),
            AutoBackupManager.resolveSubfolderNames("AppBackups")
        )
        assertEquals(
            emptyList<String>(),
            AutoBackupManager.resolveSubfolderNames("CycleStreak")
        )
        assertEquals(
            "MyFolder/AppBackups/CycleStreak/",
            AutoBackupManager.buildDisplayFolderPath("MyFolder")
        )
        assertEquals(
            "Documents/AppBackups/CycleStreak/",
            AutoBackupManager.buildDisplayFolderPath("Documents")
        )
        assertEquals(
            "AppBackups/CycleStreak/",
            AutoBackupManager.buildDisplayFolderPath("AppBackups")
        )

        // Anchor: Wednesday 2026-12-16 10:00 AM local time
        val anchorCal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 16, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val anchorMillis = anchorCal.timeInMillis

        // 1. Daily later today (11:00 PM) -> same day 23:00
        val dailyLaterCfg = AutoBackupConfig(
            enabled = true,
            frequency = AutoBackupFrequency.DAILY,
            hour = 23,
            minute = 0
        )
        val dailyLater = Calendar.getInstance().apply {
            timeInMillis = AutoBackupScheduler.computeNextTriggerMillis(dailyLaterCfg, anchorMillis)
        }
        assertEquals(2026, dailyLater.get(Calendar.YEAR))
        assertEquals(16, dailyLater.get(Calendar.DAY_OF_MONTH))
        assertEquals(23, dailyLater.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, dailyLater.get(Calendar.MINUTE))

        // 2. Daily earlier today (9:00 AM) -> tomorrow 09:00
        val dailyEarlierCfg = dailyLaterCfg.copy(hour = 9, minute = 0)
        val dailyTomorrow = Calendar.getInstance().apply {
            timeInMillis = AutoBackupScheduler.computeNextTriggerMillis(dailyEarlierCfg, anchorMillis)
        }
        assertEquals(17, dailyTomorrow.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, dailyTomorrow.get(Calendar.HOUR_OF_DAY))

        // 3. Weekly on Friday at 8:30 PM -> 2 days later (Dec 18)
        val weeklyFriCfg = AutoBackupConfig(
            enabled = true,
            frequency = AutoBackupFrequency.WEEKLY,
            dayOfWeek = Calendar.FRIDAY,
            hour = 20,
            minute = 30
        )
        val weeklyFri = Calendar.getInstance().apply {
            timeInMillis = AutoBackupScheduler.computeNextTriggerMillis(weeklyFriCfg, anchorMillis)
        }
        assertEquals(Calendar.FRIDAY, weeklyFri.get(Calendar.DAY_OF_WEEK))
        assertEquals(18, weeklyFri.get(Calendar.DAY_OF_MONTH))
        assertEquals(20, weeklyFri.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, weeklyFri.get(Calendar.MINUTE))

        // 4. Weekly on same weekday (Wednesday) earlier time (8:00 AM) -> next Wednesday (Dec 23)
        val weeklyWedPastCfg = weeklyFriCfg.copy(dayOfWeek = Calendar.WEDNESDAY, hour = 8, minute = 0)
        val weeklyNextWed = Calendar.getInstance().apply {
            timeInMillis = AutoBackupScheduler.computeNextTriggerMillis(weeklyWedPastCfg, anchorMillis)
        }
        assertEquals(Calendar.WEDNESDAY, weeklyNextWed.get(Calendar.DAY_OF_WEEK))
        assertEquals(23, weeklyNextWed.get(Calendar.DAY_OF_MONTH))

        assertEquals("Daily at 11:00 PM", AutoBackupScheduler.formatScheduleSummary(dailyLaterCfg))
        assertEquals("Weekly (Fri) at 8:30 PM", AutoBackupScheduler.formatScheduleSummary(weeklyFriCfg))
    }
}
