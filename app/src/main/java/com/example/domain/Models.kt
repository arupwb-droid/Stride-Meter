package com.example.domain

enum class ThemeMode(val label: String) {
  SYSTEM("System"),
  LIGHT("Light"),
  DARK("Dark"),
}

enum class UnitSystem(val label: String, val distanceUnit: String, val weightUnit: String) {
  METRIC("Metric (km, cm, kg)", "km", "kg"),
  IMPERIAL("Imperial (mi, ft/in, lbs)", "mi", "lbs"),
}

enum class ActivityScope(val label: String) {
  OVERALL("Overall"),
  OUTDOOR("Outdoor"),
  INDOOR("Indoor"),
}

enum class OutdoorActivityType(val label: String) {
  WALK("Outdoor Walk"),
  RUN("Outdoor Run"),
}

data class UserProfile(
  val age: Int? = null,
  val heightCm: Double? = null,
  val weightKg: Double? = null,
  val unitSystem: UnitSystem = UnitSystem.METRIC,
  val themeMode: ThemeMode = ThemeMode.SYSTEM,
) {
  val hasWeightForCalories: Boolean
    get() = weightKg != null && weightKg > 0.0

  val hasHeightForStride: Boolean
    get() = heightCm != null && heightCm > 0.0
}

data class FitnessGoals(
  val dailySteps: Int = 8000,
  val dailyActiveMinutes: Int = 30,
  val weeklyActiveDays: Int = 5,
)

enum class SetupStatus(val label: String) {
  NOT_STARTED("Not started"),
  NEEDS_ATTENTION("Needs attention"),
  COMPLETE("Complete"),
}

enum class SetupVerificationType(val label: String) {
  VERIFIED_BY_ANDROID("Verified by Android"),
  USER_CONFIRMATION("Confirm manually"),
}

enum class SetupActionType {
  NONE,
  REQUEST_ACTIVITY_PERMISSION,
  REQUEST_NOTIFICATION_PERMISSION,
  REQUEST_LOCATION_PERMISSION,
  OPEN_APP_SETTINGS,
  OPEN_BATTERY_OPTIMIZATION_SETTINGS,
  OPEN_LOCATION_SETTINGS,
  CONFIRM_MANUALLY,
  RUN_WALK_TEST,
}

data class SetupCheckItem(
  val id: String,
  val title: String,
  val explanation: String,
  val status: SetupStatus,
  val verificationType: SetupVerificationType,
  val statusDetail: String,
  val actionType: SetupActionType = SetupActionType.NONE,
  val actionLabel: String? = null,
  val secondaryActionType: SetupActionType = SetupActionType.NONE,
  val secondaryActionLabel: String? = null,
  val isOptional: Boolean = false,
  val isUserConfirmed: Boolean = false,
)

data class DailyActivitySummary(
  val date: String,
  val steps: Long,
  val distanceMeters: Double,
  val isPersonalizedStride: Boolean,
  val caloriesKcal: Double?,
  val caloriesNote: String,
  val activeMinutes: Int,
  val gpsDistanceMeters: Double,
  val lastUpdatedEpochMs: Long?,
  val goalSteps: Int,
  val goalActiveMinutes: Int,
  val outdoorWalkSteps: Long = 0L,
  val outdoorRunSteps: Long = 0L,
  val outdoorWalkDistanceMeters: Double = 0.0,
  val outdoorWalkCaloriesKcal: Double? = null,
  val outdoorDistanceMeters: Double = 0.0,
  val outdoorCaloriesKcal: Double? = null,
  val outdoorActiveMinutes: Int = 0,
  val indoorSteps: Long = 0L,
  val indoorDistanceMeters: Double = 0.0,
  val indoorCaloriesKcal: Double? = null,
  val indoorActiveMinutes: Int = 0,
) {
  val outdoorSteps: Long
    get() = outdoorWalkSteps + outdoorRunSteps

  val stepProgress: Float
    get() = if (goalSteps <= 0) 0f else (steps.toFloat() / goalSteps.toFloat()).coerceIn(0f, 1f)

  val activeMinutesProgress: Float
    get() =
      if (goalActiveMinutes <= 0) 0f
      else (activeMinutes.toFloat() / goalActiveMinutes.toFloat()).coerceIn(0f, 1f)

  val goalMet: Boolean
    get() = goalSteps > 0 && steps >= goalSteps
}
