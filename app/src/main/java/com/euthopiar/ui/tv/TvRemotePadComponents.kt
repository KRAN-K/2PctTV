package com.euthopiar.ui.tv

import com.euthopiar.ui.components.touchOnly
import com.euthopiar.ui.components.TvFocusIndication
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.euthopiar.data.preferences.GlassStyle
import com.euthopiar.data.tv.TvPairUriData
import com.euthopiar.data.tv.TvPairUriParser
import com.euthopiar.data.tv.TvRemoteMode
import com.euthopiar.ui.icons.LucideIcons
import com.euthopiar.ui.theme.AppFontFamily
import com.euthopiar.ui.theme.Dimens
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.EuthopiarGlassTokens
import com.euthopiar.ui.theme.EuthopiarMotionTokens
import com.euthopiar.ui.theme.LocalAmoledMode
import com.euthopiar.ui.theme.LocalGlassStyle
import com.euthopiar.ui.theme.LocalReduceMotion
import com.euthopiar.ui.theme.Motion
import com.euthopiar.ui.theme.appleFrostedEdgeIllumination
import com.euthopiar.ui.theme.liquidGlassButtonEdgeOverlay
import com.euthopiar.ui.theme.pressable
import com.euthopiar.ui.theme.tabularNumbers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

enum class DPadZone(val command: String) {
    UP("dpad_up"),
    DOWN("dpad_down"),
    LEFT("dpad_left"),
    RIGHT("dpad_right"),
    CENTER("dpad_center")
}

internal fun resolveDPadZone(
    dx: Float,
    dy: Float,
    centerRadiusPx: Float,
    outerRadiusPx: Float
): DPadZone? {
    val distance = hypot(dx, dy)
    if (distance > outerRadiusPx) return null
    if (distance <= centerRadiusPx) return DPadZone.CENTER

    val angleDeg = atan2(dy.toDouble(), dx.toDouble()) * (180.0 / PI)
    return when {
        angleDeg >= -45.0 && angleDeg < 45.0 -> DPadZone.RIGHT
        angleDeg >= 45.0 && angleDeg < 135.0 -> DPadZone.DOWN
        angleDeg >= -135.0 && angleDeg < -45.0 -> DPadZone.UP
        else -> DPadZone.LEFT
    }
}

