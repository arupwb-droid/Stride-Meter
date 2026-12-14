package com.example.domain

import android.net.Uri
import java.util.Locale

data class OutdoorLapSummary(
  val lapId: Long,
  val date: String,
  val lapNumber: Int,
  val isCoveredByVehicle: Boolean,
  val steps: Long,
  val distanceMeters: Double,
  val kmCovered: Double,
  val caloriesKcal: Double?,
  val startTimestampMs: Long,
  val endTimestampMs: Long,
  val fromLocationLabel: String,
  val toLocationLabel: String,
  val routePoints: List<RoutePoint>,
  val googleMapsUri: Uri?,
  val movementMode: OutdoorMovementMode =
    if (isCoveredByVehicle) OutdoorMovementMode.CAR else OutdoorMovementMode.WALK,
) {
  val durationMs: Long
    get() = (endTimestampMs - startTimestampMs).coerceAtLeast(0L)

  val vehicleStatusLabel: String
    get() = movementMode.label
}

data class OutdoorLapTotals(
  val lapCount: Int,
  val totalSteps: Long,
  val totalKmCovered: Double,
  val totalCaloriesKcal: Double?,
  val totalDurationMs: Long,
)

/**
 * Pure domain rules for splitting outdoor trips into laps whenever stoppage time is at least
 * [STOPPAGE_SPLIT_THRESHOLD_MS] (2 minutes) or movement speed crosses speed categories:
 * - Walk: 1 to 5 km/h (< 6 km/h) -> shown if steps >= 150
 * - Rickshaw: 6 to 15 km/h (6 to < 16 km/h) -> shown if duration >= 2 minutes
 * - Car: 16 km/h or more (>= 16 km/h) -> shown if duration >= 2 minutes
 */
object OutdoorLapSplitter {
  const val STOPPAGE_SPLIT_THRESHOLD_MS: Long = 2L * 60L * 1000L // 2 minutes
  const val CAR_STOPPAGE_SPLIT_THRESHOLD_MS: Long = 2L * 60L * 1000L // 2 minutes
  const val MIN_VISIBLE_LAP_DURATION_MS: Long = 2L * 60L * 1000L // 2 minutes
  const val MIN_VISIBLE_LAP_WALK_STEPS: Long = 150L
  private val RAW_COORDS_REGEX = Regex("^-?\\d+(\\.\\d+)?\\s*,\\s*-?\\d+(\\.\\d+)?$")

  fun shouldStartNewLap(
    lastMovementTimestampMs: Long?,
    nowMs: Long,
    thresholdMs: Long = STOPPAGE_SPLIT_THRESHOLD_MS,
  ): Boolean {
    if (lastMovementTimestampMs == null || lastMovementTimestampMs <= 0L) return true
    return (nowMs - lastMovementTimestampMs) >= thresholdMs
  }

  fun shouldStartNewLapForMode(
    @Suppress("UNUSED_PARAMETER") latestPrimaryActivityType: String?,
    lastMovementTimestampMs: Long?,
    nowMs: Long,
  ): Boolean {
    return shouldStartNewLap(lastMovementTimestampMs, nowMs, STOPPAGE_SPLIT_THRESHOLD_MS)
  }

  fun isLapLongEnoughToDisplay(
    startTimestampMs: Long,
    endTimestampMs: Long,
    minDurationMs: Long = MIN_VISIBLE_LAP_DURATION_MS,
  ): Boolean {
    return (endTimestampMs - startTimestampMs) >= minDurationMs
  }

  fun isLapEligibleToDisplay(
    lap: OutdoorLapSummary,
    minDurationMs: Long = MIN_VISIBLE_LAP_DURATION_MS,
    minWalkSteps: Long = MIN_VISIBLE_LAP_WALK_STEPS,
  ): Boolean {
    return if (lap.isCoveredByVehicle) {
      isVehicleLapEligibleToDisplay(lap, minDurationMs)
    } else {
      isWalkLapEligibleToDisplay(lap, minDurationMs, minWalkSteps)
    }
  }

  fun isWalkLapEligibleToDisplay(
    lap: OutdoorLapSummary,
    @Suppress("UNUSED_PARAMETER") minDurationMs: Long = MIN_VISIBLE_LAP_DURATION_MS,
    minWalkSteps: Long = MIN_VISIBLE_LAP_WALK_STEPS,
  ): Boolean {
    if (lap.isCoveredByVehicle) return false
    return lap.steps >= minWalkSteps
  }

