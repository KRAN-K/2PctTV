package com.euthopiar.ui.theme

import com.euthopiar.ui.components.defaultFocusRing
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * Coordinates interactive Liquid Glass / Apple Frosted button touch optics:
 * - Touch point normalized `[0..1, 0..1]` for broad soft touch highlight bloom
 * - Smooth pressed boolean driving white-tinted illumination, edge catchlight surge, and elastic scale
 */
@Stable
class LiquidPressState internal constructor() {
    var isPressed by mutableStateOf(false)
        internal set

    var touchNormalized by mutableStateOf(Offset(0.5f, 0.5f))
        internal set

    internal fun onPressStart(normalizedOffset: Offset) {
        touchNormalized = normalizedOffset
        isPressed = true
    }

    internal fun onTouchMove(normalizedOffset: Offset) {
        touchNormalized = normalizedOffset
    }

    internal fun onPressEnd() {
        isPressed = false
    }
}

@Composable
fun rememberLiquidPressState(): LiquidPressState {
    return remember { LiquidPressState() }
}

/**
 * Animates interactive press shine with fast finger-contact bloom ([SpringLiquidIllumination])
 * and lush optical glow decay on release ([SpringLiquidGlowDecay]) synced to the elastic release bounce.
 */
@Composable
fun animateLiquidPressProgress(
    isPressed: Boolean,
    enabled: Boolean = true
): Float {
    val reduceMotion = LocalReduceMotion.current
    val active = isPressed && enabled
    val progress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = when {
            reduceMotion -> snap()
            active -> EuthopiarMotionTokens.SpringLiquidIllumination
            else -> EuthopiarMotionTokens.SpringLiquidGlowDecay
        },
        label = "liquidButtonPressProgress"
    )
    return progress
}

/**
 * Exaggerated, fluid Apple iOS/iPadOS 26 interactive glass button press modifier:
 * - On touch down: swells organically (`1.08x` pills / `1.16x` circles) anchored toward touch point
 *   with subtle liquid drag-pull translation tracking finger slide
 * - On release: rebounds with buoyant elastic bounce ([SpringLiquidButtonRelease])
 * - Drives finger-tracked radial shine & edge halo surge via [LiquidPressState]
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.liquidGlassPressable(
    pressState: LiquidPressState,
    enabled: Boolean = true,
    swellScale: Float = EuthopiarMotionTokens.LiquidButtonSwellScalePill,
    pressedAlpha: Float = 1.0f,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
    interactionSource: MutableInteractionSource? = null,
    debounceIntervalMs: Long = 300L,
    onClick: () -> Unit
): Modifier = composed {
    val reduceMotion = LocalReduceMotion.current
    val haptic = LocalHapticFeedback.current

    val pressFloat by animateFloatAsState(
        targetValue = if (pressState.isPressed && enabled && !reduceMotion) 1f else 0f,
        animationSpec = when {
            reduceMotion -> snap()
            pressState.isPressed -> EuthopiarMotionTokens.SpringLiquidButtonPress
            else -> EuthopiarMotionTokens.SpringLiquidButtonRelease
        },
        label = "liquidButtonSwellScale"
    )
    val scale = 1f + (swellScale - 1f) * pressFloat

    val alpha by animateFloatAsState(
        targetValue = if (pressState.isPressed && enabled) pressedAlpha else 1f,
        animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringLiquidGlowDecay,
        label = "liquidButtonAlpha"
    )

    val actualInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
    val lastClickTime = remember { longArrayOf(-100000L) }
    val debouncedOnClick = remember(onClick, debounceIntervalMs) {
        {
            val now = SystemClock.elapsedRealtime()
            if (debounceIntervalMs <= 0L || now - lastClickTime[0] >= debounceIntervalMs) {
                lastClickTime[0] = now
                onClick()
            }
        }
    }

    this
        .zIndex(if (pressState.isPressed || pressFloat > 0.005f) 12f else 0f)
        .graphicsLayer {
            val touchDx = (pressState.touchNormalized.x - 0.5f).coerceIn(-0.5f, 0.5f)
            val touchDy = (pressState.touchNormalized.y - 0.5f).coerceIn(-0.5f, 0.5f)
            val pullWeight = pressFloat.coerceIn(0f, 1.15f)
            val pullMaxPx = 2.6.dp.toPx()
            scaleX = scale
            scaleY = scale
            translationX = touchDx * pullMaxPx * pullWeight
            translationY = touchDy * pullMaxPx * pullWeight
            transformOrigin = TransformOrigin(
                pivotFractionX = (0.5f + touchDx * 0.24f * pullWeight).coerceIn(0.25f, 0.75f),
                pivotFractionY = (0.5f + touchDy * 0.24f * pullWeight).coerceIn(0.25f, 0.75f)
            )
            this.alpha = alpha
        }
        .defaultFocusRing(actualInteractionSource)
        .clickable(
            interactionSource = actualInteractionSource,
            indication = null,
            enabled = enabled,
            role = role,
            onClickLabel = onClickLabel,
            onClick = debouncedOnClick
        )
        .pointerInput(enabled, pressState) {
            if (!enabled) return@pointerInput
            val exitSlopPx = 20.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val w = size.width.coerceAtLeast(1).toFloat()
                val h = size.height.coerceAtLeast(1).toFloat()
                pressState.onPressStart(
                    Offset(
                        x = (down.position.x / w).coerceIn(0f, 1f),
                        y = (down.position.y / h).coerceIn(0f, 1f)
                    )
                )
                try {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                } catch (_: Throwable) {
                }

                try {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Final)
                        val active = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!active.pressed) break
                        if (active.positionChanged() && active.isConsumed) break
                        val px = active.position.x
                        val py = active.position.y
                        if (px < -exitSlopPx || px > w + exitSlopPx ||
                            py < -exitSlopPx || py > h + exitSlopPx
                        ) {
                            break
                        }
                        pressState.onTouchMove(
                            Offset(
                                x = (px / w).coerceIn(0f, 1f),
                                y = (py / h).coerceIn(0f, 1f)
                            )
                        )
                    }
                } finally {
                    pressState.onPressEnd()
                }
            }
        }
}

/**
 * Draws soft multi-pass Apple grounding ambient shadow beneath floating chrome pills & buttons.
 */
