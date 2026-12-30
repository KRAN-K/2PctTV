package com.euthopiar.ui.components

import androidx.compose.ui.input.key.onKeyEvent
import com.euthopiar.ui.theme.rememberWindowDimensions
import com.euthopiar.ui.theme.Accent
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.foundation.onFocusedBoundsChanged
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.focusGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.zIndex
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.modifier.modifierLocalConsumer
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.modifier.modifierLocalProvider
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.dp
import com.euthopiar.ui.theme.EuthopiarMotionTokens
import com.euthopiar.ui.theme.LocalReduceMotion
import com.euthopiar.ui.theme.ShapeS
import com.euthopiar.ui.theme.TextPrimary
import kotlinx.coroutines.launch

/** True below a [tvFocusable], which already draws the highlight for the click target it wraps. */
private val ModifierLocalFocusRingDrawn = modifierLocalOf { false }

/**
 * Highlights a button or card while a remote or keyboard is on it. Put it BEFORE the click modifier:
 * it watches that modifier's focus and adds no focus target of its own, because a second one would
 * cost an extra press to get past and hide the highlight.
 */
fun Modifier.tvFocusable(
    shape: Shape = ShapeS,
    focusedScale: Float = 1.07f,
    focusedBorderColor: Color = TextPrimary
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val reduceMotion = LocalReduceMotion.current

    val scale by animateFloatAsState(
        targetValue = if (isFocused && !reduceMotion) focusedScale else 1f,
        animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringSnappy,
        label = "tvFocusScale"
    )

    this
        .remembersFocus()
        .modifierLocalProvider(ModifierLocalFocusRingDrawn) { true }
        .zIndex(if (isFocused) 1f else 0f)
        .onFocusChanged { isFocused = it.isFocused }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .then(if (isFocused) Modifier.focusRing(focusedBorderColor, shape) else Modifier)
}

/** The highlight for press modifiers used without [tvFocusable]. */
internal fun Modifier.defaultFocusRing(interactionSource: InteractionSource): Modifier = composed {
    val focused by interactionSource.collectIsFocusedAsState()
    var alreadyDrawn by remember { mutableStateOf(false) }
    this
        .remembersFocus()
        .modifierLocalConsumer { alreadyDrawn = ModifierLocalFocusRingDrawn.current }
        .modifierLocalProvider(ModifierLocalFocusRingDrawn) { false }
        .then(if (focused && !alreadyDrawn) Modifier.focusRing(TextPrimary, ButtonShape) else Modifier)
}

/** Buttons are pills here; anything taller is a card or a row. */
private val ButtonShape = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(ringBounds(size, density, pill = true))
}

private fun ringBounds(size: Size, density: Density, pill: Boolean): RoundRect = with(density) {
    val iconButton = size.maxDimension <= 72.dp.toPx() && size.maxDimension < size.minDimension * 1.3f
    val half = size.minDimension / 2
    val corner = if (iconButton || pill && size.height <= 56.dp.toPx()) half else minOf(12.dp.toPx(), half)
    RoundRect(0f, 0f, size.width, size.height, corner, corner)
}

/** Drawn over the content. */
private fun Modifier.focusRing(color: Color, shape: Shape): Modifier = drawWithContent {
    drawContent()
    drawRect(Color.White.copy(alpha = 0.1f))
    drawFocusRing(shape.createOutline(size, layoutDirection, this), color)
}

private fun DrawScope.drawFocusRing(outline: Outline, color: Color) {
    val path = Path().apply { addOutline(outline) }
    clipPath(path) {
        // Half of each stroke falls outside the clip. White shows on dark pages, red on white buttons.
        drawPath(path, Accent, style = Stroke(13.dp.toPx()))
        drawPath(path, color, style = Stroke(7.dp.toPx()))
    }
}

/**
 * Focus and press feedback for click targets without [tvFocusable] or [defaultFocusRing] around them.
 * Theme-wide default for plain `clickable`; pass it instead of `indication = null`, which shows nothing at all.
 */
