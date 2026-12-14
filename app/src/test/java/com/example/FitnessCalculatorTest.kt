package com.example

import com.example.domain.FitnessCalculator
import com.example.domain.OutdoorActivityType
import com.example.domain.SensorCheckpoint
import com.example.domain.StepDeltaCalculator
import com.example.domain.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FitnessCalculatorTest {

  @Test
  fun `default stride is used when height is missing`() {
    val stride = FitnessCalculator.estimateStrideMeters(heightCm = null)
    assertFalse(stride.isPersonalized)
    assertEquals(0.74, stride.meters, 0.001)
  }

  @Test
  fun `personalized stride scales with user height`() {
    val stride = FitnessCalculator.estimateStrideMeters(heightCm = 180.0)
    assertTrue(stride.isPersonalized)
    assertEquals(1.80 * 0.415, stride.meters, 0.0001)
  }

  @Test
  fun `distance estimation returns zero for non-positive steps`() {
    val distZero = FitnessCalculator.estimateDistanceMeters(0L, 170.0)
    val distNeg = FitnessCalculator.estimateDistanceMeters(-50L, 170.0)
    assertEquals(0.0, distZero.meters, 0.0001)
    assertEquals(0.0, distNeg.meters, 0.0001)
  }

  @Test
  fun `calories are unavailable when weight is missing`() {
    val estimate =
      FitnessCalculator.estimateActiveCalories(
        steps = 5000L,
        distanceMeters = 3700.0,
        weightKg = null,
      )
    assertFalse(estimate.isAvailable)
    assertNull(estimate.kcal)
  }

  @Test
  fun `calories are unavailable when weight is out of valid range`() {
    val estimate =
      FitnessCalculator.estimateActiveCalories(
        steps = 5000L,
        distanceMeters = 3700.0,
        weightKg = 0.0,
      )
    assertFalse(estimate.isAvailable)
    assertNull(estimate.kcal)
  }

  @Test
  fun `calories are calculated accurately when valid weight is provided`() {
    // 70 kg * 5.0 km * 0.53 = 185.5 kcal
    val estimate =
      FitnessCalculator.estimateActiveCalories(
        steps = 6750L,
        distanceMeters = 5000.0,
        weightKg = 70.0,
      )
    assertTrue(estimate.isAvailable)
    assertEquals(185.5, estimate.kcal ?: -1.0, 0.01)
  }

  @Test
  fun `distance formatting supports metric and imperial`() {
    assertEquals("2.50 km", FitnessCalculator.formatDistance(2500.0, UnitSystem.METRIC))
    assertEquals("1.00 mi", FitnessCalculator.formatDistance(1609.344, UnitSystem.IMPERIAL))
  }

  @Test
  fun `step delta calculator initializes baseline without inventing past steps`() {
    val checkpoint =
      StepDeltaCalculator.applyReading(
        previous = null,
        currentDate = "2026-11-29",
        sensorTotalSinceBoot = 12_400L,
      )
    assertEquals("2026-11-29", checkpoint.date)
    assertEquals(12_400L, checkpoint.lastSensorTotal)
    assertEquals(0L, checkpoint.todaySteps)
  }

  @Test
  fun `step delta calculator accumulates normal same-day increments`() {
    val first = SensorCheckpoint(date = "2026-11-29", lastSensorTotal = 10_000L, todaySteps = 200L)
    val next = StepDeltaCalculator.applyReading(first, "2026-11-29", 10_350L)
    assertEquals(550L, next.todaySteps)
    assertEquals(10_350L, next.lastSensorTotal)
  }

  @Test
  fun `step delta calculator preserves pre-reboot steps when device reboots`() {
    val beforeReboot =
      SensorCheckpoint(date = "2026-11-29", lastSensorTotal = 18_500L, todaySteps = 2_400L)
    // Device rebooted; hardware counter reset to 0 and user walked 120 steps since reboot
    val afterReboot = StepDeltaCalculator.applyReading(beforeReboot, "2026-11-29", 120L)
    assertEquals(2_520L, afterReboot.todaySteps)
    assertEquals(120L, afterReboot.lastSensorTotal)
  }

  @Test
  fun `step delta calculator resets daily total on midnight rollover`() {
    val yesterday =
      SensorCheckpoint(date = "2026-11-29", lastSensorTotal = 18_500L, todaySteps = 7_500L)
    val today = StepDeltaCalculator.applyReading(yesterday, "2026-11-30", 18_520L)
    assertEquals("2026-11-30", today.date)
    assertEquals(0L, today.todaySteps)
    assertEquals(18_520L, today.lastSensorTotal)
  }

  @Test
  fun `step delta calculator ignores negative sensor values`() {
    val current = SensorCheckpoint(date = "2026-11-29", lastSensorTotal = 1_000L, todaySteps = 400L)
    val afterInvalid = StepDeltaCalculator.applyReading(current, "2026-11-29", -5L)
    assertEquals(current, afterInvalid)
  }

  @Test
  fun `haversine distance computes realistic short walk`() {
    // ~111.2m per 0.001 degree latitude
    val meters = FitnessCalculator.haversineDistanceMeters(37.7749, -122.4194, 37.7759, -122.4194)
    assertEquals(111.2, meters, 2.0)
  }

  @Test
  fun `run stride is longer than walk stride for same height`() {
    val walkStride = FitnessCalculator.estimateStrideMeters(heightCm = 175.0)
    val runStride = FitnessCalculator.estimateRunStrideMeters(heightCm = 175.0)
    assertTrue(runStride.isPersonalized)
    assertTrue(runStride.meters > walkStride.meters)
    assertEquals(1.75 * 0.65, runStride.meters, 0.0001)
  }

  @Test
  fun `combined outdoor walk and run calories weight running higher than walking`() {
    // 70 kg: 2.0 km walk (0.53 * 70 * 2 = 74.2) + 3.0 km run (0.90 * 70 * 3 = 189.0) = 263.2 kcal
    val estimate =
      FitnessCalculator.estimateCombinedCalories(
        walkSteps = 2700L,
        walkDistanceMeters = 2000.0,
        runSteps = 2800L,
        runDistanceMeters = 3000.0,
        weightKg = 70.0,
      )
    assertTrue(estimate.isAvailable)
    assertEquals(263.2, estimate.kcal ?: -1.0, 0.05)
  }

  @Test
  fun `combined outdoor calories unavailable without user weight`() {
    val estimate =
      FitnessCalculator.estimateCombinedCalories(
        walkSteps = 1000L,
        walkDistanceMeters = 740.0,
        runSteps = 1500L,
        runDistanceMeters = 1650.0,
        weightKg = null,
      )
    assertFalse(estimate.isAvailable)
    assertNull(estimate.kcal)
  }

  @Test
  fun `classifyOutdoorMovement detects stationary or indoor drift as null`() {
    val result =
      FitnessCalculator.classifyOutdoorMovement(
        reportedSpeedMps = 0.25f,
        deltaMeters = 2.0,
        elapsedSeconds = 8.0,
      )
    assertNull(result)
  }

  @Test
  fun `classifyOutdoorMovement detects outdoor walk speed`() {
    val result =
      FitnessCalculator.classifyOutdoorMovement(
        reportedSpeedMps = 1.4f,
        deltaMeters = 7.0,
        elapsedSeconds = 5.0,
      )
    assertEquals(OutdoorActivityType.WALK, result)
  }

  @Test
  fun `classifyOutdoorMovement detects outdoor run speed`() {
    val result =
      FitnessCalculator.classifyOutdoorMovement(
        reportedSpeedMps = 3.2f,
        deltaMeters = 16.0,
        elapsedSeconds = 5.0,
      )
    assertEquals(OutdoorActivityType.RUN, result)
  }

  @Test
  fun `classifyOutdoorMovement ignores vehicle transit speeds`() {
    val result =
      FitnessCalculator.classifyOutdoorMovement(
        reportedSpeedMps = 12.0f,
        deltaMeters = 60.0,
        elapsedSeconds = 5.0,
      )
    assertNull(result)
  }

  @Test
  fun `classifyOutdoorMovement computes speed from displacement when reported speed absent`() {
    val walkFallback =
      FitnessCalculator.classifyOutdoorMovement(
        reportedSpeedMps = null,
        deltaMeters = 12.0,
        elapsedSeconds = 10.0, // 1.2 m/s
      )
    val runFallback =
      FitnessCalculator.classifyOutdoorMovement(
        reportedSpeedMps = 0f,
        deltaMeters = 30.0,
        elapsedSeconds = 10.0, // 3.0 m/s
      )
    assertEquals(OutdoorActivityType.WALK, walkFallback)
    assertEquals(OutdoorActivityType.RUN, runFallback)
  }
}
