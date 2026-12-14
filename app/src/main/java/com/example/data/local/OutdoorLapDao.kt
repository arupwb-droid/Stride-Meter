package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface OutdoorLapDao {
  @Query("SELECT * FROM outdoor_laps WHERE date = :date ORDER BY lapNumber ASC")
  fun observeLapsForDate(date: String): Flow<List<OutdoorLapEntity>>

  @Query("SELECT * FROM outdoor_lap_points WHERE date = :date ORDER BY timestampMs ASC")
  fun observeLapPointsForDate(date: String): Flow<List<OutdoorLapPointEntity>>

  @Query("SELECT * FROM outdoor_laps WHERE date = :date ORDER BY lapNumber DESC LIMIT 1")
  suspend fun getLatestLapForDate(date: String): OutdoorLapEntity?

  @Query("SELECT * FROM outdoor_laps WHERE id = :lapId LIMIT 1")
  suspend fun getLapById(lapId: Long): OutdoorLapEntity?

  @Query("SELECT * FROM outdoor_lap_points WHERE lapId = :lapId ORDER BY timestampMs DESC LIMIT 1")
  suspend fun getLatestPointForLap(lapId: Long): OutdoorLapPointEntity?

  @Insert
  suspend fun insertLap(lap: OutdoorLapEntity): Long

  @Update
  suspend fun updateLap(lap: OutdoorLapEntity)

  @Query("UPDATE outdoor_laps SET fromLocationName = :name WHERE id = :lapId")
  suspend fun updateFromLocationName(lapId: Long, name: String)

  @Query("UPDATE outdoor_laps SET toLocationName = :name WHERE id = :lapId")
  suspend fun updateToLocationName(lapId: Long, name: String)

  @Insert
  suspend fun insertLapPoint(point: OutdoorLapPointEntity)

  @Query("DELETE FROM outdoor_laps WHERE date = :date")
  suspend fun deleteLapsForDate(date: String)

  @Query("DELETE FROM outdoor_lap_points WHERE date = :date")
  suspend fun deleteLapPointsForDate(date: String)

  @Query("DELETE FROM outdoor_laps")
  suspend fun deleteAllLaps()

  @Query("DELETE FROM outdoor_lap_points")
  suspend fun deleteAllLapPoints()
}
