package com.example.data

import android.location.Location
import com.example.data.local.DailyActivityDao
import com.example.data.local.DailyActivityEntity
import com.example.data.local.OutdoorLapDao
import com.example.data.local.OutdoorLapEntity
import com.example.data.local.OutdoorLapPointEntity
import com.example.data.local.OutdoorWalkPointDao
import com.example.data.local.OutdoorWalkPointEntity
import com.example.domain.DailyActivitySummary
import com.example.domain.DateUtil
import com.example.domain.FitnessCalculator
import com.example.domain.FitnessGoals
import com.example.domain.GoogleMapsRouteUrlBuilder
import com.example.domain.OutdoorActivityType
import com.example.domain.OutdoorLapSplitter
import com.example.domain.OutdoorLapSummary
import com.example.domain.OutdoorMovementMode
import com.example.domain.RoutePoint
import com.example.domain.SensorCheckpoint
import com.example.domain.StepDeltaCalculator
import com.example.domain.UserProfile
import com.example.sensor.LocationNameResolver
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class FitnessRepository(
  private val dao: DailyActivityDao,
  private val walkPointDao: OutdoorWalkPointDao,
  private val lapDao: OutdoorLapDao,
  private val prefs: UserPreferencesRepository,
  private val locationNameResolver: LocationNameResolver? = null,
) {
  private val sensorMutex = Mutex()
  private val walkPointMutex = Mutex()
  private val geocodeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val lastToGeocodeCoords = ConcurrentHashMap<Long, Pair<Double, Double>>()
  private val pendingFromGeocodes = ConcurrentHashMap.newKeySet<Long>()
  private val pendingToGeocodes = ConcurrentHashMap.newKeySet<Long>()
  private val resolvedAttemptFrom = ConcurrentHashMap.newKeySet<Long>()
  private val resolvedAttemptTo = ConcurrentHashMap.newKeySet<Long>()
  @Volatile private var autoDetectedOutdoorType: OutdoorActivityType? = null
  @Volatile private var autoDetectedVehicle: Boolean = false
  @Volatile private var latestKnownCoord: Pair<Double, Double>? = null

  fun setAutoDetectedOutdoorType(type: OutdoorActivityType?) {
    autoDetectedOutdoorType = if (type != null) OutdoorActivityType.WALK else null
    if (type != null) {
      autoDetectedVehicle = false
    }
  }

  fun setAutoDetectedVehicle(isVehicle: Boolean) {
    autoDetectedVehicle = isVehicle
    if (isVehicle) {
      autoDetectedOutdoorType = null
    }
  }

  fun updateLatestKnownCoordinate(latitude: Double, longitude: Double) {
    latestKnownCoord = latitude to longitude
  }

  fun observeTodaySummary(dateIso: String = DateUtil.todayIso()): Flow<DailyActivitySummary> {
    return combine(dao.observeByDate(dateIso), prefs.profileFlow, prefs.goalsFlow) {
      entity,
      profile,
      goals ->
      toSummary(dateIso, entity, profile, goals)
    }
  }

  fun observeRangeSummaries(
    startDate: String,
    endDate: String,
  ): Flow<List<DailyActivitySummary>> {
    return combine(dao.observeRange(startDate, endDate), prefs.profileFlow, prefs.goalsFlow) {
      entities,
      profile,
      goals ->
      val byDate = entities.associateBy { it.date }
      val result = mutableListOf<DailyActivitySummary>()
      var cursor = startDate
      var guard = 0
      while (cursor <= endDate && guard < 120) {
        result += toSummary(cursor, byDate[cursor], profile, goals)
        cursor = DateUtil.addDays(cursor, 1)
        guard++
      }
      result
    }
  }

  fun observeStoredDayCount(): Flow<Int> = dao.observeDayCount()

  suspend fun recordSensorSteps(
    sensorTotalSinceBoot: Long,
    nowMs: Long = System.currentTimeMillis(),
  ): Long = sensorMutex.withLock {
    val today = DateUtil.todayIso(nowMs)
    val existingToday = dao.getByDate(today)

    if (!prefs.isAppTrackingEnabled()) {
      return@withLock existingToday?.steps ?: 0L
    }

    val previousCheckpoint = prefs.getSensorCheckpoint()
    val reanchorNeeded = prefs.consumeReanchorFlag()

    if (reanchorNeeded) {
      val preservedSteps =
        if (previousCheckpoint != null && previousCheckpoint.date == today) {
          maxOf(previousCheckpoint.todaySteps, existingToday?.steps ?: 0L)
        } else {
          existingToday?.steps ?: 0L
        }
      val reanchored =
        SensorCheckpoint(
          date = today,
          lastSensorTotal = sensorTotalSinceBoot,
          todaySteps = preservedSteps,
        )
      prefs.saveSensorCheckpoint(reanchored, null)
      return@withLock preservedSteps
    }

    // Ensure checkpoint reflects existing persisted today steps if app restarted on same day
    val effectivePrevious =
      if (previousCheckpoint != null && previousCheckpoint.date == today && existingToday != null) {
        previousCheckpoint.copy(todaySteps = maxOf(previousCheckpoint.todaySteps, existingToday.steps))
      } else {
        previousCheckpoint
      }

    val updated = StepDeltaCalculator.applyReading(effectivePrevious, today, sensorTotalSinceBoot)
    val deltaSteps =
      if (effectivePrevious != null && effectivePrevious.date == today) {
        (updated.todaySteps - effectivePrevious.todaySteps).coerceAtLeast(0L)
      } else {
        0L
      }

    val currentMinuteBucket = nowMs / 60_000L
    val lastBucket = prefs.getLastActiveMinuteBucket()
    var activeMinutes = existingToday?.activeMinutes ?: 0
    var outdoorActiveMinutes = existingToday?.outdoorActiveMinutes ?: 0
    var nextBucketToSave: Long? = null

    val rawActiveOutdoor =
      if (autoDetectedVehicle) null else (prefs.getActiveOutdoorType() ?: autoDetectedOutdoorType)
    val isOutdoorWalkActive = rawActiveOutdoor != null
    var outdoorWalkSteps = existingToday?.outdoorWalkSteps ?: 0L
    val outdoorRunSteps = existingToday?.outdoorRunSteps ?: 0L

    if (deltaSteps > 0L) {
      val newMinuteTick = currentMinuteBucket != lastBucket
      if (newMinuteTick) {
        activeMinutes += 1
        nextBucketToSave = currentMinuteBucket
      }
      val cadenceFloor = FitnessCalculator.estimateActiveMinutes(updated.todaySteps)
      activeMinutes = maxOf(activeMinutes, cadenceFloor)

      if (isOutdoorWalkActive) {
        outdoorWalkSteps += deltaSteps
        if (newMinuteTick) outdoorActiveMinutes += 1
      }
      val outdoorFloor = FitnessCalculator.estimateActiveMinutes(outdoorWalkSteps + outdoorRunSteps)
      outdoorActiveMinutes = maxOf(outdoorActiveMinutes, outdoorFloor).coerceAtMost(activeMinutes)
    } else if (existingToday == null) {
      activeMinutes = 0
      outdoorActiveMinutes = 0
    }

    val entity =
      DailyActivityEntity(
        date = today,
        steps = updated.todaySteps,
        activeMinutes = activeMinutes,
        gpsDistanceMeters = existingToday?.gpsDistanceMeters ?: 0.0,
        lastUpdatedEpochMs = nowMs,
        lastSensorTotal = updated.lastSensorTotal,
        outdoorWalkSteps = outdoorWalkSteps,
        outdoorRunSteps = outdoorRunSteps,
        outdoorWalkDistanceMeters = existingToday?.outdoorWalkDistanceMeters ?: 0.0,
        outdoorRunDistanceMeters = existingToday?.outdoorRunDistanceMeters ?: 0.0,
        outdoorActiveMinutes = outdoorActiveMinutes,
      )
    dao.upsert(entity)
    prefs.saveSensorCheckpoint(updated, nextBucketToSave)

    if (deltaSteps > 0L && isOutdoorWalkActive) {
      val coord = latestKnownCoord
      val currentLap =
        getOrCreateCurrentLapLocked(
          date = today,
          movementMode = OutdoorMovementMode.WALK,
          nowMs = nowMs,
          seedLat = coord?.first,
          seedLng = coord?.second,
        )
      lapDao.updateLap(
        currentLap.copy(
          steps = currentLap.steps + deltaSteps,
          walkSteps = currentLap.walkSteps + deltaSteps,
          lastMovementTimestampMs = maxOf(currentLap.lastMovementTimestampMs, nowMs),
        )
      )
    }

    updated.todaySteps
  }

  /**
   * Allows manual walk logging when explicitly invoked by the user (e.g. when a device
   * lacks a hardware step sensor). Supports optional Outdoor Walk tagging.
   */
  suspend fun addManualWalk(
    additionalSteps: Long,
    additionalMinutes: Int,
    outdoorType: OutdoorActivityType? = null,
    nowMs: Long = System.currentTimeMillis(),
  ) = sensorMutex.withLock {
    if (additionalSteps <= 0L && additionalMinutes <= 0) return@withLock
    val today = DateUtil.todayIso(nowMs)
    val existing = dao.getByDate(today)
    val safeSteps = additionalSteps.coerceAtLeast(0L)
    val safeMins = additionalMinutes.coerceAtLeast(0)
    val newSteps = (existing?.steps ?: 0L) + safeSteps
    val newMinutes = (existing?.activeMinutes ?: 0) + safeMins
    val isOutdoorWalk = outdoorType != null

    val newWalkSteps =
      (existing?.outdoorWalkSteps ?: 0L) + if (isOutdoorWalk) safeSteps else 0L
    val existingRunSteps = existing?.outdoorRunSteps ?: 0L
    val newOutdoorMins =
      (existing?.outdoorActiveMinutes ?: 0) + if (isOutdoorWalk) safeMins else 0

    dao.upsert(
      DailyActivityEntity(
        date = today,
        steps = newSteps,
        activeMinutes = newMinutes,
        gpsDistanceMeters = existing?.gpsDistanceMeters ?: 0.0,
        lastUpdatedEpochMs = nowMs,
        lastSensorTotal = existing?.lastSensorTotal ?: -1L,
        outdoorWalkSteps = newWalkSteps,
        outdoorRunSteps = existingRunSteps,
        outdoorWalkDistanceMeters = existing?.outdoorWalkDistanceMeters ?: 0.0,
        outdoorRunDistanceMeters = existing?.outdoorRunDistanceMeters ?: 0.0,
        outdoorActiveMinutes = newOutdoorMins.coerceAtMost(newMinutes),
      )
    )
    val checkpoint = prefs.getSensorCheckpoint()
    if (checkpoint != null && checkpoint.date == today) {
      prefs.saveSensorCheckpoint(checkpoint.copy(todaySteps = newSteps), null)
    }

    if (isOutdoorWalk && (safeSteps > 0L || safeMins > 0)) {
      val coord = latestKnownCoord
      val manualStartMs = nowMs - (safeMins.toLong() * 60_000L)
      val currentLap =
        getOrCreateCurrentLapLocked(
          date = today,
          movementMode = OutdoorMovementMode.WALK,
          nowMs = nowMs,
          startTimestampOverrideMs = manualStartMs,
          seedLat = coord?.first,
          seedLng = coord?.second,
        )
      lapDao.updateLap(
        currentLap.copy(
          steps = currentLap.steps + safeSteps,
          walkSteps = currentLap.walkSteps + safeSteps,
          startTimestampMs = minOf(currentLap.startTimestampMs, manualStartMs),
          lastMovementTimestampMs = maxOf(currentLap.lastMovementTimestampMs, nowMs),
        )
      )
    }
  }

  suspend fun addGpsWalkDistance(
    metersDelta: Double,
    @Suppress("UNUSED_PARAMETER") activityType: OutdoorActivityType = OutdoorActivityType.WALK,
    nowMs: Long = System.currentTimeMillis(),
  ) = sensorMutex.withLock {
    if (metersDelta <= 0.0 || !prefs.isAppTrackingEnabled()) return@withLock
    val today = DateUtil.todayIso(nowMs)
    val existing = dao.getByDate(today)
    dao.upsert(
      DailyActivityEntity(
        date = today,
        steps = existing?.steps ?: 0L,
        activeMinutes = existing?.activeMinutes ?: 0,
        gpsDistanceMeters = (existing?.gpsDistanceMeters ?: 0.0) + metersDelta,
        lastUpdatedEpochMs = existing?.lastUpdatedEpochMs ?: nowMs,
        lastSensorTotal = existing?.lastSensorTotal ?: -1L,
        outdoorWalkSteps = existing?.outdoorWalkSteps ?: 0L,
        outdoorRunSteps = existing?.outdoorRunSteps ?: 0L,
        outdoorWalkDistanceMeters = (existing?.outdoorWalkDistanceMeters ?: 0.0) + metersDelta,
        outdoorRunDistanceMeters = existing?.outdoorRunDistanceMeters ?: 0.0,
        outdoorActiveMinutes = existing?.outdoorActiveMinutes ?: 0,
      )
    )

    val coord = latestKnownCoord
    val currentLap =
      getOrCreateCurrentLapLocked(
        date = today,
        movementMode = OutdoorMovementMode.WALK,
        nowMs = nowMs,
        seedLat = coord?.first,
        seedLng = coord?.second,
      )
    lapDao.updateLap(
      currentLap.copy(
        gpsDistanceMeters = currentLap.gpsDistanceMeters + metersDelta,
        walkGpsDistanceMeters = currentLap.walkGpsDistanceMeters + metersDelta,
        lastMovementTimestampMs = maxOf(currentLap.lastMovementTimestampMs, nowMs),
      )
    )
  }

  suspend fun recordOutdoorVehicleDistance(
    metersDelta: Double,
    speedMps: Double = 0.0,
    movementMode: OutdoorMovementMode = OutdoorMovementMode.fromSpeedMps(speedMps),
    nowMs: Long = System.currentTimeMillis(),
  ) = sensorMutex.withLock {
    if (metersDelta <= 0.0 || !prefs.isAppTrackingEnabled()) return@withLock
    val effectiveMode =
      if (movementMode.isVehicle) movementMode else OutdoorMovementMode.RICKSHAW
    val today = DateUtil.todayIso(nowMs)
    val coord = latestKnownCoord
    val currentLap =
      getOrCreateCurrentLapLocked(
        date = today,
        movementMode = effectiveMode,
        nowMs = nowMs,
        seedLat = coord?.first,
        seedLng = coord?.second,
      )
    val safeDelta = metersDelta.coerceAtLeast(0.0)
    lapDao.updateLap(
      currentLap.copy(
        primaryActivityType = effectiveMode.name,
        isVehicle = true,
        gpsDistanceMeters = currentLap.gpsDistanceMeters + safeDelta,
        vehicleGpsDistanceMeters = currentLap.vehicleGpsDistanceMeters + safeDelta,
        maxSpeedMps = maxOf(currentLap.maxSpeedMps, speedMps),
        lastMovementTimestampMs = maxOf(currentLap.lastMovementTimestampMs, nowMs),
      )
    )
  }

  fun observeTodayOutdoorWalkPoints(
    dateIso: String = DateUtil.todayIso()
  ): Flow<List<RoutePoint>> {
    return walkPointDao.observeWalkPointsForDate(dateIso).map { entities ->
      entities.map { entity ->
        RoutePoint(
          latitude = entity.latitude,
          longitude = entity.longitude,
          timestampMs = entity.timestampMs,
        )
      }
    }
  }

  suspend fun recordOutdoorWalkPoint(
    latitude: Double,
    longitude: Double,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    recordOutdoorWalkPoints(listOf(RoutePoint(latitude, longitude, nowMs)))
  }

  suspend fun recordOutdoorWalkPoints(points: List<RoutePoint>) = walkPointMutex.withLock {
    if (!prefs.isAppTrackingEnabled() || points.isEmpty()) return@withLock
    val sorted = points.sortedBy { it.timestampMs }
    var lastToday: String? = null
    var lastLat: Double? = null
    var lastLng: Double? = null

    for (pt in sorted) {
      val day = DateUtil.todayIso(pt.timestampMs)
      if (day != lastToday) {
        val latest = walkPointDao.getLatestForDate(day)
        lastToday = day
        lastLat = latest?.latitude
        lastLng = latest?.longitude
      }
      val prevLat = lastLat
      val prevLng = lastLng
      if (prevLat != null && prevLng != null) {
        val results = FloatArray(1)
        Location.distanceBetween(prevLat, prevLng, pt.latitude, pt.longitude, results)
        if (results[0] < MIN_SAVED_WALK_POINT_METERS) {
          continue
        }
      }
      walkPointDao.insert(
        OutdoorWalkPointEntity(
          date = day,
          latitude = pt.latitude,
          longitude = pt.longitude,
          timestampMs = pt.timestampMs,
        )
      )
      lastLat = pt.latitude
      lastLng = pt.longitude
    }
  }

  suspend fun clearTodayOutdoorWalkPoints(dateIso: String = DateUtil.todayIso()) =
    walkPointMutex.withLock { walkPointDao.deleteForDate(dateIso) }

  fun observeTodayOutdoorLaps(
    dateIso: String = DateUtil.todayIso()
  ): Flow<List<OutdoorLapSummary>> {
    return combine(
      lapDao.observeLapsForDate(dateIso),
      lapDao.observeLapPointsForDate(dateIso),
      prefs.profileFlow,
    ) { laps, points, profile ->
      val pointsByLap = points.groupBy { it.lapId }
      val mapped =
        laps.map { lap ->
          val lapPoints =
            pointsByLap[lap.id].orEmpty().map { pt ->
              RoutePoint(pt.latitude, pt.longitude, pt.timestampMs)
            }
          val durationMs = (lap.lastMovementTimestampMs - lap.startTimestampMs).coerceAtLeast(0L)
          val combinedWalkSteps = lap.walkSteps + lap.runSteps
          val combinedWalkGpsDist = lap.walkGpsDistanceMeters + lap.runGpsDistanceMeters
          val vehicleGpsDist =
            if (lap.vehicleGpsDistanceMeters > 0.0) lap.vehicleGpsDistanceMeters
            else if (lap.isVehicle) lap.gpsDistanceMeters
            else 0.0
          val movementMode =
            OutdoorLapSplitter.resolveLapMovementMode(
              primaryActivityType = lap.primaryActivityType,
              isVehicleFlag = lap.isVehicle,
              distanceMeters = maxOf(vehicleGpsDist, lap.gpsDistanceMeters),
              durationMs = durationMs,
              maxReportedSpeedMps = lap.maxSpeedMps,
            )
          val isCoveredByVehicle = movementMode.isVehicle

          val totalDist =
            OutdoorLapSplitter.computeLapDistanceMeters(
              walkSteps = combinedWalkSteps,
              walkGpsDistanceMeters = combinedWalkGpsDist,
              vehicleGpsDistanceMeters = maxOf(vehicleGpsDist, lap.gpsDistanceMeters),
              heightCm = profile.heightCm,
              isVehicle = isCoveredByVehicle,
            )
          val calories =
            if (isCoveredByVehicle || combinedWalkSteps <= 0L) {
              0.0
            } else {
              FitnessCalculator.estimateActiveCalories(
                  steps = combinedWalkSteps,
                  distanceMeters = totalDist,
                  weightKg = profile.weightKg,
                )
                .kcal
            }

          val needsFromResolve =
            OutdoorLapSplitter.isPlaceholderOrUnresolvedPlace(lap.fromLocationName)
          if (needsFromResolve && lap.fromLatitude != null && lap.fromLongitude != null) {
            if (resolvedAttemptFrom.add(lap.id)) {
              scheduleFromGeocode(lap.id, lap.fromLatitude, lap.fromLongitude)
            }
          }
          val fromLabel =
            when {
              !needsFromResolve -> lap.fromLocationName!!
              lap.fromLatitude != null && lap.fromLongitude != null -> "Finding place..."
              else -> "Location unavailable"
            }

          val needsToResolve =
            OutdoorLapSplitter.isPlaceholderOrUnresolvedPlace(lap.toLocationName)
          if (needsToResolve && lap.toLatitude != null && lap.toLongitude != null) {
            if (resolvedAttemptTo.add(lap.id)) {
              scheduleToGeocodeIfMoved(lap.id, lap.toLatitude, lap.toLongitude, force = true)
            }
          }
          val toLabel =
            when {
              !needsToResolve -> lap.toLocationName!!
              lap.toLatitude != null && lap.toLongitude != null -> "Finding place..."
              else -> "Location unavailable"
            }

          OutdoorLapSummary(
            lapId = lap.id,
            date = lap.date,
            lapNumber = lap.lapNumber,
            isCoveredByVehicle = isCoveredByVehicle,
            steps = if (isCoveredByVehicle) 0L else combinedWalkSteps.coerceAtLeast(lap.steps),
            distanceMeters = totalDist,
            kmCovered = totalDist / 1000.0,
            caloriesKcal = calories,
            startTimestampMs = lap.startTimestampMs,
            endTimestampMs = lap.lastMovementTimestampMs,
            fromLocationLabel = fromLabel,
            toLocationLabel = toLabel,
            routePoints = lapPoints,
            googleMapsUri =
              GoogleMapsRouteUrlBuilder.buildLapMovementUri(
                lapPoints = lapPoints,
                fromLat = lap.fromLatitude,
                fromLng = lap.fromLongitude,
                toLat = lap.toLatitude,
                toLng = lap.toLongitude,
              ),
            movementMode = movementMode,
          )
        }
      OutdoorLapSplitter.mergeContinuousSameModeLaps(mapped)
    }
  }

  suspend fun recordOutdoorLapPoints(
    points: List<RoutePoint>,
    movementMode: OutdoorMovementMode = OutdoorMovementMode.WALK,
    speedMps: Double = 0.0,
    isMovement: Boolean = true,
  ) = sensorMutex.withLock {
    if (!prefs.isAppTrackingEnabled() || points.isEmpty()) return@withLock
    val sorted = points.sortedBy { it.timestampMs }
    for (pt in sorted) {
      latestKnownCoord = pt.latitude to pt.longitude
      val day = DateUtil.todayIso(pt.timestampMs)
      val lap =
        getOrCreateCurrentLapLocked(
          date = day,
          movementMode = movementMode,
          nowMs = pt.timestampMs,
          seedLat = pt.latitude,
          seedLng = pt.longitude,
        )

      var updatedLap =
        lap.copy(
          primaryActivityType = movementMode.name,
          maxSpeedMps = maxOf(lap.maxSpeedMps, speedMps),
          isVehicle = lap.isVehicle || movementMode.isVehicle,
        )
      if (updatedLap.fromLatitude == null || updatedLap.fromLongitude == null) {
        updatedLap =
          updatedLap.copy(
            fromLatitude = pt.latitude,
            fromLongitude = pt.longitude,
          )
        scheduleFromGeocode(updatedLap.id, pt.latitude, pt.longitude)
      }

      val latestLapPt = lapDao.getLatestPointForLap(updatedLap.id)
      val shouldInsertPoint =
        if (latestLapPt == null) {
          true
        } else {
          val dist = FloatArray(1)
          Location.distanceBetween(
            latestLapPt.latitude,
            latestLapPt.longitude,
            pt.latitude,
            pt.longitude,
            dist,
          )
          dist[0] >= MIN_SAVED_WALK_POINT_METERS
        }

      if (shouldInsertPoint) {
        lapDao.insertLapPoint(
          OutdoorLapPointEntity(
            lapId = updatedLap.id,
            date = day,
            latitude = pt.latitude,
            longitude = pt.longitude,
            timestampMs = pt.timestampMs,
          )
        )
        updatedLap =
          updatedLap.copy(
            toLatitude = pt.latitude,
            toLongitude = pt.longitude,
            lastMovementTimestampMs =
              if (isMovement) maxOf(updatedLap.lastMovementTimestampMs, pt.timestampMs)
              else updatedLap.lastMovementTimestampMs,
          )
        scheduleToGeocodeIfMoved(
          lapId = updatedLap.id,
          latitude = pt.latitude,
          longitude = pt.longitude,
          force = OutdoorLapSplitter.isPlaceholderOrUnresolvedPlace(updatedLap.toLocationName),
        )
      } else if (isMovement) {
        updatedLap =
          updatedLap.copy(
            lastMovementTimestampMs = maxOf(updatedLap.lastMovementTimestampMs, pt.timestampMs)
          )
      }

      if (updatedLap != lap) {
        lapDao.updateLap(updatedLap)
      }
    }
  }

  private suspend fun getOrCreateCurrentLapLocked(
    date: String,
    movementMode: OutdoorMovementMode,
    nowMs: Long,
    startTimestampOverrideMs: Long? = null,
    seedLat: Double? = null,
    seedLng: Double? = null,
  ): OutdoorLapEntity {
    val latest = lapDao.getLatestLapForDate(date)
    if (
      latest != null &&
        !OutdoorLapSplitter.shouldStartNewLapForMode(
          latestPrimaryActivityType = latest.primaryActivityType,
          lastMovementTimestampMs = latest.lastMovementTimestampMs,
          nowMs = nowMs,
        ) &&
        latest.primaryActivityType.equals(movementMode.name, ignoreCase = true)
    ) {
      return latest
    }

    val nextNumber = (latest?.lapNumber ?: 0) + 1
    val startMs =
      if (startTimestampOverrideMs != null) minOf(startTimestampOverrideMs, nowMs) else nowMs
    val insertedId =
      lapDao.insertLap(
        OutdoorLapEntity(
          date = date,
          lapNumber = nextNumber,
          primaryActivityType = movementMode.name,
          isVehicle = movementMode.isVehicle,
          startTimestampMs = startMs,
          lastMovementTimestampMs = nowMs,
          fromLatitude = seedLat,
          fromLongitude = seedLng,
          toLatitude = seedLat,
          toLongitude = seedLng,
          fromLocationName = null,
          toLocationName = null,
        )
      )

    if (seedLat != null && seedLng != null) {
      lapDao.insertLapPoint(
        OutdoorLapPointEntity(
          lapId = insertedId,
          date = date,
          latitude = seedLat,
          longitude = seedLng,
          timestampMs = nowMs,
        )
      )
      scheduleFromGeocode(insertedId, seedLat, seedLng)
      scheduleToGeocodeIfMoved(insertedId, seedLat, seedLng)
    }
    return lapDao.getLapById(insertedId)!!
  }

  private fun scheduleFromGeocode(lapId: Long, latitude: Double, longitude: Double) {
    val resolver = locationNameResolver ?: return
    if (!pendingFromGeocodes.add(lapId)) return
    geocodeScope.launch {
      try {
        val label = resolveWithRetries(resolver, latitude, longitude)
        if (!label.isNullOrBlank()) {
          lapDao.updateFromLocationName(lapId, label)
        } else {
          resolvedAttemptFrom.remove(lapId)
        }
      } finally {
        pendingFromGeocodes.remove(lapId)
      }
    }
  }

  private fun scheduleToGeocodeIfMoved(
    lapId: Long,
    latitude: Double,
    longitude: Double,
    force: Boolean = false,
  ) {
    val resolver = locationNameResolver ?: return
    val prev = lastToGeocodeCoords[lapId]
    if (!force && prev != null) {
      val dist = FloatArray(1)
      Location.distanceBetween(prev.first, prev.second, latitude, longitude, dist)
      if (dist[0] < MIN_GEOCODE_MOVE_METERS) return
    }
    if (!pendingToGeocodes.add(lapId)) return
    lastToGeocodeCoords[lapId] = latitude to longitude
    geocodeScope.launch {
      try {
        val label = resolveWithRetries(resolver, latitude, longitude)
        if (!label.isNullOrBlank()) {
          lapDao.updateToLocationName(lapId, label)
        } else {
          lastToGeocodeCoords.remove(lapId)
          resolvedAttemptTo.remove(lapId)
        }
      } finally {
        pendingToGeocodes.remove(lapId)
      }
    }
  }

  private suspend fun resolveWithRetries(
    resolver: LocationNameResolver,
    latitude: Double,
    longitude: Double,
  ): String? {
    val retryDelays = longArrayOf(0L, 2_000L, 4_500L)
    for (waitMs in retryDelays) {
      if (waitMs > 0L) delay(waitMs)
      val label = resolver.resolvePlaceLabelOrNull(latitude, longitude)
      if (!label.isNullOrBlank() && !OutdoorLapSplitter.isPlaceholderOrUnresolvedPlace(label)) {
        return label
      }
    }
    return null
  }

  suspend fun deleteActivityHistoryOnly() = sensorMutex.withLock {
    dao.deleteAll()
    walkPointMutex.withLock { walkPointDao.deleteAll() }
    lapDao.deleteAllLapPoints()
    lapDao.deleteAllLaps()
    lastToGeocodeCoords.clear()
    pendingFromGeocodes.clear()
    pendingToGeocodes.clear()
    resolvedAttemptFrom.clear()
    resolvedAttemptTo.clear()
    prefs.clearSensorCheckpoint()
  }

  suspend fun deleteAllLocalData() = sensorMutex.withLock {
    dao.deleteAll()
    walkPointMutex.withLock { walkPointDao.deleteAll() }
    lapDao.deleteAllLapPoints()
    lapDao.deleteAllLaps()
    lastToGeocodeCoords.clear()
    pendingFromGeocodes.clear()
    pendingToGeocodes.clear()
    resolvedAttemptFrom.clear()
    resolvedAttemptTo.clear()
    prefs.resetAllProfileAndSetup()
  }

  companion object {
    private const val MIN_SAVED_WALK_POINT_METERS = 5f
    private const val MIN_GEOCODE_MOVE_METERS = 12f
  }

  suspend fun buildLocalExportCsv(): String {
    val rows = dao.getAllSnapshot()
    val header =
      "date,overall_steps,outdoor_walk_steps,outdoor_run_steps,active_minutes,outdoor_active_minutes,gps_distance_meters,last_updated_epoch_ms"
    val body =
      rows.joinToString("\n") { row ->
        "${row.date},${row.steps},${row.outdoorWalkSteps},${row.outdoorRunSteps},${row.activeMinutes},${row.outdoorActiveMinutes},${row.gpsDistanceMeters},${row.lastUpdatedEpochMs}"
      }
    return if (body.isBlank()) "$header\n" else "$header\n$body\n"
  }

  private fun toSummary(
    dateIso: String,
    entity: DailyActivityEntity?,
    profile: UserProfile,
    goals: FitnessGoals,
  ): DailyActivitySummary {
    val overallSteps = entity?.steps ?: 0L
    val outdoorWalkSteps = (entity?.outdoorWalkSteps ?: 0L).coerceAtMost(overallSteps)
    val outdoorRunSteps =
      (entity?.outdoorRunSteps ?: 0L).coerceAtMost((overallSteps - outdoorWalkSteps).coerceAtLeast(0L))
    val totalOutdoorSteps = outdoorWalkSteps + outdoorRunSteps
    val indoorSteps = (overallSteps - totalOutdoorSteps).coerceAtLeast(0L)

    // Indoor distance & calories (walking stride)
    val indoorDistEstimate =
      FitnessCalculator.estimateDistanceMeters(indoorSteps, profile.heightCm, isRunning = false)
    val indoorCalorieEstimate =
      FitnessCalculator.estimateActiveCalories(
        steps = indoorSteps,
        distanceMeters = indoorDistEstimate.meters,
        weightKg = profile.weightKg,
      )

    // Outdoor walk & run distances: prefer recorded GPS segment distance if > 0, else stride estimate
    val walkStrideDist =
      FitnessCalculator.estimateDistanceMeters(outdoorWalkSteps, profile.heightCm, isRunning = false)
        .meters
    val runStrideDist =
      FitnessCalculator.estimateDistanceMeters(outdoorRunSteps, profile.heightCm, isRunning = true)
        .meters
    val gpsWalkDist = entity?.outdoorWalkDistanceMeters ?: 0.0
    val gpsRunDist = entity?.outdoorRunDistanceMeters ?: 0.0
    val effectiveOutdoorWalkDist = if (gpsWalkDist > 0.0) gpsWalkDist else walkStrideDist
    val effectiveOutdoorRunDist = if (gpsRunDist > 0.0) gpsRunDist else runStrideDist
    val outdoorDistanceMeters = effectiveOutdoorWalkDist + effectiveOutdoorRunDist

    val outdoorWalkCalorieEstimate =
      FitnessCalculator.estimateActiveCalories(
        steps = outdoorWalkSteps,
        distanceMeters = effectiveOutdoorWalkDist,
        weightKg = profile.weightKg,
      )

    val outdoorCalorieEstimate =
      FitnessCalculator.estimateCombinedCalories(
        walkSteps = outdoorWalkSteps,
        walkDistanceMeters = effectiveOutdoorWalkDist,
        runSteps = outdoorRunSteps,
        runDistanceMeters = effectiveOutdoorRunDist,
        weightKg = profile.weightKg,
      )

    val overallDistanceMeters = indoorDistEstimate.meters + outdoorDistanceMeters
    val overallCaloriesKcal =
      if (indoorCalorieEstimate.kcal != null && outdoorCalorieEstimate.kcal != null) {
        indoorCalorieEstimate.kcal + outdoorCalorieEstimate.kcal
      } else {
        null
      }

    val totalActiveMinutes =
      entity?.activeMinutes ?: FitnessCalculator.estimateActiveMinutes(overallSteps)
    val outdoorActiveMinutes =
      (entity?.outdoorActiveMinutes ?: 0).coerceIn(0, totalActiveMinutes)
    val indoorActiveMinutes = (totalActiveMinutes - outdoorActiveMinutes).coerceAtLeast(0)

    return DailyActivitySummary(
      date = dateIso,
      steps = overallSteps,
      distanceMeters = overallDistanceMeters,
      isPersonalizedStride = indoorDistEstimate.isPersonalizedStride,
      caloriesKcal = overallCaloriesKcal,
      caloriesNote = indoorCalorieEstimate.reason,
      activeMinutes = totalActiveMinutes,
      gpsDistanceMeters = entity?.gpsDistanceMeters ?: 0.0,
      lastUpdatedEpochMs = entity?.lastUpdatedEpochMs?.takeIf { it > 0L },
      goalSteps = goals.dailySteps,
      goalActiveMinutes = goals.dailyActiveMinutes,
      outdoorWalkSteps = outdoorWalkSteps,
      outdoorRunSteps = outdoorRunSteps,
      outdoorWalkDistanceMeters = effectiveOutdoorWalkDist,
      outdoorWalkCaloriesKcal = outdoorWalkCalorieEstimate.kcal,
      outdoorDistanceMeters = outdoorDistanceMeters,
      outdoorCaloriesKcal = outdoorCalorieEstimate.kcal,
      outdoorActiveMinutes = outdoorActiveMinutes,
      indoorSteps = indoorSteps,
      indoorDistanceMeters = indoorDistEstimate.meters,
      indoorCaloriesKcal = indoorCalorieEstimate.kcal,
      indoorActiveMinutes = indoorActiveMinutes,
    )
  }
}
