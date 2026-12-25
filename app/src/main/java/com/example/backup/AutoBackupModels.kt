package com.example.backup

import android.content.Context
import java.util.Calendar

enum class AutoBackupFrequency(val wireValue: String, val label: String) {
    DAILY("DAILY", "Daily"),
    WEEKLY("WEEKLY", "Weekly");

    companion object {
        fun fromRaw(raw: String?): AutoBackupFrequency =
            entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: DAILY
    }
}

enum class AutoBackupFormat(val wireValue: String, val label: String) {
    CSV_AND_PDF("CSV_AND_PDF", "CSV + PDF"),
    PDF_ONLY("PDF_ONLY", "PDF Only"),
    CSV_ONLY("CSV_ONLY", "CSV Only");

    companion object {
        fun fromRaw(raw: String?): AutoBackupFormat =
            entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: CSV_AND_PDF
    }
}

data class AutoBackupConfig(
    val enabled: Boolean = false,
    val frequency: AutoBackupFrequency = AutoBackupFrequency.DAILY,
    val hour: Int = 23,
    val minute: Int = 0,
    val dayOfWeek: Int = Calendar.SUNDAY,
    val format: AutoBackupFormat = AutoBackupFormat.CSV_AND_PDF,
    val treeUriString: String? = null,
    val displayFolderLabel: String = DEFAULT_FOLDER_PATH,
    val lastBackupMillis: Long? = null,
    val lastBackupFileName: String? = null,
    val lastBackupStatus: String? = null
) {
    companion object {
        const val DEFAULT_FOLDER_PATH = "MyFolder/AppBackups/CycleStreak/"
        const val SUBFOLDER_ROOT = "AppBackups"
        const val SUBFOLDER_APP = "CycleStreak"

        val WEEKDAYS: List<Pair<Int, String>> = listOf(
            Calendar.SUNDAY to "Sun",
            Calendar.MONDAY to "Mon",
            Calendar.TUESDAY to "Tue",
            Calendar.WEDNESDAY to "Wed",
            Calendar.THURSDAY to "Thu",
            Calendar.FRIDAY to "Fri",
            Calendar.SATURDAY to "Sat"
        )

        fun weekdayShortLabel(dayOfWeek: Int): String =
            WEEKDAYS.firstOrNull { it.first == dayOfWeek }?.second ?: "Sun"
    }
}

object AutoBackupStore {
    private const val PREFS_NAME = "cyclestreak_auto_backup"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_FREQUENCY = "frequency"
    private const val KEY_HOUR = "hour"
    private const val KEY_MINUTE = "minute"
    private const val KEY_DAY_OF_WEEK = "day_of_week"
    private const val KEY_FORMAT = "format"
    private const val KEY_TREE_URI = "tree_uri"
    private const val KEY_DISPLAY_FOLDER = "display_folder"
    private const val KEY_LAST_BACKUP_MILLIS = "last_backup_millis"
    private const val KEY_LAST_BACKUP_FILE = "last_backup_file"
    private const val KEY_LAST_BACKUP_STATUS = "last_backup_status"

    fun load(context: Context): AutoBackupConfig {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastMillisRaw = prefs.getLong(KEY_LAST_BACKUP_MILLIS, -1L)
        return AutoBackupConfig(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            frequency = AutoBackupFrequency.fromRaw(prefs.getString(KEY_FREQUENCY, null)),
            hour = prefs.getInt(KEY_HOUR, 23).coerceIn(0, 23),
            minute = prefs.getInt(KEY_MINUTE, 0).coerceIn(0, 59),
            dayOfWeek = prefs.getInt(KEY_DAY_OF_WEEK, Calendar.SUNDAY)
                .takeIf { it in Calendar.SUNDAY..Calendar.SATURDAY } ?: Calendar.SUNDAY,
            format = AutoBackupFormat.fromRaw(prefs.getString(KEY_FORMAT, null)),
            treeUriString = prefs.getString(KEY_TREE_URI, null)?.takeIf { it.isNotBlank() },
            displayFolderLabel = prefs.getString(KEY_DISPLAY_FOLDER, AutoBackupConfig.DEFAULT_FOLDER_PATH)
                ?.takeIf { it.isNotBlank() } ?: AutoBackupConfig.DEFAULT_FOLDER_PATH,
            lastBackupMillis = lastMillisRaw.takeIf { it > 0L },
            lastBackupFileName = prefs.getString(KEY_LAST_BACKUP_FILE, null)?.takeIf { it.isNotBlank() },
            lastBackupStatus = prefs.getString(KEY_LAST_BACKUP_STATUS, null)?.takeIf { it.isNotBlank() }
        )
    }

    fun save(context: Context, config: AutoBackupConfig) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_ENABLED, config.enabled)
            .putString(KEY_FREQUENCY, config.frequency.wireValue)
            .putInt(KEY_HOUR, config.hour.coerceIn(0, 23))
            .putInt(KEY_MINUTE, config.minute.coerceIn(0, 59))
            .putInt(KEY_DAY_OF_WEEK, config.dayOfWeek)
            .putString(KEY_FORMAT, config.format.wireValue)
            .putString(KEY_TREE_URI, config.treeUriString)
            .putString(KEY_DISPLAY_FOLDER, config.displayFolderLabel)
            .putLong(KEY_LAST_BACKUP_MILLIS, config.lastBackupMillis ?: -1L)
            .putString(KEY_LAST_BACKUP_FILE, config.lastBackupFileName)
            .putString(KEY_LAST_BACKUP_STATUS, config.lastBackupStatus)
            .apply()
    }
}