fun Modifier.glassElevationShadow(
    cornerRadius: Dp = EuthopiarRadii.pill,
    elevationAlpha: Float = 0.16f
): Modifier = drawBehind {
    if (size.width < 2f || size.height < 2f) return@drawBehind
    val rPx = cornerRadius.toPx().coerceAtMost(size.height * 0.5f)
    val dropY = 3.dp.toPx()
    val passes = arrayOf(
        2.dp.toPx() to elevationAlpha,
        6.dp.toPx() to (elevationAlpha * 0.65f),
        12.dp.toPx() to (elevationAlpha * 0.32f)
    )
    for ((spread, a) in passes) {
        drawRoundRect(
            color = Color.Black.copy(alpha = a),
            topLeft = Offset(-spread * 0.45f, dropY - spread * 0.25f),
            size = Size(size.width + spread * 0.9f, size.height + spread),
            cornerRadius = CornerRadius(rPx + spread * 0.5f, rPx + spread * 0.5f)
        )
    }
}

private fun buildDualCausticRimBrush(
    widthPx: Float,
    heightPx: Float,
    topLeftAlpha: Float,
    sideAlpha: Float,
    bottomRightAlpha: Float
): Brush = Brush.linearGradient(
    0.0f to Color.White.copy(alpha = topLeftAlpha),
    0.26f to Color.White.copy(alpha = sideAlpha),
    0.50f to Color.White.copy(alpha = (sideAlpha * 0.72f).coerceAtLeast(0.06f)),
    0.76f to Color.White.copy(alpha = sideAlpha),
    1.0f to Color.White.copy(alpha = bottomRightAlpha),
    start = Offset(0f, 0f),
    end = Offset(widthPx, heightPx)
)

private fun ContentDrawScope.drawGlassTouchShineAndRim(
    path: Path,
    borderPx: Float,
    pressProgress: Float,
    touchNormalized: Offset,
    rimBrush: Brush,
    liftAlpha: Float,
    glowCenterAlpha: Float,
    glowMidAlpha: Float,
    rimSurgeAlpha: Float,
    baseSheenBrush: Brush? = null,
    innerTopBevelBrush: Brush? = null,
    innerBevelStrokePx: Float = 0f
) {
    val w = size.width
    val h = size.height
    val t = pressProgress.coerceIn(0f, 1f)
    val cx = (w * touchNormalized.x.coerceIn(0f, 1f))
    val cy = (h * touchNormalized.y.coerceIn(0f, 1f))
    val bloomRadius = (maxOf(w, h) * 0.92f).coerceAtLeast(24f)

    clipPath(path) {
        if (baseSheenBrush != null) {
            drawPath(path = path, brush = baseSheenBrush)
        }
        if (innerTopBevelBrush != null && innerBevelStrokePx > 0f) {
            drawPath(
                path = path,
                brush = innerTopBevelBrush,
                style = Stroke(width = innerBevelStrokePx)
            )
        }
        if (t > 0.002f) {
            // Translucent glass illumination lift (keeps backdrop glow visible, never opaque paper)
            if (liftAlpha > 0f) {
                drawRect(color = Color.White.copy(alpha = liftAlpha * t))
            }
            // Radial touch-centered liquid shine bloom tracking live finger coordinate
            drawRect(
                brush = Brush.radialGradient(
                    0.0f to Color.White.copy(alpha = glowCenterAlpha * t),
                    0.42f to Color.White.copy(alpha = glowMidAlpha * t),
                    1.0f to Color.Transparent,
                    center = Offset(cx, cy),
                    radius = bloomRadius
                )
            )
        }
    }

    drawContent()

    if (borderPx > 0f) {
        clipPath(path) {
            drawPath(
                path = path,
                brush = rimBrush,
                style = Stroke(width = borderPx * 2f)
            )
            if (t > 0.002f && rimSurgeAlpha > 0f) {
                // Edge lighting surges brightly around touch contact + wraps across full perimeter
                val edgeFlareBrush = Brush.radialGradient(
                    0.0f to Color.White.copy(alpha = rimSurgeAlpha * t),
                    0.55f to Color.White.copy(alpha = (rimSurgeAlpha * 0.58f) * t),
                    1.0f to Color.White.copy(alpha = (rimSurgeAlpha * 0.34f) * t),
                    center = Offset(cx, cy),
                    radius = (maxOf(w, h) * 1.05f).coerceAtLeast(28f)
                )
                drawPath(
                    path = path,
                    brush = edgeFlareBrush,
                    style = Stroke(width = borderPx * (2.2f + 0.9f * t))
                )
            }
        }
    }
}

