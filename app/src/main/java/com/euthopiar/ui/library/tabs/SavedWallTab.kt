package com.euthopiar.ui.library.tabs

import com.euthopiar.ui.components.TvFocusIndication
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.euthopiar.core.model.MediaType
import com.euthopiar.data.local.PlaybackHistoryEntity
import com.euthopiar.download.DownloadItem
import com.euthopiar.download.DownloadState
import com.euthopiar.ui.components.AppAsyncImage
import com.euthopiar.ui.icons.LucideIcons
import com.euthopiar.ui.library.LibraryColors
import com.euthopiar.ui.library.LibraryDimens
import com.euthopiar.ui.library.LibraryFilter
import com.euthopiar.ui.library.LibraryItem
import com.euthopiar.ui.library.LibrarySortOrder
import com.euthopiar.ui.library.LibraryTypography
import com.euthopiar.ui.library.components.ContinueWatchingCard
import com.euthopiar.ui.library.components.LibraryGlassDropdown
import com.euthopiar.ui.library.components.LibraryGlassIconTile
import com.euthopiar.ui.library.components.LibraryGlassPill
import com.euthopiar.ui.library.components.LibraryGlassToggle
import com.euthopiar.ui.library.components.LibraryProgressBar
import com.euthopiar.ui.library.components.OfflinePosterBadge
import com.euthopiar.ui.library.components.SelectionIndicator
import com.euthopiar.ui.library.sanitizeTitle
import com.euthopiar.ui.theme.AppFontFamily
import com.euthopiar.ui.theme.Dimens
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.EuthopiarGlassTokens
import com.euthopiar.ui.theme.EuthopiarMotionTokens
import com.euthopiar.ui.theme.LocalNavigationLayout
import com.euthopiar.ui.theme.LocalReduceMotion
import com.euthopiar.ui.theme.LocalWindowDimensions
import com.euthopiar.ui.theme.ShapeS
import com.euthopiar.ui.theme.gpuStaggeredEntrance
import com.euthopiar.ui.theme.pressable
import com.euthopiar.ui.theme.rememberAdaptiveHorizontalPadding
import com.euthopiar.ui.theme.tabularNumbers
import dev.chrisbanes.haze.HazeState
import java.util.Locale

