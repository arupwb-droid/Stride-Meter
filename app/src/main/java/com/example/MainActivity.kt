package com.example

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.domain.SetupActionType
import com.example.ui.CoachViewModel
import com.example.ui.MainViewModel
import com.example.ui.screens.CoachChatScreen
import com.example.ui.screens.GoalsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MapScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SetupScreen
import com.example.ui.screens.TrendsScreen
import com.example.ui.theme.StrideTheme
import kotlinx.coroutines.launch

sealed class StrideRoute(
  val route: String,
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
) {
  data object Home :
    StrideRoute("home", "Home", Icons.Filled.Home, Icons.Outlined.Home)

  data object Map :
    StrideRoute("map", "Map", Icons.Filled.Map, Icons.Outlined.Map)

  data object Coach :
    StrideRoute("coach", "Coach", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome)

  data object Trends :
    StrideRoute("trends", "Trends", Icons.Filled.BarChart, Icons.Outlined.BarChart)

  data object Goals :
    StrideRoute("goals", "Goals", Icons.Filled.Flag, Icons.Outlined.Flag)

  data object Setup :
    StrideRoute("setup", "Setup", Icons.Filled.Build, Icons.Outlined.Build)

  data object Profile :
    StrideRoute("profile", "Profile", Icons.Filled.Person, Icons.Outlined.Person)
}

private val BOTTOM_BAR_DESTINATIONS =
  listOf(
    StrideRoute.Home,
    StrideRoute.Map,
    StrideRoute.Coach,
    StrideRoute.Trends,
    StrideRoute.Profile,
  )

