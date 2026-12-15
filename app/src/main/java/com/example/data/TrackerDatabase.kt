package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.domain.DateFormatter
import com.example.domain.DayOutcome
import com.example.domain.LoggedDayInput
import com.example.domain.PlanConfig
import com.example.domain.SessionMood
import com.example.domain.SessionTagPresets
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "tracker_plan")
data class PlanEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val name: String = "500 INR Bankroll",
    val currencySymbol: String = "₹",
    val startingBalance: Double = 500.0,
    val dailyTargetPct: Double = 3.0,
    val playBalancePct: Double = 6.0,
    val cycleDays: Int = 7,
    val totalDays: Int = 365,
    val bustRecoveryEnabled: Boolean = true,
    val bustRecoveryDays: Int = 7,
    val startDateMillis: Long = DateFormatter.todayUtcMidnightMillis(),
    val completionDateEnabled: Boolean = true,
    val tiltGuardrailEnabled: Boolean = true,
    val maxDailyBusts: Int = 2,
    val dailyReminderEnabled: Boolean = false,
    val reminderHour: Int = 20,
    val reminderMinute: Int = 0,
    val streakSaverEnabled: Boolean = true,
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    fun toPlanConfig(): PlanConfig = PlanConfig(
        name = name.ifBlank { "500 INR Bankroll" },
        currencySymbol = currencySymbol.ifBlank { "₹" },
        startingBalance = startingBalance.coerceIn(0.01, 1_000_000_000_000.0),
        dailyTargetPct = dailyTargetPct.coerceIn(0.01, 500.0),
        playBalancePct = playBalancePct.coerceIn(0.01, 100.0),
        cycleDays = cycleDays.coerceIn(1, 365),
        totalDays = totalDays.coerceIn(1, 1000),
        bustRecoveryEnabled = bustRecoveryEnabled,
        bustRecoveryDays = bustRecoveryDays.coerceIn(2, 30),
        startDateMillis = if (startDateMillis > 0L) startDateMillis else DateFormatter.todayUtcMidnightMillis(),
        completionDateEnabled = completionDateEnabled,
        tiltGuardrailEnabled = tiltGuardrailEnabled,
        maxDailyBusts = maxDailyBusts.coerceIn(1, 5),
        dailyReminderEnabled = dailyReminderEnabled,
        reminderHour = reminderHour.coerceIn(0, 23),
        reminderMinute = reminderMinute.coerceIn(0, 59),
        streakSaverEnabled = streakSaverEnabled
    )

    companion object {
        const val SINGLETON_ID = 1

        fun fromConfig(config: PlanConfig): PlanEntity = PlanEntity(
            id = SINGLETON_ID,
            name = config.name.trim().ifBlank { "500 INR Bankroll" },
            currencySymbol = config.currencySymbol.trim().ifBlank { "₹" },
            startingBalance = config.startingBalance,
            dailyTargetPct = config.dailyTargetPct,
            playBalancePct = config.playBalancePct,
            cycleDays = config.cycleDays,
            totalDays = config.totalDays,
            bustRecoveryEnabled = config.bustRecoveryEnabled,
            bustRecoveryDays = config.bustRecoveryDays.coerceIn(2, 30),
            startDateMillis = if (config.startDateMillis > 0L) {
                DateFormatter.normalizeToUtcMidnight(config.startDateMillis)
            } else {
                DateFormatter.todayUtcMidnightMillis()
            },
            completionDateEnabled = config.completionDateEnabled,
            tiltGuardrailEnabled = config.tiltGuardrailEnabled,
            maxDailyBusts = config.maxDailyBusts.coerceIn(1, 5),
            dailyReminderEnabled = config.dailyReminderEnabled,
            reminderHour = config.reminderHour.coerceIn(0, 23),
            reminderMinute = config.reminderMinute.coerceIn(0, 59),
            streakSaverEnabled = config.streakSaverEnabled,
            updatedAtMillis = System.currentTimeMillis()
        )
    }
}

