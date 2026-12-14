package com.example.domain

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class StrideEstimate(
  val meters: Double,
  val isPersonalized: Boolean,
)

data class DistanceEstimate(
  val meters: Double,
  val isPersonalizedStride: Boolean,
)

data class CalorieEstimate(
  val kcal: Double?,
  val isAvailable: Boolean,
  val reason: String,
)

object FitnessCalculator {
  private const val DEFAULT_WALK_STRIDE_METERS = 0.74
  private const val DEFAULT_RUN_STRIDE_METERS = 1.10
  private const val HEIGHT_TO_WALK_STRIDE_FACTOR = 0.415
  private const val HEIGHT_TO_RUN_STRIDE_FACTOR = 0.65
  private const val NET_WALKING_KCAL_PER_KG_KM = 0.53
  private const val NET_RUNNING_KCAL_PER_KG_KM = 0.90
  private const val STEPS_PER_ACTIVE_MINUTE = 100.0
  private const val EARTH_RADIUS_METERS = 6_371_000.0

  fun estimateStrideMeters(heightCm: Double?): StrideEstimate {
    if (heightCm != null && heightCm in 80.0..250.0) {
      val meters = (heightCm / 100.0) * HEIGHT_TO_WALK_STRIDE_FACTOR
      return StrideEstimate(meters = meters, isPersonalized = true)
    }
    return StrideEstimate(meters = DEFAULT_WALK_STRIDE_METERS, isPersonalized = false)
  }

  fun estimateRunStrideMeters(heightCm: Double?): StrideEstimate {
    if (heightCm != null && heightCm in 80.0..250.0) {
      val meters = (heightCm / 100.0) * HEIGHT_TO_RUN_STRIDE_FACTOR
      return StrideEstimate(meters = meters, isPersonalized = true)
    }
    return StrideEstimate(meters = DEFAULT_RUN_STRIDE_METERS, isPersonalized = false)
  }

  fun estimateDistanceMeters(
    steps: Long,
    heightCm: Double?,
    isRunning: Boolean = false,
  ): DistanceEstimate {
    val safeSteps = steps.coerceAtLeast(0L)
    val stride = if (isRunning) estimateRunStrideMeters(heightCm) else estimateStrideMeters(heightCm)
    return DistanceEstimate(
      meters = safeSteps * stride.meters,
      isPersonalizedStride = stride.isPersonalized,
    )
  }

  fun estimateActiveMinutes(steps: Long): Int {
    val safeSteps = steps.coerceAtLeast(0L)
    if (safeSteps == 0L) return 0
    val minutes = (safeSteps / STEPS_PER_ACTIVE_MINUTE).toInt()
    return if (safeSteps >= 40L && minutes == 0) 1 else minutes
  }

  /**
   * Estimates net active calories burned from walking distance and body weight.
   * Returns null kcal when user weight is missing so the UI never fabricates calorie claims.
   */
  fun estimateActiveCalories(
    steps: Long,
    distanceMeters: Double,
    weightKg: Double?,
  ): CalorieEstimate {
    return estimateCombinedCalories(
      walkSteps = steps,
      walkDistanceMeters = distanceMeters,
      runSteps = 0L,
      runDistanceMeters = 0.0,
      weightKg = weightKg,
    )
  }

  /**
   * Estimates combined net active calories across walking and running segments.
   * Running uses a higher net metabolic cost (0.90 kcal/kg/km) than walking (0.53 kcal/kg/km).
   */
  fun estimateCombinedCalories(
    walkSteps: Long,
    walkDistanceMeters: Double,
    runSteps: Long,
    runDistanceMeters: Double,
    weightKg: Double?,
  ): CalorieEstimate {
    if (weightKg == null || weightKg !in 20.0..350.0) {
      return CalorieEstimate(
        kcal = null,
        isAvailable = false,
        reason = "Add weight in Profile to estimate active calories",
      )
    }
    val safeWalkSteps = walkSteps.coerceAtLeast(0L)
    val safeRunSteps = runSteps.coerceAtLeast(0L)
    val safeWalkDist = walkDistanceMeters.coerceAtLeast(0.0)
    val safeRunDist = runDistanceMeters.coerceAtLeast(0.0)

    if ((safeWalkSteps + safeRunSteps) == 0L && (safeWalkDist + safeRunDist) <= 0.0) {
      return CalorieEstimate(
        kcal = 0.0,
        isAvailable = true,
        reason = "Est. from weight & stride (not medical advice)",
      )
    }

    val walkKcal = NET_WALKING_KCAL_PER_KG_KM * weightKg * (safeWalkDist / 1000.0)
    val runKcal = NET_RUNNING_KCAL_PER_KG_KM * weightKg * (safeRunDist / 1000.0)
    val totalKcal = (walkKcal + runKcal).coerceAtLeast(0.0)
    return CalorieEstimate(
      kcal = totalKcal,
      isAvailable = true,
      reason = "Est. from weight & stride (not medical advice)",
    )
  }

  fun formatDistance(meters: Double, unitSystem: UnitSystem): String {
    val safeMeters = meters.coerceAtLeast(0.0)
    return when (unitSystem) {
      UnitSystem.METRIC -> {
        val km = safeMeters / 1000.0
        String.format(java.util.Locale.US, "%.2f km", km)
      }
      UnitSystem.IMPERIAL -> {
        val miles = safeMeters / 1609.344
        String.format(java.util.Locale.US, "%.2f mi", miles)
      }
    }
  }

  fun kgToLbs(kg: Double): Double = kg * 2.2046226218

  fun lbsToKg(lbs: Double): Double = lbs / 2.2046226218

  fun cmToFeetAndInches(cm: Double): Pair<Int, Int> {
    val totalInches = (cm / 2.54).roundToInt().coerceAtLeast(0)
    val feet = totalInches / 12
    val inches = totalInches % 12
    return feet to inches
  }

  fun feetAndInchesToCm(feet: Int, inches: Int): Double {
    val totalInches = (feet.coerceAtLeast(0) * 12) + inches.coerceIn(0, 11)
    return totalInches * 2.54
  }

  fun haversineDistanceMeters(
    lat1: Double,
    lon1: Double,
    lat2: Double,
    lon2: Double,
  ): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val rLat1 = Math.toRadians(lat1)
    val rLat2 = Math.toRadians(lat2)
    val a =
      sin(dLat / 2) * sin(dLat / 2) +
        cos(rLat1) * cos(rLat2) * sin(dLon / 2) * sin(dLon / 2)
    val c = 2 * atan2(sqrt(a), sqrt(1 - a))
    return EARTH_RADIUS_METERS * c
  }

  /**
   * Classifies outdoor movement from GPS speed (or displacement / elapsed time) into
   * Outdoor Walk (0.5..2.1 m/s), Outdoor Run (2.1..6.5 m/s), or null if stationary/driving.
   */
  fun classifyOutdoorMovement(
    reportedSpeedMps: Float?,
    deltaMeters: Double,
    elapsedSeconds: Double,
  ): OutdoorActivityType? {
    val speedMps =
      when {
        reportedSpeedMps != null && reportedSpeedMps > 0f -> reportedSpeedMps.toDouble()
        elapsedSeconds > 0.5 -> deltaMeters / elapsedSeconds
        else -> 0.0
      }

    return when {
      speedMps < 0.5 -> null // stationary or indoor drift
      speedMps <= 2.1 -> OutdoorActivityType.WALK // ~1.8 to 7.5 km/h
      speedMps <= 6.5 -> OutdoorActivityType.RUN // ~7.5 to 23.4 km/h
      else -> null // vehicle / transit speed ignored
    }
  }
}
