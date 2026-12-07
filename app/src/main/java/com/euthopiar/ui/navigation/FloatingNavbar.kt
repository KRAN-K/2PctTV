package com.euthopiar.ui.navigation

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.euthopiar.data.preferences.GlassStyle
import com.euthopiar.data.preferences.NavbarStyle
import com.euthopiar.ui.components.tvFocusable
import com.euthopiar.ui.icons.EuthopiarIcons
import com.euthopiar.ui.icons.NavIconSet
import com.euthopiar.ui.theme.AppTypography
import com.euthopiar.ui.theme.Dimens
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.EuthopiarMotionTokens
import com.euthopiar.ui.theme.EuthopiarRadii
import com.euthopiar.ui.theme.GlassDefaults
import com.euthopiar.ui.theme.EuthopiarGlassTokens
import com.euthopiar.ui.theme.LiquidGlassBackdropLayer
import com.euthopiar.ui.theme.LocalAmoledMode
import com.euthopiar.ui.theme.LocalGlassStyle
import com.euthopiar.ui.theme.LocalReduceMotion
import com.euthopiar.ui.theme.LocalUiBlurEnabled
import com.euthopiar.ui.theme.Motion
import com.euthopiar.ui.theme.appleFrostedEdgeIllumination
import com.euthopiar.ui.theme.isLowEndHardware
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

enum class NavTab(
    val route: String,
    val title: String,
    val iconSet: NavIconSet
) {
    HOME("home", "Home", EuthopiarIcons.Home),
    SEARCH("search", "Search", EuthopiarIcons.Search),
    LIBRARY("library", "Library", EuthopiarIcons.Library),
    SPORTS("sports", "Sports", EuthopiarIcons.Sports),
    PROFILE("profile", "Profile", EuthopiarIcons.Profile);

    val selectedIcon: ImageVector get() = iconSet.filled
    val unselectedIcon: ImageVector get() = iconSet.outlined
}

/**
 * Normalizes a navigation route for matching against [NavTab] items.
 * Strips query parameters from '?' onward, trims path slashes, and resolves route aliases & subpaths.
 */
fun normalizeNavTabRoute(route: String?): String {
    if (route.isNullOrBlank()) return NavTab.HOME.route
    val base = route.substringBefore('?').trim().trim('/')
    return when {
        base == "settings" || base.startsWith("settings/") || base == "profile" || base.startsWith("profile/") -> NavTab.PROFILE.route
        base == "downloads" || base.startsWith("downloads/") || base == "library" || base.startsWith("library/") -> NavTab.LIBRARY.route
        base == "sports" || base.startsWith("sports/") -> NavTab.SPORTS.route
        base == "search" || base.startsWith("search/") -> NavTab.SEARCH.route
        base == "home" || base.startsWith("home/") -> NavTab.HOME.route
        else -> base
    }
}

val LocalNavbarHazeState = compositionLocalOf<HazeState?> { null }

@androidx.annotation.VisibleForTesting
internal var navbarPillPositionObserverForTest: ((Float) -> Unit)? = null

/**
 * Apple Liquid Glass Bottom Navigation Bar.
 * Features:
 * - 5-layer optical glass simulation (tint, diffuse ambient reflection, inner bevel, specular rim)
 * - Fluid sliding liquid lens selection indicator with asymmetric spring morphing
 * - Micro-compression touch scale (0.94x) + tactile haptic feedback
 * - Supports both Floating Pill and Edge-to-Edge Docked styles
 */