internal object TvFocusIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource)
    override fun hashCode() = -1
    override fun equals(other: Any?) = other === this

    private class Node(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
        private var focused = false
        private var pressed = false

        override fun onAttach() {
            coroutineScope.launch {
                source.interactions.collect {
                    when (it) {
                        is FocusInteraction.Focus -> { focused = true; RemoteFocus.showsItself(source, true) }
                        is FocusInteraction.Unfocus -> { focused = false; RemoteFocus.showsItself(source, false) }
                        is PressInteraction.Press -> pressed = true
                        is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
                    }
                    invalidateDraw()
                }
            }
        }

        override fun onDetach() {
            focused = false; pressed = false
            RemoteFocus.showsItself(source, false)
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            if (!focused && !pressed) return
            val outline = Outline.Rounded(ringBounds(size, this, pill = false))
            drawOutline(outline, Color.White.copy(alpha = if (pressed) 0.16f else 0.1f))
            if (focused) drawFocusRing(outline, TextPrimary)
        }
    }
}

/** For scrims and tap-absorbing backgrounds: touch still works, but the remote never stops on them. */
internal fun Modifier.touchOnly(): Modifier = semantics { this[TouchOnly] = Unit }.focusProperties { canFocus = false }

/** Marks what [moveRemote] may not leave while it is open. */
internal val TvPopupScope = SemanticsPropertyKey<Unit>("TvPopupScope")
internal val TouchOnly = SemanticsPropertyKey<Unit>("TouchOnly")

/** What the remote is on, and which pop-ups are over the page. Main thread only. */
internal object RemoteFocus {
    private val popups = mutableStateListOf<Any>()
    var lastFocused: FocusRequester? = null
        private set
    /** OK is still held from a long press. Its release must not press whatever that opened. */
    private var ignoreUntilRelease = false

    /** Items drawing their own highlight, so [tvHighlight] leaves them alone. */
    private val selfHighlighted = mutableStateListOf<Any>()
    val needsHighlight: Boolean get() = selfHighlighted.isEmpty()
    fun showsItself(item: Any, focused: Boolean) {
        if (!focused) selfHighlighted -= item else if (item !in selfHighlighted) selfHighlighted += item
    }

    val popupOpen: Boolean get() = popups.isNotEmpty()
    fun isTop(popup: Any) = popups.lastOrNull() === popup
    fun opened(popup: Any) { popups += popup }
    fun closed(popup: Any) { popups -= popup }
    fun focused(item: FocusRequester) { lastFocused = item }
    fun longPressed() { ignoreUntilRelease = true }

    fun ignores(event: KeyEvent): Boolean {
        if (!ignoreUntilRelease || event.key !in OK_KEYS) return false
        val newPress = event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0
        if (newPress || event.type == KeyEventType.KeyUp) ignoreUntilRelease = false
        return !newPress
    }
}

internal val OK_KEYS = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

/** Lets pop-ups return the remote to this item. Put it before the click modifier. */
private fun Modifier.remembersFocus(): Modifier = composed {
    val requester = remember { FocusRequester() }
    DisposableEffect(requester) { onDispose { RemoteFocus.showsItself(requester, false) } }
    focusRequester(requester).onFocusChanged {
        RemoteFocus.showsItself(requester, it.isFocused)
        if (it.isFocused) RemoteFocus.focused(requester)
    }
}

