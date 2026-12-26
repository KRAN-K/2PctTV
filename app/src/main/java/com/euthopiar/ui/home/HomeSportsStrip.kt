package com.euthopiar.ui.home

import kotlinx.coroutines.delay
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.euthopiar.ui.icons.EuthopiarIcons
import com.euthopiar.ui.icons.LucideIcons
import com.euthopiar.ui.sports.SportsTeamBadge
import com.euthopiar.ui.sports.TheSportsDbEvent
import com.euthopiar.ui.sports.isCompletedSportsStatus
import com.euthopiar.ui.sports.isGameStatusActive
import com.euthopiar.ui.sports.isUpcomingSportsStatus
import com.euthopiar.ui.theme.Accent
import com.euthopiar.ui.theme.AppTypography
import com.euthopiar.ui.theme.LocalReduceMotion
import com.euthopiar.ui.theme.Outline
import com.euthopiar.ui.theme.SurfaceLow
import com.euthopiar.ui.theme.TextPrimary
import com.euthopiar.ui.theme.TextSecondary
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Sports at the top of Home. Collapsed it is a single button; expanded it adds a row of matchup cards
 * that scrolls by itself, with [favorite] held in place at the front.
 */
@Composable
internal fun HomeSportsStrip(
    events: List<TheSportsDbEvent>,
    favorite: TheSportsDbEvent?,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenSports: (() -> Unit)?,
    onOpenGame: (TheSportsDbEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val liveCount = events.count { isGameStatusActive(it.status) }
    val resize = if (LocalReduceMotion.current) Modifier else Modifier.animateContentSize()
    Column(modifier.fillMaxWidth().then(resize).padding(vertical = 2.dp)) {
        Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(16.dp))
            StripToggle(liveCount, expanded, onToggle)
            if (expanded) {
                Spacer(Modifier.weight(1f))
                if (onOpenSports != null) TextButton(onClick = onOpenSports) { Text("All sports") }
                Spacer(Modifier.width(8.dp))
            }
        }
        if (expanded) {
            Spacer(Modifier.height(4.dp))
            SelfScrollingGames(events, favorite, onOpenGame)
        }
    }
}

/**
 * Drifts through [events] and starts over at the end. It holds still while someone is touching it or
 * has a remote on it, and does not drift at all with reduced motion.
 */
@Composable
private fun SelfScrollingGames(
    events: List<TheSportsDbEvent>,
    favorite: TheSportsDbEvent?,
    onOpenGame: (TheSportsDbEvent) -> Unit
) {
    val listState = rememberLazyListState()
    val reduceMotion = LocalReduceMotion.current
    val density = LocalDensity.current.density
    var touching by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(reduceMotion, touching, focused, listState.isScrollInProgress) {
        if (reduceMotion || touching || focused || listState.isScrollInProgress) return@LaunchedEffect
        delay(START_PAUSE_MS)
        val pixelsPerSecond = DRIFT_DP_PER_SECOND * density
        while (true) {
            var last = withFrameNanos { it }
            while (listState.canScrollForward) {
                val now = withFrameNanos { it }
                // Moved directly rather than as a scroll: a scrolling list takes the first tap to stop
                // itself, so a tap on a moving game would not open it.
                listState.dispatchRawDelta(pixelsPerSecond * (now - last).coerceAtMost(MAX_FRAME_NANOS) / 1_000_000_000f)
                last = now
            }
            // Everything fits, so there is nothing to scroll.
            if (!listState.canScrollBackward) return@LaunchedEffect
            delay(END_PAUSE_MS)
            listState.scrollToItem(0)
            delay(START_PAUSE_MS)
        }
    }

    BoxWithConstraints {
        // Narrow enough on a phone that a whole game still fits beside the favorite.
        val cardWidth = if (maxWidth < 600.dp) 172.dp else 232.dp
        Row(
            Modifier
                .onFocusChanged { focused = it.hasFocus }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        touching = true
                        try {
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Final)
                            } while (event.changes.any { it.pressed })
                        } finally {
                            touching = false
                        }
                    }
                }
        ) {
            if (favorite != null) {
                Box(Modifier.padding(start = 16.dp)) { MatchupCard(favorite, onOpenGame, cardWidth, favorite = true) }
            }
            LazyRow(
                state = listState,
                modifier = Modifier.weight(1f).testTag("sports_games"),
                contentPadding = PaddingValues(start = if (favorite != null) 10.dp else 16.dp, end = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(events.filter { it != favorite }, key = { "${it.sport}_${it.id}" }) { MatchupCard(it, onOpenGame, cardWidth) }
            }
        }
    }
}

private const val DRIFT_DP_PER_SECOND = 28f
private const val START_PAUSE_MS = 2_500L
private const val END_PAUSE_MS = 2_500L
private const val MAX_FRAME_NANOS = 50_000_000L

/** A scrolling row of matchup cards in the teams' colors. */
@Composable
internal fun MatchupRow(
    events: List<TheSportsDbEvent>,
    onOpenGame: (TheSportsDbEvent) -> Unit,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp)
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(events, key = { "${it.sport}_${it.id}" }) { MatchupCard(it, onOpenGame) }
    }
}

