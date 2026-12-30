package com.euthopiar.ui.search

import com.euthopiar.ui.components.touchOnly
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.euthopiar.core.model.MediaItem
import com.euthopiar.core.model.MediaType
import com.euthopiar.ui.components.AnchoredInWindowGlassPopup
import com.euthopiar.ui.components.OfflineBanner
import com.euthopiar.ui.components.tvFocusable
import com.euthopiar.ui.longpress.LocalLongPressHazeState
import com.euthopiar.ui.navigation.LocalTabReselection
import com.euthopiar.ui.navigation.NavTab
import com.euthopiar.ui.navigation.ObserveScrollForNavbar
import com.euthopiar.ui.theme.AppTypography
import com.euthopiar.ui.theme.Dimens
import com.euthopiar.ui.theme.EuthopiarMotionTokens
import com.euthopiar.ui.theme.LocalAmoledMode
import com.euthopiar.ui.theme.LocalNavigationLayout
import com.euthopiar.ui.theme.LocalReduceMotion
import com.euthopiar.ui.theme.Motion
import com.euthopiar.ui.theme.ShapeCard
import com.euthopiar.ui.theme.ShapeFull
import com.euthopiar.ui.theme.ShapeM
import com.euthopiar.ui.theme.ShapeS
import com.euthopiar.ui.theme.TextPrimary
import com.euthopiar.ui.theme.adaptiveHorizontalSafePadding
import com.euthopiar.ui.theme.euthopiarGlassCard
import com.euthopiar.ui.theme.gpuStaggeredEntrance
import com.euthopiar.ui.theme.pressable
import com.euthopiar.ui.theme.rememberWindowDimensions
import com.euthopiar.ui.theme.tabularNumbers
import com.euthopiar.ui.util.UserError
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val ALL_TYPE_OPTIONS = listOf("All types", "Movies", "Series", "Anime", "Live TV")
private val GENRE_OPTIONS = listOf(
    "All genres", "Action", "Comedy", "Drama", "Sci-Fi", "Animation",
    "Thriller", "Horror", "Fantasy", "Romance", "Crime", "Mystery",
    "Adventure", "Documentaries"
)
private val YEAR_OPTIONS = listOf(
    "Any year", "2026", "2025", "2024", "2023", "2022", "2021", "2020",
    "2010s", "2000s", "1990s", "Classic"
)

