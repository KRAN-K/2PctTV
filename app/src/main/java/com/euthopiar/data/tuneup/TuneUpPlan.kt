package com.euthopiar.data.tuneup

import com.euthopiar.core.network.BandwidthEstimator

/** The settings that decide how well playback rides out a bad connection. */
data class PlaybackSetup(val bufferMb: Int, val switchSources: Boolean, val steadyStart: Boolean, val quality: String)

data class TuneUpPlan(val setup: PlaybackSetup, val changes: List<String>)

/** Decides what to change. It only acts on measured trouble, and lowers the picture only when nothing gentler is left. */
object TuneUpPlanner {
    private val qualities = listOf("480p", "720p", "1080p", "Auto")

    fun plan(now: PlaybackSetup, health: Health, mbps: Double? = null, smallMemory: Boolean = false): TuneUpPlan {
        var next = now
        val changes = mutableListOf<String>()
        fun lowerTo(quality: String, why: String) {
            if (rank(quality) >= rank(next.quality)) return
            next = next.copy(quality = quality)
            changes += "Lowered picture quality to $quality $why"
        }

        if (health.isTrouble) {
            val buffer = maxOf(now.bufferMb, if (smallMemory) 50 else 100)
            if (buffer != now.bufferMb) changes += "Loads more video ahead ($buffer MB)"
            if (!now.steadyStart) changes += "Waits a few seconds longer before playing, so it stops less"
            if (!now.switchSources) changes += "Switches to another source when one stalls"
            next = now.copy(bufferMb = buffer, steadyStart = true, switchSources = true)
            if (next == now) {
                val lower = if (rank(now.quality) >= rank("Auto")) "1080p" else "720p"
                lowerTo(lower, "because it kept stopping")
            }
        }
        if (mbps != null && !now.quality.equals("Auto", ignoreCase = true)) {
            lowerTo(BandwidthEstimator.Default.decideAutoQuality((mbps * 1_000_000).toLong()), "to fit your connection")
        }
        return TuneUpPlan(next, changes)
    }

    /** Anything not in the list is higher than all of it, such as 4K. */
    private fun rank(quality: String) = qualities.indexOfFirst { it.equals(quality, ignoreCase = true) }.let { if (it < 0) qualities.size else it }

    fun speedText(mbps: Double): String {
        val number = if (mbps < 10) String.format(java.util.Locale.US, "%.1f", mbps) else "${mbps.toInt()}"
        val good = when (BandwidthEstimator.Default.decideAutoQuality((mbps * 1_000_000).toLong())) {
            "4K" -> "fast enough for 4K"
            "1080p" -> "good for 1080p"
            "720p" -> "good for 720p"
            else -> "slow, so expect 480p"
        }
        return "Speed: $number Mbps, $good"
    }

    fun connectionTip(wired: Boolean, wifiMhz: Int?, signalDbm: Int?): String? = when {
        wired -> null
        signalDbm != null && signalDbm in -126..-71 -> "The Wi-Fi signal is weak here. Move the device or router closer, or use a network cable."
        wifiMhz != null && wifiMhz in 2_400..2_500 -> "This device is on 2.4 GHz Wi-Fi. Your router's 5 GHz network or a network cable is usually steadier for video."
        else -> null
    }
}
