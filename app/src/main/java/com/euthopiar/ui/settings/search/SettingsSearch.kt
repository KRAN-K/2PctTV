package com.euthopiar.ui.settings.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.euthopiar.ui.icons.LucideIcons
import com.euthopiar.ui.settings.models.SettingsCategory
import com.euthopiar.ui.settings.models.SettingsPage
import com.euthopiar.ui.settings.models.SettingsSearchEntry
import com.euthopiar.ui.theme.*

fun getAllSettingsSearchEntries(): List<SettingsSearchEntry> = listOf(
    // Playback
    SettingsSearchEntry(
        id = "stream_quality",
        title = "Default Stream Quality",
        description = "Set preferred resolution (Auto, 1080p, 720p, 480p)",
        category = SettingsCategory.General,
        page = SettingsPage.Playback,
        keywords = listOf("resolution", "quality", "1080p", "4k", "auto"),
        icon = Icons.Outlined.HighQuality
    ),
    SettingsSearchEntry(
        id = "buffer_size",
        title = "Video Buffer Size",
        description = "Adjust pre-loaded memory buffer (clamped to device RAM)",
        category = SettingsCategory.General,
        page = SettingsPage.Playback,
        keywords = listOf("buffer", "ram", "memory", "preload", "lag", "stutter"),
        icon = Icons.Outlined.Storage
    ),
    SettingsSearchEntry(
        id = "seek_interval",
        title = "Seek Interval",
        description = "Double tap forward/backward skip duration (5s, 10s, 15s, 30s)",
        category = SettingsCategory.General,
        page = SettingsPage.Playback,
        keywords = listOf("seek", "skip", "fast forward", "rewind", "double tap"),
        icon = LucideIcons.FastForward
    ),
    SettingsSearchEntry(
        id = "auto_play_next",
        title = "Auto-Play Next Episode",
        description = "Automatically queue next chapter when episode concludes",
        category = SettingsCategory.General,
        page = SettingsPage.Playback,
        keywords = listOf("autoplay", "next", "binge", "episode"),
        icon = Icons.Outlined.PlayCircleOutline
    ),
    SettingsSearchEntry(
        id = "auto_skip_intro",
        title = "Auto-Skip Intro",
        description = "Skip title and opening sequence credits automatically",
        category = SettingsCategory.General,
        page = SettingsPage.Playback,
        keywords = listOf("skip", "intro", "opening", "credits"),
        icon = Icons.Outlined.SkipNext
    ),
    SettingsSearchEntry(
        id = "subtitles",
        title = "Subtitles & Captions Styling",
        description = "Customize subtitle font size, color, background box and outline",
        category = SettingsCategory.General,
        page = SettingsPage.Playback,
        keywords = listOf("subtitles", "captions", "font", "size", "color", "opensubtitles"),
        icon = Icons.Outlined.Subtitles
    ),
    SettingsSearchEntry(
        id = "hardware_accel",
        title = "Hardware Video Acceleration",
        description = "GPU decoding acceleration for HEVC and 4K streams (restart required)",
        category = SettingsCategory.General,
        page = SettingsPage.Playback,
        keywords = listOf("hardware", "gpu", "decoder", "tunneling", "acceleration", "hevc"),
        icon = Icons.Outlined.Speed
    ),
    SettingsSearchEntry(
        id = "audio_passthrough",
        title = "Audio Passthrough",
        description = "Direct digital bitstream multichannel pass-through to AV receiver",
        category = SettingsCategory.General,
        page = SettingsPage.Playback,
        keywords = listOf("audio", "sound", "passthrough", "surround", "dolby", "atmos", "dts", "receiver", "bitstream"),
        icon = Icons.Outlined.Cable
    ),

    // Home
    SettingsSearchEntry(
        id = "home_categories",
        title = "Home categories",
        description = "Choose which rows Home shows, and add your own",
        category = SettingsCategory.General,
        page = SettingsPage.HomeCategories,
        keywords = listOf("home", "category", "categories", "rows", "netflix", "hbo", "genre", "hide", "add", "top 10"),
        icon = Icons.Outlined.ViewAgenda
    ),

    // Appearance
    SettingsSearchEntry(
        id = "catalog_region",
        title = "Catalog Content Region",
        description = "Discover trending titles localized to your preferred country or language",
        category = SettingsCategory.General,
        page = SettingsPage.Appearance,
        keywords = listOf("region", "country", "language", "catalog", "tmdb", "content", "discovery"),
        icon = Icons.Outlined.Public
    ),
    SettingsSearchEntry(
        id = "section_header_style",
        title = "Section Header Style",
        description = "Switch catalog section ornamentation (Accent bar, Eyebrow, Rule line)",
        category = SettingsCategory.General,
        page = SettingsPage.Appearance,
        keywords = listOf("header", "section", "accent bar", "eyebrow", "rule line", "divider", "ornamentation"),
        icon = Icons.Outlined.Widgets
    ),
    SettingsSearchEntry(
        id = "amoled_black",
        title = "AMOLED True Black",
        description = "Pure pitch-black background with zero atmospheric color haze for OLED displays",
        category = SettingsCategory.General,
        page = SettingsPage.Appearance,
        keywords = listOf("amoled", "black", "oled", "true black", "pitch black", "haze", "contrast"),
        icon = Icons.Outlined.LightMode
    ),
    SettingsSearchEntry(
        id = "card_scale",
        title = "Card Scale Size",
        description = "Adjust home catalog poster card dimensions (Compact, Balanced, Large)",
        category = SettingsCategory.General,
        page = SettingsPage.Appearance,
        keywords = listOf("card", "scale", "poster", "size", "compact", "large"),
        icon = LucideIcons.AspectRatio
    ),

    SettingsSearchEntry(
        id = "top10_style",
        title = "Top 10 Row Style",
        description = "Switch between poster-tinted bleed and frosted acrylic glass tab",
        category = SettingsCategory.General,
        page = SettingsPage.Appearance,
        keywords = listOf("top 10", "ranking", "trending", "tab", "tint"),
        icon = Icons.Outlined.FormatListNumbered
    ),
    SettingsSearchEntry(
        id = "long_press_style",
        title = "Long-Press Sheet Style",
        description = "Select preview style: Hero peek, Glass menu, Tinted resume, Trailer card, Pill actions, Reaction list",
        category = SettingsCategory.General,
        page = SettingsPage.Appearance,
        keywords = listOf("long press", "dropdown", "sheet", "hero peek", "trailer", "reaction"),
        icon = Icons.Outlined.TouchApp
    ),
    SettingsSearchEntry(
        id = "reduce_motion",
        title = "Reduce Motion",
        description = "Disable fluid spring animations and transitions for performance",
        category = SettingsCategory.General,
        page = SettingsPage.Appearance,
        keywords = listOf("motion", "animation", "reduce", "speed", "smooth"),
        icon = Icons.Outlined.MotionPhotosOff
    ),

    // Integrations
    SettingsSearchEntry(
        id = "trakt",
        title = "Trakt.tv Scrobbling",
        description = "Sync watching history, progress and ratings with Trakt",
        category = SettingsCategory.Ecosystem,
        page = SettingsPage.Integrations,
        keywords = listOf("trakt", "scrobble", "sync", "history", "account"),
        icon = Icons.Outlined.CloudSync
    ),
    SettingsSearchEntry(
        id = "simkl",
        title = "Simkl Watchlist Sync",
        description = "Synchronize TV and movie watchlists with Simkl",
        category = SettingsCategory.Ecosystem,
        page = SettingsPage.Integrations,
        keywords = listOf("simkl", "sync", "watchlist", "tracking"),
        icon = Icons.Outlined.Sync
    ),
    SettingsSearchEntry(
        id = "debrid",
        title = "Debrid Cloud Services",
        description = "Configure Real-Debrid, AllDebrid and TorBox for high-speed streaming",
        category = SettingsCategory.Ecosystem,
        page = SettingsPage.Integrations,
        keywords = listOf("debrid", "real-debrid", "alldebrid", "torbox", "premium", "api key"),
        icon = Icons.Outlined.Bolt
    ),
    SettingsSearchEntry(
        id = "tv_companion",
        title = "Euthopiar TV Companion",
        description = "Pair Android TV over Wi-Fi, control playback, type with phone keyboard and push addons",
        category = SettingsCategory.Ecosystem,
        page = SettingsPage.TvCompanion,
        keywords = listOf("tv", "cast", "remote", "pair", "companion", "handoff", "keyboard", "pin"),
        icon = Icons.Outlined.Tv
    ),

    // Plugins & Scrapers
    SettingsSearchEntry(
        id = "custom_links",
        title = "Custom Stream & Account Links",
        description = "Add personal M3U8 streams, save website URLs, comments and copy links",
        category = SettingsCategory.Ecosystem,
        page = SettingsPage.CustomLinks,
        keywords = listOf("m3u8", "hls", "custom stream", "stream url", "account links", "copy url", "comments", "website"),
        icon = Icons.Outlined.Link
    ),
    SettingsSearchEntry(
        id = "plugins",
        title = "Plugins & Repositories",
        description = "Manage scraping repositories, community sources, live tester and priority",
        category = SettingsCategory.Ecosystem,
        page = SettingsPage.Plugins,
        keywords = listOf("plugins", "addons", "scrapers", "repositories", "sources", "manifest"),
        icon = Icons.Outlined.Extension
    ),
    SettingsSearchEntry(
        id = "smart_failover",
        title = "Smart Provider Failover",
        description = "Auto-switch to next healthy provider if a video source stalls or fails",
        category = SettingsCategory.Ecosystem,
        page = SettingsPage.Plugins,
        keywords = listOf("failover", "smart failover", "fallback", "stall", "auto switch", "stream fail"),
        icon = Icons.Outlined.Sync
    ),
    SettingsSearchEntry(
        id = "p2p_streams",
        title = "Allow / Disable P2P Streams",
        description = "Include or hide BitTorrent and magnet swarm sources across providers & addons",
        category = SettingsCategory.Ecosystem,
        page = SettingsPage.Plugins,
        keywords = listOf("p2p", "torrent", "magnet", "disable p2p", "direct streams", "swarm"),
        icon = Icons.Outlined.Hub
    ),

    // Storage & Cache
    SettingsSearchEntry(
        id = "storage_cache",
        title = "Clear Cache & Storage",
        description = "Clear image disk cache, HTTP network cache and manage downloaded videos",
        category = SettingsCategory.Advanced,
        page = SettingsPage.Storage,
        keywords = listOf("storage", "cache", "clear", "disk", "clean", "downloads"),
        icon = Icons.Outlined.DeleteSweep
    ),
    SettingsSearchEntry(
        id = "auto_cache_cleanup",
        title = "Automatic Cache Cleanup & Limit",
        description = "Configure max cache ceiling, retention period, and P2P exit pruning",
        category = SettingsCategory.Advanced,
        page = SettingsPage.Storage,
        keywords = listOf("auto clean", "cache limit", "eviction", "stale cache", "p2p cache", "storage"),
        icon = Icons.Outlined.AutoDelete
    ),
    SettingsSearchEntry(
        id = "wifi_only_downloads",
        title = "Wi-Fi Only Downloads",
        description = "Prevent media downloading when operating on cellular data",
        category = SettingsCategory.Advanced,
        page = SettingsPage.Storage,
        keywords = listOf("wifi", "cellular", "data", "download", "mobile", "network", "offline"),
        icon = Icons.Outlined.Wifi
    ),
    SettingsSearchEntry(
        id = "download_directory",
        title = "Download Directory",
        description = "Configure custom storage location on device for offline saved media",
        category = SettingsCategory.Advanced,
        page = SettingsPage.Storage,
        keywords = listOf("directory", "folder", "path", "storage", "downloads", "location", "offline"),
        icon = Icons.Outlined.Download
    ),
    SettingsSearchEntry(
        id = "config_backup",
        title = "Export & Import Configuration",
        description = "Backup your app settings and plugin repositories safely",
        category = SettingsCategory.Advanced,
        page = SettingsPage.Storage,
        keywords = listOf("backup", "export", "import", "restore", "json"),
        icon = Icons.Outlined.FileDownload
    ),

    SettingsSearchEntry(
        id = "tune_up",
        title = "Streaming tune-up",
        description = "Clean up, test your speed, cut buffering, or run it late at night",
        category = SettingsCategory.General,
        page = SettingsPage.TuneUp,
        keywords = listOf("buffering", "lag", "slow", "stutter", "speed test", "clean", "optimize", "night", "schedule", "tune"),
        icon = androidx.compose.material.icons.Icons.Outlined.Speed
    ),

    // About
    SettingsSearchEntry(
        id = "vpn",
        title = "VPN",
        description = "Turn your VPN on or off, or set it up with a code or a WireGuard file",
        category = SettingsCategory.General,
        page = SettingsPage.Vpn,
        keywords = listOf("vpn", "lantern", "wireguard", "privacy", "tunnel", "kill switch", "conf", "join", "code", "location", "ip address"),
        icon = androidx.compose.material.icons.Icons.Outlined.VpnKey
    ),
    SettingsSearchEntry(
        id = "app_updates",
        title = "Application Updates",
        description = "Check for new GitHub releases, view changelog and install APK updates",
        category = SettingsCategory.About,
        page = SettingsPage.Updates,
        keywords = listOf("update", "upgrade", "version", "github", "release", "apk", "changelog"),
        icon = Icons.Outlined.SystemUpdateAlt
    ),
    SettingsSearchEntry(
        id = "about_euthopiar",
        title = "About 2%TV",
        description = "App version, open-source licenses, GitHub repository and acknowledgments",
        category = SettingsCategory.About,
        page = SettingsPage.About,
        keywords = listOf("about", "version", "licenses", "github", "euthopiar"),
        icon = Icons.Outlined.Info
    ),
    SettingsSearchEntry(
        id = "licenses",
        title = "Open-Source Licenses",
        description = "Third-party open-source software libraries, legal credits and notices",
        category = SettingsCategory.About,
        page = SettingsPage.About,
        keywords = listOf("license", "licenses", "open source", "credits", "notices", "apache", "mit"),
        icon = Icons.Outlined.Description
    ),
    SettingsSearchEntry(
        id = "privacy",
        title = "Privacy & Security",
        description = "Zero telemetry architecture, local cryptographic keys and no tracking guarantees",
        category = SettingsCategory.About,
        page = SettingsPage.About,
        keywords = listOf("privacy", "security", "telemetry", "tracking", "data", "local keys", "analytics"),
        icon = Icons.Outlined.Security
    ),
    SettingsSearchEntry(
        id = "support_euthopiar",
        title = "Support 2%TV",
        description = "Buy me a coffee and help keep the application free",
        category = SettingsCategory.About,
        page = SettingsPage.About,
        keywords = listOf("donate", "coffee", "support", "sponsor", "contribution", "tip"),
        icon = Icons.Outlined.Coffee
    )
)

