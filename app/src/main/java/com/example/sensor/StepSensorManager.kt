package com.example.sensor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

data class DeviceSensorCapabilities(
  val hasStepCounterSensor: Boolean,
  val hasStepDetectorSensor: Boolean,
  val hasFeatureStepCounterFlag: Boolean,
  val sensorName: String?,
  val sensorVendor: String?,
  val androidRelease: String,
  val sdkInt: Int,
  val manufacturer: String,
  val model: String,
  val requiresActivityRecognitionRuntimePermission: Boolean,
  val isActivityRecognitionGranted: Boolean,
  val requiresNotificationRuntimePermission: Boolean,
  val isNotificationPermissionGranted: Boolean,
  val isLocationPermissionGranted: Boolean,
  val isGpsSettingEnabled: Boolean,
  val isIgnoringBatteryOptimizations: Boolean,
)

class StepSensorManager(private val context: Context) {
  private val sensorManager: SensorManager? =
    context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

  private val activeListeners = CopyOnWriteArraySet<SensorEventListener>()

  fun inspectCapabilities(): DeviceSensorCapabilities {
    val stepCounter = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    val stepDetector = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
    val pm = context.packageManager
    val hasFeatureFlag = pm.hasSystemFeature(PackageManager.FEATURE_SENSOR_STEP_COUNTER)

    val requiresActivityRuntime = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    val activityGranted =
      if (requiresActivityRuntime) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) ==
          PackageManager.PERMISSION_GRANTED
      } else {
        true
      }

    val requiresNotificationRuntime = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val notificationGranted =
      if (requiresNotificationRuntime) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      } else {
        true
      }

    val fineGranted =
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val coarseGranted =
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val ignoringBatteryOpt =
      powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false

    val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    val gpsEnabled =
      locationManager != null &&
        LocationManagerCompat.isLocationEnabled(locationManager) &&
        (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
          (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            locationManager.isProviderEnabled(LocationManager.FUSED_PROVIDER)) ||
          locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER))

    return DeviceSensorCapabilities(
      hasStepCounterSensor = stepCounter != null,
      hasStepDetectorSensor = stepDetector != null,
      hasFeatureStepCounterFlag = hasFeatureFlag,
      sensorName = stepCounter?.name,
      sensorVendor = stepCounter?.vendor,
      androidRelease = Build.VERSION.RELEASE ?: "Unknown",
      sdkInt = Build.VERSION.SDK_INT,
      manufacturer = Build.MANUFACTURER.orEmpty(),
      model = Build.MODEL.orEmpty(),
      requiresActivityRecognitionRuntimePermission = requiresActivityRuntime,
      isActivityRecognitionGranted = activityGranted,
      requiresNotificationRuntimePermission = requiresNotificationRuntime,
      isNotificationPermissionGranted = notificationGranted,
      isLocationPermissionGranted = fineGranted || coarseGranted,
      isGpsSettingEnabled = gpsEnabled,
      isIgnoringBatteryOptimizations = ignoringBatteryOpt,
    )
  }

  /**
   * Streams cumulative steps since device reboot from Sensor.TYPE_STEP_COUNTER.
   * Background service callers can pass SENSOR_DELAY_NORMAL and batching latency to save power.
   */
  fun observeStepCounter(
    samplingPeriodUs: Int = SensorManager.SENSOR_DELAY_UI,
    maxReportLatencyUs: Int = 0,
  ): Flow<Long> = callbackFlow {
    val manager = sensorManager
    val sensor = manager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    if (manager == null || sensor == null) {
      close()
      return@callbackFlow
    }

    val listener =
      object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
          val value = event?.values?.firstOrNull()?.toLong() ?: return
          if (value >= 0L) {
            trySend(value)
          }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
      }

    val registered =
      manager.registerListener(listener, sensor, samplingPeriodUs, maxReportLatencyUs)

    if (!registered) {
      close()
      return@callbackFlow
    }

    activeListeners.add(listener)
    // Flush any already-queued hardware FIFO step events immediately on registration
    manager.flush(listener)

    awaitClose {
      activeListeners.remove(listener)
      manager.unregisterListener(listener)
    }
  }

  /** Flushes any batched step events from the hardware sensor FIFO to active listeners. */
  fun flushActiveListeners(): Boolean {
    val manager = sensorManager ?: return false
    var flushedAny = false
    for (listener in activeListeners) {
      if (manager.flush(listener)) {
        flushedAny = true
      }
    }
    return flushedAny
  }
}
