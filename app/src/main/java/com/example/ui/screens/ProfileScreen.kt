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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.SetupConfirmations
import com.example.domain.FitnessCalculator
import com.example.domain.ThemeMode
import com.example.domain.UnitSystem
import com.example.domain.UserProfile
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
  profile: UserProfile,
  confirmations: SetupConfirmations,
  storedDayCount: Int,
  onSaveProfile: (Int?, Double?, Double?, UnitSystem, ThemeMode) -> Unit,
  onUnitSystemChanged: (UnitSystem) -> Unit,
  onThemeModeChanged: (ThemeMode) -> Unit,
  onGpsOptInChanged: (Boolean) -> Unit,
  onExportCsv: () -> Unit,
  onDeleteHistory: () -> Unit,
  onDeleteAllData: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var ageInput by remember { mutableStateOf(profile.age?.toString().orEmpty()) }
  var heightCmInput by remember {
    mutableStateOf(profile.heightCm?.roundToInt()?.toString().orEmpty())
  }
  var feetInput by remember {
    mutableStateOf(
      profile.heightCm?.let { FitnessCalculator.cmToFeetAndInches(it).first.toString() }.orEmpty()
    )
  }
  var inchesInput by remember {
    mutableStateOf(
      profile.heightCm?.let { FitnessCalculator.cmToFeetAndInches(it).second.toString() }.orEmpty()
    )
  }
  var weightInput by remember {
    mutableStateOf(
      profile.weightKg?.let { kg ->
        val display =
          if (profile.unitSystem == UnitSystem.METRIC) kg else FitnessCalculator.kgToLbs(kg)
        String.format(java.util.Locale.US, "%.1f", display)
      }.orEmpty()
    )
  }

  LaunchedEffect(profile) {
    ageInput = profile.age?.toString().orEmpty()
    heightCmInput = profile.heightCm?.roundToInt()?.toString().orEmpty()
    val ftIn = profile.heightCm?.let { FitnessCalculator.cmToFeetAndInches(it) }
    feetInput = ftIn?.first?.toString().orEmpty()
    inchesInput = ftIn?.second?.toString().orEmpty()
    weightInput =
      profile.weightKg?.let { kg ->
        val display =
          if (profile.unitSystem == UnitSystem.METRIC) kg else FitnessCalculator.kgToLbs(kg)
        String.format(java.util.Locale.US, "%.1f", display)
      }.orEmpty()
  }

  var showDeleteHistoryDialog by remember { mutableStateOf(false) }
  var showDeleteAllDialog by remember { mutableStateOf(false) }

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
        text = "Profile & Privacy",
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )
      Text(
        text = "Optional body metrics improve distance & active calorie estimates.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Spacer(modifier = Modifier.height(14.dp))

      // Body Metrics Card
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Person,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Personal Details (Local Only)", style = MaterialTheme.typography.titleMedium)
          }
          Spacer(modifier = Modifier.height(12.dp))

          OutlinedTextField(
            value = ageInput,
            onValueChange = { ageInput = it.filter { ch -> ch.isDigit() }.take(3) },
            label = { Text("Age (years, optional)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("profile_age_input"),
          )

          Spacer(modifier = Modifier.height(10.dp))

          if (profile.unitSystem == UnitSystem.METRIC) {
            OutlinedTextField(
              value = heightCmInput,
              onValueChange = { heightCmInput = it.filter { ch -> ch.isDigit() }.take(3) },
              label = { Text("Height (cm) — refines stride length") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("profile_height_cm_input"),
            )
          } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              OutlinedTextField(
                value = feetInput,
                onValueChange = { feetInput = it.filter { ch -> ch.isDigit() }.take(1) },
                label = { Text("Height (ft)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("profile_height_ft_input"),
              )
              OutlinedTextField(
                value = inchesInput,
                onValueChange = { inchesInput = it.filter { ch -> ch.isDigit() }.take(2) },
                label = { Text("Height (in)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("profile_height_in_input"),
              )
            }
          }

          Spacer(modifier = Modifier.height(10.dp))

          OutlinedTextField(
            value = weightInput,
            onValueChange = { raw ->
              weightInput = raw.filter { ch -> ch.isDigit() || ch == '.' }.take(6)
            },
            label = {
              Text(
                if (profile.unitSystem == UnitSystem.METRIC)
                  "Weight (kg) — required for calorie estimates"
                else "Weight (lbs) — required for calorie estimates"
              )
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("profile_weight_input"),
          )

          Spacer(modifier = Modifier.height(14.dp))

          Button(
            onClick = {
              val parsedAge = ageInput.toIntOrNull()?.takeIf { it in 10..110 }
              val parsedHeightCm =
                if (profile.unitSystem == UnitSystem.METRIC) {
                  heightCmInput.toDoubleOrNull()?.takeIf { it in 80.0..250.0 }
                } else {
                  val ft = feetInput.toIntOrNull()
                  val inc = inchesInput.toIntOrNull() ?: 0
                  if (ft != null && ft in 2..8) {
                    FitnessCalculator.feetAndInchesToCm(ft, inc)
                  } else null
                }
              val parsedWeightKg =
                weightInput.toDoubleOrNull()?.let { value ->
                  val kg =
                    if (profile.unitSystem == UnitSystem.METRIC) value
                    else FitnessCalculator.lbsToKg(value)
                  kg.takeIf { it in 20.0..350.0 }
                }
              onSaveProfile(
                parsedAge,
                parsedHeightCm,
                parsedWeightKg,
                profile.unitSystem,
                profile.themeMode,
              )
            },
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("profile_save_button"),
          ) {
            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Save Profile")
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Units & Theme Card
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Palette,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.tertiary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Units & Appearance", style = MaterialTheme.typography.titleMedium)
          }

          Spacer(modifier = Modifier.height(10.dp))
          Text("Measurement Units", style = MaterialTheme.typography.labelMedium)
          Spacer(modifier = Modifier.height(6.dp))
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UnitSystem.entries.forEach { unit ->
              FilterChip(
                selected = profile.unitSystem == unit,
                onClick = { onUnitSystemChanged(unit) },
                label = { Text(unit.label) },
                modifier = Modifier.testTag("unit_chip_${unit.name.lowercase()}"),
              )
            }
          }

          Spacer(modifier = Modifier.height(12.dp))
          Text("App Theme", style = MaterialTheme.typography.labelMedium)
          Spacer(modifier = Modifier.height(6.dp))
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { mode ->
              FilterChip(
                selected = profile.themeMode == mode,
                onClick = { onThemeModeChanged(mode) },
                label = { Text(mode.label) },
                modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}"),
              )
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Privacy & Data Management Card
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Lock,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Privacy & Data Controls", style = MaterialTheme.typography.titleMedium)
          }
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text =
              "All data is stored locally on this device ($storedDayCount day(s) saved). StrideMeter does not upload health data, show ads, or share analytics.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          Spacer(modifier = Modifier.height(12.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
              Text(
                text = "Auto-Detect Outdoor Walk/Run (GPS)",
                style = MaterialTheme.typography.titleMedium,
              )
              Text(
                text = "Automatically detect outdoor walks & runs when phone GPS is on.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = confirmations.gpsOptInEnabled,
              onCheckedChange = onGpsOptInChanged,
              modifier = Modifier.testTag("profile_gps_opt_in_switch"),
            )
          }

          Spacer(modifier = Modifier.height(14.dp))

          OutlinedButton(
            onClick = onExportCsv,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("export_csv_button"),
          ) {
            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Export Local Activity CSV")
          }

          Spacer(modifier = Modifier.height(8.dp))

          OutlinedButton(
            onClick = { showDeleteHistoryDialog = true },
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("delete_history_button"),
          ) {
            Icon(
              Icons.Filled.DeleteForever,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Delete Activity History")
          }

          Spacer(modifier = Modifier.height(8.dp))

          OutlinedButton(
            onClick = { showDeleteAllDialog = true },
            colors =
              ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("delete_all_data_button"),
          ) {
            Icon(
              Icons.Filled.DeleteForever,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Delete All Data & Reset Profile")
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))
      Text(
        text =
          "Accuracy & Medical Disclaimer: Step counts rely on device motion hardware and vary by phone placement and model. Calorie and distance figures are approximate estimates and are not medical or nutritional advice.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(16.dp))
    }
  }

  if (showDeleteHistoryDialog) {
    AlertDialog(
      onDismissRequest = { showDeleteHistoryDialog = false },
      title = { Text("Delete Activity History?") },
      text = {
        Text(
          "This permanently removes your locally stored daily step, distance, and active time records. Your profile and goals stay intact."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onDeleteHistory()
            showDeleteHistoryDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("confirm_delete_history_btn"),
        ) {
          Text("Delete History")
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteHistoryDialog = false }) { Text("Cancel") }
      },
    )
  }

  if (showDeleteAllDialog) {
    AlertDialog(
      onDismissRequest = { showDeleteAllDialog = false },
      title = { Text("Delete All Local Data?") },
      text = {
        Text(
          "This deletes all step history, body metrics, goals, and setup confirmations stored on this device."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onDeleteAllData()
            showDeleteAllDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("confirm_delete_all_btn"),
        ) {
          Text("Delete Everything")
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteAllDialog = false }) { Text("Cancel") }
      },
    )
  }
}
