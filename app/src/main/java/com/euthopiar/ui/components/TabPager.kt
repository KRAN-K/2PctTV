package com.euthopiar.ui.components

import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import com.euthopiar.ui.theme.rememberWindowDimensions

/** Marks a set of tabs, so [moveRemote] stays on the one that is open. */
internal val TabPages = SemanticsPropertyKey<Unit>("TabPages")

/**
 * A [HorizontalPager] for tabs. On TV a selected text box tries to slide its cursor a third of the way in, and
 * hands on whatever it could not slide, which would swipe to another tab. So tabs only swipe off TV.
 */
@Composable
fun TabPager(state: PagerState, modifier: Modifier = Modifier, page: @Composable (Int) -> Unit) {
    HorizontalPager(
        state = state,
        modifier = modifier.semantics { this[TabPages] = Unit },
        userScrollEnabled = !rememberWindowDimensions().isTV,
    ) { page(it) }
}
