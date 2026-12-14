package com.example.sensor

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import com.example.data.AiCoachRepository
import com.example.domain.FitnessCalculator
import com.example.domain.OutdoorLapSplitter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Resolves the nearest labeled Google Maps / real-world place name from GPS coordinates:
 * 1. Firebase AI Logic Google Maps Grounding (when attested/online)
 * 2. Android Geocoder (multi-result, preferring named POIs/landmarks over house numbers)
 * 3. Nearby labeled POI lookup (Overpass 180m radius — e.g., supermarkets, markets, landmarks)
 * 4. Reverse geocode fallback (Nominatim / Geocoder locality)
 *
 * Returns null when offline or unresolved so placeholder strings are never persisted to storage.
 */
class LocationNameResolver(
  private val context: Context,
  private val aiCoachRepository: AiCoachRepository? = null,
) {
  private val cache = ConcurrentHashMap<String, String>()

  suspend fun resolvePlaceLabel(latitude: Double, longitude: Double): String {
    return resolvePlaceLabelOrNull(latitude, longitude) ?: UNAVAILABLE_PLACE_LABEL
  }

  suspend fun resolvePlaceLabelOrNull(latitude: Double, longitude: Double): String? {
    val key = String.format(Locale.US, "%.4f,%.4f", latitude, longitude)
    cache[key]?.let { return it }

    // 1. Google Maps Grounding via Gemini
    val mapsGroundedName =
      aiCoachRepository
        ?.resolveNearestGoogleMapsPlaceName(latitude, longitude)
        ?.takeIf { isValidPlaceLabel(it) }
    if (!mapsGroundedName.isNullOrBlank()) {
      cache[key] = mapsGroundedName
      return mapsGroundedName
    }

    // 2. Android Geocoder (up to 5 results)
    val addresses =
      if (Geocoder.isPresent()) {
        withTimeoutOrNull(GEOCODER_TIMEOUT_MS) { fetchAddresses(latitude, longitude, maxResults = 5) }
          .orEmpty()
      } else {
        emptyList()
      }
    val parsedAddresses = extractAddressPlaceCandidates(addresses)

    if (!parsedAddresses.namedPoiLabel.isNullOrBlank()) {
      cache[key] = parsedAddresses.namedPoiLabel
      return parsedAddresses.namedPoiLabel
    }

    // 3. Nearby labeled POI lookup (supermarkets, landmarks, transit, shops within 180m)
    val nearbyPoi =
      fetchNearestOsmPoiLabel(
        latitude = latitude,
        longitude = longitude,
        fallbackArea = parsedAddresses.areaLabel,
      )
    if (!nearbyPoi.isNullOrBlank()) {
      cache[key] = nearbyPoi
      return nearbyPoi
    }

    // 4. Street / plot / neighborhood from Android Geocoder
    if (!parsedAddresses.streetOrAreaLabel.isNullOrBlank()) {
      cache[key] = parsedAddresses.streetOrAreaLabel
      return parsedAddresses.streetOrAreaLabel
    }

    // 5. Keyless Nominatim reverse-geocode fallback if Play Services Geocoder returned nothing
    val nominatimLabel = fetchNominatimReverseLabel(latitude, longitude)
    if (!nominatimLabel.isNullOrBlank()) {
      cache[key] = nominatimLabel
      return nominatimLabel
    }

    return null
  }

  @Suppress("DEPRECATION")
  private suspend fun fetchAddresses(
    latitude: Double,
    longitude: Double,
    maxResults: Int = 5,
  ): List<Address> {
    val geocoder = Geocoder(context, Locale.getDefault())
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      suspendCancellableCoroutine { cont ->
        runCatching {
          geocoder.getFromLocation(
            latitude,
            longitude,
            maxResults,
            object : Geocoder.GeocodeListener {
              override fun onGeocode(addresses: MutableList<Address>) {
                if (cont.isActive) cont.resume(addresses.toList())
              }

              override fun onError(errorMessage: String?) {
                if (cont.isActive) cont.resume(emptyList())
              }
            },
          )
        }.onFailure {
          if (cont.isActive) cont.resume(emptyList())
        }
      }
    } else {
      withContext(Dispatchers.IO) {
        runCatching { geocoder.getFromLocation(latitude, longitude, maxResults).orEmpty() }
          .getOrDefault(emptyList())
      }
    }
  }

  private suspend fun fetchNearestOsmPoiLabel(
    latitude: Double,
    longitude: Double,
    fallbackArea: String?,
  ): String? =
    withContext(Dispatchers.IO) {
      try {
        val query =
          String.format(
            Locale.US,
            """
            [out:json][timeout:4];
            (
              node["name"]["amenity"](around:250,%.5f,%.5f);
              node["name"]["shop"](around:250,%.5f,%.5f);
              node["name"]["marketplace"](around:250,%.5f,%.5f);
              node["name"]["railway"](around:250,%.5f,%.5f);
              node["name"]["public_transport"](around:250,%.5f,%.5f);
              node["name"]["tourism"](around:250,%.5f,%.5f);
              node["name"]["leisure"](around:250,%.5f,%.5f);
              node["name"]["healthcare"](around:250,%.5f,%.5f);
              way["name"]["amenity"](around:250,%.5f,%.5f);
              way["name"]["shop"](around:250,%.5f,%.5f);
              way["name"]["building"](around:250,%.5f,%.5f);
              way["name"]["leisure"](around:250,%.5f,%.5f);
            );
            out center 20;
            """
              .trimIndent(),
            latitude,
            longitude,
            latitude,
            longitude,
            latitude,
            longitude,
            latitude,
            longitude,
            latitude,
            longitude,
            latitude,
            longitude,
            latitude,
            longitude,
            latitude,
            longitude,
            latitude,
            longitude,
            latitude,
            longitude,
            latitude,
            longitude,
            latitude,
            longitude,
          )
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = URL("https://overpass-api.de/api/interpreter?data=$encoded")
        val conn = (url.openConnection() as HttpURLConnection).apply {
          connectTimeout = 4_500
          readTimeout = 4_500
          requestMethod = "GET"
          setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
          if (conn.responseCode !in 200..299) return@withContext null
          val body = conn.inputStream.bufferedReader().use { it.readText() }
          pickNearestOverpassPoiName(
            jsonText = body,
            originLat = latitude,
            originLng = longitude,
            fallbackArea = fallbackArea,
          )
        } finally {
          conn.disconnect()
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        null
      }
    }

  private suspend fun fetchNominatimReverseLabel(
    latitude: Double,
    longitude: Double,
  ): String? =
    withContext(Dispatchers.IO) {
      try {
        val urlStr =
          String.format(
            Locale.US,
            "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=%.6f&lon=%.6f&zoom=18&addressdetails=1",
            latitude,
            longitude,
          )
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
          connectTimeout = 4_500
          readTimeout = 4_500
          requestMethod = "GET"
          setRequestProperty("User-Agent", USER_AGENT)
          setRequestProperty("Accept-Language", Locale.getDefault().language.ifBlank { "en" })
        }
        try {
          if (conn.responseCode !in 200..299) return@withContext null
          val body = conn.inputStream.bufferedReader().use { it.readText() }
          parseNominatimReverseJson(body)
        } finally {
          conn.disconnect()
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        null
      }
    }

  internal data class ParsedAddressCandidates(
    val namedPoiLabel: String?,
    val streetOrAreaLabel: String?,
    val areaLabel: String?,
  )

  internal fun extractAddressPlaceCandidates(addresses: List<Address>): ParsedAddressCandidates {
    if (addresses.isEmpty()) return ParsedAddressCandidates(null, null, null)

    var bestArea: String? = null
    var namedPoiLabel: String? = null
    var streetLabel: String? = null
    var plotOrLineLabel: String? = null

    for (address in addresses) {
      val locality = address.locality?.trim()?.takeIf { isValidPlaceLabel(it) }
      val subLocality = address.subLocality?.trim()?.takeIf { isValidPlaceLabel(it) }
      val area = subLocality ?: locality ?: address.subAdminArea?.trim()?.takeIf { isValidPlaceLabel(it) }
      if (bestArea == null && area != null) {
        bestArea = area
      }

      val feature = address.featureName?.trim()?.takeIf { isValidPlaceLabel(it) }
      val road = address.thoroughfare?.trim()?.takeIf { isValidPlaceLabel(it) }

      if (namedPoiLabel == null && feature != null && isNamedPoiCandidate(feature, road, subLocality, locality)) {
        namedPoiLabel = joinPlaceAndArea(feature, area)
      }
      if (streetLabel == null && road != null) {
        streetLabel = joinPlaceAndArea(road, area)
      }
      if (plotOrLineLabel == null) {
        val candidate =
          feature?.let { joinPlaceAndArea(it, area) }
            ?: area
            ?: address.getAddressLine(0)
              ?.substringBeforeLast(',')
              ?.trim()
              ?.takeIf { isValidPlaceLabel(it) }
        if (candidate != null) {
          plotOrLineLabel = candidate
        }
      }
    }

    return ParsedAddressCandidates(
      namedPoiLabel = namedPoiLabel,
      streetOrAreaLabel = streetLabel ?: plotOrLineLabel,
      areaLabel = bestArea,
    )
  }

  companion object {
    const val UNAVAILABLE_PLACE_LABEL = "Nearby Google Maps area"
    private const val GEOCODER_TIMEOUT_MS = 6_000L
    private const val USER_AGENT = "StrideMeter-Android/1.0"
    private val PLOT_OR_HOUSE_NUMBER_REGEX =
      Regex("^\\d+[A-Za-z]?(?:[/\\-][A-Za-z0-9]+)+$|^\\d+[A-Za-z]?$")
    private val PLUS_CODE_REGEX =
      Regex("^[23456789CFGHJMPQRVWX]{4,8}\\+[23456789CFGHJMPQRVWX]{2,4}$", RegexOption.IGNORE_CASE)

    fun isValidPlaceLabel(label: String?): Boolean {
      if (label.isNullOrBlank()) return false
      val trimmed = label.trim()
      if (trimmed.length < 2) return false
      if (OutdoorLapSplitter.isPlaceholderOrUnresolvedPlace(trimmed)) return false
      if (looksPurelyNumeric(trimmed)) return false
      if (PLUS_CODE_REGEX.matches(trimmed.substringBefore(',').trim())) return false
      return true
    }

    internal fun isPlotOrHouseNumber(text: String): Boolean {
      return PLOT_OR_HOUSE_NUMBER_REGEX.matches(text.trim())
    }

    internal fun isNamedPoiCandidate(
      feature: String,
      road: String?,
      subLocality: String?,
      locality: String?,
    ): Boolean {
      val clean = feature.trim()
      if (!isValidPlaceLabel(clean)) return false
      if (isPlotOrHouseNumber(clean)) return false
      if (clean.equals(road, ignoreCase = true)) return false
      if (clean.equals(subLocality, ignoreCase = true)) return false
      if (clean.equals(locality, ignoreCase = true)) return false
      return true
    }

    internal fun joinPlaceAndArea(place: String, area: String?): String {
      val p = place.trim()
      val a = area?.trim()?.takeIf { it.isNotBlank() }
      return if (a != null && !p.contains(a, ignoreCase = true)) {
        "$p, $a"
      } else {
        p
      }
    }

    internal fun pickNearestOverpassPoiName(
      jsonText: String,
      originLat: Double,
      originLng: Double,
      fallbackArea: String? = null,
    ): String? {
      val root = parseJsonObjectOrNull(jsonText) ?: return null
      val elements = root["elements"] as? List<*> ?: return null
      var bestName: String? = null
      var bestScoreMeters = Double.MAX_VALUE

      for (rawEl in elements) {
        val el = rawEl as? Map<*, *> ?: continue
        val tags = el["tags"] as? Map<*, *> ?: continue
        val rawName =
          listOf("name:en", "name", "brand")
            .firstNotNullOfOrNull { key ->
              (tags[key] as? String)?.trim()?.takeIf { it.isNotBlank() }
            }
            ?: continue
        if (!isValidPlaceLabel(rawName) || isPlotOrHouseNumber(rawName)) continue

        val center = el["center"] as? Map<*, *>
        val elLat =
          (el["lat"] as? Number)?.toDouble()
            ?: (center?.get("lat") as? Number)?.toDouble()
            ?: continue
        val elLng =
          (el["lon"] as? Number)?.toDouble()
            ?: (center?.get("lon") as? Number)?.toDouble()
            ?: continue
        if (elLat.isNaN() || elLng.isNaN()) continue

        val distMeters =
          FitnessCalculator.haversineDistanceMeters(originLat, originLng, elLat, elLng)
        // Prefer shops/supermarkets/amenities over generic buildings at equal range
        val isHighValuePoi =
          tags.containsKey("shop") ||
            tags.containsKey("amenity") ||
            tags.containsKey("marketplace") ||
            tags.containsKey("railway") ||
            tags.containsKey("public_transport") ||
            tags.containsKey("leisure") ||
            tags.containsKey("healthcare")
        val score = if (isHighValuePoi) distMeters else distMeters + 25.0
        if (score < bestScoreMeters) {
          bestScoreMeters = score
          val subArea =
            listOf("addr:suburb", "addr:neighbourhood", "addr:city")
              .firstNotNullOfOrNull { k ->
                (tags[k] as? String)?.trim()?.takeIf { isValidPlaceLabel(it) }
              }
              ?: fallbackArea
          bestName = joinPlaceAndArea(rawName, subArea)
        }
      }
      return bestName
    }

    internal fun parseNominatimReverseJson(jsonText: String): String? {
      val root = parseJsonObjectOrNull(jsonText) ?: return null
      val address = root["address"] as? Map<*, *>
      val rawName = (root["name"] as? String)?.trim()?.takeIf { isValidPlaceLabel(it) }
      val poiOrStreet =
        rawName
          ?: listOf(
              "shop",
              "supermarket",
              "amenity",
              "marketplace",
              "mall",
              "leisure",
              "railway",
              "road",
              "pedestrian",
              "neighbourhood",
              "suburb",
            )
            .firstNotNullOfOrNull { key ->
              (address?.get(key) as? String)?.trim()?.takeIf { isValidPlaceLabel(it) }
            }
      val area =
        listOf("suburb", "neighbourhood", "city_district", "town", "city")
          .firstNotNullOfOrNull { key ->
            (address?.get(key) as? String)?.trim()?.takeIf { isValidPlaceLabel(it) }
          }
      if (!poiOrStreet.isNullOrBlank()) {
        return joinPlaceAndArea(poiOrStreet, area)
      }
      val displayParts =
        (root["display_name"] as? String)
          .orEmpty()
          .split(',')
          .map { it.trim() }
          .filter { isValidPlaceLabel(it) && !isPlotOrHouseNumber(it) }
      return displayParts.take(2).joinToString(", ").takeIf { it.isNotBlank() }
    }

    private fun parseJsonObjectOrNull(jsonText: String): Map<String, Any?>? {
      return runCatching { SimpleJsonParser(jsonText).parseValue() as? Map<String, Any?> }.getOrNull()
    }

    private fun looksPurelyNumeric(text: String): Boolean {
      return text.all { it.isDigit() || it == '-' || it == ' ' || it == '.' || it == ',' }
    }
  }
}