/**
 * Apple Spotlight-calibrated Frosted Glass edge lighting & interactive touch illumination:
 * 1. Clean interior without milky diagonal corner smear by default ([showBodySheen] = false)
 * 2. Subtle 360° dual-caustic perimeter hairline (brighter at 10:30 & 4:30, never dead along bottom)
 * 3. Luminous radial finger-tracked touch bloom + surging perimeter rim glow on press
 */
fun Modifier.appleFrostedEdgeIllumination(
    shape: Shape,
    isAmoled: Boolean = false,
    borderWidth: Dp = 0.85.dp,
    borderColorOverride: Color? = null,
    showBodySheen: Boolean = false,
    showInnerTopGlow: Boolean = true,
    pressProgress: Float = 0f,
    touchNormalized: Offset = Offset(0.5f, 0.5f)
): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    if (w < 2f || h < 2f) {
        return@drawWithCache onDrawWithContent { drawContent() }
    }

    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val borderPx = borderWidth.toPx()

    val sheenBrush = if (showBodySheen) {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isAmoled) 0.05f else 0.07f),
                Color.Transparent
            ),
            start = Offset(w * 0.12f, 0f),
            end = Offset(w * 0.60f, h * 0.52f)
        )
    } else null

    val innerTopGlowBrush = if (showInnerTopGlow && borderPx > 0f) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isAmoled) 0.10f else 0.14f),
                Color.Transparent,
                Color.White.copy(alpha = if (isAmoled) 0.04f else 0.06f)
            ),
            startY = 0f,
            endY = h
        )
    } else null

    val rimBrush = borderColorOverride?.let { SolidColor(it) } ?: buildDualCausticRimBrush(
        widthPx = w,
        heightPx = h,
        topLeftAlpha = if (isAmoled) 0.28f else 0.36f,
        sideAlpha = if (isAmoled) 0.12f else 0.16f,
        bottomRightAlpha = if (isAmoled) 0.22f else 0.28f
    )

    val innerBevelStrokePx = 1.15.dp.toPx()

    onDrawWithContent {
        drawGlassTouchShineAndRim(
            path = path,
            borderPx = borderPx,
            pressProgress = pressProgress,
            touchNormalized = touchNormalized,
            rimBrush = rimBrush,
            liftAlpha = 0.12f,
            glowCenterAlpha = 0.40f,
            glowMidAlpha = 0.14f,
            rimSurgeAlpha = 0.42f,
            baseSheenBrush = sheenBrush,
            innerTopBevelBrush = innerTopGlowBrush,
            innerBevelStrokePx = innerBevelStrokePx
        )
    }
}

/**
 * Glossy optical Liquid Glass surface overlay for inline non-nested buttons (`HeroCarousel`, Header droplets):
 * renders 360° dual-caustic crystal rim catchlights, curved interior bevel, and finger-tracked translucent
 * radial shine + rim flare on press (no opaque white wash).
 */
