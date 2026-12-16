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

            for (team in favorites) {
                val events = TheSportsDbDirectoryClient().teamEvents(team.id, upcoming = false)
                for (event in events) {
                    val isHome = event.homeTeam.equals(team.name, ignoreCase = true)
                    val isAway = event.awayTeam.equals(team.name, ignoreCase = true)
                    if (!isHome && !isAway) continue

                    val score = "${event.homeScore.orEmpty()}-${event.awayScore.orEmpty()}"
                    if (event.homeScore.isNullOrBlank() && event.awayScore.isNullOrBlank()) continue
                    val key = "${team.id}_${event.id}"
                    val previous = state.getString(key, null)
                    val snapshot = "${score}|${event.status.orEmpty()}"
                    if (previous != null && previous != snapshot) {
                        val completed = isCompletedSportsStatus(event.status)
                        val wasCompleted = isCompletedSportsStatus(previous.substringAfter('|', ""))
                        if (score != previous.substringBefore('|') || (completed && !wasCompleted)) {
                            val title = if (completed) "Final score: ${team.name}" else "${team.name} score update"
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