private val RAIL_DESTINATIONS =
  listOf(
    StrideRoute.Home,
    StrideRoute.Map,
    StrideRoute.Coach,
    StrideRoute.Trends,
    StrideRoute.Goals,
    StrideRoute.Setup,
    StrideRoute.Profile,
  )

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    // Configure Firebase App Check with launch intent before any UI, ViewModels, or Firebase calls
    configureAppCheck(this, intent)

    enableEdgeToEdge()
    setContent { StrideApp() }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StrideApp(
  viewModel: MainViewModel = viewModel(),
  coachViewModel: CoachViewModel = viewModel(),
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val coroutineScope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }

  val profile by viewModel.profile.collectAsStateWithLifecycle()
  val goals by viewModel.goals.collectAsStateWithLifecycle()
  val todaySummary by viewModel.todaySummary.collectAsStateWithLifecycle()
  val capabilities by viewModel.capabilities.collectAsStateWithLifecycle()
  val confirmations by viewModel.setupConfirmations.collectAsStateWithLifecycle()
  val setupChecklist by viewModel.setupChecklist.collectAsStateWithLifecycle()
  val walkTestState by viewModel.walkTestState.collectAsStateWithLifecycle()
  val trendsState by viewModel.trendsState.collectAsStateWithLifecycle()
  val gpsWalkState by viewModel.gpsWalkState.collectAsStateWithLifecycle()
  val todayOutdoorWalkRoute by viewModel.todayOutdoorWalkRoute.collectAsStateWithLifecycle()
  val todayOutdoorLaps by viewModel.todayOutdoorLaps.collectAsStateWithLifecycle()
  val selectedScope by viewModel.selectedActivityScope.collectAsStateWithLifecycle()
  val selectedOutdoorType by viewModel.selectedOutdoorType.collectAsStateWithLifecycle()
  val isServiceRunning by viewModel.isBackgroundServiceRunning.collectAsStateWithLifecycle()
  val serviceError by viewModel.backgroundServiceError.collectAsStateWithLifecycle()
  val storedDayCount by viewModel.storedDayCount.collectAsStateWithLifecycle()
  val bannerMessage by viewModel.statusBannerMessage.collectAsStateWithLifecycle()

  val coachMessages by coachViewModel.messages.collectAsStateWithLifecycle()
  val coachRouting by coachViewModel.routingSelection.collectAsStateWithLifecycle()
  val coachTurnState by coachViewModel.turnState.collectAsStateWithLifecycle()
  val mapSearchQuery by coachViewModel.mapSearchQuery.collectAsStateWithLifecycle()
  val mapPlacesState by coachViewModel.mapPlacesState.collectAsStateWithLifecycle()

  // Refresh permissions & battery optimization status whenever returning from Android Settings
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.refreshDeviceCapabilities()
        viewModel.refreshLastKnownCoordinates()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(bannerMessage) {
    val msg = bannerMessage ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearBannerMessage()
  }

  val activityPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      viewModel.refreshDeviceCapabilities()
      if (!granted) {
        coroutineScope.launch {
          snackbarHostState.showSnackbar(
            "Physical Activity permission denied. Open Settings in Setup if needed."
          )
        }
      }
    }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
      viewModel.refreshDeviceCapabilities()
    }

  val locationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
      result ->
      viewModel.refreshDeviceCapabilities()
      val granted =
        result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
          result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
      if (granted) {
        viewModel.setGpsOptIn(true)
        viewModel.refreshLastKnownCoordinates()
      }
    }

  val requestActivityPermission: () -> Unit = {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      activityPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
    } else {
      viewModel.refreshDeviceCapabilities()
    }
  }

  val requestLocationPermissions: () -> Unit = {
    locationPermissionLauncher.launch(
      arrayOf(
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.ACCESS_FINE_LOCATION,
      )
    )
  }

  val openAppDetailsSettings: () -> Unit = {
    val intent =
      Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
      }
    runCatching { context.startActivity(intent) }
  }

  val openBatteryOptimizationSettings: () -> Unit = {
    val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    val launched = runCatching { context.startActivity(batteryIntent) }.isSuccess
    if (!launched) {
      openAppDetailsSettings()
    }
  }

  val openLocationSettings: () -> Unit = {
    val locIntent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
    runCatching { context.startActivity(locIntent) }
  }

  StrideTheme(themeMode = profile.themeMode) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: StrideRoute.Home.route

    val navigateTo: (StrideRoute) -> Unit = { dest ->
      navController.navigate(dest.route) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
      }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val useNavigationRail = maxWidth >= 600.dp

      Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
          if (!useNavigationRail) {
            TopAppBar(
              title = {
                Text(
                  text = stringResource(R.string.app_name),
                  style = MaterialTheme.typography.titleLarge,
                )
              },
              colors =
                TopAppBarDefaults.topAppBarColors(
                  containerColor = MaterialTheme.colorScheme.background
                ),
              actions = {
                val goalsSelected = currentRoute == StrideRoute.Goals.route
                if (goalsSelected) {
                  FilledTonalIconButton(
                    onClick = { navigateTo(StrideRoute.Goals) },
                    modifier =
                      Modifier.minimumInteractiveComponentSize().testTag("nav_goals"),
                  ) {
                    Icon(
                      imageVector = Icons.Filled.Flag,
                      contentDescription = stringResource(R.string.tab_goals),
                    )
                  }
                } else {
                  IconButton(
                    onClick = { navigateTo(StrideRoute.Goals) },
                    modifier =
                      Modifier.minimumInteractiveComponentSize().testTag("nav_goals"),
                  ) {
                    Icon(
                      imageVector = Icons.Outlined.Flag,
                      contentDescription = stringResource(R.string.tab_goals),
                    )
                  }
                }

                val setupSelected = currentRoute == StrideRoute.Setup.route
                if (setupSelected) {
                  FilledTonalIconButton(
                    onClick = { navigateTo(StrideRoute.Setup) },
                    modifier =
                      Modifier.minimumInteractiveComponentSize().testTag("nav_setup"),
                  ) {
                    Icon(
                      imageVector = Icons.Filled.Build,
                      contentDescription = stringResource(R.string.tab_setup),
                    )
                  }
                } else {
                  IconButton(
                    onClick = { navigateTo(StrideRoute.Setup) },
                    modifier =
                      Modifier.minimumInteractiveComponentSize().testTag("nav_setup"),
                  ) {
                    Icon(
                      imageVector = Icons.Outlined.Build,
                      contentDescription = stringResource(R.string.tab_setup),
                    )
                  }
                }
              },
            )
          }
        },
        bottomBar = {
          if (!useNavigationRail) {
            NavigationBar {
              BOTTOM_BAR_DESTINATIONS.forEach { dest ->
                val selected = currentRoute == dest.route
                NavigationBarItem(
                  selected = selected,
                  onClick = { navigateTo(dest) },
                  icon = {
                    Icon(
                      imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                      contentDescription = dest.label,
                    )
                  },
                  label = { Text(dest.label) },
                  modifier = Modifier.testTag("nav_${dest.route}"),
                )
              }
            }
          }
        },
      ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
          if (useNavigationRail) {
            NavigationRail {
              RAIL_DESTINATIONS.forEach { dest ->
                val selected = currentRoute == dest.route
                NavigationRailItem(
                  selected = selected,
                  onClick = { navigateTo(dest) },
                  icon = {
                    Icon(
                      imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                      contentDescription = dest.label,
                    )
                  },
                  label = { Text(dest.label) },
                  modifier = Modifier.testTag("nav_${dest.route}"),
                )
              }
            }
          }

          NavHost(
            navController = navController,
            startDestination = StrideRoute.Home.route,
            modifier = Modifier.weight(1f).fillMaxSize(),
          ) {
            composable(StrideRoute.Home.route) {
              HomeScreen(
                summary = todaySummary,
                profile = profile,
                capabilities = capabilities,
                confirmations = confirmations,
                selectedScope = selectedScope,
                selectedOutdoorType = selectedOutdoorType,
                isServiceRunning = isServiceRunning,
                serviceError = serviceError,
                gpsWalkState = gpsWalkState,
                todayOutdoorLaps = todayOutdoorLaps,
                onSelectScope = { viewModel.selectActivityScope(it) },
                onSelectOutdoorType = { viewModel.selectOutdoorActivityType(it) },
                onToggleAppTracking = { viewModel.setAppTrackingEnabled(it) },
                onStartOutdoorSession = { viewModel.startOutdoorSession(it) },
                onStopOutdoorSession = { viewModel.stopOutdoorSession() },
                onToggleAutoOutdoorGps = { enabled -> viewModel.setGpsOptIn(enabled) },
                onRequestLocationPermission = requestLocationPermissions,
                onOpenLocationSettings = openLocationSettings,
                onGrantActivityPermission = requestActivityPermission,
                onOpenSetup = { navigateTo(StrideRoute.Setup) },
                onOpenProfile = { navigateTo(StrideRoute.Profile) },
                onToggleBackgroundTracking = { enable ->
                  if (
                    enable &&
                      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                      !capabilities.isNotificationPermissionGranted
                  ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                  }
                  viewModel.toggleBackgroundTracking(enable)
                },
                onSyncStepsNow = { viewModel.flushStepSensorNow() },
                onAddManualWalk = { steps, mins, outdoorType ->
                  viewModel.addManualWalk(steps, mins, outdoorType)
                },
                onOpenMap = { navigateTo(StrideRoute.Map) },
                onOpenCoach = { navigateTo(StrideRoute.Coach) },
              )
            }

            composable(StrideRoute.Map.route) {
              LaunchedEffect(Unit) { viewModel.onMapScreenOpened() }
              MapScreen(
                summary = todaySummary,
                profile = profile,
                capabilities = capabilities,
                confirmations = confirmations,
                gpsWalkState = gpsWalkState,
                todayWalkRoutePoints = todayOutdoorWalkRoute,
                searchQuery = mapSearchQuery,
                placesState = mapPlacesState,
                onSearchQueryChanged = { coachViewModel.updateMapSearchQuery(it) },
                onSearchPlaces = { query ->
                  coachViewModel.searchNearbyOutdoorPlaces(
                    query = query,
                    latitude = gpsWalkState.currentLatitude,
                    longitude = gpsWalkState.currentLongitude,
                    unitSystem = profile.unitSystem,
                  )
                },
                onRequestLocationPermission = requestLocationPermissions,
                onOpenLocationSettings = openLocationSettings,
                onCaptureWalkPointNow = { viewModel.captureManualWalkPointNow() },
                onClearRoute = { viewModel.clearOutdoorRoutePoints() },
              )
            }

            composable(StrideRoute.Coach.route) {
              CoachChatScreen(
                messages = coachMessages,
                routingSelection = coachRouting,
                turnState = coachTurnState,
                onSelectRouting = { coachViewModel.selectRouting(it) },
                onSendMessage = { prompt, overrideMode ->
                  coachViewModel.sendChatMessage(
                    rawPrompt = prompt,
                    summary = todaySummary,
                    profile = profile,
                    latitude = gpsWalkState.currentLatitude,
                    longitude = gpsWalkState.currentLongitude,
                    forcedSelection = overrideMode,
                  )
                },
                onClearChat = { coachViewModel.clearConversation() },
              )
            }

            composable(StrideRoute.Trends.route) {
              TrendsScreen(
                state = trendsState,
                profile = profile,
                onSelectMode = { viewModel.setTrendsMode(it) },
                onShiftPeriod = { viewModel.shiftTrendsPeriod(it) },
                onSelectBar = { viewModel.selectTrendBar(it) },
              )
            }

            composable(StrideRoute.Goals.route) {
              GoalsScreen(
                goals = goals,
                profile = profile,
                onSaveGoals = { steps, mins, days ->
                  viewModel.updateGoals(steps, mins, days)
                },
              )
            }

            composable(StrideRoute.Setup.route) {
              SetupScreen(
                capabilities = capabilities,
                checklist = setupChecklist,
                walkTestState = walkTestState,
                themeMode = profile.themeMode,
                onRefreshChecks = { viewModel.refreshDeviceCapabilities() },
                onExecuteAction = { item, action ->
                  when (action) {
                    SetupActionType.REQUEST_ACTIVITY_PERMISSION -> requestActivityPermission()
                    SetupActionType.REQUEST_NOTIFICATION_PERMISSION -> {
                      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(
                          Manifest.permission.POST_NOTIFICATIONS
                        )
                      }
                    }
                    SetupActionType.REQUEST_LOCATION_PERMISSION -> requestLocationPermissions()
                    SetupActionType.OPEN_APP_SETTINGS -> openAppDetailsSettings()
                    SetupActionType.OPEN_BATTERY_OPTIMIZATION_SETTINGS ->
                      openBatteryOptimizationSettings()
                    SetupActionType.OPEN_LOCATION_SETTINGS -> openLocationSettings()
                    SetupActionType.CONFIRM_MANUALLY -> {
                      when (item.id) {
                        "battery_optimization" ->
                          viewModel.confirmBatteryGuide(!item.isUserConfirmed)
                        "oem_power_rules" ->
                          viewModel.confirmOemGuide(!item.isUserConfirmed)
                      }
                    }
                    SetupActionType.RUN_WALK_TEST -> viewModel.startWalkTest()
                    SetupActionType.NONE -> Unit
                  }
                },
              )
            }

            composable(StrideRoute.Profile.route) {
              ProfileScreen(
                profile = profile,
                confirmations = confirmations,
                storedDayCount = storedDayCount,
                onSaveProfile = { age, heightCm, weightKg, units, theme ->
                  viewModel.updateProfile(age, heightCm, weightKg, units, theme)
                },
                onUnitSystemChanged = { viewModel.updateUnitSystem(it) },
                onThemeModeChanged = { viewModel.updateThemeMode(it) },
                onGpsOptInChanged = { enabled ->
                  if (enabled && !capabilities.isLocationPermissionGranted) {
                    requestLocationPermissions()
                  }
                  viewModel.setGpsOptIn(enabled)
                },
                onExportCsv = {
                  coroutineScope.launch {
                    val csv = viewModel.generateExportCsv()
                    val shareIntent =
                      Intent(Intent.ACTION_SEND).apply {
                        type = "text/csv"
                        putExtra(Intent.EXTRA_SUBJECT, "StrideMeter Activity Export")
                        putExtra(Intent.EXTRA_TEXT, csv)
                      }
                    context.startActivity(Intent.createChooser(shareIntent, "Export Activity CSV"))
                  }
                },
                onDeleteHistory = { viewModel.deleteActivityHistory() },
                onDeleteAllData = { viewModel.deleteAllDataAndReset() },
              )
            }
          }
        }
      }
    }
  }
}