fun Modifier.liquidGlassButtonEdgeOverlay(
    shape: Shape,
    isAmoled: Boolean = false,
    variant: LiquidGlassVariant = LiquidGlassVariant.DARK_CRYSTAL,
    pressProgress: Float = 0f,
    touchNormalized: Offset = Offset(0.5f, 0.5f)
): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    if (w < 2f || h < 2f) {
        return@drawWithCache onDrawWithContent { drawContent() }
    }

    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val strokePx = 1.05.dp.toPx()
    val bevelPx = 1.9.dp.toPx()
    val isProminent = variant == LiquidGlassVariant.PROMINENT_LIGHT

    val specularSheen = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (isProminent) 0.10f else 0.055f),
            Color.Transparent
        ),
        start = Offset(w * 0.12f, 0f),
        end = Offset(w * 0.62f, h * 0.65f)
    )

    val crystalRim = buildDualCausticRimBrush(
        widthPx = w,
        heightPx = h,
        topLeftAlpha = if (isProminent) 0.96f else if (isAmoled) 0.64f else 0.74f,
        sideAlpha = if (isProminent) 0.48f else 0.22f,
        bottomRightAlpha = if (isProminent) 0.80f else if (isAmoled) 0.46f else 0.54f
    )

    val innerLensArc = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (isProminent) 0.36f else 0.24f),
            Color.Transparent,
            Color.White.copy(alpha = if (isProminent) 0.16f else 0.11f)
        ),
        startY = 0f,
        endY = h
    )

    onDrawWithContent {
        drawGlassTouchShineAndRim(
            path = path,
            borderPx = strokePx,
            pressProgress = pressProgress,
            touchNormalized = touchNormalized,
            rimBrush = crystalRim,
            liftAlpha = if (isProminent) 0.10f else EuthopiarLiquidGlassTokens.PressGlassLiftAlpha,
            glowCenterAlpha = if (isProminent) 0.30f else EuthopiarLiquidGlassTokens.TouchGlowCenterAlpha,
            glowMidAlpha = if (isProminent) 0.10f else EuthopiarLiquidGlassTokens.TouchGlowMidAlpha,
            rimSurgeAlpha = if (isProminent) 0.28f else EuthopiarLiquidGlassTokens.TouchRimBoostAlpha,
            baseSheenBrush = specularSheen,
            innerTopBevelBrush = innerLensArc,
            innerBevelStrokePx = bevelPx
        )
    }
}

/**
 * Dedicated bottom-edge-only illumination & specular rim catchlight for top-docked headers (`TopHeaderBar`).
 * Top edge flush with status bar stays dark/clean (`y = 0`); ONLY the bottom boundary catching scrolling
 * content glows and shows a crisp liquid/frosted bottom bevel line.
 */
fun Modifier.headerBottomEdgeIllumination(
    glowColor: Color = Color(0xFF9096A4),
    glowAlpha: Float,
    glowHeight: Dp,
    rimBrush: Brush,
    rimWidth: Dp
): Modifier = drawBehind {
    val w = size.width
    val h = size.height
    if (w < 2f || h < 2f) return@drawBehind
    val glowH = glowHeight.toPx().coerceAtMost(h * 0.55f).coerceAtLeast(1f)
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                glowColor.copy(alpha = glowAlpha * 0.40f),
                glowColor.copy(alpha = glowAlpha)
            ),
            startY = (h - glowH).coerceAtLeast(0f),
            endY = h
        ),
        topLeft = Offset(0f, (h - glowH).coerceAtLeast(0f)),
        size = Size(w, glowH)
    )
    val strokeW = rimWidth.toPx()
    val lineY = (h - strokeW * 0.5f).coerceAtLeast(0f)
    drawLine(
        brush = rimBrush,
        start = Offset(0f, lineY),
        end = Offset(w, lineY),
        strokeWidth = strokeW
    )
}

/**
 * GPU-composited button icon micro-motion while [pressProgress] is active (`0f..1f`),
 * signaling selection without triggering text/layout re-measurement.
 */
fun Modifier.liquidButtonIconMotion(
    pressProgress: Float,
    nudgeX: Dp = 0.dp,
    nudgeY: Dp = 0.dp,
    rotationDeg: Float = 0f,
    scaleBoost: Float = 0.16f,
    reduceMotion: Boolean = false
): Modifier = graphicsLayer {
    if (reduceMotion) return@graphicsLayer
    val p = pressProgress.coerceIn(0f, 1f)
    if (p > 0.001f) {
        val s = 1f + scaleBoost * p
        scaleX = s
        scaleY = s
        translationX = nudgeX.toPx() * p
        translationY = nudgeY.toPx() * p
        rotationZ = rotationDeg * p
    }
}

/**
 * GPU-composited button title micro-motion while [pressProgress] is active (`0f..1f`),
 * keeping typography sharp and jitter-free without re-measuring text.
 */
fun Modifier.liquidButtonLabelMotion(
    pressProgress: Float,
    nudgeX: Dp = 1.5.dp,
    scaleBoost: Float = 0.03f,
    reduceMotion: Boolean = false
): Modifier = graphicsLayer {
    if (reduceMotion) return@graphicsLayer
    val p = pressProgress.coerceIn(0f, 1f)
    if (p > 0.001f) {
        val s = 1f + scaleBoost * p
        scaleX = s
        scaleY = s
        translationX = nudgeX.toPx() * p
    }
}