@Composable
private fun StripToggle(liveCount: Int, expanded: Boolean, onToggle: () -> Unit) {
    val label = if (liveCount > 0) "$liveCount LIVE" else "Sports"
    Row(
        modifier = Modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(if (liveCount > 0) Accent.copy(alpha = 0.22f) else SurfaceLow)
            .border(BorderStroke(1.dp, if (liveCount > 0) Accent.copy(alpha = 0.7f) else Outline), CircleShape)
            .clickable(
                role = Role.Button,
                onClickLabel = if (expanded) "Collapse sports" else "Expand sports",
                onClick = onToggle
            )
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
            .padding(start = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (liveCount > 0) {
            LiveDot()
        } else {
            Icon(EuthopiarIcons.Sports.outlined, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
        }
        Text(label, style = AppTypography.labelLarge, fontSize = 13.sp, maxLines = 1)
        Icon(
            LucideIcons.ChevronDown,
            contentDescription = null,
            tint = TextSecondary,
            modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = if (expanded) 180f else 0f }
        )
    }
}

@Composable
private fun LiveDot() {
    if (LocalReduceMotion.current) {
        Box(Modifier.size(8.dp).background(Accent, CircleShape))
        return
    }
    val pulse by rememberInfiniteTransition(label = "liveDot").animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "liveDotAlpha"
    )
    Box(Modifier.size(8.dp).graphicsLayer { alpha = pulse }.background(Accent, CircleShape))
}

@Composable
private fun MatchupCard(
    event: TheSportsDbEvent,
    onOpenGame: (TheSportsDbEvent) -> Unit,
    width: Dp = 232.dp,
    favorite: Boolean = false
) {
    val live = isGameStatusActive(event.status)
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .width(width)
            .clip(shape)
            .background(SurfaceLow)
            .background(
                Brush.linearGradient(
                    listOf(teamColor(event.awayBadge).copy(alpha = 0.75f), teamColor(event.homeBadge).copy(alpha = 0.75f))
                )
            )
            // Keeps white text readable over bright team colors.
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.45f))))
            .border(1.dp, if (live) Accent.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.12f), shape)
            .openGame(event, onOpenGame)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (favorite) Icon(Icons.Filled.Star, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(14.dp))
            Text(
                event.league.ifBlank { event.sport },
                style = AppTypography.labelMedium, color = TextPrimary.copy(alpha = 0.8f),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            if (live) LiveDot()
            Text(gameMoment(event), style = AppTypography.labelLarge, fontSize = 12.sp, maxLines = 1)
        }
        val away = event.awayScore?.toIntOrNull()
        val home = event.homeScore?.toIntOrNull()
        val finished = isCompletedSportsStatus(event.status)
        MatchupSide(event.awayTeam, event.awayBadge, event.awayScore, lost = finished && away != null && home != null && away < home)
        MatchupSide(event.homeTeam, event.homeBadge, event.homeScore, lost = finished && away != null && home != null && home < away)
    }
}

@Composable
private fun MatchupSide(name: String, badge: SportsTeamBadge?, score: String?, lost: Boolean) {
    val color = if (lost) TextPrimary.copy(alpha = 0.65f) else TextPrimary
    Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TeamLogo(badge, 28)
        Text(
            badge?.shortName ?: name,
            style = AppTypography.labelLarge, fontSize = 15.sp, color = color,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
        )
        if (score != null) Text(score, style = AppTypography.labelLarge, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun TeamLogo(badge: SportsTeamBadge?, sizeDp: Int) {
    if (badge?.logoUrl == null) return
    AsyncImage(model = badge.logoUrl, contentDescription = null, modifier = Modifier.size(sizeDp.dp))
}

/** Reads the whole game aloud as one item, with full team names. */
private fun Modifier.openGame(event: TheSportsDbEvent, onOpenGame: (TheSportsDbEvent) -> Unit): Modifier {
    val spoken = listOf(event.name, tickerScore(event), gameMoment(event)).filter { it.isNotBlank() }.joinToString(", ")
    return clickable { onOpenGame(event) }.clearAndSetSemantics {
        contentDescription = spoken
        role = Role.Button
        onClick(label = "Game details") { onOpenGame(event); true }
    }
}

private fun tickerScore(event: TheSportsDbEvent): String =
    if (event.awayScore == null && event.homeScore == null) "" else "${event.awayScore ?: "–"} to ${event.homeScore ?: "–"}"

internal fun shortTeamName(name: String, badge: SportsTeamBadge?): String = badge?.abbreviation ?: name

/** The team's main color, or its second one when the main color would vanish or glare on black. */
internal fun teamColor(badge: SportsTeamBadge?): Color {
    val colors = listOfNotNull(badge?.color, badge?.alternateColor).mapNotNull { hex ->
        hex.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
    }
    return colors.firstOrNull { it.luminance() in 0.01f..0.6f } ?: Color(0xFF3A3A3A)
}

/** The clock during a game, "Final" after it, and the kickoff before it: "1:00 PM", "Sat 1:00 PM", "Jan 3". */
internal fun gameMoment(event: TheSportsDbEvent, today: LocalDate = LocalDate.now()): String {
    val status = event.status.orEmpty()
    if (!isUpcomingSportsStatus(status)) return status.removePrefix("In Progress • ").removePrefix("Final • ")
    val date = runCatching { LocalDate.parse(event.date) }.getOrNull() ?: return event.time ?: status
    return when (ChronoUnit.DAYS.between(today, date)) {
        0L -> event.time ?: "Today"
        in 1L..6L -> listOfNotNull(date.format(DAY), event.time).joinToString(" ")
        else -> date.format(MONTH_DAY)
    }
}

private val DAY = DateTimeFormatter.ofPattern("EEE", Locale.US)
private val MONTH_DAY = DateTimeFormatter.ofPattern("MMM d", Locale.US)
