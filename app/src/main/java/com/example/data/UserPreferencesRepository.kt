package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.FitnessGoals
import com.example.domain.OutdoorActivityType
import com.example.domain.SensorCheckpoint
import com.example.domain.ThemeMode
import com.example.domain.UnitSystem
import com.example.domain.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.strideDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "stride_preferences")

data class SetupConfirmations(
  val batteryGuideConfirmed: Boolean = false,
  val oemGuideConfirmed: Boolean = false,
  val walkTestVerified: Boolean = false,
  val backgroundServiceEnabled: Boolean = false,
  val backgroundServiceExplicitlyPaused: Boolean = false,
  val gpsOptInEnabled: Boolean = true,
  val appTrackingEnabled: Boolean = true,
  val activeOutdoorType: OutdoorActivityType? = null,
)

class UserPreferencesRepository(private val context: Context) {

  private object Keys {
    val AGE = intPreferencesKey("profile_age")
    val HEIGHT_CM = doublePreferencesKey("profile_height_cm")
    val WEIGHT_KG = doublePreferencesKey("profile_weight_kg")
    val UNIT_SYSTEM = stringPreferencesKey("unit_system")
    val THEME_MODE = stringPreferencesKey("theme_mode")

    val GOAL_DAILY_STEPS = intPreferencesKey("goal_daily_steps")
    val GOAL_ACTIVE_MINUTES = intPreferencesKey("goal_active_minutes")
    val GOAL_WEEKLY_DAYS = intPreferencesKey("goal_weekly_days")

    val CHECKPOINT_DATE = stringPreferencesKey("sensor_checkpoint_date")
    val CHECKPOINT_SENSOR_TOTAL = longPreferencesKey("sensor_checkpoint_total")
    val CHECKPOINT_TODAY_STEPS = longPreferencesKey("sensor_checkpoint_today_steps")
    val LAST_ACTIVE_MINUTE_BUCKET = longPreferencesKey("last_active_minute_bucket")

    val BATTERY_GUIDE_CONFIRMED = booleanPreferencesKey("setup_battery_confirmed")
    val OEM_GUIDE_CONFIRMED = booleanPreferencesKey("setup_oem_confirmed")
    val WALK_TEST_VERIFIED = booleanPreferencesKey("setup_walk_test_verified")
    val BACKGROUND_SERVICE_ENABLED = booleanPreferencesKey("background_service_enabled")
    val BACKGROUND_SERVICE_EXPLICITLY_PAUSED = booleanPreferencesKey("background_service_explicitly_paused")
    val GPS_OPT_IN_ENABLED = booleanPreferencesKey("gps_opt_in_enabled")

    val APP_TRACKING_ENABLED = booleanPreferencesKey("app_tracking_enabled")
    val ACTIVE_OUTDOOR_TYPE = stringPreferencesKey("active_outdoor_type")
    val REANCHOR_ON_NEXT_READING = booleanPreferencesKey("reanchor_on_next_reading")
  }

  val profileFlow: Flow<UserProfile> =
    context.strideDataStore.data.map { prefs ->
      UserProfile(
        age = prefs[Keys.AGE],
        heightCm = prefs[Keys.HEIGHT_CM],
        weightKg = prefs[Keys.WEIGHT_KG],
        unitSystem =
          prefs[Keys.UNIT_SYSTEM]?.let { name ->
            UnitSystem.entries.firstOrNull { it.name == name }
          } ?: UnitSystem.METRIC,
        themeMode =
          prefs[Keys.THEME_MODE]?.let { name ->
            ThemeMode.entries.firstOrNull { it.name == name }
          } ?: ThemeMode.SYSTEM,
      )
    }

  val goalsFlow: Flow<FitnessGoals> =
    context.strideDataStore.data.map { prefs ->
      FitnessGoals(
        dailySteps = prefs[Keys.GOAL_DAILY_STEPS] ?: 8000,
        dailyActiveMinutes = prefs[Keys.GOAL_ACTIVE_MINUTES] ?: 30,
        weeklyActiveDays = prefs[Keys.GOAL_WEEKLY_DAYS] ?: 5,
      )
    }

