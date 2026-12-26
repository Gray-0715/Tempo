package com.azhan.tempo.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.azhan.tempo.TempoApp
import com.azhan.tempo.core.Haptics
import com.azhan.tempo.core.LocalTempoAccent
import com.azhan.tempo.core.MicroLabel
import com.azhan.tempo.core.TempoColors
import com.azhan.tempo.timer.RestTimer
import com.azhan.tempo.ui.FocusMode
import com.azhan.tempo.ui.library.LibraryScreen
import com.azhan.tempo.ui.log.LogScreen
import com.azhan.tempo.ui.log.LogViewModel
import com.azhan.tempo.ui.log.MonthDetailScreen
import com.azhan.tempo.ui.settings.SettingsScreen
import com.azhan.tempo.ui.shouldShowFocus
import com.azhan.tempo.ui.today.TodayScreen
import java.util.Locale

object Routes {
    const val TODAY = "today"
    const val LOG = "log"
    const val SETTINGS = "settings"
    const val LIBRARY = "library"
    const val MONTH = "month/{year}/{month}"

    fun month(year: Int, month: Int) = "month/$year/$month"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab(Routes.TODAY, "Dashboard", Icons.Default.FitnessCenter),
    Tab(Routes.LOG, "Log", Icons.Default.CalendarMonth),
    Tab(Routes.SETTINGS, "Settings", Icons.Default.Settings)
)

/** The three places a cold start is allowed to land. */
private val TAB_ROUTES = TABS.map { it.route }.toSet()

/**
 * Single-activity navigation host.
 *
 * The bottom bar is transparent-indicator Material 3 with [WindowInsets.navigationBars] so
 * nothing ever sits under the S24's gesture bar. It disappears entirely — and only — while
 * the timer takeover is on screen, which is now decided by one shared rule
 * ([shouldShowFocus]) rather than by two places guessing separately.
 *
 * Back always returns to the dashboard before it ever leaves the app.
 *
 * The tab the user was last on is remembered, so a cold start lands where they left off
 * instead of always snapping back to the dashboard.
 */
