package com.example

import com.example.domain.GoogleMapsRouteUrlBuilder
import com.example.domain.RoutePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleMapsRouteUrlBuilderTest {

  @Test
  fun `empty walk route returns null`() {
    assertNull(GoogleMapsRouteUrlBuilder.buildDailyWalkRouteUriString(emptyList()))
  }

  @Test
  fun `single outdoor walk point builds search query uri`() {
    val points = listOf(RoutePoint(latitude = 37.422000, longitude = -122.084100, timestampMs = 1000L))
    val url = GoogleMapsRouteUrlBuilder.buildDailyWalkRouteUriString(points)
    assertEquals("https://www.google.com/maps/search/?api=1&query=37.422000,-122.084100", url)
  }

  @Test
  fun `two points build walking directions with origin and destination`() {
    val points =
      listOf(
        RoutePoint(37.420000, -122.080000, 1000L),
        RoutePoint(37.425000, -122.085000, 2000L),
      )
    val url = GoogleMapsRouteUrlBuilder.buildDailyWalkRouteUriString(points)!!
    assertTrue(url.contains("origin=37.420000,-122.080000"))
    assertTrue(url.contains("destination=37.425000,-122.085000"))
    assertTrue(url.contains("travelmode=walking"))
    assertFalse(url.contains("waypoints="))
  }

  @Test
  fun `many walk points across full day downsample intermediate waypoints evenly`() {
    val points =
      (0 until 60).map { i ->
        RoutePoint(
          latitude = 37.4200 + i * 0.0001,
          longitude = -122.0800 + i * 0.0001,
          timestampMs = 1000L + i * 5000L,
        )
      }
    val url = GoogleMapsRouteUrlBuilder.buildDailyWalkRouteUriString(points)!!
    assertTrue(url.contains("origin=37.420000,-122.080000"))
    assertTrue(url.contains("destination=37.425900,-122.074100"))
    assertTrue(url.contains("travelmode=walking"))
    assertTrue(url.contains("waypoints="))
    val waypointsParam = url.substringAfter("waypoints=").split("%7C")
    assertEquals(20, waypointsParam.size)
  }
}
