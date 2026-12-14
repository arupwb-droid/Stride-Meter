package com.example.domain

import java.util.Locale

data class LocationSample(
  val latitude: Double,
  val longitude: Double,
  val accuracyMeters: Float?,
  val reportedSpeedMps: Float?,
  val timestampMs: Long,
)

enum class MovementTrackingStage {
  IDLE,
  POOR_GPS_SIGNAL,
  CONFIRMING,
  ACTIVE,
}

enum class OutdoorMovementMode(val label: String, val isVehicle: Boolean) {
  WALK("Walk", isVehicle = false),
  RICKSHAW("Rickshaw", isVehicle = true),
  CAR("Car", isVehicle = true);

  companion object {
    fun fromSpeedMps(speedMps: Double): OutdoorMovementMode {
      val speedKmh = speedMps * 3.6
      return when {
        speedKmh < OutdoorMovementDetector.RICKSHAW_MIN_SPEED_KMH -> WALK
        speedKmh < OutdoorMovementDetector.CAR_MIN_SPEED_KMH -> RICKSHAW
        else -> CAR
      }
    }
  }
}

data class MovementDetectionResult(
  val stage: MovementTrackingStage,
  val activeType: OutdoorActivityType?,
  val movementMode: OutdoorMovementMode? = null,
  val acceptedDistanceMeters: Double,
  val effectiveSpeedMps: Double,
  val statusMessage: String,
  val confirmedWalkTrail: List<LocationSample> = emptyList(),
  val confirmedLapTrail: List<LocationSample> = emptyList(),
)

/**
 * Pure state machine that evaluates GPS signal quality, displacement, and velocity
 * to distinguish:
 * - Walk: 1 to 5 km/h (< 6 km/h)
 * - Vehicle (Rickshaw): 6 to 15 km/h (6 to < 16 km/h)
 * - Vehicle (Car): 16 km/h or more (>= 16 km/h)
 *
 * Splits into a separate lap whenever sustained movement crosses speed categories
 * (even with < 2 min break) or when stoppage lasts 2 minutes or more.
 */
class OutdoorMovementDetector {
  private var lastGoodFix: LocationSample? = null
  private var lastOutdoorMovementMs: Long = 0L

  private var activeMode: OutdoorMovementMode? = null
  private var candidateMode: OutdoorMovementMode? = null
  private var candidateCount: Int = 0
  private var candidateStartMs: Long = 0L
  private var candidateDistanceMeters: Double = 0.0
  private val pendingSamples = mutableListOf<LocationSample>()
  private var pendingSwitchMode: OutdoorMovementMode? = null
  private var modeSwitchCount: Int = 0
  private var pendingSwitchStartMs: Long = 0L
  private val pendingSwitchSamples = mutableListOf<LocationSample>()

  fun reset() {
    lastGoodFix = null
    lastOutdoorMovementMs = 0L
    activeMode = null
    candidateMode = null
    candidateCount = 0
    candidateStartMs = 0L
    candidateDistanceMeters = 0.0
    pendingSamples.clear()
    pendingSwitchMode = null
    modeSwitchCount = 0
    pendingSwitchStartMs = 0L
    pendingSwitchSamples.clear()
  }