/**
 * For the outermost box of a menu, sheet or dialog: moves the remote into it, keeps it there while it
 * is open, and puts it back on the item that opened it. Does nothing while the screen is being touched.
 */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.tvPopup(): Modifier = composed {
    val token = remember { Any() }
    val requester = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    val view = LocalView.current
    var hasFocus by remember { mutableStateOf(false) }

    DisposableEffect(token) {
        val opener = RemoteFocus.lastFocused
        RemoteFocus.opened(token)
        onDispose {
            RemoteFocus.closed(token)
            // After this pop-up has left the screen, or its own focus trap would refuse.
            if (inputMode.inputMode == InputMode.Keyboard) view.post { runCatching { opener?.requestFocus() } }
        }
    }
    LaunchedEffect(hasFocus) {
        // Contents may load late, and the focused button may disappear.
        while (!hasFocus) {
            if (inputMode.inputMode == InputMode.Keyboard && RemoteFocus.isTop(token)) runCatching { requester.requestFocus() }
            delay(100)
        }
    }

    this
        .tvHighlight()
        .semantics { this[TvPopupScope] = Unit }
        .onPreviewKeyEvent(RemoteFocus::ignores)
        .onFocusChanged { hasFocus = it.hasFocus }
        .focusRequester(requester)
        .focusProperties {
            exit = {
                if (inputMode.inputMode == InputMode.Keyboard && RemoteFocus.isTop(token)) FocusRequester.Cancel else FocusRequester.Default
            }
        }
        .focusGroup()
}

/** Makes holding OK work like holding a finger, which `combinedClickable` only does for touch. Put it before that modifier. */
internal fun Modifier.remoteLongPress(enabled: Boolean, onClick: () -> Unit, onLongClick: () -> Unit): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    var down by remember { mutableStateOf(false) }
    this
        .onFocusChanged { focused = it.isFocused; if (!focused) down = false }
        .onPreviewKeyEvent { event ->
            if (!enabled || !focused || event.key !in OK_KEYS) return@onPreviewKeyEvent false
            if (RemoteFocus.ignores(event)) return@onPreviewKeyEvent true
            when (event.type) {
                KeyEventType.KeyDown ->
                    if (event.nativeKeyEvent.repeatCount == 0) down = true
                    else if (down) { down = false; RemoteFocus.longPressed(); onLongClick() }
                KeyEventType.KeyUp -> if (down) { down = false; onClick() }
            }
            true
        }
}

/**
 * For the outermost box of a window. Highlights whatever the remote is on that has no highlight of its own,
 * such as Material buttons, tabs, switches and text fields. On TV it also moves the remote (see [moveRemote]),
 * including out of a text field: the field would otherwise keep every arrow press for its cursor. An open on-screen keyboard still gets them first.
 */
internal fun Modifier.tvHighlight(): Modifier = composed {
    var window by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var ring by remember { mutableStateOf<Rect?>(null) }
    val inputMode = LocalInputModeManager.current
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    val isTV = rememberWindowDimensions().isTV

    fun arrow(event: KeyEvent) = if (!isTV || event.type != KeyEventType.KeyDown) null else when (event.key) {
        Key.DirectionUp -> FocusDirection.Up
        Key.DirectionDown -> FocusDirection.Down
        Key.DirectionLeft -> FocusDirection.Left
        Key.DirectionRight -> FocusDirection.Right
        else -> null
    }

    this
        .onPreviewKeyEvent { event ->
            val direction = arrow(event)
            direction != null && view.onCheckIsTextEditor() && moveRemote(view, focusManager, direction)
        }
        .onKeyEvent { event ->
            val direction = arrow(event) ?: return@onKeyEvent false
            moveRemote(view, focusManager, direction)
            true // Or Compose would go on with its own search.
        }
        .onGloballyPositioned { window = it }
        .onFocusedBoundsChanged { item ->
            val host = window
            ring = if (item == null || host == null || !item.isAttached || !host.isAttached) null
            else host.localBoundingBoxOf(item, clipBounds = true).takeUnless { it.isEmpty || it.height > host.size.height * 0.8f }
        }
        .drawWithContent {
            drawContent()
            val at = ring?.takeIf { inputMode.inputMode == InputMode.Keyboard && RemoteFocus.needsHighlight }?.inflate(5.dp.toPx())
            if (at != null) translate(at.left, at.top) {
                drawFocusRing(Outline.Rounded(ringBounds(at.size, this, pill = true)), TextPrimary)
            }
        }
}