@Entity(tableName = "day_entries")
data class DayEntryEntity(
    @PrimaryKey val dayNumber: Int,
    val outcome: String,
    val note: String? = null,
    val mood: String? = null,
    val tags: String? = null,
    val customPct: Double? = null,
    val customBalance: Double? = null,
    val completedDateMillis: Long? = null,
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    fun toLoggedDayInput(): LoggedDayInput? {
        val parsed = DayOutcome.fromRaw(outcome) ?: return null
        if (dayNumber !in 1..1000) return null
        return LoggedDayInput(
            dayNumber = dayNumber,
            outcome = parsed,
            note = note?.takeIf { it.isNotBlank() },
            mood = SessionMood.fromRaw(mood),
            tags = SessionTagPresets.parseCsvTags(tags),
            customPct = customPct,
            customBalance = customBalance,
            completedDateMillis = completedDateMillis
        )
    }
}

@Dao
interface TrackerDao {
    @Query("SELECT * FROM tracker_plan WHERE id = 1 LIMIT 1")
    fun observePlan(): Flow<PlanEntity?>

    @Query("SELECT * FROM tracker_plan WHERE id = 1 LIMIT 1")
    suspend fun getPlanOnce(): PlanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlan(plan: PlanEntity)

    @Query("SELECT * FROM day_entries ORDER BY dayNumber ASC")
    fun observeDayEntries(): Flow<List<DayEntryEntity>>

    @Query("SELECT * FROM day_entries ORDER BY dayNumber ASC")
    suspend fun getAllDayEntriesOnce(): List<DayEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDayEntry(entry: DayEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAllDayEntries(entries: List<DayEntryEntity>)

    @Query("DELETE FROM day_entries WHERE dayNumber = :dayNumber")
    suspend fun deleteDayEntry(dayNumber: Int)

    @Query("DELETE FROM day_entries")
    suspend fun deleteAllDayEntries()

    @Transaction
    suspend fun replaceFromImport(plan: PlanEntity?, entries: List<DayEntryEntity>) {
        if (plan != null) {
            upsertPlan(plan)
        }
        deleteAllDayEntries()
        if (entries.isNotEmpty()) {
            upsertAllDayEntries(entries)
        }
    }
}

@Database(
    entities = [PlanEntity::class, DayEntryEntity::class],
    version = 4,
    exportSchema = false
)
abstract class TrackerDatabase : RoomDatabase() {
    abstract fun trackerDao(): TrackerDao

    companion object {
        @Volatile
        private var INSTANCE: TrackerDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE day_entries ADD COLUMN customPct REAL")
                db.execSQL("ALTER TABLE day_entries ADD COLUMN customBalance REAL")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracker_plan ADD COLUMN bustRecoveryEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE tracker_plan ADD COLUMN bustRecoveryDays INTEGER NOT NULL DEFAULT 7")
                db.execSQL("ALTER TABLE tracker_plan ADD COLUMN startDateMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tracker_plan ADD COLUMN completionDateEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE day_entries ADD COLUMN completedDateMillis INTEGER")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracker_plan ADD COLUMN tiltGuardrailEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE tracker_plan ADD COLUMN maxDailyBusts INTEGER NOT NULL DEFAULT 2")
                db.execSQL("ALTER TABLE tracker_plan ADD COLUMN dailyReminderEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tracker_plan ADD COLUMN reminderHour INTEGER NOT NULL DEFAULT 20")
                db.execSQL("ALTER TABLE tracker_plan ADD COLUMN reminderMinute INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tracker_plan ADD COLUMN streakSaverEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE day_entries ADD COLUMN mood TEXT")
                db.execSQL("ALTER TABLE day_entries ADD COLUMN tags TEXT")
            }
        }

        fun getInstance(context: Context): TrackerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TrackerDatabase::class.java,
                    "cyclestreak_local.db"
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