@Composable
fun SavedWallTab(
    items: List<LibraryItem>,
    downloadsMap: Map<String, DownloadItem>,
    continueWatchingItem: PlaybackHistoryEntity?,
    isOfflineOnly: Boolean,
    onToggleOfflineOnly: () -> Unit,
    sortOrder: LibrarySortOrder,
    onSelectSortOrder: (LibrarySortOrder) -> Unit,
    selectedFilter: LibraryFilter = LibraryFilter.ALL,
    onSelectFilter: (LibraryFilter) -> Unit = {},
    isSelectionMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelect: (String) -> Unit,
    onStartSelect: (String) -> Unit,
    onItemClick: (LibraryItem) -> Unit,
    onPlayHistoryItem: (PlaybackHistoryEntity) -> Unit,
    onHistoryItemClick: ((PlaybackHistoryEntity) -> Unit)? = null,
    onExploreClick: (() -> Unit)?,
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null
) {
    var showSortMenu by remember { mutableStateOf(false) }
    val revealedKeys = remember { mutableSetOf<Any>() }

    // Filter by offline only if toggled
    val displayedItems = remember(items, isOfflineOnly, downloadsMap) {
        if (!isOfflineOnly) {
            items
        } else {
            items.filter { item ->
                val dl = downloadsMap[item.mediaId] ?: downloadsMap[item.id]
                dl?.state == DownloadState.COMPLETED
            }
        }
    }

    val windowDimensions = LocalWindowDimensions.current
    val navLayout = LocalNavigationLayout.current
    val gridColumns = windowDimensions.posterGridColumns(
        minItemWidth = 155.dp,
        gap = Dimens.spacing12,
        minCols = 2,
        maxCols = 6,
        reservedStartDp = navLayout.sideRailStartClearance
    )

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(gridColumns),
        horizontalArrangement = Arrangement.spacedBy(Dimens.spacing12),
        verticalArrangement = Arrangement.spacedBy(Dimens.spacing16),
        contentPadding = rememberAdaptiveHorizontalPadding(
            baseStart = windowDimensions.horizontalMargin,
            baseEnd = windowDimensions.horizontalMargin,
            top = Dimens.spacing8,
            bottom = navLayout.recommendedBottomContentPadding
        ),
        modifier = modifier.fillMaxSize()
    ) {
        // 1. Filter Row: Sort dropdown left, Offline-only toggle right
        if (items.isNotEmpty() || continueWatchingItem != null || selectedFilter != LibraryFilter.ALL) {
            item(
                key = "filter_row",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Dimens.spacing4),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LibraryGlassDropdown(
                        selectedLabel = sortOrder.label,
                        options = LibrarySortOrder.entries.map { it.label },
                        onSelect = { label ->
                            LibrarySortOrder.entries.firstOrNull { it.label == label }?.let(onSelectSortOrder)
                        },
                        isExpanded = showSortMenu,
                        onToggleExpand = { showSortMenu = !showSortMenu },
                        onDismiss = { showSortMenu = false },
                        hazeState = hazeState
                    )

                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = Dimens.minTouchTarget)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = TvFocusIndication,
                                role = Role.Switch,
                                onClick = onToggleOfflineOnly
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Offline only",
                            style = TextStyle(
                                fontFamily = AppFontFamily,
                                fontWeight = FontWeight.Normal,
                                fontSize = 12.5.sp,
                                color = if (isOfflineOnly) LibraryColors.TextWhite else EuthopiarColors.TextWhite54
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(Dimens.spacing4))
                        LibraryGlassToggle(
                            checked = isOfflineOnly,
                            onCheckedChange = { onToggleOfflineOnly() }
                        )
                    }
                }
            }

            // 1b. Scrollable Category Filters Row (48dp touch height, non-wrapping chips)
            item(
                key = "category_filters_row",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                val filterCategories = listOf(
                    LibraryFilter.ALL to "All",
                    LibraryFilter.WATCHLIST to "Watchlist",
                    LibraryFilter.FAVORITES to "Favorites",
                    LibraryFilter.COMPLETED to "Completed"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.spacing8),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    filterCategories.forEach { (filter, label) ->
                        val isSelected = selectedFilter == filter
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = Dimens.minTouchTarget)
                                .pressable(
                                    scaleDown = EuthopiarMotionTokens.PressScaleCompact,
                                    role = Role.Tab,
                                    onClick = { onSelectFilter(filter) }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .then(
                                        if (isSelected) {
                                            Modifier.background(Color.White)
                                        } else {
                                            Modifier
                                                .background(EuthopiarColors.SurfaceSubtle)
                                                .border(
                                                    EuthopiarGlassTokens.HairlineWidth,
                                                    EuthopiarGlassTokens.HairlineBorder,
                                                    CircleShape
                                                )
                                        }
                                    )
                                    .padding(horizontal = Dimens.spacing16, vertical = Dimens.spacing8),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = TextStyle(
                                        fontFamily = AppFontFamily,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 12.5.sp,
                                        color = if (isSelected) EuthopiarColors.TextDark else EuthopiarColors.TextWhite72
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Continue Watching Card
        if (continueWatchingItem != null && (!isOfflineOnly || downloadsMap[continueWatchingItem.mediaId]?.state == DownloadState.COMPLETED)) {
            item(
                key = "continue_watching_card",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                val matchingDl = downloadsMap[continueWatchingItem.mediaId]
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (windowDimensions.isWideViewport) Alignment.Center else Alignment.CenterStart
                ) {
                    Box(modifier = Modifier.widthIn(max = 580.dp)) {
                        ContinueWatchingCard(
                            historyItem = continueWatchingItem,
                            downloadItem = matchingDl,
                            onPlay = { onPlayHistoryItem(continueWatchingItem) },
                            onCardClick = {
                                if (onHistoryItemClick != null) {
                                    onHistoryItemClick(continueWatchingItem)
                                } else {
                                    val matchingItem = items.firstOrNull { it.mediaId == continueWatchingItem.mediaId }
                                    if (matchingItem != null) {
                                        onItemClick(matchingItem)
                                    } else {
                                        onPlayHistoryItem(continueWatchingItem)
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        // 3. Offline-only, filter-specific, and default empty states
        if (isOfflineOnly && displayedItems.isEmpty()) {
            item(
                key = "empty_offline_state",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Dimens.spacing48, horizontal = Dimens.spacing24),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    LibraryGlassIconTile(
                        icon = Icons.Outlined.Download,
                        contentDescription = null,
                        size = Dimens.spacing48,
                        radius = 16.dp,
                        iconSize = Dimens.iconL,
                        hazeState = hazeState
                    )

                    Spacer(modifier = Modifier.height(Dimens.spacing16))

                    Text(
                        text = "No saved titles are downloaded",
                        style = LibraryTypography.title15,
                        color = LibraryColors.TextWhite,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(Dimens.spacing8))
                    Text(
                        text = "Turn off Offline only to view all saved titles.",
                        style = LibraryTypography.metadata11,
                        color = EuthopiarColors.TextWhite54,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else if (!isOfflineOnly && displayedItems.isEmpty()) {
            item(
                key = "empty_saved_state",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                val (emptyTitle, emptySubtitle) = when (selectedFilter) {
                    LibraryFilter.WATCHLIST -> "Nothing in your watchlist" to "Add movies and series to watch later."
                    LibraryFilter.FAVORITES -> "No favorites yet" to "Mark titles as favorites to find them quickly."
                    LibraryFilter.COMPLETED -> "No completed titles" to "Titles you finish watching appear here."
                    else -> "Your library is empty" to "Save movies and series to build your collection."
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Dimens.spacing48, horizontal = Dimens.spacing24),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    LibraryGlassIconTile(
                        icon = LucideIcons.Bookmark,
                        contentDescription = null,
                        size = Dimens.spacing48,
                        radius = 16.dp,
                        iconSize = Dimens.iconL,
                        hazeState = hazeState
                    )

                    Spacer(modifier = Modifier.height(Dimens.spacing16))

                    Text(
                        text = emptyTitle,
                        style = LibraryTypography.title15,
                        color = LibraryColors.TextWhite,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(Dimens.spacing8))
                    Text(
                        text = emptySubtitle,
                        style = LibraryTypography.metadata11,
                        color = EuthopiarColors.TextWhite54,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = Dimens.spacing20)
                    )

                    if (onExploreClick != null && selectedFilter == LibraryFilter.ALL) {
                        Spacer(modifier = Modifier.height(Dimens.spacing20))
                        LibraryGlassPill(
                            text = "Explore titles",
                            onClick = onExploreClick,
                            hazeState = hazeState
                        )
                    }
                }
            }
        }

        // 4. Poster Grid Items
        itemsIndexed(
            items = displayedItems,
            key = { _, item -> item.id }
        ) { index, item ->
            val matchingDownload = downloadsMap[item.mediaId] ?: downloadsMap[item.id]
            Box(modifier = Modifier.animateItem()) {
                StaggeredPosterItem(
                    index = index,
                    item = item,
                    downloadItem = matchingDownload,
                    isSelectionMode = isSelectionMode,
                    isSelected = item.id in selectedIds,
                    revealedKeys = revealedKeys,
                    onToggleSelect = { onToggleSelect(item.id) },
                    onStartSelect = { onStartSelect(item.id) },
                    onItemClick = { onItemClick(item) }
                )
            }
        }
    }
}

/**
 * Editorial poster item for the Saved Wall grid:
 * - 2:3 poster with 8dp radius and 0.5dp hairline border
 * - Offline badge at top-right (8dp inset)
 * - GPU-animated multi-select indicator at top-left
 * - Title 14sp Medium under poster
 * - Sub-line 11.5sp tabular muted white
 * - Thin 2dp GPU-scaled white progress bar
 */
@Composable
private fun StaggeredPosterItem(
    index: Int,
    item: LibraryItem,
    downloadItem: DownloadItem?,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    revealedKeys: MutableSet<Any>,
    onToggleSelect: () -> Unit,
    onStartSelect: () -> Unit,
    onItemClick: () -> Unit
) {
    val reduceMotion = LocalReduceMotion.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .gpuStaggeredEntrance(
                key = "saved_${item.id}",
                index = index,
                revealedKeys = revealedKeys
            )
            .pressable(
                scaleDown = EuthopiarMotionTokens.PressScaleLarge,
                onClick = {
                    if (isSelectionMode) onToggleSelect() else onItemClick()
                },
                onLongClick = {
                    if (!isSelectionMode) onStartSelect() else onToggleSelect()
                }
            )
    ) {
        // 2:3 Poster Box with 0.5dp hairline border
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(Dimens.posterAspectRatio)
                .clip(ShapeS)
                .border(EuthopiarGlassTokens.HairlineWidth, EuthopiarGlassTokens.HairlineBorder, ShapeS)
                .background(LibraryColors.Surface)
        ) {
            val posterUrl = item.posterUrl ?: item.backdropUrl
            AppAsyncImage(
                model = posterUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                titleForFallback = sanitizeTitle(item.title),
                modifier = Modifier.fillMaxSize()
            )

            // Top-right: Offline status badge (8dp inset)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(Dimens.spacing8)
            ) {
                OfflinePosterBadge(downloadItem = downloadItem)
            }

            // Top-left: Selection circle (in select mode)
            androidx.compose.animation.AnimatedVisibility(
                visible = isSelectionMode,
                enter = if (reduceMotion) fadeIn(snap()) else (scaleIn(tween(160), initialScale = 0.85f) + fadeIn(tween(160))),
                exit = if (reduceMotion) fadeOut(snap()) else (scaleOut(tween(120), targetScale = 0.85f) + fadeOut(tween(120))),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(Dimens.spacing8)
            ) {
                SelectionIndicator(isSelected = isSelected)
            }
        }

        Spacer(modifier = Modifier.height(Dimens.spacing8))

        Text(
            text = sanitizeTitle(item.title),
            style = LibraryTypography.title14,
            color = LibraryColors.TextWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(Dimens.spacing2))

        val subline = buildString {
            if (item.mediaType == MediaType.TV_SERIES) {
                val s = item.seasonNumber ?: 1
                val e = item.episodeNumber ?: 1
                append("S$s:E$e")
                if (item.progress > 0f) {
                    val pct = (item.progress * 100).toInt()
                    append(" · $pct%")
                }
            } else {
                append("Movie")
                if (item.year != null) {
                    append(" · ${item.year}")
                }
            }
            if (downloadItem != null && downloadItem.state == DownloadState.COMPLETED) {
                val gb = downloadItem.bytesDownloaded / (1024.0 * 1024.0 * 1024.0)
                if (gb >= 1.0) {
                    append(" · ${String.format(Locale.US, "%.1f GB", gb)}")
                } else if (downloadItem.bytesDownloaded > 0) {
                    append(" · ${downloadItem.bytesDownloaded / (1024 * 1024)} MB")
                }
            }
        }

        Text(
            text = subline,
            style = LibraryTypography.metadata11.tabularNumbers(),
            color = EuthopiarColors.TextWhite54,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(Dimens.spacing4))
        LibraryProgressBar(
            progress = item.progress.coerceIn(0f, 1f),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
