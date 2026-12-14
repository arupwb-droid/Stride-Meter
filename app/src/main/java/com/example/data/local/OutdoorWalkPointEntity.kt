package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "outdoor_walk_points",
  indices = [Index(value = ["date", "timestampMs"])],
)
data class OutdoorWalkPointEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val date: String, // ISO-8601 YYYY-MM-DD
  val latitude: Double,
  val longitude: Double,
  val timestampMs: Long,
)
