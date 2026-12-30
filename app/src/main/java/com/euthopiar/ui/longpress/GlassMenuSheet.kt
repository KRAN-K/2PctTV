package com.euthopiar.ui.longpress

import com.euthopiar.ui.components.TvFocusIndication
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Info
import com.euthopiar.ui.icons.LucideIcons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.euthopiar.ui.library.sanitizeTitle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import com.euthopiar.ui.components.AppAsyncImage
import com.euthopiar.ui.theme.Dimens
import com.euthopiar.ui.theme.EuthopiarGlassTokens
import com.euthopiar.ui.theme.EuthopiarMotionTokens
import com.euthopiar.ui.theme.LocalAmoledMode
import com.euthopiar.ui.theme.LocalReduceMotion
import com.euthopiar.ui.theme.LocalWindowDimensions
import com.euthopiar.ui.theme.Motion
import com.euthopiar.ui.theme.ShapeL
import com.euthopiar.ui.theme.ShapeM
import com.euthopiar.ui.theme.adaptiveHorizontalSafePadding
import com.euthopiar.ui.theme.euthopiarGlassCard
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch

/**
 * Style B: Floating Poster with Glass Menu (iOS / Apple Context Menu style)
 *
 * Fix Pass:
 * - Scrim at 78% black with 16dp Haze background blur (Rule 1.1).
 * - Poster bottom edge positioned strictly 24 dp above the top of the menu card.
 * - Poster height 240 dp (shrinks keeping 2:3 ratio if less than 24 dp spare under status bar).
 * - 300 ms spring fly-in animation from pressed card bounds and reverse on dismiss.
 * - Menu card almost opaque (#26262C at 94%) with 16 dp Haze blur.
 * - 5 rows of 52 dp each with 8% white press state, including destructive "Not interested".
 */