private class SimpleJsonParser(private val input: String) {
  private var pos = 0

  fun parseValue(): Any? {
    skipWhitespace()
    if (pos >= input.length) return null
    return when (val ch = input[pos]) {
      '{' -> parseObject()
      '[' -> parseArray()
      '"' -> parseString()
      't' -> {
        pos += 4
        true
      }
      'f' -> {
        pos += 5
        false
      }
      'n' -> {
        pos += 4
        null
      }
      else -> if (ch == '-' || ch.isDigit()) parseNumber() else null
    }
  }

  private fun parseObject(): Map<String, Any?> {
    pos++ // '{'
    val map = LinkedHashMap<String, Any?>()
    skipWhitespace()
    if (pos < input.length && input[pos] == '}') {
      pos++
      return map
    }
    while (pos < input.length) {
      skipWhitespace()
      val key = parseString()
      skipWhitespace()
      if (pos < input.length && input[pos] == ':') pos++
      val value = parseValue()
      map[key] = value
      skipWhitespace()
      if (pos < input.length && input[pos] == ',') {
        pos++
      } else {
        if (pos < input.length && input[pos] == '}') pos++
        break
      }
    }
    return map
  }

  private fun parseArray(): List<Any?> {
    pos++ // '['
    val list = ArrayList<Any?>()
    skipWhitespace()
    if (pos < input.length && input[pos] == ']') {
      pos++
      return list
    }
    while (pos < input.length) {
      list.add(parseValue())
      skipWhitespace()
      if (pos < input.length && input[pos] == ',') {
        pos++
      } else {
        if (pos < input.length && input[pos] == ']') pos++
        break
      }
    }
    return list
  }

