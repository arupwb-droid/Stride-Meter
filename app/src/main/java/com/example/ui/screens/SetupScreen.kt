package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.SetupActionType
import com.example.domain.SetupCheckItem
import com.example.domain.SetupStatus
import com.example.domain.SetupVerificationType
import com.example.domain.ThemeMode
import com.example.sensor.DeviceSensorCapabilities
import com.example.ui.WalkTestState
import com.example.ui.components.SetupStatusBadge

@Composable
fun SetupScreen(
  capabilities: DeviceSensorCapabilities,
  checklist: List<SetupCheckItem>,
  walkTestState: WalkTestState,
  themeMode: ThemeMode,
  onRefreshChecks: () -> Unit,
  onExecuteAction: (SetupCheckItem, SetupActionType) -> Unit,
  modifier: Modifier = Modifier,
) {
  val isDarkTheme =
    when (themeMode) {
      ThemeMode.SYSTEM -> isSystemInDarkTheme()
      ThemeMode.LIGHT -> false
      ThemeMode.DARK -> true
    }

  var showTroubleshooting by remember { mutableStateOf(false) }

  val completeCount = checklist.count { it.status == SetupStatus.COMPLETE }
  val attentionCount = checklist.count { it.status == SetupStatus.NEEDS_ATTENTION }
  val notStartedCount = checklist.count { it.status == SetupStatus.NOT_STARTED }

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Phone Setup",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text = "Prepare your phone for reliable, battery-friendly step tracking.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        OutlinedButton(
          onClick = onRefreshChecks,
          modifier = Modifier.testTag("setup_refresh_button"),
        ) {
          Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Re-check")
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      // Visual Hero Banner + Device Diagnostics Summary
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Image(
            painter = painterResource(id = R.drawable.img_walk_banner),
            contentDescription = "Walking outdoors banner",
            contentScale = ContentScale.Crop,
            modifier =
              Modifier.fillMaxWidth()
                .height(110.dp)
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)),
          )
          Column(modifier = Modifier.padding(16.dp)) {
            Text(
              text =
                "Device: ${capabilities.manufacturer.ifBlank { "Android" }} ${capabilities.model}".trim(),
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text = "Android ${capabilities.androidRelease} (API ${capabilities.sdkInt})",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = "$completeCount Complete",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = "• $attentionCount Needs attention",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
              )
              Text(
                text = "• $notStartedCount Not started",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      // Privacy Assurance Card
      Card(
        shape = MaterialTheme.shapes.medium,
        colors =
          CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
          ),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          verticalAlignment = Alignment.Top,
        ) {
          Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Text(
            text =
              "Privacy guarantee: Activity data stays locally on your device. StrideMeter clearly marks which checks Android verifies automatically versus settings you confirm yourself, and never asks you to disable device security protections.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Checklist Cards
      checklist.forEach { item ->
        SetupItemCard(
          item = item,
          walkTestState = if (item.id == "walk_test") walkTestState else null,
          isDarkTheme = isDarkTheme,
          onExecuteAction = onExecuteAction,
        )
        Spacer(modifier = Modifier.height(12.dp))
      }

      // Troubleshooting Section
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        onClick = { showTroubleshooting = !showTroubleshooting },
        modifier = Modifier.fillMaxWidth().testTag("setup_troubleshooting_toggle"),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.HelpOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "Troubleshooting: Steps Not Recording?",
                style = MaterialTheme.typography.titleMedium,
              )
            }
            Icon(
              imageVector =
                if (showTroubleshooting) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
              contentDescription = if (showTroubleshooting) "Collapse" else "Expand",
            )
          }

          AnimatedVisibility(visible = showTroubleshooting) {
            Column(
              modifier = Modifier.padding(top = 12.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              TroubleshootingBullet(
                title = "Walk steadily for 10–15 seconds",
                body =
                  "Android's hardware step counter filters out brief arm movements or shakes. Walk continuously with your phone in a pocket or hand during the Walk Test.",
              )
              TroubleshootingBullet(
                title = "Check Battery Saver & Background Rules",
                body =
                  "System Battery Saver, Doze mode, or manufacturer 'Sleeping Apps' lists can pause background listeners. On the Home tab, turning on Background Step Service keeps a foreground health listener active while minimized.",
              )
              TroubleshootingBullet(
                title = "Phone reboot behavior",
                body =
                  "Android resets the hardware step sensor to 0 whenever your phone restarts. StrideMeter detects reboots automatically so steps recorded earlier in the day are preserved.",
              )
              TroubleshootingBullet(
                title = "No step sensor on this device",
                body =
                  "Some tablets and emulators do not include a hardware step counter. Use the 'Log Walk' action on Home or optional GPS outdoor walks instead.",
              )
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}

@Composable
private fun SetupItemCard(
  item: SetupCheckItem,
  walkTestState: WalkTestState?,
  isDarkTheme: Boolean,
  onExecuteAction: (SetupCheckItem, SetupActionType) -> Unit,
) {
  Card(
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
    modifier = Modifier.fillMaxWidth().testTag("setup_card_${item.id}"),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
          Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Spacer(modifier = Modifier.height(4.dp))
          Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant,
              shape = RoundedCornerShape(6.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              ) {
                Icon(
                  imageVector =
                    if (item.verificationType == SetupVerificationType.VERIFIED_BY_ANDROID) {
                      Icons.Filled.VerifiedUser
                    } else {
                      Icons.Filled.Build
                    },
                  contentDescription = null,
                  modifier = Modifier.size(12.dp),
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = item.verificationType.label,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            if (item.isOptional) {
              Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(6.dp),
              ) {
                Text(
                  text = "Optional",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                  modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                )
              }
            }
          }
        }
        SetupStatusBadge(status = item.status, isDarkTheme = isDarkTheme)
      }

      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = item.explanation,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = item.statusDetail,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
      )

      if (walkTestState is WalkTestState.Running) {
        Spacer(modifier = Modifier.height(10.dp))
        LinearProgressIndicator(
          progress = { (walkTestState.detectedDelta / 5f).coerceIn(0.05f, 1f) },
          modifier = Modifier.fillMaxWidth().height(8.dp),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = "Live walk progress: ${walkTestState.detectedDelta} / 5 steps needed to pass",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )
      } else if (walkTestState is WalkTestState.Passed) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "Step counting verified!",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }

      if (item.actionLabel != null || item.secondaryActionLabel != null) {
        Spacer(modifier = Modifier.height(12.dp))
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (item.actionLabel != null && item.actionType != SetupActionType.NONE) {
            Button(
              onClick = { onExecuteAction(item, item.actionType) },
              modifier = Modifier.testTag("setup_primary_${item.id}"),
            ) {
              Text(item.actionLabel)
            }
          }
          if (item.secondaryActionLabel != null && item.secondaryActionType != SetupActionType.NONE) {
            if (item.secondaryActionType == SetupActionType.CONFIRM_MANUALLY) {
              OutlinedButton(
                onClick = { onExecuteAction(item, item.secondaryActionType) },
                modifier = Modifier.testTag("setup_secondary_${item.id}"),
              ) {
                Text(item.secondaryActionLabel)
              }
            } else {
              TextButton(
                onClick = { onExecuteAction(item, item.secondaryActionType) },
                modifier = Modifier.testTag("setup_secondary_${item.id}"),
              ) {
                Text(item.secondaryActionLabel)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun TroubleshootingBullet(title: String, body: String) {
  Column {
    Text(text = "• $title", style = MaterialTheme.typography.titleMedium)
    Spacer(modifier = Modifier.height(2.dp))
    Text(
      text = body,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(start = 12.dp),
    )
  }
}
