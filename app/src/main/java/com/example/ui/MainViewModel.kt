package com.example.ui

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.StrideApplication
import com.example.data.FitnessRepository
import com.example.data.SetupConfirmations
import com.example.data.UserPreferencesRepository
import com.example.domain.ActivityScope
import com.example.domain.DailyActivitySummary
import com.example.domain.DateUtil
import com.example.domain.FitnessGoals
import com.example.domain.OutdoorActivityType
import com.example.domain.OutdoorLapSummary
import com.example.domain.OutdoorMovementMode
import com.example.domain.RoutePoint
import com.example.domain.SetupActionType
import com.example.domain.SetupCheckItem
import com.example.domain.SetupStatus
import com.example.domain.SetupVerificationType
import com.example.domain.ThemeMode
import com.example.domain.UnitSystem
import com.example.domain.UserProfile
import com.example.sensor.DeviceSensorCapabilities
import com.example.sensor.GpsMonitorOwner
import com.example.sensor.GpsWalkState
import com.example.sensor.LocationWalkTracker
import com.example.sensor.StepSensorManager
import com.example.service.StepTrackingService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class TrendsPeriodMode(val label: String) {
  DAILY_7("Daily (7D)"),
  WEEKLY_4("Weekly (4W)"),
}

sealed interface WalkTestState {
  data object Idle : WalkTestState

  data class Running(
    val baselineSensorTotal: Long?,
    val detectedDelta: Long,
    val elapsedSeconds: Int,
  ) : WalkTestState

  data class Passed(val detectedDelta: Long) : WalkTestState

  data class CannotVerify(val reason: String) : WalkTestState
}

data class TrendsUiState(
  val mode: TrendsPeriodMode = TrendsPeriodMode.DAILY_7,
  val offsetPeriods: Int = 0,
  val rangeLabel: String = "",
  val dailyBars: List<DailyActivitySummary> = emptyList(),
  val weeklyBuckets: List<WeeklyTrendBucket> = emptyList(),
  val selectedIndex: Int = 0,
  val totalSteps: Long = 0L,
  val averageSteps: Long = 0L,
  val daysMeetingGoal: Int = 0,
  val totalDistanceMeters: Double = 0.0,
)

