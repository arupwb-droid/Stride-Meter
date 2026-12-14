package com.example.domain

import android.net.Uri
import java.util.Locale

data class RoutePoint(
  val latitude: Double,
  val longitude: Double,
  val timestampMs: Long,
)

/**
 * Builds a Google Maps Directions/Search URI containing strictly the recorded outdoor walk
 * waypoints for the day (origin, evenly sampled intermediate waypoints, destination, travelmode=walking).
 */
object GoogleMapsRouteUrlBuilder {
  private const val MAX_INTERMEDIATE_WAYPOINTS = 20

  fun buildDailyWalkRouteUriString(walkPoints: List<RoutePoint>): String? {
    if (walkPoints.isEmpty()) return null
    if (walkPoints.size == 1) {
      val pt = walkPoints.first()
      return String.format(
        Locale.US,
        "https://www.google.com/maps/search/?api=1&query=%.6f,%.6f",
        pt.latitude,
        pt.longitude,
      )
    }

    val origin = walkPoints.first()
    val destination = walkPoints.last()
    val intermediates = sampleIntermediateWaypoints(walkPoints.subList(1, walkPoints.lastIndex))

    val base =
      StringBuilder("https://www.google.com/maps/dir/?api=1")
        .append(String.format(Locale.US, "&origin=%.6f,%.6f", origin.latitude, origin.longitude))
        .append(
          String.format(
            Locale.US,
            "&destination=%.6f,%.6f",
            destination.latitude,
            destination.longitude,
          )
        )
        .append("&travelmode=walking")

    if (intermediates.isNotEmpty()) {
      val encodedWaypoints =
        intermediates.joinToString(separator = "%7C") { pt ->
          String.format(Locale.US, "%.6f,%.6f", pt.latitude, pt.longitude)
        }
      base.append("&waypoints=").append(encodedWaypoints)
    }
    return base.toString()
  }

  fun buildDailyWalkRouteUri(walkPoints: List<RoutePoint>): Uri? =
    buildDailyWalkRouteUriString(walkPoints)?.let { Uri.parse(it) }

  fun buildLapMovementUriString(
    lapPoints: List<RoutePoint>,
    fromLat: Double? = null,
    fromLng: Double? = null,
    toLat: Double? = null,
    toLng: Double? = null,
  ): String? {
    if (lapPoints.isNotEmpty()) {
      return buildDailyWalkRouteUriString(lapPoints)
    }
    val fallbackPoints = buildList {
      if (fromLat != null && fromLng != null) {
        add(RoutePoint(fromLat, fromLng, 0L))
      }
      if (toLat != null && toLng != null && (toLat != fromLat || toLng != fromLng)) {
        add(RoutePoint(toLat, toLng, 1L))
      }
    }
    return buildDailyWalkRouteUriString(fallbackPoints)
  }

  fun buildLapMovementUri(
    lapPoints: List<RoutePoint>,
    fromLat: Double? = null,
    fromLng: Double? = null,
    toLat: Double? = null,
    toLng: Double? = null,
  ): Uri? =
    buildLapMovementUriString(lapPoints, fromLat, fromLng, toLat, toLng)?.let { Uri.parse(it) }

  internal fun sampleIntermediateWaypoints(
    intermediates: List<RoutePoint>,
    maxCount: Int = MAX_INTERMEDIATE_WAYPOINTS,
  ): List<RoutePoint> {
    if (intermediates.size <= maxCount || maxCount <= 0) return intermediates
    if (maxCount == 1) return listOf(intermediates[intermediates.size / 2])

    val result = ArrayList<RoutePoint>(maxCount)
    val lastIdx = intermediates.lastIndex
    for (i in 0 until maxCount) {
      val mappedIdx = ((i.toDouble() / (maxCount - 1).toDouble()) * lastIdx).toInt().coerceIn(0, lastIdx)
      val candidate = intermediates[mappedIdx]
      if (result.lastOrNull() != candidate) {
        result.add(candidate)
      }
    }
    return result
  }
}
