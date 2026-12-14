package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.R
import android.location.Location
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import com.example.data.SetupConfirmations
import com.example.domain.DailyActivitySummary
import com.example.domain.FitnessCalculator
import com.example.domain.GoogleMapsRouteUrlBuilder
import com.example.domain.MapPlacesUiState
import com.example.domain.OutdoorActivityType
import com.example.domain.RoutePoint
import com.example.domain.UserProfile
import com.example.sensor.DeviceSensorCapabilities
import com.example.sensor.GpsWalkState
import com.example.ui.components.MapsGroundingSourcesCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max

private val OUTDOOR_PLACE_PRESETS =
  listOf(
    "Parks near me",
    "Flat walking loops",
    "Running tracks nearby",
    "Scenic trails nearby",
  )

@Composable
fun MapScreen(
  summary: DailyActivitySummary,
  profile: UserProfile,
  capabilities: DeviceSensorCapabilities,
  confirmations: SetupConfirmations,
  gpsWalkState: GpsWalkState,
  todayWalkRoutePoints: List<RoutePoint>,
  searchQuery: String,
  placesState: MapPlacesUiState,
  onSearchQueryChanged: (String) -> Unit,
  onSearchPlaces: (String) -> Unit,
  onRequestLocationPermission: () -> Unit,
  onOpenLocationSettings: () -> Unit,
  onCaptureWalkPointNow: () -> Unit,
  onClearRoute: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val keyboardController = LocalSoftwareKeyboardController.current

  val currentLat = gpsWalkState.currentLatitude
  val currentLng = gpsWalkState.currentLongitude
  val hasCurrentPosition = currentLat != null && currentLng != null
  val routePoints = todayWalkRoutePoints.ifEmpty { gpsWalkState.routePoints }
  val walkRouteUri = remember(routePoints) { GoogleMapsRouteUrlBuilder.buildDailyWalkRouteUri(routePoints) }
  var launchFeedback by remember { mutableStateOf<String?>(null) }

  var zoomFactor by remember { mutableFloatStateOf(1f) }
  var panOffset by remember { mutableStateOf(Offset.Zero) }

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.map_screen_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text =
              if (hasCurrentPosition) {
                "Today's outdoor walk route (${routePoints.size} pts) • %.4f, %.4f".format(
                  currentLat,
                  currentLng,
                )
              } else {
                "Today's outdoor walk route (${routePoints.size} pts) • ${gpsWalkState.statusMessage}"
              },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Surface(
          color = MaterialTheme.colorScheme.tertiaryContainer,
          shape = RoundedCornerShape(50),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.Route,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onTertiaryContainer,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = FitnessCalculator.formatDistance(summary.outdoorWalkDistanceMeters, profile.unitSystem),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      if (!capabilities.isLocationPermissionGranted) {
        Card(
          colors =
            CardDefaults.cardColors(
              containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
            ),
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        ) {
          Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.GpsFixed,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "Grant Location to record today's outdoor walk route",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text =
                "You can still search any neighborhood below using Google Maps Grounding even without Location permission.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
              onClick = onRequestLocationPermission,
              modifier = Modifier.testTag("map_grant_location_button"),
            ) {
              Text("Allow Location Access")
            }
          }
        }
      } else if (!capabilities.isGpsSettingEnabled) {
        Card(
          colors =
            CardDefaults.cardColors(
              containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
            ),
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text(
                text = "Phone GPS is turned off",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
              Text(
                text = "Enable Location in phone settings to record outdoor walk waypoints.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
            OutlinedButton(onClick = onOpenLocationSettings) { Text("Settings") }
          }
        }
      }

      // Interactive Full-Day Outdoor Walk Canvas with Zoom In / Zoom Out / Pan / Fit Route
      Card(
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().testTag("walk_route_map_card"),
      ) {
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .height(330.dp)
              .clipToBounds()
              .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
              .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                  zoomFactor = (zoomFactor * zoom).coerceIn(0.5f, 8.0f)
                  panOffset += pan
                }
              }
              .testTag("walk_route_map_canvas")
        ) {
          WalkRouteCanvas(
            routePoints = routePoints,
            currentLat = currentLat,
            currentLng = currentLng,
            zoomFactor = zoomFactor,
            panOffset = panOffset,
            routeColor = MaterialTheme.colorScheme.tertiary,
            currentPointColor = MaterialTheme.colorScheme.primary,
            gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
            modifier = Modifier.fillMaxSize(),
          )

          if (routePoints.isEmpty()) {
            Surface(
              color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
              modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
            ) {
              Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Icon(
                  imageVector = Icons.Filled.Route,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.tertiary,
                  modifier = Modifier.size(28.dp),
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                  text =
                    if (hasCurrentPosition) "GPS ready — outdoor walk route for today will appear here"
                    else "Waiting for today's outdoor walk GPS points",
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                  text = "Only outdoor walking segments are recorded for today's route.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }

          Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = "N ↑",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = "Today's Outdoor Walk",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Column(
            modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.End,
          ) {
            FilledTonalIconButton(
              onClick = { zoomFactor = (zoomFactor * 1.35f).coerceAtMost(8.0f) },
              modifier =
                Modifier.minimumInteractiveComponentSize().testTag("map_zoom_in_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "Zoom in route map",
              )
            }

            FilledTonalIconButton(
              onClick = { zoomFactor = (zoomFactor / 1.35f).coerceAtLeast(0.5f) },
              modifier =
                Modifier.minimumInteractiveComponentSize().testTag("map_zoom_out_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.Remove,
                contentDescription = "Zoom out route map",
              )
            }

            FilledTonalIconButton(
              onClick = {
                zoomFactor = 1.0f
                panOffset = Offset.Zero
              },
              modifier =
                Modifier.minimumInteractiveComponentSize().testTag("map_fit_route_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.FitScreen,
                contentDescription = "Fit walk route",
              )
            }

            if (hasCurrentPosition) {
              FilledTonalIconButton(
                onClick = {
                  zoomFactor = 1.5f
                  panOffset = Offset.Zero
                },
                modifier =
                  Modifier.minimumInteractiveComponentSize().testTag("map_recenter_button"),
              ) {
                Icon(
                  imageVector = Icons.Filled.MyLocation,
                  contentDescription = "Center on current GPS",
                )
              }
            }
          }

          Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
          ) {
            Text(
              text = "Zoom %.1fx • %d walk pts today".format(zoomFactor, routePoints.size),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurface,
              modifier =
                Modifier.padding(horizontal = 8.dp, vertical = 4.dp).testTag("map_zoom_readout"),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Button(
          onClick = {
            if (walkRouteUri != null) {
              val opened =
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, walkRouteUri)) }
                  .isSuccess
              launchFeedback =
                if (opened) null else "Install Google Maps or a web browser to open today's walk route."
            }
          },
          enabled = walkRouteUri != null,
          modifier = Modifier.weight(1f).testTag("map_open_external_route_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("Open Route in Google Maps")
        }

        if (routePoints.isNotEmpty()) {
          OutlinedButton(
            onClick = {
              onClearRoute()
              zoomFactor = 1.0f
              panOffset = Offset.Zero
            },
            modifier = Modifier.testTag("map_clear_route_button"),
          ) {
            Text("Clear (${routePoints.size})")
          }
        } else if (capabilities.isLocationPermissionGranted && capabilities.isGpsSettingEnabled) {
          OutlinedButton(
            onClick = onCaptureWalkPointNow,
            modifier = Modifier.testTag("map_capture_point_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.MyLocation,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text("Pin GPS")
          }
        }
      }

      if (!launchFeedback.isNullOrBlank()) {
        Text(
          text = launchFeedback!!,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp),
        )
      }

      Text(
        text =
          if (walkRouteUri != null) {
            "Opens strictly today's outdoor walk route (${routePoints.size} GPS waypoints) in Google Maps."
          } else if (!capabilities.isLocationPermissionGranted) {
            "Grant Location permission above to record outdoor walk waypoints and enable Open Route in Google Maps."
          } else if (!capabilities.isGpsSettingEnabled) {
            "Turn on phone GPS in Settings above to record outdoor walk waypoints for Google Maps."
          } else {
            "Tap Pin GPS or start walking outdoors (auto GPS or Manual Outdoor Walk) to enable Open Route in Google Maps."
          },
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp),
      )

      Spacer(modifier = Modifier.height(14.dp))

      // Today's Outdoor Walk Summary Card (Walk-Only Metrics + Recorded Route Span)
      OutdoorWalkSummaryCard(
        summary = summary,
        profile = profile,
        confirmations = confirmations,
        gpsWalkState = gpsWalkState,
        routePoints = routePoints,
      )

      Spacer(modifier = Modifier.height(16.dp))

      // Grounding with Google Maps (gemini-4-hydrogen + Tool.googleMaps(), keyless via Firebase App Check)
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Map,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
              Text(
                text = "Discover Walking & Running Spots",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "Grounded with Google Maps via gemini-4-hydrogen",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Spacer(modifier = Modifier.height(12.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = searchQuery,
              onValueChange = onSearchQueryChanged,
              placeholder = { Text(stringResource(R.string.map_search_placeholder)) },
              singleLine = true,
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
              keyboardActions =
                KeyboardActions(
                  onSearch = {
                    keyboardController?.hide()
                    onSearchPlaces(searchQuery)
                  }
                ),
              modifier = Modifier.weight(1f).testTag("map_search_input"),
            )
            Button(
              onClick = {
                keyboardController?.hide()
                onSearchPlaces(searchQuery)
              },
              enabled = searchQuery.isNotBlank() && placesState !is MapPlacesUiState.Loading,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("map_search_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = "Search grounded places",
              )
            }
          }

          Spacer(modifier = Modifier.height(10.dp))

          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OUTDOOR_PLACE_PRESETS.forEachIndexed { index, preset ->
              AssistChip(
                onClick = {
                  keyboardController?.hide()
                  onSearchQueryChanged(preset)
                  onSearchPlaces(preset)
                },
                label = { Text(preset) },
                modifier = Modifier.testTag("map_preset_chip_$index"),
              )
            }
          }

          Spacer(modifier = Modifier.height(14.dp))

          when (placesState) {
            MapPlacesUiState.Idle -> {
              Text(
                text =
                  if (hasCurrentPosition) {
                    "Tap a quick suggestion or type any query (e.g., \"5k loop park\" or \"tracks in Austin\") to fetch grounded Google Maps places."
                  } else {
                    "Include a neighborhood or city name (or grant Location above) to find grounded parks, walking loops, and tracks."
                  },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            is MapPlacesUiState.Loading -> {
              LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
              Spacer(modifier = Modifier.height(8.dp))
              Text(
                text = "Grounding \"${placesState.query}\" with Google Maps...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            is MapPlacesUiState.Error -> {
              Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("map_places_error"),
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text = placesState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                  )
                }
              }
            }
            is MapPlacesUiState.Success -> {
              Text(
                text = placesState.answerText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("map_places_answer"),
              )
              if (placesState.sources.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                MapsGroundingSourcesCard(sources = placesState.sources)
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}

@Composable
private fun WalkRouteCanvas(
  routePoints: List<RoutePoint>,
  currentLat: Double?,
  currentLng: Double?,
  zoomFactor: Float,
  panOffset: Offset,
  routeColor: Color,
  currentPointColor: Color,
  gridColor: Color,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier) {
    val gridStep = 48.dp.toPx()
    var x = ((panOffset.x % gridStep) + gridStep) % gridStep
    while (x < size.width) {
      drawLine(
        color = gridColor,
        start = Offset(x, 0f),
        end = Offset(x, size.height),
        strokeWidth = 1.dp.toPx(),
      )
      x += gridStep
    }
    var y = ((panOffset.y % gridStep) + gridStep) % gridStep
    while (y < size.height) {
      drawLine(
        color = gridColor,
        start = Offset(0f, y),
        end = Offset(size.width, y),
        strokeWidth = 1.dp.toPx(),
      )
      y += gridStep
    }

    val allCoords: List<Pair<Double, Double>> =
      if (routePoints.isNotEmpty()) {
        routePoints.map { it.latitude to it.longitude }
      } else if (currentLat != null && currentLng != null) {
        listOf(currentLat to currentLng)
      } else {
        emptyList()
      }

    if (allCoords.isEmpty()) return@Canvas

    val minLat = allCoords.minOf { it.first }
    val maxLat = allCoords.maxOf { it.first }
    val minLng = allCoords.minOf { it.second }
    val maxLng = allCoords.maxOf { it.second }

    val centerLat = (minLat + maxLat) / 2.0
    val centerLng = (minLng + maxLng) / 2.0
    val cosLat = cos(Math.toRadians(centerLat)).coerceAtLeast(0.1)

    val spanLat = max(maxLat - minLat, 0.0004)
    val spanLng = max((maxLng - minLng) * cosLat, 0.0004)

    val padPx = 48.dp.toPx()
    val usableW = (size.width - padPx * 2f).coerceAtLeast(40f)
    val usableH = (size.height - padPx * 2f).coerceAtLeast(40f)
    val baseScale = minOf(usableW / spanLng.toFloat(), usableH / spanLat.toFloat())
    val effectiveScale = baseScale * zoomFactor

    fun toScreenOffset(lat: Double, lng: Double): Offset {
      val dx = ((lng - centerLng) * cosLat).toFloat() * effectiveScale
      val dy = -((lat - centerLat).toFloat()) * effectiveScale
      return Offset(
        x = size.width / 2f + dx + panOffset.x,
        y = size.height / 2f + dy + panOffset.y,
      )
    }

    val projectedRoute = routePoints.map { toScreenOffset(it.latitude, it.longitude) }
    if (projectedRoute.size >= 2) {
      val path =
        Path().apply {
          moveTo(projectedRoute.first().x, projectedRoute.first().y)
          for (i in 1 until projectedRoute.size) {
            lineTo(projectedRoute[i].x, projectedRoute[i].y)
          }
        }
      drawPath(
        path = path,
        color = routeColor.copy(alpha = 0.25f),
        style =
          Stroke(
            width = 12.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
          ),
      )
      drawPath(
        path = path,
        color = routeColor,
        style =
          Stroke(
            width = 5.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
          ),
      )

      val startPt = projectedRoute.first()
      drawCircle(color = Color.White, radius = 9.dp.toPx(), center = startPt)
      drawCircle(color = Color(0xFF2E7D32), radius = 6.dp.toPx(), center = startPt)
    }

    val latestCoord =
      if (projectedRoute.isNotEmpty()) {
        projectedRoute.last()
      } else if (currentLat != null && currentLng != null) {
        toScreenOffset(currentLat, currentLng)
      } else {
        null
      }
    if (latestCoord != null) {
      drawCircle(
        color = currentPointColor.copy(alpha = 0.20f),
        radius = 16.dp.toPx(),
        center = latestCoord,
      )
      drawCircle(color = Color.White, radius = 9.dp.toPx(), center = latestCoord)
      drawCircle(color = currentPointColor, radius = 6.dp.toPx(), center = latestCoord)
    }
  }
}

@Composable
private fun OutdoorWalkSummaryCard(
  summary: DailyActivitySummary,
  profile: UserProfile,
  confirmations: SetupConfirmations,
  gpsWalkState: GpsWalkState,
  routePoints: List<RoutePoint>,
) {
  val pathMeters =
    remember(routePoints) {
      if (routePoints.size < 2) 0.0
      else {
        var total = 0.0
        val dist = FloatArray(1)
        for (i in 1 until routePoints.size) {
          Location.distanceBetween(
            routePoints[i - 1].latitude,
            routePoints[i - 1].longitude,
            routePoints[i].latitude,
            routePoints[i].longitude,
            dist,
          )
          total += dist[0]
        }
        total
      }
    }
  val displayWalkDistance = maxOf(summary.outdoorWalkDistanceMeters, pathMeters)
  val isWalkActiveNow =
    confirmations.activeOutdoorType == OutdoorActivityType.WALK ||
      gpsWalkState.detectedActivity == OutdoorActivityType.WALK

  val timeSpanText =
    remember(routePoints) {
      val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
      when {
        routePoints.isEmpty() -> "No GPS walk waypoints recorded today yet"
        routePoints.size == 1 ->
          "Started at ${fmt.format(Date(routePoints.first().timestampMs))} • 1 waypoint"
        else ->
          "${fmt.format(Date(routePoints.first().timestampMs))} – ${fmt.format(Date(routePoints.last().timestampMs))} • ${routePoints.size} waypoints"
      }
    }

  Card(
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
    modifier = Modifier.fillMaxWidth().testTag("outdoor_walk_summary_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.DirectionsWalk,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Column {
            Text(
              text = "Today's Outdoor Walk Summary",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = timeSpanText,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Surface(
          color =
            if (isWalkActiveNow) MaterialTheme.colorScheme.tertiaryContainer
            else MaterialTheme.colorScheme.surfaceVariant,
          shape = RoundedCornerShape(50),
        ) {
          Text(
            text = if (isWalkActiveNow) "Walk Active" else "Walk Only",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color =
              if (isWalkActiveNow) MaterialTheme.colorScheme.onTertiaryContainer
              else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        WalkStatBox(
          label = "Walk Steps",
          value = "%,d".format(summary.outdoorWalkSteps),
          modifier = Modifier.weight(1f).testTag("summary_walk_steps"),
        )
        WalkStatBox(
          label = "Walk Distance",
          value = FitnessCalculator.formatDistance(displayWalkDistance, profile.unitSystem),
          modifier = Modifier.weight(1f).testTag("summary_walk_distance"),
        )
      }

      Spacer(modifier = Modifier.height(8.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        WalkStatBox(
          label = "Walk Calories (Est.)",
          value = summary.outdoorWalkCaloriesKcal?.let { "${it.toInt()} kcal" } ?: "Set weight",
          modifier = Modifier.weight(1f).testTag("summary_walk_calories"),
        )
        WalkStatBox(
          label = "Route Waypoints",
          value = "${routePoints.size} pts",
          modifier = Modifier.weight(1f).testTag("summary_walk_waypoints"),
        )
      }
    }
  }
}

@Composable
private fun WalkStatBox(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    shape = RoundedCornerShape(12.dp),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = value,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}