  val setupConfirmationsFlow: Flow<SetupConfirmations> =
    context.strideDataStore.data.map { prefs ->
      SetupConfirmations(
        batteryGuideConfirmed = prefs[Keys.BATTERY_GUIDE_CONFIRMED] ?: false,
        oemGuideConfirmed = prefs[Keys.OEM_GUIDE_CONFIRMED] ?: false,
        walkTestVerified = prefs[Keys.WALK_TEST_VERIFIED] ?: false,
        backgroundServiceEnabled = prefs[Keys.BACKGROUND_SERVICE_ENABLED] ?: false,
        backgroundServiceExplicitlyPaused =
          prefs[Keys.BACKGROUND_SERVICE_EXPLICITLY_PAUSED] ?: false,
        gpsOptInEnabled = prefs[Keys.GPS_OPT_IN_ENABLED] ?: true,
        appTrackingEnabled = prefs[Keys.APP_TRACKING_ENABLED] ?: true,
        activeOutdoorType =
          prefs[Keys.ACTIVE_OUTDOOR_TYPE]?.let { name ->
            OutdoorActivityType.entries.firstOrNull { it.name == name }
          },
      )
    }

  suspend fun isAppTrackingEnabled(): Boolean {
    return context.strideDataStore.data.first()[Keys.APP_TRACKING_ENABLED] ?: true
  }

  suspend fun isGpsOptInEnabled(): Boolean {
    return context.strideDataStore.data.first()[Keys.GPS_OPT_IN_ENABLED] ?: true
  }

  suspend fun getActiveOutdoorType(): OutdoorActivityType? {
    val name = context.strideDataStore.data.first()[Keys.ACTIVE_OUTDOOR_TYPE] ?: return null
    return OutdoorActivityType.entries.firstOrNull { it.name == name }
  }

  suspend fun consumeReanchorFlag(): Boolean {
    var shouldReanchor = false
    context.strideDataStore.edit { prefs ->
      shouldReanchor = prefs[Keys.REANCHOR_ON_NEXT_READING] ?: false
      if (shouldReanchor) {
        prefs[Keys.REANCHOR_ON_NEXT_READING] = false
      }
    }
    return shouldReanchor
  }

  suspend fun getSensorCheckpoint(): SensorCheckpoint? {
    val prefs = context.strideDataStore.data.first()
    val date = prefs[Keys.CHECKPOINT_DATE] ?: return null
    val total = prefs[Keys.CHECKPOINT_SENSOR_TOTAL] ?: return null
    val today = prefs[Keys.CHECKPOINT_TODAY_STEPS] ?: 0L
    return SensorCheckpoint(date = date, lastSensorTotal = total, todaySteps = today)
  }

  suspend fun getLastActiveMinuteBucket(): Long {
    return context.strideDataStore.data.first()[Keys.LAST_ACTIVE_MINUTE_BUCKET] ?: -1L
  }

  suspend fun saveSensorCheckpoint(checkpoint: SensorCheckpoint, activeMinuteBucket: Long?) {
    context.strideDataStore.edit { prefs ->
      prefs[Keys.CHECKPOINT_DATE] = checkpoint.date
      prefs[Keys.CHECKPOINT_SENSOR_TOTAL] = checkpoint.lastSensorTotal
      prefs[Keys.CHECKPOINT_TODAY_STEPS] = checkpoint.todaySteps
      if (activeMinuteBucket != null) {
        prefs[Keys.LAST_ACTIVE_MINUTE_BUCKET] = activeMinuteBucket
      }
    }
  }

  suspend fun clearSensorCheckpoint() {
    context.strideDataStore.edit { prefs ->
      prefs.remove(Keys.CHECKPOINT_DATE)
      prefs.remove(Keys.CHECKPOINT_SENSOR_TOTAL)
      prefs.remove(Keys.CHECKPOINT_TODAY_STEPS)
      prefs.remove(Keys.LAST_ACTIVE_MINUTE_BUCKET)
      prefs.remove(Keys.REANCHOR_ON_NEXT_READING)
    }
  }

