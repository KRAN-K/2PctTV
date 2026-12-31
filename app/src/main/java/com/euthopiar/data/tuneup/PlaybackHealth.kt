package com.euthopiar.data.tuneup

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import java.time.LocalDate

/** How playback has gone lately: time watched and how often it stopped to load. Never what was watched. */
data class Health(val watchedMs: Long = 0, val stalls: Int = 0, val stalledMs: Long = 0) {
    val stallsPerHour: Double get() = if (watchedMs <= 0) 0.0 else stalls * 3_600_000.0 / watchedMs

    /** Enough watching to judge, and enough stops that it is not just one bad moment. */
    val isTrouble: Boolean get() = watchedMs >= 10 * 60_000 && stalls >= 3 && stallsPerHour >= 4
}

/** Daily totals for the last week, kept on this device only. */
class PlaybackHealth(context: Context, private val today: () -> Long = { LocalDate.now().toEpochDay() }) {
    private val prefs = context.applicationContext.getSharedPreferences("playback_health", Context.MODE_PRIVATE)

    fun read(): Health = days().values.fold(Health()) { a, b ->
        Health(a.watchedMs + b.watchedMs, a.stalls + b.stalls, a.stalledMs + b.stalledMs)
    }

    fun add(watchedMs: Long = 0, stalledMs: Long? = null) {
        val day = today()
        val days = days()
        val old = days[day] ?: Health()
        val new = Health(old.watchedMs + watchedMs, old.stalls + if (stalledMs != null) 1 else 0, old.stalledMs + (stalledMs ?: 0))
        val edit = prefs.edit()
        prefs.all.keys.filter { it.toLongOrNull() !in days.keys }.forEach { edit.remove(it) }
        edit.putString("$day", "${new.watchedMs},${new.stalls},${new.stalledMs}").apply()
    }

    /** After settings change, only what happens next says whether the change helped. */
    fun clear() = prefs.edit().clear().apply()

    private fun days(): Map<Long, Health> = prefs.all.mapNotNull { (key, value) ->
        val day = key.toLongOrNull()?.takeIf { it > today() - 7 } ?: return@mapNotNull null
        val parts = (value as? String)?.split(',')?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 3 } ?: return@mapNotNull null
        day to Health(parts[0], parts[1].toInt(), parts[2])
    }.toMap()
}

/** Listens to the player and counts the stops that a viewer notices. Loading at the start or after a skip does not count. */
class PlaybackMeter(
    private val health: PlaybackHealth,
    private val now: () -> Long = SystemClock::elapsedRealtime
) : Player.Listener {
    private var settled = false
    private var wantsToPlay = false
    private var stallStart: Long? = null
    private var playStart: Long? = null

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        wantsToPlay = playWhenReady
        if (!playWhenReady) endStall()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        when (playbackState) {
            Player.STATE_READY -> { endStall(); settled = true }
            Player.STATE_BUFFERING -> {
                if (settled && wantsToPlay) stallStart = now()
                settled = false
            }
            else -> { endStall(); settled = false }
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        endPlay()
        if (isPlaying) { playStart = now(); watching = this } else if (watching === this) watching = null
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) startOver()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = startOver()

    fun close() {
        endStall()
        endPlay()
        if (watching === this) watching = null
    }

    private fun startOver() { settled = false; stallStart = null }

    private fun endStall() {
        val length = now() - (stallStart ?: return)
        stallStart = null
        if (length >= 500) health.add(stalledMs = length)
    }

    private fun endPlay() {
        val length = now() - (playStart ?: return)
        playStart = null
        if (length > 0) health.add(watchedMs = length)
    }

    companion object {
        @Volatile private var watching: PlaybackMeter? = null
        val isWatching: Boolean get() = watching != null
    }
}
