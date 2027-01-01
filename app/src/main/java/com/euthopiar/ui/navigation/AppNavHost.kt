package com.euthopiar.ui.navigation

import com.euthopiar.ui.components.touchOnly
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import androidx.lifecycle.Lifecycle
import android.os.SystemClock
import com.euthopiar.core.model.MediaItem
import com.euthopiar.core.registry.PluginRegistry
import com.euthopiar.ui.details.MediaDetailsScreen
import com.euthopiar.ui.home.HomeScreen
import com.euthopiar.ui.player.PlayerScreen
import com.euthopiar.ui.search.SearchScreen
import com.euthopiar.ui.walkthrough.SpotlightWalkthroughOverlay
import com.euthopiar.ui.walkthrough.WalkthroughCoordinator
import com.euthopiar.ui.components.AppSnackbarController
import com.euthopiar.ui.components.AppSnackbarHost
import com.euthopiar.ui.components.AppSnackbarHostState
import com.euthopiar.ui.components.GlassOverlayHostLayer
import com.euthopiar.ui.components.GlassOverlayHostState
import com.euthopiar.ui.components.LocalActiveHazeState
import com.euthopiar.ui.components.LocalGlassOverlayHost
import com.euthopiar.ui.components.LocalSnackbarController
import com.euthopiar.ui.profile.DetroitProfileUnlockDialog
import com.euthopiar.ui.profile.QuickProfileSwitcherDialog
import com.euthopiar.ui.theme.*
import com.euthopiar.ui.util.findActivity
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.net.URLEncoder
import dev.chrisbanes.haze.rememberHazeState
import dev.chrisbanes.haze.hazeSource

val LocalNavbarVisible = compositionLocalOf { mutableStateOf(true) }

private var lastNavigationEventTime = -100000L
private const val NAVIGATION_DEBOUNCE_MS = 500L

/**
 * Safely navigates to a target route, preventing duplicate backstack entries and multi-click spam.
 * 1. Checks if the current screen lifecycle is RESUMED (if it is transitioning away or paused, navigation is blocked).
 * 2. Applies a 500ms time-window debounce across the application.
 * 3. Enforces launchSingleTop = true so identical destinations cannot be pushed on top of each other.
 */
internal fun NavController.navigateSafely(
    route: String,
    builder: (NavOptionsBuilder.() -> Unit)? = null
) {
    val currentEntry = currentBackStackEntry
    if (currentEntry != null && currentEntry.lifecycle.currentState != Lifecycle.State.RESUMED) {
        return
    }

    val now = SystemClock.elapsedRealtime()
    if (now - lastNavigationEventTime < NAVIGATION_DEBOUNCE_MS) {
        return
    }
    lastNavigationEventTime = now

    navigate(route) {
        launchSingleTop = true
        builder?.invoke(this)
    }
}

/**
 * Computes directional scroll delta handling item boundary transitions and heterogeneous item sizes.
 * If currentIndex > previousIndex, user scrolled DOWN (content moved UP) past at least one item boundary,
 * so the delta is guaranteed positive and clamped to at least [thresholdPx].
 * If currentIndex < previousIndex, user scrolled UP (content moved DOWN) past at least one item boundary,
 * so the delta is guaranteed negative and clamped to at most -[thresholdPx].
 */
internal fun computeScrollDelta(
    currentIndex: Int,
    currentOffset: Int,
    previousIndex: Int,
    previousOffset: Int,
    itemDimension: Int,
    thresholdPx: Float
): Float {
    return if (currentIndex > previousIndex) {
        val estimatedPassed = (currentIndex - previousIndex) * itemDimension - previousOffset + currentOffset
        maxOf(thresholdPx, estimatedPassed.toFloat())
    } else if (currentIndex < previousIndex) {
        val estimatedPassed = (currentIndex - previousIndex) * itemDimension - previousOffset + currentOffset
        minOf(-thresholdPx, estimatedPassed.toFloat())
    } else {
        (currentOffset - previousOffset).toFloat()
    }
}

/**
 * Accumulates directional scroll deltas against a threshold before requesting navbar visibility changes.
 * Direction reversals immediately reset opposing accumulation, preventing flutter and jitter.
 */
internal class ScrollDirectionAccumulator(val thresholdPx: Float) {
    var accumulatedScroll = 0f
        private set

    /**
     * Updates the accumulator with [delta].
     * Returns true if navbar should show, false if navbar should hide, or null if threshold not reached.
     */
    fun onDelta(delta: Float): Boolean? {
        if (delta > 0f) {
            if (accumulatedScroll < 0f) {
                accumulatedScroll = 0f
            }
            accumulatedScroll += delta
            if (accumulatedScroll >= thresholdPx) {
                accumulatedScroll = 0f
                return false
            }
        } else if (delta < 0f) {
            if (accumulatedScroll > 0f) {
                accumulatedScroll = 0f
            }
            accumulatedScroll += delta
            if (accumulatedScroll <= -thresholdPx) {
                accumulatedScroll = 0f
                return true
            }
        }
        return null
    }

    fun reset() {
        accumulatedScroll = 0f
    }
}

@Composable
fun ObserveScrollForNavbar(lazyListState: androidx.compose.foundation.lazy.LazyListState) {
    // Side navigation rail occupies a dedicated edge gutter and must remain accessible during scroll.
    if (com.euthopiar.ui.theme.LocalNavigationLayout.current.hasSideRail) return

    val navbarVisible = LocalNavbarVisible.current
    val thresholdPx = with(LocalDensity.current) { 28.dp.toPx() }

    LaunchedEffect(lazyListState, thresholdPx) {
        var previousIndex = lazyListState.firstVisibleItemIndex
        var previousOffset = lazyListState.firstVisibleItemScrollOffset
        val accumulator = ScrollDirectionAccumulator(thresholdPx)

        snapshotFlow {
            Pair(lazyListState.firstVisibleItemIndex, lazyListState.firstVisibleItemScrollOffset)
        }
            .distinctUntilChanged()
            .collect { (currentIndex, currentOffset) ->
                val isNearTop = currentIndex == 0 && currentOffset < thresholdPx
                if (isNearTop) {
                    navbarVisible.value = true
                    accumulator.reset()
                    previousIndex = currentIndex
                    previousOffset = currentOffset
                    return@collect
                }

                val itemSize = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: thresholdPx.toInt()
                val delta = computeScrollDelta(
                    currentIndex = currentIndex,
                    currentOffset = currentOffset,
                    previousIndex = previousIndex,
                    previousOffset = previousOffset,
                    itemDimension = itemSize,
                    thresholdPx = thresholdPx
                )

                previousIndex = currentIndex
                previousOffset = currentOffset

                val visibilityChange = accumulator.onDelta(delta)
                if (visibilityChange != null) {
                    navbarVisible.value = visibilityChange
                }
            }
    }
}

