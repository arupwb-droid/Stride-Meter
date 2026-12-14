package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [
    DailyActivityEntity::class,
    OutdoorWalkPointEntity::class,
    OutdoorLapEntity::class,
    OutdoorLapPointEntity::class,
  ],
  version = 5,
  exportSchema = false,
)
abstract class StrideDatabase : RoomDatabase() {
  abstract fun dailyActivityDao(): DailyActivityDao

  abstract fun outdoorWalkPointDao(): OutdoorWalkPointDao

  abstract fun outdoorLapDao(): OutdoorLapDao

  companion object {
    @Volatile private var INSTANCE: StrideDatabase? = null

    val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "ALTER TABLE daily_activity ADD COLUMN outdoorWalkSteps INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL(
            "ALTER TABLE daily_activity ADD COLUMN outdoorRunSteps INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL(
            "ALTER TABLE daily_activity ADD COLUMN outdoorWalkDistanceMeters REAL NOT NULL DEFAULT 0.0"
          )
          db.execSQL(
            "ALTER TABLE daily_activity ADD COLUMN outdoorRunDistanceMeters REAL NOT NULL DEFAULT 0.0"
          )
          db.execSQL(
            "ALTER TABLE daily_activity ADD COLUMN outdoorActiveMinutes INTEGER NOT NULL DEFAULT 0"
          )
        }
      }

    val MIGRATION_2_3 =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS outdoor_walk_points (
              id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              date TEXT NOT NULL,
              latitude REAL NOT NULL,
              longitude REAL NOT NULL,
              timestampMs INTEGER NOT NULL
            )
            """
              .trimIndent()
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_outdoor_walk_points_date_timestampMs ON outdoor_walk_points(date, timestampMs)"
          )
        }
      }

    val MIGRATION_3_4 =
      object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS outdoor_laps (
              id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              date TEXT NOT NULL,
              lapNumber INTEGER NOT NULL,
              primaryActivityType TEXT NOT NULL,
              steps INTEGER NOT NULL DEFAULT 0,
              walkSteps INTEGER NOT NULL DEFAULT 0,
              runSteps INTEGER NOT NULL DEFAULT 0,
              gpsDistanceMeters REAL NOT NULL DEFAULT 0.0,
              walkGpsDistanceMeters REAL NOT NULL DEFAULT 0.0,
              runGpsDistanceMeters REAL NOT NULL DEFAULT 0.0,
              startTimestampMs INTEGER NOT NULL,
              lastMovementTimestampMs INTEGER NOT NULL,
              fromLatitude REAL,
              fromLongitude REAL,
              toLatitude REAL,
              toLongitude REAL,
              fromLocationName TEXT,
              toLocationName TEXT
            )
            """
              .trimIndent()
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_outdoor_laps_date_lapNumber ON outdoor_laps(date, lapNumber)"
          )
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS outdoor_lap_points (
              id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              lapId INTEGER NOT NULL,
              date TEXT NOT NULL,
              latitude REAL NOT NULL,
              longitude REAL NOT NULL,
              timestampMs INTEGER NOT NULL
            )
            """
              .trimIndent()
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_outdoor_lap_points_lapId_timestampMs ON outdoor_lap_points(lapId, timestampMs)"
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_outdoor_lap_points_date ON outdoor_lap_points(date)"
          )
        }
      }

    val MIGRATION_4_5 =
      object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE outdoor_laps ADD COLUMN isVehicle INTEGER NOT NULL DEFAULT 0")
          db.execSQL(
            "ALTER TABLE outdoor_laps ADD COLUMN vehicleGpsDistanceMeters REAL NOT NULL DEFAULT 0.0"
          )
          db.execSQL("ALTER TABLE outdoor_laps ADD COLUMN maxSpeedMps REAL NOT NULL DEFAULT 0.0")
        }
      }

    fun getInstance(context: Context): StrideDatabase {
      return INSTANCE
        ?: synchronized(this) {
          val instance =
            Room.databaseBuilder(
                context.applicationContext,
                StrideDatabase::class.java,
                "stride_activity.db",
              )
              .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
              .build()
          INSTANCE = instance
          instance
        }
    }
  }
}
