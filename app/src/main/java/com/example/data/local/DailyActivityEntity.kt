package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "daily_activity")
data class DailyActivityEntity(
  @PrimaryKey val date: String, // ISO-8601 YYYY-MM-DD
  val steps: Long = 0L,
  val activeMinutes: Int = 0,
  val gpsDistanceMeters: Double = 0.0,
  val lastUpdatedEpochMs: Long = 0L,
  val lastSensorTotal: Long = -1L,
  val outdoorWalkSteps: Long = 0L,
  val outdoorRunSteps: Long = 0L,
  val outdoorWalkDistanceMeters: Double = 0.0,
  val outdoorRunDistanceMeters: Double = 0.0,
  val outdoorActiveMinutes: Int = 0,
)
