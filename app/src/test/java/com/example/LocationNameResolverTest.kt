package com.example

import com.example.domain.OutdoorLapSplitter
import com.example.sensor.LocationNameResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationNameResolverTest {

  @Test
  fun `marks Nearby Google Maps area and fallback placeholders as unresolved`() {
    assertTrue(OutdoorLapSplitter.isPlaceholderOrUnresolvedPlace(null))
    assertTrue(OutdoorLapSplitter.isPlaceholderOrUnresolvedPlace(""))
    assertTrue(OutdoorLapSplitter.isPlaceholderOrUnresolvedPlace("Nearby Google Maps area"))
    assertTrue(OutdoorLapSplitter.isPlaceholderOrUnresolvedPlace("Finding place..."))
    assertTrue(OutdoorLapSplitter.isPlaceholderOrUnresolvedPlace("Location unavailable"))
    assertTrue(OutdoorLapSplitter.isPlaceholderOrUnresolvedPlace("22.4955, 88.3685"))

    assertFalse(OutdoorLapSplitter.isPlaceholderOrUnresolvedPlace("Jadavpur Supermarket, Jadavpur"))
    assertFalse(OutdoorLapSplitter.isPlaceholderOrUnresolvedPlace("SEN MEMORIAL LAB, Jadavpur"))
  }

  @Test
  fun `filters out plot numbers, plus codes, and raw coordinates as standalone POIs`() {
    assertTrue(LocationNameResolver.isPlotOrHouseNumber("133/A"))
    assertTrue(LocationNameResolver.isPlotOrHouseNumber("125A/1"))
    assertTrue(LocationNameResolver.isPlotOrHouseNumber("129/3"))
    assertFalse(LocationNameResolver.isPlotOrHouseNumber("Jadavpur Supermarket"))

    assertFalse(LocationNameResolver.isValidPlaceLabel("F9W9+6C2, Jadavpur"))
    assertFalse(LocationNameResolver.isValidPlaceLabel("700032"))
    assertFalse(LocationNameResolver.isValidPlaceLabel("Nearby Google Maps area"))
    assertTrue(LocationNameResolver.isValidPlaceLabel("Jadavpur Supermarket"))
  }

  @Test
  fun `picks nearest labeled Overpass POI such as supermarket over distant building`() {
    val json =
      """
      {
        "elements": [
          {
            "type": "node",
            "lat": 22.49750,
            "lon": 88.37050,
            "tags": { "name": "Distant Mall", "shop": "mall" }
          },
          {
            "type": "node",
            "lat": 22.49560,
            "lon": 88.36860,
            "tags": { "name": "Jadavpur Supermarket", "shop": "supermarket", "addr:suburb": "Jadavpur" }
          }
        ]
      }
      """
        .trimIndent()

    val resolved =
      LocationNameResolver.pickNearestOverpassPoiName(
        jsonText = json,
        originLat = 22.49550,
        originLng = 88.36850,
        fallbackArea = "Jadavpur",
      )
    assertEquals("Jadavpur Supermarket", resolved)
    assertEquals(
      "Central Mall, Jadavpur",
      LocationNameResolver.joinPlaceAndArea("Central Mall", "Jadavpur"),
    )
  }

  @Test
  fun `parses Nominatim reverse response preferring named POI and neighborhood`() {
    val json =
      """
      {
        "name": "Jadavpur Supermarket",
        "address": {
          "supermarket": "Jadavpur Supermarket",
          "road": "Raja Subodh Chandra Mallick Road",
          "suburb": "Jadavpur",
          "city": "Kolkata"
        }
      }
      """
        .trimIndent()

    val resolved = LocationNameResolver.parseNominatimReverseJson(json)
    assertEquals("Jadavpur Supermarket", resolved)

    val emptyJson = """{"error":"Unable to geocode"}"""
    assertNull(LocationNameResolver.parseNominatimReverseJson(emptyJson))
  }
}
