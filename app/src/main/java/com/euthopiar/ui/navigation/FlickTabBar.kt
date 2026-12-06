package com.euthopiar.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.euthopiar.ui.components.tvFocusable
import com.euthopiar.ui.theme.Accent
import com.euthopiar.ui.theme.AppTypography
import com.euthopiar.ui.theme.ShapeS

private val FlickTabBorder = Color(0xFF1F1F1F)
private val FlickTabInactive = Color(0xFF8C8C8C)

/**
 * Flat, edge-to-edge bottom tab bar in the style of Flick: solid black surface, 1dp top border,
 * red active tint and grey inactive tint, icon above a small label.
 * Navigation behaviour is delegated entirely to the callbacks, identical to [FloatingNavbar].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlickTabBar(
    currentRoute: String,
    onTabSelected: (NavTab) -> Unit,
    onTabReselected: ((NavTab) -> Unit)?,
    isVisible: Boolean,
    modifier: Modifier = Modifier
) {
    val imeVisible = WindowInsets.isImeVisible
    val selectedTab = NavTab.entries.firstOrNull { it.route == normalizeNavTabRoute(currentRoute) } ?: NavTab.HOME

    AnimatedVisibility(
        visible = isVisible && !imeVisible,
        enter = slideInVertically { it },
        exit = slideOutVertically { it },
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth().background(Color.Black)) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(FlickTabBorder))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(56.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                NavTab.entries.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val tint = if (isSelected) Accent else FlickTabInactive
                    val isProfileTab = tab == NavTab.PROFILE
                    val density = LocalDensity.current
                    // Keep the first-run walkthrough working: report the Profile tab as its spotlight target.
                    val walkthroughModifier = if (isProfileTab) {
                        Modifier.onGloballyPositioned { coordinates ->
                            val b = coordinates.boundsInRoot()
                            val inset = with(density) { 4.dp.toPx() }
                            com.euthopiar.ui.walkthrough.WalkthroughCoordinator.instance.reportTarget(
                                step = com.euthopiar.ui.walkthrough.WalkthroughStep.STEP_1_PROFILE,
                                bounds = Rect(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset),
                                cornerRadiusPx = with(density) { 6.dp.toPx() },
                                isInteractive = false
                            )
                        }
                    } else Modifier
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .then(walkthroughModifier)
                            .tvFocusable(shape = ShapeS)
                            .selectable(
                                selected = isSelected,
                                role = Role.Tab,
                                onClick = {
                                    if (isSelected) {
                                        onTabReselected?.invoke(tab)
                                    } else {
                                        if (isProfileTab) {
                                            com.euthopiar.ui.walkthrough.WalkthroughCoordinator.instance.onTargetTapped(
                                                com.euthopiar.ui.walkthrough.WalkthroughStep.STEP_1_PROFILE
                                            )
                                        }
                                        onTabSelected(tab)
                                    }
                                }
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = tab.title,
                            style = AppTypography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = tint
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