data class WeeklyTrendBucket(
  val label: String,
  val rangeLabel: String,
  val totalSteps: Long,
  val averageSteps: Long,
  val daysGoalMet: Int,
  val totalDistanceMeters: Double,
  val totalActiveMinutes: Int,
  val totalCaloriesKcal: Double?,
  val dailyGoalSteps: Int,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
  private val app = application as StrideApplication
  private val repository: FitnessRepository = app.fitnessRepository
  private val prefs: UserPreferencesRepository = app.preferencesRepository
  private val sensorManager: StepSensorManager = app.stepSensorManager
  private val locationTracker: LocationWalkTracker = app.locationWalkTracker

  private val _capabilities = MutableStateFlow(sensorManager.inspectCapabilities())
  val capabilities: StateFlow<DeviceSensorCapabilities> = _capabilities.asStateFlow()

  val profile: StateFlow<UserProfile> =
    prefs.profileFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = UserProfile(),
    )

  val goals: StateFlow<FitnessGoals> =
    prefs.goalsFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = FitnessGoals(),
    )

  val setupConfirmations: StateFlow<SetupConfirmations> =
    prefs.setupConfirmationsFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = SetupConfirmations(),
    )

  val storedDayCount: StateFlow<Int> =
    repository
      .observeStoredDayCount()
      .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = 0)

  private val _todayDate = MutableStateFlow(DateUtil.todayIso())

  @OptIn(ExperimentalCoroutinesApi::class)
  val todaySummary: StateFlow<DailyActivitySummary> =
    _todayDate
      .flatMapLatest { date -> repository.observeTodaySummary(date) }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue =
          DailyActivitySummary(
            date = DateUtil.todayIso(),
            steps = 0L,
            distanceMeters = 0.0,
            isPersonalizedStride = false,
            caloriesKcal = null,
            caloriesNote = "Add weight in Profile to estimate active calories",
            activeMinutes = 0,
            gpsDistanceMeters = 0.0,
            lastUpdatedEpochMs = null,
            goalSteps = 8000,
            goalActiveMinutes = 30,
          ),
      )

  val gpsWalkState: StateFlow<GpsWalkState> = locationTracker.state

  @OptIn(ExperimentalCoroutinesApi::class)
  val todayOutdoorWalkRoute: StateFlow<List<RoutePoint>> =
    _todayDate
      .flatMapLatest { date -> repository.observeTodayOutdoorWalkPoints(date) }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  @OptIn(ExperimentalCoroutinesApi::class)
  val todayOutdoorLaps: StateFlow<List<OutdoorLapSummary>> =
    _todayDate
      .flatMapLatest { date -> repository.observeTodayOutdoorLaps(date) }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  private val _walkTestState = MutableStateFlow<WalkTestState>(WalkTestState.Idle)
  val walkTestState: StateFlow<WalkTestState> = _walkTestState.asStateFlow()

  private val _trendsMode = MutableStateFlow(TrendsPeriodMode.DAILY_7)
  private val _trendsOffset = MutableStateFlow(0)
  private val _selectedTrendIndex = MutableStateFlow(6)

  @OptIn(ExperimentalCoroutinesApi::class)
  val trendsState: StateFlow<TrendsUiState> =
    combine(_trendsMode, _trendsOffset, _todayDate) { mode, offset, today ->
        Triple(mode, offset, today)
      }
      .flatMapLatest { (mode, offset, today) ->
        val daysCount = if (mode == TrendsPeriodMode.DAILY_7) 7 else 28
        val endIso = DateUtil.addDays(today, offset * daysCount)
        val startIso = DateUtil.addDays(endIso, -(daysCount - 1))
        combine(repository.observeRangeSummaries(startIso, endIso), _selectedTrendIndex, goals) {
          summaries,
          selectedIdx,
          currentGoals ->
          if (mode == TrendsPeriodMode.DAILY_7) {
            val clampedIdx = selectedIdx.coerceIn(0, (summaries.size - 1).coerceAtLeast(0))
            val total = summaries.sumOf { it.steps }
            val avg = if (summaries.isNotEmpty()) total / summaries.size else 0L
            val met = summaries.count { it.goalMet }
            val dist = summaries.sumOf { it.distanceMeters }
            TrendsUiState(
              mode = mode,
              offsetPeriods = offset,
              rangeLabel = "${DateUtil.formatMonthDay(startIso)} – ${DateUtil.formatMonthDay(endIso)}",
              dailyBars = summaries,
              weeklyBuckets = emptyList(),
              selectedIndex = clampedIdx,
              totalSteps = total,
              averageSteps = avg,
              daysMeetingGoal = met,
              totalDistanceMeters = dist,
            )
          } else {
            val buckets =
              summaries.chunked(7).mapIndexed { index, week ->
                val wStart = week.firstOrNull()?.date ?: startIso
                val wEnd = week.lastOrNull()?.date ?: endIso
                val wTotal = week.sumOf { it.steps }
                val wCaloriesList = week.mapNotNull { it.caloriesKcal }
                WeeklyTrendBucket(
                  label = "Wk ${index + 1}",
                  rangeLabel = "${DateUtil.formatMonthDay(wStart)} – ${DateUtil.formatMonthDay(wEnd)}",
                  totalSteps = wTotal,
                  averageSteps = if (week.isNotEmpty()) wTotal / week.size else 0L,
                  daysGoalMet = week.count { it.goalMet },
                  totalDistanceMeters = week.sumOf { it.distanceMeters },
                  totalActiveMinutes = week.sumOf { it.activeMinutes },
                  totalCaloriesKcal =
                    if (wCaloriesList.size == week.size && week.isNotEmpty()) wCaloriesList.sum()
                    else null,
                  dailyGoalSteps = currentGoals.dailySteps,
                )
              }
            val clampedIdx = selectedIdx.coerceIn(0, (buckets.size - 1).coerceAtLeast(0))
            val total = summaries.sumOf { it.steps }
            val avg = if (summaries.isNotEmpty()) total / summaries.size else 0L
            val met = summaries.count { it.goalMet }
            val dist = summaries.sumOf { it.distanceMeters }
            TrendsUiState(
              mode = mode,
              offsetPeriods = offset,
              rangeLabel = "${DateUtil.formatMonthDay(startIso)} – ${DateUtil.formatMonthDay(endIso)}",
              dailyBars = emptyList(),
              weeklyBuckets = buckets,
              selectedIndex = clampedIdx,
              totalSteps = total,
              averageSteps = avg,
              daysMeetingGoal = met,
              totalDistanceMeters = dist,
            )
          }
        }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TrendsUiState(),
      )

  val setupChecklist: StateFlow<List<SetupCheckItem>> =
    combine(_capabilities, setupConfirmations, _walkTestState) { caps, conf, walkTest ->
        buildSetupChecklist(caps, conf, walkTest)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  val isBackgroundServiceRunning: StateFlow<Boolean> = StepTrackingService.isRunning
  val backgroundServiceError: StateFlow<String?> = StepTrackingService.lastError

  private val _selectedActivityScope = MutableStateFlow(ActivityScope.OVERALL)
  val selectedActivityScope: StateFlow<ActivityScope> = _selectedActivityScope.asStateFlow()

  private val _selectedOutdoorType = MutableStateFlow(OutdoorActivityType.WALK)
  val selectedOutdoorType: StateFlow<OutdoorActivityType> = _selectedOutdoorType.asStateFlow()

  private val _statusBannerMessage = MutableStateFlow<String?>(null)
  val statusBannerMessage: StateFlow<String?> = _statusBannerMessage.asStateFlow()

  private var foregroundSensorJob: Job? = null
  private var walkTestTimerJob: Job? = null
  private var latestObservedSensorTotal: Long? = null

  init {
    viewModelScope.launch {
      prefs.setupConfirmationsFlow.collectLatest { conf ->
        if (conf.appTrackingEnabled) {
          startForegroundSensorIfReady(conf)
        } else {
          foregroundSensorJob?.cancel()
          foregroundSensorJob = null
        }
        locationTracker.setManualOutdoorType(
          if (conf.appTrackingEnabled) conf.activeOutdoorType else null
        )
        syncAutoOutdoorGpsMonitor(conf, _capabilities.value)
        ensureUserEnabledServiceRunning(conf)
      }
    }
    viewModelScope.launch {
      locationTracker.observeGpsProviderEnabled().collectLatest {
        refreshDeviceCapabilities()
      }
    }
    startDateRolloverWatcher()
  }

  private fun startDateRolloverWatcher() {
    viewModelScope.launch {
      while (true) {
        delay(30_000L)
        val current = DateUtil.todayIso()
        if (current != _todayDate.value) {
          _todayDate.value = current
        }
      }
    }
  }

  fun refreshDeviceCapabilities() {
    _todayDate.value = DateUtil.todayIso()
    val updated = sensorManager.inspectCapabilities()
    _capabilities.value = updated
    val conf = setupConfirmations.value
    startForegroundSensorIfReady(conf)
    syncAutoOutdoorGpsMonitor(conf, updated)
    sensorManager.flushActiveListeners()
    StepTrackingService.requestFlush(app)
    ensureUserEnabledServiceRunning(conf, updated)
  }

  fun flushStepSensorNow() {
    val flushedForeground = sensorManager.flushActiveListeners()
    StepTrackingService.requestFlush(app)
    _statusBannerMessage.value =
      if (flushedForeground || StepTrackingService.isRunning.value) {
        "Synced latest hardware step counts."
      } else {
        "Step sensor listener is not active yet."
      }
  }

  private fun ensureUserEnabledServiceRunning(
    conf: SetupConfirmations = setupConfirmations.value,
    caps: DeviceSensorCapabilities = _capabilities.value,
  ) {
    viewModelScope.launch {
      val autoGpsReady =
        conf.gpsOptInEnabled && caps.isLocationPermissionGranted && caps.isGpsSettingEnabled
      val canRunHealth = caps.hasStepCounterSensor && caps.isActivityRecognitionGranted
      val shouldAutoStartForGps =
        conf.appTrackingEnabled && !conf.backgroundServiceExplicitlyPaused && autoGpsReady
      val shouldRestoreUserService =
        conf.appTrackingEnabled && conf.backgroundServiceEnabled && (canRunHealth || autoGpsReady)

      val needsUpgradeToLocation =
        StepTrackingService.isRunning.value &&
          !StepTrackingService.isLocationFgsRunning.value &&
          autoGpsReady

      if ((shouldAutoStartForGps || shouldRestoreUserService) && (!StepTrackingService.isRunning.value || needsUpgradeToLocation)) {
        val started = StepTrackingService.start(app, allowLocationFgs = autoGpsReady)
        if (started && !conf.backgroundServiceEnabled) {
          prefs.setBackgroundServiceEnabled(enabled = true, explicitlyPaused = false)
        }
      }
    }
  }

  private fun startForegroundSensorIfReady(
    conf: SetupConfirmations = setupConfirmations.value,
  ) {
    val caps = _capabilities.value
    if (
      !conf.appTrackingEnabled ||
        !caps.hasStepCounterSensor ||
        !caps.isActivityRecognitionGranted
    ) {
      foregroundSensorJob?.cancel()
      foregroundSensorJob = null
      return
    }
    if (foregroundSensorJob?.isActive == true) return

    foregroundSensorJob =
      viewModelScope.launch {
        sensorManager.observeStepCounter(maxReportLatencyUs = 0).collectLatest { sensorTotal ->
          latestObservedSensorTotal = sensorTotal
          repository.recordSensorSteps(sensorTotal)
          updateWalkTestIfRunning(sensorTotal)
        }
      }
  }

  private fun syncAutoOutdoorGpsMonitor(
    conf: SetupConfirmations = setupConfirmations.value,
    caps: DeviceSensorCapabilities = _capabilities.value,
  ) {
    val manualType =
      if (conf.appTrackingEnabled && conf.activeOutdoorType != null) OutdoorActivityType.WALK else null
    locationTracker.setManualOutdoorType(manualType)

    val shouldMonitor =
      conf.appTrackingEnabled &&
        (conf.gpsOptInEnabled || manualType != null) &&
        caps.isLocationPermissionGranted &&
        caps.isGpsSettingEnabled

    if (shouldMonitor) {
      locationTracker.startMonitoring(
        owner = GpsMonitorOwner.FOREGROUND_UI,
        onOutdoorDetected = { detectedType, metersDelta ->
          repository.setAutoDetectedVehicle(false)
          repository.setAutoDetectedOutdoorType(detectedType)
          if (metersDelta > 0.0) {
            viewModelScope.launch {
              repository.addGpsWalkDistance(metersDelta, activityType = OutdoorActivityType.WALK)
            }
          }
        },
        onVehicleDetected = { mode, metersDelta, speedMps ->
          repository.setAutoDetectedVehicle(true)
          if (metersDelta > 0.0) {
            viewModelScope.launch {
              repository.recordOutdoorVehicleDistance(metersDelta, speedMps, mode)
            }
          }
        },
        onStationary = {
          repository.setAutoDetectedOutdoorType(null)
          repository.setAutoDetectedVehicle(false)
        },
        onWalkPointsRecorded = { points ->
          viewModelScope.launch {
            repository.recordOutdoorWalkPoints(points)
          }
        },
        onLapPointsRecorded = { mode, points, speedMps, isMovement ->
          viewModelScope.launch {
            repository.recordOutdoorLapPoints(points, mode, speedMps, isMovement)
          }
        },
        onCoordinateChanged = { lat, lng ->
          repository.updateLatestKnownCoordinate(lat, lng)
        },
      )
    } else {
      locationTracker.stopMonitoring(
        owner =
          if (!conf.appTrackingEnabled || (!conf.gpsOptInEnabled && manualType == null)) null
          else GpsMonitorOwner.FOREGROUND_UI,
      )
      repository.setAutoDetectedOutdoorType(null)
      repository.setAutoDetectedVehicle(false)
    }
  }

  private fun updateWalkTestIfRunning(sensorTotal: Long) {
    val current = _walkTestState.value
    if (current is WalkTestState.Running) {
      val baseline = current.baselineSensorTotal ?: sensorTotal
      val delta = (sensorTotal - baseline).coerceAtLeast(0L)
      if (delta >= 5L) {
        walkTestTimerJob?.cancel()
        _walkTestState.value = WalkTestState.Passed(delta)
        viewModelScope.launch { prefs.setWalkTestVerified(true) }
      } else {
        _walkTestState.value = current.copy(baselineSensorTotal = baseline, detectedDelta = delta)
      }
    }
  }

  fun startWalkTest() {
    val caps = sensorManager.inspectCapabilities()
    _capabilities.value = caps
    if (!caps.hasStepCounterSensor) {
      _walkTestState.value =
        WalkTestState.CannotVerify(
          "No hardware step counter sensor was detected on this device."
        )
      return
    }
    if (!caps.isActivityRecognitionGranted) {
      _walkTestState.value =
        WalkTestState.CannotVerify(
          "Physical Activity permission is required before running the walk test."
        )
      return
    }

    startForegroundSensorIfReady()
    walkTestTimerJob?.cancel()
    _walkTestState.value =
      WalkTestState.Running(
        baselineSensorTotal = latestObservedSensorTotal,
        detectedDelta = 0L,
        elapsedSeconds = 0,
      )
    walkTestTimerJob =
      viewModelScope.launch {
        var seconds = 0
        while (_walkTestState.value is WalkTestState.Running && seconds < 60) {
          delay(1000L)
          seconds++
          val running = _walkTestState.value as? WalkTestState.Running ?: break
          _walkTestState.value = running.copy(elapsedSeconds = seconds)
        }
      }
  }

  fun resetWalkTest() {
    walkTestTimerJob?.cancel()
    _walkTestState.value = WalkTestState.Idle
  }

  fun selectActivityScope(scope: ActivityScope) {
    _selectedActivityScope.value = scope
  }

  fun selectOutdoorActivityType(@Suppress("UNUSED_PARAMETER") type: OutdoorActivityType) {
    _selectedOutdoorType.value = OutdoorActivityType.WALK
    if (setupConfirmations.value.activeOutdoorType != null) {
      viewModelScope.launch { prefs.setActiveOutdoorType(OutdoorActivityType.WALK) }
    }
  }

  fun setAppTrackingEnabled(enabled: Boolean) {
    viewModelScope.launch {
      prefs.setAppTrackingEnabled(enabled)
      if (!enabled) {
        foregroundSensorJob?.cancel()
        foregroundSensorJob = null
        locationTracker.stopMonitoring()
        repository.setAutoDetectedOutdoorType(null)
        repository.setAutoDetectedVehicle(false)
        StepTrackingService.stop(app)
        _statusBannerMessage.value = "App tracking disabled. Your saved totals remain intact."
      } else {
        refreshDeviceCapabilities()
        val conf = setupConfirmations.value
        val caps = _capabilities.value
        if (conf.backgroundServiceEnabled) {
          val allowLocation =
            conf.gpsOptInEnabled && caps.isLocationPermissionGranted && caps.isGpsSettingEnabled
          StepTrackingService.start(app, allowLocationFgs = allowLocation)
        }
        _statusBannerMessage.value = "App tracking enabled."
      }
    }
  }

  fun startOutdoorSession(@Suppress("UNUSED_PARAMETER") type: OutdoorActivityType) {
    viewModelScope.launch {
      if (!prefs.isAppTrackingEnabled()) {
        _statusBannerMessage.value = "Enable app tracking first to record an outdoor walk."
        return@launch
      }
      val walkType = OutdoorActivityType.WALK
      _selectedOutdoorType.value = walkType
      prefs.setActiveOutdoorType(walkType)
      locationTracker.setManualOutdoorType(walkType)
      sensorManager.flushActiveListeners()
      StepTrackingService.requestFlush(app)
      val caps = sensorManager.inspectCapabilities()
      _capabilities.value = caps
      val updatedConf = setupConfirmations.value.copy(activeOutdoorType = walkType)
      syncAutoOutdoorGpsMonitor(updatedConf, caps)
      if (caps.isLocationPermissionGranted && caps.isGpsSettingEnabled) {
        locationTracker.captureCurrentFixForWalk { point ->
          viewModelScope.launch {
            repository.recordOutdoorLapPoints(
              listOf(point),
              movementMode = OutdoorMovementMode.WALK,
              isMovement = true,
            )
            repository.recordOutdoorWalkPoints(listOf(point))
          }
        }
      }
      _statusBannerMessage.value = "Outdoor Walk tracking started manually."
    }
  }

  fun stopOutdoorSession() {
    viewModelScope.launch {
      sensorManager.flushActiveListeners()
      StepTrackingService.requestFlush(app)
      locationTracker.setManualOutdoorType(null)
      prefs.setActiveOutdoorType(null)
      _statusBannerMessage.value =
        "Manual outdoor session stopped. Auto GPS continues if enabled."
    }
  }

  fun toggleBackgroundTracking(enable: Boolean) {
    val caps = sensorManager.inspectCapabilities()
    _capabilities.value = caps
    viewModelScope.launch {
      if (enable) {
        if (!prefs.isAppTrackingEnabled()) {
          _statusBannerMessage.value = "Enable app tracking on Home first."
          prefs.setBackgroundServiceEnabled(enabled = false, explicitlyPaused = true)
          return@launch
        }
        val autoGpsReady =
          setupConfirmations.value.gpsOptInEnabled &&
            caps.isLocationPermissionGranted &&
            caps.isGpsSettingEnabled
        val canRunHealth = caps.hasStepCounterSensor && caps.isActivityRecognitionGranted
        if (!canRunHealth && !autoGpsReady) {
          _statusBannerMessage.value =
            "Complete sensor/activity permission or enable Auto-Detect GPS in Setup first."
          prefs.setBackgroundServiceEnabled(enabled = false, explicitlyPaused = false)
          return@launch
        }
        val started = StepTrackingService.start(app, allowLocationFgs = autoGpsReady)
        if (started) {
          prefs.setBackgroundServiceEnabled(enabled = true, explicitlyPaused = false)
          _statusBannerMessage.value =
            if (autoGpsReady) {
              "Background step & auto-GPS listener started."
            } else {
              "Background step tracking service started."
            }
        } else {
          prefs.setBackgroundServiceEnabled(enabled = false, explicitlyPaused = false)
          _statusBannerMessage.value =
            StepTrackingService.lastError.value ?: "Unable to start background service."
        }
      } else {
        prefs.setBackgroundServiceEnabled(enabled = false, explicitlyPaused = true)
        StepTrackingService.stop(app)
        _statusBannerMessage.value =
          "Background listener paused. Auto-GPS still works while the app is open."
      }
    }
  }

  fun setGpsOptIn(enabled: Boolean) {
    viewModelScope.launch {
      prefs.setGpsOptInEnabled(enabled)
      val caps = sensorManager.inspectCapabilities()
      _capabilities.value = caps
      val updatedConf = setupConfirmations.value.copy(gpsOptInEnabled = enabled)
      syncAutoOutdoorGpsMonitor(updatedConf, caps)
      val allowLocation = enabled && caps.isLocationPermissionGranted && caps.isGpsSettingEnabled
      if (StepTrackingService.isRunning.value) {
        StepTrackingService.start(app, allowLocationFgs = allowLocation)
      } else if (allowLocation && updatedConf.appTrackingEnabled && !updatedConf.backgroundServiceExplicitlyPaused) {
        val started = StepTrackingService.start(app, allowLocationFgs = true)
        if (started) {
          prefs.setBackgroundServiceEnabled(enabled = true, explicitlyPaused = false)
        }
      }
      _statusBannerMessage.value =
        if (enabled) {
          "Auto-detect outdoor GPS enabled."
        } else {
          "Auto-detect outdoor GPS paused. Manual outdoor mode remains available."
        }
    }
  }

  fun addManualWalk(steps: Long, minutes: Int, outdoorType: OutdoorActivityType? = null) {
    val normalizedType = outdoorType?.let { OutdoorActivityType.WALK }
    viewModelScope.launch {
      repository.addManualWalk(steps, minutes, normalizedType)
      val label = normalizedType?.label ?: "Indoor"
      _statusBannerMessage.value = "Added $steps $label steps ($minutes min)."
    }
  }

  fun setTrendsMode(mode: TrendsPeriodMode) {
    _trendsMode.value = mode
    _trendsOffset.value = 0
    _selectedTrendIndex.value = if (mode == TrendsPeriodMode.DAILY_7) 6 else 3
  }

  fun shiftTrendsPeriod(delta: Int) {
    val next = (_trendsOffset.value + delta).coerceAtMost(0)
    _trendsOffset.value = next
  }

  fun selectTrendBar(index: Int) {
    _selectedTrendIndex.value = index
  }

  fun updateGoals(dailySteps: Int, dailyActiveMinutes: Int, weeklyActiveDays: Int) {
    viewModelScope.launch {
      prefs.updateGoals(
        FitnessGoals(
          dailySteps = dailySteps,
          dailyActiveMinutes = dailyActiveMinutes,
          weeklyActiveDays = weeklyActiveDays,
        )
      )
      _statusBannerMessage.value = "Goals updated."
    }
  }

  fun updateProfile(
    age: Int?,
    heightCm: Double?,
    weightKg: Double?,
    unitSystem: UnitSystem,
    themeMode: ThemeMode,
  ) {
    viewModelScope.launch {
      prefs.updateProfile(age, heightCm, weightKg, unitSystem, themeMode)
      _statusBannerMessage.value = "Profile saved locally on this device."
    }
  }

  fun updateUnitSystem(unitSystem: UnitSystem) {
    viewModelScope.launch { prefs.updateUnitSystem(unitSystem) }
  }

  fun updateThemeMode(themeMode: ThemeMode) {
    viewModelScope.launch { prefs.updateThemeMode(themeMode) }
  }

  fun confirmBatteryGuide(confirmed: Boolean) {
    viewModelScope.launch { prefs.setBatteryGuideConfirmed(confirmed) }
  }

  fun confirmOemGuide(confirmed: Boolean) {
    viewModelScope.launch { prefs.setOemGuideConfirmed(confirmed) }
  }

  fun deleteActivityHistory() {
    viewModelScope.launch {
      repository.deleteActivityHistoryOnly()
      prefs.setWalkTestVerified(false)
      _statusBannerMessage.value = "Activity history deleted."
    }
  }

  fun deleteAllDataAndReset() {
    viewModelScope.launch {
      locationTracker.stopMonitoring()
      repository.setAutoDetectedOutdoorType(null)
      StepTrackingService.stop(app)
      repository.deleteAllLocalData()
      _walkTestState.value = WalkTestState.Idle
      _statusBannerMessage.value = "All local activity and profile data deleted."
    }
  }

  suspend fun generateExportCsv(): String = repository.buildLocalExportCsv()

  fun clearBannerMessage() {
    _statusBannerMessage.value = null
  }

  fun refreshLastKnownCoordinates() {
    locationTracker.refreshLastKnownCoordinates()?.let { (lat, lng) ->
      repository.updateLatestKnownCoordinate(lat, lng)
    }
  }

  fun onMapScreenOpened() {
    refreshDeviceCapabilities()
    locationTracker.refreshLastKnownCoordinates()
    val conf = setupConfirmations.value
    val caps = _capabilities.value
    val walkActive =
      conf.activeOutdoorType == OutdoorActivityType.WALK ||
        gpsWalkState.value.detectedActivity == OutdoorActivityType.WALK
    val hasWalkStepsWithoutRoute =
      todaySummary.value.outdoorWalkSteps > 0L && todayOutdoorWalkRoute.value.isEmpty()
    if (
      conf.appTrackingEnabled &&
        (walkActive || hasWalkStepsWithoutRoute) &&
        caps.isLocationPermissionGranted &&
        caps.isGpsSettingEnabled
    ) {
      locationTracker.captureCurrentFixForWalk { point ->
        viewModelScope.launch { repository.recordOutdoorWalkPoints(listOf(point)) }
      }
    }
  }

  fun captureManualWalkPointNow() {
    val caps = sensorManager.inspectCapabilities()
    _capabilities.value = caps
    if (!setupConfirmations.value.appTrackingEnabled) {
      _statusBannerMessage.value = "Enable App Activity Tracking on Home first."
      return
    }
    if (!caps.isLocationPermissionGranted) {
      _statusBannerMessage.value = "Grant Location permission to capture outdoor walk GPS points."
      return
    }
    if (!caps.isGpsSettingEnabled) {
      _statusBannerMessage.value = "Turn on phone Location / GPS to record outdoor walk points."
      return
    }
    locationTracker.captureCurrentFixForWalk { point ->
      viewModelScope.launch {
        repository.recordOutdoorWalkPoints(listOf(point))
      }
    }
    _statusBannerMessage.value = "Capturing live GPS point for today's outdoor walk route..."
  }

  fun clearOutdoorRoutePoints() {
    locationTracker.clearRoutePoints()
    viewModelScope.launch {
      repository.clearTodayOutdoorWalkPoints(_todayDate.value)
    }
  }

  private fun buildSetupChecklist(
    caps: DeviceSensorCapabilities,
    conf: SetupConfirmations,
    walkTest: WalkTestState,
  ): List<SetupCheckItem> {
    val sensorStatus =
      if (caps.hasStepCounterSensor) SetupStatus.COMPLETE else SetupStatus.NEEDS_ATTENTION
    val sensorDetail =
      if (caps.hasStepCounterSensor) {
        "Verified: ${caps.sensorName ?: "Hardware Step Counter"} available (Android ${caps.androidRelease}, API ${caps.sdkInt})."
      } else {
        "Verified: No hardware step counter sensor found on ${caps.manufacturer} ${caps.model}. Manual walk logging or optional GPS walk distance remains available."
      }

    val activityStatus =
      if (caps.isActivityRecognitionGranted) SetupStatus.COMPLETE else SetupStatus.NEEDS_ATTENTION
    val activityDetail =
      when {
        !caps.requiresActivityRecognitionRuntimePermission ->
          "Automatically granted on Android ${caps.androidRelease} (API ${caps.sdkInt})."
        caps.isActivityRecognitionGranted ->
          "Verified: Physical Activity permission is granted."
        else ->
          "Required on Android 10+ (API 29+) so StrideMeter can read your hardware step counter sensor."
      }

    val batteryStatus =
      when {
        caps.isIgnoringBatteryOptimizations -> SetupStatus.COMPLETE
        conf.batteryGuideConfirmed -> SetupStatus.COMPLETE
        else -> SetupStatus.NEEDS_ATTENTION
      }
    val batteryDetail =
      when {
        caps.isIgnoringBatteryOptimizations ->
          "Verified: StrideMeter is exempt from standard Android battery optimization (Unrestricted)."
        conf.batteryGuideConfirmed ->
          "Marked checked by you. Standard battery optimization is active; background updates may batch during Doze."
        else ->
          "Standard battery optimization is active. Android Doze mode may delay background sensor updates unless you choose Unrestricted in App battery settings."
      }

    val oemStatus =
      if (conf.oemGuideConfirmed) SetupStatus.COMPLETE else SetupStatus.NOT_STARTED
    val oemHint = buildManufacturerPowerHint(caps.manufacturer)

    val notifStatus =
      if (!conf.backgroundServiceEnabled && !caps.isNotificationPermissionGranted && caps.requiresNotificationRuntimePermission) {
        SetupStatus.NOT_STARTED
      } else if (caps.isNotificationPermissionGranted) {
        SetupStatus.COMPLETE
      } else {
        SetupStatus.NEEDS_ATTENTION
      }

    val locationStatus =
      when {
        caps.isLocationPermissionGranted && caps.isGpsSettingEnabled -> SetupStatus.COMPLETE
        caps.isLocationPermissionGranted && !caps.isGpsSettingEnabled -> SetupStatus.NEEDS_ATTENTION
        else -> SetupStatus.NOT_STARTED
      }

    val walkStatus =
      when {
        walkTest is WalkTestState.Passed || conf.walkTestVerified -> SetupStatus.COMPLETE
        walkTest is WalkTestState.Running || walkTest is WalkTestState.CannotVerify ->
          SetupStatus.NEEDS_ATTENTION
        else -> SetupStatus.NOT_STARTED
      }

    return listOf(
      SetupCheckItem(
        id = "sensor_hardware",
        title = "1. Step Counter Sensor",
        explanation =
          "StrideMeter prefers Android's low-power hardware step counter sensor (TYPE_STEP_COUNTER) for accurate, battery-friendly counting.",
        status = sensorStatus,
        verificationType = SetupVerificationType.VERIFIED_BY_ANDROID,
        statusDetail = sensorDetail,
      ),
      SetupCheckItem(
        id = "activity_permission",
        title = "2. Physical Activity Permission",
        explanation =
          "Allows StrideMeter to read step counts from your phone's motion sensor. Data stays on this device only.",
        status = activityStatus,
        verificationType = SetupVerificationType.VERIFIED_BY_ANDROID,
        statusDetail = activityDetail,
        actionType =
          if (!caps.isActivityRecognitionGranted) SetupActionType.REQUEST_ACTIVITY_PERMISSION
          else SetupActionType.NONE,
        actionLabel = if (!caps.isActivityRecognitionGranted) "Grant Permission" else null,
        secondaryActionType =
          if (!caps.isActivityRecognitionGranted) SetupActionType.OPEN_APP_SETTINGS
          else SetupActionType.NONE,
        secondaryActionLabel = if (!caps.isActivityRecognitionGranted) "Open Settings" else null,
      ),
      SetupCheckItem(
        id = "battery_optimization",
        title = "3. Android Battery Optimization",
        explanation =
          "Android Doze and App Standby can pause background sensor listeners. Setting StrideMeter to Unrestricted improves reliability if you enable background tracking.",
        status = batteryStatus,
        verificationType =
          if (caps.isIgnoringBatteryOptimizations) SetupVerificationType.VERIFIED_BY_ANDROID
          else SetupVerificationType.USER_CONFIRMATION,
        statusDetail = batteryDetail,
        actionType = SetupActionType.OPEN_BATTERY_OPTIMIZATION_SETTINGS,
        actionLabel = "Open Battery Settings",
        secondaryActionType =
          if (!caps.isIgnoringBatteryOptimizations) SetupActionType.CONFIRM_MANUALLY
          else SetupActionType.NONE,
        secondaryActionLabel =
          if (!caps.isIgnoringBatteryOptimizations) {
            if (conf.batteryGuideConfirmed) "Checked" else "Confirm Checked"
          } else null,
        isUserConfirmed = conf.batteryGuideConfirmed,
      ),
      SetupCheckItem(
        id = "oem_power_rules",
        title = "4. Device Manufacturer Power Rules",
        explanation =
          "Many Android makers add extra background app limits that Android apps cannot inspect directly. $oemHint",
        status = oemStatus,
        verificationType = SetupVerificationType.USER_CONFIRMATION,
        statusDetail =
          if (conf.oemGuideConfirmed) {
            "Confirmed by you after reviewing ${caps.manufacturer.ifBlank { "device" }} settings."
          } else {
            "Cannot be verified automatically by Android. Open App Info -> Battery to review, then confirm below."
          },
        actionType = SetupActionType.OPEN_APP_SETTINGS,
        actionLabel = "Open App Settings",
        secondaryActionType = SetupActionType.CONFIRM_MANUALLY,
        secondaryActionLabel = if (conf.oemGuideConfirmed) "Confirmed" else "I've Checked This",
        isUserConfirmed = conf.oemGuideConfirmed,
      ),
      SetupCheckItem(
        id = "background_notifications",
        title = "5. Background Tracking Notification (Optional)",
        explanation =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            "Optional. Android 13+ uses notification permission only if you turn on the persistent background tracking service."
          } else {
            "Optional. Used only if you enable the persistent background tracking service."
          },
        status = notifStatus,
        verificationType = SetupVerificationType.VERIFIED_BY_ANDROID,
        statusDetail =
          if (caps.isNotificationPermissionGranted) {
            "Verified: Notification permission ready for optional background service."
          } else {
            "Optional: Grant notification permission if you want a persistent background tracking status bar notification."
          },
        actionType =
          if (!caps.isNotificationPermissionGranted && caps.requiresNotificationRuntimePermission) {
            SetupActionType.REQUEST_NOTIFICATION_PERMISSION
          } else SetupActionType.NONE,
        actionLabel =
          if (!caps.isNotificationPermissionGranted && caps.requiresNotificationRuntimePermission) {
            "Allow Notification"
          } else null,
        isOptional = true,
      ),
      SetupCheckItem(
        id = "location_optional",
        title = "6. Automatic Outdoor Detection via GPS (Optional)",
        explanation =
          "NOT required for basic step counting. Grant Location once so StrideMeter can automatically detect Outdoor Walks and vehicle trips whenever your phone's GPS is turned on.",
        status = locationStatus,
        verificationType = SetupVerificationType.VERIFIED_BY_ANDROID,
        statusDetail =
          when {
            caps.isLocationPermissionGranted && caps.isGpsSettingEnabled ->
              "Verified: Location granted and phone GPS is ON — outdoor walks auto-detect automatically."
            caps.isLocationPermissionGranted && !caps.isGpsSettingEnabled ->
              "Permission granted, but phone GPS is OFF in Android settings. Turn on Location to auto-detect outdoor walks."
            else ->
              "Optional: Off. Basic step counting works indoors without Location, or use manual Outdoor Walk Start."
          },
        actionType =
          if (!caps.isLocationPermissionGranted) SetupActionType.REQUEST_LOCATION_PERMISSION
          else SetupActionType.OPEN_LOCATION_SETTINGS,
        actionLabel =
          if (!caps.isLocationPermissionGranted) "Enable Auto Outdoor GPS" else "Location Settings",
        isOptional = true,
      ),
      SetupCheckItem(
        id = "walk_test",
        title = "7. Final Walk Test",
        explanation =
          "Walk a short distance (10–20 steady steps) with your phone in your hand or pocket to verify live step detection.",
        status = walkStatus,
        verificationType = SetupVerificationType.VERIFIED_BY_ANDROID,
        statusDetail =
          when (walkTest) {
            is WalkTestState.Passed ->
              "Verified: Detected ${walkTest.detectedDelta} live steps during walk test."
            is WalkTestState.Running ->
              "Listening (${walkTest.elapsedSeconds}s): ${walkTest.detectedDelta} steps detected so far. Keep walking steadily..."
            is WalkTestState.CannotVerify -> walkTest.reason
            WalkTestState.Idle ->
              if (conf.walkTestVerified) "Verified previously via live walk test."
              else "Tap Start Walk Test, then walk 10–20 steps."
          },
        actionType = SetupActionType.RUN_WALK_TEST,
        actionLabel =
          if (walkTest is WalkTestState.Running) "Restart Test" else "Start Walk Test",
      ),
    )
  }

  private fun buildManufacturerPowerHint(manufacturer: String): String {
    val m = manufacturer.lowercase()
    return when {
      m.contains("samsung") ->
        "On Samsung devices: Settings -> Apps -> StrideMeter -> Battery -> Unrestricted, and exclude StrideMeter from Sleeping apps."
      m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") ->
        "On Xiaomi/MIUI/HyperOS: App Info -> Battery saver -> No restrictions, and enable Autostart if background service is used."
      m.contains("oneplus") || m.contains("oppo") || m.contains("realme") ->
        "On OnePlus/Oppo/Realme: App Info -> Battery usage -> Allow background activity."
      m.contains("huawei") || m.contains("honor") ->
        "On Huawei/Honor: App Launch -> manage manually and allow secondary/background launch."
      else ->
        "In App Info -> Battery, choose Unrestricted so the system does not stop background tracking unexpectedly."
    }
  }

  override fun onCleared() {
    if (!StepTrackingService.isLocationFgsRunning.value) {
      locationTracker.stopMonitoring(GpsMonitorOwner.FOREGROUND_UI)
    }
    super.onCleared()
  }
}
