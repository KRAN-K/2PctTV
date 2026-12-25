package com.euthopiar.ui.sports

import android.content.Context
import android.content.Intent
import android.net.Uri

/** A channel or service officially carrying a game in the US. [national] is false for one team's local channel. */
data class SportsBroadcast(val name: String, val national: Boolean)

/** A service's own app, or its website when the app is not installed. */
internal data class BroadcastService(val label: String, val url: String, val packages: List<String> = emptyList())

/** Installed packages listed here must also appear under `queries` in the manifest. */
internal fun broadcastService(channel: String): BroadcastService? {
    val name = channel.trim().lowercase()
    return when {
        name == "netflix" -> BroadcastService("Netflix", "https://www.netflix.com", listOf("com.netflix.mediaclient", "com.netflix.ninja"))
        name == "prime video" -> BroadcastService(
            "Prime Video", "https://www.primevideo.com", listOf("com.amazon.avod.thirdpartyclient", "com.amazon.amazonvideo.livingroom")
        )
        name == "peacock" || name == "nbc" -> BroadcastService(
            "Peacock", "https://www.peacocktv.com", listOf("com.peacocktv.peacockandroid")
        )
        name == "paramount+" || name == "cbs" -> BroadcastService("Paramount+", "https://www.paramountplus.com", listOf("com.cbs.app", "com.cbs.ott"))
        name.startsWith("espn") || name in setOf("abc", "sec network", "acc network") ->
            BroadcastService("ESPN", "https://www.espn.com/watch/", listOf("com.espn.score_center"))
        name in setOf("fox", "fs1", "fs2") -> BroadcastService("FOX Sports", "https://www.foxsports.com/live")
        name == "nfl net" -> BroadcastService("NFL", "https://www.nfl.com/network/watch/", listOf("com.gotv.nflgamecenter.us.lite"))
        name == "mlb.tv" -> BroadcastService("MLB", "https://www.mlb.com/tv")
        name.startsWith("apple tv") -> BroadcastService("Apple TV", "https://tv.apple.com")
        name == "hbo max" -> BroadcastService("HBO Max", "https://www.hbomax.com")
        else -> null
    }
}

/** Services to offer a button for: national coverage only, one button each. */
internal fun broadcastServices(broadcasts: List<SportsBroadcast>): List<BroadcastService> =
    broadcasts.filter { it.national }.mapNotNull { broadcastService(it.name) }.distinctBy { it.label }

internal fun openBroadcastService(context: Context, service: BroadcastService) {
    val app = service.packages.firstNotNullOfOrNull { name ->
        context.packageManager.run { getLaunchIntentForPackage(name) ?: getLeanbackLaunchIntentForPackage(name) }
    }
    val intent = app ?: Intent(Intent.ACTION_VIEW, Uri.parse(service.url))
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
