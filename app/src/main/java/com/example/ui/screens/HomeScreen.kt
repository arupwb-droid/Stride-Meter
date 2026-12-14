package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.SetupConfirmations
import com.example.domain.ActivityScope
import com.example.domain.DailyActivitySummary
import com.example.domain.DateUtil
import com.example.domain.FitnessCalculator
import com.example.domain.OutdoorActivityType
import com.example.domain.OutdoorLapSplitter
import com.example.domain.OutdoorLapSummary
import com.example.domain.OutdoorMovementMode
import com.example.domain.UserProfile
import com.example.sensor.DeviceSensorCapabilities
import com.example.sensor.GpsWalkState
import com.example.ui.components.MetricTile
import com.example.ui.components.StepProgressRing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
  summary: DailyActivitySummary,
  profile: UserProfile,
  capabilities: DeviceSensorCapabilities,
  confirmations: SetupConfirmations,
  selectedScope: ActivityScope,
  selectedOutdoorType: OutdoorActivityType,
  isServiceRunning: Boolean,
  serviceError: String?,
  gpsWalkState: GpsWalkState,
  todayOutdoorLaps: List<OutdoorLapSummary> = emptyList(),
  onSelectScope: (ActivityScope) -> Unit,
  onSelectOutdoorType: (OutdoorActivityType) -> Unit,
  onToggleAppTracking: (Boolean) -> Unit,
  onStartOutdoorSession: (OutdoorActivityType) -> Unit,
  onStopOutdoorSession: () -> Unit,
  onToggleAutoOutdoorGps: (Boolean) -> Unit,
  onRequestLocationPermission: () -> Unit,
  onOpenLocationSettings: () -> Unit,
  onGrantActivityPermission: () -> Unit,
  onOpenSetup: () -> Unit,
  onOpenProfile: () -> Unit,
  onToggleBackgroundTracking: (Boolean) -> Unit,
  onSyncStepsNow: () -> Unit,
  onAddManualWalk: (Long, Int, OutdoorActivityType?) -> Unit,
  onOpenMap: () -> Unit = {},
  onOpenCoach: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var showManualWalkDialog by remember { mutableStateOf(false) }

  val isAppEnabled = confirmations.appTrackingEnabled
  val activeOutdoorSession = confirmations.activeOutdoorType

  // Compute scope-specific figures cleanly
  val displayedSteps =
    when (selectedScope) {
      ActivityScope.OVERALL -> summary.steps
      ActivityScope.OUTDOOR -> summary.outdoorSteps
      ActivityScope.INDOOR -> summary.indoorSteps
    }
  val displayedDistanceMeters =
    when (selectedScope) {
      ActivityScope.OVERALL -> summary.distanceMeters
      ActivityScope.OUTDOOR -> summary.outdoorDistanceMeters
      ActivityScope.INDOOR -> summary.indoorDistanceMeters
    }
  val displayedCaloriesKcal =
    when (selectedScope) {
      ActivityScope.OVERALL -> summary.caloriesKcal
      ActivityScope.OUTDOOR -> summary.outdoorCaloriesKcal
      ActivityScope.INDOOR -> summary.indoorCaloriesKcal
    }
  val displayedActiveMinutes =
    when (selectedScope) {
      ActivityScope.OVERALL -> summary.activeMinutes
      ActivityScope.OUTDOOR -> summary.outdoorActiveMinutes
      ActivityScope.INDOOR -> summary.indoorActiveMinutes
    }

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
      // Header row: Today + Status chip
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column {
          Text(
            text = "Today",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text = DateUtil.formatFullDate(summary.date),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        val (statusLabel, statusColor, statusIcon) =
          when {
            !isAppEnabled ->
              Triple("Tracking Off", MaterialTheme.colorScheme.outline, Icons.Filled.PauseCircle)
            !capabilities.hasStepCounterSensor ->
              Triple("No Step Sensor", MaterialTheme.colorScheme.secondary, Icons.Filled.Info)
            !capabilities.isActivityRecognitionGranted ->
              Triple("Setup Needed", MaterialTheme.colorScheme.secondary, Icons.Filled.Warning)
            else ->
              Triple("Sensor Ready", MaterialTheme.colorScheme.primary, Icons.Filled.CheckCircle)
          }

        Surface(
          color = statusColor.copy(alpha = 0.14f),
          shape = RoundedCornerShape(50),
          border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
          onClick = onOpenSetup,
          modifier = Modifier.testTag("home_status_chip"),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          ) {
            Icon(
              imageVector = statusIcon,
              contentDescription = null,
              tint = statusColor,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = statusLabel,
              style = MaterialTheme.typography.labelMedium,
              color = statusColor,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      // Master Enable / Disable App Tracking Control (Default: Enabled)
      Card(
        shape = MaterialTheme.shapes.medium,
        colors =
          CardDefaults.cardColors(
            containerColor =
              if (isAppEnabled) MaterialTheme.colorScheme.surface
              else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
          ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.PowerSettingsNew,
              contentDescription = null,
              tint =
                if (isAppEnabled) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
              Text(
                text = "App Activity Tracking",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text =
                  if (isAppEnabled) "Enabled (default) • Counting steps and activity"
                  else "Disabled • App tracking paused; saved totals kept",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          Switch(
            checked = isAppEnabled,
            onCheckedChange = onToggleAppTracking,
            modifier = Modifier.testTag("home_app_tracking_switch"),
          )
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      // Overall | Outdoor | Indoor Options Tabs
      SingleChoiceSegmentedButtonRow(
        modifier = Modifier.fillMaxWidth().testTag("home_scope_tabs")
      ) {
        ActivityScope.entries.forEachIndexed { index, scope ->
          SegmentedButton(
            selected = selectedScope == scope,
            onClick = { onSelectScope(scope) },
            shape = SegmentedButtonDefaults.itemShape(index = index, count = ActivityScope.entries.size),
            icon = {
              SegmentedButtonDefaults.Icon(active = selectedScope == scope) {
                Icon(
                  imageVector =
                    when (scope) {
                      ActivityScope.OVERALL -> Icons.AutoMirrored.Filled.DirectionsWalk
                      ActivityScope.OUTDOOR -> Icons.Filled.Route
                      ActivityScope.INDOOR -> Icons.Filled.Home
                    },
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
              }
            },
            modifier = Modifier.testTag("scope_tab_${scope.name.lowercase()}"),
          ) {
            Text(scope.label)
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Permission or Sensor Unavailability Banner (only when app tracking is enabled)
      if (isAppEnabled && !capabilities.hasStepCounterSensor) {
        Card(
          colors =
            CardDefaults.cardColors(
              containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
            ),
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        ) {
          Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "Hardware step sensor unavailable",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text =
                "This device does not expose a built-in step counter sensor. StrideMeter will not invent step counts, but you can log walks manually or use optional GPS outdoor distance.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(
                onClick = { showManualWalkDialog = true },
                modifier = Modifier.testTag("manual_walk_button"),
              ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Log Walk")
              }
              OutlinedButton(onClick = onOpenSetup) { Text("Check Setup") }
            }
          }
        }
      } else if (isAppEnabled && !capabilities.isActivityRecognitionGranted) {
        Card(
          colors =
            CardDefaults.cardColors(
              containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
            ),
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        ) {
          Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "Physical Activity permission needed",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text =
                "StrideMeter needs Android's Physical Activity permission to read your phone's step sensor. All counts stay locally on your phone.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(
                onClick = onGrantActivityPermission,
                modifier = Modifier.testTag("home_grant_activity_btn"),
              ) {
                Text("Grant Permission")
              }
              OutlinedButton(
                onClick = onOpenSetup,
                modifier = Modifier.testTag("home_open_setup_btn"),
              ) {
                Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Setup Guide")
              }
            }
          }
        }
      }

      // Hero Ring Card (Overall / Outdoor / Indoor)
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(20.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          val ringColor =
            when (selectedScope) {
              ActivityScope.OVERALL -> MaterialTheme.colorScheme.primary
              ActivityScope.OUTDOOR -> MaterialTheme.colorScheme.tertiary
              ActivityScope.INDOOR -> MaterialTheme.colorScheme.secondary
            }
          val overallSharePercent =
            if (summary.steps <= 0L) 0
            else ((displayedSteps * 100L) / summary.steps).toInt().coerceIn(0, 100)

          val ringSubtitle =
            when (selectedScope) {
              ActivityScope.OVERALL -> "of %,d steps".format(summary.goalSteps)
              ActivityScope.OUTDOOR -> "outdoor walk steps"
              ActivityScope.INDOOR -> "indoor steps today"
            }
          val ringBadge =
            when (selectedScope) {
              ActivityScope.OVERALL -> null
              ActivityScope.OUTDOOR -> "$overallSharePercent% of today's steps"
              ActivityScope.INDOOR -> "$overallSharePercent% of today's steps"
            }

          StepProgressRing(
            steps = displayedSteps,
            goalSteps = summary.goalSteps,
            subtitleText = ringSubtitle,
            badgeText = ringBadge,
            ringColor = ringColor,
          )

          Spacer(modifier = Modifier.height(8.dp))

          if (selectedScope == ActivityScope.OUTDOOR) {
            Text(
              text = "Outdoor Walk: %,d steps".format(summary.outdoorSteps),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.tertiary,
            )
            Spacer(modifier = Modifier.height(4.dp))
          } else if (selectedScope == ActivityScope.OVERALL && summary.outdoorSteps > 0L) {
            Text(
              text =
                "Outdoor: %,d steps  •  Indoor: %,d steps".format(
                  summary.outdoorSteps,
                  summary.indoorSteps,
                ),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
          }

          if (selectedScope == ActivityScope.OVERALL && summary.goalMet) {
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(50),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.CheckCircle,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = "Daily step goal reached",
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
              }
            }
            Spacer(modifier = Modifier.height(8.dp))
          }

          Text(
            text = "Last step update: ${DateUtil.formatLastUpdated(summary.lastUpdatedEpochMs)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Distance + Calories Row (scoped to Overall / Outdoor / Indoor)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        val distanceText =
          FitnessCalculator.formatDistance(displayedDistanceMeters, profile.unitSystem)
        val strideNote =
          when {
            selectedScope == ActivityScope.OUTDOOR && summary.gpsDistanceMeters > 0.0 ->
              "Outdoor GPS + stride"
            summary.isPersonalizedStride -> "Est. from your height"
            else -> "Est. (default stride)"
          }

        MetricTile(
          icon = Icons.Filled.Route,
          iconTint = MaterialTheme.colorScheme.tertiary,
          label = "${selectedScope.label} Distance",
          value = distanceText,
          badgeText = "Est.",
          supportingText = strideNote,
          modifier = Modifier.weight(1f).testTag("metric_distance_card"),
        )

        val caloriesValue =
          displayedCaloriesKcal?.let { "${it.toInt()} kcal" } ?: "Unavailable"
        val caloriesBadge = if (displayedCaloriesKcal != null) "Est." else "Setup"
        MetricTile(
          icon = Icons.Filled.LocalFireDepartment,
          iconTint = MaterialTheme.colorScheme.secondary,
          label = "${selectedScope.label} Calories",
          value = caloriesValue,
          badgeText = caloriesBadge,
          supportingText = summary.caloriesNote,
          onClick = if (displayedCaloriesKcal == null) onOpenProfile else null,
          modifier = Modifier.weight(1f).testTag("metric_calories_card"),
        )
      }

      if (selectedScope == ActivityScope.OUTDOOR) {
        Spacer(modifier = Modifier.height(12.dp))
        Button(
          onClick = onOpenMap,
          modifier = Modifier.fillMaxWidth().testTag("outdoor_show_walk_route_btn"),
        ) {
          Icon(
            imageVector = Icons.Filled.Map,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text("Show Walk Route on Map")
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      // Active Time Card (scoped)
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.Timer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "${selectedScope.label} Active Time",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant,
              shape = RoundedCornerShape(6.dp),
            ) {
              Text(
                text = "Est.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              )
            }
          }
          Spacer(modifier = Modifier.height(10.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
          ) {
            Text(
              text = "$displayedActiveMinutes min",
              style = MaterialTheme.typography.headlineMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "Daily goal: ${summary.goalActiveMinutes} min",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Spacer(modifier = Modifier.height(8.dp))
          val activeProgress =
            if (summary.goalActiveMinutes <= 0) 0f
            else (displayedActiveMinutes.toFloat() / summary.goalActiveMinutes.toFloat()).coerceIn(0f, 1f)
          LinearProgressIndicator(
            progress = { activeProgress },
            modifier = Modifier.fillMaxWidth().height(10.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
          )
        }
      }

      if (selectedScope == ActivityScope.OUTDOOR || selectedScope == ActivityScope.OVERALL) {
        val walkLaps = remember(todayOutdoorLaps) { OutdoorLapSplitter.filterWalkLaps(todayOutdoorLaps) }
        val vehicleLaps =
          remember(todayOutdoorLaps) { OutdoorLapSplitter.filterVehicleLaps(todayOutdoorLaps) }
        Spacer(modifier = Modifier.height(14.dp))
        OutdoorLapsTableCard(
          title = "Walk",
          subtitle = "Speed 1–5 km/h • Shows laps ≥ 150 steps (breaks ≥ 2 min or mode change)",
          emptyMessage =
            "No eligible walk laps recorded today yet (shows walk laps with 150 or more steps).",
          headerIcon = Icons.AutoMirrored.Filled.DirectionsWalk,
          accentColor = MaterialTheme.colorScheme.tertiary,
          badgeContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
          badgeContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
          visibleLaps = walkLaps,
          hasWeightForCalories = profile.hasWeightForCalories,
          cardTestTag = "outdoor_laps_table_card",
          rowTestTagPrefix = "outdoor_lap_row",
          mapButtonTagPrefix = "lap_map_button",
          showTotalRow = true,
        )
        Spacer(modifier = Modifier.height(14.dp))
        OutdoorLapsTableCard(
          title = "Vehicle",
          subtitle = "Rickshaw 6–15, Car ≥ 16 km/h • Shows laps ≥ 2 min (breaks ≥ 2 min or mode change)",
          emptyMessage =
            "No eligible vehicle laps recorded today yet (shows Rickshaw or Car laps of 2 minutes or more).",
          headerIcon = Icons.Filled.DirectionsCar,
          accentColor = MaterialTheme.colorScheme.secondary,
          badgeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
          badgeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
          visibleLaps = vehicleLaps,
          hasWeightForCalories = profile.hasWeightForCalories,
          cardTestTag = "vehicle_laps_table_card",
          rowTestTagPrefix = "vehicle_lap_row",
          mapButtonTagPrefix = "vehicle_lap_map_button",
        )
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Unified Outdoor Walk Card: Automatic via GPS when enabled + Manual Fallback
      val isAutoGpsActive =
        isAppEnabled &&
          confirmations.gpsOptInEnabled &&
          capabilities.isLocationPermissionGranted &&
          capabilities.isGpsSettingEnabled
      val isVehicleActive = gpsWalkState.movementMode?.isVehicle == true
      val effectiveActiveOutdoor =
        if (activeOutdoorSession != null) OutdoorActivityType.WALK else gpsWalkState.detectedActivity
      val outdoorGpsDisplayMeters =
        if (gpsWalkState.sessionDistanceMeters > 0.0) gpsWalkState.sessionDistanceMeters
        else summary.gpsDistanceMeters

      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border =
          BorderStroke(
            width = if (effectiveActiveOutdoor != null || isVehicleActive) 2.dp else 1.dp,
            color =
              if (effectiveActiveOutdoor != null || isVehicleActive) MaterialTheme.colorScheme.tertiary
              else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
          ),
        modifier = Modifier.fillMaxWidth().testTag("outdoor_tracker_card"),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
              Icon(
                imageVector =
                  if (isVehicleActive) Icons.Filled.DirectionsCar
                  else Icons.AutoMirrored.Filled.DirectionsWalk,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(20.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "Outdoor Walk Tracker",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
            if (isVehicleActive) {
              Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(50),
              ) {
                Text(
                  text = gpsWalkState.movementMode?.label ?: "Covered by vehicle",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
              }
            } else if (effectiveActiveOutdoor != null) {
              Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = RoundedCornerShape(50),
              ) {
                Text(
                  text = if (activeOutdoorSession != null) "Manual Walk" else "Auto Walk",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
              }
            }
          }

          Spacer(modifier = Modifier.height(10.dp))

          // Automatic GPS Outdoor Detection Row
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Filled.GpsFixed,
                  contentDescription = null,
                  tint =
                    if (isAutoGpsActive) MaterialTheme.colorScheme.tertiary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = "Auto-Detect via GPS",
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
              Spacer(modifier = Modifier.height(2.dp))
              val autoStatusText =
                when {
                  !isAppEnabled -> "Paused while App Activity Tracking is disabled."
                  !confirmations.gpsOptInEnabled ->
                    "Off — turn on to detect outdoor walks automatically."
                  !capabilities.isLocationPermissionGranted ->
                    "Grant Location once so StrideMeter tracks outdoor walks automatically when phone GPS is on."
                  !capabilities.isGpsSettingEnabled ->
                    "Phone GPS is off — turn on Location in Android settings to track outdoors automatically."
                  else ->
                    "${gpsWalkState.statusMessage} • GPS today: ${FitnessCalculator.formatDistance(outdoorGpsDisplayMeters, profile.unitSystem)}"
                }
              Text(
                text = autoStatusText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = confirmations.gpsOptInEnabled && isAppEnabled,
              onCheckedChange = { enable ->
                if (enable && !capabilities.isLocationPermissionGranted) {
                  onRequestLocationPermission()
                }
                onToggleAutoOutdoorGps(enable)
              },
              enabled = isAppEnabled,
              modifier = Modifier.testTag("auto_outdoor_gps_switch"),
            )
          }

          if (isAppEnabled && confirmations.gpsOptInEnabled && !capabilities.isLocationPermissionGranted) {
            Spacer(modifier = Modifier.height(8.dp))
            Button(
              onClick = onRequestLocationPermission,
              modifier = Modifier.testTag("enable_auto_gps_btn"),
            ) {
              Icon(Icons.Filled.GpsFixed, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Enable Auto GPS")
            }
          } else if (
            isAppEnabled &&
              confirmations.gpsOptInEnabled &&
              capabilities.isLocationPermissionGranted &&
              !capabilities.isGpsSettingEnabled
          ) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
              onClick = onOpenLocationSettings,
              modifier = Modifier.testTag("open_gps_settings_btn"),
            ) {
              Icon(Icons.Filled.GpsFixed, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Open Phone GPS Settings")
            }
          }

          Spacer(modifier = Modifier.height(12.dp))
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f))
          Spacer(modifier = Modifier.height(10.dp))

          Text(
            text =
              if (activeOutdoorSession != null) {
                "Manual override active: tagging steps as Outdoor Walk."
              } else {
                "Manual Walk Control (optional if GPS auto-detect is paused):"
              },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          Spacer(modifier = Modifier.height(8.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (activeOutdoorSession == null) {
              OutlinedButton(
                onClick = { onStartOutdoorSession(OutdoorActivityType.WALK) },
                enabled =
                  isAppEnabled &&
                    ((capabilities.hasStepCounterSensor && capabilities.isActivityRecognitionGranted) ||
                      (capabilities.isLocationPermissionGranted && capabilities.isGpsSettingEnabled)),
                modifier = Modifier.testTag("start_outdoor_session_btn"),
              ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Start Outdoor Walk")
              }
            } else {
              Button(
                onClick = onStopOutdoorSession,
                colors =
                  ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("stop_outdoor_session_btn"),
              ) {
                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Stop Outdoor Walk")
              }
            }

            if (isAppEnabled && !capabilities.hasStepCounterSensor) {
              OutlinedButton(onClick = { showManualWalkDialog = true }) {
                Text("Log Manual")
              }
            }
          }

          Spacer(modifier = Modifier.height(10.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = onOpenMap,
              modifier = Modifier.weight(1f).testTag("home_open_map_btn"),
            ) {
              Icon(
                imageVector = Icons.Filled.Map,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Walk Route Map")
            }
            OutlinedButton(
              onClick = onOpenCoach,
              modifier = Modifier.weight(1f).testTag("home_open_coach_btn"),
            ) {
              Text("Ask AI Coach")
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Background Tracking Control Card
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.DirectionsWalk,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "Background Step & GPS Service",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text =
                when {
                  !isAppEnabled -> "Paused while App Activity Tracking is disabled."
                  isServiceRunning && isAutoGpsActive ->
                    "Active: Listening to step sensor and GPS velocity in the background."
                  isServiceRunning ->
                    "Active: Health foreground service is listening to SensorManager in the background."
                  confirmations.backgroundServiceEnabled ->
                    "Enabled: Waiting for Android to keep service active when minimized."
                  else ->
                    "Off: Keeps step and outdoor GPS velocity listeners active when minimized."
                },
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = confirmations.backgroundServiceEnabled && isAppEnabled,
            onCheckedChange = onToggleBackgroundTracking,
            enabled =
              isAppEnabled &&
                ((capabilities.hasStepCounterSensor && capabilities.isActivityRecognitionGranted) ||
                  isAutoGpsActive),
            modifier = Modifier.testTag("background_tracking_switch"),
          )
        }
          if (!serviceError.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = serviceError,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.error,
            )
          }
          if (isAppEnabled && capabilities.hasStepCounterSensor && capabilities.isActivityRecognitionGranted) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
              onClick = onSyncStepsNow,
              modifier = Modifier.testTag("sync_steps_now_button"),
            ) {
              Text("Flush & Sync Sensor Steps")
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))
      Text(
        text =
          "Note: Step counts, stride distance, active time, and calorie estimates vary by device sensor hardware and physiology. Calorie estimates are informational only and not medical or nutritional advice.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
      )
      Spacer(modifier = Modifier.height(16.dp))
    }
  }

  if (showManualWalkDialog) {
    ManualWalkDialog(
      defaultOutdoorType =
        when (selectedScope) {
          ActivityScope.OUTDOOR -> OutdoorActivityType.WALK
          ActivityScope.INDOOR,
          ActivityScope.OVERALL -> null
        },
      onDismiss = { showManualWalkDialog = false },
      onConfirm = { steps, minutes, outdoorType ->
        onAddManualWalk(steps, minutes, outdoorType)
        showManualWalkDialog = false
      },
    )
  }
}

@Composable
private fun ManualWalkDialog(
  defaultOutdoorType: OutdoorActivityType?,
  onDismiss: () -> Unit,
  onConfirm: (Long, Int, OutdoorActivityType?) -> Unit,
) {
  var stepsText by remember { mutableStateOf("1000") }
  var minutesText by remember { mutableStateOf("10") }
  var selectedType by remember {
    mutableStateOf(defaultOutdoorType?.let { OutdoorActivityType.WALK })
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Log Walk Manually") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "For devices without a step sensor, record your indoor or outdoor walk directly.",
          style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = selectedType == null,
            onClick = { selectedType = null },
            label = { Text("Indoor") },
          )
          FilterChip(
            selected = selectedType == OutdoorActivityType.WALK,
            onClick = { selectedType = OutdoorActivityType.WALK },
            label = { Text("Outdoor Walk") },
          )
        }
        OutlinedTextField(
          value = stepsText,
          onValueChange = { stepsText = it.filter { ch -> ch.isDigit() } },
          label = { Text("Estimated steps") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("manual_steps_input"),
        )
        OutlinedTextField(
          value = minutesText,
          onValueChange = { minutesText = it.filter { ch -> ch.isDigit() } },
          label = { Text("Active minutes") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("manual_minutes_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val steps = stepsText.toLongOrNull() ?: 0L
          val mins = minutesText.toIntOrNull() ?: 0
          onConfirm(steps, mins, selectedType)
        },
        modifier = Modifier.testTag("manual_walk_confirm_btn"),
      ) {
        Text("Save Activity")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
private fun OutdoorLapsTableCard(
  title: String,
  subtitle: String,
  emptyMessage: String,
  headerIcon: androidx.compose.ui.graphics.vector.ImageVector,
  accentColor: androidx.compose.ui.graphics.Color,
  badgeContainerColor: androidx.compose.ui.graphics.Color,
  badgeContentColor: androidx.compose.ui.graphics.Color,
  visibleLaps: List<OutdoorLapSummary>,
  hasWeightForCalories: Boolean,
  cardTestTag: String,
  rowTestTagPrefix: String,
  mapButtonTagPrefix: String,
  showTotalRow: Boolean = false,
) {
  val context = LocalContext.current
  val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

  val colLapWidth: Dp = 90.dp
  val colStepsWidth: Dp = 74.dp
  val colKmWidth: Dp = 88.dp
  val colKcalWidth: Dp = 82.dp
  val colFromWidth: Dp = 158.dp
  val colToWidth: Dp = 158.dp
  val colVehicleWidth: Dp = 138.dp
  val colMapWidth: Dp = 104.dp

  Card(
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
    modifier = Modifier.fillMaxWidth().testTag(cardTestTag),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = headerIcon,
              contentDescription = null,
              tint = accentColor,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = title,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Surface(
          color = badgeContainerColor,
          shape = RoundedCornerShape(50),
        ) {
          Text(
            text = "${visibleLaps.size} ${if (visibleLaps.size == 1) "lap" else "laps"}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = badgeContentColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      Box(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Column {
          // Table Header Row
          Row(
            modifier =
              Modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            LapHeaderCell("Lap No", colLapWidth)
            LapHeaderCell("Steps", colStepsWidth)
            LapHeaderCell("Km covered", colKmWidth)
            LapHeaderCell("Kcal burnt", colKcalWidth)
            LapHeaderCell("From Location", colFromWidth)
            LapHeaderCell("To location", colToWidth)
            LapHeaderCell("Covered by Vehicle", colVehicleWidth)
            LapHeaderCell("Google Map", colMapWidth)
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

          if (visibleLaps.isEmpty()) {
            Box(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
              contentAlignment = Alignment.CenterStart,
            ) {
              Text(
                text = emptyMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          } else {
            visibleLaps.forEachIndexed { index, lap ->
              val displayLapNumber = index + 1
              val rowBg =
                if (index % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)
                else MaterialTheme.colorScheme.surface

              Row(
                modifier =
                  Modifier.background(rowBg)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("${rowTestTagPrefix}_$displayLapNumber"),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.width(colLapWidth).padding(end = 6.dp)) {
                  Text(
                    text = "Lap $displayLapNumber",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text =
                      "${timeFormat.format(Date(lap.startTimestampMs))}–${timeFormat.format(Date(lap.endTimestampMs))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  if (lap.isCoveredByVehicle) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Surface(
                      color =
                        if (lap.movementMode == OutdoorMovementMode.CAR) {
                          MaterialTheme.colorScheme.secondaryContainer
                        } else {
                          MaterialTheme.colorScheme.primaryContainer
                        },
                      shape = RoundedCornerShape(4.dp),
                    ) {
                      Text(
                        text = lap.vehicleStatusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color =
                          if (lap.movementMode == OutdoorMovementMode.CAR) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                          } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                          },
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                      )
                    }
                  }
                }

                LapBodyCell(
                  text = "%,d".format(lap.steps),
                  width = colStepsWidth,
                  bold = true,
                )
                LapBodyCell(
                  text = String.format(Locale.US, "%.2f", lap.kmCovered),
                  width = colKmWidth,
                )
                LapBodyCell(
                  text =
                    lap.caloriesKcal?.let { String.format(Locale.US, "%.0f", it) }
                      ?: if (hasWeightForCalories) "0" else "Set wt",
                  width = colKcalWidth,
                )
                LapBodyCell(
                  text = lap.fromLocationLabel,
                  width = colFromWidth,
                  maxLines = 2,
                )
                LapBodyCell(
                  text = lap.toLocationLabel,
                  width = colToWidth,
                  maxLines = 2,
                )
                Text(
                  text = lap.vehicleStatusLabel,
                  style = MaterialTheme.typography.bodySmall,
                  fontWeight =
                    if (lap.isCoveredByVehicle) FontWeight.SemiBold else FontWeight.Normal,
                  color =
                    when (lap.movementMode) {
                      OutdoorMovementMode.WALK -> MaterialTheme.colorScheme.tertiary
                      OutdoorMovementMode.RICKSHAW -> MaterialTheme.colorScheme.primary
                      OutdoorMovementMode.CAR -> MaterialTheme.colorScheme.secondary
                    },
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.width(colVehicleWidth).padding(end = 8.dp),
                )

                Box(modifier = Modifier.width(colMapWidth)) {
                  val uri = lap.googleMapsUri
                  FilledTonalButton(
                    onClick = {
                      if (uri != null) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                      }
                    },
                    enabled = uri != null,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier =
                      Modifier.minimumInteractiveComponentSize()
                        .testTag("${mapButtonTagPrefix}_$displayLapNumber"),
                  ) {
                    Icon(
                      imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                      contentDescription = "Show Lap $displayLapNumber movement in Google Map",
                      modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                      text = if (uri != null) "Map" else "No GPS",
                      style = MaterialTheme.typography.labelMedium,
                      maxLines = 1,
                    )
                  }
                }
              }
              if (index < visibleLaps.lastIndex) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
              }
            }

            if (showTotalRow) {
              val totals = remember(visibleLaps) { OutdoorLapSplitter.computeTotals(visibleLaps) }
              val totalMinutes = (totals.totalDurationMs / 60_000L).coerceAtLeast(0L)
              HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
              Row(
                modifier =
                  Modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("${rowTestTagPrefix}_total"),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.width(colLapWidth).padding(end = 6.dp)) {
                  Text(
                    text = "Total",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = "$totalMinutes min",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }

                LapBodyCell(
                  text = "%,d".format(totals.totalSteps),
                  width = colStepsWidth,
                  bold = true,
                )
                LapBodyCell(
                  text = String.format(Locale.US, "%.2f", totals.totalKmCovered),
                  width = colKmWidth,
                  bold = true,
                )
                LapBodyCell(
                  text =
                    totals.totalCaloriesKcal?.let { String.format(Locale.US, "%.0f", it) }
                      ?: if (hasWeightForCalories) "0" else "Set wt",
                  width = colKcalWidth,
                  bold = true,
                )
                LapBodyCell(text = "—", width = colFromWidth)
                LapBodyCell(text = "—", width = colToWidth)
                LapBodyCell(text = "—", width = colVehicleWidth)
                Spacer(modifier = Modifier.width(colMapWidth))
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LapHeaderCell(text: String, width: Dp) {
  Text(
    text = text,
    style = MaterialTheme.typography.labelMedium,
    fontWeight = FontWeight.Bold,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier.width(width).padding(end = 6.dp),
  )
}

@Composable
private fun LapBodyCell(
  text: String,
  width: Dp,
  bold: Boolean = false,
  maxLines: Int = 1,
) {
  Text(
    text = text,
    style = MaterialTheme.typography.bodySmall,
    fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
    color = MaterialTheme.colorScheme.onSurface,
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier.width(width).padding(end = 8.dp),
  )
}