  suspend fun setAppTrackingEnabled(enabled: Boolean) {
    context.strideDataStore.edit { prefs ->
      prefs[Keys.APP_TRACKING_ENABLED] = enabled
      if (!enabled) {
        prefs.remove(Keys.ACTIVE_OUTDOOR_TYPE)
      } else {
        // Re-anchor hardware sensor baseline so steps taken while disabled are not counted
        prefs[Keys.REANCHOR_ON_NEXT_READING] = true
      }
    }
  }

  suspend fun setActiveOutdoorType(type: OutdoorActivityType?) {
    context.strideDataStore.edit { prefs ->
      if (type != null) prefs[Keys.ACTIVE_OUTDOOR_TYPE] = type.name
      else prefs.remove(Keys.ACTIVE_OUTDOOR_TYPE)
    }
  }

  suspend fun updateProfile(
    age: Int?,
    heightCm: Double?,
    weightKg: Double?,
    unitSystem: UnitSystem,
    themeMode: ThemeMode,
  ) {
    context.strideDataStore.edit { prefs ->
      if (age != null) prefs[Keys.AGE] = age else prefs.remove(Keys.AGE)
      if (heightCm != null) prefs[Keys.HEIGHT_CM] = heightCm else prefs.remove(Keys.HEIGHT_CM)
      if (weightKg != null) prefs[Keys.WEIGHT_KG] = weightKg else prefs.remove(Keys.WEIGHT_KG)
      prefs[Keys.UNIT_SYSTEM] = unitSystem.name
      prefs[Keys.THEME_MODE] = themeMode.name
    }
  }

  suspend fun updateUnitSystem(unitSystem: UnitSystem) {
    context.strideDataStore.edit { prefs -> prefs[Keys.UNIT_SYSTEM] = unitSystem.name }
  }

  suspend fun updateThemeMode(themeMode: ThemeMode) {
    context.strideDataStore.edit { prefs -> prefs[Keys.THEME_MODE] = themeMode.name }
  }

  suspend fun updateGoals(goals: FitnessGoals) {
    context.strideDataStore.edit { prefs ->
      prefs[Keys.GOAL_DAILY_STEPS] = goals.dailySteps.coerceIn(500, 50_000)
      prefs[Keys.GOAL_ACTIVE_MINUTES] = goals.dailyActiveMinutes.coerceIn(5, 300)
      prefs[Keys.GOAL_WEEKLY_DAYS] = goals.weeklyActiveDays.coerceIn(1, 7)
    }
  }

  suspend fun setBatteryGuideConfirmed(confirmed: Boolean) {
    context.strideDataStore.edit { it[Keys.BATTERY_GUIDE_CONFIRMED] = confirmed }
  }

  suspend fun setOemGuideConfirmed(confirmed: Boolean) {
    context.strideDataStore.edit { it[Keys.OEM_GUIDE_CONFIRMED] = confirmed }
  }

  suspend fun setWalkTestVerified(verified: Boolean) {
    context.strideDataStore.edit { it[Keys.WALK_TEST_VERIFIED] = verified }
  }

  suspend fun setBackgroundServiceEnabled(
    enabled: Boolean,
    explicitlyPaused: Boolean = !enabled,
  ) {
    context.strideDataStore.edit {
      it[Keys.BACKGROUND_SERVICE_ENABLED] = enabled
      it[Keys.BACKGROUND_SERVICE_EXPLICITLY_PAUSED] = explicitlyPaused
    }
  }

  suspend fun setGpsOptInEnabled(enabled: Boolean) {
    context.strideDataStore.edit { it[Keys.GPS_OPT_IN_ENABLED] = enabled }
  }

  suspend fun resetAllProfileAndSetup() {
    context.strideDataStore.edit { it.clear() }
  }
}