@Composable
fun SettingsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val isAmoled = LocalAmoledMode.current
    var isFocused by remember { mutableStateOf(false) }
    val borderColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (isFocused) EuthopiarColors.HairlineBorderActive else EuthopiarColors.HairlineBorder,
        animationSpec = if (reduceMotion) {
            androidx.compose.animation.core.snap()
        } else {
            androidx.compose.animation.core.tween(durationMillis = Motion.DurationPopoverExit, easing = Motion.EaseOutQuint)
        },
        label = "searchFieldBorder"
    )
    val fillColor = if (isAmoled) EuthopiarColors.SurfaceSubtle else Color.White.copy(alpha = 0.07f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(Dimens.spacing48)
            .clip(ShapeM)
            .background(fillColor)
            .border(Dimens.HairlineWidth, borderColor, ShapeM)
            .padding(start = Dimens.spacing16, end = Dimens.spacing4),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = EuthopiarColors.TextWhite54,
                modifier = Modifier.size(Dimens.iconM)
            )

            Spacer(modifier = Modifier.width(Dimens.spacing12))

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search settings",
                        style = AppTypography.bodyMedium.copy(color = EuthopiarColors.TextWhite54),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = AppTypography.bodyMedium.copy(color = EuthopiarColors.TextWhite96),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused }
                )
            }

            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(Dimens.minTouchTarget)
                        .pressable(
                            scaleDown = EuthopiarMotionTokens.PressScaleCompact,
                            onClickLabel = "Clear search",
                            onClick = { onQueryChange("") }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Clear search",
                        tint = EuthopiarColors.TextWhite72,
                        modifier = Modifier.size(Dimens.iconS)
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(Dimens.spacing12))
            }
        }
    }
}
