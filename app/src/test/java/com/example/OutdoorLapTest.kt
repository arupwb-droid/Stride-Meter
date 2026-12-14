package com.example

import com.example.domain.GoogleMapsRouteUrlBuilder
import com.example.domain.OutdoorLapSplitter
import com.example.domain.OutdoorLapSummary
import com.example.domain.OutdoorMovementMode
import com.example.domain.RoutePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutdoorLapTest {

  @Test
  fun `starts new lap when no previous movement exists`() {
    assertTrue(OutdoorLapSplitter.shouldStartNewLap(lastMovementTimestampMs = null, nowMs = 1_000_000L))
    assertTrue(OutdoorLapSplitter.shouldStartNewLap(lastMovementTimestampMs = 0L, nowMs = 1_000_000L))
  }

  @Test
  fun `continues same lap for Walk Rickshaw and Car when break is under 2 minutes and splits at 2 or more minutes`() {
    val lastMove = 1_000_000L
    for (mode in listOf("WALK", "RICKSHAW", "CAR")) {
      assertFalse(
        OutdoorLapSplitter.shouldStartNewLapForMode(mode, lastMove, lastMove + 60_000L)
      )
      assertFalse(
        OutdoorLapSplitter.shouldStartNewLapForMode(mode, lastMove, lastMove + 119_999L)
      )
      assertTrue(
        OutdoorLapSplitter.shouldStartNewLapForMode(mode, lastMove, lastMove + 120_000L)
      )
      assertTrue(
        OutdoorLapSplitter.shouldStartNewLapForMode(mode, lastMove, lastMove + 180_000L)
      )
    }
  }

  @Test
  fun `shows vehicle laps of 2 or more minutes and hides shorter laps`() {
    val start = 1_000_000L
    assertFalse(OutdoorLapSplitter.isLapLongEnoughToDisplay(start, start + 60_000L))
    assertFalse(OutdoorLapSplitter.isLapLongEnoughToDisplay(start, start + 119_999L))
    assertTrue(OutdoorLapSplitter.isLapLongEnoughToDisplay(start, start + 120_000L))
    assertTrue(OutdoorLapSplitter.isLapLongEnoughToDisplay(start, start + 300_000L))
  }

  @Test
  fun `walk table shows laps with at least 150 steps and excludes laps under 150 steps`() {
    val start = 1_000_000L
    val baseWalk =
      OutdoorLapSummary(
        lapId = 1L,
        date = "2026-12-03",
        lapNumber = 1,
        isCoveredByVehicle = false,
        steps = 150L,
        distanceMeters = 110.0,
        kmCovered = 0.11,
        caloriesKcal = 6.0,
        startTimestampMs = start,
        endTimestampMs = start + 240_000L, // 4 min
        fromLocationLabel = "MG Road",
        toLocationLabel = "Cubbon Park",
        routePoints = emptyList(),
        googleMapsUri = null,
        movementMode = OutdoorMovementMode.WALK,
      )

    // 0 steps even for 4 minutes -> excluded
    assertFalse(OutdoorLapSplitter.isWalkLapEligibleToDisplay(baseWalk.copy(steps = 0L)))
    // 149 steps even for 4 minutes -> excluded
    assertFalse(OutdoorLapSplitter.isWalkLapEligibleToDisplay(baseWalk.copy(steps = 149L)))
    // Exactly 150 steps -> shown
    assertTrue(OutdoorLapSplitter.isWalkLapEligibleToDisplay(baseWalk))
    // 150 steps even under 2 minutes -> shown
    assertTrue(
      OutdoorLapSplitter.isWalkLapEligibleToDisplay(
        baseWalk.copy(steps = 150L, endTimestampMs = start + 90_000L)
      )
    )
    // 250 steps -> shown
    assertTrue(OutdoorLapSplitter.isWalkLapEligibleToDisplay(baseWalk.copy(steps = 250L)))
  }

  @Test
  fun `vehicle table shows Rickshaw and Car laps only when duration is 2 minutes or more`() {
    val start = 1_000_000L
    val rickshawLap =
      OutdoorLapSummary(
        lapId = 2L,
        date = "2026-12-03",
        lapNumber = 2,
        isCoveredByVehicle = true,
        steps = 0L,
        distanceMeters = 300.0,
        kmCovered = 0.30,
        caloriesKcal = 0.0,
        startTimestampMs = start,
        endTimestampMs = start + 90_000L, // 1.5 min
        fromLocationLabel = "A",
        toLocationLabel = "B",
        routePoints = emptyList(),
        googleMapsUri = null,
        movementMode = OutdoorMovementMode.RICKSHAW,
      )

    // Rickshaw < 2 min -> hidden
    assertFalse(OutdoorLapSplitter.isVehicleLapEligibleToDisplay(rickshawLap))
    // Rickshaw >= 2 min -> shown
    assertTrue(
      OutdoorLapSplitter.isVehicleLapEligibleToDisplay(
        rickshawLap.copy(endTimestampMs = start + 120_000L)
      )
    )
    // Car < 2 min (e.g. 45s or 119s) -> hidden
    assertFalse(
      OutdoorLapSplitter.isVehicleLapEligibleToDisplay(
        rickshawLap.copy(
          endTimestampMs = start + 45_000L,
          movementMode = OutdoorMovementMode.CAR,
        )
      )
    )
    assertFalse(
      OutdoorLapSplitter.isVehicleLapEligibleToDisplay(
        rickshawLap.copy(
          endTimestampMs = start + 119_999L,
          movementMode = OutdoorMovementMode.CAR,
        )
      )
    )
    // Car >= 2 min -> shown
    assertTrue(
      OutdoorLapSplitter.isVehicleLapEligibleToDisplay(
        rickshawLap.copy(
          endTimestampMs = start + 120_000L,
          movementMode = OutdoorMovementMode.CAR,
        )
      )
    )
  }

  @Test
  fun `computes lap distance for walk and vehicle laps accurately`() {
    val walkGpsDist =
      OutdoorLapSplitter.computeLapDistanceMeters(
        walkSteps = 1000L,
        walkGpsDistanceMeters = 820.0,
        vehicleGpsDistanceMeters = 0.0,
        heightCm = 175.0,
        isVehicle = false,
      )
    assertEquals(820.0, walkGpsDist, 0.01)

    val strideWalkDist =
      OutdoorLapSplitter.computeLapDistanceMeters(
        walkSteps = 1000L,
        walkGpsDistanceMeters = 0.0,
        vehicleGpsDistanceMeters = 0.0,
        heightCm = null,
        isVehicle = false,
      )
    assertEquals(740.0, strideWalkDist, 0.1)

    val vehicleDist =
      OutdoorLapSplitter.computeLapDistanceMeters(
        walkSteps = 0L,
        walkGpsDistanceMeters = 0.0,
        vehicleGpsDistanceMeters = 3450.0,
        heightCm = 175.0,
        isVehicle = true,
      )
    assertEquals(3450.0, vehicleDist, 0.01)
  }

  @Test
  fun `categorizes Walk 1 to 5 kmh, Rickshaw 6 to 15 kmh, and Car 16 kmh or more`() {
    // 5.9 km/h -> Walk (< 6 km/h)
    assertEquals(OutdoorMovementMode.WALK, OutdoorLapSplitter.classifySpeedMps(5.9 / 3.6))
    // 6.0 km/h -> Rickshaw (6 to 15 km/h)
    assertEquals(OutdoorMovementMode.RICKSHAW, OutdoorLapSplitter.classifySpeedMps(6.0 / 3.6))
    // 15.9 km/h -> Rickshaw
    assertEquals(OutdoorMovementMode.RICKSHAW, OutdoorLapSplitter.classifySpeedMps(15.9 / 3.6))
    // 16.0 km/h -> Car (>= 16 km/h)
    assertEquals(OutdoorMovementMode.CAR, OutdoorLapSplitter.classifySpeedMps(16.0 / 3.6))

    // 400m in 5 minutes (~4.8 km/h) -> Walk
    assertFalse(
      OutdoorLapSplitter.isVehicleSpeed(
        distanceMeters = 400.0,
        durationMs = 300_000L,
        maxReportedSpeedMps = 1.35,
      )
    )
    assertEquals(
      OutdoorMovementMode.WALK,
      OutdoorLapSplitter.resolveLapMovementMode(
        primaryActivityType = "WALK",
        isVehicleFlag = false,
        distanceMeters = 400.0,
        durationMs = 300_000L,
        maxReportedSpeedMps = 1.35,
      ),
    )

    // 500m in 5 minutes (6.0 km/h) -> Rickshaw
    assertEquals(
      OutdoorMovementMode.RICKSHAW,
      OutdoorLapSplitter.resolveLapMovementMode(
        primaryActivityType = "WALK",
        isVehicleFlag = false,
        distanceMeters = 500.0,
        durationMs = 300_000L,
        maxReportedSpeedMps = 1.67,
      ),
    )

    // 1 km in 5 minutes (12 km/h) -> Rickshaw
    assertEquals(
      OutdoorMovementMode.RICKSHAW,
      OutdoorLapSplitter.resolveLapMovementMode(
        primaryActivityType = "RICKSHAW",
        isVehicleFlag = true,
        distanceMeters = 1_000.0,
        durationMs = 300_000L,
        maxReportedSpeedMps = 3.5,
      ),
    )

    // 5 km in 5 minutes (60 km/h) -> Car
    assertTrue(
      OutdoorLapSplitter.isVehicleSpeed(
        distanceMeters = 5_000.0,
        durationMs = 300_000L,
        maxReportedSpeedMps = 18.0,
      )
    )
    assertEquals(
      OutdoorMovementMode.CAR,
      OutdoorLapSplitter.resolveLapMovementMode(
        primaryActivityType = "CAR",
        isVehicleFlag = true,
        distanceMeters = 5_000.0,
        durationMs = 300_000L,
        maxReportedSpeedMps = 18.0,
      ),
    )
  }

  @Test
  fun `merges same-mode laps under 2 min break while keeping mode crossings and 2 min breaks separate`() {
    val min = 60_000L
    val baseCar =
      OutdoorLapSummary(
        lapId = 1L,
        date = "2026-12-05",
        lapNumber = 1,
        isCoveredByVehicle = true,
        steps = 0L,
        distanceMeters = 480.0,
        kmCovered = 0.48,
        caloriesKcal = 0.0,
        startTimestampMs = 0L,
        endTimestampMs = 1 * min,
        fromLocationLabel = "Start A",
        toLocationLabel = "Mid A",
        routePoints = emptyList(),
        googleMapsUri = null,
        movementMode = OutdoorMovementMode.CAR,
      )
    val car2 =
      baseCar.copy(
        lapId = 2L,
        lapNumber = 2,
        distanceMeters = 380.0,
        kmCovered = 0.38,
        startTimestampMs = 2 * min, // 1 min gap (< 2 min)
        endTimestampMs = 2 * min + 50_000L,
        fromLocationLabel = "Mid B",
        toLocationLabel = "Stop 1",
      )
    // Short Rickshaw (1 min) between two Car segments -> splits Car segments AND is hidden because < 2 min
    val shortRickshaw =
      baseCar.copy(
        lapId = 3L,
        lapNumber = 3,
        distanceMeters = 200.0,
        kmCovered = 0.20,
        startTimestampMs = 3 * min, // 10s gap after car2 (< 2 min)
        endTimestampMs = 4 * min, // 1 min long (< 2 min)
        fromLocationLabel = "R1",
        toLocationLabel = "R2",
        movementMode = OutdoorMovementMode.RICKSHAW,
      )
    val carAfterRickshaw =
      baseCar.copy(
        lapId = 4L,
        lapNumber = 4,
        distanceMeters = 720.0,
        kmCovered = 0.72,
        startTimestampMs = 4 * min + 20_000L, // 20s gap after shortRickshaw (< 2 min)
        endTimestampMs = 6 * min + 30_000L, // 2m 10s
        fromLocationLabel = "Start 2",
        toLocationLabel = "Stop 2",
      )
    val longRickshaw =
      baseCar.copy(
        lapId = 5L,
        lapNumber = 5,
        distanceMeters = 600.0,
        kmCovered = 0.60,
        startTimestampMs = 10 * min,
        endTimestampMs = 12 * min + 30_000L, // 2m 30s (>= 2 min)
        fromLocationLabel = "A-23",
        toLocationLabel = "Kaushiki",
        movementMode = OutdoorMovementMode.RICKSHAW,
      )

    val vehicleResult =
      OutdoorLapSplitter.filterVehicleLaps(
        listOf(baseCar, car2, shortRickshaw, carAfterRickshaw, longRickshaw)
      )
    // Expected: [merged(baseCar+car2 = 2m50s), carAfterRickshaw (2m10s), longRickshaw (2m30s)]
    assertEquals(3, vehicleResult.size)

    assertEquals(0L, vehicleResult[0].startTimestampMs)
    assertEquals(2 * min + 50_000L, vehicleResult[0].endTimestampMs)
    assertEquals(0.86, vehicleResult[0].kmCovered, 0.001)
    assertEquals("Start A", vehicleResult[0].fromLocationLabel)
    assertEquals("Stop 1", vehicleResult[0].toLocationLabel)
    assertEquals(OutdoorMovementMode.CAR, vehicleResult[0].movementMode)

    // Car -> Rickshaw -> Car crossing stays separate even though total break across Rickshaw was < 2 min
    assertEquals(4 * min + 20_000L, vehicleResult[1].startTimestampMs)
    assertEquals(6 * min + 30_000L, vehicleResult[1].endTimestampMs)
    assertEquals(OutdoorMovementMode.CAR, vehicleResult[1].movementMode)

    assertEquals(OutdoorMovementMode.RICKSHAW, vehicleResult[2].movementMode)

    // Walk segments: [Walk1 (100 steps), Walk2 (60 steps) with 1 min gap -> merges to 160 steps -> shown!]
    val walk1 =
      OutdoorLapSummary(
        lapId = 10L,
        date = "2026-12-05",
        lapNumber = 10,
        isCoveredByVehicle = false,
        steps = 100L,
        distanceMeters = 74.0,
        kmCovered = 0.074,
        caloriesKcal = 4.0,
        startTimestampMs = 20 * min,
        endTimestampMs = 21 * min,
        fromLocationLabel = "W1",
        toLocationLabel = "W2",
        routePoints = emptyList(),
        googleMapsUri = null,
        movementMode = OutdoorMovementMode.WALK,
      )
    val walk2 =
      walk1.copy(
        lapId = 11L,
        lapNumber = 11,
        steps = 60L,
        distanceMeters = 45.0,
        kmCovered = 0.045,
        caloriesKcal = 2.0,
        startTimestampMs = 22 * min, // 1 min gap (< 2 min)
        endTimestampMs = 22 * min + 40_000L,
        fromLocationLabel = "W3",
        toLocationLabel = "W4",
      )
    val walkResult = OutdoorLapSplitter.filterWalkLaps(listOf(walk1, walk2))
    assertEquals(1, walkResult.size)
    assertEquals(160L, walkResult[0].steps)
  }

  @Test
  fun `detects raw coordinate strings so they are never shown as place names`() {
    assertTrue(OutdoorLapSplitter.looksLikeRawCoordinates("12.9716, 77.5946"))
    assertTrue(OutdoorLapSplitter.looksLikeRawCoordinates("-33.8688,151.2093"))
    assertFalse(OutdoorLapSplitter.looksLikeRawCoordinates("Cubbon Park, Bengaluru"))
    assertFalse(OutdoorLapSplitter.looksLikeRawCoordinates("MG Road"))
  }

  @Test
  fun `builds lap Google Maps URL from lap waypoints or from-to coordinates`() {
    val pts =
      listOf(
        RoutePoint(12.971600, 77.594600, 1000L),
        RoutePoint(12.975000, 77.598000, 60_000L),
      )
    val urlFromPoints = GoogleMapsRouteUrlBuilder.buildLapMovementUriString(pts)
    assertNotNull(urlFromPoints)
    assertTrue(urlFromPoints!!.contains("origin=12.971600,77.594600"))
    assertTrue(urlFromPoints.contains("destination=12.975000,77.598000"))

    val urlFromEndpoints =
      GoogleMapsRouteUrlBuilder.buildLapMovementUriString(
        lapPoints = emptyList(),
        fromLat = 12.971600,
        fromLng = 77.594600,
        toLat = 12.975000,
        toLng = 77.598000,
      )
    assertNotNull(urlFromEndpoints)
    assertTrue(urlFromEndpoints!!.contains("origin=12.971600,77.594600"))
    assertTrue(urlFromEndpoints.contains("destination=12.975000,77.598000"))

    val noGpsUrl = GoogleMapsRouteUrlBuilder.buildLapMovementUriString(emptyList())
    assertNull(noGpsUrl)
  }

  @Test
  fun `computes column totals for Walk table`() {
    val start = 1_000_000L
    val lap1 =
      OutdoorLapSummary(
        lapId = 1L,
        date = "2026-12-05",
        lapNumber = 1,
        isCoveredByVehicle = false,
        steps = 1132L,
        distanceMeters = 840.0,
        kmCovered = 0.84,
        caloriesKcal = 35.0,
        startTimestampMs = start,
        endTimestampMs = start + 10L * 60_000L,
        fromLocationLabel = "A",
        toLocationLabel = "B",
        routePoints = emptyList(),
        googleMapsUri = null,
        movementMode = OutdoorMovementMode.WALK,
      )
    val lap2 =
      lap1.copy(
        lapId = 2L,
        lapNumber = 2,
        steps = 868L,
        distanceMeters = 640.0,
        kmCovered = 0.64,
        caloriesKcal = 25.0,
        startTimestampMs = start + 20L * 60_000L,
        endTimestampMs = start + 28L * 60_000L,
      )

    val totals = OutdoorLapSplitter.computeTotals(listOf(lap1, lap2))
    assertEquals(2, totals.lapCount)
    assertEquals(2000L, totals.totalSteps)
    assertEquals(1.48, totals.totalKmCovered, 0.001)
    assertEquals(60.0, totals.totalCaloriesKcal!!, 0.001)
    assertEquals(18L * 60_000L, totals.totalDurationMs)
  }
}