@Composable
fun GlassMenuSheet(
    item: SheetItem,
    actions: SheetActions,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = LocalLongPressHazeState.current
) {
    val coroutineScope = rememberCoroutineScope()
    val isAmoled = LocalAmoledMode.current
    val reduceMotion = LocalReduceMotion.current
    val openAnim = remember { Animatable(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var isDismissing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (reduceMotion) {
            openAnim.snapTo(1f)
        } else {
            openAnim.animateTo(
                targetValue = 1f,
                animationSpec = EuthopiarMotionTokens.SpringSheet
            )
        }
    }

    val dismissWithAnim: () -> Unit = {
        if (!isDismissing) {
            isDismissing = true
            coroutineScope.launch {
                if (!reduceMotion) {
                    openAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = Motion.DurationSheetExit, easing = Motion.DrawerCurve)
                    )
                }
                onDismiss()
            }
        }
    }

    BackHandler { dismissWithAnim() }

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val windowDimensions = LocalWindowDimensions.current
    val screenHeight = configuration.screenHeightDp.dp
    val screenWidth = configuration.screenWidthDp.dp

    // Menu dimensions: 5 or 6 rows @ 52 dp + dividers @ 0.5 dp
    val menuHeight = if (actions.onAddToPlaylist != null) 314.dp else 262.dp
    val menuBottomMargin = 16.dp
    val gapBetweenPosterAndMenu = if (windowDimensions.isCompactHeight) 12.dp else 24.dp
    val minTopStatusMargin = if (windowDimensions.isCompactHeight) 16.dp else 32.dp

    // Poster size calculation: 240 dp default, shrinks preserving 2:3 ratio if tight
    val availablePosterHeight = screenHeight - minTopStatusMargin - gapBetweenPosterAndMenu - menuHeight - menuBottomMargin
    val minPosterHeight = if (windowDimensions.isCompactHeight) 96.dp else 140.dp
    val posterHeight = availablePosterHeight.coerceIn(minPosterHeight, 240.dp)
    val posterWidth = posterHeight * (2f / 3f)

    var isInWatchlist by remember(item.id, item.inWatchlist) { mutableStateOf(item.inWatchlist) }

    val animProgress = openAnim.value

    Box(
        modifier = modifier
            .fillMaxSize()
            .draggable(
                state = rememberDraggableState { delta ->
                    if (delta > 0 || dragOffsetY > 0) {
                        dragOffsetY = (dragOffsetY + delta).coerceAtLeast(0f)
                    }
                },
                orientation = Orientation.Vertical,
                onDragStopped = {
                    if (dragOffsetY > 140f) {
                        dismissWithAnim()
                    } else {
                        coroutineScope.launch {
                            Animatable(dragOffsetY).animateTo(
                                targetValue = 0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioLowBouncy,
                                    stiffness = Spring.StiffnessMedium
                                )
                            ) {
                                dragOffsetY = value
                            }
                        }
                    }
                }
            )
    ) {
        // 1. Full-screen scrim at 78% opacity with 16 dp Haze background blur (Rule 1.1)
        SharedScrim(
            onDismiss = dismissWithAnim,
            scrimAlpha = 0.78f,
            progress = animProgress,
            hazeState = hazeState
        )

        // 2. Poster + Menu positioned strictly as a single unified vertical column pinned to the bottom
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .adaptiveHorizontalSafePadding(includeRailClearance = false)
                .widthIn(max = Dimens.maxSheetWidth)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState(), enabled = screenHeight < 420.dp)
                .navigationBarsPadding()
                .padding(start = Dimens.spacing16, end = Dimens.spacing16, bottom = menuBottomMargin)
                .graphicsLayer {
                    translationY = dragOffsetY
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // --- A. Floating Poster directly 24 dp above the menu ---
            val cardBounds = item.cardBounds
            var posterCenterInRoot by remember { mutableStateOf<Offset?>(null) }
            val posterScale = if (reduceMotion) {
                1f
            } else if (cardBounds != null) {
                val initialScale = (cardBounds.width / with(density) { posterWidth.toPx() }).coerceIn(0.45f, 1.2f)
                initialScale + (1f - initialScale) * animProgress
            } else {
                0.88f + 0.12f * animProgress
            }

            val cleanTitle = remember(item.title) { sanitizeTitle(item.title) }
            Box(
                modifier = Modifier
                    .size(width = posterWidth, height = posterHeight)
                    .onGloballyPositioned { coords ->
                        if (posterCenterInRoot == null) {
                            posterCenterInRoot = coords.boundsInRoot().center
                        }
                    }
                    .graphicsLayer {
                        if (!reduceMotion && cardBounds != null && posterCenterInRoot != null) {
                            translationX = (cardBounds.center.x - posterCenterInRoot!!.x) * (1f - animProgress)
                            translationY = (cardBounds.center.y - posterCenterInRoot!!.y) * (1f - animProgress)
                        }
                        scaleX = posterScale
                        scaleY = posterScale
                        alpha = animProgress.coerceIn(0f, 1f)
                    }
                    .border(
                        width = Dimens.HairlineWidth,
                        color = Color.White.copy(alpha = 0.35f),
                        shape = ShapeM
                    )
                    .clip(ShapeM)
                    .background(LongPressPlaceholder)
            ) {
                AppAsyncImage(
                    model = item.posterUrl ?: item.backdropUrl,
                    contentDescription = cleanTitle,
                    contentScale = ContentScale.Crop,
                    titleForFallback = cleanTitle,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.height(gapBetweenPosterAndMenu))

            // --- B. Frosted Glass Menu Card ---
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationY = if (reduceMotion) 0f else (1f - animProgress) * 36f
                        alpha = animProgress.coerceIn(0f, 1f)
                    }
                    .shadow(
                        elevation = 16.dp,
                        shape = ShapeL,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.35f),
                        spotColor = Color.Black.copy(alpha = 0.45f)
                    )
                    .euthopiarGlassCard(
                        shape = ShapeL,
                        hazeState = hazeState,
                        isAmoled = isAmoled,
                        useSpecularBrush = true
                    )
            ) {
                val isResume = item.progressPercent > 0
                val playLabel = if (isResume) "Resume" else "Play"

                // Row 1: Play / Resume
                GlassMenuRow(
                    label = playLabel,
                    icon = LucideIcons.Play,
                    onClick = {
                        dismissWithAnim()
                        if (isResume) actions.onResume() else actions.onPlay()
                    }
                )

                HorizontalDivider(color = EuthopiarGlassTokens.HairlineDivider, thickness = EuthopiarGlassTokens.HairlineWidth)

                // Row 2: Add to watchlist / In watchlist (swaps icon and label; keeps menu open)
                GlassMenuRow(
                    label = if (isInWatchlist) "In watchlist" else "Add to watchlist",
                    icon = if (isInWatchlist) Icons.Outlined.Check else Icons.Rounded.Add,
                    onClick = {
                        isInWatchlist = !isInWatchlist
                        actions.onToggleWatchlist()
                    }
                )

                HorizontalDivider(color = EuthopiarGlassTokens.HairlineDivider, thickness = EuthopiarGlassTokens.HairlineWidth)

                if (actions.onAddToPlaylist != null) {
                    GlassMenuRow(
                        label = "Add to playlist",
                        icon = Icons.Filled.PlaylistAdd,
                        onClick = {
                            dismissWithAnim()
                            actions.onAddToPlaylist.invoke()
                        }
                    )

                    HorizontalDivider(color = EuthopiarGlassTokens.HairlineDivider, thickness = EuthopiarGlassTokens.HairlineWidth)
                }

                // Row 3: Share
                GlassMenuRow(
                    label = "Share",
                    icon = Icons.Outlined.Share,
                    onClick = {
                        dismissWithAnim()
                        actions.onShare()
                    }
                )

                HorizontalDivider(color = EuthopiarGlassTokens.HairlineDivider, thickness = EuthopiarGlassTokens.HairlineWidth)

                // Row 4: View details
                GlassMenuRow(
                    label = "View details",
                    icon = Icons.Outlined.Info,
                    onClick = {
                        dismissWithAnim()
                        actions.onOpenDetails()
                    }
                )

                HorizontalDivider(color = EuthopiarGlassTokens.HairlineDivider, thickness = EuthopiarGlassTokens.HairlineWidth)

                // Row 5: Not interested (destructive red #FF7A7A)
                GlassMenuRow(
                    label = "Not interested",
                    icon = Icons.Outlined.Block,
                    tint = LongPressDestructive,
                    onClick = {
                        dismissWithAnim()
                        actions.onNotInterested()
                    }
                )
            }
        }
    }
}

@Composable
private fun GlassMenuRow(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LongPressPrimaryText
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressedBg = if (isPressed) Modifier.background(Color.White.copy(alpha = 0.08f)) else Modifier

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .then(pressedBg)
            .clickable(
                interactionSource = interactionSource,
                indication = TvFocusIndication,
                onClick = onClick
            )
            .padding(horizontal = Dimens.spacing20),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(modifier = Modifier.width(Dimens.spacing12))
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}
