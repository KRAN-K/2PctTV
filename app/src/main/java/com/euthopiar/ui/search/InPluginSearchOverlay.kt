package com.euthopiar.ui.search

import com.euthopiar.ui.components.tvPopup
import com.euthopiar.ui.components.touchOnly
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import com.euthopiar.core.model.MediaItem
import com.euthopiar.core.registry.PluginRegistry
import com.euthopiar.core.repository.ProviderRepository
import com.euthopiar.ui.components.EmptyState
import com.euthopiar.ui.components.ErrorState
import com.euthopiar.ui.components.PosterCard
import com.euthopiar.ui.components.tvFocusable
import com.euthopiar.ui.theme.*
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import com.euthopiar.ui.util.UserError
import com.euthopiar.ui.util.toUserError
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun InPluginSearchOverlay(
    onDismiss: () -> Unit,
    onMediaClick: (MediaItem) -> Unit,
    registry: PluginRegistry = PluginRegistry.Default,
    repository: ProviderRepository = ProviderRepository.Default,
    modifier: Modifier = Modifier
) {
    val activePlugin by registry.activePlugin.collectAsState()
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val reduceMotion = LocalReduceMotion.current
    val isAmoled = LocalAmoledMode.current
    val density = LocalDensity.current

    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<UserError?>(null) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    val revealedKeys = remember { mutableSetOf<Any>() }
    val windowDimensions = rememberWindowDimensions()
    val gridColumns = windowDimensions.posterGridColumns(
        minItemWidth = 115.dp,
        minCols = 3,
        maxCols = 6,
        reservedStartDp = 0.dp
    )

    val overlayAnim = remember { Animatable(if (reduceMotion) 1f else 0f) }
    var isDismissing by remember { mutableStateOf(false) }
    val dismissWithAnim: () -> Unit = {
        if (!isDismissing) {
            isDismissing = true
            keyboardController?.hide()
            scope.launch {
                if (!reduceMotion) {
                    overlayAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(Motion.DurationExit, easing = Motion.EaseOutQuint)
                    )
                }
                onDismiss()
            }
        }
    }

    BackHandler { dismissWithAnim() }

    LaunchedEffect(Unit) {
        if (!reduceMotion) {
            overlayAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(Motion.DurationEnter, easing = Motion.EaseOutQuint)
            )
        }
        try {
            focusRequester.requestFocus()
        } catch (_: Throwable) {}
    }

    fun triggerSearch(q: String, immediate: Boolean = false) {
        searchJob?.cancel()
        if (q.isBlank()) {
            results = emptyList()
            isLoading = false
            searchError = null
            return
        }
        searchJob = scope.launch {
            if (!immediate) delay(300)
            isLoading = true
            searchError = null
            try {
                val searchResults = repository.search(q.trim(), isGlobal = false)
                results = searchResults
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                results = emptyList()
                searchError = e.toUserError()
            } finally {
                isLoading = false
            }
        }
    }

    val slidePx = with(density) { 16.dp.toPx() }
    val bgColor = if (isAmoled) EuthopiarColors.AmoledBackground else EuthopiarColors.Background
    val overlayHazeState = rememberHazeState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .tvPopup()
            .graphicsLayer {
                alpha = overlayAnim.value
                translationY = (1f - overlayAnim.value) * slidePx
            }
            .background(bgColor)
            .touchOnly()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { /* absorb backdrop taps */ }
            .statusBarsPadding()
    ) {
        SearchAmbientHazeBackground(
            hazeState = overlayHazeState,
            modifier = Modifier.fillMaxSize()
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .adaptiveHorizontalSafePadding(
                    baseStart = windowDimensions.horizontalMargin,
                    baseEnd = windowDimensions.horizontalMargin,
                    includeRailClearance = false
                )
        ) {
            // Search Input Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Dimens.spacing12),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Back Button (48dp touch target)
                Box(
                    modifier = Modifier
                        .size(Dimens.minTouchTarget)
                        .searchGlassSurface(
                            shape = ShapeFull,
                            hazeState = overlayHazeState
                        )
                        .tvFocusable(shape = ShapeFull)
                        .pressable(role = Role.Button, onClickLabel = "Close search") { dismissWithAnim() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Close search",
                        tint = TextPrimary,
                        modifier = Modifier.size(Dimens.iconM)
                    )
                }

                Spacer(modifier = Modifier.width(Dimens.spacing8))

                // Search Box Container
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(Dimens.minTouchTarget)
                        .searchGlassSurface(
                            shape = ShapeFull,
                            hazeState = overlayHazeState,
                            isActive = query.isNotEmpty()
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
                            tint = if (query.isNotEmpty()) TextPrimary else TextTertiary,
                            modifier = Modifier.size(Dimens.iconM)
                        )

                        Spacer(modifier = Modifier.width(Dimens.spacing8))

                        Box(modifier = Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "Search in ${activePlugin.name}...",
                                    style = AppTypography.bodyLarge.copy(color = TextTertiary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = {
                                    query = it
                                    triggerSearch(it)
                                },
                                singleLine = true,
                                textStyle = AppTypography.bodyLarge.copy(color = TextPrimary),
                                cursorBrush = SolidColor(TextPrimary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = {
                                    keyboardController?.hide()
                                    triggerSearch(query, immediate = true)
                                }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                            )
                        }

                        if (query.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(Dimens.minTouchTarget)
                                    .clip(ShapeFull)
                                    .tvFocusable(shape = ShapeFull)
                                    .pressable(role = Role.Button, onClickLabel = "Clear search") {
                                        query = ""
                                        results = emptyList()
                                        searchError = null
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Clear search",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(Dimens.iconS)
                                )
                            }
                        }
                    }
                }
            }

            // Body Content: Loading / Error / Empty / Responsive Grid
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .hazeSource(state = overlayHazeState)
            ) {
                if (isLoading) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(Dimens.iconXL),
                            color = TextPrimary.copy(alpha = 0.75f),
                            strokeWidth = 2.dp
                        )
                    }
                } else if (searchError != null) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        ErrorState(
                            error = searchError!!,
                            onRetry = { triggerSearch(query, immediate = true) }
                        )
                    }
                } else if (query.isNotEmpty() && results.isEmpty()) {
                    EmptyState(
                        title = "No results found",
                        message = "No matches found for \"$query\" in ${activePlugin.name}."
                    )
                } else if (query.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Type to search movies and series",
                            style = AppTypography.bodyLarge,
                            color = TextTertiary
                        )
                    }
                } else {
                    val distinctResults = remember(results) { results.distinctBy { it.id } }
                    val navBottomPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(gridColumns),
                        contentPadding = PaddingValues(top = Dimens.spacing8, bottom = navBottomPad + Dimens.spacing24),
                        horizontalArrangement = Arrangement.spacedBy(Dimens.posterGap),
                        verticalArrangement = Arrangement.spacedBy(Dimens.spacing12),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(distinctResults, key = { _, item -> item.id }) { index, item ->
                            PosterCard(
                                id = item.id,
                                posterUrl = item.posterUrl ?: item.backdropUrl,
                                title = item.title,
                                year = item.year,
                                type = when (item.type) {
                                    com.euthopiar.core.model.MediaType.MOVIE -> "Movie"
                                    com.euthopiar.core.model.MediaType.TV_SERIES -> "Series"
                                    com.euthopiar.core.model.MediaType.ANIME -> "Anime"
                                    com.euthopiar.core.model.MediaType.LIVE_TV -> "Live TV"
                                },
                                onClick = { onMediaClick(item) },
                                width = Dp.Unspecified,
                                modifier = Modifier.gpuStaggeredEntrance(
                                    key = item.id,
                                    index = index,
                                    revealedKeys = revealedKeys,
                                    translateY = 10.dp
                                )
                            )
                        }
                    }
                }
            }
        }
        }
    }
}