@Composable
fun ObserveScrollForNavbar(gridState: androidx.compose.foundation.lazy.grid.LazyGridState) {
    // Side navigation rail occupies a dedicated edge gutter and must remain accessible during scroll.
    if (com.euthopiar.ui.theme.LocalNavigationLayout.current.hasSideRail) return

    val navbarVisible = LocalNavbarVisible.current
    val thresholdPx = with(LocalDensity.current) { 28.dp.toPx() }

    LaunchedEffect(gridState, thresholdPx) {
        var previousIndex = gridState.firstVisibleItemIndex
        var previousOffset = gridState.firstVisibleItemScrollOffset
        val accumulator = ScrollDirectionAccumulator(thresholdPx)

        snapshotFlow {
            Pair(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
        }
            .distinctUntilChanged()
            .collect { (currentIndex, currentOffset) ->
                val isNearTop = currentIndex == 0 && currentOffset < thresholdPx
                if (isNearTop) {
                    navbarVisible.value = true
                    accumulator.reset()
                    previousIndex = currentIndex
                    previousOffset = currentOffset
                    return@collect
                }

                val itemHeight = gridState.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.height ?: thresholdPx.toInt()
                val delta = computeScrollDelta(
                    currentIndex = currentIndex,
                    currentOffset = currentOffset,
                    previousIndex = previousIndex,
                    previousOffset = previousOffset,
                    itemDimension = itemHeight,
                    thresholdPx = thresholdPx
                )

                previousIndex = currentIndex
                previousOffset = currentOffset

                val visibilityChange = accumulator.onDelta(delta)
                if (visibilityChange != null) {
                    navbarVisible.value = visibilityChange
                }
            }
    }
}

@Composable
fun AppNavHost(
    navController: NavHostController = rememberNavController(),
    registry: PluginRegistry = PluginRegistry.Default
) {
    val reduceMotion = LocalReduceMotion.current
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: NavTab.HOME.route
    val isFullscreen = currentRoute.startsWith("details") || currentRoute.startsWith("player") || currentRoute.startsWith("plugin_manager") || currentRoute.startsWith("settings/")

    val navbarVisible = remember { mutableStateOf(true) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val preferencesRepository = remember { com.euthopiar.data.preferences.PreferencesRepository.getInstance(context) }
    val cardScaleMode by preferencesRepository.cardScaleMode.collectAsState(initial = com.euthopiar.data.preferences.CardScaleMode.FLAGSHIP)
    val navbarStyle by preferencesRepository.navbarStyle.collectAsState(initial = com.euthopiar.data.preferences.NavbarStyle.DOCKED)
    val firstRunCompleted by preferencesRepository.firstRunCompleted.collectAsState(initial = null)
    val isAmoledMode by preferencesRepository.amoledMode.collectAsState(initial = true)
    val isUiBlurEnabled by preferencesRepository.uiBlurEnabled.collectAsState(initial = true)
    val glassStyle by preferencesRepository.glassStyle.collectAsState(initial = com.euthopiar.data.preferences.GlassStyle.FROSTED)

    val windowDimensions = com.euthopiar.ui.theme.rememberWindowDimensions()

    val snackbarHostState = remember { AppSnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val snackbarController = remember(snackbarHostState, coroutineScope) {
        AppSnackbarController(snackbarHostState, coroutineScope)
    }

    val tabReselectionEvents = remember { kotlinx.coroutines.flow.MutableSharedFlow<NavTab>(extraBufferCapacity = 1) }
    val navbarHazeState = rememberHazeState()
    val overlayHazeState = rememberHazeState()
    val glassOverlayHostState = remember { GlassOverlayHostState() }
    val liquidBackdropController = com.euthopiar.ui.theme.rememberLiquidBackdropController()

    CompositionLocalProvider(
        LocalNavbarVisible provides navbarVisible,
        LocalNavbarHazeState provides navbarHazeState,
        LocalActiveHazeState provides overlayHazeState,
        LocalGlassOverlayHost provides glassOverlayHostState,
        com.euthopiar.ui.theme.LocalLiquidBackdropController provides liquidBackdropController,
        com.euthopiar.ui.components.LocalCardScaleMode provides cardScaleMode,
        LocalSnackbarController provides snackbarController,
        LocalTabReselection provides tabReselectionEvents,
        com.euthopiar.ui.theme.LocalAmoledMode provides isAmoledMode,
        com.euthopiar.ui.theme.LocalUiBlurEnabled provides isUiBlurEnabled,
        com.euthopiar.ui.theme.LocalGlassStyle provides glassStyle
    ) {
        val profileManager = remember { com.euthopiar.data.profile.ProfileManager.getInstance(context) }
        val activeProfile by profileManager.activeProfile.collectAsState()
        val unlockedProfileIds by profileManager.unlockedProfileIds.collectAsState()
        val isCurrentProfileUnlocked = !activeProfile.isPinLocked || unlockedProfileIds.contains(activeProfile.id)
        var showColdStartSwitcher by remember { mutableStateOf(false) }
        val completedUpdateInstall = remember(context) {
            val installedVersion = com.euthopiar.data.update.AppUpdateManager.getInstance(context).getCurrentVersionName()
            com.euthopiar.data.update.UpdateInstallHandoff.consumeIfInstalled(context, installedVersion)
        }
        if (completedUpdateInstall) {
            com.euthopiar.ui.profile.ProfileGate.chosen = true
        }
        var profileChosen by remember {
            mutableStateOf(com.euthopiar.ui.profile.ProfileGate.chosen || completedUpdateInstall)
        }

        LaunchedEffect(firstRunCompleted, isCurrentProfileUnlocked, profileChosen) {
            when {
                firstRunCompleted == false -> com.euthopiar.ui.splash.AppLaunchCoordinator.notifyDestinationMode(
                    com.euthopiar.ui.splash.LaunchDestinationMode.ONBOARDING
                )
                firstRunCompleted == true && !profileChosen -> com.euthopiar.ui.splash.AppLaunchCoordinator.notifyDestinationMode(
                    com.euthopiar.ui.splash.LaunchDestinationMode.PIN_LOCK
                )
                firstRunCompleted == true && !isCurrentProfileUnlocked -> com.euthopiar.ui.splash.AppLaunchCoordinator.notifyDestinationMode(
                    com.euthopiar.ui.splash.LaunchDestinationMode.PIN_LOCK
                )
                firstRunCompleted == true && isCurrentProfileUnlocked -> com.euthopiar.ui.splash.AppLaunchCoordinator.notifyDestinationMode(
                    com.euthopiar.ui.splash.LaunchDestinationMode.HOME
                )
            }
        }

        if (firstRunCompleted == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            )
            return@CompositionLocalProvider
        }

        var isOnboardingExiting by remember { mutableStateOf(false) }
        val onboardingAlpha by animateFloatAsState(
            targetValue = if (isOnboardingExiting) 0f else 1f,
            animationSpec = if (reduceMotion) {
                snap()
            } else {
                tween(durationMillis = Motion.DurationExit, easing = Motion.EaseOutQuint)
            },
            label = "onboardingExitAlpha"
        )

        if (firstRunCompleted == false) {
            CompositionLocalProvider(LocalActiveHazeState provides null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = onboardingAlpha
                            if (!reduceMotion) {
                                val s = 1f + (1f - onboardingAlpha) * 0.02f
                                scaleX = s
                                scaleY = s
                            }
                        }
                ) {
                    com.euthopiar.ui.onboarding.OnboardingScreen(
                        onComplete = {
                            coroutineScope.launch {
                                isOnboardingExiting = true
                                if (!reduceMotion) {
                                    delay(Motion.DurationExit.toLong())
                                }
                                preferencesRepository.setFirstRunCompleted(true)
                            }
                        }
                    )
                }
            }
            return@CompositionLocalProvider
        }

        if (firstRunCompleted == true && !profileChosen) {
            CompositionLocalProvider(LocalActiveHazeState provides null) {
                com.euthopiar.ui.profile.WhoIsWatchingScreen(
                    onChosen = {
                        com.euthopiar.ui.profile.ProfileGate.chosen = true
                        profileChosen = true
                    }
                )
            }
            return@CompositionLocalProvider
        }

        if (!isCurrentProfileUnlocked) {
            CompositionLocalProvider(LocalActiveHazeState provides null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    DetroitProfileUnlockDialog(
                        profile = activeProfile,
                        onDismissRequest = {
                            activity?.finish()
                        },
                        onUnlocked = {
                            profileManager.unlockProfile(activeProfile.id)
                        },
                        onSwitchProfileClick = {
                            showColdStartSwitcher = true
                        }
                    )

                    if (showColdStartSwitcher) {
                        QuickProfileSwitcherDialog(
                            onDismissRequest = { showColdStartSwitcher = false },
                            onManageProfilesClick = {
                                showColdStartSwitcher = false
                            }
                        )
                    }
                }
            }
            return@CompositionLocalProvider
        }

        val tvManager = remember { com.euthopiar.data.tv.TvCompanionManager.getInstance(context) }
        val tvConnState by tvManager.connectionState.collectAsState()
        val connectedTv by tvManager.connectedTv.collectAsState()
        val tvNowPlaying by tvManager.nowPlaying.collectAsState()
        var showGlobalTvRemoteSheet by remember { mutableStateOf(false) }
        var dismissedPillForTvId by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(tvConnState) {
            if (tvConnState == com.euthopiar.data.tv.TvConnectionState.DISCONNECTED) {
                dismissedPillForTvId = null
            }
        }

        LaunchedEffect(tvManager) {
            tvManager.pairEvents.collect { event ->
                when (event) {
                    is com.euthopiar.data.tv.TvPairEvent.Paired -> {
                        dismissedPillForTvId = null
                        snackbarController.show("Paired with ${event.tv.name}")
                        showGlobalTvRemoteSheet = true
                    }
                    is com.euthopiar.data.tv.TvPairEvent.Failed -> {
                        snackbarController.show(event.message)
                    }
                }
            }
        }

        val showNavRail = windowDimensions.useSideNavigationRail && !isFullscreen
        val showBottomNav = !windowDimensions.useSideNavigationRail && !isFullscreen
        // On TV the rail is a menu that slides over the page on request, so it takes no width.
        val isTV = windowDimensions.isTV
        val tvMenu = remember { TvMenuState() }
        val compactSideRail = windowDimensions.isCompactHeight && !isTV

        val layoutDirection = LocalLayoutDirection.current
        val navBarBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val leftSysInset = WindowInsets.displayCutout.union(WindowInsets.navigationBars)
            .asPaddingValues()
            .calculateLeftPadding(layoutDirection)
        val sideRailStartClearance = if (showNavRail && !isTV) {
            calculateSideRailStartClearance(
                style = navbarStyle,
                isCompactHeight = compactSideRail,
                leftSysInset = leftSysInset
            )
        } else {
            0.dp
        }
        val navBottomClearanceBase = if (navbarStyle == com.euthopiar.data.preferences.NavbarStyle.FLOATING) {
            Dimens.bottomClearanceFloating
        } else {
            Dimens.bottomClearanceDocked
        }
        val navigationLayoutState = NavigationLayoutState(
            hasBottomNav = showBottomNav,
            hasSideRail = showNavRail,
            isRailFloating = showNavRail && navbarStyle == com.euthopiar.data.preferences.NavbarStyle.FLOATING,
            isCompactRail = compactSideRail,
            sideRailStartClearance = sideRailStartClearance,
            bottomNavClearance = navBottomClearanceBase + navBarBottomInset
        )

        val onSelectNavTab: (NavTab) -> Unit = { tab ->
            navbarVisible.value = true
            if (tab == NavTab.HOME) {
                navController.popBackStack(NavTab.HOME.route, inclusive = false)
            } else {
                navController.navigate(tab.route) {
                    popUpTo(navController.graph.startDestinationId) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
        val onReselectNavTab: (NavTab) -> Unit = { tab ->
            navbarVisible.value = true
            val currentDest = navController.currentDestination?.route
            if (currentDest != null && currentDest != tab.route) {
                navController.popBackStack(tab.route, inclusive = false)
            } else {
                coroutineScope.launch {
                    tabReselectionEvents.emit(tab)
                }
            }
        }

        val onTvMenuSelect: (NavTab) -> Unit = { tab ->
            tvMenu.close()
            if (normalizeNavTabRoute(currentRoute) == tab.route) onReselectNavTab(tab) else onSelectNavTab(tab)
        }

        LaunchedEffect(showNavRail) {
            if (showNavRail) {
                navbarVisible.value = true
            }
        }

        val currentAppVersion = remember(context) {
            com.euthopiar.data.update.AppUpdateManager.getInstance(context).getCurrentVersionName()
        }
        val lastSavedVersion by preferencesRepository.lastAppVersion.collectAsState(initial = null)
        val walkthroughCompletedVersion by preferencesRepository.walkthroughCompletedVersion.collectAsState(initial = null)

        DisposableEffect(navController) {
            WalkthroughCoordinator.instance.navigationHandler = { route ->
                if (route == "home" || route == NavTab.HOME.route) {
                    navController.popBackStack(NavTab.HOME.route, inclusive = false)
                } else {
                    navController.navigateSafely(route)
                }
            }
            onDispose {
                WalkthroughCoordinator.instance.navigationHandler = null
            }
        }

        LaunchedEffect(firstRunCompleted, lastSavedVersion, walkthroughCompletedVersion, activeProfile.isKids) {
            if (firstRunCompleted != true) return@LaunchedEffect
            if (activeProfile.isKids) return@LaunchedEffect
            val lastVer = lastSavedVersion ?: return@LaunchedEffect
            val completedVer = walkthroughCompletedVersion ?: return@LaunchedEffect

            if (completedVer.isNotBlank()) return@LaunchedEffect

            val coordinator = WalkthroughCoordinator.instance
            if (!coordinator.isActive) {
                val isFreshInstall = lastVer.isBlank()
                if (isFreshInstall) {
                    // Sources are added automatically, so never trap the user in the tour: keep Skip enabled.
                    coordinator.start(isFreshInstall = false)
                } else {
                    // Existing installation updated to a newer version: do not show the walkthrough
                    preferencesRepository.setWalkthroughCompletedVersion(currentAppVersion)
                }
            }
        }

        CompositionLocalProvider(
            LocalNavigationLayout provides navigationLayoutState,
            LocalWindowDimensions provides windowDimensions
        ) {
            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .onKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                            if (navController.previousBackStackEntry != null) {
                                navController.popBackStack()
                                true
                            } else {
                                false
                            }
                        } else {
                            false
                        }
                    },
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0)
            ) { innerPadding ->
                val isLowEndDevice = remember(context) { context.isLowEndHardware() }
                val captureLiquidBackdrop = isUiBlurEnabled &&
                    glassStyle == com.euthopiar.data.preferences.GlassStyle.LIQUID &&
                    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                    !isLowEndDevice
                val visibleEntries by navController.visibleEntries.collectAsState()
                val isSelfManagedInTree = currentRoute == NavTab.HOME.route ||
                    normalizeNavTabRoute(currentRoute) == NavTab.LIBRARY.route ||
                    isFullscreen ||
                    visibleEntries.any {
                        val r = it.destination.route
                        r == NavTab.HOME.route ||
                            normalizeNavTabRoute(r) == NavTab.LIBRARY.route ||
                            (r != null && (r.startsWith("details") || r.startsWith("player") || r.startsWith("plugin_manager") || r.startsWith("settings/")))
                    }
                val isLiquidStyleActive = glassStyle == com.euthopiar.data.preferences.GlassStyle.LIQUID
                val isRtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .hazeSource(state = overlayHazeState)
                            .then(
                                if (isTV) {
                                    Modifier.tvRemoteNavigation(tvMenu, currentRoute, menuAvailable = showNavRail, onTvMenuSelect)
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                    NavHost(
                        navController = navController,
                        startDestination = NavTab.HOME.route,
                        modifier = Modifier
                            .fillMaxSize()
                            .liquidBackdropSource(liquidBackdropController, active = captureLiquidBackdrop && !isSelfManagedInTree),
                        enterTransition = {
                            EuthopiarNavTransitions.tabEnter(
                                fromRoute = initialState.destination.route,
                                toRoute = targetState.destination.route,
                                reduceMotion = reduceMotion,
                                isLiquidGlass = isLiquidStyleActive,
                                isRtl = isRtl
                            )
                        },
                        exitTransition = {
                            EuthopiarNavTransitions.tabExit(
                                fromRoute = initialState.destination.route,
                                toRoute = targetState.destination.route,
                                reduceMotion = reduceMotion,
                                isLiquidGlass = isLiquidStyleActive,
                                isRtl = isRtl
                            )
                        },
                        popEnterTransition = {
                            EuthopiarNavTransitions.tabEnter(
                                fromRoute = initialState.destination.route,
                                toRoute = targetState.destination.route,
                                reduceMotion = reduceMotion,
                                isLiquidGlass = isLiquidStyleActive,
                                isRtl = isRtl
                            )
                        },
                        popExitTransition = {
                            EuthopiarNavTransitions.tabExit(
                                fromRoute = initialState.destination.route,
                                toRoute = targetState.destination.route,
                                reduceMotion = reduceMotion,
                                isLiquidGlass = isLiquidStyleActive,
                                isRtl = isRtl
                            )
                        }
                    ) {
            composable(
                route = NavTab.HOME.route,
                enterTransition = {
                    EuthopiarNavTransitions.tabEnter(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                exitTransition = {
                    EuthopiarNavTransitions.tabExit(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                popEnterTransition = {
                    EuthopiarNavTransitions.tabEnter(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                popExitTransition = {
                    EuthopiarNavTransitions.tabExit(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                }
            ) {
                HomeScreen(
                    registry = registry,
                    liquidBackdropController = if (captureLiquidBackdrop) liquidBackdropController else null,
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(state = navbarHazeState),
                    onMediaClick = { item: MediaItem ->
                        navController.navigateSafely(
                            buildDetailsRoute(
                                mediaId = item.id,
                                provider = item.provider,
                                type = item.type.name,
                                title = item.title,
                                posterUrl = item.posterUrl ?: item.backdropUrl,
                                logoUrl = item.logoUrl
                            )
                        )
                    },
                    onContinueWatchingClick = { item ->
                        val isTv = item.mediaType != "LIVE_TV" && (item.mediaType == "TV_SERIES" || item.mediaType == "ANIME" || (item.mediaType == null && item.seasonNumber != null && item.seasonNumber > 0 && item.episodeNumber != null))
                        val typeStr = if (isTv) (item.mediaType ?: "TV_SERIES") else (item.mediaType ?: "MOVIE")
                        val epData = item.episodeData ?: if (isTv) "${item.mediaId}:${item.seasonNumber ?: 1}:${item.episodeNumber ?: 1}" else item.mediaId
                        val season = if (isTv) (item.seasonNumber ?: 1) else 0
                        val episode = if (isTv) (item.episodeNumber ?: 1) else 0
                        navController.navigateSafely(
                            buildPlayerRoute(
                                mediaId = item.mediaId,
                                provider = item.provider,
                                type = typeStr,
                                episodeData = epData,
                                mediaTitle = item.title,
                                episodeTitle = if (isTv) item.episodeTitle else null,
                                season = season,
                                episode = episode
                            )
                        )
                    },
                    onPlayHero = { item, history ->
                        val isTv = item.type != com.euthopiar.core.model.MediaType.LIVE_TV &&
                            history?.mediaType != "LIVE_TV" &&
                            (item.type == com.euthopiar.core.model.MediaType.TV_SERIES ||
                            item.type == com.euthopiar.core.model.MediaType.ANIME ||
                            history?.mediaType == "TV_SERIES" ||
                            history?.mediaType == "ANIME" ||
                            (history?.seasonNumber != null && history.seasonNumber > 0))
                        val typeStr = if (isTv) (history?.mediaType ?: item.type.name) else "MOVIE"
                        val epData = history?.episodeData ?: if (isTv) "${item.id}:${history?.seasonNumber ?: 1}:${history?.episodeNumber ?: 1}" else item.id
                        val season = if (isTv) (history?.seasonNumber ?: 1) else 0
                        val episode = if (isTv) (history?.episodeNumber ?: 1) else 0
                        val title = history?.title?.ifBlank { item.title } ?: item.title
                        navController.navigateSafely(
                            buildPlayerRoute(
                                mediaId = item.id,
                                provider = history?.provider ?: item.provider,
                                type = typeStr,
                                episodeData = epData,
                                mediaTitle = title,
                                episodeTitle = if (isTv) history?.episodeTitle else null,
                                season = season,
                                episode = episode
                            )
                        )
                    },
                    onNavigateToPluginManager = {
                        navController.navigateSafely("settings/plugins")
                    },
                    onPlayGame = { event, option -> navController.navigateSafely(buildGamePlayerRoute(event, option)) },
                    onNavigateToSports = {
                        navController.navigate(NavTab.SPORTS.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }

            composable(
                route = NavTab.SPORTS.route,
                enterTransition = { EuthopiarNavTransitions.tabEnter(fromRoute = initialState.destination.route, toRoute = targetState.destination.route, reduceMotion = reduceMotion, isLiquidGlass = isLiquidStyleActive, isRtl = isRtl) },
                exitTransition = { EuthopiarNavTransitions.tabExit(fromRoute = initialState.destination.route, toRoute = targetState.destination.route, reduceMotion = reduceMotion, isLiquidGlass = isLiquidStyleActive, isRtl = isRtl) },
                popEnterTransition = { EuthopiarNavTransitions.tabEnter(fromRoute = initialState.destination.route, toRoute = targetState.destination.route, reduceMotion = reduceMotion, isLiquidGlass = isLiquidStyleActive, isRtl = isRtl) },
                popExitTransition = { EuthopiarNavTransitions.tabExit(fromRoute = initialState.destination.route, toRoute = targetState.destination.route, reduceMotion = reduceMotion, isLiquidGlass = isLiquidStyleActive, isRtl = isRtl) }
            ) {
                com.euthopiar.ui.sports.SportsScreen(
                    modifier = Modifier.fillMaxSize().hazeSource(state = navbarHazeState),
                    onManageSources = { navController.navigateSafely("sports/sources") },
                    onPlayGame = { event, option -> navController.navigateSafely(buildGamePlayerRoute(event, option)) },
                    onManageAddons = { navController.navigateSafely("settings/plugins") }
                )
            }

            composable(
                route = NavTab.SEARCH.route,
                enterTransition = {
                    EuthopiarNavTransitions.tabEnter(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                exitTransition = {
                    EuthopiarNavTransitions.tabExit(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                popEnterTransition = {
                    EuthopiarNavTransitions.tabEnter(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                popExitTransition = {
                    EuthopiarNavTransitions.tabExit(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                }
            ) {
                SearchScreen(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(state = navbarHazeState),
                    onMediaClick = { item: MediaItem ->
                        navController.navigateSafely(
                            buildDetailsRoute(
                                mediaId = item.id,
                                provider = item.provider,
                                type = item.type.name,
                                title = item.title,
                                posterUrl = item.posterUrl ?: item.backdropUrl,
                                logoUrl = item.logoUrl
                            )
                        )
                    },
                    onPlayMedia = { item: MediaItem ->
                        val isTv = item.type != com.euthopiar.core.model.MediaType.LIVE_TV &&
                            (item.type == com.euthopiar.core.model.MediaType.TV_SERIES || item.type == com.euthopiar.core.model.MediaType.ANIME)
                        val typeStr = item.type.name
                        val epData = if (isTv) "${item.id}:1:1" else item.id
                        navController.navigateSafely(
                            buildPlayerRoute(
                                mediaId = item.id,
                                provider = item.provider,
                                type = typeStr,
                                episodeData = epData,
                                mediaTitle = item.title,
                                episodeTitle = null,
                                season = if (isTv) 1 else -1,
                                episode = if (isTv) 1 else -1
                            )
                        )
                    },
                    onNavigateToPluginManager = {
                        navController.navigateSafely("settings/plugins")
                    }
                )
            }

            composable(
                route = "details/{mediaId}?provider={provider}&type={type}&depth={depth}&title={title}&posterUrl={posterUrl}&logoUrl={logoUrl}",
                arguments = listOf(
                    navArgument("mediaId") { type = NavType.StringType },
                    navArgument("provider") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("type") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("depth") { type = NavType.IntType; defaultValue = 1 },
                    navArgument("title") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("posterUrl") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("logoUrl") { type = NavType.StringType; nullable = true; defaultValue = null }
                ),
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) { backStackEntry ->
                val rawMediaId = backStackEntry.arguments?.getString("mediaId") ?: return@composable
                val mediaId = safeDecode(rawMediaId)
                val provider = backStackEntry.arguments?.getString("provider")
                val type = backStackEntry.arguments?.getString("type")
                val depth = backStackEntry.arguments?.getInt("depth") ?: 1
                val rawTitle = backStackEntry.arguments?.getString("title")
                val initialTitle = rawTitle?.takeIf { it.isNotBlank() }
                val rawPosterUrl = backStackEntry.arguments?.getString("posterUrl")
                val initialPosterUrl = rawPosterUrl?.takeIf { it.isNotBlank() }
                val rawLogoUrl = backStackEntry.arguments?.getString("logoUrl")
                val initialLogoUrl = rawLogoUrl?.takeIf { it.isNotBlank() }
                MediaDetailsScreen(
                    mediaId = mediaId,
                    provider = provider,
                    type = type,
                    initialTitle = initialTitle,
                    initialPosterUrl = initialPosterUrl,
                    initialLogoUrl = initialLogoUrl,
                    depth = depth,
                    onBack = {
                        val currentEntry = navController.currentBackStackEntry
                        if (currentEntry != null && currentEntry.lifecycle.currentState != Lifecycle.State.RESUMED) {
                            return@MediaDetailsScreen
                        }
                        if (!navController.popBackStack()) {
                            navController.navigateSafely("home") {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    onCloseToRoot = {
                        navController.popBackStack(navController.graph.startDestinationId, inclusive = false)
                    },
                    onNavigateToMedia = { rec ->
                        val p = rec.provider ?: provider ?: "tmdb"
                        navController.navigateSafely(
                            buildDetailsRoute(
                                mediaId = rec.id,
                                provider = p,
                                type = rec.type.name,
                                depth = depth + 1,
                                title = rec.title,
                                posterUrl = rec.posterUrl ?: rec.backdropUrl,
                                logoUrl = rec.logoUrl
                            )
                        )
                    },
                    onPlayMedia = { detail, episode ->
                        val prov = detail.provider ?: provider ?: "tmdb"
                        val firstEp = detail.episodes.firstOrNull()
                        val isTv = detail.type != com.euthopiar.core.model.MediaType.LIVE_TV &&
                            (firstEp == null || firstEp.seasonNumber > 0) &&
                            (detail.type == com.euthopiar.core.model.MediaType.TV_SERIES || detail.type == com.euthopiar.core.model.MediaType.ANIME)
                        val season = if (isTv) (episode?.seasonNumber ?: 1) else -1
                        val epNum = if (isTv) (episode?.episodeNumber ?: 1) else -1
                        val rawEpData = if (isTv) episode?.data else (firstEp?.data ?: episode?.data)
                        val epData = if (isTv) {
                            if (!rawEpData.isNullOrBlank() && rawEpData.contains(":")) rawEpData else "${detail.id}:$season:$epNum"
                        } else {
                            rawEpData ?: detail.id
                        }
                        val epTitle = if (isTv) (episode?.title ?: "") else ""
                        navController.navigateSafely(
                            buildPlayerRoute(
                                mediaId = detail.id,
                                provider = prov,
                                type = detail.type.name,
                                episodeData = epData,
                                mediaTitle = detail.title,
                                episodeTitle = epTitle,
                                season = season,
                                episode = epNum
                            )
                        )
                    },
                    onNavigateToPluginManager = {
                        navController.navigateSafely("settings/plugins")
                    }
                )
            }

            composable(
                route = "player/{mediaId}?provider={provider}&type={type}&episodeData={episodeData}&mediaTitle={mediaTitle}&episodeTitle={episodeTitle}&season={season}&episode={episode}&directUrl={directUrl}&directHeaders={directHeaders}",
                arguments = listOf(
                    navArgument("mediaId") { type = NavType.StringType },
                    navArgument("provider") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("type") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("episodeData") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("mediaTitle") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("episodeTitle") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("season") { type = NavType.IntType; defaultValue = 0 },
                    navArgument("episode") { type = NavType.IntType; defaultValue = 0 },
                    navArgument("directUrl") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("directHeaders") { type = NavType.StringType; nullable = true; defaultValue = null }
                ),
                enterTransition = { fadeIn(animationSpec = tween(200)) },
                exitTransition = { fadeOut(animationSpec = tween(200)) },
                popEnterTransition = { fadeIn(animationSpec = tween(200)) },
                popExitTransition = { fadeOut(animationSpec = tween(200)) }
            ) { backStackEntry ->
                val rawMediaId = backStackEntry.arguments?.getString("mediaId") ?: return@composable
                val mediaId = safeDecode(rawMediaId)
                val provider = backStackEntry.arguments?.getString("provider")
                val type = backStackEntry.arguments?.getString("type")
                val rawEpData = backStackEntry.arguments?.getString("episodeData")
                val episodeData = rawEpData?.takeIf { it.isNotBlank() }
                val rawTitle = backStackEntry.arguments?.getString("mediaTitle")
                val mediaTitle = rawTitle?.takeIf { it.isNotBlank() }
                val isTv = type == "TV_SERIES" || type == "ANIME"
                val rawEpTitle = backStackEntry.arguments?.getString("episodeTitle")
                val episodeTitle = if (isTv) rawEpTitle?.takeIf { it.isNotBlank() } else null
                val rawSeason = backStackEntry.arguments?.getInt("season") ?: 0
                val rawEpisode = backStackEntry.arguments?.getInt("episode") ?: 0
                val season = if (isTv && rawSeason > 0) rawSeason else null
                val episode = if (isTv && rawEpisode > 0) rawEpisode else null

                PlayerScreen(
                    mediaId = mediaId,
                    provider = provider,
                    type = type,
                    episodeData = episodeData,
                    mediaTitle = mediaTitle,
                    episodeTitle = episodeTitle,
                    initialSeason = season,
                    initialEpisode = episode,
                    directStreamUrl = backStackEntry.arguments?.getString("directUrl")?.takeIf { it.isNotBlank() },
                    directStreamHeaders = backStackEntry.arguments?.getString("directHeaders")?.takeIf { it.isNotBlank() }?.let { raw ->
                        runCatching {
                            val json = org.json.JSONObject(raw)
                            json.keys().asSequence().associateWith { key -> json.getString(key) }
                        }.getOrDefault(emptyMap())
                    } ?: emptyMap(),
                    onBack = {
                        val currentEntry = navController.currentBackStackEntry
                        if (currentEntry != null && currentEntry.lifecycle.currentState != Lifecycle.State.RESUMED) {
                            return@PlayerScreen
                        }
                        val popped = navController.popBackStack()
                        if (!popped) {
                            navController.navigateSafely(NavTab.HOME.route) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    },
                    onNavigateToPluginManager = { navController.navigateSafely("settings/plugins") }
                )
            }

            composable(
                route = NavTab.LIBRARY.route,
                enterTransition = {
                    EuthopiarNavTransitions.tabEnter(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                exitTransition = {
                    EuthopiarNavTransitions.tabExit(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                popEnterTransition = {
                    EuthopiarNavTransitions.tabEnter(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                popExitTransition = {
                    EuthopiarNavTransitions.tabExit(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                }
            ) {
                com.euthopiar.ui.library.LibraryScreen(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(state = navbarHazeState),
                    onMediaClick = { mediaId, type, prov ->
                        val providerName = prov ?: registry.activePlugin.value.name
                        navController.navigateSafely(
                            buildDetailsRoute(
                                mediaId = mediaId,
                                provider = providerName,
                                type = type.name
                            )
                        )
                    },
                    onPlayMedia = { mediaId, title, epTitle, season, episode, type, prov, epData ->
                        val providerName = prov ?: registry.activePlugin.value.name
                        val isTv = type == com.euthopiar.core.model.MediaType.TV_SERIES || type == com.euthopiar.core.model.MediaType.ANIME
                        val streamEpData = if (isTv) {
                            if (!epData.isNullOrBlank() && epData.contains(":")) epData else "$mediaId:${season ?: 1}:${episode ?: 1}"
                        } else {
                            epData ?: mediaId
                        }
                        val s = if (isTv) (season ?: 1) else 0
                        val ep = if (isTv) (episode ?: 1) else 0
                        navController.navigateSafely(
                            buildPlayerRoute(
                                mediaId = mediaId,
                                provider = providerName,
                                type = type.name,
                                episodeData = streamEpData,
                                mediaTitle = title,
                                episodeTitle = if (isTv) epTitle else null,
                                season = s,
                                episode = ep
                            )
                        )
                    },
                    onPlayDownload = { downloadItem ->
                        val epData = downloadItem.episodeId ?: downloadItem.id
                        val typeStr = if (downloadItem.isTvSeries) "TV_SERIES" else "MOVIE"
                        val prov = downloadItem.provider ?: "Offline"
                        val s = if (downloadItem.isTvSeries) (downloadItem.seasonNumber ?: 1) else 0
                        val ep = if (downloadItem.isTvSeries) (downloadItem.episodeNumber ?: 1) else 0
                        navController.navigateSafely(
                            buildPlayerRoute(
                                mediaId = downloadItem.mediaId,
                                provider = prov,
                                type = typeStr,
                                episodeData = epData,
                                mediaTitle = downloadItem.title,
                                episodeTitle = downloadItem.subtitle,
                                season = s,
                                episode = ep
                            )
                        )
                    },
                    onExploreClick = {
                        navController.navigateSafely(NavTab.HOME.route) {
                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }

            composable(
                route = "${NavTab.LIBRARY.route}?filter={filter}",
                arguments = listOf(
                    navArgument("filter") { type = NavType.StringType; nullable = true; defaultValue = null }
                ),
                enterTransition = {
                    EuthopiarNavTransitions.tabEnter(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                exitTransition = {
                    EuthopiarNavTransitions.tabExit(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                popEnterTransition = {
                    EuthopiarNavTransitions.tabEnter(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                popExitTransition = {
                    EuthopiarNavTransitions.tabExit(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                }
            ) { backStackEntry ->
                val filterArg = backStackEntry.arguments?.getString("filter")
                val initialFilter = when (filterArg?.lowercase()) {
                    "downloads" -> com.euthopiar.ui.library.LibraryFilter.DOWNLOADS
                    "watchlist" -> com.euthopiar.ui.library.LibraryFilter.WATCHLIST
                    "history" -> com.euthopiar.ui.library.LibraryFilter.HISTORY
                    "favorites" -> com.euthopiar.ui.library.LibraryFilter.FAVORITES
                    else -> null
                }
                com.euthopiar.ui.library.LibraryScreen(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(state = navbarHazeState),
                    onMediaClick = { mediaId, type, prov ->
                        val providerName = prov ?: registry.activePlugin.value.name
                        navController.navigateSafely(
                            buildDetailsRoute(
                                mediaId = mediaId,
                                provider = providerName,
                                type = type.name
                            )
                        )
                    },
                    onPlayMedia = { mediaId, title, epTitle, season, episode, type, prov, epData ->
                        val providerName = prov ?: registry.activePlugin.value.name
                        val isTv = type == com.euthopiar.core.model.MediaType.TV_SERIES || type == com.euthopiar.core.model.MediaType.ANIME
                        val streamEpData = if (isTv) {
                            if (!epData.isNullOrBlank() && epData.contains(":")) epData else "$mediaId:${season ?: 1}:${episode ?: 1}"
                        } else {
                            epData ?: mediaId
                        }
                        val s = if (isTv) (season ?: 1) else 0
                        val ep = if (isTv) (episode ?: 1) else 0
                        navController.navigateSafely(
                            buildPlayerRoute(
                                mediaId = mediaId,
                                provider = providerName,
                                type = type.name,
                                episodeData = streamEpData,
                                mediaTitle = title,
                                episodeTitle = if (isTv) epTitle else null,
                                season = s,
                                episode = ep
                            )
                        )
                    },
                    onPlayDownload = { downloadItem ->
                        val epData = downloadItem.episodeId ?: downloadItem.id
                        val typeStr = if (downloadItem.isTvSeries) "TV_SERIES" else "MOVIE"
                        val prov = downloadItem.provider ?: "Offline"
                        val s = if (downloadItem.isTvSeries) (downloadItem.seasonNumber ?: 1) else 0
                        val ep = if (downloadItem.isTvSeries) (downloadItem.episodeNumber ?: 1) else 0
                        navController.navigateSafely(
                            buildPlayerRoute(
                                mediaId = downloadItem.mediaId,
                                provider = prov,
                                type = typeStr,
                                episodeData = epData,
                                mediaTitle = downloadItem.title,
                                episodeTitle = downloadItem.subtitle,
                                season = s,
                                episode = ep
                            )
                        )
                    },
                    onExploreClick = {
                        navController.navigateSafely(NavTab.HOME.route) {
                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    initialFilter = initialFilter
                )
            }

            composable("downloads") {
                LaunchedEffect(Unit) {
                    navController.navigate("${NavTab.LIBRARY.route}?filter=downloads") {
                        popUpTo("downloads") { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }

            composable(
                route = NavTab.PROFILE.route,
                enterTransition = {
                    EuthopiarNavTransitions.tabEnter(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                exitTransition = {
                    EuthopiarNavTransitions.tabExit(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                popEnterTransition = {
                    EuthopiarNavTransitions.tabEnter(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                popExitTransition = {
                    EuthopiarNavTransitions.tabExit(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                }
            ) {
                com.euthopiar.ui.profile.ProfileScreen(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(state = navbarHazeState),
                    onNavigateToPage = { route -> navController.navigateSafely(route) }
                )
            }

            composable(
                route = "settings",
                enterTransition = {
                    EuthopiarNavTransitions.tabEnter(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                exitTransition = {
                    EuthopiarNavTransitions.tabExit(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                popEnterTransition = {
                    EuthopiarNavTransitions.tabEnter(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                },
                popExitTransition = {
                    EuthopiarNavTransitions.tabExit(
                        fromRoute = initialState.destination.route,
                        toRoute = targetState.destination.route,
                        reduceMotion = reduceMotion,
                        isLiquidGlass = isLiquidStyleActive,
                        isRtl = isRtl
                    )
                }
            ) {
                com.euthopiar.ui.profile.ProfileScreen(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(state = navbarHazeState),
                    onNavigateToPage = { route -> navController.navigateSafely(route) }
                )
            }

            composable(
                route = "settings/playback",
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) {
                com.euthopiar.ui.settings.pages.PlaybackSettingsPage(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = "settings/appearance",
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) {
                com.euthopiar.ui.settings.pages.AppearanceSettingsPage(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = "settings/integrations",
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) {
                com.euthopiar.ui.settings.pages.IntegrationsSettingsPage(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = "settings/tv_companion",
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) {
                com.euthopiar.ui.settings.pages.TvCompanionSettingsPage(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = "settings/custom_links",
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) {
                com.euthopiar.ui.settings.CustomLinksScreen(
                    onPlayStream = { title, url ->
                        val playerRoute = buildPlayerRoute(
                            mediaId = url,
                            provider = "Custom M3U8",
                            type = "LIVE_TV",
                            episodeData = url,
                            mediaTitle = title
                        )
                        navController.navigateSafely(
                            playerRoute + "&directUrl=" + rfc3986Encode(url)
                        )
                    }
                )
            }

            composable(
                route = "settings/plugins",
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) {
                com.euthopiar.ui.settings.pages.PluginsSettingsPage(
                    onBack = { navController.popBackStack() },
                    onNavigateToRepo = { repoRoute -> navController.navigateSafely(repoRoute) }
                )
            }

            composable(
                route = "settings/plugins/repo/{encodedRepoUrl}",
                arguments = listOf(
                    androidx.navigation.navArgument("encodedRepoUrl") {
                        type = androidx.navigation.NavType.StringType
                    }
                ),
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) { backStackEntry ->
                val encodedUrl = backStackEntry.arguments?.getString("encodedRepoUrl") ?: ""
                val decodedUrl = try {
                    java.net.URLDecoder.decode(encodedUrl, "UTF-8")
                } catch (_: Exception) {
                    encodedUrl
                }
                com.euthopiar.ui.settings.pages.RepoPluginsScreen(
                    repoUrl = decodedUrl,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = "settings/storage",
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) {
                com.euthopiar.ui.settings.pages.StorageSettingsPage(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = "settings/home_categories",
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) {
                com.euthopiar.ui.settings.pages.HomeCategoriesPage(onBack = { navController.popBackStack() })
            }

            composable(
                route = "settings/tune_up",
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) {
                com.euthopiar.ui.settings.pages.TuneUpSettingsPage(onBack = { navController.popBackStack() })
            }

            composable(
                route = "settings/vpn",
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) {
                com.euthopiar.ui.settings.pages.VpnSettingsPage(onBack = { navController.popBackStack() })
            }

            composable(
                route = "settings/updates",
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) {
                com.euthopiar.ui.settings.pages.UpdateSettingsPage(
                    onBack = { navController.popBackStack() },
                    onNavigateHome = {
                        navController.navigate("home") {
                            popUpTo(navController.graph.startDestinationId) {
                                inclusive = false
                            }
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(
                route = "settings/admin",
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) {
                com.euthopiar.ui.settings.pages.OwnerAdminPage(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = "settings/about",
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) {
                com.euthopiar.ui.settings.pages.AboutSettingsPage(
                    onBack = { navController.popBackStack() },
                    onNavigateToUpdates = { navController.navigateSafely("settings/updates") }
                )
            }

            composable(
                route = "sports/sources",
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) {
                com.euthopiar.ui.sports.SportsSourcesScreen(onBack = { navController.popBackStack() })
            }

            composable(
                route = "plugin_manager",
                enterTransition = { EuthopiarNavTransitions.lateralPushEnter(reduceMotion) },
                exitTransition = { EuthopiarNavTransitions.lateralPushExit(reduceMotion) },
                popEnterTransition = { EuthopiarNavTransitions.lateralPopEnter(reduceMotion) },
                popExitTransition = { EuthopiarNavTransitions.lateralPopExit(reduceMotion) }
            ) {
                com.euthopiar.ui.settings.PluginManagerScreen(
                    onBack = { navController.popBackStack() }
                )
            }
                }

            androidx.activity.compose.BackHandler(enabled = tvMenu.isOpen) { tvMenu.close() }
            if (tvMenu.isOpen) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)))
            }

            if (showNavRail) {
                FrostedNavigationRail(
                    // On TV the filled tab is the one the remote is on.
                    currentRoute = tvMenu.highlighted?.route ?: currentRoute,
                    style = navbarStyle,
                    isCompactHeight = compactSideRail,
                    isVisible = if (isTV) tvMenu.isOpen else navbarVisible.value,
                    canHide = isTV,
                    onTabSelected = if (isTV) onTvMenuSelect else onSelectNavTab,
                    onTabReselected = if (isTV) onTvMenuSelect else onReselectNavTab,
                    // The remote drives the menu through tvMenu; its tabs must not catch stray focus.
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .then(if (isTV) Modifier.touchOnly() else Modifier)
                )
            }

            if (showBottomNav) {
                FloatingNavbar(
                    currentRoute = currentRoute,
                    style = navbarStyle,
                    onTabSelected = onSelectNavTab,
                    onTabReselected = onReselectNavTab,
                    isVisible = navbarVisible.value,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
                    }

            val snackbarLiftTarget = if (showBottomNav && navbarVisible.value) 1f else 0f
            val snackbarLiftProgress by animateFloatAsState(
                targetValue = snackbarLiftTarget,
                animationSpec = when {
                    reduceMotion -> snap()
                    snackbarLiftTarget > 0.5f -> tween(durationMillis = Motion.DurationEnter, easing = Motion.EaseOutQuint)
                    else -> tween(durationMillis = Motion.DurationExit, easing = Motion.EaseOutQuint)
                },
                label = "snackbarLiftProgress"
            )
            val snackbarExtraLiftPx = with(LocalDensity.current) {
                (navBottomClearanceBase - Dimens.spacing16).coerceAtLeast(0.dp).toPx()
            }

            AppSnackbarHost(
                hostState = snackbarHostState,
                bottomPadding = Dimens.spacing16,
                modifier = Modifier
                    .zIndex(180f)
                    .graphicsLayer {
                        translationY = -(snackbarLiftProgress * snackbarExtraLiftPx)
                    }
            )

            val activeConnectedTv = connectedTv
            val showTvQuickPill = activeConnectedTv != null &&
                tvConnState == com.euthopiar.data.tv.TvConnectionState.CONNECTED &&
                !currentRoute.startsWith("player") &&
                currentRoute != "settings/tv_companion" &&
                dismissedPillForTvId != activeConnectedTv.id

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(175f)
                    .padding(horizontal = Dimens.spacing16),
                contentAlignment = Alignment.BottomCenter
            ) {
                AnimatedVisibility(
                    visible = showTvQuickPill,
                    enter = if (reduceMotion) fadeIn(tween(0)) else fadeIn(tween(Motion.DurationEnter)) + slideInVertically(tween(Motion.DurationEnter)) { it / 2 },
                    exit = if (reduceMotion) fadeOut(tween(0)) else fadeOut(tween(Motion.DurationExit)) + slideOutVertically(tween(Motion.DurationExit)) { it / 2 },
                    modifier = Modifier
                        .padding(bottom = Dimens.spacing12 + navBarBottomInset)
                        .graphicsLayer {
                            translationY = -(snackbarLiftProgress * snackbarExtraLiftPx)
                        }
                ) {
                    if (activeConnectedTv != null) {
                        TvQuickRemotePill(
                            tvName = activeConnectedTv.name,
                            nowPlaying = tvNowPlaying,
                            hazeState = overlayHazeState,
                            isAmoled = isAmoledMode,
                            onOpenRemote = { showGlobalTvRemoteSheet = true },
                            onTogglePlayPause = {
                                tvManager.sendCommandAsync(
                                    com.euthopiar.data.tv.TvRemoteCommand(command = "play_pause")
                                )
                            },
                            onDismiss = { dismissedPillForTvId = activeConnectedTv.id }
                        )
                    }
                }
            }

            if (showGlobalTvRemoteSheet) {
                com.euthopiar.ui.tv.TvCompanionSheet(
                    onDismiss = { showGlobalTvRemoteSheet = false }
                )
            }

            SpotlightWalkthroughOverlay(
                coordinator = WalkthroughCoordinator.instance,
                hazeState = overlayHazeState,
                modifier = Modifier.zIndex(190f)
            )

            GlassOverlayHostLayer(
                hostState = glassOverlayHostState,
                hazeState = overlayHazeState,
                modifier = Modifier.zIndex(200f)
            )
        }
    }
        }
    }
}

@Composable
private fun TvQuickRemotePill(
    tvName: String,
    nowPlaying: com.euthopiar.data.tv.TvNowPlayingState?,
    hazeState: dev.chrisbanes.haze.HazeState,
    isAmoled: Boolean,
    onOpenRemote: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onDismiss: () -> Unit
) {
    val pillShape = RoundedCornerShape(999.dp)
    val npTitle = nowPlaying?.title?.takeIf { it.isNotBlank() }
    val epTag = com.euthopiar.data.tv.TvCompanionProtocol.formatEpisodeTag(
        nowPlaying?.seasonNumber,
        nowPlaying?.episodeNumber
    )
    val subtitle = when {
        npTitle != null && epTag != null -> "$npTitle · $epTag"
        npTitle != null -> npTitle
        else -> "Tap for remote"
    }

    Row(
        modifier = Modifier
            .widthIn(max = 340.dp)
            .euthopiarGlassCard(
                shape = pillShape,
                hazeState = hazeState,
                isAmoled = isAmoled,
                useSpecularBrush = true
            )
            .border(
                width = 0.75.dp,
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.16f),
                shape = pillShape
            )
            .pressable(scaleDown = 0.98f, onClick = onOpenRemote)
            .padding(start = Dimens.spacing16, end = Dimens.spacing8, top = Dimens.spacing8, bottom = Dimens.spacing8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.spacing8)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(EuthopiarColors.Success, CircleShape)
        )
        Column(
            modifier = Modifier.weight(1f, fill = false)
        ) {
            Text(
                text = tvName,
                style = AppTypography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = androidx.compose.ui.graphics.Color.White,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = AppTypography.labelSmall,
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
        if (npTitle != null && nowPlaying != null) {
            IconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = if (nowPlaying.isPlaying) {
                        com.euthopiar.ui.icons.LucideIcons.Pause
                    } else {
                        com.euthopiar.ui.icons.LucideIcons.Play
                    },
                    contentDescription = if (nowPlaying.isPlaying) "Pause TV" else "Resume TV",
                    tint = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "Hide TV pill",
                tint = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.68f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun PlaceholderScreen(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = Dimens.spacing24, vertical = Dimens.spacing24)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = AppTypography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(Dimens.spacing8))
            Text(
                text = subtitle,
                style = AppTypography.bodyMedium,
                color = TextTertiary
            )
        }
    }
}

internal fun rfc3986Encode(value: String): String =
    URLEncoder.encode(value, "UTF-8").replace("+", "%20")

internal fun safeDoubleEncode(value: String): String {
    return rfc3986Encode(rfc3986Encode(value))
}

internal fun safeDecode(value: String): String {
    return try {
        val sanitized = value.replace("+", "%2B")
        URLDecoder.decode(sanitized, "UTF-8")
    } catch (_: Exception) {
        value
    }
}

internal fun buildDetailsRoute(
    mediaId: String,
    provider: String? = null,
    type: String? = null,
    depth: Int = 1,
    title: String? = null,
    posterUrl: String? = null,
    logoUrl: String? = null
): String {
    val safeId = mediaId.trim().ifBlank { "unknown" }
    val encodedId = safeDoubleEncode(safeId)
    val prov = if (provider.isNullOrBlank()) "tmdb" else provider
    val encodedProv = rfc3986Encode(prov)
    val typeStr = type ?: "MOVIE"
    val encodedTitle = title?.let { rfc3986Encode(it) } ?: ""
    val posterQuery = if (!posterUrl.isNullOrBlank()) "&posterUrl=${rfc3986Encode(posterUrl)}" else ""
    val logoQuery = if (!logoUrl.isNullOrBlank()) "&logoUrl=${rfc3986Encode(logoUrl)}" else ""
    return "details/$encodedId?provider=$encodedProv&type=$typeStr&depth=$depth&title=$encodedTitle$posterQuery$logoQuery"
}

/** Opens a game as live TV. The player looks up the listing's streams itself and can switch between them. */
internal fun buildGamePlayerRoute(
    event: com.euthopiar.ui.sports.TheSportsDbEvent,
    option: com.euthopiar.ui.sports.SportsWatchOption
): String {
    val route = buildPlayerRoute(
        mediaId = if (option.directStreamUrl.isNullOrBlank()) option.listingId else event.id,
        provider = option.addonName,
        type = com.euthopiar.core.model.MediaType.LIVE_TV.name,
        episodeData = if (option.directStreamUrl.isNullOrBlank()) option.listingId else event.id,
        mediaTitle = event.name
    )
    val directUrl = option.directStreamUrl ?: return route
    val headersJson = org.json.JSONObject(option.directStreamHeaders).toString()
    return "$route&directUrl=${rfc3986Encode(directUrl)}&directHeaders=${rfc3986Encode(headersJson)}"
}

internal fun buildPlayerRoute(
    mediaId: String,
    provider: String? = null,
    type: String? = null,
    episodeData: String? = null,
    mediaTitle: String? = null,
    episodeTitle: String? = null,
    season: Int = 0,
    episode: Int = 0
): String {
    val safeId = mediaId.trim().ifBlank { "unknown" }
    val encodedMediaId = safeDoubleEncode(safeId)
    val prov = if (provider.isNullOrBlank()) "tmdb" else provider
    val encodedProv = rfc3986Encode(prov)
    val typeStr = type ?: "MOVIE"
    val encodedEpData = episodeData?.let { rfc3986Encode(it) } ?: ""
    val encodedTitle = mediaTitle?.let { rfc3986Encode(it) } ?: ""
    val encodedEpTitle = episodeTitle?.let { rfc3986Encode(it) } ?: ""
    return "player/$encodedMediaId?provider=$encodedProv&type=$typeStr&episodeData=$encodedEpData&mediaTitle=$encodedTitle&episodeTitle=$encodedEpTitle&season=$season&episode=$episode"
}
