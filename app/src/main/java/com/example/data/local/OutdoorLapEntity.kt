package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "outdoor_laps",
  indices = [Index(value = ["date", "lapNumber"])],
)
data class OutdoorLapEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val date: String, // ISO-8601 YYYY-MM-DD
  val lapNumber: Int,
  val primaryActivityType: String, // "WALK" or "RUN"
  val steps: Long = 0L,
  val walkSteps: Long = 0L,
  val runSteps: Long = 0L,
  val gpsDistanceMeters: Double = 0.0,
  val walkGpsDistanceMeters: Double = 0.0,
  val runGpsDistanceMeters: Double = 0.0,
  val startTimestampMs: Long,
  val lastMovementTimestampMs: Long,
  val fromLatitude: Double? = null,
  val fromLongitude: Double? = null,
  val toLatitude: Double? = null,
  val toLongitude: Double? = null,
  val fromLocationName: String? = null,
  val toLocationName: String? = null,
  val isVehicle: Boolean = false,
  val vehicleGpsDistanceMeters: Double = 0.0,
  val maxSpeedMps: Double = 0.0,
)

@Entity(
  tableName = "outdoor_lap_points",
  indices = [Index(value = ["lapId", "timestampMs"]), Index(value = ["date"])],
)
data class OutdoorLapPointEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val lapId: Long,
  val date: String,
  val latitude: Double,
  val longitude: Double,
  val timestampMs: Long,
)
