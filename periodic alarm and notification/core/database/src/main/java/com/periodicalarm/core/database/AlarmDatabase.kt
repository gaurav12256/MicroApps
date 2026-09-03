package com.periodicalarm.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.periodicalarm.core.database.dao.AlarmDao
import com.periodicalarm.core.database.entity.AlarmEntity

@Database(
    entities = [AlarmEntity::class],
    version = 3,
    exportSchema = false,
)
abstract class AlarmDatabase : RoomDatabase() {
    abstract fun alarmDao(): AlarmDao
}

/**
 * v2 → v3: replace the single `hour`/`minute` pair with `times_of_day`, a comma-separated
 * list of minutes-since-midnight, so an alarm can ring up to three times a day.
 *
 * SQLite cannot drop columns portably on older Android versions, so the table is recreated
 * and the existing single time is carried over as a one-entry list. Written as a real
 * migration rather than a destructive one because the app has already shipped.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS alarms_new (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                label TEXT NOT NULL,
                times_of_day TEXT NOT NULL,
                gap_days INTEGER NOT NULL,
                start_date_epoch_day INTEGER NOT NULL,
                is_enabled INTEGER NOT NULL,
                next_alarm_time INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            INSERT INTO alarms_new (
                id, label, times_of_day, gap_days,
                start_date_epoch_day, is_enabled, next_alarm_time
            )
            SELECT
                id,
                label,
                CAST((hour * 60 + minute) AS TEXT),
                gap_days,
                start_date_epoch_day,
                is_enabled,
                next_alarm_time
            FROM alarms
            """.trimIndent()
        )

        db.execSQL("DROP TABLE alarms")
        db.execSQL("ALTER TABLE alarms_new RENAME TO alarms")
    }
}
