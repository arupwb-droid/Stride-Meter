package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.FitnessCalculator
import com.example.domain.FitnessGoals
import com.example.domain.UnitSystem
import com.example.domain.UserProfile
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoalsScreen(
  goals: FitnessGoals,
  profile: UserProfile,
  onSaveGoals: (Int, Int, Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  var dailySteps by remember(goals.dailySteps) { mutableIntStateOf(goals.dailySteps) }
  var activeMinutes by remember(goals.dailyActiveMinutes) {
    mutableIntStateOf(goals.dailyActiveMinutes)
  }
  var weeklyDays by remember(goals.weeklyActiveDays) { mutableIntStateOf(goals.weeklyActiveDays) }

  LaunchedEffect(goals) {
    dailySteps = goals.dailySteps
    activeMinutes = goals.dailyActiveMinutes
    weeklyDays = goals.weeklyActiveDays
  }

  val hasChanges =
    dailySteps != goals.dailySteps ||
      activeMinutes != goals.dailyActiveMinutes ||
      weeklyDays != goals.weeklyActiveDays

  val estimatedDistanceForGoal =
    FitnessCalculator.estimateDistanceMeters(dailySteps.toLong(), profile.heightCm)
  val formattedGoalDistance =
    FitnessCalculator.formatDistance(estimatedDistanceForGoal.meters, profile.unitSystem)

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
      Text(
        text = "Goals",
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )
      Text(
        text = "Choose sustainable daily and weekly targets that fit your routine.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Spacer(modifier = Modifier.height(14.dp))

      // Daily Step Goal Card
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.DirectionsWalk,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Daily Step Goal", style = MaterialTheme.typography.titleLarge)
          }

          Spacer(modifier = Modifier.height(14.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            FilledTonalIconButton(
              onClick = { dailySteps = (dailySteps - 500).coerceAtLeast(1000) },
              modifier = Modifier.size(48.dp).testTag("goal_steps_minus"),
            ) {
              Icon(Icons.Filled.Remove, contentDescription = "Decrease step goal by 500")
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text = "%,d".format(dailySteps),
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = "≈ $formattedGoalDistance/day (est.)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            FilledTonalIconButton(
              onClick = { dailySteps = (dailySteps + 500).coerceAtMost(25000) },
              modifier = Modifier.size(48.dp).testTag("goal_steps_plus"),
            ) {
              Icon(Icons.Filled.Add, contentDescription = "Increase step goal by 500")
            }
          }

          Spacer(modifier = Modifier.height(8.dp))

          Slider(
            value = dailySteps.toFloat(),
            onValueChange = { dailySteps = ((it / 500f).roundToInt() * 500).coerceIn(1000, 25000) },
            valueRange = 1000f..20000f,
            modifier = Modifier.fillMaxWidth().testTag("goal_steps_slider"),
          )

          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = "Starter & steady presets",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(6.dp))

          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            listOf(
              4000 to "4k Starter",
              6000 to "6k Steady",
              8000 to "8k Active",
              10000 to "10k Classic",
            ).forEach { (preset, label) ->
              FilterChip(
                selected = dailySteps == preset,
                onClick = { dailySteps = preset },
                label = { Text(label) },
                modifier = Modifier.testTag("goal_preset_$preset"),
              )
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Daily Active Minutes Card
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Timer,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.secondary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Daily Active Minutes", style = MaterialTheme.typography.titleMedium)
          }
          Spacer(modifier = Modifier.height(10.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            FilledTonalIconButton(
              onClick = { activeMinutes = (activeMinutes - 5).coerceAtLeast(10) },
              modifier = Modifier.size(48.dp).testTag("goal_minutes_minus"),
            ) {
              Icon(Icons.Filled.Remove, contentDescription = "Decrease active minutes by 5")
            }
            Text(
              text = "$activeMinutes min / day",
              style = MaterialTheme.typography.headlineMedium,
            )
            FilledTonalIconButton(
              onClick = { activeMinutes = (activeMinutes + 5).coerceAtMost(180) },
              modifier = Modifier.size(48.dp).testTag("goal_minutes_plus"),
            ) {
              Icon(Icons.Filled.Add, contentDescription = "Increase active minutes by 5")
            }
          }
          Spacer(modifier = Modifier.height(8.dp))
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(15, 20, 30, 45, 60).forEach { mins ->
              FilterChip(
                selected = activeMinutes == mins,
                onClick = { activeMinutes = mins },
                label = { Text("${mins}m") },
              )
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Weekly Active Days Card
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.CalendarMonth,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.tertiary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Weekly Goal Days", style = MaterialTheme.typography.titleMedium)
          }
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "How many days per week you aim to reach your step goal ($weeklyDays of 7 days).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(10.dp))
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..7).forEach { dayCount ->
              FilterChip(
                selected = weeklyDays == dayCount,
                onClick = { weeklyDays = dayCount },
                label = { Text("$dayCount") },
                modifier = Modifier.testTag("goal_days_$dayCount"),
              )
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))

      Button(
        onClick = { onSaveGoals(dailySteps, activeMinutes, weeklyDays) },
        enabled = hasChanges,
        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("save_goals_button"),
      ) {
        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(if (hasChanges) "Save Goals" else "Goals Saved")
      }

      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text =
          "Tip for beginners: Consistent 15–20 minute daily walks build momentum safely. Adjust your target anytime.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}
