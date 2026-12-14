package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.SetupStatus
import com.example.ui.theme.StatusAttentionDark
import com.example.ui.theme.StatusAttentionLight
import com.example.ui.theme.StatusCompleteDark
import com.example.ui.theme.StatusCompleteLight
import com.example.ui.theme.StatusNeutralDark
import com.example.ui.theme.StatusNeutralLight
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun StepProgressRing(
  steps: Long,
  goalSteps: Int,
  modifier: Modifier = Modifier,
  subtitleText: String? = null,
  badgeText: String? = null,
  ringColor: Color = MaterialTheme.colorScheme.primary,
) {
  val rawProgress =
    if (goalSteps <= 0) 0f else (steps.toFloat() / goalSteps.toFloat()).coerceIn(0f, 1f)
  val animatedProgress by
    animateFloatAsState(
      targetValue = rawProgress,
      animationSpec = tween(durationMillis = 550),
      label = "step_ring_progress",
    )
  val percent = if (goalSteps <= 0) 0 else ((steps * 100) / goalSteps).toInt().coerceAtMost(999)

  val trackColor = MaterialTheme.colorScheme.surfaceVariant
  val tickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)

  val ringDescription =
    "Steps: $steps, ${subtitleText ?: "of $goalSteps goal"}, ${badgeText ?: "$percent percent complete"}"

  Box(
    contentAlignment = Alignment.Center,
    modifier =
      modifier
        .size(232.dp)
        .semantics(mergeDescendants = true) { contentDescription = ringDescription },
  ) {
    Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
      val strokeWidth = 20.dp.toPx()
      val diameter = size.minDimension
      val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
      val arcSize = Size(diameter, diameter)

      // Background track
      drawArc(
        color = trackColor,
        startAngle = 135f,
        sweepAngle = 270f,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
      )

      // Quarter markers (25%, 50%, 75%, 100%) for color-blind-friendly progress reference
      val radius = diameter / 2f
      val center = Offset(size.width / 2f, size.height / 2f)
      listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { fraction ->
        val angleRad = Math.toRadians((135f + 270f * fraction).toDouble())
        val innerR = radius - strokeWidth * 0.72f
        val outerR = radius - strokeWidth * 0.52f
        drawLine(
          color = tickColor,
          start =
            Offset(
              center.x + (innerR * cos(angleRad)).toFloat(),
              center.y + (innerR * sin(angleRad)).toFloat(),
            ),
          end =
            Offset(
              center.x + (outerR * cos(angleRad)).toFloat(),
              center.y + (outerR * sin(angleRad)).toFloat(),
            ),
          strokeWidth = 2.dp.toPx(),
          cap = StrokeCap.Round,
        )
      }

      if (animatedProgress > 0f) {
        drawArc(
          color = ringColor,
          startAngle = 135f,
          sweepAngle = 270f * animatedProgress,
          useCenter = false,
          topLeft = topLeft,
          size = arcSize,
          style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )
      }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(
        text = "%,d".format(steps),
        style = MaterialTheme.typography.displayLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = subtitleText ?: "of %,d steps".format(goalSteps),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(6.dp))
      Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(50),
      ) {
        Text(
          text = badgeText ?: "$percent% of goal",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
      }
    }
  }
}

@Composable
fun MetricTile(
  icon: ImageVector,
  iconTint: Color,
  label: String,
  value: String,
  badgeText: String?,
  supportingText: String,
  modifier: Modifier = Modifier,
  onClick: (() -> Unit)? = null,
) {
  Card(
    modifier = modifier,
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
    onClick = onClick ?: {},
    enabled = onClick != null,
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Box(
          modifier =
            Modifier.size(34.dp)
              .background(iconTint.copy(alpha = 0.14f), CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(18.dp),
          )
        }
        if (badgeText != null) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(6.dp),
          ) {
            Text(
              text = badgeText,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
        }
      }
      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = value,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = supportingText,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun SetupStatusBadge(
  status: SetupStatus,
  isDarkTheme: Boolean,
  modifier: Modifier = Modifier,
) {
  val (color, icon, label) =
    when (status) {
      SetupStatus.COMPLETE ->
        Triple(
          if (isDarkTheme) StatusCompleteDark else StatusCompleteLight,
          Icons.Filled.CheckCircle,
          status.label,
        )
      SetupStatus.NEEDS_ATTENTION ->
        Triple(
          if (isDarkTheme) StatusAttentionDark else StatusAttentionLight,
          Icons.Filled.Warning,
          status.label,
        )
      SetupStatus.NOT_STARTED ->
        Triple(
          if (isDarkTheme) StatusNeutralDark else StatusNeutralLight,
          Icons.Filled.RadioButtonUnchecked,
          status.label,
        )
    }

  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      modifier
        .background(color.copy(alpha = 0.12f), RoundedCornerShape(50))
        .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
        .padding(horizontal = 10.dp, vertical = 4.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = label,
      tint = color,
      modifier = Modifier.size(14.dp),
    )
    Spacer(modifier = Modifier.width(5.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.SemiBold,
      color = color,
    )
  }
}