@Composable
fun SculptedCircularDPad(
    onDirection: (String) -> Unit,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current
    val isAmoled = LocalAmoledMode.current
    val isLiquidGlass = LocalGlassStyle.current == GlassStyle.LIQUID
    val coroutineScope = rememberCoroutineScope()

    val outerDiameter = 236.dp
    val centerDiameter = 86.dp
    val density = LocalDensity.current
    val centerRadiusPx = with(density) { (centerDiameter / 2).toPx() }
    val outerRadiusPx = with(density) { (outerDiameter / 2).toPx() }

    var activeZone by remember { mutableStateOf<DPadZone?>(null) }

    val ringScale by animateFloatAsState(
        targetValue = if (activeZone != null && activeZone != DPadZone.CENTER && !reduceMotion) 0.975f else 1f,
        animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringPress,
        label = "dpadRingScale"
    )
    val okScale by animateFloatAsState(
        targetValue = if (activeZone == DPadZone.CENTER && !reduceMotion) 0.93f else 1f,
        animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringPress,
        label = "dpadOkScale"
    )

    val ringFill = if (isLiquidGlass) Color.White.copy(alpha = 0.08f) else EuthopiarColors.SurfaceSubtle
    val edgeMod = if (isLiquidGlass) {
        Modifier.liquidGlassButtonEdgeOverlay(shape = CircleShape, isAmoled = isAmoled)
    } else {
        Modifier.appleFrostedEdgeIllumination(
            shape = CircleShape,
            isAmoled = isAmoled,
            borderWidth = EuthopiarGlassTokens.HairlineWidth,
            borderColorOverride = EuthopiarGlassTokens.HairlineBorder,
            showBodySheen = true,
            showInnerTopGlow = true
        )
    }

    Box(
        modifier = modifier
            .size(outerDiameter)
            .graphicsLayer {
                scaleX = ringScale
                scaleY = ringScale
            }
            .clip(CircleShape)
            .background(ringFill, CircleShape)
            .then(edgeMod)
            .pointerInput(centerRadiusPx, outerRadiusPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val zone = resolveDPadZone(
                        dx = down.position.x - cx,
                        dy = down.position.y - cy,
                        centerRadiusPx = centerRadiusPx,
                        outerRadiusPx = outerRadiusPx
                    ) ?: return@awaitEachGesture

                    down.consume()
                    activeZone = zone
                    try {
                        haptic.performHapticFeedback(
                            if (zone == DPadZone.CENTER) HapticFeedbackType.LongPress
                            else HapticFeedbackType.TextHandleMove
                        )
                    } catch (_: Exception) {}

                    if (zone == DPadZone.CENTER) {
                        onSelect()
                    } else {
                        onDirection(zone.command)
                    }

                    val repeatJob = if (zone != DPadZone.CENTER) {
                        coroutineScope.launch {
                            delay(360L)
                            while (isActive) {
                                onDirection(zone.command)
                                try {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                } catch (_: Exception) {}
                                delay(130L)
                            }
                        }
                    } else null

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pointer = event.changes.firstOrNull { it.id == down.id }
                            if (pointer == null || !pointer.pressed) break
                            pointer.consume()
                        }
                    } finally {
                        repeatJob?.cancel()
                        activeZone = null
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Illuminated active quadrant wedge
        Canvas(modifier = Modifier.fillMaxSize()) {
            val z = activeZone
            if (z != null && z != DPadZone.CENTER) {
                val startAngle = when (z) {
                    DPadZone.RIGHT -> -45f
                    DPadZone.DOWN -> 45f
                    DPadZone.LEFT -> 135f
                    DPadZone.UP -> -135f
                    DPadZone.CENTER -> 0f
                }
                drawArc(
                    color = Color.White.copy(alpha = 0.14f),
                    startAngle = startAngle,
                    sweepAngle = 90f,
                    useCenter = true,
                    topLeft = Offset.Zero,
                    size = Size(size.width, size.height)
                )
            }
        }

        // Directional Chevrons at N / S / E / W
        Icon(
            imageVector = Icons.Outlined.KeyboardArrowUp,
            contentDescription = "Up",
            tint = if (activeZone == DPadZone.UP) Color.White else EuthopiarColors.TextWhite88,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 20.dp)
                .size(28.dp)
        )
        Icon(
            imageVector = Icons.Outlined.KeyboardArrowDown,
            contentDescription = "Down",
            tint = if (activeZone == DPadZone.DOWN) Color.White else EuthopiarColors.TextWhite88,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 20.dp)
                .size(28.dp)
        )
        Icon(
            imageVector = Icons.Outlined.KeyboardArrowLeft,
            contentDescription = "Left",
            tint = if (activeZone == DPadZone.LEFT) Color.White else EuthopiarColors.TextWhite88,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 20.dp)
                .size(28.dp)
        )
        Icon(
            imageVector = Icons.Outlined.KeyboardArrowRight,
            contentDescription = "Right",
            tint = if (activeZone == DPadZone.RIGHT) Color.White else EuthopiarColors.TextWhite88,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 20.dp)
                .size(28.dp)
        )

        // Elevated White OK Core
        Box(
            modifier = Modifier
                .size(centerDiameter)
                .graphicsLayer {
                    scaleX = okScale
                    scaleY = okScale
                }
                .clip(CircleShape)
                .background(Color.White, CircleShape)
                .border(1.dp, Color.Black.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "OK",
                style = TextStyle(
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = EuthopiarColors.TextDark
                )
            )
        }
    }
}

