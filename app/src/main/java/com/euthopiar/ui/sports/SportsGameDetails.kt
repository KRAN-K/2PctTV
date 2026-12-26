package com.euthopiar.ui.sports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The name shown for a sport. Data providers call it "American Football". */
internal fun sportLabel(sport: String): String = if (sport == "American Football") "Football" else sport

/** "2026-12-27" as "Sun, Dec 27". */
private fun gameDay(date: String): String = runCatching {
    LocalDate.parse(date).format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US))
}.getOrDefault(date)

/** True for games worth offering Watch on: live now, or still to come. */
internal fun canWatch(event: TheSportsDbEvent): Boolean =
    isGameStatusActive(event.status) || isUpcomingSportsStatus(event.status)

/**
 * Full-screen details for the game open in [viewModel], if any. Playing leaves it open underneath,
 * so Back from the player returns here with the other sources still listed.
 */
@Composable
fun SportsGameDetails(
    viewModel: SportsWatchViewModel,
    onPlay: (TheSportsDbEvent, SportsWatchOption) -> Unit,
    onManageAddons: () -> Unit,
    /** Current games, so an open game's score keeps updating. */
    currentEvents: List<TheSportsDbEvent> = emptyList(),
    onMoreDetails: ((TheSportsDbEvent) -> Unit)? = null
) {
    val state by viewModel.state.collectAsState()
    val opened = state.event ?: return
    val event = currentEvents.firstOrNull { it.id == opened.id && it.sport == opened.sport } ?: opened
    val uriHandler = LocalUriHandler.current
    Dialog(onDismissRequest = viewModel::close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        listOf(sportLabel(event.sport), event.league).filter { it.isNotBlank() }.distinct().joinToString(" • "),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = viewModel::close) { Text("Close") }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Team(event.awayTeam, "Away", event.awayBadge, Modifier.weight(1f))
                    Text(
                        if (event.awayScore == null && event.homeScore == null) "at"
                        else "${event.awayScore ?: "–"} – ${event.homeScore ?: "–"}",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    Team(event.homeTeam, "Home", event.homeBadge, Modifier.weight(1f))
                }
                Text(
                    listOfNotNull(event.status, gameDay(event.date), event.time).filter { it.isNotBlank() }.joinToString(" • "),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
                // Keep Watch available for the event that was opened, even if a background
                // score refresh updates its status while the details dialog is on screen.
                if (canWatch(opened)) {
                    WhereToWatch(event.broadcasts)
                    Button(
                        onClick = viewModel::findStreams,
                        enabled = !state.searching,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    ) {
                        Text(
                            when {
                                state.searching -> "Finding streams…"
                                state.result != null -> "Search again"
                                else -> "Watch"
                            },
                            style = MaterialTheme.typography.titleMedium, color = LocalContentColor.current
                        )
                    }
                    if (state.searching) CircularProgressIndicator(Modifier.size(32.dp))
                    state.result?.let { WatchResult(it, event, onPlay = { option -> onPlay(event, option) }, onManageAddons) }
                }
                if (event.fromEspn && event.eventUrl != null) {
                    TextButton(onClick = { runCatching { uriHandler.openUri(event.eventUrl) } }) { Text("Game page on ESPN") }
                }
                if (!event.fromEspn && onMoreDetails != null) {
                    TextButton(onClick = { onMoreDetails(event) }) { Text("More details") }
                }
            }
        }
    }
}

/** The game's official channels, with a button for each national service that has its own app or site. */
@Composable
private fun WhereToWatch(broadcasts: List<SportsBroadcast>) {
    if (broadcasts.isEmpty()) return
    val context = LocalContext.current
    val (national, local) = broadcasts.partition { it.national }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Where to watch in the US", style = MaterialTheme.typography.bodySmall)
            if (national.isNotEmpty()) {
                Text(national.joinToString(" • ") { it.name }, style = MaterialTheme.typography.titleMedium)
            }
            if (local.isNotEmpty()) {
                Text("Local: ${local.joinToString(" • ") { it.name }}", style = MaterialTheme.typography.bodyMedium)
            }
            broadcastServices(broadcasts).forEach { service ->
                OutlinedButton(onClick = { openBroadcastService(context, service) }) { Text("Open ${service.label}") }
            }
        }
    }
}

@Composable
private fun Team(name: String, side: String, badge: SportsTeamBadge?, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (badge?.logoUrl != null) AsyncImage(badge.logoUrl, contentDescription = null, modifier = Modifier.size(72.dp))
        Text(name, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(side, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun WatchResult(
    result: SportsWatchResult, event: TheSportsDbEvent, onPlay: (SportsWatchOption) -> Unit, onManageAddons: () -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (result) {
            SportsWatchResult.NoProviders -> {
                Text("No live TV or sports add-on is turned on.", style = MaterialTheme.typography.titleMedium)
                Text(
                    "2%TV plays games through add-ons you install. Add one that carries live channels or events, then search again.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedButton(onClick = onManageAddons) { Text("Manage add-ons") }
            }
            is SportsWatchResult.Searched -> {
                if (result.options.isEmpty()) {
                    Text("No stream found for this game.", style = MaterialTheme.typography.titleMedium)
                    if (isUpcomingSportsStatus(event.status)) {
                        Text("Add-ons often list a game only close to its start.", style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    Text("Choose a source", style = MaterialTheme.typography.titleMedium)
                    result.options.forEach { SourceCard(it, onPlay) }
                }
                if (result.searchedAddons.isNotEmpty()) {
                    Text("Searched: ${result.searchedAddons.joinToString()}", style = MaterialTheme.typography.bodySmall)
                }
                if (result.failedAddons.isNotEmpty()) {
                    Text(
                        "Did not respond: ${result.failedAddons.joinToString()}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error
                    )
                }
                if (result.options.none { it.sourceCount > 0 }) {
                    OutlinedButton(onClick = onManageAddons) { Text("Manage add-ons") }
                }
            }
        }
    }
}

@Composable
private fun SourceCard(option: SportsWatchOption, onPlay: (SportsWatchOption) -> Unit) {
    val available = option.sourceCount > 0
    Card(
        onClick = { onPlay(option) }, enabled = available,
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(option.title, style = MaterialTheme.typography.titleMedium)
            Text(option.addonName, style = MaterialTheme.typography.bodyMedium)
            Text(
                if (!available) "No working stream right now"
                else (listOf(if (option.sourceCount == 1) "1 stream" else "${option.sourceCount} streams") + option.qualities)
                    .joinToString(" • "),
                style = MaterialTheme.typography.bodySmall
            )
            if (!option.dateConfirmed) Text("The add-on doesn't give a date", style = MaterialTheme.typography.bodySmall)
        }
    }
}
