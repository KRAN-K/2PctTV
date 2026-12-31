package com.euthopiar.ui.sports

import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.euthopiar.data.preferences.PreferencesRepository
import com.euthopiar.ui.home.MatchupRow
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel

/** Games on now, then the rest in their existing order. */
internal fun liveFirst(events: List<TheSportsDbEvent>): List<TheSportsDbEvent> =
    events.sortedByDescending { isGameStatusActive(it.status) }

@Composable
fun SportsScreen(
    modifier: Modifier = Modifier,
    onManageSources: () -> Unit,
    onPlayGame: (TheSportsDbEvent, SportsWatchOption) -> Unit = { _, _ -> },
    onManageAddons: () -> Unit = {},
    feedViewModel: SportsFeedViewModel = viewModel(),
    watchViewModel: SportsWatchViewModel = viewModel()
) {
    val feed by feedViewModel.state.collectAsState()
    val context = LocalContext.current
    val preferences = remember(context) { PreferencesRepository.getInstance(context) }
    val scope = rememberCoroutineScope()
    val popupLive by preferences.sportsHomePopupLive.collectAsState(initial = true)
    val popupUpcoming by preferences.sportsHomePopupUpcoming.collectAsState(initial = true)
    val popupUpdates by preferences.sportsHomePopupUpdates.collectAsState(initial = true)
    val popupScores by preferences.sportsHomePopupScores.collectAsState(initial = true)
    val savedSportsM3uUrl by preferences.sportsM3uPlaylistUrl.collectAsState(initial = "")
    var sportsM3uUrlDraft by remember { mutableStateOf("") }
    var channelQuery by remember { mutableStateOf("") }
    LaunchedEffect(savedSportsM3uUrl) {
        sportsM3uUrlDraft = savedSportsM3uUrl.ifBlank { FREECATV_PLAYLIST_URL }
        watchViewModel.refreshPlaylistChannels(savedSportsM3uUrl.ifBlank { FREECATV_PLAYLIST_URL })
    }
    val teamAlertsEnabled by preferences.sportsTeamNotificationsEnabled.collectAsState(initial = false)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scope.launch { preferences.setSportsTeamNotificationsEnabled(true) }
    }
    val uriHandler = LocalUriHandler.current
    val directoryViewModel: SportsDirectoryViewModel = viewModel()
    val directory by directoryViewModel.state.collectAsState()
    val watch by watchViewModel.state.collectAsState()
    var teamQuery by remember { mutableStateOf("") }
    var leagueId by remember { mutableStateOf("4328") }
    var showTeamResults by remember { mutableStateOf(false) }
    var teamSearchDebouncing by remember { mutableStateOf(false) }
    var selectedFilter by remember { mutableStateOf("All") }

    LaunchedEffect(selectedFilter, feed.selectedSport) {
        if (selectedFilter == "Live") feedViewModel.startLiveUpdates()
        else feedViewModel.showSchedule()
    }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000)
            feedViewModel.refreshScoresIfPlaying()
        }
    }

    // Offer team matches as the user types without blocking the Compose UI.
    LaunchedEffect(teamQuery) {
        val query = teamQuery.trim()
        if (query.length < 2) {
            teamSearchDebouncing = false
            showTeamResults = false
            directoryViewModel.searchTeams("")
        } else {
            // Cancel any previous request and clear old matches as soon as the query changes.
            directoryViewModel.searchTeams("")
            teamSearchDebouncing = true
            showTeamResults = true
            kotlinx.coroutines.delay(350)
            teamSearchDebouncing = false
            directoryViewModel.searchTeams(query)
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { feedViewModel.stopLiveUpdates() }
    }
    // Picking a date means the full day's games, not the live feed.
    fun leaveLiveFeed() {
        if (selectedFilter == "Live") {
            selectedFilter = "All"
            feedViewModel.stopLiveUpdates()
        }
    }
    val visibleEvents = when (selectedFilter) {
        // Providers return only in-progress events; do not apply soccer-only status codes.
        "Live" -> feed.events
        "Results" -> feed.events.filter { event -> isCompletedSportsStatus(event.status) }
        "Upcoming" -> feed.events.filter { event -> isUpcomingSportsStatus(event.status) }
        else -> liveFirst(feed.events)
    }
    val liveNow = feed.events.filter { isGameStatusActive(it.status) }

    // A busy day has well over a hundred games, so only the visible cards are composed.
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "sports_controls") { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Sports", style = MaterialTheme.typography.headlineLarge)
        Text("Schedules, scores and teams in one place.", style = MaterialTheme.typography.bodyLarge)
        // The filters push the game list below the first screen, so games on now also get a row up here.
        if (selectedFilter == "All" && liveNow.isNotEmpty()) {
            Text("Live now", style = MaterialTheme.typography.titleMedium)
            MatchupRow(liveNow, watchViewModel::open, contentPadding = PaddingValues(0.dp))
        }
        if (selectedFilter == "Live") {
            Text(
                "Live scores: ${feed.selectedSport?.let(::sportLabel) ?: "All sports"}. Scores refresh automatically about once per minute.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }
        val sports = listOf("Football" to "American Football", "All sports" to null, "Soccer" to "Soccer", "Basketball" to "Basketball",
            "Baseball" to "Baseball",
            "Ice Hockey" to "Ice Hockey", "Tennis" to "Tennis", "Motorsport" to "Motorsport")
        Text("Choose a sport", style = MaterialTheme.typography.titleMedium)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            sports.forEach { (label, value) ->
                if (feed.selectedSport == value) {
                    Button(
                        onClick = { feedViewModel.selectSport(value) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB00020), contentColor = Color.White)
                    ) { Text(label, color = Color.White) }
                } else {
                    OutlinedButton(onClick = { feedViewModel.selectSport(value) }, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)) { Text(label) }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("All", "Live", "Upcoming", "Results").forEach { label ->
                if (selectedFilter == label) {
                    Button(
                        onClick = { selectedFilter = label },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB00020), contentColor = Color.White)
                    ) { Text(label, color = Color.White) }
                } else {
                    OutlinedButton(onClick = { selectedFilter = label }, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)) { Text(label) }
                }
            }
        }
        val homeSports by remember(preferences) { preferences.chosenHomeSports() }.collectAsState(initial = emptySet())
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Live on Home", style = MaterialTheme.typography.titleMedium)
            Text("The red live button on Home only counts the sports you pick here.", style = MaterialTheme.typography.bodySmall)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HOME_SPORTS.forEach { sport ->
                    val picked = sport in homeSports
                    FilterChip(
                        selected = picked,
                        onClick = { scope.launch { preferences.setSportsOnHome(if (picked) homeSports - sport else homeSports + sport) } },
                        label = { Text(sportLabel(sport)) },
                        leadingIcon = if (picked) { { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) } } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFFB00020), selectedLabelColor = Color.White, selectedLeadingIconColor = Color.White
                        ),
                        modifier = Modifier.testTag("home_sport_$sport")
                    )
                }
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Games by date", style = MaterialTheme.typography.titleLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    OutlinedButton(onClick = { leaveLiveFeed(); feedViewModel.previousDay() }) { Text("‹ Previous") }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(feed.date.toString(), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { leaveLiveFeed(); feedViewModel.today() }) { Text("Today") }
                    }
                    OutlinedButton(onClick = { leaveLiveFeed(); feedViewModel.nextDay() }) { Text("Next ›") }
                }
            }
        }
        if (feed.loading) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator()
            }
        }
        feed.error?.let { error ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Sports data unavailable", style = MaterialTheme.typography.titleMedium)
                    Text(error, color = MaterialTheme.colorScheme.onErrorContainer)
                    OutlinedButton(onClick = { feedViewModel.retry() }) { Text("Try again") }
                }
            }
        }
        if (!feed.loading && feed.error == null && visibleEvents.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No games found", style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (selectedFilter == "Live") "No ${feed.selectedSport?.let { "${sportLabel(it)} " }.orEmpty()}games are live right now. Live scores will refresh automatically."
                        else "No games match this date and filter. Try another date or choose All.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
        } }
        items(visibleEvents, key = { "${it.sport}_${it.id}" }) { event ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(event.league.ifBlank { event.sport }, style = MaterialTheme.typography.labelLarge)
                    Text(event.name, style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(event.homeTeam, style = MaterialTheme.typography.bodyLarge)
                            Text(event.awayTeam, style = MaterialTheme.typography.bodyLarge)
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(event.homeScore ?: "–", style = MaterialTheme.typography.titleMedium)
                            Text(event.awayScore ?: "–", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    Text(
                        listOfNotNull(event.date, event.time, event.status).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall
                    )
                    GameDetailsButton { watchViewModel.open(event) }
                }
            }
        }
        item(key = "freecatv_channel_header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Freecatv live sports channels", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            when {
                                watch.playlistLoading -> "Loading the complete repository playlist…"
                                watch.playlistError != null -> "Playlist unavailable: " + watch.playlistError
                                else -> watch.playlistChannels.size.toString() + " channels loaded from your GitHub repository"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    TextButton(onClick = { watchViewModel.refreshPlaylistChannels() }) { Text("Refresh") }
                }
                OutlinedTextField(
                    value = channelQuery,
                    onValueChange = { channelQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Find a sports channel") },
                    placeholder = { Text("Search all Freecatv channels") },
                    singleLine = true
                )
            }
        }
        items(
            watch.playlistChannels.filter { channelQuery.isBlank() || it.name.contains(channelQuery, ignoreCase = true) || it.group.orEmpty().contains(channelQuery, ignoreCase = true) },
            key = { "freecatv_" + it.streamUrl }
        ) { channel ->
            SportsChannelRow(channel.name, channel.group, onPlay = {
                val event = TheSportsDbEvent(
                    id = "freecatv:" + channel.streamUrl.hashCode(),
                    name = channel.name,
                    sport = "Sports",
                    league = channel.group ?: "Freecatv",
                    homeTeam = channel.name,
                    awayTeam = "",
                    homeScore = null,
                    awayScore = null,
                    date = "",
                    time = null,
                    status = "Live"
                )
                onPlayGame(event, SportsWatchOption(
                    listingId = channel.streamUrl,
                    addonName = "Freecatv",
                    title = channel.name,
                    sourceCount = 1,
                    directStreamUrl = channel.streamUrl,
                    directStreamHeaders = channel.headers
                ))
            })
        }
        item(key = "sports_teams") { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Spacer(Modifier.height(8.dp))
        Text("My Teams", style = MaterialTheme.typography.headlineSmall)
        if (directory.favoriteTeams.isEmpty()) {
            Text("Teams you save will stay here when you reopen the app.", style = MaterialTheme.typography.bodyMedium)
        } else {
            directory.favoriteTeams.sortedBy { it.name.lowercase() }.forEach { team ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(team.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                teamSummary(team.league, team.sport, team.country),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            TextButton(onClick = { directoryViewModel.openTeam(team.id, team.name, team.sport, team.league) }) { Text("Team Profile") }
                            TextButton(onClick = {
                                directoryViewModel.setFavorite(
                                    SportsTeam(team.id, team.name, team.sport, team.league, team.country, team.badgeUrl),
                                    false
                                )
                            }) { Text("Remove") }
                        }
                    }
                }
            }
        }
        Text("Find Team", style = MaterialTheme.typography.headlineSmall)
        Text("Search by city or team name, then tap Add to save it to My Teams.", style = MaterialTheme.typography.bodyMedium)
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = teamQuery,
                onValueChange = {
                    teamQuery = it
                    showTeamResults = it.trim().length >= 2
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Search or choose a team") },
                placeholder = { Text("Type at least 2 letters") },
                singleLine = true,
                trailingIcon = { Text(if (teamQuery.isNotBlank()) "⌄" else "⌕") }
            )
            if (showTeamResults) {
                // Inline results sit directly below the search field on phones; unlike a
                // popup menu they cannot be clipped by the screen edge or scroll container.
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState()).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        when {
                            teamSearchDebouncing || directory.searching -> Text(
                                "Searching teams…",
                                modifier = Modifier.padding(8.dp),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            directory.error != null -> Text(
                                directory.error.orEmpty(),
                                modifier = Modifier.padding(8.dp),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            directory.teams.isEmpty() -> Text(
                                "No matching teams found.",
                                modifier = Modifier.padding(8.dp),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            else -> {
                                Text(
                                    "${directory.teams.size} matching teams",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelMedium
                                )
                                // Keep every provider result available in a bounded, scrollable list.
                                directory.teams.forEach { team ->
                                    val saved = team.id in directory.favoriteTeamIds
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(
                                        onClick = {
                                            directoryViewModel.openTeam(team.id, team.name, team.sport, team.league)
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(team.name, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                teamSummary(team.league, team.sport, team.country),
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                    }
                                    TextButton(onClick = { directoryViewModel.setFavorite(team, !saved) }) {
                                        Text(if (saved) "Remove" else "Add")
                                    }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    showTeamResults = false
                    directoryViewModel.searchTeams(teamQuery)
                    showTeamResults = true
                },
                enabled = teamQuery.trim().length >= 2 && !directory.searching
            ) { ButtonLabel(if (directory.searching) "Searching…" else "Find team") }
            OutlinedButton(
                onClick = {
                    showTeamResults = true
                    directoryViewModel.browseNflTeams()
                },
                enabled = !directory.searching
            ) { Text("NFL teams") }
            if (directory.searching) CircularProgressIndicator()
        }
        Text("League Standings", style = MaterialTheme.typography.headlineSmall)
        Text("Enter a TheSportsDB league ID. Featured soccer leagues have the broadest free-tier table coverage.",
            style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value = leagueId,
            onValueChange = { leagueId = it.filter { character -> character.isDigit() }.take(12) },
            label = { Text("League ID") },
            singleLine = true
        )
        Button(onClick = { directoryViewModel.loadStandings(leagueId) },
            enabled = leagueId.isNotBlank() && !directory.standingsLoading) { ButtonLabel("Load Standings") }
        if (directory.standingsLoading) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator()
            }
        }
        directory.standingsError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (directory.standings.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                listOf("GP", "W", "D", "L", "GF", "GA", "GD", "PTS").forEach { label ->
                    Text(label, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        directory.standings.forEach { standing ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("${standing.rank}. ${standing.team}",
                        style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        listOf(
                            standing.played, standing.wins, standing.draws, standing.losses,
                            standing.goalsFor, standing.goalsAgainst, standing.goalDifference, standing.points
                        ).forEach { value ->
                            Text(value.ifBlank { "–" }, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        Text("Sports settings", style = MaterialTheme.typography.headlineSmall)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("M3U sports playlist", style = MaterialTheme.typography.titleMedium)
                Text(
                    "The Freecatv GitHub playlist is connected by default. All listed channels appear above, and matching broadcasts are also offered on game cards. You can replace the source URL below.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = sportsM3uUrlDraft,
                    onValueChange = { sportsM3uUrlDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Playlist URL") },
                    placeholder = { Text("https://example.com/playlist.m3u8") },
                    singleLine = true
                )
                val validPlaylistUrl = sportsM3uUrlDraft.isBlank() ||
                    sportsM3uUrlDraft.trim().startsWith("https://", ignoreCase = true) ||
                    sportsM3uUrlDraft.trim().startsWith("http://", ignoreCase = true)
                if (!validPlaylistUrl) {
                    Text("Enter an HTTP or HTTPS playlist URL.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { scope.launch { preferences.setSportsM3uPlaylistUrl(sportsM3uUrlDraft) } },
                        enabled = validPlaylistUrl && sportsM3uUrlDraft.trim() != savedSportsM3uUrl
                    ) { ButtonLabel("Save playlist") }
                    OutlinedButton(onClick = {
                        sportsM3uUrlDraft = FREECATV_PLAYLIST_URL
                        scope.launch { preferences.setSportsM3uPlaylistUrl(FREECATV_PLAYLIST_URL) }
                    }) { Text("Reset to Freecatv") }
                }
            }
        }
        val topSportsTickerEnabled by preferences.sportsHomeTopBarEnabled.collectAsState(initial = true)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Top Sports on Home", style = MaterialTheme.typography.titleMedium)
                    Text("Show the live button at the top of Home. Tap it there to see the scores.", style = MaterialTheme.typography.bodySmall)
                }
                Switch(
                    checked = topSportsTickerEnabled,
                    onCheckedChange = { enabled -> scope.launch { preferences.setSportsHomeTopBarEnabled(enabled) } }
                )
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Favorite team alerts", style = MaterialTheme.typography.titleMedium)
                    Text("Get score changes and final results for My Teams. Checks run about every 15 minutes.", style = MaterialTheme.typography.bodySmall)
                }
                Switch(
                    checked = teamAlertsEnabled,
                    onCheckedChange = { enabled ->
                        if (!enabled) {
                            scope.launch { preferences.setSportsTeamNotificationsEnabled(false) }
                        } else if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            scope.launch { preferences.setSportsTeamNotificationsEnabled(true) }
                        }
                    }
                )
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Games shown on Home", style = MaterialTheme.typography.titleMedium)
                Text("Choose what the scores at the top of Home include. With live games on, they only appear while a sport picked under Live on Home is being played.", style = MaterialTheme.typography.bodySmall)
                SportsPopupPreference("Live games", popupLive) { scope.launch { preferences.setSportsHomePopupLive(it) } }
                SportsPopupPreference("Upcoming games", popupUpcoming) { scope.launch { preferences.setSportsHomePopupUpcoming(it) } }
                SportsPopupPreference("Live game updates", popupUpdates) { scope.launch { preferences.setSportsHomePopupUpdates(it) } }
                SportsPopupPreference("Score changes", popupScores) { scope.launch { preferences.setSportsHomePopupScores(it) } }
            }
        }
        Text("Data provided by ESPN and TheSportsDB. Live-score availability depends on the provider and is not guaranteed.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onManageSources) { Text("Manage Sports Sources") }
        } }
    }

    // One at a time: the provider's extra details open over the game, and the game over a team.
    val extraDetailsOpen = directory.eventDetailsLoading || directory.eventDetailsError != null || directory.selectedEvent != null
    if (!extraDetailsOpen) {
        SportsGameDetails(
            viewModel = watchViewModel,
            onPlay = onPlayGame,
            onManageAddons = onManageAddons,
            currentEvents = feed.events,
            onMoreDetails = { directoryViewModel.openEvent(it.id) }
        )
    }

    if (directory.eventDetailsLoading || directory.eventDetailsError != null || directory.selectedEvent != null) {
        val event = directory.selectedEvent
        AlertDialog(
            onDismissRequest = { directoryViewModel.closeEvent() },
            title = { Text(event?.name ?: "Event Details") },
            text = {
                Column(                    modifier = Modifier.height(380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when {
                        directory.eventDetailsLoading -> CircularProgressIndicator()
                        directory.eventDetailsError != null -> Text(
                            directory.eventDetailsError.orEmpty(),
                            color = MaterialTheme.colorScheme.error
                        )
                        event != null -> {
                            (event.posterUrl ?: event.thumbnailUrl)?.let { imageUrl ->
                                AsyncImage(
                                    model = imageUrl,
                                    contentDescription = "${event.name} event image",
                                    modifier = Modifier.fillMaxWidth().height(170.dp),
                                    contentScale = ContentScale.Fit
                                )
                            }
                            if (event.league.isNotBlank()) Text("League: ${event.league}")
                            if (event.season.isNotBlank()) Text("Season: ${event.season}")
                            if (event.sport.isNotBlank()) Text("Sport: ${event.sport}")
                            Text(
                                "${event.homeTeam}  ${event.homeScore ?: "–"}  -  ${event.awayScore ?: "–"}  ${event.awayTeam}",
                                style = MaterialTheme.typography.titleMedium
                            )
                            val timing = listOfNotNull(event.date, event.time, event.status)
                                .filter { it.isNotBlank() }.joinToString(" • ")
                            if (timing.isNotBlank()) Text(timing)
                            if (event.venue.isNotBlank()) Text("Venue: ${event.venue}")
                            if (event.location.isNotBlank()) Text("Location: ${event.location}")
                            if (event.description.isNotBlank()) {
                                Text("About", style = MaterialTheme.typography.titleMedium)
                                Text(event.description)
                            }
                            event.videoUrl?.takeIf { it.startsWith("https://", ignoreCase = true) }?.let { videoUrl ->
                                TextButton(onClick = { runCatching { uriHandler.openUri(videoUrl) } }) {
                                    Text("▶ Watch video / highlights")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { directoryViewModel.closeEvent() }) { Text("Close") }
            }
        )
    }

    if (!extraDetailsOpen && watch.event == null &&
        (directory.teamDetailsLoading || directory.teamDetailsError != null || directory.selectedTeam != null)) {
        val team = directory.selectedTeam
        AlertDialog(
            onDismissRequest = { directoryViewModel.closeTeam() },
            title = { Text(team?.name ?: "Team Profile") },
            text = {
                Column(
                    modifier = Modifier.height(420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when {
                        directory.teamDetailsLoading -> CircularProgressIndicator()
                        directory.teamDetailsError != null -> Text(
                            directory.teamDetailsError.orEmpty(),
                            color = MaterialTheme.colorScheme.error
                        )
                        team != null -> {
                            if (team.record.isNotBlank()) Text(team.record, style = MaterialTheme.typography.titleMedium)
                            if (team.league.isNotBlank()) Text("League: ${team.league}")
                            if (team.formed.isNotBlank()) Text("Founded: ${team.formed}")
                            if (team.stadium.isNotBlank()) Text("Stadium: ${team.stadium}")
                            if (team.location.isNotBlank()) Text("Location: ${team.location}")
                            team.website?.let { Text("Website: $it", style = MaterialTheme.typography.bodySmall) }
                            if (team.description.isNotBlank()) {
                                Text("About", style = MaterialTheme.typography.titleMedium)
                                Text(team.description)
                            }
                            val isFavorite = team.id in directory.favoriteTeamIds
                            OutlinedButton(
                                onClick = {
                                    directoryViewModel.setFavorite(
                                        SportsTeam(
                                            id = team.id,
                                            name = team.name,
                                            sport = team.sport,
                                            league = team.league,
                                            country = "",
                                            badgeUrl = team.badgeUrl
                                        ),
                                        !isFavorite
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (isFavorite) "Remove from My Teams" else "Add to My Teams")
                            }
                            Text("Upcoming games", style = MaterialTheme.typography.titleMedium)
                            if (directory.teamUpcomingEvents.isEmpty()) {
                                Text("No upcoming fixtures are listed by the free provider.")
                            } else {
                                directory.teamUpcomingEvents.forEach { event ->
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            listOfNotNull(event.date, event.time, event.name)
                                                .filter { it.isNotBlank() }.joinToString(" • "),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        GameDetailsButton { watchViewModel.open(event) }
                                    }
                                }
                            }
                            Text("Recent results", style = MaterialTheme.typography.titleMedium)
                            if (directory.teamRecentEvents.isEmpty()) {
                                Text("No recent results are listed by the free provider.")
                            } else {
                                directory.teamRecentEvents.forEach { event ->
                                    val score = listOfNotNull(event.homeScore, event.awayScore)
                                        .takeIf { it.isNotEmpty() }?.joinToString(" – ")
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            listOfNotNull(event.date, event.name, score)
                                                .filter { it.isNotBlank() }.joinToString(" • "),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        GameDetailsButton { watchViewModel.open(event) }
                                    }
                                }
                            }
                            Text("Roster", style = MaterialTheme.typography.titleMedium)
                            if (directory.teamRoster.isEmpty()) {
                                Text("No player roster is available from the free provider.")
                            } else {
                                directory.teamRoster.forEach { player ->
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        TextButton(onClick = { directoryViewModel.openPlayer(player.id) }) {
                                            Text(
                                                listOfNotNull(
                                                    player.number.takeIf { it.isNotBlank() }?.let { "#$it" },
                                                    player.name
                                                ).joinToString("  ")
                                            )
                                        }
                                        val meta = listOf(player.position, player.nationality)
                                            .filter { it.isNotBlank() }.joinToString(" • ")
                                        if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { directoryViewModel.closeTeam() }) { Text("Close") }
            }
        )
    }
    if (directory.playerProfileLoading || directory.playerProfileError != null || directory.selectedPlayer != null) {
        val player = directory.selectedPlayer
        AlertDialog(
            onDismissRequest = { directoryViewModel.closePlayer() },
            title = { Text(player?.name ?: "Player Profile") },
            text = {
                Column(
                    modifier = Modifier.height(360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when {
                        directory.playerProfileLoading -> CircularProgressIndicator()
                        directory.playerProfileError != null -> Text(
                            directory.playerProfileError.orEmpty(),
                            color = MaterialTheme.colorScheme.error
                        )
                        player != null -> {
                            (player.thumbUrl ?: player.cutoutUrl)?.let { imageUrl ->
                                AsyncImage(
                                    model = imageUrl,
                                    contentDescription = "${player.name} player photo",
                                    modifier = Modifier.fillMaxWidth().height(180.dp),
                                    contentScale = ContentScale.Fit
                                )
                            }
                            if (player.team.isNotBlank()) Text("Team: ${player.team}")
                            if (player.sport.isNotBlank()) Text("Sport: ${player.sport}")
                            if (player.position.isNotBlank()) Text("Position: ${player.position}")
                            if (player.number.isNotBlank()) Text("Number: ${player.number}")
                            if (player.nationality.isNotBlank()) Text("Nationality: ${player.nationality}")
                            if (player.dateBorn.isNotBlank()) Text("Date of birth: ${player.dateBorn}")
                            if (player.birthLocation.isNotBlank()) Text("Birthplace: ${player.birthLocation}")
                            if (player.height.isNotBlank()) Text("Height: ${player.height}")
                            if (player.weight.isNotBlank()) Text("Weight: ${player.weight}")
                            if (player.description.isNotBlank()) {
                                Text("About", style = MaterialTheme.typography.titleMedium)
                                Text(player.description)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { directoryViewModel.closePlayer() }) { Text("Close") }
            }
        )
    }
}

/** League, sport and country on one line. The home country is left out as it adds nothing. */
internal fun teamSummary(league: String, sport: String, country: String): String =
    listOf(league, sport, country.takeUnless { it.lowercase() in setOf("united states", "usa", "us") }.orEmpty())
        .filter { it.isNotBlank() }.joinToString(" • ")

/** The theme's label style is always white, which cannot be read on a filled white button. */
@Composable
private fun ButtonLabel(text: String) = Text(text, color = LocalContentColor.current)

/** One channel with its Play button. */
@Composable
internal fun SportsChannelRow(name: String, group: String?, onPlay: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                group?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            Button(onClick = onPlay, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                ButtonLabel("Play")
            }
        }
    }
}

@Composable
private fun GameDetailsButton(onClick: () -> Unit) = TextButton(onClick = onClick) { Text("Game details") }

@Composable
fun SportsSourcesScreen(onBack: () -> Unit, viewModel: SportsRepositoryManagerViewModel = viewModel()) {
    val repositoryUrls by viewModel.repositoryUrls.collectAsState()
    val entries by viewModel.entries.collectAsState()
    val installed by viewModel.installedProviders.collectAsState()
    val installStatus by viewModel.providerInstallStatus.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    var showAddDialog by remember { mutableStateOf(false) }
    var urlInput by remember { mutableStateOf("") }
    var configuring by remember { mutableStateOf<Pair<com.euthopiar.core.sports.SportsPluginManifest, String>?>(null) }
    var advanced by remember { mutableStateOf<Pair<com.euthopiar.core.sports.SportsPluginManifest, String>?>(null) }
    var copiedManifest by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onBack) { Text("Back") }
            Text("Sports Sources", style = MaterialTheme.typography.headlineMedium)
        }
        Text("Sports providers are managed separately from movie and TV plugins.", style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { showAddDialog = true }, enabled = !busy) { ButtonLabel("Add Sports Repository") }
        val availableProviders = entries.values.flatMap { entry -> entry.manifest?.plugins.orEmpty().map { plugin -> entry.url to plugin } }
        val notInstalledCount = availableProviders.count { (url, plugin) -> viewModel.providerKey(url, plugin.id) !in installed }
        if (availableProviders.isNotEmpty()) {
            Button(onClick = { availableProviders.forEach { (url, plugin) -> viewModel.installProvider(url, plugin.id) } }, enabled = notInstalledCount > 0) {
                ButtonLabel(if (notInstalledCount == 0) "All providers added" else "Add All ($notInstalledCount)")
            }
            Text("Set Up All checks each provider API first. Only reachable providers are added; failed checks show an error and can be retried.", style = MaterialTheme.typography.bodySmall)
        }
        if (busy) CircularProgressIndicator()
        if (repositoryUrls.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No sports repositories added", style = MaterialTheme.typography.titleLarge)
                    Text("Add the HTTPS address of a Sports repository JSON manifest. The app checks its format before saving it.", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        repositoryUrls.sorted().forEach { url ->
            val entry = entries[url]
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(entry?.manifest?.name ?: url, style = MaterialTheme.typography.titleMedium)
                    Text(url, style = MaterialTheme.typography.bodySmall)
                    when {
                        entry?.checking == true -> Text("Checking repository…")
                        entry?.manifest != null -> {
                            Text(entry.manifest.description.ifBlank { "Sports repository connected" }, style = MaterialTheme.typography.bodyMedium)
                            Text("${entry.manifest.plugins.size} provider(s) listed", style = MaterialTheme.typography.bodySmall)
                            entry.manifest.plugins.forEach { plugin ->
                                val key = viewModel.providerKey(url, plugin.id)
                                val isInstalled = key in installed
                                val setupStatus = installStatus[key]
                                val isCheckingProvider = setupStatus == "checking"
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(plugin.name, style = MaterialTheme.typography.titleMedium)
                                        Text(plugin.description.ifBlank { "Sports provider" }, style = MaterialTheme.typography.bodySmall)
                                        Text("v${plugin.version} • ${plugin.sports.joinToString().ifBlank { "Multiple sports" }}",
                                            style = MaterialTheme.typography.labelSmall)
                                        if (isInstalled) {
                                            Text("Connected • health check passed", color = MaterialTheme.colorScheme.primary,
                                                style = MaterialTheme.typography.labelMedium)
                                        } else if (setupStatus != null && !isCheckingProvider) {
                                            Text("Setup failed: $setupStatus", color = MaterialTheme.colorScheme.error,
                                                style = MaterialTheme.typography.bodySmall)
                                        }
                                        Button(
                                            onClick = { viewModel.installProvider(url, plugin.id) },
                                            enabled = !isInstalled && !isCheckingProvider,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            ButtonLabel(when {
                                                isInstalled -> "Connected"
                                                isCheckingProvider -> "Checking provider…"
                                                else -> "Set Up"
                                            })
                                        }
                                        TextButton(onClick = { advanced = plugin to url }) { Text("Advanced options") }
                                        if (copiedManifest == plugin.id) Text("Manifest URL copied",
                                            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                        entry?.error != null -> Text("Connection error: ${entry.error}", color = MaterialTheme.colorScheme.error)
                        else -> Text("Loading repository…")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.refresh(url) }) { Text("Check again") }
                        TextButton(onClick = { viewModel.removeRepository(url) }) { Text("Remove") }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    advanced?.let { (plugin, manifestUrl) ->
        AlertDialog(
            onDismissRequest = { advanced = null },
            title = { Text("Advanced options") },
            text = { Text("These actions are optional. Normal setup is handled by the Set Up button.") },
            confirmButton = {
                TextButton(onClick = {
                    advanced = null
                    configuring = plugin to manifestUrl
                }) { Text("Configure") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        runCatching { uriHandler.openUri(plugin.homepage ?: plugin.apiBaseUrl) }
                        advanced = null
                    }) { Text("Open web") }
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(manifestUrl))
                        copiedManifest = plugin.id
                        advanced = null
                    }) { Text("Copy manifest") }
                }
            }
        )
    }

    configuring?.let { (plugin, manifestUrl) ->
        AlertDialog(
            onDismissRequest = { configuring = null },
            title = { Text("Configure ${plugin.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(plugin.description.ifBlank { "Sports provider settings" })
                    Text("API endpoint", style = MaterialTheme.typography.labelLarge)
                    Text(plugin.apiBaseUrl, style = MaterialTheme.typography.bodySmall)
                    Text("Sports: ${plugin.sports.joinToString().ifBlank { "Not specified" }}")
                    Text("Leagues: ${plugin.leagues.joinToString().ifBlank { "Not specified" }}")
                    Text("Capabilities: ${plugin.capabilities.joinToString { it.name.replace('_', ' ') }.ifBlank { "Not specified" }}")
                    Text("Manifest: $manifestUrl", style = MaterialTheme.typography.bodySmall)
                    Text("These settings are read from the provider manifest. Editable credentials and provider-specific options will appear here when supported.",
                        style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { configuring = null }) { Text("Done") } }
        )
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Sports Repository") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter an HTTPS URL that serves a Sports repository JSON manifest.")
                    OutlinedTextField(value = urlInput, onValueChange = { urlInput = it },
                        label = { Text("Manifest URL") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.addRepository(urlInput)
                    urlInput = ""
                    showAddDialog = false
                }, enabled = urlInput.isNotBlank() && !busy) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SportsPopupPreference(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}