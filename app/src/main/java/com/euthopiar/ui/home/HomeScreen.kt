package com.euthopiar.ui.home

import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.onSizeChanged
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.euthopiar.ui.theme.LocalReduceMotion
import kotlinx.coroutines.delay
import com.euthopiar.ui.theme.rememberWindowDimensions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import dev.chrisbanes.haze.rememberHazeState
import dev.chrisbanes.haze.hazeSource
import com.euthopiar.ui.longpress.LocalLongPressHazeState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.euthopiar.core.model.CatalogRow
import com.euthopiar.core.model.MediaItem
import com.euthopiar.core.registry.PluginRegistry
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import com.euthopiar.ui.components.FlickChipRow
import com.euthopiar.ui.components.EmptyState
import com.euthopiar.ui.components.SnapWheelSelector
import com.euthopiar.ui.components.CompactErrorState
import com.euthopiar.ui.components.ContentRow
import com.euthopiar.ui.components.ContinueWatchingRow
import com.euthopiar.ui.components.ErrorState
import com.euthopiar.ui.components.HeroCarousel
import com.euthopiar.ui.details.sheets.MediaDetailsActionSheet
import com.euthopiar.ui.details.sheets.SheetScreen
import com.euthopiar.ui.components.rememberHeroStretchState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.euthopiar.ui.components.LocalSnackbarController
import com.euthopiar.ui.components.OfflineBanner
import com.euthopiar.ui.library.components.AddToPlaylistSheet
import com.euthopiar.ui.longpress.LongPressHost
import com.euthopiar.ui.longpress.SheetActions
import com.euthopiar.ui.longpress.UserReaction
import com.euthopiar.ui.longpress.toSheetItem
import com.euthopiar.ui.components.TopHeaderBar
import com.euthopiar.ui.components.TopTenRow
import com.euthopiar.ui.components.HomeUpdateBanner
import com.euthopiar.ui.components.UpdateInfoDialog
import com.euthopiar.ui.components.DonationReminderDialog
import com.euthopiar.data.common.DonationConfig
import com.euthopiar.data.preferences.PreferencesRepository
import com.euthopiar.ui.sports.HomeSportsViewModel
import com.euthopiar.ui.sports.SportsGameDetails
import com.euthopiar.ui.sports.SportsWatchOption
import com.euthopiar.ui.sports.SportsWatchViewModel
import com.euthopiar.ui.sports.TheSportsDbEvent
import com.euthopiar.ui.sports.stripEvents
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.euthopiar.data.update.AppUpdateManager
import com.euthopiar.data.update.UpdateCheckState
import kotlinx.coroutines.flow.first
import com.euthopiar.ui.navigation.ObserveScrollForNavbar
import com.euthopiar.ui.theme.adaptiveHorizontalSafePadding
import com.euthopiar.ui.theme.LocalAmoledMode
import com.euthopiar.ui.theme.LocalNavigationLayout
import com.euthopiar.ui.theme.Dimens
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.Motion
import com.euthopiar.ui.theme.gpuStaggeredEntrance
import com.euthopiar.ui.theme.headerMotionGraphics
import com.euthopiar.ui.theme.LiquidBackdropController
import com.euthopiar.ui.theme.liquidBackdropSource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onMediaClick: (MediaItem) -> Unit,
    onContinueWatchingClick: ((com.euthopiar.data.local.PlaybackHistoryEntity) -> Unit)? = null,
    onPlayHero: ((MediaItem, com.euthopiar.data.local.PlaybackHistoryEntity?) -> Unit)? = null,
    onNavigateToPluginManager: (() -> Unit)? = null,
    onNavigateToSports: (() -> Unit)? = null,
    onPlayGame: (TheSportsDbEvent, SportsWatchOption) -> Unit = { _, _ -> },
    viewModel: HomeViewModel = viewModel(),
    registry: PluginRegistry = PluginRegistry.Default,
    liquidBackdropController: LiquidBackdropController? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val continueWatching by viewModel.continueWatching.collectAsState()
    val universalTopTen by viewModel.universalTopTen.collectAsState()
    val playbackHistoryMap by viewModel.playbackHistoryMap.collectAsState()
    val bookmarkedIds by viewModel.bookmarkedIds.collectAsState()
    val watchlistItems by viewModel.watchlistItems.collectAsState()
    val watchlistStatusMap by viewModel.watchlistStatusMap.collectAsState()
    val selectedTab by viewModel.selectedTab.collectAsState()
    val top10Style by viewModel.top10Style.collectAsState()
    val sectionLabelStyle by viewModel.sectionLabelStyle.collectAsState()
    val longPressStyle by viewModel.longPressStyle.collectAsState()
    val mediaReactions by viewModel.mediaReactions.collectAsState()
    val snackbarController = LocalSnackbarController.current
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val isProgressiveLoading by viewModel.isProgressiveLoading.collectAsState()
    val isAnimeLoading by viewModel.isAnimeLoading.collectAsState()
    val homeCategories by viewModel.homeCategories.collectAsState()
    val hiddenCategories = homeCategories.hidden
    val isSportsLoading by viewModel.isSportsLoading.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    var quickActionItem by remember { mutableStateOf<MediaItem?>(null) }
    var addToPlaylistMedia by remember { mutableStateOf<MediaItem?>(null) }
    var watchlistSheetMedia by remember { mutableStateOf<MediaItem?>(null) }

    // GitHub Release Update Management
    val updateManager = remember(context) { AppUpdateManager.getInstance(context) }
    val updateState by updateManager.updateState.collectAsState()
    val downloadState by updateManager.downloadState.collectAsState()
    val autoPopupShown by updateManager.autoPopupShownForSession.collectAsState()
    val preferencesRepository = remember(context) { PreferencesRepository.getInstance(context) }
    val homeSportsViewModel: HomeSportsViewModel = viewModel()
    val homeSports by homeSportsViewModel.state.collectAsState()
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(homeSportsViewModel, lifecycleOwner) {
        // Scores refresh only while Home is on screen.
        lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            homeSportsViewModel.keepFresh()
        }
    }
    val sportsWatchViewModel: SportsWatchViewModel = viewModel()
    SportsGameDetails(
        viewModel = sportsWatchViewModel,
        onPlay = onPlayGame,
        onManageAddons = { onNavigateToPluginManager?.invoke() },
        currentEvents = homeSports.chosenEvents + homeSports.topEvents
    )
    val sportsTopBarEnabled by preferencesRepository.sportsHomeTopBarEnabled.collectAsState(initial = true)
    // Not saved on purpose: the strip starts collapsed every time Home opens.
    var sportsStripExpanded by remember { mutableStateOf(false) }
    // Collapsed again whenever Home is left, including by leaving the app.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { sportsStripExpanded = false }
    val sportsPopupLive by preferencesRepository.sportsHomePopupLive.collectAsState(initial = true)
    val sportsPopupUpcoming by preferencesRepository.sportsHomePopupUpcoming.collectAsState(initial = true)
    val autoCheckUpdates by preferencesRepository.autoCheckUpdates.collectAsState(initial = true)
    val skippedUpdateVersion by preferencesRepository.skippedUpdateVersion.collectAsState(initial = "")
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showDonationDialog by remember { mutableStateOf(false) }

    // Notify AppLaunchCoordinator when Home catalog data is ready for dynamic early release
    LaunchedEffect(uiState) {
        if (uiState is HomeUiState.Success) {
            com.euthopiar.ui.splash.AppLaunchCoordinator.notifyHomeDataReady()
        } else if (uiState is HomeUiState.Error) {
            com.euthopiar.ui.splash.AppLaunchCoordinator.notifyHomeDataReady()
        }
    }

    // Check on launch, then periodically while Home remains active. The saved timestamp
    // prevents unnecessary requests and also respects a manual check from Settings.
    LaunchedEffect(autoCheckUpdates) {
        if (!autoCheckUpdates) return@LaunchedEffect

        val checkIntervalMs = 6L * 60L * 60L * 1000L
        var firstCheck = true
        while (true) {
            val lastCheck = preferencesRepository.lastUpdateCheckTimestamp.first()
            val checkDue = firstCheck || System.currentTimeMillis() - lastCheck >= checkIntervalMs
            if (checkDue && updateManager.updateState.value !is UpdateCheckState.Checking) {
                updateManager.checkForUpdates(forceManual = false)
            }
            firstCheck = false
            delay(checkIntervalMs)
        }
    }

    // Auto-popup update dialog once per app session when update is available and not skipped
    LaunchedEffect(updateState, skippedUpdateVersion, autoPopupShown) {
        val available = updateState as? UpdateCheckState.UpdateAvailable
        if (available != null && !autoPopupShown && available.release.versionName != skippedUpdateVersion) {
            showUpdateDialog = true
            updateManager.markAutoPopupShownForSession()
        }
    }

    // Home Donation Reminder Evaluation (New Install first content load, Post-App Update, 24-Hour Cooldown)
    var donationEvaluatedThisSession by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(uiState) {
        if (donationEvaluatedThisSession) return@LaunchedEffect
        // Must wait until home page gets loaded with content for the first time
        if (uiState !is HomeUiState.Success) return@LaunchedEffect

        // Smooth settling delay after home rails and hero render
        delay(1800L)

        val currentVersion = updateManager.getCurrentVersionName()
        val lastSavedVersion = preferencesRepository.lastAppVersion.first()
        val lastPrompt = preferencesRepository.lastDonationPromptTimestamp.first()
        val now = System.currentTimeMillis()

        // If an automatic update check is actively in-flight, give it up to 1.5s to settle
        var checksRemaining = 15
        while (updateState is UpdateCheckState.Checking && checksRemaining > 0) {
            delay(100L)
            checksRemaining--
        }

        // Suppress if an app update is checking or available, or an action sheet is active
        val isUpdateActive = updateState is UpdateCheckState.Checking ||
            updateState is UpdateCheckState.UpdateAvailable ||
            showUpdateDialog
        val isSheetActive = quickActionItem != null ||
            addToPlaylistMedia != null ||
            watchlistSheetMedia != null

        if (isUpdateActive || isSheetActive) {
            return@LaunchedEffect
        }

        // Trigger conditions:
        // 1. New installers after onboarding and content loaded for the first time (lastPrompt == 0L)
        // 2. After application update (lastSavedVersion is set and differs from currentVersion)
        // 3. 24-hour recurring cooldown expired
        // 4. System clock skew recovery
        val isNewInstallFirstContent = (lastPrompt == 0L)
        val isPostAppUpdate = (lastSavedVersion.isNotBlank() && lastSavedVersion != currentVersion)
        val isCooldownExpired = (lastPrompt > 0L && (now - lastPrompt >= DonationConfig.COOLDOWN_MS))
        val isClockSkew = (lastPrompt > now)

        if (isNewInstallFirstContent || isPostAppUpdate || isCooldownExpired || isClockSkew) {
            preferencesRepository.setLastDonationPromptTimestamp(now)
            preferencesRepository.setLastAppVersion(currentVersion)
            // Donation popup intentionally disabled: bookkeeping above is kept, dialog is never shown.
            donationEvaluatedThisSession = true
        } else {
            // Keep app version up-to-date even when donation popup is not triggered
            if (lastSavedVersion != currentVersion) {
                preferencesRepository.setLastAppVersion(currentVersion)
            }
            donationEvaluatedThisSession = true
        }
    }
    val lazyListState = rememberLazyListState()
    val navbarVisible = com.euthopiar.ui.navigation.LocalNavbarVisible.current
    val shouldHideHomeNavbar = showUpdateDialog ||
        showDonationDialog ||
        quickActionItem != null ||
        addToPlaylistMedia != null ||
        watchlistSheetMedia != null

    androidx.compose.runtime.DisposableEffect(shouldHideHomeNavbar) {
        navbarVisible.value = !shouldHideHomeNavbar
        onDispose {
            navbarVisible.value = true
        }
    }

    if (!shouldHideHomeNavbar) {
        ObserveScrollForNavbar(lazyListState)
    }
    val windowDimensions = rememberWindowDimensions()
    val heroPlayFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }

    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = lazyListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = lazyListState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 3
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            viewModel.loadMoreRails()
        }
    }

    // Once per visit: the page updates as rows load, and must not pull the remote back to the top.
    val listFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val homeLoaded = uiState is HomeUiState.Success
    LaunchedEffect(windowDimensions.isTV, homeLoaded) {
        if (windowDimensions.isTV && homeLoaded) {
            kotlinx.coroutines.delay(120)
            // On a slow device the buttons can take a while to be drawn, and asking before then fails.
            repeat(60) {
                // Coming back from a title further down stays there.
                val start = if (lazyListState.firstVisibleItemIndex > 1) listFocusRequester else heroPlayFocusRequester
                if (runCatching { start.requestFocus() }.isSuccess) return@LaunchedEffect
                kotlinx.coroutines.delay(50)
            }
        }
    }

    val tabReselectionEvents = com.euthopiar.ui.navigation.LocalTabReselection.current
    LaunchedEffect(tabReselectionEvents) {
        tabReselectionEvents.collect { tab ->
            if (tab == com.euthopiar.ui.navigation.NavTab.HOME) {
                if (lazyListState.firstVisibleItemIndex > 0 || lazyListState.firstVisibleItemScrollOffset > 0) {
                    lazyListState.animateScrollToItem(0)
                }
            }
        }
    }

    val isHeroOffScreen by remember {
        derivedStateOf {
            // The sports strip sits above the hero, so find the hero by key rather than by index.
            val visible = lazyListState.layoutInfo.visibleItemsInfo
            visible.isNotEmpty() && visible.none { it.key == HERO_KEY }
        }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val heroScrollOffsetPx by remember {
        derivedStateOf {
            val layout = lazyListState.layoutInfo
            when {
                layout.visibleItemsInfo.isEmpty() -> 0f
                else -> layout.visibleItemsInfo.firstOrNull { it.key == HERO_KEY }
                    ?.let { (-it.offset).coerceAtLeast(0).toFloat() } ?: 1000f
            }
        }
    }
    val listScrollOffsetPx by remember {
        derivedStateOf {
            if (lazyListState.firstVisibleItemIndex == 0) {
                lazyListState.firstVisibleItemScrollOffset.toFloat()
            } else {
                1000f
            }
        }
    }
    val headerScrollFraction by remember {
        derivedStateOf {
            com.euthopiar.ui.theme.EuthopiarHeaderTokens.scrollRevealFraction(
                scrollOffsetPx = listScrollOffsetPx,
                distancePx = with(density) {
                    com.euthopiar.ui.theme.EuthopiarHeaderTokens.ScrollTransitionDistance.toPx()
                }
            )
        }
    }

    // Height of the fixed header and any banner under it. Category tabs pin just below.
    var pinnedHeaderHeightPx by remember { mutableStateOf(0) }
    val areTabsPinned by remember {
        derivedStateOf {
            val layout = lazyListState.layoutInfo
            areCategoryTabsPinned(
                visibleItems = layout.visibleItemsInfo.map { it.key to it.offset + layout.beforeContentPadding },
                headerHeightPx = pinnedHeaderHeightPx
            )
        }
    }

    val homeHazeState = rememberHazeState()

    val isAmoled = LocalAmoledMode.current
    val isReducedMotion = LocalReduceMotion.current
    val screenBg = if (isAmoled) EuthopiarColors.AmoledBackground else EuthopiarColors.Background
    val navLayout = LocalNavigationLayout.current
    val isIgnitionActive by com.euthopiar.ui.splash.AppLaunchCoordinator.isIgnitionActive.collectAsState()
    val revealedRowKeys = remember { mutableSetOf<Any>() }

    CompositionLocalProvider(LocalLongPressHazeState provides homeHazeState) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(screenBg)
        ) {
            // Screen content behind the sheet & sticky header (single shared Haze + GPU backdrop source).
            // Place background INSIDE hazeSource/liquidBackdropSource so captured layers stay opaque (alpha = 1).
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(state = homeHazeState)
                    .liquidBackdropSource(
                        controller = liquidBackdropController,
                        active = liquidBackdropController != null
                    )
                    .background(screenBg)
            ) {
        // Fades between loading, error and ready only. New rows update the page in place: rebuilding all of it
        // for each one is slow and loses the remote's place.
        @OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
        androidx.compose.animation.core.updateTransition(uiState, label = "HomeScreenTransition").Crossfade(
            animationSpec = if (isReducedMotion || isIgnitionActive) {
                snap()
            } else {
                tween(durationMillis = Motion.DurationEnter, easing = Motion.EaseOutQuint)
            },
            contentKey = { it::class }
        ) { state ->
            when (state) {
                is HomeUiState.Loading -> {
                    // Keep canvas quiet obsidian; show subtle spinner once splash ignition completes
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(screenBg),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!isIgnitionActive) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                color = EuthopiarColors.TextWhite72,
                                strokeWidth = Dimens.spacing2
                            )
                        }
                    }
                }

                is HomeUiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .adaptiveHorizontalSafePadding()
                            .padding(bottom = navLayout.recommendedBottomContentPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.error is com.euthopiar.ui.util.UserError.NoSources) {
                            EmptyState(
                                icon = Icons.Outlined.Extension,
                                title = "No sources yet",
                                message = "Add a source to start watching.",
                                actionLabel = if (onNavigateToPluginManager != null) "Browse Sources" else null,
                                onActionClick = onNavigateToPluginManager
                            )
                        } else {
                            ErrorState(
                                error = state.error,
                                onRetry = { viewModel.loadCatalog() }
                            )
                        }
                    }
                }

                is HomeUiState.Success -> {
                    // Judge by the whole catalog: an empty tab must not hide the tabs themselves.
                    if (state.catalogRows.isEmpty() && state.heroItems.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .adaptiveHorizontalSafePadding()
                                .padding(bottom = navLayout.recommendedBottomContentPadding),
                            contentAlignment = Alignment.Center
                        ) {
                            EmptyState(
                                icon = Icons.Outlined.Extension,
                                title = "No sources yet",
                                message = "Add a source to start watching.",
                                actionLabel = if (onNavigateToPluginManager != null) "Browse Sources" else null,
                                onActionClick = onNavigateToPluginManager
                            )
                        }
                    } else {
                        val heroItemCount = state.heroItems.size
                        val pagerState = rememberPagerState(
                            initialPage = remember(heroItemCount) {
                                if (heroItemCount > 1) (1000 / 2) * heroItemCount else 0
                            },
                            pageCount = { if (heroItemCount > 1) heroItemCount * 1000 else heroItemCount.coerceAtLeast(1) }
                        )
                    val rankedTop10Row = remember(state.filteredRows) {
                        state.filteredRows.firstOrNull { row ->
                            val t = row.title.trim().lowercase()
                            (t == "top 10" || t.startsWith("top 10") || t.startsWith("top ten") || t == "top 10 today") &&
                            row.items.size >= 5
                        }
                    }
                    val topTenDisplayItems = remember(universalTopTen, rankedTop10Row) {
                        if (universalTopTen.isNotEmpty()) universalTopTen.take(10) else rankedTop10Row?.items?.take(10) ?: emptyList()
                    }
                    val displayContentRows = remember(state.filteredRows, rankedTop10Row, topTenDisplayItems) {
                        val base = if (rankedTop10Row != null) {
                            state.filteredRows.filter { it.title != rankedTop10Row.title }
                        } else {
                            state.filteredRows
                        }
                        deduplicateProminentRows(
                            topTenItems = topTenDisplayItems,
                            rows = base,
                            maxRowsToFilter = 3
                        )
                    }

                    val heroStretchState = rememberHeroStretchState(
                        listState = lazyListState,
                        onRefresh = null
                    )
                    val isFeedScrolling by remember {
                        derivedStateOf {
                            lazyListState.isScrollInProgress || heroStretchState.stretchPx > 0f
                        }
                    }
                    // Pulling is for fingers. On TV it would swallow the scroll that brings a selected item into view, forever.
                    val heroStretchModifier = if (state.heroItems.isNotEmpty() && !windowDimensions.isTV) {
                        Modifier.nestedScroll(heroStretchState.nestedScrollConnection)
                    } else {
                        Modifier
                    }

                    val rowsForTab = state.rowsByTab[selectedTab] ?: displayContentRows
                    val rankedTop10 = remember(rowsForTab) {
                        rowsForTab.firstOrNull { row ->
                            val t = row.title.trim().lowercase()
                            (t == "top 10" || t.startsWith("top 10") || t.startsWith("top ten") || t == "top 10 today") &&
                            row.items.size >= 5
                        }
                    }
                    val topTenForTab = remember(selectedTab, universalTopTen, rankedTop10, hiddenCategories) {
                        if (selectedTab == HomeFilterTab.SPORTS || HomeRows.TOP_TEN in hiddenCategories) {
                            emptyList() // The universal Top 10 is movies.
                        } else if (universalTopTen.isNotEmpty()) {
                            universalTopTen.take(10)
                        } else {
                            rankedTop10?.items?.take(10) ?: emptyList()
                        }
                    }
                    val contentRowsForTab = remember(rowsForTab, rankedTop10, topTenForTab) {
                        val base = if (rankedTop10 != null) {
                            rowsForTab.filter { it.title != rankedTop10.title }
                        } else {
                            rowsForTab
                        }
                        val distinctRows = base.distinctBy { "${it.title}_${it.subtitle.orEmpty()}_${it.eyebrow.orEmpty()}" }
                        deduplicateProminentRows(
                            topTenItems = topTenForTab,
                            rows = distinctRows,
                            maxRowsToFilter = 3
                        )
                    }

                    Box(
                        modifier = Modifier.fillMaxSize()
                    ) {

                        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                        val lazyTopPadding = if (state.heroItems.isEmpty()) {
                            statusBarTop + Dimens.spacing56 + Dimens.spacing16
                        } else {
                            0.dp
                        }

                        // Use the artwork from the catalog rail currently entering the viewport
                        // as a shared cinematic backdrop for the whole browsing surface.
                        val scrollingBackdrop by remember(contentRowsForTab, selectedTab) {
                            derivedStateOf {
                                val visibleRailKey = lazyListState.layoutInfo.visibleItemsInfo
                                    .firstOrNull { it.key.toString().startsWith("stremio_") }
                                    ?.key?.toString()
                                val visibleRail = contentRowsForTab.firstOrNull { row ->
                                    "stremio_${row.title}_${row.subtitle.orEmpty()}_${row.eyebrow.orEmpty()}" == visibleRailKey
                                }
                                visibleRail?.items?.firstOrNull { !it.backdropUrl.isNullOrBlank() || !it.posterUrl.isNullOrBlank() }
                            }
                        }

                        Box(Modifier.fillMaxSize()) {
                            scrollingBackdrop?.let { backdrop ->
                                com.euthopiar.ui.components.AppAsyncImage(
                                    model = backdrop.backdropUrl ?: backdrop.posterUrl,
                                    contentDescription = null,
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    titleForFallback = backdrop.title,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { alpha = 0.34f }
                                )
                            }
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.74f))
                            )
                        }

                        @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
                        androidx.compose.runtime.CompositionLocalProvider(
                            androidx.compose.foundation.LocalOverscrollConfiguration provides null
                        ) {
                            HomeScrollBehavior(windowDimensions.isTV) {
                            LazyColumn(
                                state = lazyListState,
                                contentPadding = PaddingValues(top = lazyTopPadding),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .focusRequester(listFocusRequester)
                                    .focusGroup()
                                    .then(heroStretchModifier)
                            ) {
                            // Always present, even with nothing to show: the list opens anchored to
                            // its first item, so a strip added later would land out of view above it.
                            item(key = "home_sports_strip", contentType = "sports_strip") {
                                val stripEvents = if (sportsTopBarEnabled) {
                                    homeSports.stripEvents(showLive = sportsPopupLive, showUpcoming = sportsPopupUpcoming)
                                } else {
                                    emptyList()
                                }
                                val hasContent = stripEvents.isNotEmpty()
                                // Without a hero the list already starts below the header.
                                val headerClearance = if (hasContent && state.heroItems.isNotEmpty()) {
                                    with(density) { pinnedHeaderHeightPx.toDp() }
                                } else {
                                    0.dp
                                }
                                Column(Modifier.fillMaxWidth().heightIn(min = 1.dp).padding(top = headerClearance)) {
                                    if (hasContent) {
                                        HomeSportsStrip(
                                            events = stripEvents,
                                            favorite = stripEvents.firstOrNull()?.takeIf { it in homeSports.favoriteEvents },
                                            expanded = sportsStripExpanded,
                                            onToggle = { sportsStripExpanded = !sportsStripExpanded },
                                            onOpenSports = onNavigateToSports,
                                            onOpenGame = sportsWatchViewModel::open
                                        )
                                    }
                                }
                            }
                            // 1. Apple TV Style Hero Carousel
                            if (state.heroItems.isNotEmpty()) {
                                item(key = HERO_KEY, contentType = "hero") {
                                    HeroCarousel(
                                        items = state.heroItems,
                                        pagerState = pagerState,
                                        bookmarkedIds = bookmarkedIds,
                                        playbackMap = playbackHistoryMap,
                                        onPlayClick = { item, history ->
                                            if (onPlayHero != null) {
                                                onPlayHero(item, history)
                                            } else if (history != null && onContinueWatchingClick != null) {
                                                onContinueWatchingClick(history)
                                            } else {
                                                onMediaClick(item)
                                            }
                                        },
                                        onDetailsClick = { onMediaClick(it) },
                                        onBookmarkClick = { watchlistSheetMedia = it },
                                        isOffScreen = isHeroOffScreen,
                                        isFeedScrolling = { isFeedScrolling },
                                        playFocusRequester = heroPlayFocusRequester,
                                        stretchPx = { heroStretchState.stretchPx },
                                        scrollOffsetPx = { heroScrollOffsetPx }
                                    )
                                }
                            }

                            // 2. Category Snap Wheel Selector
                            if (state.availableTabs.size > 1) {
                                item(key = CATEGORY_TABS_KEY, contentType = "snap_wheel") {
                                    CategoryTabs(state.availableTabs, selectedTab, viewModel::selectTab)
                                }
                            }

                            if (selectedTab == HomeFilterTab.SPORTS) {
                                item(key = "sports_tab_games", contentType = "sports_ticker") {
                                    when {
                                        homeSports.topEvents.isNotEmpty() -> Column {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("Games", style = MaterialTheme.typography.titleSmall)
                                                if (onNavigateToSports != null) {
                                                    TextButton(onClick = onNavigateToSports) { Text("All sports") }
                                                }
                                            }
                                            MatchupRow(homeSports.topEvents, sportsWatchViewModel::open)
                                        }
                                        homeSports.loaded -> Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("No games to show right now.", style = MaterialTheme.typography.bodyMedium)
                                            if (onNavigateToSports != null) {
                                                TextButton(onClick = onNavigateToSports) { Text("All sports") }
                                            }
                                        }
                                    }
                                }
                            }

                            // 3. Universal TMDB Top 10 today Row
                            val showTopTen = {
                                if (topTenForTab.isNotEmpty()) {
                                    item(key = "universal_top_10", contentType = "top_10") {
                                        TopTenRow(
                                            title = when (selectedTab) {
                                                HomeFilterTab.ANIME -> "Top 10 Anime today"
                                                HomeFilterTab.TV_SHOWS -> "Top 10 TV shows today"
                                                else -> "Top 10 movies today"
                                            },
                                            items = topTenForTab,
                                            style = top10Style,
                                            sectionLabelStyle = sectionLabelStyle,
                                            subtitle = "Updated daily",
                                            eyebrow = "This week",
                                            onItemClick = { onMediaClick(it) },
                                            onItemLongClick = { quickActionItem = it },
                                            modifier = Modifier.gpuStaggeredEntrance(
                                                key = "top_10_$selectedTab",
                                                index = 2,
                                                revealedKeys = revealedRowKeys
                                            )
                                        )
                                    }
                                }
                            }

                            // 3. Continue Watching Row
                            val showContinueWatching = {
                                if (continueWatching.isNotEmpty() && HomeRows.CONTINUE_WATCHING !in hiddenCategories) {
                                    item(key = "continue_watching", contentType = "continue_watching") {
                                        ContinueWatchingRow(
                                            items = continueWatching,
                                            sectionLabelStyle = sectionLabelStyle,
                                            onItemClick = { item ->
                                                if (onContinueWatchingClick != null) {
                                                    onContinueWatchingClick(item)
                                                } else {
                                                    val type = if (item.seasonNumber != null) {
                                                        com.euthopiar.core.model.MediaType.TV_SERIES
                                                    } else {
                                                        com.euthopiar.core.model.MediaType.MOVIE
                                                    }
                                                    onMediaClick(
                                                        MediaItem(
                                                            id = item.mediaId,
                                                            title = item.title,
                                                            url = "",
                                                            posterUrl = item.posterUrl,
                                                            backdropUrl = item.backdropUrl,
                                                            type = type
                                                        )
                                                    )
                                                }
                                            },
                                            onDeleteItem = { item ->
                                                viewModel.removeFromContinueWatchingWithUndo(item.id) { undo ->
                                                    snackbarController.show(
                                                        message = "Removed from Continue Watching",
                                                        actionLabel = "Undo",
                                                        durationMillis = 5000L
                                                    ) { undo() }
                                                }
                                            },
                                            onClearAll = {
                                                viewModel.clearContinueWatchingWithUndo { undo ->
                                                    snackbarController.show(
                                                        message = "Cleared Continue Watching",
                                                        actionLabel = "Undo",
                                                        durationMillis = 5000L
                                                    ) { undo() }
                                                }
                                            },
                                            modifier = Modifier.gpuStaggeredEntrance(
                                                key = "persistent_continue_watching",
                                                index = 0,
                                                revealedKeys = revealedRowKeys
                                            )
                                        )
                                    }
                                }
                            }

                            // 3.5 My List / Watchlist Row
                            val showMyList = {
                                if (watchlistItems.isNotEmpty() && HomeRows.MY_LIST !in hiddenCategories) {
                                    item(key = "watchlist_row", contentType = "watchlist") {
                                        ContentRow(
                                            row = com.euthopiar.core.model.CatalogRow(
                                                title = "My List",
                                                items = watchlistItems,
                                                subtitle = "Your saved movies & shows",
                                                eyebrow = "Watchlist"
                                            ),
                                            sectionLabelStyle = sectionLabelStyle,
                                            onItemClick = { onMediaClick(it) },
                                            onItemLongClick = { quickActionItem = it },
                                            modifier = Modifier.gpuStaggeredEntrance(
                                                key = "persistent_watchlist",
                                                index = 1,
                                                revealedKeys = revealedRowKeys
                                            )
                                        )
                                    }
                                }
                            }

                            val isTabLoading = (selectedTab == HomeFilterTab.ANIME && isAnimeLoading) ||
                                (selectedTab == HomeFilterTab.SPORTS && isSportsLoading)
                            if (contentRowsForTab.isEmpty() && isTabLoading) {
                                item(key = "tab_loader", contentType = "loader") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(120.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(28.dp),
                                            strokeWidth = 2.dp
                                        )
                                    }
                                }
                            }

                            // 5. Multi-Category Content Rows (Progressively Loaded & Virtualized)
                            val showRows = { from: Int, to: Int ->
                                itemsIndexed(
                                    items = contentRowsForTab.subList(from, to),
                                    key = { _, row -> "stremio_${row.title}_${row.subtitle.orEmpty()}_${row.eyebrow.orEmpty()}" },
                                    contentType = { _, _ -> "catalog_row" }
                                ) { index, row ->
                                    val rowKey = "${selectedTab}_${row.title}_${row.subtitle.orEmpty()}"
                                    val stagger = from + index + 3
                                    if (row.items.isEmpty()) {
                                        CompactErrorState(
                                            message = "Could not load ${row.title}",
                                            onRetry = { viewModel.refreshCatalog() },
                                            modifier = Modifier.gpuStaggeredEntrance(
                                                key = rowKey,
                                                index = stagger,
                                                revealedKeys = revealedRowKeys
                                            )
                                        )
                                    } else {
                                        ContentRow(
                                            row = row,
                                            sectionLabelStyle = sectionLabelStyle,
                                            onItemClick = { onMediaClick(it) },
                                            onItemLongClick = { quickActionItem = it },
                                            modifier = Modifier.gpuStaggeredEntrance(
                                                key = rowKey,
                                                index = stagger,
                                                revealedKeys = revealedRowKeys
                                            )
                                        )
                                    }
                                }
                            }

                            // Home's own rows can sit anywhere among the others.
                            var drawn = 0
                            placeOwnRows(contentRowsForTab.map { it.title }, homeCategories).forEach { (own, position) ->
                                showRows(drawn, position)
                                drawn = position
                                when (own) {
                                    HomeRows.TOP_TEN -> showTopTen()
                                    HomeRows.CONTINUE_WATCHING -> showContinueWatching()
                                    HomeRows.MY_LIST -> showMyList()
                                }
                            }
                            showRows(drawn, contentRowsForTab.size)

                            // Progressive rail loading indicator if more rails are fetching
                            if (isProgressiveLoading) {
                                item(key = "progressive_rail_loader", contentType = "loader") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(80.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = EuthopiarColors.TextWhite72,
                                            strokeWidth = Dimens.spacing2,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                            }

                            // Bottom Spacer for Navigation Bar clearance (from LocalNavigationLayout)
                            item(key = "home_bottom_spacer", contentType = "spacer") {
                                Spacer(modifier = Modifier.height(navLayout.recommendedBottomContentPadding))
                            }
                        }
                            }
                    }

                        // Pinned copy of the category tabs. A sticky header would stop at the top edge
                        // of the screen, behind the fixed header bar.
                        if (areTabsPinned && state.availableTabs.size > 1) {
                            CategoryTabs(
                                tabs = state.availableTabs,
                                selected = selectedTab,
                                onSelect = viewModel::selectTab,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = with(density) { pinnedHeaderHeightPx.toDp() })
                                    .background(screenBg.copy(alpha = 0.92f))
                            )
                        }
                }
            }
        }
    }
    }
    } // Close Box(hazeSource)

        val isPreviewActive = quickActionItem != null
        val activeGlassStyle = com.euthopiar.ui.theme.LocalGlassStyle.current
        val headerVisibilityProgress = com.euthopiar.ui.theme.animateHeaderVisibilityProgress(
            visible = !isPreviewActive,
            glassStyle = activeGlassStyle,
            reduceMotion = isReducedMotion
        )

        // Pinned Top Header Bar, Offline Banner & Update Banner (outside hazeSource, samples homeHazeState)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { pinnedHeaderHeightPx = it.height }
                .headerMotionGraphics(
                    progress = headerVisibilityProgress,
                    isAppearing = !isPreviewActive,
                    glassStyle = activeGlassStyle,
                    reduceMotion = isReducedMotion
                )
        ) {
            TopHeaderBar(
                registry = registry,
                scrollFraction = { headerScrollFraction },
                hazeState = if (isPreviewActive) null else homeHazeState,
                hasUpdateAvailable = updateState is UpdateCheckState.UpdateAvailable,
                onUpdateBadgeClick = { showUpdateDialog = true },
                liquidBackdropController = if (isPreviewActive) null else liquidBackdropController
            )
            Box(modifier = Modifier.adaptiveHorizontalSafePadding()) {
                OfflineBanner()
            }
            Box(modifier = Modifier.adaptiveHorizontalSafePadding()) {
                HomeUpdateBanner(
                    hazeState = if (isPreviewActive) null else homeHazeState,
                    onOpenUpdatePopup = { _, _ -> showUpdateDialog = true },
                    onDismiss = { updateManager.dismissBannerForSession() }
                )
            }
        }

    // Long-Press Quick Actions Host (sits on top of blurred hazeSource content)
    quickActionItem?.let { item ->
        val isBookmarked = item.id in bookmarkedIds
        val reactionStr = mediaReactions[item.id]
        val reaction = UserReaction.fromId(reactionStr)
        val history = playbackHistoryMap[item.id]
        val sheetItem = item.toSheetItem(
            history = history,
            inWatchlist = isBookmarked,
            reaction = reaction
        )

        val actions = SheetActions(
            onPlay = {
                quickActionItem = null
                if (onPlayHero != null) {
                    onPlayHero(item, history)
                } else if (history != null && onContinueWatchingClick != null) {
                    onContinueWatchingClick(history)
                } else {
                    onMediaClick(item)
                }
            },
            onResume = {
                quickActionItem = null
                if (onPlayHero != null) {
                    onPlayHero(item, history)
                } else if (history != null && onContinueWatchingClick != null) {
                    onContinueWatchingClick(history)
                } else {
                    onMediaClick(item)
                }
            },
            onToggleWatchlist = {
                viewModel.toggleBookmark(item)
                snackbarController.show(
                    message = if (isBookmarked) "Removed from watchlist" else "Added to watchlist",
                    actionLabel = "Undo",
                    durationMillis = 4000L
                ) {
                    viewModel.toggleBookmark(item)
                }
            },
            onReact = { nextReaction ->
                viewModel.setMediaReaction(item.id, nextReaction)
            },
            onShare = {
                quickActionItem = null
                val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_SUBJECT, item.title)
                    putExtra(android.content.Intent.EXTRA_TEXT, "Watch ${item.title} on 2%TV")
                }
                context.startActivity(android.content.Intent.createChooser(shareIntent, "Share ${item.title}"))
            },
            onDownload = {
                quickActionItem = null
                onMediaClick(item)
            },
            onOpenDetails = {
                quickActionItem = null
                onMediaClick(item)
            },
            onNotInterested = {
                quickActionItem = null
                snackbarController.show("We'll show fewer recommendations like this")
            },
            onAddToPlaylist = {
                val target = item
                quickActionItem = null
                addToPlaylistMedia = target
            }
        )

        LongPressHost(
            item = sheetItem,
            style = longPressStyle,
            actions = actions,
            onDismiss = { quickActionItem = null }
        )
    }

    addToPlaylistMedia?.let { media ->
        AddToPlaylistSheet(
            mediaId = media.id,
            title = media.title,
            posterUrl = media.posterUrl ?: media.backdropUrl,
            backdropUrl = media.backdropUrl ?: media.posterUrl,
            isTvSeries = media.type == com.euthopiar.core.model.MediaType.TV_SERIES,
            year = media.year,
            provider = media.provider,
            hazeState = homeHazeState,
            onDismiss = { addToPlaylistMedia = null },
            onPlaylistAction = { msg -> snackbarController.show(msg) }
        )
    }

    watchlistSheetMedia?.let { media ->
        val currentStatus = watchlistStatusMap[media.id]
        MediaDetailsActionSheet(
            mediaId = media.id,
            title = media.title,
            posterUrl = media.posterUrl ?: media.backdropUrl,
            backdropUrl = media.backdropUrl ?: media.posterUrl,
            isTvSeries = media.type == com.euthopiar.core.model.MediaType.TV_SERIES || media.type == com.euthopiar.core.model.MediaType.ANIME,
            year = media.year,
            provider = media.provider,
            initialScreen = SheetScreen.WATCHLIST_CATEGORY,
            watchlistStatus = currentStatus,
            hazeState = homeHazeState,
            onSelectWatchlistCategory = { statusKey, label ->
                val isMove = !currentStatus.isNullOrBlank() && currentStatus != statusKey
                val toastMsg = if (isMove) "Moved to $label" else "Added to $label"
                viewModel.setWatchlistStatus(media, statusKey)
                snackbarController.show(toastMsg)
            },
            onRemoveFromWatchlist = {
                val previousStatus = currentStatus ?: "TO_BE_WATCHED"
                viewModel.removeFromWatchlist(media.id)
                snackbarController.show(
                    message = "Removed from watchlist",
                    actionLabel = "Undo",
                    durationMillis = 4000L
                ) {
                    viewModel.setWatchlistStatus(media, previousStatus)
                }
            },
            onPlaylistAction = { msg -> snackbarController.show(msg) },
            onDismiss = { watchlistSheetMedia = null }
        )
    }

    val homeOverlayHost = com.euthopiar.ui.components.LocalGlassOverlayHost.current
    val availableUpdateRelease = (updateState as? UpdateCheckState.UpdateAvailable)?.release
    val availableUpdateCurrentVersion = (updateState as? UpdateCheckState.UpdateAvailable)?.currentVersion.orEmpty()

    if (homeOverlayHost != null) {
        com.euthopiar.ui.components.RegisterInWindowGlassOverlay(
            host = homeOverlayHost,
            key = "home_update_info_dialog",
            visible = showUpdateDialog && availableUpdateRelease != null
        ) { hostHaze ->
            if (availableUpdateRelease != null) {
                UpdateInfoDialog(
                    release = availableUpdateRelease,
                    currentVersion = availableUpdateCurrentVersion,
                    downloadState = downloadState,
                    hazeState = hostHaze ?: homeHazeState,
                    onDismiss = { showUpdateDialog = false },
                    onDownloadAndInstall = { rel -> updateManager.downloadAndInstallUpdate(rel) },
                    onDownloadApk = { rel -> updateManager.downloadApkToDownloads(rel) },
                    onTriggerInstall = { file, fallbackUrl, targetVersion -> updateManager.triggerInstallApk(file, fallbackUrl, targetVersion) },
                    onSkipVersion = { version ->
                        updateManager.skipVersion(version)
                        showUpdateDialog = false
                    }
                )
            }
        }
        com.euthopiar.ui.components.RegisterInWindowGlassOverlay(
            host = homeOverlayHost,
            key = "home_donation_reminder_dialog",
            visible = showDonationDialog && !showUpdateDialog
        ) { hostHaze ->
            DonationReminderDialog(
                hazeState = hostHaze ?: homeHazeState,
                onDismiss = { showDonationDialog = false }
            )
        }
    } else {
        // Application Update Information Popup
        if (showUpdateDialog && availableUpdateRelease != null) {
            UpdateInfoDialog(
                release = availableUpdateRelease,
                currentVersion = availableUpdateCurrentVersion,
                downloadState = downloadState,
                hazeState = homeHazeState,
                onDismiss = { showUpdateDialog = false },
                onDownloadAndInstall = { rel -> updateManager.downloadAndInstallUpdate(rel) },
                onDownloadApk = { rel -> updateManager.downloadApkToDownloads(rel) },
                onTriggerInstall = { file, fallbackUrl, targetVersion -> updateManager.triggerInstallApk(file, fallbackUrl, targetVersion) },
                onSkipVersion = { version ->
                    updateManager.skipVersion(version)
                    showUpdateDialog = false
                }
            )
        }

        // Home Donation Reminder Popup
        if (showDonationDialog && !showUpdateDialog) {
            DonationReminderDialog(
                hazeState = homeHazeState,
                onDismiss = { showDonationDialog = false }
            )
        }
    }
} // Close outer Box
} // Close CompositionLocalProvider
} // Close fun HomeScreen