@Composable
fun GestureTrackpadSurface(
    onDirection: (String) -> Unit,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val isAmoled = LocalAmoledMode.current
    val isLiquidGlass = LocalGlassStyle.current == GlassStyle.LIQUID
    val density = LocalDensity.current
    val stepPx = with(density) { 44.dp.toPx() }

    var lastPulseDirection by remember { mutableStateOf<DPadZone?>(null) }
    val shape = RoundedCornerShape(28.dp)
    val fill = if (isLiquidGlass) Color.White.copy(alpha = 0.08f) else EuthopiarColors.SurfaceSubtle
    val edgeMod = if (isLiquidGlass) {
        Modifier.liquidGlassButtonEdgeOverlay(shape = shape, isAmoled = isAmoled)
    } else {
        Modifier.appleFrostedEdgeIllumination(
            shape = shape,
            isAmoled = isAmoled,
            borderWidth = EuthopiarGlassTokens.HairlineWidth,
            borderColorOverride = EuthopiarGlassTokens.HairlineBorder,
            showBodySheen = true,
            showInnerTopGlow = true
        )
    }

    LaunchedEffect(lastPulseDirection) {
        if (lastPulseDirection != null) {
            delay(180L)
            lastPulseDirection = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(228.dp)
            .clip(shape)
            .background(fill, shape)
            .then(edgeMod)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        lastPulseDirection = DPadZone.CENTER
                        try { haptic.performHapticFeedback(HapticFeedbackType.LongPress) } catch (_: Exception) {}
                        onSelect()
                    }
                )
            }
            .pointerInput(stepPx) {
                var accX = 0f
                var accY = 0f
                detectDragGestures(
                    onDragStart = {
                        accX = 0f
                        accY = 0f
                    },
                    onDragEnd = {
                        accX = 0f
                        accY = 0f
                    },
                    onDragCancel = {
                        accX = 0f
                        accY = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        accX += dragAmount.x
                        accY += dragAmount.y
                        while (abs(accX) >= stepPx || abs(accY) >= stepPx) {
                            if (abs(accX) >= abs(accY)) {
                                if (accX > 0f) {
                                    accX -= stepPx
                                    lastPulseDirection = DPadZone.RIGHT
                                    onDirection(DPadZone.RIGHT.command)
                                } else {
                                    accX += stepPx
                                    lastPulseDirection = DPadZone.LEFT
                                    onDirection(DPadZone.LEFT.command)
                                }
                                accY *= 0.35f
                            } else {
                                if (accY > 0f) {
                                    accY -= stepPx
                                    lastPulseDirection = DPadZone.DOWN
                                    onDirection(DPadZone.DOWN.command)
                                } else {
                                    accY += stepPx
                                    lastPulseDirection = DPadZone.UP
                                    onDirection(DPadZone.UP.command)
                                }
                                accX *= 0.35f
                            }
                            try { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } catch (_: Exception) {}
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Minimal directional affordance micro-dots
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 14.dp)
                .size(if (lastPulseDirection == DPadZone.UP) 6.dp else 4.dp)
                .clip(CircleShape)
                .background(if (lastPulseDirection == DPadZone.UP) Color.White else EuthopiarColors.TextWhite42)
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
                .size(if (lastPulseDirection == DPadZone.DOWN) 6.dp else 4.dp)
                .clip(CircleShape)
                .background(if (lastPulseDirection == DPadZone.DOWN) Color.White else EuthopiarColors.TextWhite42)
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 16.dp)
                .size(if (lastPulseDirection == DPadZone.LEFT) 6.dp else 4.dp)
                .clip(CircleShape)
                .background(if (lastPulseDirection == DPadZone.LEFT) Color.White else EuthopiarColors.TextWhite42)
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp)
                .size(if (lastPulseDirection == DPadZone.RIGHT) 6.dp else 4.dp)
                .clip(CircleShape)
                .background(if (lastPulseDirection == DPadZone.RIGHT) Color.White else EuthopiarColors.TextWhite42)
        )
        Box(
            modifier = Modifier
                .size(if (lastPulseDirection == DPadZone.CENTER) 12.dp else 7.dp)
                .clip(CircleShape)
                .background(
                    if (lastPulseDirection == DPadZone.CENTER) Color.White else Color.White.copy(alpha = 0.22f)
                )
        )
    }
}

