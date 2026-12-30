package com.euthopiar.ui.components

import android.view.View
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import kotlin.math.abs

/**
 * Moves the remote one step. Compose's own search prefers whatever is straight ahead, so Down skips a switch
 * at the far end of the next row, and Left or Right leaps to some distant row when this one has no more.
 * Here Up and Down never skip a row, and Left and Right never leave it. Where a page has columns that scroll
 * on their own, Up and Down stay in one, and Left and Right cross over.
 *
 * Returns false when there is nothing that way.
 */
internal fun moveRemote(view: View, focusManager: FocusManager, direction: FocusDirection): Boolean {
    val root = (view as? RootForTest)?.semanticsOwner?.unmergedRootSemanticsNode ?: return focusManager.moveFocus(direction)
    val focused = root.lastFocused() ?: return focusManager.moveFocus(direction)
    val above = generateSequence(focused.parent) { it.parent }.toList()
    val from = focused.bounds()
    val scope = above.firstOrNull { TvPopupScope in it.config } ?: root
    val inside = above.mapTo(mutableSetOf()) { it.id }.apply { add(focused.id) }
    val others = mutableListOf<SemanticsNode>()
    scope.collectStops(inside, others)

    val vertical = direction == FocusDirection.Up || direction == FocusDirection.Down
    val forward = direction == FocusDirection.Down || direction == FocusDirection.Right
    val target = if (vertical) {
        val beside = scope.columnsBeside(focused)
        nextRow(from, others.filter { other -> beside.none { other.isIn(it) } }, forward)
    } else {
        // Episodes and the like are buttons with more buttons on them: Right goes in, Left comes back out.
        (if (forward) focused.stopsOnIt().minByOrNull { it.bounds().left } else null)
            ?: alongRow(from, others, forward)
            ?: (if (!forward) above.takeWhile { it != scope }.firstOrNull { it.isStop() && SemanticsActions.OnClick in it.config } else null)
            ?: scope.columnsBeside(focused).filter { if (forward) it.bounds().left >= from.right - 2 else it.bounds().right <= from.left + 2 }
                .flatMap { column -> others.filter { it.isIn(column) } }
                .minByOrNull { abs(it.bounds().center.y - from.center.y) }
    }
    if (target?.config?.getOrNull(SemanticsActions.RequestFocus)?.action?.invoke() == true) return true

    // Lists only build what is on screen, so there may be more just past the edge.
    // But Right at the end of a row must not swipe a set of tabs along.
    val list = above.firstOrNull {
        it.axis(vertical)?.canMove(forward) == true && TabPages !in it.config
    } ?: return false
    if (focusManager.moveFocus(direction)) return true
    if (!vertical) return false
    // Nothing more to select, but there is more to read.
    val step = list.size.height * if (forward) 0.4f else -0.4f
    return list.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, step) == true
}

private fun SemanticsNode.bounds() = Rect(positionInRoot, Size(size.width.toFloat(), size.height.toFloat()))

private fun SemanticsNode.lastFocused(): SemanticsNode? =
    children.asReversed().firstNotNullOfOrNull { it.lastFocused() } ?: takeIf { config.getOrNull(SemanticsProperties.Focused) == true }

private fun SemanticsNode.isStop() = SemanticsActions.RequestFocus in config && SemanticsProperties.Disabled !in config &&
    TouchOnly !in config && size.width > 0 && size.height > 0

private fun SemanticsNode.stopsOnIt() = mutableListOf<SemanticsNode>().also { collectStops(setOf(id), it) }
    .filter { it.bounds().width < size.width * 0.9f }

private fun SemanticsNode.isIn(other: SemanticsNode) = generateSequence(this) { it.parent }.any { it.id == other.id }

/** Other parts of the page that scroll up and down next to the one [item] is in. */
private fun SemanticsNode.columnsBeside(item: SemanticsNode): List<SemanticsNode> {
    val own = generateSequence(item) { it.parent }.firstOrNull { it.axis(vertical = true) != null }?.bounds() ?: return emptyList()
    fun SemanticsNode.columns(): List<SemanticsNode> =
        if (axis(vertical = true) != null && bounds().let { it.left >= own.right - 2 || it.right <= own.left + 2 }) listOf(this)
        else children.flatMap { it.columns() }
    return columns()
}

private fun SemanticsNode.collectStops(skip: Set<Int>, into: MutableList<SemanticsNode>) {
    val stop = isStop()
    if (stop && id !in skip) into += this
    // A background that ignores the remote still has buttons on it. A whole bar that does has none.
    if (TouchOnly in config && SemanticsActions.OnClick !in config) return
    // Tabs keep their neighbours ready just off screen. Those are not part of this page.
    val shown = if (TabPages in config) bounds() else null
    children.forEach { child ->
        val at = child.bounds()
        if (shown == null || at.center.x in shown.left..shown.right) child.collectStops(skip, into)
    }
}

private fun nextRow(from: Rect, others: List<SemanticsNode>, down: Boolean): SemanticsNode? {
    fun gap(to: Rect) = if (down) to.top - from.bottom else from.top - to.bottom
    val slack = minOf(from.height, 24f) / 2
    val ahead = others.map { it to it.bounds() }.filter { (_, to) ->
        gap(to) >= -slack && (if (down) to.bottom > from.bottom else to.top < from.top)
    }
    fun nearest(items: List<Pair<SemanticsNode, Rect>>): Pair<SemanticsNode, Rect>? {
        val row = items.minByOrNull { (_, to) -> gap(to) }?.second ?: return null
        // Things side by side seldom line up exactly, such as a text box and the button next to it.
        return items.filter { (_, to) -> to.center.y in row.top..row.bottom }.minByOrNull { (_, to) ->
            maxOf(to.left - from.right, from.left - to.right, 0f) * 100 + abs(to.center.x - from.center.x)
        }
    }
    val straight = nearest(ahead.filter { (_, to) -> to.left < from.right && to.right > from.left })
    // Something off to the side goes first only if its whole row comes before that.
    val limit = straight?.second ?: return nearest(ahead)?.first
    val between = ahead.filter { (_, to) -> if (down) to.bottom <= limit.top + slack else to.top >= limit.bottom - slack }
    return (nearest(between) ?: straight).first
}

private fun alongRow(from: Rect, others: List<SemanticsNode>, right: Boolean): SemanticsNode? =
    others.map { it to it.bounds() }.filter { (_, to) ->
        val shared = minOf(from.bottom, to.bottom) - maxOf(from.top, to.top)
        shared >= minOf(from.height, to.height) / 2 && (if (right) to.left >= from.right - 2 else to.right <= from.left + 2)
    }.minByOrNull { (_, to) -> if (right) to.left - from.right else from.left - to.right }?.first

private fun SemanticsNode.axis(vertical: Boolean): ScrollAxisRange? =
    config.getOrNull(if (vertical) SemanticsProperties.VerticalScrollAxisRange else SemanticsProperties.HorizontalScrollAxisRange)

private fun ScrollAxisRange.canMove(forward: Boolean) = if (forward) value() < maxValue() else value() > 0f