@Composable
fun SearchScreen(
    onMediaClick: (MediaItem) -> Unit,
    onPlayMedia: ((MediaItem) -> Unit)? = null,
    onNavigateToPluginManager: (() -> Unit)? = null,
    viewModel: SearchViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val query by viewModel.currentQuery.collectAsState()
    val recentSearches by viewModel.recentSearches.collectAsState()
    val isResultsActive by viewModel.isResultsActive.collectAsState()
    val selectedType by viewModel.selectedTypeFilter.collectAsState()
    val selectedGenre by viewModel.selectedGenreFilter.collectAsState()
    val selectedYear by viewModel.selectedYearFilter.collectAsState()
    val selectedSort by viewModel.selectedSort.collectAsState()
    val cachedTrending by viewModel.cachedTrendingItems.collectAsState()
    val isRefining by viewModel.isRefining.collectAsState()

    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val reduceMotion = LocalReduceMotion.current
    val windowDimensions = rememberWindowDimensions()
    val navLayout = LocalNavigationLayout.current
    val isWideScreen = windowDimensions.isWideViewport
    val listBottomClearance = navLayout.recommendedBottomContentPadding

    val searchHazeState = rememberHazeState()
    val scope = rememberCoroutineScope()
    val revealedKeys = remember { mutableSetOf<Any>() }

    // Dropdown popover state (only one open at a time)
    var openDropdown by remember { mutableStateOf<String?>(null) } // "type", "genre", "year", "sort", null

    // Search input focus state for border highlight
    var isSearchFocused by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }
    val searchBarFocusScale by animateFloatAsState(
        targetValue = if (isSearchFocused && !reduceMotion) 1.005f else 1f,
        animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringSnappy,
        label = "searchFocusScale"
    )

    // Text field state with cursor selection control
    var textFieldValue by remember {
        mutableStateOf(TextFieldValue(text = query, selection = TextRange(query.length)))
    }

    LaunchedEffect(query) {
        if (textFieldValue.text != query) {
            textFieldValue = TextFieldValue(text = query, selection = TextRange(query.length))
        }
    }

    // First entrance animation state using physics springs
    var hasPlayedEntrance by rememberSaveable { mutableStateOf(false) }
    val shouldAnimateEntrance = remember { !reduceMotion && !hasPlayedEntrance }

    val headlineAnim1 = remember { Animatable(if (shouldAnimateEntrance) 0f else 1f) }
    val headlineAnim2 = remember { Animatable(if (shouldAnimateEntrance) 0f else 1f) }
    val searchBarAnim = remember { Animatable(if (shouldAnimateEntrance) 0f else 1f) }
    val contentAnim = remember { Animatable(if (shouldAnimateEntrance) 0f else 1f) }

    var isClearingRecents by remember { mutableStateOf(false) }
    var removingRecentQuery by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        if (shouldAnimateEntrance) {
            launch {
                headlineAnim1.animateTo(1f, animationSpec = EuthopiarMotionTokens.SpringSheet)
            }
            launch {
                delay(30)
                headlineAnim2.animateTo(1f, animationSpec = EuthopiarMotionTokens.SpringSheet)
            }
            launch {
                delay(60)
                searchBarAnim.animateTo(1f, animationSpec = EuthopiarMotionTokens.SpringSheet)
            }
            launch {
                delay(90)
                contentAnim.animateTo(1f, animationSpec = EuthopiarMotionTokens.SpringSheet)
            }
            hasPlayedEntrance = true
        } else {
            headlineAnim1.snapTo(1f)
            headlineAnim2.snapTo(1f)
            searchBarAnim.snapTo(1f)
            contentAnim.snapTo(1f)
        }
    }

    // Toast state for undoing cleared recents
    var toastVisible by remember { mutableStateOf(false) }
    var previousRecentSearches by remember { mutableStateOf<List<String>>(emptyList()) }

    // Dismiss toast on typing
    LaunchedEffect(query) {
        if (query.isNotBlank() && toastVisible) {
            toastVisible = false
        }
    }

    // Back handling: Intercept back gesture on Results screen to glide back to Search screen
    BackHandler(enabled = isResultsActive) {
        viewModel.backToSearch()
    }

    val searchListState = rememberLazyListState()
    val resultsListState = rememberLazyListState()
    val navbarVisible = com.euthopiar.ui.navigation.LocalNavbarVisible.current

    LaunchedEffect(Unit) {
        navbarVisible.value = true
    }

    // Animate floating navbar hide on scroll down, show on scroll up (bottom navbar only)
    if (isResultsActive) {
        ObserveScrollForNavbar(resultsListState)
    } else {
        ObserveScrollForNavbar(searchListState)
    }

    // Tab reselection: Tapping Search tab while on Results screen returns to root Search screen, or scrolls to top
    val tabReselectionEvents = LocalTabReselection.current
    LaunchedEffect(tabReselectionEvents) {
        tabReselectionEvents.collect { tab ->
            if (tab == NavTab.SEARCH) {
                if (isResultsActive) {
                    viewModel.backToSearch()
                } else {
                    if (searchListState.firstVisibleItemIndex > 0 || searchListState.firstVisibleItemScrollOffset > 0) {
                        searchListState.animateScrollToItem(0)
                    }
                }
            }
        }
    }

    // Dismiss keyboard on scrolling without clearing focus abruptly during fling
    val isSearchScrolling by remember { derivedStateOf { searchListState.isScrollInProgress } }
    val isResultsScrolling by remember { derivedStateOf { resultsListState.isScrollInProgress } }
    LaunchedEffect(isSearchScrolling || isResultsScrolling) {
        if (isSearchScrolling || isResultsScrolling) {
            keyboardController?.hide()
            openDropdown = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }

    CompositionLocalProvider(LocalLongPressHazeState provides searchHazeState) {
    Box(modifier = modifier.fillMaxSize()) {
        SearchAmbientHazeBackground(
            hazeState = searchHazeState,
            modifier = Modifier
                .fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .adaptiveHorizontalSafePadding()
                    .touchOnly()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        openDropdown = null
                    }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding()
                        .then(
                            if (isWideScreen) {
                                Modifier
                                    .widthIn(max = Dimens.maxContentWidth)
                                    .align(Alignment.Center)
                            } else {
                                Modifier.fillMaxWidth()
                            }
                        )
                        .padding(horizontal = Dimens.spacing20)
                ) {
                    // 1. Collapsing Top Headline: "Find\nsomething." (single compact line in compact landscape height)
                    AnimatedVisibility(
                        visible = !isResultsActive,
                        enter = if (reduceMotion) fadeIn(snap()) else (
                            fadeIn(animationSpec = tween(Motion.DurationPopoverEnter, easing = Motion.EaseOutQuint)) +
                            expandVertically(
                                animationSpec = EuthopiarMotionTokens.SpringAccordionSize,
                                expandFrom = Alignment.Bottom
                            )
                        ),
                        exit = if (reduceMotion) fadeOut(snap()) else (
                            fadeOut(animationSpec = tween(Motion.DurationExit)) +
                            shrinkVertically(
                                animationSpec = EuthopiarMotionTokens.SpringAccordionSize,
                                shrinkTowards = Alignment.Top
                            )
                        )
                    ) {
                        if (windowDimensions.isCompactHeight) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = Dimens.spacing8),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = "Find something.",
                                    style = SearchTokens.LargeHeadline.copy(fontSize = 26.sp, lineHeight = 30.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.graphicsLayer {
                                        alpha = headlineAnim1.value
                                        translationY = (1f - headlineAnim1.value) * 8.dp.toPx()
                                    }
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = Dimens.spacing16, bottom = Dimens.spacing8),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "Find",
                                        style = SearchTokens.LargeHeadline,
                                        modifier = Modifier.graphicsLayer {
                                            alpha = headlineAnim1.value
                                            translationY = (1f - headlineAnim1.value) * 12.dp.toPx()
                                        }
                                    )
                                    Text(
                                        text = "something.",
                                        style = SearchTokens.LargeHeadline,
                                        modifier = Modifier.graphicsLayer {
                                            alpha = headlineAnim2.value
                                            translationY = (1f - headlineAnim2.value) * 12.dp.toPx()
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // 2. SEARCH BAR ROW (GPU focus scale, 48dp touch floor)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(Dimens.minTouchTarget),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Back button on Results screen (48dp touch floor, 40dp visual glass)
                        AnimatedVisibility(
                            visible = isResultsActive,
                            enter = if (reduceMotion) fadeIn(snap()) else (
                                fadeIn(animationSpec = tween(Motion.DurationEnter, easing = Motion.EaseOutQuint)) +
                                scaleIn(initialScale = 0.92f, animationSpec = EuthopiarMotionTokens.SpringSnappy)
                            ),
                            exit = if (reduceMotion) fadeOut(snap()) else (
                                fadeOut(animationSpec = tween(Motion.DurationExit)) +
                                scaleOut(targetScale = 0.92f, animationSpec = tween(Motion.DurationExit))
                            )
                        ) {
                            Row {
                                Box(
                                    modifier = Modifier
                                        .size(Dimens.minTouchTarget)
                                        .tvFocusable(shape = ShapeM)
                                        .pressable(
                                            role = Role.Button,
                                            onClickLabel = "Back to search",
                                            onClick = { viewModel.backToSearch() }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(Dimens.spacing40)
                                            .searchGlassSurface(
                                                shape = ShapeM,
                                                hazeState = searchHazeState
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                            contentDescription = "Back",
                                            tint = TextPrimary,
                                            modifier = Modifier.size(Dimens.iconM)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(Dimens.spacing8))
                            }
                        }

                        // Glass Search Bar (GPU transforms only, no layout-thrashing animateContentSize)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    scaleX = searchBarFocusScale
                                    scaleY = searchBarFocusScale
                                    if (!isResultsActive) {
                                        alpha = searchBarAnim.value
                                        translationY = (1f - searchBarAnim.value) * 12.dp.toPx()
                                    }
                                }
                                .searchGlassSurface(
                                    shape = ShapeCard,
                                    hazeState = searchHazeState,
                                    isActive = isSearchFocused
                                )
                                .pressable(
                                    scaleDown = 0.985f,
                                    role = Role.Button,
                                    onClickLabel = "Search input field",
                                    onClick = {
                                        textFieldValue = textFieldValue.copy(selection = TextRange(textFieldValue.text.length))
                                        searchFocusRequester.requestFocus()
                                        keyboardController?.show()
                                    }
                                )
                                .padding(start = Dimens.spacing16, end = Dimens.spacing4),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = null,
                                    tint = if (isSearchFocused || query.isNotBlank()) TextPrimary else SearchTokens.TextMuted,
                                    modifier = Modifier.size(Dimens.iconM)
                                )

                                Spacer(modifier = Modifier.width(Dimens.spacing12))

                                Box(modifier = Modifier.weight(1f)) {
                                    if (query.isEmpty()) {
                                        Text(
                                            text = "Movies, series, anime",
                                            style = AppTypography.bodyLarge.copy(fontSize = 15.sp, color = SearchTokens.TextMuted),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    BasicTextField(
                                        value = textFieldValue,
                                        onValueChange = { newValue ->
                                            textFieldValue = newValue
                                            if (newValue.text != query) {
                                                viewModel.onQueryChange(newValue.text)
                                            }
                                        },
                                        singleLine = true,
                                        textStyle = AppTypography.bodyLarge.copy(fontSize = 15.sp, color = TextPrimary),
                                        cursorBrush = SolidColor(TextPrimary),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(searchFocusRequester)
                                            .onFocusChanged { isSearchFocused = it.isFocused },
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = {
                                            keyboardController?.hide()
                                            focusManager.clearFocus()
                                            viewModel.submitImmediateSearch(textFieldValue.text)
                                        })
                                    )
                                }

                                // Trailing slot: 48dp accessible hit target for Clear or Refinement spinner
                                Box(
                                    modifier = Modifier.size(Dimens.minTouchTarget),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isRefining) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(Dimens.iconS),
                                            color = TextPrimary.copy(alpha = 0.75f),
                                            strokeWidth = 2.dp
                                        )
                                    } else if (query.isNotEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .tvFocusable(shape = ShapeFull)
                                                .pressable(
                                                    role = Role.Button,
                                                    onClickLabel = "Clear search",
                                                    onClick = {
                                                        viewModel.clearQuery()
                                                        textFieldValue = TextFieldValue("", TextRange.Zero)
                                                        searchFocusRequester.requestFocus()
                                                        keyboardController?.show()
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = "Clear search",
                                                tint = SearchTokens.TextMuted,
                                                modifier = Modifier.size(Dimens.iconS)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(Dimens.spacing8))

                    // 3. FILTER DROPDOWN ROW (Equal-width, persistent across Search and Results screens)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Dimens.spacing8)
                    ) {
                        // 1. All Types Dropdown
                        val currentTypeLabel = when (selectedType) {
                            MediaType.MOVIE -> "Movies"
                            MediaType.TV_SERIES -> "Series"
                            MediaType.ANIME -> "Anime"
                            MediaType.LIVE_TV -> "Live TV"
                            null -> "All types"
                        }
                        SearchGlassDropdown(
                            label = "All types",
                            selectedValue = if (selectedType != null) currentTypeLabel else null,
                            options = ALL_TYPE_OPTIONS,
                            onSelect = { option ->
                                val newType = when (option) {
                                    "Movies" -> MediaType.MOVIE
                                    "Series" -> MediaType.TV_SERIES
                                    "Anime" -> MediaType.ANIME
                                    "Live TV" -> MediaType.LIVE_TV
                                    else -> null
                                }
                                viewModel.setTypeFilter(newType)
                            },
                            isExpanded = openDropdown == "type",
                            onToggleExpand = { openDropdown = if (openDropdown == "type") null else "type" },
                            onDismiss = { if (openDropdown == "type") openDropdown = null },
                            hazeState = searchHazeState,
                            modifier = Modifier.weight(1f)
                        )

                        // 2. Genre Dropdown (anchors to TopCenter to prevent right edge screen overflow)
                        SearchGlassDropdown(
                            label = "Genre",
                            selectedValue = selectedGenre,
                            options = GENRE_OPTIONS,
                            onSelect = { option ->
                                viewModel.setGenreFilter(option)
                            },
                            isExpanded = openDropdown == "genre",
                            onToggleExpand = { openDropdown = if (openDropdown == "genre") null else "genre" },
                            onDismiss = { if (openDropdown == "genre") openDropdown = null },
                            hazeState = searchHazeState,
                            isCenter = true,
                            modifier = Modifier.weight(1f)
                        )

                        // 3. Year Dropdown (trailing pill anchors inward to Alignment.TopEnd)
                        SearchGlassDropdown(
                            label = "Year",
                            selectedValue = selectedYear,
                            options = YEAR_OPTIONS,
                            onSelect = { option ->
                                viewModel.setYearFilter(option)
                            },
                            isExpanded = openDropdown == "year",
                            onToggleExpand = { openDropdown = if (openDropdown == "year") null else "year" },
                            onDismiss = { if (openDropdown == "year") openDropdown = null },
                            hazeState = searchHazeState,
                            isTrailing = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(Dimens.spacing8))

                    // Offline Awareness Banner
                    OfflineBanner()

                    // MAIN CONTENT CONTAINER: Smooth transition between Search screen and Results screen
                    AnimatedContent(
                        targetState = isResultsActive,
                        modifier = Modifier.hazeSource(state = searchHazeState),
                        transitionSpec = {
                            if (reduceMotion) {
                                fadeIn(snap()) togetherWith fadeOut(snap())
                            } else {
                                (fadeIn(animationSpec = tween(Motion.DurationPopoverEnter, delayMillis = 40)) +
                                 slideInVertically(animationSpec = EuthopiarMotionTokens.SpringAccordion) { it / 6 }) togetherWith
                                (fadeOut(animationSpec = tween(Motion.DurationExit)) +
                                 slideOutVertically(animationSpec = tween(Motion.DurationExit)) { -it / 8 })
                            }
                        },
                        label = "SearchToResultsTransition"
                    ) { resultsActive ->
                        if (!resultsActive) {
                            // ----------------------------------------------------
                            // PART 2: SEARCH SCREEN (Before query submitted)
                            // ----------------------------------------------------
                            LazyColumn(
                                state = searchListState,
                                contentPadding = PaddingValues(bottom = listBottomClearance, top = Dimens.spacing8),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                // 1. Recent Searches Section (hidden if empty, collapses on Clear All)
                                if (recentSearches.isNotEmpty() || isClearingRecents) {
                                    item(key = "recent_section") {
                                        AnimatedVisibility(
                                            visible = !isClearingRecents && recentSearches.isNotEmpty(),
                                            enter = if (reduceMotion) fadeIn(snap()) else fadeIn(tween(Motion.DurationPopoverEnter)) + expandVertically(EuthopiarMotionTokens.SpringAccordionSize),
                                            exit = if (reduceMotion) fadeOut(snap()) else fadeOut(tween(Motion.DurationExit)) + shrinkVertically(EuthopiarMotionTokens.SpringAccordionSize)
                                        ) {
                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .graphicsLayer {
                                                            alpha = contentAnim.value
                                                        }
                                                        .padding(top = Dimens.spacing8, bottom = Dimens.spacing4),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "Recent",
                                                        style = SearchTokens.SectionLabel
                                                    )

                                                    Box(
                                                        modifier = Modifier
                                                            .defaultMinSize(minWidth = Dimens.minTouchTarget, minHeight = Dimens.minTouchTarget)
                                                            .tvFocusable(shape = ShapeS)
                                                            .pressable(
                                                                role = Role.Button,
                                                                onClickLabel = "Clear all recent searches",
                                                                onClick = {
                                                                    scope.launch {
                                                                        isClearingRecents = true
                                                                        delay(if (reduceMotion) 0L else 200L)
                                                                        previousRecentSearches = recentSearches
                                                                        viewModel.clearRecentSearches()
                                                                        isClearingRecents = false
                                                                        toastVisible = true
                                                                    }
                                                                }
                                                            )
                                                            .padding(horizontal = Dimens.spacing8),
                                                        contentAlignment = Alignment.CenterEnd
                                                    ) {
                                                        Text(
                                                            text = "Clear all",
                                                            style = AppTypography.bodySmall.copy(color = SearchTokens.TextMuted)
                                                        )
                                                    }
                                                }

                                                Spacer(modifier = Modifier.height(Dimens.spacing4))
                                                SearchHairlineDivider()

                                                recentSearches.take(6).forEachIndexed { _, recent ->
                                                    val rowVisible = removingRecentQuery != recent
                                                    AnimatedVisibility(
                                                        visible = rowVisible,
                                                        exit = if (reduceMotion) fadeOut(snap()) else fadeOut(tween(Motion.DurationExit)) + shrinkVertically(EuthopiarMotionTokens.SpringAccordionSize)
                                                    ) {
                                                        RecentSearchRow(
                                                            query = recent,
                                                            onClick = {
                                                                keyboardController?.hide()
                                                                viewModel.submitImmediateSearch(recent)
                                                            },
                                                            onRemove = {
                                                                scope.launch {
                                                                    removingRecentQuery = recent
                                                                    delay(if (reduceMotion) 0L else 160L)
                                                                    viewModel.removeRecentSearch(recent)
                                                                    removingRecentQuery = null
                                                                }
                                                            },
                                                            modifier = Modifier.graphicsLayer {
                                                                alpha = contentAnim.value
                                                            }
                                                        )
                                                    }
                                                }

                                                Spacer(modifier = Modifier.height(Dimens.spacing16))
                                            }
                                        }
                                    }
                                }

                                // 2. Trending Today Section
                                item(key = "trending_header") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .graphicsLayer {
                                                alpha = contentAnim.value
                                            }
                                            .padding(top = Dimens.spacing8, bottom = Dimens.spacing4)
                                    ) {
                                        Text(
                                            text = "Trending today",
                                            style = SearchTokens.SectionLabel
                                        )
                                        Spacer(modifier = Modifier.height(Dimens.spacing8))
                                        SearchHairlineDivider()
                                    }
                                }

                                val trendingList = (uiState as? SearchUiState.Trending)?.items ?: cachedTrending
                                if (trendingList.isEmpty() && (uiState as? SearchUiState.Trending)?.isLoading == true) {
                                    items(5) {
                                        ResultSkeletonRow(isFirst = false)
                                    }
                                } else {
                                    itemsIndexed(
                                        items = trendingList.take(10),
                                        key = { _, item -> "trending_${item.id}_${item.provider ?: "p"}" }
                                    ) { index, item ->
                                        val rowKey = "trending_${item.id}_${item.provider ?: "p"}"
                                        TrendingRankedRow(
                                            rank = index + 1,
                                            item = item,
                                            onClick = { onMediaClick(item) },
                                            modifier = Modifier
                                                .animateItem()
                                                .gpuStaggeredEntrance(
                                                    key = rowKey,
                                                    index = index,
                                                    revealedKeys = revealedKeys,
                                                    translateY = 8.dp
                                                )
                                        )
                                    }
                                }
                            }
                        } else {
                            // ----------------------------------------------------
                            // PART 3: RESULTS SCREEN (After query submitted)
                            // ----------------------------------------------------
                            val resultsHeadlineAnim = remember { Animatable(if (reduceMotion) 1f else 0f) }
                            LaunchedEffect(query) {
                                if (!reduceMotion) {
                                    resultsHeadlineAnim.snapTo(0f)
                                    resultsHeadlineAnim.animateTo(1f, animationSpec = EuthopiarMotionTokens.SpringSheet)
                                } else {
                                    resultsHeadlineAnim.snapTo(1f)
                                }
                                if (resultsListState.firstVisibleItemIndex > 0 || resultsListState.firstVisibleItemScrollOffset > 0) {
                                    resultsListState.scrollToItem(0)
                                }
                            }

                            // Compute filtered and sorted results
                            val rawResults = (uiState as? SearchUiState.Results)?.items ?: emptyList()
                            val filteredResults = remember(rawResults, selectedType, selectedGenre, selectedYear, selectedSort, query) {
                                var list = rawResults

                                // Type filter
                                if (selectedType != null) {
                                    list = list.filter { it.type == selectedType }
                                }

                                // Year filter
                                if (!selectedYear.isNullOrBlank() && selectedYear != "Any year") {
                                    list = list.filter { item ->
                                        val y = item.year ?: return@filter false
                                        when (selectedYear) {
                                            "2026" -> y == 2026
                                            "2025" -> y == 2025
                                            "2024" -> y == 2024
                                            "2023" -> y == 2023
                                            "2022" -> y == 2022
                                            "2021" -> y == 2021
                                            "2020" -> y == 2020
                                            "2010s" -> y in 2010..2019
                                            "2000s" -> y in 2000..2009
                                            "1990s" -> y in 1990..1999
                                            "Classic" -> y < 1990
                                            else -> selectedYear!!.toIntOrNull()?.let { y == it } ?: true
                                        }
                                    }
                                }

                                // Genre filter
                                if (!selectedGenre.isNullOrBlank() && selectedGenre != "All genres") {
                                    list = list.filter { item ->
                                        item.genres.any { it.equals(selectedGenre, ignoreCase = true) } ||
                                        item.title.contains(selectedGenre!!, ignoreCase = true) ||
                                        (selectedGenre.equals("Anime", ignoreCase = true) && item.type == MediaType.ANIME)
                                    }
                                }

                                // Sort
                                when (selectedSort) {
                                    SearchSortOption.BEST_MATCH -> {
                                        val q = query.trim().lowercase()
                                        list.sortedWith(
                                            compareByDescending<MediaItem> { it.title.trim().lowercase() == q }
                                                .thenByDescending { it.title.trim().lowercase().startsWith(q) }
                                                .thenByDescending { it.rating?.toFloatOrNull() ?: 0f }
                                        )
                                    }
                                    SearchSortOption.RATING -> {
                                        list.sortedByDescending { it.rating?.toFloatOrNull() ?: 0f }
                                    }
                                    SearchSortOption.NEWEST -> {
                                        list.sortedByDescending { it.year ?: 0 }
                                    }
                                    SearchSortOption.A_TO_Z -> {
                                        list.sortedBy { it.title.lowercase() }
                                    }
                                }
                            }

                            val listAlpha by animateFloatAsState(
                                targetValue = if (isRefining) 0.72f else 1f,
                                animationSpec = if (reduceMotion) tween(0) else tween(140),
                                label = "resultsListDimming"
                            )

                            LazyColumn(
                                state = resultsListState,
                                contentPadding = PaddingValues(bottom = listBottomClearance, top = 8.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = listAlpha }
                            ) {
                                // 1. Query Headline & Count / Sort Bar
                                item(key = "query_headline_section") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .graphicsLayer {
                                                alpha = resultsHeadlineAnim.value
                                                translationY = (1f - resultsHeadlineAnim.value) * 12.dp.toPx()
                                            }
                                            .padding(top = 10.dp, bottom = 12.dp)
                                    ) {
                                        // Large Searched Query Headline
                                        Text(
                                            text = query.ifBlank { "Search" },
                                            style = SearchTokens.QueryHeadline,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )

                                        Spacer(modifier = Modifier.height(8.dp))

                                        // Count on left, Sort Dropdown on right
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            val countText = when (uiState) {
                                                is SearchUiState.Searching -> "Searching…"
                                                is SearchUiState.Results -> if (isRefining) "Searching…" else "${filteredResults.size} result${if (filteredResults.size != 1) "s" else ""}"
                                                is SearchUiState.Empty -> "0 results"
                                                is SearchUiState.Error -> "Error"
                                                else -> ""
                                            }

                                            AnimatedContent(
                                                targetState = countText,
                                                transitionSpec = {
                                                    if (reduceMotion) {
                                                        fadeIn(snap()) togetherWith fadeOut(snap())
                                                    } else {
                                                        (slideInVertically { height -> height / 2 } + fadeIn(tween(140))) togetherWith
                                                        (slideOutVertically { height -> -height / 2 } + fadeOut(tween(110)))
                                                    }
                                                },
                                                modifier = Modifier
                                                    .weight(1f, fill = false)
                                                    .semantics { liveRegion = LiveRegionMode.Polite },
                                                label = "resultCountTransition"
                                            ) { targetCount ->
                                                Text(
                                                    text = targetCount,
                                                    style = AppTypography.bodySmall.copy(color = SearchTokens.TextMuted).tabularNumbers(),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            // Unified glass Sort dropdown with 48dp touch floor
                                            Box(
                                                modifier = Modifier.height(Dimens.minTouchTarget),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                var isSortPopupRendered by remember { mutableStateOf(false) }
                                                val sortPopupAnim = remember { Animatable(0f) }

                                                val sortChevronAngle by animateFloatAsState(
                                                    targetValue = if (openDropdown == "sort") 180f else 0f,
                                                    animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringSnappy,
                                                    label = "sortChevronAngle"
                                                )

                                                LaunchedEffect(openDropdown == "sort") {
                                                    if (openDropdown == "sort") {
                                                        isSortPopupRendered = true
                                                        if (reduceMotion) {
                                                            sortPopupAnim.snapTo(1f)
                                                        } else {
                                                            sortPopupAnim.animateTo(1f, EuthopiarMotionTokens.SpringDialogScale)
                                                        }
                                                    } else if (isSortPopupRendered) {
                                                        if (reduceMotion) {
                                                            sortPopupAnim.snapTo(0f)
                                                            isSortPopupRendered = false
                                                        } else {
                                                            sortPopupAnim.animateTo(0f, tween(Motion.DurationPopoverExit, easing = Motion.EaseOutQuint))
                                                            isSortPopupRendered = false
                                                        }
                                                    }
                                                }

                                                var sortTriggerBounds by remember { mutableStateOf<Rect?>(null) }

                                                Box(
                                                    modifier = Modifier
                                                        .width(128.dp)
                                                        .height(Dimens.chipHeight)
                                                        .onGloballyPositioned { sortTriggerBounds = it.boundsInRoot() }
                                                        .searchGlassSurface(
                                                            shape = ShapeM,
                                                            hazeState = searchHazeState,
                                                            isActive = openDropdown == "sort"
                                                        )
                                                        .tvFocusable(shape = ShapeM)
                                                        .pressable(
                                                            role = Role.DropdownList,
                                                            onClickLabel = "Sort by ${selectedSort.displayName}",
                                                            onClick = {
                                                                openDropdown = if (openDropdown == "sort") null else "sort"
                                                            }
                                                        )
                                                        .padding(horizontal = Dimens.spacing12),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text(
                                                            text = selectedSort.displayName,
                                                            style = AppTypography.bodySmall.copy(
                                                                fontWeight = FontWeight.Normal,
                                                                color = TextPrimary
                                                            ),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false)
                                                        )

                                                        Spacer(modifier = Modifier.width(Dimens.spacing4))

                                                        Icon(
                                                            imageVector = Icons.Outlined.KeyboardArrowDown,
                                                            contentDescription = null,
                                                            tint = SearchTokens.TextMuted,
                                                            modifier = Modifier
                                                                .size(Dimens.iconS)
                                                                .graphicsLayer { rotationZ = sortChevronAngle }
                                                        )
                                                    }
                                                }

                                                if (isSortPopupRendered) {
                                                    val density = LocalDensity.current
                                                    val sortScale = EuthopiarMotionTokens.PopoverInitialScale + ((1f - EuthopiarMotionTokens.PopoverInitialScale) * sortPopupAnim.value)
                                                    val sortAlpha = sortPopupAnim.value
                                                    val sortOffsetY = (1f - sortPopupAnim.value) * (-6f) * density.density

                                                    AnchoredInWindowGlassPopup(
                                                        overlayKey = "search_sort_dropdown",
                                                        visible = true,
                                                        triggerBoundsInRoot = sortTriggerBounds,
                                                        alignment = Alignment.TopEnd,
                                                        verticalOffsetPx = with(density) { Dimens.minTouchTarget.roundToPx() },
                                                        onDismissRequest = { openDropdown = null }
                                                    ) { inWindowHaze ->
                                                        val isAmoled = LocalAmoledMode.current
                                                        Box(
                                                            modifier = Modifier
                                                                .width(152.dp)
                                                                .graphicsLayer {
                                                                    scaleX = sortScale
                                                                    scaleY = sortScale
                                                                    alpha = sortAlpha
                                                                    translationY = sortOffsetY
                                                                    transformOrigin = TransformOrigin(1f, 0f)
                                                                }
                                                                .euthopiarGlassCard(
                                                                    shape = ShapeCard,
                                                                    hazeState = inWindowHaze,
                                                                    isAmoled = isAmoled,
                                                                    useSpecularBrush = true
                                                                )
                                                                .padding(vertical = Dimens.spacing4)
                                                        ) {
                                                            Column {
                                                                SearchSortOption.entries.forEachIndexed { idx, opt ->
                                                                    val isPicked = opt == selectedSort
                                                                    Row(
                                                                        modifier = Modifier
                                                                            .fillMaxWidth()
                                                                            .heightIn(min = Dimens.minTouchTarget)
                                                                            .tvFocusable(shape = ShapeS)
                                                                            .pressable(
                                                                                role = Role.RadioButton,
                                                                                onClickLabel = "Sort by ${opt.displayName}",
                                                                                onClick = {
                                                                                    viewModel.setSort(opt)
                                                                                    openDropdown = null
                                                                                }
                                                                            )
                                                                            .padding(horizontal = Dimens.spacing12),
                                                                        verticalAlignment = Alignment.CenterVertically,
                                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                                    ) {
                                                                        Text(
                                                                            text = opt.displayName,
                                                                            style = AppTypography.bodySmall.copy(
                                                                                fontSize = 13.sp,
                                                                                fontWeight = if (isPicked) FontWeight.Medium else FontWeight.Normal,
                                                                                color = if (isPicked) TextPrimary else SearchTokens.TextMuted
                                                                            ),
                                                                            maxLines = 1,
                                                                            overflow = TextOverflow.Ellipsis,
                                                                            modifier = Modifier.weight(1f, fill = false)
                                                                        )
                                                                        if (isPicked) {
                                                                            Spacer(modifier = Modifier.width(Dimens.spacing8))
                                                                            Icon(
                                                                                imageVector = Icons.Outlined.Check,
                                                                                contentDescription = "Selected",
                                                                                tint = TextPrimary,
                                                                                modifier = Modifier.size(Dimens.iconS)
                                                                            )
                                                                        }
                                                                    }

                                                                    if (idx < SearchSortOption.entries.lastIndex) {
                                                                        SearchHairlineDivider(
                                                                            modifier = Modifier.padding(horizontal = Dimens.spacing12)
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(Dimens.spacing8))
                                        SearchHairlineDivider()
                                    }
                                }

                                // 2. Body States (Loading, Results, No Results, Error)
                                when (uiState) {
                                    is SearchUiState.Searching -> {
                                        items(6) { index ->
                                            ResultSkeletonRow(isFirst = index == 0)
                                        }
                                    }

                                    is SearchUiState.Empty -> {
                                        item(key = "no_results_card") {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = Dimens.spacing24),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Text(
                                                    text = "No results for \"$query\"",
                                                    style = AppTypography.titleMedium.copy(fontWeight = FontWeight.Medium, color = TextPrimary),
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )

                                                Spacer(modifier = Modifier.height(Dimens.spacing8))

                                                Text(
                                                    text = "Check the spelling or try fewer filters.",
                                                    style = AppTypography.bodyMedium.copy(fontSize = 13.sp, color = SearchTokens.TextMuted)
                                                )

                                                val hasActiveFilter = selectedType != null || !selectedGenre.isNullOrBlank() || !selectedYear.isNullOrBlank()
                                                if (hasActiveFilter) {
                                                    Spacer(modifier = Modifier.height(Dimens.spacing16))
                                                    Box(
                                                        modifier = Modifier
                                                            .heightIn(min = Dimens.minTouchTarget)
                                                            .searchGlassSurface(
                                                                shape = ShapeM,
                                                                hazeState = searchHazeState
                                                            )
                                                            .tvFocusable(shape = ShapeM)
                                                            .pressable(
                                                                role = Role.Button,
                                                                onClickLabel = "Clear filters",
                                                                onClick = { viewModel.clearFilters() }
                                                            )
                                                            .padding(horizontal = Dimens.spacing16, vertical = Dimens.spacing12),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = "Clear filters",
                                                            style = AppTypography.labelLarge.copy(fontSize = 13.sp, color = TextPrimary)
                                                        )
                                                    }
                                                }

                                                // Trending suggestions below
                                                if (cachedTrending.isNotEmpty()) {
                                                    Spacer(modifier = Modifier.height(Dimens.spacing32))
                                                    Text(
                                                        text = "Trending today",
                                                        style = SearchTokens.SectionLabel,
                                                        modifier = Modifier.align(Alignment.Start)
                                                    )
                                                    Spacer(modifier = Modifier.height(Dimens.spacing8))
                                                    SearchHairlineDivider()
                                                }
                                            }
                                        }

                                        if (cachedTrending.isNotEmpty()) {
                                            itemsIndexed(
                                                items = cachedTrending.take(6),
                                                key = { _, item -> "empty_trending_${item.id}_${item.provider ?: "p"}" }
                                            ) { index, item ->
                                                TrendingRankedRow(
                                                    rank = index + 1,
                                                    item = item,
                                                    onClick = { onMediaClick(item) },
                                                    modifier = Modifier.animateItem()
                                                )
                                            }
                                        }
                                    }

                                    is SearchUiState.Error -> {
                                        val errState = uiState as SearchUiState.Error
                                        val errLabel = when (errState.error) {
                                            UserError.Offline -> "You appear to be offline"
                                            UserError.Timeout -> "Search timed out"
                                            UserError.NoSources -> "No enabled search providers"
                                            else -> "Couldn't load results"
                                        }
                                        item(key = "error_card") {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = Dimens.spacing48),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Text(
                                                    text = errLabel,
                                                    style = AppTypography.titleMedium.copy(fontWeight = FontWeight.Medium, color = TextPrimary)
                                                )

                                                Spacer(modifier = Modifier.height(Dimens.spacing16))

                                                Box(
                                                    modifier = Modifier
                                                        .heightIn(min = Dimens.minTouchTarget)
                                                        .searchGlassSurface(
                                                            shape = ShapeM,
                                                            hazeState = searchHazeState
                                                        )
                                                        .tvFocusable(shape = ShapeM)
                                                        .pressable(
                                                            role = Role.Button,
                                                            onClickLabel = "Try again",
                                                            onClick = { viewModel.retrySearch() }
                                                        )
                                                        .padding(horizontal = Dimens.spacing20, vertical = Dimens.spacing12),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = "Try again",
                                                        style = AppTypography.labelLarge.copy(fontSize = 13.sp, color = TextPrimary)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    is SearchUiState.Results -> {
                                        if (filteredResults.isEmpty()) {
                                            item(key = "no_filtered_results") {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = Dimens.spacing32),
                                                    horizontalAlignment = Alignment.CenterHorizontally
                                                ) {
                                                    Text(
                                                        text = if (query.isBlank()) "Type to search" else "No matching results",
                                                        style = AppTypography.titleSmall.copy(fontWeight = FontWeight.Medium, fontSize = 17.sp, color = TextPrimary)
                                                    )
                                                    Spacer(modifier = Modifier.height(Dimens.spacing8))
                                                    Text(
                                                        text = if (query.isBlank()) "Enter a title or keyword above." else "Try clearing or relaxing your filters.",
                                                        style = AppTypography.bodyMedium.copy(fontSize = 13.sp, color = SearchTokens.TextMuted)
                                                    )

                                                    val hasActiveFilter = selectedType != null || !selectedGenre.isNullOrBlank() || !selectedYear.isNullOrBlank()
                                                    if (hasActiveFilter && query.isNotBlank()) {
                                                        Spacer(modifier = Modifier.height(Dimens.spacing16))
                                                        Box(
                                                            modifier = Modifier
                                                                .heightIn(min = Dimens.minTouchTarget)
                                                                .searchGlassSurface(
                                                                    shape = ShapeM,
                                                                    hazeState = searchHazeState
                                                                )
                                                                .tvFocusable(shape = ShapeM)
                                                                .pressable(
                                                                    role = Role.Button,
                                                                    onClickLabel = "Clear filters",
                                                                    onClick = { viewModel.clearFilters() }
                                                                )
                                                                .padding(horizontal = Dimens.spacing16, vertical = Dimens.spacing12),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Text(
                                                                text = "Clear filters",
                                                                style = AppTypography.labelLarge.copy(fontSize = 13.sp, color = TextPrimary)
                                                            )
                                                        }
                                                    }

                                                    if (cachedTrending.isNotEmpty()) {
                                                        Spacer(modifier = Modifier.height(Dimens.spacing32))
                                                        Text(
                                                            text = "Trending today",
                                                            style = SearchTokens.SectionLabel,
                                                            modifier = Modifier.align(Alignment.Start)
                                                        )
                                                        Spacer(modifier = Modifier.height(Dimens.spacing8))
                                                        SearchHairlineDivider()
                                                    }
                                                }
                                            }

                                            if (cachedTrending.isNotEmpty()) {
                                                itemsIndexed(
                                                    items = cachedTrending.take(6),
                                                    key = { _, item -> "empty_filtered_trending_${item.id}_${item.provider ?: "p"}" }
                                                ) { index, item ->
                                                    TrendingRankedRow(
                                                        rank = index + 1,
                                                        item = item,
                                                        onClick = { onMediaClick(item) },
                                                        modifier = Modifier.animateItem()
                                                    )
                                                }
                                            }
                                        } else {
                                            itemsIndexed(
                                                items = filteredResults,
                                                key = { _, item -> "${item.id}_${item.provider ?: "item"}" }
                                            ) { index, item ->
                                                val isInitialBatch = remember(query) {
                                                    !resultsListState.isScrollInProgress && resultsListState.firstVisibleItemIndex == 0 && index < 5
                                                }
                                                val rowAnim = remember(item.id, query) { Animatable(if (reduceMotion || !isInitialBatch) 1f else 0f) }
                                                LaunchedEffect(item.id, query) {
                                                    if (!reduceMotion && isInitialBatch) {
                                                        val staggerDelay = index * Motion.DurationStaggerStep
                                                        delay(staggerDelay.toLong())
                                                        rowAnim.animateTo(1f, animationSpec = EuthopiarMotionTokens.SpringSheet)
                                                    } else {
                                                        rowAnim.snapTo(1f)
                                                    }
                                                }
                                                val rowModifier = Modifier
                                                    .animateItem()
                                                    .graphicsLayer {
                                                        alpha = rowAnim.value
                                                        translationY = (1f - rowAnim.value) * 8.dp.toPx()
                                                    }

                                                if (index == 0) {
                                                    // 1. Best match row (larger layout)
                                                    BestMatchResultRow(
                                                        item = item,
                                                        onPlay = {
                                                            if (onPlayMedia != null) {
                                                                onPlayMedia(item)
                                                            } else {
                                                                onMediaClick(item)
                                                            }
                                                        },
                                                        onClick = {
                                                            viewModel.commitSearch(query)
                                                            onMediaClick(item)
                                                        },
                                                        modifier = rowModifier
                                                    )
                                                } else {
                                                    // 2. Compact Result Row
                                                    CompactResultRow(
                                                        item = item,
                                                        onClick = {
                                                            viewModel.commitSearch(query)
                                                            onMediaClick(item)
                                                        },
                                                        modifier = rowModifier
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    else -> {}
                                }
                            }
                        }
                    }
                }

                // Glass Snackbar Toast for "Recent searches cleared" with Undo
                SearchGlassToast(
                    message = "Recent searches cleared",
                    actionLabel = "Undo",
                    onActionClick = {
                        viewModel.undoClearRecentSearches(previousRecentSearches)
                        toastVisible = false
                    },
                    isVisible = toastVisible,
                    hazeState = searchHazeState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = if (navLayout.hasBottomNav) Dimens.bottomClearanceFloating else Dimens.spacing20)
                )

                // Auto-dismiss toast after 4 seconds
                LaunchedEffect(toastVisible) {
                    if (toastVisible) {
                        delay(4000)
                        toastVisible = false
                    }
                }
            }
        }
    }
    }
}