  fun onSample(sample: LocationSample): MovementDetectionResult {
    val accuracy = sample.accuracyMeters
    if (accuracy == null || accuracy > MAX_ACCEPTABLE_ACCURACY_METERS) {
      checkTimeout(sample.timestampMs)
      val accLabel = accuracy?.toInt()?.let { "${it}m" } ?: "weak"
      val currentMode = activeMode
      return MovementDetectionResult(
        stage = if (currentMode != null) MovementTrackingStage.ACTIVE else MovementTrackingStage.POOR_GPS_SIGNAL,
        activeType = currentMode.toOutdoorActivityType(),
        movementMode = currentMode,
        acceptedDistanceMeters = 0.0,
        effectiveSpeedMps = 0.0,
        statusMessage =
          if (currentMode != null) {
            "Auto-detected: ${currentMode.label} • Weak GPS signal ($accLabel)"
          } else {
            "Auto GPS standby • Waiting for clear outdoor signal ($accLabel)"
          },
      )
    }

    val previous = lastGoodFix
    if (previous == null) {
      lastGoodFix = sample
      pendingSamples.clear()
      pendingSamples.add(sample)
      return MovementDetectionResult(
        stage = if (activeMode != null) MovementTrackingStage.ACTIVE else MovementTrackingStage.IDLE,
        activeType = activeMode.toOutdoorActivityType(),
        movementMode = activeMode,
        acceptedDistanceMeters = 0.0,
        effectiveSpeedMps = 0.0,
        statusMessage = "Auto GPS active • Signal locked (${accuracy.toInt()}m), waiting for movement",
      )
    }

    val elapsedMs = sample.timestampMs - previous.timestampMs
    if (elapsedMs < MIN_INTERVAL_MS) {
      return MovementDetectionResult(
        stage =
          when {
            activeMode != null -> MovementTrackingStage.ACTIVE
            candidateCount > 0 -> MovementTrackingStage.CONFIRMING
            else -> MovementTrackingStage.IDLE
          },
        activeType = activeMode.toOutdoorActivityType(),
        movementMode = activeMode,
        acceptedDistanceMeters = 0.0,
        effectiveSpeedMps = 0.0,
        statusMessage = "Auto GPS active • Monitoring velocity (${accuracy.toInt()}m)",
      )
    }

    val deltaMeters =
      FitnessCalculator.haversineDistanceMeters(
        previous.latitude,
        previous.longitude,
        sample.latitude,
        sample.longitude,
      )
    val elapsedSecForJump = (elapsedMs / 1000.0).coerceAtLeast(1.0)
    val maxPlausibleMeters = maxOf(MAX_PLAUSIBLE_JUMP_METERS, elapsedSecForJump * 60.0)
    if (deltaMeters > maxPlausibleMeters) {
      lastGoodFix = sample
      candidateCount = 0
      candidateMode = null
      candidateDistanceMeters = 0.0
      pendingSamples.clear()
      pendingSwitchMode = null
      modeSwitchCount = 0
      pendingSwitchStartMs = 0L
      pendingSwitchSamples.clear()
      pendingSamples.add(sample)
      return MovementDetectionResult(
        stage = if (activeMode != null) MovementTrackingStage.ACTIVE else MovementTrackingStage.IDLE,
        activeType = activeMode.toOutdoorActivityType(),
        movementMode = activeMode,
        acceptedDistanceMeters = 0.0,
        effectiveSpeedMps = 0.0,
        statusMessage = "Auto GPS active • Recalibrating position",
      )
    }

    val elapsedSec = elapsedMs / 1000.0
    val displacementSpeed = deltaMeters / elapsedSec
    val effectiveSpeed =
      if (sample.reportedSpeedMps != null && sample.reportedSpeedMps > 0f) {
        sample.reportedSpeedMps.toDouble()
      } else {
        displacementSpeed
      }

    // Stationary or indoor jitter check
    val hasReliableMovement =
      effectiveSpeed >= MIN_OUTDOOR_SPEED_MPS &&
        (deltaMeters >= MIN_STEP_DELTA_METERS || (sample.reportedSpeedMps ?: 0f) >= 0.6f)
    if (!hasReliableMovement) {
      checkTimeout(sample.timestampMs)
      val currentMode = activeMode
      return MovementDetectionResult(
        stage = if (currentMode != null) MovementTrackingStage.ACTIVE else MovementTrackingStage.IDLE,
        activeType = currentMode.toOutdoorActivityType(),
        movementMode = currentMode,
        acceptedDistanceMeters = 0.0,
        effectiveSpeedMps = effectiveSpeed,
        statusMessage =
          if (currentMode != null) {
            "Auto-detected: ${currentMode.label} • Paused briefly (${accuracy.toInt()}m)"
          } else {
            "Auto GPS active • Indoors / stationary (${accuracy.toInt()}m)"
          },
      )
    }

    lastGoodFix = sample
    lastOutdoorMovementMs = sample.timestampMs

    val sampleMode = OutdoorMovementMode.fromSpeedMps(effectiveSpeed)
    val currentActive = activeMode

    // Unconfirmed initial state: > 22 km/h confirms Car immediately; otherwise confirm in 2 fixes
    if (currentActive == null) {
      if (effectiveSpeed > EXTREME_CAR_SPEED_MPS) {
        val trail = (pendingSamples + sample).distinctBy { it.timestampMs }
        val flushedDistance = candidateDistanceMeters + deltaMeters
        candidateCount = 0
        candidateMode = null
        candidateDistanceMeters = 0.0
        pendingSamples.clear()
        pendingSwitchMode = null
        modeSwitchCount = 0
        pendingSwitchStartMs = 0L
        pendingSwitchSamples.clear()
        activeMode = OutdoorMovementMode.CAR
        return MovementDetectionResult(
          stage = MovementTrackingStage.ACTIVE,
          activeType = null,
          movementMode = OutdoorMovementMode.CAR,
          acceptedDistanceMeters = if (trail.size >= 2) flushedDistance else deltaMeters,
          effectiveSpeedMps = effectiveSpeed,
          statusMessage = formatActiveStatus(OutdoorMovementMode.CAR, effectiveSpeed, accuracy),
          confirmedWalkTrail = emptyList(),
          confirmedLapTrail = trail,
        )
      }

      val bothVehicles = candidateMode?.isVehicle == true && sampleMode.isVehicle
      val withinWindow = (sample.timestampMs - candidateStartMs) <= CONFIRMATION_WINDOW_MS
      if (
        candidateCount == 0 ||
          (!bothVehicles && candidateMode != sampleMode) ||
          !withinWindow
      ) {
        candidateCount = 1
        candidateMode = sampleMode
        candidateStartMs = sample.timestampMs
        candidateDistanceMeters = deltaMeters
        pendingSamples.clear()
        pendingSamples.add(previous)
        pendingSamples.add(sample)
        return MovementDetectionResult(
          stage = MovementTrackingStage.CONFIRMING,
          activeType = null,
          movementMode = null,
          acceptedDistanceMeters = 0.0,
          effectiveSpeedMps = effectiveSpeed,
          statusMessage =
            "GPS signal good (${accuracy.toInt()}m) • Confirming ${sampleMode.label.lowercase()} (${formatKmh(effectiveSpeed)})",
        )
      }

      val resolvedInitialMode =
        if (bothVehicles && (candidateMode == OutdoorMovementMode.CAR || sampleMode == OutdoorMovementMode.CAR)) {
          OutdoorMovementMode.CAR
        } else {
          sampleMode
        }
      val confirmedDistance = candidateDistanceMeters + deltaMeters
      val lapTrail = (pendingSamples + sample).distinctBy { it.timestampMs }
      val walkTrail = if (resolvedInitialMode == OutdoorMovementMode.WALK) lapTrail else emptyList()
      candidateCount = 0
      candidateMode = null
      candidateDistanceMeters = 0.0
      pendingSamples.clear()
      pendingSwitchMode = null
      modeSwitchCount = 0
      pendingSwitchStartMs = 0L
      pendingSwitchSamples.clear()
      activeMode = resolvedInitialMode
      return MovementDetectionResult(
        stage = MovementTrackingStage.ACTIVE,
        activeType = resolvedInitialMode.toOutdoorActivityType(),
        movementMode = resolvedInitialMode,
        acceptedDistanceMeters = confirmedDistance,
        effectiveSpeedMps = effectiveSpeed,
        statusMessage = formatActiveStatus(resolvedInitialMode, effectiveSpeed, accuracy),
        confirmedWalkTrail = walkTrail,
        confirmedLapTrail = lapTrail,
      )
    }

    // Already active: cross speed categories cleanly (2 fixes upward, 3 fixes downward)
    // so genuine Walk <-> Rickshaw <-> Car transitions split even with < 2 min break
    // while ignoring single-fix GPS glitches.
    var switchedMode = false
    val nextMode =
      if (sampleMode == currentActive) {
        pendingSwitchMode = null
        modeSwitchCount = 0
        pendingSwitchStartMs = 0L
        pendingSwitchSamples.clear()
        currentActive
      } else {
        if (pendingSwitchMode == sampleMode) {
          modeSwitchCount++
          pendingSwitchSamples.add(sample)
        } else {
          pendingSwitchMode = sampleMode
          modeSwitchCount = 1
          pendingSwitchStartMs = sample.timestampMs
          pendingSwitchSamples.clear()
          pendingSwitchSamples.add(previous)
          pendingSwitchSamples.add(sample)
        }
        val requiredFixes =
          when {
            sampleMode.ordinal > currentActive.ordinal -> 2 // Walk->Rickshaw, Walk->Car, Rickshaw->Car
            else -> 3 // Car->Rickshaw, Car->Walk, Rickshaw->Walk
          }
        if (modeSwitchCount >= requiredFixes) {
          switchedMode = true
          pendingSwitchMode = null
          modeSwitchCount = 0
          pendingSwitchStartMs = 0L
          sampleMode
        } else {
          currentActive
        }
      }

    val lapTrail =
      if (switchedMode) {
        val confirmedTrail = pendingSwitchSamples.distinctBy { it.timestampMs }
        pendingSwitchSamples.clear()
        if (confirmedTrail.isNotEmpty()) confirmedTrail else listOf(sample)
      } else {
        listOf(sample)
      }

    activeMode = nextMode
    val walkTrail =
      if (nextMode == OutdoorMovementMode.WALK && sampleMode == OutdoorMovementMode.WALK) {
        listOf(sample)
      } else {
        emptyList()
      }
    return MovementDetectionResult(
      stage = MovementTrackingStage.ACTIVE,
      activeType = nextMode.toOutdoorActivityType(),
      movementMode = nextMode,
      acceptedDistanceMeters = deltaMeters,
      effectiveSpeedMps = effectiveSpeed,
      statusMessage = formatActiveStatus(nextMode, effectiveSpeed, accuracy),
      confirmedWalkTrail = walkTrail,
      confirmedLapTrail = lapTrail,
    )
  }

