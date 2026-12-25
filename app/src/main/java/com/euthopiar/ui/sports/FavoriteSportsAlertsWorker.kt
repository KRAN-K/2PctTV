package com.euthopiar.ui.sports

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.euthopiar.R
import com.euthopiar.data.preferences.FavoriteSportsTeam
import com.euthopiar.data.preferences.PreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Low-frequency, opt-in score watcher for saved teams. WorkManager enforces a
 * battery-friendly minimum 15-minute cadence; it never runs a permanent service.
 */
class FavoriteSportsAlertsWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = PreferencesRepository.getInstance(applicationContext)
        if (!prefs.sportsTeamNotificationsEnabled.first()) return Result.success()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()

        return try {
            createChannel()
            val favorites = prefs.favoriteSportsTeams.first()
            if (favorites.isEmpty()) return Result.success()
            val state = applicationContext.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)

            // Fetch each sport's scoreboard once per run, not once per favorite.
            val espn = EspnSportsClient()
            val directory = TheSportsDbDirectoryClient()
            val eventsBySport = mutableMapOf<String, List<TheSportsDbEvent>>()

            for (team in favorites) {
                val sport = favoriteTeamSport(team)
                val events = if (EspnSportsClient.isEspnTeamId(team.id) || team.league.uppercase() in ESPN_LEAGUES) {
                    // One provider per team: each uses its own event IDs, so mixing them would
                    // announce the same final score twice.
                    eventsBySport.getOrPut(sport) {
                        optional { espn.currentEvents(sport) }
                    }.filter { it.sport == sport }
                } else {
                    // Upcoming events establish a baseline; recent events detect the change into play.
                    optional { directory.teamEvents(team.id, upcoming = true) } +
                        optional { directory.teamEvents(team.id, upcoming = false) }
                }
                for (event in events) {
                    // Provider names and saved directory names can use different
                    // city abbreviations; compare canonical franchise aliases too.
                    val isHome = sportsTeamsMatch(event.homeTeam, team.name)
                    val isAway = sportsTeamsMatch(event.awayTeam, team.name)
                    if (!isHome && !isAway) continue

                    val score = "${event.homeScore.orEmpty()}-${event.awayScore.orEmpty()}"
                    val key = "${team.id}_${event.id}"
                    val previous = state.getString(key, null)
                    val previousStatus = previous?.substringAfter('|', "")
                    val snapshot = "${score}|${event.status.orEmpty()}"
                    val completed = isCompletedSportsStatus(event.status)
                    val wasCompleted = isCompletedSportsStatus(previousStatus)
                    val hasScore = !event.homeScore.isNullOrBlank() || !event.awayScore.isNullOrBlank()
                    val scoreChanged = hasScore && previous != null && score != previous.substringBefore('|')
                    val gameJustStarted = shouldNotifyGameStarted(previous, event.status)

                    if (gameJustStarted || scoreChanged || (completed && !wasCompleted && previous != null)) {
                        val title = when {
                            completed -> "Final score: ${team.name}"
                            gameJustStarted -> "Game started: ${team.name}"
                            else -> "${team.name} score update"
                        }
                        val body = "${event.homeTeam} ${event.homeScore ?: "–"} – ${event.awayScore ?: "–"} ${event.awayTeam}"
                        NotificationManagerCompat.from(applicationContext).notify(
                            key.hashCode(),
                            NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                                .setSmallIcon(R.mipmap.ic_launcher)
                                .setContentTitle(title)
                                .setContentText(body)
                                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                                .setAutoCancel(true)
                                .build()
                        )
                    }
                    state.edit().putString(key, snapshot).apply()
                }
            }
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            Result.retry()
        }
    }

    /** One team's provider being down must not stop alerts for the others. */
    private suspend fun optional(load: suspend () -> List<TheSportsDbEvent>): List<TheSportsDbEvent> = try {
        load()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        emptyList()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Favorite team scores", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Score changes and final results for your favorite teams"
            }
        )
    }

    companion object {
        const val UNIQUE_WORK_NAME = "favorite-sports-team-alerts"
        private const val CHANNEL_ID = "favorite_team_scores"
        private val ESPN_LEAGUES = setOf("NFL", "NBA", "MLB", "NHL")
        private const val STATE_PREFS = "favorite_team_alert_state"
    }
}

/** Older favorites were saved without a sport, so fall back to the league. */
internal fun favoriteTeamSport(team: FavoriteSportsTeam): String = team.sport.ifBlank {
    EspnLeague.entries.firstOrNull { it.label.equals(team.league, ignoreCase = true) }?.sport.orEmpty()
}