@Composable
fun FloatingNavbar(
    currentRoute: String,
    onTabSelected: (NavTab) -> Unit,
    onTabReselected: ((NavTab) -> Unit)? = null,
    style: NavbarStyle = NavbarStyle.FLOATING,
    modifier: Modifier = Modifier,
    isVisible: Boolean = true
) {
    if (style == NavbarStyle.DOCKED) {
        FlickTabBar(
            currentRoute = currentRoute,
            onTabSelected = onTabSelected,
            onTabReselected = onTabReselected,
            isVisible = isVisible,
            modifier = modifier
        )
    } else {
        GlassFloatingNavbar(
            currentRoute = currentRoute,
            onTabSelected = onTabSelected,
            onTabReselected = onTabReselected,
            style = style,
            modifier = modifier,
            isVisible = isVisible
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun GlassFloatingNavbar(
    currentRoute: String,
    onTabSelected: (NavTab) -> Unit,
    onTabReselected: ((NavTab) -> Unit)? = null,
    style: NavbarStyle = NavbarStyle.FLOATING,
    modifier: Modifier = Modifier,
    isVisible: Boolean = true
) {
    val hazeState = LocalNavbarHazeState.current
    val reduceMotion = LocalReduceMotion.current
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.isImeVisible
    val effectivelyVisible = isVisible && !isImeVisible

    val isLiquidChrome = LocalGlassStyle.current == GlassStyle.LIQUID && style == NavbarStyle.FLOATING
    val barHeightForHide = if (isLiquidChrome) Dimens.spacing64 else Dimens.spacing72
    val navBarBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val hideDistancePx = with(density) {
        val clearance = when (style) {
            NavbarStyle.FLOATING -> barHeightForHide + Dimens.spacing12 + navBarBottomInset * 0.55f
            NavbarStyle.DOCKED -> barHeightForHide + Dimens.spacing12 + navBarBottomInset * 0.65f
        }
        clearance.toPx()
    }

    val visibilityProgress by animateFloatAsState(
        targetValue = if (effectivelyVisible) 1f else 0f,
        animationSpec = when {
            reduceMotion -> snap()
            effectivelyVisible -> EuthopiarMotionTokens.SpringNavbarEnter
            else -> EuthopiarMotionTokens.SpringNavbarExit
        },
        label = "navbarVisibilityProgress"
    )

    val tabs = NavTab.entries
    val normalizedRoute = normalizeNavTabRoute(currentRoute)
    val selectedIndex = tabs.indexOfFirst { it.route == normalizedRoute }.coerceAtLeast(0)

    val shape = when (style) {
        NavbarStyle.FLOATING -> RoundedCornerShape(EuthopiarRadii.pill)
        NavbarStyle.DOCKED -> RoundedCornerShape(topStart = EuthopiarRadii.card, topEnd = EuthopiarRadii.card)
    }
    val outerCornerRadius = when (style) {
        NavbarStyle.FLOATING -> EuthopiarRadii.pill
        NavbarStyle.DOCKED -> EuthopiarRadii.card
    }
    val glassStyle = LocalGlassStyle.current
    val isLiquidGlass = glassStyle == GlassStyle.LIQUID

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pillAnim = remember { Animatable(selectedIndex.toFloat()) }
    var isScrubbing by remember { mutableStateOf(false) }
    var pendingSlideTargetIdx by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(selectedIndex, reduceMotion, isLiquidGlass) {
        if (pendingSlideTargetIdx == selectedIndex) {
            pendingSlideTargetIdx = null
        }
        val lockedTarget = pendingSlideTargetIdx
        if (!isScrubbing && lockedTarget == null && abs(pillAnim.targetValue - selectedIndex.toFloat()) > 0.001f) {
            if (reduceMotion) {
                pillAnim.snapTo(selectedIndex.toFloat())
            } else {
                pillAnim.animateTo(
                    targetValue = selectedIndex.toFloat(),
                    animationSpec = if (isLiquidGlass) {
                        EuthopiarMotionTokens.SpringNavbarLiquidSlide
                    } else {
                        spring(dampingRatio = 0.76f, stiffness = 420f)
                    }
                )
            }
        }
    }

    LaunchedEffect(pendingSlideTargetIdx) {
        val target = pendingSlideTargetIdx ?: return@LaunchedEffect
        kotlinx.coroutines.delay(450L)
        if (pendingSlideTargetIdx == target) {
            pendingSlideTargetIdx = null
        }
    }

    var navAnyTabPressed by remember { mutableStateOf(false) }
    val navPressProgress by animateFloatAsState(
        targetValue = if ((navAnyTabPressed || isScrubbing) && !reduceMotion) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringMicro,
        label = "navbarPressGlow"
    )
    val speedEnergy = if (isLiquidGlass && !reduceMotion) {
        (abs(pillAnim.velocity) / 4.2f).coerceIn(0f, 1f)
    } else {
        0f
    }
    val visualTargetIdx = pendingSlideTargetIdx ?: selectedIndex
    val flightEnergy = if (isLiquidGlass && !reduceMotion) {
        maxOf((abs(visualTargetIdx - pillAnim.value) * 1.25f).coerceIn(0f, 1f), speedEnergy)
    } else {
        0f
    }
    val effectiveBarHeight = if (isLiquidGlass && style == NavbarStyle.FLOATING) Dimens.spacing64 else Dimens.spacing72

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val t = visibilityProgress.coerceIn(0f, 1f)
                val smoothT = t * t * (3f - 2f * t)
                translationY = (1f - t) * hideDistancePx
                alpha = if (reduceMotion) {
                    t
                } else {
                    val low = if (style == NavbarStyle.FLOATING) 0.20f else 0.14f
                    val span = if (style == NavbarStyle.FLOATING) 0.72f else 0.76f
                    ((t - low) / span).coerceIn(0f, 1f)
                }
                if (!reduceMotion && style == NavbarStyle.FLOATING) {
                    val s = 0.88f + 0.12f * smoothT
                    scaleX = s
                    scaleY = s
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.85f)
                }
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        val placementModifier = when (style) {
            NavbarStyle.FLOATING -> {
                Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = Dimens.spacing16, vertical = Dimens.spacing12)
                    .widthIn(min = 280.dp, max = 336.dp)
            }
            NavbarStyle.DOCKED -> {
                Modifier.fillMaxWidth()
            }
        }
        val contentPaddingModifier = when (style) {
            NavbarStyle.FLOATING -> Modifier
            NavbarStyle.DOCKED -> Modifier
                .navigationBarsPadding()
                .padding(vertical = Dimens.spacing8)
        }
        val shadowModifier = if (isLiquidGlass && style == NavbarStyle.FLOATING) {
            Modifier.drawBehind {
                val rPx = with(density) { outerCornerRadius.toPx().coerceAtMost(size.height * 0.5f) }
                val layers = listOf(
                    2.dp.toPx() to 0.14f,
                    5.dp.toPx() to 0.10f,
                    9.dp.toPx() to 0.06f,
                    14.dp.toPx() to 0.03f
                )
                val dropY = 3.dp.toPx()
                layers.forEach { (spread, alpha) ->
                    drawRoundRect(
                        color = Color.Black.copy(alpha = alpha),
                        topLeft = Offset(-spread * 0.45f, dropY - spread * 0.25f),
                        size = Size(size.width + spread * 0.9f, size.height + spread),
                        cornerRadius = CornerRadius(rPx + spread * 0.5f, rPx + spread * 0.5f)
                    )
                }
            }
        } else {
            Modifier
        }

        Box(
            modifier = if (isLiquidGlass) {
                placementModifier
                    .then(shadowModifier)
                    .clip(shape)
            } else {
                placementModifier.frostedGlassSurface(shape = shape, hazeState = hazeState)
            }
        ) {
            if (isLiquidGlass && visibilityProgress > 0.01f) {
                val activeLensIdx = pillAnim.value
                val rawNormX = ((activeLensIdx + 0.5f) / tabs.size.coerceAtLeast(1)).coerceIn(0.08f, 0.92f)
                val normX = if (rtl) 1f - rawNormX else rawNormX
                LiquidGlassBackdropLayer(
                    shape = shape,
                    cornerRadius = outerCornerRadius,
                    hazeState = hazeState,
                    lensCenterNormalized = Offset(normX, 0.5f),
                    pressProgress = maxOf(navPressProgress, flightEnergy * 0.45f),
                    modifier = Modifier.matchParentSize()
                )
            }
            Box(modifier = contentPaddingModifier) {
                NavbarRow(
                    tabs = tabs,
                    selectedIndex = selectedIndex,
                    height = effectiveBarHeight,
                    reduceMotion = reduceMotion,
                    style = style,
                    glassStyle = glassStyle,
                    pillAnim = pillAnim,
                    isScrubbing = isScrubbing,
                    onScrubbingChanged = { isScrubbing = it },
                    onPendingSlideTargetChanged = { pendingSlideTargetIdx = it },
                    onAnyTabPressedChanged = { navAnyTabPressed = it },
                    onTabSelected = onTabSelected,
                    onTabReselected = onTabReselected
                )
            }
        }
    }
}