  fun isVehicleLapEligibleToDisplay(
    lap: OutdoorLapSummary,
    minDurationMs: Long = MIN_VISIBLE_LAP_DURATION_MS,
  ): Boolean {
    if (!lap.isCoveredByVehicle) return false
    return isLapLongEnoughToDisplay(lap.startTimestampMs, lap.endTimestampMs, minDurationMs)
  }

  fun filterWalkLaps(
    laps: List<OutdoorLapSummary>,
    minDurationMs: Long = MIN_VISIBLE_LAP_DURATION_MS,
    minWalkSteps: Long = MIN_VISIBLE_LAP_WALK_STEPS,
  ): List<OutdoorLapSummary> {
    return mergeContinuousSameModeLaps(laps).filter {
      isWalkLapEligibleToDisplay(it, minDurationMs, minWalkSteps)
    }
  }

  fun filterVehicleLaps(
    laps: List<OutdoorLapSummary>,
    minDurationMs: Long = MIN_VISIBLE_LAP_DURATION_MS,
  ): List<OutdoorLapSummary> {
    return mergeContinuousSameModeLaps(laps).filter {
      isVehicleLapEligibleToDisplay(it, minDurationMs)
    }
  }

  /**
   * Combines consecutive laps of the exact same movement mode (Walk, Rickshaw, or Car) when the
   * break between them is strictly less than [maxBreakMs] (2 minutes). Laps separated by another
   * speed category or by a break of 2 minutes or more remain separate laps.
   */
  fun mergeContinuousSameModeLaps(
    laps: List<OutdoorLapSummary>,
    maxBreakMs: Long = STOPPAGE_SPLIT_THRESHOLD_MS,
  ): List<OutdoorLapSummary> {
    if (laps.size <= 1) return laps
    val sorted = laps.sortedBy { it.startTimestampMs }
    val merged = mutableListOf<OutdoorLapSummary>()
    for (next in sorted) {
      val prev = merged.lastOrNull()
      if (
        prev != null &&
          prev.movementMode == next.movementMode &&
          (next.startTimestampMs - prev.endTimestampMs) < maxBreakMs
      ) {
        val totalDistance = prev.distanceMeters + next.distanceMeters
        val combinedPoints =
          (prev.routePoints + next.routePoints)
            .distinctBy { it.timestampMs }
            .sortedBy { it.timestampMs }
        val resolvedFrom =
          if (!isPlaceholderOrUnresolvedPlace(prev.fromLocationLabel)) prev.fromLocationLabel
          else next.fromLocationLabel
        val resolvedTo =
          if (!isPlaceholderOrUnresolvedPlace(next.toLocationLabel)) next.toLocationLabel
          else prev.toLocationLabel
        val mergedUri =
          runCatching {
            GoogleMapsRouteUrlBuilder.buildLapMovementUri(
              lapPoints = combinedPoints,
              fromLat = combinedPoints.firstOrNull()?.latitude,
              fromLng = combinedPoints.firstOrNull()?.longitude,
              toLat = combinedPoints.lastOrNull()?.latitude,
              toLng = combinedPoints.lastOrNull()?.longitude,
            )
          }.getOrNull() ?: next.googleMapsUri ?: prev.googleMapsUri
        val mergedCalories =
          if (prev.caloriesKcal != null || next.caloriesKcal != null) {
            (prev.caloriesKcal ?: 0.0) + (next.caloriesKcal ?: 0.0)
          } else {
            null
          }

        merged[merged.lastIndex] =
          prev.copy(
            steps = prev.steps + next.steps,
            distanceMeters = totalDistance,
            kmCovered = totalDistance / 1000.0,
            caloriesKcal = mergedCalories,
            startTimestampMs = minOf(prev.startTimestampMs, next.startTimestampMs),
            endTimestampMs = maxOf(prev.endTimestampMs, next.endTimestampMs),
            fromLocationLabel = resolvedFrom,
            toLocationLabel = resolvedTo,
            routePoints = combinedPoints,
            googleMapsUri = mergedUri,
          )
      } else {
        merged.add(next)
      }
    }
    return merged
  }

  fun mergeContinuousCarLaps(
    laps: List<OutdoorLapSummary>,
    maxBreakMs: Long = CAR_STOPPAGE_SPLIT_THRESHOLD_MS,
  ): List<OutdoorLapSummary> = mergeContinuousSameModeLaps(laps, maxBreakMs)

