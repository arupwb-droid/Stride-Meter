package com.example.domain

data class SensorCheckpoint(
  val date: String,
  val lastSensorTotal: Long,
  val todaySteps: Long,
)

/**
 * Pure state machine converting Android's cumulative-since-reboot TYPE_STEP_COUNTER readings
 * into reliable daily step totals across app restarts, device reboots, and midnight rollovers.
 */
object StepDeltaCalculator {
  fun applyReading(
    previous: SensorCheckpoint?,
    currentDate: String,
    sensorTotalSinceBoot: Long,
  ): SensorCheckpoint {
    if (sensorTotalSinceBoot < 0L) {
      return previous ?: SensorCheckpoint(currentDate, 0L, 0L)
    }

    if (previous == null) {
      return SensorCheckpoint(
        date = currentDate,
        lastSensorTotal = sensorTotalSinceBoot,
        todaySteps = 0L,
      )
    }

    if (previous.date != currentDate) {
      // Midnight / date rollover: start today at 0 with current sensor total as baseline
      // without guessing how steps were split across midnight.
      return SensorCheckpoint(
        date = currentDate,
        lastSensorTotal = sensorTotalSinceBoot,
        todaySteps = 0L,
      )
    }

    val delta =
      if (sensorTotalSinceBoot >= previous.lastSensorTotal) {
        sensorTotalSinceBoot - previous.lastSensorTotal
      } else {
        // Device reboot occurred since last reading; hardware counter reset to 0.
        sensorTotalSinceBoot
      }

    return SensorCheckpoint(
      date = currentDate,
      lastSensorTotal = sensorTotalSinceBoot,
      todaySteps = (previous.todaySteps + delta).coerceAtLeast(0L),
    )
  }
}