@Composable
fun TvRemoteModeToggle(
    mode: TvRemoteMode,
    onModeSelected: (TvRemoteMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val options = listOf(TvRemoteMode.DPAD to "D-Pad", TvRemoteMode.TOUCHPAD to "Touchpad")

    Row(
        modifier = modifier
            .height(38.dp)
            .clip(CircleShape)
            .background(EuthopiarColors.SurfaceSubtle)
            .border(EuthopiarGlassTokens.HairlineWidth, EuthopiarGlassTokens.HairlineBorder, CircleShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { (itemMode, label) ->
            val selected = mode == itemMode
            val bg by animateColorAsState(
                targetValue = if (selected) Color.White else Color.Transparent,
                animationSpec = if (reduceMotion) snap() else tween(Motion.DurationEnter, easing = Motion.EaseOutQuint),
                label = "remoteModeBg"
            )
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(bg, CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = TvFocusIndication,
                        role = Role.Tab,
                        onClick = { onModeSelected(itemMode) }
                    )
                    .padding(horizontal = Dimens.spacing16),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = TextStyle(
                        fontFamily = AppFontFamily,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 12.5.sp,
                        color = if (selected) EuthopiarColors.TextDark else EuthopiarColors.TextWhite72
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun TvVolumeRockerBar(
    onCommand: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isAmoled = LocalAmoledMode.current
    val isLiquidGlass = LocalGlassStyle.current == GlassStyle.LIQUID
    val fill = if (isLiquidGlass) Color.White.copy(alpha = 0.08f) else EuthopiarColors.SurfaceSubtle
    val edgeMod = if (isLiquidGlass) {
        Modifier.liquidGlassButtonEdgeOverlay(shape = CircleShape, isAmoled = isAmoled)
    } else {
        Modifier.appleFrostedEdgeIllumination(
            shape = CircleShape,
            isAmoled = isAmoled,
            borderWidth = EuthopiarGlassTokens.HairlineWidth,
            borderColorOverride = EuthopiarGlassTokens.HairlineBorder,
            showBodySheen = true,
            showInnerTopGlow = true
        )
    }

    Row(
        modifier = modifier
            .height(52.dp)
            .clip(CircleShape)
            .background(fill, CircleShape)
            .then(edgeMod),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RepeatableVolumeSegment(
            icon = LucideIcons.VolumeDown,
            label = "Vol -",
            contentDescription = "Volume Down",
            repeatable = true,
            onTrigger = { onCommand("volume_down") },
            modifier = Modifier.weight(1f).fillMaxHeight()
        )
        Box(
            modifier = Modifier
                .width(EuthopiarGlassTokens.HairlineWidth)
                .height(22.dp)
                .background(EuthopiarGlassTokens.HairlineDivider)
        )
        RepeatableVolumeSegment(
            icon = LucideIcons.VolumeMute,
            label = "Mute",
            contentDescription = "Mute TV",
            repeatable = false,
            onTrigger = { onCommand("volume_mute") },
            modifier = Modifier.weight(0.9f).fillMaxHeight()
        )
        Box(
            modifier = Modifier
                .width(EuthopiarGlassTokens.HairlineWidth)
                .height(22.dp)
                .background(EuthopiarGlassTokens.HairlineDivider)
        )
        RepeatableVolumeSegment(
            icon = LucideIcons.VolumeUp,
            label = "Vol +",
            contentDescription = "Volume Up",
            repeatable = true,
            onTrigger = { onCommand("volume_up") },
            modifier = Modifier.weight(1f).fillMaxHeight()
        )
    }
}

@Composable
private fun RepeatableVolumeSegment(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentDescription: String,
    repeatable: Boolean,
    onTrigger: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .background(if (pressed) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .pointerInput(repeatable) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    try { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } catch (_: Exception) {}
                    onTrigger()
                    val job = if (repeatable) {
                        coroutineScope.launch {
                            delay(320L)
                            while (isActive) {
                                onTrigger()
                                try { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } catch (_: Exception) {}
                                delay(140L)
                            }
                        }
                    } else null
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val p = event.changes.firstOrNull { it.id == down.id }
                            if (p == null || !p.pressed) break
                            p.consume()
                        }
                    } finally {
                        job?.cancel()
                        pressed = false
                    }
                }
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(Dimens.iconS)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = TextStyle(
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.5.sp,
                color = EuthopiarColors.TextWhite88
            ),
            maxLines = 1
        )
    }
}

@Composable
fun TvPinOtpInput(
    pin: String,
    onPinChange: (String) -> Unit,
    onComplete: (String) -> Unit,
    onQrUriPasted: (TvPairUriData) -> Unit,
    autoFocus: Boolean = true,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            delay(120L)
            runCatching { focusRequester.requestFocus() }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .touchOnly()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { runCatching { focusRequester.requestFocus() } }
            )
    ) {
        // Hidden input field captures keyboard + paste cleanly
        BasicTextField(
            value = pin,
            onValueChange = { raw ->
                val uriParsed = TvPairUriParser.parse(raw)
                if (uriParsed != null) {
                    onQrUriPasted(uriParsed)
                    return@BasicTextField
                }
                val digits = raw.filter { it.isDigit() }.take(6)
                onPinChange(digits)
                if (digits.length == 6 && digits != pin) {
                    onComplete(digits)
                }
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    if (pin.length == 6) onComplete(pin)
                }
            ),
            cursorBrush = SolidColor(Color.Transparent),
            modifier = Modifier
                .size(1.dp)
                .alpha(0f)
                .focusRequester(focusRequester)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Dimens.spacing8, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (index in 0 until 6) {
                if (index == 3) {
                    Spacer(modifier = Modifier.width(Dimens.spacing4))
                }
                val ch = pin.getOrNull(index)?.toString().orEmpty()
                val isCurrent = index == pin.length.coerceAtMost(5)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (ch.isNotEmpty()) Color.White.copy(alpha = 0.11f) else EuthopiarColors.SurfaceSubtle)
                        .border(
                            width = if (isCurrent) Dimens.StrokeWidth else EuthopiarGlassTokens.HairlineWidth,
                            color = if (isCurrent) EuthopiarColors.HairlineBorderActive else EuthopiarGlassTokens.HairlineBorder,
                            shape = RoundedCornerShape(12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = ch.ifEmpty { "·" },
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 20.sp,
                            color = if (ch.isNotEmpty()) Color.White else EuthopiarColors.TextWhite38
                        ).tabularNumbers()
                    )
                }
            }
        }
    }
}