  fun computeTotals(laps: List<OutdoorLapSummary>): OutdoorLapTotals {
    val caloriesValues = laps.mapNotNull { it.caloriesKcal }
    return OutdoorLapTotals(
      lapCount = laps.size,
      totalSteps = laps.sumOf { it.steps },
      totalKmCovered = laps.sumOf { it.kmCovered },
      totalCaloriesKcal = if (caloriesValues.isNotEmpty()) caloriesValues.sum() else null,
      totalDurationMs = laps.sumOf { it.durationMs },
    )
  }

  fun computeLapDistanceMeters(
    walkSteps: Long,
    walkGpsDistanceMeters: Double,
    vehicleGpsDistanceMeters: Double,
    heightCm: Double?,
    isVehicle: Boolean,
  ): Double {
    if (isVehicle) {
      return vehicleGpsDistanceMeters.coerceAtLeast(0.0)
    }
    return if (walkGpsDistanceMeters > 0.0) {
      walkGpsDistanceMeters
    } else {
      FitnessCalculator.estimateDistanceMeters(walkSteps, heightCm, isRunning = false).meters
    }
  }

  fun classifySpeedMps(speedMps: Double): OutdoorMovementMode {
    return OutdoorMovementMode.fromSpeedMps(speedMps)
  }

  fun isVehicleSpeed(
    distanceMeters: Double,
    durationMs: Long,
    maxReportedSpeedMps: Double,
  ): Boolean {
    if (maxReportedSpeedMps >= OutdoorMovementDetector.IMMEDIATE_VEHICLE_SPEED_MPS) {
      return true
    }
    if (durationMs <= 0L || distanceMeters <= 0.0) return false
    val avgSpeedMps = distanceMeters / (durationMs / 1000.0)
    return avgSpeedMps >= OutdoorMovementDetector.MAX_WALK_SPEED_MPS
  }

  fun resolveLapMovementMode(
    primaryActivityType: String,
    isVehicleFlag: Boolean,
    distanceMeters: Double,
    durationMs: Long,
    maxReportedSpeedMps: Double,
  ): OutdoorMovementMode {
    val avgSpeedMps =
      if (durationMs >= 30_000L && distanceMeters > 50.0) {
        distanceMeters / (durationMs / 1000.0)
      } else {
        0.0
      }

    return when (primaryActivityType.uppercase(Locale.US)) {
      OutdoorMovementMode.CAR.name -> OutdoorMovementMode.CAR
      OutdoorMovementMode.RICKSHAW.name ->
        if (avgSpeedMps >= OutdoorMovementDetector.MAX_RICKSHAW_SPEED_MPS) OutdoorMovementMode.CAR
        else OutdoorMovementMode.RICKSHAW
      "VEHICLE" -> {
        when {
          avgSpeedMps >= OutdoorMovementDetector.MAX_RICKSHAW_SPEED_MPS -> OutdoorMovementMode.CAR
          avgSpeedMps >= OutdoorMovementDetector.MAX_WALK_SPEED_MPS -> OutdoorMovementMode.RICKSHAW
          maxReportedSpeedMps >= OutdoorMovementDetector.MAX_RICKSHAW_SPEED_MPS -> OutdoorMovementMode.CAR
          else -> OutdoorMovementMode.RICKSHAW
        }
      }
      else -> {
        when {
          avgSpeedMps >= OutdoorMovementDetector.MAX_RICKSHAW_SPEED_MPS -> OutdoorMovementMode.CAR
          avgSpeedMps >= OutdoorMovementDetector.MAX_WALK_SPEED_MPS -> OutdoorMovementMode.RICKSHAW
          isVehicleFlag && maxReportedSpeedMps >= OutdoorMovementDetector.MAX_RICKSHAW_SPEED_MPS ->
            OutdoorMovementMode.CAR
          isVehicleFlag -> OutdoorMovementMode.RICKSHAW
          else -> OutdoorMovementMode.WALK
        }
      }
    }
  }

  fun looksLikeRawCoordinates(label: String?): Boolean {
    if (label.isNullOrBlank()) return false
    return RAW_COORDS_REGEX.matches(label.trim())
  }

  fun isPlaceholderOrUnresolvedPlace(label: String?): Boolean {
    if (label.isNullOrBlank()) return true
    val normalized = label.trim().lowercase(Locale.US)
    if (looksLikeRawCoordinates(normalized)) return true
    return normalized == "nearby google maps area" ||
      normalized == "finding place..." ||
      normalized == "resolving location..." ||
      normalized == "location unavailable" ||
      normalized == "gps off" ||
      normalized == "unknown"
  }

  fun formatShortCoords(latitude: Double, longitude: Double): String {
    return String.format(Locale.US, "%.4f, %.4f", latitude, longitude)
  }
}