  /**
   * Expires active or candidate outdoor state when no outdoor movement has occurred
   * for [SIGNAL_TIMEOUT_MS].
   */
  fun checkTimeout(nowMs: Long): MovementDetectionResult? {
    if (
      candidateCount > 0 &&
        candidateStartMs > 0L &&
        (nowMs - candidateStartMs) > CONFIRMATION_WINDOW_MS
    ) {
      candidateCount = 0
      candidateMode = null
      candidateDistanceMeters = 0.0
      pendingSamples.clear()
    }

    val current = activeMode ?: return null
    val timeoutMs = SIGNAL_TIMEOUT_MS
    val expired = lastOutdoorMovementMs > 0L && (nowMs - lastOutdoorMovementMs) >= timeoutMs
    if (expired) {
      activeMode = null
      pendingSwitchMode = null
      modeSwitchCount = 0
      pendingSwitchStartMs = 0L
      pendingSamples.clear()
      pendingSwitchSamples.clear()
      return MovementDetectionResult(
        stage = MovementTrackingStage.IDLE,
        activeType = null,
        movementMode = null,
        acceptedDistanceMeters = 0.0,
        effectiveSpeedMps = 0.0,
        statusMessage = "Auto GPS active • Indoors / stationary (timed out after ${timeoutMs / 1000}s)",
      )
    }
    return MovementDetectionResult(
      stage = MovementTrackingStage.ACTIVE,
      activeType = current.toOutdoorActivityType(),
      movementMode = current,
      acceptedDistanceMeters = 0.0,
      effectiveSpeedMps = 0.0,
      statusMessage = "Auto-detected: ${current.label}",
    )
  }

