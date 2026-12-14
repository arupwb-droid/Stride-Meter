package com.example

import android.app.Application
import com.example.data.AiCoachRepository
import com.example.data.FitnessRepository
import com.example.data.UserPreferencesRepository
import com.example.data.local.StrideDatabase
import com.example.sensor.LocationNameResolver
import com.example.sensor.LocationWalkTracker
import com.example.sensor.StepSensorManager

class StrideApplication : Application() {
  val database: StrideDatabase by lazy { StrideDatabase.getInstance(this) }
  val preferencesRepository: UserPreferencesRepository by lazy {
    UserPreferencesRepository(this)
  }
  val aiCoachRepository: AiCoachRepository by lazy { AiCoachRepository() }
  val locationNameResolver: LocationNameResolver by lazy {
    LocationNameResolver(context = this, aiCoachRepository = aiCoachRepository)
  }
  val fitnessRepository: FitnessRepository by lazy {
    FitnessRepository(
      dao = database.dailyActivityDao(),
      walkPointDao = database.outdoorWalkPointDao(),
      lapDao = database.outdoorLapDao(),
      prefs = preferencesRepository,
      locationNameResolver = locationNameResolver,
    )
  }
  val stepSensorManager: StepSensorManager by lazy { StepSensorManager(this) }
  val locationWalkTracker: LocationWalkTracker by lazy { LocationWalkTracker(this) }
}
