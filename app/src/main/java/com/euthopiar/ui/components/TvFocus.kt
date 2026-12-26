package com.euthopiar.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.zIndex
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
    focusedScale: Float = 1.05f,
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
        .modifierLocalConsumer { alreadyDrawn = ModifierLocalFocusRingDrawn.current }
        .modifierLocalProvider(ModifierLocalFocusRingDrawn) { false }
        .then(if (focused && !alreadyDrawn) Modifier.focusRing(TextPrimary, RoundedCornerShape(12.dp)) else Modifier)
}

/** White with a dark inner edge, so it also shows on white buttons and bright artwork. */
private fun Modifier.focusRing(color: Color, shape: Shape): Modifier =
    border(3.dp, color, shape).border(5.dp, Color.Black.copy(alpha = 0.7f), shape)

/** Focus and press feedback on TV for plain `clickable` items, which otherwise show almost nothing. */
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
                        is FocusInteraction.Focus -> focused = true
                        is FocusInteraction.Unfocus -> focused = false
                        is PressInteraction.Press -> pressed = true
                        is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
                    }
                    invalidateDraw()
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            val corner = CornerRadius(12.dp.toPx())
            if (pressed) drawRoundRect(Color.White.copy(alpha = 0.16f), cornerRadius = corner)
            if (focused) {
                val width = 3.dp.toPx()
                drawRoundRect(
                    TextPrimary, Offset(width / 2, width / 2), Size(size.width - width, size.height - width),
                    corner, Stroke(width)
                )
            }
        }
    }
}
