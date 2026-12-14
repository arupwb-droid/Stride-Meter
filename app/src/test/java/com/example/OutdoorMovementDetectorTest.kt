package com.example

import com.example.domain.LocationSample
import com.example.domain.MovementTrackingStage
import com.example.domain.OutdoorActivityType
import com.example.domain.OutdoorMovementDetector
import com.example.domain.OutdoorMovementMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutdoorMovementDetectorTest {

  @Test
  fun `poor GPS accuracy does not trigger outdoor tracking`() {
    val detector = OutdoorMovementDetector()
    val r1 = detector.onSample(LocationSample(37.7749, -122.4194, 75f, 1.25f, 1_000L))
    assertEquals(MovementTrackingStage.POOR_GPS_SIGNAL, r1.stage)
    assertNull(r1.activeType)
    assertNull(r1.movementMode)
    assertEquals(0.0, r1.acceptedDistanceMeters, 0.001)
  }

  @Test
  fun `requires two valid movement fixes before confirming outdoor walk and flushes distance`() {
    val detector = OutdoorMovementDetector()
    val r0 = detector.onSample(LocationSample(37.77490, -122.41940, 8f, 0f, 1_000L))
    assertEquals(MovementTrackingStage.IDLE, r0.stage)
    assertNull(r0.activeType)
    assertNull(r0.movementMode)

    val r1 = detector.onSample(LocationSample(37.77500, -122.41940, 8f, 1.25f, 10_000L))
    assertEquals(MovementTrackingStage.CONFIRMING, r1.stage)
    assertNull(r1.activeType)
    assertNull(r1.movementMode)
    assertEquals(0.0, r1.acceptedDistanceMeters, 0.001)

    val r2 = detector.onSample(LocationSample(37.77510, -122.41940, 8f, 1.25f, 19_000L))
    assertEquals(MovementTrackingStage.ACTIVE, r2.stage)
    assertEquals(OutdoorActivityType.WALK, r2.activeType)
    assertEquals(OutdoorMovementMode.WALK, r2.movementMode)
    assertEquals(22.2, r2.acceptedDistanceMeters, 1.0)
    assertEquals(3, r2.confirmedWalkTrail.size)
    assertEquals(3, r2.confirmedLapTrail.size)
    assertEquals(37.77490, r2.confirmedWalkTrail.first().latitude, 0.00001)
    assertEquals(37.77510, r2.confirmedWalkTrail.last().latitude, 0.00001)
  }

  @Test
  fun `speed categories classify 1 to 5 kmh as Walk, 6 to 15 kmh as Rickshaw, and 16+ kmh as Car`() {
    assertEquals(OutdoorMovementMode.WALK, OutdoorMovementMode.fromSpeedMps(1.2)) // 4.32 km/h
    assertEquals(OutdoorMovementMode.WALK, OutdoorMovementMode.fromSpeedMps(5.0 / 3.6)) // 5.0 km/h
    assertEquals(OutdoorMovementMode.WALK, OutdoorMovementMode.fromSpeedMps(5.9 / 3.6)) // 5.9 km/h
    assertEquals(OutdoorMovementMode.RICKSHAW, OutdoorMovementMode.fromSpeedMps(6.0 / 3.6)) // 6.0 km/h
    assertEquals(OutdoorMovementMode.RICKSHAW, OutdoorMovementMode.fromSpeedMps(15.0 / 3.6)) // 15.0 km/h
    assertEquals(OutdoorMovementMode.CAR, OutdoorMovementMode.fromSpeedMps(16.0 / 3.6)) // 16.0 km/h
    assertEquals(OutdoorMovementMode.CAR, OutdoorMovementMode.fromSpeedMps(25.0 / 3.6)) // 25.0 km/h

    val detector = OutdoorMovementDetector()
    detector.onSample(LocationSample(37.77490, -122.41940, 6f, 0f, 1_000L))
    detector.onSample(LocationSample(37.77500, -122.41940, 6f, 1.25f, 10_000L))
    val activeWalk = detector.onSample(LocationSample(37.77510, -122.41940, 6f, 1.25f, 19_000L))
    assertEquals(OutdoorActivityType.WALK, activeWalk.activeType)
    assertEquals(OutdoorMovementMode.WALK, activeWalk.movementMode)

    // Walk at 5.4 km/h (1.50 m/s < 6 km/h) stays WALK
    val briskWalk = detector.onSample(LocationSample(37.77520, -122.41940, 6f, 1.50f, 26_000L))
    assertEquals(OutdoorActivityType.WALK, briskWalk.activeType)
    assertEquals(OutdoorMovementMode.WALK, briskWalk.movementMode)
  }

  @Test
  fun `single-fix spike does not fragment Walk while sustained speed crossings split between Walk Rickshaw and Car without 2 min wait`() {
    val detector = OutdoorMovementDetector()
    detector.onSample(LocationSample(37.77490, -122.41940, 6f, 0f, 1_000L))
    detector.onSample(LocationSample(37.77500, -122.41940, 6f, 1.25f, 10_000L))
    val walk = detector.onSample(LocationSample(37.77510, -122.41940, 6f, 1.25f, 19_000L))
    assertEquals(OutdoorMovementMode.WALK, walk.movementMode)

    // Single noisy spike (11.5 km/h) does not fragment Walk immediately
    val spike = detector.onSample(LocationSample(37.77525, -122.41940, 6f, 3.2f, 24_000L))
    assertEquals(OutdoorMovementMode.WALK, spike.movementMode)
    assertTrue(spike.confirmedWalkTrail.isEmpty())

    // Returning to normal walk speed resets spike counter and stays Walk
    val recoveredWalk = detector.onSample(LocationSample(37.77535, -122.41940, 6f, 1.25f, 33_000L))
    assertEquals(OutdoorMovementMode.WALK, recoveredWalk.movementMode)

    // Sustained Rickshaw speed (2 fixes in 6-15 km/h) switches immediately even without 2-min break
    detector.onSample(LocationSample(37.77550, -122.41940, 6f, 3.2f, 38_000L))
    val rickshaw = detector.onSample(LocationSample(37.77565, -122.41940, 6f, 3.3f, 43_000L))
    assertNull(rickshaw.activeType)
    assertEquals(OutdoorMovementMode.RICKSHAW, rickshaw.movementMode)
    assertTrue(rickshaw.confirmedWalkTrail.isEmpty())
    assertTrue(rickshaw.confirmedLapTrail.size >= 2)

    // Crossing from Rickshaw (6-15 km/h) to Car (>= 16 km/h) switches after 2 fixes without 2-min break
    detector.onSample(LocationSample(37.77605, -122.41940, 6f, 8.0f, 48_000L))
    val car = detector.onSample(LocationSample(37.77645, -122.41940, 6f, 8.2f, 53_000L))
    assertNull(car.activeType)
    assertEquals(OutdoorMovementMode.CAR, car.movementMode)
    assertTrue(car.confirmedWalkTrail.isEmpty())
    assertTrue(car.confirmedLapTrail.size >= 2)

    // Crossing down from Car (>= 16 km/h) to Rickshaw (6-15 km/h) switches after 3 sustained fixes without 2-min break
    val r1 = detector.onSample(LocationSample(37.77660, -122.41940, 6f, 3.0f, 58_000L))
    assertEquals(OutdoorMovementMode.CAR, r1.movementMode)
    val r2 = detector.onSample(LocationSample(37.77675, -122.41940, 6f, 3.0f, 63_000L))
    assertEquals(OutdoorMovementMode.CAR, r2.movementMode)
    val r3 = detector.onSample(LocationSample(37.77690, -122.41940, 6f, 3.0f, 68_000L))
    assertEquals(OutdoorMovementMode.RICKSHAW, r3.movementMode)
  }

  @Test
  fun `crossing 6 kmh boundary waits two fixes before switching from Walk to Rickshaw`() {
    val detector = OutdoorMovementDetector()
    detector.onSample(LocationSample(37.77490, -122.41940, 6f, 0f, 1_000L))
    detector.onSample(LocationSample(37.77500, -122.41940, 6f, 1.30f, 10_000L))
    val walk = detector.onSample(LocationSample(37.77510, -122.41940, 6f, 1.30f, 19_000L))
    assertEquals(OutdoorMovementMode.WALK, walk.movementMode)

    // 6.48 km/h (1.8 m/s >= 6 km/h) confirms Rickshaw after 2 fixes
    val firstBoundary = detector.onSample(LocationSample(37.77522, -122.41940, 6f, 1.8f, 26_000L))
    assertEquals(OutdoorMovementMode.WALK, firstBoundary.movementMode)

    val secondBoundary = detector.onSample(LocationSample(37.77534, -122.41940, 6f, 1.85f, 33_000L))
    assertEquals(OutdoorMovementMode.RICKSHAW, secondBoundary.movementMode)
    assertNull(secondBoundary.activeType)
  }

  @Test
  fun `high car speed transitions from Walk to Car and clears walk trail`() {
    val detector = OutdoorMovementDetector()
    detector.onSample(LocationSample(37.77490, -122.41940, 6f, 0f, 1_000L))
    detector.onSample(LocationSample(37.77500, -122.41940, 6f, 1.25f, 10_000L))
    val walk = detector.onSample(LocationSample(37.77510, -122.41940, 6f, 1.25f, 19_000L))
    assertEquals(OutdoorActivityType.WALK, walk.activeType)

    detector.onSample(LocationSample(37.77560, -122.41940, 6f, 11.0f, 24_000L))
    val car = detector.onSample(LocationSample(37.77610, -122.41940, 6f, 11.2f, 29_000L))
    assertNull(car.activeType)
    assertEquals(OutdoorMovementMode.CAR, car.movementMode)
    assertEquals(MovementTrackingStage.ACTIVE, car.stage)
    assertTrue(car.confirmedWalkTrail.isEmpty())
    assertTrue(car.confirmedLapTrail.isNotEmpty())
    assertTrue(car.acceptedDistanceMeters > 0.0)
  }

  @Test
  fun `Walk Rickshaw and Car stay active for breaks under 2 minutes and expire at 2 minutes`() {
    val detector = OutdoorMovementDetector()
    detector.onSample(LocationSample(37.77490, -122.41940, 6f, 0f, 1_000L))
    detector.onSample(LocationSample(37.77500, -122.41940, 6f, 1.25f, 10_000L))
    val walk = detector.onSample(LocationSample(37.77510, -122.41940, 6f, 1.25f, 19_000L))
    assertEquals(OutdoorMovementMode.WALK, walk.movementMode)

    // 110s after last Walk movement (< 2 min) -> remains active
    val walkAt110s = detector.checkTimeout(19_000L + 110_000L)
    assertNotNull(walkAt110s)
    assertEquals(OutdoorMovementMode.WALK, walkAt110s?.movementMode)

    // At 120s (2 min) -> Walk times out back to IDLE
    val walkAt120s = detector.checkTimeout(19_000L + 120_000L)
    assertNotNull(walkAt120s)
    assertNull(walkAt120s?.movementMode)
    assertEquals(MovementTrackingStage.IDLE, walkAt120s?.stage)
  }

  @Test
  fun `car mode stays active across stoppages under 2 minutes and expires at 2 minutes`() {
    val detector = OutdoorMovementDetector()
    detector.onSample(LocationSample(37.77490, -122.41940, 6f, 0f, 1_000L))
    val car = detector.onSample(LocationSample(37.77550, -122.41940, 6f, 8.0f, 10_000L))
    assertEquals(OutdoorMovementMode.CAR, car.movementMode)

    // Stopped for 110 seconds (< 2 minutes) -> remains CAR
    val at110s = detector.checkTimeout(10_000L + 110_000L)
    assertNotNull(at110s)
    assertEquals(OutdoorMovementMode.CAR, at110s?.movementMode)

    // Stationary fix at 112 seconds (< 2 minutes) keeps CAR without moving
    val stoppedFix = detector.onSample(LocationSample(37.77550, -122.41940, 6f, 0f, 122_000L))
    assertEquals(OutdoorMovementMode.CAR, stoppedFix.movementMode)
    assertEquals(0.0, stoppedFix.acceptedDistanceMeters, 0.001)

    // At 120 seconds (2 minutes) since last movement -> expires back to IDLE
    val at120s = detector.checkTimeout(10_000L + 120_000L)
    assertNotNull(at120s)
    assertNull(at120s?.movementMode)
    assertEquals(MovementTrackingStage.IDLE, at120s?.stage)
  }
}
