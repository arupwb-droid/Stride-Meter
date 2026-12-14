package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface OutdoorWalkPointDao {
  @Query("SELECT * FROM outdoor_walk_points WHERE date = :date ORDER BY timestampMs ASC")
  fun observeWalkPointsForDate(date: String): Flow<List<OutdoorWalkPointEntity>>

  @Query("SELECT * FROM outdoor_walk_points WHERE date = :date ORDER BY timestampMs DESC LIMIT 1")
  suspend fun getLatestForDate(date: String): OutdoorWalkPointEntity?

  @Insert
  suspend fun insert(point: OutdoorWalkPointEntity)

  @Query("DELETE FROM outdoor_walk_points WHERE date = :date")
  suspend fun deleteForDate(date: String)

  @Query("DELETE FROM outdoor_walk_points")
  suspend fun deleteAll()
}
