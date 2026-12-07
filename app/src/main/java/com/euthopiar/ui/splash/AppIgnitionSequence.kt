package com.euthopiar.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.euthopiar.ui.theme.AppFontFamily
import com.euthopiar.ui.theme.AppTypography
import com.euthopiar.ui.theme.Dimens
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.LocalAmoledMode
import com.euthopiar.ui.theme.LocalReduceMotion
import com.euthopiar.ui.theme.Motion
import com.euthopiar.ui.theme.TextPrimary
import com.euthopiar.ui.theme.rememberWindowDimensions
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private val BreathingEasing = CubicBezierEasing(0.40f, 0.0f, 0.60f, 1.0f)

/**
 * Wordmark-Centric App Ignition & Shared Coordinate Docking Unfurl.
 *
 * Implements:
 * - Shared geometry docking, velocity continuity, zero artificial latency, zero recomposition.
 * - Pre-cached radial glow brush scaled on GPU via transform matrix (zero per-frame Brush allocation).
 * - Static centered wordmark under [LocalReduceMotion].
 */
@Composable
fun AppIgnitionSequence(
    onIgnitionFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val isAmoled = LocalAmoledMode.current
    val density = LocalDensity.current

    val windowDims = rememberWindowDimensions()
    val layoutDirection = LocalLayoutDirection.current
    val cutoutStart = WindowInsets.displayCutout.asPaddingValues().calculateLeftPadding(layoutDirection)
    val railFallbackStart = if (windowDims.useSideNavigationRail) {
        if (windowDims.isCompactHeight) {
            Dimens.navRailWidthCompact + Dimens.navRailOuterMargin
        } else {
            Dimens.navRailWidthTablet + Dimens.navRailOuterMargin
        }
    } else {
        0.dp
    }
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val statusBarTopPx = with(density) { statusBarTopPadding.toPx() }
    val targetLeftX = with(density) { (Dimens.spacing16 + maxOf(cutoutStart, railFallbackStart)).toPx() }
    val headerHeightPx = with(density) {
        (if (windowDims.isCompactHeight) Dimens.spacing48 else Dimens.spacing56).toPx()
    }

    val destinationMode by AppLaunchCoordinator.destinationMode.collectAsState()
    val reportedTarget by AppLaunchCoordinator.wordmarkTargetOffset.collectAsState()
    val baseBg = if (isAmoled) EuthopiarColors.AmoledBackground else EuthopiarColors.Background

    val wordmarkStyle = AppTypography.titleMedium.copy(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        letterSpacing = 0.20.em,
        color = TextPrimary
    )

    // Reduced motion fast path: show calm static centered wordmark instead of blank flash
    if (reduceMotion) {
        LaunchedEffect(Unit) {
            withTimeoutOrNull(8000L) {
                combine(
                    AppLaunchCoordinator.isHomeDataReady,
                    AppLaunchCoordinator.destinationMode
                ) { homeReady, mode ->
                    homeReady || mode == LaunchDestinationMode.ONBOARDING || mode == LaunchDestinationMode.PIN_LOCK
                }.first { it }
            }
            delay(Motion.DurationMicro.toLong())
            AppLaunchCoordinator.notifyIgnitionFinished()
            onIgnitionFinished()
        }
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(baseBg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "2%",
                style = wordmarkStyle
            )
        }
        return
    }

    // Animation clocks (driven on frame pulse without causing recomposition)
    val igniteAlpha = remember { Animatable(0f) }
    val breathingClock = remember { Animatable(0f) }
    val dockClock = remember { Animatable(0f) }

    // Dynamic Early Release Orchestrator
    LaunchedEffect(Unit) {
        launch {
            igniteAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = Motion.DurationPopoverEnter, easing = Motion.EaseOutQuint)
            )
        }
        val breathingJob = launch {
            breathingClock.animateTo(
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 950, easing = BreathingEasing),
                    repeatMode = RepeatMode.Reverse
                )
            )
        }

        // Minimum fluid settling duration to establish visual anchor
        val minDelayJob = launch { delay(280L) }

        // Wait directly for Home catalog data to be 100% ready or Onboarding/PIN Lock fast path (safety ceiling of 8000ms for dead network)
        withTimeoutOrNull(8000L) {
            combine(
                AppLaunchCoordinator.isHomeDataReady,
                AppLaunchCoordinator.destinationMode
            ) { homeReady, mode ->
                homeReady || mode == LaunchDestinationMode.ONBOARDING || mode == LaunchDestinationMode.PIN_LOCK
            }.first { it }
        }

        // Ensure minimum visual anchor presence
        minDelayJob.join()

        breathingJob.cancel()

        // Phase 2: Shared Coordinate Docking with velocity continuity
        dockClock.animateTo(
            targetValue = 1.0f,
            animationSpec = spring(
                dampingRatio = 0.90f,
                stiffness = 320f
            )
        )

        AppLaunchCoordinator.notifyIgnitionFinished()
        onIgnitionFinished()
    }

    var textWidthPx by remember { mutableFloatStateOf(with(density) { 136.dp.toPx() }) }
    var textHeightPx by remember { mutableFloatStateOf(with(density) { 22.dp.toPx() }) }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val screenWidthPx = constraints.maxWidth.toFloat()
        val screenHeightPx = constraints.maxHeight.toFloat()

        // Child backdrop Box with dark background & pre-cached radial glow scaled in GPU transform
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val dock = dockClock.value
                    alpha = if (dock <= 0.15f) 1f else (1f - ((dock - 0.15f) / 0.70f)).coerceIn(0f, 1f)
                }
                .background(baseBg)
                .drawWithCache {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val baseRadius = 220.dp.toPx()
                    val breathRadiusDelta = 28.dp.toPx()

                    // Display Color Science: AMOLED non-linear cubic stops vs LCD velvet obsidian
                    val gradientColors = if (isAmoled) {
                        listOf(
                            Color.White.copy(alpha = 0.18f),
                            Color(0xFFEDEFEF).copy(alpha = 0.10f),
                            Color(0xFFCCD4E2).copy(alpha = 0.045f),
                            Color(0xFF1B222E).copy(alpha = 0.01f),
                            Color.Transparent
                        )
                    } else {
                        listOf(
                            Color.White.copy(alpha = 0.22f),
                            Color(0xFFB0C0D8).copy(alpha = 0.12f),
                            Color(0xFF2A3444).copy(alpha = 0.05f),
                            Color(0xFF12151B).copy(alpha = 0.012f),
                            Color.Transparent
                        )
                    }

                    // Cached once per size/mode — zero per-frame Brush allocation
                    val cachedBrush = Brush.radialGradient(
                        colors = gradientColors,
                        center = center,
                        radius = baseRadius.coerceAtLeast(10f)
                    )

                    onDrawBehind {
                        val breath = breathingClock.value
                        val dock = dockClock.value
                        val currentRadius = (baseRadius + breathRadiusDelta * breath * (1f - dock)) * (1f - dock * 0.45f)
                        val currentAlpha = (1f - dock).coerceIn(0f, 1f) * igniteAlpha.value

                        if (currentAlpha > 0.01f) {
                            val scaleFactor = (currentRadius / baseRadius).coerceAtLeast(0.05f)
                            withTransform({
                                scale(scaleFactor, scaleFactor, pivot = center)
                            }) {
                                drawCircle(
                                    brush = cachedBrush,
                                    center = center,
                                    radius = baseRadius,
                                    alpha = currentAlpha
                                )
                            }
                        }
                    }
                }
        )

        // Shared Docking Wordmark ("2%")
        // 100% Hardware-accelerated inside graphicsLayer (Zero Recomposition during 60/120fps motion)
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .graphicsLayer {
                    val dock = dockClock.value
                    val breath = breathingClock.value
                    val liveMode = destinationMode
                    val liveTarget = reportedTarget
                    val nonHome = liveMode == LaunchDestinationMode.ONBOARDING || liveMode == LaunchDestinationMode.PIN_LOCK
                    val ignite = igniteAlpha.value

                    val startScale = 1.35f
                    val startLeftX = (screenWidthPx - (textWidthPx * startScale)) / 2f
                    val startTopY = (screenHeightPx - textHeightPx) / 2f

                    if (nonHome) {
                        val currentScale = startScale + (0.07f * dock)
                        translationX = startLeftX
                        translationY = startTopY
                        scaleX = currentScale
                        scaleY = currentScale
                        alpha = ((1f - dock) * ignite).coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                    } else {
                        val targetScale = 1.00f
                        val breathScale = 0.03f * breath * (1f - dock)
                        val igniteScaleOffset = (1f - ignite) * -0.04f
                        val currentScale = (startScale + breathScale + igniteScaleOffset) + (targetScale - startScale) * dock

                        val resolvedTargetLeftX = liveTarget?.x ?: targetLeftX
                        val resolvedTargetTopY = liveTarget?.y ?: (statusBarTopPx + ((headerHeightPx - textHeightPx) / 2f).coerceAtLeast(0f))

                        val currentX = startLeftX + (resolvedTargetLeftX - startLeftX) * dock
                        val currentY = startTopY + (resolvedTargetTopY - startTopY) * dock

                        translationX = currentX
                        translationY = currentY
                        scaleX = currentScale
                        scaleY = currentScale
                        alpha = ignite.coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                }
                .onSizeChanged { size ->
                    if (size.width > 0) {
                        textWidthPx = size.width.toFloat()
                        textHeightPx = size.height.toFloat()
                    }
                }
        ) {
            Text(
                text = "2%",
                style = wordmarkStyle
            )
        }
    }
}