@Composable
private fun NavbarRow(
    tabs: List<NavTab>,
    selectedIndex: Int,
    height: androidx.compose.ui.unit.Dp,
    reduceMotion: Boolean,
    style: NavbarStyle = NavbarStyle.FLOATING,
    glassStyle: GlassStyle = GlassStyle.FROSTED,
    pillAnim: Animatable<Float, *>,
    isScrubbing: Boolean = false,
    onScrubbingChanged: (Boolean) -> Unit = {},
    onPendingSlideTargetChanged: (Int?) -> Unit = {},
    onAnyTabPressedChanged: (Boolean) -> Unit = {},
    onTabSelected: (NavTab) -> Unit,
    onTabReselected: ((NavTab) -> Unit)?
) {
    val haptic = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val count = tabs.size
    val isLiquidGlass = glassStyle == GlassStyle.LIQUID
    val coroutineScope = rememberCoroutineScope()

    val pressedMap = remember { mutableStateMapOf<Int, Boolean>() }
    val anyTabPressed = pressedMap.values.any { it }
    var rowWidthPx by remember { mutableStateOf(0f) }

    val activeIndicatorPos = pillAnim.value
    navbarPillPositionObserverForTest?.invoke(activeIndicatorPos)
    val pillVelocity = pillAnim.velocity
    val isInteracting = anyTabPressed || isScrubbing
    val highlightedIndex = activeIndicatorPos.roundToInt().coerceIn(0, (count - 1).coerceAtLeast(0))

    val dropletSwell by animateFloatAsState(
        targetValue = if (isInteracting && !reduceMotion && isLiquidGlass) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringPress,
        label = "dropletSwell"
    )

    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentTabs by rememberUpdatedState(tabs)
    val currentOnTabSelected by rememberUpdatedState(onTabSelected)

    val scrubGestureModifier = if (isLiquidGlass && count > 1 && !reduceMotion) {
        Modifier
            .onGloballyPositioned { coords ->
                rowWidthPx = coords.size.width.toFloat()
            }
            .pointerInput(count, rtl) {
                val velocityTracker = VelocityTracker()
                var anchorPillPos = 0f
                var grabBias = 0f
                var localPos = 0f
                var lastDetentTab = currentSelectedIndex
                val maxIdx = (count - 1).toFloat()
                val liquidSpringSpec = EuthopiarMotionTokens.SpringNavbarLiquidSlide

                fun softClamp(raw: Float): Float = when {
                    raw < 0f -> (raw * 0.28f).coerceAtLeast(-0.18f)
                    raw > maxIdx -> maxIdx + ((raw - maxIdx) * 0.28f).coerceAtMost(0.18f)
                    else -> raw
                }

                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        velocityTracker.resetTracking()
                        onPendingSlideTargetChanged(null)
                        onScrubbingChanged(true)
                        onAnyTabPressedChanged(true)
                        val w = rowWidthPx.coerceAtLeast(size.width.toFloat()).coerceAtLeast(1f)
                        val tabW = w / count
                        val fingerIdx = (((if (rtl) w - startOffset.x else startOffset.x) / tabW) - 0.5f)
                            .coerceIn(0f, maxIdx)
                        anchorPillPos = pillAnim.value
                        val diff = fingerIdx - anchorPillPos
                        grabBias = if (abs(diff) <= 0.65f) diff else 0f
                        localPos = anchorPillPos
                        lastDetentTab = anchorPillPos.roundToInt().coerceIn(0, count - 1)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val w = rowWidthPx.coerceAtLeast(size.width.toFloat()).coerceAtLeast(1f)
                        val tabW = w / count
                        val fingerIdx = ((if (rtl) w - change.position.x else change.position.x) / tabW) - 0.5f
                        // Smoothly relax initial finger grab offset as you glide away so droplet centers on finger
                        val travelFromStart = abs(fingerIdx - (anchorPillPos + grabBias))
                        val biasScale = (1f - (travelFromStart / 0.45f)).coerceIn(0f, 1f)
                        val rawTarget = fingerIdx - grabBias * biasScale
                        val clamped = softClamp(rawTarget)
                        // Light EMA smoothing filters raw 120Hz touch jitter cleanly without noticeable lag
                        val smoothed = localPos + (clamped - localPos) * 0.62f
                        localPos = smoothed
                        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                            pillAnim.snapTo(smoothed)
                        }
                        val nowTab = smoothed.roundToInt().coerceIn(0, count - 1)
                        if (nowTab != lastDetentTab) {
                            lastDetentTab = nowTab
                            try {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } catch (_: Exception) {}
                        }
                    },
                    onDragEnd = {
                        val w = rowWidthPx.coerceAtLeast(size.width.toFloat()).coerceAtLeast(1f)
                        val tabW = w / count
                        val rawVelX = try {
                            velocityTracker.calculateVelocity().x
                        } catch (_: Throwable) {
                            0f
                        }
                        val velTabsPerSec = ((rawVelX / tabW) * if (rtl) -1f else 1f).coerceIn(-6f, 6f)
                        val netMoved = localPos - anchorPillPos
                        // Reject tiny thumb-lift recoil opposite to overall slide direction
                        val cleanVel = when {
                            netMoved > 0.25f && velTabsPerSec < 0f -> 0f
                            netMoved < -0.25f && velTabsPerSec > 0f -> 0f
                            else -> velTabsPerSec
                        }
                        val projected = localPos + cleanVel.coerceIn(-3f, 3f) * 0.08f
                        val targetIdx = projected.roundToInt().coerceIn(0, count - 1)
                        val selBefore = currentSelectedIndex
                        // Only preserve forward approach velocity so droplet never recoils toward previous tabs
                        val approachDir = targetIdx.toFloat() - localPos
                        val releaseVel = if (approachDir * cleanVel > 0f) {
                            cleanVel.coerceIn(-3.2f, 3.2f)
                        } else {
                            0f
                        }

                        onAnyTabPressedChanged(false)
                        if (targetIdx != selBefore) {
                            onPendingSlideTargetChanged(targetIdx)
                        }
                        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                            onScrubbingChanged(false)
                            if (targetIdx != selBefore) {
                                try {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                } catch (_: Exception) {}
                                val tab = currentTabs[targetIdx]
                                if (tab == NavTab.PROFILE) {
                                    com.euthopiar.ui.walkthrough.WalkthroughCoordinator.instance.onTargetTapped(
                                        com.euthopiar.ui.walkthrough.WalkthroughStep.STEP_1_PROFILE
                                    )
                                }
                                currentOnTabSelected(tab)
                            }
                            pillAnim.animateTo(
                                targetValue = targetIdx.toFloat(),
                                animationSpec = liquidSpringSpec,
                                initialVelocity = releaseVel
                            )
                        }
                    },
                    onDragCancel = {
                        onAnyTabPressedChanged(false)
                        val resetTarget = currentSelectedIndex.toFloat()
                        onPendingSlideTargetChanged(null)
                        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                            onScrubbingChanged(false)
                            pillAnim.animateTo(
                                targetValue = resetTarget,
                                animationSpec = liquidSpringSpec
                            )
                        }
                    }
                )
            }
    } else {
        Modifier
    }

    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .then(scrubGestureModifier)
    ) {
        // Liquid glass lens drawn entirely in draw phase (0 recompositions on animation)
        Box(
            Modifier
                .matchParentSize()
                .drawBehind {
                    if (count == 0 || size.width <= 0f) return@drawBehind
                    val tabW = size.width / count
                    val delta = abs(highlightedIndex - activeIndicatorPos).coerceIn(0f, 1.5f)
                    val speedNorm = if (isLiquidGlass && !reduceMotion) {
                        (abs(pillVelocity) / 4.0f).coerceIn(0f, 1.35f)
                    } else {
                        0f
                    }
                    val travelDist = if (isLiquidGlass && !reduceMotion) delta.coerceIn(0f, 1.25f) else 0f
                    val liquidSpread = if (isLiquidGlass && !reduceMotion) {
                        maxOf(speedNorm * Dimens.spacing20.toPx(), travelDist * Dimens.spacing12.toPx())
                    } else {
                        (if (reduceMotion) 0f else delta.coerceAtMost(1f)) * Dimens.spacing4.toPx()
                    }
                    // Smooth C-infinity directional bias through zero (no discontinuous flip jitter)
                    val velRatio = if (isLiquidGlass && !reduceMotion) {
                        (pillVelocity / 3.2f).coerceIn(-1f, 1f)
                    } else {
                        0f
                    }
                    val visualVelRatio = if (rtl) -velRatio else velRatio
                    val tailBias = 0.18f * abs(visualVelRatio)
                    val leftWeight = 0.50f + (if (visualVelRatio >= 0f) tailBias else -tailBias)
                    val rightWeight = 0.50f + (if (visualVelRatio >= 0f) -tailBias else tailBias)
                    val leftExtend = liquidSpread * leftWeight
                    val rightExtend = liquidSpread * rightWeight

                    val verticalPinch = if (isLiquidGlass && !reduceMotion) {
                        (speedNorm * Dimens.spacing2.toPx() * 1.4f) - (dropletSwell * Dimens.spacing2.toPx())
                    } else {
                        0f
                    }
                    val swellExpandX = dropletSwell * Dimens.spacing2.toPx()
                    val basePos = if (rtl) size.width - (activeIndicatorPos + 1f) * tabW else activeIndicatorPos * tabW
                    val l = basePos - leftExtend - swellExpandX
                    val r = basePos + tabW + rightExtend + swellExpandX
                    val t = verticalPinch.coerceAtLeast(-Dimens.spacing2.toPx())
                    val b = (size.height - verticalPinch).coerceAtMost(size.height + Dimens.spacing2.toPx())
                    if (isLiquidGlass) {
                        val flightNorm = maxOf(
                            (delta / 1.15f).coerceIn(0f, 1f),
                            (speedNorm / 1.1f).coerceIn(0f, 1f)
                        )
                        drawLiquidDropletLens(
                            cellLeft = l.coerceAtLeast(0f),
                            cellTop = t,
                            cellRight = r.coerceAtMost(size.width),
                            cellBottom = b,
                            style = style,
                            travelNormalized = flightNorm,
                            swell = dropletSwell,
                            velocityNormalized = visualVelRatio
                        )
                    } else {
                        drawGlassLens(l.coerceAtLeast(0f), 0f, r.coerceAtMost(size.width), size.height, style)
                    }
                }
        )

        Row(
            Modifier.matchParentSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { i, tab ->
                val isSelected = i == selectedIndex
                val isHighlighted = i == highlightedIndex
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                LaunchedEffect(pressed) {
                    pressedMap[i] = pressed
                    onAnyTabPressedChanged(pressedMap.values.any { it })
                }
                val speedGlow = if (isLiquidGlass && !reduceMotion) (abs(pillVelocity) / 6f).coerceIn(0f, 1f) else 0f
                val iconLensMagnification = if (isLiquidGlass && isHighlighted && !reduceMotion) {
                    1f + 0.11f * maxOf(dropletSwell, speedGlow * 0.75f)
                } else {
                    1f
                }
                val scale = animateFloatAsState(
                    targetValue = when {
                        reduceMotion -> 1f
                        pressed -> EuthopiarMotionTokens.PressScaleCompact
                        else -> iconLensMagnification
                    },
                    animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringPress,
                    label = "press_${tab.name}"
                )
                val selectedInk = if (isLiquidGlass) EuthopiarColors.TextWhite96 else EuthopiarColors.TextDark
                val unselectedInk = if (isLiquidGlass) EuthopiarColors.TextWhite72 else EuthopiarColors.TextWhite54
                val tint by animateColorAsState(
                    targetValue = if (isHighlighted) selectedInk else unselectedInk,
                    animationSpec = if (reduceMotion) snap() else tween(durationMillis = Motion.DurationMicro),
                    label = "tint_${tab.name}"
                )
                var wasHighlighted by remember { mutableStateOf(isHighlighted) }
                val iconPopScale = remember { Animatable(1f) }
                val iconShineAlpha = remember { Animatable(0f) }
                LaunchedEffect(isHighlighted, isLiquidGlass, reduceMotion) {
                    if (isHighlighted && !wasHighlighted && !reduceMotion) {
                        launch {
                            iconPopScale.snapTo(if (isLiquidGlass) 1.22f else 1.12f)
                            iconPopScale.animateTo(1f, EuthopiarMotionTokens.SpringLiquidButtonRelease)
                        }
                        launch {
                            iconShineAlpha.snapTo(if (isLiquidGlass) 0.44f else 0.24f)
                            iconShineAlpha.animateTo(0f, tween(durationMillis = 260, easing = FastOutSlowInEasing))
                        }
                    } else if (reduceMotion) {
                        iconPopScale.snapTo(1f)
                        iconShineAlpha.snapTo(0f)
                    }
                    wasHighlighted = isHighlighted
                }

                val tabOuterRadius = when (style) {
                    NavbarStyle.FLOATING -> EuthopiarRadii.pill
                    NavbarStyle.DOCKED -> EuthopiarRadii.card
                }
                val tabInnerRadius = EuthopiarRadii.concentric(tabOuterRadius, Dimens.spacing4)
                val tabFocusShape = RoundedCornerShape(tabInnerRadius)

                val isProfileTab = tab == NavTab.PROFILE
                val localDensity = LocalDensity.current
                val profileWalkthroughModifier = if (isProfileTab) {
                    Modifier.onGloballyPositioned { coordinates ->
                        val cellBounds = coordinates.boundsInRoot()
                        val insetPx = with(localDensity) { Dimens.spacing4.toPx() }
                        val pillBounds = Rect(
                            left = cellBounds.left + insetPx,
                            top = cellBounds.top + insetPx,
                            right = cellBounds.right - insetPx,
                            bottom = cellBounds.bottom - insetPx
                        )
                        val cornerRadiusPx = with(localDensity) { tabInnerRadius.toPx() }
                        com.euthopiar.ui.walkthrough.WalkthroughCoordinator.instance.reportTarget(
                            step = com.euthopiar.ui.walkthrough.WalkthroughStep.STEP_1_PROFILE,
                            bounds = pillBounds,
                            cornerRadiusPx = cornerRadiusPx,
                            isInteractive = false
                        )
                    }
                } else Modifier

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(profileWalkthroughModifier)
                        .graphicsLayer {
                            scaleX = scale.value
                            scaleY = scale.value
                        }
                        .selectable(
                            selected = isSelected,
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                            onClick = {
                                if (isSelected) {
                                    onTabReselected?.invoke(tab)
                                } else {
                                    try {
                                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    } catch (_: Exception) {}
                                    if (tab == NavTab.PROFILE) {
                                        com.euthopiar.ui.walkthrough.WalkthroughCoordinator.instance.onTargetTapped(
                                            com.euthopiar.ui.walkthrough.WalkthroughStep.STEP_1_PROFILE
                                        )
                                    }
                                    onTabSelected(tab)
                                }
                            }
                        )
                        .padding(horizontal = Dimens.spacing4, vertical = Dimens.spacing4)
                        .tvFocusable(
                            shape = tabFocusShape,
                            focusedScale = 1.0f,
                            onClick = {
                                if (isSelected) {
                                    onTabReselected?.invoke(tab)
                                } else {
                                    try {
                                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    } catch (_: Exception) {}
                                    onTabSelected(tab)
                                }
                            }
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isLiquidGlass && style == NavbarStyle.FLOATING) Dimens.spacing24 else 28.dp)
                            .drawBehind {
                                val sAlpha = iconShineAlpha.value
                                if (sAlpha > 0.01f) {
                                    val haloTint = if (isLiquidGlass) Color.White else Color(0xFFB8C6E4)
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            0.0f to haloTint.copy(alpha = sAlpha),
                                            0.55f to haloTint.copy(alpha = sAlpha * 0.35f),
                                            1.0f to Color.Transparent
                                        ),
                                        radius = size.maxDimension * 0.95f
                                    )
                                }
                            }
                            .graphicsLayer {
                                val pop = iconPopScale.value
                                scaleX = pop
                                scaleY = pop
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = tab.iconSet.forState(isHighlighted),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(Dimens.iconL)
                        )
                    }

                    Spacer(modifier = Modifier.height(if (isLiquidGlass && style == NavbarStyle.FLOATING) Dimens.spacing2 else Dimens.spacing4))

                    val fontScale = LocalDensity.current.fontScale
                    val effectiveFontSize = if (fontScale > 1.15f) {
                        (11f / fontScale.coerceAtMost(1.35f)).sp
                    } else {
                        11.sp
                    }

                    Text(
                        text = tab.title,
                        color = tint,
                        style = AppTypography.labelSmall,
                        fontSize = effectiveFontSize,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (isLiquidGlass && isHighlighted) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

/**
 * Draws the active liquid glass lens capsule with specular streak, luminous gradient, and refraction pool.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGlassLens(
    cell: Rect,
    style: NavbarStyle = NavbarStyle.FLOATING
) {
    drawGlassLens(cell.left, cell.top, cell.right, cell.bottom, style)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGlassLens(
    cellLeft: Float,
    cellTop: Float,
    cellRight: Float,
    cellBottom: Float,
    style: NavbarStyle = NavbarStyle.FLOATING
) {
    val insetX = Dimens.spacing4.toPx()
    val insetY = Dimens.spacing4.toPx()
    val hair = Dimens.StrokeWidth.toPx()
    val w = (cellRight - cellLeft) - insetX * 2
    if (w <= 0f) return
    val top = cellTop + insetY
    val h = (cellBottom - cellTop) - insetY * 2
    val left = cellLeft + insetX

    val outerRadiusDp = when (style) {
        NavbarStyle.FLOATING -> EuthopiarRadii.pill
        NavbarStyle.DOCKED -> EuthopiarRadii.card
    }
    val innerRadiusPx = EuthopiarRadii.concentric(outerRadiusDp, Dimens.spacing4).toPx()
    val radius = CornerRadius(innerRadiusPx, innerRadiusPx)
    val tl = Offset(left, top)
    val sz = Size(w, h)

    // 1. Liquid Glass Lens capsule fill with subtle vertical gradient
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.92f),
                Color.White.copy(alpha = 0.88f)
            ),
            startY = top,
            endY = top + h
        ),
        topLeft = tl,
        size = sz,
        cornerRadius = radius
    )

    // 2. Crystal specular rim highlight
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White,
                Color.White.copy(alpha = 0.50f)
            ),
            startY = top,
            endY = top + h
        ),
        topLeft = tl,
        size = sz,
        cornerRadius = radius,
        style = Stroke(hair)
    )

    // 3. Subtle bottom drop shadow for 3D depth
    drawRoundRect(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.Black.copy(alpha = 0.08f),
                Color.Transparent
            ),
            center = Offset(left + w / 2f, top + h),
            radius = w * 0.55f
        ),
        topLeft = tl,
        size = sz,
        cornerRadius = radius
    )

    // 4. Specular streak near top curved edge
    val y = top + Dimens.spacing2.toPx()
    val xs = left + Dimens.spacing12.toPx()
    val xe = left + w - Dimens.spacing12.toPx()
    if (xe > xs) {
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = 0.60f),
                    Color.Transparent
                ),
                startX = xs,
                endX = xe
            ),
            start = Offset(xs, y),
            end = Offset(xe, y),
            strokeWidth = hair,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Apple Liquid Glass active lens droplet capsule:
 * - Strict concentricity (`R_outer - 4.dp`)
 * - At rest: quiet, borderless translucent fill (`White 14%`) with zero glass-on-glass outlines.
 * - While pressed or sliding (`travelNormalized > 0` or `swell > 0`): swells subtly into a raised
 *   liquid droplet with a single-direction overhead specular catchlight and soft underside shadow.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLiquidDropletLens(
    cellLeft: Float,
    cellTop: Float,
    cellRight: Float,
    cellBottom: Float,
    style: NavbarStyle = NavbarStyle.FLOATING,
    travelNormalized: Float = 0f,
    swell: Float = 0f,
    velocityNormalized: Float = 0f
) {
    val insetX = Dimens.spacing4.toPx()
    val insetY = Dimens.spacing4.toPx()
    val hair = Dimens.StrokeWidth.toPx()
    val w = (cellRight - cellLeft) - insetX * 2
    val h = (cellBottom - cellTop) - insetY * 2
    if (w <= 0f || h <= 0f) return
    val top = cellTop + insetY
    val left = cellLeft + insetX

    val outerRadiusDp = when (style) {
        NavbarStyle.FLOATING -> EuthopiarRadii.pill
        NavbarStyle.DOCKED -> EuthopiarRadii.card
    }
    val innerRadiusPx = EuthopiarRadii.concentric(outerRadiusDp, Dimens.spacing4).toPx()
    val radius = CornerRadius(innerRadiusPx, innerRadiusPx)
    val tl = Offset(left, top)
    val sz = Size(w, h)

    val dynamicEnergy = maxOf(travelNormalized, swell).coerceIn(0f, 1f)
    val velShift = velocityNormalized.coerceIn(-1f, 1f)

    // 1. Subtle lifted separation shadow ONLY when actively pressed/gliding
    if (dynamicEnergy > 0.01f) {
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.Black.copy(alpha = com.euthopiar.ui.theme.EuthopiarLiquidGlassTokens.DropletUndersideShadowAlpha * dynamicEnergy)
                ),
                startY = top,
                endY = top + h + Dimens.spacing2.toPx()
            ),
            topLeft = Offset(left, top + Dimens.HairlineWidth.toPx()),
            size = Size(w, h + Dimens.spacing2.toPx()),
            cornerRadius = radius
        )
    }

    // 2. Balanced calm frosted-crystal capsule at rest -> bright lifted liquid droplet while sliding/pressed
    val restingAlpha = com.euthopiar.ui.theme.EuthopiarLiquidGlassTokens.DropletRestFillAlpha +
        com.euthopiar.ui.theme.EuthopiarLiquidGlassTokens.DropletActiveFillBoost * dynamicEnergy
    drawRoundRect(
        color = Color.White.copy(alpha = restingAlpha),
        topLeft = tl,
        size = sz,
        cornerRadius = radius
    )

    // Delicate 360° perimeter crystal definition at rest; surges into dual-caustic specular halo in motion
    val restRim = 0.14f + 0.56f * dynamicEnergy
    val counterRim = 0.08f + 0.30f * dynamicEnergy
    drawRoundRect(
        brush = Brush.linearGradient(
            0.0f to Color.White.copy(alpha = restRim.coerceAtMost(0.76f)),
            0.28f to Color.White.copy(alpha = (0.06f + 0.16f * dynamicEnergy)),
            0.62f to Color.White.copy(alpha = (0.05f + 0.14f * dynamicEnergy)),
            1.0f to Color.White.copy(alpha = counterRim.coerceAtMost(0.46f)),
            start = Offset(left, top),
            end = Offset(left + w, top + h)
        ),
        topLeft = tl,
        size = sz,
        cornerRadius = radius,
        style = Stroke(width = hair)
    )

    // 3. Fluid internal caustic light pool shifting smoothly with droplet velocity
    if (dynamicEnergy > 0.02f) {
        val focalX = left + w * (0.5f + 0.24f * velShift)
        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.28f * dynamicEnergy),
                    Color.Transparent
                ),
                center = Offset(focalX, top + h * 0.42f),
                radius = maxOf(w, h) * 0.68f
            ),
            topLeft = tl,
            size = sz,
            cornerRadius = radius
        )
    }
}

/**
 * Frosted-glass backdrop surface for floating navigation chrome.
 * Honors [LocalUiBlurEnabled], [LocalAmoledMode], [Context.isLowEndHardware], and API >= 31,
 * with unified 0.5dp specular hairline border and zero artificial elevation shadow.
 */
private fun Modifier.frostedGlassSurface(
    shape: Shape,
    hazeState: HazeState?
): Modifier = composed {
    val uiBlurEnabled = LocalUiBlurEnabled.current
    val isAmoled = LocalAmoledMode.current
    val isLowEnd = LocalContext.current.isLowEndHardware()
    val fallbackColor = GlassDefaults.navbarFallback(isAmoled)
    val canBlur = uiBlurEnabled && !isLowEnd && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hazeState != null

    this
        .clip(shape)
        .then(
            if (canBlur) {
                Modifier.hazeEffect(state = hazeState!!) {
                    backgroundColor = EuthopiarGlassTokens.backdropBaseColor(isAmoled)
                    blurRadius = EuthopiarGlassTokens.AppleFrostBlurRadius
                    tints = GlassDefaults.appleNavbarTints(isAmoled)
                    noiseFactor = EuthopiarGlassTokens.AppleFrostNoiseFactor
                    fallbackTint = HazeTint(fallbackColor)
                }
            } else {
                Modifier.background(fallbackColor, shape)
            }
        )
        .appleFrostedEdgeIllumination(
            shape = shape,
            isAmoled = isAmoled,
            borderWidth = 0.85.dp,
            showBodySheen = false,
            showInnerTopGlow = canBlur
        )
}

/**
 * Computes the horizontal start clearance needed by screen content when [FrostedNavigationRail]
 * is overlaid on the start edge, including system cutout/navigation bar insets on that edge.
 */
fun calculateSideRailStartClearance(
    style: NavbarStyle,
    isCompactHeight: Boolean,
    leftSysInset: androidx.compose.ui.unit.Dp
): androidx.compose.ui.unit.Dp {
    val railBodyWidth = when (style) {
        NavbarStyle.FLOATING -> if (isCompactHeight) Dimens.navRailWidthCompact else Dimens.navRailTabletFloatingWidth
        NavbarStyle.DOCKED -> if (isCompactHeight) Dimens.navRailWidthCompact else Dimens.navRailWidthTablet
    }
    val outerGap = if (style == NavbarStyle.FLOATING) Dimens.navRailOuterMargin else 0.dp
    return leftSysInset + outerGap + railBodyWidth
}

/**
 * Apple Liquid Glass Navigation Rail for Tablets, Foldables, Landscape Phones, and TV.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun FrostedNavigationRail(
    currentRoute: String,
    onTabSelected: (NavTab) -> Unit,
    onTabReselected: ((NavTab) -> Unit)? = null,
    style: NavbarStyle = NavbarStyle.FLOATING,
    isCompactHeight: Boolean = false,
    isVisible: Boolean = true,
    modifier: Modifier = Modifier
) {
    val hazeState = LocalNavbarHazeState.current
    val reduceMotion = LocalReduceMotion.current
    val density = LocalDensity.current
    val effectivelyVisible = style == NavbarStyle.DOCKED || isVisible

    val layoutDirection = LocalLayoutDirection.current
    val horizontalInsets = WindowInsets.displayCutout.union(WindowInsets.navigationBars).asPaddingValues()
    val leftSysInset = horizontalInsets.calculateLeftPadding(layoutDirection)
    val railBodyWidth = when (style) {
        NavbarStyle.FLOATING -> if (isCompactHeight) Dimens.navRailWidthCompact else Dimens.navRailTabletFloatingWidth
        NavbarStyle.DOCKED -> if (isCompactHeight) Dimens.navRailWidthCompact else Dimens.navRailWidthTablet
    }
    val hideDistancePx = with(density) { (leftSysInset + Dimens.navRailOuterMargin + railBodyWidth + Dimens.spacing12).toPx() }

    val visibilityProgress by animateFloatAsState(
        targetValue = if (effectivelyVisible) 1f else 0f,
        animationSpec = when {
            reduceMotion -> snap()
            effectivelyVisible -> EuthopiarMotionTokens.SpringNavbarEnter
            else -> EuthopiarMotionTokens.SpringNavbarExit
        },
        label = "railVisibilityProgress"
    )

    val tabs = NavTab.entries
    val normalizedRoute = normalizeNavTabRoute(currentRoute)
    val selectedIndex = tabs.indexOfFirst { it.route == normalizedRoute }.coerceAtLeast(0)

    val shape = when (style) {
        NavbarStyle.FLOATING -> RoundedCornerShape(EuthopiarRadii.pill)
        NavbarStyle.DOCKED -> RoundedCornerShape(topEnd = EuthopiarRadii.card, bottomEnd = EuthopiarRadii.card)
    }
    val outerCornerRadius = when (style) {
        NavbarStyle.FLOATING -> EuthopiarRadii.pill
        NavbarStyle.DOCKED -> EuthopiarRadii.card
    }
    val glassStyle = LocalGlassStyle.current
    val isLiquidGlass = glassStyle == GlassStyle.LIQUID

    val railIndicatorIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = when {
            reduceMotion -> snap()
            isLiquidGlass -> EuthopiarMotionTokens.SpringNavbarLiquidSlide
            else -> spring(dampingRatio = 0.76f, stiffness = 420f)
        },
        label = "railLiquidLensIndex"
    )
    var railAnyTabPressed by remember { androidx.compose.runtime.mutableStateOf(false) }
    val railPressProgress by animateFloatAsState(
        targetValue = if (railAnyTabPressed && !reduceMotion) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringMicro,
        label = "railPressGlow"
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer {
                val t = visibilityProgress.coerceIn(0f, 1f)
                val smoothT = t * t * (3f - 2f * t)
                translationX = -(1f - t) * hideDistancePx
                alpha = if (reduceMotion) {
                    t
                } else {
                    ((t - 0.12f) / 0.78f).coerceIn(0f, 1f)
                }
                if (!reduceMotion && style == NavbarStyle.FLOATING) {
                    val s = 0.94f + 0.06f * smoothT
                    scaleX = s
                    scaleY = s
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.15f, 0.5f)
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val placementModifier = when (style) {
            NavbarStyle.FLOATING -> {
                Modifier
                    .padding(start = leftSysInset + Dimens.navRailOuterMargin)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(vertical = Dimens.spacing12)
                    .width(railBodyWidth)
            }
            NavbarStyle.DOCKED -> {
                Modifier
                    .fillMaxHeight()
                    .width(leftSysInset + railBodyWidth)
            }
        }
        val innerContentPadding = when (style) {
            NavbarStyle.FLOATING -> Modifier
            NavbarStyle.DOCKED -> Modifier
                .padding(start = leftSysInset)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(vertical = Dimens.spacing12)
        }

        val railShadowModifier = if (isLiquidGlass && style == NavbarStyle.FLOATING) {
            Modifier.drawBehind {
                val rPx = with(density) { outerCornerRadius.toPx().coerceAtMost(size.width * 0.5f) }
                val layers = listOf(
                    2.dp.toPx() to 0.14f,
                    5.dp.toPx() to 0.10f,
                    9.dp.toPx() to 0.06f,
                    14.dp.toPx() to 0.03f
                )
                val dropY = 3.dp.toPx()
                layers.forEach { (spread, alpha) ->
                    drawRoundRect(
                        color = Color.Black.copy(alpha = alpha),
                        topLeft = Offset(-spread * 0.45f, dropY - spread * 0.25f),
                        size = Size(size.width + spread * 0.9f, size.height + spread),
                        cornerRadius = CornerRadius(rPx + spread * 0.5f, rPx + spread * 0.5f)
                    )
                }
            }
        } else {
            Modifier
        }

        Box(
            modifier = if (isLiquidGlass) {
                placementModifier
                    .then(railShadowModifier)
                    .clip(shape)
            } else {
                placementModifier.frostedGlassSurface(shape = shape, hazeState = hazeState)
            }
        ) {
            if (isLiquidGlass && visibilityProgress > 0.01f) {
                val normY = ((railIndicatorIndex + 0.5f) / tabs.size.coerceAtLeast(1)).coerceIn(0.08f, 0.92f)
                LiquidGlassBackdropLayer(
                    shape = shape,
                    cornerRadius = outerCornerRadius,
                    hazeState = hazeState,
                    lensCenterNormalized = Offset(0.5f, normY),
                    pressProgress = railPressProgress,
                    preset = com.euthopiar.ui.theme.LiquidGlassPreset.RAIL,
                    modifier = Modifier.matchParentSize()
                )
            }

            Box(
                modifier = innerContentPadding.let { base ->
                    if (isCompactHeight) base.verticalScroll(rememberScrollState()) else base
                },
                contentAlignment = Alignment.Center
            ) {
                if (style == NavbarStyle.DOCKED && !isCompactHeight) {
                    Text(
                        text = "E",
                        style = AppTypography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = EuthopiarColors.TextWhite88,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = Dimens.spacing12)
                    )
                }

                NavbarRailColumn(
                    tabs = tabs,
                    selectedIndex = selectedIndex,
                    tabSlotHeight = if (isCompactHeight) Dimens.spacing56 else Dimens.spacing64,
                    showLabels = !isCompactHeight,
                    reduceMotion = reduceMotion,
                    style = style,
                    glassStyle = glassStyle,
                    indicatorIndex = railIndicatorIndex,
                    onAnyTabPressedChanged = { railAnyTabPressed = it },
                    onTabSelected = onTabSelected,
                    onTabReselected = onTabReselected,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun NavbarRailColumn(
    tabs: List<NavTab>,
    selectedIndex: Int,
    tabSlotHeight: androidx.compose.ui.unit.Dp,
    showLabels: Boolean,
    reduceMotion: Boolean,
    style: NavbarStyle,
    glassStyle: GlassStyle = GlassStyle.FROSTED,
    indicatorIndex: Float = selectedIndex.toFloat(),
    onAnyTabPressedChanged: (Boolean) -> Unit = {},
    onTabSelected: (NavTab) -> Unit,
    onTabReselected: ((NavTab) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val count = tabs.size
    val totalHeight = tabSlotHeight * count
    val isLiquidGlass = glassStyle == GlassStyle.LIQUID

    var activePressed by remember { androidx.compose.runtime.mutableStateOf(false) }
    val dropletSwell by animateFloatAsState(
        targetValue = if (activePressed && !reduceMotion && isLiquidGlass) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringPress,
        label = "railDropletSwell"
    )

    Box(
        modifier = modifier.height(totalHeight)
    ) {
        // Vertical sliding Liquid Glass lens rendered in draw phase
        Box(
            Modifier
                .matchParentSize()
                .drawBehind {
                    if (count == 0 || size.height <= 0f) return@drawBehind
                    val tabH = size.height / count
                    val delta = abs(selectedIndex - indicatorIndex).coerceIn(0f, 1.5f)
                    val stretchFactor = if (reduceMotion) 0f else delta
                    val flightStretch = if (isLiquidGlass) {
                        stretchFactor * Dimens.spacing12.toPx()
                    } else {
                        stretchFactor.coerceAtMost(1f) * Dimens.spacing4.toPx()
                    }
                    val horizontalPinch = if (isLiquidGlass && !reduceMotion) {
                        (delta.coerceAtMost(1f) * Dimens.spacing4.toPx()) - (dropletSwell * Dimens.spacing2.toPx())
                    } else {
                        0f
                    }
                    val t = (indicatorIndex * tabH - flightStretch * 0.5f - dropletSwell * Dimens.spacing2.toPx()).coerceAtLeast(0f)
                    val b = (t + tabH + flightStretch + dropletSwell * Dimens.spacing4.toPx()).coerceAtMost(size.height)
                    val l = horizontalPinch.coerceAtLeast(0f)
                    val r = (size.width - horizontalPinch).coerceAtMost(size.width)
                    if (isLiquidGlass) {
                        drawLiquidDropletLens(
                            cellLeft = l,
                            cellTop = t,
                            cellRight = r,
                            cellBottom = b,
                            style = style,
                            travelNormalized = (delta / 1.5f).coerceIn(0f, 1f),
                            swell = dropletSwell
                        )
                    } else {
                        drawGlassLens(0f, t, size.width, b, style)
                    }
                }
        )

        Column(
            modifier = Modifier.matchParentSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            tabs.forEachIndexed { i, tab ->
                val isSelected = i == selectedIndex
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                androidx.compose.runtime.LaunchedEffect(pressed) {
                    if (pressed) {
                        activePressed = true
                        onAnyTabPressedChanged(true)
                    } else {
                        activePressed = false
                        onAnyTabPressedChanged(false)
                    }
                }
                val scale = animateFloatAsState(
                    targetValue = if (pressed && !reduceMotion) EuthopiarMotionTokens.PressScaleCompact else 1f,
                    animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringPress,
                    label = "rail_press_${tab.name}"
                )
                val selectedInk = if (isLiquidGlass) EuthopiarColors.TextWhite96 else EuthopiarColors.TextDark
                val unselectedInk = if (isLiquidGlass) EuthopiarColors.TextWhite72 else EuthopiarColors.TextWhite54
                val tint by animateColorAsState(
                    targetValue = if (isSelected) selectedInk else unselectedInk,
                    animationSpec = if (reduceMotion) snap() else tween(durationMillis = Motion.DurationMicro),
                    label = "rail_tint_${tab.name}"
                )

                val tabOuterRadius = when (style) {
                    NavbarStyle.FLOATING -> EuthopiarRadii.pill
                    NavbarStyle.DOCKED -> EuthopiarRadii.card
                }
                val tabInnerRadius = EuthopiarRadii.concentric(tabOuterRadius, Dimens.spacing4)
                val tabFocusShape = RoundedCornerShape(tabInnerRadius)

                val isProfileTab = tab == NavTab.PROFILE
                val localDensity = LocalDensity.current
                val profileWalkthroughModifier = if (isProfileTab) {
                    Modifier.onGloballyPositioned { coordinates ->
                        val cellBounds = coordinates.boundsInRoot()
                        val insetPx = with(localDensity) { Dimens.spacing4.toPx() }
                        val pillBounds = Rect(
                            left = cellBounds.left + insetPx,
                            top = cellBounds.top + insetPx,
                            right = cellBounds.right - insetPx,
                            bottom = cellBounds.bottom - insetPx
                        )
                        val cornerRadiusPx = with(localDensity) { tabInnerRadius.toPx() }
                        com.euthopiar.ui.walkthrough.WalkthroughCoordinator.instance.reportTarget(
                            step = com.euthopiar.ui.walkthrough.WalkthroughStep.STEP_1_PROFILE,
                            bounds = pillBounds,
                            cornerRadiusPx = cornerRadiusPx,
                            isInteractive = false
                        )
                    }
                } else Modifier

                val activateTab: () -> Unit = {
                    if (isSelected) {
                        onTabReselected?.invoke(tab)
                    } else {
                        try {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        } catch (_: Exception) {}
                        if (isProfileTab) {
                            com.euthopiar.ui.walkthrough.WalkthroughCoordinator.instance.onTargetTapped(
                                com.euthopiar.ui.walkthrough.WalkthroughStep.STEP_1_PROFILE
                            )
                        }
                        onTabSelected(tab)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(tabSlotHeight)
                        .then(profileWalkthroughModifier)
                        .graphicsLayer {
                            scaleX = scale.value
                            scaleY = scale.value
                        }
                        .semantics {
                            this.role = Role.Tab
                            this.selected = isSelected
                        }
                        .selectable(
                            selected = isSelected,
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                            onClick = activateTab
                        )
                        .padding(horizontal = Dimens.spacing4, vertical = Dimens.spacing4)
                        .tvFocusable(
                            shape = tabFocusShape,
                            focusedScale = 1.0f,
                            onClick = activateTab
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier.size(Dimens.spacing24),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = tab.iconSet.forState(isSelected),
                            contentDescription = if (showLabels) null else tab.title,
                            tint = tint,
                            modifier = Modifier.size(if (showLabels) Dimens.iconM else Dimens.iconL)
                        )
                    }

                    if (showLabels) {
                        Spacer(modifier = Modifier.height(Dimens.spacing2))
                        val fontScale = LocalDensity.current.fontScale
                        val effectiveFontSize = if (fontScale > 1.15f) {
                            (10.5f / fontScale.coerceAtMost(1.35f)).sp
                        } else {
                            10.5.sp
                        }
                        Text(
                            text = tab.title,
                            color = tint,
                            style = AppTypography.labelSmall,
                            fontSize = effectiveFontSize,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

/**
 * Legacy wrapper preserved for source compatibility; delegates directly to [FrostedNavigationRail].
 */
@Composable
fun AdaptiveNavigationRail(
    currentRoute: String,
    onTabSelected: (NavTab) -> Unit,
    onTabReselected: ((NavTab) -> Unit)? = null,
    style: NavbarStyle = NavbarStyle.FLOATING,
    isCompactHeight: Boolean = false,
    isVisible: Boolean = true,
    modifier: Modifier = Modifier
) {
    FrostedNavigationRail(
        currentRoute = currentRoute,
        onTabSelected = onTabSelected,
        onTabReselected = onTabReselected,
        style = style,
        isCompactHeight = isCompactHeight,
        isVisible = isVisible,
        modifier = modifier
    )
}