  private fun formatActiveStatus(
    mode: OutdoorMovementMode,
    speedMps: Double,
    accuracy: Float,
  ): String {
    return when (mode) {
      OutdoorMovementMode.WALK ->
        "Auto-detected: Outdoor Walk (${formatKmh(speedMps)}, ${accuracy.toInt()}m GPS)"
      OutdoorMovementMode.RICKSHAW ->
        "Rickshaw (${formatKmh(speedMps)}, ${accuracy.toInt()}m GPS)"
      OutdoorMovementMode.CAR ->
        "Car (${formatKmh(speedMps)}, ${accuracy.toInt()}m GPS)"
    }
  }

  private fun OutdoorMovementMode?.toOutdoorActivityType(): OutdoorActivityType? =
    when (this) {
      OutdoorMovementMode.WALK -> OutdoorActivityType.WALK
      OutdoorMovementMode.RICKSHAW,
      OutdoorMovementMode.CAR,
      null -> null
    }

  private fun formatKmh(speedMps: Double): String {
    return String.format(Locale.US, "%.1f km/h", speedMps * 3.6)
  }

  companion object {
    const val MAX_ACCEPTABLE_ACCURACY_METERS = 65f
    const val MIN_INTERVAL_MS = 1000L
    const val MIN_STEP_DELTA_METERS = 3.5
    const val MAX_PLAUSIBLE_JUMP_METERS = 350.0
    const val MIN_OUTDOOR_SPEED_MPS = 0.5 // ~1.8 km/h
    const val RICKSHAW_MIN_SPEED_KMH = 6.0
    const val CAR_MIN_SPEED_KMH = 16.0
    const val MAX_WALK_SPEED_KMH = 5.0
    const val MAX_RICKSHAW_SPEED_KMH = 15.0
    const val MAX_WALK_SPEED_MPS = RICKSHAW_MIN_SPEED_KMH / 3.6 // < 6 km/h (1..5 km/h) -> Walk
    const val MAX_RICKSHAW_SPEED_MPS = CAR_MIN_SPEED_KMH / 3.6 // 6..<16 km/h (6..15 km/h) -> Rickshaw
    const val IMMEDIATE_VEHICLE_SPEED_MPS = MAX_RICKSHAW_SPEED_MPS // >= 16 km/h -> Car
    const val EXTREME_CAR_SPEED_MPS = 22.0 / 3.6 // > 22 km/h immediate cold-start Car
    const val CONFIRMATION_WINDOW_MS = 60_000L
    const val SIGNAL_TIMEOUT_MS = 2L * 60L * 1000L // 2 minutes for Walk, Rickshaw, and Car
  }
}
