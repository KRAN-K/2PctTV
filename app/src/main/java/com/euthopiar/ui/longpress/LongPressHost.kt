package com.euthopiar.ui.longpress

import com.euthopiar.ui.components.tvPopup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import com.euthopiar.ui.navigation.LocalNavbarVisible

/**
 * Unified entry point for long-press content card sheets.
 * Renders the chosen [style] cleanly while content callers interact with a single interface.
 */
@Composable
fun LongPressHost(
    item: SheetItem,
    style: LongPressSheetStyle,
    actions: SheetActions,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val navbarVisible = LocalNavbarVisible.current
    DisposableEffect(Unit) {
        navbarVisible.value = false
        onDispose {
            navbarVisible.value = true
        }
    }

    // Without this the remote stays on the page behind the sheet.
    val sheet = modifier.tvPopup()
    when (style) {
        LongPressSheetStyle.HERO_PEEK -> {
            HeroPeekSheet(
                item = item,
                actions = actions,
                onDismiss = onDismiss,
                modifier = sheet
            )
        }
        LongPressSheetStyle.GLASS_MENU -> {
            GlassMenuSheet(
                item = item,
                actions = actions,
                onDismiss = onDismiss,
                modifier = sheet
            )
        }
        LongPressSheetStyle.TINTED_RESUME -> {
            TintedResumeSheet(
                item = item,
                actions = actions,
                onDismiss = onDismiss,
                modifier = sheet
            )
        }
        LongPressSheetStyle.TRAILER_CARD -> {
            TrailerCardSheet(
                item = item,
                actions = actions,
                onDismiss = onDismiss,
                modifier = sheet
            )
        }
        LongPressSheetStyle.PILL_ACTIONS -> {
            PillActionsSheet(
                item = item,
                actions = actions,
                onDismiss = onDismiss,
                modifier = sheet
            )
        }
        LongPressSheetStyle.REACTION_LIST -> {
            ReactionListSheet(
                item = item,
                actions = actions,
                onDismiss = onDismiss,
                modifier = sheet
            )
        }
    }
}
