package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.StrideApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Restores the user-enabled health foreground service after device reboot or app update,
 * strictly checking sensor availability, ACTIVITY_RECOGNITION permission, and user opt-in.
 */
class StepTrackingBootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    if (
      action != Intent.ACTION_BOOT_COMPLETED &&
        action != Intent.ACTION_MY_PACKAGE_REPLACED
    ) {
      return
    }

    val pendingResult = goAsync()
    val app = context.applicationContext as? StrideApplication
    if (app == null) {
      pendingResult.finish()
      return
    }

    CoroutineScope(Dispatchers.IO).launch {
      try {
        val confirmations = app.preferencesRepository.setupConfirmationsFlow.first()
        val capabilities = app.stepSensorManager.inspectCapabilities()
        val allowLocationFgs =
          confirmations.gpsOptInEnabled &&
            capabilities.isLocationPermissionGranted &&
            capabilities.isGpsSettingEnabled
        if (
          confirmations.appTrackingEnabled &&
            confirmations.backgroundServiceEnabled &&
            ((capabilities.hasStepCounterSensor && capabilities.isActivityRecognitionGranted) ||
              allowLocationFgs)
        ) {
          Log.i(TAG, "Restoring StepTrackingService after $action")
          StepTrackingService.start(app, allowLocationFgs = allowLocationFgs)
        }
      } catch (e: Exception) {
        Log.w(TAG, "Unable to restore StepTrackingService on $action", e)
      } finally {
        pendingResult.finish()
      }
    }
  }

  companion object {
    private const val TAG = "StepTrackingBootReceiver"
  }
}
