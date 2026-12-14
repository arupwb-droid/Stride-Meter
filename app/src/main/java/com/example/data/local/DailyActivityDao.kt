package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DailyActivityDao {
  @Query("SELECT * FROM daily_activity WHERE date = :date LIMIT 1")
  fun observeByDate(date: String): Flow<DailyActivityEntity?>

  @Query("SELECT * FROM daily_activity WHERE date = :date LIMIT 1")
  suspend fun getByDate(date: String): DailyActivityEntity?

  @Query("SELECT * FROM daily_activity WHERE date BETWEEN :startDate AND :endDate ORDER BY date ASC")
  fun observeRange(startDate: String, endDate: String): Flow<List<DailyActivityEntity>>

  @Query("SELECT COUNT(*) FROM daily_activity")
  fun observeDayCount(): Flow<Int>

  @Query("SELECT * FROM daily_activity ORDER BY date DESC")
  suspend fun getAllSnapshot(): List<DailyActivityEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: DailyActivityEntity)

  @Query("DELETE FROM daily_activity")
  suspend fun deleteAll()
}
