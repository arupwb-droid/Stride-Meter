package com.example.sensor

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.domain.LocationSample
import com.example.domain.MovementTrackingStage
import com.example.domain.OutdoorActivityType
import com.example.domain.OutdoorMovementDetector
import com.example.domain.OutdoorMovementMode
import com.example.domain.RoutePoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class GpsMonitorOwner {
  FOREGROUND_UI,
  BACKGROUND_SERVICE,
}

data class GpsWalkState(
  val isTracking: Boolean = false,
  val isGpsProviderEnabled: Boolean = false,
  val stage: MovementTrackingStage = MovementTrackingStage.IDLE,
  val detectedActivity: OutdoorActivityType? = null,
  val movementMode: OutdoorMovementMode? = null,
  val currentSpeedMps: Double = 0.0,
  val sessionDistanceMeters: Double = 0.0,
  val lastAccuracyMeters: Float? = null,
  val statusMessage: String = "Idle",
  val currentLatitude: Double? = null,
  val currentLongitude: Double? = null,
  val routePoints: List<RoutePoint> = emptyList(),
)

/**
 * Monitors device GPS when Location permission is granted and the phone's GPS setting is ON,
 * automatically distinguishing Outdoor Walk vs Vehicle movement from velocity and GPS signal
 * quality without requiring manual button clicks. Also exposes current coordinates & path points
 * for the Outdoor Map and Google Maps Grounding.
 */
class LocationWalkTracker(private val context: Context) {
  private val locationManager: LocationManager? =
    context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

  private val detector = OutdoorMovementDetector()
  private val trackerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var watchdogJob: Job? = null

  private val _state = MutableStateFlow(GpsWalkState(isGpsProviderEnabled = isGpsProviderEnabled()))
  val state: StateFlow<GpsWalkState> = _state.asStateFlow()

  private var activeOwner: GpsMonitorOwner? = null
  private var onOutdoorMovement: ((OutdoorActivityType, Double) -> Unit)? = null
  private var onVehicleMovement: ((OutdoorMovementMode, Double, Double) -> Unit)? = null
  private var onStationaryOrIndoor: (() -> Unit)? = null
  private var onWalkPointsCallback: ((List<RoutePoint>) -> Unit)? = null
  private var onLapPointsCallback: ((OutdoorMovementMode, List<RoutePoint>, Double, Boolean) -> Unit)? = null
  private var onCoordinateUpdated: ((Double, Double) -> Unit)? = null
  @Volatile private var manualOutdoorType: OutdoorActivityType? = null
  private val isManualWalkActive: Boolean
    get() = manualOutdoorType != null
  @Volatile private var lastGpsCallbackMs: Long = 0L
  @Volatile private var lastAnyLocationCallbackMs: Long = 0L
  @Volatile private var monitoringStartedMs: Long = 0L
  @Volatile private var lastReRegisterMs: Long = 0L
  private var lastEmittedLapPoint: RoutePoint? = null
  private var lastEmittedLapMode: OutdoorMovementMode? = null

  fun setManualOutdoorType(type: OutdoorActivityType?) {
    manualOutdoorType = type?.let { OutdoorActivityType.WALK }
    if (manualOutdoorType != null && _state.value.isTracking && _state.value.movementMode == null) {
      _state.value =
        _state.value.copy(
          statusMessage = "Manual Walk active • Recording GPS route points"
        )
    }
  }

  fun setManualWalkActive(active: Boolean) {
    setManualOutdoorType(if (active) OutdoorActivityType.WALK else null)
  }

  private val listener =
    object : LocationListener {
      override fun onLocationChanged(location: Location) {
        handleLocation(location, isPrimaryGps = true)
      }

      @Deprecated("Deprecated in Java")
      override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

      override fun onProviderEnabled(provider: String) {
        if (isGpsProviderEnabled()) {
          _state.value =
            _state.value.copy(
              isGpsProviderEnabled = true,
              statusMessage = "Phone GPS enabled • Monitoring outdoor velocity",
            )
        }
      }

      override fun onProviderDisabled(provider: String) {
        if (!isGpsProviderEnabled()) {
          detector.reset()
          onStationaryOrIndoor?.invoke()
          _state.value =
            _state.value.copy(
              isGpsProviderEnabled = false,
              stage = MovementTrackingStage.IDLE,
              detectedActivity = null,
              movementMode = null,
              currentSpeedMps = 0.0,
              statusMessage = "Phone GPS is off in device settings",
            )
        }
      }
    }

