package com.euthopiar.ui.sports

import org.json.JSONObject

/** Reads the shipped channels.json asset into the [SportsChannelCategory] the Sports screen consumes. */
object SportsChannelConfig {
    const val ASSET_PATH = "channels.json"

    fun fromJson(json: String): SportsChannelCategory {
        val root = JSONObject(json)
        val array = root.optJSONArray("channels")
            ?: throw IllegalArgumentException("channels.json: missing 'channels' array")
        val channels = (0 until array.length()).map { index ->
            val c = array.getJSONObject(index)
            val drm = c.optJSONObject("drm") ?: JSONObject()
            val id = c.getString("id")
            SportsChannel(
                id = id,
                name = c.optString("name", id),
                kind = c.optString("kind", "third-party"),
                url = c.optString("url", "").takeIf { it.isNotBlank() },
                drmScheme = drm.optString("scheme", "clearkey"),
                drmKid = drm.optString("kid", "").takeIf { it.isNotBlank() },
                drmKey = drm.optString("key", "").takeIf { it.isNotBlank() },
                enabled = c.optBoolean("enabled", false)
            )
        }
        val defaultId = root.optString("defaultChannelId", "").takeIf { it.isNotBlank() }
        return SportsChannelCategory(
            category = root.optString("category", "Sports"),
            defaultChannelId = defaultId ?: channels.firstOrNull()?.id ?: "",
            channels = channels
        )
    }
}