  private fun parseString(): String {
    if (pos >= input.length || input[pos] != '"') return ""
    pos++ // '"'
    val sb = StringBuilder()
    while (pos < input.length) {
      val ch = input[pos++]
      if (ch == '"') break
      if (ch == '\\' && pos < input.length) {
        when (val esc = input[pos++]) {
          '"', '\\', '/' -> sb.append(esc)
          'b' -> sb.append('\b')
          'n' -> sb.append('\n')
          'r' -> sb.append('\r')
          't' -> sb.append('\t')
          'u' -> {
            if (pos + 4 <= input.length) {
              val hex = input.substring(pos, pos + 4)
              sb.append(hex.toIntOrNull(16)?.toChar() ?: ' ')
              pos += 4
            }
          }
          else -> sb.append(esc)
        }
      } else {
        sb.append(ch)
      }
    }
    return sb.toString()
  }

  private fun parseNumber(): Number {
    val start = pos
    while (pos < input.length && input[pos] in "0123456789+-.eE") {
      pos++
    }
    val token = input.substring(start, pos)
    return if (token.contains('.') || token.contains('e') || token.contains('E')) {
      token.toDoubleOrNull() ?: 0.0
    } else {
      token.toLongOrNull() ?: 0L
    }
  }

  private fun skipWhitespace() {
    while (pos < input.length && input[pos].isWhitespace()) {
      pos++
    }
  }
}