/**
 * Deduplicates content cards across the Top 10 row and the first [maxRowsToFilter] catalog rows.
 * Prevents prominent repetitive cards while leaving subsequent/genre rows untouched.
 */
private fun deduplicateProminentRows(
    topTenItems: List<MediaItem>,
    rows: List<CatalogRow>,
    maxRowsToFilter: Int = 3
): List<CatalogRow> {
    if (rows.isEmpty()) return rows

    val seenIds = HashSet<String>()
    val seenNormalizedTitles = HashSet<String>()

    fun normTitle(t: String): String = t.lowercase().filter { it.isLetterOrDigit() }
    fun normId(id: String): String = id.trim().removePrefix("movie_").removePrefix("tv_")

    for (item in topTenItems) {
        val cleanId = normId(item.id)
        if (cleanId.isNotEmpty()) seenIds.add(cleanId)
        val cleanTitle = normTitle(item.title)
        if (cleanTitle.isNotEmpty()) seenNormalizedTitles.add(cleanTitle)
    }

    return rows.mapIndexed { index, row ->
        if (index < maxRowsToFilter) {
            val uniqueItems = row.items.filter { item ->
                val cleanId = normId(item.id)
                val cleanTitle = normTitle(item.title)

                val isDuplicate = (cleanId.isNotEmpty() && cleanId in seenIds) ||
                        (cleanTitle.isNotEmpty() && cleanTitle in seenNormalizedTitles)

                if (!isDuplicate) {
                    if (cleanId.isNotEmpty()) seenIds.add(cleanId)
                    if (cleanTitle.isNotEmpty()) seenNormalizedTitles.add(cleanTitle)
                    true
                } else {
                    false
                }
            }
            if (uniqueItems.size >= 3) {
                row.copy(items = uniqueItems)
            } else {
                row
            }
        } else {
            row
        }
    }
}

