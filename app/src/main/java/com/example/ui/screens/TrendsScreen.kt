package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.DateUtil
import com.example.domain.FitnessCalculator
import com.example.domain.UserProfile
import com.example.ui.TrendsPeriodMode
import com.example.ui.TrendsUiState

@Composable
fun TrendsScreen(
  state: TrendsUiState,
  profile: UserProfile,
  onSelectMode: (TrendsPeriodMode) -> Unit,
  onShiftPeriod: (Int) -> Unit,
  onSelectBar: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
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
        text = "Trends",
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )
      Text(
        text = "Daily and weekly activity history stored locally on this device.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Spacer(modifier = Modifier.height(12.dp))

      // Mode Switcher
      Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        TrendsPeriodMode.entries.forEach { mode ->
          FilterChip(
            selected = state.mode == mode,
            onClick = { onSelectMode(mode) },
            label = { Text(mode.label) },
            modifier = Modifier.testTag("trends_mode_${mode.name.lowercase()}"),
          )
        }
      }

      Spacer(modifier = Modifier.height(8.dp))

      // Date Range Selector
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = { onShiftPeriod(-1) },
            modifier = Modifier.size(48.dp).testTag("trends_prev_period"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
              contentDescription = "Previous period",
            )
          }
          Text(
            text = state.rangeLabel,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          IconButton(
            onClick = { onShiftPeriod(1) },
            enabled = state.offsetPeriods < 0,
            modifier = Modifier.size(48.dp).testTag("trends_next_period"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
              contentDescription = "Next period",
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Chart Card
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
          if (state.totalSteps == 0L) {
            Image(
              painter = painterResource(id = R.drawable.img_walk_banner),
              contentDescription = "Walking path illustration",
              contentScale = ContentScale.Crop,
              modifier =
                Modifier.fillMaxWidth()
                  .height(132.dp)
                  .clip(MaterialTheme.shapes.medium),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = "No steps recorded in this range yet",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text =
                "Once your step counter records movement—or you log a walk—your daily and weekly bars will appear here. Stride never fills missing days with guessed data.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else if (state.mode == TrendsPeriodMode.DAILY_7) {
            DailyBarChart(
              items = state.dailyBars.map {
                ChartBarData(
                  shortLabel = DateUtil.formatShortDayLabel(it.date),
                  value = it.steps,
                  goal = it.goalSteps.toLong(),
                  goalMet = it.goalMet,
                  a11yLabel = "${DateUtil.formatFullDate(it.date)}: ${it.steps} steps",
                )
              },
              selectedIndex = state.selectedIndex,
              onSelectBar = onSelectBar,
            )
          } else {
            DailyBarChart(
              items = state.weeklyBuckets.map {
                ChartBarData(
                  shortLabel = it.label,
                  value = it.averageSteps,
                  goal = it.dailyGoalSteps.toLong(),
                  goalMet = it.averageSteps >= it.dailyGoalSteps,
                  a11yLabel = "${it.rangeLabel}: ${it.averageSteps} daily average steps",
                )
              },
              selectedIndex = state.selectedIndex,
              onSelectBar = onSelectBar,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Selected Bar Detail Card
      if (state.mode == TrendsPeriodMode.DAILY_7 && state.dailyBars.isNotEmpty()) {
        val selected = state.dailyBars[state.selectedIndex.coerceIn(0, state.dailyBars.lastIndex)]
        Card(
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
          modifier = Modifier.fillMaxWidth().testTag("trends_selected_detail"),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = DateUtil.formatFullDate(selected.date),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              if (selected.goalMet) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Goal met",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text(
                    text = "Goal Met",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
              }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column {
                Text("Steps", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("%,d".format(selected.steps), style = MaterialTheme.typography.titleLarge)
              }
              Column {
                Text("Distance (Est.)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                  FitnessCalculator.formatDistance(selected.distanceMeters, profile.unitSystem),
                  style = MaterialTheme.typography.titleLarge,
                )
              }
              Column {
                Text("Calories (Est.)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                  selected.caloriesKcal?.let { "${it.toInt()} kcal" } ?: "—",
                  style = MaterialTheme.typography.titleLarge,
                )
              }
            }
          }
        }
      } else if (state.mode == TrendsPeriodMode.WEEKLY_4 && state.weeklyBuckets.isNotEmpty()) {
        val selected =
          state.weeklyBuckets[state.selectedIndex.coerceIn(0, state.weeklyBuckets.lastIndex)]
        Card(
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
          modifier = Modifier.fillMaxWidth().testTag("trends_selected_detail"),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
              text = "${selected.label}: ${selected.rangeLabel}",
              style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column {
                Text("Total Steps", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("%,d".format(selected.totalSteps), style = MaterialTheme.typography.titleLarge)
              }
              Column {
                Text("Daily Avg", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("%,d".format(selected.averageSteps), style = MaterialTheme.typography.titleLarge)
              }
              Column {
                Text("Goal Days", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${selected.daysGoalMet}/7", style = MaterialTheme.typography.titleLarge)
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Period Summary Card
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(16.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column {
            Text("Period Total", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("%,d steps".format(state.totalSteps), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          }
          Column {
            Text("Daily Average", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("%,d".format(state.averageSteps), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          }
          Column {
            Text("Est. Distance", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
              FitnessCalculator.formatDistance(state.totalDistanceMeters, profile.unitSystem),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}

private data class ChartBarData(
  val shortLabel: String,
  val value: Long,
  val goal: Long,
  val goalMet: Boolean,
  val a11yLabel: String,
)

@Composable
private fun DailyBarChart(
  items: List<ChartBarData>,
  selectedIndex: Int,
  onSelectBar: (Int) -> Unit,
) {
  val maxValue = maxOf(items.maxOfOrNull { it.value } ?: 0L, items.firstOrNull()?.goal ?: 8000L, 1000L)
  val primaryColor = MaterialTheme.colorScheme.primary
  val secondaryColor = MaterialTheme.colorScheme.secondary
  val outlineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
  val selectedBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)

  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "Tap a bar for details",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(color = primaryColor, shape = RoundedCornerShape(3.dp), modifier = Modifier.size(10.dp)) {}
        Spacer(modifier = Modifier.width(4.dp))
        Text("Goal met ★", style = MaterialTheme.typography.labelSmall)
        Spacer(modifier = Modifier.width(10.dp))
        Surface(color = secondaryColor, shape = RoundedCornerShape(3.dp), modifier = Modifier.size(10.dp)) {}
        Spacer(modifier = Modifier.width(4.dp))
        Text("In progress", style = MaterialTheme.typography.labelSmall)
      }
    }

    Spacer(modifier = Modifier.height(14.dp))

    Box(modifier = Modifier.fillMaxWidth().height(190.dp)) {
      val goalFraction = ((items.firstOrNull()?.goal ?: 8000L).toFloat() / maxValue.toFloat()).coerceIn(0f, 1f)
      Canvas(modifier = Modifier.fillMaxSize().padding(bottom = 28.dp)) {
        val chartHeight = size.height
        val goalY = chartHeight * (1f - goalFraction)
        drawLine(
          color = outlineColor,
          start = Offset(0f, goalY),
          end = Offset(size.width, goalY),
          strokeWidth = 1.5.dp.toPx(),
          pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
        )
      }

      Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Bottom,
      ) {
        items.forEachIndexed { index, item ->
          val barFraction = (item.value.toFloat() / maxValue.toFloat()).coerceIn(0f, 1f)
          val isSelected = index == selectedIndex
          val barColor = if (item.goalMet) primaryColor else secondaryColor

          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom,
            modifier =
              Modifier.weight(1f)
                .fillMaxSize()
                .clip(RoundedCornerShape(8.dp))
                .background(if (isSelected) selectedBg else androidx.compose.ui.graphics.Color.Transparent)
                .clickable { onSelectBar(index) }
                .semantics(mergeDescendants = true) { contentDescription = item.a11yLabel }
                .padding(horizontal = 3.dp, vertical = 4.dp),
          ) {
            Box(
              modifier = Modifier.weight(1f).fillMaxWidth(),
              contentAlignment = Alignment.BottomCenter,
            ) {
              Canvas(modifier = Modifier.fillMaxSize()) {
                val barWidth = (size.width * 0.56f).coerceAtMost(32.dp.toPx())
                val minHeight = if (item.value > 0L) 6.dp.toPx() else 2.dp.toPx()
                val barHeight = maxOf(size.height * barFraction, minHeight)
                val left = (size.width - barWidth) / 2f
                val top = size.height - barHeight
                drawRoundRect(
                  color = if (item.value == 0L) outlineColor.copy(alpha = 0.25f) else barColor,
                  topLeft = Offset(left, top),
                  size = Size(barWidth, barHeight),
                  cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                )
                if (item.goalMet) {
                  // Distinct geometric cap dot so goal-met bars are distinguishable without color
                  drawCircle(
                    color = primaryColor,
                    radius = 3.5.dp.toPx(),
                    center = Offset(size.width / 2f, (top - 7.dp.toPx()).coerceAtLeast(4.dp.toPx())),
                  )
                }
              }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = item.shortLabel,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
              color =
                if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
              maxLines = 1,
            )
          }
        }
      }
    }
  }
}