@Composable
fun TempoNav() {
    val nav = rememberNavController()
    val backStackEntry by nav.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route

    val context = LocalContext.current
    val prefs = remember(context) {
        (context.applicationContext as TempoApp).container.prefs
    }

    // False until the remembered tab has been restored. The host stays invisible for that one
    // frame so the dashboard never flashes past on the way to the calendar or the settings.
    var ready by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val saved = runCatching { prefs.current().lastTab }.getOrDefault(Routes.TODAY)
        if (saved != Routes.TODAY && TAB_ROUTES.contains(saved)) {
            nav.navigate(saved) {
                popUpTo(nav.graph.startDestinationId) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
        ready = true
    }

    // Remember the tab for the next launch — but never before the restore above has run, or
    // the first frame (always the dashboard) would overwrite what was saved.
    LaunchedEffect(route, ready) {
        if (ready && route != null && TAB_ROUTES.contains(route)) prefs.setLastTab(route)
    }

    val openRequests by FocusMode.openRequests.collectAsState()

    val isTab = route == Routes.TODAY || route == Routes.LOG || route == Routes.SETTINGS

    // A notification tap points here: come back to the dashboard first.
    LaunchedEffect(openRequests) {
        if (openRequests > 0) nav.popBackStack(Routes.TODAY, inclusive = false)
    }

    // Back goes home before it goes out: a detail screen pops one level, a tab root goes
    // straight to the dashboard. On the dashboard itself the default applies, so the app
    // can still be closed from where it starts.
    BackHandler(enabled = route != null && route != Routes.TODAY) {
        nav.popBackStack()
    }

    Box(Modifier.fillMaxSize().background(TempoColors.Ink).alpha(if (ready) 1f else 0f)) {
        Scaffold(
            containerColor = TempoColors.Ink,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                // Collected inside the bar's own scope so the 10Hz countdown repaints the
                // bar and nothing else.
                if (isTab) {
                    val restState by RestTimer.state.collectAsState()
                    val collapsed by FocusMode.collapsed.collectAsState()
                    val pinned by FocusMode.pinned.collectAsState()
                    // Only the dashboard can be taken over by the timer. On any other tab the
                    // bar must stay put, or a finishing rest would strand the user there.
                    val takenOver = route == Routes.TODAY &&
                        shouldShowFocus(restState, collapsed, pinned)
                    AnimatedVisibility(
                        visible = !takenOver,
                        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
                        exit = fadeOut(tween(120)) + slideOutVertically(tween(160)) { it / 2 }
                    ) {
                        TempoBottomBar(nav, route)
                    }
                }
            }
        ) { inner ->
            NavHost(
                navController = nav,
                startDestination = Routes.TODAY,
                modifier = Modifier.padding(inner).fillMaxSize(),
                enterTransition = {
                    fadeIn(tween(200)) + scaleIn(initialScale = 0.985f, animationSpec = tween(220))
                },
                exitTransition = { fadeOut(tween(140)) },
                popEnterTransition = { fadeIn(tween(180)) },
                popExitTransition = { fadeOut(tween(140)) }
            ) {
                composable(Routes.TODAY) {
                    TodayScreen(
                        onOpenLibrary = { nav.navigate(Routes.LIBRARY) },
                        onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                        onOpenLog = { nav.navigate(Routes.LOG) }
                    )
                }

                composable(Routes.LOG) { entry ->
                    // One instance, shared with the month detail below: deleting or editing
                    // a day has to clear its green highlight on the calendar behind it.
                    val logVm: LogViewModel = viewModel(entry)
                    LogScreen(
                        onOpenMonth = { year, month -> nav.navigate(Routes.month(year, month)) },
                        vm = logVm
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen()
                }

                composable(
                    route = Routes.LIBRARY,
                    enterTransition = { slideInHorizontally(tween(240)) { it / 8 } + fadeIn(tween(200)) },
                    popExitTransition = { slideOutHorizontally(tween(200)) { it / 8 } + fadeOut(tween(160)) }
                ) {
                    LibraryScreen(onBack = { nav.popBackStack() })
                }

                composable(
                    route = Routes.MONTH,
                    arguments = listOf(
                        navArgument("year") { type = NavType.IntType },
                        navArgument("month") { type = NavType.IntType }
                    ),
                    enterTransition = { slideInHorizontally(tween(240)) { it / 8 } + fadeIn(tween(200)) },
                    popExitTransition = { slideOutHorizontally(tween(200)) { it / 8 } + fadeOut(tween(160)) }
                ) { entry ->
                    val owner = remember(entry) {
                        runCatching { nav.getBackStackEntry(Routes.LOG) }.getOrNull() ?: entry
                    }
                    val logVm: LogViewModel = viewModel(owner)
                    MonthDetailScreen(
                        year = entry.arguments?.getInt("year") ?: 2026,
                        month = entry.arguments?.getInt("month") ?: 1,
                        onBack = { nav.popBackStack() },
                        vm = logVm
                    )
                }
            }
        }
    }
}

@Composable
private fun TempoBottomBar(nav: NavHostController, currentRoute: String?) {
    val accent = LocalTempoAccent.current
    Column(Modifier.fillMaxWidth().background(TempoColors.Ink)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(TempoColors.Hairline.copy(alpha = 0.55f))
        )
        NavigationBar(
            containerColor = TempoColors.Ink,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets.navigationBars
        ) {
            TABS.forEach { tab ->
                val selected = currentRoute == tab.route
                val iconTint by animateColorAsState(
                    targetValue = if (selected) accent else TempoColors.TextLow,
                    animationSpec = tween(180),
                    label = "tab-icon-${tab.route}"
                )
                val labelTint by animateColorAsState(
                    targetValue = if (selected) TempoColors.TextHi else TempoColors.TextLow,
                    animationSpec = tween(180),
                    label = "tab-label-${tab.route}"
                )
                NavigationBarItem(
                    selected = selected,
                    onClick = {
                        if (!selected) {
                            Haptics.tick()
                            nav.navigate(tab.route) {
                                popUpTo(nav.graph.startDestinationId)
                                launchSingleTop = true
                            }
                        }
                    },
                    icon = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = iconTint,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .width(if (selected) 16.dp else 0.dp)
                                    .height(2.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) accent else Color.Transparent)
                            )
                        }
                    },
                    label = {
                        Text(
                            text = tab.label.uppercase(Locale.ENGLISH),
                            style = MicroLabel,
                            color = labelTint
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = accent,
                        selectedTextColor = TempoColors.TextHi,
                        indicatorColor = Color.Transparent,
                        unselectedIconColor = TempoColors.TextLow,
                        unselectedTextColor = TempoColors.TextLow
                    )
                )
            }
        }
    }
}