private const val HERO_KEY = "hero_carousel"
private const val CATEGORY_TABS_KEY = "category_tabs"

/** Items that sit above the category tabs in the Home list. */
private val KEYS_ABOVE_TABS = setOf("home_sports_strip", HERO_KEY)

/**
 * True once the category tabs have scrolled up to the fixed header, or past it.
 * [visibleItems] holds each visible item's key and its distance from the top of the screen.
 */
internal fun areCategoryTabsPinned(visibleItems: List<Pair<Any, Int>>, headerHeightPx: Int): Boolean {
    if (visibleItems.isEmpty()) return false
    val tabs = visibleItems.firstOrNull { it.first == CATEGORY_TABS_KEY }
    return if (tabs != null) tabs.second < headerHeightPx else visibleItems.none { it.first in KEYS_ABOVE_TABS }
}

@Composable
private fun CategoryTabs(
    tabs: List<HomeFilterTab>,
    selected: HomeFilterTab,
    onSelect: (HomeFilterTab) -> Unit,
    modifier: Modifier = Modifier
) {
    FlickChipRow(
        options = tabs.map { it.label },
        selectedIndex = tabs.indexOf(selected).coerceAtLeast(0),
        onSelected = { index -> tabs.getOrNull(index)?.let(onSelect) },
        modifier = modifier.fillMaxWidth().padding(vertical = Dimens.spacing12)
    )
}

/**
 * TVs normally scroll every focused item to a third of the way down, which pushed the live scores and
 * the featured title off screen as soon as Home opened. Here the page moves only when the item is
 * under the pinned tabs or past the bottom edge.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeScrollBehavior(isTV: Boolean, content: @Composable () -> Unit) {
    if (isTV) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides TvHomeScroll, content = content)
    } else {
        content()
    }
}

@OptIn(ExperimentalFoundationApi::class)
private object TvHomeScroll : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val start = containerSize * 0.3f
        val end = containerSize * 0.97f
        return when {
            offset < start || size > end - start -> offset - start
            offset + size > end -> offset + size - end
            else -> 0f
        }
    }
}