  private val secondaryListener =
    object : LocationListener {
      override fun onLocationChanged(location: Location) {
        val nowMs = System.currentTimeMillis()
        if ((nowMs - lastGpsCallbackMs) <= PRIMARY_GPS_FRESH_WINDOW_MS) {
          return
        }
        handleLocation(location, isPrimaryGps = false)
      }

      @Deprecated("Deprecated in Java")
      override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

      override fun onProviderEnabled(provider: String) = Unit

      override fun onProviderDisabled(provider: String) = Unit
    }

  private fun handleLocation(location: Location, isPrimaryGps: Boolean) {
    val nowMs = System.currentTimeMillis()
    val hasValidAccuracy =
      !location.hasAccuracy() || location.accuracy <= MAX_ROUTE_ACCURACY_METERS
    if (isPrimaryGps && hasValidAccuracy) {
      lastGpsCallbackMs = nowMs
    }
    if (hasValidAccuracy) {
      lastAnyLocationCallbackMs = nowMs
    }
    val sample =
      LocationSample(
        latitude = location.latitude,
        longitude = location.longitude,
        accuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
        reportedSpeedMps = if (location.hasSpeed()) location.speed else null,
        timestampMs = nowMs,
      )
    val result = detector.onSample(sample)
    val currentState = _state.value
    val isVehicleDetected = result.movementMode?.isVehicle == true
    val newDistanceTotal =
      currentState.sessionDistanceMeters +
        if (result.movementMode == OutdoorMovementMode.WALK) result.acceptedDistanceMeters else 0.0
    val shouldRecordWalkPoints =
      result.movementMode == OutdoorMovementMode.WALK ||
        (isManualWalkActive &&
          !isVehicleDetected &&
          result.effectiveSpeedMps < OutdoorMovementDetector.MAX_WALK_SPEED_MPS &&
          hasValidAccuracy)

    val candidatePoints: List<RoutePoint> =
      if (!shouldRecordWalkPoints) {
        emptyList()
      } else if (result.confirmedWalkTrail.isNotEmpty()) {
        result.confirmedWalkTrail
          .filter { it.accuracyMeters == null || it.accuracyMeters <= MAX_ROUTE_ACCURACY_METERS }
          .map { RoutePoint(it.latitude, it.longitude, it.timestampMs) }
      } else if (hasValidAccuracy) {
        listOf(RoutePoint(location.latitude, location.longitude, nowMs))
      } else {
        emptyList()
      }

    var updatedRoutePoints = currentState.routePoints
    val acceptedNewPoints = mutableListOf<RoutePoint>()
    for (pt in candidatePoints) {
      val next = appendRoutePointIfNeeded(updatedRoutePoints, pt)
      if (next !== updatedRoutePoints) {
        updatedRoutePoints = next
        acceptedNewPoints.add(pt)
      }
    }

    val statusText =
      if (isManualWalkActive && result.movementMode == null) {
        val accText = sample.accuracyMeters?.toInt()?.let { "${it}m" } ?: "GPS"
        "Manual Walk active • Recording route ($accText)"
      } else {
        result.statusMessage
      }

    onCoordinateUpdated?.invoke(location.latitude, location.longitude)

    _state.value =
      currentState.copy(
        isGpsProviderEnabled = true,
        stage = result.stage,
        detectedActivity = result.activeType,
        movementMode = result.movementMode,
        currentSpeedMps = result.effectiveSpeedMps,
        sessionDistanceMeters = newDistanceTotal,
        lastAccuracyMeters = sample.accuracyMeters,
        statusMessage = statusText,
        currentLatitude = location.latitude,
        currentLongitude = location.longitude,
        routePoints = updatedRoutePoints,
      )

    when (val mode = result.movementMode) {
      OutdoorMovementMode.WALK ->
        onOutdoorMovement?.invoke(OutdoorActivityType.WALK, result.acceptedDistanceMeters)
      OutdoorMovementMode.RICKSHAW,
      OutdoorMovementMode.CAR -> {
        onVehicleMovement?.invoke(mode, result.acceptedDistanceMeters, result.effectiveSpeedMps)
      }
      null -> onStationaryOrIndoor?.invoke()
    }
    if (acceptedNewPoints.isNotEmpty()) {
      onWalkPointsCallback?.invoke(acceptedNewPoints)
    } else if (shouldRecordWalkPoints && candidatePoints.isNotEmpty() && currentState.routePoints.isEmpty()) {
      onWalkPointsCallback?.invoke(candidatePoints)
    }

    // Emit lap points for Walk, Rickshaw, and Car movement; reset point dedup when mode changes
    val shouldRecordLap = (result.movementMode != null || isManualWalkActive) && hasValidAccuracy
    if (shouldRecordLap) {
      val lapMode = result.movementMode ?: OutdoorMovementMode.WALK
      if (lastEmittedLapMode != null && lastEmittedLapMode != lapMode) {
        lastEmittedLapPoint = null
      }
      val lapCandidates =
        if (result.confirmedLapTrail.isNotEmpty()) {
          result.confirmedLapTrail
            .filter { it.accuracyMeters == null || it.accuracyMeters <= MAX_ROUTE_ACCURACY_METERS }
            .map { RoutePoint(it.latitude, it.longitude, it.timestampMs) }
        } else {
          listOf(RoutePoint(location.latitude, location.longitude, nowMs))
        }
      val newLapPoints = mutableListOf<RoutePoint>()
      for (pt in lapCandidates) {
        val prev = lastEmittedLapPoint
        val movedEnough =
          if (prev == null) {
            true
          } else {
            val d = FloatArray(1)
            Location.distanceBetween(prev.latitude, prev.longitude, pt.latitude, pt.longitude, d)
            d[0] >= MIN_ROUTE_STEP_METERS
          }
        if (movedEnough) {
          lastEmittedLapPoint = pt
          newLapPoints.add(pt)
        }
      }
      val hasRealMovement =
        result.acceptedDistanceMeters > 0.0 ||
          (isManualWalkActive &&
            newLapPoints.isNotEmpty() &&
            result.effectiveSpeedMps >= OutdoorMovementDetector.MIN_OUTDOOR_SPEED_MPS)
      if (newLapPoints.isNotEmpty() && hasRealMovement) {
        lastEmittedLapMode = lapMode
        onLapPointsCallback?.invoke(lapMode, newLapPoints, result.effectiveSpeedMps, true)
      }
    }
  }

