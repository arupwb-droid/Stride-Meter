package com.example.service

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.StrideApplication
import com.example.domain.FitnessCalculator
import com.example.domain.OutdoorActivityType
import com.example.sensor.GpsMonitorOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Foreground service (FOREGROUND_SERVICE_TYPE_HEALTH | FOREGROUND_SERVICE_TYPE_LOCATION) that keeps
 * a power-efficient Sensor.TYPE_STEP_COUNTER listener and/or an automatic GPS velocity listener
 * active while the app is in the background.
 *
 * Strictly enforces Android 12+ background start limits, Android 14+ health/location foreground
 * service prerequisites, and Notification visibility requirements.
 */
class StepTrackingService : Service() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var sensorJob: Job? = null
  private var summaryJob: Job? = null
  private var gpsWatcherJob: Job? = null
  private var isLocationFgsActive = false

  override fun onCreate() {
    super.onCreate()
    createNotificationChannel()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val app = application as StrideApplication

    when (intent?.action) {
      ACTION_STOP -> {
        serviceScope.launch { app.preferencesRepository.setBackgroundServiceEnabled(false) }
        stopTracking()
        return START_NOT_STICKY
      }
      ACTION_FLUSH -> {
        app.stepSensorManager.flushActiveListeners()
        return START_STICKY
      }
    }

    val capabilities = app.stepSensorManager.inspectCapabilities()
    val (trackingEnabled, gpsOptIn) =
      kotlinx.coroutines.runBlocking {
        app.preferencesRepository.isAppTrackingEnabled() to
          app.preferencesRepository.isGpsOptInEnabled()
      }
    if (!trackingEnabled) {
      Log.i(TAG, "App tracking is disabled by user; stopping StepTrackingService")
      stopTracking()
      return START_NOT_STICKY
    }

    val canRunHealth = capabilities.hasStepCounterSensor && capabilities.isActivityRecognitionGranted
    val requestedLocationExtra =
      if (intent != null && intent.hasExtra(EXTRA_ALLOW_LOCATION_FGS)) {
        intent.getBooleanExtra(EXTRA_ALLOW_LOCATION_FGS, false)
      } else {
        true
      }
    val allowLocationFgs =
      requestedLocationExtra &&
        gpsOptIn &&
        capabilities.isLocationPermissionGranted &&
        capabilities.isGpsSettingEnabled

    if (!canRunHealth && !allowLocationFgs) {
      Log.w(TAG, "Neither health sensor tracking nor location GPS tracking is available")
      _lastError.value =
        if (!capabilities.hasStepCounterSensor) {
          "No step sensor available; grant Location & turn on GPS for automatic outdoor tracking."
        } else {
          "Physical Activity permission is required for background step tracking."
        }
      stopTracking()
      return START_NOT_STICKY
    }

    val promoResult =
      promoteToForeground(
        notification =
          buildNotification(
            steps = null,
            distanceText = null,
            detectedOutdoorType = null,
            gpsListenerActive = allowLocationFgs,
          ),
        includeHealth = canRunHealth,
        includeLocation = allowLocationFgs,
      )
    if (!promoResult.started) {
      stopSelf()
      return START_NOT_STICKY
    }

    isLocationFgsActive = promoResult.locationActive
    _isLocationFgsRunning.value = promoResult.locationActive
    _lastError.value = null
    _isRunning.value = true
    if (promoResult.healthActive) {
      startSensorCollection(app)
    } else {
      sensorJob?.cancel()
      sensorJob = null
    }

    if (promoResult.locationActive) {
      startAutoGpsMonitoring(app)
      watchSystemGpsProvider(app)
    } else {
      gpsWatcherJob?.cancel()
      gpsWatcherJob = null
      app.locationWalkTracker.stopMonitoring(GpsMonitorOwner.BACKGROUND_SERVICE)
      app.fitnessRepository.setAutoDetectedOutdoorType(null)
    }
    observeTodaySummaryForNotification(app)
    return START_STICKY
  }

  private data class ForegroundPromoResult(
    val started: Boolean,
    val healthActive: Boolean,
    val locationActive: Boolean,
  )

  private fun promoteToForeground(
    notification: Notification,
    includeHealth: Boolean,
    includeLocation: Boolean,
  ): ForegroundPromoResult {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      return try {
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, 0)
        ForegroundPromoResult(
          started = true,
          healthActive = includeHealth,
          locationActive = includeLocation,
        )
      } catch (e: Exception) {
        handleForegroundStartException(e)
        ForegroundPromoResult(started = false, healthActive = false, locationActive = false)
      }
    }

    if (includeHealth && includeLocation) {
      val combinedType =
        ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
      val combinedAttempt =
        runCatching {
          ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, combinedType)
        }
      if (combinedAttempt.isSuccess) {
        return ForegroundPromoResult(started = true, healthActive = true, locationActive = true)
      }
      Log.w(
        TAG,
        "Unable to include location FGS type; falling back to health-only FGS",
        combinedAttempt.exceptionOrNull(),
      )
    }

    if (includeHealth) {
      return try {
        ServiceCompat.startForeground(
          this,
          NOTIFICATION_ID,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH,
        )
        ForegroundPromoResult(started = true, healthActive = true, locationActive = false)
      } catch (e: Exception) {
        handleForegroundStartException(e)
        ForegroundPromoResult(started = false, healthActive = false, locationActive = false)
      }
    }

    // Location-only FGS (e.g., devices without step counter sensor)
    return try {
      ServiceCompat.startForeground(
        this,
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
      )
      ForegroundPromoResult(started = true, healthActive = false, locationActive = true)
    } catch (e: Exception) {
      handleForegroundStartException(e)
      ForegroundPromoResult(started = false, healthActive = false, locationActive = false)
    }
  }

  private fun handleForegroundStartException(e: Exception) {
    when {
      e is SecurityException -> {
        Log.e(TAG, "SecurityException starting foreground tracking service", e)
        _lastError.value = "Missing required permission to run background tracking service."
      }
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        e is ForegroundServiceStartNotAllowedException -> {
        Log.w(TAG, "Foreground service start blocked by Android background execution limits", e)
        _lastError.value =
          "Android blocked background service start. Open StrideMeter to resume tracking."
      }
      else -> {
        Log.e(TAG, "Failed to promote StepTrackingService to foreground", e)
        _lastError.value = "Unable to start background tracking service."
      }
    }
  }

  private fun startAutoGpsMonitoring(app: StrideApplication) {
    serviceScope.launch {
      app.locationWalkTracker.setManualOutdoorType(
        app.preferencesRepository.getActiveOutdoorType()?.let { OutdoorActivityType.WALK }
      )
    }
    app.locationWalkTracker.startMonitoring(
      owner = GpsMonitorOwner.BACKGROUND_SERVICE,
      onOutdoorDetected = { detectedType, metersDelta ->
        app.fitnessRepository.setAutoDetectedVehicle(false)
        app.fitnessRepository.setAutoDetectedOutdoorType(detectedType)
        if (metersDelta > 0.0) {
          serviceScope.launch {
            app.fitnessRepository.addGpsWalkDistance(metersDelta, activityType = OutdoorActivityType.WALK)
          }
        }
      },
      onVehicleDetected = { mode, metersDelta, speedMps ->
        app.fitnessRepository.setAutoDetectedVehicle(true)
        if (metersDelta > 0.0) {
          serviceScope.launch {
            app.fitnessRepository.recordOutdoorVehicleDistance(metersDelta, speedMps, mode)
          }
        }
      },
      onStationary = {
        app.fitnessRepository.setAutoDetectedOutdoorType(null)
        app.fitnessRepository.setAutoDetectedVehicle(false)
      },
      onWalkPointsRecorded = { points ->
        serviceScope.launch {
          app.fitnessRepository.recordOutdoorWalkPoints(points)
        }
      },
      onLapPointsRecorded = { mode, points, speedMps, isMovement ->
        serviceScope.launch {
          app.fitnessRepository.recordOutdoorLapPoints(points, mode, speedMps, isMovement)
        }
      },
      onCoordinateChanged = { lat, lng ->
        app.fitnessRepository.updateLatestKnownCoordinate(lat, lng)
      },
    )
  }

  private fun watchSystemGpsProvider(app: StrideApplication) {
    if (gpsWatcherJob?.isActive == true) return
    gpsWatcherJob =
      serviceScope.launch {
        app.locationWalkTracker.observeGpsProviderEnabled().collectLatest { gpsEnabled ->
          if (!isLocationFgsActive) return@collectLatest
          if (gpsEnabled && app.locationWalkTracker.hasLocationPermission()) {
            startAutoGpsMonitoring(app)
          } else {
            app.locationWalkTracker.stopMonitoring(GpsMonitorOwner.BACKGROUND_SERVICE)
            app.fitnessRepository.setAutoDetectedOutdoorType(null)
            app.fitnessRepository.setAutoDetectedVehicle(false)
          }
        }
      }
  }

  private fun startSensorCollection(app: StrideApplication) {
    if (sensorJob?.isActive == true) return
    sensorJob =
      serviceScope.launch {
        // Use SENSOR_DELAY_NORMAL + 5s max batching latency for power-efficient background counting
        app.stepSensorManager
          .observeStepCounter(
            samplingPeriodUs = SensorManager.SENSOR_DELAY_NORMAL,
            maxReportLatencyUs = BACKGROUND_BATCH_LATENCY_US,
          )
          .collectLatest { sensorTotal ->
            app.fitnessRepository.recordSensorSteps(sensorTotal)
          }
      }
  }

  private fun observeTodaySummaryForNotification(app: StrideApplication) {
    if (summaryJob?.isActive == true) return
    summaryJob =
      serviceScope.launch {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        combine(app.fitnessRepository.observeTodaySummary(), app.locationWalkTracker.state) {
            summary,
            gpsState ->
            summary to gpsState
          }
          .collectLatest { (summary, gpsState) ->
            val profile = app.preferencesRepository.profileFlow.first()
            val distanceText =
              FitnessCalculator.formatDistance(summary.distanceMeters, profile.unitSystem)
            nm.notify(
              NOTIFICATION_ID,
              buildNotification(
                steps = summary.steps,
                distanceText = distanceText,
                detectedOutdoorType = gpsState.detectedActivity,
                gpsListenerActive = isLocationFgsActive && gpsState.isTracking,
              ),
            )
          }
      }
  }

  private fun stopTracking() {
    sensorJob?.cancel()
    summaryJob?.cancel()
    gpsWatcherJob?.cancel()
    if (isLocationFgsActive) {
      val app = application as? StrideApplication
      app?.locationWalkTracker?.stopMonitoring(GpsMonitorOwner.BACKGROUND_SERVICE)
      app?.fitnessRepository?.setAutoDetectedOutdoorType(null)
      app?.fitnessRepository?.setAutoDetectedVehicle(false)
    }
    isLocationFgsActive = false
    _isLocationFgsRunning.value = false
    _isRunning.value = false
    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onDestroy() {
    sensorJob?.cancel()
    summaryJob?.cancel()
    gpsWatcherJob?.cancel()
    if (isLocationFgsActive) {
      val app = application as? StrideApplication
      app?.locationWalkTracker?.stopMonitoring(GpsMonitorOwner.BACKGROUND_SERVICE)
      app?.fitnessRepository?.setAutoDetectedOutdoorType(null)
      app?.fitnessRepository?.setAutoDetectedVehicle(false)
    }
    isLocationFgsActive = false
    _isLocationFgsRunning.value = false
    _isRunning.value = false
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel =
        NotificationChannel(
            CHANNEL_ID,
            getString(R.string.tracking_channel_name),
            NotificationManager.IMPORTANCE_LOW,
          )
          .apply {
            description = getString(R.string.tracking_channel_description)
            setShowBadge(false)
          }
      val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      nm.createNotificationChannel(channel)
    }
  }

  private fun buildNotification(
    steps: Long?,
    distanceText: String?,
    detectedOutdoorType: OutdoorActivityType? = null,
    gpsListenerActive: Boolean = false,
  ): Notification {
    val openAppIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val pauseIntent =
      PendingIntent.getService(
        this,
        1,
        Intent(this, StepTrackingService::class.java).apply { action = ACTION_STOP },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val syncIntent =
      PendingIntent.getService(
        this,
        2,
        Intent(this, StepTrackingService::class.java).apply { action = ACTION_FLUSH },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val prefix =
      when {
        detectedOutdoorType != null -> "Auto ${detectedOutdoorType.label} • "
        gpsListenerActive -> "Auto GPS standby • "
        else -> ""
      }

    val contentText =
      if (steps != null && distanceText != null) {
        "${prefix}Today: %,d steps • %s (est.)".format(steps, distanceText)
      } else if (gpsListenerActive) {
        "Background GPS & step listener active (local only)"
      } else {
        "Step sensor active in background (local only)"
      }

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_stride)
      .setContentTitle(getString(R.string.app_name))
      .setContentText(contentText)
      .setContentIntent(openAppIntent)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
      .addAction(0, "Sync", syncIntent)
      .addAction(0, "Pause", pauseIntent)
      .build()
  }

  companion object {
    private const val TAG = "StepTrackingService"
    private const val CHANNEL_ID = "stride_step_tracking"
    private const val NOTIFICATION_ID = 1001
    private const val BACKGROUND_BATCH_LATENCY_US = 5_000_000 // 5 seconds FIFO batching

    const val ACTION_START = "com.example.action.START_TRACKING"
    const val ACTION_STOP = "com.example.action.STOP_TRACKING"
    const val ACTION_FLUSH = "com.example.action.FLUSH_STEPS"
    const val EXTRA_ALLOW_LOCATION_FGS = "extra_allow_location_fgs"

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _isLocationFgsRunning = MutableStateFlow(false)
    val isLocationFgsRunning: StateFlow<Boolean> = _isLocationFgsRunning.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    fun createStartIntent(context: Context, allowLocationFgs: Boolean = false): Intent =
      Intent(context, StepTrackingService::class.java).apply {
        action = ACTION_START
        putExtra(EXTRA_ALLOW_LOCATION_FGS, allowLocationFgs)
      }

    fun start(context: Context, allowLocationFgs: Boolean = false): Boolean {
      return try {
        ContextCompat.startForegroundService(
          context,
          createStartIntent(context, allowLocationFgs),
        )
        true
      } catch (e: Exception) {
        if (
          Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            e is ForegroundServiceStartNotAllowedException
        ) {
          Log.w(TAG, "Cannot start foreground service from background", e)
          _lastError.value =
            "Android prevented starting the service in the background. Open StrideMeter to start it."
        } else {
          Log.e(TAG, "Error starting StepTrackingService", e)
          _lastError.value = "Failed to start background step service."
        }
        false
      }
    }

    fun requestFlush(context: Context) {
      if (!_isRunning.value) return
      val intent = Intent(context, StepTrackingService::class.java).apply { action = ACTION_FLUSH }
      runCatching { context.startService(intent) }
    }

    fun stop(context: Context) {
      _isRunning.value = false
      _isLocationFgsRunning.value = false
      context.stopService(Intent(context, StepTrackingService::class.java))
    }
  }
}
