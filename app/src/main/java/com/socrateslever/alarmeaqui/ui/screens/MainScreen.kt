package com.socrateslever.alarmeaqui.ui.screens

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.socrateslever.alarmeaqui.navigation.MainRoutes
import com.socrateslever.alarmeaqui.ui.components.AppNavigationRail
import com.socrateslever.alarmeaqui.ui.components.BottomNavBar
import com.socrateslever.alarmeaqui.ui.components.LanguageSwitchingOverlay
import com.socrateslever.alarmeaqui.ui.components.NavTab
import com.socrateslever.alarmeaqui.ui.screens.place_reminders.PlaceReminderListScreen
import com.socrateslever.alarmeaqui.ui.screens.PresenceScreen
import com.socrateslever.alarmeaqui.ui.screens.TimeScreen
import com.socrateslever.alarmeaqui.ui.viewmodel.HomeViewModel
import com.socrateslever.alarmeaqui.ui.viewmodel.PlaceReminderListViewModel
import com.socrateslever.alarmeaqui.ui.viewmodel.SettingsViewModel
import com.socrateslever.alarmeaqui.utils.SharedPreferenceManager

@Composable
fun MainScreen(
    viewModel: HomeViewModel,
    onReviewHostReadyChanged: (Boolean) -> Unit = {},
    onAddAlarm: () -> Unit,
    onAlarmClick: (String) -> Unit,
    onAddSchedule: () -> Unit,
    onScheduleClick: (String) -> Unit,
    onOpenItineraries: () -> Unit = {},
    onOpenDangers: () -> Unit = {},
    onAddPlaceReminder: () -> Unit,
    onPlaceReminderClick: (String) -> Unit,
    highlightedPlaceReminderId: String?,
    onPlaceReminderHighlightFinished: () -> Unit,
    onOpenOnboarding: () -> Unit,
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Determine if we are on a top-level tab
    val isSettings = navBackStackEntry?.destination?.hasRoute<MainRoutes.Settings>() == true
    val isPlaceReminders = navBackStackEntry?.destination?.hasRoute<MainRoutes.PlaceReminders>() == true
    val isTime = navBackStackEntry?.destination?.hasRoute<MainRoutes.Time>() == true
    val isPresence = navBackStackEntry?.destination?.hasRoute<MainRoutes.Presence>() == true
    val isCasa = navBackStackEntry?.destination?.hasRoute<MainRoutes.Casa>() == true

    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val settingsUiState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val placeReminderListViewModel: PlaceReminderListViewModel = hiltViewModel()
    placeReminderListViewModel.listState.collectAsStateWithLifecycle()
    val sharedPreferenceManager = remember(context) {
        SharedPreferenceManager(context.applicationContext)
    }
    var hasSeenPlaceReminderTab by remember {
        mutableStateOf(sharedPreferenceManager.hasSeenPlaceReminderTab)
    }
    val currentTab = when {
        isSettings -> NavTab.SETTINGS
        isPlaceReminders -> NavTab.REMINDERS
        isTime -> NavTab.TIME
        isPresence || isCasa -> NavTab.PRESENCE
        else -> NavTab.HOME
    }
    val showRemindersBadge = !hasSeenPlaceReminderTab && !isPlaceReminders

    fun markPlaceReminderTabSeen() {
        if (hasSeenPlaceReminderTab) return
        hasSeenPlaceReminderTab = true
        sharedPreferenceManager.hasSeenPlaceReminderTab = true
    }

    LaunchedEffect(isPlaceReminders) {
        if (isPlaceReminders) {
            markPlaceReminderTabSeen()
        }
    }

    LaunchedEffect(currentTab) {
        if (currentTab != NavTab.HOME) onReviewHostReadyChanged(false)
    }

    DisposableEffect(Unit) {
        onDispose { onReviewHostReadyChanged(false) }
    }

    // Navigation Actions
    val onHomeClick: () -> Unit = {
        if (currentTab != NavTab.HOME) {
            navController.navigate(MainRoutes.Home) {
                popUpTo(navController.graph.id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val onTimeClick: () -> Unit = {
        if (currentTab != NavTab.TIME) {
            navController.navigate(MainRoutes.Time) {
                popUpTo(navController.graph.id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val onRemindersClick: () -> Unit = {
        markPlaceReminderTabSeen()
        if (currentTab != NavTab.REMINDERS) {
            navController.navigate(MainRoutes.PlaceReminders) {
                popUpTo(navController.graph.id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val onPresenceClick: () -> Unit = {
        if (currentTab != NavTab.PRESENCE) {
            navController.navigate(MainRoutes.Presence) {
                popUpTo(navController.graph.id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val onOpenCasa: () -> Unit = {
        if (!isCasa) {
            navController.navigate(MainRoutes.Casa) {
                launchSingleTop = true
            }
        }
    }

    val onSettingsClick: () -> Unit = {
        if (currentTab != NavTab.SETTINGS) {
            navController.navigate(MainRoutes.Settings) {
                popUpTo(navController.graph.id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    // Handle back press to go Home if on Settings
    BackHandler(enabled = currentTab != NavTab.HOME) {
        navController.navigate(MainRoutes.Home) {
            popUpTo(navController.graph.id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (isLandscape) {
            // Landscape Layout: Navigation Rail + Content
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppNavigationRail(
                    currentTab = currentTab,
                    onHomeClick = onHomeClick,
                    onTimeClick = onTimeClick,
                    onRemindersClick = onRemindersClick,
                    onPresenceClick = onPresenceClick,
                    onSettingsClick = onSettingsClick,
                    showRemindersBadge = showRemindersBadge,
                )

                Box(modifier = Modifier.weight(1f)) {
                    MainNavHost(
                        navController = navController,
                        viewModel = viewModel,
                        settingsViewModel = settingsViewModel,
                        placeReminderListViewModel = placeReminderListViewModel,
                        onAddAlarm = onAddAlarm,
                        onAlarmClick = onAlarmClick,
                        onAddSchedule = onAddSchedule,
                        onScheduleClick = onScheduleClick,
                        onAddPlaceReminder = onAddPlaceReminder,
                        onPlaceReminderClick = onPlaceReminderClick,
                        highlightedPlaceReminderId = highlightedPlaceReminderId,
                        onPlaceReminderHighlightFinished = onPlaceReminderHighlightFinished,
                        onOpenOnboarding = onOpenOnboarding,
                        onOpenItineraries = onOpenItineraries,
                        onOpenDangers = onOpenDangers,
                        onOpenCasa = onOpenCasa,
                        onReviewHostReadyChanged = onReviewHostReadyChanged,
                        isLandscape = true
                    )
                }
            }
        } else {
            // Portrait Layout: Content + Floating Bottom Bar

            Box(modifier = Modifier.fillMaxSize()) {
                MainNavHost(
                    navController = navController,
                    viewModel = viewModel,
                    settingsViewModel = settingsViewModel,
                    placeReminderListViewModel = placeReminderListViewModel,
                    onAddAlarm = onAddAlarm,
                    onAlarmClick = onAlarmClick,
                    onAddSchedule = onAddSchedule,
                    onScheduleClick = onScheduleClick,
                    onAddPlaceReminder = onAddPlaceReminder,
                    onPlaceReminderClick = onPlaceReminderClick,
                    highlightedPlaceReminderId = highlightedPlaceReminderId,
                    onPlaceReminderHighlightFinished = onPlaceReminderHighlightFinished,
                    onOpenOnboarding = onOpenOnboarding,
                    onOpenItineraries = onOpenItineraries,
                    onOpenDangers = onOpenDangers,
                    onOpenCasa = onOpenCasa,
                    onReviewHostReadyChanged = onReviewHostReadyChanged,
                    isLandscape = false
                )

                BottomNavBar(
                    currentTab = currentTab,
                    onHomeClick = onHomeClick,
                    onTimeClick = onTimeClick,
                    onRemindersClick = onRemindersClick,
                    onPresenceClick = onPresenceClick,
                    onSettingsClick = onSettingsClick,
                    showRemindersBadge = showRemindersBadge,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            bottom = WindowInsets.navigationBars.asPaddingValues()
                                .calculateBottomPadding() + 16.dp
                        ),
                )
            }
        }

        LanguageSwitchingOverlay(
            visible = settingsUiState.isLocaleSwitching,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun MainNavHost(
    navController: androidx.navigation.NavHostController,
    viewModel: HomeViewModel,
    settingsViewModel: SettingsViewModel,
    placeReminderListViewModel: PlaceReminderListViewModel,
    onAddAlarm: () -> Unit,
    onAlarmClick: (String) -> Unit,
    onAddSchedule: () -> Unit,
    onScheduleClick: (String) -> Unit,
    onAddPlaceReminder: () -> Unit,
    onPlaceReminderClick: (String) -> Unit,
    highlightedPlaceReminderId: String?,
    onPlaceReminderHighlightFinished: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onOpenItineraries: () -> Unit = {},
    onOpenDangers: () -> Unit = {},
    onOpenCasa: () -> Unit = {},
    onReviewHostReadyChanged: (Boolean) -> Unit,
    isLandscape: Boolean
) {
    val tabEnterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        val direction = targetState.destination.mainTabOrder()
            .compareTo(initialState.destination.mainTabOrder())
        val slide = if (isLandscape) {
            slideInVertically(
                initialOffsetY = { direction * (it / 2) }, animationSpec = tween(300)
            )
        } else {
            slideInHorizontally(
                initialOffsetX = { direction * (it / 2) }, animationSpec = tween(300)
            )
        }
        slide + fadeIn(animationSpec = tween(300))
    }
    val tabExitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        val direction = targetState.destination.mainTabOrder()
            .compareTo(initialState.destination.mainTabOrder())
        val slide = if (isLandscape) {
            slideOutVertically(
                targetOffsetY = { -direction * (it / 2) }, animationSpec = tween(300)
            )
        } else {
            slideOutHorizontally(
                targetOffsetX = { -direction * (it / 2) }, animationSpec = tween(300)
            )
        }
        slide + fadeOut(animationSpec = tween(300))
    }

    NavHost(
        navController = navController,
        startDestination = MainRoutes.Home,
        enterTransition = tabEnterTransition,
        exitTransition = tabExitTransition,
        popEnterTransition = tabEnterTransition,
        popExitTransition = tabExitTransition,
    ) {
        composable<MainRoutes.Home> {
            HomeScreen(
                viewModel = viewModel,
                onReviewHostReadyChanged = onReviewHostReadyChanged,
                onAddAlarm = onAddAlarm,
                onAlarmClick = { alarm -> onAlarmClick(alarm.id) },
                onAddSchedule = onAddSchedule,
                onScheduleClick = { schedule -> onScheduleClick(schedule.schedule.id) },
                onOpenOnboarding = onOpenOnboarding,
                onOpenItineraries = onOpenItineraries,
                onOpenDangers = onOpenDangers,
                isLandscape = isLandscape,
            )
        }

        composable<MainRoutes.Time> {
            TimeScreen(isLandscape = isLandscape)
        }

        composable<MainRoutes.Presence> {
            PresenceScreen(isLandscape = isLandscape, onOpenCasa = onOpenCasa)
        }

        composable<MainRoutes.Casa> {
            CasaScreen(
                isLandscape = isLandscape,
                onBack = { navController.popBackStack() },
            )
        }

        composable<MainRoutes.Settings> {
            SettingsScreen(
                viewModel = settingsViewModel
            )
        }

        composable<MainRoutes.PlaceReminders> {
            PlaceReminderListScreen(
                viewModel = placeReminderListViewModel,
                onAddReminder = onAddPlaceReminder,
                onReminderClick = onPlaceReminderClick,
                highlightedReminderId = highlightedPlaceReminderId,
                onHighlightFinished = onPlaceReminderHighlightFinished,
                isLandscape = isLandscape,
            )
        }
    }
}

private fun NavDestination.mainTabOrder(): Int = when {
    hasRoute<MainRoutes.Home>() -> NavTab.HOME.ordinal
    hasRoute<MainRoutes.Time>() -> NavTab.TIME.ordinal
    hasRoute<MainRoutes.PlaceReminders>() -> NavTab.REMINDERS.ordinal
    hasRoute<MainRoutes.Presence>() -> NavTab.PRESENCE.ordinal
    hasRoute<MainRoutes.Casa>() -> NavTab.PRESENCE.ordinal
    hasRoute<MainRoutes.Settings>() -> NavTab.SETTINGS.ordinal
    else -> error("Unknown main tab destination: $route")
}