  private fun appendRoutePointIfNeeded(
    existing: List<RoutePoint>,
    candidate: RoutePoint,
  ): List<RoutePoint> {
    val last = existing.lastOrNull()
    if (last != null) {
      val results = FloatArray(1)
      Location.distanceBetween(
        last.latitude,
        last.longitude,
        candidate.latitude,
        candidate.longitude,
        results,
      )
      if (results[0] < MIN_ROUTE_STEP_METERS) {
        return existing
      }
    }
    val appended = existing + candidate
    return if (appended.size > MAX_ROUTE_POINTS) {
      appended.takeLast(MAX_ROUTE_POINTS)
    } else {
      appended
    }
  }

  fun hasLocationPermission(): Boolean {
    val fine =
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val coarse =
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    return fine || coarse
  }

  fun isGpsProviderEnabled(): Boolean {
    val manager = locationManager ?: return false
    if (!LocationManagerCompat.isLocationEnabled(manager)) return false
    val gpsOn = runCatching { manager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
    val fusedOn =
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        runCatching { manager.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false)
    val networkOn =
      runCatching { manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)
    return gpsOn || fusedOn || networkOn
  }

  @SuppressLint("MissingPermission")
  private fun getBestLastKnownLocation(): Location? {
    if (!hasLocationPermission()) return null
    val manager = locationManager ?: return null
    val gpsLoc = runCatching { manager.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull()
    val fusedLoc =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        runCatching { manager.getLastKnownLocation(LocationManager.FUSED_PROVIDER) }.getOrNull()
      } else null
    val netLoc =
      runCatching { manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull()
    return listOfNotNull(gpsLoc, fusedLoc, netLoc).maxByOrNull { it.time }
  }

  @SuppressLint("MissingPermission")
  fun refreshLastKnownCoordinates(): Pair<Double, Double>? {
    if (!hasLocationPermission()) return null
    val currentLat = _state.value.currentLatitude
    val currentLng = _state.value.currentLongitude
    if (currentLat != null && currentLng != null) {
      return currentLat to currentLng
    }
    val best = getBestLastKnownLocation() ?: return null
    _state.value =
      _state.value.copy(
        currentLatitude = best.latitude,
        currentLongitude = best.longitude,
      )
    return best.latitude to best.longitude
  }

  /**
   * Immediately captures a live or fresh GPS fix as an outdoor walk point (e.g., when starting
   * a manual Outdoor Walk or opening Walk Route Map during an active walk).
   */
  @SuppressLint("MissingPermission")
  fun captureCurrentFixForWalk(onFixCaptured: (RoutePoint) -> Unit) {
    if (!hasLocationPermission() || !isGpsProviderEnabled()) return
    val manager = locationManager ?: return

    val nowMs = System.currentTimeMillis()
    val best = getBestLastKnownLocation()
    if (
      best != null &&
        (nowMs - best.time) <= LAST_KNOWN_FRESHNESS_MS &&
        (!best.hasAccuracy() || best.accuracy <= MAX_CAPTURE_ACCURACY_METERS)
    ) {
      val point = RoutePoint(best.latitude, best.longitude, nowMs)
      val nextRoute = appendRoutePointIfNeeded(_state.value.routePoints, point)
      _state.value =
        _state.value.copy(
          isGpsProviderEnabled = true,
          currentLatitude = point.latitude,
          currentLongitude = point.longitude,
          lastAccuracyMeters = if (best.hasAccuracy()) best.accuracy else _state.value.lastAccuracyMeters,
          routePoints = nextRoute,
        )
      onFixCaptured(point)
    }

    val provider =
      when {
        runCatching { manager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ->
          LocationManager.GPS_PROVIDER
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
          runCatching { manager.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false) ->
          LocationManager.FUSED_PROVIDER
        else -> LocationManager.NETWORK_PROVIDER
      }

    runCatching {
      LocationManagerCompat.getCurrentLocation(
        manager,
        provider,
        null as android.os.CancellationSignal?,
        ContextCompat.getMainExecutor(context),
      ) { location ->
        if (location != null &&
          (!location.hasAccuracy() || location.accuracy <= MAX_CAPTURE_ACCURACY_METERS)
        ) {
          val captureTime = System.currentTimeMillis()
          val point = RoutePoint(location.latitude, location.longitude, captureTime)
          val nextRoute = appendRoutePointIfNeeded(_state.value.routePoints, point)
          _state.value =
            _state.value.copy(
              isGpsProviderEnabled = true,
              currentLatitude = point.latitude,
              currentLongitude = point.longitude,
              lastAccuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
              routePoints = nextRoute,
            )
          onFixCaptured(point)
        }
      }
    }
  }

  fun clearRoutePoints() {
    _state.value = _state.value.copy(routePoints = emptyList())
  }

  /**
   * Streams changes to the phone's system GPS/Location setting so foreground and background
   * listeners can automatically activate or pause when the user toggles GPS in Quick Settings.
   */
  fun observeGpsProviderEnabled(): Flow<Boolean> =
    callbackFlow {
        trySend(isGpsProviderEnabled())
        val receiver =
          object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
              trySend(isGpsProviderEnabled())
            }
          }
        val filter =
          IntentFilter().apply {
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
              addAction(LocationManager.MODE_CHANGED_ACTION)
            }
          }
        ContextCompat.registerReceiver(
          context,
          receiver,
          filter,
          ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        awaitClose { runCatching { context.unregisterReceiver(receiver) } }
      }
      .distinctUntilChanged()

  @SuppressLint("MissingPermission")
  fun startMonitoring(
    owner: GpsMonitorOwner = GpsMonitorOwner.FOREGROUND_UI,
    onOutdoorDetected: (OutdoorActivityType, Double) -> Unit,
    onVehicleDetected: ((OutdoorMovementMode, Double, Double) -> Unit)? = null,
    onStationary: () -> Unit,
    onWalkPointsRecorded: ((List<RoutePoint>) -> Unit)? = null,
    onLapPointsRecorded: ((OutdoorMovementMode, List<RoutePoint>, Double, Boolean) -> Unit)? = null,
    onCoordinateChanged: ((Double, Double) -> Unit)? = null,
  ): Boolean {
    if (
      _state.value.isTracking &&
        activeOwner == GpsMonitorOwner.BACKGROUND_SERVICE &&
        owner == GpsMonitorOwner.FOREGROUND_UI
    ) {
      return true
    }

    onOutdoorMovement = onOutdoorDetected
    onVehicleMovement = onVehicleDetected
    onStationaryOrIndoor = onStationary
    onWalkPointsCallback = onWalkPointsRecorded
    onLapPointsCallback = onLapPointsRecorded
    onCoordinateUpdated = onCoordinateChanged

    if (!hasLocationPermission()) {
      _state.value =
        _state.value.copy(
          isTracking = false,
          isGpsProviderEnabled = isGpsProviderEnabled(),
          statusMessage = "Location permission needed for automatic outdoor GPS",
        )
      return false
    }
    val manager = locationManager ?: return false
    if (!isGpsProviderEnabled()) {
      _state.value =
        _state.value.copy(
          isTracking = false,
          isGpsProviderEnabled = false,
          statusMessage = "Phone GPS is off — turn on Location to auto-detect outdoor walks",
        )
      return false
    }

    refreshLastKnownCoordinates()
    activeOwner = owner
    if (_state.value.isTracking) {
      return true
    }

    detector.reset()
    monitoringStartedMs = System.currentTimeMillis()
    lastAnyLocationCallbackMs = 0L
    lastGpsCallbackMs = 0L
    lastReRegisterMs = 0L
    registerLocationListeners(manager)

    startWatchdog()
    _state.value =
      _state.value.copy(
        isTracking = true,
        isGpsProviderEnabled = true,
        stage = MovementTrackingStage.IDLE,
        detectedActivity = null,
        currentSpeedMps = 0.0,
        statusMessage =
          if (isManualWalkActive) {
            "Manual Outdoor Walk active • Recording GPS route points"
          } else {
            "Auto GPS active • Monitoring outdoor velocity"
          },
      )
    return true
  }

  @SuppressLint("MissingPermission")
  private fun registerLocationListeners(manager: LocationManager) {
    runCatching { manager.removeUpdates(listener) }
    runCatching { manager.removeUpdates(secondaryListener) }

    val hasGps = runCatching { manager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
    if (hasGps) {
      runCatching {
        manager.requestLocationUpdates(
          LocationManager.GPS_PROVIDER,
          2000L,
          2.0f,
          listener,
          Looper.getMainLooper(),
        )
      }
    }

    val secondaryProvider =
      when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
          runCatching { manager.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false) ->
          LocationManager.FUSED_PROVIDER
        runCatching { manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
          LocationManager.NETWORK_PROVIDER
        else -> null
      }
    if (secondaryProvider != null) {
      runCatching {
        manager.requestLocationUpdates(
          secondaryProvider,
          3000L,
          3.0f,
          if (hasGps) secondaryListener else listener,
          Looper.getMainLooper(),
        )
      }
    }
  }

  private fun startWatchdog() {
    watchdogJob?.cancel()
    watchdogJob =
      trackerScope.launch {
        while (isActive) {
          delay(10_000L)
          val nowMs = System.currentTimeMillis()
          val lastActivity = maxOf(lastAnyLocationCallbackMs, monitoringStartedMs)
          if (
            _state.value.isTracking &&
              (nowMs - lastActivity) > STALE_LISTENER_REFRESH_MS &&
              (nowMs - lastReRegisterMs) >= STALE_LISTENER_COOLDOWN_MS &&
              isGpsProviderEnabled() &&
              hasLocationPermission()
          ) {
            locationManager?.let { mgr ->
              lastReRegisterMs = nowMs
              registerLocationListeners(mgr)
            }
          }

          val expiredResult = detector.checkTimeout(nowMs)
          if (expiredResult != null && expiredResult.movementMode == null) {
            onStationaryOrIndoor?.invoke()
            _state.value =
              _state.value.copy(
                stage = expiredResult.stage,
                detectedActivity = null,
                movementMode = null,
                currentSpeedMps = 0.0,
                statusMessage =
                  if (isManualWalkActive) {
                    "Manual Outdoor Walk active • Recording GPS route points"
                  } else {
                    expiredResult.statusMessage
                  },
              )
          }
        }
      }
  }

  fun stopMonitoring(owner: GpsMonitorOwner? = null) {
    if (owner != null && activeOwner != null && activeOwner != owner) {
      return
    }
    watchdogJob?.cancel()
    watchdogJob = null
    locationManager?.let { mgr ->
      runCatching { mgr.removeUpdates(listener) }
      runCatching { mgr.removeUpdates(secondaryListener) }
    }
    detector.reset()
    activeOwner = null
    onOutdoorMovement = null
    onVehicleMovement = null
    onStationaryOrIndoor = null
    onWalkPointsCallback = null
    onLapPointsCallback = null
    onCoordinateUpdated = null
    lastEmittedLapPoint = null
    lastEmittedLapMode = null
    _state.value =
      _state.value.copy(
        isTracking = false,
        isGpsProviderEnabled = isGpsProviderEnabled(),
        stage = MovementTrackingStage.IDLE,
        detectedActivity = null,
        movementMode = null,
        currentSpeedMps = 0.0,
        statusMessage = "Auto outdoor GPS paused",
      )
  }

  companion object {
    private const val MAX_ROUTE_POINTS = 500
    private const val MAX_ROUTE_ACCURACY_METERS = 65f
    private const val MAX_CAPTURE_ACCURACY_METERS = 80f
    private const val MIN_ROUTE_STEP_METERS = 5f
    private const val PRIMARY_GPS_FRESH_WINDOW_MS = 8_000L
    private const val LAST_KNOWN_FRESHNESS_MS = 300_000L
    private const val STALE_LISTENER_REFRESH_MS = 60_000L
    private const val STALE_LISTENER_COOLDOWN_MS = 120_000L
  }
}
