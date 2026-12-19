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
import com.euthopiar.data.preferences.PreferencesRepository
import kotlinx.coroutines.flow.first
import java.time.LocalDate

private fun shouldNotifyGameStarted(previousStatus: String?, currentStatus: String?): Boolean =
    isGameStatusActive(currentStatus) && !isGameStatusActive(previousStatus)

private fun isGameStatusActive(status: String?): Boolean {
    val value = status.orEmpty().trim().lowercase()
    if (value.isBlank()) return false
    if (value in setOf("ft", "aet", "pen", "final", "finished", "full time", "ended",
            "complete", "completed", "not started", "scheduled", "postponed", "cancelled",
            "canceled", "abandoned", "suspended", "ns")) return false
    return value in setOf("live", "in play", "playing", "in progress", "ht", "half time",
            "halftime", "break", "ot", "overtime") ||
        value.contains("live") || value.contains("in progress") ||
        value.matches(Regex("^(1h|2h|q[1-4]|p[1-3]|[1-9]th inning|top [1-9]|bottom [1-9])$")) ||
        value.matches(Regex("^(1st|2nd) half$")) ||
        value.matches(Regex("^(1st|2nd|3rd|4th) quarter$")) ||
        value.matches(Regex("^(1st|2nd|3rd) period$"))
}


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

            // Fetch the shared ESPN scoreboard once per worker run, not once per
            // favorite. This avoids duplicate network requests when several NFL/NCAA
            // teams are saved and keeps the 15-minute worker lightweight.
            val hasFootballFavorites = favorites.any { team ->
                team.sport.contains("football", ignoreCase = true) ||
                    team.league.contains("football", ignoreCase = true) ||
                    team.league.equals("NFL", ignoreCase = true) ||
                    team.league.contains("NCAA", ignoreCase = true)
            }
            val espnFootballEvents = if (hasFootballFavorites) {
                runCatching { AmericanFootballClient().eventsForDate(LocalDate.now()) }
                    .getOrDefault(emptyList())
            } else {
                emptyList()
            }

            for (team in favorites) {
                val directory = TheSportsDbDirectoryClient()
                // Upcoming events establish a baseline; recent events detect the transition into live play.
                val directoryEvents = directory.teamEvents(team.id, upcoming = true) +
                    directory.teamEvents(team.id, upcoming = false)
                val isFootballFavorite = team.sport.contains("football", ignoreCase = true) ||
                    team.league.contains("football", ignoreCase = true) ||
                    team.league.equals("NFL", ignoreCase = true) ||
                    team.league.contains("NCAA", ignoreCase = true)
                val events = (directoryEvents + if (isFootballFavorite) espnFootballEvents else emptyList())
                    .associateBy { it.id }.values.toList()
                for (event in events) {
                    val isHome = normalizedSportsTeamName(event.homeTeam) == normalizedSportsTeamName(team.name)
                    val isAway = normalizedSportsTeamName(event.awayTeam) == normalizedSportsTeamName(team.name)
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
                    val gameJustStarted = shouldNotifyGameStarted(previousStatus, event.status)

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
        } catch (_: Exception) {
            Result.retry()
        }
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
        private const val STATE_PREFS = "favorite_team_alert_state"
    }
}
