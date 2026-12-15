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
        completionDateEnabled = completionDateEnabled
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
            updatedAtMillis = System.currentTimeMillis()
        )
    }
}

@Entity(tableName = "day_entries")
data class DayEntryEntity(
    @PrimaryKey val dayNumber: Int,
    val outcome: String,
    val note: String? = null,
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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlan(plan: PlanEntity)

    @Query("SELECT * FROM day_entries ORDER BY dayNumber ASC")
    fun observeDayEntries(): Flow<List<DayEntryEntity>>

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
    version = 3,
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

        fun getInstance(context: Context): TrackerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TrackerDatabase::class.java,
                    "cyclestreak_local.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
